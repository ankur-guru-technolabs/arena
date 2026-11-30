package com.arena.wrapper

import android.Manifest
import android.annotation.SuppressLint
import android.app.DownloadManager
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Bundle
import android.os.Environment
import android.os.SystemClock
import android.view.View
import android.view.WindowManager
import android.webkit.CookieManager
import android.webkit.PermissionRequest
import android.webkit.URLUtil
import android.webkit.ValueCallback
import android.webkit.WebView
import android.widget.Toast
import androidx.activity.OnBackPressedCallback
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.appcompat.app.AppCompatActivity
import androidx.core.content.ContextCompat
import androidx.core.splashscreen.SplashScreen.Companion.installSplashScreen
import androidx.core.view.ViewCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.isVisible
import androidx.core.view.updatePadding
import com.arena.wrapper.databinding.ActivityMainBinding
import com.arena.wrapper.network.NetworkMonitor
import com.arena.wrapper.webview.AppChromeClient
import com.arena.wrapper.webview.AppWebViewClient
import com.arena.wrapper.webview.BlobDownloadBridge
import com.arena.wrapper.webview.WebViewConfigurator

class MainActivity : AppCompatActivity() {

    private lateinit var binding: ActivityMainBinding
    private lateinit var networkMonitor: NetworkMonitor
    private lateinit var chromeClient: AppChromeClient

    private var filePathCallback: ValueCallback<Array<Uri>>? = null
    private var cameraPhotoUri: Uri? = null
    private var pendingPermissionRequest: PermissionRequest? = null
    private var lastBackPressTimeMs: Long = 0L
    private var isInitialLoadReady: Boolean = false

    private val fileChooserLauncher = registerForActivityResult(
        ActivityResultContracts.StartActivityForResult()
    ) { result ->
        val callback = filePathCallback ?: return@registerForActivityResult
        filePathCallback = null

        if (result.resultCode != RESULT_OK) {
            callback.onReceiveValue(null)
            return@registerForActivityResult
        }

        val data = result.data
        val results = mutableListOf<Uri>()

        val clipData = data?.clipData
        if (clipData != null && clipData.itemCount > 0) {
            for (i in 0 until clipData.itemCount) {
                clipData.getItemAt(i).uri?.let { results.add(it) }
            }
        } else if (data?.data != null) {
            data.data?.let { results.add(it) }
        } else if (cameraPhotoUri != null) {
            cameraPhotoUri?.let { results.add(it) }
        }

        cameraPhotoUri = null
        callback.onReceiveValue(if (results.isEmpty()) null else results.toTypedArray())
    }

    private val mediaPermissionsLauncher = registerForActivityResult(
        ActivityResultContracts.RequestMultiplePermissions()
    ) { grants ->
        val request = pendingPermissionRequest ?: return@registerForActivityResult
        pendingPermissionRequest = null

        val grantedResources = mutableListOf<String>()
        for (resource in request.resources) {
            when (resource) {
                PermissionRequest.RESOURCE_AUDIO_CAPTURE -> {
                    if (grants[Manifest.permission.RECORD_AUDIO] == true) {
                        grantedResources.add(resource)
                    }
                }
                PermissionRequest.RESOURCE_VIDEO_CAPTURE -> {
                    if (grants[Manifest.permission.CAMERA] == true) {
                        grantedResources.add(resource)
                    }
                }
            }
        }

        if (grantedResources.isNotEmpty()) {
            request.grant(grantedResources.toTypedArray())
        } else {
            request.deny()
        }
    }

    @SuppressLint("SetJavaScriptEnabled")
    override fun onCreate(savedInstanceState: Bundle?) {
        val splashScreen = installSplashScreen()
        super.onCreate(savedInstanceState)

        enableEdgeToEdge()
        binding = ActivityMainBinding.inflate(layoutInflater)
        setContentView(binding.root)

        if (BuildConfig.KEEP_SCREEN_ON) {
            window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        }

        splashScreen.setKeepOnScreenCondition { !isInitialLoadReady }
        binding.root.postDelayed({ isInitialLoadReady = true }, 1600L)

        applySystemInsets()
        setupWebView()
        setupSwipeRefresh()
        setupErrorOverlay()
        setupBackNavigation()
        observeConnectivity()

        if (savedInstanceState != null) {
            binding.webView.restoreState(savedInstanceState)
            isInitialLoadReady = true
        } else {
            val initialUrl = resolveIncomingUrl(intent) ?: BuildConfig.BASE_URL
            binding.webView.loadUrl(initialUrl)
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        resolveIncomingUrl(intent)?.let { url ->
            binding.webView.loadUrl(url)
        }
    }

    private fun resolveIncomingUrl(intent: Intent?): String? {
        val data = intent?.data ?: return null
        if (data.scheme != "https") return null
        val host = data.host?.lowercase() ?: return null
        return if (DEEP_LINK_HOSTS.contains(host)) {
            data.toString()
        } else {
            null
        }
    }

    private fun applySystemInsets() {
        ViewCompat.setOnApplyWindowInsetsListener(binding.rootContainer) { view, windowInsets ->
            val bars = windowInsets.getInsets(
                WindowInsetsCompat.Type.systemBars() or WindowInsetsCompat.Type.ime()
            )
            view.updatePadding(
                left = bars.left,
                top = bars.top,
                right = bars.right,
                bottom = bars.bottom
            )
            windowInsets
        }
    }

    private fun setupWebView() {
        val webView = binding.webView
        WebViewConfigurator.configure(
            context = this,
            webView = webView,
            userAgentMode = BuildConfig.USER_AGENT_MODE
        )

        if (BuildConfig.ENABLE_BLOB_DOWNLOADS) {
            webView.addJavascriptInterface(
                BlobDownloadBridge(this),
                BlobDownloadBridge.BRIDGE_NAME
            )
        }

        webView.webViewClient = AppWebViewClient(
            context = this,
            externalInCustomTabs = BuildConfig.EXTERNAL_IN_CUSTOM_TABS,
            onPageStartedCallback = {
                binding.errorOverlay.isVisible = false
                binding.progressBar.isVisible = true
            },
            onPageFinishedCallback = {
                isInitialLoadReady = true
                binding.progressBar.isVisible = false
                binding.swipeRefresh.isRefreshing = false
                CookieManager.getInstance().flush()
                if (BuildConfig.ENABLE_BLOB_DOWNLOADS) {
                    webView.evaluateJavascript(BlobDownloadBridge.INJECTION_SCRIPT, null)
                }
            },
            onMainFrameErrorCallback = { errorDescription ->
                isInitialLoadReady = true
                binding.progressBar.isVisible = false
                binding.swipeRefresh.isRefreshing = false
                showOfflineError(errorDescription)
            }
        )

        chromeClient = AppChromeClient(
            activity = this,
            enableFileUploads = BuildConfig.ENABLE_FILE_UPLOADS,
            enableOAuthPopups = BuildConfig.ENABLE_OAUTH_POPUPS,
            onProgressChangedCallback = { progress ->
                binding.progressBar.progress = progress
                binding.progressBar.isVisible = progress in 1..99
                if (progress >= 95) {
                    isInitialLoadReady = true
                }
            },
            onShowFileChooserCallback = { callback, chooserIntent, captureUri ->
                filePathCallback?.onReceiveValue(null)
                filePathCallback = callback
                cameraPhotoUri = captureUri
                try {
                    fileChooserLauncher.launch(chooserIntent)
                    true
                } catch (_: Exception) {
                    filePathCallback = null
                    cameraPhotoUri = null
                    Toast.makeText(this, R.string.error_no_file_picker, Toast.LENGTH_SHORT).show()
                    false
                }
            },
            onWebPermissionRequest = { request ->
                handleWebPermissionRequest(request)
            }
        )
        webView.webChromeClient = chromeClient

        webView.setDownloadListener { url, userAgent, contentDisposition, mimeType, _ ->
            handleDownload(url, userAgent, contentDisposition, mimeType)
        }
    }

    private fun handleWebPermissionRequest(request: PermissionRequest) {
        if (!BuildConfig.ENABLE_AV_CAPTURE) {
            request.deny()
            return
        }

        val neededAndroidPerms = mutableListOf<String>()
        val alreadyGrantedResources = mutableListOf<String>()

        for (resource in request.resources) {
            when (resource) {
                PermissionRequest.RESOURCE_AUDIO_CAPTURE -> {
                    if (ContextCompat.checkSelfPermission(this, Manifest.permission.RECORD_AUDIO)
                        == PackageManager.PERMISSION_GRANTED
                    ) {
                        alreadyGrantedResources.add(resource)
                    } else {
                        neededAndroidPerms.add(Manifest.permission.RECORD_AUDIO)
                    }
                }
                PermissionRequest.RESOURCE_VIDEO_CAPTURE -> {
                    if (ContextCompat.checkSelfPermission(this, Manifest.permission.CAMERA)
                        == PackageManager.PERMISSION_GRANTED
                    ) {
                        alreadyGrantedResources.add(resource)
                    } else {
                        neededAndroidPerms.add(Manifest.permission.CAMERA)
                    }
                }
            }
        }

        if (neededAndroidPerms.isEmpty()) {
            if (alreadyGrantedResources.isNotEmpty()) {
                request.grant(alreadyGrantedResources.toTypedArray())
            } else {
                request.deny()
            }
        } else {
            pendingPermissionRequest = request
            mediaPermissionsLauncher.launch(neededAndroidPerms.toTypedArray())
        }
    }

    private fun handleDownload(
        url: String,
        userAgent: String,
        contentDisposition: String,
        mimeType: String
    ) {
        if (url.startsWith("blob:") || url.startsWith("data:")) {
            if (BuildConfig.ENABLE_BLOB_DOWNLOADS) {
                val safeFilename = URLUtil.guessFileName(url, contentDisposition, mimeType)
                binding.webView.evaluateJavascript(
                    BlobDownloadBridge.buildDownloadScript(url, safeFilename, mimeType),
                    null
                )
            }
            return
        }

        try {
            val filename = URLUtil.guessFileName(url, contentDisposition, mimeType)
            val request = DownloadManager.Request(Uri.parse(url)).apply {
                setMimeType(mimeType)
                addRequestHeader("Cookie", CookieManager.getInstance().getCookie(url))
                addRequestHeader("User-Agent", userAgent)
                setTitle(filename)
                setDescription(getString(R.string.download_in_progress))
                setNotificationVisibility(
                    DownloadManager.Request.VISIBILITY_VISIBLE_NOTIFY_COMPLETED
                )
                setDestinationInExternalPublicDir(Environment.DIRECTORY_DOWNLOADS, filename)
            }
            val dm = getSystemService(DOWNLOAD_SERVICE) as DownloadManager
            dm.enqueue(request)
            Toast.makeText(
                this,
                getString(R.string.downloading_file, filename),
                Toast.LENGTH_SHORT
            ).show()
        } catch (_: Exception) {
            Toast.makeText(this, R.string.download_failed, Toast.LENGTH_SHORT).show()
        }
    }

    private fun setupSwipeRefresh() {
        binding.swipeRefresh.isEnabled = BuildConfig.ENABLE_PULL_TO_REFRESH
        binding.swipeRefresh.setOnChildScrollUpCallback { _, _ ->
            binding.webView.scrollY > 0 || chromeClient.hasActivePopupDialog()
        }
        binding.swipeRefresh.setOnRefreshListener {
            binding.webView.reload()
        }
    }

    private fun setupErrorOverlay() {
        binding.retryButton.setOnClickListener {
            binding.errorOverlay.isVisible = false
            if (binding.webView.url.isNullOrBlank()) {
                binding.webView.loadUrl(BuildConfig.BASE_URL)
            } else {
                binding.webView.reload()
            }
        }
    }

    private fun showOfflineError(detail: String) {
        binding.errorDetailText.text = detail
        binding.errorOverlay.visibility = View.VISIBLE
    }

    private fun observeConnectivity() {
        networkMonitor = NetworkMonitor(this) { isConnected ->
            runOnUiThread {
                if (isConnected && binding.errorOverlay.isVisible) {
                    binding.errorOverlay.isVisible = false
                    binding.webView.reload()
                }
            }
        }
        networkMonitor.register()
    }

    private fun setupBackNavigation() {
        onBackPressedDispatcher.addCallback(
            this,
            object : OnBackPressedCallback(true) {
                override fun handleOnBackPressed() {
                    if (chromeClient.dismissActivePopupIfAny()) {
                        return
                    }
                    if (binding.webView.canGoBack()) {
                        binding.webView.goBack()
                        return
                    }
                    val now = SystemClock.elapsedRealtime()
                    if (now - lastBackPressTimeMs < 2000L) {
                        isEnabled = false
                        onBackPressedDispatcher.onBackPressed()
                    } else {
                        lastBackPressTimeMs = now
                        Toast.makeText(
                            this@MainActivity,
                            R.string.press_back_again_to_exit,
                            Toast.LENGTH_SHORT
                        ).show()
                    }
                }
            }
        )
    }

    override fun onSaveInstanceState(outState: Bundle) {
        super.onSaveInstanceState(outState)
        binding.webView.saveState(outState)
    }

    override fun onResume() {
        super.onResume()
        binding.webView.onResume()
    }

    override fun onPause() {
        CookieManager.getInstance().flush()
        binding.webView.onPause()
        super.onPause()
    }

    override fun onDestroy() {
        networkMonitor.unregister()
        chromeClient.dismissActivePopupIfAny()
        CookieManager.getInstance().flush()
        binding.webView.apply {
            stopLoading()
            destroy()
        }
        super.onDestroy()
    }

    companion object {
        private val DEEP_LINK_HOSTS = setOf("arena.ai", "www.arena.ai", "lmarena.ai")
    }
}

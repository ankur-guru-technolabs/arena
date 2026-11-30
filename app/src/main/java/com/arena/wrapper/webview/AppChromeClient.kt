package com.arena.wrapper.webview

import android.app.Activity
import android.app.Dialog
import android.content.Intent
import android.net.Uri
import android.os.Message
import android.provider.MediaStore
import android.view.ViewGroup
import android.webkit.CookieManager
import android.webkit.PermissionRequest
import android.webkit.ValueCallback
import android.webkit.WebChromeClient
import android.webkit.WebView
import android.webkit.WebViewClient
import androidx.core.content.FileProvider
import com.arena.wrapper.BuildConfig
import java.io.File

class AppChromeClient(
    private val activity: Activity,
    private val enableFileUploads: Boolean,
    private val enableOAuthPopups: Boolean,
    private val onProgressChangedCallback: (Int) -> Unit,
    private val onShowFileChooserCallback: (
        ValueCallback<Array<Uri>>,
        Intent,
        Uri?
    ) -> Boolean,
    private val onWebPermissionRequest: (PermissionRequest) -> Unit
) : WebChromeClient() {

    private var popupDialog: Dialog? = null
    private var popupWebView: WebView? = null

    override fun onProgressChanged(view: WebView?, newProgress: Int) {
        super.onProgressChanged(view, newProgress)
        onProgressChangedCallback(newProgress)
    }

    override fun onPermissionRequest(request: PermissionRequest?) {
        if (request == null) return
        activity.runOnUiThread {
            onWebPermissionRequest(request)
        }
    }

    override fun onShowFileChooser(
        webView: WebView?,
        filePathCallback: ValueCallback<Array<Uri>>?,
        fileChooserParams: FileChooserParams?
    ): Boolean {
        if (filePathCallback == null) return false
        if (!enableFileUploads) {
            filePathCallback.onReceiveValue(null)
            return false
        }

        val acceptTypes = fileChooserParams?.acceptTypes
            ?.filter { it.isNotBlank() }
            ?.toTypedArray()
            ?: arrayOf("*/*")

        val contentIntent = Intent(Intent.ACTION_GET_CONTENT).apply {
            addCategory(Intent.CATEGORY_OPENABLE)
            type = if (acceptTypes.size == 1) acceptTypes[0] else "*/*"
            if (acceptTypes.size > 1) {
                putExtra(Intent.EXTRA_MIME_TYPES, acceptTypes)
            }
            if (fileChooserParams?.mode == FileChooserParams.MODE_OPEN_MULTIPLE) {
                putExtra(Intent.EXTRA_ALLOW_MULTIPLE, true)
            }
        }

        val extraIntents = mutableListOf<Intent>()
        var captureUri: Uri? = null

        val wantsImageCapture = fileChooserParams?.isCaptureEnabled == true ||
            acceptTypes.any { it.startsWith("image/") || it == "*/*" }

        if (wantsImageCapture) {
            captureUri = createTempPhotoUri()
            if (captureUri != null) {
                val cameraIntent = Intent(MediaStore.ACTION_IMAGE_CAPTURE).apply {
                    putExtra(MediaStore.EXTRA_OUTPUT, captureUri)
                    addFlags(Intent.FLAG_GRANT_WRITE_URI_PERMISSION)
                }
                extraIntents.add(cameraIntent)
            }
        }

        val chooserIntent = Intent(Intent.ACTION_CHOOSER).apply {
            putExtra(Intent.EXTRA_INTENT, contentIntent)
            putExtra(Intent.EXTRA_TITLE, fileChooserParams?.title ?: "Select file or photo")
            if (extraIntents.isNotEmpty()) {
                putExtra(Intent.EXTRA_INITIAL_INTENTS, extraIntents.toTypedArray())
            }
        }

        return onShowFileChooserCallback(filePathCallback, chooserIntent, captureUri)
    }

    override fun onCreateWindow(
        view: WebView?,
        isDialog: Boolean,
        isUserGesture: Boolean,
        resultMsg: Message?
    ): Boolean {
        if (!enableOAuthPopups || resultMsg == null) return false

        dismissActivePopupIfAny()

        val childWebView = WebView(activity).apply {
            WebViewConfigurator.configure(
                context = activity,
                webView = this,
                userAgentMode = BuildConfig.USER_AGENT_MODE
            )
            webViewClient = object : WebViewClient() {
                override fun onPageFinished(v: WebView?, url: String?) {
                    CookieManager.getInstance().flush()
                }
            }
            webChromeClient = object : WebChromeClient() {
                override fun onCloseWindow(window: WebView?) {
                    dismissActivePopupIfAny()
                }
            }
        }

        val dialog = Dialog(activity, android.R.style.Theme_DeviceDefault_Light_NoActionBar).apply {
            setContentView(
                childWebView,
                ViewGroup.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT,
                    ViewGroup.LayoutParams.MATCH_PARENT
                )
            )
            setOnDismissListener {
                childWebView.stopLoading()
                childWebView.destroy()
                popupWebView = null
                popupDialog = null
            }
        }

        popupWebView = childWebView
        popupDialog = dialog
        dialog.show()

        val transport = resultMsg.obj as? WebView.WebViewTransport ?: return false
        transport.webView = childWebView
        resultMsg.sendToTarget()
        return true
    }

    override fun onCloseWindow(window: WebView?) {
        dismissActivePopupIfAny()
    }

    fun hasActivePopupDialog(): Boolean = popupDialog?.isShowing == true

    fun dismissActivePopupIfAny(): Boolean {
        val dialog = popupDialog ?: return false
        if (dialog.isShowing) {
            dialog.dismiss()
            return true
        }
        return false
    }

    private fun createTempPhotoUri(): Uri? {
        return try {
            val cacheDir = File(activity.cacheDir, "camera_uploads").apply { mkdirs() }
            val imageFile = File.createTempFile("capture_", ".jpg", cacheDir)
            FileProvider.getUriForFile(
                activity,
                "${activity.packageName}.fileprovider",
                imageFile
            )
        } catch (_: Exception) {
            null
        }
    }
}

package com.arena.wrapper.webview

import android.content.ActivityNotFoundException
import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.net.Uri
import android.webkit.WebResourceError
import android.webkit.WebResourceRequest
import android.webkit.WebView
import android.webkit.WebViewClient
import androidx.browser.customtabs.CustomTabsIntent

class AppWebViewClient(
    private val context: Context,
    private val externalInCustomTabs: Boolean,
    private val onPageStartedCallback: () -> Unit,
    private val onPageFinishedCallback: () -> Unit,
    private val onMainFrameErrorCallback: (String) -> Unit
) : WebViewClient() {

    override fun onPageStarted(view: WebView?, url: String?, favicon: Bitmap?) {
        super.onPageStarted(view, url, favicon)
        onPageStartedCallback()
    }

    override fun onPageFinished(view: WebView?, url: String?) {
        super.onPageFinished(view, url)
        onPageFinishedCallback()
    }

    override fun shouldOverrideUrlLoading(view: WebView?, request: WebResourceRequest?): Boolean {
        val uri = request?.url ?: return false
        val scheme = uri.scheme?.lowercase() ?: return false

        if (scheme == "intent") {
            return handleIntentScheme(uri)
        }

        if (scheme != "http" && scheme != "https") {
            launchExternalUri(uri)
            return true
        }

        val host = uri.host?.lowercase() ?: return false
        val path = uri.path?.lowercase().orEmpty()
        if (isInternalNavigation(host, path)) {
            return false
        }

        openExternalBrowser(uri)
        return true
    }

    override fun onReceivedError(
        view: WebView?,
        request: WebResourceRequest?,
        error: WebResourceError?
    ) {
        super.onReceivedError(view, request, error)
        if (request?.isForMainFrame == true) {
            val message = error?.description?.toString()?.takeIf { it.isNotBlank() }
                ?: "Unable to reach arena.ai."
            onMainFrameErrorCallback(message)
        }
    }

    private fun isInternalNavigation(host: String, path: String): Boolean {
        if (host == "github.com" && (path.startsWith("/login") || path.startsWith("/sessions"))) {
            return true
        }
        return INTERNAL_EXACT_HOSTS.contains(host) ||
            INTERNAL_SUFFIXES.any { suffix -> host == suffix || host.endsWith(".$suffix") }
    }

    private fun openExternalBrowser(uri: Uri) {
        if (externalInCustomTabs) {
            try {
                val customTabsIntent = CustomTabsIntent.Builder()
                    .setShowTitle(true)
                    .setUrlBarHidingEnabled(true)
                    .build()
                customTabsIntent.launchUrl(context, uri)
                return
            } catch (_: Exception) {
                // Fall back to standard ACTION_VIEW intent if Custom Tabs is unavailable
            }
        }
        launchExternalUri(uri)
    }

    private fun launchExternalUri(uri: Uri) {
        try {
            val intent = Intent(Intent.ACTION_VIEW, uri).apply {
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            }
            context.startActivity(intent)
        } catch (_: ActivityNotFoundException) {
            // No handler installed for scheme
        }
    }

    private fun handleIntentScheme(uri: Uri): Boolean {
        return try {
            val parsedIntent = Intent.parseUri(uri.toString(), Intent.URI_INTENT_SCHEME)
            if (parsedIntent.resolveActivity(context.packageManager) != null) {
                parsedIntent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                context.startActivity(parsedIntent)
            } else {
                val fallbackUrl = parsedIntent.getStringExtra("browser_fallback_url")
                if (!fallbackUrl.isNullOrBlank()) {
                    openExternalBrowser(Uri.parse(fallbackUrl))
                }
            }
            true
        } catch (_: Exception) {
            true
        }
    }

    companion object {
        private val INTERNAL_EXACT_HOSTS = setOf(
            "arena.ai", "www.arena.ai", "lmarena.ai",
            "arena.ai",
            "lmarena.ai",
            "challenges.cloudflare.com",
            "aistudio.google.com",
            "makersuite.google.com",
            "accounts.google.com",
            "accounts.youtube.com",
            "myaccount.google.com",
            "console.cloud.google.com",
            "gds.google.com",
            "consent.google.com",
            "huggingface.co",
            "discord.com"
        )

        private val INTERNAL_SUFFIXES = listOf(
            "arena.ai",
            "lmarena.ai",
            "googleusercontent.com",
            "gstatic.com",
            "auth0.com",
            "supabase.co"
        )
    }
}

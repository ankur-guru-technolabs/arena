package com.arena.wrapper.webview

import android.annotation.SuppressLint
import android.content.Context
import android.os.Build
import android.webkit.CookieManager
import android.webkit.WebSettings
import android.webkit.WebView
import androidx.webkit.WebSettingsCompat
import androidx.webkit.WebViewFeature

object WebViewConfigurator {

    private const val DESKTOP_CHROME_UA =
        "Mozilla/5.0 (X11; Linux x86_64) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/131.0.0.0 Safari/537.36"

    @SuppressLint("SetJavaScriptEnabled")
    fun configure(context: Context, webView: WebView, userAgentMode: String) {
        val cookieManager = CookieManager.getInstance()
        cookieManager.setAcceptCookie(true)
        cookieManager.setAcceptThirdPartyCookies(webView, true)

        webView.settings.apply {
            javaScriptEnabled = true
            domStorageEnabled = true
            databaseEnabled = true
            javaScriptCanOpenWindowsAutomatically = true
            setSupportMultipleWindows(true)

            loadWithOverviewMode = true
            useWideViewPort = true
            builtInZoomControls = true
            displayZoomControls = false
            setSupportZoom(true)

            allowFileAccess = true
            allowContentAccess = true
            mediaPlaybackRequiresUserGesture = false
            mixedContentMode = WebSettings.MIXED_CONTENT_NEVER_ALLOW
            cacheMode = WebSettings.LOAD_DEFAULT

            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                safeBrowsingEnabled = true
            }

            userAgentString = resolveUserAgent(context, userAgentString, userAgentMode)
        }

        if (WebViewFeature.isFeatureSupported(WebViewFeature.ALGORITHMIC_DARKENING)) {
            WebSettingsCompat.setAlgorithmicDarkeningAllowed(webView.settings, true)
        }

        webView.isVerticalScrollBarEnabled = true
        webView.isHorizontalScrollBarEnabled = false
        webView.overScrollMode = WebView.OVER_SCROLL_IF_CONTENT_SCROLLS
    }

    fun resolveUserAgent(context: Context, currentUa: String, mode: String): String {
        return when (mode) {
            "desktop_mode" -> DESKTOP_CHROME_UA
            "webview_default" -> currentUa
            else -> {
                // Google OAuth and Cloudflare Turnstile reject WebViews containing "; wv" or "Version/x.y".
                // Strip WebView markers while preserving the device's Chromium engine version.
                val base = runCatching { WebSettings.getDefaultUserAgent(context) }
                    .getOrDefault(currentUa)
                base.replace("; wv", "")
                    .replace(Regex("Version/\\d+\\.\\d+\\s*"), "")
                    .replace(Regex("\\s{2,}"), " ")
                    .trim()
            }
        }
    }
}

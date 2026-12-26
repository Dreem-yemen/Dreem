package com.dreem.app

import android.annotation.SuppressLint
import android.content.Context
import android.content.Intent
import android.net.ConnectivityManager
import android.net.NetworkCapabilities
import android.net.Uri
import android.os.Bundle
import android.view.View
import android.webkit.JavascriptInterface
import android.webkit.WebChromeClient
import android.webkit.WebResourceError
import android.webkit.WebResourceRequest
import android.webkit.WebView
import android.webkit.WebViewClient
import android.widget.Button
import android.widget.LinearLayout
import androidx.activity.OnBackPressedCallback
import androidx.appcompat.app.AppCompatActivity
import androidx.core.view.ViewCompat
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat

class MainActivity : AppCompatActivity() {

    private lateinit var webView: WebView
    private lateinit var offlineView: LinearLayout
    private lateinit var loadingView: LinearLayout
    private val targetUrl = "https://t0wm.pythonanywhere.com/"

    @SuppressLint("SetJavaScriptEnabled")
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        WindowCompat.setDecorFitsSystemWindows(window, false)
        setContentView(R.layout.activity_main)

        val rootView = findViewById<View>(R.id.rootView)
        ViewCompat.setOnApplyWindowInsetsListener(rootView) { view, windowInsets ->
            val insets = windowInsets.getInsets(WindowInsetsCompat.Type.systemBars())
            view.setPadding(insets.left, insets.top, insets.right, insets.bottom)
            windowInsets
        }
        WindowCompat.getInsetsController(window, rootView).isAppearanceLightStatusBars = false

        webView = findViewById(R.id.webView)
        offlineView = findViewById(R.id.offlineView)
        loadingView = findViewById(R.id.loadingView)
        val retryBtn: Button = findViewById(R.id.retryBtn)

        webView.settings.apply {
            javaScriptEnabled = true
            domStorageEnabled = true
            databaseEnabled = true
            javaScriptCanOpenWindowsAutomatically = true
            setSupportMultipleWindows(true)
            loadsImagesAutomatically = true
            mixedContentMode = android.webkit.WebSettings.MIXED_CONTENT_NEVER_ALLOW
        }

        webView.addJavascriptInterface(ExternalLinkBridge(), "DreemExternal")
        webView.addJavascriptInterface(ExternalShareBridge(), "DreemShare")

        webView.webViewClient = object : WebViewClient() {
            override fun shouldOverrideUrlLoading(view: WebView?, request: WebResourceRequest?): Boolean {
                val url = request?.url?.toString() ?: return false
                return handleUrl(url)
            }

            @Deprecated("Deprecated in API 24")
            override fun shouldOverrideUrlLoading(view: WebView?, url: String?): Boolean {
                return if (url != null) handleUrl(url) else false
            }

            override fun onPageFinished(view: WebView?, url: String?) {
                loadingView.visibility = View.GONE
                offlineView.visibility = View.GONE
                webView.visibility = View.VISIBLE
                view?.evaluateJavascript(
                    """
                    (function() {
                        if (!window.__dreemExternalReady) {
                            window.__dreemExternalReady = true;
                            var oldOpen = window.open;
                            window.open = function(url) {
                                if (url && window.DreemExternal) {
                                    window.DreemExternal.open(url);
                                    return null;
                                }
                                return oldOpen ? oldOpen.apply(window, arguments) : null;
                            };
                            document.addEventListener('click', function(event) {
                                var a = event.target.closest ? event.target.closest('a') : null;
                                if (!a || !a.href) return;
                                var href = a.href;
                                var host = '';
                                try { host = new URL(href).hostname.toLower || ''; } catch (e) {}
                                var internal = host === 't0wm.pythonanywhere.com' || host.endsWith('.pythonanywhere.com');
                                if (!internal) {
                                    event.preventDefault();
                                    event.stopPropagation();
                                    if (window.DreemExternal) window.DreemExternal.open(href);
                                }
                            }, true);
                        }
                        if (navigator.share) {
                            navigator.share = function(data) {
                                var text = data && data.text ? data.text : '';
                                var url = data && data.url ? data.url : '';
                                if (window.DreemShare) {
                                    window.DreemShare.share(text, url);
                                    return Promise.resolve();
                                }
                                return Promise.reject(new Error('Sharing is unavailable'));
                            };
                        }
                    })();
                    """.trimIndent(),
                    null
                )
            }

            override fun onReceivedError(
                view: WebView?,
                request: WebResourceRequest?,
                error: WebResourceError?
            ) {
                if (request?.isForMainFrame == true) {
                    showOffline()
                }
            }
        }

        webView.webChromeClient = object : WebChromeClient() {
            override fun onCreateWindow(
                view: WebView?,
                isDialog: Boolean,
                isUserGesture: Boolean,
                resultMsg: android.os.Message?
            ): Boolean {
                val transport = resultMsg?.obj as? WebView.WebViewTransport
                val popup = WebView(this@MainActivity)
                popup.settings.javaScriptEnabled = true
                popup.webViewClient = object : WebViewClient() {
                    override fun shouldOverrideUrlLoading(view: WebView?, request: WebResourceRequest?): Boolean {
                        val url = request?.url?.toString() ?: return false
                        return handleUrl(url)
                    }
                    @Deprecated("Deprecated in API 24")
                    override fun shouldOverrideUrlLoading(view: WebView?, url: String?): Boolean {
                        return if (url != null) handleUrl(url) else false
                    }
                }
                transport?.webView = popup
                return transport != null
            }
        }

        webView.setDownloadListener { url, _, _, _, _ -> openExternalUrl(url) }

        retryBtn.setOnClickListener { loadSite() }

        onBackPressedDispatcher.addCallback(this, object : OnBackPressedCallback(true) {
            override fun handleOnBackPressed() {
                if (offlineView.visibility == View.VISIBLE) {
                    loadSite()
                } else if (webView.canGoBack()) {
                    webView.goBack()
                } else {
                    finish()
                }
            }
        })

        handleIncomingIntent(intent)
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        handleIncomingIntent(intent)
    }

    private fun handleIncomingIntent(intent: Intent) {
        when (intent.action) {
            Intent.ACTION_VIEW -> {
                val incomingUrl = intent.dataString
                if (!incomingUrl.isNullOrBlank()) loadSite(incomingUrl) else loadSite()
            }
            Intent.ACTION_SEND -> {
                val sharedText = intent.getStringExtra(Intent.EXTRA_TEXT)
                    ?: intent.getStringExtra(Intent.EXTRA_TITLE)
                val url = Regex("https?://\\S+").find(sharedText.orEmpty())?.value
                if (!url.isNullOrBlank()) loadSite(url) else loadSite()
            }
            else -> loadSite()
        }
    }

    private fun handleUrl(url: String): Boolean {
        val uri = Uri.parse(url)
        val scheme = uri.scheme?.lowercase().orEmpty()
        val host = uri.host?.lowercase().orEmpty()

        val isInternal = scheme in listOf("http", "https") &&
            (host == "t0wm.pythonanywhere.com" || host.endsWith(".pythonanywhere.com"))

        if (isInternal) return false

        if (scheme.isBlank() || scheme == "javascript" || scheme == "data" || scheme == "blob") {
            return false
        }

        openExternalUrl(url)
        return true
    }

    private fun openExternalUrl(url: String) {
        val uri = Uri.parse(url)
        val intent = if (uri.scheme?.lowercase() == "intent") {
            Intent.parseUri(url, Intent.URI_INTENT_SCHEME or Intent.URI_ALLOW_UNSAFE)
        } else {
            Intent(Intent.ACTION_VIEW, uri)
        }

        intent.addCategory(Intent.CATEGORY_BROWSABLE)
        intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)

        val fallback = Intent(Intent.ACTION_VIEW, Uri.parse(
            if (uri.scheme?.lowercase() == "http" || uri.scheme?.lowercase() == "https") url
            else "https://www.google.com/search?q=${Uri.encode(url)}"
        ))

        val chooser = Intent.createChooser(intent, "افتح الرابط باستخدام")
        if (intent.resolveActivity(packageManager) != null) {
            startActivity(chooser)
        } else if (fallback.resolveActivity(packageManager) != null) {
            startActivity(fallback)
        }
    }

    private fun loadSite(url: String = targetUrl) {
        offlineView.visibility = View.GONE
        loadingView.visibility = View.VISIBLE
        webView.visibility = View.VISIBLE
        webView.loadUrl(url)
    }

    private fun showOffline() {
        loadingView.visibility = View.GONE
        webView.visibility = View.GONE
        offlineView.visibility = View.VISIBLE
    }

    private inner class ExternalLinkBridge {
        @JavascriptInterface
        fun open(url: String?) {
            if (!url.isNullOrBlank()) runOnUiThread { openExternalUrl(url) }
        }
    }

    private inner class ExternalShareBridge {
        @JavascriptInterface
        fun share(text: String?, url: String?) {
            val message = buildString {
                if (!text.isNullOrBlank()) append(text)
                if (!url.isNullOrBlank()) {
                    if (isNotEmpty()) append("\n")
                    append(url)
                }
            }.ifBlank { targetUrl }

            val shareIntent = Intent(Intent.ACTION_SEND).apply {
                type = "text/plain"
                putExtra(Intent.EXTRA_TEXT, message)
            }
            runOnUiThread {
                startActivity(Intent.createChooser(shareIntent, "شارك باستخدام"))
            }
        }
    }
}

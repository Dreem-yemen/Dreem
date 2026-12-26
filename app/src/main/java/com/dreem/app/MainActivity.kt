package com.dreem.app

import android.annotation.SuppressLint
import android.content.Intent
import android.net.Uri
import android.os.Bundle
import android.view.View
import android.webkit.JavascriptInterface
import android.webkit.WebChromeClient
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
                return handleUrl(request?.url?.toString().orEmpty())
            }

            @Deprecated("Deprecated in API 24")
            override fun shouldOverrideUrlLoading(view: WebView?, url: String?): Boolean {
                return handleUrl(url.orEmpty())
            }

            override fun onPageFinished(view: WebView?, url: String?) {
                loadingView.visibility = View.GONE
                offlineView.visibility = View.GONE
                webView.visibility = View.VISIBLE

                view?.evaluateJavascript(
                    """
                    (function() {
                        if (window.__dreemExternalReady) return;
                        window.__dreemExternalReady = true;

                        window.open = function(url) {
                            if (url && window.DreemExternal) {
                                window.DreemExternal.open(url);
                            }
                            return null;
                        };

                        document.addEventListener('click', function(event) {
                            var element = event.target;
                            if (!element || !element.closest) return;
                            var link = element.closest('a');
                            if (!link || !link.href) return;

                            var href = link.href;
                            if (!window.DreemExternal) return;

                            var scheme = '';
                            var host = '';
                            try {
                                var parsed = new URL(href);
                                scheme = parsed.protocol.toLowerCase().replace(':', '');
                                host = parsed.hostname.toLowerCase();
                            } catch (e) {}

                            var externalApp = scheme === 'whatsapp' || scheme === 'tg' ||
                                scheme === 'intent' ||
                                host === 'wa.me' || host.endsWith('.whatsapp.com') ||
                                host === 't.me' || host.endsWith('.telegram.org') ||
                                host === 'm.me' || host.endsWith('.facebook.com') ||
                                host.endsWith('.messenger.com') ||
                                host.endsWith('.instagram.com');

                            if (externalApp) {
                                event.preventDefault();
                                event.stopPropagation();
                                window.DreemExternal.open(href);
                            }
                        }, true);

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
                popup.settings.domStorageEnabled = true
                popup.webViewClient = object : WebViewClient() {
                    override fun shouldOverrideUrlLoading(view: WebView?, request: WebResourceRequest?): Boolean {
                        return handleUrl(request?.url?.toString().orEmpty())
                    }
                    @Deprecated("Deprecated in API 24")
                    override fun shouldOverrideUrlLoading(view: WebView?, url: String?): Boolean {
                        return handleUrl(url.orEmpty())
                    }
                }
                transport?.webView = popup
                return transport != null
            }
        }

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

        loadSite()
    }

    private fun handleUrl(url: String): Boolean {
        if (url.isBlank()) return true

        val uri = Uri.parse(url)
        val scheme = uri.scheme?.lowercase().orEmpty()

        if (scheme == "http" || scheme == "https") {
            if (isExternalAppUrl(url)) {
                openExternalUrl(url)
                return true
            }
            // Normal web pages, including cart and internal routes, stay in WebView.
            return false
        }

        if (scheme == "javascript" || scheme == "data" || scheme == "blob") return false

        openExternalUrl(url)
        return true
    }

    private fun isExternalAppUrl(url: String): Boolean {
        val uri = Uri.parse(url)
        val scheme = uri.scheme?.lowercase().orEmpty()
        val host = uri.host?.lowercase().orEmpty()

        if (scheme == "whatsapp" || scheme == "tg" || scheme == "intent") return true

        return host == "wa.me" ||
            host == "api.whatsapp.com" || host.endsWith(".whatsapp.com") ||
            host == "t.me" || host == "telegram.me" || host.endsWith(".telegram.org") ||
            host == "m.me" || host.endsWith(".facebook.com") || host.endsWith(".messenger.com") ||
            host.endsWith(".instagram.com")
    }

    private fun openExternalUrl(url: String) {
        val uri = Uri.parse(url)
        val scheme = uri.scheme?.lowercase().orEmpty()

        val directAppIntent: Intent? = when {
            scheme == "whatsapp" || hostMatches(uri, listOf("wa.me", "api.whatsapp.com", "whatsapp.com")) -> {
                Intent(Intent.ACTION_VIEW, uri).apply { setPackage("com.whatsapp") }
            }
            scheme == "tg" || hostMatches(uri, listOf("t.me", "telegram.me", "telegram.org")) -> {
                Intent(Intent.ACTION_VIEW, uri).apply { setPackage("org.telegram.messenger") }
            }
            hostMatches(uri, listOf("m.me", "facebook.com", "messenger.com", "fb.com")) -> {
                Intent(Intent.ACTION_VIEW, uri).apply { setPackage("com.facebook.katana") }
            }
            hostMatches(uri, listOf("instagram.com")) -> {
                Intent(Intent.ACTION_VIEW, uri).apply { setPackage("com.instagram.android") }
            }
            else -> null
        }

        if (directAppIntent != null && directAppIntent.resolveActivity(packageManager) != null) {
            directAppIntent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            startActivity(directAppIntent)
            return
        }

        val fallbackIntent = if (scheme == "intent") {
            Intent.parseUri(url, Intent.URI_INTENT_SCHEME or Intent.URI_ALLOW_UNSAFE)
        } else {
            Intent(Intent.ACTION_VIEW, uri)
        }

        fallbackIntent.addCategory(Intent.CATEGORY_BROWSABLE)
        fallbackIntent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        if (fallbackIntent.resolveActivity(packageManager) != null) {
            startActivity(Intent.createChooser(fallbackIntent, "افتح الرابط باستخدام"))
        }
    }

    private fun hostMatches(uri: Uri, hosts: List<String>): Boolean {
        val host = uri.host?.lowercase().orEmpty()
        return hosts.any { host == it || host.endsWith("." + it) }
    }

    private fun loadSite(url: String = targetUrl) {
        offlineView.visibility = View.GONE
        loadingView.visibility = View.VISIBLE
        webView.visibility = View.VISIBLE
        webView.loadUrl(url)
    }

    private inner class ExternalLinkBridge {
        @JavascriptInterface
        fun open(url: String?) {
            if (url.isNullOrBlank()) return
            runOnUiThread {
                if (isExternalAppUrl(url)) {
                    openExternalUrl(url)
                } else {
                    webView.loadUrl(url)
                }
            }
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

            val intent = Intent(Intent.ACTION_SEND).apply {
                type = "text/plain"
                putExtra(Intent.EXTRA_TEXT, message)
            }
            runOnUiThread { startActivity(Intent.createChooser(intent, "شارك باستخدام")) }
        }
    }
}

package com.dreem.app

import android.annotation.SuppressLint
import android.content.Context
import android.content.Intent
import android.net.ConnectivityManager
import android.net.NetworkCapabilities
import android.net.Uri
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.view.View
import android.webkit.DownloadListener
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
            allowFileAccess = false
            allowContentAccess = false
        }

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
                val urlRequest = view?.hitTestResult
                val requestUrl = urlRequest?.extra

                if (!requestUrl.isNullOrBlank()) {
                    if (handleUrl(requestUrl)) return false
                }

                transport?.webView = view
                return resultMsg != null
            }
        }

        webView.setDownloadListener(DownloadListener { url, _, _, _, _ ->
            openExternalUrl(url)
        })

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
        val uri = Uri.parse(url)

        return when (uri.scheme?.lowercase()) {
            "http", "https" -> {
                val host = uri.host?.lowercase().orEmpty()
                if (host == "t0wm.pythonanywhere.com" ||
                    host.endsWith(".pythonanywhere.com")
                ) {
                    false
                } else {
                    openExternalUrl(url)
                    true
                }
            }
            "mailto", "tel", "sms", "geo", "intent", "whatsapp", "tg", "fb", "market" -> {
                openExternalUrl(url)
                true
            }
            else -> {
                if (url.startsWith("javascript:") || url.startsWith("blob:") || url.startsWith("data:")) {
                    false
                } else {
                    openExternalUrl(url)
                    true
                }
            }
        }
    }

    private fun openExternalUrl(url: String) {
        val uri = Uri.parse(url)
        val intent = if (uri.scheme?.lowercase() == "intent") {
            Intent.parseUri(url, Intent.URI_INTENT_SCHEME)
        } else {
            Intent(Intent.ACTION_VIEW, uri)
        }

        intent.addCategory(Intent.CATEGORY_BROWSABLE)
        intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)

        if (intent.resolveActivity(packageManager) != null) {
            startActivity(Intent.createChooser(intent, "افتح الرابط باستخدام"))
        }
    }

    private fun loadSite() {
        offlineView.visibility = View.GONE
        loadingView.visibility = View.VISIBLE
        webView.visibility = View.VISIBLE
        webView.loadUrl(targetUrl)
    }

    private fun showOffline() {
        Handler(Looper.getMainLooper()).postDelayed({
            if (!isOnline()) {
                loadingView.visibility = View.GONE
                webView.visibility = View.GONE
                offlineView.visibility = View.VISIBLE
            }
        }, 400)
    }

    private fun isOnline(): Boolean {
        val cm = getSystemService(Context.CONNECTIVITY_SERVICE) as ConnectivityManager
        val network = cm.activeNetwork ?: return false
        val caps = cm.getNetworkCapabilities(network) ?: return false
        return caps.hasCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET)
    }
}

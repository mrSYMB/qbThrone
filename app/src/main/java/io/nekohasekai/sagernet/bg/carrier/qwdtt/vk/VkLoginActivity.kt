package io.nekohasekai.sagernet.bg.carrier.qwdtt.vk

import android.annotation.SuppressLint
import android.content.Intent
import android.graphics.Bitmap
import android.net.Uri
import android.net.http.SslError
import android.os.Bundle
import android.view.Menu
import android.view.MenuItem
import android.view.View
import android.webkit.CookieManager
import android.webkit.SslErrorHandler
import android.webkit.WebChromeClient
import android.webkit.WebResourceRequest
import android.webkit.WebSettings
import android.webkit.WebView
import android.webkit.WebViewClient
import android.widget.ProgressBar
import android.widget.TextView
import androidx.lifecycle.lifecycleScope
import io.nekohasekai.sagernet.R
import io.nekohasekai.sagernet.ui.ThemedActivity
import kotlinx.coroutines.launch

/**
 * VK sign-in WebView. Once the session cookie appears the activity fetches a
 * web access token and stores it for the qWDTT carrier.
 */
class VkLoginActivity : ThemedActivity(R.layout.activity_vk_login) {

    companion object {
        const val EXTRA_RETRY_URL = "retryUrl"
    }

    private lateinit var webView: WebView
    private lateinit var status: TextView
    private lateinit var progress: ProgressBar
    private var finishing = false
    private var attempt = 0

    @SuppressLint("SetJavaScriptEnabled")
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setSupportActionBar(findViewById(R.id.toolbar))
        supportActionBar?.apply {
            title = "Sign in to VK"
            setDisplayHomeAsUpEnabled(true)
        }
        status = findViewById(R.id.vk_status)
        progress = findViewById(R.id.vk_progress)
        webView = findViewById(R.id.vk_webview)

        CookieManager.getInstance().apply {
            setAcceptCookie(true)
            setAcceptThirdPartyCookies(webView, true)
        }
        webView.settings.apply {
            javaScriptEnabled = true
            domStorageEnabled = true
            databaseEnabled = true
            loadWithOverviewMode = true
            useWideViewPort = true
            cacheMode = WebSettings.LOAD_DEFAULT
            mixedContentMode = WebSettings.MIXED_CONTENT_COMPATIBILITY_MODE
            userAgentString = WebSettings.getDefaultUserAgent(this@VkLoginActivity)
        }
        webView.webChromeClient = WebChromeClient()
        webView.webViewClient = object : WebViewClient() {
            override fun onPageStarted(view: WebView?, url: String?, favicon: Bitmap?) {
                progress.visibility = View.VISIBLE
                status.text = "Loading…"
            }

            override fun onPageFinished(view: WebView?, url: String?) {
                progress.visibility = View.GONE
                if (finishing) return
                if (VkSession.hasSession(this@VkLoginActivity)) {
                    status.text = "Signed in, getting the access token…"
                    requestToken()
                } else {
                    status.text = "Sign in to your VK account"
                }
            }

            override fun shouldOverrideUrlLoading(
                view: WebView?,
                request: WebResourceRequest?,
            ): Boolean {
                val url = request?.url?.toString().orEmpty()
                if (url.startsWith("vk://") || url.startsWith("intent://")) {
                    runCatching {
                        startActivity(Intent.parseUri(url, Intent.URI_INTENT_SCHEME))
                    }
                    return true
                }
                return false
            }

            override fun onReceivedSslError(
                view: WebView?,
                handler: SslErrorHandler?,
                error: SslError?,
            ) {
                val host = error?.url?.let { Uri.parse(it).host }.orEmpty()
                if (host.endsWith("vk.com") || host.endsWith("vk.ru") || host.endsWith("okcdn.ru")) {
                    handler?.proceed()
                } else {
                    handler?.cancel()
                }
            }
        }
        if (savedInstanceState != null) {
            webView.restoreState(savedInstanceState)
        } else {
            loadLoginPage()
        }
    }

    private fun loadLoginPage() {
        val retry = intent.getStringExtra(EXTRA_RETRY_URL)
        if (!retry.isNullOrBlank()) {
            webView.loadUrl(retry)
            return
        }
        val url = when (attempt) {
            0 -> "https://m.vk.ru/login"
            1 -> "https://m.vk.ru/"
            else -> "https://vk.ru/login"
        }
        webView.loadUrl(url)
    }

    private fun requestToken() {
        if (finishing) return
        finishing = true
        lifecycleScope.launch {
            val result = VkSession.token(this@VkLoginActivity, forceRefresh = true)
            if (result != null) {
                status.text = "Done"
                setResult(RESULT_OK)
                finish()
            } else {
                finishing = false
                attempt++
                status.text = "VK session exists, but no token was received. Tap Done or sign in again."
            }
        }
    }

    override fun onCreateOptionsMenu(menu: Menu): Boolean {
        menu.add(Menu.NONE, 1, Menu.NONE, "Done")
        return true
    }

    override fun onOptionsItemSelected(item: MenuItem): Boolean {
        if (item.itemId == android.R.id.home) {
            finish()
            return true
        }
        if (item.itemId == 1) {
            if (VkSession.hasSession(this)) {
                status.text = "Getting the access token…"
                requestToken()
            } else {
                attempt++
                loadLoginPage()
            }
            return true
        }
        return super.onOptionsItemSelected(item)
    }

    override fun onSaveInstanceState(outState: Bundle) {
        super.onSaveInstanceState(outState)
        webView.saveState(outState)
    }

    override fun onDestroy() {
        runCatching {
            webView.stopLoading()
            webView.destroy()
        }
        super.onDestroy()
    }
}

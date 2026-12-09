package com.example.torboxmanager

import android.content.ActivityNotFoundException
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Bundle
import android.view.View
import android.view.inputmethod.EditorInfo
import android.view.inputmethod.InputMethodManager
import android.webkit.CookieManager
import android.webkit.ValueCallback
import android.webkit.WebChromeClient
import android.webkit.WebResourceError
import android.webkit.WebResourceRequest
import android.webkit.WebSettings
import android.webkit.WebView
import android.webkit.WebViewClient
import android.widget.Button
import android.widget.EditText
import android.widget.ProgressBar
import android.widget.TextView
import android.widget.Toast
import androidx.activity.OnBackPressedCallback
import androidx.activity.result.contract.ActivityResultContracts
import androidx.appcompat.app.AppCompatActivity

class MainActivity : AppCompatActivity() {

    companion object {
        const val ACTION_CHANGE_SERVER = "com.example.torboxmanager.CHANGE_SERVER"
        private const val KEY_URL = "server_url"
    }

    private lateinit var web: WebView
    private lateinit var progress: ProgressBar
    private lateinit var setup: View
    private lateinit var errorView: View
    private lateinit var errorText: TextView
    private lateinit var urlInput: EditText
    private lateinit var urlError: TextView
    private lateinit var cancelBtn: Button

    private val prefs by lazy { getSharedPreferences("settings", MODE_PRIVATE) }
    private val savedUrl: String? get() = prefs.getString(KEY_URL, null)

    private var serverHost: String? = null
    private var loadFailed = false
    private var fileCallback: ValueCallback<Array<Uri>>? = null

    private val fileLauncher =
        registerForActivityResult(ActivityResultContracts.StartActivityForResult()) { result ->
            fileCallback?.onReceiveValue(
                WebChromeClient.FileChooserParams.parseResult(result.resultCode, result.data)
            )
            fileCallback = null
        }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_main)

        web = findViewById(R.id.web)
        progress = findViewById(R.id.progress)
        setup = findViewById(R.id.setup)
        errorView = findViewById(R.id.errorView)
        errorText = findViewById(R.id.errorText)
        urlInput = findViewById(R.id.urlInput)
        urlError = findViewById(R.id.urlError)
        cancelBtn = findViewById(R.id.cancelBtn)

        configureWebView()

        findViewById<Button>(R.id.connectBtn).setOnClickListener { submit() }
        cancelBtn.setOnClickListener { loadServer() }
        findViewById<Button>(R.id.retryBtn).setOnClickListener { loadServer() }
        findViewById<Button>(R.id.changeBtn).setOnClickListener { showSetup() }
        urlInput.setOnEditorActionListener { _, actionId, _ ->
            if (actionId == EditorInfo.IME_ACTION_GO) {
                submit()
                true
            } else false
        }

        onBackPressedDispatcher.addCallback(this, object : OnBackPressedCallback(true) {
            override fun handleOnBackPressed() {
                when {
                    setup.visibility == View.VISIBLE && savedUrl != null -> loadServer()
                    web.visibility == View.VISIBLE && web.canGoBack() -> web.goBack()
                    else -> {
                        isEnabled = false
                        onBackPressedDispatcher.onBackPressed()
                    }
                }
            }
        })

        if (intent?.action == ACTION_CHANGE_SERVER || savedUrl == null) showSetup() else loadServer()
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        if (intent.action == ACTION_CHANGE_SERVER) showSetup()
    }

    override fun onPause() {
        web.onPause()
        super.onPause()
    }

    override fun onResume() {
        super.onResume()
        web.onResume()
    }

    override fun onDestroy() {
        fileCallback?.onReceiveValue(null)
        fileCallback = null
        web.destroy()
        super.onDestroy()
    }

    // ---- Screens ----

    private fun showSetup() {
        web.visibility = View.GONE
        errorView.visibility = View.GONE
        progress.visibility = View.GONE
        setup.visibility = View.VISIBLE
        urlError.visibility = View.GONE
        urlInput.setText(savedUrl ?: "https://")
        urlInput.setSelection(urlInput.text.length)
        cancelBtn.visibility = if (savedUrl != null) View.VISIBLE else View.GONE
    }

    private fun showError(message: String) {
        web.visibility = View.INVISIBLE
        setup.visibility = View.GONE
        errorText.text = message
        errorView.visibility = View.VISIBLE
    }

    private fun submit() {
        val url = normalize(urlInput.text.toString())
        if (url == null) {
            urlError.visibility = View.VISIBLE
            return
        }
        (getSystemService(Context.INPUT_METHOD_SERVICE) as InputMethodManager)
            .hideSoftInputFromWindow(urlInput.windowToken, 0)
        if (url != savedUrl) {
            prefs.edit().putString(KEY_URL, url).apply()
            web.clearHistory()
        }
        loadServer()
    }

    private fun loadServer() {
        val url = savedUrl ?: return showSetup()
        serverHost = Uri.parse(url).host
        loadFailed = false
        setup.visibility = View.GONE
        errorView.visibility = View.GONE
        web.visibility = View.VISIBLE
        web.loadUrl(url)
    }

    private fun normalize(raw: String): String? {
        var s = raw.trim().trimEnd('/')
        if (s.isEmpty()) return null
        if (!s.contains("://")) s = "https://$s"
        val uri = Uri.parse(s)
        if ((uri.scheme != "http" && uri.scheme != "https") || uri.host.isNullOrEmpty()) return null
        return s
    }

    private fun openExternal(uri: Uri) {
        try {
            startActivity(Intent(Intent.ACTION_VIEW, uri))
        } catch (_: ActivityNotFoundException) {
            Toast.makeText(this, R.string.no_app, Toast.LENGTH_SHORT).show()
        }
    }

    // ---- WebView ----

    private fun configureWebView() {
        CookieManager.getInstance().setAcceptCookie(true)

        with(web.settings) {
            javaScriptEnabled = true
            domStorageEnabled = true
            mediaPlaybackRequiresUserGesture = false
            allowFileAccess = false
            allowContentAccess = true
            mixedContentMode = WebSettings.MIXED_CONTENT_COMPATIBILITY_MODE
        }

        web.webViewClient = object : WebViewClient() {
            override fun shouldOverrideUrlLoading(view: WebView, request: WebResourceRequest): Boolean {
                val uri = request.url
                val isHttp = uri.scheme == "http" || uri.scheme == "https"
                if (isHttp && uri.host.equals(serverHost, ignoreCase = true)) return false
                // Other sites, magnet: links, etc. open in the matching external app.
                openExternal(uri)
                return true
            }

            override fun onPageFinished(view: WebView, url: String?) {
                progress.visibility = View.GONE
                if (!loadFailed) web.visibility = View.VISIBLE
            }

            override fun onReceivedError(
                view: WebView,
                request: WebResourceRequest,
                error: WebResourceError
            ) {
                if (request.isForMainFrame) {
                    loadFailed = true
                    showError("Couldn't reach $serverHost\n\n${error.description}")
                }
            }
        }

        web.webChromeClient = object : WebChromeClient() {
            override fun onProgressChanged(view: WebView, newProgress: Int) {
                progress.progress = newProgress
                progress.visibility = if (newProgress < 100) View.VISIBLE else View.GONE
            }

            override fun onShowFileChooser(
                webView: WebView,
                callback: ValueCallback<Array<Uri>>,
                params: FileChooserParams
            ): Boolean {
                fileCallback?.onReceiveValue(null)
                fileCallback = callback
                return try {
                    fileLauncher.launch(params.createIntent())
                    true
                } catch (_: ActivityNotFoundException) {
                    fileCallback = null
                    callback.onReceiveValue(null)
                    false
                }
            }
        }

        // Download links open in the browser / a download app.
        web.setDownloadListener { url, _, _, _, _ -> openExternal(Uri.parse(url)) }
    }
}

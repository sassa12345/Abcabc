package com.example.ui.components

import android.annotation.SuppressLint
import android.content.Context
import android.graphics.Bitmap
import android.graphics.Color
import android.graphics.drawable.GradientDrawable
import android.net.Uri
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.util.TypedValue
import android.view.Gravity
import android.view.MotionEvent
import android.view.View
import android.webkit.CookieManager
import android.webkit.RenderProcessGoneDetail
import android.webkit.WebChromeClient
import android.webkit.WebResourceError
import android.webkit.WebResourceRequest
import android.webkit.WebSettings
import android.webkit.WebView
import android.webkit.WebViewClient
import android.widget.Button
import android.widget.FrameLayout
import android.widget.LinearLayout
import android.widget.TextView
import com.example.R

private val NGROK_HEADERS = mapOf("ngrok-skip-browser-warning" to "true")
private const val NGROK_BYPASS_USER_AGENT = "DualView/1.0 (Linux; Android; Mobile)"
private const val MAX_CONSECUTIVE_RENDERER_RECOVERIES = 3
private val RETRY_DELAYS_MS = longArrayOf(2_000L, 5_000L, 10_000L, 20_000L, 30_000L)

private fun isNgrokHost(url: String): Boolean {
  val host = Uri.parse(url).host?.lowercase() ?: return false
  return host.endsWith("ngrok-free.app") ||
    host.endsWith("ngrok.io") ||
    host.endsWith("ngrok.app")
}

private fun buildHeadersForUrl(url: String): Map<String, String> {
  return if (isNgrokHost(url)) NGROK_HEADERS else emptyMap()
}

@SuppressLint("SetJavaScriptEnabled", "ClickableViewAccessibility", "ViewConstructor")
class DedicatedWebPaneView(
  context: Context,
  private val initialUrl: String,
  private val recoveryStaggerMs: Long = 0L,
  private val onTouched: () -> Unit,
  private val onRequestAppRestart: () -> Unit,
) : FrameLayout(context) {

  var webView: WebView
    private set

  private val mainHandler = Handler(Looper.getMainLooper())
  private val errorOverlay: LinearLayout
  private val errorDetailText: TextView

  private var consecutiveRendererRecoveries = 0
  private var retryAttempt = 0
  private var isInErrorState = false
  private var isDisposed = false

  private val pendingRetryRunnable = Runnable {
    if (!isDisposed && isInErrorState) {
      reloadNow(resetBackoff = false)
    }
  }

  private val pendingRendererRecreateRunnable = Runnable {
    if (!isDisposed) {
      recreateWebView()
    }
  }

  init {
    setBackgroundColor(Color.BLACK)

    webView = createConfiguredWebView(context)
    addView(webView, LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.MATCH_PARENT))

    val dp = { value: Int ->
      TypedValue.applyDimension(
          TypedValue.COMPLEX_UNIT_DIP,
          value.toFloat(),
          resources.displayMetrics,
        )
        .toInt()
    }

    errorDetailText =
      TextView(context).apply {
        setTextColor(0xFFA1A1AA.toInt())
        textSize = 12f
        gravity = Gravity.CENTER
        visibility = View.GONE
      }

    val titleText =
      TextView(context).apply {
        text = context.getString(R.string.error_load_failed)
        setTextColor(0xFFF2F2F7.toInt())
        textSize = 16f
        gravity = Gravity.CENTER
      }

    val retryBg =
      GradientDrawable().apply {
        setColor(0xFF26C6DA.toInt())
        cornerRadius = dp(24).toFloat()
      }

    val retryButton =
      Button(context).apply {
        text = context.getString(R.string.action_retry)
        setTextColor(Color.BLACK)
        isAllCaps = false
        background = retryBg
        minimumWidth = dp(120)
        minimumHeight = dp(48)
        setPadding(dp(24), dp(10), dp(24), dp(10))
        setOnClickListener {
          consecutiveRendererRecoveries = 0
          reloadNow(resetBackoff = true)
        }
      }

    errorOverlay =
      LinearLayout(context).apply {
        orientation = LinearLayout.VERTICAL
        gravity = Gravity.CENTER
        setBackgroundColor(0xFF0E0E10.toInt())
        setPadding(dp(24), dp(24), dp(24), dp(24))
        visibility = View.GONE
        addView(titleText)
        addView(
          errorDetailText,
          LinearLayout.LayoutParams(
              LinearLayout.LayoutParams.WRAP_CONTENT,
              LinearLayout.LayoutParams.WRAP_CONTENT,
            )
            .apply { topMargin = dp(6) },
        )
        addView(
          retryButton,
          LinearLayout.LayoutParams(
              LinearLayout.LayoutParams.WRAP_CONTENT,
              LinearLayout.LayoutParams.WRAP_CONTENT,
            )
            .apply { topMargin = dp(16) },
        )
      }

    addView(errorOverlay, LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.MATCH_PARENT))

    webView.loadUrl(initialUrl, buildHeadersForUrl(initialUrl))
  }

  @SuppressLint("SetJavaScriptEnabled", "ClickableViewAccessibility")
  private fun createConfiguredWebView(context: Context): WebView {
    return WebView(context).apply {
      layoutParams = LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.MATCH_PARENT)
      setBackgroundColor(Color.WHITE)
      overScrollMode = View.OVER_SCROLL_NEVER
      isVerticalScrollBarEnabled = false
      isHorizontalScrollBarEnabled = false

      if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
        setRendererPriorityPolicy(WebView.RENDERER_PRIORITY_IMPORTANT, false)
      }

      CookieManager.getInstance().setAcceptCookie(true)
      CookieManager.getInstance().setAcceptThirdPartyCookies(this, true)

      settings.apply {
        javaScriptEnabled = true
        domStorageEnabled = true
        databaseEnabled = false
        allowFileAccess = false
        allowContentAccess = false
        setGeolocationEnabled(false)
        useWideViewPort = true
        loadWithOverviewMode = true
        offscreenPreRaster = false
        mediaPlaybackRequiresUserGesture = false
        mixedContentMode = WebSettings.MIXED_CONTENT_ALWAYS_ALLOW
        setSupportZoom(false)
        builtInZoomControls = false
        displayZoomControls = false
        javaScriptCanOpenWindowsAutomatically = false
        setSupportMultipleWindows(false)
        cacheMode = WebSettings.LOAD_DEFAULT
        if (isNgrokHost(initialUrl)) {
          userAgentString = NGROK_BYPASS_USER_AGENT
        }
      }

      setOnTouchListener { _, event ->
        if (event.action == MotionEvent.ACTION_DOWN) {
          onTouched()
        }
        false
      }

      webChromeClient = WebChromeClient()

      webViewClient =
        object : WebViewClient() {
          override fun shouldOverrideUrlLoading(
            view: WebView?,
            request: WebResourceRequest?,
          ): Boolean {
            val targetUri = request?.url ?: return false
            val scheme = targetUri.scheme?.lowercase()
            if (scheme != "http" && scheme != "https") {
              return true
            }
            val targetUrl = targetUri.toString()
            if (!request.isRedirect && isNgrokHost(targetUrl)) {
              view?.loadUrl(targetUrl, NGROK_HEADERS)
              return true
            }
            return false
          }

          override fun onPageStarted(view: WebView?, url: String?, favicon: Bitmap?) {
            isInErrorState = false
            hideError()
          }

          override fun onPageFinished(view: WebView?, url: String?) {
            if (!isInErrorState) {
              retryAttempt = 0
              consecutiveRendererRecoveries = 0
            }
          }

          override fun onReceivedError(
            view: WebView?,
            request: WebResourceRequest?,
            error: WebResourceError?,
          ) {
            if (request?.isForMainFrame != true) return
            val desc = error?.description?.toString().orEmpty()
            if (desc.contains("ERR_ABORTED", ignoreCase = true)) return

            val code = error?.errorCode
            val detail =
              when {
                desc.isNotBlank() && code != null -> "$desc ($code)"
                desc.isNotBlank() -> desc
                else -> null
              }
            showErrorAndScheduleRetry(detail)
          }

          override fun onRenderProcessGone(
            view: WebView?,
            detail: RenderProcessGoneDetail?,
          ): Boolean {
            if (isDisposed) return true
            if (consecutiveRendererRecoveries < MAX_CONSECUTIVE_RENDERER_RECOVERIES) {
              consecutiveRendererRecoveries++
              showError(context.getString(R.string.status_reconnecting))
              mainHandler.removeCallbacks(pendingRendererRecreateRunnable)
              mainHandler.postDelayed(
                pendingRendererRecreateRunnable,
                1_200L + recoveryStaggerMs,
              )
            } else {
              onRequestAppRestart()
            }
            return true
          }
        }
    }
  }

  private fun recreateWebView() {
    if (isDisposed) return
    val old = webView
    removeView(old)
    old.stopLoading()
    old.destroy()

    val fresh = createConfiguredWebView(context)
    webView = fresh
    addView(fresh, 0, LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.MATCH_PARENT))
    isInErrorState = false
    hideError()
    fresh.loadUrl(initialUrl, buildHeadersForUrl(initialUrl))
  }

  private fun reloadNow(resetBackoff: Boolean) {
    if (isDisposed) return
    mainHandler.removeCallbacks(pendingRetryRunnable)
    if (resetBackoff) {
      retryAttempt = 0
    }
    isInErrorState = false
    hideError()
    webView.loadUrl(initialUrl, buildHeadersForUrl(initialUrl))
  }

  private fun showErrorAndScheduleRetry(detail: String?) {
    isInErrorState = true
    showError(detail)
    val delayMs = RETRY_DELAYS_MS[retryAttempt.coerceAtMost(RETRY_DELAYS_MS.lastIndex)]
    retryAttempt++
    mainHandler.removeCallbacks(pendingRetryRunnable)
    mainHandler.postDelayed(pendingRetryRunnable, delayMs)
  }

  private fun showError(detail: String?) {
    if (!detail.isNullOrBlank()) {
      errorDetailText.text = detail
      errorDetailText.visibility = View.VISIBLE
    } else {
      errorDetailText.visibility = View.GONE
    }
    errorOverlay.visibility = View.VISIBLE
  }

  private fun hideError() {
    errorOverlay.visibility = View.GONE
  }

  fun onNetworkAvailable() {
    if (!isDisposed && isInErrorState) {
      reloadNow(resetBackoff = true)
    }
  }

  fun trimRamCache() {
    if (!isDisposed) {
      webView.clearCache(false)
    }
  }

  fun onHostResume() {
    if (!isDisposed) {
      webView.onResume()
      if (isInErrorState) {
        reloadNow(resetBackoff = true)
      }
    }
  }

  fun onHostPause() {
    if (!isDisposed) {
      webView.onPause()
    }
  }

  fun dispose() {
    isDisposed = true
    mainHandler.removeCallbacksAndMessages(null)
    webView.stopLoading()
    webView.destroy()
  }
}

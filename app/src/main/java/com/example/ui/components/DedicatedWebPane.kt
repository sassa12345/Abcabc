package com.example.ui.components

import android.annotation.SuppressLint
import android.graphics.Bitmap
import android.net.Uri
import android.os.Build
import android.view.MotionEvent
import android.view.View
import android.view.ViewGroup
import android.webkit.CookieManager
import android.webkit.MimeTypeMap
import android.webkit.RenderProcessGoneDetail
import android.webkit.WebChromeClient
import android.webkit.WebResourceError
import android.webkit.WebResourceRequest
import android.webkit.WebResourceResponse
import android.webkit.WebSettings
import android.webkit.WebView
import android.webkit.WebViewClient
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.outlined.Warning
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import com.example.R
import com.example.ui.theme.PureBlack
import java.io.ByteArrayInputStream
import java.net.HttpURLConnection
import java.net.URL

private val NGROK_HEADERS = mapOf("ngrok-skip-browser-warning" to "true")
private const val MAX_AUTO_RENDERER_RECOVERIES = 2

private fun isNgrokHost(url: String): Boolean {
  val host = Uri.parse(url).host?.lowercase() ?: return false
  return host.endsWith("ngrok-free.app") ||
    host.endsWith("ngrok.io") ||
    host.endsWith("ngrok.app")
}

private fun buildHeadersForUrl(url: String): Map<String, String> {
  return if (isNgrokHost(url)) NGROK_HEADERS else emptyMap()
}

private fun guessMimeTypeFromUrl(url: String): String? {
  val ext = Uri.parse(url).path?.substringAfterLast('.', "")?.lowercase().orEmpty()
  if (ext.isEmpty()) return null
  return when (ext) {
    "js",
    "mjs" -> "application/javascript"
    "css" -> "text/css"
    "html",
    "htm" -> "text/html"
    "json" -> "application/json"
    "svg" -> "image/svg+xml"
    "png" -> "image/png"
    "jpg",
    "jpeg" -> "image/jpeg"
    "webp" -> "image/webp"
    "gif" -> "image/gif"
    "ico" -> "image/x-icon"
    "woff" -> "font/woff"
    "woff2" -> "font/woff2"
    "ttf" -> "font/ttf"
    "wasm" -> "application/wasm"
    else -> MimeTypeMap.getSingleton().getMimeTypeFromExtension(ext)
  }
}

private class SafeHttpInputStream(
  private val delegate: java.io.InputStream,
  private val connection: HttpURLConnection,
) : java.io.InputStream() {
  override fun read(): Int =
    try {
      delegate.read()
    } catch (_: java.io.EOFException) {
      -1
    }

  override fun read(b: ByteArray, off: Int, len: Int): Int =
    try {
      delegate.read(b, off, len)
    } catch (_: java.io.EOFException) {
      -1
    }

  override fun available(): Int =
    try {
      delegate.available()
    } catch (_: java.io.IOException) {
      0
    }

  override fun close() {
    try {
      delegate.close()
    } catch (_: java.io.IOException) {
      // Ignore close errors on already-closed sockets
    } finally {
      connection.disconnect()
    }
  }
}

private fun interceptNgrokGetRequest(
  request: WebResourceRequest,
  defaultUserAgent: String,
): WebResourceResponse? {
  var currentUrl = request.url.toString()
  if (!request.method.equals("GET", ignoreCase = true) || !isNgrokHost(currentUrl)) {
    return null
  }
  val reqHeaders = request.requestHeaders
  if (reqHeaders?.keys?.any { it.equals("Range", ignoreCase = true) } == true) {
    return null
  }
  val isEventStream =
    reqHeaders?.entries?.any { (k, v) ->
      k.equals("Accept", ignoreCase = true) && v.contains("text/event-stream", ignoreCase = true)
    } == true

  var activeConn: HttpURLConnection? = null
  return try {
    val cookieManager = CookieManager.getInstance()
    var redirects = 0
    while (redirects < 5) {
      val urlObj = URL(currentUrl)
      val conn =
        (urlObj.openConnection() as HttpURLConnection).apply {
          instanceFollowRedirects = false
          useCaches = !isEventStream
          connectTimeout = 8_000
          readTimeout = if (isEventStream) 0 else 10_000
          requestMethod = "GET"
          reqHeaders?.forEach { (key, value) ->
            if (
              !key.equals("Accept-Encoding", ignoreCase = true) &&
                !key.equals("If-None-Match", ignoreCase = true) &&
                !key.equals("If-Modified-Since", ignoreCase = true) &&
                !key.equals("Host", ignoreCase = true)
            ) {
              setRequestProperty(key, value)
            }
          }
          if (getRequestProperty("User-Agent").isNullOrBlank()) {
            setRequestProperty("User-Agent", defaultUserAgent)
          }
          setRequestProperty("ngrok-skip-browser-warning", "true")
          val cookies = cookieManager.getCookie(currentUrl)
          if (!cookies.isNullOrBlank()) {
            setRequestProperty("Cookie", cookies)
          }
        }
      activeConn = conn

      val statusCode = conn.responseCode
      conn.headerFields?.forEach { (key, values) ->
        if (key != null && key.equals("Set-Cookie", ignoreCase = true)) {
          values?.forEach { cookie -> cookieManager.setCookie(currentUrl, cookie) }
        }
      }

      if (statusCode in listOf(301, 302, 303, 307, 308)) {
        val location = conn.getHeaderField("Location")
        conn.disconnect()
        activeConn = null
        if (location.isNullOrBlank()) return null
        currentUrl = URL(urlObj, location).toString()
        if (!isNgrokHost(currentUrl)) {
          return null
        }
        redirects++
        continue
      }

      val rawContentType = conn.contentType
      val parsedMime =
        rawContentType?.substringBefore(';')?.trim()?.lowercase()?.takeIf { it.isNotEmpty() }
          ?: guessMimeTypeFromUrl(currentUrl)
          ?: "application/octet-stream"
      val parsedEncoding =
        rawContentType
          ?.split(';')
          ?.drop(1)
          ?.firstNotNullOfOrNull { part ->
            val trimmed = part.trim()
            if (trimmed.startsWith("charset=", ignoreCase = true)) {
              trimmed.substringAfter('=').trim().trim('"')
            } else {
              null
            }
          } ?: "UTF-8"

      val headers = mutableMapOf<String, String>()
      conn.headerFields?.forEach { (key, values) ->
        if (
          key != null &&
            !key.equals("Content-Encoding", ignoreCase = true) &&
            !key.equals("Content-Length", ignoreCase = true) &&
            !key.equals("Transfer-Encoding", ignoreCase = true) &&
            !key.equals("Set-Cookie", ignoreCase = true) &&
            !values.isNullOrEmpty()
        ) {
          headers[key] = values.joinToString(", ")
        }
      }

      val stream =
        if (statusCode == 204 || statusCode == 304) {
          conn.disconnect()
          activeConn = null
          ByteArrayInputStream(ByteArray(0))
        } else {
          val rawStream =
            if (statusCode >= 400) conn.errorStream ?: conn.inputStream else conn.inputStream
          if (rawStream != null) {
            SafeHttpInputStream(rawStream, conn)
          } else {
            conn.disconnect()
            activeConn = null
            ByteArrayInputStream(ByteArray(0))
          }
        }

      val reason = conn.responseMessage?.takeIf { it.isNotBlank() } ?: "OK"
      return WebResourceResponse(parsedMime, parsedEncoding, statusCode, reason, headers, stream)
    }
    null
  } catch (_: Exception) {
    activeConn?.disconnect()
    null
  }
}

@SuppressLint("SetJavaScriptEnabled", "ClickableViewAccessibility")
@Composable
fun DedicatedWebPane(
  url: String,
  paneTag: String,
  onTouched: () -> Unit,
  onWebViewCreated: (WebView) -> Unit,
  modifier: Modifier = Modifier,
) {
  val context = LocalContext.current
  val lifecycleOwner = LocalLifecycleOwner.current

  var paneGeneration by remember { mutableIntStateOf(0) }
  var recoveryCount by remember { mutableIntStateOf(0) }
  var hasMainFrameError by remember { mutableStateOf(false) }
  var errorDescription by remember { mutableStateOf<String?>(null) }

  Box(modifier = modifier.background(PureBlack).testTag("${paneTag}_container")) {
    key(paneGeneration) {
      val webView = remember {
        WebView(context).apply {
          layoutParams =
            ViewGroup.LayoutParams(
              ViewGroup.LayoutParams.MATCH_PARENT,
              ViewGroup.LayoutParams.MATCH_PARENT,
            )
          setBackgroundColor(android.graphics.Color.WHITE)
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
            offscreenPreRaster = true
            mediaPlaybackRequiresUserGesture = false
            mixedContentMode = WebSettings.MIXED_CONTENT_ALWAYS_ALLOW
            setSupportZoom(false)
            builtInZoomControls = false
            displayZoomControls = false
            javaScriptCanOpenWindowsAutomatically = false
            setSupportMultipleWindows(false)
            cacheMode = WebSettings.LOAD_DEFAULT
          }

          val defaultUa = settings.userAgentString

          setOnTouchListener { _, event ->
            if (event.action == MotionEvent.ACTION_DOWN) {
              onTouched()
            }
            false
          }

          webChromeClient = WebChromeClient()

          webViewClient =
            object : WebViewClient() {
              override fun shouldInterceptRequest(
                view: WebView?,
                request: WebResourceRequest?,
              ): WebResourceResponse? {
                if (request == null) return null
                return interceptNgrokGetRequest(request, defaultUa)
              }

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
                if (hasMainFrameError) {
                  hasMainFrameError = false
                  errorDescription = null
                }
              }

              override fun onReceivedError(
                view: WebView?,
                request: WebResourceRequest?,
                error: WebResourceError?,
              ) {
                if (request?.isForMainFrame == true) {
                  hasMainFrameError = true
                  errorDescription = error?.description?.toString()
                }
              }

              override fun onRenderProcessGone(
                view: WebView?,
                detail: RenderProcessGoneDetail?,
              ): Boolean {
                if (recoveryCount < MAX_AUTO_RENDERER_RECOVERIES) {
                  recoveryCount++
                  paneGeneration++
                } else {
                  hasMainFrameError = true
                  errorDescription = null
                }
                return true
              }
            }

          loadUrl(url, buildHeadersForUrl(url))
        }
      }

      DisposableEffect(webView) {
        onWebViewCreated(webView)
        val observer = LifecycleEventObserver { _, event ->
          when (event) {
            Lifecycle.Event.ON_RESUME -> webView.onResume()
            Lifecycle.Event.ON_PAUSE -> webView.onPause()
            else -> Unit
          }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose {
          lifecycleOwner.lifecycle.removeObserver(observer)
          webView.stopLoading()
          webView.destroy()
        }
      }

      AndroidView(
        factory = { webView },
        modifier = Modifier.fillMaxSize().testTag("${paneTag}_webview"),
      )
    }

    if (hasMainFrameError) {
      Column(
        modifier =
          Modifier.fillMaxSize()
            .background(MaterialTheme.colorScheme.surface)
            .padding(24.dp)
            .testTag("${paneTag}_error_overlay"),
        verticalArrangement = Arrangement.Center,
        horizontalAlignment = Alignment.CenterHorizontally,
      ) {
        Icon(
          imageVector = Icons.Outlined.Warning,
          contentDescription = null,
          tint = MaterialTheme.colorScheme.onSurfaceVariant,
          modifier = Modifier.size(36.dp),
        )
        Spacer(modifier = Modifier.height(12.dp))
        Text(
          text = stringResource(R.string.error_load_failed),
          style = MaterialTheme.typography.titleMedium,
          color = MaterialTheme.colorScheme.onSurface,
          textAlign = TextAlign.Center,
        )
        if (!errorDescription.isNullOrBlank()) {
          Spacer(modifier = Modifier.height(4.dp))
          Text(
            text = errorDescription.orEmpty(),
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            textAlign = TextAlign.Center,
          )
        }
        Spacer(modifier = Modifier.height(16.dp))
        FilledTonalButton(
          onClick = {
            hasMainFrameError = false
            recoveryCount = 0
            paneGeneration++
          },
          modifier = Modifier.testTag("${paneTag}_retry_button"),
        ) {
          Icon(
            imageVector = Icons.Filled.Refresh,
            contentDescription = null,
            modifier = Modifier.size(18.dp),
          )
          Spacer(modifier = Modifier.size(8.dp))
          Text(text = stringResource(R.string.action_retry))
        }
      }
    }
  }
}

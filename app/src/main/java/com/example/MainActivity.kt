package com.example

import android.content.ComponentCallbacks2
import android.content.Context
import android.content.Intent
import android.net.ConnectivityManager
import android.net.Network
import android.os.Build
import android.os.Bundle
import android.os.Process
import android.os.SystemClock
import android.view.WindowManager
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.viewModels
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.ui.Modifier
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.WindowInsetsControllerCompat
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.lifecycleScope
import androidx.lifecycle.repeatOnLifecycle
import com.example.data.SplitPreferencesRepository
import com.example.ui.DualViewViewModel
import com.example.ui.DualWebScreen
import com.example.ui.DualWebSplitContainer
import com.example.ui.theme.DualViewTheme
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

class MainActivity : ComponentActivity() {

  private val viewModel: DualViewViewModel by viewModels {
    DualViewViewModel.Factory(SplitPreferencesRepository(applicationContext))
  }

  private var splitContainer: DualWebSplitContainer? = null
  private var sessionStartElapsedMs: Long = 0L
  private var isRestartPending = false
  private var networkCallbackRegistered = false

  private val networkCallback =
    object : ConnectivityManager.NetworkCallback() {
      override fun onAvailable(network: Network) {
        runOnUiThread { splitContainer?.onNetworkAvailable() }
      }
    }

  override fun onCreate(savedInstanceState: Bundle?) {
    super.onCreate(savedInstanceState)
    sessionStartElapsedMs = SystemClock.elapsedRealtime()
    enableEdgeToEdge()
    window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
    configureFullscreenMode()
    registerNetworkMonitor()

    setContent {
      DualViewTheme {
        DualWebScreen(
          viewModel = viewModel,
          onContainerReady = { container -> splitContainer = container },
          onRequestAppRestart = { triggerCleanRestart() },
          modifier = Modifier.fillMaxSize(),
        )
      }
    }

    lifecycleScope.launch {
      repeatOnLifecycle(Lifecycle.State.RESUMED) {
        if (isRestartPending) return@repeatOnLifecycle
        val elapsed = SystemClock.elapsedRealtime() - sessionStartElapsedMs
        val remaining = (AUTO_RESTART_INTERVAL_MS - elapsed).coerceAtLeast(0L)
        if (remaining > 0L) {
          delay(remaining)
        }
        triggerCleanRestart()
      }
    }
  }

  override fun onStop() {
    super.onStop()
    if (isRestartPending && !isFinishing) {
      finish()
    }
  }

  override fun onDestroy() {
    unregisterNetworkMonitor()
    super.onDestroy()
  }

  override fun onTrimMemory(level: Int) {
    super.onTrimMemory(level)
    if (level >= ComponentCallbacks2.TRIM_MEMORY_RUNNING_LOW) {
      splitContainer?.trimRamCaches()
    }
  }

  override fun onWindowFocusChanged(hasFocus: Boolean) {
    super.onWindowFocusChanged(hasFocus)
    if (hasFocus) {
      configureFullscreenMode()
    }
  }

  private fun registerNetworkMonitor() {
    try {
      val cm = getSystemService(Context.CONNECTIVITY_SERVICE) as? ConnectivityManager ?: return
      cm.registerDefaultNetworkCallback(networkCallback)
      networkCallbackRegistered = true
    } catch (_: Exception) {
      networkCallbackRegistered = false
    }
  }

  private fun unregisterNetworkMonitor() {
    if (!networkCallbackRegistered) return
    try {
      val cm = getSystemService(Context.CONNECTIVITY_SERVICE) as? ConnectivityManager ?: return
      cm.unregisterNetworkCallback(networkCallback)
    } catch (_: Exception) {
      // Ignore if already unregistered
    } finally {
      networkCallbackRegistered = false
    }
  }

  private fun triggerCleanRestart() {
    if (isRestartPending || isFinishing) return
    isRestartPending = true
    val restartIntent =
      Intent(this, RestartActivity::class.java).apply {
        addFlags(Intent.FLAG_ACTIVITY_NO_ANIMATION)
        putExtra(RestartActivity.EXTRA_TARGET_PID, Process.myPid())
      }
    startActivity(restartIntent)
    @Suppress("DEPRECATION")
    overridePendingTransition(0, 0)
  }

  private fun configureFullscreenMode() {
    WindowCompat.setDecorFitsSystemWindows(window, false)
    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
      window.attributes =
        window.attributes.apply {
          layoutInDisplayCutoutMode =
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
              WindowManager.LayoutParams.LAYOUT_IN_DISPLAY_CUTOUT_MODE_ALWAYS
            } else {
              WindowManager.LayoutParams.LAYOUT_IN_DISPLAY_CUTOUT_MODE_SHORT_EDGES
            }
        }
    }
    WindowInsetsControllerCompat(window, window.decorView).apply {
      systemBarsBehavior = WindowInsetsControllerCompat.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE
      hide(WindowInsetsCompat.Type.systemBars())
    }
  }

  companion object {
    const val AUTO_RESTART_INTERVAL_MS = 15L * 60L * 1000L
  }
}

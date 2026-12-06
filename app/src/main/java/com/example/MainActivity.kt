package com.example

import android.content.ComponentCallbacks2
import android.net.http.HttpResponseCache
import android.os.Build
import android.os.Bundle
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
import com.example.data.SplitPreferencesRepository
import com.example.ui.DualViewViewModel
import com.example.ui.DualWebScreen
import com.example.ui.theme.DualViewTheme
import java.io.File

class MainActivity : ComponentActivity() {

  private val viewModel: DualViewViewModel by viewModels {
    DualViewViewModel.Factory(SplitPreferencesRepository(applicationContext))
  }

  override fun onCreate(savedInstanceState: Bundle?) {
    super.onCreate(savedInstanceState)
    installHttpCache()
    enableEdgeToEdge()
    window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
    configureFullscreenMode()

    setContent {
      DualViewTheme { DualWebScreen(viewModel = viewModel, modifier = Modifier.fillMaxSize()) }
    }
  }

  override fun onTrimMemory(level: Int) {
    super.onTrimMemory(level)
    if (level >= ComponentCallbacks2.TRIM_MEMORY_RUNNING_LOW) {
      HttpResponseCache.getInstalled()?.flush()
    }
  }

  override fun onWindowFocusChanged(hasFocus: Boolean) {
    super.onWindowFocusChanged(hasFocus)
    if (hasFocus) {
      configureFullscreenMode()
    }
  }

  private fun installHttpCache() {
    if (HttpResponseCache.getInstalled() != null) return
    try {
      HttpResponseCache.install(File(cacheDir, "http_cache"), 32L * 1024L * 1024L)
    } catch (_: Exception) {
      // Ignore cache initialization errors on restricted filesystems
    }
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
}

package com.example

import android.content.Intent
import android.os.Build
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.os.Process
import android.view.WindowManager
import androidx.activity.ComponentActivity
import androidx.activity.enableEdgeToEdge
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.WindowInsetsControllerCompat
import kotlin.system.exitProcess

class RestartActivity : ComponentActivity() {

  private val handler = Handler(Looper.getMainLooper())
  private var restartScheduled = false

  override fun onCreate(savedInstanceState: Bundle?) {
    super.onCreate(savedInstanceState)
    enableEdgeToEdge()
    window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
    configureFullscreenMode()
  }

  override fun onResume() {
    super.onResume()
    if (restartScheduled) return
    restartScheduled = true

    val targetPid = intent.getIntExtra(EXTRA_TARGET_PID, -1)

    handler.postDelayed(
      {
        if (targetPid > 0 && targetPid != Process.myPid()) {
          Process.killProcess(targetPid)
        }
        handler.postDelayed(
          {
            val mainIntent =
              Intent(this, MainActivity::class.java).apply {
                addFlags(
                  Intent.FLAG_ACTIVITY_NO_ANIMATION or Intent.FLAG_ACTIVITY_CLEAR_TOP
                )
              }
            startActivity(mainIntent)
            finish()
            @Suppress("DEPRECATION")
            overridePendingTransition(0, 0)
            handler.postDelayed({ exitProcess(0) }, 1_000L)
          },
          200L,
        )
      },
      300L,
    )
  }

  override fun onDestroy() {
    handler.removeCallbacksAndMessages(null)
    super.onDestroy()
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
    const val EXTRA_TARGET_PID = "extra_target_pid"
  }
}

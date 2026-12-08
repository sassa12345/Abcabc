package com.example.ui

import android.annotation.SuppressLint
import android.content.Context
import android.graphics.Color
import android.graphics.drawable.GradientDrawable
import android.util.TypedValue
import android.view.GestureDetector
import android.view.Gravity
import android.view.HapticFeedbackConstants
import android.view.MotionEvent
import android.view.View
import android.widget.FrameLayout
import android.widget.LinearLayout
import android.widget.TextView
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.viewinterop.AndroidView
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.R
import com.example.data.SplitPreferencesRepository
import com.example.ui.components.DedicatedWebPaneView
import kotlin.math.roundToInt

private enum class ActivePane {
  TOP,
  BOTTOM,
}

@SuppressLint("ClickableViewAccessibility", "ViewConstructor")
class DualWebSplitContainer(
  context: Context,
  topUrl: String,
  bottomUrl: String,
  initialRatio: Float,
  private val onRatioCommitted: (Float) -> Unit,
  onRequestAppRestart: () -> Unit,
) : FrameLayout(context) {

  private var lastActivePane = ActivePane.TOP
  private var committedRatio = SplitPreferencesRepository.clampSplitRatio(initialRatio)
  private var previewRatio = committedRatio

  private val topPane: DedicatedWebPaneView
  private val bottomPane: DedicatedWebPaneView
  private val guideLine: View
  private val ratioBadge: TextView
  private val dragHandle: View

  private val dividerHeightPx: Int
  private val touchHeightPx: Int
  private val badgeOffsetPx: Int
  private val minBadgeTopPx: Int

  init {
    setBackgroundColor(Color.BLACK)

    val dp = { value: Int ->
      TypedValue.applyDimension(
          TypedValue.COMPLEX_UNIT_DIP,
          value.toFloat(),
          resources.displayMetrics,
        )
        .toInt()
    }
    dividerHeightPx = dp(3)
    touchHeightPx = dp(48)
    badgeOffsetPx = dp(40)
    minBadgeTopPx = dp(16)

    topPane =
      DedicatedWebPaneView(
        context = context,
        initialUrl = topUrl,
        recoveryStaggerMs = 0L,
        onTouched = { lastActivePane = ActivePane.TOP },
        onRequestAppRestart = onRequestAppRestart,
      )
    bottomPane =
      DedicatedWebPaneView(
        context = context,
        initialUrl = bottomUrl,
        recoveryStaggerMs = 1_000L,
        onTouched = { lastActivePane = ActivePane.BOTTOM },
        onRequestAppRestart = onRequestAppRestart,
      )

    val dividerLine = View(context).apply { setBackgroundColor(Color.BLACK) }

    val splitColumn =
      LinearLayout(context).apply {
        orientation = LinearLayout.VERTICAL
        addView(
          topPane,
          LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, 0, committedRatio),
        )
        addView(
          dividerLine,
          LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, dividerHeightPx),
        )
        addView(
          bottomPane,
          LinearLayout.LayoutParams(
            LinearLayout.LayoutParams.MATCH_PARENT,
            0,
            1f - committedRatio,
          ),
        )
      }
    addView(splitColumn, LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.MATCH_PARENT))

    guideLine =
      View(context).apply {
        setBackgroundColor(0x66FFFFFF)
        visibility = View.GONE
      }
    addView(guideLine, LayoutParams(LayoutParams.MATCH_PARENT, dp(2)))

    val badgeBg =
      GradientDrawable().apply {
        setColor(0xEB1A1A1E.toInt())
        cornerRadius = dp(999).toFloat()
      }
    ratioBadge =
      TextView(context).apply {
        background = badgeBg
        setTextColor(0xFFF2F2F7.toInt())
        textSize = 12f
        setPadding(dp(14), dp(6), dp(14), dp(6))
        visibility = View.GONE
      }
    addView(
      ratioBadge,
      LayoutParams(LayoutParams.WRAP_CONTENT, LayoutParams.WRAP_CONTENT).apply {
        gravity = Gravity.TOP or Gravity.CENTER_HORIZONTAL
      },
    )

    dragHandle =
      View(context).apply {
        contentDescription = context.getString(R.string.divider_content_description)
      }
    addView(dragHandle, LayoutParams(LayoutParams.MATCH_PARENT, touchHeightPx))

    val doubleTapDetector =
      GestureDetector(
        context,
        object : GestureDetector.SimpleOnGestureListener() {
          override fun onDoubleTap(e: MotionEvent): Boolean {
            dragHandle.performHapticFeedback(HapticFeedbackConstants.LONG_PRESS)
            applyCommittedRatio(SplitPreferencesRepository.DEFAULT_SPLIT_RATIO)
            onRatioCommitted(committedRatio)
            return true
          }
        },
      )

    var dragStartY = 0f
    var dragStartRatio = committedRatio
    var isDragging = false

    dragHandle.setOnTouchListener { _, event ->
      doubleTapDetector.onTouchEvent(event)
      val totalH = height.toFloat().coerceAtLeast(1f)
      when (event.actionMasked) {
        MotionEvent.ACTION_DOWN -> {
          dragStartY = event.rawY
          dragStartRatio = committedRatio
          previewRatio = committedRatio
          isDragging = true
          dragHandle.performHapticFeedback(HapticFeedbackConstants.LONG_PRESS)
          updateDragOverlay(previewRatio, totalH)
          guideLine.visibility = View.VISIBLE
          ratioBadge.visibility = View.VISIBLE
          true
        }
        MotionEvent.ACTION_MOVE -> {
          if (isDragging) {
            val delta = (event.rawY - dragStartY) / totalH
            previewRatio = SplitPreferencesRepository.clampSplitRatio(dragStartRatio + delta)
            updateDragOverlay(previewRatio, totalH)
          }
          true
        }
        MotionEvent.ACTION_UP,
        MotionEvent.ACTION_CANCEL -> {
          if (isDragging) {
            isDragging = false
            guideLine.visibility = View.GONE
            ratioBadge.visibility = View.GONE
            applyCommittedRatio(previewRatio)
            onRatioCommitted(committedRatio)
          }
          true
        }
        else -> false
      }
    }
  }

  override fun onLayout(changed: Boolean, left: Int, top: Int, right: Int, bottom: Int) {
    super.onLayout(changed, left, top, right, bottom)
    positionDragHandle(height.toFloat())
  }

  fun syncCommittedRatio(ratio: Float) {
    val clamped = SplitPreferencesRepository.clampSplitRatio(ratio)
    if (kotlin.math.abs(clamped - committedRatio) > 0.001f) {
      applyCommittedRatio(clamped)
    }
  }

  private fun applyCommittedRatio(ratio: Float) {
    committedRatio = SplitPreferencesRepository.clampSplitRatio(ratio)
    previewRatio = committedRatio
    (topPane.layoutParams as LinearLayout.LayoutParams).weight = committedRatio
    (bottomPane.layoutParams as LinearLayout.LayoutParams).weight = 1f - committedRatio
    topPane.requestLayout()
    bottomPane.requestLayout()
    positionDragHandle(height.toFloat())
  }

  private fun dividerCenterY(totalH: Float, ratio: Float): Float {
    return (totalH - dividerHeightPx) * ratio + (dividerHeightPx / 2f)
  }

  private fun positionDragHandle(totalH: Float) {
    if (totalH <= 0f) return
    dragHandle.translationY = dividerCenterY(totalH, committedRatio) - (touchHeightPx / 2f)
  }

  private fun updateDragOverlay(ratio: Float, totalH: Float) {
    val centerY = dividerCenterY(totalH, ratio)
    guideLine.translationY = centerY - (guideLine.height / 2f)
    ratioBadge.translationY = (centerY - badgeOffsetPx).coerceAtLeast(minBadgeTopPx.toFloat())
    val topPercent = (ratio * 100f).roundToInt()
    val bottomPercent = 100 - topPercent
    ratioBadge.text = context.getString(R.string.split_ratio_label, topPercent, bottomPercent)
  }

  fun handleBackPress(): Boolean {
    val primary = if (lastActivePane == ActivePane.TOP) topPane.webView else bottomPane.webView
    val secondary = if (lastActivePane == ActivePane.TOP) bottomPane.webView else topPane.webView
    return when {
      primary.canGoBack() -> {
        primary.goBack()
        true
      }
      secondary.canGoBack() -> {
        secondary.goBack()
        true
      }
      else -> false
    }
  }

  fun onNetworkAvailable() {
    topPane.onNetworkAvailable()
    bottomPane.onNetworkAvailable()
  }

  fun trimRamCaches() {
    topPane.trimRamCache()
    bottomPane.trimRamCache()
  }

  fun onHostResume() {
    topPane.onHostResume()
    bottomPane.onHostResume()
  }

  fun onHostPause() {
    topPane.onHostPause()
    bottomPane.onHostPause()
  }

  fun dispose() {
    topPane.dispose()
    bottomPane.dispose()
  }
}

@Composable
fun DualWebScreen(
  viewModel: DualViewViewModel,
  onContainerReady: (DualWebSplitContainer) -> Unit,
  onRequestAppRestart: () -> Unit,
  modifier: Modifier = Modifier,
) {
  val uiState by viewModel.uiState.collectAsStateWithLifecycle()
  val context = LocalContext.current
  val lifecycleOwner = LocalLifecycleOwner.current

  val container = remember {
    DualWebSplitContainer(
      context = context,
      topUrl = uiState.topUrl,
      bottomUrl = uiState.bottomUrl,
      initialRatio = uiState.topRatio,
      onRatioCommitted = { ratio -> viewModel.onRatioCommitted(ratio) },
      onRequestAppRestart = onRequestAppRestart,
    )
  }

  BackHandler { container.handleBackPress() }

  DisposableEffect(container) {
    onContainerReady(container)
    val observer = LifecycleEventObserver { _, event ->
      when (event) {
        Lifecycle.Event.ON_RESUME -> container.onHostResume()
        Lifecycle.Event.ON_PAUSE -> container.onHostPause()
        else -> Unit
      }
    }
    lifecycleOwner.lifecycle.addObserver(observer)
    onDispose {
      lifecycleOwner.lifecycle.removeObserver(observer)
      container.dispose()
    }
  }

  AndroidView(
    factory = { container },
    update = { view -> view.syncCommittedRatio(uiState.topRatio) },
    modifier = modifier.fillMaxSize(),
  )
}

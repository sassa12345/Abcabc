package com.example.ui

import android.webkit.WebView
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.gestures.detectVerticalDragGestures
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.R
import com.example.ui.components.DedicatedWebPane
import com.example.ui.theme.DividerHighlight
import com.example.ui.theme.ElevatedDark
import com.example.ui.theme.PureBlack
import kotlin.math.roundToInt

private enum class ActivePane {
  TOP,
  BOTTOM,
}

@Composable
fun DualWebScreen(viewModel: DualViewViewModel, modifier: Modifier = Modifier) {
  val uiState by viewModel.uiState.collectAsStateWithLifecycle()
  val haptic = LocalHapticFeedback.current
  val density = LocalDensity.current

  var topWebView by remember { mutableStateOf<WebView?>(null) }
  var bottomWebView by remember { mutableStateOf<WebView?>(null) }
  var lastActivePane by remember { mutableStateOf(ActivePane.TOP) }
  var totalHeightPx by remember { mutableFloatStateOf(1f) }

  val onTopTouched = remember { { lastActivePane = ActivePane.TOP } }
  val onBottomTouched = remember { { lastActivePane = ActivePane.BOTTOM } }
  val onTopCreated = remember { { webView: WebView -> topWebView = webView } }
  val onBottomCreated = remember { { webView: WebView -> bottomWebView = webView } }

  BackHandler {
    val primary = if (lastActivePane == ActivePane.TOP) topWebView else bottomWebView
    val secondary = if (lastActivePane == ActivePane.TOP) bottomWebView else topWebView
    when {
      primary?.canGoBack() == true -> primary.goBack()
      secondary?.canGoBack() == true -> secondary.goBack()
      else -> Unit
    }
  }

  val dividerVisualHeight = 3.dp
  val dividerTouchHeight = 48.dp
  val dividerVisualHeightPx = with(density) { dividerVisualHeight.toPx() }
  val dividerTouchHeightPx = with(density) { dividerTouchHeight.toPx() }

  Box(
    modifier =
      modifier.fillMaxSize().background(PureBlack).onSizeChanged { size ->
        totalHeightPx = size.height.toFloat().coerceAtLeast(1f)
      }
  ) {
    Column(modifier = Modifier.fillMaxSize()) {
      DedicatedWebPane(
        url = uiState.topUrl,
        paneTag = "top",
        onTouched = onTopTouched,
        onWebViewCreated = onTopCreated,
        modifier = Modifier.fillMaxWidth().weight(uiState.topRatio),
      )

      Box(
        modifier =
          Modifier.fillMaxWidth()
            .height(dividerVisualHeight)
            .background(PureBlack)
            .testTag("split_divider_line")
      )

      DedicatedWebPane(
        url = uiState.bottomUrl,
        paneTag = "bottom",
        onTouched = onBottomTouched,
        onWebViewCreated = onBottomCreated,
        modifier = Modifier.fillMaxWidth().weight(1f - uiState.topRatio),
      )
    }

    val activeRatio = if (uiState.isDraggingDivider) uiState.previewRatio else uiState.topRatio
    val dividerCenterYPx =
      (totalHeightPx - dividerVisualHeightPx) * activeRatio + (dividerVisualHeightPx / 2f)
    val touchOffsetYPx = (dividerCenterYPx - (dividerTouchHeightPx / 2f)).roundToInt()
    val dividerDescription = stringResource(R.string.divider_content_description)

    if (uiState.isDraggingDivider) {
      val guideOffsetPx = (dividerCenterYPx - with(density) { 1.dp.toPx() }).roundToInt()
      Box(
        modifier =
          Modifier.offset { IntOffset(0, guideOffsetPx) }
            .fillMaxWidth()
            .height(2.dp)
            .background(DividerHighlight)
      )

      val topPercent = (uiState.previewRatio * 100f).roundToInt()
      val bottomPercent = 100 - topPercent
      val badgeOffsetYPx =
        (dividerCenterYPx - with(density) { 40.dp.toPx() })
          .coerceAtLeast(with(density) { 16.dp.toPx() })
          .roundToInt()

      Box(
        modifier =
          Modifier.align(Alignment.TopCenter)
            .offset { IntOffset(0, badgeOffsetYPx) }
            .background(ElevatedDark.copy(alpha = 0.92f), RoundedCornerShape(999.dp))
            .padding(horizontal = 14.dp, vertical = 6.dp)
      ) {
        Text(
          text = stringResource(R.string.split_ratio_label, topPercent, bottomPercent),
          style = MaterialTheme.typography.labelMedium,
          color = MaterialTheme.colorScheme.onSurface,
        )
      }
    }

    Box(
      modifier =
        Modifier.offset { IntOffset(0, touchOffsetYPx) }
          .fillMaxWidth()
          .height(dividerTouchHeight)
          .semantics { contentDescription = dividerDescription }
          .testTag("split_divider_handle")
          .pointerInput(Unit) {
            detectVerticalDragGestures(
              onDragStart = {
                haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                viewModel.onDividerDragStart()
              },
              onDragEnd = { viewModel.onDividerDragEnd() },
              onDragCancel = { viewModel.onDividerDragEnd() },
              onVerticalDrag = { change, dragAmount ->
                change.consume()
                viewModel.onDividerDragDelta(dragAmount / totalHeightPx)
              },
            )
          }
          .pointerInput(Unit) {
            detectTapGestures(
              onDoubleTap = {
                haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                viewModel.onResetRatio()
              }
            )
          }
    )
  }
}

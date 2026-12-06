package com.example

import com.example.data.SplitPreferencesRepository
import com.example.ui.DualViewUiState
import org.junit.Assert.assertEquals
import org.junit.Test

class ExampleUnitTest {
  @Test
  fun splitRatio_isClampedWithinAllowedBounds() {
    assertEquals(
      SplitPreferencesRepository.MIN_SPLIT_RATIO,
      SplitPreferencesRepository.clampSplitRatio(0.0f),
      0.0001f,
    )
    assertEquals(
      SplitPreferencesRepository.MAX_SPLIT_RATIO,
      SplitPreferencesRepository.clampSplitRatio(1.0f),
      0.0001f,
    )
    assertEquals(0.35f, SplitPreferencesRepository.clampSplitRatio(0.35f), 0.0001f)
  }

  @Test
  fun defaultSiteUrls_matchRequestedEndpoints() {
    assertEquals("https://redbird-still-trivially.ngrok-free.app/", DualViewUiState.TOP_SITE_URL)
    assertEquals(
      "https://dakboard.com/app/screenPredefined?p=ccc74e1cdee6a93f9b3a3977c700028d",
      DualViewUiState.BOTTOM_SITE_URL,
    )
  }

  @Test
  fun autoRestartInterval_isFifteenMinutes() {
    assertEquals(15L * 60L * 1000L, MainActivity.AUTO_RESTART_INTERVAL_MS)
  }
}

package com.example

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import com.example.data.SplitPreferencesRepository
import com.example.ui.DualViewUiState
import org.junit.Assert.assertEquals
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class ExampleRobolectricTest {

  @Test
  fun `app name matches DualView`() {
    val context = ApplicationProvider.getApplicationContext<Context>()
    val appName = context.getString(R.string.app_name)
    assertEquals("DualView", appName)
  }

  @Test
  fun `split ratio is clamped within bounds`() {
    assertEquals(
      SplitPreferencesRepository.MIN_SPLIT_RATIO,
      SplitPreferencesRepository.clampSplitRatio(0.01f),
      0.0001f,
    )
    assertEquals(
      SplitPreferencesRepository.MAX_SPLIT_RATIO,
      SplitPreferencesRepository.clampSplitRatio(0.99f),
      0.0001f,
    )
    assertEquals(0.42f, SplitPreferencesRepository.clampSplitRatio(0.42f), 0.0001f)
  }

  @Test
  fun `default urls match requested sites`() {
    assertEquals("https://redbird-still-trivially.ngrok-free.app/", DualViewUiState.TOP_SITE_URL)
    assertEquals(
      "https://dakboard.com/app/screenPredefined?p=ccc74e1cdee6a93f9b3a3977c700028d",
      DualViewUiState.BOTTOM_SITE_URL,
    )
  }
}

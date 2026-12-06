package com.example.data

import android.content.Context
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow

class SplitPreferencesRepository(context: Context) {

  private val prefs = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
  private val _splitRatioFlow =
    MutableStateFlow(clampSplitRatio(prefs.getFloat(KEY_SPLIT_RATIO, DEFAULT_SPLIT_RATIO)))

  val splitRatioFlow: Flow<Float> = _splitRatioFlow.asStateFlow()

  fun saveSplitRatio(ratio: Float) {
    val clamped = clampSplitRatio(ratio)
    _splitRatioFlow.value = clamped
    prefs.edit().putFloat(KEY_SPLIT_RATIO, clamped).apply()
  }

  companion object {
    const val DEFAULT_SPLIT_RATIO = 0.5f
    const val MIN_SPLIT_RATIO = 0.10f
    const val MAX_SPLIT_RATIO = 0.90f

    private const val PREFS_NAME = "dual_view_prefs"
    private const val KEY_SPLIT_RATIO = "split_ratio"

    fun clampSplitRatio(ratio: Float): Float = ratio.coerceIn(MIN_SPLIT_RATIO, MAX_SPLIT_RATIO)
  }
}

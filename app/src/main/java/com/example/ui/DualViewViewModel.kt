package com.example.ui

import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import com.example.data.SplitPreferencesRepository
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

data class DualViewUiState(
  val topRatio: Float = SplitPreferencesRepository.DEFAULT_SPLIT_RATIO,
  val previewRatio: Float = SplitPreferencesRepository.DEFAULT_SPLIT_RATIO,
  val isDraggingDivider: Boolean = false,
  val topUrl: String = TOP_SITE_URL,
  val bottomUrl: String = BOTTOM_SITE_URL,
) {
  companion object {
    const val TOP_SITE_URL = "https://redbird-still-trivially.ngrok-free.app/"
    const val BOTTOM_SITE_URL =
      "https://dakboard.com/app/screenPredefined?p=ccc74e1cdee6a93f9b3a3977c700028d"
  }
}

class DualViewViewModel(private val repository: SplitPreferencesRepository) : ViewModel() {

  private val _uiState = MutableStateFlow(DualViewUiState())
  val uiState: StateFlow<DualViewUiState> = _uiState.asStateFlow()

  init {
    viewModelScope.launch {
      repository.splitRatioFlow.collect { savedRatio ->
        _uiState.update { current ->
          if (current.isDraggingDivider) {
            current
          } else {
            current.copy(topRatio = savedRatio, previewRatio = savedRatio)
          }
        }
      }
    }
  }

  fun onDividerDragStart() {
    _uiState.update { it.copy(isDraggingDivider = true, previewRatio = it.topRatio) }
  }

  fun onDividerDragDelta(deltaFraction: Float) {
    _uiState.update { current ->
      val updated = SplitPreferencesRepository.clampSplitRatio(current.previewRatio + deltaFraction)
      current.copy(previewRatio = updated)
    }
  }

  fun onDividerDragEnd() {
    val finalRatio = _uiState.value.previewRatio
    _uiState.update {
      it.copy(topRatio = finalRatio, previewRatio = finalRatio, isDraggingDivider = false)
    }
    repository.saveSplitRatio(finalRatio)
  }

  fun onResetRatio() {
    val defaultRatio = SplitPreferencesRepository.DEFAULT_SPLIT_RATIO
    _uiState.update {
      it.copy(topRatio = defaultRatio, previewRatio = defaultRatio, isDraggingDivider = false)
    }
    repository.saveSplitRatio(defaultRatio)
  }

  class Factory(private val repository: SplitPreferencesRepository) : ViewModelProvider.Factory {
    @Suppress("UNCHECKED_CAST")
    override fun <T : ViewModel> create(modelClass: Class<T>): T {
      if (modelClass.isAssignableFrom(DualViewViewModel::class.java)) {
        return DualViewViewModel(repository) as T
      }
      throw IllegalArgumentException("Unknown ViewModel class: ${modelClass.name}")
    }
  }
}

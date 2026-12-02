package com.example.voice

import android.content.Context
import android.content.Intent
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.speech.RecognitionListener
import android.speech.RecognizerIntent
import android.speech.SpeechRecognizer
import com.example.model.TradeField
import java.util.Locale
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update

sealed class VoiceTarget {
  data object Command : VoiceTarget()

  data class FieldDictation(val field: TradeField) : VoiceTarget()

  data class TrainField(val field: TradeField) : VoiceTarget()

  data class TrainAction(val action: VoiceAction) : VoiceTarget()
}

data class VoiceUiState(
  val isAvailable: Boolean = true,
  val isListening: Boolean = false,
  val continuousMode: Boolean = false,
  val focusedField: TradeField? = null,
  val activeTarget: VoiceTarget = VoiceTarget.Command,
  val partialTranscript: String = "",
  val lastFinalTranscript: String = "",
  val matchedKeywords: List<String> = emptyList(),
  val audioLevelNormalized: Float = 0f,
  val errorMessage: String? = null,
  val systemFallbackTarget: VoiceTarget? = null,
)

class VoiceCommandManager(
  private val context: Context,
  private val onFinalTranscript:
    (transcript: String, alternatives: List<String>, target: VoiceTarget) -> Unit,
) {
  private val mainHandler = Handler(Looper.getMainLooper())
  private var speechRecognizer: SpeechRecognizer? = null
  private var shouldRestartAfterResult = false
  private var lastPartialTranscript = ""
  private var hasDispatchedForSession = false
  private var awaitingStopResult = false
  private var stopTimeoutRunnable: Runnable? = null

  private val _state =
    MutableStateFlow(
      VoiceUiState(isAvailable = SpeechRecognizer.isRecognitionAvailable(context))
    )
  val state: StateFlow<VoiceUiState> = _state.asStateFlow()

  fun setContinuousMode(enabled: Boolean) {
    _state.update { it.copy(continuousMode = enabled) }
    shouldRestartAfterResult = enabled
  }

  fun setMatchedKeywords(keywords: List<String>) {
    _state.update { it.copy(matchedKeywords = keywords) }
  }

  fun clearError() {
    _state.update { it.copy(errorMessage = null) }
  }

  fun consumeSystemFallbackTarget() {
    _state.update { it.copy(systemFallbackTarget = null) }
  }

  fun handleExternalSpeechResults(alternatives: List<String>, target: VoiceTarget) {
    val cleaned = alternatives.map { it.trim() }.filter { it.isNotBlank() }
    val primary = cleaned.firstOrNull().orEmpty()
    if (primary.isBlank()) {
      _state.update { it.copy(errorMessage = "No speech recognized") }
      return
    }
    _state.update {
      it.copy(
        lastFinalTranscript = primary,
        partialTranscript = "",
        errorMessage = null,
        isListening = false,
        focusedField = null,
        activeTarget = VoiceTarget.Command,
      )
    }
    onFinalTranscript(primary, cleaned, target)
  }

  fun startListening(focusedField: TradeField? = null) {
    val target =
      if (focusedField != null) VoiceTarget.FieldDictation(focusedField)
      else VoiceTarget.Command
    startListeningForTarget(target)
  }

  fun startListeningForTarget(target: VoiceTarget) {
    mainHandler.post {
      cancelStopTimeout()
      awaitingStopResult = false
      hasDispatchedForSession = false
      lastPartialTranscript = ""

      if (!SpeechRecognizer.isRecognitionAvailable(context)) {
        _state.update {
          it.copy(
            isAvailable = false,
            isListening = false,
            errorMessage =
              "Background speech service unavailable — opening system voice prompt or use Cmd bar.",
            systemFallbackTarget = target,
          )
        }
        return@post
      }

      val isTraining = target is VoiceTarget.TrainField || target is VoiceTarget.TrainAction
      val focused = (target as? VoiceTarget.FieldDictation)?.field
      shouldRestartAfterResult = _state.value.continuousMode && target is VoiceTarget.Command

      _state.update {
        it.copy(
          focusedField = focused,
          activeTarget = target,
          partialTranscript = "",
          errorMessage = null,
          systemFallbackTarget = null,
        )
      }

      destroyRecognizer()
      try {
        val recognizer = SpeechRecognizer.createSpeechRecognizer(context)
        speechRecognizer = recognizer
        recognizer.setRecognitionListener(createListener())

        val intent =
          Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH).apply {
            putExtra(
              RecognizerIntent.EXTRA_LANGUAGE_MODEL,
              RecognizerIntent.LANGUAGE_MODEL_FREE_FORM,
            )
            putExtra(RecognizerIntent.EXTRA_LANGUAGE, Locale.getDefault().toLanguageTag())
            putExtra(RecognizerIntent.EXTRA_PARTIAL_RESULTS, true)
            putExtra(RecognizerIntent.EXTRA_MAX_RESULTS, if (isTraining) 5 else 4)
            putExtra(RecognizerIntent.EXTRA_SPEECH_INPUT_COMPLETE_SILENCE_LENGTH_MILLIS, 1800L)
            putExtra(
              RecognizerIntent.EXTRA_SPEECH_INPUT_POSSIBLY_COMPLETE_SILENCE_LENGTH_MILLIS,
              1500L,
            )
          }

        _state.update { it.copy(isListening = true) }
        recognizer.startListening(intent)
      } catch (e: Exception) {
        destroyRecognizer()
        _state.update {
          it.copy(
            isListening = false,
            errorMessage = "Could not start mic recognizer — opening fallback or use Cmd bar.",
            systemFallbackTarget = target,
          )
        }
      }
    }
  }

  fun stopListening() {
    shouldRestartAfterResult = false
    mainHandler.post {
      cancelStopTimeout()
      val activeTargetSnapshot = _state.value.activeTarget
      val partialSnapshot = _state.value.partialTranscript.ifBlank { lastPartialTranscript }.trim()
      val recognizer = speechRecognizer

      if (recognizer != null && _state.value.isListening) {
        // Tell SpeechRecognizer to finalize audio and deliver onResults() rather than
        // immediately destroying it, which would abort pending speech results.
        awaitingStopResult = true
        _state.update {
          it.copy(
            isListening = false,
            audioLevelNormalized = 0f,
          )
        }
        try {
          recognizer.stopListening()
        } catch (_: Exception) {
          finishStopWithoutCallback(partialSnapshot, activeTargetSnapshot)
          return@post
        }

        val timeoutTask = Runnable {
          if (awaitingStopResult) {
            finishStopWithoutCallback(partialSnapshot, activeTargetSnapshot)
          }
        }
        stopTimeoutRunnable = timeoutTask
        mainHandler.postDelayed(timeoutTask, 900L)
      } else {
        destroyRecognizer()
        resetIdleState()
      }
    }
  }

  private fun finishStopWithoutCallback(partialSnapshot: String, targetSnapshot: VoiceTarget) {
    awaitingStopResult = false
    destroyRecognizer()
    if (partialSnapshot.isNotBlank() && !hasDispatchedForSession) {
      hasDispatchedForSession = true
      _state.update {
        it.copy(
          lastFinalTranscript = partialSnapshot,
          partialTranscript = "",
          isListening = false,
          focusedField = null,
          activeTarget = VoiceTarget.Command,
          audioLevelNormalized = 0f,
        )
      }
      onFinalTranscript(partialSnapshot, listOf(partialSnapshot), targetSnapshot)
    } else {
      resetIdleState()
    }
  }

  private fun resetIdleState() {
    lastPartialTranscript = ""
    _state.update {
      it.copy(
        isListening = false,
        focusedField = null,
        activeTarget = VoiceTarget.Command,
        audioLevelNormalized = 0f,
        partialTranscript = "",
      )
    }
  }

  private fun cancelStopTimeout() {
    stopTimeoutRunnable?.let { mainHandler.removeCallbacks(it) }
    stopTimeoutRunnable = null
  }

  fun release() {
    shouldRestartAfterResult = false
    awaitingStopResult = false
    cancelStopTimeout()
    mainHandler.post { destroyRecognizer() }
  }

  private fun destroyRecognizer() {
    try {
      speechRecognizer?.destroy()
    } catch (_: Exception) {}
    speechRecognizer = null
  }

  private fun scheduleRestartIfContinuous() {
    if (!shouldRestartAfterResult || !_state.value.continuousMode) {
      _state.update {
        it.copy(
          isListening = false,
          focusedField = null,
          activeTarget = VoiceTarget.Command,
          audioLevelNormalized = 0f,
        )
      }
      return
    }
    mainHandler.postDelayed(
      {
        if (shouldRestartAfterResult && _state.value.continuousMode) {
          startListeningForTarget(VoiceTarget.Command)
        }
      },
      380L,
    )
  }

  private fun createListener(): RecognitionListener =
    object : RecognitionListener {
      override fun onReadyForSpeech(params: Bundle?) {
        _state.update { it.copy(isListening = true, errorMessage = null) }
      }

      override fun onBeginningOfSpeech() {}

      override fun onRmsChanged(rmsdB: Float) {
        val normalized = ((rmsdB + 2f) / 12f).coerceIn(0f, 1f)
        _state.update { it.copy(audioLevelNormalized = normalized) }
      }

      override fun onBufferReceived(buffer: ByteArray?) {}

      override fun onEndOfSpeech() {
        _state.update { it.copy(audioLevelNormalized = 0f) }
      }

      override fun onError(error: Int) {
        cancelStopTimeout()
        val wasAwaitingStop = awaitingStopResult
        awaitingStopResult = false

        val currentTarget = _state.value.activeTarget
        val rescuedPartial = _state.value.partialTranscript.ifBlank { lastPartialTranscript }.trim()
        lastPartialTranscript = ""

        if (rescuedPartial.isNotBlank() && !hasDispatchedForSession) {
          hasDispatchedForSession = true
          _state.update {
            it.copy(
              lastFinalTranscript = rescuedPartial,
              partialTranscript = "",
              errorMessage = null,
              isListening = false,
              focusedField = null,
              activeTarget = VoiceTarget.Command,
              audioLevelNormalized = 0f,
            )
          }
          onFinalTranscript(rescuedPartial, listOf(rescuedPartial), currentTarget)
          if (!wasAwaitingStop) {
            scheduleRestartIfContinuous()
          }
          return
        }

        val recoverableSilence =
          error == SpeechRecognizer.ERROR_NO_MATCH ||
            error == SpeechRecognizer.ERROR_SPEECH_TIMEOUT

        val engineFailure =
          error == SpeechRecognizer.ERROR_CLIENT ||
            error == SpeechRecognizer.ERROR_AUDIO ||
            error == SpeechRecognizer.ERROR_RECOGNIZER_BUSY

        val message =
          when (error) {
            SpeechRecognizer.ERROR_AUDIO -> "Microphone audio unavailable"
            SpeechRecognizer.ERROR_INSUFFICIENT_PERMISSIONS -> "Microphone permission required"
            SpeechRecognizer.ERROR_NETWORK,
            SpeechRecognizer.ERROR_NETWORK_TIMEOUT -> "Speech recognition network error"
            SpeechRecognizer.ERROR_NO_MATCH ->
              if (shouldRestartAfterResult && _state.value.continuousMode) null
              else "Didn't catch a command — tap Voice Mic or use the Cmd bar"
            SpeechRecognizer.ERROR_SPEECH_TIMEOUT ->
              if (shouldRestartAfterResult && _state.value.continuousMode) null
              else "No speech detected — tap Voice Mic or use the Cmd bar"
            SpeechRecognizer.ERROR_RECOGNIZER_BUSY -> "Speech recognizer busy"
            else -> "Voice recognition unavailable ($error) — use Cmd bar or system mic"
          }

        val fallbackTarget =
          if (engineFailure && !wasAwaitingStop && !_state.value.continuousMode) {
            currentTarget
          } else {
            null
          }

        _state.update {
          it.copy(
            errorMessage = message,
            partialTranscript = "",
            systemFallbackTarget = fallbackTarget,
          )
        }

        if (recoverableSilence && !wasAwaitingStop && shouldRestartAfterResult && _state.value.continuousMode) {
          scheduleRestartIfContinuous()
        } else {
          shouldRestartAfterResult = false
          _state.update {
            it.copy(
              isListening = false,
              focusedField = null,
              activeTarget = VoiceTarget.Command,
              audioLevelNormalized = 0f,
            )
          }
        }
      }

      override fun onResults(results: Bundle?) {
        cancelStopTimeout()
        val wasAwaitingStop = awaitingStopResult
        awaitingStopResult = false

        val rawAlternatives =
          results
            ?.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION)
            ?.map { it.trim() }
            ?.filter { it.isNotBlank() }
            .orEmpty()
        val rescued = lastPartialTranscript.trim()
        val alternatives =
          if (rawAlternatives.isNotEmpty()) rawAlternatives
          else if (rescued.isNotBlank()) listOf(rescued) else emptyList()

        val spoken = alternatives.firstOrNull().orEmpty()
        val target = _state.value.activeTarget
        lastPartialTranscript = ""

        _state.update {
          it.copy(
            lastFinalTranscript = spoken.ifBlank { it.lastFinalTranscript },
            partialTranscript = "",
            errorMessage = null,
          )
        }

        if (spoken.isNotBlank() && !hasDispatchedForSession) {
          hasDispatchedForSession = true
          onFinalTranscript(spoken, alternatives, target)
        }

        if (wasAwaitingStop) {
          destroyRecognizer()
          resetIdleState()
        } else {
          scheduleRestartIfContinuous()
        }
      }

      override fun onPartialResults(partialResults: Bundle?) {
        val partial =
          partialResults
            ?.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION)
            ?.firstOrNull()
            ?.trim()
            .orEmpty()
        if (partial.isNotBlank()) {
          lastPartialTranscript = partial
          _state.update { it.copy(partialTranscript = partial) }
        }
      }

      override fun onEvent(eventType: Int, params: Bundle?) {}
    }
}

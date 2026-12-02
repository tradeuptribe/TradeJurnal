package com.example

import android.app.Application
import androidx.test.core.app.ApplicationProvider
import com.example.ui.TradeJournalViewModel
import com.example.ui.TradebookUiState
import com.example.voice.VoiceTarget
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class TradeJournalVoiceRobolectricTest {

  private suspend fun awaitUiState(
    app: Application,
    viewModel: TradeJournalViewModel,
    timeoutMs: Long = 5000L,
    predicate: (TradebookUiState) -> Boolean,
  ): TradebookUiState {
    val deadline = System.currentTimeMillis() + timeoutMs
    while (System.currentTimeMillis() < deadline) {
      shadowOf(app.mainLooper).idle()
      val state = viewModel.uiState.value
      if (predicate(state)) return state
      delay(20L)
    }
    shadowOf(app.mainLooper).idle()
    return viewModel.uiState.value
  }

  @Test
  fun `voice commands and alternatives update current trade form fields in uiState`() = runBlocking {
    val app = ApplicationProvider.getApplicationContext<Application>()
    val viewModel = TradeJournalViewModel(app)

    // Keep SharingStarted.WhileSubscribed active during the test
    val collectorJob = launch(Dispatchers.Unconfined) { viewModel.uiState.collect {} }

    try {
      val initial = awaitUiState(app, viewModel) { it.currentTrade != null }
      assertTrue(initial.currentTrade != null)

      // Primary voice command updates EntryPrice
      viewModel.submitVoiceCommandText("Enter entry price 25600")
      val afterEntry = awaitUiState(app, viewModel) { it.currentTrade?.entryPrice == "25600" }
      assertEquals("25600", afterEntry.currentTrade?.entryPrice)

      // Secondary STT alternative matches when primary fails to match
      viewModel.handleVoiceTranscript(
        transcript = "end her stop odd 25450",
        alternatives = listOf("end her stop odd 25450", "enter stop loss 25450"),
        target = VoiceTarget.Command,
      )
      val afterStopLoss = awaitUiState(app, viewModel) { it.currentTrade?.stopLoss == "25450" }
      assertEquals("25450", afterStopLoss.currentTrade?.stopLoss)

      // Context voice command updates auto-expanding Context field
      viewModel.submitVoiceCommandText(
        "Enter context NIFTY 50 broke opening range high with strong breadth"
      )
      val afterContext =
        awaitUiState(app, viewModel) {
          it.currentTrade?.context?.contains("opening range high", ignoreCase = true) == true
        }
      assertTrue(afterContext.currentTrade!!.context.contains("NIFTY 50"))
    } finally {
      collectorJob.cancel()
    }
  }
}

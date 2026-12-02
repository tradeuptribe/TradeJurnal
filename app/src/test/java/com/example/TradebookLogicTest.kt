package com.example

import com.example.data.local.CsvCodec
import com.example.data.sheets.OAuthMethod
import com.example.data.sheets.StoredOAuthSession
import com.example.model.DashboardCalculator
import com.example.model.TradeEntry
import com.example.model.TradeField
import com.example.voice.UserVoiceProfile
import com.example.voice.VoiceAction
import com.example.voice.VoiceCommandParser
import com.example.voice.VoiceTrainingRepository
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class TradebookLogicTest {

  @Test
  fun `voice parser handles Enter field name value syntax`() {
    val result = VoiceCommandParser.parse("Enter entry price 25600")
    assertEquals(1, result.fieldUpdates.size)
    assertEquals(TradeField.ENTRY_PRICE, result.fieldUpdates.first().field)
    assertEquals("25600", result.fieldUpdates.first().value)
  }

  @Test
  fun `voice parser handles chained Enter commands for entry price, stop loss, and context`() {
    val result =
      VoiceCommandParser.parse(
        "Enter entry price 25600 enter stop loss 25450 enter context breakout above VWAP with strong momentum"
      )
    val byField = result.fieldUpdates.associateBy { it.field }
    assertEquals("25600", byField[TradeField.ENTRY_PRICE]?.value)
    assertEquals("25450", byField[TradeField.STOP_LOSS]?.value)
    assertTrue(
      byField[TradeField.CONTEXT]?.value?.contains("Breakout above VWAP", ignoreCase = true) == true
    )
  }

  @Test
  fun `voice parser applies personalized UserVoiceProfile trained aliases`() {
    val trainedProfile =
      UserVoiceProfile(
        profileId = "arjun",
        userName = "Arjun",
        fieldAliases =
          mapOf(
            "enter my risk" to TradeField.STOP_LOSS,
            VoiceTrainingRepository.cleanSpokenAlias("Enter entry price 25600") to
              TradeField.ENTRY_PRICE,
          ),
        actionAliases = mapOf("push journal" to VoiceAction.UPLOAD),
      )

    val parsedField = VoiceCommandParser.parse("enter my risk 25420", voiceProfile = trainedProfile)
    assertEquals(TradeField.STOP_LOSS, parsedField.fieldUpdates.first().field)
    assertEquals("25420", parsedField.fieldUpdates.first().value)

    val parsedAction = VoiceCommandParser.parse("push journal", voiceProfile = trainedProfile)
    assertEquals(VoiceAction.UPLOAD, parsedAction.action)
  }

  @Test
  fun `voice parser handles new trade with multiple fields`() {
    val result =
      VoiceCommandParser.parse(
        "New trade instrument bank nifty direction short entry price 51200 stop loss 51350 target 50900 position size 30"
      )
    assertEquals(VoiceAction.NEW_TRADE, result.action)
    val byField = result.fieldUpdates.associateBy { it.field }
    assertEquals("BANKNIFTY", byField[TradeField.INSTRUMENT]?.value)
    assertEquals("Short", byField[TradeField.DIRECTION]?.value)
    assertEquals("51200", byField[TradeField.ENTRY_PRICE]?.value)
    assertEquals("51350", byField[TradeField.STOP_LOSS]?.value)
    assertEquals("50900", byField[TradeField.TARGET]?.value)
    assertEquals("30", byField[TradeField.POSITION_SIZE]?.value)
  }

  @Test
  fun `voice parser preserves long context without colliding with keywords inside prose`() {
    val longContext =
      "Nifty broke above previous day high with strong volume and I avoided a short trap near the target zone because breadth remained firmly positive across all major constituents for over two hundred characters."
    val result = VoiceCommandParser.parse("Context $longContext")
    assertEquals(1, result.fieldUpdates.size)
    assertEquals(TradeField.CONTEXT, result.fieldUpdates.first().field)
    assertTrue(result.fieldUpdates.first().value.length > 180)
    assertTrue(result.fieldUpdates.first().value.contains("short trap near the target zone"))
  }

  @Test
  fun `voice parser handles upload and next trade commands`() {
    assertEquals(VoiceAction.UPLOAD, VoiceCommandParser.parse("upload to sheet").action)
    assertEquals(VoiceAction.NEXT_TRADE, VoiceCommandParser.parse("go to next trade").action)
  }

  @Test
  fun `dashboard calculator computes total pnl, win loss ratio, and cumulative curve`() {
    val trades =
      listOf(
        TradeEntry(
          tradeNo = "1",
          date = "2026-12-01",
          instrument = "NIFTY 50",
          direction = "Long",
          entryPrice = "24000",
          exitPrice = "24100",
          positionSize = "50",
        ),
        TradeEntry(
          tradeNo = "2",
          date = "2026-12-01",
          instrument = "NIFTY 50",
          direction = "Short",
          entryPrice = "24200",
          exitPrice = "24240",
          positionSize = "50",
        ),
        TradeEntry(
          tradeNo = "3",
          date = "2026-12-02",
          instrument = "BANKNIFTY",
          direction = "Long",
          entryPrice = "51000",
          exitPrice = "51100",
          positionSize = "30",
        ),
      )

    val summary = DashboardCalculator.compute(trades)
    assertEquals(3, summary.closedTrades)
    assertEquals(6000.0, summary.totalPnL, 0.01)
    assertEquals(2, summary.wins)
    assertEquals(1, summary.losses)
    assertEquals("2.00 : 1", summary.winLossRatioLabel)
    assertEquals(3, summary.cumulativeSeries.size)
    assertEquals(5000.0, summary.cumulativeSeries[0].cumulativePnL, 0.01)
    assertEquals(3000.0, summary.cumulativeSeries[1].cumulativePnL, 0.01)
    assertEquals(6000.0, summary.cumulativeSeries[2].cumulativePnL, 0.01)
  }

  @Test
  fun `voice parser handles STT punctuation, homophones, space-grouped numbers, and enter price`() {
    val punctuated = VoiceCommandParser.parse("Enter, entry price, 25 600")
    assertEquals(TradeField.ENTRY_PRICE, punctuated.fieldUpdates.first().field)
    assertEquals("25600", punctuated.fieldUpdates.first().value)

    val enterPriceOnly = VoiceCommandParser.parse("Enter price at 25,650")
    assertEquals(TradeField.ENTRY_PRICE, enterPriceOnly.fieldUpdates.first().field)
    assertEquals("25650", enterPriceOnly.fieldUpdates.first().value)

    val sttStopLoss = VoiceCommandParser.parse("Enter stop lodd 25450")
    assertEquals(TradeField.STOP_LOSS, sttStopLoss.fieldUpdates.first().field)
    assertEquals("25450", sttStopLoss.fieldUpdates.first().value)

    val contextWithUploadWord =
      VoiceCommandParser.parse("Enter context waiting to upload screenshot after close")
    assertEquals(VoiceAction.NONE, contextWithUploadWord.action)
    assertEquals(TradeField.CONTEXT, contextWithUploadWord.fieldUpdates.first().field)
    assertTrue(contextWithUploadWord.fieldUpdates.first().value.contains("upload screenshot"))
  }

  @Test
  fun `stored OAuth session checks token expiry buffer and refresh token availability`() {
    val now = 1_700_000_000_000L
    val empty = StoredOAuthSession()
    assertFalse(empty.hasFreshAccessToken(now))
    assertFalse(empty.hasRefreshToken())
    assertEquals(OAuthMethod.NONE, empty.authMethod)

    val fresh =
      StoredOAuthSession(
        accessToken = "ya29.valid",
        refreshToken = "1//refresh",
        expiresAtMillis = now + 300_000L,
        authMethod = OAuthMethod.PKCE_BROWSER,
      )
    assertTrue(fresh.hasFreshAccessToken(now))
    assertTrue(fresh.hasRefreshToken())

    val expiringSoon = fresh.copy(expiresAtMillis = now + 60_000L)
    assertFalse(expiringSoon.hasFreshAccessToken(now))
    assertTrue(expiringSoon.hasRefreshToken())

    val expired = fresh.copy(expiresAtMillis = now - 5_000L)
    assertFalse(expired.hasFreshAccessToken(now))
  }

  @Test
  fun `csv codec round-trips 14 columns with commas, quotes, BOM, and multiline context`() {
    val longMultilineContext =
      "Breakout above \"VWAP\" and PDH, strong volume confirmation across banking & IT names.\n" +
        "Stayed disciplined with 25,450 SL and trailed to target zone cleanly for more than two hundred characters total."
    val trades =
      listOf(
        TradeEntry(
          tradeNo = "1",
          date = "2026-12-02",
          day = "Wednesday",
          instrument = "NIFTY 50",
          direction = "Long",
          entryTime = "09:32",
          exitTime = "10:15",
          entryPrice = "25600",
          exitPrice = "25720",
          stopLoss = "25450",
          positionSize = "50",
          target = "25750",
          context = longMultilineContext,
          tradeReview = "Clean \"A+\" execution, followed plan",
        ),
        TradeEntry(
          tradeNo = "2",
          date = "2026-12-02",
          day = "Wednesday",
          instrument = "BANKNIFTY",
          direction = "Short",
          entryTime = "11:05",
          entryPrice = "51200",
          stopLoss = "51350",
          positionSize = "30",
          target = "50900",
          context = "Failed breakdown retest",
        ),
      )

    val encoded = CsvCodec.encode(trades)
    assertTrue(encoded.startsWith("Trade No,Date,Day,Instrument,Direction"))

    val decoded = CsvCodec.decode("\uFEFF$encoded")
    assertEquals(2, decoded.size)
    assertEquals("1", decoded[0].tradeNo)
    assertEquals("NIFTY 50", decoded[0].instrument)
    assertEquals("25600", decoded[0].entryPrice)
    assertEquals("25450", decoded[0].stopLoss)
    assertEquals(longMultilineContext, decoded[0].context)
    assertEquals("Clean \"A+\" execution, followed plan", decoded[0].tradeReview)
    assertEquals(2, decoded[0].sheetRowIndex)
    assertFalse(decoded[0].isDirty)

    assertEquals("2", decoded[1].tradeNo)
    assertEquals("BANKNIFTY", decoded[1].instrument)
    assertEquals("Short", decoded[1].direction)
    assertEquals(3, decoded[1].sheetRowIndex)
  }

  @Test
  fun `voice parser handles save to csv command`() {
    assertEquals(VoiceAction.UPLOAD, VoiceCommandParser.parse("save to csv").action)
    assertEquals(VoiceAction.UPLOAD, VoiceCommandParser.parse("export csv").action)
  }
}

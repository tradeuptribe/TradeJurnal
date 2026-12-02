package com.example.voice

import com.example.model.TradeEntry
import com.example.model.TradeField
import java.time.LocalDate
import java.time.format.DateTimeFormatter
import java.util.Locale

enum class VoiceAction {
  NONE,
  NEW_TRADE,
  NEXT_TRADE,
  PREVIOUS_TRADE,
  UPLOAD,
}

data class ParsedFieldUpdate(
  val field: TradeField,
  val value: String,
  val append: Boolean = false,
)

data class ParsedVoiceCommand(
  val rawTranscript: String,
  val action: VoiceAction = VoiceAction.NONE,
  val fieldUpdates: List<ParsedFieldUpdate> = emptyList(),
  val matchedKeywords: List<String> = emptyList(),
)

object VoiceCommandParser {

  private data class Trigger(
    val phrase: String,
    val field: TradeField,
    val isAppend: Boolean = false,
  )

  private val baseFieldPhrases: List<Trigger> =
    listOf(
      Trigger("trade number", TradeField.TRADE_NO),
      Trigger("trade no", TradeField.TRADE_NO),
      Trigger("trade date", TradeField.DATE),
      Trigger("day of week", TradeField.DAY),
      Trigger("instrument", TradeField.INSTRUMENT),
      Trigger("symbol", TradeField.INSTRUMENT),
      Trigger("ticker", TradeField.INSTRUMENT),
      Trigger("script", TradeField.INSTRUMENT),
      Trigger("direction", TradeField.DIRECTION),
      Trigger("position type", TradeField.DIRECTION),
      Trigger("entry time", TradeField.ENTRY_TIME),
      Trigger("entered at", TradeField.ENTRY_TIME),
      Trigger("exit time", TradeField.EXIT_TIME),
      Trigger("exited at", TradeField.EXIT_TIME),
      Trigger("entryprice", TradeField.ENTRY_PRICE),
      Trigger("entry price", TradeField.ENTRY_PRICE),
      Trigger("entry prize", TradeField.ENTRY_PRICE),
      Trigger("entry press", TradeField.ENTRY_PRICE),
      Trigger("entry field", TradeField.ENTRY_PRICE),
      Trigger("bought at", TradeField.ENTRY_PRICE),
      Trigger("buy price", TradeField.ENTRY_PRICE),
      Trigger("exitprice", TradeField.EXIT_PRICE),
      Trigger("exit price", TradeField.EXIT_PRICE),
      Trigger("sold at", TradeField.EXIT_PRICE),
      Trigger("sell price", TradeField.EXIT_PRICE),
      Trigger("stop loss", TradeField.STOP_LOSS),
      Trigger("stop lost", TradeField.STOP_LOSS),
      Trigger("stop load", TradeField.STOP_LOSS),
      Trigger("stop lodd", TradeField.STOP_LOSS),
      Trigger("stop odd", TradeField.STOP_LOSS),
      Trigger("stop laws", TradeField.STOP_LOSS),
      Trigger("stop last", TradeField.STOP_LOSS),
      Trigger("stoploss", TradeField.STOP_LOSS),
      Trigger("stop-loss", TradeField.STOP_LOSS),
      Trigger("position size", TradeField.POSITION_SIZE),
      Trigger("lot size", TradeField.POSITION_SIZE),
      Trigger("quantity", TradeField.POSITION_SIZE),
      Trigger("qty", TradeField.POSITION_SIZE),
      Trigger("lots", TradeField.POSITION_SIZE),
      Trigger("size", TradeField.POSITION_SIZE),
      Trigger("target price", TradeField.TARGET),
      Trigger("take profit", TradeField.TARGET),
      Trigger("target", TradeField.TARGET),
      Trigger("append trade review", TradeField.TRADE_REVIEW, isAppend = true),
      Trigger("add trade review", TradeField.TRADE_REVIEW, isAppend = true),
      Trigger("trade review", TradeField.TRADE_REVIEW),
      Trigger("append review", TradeField.TRADE_REVIEW, isAppend = true),
      Trigger("add review", TradeField.TRADE_REVIEW, isAppend = true),
      Trigger("review", TradeField.TRADE_REVIEW),
      Trigger("append context", TradeField.CONTEXT, isAppend = true),
      Trigger("add context", TradeField.CONTEXT, isAppend = true),
      Trigger("trade context", TradeField.CONTEXT),
      Trigger("context", TradeField.CONTEXT),
      Trigger("notes", TradeField.CONTEXT, isAppend = true),
      Trigger("note", TradeField.CONTEXT, isAppend = true),
      Trigger("entry", TradeField.ENTRY_PRICE),
      Trigger("exit", TradeField.EXIT_PRICE),
      Trigger("sl", TradeField.STOP_LOSS),
      Trigger("tp", TradeField.TARGET),
      Trigger("date", TradeField.DATE),
      Trigger("day", TradeField.DAY),
    )

  private val directPhraseTriggers: List<Trigger> =
    listOf(
      Trigger("enter price", TradeField.ENTRY_PRICE),
      Trigger("set price", TradeField.ENTRY_PRICE),
      Trigger("fill price", TradeField.ENTRY_PRICE),
      Trigger("update price", TradeField.ENTRY_PRICE),
    )

  private val commandPrefixes = listOf("enter ", "set ", "fill ", "update ", "put ")

  private fun buildAllTriggers(voiceProfile: UserVoiceProfile?): List<Trigger> {
    val combined = mutableListOf<Trigger>()

    // 1. User-trained personal voice aliases get highest priority (plus "enter <alias>")
    voiceProfile?.fieldAliases?.forEach { (alias, field) ->
      val cleanAlias = alias.trim().lowercase(Locale.ENGLISH)
      if (cleanAlias.isNotBlank()) {
        combined.add(Trigger(cleanAlias, field))
        if (!cleanAlias.startsWith("enter ")) {
          combined.add(Trigger("enter $cleanAlias", field))
        }
      }
    }

    combined.addAll(directPhraseTriggers)

    // 2. Built-in triggers with explicit "Enter <field name>" support ("Enter entry price 25600")
    baseFieldPhrases.forEach { base ->
      combined.add(base)
      commandPrefixes.forEach { prefix ->
        combined.add(
          Trigger(
            phrase = "$prefix${base.phrase}",
            field = base.field,
            isAppend = base.isAppend,
          )
        )
      }
    }

    return combined.distinctBy { it.phrase to it.field }.sortedByDescending { it.phrase.length }
  }

  private val defaultNewTradePhrases =
    listOf(
      "create a new trade",
      "start a new trade",
      "open a new trade",
      "add a new trade",
      "create new trade",
      "start new trade",
      "open new trade",
      "add new trade",
      "new trade",
    )

  private val defaultNextTradePhrases =
    listOf("go to next trade", "move to next trade", "switch to next trade", "next trade")

  private val defaultPrevTradePhrases =
    listOf("go to previous trade", "previous trade", "prev trade", "go back trade")

  private val defaultUploadPhrases =
    listOf(
      "upload data to sheet",
      "upload to google sheet",
      "upload to sheet",
      "save to google sheet",
      "save to sheet",
      "save to csv file",
      "save to csv",
      "save csv",
      "export to csv",
      "export csv",
      "sync csv",
      "push to sheet",
      "sync to sheet",
      "sync sheet",
      "upload trade",
      "sync trade",
      "upload",
      "sync",
    )

  fun parse(
    transcript: String,
    focusedField: TradeField? = null,
    voiceProfile: UserVoiceProfile? = null,
  ): ParsedVoiceCommand {
    val cleaned = transcript.trim()
    if (cleaned.isEmpty()) return ParsedVoiceCommand(rawTranscript = transcript)

    val lower = cleaned.lowercase(Locale.ENGLISH)

    val newTradePhrases =
      (voiceProfile?.aliasesForAction(VoiceAction.NEW_TRADE).orEmpty() + defaultNewTradePhrases)
        .sortedByDescending { it.length }
    val nextTradePhrases =
      (voiceProfile?.aliasesForAction(VoiceAction.NEXT_TRADE).orEmpty() + defaultNextTradePhrases)
        .sortedByDescending { it.length }
    val prevTradePhrases =
      (voiceProfile?.aliasesForAction(VoiceAction.PREVIOUS_TRADE).orEmpty() +
          defaultPrevTradePhrases)
        .sortedByDescending { it.length }
    val uploadPhrases =
      (voiceProfile?.aliasesForAction(VoiceAction.UPLOAD).orEmpty() + defaultUploadPhrases)
        .sortedByDescending { it.length }

    // If focused dictation is active for Context or Trade Review, check for explicit end commands
    // first, otherwise route the full spoken text straight into that field!
    if (focusedField != null) {
      val commandCheck =
        detectActionOnly(lower, newTradePhrases, nextTradePhrases, prevTradePhrases, uploadPhrases)
      if (commandCheck != VoiceAction.NONE && cleaned.split(" ").size <= 5) {
        return ParsedVoiceCommand(
          rawTranscript = cleaned,
          action = commandCheck,
          matchedKeywords = listOf(commandCheck.name),
        )
      }
      return ParsedVoiceCommand(
        rawTranscript = cleaned,
        fieldUpdates = listOf(ParsedFieldUpdate(focusedField, cleaned, append = true)),
        matchedKeywords = listOf(focusedField.columnHeader),
      )
    }

    var detectedAction = VoiceAction.NONE
    val matchedKeywords = mutableListOf<String>()
    // Normalize punctuation right after command verbs ("Enter, entry price, 25600" -> "Enter entry price, 25600")
    var workingText =
      cleaned
        .replace(Regex("\\b(enter|set|fill|update|put)\\s*[,.:;]+\\s*", RegexOption.IGNORE_CASE), "$1 ")
        .replace(Regex("\\s{2,}"), " ")
        .trim()

    // 1. Extract leading/trailing action commands (e.g., "new trade ..." or "... upload")
    for (phrase in newTradePhrases) {
      val idx = workingText.lowercase(Locale.ENGLISH).indexOf(phrase)
      if (idx >= 0) {
        detectedAction = VoiceAction.NEW_TRADE
        matchedKeywords.add("New trade")
        workingText =
          (workingText.substring(0, idx) + " " + workingText.substring(idx + phrase.length)).trim()
        break
      }
    }

    if (detectedAction == VoiceAction.NONE) {
      for (phrase in nextTradePhrases) {
        val idx = workingText.lowercase(Locale.ENGLISH).indexOf(phrase)
        if (idx >= 0) {
          detectedAction = VoiceAction.NEXT_TRADE
          matchedKeywords.add("Next trade")
          workingText =
            (workingText.substring(0, idx) + " " + workingText.substring(idx + phrase.length))
              .trim()
          break
        }
      }
    }

    if (detectedAction == VoiceAction.NONE) {
      for (phrase in prevTradePhrases) {
        val idx = workingText.lowercase(Locale.ENGLISH).indexOf(phrase)
        if (idx >= 0) {
          detectedAction = VoiceAction.PREVIOUS_TRADE
          matchedKeywords.add("Previous trade")
          workingText =
            (workingText.substring(0, idx) + " " + workingText.substring(idx + phrase.length))
              .trim()
          break
        }
      }
    }

    // Check upload command (do not steal "upload"/"sync" inside Context or Trade Review prose)
    var shouldUploadAfterUpdates = false
    val firstProseStart = findNextProseTrigger(workingText.lowercase(Locale.ENGLISH), 0)
    for (phrase in uploadPhrases) {
      val regex = Regex("(^|\\s)${Regex.escape(phrase)}(\\s|$|[.,!?])", RegexOption.IGNORE_CASE)
      val match = regex.find(workingText)
      if (match != null && (firstProseStart == null || match.range.first < firstProseStart)) {
        shouldUploadAfterUpdates = true
        matchedKeywords.add("Upload")
        workingText = workingText.removeRange(match.range).trim()
        break
      }
    }

    if (detectedAction == VoiceAction.NONE && shouldUploadAfterUpdates) {
      detectedAction = VoiceAction.UPLOAD
    }

    // 2. Locate field trigger occurrences left-to-right (supporting "Enter <field name> <value>")
    data class TriggerMatch(val start: Int, val end: Int, val trigger: Trigger)

    val allTriggers = buildAllTriggers(voiceProfile)
    val matches = mutableListOf<TriggerMatch>()
    val workingLower = workingText.lowercase(Locale.ENGLISH)
    var searchCursor = 0
    while (searchCursor < workingLower.length) {
      var bestMatch: TriggerMatch? = null
      for (trigger in allTriggers) {
        val pattern = Regex("\\b${Regex.escape(trigger.phrase)}\\b", RegexOption.IGNORE_CASE)
        val m = pattern.find(workingLower, searchCursor)
        if (m != null) {
          if (
            bestMatch == null ||
              m.range.first < bestMatch.start ||
              (m.range.first == bestMatch.start &&
                trigger.phrase.length > bestMatch.trigger.phrase.length)
          ) {
            bestMatch = TriggerMatch(m.range.first, m.range.last + 1, trigger)
          }
        }
      }
      if (bestMatch == null) break
      matches.add(bestMatch)
      if (
        bestMatch.trigger.field == TradeField.CONTEXT ||
          bestMatch.trigger.field == TradeField.TRADE_REVIEW
      ) {
        val nextProse = findNextProseTrigger(workingLower, bestMatch.end)
        if (nextProse != null) {
          searchCursor = nextProse
        } else {
          break
        }
      } else {
        searchCursor = bestMatch.end
      }
    }

    val updates = mutableListOf<ParsedFieldUpdate>()
    for (i in matches.indices) {
      val current = matches[i]
      val valueEnd = if (i + 1 < matches.size) matches[i + 1].start else workingText.length
      var rawValue = workingText.substring(current.end, valueEnd).trim()
      rawValue = stripFillerSeparators(rawValue)
      if (rawValue.isBlank()) continue

      val normalized = normalizeFieldValue(current.trigger.field, rawValue, voiceProfile)
      if (normalized.isNotBlank()) {
        updates.add(
          ParsedFieldUpdate(
            field = current.trigger.field,
            value = normalized,
            append = current.trigger.isAppend,
          )
        )
        matchedKeywords.add("${current.trigger.field.columnHeader}: $normalized")
      }
    }

    // 3. Handle standalone direction shorthand if no field keywords matched (e.g., "go long", "short")
    if (updates.isEmpty() && workingText.isNotBlank()) {
      val dirMatch = extractStandaloneDirection(workingText)
      if (dirMatch != null) {
        updates.add(ParsedFieldUpdate(TradeField.DIRECTION, dirMatch))
        matchedKeywords.add("Direction: $dirMatch")
      }
    }

    val finalAction =
      if (shouldUploadAfterUpdates && detectedAction == VoiceAction.NONE) {
        VoiceAction.UPLOAD
      } else if (shouldUploadAfterUpdates && detectedAction == VoiceAction.NEW_TRADE) {
        VoiceAction.NEW_TRADE
      } else {
        detectedAction
      }

    return ParsedVoiceCommand(
      rawTranscript = cleaned,
      action = finalAction,
      fieldUpdates = updates,
      matchedKeywords = matchedKeywords.distinct(),
    )
  }

  private fun stripFillerSeparators(raw: String): String {
    return raw
      .trimStart(':', '-', ',', ' ', '.')
      .replace(Regex("^(is|as|to|equals|at|for|of|around|value|with)\\s+", RegexOption.IGNORE_CASE), "")
      .trim()
  }

  private fun findNextProseTrigger(lowerText: String, fromIndex: Int): Int? {
    val proseTriggers =
      listOf(
        "enter append trade review",
        "enter add trade review",
        "enter trade review",
        "enter review",
        "append trade review",
        "add trade review",
        "trade review",
        "append review",
        "add review",
        "review",
        "enter append context",
        "enter add context",
        "enter context",
        "append context",
        "add context",
        "trade context",
        "context",
      )
    var earliest: Int? = null
    for (phrase in proseTriggers) {
      val m = Regex("\\b${Regex.escape(phrase)}\\b").find(lowerText, fromIndex)
      if (m != null && (earliest == null || m.range.first < earliest)) {
        earliest = m.range.first
      }
    }
    return earliest
  }

  private fun detectActionOnly(
    lower: String,
    newTradePhrases: List<String>,
    nextTradePhrases: List<String>,
    prevTradePhrases: List<String>,
    uploadPhrases: List<String>,
  ): VoiceAction {
    if (newTradePhrases.any { lower.contains(it) }) return VoiceAction.NEW_TRADE
    if (nextTradePhrases.any { lower.contains(it) }) return VoiceAction.NEXT_TRADE
    if (prevTradePhrases.any { lower.contains(it) }) return VoiceAction.PREVIOUS_TRADE
    if (uploadPhrases.any { lower == it || lower.endsWith(" $it") }) return VoiceAction.UPLOAD
    return VoiceAction.NONE
  }

  private fun extractStandaloneDirection(text: String): String? {
    val lower = text.lowercase(Locale.ENGLISH).trim()
    return when {
      lower in listOf("long", "go long", "buy", "bullish", "call") -> TradeEntry.DIRECTION_LONG
      lower in listOf("short", "go short", "sell", "bearish", "put") -> TradeEntry.DIRECTION_SHORT
      else -> null
    }
  }

  internal fun normalizeFieldValue(
    field: TradeField,
    raw: String,
    voiceProfile: UserVoiceProfile? = null,
  ): String {
    val trimmed = raw.trim()
    return when (field) {
      TradeField.TRADE_NO -> extractNumberString(trimmed) ?: trimmed
      TradeField.DATE -> normalizeDate(trimmed)
      TradeField.DAY -> normalizeDay(trimmed)
      TradeField.INSTRUMENT -> normalizeInstrument(trimmed, voiceProfile)
      TradeField.DIRECTION -> normalizeDirection(trimmed)
      TradeField.ENTRY_TIME,
      TradeField.EXIT_TIME -> normalizeTime(trimmed)
      TradeField.ENTRY_PRICE,
      TradeField.EXIT_PRICE,
      TradeField.STOP_LOSS,
      TradeField.TARGET -> extractNumberString(trimmed) ?: trimmed
      TradeField.POSITION_SIZE -> extractPositionSize(trimmed)
      TradeField.CONTEXT,
      TradeField.TRADE_REVIEW -> trimmed.replaceFirstChar { it.uppercase() }
    }
  }

  private fun normalizeInstrument(raw: String, voiceProfile: UserVoiceProfile?): String {
    val lower = raw.lowercase(Locale.ENGLISH).replace(Regex("\\s+"), " ").trim()
    voiceProfile?.instrumentAliases?.get(lower)?.let { return it }
    return when {
      lower.contains("bank nifty") || lower == "banknifty" -> "BANKNIFTY"
      lower.contains("fin nifty") || lower == "finnifty" -> "FINNIFTY"
      lower.contains("midcap nifty") || lower == "midcpnifty" -> "MIDCPNIFTY"
      lower == "nifty" || lower == "nifty 50" || lower == "nifty fifty" -> "NIFTY 50"
      lower.contains("sensex") -> "SENSEX"
      lower.contains("bankex") -> "BANKEX"
      else -> raw.uppercase(Locale.ENGLISH)
    }
  }

  private fun normalizeDirection(raw: String): String {
    val lower = raw.lowercase(Locale.ENGLISH)
    return when {
      lower.contains("short") ||
        lower.contains("sell") ||
        lower.contains("bear") ||
        lower.contains("put") -> TradeEntry.DIRECTION_SHORT
      lower.contains("long") ||
        lower.contains("buy") ||
        lower.contains("bull") ||
        lower.contains("call") -> TradeEntry.DIRECTION_LONG
      else -> raw.replaceFirstChar { it.uppercase() }
    }
  }

  private fun normalizeDate(raw: String): String {
    val lower = raw.lowercase(Locale.ENGLISH).trim()
    val fmt = DateTimeFormatter.ofPattern("yyyy-MM-dd", Locale.US)
    return when (lower) {
      "today" -> LocalDate.now().format(fmt)
      "yesterday" -> LocalDate.now().minusDays(1).format(fmt)
      "tomorrow" -> LocalDate.now().plusDays(1).format(fmt)
      else -> raw
    }
  }

  private fun normalizeDay(raw: String): String {
    val days =
      listOf("Monday", "Tuesday", "Wednesday", "Thursday", "Friday", "Saturday", "Sunday")
    val match = days.firstOrNull { raw.contains(it, ignoreCase = true) }
    return match ?: raw.replaceFirstChar { it.uppercase() }
  }

  private fun normalizeTime(raw: String): String {
    val lower = raw.lowercase(Locale.ENGLISH).trim()
    if (lower == "now" || lower == "current time") return TradeEntry.nowTimeString()

    val colonMatch = Regex("(\\d{1,2})[:.](\\d{2})").find(lower)
    if (colonMatch != null) {
      var h = colonMatch.groupValues[1].toIntOrNull() ?: return raw
      val m = colonMatch.groupValues[2].toIntOrNull() ?: return raw
      if (lower.contains("pm") && h < 12) h += 12
      if (lower.contains("am") && h == 12) h = 0
      return String.format(Locale.US, "%02d:%02d", h.coerceIn(0, 23), m.coerceIn(0, 59))
    }

    val spacedNumbers = Regex("(\\d{1,2})\\s+(\\d{2})").find(lower)
    if (spacedNumbers != null) {
      var h = spacedNumbers.groupValues[1].toIntOrNull() ?: return raw
      val m = spacedNumbers.groupValues[2].toIntOrNull() ?: return raw
      if (lower.contains("pm") && h < 12) h += 12
      return String.format(Locale.US, "%02d:%02d", h.coerceIn(0, 23), m.coerceIn(0, 59))
    }

    val fourDigits = Regex("\\b(\\d{2})(\\d{2})\\b").find(lower)
    if (fourDigits != null) {
      val h = fourDigits.groupValues[1].toIntOrNull() ?: return raw
      val m = fourDigits.groupValues[2].toIntOrNull() ?: return raw
      if (h in 0..23 && m in 0..59) {
        return String.format(Locale.US, "%02d:%02d", h, m)
      }
    }
    return raw
  }

  private fun extractPositionSize(raw: String): String {
    val num = extractNumberString(raw) ?: return raw
    return if (raw.contains("lot", ignoreCase = true)) "$num lots" else num
  }

  private fun extractNumberString(raw: String): String? {
    val cleaned =
      raw
        .replace(",", "")
        .replace(Regex("\\b(rupees|rs|inr|points|pts|at)\\b", RegexOption.IGNORE_CASE), "")
        .replace(Regex("(\\d+)\\s+(\\d{3})(?!\\d)"), "$1$2")
        .trim()
    val digitMatch = Regex("-?\\d+(?:\\.\\d+)?").find(cleaned)
    if (digitMatch != null) return digitMatch.value
    return parseSpokenInteger(cleaned)?.toString()
  }

  private fun parseSpokenInteger(text: String): Long? {
    val ones =
      mapOf(
        "zero" to 0L,
        "one" to 1L,
        "two" to 2L,
        "three" to 3L,
        "four" to 4L,
        "five" to 5L,
        "six" to 6L,
        "seven" to 7L,
        "eight" to 8L,
        "nine" to 9L,
        "ten" to 10L,
        "eleven" to 11L,
        "twelve" to 12L,
        "thirteen" to 13L,
        "fourteen" to 14L,
        "fifteen" to 15L,
        "sixteen" to 16L,
        "seventeen" to 17L,
        "eighteen" to 18L,
        "nineteen" to 19L,
      )
    val tens =
      mapOf(
        "twenty" to 20L,
        "thirty" to 30L,
        "forty" to 40L,
        "fifty" to 50L,
        "sixty" to 60L,
        "seventy" to 70L,
        "eighty" to 80L,
        "ninety" to 90L,
      )

    val tokens =
      text.lowercase(Locale.ENGLISH).split(Regex("[\\s-]+")).filter { it.isNotBlank() && it != "and" }
    if (tokens.isEmpty()) return null
    var total = 0L
    var current = 0L
    var matchedAny = false

    for (token in tokens) {
      when {
        ones.containsKey(token) -> {
          current += ones.getValue(token)
          matchedAny = true
        }
        tens.containsKey(token) -> {
          current += tens.getValue(token)
          matchedAny = true
        }
        token == "hundred" -> {
          current = (if (current == 0L) 1L else current) * 100L
          matchedAny = true
        }
        token == "thousand" -> {
          total += (if (current == 0L) 1L else current) * 1000L
          current = 0L
          matchedAny = true
        }
      }
    }
    return if (matchedAny) total + current else null
  }
}

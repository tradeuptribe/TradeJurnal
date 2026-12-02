package com.example.data.sheets

import com.example.model.TradeEntry
import java.io.IOException
import java.net.URLEncoder
import java.util.concurrent.TimeUnit
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import org.json.JSONArray
import org.json.JSONObject

data class ResolvedSpreadsheet(
  val spreadsheetId: String,
  val title: String,
  val sheetTabTitle: String,
  val createdNew: Boolean = false,
)

class SheetApiException(val statusCode: Int, message: String) : IOException(message)

class GoogleSheetsClient {
  private val httpClient =
    OkHttpClient.Builder()
      .connectTimeout(20, TimeUnit.SECONDS)
      .readTimeout(25, TimeUnit.SECONDS)
      .writeTimeout(25, TimeUnit.SECONDS)
      .build()

  private val jsonMediaType = "application/json; charset=utf-8".toMediaType()

  suspend fun findOrCreateSpreadsheet(
    accessToken: String,
    spreadsheetName: String = TradeEntry.DEFAULT_SHEET_NAME,
    preferredSpreadsheetId: String? = null,
  ): ResolvedSpreadsheet =
    withContext(Dispatchers.IO) {
      // 1. Check saved / user-specified spreadsheet ID first
      if (!preferredSpreadsheetId.isNullOrBlank()) {
        val existing = fetchSpreadsheetMetadata(accessToken, preferredSpreadsheetId)
        if (existing != null) {
          ensureHeaderRow(accessToken, existing.spreadsheetId, existing.sheetTabTitle)
          return@withContext existing
        }
      }

      // 2. Search Google Drive for existing spreadsheet named Trade_Jurnal_TradeupTribe
      val foundId = searchDriveForSpreadsheet(accessToken, spreadsheetName)
      if (!foundId.isNullOrBlank()) {
        val existing = fetchSpreadsheetMetadata(accessToken, foundId)
        if (existing != null) {
          ensureHeaderRow(accessToken, existing.spreadsheetId, existing.sheetTabTitle)
          return@withContext existing
        }
      }

      // 3. Create new Google Sheet named Trade_Jurnal_TradeupTribe with formatted headers
      val created = createSpreadsheet(accessToken, spreadsheetName)
      ensureHeaderRow(accessToken, created.spreadsheetId, created.sheetTabTitle, forceWrite = true)
      created
    }

  suspend fun readAllTrades(
    accessToken: String,
    spreadsheetId: String,
    sheetTabTitle: String,
  ): List<TradeEntry> =
    withContext(Dispatchers.IO) {
      val range = encodeRange("'$sheetTabTitle'!A1:N")
      val url = "https://sheets.googleapis.com/v4/spreadsheets/$spreadsheetId/values/$range"
      val request =
        Request.Builder().url(url).header("Authorization", "Bearer $accessToken").get().build()

      val body = executeForJson(request)
      val values = body.optJSONArray("values") ?: return@withContext emptyList()
      if (values.length() == 0) {
        ensureHeaderRow(accessToken, spreadsheetId, sheetTabTitle, forceWrite = true)
        return@withContext emptyList()
      }

      // Row 0 is headers; if row 0 doesn't start with "Trade No", treat row 0 as data or check
      val firstRow = jsonArrayToStrings(values.optJSONArray(0))
      val hasHeader =
        firstRow.firstOrNull()?.equals("Trade No", ignoreCase = true) == true ||
          firstRow.getOrNull(3)?.equals("Instrument", ignoreCase = true) == true

      val startIdx = if (hasHeader) 1 else 0
      val trades = mutableListOf<TradeEntry>()
      for (i in startIdx until values.length()) {
        val rowArray = values.optJSONArray(i) ?: continue
        val cells = jsonArrayToStrings(rowArray)
        if (cells.all { it.isBlank() }) continue
        val sheetRowIndex = i + 1 // 1-based row index in Google Sheets
        trades.add(TradeEntry.fromSheetRow(sheetRowIndex, cells))
      }
      trades
    }

  suspend fun appendTrade(
    accessToken: String,
    spreadsheetId: String,
    sheetTabTitle: String,
    trade: TradeEntry,
  ): Int =
    withContext(Dispatchers.IO) {
      val range = encodeRange("'$sheetTabTitle'!A:N")
      val url =
        "https://sheets.googleapis.com/v4/spreadsheets/$spreadsheetId/values/$range:append" +
          "?valueInputOption=USER_ENTERED&insertDataOption=INSERT_ROWS"

      val payload =
        JSONObject().apply {
          put("majorDimension", "ROWS")
          put("values", JSONArray().apply { put(JSONArray(trade.toSheetRow())) })
        }

      val request =
        Request.Builder()
          .url(url)
          .header("Authorization", "Bearer $accessToken")
          .post(payload.toString().toRequestBody(jsonMediaType))
          .build()

      val responseJson = executeForJson(request)
      val updatedRange =
        responseJson.optJSONObject("updates")?.optString("updatedRange").orEmpty()
      extractStartRowFromRange(updatedRange) ?: 2
    }

  suspend fun updateTradeRow(
    accessToken: String,
    spreadsheetId: String,
    sheetTabTitle: String,
    sheetRowIndex: Int,
    trade: TradeEntry,
  ) =
    withContext(Dispatchers.IO) {
      val range = encodeRange("'$sheetTabTitle'!A$sheetRowIndex:N$sheetRowIndex")
      val url =
        "https://sheets.googleapis.com/v4/spreadsheets/$spreadsheetId/values/$range" +
          "?valueInputOption=USER_ENTERED"

      val payload =
        JSONObject().apply {
          put("majorDimension", "ROWS")
          put("values", JSONArray().apply { put(JSONArray(trade.toSheetRow())) })
        }

      val request =
        Request.Builder()
          .url(url)
          .header("Authorization", "Bearer $accessToken")
          .put(payload.toString().toRequestBody(jsonMediaType))
          .build()

      executeForJson(request)
      Unit
    }

  suspend fun fetchSignedInEmail(accessToken: String): String? =
    withContext(Dispatchers.IO) {
      try {
        val url = "https://www.googleapis.com/drive/v3/about?fields=user(emailAddress)"
        val request =
          Request.Builder().url(url).header("Authorization", "Bearer $accessToken").get().build()
        val json = executeForJson(request)
        json.optJSONObject("user")?.optString("emailAddress")?.takeIf { it.isNotBlank() }
      } catch (_: Exception) {
        null
      }
    }

  private fun searchDriveForSpreadsheet(accessToken: String, name: String): String? {
    val escapedName = name.replace("'", "\\'")
    val query =
      "name='$escapedName' and mimeType='application/vnd.google-apps.spreadsheet' and trashed=false"
    val encodedQ = URLEncoder.encode(query, "UTF-8")
    val url =
      "https://www.googleapis.com/drive/v3/files?q=$encodedQ&spaces=drive" +
        "&fields=files(id,name)&orderBy=modifiedTime%20desc&pageSize=5"

    val request =
      Request.Builder().url(url).header("Authorization", "Bearer $accessToken").get().build()

    val json = executeForJson(request)
    val files = json.optJSONArray("files") ?: return null
    if (files.length() == 0) return null
    return files.optJSONObject(0)?.optString("id")?.takeIf { it.isNotBlank() }
  }

  private fun fetchSpreadsheetMetadata(
    accessToken: String,
    spreadsheetId: String,
  ): ResolvedSpreadsheet? {
    val url =
      "https://sheets.googleapis.com/v4/spreadsheets/$spreadsheetId" +
        "?fields=spreadsheetId,properties.title,sheets.properties.title"
    val request =
      Request.Builder().url(url).header("Authorization", "Bearer $accessToken").get().build()
    return try {
      val json = executeForJson(request)
      val id = json.optString("spreadsheetId").ifBlank { spreadsheetId }
      val title =
        json.optJSONObject("properties")?.optString("title").orEmpty().ifBlank {
          TradeEntry.DEFAULT_SHEET_NAME
        }
      val sheets = json.optJSONArray("sheets")
      val firstTab =
        sheets
          ?.optJSONObject(0)
          ?.optJSONObject("properties")
          ?.optString("title")
          .orEmpty()
          .ifBlank { "Sheet1" }
      ResolvedSpreadsheet(spreadsheetId = id, title = title, sheetTabTitle = firstTab)
    } catch (e: SheetApiException) {
      if (e.statusCode == 404) null else throw e
    }
  }

  private fun createSpreadsheet(accessToken: String, title: String): ResolvedSpreadsheet {
    val url = "https://sheets.googleapis.com/v4/spreadsheets"
    val payload =
      JSONObject().apply {
        put("properties", JSONObject().apply { put("title", title) })
        put(
          "sheets",
          JSONArray().apply {
            put(
              JSONObject().apply {
                put(
                  "properties",
                  JSONObject().apply {
                    put("title", "Trades")
                    put(
                      "gridProperties",
                      JSONObject().apply { put("frozenRowCount", 1) },
                    )
                  },
                )
              }
            )
          },
        )
      }

    val request =
      Request.Builder()
        .url(url)
        .header("Authorization", "Bearer $accessToken")
        .post(payload.toString().toRequestBody(jsonMediaType))
        .build()

    val json = executeForJson(request)
    val spreadsheetId = json.getString("spreadsheetId")
    val sheetTabTitle =
      json
        .optJSONArray("sheets")
        ?.optJSONObject(0)
        ?.optJSONObject("properties")
        ?.optString("title")
        .orEmpty()
        .ifBlank { "Trades" }

    return ResolvedSpreadsheet(
      spreadsheetId = spreadsheetId,
      title = title,
      sheetTabTitle = sheetTabTitle,
      createdNew = true,
    )
  }

  private fun ensureHeaderRow(
    accessToken: String,
    spreadsheetId: String,
    sheetTabTitle: String,
    forceWrite: Boolean = false,
  ) {
    if (!forceWrite) {
      val checkRange = encodeRange("'$sheetTabTitle'!A1:N1")
      val checkUrl =
        "https://sheets.googleapis.com/v4/spreadsheets/$spreadsheetId/values/$checkRange"
      val checkReq =
        Request.Builder()
          .url(checkUrl)
          .header("Authorization", "Bearer $accessToken")
          .get()
          .build()
      val existing = executeForJson(checkReq)
      val row = existing.optJSONArray("values")?.optJSONArray(0)
      if (row != null && row.length() > 0 && row.optString(0).isNotBlank()) {
        return
      }
    }

    val writeRange = encodeRange("'$sheetTabTitle'!A1:N1")
    val writeUrl =
      "https://sheets.googleapis.com/v4/spreadsheets/$spreadsheetId/values/$writeRange" +
        "?valueInputOption=USER_ENTERED"
    val payload =
      JSONObject().apply {
        put("majorDimension", "ROWS")
        put("values", JSONArray().apply { put(JSONArray(TradeEntry.SHEET_HEADERS)) })
      }
    val writeReq =
      Request.Builder()
        .url(writeUrl)
        .header("Authorization", "Bearer $accessToken")
        .put(payload.toString().toRequestBody(jsonMediaType))
        .build()
    executeForJson(writeReq)
  }

  private fun executeForJson(request: Request): JSONObject {
    httpClient.newCall(request).execute().use { response ->
      val raw = response.body?.string().orEmpty()
      if (!response.isSuccessful) {
        val apiMessage =
          try {
            JSONObject(raw).optJSONObject("error")?.optString("message").orEmpty()
          } catch (_: Exception) {
            ""
          }
        val msg = apiMessage.ifBlank { "Google API error ${response.code}: ${response.message}" }
        throw SheetApiException(response.code, msg)
      }
      return if (raw.isBlank()) JSONObject() else JSONObject(raw)
    }
  }

  private fun jsonArrayToStrings(array: JSONArray?): List<String> {
    if (array == null) return emptyList()
    return List(array.length()) { idx -> array.optString(idx, "") }
  }

  private fun encodeRange(range: String): String =
    URLEncoder.encode(range, "UTF-8").replace("+", "%20")

  private fun extractStartRowFromRange(updatedRange: String): Int? {
    val match = Regex("![A-Z]+(\\d+)").find(updatedRange) ?: return null
    return match.groupValues.getOrNull(1)?.toIntOrNull()
  }

  companion object {
    fun extractSpreadsheetIdFromInput(input: String): String {
      val trimmed = input.trim()
      val match = Regex("/spreadsheets/d/([a-zA-Z0-9-_]+)").find(trimmed)
      return match?.groupValues?.getOrNull(1) ?: trimmed
    }
  }
}

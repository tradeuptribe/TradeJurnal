package com.example.data.local

import android.content.Context
import android.content.Intent
import android.net.Uri
import android.provider.OpenableColumns
import com.example.model.TradeEntry
import java.io.BufferedReader
import java.io.File
import java.io.InputStreamReader
import java.io.OutputStreamWriter
import java.nio.charset.StandardCharsets
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext

enum class StorageMode {
  GOOGLE_SHEETS,
  OFFLINE_CSV,
}

data class CsvFileHandle(
  val uriString: String,
  val displayName: String,
  val isAppPrivate: Boolean,
)

/**
 * Pure RFC 4180 CSV encoder/decoder for 14-column [TradeEntry] records.
 * Handles embedded commas, escaped quotes (""), multiline Context/Trade Review, and UTF-8 BOM.
 */
object CsvCodec {

  fun encode(trades: List<TradeEntry>): String {
    val sb = StringBuilder()
    appendCsvRow(sb, TradeEntry.SHEET_HEADERS)
    for (trade in trades) {
      appendCsvRow(sb, trade.toSheetRow())
    }
    return sb.toString()
  }

  fun decode(csvContent: String): List<TradeEntry> {
    val cleaned = csvContent.removePrefix("\uFEFF")
    if (cleaned.isBlank()) return emptyList()

    val rows = parseRawRows(cleaned)
    if (rows.isEmpty()) return emptyList()

    val firstRow = rows.first()
    val hasHeader =
      firstRow.firstOrNull()?.trim()?.equals("Trade No", ignoreCase = true) == true ||
        firstRow.getOrNull(3)?.trim()?.equals("Instrument", ignoreCase = true) == true

    val startIdx = if (hasHeader) 1 else 0
    val result = mutableListOf<TradeEntry>()
    for (i in startIdx until rows.size) {
      val cells = rows[i]
      if (cells.all { it.isBlank() }) continue
      val rowNumber = i + 1 // 1-based row number matching spreadsheet convention
      result.add(TradeEntry.fromSheetRow(rowNumber, cells))
    }
    return result
  }

  private fun appendCsvRow(sb: StringBuilder, cells: List<String>) {
    cells.forEachIndexed { index, raw ->
      if (index > 0) sb.append(',')
      sb.append(escapeCell(raw))
    }
    sb.append("\r\n")
  }

  internal fun escapeCell(value: String): String {
    val needsQuotes =
      value.contains(',') || value.contains('"') || value.contains('\n') || value.contains('\r')
    if (!needsQuotes) return value
    val escaped = value.replace("\"", "\"\"")
    return "\"$escaped\""
  }

  private fun parseRawRows(input: String): List<List<String>> {
    val rows = mutableListOf<List<String>>()
    var currentRow = mutableListOf<String>()
    val currentCell = StringBuilder()
    var inQuotes = false
    var i = 0
    val len = input.length

    while (i < len) {
      val c = input[i]
      if (inQuotes) {
        if (c == '"') {
          if (i + 1 < len && input[i + 1] == '"') {
            currentCell.append('"')
            i += 2
            continue
          } else {
            inQuotes = false
          }
        } else {
          currentCell.append(c)
        }
      } else {
        when (c) {
          '"' -> inQuotes = true
          ',' -> {
            currentRow.add(currentCell.toString())
            currentCell.setLength(0)
          }
          '\r' -> {
            if (i + 1 < len && input[i + 1] == '\n') i++
            currentRow.add(currentCell.toString())
            currentCell.setLength(0)
            rows.add(currentRow)
            currentRow = mutableListOf()
          }
          '\n' -> {
            currentRow.add(currentCell.toString())
            currentCell.setLength(0)
            rows.add(currentRow)
            currentRow = mutableListOf()
          }
          else -> currentCell.append(c)
        }
      }
      i++
    }

    if (currentCell.isNotEmpty() || currentRow.isNotEmpty()) {
      currentRow.add(currentCell.toString())
      rows.add(currentRow)
    }
    return rows
  }
}

class CsvTradeDatabase(private val context: Context) {

  private val fileMutex = Mutex()

  fun defaultAppCsvFile(): File = File(context.filesDir, DEFAULT_CSV_FILENAME)

  suspend fun createOrUseAppLocalCsv(initialTrades: List<TradeEntry>): Result<CsvFileHandle> =
    withContext(Dispatchers.IO) {
      fileMutex.withLock {
        try {
          val file = defaultAppCsvFile()
          if (!file.exists()) {
            file.parentFile?.mkdirs()
            val content = CsvCodec.encode(initialTrades)
            file.writeText(content, StandardCharsets.UTF_8)
          } else if (initialTrades.isNotEmpty()) {
            val existing = CsvCodec.decode(file.readText(StandardCharsets.UTF_8))
            if (existing.isEmpty()) {
              file.writeText(CsvCodec.encode(initialTrades), StandardCharsets.UTF_8)
            }
          }
          val uriString = Uri.fromFile(file).toString()
          Result.success(
            CsvFileHandle(
              uriString = uriString,
              displayName = DEFAULT_CSV_FILENAME,
              isAppPrivate = true,
            )
          )
        } catch (e: Exception) {
          Result.failure(e)
        }
      }
    }

  suspend fun writeTrades(uriString: String, trades: List<TradeEntry>): Result<Int> =
    withContext(Dispatchers.IO) {
      fileMutex.withLock {
        try {
          val csvText = CsvCodec.encode(trades)
          val resolvedUri =
            if (uriString.isBlank()) Uri.fromFile(defaultAppCsvFile())
            else Uri.parse(uriString)

          if (resolvedUri.scheme == "file" || uriString.isBlank()) {
            val targetFile =
              resolvedUri.path?.let { File(it) } ?: defaultAppCsvFile()
            targetFile.parentFile?.mkdirs()
            targetFile.writeText(csvText, StandardCharsets.UTF_8)
          } else {
            val out =
              context.contentResolver.openOutputStream(resolvedUri, "wt")
                ?: context.contentResolver.openOutputStream(resolvedUri, "w")
                ?: return@withLock Result.failure(
                  IllegalStateException("Unable to open CSV file for writing.")
                )
            out.use { stream ->
              OutputStreamWriter(stream, StandardCharsets.UTF_8).use { writer ->
                writer.write(csvText)
                writer.flush()
              }
            }
          }
          Result.success(trades.size)
        } catch (e: Exception) {
          Result.failure(e)
        }
      }
    }

  suspend fun readTrades(uriString: String): Result<List<TradeEntry>> =
    withContext(Dispatchers.IO) {
      fileMutex.withLock {
        try {
          val resolvedUri =
            if (uriString.isBlank()) Uri.fromFile(defaultAppCsvFile())
            else Uri.parse(uriString)

          val content =
            if (resolvedUri.scheme == "file" || uriString.isBlank()) {
              val targetFile =
                resolvedUri.path?.let { File(it) } ?: defaultAppCsvFile()
              if (!targetFile.exists()) return@withLock Result.success(emptyList())
              targetFile.readText(StandardCharsets.UTF_8)
            } else {
              val input =
                context.contentResolver.openInputStream(resolvedUri)
                  ?: return@withLock Result.failure(
                    IllegalStateException("Unable to open CSV file for reading.")
                  )
              input.use { stream ->
                BufferedReader(InputStreamReader(stream, StandardCharsets.UTF_8)).use { it.readText() }
              }
            }
          Result.success(CsvCodec.decode(content))
        } catch (e: Exception) {
          Result.failure(e)
        }
      }
    }

  fun takePersistablePermission(uri: Uri) {
    try {
      val flags = Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_GRANT_WRITE_URI_PERMISSION
      context.contentResolver.takePersistableUriPermission(uri, flags)
    } catch (_: Exception) {
      try {
        context.contentResolver.takePersistableUriPermission(
          uri,
          Intent.FLAG_GRANT_READ_URI_PERMISSION,
        )
      } catch (_: Exception) {}
    }
  }

  fun resolveDisplayName(uri: Uri): String {
    if (uri.scheme == "file") {
      return uri.lastPathSegment?.takeIf { it.isNotBlank() } ?: DEFAULT_CSV_FILENAME
    }
    try {
      context.contentResolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)?.use {
        cursor ->
        if (cursor.moveToFirst()) {
          val idx = cursor.getColumnIndex(OpenableColumns.DISPLAY_NAME)
          if (idx >= 0) {
            val name = cursor.getString(idx)
            if (!name.isNullOrBlank()) return name
          }
        }
      }
    } catch (_: Exception) {}
    return uri.lastPathSegment?.substringAfterLast('/')?.takeIf { it.isNotBlank() }
      ?: DEFAULT_CSV_FILENAME
  }

  companion object {
    const val DEFAULT_CSV_FILENAME = "${TradeEntry.DEFAULT_SHEET_NAME}.csv"
  }
}

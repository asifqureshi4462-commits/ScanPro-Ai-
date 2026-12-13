package com.example.ui.screens

import android.content.Context
import android.util.Xml
import android.widget.Toast
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.AutoAwesome
import androidx.compose.material.icons.filled.FormatBold
import androidx.compose.material.icons.filled.Functions
import androidx.compose.material.icons.filled.PictureAsPdf
import androidx.compose.material.icons.filled.Save
import androidx.compose.material.icons.filled.TableChart
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ScrollableTabRow
import androidx.compose.material3.Tab
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.data.local.ScannedDocument
import com.example.ui.ScanProViewModel
import com.example.util.PdfEngine
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject
import org.xmlpull.v1.XmlPullParser
import java.io.File
import java.io.FileInputStream
import java.io.StringReader
import java.util.Locale
import java.util.zip.ZipInputStream
import kotlin.math.max

data class SheetData(
    val sheetName: String,
    val rowCount: Int,
    val colCount: Int,
    val grid: Array<Array<String>>,
    val cellFills: Array<Array<Color>>,
    val cellBolds: Array<Array<Boolean>>
)

private fun spreadsheetFile(context: Context, docId: Long): File {
    val dir = File(context.filesDir, "spreadsheets")
    if (!dir.exists()) dir.mkdirs()
    return File(dir, "sheet_$docId.json")
}

private fun sheetsToJson(sheets: List<SheetData>): String {
    val arr = JSONArray()
    sheets.forEach { sheet ->
        val sheetObj = JSONObject()
        sheetObj.put("name", sheet.sheetName)
        sheetObj.put("rows", sheet.rowCount)
        sheetObj.put("cols", sheet.colCount)
        val gridArr = JSONArray()
        val boldArr = JSONArray()
        for (r in 0 until sheet.rowCount) {
            val rowArr = JSONArray()
            val bRowArr = JSONArray()
            for (c in 0 until sheet.colCount) {
                rowArr.put(sheet.grid[r][c])
                bRowArr.put(sheet.cellBolds[r][c])
            }
            gridArr.put(rowArr)
            boldArr.put(bRowArr)
        }
        sheetObj.put("grid", gridArr)
        sheetObj.put("bolds", boldArr)
        arr.put(sheetObj)
    }
    return arr.toString()
}

private fun jsonToSheets(json: String): List<SheetData> {
    val arr = JSONArray(json)
    val result = mutableListOf<SheetData>()
    for (i in 0 until arr.length()) {
        val sheetObj = arr.getJSONObject(i)
        val name = sheetObj.getString("name")
        val rows = sheetObj.getInt("rows").coerceAtLeast(25)
        val cols = sheetObj.getInt("cols").coerceIn(8, 26)
        val gridArr = sheetObj.getJSONArray("grid")
        val boldArr = sheetObj.optJSONArray("bolds")
        val grid = Array(rows) { r ->
            val rowArr = if (r < gridArr.length()) gridArr.getJSONArray(r) else null
            Array(cols) { c -> rowArr?.optString(c, "") ?: "" }
        }
        val bolds = Array(rows) { r ->
            val bRow = if (boldArr != null && r < boldArr.length()) boldArr.optJSONArray(r) else null
            Array(cols) { c -> bRow?.optBoolean(c, r == 0) ?: (r == 0) }
        }
        val fills = Array(rows) { r ->
            Array(cols) { c -> if (r == 0 && grid[0][c].isNotBlank()) Color(0xFFDCFCE7) else Color.White }
        }
        result.add(SheetData(name, rows, cols, grid, fills, bolds))
    }
    return result
}

private fun parseCsvLine(line: String): List<String> {
    val out = mutableListOf<String>()
    val sb = StringBuilder()
    var inQuotes = false
    var i = 0
    while (i < line.length) {
        val ch = line[i]
        when {
            ch == '"' -> {
                if (inQuotes && i + 1 < line.length && line[i + 1] == '"') {
                    sb.append('"')
                    i++
                } else {
                    inQuotes = !inQuotes
                }
            }
            ch == ',' && !inQuotes -> {
                out.add(sb.toString().trim())
                sb.clear()
            }
            else -> sb.append(ch)
        }
        i++
    }
    out.add(sb.toString().trim())
    return out
}

private fun parseCsvToSheet(name: String, csvText: String): SheetData {
    val rawLines = csvText.replace("\r\n", "\n").split("\n").filter { it.isNotBlank() }
    val parsedRows = rawLines.map { parseCsvLine(it) }
    val maxCols = (parsedRows.maxOfOrNull { it.size } ?: 8).coerceIn(8, 26)
    val totalRows = max(25, parsedRows.size + 5)

    val grid = Array(totalRows) { r ->
        val src = parsedRows.getOrNull(r)
        Array(maxCols) { c -> src?.getOrNull(c) ?: "" }
    }
    val fills = Array(totalRows) { r ->
        Array(maxCols) { c -> if (r == 0 && grid[0][c].isNotBlank()) Color(0xFFDCFCE7) else Color.White }
    }
    val bolds = Array(totalRows) { r ->
        Array(maxCols) { c -> r == 0 && grid[0][c].isNotBlank() }
    }
    return SheetData(name, totalRows, maxCols, grid, fills, bolds)
}

private fun colRefToIndex(ref: String): Int {
    var col = 0
    for (ch in ref.uppercase(Locale.US)) {
        if (ch in 'A'..'Z') {
            col = col * 26 + (ch - 'A' + 1)
        }
    }
    return (col - 1).coerceAtLeast(0)
}

private fun parseCellRef(token: String): Pair<Int, Int>? {
    val clean = token.trim().uppercase(Locale.US)
    val match = Regex("^([A-Z]{1,2})(\\d{1,4})$").find(clean) ?: return null
    val colStr = match.groupValues[1]
    val rowNum = match.groupValues[2].toIntOrNull() ?: return null
    val colIdx = colRefToIndex(colStr)
    val rowIdx = rowNum - 1
    if (colIdx < 0 || rowIdx < 0) return null
    return rowIdx to colIdx
}

private fun parseSharedStringsXml(xml: String): List<String> {
    val list = mutableListOf<String>()
    try {
        val parser = Xml.newPullParser()
        parser.setInput(StringReader(xml))
        var event = parser.eventType
        var inSi = false
        var inT = false
        val current = StringBuilder()
        while (event != XmlPullParser.END_DOCUMENT) {
            when (event) {
                XmlPullParser.START_TAG -> {
                    when (parser.name) {
                        "si" -> { inSi = true; current.clear() }
                        "t" -> if (inSi) inT = true
                    }
                }
                XmlPullParser.TEXT -> if (inSi && inT) current.append(parser.text)
                XmlPullParser.END_TAG -> {
                    when (parser.name) {
                        "t" -> inT = false
                        "si" -> { inSi = false; list.add(current.toString()) }
                    }
                }
            }
            event = parser.next()
        }
    } catch (_: Exception) {
    }
    return list
}

private fun parseWorksheetXml(xml: String, sharedStrings: List<String>, sheetName: String): SheetData {
    val cells = mutableMapOf<Pair<Int, Int>, String>()
    var maxRow = 0
    var maxCol = 0
    try {
        val parser = Xml.newPullParser()
        parser.setInput(StringReader(xml))
        var event = parser.eventType
        var currentRef: Pair<Int, Int>? = null
        var currentType = ""
        var inVal = false
        var inInlineT = false
        val textBuf = StringBuilder()

        while (event != XmlPullParser.END_DOCUMENT) {
            when (event) {
                XmlPullParser.START_TAG -> {
                    when (parser.name) {
                        "c" -> {
                            val rAttr = parser.getAttributeValue(null, "r").orEmpty()
                            currentRef = parseCellRef(rAttr)
                            currentType = parser.getAttributeValue(null, "t").orEmpty()
                            textBuf.clear()
                        }
                        "v" -> if (currentRef != null) { inVal = true; textBuf.clear() }
                        "t" -> if (currentRef != null && currentType == "inlineStr") { inInlineT = true; textBuf.clear() }
                    }
                }
                XmlPullParser.TEXT -> if (inVal || inInlineT) textBuf.append(parser.text)
                XmlPullParser.END_TAG -> {
                    when (parser.name) {
                        "v", "t" -> { inVal = false; inInlineT = false }
                        "c" -> {
                            val ref = currentRef
                            if (ref != null) {
                                val raw = textBuf.toString()
                                val value = if (currentType == "s") {
                                    val idx = raw.toIntOrNull()
                                    if (idx != null && idx in sharedStrings.indices) sharedStrings[idx] else raw
                                } else {
                                    raw
                                }
                                if (value.isNotEmpty() && ref.second < 26) {
                                    cells[ref] = value
                                    if (ref.first > maxRow) maxRow = ref.first
                                    if (ref.second > maxCol) maxCol = ref.second
                                }
                            }
                            currentRef = null
                        }
                    }
                }
            }
            event = parser.next()
        }
    } catch (_: Exception) {
    }

    val rows = max(25, maxRow + 6)
    val cols = (maxCol + 1).coerceIn(8, 26)
    val grid = Array(rows) { r ->
        Array(cols) { c -> cells[r to c] ?: "" }
    }
    val fills = Array(rows) { r ->
        Array(cols) { c -> if (r == 0 && grid[0][c].isNotBlank()) Color(0xFFDCFCE7) else Color.White }
    }
    val bolds = Array(rows) { r ->
        Array(cols) { c -> r == 0 && grid[0][c].isNotBlank() }
    }
    return SheetData(sheetName, rows, cols, grid, fills, bolds)
}

private fun loadXlsxSheets(file: File): List<SheetData> {
    var sharedStrings = emptyList<String>()
    val worksheetXmls = mutableListOf<Pair<String, String>>()
    try {
        ZipInputStream(FileInputStream(file)).use { zipIn ->
            var entry = zipIn.nextEntry
            while (entry != null) {
                val name = entry.name
                if (name == "xl/sharedStrings.xml") {
                    sharedStrings = parseSharedStringsXml(zipIn.bufferedReader().readText())
                } else if (name.startsWith("xl/worksheets/sheet") && name.endsWith(".xml")) {
                    val sheetNum = name.substringAfter("sheet").substringBefore(".xml")
                    worksheetXmls.add("Sheet $sheetNum" to zipIn.bufferedReader().readText())
                }
                zipIn.closeEntry()
                entry = zipIn.nextEntry
            }
        }
    } catch (_: Exception) {
    }
    if (worksheetXmls.isEmpty()) return emptyList()
    return worksheetXmls.sortedBy { it.first }.map { (sName, xml) ->
        parseWorksheetXml(xml, sharedStrings, sName)
    }
}

private fun loadSheetsForDocument(context: Context, doc: ScannedDocument): List<SheetData> {
    if (doc.id > 0L) {
        val savedJson = spreadsheetFile(context, doc.id)
        if (savedJson.exists()) {
            runCatching { return jsonToSheets(savedJson.readText()) }
        }
    }
    val diskFile = File(doc.filePath)
    val ext = diskFile.extension.lowercase(Locale.US).ifBlank { doc.fileType.lowercase(Locale.US) }
    if (diskFile.exists() && diskFile.length() > 0L) {
        if (ext == "xlsx") {
            val xlsxSheets = loadXlsxSheets(diskFile)
            if (xlsxSheets.isNotEmpty()) return xlsxSheets
        } else if (ext == "csv" || ext == "txt") {
            val csvText = runCatching { diskFile.readText() }.getOrNull()
            if (!csvText.isNullOrBlank()) {
                return listOf(parseCsvToSheet(doc.title.substringBeforeLast("."), csvText))
            }
        }
    }
    if (!doc.extractedText.isNullOrBlank()) {
        return listOf(parseCsvToSheet(doc.title.substringBeforeLast("."), doc.extractedText))
    }
    return listOf(createEmptySheet("Sheet 1"))
}

private fun createEmptySheet(title: String, rows: Int = 25, cols: Int = 8): SheetData {
    val grid = Array(rows) { Array(cols) { "" } }
    val fills = Array(rows) { Array(cols) { Color.White } }
    val bolds = Array(rows) { Array(cols) { false } }
    return SheetData(sheetName = title, rowCount = rows, colCount = cols, grid = grid, cellFills = fills, cellBolds = bolds)
}

private fun sheetToCsv(sheet: SheetData): String {
    var lastNonEmptyRow = 0
    var lastNonEmptyCol = 0
    for (r in 0 until sheet.rowCount) {
        for (c in 0 until sheet.colCount) {
            if (sheet.grid[r][c].isNotBlank()) {
                if (r > lastNonEmptyRow) lastNonEmptyRow = r
                if (c > lastNonEmptyCol) lastNonEmptyCol = c
            }
        }
    }
    val sb = StringBuilder()
    for (r in 0..lastNonEmptyRow) {
        val rowVals = (0..lastNonEmptyCol).map { c ->
            val raw = sheet.grid[r][c]
            if (raw.contains(",") || raw.contains("\"")) {
                "\"${raw.replace("\"", "\"\"")}\""
            } else {
                raw
            }
        }
        sb.append(rowVals.joinToString(",")).append("\n")
    }
    return sb.toString().trimEnd()
}

private fun formatCalcNumber(value: Double): String {
    if (value.isNaN() || value.isInfinite()) return "#ERR"
    return if (value % 1.0 == 0.0) {
        value.toLong().toString()
    } else {
        String.format(Locale.US, "%.2f", value)
    }
}

private fun resolveNumericValues(
    argsSpec: String,
    sheet: SheetData,
    visited: Set<Pair<Int, Int>>
): List<Double> {
    val nums = mutableListOf<Double>()
    argsSpec.split(",", ";").forEach { rawPart ->
        val part = rawPart.trim()
        if (part.isEmpty()) return@forEach
        if (part.contains(":")) {
            val bounds = part.split(":")
            if (bounds.size == 2) {
                val p1 = parseCellRef(bounds[0])
                val p2 = parseCellRef(bounds[1])
                if (p1 != null && p2 != null) {
                    val rMin = minOf(p1.first, p2.first).coerceAtLeast(0)
                    val rMax = maxOf(p1.first, p2.first).coerceAtMost(sheet.rowCount - 1)
                    val cMin = minOf(p1.second, p2.second).coerceAtLeast(0)
                    val cMax = maxOf(p1.second, p2.second).coerceAtMost(sheet.colCount - 1)
                    for (r in rMin..rMax) {
                        for (c in cMin..cMax) {
                            if ((r to c) !in visited) {
                                val evaluated = evaluateSheetFormula(
                                    sheet.grid[r][c],
                                    sheet,
                                    visited + (r to c)
                                )
                                evaluated.replace(",", "").toDoubleOrNull()?.let { nums.add(it) }
                            }
                        }
                    }
                }
            }
        } else {
            val ref = parseCellRef(part)
            if (ref != null && ref.first in 0 until sheet.rowCount && ref.second in 0 until sheet.colCount) {
                if (ref !in visited) {
                    val evaluated = evaluateSheetFormula(
                        sheet.grid[ref.first][ref.second],
                        sheet,
                        visited + ref
                    )
                    evaluated.replace(",", "").toDoubleOrNull()?.let { nums.add(it) }
                }
            } else {
                part.toDoubleOrNull()?.let { nums.add(it) }
            }
        }
    }
    return nums
}

private fun evaluateSimpleArithmetic(
    expr: String,
    sheet: SheetData,
    visited: Set<Pair<Int, Int>>
): String? {
    val clean = expr.replace(" ", "")
    val match = Regex("^([A-Z]{1,2}\\d{1,4}|-?\\d+(?:\\.\\d+)?)([+\\-*/])([A-Z]{1,2}\\d{1,4}|-?\\d+(?:\\.\\d+)?)$", RegexOption.IGNORE_CASE)
        .find(clean) ?: return null

    fun resolveOperand(op: String): Double? {
        val ref = parseCellRef(op)
        return if (ref != null && ref.first in 0 until sheet.rowCount && ref.second in 0 until sheet.colCount) {
            if (ref in visited) return null
            evaluateSheetFormula(sheet.grid[ref.first][ref.second], sheet, visited + ref)
                .replace(",", "")
                .toDoubleOrNull()
        } else {
            op.toDoubleOrNull()
        }
    }

    val a = resolveOperand(match.groupValues[1]) ?: return "#ERR"
    val op = match.groupValues[2]
    val b = resolveOperand(match.groupValues[3]) ?: return "#ERR"
    val res = when (op) {
        "+" -> a + b
        "-" -> a - b
        "*" -> a * b
        "/" -> if (b == 0.0) return "#DIV/0!" else a / b
        else -> return null
    }
    return formatCalcNumber(res)
}

fun evaluateSheetFormula(
    input: String,
    sheet: SheetData,
    visited: Set<Pair<Int, Int>> = emptySet()
): String {
    val trimmed = input.trim()
    if (!trimmed.startsWith("=")) return input
    val body = trimmed.substring(1).trim()
    if (body.isEmpty()) return "="

    val fnMatch = Regex("^([A-Z]+)\\((.*)\\)$", RegexOption.IGNORE_CASE).find(body)
    if (fnMatch != null) {
        val fnName = fnMatch.groupValues[1].uppercase(Locale.US)
        val args = fnMatch.groupValues[2]
        val vals = resolveNumericValues(args, sheet, visited)
        return when (fnName) {
            "SUM" -> formatCalcNumber(vals.sum())
            "AVG", "AVERAGE" -> if (vals.isEmpty()) "0" else formatCalcNumber(vals.average())
            "MIN" -> if (vals.isEmpty()) "0" else formatCalcNumber(vals.min())
            "MAX" -> if (vals.isEmpty()) "0" else formatCalcNumber(vals.max())
            "COUNT" -> vals.size.toString()
            else -> body
        }
    }

    evaluateSimpleArithmetic(body, sheet, visited)?.let { return it }
    val singleRef = parseCellRef(body)
    if (singleRef != null && singleRef.first in 0 until sheet.rowCount && singleRef.second in 0 until sheet.colCount) {
        if (singleRef in visited) return "#REF!"
        return evaluateSheetFormula(sheet.grid[singleRef.first][singleRef.second], sheet, visited + singleRef)
    }
    return body
}

@Composable
fun ExcelEditorScreen(
    viewModel: ScanProViewModel,
    onBackClicked: () -> Unit
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val activeDocument by viewModel.activeDocument.collectAsState()
    val doc = activeDocument ?: return

    var activeSheetIndex by remember { mutableIntStateOf(0) }
    val sheets = remember { mutableStateListOf<SheetData>() }
    var isLoadingSheets by remember { mutableStateOf(true) }
    var isSaving by remember { mutableStateOf(false) }
    var gridVersion by remember { mutableIntStateOf(0) }

    var selectedRow by remember { mutableIntStateOf(0) }
    var selectedCol by remember { mutableIntStateOf(0) }
    var formulaBarText by remember { mutableStateOf("") }

    var showAiModal by remember { mutableStateOf(false) }
    var aiAnalysisResult by remember { mutableStateOf("") }
    var isAiLoading by remember { mutableStateOf(false) }

    LaunchedEffect(doc.id, doc.filePath) {
        isLoadingSheets = true
        val loaded = withContext(Dispatchers.IO) {
            loadSheetsForDocument(context, doc)
        }
        sheets.clear()
        sheets.addAll(loaded)
        activeSheetIndex = 0
        selectedRow = 0
        selectedCol = 0
        formulaBarText = loaded.firstOrNull()?.grid?.getOrNull(0)?.getOrNull(0).orEmpty()
        isLoadingSheets = false
    }

    if (isLoadingSheets || sheets.isEmpty()) {
        Box(
            modifier = Modifier
                .fillMaxSize()
                .background(MaterialTheme.colorScheme.background)
                .statusBarsPadding()
                .navigationBarsPadding(),
            contentAlignment = Alignment.Center
        ) {
            CircularProgressIndicator(color = Color(0xFF16A34A))
        }
        return
    }

    val safeSheetIndex = activeSheetIndex.coerceIn(0, sheets.lastIndex)
    val currentSheet = sheets[safeSheetIndex]

    fun selectCell(r: Int, c: Int) {
        selectedRow = r.coerceIn(0, currentSheet.rowCount - 1)
        selectedCol = c.coerceIn(0, currentSheet.colCount - 1)
        formulaBarText = currentSheet.grid[selectedRow][selectedCol]
    }

    if (showAiModal) {
        AlertDialog(
            onDismissRequest = { showAiModal = false },
            containerColor = MaterialTheme.colorScheme.surface,
            title = {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Icon(Icons.Default.AutoAwesome, contentDescription = null, tint = Color(0xFF16A34A))
                    Spacer(modifier = Modifier.width(8.dp))
                    Text("AI Spreadsheet Insights", fontWeight = FontWeight.Bold)
                }
            },
            text = {
                if (isAiLoading) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        CircularProgressIndicator(modifier = Modifier.size(24.dp))
                        Spacer(modifier = Modifier.width(12.dp))
                        Text("Analyzing spreadsheet data...")
                    }
                } else {
                    Column(modifier = Modifier.verticalScroll(rememberScrollState())) {
                        Text(aiAnalysisResult, fontSize = 13.sp, color = MaterialTheme.colorScheme.onSurface)
                    }
                }
            },
            confirmButton = {
                TextButton(onClick = { showAiModal = false }) { Text("Close") }
            }
        )
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.background)
            .statusBarsPadding()
            .navigationBarsPadding()
            .imePadding()
    ) {
        // Top Toolbar
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .background(MaterialTheme.colorScheme.surface)
                .padding(horizontal = 4.dp, vertical = 6.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier.weight(1f)
            ) {
                IconButton(onClick = onBackClicked) {
                    Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Back")
                }
                Box(
                    modifier = Modifier
                        .size(32.dp)
                        .clip(RoundedCornerShape(6.dp))
                        .background(Color(0xFF16A34A).copy(alpha = 0.15f)),
                    contentAlignment = Alignment.Center
                ) {
                    Icon(Icons.Default.TableChart, contentDescription = null, tint = Color(0xFF16A34A), modifier = Modifier.size(18.dp))
                }
                Spacer(modifier = Modifier.width(8.dp))
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = doc.title,
                        fontWeight = FontWeight.Bold,
                        fontSize = 15.sp,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                    Text(
                        text = "Spreadsheet Editor (${doc.fileType})",
                        fontSize = 11.sp,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
            }

            Row(verticalAlignment = Alignment.CenterVertically) {
                IconButton(
                    onClick = {
                        isAiLoading = true
                        showAiModal = true
                        val csvPreview = sheetToCsv(currentSheet).take(3000)
                        viewModel.askAiQuestion("Analyze this spreadsheet data and provide key insights:\n\n$csvPreview") { result ->
                            aiAnalysisResult = result
                            isAiLoading = false
                        }
                    }
                ) {
                    Icon(Icons.Default.AutoAwesome, contentDescription = "AI Analysis", tint = Color(0xFFA855F7))
                }

                IconButton(
                    onClick = {
                        scope.launch(Dispatchers.IO) {
                            val sb = StringBuilder()
                            for (r in 0 until currentSheet.rowCount) {
                                val rowCells = (0 until currentSheet.colCount).map { c ->
                                    evaluateSheetFormula(currentSheet.grid[r][c], currentSheet)
                                }
                                if (rowCells.any { it.isNotBlank() }) {
                                    sb.append(rowCells.joinToString(" | ")).append("\n")
                                }
                            }
                            val pdfFile = PdfEngine.createPdfFromText(
                                context,
                                doc.title.substringBeforeLast("."),
                                sb.toString().ifBlank { "Empty Spreadsheet" }
                            )
                            val newDoc = ScannedDocument(
                                title = pdfFile.name,
                                filePath = pdfFile.absolutePath,
                                fileType = "PDF",
                                fileSizeBytes = pdfFile.length(),
                                createdAt = System.currentTimeMillis()
                            )
                            viewModel.addNewDocument(newDoc)
                            withContext(Dispatchers.Main) {
                                Toast.makeText(context, "Exported PDF: ${pdfFile.name}", Toast.LENGTH_SHORT).show()
                            }
                        }
                    }
                ) {
                    Icon(Icons.Default.PictureAsPdf, contentDescription = "Export PDF", tint = Color(0xFFEF4444))
                }

                IconButton(
                    enabled = !isSaving,
                    onClick = {
                        isSaving = true
                        scope.launch(Dispatchers.IO) {
                            val result = runCatching {
                                val csvText = sheetToCsv(currentSheet)
                                val diskFile = File(doc.filePath)
                                val ext = diskFile.extension.lowercase(Locale.US)
                                val savedFile = if (ext == "csv" && (doc.id > 0L || diskFile.canWrite())) {
                                    diskFile.also { it.parentFile?.mkdirs() }.apply { writeText(csvText) }
                                } else {
                                    val dir = File(context.filesDir, "spreadsheets").apply { if (!exists()) mkdirs() }
                                    val csvTarget = File(dir, "${doc.title.substringBeforeLast(".")}.csv")
                                    csvTarget.writeText(csvText)
                                    csvTarget
                                }
                                if (doc.id > 0L) {
                                    spreadsheetFile(context, doc.id).writeText(sheetsToJson(sheets))
                                }
                                Pair(savedFile, csvText)
                            }
                            withContext(Dispatchers.Main) {
                                isSaving = false
                                result.onSuccess { (savedFile, csvText) ->
                                    if (doc.id > 0L) {
                                        viewModel.saveDocumentChanges(
                                            doc.copy(
                                                fileSizeBytes = savedFile.length(),
                                                extractedText = csvText,
                                                updatedAt = System.currentTimeMillis()
                                            )
                                        )
                                    } else {
                                        viewModel.addNewDocument(
                                            doc.copy(
                                                id = 0L,
                                                title = savedFile.name,
                                                filePath = savedFile.absolutePath,
                                                fileType = "CSV",
                                                fileSizeBytes = savedFile.length(),
                                                extractedText = csvText,
                                                updatedAt = System.currentTimeMillis()
                                            )
                                        )
                                    }
                                    Toast.makeText(context, "Spreadsheet saved!", Toast.LENGTH_SHORT).show()
                                }.onFailure { err ->
                                    Toast.makeText(context, "Save failed: ${err.message}", Toast.LENGTH_LONG).show()
                                }
                            }
                        }
                    }
                ) {
                    if (isSaving) {
                        CircularProgressIndicator(modifier = Modifier.size(18.dp), strokeWidth = 2.dp)
                    } else {
                        Icon(Icons.Default.Save, contentDescription = "Save", tint = MaterialTheme.colorScheme.primary)
                    }
                }
            }
        }

        // Formula & Quick Format Bar
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .background(MaterialTheme.colorScheme.surfaceVariant)
                .padding(horizontal = 10.dp, vertical = 6.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            val colLetter = (('A'.code + selectedCol).toChar()).toString()
            Text(
                text = "$colLetter${selectedRow + 1}",
                fontWeight = FontWeight.Bold,
                fontSize = 13.sp,
                color = MaterialTheme.colorScheme.primary,
                modifier = Modifier.width(34.dp)
            )
            Icon(Icons.Default.Functions, contentDescription = "Formula", tint = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.size(18.dp))
            Spacer(modifier = Modifier.width(6.dp))

            BasicTextField(
                value = formulaBarText,
                onValueChange = { newText ->
                    formulaBarText = newText
                    currentSheet.grid[selectedRow][selectedCol] = newText
                    gridVersion++
                },
                singleLine = true,
                textStyle = TextStyle(fontSize = 13.sp, color = MaterialTheme.colorScheme.onSurface),
                cursorBrush = SolidColor(MaterialTheme.colorScheme.primary),
                modifier = Modifier
                    .weight(1f)
                    .background(MaterialTheme.colorScheme.surface, RoundedCornerShape(6.dp))
                    .padding(horizontal = 8.dp, vertical = 6.dp)
            )

            Spacer(modifier = Modifier.width(4.dp))

            IconButton(
                onClick = {
                    val cur = currentSheet.cellBolds[selectedRow][selectedCol]
                    currentSheet.cellBolds[selectedRow][selectedCol] = !cur
                    gridVersion++
                },
                modifier = Modifier.size(32.dp)
            ) {
                Icon(
                    Icons.Default.FormatBold,
                    contentDescription = "Bold Cell",
                    tint = if (currentSheet.cellBolds[selectedRow][selectedCol]) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.size(18.dp)
                )
            }

            IconButton(
                onClick = {
                    val oldRows = currentSheet.rowCount
                    val cols = currentSheet.colCount
                    val newGrid = Array(oldRows + 5) { r ->
                        if (r < oldRows) currentSheet.grid[r] else Array(cols) { "" }
                    }
                    val newFills = Array(oldRows + 5) { r ->
                        if (r < oldRows) currentSheet.cellFills[r] else Array(cols) { Color.White }
                    }
                    val newBolds = Array(oldRows + 5) { r ->
                        if (r < oldRows) currentSheet.cellBolds[r] else Array(cols) { false }
                    }
                    sheets[safeSheetIndex] = currentSheet.copy(
                        rowCount = oldRows + 5,
                        grid = newGrid,
                        cellFills = newFills,
                        cellBolds = newBolds
                    )
                    gridVersion++
                    Toast.makeText(context, "Added 5 rows", Toast.LENGTH_SHORT).show()
                },
                modifier = Modifier.size(32.dp)
            ) {
                Icon(Icons.Default.Add, contentDescription = "Add Rows", tint = Color(0xFF16A34A), modifier = Modifier.size(18.dp))
            }
        }

        // Sheet Tabs Bar
        ScrollableTabRow(
            selectedTabIndex = safeSheetIndex,
            containerColor = MaterialTheme.colorScheme.surface,
            contentColor = Color(0xFF16A34A),
            edgePadding = 8.dp
        ) {
            sheets.forEachIndexed { index, sheet ->
                Tab(
                    selected = safeSheetIndex == index,
                    onClick = {
                        activeSheetIndex = index
                        selectedRow = 0
                        selectedCol = 0
                        formulaBarText = sheets[index].grid[0][0]
                    },
                    text = {
                        Text(
                            sheet.sheetName,
                            fontSize = 12.sp,
                            fontWeight = if (safeSheetIndex == index) FontWeight.Bold else FontWeight.Normal
                        )
                    }
                )
            }
        }

        // Cell Grid Container (gridVersion ensures instant UI refresh on cell edits/formulas)
        val horizontalScrollState = rememberScrollState()
        val versionSnapshot = gridVersion

        Box(
            modifier = Modifier
                .weight(1f)
                .fillMaxWidth()
                .horizontalScroll(horizontalScrollState)
        ) {
            LazyColumn(modifier = Modifier.fillMaxSize()) {
                item {
                    Row(
                        modifier = Modifier
                            .background(MaterialTheme.colorScheme.surfaceVariant)
                            .border(0.5.dp, Color.Gray)
                    ) {
                        Box(
                            modifier = Modifier
                                .size(width = 40.dp, height = 30.dp)
                                .border(0.5.dp, Color.Gray),
                            contentAlignment = Alignment.Center
                        ) {
                            Text("#", fontSize = 11.sp, fontWeight = FontWeight.Bold)
                        }

                        for (c in 0 until currentSheet.colCount) {
                            val colLetter = (('A'.code + c).toChar()).toString()
                            Box(
                                modifier = Modifier
                                    .size(width = 110.dp, height = 30.dp)
                                    .border(0.5.dp, Color.Gray),
                                contentAlignment = Alignment.Center
                            ) {
                                Text(colLetter, fontSize = 11.sp, fontWeight = FontWeight.Bold)
                            }
                        }
                    }
                }

                items(currentSheet.rowCount) { r ->
                    Row {
                        Box(
                            modifier = Modifier
                                .size(width = 40.dp, height = 36.dp)
                                .background(MaterialTheme.colorScheme.surfaceVariant)
                                .border(0.5.dp, Color.Gray),
                            contentAlignment = Alignment.Center
                        ) {
                            Text("${r + 1}", fontSize = 11.sp, fontWeight = FontWeight.Bold)
                        }

                        for (c in 0 until currentSheet.colCount) {
                            val isSelected = (r == selectedRow && c == selectedCol)
                            val rawVal = remember(versionSnapshot, safeSheetIndex, r, c) { currentSheet.grid[r][c] }
                            val displayVal = remember(versionSnapshot, safeSheetIndex, r, c, rawVal) {
                                evaluateSheetFormula(rawVal, currentSheet)
                            }
                            val cellFill = currentSheet.cellFills[r][c]
                            val isBold = remember(versionSnapshot, safeSheetIndex, r, c) { currentSheet.cellBolds[r][c] }

                            Box(
                                modifier = Modifier
                                    .size(width = 110.dp, height = 36.dp)
                                    .background(
                                        if (isSelected) MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.55f)
                                        else cellFill
                                    )
                                    .border(
                                        width = if (isSelected) 2.dp else 0.5.dp,
                                        color = if (isSelected) MaterialTheme.colorScheme.primary else Color.LightGray
                                    )
                                    .clickable { selectCell(r, c) }
                                    .padding(horizontal = 6.dp, vertical = 4.dp),
                                contentAlignment = Alignment.CenterStart
                            ) {
                                Text(
                                    text = displayVal,
                                    fontSize = 12.sp,
                                    fontWeight = if (isBold) FontWeight.Bold else FontWeight.Normal,
                                    color = if (cellFill == Color.White) Color(0xFF0F172A) else Color(0xFF0F172A),
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}

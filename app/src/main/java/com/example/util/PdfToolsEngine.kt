package com.example.util

import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.Rect
import android.graphics.RectF
import android.graphics.pdf.PdfDocument
import android.graphics.pdf.PdfRenderer
import android.net.Uri
import android.os.ParcelFileDescriptor
import androidx.core.content.FileProvider
import com.tom_roush.pdfbox.android.PDFBoxResourceLoader
import com.tom_roush.pdfbox.pdmodel.PDDocument
import com.tom_roush.pdfbox.pdmodel.PDPage
import com.tom_roush.pdfbox.pdmodel.PDPageContentStream
import com.tom_roush.pdfbox.pdmodel.common.PDRectangle
import com.tom_roush.pdfbox.pdmodel.font.PDType1Font
import com.tom_roush.pdfbox.pdmodel.graphics.image.JPEGFactory
import com.tom_roush.pdfbox.pdmodel.graphics.state.RenderingMode
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.io.File
import java.io.FileOutputStream
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream

data class ScannedPageData(
    val bitmap: Bitmap,
    val ocrText: String? = null,
    val pageIndex: Int = 0,
    val filterMode: DocumentFilterMode = DocumentFilterMode.ORIGINAL
) {
    fun getProcessedBitmap(): Bitmap {
        return if (filterMode != DocumentFilterMode.ORIGINAL) {
            OpenCvDocumentDetector.applyFilter(bitmap, filterMode)
        } else {
            bitmap
        }
    }
}

enum class OcrPdfMode(val label: String, val description: String) {
    NONE("Image Only", "Visual scanned pages without OCR text layer"),
    SEARCHABLE_OVERLAY("Searchable Text Overlay", "Text layer embedded directly over the scan for search & selection"),
    COMPANION_PAGE("OCR Transcript Pages", "Dedicated high-readability text transcripts appended after each page"),
    HYBRID("Hybrid (Overlay + Transcript)", "Both searchable layer on the scan and formatted transcript pages")
}

object PdfEngine {

    fun formatScanProFileName(ext: String, dir: File? = null): String {
        val stamp = SimpleDateFormat("dd-MM-yyyy_HH:mm", Locale.getDefault()).format(Date())
        val cleanExt = ext.trimStart('.').lowercase(Locale.US).ifBlank { "pdf" }
        val base = "ScanPro_Ai_$stamp"
        if (dir == null) return "$base.$cleanExt"
        var candidate = File(dir, "$base.$cleanExt")
        var counter = 1
        while (candidate.exists()) {
            candidate = File(dir, "${base}_$counter.$cleanExt")
            counter++
        }
        return candidate.name
    }

    fun getPdfUri(context: Context, file: File): Uri {
        return FileProvider.getUriForFile(
            context,
            "${context.packageName}.fileprovider",
            file
        )
    }

    fun sharePdf(context: Context, file: File, title: String = "") {
        try {
            val uri = getPdfUri(context, file)
            val shareIntent = Intent(Intent.ACTION_SEND).apply {
                type = "application/pdf"
                putExtra(Intent.EXTRA_STREAM, uri)
                addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
            }
            context.startActivity(Intent.createChooser(shareIntent, "Share $title"))
        } catch (e: Exception) {
            e.printStackTrace()
        }
    }

    suspend fun exportOcrTextToPdf(
        context: Context,
        title: String,
        ocrText: String,
        previewBitmap: Bitmap? = null
    ): File = withContext(Dispatchers.IO) {
        if (previewBitmap != null) {
            createPdfWithOcr(
                context = context,
                pages = listOf(ScannedPageData(bitmap = previewBitmap, ocrText = ocrText, pageIndex = 1)),
                title = title,
                ocrMode = OcrPdfMode.SEARCHABLE_OVERLAY,
                outputFileName = formatScanProFileName("pdf")
            )
        } else {
            createPdfFromText(context, title, ocrText, formatScanProFileName("pdf"))
        }
    }

    suspend fun createPdfFromBitmaps(
        context: Context,
        bitmaps: List<Bitmap>,
        outputFileName: String = formatScanProFileName("pdf")
    ): File = withContext(Dispatchers.IO) {
        val pdfDocument = PdfDocument()
        val docsDir = File(context.filesDir, "scans").apply { if (!exists()) mkdirs() }
        val safeName = if (outputFileName.endsWith(".pdf", ignoreCase = true)) outputFileName else "$outputFileName.pdf"
        val outputFile = File(docsDir, safeName)

        bitmaps.forEachIndexed { index, bitmap ->
            val pageInfo = PdfDocument.PageInfo.Builder(bitmap.width, bitmap.height, index + 1).create()
            val page = pdfDocument.startPage(pageInfo)
            val canvas = page.canvas
            canvas.drawBitmap(bitmap, 0f, 0f, null)
            pdfDocument.finishPage(page)
        }

        FileOutputStream(outputFile).use { out ->
            pdfDocument.writeTo(out)
        }
        pdfDocument.close()
        outputFile
    }

    private fun sanitizeWinAnsi(raw: String): String {
        val sb = StringBuilder(raw.length)
        for (ch in raw) {
            when {
                ch == '\n' || ch == '\r' || ch == '\t' -> sb.append(if (ch == '\t') ' ' else ch)
                ch.code in 32..126 || ch.code in 160..255 -> sb.append(ch)
                else -> sb.append(' ')
            }
        }
        return sb.toString()
    }

    private fun wrapTextForPdfBox(
        text: String,
        font: PDType1Font,
        fontSize: Float,
        maxWidth: Float
    ): List<String> {
        val linesOut = mutableListOf<String>()
        val clean = sanitizeWinAnsi(text).replace("\r\n", "\n")
        for (paragraph in clean.split("\n")) {
            val trimmed = paragraph.trim()
            if (trimmed.isEmpty()) {
                linesOut.add("")
                continue
            }
            var current = ""
            for (word in trimmed.split(Regex("\\s+"))) {
                val candidate = if (current.isEmpty()) word else "$current $word"
                val w = runCatching { (font.getStringWidth(candidate) / 1000f) * fontSize }.getOrDefault(candidate.length * fontSize * 0.5f)
                if (w <= maxWidth || current.isEmpty()) {
                    current = candidate
                } else {
                    linesOut.add(current)
                    current = word
                }
            }
            if (current.isNotEmpty()) linesOut.add(current)
        }
        return linesOut
    }

    suspend fun createPdfWithOcr(
        context: Context,
        pages: List<ScannedPageData>,
        title: String,
        ocrMode: OcrPdfMode = OcrPdfMode.HYBRID,
        outputFileName: String = formatScanProFileName("pdf")
    ): File = withContext(Dispatchers.IO) {
        val docsDir = File(context.filesDir, "scans").apply { if (!exists()) mkdirs() }
        val safeName = if (outputFileName.endsWith(".pdf", ignoreCase = true)) outputFileName else "$outputFileName.pdf"
        val outputFile = File(docsDir, safeName)

        val needSearchableLayer = ocrMode == OcrPdfMode.SEARCHABLE_OVERLAY || ocrMode == OcrPdfMode.HYBRID
        val needCompanionPage = ocrMode == OcrPdfMode.COMPANION_PAGE || ocrMode == OcrPdfMode.HYBRID

        if (ocrMode != OcrPdfMode.NONE) {
            val pdfBoxBuilt = runCatching {
                PDFBoxResourceLoader.init(context.applicationContext)
                val pdDoc = PDDocument()
                try {
                    val font = PDType1Font.HELVETICA
                    val fontBold = PDType1Font.HELVETICA_BOLD
                    val pageWidth = PDRectangle.A4.width // 595f
                    val pageHeight = PDRectangle.A4.height // 842f
                    val margin = 24f
                    val availWidth = pageWidth - (margin * 2)
                    val availHeight = pageHeight - (margin * 2) - 28f

                    pages.forEachIndexed { pageIdx, pageData ->
                        val bmp = pageData.getProcessedBitmap()
                        val pdPage = PDPage(PDRectangle.A4)
                        pdDoc.addPage(pdPage)

                        val baos = ByteArrayOutputStream()
                        bmp.compress(Bitmap.CompressFormat.JPEG, 88, baos)
                        val pdImage = JPEGFactory.createFromStream(pdDoc, ByteArrayInputStream(baos.toByteArray()))

                        val scale = minOf(availWidth / bmp.width.toFloat().coerceAtLeast(1f), availHeight / bmp.height.toFloat().coerceAtLeast(1f))
                        val drawWidth = bmp.width * scale
                        val drawHeight = bmp.height * scale
                        val left = margin + (availWidth - drawWidth) / 2f
                        val bottomY = margin + 28f + (availHeight - drawHeight) / 2f

                        PDPageContentStream(pdDoc, pdPage).use { cs ->
                            // 1. Visual scanned image
                            cs.drawImage(pdImage, left, bottomY, drawWidth, drawHeight)

                            // 2. Real invisible searchable text layer (Mode = NEITHER)
                            val rawOcr = pageData.ocrText
                            if (needSearchableLayer && !rawOcr.isNullOrBlank()) {
                                val overlayFontSize = 10f
                                val wrapped = wrapTextForPdfBox(rawOcr, font, overlayFontSize, (drawWidth - 12f).coerceAtLeast(100f))
                                if (wrapped.isNotEmpty()) {
                                    val startY = (bottomY + drawHeight - 16f).coerceAtLeast(bottomY + 12f)
                                    val maxLines = ((drawHeight - 20f) / 13f).toInt().coerceAtLeast(1)
                                    cs.beginText()
                                    cs.setFont(font, overlayFontSize)
                                    cs.setRenderingMode(RenderingMode.NEITHER)
                                    cs.newLineAtOffset(left + 6f, startY)
                                    for (line in wrapped.take(maxLines)) {
                                        if (line.isNotEmpty()) cs.showText(line)
                                        cs.newLineAtOffset(0f, -13f)
                                    }
                                    cs.endText()
                                }
                            }

                            // 3. Visible subtle footer
                            cs.setRenderingMode(RenderingMode.FILL)
                            cs.setNonStrokingColor(100, 116, 139)
                            cs.beginText()
                            cs.setFont(font, 9f)
                            cs.newLineAtOffset(margin, 14f)
                            cs.showText(sanitizeWinAnsi("Page ${pageIdx + 1} of ${pages.size} - $title"))
                            cs.endText()
                        }

                        // 4. Optional Companion OCR Transcript Page
                        val ocrBody = pageData.ocrText
                        if (needCompanionPage && !ocrBody.isNullOrBlank()) {
                            val transcriptPage = PDPage(PDRectangle.A4)
                            pdDoc.addPage(transcriptPage)
                            val wrappedTranscript = wrapTextForPdfBox(ocrBody, font, 11.5f, availWidth - 16f)
                            PDPageContentStream(pdDoc, transcriptPage).use { cs ->
                                cs.setNonStrokingColor(15, 23, 42)
                                cs.beginText()
                                cs.setFont(fontBold, 14f)
                                cs.newLineAtOffset(margin + 8f, pageHeight - 48f)
                                cs.showText(sanitizeWinAnsi("OCR Transcript - Page ${pageIdx + 1}"))
                                cs.endText()

                                cs.setNonStrokingColor(51, 65, 85)
                                cs.beginText()
                                cs.setFont(font, 11.5f)
                                cs.newLineAtOffset(margin + 8f, pageHeight - 76f)
                                val maxLinesPerPage = ((pageHeight - 120f) / 16f).toInt().coerceAtLeast(1)
                                for (line in wrappedTranscript.take(maxLinesPerPage)) {
                                    if (line.isNotEmpty()) cs.showText(line)
                                    cs.newLineAtOffset(0f, -16f)
                                }
                                cs.endText()
                            }
                        }
                    }

                    pdDoc.save(outputFile)
                } finally {
                    pdDoc.close()
                }
                true
            }.getOrDefault(false)

            if (pdfBoxBuilt && outputFile.exists() && outputFile.length() > 0L) {
                return@withContext outputFile
            }
        }

        // Standard / Fallback Android PdfDocument path
        val pdfDocument = PdfDocument()
        val standardWidth = 595
        val standardHeight = 842
        var globalPageNumber = 1

        pages.forEachIndexed { pageIdx, pageData ->
            val bmp = pageData.getProcessedBitmap()
            val pageInfo = PdfDocument.PageInfo.Builder(standardWidth, standardHeight, globalPageNumber++).create()
            val pdfPage = pdfDocument.startPage(pageInfo)
            val canvas = pdfPage.canvas

            canvas.drawColor(Color.WHITE)
            val margin = 24f
            val availWidth = standardWidth - (margin * 2)
            val availHeight = standardHeight - (margin * 2) - 28f

            val scale = minOf(availWidth / bmp.width.toFloat(), availHeight / bmp.height.toFloat())
            val drawWidth = bmp.width * scale
            val drawHeight = bmp.height * scale
            val left = margin + (availWidth - drawWidth) / 2f
            val top = margin + (availHeight - drawHeight) / 2f

            val paint = Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG)
            val srcRect = Rect(0, 0, bmp.width, bmp.height)
            val dstRect = Rect(left.toInt(), top.toInt(), (left + drawWidth).toInt(), (top + drawHeight).toInt())
            canvas.drawBitmap(bmp, srcRect, dstRect, paint)

            val borderPaint = Paint().apply {
                color = Color.parseColor("#E2E8F0")
                style = Paint.Style.STROKE
                strokeWidth = 1f
            }
            canvas.drawRect(RectF(left, top, left + drawWidth, top + drawHeight), borderPaint)

            val metaPaint = Paint().apply {
                color = Color.parseColor("#64748B")
                textSize = 9f
                isAntiAlias = true
            }
            canvas.drawText("Page ${pageIdx + 1} of ${pages.size} • $title", margin, standardHeight - 14f, metaPaint)

            pdfDocument.finishPage(pdfPage)
        }

        FileOutputStream(outputFile).use { out ->
            pdfDocument.writeTo(out)
        }
        pdfDocument.close()
        outputFile
    }

    suspend fun createPdfFromText(
        context: Context,
        title: String,
        content: String,
        outputFileName: String = formatScanProFileName("pdf")
    ): File = withContext(Dispatchers.IO) {
        val pdfDocument = PdfDocument()
        val docsDir = File(context.filesDir, "documents").apply { if (!exists()) mkdirs() }
        val safeName = if (outputFileName.endsWith(".pdf", ignoreCase = true)) outputFileName else "$outputFileName.pdf"
        val outputFile = File(docsDir, safeName)
        val pageWidth = 595
        val pageHeight = 842

        val paintTitle = Paint().apply {
            color = Color.BLACK
            textSize = 20f
            isFakeBoldText = true
        }

        val paintBody = Paint().apply {
            color = Color.DKGRAY
            textSize = 12f
        }

        val marginLeft = 40f
        val marginBottom = pageHeight - 50f
        var pageNumber = 1

        var page = pdfDocument.startPage(PdfDocument.PageInfo.Builder(pageWidth, pageHeight, pageNumber).create())
        var canvas = page.canvas
        var y = 50f
        canvas.drawText(title, marginLeft, y, paintTitle)
        y += 40f

        fun newPage() {
            pdfDocument.finishPage(page)
            pageNumber += 1
            page = pdfDocument.startPage(PdfDocument.PageInfo.Builder(pageWidth, pageHeight, pageNumber).create())
            canvas = page.canvas
            y = 50f
        }

        fun drawLine(text: String) {
            if (y > marginBottom) newPage()
            canvas.drawText(text, marginLeft, y, paintBody)
            y += 18f
        }

        val lines = content.split("\n")
        for (line in lines) {
            if (line.isEmpty()) {
                y += 12f
                if (y > marginBottom) newPage()
                continue
            }
            val words = line.split(" ")
            var currentLine = ""
            for (word in words) {
                val candidate = if (currentLine.isEmpty()) word else "$currentLine $word"
                if (paintBody.measureText(candidate) < (pageWidth - 80)) {
                    currentLine = candidate
                } else {
                    drawLine(currentLine)
                    currentLine = word
                }
            }
            if (currentLine.isNotEmpty()) {
                drawLine(currentLine)
            }
            y += 6f
        }

        pdfDocument.finishPage(page)
        FileOutputStream(outputFile).use { out ->
            pdfDocument.writeTo(out)
        }
        pdfDocument.close()
        outputFile
    }

    suspend fun renderPdfPageToBitmap(context: Context, pdfFile: File, pageIndex: Int = 0): Bitmap? = withContext(Dispatchers.IO) {
        try {
            if (!pdfFile.exists() || pdfFile.length() == 0L) return@withContext null
            val fileDescriptor = ParcelFileDescriptor.open(pdfFile, ParcelFileDescriptor.MODE_READ_ONLY)
            val pdfRenderer = PdfRenderer(fileDescriptor)
            if (pageIndex >= pdfRenderer.pageCount) {
                pdfRenderer.close()
                fileDescriptor.close()
                return@withContext null
            }
            val page = pdfRenderer.openPage(pageIndex)
            val bitmap = Bitmap.createBitmap(page.width * 2, page.height * 2, Bitmap.Config.ARGB_8888)
            val canvas = Canvas(bitmap)
            canvas.drawColor(Color.WHITE)
            page.render(bitmap, null, null, PdfRenderer.Page.RENDER_MODE_FOR_DISPLAY)
            page.close()
            pdfRenderer.close()
            fileDescriptor.close()
            bitmap
        } catch (e: Exception) {
            e.printStackTrace()
            null
        }
    }

    suspend fun getPdfPageCount(context: Context, pdfFile: File): Int = withContext(Dispatchers.IO) {
        try {
            if (!pdfFile.exists() || pdfFile.length() == 0L) return@withContext 1
            val fileDescriptor = ParcelFileDescriptor.open(pdfFile, ParcelFileDescriptor.MODE_READ_ONLY)
            val pdfRenderer = PdfRenderer(fileDescriptor)
            val count = pdfRenderer.pageCount
            pdfRenderer.close()
            fileDescriptor.close()
            if (count > 0) count else 1
        } catch (e: Throwable) {
            1
        }
    }

    suspend fun createDocxFile(
        context: Context,
        title: String,
        bodyText: String,
        outputFileName: String = formatScanProFileName("docx")
    ): File = withContext(Dispatchers.IO) {
        val docsDir = File(context.filesDir, "word_documents").apply { if (!exists()) mkdirs() }
        val safeName = if (outputFileName.endsWith(".docx", ignoreCase = true)) outputFileName else "$outputFileName.docx"
        val docxFile = File(docsDir, safeName)

        val cleanTitle = title.replace("&", "&amp;").replace("<", "&lt;").replace(">", "&gt;")
        val paragraphsXml = StringBuilder()

        paragraphsXml.append("""
            <w:p>
                <w:pPr>
                    <w:jc w:val="center"/>
                    <w:spacing w:after="240"/>
                </w:pPr>
                <w:r>
                    <w:rPr>
                        <w:b/>
                        <w:sz w:val="44"/>
                        <w:color w:val="16C7B5"/>
                    </w:rPr>
                    <w:t>$cleanTitle</w:t>
                </w:r>
            </w:p>
        """.trimIndent())

        val dateStr = SimpleDateFormat("MMM dd, yyyy HH:mm", Locale.getDefault()).format(Date())
        paragraphsXml.append("""
            <w:p>
                <w:pPr>
                    <w:jc w:val="center"/>
                    <w:spacing w:after="360"/>
                </w:pPr>
                <w:r>
                    <w:rPr>
                        <w:i/>
                        <w:sz w:val="20"/>
                        <w:color w:val="64748B"/>
                    </w:rPr>
                    <w:t>Transcribed by ScanPro AI • $dateStr</w:t>
                </w:r>
            </w:p>
        """.trimIndent())

        val lines = bodyText.split("\n")
        for (line in lines) {
            val cleanLine = line.replace("&", "&amp;").replace("<", "&lt;").replace(">", "&gt;").trim()
            if (cleanLine.isBlank()) {
                paragraphsXml.append("<w:p><w:pPr><w:spacing w:after=\"100\"/></w:pPr></w:p>")
            } else {
                val isHeading = cleanLine.startsWith("#") || (cleanLine.uppercase() == cleanLine && cleanLine.length < 50)
                val displayLine = cleanLine.removePrefix("#").trim()

                paragraphsXml.append("""
                    <w:p>
                        <w:pPr>
                            <w:spacing w:after="160"/>
                        </w:pPr>
                        <w:r>
                            <w:rPr>
                                ${if (isHeading) "<w:b/><w:sz w:val=\"28\"/><w:color w:val=\"0F172A\"/>" else "<w:sz w:val=\"24\"/>"}
                            </w:rPr>
                            <w:t>$displayLine</w:t>
                        </w:r>
                    </w:p>
                """.trimIndent())
            }
        }

        val documentXml = """<?xml version="1.0" encoding="UTF-8" standalone="yes"?>
<w:document xmlns:w="http://schemas.openxmlformats.org/wordprocessingml/2006/main">
    <w:body>
        $paragraphsXml
        <w:sectPr>
            <w:pgSz w:w="11906" w:h="16838"/>
            <w:pgMar w:top="1440" w:right="1440" w:bottom="1440" w:left="1440"/>
        </w:sectPr>
    </w:body>
</w:document>""".trimIndent()

        val contentTypesXml = """<?xml version="1.0" encoding="UTF-8" standalone="yes"?>
<Types xmlns="http://schemas.openxmlformats.org/package/2006/content-types">
    <Default Extension="rels" ContentType="application/vnd.openxmlformats-officedocument.relationships+xml"/>
    <Default Extension="xml" ContentType="application/xml"/>
    <Override PartName="/word/document.xml" ContentType="application/vnd.openxmlformats-officedocument.wordprocessingml.document.main+xml"/>
</Types>""".trimIndent()

        val relsXml = """<?xml version="1.0" encoding="UTF-8" standalone="yes"?>
<Relationships xmlns="http://schemas.openxmlformats.org/package/2006/relationships">
    <Relationship Id="rId1" Type="http://schemas.openxmlformats.org/officeDocument/2006/relationships/officeDocument" Target="word/document.xml"/>
</Relationships>""".trimIndent()

        ZipOutputStream(FileOutputStream(docxFile)).use { zos ->
            zos.putNextEntry(ZipEntry("[Content_Types].xml"))
            zos.write(contentTypesXml.toByteArray())
            zos.closeEntry()

            zos.putNextEntry(ZipEntry("_rels/.rels"))
            zos.write(relsXml.toByteArray())
            zos.closeEntry()

            zos.putNextEntry(ZipEntry("word/document.xml"))
            zos.write(documentXml.toByteArray())
            zos.closeEntry()
        }

        docxFile
    }

    suspend fun applyFilterToPdf(
        context: Context,
        inputPdf: File,
        filterName: String,
        outputFileName: String = formatScanProFileName("pdf")
    ): File = withContext(Dispatchers.IO) {
        val pageCount = getPdfPageCount(context, inputPdf)
        val filteredBitmaps = mutableListOf<Bitmap>()

        for (i in 0 until pageCount) {
            val bitmap = renderPdfPageToBitmap(context, inputPdf, i) ?: continue
            val filtered = applyFilterToBitmap(bitmap, filterName)
            filteredBitmaps.add(filtered)
        }

        createPdfFromBitmaps(context, filteredBitmaps, outputFileName)
    }

    fun applyFilterToBitmap(src: Bitmap, filterName: String): Bitmap {
        val normalized = filterName.trim().lowercase()
        return when (normalized) {
            "original" -> src
            "magic color", "magic_color", "enhance" -> OpenCvDocumentDetector.applyFilter(src, DocumentFilterMode.MAGIC_COLOR)
            "b&w", "black and white", "black_and_white", "b&w clean" -> OpenCvDocumentDetector.applyFilter(src, DocumentFilterMode.BLACK_AND_WHITE)
            "grayscale", "gray" -> OpenCvDocumentDetector.applyFilter(src, DocumentFilterMode.GRAYSCALE)
            else -> src
        }
    }
}

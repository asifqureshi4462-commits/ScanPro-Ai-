package com.example.util

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Matrix as GMatrix
import android.graphics.Paint
import android.graphics.RectF
import android.graphics.pdf.PdfDocument
import android.graphics.pdf.PdfRenderer
import android.media.ExifInterface
import android.os.ParcelFileDescriptor
import android.text.Html
import android.text.Layout
import android.text.StaticLayout
import android.text.TextPaint
import com.tom_roush.pdfbox.android.PDFBoxResourceLoader
import com.tom_roush.pdfbox.pdmodel.PDDocument
import com.tom_roush.pdfbox.pdmodel.PDPage
import com.tom_roush.pdfbox.pdmodel.PDPageContentStream
import com.tom_roush.pdfbox.pdmodel.common.PDRectangle
import com.tom_roush.pdfbox.pdmodel.font.PDType1Font
import com.tom_roush.pdfbox.pdmodel.graphics.image.JPEGFactory
import com.tom_roush.pdfbox.pdmodel.interactive.form.PDCheckBox
import com.tom_roush.pdfbox.pdmodel.interactive.form.PDChoice
import com.tom_roush.pdfbox.pdmodel.interactive.form.PDComboBox
import com.tom_roush.pdfbox.pdmodel.interactive.form.PDListBox
import com.tom_roush.pdfbox.pdmodel.interactive.form.PDRadioButton
import com.tom_roush.pdfbox.pdmodel.interactive.form.PDTextField
import com.tom_roush.pdfbox.text.PDFTextStripper
import com.tom_roush.pdfbox.text.TextPosition
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import okhttp3.Request
import org.w3c.dom.Element
import java.io.ByteArrayOutputStream
import java.io.File
import java.io.FileOutputStream
import java.util.concurrent.TimeUnit
import java.util.zip.ZipEntry
import java.util.zip.ZipFile
import java.util.zip.ZipOutputStream
import javax.xml.parsers.DocumentBuilderFactory
import kotlin.math.max
import kotlin.math.min

/** Describes one fillable PDF form field. */
data class PdfFormFieldInfo(
    val name: String,
    val kind: String, // text | checkbox | radio | choice
    val value: String,
    val options: List<String>,
    val readOnly: Boolean
)

/**
 * Extra PDF tools (page numbers, crop, repair, redact, compare, forms, PPTX, HTML, text export).
 * Every function returns a PdfOpResult with a real file or a clear error message.
 */
object PdfExtraEngine {

    private fun initBox(context: Context) {
        PDFBoxResourceLoader.init(context.applicationContext)
    }

    private suspend fun guard(block: suspend () -> PdfOpResult): PdfOpResult =
        try {
            block()
        } catch (ce: CancellationException) {
            throw ce
        } catch (t: Throwable) {
            PdfOpResult.Failure(PdfToolsEngine.friendlyError(t))
        }

    // ------------------------------------------------------------------ rendering helpers

    /** Renders one page (0-based) to a white-background bitmap whose longest side is at most [maxSidePx]. */
    fun renderPageBitmap(file: File, index: Int, maxSidePx: Int): Bitmap? {
        var pfd: ParcelFileDescriptor? = null
        var renderer: PdfRenderer? = null
        return try {
            pfd = ParcelFileDescriptor.open(file, ParcelFileDescriptor.MODE_READ_ONLY)
            renderer = PdfRenderer(pfd)
            if (index < 0 || index >= renderer.pageCount) return null
            val page = renderer.openPage(index)
            try {
                val longest = max(page.width, page.height).coerceAtLeast(1)
                val scale = maxSidePx.toFloat() / longest
                val w = max(1, (page.width * scale).toInt())
                val h = max(1, (page.height * scale).toInt())
                val bmp = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
                Canvas(bmp).drawColor(Color.WHITE)
                page.render(bmp, null, null, PdfRenderer.Page.RENDER_MODE_FOR_DISPLAY)
                bmp
            } finally {
                page.close()
            }
        } catch (t: Throwable) {
            null
        } finally {
            try { renderer?.close() } catch (_: Throwable) {}
            try { pfd?.close() } catch (_: Throwable) {}
        }
    }

    /** Page size in PDF points as the user sees it (rotation applied). */
    fun displayedPageSizePts(file: File, index: Int): Pair<Float, Float>? {
        var pfd: ParcelFileDescriptor? = null
        var renderer: PdfRenderer? = null
        return try {
            pfd = ParcelFileDescriptor.open(file, ParcelFileDescriptor.MODE_READ_ONLY)
            renderer = PdfRenderer(pfd)
            if (index < 0 || index >= renderer.pageCount) return null
            val page = renderer.openPage(index)
            try {
                Pair(page.width.toFloat(), page.height.toFloat())
            } finally {
                page.close()
            }
        } catch (t: Throwable) {
            null
        } finally {
            try { renderer?.close() } catch (_: Throwable) {}
            try { pfd?.close() } catch (_: Throwable) {}
        }
    }

    private fun flattenOnWhite(src: Bitmap): Bitmap {
        if (!src.hasAlpha()) return src
        val out = Bitmap.createBitmap(src.width, src.height, Bitmap.Config.ARGB_8888)
        val c = Canvas(out)
        c.drawColor(Color.WHITE)
        c.drawBitmap(src, 0f, 0f, null)
        return out
    }

    /** Decodes an image file (respecting camera rotation) so that its longest side is about [maxSide]. */
    fun decodeImage(file: File, maxSide: Int): Bitmap? {
        return try {
            val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
            BitmapFactory.decodeFile(file.absolutePath, bounds)
            val longest = max(bounds.outWidth, bounds.outHeight)
            if (longest <= 0) return null
            var sample = 1
            while (longest / (sample * 2) >= maxSide) sample *= 2
            val opts = BitmapFactory.Options().apply { inSampleSize = sample }
            var bmp = BitmapFactory.decodeFile(file.absolutePath, opts) ?: return null
            val orientation = try {
                ExifInterface(file.absolutePath).getAttributeInt(
                    ExifInterface.TAG_ORIENTATION, ExifInterface.ORIENTATION_NORMAL
                )
            } catch (_: Throwable) {
                ExifInterface.ORIENTATION_NORMAL
            }
            val degrees = when (orientation) {
                ExifInterface.ORIENTATION_ROTATE_90 -> 90f
                ExifInterface.ORIENTATION_ROTATE_180 -> 180f
                ExifInterface.ORIENTATION_ROTATE_270 -> 270f
                else -> 0f
            }
            if (degrees != 0f) {
                val m = GMatrix()
                m.postRotate(degrees)
                val rotated = Bitmap.createBitmap(bmp, 0, 0, bmp.width, bmp.height, m, true)
                if (rotated != bmp) bmp.recycle()
                bmp = rotated
            }
            val longestNow = max(bmp.width, bmp.height)
            if (longestNow > maxSide) {
                val f = maxSide.toFloat() / longestNow
                val scaled = Bitmap.createScaledBitmap(
                    bmp, max(1, (bmp.width * f).toInt()), max(1, (bmp.height * f).toInt()), true
                )
                if (scaled != bmp) bmp.recycle()
                bmp = scaled
            }
            bmp
        } catch (t: Throwable) {
            null
        }
    }

    // ------------------------------------------------------------------ images -> PDF

    /**
     * Builds a compact PDF (one image per A4 page, JPEG compressed) from image files.
     * Used by the camera / gallery sources and by Compare / Redact helpers. Returns null on failure.
     */
    suspend fun imagesToPdfFile(context: Context, images: List<File>, output: File): File? =
        withContext(Dispatchers.IO) {
            initBox(context)
            val doc = PDDocument()
            try {
                images.forEach { f ->
                    val raw = decodeImage(f, 2200) ?: return@forEach
                    val bmp = flattenOnWhite(raw)
                    addBitmapPage(doc, bmp, fitA4 = true)
                    if (bmp != raw) bmp.recycle()
                    raw.recycle()
                }
                if (doc.numberOfPages == 0) return@withContext null
                doc.save(output)
                output
            } catch (t: Throwable) {
                null
            } finally {
                try { doc.close() } catch (_: Throwable) {}
            }
        }

    private fun addBitmapPage(doc: PDDocument, bmp: Bitmap, fitA4: Boolean, pageW: Float = 0f, pageH: Float = 0f) {
        val landscape = bmp.width > bmp.height
        val size: PDRectangle = if (fitA4) {
            if (landscape) PDRectangle(PDRectangle.A4.height, PDRectangle.A4.width) else PDRectangle.A4
        } else {
            PDRectangle(pageW, pageH)
        }
        val page = PDPage(size)
        doc.addPage(page)
        val img = JPEGFactory.createFromImage(doc, bmp, 0.88f)
        val scale = min(size.width / bmp.width, size.height / bmp.height)
        val w = bmp.width * scale
        val h = bmp.height * scale
        val x = (size.width - w) / 2f
        val y = (size.height - h) / 2f
        PDPageContentStream(doc, page).use { cs -> cs.drawImage(img, x, y, w, h) }
    }

    // ------------------------------------------------------------------ page numbers

    suspend fun addPageNumbers(
        context: Context,
        input: File,
        position: Int, // 0 bottom-center, 1 bottom-right, 2 bottom-left, 3 top-center, 4 top-right, 5 top-left
        format: Int,   // 0 "1", 1 "Page 1", 2 "1 / N", 3 "Page 1 of N"
        startAt: Int,
        fromPage: Int,
        toPage: Int,
        fontSize: Float,
        baseName: String,
        onProgress: (Float) -> Unit = {}
    ): PdfOpResult = withContext(Dispatchers.IO) {
        guard {
            initBox(context)
            PDDocument.load(input).use { doc ->
                val total = doc.numberOfPages
                val from = fromPage.coerceIn(1, total)
                val to = toPage.coerceIn(from, total)
                val font = PDType1Font.HELVETICA
                val denominator = total + startAt - 1
                for (i in 0 until total) {
                    val pageNo = i + 1
                    if (pageNo < from || pageNo > to) continue
                    val number = startAt + (pageNo - from)
                    val label = when (format) {
                        1 -> "Page $number"
                        2 -> "$number / $denominator"
                        3 -> "Page $number of $denominator"
                        else -> "$number"
                    }
                    val page = doc.getPage(i)
                    val box = page.mediaBox
                    val w = box.width
                    val h = box.height
                    val rot = ((page.rotation % 360) + 360) % 360
                    val dispW = if (rot == 90 || rot == 270) h else w
                    val dispH = if (rot == 90 || rot == 270) w else h
                    val textW = font.getStringWidth(label) / 1000f * fontSize
                    val margin = 28f
                    val xd = when (position) {
                        1, 4 -> dispW - margin - textW
                        2, 5 -> margin
                        else -> (dispW - textW) / 2f
                    }
                    val yd = if (position <= 2) margin - 4f else dispH - margin - fontSize * 0.8f
                    val px: Float
                    val py: Float
                    when (rot) {
                        90 -> { px = w - yd; py = xd }
                        180 -> { px = w - xd; py = h - yd }
                        270 -> { px = yd; py = h - xd }
                        else -> { px = xd; py = yd }
                    }
                    PDPageContentStream(doc, page, PDPageContentStream.AppendMode.APPEND, true, true).use { cs ->
                        cs.setNonStrokingColor(40, 40, 40)
                        cs.beginText()
                        cs.setFont(font, fontSize)
                        cs.setTextMatrix(
                            com.tom_roush.pdfbox.util.Matrix.getRotateInstance(
                                Math.toRadians(rot.toDouble()), box.lowerLeftX + px, box.lowerLeftY + py
                            )
                        )
                        cs.showText(label)
                        cs.endText()
                    }
                    onProgress((i + 1f) / total)
                }
                val dest = PdfToolsEngine.uniqueFile(PdfToolsEngine.documentsDir(context), baseName, "pdf")
                doc.save(dest)
                PdfOpResult.Success(listOf(dest), listOf(total))
            }
        }
    }

    // ------------------------------------------------------------------ crop

    suspend fun cropMargins(
        context: Context,
        input: File,
        topPct: Float,
        bottomPct: Float,
        leftPct: Float,
        rightPct: Float,
        baseName: String,
        onProgress: (Float) -> Unit = {}
    ): PdfOpResult = withContext(Dispatchers.IO) {
        guard {
            initBox(context)
            PDDocument.load(input).use { doc ->
                val total = doc.numberOfPages
                for (i in 0 until total) {
                    val page = doc.getPage(i)
                    val box = page.cropBox
                    val w = box.width
                    val h = box.height
                    val rot = ((page.rotation % 360) + 360) % 360
                    val dispW = if (rot == 90 || rot == 270) h else w
                    val dispH = if (rot == 90 || rot == 270) w else h
                    val mt = topPct / 100f * dispH
                    val mb = bottomPct / 100f * dispH
                    val ml = leftPct / 100f * dispW
                    val mr = rightPct / 100f * dispW
                    val left: Float
                    val right: Float
                    val top: Float
                    val bottom: Float
                    when (rot) {
                        90 -> { left = mt; top = mr; right = mb; bottom = ml }
                        180 -> { left = mr; right = ml; top = mb; bottom = mt }
                        270 -> { left = mb; top = ml; right = mt; bottom = mr }
                        else -> { left = ml; right = mr; top = mt; bottom = mb }
                    }
                    val newW = w - left - right
                    val newH = h - top - bottom
                    if (newW < 30f || newH < 30f) {
                        return@guard PdfOpResult.Failure("Margins are too large: nothing would be left on page ${i + 1}.")
                    }
                    page.cropBox = PDRectangle(box.lowerLeftX + left, box.lowerLeftY + bottom, newW, newH)
                    onProgress((i + 1f) / total)
                }
                val dest = PdfToolsEngine.uniqueFile(PdfToolsEngine.documentsDir(context), baseName, "pdf")
                doc.save(dest)
                PdfOpResult.Success(listOf(dest), listOf(total))
            }
        }
    }

    // ------------------------------------------------------------------ repair

    /** Re-reads a damaged PDF leniently and writes a clean copy, skipping pages that cannot be recovered. */
    suspend fun repair(
        context: Context,
        input: File,
        baseName: String,
        onProgress: (Float) -> Unit = {}
    ): PdfOpResult = withContext(Dispatchers.IO) {
        guard {
            initBox(context)
            val src = try {
                PDDocument.load(input)
            } catch (t: Throwable) {
                return@guard PdfOpResult.Failure(
                    "This file is too damaged to recover (${t.message ?: "unreadable structure"})."
                )
            }
            val out = PDDocument()
            try {
                val total = src.numberOfPages
                var ok = 0
                var skipped = 0
                for (i in 0 until total) {
                    try {
                        out.importPage(src.getPage(i))
                        ok++
                    } catch (t: Throwable) {
                        skipped++
                    }
                    onProgress((i + 1f) / max(total, 1))
                }
                if (ok == 0) return@guard PdfOpResult.Failure("No readable pages could be recovered from this file.")
                val dest = PdfToolsEngine.uniqueFile(PdfToolsEngine.documentsDir(context), baseName, "pdf")
                out.save(dest)
                val note = if (skipped == 0) "All $ok page(s) recovered." else "$ok page(s) recovered, $skipped damaged page(s) skipped."
                PdfOpResult.Success(listOf(dest), listOf(ok), note = note)
            } finally {
                try { out.close() } catch (_: Throwable) {}
                try { src.close() } catch (_: Throwable) {}
            }
        }
    }

    // ------------------------------------------------------------------ redact

    /**
     * Permanently blacks out areas. [rects] maps a 0-based page index to rectangles in
     * 0..1 coordinates measured on the page as displayed (top-left origin).
     * Redacted pages are rebuilt from pictures, so the hidden text is truly removed.
     */
    suspend fun redact(
        context: Context,
        input: File,
        rects: Map<Int, List<RectF>>,
        baseName: String,
        onProgress: (Float) -> Unit = {}
    ): PdfOpResult = withContext(Dispatchers.IO) {
        guard {
            initBox(context)
            val targetPages = rects.filter { it.value.isNotEmpty() }
            if (targetPages.isEmpty()) return@guard PdfOpResult.Failure("Draw at least one box over the text you want to hide.")
            val src = PDDocument.load(input)
            val out = PDDocument()
            try {
                val total = src.numberOfPages
                for (i in 0 until total) {
                    val list = targetPages[i]
                    if (list == null) {
                        out.importPage(src.getPage(i))
                    } else {
                        val size = displayedPageSizePts(input, i)
                            ?: return@guard PdfOpResult.Failure("Could not read page ${i + 1}.")
                        val bmp = renderPageBitmap(input, i, 2000)
                            ?: return@guard PdfOpResult.Failure("Could not draw page ${i + 1}.")
                        val c = Canvas(bmp)
                        val paint = Paint().apply { color = Color.BLACK; style = Paint.Style.FILL }
                        list.forEach { r ->
                            c.drawRect(
                                r.left * bmp.width, r.top * bmp.height,
                                r.right * bmp.width, r.bottom * bmp.height, paint
                            )
                        }
                        addBitmapPage(out, bmp, fitA4 = false, pageW = size.first, pageH = size.second)
                        bmp.recycle()
                    }
                    onProgress((i + 1f) / total)
                }
                val dest = PdfToolsEngine.uniqueFile(PdfToolsEngine.documentsDir(context), baseName, "pdf")
                out.save(dest)
                PdfOpResult.Success(
                    listOf(dest), listOf(total),
                    note = "${targetPages.size} page(s) redacted. Hidden text on those pages is permanently removed."
                )
            } finally {
                try { out.close() } catch (_: Throwable) {}
                try { src.close() } catch (_: Throwable) {}
            }
        }
    }

    // ------------------------------------------------------------------ compare

    /** Makes a PDF that shows red = only in the first file, green = only in the second file. */
    suspend fun compare(
        context: Context,
        a: File,
        b: File,
        pagesA: Int,
        pagesB: Int,
        baseName: String,
        onProgress: (Float) -> Unit = {}
    ): PdfOpResult = withContext(Dispatchers.IO) {
        guard {
            initBox(context)
            val total = max(pagesA, pagesB)
            if (total == 0) return@guard PdfOpResult.Failure("Both files are empty.")
            val out = PDDocument()
            try {
                var differing = 0
                for (i in 0 until total) {
                    val bmpA = if (i < pagesA) renderPageBitmap(a, i, 1100) else null
                    val w = bmpA?.width ?: 900
                    val h = bmpA?.height ?: 1273
                    var bmpB = if (i < pagesB) renderPageBitmap(b, i, 1100) else null
                    if (bmpB != null && (bmpB.width != w || bmpB.height != h)) {
                        val scaled = Bitmap.createScaledBitmap(bmpB, w, h, true)
                        if (scaled != bmpB) bmpB.recycle()
                        bmpB = scaled
                    }
                    val result = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
                    val pa = IntArray(w * h)
                    val pb = IntArray(w * h)
                    bmpA?.getPixels(pa, 0, w, 0, 0, w, h)
                    bmpB?.getPixels(pb, 0, w, 0, 0, w, h)
                    val outPx = IntArray(w * h)
                    var diff = 0
                    for (p in 0 until w * h) {
                        val darkA = bmpA != null && isDark(pa[p])
                        val darkB = bmpB != null && isDark(pb[p])
                        outPx[p] = when {
                            darkA && darkB -> 0xFF9CA3AF.toInt()
                            darkA -> { diff++; 0xFFDC2626.toInt() }
                            darkB -> { diff++; 0xFF16A34A.toInt() }
                            else -> 0xFFFFFFFF.toInt()
                        }
                    }
                    result.setPixels(outPx, 0, w, 0, 0, w, h)
                    if (diff > (w * h) / 2000) differing++
                    bmpA?.recycle()
                    bmpB?.recycle()
                    val size = displayedPageSizePts(a, min(i, pagesA - 1)) ?: Pair(595f, 842f)
                    addBitmapPage(out, result, fitA4 = false, pageW = size.first, pageH = size.second)
                    result.recycle()
                    onProgress((i + 1f) / total)
                }
                val dest = PdfToolsEngine.uniqueFile(PdfToolsEngine.documentsDir(context), baseName, "pdf")
                out.save(dest)
                val note = if (differing == 0) "No differences found in $total page(s)."
                else "$differing of $total page(s) have differences. Red = only in first file, green = only in second file."
                PdfOpResult.Success(listOf(dest), listOf(total), note = note)
            } finally {
                try { out.close() } catch (_: Throwable) {}
            }
        }
    }

    private fun isDark(px: Int): Boolean {
        val r = (px shr 16) and 0xFF
        val g = (px shr 8) and 0xFF
        val bl = px and 0xFF
        return (r * 299 + g * 587 + bl * 114) / 1000 < 150
    }

    // ------------------------------------------------------------------ searchable (OCR) PDF

    /**
     * Rebuilds a scanned PDF as a searchable PDF: every page is kept as a compressed picture and
     * the recognised Latin text is added as an invisible layer. One page is held in memory at a time.
     */
    suspend fun searchablePdf(
        context: Context,
        input: File,
        maxPages: Int,
        baseName: String,
        ocr: suspend (Bitmap) -> String?,
        onProgress: (Float) -> Unit = {}
    ): PdfOpResult = withContext(Dispatchers.IO) {
        guard {
            initBox(context)
            val out = PDDocument()
            try {
                val total = PdfToolsEngine.probe(input).let { if (it is PdfProbe.Ok) it.pageCount else 0 }
                if (total == 0) return@guard PdfOpResult.Failure("Could not read this PDF.")
                val n = min(total, maxPages)
                var withText = 0
                val font = PDType1Font.HELVETICA
                for (i in 0 until n) {
                    val bmp = renderPageBitmap(input, i, 1500)
                        ?: return@guard PdfOpResult.Failure("Could not draw page ${i + 1}.")
                    val size = displayedPageSizePts(input, i) ?: Pair(595f, 842f)
                    val text = try { ocr(bmp) } catch (ce: CancellationException) { throw ce } catch (t: Throwable) { null }
                    addBitmapPage(out, bmp, fitA4 = false, pageW = size.first, pageH = size.second)
                    bmp.recycle()
                    val lines = (text ?: "").lines()
                        .map { l -> l.filter { it.code in 32..126 }.trim() }
                        .filter { it.isNotEmpty() }
                    if (lines.isNotEmpty()) {
                        withText++
                        val page = out.getPage(out.numberOfPages - 1)
                        val step = size.second / (lines.size + 1)
                        PDPageContentStream(out, page, PDPageContentStream.AppendMode.APPEND, true, true).use { cs ->
                            cs.beginText()
                            cs.setRenderingMode(com.tom_roush.pdfbox.pdmodel.graphics.state.RenderingMode.NEITHER)
                            cs.setFont(font, 8f)
                            var prevY = 0f
                            lines.forEachIndexed { li, line ->
                                val y = size.second - (li + 1) * step
                                cs.newLineAtOffset(if (li == 0) 20f else 0f, if (li == 0) y else y - prevY)
                                prevY = y
                                cs.showText(line.take(300))
                            }
                            cs.endText()
                        }
                    }
                    onProgress((i + 1f) / n)
                }
                val dest = PdfToolsEngine.uniqueFile(PdfToolsEngine.documentsDir(context), baseName, "pdf")
                out.save(dest)
                val note = buildString {
                    append("$withText of $n page(s) now have searchable text.")
                    if (total > n) append(" Only the first $n pages were processed.")
                    append(" English/Latin letters are searchable; other scripts are kept as pictures.")
                }
                PdfOpResult.Success(listOf(dest), listOf(n), note = note)
            } finally {
                try { out.close() } catch (_: Throwable) {}
            }
        }
    }

    // ------------------------------------------------------------------ forms

    suspend fun listFormFields(context: Context, input: File): List<PdfFormFieldInfo> =
        withContext(Dispatchers.IO) {
            initBox(context)
            val result = ArrayList<PdfFormFieldInfo>()
            try {
                PDDocument.load(input).use { doc ->
                    val form = doc.documentCatalog.acroForm ?: return@use
                    for (field in form.fieldTree) {
                        val name = field.fullyQualifiedName ?: continue
                        when (field) {
                            is PDCheckBox -> result.add(
                                PdfFormFieldInfo(name, "checkbox", if (field.isChecked) "true" else "false", emptyList(), field.isReadOnly)
                            )
                            is PDRadioButton -> result.add(
                                PdfFormFieldInfo(name, "radio", field.valueAsString ?: "", field.exportValues ?: emptyList(), field.isReadOnly)
                            )
                            is PDChoice -> result.add(
                                PdfFormFieldInfo(name, "choice", field.valueAsString ?: "", field.options ?: emptyList(), field.isReadOnly)
                            )
                            is PDTextField -> result.add(
                                PdfFormFieldInfo(name, "text", field.valueAsString ?: "", emptyList(), field.isReadOnly)
                            )
                            else -> { /* buttons and signatures are not fillable here */ }
                        }
                    }
                }
            } catch (t: Throwable) {
                // return what we have
            }
            result
        }

    suspend fun fillForm(
        context: Context,
        input: File,
        values: Map<String, String>,
        flatten: Boolean,
        baseName: String
    ): PdfOpResult = withContext(Dispatchers.IO) {
        guard {
            initBox(context)
            PDDocument.load(input).use { doc ->
                val form = doc.documentCatalog.acroForm
                    ?: return@guard PdfOpResult.Failure("This PDF has no fillable form fields.")
                var failed = 0
                values.forEach { (name, value) ->
                    val field = form.getField(name) ?: return@forEach
                    try {
                        if (field is PDCheckBox) {
                            if (value == "true") field.check() else field.unCheck()
                        } else {
                            field.setValue(value)
                        }
                    } catch (t: Throwable) {
                        try {
                            form.setNeedAppearances(true)
                            if (field !is PDCheckBox) field.setValue(value)
                        } catch (t2: Throwable) {
                            failed++
                        }
                    }
                }
                if (flatten) {
                    try { form.flatten() } catch (t: Throwable) { form.setNeedAppearances(true) }
                }
                val dest = PdfToolsEngine.uniqueFile(PdfToolsEngine.documentsDir(context), baseName, "pdf")
                doc.save(dest)
                val note = if (failed == 0) {
                    if (flatten) "Form filled and locked (flattened)." else "Form filled. You can still edit the fields later."
                } else "$failed field(s) could not be filled."
                PdfOpResult.Success(listOf(dest), listOf(doc.numberOfPages), note = note)
            }
        }
    }

    // ------------------------------------------------------------------ text extraction / markdown

    suspend fun extractPlainText(context: Context, input: File, maxPages: Int = 300): String =
        withContext(Dispatchers.IO) {
            initBox(context)
            PDDocument.load(input).use { doc ->
                val s = PDFTextStripper()
                s.setSortByPosition(true)
                s.setStartPage(1)
                s.setEndPage(min(doc.numberOfPages, maxPages).coerceAtLeast(1))
                s.getText(doc).trim()
            }
        }

    private class MdStripper : PDFTextStripper() {
        class Ln(val text: String, val size: Float)

        val lines = ArrayList<Ln>()
        private val cur = StringBuilder()
        private var curMax = 0f

        override fun writeString(text: String, textPositions: MutableList<TextPosition>) {
            cur.append(text)
            for (tp in textPositions) curMax = max(curMax, tp.fontSizeInPt)
        }

        private fun flushLine() {
            val t = cur.toString().trim()
            if (t.isNotEmpty()) lines.add(Ln(t, curMax))
            cur.setLength(0)
            curMax = 0f
        }

        override fun writeLineSeparator() {
            flushLine()
        }

        override fun writeParagraphEnd() {
            flushLine()
            lines.add(Ln("", 0f))
        }

        override fun writePageEnd() {
            flushLine()
            lines.add(Ln("", 0f))
        }
    }

    /** Converts PDF text to Markdown using font sizes to detect headings. Returns "" for scanned PDFs. */
    suspend fun pdfToMarkdown(context: Context, input: File, maxPages: Int = 300): String =
        withContext(Dispatchers.IO) {
            initBox(context)
            PDDocument.load(input).use { doc ->
                val s = MdStripper()
                s.setSortByPosition(true)
                s.setStartPage(1)
                s.setEndPage(min(doc.numberOfPages, maxPages).coerceAtLeast(1))
                s.getText(doc)
                val sizes = s.lines.filter { it.text.isNotEmpty() }.map { it.size }.sorted()
                if (sizes.isEmpty()) return@use ""
                val median = sizes[sizes.size / 2].coerceAtLeast(1f)
                val sb = StringBuilder()
                var lastBlank = true
                s.lines.forEach { ln ->
                    if (ln.text.isEmpty()) {
                        if (!lastBlank) sb.append("\n")
                        lastBlank = true
                        return@forEach
                    }
                    val t = ln.text
                    val ratio = ln.size / median
                    val short = t.length <= 90
                    val line = when {
                        short && ratio >= 1.6f -> "# $t"
                        short && ratio >= 1.3f -> "## $t"
                        short && ratio >= 1.12f -> "### $t"
                        t.startsWith("\u2022") || t.startsWith("\u25AA") || t.startsWith("- ") || t.startsWith("* ") ->
                            "- " + t.trimStart('\u2022', '\u25AA', '-', '*', ' ')
                        else -> t
                    }
                    if (line.startsWith("#") && !lastBlank) sb.append("\n")
                    sb.append(line).append("\n")
                    if (line.startsWith("#")) sb.append("\n")
                    lastBlank = line.startsWith("#")
                }
                sb.toString().replace(Regex("\n{3,}"), "\n\n").trim() + "\n"
            }
        }

    fun saveTextFile(context: Context, text: String, baseName: String, ext: String): File {
        val dest = PdfToolsEngine.uniqueFile(PdfToolsEngine.documentsDir(context), baseName, ext)
        dest.writeText(text, Charsets.UTF_8)
        return dest
    }

    // ------------------------------------------------------------------ text / HTML -> PDF

    suspend fun fetchUrlText(url: String, extraHeaders: Map<String, String> = emptyMap()): String = withContext(Dispatchers.IO) {
        val client = OkHttpClient.Builder()
            .connectTimeout(15, TimeUnit.SECONDS)
            .readTimeout(30, TimeUnit.SECONDS)
            .build()
        val rb = Request.Builder().url(url).header("User-Agent", "Mozilla/5.0 (Android) ScanProAI")
        extraHeaders.forEach { (k, v) -> rb.header(k, v) }
        val req = rb.build()
        client.newCall(req).execute().use { resp ->
            if (!resp.isSuccessful) throw java.io.IOException("The website answered with error ${resp.code}.")
            resp.body?.string() ?: ""
        }
    }

    /** Draws formatted text onto A4 pages. [text] can be a Spanned (HTML) or plain text. */
    suspend fun textToPdf(
        context: Context,
        text: CharSequence,
        baseName: String,
        textSizePt: Float = 11f,
        onProgress: (Float) -> Unit = {}
    ): PdfOpResult = withContext(Dispatchers.IO) {
        guard {
            if (text.isBlank()) return@guard PdfOpResult.Failure("There is no text to convert.")
            val pageW = 595
            val pageH = 842
            val margin = 40
            val contentW = pageW - 2 * margin
            val contentH = pageH - 2 * margin
            val paint = TextPaint(Paint.ANTI_ALIAS_FLAG).apply {
                color = Color.BLACK
                textSize = textSizePt
            }
            val layout = StaticLayout.Builder.obtain(text, 0, text.length, paint, contentW)
                .setAlignment(Layout.Alignment.ALIGN_NORMAL)
                .setLineSpacing(2f, 1.1f)
                .build()
            val pdf = PdfDocument()
            try {
                var line = 0
                var pageNo = 0
                val lineCount = layout.lineCount
                while (line < lineCount) {
                    val startTop = layout.getLineTop(line)
                    var end = line
                    while (end < lineCount && layout.getLineBottom(end) - startTop <= contentH) end++
                    if (end == line) end = line + 1
                    pageNo++
                    val page = pdf.startPage(PdfDocument.PageInfo.Builder(pageW, pageH, pageNo).create())
                    val canvas = page.canvas
                    canvas.save()
                    canvas.translate(margin.toFloat(), margin.toFloat())
                    canvas.clipRect(0f, 0f, contentW.toFloat(), contentH.toFloat())
                    canvas.translate(0f, -startTop.toFloat())
                    layout.draw(canvas)
                    canvas.restore()
                    pdf.finishPage(page)
                    line = end
                    onProgress(line.toFloat() / lineCount)
                }
                val dest = PdfToolsEngine.uniqueFile(PdfToolsEngine.documentsDir(context), baseName, "pdf")
                FileOutputStream(dest).use { pdf.writeTo(it) }
                PdfOpResult.Success(listOf(dest), listOf(max(pageNo, 1)))
            } finally {
                pdf.close()
            }
        }
    }

    suspend fun htmlToPdf(context: Context, html: String, baseName: String, onProgress: (Float) -> Unit = {}): PdfOpResult {
        val spanned = Html.fromHtml(html, Html.FROM_HTML_MODE_LEGACY)
        return textToPdf(context, spanned, baseName, 11f, onProgress)
    }

    // ------------------------------------------------------------------ PDF -> PPTX

    suspend fun pdfToPptx(
        context: Context,
        input: File,
        baseName: String,
        onProgress: (Float) -> Unit = {}
    ): PdfOpResult = withContext(Dispatchers.IO) {
        guard {
            var pfd: ParcelFileDescriptor? = null
            var renderer: PdfRenderer? = null
            val jpgs = ArrayList<ByteArray>()
            var aspect = 1.414f
            try {
                pfd = ParcelFileDescriptor.open(input, ParcelFileDescriptor.MODE_READ_ONLY)
                renderer = PdfRenderer(pfd)
                val total = renderer.pageCount
                if (total == 0) return@guard PdfOpResult.Failure("This PDF has no pages.")
                if (total > 150) return@guard PdfOpResult.Failure("Please use a PDF with at most 150 pages for PowerPoint export.")
                for (i in 0 until total) {
                    val page = renderer.openPage(i)
                    try {
                        if (i == 0) aspect = page.height.toFloat() / max(page.width, 1)
                        val scale = 1600f / max(page.width, page.height).coerceAtLeast(1)
                        val w = max(1, (page.width * scale).toInt())
                        val h = max(1, (page.height * scale).toInt())
                        val bmp = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
                        Canvas(bmp).drawColor(Color.WHITE)
                        page.render(bmp, null, null, PdfRenderer.Page.RENDER_MODE_FOR_DISPLAY)
                        val bos = ByteArrayOutputStream()
                        bmp.compress(Bitmap.CompressFormat.JPEG, 85, bos)
                        bmp.recycle()
                        jpgs.add(bos.toByteArray())
                    } finally {
                        page.close()
                    }
                    onProgress(0.8f * (i + 1f) / total)
                }
            } finally {
                try { renderer?.close() } catch (_: Throwable) {}
                try { pfd?.close() } catch (_: Throwable) {}
            }
            val cx: Long
            val cy: Long
            if (aspect <= 1f) {
                cx = 12192000L
                cy = (cx * aspect).toLong()
            } else {
                cy = 9144000L
                cx = (cy / aspect).toLong()
            }
            val dest = PdfToolsEngine.uniqueFile(PdfToolsEngine.documentsDir(context), baseName, "pptx")
            writePptx(dest, jpgs, cx, cy)
            onProgress(1f)
            PdfOpResult.Success(
                listOf(dest), listOf(jpgs.size), fileType = "PPTX",
                note = "Each PDF page is now one slide (picture slides)."
            )
        }
    }

    internal const val NS_A = "http://schemas.openxmlformats.org/drawingml/2006/main"
    internal const val NS_R = "http://schemas.openxmlformats.org/officeDocument/2006/relationships"
    internal const val NS_P = "http://schemas.openxmlformats.org/presentationml/2006/main"
    internal const val XML_HEAD = "<?xml version=\"1.0\" encoding=\"UTF-8\" standalone=\"yes\"?>\n"
    internal const val EMPTY_TREE =
        "<p:nvGrpSpPr><p:cNvPr id=\"1\" name=\"\"/><p:cNvGrpSpPr/><p:nvPr/></p:nvGrpSpPr>" +
            "<p:grpSpPr><a:xfrm><a:off x=\"0\" y=\"0\"/><a:ext cx=\"0\" cy=\"0\"/>" +
            "<a:chOff x=\"0\" y=\"0\"/><a:chExt cx=\"0\" cy=\"0\"/></a:xfrm></p:grpSpPr>"

    private fun writePptx(dest: File, jpgs: List<ByteArray>, cx: Long, cy: Long) {
        ZipOutputStream(FileOutputStream(dest)).use { zip ->
            fun put(name: String, content: String) {
                zip.putNextEntry(ZipEntry(name))
                zip.write(content.toByteArray(Charsets.UTF_8))
                zip.closeEntry()
            }
            val n = jpgs.size
            val ct = StringBuilder(XML_HEAD)
            ct.append("<Types xmlns=\"http://schemas.openxmlformats.org/package/2006/content-types\">")
            ct.append("<Default Extension=\"rels\" ContentType=\"application/vnd.openxmlformats-package.relationships+xml\"/>")
            ct.append("<Default Extension=\"xml\" ContentType=\"application/xml\"/>")
            ct.append("<Default Extension=\"jpg\" ContentType=\"image/jpeg\"/>")
            ct.append("<Override PartName=\"/ppt/presentation.xml\" ContentType=\"application/vnd.openxmlformats-officedocument.presentationml.presentation.main+xml\"/>")
            ct.append("<Override PartName=\"/ppt/slideMasters/slideMaster1.xml\" ContentType=\"application/vnd.openxmlformats-officedocument.presentationml.slideMaster+xml\"/>")
            ct.append("<Override PartName=\"/ppt/slideLayouts/slideLayout1.xml\" ContentType=\"application/vnd.openxmlformats-officedocument.presentationml.slideLayout+xml\"/>")
            ct.append("<Override PartName=\"/ppt/theme/theme1.xml\" ContentType=\"application/vnd.openxmlformats-officedocument.theme+xml\"/>")
            for (i in 1..n) {
                ct.append("<Override PartName=\"/ppt/slides/slide$i.xml\" ContentType=\"application/vnd.openxmlformats-officedocument.presentationml.slide+xml\"/>")
            }
            ct.append("</Types>")
            put("[Content_Types].xml", ct.toString())

            put(
                "_rels/.rels",
                XML_HEAD + "<Relationships xmlns=\"http://schemas.openxmlformats.org/package/2006/relationships\">" +
                    "<Relationship Id=\"rId1\" Type=\"$NS_R/officeDocument\" Target=\"ppt/presentation.xml\"/></Relationships>"
            )

            val pres = StringBuilder(XML_HEAD)
            pres.append("<p:presentation xmlns:a=\"$NS_A\" xmlns:r=\"$NS_R\" xmlns:p=\"$NS_P\">")
            pres.append("<p:sldMasterIdLst><p:sldMasterId id=\"2147483648\" r:id=\"rId1\"/></p:sldMasterIdLst>")
            pres.append("<p:sldIdLst>")
            for (i in 1..n) pres.append("<p:sldId id=\"${255 + i}\" r:id=\"rId${i + 1}\"/>")
            pres.append("</p:sldIdLst>")
            pres.append("<p:sldSz cx=\"$cx\" cy=\"$cy\"/><p:notesSz cx=\"6858000\" cy=\"9144000\"/></p:presentation>")
            put("ppt/presentation.xml", pres.toString())

            val presRels = StringBuilder(XML_HEAD)
            presRels.append("<Relationships xmlns=\"http://schemas.openxmlformats.org/package/2006/relationships\">")
            presRels.append("<Relationship Id=\"rId1\" Type=\"$NS_R/slideMaster\" Target=\"slideMasters/slideMaster1.xml\"/>")
            for (i in 1..n) presRels.append("<Relationship Id=\"rId${i + 1}\" Type=\"$NS_R/slide\" Target=\"slides/slide$i.xml\"/>")
            presRels.append("<Relationship Id=\"rId${n + 2}\" Type=\"$NS_R/theme\" Target=\"theme/theme1.xml\"/>")
            presRels.append("</Relationships>")
            put("ppt/_rels/presentation.xml.rels", presRels.toString())

            put(
                "ppt/slideMasters/slideMaster1.xml",
                XML_HEAD + "<p:sldMaster xmlns:a=\"$NS_A\" xmlns:r=\"$NS_R\" xmlns:p=\"$NS_P\"><p:cSld><p:spTree>$EMPTY_TREE</p:spTree></p:cSld>" +
                    "<p:clrMap bg1=\"lt1\" tx1=\"dk1\" bg2=\"lt2\" tx2=\"dk2\" accent1=\"accent1\" accent2=\"accent2\" accent3=\"accent3\" accent4=\"accent4\" accent5=\"accent5\" accent6=\"accent6\" hlink=\"hlink\" folHlink=\"folHlink\"/>" +
                    "<p:sldLayoutIdLst><p:sldLayoutId id=\"2147483649\" r:id=\"rId1\"/></p:sldLayoutIdLst></p:sldMaster>"
            )
            put(
                "ppt/slideMasters/_rels/slideMaster1.xml.rels",
                XML_HEAD + "<Relationships xmlns=\"http://schemas.openxmlformats.org/package/2006/relationships\">" +
                    "<Relationship Id=\"rId1\" Type=\"$NS_R/slideLayout\" Target=\"../slideLayouts/slideLayout1.xml\"/>" +
                    "<Relationship Id=\"rId2\" Type=\"$NS_R/theme\" Target=\"../theme/theme1.xml\"/></Relationships>"
            )
            put(
                "ppt/slideLayouts/slideLayout1.xml",
                XML_HEAD + "<p:sldLayout xmlns:a=\"$NS_A\" xmlns:r=\"$NS_R\" xmlns:p=\"$NS_P\" type=\"blank\" preserve=\"1\">" +
                    "<p:cSld name=\"Blank\"><p:spTree>$EMPTY_TREE</p:spTree></p:cSld><p:clrMapOvr><a:masterClrMapping/></p:clrMapOvr></p:sldLayout>"
            )
            put(
                "ppt/slideLayouts/_rels/slideLayout1.xml.rels",
                XML_HEAD + "<Relationships xmlns=\"http://schemas.openxmlformats.org/package/2006/relationships\">" +
                    "<Relationship Id=\"rId1\" Type=\"$NS_R/slideMaster\" Target=\"../slideMasters/slideMaster1.xml\"/></Relationships>"
            )
            put("ppt/theme/theme1.xml", themeXml())

            for (i in 1..n) {
                put(
                    "ppt/slides/slide$i.xml",
                    XML_HEAD + "<p:sld xmlns:a=\"$NS_A\" xmlns:r=\"$NS_R\" xmlns:p=\"$NS_P\"><p:cSld><p:spTree>$EMPTY_TREE" +
                        "<p:pic><p:nvPicPr><p:cNvPr id=\"2\" name=\"Page $i\"/><p:cNvPicPr><a:picLocks noChangeAspect=\"1\"/></p:cNvPicPr><p:nvPr/></p:nvPicPr>" +
                        "<p:blipFill><a:blip r:embed=\"rId2\"/><a:stretch><a:fillRect/></a:stretch></p:blipFill>" +
                        "<p:spPr><a:xfrm><a:off x=\"0\" y=\"0\"/><a:ext cx=\"$cx\" cy=\"$cy\"/></a:xfrm><a:prstGeom prst=\"rect\"><a:avLst/></a:prstGeom></p:spPr></p:pic>" +
                        "</p:spTree></p:cSld><p:clrMapOvr><a:masterClrMapping/></p:clrMapOvr></p:sld>"
                )
                put(
                    "ppt/slides/_rels/slide$i.xml.rels",
                    XML_HEAD + "<Relationships xmlns=\"http://schemas.openxmlformats.org/package/2006/relationships\">" +
                        "<Relationship Id=\"rId1\" Type=\"$NS_R/slideLayout\" Target=\"../slideLayouts/slideLayout1.xml\"/>" +
                        "<Relationship Id=\"rId2\" Type=\"$NS_R/image\" Target=\"../media/image$i.jpg\"/></Relationships>"
                )
                zip.putNextEntry(ZipEntry("ppt/media/image$i.jpg"))
                zip.write(jpgs[i - 1])
                zip.closeEntry()
            }
        }
    }

    internal fun themeXml(): String {
        val fill = "<a:solidFill><a:schemeClr val=\"phClr\"/></a:solidFill>"
        val ln = { w: Int -> "<a:ln w=\"$w\">$fill</a:ln>" }
        val eff = "<a:effectStyle><a:effectLst/></a:effectStyle>"
        return XML_HEAD + "<a:theme xmlns:a=\"$NS_A\" name=\"Office Theme\"><a:themeElements>" +
            "<a:clrScheme name=\"Office\"><a:dk1><a:sysClr val=\"windowText\" lastClr=\"000000\"/></a:dk1>" +
            "<a:lt1><a:sysClr val=\"window\" lastClr=\"FFFFFF\"/></a:lt1>" +
            "<a:dk2><a:srgbClr val=\"1F497D\"/></a:dk2><a:lt2><a:srgbClr val=\"EEECE1\"/></a:lt2>" +
            "<a:accent1><a:srgbClr val=\"4F81BD\"/></a:accent1><a:accent2><a:srgbClr val=\"C0504D\"/></a:accent2>" +
            "<a:accent3><a:srgbClr val=\"9BBB59\"/></a:accent3><a:accent4><a:srgbClr val=\"8064A2\"/></a:accent4>" +
            "<a:accent5><a:srgbClr val=\"4BACC6\"/></a:accent5><a:accent6><a:srgbClr val=\"F79646\"/></a:accent6>" +
            "<a:hlink><a:srgbClr val=\"0000FF\"/></a:hlink><a:folHlink><a:srgbClr val=\"800080\"/></a:folHlink></a:clrScheme>" +
            "<a:fontScheme name=\"Office\"><a:majorFont><a:latin typeface=\"Calibri\"/><a:ea typeface=\"\"/><a:cs typeface=\"\"/></a:majorFont>" +
            "<a:minorFont><a:latin typeface=\"Calibri\"/><a:ea typeface=\"\"/><a:cs typeface=\"\"/></a:minorFont></a:fontScheme>" +
            "<a:fmtScheme name=\"Office\"><a:fillStyleLst>$fill$fill$fill</a:fillStyleLst>" +
            "<a:lnStyleLst>${ln(9525)}${ln(25400)}${ln(38100)}</a:lnStyleLst>" +
            "<a:effectStyleLst>$eff$eff$eff</a:effectStyleLst>" +
            "<a:bgFillStyleLst>$fill$fill$fill</a:bgFillStyleLst></a:fmtScheme></a:themeElements></a:theme>"
    }

    // ------------------------------------------------------------------ PPTX -> PDF

    /** Simplified PowerPoint renderer: text boxes and pictures are drawn on each slide. */
    suspend fun pptxToPdf(
        context: Context,
        input: File,
        baseName: String,
        onProgress: (Float) -> Unit = {}
    ): PdfOpResult = withContext(Dispatchers.IO) {
        guard {
            initBox(context)
            val zip = try {
                ZipFile(input)
            } catch (t: Throwable) {
                return@guard PdfOpResult.Failure("This is not a valid .pptx file. (Old .ppt files are not supported.)")
            }
            zip.use { z ->
                val slideNames = z.entries().toList()
                    .map { it.name }
                    .filter { Regex("ppt/slides/slide\\d+\\.xml").matches(it) }
                    .sortedBy { Regex("\\d+").find(it.substringAfterLast('/'))?.value?.toInt() ?: 0 }
                if (slideNames.isEmpty()) return@guard PdfOpResult.Failure("No slides were found in this file.")

                // slide size
                var slideCx = 9144000.0
                var slideCy = 5143500.0
                z.getEntry("ppt/presentation.xml")?.let { e ->
                    val doc = parseXml(z.getInputStream(e).readBytes())
                    val sz = doc.getElementsByTagName("p:sldSz")
                    if (sz.length > 0) {
                        val el = sz.item(0) as Element
                        slideCx = el.getAttribute("cx").toDoubleOrNull() ?: slideCx
                        slideCy = el.getAttribute("cy").toDoubleOrNull() ?: slideCy
                    }
                }
                val pxW = 1280
                val pxH = max(1, (pxW * slideCy / slideCx).toInt())
                val ptW = 842
                val ptH = max(1, (ptW * slideCy / slideCx).toInt())
                val out = PDDocument()
                try {
                    slideNames.forEachIndexed { idx, name ->
                        val bmp = Bitmap.createBitmap(pxW, pxH, Bitmap.Config.ARGB_8888)
                        val canvas = Canvas(bmp)
                        canvas.drawColor(Color.WHITE)
                        val xml = parseXml(z.getInputStream(z.getEntry(name)).readBytes())
                        val rels = HashMap<String, String>()
                        val relName = "ppt/slides/_rels/${name.substringAfterLast('/')}.rels"
                        z.getEntry(relName)?.let { re ->
                            val rd = parseXml(z.getInputStream(re).readBytes())
                            val list = rd.getElementsByTagName("Relationship")
                            for (k in 0 until list.length) {
                                val el = list.item(k) as Element
                                rels[el.getAttribute("Id")] = el.getAttribute("Target")
                            }
                        }
                        drawSlide(z, xml, rels, canvas, slideCx, slideCy, pxW.toFloat(), pxH.toFloat())
                        addBitmapPage(out, bmp, fitA4 = false, pageW = ptW.toFloat(), pageH = ptH.toFloat())
                        bmp.recycle()
                        onProgress((idx + 1f) / slideNames.size)
                    }
                    val dest = PdfToolsEngine.uniqueFile(PdfToolsEngine.documentsDir(context), baseName, "pdf")
                    out.save(dest)
                    PdfOpResult.Success(
                        listOf(dest), listOf(slideNames.size),
                        note = "Text and pictures were converted. Charts, SmartArt and animations are not included."
                    )
                } finally {
                    try { out.close() } catch (_: Throwable) {}
                }
            }
        }
    }

    private fun parseXml(bytes: ByteArray): org.w3c.dom.Document {
        val f = DocumentBuilderFactory.newInstance()
        f.isNamespaceAware = false
        return f.newDocumentBuilder().parse(bytes.inputStream())
    }

    private fun drawSlide(
        z: ZipFile,
        xml: org.w3c.dom.Document,
        rels: Map<String, String>,
        canvas: Canvas,
        slideCx: Double,
        slideCy: Double,
        pxW: Float,
        pxH: Float
    ) {
        val sx = pxW / slideCx.toFloat()
        val sy = pxH / slideCy.toFloat()
        fun rectOf(shape: Element, fallback: RectF): RectF {
            val offs = shape.getElementsByTagName("a:off")
            val exts = shape.getElementsByTagName("a:ext")
            if (offs.length == 0 || exts.length == 0) return fallback
            val o = offs.item(0) as Element
            val e = exts.item(0) as Element
            val x = o.getAttribute("x").toFloatOrNull() ?: return fallback
            val y = o.getAttribute("y").toFloatOrNull() ?: return fallback
            val w = e.getAttribute("cx").toFloatOrNull() ?: return fallback
            val h = e.getAttribute("cy").toFloatOrNull() ?: return fallback
            return RectF(x * sx, y * sy, (x + w) * sx, (y + h) * sy)
        }

        // pictures
        val pics = xml.getElementsByTagName("p:pic")
        for (k in 0 until pics.length) {
            val pic = pics.item(k) as Element
            val blip = pic.getElementsByTagName("a:blip")
            if (blip.length == 0) continue
            val rid = (blip.item(0) as Element).getAttribute("r:embed")
            val target = rels[rid] ?: continue
            val path = "ppt/" + target.removePrefix("../")
            val entry = z.getEntry(path) ?: continue
            val bytes = try { z.getInputStream(entry).readBytes() } catch (_: Throwable) { continue }
            val img = try { BitmapFactory.decodeByteArray(bytes, 0, bytes.size) } catch (_: Throwable) { null } ?: continue
            val r = rectOf(pic, RectF(pxW * 0.1f, pxH * 0.2f, pxW * 0.9f, pxH * 0.9f))
            canvas.drawBitmap(img, null, r, Paint(Paint.FILTER_BITMAP_FLAG))
            img.recycle()
        }

        // text shapes
        val shapes = xml.getElementsByTagName("p:sp")
        var bodyIndex = 0
        for (k in 0 until shapes.length) {
            val sp = shapes.item(k) as Element
            val paras = sp.getElementsByTagName("a:p")
            val sbText = StringBuilder()
            var sizePt = 0f
            var bold = false
            for (pi in 0 until paras.length) {
                val p = paras.item(pi) as Element
                val runs = p.getElementsByTagName("a:t")
                val line = StringBuilder()
                for (ri in 0 until runs.length) line.append(runs.item(ri).textContent)
                val rpr = p.getElementsByTagName("a:rPr")
                if (rpr.length > 0 && sizePt == 0f) {
                    val el = rpr.item(0) as Element
                    sizePt = (el.getAttribute("sz").toFloatOrNull() ?: 0f) / 100f
                    bold = el.getAttribute("b") == "1"
                }
                if (line.isNotEmpty() || pi < paras.length - 1) sbText.append(line).append('\n')
            }
            val text = sbText.toString().trim()
            if (text.isEmpty()) continue
            val phs = sp.getElementsByTagName("p:ph")
            val phType = if (phs.length > 0) (phs.item(0) as Element).getAttribute("type") else ""
            val isTitle = phType == "title" || phType == "ctrTitle"
            val fallback = if (isTitle) {
                RectF(pxW * 0.07f, pxH * 0.06f, pxW * 0.93f, pxH * 0.25f)
            } else {
                val top = pxH * (0.28f + 0.0f * bodyIndex)
                bodyIndex++
                RectF(pxW * 0.07f, top, pxW * 0.93f, pxH * 0.93f)
            }
            val r = rectOf(sp, fallback)
            val pt = if (sizePt > 0f) sizePt else if (isTitle) 36f else 20f
            val px = pt * 12700f * sx
            val paint = TextPaint(Paint.ANTI_ALIAS_FLAG).apply {
                color = Color.BLACK
                textSize = px.coerceIn(8f, 160f)
                isFakeBoldText = bold || isTitle
            }
            val w = max(20, r.width().toInt())
            val layout = StaticLayout.Builder.obtain(text, 0, text.length, paint, w)
                .setAlignment(Layout.Alignment.ALIGN_NORMAL)
                .build()
            canvas.save()
            canvas.translate(r.left, r.top)
            canvas.clipRect(0f, 0f, r.width(), max(r.height(), 40f))
            layout.draw(canvas)
            canvas.restore()
        }
    }
}

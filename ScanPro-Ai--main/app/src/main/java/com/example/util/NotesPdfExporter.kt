package com.example.util

import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.RectF
import android.graphics.Typeface
import android.graphics.pdf.PdfDocument
import android.text.Layout
import android.text.SpannableStringBuilder
import android.text.Spanned
import android.text.StaticLayout
import android.text.TextPaint
import android.text.TextUtils
import android.text.style.StyleSpan
import java.io.File
import java.io.FileOutputStream

/**
 * Draws the notes as a real vector PDF: cover page, watermark on every page and a footer with
 * the app name (left), page number (centre) and developer name (right).
 */
object NotesPdfExporter {

    private const val PW = 595
    private const val PH = 842
    private const val MX = 46f
    private const val TOP = 56f
    private const val FOOTER_H = 54f

    private class Flow(
        val pdf: PdfDocument,
        val doc: NotesDoc,
        val style: NotesStyle,
        val regular: Typeface,
        val bold: Typeface
    ) {
        var page: PdfDocument.Page? = null
        var canvas: Canvas? = null
        var y: Float = TOP
        var sheet: Int = 0
        var contentPage: Int = 0
        val limit: Float get() = PH - FOOTER_H
    }

    private class BS(
        val size: Float,
        val bold: Boolean,
        val color: Int,
        val before: Float,
        val after: Float,
        val indent: Float
    )

    private fun styleFor(type: NoteBlockType, scale: Float, accent: Int): BS = when (type) {
        NoteBlockType.H1 -> BS(20f * scale, true, accent, 16f, 6f, 0f)
        NoteBlockType.H2 -> BS(15.5f * scale, true, accent, 12f, 4f, 0f)
        NoteBlockType.H3 -> BS(12.5f * scale, true, 0xFF111827.toInt(), 8f, 3f, 0f)
        NoteBlockType.PARAGRAPH -> BS(11.5f * scale, false, 0xFF1F2937.toInt(), 0f, 7f, 0f)
        NoteBlockType.BULLET -> BS(11.5f * scale, false, 0xFF1F2937.toInt(), 0f, 4f, 16f)
        NoteBlockType.NUMBERED -> BS(11.5f * scale, false, 0xFF1F2937.toInt(), 0f, 4f, 22f)
        NoteBlockType.CALLOUT -> BS(11.5f * scale, false, 0xFF111827.toInt(), 6f, 10f, 14f)
    }

    private fun typefaces(font: NotesFont): Pair<Typeface, Typeface> {
        val base = when (font) {
            NotesFont.SANS -> Typeface.SANS_SERIF
            NotesFont.SERIF -> Typeface.SERIF
            NotesFont.MONO -> Typeface.MONOSPACE
        }
        return Pair(base, Typeface.create(base, Typeface.BOLD))
    }

    fun export(doc: NotesDoc, style: NotesStyle, out: File): File {
        val (regular, bold) = typefaces(style.font)
        val pdf = PdfDocument()
        try {
            val f = Flow(pdf, doc, style, regular, bold)
            startPage(f, cover = true)
            drawCover(f)
            startPage(f, cover = false)
            doc.blocks.forEach { drawBlock(f, it) }
            finishPage(f)
            FileOutputStream(out).use { pdf.writeTo(it) }
        } finally {
            pdf.close()
        }
        return out
    }

    // ------------------------------------------------------------------ pages

    private fun finishPage(f: Flow) {
        f.page?.let { f.pdf.finishPage(it) }
        f.page = null
        f.canvas = null
    }

    private fun startPage(f: Flow, cover: Boolean) {
        finishPage(f)
        f.sheet++
        if (!cover) f.contentPage++
        val page = f.pdf.startPage(PdfDocument.PageInfo.Builder(PW, PH, f.sheet).create())
        f.page = page
        f.canvas = page.canvas
        f.y = TOP
        if (cover) drawCoverBand(f)
        drawWatermark(f)
        drawFooter(f, cover)
    }

    private fun drawCoverBand(f: Flow) {
        val c = f.canvas ?: return
        val p = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = f.style.accent }
        c.drawRect(0f, 0f, PW.toFloat(), 330f, p)
    }

    private fun drawWatermark(f: Flow) {
        val c = f.canvas ?: return
        val p = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.argb(34, 96, 108, 130)
            textSize = 96f
            textAlign = Paint.Align.CENTER
            typeface = f.bold
        }
        c.save()
        c.rotate(-38f, PW / 2f, PH / 2f)
        c.drawText(NotesBranding.APP_NAME, PW / 2f, PH / 2f + 30f, p)
        c.restore()
    }

    private fun drawFooter(f: Flow, cover: Boolean) {
        val c = f.canvas ?: return
        val line = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = 0xFFD1D5DB.toInt()
            strokeWidth = 0.7f
        }
        val ink = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = 0xFF6B7280.toInt()
            textSize = 9f
            typeface = f.regular
        }
        val baseline = PH - 24f
        c.drawLine(MX, PH - 40f, PW - MX, PH - 40f, line)
        ink.textAlign = Paint.Align.LEFT
        c.drawText(NotesBranding.APP_NAME, MX, baseline, ink)
        ink.textAlign = Paint.Align.RIGHT
        c.drawText(NotesBranding.DEVELOPER, PW - MX, baseline, ink)
        if (!cover) {
            ink.textAlign = Paint.Align.CENTER
            c.drawText("Page ${f.contentPage}", PW / 2f, baseline, ink)
        }
    }

    // ------------------------------------------------------------------ text helpers

    private fun spanned(text: String): SpannableStringBuilder {
        val sb = SpannableStringBuilder()
        NotesParser.boldSegments(text).forEach { (piece, isBold) ->
            val start = sb.length
            sb.append(piece)
            if (isBold) sb.setSpan(StyleSpan(Typeface.BOLD), start, sb.length, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE)
        }
        return sb
    }

    private fun layoutOf(
        text: CharSequence,
        paint: TextPaint,
        width: Int,
        maxLines: Int = 0
    ): StaticLayout {
        val b = StaticLayout.Builder.obtain(text, 0, text.length, paint, width.coerceAtLeast(40))
            .setAlignment(Layout.Alignment.ALIGN_NORMAL)
            .setLineSpacing(1.5f, 1.14f)
            .setIncludePad(false)
        if (maxLines > 0) {
            b.setMaxLines(maxLines)
            b.setEllipsize(TextUtils.TruncateAt.END)
        }
        return b.build()
    }

    private fun drawLayout(c: Canvas, layout: StaticLayout, x: Float, y: Float) {
        c.save()
        c.translate(x, y)
        layout.draw(c)
        c.restore()
    }

    // ------------------------------------------------------------------ cover

    private fun drawCover(f: Flow) {
        val c = f.canvas ?: return
        val cw = (PW - 2 * MX).toInt()
        val white = TextPaint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.WHITE; typeface = f.bold }

        white.textSize = 11f
        c.drawText("LECTURE NOTES", MX, 64f, white)

        white.textSize = 30f
        val topic = layoutOf(NotesParser.plain(f.doc.cover.topic), white, cw, 4)
        drawLayout(c, topic, MX, 90f)

        var y = 372f
        val label = TextPaint(Paint.ANTI_ALIAS_FLAG).apply {
            color = 0xFF6B7280.toInt()
            typeface = f.bold
            textSize = 9.5f
            letterSpacing = 0.12f
        }
        val dark = TextPaint(Paint.ANTI_ALIAS_FLAG).apply { color = 0xFF111827.toInt(); typeface = f.bold }

        c.drawText("CHANNEL", MX, y, label)
        y += 8f
        dark.textSize = 23f
        val channel = layoutOf(f.doc.cover.channel, dark, cw, 2)
        drawLayout(c, channel, MX, y)
        y += channel.height + 22f

        c.drawText("VIDEO", MX, y, label)
        y += 8f
        dark.textSize = 14f
        val title = layoutOf(f.doc.cover.videoTitle, dark, cw, 3)
        drawLayout(c, title, MX, y)
        y += title.height + 22f

        c.drawText("LINK", MX, y, label)
        y += 8f
        val link = TextPaint(Paint.ANTI_ALIAS_FLAG).apply {
            color = f.style.accent
            typeface = f.regular
            textSize = 10.5f
        }
        val linkLayout = layoutOf(f.doc.cover.url, link, cw, 2)
        drawLayout(c, linkLayout, MX, y)
        y += linkLayout.height + 22f

        val meta = TextPaint(Paint.ANTI_ALIAS_FLAG).apply {
            color = 0xFF374151.toInt()
            typeface = f.regular
            textSize = 11f
        }
        c.drawText("Language: ${f.doc.cover.language}     Date: ${f.doc.cover.dateText}", MX, y + 10f, meta)

        val foot = TextPaint(Paint.ANTI_ALIAS_FLAG).apply {
            color = 0xFF6B7280.toInt()
            typeface = f.regular
            textSize = 10f
            textAlign = Paint.Align.CENTER
        }
        c.drawText("Notes created with ${NotesBranding.APP_NAME}", PW / 2f, PH - 96f, foot)
    }

    // ------------------------------------------------------------------ content

    private fun drawBlock(f: Flow, block: NoteBlock) {
        val b = styleFor(block.type, f.style.scale, f.style.accent)
        val rtl = f.doc.rtl
        val contentW = PW - 2 * MX
        val isCallout = block.type == NoteBlockType.CALLOUT
        val textW = (contentW - b.indent - (if (isCallout) 8f else 0f)).toInt()
        val paint = TextPaint(Paint.ANTI_ALIAS_FLAG).apply {
            color = b.color
            textSize = b.size
            typeface = if (b.bold) f.bold else f.regular
        }
        val layout = layoutOf(spanned(block.text), paint, textW)
        val isHeading = block.type == NoteBlockType.H1 ||
            block.type == NoteBlockType.H2 ||
            block.type == NoteBlockType.H3

        if (f.y > TOP + 1f) f.y += b.before
        if (isHeading && f.y > TOP + 1f && f.limit - f.y < minOf(layout.height + 60f, 140f)) {
            startPage(f, cover = false)
        }

        // text starts to the right of the bullet (left of it for right-to-left languages)
        val textX = if (rtl) MX else MX + b.indent
        var line = 0
        val lineCount = layout.lineCount
        while (line < lineCount) {
            val avail = f.limit - f.y
            val top = layout.getLineTop(line)
            var end = line
            while (end < lineCount && layout.getLineBottom(end) - top <= avail) end++
            if (end == line) {
                if (f.y > TOP + 1f) {
                    startPage(f, cover = false)
                    continue
                }
                end = line + 1
            }
            val c = f.canvas ?: return
            val fragH = (layout.getLineBottom(end - 1) - top).toFloat()

            if (isCallout) {
                val bg = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                    color = Color.argb(30, Color.red(f.style.accent), Color.green(f.style.accent), Color.blue(f.style.accent))
                }
                val bar = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = f.style.accent }
                c.drawRoundRect(RectF(MX, f.y - 4f, PW - MX, f.y + fragH + 4f), 5f, 5f, bg)
                if (rtl) c.drawRect(PW - MX - 3.5f, f.y - 4f, PW - MX, f.y + fragH + 4f, bar)
                else c.drawRect(MX, f.y - 4f, MX + 3.5f, f.y + fragH + 4f, bar)
            }

            val drawX = if (isCallout && !rtl) MX + b.indent else textX
            c.save()
            c.clipRect(drawX, f.y, drawX + textW, f.y + fragH)
            c.translate(drawX, f.y - top)
            layout.draw(c)
            c.restore()

            if (line == 0 && (block.type == NoteBlockType.BULLET || block.type == NoteBlockType.NUMBERED)) {
                val mark = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                    color = f.style.accent
                    textSize = b.size
                    typeface = f.bold
                    textAlign = if (rtl) Paint.Align.RIGHT else Paint.Align.LEFT
                }
                val glyph = if (block.type == NoteBlockType.BULLET) "\u2022" else "${block.number}."
                val baseY = f.y + layout.getLineBaseline(0) - top
                c.drawText(glyph, if (rtl) PW - MX else MX, baseY, mark)
            }

            f.y += fragH
            line = end
            if (line < lineCount) startPage(f, cover = false)
        }
        f.y += b.after
    }
}

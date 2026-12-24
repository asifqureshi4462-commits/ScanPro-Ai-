package com.example.util

import java.io.File
import java.io.FileOutputStream
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream
import kotlin.math.ceil
import kotlin.math.roundToInt

/** Word (.docx) and PowerPoint (.pptx) writers for lecture notes. Pure Java/Kotlin, no Android classes. */
object NotesOfficeExporter {

    private fun esc(s: String): String = s
        .replace("&", "&amp;")
        .replace("<", "&lt;")
        .replace(">", "&gt;")
        .replace("\"", "&quot;")
        .filter { it.code >= 32 || it == '\n' || it == '\t' }

    private fun hex(argb: Int): String = String.format("%06X", argb and 0xFFFFFF)

    private fun tint(argb: Int, amount: Float): Int {
        val r = (argb shr 16) and 0xFF
        val g = (argb shr 8) and 0xFF
        val b = argb and 0xFF
        fun mix(c: Int) = (c + (255 - c) * amount).roundToInt().coerceIn(0, 255)
        return (mix(r) shl 16) or (mix(g) shl 8) or mix(b)
    }

    private fun fontName(font: NotesFont): String = when (font) {
        NotesFont.SANS -> "Calibri"
        NotesFont.SERIF -> "Times New Roman"
        NotesFont.MONO -> "Courier New"
    }

    // =====================================================================================
    // DOCX
    // =====================================================================================

    private const val W_NS = "http://schemas.openxmlformats.org/wordprocessingml/2006/main"
    private const val R_NS = "http://schemas.openxmlformats.org/officeDocument/2006/relationships"
    private const val TEXT_W = 9638 // A4 width 11906 minus 2 x 1134 margins (twips)

    private fun wRun(
        text: String,
        bold: Boolean,
        rtl: Boolean,
        color: String? = null,
        halfPts: Int? = null,
        fontNameValue: String? = null
    ): String {
        val sb = StringBuilder("<w:r><w:rPr>")
        if (fontNameValue != null) {
            sb.append("<w:rFonts w:ascii=\"").append(fontNameValue).append("\" w:hAnsi=\"").append(fontNameValue)
                .append("\" w:cs=\"").append(fontNameValue).append("\"/>")
        }
        if (bold) sb.append("<w:b/><w:bCs/>")
        if (color != null) sb.append("<w:color w:val=\"").append(color).append("\"/>")
        if (halfPts != null) sb.append("<w:sz w:val=\"$halfPts\"/><w:szCs w:val=\"$halfPts\"/>")
        if (rtl) sb.append("<w:rtl/>")
        sb.append("</w:rPr><w:t xml:space=\"preserve\">").append(esc(text)).append("</w:t></w:r>")
        return sb.toString()
    }

    private fun wRuns(text: String, rtl: Boolean, forceBold: Boolean = false): String {
        val sb = StringBuilder()
        NotesParser.boldSegments(text).forEach { (piece, bold) -> sb.append(wRun(piece, bold || forceBold, rtl)) }
        return sb.toString()
    }

    private fun wPara(style: String?, rtl: Boolean, inner: String, extraPPr: String = "", jc: String? = null): String {
        val sb = StringBuilder("<w:p><w:pPr>")
        if (style != null) sb.append("<w:pStyle w:val=\"").append(style).append("\"/>")
        sb.append(extraPPr)
        if (rtl) sb.append("<w:bidi/>")
        if (jc != null) sb.append("<w:jc w:val=\"").append(jc).append("\"/>")
        sb.append("</w:pPr>").append(inner).append("</w:p>")
        return sb.toString()
    }

    fun exportDocx(doc: NotesDoc, style: NotesStyle, out: File): File {
        val rtl = doc.rtl
        val accent = hex(style.accent)
        val light = hex(tint(style.accent, 0.90f))
        val font = fontName(style.font)
        val borderSide = if (rtl) "right" else "left"
        val body = (11.5f * style.scale * 2f).roundToInt().coerceIn(16, 64)
        val h1 = (20f * style.scale * 2f).roundToInt()
        val h2 = (15.5f * style.scale * 2f).roundToInt()
        val h3 = (12.5f * style.scale * 2f).roundToInt()

        val d = StringBuilder()
        d.append(NotesOfficeXml.XML_HEAD)
        d.append("<w:document xmlns:w=\"$W_NS\" xmlns:r=\"$R_NS\"><w:body>")

        // ---- cover page
        d.append(wPara(null, false, wRun("LECTURE NOTES", true, false, "6B7280", 20), "<w:spacing w:before=\"1200\" w:after=\"120\"/>"))
        d.append(wPara("Title", rtl, wRun(NotesParser.plain(doc.cover.topic), true, rtl, accent, 64)))
        d.append(wPara(null, false, wRun("CHANNEL", true, false, "6B7280", 18), "<w:spacing w:before=\"720\" w:after=\"40\"/>"))
        d.append(wPara(null, rtl, wRun(doc.cover.channel, true, rtl, "111827", 46)))
        d.append(wPara(null, false, wRun("VIDEO", true, false, "6B7280", 18), "<w:spacing w:before=\"360\" w:after=\"40\"/>"))
        d.append(wPara(null, rtl, wRun(doc.cover.videoTitle, true, rtl, "111827", 28)))
        d.append(wPara(null, false, wRun("LINK", true, false, "6B7280", 18), "<w:spacing w:before=\"360\" w:after=\"40\"/>"))
        d.append(wPara(null, false, wRun(doc.cover.url, false, false, accent, 21)))
        d.append(
            wPara(
                null, false,
                wRun("Language: ${doc.cover.language}     Date: ${doc.cover.dateText}", false, false, "374151", 22),
                "<w:spacing w:before=\"360\" w:after=\"0\"/>"
            )
        )
        // section break after the cover (cover has its own footer without a page number)
        d.append(
            "<w:p><w:pPr><w:spacing w:before=\"1600\" w:after=\"0\"/><w:jc w:val=\"center\"/><w:rPr><w:color w:val=\"6B7280\"/><w:sz w:val=\"20\"/></w:rPr>" +
                "<w:sectPr><w:headerReference w:type=\"default\" r:id=\"rIdH1\"/><w:footerReference w:type=\"default\" r:id=\"rIdF1\"/>" +
                "<w:pgSz w:w=\"11906\" w:h=\"16838\"/><w:pgMar w:top=\"1134\" w:right=\"1134\" w:bottom=\"1134\" w:left=\"1134\" w:header=\"567\" w:footer=\"567\" w:gutter=\"0\"/></w:sectPr></w:pPr>" +
                wRun("Notes created with ${NotesBranding.APP_NAME}", false, false, "6B7280", 20) + "</w:p>"
        )

        // ---- content
        doc.blocks.forEach { b ->
            when (b.type) {
                NoteBlockType.H1 -> d.append(wPara("Heading1", rtl, wRuns(b.text, rtl, true)))
                NoteBlockType.H2 -> d.append(wPara("Heading2", rtl, wRuns(b.text, rtl, true)))
                NoteBlockType.H3 -> d.append(wPara("Heading3", rtl, wRuns(b.text, rtl, true)))
                NoteBlockType.PARAGRAPH -> d.append(wPara(null, rtl, wRuns(b.text, rtl)))
                NoteBlockType.CALLOUT -> d.append(wPara("Callout", rtl, wRuns(b.text, rtl)))
                NoteBlockType.BULLET, NoteBlockType.NUMBERED -> {
                    val mark = if (b.type == NoteBlockType.BULLET) "\u2022" else "${b.number}."
                    val inner = wRun(mark, true, false, accent) + "<w:r><w:tab/></w:r>" + wRuns(b.text, rtl)
                    d.append(
                        wPara(
                            null, rtl, inner,
                            "<w:tabs><w:tab w:val=\"left\" w:pos=\"420\"/></w:tabs><w:spacing w:after=\"60\"/><w:ind w:left=\"420\" w:hanging=\"420\"/>"
                        )
                    )
                }
            }
        }
        d.append(
            "<w:sectPr><w:headerReference w:type=\"default\" r:id=\"rIdH1\"/><w:footerReference w:type=\"default\" r:id=\"rIdF2\"/>" +
                "<w:pgSz w:w=\"11906\" w:h=\"16838\"/><w:pgMar w:top=\"1134\" w:right=\"1134\" w:bottom=\"1134\" w:left=\"1134\" w:header=\"567\" w:footer=\"567\" w:gutter=\"0\"/>" +
                "<w:pgNumType w:start=\"1\"/></w:sectPr>"
        )
        d.append("</w:body></w:document>")

        val styles = NotesOfficeXml.XML_HEAD +
            "<w:styles xmlns:w=\"$W_NS\"><w:docDefaults><w:rPrDefault><w:rPr>" +
            "<w:rFonts w:ascii=\"$font\" w:hAnsi=\"$font\" w:eastAsia=\"$font\" w:cs=\"$font\"/>" +
            "<w:sz w:val=\"$body\"/><w:szCs w:val=\"$body\"/><w:lang w:val=\"en-US\" w:bidi=\"ar-SA\"/></w:rPr></w:rPrDefault>" +
            "<w:pPrDefault><w:pPr><w:spacing w:after=\"120\" w:line=\"276\" w:lineRule=\"auto\"/></w:pPr></w:pPrDefault></w:docDefaults>" +
            "<w:style w:type=\"paragraph\" w:default=\"1\" w:styleId=\"Normal\"><w:name w:val=\"Normal\"/><w:qFormat/></w:style>" +
            "<w:style w:type=\"paragraph\" w:styleId=\"Title\"><w:name w:val=\"Title\"/><w:basedOn w:val=\"Normal\"/><w:qFormat/>" +
            "<w:pPr><w:spacing w:before=\"0\" w:after=\"240\"/></w:pPr></w:style>" +
            heading("Heading1", "heading 1", 0, 320, 120, h1, accent) +
            heading("Heading2", "heading 2", 1, 240, 80, h2, accent) +
            heading("Heading3", "heading 3", 2, 160, 60, h3, "111827") +
            "<w:style w:type=\"paragraph\" w:customStyle=\"1\" w:styleId=\"Callout\"><w:name w:val=\"Callout\"/><w:basedOn w:val=\"Normal\"/><w:qFormat/>" +
            "<w:pPr><w:pBdr><w:$borderSide w:val=\"single\" w:sz=\"24\" w:space=\"8\" w:color=\"$accent\"/></w:pBdr>" +
            "<w:shd w:val=\"clear\" w:color=\"auto\" w:fill=\"$light\"/><w:spacing w:before=\"120\" w:after=\"160\"/><w:ind w:left=\"200\" w:right=\"120\"/></w:pPr></w:style>" +
            "<w:style w:type=\"paragraph\" w:styleId=\"Header\"><w:name w:val=\"header\"/><w:basedOn w:val=\"Normal\"/></w:style>" +
            "<w:style w:type=\"paragraph\" w:styleId=\"Footer\"><w:name w:val=\"footer\"/><w:basedOn w:val=\"Normal\"/></w:style>" +
            "</w:styles>"

        val footerCover = footerXml(showPage = false)
        val footerContent = footerXml(showPage = true)

        ZipOutputStream(FileOutputStream(out)).use { zip ->
            fun put(name: String, content: String) {
                zip.putNextEntry(ZipEntry(name))
                zip.write(content.toByteArray(Charsets.UTF_8))
                zip.closeEntry()
            }
            put(
                "[Content_Types].xml",
                NotesOfficeXml.XML_HEAD + "<Types xmlns=\"http://schemas.openxmlformats.org/package/2006/content-types\">" +
                    "<Default Extension=\"rels\" ContentType=\"application/vnd.openxmlformats-package.relationships+xml\"/>" +
                    "<Default Extension=\"xml\" ContentType=\"application/xml\"/>" +
                    "<Override PartName=\"/word/document.xml\" ContentType=\"application/vnd.openxmlformats-officedocument.wordprocessingml.document.main+xml\"/>" +
                    "<Override PartName=\"/word/styles.xml\" ContentType=\"application/vnd.openxmlformats-officedocument.wordprocessingml.styles+xml\"/>" +
                    "<Override PartName=\"/word/header1.xml\" ContentType=\"application/vnd.openxmlformats-officedocument.wordprocessingml.header+xml\"/>" +
                    "<Override PartName=\"/word/footer1.xml\" ContentType=\"application/vnd.openxmlformats-officedocument.wordprocessingml.footer+xml\"/>" +
                    "<Override PartName=\"/word/footer2.xml\" ContentType=\"application/vnd.openxmlformats-officedocument.wordprocessingml.footer+xml\"/>" +
                    "</Types>"
            )
            put(
                "_rels/.rels",
                NotesOfficeXml.XML_HEAD + "<Relationships xmlns=\"http://schemas.openxmlformats.org/package/2006/relationships\">" +
                    "<Relationship Id=\"rId1\" Type=\"$R_NS/officeDocument\" Target=\"word/document.xml\"/></Relationships>"
            )
            put(
                "word/_rels/document.xml.rels",
                NotesOfficeXml.XML_HEAD + "<Relationships xmlns=\"http://schemas.openxmlformats.org/package/2006/relationships\">" +
                    "<Relationship Id=\"rIdS\" Type=\"$R_NS/styles\" Target=\"styles.xml\"/>" +
                    "<Relationship Id=\"rIdH1\" Type=\"$R_NS/header\" Target=\"header1.xml\"/>" +
                    "<Relationship Id=\"rIdF1\" Type=\"$R_NS/footer\" Target=\"footer1.xml\"/>" +
                    "<Relationship Id=\"rIdF2\" Type=\"$R_NS/footer\" Target=\"footer2.xml\"/></Relationships>"
            )
            put("word/document.xml", d.toString())
            put("word/styles.xml", styles)
            put("word/header1.xml", watermarkHeaderXml())
            put("word/footer1.xml", footerCover)
            put("word/footer2.xml", footerContent)
        }
        return out
    }

    private fun heading(id: String, name: String, lvl: Int, before: Int, after: Int, halfPts: Int, color: String): String =
        "<w:style w:type=\"paragraph\" w:styleId=\"$id\"><w:name w:val=\"$name\"/><w:basedOn w:val=\"Normal\"/><w:next w:val=\"Normal\"/><w:qFormat/>" +
            "<w:pPr><w:keepNext/><w:spacing w:before=\"$before\" w:after=\"$after\"/><w:outlineLvl w:val=\"$lvl\"/></w:pPr>" +
            "<w:rPr><w:b/><w:bCs/><w:color w:val=\"$color\"/><w:sz w:val=\"$halfPts\"/><w:szCs w:val=\"$halfPts\"/></w:rPr></w:style>"

    private fun footerXml(showPage: Boolean): String {
        val small = "<w:rPr><w:color w:val=\"6B7280\"/><w:sz w:val=\"18\"/><w:szCs w:val=\"18\"/></w:rPr>"
        val sb = StringBuilder(NotesOfficeXml.XML_HEAD)
        sb.append("<w:ftr xmlns:w=\"$W_NS\" xmlns:r=\"$R_NS\"><w:p><w:pPr><w:pStyle w:val=\"Footer\"/>")
        sb.append("<w:pBdr><w:top w:val=\"single\" w:sz=\"4\" w:space=\"6\" w:color=\"D1D5DB\"/></w:pBdr>")
        sb.append("<w:tabs><w:tab w:val=\"center\" w:pos=\"${TEXT_W / 2}\"/><w:tab w:val=\"right\" w:pos=\"$TEXT_W\"/></w:tabs></w:pPr>")
        sb.append("<w:r>$small<w:t>").append(esc(NotesBranding.APP_NAME)).append("</w:t></w:r>")
        sb.append("<w:r>$small<w:tab/></w:r>")
        if (showPage) {
            sb.append("<w:r>$small<w:t xml:space=\"preserve\">Page </w:t></w:r>")
            sb.append("<w:r>$small<w:fldChar w:fldCharType=\"begin\"/></w:r>")
            sb.append("<w:r>$small<w:instrText xml:space=\"preserve\"> PAGE </w:instrText></w:r>")
            sb.append("<w:r>$small<w:fldChar w:fldCharType=\"separate\"/></w:r>")
            sb.append("<w:r>$small<w:t>1</w:t></w:r>")
            sb.append("<w:r>$small<w:fldChar w:fldCharType=\"end\"/></w:r>")
        }
        sb.append("<w:r>$small<w:tab/></w:r>")
        sb.append("<w:r>$small<w:t>").append(esc(NotesBranding.DEVELOPER)).append("</w:t></w:r>")
        sb.append("</w:p></w:ftr>")
        return sb.toString()
    }

    private fun watermarkHeaderXml(): String =
        NotesOfficeXml.XML_HEAD +
            "<w:hdr xmlns:w=\"$W_NS\" xmlns:r=\"$R_NS\" xmlns:v=\"urn:schemas-microsoft-com:vml\" " +
            "xmlns:o=\"urn:schemas-microsoft-com:office:office\" xmlns:w10=\"urn:schemas-microsoft-com:office:word\">" +
            "<w:p><w:pPr><w:pStyle w:val=\"Header\"/></w:pPr><w:r><w:rPr><w:noProof/></w:rPr><w:pict>" +
            "<v:shapetype id=\"_x0000_t136\" coordsize=\"21600,21600\" o:spt=\"136\" adj=\"10800\" path=\"m@7,l@8,m@5,21600l@6,21600e\">" +
            "<v:formulas><v:f eqn=\"sum #0 0 10800\"/><v:f eqn=\"prod #0 2 1\"/><v:f eqn=\"sum 21600 0 @1\"/><v:f eqn=\"sum 0 0 @2\"/>" +
            "<v:f eqn=\"sum 21600 0 @3\"/><v:f eqn=\"if @0 @3 0\"/><v:f eqn=\"if @0 21600 @1\"/><v:f eqn=\"if @0 0 @2\"/>" +
            "<v:f eqn=\"if @0 @4 21600\"/><v:f eqn=\"mid @5 @6\"/><v:f eqn=\"mid @8 @5\"/><v:f eqn=\"mid @7 @8\"/>" +
            "<v:f eqn=\"mid @6 @7\"/><v:f eqn=\"sum @6 0 @5\"/></v:formulas>" +
            "<v:path textpathok=\"t\" o:connecttype=\"custom\" o:connectlocs=\"@9,0;@10,10800;@11,21600;@12,10800\" o:connectangles=\"270,180,90,0\"/>" +
            "<v:textpath on=\"t\" fitshape=\"t\"/><v:handles><v:h position=\"#0,bottomRight\" xrange=\"6629,14971\"/></v:handles>" +
            "<o:lock v:ext=\"edit\" text=\"t\" shapetype=\"t\"/></v:shapetype>" +
            "<v:shape id=\"PowerPlusWaterMarkObject1\" o:spid=\"_x0000_s2049\" type=\"#_x0000_t136\" " +
            "style=\"position:absolute;margin-left:0;margin-top:0;width:430pt;height:140pt;rotation:315;z-index:-251658752;" +
            "mso-position-horizontal:center;mso-position-horizontal-relative:margin;mso-position-vertical:center;mso-position-vertical-relative:margin\" " +
            "o:allowincell=\"f\" fillcolor=\"silver\" stroked=\"f\"><v:fill opacity=\".35\"/>" +
            "<v:textpath style=\"font-family:&quot;Calibri&quot;;font-size:1pt\" string=\"${NotesBranding.APP_NAME}\"/>" +
            "<w10:wrap anchorx=\"margin\" anchory=\"margin\"/></v:shape></w:pict></w:r></w:p></w:hdr>"

    // =====================================================================================
    // PPTX
    // =====================================================================================

    private const val SLIDE_CX = 12192000L
    private const val SLIDE_CY = 6858000L
    private const val MARGIN = 457200L

    private class ShapeIds { var next = 2; fun take(): Int = next++ }

    private fun pRun(text: String, szPt: Float, colorHex: String, bold: Boolean, font: String): String =
        "<a:r><a:rPr lang=\"en-US\" sz=\"${(szPt * 100).roundToInt()}\" b=\"${if (bold) 1 else 0}\" dirty=\"0\">" +
            "<a:solidFill><a:srgbClr val=\"$colorHex\"/></a:solidFill><a:latin typeface=\"$font\"/><a:cs typeface=\"Arial\"/></a:rPr>" +
            "<a:t>${esc(text)}</a:t></a:r>"

    private fun pRuns(text: String, szPt: Float, colorHex: String, boldAll: Boolean, font: String): String {
        val sb = StringBuilder()
        NotesParser.boldSegments(text).forEach { (piece, bold) -> sb.append(pRun(piece, szPt, colorHex, bold || boldAll, font)) }
        return sb.toString()
    }

    /** One paragraph. [bullet] true = bullet character with hanging indent (left-to-right only). */
    private fun pPara(
        text: String,
        szPt: Float,
        colorHex: String,
        boldAll: Boolean,
        font: String,
        rtl: Boolean,
        bullet: Boolean,
        prefix: String = "",
        algn: String? = null,
        spaceAfterPt: Int = 8
    ): String {
        val align = algn ?: if (rtl) "r" else "l"
        val sb = StringBuilder("<a:p><a:pPr")
        if (bullet && !rtl) sb.append(" marL=\"285750\" indent=\"-285750\"")
        sb.append(" algn=\"$align\" rtl=\"${if (rtl) 1 else 0}\"><a:spcAft><a:spcPts val=\"${spaceAfterPt * 100}\"/></a:spcAft>")
        if (bullet && !rtl) sb.append("<a:buFont typeface=\"Arial\"/><a:buChar char=\"\u2022\"/>") else sb.append("<a:buNone/>")
        sb.append("</a:pPr>")
        val lead = if (bullet && rtl) "\u2022 " else prefix
        if (lead.isNotEmpty()) sb.append(pRun(lead, szPt, colorHex, boldAll, font))
        sb.append(pRuns(text, szPt, colorHex, boldAll, font))
        sb.append("</a:p>")
        return sb.toString()
    }

    private fun shape(
        ids: ShapeIds,
        name: String,
        x: Long,
        y: Long,
        w: Long,
        h: Long,
        paras: String,
        fillHex: String? = null,
        rotation60k: Int = 0,
        anchor: String = "t",
        isText: Boolean = true
    ): String {
        val id = ids.take()
        val rot = if (rotation60k != 0) " rot=\"$rotation60k\"" else ""
        val fill = if (fillHex != null) "<a:solidFill><a:srgbClr val=\"$fillHex\"/></a:solidFill>" else "<a:noFill/>"
        val sb = StringBuilder("<p:sp><p:nvSpPr><p:cNvPr id=\"$id\" name=\"${esc(name)}\"/><p:cNvSpPr")
        if (isText) sb.append(" txBox=\"1\"")
        sb.append("/><p:nvPr/></p:nvSpPr><p:spPr><a:xfrm$rot><a:off x=\"$x\" y=\"$y\"/><a:ext cx=\"$w\" cy=\"$h\"/></a:xfrm>")
        sb.append("<a:prstGeom prst=\"rect\"><a:avLst/></a:prstGeom>$fill<a:ln><a:noFill/></a:ln></p:spPr>")
        sb.append("<p:txBody><a:bodyPr wrap=\"square\" lIns=\"91440\" tIns=\"45720\" rIns=\"91440\" bIns=\"45720\" anchor=\"$anchor\"><a:normAutofit/></a:bodyPr><a:lstStyle/>")
        sb.append(if (paras.isEmpty()) "<a:p><a:endParaRPr lang=\"en-US\"/></a:p>" else paras)
        sb.append("</p:txBody></p:sp>")
        return sb.toString()
    }

    private fun watermarkShape(ids: ShapeIds, font: String): String {
        val para = "<a:p><a:pPr algn=\"ctr\"/><a:r><a:rPr lang=\"en-US\" sz=\"11000\" b=\"1\" dirty=\"0\">" +
            "<a:solidFill><a:srgbClr val=\"808FA3\"><a:alpha val=\"16000\"/></a:srgbClr></a:solidFill><a:latin typeface=\"$font\"/></a:rPr>" +
            "<a:t>${NotesBranding.APP_NAME}</a:t></a:r></a:p>"
        return shape(ids, "Watermark", 1000000L, 2000000L, SLIDE_CX - 2000000L, 2400000L, para, rotation60k = 19800000, anchor = "ctr")
    }

    private fun footerShapes(ids: ShapeIds, slideNo: Int, font: String, showNumber: Boolean): String {
        val y = SLIDE_CY - 430000L
        val h = 300000L
        fun small(text: String, algn: String): String =
            "<a:p><a:pPr algn=\"$algn\"/>${pRun(text, 10f, "6B7280", false, font)}</a:p>"
        val sb = StringBuilder()
        sb.append(shape(ids, "Footer left", MARGIN, y, 3200000L, h, small(NotesBranding.APP_NAME, "l"), anchor = "ctr"))
        if (showNumber) {
            val num = "<a:p><a:pPr algn=\"ctr\"/><a:fld id=\"{B6F15528-21DE-4FAA-801E-634DDDAF4B2B}\" type=\"slidenum\">" +
                "<a:rPr lang=\"en-US\" sz=\"1000\"><a:solidFill><a:srgbClr val=\"6B7280\"/></a:solidFill></a:rPr><a:t>$slideNo</a:t></a:fld></a:p>"
            sb.append(shape(ids, "Slide number", (SLIDE_CX - 1800000L) / 2L, y, 1800000L, h, num, anchor = "ctr"))
        }
        sb.append(shape(ids, "Footer right", SLIDE_CX - MARGIN - 3200000L, y, 3200000L, h, small(NotesBranding.DEVELOPER, "r"), anchor = "ctr"))
        return sb.toString()
    }

    private class SlideItem(val text: String, val type: NoteBlockType, val number: Int)

    fun exportPptx(doc: NotesDoc, style: NotesStyle, out: File): File {
        val font = fontName(style.font)
        val accent = hex(style.accent)
        val rtl = doc.rtl
        val scale = style.scale
        val bodyPt = (20f * scale).coerceIn(13f, 30f)
        val titlePt = (28f * scale).coerceIn(20f, 38f)

        val slides = ArrayList<String>()

        // ---- cover slide
        run {
            val ids = ShapeIds()
            val sb = StringBuilder()
            sb.append(shape(ids, "Cover band", 0L, 0L, SLIDE_CX, 3900000L, "", fillHex = accent, isText = false))
            sb.append(watermarkShape(ids, font))
            sb.append(
                shape(
                    ids, "Label", 609600L, 500000L, 6000000L, 400000L,
                    "<a:p><a:pPr algn=\"l\"/>${pRun("LECTURE NOTES", 13f, "FFFFFF", true, font)}</a:p>"
                )
            )
            sb.append(
                shape(
                    ids, "Topic", 609600L, 950000L, SLIDE_CX - 1219200L, 2700000L,
                    pPara(NotesParser.plain(doc.cover.topic), (40f * scale).coerceIn(26f, 52f), "FFFFFF", true, font, rtl, false, spaceAfterPt = 0),
                    anchor = "ctr"
                )
            )
            val info = StringBuilder()
            info.append("<a:p><a:pPr algn=\"l\"/>${pRun("CHANNEL", 11f, "6B7280", true, font)}</a:p>")
            info.append(pPara(doc.cover.channel, 26f, "111827", true, font, rtl, false, spaceAfterPt = 10))
            info.append("<a:p><a:pPr algn=\"l\"/>${pRun("VIDEO", 11f, "6B7280", true, font)}</a:p>")
            info.append(pPara(doc.cover.videoTitle, 16f, "111827", true, font, rtl, false, spaceAfterPt = 10))
            info.append("<a:p><a:pPr algn=\"l\"/>${pRun(doc.cover.url, 12f, accent, false, font)}</a:p>")
            sb.append(shape(ids, "Info", 609600L, 4050000L, SLIDE_CX - 1219200L, 2000000L, info.toString()))
            sb.append(
                shape(
                    ids, "Meta", 609600L, 6000000L, SLIDE_CX - 1219200L, 300000L,
                    "<a:p><a:pPr algn=\"l\"/>${pRun("Language: ${doc.cover.language}     Date: ${doc.cover.dateText}", 11f, "374151", false, font)}</a:p>"
                )
            )
            sb.append(footerShapes(ids, 1, font, showNumber = false))
            slides.add(sb.toString())
        }

        // ---- content slides
        val widthPt = (SLIDE_CX - 2 * MARGIN) / 12700.0 - 30.0
        val charsPerLine = (widthPt / (bodyPt * 0.52)).coerceAtLeast(20.0)
        val capacityLines = ((SLIDE_CY - 1350000L - 650000L) / 12700.0) / (bodyPt * 1.32)

        var h1 = ""
        var h2 = ""
        val items = ArrayList<SlideItem>()
        var usedLines = 0.0

        fun flushSlide(continued: Boolean) {
            if (items.isEmpty()) return
            val slideNo = slides.size + 1
            val ids = ShapeIds()
            val sb = StringBuilder()
            sb.append(watermarkShape(ids, font))
            val rawTitle = when {
                h1.isNotEmpty() && h2.isNotEmpty() -> "$h1 \u2013 $h2"
                h2.isNotEmpty() -> h2
                h1.isNotEmpty() -> h1
                else -> doc.title
            }
            val title = NotesParser.plain(rawTitle).take(90) + if (continued) " (cont.)" else ""
            sb.append(
                shape(
                    ids, "Title", MARGIN, 280000L, SLIDE_CX - 2 * MARGIN, 850000L,
                    pPara(title, titlePt, accent, true, font, rtl, false, spaceAfterPt = 0), anchor = "ctr"
                )
            )
            val lineX = if (rtl) SLIDE_CX - MARGIN - 91440L - 1300000L else MARGIN + 91440L
            sb.append(shape(ids, "Title line", lineX, 1150000L, 1300000L, 38100L, "", fillHex = accent, isText = false))
            val body = StringBuilder()
            items.forEach { it0 ->
                when (it0.type) {
                    NoteBlockType.BULLET -> body.append(pPara(it0.text, bodyPt, "1F2937", false, font, rtl, true))
                    NoteBlockType.NUMBERED -> body.append(pPara(it0.text, bodyPt, "1F2937", false, font, rtl, false, prefix = "${it0.number}. "))
                    NoteBlockType.CALLOUT -> body.append(pPara(it0.text, bodyPt, accent, true, font, rtl, false))
                    NoteBlockType.H3 -> body.append(pPara(it0.text, bodyPt * 1.05f, "111827", true, font, rtl, false))
                    else -> body.append(pPara(it0.text, bodyPt, "1F2937", false, font, rtl, false))
                }
            }
            sb.append(shape(ids, "Body", MARGIN, 1350000L, SLIDE_CX - 2 * MARGIN, SLIDE_CY - 1350000L - 650000L, body.toString()))
            sb.append(footerShapes(ids, slideNo, font, showNumber = true))
            slides.add(sb.toString())
            items.clear()
            usedLines = 0.0
        }

        var continued = false
        doc.blocks.forEach { b ->
            when (b.type) {
                NoteBlockType.H1 -> { flushSlide(continued); h1 = b.text; h2 = ""; continued = false }
                NoteBlockType.H2 -> { flushSlide(continued); h2 = b.text; continued = false }
                else -> {
                    val lines = ceil(NotesParser.plain(b.text).length / charsPerLine) + 0.4
                    if (items.isNotEmpty() && usedLines + lines > capacityLines) {
                        flushSlide(continued)
                        continued = true
                    }
                    items.add(SlideItem(b.text, b.type, b.number))
                    usedLines += lines
                }
            }
        }
        flushSlide(continued)

        writeDeck(out, slides)
        return out
    }

    private fun writeDeck(dest: File, slideBodies: List<String>) {
        ZipOutputStream(FileOutputStream(dest)).use { zip ->
            fun put(name: String, content: String) {
                zip.putNextEntry(ZipEntry(name))
                zip.write(content.toByteArray(Charsets.UTF_8))
                zip.closeEntry()
            }
            val n = slideBodies.size
            val ns = "xmlns:a=\"${NotesOfficeXml.NS_A}\" xmlns:r=\"${NotesOfficeXml.NS_R}\" xmlns:p=\"${NotesOfficeXml.NS_P}\""
            val ct = StringBuilder(NotesOfficeXml.XML_HEAD)
            ct.append("<Types xmlns=\"http://schemas.openxmlformats.org/package/2006/content-types\">")
            ct.append("<Default Extension=\"rels\" ContentType=\"application/vnd.openxmlformats-package.relationships+xml\"/>")
            ct.append("<Default Extension=\"xml\" ContentType=\"application/xml\"/>")
            ct.append("<Override PartName=\"/ppt/presentation.xml\" ContentType=\"application/vnd.openxmlformats-officedocument.presentationml.presentation.main+xml\"/>")
            ct.append("<Override PartName=\"/ppt/slideMasters/slideMaster1.xml\" ContentType=\"application/vnd.openxmlformats-officedocument.presentationml.slideMaster+xml\"/>")
            ct.append("<Override PartName=\"/ppt/slideLayouts/slideLayout1.xml\" ContentType=\"application/vnd.openxmlformats-officedocument.presentationml.slideLayout+xml\"/>")
            ct.append("<Override PartName=\"/ppt/theme/theme1.xml\" ContentType=\"application/vnd.openxmlformats-officedocument.theme+xml\"/>")
            for (i in 1..n) ct.append("<Override PartName=\"/ppt/slides/slide$i.xml\" ContentType=\"application/vnd.openxmlformats-officedocument.presentationml.slide+xml\"/>")
            ct.append("</Types>")
            put("[Content_Types].xml", ct.toString())
            put(
                "_rels/.rels",
                NotesOfficeXml.XML_HEAD + "<Relationships xmlns=\"http://schemas.openxmlformats.org/package/2006/relationships\">" +
                    "<Relationship Id=\"rId1\" Type=\"${NotesOfficeXml.NS_R}/officeDocument\" Target=\"ppt/presentation.xml\"/></Relationships>"
            )
            val pres = StringBuilder(NotesOfficeXml.XML_HEAD)
            pres.append("<p:presentation $ns><p:sldMasterIdLst><p:sldMasterId id=\"2147483648\" r:id=\"rId1\"/></p:sldMasterIdLst><p:sldIdLst>")
            for (i in 1..n) pres.append("<p:sldId id=\"${255 + i}\" r:id=\"rId${i + 1}\"/>")
            pres.append("</p:sldIdLst><p:sldSz cx=\"$SLIDE_CX\" cy=\"$SLIDE_CY\"/><p:notesSz cx=\"6858000\" cy=\"9144000\"/></p:presentation>")
            put("ppt/presentation.xml", pres.toString())
            val presRels = StringBuilder(NotesOfficeXml.XML_HEAD)
            presRels.append("<Relationships xmlns=\"http://schemas.openxmlformats.org/package/2006/relationships\">")
            presRels.append("<Relationship Id=\"rId1\" Type=\"${NotesOfficeXml.NS_R}/slideMaster\" Target=\"slideMasters/slideMaster1.xml\"/>")
            for (i in 1..n) presRels.append("<Relationship Id=\"rId${i + 1}\" Type=\"${NotesOfficeXml.NS_R}/slide\" Target=\"slides/slide$i.xml\"/>")
            presRels.append("<Relationship Id=\"rId${n + 2}\" Type=\"${NotesOfficeXml.NS_R}/theme\" Target=\"theme/theme1.xml\"/></Relationships>")
            put("ppt/_rels/presentation.xml.rels", presRels.toString())
            put(
                "ppt/slideMasters/slideMaster1.xml",
                NotesOfficeXml.XML_HEAD + "<p:sldMaster $ns><p:cSld><p:spTree>${NotesOfficeXml.EMPTY_TREE}</p:spTree></p:cSld>" +
                    "<p:clrMap bg1=\"lt1\" tx1=\"dk1\" bg2=\"lt2\" tx2=\"dk2\" accent1=\"accent1\" accent2=\"accent2\" accent3=\"accent3\" accent4=\"accent4\" accent5=\"accent5\" accent6=\"accent6\" hlink=\"hlink\" folHlink=\"folHlink\"/>" +
                    "<p:sldLayoutIdLst><p:sldLayoutId id=\"2147483649\" r:id=\"rId1\"/></p:sldLayoutIdLst></p:sldMaster>"
            )
            put(
                "ppt/slideMasters/_rels/slideMaster1.xml.rels",
                NotesOfficeXml.XML_HEAD + "<Relationships xmlns=\"http://schemas.openxmlformats.org/package/2006/relationships\">" +
                    "<Relationship Id=\"rId1\" Type=\"${NotesOfficeXml.NS_R}/slideLayout\" Target=\"../slideLayouts/slideLayout1.xml\"/>" +
                    "<Relationship Id=\"rId2\" Type=\"${NotesOfficeXml.NS_R}/theme\" Target=\"../theme/theme1.xml\"/></Relationships>"
            )
            put(
                "ppt/slideLayouts/slideLayout1.xml",
                NotesOfficeXml.XML_HEAD + "<p:sldLayout $ns type=\"blank\" preserve=\"1\"><p:cSld name=\"Blank\"><p:spTree>${NotesOfficeXml.EMPTY_TREE}</p:spTree></p:cSld>" +
                    "<p:clrMapOvr><a:masterClrMapping/></p:clrMapOvr></p:sldLayout>"
            )
            put(
                "ppt/slideLayouts/_rels/slideLayout1.xml.rels",
                NotesOfficeXml.XML_HEAD + "<Relationships xmlns=\"http://schemas.openxmlformats.org/package/2006/relationships\">" +
                    "<Relationship Id=\"rId1\" Type=\"${NotesOfficeXml.NS_R}/slideMaster\" Target=\"../slideMasters/slideMaster1.xml\"/></Relationships>"
            )
            put("ppt/theme/theme1.xml", NotesOfficeXml.themeXml())
            slideBodies.forEachIndexed { idx, body ->
                val i = idx + 1
                put(
                    "ppt/slides/slide$i.xml",
                    NotesOfficeXml.XML_HEAD + "<p:sld $ns><p:cSld><p:spTree>${NotesOfficeXml.EMPTY_TREE}$body</p:spTree></p:cSld>" +
                        "<p:clrMapOvr><a:masterClrMapping/></p:clrMapOvr></p:sld>"
                )
                put(
                    "ppt/slides/_rels/slide$i.xml.rels",
                    NotesOfficeXml.XML_HEAD + "<Relationships xmlns=\"http://schemas.openxmlformats.org/package/2006/relationships\">" +
                        "<Relationship Id=\"rId1\" Type=\"${NotesOfficeXml.NS_R}/slideLayout\" Target=\"../slideLayouts/slideLayout1.xml\"/></Relationships>"
                )
            }
        }
    }
}

/** Shared OOXML boilerplate (kept here so the notes exporter has no dependency on Android classes). */
internal object NotesOfficeXml {
    const val NS_A = "http://schemas.openxmlformats.org/drawingml/2006/main"
    const val NS_R = "http://schemas.openxmlformats.org/officeDocument/2006/relationships"
    const val NS_P = "http://schemas.openxmlformats.org/presentationml/2006/main"
    const val XML_HEAD = "<?xml version=\"1.0\" encoding=\"UTF-8\" standalone=\"yes\"?>\n"
    const val EMPTY_TREE =
        "<p:nvGrpSpPr><p:cNvPr id=\"1\" name=\"\"/><p:cNvGrpSpPr/><p:nvPr/></p:nvGrpSpPr>" +
            "<p:grpSpPr><a:xfrm><a:off x=\"0\" y=\"0\"/><a:ext cx=\"0\" cy=\"0\"/>" +
            "<a:chOff x=\"0\" y=\"0\"/><a:chExt cx=\"0\" cy=\"0\"/></a:xfrm></p:grpSpPr>"

    fun themeXml(): String {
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
}

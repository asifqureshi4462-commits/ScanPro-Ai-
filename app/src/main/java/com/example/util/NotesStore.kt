package com.example.util

import android.content.Context
import org.json.JSONObject
import java.io.File

data class NotesHistoryItem(
    val id: Long,
    val cover: NotesCover,
    val title: String,
    val markup: String,
    val createdAt: Long
)

/** Keeps generated notes on the phone so they can be opened and exported again later. */
class NotesStore(private val context: Context) {

    private fun dir(): File = File(context.filesDir, "yt_notes").apply { if (!exists()) mkdirs() }

    fun save(item: NotesHistoryItem) {
        val o = JSONObject()
            .put("id", item.id)
            .put("title", item.title)
            .put("markup", item.markup)
            .put("createdAt", item.createdAt)
            .put("channel", item.cover.channel)
            .put("videoTitle", item.cover.videoTitle)
            .put("topic", item.cover.topic)
            .put("url", item.cover.url)
            .put("language", item.cover.language)
            .put("dateText", item.cover.dateText)
        File(dir(), "${item.id}.json").writeText(o.toString(), Charsets.UTF_8)
    }

    fun list(): List<NotesHistoryItem> {
        val files = dir().listFiles { f -> f.extension == "json" } ?: return emptyList()
        return files.mapNotNull { f ->
            try {
                val o = JSONObject(f.readText(Charsets.UTF_8))
                NotesHistoryItem(
                    id = o.getLong("id"),
                    cover = NotesCover(
                        channel = o.optString("channel"),
                        videoTitle = o.optString("videoTitle"),
                        topic = o.optString("topic"),
                        url = o.optString("url"),
                        language = o.optString("language", "English"),
                        dateText = o.optString("dateText")
                    ),
                    title = o.optString("title"),
                    markup = o.optString("markup"),
                    createdAt = o.optLong("createdAt")
                )
            } catch (e: Exception) {
                null
            }
        }.sortedByDescending { it.createdAt }
    }

    fun delete(id: Long) {
        File(dir(), "$id.json").delete()
    }
}

/** Builds the downloadable file for a chosen format inside the cache folder. */
object NotesExport {

    fun build(context: Context, doc: NotesDoc, style: NotesStyle, format: NotesFormat): File {
        val dir = File(context.cacheDir, "yt_export").apply { if (!exists()) mkdirs() }
        val base = PdfToolsEngine.cleanName(NotesParser.plain(doc.title)).take(60).ifBlank { "YouTube_Notes" }
        val out = File(dir, "$base.${format.ext}")
        if (out.exists()) out.delete()
        when (format) {
            NotesFormat.PDF -> NotesPdfExporter.export(doc, style, out)
            NotesFormat.DOCX -> NotesOfficeExporter.exportDocx(doc, style, out)
            NotesFormat.PPTX -> NotesOfficeExporter.exportPptx(doc, style, out)
            NotesFormat.MD -> out.writeText(NotesParser.toMarkdown(doc), Charsets.UTF_8)
            NotesFormat.TXT -> out.writeText(NotesParser.toPlainText(doc), Charsets.UTF_8)
        }
        return out
    }
}

package com.example.util

import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/** Branding printed on every exported notes file. */
object NotesBranding {
    const val APP_NAME = "ScanPro AI"
    const val DEVELOPER = "Asif Qureshi"
}

enum class NoteBlockType { H1, H2, H3, PARAGRAPH, BULLET, NUMBERED, CALLOUT }

data class NoteBlock(val type: NoteBlockType, val text: String, val number: Int = 0)

data class NotesCover(
    val channel: String,
    val videoTitle: String,
    val topic: String,
    val url: String,
    val language: String,
    val dateText: String
)

data class NotesDoc(
    val cover: NotesCover,
    val title: String,
    val blocks: List<NoteBlock>,
    val rtl: Boolean,
    val markup: String
)

enum class NotesFont(val label: String) {
    SANS("Sans"),
    SERIF("Serif"),
    MONO("Mono")
}

object NotesPalette {
    val BLUE: Int = 0xFF1D4ED8.toInt()
    val GREEN: Int = 0xFF15803D.toInt()
    val PURPLE: Int = 0xFF7E22CE.toInt()
    val ORANGE: Int = 0xFFC2410C.toInt()
    val RED: Int = 0xFFB91C1C.toInt()
    val DARK: Int = 0xFF1F2937.toInt()

    val all: List<Pair<String, Int>> = listOf(
        "Blue" to BLUE,
        "Green" to GREEN,
        "Purple" to PURPLE,
        "Orange" to ORANGE,
        "Red" to RED,
        "Dark" to DARK
    )
}

data class NotesStyle(
    val fontScale: Float = 1f,
    val font: NotesFont = NotesFont.SANS,
    val accent: Int = NotesPalette.BLUE
) {
    val scale: Float get() = fontScale.coerceIn(0.8f, 1.6f)
}

enum class NotesFormat(val label: String, val ext: String, val mime: String) {
    PDF("PDF", "pdf", "application/pdf"),
    DOCX("Word (DOCX)", "docx", "application/vnd.openxmlformats-officedocument.wordprocessingml.document"),
    PPTX("PowerPoint (PPTX)", "pptx", "application/vnd.openxmlformats-officedocument.presentationml.presentation"),
    MD("Markdown", "md", "text/plain"),
    TXT("Text", "txt", "text/plain")
}

object NotesParser {

    private val rtlLanguages = setOf("urdu", "arabic", "persian", "farsi", "hebrew", "pashto", "sindhi", "kashmiri")
    private val bulletRegex = Regex("^[-*\u2022\u25AA]\\s+")
    private val numberedRegex = Regex("^(\\d{1,3})[.)]\\s+")

    fun isRtl(language: String): Boolean = language.trim().lowercase(Locale.ROOT) in rtlLanguages

    class Parsed(val topic: String?, val title: String?, val blocks: List<NoteBlock>)

    fun clean(s: String): String = s.trim().replace("`", "").replace("\u200B", "")

    fun parse(raw: String): Parsed {
        var topic: String? = null
        var title: String? = null
        val blocks = ArrayList<NoteBlock>()
        val para = StringBuilder()

        fun flush() {
            val t = clean(para.toString())
            if (t.isNotEmpty()) blocks.add(NoteBlock(NoteBlockType.PARAGRAPH, t))
            para.setLength(0)
        }

        for (rawLine in raw.replace("\r\n", "\n").lines()) {
            val line = rawLine.trim()
            if (line.startsWith("```")) continue
            if (line.isEmpty()) {
                flush()
                continue
            }
            val upper = line.uppercase(Locale.ROOT)
            if (topic == null && upper.startsWith("TOPIC:")) {
                topic = clean(line.substring(6))
                continue
            }
            if (title == null && upper.startsWith("TITLE:")) {
                title = clean(line.substring(6))
                continue
            }
            if (line.all { it == '-' || it == '=' || it == '_' } && line.length >= 3) {
                flush()
                continue
            }
            val num = numberedRegex.find(line)
            when {
                line.startsWith("#### ") -> { flush(); blocks.add(NoteBlock(NoteBlockType.H3, clean(line.substring(5)))) }
                line.startsWith("### ") -> { flush(); blocks.add(NoteBlock(NoteBlockType.H3, clean(line.substring(4)))) }
                line.startsWith("## ") -> { flush(); blocks.add(NoteBlock(NoteBlockType.H2, clean(line.substring(3)))) }
                line.startsWith("# ") -> { flush(); blocks.add(NoteBlock(NoteBlockType.H1, clean(line.substring(2)))) }
                line.startsWith("> ") -> { flush(); blocks.add(NoteBlock(NoteBlockType.CALLOUT, clean(line.substring(2)))) }
                bulletRegex.containsMatchIn(line) -> {
                    flush()
                    blocks.add(NoteBlock(NoteBlockType.BULLET, clean(line.replaceFirst(bulletRegex, ""))))
                }
                num != null -> {
                    flush()
                    blocks.add(
                        NoteBlock(
                            NoteBlockType.NUMBERED,
                            clean(line.substring(num.value.length)),
                            num.groupValues[1].toIntOrNull() ?: 1
                        )
                    )
                }
                else -> {
                    if (para.isNotEmpty()) para.append(' ')
                    para.append(line)
                }
            }
        }
        flush()
        return Parsed(topic, title, blocks.filter { it.text.isNotBlank() })
    }

    fun build(cover: NotesCover, markup: String): NotesDoc {
        val parsed = parse(markup)
        val topic = parsed.topic?.takeIf { it.isNotBlank() } ?: cover.topic
        val finalCover = cover.copy(topic = topic)
        val title = parsed.title?.takeIf { it.isNotBlank() } ?: cover.videoTitle
        return NotesDoc(finalCover, title, parsed.blocks, isRtl(cover.language), markup)
    }

    fun boldSegments(text: String): List<Pair<String, Boolean>> {
        val parts = text.split("**")
        if (parts.size % 2 == 0) return listOf(Pair(text.replace("**", ""), false))
        val out = ArrayList<Pair<String, Boolean>>()
        parts.forEachIndexed { i, p -> if (p.isNotEmpty()) out.add(Pair(p, i % 2 == 1)) }
        return out
    }

    fun plain(text: String): String = text.replace("**", "")

    fun todayText(): String = SimpleDateFormat("dd MMM yyyy", Locale.ENGLISH).format(Date())

    // ---------------------------------------------------------------- YouTube link helpers

    fun extractVideoId(url: String): String? {
        val u = url.trim()
        if (!(u.contains("youtube.com", true) || u.contains("youtu.be", true))) return null
        val patterns = listOf(
            Regex("youtu\\.be/([A-Za-z0-9_-]{11})"),
            Regex("[?&]v=([A-Za-z0-9_-]{11})"),
            Regex("youtube\\.com/(?:shorts|embed|live|v)/([A-Za-z0-9_-]{11})")
        )
        for (p in patterns) {
            val m = p.find(u)
            if (m != null) return m.groupValues[1]
        }
        return null
    }

    fun canonicalUrl(videoId: String): String = "https://www.youtube.com/watch?v=$videoId"

    fun parseTimeToSeconds(text: String): Int? {
        val t = text.trim()
        if (t.isEmpty()) return null
        if (!t.contains(":")) return t.toIntOrNull()?.let { it * 60 }
        val parts = t.split(":").map { it.trim().toIntOrNull() ?: return null }
        return when (parts.size) {
            2 -> parts[0] * 60 + parts[1]
            3 -> parts[0] * 3600 + parts[1] * 60 + parts[2]
            else -> null
        }
    }

    // ---------------------------------------------------------------- text exports

    fun toMarkdown(doc: NotesDoc): String {
        val sb = StringBuilder()
        sb.append("# ").append(plain(doc.title)).append("\n\n")
        sb.append("- Channel: ").append(doc.cover.channel).append("\n")
        sb.append("- Video: ").append(doc.cover.videoTitle).append("\n")
        sb.append("- Topic: ").append(doc.cover.topic).append("\n")
        sb.append("- Link: ").append(doc.cover.url).append("\n")
        sb.append("- Language: ").append(doc.cover.language).append("  |  Date: ").append(doc.cover.dateText).append("\n\n")
        doc.blocks.forEach { b ->
            when (b.type) {
                NoteBlockType.H1 -> sb.append("\n## ").append(b.text).append("\n\n")
                NoteBlockType.H2 -> sb.append("\n### ").append(b.text).append("\n\n")
                NoteBlockType.H3 -> sb.append("\n#### ").append(b.text).append("\n\n")
                NoteBlockType.PARAGRAPH -> sb.append(b.text).append("\n\n")
                NoteBlockType.BULLET -> sb.append("- ").append(b.text).append("\n")
                NoteBlockType.NUMBERED -> sb.append(b.number).append(". ").append(b.text).append("\n")
                NoteBlockType.CALLOUT -> sb.append("\n> ").append(b.text).append("\n\n")
            }
        }
        sb.append("\n---\n").append(NotesBranding.APP_NAME).append(" | ").append(NotesBranding.DEVELOPER).append("\n")
        return sb.toString().replace(Regex("\n{3,}"), "\n\n")
    }

    fun toPlainText(doc: NotesDoc): String {
        val sb = StringBuilder()
        sb.append(plain(doc.title).uppercase(Locale.ROOT)).append("\n")
        sb.append("Channel: ").append(doc.cover.channel).append("\n")
        sb.append("Video: ").append(doc.cover.videoTitle).append("\n")
        sb.append("Topic: ").append(doc.cover.topic).append("\n")
        sb.append("Link: ").append(doc.cover.url).append("\n\n")
        doc.blocks.forEach { b ->
            val t = plain(b.text)
            when (b.type) {
                NoteBlockType.H1 -> sb.append("\n").append(t.uppercase(Locale.ROOT)).append("\n").append("=".repeat(minOf(t.length, 60))).append("\n")
                NoteBlockType.H2 -> sb.append("\n").append(t).append("\n").append("-".repeat(minOf(t.length, 60))).append("\n")
                NoteBlockType.H3 -> sb.append("\n").append(t).append("\n")
                NoteBlockType.PARAGRAPH -> sb.append(t).append("\n\n")
                NoteBlockType.BULLET -> sb.append("\u2022 ").append(t).append("\n")
                NoteBlockType.NUMBERED -> sb.append(b.number).append(". ").append(t).append("\n")
                NoteBlockType.CALLOUT -> sb.append("\n>> ").append(t).append("\n\n")
            }
        }
        sb.append("\n").append(NotesBranding.APP_NAME).append(" | ").append(NotesBranding.DEVELOPER).append("\n")
        return sb.toString().replace(Regex("\n{3,}"), "\n\n")
    }

    private fun kindText(kind: Int): String = when (kind) {
        0 -> "SHORT notes: only the most important points."
        2 -> "EXAM-FOCUSED notes: definitions, formulas, steps, comparisons and likely exam points, concise but complete."
        else -> "DETAILED notes: thorough, covering every important concept, example and explanation."
    }

    /** Prompt for visual slide/whiteboard extraction via Gemini Video URL. */
    fun buildVisualHighlightsPrompt(language: String): String =
        "Watch the visual content (slides, whiteboard, diagrams, tables, formulas written on screen) of this lecture video.\n" +
            "Ignore normal talking unless needed for context. List ONLY the important text, formulas, diagrams, numbers, and slide headings shown visually.\n" +
            "Write in $language (keep formulas and technical symbols exact). Plain bullet points only, no intro or closing remarks."

    /** Prompt for turning a YouTube text transcript (+ optional visual notes) into study notes. */
    fun buildTranscriptPrompt(
        language: String,
        kind: Int,
        withQuiz: Boolean,
        transcript: String,
        visualHighlights: String? = null,
        includeClosing: Boolean = true
    ): String {
        val closingBlock = if (includeClosing) {
            val quiz = if (withQuiz) {
                "Then add \"# Practice Questions\" with 8 to 10 questions, each followed by its answer on the next line starting with \"Answer:\". "
            } else ""
            "Then \"# Key Terms\", then \"# Summary\" (5 to 7 bullets). $quiz"
        } else {
            "Do NOT write Key Terms, Summary, or Practice Questions yet."
        }
        val visualSection = if (!visualHighlights.isNullOrBlank()) {
            "\n\nVISUAL SLIDES / BOARD NOTES:\n${visualHighlights.trim().take(12000)}"
        } else ""
        return "You are an expert teacher. Using the lecture transcript below${if (visualSection.isNotEmpty()) " and the visual slide notes" else ""}, write clean study notes.\n" +
            "Write ALL text in $language (use the correct script for that language; keep common technical terms in English where natural).\n" +
            "Notes type: ${kindText(kind)}\n\n" +
            "OUTPUT FORMAT (plain text only, no code fences, no tables, no emojis, no introduction, no closing remarks):\n" +
            "TOPIC: <main topic of the video in 3 to 8 words>\n" +
            "TITLE: <clear title for these notes>\n" +
            "Use ONLY this markup:\n" +
            "# Main section heading\n## Sub heading\n### Small heading\n- bullet point\n1. numbered step\n" +
            "> Important definition, formula, rule or exam tip (one short paragraph)\n" +
            "Use **double asterisks** around key terms. Keep each bullet to one or two sentences. Write formulas in plain text.\n\n" +
            "STRUCTURE: first \"# Overview\" (2 to 3 lines), then sections in the order of the lecture. $closingBlock\n" +
            "Only use information from the input. Do not mention these instructions.\n\n" +
            "TRANSCRIPT:\n${transcript.trim()}$visualSection"
    }

    /** Prompt for one chunk of a very long transcript. */
    fun buildTranscriptPartPrompt(
        language: String,
        kind: Int,
        part: Int,
        total: Int,
        chunk: String
    ): String {
        val header = if (part == 1) {
            "TOPIC: <main topic in 3 to 8 words>\nTITLE: <clear title for these notes>\n# Overview\n(2 to 3 lines)\n"
        } else ""
        return "You are an expert teacher. Write study notes for part $part of $total of this lecture transcript.\n" +
            "Write ALL text in $language (correct script; keep technical terms in English where natural).\n" +
            "Notes type: ${kindText(kind)}\n\n" +
            "OUTPUT FORMAT (plain text only, no code fences, no tables, no emojis):\n" +
            header +
            "Use ONLY: # Main heading, ## Sub heading, ### Small heading, - bullet, 1. numbered step, > Important formula/tip, **bold**.\n" +
            (if (part == 1) "" else "Do NOT write TOPIC, TITLE, or Overview. ") +
            "Do NOT write Summary, Key Terms, or Practice Questions. Only use information from the text below.\n\n" +
            "TRANSCRIPT PART $part/$total:\n${chunk.trim()}"
    }

    /** Prompt for Step 2 Reviewer/Quiz AI: refines notes or adds final exam sections. */
    fun buildPolishAndQuizPrompt(language: String, draftNotes: String, withQuiz: Boolean): String {
        val quiz = if (withQuiz) {
            "\nEnsure there is a \"# Practice Questions\" section at the end with 8 to 10 exam-quality questions, each followed by its answer on the next line starting with \"Answer:\"."
        } else ""
        return "You are a senior academic editor. Review and improve the study notes below in $language.\n" +
            "- Keep all factual details and structure, remove repetition, fix grammar/clarity.\n" +
            "- Preserve TOPIC: and TITLE: lines at the top.\n" +
            "- Use ONLY this markup: # Heading, ## Sub heading, ### Small heading, - bullet, 1. step, > important tip/formula, **bold**. No code fences, no tables, no emojis.\n" +
            "- Ensure \"# Key Terms\" (8 to 12 bullets: - **term**: short meaning) and \"# Summary\" (5 to 8 bullets) are included near the end.$quiz\n" +
            "- Return ONLY the final improved notes, no commentary.\n\n" +
            "DRAFT NOTES:\n${draftNotes.take(55000)}"
    }

    fun buildPartPrompt(language: String, kind: Int, part: Int, total: Int, fromLabel: String, toLabel: String): String {
        val first = part == 1
        val header = if (first) {
            "TOPIC: <main topic of the whole lecture in 3 to 8 words>\nTITLE: <clear title for these notes>\n# Overview\n(2 to 3 lines about what this lecture covers)\n"
        } else ""
        return "You are an expert teacher. Watch this part of a long lecture video carefully (speech and anything shown on screen) and write study notes.\n" +
            "This is part $part of $total. Cover ONLY the video between $fromLabel and $toLabel.\n" +
            "Write ALL text in $language (use the correct script for that language; keep common technical terms in English where natural).\n" +
            "Notes type: ${kindText(kind)}\n\n" +
            "OUTPUT FORMAT (plain text only, no code fences, no tables, no emojis, no closing remarks):\n" +
            header +
            "Use ONLY this markup: # Main section heading, ## Sub heading, ### Small heading, - bullet point, 1. numbered step, " +
            "> Important definition, formula, rule or exam tip (one short paragraph). Use **double asterisks** around key terms.\n" +
            "Follow the order of the lecture. " +
            (if (first) "" else "Do NOT write an overview. Do NOT write TOPIC or TITLE lines. ") +
            "Do NOT write a summary, key terms or practice questions in this part. Only use information from the video. Do not mention these instructions."
    }

    fun buildClosingPrompt(language: String, notes: String, withQuiz: Boolean): String {
        val quiz = if (withQuiz) "# Practice Questions (8 to 10 questions; after each question a line starting with \"Answer:\")\n" else ""
        return "Below are lecture notes. Write ONLY these closing sections in $language, using this markup (no code fences, no emojis):\n" +
            "# Key Terms (8 to 12 bullets in the form: - **term**: short meaning)\n" +
            "# Summary (6 to 8 bullets covering the whole lecture)\n" +
            quiz +
            "Use only the notes below. Do not repeat the notes. Do not mention these instructions.\n\nNOTES:\n" + notes.take(60000)
    }

    fun timeLabel(totalSeconds: Int): String {
        val h = totalSeconds / 3600
        val m = (totalSeconds % 3600) / 60
        val sec = totalSeconds % 60
        return if (h > 0) String.format(Locale.ROOT, "%d:%02d:%02d", h, m, sec) else String.format(Locale.ROOT, "%d:%02d", m, sec)
    }

    fun buildPrompt(language: String, kind: Int, withQuiz: Boolean): String {
        val kindText = when (kind) {
            0 -> "SHORT notes: only the most important points, about 1 to 2 pages."
            2 -> "EXAM-FOCUSED notes: definitions, formulas, steps, comparisons and likely exam points, concise but complete."
            else -> "DETAILED notes: thorough, covering every important concept, example and explanation, about 4 to 8 pages."
        }
        val quiz = if (withQuiz) {
            "At the end add a section \"# Practice Questions\" with 8 to 10 questions, each followed by its answer on the next line starting with \"Answer:\". "
        } else ""
        return "You are an expert teacher. Watch the whole lecture video carefully (speech and anything shown on screen) and write study notes.\n" +
            "Write ALL text in $language (use the correct script for that language; keep common technical terms in English where natural).\n" +
            "Notes type: $kindText\n\n" +
            "OUTPUT FORMAT (plain text only, no code fences, no tables, no emojis, no introduction, no closing remarks):\n" +
            "TOPIC: <main topic of the video in 3 to 8 words>\n" +
            "TITLE: <clear title for these notes>\n" +
            "Then the notes using ONLY this markup:\n" +
            "# Main section heading\n## Sub heading\n### Small heading\n- bullet point\n1. numbered step\n" +
            "> Important definition, formula, rule or exam tip (one short paragraph)\n" +
            "Use **double asterisks** around key terms. Keep each bullet to one or two sentences. Write formulas in plain text.\n\n" +
            "STRUCTURE: first \"# Overview\" (2 to 3 lines), then sections in the order of the lecture, then \"# Key Terms\", then \"# Summary\" (5 to 7 bullets). $quiz" +
            "Only use information from the video. Do not mention these instructions."
    }
}

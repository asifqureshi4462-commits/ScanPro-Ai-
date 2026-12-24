package com.example.ui.screens

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.horizontalScroll
import androidx.compose.material.icons.filled.Build
import androidx.compose.material.icons.filled.Code
import androidx.compose.material.icons.filled.Compare
import androidx.compose.material.icons.filled.ContentCut
import androidx.compose.material.icons.filled.Crop
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.VisibilityOff
import androidx.compose.material3.FilterChip
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.AutoAwesome
import androidx.compose.material.icons.filled.Badge
import androidx.compose.material.icons.filled.Book
import androidx.compose.material.icons.filled.BrandingWatermark
import androidx.compose.material.icons.filled.CallMerge
import androidx.compose.material.icons.filled.CallSplit
import androidx.compose.material.icons.filled.CameraAlt
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Compress
import androidx.compose.material.icons.filled.ContactPhone
import androidx.compose.material.icons.filled.CropFree
import androidx.compose.material.icons.filled.DeleteSweep
import androidx.compose.material.icons.filled.Description
import androidx.compose.material.icons.filled.DocumentScanner
import androidx.compose.material.icons.filled.Draw
import androidx.compose.material.icons.filled.FormatListNumbered
import androidx.compose.material.icons.filled.GridView
import androidx.compose.material.icons.filled.Image
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material.icons.filled.LockOpen
import androidx.compose.material.icons.filled.PictureAsPdf
import androidx.compose.material.icons.filled.QrCodeScanner
import androidx.compose.material.icons.filled.RotateRight
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.Slideshow
import androidx.compose.material.icons.filled.TableChart
import androidx.compose.material.icons.filled.TextFields
import androidx.compose.material.icons.filled.Timer
import androidx.compose.material.icons.filled.Translate
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.data.local.ScannedDocument
import com.example.ui.ScanProViewModel

data class DedicatedToolItem(
    val id: String,
    val title: String,
    val description: String,
    val category: String,
    val icon: ImageVector,
    val color: Color
)

@Composable
fun ToolsScreen(
    viewModel: ScanProViewModel,
    initialToolId: String? = null,
    onNavigateToDocPreview: (ScannedDocument) -> Unit,
    onNavigateToCamera: () -> Unit,
    onNavigateToAiChat: () -> Unit = {},
    onLaunchCollageEditor: () -> Unit = {},
    onOpenPdfEditor: (ScannedDocument) -> Unit = {}
) {
    var activeToolId by remember(initialToolId) { mutableStateOf(initialToolId) }

    LaunchedEffect(activeToolId) {
        when (activeToolId) {
            "slides", "scan_doc" -> {
                activeToolId = null
                onNavigateToCamera()
            }
            "ai_chat" -> {
                activeToolId = null
                onNavigateToAiChat()
            }
        }
    }

    BackHandler(enabled = activeToolId != null) {
        activeToolId = null
    }

    if (activeToolId != null && activeToolId !in setOf("slides", "scan_doc", "ai_chat")) {
        when (activeToolId) {
            "collage" -> CollageToolScreen(
                viewModel = viewModel,
                onBackClicked = { activeToolId = null },
                onNavigateToDocPreview = onNavigateToDocPreview,
                onLaunchCollageEditor = onLaunchCollageEditor
            )

            "business_card" -> BusinessCardToolScreen(
                viewModel = viewModel,
                onBackClicked = { activeToolId = null },
                onNavigateToDocPreview = onNavigateToDocPreview
            )

            "qr_scan", "scan_code", "barcode_scan" -> RealQrScannerScreen(onBackClicked = { activeToolId = null })

            "pdf_to_excel", "to_excel" -> RealPdfToExcelToolScreen(
                viewModel = viewModel,
                onBackClicked = { activeToolId = null },
                onNavigateToDocPreview = onNavigateToDocPreview
            )

            "pdf_to_word", "to_word" -> RealPdfToWordToolScreen(
                viewModel = viewModel,
                onBackClicked = { activeToolId = null },
                onNavigateToDocPreview = onNavigateToDocPreview
            )

            "question_set" -> RealQuestionSetToolScreen(
                viewModel = viewModel,
                onBackClicked = { activeToolId = null }
            )

            "id_photo_maker" -> IdPhotoMakerToolScreen(
                viewModel = viewModel,
                onBackClicked = { activeToolId = null },
                onNavigateToDocPreview = onNavigateToDocPreview
            )

            "count_cam" -> CountCamToolScreen(
                viewModel = viewModel,
                onBackClicked = { activeToolId = null }
            )

            "smart_eraser", "restore_photo" -> SmartEraserToolScreen(
                viewModel = viewModel,
                onBackClicked = { activeToolId = null },
                onNavigateToDocPreview = onNavigateToDocPreview
            )

            "timestamp" -> TimestampToolScreen(
                viewModel = viewModel,
                onBackClicked = { activeToolId = null }
            )

            "excel_to_pdf" -> ExcelToPdfToolScreen(
                viewModel = viewModel,
                onBackClicked = { activeToolId = null },
                onNavigateToDocPreview = onNavigateToDocPreview
            )

            "word_to_pdf" -> WordToPdfToolScreen(
                viewModel = viewModel,
                onBackClicked = { activeToolId = null },
                onNavigateToDocPreview = onNavigateToDocPreview
            )

            "img2pdf" -> ImageToPdfToolScreen(
                viewModel = viewModel,
                onBackClicked = { activeToolId = null },
                onNavigateToDocPreview = onNavigateToDocPreview
            )

            "text2pdf" -> TextToPdfToolScreen(
                viewModel = viewModel,
                onBackClicked = { activeToolId = null },
                onNavigateToDocPreview = onNavigateToDocPreview
            )

            "ocr", "ocr_pdf", "ocr_image", "extract_text", "translate_text" -> OcrTextToolScreen(
                viewModel = viewModel,
                onBackClicked = { activeToolId = null },
                onNavigateToDocPreview = onNavigateToDocPreview
            )

            "youtube_notes" -> YoutubeNotesScreen(
                viewModel = viewModel,
                onBackClicked = { activeToolId = null },
                onOpenDocument = onNavigateToDocPreview
            )

            "extract_pages" -> PdfExtractPagesScreen(
                viewModel = viewModel,
                onBackClicked = { activeToolId = null },
                onNavigateToDocPreview = onNavigateToDocPreview
            )

            "page_numbers" -> PdfPageNumbersScreen(
                viewModel = viewModel,
                onBackClicked = { activeToolId = null },
                onNavigateToDocPreview = onNavigateToDocPreview
            )

            "crop_pdf" -> PdfCropScreen(
                viewModel = viewModel,
                onBackClicked = { activeToolId = null },
                onNavigateToDocPreview = onNavigateToDocPreview
            )

            "repair_pdf" -> PdfRepairScreen(
                viewModel = viewModel,
                onBackClicked = { activeToolId = null },
                onNavigateToDocPreview = onNavigateToDocPreview
            )

            "pdf_to_ppt" -> PdfToPptScreen(
                viewModel = viewModel,
                onBackClicked = { activeToolId = null },
                onNavigateToDocPreview = onNavigateToDocPreview
            )

            "ppt_to_pdf" -> PptToPdfScreen(
                viewModel = viewModel,
                onBackClicked = { activeToolId = null },
                onNavigateToDocPreview = onNavigateToDocPreview
            )

            "html_to_pdf" -> HtmlToPdfScreen(
                viewModel = viewModel,
                onBackClicked = { activeToolId = null },
                onNavigateToDocPreview = onNavigateToDocPreview
            )

            "pdf_forms" -> PdfFormsScreen(
                viewModel = viewModel,
                onBackClicked = { activeToolId = null },
                onNavigateToDocPreview = onNavigateToDocPreview
            )

            "redact_pdf" -> PdfRedactScreen(
                viewModel = viewModel,
                onBackClicked = { activeToolId = null },
                onNavigateToDocPreview = onNavigateToDocPreview
            )

            "compare_pdf" -> PdfCompareScreen(
                viewModel = viewModel,
                onBackClicked = { activeToolId = null },
                onNavigateToDocPreview = onNavigateToDocPreview
            )

            "ocr_searchable" -> PdfOcrSearchableScreen(
                viewModel = viewModel,
                onBackClicked = { activeToolId = null },
                onNavigateToDocPreview = onNavigateToDocPreview
            )

            "ai_summarize" -> PdfSummarizeScreen(
                viewModel = viewModel,
                onBackClicked = { activeToolId = null },
                onNavigateToDocPreview = onNavigateToDocPreview
            )

            "translate_pdf" -> PdfTranslateScreen(
                viewModel = viewModel,
                onBackClicked = { activeToolId = null },
                onNavigateToDocPreview = onNavigateToDocPreview
            )

            "pdf_to_md" -> PdfToMarkdownScreen(
                viewModel = viewModel,
                onBackClicked = { activeToolId = null },
                onNavigateToDocPreview = onNavigateToDocPreview
            )

            "edit_pdf" -> PdfEditEntryScreen(
                viewModel = viewModel,
                onBackClicked = { activeToolId = null },
                onOpenEditor = onOpenPdfEditor
            )

            "merge" -> PdfMergeScreen(
                viewModel = viewModel,
                onBackClicked = { activeToolId = null },
                onNavigateToDocPreview = onNavigateToDocPreview
            )

            "split" -> PdfSplitScreen(
                viewModel = viewModel,
                onBackClicked = { activeToolId = null },
                onNavigateToDocPreview = onNavigateToDocPreview
            )

            "delete_pages" -> PdfDeletePagesScreen(
                viewModel = viewModel,
                onBackClicked = { activeToolId = null },
                onNavigateToDocPreview = onNavigateToDocPreview
            )

            "rearrange_pages" -> PdfRearrangeScreen(
                viewModel = viewModel,
                onBackClicked = { activeToolId = null },
                onNavigateToDocPreview = onNavigateToDocPreview
            )

            "rotate" -> PdfRotateScreen(
                viewModel = viewModel,
                onBackClicked = { activeToolId = null },
                onNavigateToDocPreview = onNavigateToDocPreview
            )

            "compress" -> PdfCompressScreen(
                viewModel = viewModel,
                onBackClicked = { activeToolId = null },
                onNavigateToDocPreview = onNavigateToDocPreview
            )

            "watermark" -> PdfWatermarkScreen(
                viewModel = viewModel,
                onBackClicked = { activeToolId = null },
                onNavigateToDocPreview = onNavigateToDocPreview
            )

            "protect" -> PdfProtectScreen(
                viewModel = viewModel,
                onBackClicked = { activeToolId = null },
                onNavigateToDocPreview = onNavigateToDocPreview
            )

            "unlock" -> PdfUnlockScreen(
                viewModel = viewModel,
                onBackClicked = { activeToolId = null },
                onNavigateToDocPreview = onNavigateToDocPreview
            )

            "pdf_to_jpg" -> PdfToImagesScreen(
                viewModel = viewModel,
                onBackClicked = { activeToolId = null },
                onNavigateToDocPreview = onNavigateToDocPreview
            )

            "sign" -> SignPdfToolScreen(
                viewModel = viewModel,
                onBackClicked = { activeToolId = null },
                onNavigateToDocPreview = onNavigateToDocPreview
            )

            "id_cards", "id_card_scan", "passport_scan" -> SpecializedScanToolScreen(
                title = "ID & Passport Scanner",
                description = "Combine Front & Back sides into one PDF",
                icon = Icons.Default.Badge,
                viewModel = viewModel,
                onBackClicked = { activeToolId = null },
                onNavigateToDocPreview = onNavigateToDocPreview
            )

            "book", "book_scan" -> BookScanToolScreen(
                viewModel = viewModel,
                onBackClicked = { activeToolId = null },
                onNavigateToDocPreview = onNavigateToDocPreview
            )

            "whiteboard", "scan_whiteboard" -> SpecializedScanToolScreen(
                title = "Whiteboard Capture",
                description = "Capture & save whiteboard notes as PDF",
                icon = Icons.Default.CameraAlt,
                viewModel = viewModel,
                onBackClicked = { activeToolId = null },
                onNavigateToDocPreview = onNavigateToDocPreview
            )

            else -> {
                OcrTextToolScreen(
                    viewModel = viewModel,
                    onBackClicked = { activeToolId = null },
                    onNavigateToDocPreview = onNavigateToDocPreview
                )
            }
        }
        return
    }

    val baseTools = listOf(
        DedicatedToolItem("text2pdf", "Text → PDF / Word", "MS Word rich editor, voice typing & PDF/DOCX", "UTILITIES", Icons.Default.TextFields, Color(0xFF7C3AED)),
        DedicatedToolItem("collage", "Doc Collage", "Combine 2–4 scans onto one A4 PDF page", "UTILITIES", Icons.Default.GridView, Color(0xFF06B6D4)),
        DedicatedToolItem("scan_code", "Scan Code", "Real QR & Barcode ML Kit scanner", "UTILITIES", Icons.Default.QrCodeScanner, Color(0xFF0D9488)),
        DedicatedToolItem("business_card", "Business Card", "Extract contact & save to Phone Contacts", "SCAN", Icons.Default.ContactPhone, Color(0xFF0EA5E9)),
        DedicatedToolItem("pdf_to_excel", "PDF → Excel", "Real AI Table & Column Extraction", "CONVERT", Icons.Default.TableChart, Color(0xFF10B981)),
        DedicatedToolItem("pdf_to_word", "PDF → Word", "Real DOCX OpenXML Document Engine", "CONVERT", Icons.Default.Description, Color(0xFF2563EB)),
        DedicatedToolItem("question_set", "Question Set", "Extract questions from test papers", "OCR", Icons.Default.Description, Color(0xFFA855F7)),
        DedicatedToolItem("id_photo_maker", "ID Photo Maker", "Standard passport photo print sheet", "SCAN", Icons.Default.Badge, Color(0xFFA855F7)),
        DedicatedToolItem("timestamp", "Timestamp Stamp", "Burn date & time on scans", "SCAN", Icons.Default.Timer, Color(0xFFF97316)),
        DedicatedToolItem("smart_eraser", "White Brush Eraser", "Paint over stamps, marks & stains with white", "ENHANCE", Icons.Default.AutoAwesome, Color(0xFF10B981)),
        DedicatedToolItem("count_cam", "Tap Counter", "Tap objects in a photo to count them", "ENHANCE", Icons.Default.CropFree, Color(0xFFA855F7)),
        DedicatedToolItem("book", "Book Scan", "Edge crop & clean enhancement", "SCAN", Icons.Default.Book, Color(0xFF8B5CF6)),
        DedicatedToolItem("whiteboard", "Whiteboard", "Capture & save whiteboard notes as PDF", "SCAN", Icons.Default.CameraAlt, Color(0xFF10B981)),
        DedicatedToolItem("id_cards", "ID Cards", "Front & Back on single PDF page", "SCAN", Icons.Default.Badge, Color(0xFFEC4899)),
        DedicatedToolItem("scan_doc", "Document Scan", "Live edge detection camera scanner", "SCAN", Icons.Default.DocumentScanner, Color(0xFF06B6D4)),
        DedicatedToolItem("slides", "Slides", "Presentation slide sequence scan", "SCAN", Icons.Default.Slideshow, Color(0xFF2563EB)),

        DedicatedToolItem("extract_text", "Extract Text", "Extract editable text with AI", "OCR", Icons.Default.AutoAwesome, Color(0xFFA855F7)),
        DedicatedToolItem("ocr_pdf", "OCR PDF", "Extract & export text from PDF pages", "OCR", Icons.Default.PictureAsPdf, Color(0xFFEF4444)),
        DedicatedToolItem("translate_text", "Translate Text", "Multi-language OCR & translation", "OCR", Icons.Default.Translate, Color(0xFF3B82F6)),

        DedicatedToolItem("merge", "Merge PDFs", "Combine multiple PDF files", "PDF", Icons.Default.CallMerge, Color(0xFFEC4899)),
        DedicatedToolItem("split", "Split PDF", "Extract custom page ranges", "PDF", Icons.Default.CallSplit, Color(0xFF0284C7)),
        DedicatedToolItem("compress", "Compress PDF", "Shrink size up to 70%", "PDF", Icons.Default.Compress, Color(0xFF14B8A6)),
        DedicatedToolItem("protect", "Protect PDF", "Encrypt PDF with PIN passcode", "PDF", Icons.Default.Lock, Color(0xFFF59E0B)),
        DedicatedToolItem("unlock", "Unlock PDF", "Remove PDF password protection", "PDF", Icons.Default.LockOpen, Color(0xFF10B981)),
        DedicatedToolItem("watermark", "Watermark PDF", "Stamp custom security text overlay", "PDF", Icons.Default.BrandingWatermark, Color(0xFF0891B2)),
        DedicatedToolItem("rotate", "Rotate Pages", "Adjust page orientation", "PDF", Icons.Default.RotateRight, Color(0xFF6366F1)),
        DedicatedToolItem("delete_pages", "Delete Pages", "Remove unwanted pages", "PDF", Icons.Default.DeleteSweep, Color(0xFFEF4444)),
        DedicatedToolItem("rearrange_pages", "Rearrange Pages", "Reorder PDF page sequence", "PDF", Icons.Default.FormatListNumbered, Color(0xFF8B5CF6)),
        DedicatedToolItem("sign", "Sign PDF", "Draw e-signature onto document", "PDF", Icons.Default.Draw, Color(0xFFEC4899)),

        DedicatedToolItem("pdf_to_jpg", "PDF → JPG", "Render pages as HD image files", "CONVERT", Icons.Default.Image, Color(0xFFEC4899)),
        DedicatedToolItem("img2pdf", "JPG → PDF", "Combine photos into single PDF", "CONVERT", Icons.Default.PictureAsPdf, Color(0xFF0EA5E9)),
        DedicatedToolItem("word_to_pdf", "Word → PDF", "Render DOCX / TXT into PDF", "CONVERT", Icons.Default.Description, Color(0xFF1D4ED8)),
        DedicatedToolItem("excel_to_pdf", "Excel → PDF", "Export XLSX / CSV to PDF", "CONVERT", Icons.Default.TableChart, Color(0xFF059669)),

        DedicatedToolItem("youtube_notes", "YouTube Notes", "Lecture link se notes: PDF, Word, PPT", "AI & OCR", Icons.Default.AutoAwesome, Color(0xFFFF0000)),
        DedicatedToolItem("extract_pages", "Extract Pages", "Keep only the pages you pick", "PDF", Icons.Default.ContentCut, Color(0xFF0EA5E9)),
        DedicatedToolItem("page_numbers", "Page Numbers", "Add numbers to every page", "PDF", Icons.Default.FormatListNumbered, Color(0xFF8B5CF6)),
        DedicatedToolItem("crop_pdf", "Crop PDF", "Trim page margins", "PDF", Icons.Default.Crop, Color(0xFFA855F7)),
        DedicatedToolItem("repair_pdf", "Repair PDF", "Recover a damaged PDF", "PDF", Icons.Default.Build, Color(0xFF84CC16)),
        DedicatedToolItem("edit_pdf", "Edit PDF", "Draw, add text, highlight", "PDF", Icons.Default.Edit, Color(0xFFEC4899)),
        DedicatedToolItem("pdf_forms", "PDF Forms", "Fill forms and checkboxes", "PDF", Icons.Default.Description, Color(0xFF6366F1)),
        DedicatedToolItem("compare_pdf", "Compare PDF", "See what changed between two PDFs", "PDF", Icons.Default.Compare, Color(0xFF3B82F6)),
        DedicatedToolItem("redact_pdf", "Redact PDF", "Permanently black out private text", "PDF", Icons.Default.VisibilityOff, Color(0xFF111827)),
        DedicatedToolItem("pdf_to_ppt", "PDF → PowerPoint", "Every page becomes a slide", "PDF", Icons.Default.Slideshow, Color(0xFFF97316)),
        DedicatedToolItem("ppt_to_pdf", "PowerPoint → PDF", "Convert .pptx slides to PDF", "PDF", Icons.Default.Slideshow, Color(0xFFEA580C)),
        DedicatedToolItem("html_to_pdf", "HTML → PDF", "Web page, HTML or text to PDF", "PDF", Icons.Default.Code, Color(0xFFEAB308)),
        DedicatedToolItem("pdf_to_md", "PDF → Markdown", "Headings and lists as .md file", "PDF", Icons.Default.Code, Color(0xFF14B8A6)),
        DedicatedToolItem("ocr_searchable", "OCR PDF (Searchable)", "Make a scanned PDF searchable", "PDF", Icons.Default.AutoAwesome, Color(0xFF22C55E)),
        DedicatedToolItem("ai_summarize", "AI Summarizer", "Key points of any PDF", "PDF", Icons.Default.AutoAwesome, Color(0xFF7C3AED)),
        DedicatedToolItem("translate_pdf", "Translate PDF", "Translate a PDF to another language", "PDF", Icons.Default.Translate, Color(0xFF8B5CF6))
    )

    // Tools are grouped by the kind of file they work with.
    val categoryOverrides = mapOf(
        "merge" to "PDF", "split" to "PDF", "extract_pages" to "PDF", "delete_pages" to "PDF",
        "rearrange_pages" to "PDF", "rotate" to "PDF", "crop_pdf" to "PDF", "page_numbers" to "PDF",
        "watermark" to "PDF", "sign" to "PDF", "compress" to "PDF", "repair_pdf" to "PDF",
        "edit_pdf" to "PDF", "pdf_forms" to "PDF", "compare_pdf" to "PDF",
        "protect" to "PDF SECURITY", "unlock" to "PDF SECURITY", "redact_pdf" to "PDF SECURITY",
        "pdf_to_excel" to "EXCEL", "excel_to_pdf" to "EXCEL",
        "pdf_to_word" to "WORD", "word_to_pdf" to "WORD", "text2pdf" to "WORD",
        "pdf_to_ppt" to "POWERPOINT", "ppt_to_pdf" to "POWERPOINT",
        "img2pdf" to "IMAGES", "pdf_to_jpg" to "IMAGES", "collage" to "IMAGES", "id_photo_maker" to "IMAGES",
        "smart_eraser" to "IMAGES", "count_cam" to "IMAGES", "timestamp" to "IMAGES",
        "html_to_pdf" to "WEB & TEXT", "pdf_to_md" to "WEB & TEXT",
        "ocr_pdf" to "AI & OCR", "ocr_searchable" to "AI & OCR", "extract_text" to "AI & OCR",
        "translate_text" to "AI & OCR", "question_set" to "AI & OCR", "ai_summarize" to "AI & OCR",
        "translate_pdf" to "AI & OCR", "youtube_notes" to "AI & OCR",
        "scan_doc" to "SCAN", "slides" to "SCAN", "book" to "SCAN", "whiteboard" to "SCAN",
        "id_cards" to "SCAN", "business_card" to "SCAN",
        "scan_code" to "UTILITIES"
    )
    val allTools = baseTools.map { t ->
        val c = categoryOverrides[t.id]
        val renamed = if (t.id == "ocr_pdf") t.copy(title = "PDF → Text (OCR)", description = "Read text from scanned PDFs") else t
        if (c != null) renamed.copy(category = c) else renamed
    }
    val categoryOrder = listOf("PDF", "PDF SECURITY", "EXCEL", "WORD", "POWERPOINT", "IMAGES", "WEB & TEXT", "AI & OCR", "SCAN", "UTILITIES")
    var selectedCategory by remember { mutableStateOf<String?>(null) }

    var query by remember { mutableStateOf("") }
    val visibleTools = run {
        val q = query.trim()
        val byCategory = if (selectedCategory == null) allTools else allTools.filter { it.category == selectedCategory }
        if (q.isEmpty()) byCategory
        else byCategory.filter { it.title.contains(q, ignoreCase = true) || it.description.contains(q, ignoreCase = true) }
    }
    val groupedTools = visibleTools.groupBy { it.category }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.background)
            .imePadding()
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 16.dp, vertical = 12.dp)
    ) {
        Text(
            text = "Tools",
            style = MaterialTheme.typography.headlineSmall.copy(fontWeight = FontWeight.Bold),
            color = MaterialTheme.colorScheme.onBackground
        )
        Text(
            text = "Pick a tool. Everything runs directly on your device.",
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )

        Spacer(modifier = Modifier.height(12.dp))

        OutlinedTextField(
            value = query,
            onValueChange = { query = it },
            placeholder = {
                Text(
                    "Search tools (merge, ocr, word, excel, ppt...)",
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    fontSize = 13.sp,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            },
            leadingIcon = {
                Icon(
                    Icons.Default.Search,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.primary
                )
            },
            trailingIcon = {
                if (query.isNotEmpty()) {
                    IconButton(onClick = { query = "" }) {
                        Icon(
                            Icons.Default.Close,
                            contentDescription = "Clear search",
                            tint = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
            },
            singleLine = true,
            keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
            shape = RoundedCornerShape(14.dp),
            colors = OutlinedTextFieldDefaults.colors(
                focusedBorderColor = MaterialTheme.colorScheme.primary,
                unfocusedBorderColor = MaterialTheme.colorScheme.outline,
                focusedContainerColor = MaterialTheme.colorScheme.surface,
                unfocusedContainerColor = MaterialTheme.colorScheme.surface,
                focusedTextColor = MaterialTheme.colorScheme.onSurface,
                unfocusedTextColor = MaterialTheme.colorScheme.onSurface
            ),
            modifier = Modifier.fillMaxWidth()
        )

        Spacer(modifier = Modifier.height(8.dp))

        Row(
            modifier = Modifier
                .fillMaxWidth()
                .horizontalScroll(rememberScrollState()),
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            FilterChip(
                selected = selectedCategory == null,
                onClick = { selectedCategory = null },
                label = { Text("All", fontSize = 13.sp) }
            )
            categoryOrder.forEach { c ->
                FilterChip(
                    selected = selectedCategory == c,
                    onClick = { selectedCategory = if (selectedCategory == c) null else c },
                    label = { Text(c, fontSize = 13.sp) }
                )
            }
        }

        if (visibleTools.isEmpty()) {
            Text(
                text = "No tool found for \"$query\".",
                fontSize = 14.sp,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(vertical = 24.dp)
            )
        }

        categoryOrder.filter { groupedTools.containsKey(it) }.forEach { category ->
            val toolsList = groupedTools[category] ?: emptyList()
            Text(
                text = category,
                fontSize = 13.sp,
                fontWeight = FontWeight.Bold,
                color = MaterialTheme.colorScheme.primary,
                modifier = Modifier.padding(top = 12.dp, bottom = 8.dp)
            )

            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                toolsList.chunked(2).forEach { rowTools ->
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(IntrinsicSize.Min),
                        horizontalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        rowTools.forEach { tool ->
                            Card(
                                shape = RoundedCornerShape(16.dp),
                                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                                modifier = Modifier
                                    .weight(1f)
                                    .fillMaxHeight()
                                    .heightIn(min = 118.dp)
                                    .border(1.dp, MaterialTheme.colorScheme.outline, RoundedCornerShape(16.dp))
                                    .clickable {
                                        when (tool.id) {
                                            "slides", "scan_doc" -> onNavigateToCamera()
                                            "ai_chat" -> onNavigateToAiChat()
                                            else -> activeToolId = tool.id
                                        }
                                    }
                            ) {
                                Column(
                                    modifier = Modifier
                                        .fillMaxSize()
                                        .padding(12.dp),
                                    verticalArrangement = Arrangement.SpaceBetween
                                ) {
                                    Box(
                                        modifier = Modifier
                                            .size(40.dp)
                                            .clip(RoundedCornerShape(10.dp))
                                            .background(tool.color.copy(alpha = 0.15f)),
                                        contentAlignment = Alignment.Center
                                    ) {
                                        Icon(tool.icon, contentDescription = null, tint = tool.color, modifier = Modifier.size(22.dp))
                                    }

                                    Spacer(modifier = Modifier.height(8.dp))

                                    Column {
                                        Text(
                                            tool.title,
                                            fontWeight = FontWeight.Bold,
                                            color = MaterialTheme.colorScheme.onSurface,
                                            fontSize = 14.sp,
                                            maxLines = 2,
                                            overflow = TextOverflow.Ellipsis
                                        )
                                        Spacer(modifier = Modifier.height(2.dp))
                                        Text(
                                            tool.description,
                                            fontSize = 12.sp,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                                            maxLines = 3,
                                            overflow = TextOverflow.Ellipsis
                                        )
                                    }
                                }
                            }
                        }
                        if (rowTools.size == 1) {
                            Spacer(modifier = Modifier.weight(1f))
                        }
                    }
                }
            }
        }

        Spacer(modifier = Modifier.height(24.dp))
    }
}

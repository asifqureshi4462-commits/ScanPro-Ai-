package com.example.ui.screens

import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.net.Uri
import android.provider.ContactsContract
import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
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
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.AutoAwesome
import androidx.compose.material.icons.filled.ContactPhone
import androidx.compose.material.icons.filled.PersonAdd
import androidx.compose.material.icons.filled.PhotoCamera
import androidx.compose.material.icons.filled.PhotoLibrary
import androidx.compose.material.icons.filled.PictureAsPdf
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.data.local.ScannedDocument
import com.example.ui.ScanProViewModel
import com.example.util.OcrPdfMode
import com.example.util.PdfEngine
import com.example.util.ScannedPageData
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.json.JSONObject
import kotlin.math.max

private fun decodeSafeCardBitmap(context: Context, uri: Uri, maxDim: Int = 1600): Bitmap? {
    val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
    context.contentResolver.openInputStream(uri)?.use { stream ->
        BitmapFactory.decodeStream(stream, null, bounds)
    }
    if (bounds.outWidth <= 0 || bounds.outHeight <= 0) return null
    var sample = 1
    val longest = max(bounds.outWidth, bounds.outHeight)
    while (longest / sample > maxDim) sample *= 2
    val opts = BitmapFactory.Options().apply { inSampleSize = sample }
    return context.contentResolver.openInputStream(uri)?.use { stream ->
        BitmapFactory.decodeStream(stream, null, opts)
    }
}

@Composable
fun BusinessCardToolScreen(
    viewModel: ScanProViewModel,
    onBackClicked: () -> Unit,
    onNavigateToDocPreview: (ScannedDocument) -> Unit
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()

    var cardBitmap by remember { mutableStateOf<Bitmap?>(null) }
    var isExtracting by remember { mutableStateOf(false) }
    var isSavingPdf by remember { mutableStateOf(false) }

    var fullName by remember { mutableStateOf("") }
    var jobTitle by remember { mutableStateOf("") }
    var company by remember { mutableStateOf("") }
    var phone by remember { mutableStateOf("") }
    var email by remember { mutableStateOf("") }
    var website by remember { mutableStateOf("") }
    var address by remember { mutableStateOf("") }

    fun analyzeCard(bmp: Bitmap) {
        isExtracting = true
        scope.launch {
            val prompt = """
                Extract all contact fields from this business card image.
                Return ONLY a valid JSON object with these exact keys:
                {"name":"","title":"","company":"","phone":"","email":"","website":"","address":""}
                Do not include markdown code blocks or explanations.
            """.trimIndent()
            val raw = viewModel.geminiService.generateContent(prompt, bmp)
            isExtracting = false

            if (raw.startsWith("⚠️") || raw.startsWith("API Error") || raw.startsWith("Network/AI Error")) {
                Toast.makeText(context, raw, Toast.LENGTH_LONG).show()
                return@launch
            }

            val cleaned = raw
                .replace("```json", "")
                .replace("```", "")
                .trim()
            val jsonStart = cleaned.indexOf('{')
            val jsonEnd = cleaned.lastIndexOf('}')
            val parsed = if (jsonStart >= 0 && jsonEnd > jsonStart) {
                runCatching { JSONObject(cleaned.substring(jsonStart, jsonEnd + 1)) }.getOrNull()
            } else null

            if (parsed != null) {
                fullName = parsed.optString("name", "")
                jobTitle = parsed.optString("title", "")
                company = parsed.optString("company", "")
                phone = parsed.optString("phone", "")
                email = parsed.optString("email", "")
                website = parsed.optString("website", "")
                address = parsed.optString("address", "")
                Toast.makeText(context, "Contact details extracted!", Toast.LENGTH_SHORT).show()
            } else {
                Toast.makeText(context, "Could not parse fields cleanly; you can edit below.", Toast.LENGTH_SHORT).show()
            }
        }
    }

    val cameraLauncher = rememberLauncherForActivityResult(ActivityResultContracts.TakePicturePreview()) { bmp ->
        if (bmp != null) {
            cardBitmap = bmp
            analyzeCard(bmp)
        }
    }

    val galleryLauncher = rememberLauncherForActivityResult(ActivityResultContracts.GetContent()) { uri ->
        if (uri != null) {
            scope.launch(Dispatchers.IO) {
                val bmp = decodeSafeCardBitmap(context, uri)
                withContext(Dispatchers.Main) {
                    if (bmp != null) {
                        cardBitmap = bmp
                        analyzeCard(bmp)
                    }
                }
            }
        }
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.background)
            .navigationBarsPadding()
            .imePadding()
    ) {
        ToolHeader(
            title = "Business Card Scanner",
            description = "Extract contact info & save directly to Contacts",
            icon = Icons.Default.ContactPhone,
            iconColor = Color(0xFF0EA5E9),
            onBackClicked = onBackClicked
        )

        Column(
            modifier = Modifier
                .weight(1f)
                .verticalScroll(rememberScrollState())
                .padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Card(
                shape = RoundedCornerShape(16.dp),
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                modifier = Modifier
                    .fillMaxWidth()
                    .border(1.dp, MaterialTheme.colorScheme.outline, RoundedCornerShape(16.dp))
            ) {
                Column(
                    modifier = Modifier.padding(14.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp),
                    horizontalAlignment = Alignment.CenterHorizontally
                ) {
                    cardBitmap?.let { bmp ->
                        Image(
                            bitmap = bmp.asImageBitmap(),
                            contentDescription = "Business Card",
                            contentScale = ContentScale.Crop,
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(150.dp)
                                .clip(RoundedCornerShape(10.dp))
                        )
                    }

                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        Button(
                            onClick = { cameraLauncher.launch(null) },
                            enabled = !isExtracting,
                            modifier = Modifier.weight(1f)
                        ) {
                            Icon(Icons.Default.PhotoCamera, contentDescription = null, modifier = Modifier.size(16.dp))
                            Spacer(modifier = Modifier.width(6.dp))
                            Text("Camera", fontSize = 12.sp, fontWeight = FontWeight.Bold)
                        }
                        OutlinedButton(
                            onClick = { galleryLauncher.launch("image/*") },
                            enabled = !isExtracting,
                            modifier = Modifier.weight(1f)
                        ) {
                            Icon(Icons.Default.PhotoLibrary, contentDescription = null, modifier = Modifier.size(16.dp))
                            Spacer(modifier = Modifier.width(6.dp))
                            Text("Gallery", fontSize = 12.sp, fontWeight = FontWeight.Bold)
                        }
                    }

                    if (cardBitmap != null) {
                        OutlinedButton(
                            onClick = { cardBitmap?.let { analyzeCard(it) } },
                            enabled = !isExtracting,
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            if (isExtracting) {
                                CircularProgressIndicator(modifier = Modifier.size(16.dp), strokeWidth = 2.dp)
                                Spacer(modifier = Modifier.width(8.dp))
                                Text("Extracting contact details...")
                            } else {
                                Icon(Icons.Default.AutoAwesome, contentDescription = null, modifier = Modifier.size(16.dp))
                                Spacer(modifier = Modifier.width(6.dp))
                                Text("Re-extract with AI", fontWeight = FontWeight.Bold)
                            }
                        }
                    }
                }
            }

            OutlinedTextField(value = fullName, onValueChange = { fullName = it }, label = { Text("Full Name") }, singleLine = true, modifier = Modifier.fillMaxWidth())
            OutlinedTextField(value = jobTitle, onValueChange = { jobTitle = it }, label = { Text("Job Title") }, singleLine = true, modifier = Modifier.fillMaxWidth())
            OutlinedTextField(value = company, onValueChange = { company = it }, label = { Text("Company") }, singleLine = true, modifier = Modifier.fillMaxWidth())
            OutlinedTextField(value = phone, onValueChange = { phone = it }, label = { Text("Phone Number") }, singleLine = true, modifier = Modifier.fillMaxWidth())
            OutlinedTextField(value = email, onValueChange = { email = it }, label = { Text("Email Address") }, singleLine = true, modifier = Modifier.fillMaxWidth())
            OutlinedTextField(value = website, onValueChange = { website = it }, label = { Text("Website") }, singleLine = true, modifier = Modifier.fillMaxWidth())
            OutlinedTextField(value = address, onValueChange = { address = it }, label = { Text("Address") }, modifier = Modifier.fillMaxWidth())

            Spacer(modifier = Modifier.height(4.dp))

            Button(
                onClick = {
                    val intent = Intent(ContactsContract.Intents.Insert.ACTION).apply {
                        type = ContactsContract.RawContacts.CONTENT_TYPE
                        if (fullName.isNotBlank()) putExtra(ContactsContract.Intents.Insert.NAME, fullName)
                        if (company.isNotBlank()) putExtra(ContactsContract.Intents.Insert.COMPANY, company)
                        if (jobTitle.isNotBlank()) putExtra(ContactsContract.Intents.Insert.JOB_TITLE, jobTitle)
                        if (phone.isNotBlank()) putExtra(ContactsContract.Intents.Insert.PHONE, phone)
                        if (email.isNotBlank()) putExtra(ContactsContract.Intents.Insert.EMAIL, email)
                        if (address.isNotBlank()) putExtra(ContactsContract.Intents.Insert.POSTAL, address)
                        if (website.isNotBlank()) putExtra(ContactsContract.Intents.Insert.NOTES, "Website: $website")
                    }
                    runCatching { context.startActivity(intent) }.onFailure {
                        Toast.makeText(context, "Could not open Contacts app", Toast.LENGTH_SHORT).show()
                    }
                },
                enabled = fullName.isNotBlank() || phone.isNotBlank() || email.isNotBlank(),
                shape = RoundedCornerShape(12.dp),
                modifier = Modifier
                    .fillMaxWidth()
                    .height(50.dp)
            ) {
                Icon(Icons.Default.PersonAdd, contentDescription = null)
                Spacer(modifier = Modifier.width(8.dp))
                Text("Save to Phone Contacts", fontWeight = FontWeight.Bold)
            }

            if (cardBitmap != null) {
                OutlinedButton(
                    onClick = {
                        val bmp = cardBitmap ?: return@OutlinedButton
                        isSavingPdf = true
                        val summary = buildString {
                            if (fullName.isNotBlank()) appendLine("Name: $fullName")
                            if (jobTitle.isNotBlank()) appendLine("Title: $jobTitle")
                            if (company.isNotBlank()) appendLine("Company: $company")
                            if (phone.isNotBlank()) appendLine("Phone: $phone")
                            if (email.isNotBlank()) appendLine("Email: $email")
                            if (website.isNotBlank()) appendLine("Website: $website")
                            if (address.isNotBlank()) appendLine("Address: $address")
                        }.trim()

                        scope.launch(Dispatchers.IO) {
                            val titleBase = fullName.ifBlank { "Business_Card" }.replace(Regex("\\s+"), "_")
                            val pdfFile = PdfEngine.createPdfWithOcr(
                                context = context,
                                pages = listOf(ScannedPageData(bmp, summary, 1)),
                                title = titleBase,
                                ocrMode = OcrPdfMode.SEARCHABLE_OVERLAY,
                                outputFileName = "${titleBase}_${System.currentTimeMillis()}.pdf"
                            )
                            val doc = ScannedDocument(
                                title = pdfFile.name,
                                filePath = pdfFile.absolutePath,
                                fileType = "PDF",
                                fileSizeBytes = pdfFile.length(),
                                pageCount = 1,
                                category = "Documents",
                                extractedText = summary
                            )
                            viewModel.addNewDocument(doc)
                            withContext(Dispatchers.Main) {
                                isSavingPdf = false
                                Toast.makeText(context, "Saved searchable card PDF to Vault!", Toast.LENGTH_SHORT).show()
                                onNavigateToDocPreview(doc)
                            }
                        }
                    },
                    enabled = !isSavingPdf,
                    shape = RoundedCornerShape(12.dp),
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(48.dp)
                ) {
                    if (isSavingPdf) {
                        CircularProgressIndicator(modifier = Modifier.size(18.dp), strokeWidth = 2.dp)
                    } else {
                        Icon(Icons.Default.PictureAsPdf, contentDescription = null)
                        Spacer(modifier = Modifier.width(8.dp))
                        Text("Save Searchable Card PDF", fontWeight = FontWeight.Bold)
                    }
                }
            }
        }
    }
}

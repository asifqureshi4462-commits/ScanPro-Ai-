package com.example.util

import android.graphics.Bitmap
import com.google.mlkit.vision.common.InputImage
import com.google.mlkit.vision.text.TextRecognition
import com.google.mlkit.vision.text.devanagari.DevanagariTextRecognizerOptions
import com.google.mlkit.vision.text.latin.TextRecognizerOptions
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withContext
import kotlin.coroutines.resume

object MlKitOcrHelper {

    private val devanagariLanguages = setOf("hindi", "marathi", "sanskrit", "nepali")
    private val latinLanguages = setOf(
        "english", "spanish", "french", "german", "italian", "portuguese", "dutch",
        "indonesian", "turkish", "polish", "swedish", "romanian", "czech", "malay"
    )

    /** ML Kit offline OCR sirf Latin aur Devanagari scripts support karta hai (Urdu/Arabic nahi). */
    fun isOfflineSupported(languageName: String): Boolean {
        val l = languageName.trim().lowercase()
        return l in devanagariLanguages || l in latinLanguages
    }

    /** On-device OCR. Error par text nahi, Result.failure return hota hai (taake error document me save na ho). */
    suspend fun recognize(bitmap: Bitmap, languageName: String = "English"): Result<String> =
        withContext(Dispatchers.IO) {
            try {
                val l = languageName.trim().lowercase()
                val recognizer = if (l in devanagariLanguages) {
                    TextRecognition.getClient(DevanagariTextRecognizerOptions.Builder().build())
                } else {
                    TextRecognition.getClient(TextRecognizerOptions.DEFAULT_OPTIONS)
                }
                val image = InputImage.fromBitmap(bitmap, 0)
                val text = suspendCancellableCoroutine<Result<String>> { cont ->
                    recognizer.process(image)
                        .addOnSuccessListener { vt -> if (cont.isActive) cont.resume(Result.success(vt.text.trim())) }
                        .addOnFailureListener { e -> if (cont.isActive) cont.resume(Result.failure(e)) }
                    cont.invokeOnCancellation { runCatching { recognizer.close() } }
                }
                runCatching { recognizer.close() }
                text
            } catch (e: Exception) {
                Result.failure(e)
            }
        }
}

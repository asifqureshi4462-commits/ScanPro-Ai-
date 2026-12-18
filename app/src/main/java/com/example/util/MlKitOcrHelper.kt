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

    /**
     * Runs 100% On-Device, Offline OCR using Google ML Kit.
     * Automatically supports Latin scripts (English, Spanish, French, German, etc.)
     * and Devanagari scripts (Hindi, Marathi, Sanskrit, Nepali).
     */
    suspend fun recognizeTextOffline(bitmap: Bitmap, languageName: String = "English"): String = withContext(Dispatchers.IO) {
        val isDevanagari = languageName.equals("Hindi", ignoreCase = true) ||
            languageName.equals("Sanskrit", ignoreCase = true) ||
            languageName.equals("Marathi", ignoreCase = true)

        val recognizer = if (isDevanagari) {
            TextRecognition.getClient(DevanagariTextRecognizerOptions.Builder().build())
        } else {
            TextRecognition.getClient(TextRecognizerOptions.DEFAULT_OPTIONS)
        }

        val image = InputImage.fromBitmap(bitmap, 0)

        suspendCancellableCoroutine { cont ->
            recognizer.process(image)
                .addOnSuccessListener { visionText ->
                    val resultText = visionText.text.trim()
                    if (cont.isActive) cont.resume(resultText)
                }
                .addOnFailureListener { e ->
                    if (cont.isActive) {
                        cont.resume("Offline OCR Error: ${e.message ?: "Could not recognize text"}")
                    }
                }
        }
    }
}

package com.example.util

import android.app.Activity
import android.content.ActivityNotFoundException
import android.content.Intent
import android.speech.RecognizerIntent
import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.runtime.Composable
import androidx.compose.ui.platform.LocalContext
import java.util.Locale

fun languageNameToSpeechLocale(languageName: String): String {
    return when (languageName.trim().lowercase(Locale.US)) {
        "hindi" -> "hi-IN"
        "urdu" -> "ur-PK"
        "spanish" -> "es-ES"
        "french" -> "fr-FR"
        "german" -> "de-DE"
        "arabic" -> "ar-SA"
        "japanese" -> "ja-JP"
        else -> Locale.getDefault().toLanguageTag()
    }
}

@Composable
fun rememberVoiceInputLauncher(
    languageName: String = "English",
    prompt: String = "Speak now...",
    onResult: (String) -> Unit
): () -> Unit {
    val context = LocalContext.current
    val launcher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.StartActivityForResult()
    ) { result ->
        if (result.resultCode == Activity.RESULT_OK) {
            val spoken = result.data
                ?.getStringArrayListExtra(RecognizerIntent.EXTRA_RESULTS)
                ?.firstOrNull()
                ?.trim()
            if (!spoken.isNullOrEmpty()) {
                onResult(spoken)
            }
        }
    }

    return {
        val intent = Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH).apply {
            putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL, RecognizerIntent.LANGUAGE_MODEL_FREE_FORM)
            putExtra(RecognizerIntent.EXTRA_LANGUAGE, languageNameToSpeechLocale(languageName))
            putExtra(RecognizerIntent.EXTRA_PROMPT, prompt)
        }
        try {
            launcher.launch(intent)
        } catch (_: ActivityNotFoundException) {
            Toast.makeText(context, "Voice typing is not available on this device.", Toast.LENGTH_SHORT).show()
        }
    }
}

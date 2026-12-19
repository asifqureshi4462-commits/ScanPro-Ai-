package com.example.data.ai

import android.content.Context
import android.content.SharedPreferences
import android.graphics.Bitmap
import android.os.Handler
import android.os.Looper
import android.widget.Toast
import com.example.util.MlKitOcrHelper
import android.util.Base64
import com.example.util.SecurityHelper
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.withContext
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import org.json.JSONArray
import org.json.JSONObject
import java.io.ByteArrayOutputStream
import java.io.IOException
import java.util.concurrent.TimeUnit
import kotlin.math.max

enum class AiProvider(
    val displayName: String,
    val defaultModel: String,
    val keyHint: String,
    val presetModels: List<String>
) {
    OPENROUTER(
        displayName = "OpenRouter",
        defaultModel = "openrouter/free",
        keyHint = "sk-or-v1-...",
        presetModels = listOf(
            "openrouter/free",
            "google/gemma-3-27b-it:free",
            "qwen/qwen2.5-vl-72b-instruct:free",
            "meta-llama/llama-3.3-70b-instruct:free",
            "mistralai/mistral-small-3.1-24b-instruct:free"
        )
    ),
    GEMINI(
        displayName = "Google Gemini",
        defaultModel = "gemini-2.5-flash",
        keyHint = "AIzaSy...",
        presetModels = listOf(
            "gemini-2.5-flash",
            "gemini-2.5-pro",
            "gemini-2.0-flash"
        )
    ),
    OPENAI(
        displayName = "ChatGPT (OpenAI)",
        defaultModel = "gpt-4o-mini",
        keyHint = "sk-proj-...",
        presetModels = listOf(
            "gpt-4o-mini",
            "gpt-4o",
            "gpt-4.1-mini"
        )
    ),
    CLAUDE(
        displayName = "Claude AI (Anthropic)",
        defaultModel = "claude-3-5-haiku-latest",
        keyHint = "sk-ant-...",
        presetModels = listOf(
            "claude-3-5-haiku-latest",
            "claude-3-5-sonnet-latest",
            "claude-3-7-sonnet-latest"
        )
    )
}

data class AiConfig(
    val provider: AiProvider = AiProvider.OPENROUTER,
    val model: String = AiProvider.OPENROUTER.defaultModel,
    val apiKey: String = ""
)

class GeminiService {

    private val client = OkHttpClient.Builder()
        .connectTimeout(45, TimeUnit.SECONDS)
        .readTimeout(60, TimeUnit.SECONDS)
        .writeTimeout(45, TimeUnit.SECONDS)
        .build()

    private var prefs: SharedPreferences? = null
    private var appCtx: Context? = null
    private var securePrefs: SharedPreferences? = null

    private val _config = MutableStateFlow(AiConfig())
    val config: StateFlow<AiConfig> = _config.asStateFlow()

    fun init(context: Context) {
        if (prefs != null) return
        val appContext = context.applicationContext
        appCtx = appContext
        val sp = appContext.getSharedPreferences("scanpro_ai_prefs", Context.MODE_PRIVATE)
        val secSp = SecurityHelper.getSecurePrefs(appContext)
        prefs = sp
        securePrefs = secSp

        // Migrate plain-text keys from legacy SharedPreferences to hardware-backed EncryptedSharedPreferences
        AiProvider.values().forEach { p ->
            val legacyKey = sp.getString("ai_key_${p.name}", "")?.trim().orEmpty()
            if (legacyKey.isNotEmpty()) {
                secSp.edit().putString("ai_key_${p.name}", legacyKey).apply()
                sp.edit().remove("ai_key_${p.name}").apply()
            }
        }

        val savedProvider = runCatching {
            AiProvider.valueOf(sp.getString("ai_provider", AiProvider.OPENROUTER.name) ?: AiProvider.OPENROUTER.name)
        }.getOrDefault(AiProvider.OPENROUTER)

        val savedModel = sp.getString("ai_model_${savedProvider.name}", savedProvider.defaultModel)
            ?.takeIf { it.isNotBlank() } ?: savedProvider.defaultModel
        val savedKey = getSavedKeyForProvider(savedProvider)

        _config.value = AiConfig(
            provider = savedProvider,
            model = savedModel,
            apiKey = savedKey
        )
    }

    fun getSavedKeyFor(provider: AiProvider): String {
        return getSavedKeyForProvider(provider)
    }

    fun getSavedModelFor(provider: AiProvider): String {
        val sp = prefs ?: return provider.defaultModel
        return sp.getString("ai_model_${provider.name}", provider.defaultModel)
            ?.takeIf { it.isNotBlank() } ?: provider.defaultModel
    }

    private fun getSavedKeyForProvider(provider: AiProvider): String {
        val secSp = securePrefs
        val storedSecure = secSp?.getString("ai_key_${provider.name}", "")?.trim().orEmpty()
        if (storedSecure.isNotEmpty()) return storedSecure

        val legacy = prefs?.getString("ai_key_${provider.name}", "")?.trim().orEmpty()
        if (legacy.isNotEmpty()) {
            secSp?.edit()?.putString("ai_key_${provider.name}", legacy)?.apply()
            prefs?.edit()?.remove("ai_key_${provider.name}")?.apply()
            return legacy
        }
        return ""
    }

    fun saveSettings(provider: AiProvider, model: String, apiKey: String) {
        val cleanModel = model.trim().ifBlank { provider.defaultModel }
        val cleanKey = apiKey.trim()

        prefs?.edit()
            ?.putString("ai_provider", provider.name)
            ?.putString("ai_model_${provider.name}", cleanModel)
            ?.remove("ai_key_${provider.name}")
            ?.apply()

        securePrefs?.edit()
            ?.putString("ai_key_${provider.name}", cleanKey)
            ?.apply()

        _config.value = AiConfig(
            provider = provider,
            model = cleanModel,
            apiKey = cleanKey.ifEmpty { getSavedKeyForProvider(provider) }
        )
    }

    fun isConfigured(): Boolean = _config.value.apiKey.isNotBlank()

    private fun missingKeyMessage(): String {
        val p = _config.value.provider.displayName
        return "⚠️ $p API key set nahi hai.\n\nUpar ⚙️ AI Settings icon par tap karke apni OpenRouter, Gemini, ChatGPT ya Claude API key daalein."
    }

    // -------------------------------------------------------------------------
    // TYPE-SAFE AI OPERATIONS (Return AiResult — Errors never get saved as data)
    // -------------------------------------------------------------------------

    suspend fun extractTextResult(
        bitmap: Bitmap,
        language: String = "English"
    ): AiResult {
        // 1) Pehle on-device (offline, free) OCR, agar ye language support hoti hai
        if (MlKitOcrHelper.isOfflineSupported(language)) {
            val offline = MlKitOcrHelper.recognize(bitmap, language).getOrNull()
            if (!offline.isNullOrBlank()) return AiResult.Success(offline)
        }
        // 2) Warna (ya khali result par) cloud AI fallback
        if (!isConfigured()) return AiResult.Failure(missingKeyMessage())
        val prompt =
            "Extract ALL visible text from this image exactly as it appears in $language, " +
                "preserving line breaks and structure as closely as possible. " +
                "Return ONLY the extracted text with no commentary, no markdown, and no extra formatting."
        return generateContentResult(prompt, bitmap)
    }

    suspend fun extractTableDataResult(bitmap: Bitmap): AiResult = withContext(Dispatchers.IO) {
        if (!isConfigured()) return@withContext AiResult.Failure(missingKeyMessage())

        val prompt = """
            You are an expert document and spreadsheet parser.
            Analyze this document image and extract ALL tables, ledger entries, tabular lists, or structured invoice line items.
            Format the output strictly as valid CSV (Comma-Separated Values).
            - Every row on a new line.
            - Do not include markdown codeblocks (no ```csv or ```).
            - Do not include any explanations, greetings, or notes.
            - Ensure all columns line up logically.
            - Wrap fields containing commas inside double quotes.
        """.trimIndent()

        when (val res = generateContentResult(prompt, bitmap)) {
            is AiResult.Success -> {
                val cleaned = res.text.replace("```csv", "").replace("```", "").trim()
                AiResult.Success(cleaned)
            }
            is AiResult.Failure -> res
        }
    }

    suspend fun extractQuestionSetResult(bitmap: Bitmap): AiResult = withContext(Dispatchers.IO) {
        if (!isConfigured()) return@withContext AiResult.Failure(missingKeyMessage())

        val prompt = """
            You are an expert academic tutor and exam parser.
            Analyze this exam paper, worksheet, or textbook page and extract ALL questions, multiple-choice options (MCQs), problems, and instructions into a clean, well-formatted Question Set.
            Number each question clearly (e.g. Q1., Q2.) and indent options (A, B, C, D).
            Do not include introductory commentary. Return only the structured question set.
        """.trimIndent()

        when (val res = generateContentResult(prompt, bitmap)) {
            is AiResult.Success -> {
                val cleaned = res.text.replace("```markdown", "").replace("```", "").trim()
                AiResult.Success(cleaned)
            }
            is AiResult.Failure -> res
        }
    }

    suspend fun summarizeDocumentResult(text: String): AiResult = withContext(Dispatchers.IO) {
        if (!isConfigured()) return@withContext AiResult.Failure(missingKeyMessage())
        val prompt = """
            Summarize the following document clearly and concisely.
            Keep the result readable, useful, and professional.

            Document:
            $text
        """.trimIndent()
        generateContentResult(prompt, null)
    }

    suspend fun askDocumentQuestionResult(
        context: String,
        question: String
    ): AiResult = withContext(Dispatchers.IO) {
        if (!isConfigured()) return@withContext AiResult.Failure(missingKeyMessage())
        val prompt = if (context.isBlank() || context == "General Document Assistant") {
            question
        } else {
            """
            Use the following document context to answer the user's question.
            If the question is general or the context is short, still give a helpful answer and mention what is in the document.

            Document Context:
            $context

            Question:
            $question
            """.trimIndent()
        }
        generateContentResult(prompt, null)
    }

    suspend fun translateDocumentResult(
        text: String,
        targetLang: String
    ): AiResult = withContext(Dispatchers.IO) {
        if (!isConfigured()) return@withContext AiResult.Failure(missingKeyMessage())
        val prompt = """
            Translate the following text to $targetLang.
            Preserve the meaning and keep the result natural.

            Text:
            $text
        """.trimIndent()
        generateContentResult(prompt, null)
    }

    suspend fun generateContentResult(
        prompt: String,
        bitmap: Bitmap? = null
    ): AiResult = withContext(Dispatchers.IO) {
        val cfg = _config.value
        val key = cfg.apiKey.trim()
        if (key.isEmpty()) return@withContext AiResult.Failure(missingKeyMessage())

        try {
            when (cfg.provider) {
                AiProvider.OPENROUTER -> callOpenAiCompatible(
                    endpoint = "https://openrouter.ai/api/v1/chat/completions",
                    apiKey = key,
                    model = cfg.model,
                    prompt = prompt,
                    bitmap = bitmap,
                    isOpenRouter = true
                )

                AiProvider.OPENAI -> callOpenAiCompatible(
                    endpoint = "https://api.openai.com/v1/chat/completions",
                    apiKey = key,
                    model = cfg.model,
                    prompt = prompt,
                    bitmap = bitmap,
                    isOpenRouter = false
                )

                AiProvider.GEMINI -> callGemini(
                    apiKey = key,
                    model = cfg.model,
                    prompt = prompt,
                    bitmap = bitmap
                )

                AiProvider.CLAUDE -> callClaude(
                    apiKey = key,
                    model = cfg.model,
                    prompt = prompt,
                    bitmap = bitmap
                )
            }
        } catch (e: IOException) {
            AiResult.Failure("Network error: Please check your internet connection.", -1)
        } catch (e: Exception) {
            AiResult.Failure(e.message ?: "Unable to reach ${cfg.provider.displayName}", -1)
        }
    }

    // -------------------------------------------------------------------------
    // COMPATIBILITY BRIDGES (Safe wrappers that never return raw error strings)
    // -------------------------------------------------------------------------

    /** Failure par user ko wajah Toast me dikhata hai (pehle purani screens par error chup chap kho jata tha). */
    private fun notifyFailure(r: AiResult): AiResult {
        if (r is AiResult.Failure) {
            val c = appCtx
            if (c != null) {
                Handler(Looper.getMainLooper()).post {
                    Toast.makeText(c, r.message.take(200), Toast.LENGTH_LONG).show()
                }
            }
        }
        return r
    }

    suspend fun extractTextFromImage(bitmap: Bitmap, language: String = "English"): String =
        notifyFailure(extractTextResult(bitmap, language)).getOrDefault("")

    suspend fun extractTableDataFromImage(bitmap: Bitmap): String =
        notifyFailure(extractTableDataResult(bitmap)).getOrDefault("")

    suspend fun extractQuestionSetFromImage(bitmap: Bitmap): String =
        notifyFailure(extractQuestionSetResult(bitmap)).getOrDefault("")

    suspend fun summarizeDocument(text: String): String =
        notifyFailure(summarizeDocumentResult(text)).getOrDefault("")

    suspend fun askDocumentQuestion(context: String, question: String): String =
        notifyFailure(askDocumentQuestionResult(context, question)).getOrDefault("Could not get an answer from AI.")

    suspend fun translateDocument(text: String, targetLang: String): String =
        notifyFailure(translateDocumentResult(text, targetLang)).getOrDefault("")

    suspend fun generateContent(prompt: String, bitmap: Bitmap? = null): String =
        notifyFailure(generateContentResult(prompt, bitmap)).getOrDefault("")

    // -------------------------------------------------------------------------
    // SECURE PROVIDER IMPLEMENTATIONS
    // -------------------------------------------------------------------------

    private fun callOpenAiCompatible(
        endpoint: String,
        apiKey: String,
        model: String,
        prompt: String,
        bitmap: Bitmap?,
        isOpenRouter: Boolean
    ): AiResult {
        val contentValue: Any = if (bitmap != null) {
            val b64 = bitmapToBase64(bitmap)
            JSONArray().apply {
                put(JSONObject().put("type", "text").put("text", prompt))
                put(
                    JSONObject().put("type", "image_url").put(
                        "image_url",
                        JSONObject().put("url", "data:image/jpeg;base64,$b64")
                    )
                )
            }
        } else {
            prompt
        }

        val messageObj = JSONObject().apply {
            put("role", "user")
            put("content", contentValue)
        }

        val bodyJson = JSONObject().apply {
            put("model", model)
            put("messages", JSONArray().put(messageObj))
        }

        val reqBuilder = Request.Builder()
            .url(endpoint)
            .addHeader("Authorization", "Bearer $apiKey")
            .addHeader("Content-Type", "application/json")
            .post(bodyJson.toString().toRequestBody("application/json".toMediaType()))

        if (isOpenRouter) {
            reqBuilder.addHeader("HTTP-Referer", "https://scanpro.ai")
            reqBuilder.addHeader("X-Title", "ScanPro AI")
        }

        client.newCall(reqBuilder.build()).execute().use { response ->
            val raw = response.body?.string().orEmpty()
            if (!response.isSuccessful) {
                val baseErr = parseErrorMessage(raw, response.code)
                val hint = if (isOpenRouter && bitmap != null && (response.code == 400 || response.code == 404)) {
                    "\nTip: Selected OpenRouter model may not support images. Switch to 'google/gemma-3-27b-it:free' or 'qwen/qwen2.5-vl-72b-instruct:free'."
                } else ""
                return AiResult.Failure("$baseErr$hint", response.code)
            }
            val json = JSONObject(raw)
            val choices = json.optJSONArray("choices")
            if (choices != null && choices.length() > 0) {
                val msg = choices.optJSONObject(0)?.optJSONObject("message")
                val rawContent = msg?.opt("content")
                val text = when (rawContent) {
                    is String -> rawContent.trim()
                    is JSONArray -> buildString {
                        for (i in 0 until rawContent.length()) {
                            val item = rawContent.optJSONObject(i)
                            val t = item?.optString("text", "").orEmpty()
                            if (t.isNotBlank()) append(t).append("\n")
                        }
                    }.trim()
                    else -> msg?.optString("content", "")?.trim().orEmpty()
                }
                if (text.isNotEmpty()) return AiResult.Success(text)
            }
            return AiResult.Failure("Empty response received from AI provider.", response.code)
        }
    }

    private fun callGemini(
        apiKey: String,
        model: String,
        prompt: String,
        bitmap: Bitmap?
    ): AiResult {
        val cleanModel = model.removePrefix("models/")
        // C2 Security Fix: API key sent via header "x-goog-api-key" instead of URL query string
        val url = "https://generativelanguage.googleapis.com/v1beta/models/$cleanModel:generateContent"

        val partsArray = JSONArray().apply {
            put(JSONObject().put("text", prompt))
            if (bitmap != null) {
                put(
                    JSONObject().put(
                        "inlineData",
                        JSONObject().apply {
                            put("mimeType", "image/jpeg")
                            put("data", bitmapToBase64(bitmap))
                        }
                    )
                )
            }
        }

        val jsonBody = JSONObject().put(
            "contents",
            JSONArray().put(JSONObject().put("parts", partsArray))
        )

        val request = Request.Builder()
            .url(url)
            .addHeader("x-goog-api-key", apiKey)
            .addHeader("Content-Type", "application/json")
            .post(jsonBody.toString().toRequestBody("application/json".toMediaType()))
            .build()

        client.newCall(request).execute().use { response ->
            val raw = response.body?.string().orEmpty()
            if (!response.isSuccessful) {
                return AiResult.Failure(parseErrorMessage(raw, response.code), response.code)
            }
            val jsonResponse = JSONObject(raw)
            val candidates = jsonResponse.optJSONArray("candidates")
            if (candidates != null && candidates.length() > 0) {
                val parts = candidates.optJSONObject(0)
                    ?.optJSONObject("content")
                    ?.optJSONArray("parts")
                if (parts != null) {
                    val sb = StringBuilder()
                    for (j in 0 until parts.length()) {
                        val txt = parts.optJSONObject(j)?.optString("text", "")
                        if (!txt.isNullOrBlank()) sb.append(txt).append("\n\n")
                    }
                    val result = sb.toString().trim()
                    if (result.isNotEmpty()) return AiResult.Success(result)
                }
            }
            return AiResult.Failure("Empty response from Gemini.", response.code)
        }
    }

    private fun callClaude(
        apiKey: String,
        model: String,
        prompt: String,
        bitmap: Bitmap?
    ): AiResult {
        val contentArr = JSONArray().apply {
            if (bitmap != null) {
                put(
                    JSONObject().apply {
                        put("type", "image")
                        put(
                            "source",
                            JSONObject().apply {
                                put("type", "base64")
                                put("media_type", "image/jpeg")
                                put("data", bitmapToBase64(bitmap))
                            }
                        )
                    }
                )
            }
            put(JSONObject().put("type", "text").put("text", prompt))
        }

        val jsonBody = JSONObject().apply {
            put("model", model)
            put("max_tokens", 2048)
            put("messages", JSONArray().put(JSONObject().put("role", "user").put("content", contentArr)))
        }

        val request = Request.Builder()
            .url("https://api.anthropic.com/v1/messages")
            .addHeader("x-api-key", apiKey)
            .addHeader("anthropic-version", "2023-06-01")
            .addHeader("Content-Type", "application/json")
            .post(jsonBody.toString().toRequestBody("application/json".toMediaType()))
            .build()

        client.newCall(request).execute().use { response ->
            val raw = response.body?.string().orEmpty()
            if (!response.isSuccessful) {
                return AiResult.Failure(parseErrorMessage(raw, response.code), response.code)
            }
            val json = JSONObject(raw)
            val content = json.optJSONArray("content")
            if (content != null && content.length() > 0) {
                val sb = StringBuilder()
                for (i in 0 until content.length()) {
                    val item = content.optJSONObject(i)
                    if (item?.optString("type") == "text") {
                        sb.append(item.optString("text", ""))
                    }
                }
                val result = sb.toString().trim()
                if (result.isNotEmpty()) return AiResult.Success(result)
            }
            return AiResult.Failure("Empty response from Claude.", response.code)
        }
    }

    private fun parseErrorMessage(raw: String, code: Int): String {
        val msg = runCatching {
            val obj = JSONObject(raw)
            obj.optJSONObject("error")?.optString("message")
                ?: obj.optString("message")
        }.getOrNull()
        return "API Error ($code): ${msg?.takeIf { it.isNotBlank() } ?: "Please verify your API key and selected model."}"
    }

    private fun bitmapToBase64(bitmap: Bitmap): String {
        val maxDim = 1280
        val longest = max(bitmap.width, bitmap.height)
        val scaled = if (longest > maxDim) {
            val scale = maxDim.toFloat() / longest
            Bitmap.createScaledBitmap(
                bitmap,
                max(1, (bitmap.width * scale).toInt()),
                max(1, (bitmap.height * scale).toInt()),
                true
            )
        } else {
            bitmap
        }

        val outputStream = ByteArrayOutputStream()
        scaled.compress(Bitmap.CompressFormat.JPEG, 82, outputStream)
        if (scaled !== bitmap) scaled.recycle()
        val bytes = outputStream.toByteArray()
        return Base64.encodeToString(bytes, Base64.NO_WRAP)
    }
}

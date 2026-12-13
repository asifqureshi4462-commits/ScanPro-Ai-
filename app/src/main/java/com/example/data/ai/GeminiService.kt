package com.example.data.ai

import android.content.Context
import android.content.SharedPreferences
import android.graphics.Bitmap
import android.util.Base64
import com.example.BuildConfig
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

    private val _config = MutableStateFlow(AiConfig())
    val config: StateFlow<AiConfig> = _config.asStateFlow()

    fun init(context: Context) {
        if (prefs != null) return
        val sp = context.applicationContext.getSharedPreferences("scanpro_ai_prefs", Context.MODE_PRIVATE)
        prefs = sp

        val savedProvider = runCatching {
            AiProvider.valueOf(sp.getString("ai_provider", AiProvider.OPENROUTER.name) ?: AiProvider.OPENROUTER.name)
        }.getOrDefault(AiProvider.OPENROUTER)

        val savedModel = sp.getString("ai_model_${savedProvider.name}", savedProvider.defaultModel)
            ?.takeIf { it.isNotBlank() } ?: savedProvider.defaultModel
        val savedKey = getSavedKeyForProvider(savedProvider, sp)

        _config.value = AiConfig(
            provider = savedProvider,
            model = savedModel,
            apiKey = savedKey
        )
    }

    fun getSavedKeyFor(provider: AiProvider): String {
        val sp = prefs ?: return ""
        return getSavedKeyForProvider(provider, sp)
    }

    fun getSavedModelFor(provider: AiProvider): String {
        val sp = prefs ?: return provider.defaultModel
        return sp.getString("ai_model_${provider.name}", provider.defaultModel)
            ?.takeIf { it.isNotBlank() } ?: provider.defaultModel
    }

    private fun getSavedKeyForProvider(provider: AiProvider, sp: SharedPreferences): String {
        val stored = sp.getString("ai_key_${provider.name}", "")?.trim().orEmpty()
        if (stored.isNotEmpty()) return stored

        if (provider == AiProvider.GEMINI) {
            return try {
                val buildKey = BuildConfig.GEMINI_API_KEY
                if (buildKey.isNotBlank() &&
                    buildKey != "MY_GEMINI_API_KEY" &&
                    !buildKey.startsWith("AIzaSyFakeKey")
                ) {
                    buildKey
                } else {
                    ""
                }
            } catch (_: Exception) {
                ""
            }
        }
        return ""
    }

    fun saveSettings(provider: AiProvider, model: String, apiKey: String) {
        val cleanModel = model.trim().ifBlank { provider.defaultModel }
        val cleanKey = apiKey.trim()
        prefs?.edit()
            ?.putString("ai_provider", provider.name)
            ?.putString("ai_model_${provider.name}", cleanModel)
            ?.putString("ai_key_${provider.name}", cleanKey)
            ?.apply()

        _config.value = AiConfig(
            provider = provider,
            model = cleanModel,
            apiKey = cleanKey.ifEmpty {
                prefs?.let { getSavedKeyForProvider(provider, it) }.orEmpty()
            }
        )
    }

    fun isConfigured(): Boolean = _config.value.apiKey.isNotBlank()

    private fun missingKeyMessage(): String {
        val p = _config.value.provider.displayName
        return "⚠️ $p API key set nahi hai.\n\nUpar ⚙️ AI Settings icon par tap karke apni OpenRouter, Gemini, ChatGPT ya Claude API key daalein."
    }

    suspend fun extractTextFromImage(
        bitmap: Bitmap,
        language: String = "English"
    ): String {
        if (!isConfigured()) return missingKeyMessage()
        val prompt =
            "Extract ALL visible text from this image exactly as it appears in $language, " +
                "preserving line breaks and structure as closely as possible. " +
                "Return ONLY the extracted text with no commentary, no markdown, and no extra formatting."
        return generateContent(prompt, bitmap)
    }

    suspend fun extractTableDataFromImage(bitmap: Bitmap): String = withContext(Dispatchers.IO) {
        if (!isConfigured()) return@withContext "Error,Message\n1,\"${missingKeyMessage()}\""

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

        generateContent(prompt, bitmap)
            .replace("```csv", "")
            .replace("```", "")
            .trim()
    }

    suspend fun extractQuestionSetFromImage(bitmap: Bitmap): String = withContext(Dispatchers.IO) {
        if (!isConfigured()) return@withContext missingKeyMessage()

        val prompt = """
            You are an expert academic tutor and exam parser.
            Analyze this exam paper, worksheet, or textbook page and extract ALL questions, multiple-choice options (MCQs), problems, and instructions into a clean, well-formatted Question Set.
            Number each question clearly (e.g. Q1., Q2.) and indent options (A, B, C, D).
            Do not include introductory commentary. Return only the structured question set.
        """.trimIndent()

        generateContent(prompt, bitmap)
            .replace("```markdown", "")
            .replace("```", "")
            .trim()
    }

    suspend fun summarizeDocument(text: String): String = withContext(Dispatchers.IO) {
        if (!isConfigured()) return@withContext missingKeyMessage()
        val prompt = """
            Summarize the following document clearly and concisely.
            Keep the result readable, useful, and professional.

            Document:
            $text
        """.trimIndent()
        generateContent(prompt, null)
    }

    suspend fun askDocumentQuestion(
        context: String,
        question: String
    ): String = withContext(Dispatchers.IO) {
        if (!isConfigured()) return@withContext missingKeyMessage()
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
        generateContent(prompt, null)
    }

    suspend fun translateDocument(
        text: String,
        targetLang: String
    ): String = withContext(Dispatchers.IO) {
        if (!isConfigured()) return@withContext missingKeyMessage()
        val prompt = """
            Translate the following text to $targetLang.
            Preserve the meaning and keep the result natural.

            Text:
            $text
        """.trimIndent()
        generateContent(prompt, null)
    }

    suspend fun generateContent(
        prompt: String,
        bitmap: Bitmap? = null
    ): String = withContext(Dispatchers.IO) {
        val cfg = _config.value
        val key = cfg.apiKey.trim()
        if (key.isEmpty()) return@withContext missingKeyMessage()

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
        } catch (e: Exception) {
            "Network/AI Error: ${e.message ?: "Unable to reach ${cfg.provider.displayName}"}"
        }
    }

    private fun callOpenAiCompatible(
        endpoint: String,
        apiKey: String,
        model: String,
        prompt: String,
        bitmap: Bitmap?,
        isOpenRouter: Boolean
    ): String {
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
                if (isOpenRouter && bitmap != null &&
                    (response.code == 400 || response.code == 404)
                ) {
                    return "$baseErr\n\nTip: Selected OpenRouter model may not support images. Try 'google/gemma-3-27b-it:free' or 'qwen/qwen2.5-vl-72b-instruct:free' in AI Settings."
                }
                return baseErr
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
                if (text.isNotEmpty()) return text
            }
            return "Empty response from AI provider."
        }
    }

    private fun callGemini(
        apiKey: String,
        model: String,
        prompt: String,
        bitmap: Bitmap?
    ): String {
        val cleanModel = model.removePrefix("models/")
        val url = "https://generativelanguage.googleapis.com/v1beta/models/$cleanModel:generateContent?key=$apiKey"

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
            .post(jsonBody.toString().toRequestBody("application/json".toMediaType()))
            .build()

        client.newCall(request).execute().use { response ->
            val raw = response.body?.string().orEmpty()
            if (!response.isSuccessful) {
                return parseErrorMessage(raw, response.code)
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
                    if (result.isNotEmpty()) return result
                }
            }
            return "Empty response from Gemini."
        }
    }

    private fun callClaude(
        apiKey: String,
        model: String,
        prompt: String,
        bitmap: Bitmap?
    ): String {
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
                return parseErrorMessage(raw, response.code)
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
                if (result.isNotEmpty()) return result
            }
            return "Empty response from Claude."
        }
    }

    private fun parseErrorMessage(raw: String, code: Int): String {
        val msg = runCatching {
            val obj = JSONObject(raw)
            obj.optJSONObject("error")?.optString("message")
                ?: obj.optString("message")
        }.getOrNull()
        return "API Error ($code): ${msg?.takeIf { it.isNotBlank() } ?: "Please check your API key and selected model."}"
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

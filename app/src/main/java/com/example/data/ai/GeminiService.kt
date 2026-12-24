package com.example.data.ai

import android.content.Context
import android.content.SharedPreferences
import android.graphics.Bitmap
import android.os.Handler
import android.os.Looper
import android.util.Base64
import android.widget.Toast
import com.example.util.MlKitOcrHelper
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
    GROQ(
        displayName = "Groq",
        defaultModel = "openai/gpt-oss-120b",
        keyHint = "gsk_...",
        presetModels = listOf(
            "openai/gpt-oss-120b",
            "openai/gpt-oss-20b",
            "qwen/qwen3.8-27b"
        )
    ),
    DEEPSEEK(
        displayName = "DeepSeek",
        defaultModel = "deepseek-flash",
        keyHint = "sk-...",
        presetModels = listOf(
            "deepseek-flash",
            "deepseek-v4-pro"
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

    companion object {
        const val MAX_GEMINI_KEYS = 5
    }

    private val client = OkHttpClient.Builder()
        .connectTimeout(45, TimeUnit.SECONDS)
        .readTimeout(60, TimeUnit.SECONDS)
        .writeTimeout(45, TimeUnit.SECONDS)
        .build()

    private val longClient: OkHttpClient by lazy {
        client.newBuilder()
            .readTimeout(6, TimeUnit.MINUTES)
            .callTimeout(8, TimeUnit.MINUTES)
            .build()
    }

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

    fun getSavedKeyFor(provider: AiProvider): String = getSavedKeyForProvider(provider)

    fun getSavedModelFor(provider: AiProvider): String {
        val sp = prefs ?: return provider.defaultModel
        return sp.getString("ai_model_${provider.name}", provider.defaultModel)
            ?.takeIf { it.isNotBlank() } ?: provider.defaultModel
    }

    /** Returns every AI provider that currently has at least one saved API key. */
    fun getConfiguredProviders(): List<AiProvider> {
        return AiProvider.values().filter { p ->
            if (p == AiProvider.GEMINI) getGeminiKeyPool().isNotEmpty()
            else getSavedKeyForProvider(p).isNotBlank()
        }
    }

    /** Saves an API key for a specific provider without changing the main AI Chat active provider. */
    fun saveKeyFor(provider: AiProvider, apiKey: String) {
        val cleanKey = apiKey.trim()
        securePrefs?.edit()
            ?.putString("ai_key_${provider.name}", cleanKey)
            ?.apply()
        prefs?.edit()?.remove("ai_key_${provider.name}")?.apply()

        if (provider == AiProvider.GEMINI) {
            val existingExtra = securePrefs?.getString("gemini_key_pool", "").orEmpty()
                .split("\n")
                .map { it.trim() }
                .filter { it.isNotEmpty() && it != cleanKey }
            val merged = (if (cleanKey.isNotEmpty()) listOf(cleanKey) + existingExtra else existingExtra)
                .distinct()
                .take(MAX_GEMINI_KEYS)
            securePrefs?.edit()?.putString("gemini_key_pool", merged.joinToString("\n"))?.apply()
            synchronized(keyCooldownUntil) {
                keyCooldownUntil.remove(cleanKey)
                keyCooldownUntil.keys.retainAll(merged.toSet())
            }
        }

        val cfg = _config.value
        if (cfg.provider == provider) {
            _config.value = cfg.copy(apiKey = cleanKey)
        }
    }

    /** Saves a preferred model ID for a specific provider without changing the main AI Chat provider. */
    fun saveModelFor(provider: AiProvider, model: String) {
        val cleanModel = model.trim().ifBlank { provider.defaultModel }
        prefs?.edit()?.putString("ai_model_${provider.name}", cleanModel)?.apply()
        val cfg = _config.value
        if (cfg.provider == provider) {
            _config.value = cfg.copy(model = cleanModel)
        }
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

        saveKeyFor(provider, cleanKey)

        _config.value = AiConfig(
            provider = provider,
            model = cleanModel,
            apiKey = cleanKey.ifEmpty { getSavedKeyForProvider(provider) }
        )
    }

    fun isConfigured(): Boolean = _config.value.apiKey.isNotBlank()

    private fun missingKeyMessage(provider: AiProvider = _config.value.provider): String {
        val p = provider.displayName
        return "⚠️ $p API key set nahi hai.\n\nAPI Settings me apni $p API key daalein."
    }

    // -------------------------------------------------------------------------
    // GEMINI KEY POOL
    // -------------------------------------------------------------------------

    data class GeminiKeyStatus(val masked: String, val coolingDownMinutes: Int)

    private val keyCooldownUntil = HashMap<String, Long>()

    @Volatile
    private var lastGoodKey: String? = null

    fun getGeminiKeyPool(): List<String> {
        val sec = securePrefs ?: return emptyList()
        val primary = getSavedKeyForProvider(AiProvider.GEMINI)
        val extra = sec.getString("gemini_key_pool", "").orEmpty().split("\n")
        return (listOf(primary) + extra)
            .map { it.trim() }
            .filter { it.isNotEmpty() }
            .distinct()
            .take(MAX_GEMINI_KEYS)
    }

    fun saveGeminiKeyPool(keys: List<String>) {
        val clean = keys.map { it.trim() }.filter { it.isNotEmpty() }.distinct().take(MAX_GEMINI_KEYS)
        securePrefs?.edit()
            ?.putString("gemini_key_pool", clean.joinToString("\n"))
            ?.putString("ai_key_GEMINI", clean.firstOrNull().orEmpty())
            ?.apply()
        val cfg = _config.value
        if (cfg.provider == AiProvider.GEMINI) {
            _config.value = cfg.copy(apiKey = clean.firstOrNull().orEmpty())
        }
        synchronized(keyCooldownUntil) { keyCooldownUntil.keys.retainAll(clean.toSet()) }
    }

    fun geminiKeyStatus(): List<GeminiKeyStatus> {
        val now = System.currentTimeMillis()
        return getGeminiKeyPool().map { k ->
            val until = synchronized(keyCooldownUntil) { keyCooldownUntil[k] ?: 0L }
            GeminiKeyStatus(maskKey(k), if (until > now) ((until - now) / 60000L + 1L).toInt() else 0)
        }
    }

    private fun maskKey(k: String): String =
        if (k.length <= 10) "\u2022\u2022\u2022\u2022" else k.take(6) + "\u2022\u2022\u2022\u2022" + k.takeLast(4)

    private fun orderedGeminiKeys(): List<String> {
        val pool = getGeminiKeyPool()
        val now = System.currentTimeMillis()
        val ready = ArrayList<String>()
        val cooling = ArrayList<String>()
        synchronized(keyCooldownUntil) {
            pool.forEach { k -> if ((keyCooldownUntil[k] ?: 0L) <= now) ready.add(k) else cooling.add(k) }
            cooling.sortBy { keyCooldownUntil[it] ?: 0L }
        }
        val good = lastGoodKey
        val readyOrdered = if (good != null && ready.contains(good)) listOf(good) + ready.filter { it != good } else ready
        return readyOrdered + cooling
    }

    private fun shouldSwitchKey(f: AiResult.Failure): Boolean {
        val code = f.code ?: -1
        val m = f.message.lowercase()
        return code == 429 || code == 503 || code == 500 || code == 403 ||
            m.contains("quota") || m.contains("resource_exhausted") || m.contains("rate limit") ||
            m.contains("overloaded") || m.contains("api key not valid") || m.contains("api_key_invalid") ||
            m.contains("permission_denied") || m.contains("expired")
    }

    private fun markKeyCooldown(key: String, f: AiResult.Failure) {
        val m = f.message.lowercase()
        val code = f.code ?: -1
        val ms = when {
            m.contains("api key not valid") || m.contains("api_key_invalid") ||
                m.contains("api key expired") || (m.contains("api key") && m.contains("invalid")) -> 24L * 60L * 60L * 1000L
            code == 403 || m.contains("permission_denied") || m.contains("expired") -> 5L * 60L * 1000L
            m.contains("perday") || m.contains("per day") || m.contains("daily") -> 6L * 60L * 60L * 1000L
            code == 503 || code == 500 || m.contains("overloaded") -> 30L * 1000L
            else -> 90L * 1000L
        }
        synchronized(keyCooldownUntil) { keyCooldownUntil[key] = System.currentTimeMillis() + ms }
    }

    private fun runWithGeminiKeys(
        fallbackKey: String,
        onKey: ((Int, Int) -> Unit)? = null,
        call: (String) -> AiResult
    ): AiResult {
        var keys = orderedGeminiKeys()
        if (keys.isEmpty() && fallbackKey.isNotBlank()) keys = listOf(fallbackKey)
        if (keys.isEmpty()) return AiResult.Failure(missingKeyMessage(AiProvider.GEMINI))
        var lastFailure: AiResult.Failure = AiResult.Failure("No Gemini key worked.")
        for (i in keys.indices) {
            val k = keys[i]
            onKey?.invoke(i + 1, keys.size)
            val r = try {
                call(k)
            } catch (_: IOException) {
                return AiResult.Failure("Network error: Please check your internet connection.", -1)
            }
            when (r) {
                is AiResult.Success -> {
                    lastGoodKey = k
                    return r
                }
                is AiResult.Failure -> {
                    lastFailure = r
                    if (!shouldSwitchKey(r)) return r
                    markKeyCooldown(k, r)
                }
            }
        }
        return if (keys.size > 1) {
            AiResult.Failure(
                "Saari ${keys.size} Gemini keys ki limit khatam ho gayi ya key galat hai. " +
                    "Thodi der baad try karein ya nayi key add karein.\n\nAakhri error: ${lastFailure.message}",
                lastFailure.code
            )
        } else {
            lastFailure
        }
    }

    // -------------------------------------------------------------------------
    // MULTI-AI PIPELINE HELPER
    // -------------------------------------------------------------------------

    suspend fun generateTextWithProviderResult(
        provider: AiProvider,
        model: String? = null,
        prompt: String,
        onKey: ((Int, Int) -> Unit)? = null
    ): AiResult = withContext(Dispatchers.IO) {
        val chosenModel = model?.trim()?.takeIf { it.isNotEmpty() } ?: getSavedModelFor(provider)
        try {
            when (provider) {
                AiProvider.GEMINI -> {
                    val models = listOf(chosenModel, "gemini-2.5-flash", "gemini-flash-latest")
                        .map { it.trim() }
                        .filter { it.isNotEmpty() }
                        .distinct()
                    runWithGeminiKeys("", onKey) { key ->
                        var res: AiResult = AiResult.Failure("No Gemini model is available.")
                        for (m in models) {
                            res = callGemini(apiKey = key, model = m, prompt = prompt, bitmap = null, useLongTimeout = true)
                            val f = res as? AiResult.Failure ?: break
                            val notFound = f.code == 404 ||
                                f.message.contains("not found", ignoreCase = true) ||
                                f.message.contains("not supported", ignoreCase = true)
                            if (!notFound) break
                        }
                        res
                    }
                }

                AiProvider.OPENROUTER -> {
                    val key = getSavedKeyForProvider(provider)
                    if (key.isBlank()) return@withContext AiResult.Failure(missingKeyMessage(provider))
                    callOpenAiCompatible(
                        endpoint = "https://openrouter.ai/api/v1/chat/completions",
                        apiKey = key,
                        model = chosenModel,
                        prompt = prompt,
                        bitmap = null,
                        isOpenRouter = true,
                        useLongTimeout = true
                    )
                }

                AiProvider.GROQ -> {
                    val key = getSavedKeyForProvider(provider)
                    if (key.isBlank()) return@withContext AiResult.Failure(missingKeyMessage(provider))
                    callOpenAiCompatible(
                        endpoint = "https://api.groq.com/openai/v1/chat/completions",
                        apiKey = key,
                        model = chosenModel,
                        prompt = prompt,
                        bitmap = null,
                        isOpenRouter = false,
                        useLongTimeout = true
                    )
                }

                AiProvider.DEEPSEEK -> {
                    val key = getSavedKeyForProvider(provider)
                    if (key.isBlank()) return@withContext AiResult.Failure(missingKeyMessage(provider))
                    callOpenAiCompatible(
                        endpoint = "https://api.deepseek.com/chat/completions",
                        apiKey = key,
                        model = chosenModel,
                        prompt = prompt,
                        bitmap = null,
                        isOpenRouter = false,
                        useLongTimeout = true
                    )
                }

                AiProvider.OPENAI -> {
                    val key = getSavedKeyForProvider(provider)
                    if (key.isBlank()) return@withContext AiResult.Failure(missingKeyMessage(provider))
                    callOpenAiCompatible(
                        endpoint = "https://api.openai.com/v1/chat/completions",
                        apiKey = key,
                        model = chosenModel,
                        prompt = prompt,
                        bitmap = null,
                        isOpenRouter = false,
                        useLongTimeout = true
                    )
                }

                AiProvider.CLAUDE -> {
                    val key = getSavedKeyForProvider(provider)
                    if (key.isBlank()) return@withContext AiResult.Failure(missingKeyMessage(provider))
                    callClaude(
                        apiKey = key,
                        model = chosenModel,
                        prompt = prompt,
                        bitmap = null,
                        useLongTimeout = true,
                        maxTokens = 8192
                    )
                }
            }
        } catch (_: IOException) {
            AiResult.Failure("Network error: Please check your internet connection.", -1)
        } catch (e: Exception) {
            AiResult.Failure(e.message ?: "Unable to reach ${provider.displayName}", -1)
        }
    }

    suspend fun generateYoutubeNotesResult(
        youtubeUrl: String,
        prompt: String,
        startSec: Int? = null,
        endSec: Int? = null,
        lowRes: Boolean = false,
        onKey: (Int, Int) -> Unit = { _, _ -> }
    ): AiResult = withContext(Dispatchers.IO) {
        val models = listOf(getSavedModelFor(AiProvider.GEMINI), "gemini-2.5-flash", "gemini-flash-latest")
            .map { it.trim() }
            .filter { it.isNotEmpty() }
            .distinct()
        try {
            runWithGeminiKeys("", onKey) { key ->
                var res: AiResult = AiResult.Failure("No Gemini model is available.")
                for (m in models) {
                    res = callGeminiYoutube(key, m, youtubeUrl, prompt, startSec, endSec, lowRes)
                    if (lowRes && res is AiResult.Failure && res.message.contains("resolution", ignoreCase = true)) {
                        res = callGeminiYoutube(key, m, youtubeUrl, prompt, startSec, endSec, false)
                    }
                    val f = res as? AiResult.Failure ?: break
                    val notFound = f.code == 404 ||
                        f.message.contains("not found", ignoreCase = true) ||
                        f.message.contains("not supported", ignoreCase = true)
                    if (!notFound) break
                }
                res
            }
        } catch (e: Exception) {
            AiResult.Failure(e.message ?: "Could not reach Gemini.", -1)
        }
    }

    suspend fun generateGeminiTextResult(prompt: String): AiResult =
        generateTextWithProviderResult(provider = AiProvider.GEMINI, model = null, prompt = prompt)

    private fun callGeminiYoutube(
        apiKey: String,
        model: String,
        youtubeUrl: String,
        prompt: String,
        startSec: Int?,
        endSec: Int?,
        lowRes: Boolean
    ): AiResult {
        val cleanModel = model.removePrefix("models/")
        val url = "https://generativelanguage.googleapis.com/v1beta/models/$cleanModel:generateContent"
        val videoPart = JSONObject().put("file_data", JSONObject().put("file_uri", youtubeUrl))
        if (startSec != null || endSec != null) {
            val meta = JSONObject()
            if (startSec != null) meta.put("start_offset", "${startSec}s")
            if (endSec != null) meta.put("end_offset", "${endSec}s")
            videoPart.put("video_metadata", meta)
        }
        val parts = JSONArray().put(videoPart).put(JSONObject().put("text", prompt))
        val genConfig = JSONObject().put("temperature", 0.4).put("maxOutputTokens", 16384)
        if (lowRes) genConfig.put("mediaResolution", "MEDIA_RESOLUTION_LOW")
        val body = JSONObject()
            .put("contents", JSONArray().put(JSONObject().put("parts", parts)))
            .put("generationConfig", genConfig)
        val request = Request.Builder()
            .url(url)
            .addHeader("x-goog-api-key", apiKey)
            .addHeader("Content-Type", "application/json")
            .post(body.toString().toRequestBody("application/json".toMediaType()))
            .build()

        longClient.newCall(request).execute().use { response ->
            val raw = response.body?.string().orEmpty()
            if (!response.isSuccessful) {
                return AiResult.Failure(parseErrorMessage(raw, response.code), response.code)
            }
            val json = JSONObject(raw)
            val candidates = json.optJSONArray("candidates")
            if (candidates != null && candidates.length() > 0) {
                val partsOut = candidates.optJSONObject(0)?.optJSONObject("content")?.optJSONArray("parts")
                if (partsOut != null) {
                    val sb = StringBuilder()
                    for (j in 0 until partsOut.length()) {
                        val txt = partsOut.optJSONObject(j)?.optString("text", "")
                        if (!txt.isNullOrBlank()) sb.append(txt)
                    }
                    val result = sb.toString().trim()
                    if (result.isNotEmpty()) return AiResult.Success(result)
                }
            }
            val block = json.optJSONObject("promptFeedback")?.optString("blockReason").orEmpty()
            if (block.isNotEmpty()) {
                return AiResult.Failure("Gemini could not use this video ($block). Try another public video.", response.code)
            }
            return AiResult.Failure(
                "Gemini returned no notes. The video may be private, age-restricted or too long. Try a public video or pick a shorter part.",
                response.code
            )
        }
    }

    // -------------------------------------------------------------------------
    // TYPE-SAFE AI OPERATIONS
    // -------------------------------------------------------------------------

    suspend fun extractTextResult(bitmap: Bitmap, language: String = "English"): AiResult {
        if (MlKitOcrHelper.isOfflineSupported(language)) {
            val offline = MlKitOcrHelper.recognize(bitmap, language).getOrNull()
            if (!offline.isNullOrBlank()) return AiResult.Success(offline)
        }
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
            is AiResult.Success -> AiResult.Success(res.text.replace("```csv", "").replace("```", "").trim())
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
            is AiResult.Success -> AiResult.Success(res.text.replace("```markdown", "").replace("```", "").trim())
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

    suspend fun askDocumentQuestionResult(context: String, question: String): AiResult = withContext(Dispatchers.IO) {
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

    suspend fun translateDocumentResult(text: String, targetLang: String): AiResult = withContext(Dispatchers.IO) {
        if (!isConfigured()) return@withContext AiResult.Failure(missingKeyMessage())
        val prompt = """
            Translate the following text to $targetLang.
            Preserve the meaning and keep the result natural.

            Text:
            $text
        """.trimIndent()
        generateContentResult(prompt, null)
    }

    suspend fun generateContentResult(prompt: String, bitmap: Bitmap? = null): AiResult = withContext(Dispatchers.IO) {
        val cfg = _config.value
        val key = cfg.apiKey.trim()
        if (key.isEmpty()) return@withContext AiResult.Failure(missingKeyMessage())
        try {
            when (cfg.provider) {
                AiProvider.OPENROUTER -> callOpenAiCompatible(
                    "https://openrouter.ai/api/v1/chat/completions", key, cfg.model, prompt, bitmap, isOpenRouter = true
                )
                AiProvider.GROQ -> callOpenAiCompatible(
                    "https://api.groq.com/openai/v1/chat/completions", key, cfg.model, prompt, bitmap, isOpenRouter = false
                )
                AiProvider.DEEPSEEK -> callOpenAiCompatible(
                    "https://api.deepseek.com/chat/completions", key, cfg.model, prompt, bitmap, isOpenRouter = false
                )
                AiProvider.OPENAI -> callOpenAiCompatible(
                    "https://api.openai.com/v1/chat/completions", key, cfg.model, prompt, bitmap, isOpenRouter = false
                )
                AiProvider.GEMINI -> runWithGeminiKeys(key) { k ->
                    callGemini(k, cfg.model, prompt, bitmap)
                }
                AiProvider.CLAUDE -> callClaude(key, cfg.model, prompt, bitmap)
            }
        } catch (_: IOException) {
            AiResult.Failure("Network error: Please check your internet connection.", -1)
        } catch (e: Exception) {
            AiResult.Failure(e.message ?: "Unable to reach ${cfg.provider.displayName}", -1)
        }
    }

    // -------------------------------------------------------------------------
    // COMPATIBILITY BRIDGES
    // -------------------------------------------------------------------------

    private fun notifyFailure(r: AiResult): AiResult {
        if (r is AiResult.Failure) {
            appCtx?.let { c ->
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
    // PROVIDER IMPLEMENTATIONS
    // -------------------------------------------------------------------------

    private fun callOpenAiCompatible(
        endpoint: String,
        apiKey: String,
        model: String,
        prompt: String,
        bitmap: Bitmap?,
        isOpenRouter: Boolean,
        useLongTimeout: Boolean = false
    ): AiResult {
        val contentValue: Any = if (bitmap != null) {
            val b64 = bitmapToBase64(bitmap)
            JSONArray().apply {
                put(JSONObject().put("type", "text").put("text", prompt))
                put(JSONObject().put("type", "image_url").put("image_url", JSONObject().put("url", "data:image/jpeg;base64,$b64")))
            }
        } else prompt

        val messageObj = JSONObject().put("role", "user").put("content", contentValue)
        val bodyJson = JSONObject().put("model", model).put("messages", JSONArray().put(messageObj))

        val reqBuilder = Request.Builder()
            .url(endpoint)
            .addHeader("Authorization", "Bearer $apiKey")
            .addHeader("Content-Type", "application/json")
            .post(bodyJson.toString().toRequestBody("application/json".toMediaType()))

        if (isOpenRouter) {
            reqBuilder.addHeader("HTTP-Referer", "https://scanpro.ai")
            reqBuilder.addHeader("X-Title", "ScanPro AI")
        }

        val http = if (useLongTimeout) longClient else client
        http.newCall(reqBuilder.build()).execute().use { response ->
            val raw = response.body?.string().orEmpty()
            if (!response.isSuccessful) {
                val baseErr = parseErrorMessage(raw, response.code)
                val hint = if (isOpenRouter && bitmap != null && (response.code == 400 || response.code == 404)) {
                    "\nTip: Selected OpenRouter model may not support images. Switch to 'google/gemma-3-27b-it:free' or 'qwen/qwen2.5-vl-72b-instruct:free'."
                } else ""
                return AiResult.Failure("$baseErr$hint", response.code)
            }
            val choices = JSONObject(raw).optJSONArray("choices")
            if (choices != null && choices.length() > 0) {
                val msg = choices.optJSONObject(0)?.optJSONObject("message")
                val rawContent = msg?.opt("content")
                val text = when (rawContent) {
                    is String -> rawContent.trim()
                    is JSONArray -> buildString {
                        for (i in 0 until rawContent.length()) {
                            val t = rawContent.optJSONObject(i)?.optString("text", "").orEmpty()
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
        bitmap: Bitmap?,
        useLongTimeout: Boolean = false
    ): AiResult {
        val cleanModel = model.removePrefix("models/")
        val url = "https://generativelanguage.googleapis.com/v1beta/models/$cleanModel:generateContent"
        val partsArray = JSONArray().apply {
            put(JSONObject().put("text", prompt))
            if (bitmap != null) {
                put(
                    JSONObject().put(
                        "inlineData",
                        JSONObject().put("mimeType", "image/jpeg").put("data", bitmapToBase64(bitmap))
                    )
                )
            }
        }
        val jsonBody = JSONObject().put("contents", JSONArray().put(JSONObject().put("parts", partsArray)))
        val request = Request.Builder()
            .url(url)
            .addHeader("x-goog-api-key", apiKey)
            .addHeader("Content-Type", "application/json")
            .post(jsonBody.toString().toRequestBody("application/json".toMediaType()))
            .build()

        val http = if (useLongTimeout) longClient else client
        http.newCall(request).execute().use { response ->
            val raw = response.body?.string().orEmpty()
            if (!response.isSuccessful) {
                return AiResult.Failure(parseErrorMessage(raw, response.code), response.code)
            }
            val candidates = JSONObject(raw).optJSONArray("candidates")
            if (candidates != null && candidates.length() > 0) {
                val parts = candidates.optJSONObject(0)?.optJSONObject("content")?.optJSONArray("parts")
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
        bitmap: Bitmap?,
        useLongTimeout: Boolean = false,
        maxTokens: Int = 2048
    ): AiResult {
        val contentArr = JSONArray().apply {
            if (bitmap != null) {
                put(
                    JSONObject().put("type", "image").put(
                        "source",
                        JSONObject().put("type", "base64").put("media_type", "image/jpeg").put("data", bitmapToBase64(bitmap))
                    )
                )
            }
            put(JSONObject().put("type", "text").put("text", prompt))
        }
        val jsonBody = JSONObject()
            .put("model", model)
            .put("max_tokens", maxTokens)
            .put("messages", JSONArray().put(JSONObject().put("role", "user").put("content", contentArr)))
        val request = Request.Builder()
            .url("https://api.anthropic.com/v1/messages")
            .addHeader("x-api-key", apiKey)
            .addHeader("anthropic-version", "2023-06-01")
            .addHeader("Content-Type", "application/json")
            .post(jsonBody.toString().toRequestBody("application/json".toMediaType()))
            .build()

        val http = if (useLongTimeout) longClient else client
        http.newCall(request).execute().use { response ->
            val raw = response.body?.string().orEmpty()
            if (!response.isSuccessful) {
                return AiResult.Failure(parseErrorMessage(raw, response.code), response.code)
            }
            val content = JSONObject(raw).optJSONArray("content")
            if (content != null && content.length() > 0) {
                val sb = StringBuilder()
                for (i in 0 until content.length()) {
                    val item = content.optJSONObject(i)
                    if (item?.optString("type") == "text") sb.append(item.optString("text", ""))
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
            obj.optJSONObject("error")?.optString("message") ?: obj.optString("message")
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
        } else bitmap
        val outputStream = ByteArrayOutputStream()
        scaled.compress(Bitmap.CompressFormat.JPEG, 82, outputStream)
        if (scaled !== bitmap) scaled.recycle()
        return Base64.encodeToString(outputStream.toByteArray(), Base64.NO_WRAP)
    }
}

package com.example.util

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.util.Base64
import org.json.JSONArray
import org.json.JSONObject
import java.io.ByteArrayOutputStream
import java.net.HttpURLConnection
import java.net.URL
import kotlin.math.max

/** Sends one page to a Gemini image model and returns the cleaned-up picture. Call off the main thread. */
object AiImageEnhancer {
    private val MODELS = listOf("gemini-3.1-flash-image", "gemini-nano-banana-2.1")
    private const val PROMPT = "Restore this scanned page into a clean, sharp, realistic scan. Remove shadows, " +
        "noise and colour cast, and make the paper evenly white. Keep every word, number, logo, stamp, " +
        "signature and the layout exactly as they are. Do not add, remove, translate or rewrite anything."

    fun enhance(source: Bitmap, keys: List<String>): Bitmap {
        require(keys.isNotEmpty()) { "Add a Gemini API key in API Settings first." }
        val s = minOf(1f, 2048f / max(source.width, source.height))
        val input = Bitmap.createScaledBitmap(source, (source.width * s).toInt(), (source.height * s).toInt(), true)
        val bytes = ByteArrayOutputStream().also { input.compress(Bitmap.CompressFormat.JPEG, 92, it) }.toByteArray()
        val image = JSONObject().put("mimeType", "image/jpeg")
            .put("data", Base64.encodeToString(bytes, Base64.NO_WRAP))
        val parts = JSONArray().put(JSONObject().put("text", PROMPT)).put(JSONObject().put("inlineData", image))
        val body = JSONObject()
            .put("contents", JSONArray().put(JSONObject().put("parts", parts)))
            .put("generationConfig", JSONObject().put("responseModalities", JSONArray().put("TEXT").put("IMAGE")))
            .toString()

        var lastError = "No image returned"
        for (model in MODELS) {
            for (key in keys) {
                try {
                    return request(model, key, body)
                } catch (e: Exception) {
                    lastError = e.message ?: lastError
                }
            }
        }
        error(lastError)
    }

    private fun request(model: String, key: String, body: String): Bitmap {
        val url = URL("https://generativelanguage.googleapis.com/v1beta/models/$model:generateContent")
        val conn = url.openConnection() as HttpURLConnection
        try {
            conn.requestMethod = "POST"
            conn.connectTimeout = 20_000
            conn.readTimeout = 120_000
            conn.doOutput = true
            conn.setRequestProperty("Content-Type", "application/json")
            conn.setRequestProperty("x-goog-api-key", key)
            conn.outputStream.use { it.write(body.toByteArray()) }
            if (conn.responseCode != 200) error("Gemini error ${conn.responseCode}")
            val json = JSONObject(conn.inputStream.bufferedReader().use { it.readText() })
            val parts = json.getJSONArray("candidates").getJSONObject(0)
                .getJSONObject("content").getJSONArray("parts")
            for (i in 0 until parts.length()) {
                val data = parts.getJSONObject(i).optJSONObject("inlineData") ?: continue
                val out = Base64.decode(data.getString("data"), Base64.DEFAULT)
                return BitmapFactory.decodeByteArray(out, 0, out.size) ?: error("Invalid image")
            }
            error("No image returned")
        } finally {
            conn.disconnect()
        }
    }
}

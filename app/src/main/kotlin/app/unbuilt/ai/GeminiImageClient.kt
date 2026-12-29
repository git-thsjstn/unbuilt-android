package app.unbuilt.ai

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.add
import kotlinx.serialization.json.addJsonObject
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.put
import kotlinx.serialization.json.putJsonArray
import kotlinx.serialization.json.putJsonObject
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import java.io.IOException
import java.util.Base64
import java.util.concurrent.TimeUnit

/**
 * Raster remixes through Gemini's image models (REST generateContent).
 * The key is sent in the x-goog-api-key header, never in the URL.
 */
class GeminiImageClient(
    private val apiKey: String,
    private val http: OkHttpClient = defaultHttp,
) {
    data class Image(val bytes: ByteArray, val mime: String, val caption: String)

    suspend fun generate(
        model: String,
        prompt: String,
        reference: ByteArray?,
        aspectRatio: String = "4:3",
        imageSize: String = "2K",
    ): Image = withContext(Dispatchers.IO) {
        val body = requestBody(prompt, reference, aspectRatio, imageSize).toString()
        // generateContent is served on v1; fall back to v1beta for models that are only there.
        val text = post("v1", model, body) ?: post("v1beta", model, body)
            ?: throw AiException("Gemini model \"$model\" wasn't found. Check the model name in Settings.", AiException.Kind.BAD_KEY)
        parse(text)
    }

    /** Returns the body on 2xx, null on 404, and throws on anything else. */
    private fun post(version: String, model: String, body: String): String? {
        val req = Request.Builder()
            .url("https://generativelanguage.googleapis.com/$version/models/${model.trim()}:generateContent")
            .header("x-goog-api-key", apiKey)
            .post(body.toRequestBody("application/json".toMediaType()))
            .build()
        try {
            http.newCall(req).execute().use { r ->
                val text = r.body.string()
                if (r.isSuccessful) return text
                if (r.code == 404) return null
                throw httpError(r.code, text)
            }
        } catch (e: IOException) {
            throw AiException("Network problem reaching Gemini. Try again.", AiException.Kind.NETWORK, e)
        }
    }

    companion object {
        private val json = Json { ignoreUnknownKeys = true }

        private val defaultHttp by lazy {
            OkHttpClient.Builder()
                .connectTimeout(20, TimeUnit.SECONDS)
                .readTimeout(180, TimeUnit.SECONDS)
                .writeTimeout(60, TimeUnit.SECONDS)
                .build()
        }

        fun requestBody(prompt: String, reference: ByteArray?, aspectRatio: String, imageSize: String): JsonObject = buildJsonObject {
            putJsonArray("contents") {
                addJsonObject {
                    putJsonArray("parts") {
                        addJsonObject { put("text", prompt) }
                        if (reference != null) addJsonObject {
                            putJsonObject("inline_data") {
                                put("mime_type", "image/jpeg")
                                put("data", Base64.getEncoder().encodeToString(reference))
                            }
                        }
                    }
                }
            }
            putJsonObject("generationConfig") {
                putJsonArray("responseModalities") { add("TEXT"); add("IMAGE") }
                putJsonObject("imageConfig") {
                    put("aspectRatio", aspectRatio)
                    put("imageSize", imageSize)
                }
            }
        }

        fun parse(text: String): Image {
            val root = try { json.parseToJsonElement(text).jsonObject } catch (e: Exception) {
                throw AiException("Gemini returned an unreadable response.", AiException.Kind.BAD_OUTPUT, e)
            }
            root["promptFeedback"]?.jsonObject?.get("blockReason")?.jsonPrimitive?.contentOrNull?.let {
                throw AiException("Gemini blocked this prompt ($it). Try a different style.", AiException.Kind.REFUSED)
            }
            val cand = root["candidates"]?.jsonArray?.firstOrNull()?.jsonObject
                ?: throw AiException("Gemini returned no image.", AiException.Kind.BAD_OUTPUT)
            val parts = cand["content"]?.jsonObject?.get("parts")?.jsonArray.orEmpty()
            var caption = ""
            for (p in parts) {
                val o = p.jsonObject
                o["text"]?.jsonPrimitive?.contentOrNull?.let { caption += it }
                val data = (o["inlineData"] ?: o["inline_data"])?.jsonObject ?: continue
                val b64 = data["data"]?.jsonPrimitive?.contentOrNull ?: continue
                val mime = (data["mimeType"] ?: data["mime_type"])?.jsonPrimitive?.contentOrNull ?: "image/png"
                return Image(Base64.getDecoder().decode(b64), mime, caption.trim())
            }
            val finish = cand["finishReason"]?.jsonPrimitive?.contentOrNull
            if (finish != null && (finish.contains("SAFETY") || finish.contains("PROHIBITED") || finish.contains("BLOCK"))) {
                throw AiException("Gemini declined to draw this ($finish). Try a different style.", AiException.Kind.REFUSED)
            }
            throw AiException(
                "Gemini returned text but no image" + (caption.takeIf { it.isNotBlank() }?.let { ": ${it.take(160)}" } ?: "."),
                AiException.Kind.BAD_OUTPUT,
            )
        }

        private fun httpError(code: Int, body: String): AiException {
            val msg = runCatching {
                json.parseToJsonElement(body).jsonObject["error"]?.jsonObject?.get("message")?.jsonPrimitive?.contentOrNull
            }.getOrNull()
            return when {
                code == 400 && (msg?.contains("API key", true) == true) ->
                    AiException("Your Gemini key was rejected. Check it in Settings.", AiException.Kind.BAD_KEY)
                code == 401 || code == 403 ->
                    AiException("Your Gemini key can't use this model. Check the key and model in Settings.", AiException.Kind.BAD_KEY)
                code == 429 -> AiException("Gemini rate limit or quota reached. Try again later.", AiException.Kind.RATE_LIMIT)
                else -> AiException("Gemini error $code" + (msg?.let { ": $it" } ?: ""), AiException.Kind.SERVER)
            }
        }
    }
}

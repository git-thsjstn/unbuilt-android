package app.unbuilt.ai

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import okhttp3.Request
import java.util.concurrent.TimeUnit

/**
 * Checks that an API key works using free "list models" endpoints, so testing a key never
 * spends credits.
 */
object KeyTester {
    sealed interface Result {
        data class Ok(val detail: String) : Result
        data class Bad(val message: String) : Result
    }

    private val http by lazy { OkHttpClient.Builder().callTimeout(20, TimeUnit.SECONDS).build() }

    suspend fun anthropic(key: String): Result = withContext(Dispatchers.IO) {
        val req = Request.Builder().url("https://api.anthropic.com/v1/models?limit=20")
            .header("x-api-key", key.trim())
            .header("anthropic-version", "2023-06-01")
            .get().build()
        call(req) { body ->
            val n = Regex("\"id\"\\s*:\\s*\"claude-").findAll(body).count()
            "Key works · $n models available"
        }
    }

    suspend fun gemini(key: String, model: String): Result = withContext(Dispatchers.IO) {
        val req = Request.Builder().url("https://generativelanguage.googleapis.com/v1beta/models?pageSize=200")
            .header("x-goog-api-key", key.trim()).get().build()
        call(req) { body ->
            if (body.contains("models/$model")) "Key works · $model available" else "Key works · check that “$model” is enabled for your project"
        }
    }

    private inline fun call(req: Request, ok: (String) -> String): Result = try {
        http.newCall(req).execute().use { r ->
            val body = r.body.string()
            when {
                r.isSuccessful -> Result.Ok(ok(body))
                r.code == 401 || r.code == 403 -> Result.Bad("Key was rejected (${r.code}).")
                r.code == 429 -> Result.Bad("Rate limited — the key is valid but busy. Try again shortly.")
                else -> Result.Bad("Server returned ${r.code}.")
            }
        }
    } catch (e: Exception) {
        Result.Bad("Couldn't reach the server: ${e.message ?: e.javaClass.simpleName}")
    }
}

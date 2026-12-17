package app.studyworkspace.core.llm

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.buildJsonArray
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.put
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import java.io.IOException
import java.util.concurrent.TimeUnit

/** What a feature needs from a model: one system message, one user message, text back. */
fun interface ChatModel {
    suspend fun complete(system: String, user: String): String
}

sealed class ModelError(message: String) : Exception(message) {
    /** The key was refused. The UI shows a clear message that links to settings. */
    class InvalidKey : ModelError("The provider refused the API key. Check it in Settings.")

    /** The provider's rate limit or the plan's usage cap was hit; wait and retry. */
    class RateLimited(val retryAfterSeconds: Long?) : ModelError("The provider asked us to wait before retrying.")

    class Provider(val status: Int, detail: String) : ModelError("Provider error $status: $detail")

    /** No connection: the request is queued and runs when the connection returns. */
    class Offline(cause: IOException) : ModelError("No connection: ${cause.message}")
}

/**
 * A client for any provider that speaks the OpenAI chat-completions format, which is
 * what most providers (OpenCode Go included) offer. Arithmetic, search and charts never
 * go through here; they are done by code.
 */
class OpenAiCompatibleClient(
    private val choice: ModelChoice,
    private val http: OkHttpClient = defaultHttp,
    private val temperature: Double = 0.2,
) : ChatModel {

    override suspend fun complete(system: String, user: String): String = withContext(Dispatchers.IO) {
        val p = choice.provider
        val body = buildJsonObject {
            put("model", choice.modelId)
            put("temperature", temperature)
            put("messages", buildJsonArray {
                add(buildJsonObject { put("role", "system"); put("content", system) })
                add(buildJsonObject { put("role", "user"); put("content", user) })
            })
            if (choice.capabilities.structuredOutput) {
                put("response_format", buildJsonObject { put("type", "json_object") })
            }
        }
        val request = Request.Builder()
            .url(p.baseUrl.trimEnd('/') + p.chatPath)
            .header("Authorization", "Bearer ${p.apiKey}")
            .post(body.toString().toRequestBody(jsonType))
            .build()
        val text = execute(request)
        val root = json.parseToJsonElement(text).jsonObject
        val choices = root["choices"] as? JsonArray
            ?: throw ModelError.Provider(200, "response had no choices")
        choices.first().jsonObject["message"]?.jsonObject?.get("content")?.jsonPrimitive?.contentOrNull
            ?: throw ModelError.Provider(200, "response had no message content")
    }

    /** "Test connection": checks the key and returns the provider's model ids. */
    suspend fun listModels(): List<String> = withContext(Dispatchers.IO) {
        val p = choice.provider
        val request = Request.Builder()
            .url(p.baseUrl.trimEnd('/') + p.modelsPath)
            .header("Authorization", "Bearer ${p.apiKey}")
            .get()
            .build()
        val root = json.parseToJsonElement(execute(request)).jsonObject
        (root["data"] as? JsonArray).orEmpty().mapNotNull {
            (it as? JsonObject)?.get("id")?.jsonPrimitive?.contentOrNull
        }
    }

    private fun execute(request: Request): String {
        try {
            http.newCall(request).execute().use { resp ->
                val text = resp.body.string()
                when {
                    resp.code == 401 || resp.code == 403 -> throw ModelError.InvalidKey()
                    resp.code == 429 -> throw ModelError.RateLimited(resp.header("Retry-After")?.toLongOrNull())
                    !resp.isSuccessful -> throw ModelError.Provider(resp.code, text.take(200))
                }
                return text
            }
        } catch (e: IOException) {
            throw ModelError.Offline(e)
        }
    }

    companion object {
        private val jsonType = "application/json".toMediaType()
        private val json = Json { ignoreUnknownKeys = true }
        private val defaultHttp = OkHttpClient.Builder()
            .connectTimeout(15, TimeUnit.SECONDS)
            .readTimeout(90, TimeUnit.SECONDS)
            .build()
    }
}

private fun JsonArray?.orEmpty(): JsonArray = this ?: JsonArray(emptyList())

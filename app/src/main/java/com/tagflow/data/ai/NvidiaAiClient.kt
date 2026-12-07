package com.tagflow.data.ai

import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import okhttp3.Response
import org.json.JSONArray
import org.json.JSONObject
import java.util.concurrent.TimeUnit

class AiException(message: String, cause: Throwable? = null) : Exception(message, cause)

@Singleton
class NvidiaAiClient @Inject constructor(
    private val client: OkHttpClient
) {

    private val baseUrl = "https://integrate.api.nvidia.com/v1/chat/completions"
    private val jsonMediaType = "application/json".toMediaType()

    data class ChatResponse(
        val content: String?,
        val raw: String
    )

    suspend fun chat(
        apiKey: String,
        model: String?,
        systemPrompt: String,
        userPrompt: String,
        temperature: Double = 0.2,
        maxTokens: Int = 512
    ): Result<ChatResponse> = withContext(Dispatchers.IO) {
        val effectiveModel = model?.takeIf { it.isNotBlank() } ?: "meta/llama-3.1-70b-instruct"
        val timeoutMs = when (effectiveModel) {
            "meta/llama-3.1-70b-instruct", "meta/llama-3.1-8b-instruct" -> 60000L
            else -> 45000L
        }

        val body = JSONObject().apply {
            put("model", effectiveModel)
            val messages = JSONArray().apply {
                put(JSONObject().put("role", "system").put("content", systemPrompt))
                put(JSONObject().put("role", "user").put("content", userPrompt))
            }
            put("messages", messages)
            put("temperature", temperature)
            put("max_tokens", maxTokens)
        }

        val request = Request.Builder()
            .url(baseUrl)
            .addHeader("Authorization", "Bearer $apiKey")
            .addHeader("Content-Type", "application/json")
            .addHeader("Accept", "application/json")
            .post(body.toString().toRequestBody(jsonMediaType))
            .build()

        try {
            val callClient = client.newBuilder()
                .callTimeout(timeoutMs, TimeUnit.MILLISECONDS)
                .build()
            val response: Response = callClient.newCall(request).execute()
            val responseBody = response.body?.string() ?: ""
            if (!response.isSuccessful) {
                return@withContext Result.failure(
                    when (response.code) {
                        in 400..409 -> AiException("NVIDIA API HTTP ${response.code}: $responseBody")
                        429 -> AiException("Límite de NVIDIA excedido (429): $responseBody")
                        else -> AiException("NVIDIA API HTTP ${response.code}: $responseBody")
                    }
                )
            }
            val root = JSONObject(responseBody)
            val choices = root.optJSONArray("choices")
            val content = choices?.optJSONObject(0)?.optJSONObject("message")?.optString("content")
                ?: return@withContext Result.failure(
                    AiException("NVIDIA API devolvió una respuesta vacía.")
                )
            return@withContext Result.success(ChatResponse(content = content, raw = responseBody))
        } catch (e: AiException) {
            return@withContext Result.failure(e)
        } catch (e: Exception) {
            return@withContext Result.failure(
                AiException("Error llamando a NVIDIA AI: ${e.message ?: e.javaClass.simpleName}", e)
            )
        }
    }
}
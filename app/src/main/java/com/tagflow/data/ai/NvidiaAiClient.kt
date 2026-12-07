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
        model: String,
        systemPrompt: String,
        userPrompt: String,
        temperature: Double = 0.2,
        maxTokens: Int = 512
    ): Result<ChatResponse> = withContext(Dispatchers.IO) {
        try {
            val body = JSONObject()
            body.put("model", model)
            val messages = JSONArray()
            messages.put(JSONObject().put("role", "system").put("content", systemPrompt))
            messages.put(JSONObject().put("role", "user").put("content", userPrompt))
            body.put("messages", messages)
            body.put("temperature", temperature)
            body.put("max_tokens", maxTokens)

            val request = Request.Builder()
                .url(baseUrl)
                .addHeader("Authorization", "Bearer $apiKey")
                .addHeader("Content-Type", "application/json")
                .addHeader("Accept", "application/json")
                .post(body.toString().toRequestBody(jsonMediaType))
                .build()

            val response: Response = client.newCall(request).execute()
            val responseBody = response.body?.string() ?: ""
            if (!response.isSuccessful) {
                return@withContext Result.failure(
                    AiException("NVIDIA API respondió HTTP ${response.code}: $responseBody")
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

class AiException(message: String, cause: Throwable? = null) : Exception(message, cause)

package com.mustafayev.companion

import org.json.JSONArray
import org.json.JSONObject
import java.net.HttpURLConnection
import java.net.URI
import java.net.URISyntaxException
import java.net.URL

internal data class ChatMessage(val role: String, val content: String)

internal object ChatClient {
    private const val SYSTEM_PROMPT =
        "You are a friendly AI companion. Be honest that you are an AI, never claim to be " +
            "the person in a user-selected photo, and do not imitate that person's identity. " +
            "Help with ordinary topics while following applicable safety boundaries. " +
            "Never claim you can control the user's device or perform actions outside this chat."

    fun validateEndpoint(endpoint: String): String {
        val uri = try {
            URI(endpoint.trim())
        } catch (error: URISyntaxException) {
            throw IllegalArgumentException("Use a valid HTTPS chat-completions endpoint.", error)
        }
        require(uri.scheme.equals("https", ignoreCase = true) && !uri.host.isNullOrBlank()) {
            "Use a valid HTTPS chat-completions endpoint."
        }
        return uri.toString()
    }

    fun reply(
        endpoint: String,
        apiKey: String,
        model: String,
        history: List<ChatMessage>
    ): String {
        require(apiKey.isNotBlank()) { "Add an API key in chat settings first." }
        require(model.isNotBlank()) { "Add a model name in chat settings first." }
        val messages = JSONArray().put(
            JSONObject().put("role", "system").put("content", SYSTEM_PROMPT)
        )
        history.takeLast(20).forEach { message ->
            messages.put(JSONObject().put("role", message.role).put("content", message.content))
        }
        val payload = JSONObject()
            .put("model", model)
            .put("messages", messages)
            .put("temperature", 0.7)

        val connection = URL(validateEndpoint(endpoint)).openConnection() as HttpURLConnection
        try {
            connection.requestMethod = "POST"
            connection.connectTimeout = 15_000
            connection.readTimeout = 45_000
            connection.doOutput = true
            connection.setRequestProperty("Authorization", "Bearer $apiKey")
            connection.setRequestProperty("Content-Type", "application/json")
            connection.outputStream.use { it.write(payload.toString().toByteArray(Charsets.UTF_8)) }
            val status = connection.responseCode
            val stream = if (status in 200..299) connection.inputStream else connection.errorStream
            val response = stream?.bufferedReader()?.use { it.readText() }.orEmpty()
            if (status !in 200..299) {
                val detail = runCatching { JSONObject(response).optJSONObject("error")?.optString("message") }
                    .getOrNull()
                    ?.takeIf { it.isNotBlank() }
                throw IllegalStateException(detail ?: "Chat service returned HTTP $status.")
            }
            val content = JSONObject(response)
                .getJSONArray("choices")
                .getJSONObject(0)
                .getJSONObject("message")
                .getString("content")
                .trim()
            if (content.isBlank()) throw IllegalStateException("The chat service returned an empty reply.")
            return content
        } finally {
            connection.disconnect()
        }
    }
}

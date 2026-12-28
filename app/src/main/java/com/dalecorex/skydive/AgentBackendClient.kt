package com.dalecorex.skydive

import org.json.JSONObject
import java.io.ByteArrayOutputStream
import java.net.HttpURLConnection
import java.net.URI
import java.nio.charset.StandardCharsets

class AgentBackendClient(baseUrl: String, bearerToken: String) {
    private val baseUrl = baseUrl.trim().trimEnd('/')
    private val bearerToken = bearerToken

    init {
        if (!this.baseUrl.startsWith("https://")) throw IllegalArgumentException("Backend URL must use HTTPS.")
        if (bearerToken.length < 32) throw IllegalArgumentException("Backend API token must contain at least 32 characters.")
    }

    fun teach(question: String): JSONObject {
        val body = JSONObject()
        body.put("question", question)
        return post("/v1/teach", body)
    }

    fun plan(serverId: String, instruction: String): JSONObject {
        val body = JSONObject()
        body.put("serverId", serverId)
        body.put("instruction", instruction)
        return post("/v1/plan", body)
    }

    fun execute(serverId: String, toolName: String, arguments: JSONObject, approvalToken: String): JSONObject {
        val body = JSONObject()
        body.put("serverId", serverId)
        body.put("toolName", toolName)
        body.put("arguments", arguments)
        body.put("approvalToken", approvalToken)
        return post("/v1/execute", body)
    }

    fun task(taskId: String): JSONObject = request("GET", "/v1/tasks/$taskId", null)

    private fun post(path: String, body: JSONObject): JSONObject = request("POST", path, body)

    private fun request(method: String, path: String, body: JSONObject?): JSONObject {
        val connection = URI.create(baseUrl + path).toURL().openConnection() as HttpURLConnection
        try {
            connection.requestMethod = method
            connection.connectTimeout = 15000
            connection.readTimeout = 65000
            connection.setRequestProperty("Authorization", "Bearer $bearerToken")
            connection.setRequestProperty("Accept", "application/json")
            if (body != null) {
                connection.doOutput = true
                connection.setRequestProperty("Content-Type", "application/json")
                val bytes = body.toString().toByteArray(StandardCharsets.UTF_8)
                connection.setFixedLengthStreamingMode(bytes.size)
                connection.outputStream.use { it.write(bytes) }
            }
            val status = connection.responseCode
            val stream = if (status >= 400) connection.errorStream else connection.inputStream
            val buffer = ByteArrayOutputStream()
            stream?.use { input ->
                val chunk = ByteArray(4096)
                while (true) {
                    val count = input.read(chunk)
                    if (count == -1) break
                    buffer.write(chunk, 0, count)
                }
            }
            val response = String(buffer.toByteArray(), StandardCharsets.UTF_8)
            val result = if (response.isEmpty()) JSONObject() else JSONObject(response)
            if (status !in 200 until 300) throw Exception(result.optString("error", "Backend HTTP $status"))
            return result
        } finally {
            connection.disconnect()
        }
    }
}

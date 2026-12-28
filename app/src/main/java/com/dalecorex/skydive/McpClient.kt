package com.dalecorex.skydive

import org.json.JSONArray
import org.json.JSONObject
import java.io.InputStream
import java.net.HttpURLConnection
import java.net.URI
import java.nio.charset.StandardCharsets
import java.util.concurrent.atomic.AtomicInteger

class McpClient {
    private val ids = AtomicInteger(1)
    private var endpoint: String? = null
    private var sessionId: String? = null
    private var protocolVersion = "2025-03-26"
    @Volatile private var activeConnection: HttpURLConnection? = null

    fun cancelActiveRequest() {
        activeConnection?.disconnect()
    }

    fun connect(url: String): JSONObject {
        val uri = URI.create(url.trim())
        val scheme = uri.scheme
        if (scheme == null || !scheme.equals("https", ignoreCase = true)) {
            throw IllegalArgumentException("MCP endpoints must use HTTPS.")
        }
        endpoint = uri.toString()
        sessionId = null

        val params = JSONObject()
        params.put("protocolVersion", protocolVersion)
        params.put("capabilities", JSONObject())
        val clientInfo = JSONObject()
        clientInfo.put("name", "SkyDive Android")
        clientInfo.put("version", "0.2.0")
        params.put("clientInfo", clientInfo)

        val response = request("initialize", params)
        val result = response.optJSONObject("result") ?: throw protocolError(response)
        protocolVersion = result.optString("protocolVersion", protocolVersion)

        val notification = JSONObject()
        notification.put("jsonrpc", "2.0")
        notification.put("method", "notifications/initialized")
        post(notification, false)
        return result.optJSONObject("serverInfo") ?: JSONObject()
    }

    fun listTools(): JSONArray {
        val response = request("tools/list", JSONObject())
        val result = response.optJSONObject("result") ?: throw protocolError(response)
        return result.optJSONArray("tools") ?: JSONArray()
    }

    fun callTool(name: String, arguments: JSONObject?): JSONObject {
        val params = JSONObject()
        params.put("name", name)
        params.put("arguments", arguments ?: JSONObject())
        val response = request("tools/call", params)
        val error = response.optJSONObject("error")
        if (error != null) throw Exception(error.optString("message", "MCP tool call failed"))
        return response.optJSONObject("result") ?: response
    }

    private fun request(method: String, params: JSONObject): JSONObject {
        val body = JSONObject()
        body.put("jsonrpc", "2.0")
        body.put("id", ids.getAndIncrement())
        body.put("method", method)
        body.put("params", params)
        return post(body, true) ?: throw Exception("MCP server returned no JSON-RPC response.")
    }

    private fun post(body: JSONObject, expectResponse: Boolean): JSONObject? {
        val target = endpoint ?: throw IllegalStateException("MCP client is not connected.")
        val connection = URI.create(target).toURL().openConnection() as HttpURLConnection
        connection.requestMethod = "POST"
        connection.connectTimeout = 12000
        connection.readTimeout = 45000
        connection.doOutput = true
        connection.setRequestProperty("Content-Type", "application/json")
        connection.setRequestProperty("Accept", "application/json, text/event-stream")
        connection.setRequestProperty("MCP-Protocol-Version", protocolVersion)
        sessionId?.let { connection.setRequestProperty("MCP-Session-Id", it) }
        activeConnection = connection
        try {
            val bytes = body.toString().toByteArray(StandardCharsets.UTF_8)
            connection.setFixedLengthStreamingMode(bytes.size)
            connection.outputStream.use { it.write(bytes) }
            val status = connection.responseCode
            val newSession = connection.getHeaderField("MCP-Session-Id")
            if (!newSession.isNullOrEmpty()) sessionId = newSession
            val stream = if (status >= 400) connection.errorStream else connection.inputStream
            val responseText = readAll(stream)
            if (status !in 200 until 300) throw Exception("MCP HTTP $status: $responseText")
            if (!expectResponse || responseText.trim().isEmpty()) return null
            return parseJsonOrSse(responseText)
        } finally {
            connection.disconnect()
            if (activeConnection === connection) activeConnection = null
        }
    }

    private fun parseJsonOrSse(text: String): JSONObject {
        val trimmed = text.trim()
        if (trimmed.startsWith("{")) return JSONObject(trimmed)
        var last: JSONObject? = null
        for (line in trimmed.split(Regex("\\r?\\n"))) {
            val value = line.trim()
            if (value.startsWith("data:")) {
                val data = value.substring(5).trim()
                if (data.startsWith("{")) last = JSONObject(data)
            }
        }
        return last ?: throw Exception("Unsupported MCP response. Expected JSON or SSE data.")
    }

    private fun protocolError(response: JSONObject?): Exception {
        val error = response?.optJSONObject("error")
        return Exception(error?.optString("message", "MCP protocol error") ?: "Invalid MCP response.")
    }

    private fun readAll(stream: InputStream?): String {
        if (stream == null) return ""
        val builder = StringBuilder()
        stream.bufferedReader(StandardCharsets.UTF_8).use { reader ->
            while (true) {
                val line = reader.readLine() ?: break
                builder.append(line).append('\n')
            }
        }
        return builder.toString()
    }
}

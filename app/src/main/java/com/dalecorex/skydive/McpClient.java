package com.dalecorex.skydive;

import org.json.JSONArray;
import org.json.JSONObject;
import java.io.BufferedReader;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.io.OutputStream;
import java.net.HttpURLConnection;
import java.net.URI;
import java.nio.charset.StandardCharsets;
import java.util.concurrent.atomic.AtomicInteger;

/** Minimal MCP Streamable HTTP client. Session credentials remain in memory only. */
public final class McpClient {
    private final AtomicInteger ids = new AtomicInteger(1);
    private String endpoint;
    private String sessionId;
    private String protocolVersion = "2025-03-26";
    private volatile HttpURLConnection activeConnection;

    /** Best-effort cancellation of the current HTTP request. */
    public void cancelActiveRequest() {
        HttpURLConnection connection = activeConnection;
        if (connection != null) connection.disconnect();
    }

    public JSONObject connect(String url) throws Exception {
        URI uri = URI.create(url.trim());
        String scheme = uri.getScheme();
        if (scheme == null || (!scheme.equalsIgnoreCase("https") && !scheme.equalsIgnoreCase("http")))
            throw new IllegalArgumentException("Use an HTTPS MCP endpoint.");
        if ("http".equalsIgnoreCase(scheme) && !("localhost".equalsIgnoreCase(uri.getHost()) || "127.0.0.1".equals(uri.getHost())))
            throw new IllegalArgumentException("Remote MCP connections must use HTTPS.");
        endpoint = uri.toString();
        sessionId = null;

        JSONObject params = new JSONObject();
        params.put("protocolVersion", protocolVersion);
        params.put("capabilities", new JSONObject());
        JSONObject clientInfo = new JSONObject();
        clientInfo.put("name", "SkyDive Android");
        clientInfo.put("version", "0.2.0");
        params.put("clientInfo", clientInfo);

        JSONObject response = request("initialize", params);
        JSONObject result = response.optJSONObject("result");
        if (result == null) throw protocolError(response);
        protocolVersion = result.optString("protocolVersion", protocolVersion);

        JSONObject notification = new JSONObject();
        notification.put("jsonrpc", "2.0");
        notification.put("method", "notifications/initialized");
        post(notification, false);
        return result.optJSONObject("serverInfo") == null ? new JSONObject() : result.getJSONObject("serverInfo");
    }

    public JSONArray listTools() throws Exception {
        JSONObject response = request("tools/list", new JSONObject());
        JSONObject result = response.optJSONObject("result");
        if (result == null) throw protocolError(response);
        JSONArray tools = result.optJSONArray("tools");
        return tools == null ? new JSONArray() : tools;
    }

    public JSONObject callTool(String name, JSONObject arguments) throws Exception {
        JSONObject params = new JSONObject();
        params.put("name", name);
        params.put("arguments", arguments == null ? new JSONObject() : arguments);
        JSONObject response = request("tools/call", params);
        JSONObject error = response.optJSONObject("error");
        if (error != null) throw new Exception(error.optString("message", "MCP tool call failed"));
        JSONObject result = response.optJSONObject("result");
        return result == null ? response : result;
    }

    private JSONObject request(String method, JSONObject params) throws Exception {
        JSONObject body = new JSONObject();
        body.put("jsonrpc", "2.0");
        body.put("id", ids.getAndIncrement());
        body.put("method", method);
        body.put("params", params);
        JSONObject response = post(body, true);
        if (response == null) throw new Exception("MCP server returned no JSON-RPC response.");
        return response;
    }

    private JSONObject post(JSONObject body, boolean expectResponse) throws Exception {
        HttpURLConnection connection = (HttpURLConnection) URI.create(endpoint).toURL().openConnection();
        connection.setRequestMethod("POST");
        connection.setConnectTimeout(12000);
        connection.setReadTimeout(45000);
        connection.setDoOutput(true);
        connection.setRequestProperty("Content-Type", "application/json");
        connection.setRequestProperty("Accept", "application/json, text/event-stream");
        connection.setRequestProperty("MCP-Protocol-Version", protocolVersion);
        if (sessionId != null) connection.setRequestProperty("MCP-Session-Id", sessionId);
        activeConnection = connection;
        try {
            byte[] bytes = body.toString().getBytes(StandardCharsets.UTF_8);
            connection.setFixedLengthStreamingMode(bytes.length);
            try (OutputStream out = connection.getOutputStream()) { out.write(bytes); }
            int status = connection.getResponseCode();
            String newSession = connection.getHeaderField("MCP-Session-Id");
            if (newSession != null && !newSession.isEmpty()) sessionId = newSession;
            InputStream stream = status >= 400 ? connection.getErrorStream() : connection.getInputStream();
            String responseText = readAll(stream);
            if (status < 200 || status >= 300) throw new Exception("MCP HTTP " + status + ": " + responseText);
            if (!expectResponse || responseText.trim().isEmpty()) return null;
            return parseJsonOrSse(responseText);
        } finally {
            connection.disconnect();
            if (activeConnection == connection) activeConnection = null;
        }
    }

    private JSONObject parseJsonOrSse(String text) throws Exception {
        String trimmed = text.trim();
        if (trimmed.startsWith("{")) return new JSONObject(trimmed);
        JSONObject last = null;
        for (String line : trimmed.split("\\r?\\n")) {
            String value = line.trim();
            if (value.startsWith("data:")) {
                String data = value.substring(5).trim();
                if (data.startsWith("{")) last = new JSONObject(data);
            }
        }
        if (last != null) return last;
        throw new Exception("Unsupported MCP response. Expected JSON or SSE data.");
    }

    private Exception protocolError(JSONObject response) {
        JSONObject error = response == null ? null : response.optJSONObject("error");
        return new Exception(error == null ? "Invalid MCP response." : error.optString("message", "MCP protocol error"));
    }

    private String readAll(InputStream stream) throws Exception {
        if (stream == null) return "";
        StringBuilder builder = new StringBuilder();
        try (BufferedReader reader = new BufferedReader(new InputStreamReader(stream, StandardCharsets.UTF_8))) {
            String line;
            while ((line = reader.readLine()) != null) builder.append(line).append('\n');
        }
        return builder.toString();
    }
}

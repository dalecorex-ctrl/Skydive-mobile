package com.dalecorex.skydive;

import org.json.JSONObject;
import java.io.ByteArrayOutputStream;
import java.io.InputStream;
import java.io.OutputStream;
import java.net.HttpURLConnection;
import java.net.URI;
import java.nio.charset.StandardCharsets;

/** HTTPS-only client for the SkyDive agent backend. API credentials are supplied at runtime and never persisted here. */
public final class AgentBackendClient {
    private final String baseUrl;
    private final String bearerToken;

    public AgentBackendClient(String baseUrl, String bearerToken) {
        this.baseUrl = baseUrl.trim().replaceAll("/+$", "");
        this.bearerToken = bearerToken;
        if (!this.baseUrl.startsWith("https://")) throw new IllegalArgumentException("Backend URL must use HTTPS.");
        if (bearerToken == null || bearerToken.length() < 32) throw new IllegalArgumentException("Backend API token must contain at least 32 characters.");
    }

    public JSONObject teach(String question) throws Exception {
        JSONObject body = new JSONObject();
        body.put("question", question);
        return post("/v1/teach", body);
    }

    public JSONObject plan(String serverId, String instruction) throws Exception {
        JSONObject body = new JSONObject();
        body.put("serverId", serverId);
        body.put("instruction", instruction);
        return post("/v1/plan", body);
    }

    public JSONObject execute(String serverId, String toolName, JSONObject arguments, String approvalToken) throws Exception {
        JSONObject body = new JSONObject();
        body.put("serverId", serverId);
        body.put("toolName", toolName);
        body.put("arguments", arguments);
        body.put("approvalToken", approvalToken);
        return post("/v1/execute", body);
    }

    public JSONObject task(String taskId) throws Exception {
        return request("GET", "/v1/tasks/" + taskId, null);
    }

    private JSONObject post(String path, JSONObject body) throws Exception {
        return request("POST", path, body);
    }

    private JSONObject request(String method, String path, JSONObject body) throws Exception {
        HttpURLConnection connection = (HttpURLConnection) URI.create(baseUrl + path).toURL().openConnection();
        try {
            connection.setRequestMethod(method);
            connection.setConnectTimeout(15000);
            connection.setReadTimeout(65000);
            connection.setRequestProperty("Authorization", "Bearer " + bearerToken);
            connection.setRequestProperty("Accept", "application/json");
            if (body != null) {
                connection.setDoOutput(true);
                connection.setRequestProperty("Content-Type", "application/json");
                byte[] bytes = body.toString().getBytes(StandardCharsets.UTF_8);
                connection.setFixedLengthStreamingMode(bytes.length);
                try (OutputStream out = connection.getOutputStream()) { out.write(bytes); }
            }
            int status = connection.getResponseCode();
            InputStream stream = status >= 400 ? connection.getErrorStream() : connection.getInputStream();
            ByteArrayOutputStream buffer = new ByteArrayOutputStream();
            if (stream != null) {
                try (InputStream in = stream) {
                    byte[] chunk = new byte[4096];
                    int count;
                    while ((count = in.read(chunk)) != -1) buffer.write(chunk, 0, count);
                }
            }
            String response = new String(buffer.toByteArray(), StandardCharsets.UTF_8);
            JSONObject result = response.isEmpty() ? new JSONObject() : new JSONObject(response);
            if (status < 200 || status >= 300) throw new Exception(result.optString("error", "Backend HTTP " + status));
            return result;
        } finally {
            connection.disconnect();
        }
    }
}

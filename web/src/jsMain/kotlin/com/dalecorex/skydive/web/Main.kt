package com.dalecorex.skydive.web

import kotlinx.browser.document
import org.w3c.dom.HTMLElement
import org.w3c.dom.HTMLButtonElement
import org.w3c.dom.HTMLInputElement
import org.w3c.dom.HTMLTextAreaElement

fun main() {
    document.body!!.innerHTML = """
        <h1>SKYDALE Web</h1>
        <p>Kotlin Multiplatform JavaScript client</p>
        <label>Backend URL<br><input id="backend-url" value="https://your-skydive-backend.example" size="50"></label>
        <label>Session token<br><input id="backend-token" type="password" size="50"></label>
        <label>Server ID<br><input id="server-id" value="primary"></label>
        <label>Instruction or question<br><textarea id="instruction" rows="4" cols="50"></textarea></label>
        <button id="run">Plan command</button>
        <button id="teach">Ask teacher</button>
        <p id="status"></p>
        <pre id="output"></pre>
    """.trimIndent()

    val backendUrl = document.getElementById("backend-url") as HTMLInputElement
    val token = document.getElementById("backend-token") as HTMLInputElement
    val serverId = document.getElementById("server-id") as HTMLInputElement
    val command = document.getElementById("instruction") as HTMLTextAreaElement
    val status = document.getElementById("status") as HTMLElement
    val output = document.getElementById("output") as HTMLElement

    val run = document.getElementById("run") as HTMLButtonElement
    run.onclick = {
        val instruction = command.value.trim()
        if (instruction.isEmpty()) {
            status.textContent = "Enter an instruction."
        } else {
            callBackend(backendUrl.value.trim(), token.value, "/v1/plan", planPayload(serverId.value.trim(), instruction), status, output)
        }
    }

    val teach = document.getElementById("teach") as HTMLButtonElement
    teach.onclick = {
        val question = command.value.trim()
        if (question.isEmpty()) {
            status.textContent = "Enter a question."
        } else {
            val payload: dynamic = js("({})")
            payload.question = question
            callBackend(backendUrl.value.trim(), token.value, "/v1/teach", payload, status, output)
        }
    }
}

private fun planPayload(serverId: String, instruction: String): dynamic {
    val payload: dynamic = js("({})")
    payload.serverId = serverId
    payload.instruction = instruction
    return payload
}

private fun callBackend(backendUrl: String, token: String, path: String, payload: dynamic, status: HTMLElement, output: HTMLElement) {
    if (!backendUrl.startsWith("https://") || token.length < 32) {
        status.textContent = "Enter an HTTPS backend URL and a session token of at least 32 characters."
        return
    }
    status.textContent = "Calling $path…"
    val options: dynamic = js("({})")
    options.method = "POST"
    options.headers = js("({})")
    options.headers.Authorization = "Bearer $token"
    options.headers["Content-Type"] = "application/json"
    val stringify: dynamic = js("JSON.stringify")
    options.body = stringify(payload)
    val fetchJs: dynamic = js("window.fetch")
    val url = backendUrl.trimEnd('/') + path
    fetchJs(url, options)
        .then { response: dynamic ->
            if (!response.ok) {
                status.textContent = "Backend HTTP ${response.status}"
                null
            } else {
                response.json()
            }
        }
        .then { data: dynamic ->
            if (data != null) {
                status.textContent = "Response received"
                output.textContent = stringify(data, null, 2)
            }
        }
        .`catch` { error: dynamic ->
            status.textContent = "Error: $error"
        }
}

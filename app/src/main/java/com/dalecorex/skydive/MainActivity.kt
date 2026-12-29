package com.dalecorex.skydive

import android.Manifest
import android.app.Activity
import android.app.AlertDialog
import android.content.pm.PackageManager
import android.graphics.Color
import android.os.Bundle
import android.text.InputType
import android.view.Gravity
import android.view.View
import android.widget.ArrayAdapter
import android.widget.Button
import android.widget.EditText
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.Spinner
import android.widget.TextView
import org.json.JSONObject
import java.util.ArrayList
import java.util.concurrent.Executors

class MainActivity : Activity() {
    companion object {
        private const val REQUEST_AUDIO = 42
    }

    private val executor = Executors.newSingleThreadExecutor()
    private val audioExecutor = Executors.newSingleThreadExecutor()
    private val mcp = McpClient()
    private lateinit var teacherCache: TeacherAnswerCache
    private val availableTools = ArrayList<JSONObject>()
    private lateinit var endpointInput: EditText
    private lateinit var commandInput: EditText
    private lateinit var argumentsInput: EditText
    private lateinit var backendUrlInput: EditText
    private lateinit var backendTokenInput: EditText
    private lateinit var serverIdInput: EditText
    private lateinit var toolsSpinner: Spinner
    private lateinit var statusText: TextView
    private lateinit var logText: TextView
    private lateinit var piperTts: PiperTts
    private lateinit var audioPlayer: AudioPlayer
    private lateinit var offlineSpeech: OfflineSpeechRecognizer
    @Volatile private var cancelRequested = false
    @Volatile private var requestRunning = false
    @Volatile private var activeToolName = ""

    override fun onCreate(state: Bundle?) {
        super.onCreate(state)
        teacherCache = TeacherAnswerCache(this)
        buildScreen()
        endpointInput.setText(getPreferences(MODE_PRIVATE).getString("mcp_endpoint", ""))
        backendUrlInput.setText(getPreferences(MODE_PRIVATE).getString("backend_url", ""))
        serverIdInput.setText(getPreferences(MODE_PRIVATE).getString("backend_server_id", "primary"))
        appendLog("SKYDALE is ready. Connect an MCP server to discover tools.")
        appendLog("Blood native core: " + (if (NativeCore.isNativeAvailable()) "loaded" else "Kotlin fallback") + ".")
        piperTts = PiperTts(this)
        audioPlayer = AudioPlayer()
        offlineSpeech = OfflineSpeechRecognizer(this, object : OfflineSpeechRecognizer.Listener {
            override fun onReady() {
                runOnUiThread { appendLog("Offline Vosk speech model ready.") }
            }

            override fun onTranscript(text: String) {
                runOnUiThread {
                    commandInput.setText(text)
                    appendLog("Offline transcript: $text")
                    requestRunning = false
                }
            }

            override fun onPartial(text: String) {
            }

            override fun onError(message: String) {
                runOnUiThread {
                    appendLog("Offline speech error: $message")
                    requestRunning = false
                }
            }

            override fun onTimeout() {
                runOnUiThread {
                    appendLog("Offline speech recognition timed out.")
                    requestRunning = false
                }
            }
        })
        audioExecutor.execute {
            try {
                piperTts.initialize()
                runOnUiThread { appendLog("Offline Piper TTS model ready.") }
            } catch (error: Exception) {
                runOnUiThread { appendLog("Offline Piper TTS initialization failed: ${error.message}") }
            }
        }
    }

    private fun buildScreen() {
        val scroll = ScrollView(this)
        scroll.setBackgroundColor(Color.rgb(11, 16, 32))
        val page = LinearLayout(this)
        page.orientation = LinearLayout.VERTICAL
        page.setPadding(dp(20), dp(24), dp(20), dp(32))
        scroll.addView(page)

        val brand = text("SKYDALE", 28, Color.WHITE)
        brand.setTypeface(null, 1)
        page.addView(brand)
        page.addView(text("VOICE CONTROL • MCP TOOL ACCESS", 11, Color.rgb(34, 211, 238)))
        page.addView(space(18))
        statusText = text("● DISCONNECTED", 14, Color.rgb(251, 191, 36))
        page.addView(statusText)
        page.addView(label("MCP SERVER ENDPOINT"))
        endpointInput = edit("https://your-mcp-server.example/mcp")
        page.addView(endpointInput)
        val connect = button("CONNECT & DISCOVER TOOLS")
        page.addView(connect)
        connect.setOnClickListener { connectMcp() }

        page.addView(space(20))
        page.addView(label("VOICE COMMAND"))
        commandInput = edit("Tap Speak and dictate an instruction.")
        commandInput.setMinLines(2)
        page.addView(commandInput)
        val speak = button("🎙  SPEAK")
        page.addView(speak)
        speak.setOnClickListener { startSpeech() }

        page.addView(space(18))
        page.addView(label("SKYDALE AI BACKEND"))
        backendUrlInput = edit("https://your-skydive-backend.example")
        page.addView(backendUrlInput)
        serverIdInput = edit("MCP server ID configured on backend")
        page.addView(serverIdInput)
        backendTokenInput = edit("Backend API token (not saved)")
        backendTokenInput.inputType = InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_VARIATION_PASSWORD
        page.addView(backendTokenInput)
        val plan = button("PLAN COMMAND WITH AI")
        page.addView(plan)
        plan.setOnClickListener { planWithAi() }
        val askTeacher = button("ASK SKYDALE — OFFLINE CACHE FIRST")
        page.addView(askTeacher)
        askTeacher.setOnClickListener { askTeacherOfflineFirst() }
        val cacheButton = button("VIEW / CLEAR OFFLINE ANSWER CACHE")
        page.addView(cacheButton)
        cacheButton.setOnClickListener { showTeacherCache() }

        page.addView(space(18))
        page.addView(label("DISCOVERED MCP TOOL"))
        toolsSpinner = Spinner(this)
        toolsSpinner.adapter = ArrayAdapter(this, android.R.layout.simple_spinner_dropdown_item,
            arrayOf("Connect to an MCP server first"))
        page.addView(toolsSpinner)
        page.addView(label("TOOL ARGUMENTS (JSON)"))
        argumentsInput = edit("{}")
        argumentsInput.setMinLines(4)
        argumentsInput.gravity = Gravity.TOP
        page.addView(argumentsInput)
        val execute = button("REVIEW & RUN TOOL")
        page.addView(execute)
        execute.setOnClickListener { confirmAndRun() }
        val cancel = button("CANCEL CURRENT TOOL REQUEST")
        page.addView(cancel)
        cancel.setOnClickListener { cancelCurrentRequest() }
        val history = button("VIEW SAVED TASK HISTORY")
        page.addView(history)
        history.setOnClickListener { showHistory() }

        page.addView(space(20))
        page.addView(label("ACTIVITY"))
        logText = text("", 13, Color.rgb(203, 213, 225))
        logText.setPadding(dp(12), dp(12), dp(12), dp(12))
        logText.setBackgroundColor(Color.rgb(22, 30, 51))
        page.addView(logText)
        page.addView(space(16))
        page.addView(text("Safety: AI planning proposes one action. Review the exact tool and arguments before approval. Backend API token is kept in memory only. Remote computer control requires a separately paired worker.",
            12, Color.rgb(148, 163, 184)))
        setContentView(scroll)
    }

    private fun askTeacherOfflineFirst() {
        val question = commandInput.text.toString().trim()
        if (question.isEmpty()) {
            appendLog("Enter or dictate a question first.")
            return
        }
        if (!NativeCore.isValidQuestion(question)) {
            appendLog("Question rejected: enter non-whitespace text within the 4,000-byte limit.")
            return
        }
        val cached = teacherCache.find(question)
        if (cached != null) {
            val message = "OFFLINE CACHE MATCH (${Math.round(cached.confidence * 100)}%)\n" +
                    "Original question: ${cached.question}\n\n${cached.answer}"
            appendLog(message)
            speakResult(if (cached.answer.length > 350) cached.answer.substring(0, 350) else cached.answer)
            return
        }

        val backendUrl = backendUrlInput.text.toString().trim()
        val token = backendTokenInput.text.toString()
        if (!backendUrl.startsWith("https://") || token.length < 32) {
            appendLog("No suitable offline answer is cached. Connect the teacher backend to generate and save this answer for future offline use.")
            return
        }
        requestRunning = true
        appendLog("No offline match. Asking teacher model online; answer will be saved locally if eligible…")
        executor.execute {
            try {
                val response = AgentBackendClient(backendUrl, token).teach(question)
                val answer = response.optString("answer", "").trim()
                val model = response.optString("model", "teacher-model")
                if (answer.isEmpty()) throw Exception("Teacher backend returned an empty answer.")
                val saved = teacherCache.save(question, answer, model)
                runOnUiThread {
                    requestRunning = false
                    appendLog("TEACHER MODEL ANSWER\n$answer" + if (saved) "\n\nSaved to this device for offline retrieval." else "\n\nNot saved: the question or answer may contain sensitive information or exceed cache limits.")
                    speakResult(if (answer.length > 350) answer.substring(0, 350) else answer)
                }
            } catch (error: Exception) {
                runOnUiThread {
                    requestRunning = false
                    appendLog("Teacher model unavailable and no offline match exists: ${error.message}")
                }
            }
        }
    }

    private fun showTeacherCache() {
        val count = teacherCache.count()
        AlertDialog.Builder(this)
            .setTitle("Offline teacher-answer cache ($count)")
            .setMessage(teacherCache.summary())
            .setPositiveButton("Close", null)
            .setNeutralButton("Clear all") { _, _ ->
                teacherCache.clear()
                appendLog("Offline teacher-answer cache cleared from this device.")
            }
            .show()
    }

    private fun planWithAi() {
        val backendUrl = backendUrlInput.text.toString().trim()
        val token = backendTokenInput.text.toString()
        val serverId = serverIdInput.text.toString().trim()
        val instruction = commandInput.text.toString().trim()
        if (backendUrl.isEmpty() || token.length < 32 || serverId.isEmpty() || instruction.isEmpty()) {
            appendLog("Enter the HTTPS backend URL, backend token, server ID, and a voice/text instruction.")
            return
        }
        getPreferences(MODE_PRIVATE).edit().putString("backend_url", backendUrl).putString("backend_server_id", serverId).apply()
        requestRunning = true
        appendLog("Sending instruction to SKYDALE AI planner…")
        executor.execute {
            try {
                val client = AgentBackendClient(backendUrl, token)
                val plan = client.plan(serverId, instruction)
                runOnUiThread {
                    requestRunning = false
                    if (!"approval_required".equals(plan.optString("type"))) {
                        val message = plan.optString("message", "No action proposed.")
                        appendLog("Planner: $message")
                        speakResult(message)
                        return@runOnUiThread
                    }
                    val toolName = plan.optString("toolName")
                    val args = plan.optJSONObject("arguments") ?: JSONObject()
                    val approvalToken = plan.optString("approvalToken")
                    val approvedArgs = args
                    AlertDialog.Builder(this)
                        .setTitle("Review AI-proposed action")
                        .setMessage(toolName + "\n\n" + plan.optString("description") + "\n\nExact arguments:\n" + approvedArgs)
                        .setNegativeButton("Reject") { _, _ -> appendLog("AI-proposed action rejected.") }
                        .setPositiveButton("Approve & execute") { _, _ -> executeAiPlan(backendUrl, token, serverId, toolName, approvedArgs, approvalToken) }
                        .show()
                }
            } catch (error: Exception) {
                runOnUiThread {
                    requestRunning = false
                    appendLog("AI planning failed: ${error.message}")
                }
            }
        }
    }

    private fun executeAiPlan(backendUrl: String, token: String, serverId: String, toolName: String, args: JSONObject, approvalToken: String) {
        requestRunning = true
        TaskHistory.add(this, toolName, "RUNNING", "AI-proposed action approved by user")
        appendLog("Executing approved AI plan: $toolName")
        executor.execute {
            try {
                val client = AgentBackendClient(backendUrl, token)
                val response = client.execute(serverId, toolName, args, approvalToken)
                val taskId = response.optString("taskId")
                if (taskId.isEmpty()) throw Exception("Backend did not return a task ID")
                TaskHistory.add(this, toolName, "QUEUED", "Backend accepted durable task $taskId")
                runOnUiThread { appendLog("Approved action queued: $toolName") }
                val task = pollTask(client, taskId)
                val status = task.optString("status")
                if (status == "failed" || status == "interrupted") {
                    throw Exception(task.optString("error", "Task $status"))
                }
                if (status != "completed") throw Exception("Task did not complete: $status")
                TaskHistory.add(this, toolName, "COMPLETED", "Backend reported tool completion")
                runOnUiThread {
                    requestRunning = false
                    appendLog("AI tool result:\n${task.optJSONObject("result")}")
                    speakResult("Approved action completed.")
                }
            } catch (error: Exception) {
                TaskHistory.add(this, toolName, "FAILED", error.message)
                runOnUiThread {
                    requestRunning = false
                    appendLog("AI tool execution failed: ${error.message}")
                }
            }
        }
    }

    private fun pollTask(client: AgentBackendClient, taskId: String): JSONObject {
        val deadline = System.currentTimeMillis() + 65000
        while (System.currentTimeMillis() < deadline) {
            val task = client.task(taskId)
            val status = task.optString("status")
            if (status == "completed" || status == "failed" || status == "interrupted") return task
            Thread.sleep(1000)
        }
        throw Exception("Timed out waiting for task $taskId")
    }

    private fun connectMcp() {
        val url = endpointInput.text.toString().trim()
        if (url.isEmpty()) {
            setStatus("Enter an MCP endpoint.", false)
            return
        }
        getPreferences(MODE_PRIVATE).edit().putString("mcp_endpoint", url).apply()
        setStatus("Connecting…", false)
        executor.execute {
            try {
                val server = mcp.connect(url)
                val tools = mcp.listTools()
                runOnUiThread {
                    availableTools.clear()
                    val names = ArrayList<String>()
                    for (i in 0 until tools.length()) {
                        val tool = tools.optJSONObject(i)
                        if (tool != null) {
                            availableTools.add(tool)
                            names.add(tool.optString("name", "unnamed tool"))
                        }
                    }
                    if (names.isEmpty()) names.add("No tools exposed")
                    toolsSpinner.adapter = ArrayAdapter(this, android.R.layout.simple_spinner_dropdown_item, names)
                    setStatus("● CONNECTED — ${server.optString("name", "MCP server")}", true)
                    appendLog("Connected. Discovered ${availableTools.size} tool(s).")
                    speakResult("Connected to MCP server. ${availableTools.size} tools discovered.")
                }
            } catch (error: Exception) {
                runOnUiThread {
                    setStatus("● CONNECTION FAILED", false)
                    appendLog("Connection error: ${error.message}")
                }
            }
        }
    }

    private fun startSpeech() {
        if (checkSelfPermission(Manifest.permission.RECORD_AUDIO) != PackageManager.PERMISSION_GRANTED) {
            requestPermissions(arrayOf(Manifest.permission.RECORD_AUDIO), REQUEST_AUDIO)
            return
        }
        if (!offlineSpeech.isReady) {
            appendLog("Offline Vosk speech model is still loading.")
            return
        }
        if (offlineSpeech.isListening) {
            offlineSpeech.stop()
            requestRunning = false
            appendLog("Offline speech recognition stopped.")
            return
        }
        try {
            requestRunning = true
            offlineSpeech.start()
            appendLog("Listening with offline Vosk model… Tap Speak to stop.")
        } catch (error: Exception) {
            requestRunning = false
            appendLog("Offline speech failed: ${error.message}")
        }
    }

    override fun onRequestPermissionsResult(requestCode: Int, permissions: Array<out String>, grantResults: IntArray) {
        super.onRequestPermissionsResult(requestCode, permissions, grantResults)
        if (requestCode == REQUEST_AUDIO && grantResults.isNotEmpty() && grantResults[0] == PackageManager.PERMISSION_GRANTED) startSpeech()
    }

    private fun confirmAndRun() {
        val index = toolsSpinner.selectedItemPosition
        if (index < 0 || index >= availableTools.size) {
            appendLog("No MCP tool selected. Connect and discover tools first.")
            return
        }
        val tool = availableTools[index]
        val name = tool.optString("name", "")
        val description = tool.optString("description", "No description provided.")
        val args = try {
            JSONObject(argumentsInput.text.toString().trim())
        } catch (error: Exception) {
            appendLog("Arguments must be a valid JSON object.")
            return
        }
        AlertDialog.Builder(this)
            .setTitle("Approve MCP tool call?")
            .setMessage(name + "\n\n" + description + "\n\nArguments:\n" + args)
            .setNegativeButton("Cancel") { _, _ -> appendLog("Tool call cancelled.") }
            .setPositiveButton("Approve & run") { _, _ -> runTool(name, args) }
            .show()
    }

    private fun runTool(name: String, args: JSONObject) {
        cancelRequested = false
        requestRunning = true
        activeToolName = name
        TaskHistory.add(this, name, "RUNNING", "Approved by user")
        appendLog("Running approved tool: $name")
        executor.execute {
            try {
                val result = mcp.callTool(name, args)
                TaskHistory.add(this, name, "COMPLETED", "Tool returned successfully")
                runOnUiThread {
                    requestRunning = false
                    appendLog("Tool result ($name):\n$result")
                    speakResult("Tool completed: $name")
                }
            } catch (error: Exception) {
                val cancelled = cancelRequested
                TaskHistory.add(this, name, if (cancelled) "CANCELLED" else "FAILED",
                    if (cancelled) "Client request interrupted; remote server work may continue." else error.message)
                runOnUiThread {
                    requestRunning = false
                    appendLog((if (cancelled) "Cancellation requested for " else "Tool failed: ") + name +
                            (error.message?.let { " — $it" } ?: ""))
                }
            } finally {
                requestRunning = false
                activeToolName = ""
            }
        }
    }

    private fun cancelCurrentRequest() {
        if (::offlineSpeech.isInitialized && offlineSpeech.isListening) {
            offlineSpeech.stop()
            requestRunning = false
            appendLog("Offline speech recognition stopped.")
            return
        }
        if (!requestRunning) {
            appendLog("There is no active tool request to cancel.")
            return
        }
        cancelRequested = true
        mcp.cancelActiveRequest()
        appendLog("Cancellation sent to the Android HTTP request. The remote MCP server may still finish its operation.")
    }

    private fun showHistory() {
        AlertDialog.Builder(this)
            .setTitle("Saved task history")
            .setMessage(TaskHistory.format(this))
            .setPositiveButton("Close", null)
            .setNeutralButton("Clear history") { _, _ ->
                getSharedPreferences("skydive_task_history", MODE_PRIVATE).edit().clear().apply()
                appendLog("Local task history cleared.")
            }
            .show()
    }

    private fun setStatus(value: String, connected: Boolean) {
        statusText.text = value
        statusText.setTextColor(if (connected) Color.rgb(52, 211, 153) else Color.rgb(251, 191, 36))
    }

    private fun appendLog(value: String) {
        if (!::logText.isInitialized) return
        val current = logText.text.toString()
        logText.text = (if (current.isEmpty()) "" else "$current\n\n") + value
    }

    private fun speakResult(value: String) {
        if (!::piperTts.isInitialized || !piperTts.isReady) {
            appendLog("Offline Piper TTS is still loading.")
            return
        }
        val text = if (value.length > 350) value.substring(0, 350) else value
        audioExecutor.execute {
            try {
                val clip = piperTts.synthesize(text)
                audioPlayer.play(clip.sampleRate, clip.samples)
            } catch (error: Exception) {
                runOnUiThread { appendLog("Offline speech synthesis failed: ${error.message}") }
            }
        }
    }

    private fun text(value: String, size: Int, color: Int): TextView {
        val view = TextView(this)
        view.text = value
        view.textSize = size.toFloat()
        view.setTextColor(color)
        return view
    }

    private fun label(value: String): TextView {
        val view = text(value, 11, Color.rgb(148, 163, 184))
        view.setPadding(0, dp(12), 0, dp(6))
        return view
    }

    private fun edit(hint: String): EditText {
        val view = EditText(this)
        view.setSingleLine(false)
        view.textSize = 14f
        view.setTextColor(Color.WHITE)
        view.setHintTextColor(Color.rgb(100, 116, 139))
        view.hint = hint
        view.setPadding(dp(12), dp(10), dp(12), dp(10))
        view.setBackgroundColor(Color.rgb(30, 41, 59))
        return view
    }

    private fun button(value: String): Button {
        val button = Button(this)
        button.text = value
        button.setTextColor(Color.WHITE)
        button.backgroundTintList = android.content.res.ColorStateList.valueOf(Color.rgb(109, 40, 217))
        val params = LinearLayout.LayoutParams(-1, dp(52))
        params.topMargin = dp(8)
        button.layoutParams = params
        return button
    }

    private fun space(height: Int): View {
        val view = View(this)
        view.layoutParams = LinearLayout.LayoutParams(1, dp(height))
        return view
    }

    private fun dp(value: Int): Int = (value * resources.displayMetrics.density).toInt()

    override fun onDestroy() {
        if (::offlineSpeech.isInitialized) offlineSpeech.shutdown()
        if (::piperTts.isInitialized) piperTts.release()
        if (::audioPlayer.isInitialized) audioPlayer.stop()
        if (::teacherCache.isInitialized) teacherCache.close()
        audioExecutor.shutdownNow()
        executor.shutdownNow()
        super.onDestroy()
    }
}

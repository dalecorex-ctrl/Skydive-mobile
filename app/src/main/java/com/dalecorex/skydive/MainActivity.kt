package com.dalecorex.skydive

import android.Manifest
import android.app.Activity
import android.app.AlertDialog
import android.content.pm.PackageManager
import android.graphics.Color
import android.graphics.drawable.GradientDrawable
import android.os.Bundle
import android.text.InputType
import android.view.Gravity
import android.view.View
import android.widget.ArrayAdapter
import android.widget.Button
import android.widget.EditText
import android.widget.ImageButton
import android.widget.LinearLayout
import android.widget.ProgressBar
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
    private lateinit var progressBar: ProgressBar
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
                    setRequestRunning(false)
                }
            }

            override fun onPartial(text: String) {
            }

            override fun onError(message: String) {
                runOnUiThread {
                    appendLog("Offline speech error: $message")
                    setRequestRunning(false)
                }
            }

            override fun onTimeout() {
                runOnUiThread {
                    appendLog("Offline speech recognition timed out.")
                    setRequestRunning(false)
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
        val root = LinearLayout(this)
        root.orientation = LinearLayout.VERTICAL
        root.setBackgroundColor(Color.rgb(246, 246, 244))

        val topBar = LinearLayout(this)
        topBar.orientation = LinearLayout.HORIZONTAL
        topBar.gravity = Gravity.CENTER_VERTICAL
        topBar.setPadding(dp(16), dp(12), dp(16), dp(8))

        val menu = text("≡", 20, Color.rgb(23, 23, 23))
        menu.gravity = Gravity.CENTER
        menu.background = rounded(Color.rgb(239, 239, 236), dp(999))
        menu.layoutParams = LinearLayout.LayoutParams(dp(40), dp(40))
        menu.contentDescription = "Menu"
        menu.setOnClickListener { showMenu() }
        topBar.addView(menu)

        val title = text("Skydale", 20, Color.rgb(23, 23, 23))
        title.setTypeface(null, 1)
        title.gravity = Gravity.CENTER
        title.layoutParams = LinearLayout.LayoutParams(0, -2, 1f)
        topBar.addView(title)

        val avatar = text("S", 16, Color.WHITE)
        avatar.setTypeface(null, 1)
        avatar.gravity = Gravity.CENTER
        avatar.background = rounded(Color.rgb(242, 103, 34), dp(999))
        avatar.layoutParams = LinearLayout.LayoutParams(dp(40), dp(40))
        avatar.contentDescription = "About Skydale"
        avatar.setOnClickListener { showAbout() }
        topBar.addView(avatar)
        root.addView(topBar)

        val scroll = ScrollView(this)
        scroll.setBackgroundColor(Color.rgb(246, 246, 244))
        scroll.layoutParams = LinearLayout.LayoutParams(-1, 0, 1f)
        val page = LinearLayout(this)
        page.orientation = LinearLayout.VERTICAL
        page.setPadding(dp(20), dp(8), dp(20), dp(24))
        scroll.addView(page)

        statusText = text("● DISCONNECTED", 12, Color.rgb(163, 163, 163))
        statusText.background = rounded(Color.rgb(17, 17, 17), dp(999))
        statusText.setPadding(dp(16), dp(8), dp(16), dp(8))
        val statusRow = LinearLayout(this)
        statusRow.orientation = LinearLayout.HORIZONTAL
        statusRow.gravity = Gravity.CENTER
        statusRow.addView(statusText)
        progressBar = ProgressBar(this, null, android.R.attr.progressBarStyleSmall)
        progressBar.layoutParams = LinearLayout.LayoutParams(dp(20), dp(20)).apply { leftMargin = dp(8) }
        progressBar.visibility = View.GONE
        statusRow.addView(progressBar)
        page.addView(statusRow)
        page.addView(space(20))

        val logo = text("S", 28, Color.WHITE)
        logo.setTypeface(null, 1)
        logo.gravity = Gravity.CENTER
        logo.background = rounded(Color.rgb(242, 103, 34), dp(18))
        logo.layoutParams = LinearLayout.LayoutParams(dp(64), dp(64))
        val logoRow = LinearLayout(this)
        logoRow.orientation = LinearLayout.HORIZONTAL
        logoRow.gravity = Gravity.CENTER
        logoRow.addView(logo)
        page.addView(logoRow)
        page.addView(space(16))

        val hero = text("Voice control in", 24, Color.rgb(23, 23, 23))
        hero.setTypeface(null, 1)
        hero.gravity = Gravity.CENTER
        page.addView(hero)
        page.addView(space(12))

        val projectChip = text("  Skydale  ", 14, Color.rgb(112, 112, 108))
        projectChip.background = rounded(Color.rgb(239, 239, 236), dp(999))
        val chipRow = LinearLayout(this)
        chipRow.orientation = LinearLayout.HORIZONTAL
        chipRow.gravity = Gravity.CENTER
        chipRow.addView(projectChip)
        page.addView(chipRow)
        page.addView(space(10))

        val offlineChip = text("● Offline ready", 12, Color.rgb(242, 103, 34))
        offlineChip.background = rounded(Color.rgb(239, 239, 236), dp(999))
        offlineChip.setPadding(dp(12), dp(6), dp(12), dp(6))
        val offlineRow = LinearLayout(this)
        offlineRow.orientation = LinearLayout.HORIZONTAL
        offlineRow.gravity = Gravity.CENTER
        offlineRow.addView(offlineChip)
        page.addView(offlineRow)
        page.addView(space(24))

        page.addView(sectionTitle("Connection"))
        val connectionCard = card()
        connectionCard.addView(label("MCP server endpoint"))
        endpointInput = edit("https://your-mcp-server.example/mcp")
        connectionCard.addView(endpointInput)
        val connect = button("Connect & discover tools")
        connectionCard.addView(connect)
        connect.setOnClickListener { connectMcp() }
        page.addView(connectionCard)

        page.addView(sectionTitle("AI backend"))
        val backendCard = card()
        backendCard.addView(label("Backend URL"))
        backendUrlInput = edit("https://your-skydive-backend.example")
        backendCard.addView(backendUrlInput)
        backendCard.addView(label("Server ID"))
        serverIdInput = edit("MCP server ID configured on backend")
        backendCard.addView(serverIdInput)
        backendCard.addView(label("Backend API token"))
        backendTokenInput = edit("Backend API token (not saved)")
        backendTokenInput.inputType = InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_VARIATION_PASSWORD
        backendCard.addView(backendTokenInput)
        val plan = button("Plan command with AI")
        backendCard.addView(plan)
        plan.setOnClickListener { planWithAi() }
        val askTeacher = button("Ask Skydale — offline cache first", false)
        backendCard.addView(askTeacher)
        askTeacher.setOnClickListener { askTeacherOfflineFirst() }
        val cacheButton = button("View / clear offline answer cache", false)
        backendCard.addView(cacheButton)
        cacheButton.setOnClickListener { showTeacherCache() }
        page.addView(backendCard)

        page.addView(sectionTitle("MCP tools"))
        val toolsCard = card()
        toolsSpinner = Spinner(this)
        toolsSpinner.adapter = ArrayAdapter(this, android.R.layout.simple_spinner_dropdown_item,
            arrayOf("Connect to an MCP server first"))
        toolsCard.addView(toolsSpinner)
        toolsCard.addView(label("Tool arguments (JSON)"))
        argumentsInput = edit("{}")
        argumentsInput.setSingleLine(false)
        argumentsInput.setMinLines(4)
        argumentsInput.gravity = Gravity.TOP
        toolsCard.addView(argumentsInput)
        val execute = button("Review & run tool")
        toolsCard.addView(execute)
        execute.setOnClickListener { confirmAndRun() }
        val cancel = button("Cancel current tool request", false)
        toolsCard.addView(cancel)
        cancel.setOnClickListener { cancelCurrentRequest() }
        val history = button("View saved task history", false)
        toolsCard.addView(history)
        history.setOnClickListener { showHistory() }
        page.addView(toolsCard)

        page.addView(sectionTitle("Activity"))
        val activityCard = card()
        logText = text("", 13, Color.rgb(23, 23, 23))
        logText.setPadding(dp(12), dp(12), dp(12), dp(12))
        logText.background = rounded(Color.rgb(246, 246, 244), dp(14))
        activityCard.addView(logText)
        page.addView(activityCard)
        page.addView(text("Safety: AI planning proposes one action. Review the exact tool and arguments before approval. Backend API token is kept in memory only. Remote computer control requires a separately paired worker.",
            12, Color.rgb(138, 138, 133)).apply { setPadding(dp(4), dp(12), dp(4), dp(8)) })

        root.addView(scroll)

        val bottomWrap = LinearLayout(this)
        bottomWrap.orientation = LinearLayout.VERTICAL
        bottomWrap.setPadding(dp(16), dp(8), dp(16), dp(16))
        bottomWrap.setBackgroundColor(Color.rgb(246, 246, 244))
        val bottomCard = LinearLayout(this)
        bottomCard.orientation = LinearLayout.HORIZONTAL
        bottomCard.gravity = Gravity.CENTER_VERTICAL
        bottomCard.setPadding(dp(8), dp(8), dp(8), dp(8))
        bottomCard.background = rounded(Color.WHITE, dp(28), Color.rgb(232, 232, 228))
        bottomCard.elevation = dp(8).toFloat()

        val plus = text("+", 24, Color.rgb(23, 23, 23))
        plus.gravity = Gravity.CENTER
        plus.background = rounded(Color.rgb(239, 239, 236), dp(999))
        plus.layoutParams = LinearLayout.LayoutParams(dp(44), dp(44))
        plus.contentDescription = "Task history"
        plus.setOnClickListener { showHistory() }
        bottomCard.addView(plus)

        commandInput = edit("Ask Skydale…")
        commandInput.layoutParams = LinearLayout.LayoutParams(0, -2, 1f).apply {
            leftMargin = dp(8)
            rightMargin = dp(8)
        }
        bottomCard.addView(commandInput)

        val voiceLabel = text("Voice ▾", 12, Color.rgb(112, 112, 108))
        voiceLabel.gravity = Gravity.CENTER
        voiceLabel.setPadding(dp(4), 0, dp(4), 0)
        voiceLabel.setOnClickListener {
            AlertDialog.Builder(this)
                .setTitle("Offline voice")
                .setMessage("Piper en_US-lessac-low with Vosk English speech recognition.")
                .setPositiveButton("Close", null)
                .show()
        }
        bottomCard.addView(voiceLabel)

        val mic = ImageButton(this)
        mic.setImageResource(R.drawable.ic_mic)
        mic.background = rounded(Color.rgb(17, 17, 17), dp(999))
        mic.setPadding(dp(12), dp(12), dp(12), dp(12))
        mic.contentDescription = "Speak"
        mic.layoutParams = LinearLayout.LayoutParams(dp(48), dp(48))
        mic.setOnClickListener { startSpeech() }
        bottomCard.addView(mic)

        bottomWrap.addView(bottomCard)
        root.addView(bottomWrap)
        setContentView(root)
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
        if (requestRunning) {
            appendLog("A request is already running. Wait for it to finish or cancel it.")
            return
        }
        setRequestRunning(true)
        appendLog("No offline match. Asking teacher model online; answer will be saved locally if eligible…")
        executor.execute {
            try {
                val response = AgentBackendClient(backendUrl, token).teach(question)
                val answer = response.optString("answer", "").trim()
                val model = response.optString("model", "teacher-model")
                if (answer.isEmpty()) throw Exception("Teacher backend returned an empty answer.")
                val saved = teacherCache.save(question, answer, model)
                runOnUiThread {
                    setRequestRunning(false)
                    appendLog("TEACHER MODEL ANSWER\n$answer" + if (saved) "\n\nSaved to this device for offline retrieval." else "\n\nNot saved: the question or answer may contain sensitive information or exceed cache limits.")
                    speakResult(if (answer.length > 350) answer.substring(0, 350) else answer)
                }
            } catch (error: Exception) {
                runOnUiThread {
                    setRequestRunning(false)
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
        if (requestRunning) {
            appendLog("A request is already running. Wait for it to finish or cancel it.")
            return
        }
        setRequestRunning(true)
        appendLog("Sending instruction to SKYDALE AI planner…")
        executor.execute {
            try {
                val client = AgentBackendClient(backendUrl, token)
                val plan = client.plan(serverId, instruction)
                runOnUiThread {
                    setRequestRunning(false)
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
                    setRequestRunning(false)
                    appendLog("AI planning failed: ${error.message}")
                }
            }
        }
    }

    private fun executeAiPlan(backendUrl: String, token: String, serverId: String, toolName: String, args: JSONObject, approvalToken: String) {
        if (requestRunning) {
            appendLog("A request is already running. Wait for it to finish or cancel it.")
            return
        }
        setRequestRunning(true)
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
                    setRequestRunning(false)
                    appendLog("AI tool result:\n${task.optJSONObject("result")}")
                    speakResult("Approved action completed.")
                }
            } catch (error: Exception) {
                TaskHistory.add(this, toolName, "FAILED", error.message)
                runOnUiThread {
                    setRequestRunning(false)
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
            Thread.sleep(500)
        }
        throw Exception("Timed out waiting for task $taskId")
    }

    private fun connectMcp() {
        val url = endpointInput.text.toString().trim()
        if (url.isEmpty()) {
            setStatus("Enter an MCP endpoint.", false)
            return
        }
        if (requestRunning) {
            appendLog("A request is already running. Wait for it to finish or cancel it.")
            return
        }
        setRequestRunning(true)
        getPreferences(MODE_PRIVATE).edit().putString("mcp_endpoint", url).apply()
        setStatus("Connecting…", false)
        executor.execute {
            try {
                val server = mcp.connect(url)
                val tools = mcp.listTools()
                runOnUiThread {
                    setRequestRunning(false)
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
                    setRequestRunning(false)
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
            setRequestRunning(false)
            appendLog("Offline speech recognition stopped.")
            return
        }
        if (requestRunning) {
            appendLog("Wait for the current request to finish before starting speech.")
            return
        }
        try {
            setRequestRunning(true)
            offlineSpeech.start()
            appendLog("Listening with offline Vosk model… Tap Speak to stop.")
        } catch (error: Exception) {
            setRequestRunning(false)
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
        if (requestRunning) {
            appendLog("A request is already running. Wait for it to finish or cancel it.")
            return
        }
        setRequestRunning(true)
        activeToolName = name
        TaskHistory.add(this, name, "RUNNING", "Approved by user")
        appendLog("Running approved tool: $name")
        executor.execute {
            try {
                val result = mcp.callTool(name, args)
                TaskHistory.add(this, name, "COMPLETED", "Tool returned successfully")
                runOnUiThread {
                    setRequestRunning(false)
                    appendLog("Tool result ($name):\n$result")
                    speakResult("Tool completed: $name")
                }
            } catch (error: Exception) {
                val cancelled = cancelRequested
                TaskHistory.add(this, name, if (cancelled) "CANCELLED" else "FAILED",
                    if (cancelled) "Client request interrupted; remote server work may continue." else error.message)
                runOnUiThread {
                    setRequestRunning(false)
                    appendLog((if (cancelled) "Cancellation requested for " else "Tool failed: ") + name +
                            (error.message?.let { " — $it" } ?: ""))
                }
            } finally {
                setRequestRunning(false)
                activeToolName = ""
            }
        }
    }

    private fun cancelCurrentRequest() {
        if (::offlineSpeech.isInitialized && offlineSpeech.isListening) {
            offlineSpeech.stop()
            setRequestRunning(false)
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

    private fun showMenu() {
        val items = arrayOf("Task history", "Offline answer cache", "Cancel current request", "About Skydale")
        AlertDialog.Builder(this)
            .setTitle("Skydale")
            .setItems(items) { _, which ->
                when (which) {
                    0 -> showHistory()
                    1 -> showTeacherCache()
                    2 -> cancelCurrentRequest()
                    3 -> showAbout()
                }
            }
            .show()
    }

    private fun showAbout() {
        AlertDialog.Builder(this)
            .setTitle("Skydale")
            .setMessage("Voice control and MCP tools.\n\nNative core: " +
                    (if (NativeCore.isNativeAvailable()) "loaded" else "Kotlin fallback") +
                    ".\nOffline Piper TTS and Vosk speech recognition.")
            .setPositiveButton("Close", null)
            .show()
    }

    private fun setRequestRunning(value: Boolean) {
        requestRunning = value
        if (::progressBar.isInitialized) {
            runOnUiThread { progressBar.visibility = if (value) View.VISIBLE else View.GONE }
        }
    }

    private fun setStatus(value: String, connected: Boolean) {
        statusText.text = value
        statusText.setTextColor(if (connected) Color.rgb(242, 103, 34) else Color.rgb(163, 163, 163))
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

    private fun sectionTitle(value: String): TextView {
        val view = text(value, 16, Color.rgb(23, 23, 23))
        view.setTypeface(null, 1)
        view.setPadding(0, dp(16), 0, dp(4))
        return view
    }

    private fun card(): LinearLayout {
        val view = LinearLayout(this)
        view.orientation = LinearLayout.VERTICAL
        view.setPadding(dp(16), dp(16), dp(16), dp(16))
        view.background = rounded(Color.WHITE, dp(20), Color.rgb(232, 232, 228))
        view.layoutParams = LinearLayout.LayoutParams(-1, -2).apply { topMargin = dp(8) }
        return view
    }

    private fun rounded(color: Int, radius: Int, stroke: Int? = null): GradientDrawable {
        val drawable = GradientDrawable()
        drawable.shape = GradientDrawable.RECTANGLE
        drawable.cornerRadius = radius.toFloat()
        drawable.setColor(color)
        if (stroke != null) drawable.setStroke(dp(1), stroke)
        return drawable
    }

    private fun label(value: String): TextView {
        val view = text(value, 12, Color.rgb(138, 138, 133))
        view.setPadding(0, dp(8), 0, dp(6))
        return view
    }

    private fun edit(hint: String): EditText {
        val view = EditText(this)
        view.setSingleLine(true)
        view.textSize = 14f
        view.setTextColor(Color.rgb(23, 23, 23))
        view.setHintTextColor(Color.rgb(163, 163, 163))
        view.hint = hint
        view.setPadding(dp(14), dp(12), dp(14), dp(12))
        view.background = rounded(Color.rgb(246, 246, 244), dp(14))
        return view
    }

    private fun button(value: String, primary: Boolean = true): Button {
        val button = Button(this)
        button.text = value
        button.setAllCaps(false)
        button.setTextColor(if (primary) Color.WHITE else Color.rgb(23, 23, 23))
        button.background = rounded(if (primary) Color.rgb(242, 103, 34) else Color.rgb(239, 239, 236), dp(14))
        button.setPadding(dp(16), dp(12), dp(16), dp(12))
        val params = LinearLayout.LayoutParams(-1, dp(48))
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

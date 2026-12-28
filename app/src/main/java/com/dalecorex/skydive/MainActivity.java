package com.dalecorex.skydive;

import android.Manifest;
import android.app.Activity;
import android.app.AlertDialog;
import android.content.Intent;
import android.content.pm.PackageManager;
import android.graphics.Color;
import android.os.Bundle;
import android.speech.RecognizerIntent;
import android.speech.tts.TextToSpeech;
import android.widget.ArrayAdapter;
import android.widget.Button;
import android.widget.EditText;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.Spinner;
import android.widget.TextView;
import org.json.JSONArray;
import org.json.JSONObject;
import java.util.ArrayList;
import java.util.Locale;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

public class MainActivity extends Activity {
    private static final int REQUEST_SPEECH = 41;
    private static final int REQUEST_AUDIO = 42;
    private final ExecutorService executor = Executors.newSingleThreadExecutor();
    private final McpClient mcp = new McpClient();
    private TeacherAnswerCache teacherCache;
    private final ArrayList<JSONObject> availableTools = new ArrayList<>();
    private EditText endpointInput, commandInput, argumentsInput, backendUrlInput, backendTokenInput, serverIdInput;
    private Spinner toolsSpinner;
    private TextView statusText, logText;
    private TextToSpeech tts;
    private boolean ttsReady;
    private volatile boolean cancelRequested;
    private volatile boolean requestRunning;
    private volatile String activeToolName = "";

    @Override public void onCreate(Bundle state) {
        super.onCreate(state);
        tts = new TextToSpeech(this, result -> {
            ttsReady = result == TextToSpeech.SUCCESS;
            if (ttsReady) tts.setLanguage(Locale.getDefault());
        });
        teacherCache = new TeacherAnswerCache(this);
        buildScreen();
        endpointInput.setText(getPreferences(MODE_PRIVATE).getString("mcp_endpoint", ""));
        backendUrlInput.setText(getPreferences(MODE_PRIVATE).getString("backend_url", ""));
        serverIdInput.setText(getPreferences(MODE_PRIVATE).getString("backend_server_id", "primary"));
        appendLog("SKYDALE is ready. Connect an MCP server to discover tools.");
        appendLog("Blood native core: " + (NativeCore.isNativeAvailable() ? "loaded" : "Java fallback") + ".");
    }

    private void buildScreen() {
        ScrollView scroll = new ScrollView(this);
        scroll.setBackgroundColor(Color.rgb(11, 16, 32));
        LinearLayout page = new LinearLayout(this);
        page.setOrientation(LinearLayout.VERTICAL);
        page.setPadding(dp(20), dp(24), dp(20), dp(32));
        scroll.addView(page);

        TextView brand = text("SKYDALE", 28, Color.WHITE);
        brand.setTypeface(null, 1);
        page.addView(brand);
        page.addView(text("VOICE CONTROL • MCP TOOL ACCESS", 11, Color.rgb(34, 211, 238)));
        page.addView(space(18));
        statusText = text("● DISCONNECTED", 14, Color.rgb(251, 191, 36));
        page.addView(statusText);
        page.addView(label("MCP SERVER ENDPOINT"));
        endpointInput = edit("https://your-mcp-server.example/mcp");
        page.addView(endpointInput);
        Button connect = button("CONNECT & DISCOVER TOOLS");
        page.addView(connect);
        connect.setOnClickListener(v -> connectMcp());

        page.addView(space(20));
        page.addView(label("VOICE COMMAND"));
        commandInput = edit("Tap Speak and dictate an instruction.");
        commandInput.setMinLines(2);
        page.addView(commandInput);
        Button speak = button("🎙  SPEAK");
        page.addView(speak);
        speak.setOnClickListener(v -> startSpeech());

        page.addView(space(18));
        page.addView(label("SKYDALE AI BACKEND"));
        backendUrlInput = edit("https://your-skydive-backend.example");
        page.addView(backendUrlInput);
        serverIdInput = edit("MCP server ID configured on backend");
        page.addView(serverIdInput);
        backendTokenInput = edit("Backend API token (not saved)");
        backendTokenInput.setInputType(android.text.InputType.TYPE_CLASS_TEXT | android.text.InputType.TYPE_TEXT_VARIATION_PASSWORD);
        page.addView(backendTokenInput);
        Button plan = button("PLAN COMMAND WITH AI");
        page.addView(plan);
        plan.setOnClickListener(v -> planWithAi());
        Button askTeacher = button("ASK SKYDALE — OFFLINE CACHE FIRST");
        page.addView(askTeacher);
        askTeacher.setOnClickListener(v -> askTeacherOfflineFirst());
        Button cacheButton = button("VIEW / CLEAR OFFLINE ANSWER CACHE");
        page.addView(cacheButton);
        cacheButton.setOnClickListener(v -> showTeacherCache());

        page.addView(space(18));
        page.addView(label("DISCOVERED MCP TOOL"));
        toolsSpinner = new Spinner(this);
        toolsSpinner.setAdapter(new ArrayAdapter<>(this, android.R.layout.simple_spinner_dropdown_item,
                new String[]{"Connect to an MCP server first"}));
        page.addView(toolsSpinner);
        page.addView(label("TOOL ARGUMENTS (JSON)"));
        argumentsInput = edit("{}");
        argumentsInput.setMinLines(4);
        argumentsInput.setGravity(android.view.Gravity.TOP);
        page.addView(argumentsInput);
        Button execute = button("REVIEW & RUN TOOL");
        page.addView(execute);
        execute.setOnClickListener(v -> confirmAndRun());
        Button cancel = button("CANCEL CURRENT TOOL REQUEST");
        page.addView(cancel);
        cancel.setOnClickListener(v -> cancelCurrentRequest());
        Button history = button("VIEW SAVED TASK HISTORY");
        page.addView(history);
        history.setOnClickListener(v -> showHistory());

        page.addView(space(20));
        page.addView(label("ACTIVITY"));
        logText = text("", 13, Color.rgb(203, 213, 225));
        logText.setPadding(dp(12), dp(12), dp(12), dp(12));
        logText.setBackgroundColor(Color.rgb(22, 30, 51));
        page.addView(logText);
        page.addView(space(16));
        page.addView(text("Safety: AI planning proposes one action. Review the exact tool and arguments before approval. Backend API token is kept in memory only. Remote computer control requires a separately paired worker.",
                12, Color.rgb(148, 163, 184)));
        setContentView(scroll);
    }

    private void askTeacherOfflineFirst() {
        String question = commandInput.getText().toString().trim();
        if (question.isEmpty()) {
            appendLog("Enter or dictate a question first.");
            return;
        }
        if (!NativeCore.isValidQuestion(question)) {
            appendLog("Question rejected: enter non-whitespace text within the 4,000-byte limit.");
            return;
        }
        TeacherAnswerCache.Hit cached = teacherCache.find(question);
        if (cached != null) {
            String message = "OFFLINE CACHE MATCH (" + Math.round(cached.confidence * 100) + "%)\n"
                    + "Original question: " + cached.question + "\n\n" + cached.answer;
            appendLog(message);
            speakResult(cached.answer.length() > 350 ? cached.answer.substring(0, 350) : cached.answer);
            return;
        }

        String backendUrl = backendUrlInput.getText().toString().trim();
        String token = backendTokenInput.getText().toString();
        if (!backendUrl.startsWith("https://") || token.length() < 32) {
            appendLog("No suitable offline answer is cached. Connect the teacher backend to generate and save this answer for future offline use.");
            return;
        }
        requestRunning = true;
        appendLog("No offline match. Asking teacher model online; answer will be saved locally if eligible…");
        executor.execute(() -> {
            try {
                JSONObject response = new AgentBackendClient(backendUrl, token).teach(question);
                String answer = response.optString("answer", "").trim();
                String model = response.optString("model", "teacher-model");
                if (answer.isEmpty()) throw new Exception("Teacher backend returned an empty answer.");
                boolean saved = teacherCache.save(question, answer, model);
                runOnUiThread(() -> {
                    requestRunning = false;
                    appendLog("TEACHER MODEL ANSWER\n" + answer
                            + (saved ? "\n\nSaved to this device for offline retrieval." :
                            "\n\nNot saved: the question or answer may contain sensitive information or exceed cache limits."));
                    speakResult(answer.length() > 350 ? answer.substring(0, 350) : answer);
                });
            } catch (Exception error) {
                runOnUiThread(() -> {
                    requestRunning = false;
                    appendLog("Teacher model unavailable and no offline match exists: " + error.getMessage());
                });
            }
        });
    }

    private void showTeacherCache() {
        int count = teacherCache.count();
        new AlertDialog.Builder(this)
                .setTitle("Offline teacher-answer cache (" + count + ")")
                .setMessage(teacherCache.summary())
                .setPositiveButton("Close", null)
                .setNeutralButton("Clear all", (dialog, which) -> {
                    teacherCache.clear();
                    appendLog("Offline teacher-answer cache cleared from this device.");
                })
                .show();
    }

    private void planWithAi() {
        String backendUrl = backendUrlInput.getText().toString().trim();
        String token = backendTokenInput.getText().toString();
        String serverId = serverIdInput.getText().toString().trim();
        String instruction = commandInput.getText().toString().trim();
        if (backendUrl.isEmpty() || token.length() < 32 || serverId.isEmpty() || instruction.isEmpty()) {
            appendLog("Enter the HTTPS backend URL, backend token, server ID, and a voice/text instruction.");
            return;
        }
        getPreferences(MODE_PRIVATE).edit().putString("backend_url", backendUrl).putString("backend_server_id", serverId).apply();
        requestRunning = true;
        appendLog("Sending instruction to SKYDALE AI planner…");
        executor.execute(() -> {
            try {
                AgentBackendClient client = new AgentBackendClient(backendUrl, token);
                JSONObject plan = client.plan(serverId, instruction);
                runOnUiThread(() -> {
                    requestRunning = false;
                    if (!"approval_required".equals(plan.optString("type"))) {
                        String message = plan.optString("message", "No action proposed.");
                        appendLog("Planner: " + message);
                        speakResult(message);
                        return;
                    }
                    String toolName = plan.optString("toolName");
                    JSONObject args = plan.optJSONObject("arguments");
                    if (args == null) args = new JSONObject();
                    String approvalToken = plan.optString("approvalToken");
                    JSONObject approvedArgs = args;
                    new AlertDialog.Builder(this)
                            .setTitle("Review AI-proposed action")
                            .setMessage(toolName + "\n\n" + plan.optString("description") + "\n\nExact arguments:\n" + approvedArgs)
                            .setNegativeButton("Reject", (dialog, which) -> appendLog("AI-proposed action rejected."))
                            .setPositiveButton("Approve & execute", (dialog, which) -> executeAiPlan(backendUrl, token, serverId, toolName, approvedArgs, approvalToken))
                            .show();
                });
            } catch (Exception error) {
                runOnUiThread(() -> { requestRunning = false; appendLog("AI planning failed: " + error.getMessage()); });
            }
        });
    }

    private void executeAiPlan(String backendUrl, String token, String serverId, String toolName, JSONObject args, String approvalToken) {
        requestRunning = true;
        TaskHistory.add(this, toolName, "RUNNING", "AI-proposed action approved by user");
        appendLog("Executing approved AI plan: " + toolName);
        executor.execute(() -> {
            try {
                AgentBackendClient client = new AgentBackendClient(backendUrl, token);
                JSONObject response = client.execute(serverId, toolName, args, approvalToken);
                String taskId = response.optString("taskId");
                if (taskId.isEmpty()) throw new Exception("Backend did not return a task ID");
                TaskHistory.add(this, toolName, "QUEUED", "Backend accepted durable task " + taskId);
                runOnUiThread(() -> appendLog("Approved action queued: " + toolName));
                JSONObject task = pollTask(client, taskId);
                String status = task.optString("status");
                if ("failed".equals(status) || "interrupted".equals(status)) {
                    throw new Exception(task.optString("error", "Task " + status));
                }
                if (!"completed".equals(status)) throw new Exception("Task did not complete: " + status);
                TaskHistory.add(this, toolName, "COMPLETED", "Backend reported tool completion");
                runOnUiThread(() -> {
                    requestRunning = false;
                    appendLog("AI tool result:\n" + task.optJSONObject("result"));
                    speakResult("Approved action completed.");
                });
            } catch (Exception error) {
                TaskHistory.add(this, toolName, "FAILED", error.getMessage());
                runOnUiThread(() -> { requestRunning = false; appendLog("AI tool execution failed: " + error.getMessage()); });
            }
        });
    }

    private JSONObject pollTask(AgentBackendClient client, String taskId) throws Exception {
        long deadline = System.currentTimeMillis() + 65000;
        while (System.currentTimeMillis() < deadline) {
            JSONObject task = client.task(taskId);
            String status = task.optString("status");
            if ("completed".equals(status) || "failed".equals(status) || "interrupted".equals(status)) return task;
            Thread.sleep(1000);
        }
        throw new Exception("Timed out waiting for task " + taskId);
    }

    private void connectMcp() {
        String url = endpointInput.getText().toString().trim();
        if (url.isEmpty()) { setStatus("Enter an MCP endpoint.", false); return; }
        getPreferences(MODE_PRIVATE).edit().putString("mcp_endpoint", url).apply();
        setStatus("Connecting…", false);
        executor.execute(() -> {
            try {
                JSONObject server = mcp.connect(url);
                JSONArray tools = mcp.listTools();
                runOnUiThread(() -> {
                    availableTools.clear();
                    ArrayList<String> names = new ArrayList<>();
                    for (int i = 0; i < tools.length(); i++) {
                        JSONObject tool = tools.optJSONObject(i);
                        if (tool != null) { availableTools.add(tool); names.add(tool.optString("name", "unnamed tool")); }
                    }
                    if (names.isEmpty()) names.add("No tools exposed");
                    toolsSpinner.setAdapter(new ArrayAdapter<>(this, android.R.layout.simple_spinner_dropdown_item, names));
                    setStatus("● CONNECTED — " + server.optString("name", "MCP server"), true);
                    appendLog("Connected. Discovered " + availableTools.size() + " tool(s).");
                    speakResult("Connected to MCP server. " + availableTools.size() + " tools discovered.");
                });
            } catch (Exception error) {
                runOnUiThread(() -> { setStatus("● CONNECTION FAILED", false); appendLog("Connection error: " + error.getMessage()); });
            }
        });
    }

    private void startSpeech() {
        if (checkSelfPermission(Manifest.permission.RECORD_AUDIO) != PackageManager.PERMISSION_GRANTED) {
            requestPermissions(new String[]{Manifest.permission.RECORD_AUDIO}, REQUEST_AUDIO);
            return;
        }
        Intent intent = new Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH);
        intent.putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL, RecognizerIntent.LANGUAGE_MODEL_FREE_FORM);
        intent.putExtra(RecognizerIntent.EXTRA_LANGUAGE, Locale.getDefault());
        intent.putExtra(RecognizerIntent.EXTRA_PROMPT, "Speak your SKYDALE instruction");
        try { startActivityForResult(intent, REQUEST_SPEECH); }
        catch (Exception error) { appendLog("Speech recognition is unavailable on this device."); }
    }

    @Override protected void onActivityResult(int requestCode, int resultCode, Intent data) {
        super.onActivityResult(requestCode, resultCode, data);
        if (requestCode == REQUEST_SPEECH && resultCode == RESULT_OK && data != null) {
            ArrayList<String> results = data.getStringArrayListExtra(RecognizerIntent.EXTRA_RESULTS);
            if (results != null && !results.isEmpty()) {
                commandInput.setText(results.get(0));
                appendLog("Voice transcript: " + results.get(0));
            }
        }
    }

    @Override public void onRequestPermissionsResult(int requestCode, String[] permissions, int[] results) {
        super.onRequestPermissionsResult(requestCode, permissions, results);
        if (requestCode == REQUEST_AUDIO && results.length > 0 && results[0] == PackageManager.PERMISSION_GRANTED) startSpeech();
    }

    private void confirmAndRun() {
        int index = toolsSpinner.getSelectedItemPosition();
        if (index < 0 || index >= availableTools.size()) {
            appendLog("No MCP tool selected. Connect and discover tools first.");
            return;
        }
        JSONObject tool = availableTools.get(index);
        String name = tool.optString("name", "");
        String description = tool.optString("description", "No description provided.");
        JSONObject args;
        try { args = new JSONObject(argumentsInput.getText().toString().trim()); }
        catch (Exception error) { appendLog("Arguments must be a valid JSON object."); return; }
        new AlertDialog.Builder(this)
                .setTitle("Approve MCP tool call?")
                .setMessage(name + "\n\n" + description + "\n\nArguments:\n" + args)
                .setNegativeButton("Cancel", (dialog, which) -> appendLog("Tool call cancelled."))
                .setPositiveButton("Approve & run", (dialog, which) -> runTool(name, args))
                .show();
    }

    private void runTool(String name, JSONObject args) {
        cancelRequested = false;
        requestRunning = true;
        activeToolName = name;
        TaskHistory.add(this, name, "RUNNING", "Approved by user");
        appendLog("Running approved tool: " + name);
        executor.execute(() -> {
            try {
                JSONObject result = mcp.callTool(name, args);
                TaskHistory.add(this, name, "COMPLETED", "Tool returned successfully");
                runOnUiThread(() -> {
                    requestRunning = false;
                    appendLog("Tool result (" + name + "):\n" + result);
                    speakResult("Tool completed: " + name);
                });
            } catch (Exception error) {
                boolean cancelled = cancelRequested;
                TaskHistory.add(this, name, cancelled ? "CANCELLED" : "FAILED",
                        cancelled ? "Client request interrupted; remote server work may continue." : error.getMessage());
                runOnUiThread(() -> {
                    requestRunning = false;
                    appendLog((cancelled ? "Cancellation requested for " : "Tool failed: ") + name
                            + (error.getMessage() == null ? "" : " — " + error.getMessage()));
                });
            } finally {
                requestRunning = false;
                activeToolName = "";
            }
        });
    }

    private void cancelCurrentRequest() {
        if (!requestRunning) {
            appendLog("There is no active tool request to cancel.");
            return;
        }
        cancelRequested = true;
        mcp.cancelActiveRequest();
        appendLog("Cancellation sent to the Android HTTP request. The remote MCP server may still finish its operation.");
    }

    private void showHistory() {
        new AlertDialog.Builder(this)
                .setTitle("Saved task history")
                .setMessage(TaskHistory.format(this))
                .setPositiveButton("Close", null)
                .setNeutralButton("Clear history", (dialog, which) -> {
                    getSharedPreferences("skydive_task_history", MODE_PRIVATE).edit().clear().apply();
                    appendLog("Local task history cleared.");
                })
                .show();
    }

    private void setStatus(String value, boolean connected) {
        statusText.setText(value);
        statusText.setTextColor(connected ? Color.rgb(52, 211, 153) : Color.rgb(251, 191, 36));
    }
    private void appendLog(String value) {
        if (logText == null) return;
        String current = logText.getText().toString();
        logText.setText((current.isEmpty() ? "" : current + "\n\n") + value);
    }
    private void speakResult(String value) {
        if (ttsReady) tts.speak(value, TextToSpeech.QUEUE_FLUSH, null, "skydive_status");
    }
    private TextView text(String value, int size, int color) {
        TextView view = new TextView(this); view.setText(value); view.setTextSize(size); view.setTextColor(color); return view;
    }
    private TextView label(String value) {
        TextView view = text(value, 11, Color.rgb(148, 163, 184)); view.setPadding(0, dp(12), 0, dp(6)); return view;
    }
    private EditText edit(String hint) {
        EditText view = new EditText(this); view.setSingleLine(false); view.setTextSize(14);
        view.setTextColor(Color.WHITE); view.setHintTextColor(Color.rgb(100, 116, 139)); view.setHint(hint);
        view.setPadding(dp(12), dp(10), dp(12), dp(10)); view.setBackgroundColor(Color.rgb(30, 41, 59)); return view;
    }
    private Button button(String value) {
        Button button = new Button(this); button.setText(value); button.setTextColor(Color.WHITE);
        button.setBackgroundTintList(android.content.res.ColorStateList.valueOf(Color.rgb(109, 40, 217)));
        LinearLayout.LayoutParams params = new LinearLayout.LayoutParams(-1, dp(52)); params.topMargin = dp(8);
        button.setLayoutParams(params); return button;
    }
    private android.view.View space(int height) {
        android.view.View view = new android.view.View(this); view.setLayoutParams(new LinearLayout.LayoutParams(1, dp(height))); return view;
    }
    private int dp(int value) { return (int) (value * getResources().getDisplayMetrics().density); }

    @Override protected void onDestroy() {
        if (tts != null) tts.shutdown();
        if (teacherCache != null) teacherCache.close();
        executor.shutdownNow();
        super.onDestroy();
    }
}

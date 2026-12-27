package com.dalecorex.skydive;

import android.Manifest;
import android.app.Activity;
import android.content.ComponentName;
import android.content.Intent;
import android.content.ServiceConnection;
import android.content.pm.PackageManager;
import android.graphics.SurfaceTexture;
import android.media.projection.MediaProjectionManager;
import android.os.Bundle;
import android.os.IBinder;
import android.provider.Settings;
import android.speech.RecognitionListener;
import android.speech.RecognizerIntent;
import android.speech.SpeechRecognizer;
import android.view.Surface;
import android.view.TextureView;
import android.widget.Button;
import android.widget.TextView;

import java.util.ArrayList;
import java.util.Locale;

public class MainActivity extends Activity {
    private static final int REQUEST_AUDIO = 10;
    private static final int REQUEST_CAPTURE = 11;

    private TextView statusView;
    private TextView transcriptView;
    private Button approveButton;
    private Button denyButton;
    private TextureView previewView;
    private SpeechRecognizer speechRecognizer;
    private PendingAction pendingAction;
    private MediaProjectionManager projectionManager;
    private ScreenCaptureService captureService;
    private Surface previewSurface;
    private boolean bound;

    private final ServiceConnection connection = new ServiceConnection() {
        @Override
        public void onServiceConnected(ComponentName name, IBinder service) {
            ScreenCaptureService.LocalBinder binder = (ScreenCaptureService.LocalBinder) service;
            captureService = binder.getService();
            bound = true;
            attachPreviewSurface();
        }

        @Override
        public void onServiceDisconnected(ComponentName name) {
            captureService = null;
            bound = false;
        }
    };

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        setContentView(R.layout.activity_main);
        statusView = findViewById(R.id.status);
        transcriptView = findViewById(R.id.transcript);
        approveButton = findViewById(R.id.approve);
        denyButton = findViewById(R.id.deny);
        previewView = findViewById(R.id.screen_preview);
        projectionManager = getSystemService(MediaProjectionManager.class);

        approveButton.setOnClickListener(v -> executePendingAction());
        denyButton.setOnClickListener(v -> denyPendingAction());
        findViewById(R.id.start_voice).setOnClickListener(v -> startVoice());
        findViewById(R.id.start_preview).setOnClickListener(v -> startPreview());
        findViewById(R.id.stop_preview).setOnClickListener(v -> stopPreview());
        findViewById(R.id.open_accessibility).setOnClickListener(v ->
                startActivity(new Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS)));

        previewView.setSurfaceTextureListener(new TextureView.SurfaceTextureListener() {
            @Override
            public void onSurfaceTextureAvailable(SurfaceTexture surface, int width, int height) {
                attachPreviewSurface();
            }

            @Override
            public void onSurfaceTextureSizeChanged(SurfaceTexture surface, int width, int height) {
            }

            @Override
            public boolean onSurfaceTextureDestroyed(SurfaceTexture surface) {
                if (bound) {
                    stopPreview();
                }
                return true;
            }

            @Override
            public void onSurfaceTextureUpdated(SurfaceTexture surface) {
            }
        });
    }

    private void attachPreviewSurface() {
        if (captureService == null || previewSurface != null || !previewView.isAvailable()) {
            return;
        }
        previewSurface = new Surface(previewView.getSurfaceTexture());
        captureService.setSurface(previewSurface);
    }

    private void startVoice() {
        if (checkSelfPermission(Manifest.permission.RECORD_AUDIO) != PackageManager.PERMISSION_GRANTED) {
            requestPermissions(new String[]{Manifest.permission.RECORD_AUDIO}, REQUEST_AUDIO);
            return;
        }
        startRecognition();
    }

    private void startRecognition() {
        if (speechRecognizer == null) {
            speechRecognizer = SpeechRecognizer.createSpeechRecognizer(this);
            if (speechRecognizer == null) {
                statusView.setText(R.string.voice_unavailable);
                return;
            }
            speechRecognizer.setRecognitionListener(new RecognitionListener() {
                @Override
                public void onReadyForSpeech(Bundle params) {
                }

                @Override
                public void onBeginningOfSpeech() {
                }

                @Override
                public void onRmsChanged(float rmsdB) {
                }

                @Override
                public void onBufferReceived(byte[] buffer) {
                }

                @Override
                public void onEndOfSpeech() {
                }

                @Override
                public void onError(int error) {
                    statusView.setText(getString(R.string.voice_error, error));
                }

                @Override
                public void onResults(Bundle results) {
                    ArrayList<String> matches = results.getStringArrayList(
                            SpeechRecognizer.RESULTS_RECOGNITION
                    );
                    if (matches == null || matches.isEmpty()) {
                        statusView.setText(R.string.unsupported_command);
                        return;
                    }
                    String text = matches.get(0);
                    transcriptView.setText(text);
                    PendingAction action = PendingAction.fromTranscript(text);
                    if (action == null) {
                        statusView.setText(R.string.unsupported_command);
                        return;
                    }
                    pendingAction = action;
                    approveButton.setEnabled(true);
                    denyButton.setEnabled(true);
                    statusView.setText(getString(R.string.review_action, labelFor(action)));
                }

                @Override
                public void onPartialResults(Bundle partialResults) {
                }

                @Override
                public void onEvent(int eventType, Bundle params) {
                }
            });
        }
        Intent intent = new Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH);
        intent.putExtra(
                RecognizerIntent.EXTRA_LANGUAGE_MODEL,
                RecognizerIntent.LANGUAGE_MODEL_FREE_FORM
        );
        intent.putExtra(RecognizerIntent.EXTRA_LANGUAGE, Locale.getDefault());
        intent.putExtra(RecognizerIntent.EXTRA_PROMPT, getString(R.string.voice_prompt));
        speechRecognizer.startListening(intent);
        statusView.setText(R.string.listening);
    }

    private void startPreview() {
        if (projectionManager == null) {
            return;
        }
        if (bound) {
            stopPreview();
        }
        startActivityForResult(projectionManager.createScreenCaptureIntent(), REQUEST_CAPTURE);
    }

    private void stopPreview() {
        if (bound) {
            unbindService(connection);
            bound = false;
        }
        captureService = null;
        stopService(new Intent(this, ScreenCaptureService.class));
        if (previewSurface != null) {
            previewSurface.release();
            previewSurface = null;
        }
        statusView.setText(R.string.preview_stopped);
    }

    @Override
    protected void onActivityResult(int requestCode, int resultCode, Intent data) {
        super.onActivityResult(requestCode, resultCode, data);
        if (requestCode != REQUEST_CAPTURE) {
            return;
        }
        if (resultCode != RESULT_OK || data == null) {
            statusView.setText(R.string.preview_cancelled);
            return;
        }
        Intent serviceIntent = new Intent(this, ScreenCaptureService.class);
        serviceIntent.setAction(ScreenCaptureService.ACTION_START);
        serviceIntent.putExtra(ScreenCaptureService.EXTRA_RESULT_CODE, resultCode);
        serviceIntent.putExtra(ScreenCaptureService.EXTRA_RESULT_DATA, data);
        startForegroundService(serviceIntent);
        bindService(serviceIntent, connection, BIND_AUTO_CREATE);
        statusView.setText(R.string.preview_starting);
    }

    private void executePendingAction() {
        if (pendingAction == null) {
            return;
        }
        boolean executed = false;
        if (pendingAction.type == PendingAction.SETTINGS) {
            startActivity(new Intent(Settings.ACTION_SETTINGS));
            executed = true;
        } else {
            SkydiveAccessibilityService accessibilityService =
                    SkydiveAccessibilityService.getInstance();
            if (accessibilityService != null) {
                int globalAction;
                if (pendingAction.type == PendingAction.HOME) {
                    globalAction = android.accessibilityservice.AccessibilityService.GLOBAL_ACTION_HOME;
                } else if (pendingAction.type == PendingAction.BACK) {
                    globalAction = android.accessibilityservice.AccessibilityService.GLOBAL_ACTION_BACK;
                } else {
                    globalAction = android.accessibilityservice.AccessibilityService.GLOBAL_ACTION_NOTIFICATIONS;
                }
                executed = accessibilityService.executeGlobalAction(globalAction);
            }
        }
        if (executed) {
            statusView.setText(getString(R.string.action_executed, labelFor(pendingAction)));
            clearPendingAction();
        } else {
            statusView.setText(R.string.accessibility_required);
        }
    }

    private void denyPendingAction() {
        clearPendingAction();
        statusView.setText(R.string.action_denied);
    }

    private void clearPendingAction() {
        pendingAction = null;
        approveButton.setEnabled(false);
        denyButton.setEnabled(false);
    }

    private String labelFor(PendingAction action) {
        switch (action.type) {
            case PendingAction.HOME:
                return getString(R.string.action_home);
            case PendingAction.BACK:
                return getString(R.string.action_back);
            case PendingAction.SETTINGS:
                return getString(R.string.action_settings);
            case PendingAction.NOTIFICATIONS:
                return getString(R.string.action_notifications);
            default:
                return getString(R.string.app_name);
        }
    }

    @Override
    public void onRequestPermissionsResult(int requestCode, String[] permissions, int[] grantResults) {
        super.onRequestPermissionsResult(requestCode, permissions, grantResults);
        if (requestCode != REQUEST_AUDIO) {
            return;
        }
        if (grantResults.length > 0 && grantResults[0] == PackageManager.PERMISSION_GRANTED) {
            startRecognition();
        } else {
            statusView.setText(R.string.audio_permission_required);
        }
    }

    @Override
    protected void onDestroy() {
        if (speechRecognizer != null) {
            speechRecognizer.destroy();
            speechRecognizer = null;
        }
        if (bound) {
            unbindService(connection);
            bound = false;
        }
        stopService(new Intent(this, ScreenCaptureService.class));
        if (previewSurface != null) {
            previewSurface.release();
            previewSurface = null;
        }
        super.onDestroy();
    }
}

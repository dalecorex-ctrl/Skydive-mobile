package com.dalecorex.skydive;

import java.util.Locale;

public final class PendingAction {
    public static final int HOME = 1;
    public static final int BACK = 2;
    public static final int SETTINGS = 3;
    public static final int NOTIFICATIONS = 4;

    public final int type;

    private PendingAction(int type) {
        this.type = type;
    }

    public static PendingAction fromTranscript(String transcript) {
        String text = transcript.toLowerCase(Locale.US).trim();
        if (text.contains("home")) {
            return new PendingAction(HOME);
        }
        if (text.contains("back")) {
            return new PendingAction(BACK);
        }
        if (text.contains("settings")) {
            return new PendingAction(SETTINGS);
        }
        if (text.contains("notification")) {
            return new PendingAction(NOTIFICATIONS);
        }
        return null;
    }
}

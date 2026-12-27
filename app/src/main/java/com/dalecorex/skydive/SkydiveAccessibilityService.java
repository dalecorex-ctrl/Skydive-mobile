package com.dalecorex.skydive;

import android.accessibilityservice.AccessibilityService;
import android.view.accessibility.AccessibilityEvent;

public class SkydiveAccessibilityService extends AccessibilityService {
    private static SkydiveAccessibilityService instance;

    public static SkydiveAccessibilityService getInstance() {
        return instance;
    }

    @Override
    protected void onServiceConnected() {
        super.onServiceConnected();
        instance = this;
    }

    @Override
    public void onDestroy() {
        if (instance == this) {
            instance = null;
        }
        super.onDestroy();
    }

    @Override
    public void onInterrupt() {
    }

    @Override
    public void onAccessibilityEvent(AccessibilityEvent event) {
    }

    public boolean executeGlobalAction(int action) {
        return performGlobalAction(action);
    }
}

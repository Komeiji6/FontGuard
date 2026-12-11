package io.github.fontguard;

import android.accessibilityservice.AccessibilityService;
import android.util.Log;
import android.view.accessibility.AccessibilityEvent;

/**
 * A deliberately minimal accessibility service.
 *
 * It does not read the screen. Its only job is to host a process that stays
 * alive and keeps the CHECK_TIME_UP receiver registered. The system binds this
 * service, so it survives most background restrictions.
 */
public class GuardAccessibilityService extends AccessibilityService {
    private static final String TAG = "FontGuard";

    @Override
    protected void onServiceConnected() {
        super.onServiceConnected();
        Log.i(TAG, "accessibility connected");
        GuardRuntime.start(this);
    }

    @Override
    public void onAccessibilityEvent(AccessibilityEvent event) {
        // Intentionally empty: FontGuard never reads screen content.
    }

    @Override
    public void onInterrupt() {
        // Intentionally empty.
    }

    @Override
    public void onDestroy() {
        Log.i(TAG, "accessibility destroyed");
        super.onDestroy();
    }
}
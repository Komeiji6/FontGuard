package io.github.fontguard;

import android.accessibilityservice.AccessibilityService;
import android.content.ComponentName;
import android.content.Context;
import android.content.Intent;
import android.provider.Settings;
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

    private static volatile boolean connected;

    static boolean isConnected() {
        return connected;
    }

    static boolean isListed(Context context) {
        String services = Settings.Secure.getString(
                context.getContentResolver(),
                Settings.Secure.ENABLED_ACCESSIBILITY_SERVICES);
        if (services == null) {
            return false;
        }
        ComponentName target = new ComponentName(context, GuardAccessibilityService.class);
        for (String part : services.split(":")) {
            if (target.equals(ComponentName.unflattenFromString(part))) {
                return true;
            }
        }
        return false;
    }

    static boolean isEnabled(Context context) {
        int enabled = Settings.Secure.getInt(
                context.getContentResolver(),
                Settings.Secure.ACCESSIBILITY_ENABLED, 0);
        return enabled == 1 && isListed(context);
    }

    @Override
    protected void onServiceConnected() {
        super.onServiceConnected();
        connected = true;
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
    public boolean onUnbind(Intent intent) {
        connected = false;
        Log.i(TAG, "accessibility unbound");
        return super.onUnbind(intent);
    }

    @Override
    public void onDestroy() {
        connected = false;
        Log.i(TAG, "accessibility destroyed");
        super.onDestroy();
    }
}
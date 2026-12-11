package io.github.fontguard;

import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;
import android.content.IntentFilter;
import android.os.Build;
import android.util.Log;

/**
 * Keeps one dynamic receiver registered for the MIUI/HyperOS theme check.
 *
 * The receiver must be registered from a process that stays alive. The
 * accessibility service is the primary host; the foreground service is a
 * fallback and also keeps the process alive.
 */
final class GuardRuntime {
    private static final String ACTION_CHECK_TIME_UP = "miui.intent.action.CHECK_TIME_UP";
    private static final String ACTION_CHECK_THEME_UPDATE = "miui.intent.action.CHECK_THEME_UPDATE";

    private static final String TAG = "FontGuard";
    private static BroadcastReceiver receiver;
    private static boolean registered;

    private GuardRuntime() {
    }

    static synchronized void start(Context context) {
        Context app = context.getApplicationContext();
        ensureReceiver(app);
        GuardService.start(app);
    }

    static synchronized void stop(Context context) {
        Context app = context.getApplicationContext();
        unregister(app);
        GuardService.stop(app);
    }

    static synchronized void ensureReceiver(Context context) {
        Context app = context.getApplicationContext();
        if (!Prefs.isEnabled(app) || registered) {
            return;
        }
        if (receiver == null) {
            receiver = new GuardReceiver();
        }
        IntentFilter filter = new IntentFilter();
        filter.addAction(ACTION_CHECK_TIME_UP);
        filter.addAction(ACTION_CHECK_THEME_UPDATE);
        // Must be higher than system_server's default priority (0).
        filter.setPriority(999);
        try {
            if (Build.VERSION.SDK_INT >= 33) {
                // System broadcasts: the receiver must be exported.
                app.registerReceiver(receiver, filter, Context.RECEIVER_EXPORTED);
            } else {
                app.registerReceiver(receiver, filter);
            }
            registered = true;
            Log.i(TAG, "receiver registered");
        } catch (Throwable t) {
            Log.e(TAG, "registerReceiver failed", t);
        }
    }

    private static synchronized void unregister(Context context) {
        if (!registered) {
            return;
        }
        try {
            context.getApplicationContext().unregisterReceiver(receiver);
        } catch (Throwable t) {
            Log.w(TAG, "unregisterReceiver failed", t);
        }
        registered = false;
        Log.i(TAG, "receiver unregistered");
    }

    private static final class GuardReceiver extends BroadcastReceiver {
        @Override
        public void onReceive(Context context, Intent intent) {
            String action = intent == null ? "null" : intent.getAction();

            boolean ordered = false;
            try {
                ordered = isOrderedBroadcast();
            } catch (Throwable ignored) {
            }

            if (ordered) {
                try {
                    abortBroadcast();
                } catch (Throwable t) {
                    Log.w(TAG, "abortBroadcast failed", t);
                }
            }

            Log.i(TAG, action + " intercepted (ordered=" + ordered + ")");
        }
    }
}
package io.github.fontguard;

import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;
import android.util.Log;

/**
 * Restarts the guard after boot or an app update.
 */
public class BootReceiver extends BroadcastReceiver {
    private static final String TAG = "FontGuard";

    @Override
    public void onReceive(Context context, Intent intent) {
        Log.i(TAG, "boot: " + (intent == null ? "null" : intent.getAction()));
        GuardRuntime.start(context);
    }
}
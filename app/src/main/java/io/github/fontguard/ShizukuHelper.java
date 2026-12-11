package io.github.fontguard;

import android.content.ComponentName;
import android.content.Context;
import android.content.Intent;
import android.content.pm.PackageManager;
import android.provider.Settings;
import android.util.Log;

import java.io.InputStream;
import java.lang.reflect.Method;

import rikka.shizuku.Shizuku;

final class ShizukuHelper {
    private static final String TAG = "FontGuard";
    private static final String SHIZUKU_PACKAGE = "moe.shizuku.privileged.api";

    private ShizukuHelper() {
    }

    static boolean isRunning() {
        try {
            return Shizuku.pingBinder();
        } catch (Throwable t) {
            return false;
        }
    }

    static boolean hasPermission() {
        try {
            return Shizuku.checkSelfPermission() == PackageManager.PERMISSION_GRANTED;
        } catch (Throwable t) {
            return false;
        }
    }

    static void requestPermission(int requestCode) {
        try {
            Shizuku.requestPermission(requestCode);
        } catch (Throwable t) {
            Log.w(TAG, "requestPermission", t);
        }
    }

    static boolean openManager(Context context) {
        try {
            Intent i = context.getPackageManager().getLaunchIntentForPackage(SHIZUKU_PACKAGE);
            if (i != null) {
                i.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
                context.startActivity(i);
                return true;
            }
        } catch (Throwable t) {
            Log.w(TAG, "openManager", t);
        }
        return false;
    }

    /**
     * Uses Shizuku's shell identity to enable the accessibility service and
     * write the MIUI/HyperOS keep-alive settings.
     */
    static boolean enableAccessibility(Context context) {
        try {
            String pkg = context.getPackageName();
            ComponentName cn = new ComponentName(context, GuardAccessibilityService.class);
            String component = cn.flattenToString();

            String current = Settings.Secure.getString(
                    context.getContentResolver(),
                    Settings.Secure.ENABLED_ACCESSIBILITY_SERVICES);
            if (current == null) {
                current = "";
            }
            if (!current.contains(component)) {
                String value = current.isEmpty() ? component : current + ":" + component;
                if (!run("settings put secure enabled_accessibility_services '" + value + "'")) {
                    return false;
                }
            }

            // MIUI: keep the accessibility service from being turned off automatically.
            String exempt = Settings.Secure.getString(
                    context.getContentResolver(), "accessibility_turn_off_skip_package");
            if (exempt == null) {
                exempt = "";
            }
            if (!exempt.contains(pkg)) {
                String value = exempt.isEmpty() ? pkg : exempt + ":" + pkg;
                run("settings put secure accessibility_turn_off_skip_package '" + value + "'");
            }

            // Battery whitelist, also useful on MIUI/HyperOS.
            run("cmd deviceidle whitelist +" + pkg);

            if (!run("settings put secure accessibility_enabled 1")) {
                return false;
            }

            String after = Settings.Secure.getString(
                    context.getContentResolver(),
                    Settings.Secure.ENABLED_ACCESSIBILITY_SERVICES);
            int enabled = Settings.Secure.getInt(
                    context.getContentResolver(),
                    Settings.Secure.ACCESSIBILITY_ENABLED, 0);
            return after != null && after.contains(component) && enabled == 1;
        } catch (Throwable t) {
            Log.w(TAG, "enableAccessibility", t);
            return false;
        }
    }

    /**
     * Shizuku 13.x has a private newProcess(String[], String[], String) helper.
     * Reflection keeps this app compatible with the public API surface.
     */
    private static boolean run(String command) {
        Process process = null;
        try {
            Method newProcess = Shizuku.class.getDeclaredMethod(
                    "newProcess", String[].class, String[].class, String.class);
            newProcess.setAccessible(true);
            process = (Process) newProcess.invoke(
                    null, new String[]{"sh", "-c", command}, null, null);
            if (process == null) {
                return false;
            }
            drain(process.getInputStream());
            drain(process.getErrorStream());
            return process.waitFor() == 0;
        } catch (Throwable t) {
            Log.w(TAG, "run failed: " + command, t);
            return false;
        } finally {
            if (process != null) {
                try {
                    process.destroy();
                } catch (Throwable ignored) {
                }
            }
        }
    }

    private static void drain(InputStream in) {
        if (in == null) {
            return;
        }
        try {
            byte[] buffer = new byte[1024];
            while (in.read(buffer) != -1) {
                // discard
            }
        } catch (Throwable ignored) {
        } finally {
            try {
                in.close();
            } catch (Throwable ignored) {
            }
        }
    }
}
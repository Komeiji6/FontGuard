package io.github.fontguard;

import android.Manifest;
import android.annotation.SuppressLint;
import android.app.Activity;
import android.app.AppOpsManager;
import android.content.ActivityNotFoundException;
import android.content.ComponentName;
import android.content.Context;
import android.content.Intent;
import android.content.pm.PackageManager;
import android.graphics.Insets;
import android.net.Uri;
import android.os.Build;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.os.PowerManager;
import android.provider.Settings;
import android.view.View;
import android.view.WindowInsets;
import android.widget.Button;
import android.widget.Switch;
import android.widget.TextView;
import android.widget.Toast;

import java.lang.reflect.Method;

import rikka.shizuku.Shizuku;

public class MainActivity extends Activity {
    private static final int NOTIFICATION_REQUEST_CODE = 100;
    private static final int SHIZUKU_REQUEST_CODE = 200;
    private static final int OP_AUTO_START = 10008; // MIUI's private autostart app-op.

    private final Handler handler = new Handler(Looper.getMainLooper());
    private Switch switchEnabled;
    private Button buttonShizuku;
    private Button buttonAccessibility;
    private TextView statusService;
    private TextView statusAccessibility;
    private TextView statusBattery;
    private TextView statusAutostart;
    private TextView statusShizuku;

    private final Shizuku.OnRequestPermissionResultListener permissionListener =
            (requestCode, grantResult) -> {
                if (requestCode != SHIZUKU_REQUEST_CODE) {
                    return;
                }
                if (grantResult == PackageManager.PERMISSION_GRANTED) {
                    runShizukuEnable();
                } else {
                    Toast.makeText(this, "Shizuku 未授权", Toast.LENGTH_SHORT).show();
                    updateStatus();
                }
            };

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        setContentView(R.layout.activity_main);
        applyWindowInsets();

        switchEnabled = findViewById(R.id.switch_enabled);
        buttonShizuku = findViewById(R.id.btn_shizuku);
        buttonAccessibility = findViewById(R.id.btn_accessibility);
        statusService = findViewById(R.id.status_service);
        statusAccessibility = findViewById(R.id.status_accessibility);
        statusBattery = findViewById(R.id.status_battery);
        statusAutostart = findViewById(R.id.status_autostart);
        statusShizuku = findViewById(R.id.status_shizuku);

        switchEnabled.setChecked(Prefs.isEnabled(this));
        switchEnabled.setOnCheckedChangeListener((buttonView, isChecked) -> {
            Prefs.setEnabled(this, isChecked);
            if (isChecked) {
                GuardRuntime.start(this);
            } else {
                GuardRuntime.stop(this);
            }
            updateStatus();
            handler.postDelayed(this::updateStatus, 700);
        });

        buttonShizuku.setOnClickListener(v -> onShizukuClicked());
        buttonAccessibility.setOnClickListener(v -> openAccessibilitySettings());
        findViewById(R.id.btn_battery).setOnClickListener(v -> requestIgnoreBattery());
        findViewById(R.id.btn_autostart).setOnClickListener(v -> openAutostartSettings());
        findViewById(R.id.btn_details).setOnClickListener(v -> openAppDetails());

        try {
            Shizuku.addRequestPermissionResultListener(permissionListener);
        } catch (Throwable ignored) {
        }

        if (Build.VERSION.SDK_INT >= 33
                && checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS)
                != PackageManager.PERMISSION_GRANTED) {
            requestPermissions(
                    new String[]{Manifest.permission.POST_NOTIFICATIONS},
                    NOTIFICATION_REQUEST_CODE);
        }

        if (Prefs.isEnabled(this)) {
            GuardRuntime.start(this);
            handler.postDelayed(this::updateStatus, 700);
        }
    }

    @Override
    protected void onResume() {
        super.onResume();
        updateStatus();
    }

    @Override
    protected void onDestroy() {
        handler.removeCallbacksAndMessages(null);
        try {
            Shizuku.removeRequestPermissionResultListener(permissionListener);
        } catch (Throwable ignored) {
        }
        super.onDestroy();
    }

    @SuppressWarnings("deprecation")
    private void applyWindowInsets() {
        View root = findViewById(R.id.root_scroll);
        if (root == null) {
            return;
        }
        final int left = root.getPaddingLeft();
        final int top = root.getPaddingTop();
        final int right = root.getPaddingRight();
        final int bottom = root.getPaddingBottom();
        root.setOnApplyWindowInsetsListener((v, insets) -> {
            int insetTop;
            int insetBottom;
            if (Build.VERSION.SDK_INT >= 30) {
                Insets bars = insets.getInsets(
                        WindowInsets.Type.systemBars() | WindowInsets.Type.displayCutout());
                insetTop = bars.top;
                insetBottom = bars.bottom;
            } else {
                insetTop = insets.getSystemWindowInsetTop();
                insetBottom = insets.getSystemWindowInsetBottom();
            }
            v.setPadding(left, top + insetTop, right, bottom + insetBottom);
            return insets;
        });
        root.requestApplyInsets();
    }

    private void updateStatus() {
        boolean enabled = Prefs.isEnabled(this);
        switchEnabled.setChecked(enabled);

        boolean accessibilityOn = isAccessibilityEnabled();
        boolean running = enabled && GuardService.isRunning();
        buttonAccessibility.setText(accessibilityOn ? "无障碍设置" : "开启无障碍");
        statusService.setText("服务：" + (running ? "运行中" : "未运行"));
        statusAccessibility.setText("无障碍：" + (accessibilityOn ? "已开启" : "未开启"));
        statusBattery.setText("电池：" + (isIgnoringBattery() ? "无限制" : "未设置"));
        Boolean autostart = isAutostartEnabled();
        statusAutostart.setText("自启动：" + (autostart == null ? "未知" : (autostart ? "已开启" : "未开启")));

        boolean shizukuRunning = ShizukuHelper.isRunning();
        if (!shizukuRunning) {
            statusShizuku.setText("Shizuku：未运行");
            buttonShizuku.setText("打开 Shizuku");
        } else if (!ShizukuHelper.hasPermission()) {
            statusShizuku.setText("Shizuku：未授权");
            buttonShizuku.setText("授权 Shizuku");
        } else {
            statusShizuku.setText("Shizuku：已授权");
            buttonShizuku.setText("Shizuku 一键开启");
        }
    }

    private boolean isAccessibilityEnabled() {
        int enabled = Settings.Secure.getInt(
                getContentResolver(), Settings.Secure.ACCESSIBILITY_ENABLED, 0);
        if (enabled != 1) {
            return false;
        }
        String services = Settings.Secure.getString(
                getContentResolver(), Settings.Secure.ENABLED_ACCESSIBILITY_SERVICES);
        if (services == null) {
            return false;
        }
        ComponentName cn = new ComponentName(this, GuardAccessibilityService.class);
        return services.contains(cn.flattenToString());
    }

    private boolean isIgnoringBattery() {
        PowerManager pm = (PowerManager) getSystemService(POWER_SERVICE);
        return pm != null && pm.isIgnoringBatteryOptimizations(getPackageName());
    }

    @SuppressLint("PrivateApi")
    private Boolean isAutostartEnabled() {
        try {
            AppOpsManager appOps = (AppOpsManager) getSystemService(Context.APP_OPS_SERVICE);
            if (appOps != null) {
                Method method = AppOpsManager.class.getMethod(
                        "checkOpNoThrow", int.class, int.class, String.class);
                int mode = (Integer) method.invoke(
                        appOps, OP_AUTO_START, getApplicationInfo().uid, getPackageName());
                return mode == AppOpsManager.MODE_ALLOWED;
            }
        } catch (Throwable ignored) {
        }
        try {
            Class<?> clazz = Class.forName("android.miui.AppOpsUtils");
            Method method = clazz.getDeclaredMethod(
                    "getApplicationAutoStart", Context.class, String.class);
            method.setAccessible(true);
            Object value = method.invoke(null, this, getPackageName());
            if (value instanceof Integer) {
                return (Integer) value == 0;
            }
        } catch (Throwable ignored) {
        }
        return null;
    }

    private void onShizukuClicked() {
        if (!ShizukuHelper.isRunning()) {
            if (!ShizukuHelper.openManager(this)) {
                Toast.makeText(this, "请先安装并启动 Shizuku", Toast.LENGTH_LONG).show();
            }
            return;
        }
        if (!ShizukuHelper.hasPermission()) {
            ShizukuHelper.requestPermission(SHIZUKU_REQUEST_CODE);
            Toast.makeText(this, "请在 Shizuku 中允许", Toast.LENGTH_LONG).show();
            return;
        }
        runShizukuEnable();
    }

    private void runShizukuEnable() {
        boolean ok = ShizukuHelper.enableAccessibility(this);
        if (ok) {
            Toast.makeText(this, "已开启", Toast.LENGTH_SHORT).show();
            handler.postDelayed(this::updateStatus, 1200);
        } else {
            Toast.makeText(this, "Shizuku 开启失败，请手动开启", Toast.LENGTH_LONG).show();
            openAccessibilitySettings();
        }
    }

    private void openAccessibilitySettings() {
        try {
            startActivity(new Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS));
            Toast.makeText(this, "请开启「字体守护」", Toast.LENGTH_LONG).show();
        } catch (Throwable t) {
            Toast.makeText(this, "无法打开无障碍设置", Toast.LENGTH_SHORT).show();
        }
    }

    private void requestIgnoreBattery() {
        try {
            startActivity(new Intent(
                    Settings.ACTION_REQUEST_IGNORE_BATTERY_OPTIMIZATIONS,
                    Uri.parse("package:" + getPackageName())));
        } catch (ActivityNotFoundException e) {
            try {
                startActivity(new Intent(Settings.ACTION_IGNORE_BATTERY_OPTIMIZATION_SETTINGS));
            } catch (ActivityNotFoundException e2) {
                Toast.makeText(this, "无法打开电池设置", Toast.LENGTH_SHORT).show();
            }
        }
    }

    private void openAutostartSettings() {
        try {
            Intent intent = new Intent("miui.intent.action.OP_AUTO_START");
            intent.putExtra("extra_package_name", getPackageName());
            startActivity(intent);
        } catch (Throwable t) {
            try {
                Intent intent = new Intent();
                intent.setComponent(new ComponentName(
                        "com.miui.securitycenter",
                        "com.miui.permcenter.autostart.AutoStartManagementActivity"));
                startActivity(intent);
            } catch (Throwable t2) {
                Toast.makeText(this, "无法打开自启动设置", Toast.LENGTH_SHORT).show();
                openAppDetails();
            }
        }
    }

    private void openAppDetails() {
        try {
            startActivity(new Intent(
                    Settings.ACTION_APPLICATION_DETAILS_SETTINGS,
                    Uri.parse("package:" + getPackageName())));
        } catch (ActivityNotFoundException e) {
            Toast.makeText(this, "无法打开应用详情", Toast.LENGTH_SHORT).show();
        }
    }
}
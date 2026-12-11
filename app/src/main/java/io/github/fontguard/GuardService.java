package io.github.fontguard;

import android.app.Notification;
import android.app.NotificationChannel;
import android.app.NotificationManager;
import android.app.PendingIntent;
import android.app.Service;
import android.content.Context;
import android.content.Intent;
import android.content.pm.ServiceInfo;
import android.os.Build;
import android.os.IBinder;
import android.util.Log;

/**
 * Foreground-service fallback. Keeps the process alive when the accessibility
 * service is not connected and re-registers the theme-check receiver.
 */
public class GuardService extends Service {
    private static final String CHANNEL_ID = "font_guard_keepalive";
    private static final int NOTIFICATION_ID = 1001;

    private static final String TAG = "FontGuard";
    private static volatile boolean running;

    static void start(Context context) {
        Context app = context.getApplicationContext();
        if (!Prefs.isEnabled(app)) {
            return;
        }
        try {
            Intent i = new Intent(app, GuardService.class);
            app.startForegroundService(i);
        } catch (Throwable t) {
            Log.w(TAG, "startForegroundService failed", t);
        }
    }

    static void stop(Context context) {
        try {
            context.getApplicationContext().stopService(new Intent(context, GuardService.class));
        } catch (Throwable t) {
            Log.w(TAG, "stopService failed", t);
        }
    }

    static boolean isRunning() {
        return running;
    }

    @Override
    public void onCreate() {
        super.onCreate();
        createChannel(this);
        Notification n = buildNotification(this);
        if (Build.VERSION.SDK_INT >= 34) {
            startForeground(NOTIFICATION_ID, n, ServiceInfo.FOREGROUND_SERVICE_TYPE_SPECIAL_USE);
        } else {
            startForeground(NOTIFICATION_ID, n);
        }
        running = true;
        GuardRuntime.ensureReceiver(this);
        Log.i(TAG, "service created");
    }

    @Override
    public int onStartCommand(Intent intent, int flags, int startId) {
        if (!Prefs.isEnabled(this)) {
            stopSelf();
            return START_NOT_STICKY;
        }
        return START_STICKY;
    }

    @Override
    public void onDestroy() {
        running = false;
        Log.i(TAG, "service destroyed");
        super.onDestroy();
    }

    @Override
    public IBinder onBind(Intent intent) {
        return null;
    }

    private static void createChannel(Context context) {
        NotificationManager nm = (NotificationManager) context.getSystemService(Context.NOTIFICATION_SERVICE);
        if (nm == null) {
            return;
        }
        NotificationChannel ch = new NotificationChannel(
                CHANNEL_ID, "字体守护保活", NotificationManager.IMPORTANCE_LOW);
        ch.setDescription("保持字体守护进程运行");
        ch.setShowBadge(false);
        nm.createNotificationChannel(ch);
    }

    private static Notification buildNotification(Context context) {
        Intent open = new Intent(context, MainActivity.class);
        open.setFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_CLEAR_TOP);
        PendingIntent pi = PendingIntent.getActivity(
                context, 0, open,
                PendingIntent.FLAG_UPDATE_CURRENT | PendingIntent.FLAG_IMMUTABLE);

        Notification.Builder b = new Notification.Builder(context, CHANNEL_ID);
        b.setSmallIcon(R.drawable.ic_notification)
                .setContentTitle("字体守护")
                .setContentText("守护运行中")
                .setContentIntent(pi)
                .setOngoing(true)
                .setOnlyAlertOnce(true)
                .setShowWhen(false);
        if (Build.VERSION.SDK_INT >= 31) {
            b.setForegroundServiceBehavior(Notification.FOREGROUND_SERVICE_IMMEDIATE);
        }
        return b.build();
    }
}
package com.jev.stream.service;

import android.app.Notification;
import android.app.NotificationChannel;
import android.app.NotificationManager;
import android.app.PendingIntent;
import android.app.Service;
import android.content.Context;
import android.content.Intent;
import android.os.Build;
import android.os.IBinder;
import android.os.PowerManager;

/**
 * 同传会话前台服务。
 *
 * 2.1 把识别完全挂在 MainActivity 上，没有前台服务也没有 wake lock
 * （manifest 申请了 FOREGROUND_SERVICE / POST_NOTIFICATIONS 却没用），
 * 锁屏、切后台、息屏就断。这里起一个 microphone 类型的前台服务并持 wake lock，
 * 让会话在后台继续跑。
 */
public class InterpreterService extends Service {

    public static final String CHANNEL = "jev_session";
    public static final String ACTION_START = "com.jev.stream.START";
    public static final String ACTION_STOP = "com.jev.stream.STOP";

    private static volatile boolean running = false;
    private PowerManager.WakeLock wakeLock;

    public static boolean isRunning() {
        return running;
    }

    public static void start(Context ctx) {
        Intent i = new Intent(ctx, InterpreterService.class);
        i.setAction(ACTION_START);
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            ctx.startForegroundService(i);
        } else {
            ctx.startService(i);
        }
    }

    public static void stop(Context ctx) {
        Intent i = new Intent(ctx, InterpreterService.class);
        i.setAction(ACTION_STOP);
        try {
            ctx.startService(i);
        } catch (Throwable ignored) {
            ctx.stopService(new Intent(ctx, InterpreterService.class));
        }
    }

    @Override
    public int onStartCommand(Intent intent, int flags, int startId) {
        String action = intent == null ? ACTION_START : intent.getAction();
        if (ACTION_STOP.equals(action)) {
            shutdown();
            return START_NOT_STICKY;
        }
        ensureChannel();
        try {
            startForeground(1001, buildNotification());
        } catch (Throwable t) {
            // 缺少通知权限或前台类型不被允许时，退化为普通服务而不是崩溃
        }
        acquireWakeLock();
        running = true;
        return START_STICKY;
    }

    private void ensureChannel() {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.O) {
            return;
        }
        NotificationManager nm = (NotificationManager) getSystemService(Context.NOTIFICATION_SERVICE);
        if (nm == null) {
            return;
        }
        NotificationChannel ch = new NotificationChannel(CHANNEL,
                "\u540c\u4f20\u4f1a\u8bdd", NotificationManager.IMPORTANCE_LOW);
        ch.setShowBadge(false);
        nm.createNotificationChannel(ch);
    }

    private Notification buildNotification() {
        Intent open = new Intent();
        open.setClassName(getPackageName(), "com.jev.stream.ui.MainActivity");
        int flag = Build.VERSION.SDK_INT >= Build.VERSION_CODES.M
                ? PendingIntent.FLAG_UPDATE_CURRENT | PendingIntent.FLAG_IMMUTABLE
                : PendingIntent.FLAG_UPDATE_CURRENT;
        PendingIntent pi = PendingIntent.getActivity(this, 0, open, flag);

        Notification.Builder b;
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            b = new Notification.Builder(this, CHANNEL);
        } else {
            b = new Notification.Builder(this);
        }
        b.setContentTitle("JEV Stream \u540c\u4f20\u8fd0\u884c\u4e2d")
                .setContentText("\u6b63\u5728\u91c7\u96c6\u4e0e\u8f6c\u8bd1\uff0c\u70b9\u51fb\u8fd4\u56de")
                .setSmallIcon(android.R.drawable.ic_btn_speak_now)
                .setOngoing(true)
                .setContentIntent(pi);
        return b.build();
    }

    private void acquireWakeLock() {
        if (wakeLock != null && wakeLock.isHeld()) {
            return;
        }
        PowerManager pm = (PowerManager) getSystemService(Context.POWER_SERVICE);
        if (pm == null) {
            return;
        }
        wakeLock = pm.newWakeLock(PowerManager.PARTIAL_WAKE_LOCK, "jev:session");
        try {
            wakeLock.acquire();
        } catch (Throwable ignored) {
        }
    }

    private void shutdown() {
        running = false;
        if (wakeLock != null && wakeLock.isHeld()) {
            try {
                wakeLock.release();
            } catch (Throwable ignored) {
            }
        }
        wakeLock = null;
        try {
            stopForeground(true);
        } catch (Throwable ignored) {
        }
        stopSelf();
    }

    @Override
    public void onDestroy() {
        shutdown();
        super.onDestroy();
    }

    @Override
    public IBinder onBind(Intent intent) {
        return null;
    }
}

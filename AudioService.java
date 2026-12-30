package local.quiet.bili;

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

public final class AudioService extends Service {
    static final String CHANNEL_ID = "jingli_listen";
    static final int NOTIF_ID = 2026;
    static final String ACTION_START = "local.quiet.bili.AUDIO_START";
    static final String ACTION_TOGGLE = "local.quiet.bili.AUDIO_TOGGLE";
    static final String ACTION_STOP = "local.quiet.bili.AUDIO_STOP";
    static final String EXTRA_TITLE = "title";
    static final String EXTRA_AUTHOR = "author";
    static final String EXTRA_PLAYING = "playing";

    interface Callback {
        void onToggleFromNotification();
        void onStopFromNotification();
    }

    static volatile Callback callback;

    static void startOrUpdate(Context ctx, String title, String author, boolean playing) {
        Intent i = new Intent(ctx, AudioService.class);
        i.setAction(ACTION_START);
        i.putExtra(EXTRA_TITLE, title == null ? "静哩 · 听视频" : title);
        i.putExtra(EXTRA_AUTHOR, author == null ? "" : author);
        i.putExtra(EXTRA_PLAYING, playing);
        try {
            if (Build.VERSION.SDK_INT >= 26) ctx.startForegroundService(i);
            else ctx.startService(i);
        } catch (Exception ignored) {}
    }

    static void stop(Context ctx) {
        try {
            ctx.stopService(new Intent(ctx, AudioService.class));
        } catch (Exception ignored) {}
    }

    @Override
    public IBinder onBind(Intent intent) {
        return null;
    }

    @Override
    public int onStartCommand(Intent intent, int flags, int startId) {
        String action = intent != null ? intent.getAction() : null;
        if (ACTION_TOGGLE.equals(action)) {
            Callback cb = callback;
            if (cb != null) cb.onToggleFromNotification();
            return START_NOT_STICKY;
        }
        if (ACTION_STOP.equals(action)) {
            Callback cb = callback;
            if (cb != null) cb.onStopFromNotification();
            stopForeground(true);
            stopSelf();
            return START_NOT_STICKY;
        }
        String title = intent != null ? intent.getStringExtra(EXTRA_TITLE) : "静哩 · 听视频";
        String author = intent != null ? intent.getStringExtra(EXTRA_AUTHOR) : "";
        boolean playing = intent == null || intent.getBooleanExtra(EXTRA_PLAYING, true);
        Notification notif = buildNotification(title, author, playing);
        try {
            if (Build.VERSION.SDK_INT >= 29) {
                startForeground(NOTIF_ID, notif, ServiceInfo.FOREGROUND_SERVICE_TYPE_MEDIA_PLAYBACK);
            } else {
                startForeground(NOTIF_ID, notif);
            }
        } catch (Exception e) {
            try { startForeground(NOTIF_ID, notif); } catch (Exception ignored) {}
        }
        return START_NOT_STICKY;
    }

    @Override
    public void onDestroy() {
        try { stopForeground(true); } catch (Exception ignored) {}
        super.onDestroy();
    }

    private Notification buildNotification(String title, String author, boolean playing) {
        NotificationManager nm = (NotificationManager) getSystemService(NOTIFICATION_SERVICE);
        if (nm != null && Build.VERSION.SDK_INT >= 26) {
            NotificationChannel ch = new NotificationChannel(CHANNEL_ID, "听视频后台播放", NotificationManager.IMPORTANCE_LOW);
            ch.setShowBadge(false);
            ch.setSound(null, null);
            nm.createNotificationChannel(ch);
        }

        int piFlags = PendingIntent.FLAG_UPDATE_CURRENT | (Build.VERSION.SDK_INT >= 23 ? PendingIntent.FLAG_IMMUTABLE : 0);

        Intent openIntent = new Intent(this, Main.class);
        openIntent.setFlags(Intent.FLAG_ACTIVITY_SINGLE_TOP | Intent.FLAG_ACTIVITY_CLEAR_TOP);
        PendingIntent openPi = PendingIntent.getActivity(this, 1, openIntent, piFlags);

        Intent toggleIntent = new Intent(this, AudioService.class);
        toggleIntent.setAction(ACTION_TOGGLE);
        PendingIntent togglePi = PendingIntent.getService(this, 2, toggleIntent, piFlags);

        Intent stopIntent = new Intent(this, AudioService.class);
        stopIntent.setAction(ACTION_STOP);
        PendingIntent stopPi = PendingIntent.getService(this, 3, stopIntent, piFlags);

        Notification.Builder b = Build.VERSION.SDK_INT >= 26
            ? new Notification.Builder(this, CHANNEL_ID)
            : new Notification.Builder(this);

        String sub = (playing ? "🎧 听视频播放中" : "🎧 已暂停")
            + (author != null && !author.isEmpty() ? " · " + author : "");

        b.setSmallIcon(R.drawable.moon_tv)
            .setContentTitle(title != null && !title.isEmpty() ? title : "静哩")
            .setContentText(sub)
            .setOngoing(playing)
            .setContentIntent(openPi)
            .addAction(new Notification.Action.Builder(null, playing ? "暂停" : "播放", togglePi).build())
            .addAction(new Notification.Action.Builder(null, "退出听视频", stopPi).build());

        return b.build();
    }
}

package local.quiet.bili;

import android.app.Notification;
import android.media.session.MediaSession;
import android.media.session.PlaybackState;
import android.media.MediaMetadata;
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
    static final String ACTION_PREVIOUS="local.quiet.bili.AUDIO_PREVIOUS";
    static final String ACTION_NEXT="local.quiet.bili.AUDIO_NEXT";
    static final String ACTION_STOP = "local.quiet.bili.AUDIO_STOP";
    static final String EXTRA_TITLE = "title";
    static final String EXTRA_AUTHOR = "author";
    static final String EXTRA_PLAYING = "playing";

    interface Callback {
        void onToggleFromNotification();
        void onStopFromNotification();
        void onPlay(boolean play);
        void onSeek(long ms);
        void onSkip(int direction);
    }

    static volatile Callback callback;
    private MediaSession session;

    @Override public void onCreate(){
        super.onCreate();
        session=new MediaSession(this,"JingLi");
        session.setCallback(new MediaSession.Callback(){
            @Override public void onPlay(){Callback c=callback;if(c!=null)c.onPlay(true);}
            @Override public void onPause(){Callback c=callback;if(c!=null)c.onPlay(false);}
            @Override public void onSeekTo(long ms){Callback c=callback;if(c!=null)c.onSeek(ms);}
            @Override public void onSkipToPrevious(){Callback c=callback;if(c!=null)c.onSkip(-1);}
            @Override public void onSkipToNext(){Callback c=callback;if(c!=null)c.onSkip(1);}
            @Override public void onStop(){Callback c=callback;if(c!=null)c.onStopFromNotification();stopSelf();}
        });
        session.setActive(true);
    }

    static void startOrUpdate(Context ctx, String title, String author, boolean playing, int pos, int duration, float speed, boolean previous, boolean next) {
        Intent i = new Intent(ctx, AudioService.class);
        i.setAction(ACTION_START);
        i.putExtra(EXTRA_TITLE, title == null ? "静哩 · 听视频" : title);
        i.putExtra(EXTRA_AUTHOR, author == null ? "" : author);
        i.putExtra(EXTRA_PLAYING, playing);
        i.putExtra("pos",pos);
        i.putExtra("length",duration);
        i.putExtra("speed",speed);
        i.putExtra("previous",previous);
        i.putExtra("next",next);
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
        if(callback==null || intent==null){stopSelf();return START_NOT_STICKY;}
        String action = intent != null ? intent.getAction() : null;
        if (ACTION_TOGGLE.equals(action)) {
            Callback cb = callback;
            if (cb != null) cb.onToggleFromNotification();
            return START_NOT_STICKY;
        }
        if (ACTION_PREVIOUS.equals(action)||ACTION_NEXT.equals(action)){
            Callback cb=callback;
            if(cb!=null)cb.onSkip(ACTION_PREVIOUS.equals(action)?-1:1);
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
        session.setMetadata(new MediaMetadata.Builder()
            .putString(MediaMetadata.METADATA_KEY_TITLE,title)
            .putString(MediaMetadata.METADATA_KEY_ARTIST,author)
            .putLong(MediaMetadata.METADATA_KEY_DURATION,intent.getIntExtra("length",0)).build());
        session.setPlaybackState(new PlaybackState.Builder()
            .setActions(PlaybackState.ACTION_PLAY|PlaybackState.ACTION_PAUSE|PlaybackState.ACTION_PLAY_PAUSE
                |PlaybackState.ACTION_SEEK_TO|PlaybackState.ACTION_STOP
                |(intent.getBooleanExtra("previous",false)?PlaybackState.ACTION_SKIP_TO_PREVIOUS:0)
                |(intent.getBooleanExtra("next",false)?PlaybackState.ACTION_SKIP_TO_NEXT:0))
            .setState(playing?PlaybackState.STATE_PLAYING:PlaybackState.STATE_PAUSED,
                intent.getIntExtra("pos",0),playing?intent.getFloatExtra("speed",1f):0f).build());
        Notification notif = buildNotification(title,author,playing,intent.getBooleanExtra("previous",false),
            intent.getBooleanExtra("next",false));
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
        if(session!=null)session.release();
        super.onDestroy();
    }

    private Notification.Action skipAction(String action,String label,int icon,int id,int flags){
        Intent skip=new Intent(this,AudioService.class).setAction(action);
        PendingIntent pending=PendingIntent.getService(this,id,skip,flags);
        return new Notification.Action.Builder(icon,label,pending).build();
    }

    private Notification buildNotification(String title,String author,boolean playing,boolean previous,boolean next) {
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

        String sub = (playing ? "听视频播放中" : "已暂停")
            + (author != null && !author.isEmpty() ? " · " + author : "");

        session.setSessionActivity(openPi);
        b.setSmallIcon(R.drawable.moon_tv_mono)
            .setOnlyAlertOnce(true)
            .setVisibility(Notification.VISIBILITY_PRIVATE)
            .setContentTitle(title != null && !title.isEmpty() ? title : "静哩")
            .setContentText(sub)
            .setOngoing(playing)
            .setContentIntent(openPi);
        if(previous)b.addAction(skipAction(ACTION_PREVIOUS,"上一集",android.R.drawable.ic_media_previous,4,piFlags));
        b.addAction(new Notification.Action.Builder(playing?android.R.drawable.ic_media_pause:android.R.drawable.ic_media_play, playing ? "暂停" : "播放", togglePi).build());
        if(next)b.addAction(skipAction(ACTION_NEXT,"下一集",android.R.drawable.ic_media_next,5,piFlags));
        b.addAction(new Notification.Action.Builder(android.R.drawable.ic_menu_close_clear_cancel, "退出听视频", stopPi).build());

        int[] compact=previous&&next?new int[]{0,1,2}:new int[]{0,1};
        b.setStyle(new Notification.MediaStyle().setMediaSession(session.getSessionToken()).setShowActionsInCompactView(compact));
        return b.build();
    }
}

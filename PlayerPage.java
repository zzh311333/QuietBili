package local.quiet.bili;

import android.app.AlertDialog;
import android.content.ClipData;
import android.content.ClipboardManager;
import android.content.Context;
import android.content.Intent;
import android.content.SharedPreferences;
import android.content.pm.ActivityInfo;
import android.graphics.Color;
import android.graphics.SurfaceTexture;
import android.graphics.drawable.GradientDrawable;
import androidx.media3.common.C;
import androidx.media3.common.Player;
import androidx.media3.common.PlaybackException;
import androidx.media3.common.MediaItem;
import androidx.media3.common.VideoSize;
import androidx.media3.datasource.DefaultHttpDataSource;
import androidx.media3.exoplayer.*;
import androidx.media3.exoplayer.source.*;
import android.net.Uri;
import android.os.Handler;
import android.os.Looper;
import android.text.TextUtils;
import android.view.*;
import android.widget.*;
import java.util.*;
import org.json.*;

final class PlayerPage extends LinearLayout {
    final int accent;
    private static final float[] SPEEDS = {0.5f, 0.75f, 1.0f, 1.25f, 1.5f, 2.0f, 3.0f};
    private static final String PREF_LONG_PRESS_SPEED = "long_press_speed";
    private static final String PREF_SUBTITLE_SIZE = "subtitle_size";
    private static final float[] SUBTITLE_SIZES = {13f, 16f, 19f};
    private static final String[] SUBTITLE_SIZE_NAMES = {"小", "中", "大"};

    final Main app;
    final String bvid;
    final Handler ui = new Handler(Looper.getMainLooper());

    // Layout views
    final LinearLayout leftPane;
    final FrameLayout videoBox;
    final TextureView textureView;
    final DanmakuView danmakuView;
    final TextView subtitleView;
    final Listening listening;
    boolean loadingTracks,loadingCues;
    float videoSpeed;
    String videoLanguage;
    final ProgressBar spinner;
    final FrameLayout controlsOverlay;
    final LinearLayout topBar;
    final TextView topTitle;
    final TextView listenTopBtn;
    final TextView playPauseBtn, nextPlaybackBtn;
    final TextView timeLabel;
    final SeekBar seekBar;
    final TextView danmakuToggleBtn;
    final TextView danmakuSettingBtn;
    final TextView subtitleBtn;
    final TextView episodeBarBtn;
    final TextView qualityBtn;
    final TextView speedBtn;
    final TextView fullBtn;
    final TextView errorOverlay;
    final TextView gestureBadge;
    final SharedPreferences prefs;
    final Covers coverLoader = new Covers();

    final LinearLayout engageBar;
    final TextView likeBtn, coinBtn, commentBtn, shareBtn, favBtn, laterBtn;
    final ScrollView infoScroll;
    final LinearLayout infoBody;
    final TextView fullTitleView, authorView, viewsView, descView;
    final ImageView authorAvatar;
    final LinearLayout episodeBox;
    final TextView episodeHeaderTitle;
    final TextView prevEpBtn, nextEpBtn, allEpBtn;
    final HorizontalScrollView episodeScroll;
    final LinearLayout episodeRow;
    final CommentPanel comments;

    // Video metadata
    static final class EpisodeItem {
        final int index;
        final long cid;
        final String part;
        final int durationSec;
        EpisodeItem(int index, long cid, String part, int durationSec) {
            this.index = index;
            this.cid = cid;
            this.part = part;
            this.durationSec = durationSec;
        }
    }

    long aid;
    long currentCid;
    int currentEpisodeIndex;
    List<EpisodeItem> episodes = new ArrayList<>();
    int currentQn;
    String currentTitle = "";
    String currentAuthor = "";
    String currentCoverUrl = "";
    float playbackSpeed = 1.0f;
    boolean audioOnlyMode;
    boolean splitLandscape;
    boolean isLiked;
    boolean isFavoured;
    long likeCount;
    long favCount;
    long replyCount;
    long shareCount, coinCount;
    int coinLimit, givenCoins;
    boolean likeChanged, favoriteChanged, coinChanged;
    List<BiliApi.QualityOption> qualities = new ArrayList<>();
    JSONObject lastDashPlayInfo;
    List<BiliApi.SubtitleTrack> subtitleTracks = new ArrayList<>();
    BiliApi.SubtitleTrack activeSubtitleTrack;
    List<BiliApi.SubtitleCue> subtitleCues = Collections.emptyList();
    int subtitleSizeIdx;

    // Playback state
    Surface surface;
    boolean prepared;
    boolean userWantsPlay = true;
    boolean userSeeking;
    boolean controlsVisible = true;
    boolean fullscreen;
    boolean longPressing;
    float speedBeforeLongPress = 1.0f;
    boolean horizontalSeeking;
    float swipeStartX;
    float swipeStartY;
    int swipeStartPosMs;
    int swipeTargetPosMs;
    int videoWidth = 16;
    int videoHeight = 9;
    int durationMs;
    volatile int generation;
    volatile boolean released;

    private final Runnable hideControlsTask = () -> {
        if (!released && userWantsPlay && isPlaying()) {
            setControlsVisible(false);
        }
    };

    private final Runnable tickTask = new Runnable() {
        @Override
        public void run() {
            if (released) return;
            updateProgressAndSync();
            if(audioOnlyMode)listening.tick();
            ui.postDelayed(this, 250);
        }
    };

    final long requestedCid;
    JSONObject videoInfo;
    BiliApi.StreamBundle activeStream;
    private boolean enteringPip,pipSeekTools;
    boolean inPip, caching;
    private int pipAspect=1778;
    private final FrameLayout playerChrome;
    private final ProgressBar pipProgress;
    final ImageView poster;
    final SeekPreview preview;
    int swipeAxis, startVolume, lastVolume;
    float startBrightness, initialBrightness;
    final android.content.SharedPreferences progress;

    PlayerPage(Main a, String bvid, String initialTitle,long requestedCid) {
        super(a);
        this.app = a;
        this.bvid = bvid;
        this.prefs = a.records.settings;
        this.progress = a.records.progress;
        this.accent = a.accent();
        this.requestedCid = requestedCid;
        initialBrightness = a.getWindow().getAttributes().screenBrightness;
        this.subtitleSizeIdx = Math.max(0, Math.min(2, prefs.getInt(PREF_SUBTITLE_SIZE, 1)));
        setOrientation(VERTICAL);
        setBackgroundColor(0xff0d0d0d);

        leftPane = new LinearLayout(a);
        leftPane.setOrientation(VERTICAL);
        leftPane.setBackgroundColor(0xff000000);

        // --- Video Box ---
        videoBox = new FrameLayout(a) {
            @Override
            protected void onMeasure(int w, int h) {
                if (fullscreen || pipLayout()) {
                    super.onMeasure(w, h);
                } else {
                    int width = MeasureSpec.getSize(w);
                    int height = width * 9 / 16;
                    int screenH = getResources().getDisplayMetrics().heightPixels;
                    int maxH = splitLandscape
                        ? Math.max(1, (PlayerPage.this.getHeight()>0 ? PlayerPage.this.getHeight() : screenH) - app.dp(64))
                        : Math.max(app.dp(180), Math.round(screenH * 0.52f));
                    height = Math.min(height, maxH);
                    super.onMeasure(
                        MeasureSpec.makeMeasureSpec(width, MeasureSpec.EXACTLY),
                        MeasureSpec.makeMeasureSpec(height, MeasureSpec.EXACTLY)
                    );
                }
            }

            @Override
            protected void onSizeChanged(int w, int h, int oldw, int oldh) {
                super.onSizeChanged(w, h, oldw, oldh);
                post(PlayerPage.this::fitTexture);
            }
        };
        videoBox.setBackgroundColor(0xff000000);
        videoBox.setKeepScreenOn(true);

        textureView = new TextureView(a);
        textureView.setSurfaceTextureListener(new TextureView.SurfaceTextureListener() {
            @Override
            public void onSurfaceTextureAvailable(SurfaceTexture st, int width, int height) {
                surface = new Surface(st);
                if(engine!=null && !audioOnlyMode)engine.setVideoSurface(surface);
                fitTexture();
            }
            @Override
            public void onSurfaceTextureSizeChanged(SurfaceTexture st, int width, int height) {
                fitTexture();
            }
            @Override
            public boolean onSurfaceTextureDestroyed(SurfaceTexture st) {
                if(engine!=null)engine.clearVideoSurface();
                if (surface != null) {
                    surface.release();
                    surface = null;
                }
                return true;
            }
            @Override
            public void onSurfaceTextureUpdated(SurfaceTexture st) {}
        });
        poster=new ImageView(a);
        poster.setScaleType(ImageView.ScaleType.FIT_CENTER);
        poster.setAlpha(.64f);
        poster.setVisibility(INVISIBLE);
        videoBox.addView(textureView, new FrameLayout.LayoutParams(-1, -1, Gravity.CENTER));

        danmakuView = new DanmakuView(a);
        videoBox.addView(poster,new FrameLayout.LayoutParams(-1,-1));

        // Hide all normal controls as a group so playback callbacks cannot expose them in PiP.
        playerChrome=new FrameLayout(a);
        videoBox.addView(playerChrome,new FrameLayout.LayoutParams(-1,-1));
        pipProgress=createPipProgress();
        FrameLayout.LayoutParams pipTrack=new FrameLayout.LayoutParams(-1,a.dp(3),Gravity.BOTTOM);
        pipTrack.setMargins(a.dp(9),0,a.dp(9),a.dp(6));
        videoBox.addView(pipProgress,pipTrack);
        playerChrome.addView(danmakuView, new FrameLayout.LayoutParams(-1, -1));

        subtitleView = new TextView(a);
        subtitleView.setTextColor(0xffffffff);
        subtitleView.setTextSize(SUBTITLE_SIZES[subtitleSizeIdx]);
        subtitleView.setGravity(Gravity.CENTER);
        subtitleView.setMaxLines(3);
        subtitleView.setPadding(a.dp(10), a.dp(4), a.dp(10), a.dp(4));
        subtitleView.setBackground(pill(0x99000000, a.dp(6)));
        subtitleView.setVisibility(GONE);
        FrameLayout.LayoutParams subLp = new FrameLayout.LayoutParams(-2, -2, Gravity.BOTTOM | Gravity.CENTER_HORIZONTAL);
        subLp.leftMargin = a.dp(16);
        subLp.rightMargin = a.dp(16);
        subLp.bottomMargin = a.dp(74);
        playerChrome.addView(subtitleView, subLp);

        // --- Audio-only (听视频) Overlay ---
        listening=new Listening(this);
        spinner = new ProgressBar(a);
        playerChrome.addView(spinner, new FrameLayout.LayoutParams(a.dp(26), a.dp(26), Gravity.CENTER));
        spinner.setIndeterminateTintList(android.content.res.ColorStateList.valueOf(accent));
        preview=new SeekPreview(this);

        errorOverlay = new TextView(a);
        errorOverlay.setTextColor(0xffffffff);
        errorOverlay.setTextSize(14);
        errorOverlay.setGravity(Gravity.CENTER);
        errorOverlay.setPadding(a.dp(16), a.dp(10), a.dp(16), a.dp(10));
        errorOverlay.setBackground(pill(0xc0000000, a.dp(12)));
        errorOverlay.setVisibility(GONE);
        errorOverlay.setOnClickListener(v -> {
            errorOverlay.setVisibility(GONE);
            userWantsPlay=true;
            if(currentCid<=0)loadVideoInfo();
            else loadStream(currentCid,currentQn,getCurrentPosMs(),false);
        });
        playerChrome.addView(errorOverlay, new FrameLayout.LayoutParams(-2, -2, Gravity.CENTER));

        // --- Controls Overlay (transparent center, only top & bottom gradient bars) ---
        controlsOverlay = new FrameLayout(a);
        controlsOverlay.setBackgroundColor(Color.TRANSPARENT);

        topBar = new LinearLayout(a);
        topBar.setGravity(Gravity.CENTER_VERTICAL);
        topBar.setPadding(a.dp(4), a.dp(4), a.dp(8), a.dp(10));
        GradientDrawable topGrad = new GradientDrawable(
            GradientDrawable.Orientation.TOP_BOTTOM,
            new int[]{0xcc000000, 0x00000000}
        );
        topBar.setBackground(topGrad);

        TextView topBack = makeHeaderText("←", 20, v -> {
            if (fullscreen) setFullscreen(false);
            else app.closePlayer();
        });
        topBar.addView(topBack, a.dp(44), a.dp(40));

        topTitle = new TextView(a);
        topTitle.setText(initialTitle == null || initialTitle.isEmpty() ? bvid : initialTitle);
        topTitle.setTextColor(0xffffffff);
        topTitle.setTextSize(15);
        topTitle.setSingleLine();
        topTitle.setEllipsize(TextUtils.TruncateAt.END);
        topTitle.setOnLongClickListener(v -> copyText("视频标题", topTitle.getText()));
        topBar.addView(topTitle, new LayoutParams(0, -2, 1));

        listenTopBtn = makeHeaderText("听视频", 12, v -> toggleAudioOnlyMode());
        listenTopBtn.setTextColor(0xeeffffff);
        listenTopBtn.setCompoundDrawablePadding(a.dp(3));
        listenTopBtn.setCompoundDrawablesWithIntrinsicBounds(R.drawable.control_headphones,0,0,0);
        topBar.addView(listenTopBtn, a.dp(66), a.dp(40));

        TextView extBtn = makeHeaderText("",12,this::playerMenu);
        extBtn.setCompoundDrawablesWithIntrinsicBounds(R.drawable.more_horizontal,0,0,0);
        extBtn.setPadding(a.dp(11),0,0,0);
        extBtn.setContentDescription("播放菜单");
        topBar.addView(extBtn,a.dp(46),a.dp(40));
        controlsOverlay.addView(topBar, new FrameLayout.LayoutParams(-1, -2, Gravity.TOP));

        LinearLayout bottomBar = new LinearLayout(a);
        bottomBar.setOrientation(VERTICAL);
        bottomBar.setPadding(a.dp(8), a.dp(12), a.dp(8), a.dp(6));
        GradientDrawable botGrad = new GradientDrawable(
            GradientDrawable.Orientation.BOTTOM_TOP,
            new int[]{0xcc000000, 0x00000000}
        );
        bottomBar.setBackground(botGrad);

        LinearLayout row1 = new LinearLayout(a);
        row1.setGravity(Gravity.CENTER_VERTICAL);

        playPauseBtn = new TextView(a);
        paintPlayerControl(playPauseBtn,R.drawable.control_pause,"暂停");
        playPauseBtn.setTextColor(0xffffffff);
        playPauseBtn.setTextSize(16);
        playPauseBtn.setGravity(Gravity.CENTER);
        playPauseBtn.setOnClickListener(v -> togglePlayPause());
        row1.addView(playPauseBtn, a.dp(36), a.dp(40));

        nextPlaybackBtn=new TextView(a);
        nextPlaybackBtn.setGravity(Gravity.CENTER);
        nextPlaybackBtn.setText("下一集");
        nextPlaybackBtn.setTextSize(11);
        nextPlaybackBtn.setTextColor(0xffedf5ff);
        nextPlaybackBtn.setSingleLine();
        nextPlaybackBtn.setCompoundDrawablesWithIntrinsicBounds(R.drawable.control_next,0,0,0);
        nextPlaybackBtn.setCompoundDrawablePadding(a.dp(3));
        nextPlaybackBtn.setPadding(a.dp(7),0,a.dp(7),0);
        nextPlaybackBtn.setContentDescription("下一集");
        nextPlaybackBtn.setBackground(JingliDialog.ripple(a,0x24ffffff,10));
        nextPlaybackBtn.setOnClickListener(v->switchEpisodeByIndex(currentEpisodeIndex+1));
        nextPlaybackBtn.setVisibility(GONE);
        LayoutParams nextPosition=new LayoutParams(-2,a.dp(40));
        nextPosition.rightMargin=a.dp(7);
        row1.addView(nextPlaybackBtn,nextPosition);

        timeLabel = new TextView(a);
        timeLabel.setText("00:00 / 00:00");
        timeLabel.setTextColor(0xeeffffff);
        timeLabel.setTextSize(11);
        row1.addView(timeLabel, -2, -2);

        seekBar = new SeekBar(a);
        seekBar.getProgressDrawable().setTint(accent);
        seekBar.getThumb().setTint(accent);
        seekBar.setOnSeekBarChangeListener(new SeekBar.OnSeekBarChangeListener() {
            @Override
            public void onProgressChanged(SeekBar sb, int progress, boolean fromUser) {
                if (fromUser) {
                    preview.show(progress);
                    timeLabel.setText(BiliApi.formatMs(progress) + " / " + BiliApi.formatMs(durationMs));
                }
            }
            @Override
            public void onStartTrackingTouch(SeekBar sb) {
                userSeeking = true;
                ui.removeCallbacks(hideControlsTask);
            }
            @Override
            public void onStopTrackingTouch(SeekBar sb) {
                userSeeking = false;
                preview.hide();
                seekTo(sb.getProgress());
                scheduleHideControls();
            }
        });
        LayoutParams sbLp = new LayoutParams(0, -2, 1);
        sbLp.leftMargin = a.dp(4);
        row1.addView(seekBar, sbLp);
        bottomBar.addView(row1, -1, -2);

        LinearLayout row2 = new LinearLayout(a);
        row2.setGravity(Gravity.CENTER_VERTICAL);
        row2.setPadding(a.dp(2), a.dp(4), 0, 0);

        danmakuToggleBtn = makeControlPill("弹", v -> toggleDanmaku());
        row2.addView(danmakuToggleBtn, -2, -2);

        danmakuSettingBtn = makeControlPill("弹设", v -> showDanmakuSettingsDialog());
        LayoutParams dsLp = new LayoutParams(-2, -2);
        dsLp.leftMargin = a.dp(6);
        row2.addView(danmakuSettingBtn, dsLp);

        subtitleBtn = makeControlPill("字幕", v -> showSubtitleDialog());
        LayoutParams stLp = new LayoutParams(-2, -2);
        stLp.leftMargin = a.dp(6);
        row2.addView(subtitleBtn, stLp);

        episodeBarBtn = makeControlPill("选集", v -> showAllEpisodesDialog());
        LayoutParams epBarLp = new LayoutParams(-2, -2);
        epBarLp.leftMargin = a.dp(6);
        episodeBarBtn.setVisibility(GONE);
        row2.addView(episodeBarBtn, epBarLp);

        View spacer = new View(a);
        row2.addView(spacer, new LayoutParams(0, 1, 1));

        qualityBtn = makeControlPill("自动", v -> showQualityDialog());
        row2.addView(qualityBtn, -2, -2);

        speedBtn = makeControlPill("1.0x", v -> showSpeedDialog());
        LayoutParams spLp = new LayoutParams(-2, -2);
        spLp.leftMargin = a.dp(6);
        row2.addView(speedBtn, spLp);

        fullBtn = new TextView(a);
        paintPlayerControl(fullBtn,R.drawable.control_fullscreen,"全屏");
        fullBtn.setTextColor(0xffffffff);
        fullBtn.setTextSize(18);
        fullBtn.setGravity(Gravity.CENTER);
        fullBtn.setPadding(a.dp(10), a.dp(2), a.dp(2), a.dp(2));
        fullBtn.setOnClickListener(v -> toggleFullscreen());
        row2.addView(fullBtn, a.dp(38), a.dp(34));

        refreshDanmakuTogglePill();
        refreshSubtitlePill();

        bottomBar.addView(row2, -1, -2);
        controlsOverlay.addView(bottomBar, new FrameLayout.LayoutParams(-1, -2, Gravity.BOTTOM));

        playerChrome.addView(controlsOverlay, new FrameLayout.LayoutParams(-1, -1));

        gestureBadge = new TextView(a);
        gestureBadge.setTextColor(0xffffffff);
        gestureBadge.setTextSize(13);
        gestureBadge.setPadding(a.dp(14), a.dp(6), a.dp(14), a.dp(6));
        gestureBadge.setBackground(pill(0xb8000000, a.dp(16)));
        gestureBadge.setVisibility(GONE);
        FrameLayout.LayoutParams badgeLp = new FrameLayout.LayoutParams(-2, -2, Gravity.TOP | Gravity.CENTER_HORIZONTAL);
        badgeLp.topMargin = a.dp(46);
        playerChrome.addView(gestureBadge, badgeLp);

        final int touchSlop = ViewConfiguration.get(a).getScaledTouchSlop();
        GestureDetector gestureDetector = new GestureDetector(a, new GestureDetector.SimpleOnGestureListener() {
            @Override
            public boolean onDown(MotionEvent e) {
                return true;
            }
            @Override
            public boolean onSingleTapConfirmed(MotionEvent e) {
                if (horizontalSeeking) return true;
                setControlsVisible(!controlsVisible);
                if (controlsVisible) scheduleHideControls();
                return true;
            }
            @Override
            public boolean onDoubleTap(MotionEvent e) {
                if (horizontalSeeking) return true;
                togglePlayPause();
                setControlsVisible(true);
                scheduleHideControls();
                return true;
            }
            @Override
            public void onLongPress(MotionEvent e) {
                if (horizontalSeeking || !prepared || !isPlaying()) return;
                speedBeforeLongPress = playbackSpeed;
                longPressing = true;
                float target = getLongPressSpeed();
                applySpeed(target, false);
                gestureBadge.setText("▶▶ " + formatSpeed(target) + " 倍速播放中");
                gestureBadge.setVisibility(VISIBLE);
            }
        });
        float verticalThreshold=Math.max(a.dp(12),touchSlop*2f);
        videoBox.setOnTouchListener((v, event) -> {
            if(pipLayout())return false;
            int action = event.getActionMasked();
            if (action == MotionEvent.ACTION_DOWN) {
                swipeAxis=0;
                swipeStartX = event.getX();
                swipeStartY = event.getY();
                horizontalSeeking = false;
            } else if (action == MotionEvent.ACTION_MOVE && !longPressing && prepared && durationMs > 0) {
                float dx = event.getX() - swipeStartX;
                float dy = event.getY() - swipeStartY;
                if(swipeAxis==0 && !horizontalSeeking && Math.abs(dy)>verticalThreshold && Math.abs(dy)>Math.abs(dx)*1.3f){
                    startVerticalGesture(event,gestureDetector);
                }
                if(swipeAxis!=0){
                    adjustVertical(dy,verticalThreshold);
                    return true;
                }
                if (!horizontalSeeking && Math.abs(dx) > touchSlop * 1.5f && Math.abs(dx) > Math.abs(dy) * 1.3f) {
                    horizontalSeeking = true;
                    userSeeking = true;
                    swipeStartX = event.getX();
                    swipeStartPosMs = getCurrentPosMs();
                    swipeTargetPosMs = swipeStartPosMs;
                    MotionEvent cancel = MotionEvent.obtain(event);
                    cancel.setAction(MotionEvent.ACTION_CANCEL);
                    gestureDetector.onTouchEvent(cancel);
                    cancel.recycle();
                }
                if (horizontalSeeking) {
                    float width = Math.max(1, videoBox.getWidth());
                    float spanMs = 1.15f * Math.min(120_000f, Math.max(60_000f, durationMs * 0.25f));
                    int deltaMs = Math.round(((event.getX() - swipeStartX) / width) * spanMs);
                    swipeTargetPosMs = Math.max(0, Math.min(durationMs, swipeStartPosMs + deltaMs));
                    int diffSec = Math.round((swipeTargetPosMs - swipeStartPosMs) / 1000f);
                    String sign = diffSec >= 0 ? "+" : "";
                    gestureBadge.setText((diffSec >= 0 ? "快进 " : "快退 ") + sign + diffSec + "s   "
                        + BiliApi.formatMs(swipeTargetPosMs) + " / " + BiliApi.formatMs(durationMs));
                    gestureBadge.setVisibility(VISIBLE);
                    seekBar.setProgress(swipeTargetPosMs);
                    timeLabel.setText(BiliApi.formatMs(swipeTargetPosMs) + " / " + BiliApi.formatMs(durationMs));
                    return true;
                }
            }
            if(swipeAxis!=0){
                if(action==MotionEvent.ACTION_UP || action==MotionEvent.ACTION_CANCEL){
                    swipeAxis=0;
                    gestureBadge.setVisibility(GONE);
                }
                return true;
            }
            if (!horizontalSeeking) {
                gestureDetector.onTouchEvent(event);
            }
            if (action == MotionEvent.ACTION_UP || action == MotionEvent.ACTION_CANCEL) {
                if (horizontalSeeking) {
                    horizontalSeeking = false;
                    userSeeking = false;
                    gestureBadge.setVisibility(GONE);
                    if (action == MotionEvent.ACTION_UP) {
                        seekTo(swipeTargetPosMs);
                    }
                }
                if (longPressing) {
                    longPressing = false;
                    gestureBadge.setVisibility(GONE);
                    applySpeed(speedBeforeLongPress, true);
                }
            }
            return true;
        });
        leftPane.addView(videoBox, -1, -2);

        // --- Engagement Bar ---
        engageBar = new LinearLayout(a);
        engageBar.setBackgroundColor(0xff14161c);
        engageBar.setGravity(Gravity.CENTER_VERTICAL);
        engageBar.setPadding(a.dp(4), 0, a.dp(4), 0);
        likeBtn = makeEngageItem(R.drawable.action_like, "点赞", v -> toggleLike());
        coinBtn = makeEngageItem(R.drawable.action_coin, "投币", v -> openCoins());
        favBtn = makeEngageItem(R.drawable.action_star, "收藏", v -> openFavDialog());
        shareBtn = makeEngageItem(R.drawable.action_share, "分享", v -> shareVideo());
        shareBtn.setOnLongClickListener(v -> {copyLink(); return true;});
        commentBtn = makeEngageItem(R.drawable.action_comment, "评论", v -> showComments());
        laterBtn = makeEngageItem(R.drawable.action_later, "稍后看", v -> app.changeLater(bvid, aid, false));
        leftPane.addView(engageBar, -1, a.dp(64));
        addView(leftPane, -1, -2);

        // --- Video Info Scroll ---
        infoScroll = new ScrollView(a);
        infoScroll.setBackgroundColor(0xff0d0d0d);
        infoBody = new LinearLayout(a);
        infoBody.setOrientation(VERTICAL);
        infoBody.setPadding(a.dp(16), a.dp(14), a.dp(16), a.dp(32));

        fullTitleView = new TextView(a);
        fullTitleView.setText(initialTitle == null ? "" : initialTitle);
        fullTitleView.setTextColor(0xffffffff);
        fullTitleView.setTextSize(17);
        fullTitleView.setLineSpacing(a.dp(4), 1.0f);
        fullTitleView.setOnLongClickListener(v -> copyText("视频标题", fullTitleView.getText()));
        infoBody.addView(fullTitleView, -1, -2);

        LinearLayout metaRow = new LinearLayout(a);
        metaRow.setGravity(Gravity.CENTER_VERTICAL);
        metaRow.setPadding(0, a.dp(12), 0, a.dp(14));

        authorAvatar=avatar(28);
        LinearLayout.LayoutParams avatarPos=new LayoutParams(a.dp(28),a.dp(28));
        avatarPos.rightMargin=a.dp(8);
        metaRow.addView(authorAvatar,avatarPos);
        authorView = new TextView(a);
        authorView.setTextColor(0xffdddddd);
        authorView.setTextSize(14);
        authorView.setSingleLine();
        authorView.setEllipsize(TextUtils.TruncateAt.END);
        authorView.setOnLongClickListener(v -> copyText("UP 主名称", currentAuthor));
        metaRow.addView(authorView, new LayoutParams(0, -2, 1));

        viewsView = new TextView(a);
        viewsView.setTextColor(0xff888888);
        viewsView.setTextSize(13);
        metaRow.addView(viewsView, -2, -2);
        infoBody.addView(metaRow, -1, -2);

        // Multi-part episodes card (hidden unless pages > 1)
        episodeBox = new LinearLayout(a);
        episodeBox.setOrientation(VERTICAL);
        episodeBox.setBackground(pill(0xff121e30, a.dp(18)));
        episodeBox.setPadding(a.dp(12), a.dp(10), a.dp(12), a.dp(12));
        episodeBox.setVisibility(GONE);
        LayoutParams ebLp = new LayoutParams(-1, -2);
        ebLp.bottomMargin = a.dp(14);

        LinearLayout epHead = new LinearLayout(a);
        epHead.setGravity(Gravity.CENTER_VERTICAL);
        epHead.setPadding(0, 0, 0, a.dp(10));

        episodeHeaderTitle = new TextView(a);
        episodeHeaderTitle.setText("选集");
        episodeHeaderTitle.setTextColor(0xffffffff);
        episodeHeaderTitle.setTextSize(14);
        epHead.addView(episodeHeaderTitle, new LayoutParams(0, -2, 1));

        prevEpBtn = makeEpisodeNavBtn("上一集", v -> switchEpisodeByIndex(currentEpisodeIndex - 1));
        epHead.addView(prevEpBtn, -2, -2);

        nextEpBtn = makeEpisodeNavBtn("下一集", v -> switchEpisodeByIndex(currentEpisodeIndex + 1));
        LayoutParams neLp = new LayoutParams(-2, -2);
        neLp.leftMargin = a.dp(6);
        epHead.addView(nextEpBtn, neLp);

        allEpBtn = makeEpisodeNavBtn("全部 ▸", v -> showAllEpisodesDialog());
        allEpBtn.setTextColor(EpisodeSheet.BLUE);
        LayoutParams aeLp = new LayoutParams(-2, -2);
        aeLp.leftMargin = a.dp(6);
        epHead.addView(allEpBtn, aeLp);
        episodeBox.addView(epHead, -1, -2);
        Switch autoplay=new Switch(a);
        autoplay.setText("自动连播下一集");
        autoplay.setTextColor(0xffdddddd);
        autoplay.setTextSize(13);
        autoplay.setMinHeight(a.dp(44));
        autoplay.setChecked(prefs.getBoolean("autoplay",false));
        autoplay.setOnCheckedChangeListener((v,on)->prefs.edit().putBoolean("autoplay",on).apply());


        episodeScroll = new HorizontalScrollView(a);
        episodeScroll.setHorizontalScrollBarEnabled(false);
        episodeRow = new LinearLayout(a);
        episodeRow.setOrientation(HORIZONTAL);
        episodeScroll.addView(episodeRow);
        episodeBox.addView(episodeScroll, -1, -2);
        episodeBox.addView(autoplay,-1,-2);
        infoBody.addView(episodeBox, ebLp);

        descView = new TextView(a);
        descView.setTextColor(0xff999999);
        descView.setTextSize(13);
        descView.setLineSpacing(a.dp(3), 1.0f);
        descView.setTextIsSelectable(true);
        infoBody.addView(descView, -1, -2);

        // Collapsible top comments
        comments=new CommentPanel(this);
        LayoutParams csLp=new LayoutParams(-1,-2);
        csLp.topMargin=a.dp(18);
        infoBody.addView(comments,csLp);

        infoScroll.addView(infoBody);
        addView(infoScroll, new LayoutParams(-1, 0, 1));

        updateResponsiveLayout();
        ui.postDelayed(tickTask, 250);
        loadVideoInfo();
    }

    @Override
    protected void onSizeChanged(int w, int h, int oldw, int oldh) {
        super.onSizeChanged(w, h, oldw, oldh);
        if (w != oldw || h != oldh) {
            post(this::updateResponsiveLayout);
        }
    }

    void updateResponsiveLayout() {
        int w = getWidth() > 0 ? getWidth() : getResources().getDisplayMetrics().widthPixels;
        int h = getHeight() > 0 ? getHeight() : getResources().getDisplayMetrics().heightPixels;
        boolean wantSplit = !fullscreen && !pipLayout() && w > h && w >= app.dp(560);
        splitLandscape = wantSplit;

        if (fullscreen || pipLayout()) {
            setOrientation(VERTICAL);
            engageBar.setVisibility(GONE);
            infoScroll.setVisibility(GONE);
            leftPane.setLayoutParams(new LayoutParams(-1, 0, 1));
            videoBox.setLayoutParams(new LayoutParams(-1, 0, 1));
        } else if (wantSplit) {
            setOrientation(HORIZONTAL);
            engageBar.setVisibility(VISIBLE);
            infoScroll.setVisibility(VISIBLE);
            leftPane.setLayoutParams(new LayoutParams(0, -1, 1.55f));
            videoBox.setLayoutParams(new LayoutParams(-1, -2));
            infoScroll.setLayoutParams(new LayoutParams(0, -1, 1.0f));
        } else {
            setOrientation(VERTICAL);
            engageBar.setVisibility(VISIBLE);
            infoScroll.setVisibility(VISIBLE);
            leftPane.setLayoutParams(new LayoutParams(-1, -2));
            videoBox.setLayoutParams(new LayoutParams(-1, -2));
            infoScroll.setLayoutParams(new LayoutParams(-1, 0, 1));
        }
        videoBox.requestLayout();
        videoBox.post(this::fitTexture);
    }

    private GradientDrawable pill(int color, int radius) {
        GradientDrawable d = new GradientDrawable();
        d.setColor(color);
        d.setCornerRadius(radius);
        return d;
    }

    private void playerMenu(View anchor){
        new ActionSheet(app,"播放菜单",currentTitle)
            .action(R.drawable.sheet_pip,"画中画",this::openPictureInPicture)
            .action(R.drawable.sheet_offline,"缓存当前分集",this::cacheEpisode)
            .action(R.drawable.sheet_link,"在浏览器打开",()->{
                try{
                    app.startActivity(new Intent(Intent.ACTION_VIEW,Uri.parse("https://www.bilibili.com/video/"+bvid)));
                }catch(android.content.ActivityNotFoundException e){
                    Toast.makeText(app,"未找到浏览器",Toast.LENGTH_SHORT).show();
                }
            }).show();
    }

    private void cacheEpisode(){
        if(caching || videoInfo==null || currentCid<=0)return;
        final long cid=currentCid;
        final int quality=currentQn>0?currentQn:64;
        final JSONObject info=videoInfo;
        new JingliDialog(app).setTitle("缓存当前分集").setMessage("将使用当前网络下载视频和音频，请在 Wi-Fi 下操作。")
            .setNegativeButton("取消",null).setPositiveButton("开始缓存",(d,w)->{
                if(caching)return;
                caching=true;
                Toast.makeText(app,"开始缓存此分集",Toast.LENGTH_SHORT).show();
                new Thread(()->{
                    String msg;
                    try{app.offline.save(app.api,bvid,cid,quality,info);msg="缓存完成，可从收藏菜单打开";}
                    catch(Exception e){msg="缓存失败，请检查网络、存储空间或视频权限";}
                    String feedback=msg;
                    app.runOnUiThread(()->{
                        caching=false;
                        if(!app.isDestroyed())Toast.makeText(app,feedback,Toast.LENGTH_LONG).show();
                    });
                },"offline-video").start();
            }).show();
    }

    private ProgressBar createPipProgress(){
        ProgressBar bar=new ProgressBar(app,null,android.R.attr.progressBarStyleHorizontal);
        android.graphics.drawable.ClipDrawable played=new android.graphics.drawable.ClipDrawable(
            pill(accent,aDp(2)),Gravity.LEFT,android.graphics.drawable.ClipDrawable.HORIZONTAL);
        android.graphics.drawable.LayerDrawable layers=new android.graphics.drawable.LayerDrawable(
            new android.graphics.drawable.Drawable[]{pill(0xa0354254,aDp(2)),played});
        layers.setId(0,android.R.id.background);
        layers.setId(1,android.R.id.progress);
        bar.setProgressDrawable(layers);
        bar.setMax(10000);
        bar.setPadding(0,0,0,0);
        bar.setVisibility(GONE);
        return bar;
    }

    private void updatePipProgress(){
        if(pipLayout())pipProgress.setProgress(PlaybackPolicy.progressLevel(getCurrentPosMs(),durationMs));
    }

    boolean pipLayout(){
        return enteringPip||inPip;
    }

    private void openPictureInPicture(){
        if(audioOnlyMode || !prepared || pipLayout() || !app.getPackageManager().hasSystemFeature(
            android.content.pm.PackageManager.FEATURE_PICTURE_IN_PICTURE)){
            Toast.makeText(app,"当前无法进入画中画",Toast.LENGTH_SHORT).show();
            return;
        }
        pipAspect=PlaybackPolicy.pipAspectNumerator(videoWidth,videoHeight);
        android.graphics.Rect bounds=new android.graphics.Rect();
        if(!textureView.getGlobalVisibleRect(bounds))videoBox.getGlobalVisibleRect(bounds);
        android.app.PictureInPictureParams.Builder params=pictureParams();
        if(!bounds.isEmpty())params.setSourceRectHint(bounds);
        beginPictureTransition();
        boolean accepted=false;
        try{
            accepted=app.enterPictureInPictureMode(params.build());
        }catch(IllegalStateException | IllegalArgumentException | SecurityException ignored){}
        if(!accepted){
            pictureMode(false);
            Toast.makeText(app,"无法开启画中画，请检查系统应用设置",Toast.LENGTH_SHORT).show();
        }
    }

    private android.app.RemoteAction pictureAction(String action,int request,int icon,String label){
        Intent command=new Intent(action).setPackage(app.getPackageName());
        android.app.PendingIntent pending=android.app.PendingIntent.getBroadcast(app,request,command,
            android.app.PendingIntent.FLAG_IMMUTABLE|android.app.PendingIntent.FLAG_UPDATE_CURRENT);
        return new android.app.RemoteAction(android.graphics.drawable.Icon.createWithResource(app,icon),
            label,label,pending);
    }

    private android.app.PictureInPictureParams.Builder pictureParams(){
        List<android.app.RemoteAction> actions=new ArrayList<>();
        for(PlaybackPolicy.PipAction item:PlaybackPolicy.pipActions(
            app.getMaxNumPictureInPictureActions(),canSkipEpisode(1),pipSeekTools)){
            switch(item){
                case PLAY_PAUSE:
                    actions.add(pictureAction(Main.PIP_TOGGLE,47,
                        userWantsPlay?R.drawable.control_pause:R.drawable.control_play,userWantsPlay?"暂停":"播放"));
                    break;
                case NEXT:
                    actions.add(pictureAction(Main.PIP_NEXT,48,R.drawable.control_next,"下一集"));
                    break;
                case BACK_TEN:
                    actions.add(pictureSeekAction(false));
                    break;
                case FORWARD_TEN:
                    actions.add(pictureSeekAction(true));
                    break;
                case MENU:
                    actions.add(pictureAction(Main.PIP_MENU,51,
                        pipSeekTools?R.drawable.control_playback_tools:R.drawable.control_seek_tools,
                        pipSeekTools?"播放控制":"快进／快退"));
                    break;
            }
        }
        return new android.app.PictureInPictureParams.Builder()
            .setAspectRatio(new android.util.Rational(pipAspect,1000)).setActions(actions);
    }

    private boolean canSeekInPicture(){
        return engine!=null&&prepared&&durationMs>0&&engine.isCurrentMediaItemSeekable();
    }

    private android.app.RemoteAction pictureSeekAction(boolean forward){
        android.app.RemoteAction action=forward
            ?pictureAction(Main.PIP_FORWARD_TEN,50,R.drawable.control_forward_ten,"前进 10 秒")
            :pictureAction(Main.PIP_BACK_TEN,49,R.drawable.control_back_ten,"后退 10 秒");
        action.setEnabled(canSeekInPicture());
        return action;
    }

    void togglePictureTools(){
        if(released||!inPip)return;
        pipSeekTools=!pipSeekTools;
        updatePipActions();
    }

    void seekInPicture(int offset){
        if(released||!inPip||!canSeekInPicture())return;
        int target=PlaybackPolicy.skipPosition(getCurrentPosMs(),durationMs,offset);
        seekTo(target);
        pipProgress.setProgress(PlaybackPolicy.progressLevel(target,durationMs));
        if(pipSeekTools&&app.getMaxNumPictureInPictureActions()==2)togglePictureTools();
    }

    private void updatePipActions(){
        if(!released&&inPip&&app.isInPictureInPictureMode())app.setPictureInPictureParams(pictureParams().build());
    }

    void beginPictureTransition(){
        if(pipLayout())return;
        enteringPip=true;
        preview.hide();
        userSeeking=false;
        horizontalSeeking=false;
        swipeAxis=0;
        if(longPressing){
            longPressing=false;
            applySpeed(speedBeforeLongPress,true);
        }
        gestureBadge.setVisibility(GONE);
        showPictureLayout();
    }

    void pictureMode(boolean active){
        boolean changed=pipLayout()!=active;
        inPip=active;
        enteringPip=false;
        if(!active)pipSeekTools=false;
        if(changed)showPictureLayout();
        if(active){
            updatePipActions();
            updatePipProgress();
        }
    }

    private void showPictureLayout(){
        boolean compact=pipLayout();
        playerChrome.setVisibility(compact?GONE:VISIBLE);
        pipProgress.setVisibility(compact?VISIBLE:GONE);
        setBackgroundColor(compact?Color.BLACK:0xff0d0d0d);
        setControlsVisible(!compact);
        if(!compact&&userWantsPlay)scheduleHideControls();
        videoBox.setKeepScreenOn(userWantsPlay&&!audioOnlyMode&&!compact);
        updatePipProgress();
        updateResponsiveLayout();
        app.root.requestApplyInsets();
    }

    private void startVerticalGesture(MotionEvent event,GestureDetector gestureDetector){
        swipeAxis=swipeStartX<videoBox.getWidth()/2f?1:2;
        android.media.AudioManager audio=(android.media.AudioManager)app.getSystemService(Context.AUDIO_SERVICE);
        startVolume=lastVolume=audio.getStreamVolume(android.media.AudioManager.STREAM_MUSIC);
        startBrightness=app.getWindow().getAttributes().screenBrightness;
        if(startBrightness<0)startBrightness=android.provider.Settings.System.getInt(
            app.getContentResolver(),android.provider.Settings.System.SCREEN_BRIGHTNESS,128)/255f;
        MotionEvent cancel=MotionEvent.obtain(event);
        cancel.setAction(MotionEvent.ACTION_CANCEL);
        gestureDetector.onTouchEvent(cancel);
        cancel.recycle();
    }

    private void adjustVertical(float distance,float threshold){
        float delta=PlaybackPolicy.verticalAdjustment(distance,videoBox.getHeight(),threshold);
        int percent;
        if(swipeAxis==1){
            android.view.WindowManager.LayoutParams window=app.getWindow().getAttributes();
            float brightness=Math.max(.02f,Math.min(1f,startBrightness+delta));
            if(Math.abs(window.screenBrightness-brightness)>.002f){
                window.screenBrightness=brightness;
                app.getWindow().setAttributes(window);
            }
            percent=Math.round(100*brightness);
        }else{
            android.media.AudioManager audio=(android.media.AudioManager)app.getSystemService(Context.AUDIO_SERVICE);
            int max=audio.getStreamMaxVolume(android.media.AudioManager.STREAM_MUSIC);
            int volume=Math.max(0,Math.min(max,startVolume+Math.round(delta*max)));
            if(volume!=lastVolume){
                audio.setStreamVolume(android.media.AudioManager.STREAM_MUSIC,volume,0);
                lastVolume=volume;
            }
            percent=Math.round(100f*volume/Math.max(1,max));
        }
        gestureBadge.setText((swipeAxis==1?"亮度 ":"音量 ")+percent+"%");
        gestureBadge.setVisibility(VISIBLE);
    }

    static void paintPlayerControl(TextView view,int icon,String label){
        if(Integer.valueOf(icon).equals(view.getTag()))return;
        view.setTag(icon);
        // A centered drawable stays the same size under every system font.
        android.graphics.drawable.Drawable glyph=view.getContext().getDrawable(icon);
        view.setContentDescription(label);
        view.setBackground(new android.graphics.drawable.InsetDrawable(glyph,0){
            @Override public void draw(android.graphics.Canvas canvas){
                android.graphics.Rect bounds=getBounds();
                int w=glyph.getIntrinsicWidth(), h=glyph.getIntrinsicHeight();
                int x=bounds.centerX()-w/2, y=bounds.centerY()-h/2;
                glyph.setBounds(x,y,x+w,y+h);
                glyph.draw(canvas);
            }
        });
    }

    TextView makeHeaderText(String text, int sp, OnClickListener click) {
        TextView t = new TextView(app);
        t.setText(text);
        t.setTextColor(0xffffffff);
        t.setTextSize(sp);
        t.setGravity(Gravity.CENTER);
        t.setOnClickListener(click);
        return t;
    }

    private TextView makeControlPill(String text, OnClickListener click) {
        TextView t = new TextView(app);
        t.setText(text);
        t.setTextColor(0xffffffff);
        t.setTextSize(12);
        t.setPadding(app.dp(9), app.dp(3), app.dp(9), app.dp(3));
        GradientDrawable bg = pill(0x66000000, app.dp(10));
        bg.setStroke(app.dp(1), 0x55ffffff);
        t.setBackground(bg);
        t.setOnClickListener(click);
        return t;
    }

    private TextView makeEngageItem(int icon, String label, OnClickListener click) {
        TextView t = new TextView(app);
        t.setText(label);
        t.setTag(label);
        t.setContentDescription(label);
        t.setSingleLine();
        t.setHorizontallyScrolling(false);
        t.setIncludeFontPadding(false);
        t.setTextSize(12);
        t.setAutoSizeTextTypeUniformWithConfiguration(9, 12, 1, android.util.TypedValue.COMPLEX_UNIT_SP);
        t.setGravity(Gravity.CENTER);
        t.setCompoundDrawablesWithIntrinsicBounds(0, icon, 0, 0);
        t.setCompoundDrawablePadding(aDp(5));
        t.setBackground(new android.graphics.drawable.RippleDrawable(
            android.content.res.ColorStateList.valueOf(0x38fb7299), null, pill(Color.WHITE, aDp(16))));
        t.setOnClickListener(click);
        paintAction(t, 0, false);
        engageBar.addView(t, new LayoutParams(0, -1, 1));
        return t;
    }

    private void paintAction(TextView t, long count, boolean active) {
        String label = (String)t.getTag();
        String value = count > 0 ? BiliApi.formatCount(count) : label;
        t.setText(value);
        t.setContentDescription(label + (count > 0 ? " " + value : ""));
        t.setSelected(active);
        t.setTextColor(active ? accent : 0xffbcc3d1);
        t.setCompoundDrawableTintList(android.content.res.ColorStateList.valueOf(active ? accent : 0xffe1e5ed));
    }

    private int aDp(int n) { return app.dp(n); }

    private void fitTexture() {
        int bw = videoBox.getWidth();
        int bh = videoBox.getHeight();
        if (bw <= 0 || bh <= 0 || videoWidth <= 0 || videoHeight <= 0) return;
        float boxRatio = (float) bw / bh;
        float vidRatio = (float) videoWidth / videoHeight;
        int tw, th;
        if (vidRatio > boxRatio) {
            tw = bw;
            th = Math.round(bw / vidRatio);
        } else {
            th = bh;
            tw = Math.round(bh * vidRatio);
        }
        FrameLayout.LayoutParams lp = (FrameLayout.LayoutParams) textureView.getLayoutParams();
        if (lp.width != tw || lp.height != th) {
            lp.width = tw;
            lp.height = th;
            lp.gravity = Gravity.CENTER;
            textureView.setLayoutParams(lp);
        }
    }

    private void setControlsVisible(boolean visible) {
        controlsVisible = visible && !audioOnlyMode && !pipLayout();
        controlsOverlay.setVisibility(controlsVisible ? VISIBLE : GONE);
        if (!controlsVisible) ui.removeCallbacks(hideControlsTask);
        FrameLayout.LayoutParams lp = (FrameLayout.LayoutParams) subtitleView.getLayoutParams();
        int targetMargin = app.dp(controlsVisible ? 74 : 12);
        if (lp.bottomMargin != targetMargin) {
            lp.bottomMargin = targetMargin;
            subtitleView.setLayoutParams(lp);
        }
    }

    private void scheduleHideControls() {
        ui.removeCallbacks(hideControlsTask);
        ui.postDelayed(hideControlsTask, 4000);
    }

    // ---------- Loading metadata & streams ----------

    private void loadVideoInfo() {
        final int token = ++generation;
        spinner.setVisibility(VISIBLE);
        new Thread(() -> {
            try {
                long preferred=requestedCid>0?requestedCid:progress.getLong(episodeKey(),0);
                JSONObject local=app.offline.info(bvid,preferred);
                JSONObject info;
                try{info=local!=null?local:app.api.getVideoInfo(bvid);}
                catch(Exception failure){if(local==null)throw failure;info=local;}
                final JSONObject details=info;
                long vAid = info.optLong("aid");
                long vCid = info.optLong("cid");
                if(vCid<=0)throw new java.io.IOException();
                app.runOnUiThread(() -> {
                    if (released || token != generation) return;
                    aid = vAid;
                    currentCid = vCid;
                    videoInfo=details;
                    long saved=requestedCid>0?requestedCid:progress.getLong(episodeKey(),details.optLong("cached_cid"));
                    JSONArray parts=details.optJSONArray("pages");
                    if(parts!=null)for(int i=0;i<parts.length();i++){
                        JSONObject part=parts.optJSONObject(i);
                        if(part==null)continue;
                        if(requestedCid<0 && i+1==-requestedCid)currentCid=part.optLong("cid",currentCid);
                        else if(requestedCid>=0 && saved>0 && part.optLong("cid")==saved)currentCid=saved;
                    }
                    bindVideoInfo(details);
                    resumeEpisode();
                });
                // Fetch like/fav status asynchronously so it NEVER delays video playback!
                new Thread(() -> {
                    boolean liked = app.api.hasLiked(bvid);
                    boolean fav = app.api.hasFavoured(vAid);
                    app.runOnUiThread(() -> {
                        if (released || aid != vAid) return;
                        if (!likeChanged) isLiked = liked;
                        if (!favoriteChanged) isFavoured = fav;
                        refreshEngageBar();
                    });
                    if (!released && app.api.isLoggedIn()) {
                        try {
                            int given = app.api.coinsGiven(vAid);
                            app.runOnUiThread(() -> {
                                if (released || aid != vAid || coinChanged) return;
                                givenCoins = given;
                                refreshEngageBar();
                            });
                        } catch (Exception ignored) {} // Recheck on tap.
                    }
                }).start();
            } catch (Exception e) {
                app.runOnUiThread(() -> {
                    if (released || token != generation) return;
                    spinner.setVisibility(GONE);
                    showError("视频信息加载失败，点击重试");
                });
            }
        }).start();
    }

    private void bindVideoInfo(JSONObject info) {
        String title = info.optString("title", bvid);
        currentTitle = title;
        topTitle.setText(title);
        fullTitleView.setText(title);


        JSONObject owner = info.optJSONObject("owner");
        String uname = owner != null ? owner.optString("name", "未知 UP 主") : "未知 UP 主";
        currentAuthor = uname;
        authorView.setText(uname);
        if(owner!=null)loadAvatar(authorAvatar,owner.optString("face"));

        currentCoverUrl = info.optString("pic", "");
        if (!currentCoverUrl.isEmpty()) {
            coverLoader.load(currentCoverUrl, bmp -> app.runOnUiThread(() -> {
                if (!released) {
                    listening.cover.setImageBitmap(bmp);
                    poster.setImageBitmap(bmp);
                    if(!prepared && !audioOnlyMode && !inPip)poster.setVisibility(VISIBLE);
                }
            }));
        }

        JSONObject stat = info.optJSONObject("stat");
        long views = stat != null ? stat.optLong("view", 0) : 0;
        likeCount = stat != null ? stat.optLong("like", 0) : 0;
        replyCount = stat != null ? stat.optLong("reply", 0) : 0;
        coinCount = stat != null ? stat.optLong("coin", 0) : 0;
        coinLimit = info.optInt("copyright") == 1 ? 2 : 1;
        shareCount = stat != null ? stat.optLong("share", 0) : 0;
        favCount = stat != null ? stat.optLong("favorite", 0) : 0;

        viewsView.setText("▷ " + BiliApi.formatCount(views));
        refreshEngageBar();

        String desc = info.optString("desc", "").trim();
        descView.setText(desc.isEmpty() ? "暂无简介" : desc);
        comments.updateCount();
        comments.loadIfExpanded();

        JSONArray pages = info.optJSONArray("pages");
        episodes.clear();
        episodeRow.removeAllViews();
        if (pages != null && pages.length() > 1) {
            for (int i = 0; i < pages.length(); i++) {
                JSONObject p = pages.optJSONObject(i);
                if (p == null) continue;
                long pCid = p.optLong("cid");
                String part = p.optString("part", "第" + (i + 1) + "集").trim();
                if (part.isEmpty()) part = "第" + (i + 1) + "集";
                int dur = p.optInt("duration", 0);
                if(pCid<=0)continue;
                if (pCid == currentCid) currentEpisodeIndex = episodes.size();
                episodes.add(new EpisodeItem(episodes.size(),pCid,part,dur));
            }
            if(episodes.isEmpty())return;
            if(currentEpisodeIndex>=episodes.size())currentEpisodeIndex=0;
            currentCid=episodes.get(currentEpisodeIndex).cid;
            episodeBox.setVisibility(VISIBLE);
            episodeBarBtn.setVisibility(VISIBLE);
            for (EpisodeItem ep : episodes) {
                LinearLayout card = new LinearLayout(app);
                card.setOrientation(VERTICAL);
                card.setPadding(aDp(10), aDp(8), aDp(10), aDp(8));
                card.setTag(ep.index);
                card.setOnClickListener(v -> switchEpisodeByIndex(ep.index));

                LinearLayout topLine = new LinearLayout(app);
                topLine.setGravity(Gravity.CENTER_VERTICAL);
                TextView pTag = new TextView(app);
                pTag.setText("P" + (ep.index + 1));
                pTag.setTextSize(11);
                pTag.setTag("ptag");
                topLine.addView(pTag, new LayoutParams(0, -2, 1));
                if (ep.durationSec > 0) {
                    TextView durTxt = new TextView(app);
                    durTxt.setText(Covers.duration(ep.durationSec));
                    durTxt.setTextSize(10);
                    durTxt.setTextColor(EpisodeSheet.GRAY);
                    topLine.addView(durTxt, -2, -2);
                }
                card.addView(topLine, -1, -2);

                TextView name = new TextView(app);
                name.setText(ep.part);
                name.setTextSize(13);
                name.setMinLines(2);
                name.setMaxLines(2);
                name.setEllipsize(TextUtils.TruncateAt.END);
                name.setPadding(0, aDp(4), 0, 0);
                name.setTag("pname");
                card.addView(name, -1, -2);

                ProgressBar watch=EpisodeSheet.progress(app,0,ep.durationSec);
                watch.setTag("watch");
                card.addView(watch,-1,aDp(9));
                LayoutParams clp = new LayoutParams(aDp(156), -2);
                clp.rightMargin = aDp(8);
                episodeRow.addView(card, clp);
            }
            paintEpisodeCards();
        } else {
            episodeBox.setVisibility(GONE);
            episodeBarBtn.setVisibility(GONE);
            nextPlaybackBtn.setVisibility(GONE);
        }
    }

    private TextView makeEpisodeNavBtn(String text, OnClickListener click) {
        TextView t = new TextView(app);
        t.setText(text);
        t.setTextColor(0xffcccccc);
        t.setTextSize(12);
        t.setPadding(aDp(8), aDp(4), aDp(8), aDp(4));
        t.setBackground(pill(0xff26282e, aDp(6)));
        t.setOnClickListener(click);
        return t;
    }

    boolean canSkipEpisode(int direction){
        int target=currentEpisodeIndex+direction;
        return episodes.size()>1 && target>=0 && target<episodes.size();
    }

    void switchEpisodeByIndex(int idx) {
        if (idx < 0 || idx >= episodes.size()) return;
        EpisodeItem ep = episodes.get(idx);
        if (ep.cid == currentCid && idx == currentEpisodeIndex) {
            if(finished)setPlaying(true);
            return;
        }
        savePosition();
        userWantsPlay=true;
        currentEpisodeIndex = idx;
        currentCid = ep.cid;
        paintEpisodeCards();
        resumeEpisode();
        Toast.makeText(app, "切换至 P" + (idx + 1) + " · " + ep.part, Toast.LENGTH_SHORT).show();
    }

    private void paintEpisodeCards() {
        int total = episodes.size();
        episodeHeaderTitle.setText("选集  "+(currentEpisodeIndex+1)+"/"+total);
        episodeHeaderTitle.setTypeface(android.graphics.Typeface.DEFAULT_BOLD);
        episodeBarBtn.setText("选集 " + (currentEpisodeIndex + 1) + "/" + total);
        prevEpBtn.setAlpha(currentEpisodeIndex > 0 ? 1.0f : 0.35f);
        boolean next=canSkipEpisode(1);
        nextEpBtn.setAlpha(next?1f:.35f);
        nextPlaybackBtn.setVisibility(total>1?VISIBLE:GONE);
        nextPlaybackBtn.setEnabled(next);
        nextPlaybackBtn.setAlpha(next?1f:.42f);
        updatePipActions();
        for (int i = 0; i < episodeRow.getChildCount(); i++) {
            LinearLayout card = (LinearLayout) episodeRow.getChildAt(i);
            boolean active = i == currentEpisodeIndex;
            GradientDrawable bg = pill(active ? 0xff203d58 : 0xff1b2a3f, aDp(13));
            if (active) bg.setStroke(aDp(1), EpisodeSheet.BLUE);
            card.setBackground(bg);
            TextView pTag = card.findViewWithTag("ptag");
            TextView pName = card.findViewWithTag("pname");
            if(pTag!=null){
                pTag.setTextColor(active?EpisodeSheet.BLUE:EpisodeSheet.GRAY);
                pTag.setText((active?"当前 · ":"")+"P"+(i+1));
            }
            EpisodeItem item=episodes.get(i);
            int saved=progress.getBoolean("done."+bvid+"."+item.cid,false)?item.durationSec*1000:
                progress.getInt("position."+bvid+"."+item.cid,0);
            ProgressBar bar=card.findViewWithTag("watch");
            if(bar!=null)bar.setProgress(Math.min(1000,saved/Math.max(1,item.durationSec)));
            if (pName != null) pName.setTextColor(active ? 0xffffffff : 0xffcccccc);
        }
        episodeScroll.post(() -> {
            if (currentEpisodeIndex >= 0 && currentEpisodeIndex < episodeRow.getChildCount()) {
                View target = episodeRow.getChildAt(currentEpisodeIndex);
                int scrollX = Math.max(0, target.getLeft() - (episodeScroll.getWidth() - target.getWidth()) / 2);
                episodeScroll.smoothScrollTo(scrollX, 0);
            }
        });
    }

    void showAllEpisodesDialog() {
        if(episodes.size()>1){
            EpisodeSheet sheet=new EpisodeSheet(this);
            if(audioOnlyMode)listening.dialog=sheet;
            sheet.open();
        }
    }

    private void showComments(){comments.toggle();}

    void refreshEngageBar() {
        paintAction(likeBtn, likeCount, isLiked);
        paintAction(coinBtn, coinCount, givenCoins > 0);
        paintAction(favBtn, favCount, isFavoured);
        paintAction(shareBtn, shareCount, false);
        shareBtn.setContentDescription("分享视频，长按复制链接");
        paintAction(commentBtn, replyCount, comments.commentsExpanded);
    }

    private ExoPlayer engine;
    private int pendingMs, recovery;
    private long lastSave, playingSince;
    private boolean finished;
    private String positionKey(){return "position."+bvid+"."+currentCid;}
    private String episodeKey(){return "episode."+bvid;}

    void savePosition(){
        if(currentCid<=0 || finished)return;
        int pos=getCurrentPosMs();
        if(!prepared && pos<=0)return;
        android.content.SharedPreferences.Editor changes=progress.edit().putLong(episodeKey(),currentCid).putInt(positionKey(),pos);
        if(pos>0)changes.remove("done."+bvid+"."+currentCid);
        app.records.remember(bvid,currentTitle,currentCoverUrl,currentCid,durationMs,changes);
        changes.apply();
        if(currentEpisodeIndex<episodeRow.getChildCount()){
            ProgressBar bar=episodeRow.getChildAt(currentEpisodeIndex).findViewWithTag("watch");
            if(bar!=null)bar.setProgress(Math.min(1000,pos/Math.max(1,episodes.get(currentEpisodeIndex).durationSec)));
        }
        lastSave=android.os.SystemClock.elapsedRealtime();
    }

    private void resumeEpisode(){
        finished=false;
        int length=episodes.isEmpty()?0:episodes.get(currentEpisodeIndex).durationSec*1000;
        int pos=PlaybackPolicy.resume(progress.getInt(positionKey(),0),length);
        durationMs=0;
        updatePipProgress();
        seekBar.setProgress(0);
        seekBar.setSecondaryProgress(0);
        lastDashPlayInfo=null;
        qualities=new ArrayList<>();
        if(pos>0)Toast.makeText(app,"继续播放 P"+(currentEpisodeIndex+1)+" · "+BiliApi.formatMs(pos),Toast.LENGTH_SHORT).show();
        loadStream(currentCid,currentQn,pos,false);
        loadCidExtras(currentCid);
        preview.reset(currentCid);
    }

    private void loadStream(long cid,int target,int pos,boolean mp4){
        recovery=0;
        requestStream(cid,target,pos,mp4);
    }

    private void requestStream(long cid,int target,int pos,boolean mp4){
        int token=++generation;
        releasePlayers();
        pendingMs=pos;
        playingSince=0;
        spinner.setVisibility(VISIBLE);
        errorOverlay.setVisibility(GONE);
        final int route=recovery;
        final JSONObject cached=route==1?lastDashPlayInfo:null;
        new Thread(()->{
            try{
                BiliApi.StreamBundle local=app.offline.stream(bvid,cid);
                if(local!=null && route==0 && (target==0 || target==local.qn || videoInfo!=null&&videoInfo.has("cached_cid"))){
                    app.runOnUiThread(()->{
                        if(released||token!=generation)return;
                        qualityBtn.setText("离线");
                        prepare(local,token);
                    });
                    return;
                }
                JSONObject data=mp4?app.api.getPlayUrlMp4(bvid,cid,Math.min(64,target>0?target:64)):
                    cached!=null?cached:app.api.getPlayUrlDash(bvid,cid,target>0?target:80);
                List<BiliApi.QualityOption> qs=BiliApi.extractQualities(data);
                int q=target>0?target:BiliApi.pickDefaultQuality(qs);
                BiliApi.StreamBundle streams=BiliApi.selectStreams(data,q,route==1?1:0);
                if(streams==null || (data.optJSONObject("dash")!=null && streams.audioUrl==null))throw new java.io.IOException();
                app.runOnUiThread(()->{
                    if(released || token!=generation)return;
                    if(!mp4){
                        lastDashPlayInfo=data;
                        qualities=qs;
                    }
                    currentQn=streams.qn;
                    qualityBtn.setText(BiliApi.qualityName(currentQn));
                    prepare(streams,token);
                });
            }catch(Exception err){
                app.runOnUiThread(()->recover(token));
            }
        },"video-source").start();
    }

    private void recover(int token){
        if(released || token!=generation)return;
        ++generation;
        int beforeFailure=getCurrentPosMs();
        if(beforeFailure>0)pendingMs=beforeFailure;
        prepared=false;
        savePosition();
        releasePlayers();
        if(recovery>=PlaybackPolicy.MAX_RECOVERY){
            spinner.setVisibility(GONE);
            showError("播放中断，已保留进度。点击重新加载");
            return;
        }
        int attempt=++recovery;
        int q=currentQn>0?currentQn:80;
        int next=attempt==2?PlaybackPolicy.lowerQuality(q):q;
        if(attempt==1)Toast.makeText(app,"播放中断，正在重试",Toast.LENGTH_SHORT).show();
        spinner.setVisibility(VISIBLE);
        int key=generation;
        ui.postDelayed(()->{
            if(!released && key==generation)requestStream(currentCid,next,pendingMs,attempt==3);
        },PlaybackPolicy.retryDelay(attempt-1));
    }

    private void showError(String msg){
        setControlsVisible(true);
        updatePlayStateUi(false);
        errorOverlay.bringToFront();
        errorOverlay.setText(msg);
        errorOverlay.setVisibility(VISIBLE);
    }

    private void releasePlayers(){
        ui.removeCallbacks(bufferLimit);
        prepared=false;
        if(engine!=null){
            ExoPlayer old=engine;
            engine=null;
            old.release();
        }
    }

    private final Runnable bufferLimit=()->{
        if(engine!=null && engine.getPlaybackState()==Player.STATE_BUFFERING)recover(generation);
    };

    private MediaSource source(androidx.media3.datasource.DataSource.Factory data,String url){
        return new ProgressiveMediaSource.Factory(data).createMediaSource(MediaItem.fromUri(url));
    }

    private void rebuildForMode(){
        if(activeStream==null||engine==null)return;
        pendingMs=getCurrentPosMs();
        int token=++generation;
        releasePlayers();
        prepare(activeStream,token);
    }

    private void prepare(BiliApi.StreamBundle stream,int token){
        try{
            DefaultHttpDataSource.Factory http=new DefaultHttpDataSource.Factory()
                .setDefaultRequestProperties(app.api.mediaHeaders()).setConnectTimeoutMs(6500).setReadTimeoutMs(9000);
            activeStream=stream;
            androidx.media3.datasource.DataSource.Factory data=new androidx.media3.datasource.DefaultDataSource.Factory(app,http);
            MediaSource media;
            if(audioOnlyMode && stream.audioUrl!=null)media=source(data,stream.audioUrl);
            else{
                media=source(data,stream.videoUrl);
                if(stream.audioUrl!=null)media=new MergingMediaSource(true,true,media,source(data,stream.audioUrl));
            }
            if(!audioOnlyMode && !inPip && poster.getDrawable()!=null){
                poster.animate().cancel();
                poster.setAlpha(.64f);
                poster.setVisibility(VISIBLE);
            }
            DefaultLoadControl buffer=new DefaultLoadControl.Builder()
                .setBufferDurationsMs(15000,45000,1100,2500).build();
            ExoPlayer player=new ExoPlayer.Builder(app.getApplicationContext())
                .setRenderersFactory(new DefaultRenderersFactory(app).setEnableDecoderFallback(true))
                .setLoadControl(buffer).build();
            engine=player;
            player.setAudioAttributes(androidx.media3.common.AudioAttributes.DEFAULT,true);
            player.setHandleAudioBecomingNoisy(true);
            player.setWakeMode(C.WAKE_MODE_LOCAL);
            player.addListener(new Player.Listener(){
                private boolean valid(){return !released && token==generation && player==engine;}
                @Override public void onPlayerError(PlaybackException error){
                    ui.post(()->{if(valid())recover(token);});
                }
                @Override public void onRenderedFirstFrame(){
                    if(valid()){
                        poster.animate().alpha(0f).setDuration(180).withEndAction(()->{
                            if(valid()){poster.setVisibility(INVISIBLE);poster.setAlpha(.64f);}
                        }).start();
                    }
                }
                @Override public void onVideoSizeChanged(VideoSize size){
                    if(valid() && size.width>0 && size.height>0){
                        videoWidth=Math.round(size.width*size.pixelWidthHeightRatio);
                        videoHeight=size.height;
                        fitTexture();
                    }
                }
                @Override public void onPlayWhenReadyChanged(boolean play,int reason){
                    if(!valid())return;
                    userWantsPlay=play;
                    updatePlayStateUi(play);
                    if(!play)savePosition();
                }
                @Override public void onPlaybackStateChanged(int state){
                    if(!valid())return;
                    ui.removeCallbacks(bufferLimit);
                    spinner.setVisibility(state==Player.STATE_BUFFERING?VISIBLE:GONE);
                    if(state==Player.STATE_BUFFERING){
                        playingSince=0;
                        ui.postDelayed(bufferLimit,18000);
                    }else if(state==Player.STATE_READY){
                        prepared=true;
                        long len=player.getDuration();
                        if(len>0){
                            durationMs=(int)Math.min(Integer.MAX_VALUE,len);
                            seekBar.setMax(durationMs);
                        }
                        updatePlayStateUi(userWantsPlay);
                        scheduleHideControls();
                    }else if(state==Player.STATE_ENDED && !finished){
                        boolean sleep=audioOnlyMode && (listening.timer.finishEpisode() ||
                            listening.timer.expire(android.os.SystemClock.elapsedRealtime()));
                        finished=true;
                        android.content.SharedPreferences.Editor changes=progress.edit().remove(positionKey()).remove(episodeKey())
                            .putBoolean("done."+bvid+"."+currentCid,true);
                        app.records.remember(bvid,currentTitle,currentCoverUrl,currentCid,durationMs,changes);
                        changes.apply();
                        if(!episodes.isEmpty())paintEpisodeCards();
                        userWantsPlay=false;
                        updatePlayStateUi(false);
                        setControlsVisible(true);
                        ui.post(()->{
                            if(sleep||!valid()||!finished)return;
                            boolean queue=!app.watchQueue.isEmpty()&&prefs.getBoolean("later_queue",false);
                            if(PlaybackPolicy.hasNext(queue||prefs.getBoolean("autoplay",false),currentEpisodeIndex,episodes.size()))
                                switchEpisodeByIndex(currentEpisodeIndex+1);
                            else if(!audioOnlyMode&&!inPip)app.nextInWatchQueue(bvid);
                        });
                    }
                }
            });
            setVideoEnabled(!audioOnlyMode);
            player.setPlaybackSpeed(playbackSpeed);
            player.setMediaSource(media,pendingMs);
            player.setPlayWhenReady(userWantsPlay);
            player.prepare();
        }catch(RuntimeException e){recover(token);}
    }

    private void setVideoEnabled(boolean enabled){
        if(engine==null)return;
        engine.setVideoSurface(enabled?surface:null);
        engine.setTrackSelectionParameters(engine.getTrackSelectionParameters().buildUpon()
            .setTrackTypeDisabled(C.TRACK_TYPE_VIDEO,!enabled).build());
    }

    private boolean isPlaying(){return engine!=null && engine.isPlaying();}
    int getCurrentPosMs(){
        return engine!=null && prepared?(int)Math.max(0,engine.getCurrentPosition()):pendingMs;
    }

    private void updatePlayStateUi(boolean playing){
        paintPlayerControl(playPauseBtn,playing?R.drawable.control_pause:R.drawable.control_play,playing?"暂停":"播放");
        updatePipActions();
        if(audioOnlyMode)listening.sync();
        videoBox.setKeepScreenOn(playing && !audioOnlyMode && !pipLayout());
        if(audioOnlyMode)AudioService.startOrUpdate(app,currentTitle,currentAuthor,playing,getCurrentPosMs(),
            durationMs,playbackSpeed,currentEpisodeIndex>0,currentEpisodeIndex+1<episodes.size());
    }

    void setPlaying(boolean play){
        userWantsPlay=play;
        if(play && finished)seekTo(0);
        if(engine!=null)engine.setPlayWhenReady(play);
        else if(play && errorOverlay.getVisibility()==VISIBLE){
            errorOverlay.performClick();
            return;
        }
        updatePlayStateUi(play);
        if(!play){savePosition();setControlsVisible(true);}
        else scheduleHideControls();
    }
    void togglePlayPause(){setPlaying(!userWantsPlay);}
    void seekTo(int ms){
        if(engine==null)return;
        finished=false;
        pendingMs=Math.max(0,ms);
        engine.seekTo(pendingMs);
        danmakuView.seekTo(pendingMs);
        updateSubtitleAt(pendingMs);
        if(audioOnlyMode)updatePlayStateUi(userWantsPlay);
        savePosition();
    }

    private float getLongPressSpeed() {
        float s = prefs.getFloat(PREF_LONG_PRESS_SPEED, 3.0f);
        return (s == 2.0f || s == 3.0f) ? s : 3.0f;
    }

    private void setLongPressSpeed(float speed) {
        prefs.edit().putFloat(PREF_LONG_PRESS_SPEED, speed).apply();
    }

    static String formatSpeed(float s) {
        if (s == (int) s) return ((int) s) + ".0x";
        return s + "x";
    }

    void applySpeed(float speed) {
        applySpeed(speed, true);
    }

    private void applySpeed(float speed, boolean updateButton) {
        playbackSpeed = speed;
        if(updateButton)speedBtn.setText(formatSpeed(speed));
        if(engine!=null)engine.setPlaybackSpeed(speed);
        if(audioOnlyMode)updatePlayStateUi(userWantsPlay);
    }

    private void updateProgressAndSync(){
        if(engine==null || !prepared || userSeeking)return;
        int pos=getCurrentPosMs();
        pendingMs=pos;
        if(pipLayout()){
            updatePipProgress();
        }else if(durationMs>0){
            seekBar.setProgress(pos);
            seekBar.setSecondaryProgress((int)engine.getBufferedPosition());
            timeLabel.setText(BiliApi.formatMs(pos)+" / "+BiliApi.formatMs(durationMs));
        }
        long now=android.os.SystemClock.elapsedRealtime();
        if(!isPlaying())playingSince=0;
        if(isPlaying()){
            if(playingSince==0)playingSince=now;
            if(now-playingSince>30000)recovery=0;
            if(now-lastSave>=5000)savePosition();
        }
        if(!audioOnlyMode&&!pipLayout()){
            danmakuView.syncPlayback(pos,isPlaying(),playbackSpeed);
            updateSubtitleAt(pos);
        }
    }

    // ---------- Listen Mode (听视频) ----------

    boolean isAudioOnlyMode() {
        return audioOnlyMode;
    }

    private void toggleAudioOnlyMode() {
        if (audioOnlyMode) exitAudioOnlyMode();
        else enterAudioOnlyMode();
    }

    private void enterAudioOnlyMode() {
        if (audioOnlyMode) return;
        if(engine==null){Toast.makeText(app,"请等待视频加载",Toast.LENGTH_SHORT).show();return;}
        if (fullscreen) setFullscreen(false);
        audioOnlyMode = true;
        setControlsVisible(false);
        textureView.setVisibility(INVISIBLE);
        danmakuView.setVisibility(GONE);
        subtitleView.setVisibility(GONE);
        videoSpeed=playbackSpeed;
        videoLanguage=activeSubtitleTrack==null?null:activeSubtitleTrack.lan;
        app.root.addView(listening,new FrameLayout.LayoutParams(-1,-1));
        chooseListeningTrack();
        danmakuView.syncPlayback(getCurrentPosMs(),false,playbackSpeed);
        listenTopBtn.setText("看视频");
        listenTopBtn.setCompoundDrawablesWithIntrinsicBounds(R.drawable.control_screen,0,0,0);
        listenTopBtn.setTextColor(accent);

        if(activeStream!=null&&activeStream.audioUrl!=null)rebuildForMode();
        else setVideoEnabled(false);
        AudioService.callback = new AudioService.Callback() {
            @Override public void onToggleFromNotification() {
                app.runOnUiThread(() -> { if (!released) togglePlayPause(); });
            }
            @Override public void onSkip(int direction){
                if(!released && audioOnlyMode)switchEpisodeByIndex(currentEpisodeIndex+direction);
            }
            @Override public void onPlay(boolean play){if(!released)setPlaying(play);}
            @Override public void onSeek(long ms){if(!released)seekTo((int)ms);}
            @Override public void onStopFromNotification() {
                app.runOnUiThread(() -> {
                    if (!released) {
                        setPlaying(false);
                        exitAudioOnlyMode();
                    }
                });
            }
        };
        applySpeed(prefs.getFloat("listen_speed",videoSpeed));
        if(android.os.Build.VERSION.SDK_INT>=33 &&
            app.checkSelfPermission(android.Manifest.permission.POST_NOTIFICATIONS)!=android.content.pm.PackageManager.PERMISSION_GRANTED
            && !prefs.getBoolean("asked_notification",false)){
            prefs.edit().putBoolean("asked_notification",true).apply();
            app.requestPermissions(new String[]{android.Manifest.permission.POST_NOTIFICATIONS},130);
        }
    }

    void exitAudioOnlyMode() {
        if (!audioOnlyMode) return;
        audioOnlyMode = false;
        AudioService.callback = null;
        AudioService.stop(app);

        closeListening();
        applySpeed(videoSpeed);
        setLanguage(videoLanguage);
        updateSubtitleAt(getCurrentPosMs());
        textureView.setVisibility(VISIBLE);
        danmakuView.setVisibility(VISIBLE);
        listenTopBtn.setText("听视频");
        listenTopBtn.setCompoundDrawablesWithIntrinsicBounds(R.drawable.control_headphones,0,0,0);
        listenTopBtn.setTextColor(0xeeffffff);

        setControlsVisible(true);
        if(activeStream!=null&&activeStream.audioUrl!=null)rebuildForMode();
        else setVideoEnabled(true);
        updatePlayStateUi(userWantsPlay);
    }

    void closeListening(){
        listening.timer.set(0,0);
        if(listening.dialog!=null)listening.dialog.dismiss();
        app.root.removeView(listening);
    }

    private void chooseListeningTrack(){
        if(!audioOnlyMode || subtitleTracks.isEmpty())return;
        setLanguage(prefs.getString("listen_language",videoLanguage==null?"zh-CN":videoLanguage));
    }

    private void setLanguage(String lan){
        BiliApi.SubtitleTrack best=null;
        if(lan!=null && !lan.isEmpty()){
            for(BiliApi.SubtitleTrack track:subtitleTracks){
                if(lan.equals(track.lan)){best=track;break;}
                if(audioOnlyMode && (best==null || (track.lan.contains("zh")&&!best.lan.contains("zh"))))best=track;
            }
        }
        if(best==activeSubtitleTrack)return;
        if(best!=null){selectSubtitleTrack(best);return;}
        loadingCues=false;
        activeSubtitleTrack=null;
        subtitleCues=Collections.emptyList();
        subtitleView.setVisibility(GONE);
        refreshSubtitlePill();
    }

    // ---------- Subtitles & Danmaku ----------

    private void loadCidExtras(final long cid) {
        loadingTracks=true;loadingCues=false;
        subtitleTracks = new ArrayList<>();
        activeSubtitleTrack = null;
        subtitleCues = Collections.emptyList();
        subtitleView.setVisibility(GONE);
        refreshSubtitlePill();
        danmakuView.setDanmakuList(Collections.emptyList(), 0);

        new Thread(() -> {
            List<BiliApi.DanmakuItem> dmList = app.api.getDanmaku(cid);
            app.runOnUiThread(() -> {
                if (released || cid != currentCid) return;
                danmakuView.setDanmakuList(dmList, getCurrentPosMs());
                danmakuView.syncPlayback(getCurrentPosMs(), isPlaying(), playbackSpeed);
            });
        }).start();

        new Thread(() -> {
            List<BiliApi.SubtitleTrack> tracks = app.api.getSubtitleTracks(bvid, cid);
            app.runOnUiThread(() -> {
                if (released || cid != currentCid) return;
                loadingTracks=false;
                subtitleTracks = tracks;
                chooseListeningTrack();
                refreshSubtitlePill();
            });
        }).start();
    }

    private void toggleDanmaku() {
        danmakuView.enabled = !danmakuView.enabled;
        danmakuView.savePrefs();
        if (danmakuView.enabled) {
            danmakuView.seekTo(getCurrentPosMs());
            danmakuView.syncPlayback(getCurrentPosMs(), isPlaying(), playbackSpeed);
        }
        refreshDanmakuTogglePill();
        Toast.makeText(app, danmakuView.enabled ? "已开启弹幕" : "已关闭弹幕", Toast.LENGTH_SHORT).show();
    }

    private void refreshDanmakuTogglePill() {
        boolean on = danmakuView.enabled;
        danmakuToggleBtn.setTextColor(on ? accent : 0xbbffffff);
        GradientDrawable bg = pill(on ? 0x33FB7299 : 0x66000000, app.dp(10));
        bg.setStroke(app.dp(1), on ? accent : 0x55ffffff);
        danmakuToggleBtn.setBackground(bg);
    }

    private void refreshSubtitlePill() {
        if(audioOnlyMode)listening.sync();
        boolean active = activeSubtitleTrack != null;
        subtitleBtn.setText(active ? "字幕:开" : "字幕");
        subtitleBtn.setTextColor(active ? accent : (subtitleTracks.isEmpty() ? 0x88ffffff : 0xffffffff));
        GradientDrawable bg = pill(active ? 0x33FB7299 : 0x66000000, app.dp(10));
        bg.setStroke(app.dp(1), active ? accent : 0x55ffffff);
        subtitleBtn.setBackground(bg);
    }

    private void updateSubtitleAt(int posMs) {
        if (audioOnlyMode || activeSubtitleTrack == null || subtitleCues.isEmpty()) {
            if (subtitleView.getVisibility() != GONE) subtitleView.setVisibility(GONE);
            return;
        }
        double sec = posMs / 1000.0;
        int lo = 0, hi = subtitleCues.size() - 1;
        int found = -1;
        while (lo <= hi) {
            int mid = (lo + hi) >>> 1;
            BiliApi.SubtitleCue c = subtitleCues.get(mid);
            if (sec < c.from) {
                hi = mid - 1;
            } else if (sec > c.to) {
                lo = mid + 1;
            } else {
                found = mid;
                break;
            }
        }
        if (found >= 0) {
            String txt = subtitleCues.get(found).content;
            if (!txt.contentEquals(subtitleView.getText())) subtitleView.setText(txt);
            if (subtitleView.getVisibility() != VISIBLE) subtitleView.setVisibility(VISIBLE);
        } else {
            if (subtitleView.getVisibility() != GONE) subtitleView.setVisibility(GONE);
        }
    }

    void showSubtitleDialog() {
        if(loadingTracks){Toast.makeText(app,"正在查找字幕…",Toast.LENGTH_SHORT).show();return;}
        if (subtitleTracks.isEmpty()) {
            String hint = app.api.isLoggedIn()
                ? "当前视频暂无可用字幕"
                : "当前视频暂无公开字幕（登录后可加载 B 站 AI 字幕）";
            Toast.makeText(app, hint, Toast.LENGTH_SHORT).show();
            return;
        }
        long trackCid=currentCid;
        String[] labels = new String[subtitleTracks.size() + 1];
        labels[0] = "关闭字幕";
        int checked = 0;
        for (int i = 0; i < subtitleTracks.size(); i++) {
            BiliApi.SubtitleTrack t = subtitleTracks.get(i);
            labels[i + 1] = t.lanDoc;
            if (activeSubtitleTrack != null && activeSubtitleTrack.lan.equals(t.lan)) {
                checked = i + 1;
            }
        }
        AlertDialog choice=new JingliDialog(app)
            .setTitle("选择字幕")
            .setSingleChoiceItems(labels, checked, (d, which) -> {
                d.dismiss();
                if(trackCid!=currentCid || released)return;
                if(audioOnlyMode)prefs.edit().putString("listen_language",which==0?"":subtitleTracks.get(which-1).lan).apply();
                if (which == 0) {
                    loadingCues=false;
                    activeSubtitleTrack = null;
                    subtitleCues = Collections.emptyList();
                    subtitleView.setVisibility(GONE);
                    refreshSubtitlePill();
                } else {
                    selectSubtitleTrack(subtitleTracks.get(which - 1));
                }
            })
            .setNeutralButton("字号：" + SUBTITLE_SIZE_NAMES[subtitleSizeIdx] + "（切换）", (d, w) -> {
                subtitleSizeIdx = (subtitleSizeIdx + 1) % SUBTITLE_SIZES.length;
                prefs.edit().putInt(PREF_SUBTITLE_SIZE, subtitleSizeIdx).apply();
                subtitleView.setTextSize(SUBTITLE_SIZES[subtitleSizeIdx]);
                if(audioOnlyMode)listening.sync();
                Toast.makeText(app, "字幕字号已设为：" + SUBTITLE_SIZE_NAMES[subtitleSizeIdx], Toast.LENGTH_SHORT).show();
            })
            .show();
        if(audioOnlyMode)listening.dialog=choice;
    }

    private void selectSubtitleTrack(final BiliApi.SubtitleTrack track) {
        final long cid = currentCid;
        loadingCues=true;
        activeSubtitleTrack = track;
        subtitleCues = Collections.emptyList();
        refreshSubtitlePill();
        if(!audioOnlyMode)Toast.makeText(app, "正在加载字幕：" + track.lanDoc, Toast.LENGTH_SHORT).show();
        new Thread(() -> {
            List<BiliApi.SubtitleCue> cues = app.api.getSubtitleCues(track.url);
            app.runOnUiThread(() -> {
                if (released || cid != currentCid || activeSubtitleTrack != track) return;
                loadingCues=false;
                subtitleCues = cues;
                if(audioOnlyMode)listening.sync();
                updateSubtitleAt(getCurrentPosMs());
                if (cues.isEmpty()) {
                    Toast.makeText(app, "该字幕轨内容为空", Toast.LENGTH_SHORT).show();
                }
            });
        }).start();
    }

    private void showDanmakuSettingsDialog() {
        ScrollView sv = new ScrollView(app);
        LinearLayout panel = new LinearLayout(app);
        panel.setOrientation(VERTICAL);
        int pad = app.dp(18);
        panel.setPadding(pad, app.dp(12), pad, app.dp(12));
        sv.addView(panel);

        // 1. Enable switch
        Switch enableSw = new Switch(app);
        enableSw.setText("显示弹幕");
        enableSw.setTextSize(15);
        enableSw.setChecked(danmakuView.enabled);
        enableSw.setOnCheckedChangeListener((b, isChecked) -> {
            danmakuView.enabled = isChecked;
            danmakuView.savePrefs();
            if (isChecked) {
                danmakuView.seekTo(getCurrentPosMs());
                danmakuView.syncPlayback(getCurrentPosMs(), isPlaying(), playbackSpeed);
            }
            refreshDanmakuTogglePill();
        });
        panel.addView(enableSw, -1, -2);

        // 2. Opacity slider (30..100)
        TextView alphaLabel = new TextView(app);
        alphaLabel.setText("不透明度：" + danmakuView.alphaPercent + "%");
        alphaLabel.setPadding(0, aDp(12), 0, aDp(2));
        panel.addView(alphaLabel);
        SeekBar alphaBar = new SeekBar(app);
        alphaBar.setMax(70);
        alphaBar.setProgress(danmakuView.alphaPercent - 30);
        alphaBar.setOnSeekBarChangeListener(new SeekBar.OnSeekBarChangeListener() {
            @Override public void onProgressChanged(SeekBar sb, int p, boolean fromUser) {
                int val = p + 30;
                alphaLabel.setText("不透明度：" + val + "%");
                if (fromUser) { danmakuView.alphaPercent = val; danmakuView.savePrefs(); }
            }
            @Override public void onStartTrackingTouch(SeekBar sb) {}
            @Override public void onStopTrackingTouch(SeekBar sb) {}
        });
        panel.addView(alphaBar, -1, -2);

        // 3. Font scale slider (70..150%)
        int curScalePct = Math.round(danmakuView.textScale * 100);
        TextView scaleLabel = new TextView(app);
        scaleLabel.setText("字体大小：" + curScalePct + "%");
        scaleLabel.setPadding(0, aDp(10), 0, aDp(2));
        panel.addView(scaleLabel);
        SeekBar scaleBar = new SeekBar(app);
        scaleBar.setMax(80);
        scaleBar.setProgress(Math.max(0, Math.min(80, curScalePct - 70)));
        scaleBar.setOnSeekBarChangeListener(new SeekBar.OnSeekBarChangeListener() {
            @Override public void onProgressChanged(SeekBar sb, int p, boolean fromUser) {
                int pct = p + 70;
                scaleLabel.setText("字体大小：" + pct + "%");
                if (fromUser) { danmakuView.textScale = pct / 100f; danmakuView.savePrefs(); }
            }
            @Override public void onStartTrackingTouch(SeekBar sb) {}
            @Override public void onStopTrackingTouch(SeekBar sb) {}
        });
        panel.addView(scaleBar, -1, -2);

        // 4. Speed slider (0.6x..1.6x)
        int curSpdPct = Math.round(danmakuView.speedFactor * 10);
        TextView spdLabel = new TextView(app);
        spdLabel.setText(String.format(Locale.ROOT, "弹幕速度：%.1fx", curSpdPct / 10f));
        spdLabel.setPadding(0, aDp(10), 0, aDp(2));
        panel.addView(spdLabel);
        SeekBar spdBar = new SeekBar(app);
        spdBar.setMax(10);
        spdBar.setProgress(Math.max(0, Math.min(10, curSpdPct - 6)));
        spdBar.setOnSeekBarChangeListener(new SeekBar.OnSeekBarChangeListener() {
            @Override public void onProgressChanged(SeekBar sb, int p, boolean fromUser) {
                float val = (p + 6) / 10f;
                spdLabel.setText(String.format(Locale.ROOT, "弹幕速度：%.1fx", val));
                if (fromUser) { danmakuView.speedFactor = val; danmakuView.savePrefs(); }
            }
            @Override public void onStartTrackingTouch(SeekBar sb) {}
            @Override public void onStopTrackingTouch(SeekBar sb) {}
        });
        panel.addView(spdBar, -1, -2);

        // 5. Display area selector
        TextView areaTitle = new TextView(app);
        areaTitle.setText("显示区域");
        areaTitle.setPadding(0, aDp(12), 0, aDp(6));
        panel.addView(areaTitle);
        LinearLayout areaRow = new LinearLayout(app);
        final TextView[] areaBtns = new TextView[DanmakuView.AREA_LABELS.length];
        for (int i = 0; i < DanmakuView.AREA_LABELS.length; i++) {
            final int idx = i;
            TextView b = new TextView(app);
            b.setText(DanmakuView.AREA_LABELS[i]);
            b.setTextSize(12);
            b.setGravity(Gravity.CENTER);
            b.setPadding(aDp(6), aDp(6), aDp(6), aDp(6));
            b.setOnClickListener(v -> {
                danmakuView.areaMode = idx;
                danmakuView.savePrefs();
                paintAreaBtns(areaBtns, idx);
            });
            LayoutParams blp = new LayoutParams(0, -2, 1);
            if (i > 0) blp.leftMargin = aDp(6);
            areaRow.addView(b, blp);
            areaBtns[i] = b;
        }
        paintAreaBtns(areaBtns, danmakuView.areaMode);
        panel.addView(areaRow, -1, -2);

        // 6. Type filters
        TextView typeTitle = new TextView(app);
        typeTitle.setText("弹幕类型");
        typeTitle.setPadding(0, aDp(12), 0, aDp(4));
        panel.addView(typeTitle);
        LinearLayout typeRow = new LinearLayout(app);
        CheckBox cbScroll = makeDanmakuTypeCheck("滚动", danmakuView.showScroll, checked -> {
            danmakuView.showScroll = checked; danmakuView.savePrefs();
        });
        CheckBox cbTop = makeDanmakuTypeCheck("顶部", danmakuView.showTop, checked -> {
            danmakuView.showTop = checked; danmakuView.savePrefs();
        });
        CheckBox cbBottom = makeDanmakuTypeCheck("底部", danmakuView.showBottom, checked -> {
            danmakuView.showBottom = checked; danmakuView.savePrefs();
        });
        typeRow.addView(cbScroll, new LayoutParams(0, -2, 1));
        typeRow.addView(cbTop, new LayoutParams(0, -2, 1));
        typeRow.addView(cbBottom, new LayoutParams(0, -2, 1));
        panel.addView(typeRow, -1, -2);

        new JingliDialog(app)
            .setTitle("弹幕设置")
            .setView(sv)
            .setPositiveButton("完成", null)
            .show();
    }

    private void paintAreaBtns(TextView[] btns, int selected) {
        for (int i = 0; i < btns.length; i++) {
            boolean act = i == selected;
            btns[i].setBackground(JingliDialog.ripple(app,act?JingliDialog.highlight(app):JingliDialog.raised(app),10));
            btns[i].setTextColor(act?(app.night?0xff101e31:Color.WHITE):JingliDialog.ink(app));
        }
    }

    private CheckBox makeDanmakuTypeCheck(String label, boolean initial, java.util.function.Consumer<Boolean> onChanged) {
        CheckBox cb = new CheckBox(app);
        cb.setText(label);
        cb.setChecked(initial);
        cb.setOnCheckedChangeListener((b, isChecked) -> onChanged.accept(isChecked));
        return cb;
    }

    // ---------- Dialogs & Controls ----------

    private void showQualityDialog() {
        if (qualities.isEmpty()) {
            Toast.makeText(app, "当前仅有一种清晰度", Toast.LENGTH_SHORT).show();
            return;
        }
        String[] labels = new String[qualities.size()];
        int checked = 0;
        for (int i = 0; i < qualities.size(); i++) {
            BiliApi.QualityOption q = qualities.get(i);
            labels[i] = q.label;
            if (q.qn == currentQn) checked = i;
        }
        new JingliDialog(app)
            .setTitle("选择清晰度")
            .setSingleChoiceItems(labels, checked, (d, which) -> {
                d.dismiss();
                int nextQn = qualities.get(which).qn;
                if (nextQn != currentQn) {
                    int pos = getCurrentPosMs();
                    currentQn = nextQn;
                    qualityBtn.setText(BiliApi.qualityName(nextQn));
                    loadStream(currentCid, nextQn, pos, false);
                }
            })
            .show();
    }

    private void showSpeedDialog() {
        String[] labels = new String[SPEEDS.length];
        int checked = 2;
        for (int i = 0; i < SPEEDS.length; i++) {
            labels[i] = formatSpeed(SPEEDS[i]);
            if (Math.abs(SPEEDS[i] - playbackSpeed) < 0.01f) checked = i;
        }
        float lpSpeed = getLongPressSpeed();
        new JingliDialog(app)
            .setTitle("播放倍速")
            .setSingleChoiceItems(labels, checked, (d, which) -> {
                d.dismiss();
                applySpeed(SPEEDS[which]);
            })
            .setNeutralButton("长按倍速：" + formatSpeed(lpSpeed) + "（切换）", (d, which) -> {
                float next = (lpSpeed >= 2.5f) ? 2.0f : 3.0f;
                setLongPressSpeed(next);
                Toast.makeText(app, "长按倍速已设为 " + formatSpeed(next), Toast.LENGTH_SHORT).show();
            })
            .show();
    }

    void toggleFullscreen() {
        setFullscreen(!fullscreen);
    }

    void setFullscreen(boolean enable) {
        if (fullscreen == enable) return;
        fullscreen = enable;
        paintPlayerControl(fullBtn,enable?R.drawable.control_shrink:R.drawable.control_fullscreen,enable?"退出全屏":"全屏");

        if (enable) {
            app.setRequestedOrientation(ActivityInfo.SCREEN_ORIENTATION_SENSOR_LANDSCAPE);
            app.getWindow().getDecorView().setSystemUiVisibility(
                View.SYSTEM_UI_FLAG_IMMERSIVE_STICKY
                | View.SYSTEM_UI_FLAG_FULLSCREEN
                | View.SYSTEM_UI_FLAG_HIDE_NAVIGATION
                | View.SYSTEM_UI_FLAG_LAYOUT_FULLSCREEN
                | View.SYSTEM_UI_FLAG_LAYOUT_HIDE_NAVIGATION
                | View.SYSTEM_UI_FLAG_LAYOUT_STABLE
            );
        } else {
            app.setRequestedOrientation(ActivityInfo.SCREEN_ORIENTATION_UNSPECIFIED);
            app.getWindow().getDecorView().setSystemUiVisibility(View.SYSTEM_UI_FLAG_VISIBLE);
        }
        updateResponsiveLayout();
    }

    // ---------- Engagement actions ----------

    private void toggleLike() {
        if (aid <= 0) return;
        if (!app.api.isLoggedIn()) {
            Toast.makeText(app, "请先在收藏页登录 B 站账号", Toast.LENGTH_SHORT).show();
            return;
        }
        likeBtn.setEnabled(false);
        final boolean target = !isLiked;
        new Thread(() -> {
            try {
                app.api.likeVideo(aid, target);
                app.runOnUiThread(() -> {
                    if (released) return;
                    likeChanged = true;
                    isLiked = target;
                    likeCount = Math.max(0, likeCount + (target ? 1 : -1));
                    refreshEngageBar();
                    Toast.makeText(app, target ? "已点赞" : "已取消点赞", Toast.LENGTH_SHORT).show();
                });
            } catch (Exception e) {
                app.runOnUiThread(() -> Toast.makeText(app, "操作失败：" + e.getMessage(), Toast.LENGTH_SHORT).show());
            } finally {
                app.runOnUiThread(() -> likeBtn.setEnabled(true));
            }
        }).start();
    }

    private void openCoins() {
        if (aid <= 0 || !coinBtn.isEnabled()) return;
        if (!app.api.isLoggedIn()) {
            Toast.makeText(app, "请先在收藏页登录 B 站账号", Toast.LENGTH_SHORT).show();
            return;
        }
        final long video = aid;
        coinBtn.setEnabled(false);
        coinBtn.setText("查询中");
        new Thread(() -> {
            try {
                int given = app.api.coinsGiven(video);
                app.runOnUiThread(() -> {
                    if (released || aid != video) return;
                    coinChanged = true;
                    givenCoins = given;
                    coinBtn.setEnabled(true);
                    refreshEngageBar();
                    if (given >= coinLimit) {
                        Toast.makeText(app, "已投 " + given + " 枚，已达上限", Toast.LENGTH_SHORT).show();
                        return;
                    }
                    String[] choices = coinLimit - given > 1
                        ? new String[]{"1 枚硬币", "2 枚硬币"} : new String[]{"1 枚硬币"};
                    new JingliDialog(app)
                        .setTitle("投币后无法撤回")
                        .setSingleChoiceItems(choices, 0, null)
                        .setNegativeButton("取消", null)
                        .setPositiveButton("确认投币", (dialog, which) -> {
                            int amount = ((AlertDialog)dialog).getListView().getCheckedItemPosition() + 1;
                            if (!released && aid == video && amount > 0 && amount <= choices.length)
                                submitCoins(video, amount);
                        }).show();
                });
            } catch (Exception e) {
                app.runOnUiThread(() -> {
                    if (released) return;
                    coinBtn.setEnabled(true);
                    refreshEngageBar();
                    Toast.makeText(app, "无法查询投币状态，本次未投币", Toast.LENGTH_SHORT).show();
                });
            }
        }).start();
    }

    private void submitCoins(long video, int amount) {
        if (!coinBtn.isEnabled()) return;
        coinBtn.setEnabled(false);
        coinBtn.setText("提交中");
        new Thread(() -> {
            int result;
            try { result = app.api.giveCoins(video, amount); }
            catch (Exception e) { result = Integer.MIN_VALUE; }
            final int code = result;
            app.runOnUiThread(() -> {
                if (released || video != aid) return;
                String message;
                switch (code) {
                    case 0:
                        givenCoins += amount;
                        coinCount += amount;
                        message = "已投 " + amount + " 枚硬币";
                        break;
                    case -101: case -111: message = "请重新登录后投币"; break;
                    case -104: message = "硬币余额不足"; break;
                    case 34002: message = "不能给自己的视频投币"; break;
                    case 34005: message = "已达投币上限"; break;
                    case Integer.MIN_VALUE: message = "投币结果未确认，请先核对账号记录，避免重复投币"; break;
                    default: message = "投币未成功，请稍后检查账号状态";
                }
                coinBtn.setEnabled(true);
                refreshEngageBar();
                Toast.makeText(app, message, Toast.LENGTH_LONG).show();
            });
        }).start();
    }

    private void shareVideo() {
        Intent send = new Intent(Intent.ACTION_SEND).setType("text/plain")
            .putExtra(Intent.EXTRA_TEXT, currentTitle + "\nhttps://www.bilibili.com/video/" + bvid);
        try { app.startActivity(Intent.createChooser(send, "分享视频")); }
        catch (android.content.ActivityNotFoundException e) { copyLink(); }
    }

    private void copyLink() {
        copyText("视频链接", "https://www.bilibili.com/video/" + bvid);
    }

    boolean copyText(String label, CharSequence text) {
        if (TextUtils.isEmpty(text)) return false;
        ClipboardManager cm = (ClipboardManager) app.getSystemService(Context.CLIPBOARD_SERVICE);
        if (cm == null) return false;
        cm.setPrimaryClip(ClipData.newPlainText(label, text.toString()));
        Toast.makeText(app, label + "已复制", Toast.LENGTH_SHORT).show();
        return true;
    }

    private void openFavDialog() {
        if (aid <= 0) return;
        if (!app.api.isLoggedIn()) {
            Toast.makeText(app, "请先在收藏页登录 B 站账号", Toast.LENGTH_SHORT).show();
            return;
        }
        new Thread(() -> {
            try {
                JSONArray folders = app.api.getFavoriteFolders();
                if (folders == null || folders.length() == 0) {
                    app.runOnUiThread(() -> Toast.makeText(app, "未找到收藏夹", Toast.LENGTH_SHORT).show());
                    return;
                }
                final String[] names = new String[folders.length()];
                final long[] ids = new long[folders.length()];
                for (int i = 0; i < folders.length(); i++) {
                    JSONObject f = folders.optJSONObject(i);
                    names[i] = f != null ? f.optString("title", "未命名") : "未命名";
                    ids[i] = f != null ? f.optLong("id") : 0;
                }
                app.runOnUiThread(() -> {
                    if (released) return;
                    new JingliDialog(app)
                        .setTitle("添加到收藏夹")
                        .setItems(names, (d, which) -> addFav(ids[which]))
                        .show();
                });
            } catch (Exception e) {
                app.runOnUiThread(() -> Toast.makeText(app, "读取收藏夹失败：" + e.getMessage(), Toast.LENGTH_SHORT).show());
            }
        }).start();
    }

    private void addFav(long folderId) {
        new Thread(() -> {
            try {
                app.api.addToFavorite(aid, folderId);
                app.runOnUiThread(() -> {
                    if (released) return;
                    favoriteChanged = true;
                    if (!isFavoured) {
                        isFavoured = true;
                        favCount++;
                        refreshEngageBar();
                    }
                    Toast.makeText(app, "已加入收藏夹", Toast.LENGTH_SHORT).show();
                });
            } catch (Exception e) {
                app.runOnUiThread(() -> Toast.makeText(app, "收藏失败：" + e.getMessage(), Toast.LENGTH_SHORT).show());
            }
        }).start();
    }

    ImageView avatar(int size){
        ImageView image=new ImageView(app);
        image.setScaleType(ImageView.ScaleType.CENTER_CROP);
        image.setImageResource(R.drawable.moon_tv);
        image.setBackground(pill(0xff25364d,aDp(size)));
        image.setClipToOutline(true);
        return image;
    }

    void loadAvatar(ImageView image,String url){
        coverLoader.loadSheet(url,bmp->app.runOnUiThread(()->{if(!released)image.setImageBitmap(bmp);}));
    }

    // ---------- Lifecycle ----------

    void onHostPause() {
        savePosition();
        if(!audioOnlyMode && userWantsPlay)setPlaying(false);
        if(longPressing){
            longPressing=false;
            gestureBadge.setVisibility(GONE);
            applySpeed(speedBeforeLongPress);
        }
    }

    boolean handleBack() {
        if(audioOnlyMode){exitAudioOnlyMode();return true;}
        if (fullscreen) {
            setFullscreen(false);
            return true;
        }
        return false;
    }

    void release() {
        savePosition();
        preview.close();
        comments.close();
        android.view.WindowManager.LayoutParams window=app.getWindow().getAttributes();
        window.screenBrightness=initialBrightness;
        app.getWindow().setAttributes(window);
        released = true;
        generation++;
        ui.removeCallbacks(tickTask);
        ui.removeCallbacks(hideControlsTask);
        coverLoader.close();
        if (audioOnlyMode) {
            audioOnlyMode = false;
            closeListening();
            AudioService.callback = null;
            AudioService.stop(app);
        }
        if (fullscreen) setFullscreen(false);
        releasePlayers();
        if (surface != null) {
            surface.release();
            surface = null;
        }
    }
}

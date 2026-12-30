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
import android.media.AudioAttributes;
import android.media.MediaPlayer;
import android.media.PlaybackParams;
import android.net.Uri;
import android.os.Handler;
import android.os.Looper;
import android.text.TextUtils;
import android.view.*;
import android.widget.*;
import java.util.*;
import org.json.*;

final class PlayerPage extends LinearLayout {
    private static final int PINK = 0xffFB7299;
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
    final LinearLayout audioOnlyOverlay;
    final ImageView audioCoverView;
    final TextView audioTitleView;
    final TextView audioPlayBtn;
    final ProgressBar spinner;
    final FrameLayout controlsOverlay;
    final LinearLayout topBar;
    final TextView topTitle;
    final TextView listenTopBtn;
    final TextView playPauseBtn;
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
    final TextView likeBtn, commentBtn, shareBtn, favBtn, listenEngageBtn;
    final ScrollView infoScroll;
    final LinearLayout infoBody;
    final TextView fullTitleView, authorView, viewsView, descView;
    final LinearLayout episodeBox;
    final TextView episodeHeaderTitle;
    final TextView prevEpBtn, nextEpBtn, allEpBtn;
    final HorizontalScrollView episodeScroll;
    final LinearLayout episodeRow;
    final LinearLayout commentSection;
    final TextView commentHeader;
    final LinearLayout commentList;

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
    float activeVideoRate = 1.0f;
    boolean audioOnlyMode;
    boolean splitLandscape;
    boolean isLiked;
    boolean isFavoured;
    long likeCount;
    long favCount;
    long replyCount;
    long shareCount;
    List<BiliApi.QualityOption> qualities = new ArrayList<>();
    JSONObject lastDashPlayInfo;
    List<BiliApi.SubtitleTrack> subtitleTracks = new ArrayList<>();
    BiliApi.SubtitleTrack activeSubtitleTrack;
    List<BiliApi.SubtitleCue> subtitleCues = Collections.emptyList();
    int subtitleSizeIdx;
    boolean commentsExpanded;
    boolean commentsLoaded;

    // Playback state
    Surface surface;
    MediaPlayer videoPlayer;
    MediaPlayer audioPlayer;
    boolean videoPrepared;
    boolean audioPrepared;
    boolean videoBuffering;
    boolean audioBuffering;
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
        if (!released && userWantsPlay && videoPlayer != null && isPlaying()) {
            setControlsVisible(false);
        }
    };

    private final Runnable tickTask = new Runnable() {
        @Override
        public void run() {
            if (released) return;
            updateProgressAndSync();
            ui.postDelayed(this, 250);
        }
    };

    PlayerPage(Main a, String bvid, String initialTitle) {
        super(a);
        this.app = a;
        this.bvid = bvid;
        this.prefs = a.getApplicationContext().getSharedPreferences("jingli_prefs", Context.MODE_PRIVATE);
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
                if (fullscreen) {
                    super.onMeasure(w, h);
                } else {
                    int width = MeasureSpec.getSize(w);
                    int height = width * 9 / 16;
                    int screenH = getResources().getDisplayMetrics().heightPixels;
                    int maxH = splitLandscape
                        ? Math.max(app.dp(180), screenH - app.dp(72))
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
                if (videoPlayer != null) {
                    try { videoPlayer.setSurface(surface); } catch (Exception ignored) {}
                }
                fitTexture();
            }
            @Override
            public void onSurfaceTextureSizeChanged(SurfaceTexture st, int width, int height) {
                fitTexture();
            }
            @Override
            public boolean onSurfaceTextureDestroyed(SurfaceTexture st) {
                if (videoPlayer != null) {
                    try { videoPlayer.setSurface(null); } catch (Exception ignored) {}
                }
                if (surface != null) {
                    surface.release();
                    surface = null;
                }
                return true;
            }
            @Override
            public void onSurfaceTextureUpdated(SurfaceTexture st) {}
        });
        videoBox.addView(textureView, new FrameLayout.LayoutParams(-1, -1, Gravity.CENTER));

        danmakuView = new DanmakuView(a);
        videoBox.addView(danmakuView, new FrameLayout.LayoutParams(-1, -1));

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
        videoBox.addView(subtitleView, subLp);

        // --- Audio-only (听视频) Overlay ---
        audioOnlyOverlay = new LinearLayout(a);
        audioOnlyOverlay.setOrientation(VERTICAL);
        audioOnlyOverlay.setGravity(Gravity.CENTER);
        audioOnlyOverlay.setBackgroundColor(0xff12161f);
        audioOnlyOverlay.setPadding(a.dp(16), a.dp(12), a.dp(16), a.dp(12));
        audioOnlyOverlay.setVisibility(GONE);

        LinearLayout audioTop = new LinearLayout(a);
        audioTop.setGravity(Gravity.CENTER_VERTICAL);
        audioCoverView = new ImageView(a);
        audioCoverView.setImageResource(R.drawable.moon_tv);
        audioCoverView.setScaleType(ImageView.ScaleType.CENTER_CROP);
        audioCoverView.setBackground(pill(0xff1d2638, a.dp(8)));
        audioCoverView.setClipToOutline(true);
        audioTop.addView(audioCoverView, a.dp(88), a.dp(50));

        LinearLayout audioMeta = new LinearLayout(a);
        audioMeta.setOrientation(VERTICAL);
        audioMeta.setPadding(a.dp(12), 0, 0, 0);
        audioTitleView = new TextView(a);
        audioTitleView.setText(initialTitle == null ? bvid : initialTitle);
        audioTitleView.setTextColor(0xffffffff);
        audioTitleView.setTextSize(14);
        audioTitleView.setMaxLines(2);
        audioTitleView.setEllipsize(TextUtils.TruncateAt.END);
        audioMeta.addView(audioTitleView, -1, -2);

        TextView audioHint = new TextView(a);
        audioHint.setText("🎧 听视频模式 · 息屏/后台可继续播放");
        audioHint.setTextColor(PINK);
        audioHint.setTextSize(11);
        audioHint.setPadding(0, a.dp(4), 0, 0);
        audioMeta.addView(audioHint, -1, -2);
        audioTop.addView(audioMeta, new LayoutParams(0, -2, 1));
        audioOnlyOverlay.addView(audioTop, -1, -2);

        LinearLayout audioBtns = new LinearLayout(a);
        audioBtns.setGravity(Gravity.CENTER);
        audioBtns.setPadding(0, a.dp(12), 0, 0);
        audioBtns.addView(makeControlPill("⏪ 15s", v -> seekTo(Math.max(0, getCurrentPosMs() - 15000))), -2, -2);

        audioPlayBtn = makeControlPill("❚❚ 暂停", v -> togglePlayPause());
        LayoutParams apbLp = new LayoutParams(-2, -2);
        apbLp.leftMargin = a.dp(10);
        apbLp.rightMargin = a.dp(10);
        audioBtns.addView(audioPlayBtn, apbLp);

        audioBtns.addView(makeControlPill("15s ⏩", v -> seekTo(Math.min(durationMs, getCurrentPosMs() + 15000))), -2, -2);

        TextView backToVideoBtn = makeControlPill("切回视频", v -> exitAudioOnlyMode());
        backToVideoBtn.setTextColor(PINK);
        LayoutParams btvLp = new LayoutParams(-2, -2);
        btvLp.leftMargin = a.dp(10);
        audioBtns.addView(backToVideoBtn, btvLp);
        audioOnlyOverlay.addView(audioBtns, -1, -2);

        videoBox.addView(audioOnlyOverlay, new FrameLayout.LayoutParams(-1, -1));

        spinner = new ProgressBar(a);
        videoBox.addView(spinner, new FrameLayout.LayoutParams(a.dp(40), a.dp(40), Gravity.CENTER));

        errorOverlay = new TextView(a);
        errorOverlay.setTextColor(0xffffffff);
        errorOverlay.setTextSize(14);
        errorOverlay.setGravity(Gravity.CENTER);
        errorOverlay.setPadding(a.dp(16), a.dp(10), a.dp(16), a.dp(10));
        errorOverlay.setBackground(pill(0xc0000000, a.dp(12)));
        errorOverlay.setVisibility(GONE);
        errorOverlay.setOnClickListener(v -> {
            errorOverlay.setVisibility(GONE);
            loadStream(currentCid, currentQn, getCurrentPosMs(), false);
        });
        videoBox.addView(errorOverlay, new FrameLayout.LayoutParams(-2, -2, Gravity.CENTER));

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
        topBar.addView(topTitle, new LayoutParams(0, -2, 1));

        listenTopBtn = makeHeaderText("🎧 听视频", 12, v -> toggleAudioOnlyMode());
        listenTopBtn.setTextColor(0xeeffffff);
        topBar.addView(listenTopBtn, a.dp(66), a.dp(40));

        TextView extBtn = makeHeaderText("浏览器", 12, v -> {
            try {
                a.startActivity(new Intent(Intent.ACTION_VIEW, Uri.parse("https://www.bilibili.com/video/" + bvid)));
            } catch (Exception ex) {
                Toast.makeText(a, "未找到浏览器", Toast.LENGTH_SHORT).show();
            }
        });
        extBtn.setTextColor(0xddffffff);
        topBar.addView(extBtn, a.dp(54), a.dp(40));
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
        playPauseBtn.setText("❚❚");
        playPauseBtn.setTextColor(0xffffffff);
        playPauseBtn.setTextSize(16);
        playPauseBtn.setGravity(Gravity.CENTER);
        playPauseBtn.setOnClickListener(v -> togglePlayPause());
        row1.addView(playPauseBtn, a.dp(34), a.dp(30));

        timeLabel = new TextView(a);
        timeLabel.setText("00:00 / 00:00");
        timeLabel.setTextColor(0xeeffffff);
        timeLabel.setTextSize(11);
        row1.addView(timeLabel, -2, -2);

        seekBar = new SeekBar(a);
        seekBar.getProgressDrawable().setTint(PINK);
        seekBar.getThumb().setTint(PINK);
        seekBar.setOnSeekBarChangeListener(new SeekBar.OnSeekBarChangeListener() {
            @Override
            public void onProgressChanged(SeekBar sb, int progress, boolean fromUser) {
                if (fromUser) {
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
        fullBtn.setText("⛶");
        fullBtn.setTextColor(0xffffffff);
        fullBtn.setTextSize(18);
        fullBtn.setGravity(Gravity.CENTER);
        fullBtn.setPadding(a.dp(10), a.dp(2), a.dp(2), a.dp(2));
        fullBtn.setOnClickListener(v -> toggleFullscreen());
        row2.addView(fullBtn, -2, -2);

        refreshDanmakuTogglePill();
        refreshSubtitlePill();

        bottomBar.addView(row2, -1, -2);
        controlsOverlay.addView(bottomBar, new FrameLayout.LayoutParams(-1, -2, Gravity.BOTTOM));

        videoBox.addView(controlsOverlay, new FrameLayout.LayoutParams(-1, -1));

        gestureBadge = new TextView(a);
        gestureBadge.setTextColor(0xffffffff);
        gestureBadge.setTextSize(13);
        gestureBadge.setPadding(a.dp(14), a.dp(6), a.dp(14), a.dp(6));
        gestureBadge.setBackground(pill(0xb8000000, a.dp(16)));
        gestureBadge.setVisibility(GONE);
        FrameLayout.LayoutParams badgeLp = new FrameLayout.LayoutParams(-2, -2, Gravity.TOP | Gravity.CENTER_HORIZONTAL);
        badgeLp.topMargin = a.dp(46);
        videoBox.addView(gestureBadge, badgeLp);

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
                if (horizontalSeeking || !videoPrepared || !audioPrepared || !isPlaying()) return;
                speedBeforeLongPress = playbackSpeed;
                longPressing = true;
                float target = getLongPressSpeed();
                applySpeed(target, false);
                gestureBadge.setText("▶▶ " + formatSpeed(target) + " 倍速播放中");
                gestureBadge.setVisibility(VISIBLE);
            }
        });
        videoBox.setOnTouchListener((v, event) -> {
            int action = event.getActionMasked();
            if (action == MotionEvent.ACTION_DOWN) {
                swipeStartX = event.getX();
                swipeStartY = event.getY();
                horizontalSeeking = false;
            } else if (action == MotionEvent.ACTION_MOVE && !longPressing && videoPrepared && durationMs > 0) {
                float dx = event.getX() - swipeStartX;
                float dy = event.getY() - swipeStartY;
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
                    float spanMs = Math.min(120_000f, Math.max(60_000f, durationMs * 0.25f));
                    int deltaMs = Math.round(((event.getX() - swipeStartX) / width) * spanMs);
                    swipeTargetPosMs = Math.max(0, Math.min(durationMs, swipeStartPosMs + deltaMs));
                    int diffSec = Math.round((swipeTargetPosMs - swipeStartPosMs) / 1000f);
                    String sign = diffSec >= 0 ? "+" : "";
                    gestureBadge.setText((diffSec >= 0 ? "⏩ " : "⏪ ") + sign + diffSec + "s   "
                        + BiliApi.formatMs(swipeTargetPosMs) + " / " + BiliApi.formatMs(durationMs));
                    gestureBadge.setVisibility(VISIBLE);
                    seekBar.setProgress(swipeTargetPosMs);
                    timeLabel.setText(BiliApi.formatMs(swipeTargetPosMs) + " / " + BiliApi.formatMs(durationMs));
                    return true;
                }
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
        engageBar.setBackgroundColor(0xff1a1a1a);
        engageBar.setGravity(Gravity.CENTER_VERTICAL);
        engageBar.setPadding(a.dp(6), a.dp(10), a.dp(6), a.dp(10));
        likeBtn = makeEngageItem("👍 0", v -> toggleLike());
        commentBtn = makeEngageItem("💬 0", v -> toggleComments());
        shareBtn = makeEngageItem("↗ 分享", v -> copyLink());
        favBtn = makeEngageItem("☆ 0", v -> openFavDialog());
        listenEngageBtn = makeEngageItem("🎧 听视频", v -> toggleAudioOnlyMode());
        engageBar.addView(likeBtn, new LayoutParams(0, -2, 1));
        engageBar.addView(commentBtn, new LayoutParams(0, -2, 1));
        engageBar.addView(shareBtn, new LayoutParams(0, -2, 1));
        engageBar.addView(favBtn, new LayoutParams(0, -2, 1));
        engageBar.addView(listenEngageBtn, new LayoutParams(0, -2, 1));
        leftPane.addView(engageBar, -1, -2);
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
        infoBody.addView(fullTitleView, -1, -2);

        LinearLayout metaRow = new LinearLayout(a);
        metaRow.setGravity(Gravity.CENTER_VERTICAL);
        metaRow.setPadding(0, a.dp(12), 0, a.dp(14));

        authorView = new TextView(a);
        authorView.setTextColor(0xffdddddd);
        authorView.setTextSize(14);
        authorView.setSingleLine();
        authorView.setEllipsize(TextUtils.TruncateAt.END);
        metaRow.addView(authorView, new LayoutParams(0, -2, 1));

        viewsView = new TextView(a);
        viewsView.setTextColor(0xff888888);
        viewsView.setTextSize(13);
        metaRow.addView(viewsView, -2, -2);
        infoBody.addView(metaRow, -1, -2);

        // Multi-part episodes card (hidden unless pages > 1)
        episodeBox = new LinearLayout(a);
        episodeBox.setOrientation(VERTICAL);
        episodeBox.setBackground(pill(0xff17181c, a.dp(10)));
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
        allEpBtn.setTextColor(PINK);
        LayoutParams aeLp = new LayoutParams(-2, -2);
        aeLp.leftMargin = a.dp(6);
        epHead.addView(allEpBtn, aeLp);
        episodeBox.addView(epHead, -1, -2);

        episodeScroll = new HorizontalScrollView(a);
        episodeScroll.setHorizontalScrollBarEnabled(false);
        episodeRow = new LinearLayout(a);
        episodeRow.setOrientation(HORIZONTAL);
        episodeScroll.addView(episodeRow);
        episodeBox.addView(episodeScroll, -1, -2);
        infoBody.addView(episodeBox, ebLp);

        descView = new TextView(a);
        descView.setTextColor(0xff999999);
        descView.setTextSize(13);
        descView.setLineSpacing(a.dp(3), 1.0f);
        descView.setTextIsSelectable(true);
        infoBody.addView(descView, -1, -2);

        // Collapsible top comments
        commentSection = new LinearLayout(a);
        commentSection.setOrientation(VERTICAL);
        commentSection.setBackground(pill(0xff17181c, a.dp(10)));
        LayoutParams csLp = new LayoutParams(-1, -2);
        csLp.topMargin = a.dp(18);

        commentHeader = new TextView(a);
        commentHeader.setText("精选评论  ▾");
        commentHeader.setTextColor(0xffcccccc);
        commentHeader.setTextSize(13);
        commentHeader.setPadding(a.dp(14), a.dp(12), a.dp(14), a.dp(12));
        commentHeader.setOnClickListener(v -> toggleComments());
        commentSection.addView(commentHeader, -1, -2);

        commentList = new LinearLayout(a);
        commentList.setOrientation(VERTICAL);
        commentList.setVisibility(GONE);
        commentSection.addView(commentList, -1, -2);
        infoBody.addView(commentSection, csLp);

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
        boolean wantSplit = !fullscreen && w > h && w >= app.dp(560);
        splitLandscape = wantSplit;

        if (fullscreen) {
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

    private TextView makeHeaderText(String text, int sp, OnClickListener click) {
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

    private TextView makeEngageItem(String text, OnClickListener click) {
        TextView t = new TextView(app);
        t.setText(text);
        t.setTextColor(0xffcccccc);
        t.setTextSize(13);
        t.setGravity(Gravity.CENTER);
        t.setPadding(app.dp(4), aDp(4), aDp(4), aDp(4));
        t.setOnClickListener(click);
        return t;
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
        controlsVisible = visible;
        controlsOverlay.setVisibility(visible ? VISIBLE : GONE);
        if (!visible) ui.removeCallbacks(hideControlsTask);
        FrameLayout.LayoutParams lp = (FrameLayout.LayoutParams) subtitleView.getLayoutParams();
        int targetMargin = app.dp(visible ? 74 : 12);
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
                JSONObject info = app.api.getVideoInfo(bvid);
                long vAid = info.optLong("aid");
                long vCid = info.optLong("cid");
                app.runOnUiThread(() -> {
                    if (released || token != generation) return;
                    aid = vAid;
                    currentCid = vCid;
                    bindVideoInfo(info);
                    loadStream(currentCid, 0, 0, false);
                    loadCidExtras(currentCid);
                });
                // Fetch like/fav status asynchronously so it NEVER delays video playback!
                new Thread(() -> {
                    boolean liked = app.api.hasLiked(bvid);
                    boolean fav = app.api.hasFavoured(vAid);
                    app.runOnUiThread(() -> {
                        if (released || aid != vAid) return;
                        isLiked = liked;
                        isFavoured = fav;
                        refreshEngageBar();
                    });
                }).start();
            } catch (Exception e) {
                final String msg = e.getMessage() != null ? e.getMessage() : "加载视频失败";
                app.runOnUiThread(() -> {
                    if (released || token != generation) return;
                    spinner.setVisibility(GONE);
                    showError(msg + "，点击重试");
                });
            }
        }).start();
    }

    private void bindVideoInfo(JSONObject info) {
        String title = info.optString("title", bvid);
        currentTitle = title;
        topTitle.setText(title);
        fullTitleView.setText(title);
        audioTitleView.setText(title);

        JSONObject owner = info.optJSONObject("owner");
        String uname = owner != null ? owner.optString("name", "未知 UP 主") : "未知 UP 主";
        currentAuthor = uname;
        authorView.setText("● " + uname);

        currentCoverUrl = info.optString("pic", "");
        if (!currentCoverUrl.isEmpty()) {
            coverLoader.load(currentCoverUrl, bmp -> app.runOnUiThread(() -> {
                if (!released) audioCoverView.setImageBitmap(bmp);
            }));
        }

        JSONObject stat = info.optJSONObject("stat");
        long views = stat != null ? stat.optLong("view", 0) : 0;
        likeCount = stat != null ? stat.optLong("like", 0) : 0;
        replyCount = stat != null ? stat.optLong("reply", 0) : 0;
        shareCount = stat != null ? stat.optLong("share", 0) : 0;
        favCount = stat != null ? stat.optLong("favorite", 0) : 0;

        viewsView.setText("▷ " + BiliApi.formatCount(views));
        refreshEngageBar();

        String desc = info.optString("desc", "").trim();
        descView.setText(desc.isEmpty() ? "暂无简介" : desc);
        commentHeader.setText("精选评论 (" + BiliApi.formatCount(replyCount) + ")  ▾");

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
                episodes.add(new EpisodeItem(i, pCid, part, dur));
                if (pCid == currentCid) currentEpisodeIndex = i;
            }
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
                    durTxt.setTextColor(0xff777777);
                    topLine.addView(durTxt, -2, -2);
                }
                card.addView(topLine, -1, -2);

                TextView name = new TextView(app);
                name.setText(ep.part);
                name.setTextSize(12);
                name.setMaxLines(2);
                name.setEllipsize(TextUtils.TruncateAt.END);
                name.setPadding(0, aDp(4), 0, 0);
                name.setTag("pname");
                card.addView(name, -1, -2);

                LayoutParams clp = new LayoutParams(aDp(148), -2);
                clp.rightMargin = aDp(8);
                episodeRow.addView(card, clp);
            }
            paintEpisodeCards();
        } else {
            episodeBox.setVisibility(GONE);
            episodeBarBtn.setVisibility(GONE);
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

    private void switchEpisodeByIndex(int idx) {
        if (idx < 0 || idx >= episodes.size()) return;
        EpisodeItem ep = episodes.get(idx);
        if (ep.cid == currentCid && idx == currentEpisodeIndex) return;
        currentEpisodeIndex = idx;
        currentCid = ep.cid;
        paintEpisodeCards();
        loadStream(currentCid, currentQn, 0, false);
        loadCidExtras(currentCid);
        Toast.makeText(app, "切换至 P" + (idx + 1) + " · " + ep.part, Toast.LENGTH_SHORT).show();
    }

    private void paintEpisodeCards() {
        int total = episodes.size();
        episodeHeaderTitle.setText("选集 · 第 " + (currentEpisodeIndex + 1) + " / " + total + " 集");
        episodeBarBtn.setText("选集 " + (currentEpisodeIndex + 1) + "/" + total);
        prevEpBtn.setAlpha(currentEpisodeIndex > 0 ? 1.0f : 0.35f);
        nextEpBtn.setAlpha(currentEpisodeIndex < total - 1 ? 1.0f : 0.35f);
        for (int i = 0; i < episodeRow.getChildCount(); i++) {
            LinearLayout card = (LinearLayout) episodeRow.getChildAt(i);
            boolean active = i == currentEpisodeIndex;
            GradientDrawable bg = pill(active ? 0x26FB7299 : 0xff22242a, aDp(8));
            if (active) bg.setStroke(aDp(1), PINK);
            card.setBackground(bg);
            TextView pTag = card.findViewWithTag("ptag");
            TextView pName = card.findViewWithTag("pname");
            if (pTag != null) pTag.setTextColor(active ? PINK : 0xff999999);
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

    private void showAllEpisodesDialog() {
        if (episodes.size() <= 1) return;
        String[] labels = new String[episodes.size()];
        for (int i = 0; i < episodes.size(); i++) {
            EpisodeItem ep = episodes.get(i);
            String dur = ep.durationSec > 0 ? "  (" + Covers.duration(ep.durationSec) + ")" : "";
            labels[i] = "P" + (i + 1) + "  " + ep.part + dur;
        }
        AlertDialog dialog = new AlertDialog.Builder(app)
            .setTitle("全部选集（共 " + episodes.size() + " 集）")
            .setSingleChoiceItems(labels, currentEpisodeIndex, (d, which) -> {
                d.dismiss();
                switchEpisodeByIndex(which);
            })
            .setNegativeButton("关闭", null)
            .create();
        dialog.show();
        ListView lv = dialog.getListView();
        if (lv != null) {
            lv.post(() -> lv.setSelection(Math.max(0, currentEpisodeIndex - 2)));
        }
    }

    private void refreshEngageBar() {
        likeBtn.setText("👍 " + BiliApi.formatCount(likeCount));
        likeBtn.setTextColor(isLiked ? PINK : 0xffcccccc);
        commentBtn.setText("💬 " + BiliApi.formatCount(replyCount));
        shareBtn.setText(shareCount > 0 ? "↗ " + BiliApi.formatCount(shareCount) : "↗ 分享");
        favBtn.setText((isFavoured ? "★ " : "☆ ") + BiliApi.formatCount(favCount));
        favBtn.setTextColor(isFavoured ? PINK : 0xffcccccc);
    }

    private void loadStream(long cid, int targetQn, int seekToMs, boolean forceMp4) {
        final int token = ++generation;
        spinner.setVisibility(VISIBLE);
        errorOverlay.setVisibility(GONE);
        new Thread(() -> {
            try {
                BiliApi.StreamBundle bundle = null;
                List<BiliApi.QualityOption> qList = new ArrayList<>();
                JSONObject dashInfo = null;

                if (!forceMp4) {
                    try {
                        dashInfo = app.api.getPlayUrlDash(bvid, cid, targetQn > 0 ? targetQn : 120);
                        qList = BiliApi.extractQualities(dashInfo);
                        int pickQn = targetQn > 0 ? targetQn : BiliApi.pickDefaultQuality(qList);
                        bundle = BiliApi.selectStreams(dashInfo, pickQn);
                    } catch (Exception ignored) {}
                }

                if (bundle == null) {
                    JSONObject mp4Info = app.api.getPlayUrlMp4(bvid, cid, targetQn > 0 ? targetQn : 64);
                    bundle = BiliApi.selectStreams(mp4Info, targetQn > 0 ? targetQn : 64);
                }

                if (bundle == null) throw new Exception("未获取到可播放的视频流");

                final BiliApi.StreamBundle finalBundle = bundle;
                final List<BiliApi.QualityOption> finalQs = qList;
                final JSONObject finalDash = dashInfo;
                app.runOnUiThread(() -> {
                    if (released || token != generation) return;
                    if (!finalQs.isEmpty()) {
                        qualities = finalQs;
                        lastDashPlayInfo = finalDash;
                    }
                    currentQn = finalBundle.qn;
                    qualityBtn.setText(BiliApi.qualityName(currentQn));
                    startPlayers(finalBundle, seekToMs, !forceMp4 && finalBundle.isDash);
                });
            } catch (Exception e) {
                final String msg = e.getMessage() != null ? e.getMessage() : "获取播放地址失败";
                app.runOnUiThread(() -> {
                    if (released || token != generation) return;
                    spinner.setVisibility(GONE);
                    showError(msg + "，点击重试");
                });
            }
        }).start();
    }

    private void showError(String msg) {
        errorOverlay.setText(msg);
        errorOverlay.setVisibility(VISIBLE);
    }

    // ---------- MediaPlayer Management ----------

    private void releasePlayers() {
        videoPrepared = false;
        audioPrepared = false;
        videoBuffering = false;
        audioBuffering = false;
        if (videoPlayer != null) {
            try { videoPlayer.stop(); } catch (Exception ignored) {}
            try { videoPlayer.release(); } catch (Exception ignored) {}
            videoPlayer = null;
        }
        if (audioPlayer != null) {
            try { audioPlayer.stop(); } catch (Exception ignored) {}
            try { audioPlayer.release(); } catch (Exception ignored) {}
            audioPlayer = null;
        }
    }

    private void startPlayers(BiliApi.StreamBundle bundle, int seekToMs, boolean allowMp4Fallback) {
        releasePlayers();
        final int token = generation;
        userWantsPlay = true;
        spinner.setVisibility(VISIBLE);
        Map<String, String> headers = app.api.mediaHeaders();
        AudioAttributes attrs = new AudioAttributes.Builder()
            .setUsage(AudioAttributes.USAGE_MEDIA)
            .setContentType(AudioAttributes.CONTENT_TYPE_MOVIE)
            .build();

        try {
            boolean skipVideoForListen = audioOnlyMode && bundle.isDash && bundle.audioUrl != null;
            if (!skipVideoForListen) {
                final MediaPlayer vp = new MediaPlayer();
                videoPlayer = vp;
                vp.setAudioAttributes(attrs);
                if (!audioOnlyMode && surface != null) vp.setSurface(surface);
                vp.setDataSource(app, Uri.parse(bundle.videoUrl), headers);
                vp.setOnVideoSizeChangedListener((mp, w, h) -> {
                    if (w > 0 && h > 0) {
                        videoWidth = w;
                        videoHeight = h;
                        fitTexture();
                    }
                });
                vp.setOnBufferingUpdateListener((mp, percent) -> {
                    if (durationMs > 0) {
                        seekBar.setSecondaryProgress(durationMs * percent / 100);
                    }
                });
                vp.setOnInfoListener((mp, what, extra) -> {
                    if (what == MediaPlayer.MEDIA_INFO_BUFFERING_START) {
                        videoBuffering = true;
                        onBufferingChanged();
                    } else if (what == MediaPlayer.MEDIA_INFO_BUFFERING_END) {
                        videoBuffering = false;
                        onBufferingChanged();
                    }
                    return false;
                });
                vp.setOnPreparedListener(mp -> {
                    if (released || token != generation) return;
                    videoPrepared = true;
                    maybeStartBoth(seekToMs);
                });
                vp.setOnCompletionListener(mp -> onPlaybackCompleted(token));
                vp.setOnErrorListener((mp, what, extra) -> {
                    if (released || token != generation) return true;
                    if (allowMp4Fallback) {
                        loadStream(currentCid, currentQn, seekToMs, true);
                    } else {
                        spinner.setVisibility(GONE);
                        showError("播放出错 (" + what + ")，点击重试");
                    }
                    return true;
                });
                vp.prepareAsync();
            } else {
                videoPrepared = true;
            }

            if (bundle.isDash && bundle.audioUrl != null) {
                final MediaPlayer ap = new MediaPlayer();
                audioPlayer = ap;
                ap.setAudioAttributes(attrs);
                ap.setDataSource(app, Uri.parse(bundle.audioUrl), headers);
                ap.setOnInfoListener((mp, what, extra) -> {
                    if (what == MediaPlayer.MEDIA_INFO_BUFFERING_START) {
                        audioBuffering = true;
                        onBufferingChanged();
                    } else if (what == MediaPlayer.MEDIA_INFO_BUFFERING_END) {
                        audioBuffering = false;
                        onBufferingChanged();
                    }
                    return false;
                });
                ap.setOnPreparedListener(mp -> {
                    if (released || token != generation) return;
                    audioPrepared = true;
                    maybeStartBoth(seekToMs);
                });
                if (skipVideoForListen) {
                    ap.setOnCompletionListener(mp -> onPlaybackCompleted(token));
                    ap.setOnBufferingUpdateListener((mp, percent) -> {
                        if (durationMs > 0) seekBar.setSecondaryProgress(durationMs * percent / 100);
                    });
                }
                ap.setOnErrorListener((mp, what, extra) -> {
                    if (released || token != generation) return true;
                    if (allowMp4Fallback) {
                        loadStream(currentCid, currentQn, seekToMs, true);
                    }
                    return true;
                });
                ap.prepareAsync();
            } else {
                audioPrepared = true;
            }
        } catch (Exception e) {
            if (allowMp4Fallback) {
                loadStream(currentCid, currentQn, seekToMs, true);
            } else {
                spinner.setVisibility(GONE);
                showError("无法初始化播放器，点击重试");
            }
        }
    }

    private void onPlaybackCompleted(int token) {
        if (released || token != generation) return;
        if (audioPlayer != null) {
            try { audioPlayer.pause(); } catch (Exception ignored) {}
        }
        if (currentEpisodeIndex + 1 < episodes.size()) {
            switchEpisodeByIndex(currentEpisodeIndex + 1);
            return;
        }
        userWantsPlay = false;
        updatePlayStateUi(false);
        setControlsVisible(true);
    }

    private void maybeStartBoth(int seekToMs) {
        if (!videoPrepared || !audioPrepared) return;
        MediaPlayer primary = videoPlayer != null ? videoPlayer : audioPlayer;
        if (primary == null) return;
        spinner.setVisibility(GONE);
        durationMs = Math.max(0, primary.getDuration());
        seekBar.setMax(Math.max(1, durationMs));
        if (seekToMs > 1000 && seekToMs < durationMs - 1000) {
            if (videoPlayer != null) {
                try { videoPlayer.seekTo(seekToMs); } catch (Exception ignored) {}
            }
            if (audioPlayer != null) {
                try { audioPlayer.seekTo(seekToMs); } catch (Exception ignored) {}
            }
        }
        applySpeed(playbackSpeed);
        if (userWantsPlay) {
            if (videoPlayer != null) {
                try { videoPlayer.start(); } catch (Exception ignored) {}
            }
            if (audioPlayer != null) {
                try { audioPlayer.start(); } catch (Exception ignored) {}
            }
            updatePlayStateUi(true);
            scheduleHideControls();
        }
    }

    private void onBufferingChanged() {
        if (!videoPrepared || !audioPrepared) return;
        boolean anyBuffering = videoBuffering || audioBuffering;
        spinner.setVisibility(anyBuffering ? VISIBLE : GONE);
        if (anyBuffering) {
            if (videoPlayer != null && videoPlayer.isPlaying()) {
                try { videoPlayer.pause(); } catch (Exception ignored) {}
            }
            if (audioPlayer != null && audioPlayer.isPlaying()) {
                try { audioPlayer.pause(); } catch (Exception ignored) {}
            }
        } else if (userWantsPlay) {
            // Only hard-seek on major drift (> 2.5s); small drift is smoothed by rate micro-sync!
            if (videoPlayer != null && audioPlayer != null) {
                try {
                    int aPos = audioPlayer.getCurrentPosition();
                    if (Math.abs(videoPlayer.getCurrentPosition() - aPos) > 2500) {
                        videoPlayer.seekTo(aPos);
                    }
                } catch (Exception ignored) {}
            }
            if (videoPlayer != null) {
                try { videoPlayer.start(); } catch (Exception ignored) {}
            }
            if (audioPlayer != null) {
                try { audioPlayer.start(); } catch (Exception ignored) {}
            }
        }
    }

    private boolean isPlaying() {
        try {
            if (audioPlayer != null && audioPrepared && audioPlayer.isPlaying()) return true;
            if (videoPlayer != null && videoPrepared && videoPlayer.isPlaying()) return true;
        } catch (Exception ignored) {}
        return false;
    }

    private int getCurrentPosMs() {
        try {
            if (audioPlayer != null && audioPrepared) return audioPlayer.getCurrentPosition();
            if (videoPlayer != null && videoPrepared) return videoPlayer.getCurrentPosition();
        } catch (Exception ignored) {}
        return 0;
    }

    private void updatePlayStateUi(boolean playing) {
        playPauseBtn.setText(playing ? "❚❚" : "▶");
        audioPlayBtn.setText(playing ? "❚❚ 暂停" : "▶ 播放");
        if (audioOnlyMode) {
            AudioService.startOrUpdate(app, currentTitle, currentAuthor, playing);
        }
    }

    private void togglePlayPause() {
        if (!videoPrepared || !audioPrepared || (videoPlayer == null && audioPlayer == null)) return;
        if (isPlaying()) {
            userWantsPlay = false;
            if (videoPlayer != null) {
                try { videoPlayer.pause(); } catch (Exception ignored) {}
            }
            if (audioPlayer != null) {
                try { audioPlayer.pause(); } catch (Exception ignored) {}
            }
            updatePlayStateUi(false);
            ui.removeCallbacks(hideControlsTask);
        } else {
            userWantsPlay = true;
            if (videoPlayer != null) {
                try { videoPlayer.start(); } catch (Exception ignored) {}
            }
            if (audioPlayer != null) {
                try { audioPlayer.start(); } catch (Exception ignored) {}
            }
            updatePlayStateUi(true);
            scheduleHideControls();
        }
    }

    private void seekTo(int ms) {
        if (!videoPrepared && !audioPrepared) return;
        if (videoPlayer != null && videoPrepared) {
            try { videoPlayer.seekTo(ms); } catch (Exception ignored) {}
        }
        if (audioPlayer != null && audioPrepared) {
            try { audioPlayer.seekTo(ms); } catch (Exception ignored) {}
        }
        danmakuView.seekTo(ms);
        updateSubtitleAt(ms);
    }

    private float getLongPressSpeed() {
        float s = prefs.getFloat(PREF_LONG_PRESS_SPEED, 3.0f);
        return (s == 2.0f || s == 3.0f) ? s : 3.0f;
    }

    private void setLongPressSpeed(float speed) {
        prefs.edit().putFloat(PREF_LONG_PRESS_SPEED, speed).apply();
    }

    private static String formatSpeed(float s) {
        if (s == (int) s) return ((int) s) + ".0x";
        return s + "x";
    }

    private void applySpeed(float speed) {
        applySpeed(speed, true);
    }

    private void applySpeed(float speed, boolean updateButton) {
        playbackSpeed = speed;
        activeVideoRate = speed;
        if (updateButton) speedBtn.setText(formatSpeed(speed));
        boolean failed = false;
        if (videoPlayer != null && videoPrepared) {
            try {
                boolean playing = videoPlayer.isPlaying();
                PlaybackParams p = videoPlayer.getPlaybackParams();
                p.setSpeed(speed);
                videoPlayer.setPlaybackParams(p);
                if (!playing && !userWantsPlay) videoPlayer.pause();
            } catch (Exception e) {
                failed = true;
            }
        }
        if (audioPlayer != null && audioPrepared) {
            try {
                boolean playing = audioPlayer.isPlaying();
                PlaybackParams p = audioPlayer.getPlaybackParams();
                p.setSpeed(speed);
                audioPlayer.setPlaybackParams(p);
                if (!playing && !userWantsPlay) audioPlayer.pause();
            } catch (Exception e) {
                failed = true;
            }
        }
        if (failed && speed > 2.0f) {
            Toast.makeText(app, "当前设备解码器可能不支持 " + formatSpeed(speed), Toast.LENGTH_SHORT).show();
        }
    }

    private void setVideoMicroRate(float targetRate) {
        if (videoPlayer == null || !videoPrepared) return;
        if (Math.abs(targetRate - activeVideoRate) < 0.005f) return;
        try {
            PlaybackParams p = videoPlayer.getPlaybackParams();
            p.setSpeed(targetRate);
            videoPlayer.setPlaybackParams(p);
            activeVideoRate = targetRate;
        } catch (Exception ignored) {}
    }

    private void updateProgressAndSync() {
        if (!videoPrepared || !audioPrepared || (videoPlayer == null && audioPlayer == null) || userSeeking) return;
        try {
            int pos = audioPlayer != null ? audioPlayer.getCurrentPosition() : videoPlayer.getCurrentPosition();
            if (durationMs > 0) {
                seekBar.setProgress(pos);
                timeLabel.setText(BiliApi.formatMs(pos) + " / " + BiliApi.formatMs(durationMs));
            }
            boolean playingNow = isPlaying();
            if (!audioOnlyMode) {
                danmakuView.syncPlayback(pos, playingNow, playbackSpeed);
                updateSubtitleAt(pos);
            }
            // Smooth rate micro-sync instead of destructive seekTo() loops!
            if (videoPlayer != null && audioPlayer != null && playingNow && videoPlayer.isPlaying() && audioPlayer.isPlaying()) {
                int drift = videoPlayer.getCurrentPosition() - pos;
                if (Math.abs(drift) > 2500) {
                    videoPlayer.seekTo(pos);
                    setVideoMicroRate(playbackSpeed);
                } else if (drift > 180) {
                    setVideoMicroRate(Math.max(0.5f, playbackSpeed * 0.94f));
                } else if (drift < -180) {
                    setVideoMicroRate(playbackSpeed * 1.06f);
                } else if (Math.abs(drift) < 80) {
                    setVideoMicroRate(playbackSpeed);
                }
            }
        } catch (Exception ignored) {}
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
        if (fullscreen) setFullscreen(false);
        audioOnlyMode = true;
        textureView.setVisibility(INVISIBLE);
        danmakuView.setVisibility(GONE);
        subtitleView.setVisibility(GONE);
        audioOnlyOverlay.setVisibility(VISIBLE);
        listenTopBtn.setText("📺 看视频");
        listenTopBtn.setTextColor(PINK);
        listenEngageBtn.setText("📺 看视频");
        listenEngageBtn.setTextColor(PINK);

        if (audioPlayer != null && audioPrepared) {
            // Release video decoder completely to save data/battery while audio keeps playing seamlessly!
            if (videoPlayer != null) {
                try { videoPlayer.stop(); } catch (Exception ignored) {}
                try { videoPlayer.release(); } catch (Exception ignored) {}
                videoPlayer = null;
                videoPrepared = true;
            }
            audioPlayer.setOnCompletionListener(mp -> onPlaybackCompleted(generation));
        } else if (videoPlayer != null) {
            // Muxed MP4 fallback: detach surface so video rendering stops while audio keeps playing
            try { videoPlayer.setSurface(null); } catch (Exception ignored) {}
        }

        AudioService.callback = new AudioService.Callback() {
            @Override public void onToggleFromNotification() {
                app.runOnUiThread(() -> { if (!released) togglePlayPause(); });
            }
            @Override public void onStopFromNotification() {
                app.runOnUiThread(() -> {
                    if (!released) {
                        if (isPlaying()) togglePlayPause();
                        exitAudioOnlyMode();
                    }
                });
            }
        };
        AudioService.startOrUpdate(app, currentTitle, currentAuthor, isPlaying());
        updatePlayStateUi(isPlaying());
        Toast.makeText(app, "已进入听视频模式，息屏或切后台可继续播放", Toast.LENGTH_SHORT).show();
    }

    private void exitAudioOnlyMode() {
        if (!audioOnlyMode) return;
        audioOnlyMode = false;
        AudioService.callback = null;
        AudioService.stop(app);

        audioOnlyOverlay.setVisibility(GONE);
        textureView.setVisibility(VISIBLE);
        danmakuView.setVisibility(VISIBLE);
        listenTopBtn.setText("🎧 听视频");
        listenTopBtn.setTextColor(0xeeffffff);
        listenEngageBtn.setText("🎧 听视频");
        listenEngageBtn.setTextColor(0xffcccccc);

        int pos = getCurrentPosMs();
        if (videoPlayer == null && currentCid > 0) {
            // Reload video+audio DASH stream seamlessly at current audio position
            if (lastDashPlayInfo != null) {
                BiliApi.StreamBundle b = BiliApi.selectStreams(lastDashPlayInfo, currentQn > 0 ? currentQn : 80);
                if (b != null) {
                    startPlayers(b, pos, true);
                    return;
                }
            }
            loadStream(currentCid, currentQn, pos, false);
        } else if (videoPlayer != null && surface != null) {
            try { videoPlayer.setSurface(surface); } catch (Exception ignored) {}
        }
    }

    // ---------- Subtitles & Danmaku ----------

    private void loadCidExtras(final long cid) {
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
                subtitleTracks = tracks;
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
        danmakuToggleBtn.setTextColor(on ? PINK : 0xbbffffff);
        GradientDrawable bg = pill(on ? 0x33FB7299 : 0x66000000, app.dp(10));
        bg.setStroke(app.dp(1), on ? PINK : 0x55ffffff);
        danmakuToggleBtn.setBackground(bg);
    }

    private void refreshSubtitlePill() {
        boolean active = activeSubtitleTrack != null;
        subtitleBtn.setText(active ? "字幕:开" : "字幕");
        subtitleBtn.setTextColor(active ? PINK : (subtitleTracks.isEmpty() ? 0x88ffffff : 0xffffffff));
        GradientDrawable bg = pill(active ? 0x33FB7299 : 0x66000000, app.dp(10));
        bg.setStroke(app.dp(1), active ? PINK : 0x55ffffff);
        subtitleBtn.setBackground(bg);
    }

    private void updateSubtitleAt(int posMs) {
        if (activeSubtitleTrack == null || subtitleCues.isEmpty()) {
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

    private void showSubtitleDialog() {
        if (subtitleTracks.isEmpty()) {
            String hint = app.api.isLoggedIn()
                ? "当前视频暂无可用字幕"
                : "当前视频暂无公开字幕（登录后可加载 B 站 AI 字幕）";
            Toast.makeText(app, hint, Toast.LENGTH_SHORT).show();
            return;
        }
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
        new AlertDialog.Builder(app)
            .setTitle("选择字幕")
            .setSingleChoiceItems(labels, checked, (d, which) -> {
                d.dismiss();
                if (which == 0) {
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
                Toast.makeText(app, "字幕字号已设为：" + SUBTITLE_SIZE_NAMES[subtitleSizeIdx], Toast.LENGTH_SHORT).show();
            })
            .show();
    }

    private void selectSubtitleTrack(final BiliApi.SubtitleTrack track) {
        final long cid = currentCid;
        activeSubtitleTrack = track;
        subtitleCues = Collections.emptyList();
        refreshSubtitlePill();
        Toast.makeText(app, "正在加载字幕：" + track.lanDoc, Toast.LENGTH_SHORT).show();
        new Thread(() -> {
            List<BiliApi.SubtitleCue> cues = app.api.getSubtitleCues(track.url);
            app.runOnUiThread(() -> {
                if (released || cid != currentCid || activeSubtitleTrack != track) return;
                subtitleCues = cues;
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

        new AlertDialog.Builder(app)
            .setTitle("弹幕设置")
            .setView(sv)
            .setPositiveButton("完成", null)
            .show();
    }

    private void paintAreaBtns(TextView[] btns, int selected) {
        for (int i = 0; i < btns.length; i++) {
            boolean act = i == selected;
            btns[i].setBackground(pill(act ? PINK : 0x22888888, aDp(8)));
            btns[i].setTextColor(act ? 0xffffffff : 0xff666666);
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
        new AlertDialog.Builder(app)
            .setTitle("选择清晰度")
            .setSingleChoiceItems(labels, checked, (d, which) -> {
                d.dismiss();
                int nextQn = qualities.get(which).qn;
                if (nextQn != currentQn) {
                    int pos = getCurrentPosMs();
                    currentQn = nextQn;
                    qualityBtn.setText(BiliApi.qualityName(nextQn));
                    if (lastDashPlayInfo != null) {
                        BiliApi.StreamBundle b = BiliApi.selectStreams(lastDashPlayInfo, nextQn);
                        if (b != null) {
                            startPlayers(b, pos, true);
                            return;
                        }
                    }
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
        new AlertDialog.Builder(app)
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
        fullBtn.setText(enable ? "✕" : "⛶");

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
        final boolean target = !isLiked;
        new Thread(() -> {
            try {
                app.api.likeVideo(aid, target);
                app.runOnUiThread(() -> {
                    if (released) return;
                    isLiked = target;
                    likeCount = Math.max(0, likeCount + (target ? 1 : -1));
                    refreshEngageBar();
                    Toast.makeText(app, target ? "已点赞" : "已取消点赞", Toast.LENGTH_SHORT).show();
                });
            } catch (Exception e) {
                app.runOnUiThread(() -> Toast.makeText(app, "操作失败：" + e.getMessage(), Toast.LENGTH_SHORT).show());
            }
        }).start();
    }

    private void copyLink() {
        ClipboardManager cm = (ClipboardManager) app.getSystemService(Context.CLIPBOARD_SERVICE);
        if (cm != null) {
            cm.setPrimaryClip(ClipData.newPlainText("bili", "https://www.bilibili.com/video/" + bvid));
            Toast.makeText(app, "视频链接已复制", Toast.LENGTH_SHORT).show();
        }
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
                    new AlertDialog.Builder(app)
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

    private void toggleComments() {
        commentsExpanded = !commentsExpanded;
        commentHeader.setText("精选评论 (" + BiliApi.formatCount(replyCount) + ")  " + (commentsExpanded ? "▴" : "▾"));
        commentList.setVisibility(commentsExpanded ? VISIBLE : GONE);
        if (commentsExpanded && !commentsLoaded && aid > 0) {
            commentsLoaded = true;
            commentList.removeAllViews();
            TextView loading = new TextView(app);
            loading.setText("正在加载精选评论…");
            loading.setTextColor(0xff888888);
            loading.setTextSize(12);
            loading.setPadding(aDp(14), aDp(10), aDp(14), aDp(12));
            commentList.addView(loading);
            new Thread(() -> {
                List<BiliApi.CommentItem> list = app.api.getTopComments(aid);
                app.runOnUiThread(() -> {
                    if (released) return;
                    commentList.removeAllViews();
                    if (list.isEmpty()) {
                        TextView empty = new TextView(app);
                        empty.setText("暂无热门评论");
                        empty.setTextColor(0xff777777);
                        empty.setTextSize(12);
                        empty.setPadding(aDp(14), aDp(10), aDp(14), aDp(12));
                        commentList.addView(empty);
                        return;
                    }
                    for (BiliApi.CommentItem c : list) {
                        LinearLayout item = new LinearLayout(app);
                        item.setOrientation(VERTICAL);
                        item.setPadding(aDp(14), aDp(10), aDp(14), aDp(10));

                        TextView name = new TextView(app);
                        name.setText((c.pinned ? "[置顶] " : "") + c.uname + "   👍 " + BiliApi.formatCount(c.likes));
                        name.setTextColor(c.pinned ? PINK : 0xffaaaaaa);
                        name.setTextSize(12);
                        item.addView(name);

                        TextView body = new TextView(app);
                        body.setText(c.content);
                        body.setTextColor(0xffeeeeee);
                        body.setTextSize(13);
                        body.setPadding(0, aDp(4), 0, 0);
                        item.addView(body);

                        View div = new View(app);
                        div.setBackgroundColor(0x18ffffff);
                        commentList.addView(div, -1, 1);
                        commentList.addView(item, -1, -2);
                    }
                });
            }).start();
        }
    }

    // ---------- Lifecycle ----------

    void onHostPause() {
        if (!audioOnlyMode && isPlaying()) {
            togglePlayPause();
        }
    }

    boolean handleBack() {
        if (fullscreen) {
            setFullscreen(false);
            return true;
        }
        return false;
    }

    void release() {
        released = true;
        generation++;
        ui.removeCallbacks(tickTask);
        ui.removeCallbacks(hideControlsTask);
        coverLoader.close();
        if (audioOnlyMode) {
            audioOnlyMode = false;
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

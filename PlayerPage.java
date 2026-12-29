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

    final Main app;
    final String bvid;
    final Handler ui = new Handler(Looper.getMainLooper());

    // Layout views
    final LinearLayout headerBar;
    final TextView headerTitle;
    final FrameLayout videoBox;
    final TextureView textureView;
    final ProgressBar spinner;
    final FrameLayout controlsOverlay;
    final TextView centerPlayBtn;
    final TextView timeLabel;
    final SeekBar seekBar;
    final TextView qualityBtn;
    final TextView speedBtn;
    final TextView fullBtn;
    final TextView errorOverlay;
    final TextView longPressBadge;
    final SharedPreferences prefs;

    final LinearLayout engageBar;
    final TextView likeBtn, commentBtn, shareBtn, favBtn;
    final ScrollView infoScroll;
    final LinearLayout infoBody;
    final TextView fullTitleView, authorView, viewsView, descView;
    final HorizontalScrollView episodeScroll;
    final LinearLayout episodeRow;
    final LinearLayout commentSection;
    final TextView commentHeader;
    final LinearLayout commentList;

    // Video metadata
    long aid;
    long currentCid;
    int currentQn;
    float playbackSpeed = 1.0f;
    boolean isLiked;
    boolean isFavoured;
    long likeCount;
    long favCount;
    long replyCount;
    long shareCount;
    List<BiliApi.QualityOption> qualities = new ArrayList<>();
    JSONObject lastDashPlayInfo;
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
            ui.postDelayed(this, 400);
        }
    };

    PlayerPage(Main a, String bvid, String initialTitle) {
        super(a);
        this.app = a;
        this.bvid = bvid;
        this.prefs = a.getApplicationContext().getSharedPreferences("jingli_prefs", Context.MODE_PRIVATE);
        setOrientation(VERTICAL);
        setBackgroundColor(0xff0d0d0d);

        // --- Header ---
        headerBar = new LinearLayout(a);
        headerBar.setGravity(Gravity.CENTER_VERTICAL);
        headerBar.setBackgroundColor(0xff000000);
        headerBar.setPadding(a.dp(4), 0, a.dp(8), 0);

        TextView back = makeHeaderText("←", 20, v -> app.closePlayer());
        headerBar.addView(back, a.dp(48), a.dp(48));

        headerTitle = new TextView(a);
        headerTitle.setText(initialTitle == null || initialTitle.isEmpty() ? bvid : initialTitle);
        headerTitle.setTextColor(0xffffffff);
        headerTitle.setTextSize(16);
        headerTitle.setSingleLine();
        headerTitle.setEllipsize(TextUtils.TruncateAt.END);
        headerBar.addView(headerTitle, new LayoutParams(0, -2, 1));

        TextView extBtn = makeHeaderText("浏览器", 13, v -> {
            try {
                a.startActivity(new Intent(Intent.ACTION_VIEW, Uri.parse("https://www.bilibili.com/video/" + bvid)));
            } catch (Exception ex) {
                Toast.makeText(a, "未找到浏览器", Toast.LENGTH_SHORT).show();
            }
        });
        extBtn.setTextColor(0xffaaaaaa);
        headerBar.addView(extBtn, a.dp(60), a.dp(48));
        addView(headerBar, -1, a.dp(48));

        // --- Video Box ---
        videoBox = new FrameLayout(a) {
            @Override
            protected void onMeasure(int w, int h) {
                if (fullscreen) {
                    super.onMeasure(w, h);
                } else {
                    int width = MeasureSpec.getSize(w);
                    int height = width * 9 / 16;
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

        // --- Controls Overlay ---
        controlsOverlay = new FrameLayout(a);
        controlsOverlay.setBackgroundColor(0x33000000);

        centerPlayBtn = new TextView(a);
        centerPlayBtn.setText("❚❚");
        centerPlayBtn.setTextColor(0xffffffff);
        centerPlayBtn.setTextSize(26);
        centerPlayBtn.setGravity(Gravity.CENTER);
        centerPlayBtn.setBackground(pill(0x70000000, a.dp(28)));
        centerPlayBtn.setOnClickListener(v -> togglePlayPause());
        controlsOverlay.addView(centerPlayBtn, new FrameLayout.LayoutParams(a.dp(56), a.dp(56), Gravity.CENTER));

        LinearLayout bottomBar = new LinearLayout(a);
        bottomBar.setOrientation(VERTICAL);
        bottomBar.setPadding(a.dp(10), a.dp(6), a.dp(10), a.dp(6));
        bottomBar.setBackgroundColor(0x99000000);

        LinearLayout row1 = new LinearLayout(a);
        row1.setGravity(Gravity.CENTER_VERTICAL);
        timeLabel = new TextView(a);
        timeLabel.setText("00:00 / 00:00");
        timeLabel.setTextColor(0xddffffff);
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
        sbLp.leftMargin = a.dp(6);
        row1.addView(seekBar, sbLp);
        bottomBar.addView(row1, -1, -2);

        LinearLayout row2 = new LinearLayout(a);
        row2.setGravity(Gravity.CENTER_VERTICAL);
        row2.setPadding(0, a.dp(4), 0, 0);

        View spacer = new View(a);
        row2.addView(spacer, new LayoutParams(0, 1, 1));

        qualityBtn = makeControlPill("自动", v -> showQualityDialog());
        row2.addView(qualityBtn, -2, -2);

        speedBtn = makeControlPill("1.0x 倍速", v -> showSpeedDialog());
        LayoutParams spLp = new LayoutParams(-2, -2);
        spLp.leftMargin = a.dp(8);
        row2.addView(speedBtn, spLp);

        fullBtn = new TextView(a);
        fullBtn.setText("⛶");
        fullBtn.setTextColor(0xffffffff);
        fullBtn.setTextSize(18);
        fullBtn.setGravity(Gravity.CENTER);
        fullBtn.setPadding(a.dp(12), a.dp(2), a.dp(4), a.dp(2));
        fullBtn.setOnClickListener(v -> toggleFullscreen());
        row2.addView(fullBtn, -2, -2);

        bottomBar.addView(row2, -1, -2);
        controlsOverlay.addView(bottomBar, new FrameLayout.LayoutParams(-1, -2, Gravity.BOTTOM));

        videoBox.addView(controlsOverlay, new FrameLayout.LayoutParams(-1, -1));

        longPressBadge = new TextView(a);
        longPressBadge.setTextColor(0xffffffff);
        longPressBadge.setTextSize(13);
        longPressBadge.setPadding(a.dp(14), a.dp(6), a.dp(14), a.dp(6));
        longPressBadge.setBackground(pill(0xb0000000, a.dp(16)));
        longPressBadge.setVisibility(GONE);
        FrameLayout.LayoutParams badgeLp = new FrameLayout.LayoutParams(-2, -2, Gravity.TOP | Gravity.CENTER_HORIZONTAL);
        badgeLp.topMargin = a.dp(14);
        videoBox.addView(longPressBadge, badgeLp);

        GestureDetector gestureDetector = new GestureDetector(a, new GestureDetector.SimpleOnGestureListener() {
            @Override
            public boolean onDown(MotionEvent e) {
                return true;
            }
            @Override
            public boolean onSingleTapConfirmed(MotionEvent e) {
                setControlsVisible(!controlsVisible);
                if (controlsVisible) scheduleHideControls();
                return true;
            }
            @Override
            public boolean onDoubleTap(MotionEvent e) {
                togglePlayPause();
                setControlsVisible(true);
                scheduleHideControls();
                return true;
            }
            @Override
            public void onLongPress(MotionEvent e) {
                if (!videoPrepared || !audioPrepared || !isPlaying()) return;
                speedBeforeLongPress = playbackSpeed;
                longPressing = true;
                float target = getLongPressSpeed();
                applySpeed(target, false);
                longPressBadge.setText("▶▶ " + formatSpeed(target) + " 倍速播放中");
                longPressBadge.setVisibility(VISIBLE);
            }
        });
        videoBox.setOnTouchListener((v, event) -> {
            gestureDetector.onTouchEvent(event);
            int action = event.getActionMasked();
            if (longPressing && (action == MotionEvent.ACTION_UP || action == MotionEvent.ACTION_CANCEL)) {
                longPressing = false;
                longPressBadge.setVisibility(GONE);
                applySpeed(speedBeforeLongPress, true);
            }
            return true;
        });
        addView(videoBox, -1, -2);

        // --- Engagement Bar ---
        engageBar = new LinearLayout(a);
        engageBar.setBackgroundColor(0xff1a1a1a);
        engageBar.setGravity(Gravity.CENTER_VERTICAL);
        engageBar.setPadding(a.dp(8), a.dp(10), a.dp(8), a.dp(10));
        likeBtn = makeEngageItem("👍 0", v -> toggleLike());
        commentBtn = makeEngageItem("💬 0", v -> toggleComments());
        shareBtn = makeEngageItem("↗ 分享", v -> copyLink());
        favBtn = makeEngageItem("☆ 0", v -> openFavDialog());
        engageBar.addView(likeBtn, new LayoutParams(0, -2, 1));
        engageBar.addView(commentBtn, new LayoutParams(0, -2, 1));
        engageBar.addView(shareBtn, new LayoutParams(0, -2, 1));
        engageBar.addView(favBtn, new LayoutParams(0, -2, 1));
        addView(engageBar, -1, -2);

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

        // Multi-part episodes (hidden unless pages > 1)
        episodeScroll = new HorizontalScrollView(a);
        episodeScroll.setHorizontalScrollBarEnabled(false);
        episodeScroll.setVisibility(GONE);
        episodeRow = new LinearLayout(a);
        episodeRow.setOrientation(HORIZONTAL);
        episodeRow.setPadding(0, 0, 0, a.dp(14));
        episodeScroll.addView(episodeRow);
        infoBody.addView(episodeScroll, -1, -2);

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

        ui.postDelayed(tickTask, 400);
        loadVideoInfo();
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
                boolean liked = app.api.hasLiked(bvid);
                boolean fav = app.api.hasFavoured(vAid);
                app.runOnUiThread(() -> {
                    if (released || token != generation) return;
                    aid = vAid;
                    currentCid = vCid;
                    isLiked = liked;
                    isFavoured = fav;
                    bindVideoInfo(info);
                    loadStream(currentCid, 0, 0, false);
                });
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
        headerTitle.setText(title);
        fullTitleView.setText(title);

        JSONObject owner = info.optJSONObject("owner");
        String uname = owner != null ? owner.optString("name", "未知 UP 主") : "未知 UP 主";
        authorView.setText("● " + uname);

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
        episodeRow.removeAllViews();
        if (pages != null && pages.length() > 1) {
            episodeScroll.setVisibility(VISIBLE);
            for (int i = 0; i < pages.length(); i++) {
                JSONObject p = pages.optJSONObject(i);
                if (p == null) continue;
                final long pCid = p.optLong("cid");
                String part = p.optString("part", "P" + (i + 1));
                TextView chip = new TextView(app);
                chip.setText("P" + (i + 1) + " " + part);
                chip.setTextSize(12);
                chip.setSingleLine();
                chip.setEllipsize(TextUtils.TruncateAt.END);
                chip.setMaxWidth(aDp(180));
                chip.setPadding(aDp(12), aDp(6), aDp(12), aDp(6));
                chip.setTag(pCid);
                chip.setOnClickListener(v -> {
                    if (pCid != currentCid) {
                        currentCid = pCid;
                        paintEpisodeChips();
                        loadStream(currentCid, currentQn, 0, false);
                    }
                });
                LayoutParams clp = new LayoutParams(-2, -2);
                clp.rightMargin = aDp(8);
                episodeRow.addView(chip, clp);
            }
            paintEpisodeChips();
        } else {
            episodeScroll.setVisibility(GONE);
        }
    }

    private void paintEpisodeChips() {
        for (int i = 0; i < episodeRow.getChildCount(); i++) {
            TextView chip = (TextView) episodeRow.getChildAt(i);
            boolean active = Long.valueOf(currentCid).equals(chip.getTag());
            chip.setBackground(pill(active ? 0x33FB7299 : 0xff1f1f1f, aDp(8)));
            chip.setTextColor(active ? PINK : 0xffcccccc);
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
            final MediaPlayer vp = new MediaPlayer();
            videoPlayer = vp;
            vp.setAudioAttributes(attrs);
            if (surface != null) vp.setSurface(surface);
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
            vp.setOnCompletionListener(mp -> {
                if (released || token != generation) return;
                if (audioPlayer != null) {
                    try { audioPlayer.pause(); } catch (Exception ignored) {}
                }
                userWantsPlay = false;
                centerPlayBtn.setText("▶");
                setControlsVisible(true);
            });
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

    private void maybeStartBoth(int seekToMs) {
        if (!videoPrepared || !audioPrepared || videoPlayer == null) return;
        spinner.setVisibility(GONE);
        durationMs = Math.max(0, videoPlayer.getDuration());
        seekBar.setMax(Math.max(1, durationMs));
        if (seekToMs > 1000 && seekToMs < durationMs - 1000) {
            try { videoPlayer.seekTo(seekToMs); } catch (Exception ignored) {}
            if (audioPlayer != null) {
                try { audioPlayer.seekTo(seekToMs); } catch (Exception ignored) {}
            }
        }
        applySpeed(playbackSpeed);
        if (userWantsPlay) {
            try { videoPlayer.start(); } catch (Exception ignored) {}
            if (audioPlayer != null) {
                try { audioPlayer.start(); } catch (Exception ignored) {}
            }
            centerPlayBtn.setText("❚❚");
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
            if (videoPlayer != null && audioPlayer != null) {
                try {
                    int aPos = audioPlayer.getCurrentPosition();
                    if (Math.abs(videoPlayer.getCurrentPosition() - aPos) > 250) {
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
            return videoPlayer != null && videoPlayer.isPlaying();
        } catch (Exception e) {
            return false;
        }
    }

    private int getCurrentPosMs() {
        try {
            if (audioPlayer != null && audioPrepared) return audioPlayer.getCurrentPosition();
            if (videoPlayer != null && videoPrepared) return videoPlayer.getCurrentPosition();
        } catch (Exception ignored) {}
        return 0;
    }

    private void togglePlayPause() {
        if (!videoPrepared || !audioPrepared || videoPlayer == null) return;
        if (isPlaying()) {
            userWantsPlay = false;
            try { videoPlayer.pause(); } catch (Exception ignored) {}
            if (audioPlayer != null) {
                try { audioPlayer.pause(); } catch (Exception ignored) {}
            }
            centerPlayBtn.setText("▶");
            ui.removeCallbacks(hideControlsTask);
        } else {
            userWantsPlay = true;
            try { videoPlayer.start(); } catch (Exception ignored) {}
            if (audioPlayer != null) {
                try { audioPlayer.start(); } catch (Exception ignored) {}
            }
            centerPlayBtn.setText("❚❚");
            scheduleHideControls();
        }
    }

    private void seekTo(int ms) {
        if (!videoPrepared || videoPlayer == null) return;
        try { videoPlayer.seekTo(ms); } catch (Exception ignored) {}
        if (audioPlayer != null && audioPrepared) {
            try { audioPlayer.seekTo(ms); } catch (Exception ignored) {}
        }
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
        if (updateButton) speedBtn.setText(formatSpeed(speed) + " 倍速");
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

    private void updateProgressAndSync() {
        if (!videoPrepared || !audioPrepared || videoPlayer == null || userSeeking) return;
        try {
            int pos = audioPlayer != null ? audioPlayer.getCurrentPosition() : videoPlayer.getCurrentPosition();
            if (durationMs > 0) {
                seekBar.setProgress(pos);
                timeLabel.setText(BiliApi.formatMs(pos) + " / " + BiliApi.formatMs(durationMs));
            }
            if (audioPlayer != null && videoPlayer.isPlaying() && audioPlayer.isPlaying()) {
                int vPos = videoPlayer.getCurrentPosition();
                if (Math.abs(vPos - pos) > 350) {
                    videoPlayer.seekTo(pos);
                }
            }
        } catch (Exception ignored) {}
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
        headerBar.setVisibility(enable ? GONE : VISIBLE);
        engageBar.setVisibility(enable ? GONE : VISIBLE);
        infoScroll.setVisibility(enable ? GONE : VISIBLE);
        fullBtn.setText(enable ? "✕" : "⛶");

        LayoutParams lp = (LayoutParams) videoBox.getLayoutParams();
        if (enable) {
            lp.height = 0;
            lp.weight = 1;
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
            lp.height = LayoutParams.WRAP_CONTENT;
            lp.weight = 0;
            app.setRequestedOrientation(ActivityInfo.SCREEN_ORIENTATION_UNSPECIFIED);
            app.getWindow().getDecorView().setSystemUiVisibility(View.SYSTEM_UI_FLAG_VISIBLE);
        }
        videoBox.setLayoutParams(lp);
        videoBox.post(this::fitTexture);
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
        if (isPlaying()) {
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
        if (fullscreen) setFullscreen(false);
        releasePlayers();
        if (surface != null) {
            surface.release();
            surface = null;
        }
    }
}

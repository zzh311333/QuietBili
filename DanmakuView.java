package local.quiet.bili;

import android.content.Context;
import android.content.SharedPreferences;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.Typeface;
import android.view.View;
import java.util.*;

final class DanmakuView extends View {
    static final String[] AREA_LABELS = {"1/4 屏", "半屏", "3/4 屏", "全屏"};
    private static final float[] AREA_FRACTIONS = {0.25f, 0.50f, 0.75f, 0.92f};

    private static final class ActiveDanmaku {
        final BiliApi.DanmakuItem item;
        final float textWidth;
        final int lane;
        final int spawnMs;
        final int durationMs;
        ActiveDanmaku(BiliApi.DanmakuItem item, float textWidth, int lane, int spawnMs, int durationMs) {
            this.item = item;
            this.textWidth = textWidth;
            this.lane = lane;
            this.spawnMs = spawnMs;
            this.durationMs = durationMs;
        }
    }

    private final SharedPreferences prefs;
    private final Paint fillPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint strokePaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final float density;

    private List<BiliApi.DanmakuItem> allItems = Collections.emptyList();
    private final List<ActiveDanmaku> activeScroll = new ArrayList<>();
    private final List<ActiveDanmaku> activeTop = new ArrayList<>();
    private final List<ActiveDanmaku> activeBottom = new ArrayList<>();

    private int nextIndex;
    private int currentPosMs;
    private long lastDrawNanos;
    private boolean playing;
    private float videoSpeed = 1.0f;

    // User settings
    boolean enabled;
    int alphaPercent;
    float textScale;
    float speedFactor;
    int areaMode;
    boolean showScroll;
    boolean showTop;
    boolean showBottom;

    DanmakuView(Context context) {
        super(context);
        density = context.getResources().getDisplayMetrics().density;
        prefs = context.getApplicationContext().getSharedPreferences("jingli_prefs", Context.MODE_PRIVATE);
        setWillNotDraw(false);

        fillPaint.setTypeface(Typeface.DEFAULT_BOLD);
        strokePaint.setTypeface(Typeface.DEFAULT_BOLD);
        strokePaint.setStyle(Paint.Style.STROKE);

        loadPrefs();
        applyPaintStyle();
    }

    void loadPrefs() {
        enabled = prefs.getBoolean("dm_enabled", true);
        alphaPercent = clamp(prefs.getInt("dm_alpha", 85), 30, 100);
        textScale = clampFloat(prefs.getFloat("dm_scale", 1.0f), 0.7f, 1.5f);
        speedFactor = clampFloat(prefs.getFloat("dm_speed", 1.0f), 0.6f, 1.6f);
        areaMode = clamp(prefs.getInt("dm_area", 1), 0, AREA_FRACTIONS.length - 1);
        showScroll = prefs.getBoolean("dm_scroll", true);
        showTop = prefs.getBoolean("dm_top", true);
        showBottom = prefs.getBoolean("dm_bottom", true);
        applyPaintStyle();
        invalidate();
    }

    void savePrefs() {
        prefs.edit()
            .putBoolean("dm_enabled", enabled)
            .putInt("dm_alpha", alphaPercent)
            .putFloat("dm_scale", textScale)
            .putFloat("dm_speed", speedFactor)
            .putInt("dm_area", areaMode)
            .putBoolean("dm_scroll", showScroll)
            .putBoolean("dm_top", showTop)
            .putBoolean("dm_bottom", showBottom)
            .apply();
        applyPaintStyle();
        if (!enabled) {
            clearActive();
        }
        invalidate();
    }

    private void applyPaintStyle() {
        float px = 15f * density * textScale;
        fillPaint.setTextSize(px);
        strokePaint.setTextSize(px);
        strokePaint.setStrokeWidth(Math.max(2f, px * 0.14f));
    }

    void setDanmakuList(List<BiliApi.DanmakuItem> items, int posMs) {
        allItems = items != null ? items : Collections.emptyList();
        seekTo(posMs);
    }

    void seekTo(int posMs) {
        currentPosMs = Math.max(0, posMs);
        lastDrawNanos = System.nanoTime();
        clearActive();
        nextIndex = findFirstIndexAfter(currentPosMs - 200);
        invalidate();
    }

    void clearActive() {
        activeScroll.clear();
        activeTop.clear();
        activeBottom.clear();
    }

    void syncPlayback(int mediaPosMs, boolean isPlaying, float playbackSpeed) {
        boolean wasPlaying = playing;
        playing = isPlaying;
        videoSpeed = Math.max(0.25f, playbackSpeed);
        if (Math.abs(mediaPosMs - currentPosMs) > 1200) {
            seekTo(mediaPosMs);
            return;
        }
        currentPosMs = mediaPosMs;
        lastDrawNanos = System.nanoTime();
        if (enabled && playing && !wasPlaying && !allItems.isEmpty()) {
            postInvalidateOnAnimation();
        }
    }

    private int findFirstIndexAfter(int targetMs) {
        int lo = 0, hi = allItems.size();
        while (lo < hi) {
            int mid = (lo + hi) >>> 1;
            if (allItems.get(mid).timeMs < targetMs) lo = mid + 1;
            else hi = mid;
        }
        return lo;
    }

    @Override
    protected void onDraw(Canvas canvas) {
        super.onDraw(canvas);
        if (!enabled) return;

        int w = getWidth();
        int h = getHeight();
        if (w <= 0 || h <= 0) return;

        long now = System.nanoTime();
        if (playing && lastDrawNanos > 0) {
            long deltaMs = (long) ((now - lastDrawNanos) / 1_000_000.0 * videoSpeed);
            if (deltaMs > 0 && deltaMs < 1000) {
                currentPosMs += (int) deltaMs;
            }
        }
        lastDrawNanos = now;

        Paint.FontMetrics fm = fillPaint.getFontMetrics();
        float textHeight = fm.descent - fm.ascent;
        float laneHeight = textHeight + 5f * density;
        int maxLanes = Math.max(1, (int) ((h * AREA_FRACTIONS[areaMode] - 6f * density) / laneHeight));

        // Spawn newly due danmaku
        int spawnedThisFrame = 0;
        while (nextIndex < allItems.size()) {
            BiliApi.DanmakuItem item = allItems.get(nextIndex);
            if (item.timeMs > currentPosMs) break;
            nextIndex++;
            if (currentPosMs - item.timeMs > 1000) continue; // skip stale items
            if (spawnedThisFrame >= 6) continue; // cap burst per frame
            if (trySpawn(item, w, maxLanes)) {
                spawnedThisFrame++;
            }
        }

        int alpha = Math.round(alphaPercent * 255f / 100f);
        float topPadding = 6f * density - fm.ascent;

        // Draw scrolling
        Iterator<ActiveDanmaku> it = activeScroll.iterator();
        while (it.hasNext()) {
            ActiveDanmaku d = it.next();
            int elapsed = currentPosMs - d.spawnMs;
            if (elapsed > d.durationMs || elapsed < -500) {
                it.remove();
                continue;
            }
            if (!showScroll) continue;
            float progress = elapsed / (float) d.durationMs;
            float x = w - progress * (w + d.textWidth);
            float y = topPadding + d.lane * laneHeight;
            drawDanmakuText(canvas, d.item.text, x, y, d.item.color, alpha);
        }

        // Draw top-fixed
        it = activeTop.iterator();
        while (it.hasNext()) {
            ActiveDanmaku d = it.next();
            int elapsed = currentPosMs - d.spawnMs;
            if (elapsed > d.durationMs || elapsed < -500) {
                it.remove();
                continue;
            }
            if (!showTop) continue;
            float x = (w - d.textWidth) * 0.5f;
            float y = topPadding + d.lane * laneHeight;
            drawDanmakuText(canvas, d.item.text, x, y, d.item.color, alpha);
        }

        // Draw bottom-fixed
        it = activeBottom.iterator();
        while (it.hasNext()) {
            ActiveDanmaku d = it.next();
            int elapsed = currentPosMs - d.spawnMs;
            if (elapsed > d.durationMs || elapsed < -500) {
                it.remove();
                continue;
            }
            if (!showBottom) continue;
            float x = (w - d.textWidth) * 0.5f;
            float y = h - 10f * density - fm.descent - d.lane * laneHeight;
            drawDanmakuText(canvas, d.item.text, x, y, d.item.color, alpha);
        }

        if (playing && (!allItems.isEmpty() || !activeScroll.isEmpty() || !activeTop.isEmpty() || !activeBottom.isEmpty())) {
            postInvalidateOnAnimation();
        }
    }

    private void drawDanmakuText(Canvas canvas, String text, float x, float y, int color, int alpha) {
        strokePaint.setColor(0xff000000);
        strokePaint.setAlpha(Math.round(alpha * 0.75f));
        canvas.drawText(text, x, y, strokePaint);
        fillPaint.setColor(color);
        fillPaint.setAlpha(alpha);
        canvas.drawText(text, x, y, fillPaint);
    }

    private boolean trySpawn(BiliApi.DanmakuItem item, int viewWidth, int maxLanes) {
        if (item.mode == 5) {
            if (!showTop) return false;
            int lane = findFreeFixedLane(activeTop, Math.min(maxLanes, 6));
            if (lane < 0) return false;
            float tw = fillPaint.measureText(item.text);
            activeTop.add(new ActiveDanmaku(item, tw, lane, currentPosMs, 4000));
            return true;
        }
        if (item.mode == 4) {
            if (!showBottom) return false;
            int lane = findFreeFixedLane(activeBottom, Math.min(maxLanes, 4));
            if (lane < 0) return false;
            float tw = fillPaint.measureText(item.text);
            activeBottom.add(new ActiveDanmaku(item, tw, lane, currentPosMs, 4000));
            return true;
        }
        // Scrolling (1, 2, 3)
        if (!showScroll) return false;
        float tw = fillPaint.measureText(item.text);
        int dur = Math.max(2500, Math.round(6800f / speedFactor));
        int lane = findFreeScrollLane(viewWidth, tw, dur, maxLanes);
        if (lane < 0) return false;
        activeScroll.add(new ActiveDanmaku(item, tw, lane, currentPosMs, dur));
        return true;
    }

    private int findFreeFixedLane(List<ActiveDanmaku> list, int maxLanes) {
        for (int lane = 0; lane < maxLanes; lane++) {
            boolean occupied = false;
            for (ActiveDanmaku d : list) {
                if (d.lane == lane && currentPosMs - d.spawnMs < d.durationMs) {
                    occupied = true;
                    break;
                }
            }
            if (!occupied) return lane;
        }
        return -1;
    }

    private int findFreeScrollLane(int viewWidth, float newWidth, int newDur, int maxLanes) {
        float gap = 18f * density;
        float newSpeed = (viewWidth + newWidth) / (float) newDur;
        for (int lane = 0; lane < maxLanes; lane++) {
            boolean ok = true;
            for (ActiveDanmaku d : activeScroll) {
                if (d.lane != lane) continue;
                int elapsed = currentPosMs - d.spawnMs;
                if (elapsed >= d.durationMs) continue;
                float prevProgress = elapsed / (float) d.durationMs;
                float prevRight = viewWidth - prevProgress * (viewWidth + d.textWidth) + d.textWidth;
                if (prevRight > viewWidth - gap) {
                    ok = false;
                    break;
                }
                int remaining = d.durationMs - elapsed;
                float distToCatch = viewWidth - prevRight - gap;
                float prevSpeed = (viewWidth + d.textWidth) / (float) d.durationMs;
                if (newSpeed > prevSpeed && (newSpeed - prevSpeed) * remaining > distToCatch) {
                    ok = false;
                    break;
                }
            }
            if (ok) return lane;
        }
        return -1;
    }

    private static int clamp(int v, int min, int max) {
        return Math.max(min, Math.min(max, v));
    }

    private static float clampFloat(float v, float min, float max) {
        return Math.max(min, Math.min(max, v));
    }
}

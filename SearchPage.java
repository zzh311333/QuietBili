package local.quiet.bili;

import android.graphics.drawable.GradientDrawable;
import android.text.TextUtils;
import android.view.*;
import android.view.inputmethod.EditorInfo;
import android.widget.*;
import java.util.*;

final class SearchPage extends LinearLayout {
    private static final String[][] ORDERS = {
        {"totalrank", "综合排序"},
        {"click", "最多播放"},
        {"pubdate", "最新发布"}
    };

    final Main app;
    final EditText input;
    final LinearLayout navBar;
    final LinearLayout orderBar;
    final LinearLayout content;
    final ScrollView scroll;
    final Covers covers = new Covers();
    final List<TextView> orderTabs = new ArrayList<>();

    String keyword = "";
    String order = "totalrank";
    int page = 1;
    int numPages = 1;
    volatile int generation;

    SearchPage(Main a, String initialKeyword) {
        this(a, initialKeyword, null);
    }
    int restoreY;
    SearchPage(Main a, String initialKeyword, android.os.Bundle saved){
        super(a);
        if(saved!=null){
            page=saved.getInt("page",1);
            order=saved.getString("order","totalrank");
            restoreY=saved.getInt("scroll");
        }
        app = a;
        keyword = initialKeyword;
        setOrientation(VERTICAL);
        setBackgroundColor(a.surface());

        navBar = new LinearLayout(a);
        navBar.setGravity(Gravity.CENTER_VERTICAL);
        navBar.setPadding(a.dp(4), a.dp(6), a.dp(8), a.dp(6));

        TextView backBtn = a.action("‹ 首页", v -> app.closeSearch());
        navBar.addView(backBtn, a.dp(68), a.dp(40));

        input = new EditText(a);
        input.setSingleLine();
        input.setText(initialKeyword);
        input.setHint("搜索哔哩哔哩");
        input.setTextSize(15);
        input.setPadding(a.dp(14), a.dp(6), a.dp(14), a.dp(6));
        input.setImeOptions(EditorInfo.IME_ACTION_SEARCH | EditorInfo.IME_FLAG_NO_EXTRACT_UI);
        input.setOnEditorActionListener((v, id, k) -> {
            if (id == EditorInfo.IME_ACTION_SEARCH ||
                (k != null && k.getKeyCode() == KeyEvent.KEYCODE_ENTER && k.getAction() == KeyEvent.ACTION_DOWN)) {
                submitSearch();
                return true;
            }
            return false;
        });
        LayoutParams inLp = new LayoutParams(0, a.dp(40), 1);
        inLp.leftMargin = a.dp(4);
        inLp.rightMargin = a.dp(6);
        navBar.addView(input, inLp);

        TextView searchBtn = a.action("搜索", v -> submitSearch());
        searchBtn.setTextSize(14);
        navBar.addView(searchBtn, a.dp(52), a.dp(40));
        addView(navBar, -1, -2);

        orderBar = new LinearLayout(a);
        orderBar.setGravity(Gravity.CENTER_VERTICAL);
        orderBar.setPadding(a.dp(12), a.dp(2), a.dp(12), a.dp(8));
        for (String[] o : ORDERS) {
            final String orderKey = o[0];
            TextView tab = new TextView(a);
            tab.setText(o[1]);
            tab.setTextSize(13);
            tab.setGravity(Gravity.CENTER);
            tab.setPadding(a.dp(12), a.dp(5), a.dp(12), a.dp(5));
            tab.setTag(orderKey);
            tab.setOnClickListener(v -> {
                if (!orderKey.equals(order)) {
                    order = orderKey;
                    page = 1;
                    paintOrderTabs();
                    load();
                }
            });
            LayoutParams tlp = new LayoutParams(-2, -2);
            tlp.rightMargin = a.dp(8);
            orderBar.addView(tab, tlp);
            orderTabs.add(tab);
        }
        addView(orderBar, -1, -2);

        scroll = new ScrollView(a);
        content = new LinearLayout(a);
        content.setOrientation(VERTICAL);
        int pad = a.dp(12);
        content.setPadding(pad, a.dp(4), pad, pad);
        scroll.addView(content);
        addView(scroll, new LayoutParams(-1, 0, 1));

        paintTheme();
        load();
    }

    private void submitSearch() {
        String q = input.getText().toString().trim();
        if (q.isEmpty()) return;
        app.hideKeyboardFrom(input);
        if(app.tryVideoQuery(q,input))return;
        app.records.searched(q);
        keyword = q;
        page = 1;
        load();
    }

    void cancel() {
        generation++;
        covers.clear();
    }

    @Override
    protected void onDetachedFromWindow() {
        cancel();
        covers.close();
        super.onDetachedFromWindow();
    }

    void paintTheme() {
        setBackgroundColor(app.surface());
        GradientDrawable box = app.pill(app.night ? 0xff1b2a40 : 0xffffffff);
        box.setCornerRadius(app.dp(20));
        input.setBackground(box);
        input.setTextColor(app.night ? 0xffe4edf7 : 0xff152e45);
        input.setHintTextColor(app.night ? 0xff9db2c8 : 0xff6b8296);
        for (int i = 0; i < navBar.getChildCount(); i++) {
            View c = navBar.getChildAt(i);
            if (c instanceof TextView && c != input) {
                ((TextView) c).setTextColor(app.ink());
            }
        }
        paintOrderTabs();
        refreshChildren(content);
    }

    private void paintOrderTabs() {
        for (TextView tab : orderTabs) {
            boolean active = order.equals(tab.getTag());
            GradientDrawable bg = app.pill(active
                ? (app.night ? 0xff2b4768 : 0xff176da7)
                : (app.night ? 0xff1a2a3e : 0xffe3ecf4));
            bg.setCornerRadius(app.dp(14));
            tab.setBackground(bg);
            tab.setTextColor(active ? 0xffffffff : app.ink());
        }
    }

    private void refreshChildren(View v) {
        if (v instanceof TextView) {
            TextView tv = (TextView) v;
            Object tag = v.getTag();
            if ("heading".equals(tag)) tv.setTextColor(app.night ? 0xffe4edf7 : 0xff152e45);
            else if ("author".equals(tag)) tv.setTextColor(app.night ? 0xffa4b6cc : 0xff52697f);
            else if ("row".equals(tag)) {
                if (v.getBackground() instanceof GradientDrawable) {
                    ((GradientDrawable) v.getBackground()).setColor(app.night ? 0xff1a2a3e : 0xffffffff);
                }
                tv.setTextColor(app.ink());
            } else if ("status".equals(tag)) {
                tv.setTextColor(app.ink());
            }
        } else if (v instanceof ViewGroup) {
            ViewGroup g = (ViewGroup) v;
            for (int i = 0; i < g.getChildCount(); i++) refreshChildren(g.getChildAt(i));
        }
    }

    private void addRow(String label, OnClickListener listener) {
        TextView t = app.action(label, listener);
        t.setClickable(listener != null);
        t.setTextSize(15);
        int p = app.dp(14);
        t.setPadding(p, p, p, p);
        t.setMinHeight(app.dp(48));
        if (listener != null) {
            GradientDrawable bg = app.pill(app.night ? 0xff1a2a3e : 0xffffffff);
            bg.setCornerRadius(app.dp(14));
            t.setBackground(bg);
            t.setTag("row");
        } else {
            t.setTag("status");
        }
        LayoutParams lp = new LayoutParams(-1, -2);
        lp.bottomMargin = app.dp(10);
        content.addView(t, lp);
    }

    void load() {
        final int token = ++generation;
        final String kw = keyword;
        final String ord = order;
        final int pn = page;
        covers.clear();
        content.removeAllViews();
        scroll.scrollTo(0, 0);
        addRow("正在搜索「" + kw + "」…", null);

        new Thread(() -> {
            try {
                BiliApi.SearchResult res = app.api.searchVideos(kw, pn, ord);
                app.runOnUiThread(() -> {
                    if (token != generation) return;
                    numPages = res.numPages;
                    display(res.items);
                    if(restoreY>0){
                        int y=restoreY;restoreY=0;
                        scroll.post(()->{if(token==generation)scroll.scrollTo(0,y);});
                    }
                });
            } catch (Exception e) {
                final String msg = e.getMessage() != null ? e.getMessage() : "网络异常";
                app.runOnUiThread(() -> {
                    if (token != generation) return;
                    content.removeAllViews();
                    addRow("搜索失败：" + msg, null);
                    addRow("点击重试", v -> load());
                });
            }
        }).start();
    }

    private void display(List<BiliApi.VideoItem> items) {
        content.removeAllViews();
        if (items.isEmpty()) {
            addRow("没有找到相关视频", null);
            return;
        }
        VideoGrid grid = new VideoGrid(app);
        for (BiliApi.VideoItem item : items) {
            addCard(grid, item);
        }
        content.addView(grid, -1, -2);

        LinearLayout pager = new LinearLayout(app);
        pager.setGravity(Gravity.CENTER);
        pager.setPadding(0, aDp(8), 0, aDp(16));
        if (page > 1) {
            TextView prev = pagerBtn("‹ 上一页", v -> { page--; load(); });
            pager.addView(prev);
        }
        TextView info = new TextView(app);
        info.setText("第 " + page + " / " + numPages + " 页");
        info.setTextSize(13);
        info.setTextColor(app.ink());
        info.setTag("status");
        info.setPadding(aDp(14), aDp(6), aDp(14), aDp(6));
        pager.addView(info);
        if (page < numPages) {
            TextView next = pagerBtn("下一页 ›", v -> { page++; load(); });
            pager.addView(next);
        }
        content.addView(pager, -1, -2);
    }

    private TextView pagerBtn(String label, OnClickListener click) {
        TextView t = app.action(label, click);
        t.setTextSize(14);
        t.setPadding(aDp(16), aDp(8), aDp(16), aDp(8));
        GradientDrawable bg = app.pill(app.night ? 0xff1a2a3e : 0xffffffff);
        bg.setCornerRadius(aDp(14));
        t.setBackground(bg);
        t.setTag("row");
        return t;
    }

    private int aDp(int n) { return app.dp(n); }

    private void addCard(VideoGrid grid, BiliApi.VideoItem item) {
        LinearLayout card = new LinearLayout(app);
        card.setOrientation(VERTICAL);
        card.setOnClickListener(v -> app.openPlayer(item.bvid, item.title));
        card.setOnLongClickListener(v -> {app.laterMenu(item.bvid,0,false,item.title);return true;});

        FrameLayout frame = new FrameLayout(app) {
            @Override
            protected void onMeasure(int w, int h) {
                super.onMeasure(w, MeasureSpec.makeMeasureSpec(MeasureSpec.getSize(w) * 9 / 16, MeasureSpec.EXACTLY));
            }
        };
        GradientDrawable base = app.pill(0xff101d31);
        base.setCornerRadius(aDp(10));
        frame.setBackground(base);
        frame.setClipToOutline(true);

        ImageView picture = new ImageView(app);
        picture.setImageResource(R.drawable.moon_tv);
        picture.setScaleType(ImageView.ScaleType.FIT_CENTER);
        frame.addView(picture);

        if (!item.duration.isEmpty()) {
            TextView dur = new TextView(app);
            dur.setText(item.duration);
            dur.setTextColor(0xffffffff);
            dur.setTextSize(11);
            dur.setBackground(app.pill(0xc0000000));
            dur.setPadding(aDp(5), aDp(1), aDp(5), aDp(1));
            FrameLayout.LayoutParams lp = new FrameLayout.LayoutParams(-2, -2, Gravity.BOTTOM | Gravity.END);
            lp.bottomMargin = lp.rightMargin = aDp(4);
            frame.addView(dur, lp);
        }

        if (!item.viewCount.isEmpty()) {
            TextView plays = new TextView(app);
            plays.setText("▷ " + item.viewCount);
            plays.setTextColor(0xffffffff);
            plays.setTextSize(11);
            plays.setBackground(app.pill(0xb0000000));
            plays.setPadding(aDp(5), aDp(1), aDp(5), aDp(1));
            FrameLayout.LayoutParams pos = new FrameLayout.LayoutParams(-2, -2, Gravity.BOTTOM | Gravity.START);
            pos.leftMargin = pos.bottomMargin = aDp(4);
            frame.addView(plays, pos);
        }

        card.addView(frame, -1, -2);

        LinearLayout copy = new LinearLayout(app);
        copy.setOrientation(VERTICAL);
        copy.setPadding(aDp(2), aDp(7), aDp(2), 0);

        TextView heading = new TextView(app);
        heading.setText(item.title);
        heading.setTextSize(14);
        heading.setTag("heading");
        heading.setTextColor(app.night ? 0xffe4edf7 : 0xff152e45);
        heading.setMaxLines(2);
        heading.setEllipsize(TextUtils.TruncateAt.END);
        copy.addView(heading);

        TextView author = new TextView(app);
        author.setPadding(0, aDp(5), 0, 0);
        String meta = item.date.isEmpty() ? item.author : item.author + "  ·  " + item.date;
        author.setText(meta);
        author.setSingleLine();
        author.setEllipsize(TextUtils.TruncateAt.END);
        author.setTextSize(12);
        author.setTag("author");
        author.setTextColor(app.night ? 0xffa4b6cc : 0xff52697f);
        copy.addView(author);

        card.addView(copy, -1, -2);
        grid.addView(card, new ViewGroup.LayoutParams(-1, -2));

        final int token = generation;
        covers.load(item.cover, bitmap -> {
            if (token != generation) return;
            app.runOnUiThread(() -> {
                if (token != generation) return;
                picture.setScaleType(ImageView.ScaleType.CENTER_CROP);
                picture.setImageBitmap(bitmap);
            });
        });
    }
}

package local.quiet.bili;

import android.app.Activity;
import android.content.Intent;
import android.graphics.*;
import android.graphics.drawable.GradientDrawable;
import android.net.Uri;
import android.os.Bundle;
import android.view.*;
import android.view.inputmethod.*;
import android.webkit.*;
import android.widget.*;

public class Main extends Activity {
    FrameLayout root, home;
    EditText query;
    WebView web;
    LinearLayout results;
    String search;
    boolean night, login;
    BiliApi api;
    Library library;
    SearchPage searchPage;
    PlayerPage playerPage;
    ImageView image;
    LinearLayout bar;
    TextView star;
    View go;

    final Wallpaper wallpaper = new Wallpaper(this);

    @Override protected void onActivityResult(int request,int result,Intent data) {
        super.onActivityResult(request,result,data);
        if ((request==Wallpaper.DAY || request==Wallpaper.NIGHT) && result==RESULT_OK &&
                data!=null && data.getData()!=null && "content".equals(data.getData().getScheme()))
            wallpaper.save(request,data.getData());
    }

    void laterMenu(String bv,long id,boolean remove) {
        new android.app.AlertDialog.Builder(this)
            .setItems(new String[]{remove?"从稍后再看移除":"加入稍后再看"},(dialog,i)->changeLater(bv,id,remove))
            .setNegativeButton("取消",null).show();
    }

    void changeLater(String bv,long id,boolean remove) {
        Library origin=library;
        new Thread(()->{
            try{
                api.changeLater(bv,id,remove);
                runOnUiThread(()->{
                    if(isDestroyed())return;
                    Toast.makeText(this,remove?"已从稍后再看移除":"已加入稍后再看",Toast.LENGTH_SHORT).show();
                    if(remove && origin!=null && origin==library && library.folder==LibraryData.LATER){
                        library.restoreY=library.scroll.getScrollY();
                        library.load();
                    }
                });
            }catch(Exception e){
                String msg=api.isLoggedIn()?"操作失败，请检查网络或重新登录后重试":"请先点首页 ☆ 登录哔哩哔哩";
                runOnUiThread(()->{if(!isDestroyed())Toast.makeText(this,msg,Toast.LENGTH_LONG).show();});
            }
        }).start();
    }

    private void paintHome() {
        int sky = night ? 0xff050d1e : 0xff0074c6;
        if (playerPage == null) {
            getWindow().setStatusBarColor(sky);
            getWindow().setNavigationBarColor(night ? 0xff050d1e : 0xff12384f);
        }
        root.setBackgroundColor(sky);
        int id = getResources().getConfiguration().orientation == 2 ? R.drawable.sea : R.drawable.portrait;
        wallpaper.show(id);
        bar.setBackground(pill(night ? 0xf51b2a40 : 0xf5eff5f9));
        query.setHintTextColor(night ? 0xff9db2c8 : 0xff506b80);
        query.setTextColor(ink());
        star.setTextColor(ink());
        go.setBackground(pill(night ? 0xff315675 : 0xff176da7));
    }

    @Override
    public void onConfigurationChanged(android.content.res.Configuration config) {
        super.onConfigurationChanged(config);
        if (playerPage != null) playerPage.post(() -> { if (playerPage != null) playerPage.updateResponsiveLayout(); });
        boolean dark = (config.uiMode & android.content.res.Configuration.UI_MODE_NIGHT_MASK)
            == android.content.res.Configuration.UI_MODE_NIGHT_YES;
        if (night == dark) return;
        night = dark;
        paintHome();
        if (library != null) library.refreshTheme(library);
        if (searchPage != null) searchPage.paintTheme();
        if (web != null) {
            results.setBackgroundColor(surface());
            LinearLayout nav = (LinearLayout) results.getChildAt(0);
            for (int i = 0; i < nav.getChildCount(); i++) ((TextView) nav.getChildAt(i)).setTextColor(ink());
            web.setBackgroundColor(surface());
        }
    }

    int surface() { return night ? 0xff101c2b : 0xfff2f6fa; }
    int ink() { return night ? 0xffc5d9eb : 0xff17436a; }
    int dp(int n) { return Math.round(n * getResources().getDisplayMetrics().density); }

    GradientDrawable pill(int color) {
        GradientDrawable d = new GradientDrawable();
        d.setColor(color);
        d.setCornerRadius(dp(40));
        return d;
    }

    TextView action(String text, View.OnClickListener click) {
        TextView v = new TextView(this);
        v.setGravity(Gravity.CENTER);
        v.setText(text);
        v.setTextSize(15);
        v.setTextColor(ink());
        v.setOnClickListener(click);
        return v;
    }

    @Override
    public void onCreate(Bundle b) {
        super.onCreate(b);
        api = new BiliApi(this);
        api.prewarmWbi();
        night = (getResources().getConfiguration().uiMode & 48) == 32;
        if (android.os.Build.VERSION.SDK_INT >= 29) getWindow().getDecorView().setForceDarkAllowed(false);
        root = new FrameLayout(this);
        setContentView(root);
        home = new FrameLayout(this);
        root.addView(home);
        image = new ImageView(this);
        image.setScaleType(ImageView.ScaleType.CENTER_CROP);
        home.addView(image);
        ImageView logo = new ImageView(this);
        logo.setImageResource(R.drawable.moon_tv);
        logo.setContentDescription("静哩");
        logo.setScaleType(ImageView.ScaleType.FIT_CENTER);
        logo.setScaleX(1.56f);
        logo.setScaleY(1.56f);
        logo.setOnClickListener(v -> Updater.check(this, true));
        View.OnLongClickListener customize=v->{dismissKeyboard();wallpaper.menu();return true;};
        logo.setOnLongClickListener(customize);
        home.setOnLongClickListener(customize);
        home.addView(logo, new FrameLayout.LayoutParams(0, 0, Gravity.TOP | Gravity.CENTER_HORIZONTAL));
        bar = new LinearLayout(this);
        bar.setGravity(Gravity.CENTER_VERTICAL);
        bar.setElevation(dp(6));
        bar.setPadding(dp(21), 0, dp(5), 0);
        home.addView(bar, new FrameLayout.LayoutParams(-2, dp(56), Gravity.TOP | Gravity.CENTER_HORIZONTAL));
        query = new EditText(this);
        query.setBackground(null);
        query.setId(100);
        query.setPadding(0, 0, dp(6), 0);
        query.setSingleLine();
        query.setHint("搜索哔哩哔哩");
        query.setTextSize(17);
        query.setImeOptions(EditorInfo.IME_ACTION_SEARCH | EditorInfo.IME_FLAG_NO_EXTRACT_UI);
        query.setOnEditorActionListener((v, id, k) -> {
            if (id == EditorInfo.IME_ACTION_SEARCH || (k != null && k.getKeyCode() == KeyEvent.KEYCODE_ENTER && k.getAction() == KeyEvent.ACTION_DOWN)) {
                submit();
                return true;
            }
            return false;
        });
        bar.addView(query, new LinearLayout.LayoutParams(0, -1, 1));
        star = action("☆", v -> openLibrary());
        star.setContentDescription("我的收藏夹");
        star.setTooltipText("我的收藏夹");
        star.setTextSize(26);
        bar.addView(star, dp(48), dp(48));
        go = new View(this) {
            protected void onDraw(Canvas c) {
                Paint p = new Paint(Paint.ANTI_ALIAS_FLAG);
                p.setColor(Color.WHITE);
                p.setStyle(Paint.Style.STROKE);
                p.setStrokeWidth(dp(2));
                p.setStrokeCap(Paint.Cap.ROUND);
                c.drawCircle(dp(21), dp(21), dp(8), p);
                c.drawLine(dp(27), dp(27), dp(33), dp(33), p);
            }
        };
        go.setWillNotDraw(false);
        go.setContentDescription("搜索");
        go.setOnClickListener(v -> submit());
        bar.addView(go, dp(46), dp(46));
        paintHome();
        home.setFocusableInTouchMode(true);
        home.requestFocus();
        home.setOnClickListener(v -> dismissKeyboard());
        home.addOnLayoutChangeListener((v, l, t, r, bottom, ol, ot, or, ob) -> {
            boolean wide = getResources().getConfiguration().orientation == 2;
            int asset = wide ? R.drawable.sea : R.drawable.portrait;
            if (!Integer.valueOf(asset).equals(image.getTag())) {
                wallpaper.show(asset);
            }
            FrameLayout.LayoutParams lp = (FrameLayout.LayoutParams) bar.getLayoutParams();
            int width = Math.min(dp(540), Math.round((r - l) * (wide ? .61f : .88f)));
            int height = bottom - t;
            int y = Math.max(0, Math.round(height * (wide ? .48f : .39f)) - dp(28));
            FrameLayout.LayoutParams mark = (FrameLayout.LayoutParams) logo.getLayoutParams();
            int size = Math.max(0, Math.min(y - dp(8), dp(wide ? 87 : 116)));
            if (size < dp(54)) size = 0;
            int top = Math.max(0, y - size - dp(4));
            if (mark.height != size || mark.topMargin != top) {
                mark.height = size;
                mark.width = size;
                mark.topMargin = top;
                logo.setLayoutParams(mark);
            }
            if (lp.width != width || lp.topMargin != y) {
                lp.width = width;
                lp.topMargin = y;
                bar.setLayoutParams(lp);
            }
        });
        root.setOnApplyWindowInsetsListener((v, i) -> {
            if (playerPage != null && playerPage.fullscreen) {
                v.setPadding(0, 0, 0, 0);
            } else {
                v.setPadding(i.getSystemWindowInsetLeft(), i.getSystemWindowInsetTop(),
                    i.getSystemWindowInsetRight(), i.getSystemWindowInsetBottom());
            }
            return i;
        });
        if(b!=null){
            if(b.containsKey("search")){
                home.setVisibility(View.INVISIBLE);
                searchPage=new SearchPage(this,b.getString("search"),b);
                root.addView(searchPage,new FrameLayout.LayoutParams(-1,-1));
            }else if(b.containsKey("folder")){
                home.setVisibility(View.INVISIBLE);
                library=new Library(this);
                library.folder=b.getLong("folder");
                library.owner=b.getLong("owner");
                library.name=b.getString("folderName","");
                library.keyword=b.getString("folderQuery","");
                library.page=b.getInt("page",1);
                library.restoreY=b.getInt("scroll");
                root.addView(library);
                library.load();
            }
            if(b.containsKey("video")){
                openPlayer(b.getString("video"),b.getString("title",""));
                playerPage.userWantsPlay=false;
            }
        }else Updater.check(this, false);
    }

    @Override protected void onSaveInstanceState(Bundle out){
        super.onSaveInstanceState(out);
        if(searchPage!=null){
            out.putString("search",searchPage.keyword);
            out.putInt("page",searchPage.page);
            out.putString("order",searchPage.order);
            out.putInt("scroll",searchPage.scroll.getScrollY());
        }else if(library!=null){
            out.putLong("folder",library.folder);
            out.putLong("owner",library.owner);
            out.putString("folderName",library.name);
            out.putString("folderQuery",library.keyword);
            out.putInt("page",library.page);
            out.putInt("scroll",library.scroll.getScrollY());
        }
        if(playerPage!=null){
            playerPage.savePosition();
            out.putString("video",playerPage.bvid);
            out.putString("title",playerPage.currentTitle);
        }
    }

    void dismissKeyboard() {
        hideKeyboardFrom(query);
        home.requestFocus();
    }

    void hideKeyboardFrom(View view) {
        InputMethodManager imm = (InputMethodManager) getSystemService(INPUT_METHOD_SERVICE);
        if (imm != null && view != null) {
            imm.hideSoftInputFromWindow(view.getWindowToken(), 0);
        }
    }

    boolean allowed(Uri uri) {
        String h = uri.getHost();
        return "https".equals(uri.getScheme()) && h != null && (h.equals("bilibili.com") || h.endsWith(".bilibili.com"));
    }

    void submit() {
        String q = query.getText().toString().trim();
        if (q.isEmpty() || searchPage != null) return;
        dismissKeyboard();
        home.setVisibility(View.INVISIBLE);
        searchPage = new SearchPage(this, q);
        root.addView(searchPage, new FrameLayout.LayoutParams(-1, -1));
    }

    void closeSearch() {
        if (searchPage != null) {
            searchPage.cancel();
            root.removeView(searchPage);
            searchPage = null;
        }
        home.setVisibility(View.VISIBLE);
        query.setText("");
        dismissKeyboard();
    }

    void openLibrary() {
        dismissKeyboard();
        home.setVisibility(View.INVISIBLE);
        library = new Library(this);
        root.addView(library, new FrameLayout.LayoutParams(-1, -1));
        library.load();
    }

    void openPlayer(String bvid, String title) {
        if (playerPage != null) closePlayer();
        dismissKeyboard();
        playerPage = new PlayerPage(this, bvid, title);
        getWindow().setStatusBarColor(0xff000000);
        getWindow().setNavigationBarColor(0xff000000);
        root.addView(playerPage, new FrameLayout.LayoutParams(-1, -1));
    }

    void closePlayer() {
        if (playerPage != null) {
            playerPage.release();
            root.removeView(playerPage);
            playerPage = null;
        }
        int sky = night ? 0xff050d1e : 0xff0074c6;
        getWindow().setStatusBarColor(sky);
        getWindow().setNavigationBarColor(night ? 0xff050d1e : 0xff12384f);
        root.requestApplyInsets();
    }

    void openPage(String q, String url, boolean signingIn) {
        if (web != null) return;
        login = signingIn;
        search = url;
        results = new LinearLayout(this);
        results.setOrientation(LinearLayout.VERTICAL);
        results.setBackgroundColor(surface());
        LinearLayout nav = new LinearLayout(this);
        nav.addView(action(library == null ? "‹  首页" : "‹  收藏", v -> closePage()), dp(76), -1);
        TextView title = action(q, v -> web.loadUrl(search));
        title.setSingleLine();
        title.setEllipsize(android.text.TextUtils.TruncateAt.END);
        nav.addView(title, new LinearLayout.LayoutParams(0, -1, 1));
        nav.addView(action(login ? "已登录" : "浏览器", v -> {
            if (login) { closePage(); return; }
            Uri address = Uri.parse(web.getUrl() == null ? search : web.getUrl());
            if (!allowed(address)) address = Uri.parse(search);
            try { startActivity(new Intent(Intent.ACTION_VIEW, address)); }
            catch (android.content.ActivityNotFoundException ex) { Toast.makeText(this, "未找到浏览器", Toast.LENGTH_SHORT).show(); }
        }), dp(76), -1);
        results.addView(nav, -1, dp(48));
        ProgressBar progress = new ProgressBar(this, null, android.R.attr.progressBarStyleHorizontal);
        results.addView(progress, -1, dp(3));
        web = new WebView(this);
        web.setBackgroundColor(surface());
        CookieManager.getInstance().setAcceptCookie(true);
        web.getSettings().setJavaScriptEnabled(true);
        web.getSettings().setDomStorageEnabled(true);
        web.getSettings().setAllowFileAccess(false);
        web.getSettings().setAllowContentAccess(false);
        web.getSettings().setUseWideViewPort(true);
        web.getSettings().setLoadWithOverviewMode(true);
        web.setWebViewClient(new WebViewClient() {
            @Override
            public boolean shouldOverrideUrlLoading(WebView v, WebResourceRequest request) {
                Uri u = request.getUrl();
                if (login && request.isForMainFrame() && "www.bilibili.com".equals(u.getHost()) && "/".equals(u.getPath())) {
                    v.post(() -> { if (web == v) closePage(); });
                    return true;
                }
                return !allowed(u);
            }
            @Override
            public void onReceivedError(WebView v, WebResourceRequest req, WebResourceError e) {
                if (req.isForMainFrame() && v == web) {
                    Toast.makeText(Main.this, "加载失败，点顶部标题重试", Toast.LENGTH_LONG).show();
                }
            }
        });
        web.setWebChromeClient(new WebChromeClient() {
            @Override
            public void onProgressChanged(WebView v, int n) {
                progress.setProgress(n == 100 ? 0 : n);
            }
        });
        results.addView(web, new LinearLayout.LayoutParams(-1, 0, 1));
        home.setVisibility(View.INVISIBLE);
        root.addView(results);
        web.loadUrl(search);
    }

    void closePage() {
        boolean reload = login;
        login = false;
        disposePage();
        if (library != null) {
            if (reload) {
                CookieManager.getInstance().flush();
                library.load();
            }
        } else {
            reset();
        }
    }

    void disposePage() {
        if (web != null) {
            root.removeView(results);
            results.removeView(web);
            web.stopLoading();
            web.destroy();
            web = null;
            results = null;
        }
    }

    void reset() {
        closePlayer();
        disposePage();
        if (searchPage != null) {
            searchPage.cancel();
            root.removeView(searchPage);
            searchPage = null;
        }
        if (library != null) {
            library.cancel();
            root.removeView(library);
            library = null;
        }
        home.setVisibility(View.VISIBLE);
        query.setText("");
        dismissKeyboard();
    }

    @Override
    public void onBackPressed() {
        if (playerPage != null) {
            if (!playerPage.handleBack()) closePlayer();
        } else if (web != null && web.canGoBack()) {
            web.goBack();
        } else if (web != null) {
            closePage();
        } else if (searchPage != null) {
            closeSearch();
        } else if (library != null) {
            if (!library.back()) reset();
        } else {
            finish();
        }
    }

    @Override
    protected void onNewIntent(Intent intent) {
        super.onNewIntent(intent);
        // A launcher tap or notification brings the existing task forward.
        setIntent(intent);
    }

    @Override
    protected void onPause() {
        if (playerPage != null) playerPage.onHostPause();
        if (web != null) web.onPause();
        super.onPause();
    }

    @Override
    protected void onResume() {
        super.onResume();
        if (web != null) web.onResume();
    }

    @Override
    protected void onDestroy() {
        Updater.unregister(this);
        closePlayer();
        if (searchPage != null) searchPage.cancel();
        if (library != null) library.cancel();
        disposePage();
        super.onDestroy();
    }
}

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
    View full;
    WebChromeClient.CustomViewCallback exitVideo;
    String search;
    boolean night, login;
    Library library;
    ImageView image;
    LinearLayout bar;
    TextView star;
    View go;
    String searchStyle;
    private void paintHome(){
        int sky=night?0xff050d1e:0xff0074c6;
        getWindow().setStatusBarColor(sky);
        getWindow().setNavigationBarColor(night?0xff050d1e:0xff12384f);
        root.setBackgroundColor(sky);
        if(night)image.clearColorFilter();
        else image.setColorFilter(0x590b223b,PorterDuff.Mode.SRC_OVER);
        image.setImageDrawable(null);
        int id=getResources().getConfiguration().orientation==2?R.drawable.sea:R.drawable.portrait;
        image.setImageResource(id);
        image.setTag(id);
        bar.setBackground(pill(night?0xf51b2a40:0xf5eff5f9));
        query.setHintTextColor(night?0xff9db2c8:0xff506b80);
        query.setTextColor(ink());
        star.setTextColor(ink());
        go.setBackground(pill(night?0xff315675:0xff176da7));
    }
    @Override public void onConfigurationChanged(android.content.res.Configuration config){
        super.onConfigurationChanged(config);
        boolean dark=(config.uiMode & android.content.res.Configuration.UI_MODE_NIGHT_MASK)
            ==android.content.res.Configuration.UI_MODE_NIGHT_YES;
        if(night==dark)return;
        night=dark;
        paintHome();
        if(library!=null)library.refreshTheme(library);
        if(web!=null){
            results.setBackgroundColor(surface());
            LinearLayout nav=(LinearLayout)results.getChildAt(0);
            for(int i=0;i<nav.getChildCount();i++)((TextView)nav.getChildAt(i)).setTextColor(ink());
            web.setBackgroundColor(surface());
            styleSearch(web);
        }
    }
    void styleSearch(WebView page){
        if(page!=web || login || library!=null)return;
        if(searchStyle==null){
            try(java.io.InputStream in=getAssets().open("search.css");
                java.util.Scanner scanner=new java.util.Scanner(in,"UTF-8")){
                searchStyle=org.json.JSONObject.quote(scanner.useDelimiter("\\A").next());
            }catch(java.io.IOException e){return;}
        }
        String js="(function(){var root=document.documentElement;if(!root)return;"
            +"var search=location.hostname==='search.bilibili.com'||"
            +"(location.hostname==='m.bilibili.com'&&/^\\/search(?:\\/|$)/.test(location.pathname));"
            +"var sheet=document.getElementById('quiet-search-theme');"
            +"if(!search){root.removeAttribute('data-quiet-night');if(sheet)sheet.remove();return;}"
            +"if(!sheet){sheet=document.createElement('style');sheet.id='quiet-search-theme';"
            +"sheet.textContent="+searchStyle+";(document.head||root).appendChild(sheet);}"
            +(night?"root.setAttribute('data-quiet-night','1');":"root.removeAttribute('data-quiet-night');")
            +"})();";
        page.evaluateJavascript(js,null);
    }
    int surface(){return night?0xff101c2b:0xfff2f6fa;}
    int ink(){return night?0xffc5d9eb:0xff17436a;}
    int dp(int n){return Math.round(n*getResources().getDisplayMetrics().density);}
    GradientDrawable pill(int color){
        GradientDrawable d=new GradientDrawable();
        d.setColor(color);
        d.setCornerRadius(dp(40));
        return d;
    }
    TextView action(String text, View.OnClickListener click){
        TextView v=new TextView(this);
        v.setGravity(Gravity.CENTER);
        v.setText(text);
        v.setTextSize(15);
        v.setTextColor(ink());
        v.setOnClickListener(click);
        return v;
    }
    @Override public void onCreate(Bundle b){
        super.onCreate(b);
        night=(getResources().getConfiguration().uiMode & 48)==32;
        if(android.os.Build.VERSION.SDK_INT>=29)getWindow().getDecorView().setForceDarkAllowed(false);
        root=new FrameLayout(this);
        setContentView(root);
        home=new FrameLayout(this);
        root.addView(home);
        image=new ImageView(this);
        image.setScaleType(ImageView.ScaleType.CENTER_CROP);
        home.addView(image);
        ImageView logo=new ImageView(this);
        logo.setImageResource(R.drawable.moon_tv);
        logo.setContentDescription("静搜");
        logo.setScaleType(ImageView.ScaleType.FIT_CENTER);
        logo.setScaleX(1.56f);
        logo.setScaleY(1.56f);
        home.addView(logo,new FrameLayout.LayoutParams(0,0,Gravity.TOP|Gravity.CENTER_HORIZONTAL));
        bar=new LinearLayout(this);
        bar.setGravity(Gravity.CENTER_VERTICAL);
        bar.setElevation(dp(6));
        bar.setPadding(dp(21),0,dp(5),0);
        home.addView(bar,new FrameLayout.LayoutParams(-2,dp(56),Gravity.TOP|Gravity.CENTER_HORIZONTAL));
        query=new EditText(this);
        query.setBackground(null); query.setId(100);
        query.setPadding(0,0,dp(6),0);
        query.setSingleLine();
        query.setHint("搜索哔哩哔哩");
        query.setTextSize(17);
        query.setImeOptions(EditorInfo.IME_ACTION_SEARCH|EditorInfo.IME_FLAG_NO_EXTRACT_UI);
        query.setOnEditorActionListener((v,id,k)->{
            if(id==EditorInfo.IME_ACTION_SEARCH || (k!=null && k.getKeyCode()==KeyEvent.KEYCODE_ENTER && k.getAction()==KeyEvent.ACTION_DOWN)){
                submit(); return true;
            }
            return false;
        });
        bar.addView(query,new LinearLayout.LayoutParams(0,-1,1));
        star=action("☆",v->openLibrary());
        star.setContentDescription("我的收藏夹");
        star.setTooltipText("我的收藏夹");
        star.setTextSize(26);
        bar.addView(star,dp(48),dp(48));
        go=new View(this){
            protected void onDraw(Canvas c){
                Paint p=new Paint(Paint.ANTI_ALIAS_FLAG);
                p.setColor(Color.WHITE);
                p.setStyle(Paint.Style.STROKE);
                p.setStrokeWidth(dp(2));
                p.setStrokeCap(Paint.Cap.ROUND);
                c.drawCircle(dp(21),dp(21),dp(8),p);
                c.drawLine(dp(27),dp(27),dp(33),dp(33),p);
            }
        };
        go.setWillNotDraw(false);
        go.setContentDescription("搜索");
        go.setOnClickListener(v->submit());
        bar.addView(go,dp(46),dp(46));
        paintHome();
        home.setFocusableInTouchMode(true);
        home.requestFocus();
        home.setOnClickListener(v->dismissKeyboard());
        home.addOnLayoutChangeListener((v,l,t,r,bottom,ol,ot,or,ob)->{
            boolean wide=getResources().getConfiguration().orientation==2;
            int asset=wide?R.drawable.sea:R.drawable.portrait;
            if(!Integer.valueOf(asset).equals(image.getTag())){
                image.setImageResource(asset);
                image.setTag(asset);
            }
            FrameLayout.LayoutParams lp=(FrameLayout.LayoutParams)bar.getLayoutParams();
            int width=Math.min(dp(540),Math.round((r-l)*(wide?.61f:.88f)));
            int height=bottom-t;
            int y=Math.max(0,Math.round(height*(wide?.48f:.39f))-dp(28));
            FrameLayout.LayoutParams mark=(FrameLayout.LayoutParams)logo.getLayoutParams();
            int size=Math.max(0,Math.min(y-dp(8),dp(wide?87:116)));
            if(size<dp(54))size=0;
            int top=Math.max(0,y-size-dp(4));
            if(mark.height!=size || mark.topMargin!=top){
                mark.height=size;
                mark.width=size;
                mark.topMargin=top;
                logo.setLayoutParams(mark);
            }
            if(lp.width!=width || lp.topMargin!=y){
                lp.width=width; lp.topMargin=y;
                bar.setLayoutParams(lp);
            }
        });
        root.setOnApplyWindowInsetsListener((v,i)->{
            v.setPadding(i.getSystemWindowInsetLeft(),i.getSystemWindowInsetTop(),
                i.getSystemWindowInsetRight(),i.getSystemWindowInsetBottom());
            return i;
        });
    }
    void dismissKeyboard(){
        ((InputMethodManager)getSystemService(INPUT_METHOD_SERVICE)).hideSoftInputFromWindow(query.getWindowToken(),0);
        home.requestFocus();
    }
    boolean allowed(Uri uri){
        String h=uri.getHost();
        return "https".equals(uri.getScheme()) && h!=null && (h.equals("bilibili.com") || h.endsWith(".bilibili.com"));
    }
    void submit(){
        String q=query.getText().toString().trim();
        if(q.isEmpty() || web!=null)return;
        dismissKeyboard();
        openPage(q,"https://search.bilibili.com/video?keyword="+Uri.encode(q),false);
    }
    void openLibrary(){
        dismissKeyboard();
        home.setVisibility(View.INVISIBLE);
        library=new Library(this);
        root.addView(library);
        library.load();
    }
    void openPage(String q,String url,boolean signingIn){
        if(web!=null)return;
        login=signingIn;
        search=url;
        results=new LinearLayout(this);
        results.setOrientation(LinearLayout.VERTICAL);
        results.setBackgroundColor(surface());
        LinearLayout nav=new LinearLayout(this);
        nav.addView(action(library==null?"‹  首页":"‹  收藏",v->closePage()),dp(76),-1);
        TextView title=action(q,v->web.loadUrl(search));
        title.setSingleLine();
        title.setEllipsize(android.text.TextUtils.TruncateAt.END);
        nav.addView(title,new LinearLayout.LayoutParams(0,-1,1));
        nav.addView(action(login?"已登录":"浏览器",v->{
            if(login){closePage();return;}
            Uri address=Uri.parse(web.getUrl()==null?search:web.getUrl());
            if(!allowed(address)) address=Uri.parse(search);
            try{startActivity(new Intent(Intent.ACTION_VIEW,address));}
            catch(android.content.ActivityNotFoundException ex){Toast.makeText(this,"未找到浏览器",0).show();}
        }),dp(76),-1);
        results.addView(nav,-1,dp(48));
        ProgressBar progress=new ProgressBar(this,null,android.R.attr.progressBarStyleHorizontal);
        results.addView(progress,-1,dp(3));
        web=new WebView(this);
        web.setBackgroundColor(surface());
        CookieManager.getInstance().setAcceptCookie(true);
        web.getSettings().setJavaScriptEnabled(true);
        web.getSettings().setDomStorageEnabled(true);
        web.getSettings().setAllowFileAccess(false);
        web.getSettings().setAllowContentAccess(false);
        web.getSettings().setUseWideViewPort(true);
        web.getSettings().setLoadWithOverviewMode(true);
        web.setWebViewClient(new WebViewClient(){
            @Override public void onPageCommitVisible(WebView v,String url){styleSearch(v);}
            @Override public void onPageFinished(WebView v,String url){styleSearch(v);}
            @Override public void doUpdateVisitedHistory(WebView v,String url,boolean reload){styleSearch(v);}
            public boolean shouldOverrideUrlLoading(WebView v,WebResourceRequest request){
                Uri u=request.getUrl();
                if(login && request.isForMainFrame() && "www.bilibili.com".equals(u.getHost()) && "/".equals(u.getPath())){
                    v.post(()->{if(web==v)closePage();});return true;
                }
                return !allowed(u);
            }
            public void onReceivedError(WebView v,WebResourceRequest req,WebResourceError e){
                if(req.isForMainFrame() && v==web)Toast.makeText(Main.this,"加载失败，点顶部关键词重试",Toast.LENGTH_LONG).show();
            }
        });
        web.setWebChromeClient(new WebChromeClient(){
            public void onProgressChanged(WebView v,int n){progress.setProgress(n==100?0:n);if(n>=35 && n<85)styleSearch(v);}
            public void onShowCustomView(View v,CustomViewCallback cb){
                if(full!=null || web==null){cb.onCustomViewHidden();return;}
                full=v; exitVideo=cb;
                root.addView(v);
            }
            public void onHideCustomView(){closeVideo();}
        });
        results.addView(web,new LinearLayout.LayoutParams(-1,0,1));
        home.setVisibility(View.INVISIBLE);
        root.addView(results);
        web.loadUrl(search);
    }
    void closeVideo(){
        if(full!=null){
            root.removeView(full); full=null;
            WebChromeClient.CustomViewCallback cb=exitVideo; exitVideo=null;
            cb.onCustomViewHidden();
        }
    }
    void closePage(){
        boolean reload=login;
        login=false;
        disposePage();
        if(library!=null){
            if(reload){CookieManager.getInstance().flush();library.load();}
        }else reset();
    }
    void disposePage(){
        closeVideo();
        if(web!=null){
            root.removeView(results);
            results.removeView(web);
            web.stopLoading(); web.destroy(); web=null; results=null;
        }
    }
    void reset(){
        disposePage();
        if(library!=null){library.cancel();root.removeView(library);library=null;}
        home.setVisibility(View.VISIBLE);
        query.setText("");
        dismissKeyboard();
    }
    @Override public void onBackPressed(){
        if(full!=null)closeVideo();
        else if(web!=null && web.canGoBack())web.goBack();
        else if(web!=null)closePage();
        else if(library!=null){if(!library.back())reset();}
        else finish();
    }
    @Override protected void onNewIntent(Intent intent){super.onNewIntent(intent);reset();}
    @Override protected void onPause(){if(web!=null)web.onPause();super.onPause();}
    @Override protected void onResume(){super.onResume();if(web!=null)web.onResume();}
    @Override protected void onDestroy(){if(library!=null)library.cancel();disposePage();super.onDestroy();}
}

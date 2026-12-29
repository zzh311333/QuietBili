package local.quiet.bili;

import android.view.*;
import android.widget.*;
import android.webkit.CookieManager;
import java.net.URL;
import javax.net.ssl.HttpsURLConnection;
import java.io.*;
import org.json.*;

final class Library extends LinearLayout {
    final Main app;
    final TextView title,back;
    final LinearLayout list;
    final ScrollView scroll;
    long folder,owner;
    int page=1, generation;
    String name="";
    static final String API="https://api.bilibili.com";
    Library(Main a){
        super(a);
        app=a;
        setOrientation(VERTICAL);
        setBackgroundColor(a.surface());
        LinearLayout nav=new LinearLayout(a);
        back=a.action("‹ 首页",v->{if(!back())a.reset();});
        nav.addView(back,a.dp(76),-1);
        title=a.action("我的收藏夹",v->load());
        title.setSingleLine();
        title.setEllipsize(android.text.TextUtils.TruncateAt.END);
        title.setTextSize(18);
        nav.addView(title,new LayoutParams(0,-1,1));
        nav.addView(a.action("刷新",v->load()),a.dp(76),-1);
        addView(nav,-1,a.dp(56));
        scroll=new ScrollView(a);
        list=new LinearLayout(a);
        list.setOrientation(VERTICAL);
        int pad=a.dp(16);
        list.setPadding(pad,pad,pad,pad);
        scroll.addView(list);
        addView(scroll,new LayoutParams(-1,0,1));
    }
    void row(String label,View.OnClickListener listener){
        TextView t=app.action(label,listener);
        t.setClickable(listener!=null);
        t.setTextSize(16);
        int p=app.dp(16);
        t.setPadding(p,p,p,p);
        t.setMinHeight(app.dp(56));
        if(listener!=null){
            t.setGravity(Gravity.START|Gravity.CENTER_VERTICAL);
            android.graphics.drawable.GradientDrawable bg=app.pill(app.night?0xff1a2a3e:0xffffffff);
            bg.setCornerRadius(app.dp(15));
            t.setBackground(bg);
        }
        LayoutParams lp=new LayoutParams(-1,-2);
        lp.bottomMargin=app.dp(10);
        list.addView(t,lp);
    }
    boolean back(){
        if(folder==0)return false;
        folder=0;page=1;load();return true;
    }
    void cancel(){generation++;}
    void login(){
        row("登录后，只显示你创建的收藏夹和其中的视频",null);
        row("登录哔哩哔哩  ›",v->app.openPage("登录后点右侧","https://passport.bilibili.com/login",true));
    }
    void load(){
        int token=++generation;
        long fid=folder;
        int pn=page;
        back.setText(fid==0?"‹ 首页":"‹ 收藏夹");
        title.setText(fid==0?"我的收藏夹":name);
        list.removeAllViews();
        scroll.scrollTo(0,0);
        String cookies=CookieManager.getInstance().getCookie(API+"/x/web-interface/nav");
        if(cookies==null || !cookies.contains("SESSDATA=")){login();return;}
        row("正在读取收藏…",null);
        new Thread(()->{
            try{
                JSONObject user=get("/x/web-interface/nav",cookies);
                long mid=user.optLong("mid");
                if(!user.optBoolean("isLogin") || mid<=0)throw new SignedOut();
                String path=fid==0?"/x/v3/fav/folder/created/list-all?up_mid="+mid:
                    "/x/v3/fav/resource/list?media_id="+fid+"&pn="+pn+"&ps=20&order=mtime&type=0&platform=web";
                JSONObject data=get(path,cookies);
                app.runOnUiThread(()->{
                    if(token!=generation)return;
                    if(fid!=0 && owner!=mid){back();return;}
                    owner=mid;
                    display(data);
                });
            }catch(Exception e){
                app.runOnUiThread(()->{
                    if(token!=generation)return;
                    list.removeAllViews();
                    if(e instanceof SignedOut)login();
                    else{
                        row("暂时无法读取收藏，请检查网络或稍后重试",null);
                        row("重新加载",v->load());
                        row("重新登录",v->app.openPage("登录后点右侧","https://passport.bilibili.com/login",true));
                    }
                });
            }
        }).start();
    }
    void display(JSONObject data){
        list.removeAllViews();
        JSONArray rows=data.optJSONArray(folder==0?"list":"medias");
        for(int i=0;rows!=null && i<rows.length();i++){
            JSONObject r=rows.optJSONObject(i);
            if(r==null)continue;
            String text=r.optString("title","未命名");
            if(folder==0){
                long id=r.optLong("id");
                if(id<=0 || r.optLong("mid",owner)!=owner)continue;
                row(text+"   ·   "+r.optInt("media_count")+" 项",v->{folder=id;name=text;page=1;load();});
            }else{
                String bv=r.optString("bvid",r.optString("bv_id"));
                if(r.optInt("type")!=2 || !bv.matches("BV[A-Za-z0-9]{10}"))continue;
                JSONObject up=r.optJSONObject("upper");
                row(text+(up==null?"":"\n"+up.optString("name")),v->
                    app.openPage(text,"https://player.bilibili.com/player.html?bvid="+bv+"&page=1&autoplay=0&danmaku=0",false));
            }
        }
        if(list.getChildCount()==0)row(folder==0?"还没有收藏夹":"本页没有可播放的收藏视频",null);
        if(page>1)row("‹  上一页",v->{page--;load();});
        if(folder!=0 && data.optBoolean("has_more"))row("下一页  ›",v->{page++;load();});
        if(folder==0)row("退出登录",v->new android.app.AlertDialog.Builder(app)
            .setMessage("清除静搜中的网页登录状态？")
            .setNegativeButton("取消",null)
            .setPositiveButton("退出",(d,w)->{
                cancel();list.removeAllViews();
                CookieManager.getInstance().removeAllCookies(done->{if(app.library==this)load();});
            }).show());
    }
    static class SignedOut extends IOException {}
    static JSONObject get(String path,String cookies)throws Exception{
        HttpsURLConnection c=(HttpsURLConnection)new URL(API+path).openConnection();
        c.setInstanceFollowRedirects(false);
        c.setRequestProperty("Cookie",cookies);
        c.setRequestProperty("Referer","https://space.bilibili.com/");
        c.setRequestProperty("User-Agent",System.getProperty("http.agent","Android"));
        c.setConnectTimeout(10000);c.setReadTimeout(12000);
        try{
            if(c.getResponseCode()!=200)throw new IOException();
            try(BufferedReader reader=new BufferedReader(new InputStreamReader(c.getInputStream(),"UTF-8"))){
                StringBuilder body=new StringBuilder();
                String line;
                while((line=reader.readLine())!=null)body.append(line);
                JSONObject result=new JSONObject(body.toString());
                int code=result.getInt("code");
                if(code==-101)throw new SignedOut();
                if(code!=0)throw new IOException();
                return result.getJSONObject("data");
            }
        }finally{c.disconnect();}
    }
}


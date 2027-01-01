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
    final ImageView more;
    final LinearLayout list;
    final ScrollView scroll;
    long folder,owner;
    int restoreY;
    boolean signedIn;
    int page=1;
    long allAnchor;
    String sort="mtime";
    java.util.List<JSONObject> laterQueue=java.util.Collections.emptyList();
    volatile int generation;
    final Covers covers=new Covers();
    String name="",keyword="";
    final EditText input;
    final LinearLayout filter;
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
        title.setTypeface(android.graphics.Typeface.DEFAULT_BOLD);
        more=new ImageView(a);
        more.setImageResource(R.drawable.more_horizontal);
        more.setScaleType(ImageView.ScaleType.CENTER);
        more.setColorFilter(a.ink());
        more.setOnClickListener(this::menu);
        more.setContentDescription("收藏设置");
        nav.addView(more,a.dp(76),-1);
        addView(nav,-1,a.dp(56));
        filter=new LinearLayout(a);
        filter.setPadding(a.dp(12),0,a.dp(8),a.dp(4));
        input=new EditText(a);
        input.setSingleLine();
        input.setHint("搜索当前收藏夹");
        input.setPadding(a.dp(16),0,a.dp(10),0);
        input.setTextSize(15);
        input.setImeOptions(android.view.inputmethod.EditorInfo.IME_ACTION_SEARCH);
        input.setOnEditorActionListener((v,id,event)->{
            if(event==null||event.getAction()==KeyEvent.ACTION_DOWN)search(input.getText().toString());
            return true;
        });
        filter.addView(input,new LayoutParams(0,-1,1));
        filter.addView(a.action("搜索",v->search(input.getText().toString())),a.dp(52),-1);
        filter.addView(a.action("清空",v->search("")),a.dp(48),-1);
        filter.setVisibility(GONE);
        addView(filter,-1,a.dp(52));
        refreshTheme(input);
        scroll=new ScrollView(a);
        list=new LinearLayout(a);
        list.setOrientation(VERTICAL);
        int pad=a.dp(12);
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
            t.setTag("row");
        }
        LayoutParams lp=new LayoutParams(-1,-2);
        lp.bottomMargin=app.dp(10);
        list.addView(t,lp);
    }
    void search(String q){
        keyword=q.trim();
        page=1;
        restoreY=0;
        load();
    }
    boolean back(){
        if((folder>0||folder==LibraryData.ALL) && (!keyword.isEmpty() || input.length()>0)){search("");return true;}
        if(folder==0)return false;
        folder=0;page=1;restoreY=0;load();return true;
    }
    void cancel(){generation++;covers.clear();}
    @Override protected void onDetachedFromWindow(){
        cancel();
        covers.close();
        super.onDetachedFromWindow();
    }
    private android.graphics.drawable.GradientDrawable rounded(int color,int r){
        android.graphics.drawable.GradientDrawable d=app.pill(color);
        d.setCornerRadius(app.dp(r));return d;
    }
    private TextView text(String s,int size,int color){
        TextView t=new TextView(app);
        t.setText(s);t.setTextSize(size);t.setTextColor(color);return t;
    }
    private void menu(View anchor){
        ActionSheet menu=new ActionSheet(app,folder>0?"收藏夹菜单":"收藏菜单",folder>0?name:null);
        menu.group("收藏夹").action(R.drawable.sheet_refresh,"刷新收藏",this::load);
        if(signedIn){
            if(folder>0||folder==LibraryData.ALL)menu.action(R.drawable.sheet_sort,"排序",this::chooseSort);
            menu.action(R.drawable.sheet_folder,"新建收藏夹",()->editFolder(0));
            if(folder>0)menu.action(R.drawable.sheet_edit,"重命名当前收藏夹",()->editFolder(folder));
        }
        menu.group("本机")
            .action(R.drawable.sheet_history,"观看历史",()->app.localList(false))
            .action(R.drawable.sheet_offline,"离线缓存",()->app.localList(true))
            .action(R.drawable.sheet_search,"本机搜索记录",app::searchHistory)
            .group("应用")
            .action(R.drawable.sheet_appearance,"外观",app::appearance)
            .action(R.drawable.sheet_update,"检查更新","当前 v"+Updater.currentVersion(app),false,()->Updater.check(app,true));
        if(signedIn)menu.action(R.drawable.sheet_logout,"退出登录",null,true,this::logOut);
        menu.show();
    }

    private void chooseSort(){
        String[] values={"mtime","pubtime","view"};
        int checked=sort.equals(values[1])?1:sort.equals(values[2])?2:0;
        new JingliDialog(app).setTitle("收藏夹排序")
            .setSingleChoiceItems(new String[]{"最近收藏","最新发布","播放量"},checked,(d,i)->{
                d.dismiss();
                sort=values[i];
                page=1;
                load();
            }).setNegativeButton("取消",null).show();
    }

    private void logOut(){
        new JingliDialog(app).danger()
            .setTitle("退出登录")
            .setMessage("清除静哩中的网页登录状态？")
            .setNegativeButton("取消",null)
            .setPositiveButton("退出",(d,w)->{
                cancel();
                list.removeAllViews();
                folder=owner=0;
                keyword="";
                page=1;
                signedIn=false;
                CookieManager.getInstance().removeAllCookies(done->{if(app.library==this)load();});
            }).show();
    }

    private interface Change {void run()throws Exception;}

    private void modify(Change change,Runnable success){
        int token=generation;
        new Thread(()->{
            try{
                change.run();
                app.runOnUiThread(()->{
                    if(app.library==this&&token==generation)success.run();
                });
            }catch(Exception e){
                app.runOnUiThread(()->{
                    if(app.library==this)Toast.makeText(app,"操作失败，请检查网络或登录状态",Toast.LENGTH_SHORT).show();
                });
            }
        },"favorite-change").start();
    }

    private void editFolder(long id){
        EditText input=new EditText(app);
        input.setSingleLine();
        input.setText(id>0?name:"");
        new JingliDialog(app).setTitle(id>0?"重命名收藏夹":"新建私密收藏夹").setView(input)
            .setNegativeButton("取消",null).setPositiveButton("保存",(d,w)->{
                String value=input.getText().toString().trim();
                if(value.isEmpty())return;
                modify(()->app.api.changeFolder(id,value),()->{if(id>0)name=value;load();});
            }).show();
    }

    private void videoMenu(String bv,long aid,String title){
        long from=folder;
        long account=owner;
        if(from<=0||aid<=0){
            app.laterMenu(bv,aid,from==LibraryData.LATER,title);
            return;
        }
        new ActionSheet(app,"收藏操作",title)
            .action(R.drawable.action_later,"加入稍后再看",()->app.changeLater(bv,aid,false))
            .action(R.drawable.sheet_move,"移动到其他收藏夹",()->chooseFolder(aid,from,account))
            .action(R.drawable.sheet_remove,"从当前收藏夹移除",null,true,()->
                new JingliDialog(app).danger().setTitle("移除收藏")
                    .setMessage("确定从当前收藏夹移除这个视频？")
                    .setNegativeButton("取消",null).setPositiveButton("移除",(confirm,w)->
                        modify(()->app.api.removeFavorite(aid,from),this::load)).show())
            .show();
    }

    private void chooseFolder(long aid,long from,long account){
        java.util.List<String> names=new java.util.ArrayList<>();
        java.util.List<Long> ids=new java.util.ArrayList<>();
        modify(()->{
            JSONArray rows=app.api.getFavoriteFolders();
            for(int i=0;rows!=null&&i<rows.length();i++){
                JSONObject entry=rows.optJSONObject(i);
                if(entry==null)continue;
                long id=entry.optLong("id");
                if(id<=0||id==from)continue;
                ids.add(id);
                names.add(entry.optString("title"));
            }
        },()->{
            if(names.isEmpty()){
                Toast.makeText(app,"没有其他收藏夹",Toast.LENGTH_SHORT).show();
                return;
            }
            new JingliDialog(app).setTitle("移动到收藏夹")
                .setItems(names.toArray(new String[0]),(select,i)->
                    modify(()->app.api.moveFavorite(aid,from,ids.get(i),account),this::load))
                .setNegativeButton("取消",null).show();
        });
    }

    private void banner(String headline,String note,boolean guest){
        FrameLayout frame=new FrameLayout(app);
        frame.setBackground(rounded(0xff142e4a,22));
        frame.setClipToOutline(true);
        frame.setTag("banner");
        ImageView sea=new ImageView(app){
            // A wrap-content banner must measure its text, never the full wallpaper.
            @Override protected void onMeasure(int w,int h){
                super.onMeasure(w,MeasureSpec.getMode(h)==MeasureSpec.EXACTLY?h:
                    MeasureSpec.makeMeasureSpec(0,MeasureSpec.EXACTLY));
            }
        };
        sea.setImageResource(R.drawable.sea);
        sea.setScaleType(ImageView.ScaleType.CENTER_CROP);
        frame.addView(sea);
        View tint=new View(app);
        tint.setBackground(new android.graphics.drawable.GradientDrawable(
            android.graphics.drawable.GradientDrawable.Orientation.LEFT_RIGHT,new int[]{0xed0d213b,0x990d2748,0x25112f50}));
        frame.addView(tint);
        LinearLayout col=new LinearLayout(app);
        col.setOrientation(VERTICAL);
        col.setGravity(Gravity.CENTER_VERTICAL);
        col.setPadding(app.dp(20),app.dp(16),app.dp(18),app.dp(16));
        ImageView tv=new ImageView(app);
        tv.setImageResource(R.drawable.moon_tv);
        tv.setScaleX(1.7f);tv.setScaleY(1.7f);
        col.addView(tv,app.dp(42),app.dp(42));
        TextView h=text(headline,22,0xffffffff);
        h.setTypeface(android.graphics.Typeface.DEFAULT_BOLD);
        h.setPadding(0,app.dp(8),0,app.dp(4));
        col.addView(h);
        col.addView(text(note,13,0xffd8ebff));
        if(guest){
            TextView sign=text("登录哔哩哔哩  ›",15,0xff0e2947);
            sign.setGravity(Gravity.CENTER);
            sign.setBackground(app.pill(0xffafe6ff));
            sign.setOnClickListener(v->app.openPage("登录后点右侧","https://passport.bilibili.com/login",true));
            LayoutParams lp=new LayoutParams(app.dp(160),app.dp(46));lp.topMargin=app.dp(22);
            col.addView(sign,lp);
        }
        frame.addView(col,-1,-2);
        LayoutParams lp=new LayoutParams(-1,-2);lp.bottomMargin=app.dp(20);
        list.addView(frame,lp);
    }
    private final class LaterCard extends LinearLayout {
        final TextView heading=text("稍后再看",16,app.ink());
        final TextView hint=text("长按视频即可加入",12,app.ink());
        final ImageView arrow=new ImageView(app);

        LaterCard(){
            super(Library.this.app);
            setGravity(Gravity.CENTER_VERTICAL);
            setPadding(app.dp(14),app.dp(12),app.dp(14),app.dp(12));
            ImageView clock=new ImageView(app);
            clock.setImageResource(R.drawable.watch_later);
            addView(clock,app.dp(46),app.dp(46));
            LinearLayout copy=new LinearLayout(app);
            copy.setOrientation(VERTICAL);
            copy.setPadding(app.dp(12),0,app.dp(6),0);
            heading.setTypeface(android.graphics.Typeface.DEFAULT_BOLD);
            hint.setPadding(0,app.dp(3),0,0);
            copy.addView(heading);
            copy.addView(hint);
            addView(copy,new LayoutParams(0,-2,1));
            arrow.setImageResource(R.drawable.chevron_right);
            addView(arrow,app.dp(28),app.dp(28));
            setOnClickListener(v->{folder=LibraryData.LATER;name="稍后再看";page=1;load();});
            paint();
        }
        void paint(){
            boolean dark=app.night;
            android.graphics.drawable.GradientDrawable bg=new android.graphics.drawable.GradientDrawable(
                android.graphics.drawable.GradientDrawable.Orientation.LEFT_RIGHT,
                dark?new int[]{0xff1d3c61,0xff1b2b46}:new int[]{0xffd8edff,0xffe9edff});
            bg.setCornerRadius(app.dp(16));
            setBackground(new android.graphics.drawable.RippleDrawable(
                android.content.res.ColorStateList.valueOf(0x335bafff),bg,null));
            heading.setTextColor(dark?0xffedf6ff:0xff143963);
            hint.setTextColor(dark?0xffaccbe9:0xff425f80);
            arrow.setBackground(app.pill(dark?0x16ffffff:0x99ffffff));
            arrow.setColorFilter(dark?0xffc6dfff:0xff396594);
        }
    }

    private void album(VideoGrid grid,JSONObject item,long id,String label,int index){
        LinearLayout card=new LinearLayout(app);
        card.setOrientation(VERTICAL);
        card.setOnClickListener(v->{folder=id;name=label;page=1;load();});
        int[][] colors={{0xff1b5776,0xff18345e},{0xff735991,0xff362e61},{0xff237678,0xff143e51},{0xffa86461,0xff562e53}};
        int[] pair=colors[index%colors.length];
        FrameLayout art=new FrameLayout(app){
            @Override protected void onMeasure(int w,int h){
                super.onMeasure(w,MeasureSpec.makeMeasureSpec(MeasureSpec.getSize(w)*10/16,MeasureSpec.EXACTLY));
            }
        };
        android.graphics.drawable.GradientDrawable bg=new android.graphics.drawable.GradientDrawable(
            android.graphics.drawable.GradientDrawable.Orientation.TL_BR,pair);
        bg.setCornerRadius(app.dp(16));art.setBackground(bg);art.setClipToOutline(true);
        ImageView pic=new ImageView(app);
        pic.setImageResource(R.drawable.album);
        pic.setScaleType(ImageView.ScaleType.FIT_CENTER);
        art.addView(pic);
        int token=generation;
        covers.load(item.optString("cover"),bmp->app.runOnUiThread(()->{
            if(token!=generation)return;
            pic.setScaleType(ImageView.ScaleType.CENTER_CROP);
            pic.setImageBitmap(bmp);
        }));
        View shade=new View(app);
        shade.setBackground(new android.graphics.drawable.GradientDrawable(
            android.graphics.drawable.GradientDrawable.Orientation.TOP_BOTTOM,new int[]{0,0x04000000,0xa8091428}));
        art.addView(shade);
        TextView count=text(item.optInt("media_count")+" 项",12,0xffffffff);
        count.setTag("badge");
        count.setPadding(app.dp(12),0,app.dp(12),app.dp(9));
        art.addView(count,new FrameLayout.LayoutParams(-2,-2,Gravity.BOTTOM|Gravity.START));
        card.addView(art,-1,-2);
        TextView nameView=text(label,15,app.ink());
        nameView.setTypeface(android.graphics.Typeface.DEFAULT_BOLD);
        nameView.setMaxLines(2);
        nameView.setEllipsize(android.text.TextUtils.TruncateAt.END);
        nameView.setPadding(app.dp(3),app.dp(8),0,0);
        card.addView(nameView,-1,-2);
        grid.addView(card,new ViewGroup.LayoutParams(-1,-2));
    }
    void login(){
        signedIn=false;
        filter.setVisibility(GONE);
        banner("我的收藏","登录后打开收藏夹和稍后再看。",true);
        TextView hint=text("登录由哔哩哔哩提供，静哩不会收集你的账号信息。",13,app.ink());
        hint.setGravity(Gravity.CENTER);
        hint.setPadding(app.dp(20),app.dp(6),app.dp(20),0);
        list.addView(hint);
    }
    void load(){
        int token=++generation;
        covers.clear();
        long fid=folder;
        boolean globalSearch=fid==LibraryData.ALL;
        int pn=page;
        String term=keyword, order=sort;
        long anchor=allAnchor;
        if(input.hasFocus()){app.hideKeyboardFrom(input);input.clearFocus();}
        filter.setVisibility(fid>0||globalSearch?VISIBLE:GONE);
        input.setHint(globalSearch?"搜索全部收藏夹":"搜索当前收藏夹");
        input.setText(term);
        input.setSelection(term.length());
        back.setText(fid==0?"‹ 首页":"‹ 收藏夹");
        title.setText(fid==0?"我的收藏夹":name);
        list.removeAllViews();
        scroll.scrollTo(0,0);
        if(globalSearch&&term.isEmpty()){
            restoreY=0;
            row("输入关键词，搜索全部收藏夹",null);
            return;
        }
        String cookies=CookieManager.getInstance().getCookie(API+"/x/web-interface/nav");
        if(cookies==null || !cookies.contains("SESSDATA=")){login();return;}
        row(globalSearch?"正在搜索收藏…":"正在读取收藏…",null);
        new Thread(()->{
            try{
                JSONObject user=get("/x/web-interface/nav",cookies);
                long mid=user.optLong("mid");
                if(!user.optBoolean("isLogin") || mid<=0)throw new SignedOut();
                if(fid!=0&&owner!=mid){
                    app.runOnUiThread(()->{if(token==generation){keyword="";folder=0;page=1;restoreY=0;load();}});
                    return;
                }
                JSONObject raw=get(LibraryData.path(globalSearch?anchor:fid,mid,pn,term,order,globalSearch),cookies);
                java.util.List<JSONObject> queue=fid==LibraryData.LATER?LibraryData.queue(raw):java.util.Collections.emptyList();
                JSONObject data=fid==LibraryData.LATER?LibraryData.later(raw,pn):raw;
                app.runOnUiThread(()->{
                    if(token!=generation)return;
                    if(fid!=0 && owner!=mid){keyword="";folder=0;page=1;restoreY=0;load();return;}
                    owner=mid;signedIn=true;
                    laterQueue=queue;
                    display(data);
                    if(restoreY>0){
                        int y=restoreY;restoreY=0;
                        scroll.post(()->{if(token==generation)scroll.scrollTo(0,y);});
                    }
                });
            }catch(Exception e){
                app.runOnUiThread(()->{
                    if(token!=generation)return;
                    list.removeAllViews();
                    if(e instanceof SignedOut)login();
                    else if(globalSearch){
                        row("搜索失败，请检查网络或稍后重试",null);
                        row("重试搜索",v->load());
                    }else{
                        row("暂时无法读取收藏，请检查网络或稍后重试",null);
                        row("重新加载",v->load());
                        row("重新登录",v->app.openPage("登录后点右侧","https://passport.bilibili.com/login",true));
                    }
                });
            }
        }).start();
    }
    void video(VideoGrid grid,JSONObject item,String text,String bv){
        LinearLayout card=new LinearLayout(app);
        card.setOrientation(VERTICAL);
        card.setOnClickListener(v->{
            if(folder==LibraryData.LATER)app.openQueuedVideo(bv,text,laterQueue);
            else app.openPlayer(bv,text);
        });
        card.setOnLongClickListener(v->{
            videoMenu(bv,item.optLong("id"),text);
            return true;
        });
        FrameLayout frame=new FrameLayout(app){
            @Override protected void onMeasure(int w,int h){
                super.onMeasure(w,MeasureSpec.makeMeasureSpec(MeasureSpec.getSize(w)*9/16,MeasureSpec.EXACTLY));
            }
        };
        android.graphics.drawable.GradientDrawable base=app.pill(0xff101d31);
        base.setCornerRadius(app.dp(10));
        frame.setBackground(base);
        frame.setClipToOutline(true);
        ImageView picture=new ImageView(app);
        picture.setImageResource(R.drawable.moon_tv);
        picture.setScaleType(ImageView.ScaleType.FIT_CENTER);
        frame.addView(picture);
        int seconds=item.optInt("duration");
        if(seconds>0){
            TextView duration=new TextView(app);
            duration.setText(Covers.duration(seconds));
            duration.setTextColor(0xffffffff);
            duration.setTextSize(11);
            duration.setBackground(app.pill(0xc0000000));
            duration.setPadding(app.dp(5),app.dp(1),app.dp(5),app.dp(1));
            FrameLayout.LayoutParams label=new FrameLayout.LayoutParams(-2,-2,Gravity.BOTTOM|Gravity.END);
            label.bottomMargin=label.rightMargin=app.dp(4);
            frame.addView(duration,label);
        }
        JSONObject stats=item.optJSONObject("cnt_info");
        if(stats!=null && stats.has("play")){
            long n=stats.optLong("play");
            String views=n>=100000000?String.format(java.util.Locale.ROOT,"%.1f亿",n/1e8):
                n>=10000?String.format(java.util.Locale.ROOT,"%.1f万",n/1e4):Long.toString(n);
            TextView plays=new TextView(app);
            plays.setText("▷ "+views);
            plays.setTextColor(0xffffffff);
            plays.setTextSize(11);
            plays.setBackground(app.pill(0xb0000000));
            plays.setPadding(app.dp(5),app.dp(1),app.dp(5),app.dp(1));
            FrameLayout.LayoutParams pos=new FrameLayout.LayoutParams(-2,-2,Gravity.BOTTOM|Gravity.START);
            pos.leftMargin=pos.bottomMargin=app.dp(4);
            frame.addView(plays,pos);
        }
        int watched=app.records.percent(bv);
        if(watched>0){
            ProgressBar progress=new ProgressBar(app,null,android.R.attr.progressBarStyleHorizontal);
            progress.setMax(100);
            progress.setProgress(watched);
            progress.setProgressTintList(android.content.res.ColorStateList.valueOf(app.accent()));
            progress.setContentDescription("已观看 "+watched+"%");
            frame.addView(progress,new FrameLayout.LayoutParams(-1,app.dp(3),Gravity.BOTTOM));
        }
        card.addView(frame,-1,-2);
        LinearLayout copy=new LinearLayout(app);
        copy.setOrientation(VERTICAL);
        copy.setPadding(app.dp(2),app.dp(7),app.dp(2),0);
        TextView heading=new TextView(app);
        heading.setText(text);
        heading.setTextSize(14);
        heading.setTag("heading");
        heading.setTextColor(app.night?0xffe4edf7:0xff152e45);
        heading.setMaxLines(2);
        heading.setEllipsize(android.text.TextUtils.TruncateAt.END);
        copy.addView(heading);
        JSONObject up=item.optJSONObject("upper");
        if(up!=null){
            TextView author=new TextView(app);
            author.setPadding(0,app.dp(6),0,0);
            long pub=item.optLong("pubtime");
            String date=pub>0?"  ·  "+new java.text.SimpleDateFormat("yyyy-MM-dd",java.util.Locale.ROOT)
                .format(new java.util.Date(pub*1000)):"";
            author.setText(up.optString("name")+date);
            author.setSingleLine();
            author.setEllipsize(android.text.TextUtils.TruncateAt.END);
            author.setTextSize(12);
            author.setTag("author");
            author.setTextColor(app.night?0xffa4b6cc:0xff52697f);
            copy.addView(author);
        }
        card.addView(copy,-1,-2);
        grid.addView(card,new ViewGroup.LayoutParams(-1,-2));
        int token=generation;
        covers.load(item.optString("cover"),bitmap->{
            if(token!=generation)return;
            app.runOnUiThread(()->{
                if(token!=generation)return;
                picture.setScaleType(ImageView.ScaleType.CENTER_CROP);
                picture.setImageBitmap(bitmap);
            });
        });
    }
    void refreshTheme(View v){
        if(v==this)setBackgroundColor(app.surface());
        if(v==more){more.setColorFilter(app.ink());return;}
        if(v instanceof LaterCard){((LaterCard)v).paint();return;}
        if(v==input){
            input.setTextColor(app.ink());
            input.setHintTextColor(app.night?0xffa4b6cc:0xff52697f);
            input.setBackground(rounded(app.night?0xff1a2a3e:0xffffffff,16));
            return;
        }
        if("badge".equals(v.getTag()))return;
        if("banner".equals(v.getTag())){
            ImageView sea=(ImageView)((FrameLayout)v).getChildAt(0);
            sea.setImageDrawable(null);sea.setImageResource(R.drawable.sea);return;
        }
        if(v instanceof TextView){
            TextView label=(TextView)v;
            if("author".equals(v.getTag()))label.setTextColor(app.night?0xffa4b6cc:0xff52697f);
            else if("heading".equals(v.getTag()))label.setTextColor(app.night?0xffe4edf7:0xff152e45);
            else if("row".equals(v.getTag())){
                ((android.graphics.drawable.GradientDrawable)v.getBackground()).setColor(app.night?0xff1a2a3e:0xffffffff);
                label.setTextColor(app.ink());
            }else if(v.getBackground()==null)label.setTextColor(app.ink());
        }else if(v instanceof ViewGroup){
            ViewGroup group=(ViewGroup)v;
            for(int i=0;i<group.getChildCount();i++)refreshTheme(group.getChildAt(i));
        }
    }
    void display(JSONObject data){
        list.removeAllViews();
        VideoGrid grid=new VideoGrid(app);
        JSONArray rows=data.optJSONArray(folder==0?"list":"medias");
        if(folder==0){
            banner("我的片单",(rows==null?0:rows.length())+" 个收藏夹",false);
            LayoutParams card=new LayoutParams(-1,-2);
            card.bottomMargin=app.dp(16);
            list.addView(new LaterCard(),card);
            JSONObject first=rows==null?null:rows.optJSONObject(0);
            if(first!=null && first.optLong("id")>0)row("搜索全部收藏夹  ›",v->{
                allAnchor=first.optLong("id");folder=LibraryData.ALL;name="搜索全部收藏夹";keyword="";page=1;load();
            });
        }else if(folder==LibraryData.LATER){
            page=data.optInt("page",1);
            Switch autoplay=new Switch(app);
            autoplay.setText("连续播放列表");
            autoplay.setTextColor(app.ink());
            autoplay.setPadding(app.dp(12),0,app.dp(12),0);
            autoplay.setChecked(app.records.settings.getBoolean("later_queue",false));
            autoplay.setOnCheckedChangeListener((v,value)->app.records.settings.edit().putBoolean("later_queue",value).apply());
            list.addView(autoplay,-1,app.dp(48));
            if(rows!=null && rows.length()>0)row("轻点播放 · 长按移除",null);
        }
        for(int i=0;rows!=null && i<rows.length();i++){
            JSONObject r=rows.optJSONObject(i);
            if(r==null)continue;
            String text=r.optString("title","未命名");
            if(folder==0){
                long id=r.optLong("id");
                if(id<=0 || r.optLong("mid",owner)!=owner)continue;
                album(grid,r,id,text,i);
            }else{
                String bv=r.optString("bvid",r.optString("bv_id"));
                if(r.optInt("type")!=2 || !bv.matches("BV[A-Za-z0-9]{10}"))continue;
                video(grid,r,text,bv);
            }
        }
        if(grid.getChildCount()>0)list.addView(grid,-1,-2);
        else if(folder==LibraryData.LATER)row("暂无可播放视频，长按搜索结果即可添加",null);
        else if(folder==LibraryData.ALL)row("全部收藏夹中没有匹配的视频",null);
        else if(folder!=0)row(keyword.isEmpty()?"本页没有可播放的收藏视频":"当前收藏夹内没有匹配的视频",null);
        if(page>1)row("‹  上一页",v->{page--;load();});
        if(folder!=0 && data.optBoolean("has_more"))row("下一页  ›",v->{page++;load();});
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


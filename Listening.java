package local.quiet.bili;

import android.app.Dialog;
import android.graphics.*;
import android.graphics.drawable.*;
import android.os.SystemClock;
import android.text.*;
import android.view.*;
import android.widget.*;
import java.util.*;

final class Listening extends LinearLayout {
    private static final int WHITE=0xfff2f7ff, SOFT=0xffa7b9d2, SKY=0xff90ddff;
    final PlayerPage p;
    final Main a;
    final ImageView cover;
    final TextView title,by,play,position,total,rate,clock,caption,empty,follow,episode,status;
    final LinearLayout body,controls;
    final FrameLayout stage;
    final ScrollView controlScroll;
    final ListView transcript;
    final SeekBar seek;
    final ListenClock timer=new ListenClock();
    final BaseAdapter lines;
    List<BiliApi.SubtitleCue> data=Collections.emptyList();
    double[] starts={};
    boolean dragging,manual,wide;
    int current=-1;
    Dialog dialog;

    Listening(PlayerPage page){
        super(page.app);
        p=page;a=p.app;
        setOrientation(VERTICAL);
        setClickable(true);
        setBackground(new GradientDrawable(GradientDrawable.Orientation.TL_BR,
            new int[]{0xff203953,0xff101e34,0xff0a1323}));
        LinearLayout bar=row();
        bar.addView(button("‹  看视频",v->p.exitAudioOnlyMode()),dp(86),-1);
        TextView head=label("听视频",16,WHITE);
        head.setTypeface(Typeface.DEFAULT_BOLD);
        bar.addView(head,new LayoutParams(0,-1,1));
        episode=button("选集",v->p.showAllEpisodesDialog());
        bar.addView(episode,dp(86),-1);
        addView(bar,-1,dp(48));

        body=new LinearLayout(a);
        body.setGravity(Gravity.CENTER);
        addView(body,new LayoutParams(-1,0,1));
        stage=new FrameLayout(a);
        body.addView(stage);
        LinearLayout fallback=new LinearLayout(a);
        fallback.setOrientation(VERTICAL);
        fallback.setGravity(Gravity.CENTER);
        fallback.setPadding(dp(22),dp(8),dp(22),dp(8));
        cover=new ImageView(a);
        cover.setImageResource(R.drawable.moon_tv);
        cover.setScaleType(ImageView.ScaleType.FIT_CENTER);
        cover.setBackground(a.pill(0x12000000));
        cover.setClipToOutline(true);
        fallback.addView(cover,new LayoutParams(-1,0,1));
        empty=label("",13,SOFT);
        empty.setPadding(0,dp(14),0,dp(10));
        fallback.addView(empty,-1,-2);
        stage.addView(fallback);
        transcript=new ListView(a);
        transcript.setDivider(null);
        transcript.setVerticalScrollBarEnabled(false);
        transcript.setSelector(new ColorDrawable(0));
        transcript.setClipToPadding(false);
        transcript.setOnScrollListener(new AbsListView.OnScrollListener(){
            public void onScroll(AbsListView v,int f,int n,int count){}
            public void onScrollStateChanged(AbsListView v,int state){
                if(state==SCROLL_STATE_TOUCH_SCROLL)setManual(true);
            }
        });
        transcript.addOnLayoutChangeListener((v,l,t,r,b,ol,ot,or,ob)->{
            if(b-t!=ob-ot){
                int pad=Math.max(0,(b-t)/2-dp(32));
                transcript.setPadding(dp(18),pad,dp(18),pad);
                transcript.post(()->center(false));
            }
        });
        lines=new BaseAdapter(){
            public int getCount(){return data.size();}
            public Object getItem(int i){return data.get(i);}
            public long getItemId(int i){return i;}
            public View getView(int i,View old,ViewGroup parent){
                TextView v=old==null?label("",18,SOFT):(TextView)old;
                v.setGravity(Gravity.START|Gravity.CENTER_VERTICAL);
                v.setPadding(dp(8),dp(12),dp(8),dp(12));
                v.setText(data.get(i).content);
                v.setLineSpacing(dp(4),1);
                paintLine(v,i);
                return v;
            }
        };
        transcript.setAdapter(lines);
        transcript.setOnItemClickListener((parent,v,i,id)->{
            setManual(false);
            p.seekTo((int)Math.round(data.get(i).from*1000));
            center(false);
        });
        stage.addView(transcript);
        follow=button("回到当前句",v->{setManual(false);center(false);});
        follow.setBackground(a.pill(0xff31546d));
        FrameLayout.LayoutParams fl=new FrameLayout.LayoutParams(dp(116),dp(42),Gravity.BOTTOM|Gravity.CENTER_HORIZONTAL);
        fl.bottomMargin=dp(6);
        stage.addView(follow,fl);
        setManual(false);
        controls=new LinearLayout(a);
        controls.setOrientation(VERTICAL);
        controls.setGravity(Gravity.CENTER);
        controlScroll=new ScrollView(a);
        controlScroll.addView(controls);
        controlScroll.setVerticalScrollBarEnabled(false);
        body.addView(controlScroll);
        title=label("",18,WHITE);
        title.setTypeface(Typeface.DEFAULT_BOLD);
        title.setMaxLines(2);
        title.setEllipsize(TextUtils.TruncateAt.END);
        title.setOnLongClickListener(v->p.copyText("标题",title.getText()));
        controls.addView(title,-1,-2);
        by=label("",13,SOFT);
        by.setSingleLine();
        by.setEllipsize(TextUtils.TruncateAt.END);
        by.setOnLongClickListener(v->p.copyText("UP 主名称",by.getText()));
        controls.addView(by,-1,dp(26));
        status=button("",v->{if(p.errorOverlay.getVisibility()==VISIBLE)p.errorOverlay.performClick();});
        status.setTextColor(SKY);
        controls.addView(status,-1,dp(36));
        seek=new SeekBar(a);
        seek.getProgressDrawable().setTint(SKY);
        seek.getThumb().setTint(SKY);
        seek.setContentDescription("播放进度");
        seek.setOnSeekBarChangeListener(new SeekBar.OnSeekBarChangeListener(){
            public void onStartTrackingTouch(SeekBar v){dragging=true;}
            public void onProgressChanged(SeekBar v,int n,boolean user){
                if(user)position.setText(BiliApi.formatMs(n));
            }
            public void onStopTrackingTouch(SeekBar v){
                dragging=false;
                setManual(false);
                p.seekTo(v.getProgress());
            }
        });
        controls.addView(seek,-1,dp(32));
        LinearLayout times=row();
        times.setPadding(dp(12),0,dp(12),0);
        position=label("00:00",12,SOFT);
        total=label("00:00",12,SOFT);
        times.addView(position);
        times.addView(new Space(a),new LayoutParams(0,1,1));
        times.addView(total);
        controls.addView(times,-1,dp(18));
        LinearLayout transport=row();
        transport.addView(button("−15 秒",v->p.seekTo(Math.max(0,p.getCurrentPosMs()-15000))),new LayoutParams(0,-1,1));
        play=button("",v->p.togglePlayPause());
        play.setBackground(a.pill(a.accent()));
        play.setTextColor(0xff092036);
        play.setTextSize(22);
        transport.addView(play,dp(56),dp(56));
        transport.addView(button("+15 秒",v->p.seekTo(Math.min(p.durationMs,p.getCurrentPosMs()+15000))),new LayoutParams(0,-1,1));
        controls.addView(transport,-1,dp(74));
        LinearLayout tools=row();
        caption=button("字幕",v->p.showSubtitleDialog());
        rate=button("",v->options(false));
        clock=button("定时",v->options(true));
        for(TextView v:new TextView[]{caption,rate,clock}){
            v.setBackground(a.pill(0x18c3deff));
            v.setTextSize(13);
            LayoutParams lp=new LayoutParams(0,dp(44),1);
            lp.leftMargin=lp.rightMargin=dp(3);
            tools.addView(v,lp);
        }
        controls.addView(tools,-1,dp(50));
        arrange(false);
    }

    private int dp(int n){return a.dp(n);}
    private LinearLayout row(){
        LinearLayout l=new LinearLayout(a);l.setGravity(Gravity.CENTER);return l;
    }
    private TextView label(String s,int size,int color){
        TextView t=new TextView(a);
        t.setText(s);t.setTextSize(size);t.setTextColor(color);t.setGravity(Gravity.CENTER);
        return t;
    }
    private TextView button(String s,OnClickListener click){
        TextView t=label(s,15,WHITE);t.setOnClickListener(click);return t;
    }
    private void arrange(boolean landscape){
        wide=landscape;
        body.setOrientation(wide?HORIZONTAL:VERTICAL);
        stage.setLayoutParams(wide?new LayoutParams(0,-1,1):new LayoutParams(-1,0,1));
        controlScroll.setLayoutParams(wide?new LayoutParams(0,-2,1):new LayoutParams(-1,-2));
        title.setMaxLines(wide?1:2);
        controls.setPadding(dp(12),dp(4),dp(12),wide?dp(4):dp(20));
    }
    @Override protected void onMeasure(int ws,int hs){
        boolean landscape=MeasureSpec.getSize(ws)>MeasureSpec.getSize(hs) && MeasureSpec.getSize(ws)>=dp(520);
        if(wide!=landscape)arrange(landscape);
        super.onMeasure(ws,hs);
    }
    private void paintLine(TextView t,int i){
        t.setTextSize(16+p.subtitleSizeIdx*2);
        t.setTextColor(i==current?SKY:SOFT);
        t.setTypeface(i==current?Typeface.DEFAULT_BOLD:Typeface.DEFAULT);
    }
    private void setManual(boolean value){
        manual=value;
        follow.setVisibility(value?VISIBLE:GONE);
    }
    private void center(boolean smooth){
        if(manual || data.isEmpty())return;
        int index=Math.max(0,current);
        if(smooth && index>=transcript.getFirstVisiblePosition()-1 && index<=transcript.getLastVisiblePosition()+1)
            transcript.smoothScrollToPositionFromTop(index,0,280);
        else transcript.setSelectionFromTop(index,0);
    }
    void sync(){
        if(!p.audioOnlyMode)return;
        title.setText(p.episodes.isEmpty()?p.currentTitle:p.episodes.get(p.currentEpisodeIndex).part);
        by.setText(p.currentAuthor);
        episode.setVisibility(p.episodes.size()>1?VISIBLE:INVISIBLE);
        rate.setText(PlayerPage.formatSpeed(p.playbackSpeed).replace("x","×"));
        caption.setText(p.activeSubtitleTrack==null?"字幕":"字幕 · 开");
        caption.setTextColor(p.activeSubtitleTrack==null?WHITE:SKY);
        int icon=p.userWantsPlay?R.drawable.control_pause:R.drawable.control_play;
        if(!Integer.valueOf(icon).equals(play.getTag())){
            play.setTag(icon);
            android.graphics.drawable.Drawable glyph=a.getDrawable(icon).mutate();
            glyph.setTint(0xff092036);
            glyph.setBounds(0,0,dp(20),dp(20));
            // A one-character spacer centers the compound icon in this circular button.
            play.setText("​");
            play.setCompoundDrawables(null,glyph,null,null);
        }
        play.setContentDescription(p.userWantsPlay?"暂停":"播放");
        if(data!=p.subtitleCues){
            data=p.subtitleCues;
            starts=new double[data.size()];
            for(int i=0;i<starts.length;i++)starts[i]=data.get(i).from;
            current=-1;setManual(false);
        }
        stage.getChildAt(0).setVisibility(data.isEmpty()?VISIBLE:GONE);
        transcript.setVisibility(data.isEmpty()?GONE:VISIBLE);
        empty.setText(p.loadingTracks?"正在查找字幕…":p.loadingCues?"正在加载字幕…":
            p.subtitleTracks.isEmpty()?"这集暂无可用字幕":p.activeSubtitleTrack==null?"点击「字幕」选择语言":"字幕不可用，点击「字幕」重试");
        lines.notifyDataSetChanged();
        tick();
    }
    void tick(){
        long now=SystemClock.elapsedRealtime();
        if(timer.expire(now)){
            p.setPlaying(false);
            Toast.makeText(a,"定时结束，已暂停",Toast.LENGTH_SHORT).show();
        }
        int left=timer.remaining(now);
        String display=left<0?"本集结束":left==0?"定时":Covers.duration(left);
        if(!display.contentEquals(clock.getText()))clock.setText(display);
        if(clock.getCurrentTextColor()!=(left==0?WHITE:SKY))clock.setTextColor(left==0?WHITE:SKY);
        int pos=p.getCurrentPosMs();
        if(!dragging){
            seek.setMax(Math.max(1,p.durationMs));
            seek.setProgress(pos);
            String time=BiliApi.formatMs(pos);
            if(!time.contentEquals(position.getText()))position.setText(time);
        }
        String length=BiliApi.formatMs(p.durationMs);
        if(!length.contentEquals(total.getText()))total.setText(length);
        boolean failed=p.errorOverlay.getVisibility()==VISIBLE;
        status.setVisibility(failed||p.spinner.getVisibility()==VISIBLE?VISIBLE:GONE);
        if(status.getVisibility()==VISIBLE){
            String state=failed?"播放中断 · 点击重试":"正在缓冲…";
            if(!state.contentEquals(status.getText()))status.setText(state);
        }
        int i=ListenClock.cue(starts,pos);
        if(i>=0 && data.get(i).to*1000+1000<pos){
            if(current>=0){
                current=-1;
                refreshLines();
            }
            return;
        }
        if(i==current)return;
        current=i;
        refreshLines();
        center(true);
    }
    private void refreshLines(){
        for(int j=0;j<transcript.getChildCount();j++)
            paintLine((TextView)transcript.getChildAt(j),j+transcript.getFirstVisiblePosition());
    }
    void options(boolean sleep){
        Dialog sheet=new Dialog(a,android.R.style.Theme_Material_NoActionBar);
        dialog=sheet;
        LinearLayout box=new LinearLayout(a);
        box.setOrientation(VERTICAL);
        box.setPadding(dp(20),dp(16),dp(20),dp(16));
        box.setBackground(a.pill(0xff17283e));
        ((GradientDrawable)box.getBackground()).setCornerRadius(dp(24));
        box.addView(label(sleep?"睡眠定时":"播放速度",18,WHITE),-1,dp(38));
        int[] minutes={10,15,30,45,60,90,-1,0};
        float[] speeds={.5f,.75f,1,1.25f,1.5f,1.75f,2,2.5f,3};
        LinearLayout row=null;
        for(int i=0;i<(sleep?minutes.length:speeds.length);i++){
            if(i%3==0){
                row=row();box.addView(row,-1,dp(54));
            }
            final int n=i;
            TextView t=button(sleep?(i==6?"本集结束":i==7?"取消定时":minutes[i]+" 分钟"):PlayerPage.formatSpeed(speeds[i]).replace("x","×"),v->{
                if(sleep)timer.set(minutes[n],SystemClock.elapsedRealtime());
                else {p.applySpeed(speeds[n]);p.prefs.edit().putFloat("listen_speed",speeds[n]).apply();}
                sheet.dismiss();
                sync();
            });
            boolean selected=sleep?i==6&&timer.remaining(SystemClock.elapsedRealtime())<0:speeds[i]==p.playbackSpeed;
            t.setBackground(a.pill(selected?SKY:0xff263c56));
            if(selected)t.setTextColor(0xff0a192c);
            LayoutParams lp=new LayoutParams(0,dp(44),1);
            lp.leftMargin=lp.rightMargin=dp(4);
            row.addView(t,lp);
        }
        if(sleep){
            TextView custom=button("自定义",v->{sheet.dismiss();customTimer();});
            custom.setBackground(a.pill(0xff263c56));
            LayoutParams lp=new LayoutParams(0,dp(44),1);
            lp.leftMargin=lp.rightMargin=dp(4);
            row.addView(custom,lp);
        }
        ScrollView scroll=new ScrollView(a);scroll.addView(box);
        sheet.setContentView(scroll);
        Window win=sheet.getWindow();
        win.setBackgroundDrawable(new ColorDrawable(Color.TRANSPARENT));
        win.setGravity(Gravity.BOTTOM);
        win.setDimAmount(.5f);
        win.addFlags(WindowManager.LayoutParams.FLAG_DIM_BEHIND);
        sheet.setCanceledOnTouchOutside(true);
        sheet.show();
        win.setLayout(Math.min(dp(500),a.root.getWidth()),-2);
    }

    private void customTimer(){
        EditText input=new EditText(a);
        input.setInputType(InputType.TYPE_CLASS_NUMBER);
        input.setFilters(new InputFilter[]{new InputFilter.LengthFilter(3)});
        input.setHint("1 到 180 分钟");
        android.app.AlertDialog d=new android.app.AlertDialog.Builder(a)
            .setTitle("多少分钟后暂停？").setView(input)
            .setNegativeButton("取消",null).setPositiveButton("开始",null).create();
        dialog=d;
        d.show();
        d.getButton(-1).setOnClickListener(v->{
            int n=0;
            try{n=Integer.parseInt(input.getText().toString());}catch(NumberFormatException ignored){}
            if(n<1||n>180){input.setError("请输入 1 到 180 之间的分钟数");return;}
            timer.set(n,SystemClock.elapsedRealtime());
            d.dismiss();sync();
        });
    }
}

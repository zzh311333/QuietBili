package local.quiet.bili;

import android.app.Dialog;
import android.graphics.*;
import android.graphics.drawable.*;
import android.text.*;
import android.view.*;
import android.widget.*;
import java.util.*;

final class EpisodeSheet extends Dialog {
    final PlayerPage player;
    final Main a;
    final List<PlayerPage.EpisodeItem> matches=new ArrayList<>();
    final ListView list;
    final TextView header;
    static final int BLUE=0xff8edcff, WHITE=0xffedf5ff, GRAY=0xffa3b7ce;
    final BaseAdapter rows=new BaseAdapter(){
        public int getCount(){return matches.size();}
        public Object getItem(int i){return matches.get(i);}
        public long getItemId(int i){return matches.get(i).cid;}
        public View getView(int i,View old,ViewGroup parent){
            Row row=old==null?new Row():(Row)old.getTag();
            row.bind(matches.get(i));
            return row.root;
        }
    };

    private final class Row {
        final LinearLayout root=new LinearLayout(a);
        final GradientDrawable background=round(0xff152338,14);
        final TextView number=text("",14,GRAY), label=text("",15,WHITE), detail=text("",12,GRAY);
        final ProgressBar bar=progress(a,0,1);

        Row(){
            root.setTag(this);
            root.setGravity(Gravity.CENTER_VERTICAL);
            root.setPadding(dp(8),dp(10),dp(12),dp(10));
            root.setBackground(background);
            number.setTypeface(Typeface.DEFAULT_BOLD);
            number.setGravity(Gravity.CENTER);
            root.addView(number,dp(44),-2);
            LinearLayout copy=new LinearLayout(a);
            copy.setOrientation(LinearLayout.VERTICAL);
            label.setMaxLines(2);
            label.setEllipsize(TextUtils.TruncateAt.END);
            copy.addView(label,-1,-2);
            detail.setPadding(0,dp(5),0,0);
            copy.addView(detail);
            copy.addView(bar,-1,dp(8));
            root.addView(copy,new LinearLayout.LayoutParams(0,-2,1));
        }

        void bind(PlayerPage.EpisodeItem item){
            boolean active=player.currentCid==item.cid;
            int saved=active?player.getCurrentPosMs():player.progress.getInt("position."+player.bvid+"."+item.cid,0);
            boolean done=player.progress.getBoolean("done."+player.bvid+"."+item.cid,false);
            background.setColor(active?0xff203d58:0xff152338);
            number.setText(String.format(Locale.ROOT,"%02d",item.index+1));
            number.setTextColor(active?BLUE:GRAY);
            label.setText(item.part);
            label.setTextColor(active?BLUE:WHITE);
            String meta=active?"当前选集":done?"已看完":saved>0?"已看 "+Covers.duration(saved/1000):"未观看";
            if(item.durationSec>0)meta+="   ·   "+Covers.duration(item.durationSec);
            detail.setText(meta);
            detail.setTextColor(active?BLUE:GRAY);
            int progress=done&&!active?1000:Math.min(1000,saved/Math.max(1,item.durationSec));
            bar.setProgress(progress,false);
            bar.setVisibility(item.durationSec>0 && (saved>0 || done&&!active)?View.VISIBLE:View.GONE);
        }
    }
    static ProgressBar progress(Main a,int ms,int length){
        ProgressBar bar=new ProgressBar(a,null,android.R.attr.progressBarStyleHorizontal);
        bar.setMax(1000);
        bar.setProgress(Math.min(1000,ms/Math.max(1,length)));
        bar.setProgressTintList(android.content.res.ColorStateList.valueOf(BLUE));
        bar.setProgressBackgroundTintList(android.content.res.ColorStateList.valueOf(0xff354862));
        bar.setPadding(0,a.dp(4),0,0);
        return bar;
    }
    int dp(int n){return a.dp(n);}
    TextView text(String s,int size,int color){
        TextView v=new TextView(a);
        v.setText(s);v.setTextSize(size);v.setTextColor(color);return v;
    }
    GradientDrawable round(int color,int radius){
        GradientDrawable d=a.pill(color);d.setCornerRadius(dp(radius));return d;
    }
    EpisodeSheet(PlayerPage p){
        super(p.app,android.R.style.Theme_Material_NoActionBar);
        player=p;a=p.app;
        LinearLayout box=new LinearLayout(a);
        box.setOrientation(LinearLayout.VERTICAL);
        box.setBackground(round(0xff0f1b2d,22));
        box.setPadding(dp(16),dp(8),dp(16),dp(10));
        LinearLayout nav=new LinearLayout(a);
        nav.setGravity(Gravity.CENTER_VERTICAL);
        header=text("",18,WHITE);
        header.setTypeface(Typeface.DEFAULT_BOLD);
        nav.addView(header,new LinearLayout.LayoutParams(0,-2,1));
        TextView close=text("完成",15,BLUE);
        close.setGravity(Gravity.CENTER);
        close.setOnClickListener(v->dismiss());
        nav.addView(close,dp(52),dp(48));
        box.addView(nav,-1,-2);
        EditText filter=new EditText(a);
        filter.setHint("搜索标题或集数");
        filter.setTextSize(14);filter.setSingleLine();
        filter.setTextColor(WHITE);filter.setHintTextColor(GRAY);
        filter.setBackground(round(0xff1c3048,14));
        filter.setPadding(dp(15),0,dp(12),0);
        box.addView(filter,-1,dp(44));
        list=new ListView(a);
        list.setPadding(0,dp(12),0,dp(10));
        list.setDivider(new ColorDrawable(Color.TRANSPARENT));
        list.setDividerHeight(dp(7));
        list.setClipToPadding(false);
        list.setAdapter(rows);
        list.setOnItemClickListener((parent,v,i,id)->{
            dismiss();
            if(!p.released)p.switchEpisodeByIndex(matches.get(i).index);
        });
        box.addView(list,new LinearLayout.LayoutParams(-1,0,1));
        filter.addTextChangedListener(new TextWatcher(){
            public void afterTextChanged(Editable s){refresh(s.toString().trim());}
            public void beforeTextChanged(CharSequence t,int s,int c,int n){}
            public void onTextChanged(CharSequence t,int s,int b,int c){}
        });
        setContentView(box);
        Window w=getWindow();
        w.setGravity(Gravity.BOTTOM);
        w.setBackgroundDrawable(new ColorDrawable(Color.TRANSPARENT));
        w.addFlags(WindowManager.LayoutParams.FLAG_DIM_BEHIND);
        w.setDimAmount(.52f);
        w.setSoftInputMode(WindowManager.LayoutParams.SOFT_INPUT_ADJUST_RESIZE|WindowManager.LayoutParams.SOFT_INPUT_STATE_ALWAYS_HIDDEN);
        setCanceledOnTouchOutside(true);
    }
    private void refresh(String q){
        matches.clear();
        String key=q.toLowerCase(Locale.ROOT);
        for(PlayerPage.EpisodeItem e:player.episodes)
            if(e.part.toLowerCase(Locale.ROOT).contains(key)||("p"+(e.index+1)).contains(key))matches.add(e);
        header.setText(q.isEmpty()?"选集    "+(player.currentEpisodeIndex+1)+" / "+matches.size():
            matches.isEmpty()?"没有匹配的选集":"找到 "+matches.size()+" 集");
        rows.notifyDataSetChanged();
        list.setSelection(q.isEmpty()?Math.max(0,player.currentEpisodeIndex-1):0);
    }
    void open(){
        show();
        getWindow().setLayout(Math.min(dp(560),a.root.getWidth()),(int)(a.root.getHeight()*.85));
        refresh("");
    }
}

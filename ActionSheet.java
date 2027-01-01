package local.quiet.bili;

import android.app.Dialog;
import android.content.res.Configuration;
import android.graphics.Color;
import android.graphics.Typeface;
import android.graphics.drawable.ColorDrawable;
import android.text.TextUtils;
import android.view.*;
import android.widget.*;

final class ActionSheet extends Dialog {
    final Main app;
    private final LinearLayout sections;

    ActionSheet(Main app,String title,String context){
        super(app);
        this.app=app;
        requestWindowFeature(Window.FEATURE_NO_TITLE);
        boolean landscape=app.getResources().getConfiguration().orientation==Configuration.ORIENTATION_LANDSCAPE;
        LinearLayout panel=new LinearLayout(app);
        panel.setOrientation(LinearLayout.VERTICAL);
        panel.setClipToOutline(true);
        panel.setBackground(JingliDialog.panel(app));
        panel.setPadding(dp(12),dp(10),dp(12),dp(16));

        if(!landscape){
            View handle=new View(app);
            handle.setBackground(JingliDialog.round(app,app.night?0xff4e647e:0xffb1c3d6,4));
            LinearLayout.LayoutParams mark=new LinearLayout.LayoutParams(dp(32),dp(4));
            mark.gravity=Gravity.CENTER_HORIZONTAL;
            mark.bottomMargin=dp(8);
            panel.addView(handle,mark);
        }

        LinearLayout header=new LinearLayout(app);
        header.setGravity(Gravity.CENTER_VERTICAL);
        header.setPadding(dp(8),0,dp(2),0);
        TextView heading=label(title,19,JingliDialog.ink(app));
        heading.setTypeface(Typeface.DEFAULT_BOLD);
        if(android.os.Build.VERSION.SDK_INT>=28)heading.setAccessibilityHeading(true);
        header.addView(heading,new LinearLayout.LayoutParams(0,-2,1));
        ImageView close=new ImageView(app);
        close.setImageResource(R.drawable.sheet_close);
        close.setColorFilter(JingliDialog.soft(app));
        close.setScaleType(ImageView.ScaleType.CENTER);
        close.setBackground(JingliDialog.ripple(app,JingliDialog.raised(app),14));
        close.setContentDescription("关闭");
        close.setOnClickListener(v->dismiss());
        header.addView(close,dp(44),dp(44));
        panel.addView(header,-1,-2);

        if(!TextUtils.isEmpty(context)){
            TextView detail=label(context,13,JingliDialog.soft(app));
            detail.setMaxLines(2);
            detail.setEllipsize(TextUtils.TruncateAt.END);
            detail.setPadding(dp(8),0,dp(8),dp(6));
            panel.addView(detail,-1,-2);
        }

        ScrollView scroll=new ScrollView(app){
            @Override protected void onMeasure(int w,int h){
                int host=app.root!=null&&app.root.getHeight()>0?app.root.getHeight():app.getResources().getDisplayMetrics().heightPixels;
                int limit=Math.max(dp(56),Math.min((int)(host*(landscape?.76f:.67f)),host-dp(136)));
                if(MeasureSpec.getMode(h)!=MeasureSpec.UNSPECIFIED)limit=Math.min(limit,MeasureSpec.getSize(h));
                super.onMeasure(w,MeasureSpec.makeMeasureSpec(limit,MeasureSpec.AT_MOST));
            }
        };
        scroll.setClipToPadding(false);
        scroll.setPadding(0,dp(7),0,dp(1));
        sections=new LinearLayout(app);
        sections.setOrientation(LinearLayout.VERTICAL);
        scroll.addView(sections);
        panel.addView(scroll,-1,-2);
        setContentView(panel);

        Window window=getWindow();
        window.setBackgroundDrawable(new ColorDrawable(Color.TRANSPARENT));
        window.addFlags(WindowManager.LayoutParams.FLAG_DIM_BEHIND);
        window.setDimAmount(app.night?.58f:.34f);
        window.setGravity(landscape?Gravity.CENTER:Gravity.BOTTOM|Gravity.CENTER_HORIZONTAL);
        WindowManager.LayoutParams config=window.getAttributes();
        config.y=landscape?0:dp(12);
        window.setAttributes(config);
        setCanceledOnTouchOutside(true);
    }

    ActionSheet group(String title){
        TextView name=label(title,12,JingliDialog.soft(app));
        name.setTypeface(Typeface.DEFAULT_BOLD);
        if(android.os.Build.VERSION.SDK_INT>=28)name.setAccessibilityHeading(true);
        name.setPadding(dp(10),dp(12),dp(10),dp(5));
        sections.addView(name,-1,-2);
        return this;
    }

    ActionSheet action(int icon,String title,String detail,boolean danger,Runnable run){
        LinearLayout row=new LinearLayout(app);
        row.setGravity(Gravity.CENTER_VERTICAL);
        row.setPadding(dp(10),dp(7),dp(8),dp(7));
        row.setMinimumHeight(dp(54));
        row.setBackground(JingliDialog.ripple(app,JingliDialog.raised(app),13));
        row.setFocusable(true);
        row.setContentDescription(TextUtils.isEmpty(detail)?title:title+"，"+detail);
        row.setOnClickListener(v->{dismiss();run.run();});

        int tint=danger?JingliDialog.dangerInk(app):JingliDialog.highlight(app);
        ImageView badge=new ImageView(app);
        badge.setImageResource(icon);
        badge.setScaleType(ImageView.ScaleType.CENTER);
        badge.setColorFilter(tint);
        badge.setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_NO);
        badge.setBackground(JingliDialog.round(app,danger?(app.night?0xff482a39:0xffffe8ec)
            :(app.night?0xff294460:0xffdcecff),10));
        row.addView(badge,dp(33),dp(33));

        LinearLayout copy=new LinearLayout(app);
        copy.setOrientation(LinearLayout.VERTICAL);
        copy.setPadding(dp(11),0,dp(5),0);
        copy.setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_NO_HIDE_DESCENDANTS);
        TextView name=label(title,15,danger?tint:JingliDialog.ink(app));
        copy.addView(name,-1,-2);
        if(!TextUtils.isEmpty(detail)){
            TextView hint=label(detail,12,JingliDialog.soft(app));
            hint.setPadding(0,dp(2),0,0);
            copy.addView(hint,-1,-2);
        }
        row.addView(copy,new LinearLayout.LayoutParams(0,-2,1));
        ImageView arrow=new ImageView(app);
        arrow.setImageResource(R.drawable.chevron_right);
        arrow.setColorFilter(JingliDialog.soft(app));
        arrow.setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_NO);
        row.addView(arrow,dp(20),dp(20));
        LinearLayout.LayoutParams pos=new LinearLayout.LayoutParams(-1,-2);
        pos.bottomMargin=dp(5);
        sections.addView(row,pos);
        return this;
    }

    ActionSheet action(int icon,String title,Runnable run){return action(icon,title,null,false,run);}

    @Override public void show(){
        if(app.isFinishing()||app.isDestroyed())return;
        super.show();
        getWindow().setLayout(JingliDialog.width(app,480),WindowManager.LayoutParams.WRAP_CONTENT);
    }

    private int dp(int value){return app.dp(value);}

    private TextView label(String text,int size,int color){
        TextView view=new TextView(app);
        view.setText(text);
        view.setTextSize(size);
        view.setTextColor(color);
        return view;
    }
}

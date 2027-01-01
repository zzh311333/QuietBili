package local.quiet.bili;

import android.app.AlertDialog;
import android.content.Context;
import android.content.DialogInterface;
import android.content.res.ColorStateList;
import android.graphics.Color;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.graphics.drawable.RippleDrawable;
import android.view.*;
import android.widget.*;

final class JingliDialog extends AlertDialog.Builder {
    private final Main app;
    private boolean destructive;

    JingliDialog(Main app){
        super(app,app.night?R.style.JingliDialogDark:R.style.JingliDialogLight);
        this.app=app;
    }

    JingliDialog danger(){
        destructive=true;
        return this;
    }

    @Override public JingliDialog setView(View content){
        if(content instanceof EditText){
            EditText field=(EditText)content;
            field.setSingleLine();
            field.setPadding(app.dp(14),app.dp(8),app.dp(14),app.dp(8));
            field.setMinHeight(app.dp(48));
            field.setTextColor(ink(app));
            field.setHintTextColor(soft(app));
            field.setBackground(round(app,raised(app),13));
            FrameLayout wrapper=new FrameLayout(getContext());
            wrapper.setPadding(app.dp(20),app.dp(6),app.dp(20),0);
            wrapper.addView(field,new FrameLayout.LayoutParams(-1,-2));
            super.setView(wrapper);
        }else{
            super.setView(content);
        }
        return this;
    }

    @Override public JingliDialog setItems(CharSequence[] items,DialogInterface.OnClickListener listener){
        Context context=getContext();
        ArrayAdapter<CharSequence> rows=new ArrayAdapter<CharSequence>(context,android.R.layout.simple_list_item_1,items){
            @Override public View getView(int position,View convert,ViewGroup parent){
                TextView row=convert instanceof TextView?(TextView)convert:new TextView(context);
                row.setText(getItem(position));
                row.setTextColor(ink(app));
                row.setTextSize(15);
                row.setMinHeight(app.dp(48));
                row.setGravity(Gravity.CENTER_VERTICAL);
                row.setPadding(app.dp(16),app.dp(9),app.dp(16),app.dp(9));
                return row;
            }
        };
        super.setAdapter(rows,listener);
        return this;
    }

    @Override public AlertDialog create(){
        AlertDialog dialog=super.create();
        Window window=dialog.getWindow();
        if(window!=null){
            window.setBackgroundDrawable(round(app,surface(app),24));
            window.addFlags(WindowManager.LayoutParams.FLAG_DIM_BEHIND);
            window.setDimAmount(app.night?.58f:.34f);
        }
        dialog.setOnShowListener(value->paint(dialog));
        return dialog;
    }

    @Override public AlertDialog show(){
        AlertDialog dialog=create();
        dialog.show();
        return dialog;
    }

    private void paint(AlertDialog dialog){
        Window window=dialog.getWindow();
        if(window==null)return;
        window.setLayout(width(app,460),WindowManager.LayoutParams.WRAP_CONTENT);
        ListView list=dialog.getListView();
        if(list!=null){
            list.setDivider(null);
            list.setPadding(app.dp(8),app.dp(4),app.dp(8),app.dp(4));
            list.setClipToPadding(false);
        }
        for(int action:new int[]{DialogInterface.BUTTON_POSITIVE,DialogInterface.BUTTON_NEGATIVE,DialogInterface.BUTTON_NEUTRAL}){
            Button button=dialog.getButton(action);
            if(button==null)continue;
            boolean primary=action==DialogInterface.BUTTON_POSITIVE;
            int fill=destructive?dangerInk(app):highlight(app);
            button.setAllCaps(false);
            button.setTextSize(14);
            button.setMinHeight(app.dp(44));
            button.setTypeface(Typeface.DEFAULT,primary?Typeface.BOLD:Typeface.NORMAL);
            button.setTextColor(primary?(app.night?0xff101e31:Color.WHITE):soft(app));
            button.setBackground(ripple(app,primary?fill:Color.TRANSPARENT,13));
        }
    }

    static int width(Main app,int cap){
        int available=app.root!=null&&app.root.getWidth()>0
            ?app.root.getWidth():app.getResources().getDisplayMetrics().widthPixels;
        return Math.min(app.dp(cap),Math.max(1,available-app.dp(24)));
    }

    static int surface(Main app){return app.night?0xff162438:0xfff9fcff;}
    static int raised(Main app){return app.night?0xff1d3049:0xffeaf2fb;}
    static int ink(Main app){return app.night?0xffedf5ff:0xff182e46;}
    static int soft(Main app){return app.night?0xffa9bed6:0xff506782;}
    static int highlight(Main app){return app.night?0xffa2d7ff:0xff17619a;}
    static int dangerInk(Main app){return app.night?0xffffafb3:0xffa3293b;}

    static GradientDrawable round(Main app,int color,int radius){
        GradientDrawable shape=new GradientDrawable();
        shape.setColor(color);
        shape.setCornerRadius(app.dp(radius));
        return shape;
    }

    static GradientDrawable panel(Main app){
        GradientDrawable shape=round(app,surface(app),24);
        shape.setStroke(app.dp(1),app.night?0xff2a405c:0xffdce7f4);
        return shape;
    }

    static RippleDrawable ripple(Main app,int fill,int radius){
        return new RippleDrawable(ColorStateList.valueOf(app.night?0x30afdaff:0x26365e81),
            round(app,fill,radius),round(app,Color.WHITE,radius));
    }
}

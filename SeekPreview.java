package local.quiet.bili;

import android.graphics.*;
import android.view.*;
import android.widget.*;
import org.json.*;

final class SeekPreview {
    final PlayerPage player;
    final Main app;
    final PopupWindow popup;
    final ImageView picture;
    final TextView label;
    final Covers covers=new Covers();
    long cid;
    int displayedCell=-1;
    int request,columns,rows,target,loadedSheet=-1,requestedSheet=-1;
    Bitmap sheet;
    JSONArray time,images;
    boolean started;

    SeekPreview(PlayerPage page){
        player=page;
        app=page.app;
        LinearLayout card=new LinearLayout(app);
        card.setOrientation(LinearLayout.VERTICAL);
        card.setPadding(app.dp(4),app.dp(4),app.dp(4),app.dp(4));
        card.setBackground(app.pill(0xf0222d3b));
        picture=new ImageView(app);
        picture.setScaleType(ImageView.ScaleType.FIT_CENTER);
        picture.setVisibility(View.GONE);
        card.addView(picture,app.dp(128),app.dp(72));
        label=new TextView(app);
        label.setTextColor(Color.WHITE);
        label.setGravity(Gravity.CENTER);
        card.addView(label,-1,app.dp(24));
        popup=new PopupWindow(card,app.dp(136),-2,false);
        popup.setTouchable(false);
        popup.setElevation(app.dp(5));
    }

    void reset(long id){
        request++;
        cid=id;
        started=false;
        time=images=null;
        sheet=null;
        loadedSheet=requestedSheet=displayedCell=-1;
        picture.setImageDrawable(null);
        hide();
    }

    void show(int ms){
        if(player.released||cid<=0||!player.isShown())return;
        target=ms;
        label.setText(BiliApi.formatMs(ms));
        if(!popup.isShowing()){
            picture.setVisibility(View.GONE);
            popup.showAsDropDown(player.seekBar,0,-app.dp(104),Gravity.CENTER_HORIZONTAL);
        }
        if(!started){
            started=true;
            long id=cid;
            int token=request;
            new Thread(()->{
                try{
                    JSONObject info=app.api.videoShots(player.bvid,id);
                    app.runOnUiThread(()->{
                        if(player.released||token!=request)return;
                        time=info.optJSONArray("index");
                        images=info.optJSONArray("image");
                        columns=info.optInt("img_x_len");
                        rows=info.optInt("img_y_len");
                        frame();
                    });
                }catch(Exception ignored){}
            },"seek-thumbnails").start();
        }
        frame();
    }

    private void frame(){
        if(!popup.isShowing()||time==null||images==null||time.length()==0||columns<1||columns>20||rows<1||rows>20)return;
        int lo=0,hi=time.length();
        while(lo<hi){
            int mid=(lo+hi)/2;
            if(time.optInt(mid)<=target/1000)lo=mid+1;else hi=mid;
        }
        int cell=Math.max(0,lo-1);
        int index=cell/(columns*rows);
        if(index>=images.length())return;
        if(index!=loadedSheet){
            picture.setVisibility(View.GONE);
            if(index==requestedSheet)return;
            requestedSheet=index;
            int token=request;
            covers.loadSheet(images.optString(index),bitmap->app.runOnUiThread(()->{
                if(player.released||token!=request||requestedSheet!=index)return;
                sheet=bitmap;
                loadedSheet=index;
                frame();
            }));
            return;
        }
        if(displayedCell==cell){picture.setVisibility(View.VISIBLE);return;}
        int x=cell%columns,y=cell/columns%rows;
        int w=sheet.getWidth()/columns,h=sheet.getHeight()/rows;
        if(w<1||h<1)return;
        picture.setImageBitmap(Bitmap.createBitmap(sheet,x*w,y*h,w,h));
        displayedCell=cell;
        picture.setVisibility(View.VISIBLE);
    }

    void hide(){popup.dismiss();}
    void close(){request++;hide();covers.close();}
}

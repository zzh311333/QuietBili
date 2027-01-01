package local.quiet.bili;

import android.app.AlertDialog;
import android.content.Intent;
import android.graphics.*;
import android.media.ExifInterface;
import android.net.Uri;
import android.util.AtomicFile;
import android.widget.Toast;
import java.io.*;
import java.util.concurrent.*;

final class Wallpaper {
    static final int DAY=260, NIGHT=261;
    private static final ExecutorService worker=Executors.newSingleThreadExecutor();
    private final Main app;
    private int generation;

    Wallpaper(Main app){this.app=app;}
    private AtomicFile file(int slot){
        return new AtomicFile(new File(app.getFilesDir(),slot==DAY?"day.jpg":"night.jpg"));
    }
    void menu(){
        new AlertDialog.Builder(app).setTitle("首页壁纸")
            .setItems(new String[]{"选择日间壁纸","选择夜间壁纸","恢复默认日间壁纸","恢复默认夜间壁纸"},(d,i)->{
                int slot=i%2==0?DAY:NIGHT;
                if(i<2){
                    Intent pick=new Intent(Intent.ACTION_OPEN_DOCUMENT).addCategory(Intent.CATEGORY_OPENABLE).setType("image/*");
                    try{app.startActivityForResult(pick,slot);}
                    catch(android.content.ActivityNotFoundException e){toast("没有可用的图片选择器");}
                }else{
                    new AlertDialog.Builder(app).setMessage("恢复默认壁纸？原照片会保留。")
                        .setPositiveButton("恢复",(dlg,w)->worker.execute(()->{
                            file(slot).delete();
                            changed("已恢复默认壁纸");
                        })).setNegativeButton("取消",null).show();
                }
            }).show();
    }
    void show(int resource){
        int token=++generation;
        int slot=app.night?NIGHT:DAY;
        app.image.setTag(resource);
        app.image.setImageDrawable(null);
        app.image.setImageResource(resource);
        if(app.night)app.image.clearColorFilter();
        else app.image.setColorFilter(0x590b223b,PorterDuff.Mode.SRC_OVER);
        worker.execute(()->{
            try(FileInputStream in=file(slot).openRead()){
                Bitmap bmp=BitmapFactory.decodeStream(in);
                if(bmp!=null)app.runOnUiThread(()->{
                    if(app.isDestroyed()||token!=generation)return;
                    app.image.setImageBitmap(bmp);
                    app.image.setColorFilter(slot==NIGHT?0x85041024:0x330b223b,PorterDuff.Mode.SRC_OVER);
                });
            }catch(IOException|OutOfMemoryError ignored){} // Keep bundled art.
        });
    }
    void save(int slot,Uri uri){
        worker.execute(()->{
            AtomicFile target=file(slot);
            FileOutputStream out=null;
            Bitmap bmp=null;
            try{
                bmp=read(uri);
                out=target.startWrite();
                if(!bmp.compress(Bitmap.CompressFormat.JPEG,92,out))throw new IOException();
                target.finishWrite(out);
                out=null;
                changed(slot==DAY?"日间壁纸已保存":"夜间壁纸已保存");
            }catch(Exception|OutOfMemoryError e){
                if(out!=null)target.failWrite(out);
                app.runOnUiThread(()->toast("无法保存这张图片，请换一张试试"));
            }finally{
                if(bmp!=null)bmp.recycle();
            }
        });
    }
    private Bitmap read(Uri uri)throws IOException{
        BitmapFactory.Options opt=new BitmapFactory.Options();
        opt.inJustDecodeBounds=true;
        try(InputStream in=app.getContentResolver().openInputStream(uri)){BitmapFactory.decodeStream(in,null,opt);}
        if(opt.outWidth<=0||opt.outHeight<=0)throw new IOException();
        opt.inSampleSize=1;
        while(Math.max(opt.outWidth,opt.outHeight)/opt.inSampleSize>2560)opt.inSampleSize*=2;
        opt.inJustDecodeBounds=false;
        int orientation=1;
        try(InputStream in=app.getContentResolver().openInputStream(uri)){
            orientation=new ExifInterface(in).getAttributeInt(ExifInterface.TAG_ORIENTATION,1);
        }catch(IOException ignored){}
        Bitmap src;
        try(InputStream in=app.getContentResolver().openInputStream(uri)){src=BitmapFactory.decodeStream(in,null,opt);}
        if(src==null)throw new IOException();
        Matrix m=new Matrix();
        switch(orientation){
            case 2:m.setScale(-1,1);break;
            case 3:m.setRotate(180);break;
            case 4:m.setScale(1,-1);break;
            case 5:m.setRotate(90);m.postScale(-1,1);break;
            case 6:m.setRotate(90);break;
            case 7:m.setRotate(270);m.postScale(-1,1);break;
            case 8:m.setRotate(270);break;
            default:return src;
        }
        Bitmap rotated=null;
        try{
            rotated=Bitmap.createBitmap(src,0,0,src.getWidth(),src.getHeight(),m,true);
            return rotated;
        }finally{
            if(rotated!=src)src.recycle();
        }
    }
    private void changed(String msg){
        app.runOnUiThread(()->{
            if(app.isDestroyed())return;
            show((Integer)app.image.getTag());
            toast(msg);
        });
    }
    private void toast(String msg){Toast.makeText(app,msg,Toast.LENGTH_SHORT).show();}
}

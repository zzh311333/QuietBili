package local.quiet.bili;

import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import java.io.*;
import java.net.URI;
import java.util.Locale;
import java.util.concurrent.*;
import java.util.function.Consumer;
import javax.net.ssl.HttpsURLConnection;

final class Covers {
    private final ThreadPoolExecutor pool=new ThreadPoolExecutor(3,3,0L,
        TimeUnit.MILLISECONDS,new LinkedBlockingQueue<>());
    void clear(){pool.getQueue().clear();}
    void close(){pool.shutdownNow();}
    static String duration(int s){
        return s>=3600?String.format(Locale.ROOT,"%d:%02d:%02d",s/3600,s/60%60,s%60)
            :String.format(Locale.ROOT,"%02d:%02d",s/60,s%60);
    }
    static String address(String raw){
        try{
            URI uri=URI.create(raw.startsWith("//")?"https:"+raw:raw);
            String host=uri.getHost();
            if(host==null || !host.endsWith(".hdslb.com") || uri.getUserInfo()!=null
                || uri.getPort()!=-1 || !("https".equals(uri.getScheme()) || "http".equals(uri.getScheme())))return null;
            String path=uri.getRawPath();
            if(!path.startsWith("/bfs/"))return null;
            return "https://"+host+path;
        }catch(IllegalArgumentException e){return null;}
    }
    void load(String raw,Consumer<Bitmap> done){
        String url=address(raw);
        if(url==null)return;
        pool.execute(()->{
            Bitmap image=null;
            try{image=fetch(url+"@480w_270h_1c.webp");}catch(IOException ignored){}
            if(image==null && !Thread.currentThread().isInterrupted()){
                try{image=fetch(url);}catch(IOException ignored){}
            }
            if(image!=null)done.accept(image);
        });
    }
    void loadSheet(String raw,Consumer<Bitmap> done){
        String url=address(raw);
        if(url==null)return;
        pool.execute(()->{
            try{
                Bitmap bitmap=fetch(url,2048);
                if(bitmap!=null)done.accept(bitmap);
            }catch(IOException ignored){}
        });
    }
    private static Bitmap fetch(String url)throws IOException{return fetch(url,720);}
    private static Bitmap fetch(String url,int maxSide)throws IOException{
        HttpsURLConnection c=(HttpsURLConnection)URI.create(url).toURL().openConnection();
        c.setConnectTimeout(5000);
        c.setReadTimeout(8000);
        c.setInstanceFollowRedirects(false);
        c.setRequestProperty("Referer","https://www.bilibili.com/");
        try{
            int limit=3*1024*1024;
            if(c.getResponseCode()!=200 || c.getContentLengthLong()>limit)return null;
            try(InputStream in=c.getInputStream()){
                ByteArrayOutputStream bytes=new ByteArrayOutputStream();
                byte[] buf=new byte[8192];
                for(int n;(n=in.read(buf))!=-1;){
                    if(bytes.size()+n>limit || Thread.currentThread().isInterrupted())return null;
                    bytes.write(buf,0,n);
                }
                byte[] data=bytes.toByteArray();
                BitmapFactory.Options opts=new BitmapFactory.Options();
                opts.inJustDecodeBounds=true;
                BitmapFactory.decodeByteArray(data,0,data.length,opts);
                if(opts.outWidth<=0 || opts.outHeight<=0)return null;
                opts.inSampleSize=1;
                while(Math.max(opts.outWidth,opts.outHeight)/opts.inSampleSize>maxSide)opts.inSampleSize*=2;
                opts.inJustDecodeBounds=false;
                return BitmapFactory.decodeByteArray(data,0,data.length,opts);
            }
        }finally{c.disconnect();}
    }
}

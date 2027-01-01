package local.quiet.bili;

import android.content.Context;
import androidx.media3.datasource.DataSpec;
import androidx.media3.datasource.DefaultHttpDataSource;
import java.io.*;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.StandardCopyOption;
import java.util.*;
import org.json.*;

final class OfflineVideo {
    private static final long LIMIT=1024L*1024*1024;
    final File root;

    OfflineVideo(Context context){root=new File(context.getFilesDir(),"offline_video");}

    private File folder(String bv,long cid){
        if(!bv.matches("BV[A-Za-z0-9]{10}")||cid<=0)throw new IllegalArgumentException();
        return new File(new File(root,bv),Long.toString(cid));
    }

    JSONObject info(String bv,long preferred){
        if(preferred>0){
            JSONObject exact=metadata(folder(bv,preferred));
            if(exact!=null)return exact;
        }
        File[] parts=new File(root,bv).listFiles();
        if(parts!=null)for(File part:parts){
            JSONObject data=metadata(part);
            if(data!=null)return data;
        }
        return null;
    }

    private JSONObject metadata(File dir){
        try{
            if(!new File(dir,"video").isFile())return null;
            return new JSONObject(new String(Files.readAllBytes(new File(dir,"info.json").toPath()),StandardCharsets.UTF_8));
        }catch(Exception e){return null;}
    }

    BiliApi.StreamBundle stream(String bv,long cid){
        File dir=folder(bv,cid);
        JSONObject data=metadata(dir);
        if(data==null)return null;
        File audio=new File(dir,"audio");
        if(data.optBoolean("separate_audio")&&!audio.isFile())return null;
        return new BiliApi.StreamBundle(android.net.Uri.fromFile(new File(dir,"video")).toString(),
            audio.isFile()?android.net.Uri.fromFile(audio).toString():null,data.optInt("cached_qn",64),audio.isFile());
    }

    List<JSONObject> items(){
        List<JSONObject> items=new ArrayList<>();
        File[] videos=root.listFiles();
        if(videos!=null)for(File video:videos){
            File[] parts=video.listFiles();
            if(parts!=null)for(File part:parts){
                JSONObject data=metadata(part);
                if(data!=null)items.add(data);
            }
        }
        return items;
    }

    synchronized void save(BiliApi api,String bv,long cid,int q,JSONObject info)throws Exception{
        if(stream(bv,cid)!=null)return;
        File dir=folder(bv,cid);
        if(!dir.isDirectory()&&!dir.mkdirs())throw new IOException();
        BiliApi.StreamBundle bundle=BiliApi.selectStreams(api.getPlayUrlDash(bv,cid,q),q,0);
        if(bundle==null||bundle.isDash&&bundle.audioUrl==null)throw new IOException();
        try{
            long bytes=download(api,bundle.videoUrl,new File(dir,"video.part"),LIMIT);
            if(bundle.audioUrl!=null)download(api,bundle.audioUrl,new File(dir,"audio.part"),LIMIT-bytes);
            Files.move(new File(dir,"video.part").toPath(),new File(dir,"video").toPath(),StandardCopyOption.REPLACE_EXISTING);
            if(bundle.audioUrl!=null)Files.move(new File(dir,"audio.part").toPath(),new File(dir,"audio").toPath(),StandardCopyOption.REPLACE_EXISTING);
            JSONObject metadata=new JSONObject(info.toString()).put("cached_cid",cid)
                .put("bvid",bv).put("cached_qn",bundle.qn).put("separate_audio",bundle.audioUrl!=null);
            File temp=new File(dir,"info.part");
            Files.write(temp.toPath(),metadata.toString().getBytes(StandardCharsets.UTF_8));
            Files.move(temp.toPath(),new File(dir,"info.json").toPath(),StandardCopyOption.REPLACE_EXISTING);
        }finally{
            for(String name:new String[]{"video.part","audio.part","info.part"})new File(dir,name).delete();
            if(!new File(dir,"info.json").exists())deleteFiles(dir);
        }
    }

    private long download(BiliApi api,String url,File target,long limit)throws Exception{
        if(!url.startsWith("https://"))throw new IOException();
        DefaultHttpDataSource io=new DefaultHttpDataSource.Factory().setDefaultRequestProperties(api.mediaHeaders())
            .setConnectTimeoutMs(8000).setReadTimeoutMs(14000).createDataSource();
        try{
            long expected=io.open(new DataSpec(android.net.Uri.parse(url)));
            if(expected>limit || limit<=0)throw new IOException("缓存空间不足");
            try(OutputStream out=new BufferedOutputStream(new FileOutputStream(target))){
                byte[] buf=new byte[65536];
                long total=0;
                for(int n;(n=io.read(buf,0,buf.length))!=-1;){
                    total+=n;
                    if(total>limit||Thread.currentThread().isInterrupted())throw new InterruptedIOException();
                    out.write(buf,0,n);
                }
                if(total==0||expected>=0&&expected!=total)throw new IOException();
                return total;
            }
        }finally{io.close();}
    }

    synchronized void remove(String bv,long cid){deleteFiles(folder(bv,cid));}
    private void deleteFiles(File dir){
        File[] files=dir.listFiles();
        if(files!=null)for(File file:files)file.delete();
        dir.delete();
    }
}

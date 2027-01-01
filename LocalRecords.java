package local.quiet.bili;

import android.content.Context;
import android.content.SharedPreferences;
import org.json.JSONObject;
import java.util.*;

final class LocalRecords {
    final SharedPreferences settings, progress, searches;
    LocalRecords(Context context) {
        settings=context.getSharedPreferences("jingli_prefs",Context.MODE_PRIVATE);
        progress=context.getSharedPreferences("jingli_progress",Context.MODE_PRIVATE);
        searches=context.getSharedPreferences("jingli_searches",Context.MODE_PRIVATE);
        if (!settings.getBoolean("progress_migrated",false)) migrate();
    }

    private void migrate(){
        SharedPreferences.Editor destination=progress.edit();
        SharedPreferences.Editor source=settings.edit();
        for(Map.Entry<String,?> entry:settings.getAll().entrySet()){
            String k=entry.getKey();
            Object v=entry.getValue();
            if(k.startsWith("position.") && v instanceof Integer)destination.putInt(k,(Integer)v);
            else if(k.startsWith("episode.") && v instanceof Long)destination.putLong(k,(Long)v);
            else if(k.startsWith("done.") && v instanceof Boolean)destination.putBoolean(k,(Boolean)v);
            else continue;
            source.remove(k);
        }
        if(destination.commit())source.putBoolean("progress_migrated",true).apply();
    }

    void remember(String bv,String title,String cover,long cid,int duration,SharedPreferences.Editor editor){
        try{
            JSONObject data=new JSONObject().put("title",title).put("cover",cover)
                .put("cid",cid).put("duration",duration).put("time",System.currentTimeMillis());
            editor.putString("history."+bv,data.toString());
        }catch(org.json.JSONException ignored){}
    }

    JSONObject history(String bv){
        try{return new JSONObject(progress.getString("history."+bv,"{}"));}
        catch(org.json.JSONException e){return new JSONObject();}
    }

    int percent(String bv){
        JSONObject h=history(bv);
        long cid=h.optLong("cid",progress.getLong("episode."+bv,0));
        if(progress.getBoolean("done."+bv+"."+cid,false))return 100;
        int length=h.optInt("duration");
        return length<=0?0:Math.min(100,(int)(100L*progress.getInt("position."+bv+"."+cid,0)/length));
    }

    List<String> recent(){
        List<String> items=new ArrayList<>();
        for(String k:progress.getAll().keySet()){
            if(k.startsWith("history."))items.add(k.substring(8));
            if(k.startsWith("episode.")&&!progress.contains("history."+k.substring(8)))items.add(k.substring(8));
        }
        items.sort(Comparator.comparingLong((String bv)->history(bv).optLong("time")).reversed());
        return items;
    }

    void searched(String q){
        if(!settings.getBoolean("keep_search",true))return;
        List<String> terms=terms();
        terms.remove(q);terms.add(0,q);
        if(terms.size()>30)terms=terms.subList(0,30);
        searches.edit().putString("terms",new org.json.JSONArray(terms).toString()).apply();
    }

    List<String> terms(){
        List<String> out=new ArrayList<>();
        try{
            org.json.JSONArray array=new org.json.JSONArray(searches.getString("terms","[]"));
            for(int i=0;i<array.length();i++)out.add(array.getString(i));
        }catch(org.json.JSONException ignored){}
        return out;
    }
}

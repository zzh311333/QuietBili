package local.quiet.bili;

import java.net.URLEncoder;
import org.json.*;

final class LibraryData {
    static final long LATER=-1, ALL=-2;
    static final int SIZE=20;

    static String path(long folder,long mid,int page,String keyword)throws java.io.IOException{
        return path(folder,mid,page,keyword,"mtime",false);
    }

    static String path(long folder,long mid,int page,String keyword,String order,boolean all)throws java.io.IOException{
        if(folder==LATER)return "/x/v2/history/toview";
        if(folder==0)return "/x/v3/fav/folder/created/list-all?up_mid="+mid;
        return "/x/v3/fav/resource/list?media_id="+folder+"&pn="+page+"&ps="+SIZE+
            "&order="+order+"&type="+(all?1:0)+"&platform=web"+(keyword.isEmpty()?"":"&keyword="+URLEncoder.encode(keyword,"UTF-8"));
    }

    static java.util.List<JSONObject> queue(JSONObject data){
        java.util.List<JSONObject> result=new java.util.ArrayList<>();
        JSONArray rows=data.optJSONArray("list");
        for(int i=0;rows!=null&&i<rows.length();i++){
            JSONObject row=rows.optJSONObject(i);
            if(row!=null&&row.optString("bvid").matches("BV[A-Za-z0-9]{10}"))result.add(row);
        }
        return result;
    }

    // The watch-later endpoint returns a single list. Only inflate one page of cards.
    static JSONObject later(JSONObject data,int requested)throws JSONException{
        JSONArray all=data.optJSONArray("list");
        if(all==null&&data.optInt("count",-1)!=0)throw new JSONException("Missing list");
        JSONArray valid=new JSONArray();
        for(int i=0;all!=null&&i<all.length();i++){
            JSONObject item=all.optJSONObject(i);
            if(item!=null&&item.optString("bvid").matches("BV[A-Za-z0-9]{10}"))valid.put(item);
        }
        int page=Math.max(1,Math.min(requested,(valid.length()+SIZE-1)/SIZE));
        JSONArray rows=new JSONArray();
        for(int i=(page-1)*SIZE;i<Math.min(page*SIZE,valid.length());i++){
            JSONObject item=valid.getJSONObject(i);
            JSONObject stat=item.optJSONObject("stat");
            JSONObject card=new JSONObject().put("type",2).put("id",item.optLong("aid"))
                .put("bvid",item.getString("bvid")).put("title",item.optString("title","未命名"))
                .put("duration",item.optInt("duration")).put("cover",item.optString("pic"))
                .put("upper",item.optJSONObject("owner")).put("pubtime",item.optLong("pubdate"));
            if(stat!=null&&stat.has("view"))card.put("cnt_info",new JSONObject().put("play",stat.optLong("view")));
            rows.put(card);
        }
        return new JSONObject().put("medias",rows).put("page",page).put("has_more",page*SIZE<valid.length());
    }
}

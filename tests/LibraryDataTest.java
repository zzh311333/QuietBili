package local.quiet.bili;

import org.json.*;

public final class LibraryDataTest {
    public static void main(String[] args)throws Exception{
        String path=LibraryData.path(123,456,3,"数学 &+");
        assert path.contains("media_id=123&pn=3&ps=20");
        assert path.contains("&type=0&");
        assert path.endsWith("&keyword=%E6%95%B0%E5%AD%A6+%26%2B");
        assert !LibraryData.path(123,456,1,"").contains("keyword");
        assert LibraryData.path(-1,456,1,"").equals("/x/v2/history/toview");
        JSONArray rows=new JSONArray();
        JSONObject data=new JSONObject().put("list",rows);
        assert LibraryData.later(data,1).getJSONArray("medias").length()==0;
        rows.put(new JSONObject());
        for(int i=1;i<=21;i++)rows.put(new JSONObject().put("aid",i)
            .put("bvid","BV1234567890").put("pic","cover").put("owner",new JSONObject().put("name","UP"))
            .put("stat",new JSONObject().put("view",45)));
        JSONObject first=LibraryData.later(data,1);
        assert first.getBoolean("has_more") && first.getJSONArray("medias").length()==20;
        JSONObject last=LibraryData.later(data,2);
        assert !last.getBoolean("has_more") && last.getJSONArray("medias").length()==1;
        JSONObject card=last.getJSONArray("medias").getJSONObject(0);
        assert card.getLong("id")==21 && card.getString("cover").equals("cover");
        assert card.getJSONObject("upper").getString("name").equals("UP");
        assert card.getJSONObject("cnt_info").getLong("play")==45;
        rows.remove(21);
        assert LibraryData.later(data,2).getInt("page")==1;
        System.out.println("LibraryData OK");
    }
}

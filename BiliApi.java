package local.quiet.bili;

import android.content.Context;
import android.content.SharedPreferences;
import android.util.Xml;
import android.webkit.CookieManager;
import java.io.*;
import java.net.URL;
import java.net.URLEncoder;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.text.SimpleDateFormat;
import java.util.*;
import java.util.zip.GZIPInputStream;
import java.util.zip.Inflater;
import java.util.zip.InflaterInputStream;
import javax.net.ssl.HttpsURLConnection;
import org.json.*;
import org.xmlpull.v1.XmlPullParser;

final class BiliApi {
    static final String API = "https://api.bilibili.com";
    static final String UA = "Mozilla/5.0 (Windows NT 10.0; Win64; x64) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/123.0.0.0 Safari/537.36";
    static final String REFERER = "https://www.bilibili.com/";

    private static final int[] MIXIN_KEY_ENC_TAB = {
        46, 47, 18, 2, 53, 8, 23, 32, 15, 50, 10, 31, 58, 3, 45, 35, 27, 43, 5, 49,
        33, 9, 42, 19, 29, 28, 14, 39, 12, 38, 41, 13, 37, 48, 7, 16, 24, 55, 40,
        61, 26, 17, 0, 1, 60, 51, 30, 4, 22, 25, 54, 21, 56, 59, 6, 63, 57, 62, 11,
        36, 20, 34, 44, 52
    };

    private static final int[] AUTO_QUALITY_PRIORITY = {
        80,  // 1080P（移动端/平板流畅优先）
        64,  // 720P
        112, // 1080P 高码率
        116, // 1080P 60FPS
        74,  // 720P 60FPS
        32,  // 480P
        16,  // 360P
        120  // 4K
    };

    private final SharedPreferences prefs;
    private String wbiImgKey;
    private String wbiSubKey;
    private String wbiDate;

    BiliApi(Context context) {
        prefs = context.getApplicationContext().getSharedPreferences("jingli_api", Context.MODE_PRIVATE);
        ensureBuvid();
    }

    private void ensureBuvid() {
        SharedPreferences.Editor ed = null;
        if (prefs.getString("buvid3", "").isEmpty()) {
            ed = prefs.edit();
            ed.putString("buvid3", generateBuvid() + "infoc");
        }
        if (prefs.getString("buvid4", "").isEmpty()) {
            if (ed == null) ed = prefs.edit();
            String ts = new SimpleDateFormat("yyyyMMddHHmmss", Locale.ROOT).format(new Date());
            ed.putString("buvid4", generateBuvid() + ts);
        }
        if (prefs.getString("b_nut", "").isEmpty()) {
            if (ed == null) ed = prefs.edit();
            ed.putString("b_nut", String.valueOf(System.currentTimeMillis() / 1000L));
        }
        if (ed != null) ed.apply();
    }

    private static String generateBuvid() {
        Random r = new Random();
        StringBuilder mac = new StringBuilder();
        for (int i = 0; i < 6; i++) {
            if (i > 0) mac.append(':');
            mac.append(String.format(Locale.ROOT, "%02x", r.nextInt(256)));
        }
        String md5 = md5Hex(mac.toString());
        return "XY" + md5.charAt(2) + md5.charAt(12) + md5.charAt(22) + md5;
    }

    static String md5Hex(String input) {
        try {
            MessageDigest md = MessageDigest.getInstance("MD5");
            byte[] digest = md.digest(input.getBytes(StandardCharsets.UTF_8));
            StringBuilder sb = new StringBuilder(32);
            for (byte b : digest) {
                sb.append(String.format(Locale.ROOT, "%02x", b & 0xff));
            }
            return sb.toString();
        } catch (Exception e) {
            throw new RuntimeException(e);
        }
    }

    String buildCookieHeader() {
        Map<String, String> map = new LinkedHashMap<>();
        map.put("buvid3", prefs.getString("buvid3", ""));
        map.put("buvid4", prefs.getString("buvid4", ""));
        map.put("b_nut", prefs.getString("b_nut", ""));
        try {
            CookieManager cm = CookieManager.getInstance();
            mergeCookieString(map, cm.getCookie("https://www.bilibili.com"));
            mergeCookieString(map, cm.getCookie("https://api.bilibili.com"));
        } catch (Throwable ignored) {}
        StringBuilder sb = new StringBuilder();
        for (Map.Entry<String, String> e : map.entrySet()) {
            if (e.getValue() == null || e.getValue().isEmpty()) continue;
            if (sb.length() > 0) sb.append("; ");
            sb.append(e.getKey()).append('=').append(e.getValue());
        }
        return sb.toString();
    }

    private static void mergeCookieString(Map<String, String> map, String raw) {
        if (raw == null || raw.isEmpty()) return;
        for (String part : raw.split(";")) {
            String trimmed = part.trim();
            int idx = trimmed.indexOf('=');
            if (idx > 0) {
                String k = trimmed.substring(0, idx).trim();
                String v = trimmed.substring(idx + 1).trim();
                if (!k.isEmpty() && !v.isEmpty()) map.put(k, v);
            }
        }
    }

    String getCookieValue(String key) {
        Map<String, String> map = new LinkedHashMap<>();
        mergeCookieString(map, buildCookieHeader());
        return map.get(key);
    }

    boolean isLoggedIn() {
        String sess = getCookieValue("SESSDATA");
        return sess != null && !sess.isEmpty();
    }

    Map<String, String> mediaHeaders() {
        Map<String, String> h = new HashMap<>();
        h.put("User-Agent", UA);
        h.put("Referer", REFERER);
        return h;
    }

    private static String todayKey() {
        return new SimpleDateFormat("yyyy-MM-dd", Locale.ROOT).format(new Date());
    }

    private static String getMixinKey(String imgKey, String subKey) {
        String s = imgKey + subKey;
        StringBuilder sb = new StringBuilder(32);
        for (int i = 0; i < 32 && i < MIXIN_KEY_ENC_TAB.length; i++) {
            int idx = MIXIN_KEY_ENC_TAB[i];
            if (idx < s.length()) sb.append(s.charAt(idx));
        }
        return sb.toString();
    }

    private static String encodeComponent(String s) {
        try {
            return URLEncoder.encode(s, "UTF-8")
                .replace("+", "%20")
                .replace("%7E", "~");
        } catch (UnsupportedEncodingException e) {
            return s;
        }
    }

    void prewarmWbi() {
        new Thread(() -> {
            try { fetchWbiKeys(false); } catch (Exception ignored) {}
        }).start();
    }

    private synchronized void fetchWbiKeys(boolean forceRefresh) throws IOException, JSONException {
        String today = todayKey();
        if (!forceRefresh && wbiImgKey != null && wbiSubKey != null && today.equals(wbiDate)) {
            return;
        }
        JSONObject root = requestJson("GET", API + "/x/web-interface/nav", null);
        JSONObject data = root.optJSONObject("data");
        if (data != null) {
            JSONObject wbiImg = data.optJSONObject("wbi_img");
            if (wbiImg != null) {
                String imgUrl = wbiImg.optString("img_url", "");
                String subUrl = wbiImg.optString("sub_url", "");
                if (!imgUrl.isEmpty() && !subUrl.isEmpty()) {
                    wbiImgKey = extractKeyFromUrl(imgUrl);
                    wbiSubKey = extractKeyFromUrl(subUrl);
                    wbiDate = today;
                }
            }
        }
        if (wbiImgKey == null || wbiSubKey == null) {
            throw new IOException("无法获取 WBI 签名密钥");
        }
    }

    private static String extractKeyFromUrl(String url) {
        int slash = url.lastIndexOf('/');
        String file = slash >= 0 ? url.substring(slash + 1) : url;
        int dot = file.indexOf('.');
        return dot >= 0 ? file.substring(0, dot) : file;
    }

    private String buildSignedQuery(Map<String, String> params) {
        TreeMap<String, String> sorted = new TreeMap<>(params);
        sorted.put("wts", String.valueOf(System.currentTimeMillis() / 1000L));
        StringBuilder q = new StringBuilder();
        for (Map.Entry<String, String> e : sorted.entrySet()) {
            String val = e.getValue() == null ? "" : e.getValue().replaceAll("[!'()*]", "");
            if (q.length() > 0) q.append('&');
            q.append(encodeComponent(e.getKey())).append('=').append(encodeComponent(val));
        }
        String mixin = getMixinKey(wbiImgKey, wbiSubKey);
        String wrid = md5Hex(q.toString() + mixin);
        q.append("&w_rid=").append(wrid);
        return q.toString();
    }

    JSONObject getWithWbi(String path, Map<String, String> params) throws IOException, JSONException {
        fetchWbiKeys(false);
        String query = buildSignedQuery(params);
        JSONObject root = requestJson("GET", API + path + "?" + query, null);
        if (root.optInt("code", -1) == -403) {
            fetchWbiKeys(true);
            query = buildSignedQuery(params);
            root = requestJson("GET", API + path + "?" + query, null);
        }
        int code = root.optInt("code", -1);
        if (code != 0) {
            throw new IOException(root.optString("message", "请求失败 (" + code + ")"));
        }
        return root.optJSONObject("data");
    }

    JSONObject requestJson(String method, String fullUrl, String formBody) throws IOException, JSONException {
        // Only replay idempotent reads. Never repeat a like/favorite submission.
        boolean read = "GET".equals(method) && formBody == null;
        // Media requests already have a bounded route/quality retry loop in PlayerPage.
        int retries=fullUrl.contains("/player/wbi/playurl")?0:2;
        for (int attempt=0;;attempt++) {
            try {
                return requestOnce(method, fullUrl, formBody, attempt>0);
            } catch (IOException | JSONException e) {
                if (!read || attempt>=retries || e instanceof HttpFailure && !((HttpFailure)e).retry) throw e;
                try { Thread.sleep(PlaybackPolicy.retryDelay(attempt)); }
                catch (InterruptedException stop) {
                    Thread.currentThread().interrupt();
                    throw new InterruptedIOException();
                }
            }
        }
    }

    static final class HttpFailure extends IOException {
        final boolean retry;
        HttpFailure(int status) {
            super("HTTP "+status);
            retry = status==408 || status>=500;
        }
    }

    private JSONObject requestOnce(String method, String fullUrl, String formBody, boolean fresh)
            throws IOException, JSONException {
        HttpsURLConnection c = (HttpsURLConnection) new URL(fullUrl).openConnection();
        c.setRequestMethod(method);
        c.setInstanceFollowRedirects(false);
        if(fresh)c.setRequestProperty("Connection","close");
        c.setConnectTimeout(5000);
        c.setReadTimeout(7000);
        c.setRequestProperty("User-Agent", UA);
        c.setRequestProperty("Referer", REFERER);
        c.setRequestProperty("Origin", "https://www.bilibili.com");
        String cookie = buildCookieHeader();
        if (fullUrl.startsWith(API + "/") && !cookie.isEmpty()) c.setRequestProperty("Cookie", cookie);
        try {
            if (formBody != null) {
                c.setDoOutput(true);
                c.setRequestProperty("Content-Type", "application/x-www-form-urlencoded; charset=UTF-8");
                byte[] bytes = formBody.getBytes(StandardCharsets.UTF_8);
                if (fullUrl.equals(API + "/x/web-interface/coin/add")) c.setFixedLengthStreamingMode(bytes.length);
                try (OutputStream out = c.getOutputStream()) {
                    out.write(bytes);
                }
            }
            int status = c.getResponseCode();
            if (status<200 || status>=300) throw new HttpFailure(status);
            InputStream stream = c.getInputStream();
            if (stream == null) throw new IOException("HTTP " + status);
            StringBuilder body = new StringBuilder();
            try (BufferedReader reader = new BufferedReader(new InputStreamReader(stream, StandardCharsets.UTF_8))) {
                String line;
                while ((line = reader.readLine()) != null) body.append(line);
            }
            if (status < 200 || status >= 300) {
                throw new IOException("HTTP " + status);
            }
            return new JSONObject(body.toString());
        } finally {
            c.disconnect();
        }
    }

    // ---------- Search ----------

    static final class SearchResult {
        final List<VideoItem> items;
        final int numPages;
        SearchResult(List<VideoItem> items, int numPages) {
            this.items = items;
            this.numPages = numPages;
        }
    }

    static final class VideoItem {
        final String bvid;
        final String title;
        final String cover;
        final String author;
        final String viewCount;
        final String duration;
        final String date;
        VideoItem(String bvid, String title, String cover, String author, String viewCount, String duration, String date) {
            this.bvid = bvid;
            this.title = title;
            this.cover = cover;
            this.author = author;
            this.viewCount = viewCount;
            this.duration = duration;
            this.date = date;
        }
    }

    SearchResult searchVideos(String keyword, int page, String order) throws IOException, JSONException {
        Map<String, String> params = new HashMap<>();
        params.put("keyword", keyword);
        params.put("search_type", "video");
        params.put("order", order);
        params.put("page", String.valueOf(page));
        JSONObject data = getWithWbi("/x/web-interface/wbi/search/type", params);
        List<VideoItem> items = new ArrayList<>();
        int numPages = data != null ? data.optInt("numPages", 1) : 1;
        JSONArray arr = data != null ? data.optJSONArray("result") : null;
        if (arr != null) {
            for (int i = 0; i < arr.length(); i++) {
                JSONObject o = arr.optJSONObject(i);
                if (o == null) continue;
                String bvid = o.optString("bvid", "");
                if (bvid.isEmpty()) continue;
                String title = stripHtml(o.optString("title", ""));
                String cover = o.optString("pic", "");
                String author = o.optString("author", "未知 UP 主");
                String views = formatCount(o.optLong("play", 0));
                String duration = o.optString("duration", "");
                long pub = o.optLong("pubdate", 0);
                String date = pub > 0 ? new SimpleDateFormat("yyyy-MM-dd", Locale.ROOT).format(new Date(pub * 1000L)) : "";
                items.add(new VideoItem(bvid, title, cover, author, views, duration, date));
            }
        }
        return new SearchResult(items, Math.max(1, numPages));
    }

    // ---------- Video Detail & PlayUrl ----------

    JSONObject getVideoInfo(String bvid) throws IOException, JSONException {
        JSONObject root = requestJson("GET", API + "/x/web-interface/view?bvid=" + encodeComponent(bvid), null);
        if (root.optInt("code", -1) != 0) {
            throw new IOException(root.optString("message", "获取视频信息失败"));
        }
        return root.getJSONObject("data");
    }

    String videoIdForAid(long aid)throws IOException,JSONException{
        JSONObject response=requestJson("GET",API+"/x/web-interface/view?aid="+aid,null);
        String bv=response.getJSONObject("data").getString("bvid");
        if(!bv.matches("BV[A-Za-z0-9]{10}"))throw new IOException("无效的视频编号");
        return bv;
    }

    JSONObject videoShots(String bvid,long cid)throws IOException,JSONException {
        JSONObject response=requestJson("GET",API+"/x/player/videoshot?bvid="+encodeComponent(bvid)+"&cid="+cid+"&index=1",null);
        return response.getJSONObject("data");
    }

    JSONObject getPlayUrlDash(String bvid, long cid, int qn) throws IOException, JSONException {
        Map<String, String> params = new HashMap<>();
        params.put("bvid", bvid);
        params.put("cid", String.valueOf(cid));
        params.put("qn", String.valueOf(qn));
        params.put("fnval", "4048");
        params.put("fnver", "0");
        params.put("fourk", "1");
        return getWithWbi("/x/player/wbi/playurl", params);
    }

    JSONObject getPlayUrlMp4(String bvid, long cid, int qn) throws IOException, JSONException {
        Map<String, String> params = new HashMap<>();
        params.put("bvid", bvid);
        params.put("cid", String.valueOf(cid));
        params.put("qn", String.valueOf(qn));
        params.put("fnval", "1");
        params.put("fnver", "0");
        params.put("platform", "html5");
        params.put("high_quality", "1");
        return getWithWbi("/x/player/wbi/playurl", params);
    }

    static final class QualityOption {
        final int qn;
        final String label;
        QualityOption(int qn, String label) {
            this.qn = qn;
            this.label = label;
        }
    }

    static final class StreamBundle {
        final String videoUrl;
        final String audioUrl; // null if muxed MP4
        final int qn;
        final boolean isDash;
        StreamBundle(String videoUrl, String audioUrl, int qn, boolean isDash) {
            this.videoUrl = videoUrl;
            this.audioUrl = audioUrl;
            this.qn = qn;
            this.isDash = isDash;
        }
    }

    static String qualityName(int qn) {
        switch (qn) {
            case 127: return "8K";
            case 126: return "杜比视界";
            case 125: return "HDR";
            case 120: return "4K";
            case 116: return "1080P60";
            case 112: return "1080P+";
            case 80: return "1080P";
            case 74: return "720P60";
            case 64: return "720P";
            case 32: return "480P";
            case 16: return "360P";
            default: return qn + "P";
        }
    }

    static List<QualityOption> extractQualities(JSONObject playInfo) {
        List<QualityOption> list = new ArrayList<>();
        if (playInfo == null) return list;
        JSONObject dash = playInfo.optJSONObject("dash");
        if (dash != null) {
            JSONArray videos = dash.optJSONArray("video");
            Set<Integer> seen = new HashSet<>();
            List<Integer> qns = new ArrayList<>();
            if (videos != null) {
                for (int i = 0; i < videos.length(); i++) {
                    JSONObject v = videos.optJSONObject(i);
                    if (v == null) continue;
                    int id = v.optInt("id", 0);
                    if (id > 0 && seen.add(id)) qns.add(id);
                }
            }
            Collections.sort(qns, (a, b) -> Integer.compare(b, a));
            for (int qn : qns) {
                list.add(new QualityOption(qn, qualityName(qn)));
            }
        }
        return list;
    }

    static int pickDefaultQuality(List<QualityOption> qualities) {
        if (qualities.isEmpty()) return 80;
        Set<Integer> available = new HashSet<>();
        for (QualityOption q : qualities) available.add(q.qn);
        for (int qn : AUTO_QUALITY_PRIORITY) {
            if (available.contains(qn)) return qn;
        }
        return qualities.get(0).qn;
    }

    private static int codecScoreMobile(JSONObject stream) {
        int codecid = stream.optInt("codecid", 0);
        String codecs = stream.optString("codecs", "").toLowerCase(Locale.ROOT);
        if (codecid == 7 || codecs.startsWith("avc")) return 30;
        if (codecid == 12 || codecs.startsWith("hev") || codecs.startsWith("hvc")) return 20;
        if (codecid == 13 || codecs.startsWith("av01")) return 10;
        return 0;
    }

    private static boolean isSlowPcdn(String url) {
        if (url == null || url.isEmpty()) return true;
        String lower = url.toLowerCase(Locale.ROOT);
        return lower.contains(".mcdn.") || lower.contains("szbdyd.com") || lower.contains(".pcdn.");
    }

    private static String normalizeStreamUrl(String url) {
        if (url == null) return "";
        if (url.startsWith("//")) return "https:" + url;
        if (url.startsWith("http://")) return "https://" + url.substring(7);
        return url;
    }

    private static String pickUrl(JSONObject stream, int route) {
        List<String> candidates = new ArrayList<>();
        String base = stream.optString("baseUrl", stream.optString("base_url", stream.optString("url","")));
        if (!base.isEmpty()) candidates.add(normalizeStreamUrl(base));
        JSONArray backups = stream.optJSONArray("backupUrl");
        if (backups == null) backups = stream.optJSONArray("backup_url");
        if (backups != null) {
            for (int i = 0; i < backups.length(); i++) {
                String u = backups.optString(i, "");
                if (!u.isEmpty()) candidates.add(normalizeStreamUrl(u));
            }
        }
        candidates = new ArrayList<>(new LinkedHashSet<>(candidates));
        candidates.removeIf(u -> !u.startsWith("https://"));
        candidates.sort(Comparator.comparingInt(u -> isSlowPcdn(u) ? 2 : u.contains("upos-") ? 0 : 1));
        return candidates.isEmpty() ? "" : candidates.get(route % candidates.size());
    }

    static StreamBundle selectStreams(JSONObject playInfo, int targetQn, int route) {
        if (playInfo == null) return null;
        JSONObject dash = playInfo.optJSONObject("dash");
        if (dash != null) {
            JSONArray videos = dash.optJSONArray("video");
            List<JSONObject> match = new ArrayList<>();
            List<JSONObject> all = new ArrayList<>();
            if (videos != null) {
                for (int i = 0; i < videos.length(); i++) {
                    JSONObject v = videos.optJSONObject(i);
                    if (v == null) continue;
                    all.add(v);
                    if (v.optInt("id", 0) == targetQn) match.add(v);
                }
            }
            if (match.isEmpty() && !all.isEmpty()) {
                int fallback=0, lowest=Integer.MAX_VALUE;
                for(JSONObject v:all){
                    int id=v.optInt("id");
                    if(id<=targetQn)fallback=Math.max(fallback,id);
                    lowest=Math.min(lowest,id);
                }
                for(JSONObject v:all)if(v.optInt("id")== (fallback>0?fallback:lowest))match.add(v);
            }
            List<JSONObject> candidates = match;
            Collections.sort(candidates, (a, b) -> {
                int s = Integer.compare(codecScoreMobile(b), codecScoreMobile(a));
                if (s != 0) return s;
                return Integer.compare(b.optInt("bandwidth", 0), a.optInt("bandwidth", 0));
            });
            String vUrl = "";
            int actualQn = targetQn;
            for (JSONObject c : candidates) {
                String u = pickUrl(c,route);
                if (!u.isEmpty()) {
                    vUrl = u;
                    actualQn = c.optInt("id", targetQn);
                    break;
                }
            }
            String aUrl = "";
            JSONArray audios = dash.optJSONArray("audio");
            if (audios != null && audios.length() > 0) {
                List<JSONObject> aList = new ArrayList<>();
                for (int i = 0; i < audios.length(); i++) {
                    JSONObject a = audios.optJSONObject(i);
                    if (a != null) aList.add(a);
                }
                Collections.sort(aList, (a, b) -> Integer.compare(b.optInt("bandwidth", 0), a.optInt("bandwidth", 0)));
                for (JSONObject a : aList) {
                    String u = pickUrl(a,route);
                    if (!u.isEmpty()) {
                        aUrl = u;
                        break;
                    }
                }
            }
            if (!vUrl.isEmpty()) {
                return new StreamBundle(vUrl, aUrl.isEmpty() ? null : aUrl, actualQn, !aUrl.isEmpty());
            }
        }
        JSONArray durl = playInfo.optJSONArray("durl");
        if (durl != null && durl.length() > 0) {
            JSONObject first = durl.optJSONObject(0);
            if (first != null) {
                String u = pickUrl(first,route);
                if (!u.isEmpty()) {
                    return new StreamBundle(u, null, playInfo.optInt("quality", targetQn), false);
                }
            }
        }
        return null;
    }

    // ---------- Engagement & Comments ----------

    boolean hasLiked(String bvid) {
        try {
            if (!isLoggedIn()) return false;
            JSONObject r = requestJson("GET", API + "/x/web-interface/archive/has/like?bvid=" + encodeComponent(bvid), null);
            return r.optInt("code", -1) == 0 && r.optInt("data", 0) == 1;
        } catch (Exception e) {
            return false;
        }
    }

    void changeLater(String bv,long id,boolean remove)throws IOException,JSONException {
        String csrf=getCookieValue("bili_jct");
        if(!isLoggedIn() || csrf==null || csrf.isEmpty())throw new IOException("请先登录");
        if(id<=0)id=getVideoInfo(bv).optLong("aid");
        if(id<=0)throw new IOException("无法识别视频");
        JSONObject result=requestJson("POST",API+"/x/v2/history/toview/"+(remove?"del":"add"),
            "aid="+id+"&csrf="+encodeComponent(csrf));
        if(result.optInt("code",-1)!=0)throw new IOException("稍后再看操作失败");
    }

    void likeVideo(long aid, boolean like) throws IOException, JSONException {
        String csrf = getCookieValue("bili_jct");
        if (csrf == null || csrf.isEmpty()) throw new IOException("请先登录");
        String body = "aid=" + aid + "&like=" + (like ? "1" : "2") + "&csrf=" + encodeComponent(csrf);
        JSONObject r = requestJson("POST", API + "/x/web-interface/archive/like", body);
        int code = r.optInt("code", -1);
        if (code != 0 && !(like && code == 65006) && !(!like && code == 65004)) {
            throw new IOException(r.optString("message", "操作失败"));
        }
    }

    int coinsGiven(long aid) throws IOException, JSONException {
        JSONObject result = requestJson("GET", API + "/x/web-interface/archive/coins?aid=" + aid, null);
        if (result.getInt("code") != 0) throw new IOException("无法确认投币状态");
        int given = result.getJSONObject("data").getInt("multiply");
        if (given < 0) throw new IOException("投币状态异常");
        return given;
    }

    int giveCoins(long aid, int amount) throws IOException, JSONException {
        String csrf = getCookieValue("bili_jct");
        if (!isLoggedIn() || csrf == null || csrf.isEmpty()) return -101;
        if (aid <= 0 || amount < 1 || amount > 2) throw new IllegalArgumentException();
        String body = "aid=" + aid + "&multiply=" + amount + "&select_like=0&csrf=" + encodeComponent(csrf);
        return requestJson("POST", API + "/x/web-interface/coin/add", body).getInt("code");
    }

    boolean hasFavoured(long aid) {
        try {
            if (!isLoggedIn()) return false;
            JSONObject r = requestJson("GET", API + "/x/v2/fav/video/favoured?aid=" + aid, null);
            JSONObject d = r.optJSONObject("data");
            return r.optInt("code", -1) == 0 && d != null && d.optBoolean("favoured", false);
        } catch (Exception e) {
            return false;
        }
    }

    JSONArray getFavoriteFolders() throws IOException, JSONException {
        JSONObject nav = requestJson("GET", API + "/x/web-interface/nav", null);
        JSONObject navData = nav.optJSONObject("data");
        if (nav.optInt("code", -1) != 0 || navData == null || !navData.optBoolean("isLogin")) {
            throw new IOException("请先登录");
        }
        long mid = navData.optLong("mid");
        JSONObject res = requestJson("GET", API + "/x/v3/fav/folder/created/list-all?up_mid=" + mid + "&type=2", null);
        JSONObject data = res.optJSONObject("data");
        return data != null ? data.optJSONArray("list") : null;
    }

    JSONObject favoriteInfo(long id)throws IOException,JSONException{
        return requestJson("GET",API+"/x/v3/fav/folder/info?media_id="+id,null).getJSONObject("data");
    }

    void changeFolder(long id,String title)throws IOException,JSONException{
        String body="title="+encodeComponent(title);
        if(id>0){
            JSONObject old=favoriteInfo(id);
            body+="&media_id="+id+"&intro="+encodeComponent(old.optString("intro"))
                +"&cover="+encodeComponent(old.optString("cover"))+"&privacy="+((old.getInt("attr")&1)==1?1:0);
        }else body+="&privacy=1";
        favoriteChange(id>0?"/x/v3/fav/folder/edit":"/x/v3/fav/folder/add",body);
    }

    void moveFavorite(long aid,long from,long to,long owner)throws IOException,JSONException{
        favoriteChange("/x/v3/fav/resource/move","src_media_id="+from+"&tar_media_id="+to+"&mid="+owner+"&resources="+aid+":2");
    }

    void removeFavorite(long aid,long from)throws IOException,JSONException{
        favoriteChange("/x/v3/fav/resource/deal","rid="+aid+"&type=2&add_media_ids=&del_media_ids="+from);
    }

    private void favoriteChange(String path,String fields)throws IOException,JSONException{
        String csrf=getCookieValue("bili_jct");
        if(!isLoggedIn()||csrf==null||csrf.isEmpty())throw new IOException("请先登录");
        JSONObject reply=requestJson("POST",API+path,fields+"&csrf="+encodeComponent(csrf));
        if(reply.optInt("code",-1)!=0)throw new IOException("收藏夹操作失败");
    }

    void addToFavorite(long aid, long folderId) throws IOException, JSONException {
        String csrf = getCookieValue("bili_jct");
        if (csrf == null || csrf.isEmpty()) throw new IOException("请先登录");
        String body = "rid=" + aid + "&type=2&add_media_ids=" + folderId + "&del_media_ids=&csrf=" + encodeComponent(csrf);
        JSONObject r = requestJson("POST", API + "/x/v3/fav/resource/deal", body);
        if (r.optInt("code", -1) != 0) {
            throw new IOException(r.optString("message", "收藏失败"));
        }
    }

    void likeComment(long aid, long rpid, boolean like) throws IOException, JSONException {
        if (aid <= 0 || rpid <= 0) throw new IllegalArgumentException();
        String csrf = getCookieValue("bili_jct");
        if (!isLoggedIn() || csrf == null || csrf.isEmpty()) throw new IOException("请先登录");
        String body = "type=1&oid=" + aid + "&rpid=" + rpid + "&action=" + (like ? 1 : 0)
            + "&csrf=" + encodeComponent(csrf);
        JSONObject result = requestJson("POST", API + "/x/v2/reply/action", body);
        if (result.optInt("code", -1) != 0) throw new IOException("评论点赞失败");
    }

    static final class CommentItem {
        final long rpid, published;
        final String avatar;
        final int replies;
        boolean liked;
        final String uname;
        final String content;
        long likes;
        final boolean pinned;
        CommentItem(long rpid, boolean liked, String uname, String content, long likes, boolean pinned,
                    String avatar,long published,int replies) {
            this.avatar=avatar;
            this.published=published;
            this.replies=replies;
            this.rpid = rpid;
            this.liked = liked;
            this.uname = uname;
            this.content = content;
            this.likes = likes;
            this.pinned = pinned;
        }
        void setLiked(boolean value) {
            if (liked == value) return;
            likes = Math.max(0, likes + (value ? 1 : -1));
            liked = value;
        }
    }

    List<CommentItem> getTopComments(long aid) {
        List<CommentItem> out = new ArrayList<>();
        try {
            JSONObject r = requestJson("GET", API + "/x/v2/reply?type=1&oid=" + aid + "&sort=2&ps=20", null);
            if (r.optInt("code", -1) != 0) return out;
            JSONObject data = r.optJSONObject("data");
            if (data == null) return out;
            Set<Long> seen = new HashSet<>();
            JSONObject upper = data.optJSONObject("upper");
            if (upper != null) {
                JSONObject top = upper.optJSONObject("top");
                if (top != null) {
                    long rpid = top.optLong("rpid");
                    seen.add(rpid);
                    out.add(parseComment(top, true));
                }
            }
            JSONArray replies = data.optJSONArray("replies");
            if (replies != null) {
                for (int i = 0; i < replies.length(); i++) {
                    JSONObject item = replies.optJSONObject(i);
                    if (item == null) continue;
                    long rpid = item.optLong("rpid");
                    if (seen.add(rpid)) out.add(parseComment(item, false));
                }
            }
        } catch (Exception ignored) {}
        return out;
    }

    List<CommentItem> commentReplies(long aid,long root,int page)throws IOException,JSONException{
        JSONObject response=requestJson("GET",API+"/x/v2/reply/reply?type=1&oid="+aid+"&root="+root+"&ps=20&pn="+page,null);
        JSONObject data=response.getJSONObject("data");
        JSONArray rows=data.optJSONArray("replies");
        List<CommentItem> items=new ArrayList<>();
        for(int i=0;rows!=null&&i<rows.length();i++){
            JSONObject item=rows.optJSONObject(i);
            if(item!=null)items.add(parseComment(item,false));
        }
        return items;
    }

    private static CommentItem parseComment(JSONObject o, boolean pinned) {
        JSONObject member = o.optJSONObject("member");
        JSONObject content = o.optJSONObject("content");
        return new CommentItem(
            o.optLong("rpid"), o.optInt("action") == 1,
            member != null ? member.optString("uname", "未知用户") : "未知用户",
            content != null ? content.optString("message", "") : "",
            o.optLong("like", 0),
            pinned, member==null?"":member.optString("avatar"),o.optLong("ctime"),o.optInt("rcount")
        );
    }

    // ---------- Subtitles & Danmaku ----------

    static final class SubtitleTrack {
        final String lan;
        final String lanDoc;
        final String url;
        SubtitleTrack(String lan, String lanDoc, String url) {
            this.lan = lan;
            this.lanDoc = lanDoc;
            this.url = url;
        }
    }

    static final class SubtitleCue {
        final double from;
        final double to;
        final String content;
        SubtitleCue(double from, double to, String content) {
            this.from = from;
            this.to = to;
            this.content = content;
        }
    }

    static final class DanmakuItem {
        final int timeMs;
        final int mode;   // 1-3 scroll, 4 bottom, 5 top
        final int color;  // 0xFFRRGGBB
        final String text;
        DanmakuItem(int timeMs, int mode, int color, String text) {
            this.timeMs = timeMs;
            this.mode = mode;
            this.color = color;
            this.text = text;
        }
    }

    List<SubtitleTrack> getSubtitleTracks(String bvid, long cid) {
        List<SubtitleTrack> out = new ArrayList<>();
        try {
            Map<String, String> params = new HashMap<>();
            params.put("bvid", bvid);
            params.put("cid", String.valueOf(cid));
            JSONObject data = getWithWbi("/x/player/wbi/v2", params);
            if (data == null) return out;
            JSONObject sub = data.optJSONObject("subtitle");
            if (sub == null) return out;
            JSONArray list = sub.optJSONArray("subtitles");
            if (list == null) return out;
            for (int i = 0; i < list.length(); i++) {
                JSONObject o = list.optJSONObject(i);
                if (o == null) continue;
                String rawUrl = o.optString("subtitle_url", "").trim();
                if (rawUrl.isEmpty()) continue;
                String url = rawUrl.startsWith("//") ? "https:" + rawUrl
                    : (rawUrl.startsWith("http://") ? "https://" + rawUrl.substring(7) : rawUrl);
                String lan = o.optString("lan", "");
                String doc = o.optString("lan_doc", lan.isEmpty() ? "字幕" : lan);
                out.add(new SubtitleTrack(lan, doc, url));
            }
        } catch (Exception ignored) {}
        return out;
    }

    List<SubtitleCue> getSubtitleCues(String subtitleUrl) {
        List<SubtitleCue> out = new ArrayList<>();
        try {
            JSONObject root = requestJson("GET", subtitleUrl, null);
            JSONArray body = root.optJSONArray("body");
            if (body == null) return out;
            for (int i = 0; i < body.length(); i++) {
                JSONObject o = body.optJSONObject(i);
                if (o == null) continue;
                String content = o.optString("content", "").trim();
                if (content.isEmpty()) continue;
                out.add(new SubtitleCue(o.optDouble("from", 0), o.optDouble("to", 0), content));
            }
            Collections.sort(out, (a, b) -> Double.compare(a.from, b.from));
        } catch (Exception ignored) {}
        return out;
    }

    List<DanmakuItem> getDanmaku(long cid) {
        List<DanmakuItem> out = new ArrayList<>();
        HttpsURLConnection c = null;
        try {
            c = (HttpsURLConnection) new URL(API + "/x/v1/dm/list.so?oid=" + cid).openConnection();
            c.setConnectTimeout(10000);
            c.setReadTimeout(15000);
            c.setRequestProperty("User-Agent", UA);
            c.setRequestProperty("Referer", REFERER);
            c.setRequestProperty("Accept-Encoding", "identity");
            if (c.getResponseCode() != 200) return out;
            byte[] raw;
            try (InputStream in = c.getInputStream(); ByteArrayOutputStream bos = new ByteArrayOutputStream()) {
                byte[] buf = new byte[8192];
                int n;
                while ((n = in.read(buf)) != -1) {
                    if (bos.size() + n > 6 * 1024 * 1024) break;
                    bos.write(buf, 0, n);
                }
                raw = bos.toByteArray();
            }
            String xml = decodeDanmakuXml(raw);
            if (xml == null || xml.isEmpty()) return out;
            XmlPullParser parser = Xml.newPullParser();
            parser.setInput(new StringReader(xml));
            int event = parser.getEventType();
            while (event != XmlPullParser.END_DOCUMENT) {
                if (event == XmlPullParser.START_TAG && "d".equals(parser.getName())) {
                    String p = parser.getAttributeValue(null, "p");
                    String text = parser.nextText();
                    if (p != null && text != null) {
                        text = text.trim();
                        if (!text.isEmpty()) {
                            String[] parts = p.split(",");
                            if (parts.length >= 4) {
                                try {
                                    int timeMs = Math.round(Float.parseFloat(parts[0]) * 1000f);
                                    int mode = Integer.parseInt(parts[1]);
                                    int rgb = Integer.parseInt(parts[3]) & 0x00ffffff;
                                    if (mode == 1 || mode == 2 || mode == 3 || mode == 4 || mode == 5) {
                                        out.add(new DanmakuItem(timeMs, mode, 0xff000000 | rgb, text));
                                    }
                                } catch (NumberFormatException ignored) {}
                            }
                        }
                    }
                }
                event = parser.next();
            }
            Collections.sort(out, (a, b) -> Integer.compare(a.timeMs, b.timeMs));
        } catch (Exception ignored) {
        } finally {
            if (c != null) c.disconnect();
        }
        return out;
    }

    private static String decodeDanmakuXml(byte[] raw) {
        if (raw == null || raw.length < 4) return null;
        if (raw[0] == '<') {
            return new String(raw, StandardCharsets.UTF_8);
        }
        if ((raw[0] & 0xff) == 0x1f && (raw[1] & 0xff) == 0x8b) {
            try (InputStream in = new GZIPInputStream(new ByteArrayInputStream(raw))) {
                return readUtf8(in);
            } catch (Exception ignored) {}
        }
        try (InputStream in = new InflaterInputStream(new ByteArrayInputStream(raw), new Inflater(true))) {
            return readUtf8(in);
        } catch (Exception ignored) {}
        try (InputStream in = new InflaterInputStream(new ByteArrayInputStream(raw), new Inflater(false))) {
            return readUtf8(in);
        } catch (Exception ignored) {}
        return new String(raw, StandardCharsets.UTF_8);
    }

    private static String readUtf8(InputStream in) throws IOException {
        ByteArrayOutputStream bos = new ByteArrayOutputStream();
        byte[] buf = new byte[8192];
        int n;
        while ((n = in.read(buf)) != -1) bos.write(buf, 0, n);
        return bos.toString("UTF-8");
    }

    // ---------- Formatters ----------

    static String stripHtml(String raw) {
        if (raw == null) return "";
        return raw.replaceAll("<[^>]+>", "")
            .replace("&amp;", "&")
            .replace("&lt;", "<")
            .replace("&gt;", ">")
            .replace("&quot;", "\"")
            .replace("&#39;", "'")
            .replace("&apos;", "'")
            .replace("&nbsp;", " ")
            .trim();
    }

    static String formatCount(long n) {
        if (n >= 100000000L) return String.format(Locale.ROOT, "%.1f亿", n / 1e8);
        if (n >= 10000L) return String.format(Locale.ROOT, "%.1f万", n / 1e4);
        return Long.toString(n);
    }

    static String formatMs(int ms) {
        if (ms < 0) ms = 0;
        int sec = ms / 1000;
        int h = sec / 3600;
        int m = (sec % 3600) / 60;
        int s = sec % 60;
        return h > 0
            ? String.format(Locale.ROOT, "%d:%02d:%02d", h, m, s)
            : String.format(Locale.ROOT, "%02d:%02d", m, s);
    }
}

package local.quiet.bili;

import android.app.AlertDialog;
import android.app.PendingIntent;
import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;
import android.content.IntentFilter;
import android.content.pm.PackageInstaller;
import android.net.Uri;
import android.os.Build;
import android.provider.Settings;
import android.widget.LinearLayout;
import android.widget.ProgressBar;
import android.widget.TextView;
import android.widget.Toast;
import java.io.*;
import java.net.HttpURLConnection;
import java.net.URL;
import java.nio.charset.StandardCharsets;
import org.json.*;

final class Updater {
    private static final String LATEST_API = "https://api.github.com/repos/zzh311333/QuietBili/releases/latest";
    private static final String ACTION_INSTALL = "local.quiet.bili.INSTALL_STATUS";

    private static BroadcastReceiver activeReceiver;

    static String currentVersion(Context ctx) {
        try {
            return ctx.getPackageManager().getPackageInfo(ctx.getPackageName(), 0).versionName;
        } catch (Exception e) {
            return "0";
        }
    }

    static long installedBuild(Context context) {
        try {
            android.content.pm.PackageInfo info = context.getPackageManager().getPackageInfo(context.getPackageName(), 0);
            return Build.VERSION.SDK_INT >= 28 ? info.getLongVersionCode() : info.versionCode;
        } catch (android.content.pm.PackageManager.NameNotFoundException e) {
            return 0;
        }
    }

    static boolean releaseIsNewer(String remote, String local, long installed, String notes) {
        java.util.regex.Matcher marker = java.util.regex.Pattern.compile(
            "(?m)^Android-Version-Code: ([0-9]{1,10})[ \t]*$").matcher(notes);
        if (marker.find() && installed > 0) {
            return Long.parseLong(marker.group(1)) > installed;
        }
        return isNewer(remote, local);
    }

    static boolean isNewer(String remote, String local) {
        int[] r = parseVer(remote);
        int[] l = parseVer(local);
        int n = Math.max(r.length, l.length);
        for (int i = 0; i < n; i++) {
            int rv = i < r.length ? r[i] : 0;
            int lv = i < l.length ? l[i] : 0;
            if (rv != lv) return rv > lv;
        }
        return false;
    }

    private static int[] parseVer(String raw) {
        if (raw == null) return new int[]{0};
        String s = raw.trim();
        if (s.startsWith("v") || s.startsWith("V")) s = s.substring(1);
        int dash = s.indexOf('-');
        if (dash >= 0) s = s.substring(0, dash);
        String[] parts = s.split("\\.");
        int[] out = new int[parts.length];
        for (int i = 0; i < parts.length; i++) {
            try { out[i] = Integer.parseInt(parts[i].replaceAll("[^0-9]", "")); }
            catch (Exception ignored) { out[i] = 0; }
        }
        return out;
    }

    static void check(Main app, boolean manual) {
        if (manual) {
            Toast.makeText(app, "正在检查更新…", Toast.LENGTH_SHORT).show();
        }
        final String localVer = currentVersion(app);
        final long installed = installedBuild(app);
        new Thread(() -> {
            try {
                HttpURLConnection c = (HttpURLConnection) new URL(LATEST_API).openConnection();
                c.setConnectTimeout(10000);
                c.setReadTimeout(12000);
                c.setRequestProperty("Accept", "application/vnd.github+json");
                c.setRequestProperty("User-Agent", "JingLi-Android/" + localVer);
                try {
                    if (c.getResponseCode() != 200) throw new IOException("HTTP " + c.getResponseCode());
                    StringBuilder sb = new StringBuilder();
                    try (BufferedReader br = new BufferedReader(new InputStreamReader(c.getInputStream(), StandardCharsets.UTF_8))) {
                        String line;
                        while ((line = br.readLine()) != null) sb.append(line);
                    }
                    JSONObject rel = new JSONObject(sb.toString());
                    String tag = rel.optString("tag_name", "");
                    String title = rel.optString("name", tag);
                    String notes = rel.optString("body", "").trim();
                    String htmlUrl = rel.optString("html_url", "https://github.com/zzh311333/QuietBili/releases/latest");
                    String apkUrl = "";
                    long apkSize = -1;
                    JSONArray assets = rel.optJSONArray("assets");
                    if (assets != null) {
                        for (int i = 0; i < assets.length(); i++) {
                            JSONObject a = assets.optJSONObject(i);
                            if (a == null) continue;
                            String name = a.optString("name", "");
                            if (name.endsWith(".apk")) {
                                apkUrl = a.optString("browser_download_url", "");
                                apkSize = a.optLong("size", -1);
                                break;
                            }
                        }
                    }
                    final String finalApkUrl = apkUrl;
                    final long finalApkSize = apkSize;
                    if (!releaseIsNewer(tag, localVer, installed, notes)) {
                        if (manual) {
                            app.runOnUiThread(() -> Toast.makeText(app, "当前已是最新版本 (v" + localVer + ")", Toast.LENGTH_SHORT).show());
                        }
                        return;
                    }
                    app.runOnUiThread(() -> {
                        if (app.isFinishing() || app.isDestroyed()) return;
                        String msg = "当前版本：v" + localVer + "\n最新版本：" + (tag.startsWith("v") ? tag : "v" + tag);
                        if (!notes.isEmpty()) msg += "\n\n" + notes;
                        AlertDialog.Builder b = new AlertDialog.Builder(app)
                            .setTitle("发现新版本 · " + title)
                            .setMessage(msg)
                            .setNegativeButton("稍后", null);
                        if (!finalApkUrl.isEmpty()) {
                            b.setPositiveButton("立即更新", (d, w) -> startInstallFlow(app, finalApkUrl, finalApkSize));
                            b.setNeutralButton("浏览器下载", (d, w) -> openBrowser(app, htmlUrl));
                        } else {
                            b.setPositiveButton("前往下载", (d, w) -> openBrowser(app, htmlUrl));
                        }
                        b.show();
                    });
                } finally {
                    c.disconnect();
                }
            } catch (Exception e) {
                if (manual) {
                    app.runOnUiThread(() -> Toast.makeText(app, "检查更新失败，请稍后重试", Toast.LENGTH_SHORT).show());
                }
            }
        }).start();
    }

    private static void openBrowser(Main app, String url) {
        try {
            app.startActivity(new Intent(Intent.ACTION_VIEW, Uri.parse(url)));
        } catch (Exception ex) {
            Toast.makeText(app, "未找到浏览器", Toast.LENGTH_SHORT).show();
        }
    }

    private static void startInstallFlow(Main app, String apkUrl, long expectedSize) {
        if (Build.VERSION.SDK_INT >= 26 && !app.getPackageManager().canRequestPackageInstalls()) {
            new AlertDialog.Builder(app)
                .setTitle("需要安装权限")
                .setMessage("请先允许「静哩」安装未知应用，开启后返回再次点击更新即可。")
                .setNegativeButton("取消", null)
                .setPositiveButton("去开启", (d, w) -> {
                    Intent i = new Intent(Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES,
                        Uri.parse("package:" + app.getPackageName()));
                    app.startActivity(i);
                })
                .show();
            return;
        }

        LinearLayout box = new LinearLayout(app);
        box.setOrientation(LinearLayout.VERTICAL);
        int pad = app.dp(20);
        box.setPadding(pad, app.dp(14), pad, app.dp(8));

        TextView status = new TextView(app);
        status.setText("正在连接下载服务器…");
        status.setTextSize(14);
        box.addView(status);

        ProgressBar bar = new ProgressBar(app, null, android.R.attr.progressBarStyleHorizontal);
        bar.setMax(100);
        bar.setIndeterminate(true);
        LinearLayout.LayoutParams blp = new LinearLayout.LayoutParams(-1, -2);
        blp.topMargin = app.dp(12);
        box.addView(bar, blp);

        final boolean[] cancelled = {false};
        AlertDialog dialog = new AlertDialog.Builder(app)
            .setTitle("正在下载更新")
            .setView(box)
            .setCancelable(false)
            .setNegativeButton("取消", (d, w) -> cancelled[0] = true)
            .create();
        dialog.show();

        new Thread(() -> {
            PackageInstaller.Session session = null;
            HttpURLConnection conn = null;
            try {
                conn = openWithRedirects(apkUrl);
                long total = conn.getContentLengthLong();
                if (total <= 0) total = expectedSize;

                PackageInstaller installer = app.getPackageManager().getPackageInstaller();
                PackageInstaller.SessionParams params =
                    new PackageInstaller.SessionParams(PackageInstaller.SessionParams.MODE_FULL_INSTALL);
                if (total > 0) params.setSize(total);
                int sessionId = installer.createSession(params);
                session = installer.openSession(sessionId);

                final long finalTotal = total;
                long downloaded = 0;
                int lastPct = -1;
                try (InputStream in = conn.getInputStream();
                     OutputStream out = session.openWrite("jingli_update.apk", 0, finalTotal > 0 ? finalTotal : -1)) {
                    byte[] buf = new byte[16384];
                    int n;
                    while ((n = in.read(buf)) != -1) {
                        if (cancelled[0]) {
                            session.abandon();
                            return;
                        }
                        out.write(buf, 0, n);
                        downloaded += n;
                        if (finalTotal > 0) {
                            int pct = (int) Math.min(100, downloaded * 100 / finalTotal);
                            if (pct != lastPct) {
                                lastPct = pct;
                                final int p = pct;
                                final long dl = downloaded;
                                app.runOnUiThread(() -> {
                                    bar.setIndeterminate(false);
                                    bar.setProgress(p);
                                    status.setText(String.format(java.util.Locale.ROOT,
                                        "已下载 %d%% (%.1f / %.1f MB)", p, dl / 1048576f, finalTotal / 1048576f));
                                });
                            }
                        } else {
                            final long dl = downloaded;
                            app.runOnUiThread(() -> status.setText(String.format(java.util.Locale.ROOT,
                                "已下载 %.1f MB…", dl / 1048576f)));
                        }
                    }
                    session.fsync(out);
                }

                if (cancelled[0]) {
                    session.abandon();
                    return;
                }

                registerInstallReceiver(app);
                Intent intent = new Intent(ACTION_INSTALL);
                intent.setPackage(app.getPackageName());
                int flags = PendingIntent.FLAG_UPDATE_CURRENT;
                if (Build.VERSION.SDK_INT >= 31) flags |= PendingIntent.FLAG_MUTABLE;
                PendingIntent pi = PendingIntent.getBroadcast(app, sessionId, intent, flags);

                app.runOnUiThread(() -> {
                    if (dialog.isShowing()) dialog.dismiss();
                });
                session.commit(pi.getIntentSender());
                session.close();
                session = null;
            } catch (Exception e) {
                if (session != null) {
                    try { session.abandon(); } catch (Exception ignored) {}
                    try { session.close(); } catch (Exception ignored) {}
                }
                final String err = e.getMessage() != null ? e.getMessage() : "下载失败";
                app.runOnUiThread(() -> {
                    if (dialog.isShowing()) dialog.dismiss();
                    if (!cancelled[0]) {
                        Toast.makeText(app, "更新失败：" + err, Toast.LENGTH_LONG).show();
                    }
                });
            } finally {
                if (conn != null) conn.disconnect();
            }
        }).start();
    }

    private static HttpURLConnection openWithRedirects(String urlStr) throws IOException {
        String current = urlStr;
        for (int i = 0; i < 6; i++) {
            HttpURLConnection c = (HttpURLConnection) new URL(current).openConnection();
            c.setInstanceFollowRedirects(false);
            c.setConnectTimeout(15000);
            c.setReadTimeout(30000);
            c.setRequestProperty("User-Agent", "JingLi-Android");
            int code = c.getResponseCode();
            if (code == 301 || code == 302 || code == 303 || code == 307 || code == 308) {
                String loc = c.getHeaderField("Location");
                c.disconnect();
                if (loc == null || loc.isEmpty()) throw new IOException("重定向地址为空");
                current = new URL(new URL(current), loc).toString();
                continue;
            }
            if (code != 200) {
                c.disconnect();
                throw new IOException("HTTP " + code);
            }
            return c;
        }
        throw new IOException("重定向次数过多");
    }

    private static void registerInstallReceiver(Main app) {
        unregister(app);
        activeReceiver = new BroadcastReceiver() {
            @Override
            public void onReceive(Context context, Intent intent) {
                int status = intent.getIntExtra(PackageInstaller.EXTRA_STATUS, PackageInstaller.STATUS_FAILURE);
                if (status == PackageInstaller.STATUS_PENDING_USER_ACTION) {
                    Intent confirm = intent.getParcelableExtra(Intent.EXTRA_INTENT);
                    if (confirm != null) {
                        confirm.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
                        try { context.startActivity(confirm); } catch (Exception ignored) {}
                    }
                } else if (status == PackageInstaller.STATUS_SUCCESS) {
                    Toast.makeText(context, "更新安装成功", Toast.LENGTH_SHORT).show();
                    unregister(app);
                } else if (status != PackageInstaller.STATUS_FAILURE_ABORTED) {
                    String msg = intent.getStringExtra(PackageInstaller.EXTRA_STATUS_MESSAGE);
                    Toast.makeText(context, "安装失败" + (msg != null ? "：" + msg : ""), Toast.LENGTH_LONG).show();
                    unregister(app);
                }
            }
        };
        IntentFilter filter = new IntentFilter(ACTION_INSTALL);
        if (Build.VERSION.SDK_INT >= 33) {
            app.getApplicationContext().registerReceiver(activeReceiver, filter, Context.RECEIVER_NOT_EXPORTED);
        } else {
            app.getApplicationContext().registerReceiver(activeReceiver, filter);
        }
    }

    static void unregister(Context ctx) {
        if (activeReceiver != null) {
            try { ctx.getApplicationContext().unregisterReceiver(activeReceiver); }
            catch (Exception ignored) {}
            activeReceiver = null;
        }
    }
}

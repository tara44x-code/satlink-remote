package com.satlink.remotepro;

import android.app.Activity;
import android.app.AlertDialog;
import android.app.DownloadManager;
import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;
import android.content.IntentFilter;
import android.content.SharedPreferences;
import android.net.Uri;
import android.os.Build;
import android.os.Environment;
import android.provider.Settings;
import android.widget.Toast;
import org.json.JSONArray;
import org.json.JSONObject;
import java.io.BufferedReader;
import java.io.InputStreamReader;
import java.net.HttpURLConnection;
import java.net.URL;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/** Online auto-update from GitHub Releases (2.4.0). */
public final class Updater {
    private Updater() {}

    static final String RELEASES = "https://api.github.com/repos/tara44x-code/satlink-remote/releases?per_page=10";
    static final long CHECK_EVERY_MS = 6L * 60 * 60 * 1000;

    static int[] ver(String s) {
        int[] v = new int[3];
        Matcher m = Pattern.compile("\\d+").matcher(s == null ? "" : s);
        for (int i = 0; i < 3 && m.find(); i++) v[i] = Integer.parseInt(m.group());
        return v;
    }

    static int cmp(int[] a, int[] b) {
        for (int i = 0; i < 3; i++) if (a[i] != b[i]) return a[i] < b[i] ? -1 : 1;
        return 0;
    }

    static String currentVersion(Context c) {
        try { return c.getPackageManager().getPackageInfo(c.getPackageName(), 0).versionName; }
        catch (Exception e) { return "0"; }
    }

    /** Checks in the background. silent = no message when there is nothing new (startup check). */
    public static void check(Activity a, boolean silent) {
        SharedPreferences prefs = a.getSharedPreferences("satlink_remote_pro", Context.MODE_PRIVATE);
        long now = System.currentTimeMillis();
        if (silent && now - prefs.getLong("update_checked_at", 0) < CHECK_EVERY_MS) return;
        prefs.edit().putLong("update_checked_at", now).apply();
        new Thread(() -> {
            try {
                HttpURLConnection c = (HttpURLConnection) new URL(RELEASES).openConnection();
                c.setConnectTimeout(8000); c.setReadTimeout(12000);
                c.setRequestProperty("User-Agent", "SatLinkRemotePRO-Android");
                c.setRequestProperty("Accept", "application/vnd.github+json");
                BufferedReader br = new BufferedReader(new InputStreamReader(c.getInputStream(), "UTF-8"));
                StringBuilder sb = new StringBuilder(); String line;
                while ((line = br.readLine()) != null) sb.append(line);
                br.close();
                JSONArray arr = new JSONArray(sb.toString());
                int[] cur = ver(currentVersion(a));
                String bestTag = null, bestUrl = null, bestNotes = "";
                for (int i = 0; i < arr.length(); i++) {
                    JSONObject rel = arr.getJSONObject(i);
                    if (rel.optBoolean("draft")) continue;
                    String tag = rel.optString("tag_name");
                    if (cmp(ver(tag), cur) <= 0) continue;
                    if (bestTag != null && cmp(ver(tag), ver(bestTag)) <= 0) continue;
                    JSONArray assets = rel.optJSONArray("assets");
                    if (assets == null) continue;
                    for (int j = 0; j < assets.length(); j++) {
                        JSONObject as = assets.getJSONObject(j);
                        if (as.optString("name").endsWith("_Android.apk")) {
                            bestTag = tag; bestUrl = as.optString("browser_download_url"); bestNotes = rel.optString("body", "");
                        }
                    }
                }
                final String tag = bestTag, url = bestUrl, notes = bestNotes;
                a.runOnUiThread(() -> {
                    if (a.isFinishing()) return;
                    if (tag == null) {
                        if (!silent) Toast.makeText(a, "عندك آخر نسخة ✓ " + currentVersion(a), Toast.LENGTH_LONG).show();
                        return;
                    }
                    if (silent && tag.equals(prefs.getString("update_skipped", ""))) return;
                    new AlertDialog.Builder(a)
                            .setTitle("تحديث جديد " + tag)
                            .setMessage("نسختك: " + currentVersion(a) + "\n\n" + (notes.length() > 600 ? notes.substring(0, 600) : notes))
                            .setPositiveButton("تحديث هسه", (d, w) -> download(a, url, tag))
                            .setNegativeButton("بعدين", (d, w) -> prefs.edit().putString("update_skipped", tag).apply())
                            .show();
                });
            } catch (Exception e) {
                if (!silent) a.runOnUiThread(() -> Toast.makeText(a, "ما كدرت أفحص التحديثات: " + Errors.friendly(e, null), Toast.LENGTH_LONG).show());
            }
        }).start();
    }

    static void download(Activity a, String url, String tag) {
        if (Build.VERSION.SDK_INT >= 26 && !a.getPackageManager().canRequestPackageInstalls()) {
            Toast.makeText(a, "فعّل \"السماح من هذا المصدر\" لتطبيق SatLink، وبعدها ارجع اضغط تحديث", Toast.LENGTH_LONG).show();
            a.startActivity(new Intent(Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES, Uri.parse("package:" + a.getPackageName())));
            return;
        }
        DownloadManager dm = (DownloadManager) a.getSystemService(Context.DOWNLOAD_SERVICE);
        String file = "SatLinkRemotePRO_" + tag + ".apk";
        DownloadManager.Request req = new DownloadManager.Request(Uri.parse(url))
                .setTitle("SatLink Remote PRO " + tag)
                .setDescription("جاري تنزيل التحديث")
                .setMimeType("application/vnd.android.package-archive")
                .setNotificationVisibility(DownloadManager.Request.VISIBILITY_VISIBLE_NOTIFY_COMPLETED)
                .setDestinationInExternalFilesDir(a, Environment.DIRECTORY_DOWNLOADS, file);
        final long id = dm.enqueue(req);
        Toast.makeText(a, "جاري تنزيل التحديث...", Toast.LENGTH_SHORT).show();

        BroadcastReceiver done = new BroadcastReceiver() {
            @Override public void onReceive(Context ctx, Intent intent) {
                if (intent.getLongExtra(DownloadManager.EXTRA_DOWNLOAD_ID, -1) != id) return;
                try { a.getApplicationContext().unregisterReceiver(this); } catch (Exception ignored) {}
                Uri apk = dm.getUriForDownloadedFile(id);
                if (apk == null) { Toast.makeText(ctx, "فشل تنزيل التحديث", Toast.LENGTH_LONG).show(); return; }
                Intent install = new Intent(Intent.ACTION_VIEW);
                install.setDataAndType(apk, "application/vnd.android.package-archive");
                install.addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION | Intent.FLAG_ACTIVITY_NEW_TASK);
                ctx.startActivity(install);
            }
        };
        IntentFilter f = new IntentFilter(DownloadManager.ACTION_DOWNLOAD_COMPLETE);
        if (Build.VERSION.SDK_INT >= 33) a.getApplicationContext().registerReceiver(done, f, Context.RECEIVER_EXPORTED);
        else a.getApplicationContext().registerReceiver(done, f);
    }
}

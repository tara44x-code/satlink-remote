package com.satlink.remotepro;

import android.app.*;
import android.os.*;
import android.content.*;
import android.graphics.Color;
import android.view.*;
import android.widget.*;
import org.json.JSONArray;
import org.json.JSONObject;
import java.util.*;

public class MainActivity extends Activity {
    LinearLayout list;
    TextView status;
    ArrayList<DeviceInfo> devices = new ArrayList<>();
    int blue = Neon.CYAN;
    SharedPreferences prefs;

    @Override public void onCreate(Bundle b) {
        super.onCreate(b);
        prefs = getSharedPreferences("satlink_remote_pro", MODE_PRIVATE);
        Net.init(this);
        build();
        loadSavedDevices();
        renderList();
        handleDeepLink(getIntent());
        Updater.check(this, true);
    }

    @Override protected void onNewIntent(Intent intent) {
        super.onNewIntent(intent);
        handleDeepLink(intent);
    }

    /** satlink://add?... from the QR on the PC: adds the device and sets up Relay with no typing. */
    void handleDeepLink(Intent in) {
        if (in == null || in.getData() == null) return;
        android.net.Uri u = in.getData();
        in.setData(null);
        if (!"satlink".equals(u.getScheme())) return;
        String ip = u.getQueryParameter("ip"), id = u.getQueryParameter("id"), name = u.getQueryParameter("name");
        String relay = u.getQueryParameter("relay"), ts = u.getQueryParameter("ts"), token = u.getQueryParameter("token");
        int port = 47655;
        try { port = Integer.parseInt(u.getQueryParameter("port")); } catch (Exception ignored) {}
        if (id != null && ts != null) {
            try { prefs.edit().putString("ts_" + id, new java.net.URL(ts).getHost()).apply(); } catch (Exception ignored) {}
        }
        if (ip != null && id != null) {
            addOrUpdateDevice(new DeviceInfo(id, name == null || name.isEmpty() ? "حاسبتي" : name, ip, port, "PRO"), true);
            renderList();
        }
        if (token == null || token.isEmpty() || (relay == null && ts == null)) {
            Toast.makeText(this, "تمت إضافة الجهاز من QR ✓", Toast.LENGTH_LONG).show();
            return;
        }
        prefs.edit().putString("relay_server_lan", relay == null ? "" : relay).putString("relay_server_ts", ts == null ? "" : ts).apply();
        status.setText("تم قراءة QR ✓ جاري إعداد Relay...");
        final String lan = relay, tail = ts, tok = token;
        new Thread(() -> {
            String chosen = lan != null ? lan : tail;
            // Tailscale works at home and outside, so prefer it when it answers
            if (tail != null) {
                try { if ("relay".equals(Net.probe(tail)[0])) chosen = tail; } catch (Exception ignored) {}
            }
            final String srv = chosen;
            runOnUiThread(() -> {
                Toast.makeText(this, "تم الإعداد من QR ✓", Toast.LENGTH_LONG).show();
                checkRelayAndList(srv, tok);
            });
        }).start();
    }

    TextView tv(String t, int sp, int color, int style) {
        TextView v = new TextView(this);
        v.setText(t); v.setTextSize(sp); v.setTextColor(color); v.setTypeface(null, style);
        v.setPadding(Neon.dp(this,12),Neon.dp(this,8),Neon.dp(this,12),Neon.dp(this,6));
        return v;
    }

    Button btn(String t) {
        Button b = new Button(this);
        b.setText(t); b.setTextSize(15);
        Neon.style(b, Neon.CYAN);
        return b;
    }

    void build() {
        ScrollView sv = new ScrollView(this);
        LinearLayout root = new LinearLayout(this);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setPadding(Neon.dp(this,16),Neon.dp(this,20),Neon.dp(this,16),Neon.dp(this,20));
        sv.setBackgroundColor(Neon.BG);
        root.setBackgroundColor(Neon.BG);
        sv.addView(root);

        TextView title = tv("SatLink Remote PRO", 28, blue, 1);
        Neon.glowText(title, Neon.CYAN);
        root.addView(title);
        root.addView(tv("المطور: مهند سات لنك  |  " + Updater.currentVersion(this) + "", 13, Neon.MUTED, 0));
        status = tv("الأجهزة المحفوظة تبقى موجودة. استخدم Wi‑Fi أو Relay للاتصال من أي مكان.", 14, Neon.GREEN, 0);
        root.addView(status);
        root.addView(Neon.divider(this));

        Button search = btn("بحث وتحديث الأجهزة داخل Wi‑Fi");
        Neon.stylePrimary(search);
        root.addView(search, Neon.btnLp(this));
        Button manual = btn("إضافة يدوي IP / Port");
        Neon.style(manual, Neon.accentFromLegacy(Color.rgb(23,38,61)));
        root.addView(manual, Neon.btnLp(this));
        Button relay = btn("Relay: الاتصال من أي مكان / تحديث الأجهزة");
        Neon.style(relay, Neon.accentFromLegacy(Color.rgb(111,66,193)));
        root.addView(relay, Neon.btnLp(this));
        Button about = btn("حول SatLink Remote PRO");
        Neon.style(about, Neon.accentFromLegacy(Color.rgb(13,27,47)));
        root.addView(about, Neon.btnLp(this));

        root.addView(Neon.divider(this));
        TextView myDevices = tv("أجهزتي المحفوظة", 22, Color.WHITE, 1);
        Neon.glowText(myDevices, Neon.MAGENTA);
        root.addView(myDevices);
        list = new LinearLayout(this);
        list.setOrientation(LinearLayout.VERTICAL);
        root.addView(list);
        setContentView(sv);

        search.setOnClickListener(v -> discover());
        manual.setOnClickListener(v -> manualAdd());
        relay.setOnClickListener(v -> relaySettings());
        about.setOnClickListener(v -> showAbout());
    }

    void showAbout() {
        new AlertDialog.Builder(this)
                .setTitle("SatLink Remote PRO")
                .setMessage("الإصدار: " + Updater.currentVersion(this) + "\nالمطور: مهند سات لنك\n\nالجديد: تحديث تلقائي أونلاين، إعداد كامل من QR بدون كتابة، وكل أقراص الحاسبة بمدير الملفات.\n\nالأمان: الاتصال يحتاج Owner Token + PIN، والجهاز يبقى باسمك المختار دون الاعتماد على IP ثابت.")
                .setPositiveButton("تمام", null)
                .setNeutralButton("فحص التحديثات", (d, w) -> Updater.check(this, false))
                .show();
    }

    void discover() {
        status.setText("جاري البحث وتحديث IP الأجهزة...");
        Net.discover(new Net.DiscoveryCallback() {
            int found = 0;
            public void onDevice(DeviceInfo d) {
                runOnUiThread(() -> {
                    found++;
                    addOrUpdateDevice(d, true);
                    status.setText("تم العثور على جهاز: " + d.name);
                });
            }
            public void onDone() {
                runOnUiThread(() -> {
                    renderList();
                    status.setText(found == 0 ? "لم يتم العثور على جهاز. تأكد أن برنامج Windows شغال ونفس شبكة Wi‑Fi." : "تم تحديث الأجهزة المحفوظة بنجاح.");
                });
            }
        });
    }

    void addOrUpdateDevice(DeviceInfo d, boolean save) {
        if (!d.viaRelay && d.ip != null && !d.ip.equals("RELAY")) {
            prefs.edit().putString("lan_" + d.id, d.ip + ":" + d.port).apply(); // remembered for automatic fallback
        }
        for (DeviceInfo x: devices) {
            if (x.id.equals(d.id)) {
                // الاسم يبقى الاسم الذي اختاره المستخدم، لكن IP يتحدث تلقائياً.
                x.ip = d.ip; x.port = d.port; x.version = d.version; x.viaRelay = d.viaRelay; x.relayUrl = d.relayUrl;
                if (save) saveDevices();
                return;
            }
        }
        devices.add(d);
        if (save) saveDevices();
    }

    void renderList() {
        list.removeAllViews();
        if (devices.size() == 0) {
            list.addView(tv("لا توجد أجهزة محفوظة بعد. اضغط بحث أو إضافة يدوي.", 15, Neon.MUTED, 0));
            return;
        }
        for (DeviceInfo d: devices) addDeviceCard(d);
    }

    void addDeviceCard(DeviceInfo d) {
        LinearLayout card = new LinearLayout(this);
        card.setOrientation(LinearLayout.VERTICAL);
        card.setPadding(Neon.dp(this,14),Neon.dp(this,12),Neon.dp(this,14),Neon.dp(this,12));
        card.setBackground(Neon.card(this));
        LinearLayout.LayoutParams cp = new LinearLayout.LayoutParams(-1, -2);
        cp.setMargins(0,Neon.dp(this,6),0,Neon.dp(this,10));
        list.addView(card, cp);

        card.addView(tv("🟢 " + d.name, 19, Color.WHITE, 1));
        card.addView(tv("ID ثابت: " + d.id + "\nالعنوان: " + d.displayAddress(), 13, Neon.MUTED, 0));

        Button connect = btn("دخول وتحكم");
        Neon.stylePrimary(connect);
        card.addView(connect, Neon.btnLp(this));
        Button files = btn("مدير الملفات");
        Neon.style(files, Neon.accentFromLegacy(Color.rgb(35,134,54)));
        card.addView(files, Neon.btnLp(this));
        Button check = btn("🩺 فحص الاتصال");
        Neon.style(check, Neon.CYAN);
        card.addView(check, Neon.btnLp(this));
        check.setOnClickListener(v -> diagnose(d));
        Button rename = btn("إعادة تسمية");
        Neon.style(rename, Neon.accentFromLegacy(Color.rgb(23,38,61)));
        card.addView(rename, Neon.btnLp(this));
        Button remove = btn("حذف من التطبيق");
        Neon.style(remove, Neon.accentFromLegacy(Color.rgb(112,34,46)));
        card.addView(remove, Neon.btnLp(this));

        connect.setOnClickListener(v -> askPinAndOpen(d));
        files.setOnClickListener(v -> askPinAndOpenFiles(d));
        rename.setOnClickListener(v -> renameLocal(d));
        remove.setOnClickListener(v -> confirmRemove(d));
    }

    void renameLocal(DeviceInfo d) {
        final EditText input = new EditText(this);
        input.setText(d.name);
        input.setSelectAllOnFocus(true);
        new AlertDialog.Builder(this)
                .setTitle("تغيير اسم الجهاز داخل التطبيق")
                .setMessage("تغيير الاسم لا يغير هوية الجهاز الثابتة.")
                .setView(input)
                .setPositiveButton("حفظ", (di,w)->{
                    String n = input.getText().toString().trim();
                    if (n.length() > 0) d.name = n;
                    saveDevices(); renderList();
                })
                .setNegativeButton("إلغاء", null).show();
    }

    void confirmRemove(DeviceInfo d) {
        new AlertDialog.Builder(this)
                .setTitle("حذف الجهاز؟")
                .setMessage("سيتم حذفه من قائمة التطبيق فقط، ولا يتأثر برنامج الحاسبة.")
                .setPositiveButton("حذف", (di,w)->{
                    devices.remove(d);
                    prefs.edit().remove("pin_" + d.id).apply();
                    saveDevices(); renderList();
                })
                .setNegativeButton("إلغاء", null).show();
    }

    String normalizePin(String raw) {
        if (raw == null) return "";
        StringBuilder out = new StringBuilder();
        for (int i = 0; i < raw.length(); i++) {
            char ch = raw.charAt(i);
            if (ch >= '0' && ch <= '9') out.append(ch);
            else if (ch >= '\u0660' && ch <= '\u0669') out.append((char)('0' + (ch - '\u0660')));
            else if (ch >= '\u06F0' && ch <= '\u06F9') out.append((char)('0' + (ch - '\u06F0')));
        }
        return out.toString().trim();
    }

    String friendlyError(Exception e) { return Errors.friendly(e, null); }

    // ---------------- self-healing route (2.5.0) ----------------
    /** All the ways this phone can reach the PC, fastest first: {url, label}. */
    java.util.List<String[]> routes(DeviceInfo d) {
        java.util.LinkedHashMap<String, String> m = new java.util.LinkedHashMap<>();
        if (!d.viaRelay) m.put(d.baseUrl(), "وايفاي البيت");
        String lan = prefs.getString("lan_" + d.id, "");
        if (!lan.isEmpty()) m.put("http://" + lan, "وايفاي البيت");
        String tsHost = prefs.getString("ts_" + d.id, "");
        if (!tsHost.isEmpty()) m.put("http://" + tsHost + ":47655", "Tailscale مباشر");
        String tok = prefs.getString("owner_token", "SLR-CHANGE-ME-PRO-2026");
        try {
            String enc = java.net.URLEncoder.encode(tok, "UTF-8");
            for (String key : new String[]{"relay_server_ts", "relay_server", "relay_server_lan"}) {
                String r = cleanUrl(prefs.getString(key, ""));
                if (!r.isEmpty()) m.put(r + "/api/relay/" + enc + "/" + d.id, key.equals("relay_server_ts") || r.contains("://100.") ? "Relay عبر Tailscale" : "Relay");
            }
        } catch (Exception ignored) {}
        if (d.viaRelay) m.put(d.baseUrl(), "Relay");
        java.util.ArrayList<String[]> out = new java.util.ArrayList<>();
        for (java.util.Map.Entry<String, String> e : m.entrySet()) out.add(new String[]{e.getKey(), e.getValue()});
        return out;
    }

    /** Tries every route and returns the first that answers with this PC's id (run off the UI thread). */
    String[] findRoute(DeviceInfo d) {
        for (String[] r : routes(d)) {
            try {
                String[] res = Net.rawGet(r[0] + "/api/info", 2500);
                if ("200".equals(res[0]) && new JSONObject(res[1]).optString("device_id").equals(d.id)) return r;
            } catch (Exception ignored) {}
        }
        return null;
    }

    String networkName() {
        try {
            android.net.ConnectivityManager cm = (android.net.ConnectivityManager) getSystemService(CONNECTIVITY_SERVICE);
            android.net.NetworkCapabilities nc = cm.getNetworkCapabilities(cm.getActiveNetwork());
            if (nc == null) return "ماكو إنترنت ❌";
            String base = nc.hasTransport(android.net.NetworkCapabilities.TRANSPORT_WIFI) ? "وايفاي"
                    : nc.hasTransport(android.net.NetworkCapabilities.TRANSPORT_CELLULAR) ? "بيانات الموبايل" : "شبكة";
            if (nc.hasTransport(android.net.NetworkCapabilities.TRANSPORT_VPN)) base += " + VPN/Tailscale";
            return base;
        } catch (Exception e) { return "غير معروف"; }
    }

    /** 🩺 Connection check: tests every route + PIN and says exactly what is wrong. */
    void diagnose(DeviceInfo d) {
        AlertDialog dlg = new AlertDialog.Builder(this).setTitle("🩺 فحص الاتصال: " + d.name)
                .setMessage("جاري الفحص...").setPositiveButton("تمام", null).show();
        new Thread(() -> {
            StringBuilder sb = new StringBuilder();
            sb.append("شبكة الموبايل: ").append(networkName()).append("\n\n");
            String working = null;
            java.util.List<String[]> rs = routes(d);
            if (rs.isEmpty()) sb.append("ماكو أي عنوان محفوظ. امسح QR الحاسبة.\n");
            for (String[] r : rs) {
                String line;
                try {
                    String[] res = Net.rawGet(r[0] + "/api/info", 3000);
                    if ("200".equals(res[0]) && new JSONObject(res[1]).optString("device_id").equals(d.id)) {
                        line = "✅ " + r[1];
                        if (working == null) working = r[0];
                    } else if (res[1].contains("غير متصل بالـ Relay") || "503".equals(res[0])) {
                        line = "⚠ " + r[1] + ": السيرفر شغال بس الحاسبة مو مربوطة بيه (اضغط تشغيل Relay بالبرنامج)";
                    } else if ("401".equals(res[0])) {
                        line = "⚠ " + r[1] + ": Owner Token مو نفسه";
                    } else {
                        line = "❌ " + r[1] + ": يرد بس مو هاي الحاسبة (" + res[0] + ")";
                    }
                } catch (Exception e) {
                    line = "❌ " + r[1] + ": " + Errors.friendly(e, r[0]);
                }
                sb.append(line).append("\n");
            }
            sb.append("\n");
            String pin = prefs.getString("pin_" + d.id, "");
            if (working == null) {
                sb.append("النتيجة: ماكو طريق يوصل للحاسبة هسه.\n");
                sb.append("• تأكد إن الحاسبة شغالة وبرنامج SatLink مفتوح.\n");
                sb.append("• إذا إنت برّه البيت: شغّل Tailscale بالموبايل.\n");
                sb.append("• إذا بالبيت: نفس الوايفاي + اضغط فتح جدار الحماية بالبرنامج.");
            } else if (pin.isEmpty()) {
                sb.append("النتيجة: الحاسبة توصل ✅ (PIN مو محفوظ، ما فحصته)");
            } else {
                try {
                    Net.postJson(working + "/api/auth", pin, new JSONObject());
                    sb.append("PIN المحفوظ: ✅ صحيح\n\nالنتيجة: كلشي تمام ✅");
                } catch (Exception e) {
                    sb.append("PIN المحفوظ: ❌ ").append(Errors.friendly(e, working));
                }
            }
            final String report = sb.toString();
            runOnUiThread(() -> { if (dlg.isShowing()) dlg.setMessage(report); });
        }).start();
    }

    String pinError(Exception e, String url, String pin) {
        String msg = Errors.friendly(e, url);
        if (msg.startsWith("PIN") && "1234".equals(pin)) msg += " (1234 هو Master PIN، مو PIN الاتصال)";
        return msg;
    }

    void askPinAndOpen(DeviceInfo d) {
        LinearLayout box = new LinearLayout(this);
        box.setOrientation(LinearLayout.VERTICAL);
        final EditText input = new EditText(this);
        input.setHint("PIN الاتصال: 6 أرقام باللون الأخضر بنافذة البرنامج");
        input.setInputType(2);
        input.setText(prefs.getString("pin_" + d.id, ""));
        input.setSelectAllOnFocus(true);
        final CheckBox remember = new CheckBox(this);
        remember.setText("تذكر PIN لهذا الجهاز داخل التطبيق");
        remember.setChecked(input.getText().toString().length() > 0);
        box.addView(input); box.addView(remember);

        new AlertDialog.Builder(this)
                .setTitle("رمز الدخول")
                .setView(box)
                .setPositiveButton("دخول", (di,w)->{
                    String pin = normalizePin(input.getText().toString());
                    status.setText("جاري البحث عن أسرع طريق للحاسبة...");
                    new Thread(() -> {
                        String[] route = findRoute(d);
                        String url = route == null ? d.baseUrl() : route[0];
                        if (route != null) runOnUiThread(() -> status.setText("متصل عبر: " + route[1]));
                        try {
                            Net.postJson(url+"/api/auth", pin, new JSONObject());
                            if (remember.isChecked()) prefs.edit().putString("pin_" + d.id, pin).apply();
                            else prefs.edit().remove("pin_" + d.id).apply();
                            runOnUiThread(() -> {
                                Intent in = new Intent(this, RemoteActivity.class);
                                in.putExtra("url", url);
                                in.putExtra("pin", pin);
                                in.putExtra("name", d.name);
                                startActivity(in);
                            });
                        } catch(Exception e) {
                            prefs.edit().remove("pin_" + d.id).apply();
                            runOnUiThread(() -> Toast.makeText(this, "فشل الدخول: " + pinError(e, url, pin) + (route == null ? "\nاضغط 🩺 فحص الاتصال حتى تعرف السبب." : ""), Toast.LENGTH_LONG).show());
                        }
                    }).start();
                })
                .setNegativeButton("إلغاء", null).show();
    }


    void askPinAndOpenFiles(DeviceInfo d) {
        LinearLayout box = new LinearLayout(this);
        box.setOrientation(LinearLayout.VERTICAL);
        final EditText input = new EditText(this);
        input.setHint("PIN الاتصال: 6 أرقام باللون الأخضر بنافذة البرنامج");
        input.setInputType(2);
        input.setText(prefs.getString("pin_" + d.id, ""));
        input.setSelectAllOnFocus(true);
        final CheckBox remember = new CheckBox(this);
        remember.setText("تذكر PIN لهذا الجهاز داخل التطبيق");
        remember.setChecked(input.getText().toString().length() > 0);
        box.addView(input); box.addView(remember);

        new AlertDialog.Builder(this)
                .setTitle("رمز الدخول للملفات")
                .setView(box)
                .setPositiveButton("فتح الملفات", (di,w)->{
                    String pin = normalizePin(input.getText().toString());
                    status.setText("جاري البحث عن أسرع طريق للحاسبة...");
                    new Thread(() -> {
                        String[] route = findRoute(d);
                        String url = route == null ? d.baseUrl() : route[0];
                        if (route != null) runOnUiThread(() -> status.setText("متصل عبر: " + route[1]));
                        try {
                            Net.postJson(url+"/api/auth", pin, new JSONObject());
                            if (remember.isChecked()) prefs.edit().putString("pin_" + d.id, pin).apply();
                            else prefs.edit().remove("pin_" + d.id).apply();
                            runOnUiThread(() -> {
                                Intent in = new Intent(this, FileTransferActivity.class);
                                in.putExtra("url", url);
                                in.putExtra("pin", pin);
                                in.putExtra("name", d.name);
                                startActivity(in);
                            });
                        } catch(Exception e) {
                            prefs.edit().remove("pin_" + d.id).apply();
                            runOnUiThread(() -> Toast.makeText(this, "فشل الدخول: " + pinError(e, url, pin) + (route == null ? "\nاضغط 🩺 فحص الاتصال حتى تعرف السبب." : ""), Toast.LENGTH_LONG).show());
                        }
                    }).start();
                })
                .setNegativeButton("إلغاء", null).show();
    }

    void manualAdd() {
        LinearLayout box = new LinearLayout(this);
        box.setOrientation(LinearLayout.VERTICAL);
        box.setPadding(Neon.dp(this, 18), Neon.dp(this, 6), Neon.dp(this, 18), 0);
        EditText name = new EditText(this); name.setHint("اسم الجهاز"); name.setText("حاسبتي");
        EditText ip = new EditText(this); ip.setHint("IP مثل 192.168.0.190");
        EditText port = new EditText(this); port.setHint("Port"); port.setText("47655");
        port.setInputType(2);
        box.addView(tv("اكتب IP الحاسبة الظاهر بنافذة البرنامج. المنفذ لازم يكون 47655 (منفذ البرنامج)، مو 7777.", 13, Neon.MUTED, 0));
        box.addView(name); box.addView(ip); box.addView(port);
        new AlertDialog.Builder(this)
                .setTitle("إضافة يدوي")
                .setView(box)
                .setPositiveButton("فحص وإضافة", (d,w)->{
                    String deviceName = name.getText().toString().trim();
                    String deviceIp = ip.getText().toString().trim().replace("http://", "").replace("https://", "");
                    while (deviceIp.endsWith("/")) deviceIp = deviceIp.substring(0, deviceIp.length()-1);
                    int p;
                    try {
                        if (deviceIp.contains(":")) { // user typed 192.168.0.190:47655 in the IP field
                            p = Integer.parseInt(deviceIp.substring(deviceIp.indexOf(':') + 1));
                            deviceIp = deviceIp.substring(0, deviceIp.indexOf(':'));
                        } else {
                            p = Integer.parseInt(port.getText().toString().trim());
                        }
                    } catch (Exception e) { Toast.makeText(this, "تأكد من IP و Port", Toast.LENGTH_LONG).show(); return; }
                    if (deviceIp.isEmpty()) { Toast.makeText(this, "اكتب IP الحاسبة", Toast.LENGTH_LONG).show(); return; }
                    checkAndAddManual(deviceName.isEmpty() ? "حاسبتي" : deviceName, deviceIp, p);
                })
                .setNegativeButton("إلغاء", null).show();
    }

    /** Checks what answers at ip:port, fixes the common port mix-up (7777 vs 47655) and saves the real device id. */
    void checkAndAddManual(String deviceName, String deviceIp, int port) {
        status.setText("جاري فحص " + deviceIp + ":" + port + " ...");
        new Thread(() -> {
            int p = port;
            String note = "";
            try {
                String[] r = Net.probe("http://" + deviceIp + ":" + p);
                if ("relay".equals(r[0]) && p != 47655) {
                    String[] r2 = Net.probe("http://" + deviceIp + ":47655");
                    if ("agent".equals(r2[0])) { r = r2; p = 47655; note = "صححت المنفذ إلى 47655 (المنفذ " + port + " هو منفذ السيرفر مو البرنامج). "; }
                    else throw new Exception("المنفذ " + port + " هو منفذ السيرفر (Relay). منفذ برنامج الحاسبة هو 47655.");
                }
                if (!"agent".equals(r[0])) throw new Exception("العنوان يرد بس مو برنامج SatLink. " + Errors.PORTS_HINT + ".");
                JSONObject info = new JSONObject(r[1]);
                String id = info.optString("device_id", "MANUAL-" + System.currentTimeMillis());
                DeviceInfo di = new DeviceInfo(id, deviceName, deviceIp, p, info.optString("version", "PRO"));
                addOrUpdateDevice(di, true);
                final String msg = note + "تمت إضافة الجهاز ✓ الحين اضغط دخول واكتب PIN الاتصال.";
                runOnUiThread(() -> { renderList(); status.setText(msg); Toast.makeText(this, msg, Toast.LENGTH_LONG).show(); });
            } catch (Exception e) {
                final String err = Errors.friendly(e, "http://" + deviceIp + ":" + p);
                runOnUiThread(() -> {
                    status.setText("فشل الفحص");
                    new AlertDialog.Builder(this)
                            .setTitle("ما كدرت أوصل للحاسبة")
                            .setMessage(err + "\n\nتريد تحفظ الجهاز على كل حال؟")
                            .setPositiveButton("احفظه", (dd, ww) -> {
                                addOrUpdateDevice(new DeviceInfo("MANUAL-" + System.currentTimeMillis(), deviceName, deviceIp, port, "PRO"), true);
                                renderList();
                            })
                            .setNegativeButton("لا", null).show();
                });
            }
        }).start();
    }

    String cleanUrl(String raw) {
        String u = raw == null ? "" : raw.trim();
        while (u.endsWith("/")) u = u.substring(0, u.length()-1);
        return u;
    }

    void relaySettings() {
        LinearLayout box = new LinearLayout(this);
        box.setOrientation(LinearLayout.VERTICAL);
        EditText server = new EditText(this);
        server.setHint("مثل http://100.85.12.4:7777 (عنوان Tailscale) أو http://192.168.0.190:7777");
        server.setText(prefs.getString("relay_server", ""));
        EditText token = new EditText(this);
        token.setHint("Owner Token");
        token.setText(prefs.getString("owner_token", "SLR-CHANGE-ME-PRO-2026"));
        box.setPadding(Neon.dp(this, 18), Neon.dp(this, 6), Neon.dp(this, 18), 0);
        box.addView(tv("المنفذ لازم يكون 7777 (منفذ السيرفر). عنوان 192.168 يشتغل بس بالبيت، ومن برّه البيت استخدم عنوان Tailscale اللي يبدي بـ 100. والظاهر بنافذة البرنامج.", 13, Neon.MUTED, 0));
        box.addView(server); box.addView(token);
        new AlertDialog.Builder(this)
                .setTitle("Relay الاتصال من أي مكان")
                .setView(box)
                .setPositiveButton("حفظ وتحديث الأجهزة", (d,w)->{
                    String srv = cleanUrl(server.getText().toString());
                    if (!srv.isEmpty() && !srv.startsWith("http")) srv = "http://" + srv;
                    String tok = token.getText().toString().trim();
                    checkRelayAndList(srv, tok);
                })
                .setNegativeButton("إلغاء", null).show();
    }

    /** Checks the relay address first: fixes the 47655/7777 mix-up and explains other problems clearly. */
    void checkRelayAndList(String srv, String tok) {
        status.setText("جاري فحص السيرفر...");
        new Thread(() -> {
            String url = srv;
            String note = "";
            try {
                String[] r = Net.probe(url);
                if ("agent".equals(r[0])) {
                    String fixed = Net.withPort(url, 7777);
                    String[] r2 = Net.probe(fixed);
                    if (!"relay".equals(r2[0])) throw new Exception("هذا عنوان برنامج الحاسبة (47655) مو السيرفر. منفذ السيرفر 7777، وما رد. تأكد إن SatLinkRelayServer شغال.");
                    url = fixed; note = "صححت المنفذ إلى 7777. ";
                } else if (!"relay".equals(r[0])) {
                    throw new Exception("العنوان يرد بس مو سيرفر SatLink. " + Errors.PORTS_HINT + ".");
                }
                final String good = url, n = note;
                prefs.edit().putString("relay_server", good).putString("owner_token", tok).apply();
                runOnUiThread(() -> {
                    if (!n.isEmpty()) Toast.makeText(this, n, Toast.LENGTH_LONG).show();
                    relayListDevices(good, tok);
                });
            } catch (Exception e) {
                final String err = Errors.friendly(e, url);
                runOnUiThread(() -> {
                    status.setText("فشل الاتصال بالسيرفر");
                    new AlertDialog.Builder(this).setTitle("فشل Relay").setMessage(err).setPositiveButton("تمام", null).show();
                });
            }
        }).start();
    }

    void relayListDevices(String relayServer, String ownerToken) {
        status.setText("جاري الاتصال بسيرفر Relay...");
        new Thread(() -> {
            try {
                String raw = Net.getTextWithToken(cleanUrl(relayServer) + "/api/mobile/devices?token=" + java.net.URLEncoder.encode(ownerToken, "UTF-8"), ownerToken);
                JSONObject root = new JSONObject(raw);
                if (!root.optBoolean("ok", false)) throw new Exception(root.optString("error", "فشل الاتصال"));
                JSONArray arr = root.optJSONArray("devices");
                int count = 0;
                if (arr != null) {
                    for (int i=0; i<arr.length(); i++) {
                        JSONObject o = arr.getJSONObject(i);
                        if (!o.optBoolean("online", false)) continue;
                        DeviceInfo di = new DeviceInfo(
                                o.optString("device_id"),
                                o.optString("device_name", "حاسبتي"),
                                "RELAY",
                                0,
                                o.optString("version", "PRO"),
                                true,
                                cleanUrl(relayServer) + "/api/relay/" + java.net.URLEncoder.encode(ownerToken, "UTF-8")
                        );
                        addOrUpdateDevice(di, false);
                        count++;
                    }
                }
                saveDevices();
                final int c = count;
                runOnUiThread(() -> { renderList(); status.setText(c == 0 ? "السيرفر شغال بس ماكو حاسبة مربوطة بيه. بنافذة البرنامج اضغط \"تشغيل Relay\" وتأكد إن Owner Token نفسه." : "تم تحديث أجهزة Relay: " + c); });
            } catch(Exception e) {
                runOnUiThread(() -> Toast.makeText(this, "فشل Relay: " + Errors.friendly(e, relayServer), Toast.LENGTH_LONG).show());
                runOnUiThread(() -> status.setText("فشل الاتصال بالـ Relay"));
            }
        }).start();
    }

    void loadSavedDevices() {
        devices.clear();
        String raw = prefs.getString("devices", "[]");
        try {
            JSONArray arr = new JSONArray(raw);
            for (int i=0; i<arr.length(); i++) {
                JSONObject o = arr.getJSONObject(i);
                devices.add(new DeviceInfo(
                        o.optString("id"),
                        o.optString("name", "حاسبتي"),
                        o.optString("ip", ""),
                        o.optInt("port", 47655),
                        o.optString("version", "PRO"),
                        o.optBoolean("viaRelay", false),
                        o.optString("relayUrl", "")
                ));
            }
        } catch(Exception ignored) {}
    }

    void saveDevices() {
        try {
            JSONArray arr = new JSONArray();
            for (DeviceInfo d: devices) {
                JSONObject o = new JSONObject();
                o.put("id", d.id); o.put("name", d.name); o.put("ip", d.ip); o.put("port", d.port); o.put("version", d.version); o.put("viaRelay", d.viaRelay); o.put("relayUrl", d.relayUrl);
                arr.put(o);
            }
            prefs.edit().putString("devices", arr.toString()).apply();
        } catch(Exception ignored) {}
    }
}

package com.satlink.remotepro;

import java.net.ConnectException;
import java.net.NoRouteToHostException;
import java.net.SocketTimeoutException;
import java.net.URL;
import java.net.UnknownHostException;

/** Turns network exceptions into clear Arabic messages that say what to do. */
public final class Errors {
    private Errors() {}

    public static final String PORTS_HINT = "برنامج الحاسبة = 47655، السيرفر (Relay) = 7777";

    public static boolean isPrivateHost(String url) {
        try {
            String h = url.startsWith("http") ? new URL(url).getHost() : url.split(":")[0];
            if (h.startsWith("192.168.") || h.startsWith("10.") || h.equals("127.0.0.1") || h.equals("localhost")) return true;
            if (h.startsWith("172.")) {
                int second = Integer.parseInt(h.split("\\.")[1]);
                return second >= 16 && second <= 31;
            }
        } catch (Exception ignored) {}
        return false;
    }

    public static String stripHtml(String s) {
        if (s == null) return "";
        return s.replaceAll("(?s)<[^>]*>", " ").replaceAll("\\s+", " ").trim();
    }

    public static String friendly(Exception e, String url) {
        String m = e.getMessage() == null ? "" : e.getMessage();
        boolean priv = url != null && isPrivateHost(url);

        if (m.contains("PIN")) {
            return "PIN غير صحيح. اكتب PIN الاتصال (6 أرقام باللون الأخضر بنافذة البرنامج بالحاسبة)، مو Master PIN.";
        }
        if (m.contains("Owner Token")) {
            return "Owner Token مو نفسه. لازم يكون نفس التوكن بالتطبيق وبملفي server_config.json و relay_config.json.";
        }
        if (m.contains("404") || m.contains("Not Found")) {
            return "العنوان أو المنفذ غلط. " + PORTS_HINT + ".";
        }
        if (e instanceof SocketTimeoutException || m.contains("timeout") || m.contains("timed out")) {
            return priv
                    ? "انتهت المهلة. هذا عنوان شبكة البيت: يشتغل بس إذا الموبايل على نفس الوايفاي. من برّه البيت استخدم Tailscale."
                    : "انتهت المهلة: الحاسبة أو السيرفر ما يرد. تأكد إن البرنامج شغال والإنترنت يشتغل.";
        }
        if (e instanceof ConnectException || e instanceof NoRouteToHostException
                || m.contains("Failed to connect") || m.contains("ECONNREFUSED") || m.contains("Connection refused")
                || m.contains("EHOSTUNREACH") || m.contains("ENETUNREACH")) {
            return priv
                    ? "ما وصلت للحاسبة. هذا عنوان شبكة البيت ويشتغل بس على نفس الوايفاي. تأكد إن البرنامج شغال، وشغّل ALLOW_FIREWALL.bat بالحاسبة مرة وحدة. من برّه البيت استخدم Tailscale."
                    : "ما وصلت للعنوان. تأكد إن البرنامج والسيرفر شغالين، وإن المنفذ صحيح (" + PORTS_HINT + ").";
        }
        if (e instanceof UnknownHostException) {
            return "العنوان مكتوب غلط أو ماكو إنترنت.";
        }
        String clean = stripHtml(m);
        if (clean.isEmpty()) clean = e.getClass().getSimpleName();
        return clean.length() > 160 ? clean.substring(0, 160) : clean;
    }
}

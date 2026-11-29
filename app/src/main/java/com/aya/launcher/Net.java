package com.aya.launcher;

import android.net.Uri;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.net.HttpURLConnection;
import java.net.URL;
import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import org.json.JSONArray;
import org.json.JSONObject;

/** İnternetten duvar kağıdı kaynağı: Reddit, GitHub deposu, Google Fotoğraflar paylaşılan albümü veya herhangi bir adres. Yalnızca https. */
final class Net {
    private Net() {}

    private static final String UA = "Mozilla/5.0 (Linux; Android 12; Android TV) AYALauncher/1.0";
    private static final int MAX_LIST = 300;
    private static final Pattern IMG = Pattern.compile(
            "https://[^\\s\"'<>\\\\)]+?\\.(?:jpe?g|png|webp)(?:\\?[^\\s\"'<>\\\\)]*)?", Pattern.CASE_INSENSITIVE);
    private static final Pattern GPHOTO = Pattern.compile("https://lh3\\.googleusercontent\\.com/pw/[A-Za-z0-9_\\-]{20,}");

    /** Kullanıcının yazdığını tam https adresine çevirir ("r/EarthPorn" -> reddit adresi). */
    static String norm(String s) {
        s = s.trim();
        if (s.matches("(?i)^/?r/[A-Za-z0-9_]+/?$")) return "https://www.reddit.com/" + s.replaceAll("^/+|/+$", "");
        if (!s.matches("(?i)^https?://.*")) s = "https://" + s;
        if (s.regionMatches(true, 0, "http://", 0, 7)) s = "https://" + s.substring(7);
        return s;
    }

    /** Adresten görsel bağlantılarının listesini çıkarır (ağ işlemi, arka plan iş parçacığında çağrılmalı). */
    static List<String> list(String src) throws Exception {
        String u = norm(src);
        String host = new URL(u).getHost().toLowerCase(Locale.ROOT);
        if (host.equals("reddit.com") || host.endsWith(".reddit.com")) return reddit(u);
        if (host.equals("github.com") || host.equals("www.github.com")) return github(new URL(u));
        if (host.equals("picsum.photos") && u.contains("/v2/list")) return picsum(u);
        return generic(u);
    }

    // ───────────── Reddit ─────────────

    private static List<String> reddit(String u) throws Exception {
        String base = u.split("[?#]")[0].replaceAll("/+$", "");
        String q = "raw_json=1&limit=100";
        String json;
        if (base.matches("(?i).*/r/[^/]+")) json = base + "/top.json?t=month&" + q;
        else if (base.endsWith(".json")) json = base + "?" + q;
        else json = base + ".json?" + q;

        JSONArray ch = new JSONObject(text(get(json, 3_000_000))).getJSONObject("data").getJSONArray("children");
        List<String> out = new ArrayList<>();
        for (int i = 0; i < ch.length() && out.size() < MAX_LIST; i++) {
            JSONObject d = ch.getJSONObject(i).optJSONObject("data");
            if (d == null || d.optBoolean("over_18") || d.optBoolean("is_video")) continue;
            String link = d.optString("url", "");
            String pu = null;
            int w = 0, h = 0;
            JSONObject pv = d.optJSONObject("preview");
            if (pv != null) {
                JSONArray im = pv.optJSONArray("images");
                if (im != null && im.length() > 0) {
                    JSONObject s0 = im.getJSONObject(0).optJSONObject("source");
                    if (s0 != null) { pu = s0.optString("url", null); w = s0.optInt("width"); h = s0.optInt("height"); }
                }
            }
            if (w > 0 && h > w) continue;   // dikey görseller duvar kağıdına uymaz
            String pick = link.matches("(?i)^https://(i\\.redd\\.it|i\\.imgur\\.com)/.+\\.(jpe?g|png|webp)$") ? link : pu;
            if (pick != null && pick.startsWith("https://")) out.add(pick);
        }
        return out;
    }

    // ───────────── Picsum (picsum.photos/v2/list) ─────────────

    /** Liste JSON'dur; her kayıttan ekran boyunda (1920x1080) görsel adresi üretilir. Sayfa yoksa rastgele seçilir, böylece hep aynı ilk 30 gelmez. */
    private static List<String> picsum(String u) throws Exception {
        String q = u;
        if (!u.contains("page=")) {
            int lim = 30;
            Matcher m = Pattern.compile("[?&]limit=(\\d+)").matcher(u);
            if (m.find()) lim = Math.max(1, Math.min(100, Integer.parseInt(m.group(1))));
            q = u + (u.contains("?") ? "&" : "?") + "page=" + (1 + new java.util.Random().nextInt(Math.max(1, 1000 / lim)));
        }
        List<String> out = picsumParse(q);
        if (out.isEmpty() && !q.equals(u)) out = picsumParse(u);   // rastgele sayfa boş çıktıysa ilk sayfa
        return out;
    }

    private static List<String> picsumParse(String q) throws Exception {
        JSONArray a = new JSONArray(text(get(q, 2_000_000)));
        List<String> out = new ArrayList<>();
        for (int i = 0; i < a.length() && out.size() < MAX_LIST; i++) {
            JSONObject o = a.optJSONObject(i);
            if (o == null) continue;
            String id = o.optString("id", "");
            if (!id.matches("\\d+")) continue;
            int w = o.optInt("width"), h = o.optInt("height");
            if (w > 0 && h > w) continue;   // dikey olanlar atlanır
            out.add("https://picsum.photos/id/" + id + "/1920/1080");
        }
        return out;
    }

    // ───────────── GitHub deposu ─────────────

    /** github.com/kullanici/depo[/tree/dal/alt/klasor] -> depodaki görseller (raw.githubusercontent.com). */
    private static List<String> github(URL url) throws Exception {
        String[] sg = url.getPath().replaceAll("^/+|/+$", "").split("/");
        if (sg.length < 2) throw new IOException("depo adresi eksik");
        String user = sg[0], repo = sg[1].replaceAll("\\.git$", "");
        String br = "HEAD";
        StringBuilder sub = new StringBuilder();
        if (sg.length >= 4 && sg[2].equals("tree")) {
            br = sg[3];
            for (int i = 4; i < sg.length; i++) sub.append(sg[i]).append('/');
        }
        String api = "https://api.github.com/repos/" + user + "/" + repo + "/git/trees/" + Uri.encode(br) + "?recursive=1";
        JSONArray tr = new JSONObject(text(get(api, 8_000_000))).getJSONArray("tree");
        String prefix = sub.toString();
        List<String> out = new ArrayList<>();
        for (int i = 0; i < tr.length() && out.size() < MAX_LIST; i++) {
            JSONObject o = tr.getJSONObject(i);
            if (!"blob".equals(o.optString("type"))) continue;
            String path = o.optString("path", "");
            String lp = path.toLowerCase(Locale.ROOT);
            if (!(lp.endsWith(".jpg") || lp.endsWith(".jpeg") || lp.endsWith(".png") || lp.endsWith(".webp"))) continue;
            if (!prefix.isEmpty() && !path.startsWith(prefix)) continue;
            StringBuilder enc = new StringBuilder();
            for (String part : path.split("/")) { if (enc.length() > 0) enc.append('/'); enc.append(Uri.encode(part)); }
            out.add("https://raw.githubusercontent.com/" + user + "/" + repo + "/" + Uri.encode(br) + "/" + enc);
        }
        return out;
    }

    // ───────────── Genel adres / Google Fotoğraflar ─────────────

    private static List<String> generic(String u) throws Exception {
        HttpURLConnection c = open(u, false);
        String ct = c.getContentType();
        if (ct != null && ct.toLowerCase(Locale.ROOT).startsWith("image/")) {
            c.disconnect();
            List<String> one = new ArrayList<>();
            one.add(u);
            return one;
        }
        String t = text(read(c, 4_000_000))
                .replace("\\u003d", "=").replace("\\u0026", "&").replace("\\/", "/");
        Set<String> set = new LinkedHashSet<>();
        // Google Fotoğraflar paylaşılan albüm sayfası: lh3 adresleri, ekrana uygun boyutla istenir
        Matcher g = GPHOTO.matcher(t);
        while (g.find() && set.size() < MAX_LIST) set.add(g.group() + "=w1920-h1080");
        Matcher m = IMG.matcher(t);
        while (m.find() && set.size() < MAX_LIST) set.add(m.group());
        return new ArrayList<>(set);
    }

    // ───────────── HTTP ─────────────

    private static HttpURLConnection open(String u, boolean json) throws IOException {
        if (!u.startsWith("https://")) throw new IOException("yalnızca https");
        HttpURLConnection c = (HttpURLConnection) new URL(u).openConnection();
        c.setConnectTimeout(10000);
        c.setReadTimeout(20000);
        c.setInstanceFollowRedirects(true);
        c.setRequestProperty("User-Agent", UA);
        c.setRequestProperty("Accept", json ? "application/json,*/*" : "*/*");
        int rc = c.getResponseCode();
        if (rc < 200 || rc >= 300) { c.disconnect(); throw new IOException("HTTP " + rc); }
        return c;
    }

    private static byte[] read(HttpURLConnection c, int max) throws IOException {
        try (InputStream in = c.getInputStream()) {
            ByteArrayOutputStream bo = new ByteArrayOutputStream();
            byte[] b = new byte[16384];
            int n, t = 0;
            while ((n = in.read(b)) > 0) {
                t += n;
                if (t > max) throw new IOException("çok büyük");
                bo.write(b, 0, n);
            }
            return bo.toByteArray();
        } finally {
            c.disconnect();
        }
    }

    static byte[] get(String u, int max) throws IOException { return read(open(u, u.contains(".json") || u.contains("api.github.com")), max); }

    private static String text(byte[] b) throws IOException { return new String(b, "UTF-8"); }
}

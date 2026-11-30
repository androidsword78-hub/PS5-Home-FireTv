package tv.dumbtv.home;

import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.drawable.Drawable;

import org.json.JSONArray;
import org.json.JSONObject;

import java.io.BufferedInputStream;
import java.io.ByteArrayOutputStream;
import java.io.InputStream;
import java.io.OutputStream;
import java.net.Inet4Address;
import java.net.InetAddress;
import java.net.InetSocketAddress;
import java.net.NetworkInterface;
import java.net.ServerSocket;
import java.net.Socket;
import java.net.URLDecoder;
import java.nio.charset.StandardCharsets;
import java.security.SecureRandom;
import java.util.Collections;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

/**
 * Petit serveur web local (port 8080) qui sert l'appli du téléphone :
 * télécommande, applis, assistant et réglages. Protégé par un code à 6 chiffres.
 */
final class Remote {
    private Remote() {}

    static final int PORT = 8080;
    private static volatile boolean started = false;
    private static final Map<String, byte[]> iconCache = new ConcurrentHashMap<>();

    static synchronized void start(Context c) {
        if (started) return;
        started = true;
        Hub.init(c);
        Thread t = new Thread(Remote::loop, "neon-remote");
        t.setDaemon(true);
        t.start();
    }

    static String token() {
        String t = Hub.prefs.getString("token", null);
        if (t == null) {
            t = String.format(Locale.US, "%06d", new SecureRandom().nextInt(1_000_000));
            Hub.prefs.edit().putString("token", t).apply();
        }
        return t;
    }

    static String baseUrl() {
        String ip = ip();
        return ip == null ? null : "http://" + ip + ":" + PORT + "/";
    }

    static String pairUrl() {
        String b = baseUrl();
        return b == null ? null : b + "?t=" + token();
    }

    static String ip() {
        try {
            for (NetworkInterface ni : Collections.list(NetworkInterface.getNetworkInterfaces())) {
                if (!ni.isUp() || ni.isLoopback()) continue;
                for (InetAddress a : Collections.list(ni.getInetAddresses())) {
                    if (a instanceof Inet4Address && a.isSiteLocalAddress()) return a.getHostAddress();
                }
            }
        } catch (Exception ignored) { }
        return null;
    }

    private static void loop() {
        ExecutorService pool = Executors.newFixedThreadPool(4);
        while (true) {
            try (ServerSocket ss = new ServerSocket()) {
                ss.setReuseAddress(true);
                ss.bind(new InetSocketAddress(PORT));
                while (true) {
                    final Socket s = ss.accept();
                    pool.execute(() -> handle(s));
                }
            } catch (Exception e) {
                try { Thread.sleep(3000); } catch (InterruptedException ignored) { }
            }
        }
    }

    private static void handle(Socket s) {
        try (Socket sock = s) {
            sock.setSoTimeout(60000);
            InputStream in = new BufferedInputStream(sock.getInputStream());
            String reqLine = readLine(in);
            if (reqLine == null) return;
            String[] parts = reqLine.split(" ");
            if (parts.length < 2) return;
            String method = parts[0];
            String target = parts[1];

            Map<String, String> headers = new HashMap<>();
            String line;
            while ((line = readLine(in)) != null && !line.isEmpty()) {
                int i = line.indexOf(':');
                if (i > 0) headers.put(line.substring(0, i).trim().toLowerCase(Locale.ROOT), line.substring(i + 1).trim());
            }
            int len = 0;
            try { len = Integer.parseInt(headers.getOrDefault("content-length", "0")); } catch (Exception ignored) { }
            if (len < 0 || len > 200_000) return;
            byte[] body = new byte[len];
            int off = 0;
            while (off < len) {
                int n = in.read(body, off, len - off);
                if (n < 0) break;
                off += n;
            }

            String path = target, query = "";
            int q = target.indexOf('?');
            if (q >= 0) {
                path = target.substring(0, q);
                query = target.substring(q + 1);
            }
            Map<String, String> qp = parseQuery(query);
            OutputStream out = sock.getOutputStream();

            if (path.equals("/") || path.equals("/index.html")) {
                send(out, 200, "text/html; charset=utf-8", asset("remote.html"));
                return;
            }
            if (!path.startsWith("/api/")) {
                send(out, 404, "text/plain; charset=utf-8", "Introuvable".getBytes(StandardCharsets.UTF_8));
                return;
            }
            String tok = headers.get("x-token");
            if (tok == null) tok = qp.get("t");
            if (!token().equals(tok)) {
                json(out, 401, new JSONObject().put("error", "Code de connexion incorrect"));
                return;
            }
            JSONObject req = new JSONObject();
            if (len > 0) {
                try { req = new JSONObject(new String(body, StandardCharsets.UTF_8)); } catch (Exception ignored) { }
            }
            route(method, path, qp, req, out);
        } catch (Exception ignored) { }
    }

    private static void route(String method, String path, Map<String, String> qp, JSONObject req, OutputStream out) throws Exception {
        switch (path) {
            case "/api/state": {
                List<AppStore.App> apps = AppStore.load(Hub.app, Hub.prefs);
                JSONArray arr = new JSONArray();
                for (AppStore.App a : apps) arr.put(new JSONObject().put("p", a.pkg).put("l", a.label));
                JSONArray favs = new JSONArray();
                for (String f : AppStore.favorites(Hub.prefs, apps)) favs.put(f);
                json(out, 200, new JSONObject()
                        .put("apps", arr)
                        .put("favs", favs)
                        .put("decor", NeonBackground.NAMES[Hub.decor() % NeonBackground.NAMES.length])
                        .put("weather", Weather.ok ? Weather.icon + " " + Weather.temp + "° " + Weather.desc : "")
                        .put("gemini", !Hub.prefs.getString("gemini_key", "").isEmpty())
                        .put("home", Hub.homeResumed));
                return;
            }
            case "/api/icon": {
                String p = qp.get("p");
                byte[] png = p == null ? null : icon(p);
                if (png == null) send(out, 404, "text/plain", new byte[0]);
                else send(out, 200, "image/png", png);
                return;
            }
            case "/api/key": {
                boolean ok = Hub.key(req.optString("k"));
                json(out, 200, new JSONObject().put("ok", ok));
                return;
            }
            case "/api/launch": {
                boolean ok = Hub.launch(req.optString("p"));
                json(out, 200, new JSONObject().put("ok", ok));
                return;
            }
            case "/api/resume":
                json(out, 200, new JSONObject().put("ok", Hub.resume()));
                return;
            case "/api/decor":
                json(out, 200, new JSONObject().put("ok", true).put("decor", Hub.nextDecor()));
                return;
            case "/api/wifi":
                Hub.showWifi();
                json(out, 200, new JSONObject().put("ok", true));
                return;
            case "/api/ask": {
                String reply = Brain.askSync(req.optString("q"));
                json(out, 200, new JSONObject().put("reply", reply));
                return;
            }
            case "/api/reset":
                Brain.reset();
                json(out, 200, new JSONObject().put("ok", true));
                return;
            case "/api/settings": {
                if ("POST".equals(method)) {
                    android.content.SharedPreferences.Editor e = Hub.prefs.edit();
                    String msg = "Réglages enregistrés.";
                    if (req.has("key")) {
                        String k = req.optString("key").trim();
                        if (!k.isEmpty()) e.putString("gemini_key", k);
                    }
                    if (req.optBoolean("clearKey", false)) e.remove("gemini_key");
                    if (req.has("model")) e.putString("gemini_model", req.optString("model").trim());
                    if (req.has("ssid")) e.putString("wifi_ssid", req.optString("ssid").trim());
                    if (req.has("wifipass")) e.putString("wifi_pass", req.optString("wifipass"));
                    e.commit();
                    String city = req.optString("city", "").trim();
                    if (!city.isEmpty() && !city.equalsIgnoreCase(Weather.city(Hub.prefs))) {
                        String found = Weather.setCityBlocking(Hub.prefs, city);
                        msg = found == null ? "Réglages enregistrés, mais ville introuvable : " + city
                                : "Réglages enregistrés. Météo : " + found + ".";
                        Hub.post("weather", null);
                    }
                    json(out, 200, settings().put("message", msg));
                } else {
                    json(out, 200, settings());
                }
                return;
            }
        }
        json(out, 404, new JSONObject().put("error", "Inconnu"));
    }

    private static JSONObject settings() throws Exception {
        return new JSONObject()
                .put("hasKey", !Hub.prefs.getString("gemini_key", "").isEmpty())
                .put("model", Hub.prefs.getString("gemini_model", Gemini.DEFAULT_MODEL))
                .put("city", Weather.city(Hub.prefs))
                .put("ssid", Hub.prefs.getString("wifi_ssid", ""))
                .put("hasWifiPass", !Hub.prefs.getString("wifi_pass", "").isEmpty());
    }

    private static byte[] icon(String pkg) {
        byte[] cached = iconCache.get(pkg);
        if (cached != null) return cached;
        try {
            Drawable d = Hub.app.getPackageManager().getApplicationIcon(pkg);
            Bitmap b = Bitmap.createBitmap(128, 128, Bitmap.Config.ARGB_8888);
            Canvas c = new Canvas(b);
            d.setBounds(0, 0, 128, 128);
            d.draw(c);
            ByteArrayOutputStream o = new ByteArrayOutputStream();
            b.compress(Bitmap.CompressFormat.PNG, 100, o);
            b.recycle();
            byte[] png = o.toByteArray();
            iconCache.put(pkg, png);
            return png;
        } catch (Exception e) {
            return null;
        }
    }

    private static byte[] asset(String name) {
        try (InputStream in = Hub.app.getAssets().open(name)) {
            ByteArrayOutputStream o = new ByteArrayOutputStream();
            byte[] buf = new byte[8192];
            int n;
            while ((n = in.read(buf)) > 0) o.write(buf, 0, n);
            return o.toByteArray();
        } catch (Exception e) {
            return "Erreur".getBytes(StandardCharsets.UTF_8);
        }
    }

    private static void json(OutputStream out, int code, JSONObject o) throws Exception {
        send(out, code, "application/json; charset=utf-8", o.toString().getBytes(StandardCharsets.UTF_8));
    }

    private static void send(OutputStream out, int code, String type, byte[] data) throws Exception {
        String status = code == 200 ? "OK" : code == 401 ? "Unauthorized" : code == 404 ? "Not Found" : "Error";
        String head = "HTTP/1.1 " + code + " " + status + "\r\n"
                + "Content-Type: " + type + "\r\n"
                + "Content-Length: " + data.length + "\r\n"
                + "Cache-Control: no-store\r\n"
                + "Connection: close\r\n\r\n";
        out.write(head.getBytes(StandardCharsets.UTF_8));
        out.write(data);
        out.flush();
    }

    private static String readLine(InputStream in) throws Exception {
        ByteArrayOutputStream b = new ByteArrayOutputStream();
        int c;
        boolean any = false;
        while ((c = in.read()) != -1) {
            any = true;
            if (c == '\n') break;
            if (c != '\r') b.write(c);
            if (b.size() > 8192) break;
        }
        if (!any) return null;
        return b.toString("UTF-8");
    }

    private static Map<String, String> parseQuery(String q) {
        Map<String, String> m = new HashMap<>();
        if (q == null || q.isEmpty()) return m;
        for (String kv : q.split("&")) {
            int i = kv.indexOf('=');
            try {
                if (i > 0) m.put(URLDecoder.decode(kv.substring(0, i), "UTF-8"), URLDecoder.decode(kv.substring(i + 1), "UTF-8"));
                else m.put(URLDecoder.decode(kv, "UTF-8"), "");
            } catch (Exception ignored) { }
        }
        return m;
    }
}

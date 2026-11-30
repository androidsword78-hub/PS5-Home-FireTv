package tv.dumbtv.home;

import android.content.SharedPreferences;

import org.json.JSONArray;
import org.json.JSONObject;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.net.HttpURLConnection;
import java.net.URL;
import java.net.URLEncoder;
import java.util.Locale;

/** Météo via Open-Meteo (gratuit, sans clé, sans pub). */
final class Weather {
    private Weather() {}

    interface Cb { void done(boolean ok); }

    static final double DEF_LAT = 48.8566, DEF_LON = 2.3522;

    static volatile boolean ok = false;
    static volatile String icon = "", desc = "", tomorrow = "";
    static volatile long temp = 0;
    static volatile long lastFetch = 0;

    static String city(SharedPreferences p) { return p.getString("city", "Paris"); }

    static String nowText(SharedPreferences p) {
        if (!ok) return "Je n'ai pas encore la météo.";
        return "Il fait " + temp + "° à " + city(p) + ", " + desc.toLowerCase(Locale.FRANCE) + ".";
    }

    static void fetch(SharedPreferences p, Cb cb) {
        new Thread(() -> {
            boolean res = fetchBlocking(p);
            if (cb != null) Hub.main.post(() -> cb.done(res));
        }).start();
    }

    static boolean fetchBlocking(SharedPreferences p) {
        try {
            double lat = Double.longBitsToDouble(p.getLong("lat", Double.doubleToLongBits(DEF_LAT)));
            double lon = Double.longBitsToDouble(p.getLong("lon", Double.doubleToLongBits(DEF_LON)));
            String u = String.format(Locale.US,
                    "https://api.open-meteo.com/v1/forecast?latitude=%.4f&longitude=%.4f"
                            + "&current=temperature_2m,weather_code,is_day"
                            + "&daily=weather_code,temperature_2m_max,temperature_2m_min"
                            + "&forecast_days=2&timezone=auto", lat, lon);
            JSONObject root = new JSONObject(get(u));
            JSONObject cur = root.getJSONObject("current");
            int code = cur.getInt("weather_code");
            boolean day = cur.optInt("is_day", 1) == 1;
            temp = Math.round(cur.getDouble("temperature_2m"));
            icon = icon(code, day);
            desc = desc(code);
            JSONObject daily = root.optJSONObject("daily");
            if (daily != null) {
                JSONArray codes = daily.optJSONArray("weather_code");
                JSONArray mx = daily.optJSONArray("temperature_2m_max");
                JSONArray mn = daily.optJSONArray("temperature_2m_min");
                if (codes != null && codes.length() > 1 && mx != null && mn != null) {
                    int c2 = codes.getInt(1);
                    tomorrow = "Demain à " + city(p) + " : " + desc(c2).toLowerCase(Locale.FRANCE)
                            + ", entre " + Math.round(mn.getDouble(1)) + "° et " + Math.round(mx.getDouble(1)) + "°.";
                }
            }
            ok = true;
            lastFetch = System.currentTimeMillis();
            return true;
        } catch (Exception e) {
            return false;
        }
    }

    /** Cherche la ville, l'enregistre ; renvoie son nom officiel ou null. */
    static String setCityBlocking(SharedPreferences p, String name) {
        try {
            String u = "https://geocoding-api.open-meteo.com/v1/search?count=1&language=fr&format=json&name="
                    + URLEncoder.encode(name.trim(), "UTF-8");
            JSONArray res = new JSONObject(get(u)).optJSONArray("results");
            if (res == null || res.length() == 0) return null;
            JSONObject o = res.getJSONObject(0);
            String n = o.optString("name", name.trim());
            p.edit()
                    .putString("city", n)
                    .putLong("lat", Double.doubleToLongBits(o.getDouble("latitude")))
                    .putLong("lon", Double.doubleToLongBits(o.getDouble("longitude")))
                    .commit();
            fetchBlocking(p);
            return n;
        } catch (Exception e) {
            return null;
        }
    }

    static String get(String url) throws IOException {
        HttpURLConnection c = (HttpURLConnection) new URL(url).openConnection();
        c.setConnectTimeout(8000);
        c.setReadTimeout(8000);
        c.setRequestProperty("User-Agent", "NeonHome/2.0");
        try (InputStream in = c.getInputStream()) {
            return readAll(in);
        } finally {
            c.disconnect();
        }
    }

    static String readAll(InputStream in) throws IOException {
        ByteArrayOutputStream o = new ByteArrayOutputStream();
        byte[] buf = new byte[4096];
        int n;
        while ((n = in.read(buf)) > 0) o.write(buf, 0, n);
        return o.toString("UTF-8");
    }

    static String icon(int code, boolean day) {
        if (code == 0) return day ? "☀️" : "🌙";
        if (code <= 2) return day ? "🌤️" : "☁️";
        if (code == 3) return "☁️";
        if (code == 45 || code == 48) return "🌫️";
        if (code >= 51 && code <= 67) return "🌧️";
        if (code >= 71 && code <= 77) return "❄️";
        if (code >= 80 && code <= 82) return "🌦️";
        if (code == 85 || code == 86) return "🌨️";
        if (code >= 95) return "⛈️";
        return "🌡️";
    }

    static String desc(int code) {
        if (code == 0) return "Ciel dégagé";
        if (code == 1) return "Plutôt dégagé";
        if (code == 2) return "Partiellement nuageux";
        if (code == 3) return "Couvert";
        if (code == 45 || code == 48) return "Brouillard";
        if (code >= 51 && code <= 55) return "Bruine";
        if (code == 56 || code == 57) return "Bruine verglaçante";
        if (code >= 61 && code <= 65) return "Pluie";
        if (code == 66 || code == 67) return "Pluie verglaçante";
        if (code >= 71 && code <= 75) return "Neige";
        if (code == 77) return "Grains de neige";
        if (code >= 80 && code <= 82) return "Averses";
        if (code == 85 || code == 86) return "Averses de neige";
        if (code == 95) return "Orage";
        if (code >= 96) return "Orage et grêle";
        return "Météo";
    }
}

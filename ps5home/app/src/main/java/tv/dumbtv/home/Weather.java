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
class Weather {
    interface Cb { void done(String text); }

    static final double DEF_LAT = 48.8566, DEF_LON = 2.3522;
    private final SharedPreferences p;

    Weather(SharedPreferences p) { this.p = p; }

    String city() { return p.getString("city", "Paris"); }

    void fetch(Cb cb) {
        new Thread(() -> {
            try {
                double lat = Double.longBitsToDouble(p.getLong("lat", Double.doubleToLongBits(DEF_LAT)));
                double lon = Double.longBitsToDouble(p.getLong("lon", Double.doubleToLongBits(DEF_LON)));
                String u = String.format(Locale.US,
                        "https://api.open-meteo.com/v1/forecast?latitude=%.4f&longitude=%.4f"
                                + "&current=temperature_2m,weather_code,is_day&timezone=auto", lat, lon);
                JSONObject cur = new JSONObject(get(u)).getJSONObject("current");
                int code = cur.getInt("weather_code");
                boolean day = cur.optInt("is_day", 1) == 1;
                long temp = Math.round(cur.getDouble("temperature_2m"));
                cb.done(icon(code, day) + "  " + temp + "°  " + city());
            } catch (Exception e) {
                cb.done(null);
            }
        }).start();
    }

    /** Cherche la ville, l'enregistre ; renvoie son nom officiel ou null. */
    void setCity(String name, Cb cb) {
        new Thread(() -> {
            try {
                String u = "https://geocoding-api.open-meteo.com/v1/search?count=1&language=fr&format=json&name="
                        + URLEncoder.encode(name.trim(), "UTF-8");
                JSONArray res = new JSONObject(get(u)).optJSONArray("results");
                if (res == null || res.length() == 0) { cb.done(null); return; }
                JSONObject o = res.getJSONObject(0);
                String n = o.optString("name", name.trim());
                p.edit()
                        .putString("city", n)
                        .putLong("lat", Double.doubleToLongBits(o.getDouble("latitude")))
                        .putLong("lon", Double.doubleToLongBits(o.getDouble("longitude")))
                        .apply();
                cb.done(n);
            } catch (Exception e) {
                cb.done(null);
            }
        }).start();
    }

    private static String get(String url) throws IOException {
        HttpURLConnection c = (HttpURLConnection) new URL(url).openConnection();
        c.setConnectTimeout(8000);
        c.setReadTimeout(8000);
        c.setRequestProperty("User-Agent", "PS5Home/1.0");
        try (InputStream in = c.getInputStream()) {
            ByteArrayOutputStream o = new ByteArrayOutputStream();
            byte[] buf = new byte[4096];
            int n;
            while ((n = in.read(buf)) > 0) o.write(buf, 0, n);
            return o.toString("UTF-8");
        } finally {
            c.disconnect();
        }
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
}

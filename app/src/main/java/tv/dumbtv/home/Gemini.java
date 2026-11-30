package tv.dumbtv.home;

import org.json.JSONArray;
import org.json.JSONObject;

import java.io.InputStream;
import java.io.OutputStream;
import java.net.HttpURLConnection;
import java.net.URL;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;

/** Appel REST à l'API Gemini (generateContent), avec appels de fonctions. */
final class Gemini {
    private Gemini() {}

    static final String DEFAULT_MODEL = "gemini-3.8-flash";
    static final String FALLBACK_MODEL = "gemini-flash-latest";

    static class Result {
        String text = "";
        final List<String[]> calls = new ArrayList<>(); // {nom, appli}
        String error;
        int code;
    }

    static Result generate(String key, String model, String system, JSONArray contents, JSONArray tools) {
        Result r = call(key, model, system, contents, tools);
        if (r.error != null && r.code == 404 && !FALLBACK_MODEL.equals(model)) {
            r = call(key, FALLBACK_MODEL, system, contents, tools);
        }
        return r;
    }

    private static Result call(String key, String model, String system, JSONArray contents, JSONArray tools) {
        Result r = new Result();
        HttpURLConnection c = null;
        try {
            JSONObject body = new JSONObject();
            body.put("systemInstruction", new JSONObject()
                    .put("parts", new JSONArray().put(new JSONObject().put("text", system))));
            body.put("contents", contents);
            if (tools != null) body.put("tools", tools);
            body.put("generationConfig", new JSONObject()
                    .put("temperature", 0.7)
                    .put("maxOutputTokens", 2048));

            URL url = new URL("https://generativelanguage.googleapis.com/v1beta/models/" + model + ":generateContent");
            c = (HttpURLConnection) url.openConnection();
            c.setRequestMethod("POST");
            c.setConnectTimeout(10000);
            c.setReadTimeout(45000);
            c.setDoOutput(true);
            c.setRequestProperty("Content-Type", "application/json; charset=utf-8");
            c.setRequestProperty("x-goog-api-key", key);
            byte[] data = body.toString().getBytes(StandardCharsets.UTF_8);
            try (OutputStream o = c.getOutputStream()) {
                o.write(data);
            }
            r.code = c.getResponseCode();
            InputStream in = r.code >= 400 ? c.getErrorStream() : c.getInputStream();
            String resp = in == null ? "" : Weather.readAll(in);
            if (r.code >= 400) {
                String msg = "Erreur " + r.code;
                try {
                    msg = new JSONObject(resp).getJSONObject("error").optString("message", msg);
                } catch (Exception ignored) { }
                r.error = msg;
                return r;
            }
            JSONObject root = new JSONObject(resp);
            JSONArray cands = root.optJSONArray("candidates");
            if (cands == null || cands.length() == 0) {
                r.error = "Pas de réponse (contenu bloqué ?)";
                return r;
            }
            JSONObject content = cands.getJSONObject(0).optJSONObject("content");
            JSONArray parts = content == null ? null : content.optJSONArray("parts");
            StringBuilder sb = new StringBuilder();
            if (parts != null) {
                for (int i = 0; i < parts.length(); i++) {
                    JSONObject p = parts.getJSONObject(i);
                    if (p.optBoolean("thought", false)) continue;
                    if (p.has("text")) sb.append(p.optString("text"));
                    JSONObject fc = p.optJSONObject("functionCall");
                    if (fc != null) {
                        JSONObject args = fc.optJSONObject("args");
                        r.calls.add(new String[]{fc.optString("name"), args == null ? "" : args.optString("app", "")});
                    }
                }
            }
            r.text = sb.toString().trim();
            return r;
        } catch (Exception e) {
            r.error = "Connexion impossible à Gemini (" + e.getClass().getSimpleName() + ")";
            return r;
        } finally {
            if (c != null) c.disconnect();
        }
    }

    /** Fonctions que l'IA peut déclencher sur la télé. */
    static JSONArray tools() {
        try {
            JSONArray fns = new JSONArray();
            fns.put(new JSONObject()
                    .put("name", "open_app")
                    .put("description", "Ouvre une application installée sur la télé (ex. Netflix, YouTube).")
                    .put("parameters", new JSONObject()
                            .put("type", "object")
                            .put("properties", new JSONObject().put("app", new JSONObject()
                                    .put("type", "string")
                                    .put("description", "Nom de l'application, tel qu'il apparaît dans la liste.")))
                            .put("required", new JSONArray().put("app"))));
            fns.put(new JSONObject().put("name", "next_decor")
                    .put("description", "Passe au fond d'écran animé suivant de l'écran d'accueil."));
            fns.put(new JSONObject().put("name", "show_guest_wifi")
                    .put("description", "Affiche sur la télé le QR code du Wi-Fi invités."));
            fns.put(new JSONObject().put("name", "resume_playback")
                    .put("description", "Rouvre la dernière application utilisée pour reprendre la lecture."));
            return new JSONArray().put(new JSONObject().put("functionDeclarations", fns));
        } catch (Exception e) {
            return null;
        }
    }
}

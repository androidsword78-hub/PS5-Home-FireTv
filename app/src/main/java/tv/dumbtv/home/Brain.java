package tv.dumbtv.home;

import org.json.JSONArray;
import org.json.JSONObject;

import java.text.SimpleDateFormat;
import java.util.ArrayList;
import java.util.Date;
import java.util.List;
import java.util.Locale;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * L'assistant : d'abord des commandes enregistrées (réponse instantanée, sans
 * internet), sinon Gemini, qui peut aussi déclencher des actions sur la télé.
 */
final class Brain {
    private Brain() {}

    interface Cb { void done(String reply); }

    private static final List<JSONObject> history = new ArrayList<>();
    private static final Pattern OPEN = Pattern.compile(
            "^(?:peux tu |tu peux |stp |s il te plait )?(?:ouvre|ouvrir|lance|lancer|mets|met|demarre|demarrer|va sur|allume)"
                    + "\\s+(?:moi\\s+)?(?:l |le |la |les |l'appli |l application |l app )?(.+)$");

    static final String[] SUGGESTIONS = {
            "Ouvre YouTube", "Décor suivant", "Météo de demain",
            "Recommande-moi un film", "Wi-Fi invités", "Raconte-moi une blague"
    };

    /** Asynchrone, réponse sur le fil principal. */
    static void ask(String q, Cb cb) {
        new Thread(() -> {
            String r = askSync(q);
            Hub.main.post(() -> cb.done(r));
        }).start();
    }

    /** Bloquant (à appeler hors du fil principal). */
    static String askSync(String q) {
        if (q == null || q.trim().isEmpty()) return "Je t'écoute !";
        String quick = quick(q.trim());
        if (quick != null) return quick;

        String key = Hub.prefs.getString("gemini_key", "");
        if (key.isEmpty()) {
            return "Je n'ai pas encore de clé Gemini. Ajoute-la depuis ton téléphone, onglet Réglages.";
        }
        String model = Hub.prefs.getString("gemini_model", Gemini.DEFAULT_MODEL);
        if (model.trim().isEmpty()) model = Gemini.DEFAULT_MODEL;

        List<AppStore.App> apps = AppStore.load(Hub.app, Hub.prefs);
        try {
            JSONArray contents = new JSONArray();
            synchronized (history) {
                for (JSONObject h : history) contents.put(h);
            }
            JSONObject user = msg("user", q.trim());
            contents.put(user);

            Gemini.Result r = Gemini.generate(key, model.trim(), system(apps), contents, Gemini.tools());
            if (r.error != null) return "Gemini ne répond pas : " + r.error;

            StringBuilder done = new StringBuilder();
            for (String[] call : r.calls) {
                String res = run(call[0], call[1], apps);
                if (res != null) {
                    if (done.length() > 0) done.append(' ');
                    done.append(res);
                }
            }
            String reply = clean(r.text);
            if (reply.isEmpty()) reply = done.length() > 0 ? done.toString() : "Hmm, je n'ai pas de réponse.";

            synchronized (history) {
                history.add(user);
                history.add(msg("model", reply));
                while (history.size() > 12) history.remove(0);
            }
            return reply;
        } catch (Exception e) {
            return "Oups, une erreur : " + e.getMessage();
        }
    }

    static void reset() {
        synchronized (history) { history.clear(); }
    }

    // ---------------------------------------------------------------- commandes enregistrées

    static String quick(String q) {
        String n = AppStore.norm(q.replace("'", " "));
        List<AppStore.App> apps = null;

        Matcher m = OPEN.matcher(n);
        if (m.find()) {
            String name = m.group(1).trim();
            if (name.contains("wifi") || name.contains("wi fi")) return wifi();
            if (name.startsWith("decor") || name.startsWith("fond")) return decor();
            apps = AppStore.load(Hub.app, Hub.prefs);
            AppStore.App a = AppStore.findByName(apps, name);
            if (a != null) {
                return Hub.launch(a.pkg) ? "J'ouvre " + a.label + "." : "Impossible d'ouvrir " + a.label + ".";
            }
            return null; // laisse Gemini essayer de comprendre
        }
        if (n.contains("decor") && (n.contains("suivant") || n.contains("change") || n.contains("autre") || n.equals("decor"))
                || n.contains("change le fond") || n.contains("change de fond")) {
            return decor();
        }
        if ((n.contains("wifi") || n.contains("wi fi")) && n.contains("invit")) return wifi();
        if (n.startsWith("reprend") || n.contains("reprendre la lecture") || n.equals("reprendre")) {
            return Hub.resume() ? "Je reprends là où tu en étais." : "Aucune lecture à reprendre pour l'instant.";
        }
        if (n.contains("quelle heure") || n.equals("heure")) {
            return "Il est " + new SimpleDateFormat("HH:mm", Locale.FRANCE).format(new Date()) + ".";
        }
        boolean meteo = n.contains("meteo") || n.contains("quel temps") || n.contains("temps fait") || n.contains("temps fera");
        if (meteo && n.contains("demain")) {
            if (Weather.tomorrow.isEmpty()) Weather.fetchBlocking(Hub.prefs);
            return Weather.tomorrow.isEmpty() ? "Je n'arrive pas à récupérer la météo." : Weather.tomorrow;
        }
        if (meteo && !n.contains("semaine") && !n.contains("week")) {
            if (!Weather.ok) Weather.fetchBlocking(Hub.prefs);
            return Weather.nowText(Hub.prefs);
        }
        return null;
    }

    private static String decor() { return "Nouveau décor : " + Hub.nextDecor() + "."; }

    private static String wifi() {
        Hub.showWifi();
        return Hub.prefs.getString("wifi_ssid", "").isEmpty()
                ? "Le Wi-Fi invités n'est pas encore configuré : ajoute-le depuis ton téléphone, onglet Réglages."
                : "Voici le Wi-Fi invités, scanne le QR code sur la télé.";
    }

    private static String run(String name, String app, List<AppStore.App> apps) {
        switch (name) {
            case "open_app": {
                AppStore.App a = AppStore.findByName(apps, app);
                if (a == null) return "Je ne trouve pas l'appli « " + app + " ».";
                return Hub.launch(a.pkg) ? "J'ouvre " + a.label + "." : "Impossible d'ouvrir " + a.label + ".";
            }
            case "next_decor":
                return decor();
            case "show_guest_wifi":
                return wifi();
            case "resume_playback":
                return Hub.resume() ? "Je reprends la lecture." : "Aucune lecture à reprendre.";
        }
        return null;
    }

    // ---------------------------------------------------------------- contexte

    private static String system(List<AppStore.App> apps) {
        StringBuilder names = new StringBuilder();
        int n = 0;
        for (AppStore.App a : apps) {
            if (n++ >= 60) break;
            if (names.length() > 0) names.append(", ");
            names.append(a.label);
        }
        if (!Weather.ok) Weather.fetchBlocking(Hub.prefs);
        String now = new SimpleDateFormat("EEEE d MMMM yyyy, HH:mm", Locale.FRANCE).format(new Date());
        return "Tu es l'assistant IA intégré à l'écran d'accueil de la télé (Amazon Fire TV) de l'utilisateur. "
                + "Réponds toujours en français, de façon chaleureuse et concise : 2 à 5 phrases sauf si on te demande plus. "
                + "Écris en texte simple, sans markdown, sans astérisques ni titres, car la réponse s'affiche sur une télé. "
                + "Tu peux agir sur la télé avec les fonctions fournies : ouvrir une appli, changer le décor, "
                + "afficher le Wi-Fi invités, reprendre la lecture. Utilise-les quand l'utilisateur le demande. "
                + "Il n'y a aucun appareil de maison connectée à piloter. "
                + "Date et heure : " + now + ". "
                + "Météo : " + Weather.nowText(Hub.prefs) + " " + Weather.tomorrow + " "
                + "Applis installées : " + names + ".";
    }

    private static JSONObject msg(String role, String text) throws Exception {
        return new JSONObject().put("role", role)
                .put("parts", new JSONArray().put(new JSONObject().put("text", text)));
    }

    /** Retire le markdown que l'IA glisse parfois malgré la consigne. */
    static String clean(String s) {
        if (s == null) return "";
        return s.replaceAll("\\*\\*(.+?)\\*\\*", "$1")
                .replaceAll("(?m)^#{1,6}\\s*", "")
                .replaceAll("(?m)^\\s*[*-]\\s+", "• ")
                .replace("*", "")
                .trim();
    }
}

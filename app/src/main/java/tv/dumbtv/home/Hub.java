package tv.dumbtv.home;

import android.content.Context;
import android.content.Intent;
import android.content.SharedPreferences;
import android.media.AudioManager;
import android.os.Handler;
import android.os.Looper;
import android.os.SystemClock;
import android.view.KeyEvent;

/** Point central : actions partagées entre l'écran d'accueil, l'IA et l'appli téléphone. */
final class Hub {
    private Hub() {}

    interface Listener { void onHubEvent(String event, String arg); }

    static Context app;
    static SharedPreferences prefs;
    static volatile Listener listener;
    static volatile boolean homeResumed = false;
    static final Handler main = new Handler(Looper.getMainLooper());

    static synchronized void init(Context c) {
        if (app == null) {
            app = c.getApplicationContext();
            prefs = app.getSharedPreferences("home", Context.MODE_PRIVATE);
        }
    }

    static void post(String ev, String arg) {
        main.post(() -> {
            Listener l = listener;
            if (l != null) l.onHubEvent(ev, arg);
        });
    }

    static boolean launch(String pkg) {
        Intent i = AppStore.launchIntent(app, pkg);
        if (i == null) return false;
        i.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
        try {
            app.startActivity(i);
            prefs.edit().putString("last_app", pkg).apply();
            post("last", pkg);
            return true;
        } catch (Exception e) {
            return false;
        }
    }

    static boolean resume() {
        String p = prefs.getString("last_app", null);
        return p != null && launch(p);
    }

    static void showHome() {
        try {
            app.startActivity(new Intent(app, Home.class)
                    .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_REORDER_TO_FRONT));
        } catch (Exception ignored) { }
    }

    static int decor() { return prefs.getInt("decor", 0); }

    static String nextDecor() {
        int d = (decor() + 1) % NeonBackground.NAMES.length;
        prefs.edit().putInt("decor", d).apply();
        post("decor", String.valueOf(d));
        return NeonBackground.NAMES[d];
    }

    static void showWifi() {
        if (!homeResumed) showHome();
        main.postDelayed(() -> post("wifi", null), homeResumed ? 0 : 500);
    }

    /** Touche envoyée par le téléphone. Renvoie false si elle n'a pas pu être appliquée. */
    static boolean key(String k) {
        switch (k) {
            case "home":
                showHome();
                return true;
            case "playpause":
                return media(KeyEvent.KEYCODE_MEDIA_PLAY_PAUSE);
            case "next":
                return media(KeyEvent.KEYCODE_MEDIA_NEXT);
            case "prev":
                return media(KeyEvent.KEYCODE_MEDIA_PREVIOUS);
            case "ff":
                return media(KeyEvent.KEYCODE_MEDIA_FAST_FORWARD);
            case "rew":
                return media(KeyEvent.KEYCODE_MEDIA_REWIND);
            case "volup":
            case "voldown":
                try {
                    AudioManager am = (AudioManager) app.getSystemService(Context.AUDIO_SERVICE);
                    am.adjustStreamVolume(AudioManager.STREAM_MUSIC,
                            k.equals("volup") ? AudioManager.ADJUST_RAISE : AudioManager.ADJUST_LOWER,
                            AudioManager.FLAG_SHOW_UI);
                    return true;
                } catch (Exception e) {
                    return false;
                }
            case "back":
                if (homeResumed) {
                    post("key", k);
                    return true;
                }
                return Guard.globalBack();
            default:
                // Flèches, OK, menu : uniquement sur l'écran d'accueil
                if (homeResumed) {
                    post("key", k);
                    return true;
                }
                return false;
        }
    }

    private static boolean media(int code) {
        try {
            AudioManager am = (AudioManager) app.getSystemService(Context.AUDIO_SERVICE);
            long now = SystemClock.uptimeMillis();
            am.dispatchMediaKeyEvent(new KeyEvent(now, now, KeyEvent.ACTION_DOWN, code, 0));
            am.dispatchMediaKeyEvent(new KeyEvent(now, now, KeyEvent.ACTION_UP, code, 0));
            return true;
        } catch (Exception e) {
            return false;
        }
    }
}

package tv.dumbtv.home;

import android.accessibilityservice.AccessibilityService;
import android.content.Intent;
import android.view.accessibility.AccessibilityEvent;

import java.util.Locale;

/**
 * Fire OS ne laisse pas choisir un autre écran d'accueil. Ce service voit
 * quand l'accueil Amazon passe au premier plan et relance le nôtre aussitôt.
 */
public class Guard extends AccessibilityService {
    private long lastLaunch = 0;

    @Override
    public void onAccessibilityEvent(AccessibilityEvent e) {
        if (e == null || e.getEventType() != AccessibilityEvent.TYPE_WINDOW_STATE_CHANGED) return;
        CharSequence pkg = e.getPackageName();
        if (pkg == null || !Home.AMAZON_HOME.contentEquals(pkg)) return;

        // On laisse passer les menus et fenêtres de réglages d'Amazon
        // (ex. le menu rapide obtenu en maintenant le bouton Accueil).
        CharSequence cls = e.getClassName();
        if (cls != null) {
            String c = cls.toString().toLowerCase(Locale.ROOT);
            if (c.contains("dialog") || c.contains("settings")
                    || c.contains("overlay") || c.contains("quick") || c.contains("toast")) return;
        }

        long now = System.currentTimeMillis();
        if (getSharedPreferences("home", MODE_PRIVATE).getLong("bypass_until", 0) > now) return;
        if (now - lastLaunch < 700) return;
        lastLaunch = now;

        Intent i = new Intent(this, Home.class);
        i.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_REORDER_TO_FRONT
                | Intent.FLAG_ACTIVITY_NO_ANIMATION);
        try {
            startActivity(i);
        } catch (Exception ignored) { }
    }

    @Override
    public void onInterrupt() { }
}

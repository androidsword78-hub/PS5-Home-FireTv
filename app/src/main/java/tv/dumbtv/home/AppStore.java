package tv.dumbtv.home;

import android.content.Context;
import android.content.Intent;
import android.content.SharedPreferences;
import android.content.pm.PackageManager;
import android.content.pm.ResolveInfo;
import android.content.res.Resources;
import android.graphics.drawable.Drawable;
import android.util.DisplayMetrics;

import java.text.Normalizer;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Iterator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Set;

/** Liste des applis installées, favoris, ordre et applis masquées. */
final class AppStore {
    private AppStore() {}

    static final String AMAZON_HOME = "com.amazon.tv.launcher";

    static final String[] DEFAULT_FAVS = {
            "com.netflix.ninja", "com.teamsmart.videomanager.tv", "com.amazon.firetv.youtube",
            "com.google.android.youtube.tv", "com.amazon.avod", "com.disney.disneyplus",
            "com.stremio.one", "com.spotify.tv.android", "com.plexapp.android",
            "com.canal.android.canal", "tv.twitch.android.app"
    };

    static class App {
        String pkg, label;
        Drawable icon, banner;
        int color;
    }

    static List<App> load(Context c, SharedPreferences p) {
        PackageManager pm = c.getPackageManager();
        LinkedHashMap<String, ResolveInfo> map = new LinkedHashMap<>();
        for (String cat : new String[]{Intent.CATEGORY_LEANBACK_LAUNCHER, Intent.CATEGORY_LAUNCHER}) {
            List<ResolveInfo> found;
            try {
                found = pm.queryIntentActivities(new Intent(Intent.ACTION_MAIN).addCategory(cat), 0);
            } catch (Exception e) {
                continue;
            }
            for (ResolveInfo ri : found) {
                String pk = ri.activityInfo.packageName;
                if (pk.equals(c.getPackageName()) || pk.equals(AMAZON_HOME)) continue;
                if (!map.containsKey(pk)) map.put(pk, ri);
            }
        }
        Set<String> hidden = p.getStringSet("hidden", Collections.emptySet());
        List<App> list = new ArrayList<>();
        for (ResolveInfo ri : map.values()) {
            String pk = ri.activityInfo.packageName;
            if (hidden.contains(pk)) continue;
            App a = new App();
            a.pkg = pk;
            a.label = String.valueOf(ri.loadLabel(pm));
            a.icon = hiResIcon(pm, ri);
            Drawable bn = null;
            try { bn = ri.activityInfo.loadBanner(pm); } catch (Exception ignored) { }
            if (bn == null) {
                try { bn = ri.activityInfo.applicationInfo.loadBanner(pm); } catch (Exception ignored) { }
            }
            a.banner = bn;
            a.color = Palette.dominant(bn != null ? bn : a.icon);
            list.add(a);
        }
        Collections.sort(list, (x, y) -> x.label.compareToIgnoreCase(y.label));

        List<App> ordered = new ArrayList<>();
        for (String pk : p.getString("order", "").split(",")) {
            if (pk.isEmpty()) continue;
            for (Iterator<App> it = list.iterator(); it.hasNext(); ) {
                App a = it.next();
                if (a.pkg.equals(pk)) { ordered.add(a); it.remove(); break; }
            }
        }
        ordered.addAll(list);
        return ordered;
    }

    /** Paquets des favoris, dans l'ordre, limités aux applis installées. */
    static List<String> favorites(SharedPreferences p, List<App> all) {
        List<String> out = new ArrayList<>();
        String saved = p.getString("favs", null);
        if (saved != null) {
            for (String pk : saved.split(",")) if (!pk.isEmpty() && find(all, pk) != null) out.add(pk);
            return out;
        }
        for (String pk : DEFAULT_FAVS) if (find(all, pk) != null && !out.contains(pk)) out.add(pk);
        for (App a : all) {
            if (out.size() >= 6) break;
            if (!out.contains(a.pkg)) out.add(a.pkg);
        }
        return out;
    }

    static void saveFavorites(SharedPreferences p, List<String> favs) {
        p.edit().putString("favs", android.text.TextUtils.join(",", favs)).apply();
    }

    static App find(List<App> all, String pkg) {
        if (pkg == null) return null;
        for (App a : all) if (a.pkg.equals(pkg)) return a;
        return null;
    }

    /** Cherche une appli par son nom (« youtube », « netflix »…). */
    static App findByName(List<App> all, String name) {
        String n = norm(name);
        if (n.isEmpty()) return null;
        for (App a : all) if (norm(a.label).equals(n)) return a;
        for (App a : all) if (norm(a.label).startsWith(n)) return a;
        for (App a : all) if (norm(a.label).contains(n)) return a;
        for (App a : all) {
            String l = norm(a.label);
            if (!l.isEmpty() && n.contains(l)) return a;
        }
        if (n.contains("youtube")) {
            for (App a : all) if (norm(a.label).contains("smarttube")) return a;
        }
        return null;
    }

    static String norm(String s) {
        if (s == null) return "";
        String t = Normalizer.normalize(s, Normalizer.Form.NFD).replaceAll("\\p{M}", "");
        return t.toLowerCase(Locale.ROOT).replaceAll("[^a-z0-9+ ]", " ").replaceAll("\\s+", " ").trim();
    }

    static Intent launchIntent(Context c, String pkg) {
        PackageManager pm = c.getPackageManager();
        Intent i = pm.getLeanbackLaunchIntentForPackage(pkg);
        if (i == null) i = pm.getLaunchIntentForPackage(pkg);
        return i;
    }

    static Drawable hiResIcon(PackageManager pm, ResolveInfo ri) {
        try {
            int res = ri.activityInfo.getIconResource();
            if (res != 0) {
                Resources r = pm.getResourcesForApplication(ri.activityInfo.applicationInfo);
                Drawable dr = r.getDrawableForDensity(res, DisplayMetrics.DENSITY_XXXHIGH, null);
                if (dr != null) return dr;
            }
        } catch (Exception ignored) { }
        return ri.loadIcon(pm);
    }
}

package tv.dumbtv.home;

import android.animation.ObjectAnimator;
import android.app.Activity;
import android.app.AlertDialog;
import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;
import android.content.IntentFilter;
import android.content.SharedPreferences;
import android.content.pm.PackageManager;
import android.content.pm.ResolveInfo;
import android.content.res.Resources;
import android.graphics.Bitmap;
import android.graphics.Color;
import android.graphics.Typeface;
import android.graphics.drawable.Drawable;
import android.net.Uri;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.provider.Settings;
import android.text.InputType;
import android.util.DisplayMetrics;
import android.util.TypedValue;
import android.view.Gravity;
import android.view.KeyEvent;
import android.view.View;
import android.view.animation.DecelerateInterpolator;
import android.view.animation.Interpolator;
import android.widget.EditText;
import android.widget.FrameLayout;
import android.widget.LinearLayout;
import android.widget.TextView;
import android.widget.Toast;

import java.text.SimpleDateFormat;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Date;
import java.util.HashSet;
import java.util.Iterator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Set;

/** Écran d'accueil façon PS5 : une ligne d'applis, fond flou animé, heure et météo. */
public class Home extends Activity {
    static final String AMAZON_HOME = "com.amazon.tv.launcher";
    static final String SPECIAL_SETTINGS = "#settings";
    static final String SPECIAL_HOME = "#home";
    static final float SMALL = 0.68f;
    static final long WEATHER_EVERY = 30 * 60 * 1000L;
    static final Interpolator EASE = new DecelerateInterpolator(2.5f);

    static class AppEntry {
        String pkg, label;
        Drawable icon, banner;
        int color;
        Bitmap blur;
    }

    private final Handler h = new Handler(Looper.getMainLooper());
    private SharedPreferences prefs;
    private float density;

    private FrameLayout root, row;
    private BackgroundView bg;
    private LinearLayout topBar;
    private TextView section, title, hint, clock, date, weather;

    private final List<AppEntry> apps = new ArrayList<>();
    private final List<TileView> tiles = new ArrayList<>();
    private int sel = 0;
    private boolean introDone = false;
    private boolean longPressed = false;
    private boolean launched = false;
    private float tileS, margin, rowTop, x0;

    private Weather weatherSvc;
    private long lastWeather = 0;

    private int dp(float v) { return Math.round(v * density); }

    // ------------------------------------------------------------------ cycle de vie

    @Override
    protected void onCreate(Bundle b) {
        super.onCreate(b);
        density = getResources().getDisplayMetrics().density;
        prefs = getSharedPreferences("home", MODE_PRIVATE);
        weatherSvc = new Weather(prefs);
        buildUi();

        IntentFilter f = new IntentFilter();
        f.addAction(Intent.ACTION_PACKAGE_ADDED);
        f.addAction(Intent.ACTION_PACKAGE_REMOVED);
        f.addAction(Intent.ACTION_PACKAGE_CHANGED);
        f.addDataScheme("package");
        registerReceiver(pkgReceiver, f);

        loadApps();
        rebuildTiles();
    }

    @Override
    protected void onResume() {
        super.onResume();
        hideSystemUi();
        IntentFilter f = new IntentFilter();
        f.addAction(Intent.ACTION_TIME_TICK);
        f.addAction(Intent.ACTION_TIME_CHANGED);
        f.addAction(Intent.ACTION_TIMEZONE_CHANGED);
        registerReceiver(tick, f);
        updateClock();
        bg.setRunning(true);
        if (launched) { // remet la tuile à sa taille après un lancement
            launched = false;
            layoutTiles(false);
        }
        if (System.currentTimeMillis() - lastWeather > WEATHER_EVERY) refreshWeather();
        h.removeCallbacks(weatherLoop);
        h.postDelayed(weatherLoop, WEATHER_EVERY);
    }

    @Override
    protected void onPause() {
        super.onPause();
        try { unregisterReceiver(tick); } catch (Exception ignored) { }
        bg.setRunning(false);
        h.removeCallbacks(weatherLoop);
    }

    @Override
    protected void onDestroy() {
        super.onDestroy();
        try { unregisterReceiver(pkgReceiver); } catch (Exception ignored) { }
        h.removeCallbacksAndMessages(null);
    }

    @Override
    public void onWindowFocusChanged(boolean hasFocus) {
        super.onWindowFocusChanged(hasFocus);
        if (hasFocus) hideSystemUi();
    }

    private void hideSystemUi() {
        getWindow().getDecorView().setSystemUiVisibility(
                View.SYSTEM_UI_FLAG_FULLSCREEN | View.SYSTEM_UI_FLAG_HIDE_NAVIGATION
                        | View.SYSTEM_UI_FLAG_IMMERSIVE_STICKY | View.SYSTEM_UI_FLAG_LAYOUT_FULLSCREEN
                        | View.SYSTEM_UI_FLAG_LAYOUT_HIDE_NAVIGATION | View.SYSTEM_UI_FLAG_LAYOUT_STABLE);
    }

    // ------------------------------------------------------------------ interface

    private TextView text(float sp, int color, String family, int style) {
        TextView t = new TextView(this);
        t.setTextSize(TypedValue.COMPLEX_UNIT_SP, sp);
        t.setTextColor(color);
        t.setTypeface(Typeface.create(family, style));
        t.setShadowLayer(dp(8), 0, dp(2), 0xAA000000);
        t.setSingleLine(true);
        t.setIncludeFontPadding(false);
        return t;
    }

    private void buildUi() {
        tileS = dp(136);
        margin = dp(16);
        rowTop = dp(112);
        x0 = dp(64);

        root = new FrameLayout(this);
        root.setClipChildren(false);
        root.setBackgroundColor(Color.BLACK);

        bg = new BackgroundView(this);
        root.addView(bg, new FrameLayout.LayoutParams(-1, -1));

        // En haut à gauche : la "section", comme "Jeux / Multimédia" sur PS5
        section = text(20, Color.WHITE, "sans-serif-medium", Typeface.NORMAL);
        section.setText("Applications");
        section.setLetterSpacing(0.04f);
        FrameLayout.LayoutParams sp = new FrameLayout.LayoutParams(-2, -2, Gravity.TOP | Gravity.START);
        sp.setMargins(Math.round(x0), dp(40), 0, 0);
        root.addView(section, sp);

        // En haut à droite : météo | heure, et la date dessous
        topBar = new LinearLayout(this);
        topBar.setOrientation(LinearLayout.VERTICAL);
        topBar.setGravity(Gravity.END);
        LinearLayout line = new LinearLayout(this);
        line.setOrientation(LinearLayout.HORIZONTAL);
        line.setGravity(Gravity.CENTER_VERTICAL);
        weather = text(17, 0xF2FFFFFF, "sans-serif", Typeface.NORMAL);
        weather.setText("");
        TextView sep = text(17, 0x66FFFFFF, "sans-serif-light", Typeface.NORMAL);
        sep.setText("   |   ");
        clock = text(28, Color.WHITE, "sans-serif-light", Typeface.NORMAL);
        line.addView(weather);
        line.addView(sep);
        line.addView(clock);
        date = text(13, 0xB3FFFFFF, "sans-serif", Typeface.NORMAL);
        topBar.addView(line);
        LinearLayout.LayoutParams dlp = new LinearLayout.LayoutParams(-2, -2);
        dlp.topMargin = dp(6);
        topBar.addView(date, dlp);
        FrameLayout.LayoutParams tp = new FrameLayout.LayoutParams(-2, -2, Gravity.TOP | Gravity.END);
        tp.setMargins(0, dp(34), dp(56), 0);
        root.addView(topBar, tp);

        // La ligne d'applis
        row = new FrameLayout(this);
        row.setClipChildren(false);
        row.setClipToPadding(false);
        FrameLayout.LayoutParams rp = new FrameLayout.LayoutParams(-1, Math.round(tileS + 2 * margin), Gravity.TOP);
        rp.topMargin = Math.round(rowTop - margin);
        root.addView(row, rp);

        // Nom de l'appli sélectionnée
        title = text(32, Color.WHITE, "sans-serif-medium", Typeface.NORMAL);
        FrameLayout.LayoutParams tlp = new FrameLayout.LayoutParams(-2, -2, Gravity.TOP | Gravity.START);
        tlp.setMargins(Math.round(x0), Math.round(rowTop + tileS + dp(28)), dp(64), 0);
        root.addView(title, tlp);

        hint = text(14, 0x99FFFFFF, "sans-serif", Typeface.NORMAL);
        hint.setText("OK  Ouvrir        ☰  Options");
        FrameLayout.LayoutParams hlp = new FrameLayout.LayoutParams(-2, -2, Gravity.TOP | Gravity.START);
        hlp.setMargins(Math.round(x0), Math.round(rowTop + tileS + dp(76)), 0, 0);
        root.addView(hint, hlp);

        setContentView(root);
    }

    // ------------------------------------------------------------------ applis

    private void loadApps() {
        PackageManager pm = getPackageManager();
        LinkedHashMap<String, ResolveInfo> map = new LinkedHashMap<>();
        for (String cat : new String[]{Intent.CATEGORY_LEANBACK_LAUNCHER, Intent.CATEGORY_LAUNCHER}) {
            Intent i = new Intent(Intent.ACTION_MAIN).addCategory(cat);
            List<ResolveInfo> found;
            try { found = pm.queryIntentActivities(i, 0); } catch (Exception e) { continue; }
            for (ResolveInfo ri : found) {
                String p = ri.activityInfo.packageName;
                if (p.equals(getPackageName()) || p.equals(AMAZON_HOME)) continue;
                if (!map.containsKey(p)) map.put(p, ri);
            }
        }

        Set<String> hidden = prefs.getStringSet("hidden", Collections.emptySet());
        List<AppEntry> list = new ArrayList<>();
        for (ResolveInfo ri : map.values()) {
            String p = ri.activityInfo.packageName;
            if (hidden.contains(p)) continue;
            AppEntry e = new AppEntry();
            e.pkg = p;
            e.label = String.valueOf(ri.loadLabel(pm));
            e.icon = hiResIcon(pm, ri);
            Drawable bn = null;
            try { bn = ri.activityInfo.loadBanner(pm); } catch (Exception ignored) { }
            if (bn == null) {
                try { bn = ri.activityInfo.applicationInfo.loadBanner(pm); } catch (Exception ignored) { }
            }
            e.banner = bn;
            e.color = Palette.dominant(bn != null ? bn : e.icon);
            list.add(e);
        }
        Collections.sort(list, (a, c) -> a.label.compareToIgnoreCase(c.label));

        // Ordre choisi par l'utilisateur, puis le reste par ordre alphabétique
        List<AppEntry> ordered = new ArrayList<>();
        for (String p : prefs.getString("order", "").split(",")) {
            if (p.isEmpty()) continue;
            for (Iterator<AppEntry> it = list.iterator(); it.hasNext(); ) {
                AppEntry e = it.next();
                if (e.pkg.equals(p)) { ordered.add(e); it.remove(); break; }
            }
        }
        ordered.addAll(list);

        Drawable set;
        try { set = pm.getApplicationIcon("com.amazon.tv.settings.v2"); }
        catch (Exception e) { set = getDrawable(android.R.drawable.ic_menu_preferences); }
        ordered.add(special(SPECIAL_SETTINGS, "Paramètres", set, 0xFF34465C));
        ordered.add(special(SPECIAL_HOME, "Réglages de l'accueil",
                getDrawable(android.R.drawable.ic_menu_manage), 0xFF22346B));

        apps.clear();
        apps.addAll(ordered);
        if (sel >= apps.size()) sel = Math.max(0, apps.size() - 1);
    }

    private AppEntry special(String id, String label, Drawable icon, int color) {
        AppEntry e = new AppEntry();
        e.pkg = id;
        e.label = label;
        e.icon = icon;
        e.color = color;
        return e;
    }

    private Drawable hiResIcon(PackageManager pm, ResolveInfo ri) {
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

    private AppEntry cur() {
        return (sel >= 0 && sel < apps.size()) ? apps.get(sel) : null;
    }

    private int userAppCount() {
        int n = 0;
        for (AppEntry e : apps) if (!e.pkg.startsWith("#")) n++;
        return n;
    }

    private void reload() {
        AppEntry c = cur();
        String keep = c != null ? c.pkg : null;
        loadApps();
        if (keep != null) {
            for (int i = 0; i < apps.size(); i++) if (apps.get(i).pkg.equals(keep)) { sel = i; break; }
        }
        rebuildTiles();
    }

    private final Runnable reloadR = this::reload;

    private final BroadcastReceiver pkgReceiver = new BroadcastReceiver() {
        @Override public void onReceive(Context c, Intent i) {
            h.removeCallbacks(reloadR);
            h.postDelayed(reloadR, 700);
        }
    };

    // ------------------------------------------------------------------ tuiles & animations

    private void rebuildTiles() {
        row.removeAllViews();
        tiles.clear();
        int full = Math.round(tileS + 2 * margin);
        for (AppEntry e : apps) {
            TileView t = new TileView(this, e, tileS, margin);
            t.setPivotX(margin);
            t.setPivotY(margin);
            row.addView(t, new FrameLayout.LayoutParams(full, full, Gravity.TOP | Gravity.START));
            tiles.add(t);
        }
        layoutTiles(false);
        if (!introDone) {
            introDone = true;
            intro();
        }
        onSelectionChanged(false);
    }

    /** Place les tuiles : la sélectionnée en grand à gauche, les suivantes en petit à droite. */
    private void layoutTiles(boolean anim) {
        float small = tileS * SMALL, gap = dp(14);
        float yOff = (tileS - small) / 2f;
        for (int i = 0; i < tiles.size(); i++) {
            TileView t = tiles.get(i);
            float x, y, s, a;
            if (i == sel) {
                x = x0; y = 0; s = 1f; a = 1f;
            } else if (i < sel) {
                x = x0 - (sel - i) * (small + gap) - dp(28); y = yOff; s = SMALL; a = 0f;
            } else {
                x = x0 + tileS + gap * 1.8f + (i - sel - 1) * (small + gap); y = yOff; s = SMALL;
                a = (i - sel) > 10 ? 0f : 1f;
            }
            float tx = x - margin;
            t.setSelectedTile(i == sel);
            if (anim) {
                t.animate().translationX(tx).translationY(y).scaleX(s).scaleY(s).alpha(a)
                        .setStartDelay(0).setDuration(340).setInterpolator(EASE).start();
            } else {
                t.animate().cancel();
                t.setTranslationX(tx);
                t.setTranslationY(y);
                t.setScaleX(s);
                t.setScaleY(s);
                t.setAlpha(a);
            }
        }
    }

    /** Arrivée en cascade des tuiles au démarrage. */
    private void intro() {
        for (int i = 0; i < tiles.size(); i++) {
            TileView t = tiles.get(i);
            float a = t.getAlpha(), tx = t.getTranslationX();
            t.setAlpha(0f);
            t.setTranslationX(tx + dp(260));
            t.animate().alpha(a).translationX(tx).setStartDelay(150 + Math.min(i, 10) * 60L)
                    .setDuration(800).setInterpolator(new DecelerateInterpolator(3f)).start();
        }
        for (View v : new View[]{section, topBar}) {
            v.setAlpha(0f);
            v.setTranslationY(-dp(20));
            v.animate().alpha(1f).translationY(0).setStartDelay(100).setDuration(700).setInterpolator(EASE).start();
        }
        hint.setAlpha(0f);
        hint.animate().alpha(1f).setStartDelay(700).setDuration(600).start();
    }

    private final Runnable bgUpdate = () -> {
        AppEntry e = cur();
        if (e == null) return;
        if (e.blur == null) e.blur = Palette.blur(e.banner != null ? e.banner : e.icon, e.color, e.banner != null);
        bg.setTarget(e.blur, e.color);
    };

    private void onSelectionChanged(boolean anim) {
        AppEntry e = cur();
        if (e == null) return;
        title.setText(e.label);
        if (anim) {
            title.animate().cancel();
            title.setAlpha(0f);
            title.setTranslationX(-dp(16));
            title.animate().alpha(1f).translationX(0).setStartDelay(70).setDuration(320).setInterpolator(EASE).start();
        }
        h.removeCallbacks(bgUpdate);
        h.postDelayed(bgUpdate, anim ? 150 : 0);
    }

    private void move(int dir) {
        int n = sel + dir;
        if (n < 0 || n >= apps.size()) {
            bump(dir);
            return;
        }
        sel = n;
        layoutTiles(true);
        onSelectionChanged(true);
    }

    /** Petit rebond quand on est au bout de la ligne. */
    private void bump(int dir) {
        if (sel < 0 || sel >= tiles.size()) return;
        TileView t = tiles.get(sel);
        float base = x0 - margin;
        ObjectAnimator o = ObjectAnimator.ofFloat(t, "translationX", base, base + dir * dp(14), base);
        o.setDuration(260);
        o.setInterpolator(new DecelerateInterpolator());
        o.start();
    }

    // ------------------------------------------------------------------ touches

    @Override
    public boolean onKeyDown(int k, KeyEvent ev) {
        switch (k) {
            case KeyEvent.KEYCODE_DPAD_RIGHT:
                move(1);
                return true;
            case KeyEvent.KEYCODE_DPAD_LEFT:
                move(-1);
                return true;
            case KeyEvent.KEYCODE_DPAD_CENTER:
            case KeyEvent.KEYCODE_ENTER:
            case KeyEvent.KEYCODE_NUMPAD_ENTER:
            case KeyEvent.KEYCODE_BUTTON_A:
                if (ev.getRepeatCount() == 0) {
                    longPressed = false;
                    ev.startTracking();
                }
                return true;
            case KeyEvent.KEYCODE_MENU:
                options();
                return true;
            case KeyEvent.KEYCODE_BACK:
            case KeyEvent.KEYCODE_DPAD_UP:
            case KeyEvent.KEYCODE_DPAD_DOWN:
                return true;
        }
        return super.onKeyDown(k, ev);
    }

    @Override
    public boolean onKeyLongPress(int k, KeyEvent ev) {
        if (isOk(k)) {
            longPressed = true;
            options();
            return true;
        }
        return super.onKeyLongPress(k, ev);
    }

    @Override
    public boolean onKeyUp(int k, KeyEvent ev) {
        if (isOk(k)) {
            if (!ev.isCanceled() && !longPressed) launch();
            longPressed = false;
            return true;
        }
        if (k == KeyEvent.KEYCODE_BACK) return true;
        return super.onKeyUp(k, ev);
    }

    private static boolean isOk(int k) {
        return k == KeyEvent.KEYCODE_DPAD_CENTER || k == KeyEvent.KEYCODE_ENTER
                || k == KeyEvent.KEYCODE_NUMPAD_ENTER || k == KeyEvent.KEYCODE_BUTTON_A;
    }

    @Override
    public void onBackPressed() { /* on est l'accueil : rien à faire */ }

    // ------------------------------------------------------------------ actions

    private void launch() {
        AppEntry e = cur();
        if (e == null) return;
        if (SPECIAL_HOME.equals(e.pkg)) {
            homeSettings();
            return;
        }
        Intent i;
        if (SPECIAL_SETTINGS.equals(e.pkg)) {
            i = new Intent(Settings.ACTION_SETTINGS);
        } else {
            PackageManager pm = getPackageManager();
            i = pm.getLeanbackLaunchIntentForPackage(e.pkg);
            if (i == null) i = pm.getLaunchIntentForPackage(e.pkg);
        }
        if (i == null) {
            toast("Impossible d'ouvrir " + e.label);
            return;
        }
        i.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
        final Intent fi = i;
        launched = true;
        final TileView t = tiles.get(sel);
        t.pressFlash();
        t.animate().scaleX(1.1f).scaleY(1.1f).setStartDelay(0).setDuration(180)
                .setInterpolator(new DecelerateInterpolator())
                .withEndAction(() -> {
                    try {
                        startActivity(fi);
                        overridePendingTransition(android.R.anim.fade_in, android.R.anim.fade_out);
                    } catch (Exception ex) {
                        toast("Impossible d'ouvrir " + e.label);
                        layoutTiles(true);
                    }
                }).start();
    }

    private void options() {
        AppEntry e = cur();
        if (e == null) return;
        if (e.pkg.startsWith("#")) {
            if (SPECIAL_HOME.equals(e.pkg)) homeSettings();
            return;
        }
        String[] items = {
                "Déplacer vers la gauche",
                "Déplacer vers la droite",
                "Masquer cette application",
                "Infos de l'application"
        };
        new AlertDialog.Builder(this, android.R.style.Theme_DeviceDefault_Dialog_Alert)
                .setTitle(e.label)
                .setItems(items, (dlg, w) -> {
                    if (w == 0) reorder(-1);
                    else if (w == 1) reorder(1);
                    else if (w == 2) hide(e);
                    else appInfo(e);
                })
                .show();
    }

    private void reorder(int dir) {
        int n = sel + dir;
        if (n < 0 || n >= userAppCount()) return;
        Collections.swap(apps, sel, n);
        Collections.swap(tiles, sel, n);
        sel = n;
        saveOrder();
        layoutTiles(true);
    }

    private void saveOrder() {
        StringBuilder sb = new StringBuilder();
        for (AppEntry e : apps) {
            if (e.pkg.startsWith("#")) continue;
            if (sb.length() > 0) sb.append(',');
            sb.append(e.pkg);
        }
        prefs.edit().putString("order", sb.toString()).apply();
    }

    private void hide(AppEntry e) {
        Set<String> hidden = new HashSet<>(prefs.getStringSet("hidden", Collections.emptySet()));
        hidden.add(e.pkg);
        prefs.edit().putStringSet("hidden", hidden).apply();
        toast(e.label + " masquée (Réglages de l'accueil pour la réafficher)");
        loadApps();
        rebuildTiles();
    }

    private void appInfo(AppEntry e) {
        try {
            startActivity(new Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.parse("package:" + e.pkg))
                    .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK));
        } catch (Exception ex) {
            toast("Écran indisponible sur cet appareil");
        }
    }

    private void homeSettings() {
        int hiddenCount = prefs.getStringSet("hidden", Collections.emptySet()).size();
        String[] items = {
                "Ville pour la météo : " + weatherSvc.city(),
                "Réafficher les applications masquées (" + hiddenCount + ")",
                "Remettre l'ordre alphabétique",
                "Ouvrir l'accueil Amazon"
        };
        new AlertDialog.Builder(this, android.R.style.Theme_DeviceDefault_Dialog_Alert)
                .setTitle("Réglages de l'accueil")
                .setItems(items, (dlg, w) -> {
                    if (w == 0) askCity();
                    else if (w == 1) { prefs.edit().remove("hidden").apply(); reload(); }
                    else if (w == 2) { prefs.edit().remove("order").apply(); reload(); }
                    else openAmazon();
                })
                .show();
    }

    private void askCity() {
        final EditText et = new EditText(this);
        et.setSingleLine(true);
        et.setInputType(InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_FLAG_CAP_WORDS);
        et.setText(weatherSvc.city());
        et.setSelectAllOnFocus(true);
        FrameLayout box = new FrameLayout(this);
        box.setPadding(dp(20), dp(8), dp(20), 0);
        box.addView(et);
        new AlertDialog.Builder(this, android.R.style.Theme_DeviceDefault_Dialog_Alert)
                .setTitle("Ville pour la météo")
                .setView(box)
                .setPositiveButton("OK", (dlg, w) -> {
                    String name = et.getText().toString();
                    if (name.trim().isEmpty()) return;
                    weatherSvc.setCity(name, found -> runOnUiThread(() -> {
                        if (found == null) toast("Ville introuvable : " + name);
                        else { toast("Météo : " + found); refreshWeather(); }
                    }));
                })
                .setNegativeButton("Annuler", null)
                .show();
    }

    private void openAmazon() {
        prefs.edit().putLong("bypass_until", System.currentTimeMillis() + 120_000L).apply();
        try {
            startActivity(new Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_HOME)
                    .setPackage(AMAZON_HOME).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK));
        } catch (Exception ex) {
            Intent i = getPackageManager().getLaunchIntentForPackage(AMAZON_HOME);
            if (i != null) startActivity(i.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK));
            else toast("Accueil Amazon introuvable");
        }
    }

    // ------------------------------------------------------------------ heure & météo

    private final BroadcastReceiver tick = new BroadcastReceiver() {
        @Override public void onReceive(Context c, Intent i) { updateClock(); }
    };

    private void updateClock() {
        Date now = new Date();
        clock.setText(new SimpleDateFormat("HH:mm", Locale.FRANCE).format(now));
        String ds = new SimpleDateFormat("EEEE d MMMM", Locale.FRANCE).format(now);
        date.setText(Character.toUpperCase(ds.charAt(0)) + ds.substring(1));
    }

    private final Runnable weatherLoop = new Runnable() {
        @Override public void run() {
            refreshWeather();
            h.postDelayed(this, WEATHER_EVERY);
        }
    };

    private void refreshWeather() {
        weatherSvc.fetch(txt -> runOnUiThread(() -> {
            if (txt != null) {
                lastWeather = System.currentTimeMillis();
                weather.setText(txt);
            }
        }));
    }

    private void toast(String s) {
        Toast.makeText(this, s, Toast.LENGTH_LONG).show();
    }
}

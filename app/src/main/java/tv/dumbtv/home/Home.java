package tv.dumbtv.home;

import android.app.Activity;
import android.app.AlertDialog;
import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;
import android.content.IntentFilter;
import android.content.SharedPreferences;
import android.graphics.Bitmap;
import android.graphics.Color;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.net.Uri;
import android.os.Bundle;
import android.provider.Settings;
import android.text.InputType;
import android.util.TypedValue;
import android.view.Gravity;
import android.view.KeyEvent;
import android.view.View;
import android.view.animation.DecelerateInterpolator;
import android.view.animation.Interpolator;
import android.widget.EditText;
import android.widget.FrameLayout;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.TextView;
import android.widget.Toast;

import java.text.SimpleDateFormat;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Date;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;

/**
 * Écran d'accueil « Neon Home » : fond néon animé, horloge, météo,
 * une ligne de raccourcis (Assistant IA…), les favoris et toutes les applis.
 */
public class Home extends Activity implements Hub.Listener {
    static final Interpolator EASE = new DecelerateInterpolator(2.4f);
    static final long WEATHER_EVERY = 30 * 60 * 1000L;

    static class Row {
        FrameLayout frame;
        LinearLayout strip;
        final List<Card> cards = new ArrayList<>();
        float[] xs = new float[0], ws = new float[0];
        int focus = 0;
        float scroll = 0;
    }

    private SharedPreferences prefs;
    private float density;
    private int screenW;
    private float X0, M, GAP;

    private FrameLayout root;
    private NeonBackground bg;
    private TextView clock, date, focusTitle, focusSub, pill, wIcon, wTemp, wDesc;
    private View weatherCard;
    private final Row[] rows = {new Row(), new Row(), new Row()};
    private int curRow = 1;
    private boolean introDone = false, longPressed = false, launched = false;

    private List<AppStore.App> apps = new ArrayList<>();
    private List<String> favs = new ArrayList<>();
    private AssistantPanel assistant;
    private FrameLayout info;

    private int dp(float v) { return Math.round(v * density); }

    // ------------------------------------------------------------------ cycle de vie

    @Override
    protected void onCreate(Bundle b) {
        super.onCreate(b);
        Hub.init(this);
        Remote.start(this);
        prefs = Hub.prefs;
        density = getResources().getDisplayMetrics().density;
        screenW = getResources().getDisplayMetrics().widthPixels;
        X0 = dp(56);
        M = dp(10);
        GAP = dp(12);
        buildUi();

        IntentFilter f = new IntentFilter();
        f.addAction(Intent.ACTION_PACKAGE_ADDED);
        f.addAction(Intent.ACTION_PACKAGE_REMOVED);
        f.addAction(Intent.ACTION_PACKAGE_CHANGED);
        f.addDataScheme("package");
        registerReceiver(pkgReceiver, f);

        loadApps();
        buildRows(false);
        if (rows[curRow].cards.isEmpty()) curRow = 0;
        setFocus(curRow, rows[curRow].focus, false);
    }

    @Override
    protected void onResume() {
        super.onResume();
        Hub.listener = this;
        Hub.homeResumed = true;
        hideSystemUi();
        IntentFilter f = new IntentFilter();
        f.addAction(Intent.ACTION_TIME_TICK);
        f.addAction(Intent.ACTION_TIME_CHANGED);
        f.addAction(Intent.ACTION_TIMEZONE_CHANGED);
        registerReceiver(tick, f);
        updateClock();
        bg.setRunning(true);
        if (bg.getDecor() != Hub.decor()) bg.setDecor(Hub.decor(), false);
        updateResumeCard();
        if (launched) {
            launched = false;
            for (Row r : rows) for (Card c : r.cards) c.setFocusedCard(c.isFocusedCard(), false);
        }
        if (System.currentTimeMillis() - Weather.lastFetch > WEATHER_EVERY) {
            Weather.fetch(prefs, ok -> updateWeather());
        } else {
            updateWeather();
        }
        Hub.main.removeCallbacks(weatherLoop);
        Hub.main.postDelayed(weatherLoop, WEATHER_EVERY);
    }

    @Override
    protected void onPause() {
        super.onPause();
        Hub.homeResumed = false;
        try { unregisterReceiver(tick); } catch (Exception ignored) { }
        bg.setRunning(false);
        Hub.main.removeCallbacks(weatherLoop);
    }

    @Override
    protected void onDestroy() {
        super.onDestroy();
        if (Hub.listener == this) Hub.listener = null;
        try { unregisterReceiver(pkgReceiver); } catch (Exception ignored) { }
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

    private final Runnable weatherLoop = new Runnable() {
        @Override public void run() {
            Weather.fetch(prefs, ok -> updateWeather());
            Hub.main.postDelayed(this, WEATHER_EVERY);
        }
    };

    private final BroadcastReceiver tick = new BroadcastReceiver() {
        @Override public void onReceive(Context c, Intent i) { updateClock(); }
    };

    private final Runnable reloadR = this::reload;

    private final BroadcastReceiver pkgReceiver = new BroadcastReceiver() {
        @Override public void onReceive(Context c, Intent i) {
            Hub.main.removeCallbacks(reloadR);
            Hub.main.postDelayed(reloadR, 700);
        }
    };

    // ------------------------------------------------------------------ interface

    private TextView text(float sp, int color, String family) {
        TextView t = new TextView(this);
        t.setTextSize(TypedValue.COMPLEX_UNIT_SP, sp);
        t.setTextColor(color);
        t.setTypeface(Typeface.create(family, Typeface.NORMAL));
        t.setShadowLayer(dp(10), 0, dp(2), 0xB3000000);
        t.setIncludeFontPadding(false);
        t.setSingleLine(true);
        return t;
    }

    private FrameLayout.LayoutParams at(int gravity, float left, float top, float right) {
        FrameLayout.LayoutParams lp = new FrameLayout.LayoutParams(-2, -2, gravity);
        lp.setMargins(Math.round(left), Math.round(top), Math.round(right), 0);
        return lp;
    }

    private GradientDrawable glass(float radius) {
        GradientDrawable g = new GradientDrawable(GradientDrawable.Orientation.TOP_BOTTOM,
                new int[]{0x33FFFFFF, 0x14FFFFFF});
        g.setCornerRadius(radius);
        g.setStroke(dp(1), 0x33FFFFFF);
        return g;
    }

    private void buildUi() {
        root = new FrameLayout(this);
        root.setClipChildren(false);
        root.setBackgroundColor(Color.BLACK);

        bg = new NeonBackground(this);
        bg.setDecor(Hub.decor(), false);
        root.addView(bg, new FrameLayout.LayoutParams(-1, -1));

        // Horloge et date
        clock = text(56, Color.WHITE, "sans-serif-light");
        clock.setLetterSpacing(0.02f);
        root.addView(clock, at(Gravity.TOP | Gravity.START, X0 - dp(3), dp(26), 0));
        date = text(13, 0xCCFFFFFF, "sans-serif-medium");
        date.setLetterSpacing(0.18f);
        root.addView(date, at(Gravity.TOP | Gravity.START, X0, dp(98), 0));

        // Météo
        TextView brand = text(10, 0x99FFFFFF, "sans-serif-medium");
        brand.setText("✦  NEON · IA");
        brand.setLetterSpacing(0.25f);
        root.addView(brand, at(Gravity.TOP | Gravity.END, 0, dp(30), dp(58)));
        LinearLayout wc = new LinearLayout(this);
        wc.setOrientation(LinearLayout.HORIZONTAL);
        wc.setGravity(Gravity.CENTER_VERTICAL);
        wc.setPadding(dp(14), dp(8), dp(16), dp(8));
        wc.setBackground(glass(dp(16)));
        wIcon = text(24, Color.WHITE, "sans-serif");
        wTemp = text(24, Color.WHITE, "sans-serif-light");
        wDesc = text(10, 0xCCFFFFFF, "sans-serif-medium");
        wDesc.setLetterSpacing(0.15f);
        wc.addView(wIcon);
        LinearLayout wt = new LinearLayout(this);
        wt.setOrientation(LinearLayout.VERTICAL);
        wt.setPadding(dp(10), 0, 0, 0);
        wt.addView(wTemp);
        LinearLayout.LayoutParams dlp = new LinearLayout.LayoutParams(-2, -2);
        dlp.topMargin = dp(3);
        wt.addView(wDesc, dlp);
        wc.addView(wt);
        weatherCard = wc;
        root.addView(wc, at(Gravity.TOP | Gravity.END, 0, dp(48), dp(56)));

        // Nom de l'élément sélectionné
        focusTitle = text(30, Color.WHITE, "sans-serif-medium");
        root.addView(focusTitle, at(Gravity.TOP | Gravity.START, X0, dp(176), dp(56)));
        focusSub = text(13, 0xB3FFFFFF, "sans-serif");
        root.addView(focusSub, at(Gravity.TOP | Gravity.START, X0, dp(216), dp(56)));

        // Lignes
        float[] tops = {252, 350, 466};
        float[] heights = {64, 88, 52};
        String[] labels = {null, "FAVORIS", "TOUTES LES APPLIS"};
        for (int i = 0; i < 3; i++) {
            Row r = rows[i];
            r.frame = new FrameLayout(this);
            r.frame.setClipChildren(false);
            r.frame.setClipToPadding(false);
            FrameLayout.LayoutParams lp = new FrameLayout.LayoutParams(-1, Math.round(dp(heights[i]) + 2 * M), Gravity.TOP);
            lp.topMargin = Math.round(dp(tops[i]) - M);
            root.addView(r.frame, lp);
            if (labels[i] != null) {
                TextView l = text(10, 0x8CFFFFFF, "sans-serif-medium");
                l.setText(labels[i]);
                l.setLetterSpacing(0.22f);
                root.addView(l, at(Gravity.TOP | Gravity.START, X0, dp(tops[i] - 16), 0));
            }
        }

        // Pastille d'info (décor…)
        pill = text(13, Color.WHITE, "sans-serif-medium");
        pill.setPadding(dp(16), dp(8), dp(16), dp(8));
        pill.setBackground(glass(dp(18)));
        pill.setAlpha(0f);
        root.addView(pill, at(Gravity.TOP | Gravity.CENTER_HORIZONTAL, 0, dp(36), 0));

        assistant = new AssistantPanel(this);
        root.addView(assistant, new FrameLayout.LayoutParams(-1, -1));

        info = new FrameLayout(this);
        info.setBackgroundColor(0xC0000000);
        info.setVisibility(View.GONE);
        root.addView(info, new FrameLayout.LayoutParams(-1, -1));

        setContentView(root);
    }

    // ------------------------------------------------------------------ données

    private void loadApps() {
        apps = AppStore.load(this, prefs);
        favs = AppStore.favorites(prefs, apps);
    }

    private void reload() {
        String keep = currentCard() != null ? currentCard().id : null;
        loadApps();
        buildRows(true);
        if (keep != null) {
            for (int ri = 0; ri < 3; ri++) {
                for (int i = 0; i < rows[ri].cards.size(); i++) {
                    if (keep.equals(rows[ri].cards.get(i).id)) {
                        setFocus(ri, i, false);
                        return;
                    }
                }
            }
        }
        setFocus(curRow, Math.min(rows[curRow].focus, Math.max(0, rows[curRow].cards.size() - 1)), false);
    }

    private void buildRows(boolean keepIntro) {
        // Ligne 0 : raccourcis
        Row r0 = rows[0];
        r0.cards.clear();
        Card a = new Card(this, Card.ASSIST, dp(214), dp(64), M);
        a.id = "#assist";
        a.title = "Assistant IA";
        a.sub = "Demande-moi quelque chose";
        r0.cards.add(a);
        r0.cards.add(small("#resume", "Reprendre", "▶️"));
        r0.cards.add(small("#decor", "Décor suivant", "🎨"));
        r0.cards.add(small("#wifi", "Wi-Fi invités", "📶"));
        r0.cards.add(small("#phone", "Téléphone", "📱"));
        r0.cards.add(small("#settings", "Réglages", "⚙️"));

        // Ligne 1 : favoris
        Row r1 = rows[1];
        r1.cards.clear();
        for (String pk : favs) {
            AppStore.App ap = AppStore.find(apps, pk);
            if (ap == null) continue;
            Card c = new Card(this, Card.FAV, dp(156), dp(88), M);
            fill(c, ap);
            r1.cards.add(c);
        }

        // Ligne 2 : toutes les applis
        Row r2 = rows[2];
        r2.cards.clear();
        for (AppStore.App ap : apps) {
            Card c = new Card(this, Card.ICON, dp(52), dp(52), M);
            fill(c, ap);
            c.setAccent(Palette.shift(ap.color, 0.75f));
            r2.cards.add(c);
        }

        for (Row r : rows) layoutRow(r);
        updateResumeCard();
        if (!introDone && !keepIntro) {
            introDone = true;
            intro();
        }
    }

    private Card small(String id, String title, String emoji) {
        Card c = new Card(this, Card.SMALL, dp(82), dp(64), M);
        c.id = id;
        c.title = title;
        c.emoji = emoji;
        return c;
    }

    private void fill(Card c, AppStore.App ap) {
        c.id = ap.pkg;
        c.title = ap.label;
        c.icon = ap.icon;
        c.banner = ap.banner;
        c.setAccent(ap.color);
    }

    private void layoutRow(Row r) {
        r.frame.removeAllViews();
        r.strip = new LinearLayout(this);
        r.strip.setOrientation(LinearLayout.HORIZONTAL);
        r.strip.setClipChildren(false);
        r.strip.setClipToPadding(false);
        int n = r.cards.size();
        r.xs = new float[n];
        r.ws = new float[n];
        float x = 0;
        int maxH = 0;
        for (int i = 0; i < n; i++) {
            Card c = r.cards.get(i);
            int cw = Math.round(c.w + 2 * M), ch = Math.round(c.h + 2 * M);
            maxH = Math.max(maxH, ch);
            LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(cw, ch);
            if (i > 0) lp.leftMargin = Math.round(GAP - 2 * M);
            r.strip.addView(c, lp);
            if (i > 0) x += GAP;
            r.xs[i] = x;
            r.ws[i] = c.w;
            x += c.w;
        }
        int total = Math.round(x + 2 * M + dp(40));
        FrameLayout.LayoutParams flp = new FrameLayout.LayoutParams(Math.max(total, screenW), Math.max(maxH, 1), Gravity.TOP | Gravity.START);
        flp.leftMargin = Math.round(X0 - M);
        r.frame.addView(r.strip, flp);
        if (r.focus >= n) r.focus = Math.max(0, n - 1);
        r.scroll = targetScroll(r, r.focus, 0);
        r.strip.setTranslationX(-r.scroll);
    }

    private float targetScroll(Row r, int idx, float current) {
        if (r.xs.length == 0) return 0;
        float right = screenW - X0 - dp(8);
        float s = current;
        float vx = X0 + r.xs[idx] - s;
        if (vx + r.ws[idx] > right) s = X0 + r.xs[idx] + r.ws[idx] - right;
        if (X0 + r.xs[idx] - s < X0) s = r.xs[idx];
        return Math.max(0, s);
    }

    private void intro() {
        View[] heads = {clock, date, weatherCard};
        for (View v : heads) {
            v.setAlpha(0f);
            v.setTranslationY(-dp(16));
            v.animate().alpha(1f).translationY(0).setStartDelay(150).setDuration(800).setInterpolator(EASE).start();
        }
        for (int ri = 0; ri < 3; ri++) {
            Row r = rows[ri];
            for (int i = 0; i < r.cards.size(); i++) {
                Card c = r.cards.get(i);
                c.setAlpha(0f);
                c.setTranslationY(dp(40));
                c.animate().alpha(1f).translationY(0)
                        .setStartDelay(250 + ri * 120L + Math.min(i, 8) * 45L)
                        .setDuration(700).setInterpolator(EASE).start();
            }
        }
    }

    // ------------------------------------------------------------------ sélection

    private Card currentCard() {
        Row r = rows[curRow];
        return r.focus >= 0 && r.focus < r.cards.size() ? r.cards.get(r.focus) : null;
    }

    private void setFocus(int rowIdx, int idx, boolean anim) {
        Card old = currentCard();
        if (old != null) old.setFocusedCard(false, anim);
        curRow = rowIdx;
        Row r = rows[rowIdx];
        if (r.cards.isEmpty()) return;
        idx = Math.max(0, Math.min(idx, r.cards.size() - 1));
        r.focus = idx;
        Card c = r.cards.get(idx);
        c.setFocusedCard(true, anim);
        float s = targetScroll(r, idx, r.scroll);
        if (s != r.scroll) {
            r.scroll = s;
            if (anim) r.strip.animate().translationX(-s).setDuration(300).setInterpolator(EASE).start();
            else r.strip.setTranslationX(-s);
        }
        updateFocusText(c, anim);
    }

    private void updateFocusText(Card c, boolean anim) {
        focusTitle.setText(c.title);
        focusSub.setText(describe(c));
        if (anim) {
            for (View v : new View[]{focusTitle, focusSub}) {
                v.animate().cancel();
                v.setAlpha(0f);
                v.setTranslationX(-dp(12));
                v.animate().alpha(1f).translationX(0).setStartDelay(0).setDuration(280).setInterpolator(EASE).start();
            }
        }
    }

    private String describe(Card c) {
        switch (c.id) {
            case "#assist":
                return prefs.getString("gemini_key", "").isEmpty()
                        ? "Commandes rapides · ajoute ta clé Gemini depuis le téléphone"
                        : "Gemini et commandes rapides · OK pour discuter";
            case "#resume": {
                AppStore.App a = AppStore.find(apps, prefs.getString("last_app", null));
                return a == null ? "Aucune lecture récente" : "Rouvrir " + a.label;
            }
            case "#decor":
                return "Décor actuel : " + NeonBackground.NAMES[bg.getDecor()];
            case "#wifi":
                return "Afficher le QR code pour tes invités";
            case "#phone":
                return "Télécommande, applis et assistant sur ton téléphone";
            case "#settings":
                return "Ville, applis masquées, accueil Amazon…";
        }
        return (curRow == 1 ? "Favori" : "Appli") + " · OK pour ouvrir · ☰ options";
    }

    private void move(int dir) {
        Row r = rows[curRow];
        int n = r.focus + dir;
        if (n < 0 || n >= r.cards.size()) {
            bump(dir);
            return;
        }
        setFocus(curRow, n, true);
    }

    private void moveRow(int dir) {
        int n = curRow + dir;
        while (n >= 0 && n < 3 && rows[n].cards.isEmpty()) n += dir;
        if (n < 0 || n >= 3) return;
        Row from = rows[curRow], to = rows[n];
        float cxFrom = from.xs.length == 0 ? X0
                : X0 + from.xs[from.focus] + from.ws[from.focus] / 2f - from.scroll;
        int best = 0;
        float bestD = Float.MAX_VALUE;
        for (int i = 0; i < to.cards.size(); i++) {
            float cxTo = X0 + to.xs[i] + to.ws[i] / 2f - to.scroll;
            float dd = Math.abs(cxTo - cxFrom);
            if (dd < bestD) { bestD = dd; best = i; }
        }
        setFocus(n, best, true);
    }

    private void bump(int dir) {
        Card c = currentCard();
        if (c == null) return;
        c.animate().translationX(dir * dp(8)).setStartDelay(0).setDuration(90).withEndAction(() ->
                c.animate().translationX(0).setDuration(160).start()).start();
    }

    // ------------------------------------------------------------------ touches

    @Override
    public boolean onKeyDown(int k, KeyEvent ev) {
        if (assistant.isOpen()) {
            if (k == KeyEvent.KEYCODE_BACK) return true;
            return super.onKeyDown(k, ev);
        }
        if (info.getVisibility() == View.VISIBLE) return true;
        switch (k) {
            case KeyEvent.KEYCODE_DPAD_RIGHT: move(1); return true;
            case KeyEvent.KEYCODE_DPAD_LEFT: move(-1); return true;
            case KeyEvent.KEYCODE_DPAD_UP: moveRow(-1); return true;
            case KeyEvent.KEYCODE_DPAD_DOWN: moveRow(1); return true;
            case KeyEvent.KEYCODE_MENU: options(); return true;
            case KeyEvent.KEYCODE_BACK: return true;
        }
        if (isOk(k)) {
            if (ev.getRepeatCount() == 0) {
                longPressed = false;
                ev.startTracking();
            }
            return true;
        }
        return super.onKeyDown(k, ev);
    }

    @Override
    public boolean onKeyLongPress(int k, KeyEvent ev) {
        if (isOk(k) && !assistant.isOpen() && info.getVisibility() != View.VISIBLE) {
            longPressed = true;
            options();
            return true;
        }
        return super.onKeyLongPress(k, ev);
    }

    @Override
    public boolean onKeyUp(int k, KeyEvent ev) {
        if (assistant.isOpen()) {
            if (k == KeyEvent.KEYCODE_BACK) {
                assistant.close();
                return true;
            }
            return super.onKeyUp(k, ev);
        }
        if (info.getVisibility() == View.VISIBLE) {
            if (k == KeyEvent.KEYCODE_BACK || isOk(k)) hideInfo();
            return true;
        }
        if (isOk(k)) {
            if (!ev.isCanceled() && !longPressed) activate();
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
    public void onBackPressed() { /* on est l'accueil */ }

    /** Touche reçue depuis le téléphone. */
    private void remoteKey(String k) {
        if (assistant.isOpen()) {
            View cur = getCurrentFocus();
            int dir = -1;
            switch (k) {
                case "up": dir = View.FOCUS_UP; break;
                case "down": dir = View.FOCUS_DOWN; break;
                case "left": dir = View.FOCUS_LEFT; break;
                case "right": dir = View.FOCUS_RIGHT; break;
                case "ok": if (cur != null) cur.performClick(); return;
                case "back": assistant.close(); return;
            }
            if (dir != -1 && cur != null) {
                View next = cur.focusSearch(dir);
                if (next != null) next.requestFocus();
            }
            return;
        }
        if (info.getVisibility() == View.VISIBLE) {
            if (k.equals("back") || k.equals("ok")) hideInfo();
            return;
        }
        switch (k) {
            case "up": moveRow(-1); break;
            case "down": moveRow(1); break;
            case "left": move(-1); break;
            case "right": move(1); break;
            case "ok": activate(); break;
            case "menu": options(); break;
        }
    }

    // ------------------------------------------------------------------ actions

    private void activate() {
        Card c = currentCard();
        if (c == null) return;
        switch (c.id) {
            case "#assist": assistant.open(); return;
            case "#resume":
                if (!Hub.resume()) toast("Aucune lecture récente à reprendre");
                else launched = true;
                return;
            case "#decor": Hub.nextDecor(); return;
            case "#wifi": showWifi(); return;
            case "#phone": showPair(); return;
            case "#settings": settings(); return;
        }
        final String pkg = c.id;
        c.animate().scaleX(c.getScaleX() * 1.06f).scaleY(c.getScaleY() * 1.06f).setStartDelay(0).setDuration(150)
                .withEndAction(() -> {
                    if (!Hub.launch(pkg)) toast("Impossible d'ouvrir " + c.title);
                    else launched = true;
                }).start();
    }

    private void options() {
        Card c = currentCard();
        if (c == null) return;
        if (c.id.startsWith("#")) {
            if (c.id.equals("#settings")) settings();
            return;
        }
        final String pkg = c.id;
        final boolean isFav = favs.contains(pkg);
        List<String> items = new ArrayList<>();
        items.add(isFav ? "Retirer des favoris" : "Ajouter aux favoris");
        if (curRow == 1) {
            items.add("Déplacer vers la gauche");
            items.add("Déplacer vers la droite");
        } else {
            items.add("Masquer cette application");
        }
        items.add("Infos de l'application");
        final boolean inFavRow = curRow == 1;
        new AlertDialog.Builder(this, android.R.style.Theme_DeviceDefault_Dialog_Alert)
                .setTitle(c.title)
                .setItems(items.toArray(new String[0]), (dlg, w) -> {
                    String it = items.get(w);
                    if (it.startsWith("Retirer")) { favs.remove(pkg); saveFavs(); }
                    else if (it.startsWith("Ajouter")) { favs.add(pkg); saveFavs(); }
                    else if (it.endsWith("gauche")) moveFav(pkg, -1);
                    else if (it.endsWith("droite")) moveFav(pkg, 1);
                    else if (it.startsWith("Masquer")) hide(pkg, c.title);
                    else appInfo(pkg);
                    if (!inFavRow && it.startsWith("Ajouter")) toast(c.title + " ajouté aux favoris");
                })
                .show();
    }

    private void saveFavs() {
        AppStore.saveFavorites(prefs, favs);
        reload();
    }

    private void moveFav(String pkg, int dir) {
        int i = favs.indexOf(pkg), n = i + dir;
        if (i < 0 || n < 0 || n >= favs.size()) return;
        Collections.swap(favs, i, n);
        saveFavs();
    }

    private void hide(String pkg, String label) {
        Set<String> hidden = new HashSet<>(prefs.getStringSet("hidden", Collections.emptySet()));
        hidden.add(pkg);
        prefs.edit().putStringSet("hidden", hidden).apply();
        toast(label + " masquée (Réglages pour la réafficher)");
        reload();
    }

    private void appInfo(String pkg) {
        try {
            startActivity(new Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.parse("package:" + pkg))
                    .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK));
        } catch (Exception e) {
            toast("Écran indisponible");
        }
    }

    private void settings() {
        int hidden = prefs.getStringSet("hidden", Collections.emptySet()).size();
        String[] items = {
                "Connecter mon téléphone",
                "Ville pour la météo : " + Weather.city(prefs),
                "Réafficher les applications masquées (" + hidden + ")",
                "Remettre l'ordre et les favoris par défaut",
                "Changer le code de connexion du téléphone",
                "Ouvrir l'accueil Amazon"
        };
        new AlertDialog.Builder(this, android.R.style.Theme_DeviceDefault_Dialog_Alert)
                .setTitle("Réglages de l'accueil")
                .setItems(items, (dlg, w) -> {
                    switch (w) {
                        case 0: showPair(); break;
                        case 1: askCity(); break;
                        case 2: prefs.edit().remove("hidden").apply(); reload(); break;
                        case 3: prefs.edit().remove("order").remove("favs").apply(); reload(); break;
                        case 4: prefs.edit().remove("token").apply(); showPair(); break;
                        default: openAmazon();
                    }
                })
                .show();
    }

    private void askCity() {
        final EditText et = new EditText(this);
        et.setSingleLine(true);
        et.setInputType(InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_FLAG_CAP_WORDS);
        et.setText(Weather.city(prefs));
        et.setSelectAllOnFocus(true);
        FrameLayout box = new FrameLayout(this);
        box.setPadding(dp(20), dp(8), dp(20), 0);
        box.addView(et);
        new AlertDialog.Builder(this, android.R.style.Theme_DeviceDefault_Dialog_Alert)
                .setTitle("Ville pour la météo")
                .setView(box)
                .setPositiveButton("OK", (dlg, w) -> {
                    String name = et.getText().toString().trim();
                    if (name.isEmpty()) return;
                    new Thread(() -> {
                        String found = Weather.setCityBlocking(prefs, name);
                        Hub.main.post(() -> {
                            toast(found == null ? "Ville introuvable : " + name : "Météo : " + found);
                            updateWeather();
                        });
                    }).start();
                })
                .setNegativeButton("Annuler", null)
                .show();
    }

    private void openAmazon() {
        prefs.edit().putLong("bypass_until", System.currentTimeMillis() + 120_000L).apply();
        try {
            startActivity(new Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_HOME)
                    .setPackage(AppStore.AMAZON_HOME).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK));
        } catch (Exception ex) {
            Intent i = getPackageManager().getLaunchIntentForPackage(AppStore.AMAZON_HOME);
            if (i != null) startActivity(i.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK));
            else toast("Accueil Amazon introuvable");
        }
    }

    // ------------------------------------------------------------------ panneaux QR

    private void showWifi() {
        String ssid = prefs.getString("wifi_ssid", "");
        String pass = prefs.getString("wifi_pass", "");
        if (ssid.isEmpty()) {
            showInfo(Remote.pairUrl(), "WI-FI INVITÉS", "Pas encore configuré",
                    "Scanne ce code avec ton téléphone, puis va dans Réglages pour entrer le nom et le mot de passe du Wi-Fi invités.");
            return;
        }
        showInfo(Qr.wifi(ssid, pass), "WI-FI INVITÉS", "Scanne pour te connecter",
                "Réseau : " + ssid + (pass.isEmpty() ? "" : "\nMot de passe : " + pass));
    }

    private void showPair() {
        String url = Remote.pairUrl();
        if (url == null) {
            toast("La télé n'est pas connectée au réseau");
            return;
        }
        showInfo(url, "TON TÉLÉPHONE", "Scanne pour ouvrir la télécommande",
                "Ou ouvre " + Remote.baseUrl() + " dans le navigateur du téléphone, code : " + Remote.token()
                        + "\nAstuce : ajoute la page à l'écran d'accueil du téléphone.");
    }

    private void showInfo(String qrText, String kicker, String title, String body) {
        info.removeAllViews();
        LinearLayout card = new LinearLayout(this);
        card.setOrientation(LinearLayout.HORIZONTAL);
        card.setGravity(Gravity.CENTER_VERTICAL);
        card.setPadding(dp(28), dp(28), dp(36), dp(28));
        GradientDrawable g = new GradientDrawable(GradientDrawable.Orientation.TL_BR, new int[]{0xF0181838, 0xF00C0C20});
        g.setCornerRadius(dp(28));
        g.setStroke(dp(1), 0x40FFFFFF);
        card.setBackground(g);

        Bitmap qr = qrText == null ? null : Qr.make(qrText, dp(220));
        if (qr != null) {
            ImageView iv = new ImageView(this);
            iv.setImageBitmap(qr);
            GradientDrawable qb = new GradientDrawable();
            qb.setColor(Color.WHITE);
            qb.setCornerRadius(dp(16));
            iv.setBackground(qb);
            iv.setPadding(dp(10), dp(10), dp(10), dp(10));
            card.addView(iv, new LinearLayout.LayoutParams(dp(220), dp(220)));
        }
        LinearLayout col = new LinearLayout(this);
        col.setOrientation(LinearLayout.VERTICAL);
        col.setPadding(dp(28), 0, 0, 0);
        TextView k = text(11, 0xFF9DB7FF, "sans-serif-medium");
        k.setText(kicker);
        k.setLetterSpacing(0.22f);
        TextView t = text(26, Color.WHITE, "sans-serif-medium");
        t.setText(title);
        t.setSingleLine(false);
        TextView b = text(14, 0xCCFFFFFF, "sans-serif");
        b.setText(body);
        b.setSingleLine(false);
        b.setLineSpacing(0, 1.25f);
        TextView close = text(11, 0x66FFFFFF, "sans-serif");
        close.setText("OK ou RETOUR pour fermer");
        col.addView(k);
        LinearLayout.LayoutParams tp = new LinearLayout.LayoutParams(-2, -2);
        tp.topMargin = dp(8);
        col.addView(t, tp);
        LinearLayout.LayoutParams bp = new LinearLayout.LayoutParams(dp(330), -2);
        bp.topMargin = dp(12);
        col.addView(b, bp);
        LinearLayout.LayoutParams cp = new LinearLayout.LayoutParams(-2, -2);
        cp.topMargin = dp(18);
        col.addView(close, cp);
        card.addView(col);

        info.addView(card, new FrameLayout.LayoutParams(-2, -2, Gravity.CENTER));
        info.setVisibility(View.VISIBLE);
        info.setAlpha(0f);
        info.animate().alpha(1f).setDuration(220).start();
        card.setScaleX(0.94f);
        card.setScaleY(0.94f);
        card.animate().scaleX(1f).scaleY(1f).setDuration(320).setInterpolator(EASE).start();
    }

    private void hideInfo() {
        info.animate().alpha(0f).setDuration(180).withEndAction(() -> info.setVisibility(View.GONE)).start();
    }

    // ------------------------------------------------------------------ événements

    @Override
    public void onHubEvent(String event, String arg) {
        switch (event) {
            case "decor": {
                int d = Hub.decor();
                try { d = Integer.parseInt(arg); } catch (Exception ignored) { }
                bg.setDecor(d, true);
                showPill("🎨  " + NeonBackground.NAMES[d % NeonBackground.NAMES.length]);
                Hub.main.postDelayed(() -> {
                    Card c = currentCard();
                    if (c != null) focusSub.setText(describe(c));
                }, 500);
                break;
            }
            case "wifi": showWifi(); break;
            case "key": if (arg != null) remoteKey(arg); break;
            case "last": updateResumeCard(); break;
            case "weather": updateWeather(); break;
        }
    }

    private void showPill(String s) {
        pill.setText(s);
        pill.animate().cancel();
        pill.setTranslationY(-dp(10));
        pill.animate().alpha(1f).translationY(0).setStartDelay(0).setDuration(250).withEndAction(() ->
                pill.animate().alpha(0f).setStartDelay(1600).setDuration(400).start()).start();
    }

    private void updateResumeCard() {
        if (rows[0].cards.size() < 2) return;
        Card c = rows[0].cards.get(1);
        AppStore.App a = AppStore.find(apps, prefs.getString("last_app", null));
        c.icon = a == null ? null : a.icon;
        c.invalidate();
        if (currentCard() == c) focusSub.setText(describe(c));
    }

    private void updateWeather() {
        if (Weather.ok) {
            wIcon.setText(Weather.icon);
            wTemp.setText(Weather.temp + "°");
            wDesc.setText(Weather.desc.toUpperCase(Locale.FRANCE));
        } else {
            wIcon.setText("🌡️");
            wTemp.setText("--°");
            wDesc.setText(Weather.city(prefs).toUpperCase(Locale.FRANCE));
        }
    }

    private void updateClock() {
        Date now = new Date();
        clock.setText(new SimpleDateFormat("HH:mm", Locale.FRANCE).format(now));
        date.setText(new SimpleDateFormat("EEEE d MMMM", Locale.FRANCE).format(now).toUpperCase(Locale.FRANCE));
    }

    private void toast(String s) {
        Toast.makeText(this, s, Toast.LENGTH_LONG).show();
    }
}

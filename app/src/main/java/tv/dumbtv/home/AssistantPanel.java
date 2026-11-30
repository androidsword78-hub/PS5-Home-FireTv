package tv.dumbtv.home;

import android.content.Context;
import android.graphics.Color;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.graphics.drawable.StateListDrawable;
import android.text.InputType;
import android.util.TypedValue;
import android.view.Gravity;
import android.view.KeyEvent;
import android.view.View;
import android.view.inputmethod.EditorInfo;
import android.widget.EditText;
import android.widget.FrameLayout;
import android.widget.HorizontalScrollView;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;

/** Le panneau de discussion avec l'assistant, affiché par-dessus l'accueil. */
class AssistantPanel extends FrameLayout {
    private final float d;
    private final Orb.OrbView orb;
    private final TextView status;
    private final LinearLayout msgs;
    private final ScrollView scroll;
    private final EditText input;
    private final LinearLayout chips;
    private boolean busy = false;

    AssistantPanel(Context c) {
        super(c);
        d = c.getResources().getDisplayMetrics().density;
        setBackgroundColor(0xB8000000);
        setVisibility(GONE);
        setClickable(true);

        LinearLayout card = new LinearLayout(c);
        card.setOrientation(LinearLayout.VERTICAL);
        card.setPadding(dp(24), dp(20), dp(24), dp(18));
        GradientDrawable bg = new GradientDrawable(GradientDrawable.Orientation.TL_BR,
                new int[]{0xF0141432, 0xF00B0B1E});
        bg.setCornerRadius(dp(28));
        bg.setStroke(dp(1), 0x40FFFFFF);
        card.setBackground(bg);
        LayoutParams clp = new LayoutParams(dp(700), dp(440), Gravity.CENTER);
        addView(card, clp);

        // En-tête : sphère + titre + statut
        LinearLayout head = new LinearLayout(c);
        head.setOrientation(LinearLayout.HORIZONTAL);
        head.setGravity(Gravity.CENTER_VERTICAL);
        orb = new Orb.OrbView(c);
        head.addView(orb, new LinearLayout.LayoutParams(dp(64), dp(64)));
        LinearLayout ht = new LinearLayout(c);
        ht.setOrientation(LinearLayout.VERTICAL);
        ht.setPadding(dp(10), 0, 0, 0);
        TextView title = text(22, Color.WHITE, "sans-serif-medium");
        title.setText("Assistant IA");
        status = text(12, 0x99FFFFFF, "sans-serif");
        ht.addView(title);
        ht.addView(status);
        head.addView(ht, new LinearLayout.LayoutParams(0, -2, 1f));
        TextView hint = text(11, 0x66FFFFFF, "sans-serif");
        hint.setText("RETOUR pour fermer");
        head.addView(hint);
        card.addView(head);

        // Messages
        scroll = new ScrollView(c);
        scroll.setFocusable(true);
        scroll.setVerticalScrollBarEnabled(false);
        scroll.setBackground(focusBg(0x00000000, 0x14FFFFFF, dp(14)));
        msgs = new LinearLayout(c);
        msgs.setOrientation(LinearLayout.VERTICAL);
        msgs.setPadding(dp(4), dp(8), dp(4), dp(8));
        scroll.addView(msgs);
        LinearLayout.LayoutParams slp = new LinearLayout.LayoutParams(-1, 0, 1f);
        slp.topMargin = dp(8);
        card.addView(scroll, slp);

        // Suggestions
        HorizontalScrollView hs = new HorizontalScrollView(c);
        hs.setHorizontalScrollBarEnabled(false);
        chips = new LinearLayout(c);
        chips.setOrientation(LinearLayout.HORIZONTAL);
        for (String s : Brain.SUGGESTIONS) {
            TextView chip = text(13, Color.WHITE, "sans-serif-medium");
            chip.setText(s);
            chip.setFocusable(true);
            chip.setPadding(dp(14), dp(7), dp(14), dp(7));
            chip.setBackground(focusBg(0x1FFFFFFF, 0x667C3AED, dp(18)));
            chip.setOnClickListener(v -> send(s));
            LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(-2, -2);
            lp.rightMargin = dp(8);
            chips.addView(chip, lp);
        }
        hs.addView(chips);
        LinearLayout.LayoutParams hlp = new LinearLayout.LayoutParams(-1, -2);
        hlp.topMargin = dp(10);
        card.addView(hs, hlp);

        // Saisie
        LinearLayout row = new LinearLayout(c);
        row.setOrientation(LinearLayout.HORIZONTAL);
        row.setGravity(Gravity.CENTER_VERTICAL);
        input = new EditText(c);
        input.setSingleLine(true);
        input.setHint("Pose ta question…");
        input.setHintTextColor(0x66FFFFFF);
        input.setTextColor(Color.WHITE);
        input.setTextSize(TypedValue.COMPLEX_UNIT_SP, 15);
        input.setInputType(InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_FLAG_CAP_SENTENCES);
        input.setImeOptions(EditorInfo.IME_ACTION_SEND);
        input.setPadding(dp(16), dp(10), dp(16), dp(10));
        input.setBackground(focusBg(0x1AFFFFFF, 0x33FFFFFF, dp(22)));
        input.setOnEditorActionListener((v, actionId, ev) -> {
            boolean enter = ev != null && ev.getKeyCode() == KeyEvent.KEYCODE_ENTER && ev.getAction() == KeyEvent.ACTION_DOWN;
            if (actionId == EditorInfo.IME_ACTION_SEND || actionId == EditorInfo.IME_ACTION_DONE || enter) {
                sendInput();
                return true;
            }
            return false;
        });
        row.addView(input, new LinearLayout.LayoutParams(0, -2, 1f));
        TextView go = text(14, Color.WHITE, "sans-serif-medium");
        go.setText("Envoyer");
        go.setFocusable(true);
        go.setPadding(dp(18), dp(10), dp(18), dp(10));
        go.setBackground(focusBg(0x557C3AED, 0xFF7C3AED, dp(22)));
        go.setOnClickListener(v -> sendInput());
        LinearLayout.LayoutParams glp = new LinearLayout.LayoutParams(-2, -2);
        glp.leftMargin = dp(10);
        row.addView(go, glp);
        LinearLayout.LayoutParams rlp = new LinearLayout.LayoutParams(-1, -2);
        rlp.topMargin = dp(10);
        card.addView(row, rlp);

        updateStatus();
        bubble("Salut ! Je suis ton assistant. Demande-moi d'ouvrir une appli, la météo, une idée de film… "
                + "Astuce : depuis ton téléphone, tu peux me parler avec la dictée du clavier.", false);
    }

    boolean isOpen() { return getVisibility() == VISIBLE; }

    void open() {
        updateStatus();
        setVisibility(VISIBLE);
        setAlpha(0f);
        View card = getChildAt(0);
        card.setScaleX(0.94f);
        card.setScaleY(0.94f);
        animate().alpha(1f).setDuration(220).start();
        card.animate().scaleX(1f).scaleY(1f).setDuration(320).start();
        View first = chips.getChildAt(0);
        if (first != null) first.requestFocus();
    }

    void close() {
        animate().alpha(0f).setDuration(180).withEndAction(() -> setVisibility(GONE)).start();
    }

    private void updateStatus() {
        boolean key = !Hub.prefs.getString("gemini_key", "").isEmpty();
        status.setText(key ? "Gemini · commandes rapides" : "Commandes rapides · clé Gemini à ajouter depuis le téléphone");
    }

    private void sendInput() {
        String q = input.getText().toString().trim();
        if (q.isEmpty()) return;
        input.setText("");
        send(q);
    }

    void send(String q) {
        if (busy) return;
        busy = true;
        bubble(q, true);
        status.setText("Réflexion…");
        orb.setThinking(true);
        Brain.ask(q, reply -> {
            busy = false;
            orb.setThinking(false);
            updateStatus();
            bubble(reply, false);
        });
    }

    private void bubble(String s, boolean user) {
        TextView t = text(15, Color.WHITE, "sans-serif");
        t.setText(s);
        t.setSingleLine(false);
        t.setLineSpacing(0, 1.15f);
        t.setPadding(dp(14), dp(9), dp(14), dp(9));
        GradientDrawable g = new GradientDrawable();
        g.setCornerRadius(dp(16));
        g.setColor(user ? 0xFF6D28D9 : 0x26FFFFFF);
        t.setBackground(g);
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(-2, -2);
        lp.gravity = user ? Gravity.END : Gravity.START;
        lp.topMargin = dp(6);
        if (user) lp.leftMargin = dp(80);
        else lp.rightMargin = dp(80);
        msgs.addView(t, lp);
        t.setAlpha(0f);
        t.setTranslationY(dp(8));
        t.animate().alpha(1f).translationY(0).setDuration(260).start();
        while (msgs.getChildCount() > 30) msgs.removeViewAt(0);
        scroll.post(() -> scroll.fullScroll(View.FOCUS_DOWN));
    }

    private TextView text(float sp, int color, String family) {
        TextView t = new TextView(getContext());
        t.setTextSize(TypedValue.COMPLEX_UNIT_SP, sp);
        t.setTextColor(color);
        t.setTypeface(Typeface.create(family, Typeface.NORMAL));
        t.setIncludeFontPadding(false);
        return t;
    }

    private StateListDrawable focusBg(int normal, int focused, int radius) {
        GradientDrawable n = new GradientDrawable();
        n.setCornerRadius(radius);
        n.setColor(normal);
        GradientDrawable f = new GradientDrawable();
        f.setCornerRadius(radius);
        f.setColor(focused);
        f.setStroke(dp(2), 0xFFFFFFFF);
        StateListDrawable s = new StateListDrawable();
        s.addState(new int[]{android.R.attr.state_focused}, f);
        s.addState(new int[]{}, n);
        return s;
    }

    private int dp(float v) { return Math.round(v * d); }
}

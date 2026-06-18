package com.gesturekey;

import android.content.Context;
import android.graphics.Color;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.graphics.drawable.LayerDrawable;
import android.util.DisplayMetrics;
import android.util.TypedValue;
import android.view.Gravity;
import android.view.View;
import android.widget.Button;
import android.widget.CompoundButton;
import android.widget.EditText;
import android.widget.FrameLayout;
import android.widget.LinearLayout;
import android.widget.Switch;
import android.widget.TextView;

public final class GkUI {
    private GkUI() {}

    public static final int C_BG         = 0xFF06060F;
    public static final int C_SURFACE    = 0xFF0D0D1C;
    public static final int C_CARD       = 0xFF16162A;
    public static final int C_CARD_ALT   = 0xFF1D1D35;
    public static final int C_BORDER     = 0xFF272748;
    public static final int C_BORDER_MED = 0xFF373760;

    public static final int C_ACCENT      = 0xFF7B6FFF;
    public static final int C_ACCENT_DIM  = 0x2A7B6FFF;
    public static final int C_ACCENT_SOFT = 0x157B6FFF;
    public static final int C_ACCENT2     = 0xFF00CFA8;
    public static final int C_ACCENT2_DIM = 0x2200CFA8;
    public static final int C_DANGER      = 0xFFFF4869;
    public static final int C_DANGER_DIM  = 0x2AFF4869;
    public static final int C_SUCCESS     = 0xFF00DF76;
    public static final int C_SUCCESS_DIM = 0x2200DF76;
    public static final int C_WARNING     = 0xFFFFB020;
    public static final int C_WARNING_DIM = 0x2AFFB020;
    public static final int C_MACROS      = 0xFFFF6EC7;
    public static final int C_MACROS_DIM  = 0x2AFF6EC7;
    public static final int C_DIAG        = 0xFFFF9F43;
    public static final int C_DIAG_DIM    = 0x2AFF9F43;

    public static final int C_TEXT      = 0xFFECECF6;
    public static final int C_TEXT_SEC  = 0xFF9494B4;
    public static final int C_TEXT_DIM  = 0xFF52527A;

    public static final int C_EDITOR_HEADER  = 0xFF121226;
    public static final int C_EDITOR_ROW     = 0xFF111124;
    public static final int C_EDITOR_ROW_ALT = 0xFF17172E;
    public static final int C_CELL_CHAR      = 0xFF00CFA8;
    public static final int C_CELL_CMD       = 0xFF7B6FFF;
    public static final int C_CELL_CTRL      = 0xFF424265;
    public static final int C_CELL_NONE      = 0xFF232348;

    public static final int C_KB_BG          = 0xE8000000;
    public static final int C_KB_STATUS_DIM  = 0xFF8899AA;
    public static final int C_LAYER_SHIFT    = 0xFFFFD040;
    public static final int C_LAYER_CAPS     = 0xFFFF6060;
    public static final int C_LAYER_NUM      = 0xFF60EFA0;
    public static final int C_LAYER_SYM      = 0xFF40C8FF;
    public static final int C_DWELL_TRACK    = 0x28FFFFFF;
    public static final int C_LAYER_OVL_SHIFT = 0x28FFD040;
    public static final int C_LAYER_OVL_CAPS  = 0x28FF6060;
    public static final int C_LAYER_OVL_NUM   = 0x1860EFA0;
    public static final int C_LAYER_OVL_SYM   = 0x1840C8FF;

    public static final int R_CARD  = 14;
    public static final int R_BTN   = 10;
    public static final int R_CHIP  = 20;
    public static final int R_INPUT = 10;
    public static final int R_TOGGLE= 12;

    public static final String ICON_SETUP   = "⊹";
    public static final String ICON_COLLECT = "◎";
    public static final String ICON_GESTOS  = "⊠";
    public static final String ICON_MACROS  = "⊞";
    public static final String ICON_DIAG    = "◬";

    public static final String[] GESTURE_NAMES = {
            "OPEN_HAND","FIST","THUMBS_UP","THUMBS_DOWN","POINT_INDEX",
            "PEACE_V","THREE_FINGERS","FOUR_FINGERS","PINCH_INDEX","PINCH_MIDDLE",
            "OK_SIGN","ROCK_HORNS","CALL_ME","SPIDER_MAN","LOVE_YOU",
            "POINT_UP","POINT_DOWN","POINT_LEFT","POINT_RIGHT","SWIPE_LEFT",
            "SWIPE_RIGHT","THUMB_LEFT","THUMB_RIGHT","CLAW","FINGERS_CROSSED",
            "HOOK_INDEX","BUNNY","THREE_COUNT","SURFER","MIDDLE_FINGER",
            "RING_FINGER","PINKY_FINGER","HALF_OPEN","WRIST_TILT_L","WRIST_TILT_R"
    };

    public static final String[] GESTURE_EMOJI = {
            "✋","✊","👍","👎","☝","✌","🖖","🤚",
            "🤌","🤌","👌","🤘","🤙","🕷","🤟","👆",
            "👇","👈","👉","⬅","➡","👈","👉","🦅",
            "🤞","🪝","🐰","3️⃣","🏄","🖕","💍","🌊",
            "🖐","↩","↪"
    };

    public static final String[] GESTURE_SHORT = {
            "Mão","Punho","Cima","Baixo","Dedo","Paz","3Ded","4Ded",
            "Pinch","PinchM","OK","Rock","Alô","Spider","Love","Cima",
            "Baixo","Esq","Dir","SwL","SwR","ThL","ThR","Garra",
            "Cruz","Hook","Coelho","3Cnt","Surf","MF","Anel","Min",
            "MãoM","TiltL","TiltR"
    };

    public static final String[][] COMMANDS = {
            {"ENTER","Entrar"},{"BACKSPACE","Apagar"},{"DELETE_WORD","Del Palavra"},
            {"TAB","Tab"},    {"SPACE","Espaço"},   {"HOME","Início"},
            {"END","Fim"},    {"SELECT_ALL","Sel.Tudo"},{"COPY","Copiar"},
            {"PASTE","Colar"},{"CUT","Recortar"},   {"UNDO","Desfazer"},
            {"SELECT_LINE","Linha"},{"MOVE_LEFT","Esq"},{"MOVE_RIGHT","Dir"},
            {"SHIFT_LAYER","Shift"},{"NUM_LAYER","Num"},{"EMOJI_LAYER","Emoji"}
    };

    public static int dp(Context ctx, int val) {
        DisplayMetrics dm = ctx.getResources().getDisplayMetrics();
        return Math.round(val * dm.density);
    }

    public static GradientDrawable roundedBg(Context ctx, int color, int radiusDp) {
        GradientDrawable d = new GradientDrawable();
        d.setColor(color);
        d.setCornerRadius(dp(ctx, radiusDp));
        return d;
    }

    public static GradientDrawable roundedBgBorder(Context ctx, int fill,
                                                    int strokeColor, int radiusDp) {
        GradientDrawable d = roundedBg(ctx, fill, radiusDp);
        d.setStroke(dp(ctx, 1), strokeColor);
        return d;
    }

    public static LinearLayout.LayoutParams wrapW() {
        return new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                LinearLayout.LayoutParams.WRAP_CONTENT);
    }

    public static FrameLayout.LayoutParams matchFill() {
        return new FrameLayout.LayoutParams(
                FrameLayout.LayoutParams.MATCH_PARENT,
                FrameLayout.LayoutParams.MATCH_PARENT);
    }

    public static TextView txt(Context ctx, String t, float sp, int color, boolean bold) {
        TextView tv = new TextView(ctx);
        tv.setText(t);
        tv.setTextColor(color);
        tv.setTextSize(TypedValue.COMPLEX_UNIT_SP, sp);
        if (bold) tv.setTypeface(Typeface.DEFAULT_BOLD);
        return tv;
    }

    public static TextView label(Context ctx, String text) {
        TextView tv = txt(ctx, text.toUpperCase(), 10f, C_TEXT_DIM, true);
        tv.setLetterSpacing(0.12f);
        tv.setPadding(0, 0, 0, dp(ctx, 6));
        return tv;
    }

    public static View space(Context ctx, int dpVal) {
        View v = new View(ctx);
        v.setLayoutParams(new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, dp(ctx, dpVal)));
        return v;
    }

    public static View spaceH(Context ctx, int dpVal) {
        View v = new View(ctx);
        v.setLayoutParams(new LinearLayout.LayoutParams(dp(ctx, dpVal),
                LinearLayout.LayoutParams.WRAP_CONTENT));
        return v;
    }

    public static View divider(Context ctx) {
        View v = new View(ctx);
        v.setBackgroundColor(C_BORDER);
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, 1);
        lp.setMargins(0, dp(ctx, 14), 0, dp(ctx, 14));
        v.setLayoutParams(lp);
        return v;
    }

    public static LinearLayout card(Context ctx) {
        LinearLayout c = new LinearLayout(ctx);
        c.setOrientation(LinearLayout.VERTICAL);
        c.setBackground(roundedBgBorder(ctx, C_CARD, C_BORDER, R_CARD));
        c.setPadding(dp(ctx,16), dp(ctx,16), dp(ctx,16), dp(ctx,16));
        return c;
    }

    public static LinearLayout coloredCard(Context ctx, int bg, int border) {
        LinearLayout c = new LinearLayout(ctx);
        c.setOrientation(LinearLayout.VERTICAL);
        c.setBackground(roundedBgBorder(ctx, bg, border, R_CARD));
        c.setPadding(dp(ctx,16), dp(ctx,16), dp(ctx,16), dp(ctx,16));
        return c;
    }

    public static LinearLayout infoCard(Context ctx, String title, String body,
                                         int accentColor, int bgColor) {
        LinearLayout row = new LinearLayout(ctx);
        row.setOrientation(LinearLayout.HORIZONTAL);
        row.setBackground(roundedBgBorder(ctx, bgColor, accentColor & 0x44FFFFFF, R_CARD));

        View bar = new View(ctx);
        bar.setBackgroundColor(accentColor);
        LinearLayout.LayoutParams barLp = new LinearLayout.LayoutParams(dp(ctx, 4),
                LinearLayout.LayoutParams.MATCH_PARENT);
        barLp.setMargins(0, 0, dp(ctx, 14), 0);
        row.addView(bar, barLp);

        LinearLayout body_ = new LinearLayout(ctx);
        body_.setOrientation(LinearLayout.VERTICAL);
        body_.setPadding(0, dp(ctx,12), dp(ctx,14), dp(ctx,12));

        TextView tvTitle = txt(ctx, title, 13f, C_TEXT, true);
        body_.addView(tvTitle, wrapW());
        if (body != null && !body.isEmpty()) {
            body_.addView(space(ctx, 3));
            TextView tvBody = txt(ctx, body, 12f, C_TEXT_SEC, false);
            tvBody.setLineSpacing(0, 1.3f);
            body_.addView(tvBody, wrapW());
        }
        row.addView(body_, new LinearLayout.LayoutParams(0,
                LinearLayout.LayoutParams.WRAP_CONTENT, 1f));
        return row;
    }

    public static Button actionBtn(Context ctx, String label, int color) {
        Button btn = new Button(ctx);
        btn.setText(label);
        btn.setTextColor(Color.WHITE);
        btn.setBackground(roundedBg(ctx, color, R_BTN));
        btn.setTextSize(TypedValue.COMPLEX_UNIT_SP, 13.5f);
        btn.setTypeface(Typeface.DEFAULT_BOLD);
        btn.setLetterSpacing(0.03f);
        btn.setPadding(dp(ctx,20), 0, dp(ctx,20), 0);
        btn.setAllCaps(false);
        btn.setStateListAnimator(null);
        return btn;
    }

    public static Button outlineBtn(Context ctx, String label, int color) {
        Button btn = new Button(ctx);
        btn.setText(label);
        btn.setTextColor(color);
        btn.setBackground(roundedBgBorder(ctx, Color.TRANSPARENT, color, R_BTN));
        btn.setTextSize(TypedValue.COMPLEX_UNIT_SP, 13f);
        btn.setPadding(dp(ctx,16), 0, dp(ctx,16), 0);
        btn.setAllCaps(false);
        btn.setStateListAnimator(null);
        return btn;
    }

    public static Button iconBtn(Context ctx, String icon) {
        Button b = new Button(ctx);
        b.setText(icon);
        b.setTextColor(C_TEXT);
        b.setBackground(roundedBg(ctx, C_CARD_ALT, R_BTN));
        b.setTextSize(TypedValue.COMPLEX_UNIT_SP, 18f);
        b.setAllCaps(false);
        b.setPadding(0, 0, 0, 0);
        b.setStateListAnimator(null);
        return b;
    }

    public static Button pill(Context ctx, String text, int bg, int fg) {
        Button b = new Button(ctx);
        b.setText(text);
        b.setBackground(roundedBg(ctx, bg, R_CHIP));
        b.setTextColor(fg);
        b.setTextSize(TypedValue.COMPLEX_UNIT_SP, 11.5f);
        b.setPadding(dp(ctx,10), dp(ctx,4), dp(ctx,10), dp(ctx,4));
        b.setMinHeight(0);
        b.setMinimumHeight(0);
        b.setAllCaps(false);
        b.setStateListAnimator(null);
        return b;
    }

    @SuppressWarnings("deprecation")
    public static Switch toggleSwitch(Context ctx, boolean checked) {
        Switch sw = new Switch(ctx);
        sw.setChecked(checked);
        sw.setTextColor(C_TEXT_SEC);
        sw.setTextSize(TypedValue.COMPLEX_UNIT_SP, 13f);

        sw.setShowText(false);

        GradientDrawable trackOn  = roundedBg(ctx, C_ACCENT, R_TOGGLE);
        GradientDrawable trackOff = roundedBg(ctx, C_BORDER_MED, R_TOGGLE);
        android.content.res.ColorStateList trackColors =
                new android.content.res.ColorStateList(
                        new int[][]{ new int[]{android.R.attr.state_checked}, new int[]{} },
                        new int[]{ C_ACCENT, C_CARD_ALT }
                );
        sw.setTrackTintList(trackColors);

        android.content.res.ColorStateList thumbColors =
                new android.content.res.ColorStateList(
                        new int[][]{ new int[]{} },
                        new int[]{ 0xFFFFFFFF }
                );
        sw.setThumbTintList(thumbColors);
        return sw;
    }

    public static LinearLayout settingRow(Context ctx, String title, String desc,
                                           boolean checked, Switch[] result) {
        LinearLayout row = new LinearLayout(ctx);
        row.setOrientation(LinearLayout.HORIZONTAL);
        row.setGravity(Gravity.CENTER_VERTICAL);
        row.setBackground(roundedBgBorder(ctx, C_CARD, C_BORDER, R_CARD));
        row.setPadding(dp(ctx,16), dp(ctx,14), dp(ctx,12), dp(ctx,14));

        LinearLayout textSide = new LinearLayout(ctx);
        textSide.setOrientation(LinearLayout.VERTICAL);
        TextView tvTitle = txt(ctx, title, 14f, C_TEXT, true);
        textSide.addView(tvTitle);
        if (desc != null && !desc.isEmpty()) {
            TextView tvDesc = txt(ctx, desc, 12f, C_TEXT_SEC, false);
            tvDesc.setLineSpacing(0, 1.3f);
            tvDesc.setPadding(0, dp(ctx,2), 0, 0);
            textSide.addView(tvDesc);
        }
        row.addView(textSide, new LinearLayout.LayoutParams(0,
                LinearLayout.LayoutParams.WRAP_CONTENT, 1f));

        row.addView(spaceH(ctx, 12));

        Switch sw = toggleSwitch(ctx, checked);
        result[0] = sw;
        row.addView(sw);
        return row;
    }

    public static TextView stepBadge(Context ctx, String num, boolean done) {
        TextView tv = new TextView(ctx);
        tv.setText(done ? "✓" : num);
        tv.setTextColor(Color.WHITE);
        tv.setTextSize(TypedValue.COMPLEX_UNIT_SP, 13f);
        tv.setTypeface(Typeface.DEFAULT_BOLD);
        tv.setGravity(Gravity.CENTER);

        int size = dp(ctx, 36);
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(size, size);
        tv.setLayoutParams(lp);

        GradientDrawable d = new GradientDrawable();
        d.setShape(GradientDrawable.OVAL);
        if (done) {
            d.setColor(C_SUCCESS);
        } else {
            d.setColor(C_ACCENT_SOFT);
            d.setStroke(dp(ctx, 2), C_ACCENT);
        }
        tv.setBackground(d);
        return tv;
    }

    public static TextView statusChip(Context ctx, String text, boolean ok) {
        String prefixed = ok ? ("✓  " + text) : ("○  " + text);
        TextView tv = new TextView(ctx);
        tv.setText(prefixed);
        tv.setTextSize(TypedValue.COMPLEX_UNIT_SP, 11f);
        tv.setTypeface(Typeface.DEFAULT_BOLD);
        int fg = ok ? C_SUCCESS : C_WARNING;
        int bg = ok ? C_SUCCESS_DIM : C_WARNING_DIM;
        tv.setTextColor(fg);
        tv.setBackground(roundedBg(ctx, bg, R_CHIP));
        tv.setPadding(dp(ctx,8), dp(ctx,4), dp(ctx,8), dp(ctx,4));
        return tv;
    }

    public static EditText styledInput(Context ctx, String text, String hint) {
        EditText et = new EditText(ctx);
        et.setText(text);
        et.setHint(hint);
        et.setTextColor(C_TEXT);
        et.setHintTextColor(C_TEXT_DIM);
        et.setBackground(roundedBgBorder(ctx, C_CARD_ALT, C_BORDER_MED, R_INPUT));
        et.setPadding(dp(ctx,14), dp(ctx,12), dp(ctx,14), dp(ctx,12));
        return et;
    }

    public static TextView sectionLabel(Context ctx, String text) {
        TextView tv = txt(ctx, text, 11f, C_MACROS, true);
        tv.setLetterSpacing(0.08f);
        tv.setPadding(0, 0, 0, dp(ctx, 4));
        return tv;
    }
}

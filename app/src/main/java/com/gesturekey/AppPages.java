package com.gesturekey;

import static com.gesturekey.GkUI.*;

import android.Manifest;
import android.app.Activity;
import android.app.AlertDialog;
import android.content.pm.PackageManager;
import android.graphics.Color;
import android.os.Handler;
import android.provider.Settings;
import android.text.InputType;
import android.text.TextUtils;
import android.view.Gravity;
import android.view.View;
import android.view.inputmethod.InputMethodManager;
import android.widget.Button;
import android.widget.EditText;
import android.widget.FrameLayout;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.SeekBar;
import android.widget.Switch;
import android.widget.TextView;
import android.widget.Toast;

import java.util.ArrayList;
import java.util.List;

final class PageSetup {
    private final Activity ctx;
    private final String   imeId;

    private TextView chipA, chipB, chipC;

    private TextView badgeA, badgeB, badgeC;

    private Button   btnA, btnB, btnC;

    private LinearLayout finalCard;
    private TextView     tvFinalStatus;

    public PageSetup(Activity ctx, String imeId) {
        this.ctx   = ctx;
        this.imeId = imeId;
    }

    public View build() {
        ScrollView scroll = new ScrollView(ctx);
        scroll.setBackgroundColor(C_BG);

        LinearLayout page = new LinearLayout(ctx);
        page.setOrientation(LinearLayout.VERTICAL);
        page.setPadding(dp(18), dp(24), dp(18), dp(36));

        LinearLayout header = new LinearLayout(ctx);
        header.setOrientation(LinearLayout.VERTICAL);
        header.setGravity(Gravity.CENTER_HORIZONTAL);
        header.setPadding(dp(16), dp(24), dp(16), dp(28));

        LinearLayout titleRow = new LinearLayout(ctx);
        titleRow.setOrientation(LinearLayout.HORIZONTAL);
        titleRow.setGravity(Gravity.CENTER_VERTICAL);

        TextView iconBadge = new TextView(ctx);
        iconBadge.setText(GkUI.ICON_GESTOS);
        iconBadge.setTextSize(android.util.TypedValue.COMPLEX_UNIT_SP, 26f);
        iconBadge.setGravity(Gravity.CENTER);
        iconBadge.setTextColor(C_ACCENT);
        int bSize = dp(48);
        LinearLayout.LayoutParams bLp = new LinearLayout.LayoutParams(bSize, bSize);
        bLp.setMargins(0, 0, dp(12), 0);
        iconBadge.setBackground(GkUI.roundedBg(ctx, C_ACCENT_SOFT, 12));
        titleRow.addView(iconBadge, bLp);

        LinearLayout titleText = new LinearLayout(ctx);
        titleText.setOrientation(LinearLayout.VERTICAL);
        TextView appName = txt(ctx, "GestureKey", 24f, C_TEXT, true);
        appName.setLetterSpacing(-0.02f);
        titleText.addView(appName);
        TextView sub = txt(ctx, "Teclado por gestos da mão", 12f, C_ACCENT, false);
        sub.setLetterSpacing(0.02f);
        sub.setPadding(0, dp(2), 0, 0);
        titleText.addView(sub);
        titleRow.addView(titleText);

        header.addView(titleRow, wrapW());
        page.addView(header, wrapW());

        LinearLayout[] cardResult = new LinearLayout[3];
        badgeA = GkUI.stepBadge(ctx, "1", false);
        chipA  = GkUI.statusChip(ctx, "Pendente", false);
        btnA   = actionBtn(ctx, "Abrir configurações de teclado", C_ACCENT);
        btnA.setOnClickListener(v -> ctx.startActivity(
                new android.content.Intent(Settings.ACTION_INPUT_METHOD_SETTINGS)));
        cardResult[0] = setupCard(badgeA, "Habilitar o teclado",
                "Ative o GestureKey em Configurações → Gerenciar teclados.",
                chipA, btnA);
        page.addView(cardResult[0], wrapW());
        page.addView(space(ctx, 12));

        badgeB = GkUI.stepBadge(ctx, "2", false);
        chipB  = GkUI.statusChip(ctx, "Pendente", false);
        btnB   = actionBtn(ctx, "Selecionar este teclado", C_ACCENT);
        btnB.setOnClickListener(v -> {
            InputMethodManager imm = (InputMethodManager)
                    ctx.getSystemService(Activity.INPUT_METHOD_SERVICE);
            if (imm != null) imm.showInputMethodPicker();
        });
        cardResult[1] = setupCard(badgeB, "Selecionar como padrão",
                "Escolha GestureKey no seletor de teclados do Android.",
                chipB, btnB);
        page.addView(cardResult[1], wrapW());
        page.addView(space(ctx, 12));

        badgeC = GkUI.stepBadge(ctx, "3", false);
        chipC  = GkUI.statusChip(ctx, "Pendente", false);
        btnC   = actionBtn(ctx, "Conceder permissão", C_ACCENT);
        btnC.setOnClickListener(v ->
                ctx.requestPermissions(new String[]{Manifest.permission.CAMERA}, 100));
        cardResult[2] = setupCard(badgeC, "Permissão de câmera",
                "A câmera frontal detecta seus gestos em tempo real.",
                chipC, btnC);
        page.addView(cardResult[2], wrapW());
        page.addView(space(ctx, 16));

        page.addView(buildSettingsCard(), wrapW());
        page.addView(space(ctx, 12));

        LinearLayout tipCard = GkUI.infoCard(ctx,
                "Modo uma mão (padrão)",
                "Gesticule com uma mão enquanto segura o celular com a outra. "
                + "Ative \"Duas mãos\" se quiser apoiar o celular e usar as duas.",
                C_ACCENT, C_ACCENT_SOFT);
        page.addView(tipCard, wrapW());
        page.addView(space(ctx, 16));

        finalCard = GkUI.card(ctx);
        finalCard.setGravity(Gravity.CENTER_HORIZONTAL);
        tvFinalStatus = txt(ctx, "Verificando configuração...", 13f, C_TEXT_SEC, false);
        tvFinalStatus.setGravity(Gravity.CENTER);
        finalCard.addView(tvFinalStatus, wrapW());
        page.addView(finalCard, wrapW());

        scroll.addView(page);
        return scroll;
    }

    public void refresh() {
        boolean a = isImeEnabled();
        boolean b = isImeDefault();
        boolean c = hasCameraPermission();

        applyStep(badgeA, chipA, btnA, a, "✓ Habilitado", "Pendente");
        applyStep(badgeB, chipB, btnB, b,
                b ? "✓ Selecionado" : (a ? "Pendente" : "Aguarda passo 1"),
                b ? null : (a ? null : "Aguarda passo 1"));
        applyStep(badgeC, chipC, btnC, c, "✓ Concedida", "Pendente");

        if (btnB != null) { btnB.setEnabled(a); btnB.setAlpha(a ? 1f : 0.4f); }

        if (tvFinalStatus != null) {
            int done = (a?1:0) + (b?1:0) + (c?1:0);
            if (done == 3) {
                tvFinalStatus.setText("✓  Tudo pronto! Use o GestureKey em qualquer campo.");
                tvFinalStatus.setTextColor(C_SUCCESS);
                if (finalCard != null)
                    finalCard.setBackground(GkUI.roundedBgBorder(ctx,
                            GkUI.C_ACCENT2_DIM, GkUI.C_ACCENT2, GkUI.R_CARD));
            } else {
                tvFinalStatus.setText(done + " de 3 passos concluídos");
                tvFinalStatus.setTextColor(C_TEXT_SEC);
                if (finalCard != null)
                    finalCard.setBackground(GkUI.roundedBgBorder(ctx,
                            C_CARD, C_BORDER, GkUI.R_CARD));
            }
        }
    }

    private LinearLayout buildSettingsCard() {
        LinearLayout card = GkUI.card(ctx);
        card.addView(GkUI.label(ctx, "Configurações do teclado"), wrapW());
        card.addView(space(ctx, 10));

        Switch[] swHands = new Switch[1];
        boolean twoHands = GestureKeySettings.getNumHands(ctx) == 2;
        LinearLayout rowHands = GkUI.settingRow(ctx,
                "Usar duas mãos",
                "Detecta qual mão está gesticulando e qual segura o celular.",
                twoHands,
                swHands);
        swHands[0].setOnCheckedChangeListener((b, checked) -> {
            GestureKeySettings.setNumHands(ctx, checked ? 2 : 1);
        });
        card.addView(rowHands, wrapW());

        card.addView(GkUI.divider(ctx));

        Switch[] swSkel = new Switch[1];
        boolean showSkel = GestureKeySettings.isShowSkeleton(ctx);
        LinearLayout rowSkel = GkUI.settingRow(ctx,
                "Mostrar esqueleto da mão",
                "Exibe os ossos da mão sobre a câmera em tempo real.",
                showSkel,
                swSkel);
        swSkel[0].setOnCheckedChangeListener((b, checked) -> {
            GestureKeySettings.setShowSkeleton(ctx, checked);
            GestureKeyboardService svc = CollectorBridge.getService();
            if (svc != null) svc.applySettings();
        });
        card.addView(rowSkel, wrapW());

        card.addView(GkUI.divider(ctx));

        Switch[] swHaptic = new Switch[1];
        boolean haptic = GestureKeySettings.isHapticEnabled(ctx);
        LinearLayout rowHaptic = GkUI.settingRow(ctx,
                "Vibração ao confirmar gesto",
                "Feedback tátil quando um gesto é reconhecido com dwell.",
                haptic,
                swHaptic);
        swHaptic[0].setOnCheckedChangeListener((b, checked) ->
                GestureKeySettings.setHapticEnabled(ctx, checked));
        card.addView(rowHaptic, wrapW());

        card.addView(GkUI.divider(ctx));

        card.addView(buildDwellSlider());

        card.addView(GkUI.divider(ctx));

        card.addView(GkUI.sectionLabel(ctx, "TECLADO DE PALMA (BETA)"), wrapW());
        card.addView(space(ctx, 6));

        Switch[] swPalm = new Switch[1];
        boolean palmEnabled = GestureKeySettings.isUsePalmKeyboard(ctx);
        LinearLayout rowPalm = GkUI.settingRow(ctx,
                "Teclado de palma",
                "Digita letras tocando zonas dos dedos com o polegar.",
                palmEnabled,
                swPalm);
        swPalm[0].setOnCheckedChangeListener((b, checked) -> {
            GestureKeySettings.setUsePalmKeyboard(ctx, checked);
            GestureKeyboardService svc = CollectorBridge.getService();
            if (svc != null) svc.applySettings();
        });
        card.addView(rowPalm, wrapW());

        card.addView(space(ctx, 10));

        boolean calibrated = HandCalibration.isCalibrated(ctx);
        TextView chipCalib = GkUI.statusChip(ctx,
                calibrated ? "Calibrado" : "Não calibrado", calibrated);

        LinearLayout rowCalib = new LinearLayout(ctx);
        rowCalib.setOrientation(LinearLayout.HORIZONTAL);
        rowCalib.setGravity(android.view.Gravity.CENTER_VERTICAL);
        rowCalib.addView(chipCalib);
        rowCalib.addView(GkUI.spaceH(ctx, 12));

        Button btnCalib = GkUI.actionBtn(ctx, "Calibrar minha mão", GkUI.C_ACCENT2);
        btnCalib.setOnClickListener(v -> startCalibration(chipCalib));
        rowCalib.addView(btnCalib);

        card.addView(rowCalib, wrapW());

        card.addView(space(ctx, 8));
        card.addView(GkUI.infoCard(ctx,
                "ℹ Como calibrar",
                "Abra o teclado GestureKey, toque em \"Calibrar minha mão\" "
                + "e mostre a palma aberta para a câmera por 1 segundo. "
                + "O sistema aprende as proporções da sua mão.",
                GkUI.C_ACCENT2, GkUI.C_ACCENT2_DIM), wrapW());

        return card;
    }

    private void startCalibration(TextView chipCalib) {
        GestureKeyboardService svc = CollectorBridge.getService();
        if (svc == null) {
            Toast.makeText(ctx,
                "Abra o teclado GestureKey primeiro", Toast.LENGTH_SHORT).show();
            return;
        }

        HandCalibration calib = new HandCalibration();
        calib.setListener(new HandCalibration.Listener() {
            @Override
            public void onStateChanged(HandCalibration.State state, int collected, int total) {
                String msg;
                switch (state) {
                    case OPEN_PALM:   msg = "Mostre a palma aberta..."; break;
                    case COLLECTING:  msg = "Coletando " + collected + "/" + total; break;
                    case DONE:        msg = "✓ Concluído!"; break;
                    default:          msg = ""; break;
                }
                Toast.makeText(ctx, msg, Toast.LENGTH_SHORT).show();
            }

            @Override
            public void onCalibrationDone(float scaleFactor) {
                HandCalibration.saveScale(ctx, scaleFactor);

                svc.applyPalmCalibration(scaleFactor);

                chipCalib.setText("✓  Calibrado");
                chipCalib.setTextColor(GkUI.C_SUCCESS);
                chipCalib.setBackground(GkUI.roundedBg(ctx, GkUI.C_SUCCESS_DIM, GkUI.R_CHIP));
                Toast.makeText(ctx,
                    "Calibração salva ✓", Toast.LENGTH_SHORT).show();
            }

            @Override
            public void onCalibrationError(String message) {
                Toast.makeText(ctx, "Erro: " + message, Toast.LENGTH_SHORT).show();
            }
        });

        svc.startPalmCalibration(calib);
    }

    private LinearLayout buildDwellSlider() {
        LinearLayout wrap = new LinearLayout(ctx);
        wrap.setOrientation(LinearLayout.VERTICAL);
        wrap.setBackground(GkUI.roundedBgBorder(ctx, C_CARD, C_BORDER, GkUI.R_CARD));
        wrap.setPadding(dp(16), dp(14), dp(16), dp(14));

        LinearLayout header = new LinearLayout(ctx);
        header.setOrientation(LinearLayout.HORIZONTAL);
        header.setGravity(Gravity.CENTER_VERTICAL);

        LinearLayout textSide = new LinearLayout(ctx);
        textSide.setOrientation(LinearLayout.VERTICAL);
        textSide.addView(txt(ctx, "Velocidade de reconhecimento", 14f, C_TEXT, true));
        textSide.addView(txt(ctx, "Tempo de espera para confirmar um gesto.", 12f, C_TEXT_SEC, false));
        header.addView(textSide, new LinearLayout.LayoutParams(0,
                LinearLayout.LayoutParams.WRAP_CONTENT, 1f));

        int currentMs = GestureKeySettings.getDwellDelayMs(ctx);

        int steps     = (currentMs - 200) / 50;
        TextView tvVal = txt(ctx, currentMs + "ms", 13f, C_ACCENT, true);
        tvVal.setGravity(Gravity.END);
        tvVal.setMinWidth(dp(56));
        header.addView(tvVal);

        wrap.addView(header, wrapW());
        wrap.addView(space(ctx, 10));

        LinearLayout scaleRow = new LinearLayout(ctx);
        scaleRow.setOrientation(LinearLayout.HORIZONTAL);
        TextView lFast = txt(ctx, "Rápido", 10f, C_TEXT_DIM, false);
        TextView lSlow = txt(ctx, "Lento", 10f, C_TEXT_DIM, false);
        lSlow.setGravity(Gravity.END);
        scaleRow.addView(lFast, new LinearLayout.LayoutParams(0,
                LinearLayout.LayoutParams.WRAP_CONTENT, 1f));
        scaleRow.addView(lSlow, new LinearLayout.LayoutParams(0,
                LinearLayout.LayoutParams.WRAP_CONTENT, 1f));
        wrap.addView(scaleRow, wrapW());
        wrap.addView(space(ctx, 2));

        android.widget.SeekBar seek = new android.widget.SeekBar(ctx);
        seek.setMax(20);
        seek.setProgress(Math.max(0, Math.min(20, steps)));
        seek.getThumb().setTint(C_ACCENT);
        seek.getProgressDrawable().setTint(C_ACCENT);
        seek.setOnSeekBarChangeListener(new android.widget.SeekBar.OnSeekBarChangeListener() {
            @Override public void onStartTrackingTouch(android.widget.SeekBar s) {}
            @Override public void onStopTrackingTouch(android.widget.SeekBar s) {}
            @Override public void onProgressChanged(android.widget.SeekBar s, int p, boolean user) {
                int ms = 200 + p * 50;
                tvVal.setText(ms + "ms");
                GestureKeySettings.setDwellDelayMs(ctx, ms);
            }
        });
        wrap.addView(seek, wrapW());
        return wrap;
    }

    private LinearLayout setupCard(TextView badge, String title, String desc,
                                   TextView chip, Button btn) {
        LinearLayout card = new LinearLayout(ctx);
        card.setOrientation(LinearLayout.VERTICAL);
        card.setBackground(GkUI.roundedBgBorder(ctx, C_CARD, C_BORDER, GkUI.R_CARD));
        card.setPadding(dp(16), dp(16), dp(16), dp(16));

        LinearLayout topRow = new LinearLayout(ctx);
        topRow.setOrientation(LinearLayout.HORIZONTAL);
        topRow.setGravity(Gravity.CENTER_VERTICAL);

        topRow.addView(badge);
        topRow.addView(spaceH(ctx, 12));

        LinearLayout textBlock = new LinearLayout(ctx);
        textBlock.setOrientation(LinearLayout.VERTICAL);

        LinearLayout titleRow = new LinearLayout(ctx);
        titleRow.setOrientation(LinearLayout.HORIZONTAL);
        titleRow.setGravity(Gravity.CENTER_VERTICAL);

        TextView titleTv = txt(ctx, title, 14f, C_TEXT, true);
        titleRow.addView(titleTv, new LinearLayout.LayoutParams(
                0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f));
        titleRow.addView(spaceH(ctx, 8));
        titleRow.addView(chip);

        textBlock.addView(titleRow, wrapW());
        textBlock.addView(space(ctx, 4));

        TextView descTv = txt(ctx, desc, 12f, C_TEXT_SEC, false);
        textBlock.addView(descTv, wrapW());

        topRow.addView(textBlock, new LinearLayout.LayoutParams(
                0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f));

        card.addView(topRow, wrapW());
        card.addView(space(ctx, 14));
        card.addView(btn, new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, dp(46)));

        return card;
    }

    private void applyStep(TextView badge, TextView chip, Button btn,
                           boolean done, String labelDone, String labelPending) {
        if (badge != null) {
            GkUI.stepBadge(ctx, done ? "✓" : badge.getText().toString(), done);

            android.graphics.drawable.GradientDrawable d =
                    new android.graphics.drawable.GradientDrawable();
            d.setShape(android.graphics.drawable.GradientDrawable.OVAL);
            if (done) {
                d.setColor(C_SUCCESS);
                badge.setText("✓");
                badge.setTextColor(android.graphics.Color.WHITE);
            } else {
                d.setColor(GkUI.C_ACCENT_DIM);
                d.setStroke(dp(2), GkUI.C_ACCENT);
            }
            badge.setBackground(d);
        }
        if (chip != null) {
            chip.setText(done ? labelDone : (labelPending != null ? labelPending : "Pendente"));
            chip.setTextColor(done ? C_SUCCESS : C_WARNING);
            int bg = done ? GkUI.C_ACCENT2_DIM : 0x33FFB300;
            chip.setBackground(GkUI.roundedBg(ctx, bg, GkUI.R_CHIP));
        }
        if (btn != null) {
            btn.setEnabled(!done);
            btn.setAlpha(done ? 0.35f : 1f);
        }
    }

    private boolean isImeEnabled() {
        String pkg = ctx.getPackageName();
        String enabled = Settings.Secure.getString(
                ctx.getContentResolver(), Settings.Secure.ENABLED_INPUT_METHODS);
        return !TextUtils.isEmpty(enabled) && enabled.contains(pkg);
    }

    private boolean isImeDefault() {
        String pkg = ctx.getPackageName();
        String def = Settings.Secure.getString(
                ctx.getContentResolver(), Settings.Secure.DEFAULT_INPUT_METHOD);
        return !TextUtils.isEmpty(def) && def.contains(pkg);
    }

    private boolean hasCameraPermission() {
        return ctx.checkSelfPermission(Manifest.permission.CAMERA)
                == PackageManager.PERMISSION_GRANTED;
    }

    private int dp(int v) { return GkUI.dp(ctx, v); }
}

final class PageColetar {
    private static final int TARGET_SAMPLES = 200;

    private final Activity        ctx;
    private final CollectorBridge bridge;
    private final Handler         handler;

    private TextView  tvServiceStatus, tvSelectedGesture, tvSampleCount, tvOutputPath;
    private Button    btnStartStop;
    private View      progressFill;
    private ScrollView rootView;

    private int     selectedGestureId = 0;
    private boolean isCollecting      = false;

    public interface StatusListener {
        void onCollectingChanged(boolean collecting);
    }

    public PageColetar(Activity ctx, CollectorBridge bridge, Handler handler) {
        this.ctx     = ctx;
        this.bridge  = bridge;
        this.handler = handler;
    }

    public View build() {
        rootView = new ScrollView(ctx);
        rootView.setBackgroundColor(C_BG);
        rootView.addView(buildContent());
        return rootView;
    }

    public void refresh() {
        if (tvServiceStatus == null) return;
        boolean alive = bridge.isServiceRunning();
        if (alive) {
            if (bridge.isCollecting()) {
                tvServiceStatus.setText("Coletando — faça o gesto!");
                tvServiceStatus.setTextColor(C_SUCCESS);
                updateSampleCount(bridge.getCurrentKpCount());
            } else {
                tvServiceStatus.setText("Pronto para coletar");
                tvServiceStatus.setTextColor(C_ACCENT2);
            }
        } else {
            tvServiceStatus.setText("Abra o GestureKey em algum campo de texto");
            tvServiceStatus.setTextColor(C_TEXT_DIM);
        }
        if (tvOutputPath != null && "—".equals(tvOutputPath.getText().toString())) {
            tvOutputPath.setText(bridge.getOutputPath());
        }
        isCollecting = bridge.isCollecting();
        updateCollectButton();
    }

    public void onProgress(int kpCount) {
        updateSampleCount(kpCount);
    }

    public void onStatusChanged(boolean running) {
        isCollecting = running;
        updateCollectButton();
        if (tvOutputPath != null) tvOutputPath.setText(bridge.getOutputPath());
    }

    private LinearLayout buildContent() {
        LinearLayout page = new LinearLayout(ctx);
        page.setOrientation(LinearLayout.VERTICAL);
        page.setPadding(dp(20), dp(20), dp(20), dp(32));

        LinearLayout svcCard = card(ctx);
        svcCard.addView(txt(ctx, "Status do serviço", 12f, C_TEXT_DIM, false), wrapW());
        tvServiceStatus = txt(ctx, "Verificando...", 14f, C_WARNING, true);
        tvServiceStatus.setPadding(0, dp(4), 0, 0);
        svcCard.addView(tvServiceStatus, wrapW());
        TextView hint = txt(ctx,
                "Dica: abra um bloco de notas e ative o GestureKey para que o motor inicie.",
                11f, C_TEXT_DIM, false);
        hint.setPadding(0, dp(6), 0, 0);
        svcCard.addView(hint, wrapW());
        page.addView(svcCard, wrapW());
        page.addView(space(ctx, 14));

        LinearLayout gestureCard = card(ctx);
        gestureCard.addView(txt(ctx, "Gesto a Coletar", 12f, C_TEXT_DIM, false), wrapW());

        LinearLayout pickerRow = new LinearLayout(ctx);
        pickerRow.setOrientation(LinearLayout.HORIZONTAL);
        pickerRow.setGravity(Gravity.CENTER_VERTICAL);
        pickerRow.setPadding(0, dp(10), 0, dp(10));

        Button prev = iconBtn(ctx, "‹");
        prev.setOnClickListener(v -> {
            selectedGestureId = (selectedGestureId - 1 + GESTURE_NAMES.length) % GESTURE_NAMES.length;
            updateGesturePicker();
        });
        pickerRow.addView(prev, new LinearLayout.LayoutParams(dp(44), dp(44)));

        LinearLayout display = new LinearLayout(ctx);
        display.setOrientation(LinearLayout.VERTICAL);
        display.setGravity(Gravity.CENTER);
        display.setPadding(dp(8), 0, dp(8), 0);

        tvSelectedGesture = txt(ctx, GESTURE_NAMES[0], 18f, C_TEXT, true);
        tvSelectedGesture.setGravity(Gravity.CENTER);
        display.addView(tvSelectedGesture, wrapW());

        TextView gestureIdLabel = txt(ctx, "ID: 0 / 34", 11f, C_TEXT_DIM, false);
        gestureIdLabel.setGravity(Gravity.CENTER);
        gestureIdLabel.setTag("gesture_id_label");
        display.addView(gestureIdLabel, wrapW());
        pickerRow.addView(display, new LinearLayout.LayoutParams(0,
                LinearLayout.LayoutParams.WRAP_CONTENT, 1f));

        Button next = iconBtn(ctx, "›");
        next.setOnClickListener(v -> {
            selectedGestureId = (selectedGestureId + 1) % GESTURE_NAMES.length;
            updateGesturePicker();
        });
        pickerRow.addView(next, new LinearLayout.LayoutParams(dp(44), dp(44)));
        gestureCard.addView(pickerRow, wrapW());

        TextView tip = txt(ctx, getGestureTip(0), 11f, C_TEXT_DIM, false);
        tip.setTag("gesture_tip");
        tip.setPadding(0, 0, 0, dp(4));
        gestureCard.addView(tip, wrapW());
        page.addView(gestureCard, wrapW());
        page.addView(space(ctx, 14));

        LinearLayout progCard = card(ctx);
        progCard.addView(txt(ctx, "Amostras Coletadas", 12f, C_TEXT_DIM, false), wrapW());

        LinearLayout countRow = new LinearLayout(ctx);
        countRow.setOrientation(LinearLayout.HORIZONTAL);
        countRow.setGravity(Gravity.CENTER_VERTICAL);
        countRow.setPadding(0, dp(8), 0, dp(8));
        tvSampleCount = txt(ctx, "0", 36f, C_ACCENT2, true);
        tvSampleCount.setGravity(Gravity.CENTER_VERTICAL);
        countRow.addView(tvSampleCount);
        TextView suffix = txt(ctx, " / " + TARGET_SAMPLES + " amostras", 13f, C_TEXT_DIM, false);
        suffix.setGravity(Gravity.CENTER_VERTICAL);
        countRow.addView(suffix);
        progCard.addView(countRow, wrapW());

        EditText etNota = new EditText(ctx);
        etNota.setHint("Anotação...");
        etNota.setTextSize(android.util.TypedValue.COMPLEX_UNIT_SP, 11f);
        etNota.setTextColor(C_TEXT);
        etNota.setHintTextColor(C_TEXT_DIM);
        etNota.setBackground(GkUI.roundedBgBorder(ctx, C_CARD, C_BORDER, 6));
        etNota.setPadding(dp(8), dp(4), dp(8), dp(4));
        etNota.setInputType(InputType.TYPE_CLASS_TEXT);
        etNota.setSingleLine(true);
        LinearLayout.LayoutParams etLp = new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                LinearLayout.LayoutParams.WRAP_CONTENT);
        etLp.setMargins(0, dp(2), 0, dp(6));
        progCard.addView(etNota, etLp);

        FrameLayout barContainer = new FrameLayout(ctx);
        View barBg = new View(ctx);
        barBg.setBackground(GkUI.roundedBg(ctx, C_BORDER, 4));
        barContainer.addView(barBg, new FrameLayout.LayoutParams(
                FrameLayout.LayoutParams.MATCH_PARENT, dp(8)));
        progressFill = new View(ctx);
        progressFill.setBackground(GkUI.roundedBg(ctx, C_ACCENT2, 4));
        barContainer.addView(progressFill, new FrameLayout.LayoutParams(0, dp(8)));
        progCard.addView(barContainer, new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, dp(8)));

        TextView targetHint = txt(ctx,
                "Meta: " + TARGET_SAMPLES + " amostras por gesto para boa precisao",
                11f, C_TEXT_DIM, false);
        targetHint.setPadding(0, dp(8), 0, 0);
        progCard.addView(targetHint, wrapW());
        page.addView(progCard, wrapW());
        page.addView(space(ctx, 14));

        btnStartStop = actionBtn(ctx, "INICIAR COLETA", C_ACCENT2);
        btnStartStop.setTextSize(android.util.TypedValue.COMPLEX_UNIT_SP, 15f);
        btnStartStop.setOnClickListener(v -> toggleCollection());
        page.addView(btnStartStop, new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, dp(52)));
        page.addView(space(ctx, 14));

        LinearLayout pathCard = card(ctx);
        pathCard.addView(txt(ctx, "Arquivo de saida", 12f, C_TEXT_DIM, false), wrapW());
        tvOutputPath = txt(ctx, "—", 11f, C_TEXT, false);
        tvOutputPath.setPadding(0, dp(4), 0, 0);
        pathCard.addView(tvOutputPath, wrapW());
        pathCard.addView(txt(ctx,
                "Transfira keypoint.csv para o PC apos coletar todos os gestos.",
                11f, C_TEXT_DIM, false), wrapW());
        page.addView(pathCard, wrapW());
        page.addView(space(ctx, 14));

        page.addView(buildQuickGuide());
        return page;
    }

    private void toggleCollection() {
        if (isCollecting) {
            bridge.stopCollecting();
            isCollecting = false;
        } else {
            if (!bridge.isServiceRunning()) {
                tvServiceStatus.setText("Abra o GestureKey em algum campo de texto primeiro");
                tvServiceStatus.setTextColor(C_DANGER);
                return;
            }
            bridge.startCollecting(selectedGestureId);
            isCollecting = true;
        }
        updateCollectButton();
    }

    private void updateCollectButton() {
        if (btnStartStop == null) return;
        if (isCollecting) {
            btnStartStop.setText("PARAR COLETA");
            btnStartStop.setBackgroundColor(C_DANGER);
        } else {
            btnStartStop.setText("INICIAR COLETA");
            btnStartStop.setBackgroundColor(C_ACCENT2);
        }
    }

    private void updateGesturePicker() {
        if (tvSelectedGesture == null) return;
        tvSelectedGesture.setText(GESTURE_NAMES[selectedGestureId]);
        if (rootView != null) {
            View idLbl = rootView.findViewWithTag("gesture_id_label");
            if (idLbl instanceof TextView)
                ((TextView) idLbl).setText("ID: " + selectedGestureId + " / " + (GESTURE_NAMES.length-1));
            View tipView = rootView.findViewWithTag("gesture_tip");
            if (tipView instanceof TextView)
                ((TextView) tipView).setText(getGestureTip(selectedGestureId));
        }
        if (isCollecting) {
            bridge.startCollecting(selectedGestureId);
        }
    }

    private void updateSampleCount(int count) {
        if (tvSampleCount == null) return;
        tvSampleCount.setText(String.valueOf(count));
        if (progressFill != null) {
            float ratio = Math.min(1f, (float) count / TARGET_SAMPLES);
            progressFill.post(() -> {
                int parentW = ((View) progressFill.getParent()).getWidth();
                progressFill.getLayoutParams().width = (int)(parentW * ratio);
                progressFill.requestLayout();
                int color = ratio < 0.5f ? C_DANGER : (ratio < 1f ? C_WARNING : C_SUCCESS);
                progressFill.setBackground(GkUI.roundedBg(ctx, color, 4));
            });
        }
    }

    private LinearLayout buildQuickGuide() {
        LinearLayout c = card(ctx);
        c.addView(txt(ctx, "Como coletar", 13f, C_TEXT, true), wrapW());
        c.addView(space(ctx, 8));
        String[][] steps = {
                {"1","Abra um campo de texto","Ex: bloco de notas, busca do Google"},
                {"2","Ative o GestureKey","O motor deve estar rodando (veja Status acima)"},
                {"3","Selecione um gesto","Use < > para escolher o ID do gesto"},
                {"4","Pressione INICIAR","Faca o gesto repetidamente na camera"},
                {"5","Varie a posicao","Incline a mao, mude a distancia, ilumine diferente"},
                {"6","Pressione PARAR","Repita para os 35 gestos"},
                {"7","Transfira o CSV","Leve keypoint.csv para o PC -> Colab"},
        };
        for (String[] step : steps) {
            LinearLayout row = new LinearLayout(ctx);
            row.setOrientation(LinearLayout.HORIZONTAL);
            row.setPadding(0, dp(5), 0, dp(5));
            row.setGravity(Gravity.TOP);
            TextView num = txt(ctx, step[0] + ".", 12f, C_ACCENT2, true);
            num.setMinWidth(dp(20));
            row.addView(num);
            LinearLayout col = new LinearLayout(ctx);
            col.setOrientation(LinearLayout.VERTICAL);
            col.addView(txt(ctx, step[1], 12f, C_TEXT, true), wrapW());
            col.addView(txt(ctx, step[2], 11f, C_TEXT_DIM, false), wrapW());
            row.addView(col, new LinearLayout.LayoutParams(0,
                    LinearLayout.LayoutParams.WRAP_CONTENT, 1f));
            c.addView(row, wrapW());
        }
        return c;
    }

    private static String getGestureTip(int id) {
        switch (id) {
            case 0: return "Mao completamente aberta, dedos estendidos";
            case 1: return "Todos os dedos fechados em punho";
            case 2: return "Polegar para cima, outros fechados";
            case 3: return "Polegar para baixo, outros fechados";
            case 4: return "Indicador apontando, outros fechados";
            case 5: return "Indicador e medio estendidos (V da vitoria)";
            case 6: return "Indicador, medio e anelar estendidos";
            case 7: return "Indicador, medio, anelar e minimo estendidos";
            case 8: return "Polegar e indicador pincados (outros fechados)";
            case 9: return "Polegar e medio pincados (outros fechados)";
            case 10: return "Polegar e indicador formam circulo (OK)";
            case 11: return "Indicador e minimo estendidos (chifres)";
            case 12: return "Polegar e minimo estendidos (telefone)";
            case 13: return "Polegar, indicador e minimo estendidos";
            case 14: return "Polegar, indicador e minimo, bem abertos";
            case 15: return "Indicador apontando para cima";
            case 16: return "Indicador apontando para baixo";
            case 17: return "Indicador apontando para esquerda";
            case 18: return "Indicador apontando para direita";
            case 19: return "Movimento de varredura para esquerda";
            case 20: return "Movimento de varredura para direita";
            case 21: return "Polegar apontando para esquerda";
            case 22: return "Polegar apontando para direita";
            case 23: return "Todos os dedos levemente curvados (garra)";
            case 24: return "Indicador e medio cruzados";
            case 25: return "Polegar e indicador (pistola)";
            case 26: return "Indicador e medio juntos e fechados (coelho)";
            case 27: return "Polegar, indicador e medio estendidos";
            case 28: return "Polegar e minimo horizontais (surfista)";
            case 29: return "Apenas o dedo medio estendido";
            case 30: return "Apenas o anelar estendido";
            case 31: return "Apenas o minimo estendido";
            case 32: return "Todos os dedos meio dobrados";
            case 33: return "Pulso inclinado para a esquerda";
            case 34: return "Pulso inclinado para a direita";
            default: return "";
        }
    }

    private int dp(int v) { return GkUI.dp(ctx, v); }
}

final class PageEditor {
    private final Activity ctx;
    private final Handler  handler;

    private LinearLayout editorList;
    private TextView     tvEditorStatus;

    public PageEditor(Activity ctx, Handler handler) {
        this.ctx     = ctx;
        this.handler = handler;
    }

    public View build() {
        LinearLayout outer = new LinearLayout(ctx);
        outer.setOrientation(LinearLayout.VERTICAL);
        outer.setBackgroundColor(C_BG);

        LinearLayout header = new LinearLayout(ctx);
        header.setOrientation(LinearLayout.VERTICAL);
        header.setBackgroundColor(C_SURFACE);
        header.setPadding(dp(16), dp(14), dp(16), dp(10));

        header.addView(txt(ctx, "Editor de Gestos & Palma", 16f, C_TEXT, true), wrapW());
        TextView sub = txt(ctx,
                "Toque em qualquer celula para editar. Aplica sem recompilar.", 11f, C_TEXT_DIM, false);
        sub.setPadding(0, dp(2), 0, dp(8));
        header.addView(sub, wrapW());

        tvEditorStatus = txt(ctx, "", 11f, C_SUCCESS, false);
        tvEditorStatus.setGravity(Gravity.CENTER);
        header.addView(tvEditorStatus, wrapW());

        LinearLayout resetRow = new LinearLayout(ctx);
        resetRow.setOrientation(LinearLayout.HORIZONTAL);
        resetRow.setGravity(Gravity.END);
        resetRow.setPadding(0, dp(4), 0, 0);
        Button btnReset = actionBtn(ctx, "Restaurar padrao", C_DANGER);
        btnReset.setTextSize(android.util.TypedValue.COMPLEX_UNIT_SP, 11f);
        btnReset.setOnClickListener(v -> confirmReset());
        resetRow.addView(btnReset, new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.WRAP_CONTENT, dp(36)));
        header.addView(resetRow, wrapW());
        outer.addView(header, wrapW());

        LinearLayout tabBar = new LinearLayout(ctx);
        tabBar.setOrientation(LinearLayout.HORIZONTAL);
        tabBar.setBackgroundColor(C_SURFACE);

        TextView tabGestos = buildInnerTab("⊠  Gestos", true);
        TextView tabPalma  = buildInnerTab("◎  Palma",  false);
        tabBar.addView(tabGestos, new LinearLayout.LayoutParams(0,
                LinearLayout.LayoutParams.WRAP_CONTENT, 1f));
        tabBar.addView(tabPalma, new LinearLayout.LayoutParams(0,
                LinearLayout.LayoutParams.WRAP_CONTENT, 1f));
        outer.addView(tabBar, wrapW());

        FrameLayout contentFrame = new FrameLayout(ctx);

        LinearLayout gestosPanel = new LinearLayout(ctx);
        gestosPanel.setOrientation(LinearLayout.VERTICAL);
        gestosPanel.addView(buildColumnHeader());
        ScrollView gestosScroll = new ScrollView(ctx);
        editorList = new LinearLayout(ctx);
        editorList.setOrientation(LinearLayout.VERTICAL);
        gestosScroll.addView(editorList, wrapW());
        gestosPanel.addView(gestosScroll, new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, 0, 1f));
        gestosPanel.setLayoutParams(new FrameLayout.LayoutParams(
                FrameLayout.LayoutParams.MATCH_PARENT,
                FrameLayout.LayoutParams.MATCH_PARENT));
        contentFrame.addView(gestosPanel);

        View palmaPanel = buildPalmEditorPanel();
        FrameLayout.LayoutParams palmLp = new FrameLayout.LayoutParams(
                FrameLayout.LayoutParams.MATCH_PARENT,
                FrameLayout.LayoutParams.MATCH_PARENT);
        palmaPanel.setLayoutParams(palmLp);
        palmaPanel.setVisibility(View.GONE);
        contentFrame.addView(palmaPanel);

        outer.addView(contentFrame, new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, 0, 1f));

        tabGestos.setOnClickListener(v -> {
            gestosPanel.setVisibility(View.VISIBLE);
            palmaPanel.setVisibility(View.GONE);
            tabGestos.setTextColor(C_WARNING);
            tabGestos.setBackgroundColor(C_EDITOR_HEADER);
            tabPalma.setTextColor(C_TEXT_DIM);
            tabPalma.setBackgroundColor(C_SURFACE);
        });
        tabPalma.setOnClickListener(v -> {
            gestosPanel.setVisibility(View.GONE);
            palmaPanel.setVisibility(View.VISIBLE);
            tabGestos.setTextColor(C_TEXT_DIM);
            tabGestos.setBackgroundColor(C_SURFACE);
            tabPalma.setTextColor(C_WARNING);
            tabPalma.setBackgroundColor(C_EDITOR_HEADER);
            refreshPalmGrid((LinearLayout) palmaPanel.findViewWithTag("palm_grid"));
        });

        return outer;
    }

    private TextView buildInnerTab(String label, boolean active) {
        TextView tv = txt(ctx, label, 12f, active ? C_WARNING : C_TEXT_DIM, true);
        tv.setGravity(Gravity.CENTER);
        tv.setPadding(0, dp(10), 0, dp(10));
        tv.setBackgroundColor(active ? C_EDITOR_HEADER : C_SURFACE);
        return tv;
    }

    public void refresh() {
        if (editorList == null) return;
        editorList.removeAllViews();

        org.json.JSONArray gestures = loadGesturesArray();

        for (int i = 0; i < GESTURE_NAMES.length; i++) {
            String name = GESTURE_NAMES[i];
            String base = "—", num = "—", sym = "—", tier = "CHAR";

            if (gestures != null) {
                for (int j = 0; j < gestures.length(); j++) {
                    try {
                        org.json.JSONObject g = gestures.getJSONObject(j);
                        if (g.optInt("id", -1) == i) {
                            tier = g.optString("tier", "CHAR");
                            base = fmt(g.optString("base", "NONE"));
                            num  = fmt(g.optString("num",  "null"));
                            sym  = fmt(g.optString("sym",  "null"));
                            break;
                        }
                    } catch (org.json.JSONException ignored) {}
                }
            }

            boolean isControl = "CONTROL".equals(tier);
            final int    gid   = i;
            final String gname = name;
            final String ft = tier, fb = base, fn = num, fs = sym;

            LinearLayout row = new LinearLayout(ctx);
            row.setOrientation(LinearLayout.HORIZONTAL);
            row.setBackgroundColor(i % 2 == 0 ? C_EDITOR_ROW : C_EDITOR_ROW_ALT);
            row.setPadding(dp(8), dp(1), dp(8), dp(1));

            LinearLayout nameCell = new LinearLayout(ctx);
            nameCell.setOrientation(LinearLayout.VERTICAL);
            nameCell.setPadding(0, dp(6), dp(4), dp(6));
            nameCell.setLayoutParams(new LinearLayout.LayoutParams(0,
                    LinearLayout.LayoutParams.WRAP_CONTENT, 2.5f));
            nameCell.addView(txt(ctx, name, 11f, C_TEXT, true), wrapW());
            nameCell.addView(txt(ctx, tier, 9f, tierColor(tier), false), wrapW());
            row.addView(nameCell);

            row.addView(editableCell(base, isControl ? C_CELL_CTRL : cellColor(base), isControl,
                    () -> openCellEditor(gname, gid, "base", fb, ft)));
            row.addView(editableCell(num, isControl ? C_CELL_CTRL : cellColor(num), isControl,
                    () -> openCellEditor(gname, gid, "num", fn, ft)));
            row.addView(editableCell(sym, isControl ? C_CELL_CTRL : cellColor(sym), isControl,
                    () -> openCellEditor(gname, gid, "sym", fs, ft)));

            editorList.addView(row, wrapW());
            View sep = new View(ctx);
            sep.setBackgroundColor(0x22FFFFFF);
            editorList.addView(sep, new LinearLayout.LayoutParams(
                    LinearLayout.LayoutParams.MATCH_PARENT, 1));
        }
    }

    private View buildPalmEditorPanel() {
        LinearLayout panel = new LinearLayout(ctx);
        panel.setOrientation(LinearLayout.VERTICAL);
        panel.setBackgroundColor(C_BG);
        panel.addView(buildPalmColumnHeader());
        LinearLayout grid = new LinearLayout(ctx);
        grid.setOrientation(LinearLayout.VERTICAL);
        grid.setTag("palm_grid");
        ScrollView scroll = new ScrollView(ctx);
        scroll.addView(grid, wrapW());
        panel.addView(scroll, new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, 0, 1f));
        return panel;
    }

    private LinearLayout buildPalmColumnHeader() {
        LinearLayout row = new LinearLayout(ctx);
        row.setOrientation(LinearLayout.HORIZONTAL);
        row.setBackgroundColor(C_EDITOR_HEADER);
        row.setPadding(dp(8), dp(6), dp(8), dp(6));
        row.addView(headerCell("ROW",    1.4f));
        row.addView(headerCell("INDEX",  1f));
        row.addView(headerCell("MIDDLE", 1f));
        row.addView(headerCell("RING",   1f));
        row.addView(headerCell("PINKY",  1f));
        return row;
    }

    private static final String[] PALM_ROW_LABELS = {"TIP","DIP","PIP","MCP","PALM"};

    private void refreshPalmGrid(LinearLayout grid) {
        if (grid == null) return;
        grid.removeAllViews();
        GestureKeyboardService svc    = CollectorBridge.getService();
        PalmKeyboardLayout     layout = (svc != null) ? svc.getPalmKeyboardLayout() : null;
        if (layout == null) layout = new PalmKeyboardLayout(ctx);
        for (int row = 0; row < 5; row++) {
            LinearLayout rowView = new LinearLayout(ctx);
            rowView.setOrientation(LinearLayout.HORIZONTAL);
            rowView.setBackgroundColor(row % 2 == 0 ? C_EDITOR_ROW : C_EDITOR_ROW_ALT);
            rowView.setPadding(dp(8), dp(1), dp(8), dp(1));
            TextView rowLabel = txt(ctx, PALM_ROW_LABELS[row], 10f, C_TEXT_DIM, true);
            rowLabel.setGravity(Gravity.CENTER);
            rowLabel.setPadding(dp(2), dp(8), dp(2), dp(8));
            rowView.addView(rowLabel, new LinearLayout.LayoutParams(0,
                    LinearLayout.LayoutParams.MATCH_PARENT, 1.4f));
            final PalmKeyboardLayout fLayout = layout;
            for (int finger = 0; finger < 4; finger++) {
                PalmKeyboardLayout.PalmZone zone = layout.getZone(finger, row);
                String label = (zone != null) ? zone.labelBase : "?";
                int    color = palmCellColor(label);
                final PalmKeyboardLayout.PalmZone fZone = zone;
                View cell = editableCell(label, color, false,
                        () -> openPalmZoneEditor(fZone, fLayout, grid));
                rowView.addView(cell);
            }
            grid.addView(rowView, wrapW());
            View sep = new View(ctx);
            sep.setBackgroundColor(0x22FFFFFF);
            grid.addView(sep, new LinearLayout.LayoutParams(
                    LinearLayout.LayoutParams.MATCH_PARENT, 1));
        }
    }

    private int palmCellColor(String label) {
        if (label == null || label.isEmpty()) return C_CELL_NONE;
        switch (label) {
            case "SPC": case "⌫": case "ENT": case "SHF":
            case "CAP": case "NUM": case "SYM": case "BSE":
                return C_CELL_CMD;
        }
        return (label.length() == 1) ? C_CELL_CHAR : C_CELL_NONE;
    }

    private void openPalmZoneEditor(PalmKeyboardLayout.PalmZone zone,
                                     PalmKeyboardLayout layout, LinearLayout grid) {
        if (zone == null) return;
        AlertDialog.Builder dlg = new AlertDialog.Builder(ctx);
        dlg.setTitle("Zona " + zone.id + " [f" + zone.finger + " r" + zone.row + "]"
                + "  base=" + zone.labelBase);
        LinearLayout content = new LinearLayout(ctx);
        content.setOrientation(LinearLayout.VERTICAL);
        content.setPadding(dp(20), dp(8), dp(20), dp(4));
        String[] layerNames = {"BASE", "SHIFT", "NUM"};
        String[] curLabels  = {zone.labelBase, zone.labelShift, zone.labelNum};
        EditText[] edits = new EditText[3];
        for (int i = 0; i < 3; i++) {
            content.addView(txt(ctx, "Layer " + layerNames[i] + ":", 11f, C_TEXT_DIM, false), wrapW());
            EditText et = new EditText(ctx);
            et.setText(curLabels[i]);
            et.setHint("letra ou: SPC ⌫ ENT SHF CAP NUM");
            et.setInputType(android.text.InputType.TYPE_CLASS_TEXT);
            et.setSelectAllOnFocus(true);
            content.addView(et, wrapW());
            edits[i] = et;
            content.addView(space(ctx, 6));
        }

        content.addView(txt(ctx, "Sugestões rápidas (BASE):", 11f, C_TEXT_DIM, false), wrapW());
        String[] sugs = {"SPC","⌫","ENT","SHF","CAP","NUM","a","e","i","o","u","s","n","r","t","l"};
        LinearLayout sugRow = null;
        for (int i = 0; i < sugs.length; i++) {
            if (i % 4 == 0) {
                sugRow = new LinearLayout(ctx); sugRow.setOrientation(LinearLayout.HORIZONTAL);
                sugRow.setPadding(0, dp(2), 0, dp(2));
                content.addView(sugRow, wrapW());
            }
            final String sug = sugs[i];
            Button chip = new Button(ctx);
            chip.setText(sug); chip.setAllCaps(false);
            chip.setTextSize(android.util.TypedValue.COMPLEX_UNIT_SP, 10f);
            chip.setBackgroundColor(C_BORDER); chip.setTextColor(android.graphics.Color.WHITE);
            chip.setPadding(dp(6), dp(2), dp(6), dp(2));
            LinearLayout.LayoutParams chipLp = new LinearLayout.LayoutParams(
                    0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f);
            chipLp.setMargins(dp(1), 0, dp(1), 0);
            chip.setLayoutParams(chipLp);
            chip.setOnClickListener(v -> edits[0].setText(sug));
            sugRow.addView(chip);
        }
        dlg.setView(content);
        dlg.setPositiveButton("Salvar", (d, w) -> {
            String lb = edits[0].getText().toString().trim();
            String ls = edits[1].getText().toString().trim();
            String ln = edits[2].getText().toString().trim();
            if (lb.isEmpty()) lb = zone.labelBase;
            if (ls.isEmpty()) ls = zone.labelShift;
            if (ln.isEmpty()) ln = zone.labelNum;
            savePalmOverride(zone, lb, ls, ln, layout, grid);
        });
        dlg.setNegativeButton("Cancelar", null);
        dlg.show();
    }

    private void savePalmOverride(PalmKeyboardLayout.PalmZone zone,
                                   String lb, String ls, String ln,
                                   PalmKeyboardLayout layout, LinearLayout grid) {
        try {
            java.io.File userFile = new java.io.File(ctx.getFilesDir(), "palm_layout_user.json");
            org.json.JSONObject root;
            if (userFile.exists()) {
                StringBuilder sb = new StringBuilder();
                try (java.io.BufferedReader r = new java.io.BufferedReader(
                        new java.io.FileReader(userFile))) {
                    String line; while ((line = r.readLine()) != null) sb.append(line);
                }
                root = new org.json.JSONObject(sb.toString());
            } else {
                root = buildPalmLayoutJson(layout);
            }
            org.json.JSONArray arr = root.optJSONArray("zones");
            if (arr != null) {
                for (int i = 0; i < arr.length(); i++) {
                    org.json.JSONObject z = arr.getJSONObject(i);
                    if (z.optInt("id", -1) == zone.id) {
                        z.put("labelBase", lb); z.put("labelShift", ls); z.put("labelNum", ln);
                        arr.put(i, z); break;
                    }
                }
            }
            try (java.io.FileWriter w = new java.io.FileWriter(userFile)) { w.write(root.toString(2)); }
            layout.reload(ctx);
            GestureKeyboardService svc = CollectorBridge.getService();
            if (svc != null) {
                PalmKeyboardLayout svcLayout = svc.getPalmKeyboardLayout();
                if (svcLayout != null) svcLayout.reload(ctx);
                showStatus("Salvo e aplicado ao vivo!", C_SUCCESS);
            } else {
                showStatus("Salvo. Reabra o teclado para aplicar.", C_WARNING);
            }
            refreshPalmGrid(grid);
        } catch (Exception e) {
            showStatus("Erro ao salvar: " + e.getMessage(), C_DANGER);
        }
    }

    private org.json.JSONObject buildPalmLayoutJson(PalmKeyboardLayout layout) {
        try {
            org.json.JSONArray arr = new org.json.JSONArray();
            for (PalmKeyboardLayout.PalmZone z : layout.getZones()) {
                org.json.JSONObject obj = new org.json.JSONObject();
                obj.put("id", z.id); obj.put("finger", z.finger); obj.put("row", z.row);
                obj.put("labelBase", z.labelBase); obj.put("labelShift", z.labelShift);
                obj.put("labelNum", z.labelNum);
                obj.put("centroidX", z.centroidX); obj.put("centroidY", z.centroidY);
                obj.put("halfW", z.halfW); obj.put("halfH", z.halfH);
                obj.put("anchorLandmark", z.anchorLandmark);
                arr.put(obj);
            }
            org.json.JSONObject root = new org.json.JSONObject();
            root.put("zones", arr);
            return root;
        } catch (org.json.JSONException e) { return new org.json.JSONObject(); }
    }

    private LinearLayout buildColumnHeader() {
        LinearLayout row = new LinearLayout(ctx);
        row.setOrientation(LinearLayout.HORIZONTAL);
        row.setBackgroundColor(C_EDITOR_HEADER);
        row.setPadding(dp(8), dp(6), dp(8), dp(6));
        row.addView(headerCell("GESTO", 2.5f));
        row.addView(headerCell("BASE",  1f));
        row.addView(headerCell("NUM",   1f));
        row.addView(headerCell("SYM",   1f));
        return row;
    }

    private TextView headerCell(String text, float weight) {
        TextView tv = txt(ctx, text, 10f, C_TEXT_DIM, true);
        tv.setGravity(Gravity.CENTER);
        tv.setPadding(dp(4), 0, dp(4), 0);
        tv.setLayoutParams(new LinearLayout.LayoutParams(0,
                LinearLayout.LayoutParams.WRAP_CONTENT, weight));
        return tv;
    }

    private View editableCell(String value, int color, boolean disabled, Runnable onClick) {
        TextView tv = txt(ctx, value, 12f, disabled ? C_TEXT_DIM : Color.WHITE, !disabled);
        tv.setGravity(Gravity.CENTER);
        tv.setPadding(dp(2), dp(8), dp(2), dp(8));
        tv.setBackgroundColor(color);
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                0, LinearLayout.LayoutParams.MATCH_PARENT, 1f);
        lp.setMargins(dp(2), dp(3), dp(2), dp(3));
        tv.setLayoutParams(lp);
        if (!disabled) tv.setOnClickListener(v -> onClick.run());
        return tv;
    }

    private void openCellEditor(String gname, int gid, String layer,
                                String current, String tier) {
        if ("CONTROL".equals(tier)) {
            showStatus("Gestos CONTROL nao sao editaveis.", C_TEXT_DIM);
            return;
        }
        String[] suggestions = suggestionsFor(tier, layer);

        AlertDialog.Builder dlg = new AlertDialog.Builder(ctx);
        dlg.setTitle(gname + " · " + layer.toUpperCase());

        LinearLayout content = new LinearLayout(ctx);
        content.setOrientation(LinearLayout.VERTICAL);
        content.setPadding(dp(20), dp(8), dp(20), dp(4));

        EditText edit = new EditText(ctx);
        edit.setText(current.equals("—") ? "" : current);
        edit.setHint("letra, numero ou comando (ex: BACKSPACE)");
        edit.setInputType(InputType.TYPE_CLASS_TEXT);
        edit.setSelectAllOnFocus(true);
        content.addView(edit, wrapW());

        TextView sugLabel = txt(ctx, "Sugestoes:", 11f, C_TEXT_DIM, false);
        sugLabel.setPadding(0, dp(12), 0, dp(4));
        content.addView(sugLabel, wrapW());

        LinearLayout sugRow = null;
        for (int i = 0; i < suggestions.length; i++) {
            if (i % 3 == 0) {
                sugRow = new LinearLayout(ctx);
                sugRow.setOrientation(LinearLayout.HORIZONTAL);
                sugRow.setPadding(0, dp(2), 0, dp(2));
                content.addView(sugRow, wrapW());
            }
            final String sug = suggestions[i];
            Button chip = new Button(ctx);
            chip.setText(sug);
            chip.setAllCaps(false);
            chip.setTextSize(android.util.TypedValue.COMPLEX_UNIT_SP, 11f);
            chip.setBackgroundColor(C_BORDER);
            chip.setTextColor(Color.WHITE);
            chip.setPadding(dp(8), dp(4), dp(8), dp(4));
            LinearLayout.LayoutParams chipLp = new LinearLayout.LayoutParams(
                    0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f);
            chipLp.setMargins(dp(2), 0, dp(2), 0);
            chip.setLayoutParams(chipLp);
            chip.setOnClickListener(v -> edit.setText(sug));
            sugRow.addView(chip);
        }

        dlg.setView(content);
        dlg.setPositiveButton("Salvar", (d, w) -> {
            String v = edit.getText().toString().trim();
            if (v.isEmpty()) v = "NONE";
            saveOverride(gname, layer, v);
        });
        dlg.setNegativeButton("Cancelar", null);
        dlg.show();
    }

    private void saveOverride(String gname, String layer, String value) {
        boolean ok = GestureConfig.setUserOverride(ctx, gname, layer, value);
        if (!ok) { showStatus("Erro ao salvar.", C_DANGER); return; }

        GestureKeyboardService svc = CollectorBridge.getService();
        GestureDispatcher d = (svc != null) ? svc.getDispatcher() : null;
        if (d != null) {
            d.reloadConfig(ctx);
            showStatus("Salvo e aplicado ao vivo!", C_SUCCESS);
        } else {
            showStatus("Salvo. Reabra o teclado para aplicar.", C_WARNING);
        }
        refresh();
    }

    private void confirmReset() {
        new AlertDialog.Builder(ctx)
                .setTitle("Restaurar padrao")
                .setMessage("Remove todos os seus overrides e volta para o gestures.json original do APK.")
                .setPositiveButton("Restaurar", (d, w) -> {
                    GestureConfig.resetToDefaults(ctx);
                    GestureKeyboardService svc = CollectorBridge.getService();
                    { GestureDispatcher d2 = (svc != null) ? svc.getDispatcher() : null; if (d2 != null) d2.reloadConfig(ctx); }
                    refresh();
                    showStatus("Restaurado para o padrao.", C_ACCENT2);
                })
                .setNegativeButton("Cancelar", null)
                .show();
    }

    private void showStatus(String msg, int color) {
        if (tvEditorStatus == null) return;
        tvEditorStatus.setText(msg);
        tvEditorStatus.setTextColor(color);
        handler.postDelayed(() -> { if (tvEditorStatus != null) tvEditorStatus.setText(""); }, 4000);
    }

    private org.json.JSONArray loadGesturesArray() {
        try {
            return new org.json.JSONObject(GestureConfig.exportJson(ctx)).optJSONArray("gestures");
        } catch (org.json.JSONException e) { return null; }
    }

    private String fmt(String raw) {
        if (raw == null || raw.isEmpty() || raw.equalsIgnoreCase("null")) return "^BASE";
        if (raw.equalsIgnoreCase("NONE")) return "—";
        if (raw.length() == 1) return raw;
        switch (raw.toUpperCase()) {
            case "SPACE":         return "SPC";
            case "BACKSPACE":     return "<-";
            case "BACKSPACE_WORD":return "<-W";
            case "ENTER":         return "OK";
            case "SHIFT":         return "SHF";
            case "CAPS_LOCK":     return "CAP";
            case "NUM_MODE":      return "123";
            case "SYM_MODE":      return "!@#";
            case "BASE_MODE":     return "ABC";
            case "SELECT_ALL":    return "SEL";
            case "COPY":          return "CPY";
            case "PASTE":         return "PST";
            case "CUT":           return "CUT";
            default: return raw.length() > 5 ? raw.substring(0, 5) : raw;
        }
    }

    private int cellColor(String v) {
        if (v == null || v.equals("—") || v.equals("^BASE")) return C_CELL_NONE;
        if (v.length() == 1 || v.equals("SPC")) return C_CELL_CHAR;
        return C_CELL_CMD;
    }

    private int tierColor(String tier) {
        switch (tier) {
            case "CONTROL": return 0xFF4A90E2;
            case "COMMAND": return 0xFFFF6B6B;
            case "MODE":    return 0xFFFFD740;
            default:        return C_TEXT_DIM;
        }
    }

    private String[] suggestionsFor(String tier, String layer) {
        if ("COMMAND".equals(tier))
            return new String[]{"BACKSPACE","BACKSPACE_WORD","SPACE","ENTER","PASTE","COPY","CUT","NONE"};
        if ("MODE".equals(tier))
            return new String[]{"SHIFT","CAPS_LOCK","NUM_MODE","SYM_MODE","BASE_MODE","NONE"};
        if ("num".equals(layer))
            return new String[]{"0","1","2","3","4","5","6","7","8","9","+","-","*","/","=","(",")",".","NONE"};
        if ("sym".equals(layer))
            return new String[]{"@","#","$","%","&","!","?",".",",",";",":","\"","'","(",")","{","}","[","]","NONE"};
        return new String[]{"a","e","i","o","u","s","n","r","t","l",
                "m","c","d","p","g","b","v","f","h","q","j","k","x","y","z","SPACE","NONE"};
    }

    private int dp(int v) { return GkUI.dp(ctx, v); }
}

final class PageMacros {
    private final Activity    ctx;
    private final Runnable    onEngineReload;

    private FrameLayout container;

    public interface CommandCallback { void onCommand(String cmd); }

    public PageMacros(Activity ctx, Runnable onEngineReload) {
        this.ctx           = ctx;
        this.onEngineReload = onEngineReload;
    }

    private ScrollView  scrollView;
    private LinearLayout pageContent;

    public View build() {
        container = new FrameLayout(ctx);
        container.setBackgroundColor(C_BG);

        scrollView = new ScrollView(ctx);
        scrollView.setBackgroundColor(C_BG);
        scrollView.setFillViewport(true);

        pageContent = new LinearLayout(ctx);
        pageContent.setOrientation(LinearLayout.VERTICAL);
        scrollView.addView(pageContent, new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                LinearLayout.LayoutParams.WRAP_CONTENT));

        container.addView(scrollView, new FrameLayout.LayoutParams(
                FrameLayout.LayoutParams.MATCH_PARENT,
                FrameLayout.LayoutParams.MATCH_PARENT));

        refresh();
        return container;
    }

    public void refresh() {
        ctx.runOnUiThread(() -> {
            if (pageContent == null) return;

            android.util.Log.i("PageMacros", "refresh() chamado");
            List<MacroBinding> macros = MacroConfig.load(ctx);
            android.util.Log.i("PageMacros", "refresh(): " + macros.size() + " macros carregadas");

            pageContent.removeAllViews();
            pageContent.setPadding(dp(16), dp(16), dp(16), dp(40));

            LinearLayout header = new LinearLayout(ctx);
            header.setOrientation(LinearLayout.HORIZONTAL);
            header.setGravity(Gravity.CENTER_VERTICAL);
            header.setPadding(0, 0, 0, dp(12));

            TextView tvTitle = txt(ctx, "Macros", 20f, C_MACROS, true);
            header.addView(tvTitle, new LinearLayout.LayoutParams(
                    0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f));

            Button btnNova = pill(ctx, "+ Nova macro", C_MACROS, C_BG);
            btnNova.setOnClickListener(v -> showEditor(null));
            header.addView(btnNova);
            pageContent.addView(header, wrapW());

            pageContent.addView(txt(ctx, "Sequencias de gestos que executam acoes compostas.",
                    12f, C_TEXT_DIM, false), wrapW());
            pageContent.addView(space(ctx, 14));

            if (macros.isEmpty()) {
                TextView empty = txt(ctx,
                        "Nenhuma macro criada.\nToque em '+ Nova macro' para comecar.",
                        14f, C_TEXT_DIM, false);
                empty.setGravity(Gravity.CENTER);
                empty.setPadding(dp(24), dp(60), dp(24), 0);
                pageContent.addView(empty, wrapW());
            } else {
                for (MacroBinding m : macros) {
                    pageContent.addView(buildCard(m));
                    pageContent.addView(space(ctx, 10));
                }
            }

            android.util.Log.i("PageMacros", "refresh(): UI rebuilt com " + macros.size() + " macros");
        });
    }

    private View buildCard(MacroBinding macro) {
        LinearLayout row = new LinearLayout(ctx);
        row.setOrientation(LinearLayout.HORIZONTAL);
        row.setBackgroundColor(C_BG);

        View stripe = new View(ctx);
        stripe.setBackgroundColor(macro.enabled ? C_MACROS : C_BORDER);
        row.addView(stripe, new LinearLayout.LayoutParams(dp(4),
                LinearLayout.LayoutParams.WRAP_CONTENT));

        LinearLayout content = new LinearLayout(ctx);
        content.setOrientation(LinearLayout.VERTICAL);
        content.setBackgroundColor(C_CARD);
        content.setPadding(dp(12), dp(12), dp(12), dp(12));

        LinearLayout top = new LinearLayout(ctx);
        top.setOrientation(LinearLayout.HORIZONTAL);
        top.setGravity(Gravity.CENTER_VERTICAL);

        TextView tvName = txt(ctx, macro.name, 15f,
                macro.enabled ? C_TEXT : C_TEXT_DIM, true);
        top.addView(tvName, new LinearLayout.LayoutParams(
                0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f));

        Button btnToggle = pill(ctx, macro.enabled ? "ON" : "OFF",
                macro.enabled ? C_SUCCESS : C_BORDER,
                macro.enabled ? C_BG : C_TEXT_DIM);
        btnToggle.setTextSize(android.util.TypedValue.COMPLEX_UNIT_SP, 11f);
        btnToggle.setOnClickListener(v -> {
            List<MacroBinding> all = MacroConfig.load(ctx);
            for (MacroBinding m : all)
                if (m.id.equals(macro.id)) { m.enabled = !m.enabled; break; }
            MacroConfig.save(ctx, all);
            if (onEngineReload != null) onEngineReload.run();
            refresh();
        });
        top.addView(btnToggle);
        top.addView(spaceH(ctx, 8));

        Button btnEdit = pill(ctx, "Editar", C_BORDER, C_TEXT);
        btnEdit.setTextSize(android.util.TypedValue.COMPLEX_UNIT_SP, 12f);
        btnEdit.setOnClickListener(v -> showEditor(macro));
        top.addView(btnEdit);

        content.addView(top, wrapW());
        content.addView(space(ctx, 8));

        if (macro.triggerSequence != null && macro.triggerSequence.length > 0) {
            LinearLayout seqRow = new LinearLayout(ctx);
            seqRow.setOrientation(LinearLayout.HORIZONTAL);
            seqRow.setGravity(Gravity.CENTER_VERTICAL);
            for (int i = 0; i < macro.triggerSequence.length; i++) {
                if (i > 0) seqRow.addView(
                        txt(ctx, "  >  ", 10f, C_TEXT_DIM, false));
                seqRow.addView(gestureChip(macro.triggerSequence[i]));
            }
            content.addView(seqRow, wrapW());
        } else {
            content.addView(txt(ctx, "(nenhum trigger)", 10f, C_TEXT_DIM, false), wrapW());
        }
        content.addView(space(ctx, 6));

        StringBuilder sb = new StringBuilder();
        if (macro.actions != null) {
            for (MacroBinding.MacroAction a : macro.actions) {
                if (sb.length() > 0) sb.append("  |  ");
                switch (a.type) {
                    case "text":    sb.append("T: ").append(
                            a.value.length() > 18 ? a.value.substring(0,16)+"..." : a.value); break;
                    case "command": sb.append("C: ").append(a.value); break;
                    case "wait":    sb.append("W: ").append(a.value).append("ms"); break;
                    case "layer":   sb.append("L: ").append(a.value); break;
                    default:        sb.append(a.type).append(":").append(a.value);
                }
            }
        }
        TextView tvActs = txt(ctx, sb.length() > 0 ? sb.toString() : "(sem acoes)",
                10f, C_TEXT_DIM, false);
        tvActs.setSingleLine(true);
        tvActs.setEllipsize(TextUtils.TruncateAt.END);
        content.addView(tvActs, wrapW());

        row.addView(content, new LinearLayout.LayoutParams(
                0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f));
        return row;
    }

    private View gestureChip(int gid) {
        LinearLayout chip = new LinearLayout(ctx);
        chip.setOrientation(LinearLayout.HORIZONTAL);
        chip.setGravity(Gravity.CENTER_VERTICAL);
        chip.setBackgroundColor(C_SURFACE);
        chip.setPadding(dp(6), dp(3), dp(6), dp(3));

        String emoji = (gid >= 0 && gid < GESTURE_EMOJI.length) ? GESTURE_EMOJI[gid] : "?";
        String name  = (gid >= 0 && gid < GESTURE_SHORT.length) ? GESTURE_SHORT[gid] : "#"+gid;

        TextView te = txt(ctx, emoji, 13f, C_TEXT, false);
        te.setPadding(0, 0, dp(3), 0);
        chip.addView(te);
        chip.addView(txt(ctx, name, 9f, C_TEXT_DIM, false));
        return chip;
    }

    private void showEditor(MacroBinding existing) {
        final boolean isNew = (existing == null);
        final MacroBinding draft = isNew ? new MacroBinding() : cloneMacro(existing);

        final ArrayList<Integer> seqIds = new ArrayList<>();
        if (draft.triggerSequence != null)
            for (int g : draft.triggerSequence) seqIds.add(g);

        final long[] windowMs = {draft.triggerWindowMs > 0 ? draft.triggerWindowMs : 1800};
        final ArrayList<MacroBinding.MacroAction> actions = new ArrayList<>(draft.actions);

        ScrollView sv = new ScrollView(ctx);
        sv.setBackgroundColor(C_SURFACE);
        LinearLayout root = new LinearLayout(ctx);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setPadding(dp(18), dp(16), dp(18), dp(24));
        sv.addView(root);

        root.addView(sectionLabel(ctx, "Nome"));
        EditText etName = styledInput(ctx, draft.name, "ex: Saudacao formal");
        root.addView(etName, wrapW());
        root.addView(space(ctx, 16));

        root.addView(sectionLabel(ctx, "Trigger (sequencia de gestos)"));
        root.addView(txt(ctx, "Max 4 gestos. Toque no chip para remover.", 11f, C_TEXT_DIM, false));
        root.addView(space(ctx, 8));

        LinearLayout seqContainer = new LinearLayout(ctx);
        seqContainer.setOrientation(LinearLayout.HORIZONTAL);
        root.addView(seqContainer, wrapW());

        final Runnable[] rebuildSeq = {null};
        rebuildSeq[0] = () -> {
            seqContainer.removeAllViews();
            if (seqIds.isEmpty()) {
                seqContainer.addView(txt(ctx, "(nenhum)", 12f, C_TEXT_DIM, false));
                return;
            }
            for (int i = 0; i < seqIds.size(); i++) {
                final int idx = i;
                int gid = seqIds.get(i);
                String emoji = (gid >= 0 && gid < GESTURE_EMOJI.length) ? GESTURE_EMOJI[gid] : "?";
                String name  = (gid >= 0 && gid < GESTURE_SHORT.length) ? GESTURE_SHORT[gid] : "?";

                LinearLayout chip = new LinearLayout(ctx);
                chip.setOrientation(LinearLayout.VERTICAL);
                chip.setGravity(Gravity.CENTER);
                chip.setBackgroundColor(0xFF252540);
                chip.setPadding(dp(10), dp(6), dp(10), dp(6));
                txt(ctx, emoji, 22f, C_TEXT, false).setGravity(Gravity.CENTER);
                TextView te = txt(ctx, emoji, 22f, C_TEXT, false);
                te.setGravity(Gravity.CENTER);
                chip.addView(te);
                TextView tn = txt(ctx, name, 9f, C_MACROS, false);
                tn.setGravity(Gravity.CENTER);
                chip.addView(tn);
                TextView rem = txt(ctx, "[X]", 8f, C_TEXT_DIM, false);
                rem.setGravity(Gravity.CENTER);
                chip.addView(rem);
                chip.setOnClickListener(v -> { seqIds.remove(idx); rebuildSeq[0].run(); });

                LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                        LinearLayout.LayoutParams.WRAP_CONTENT,
                        LinearLayout.LayoutParams.WRAP_CONTENT);
                lp.setMargins(0, 0, dp(8), 0);
                seqContainer.addView(chip, lp);
            }
        };
        rebuildSeq[0].run();
        root.addView(space(ctx, 8));

        Button btnAddGesture = pill(ctx, "+ Gesto", C_ACCENT, C_TEXT);
        btnAddGesture.setOnClickListener(v -> {
            if (seqIds.size() >= 4) {
                Toast.makeText(ctx, "Maximo 4 gestos", Toast.LENGTH_SHORT).show();
                return;
            }
            showGesturePicker(seqIds, rebuildSeq[0]);
        });
        root.addView(btnAddGesture);
        root.addView(space(ctx, 16));

        root.addView(sectionLabel(ctx, "Janela de tempo"));
        final int[] steps = new int[46];
        for (int i = 0; i <= 45; i++) steps[i] = 500 + i * 100;
        int initStep = 13;
        for (int i = 0; i <= 45; i++) if (steps[i] >= windowMs[0]) { initStep = i; break; }

        final TextView tvWin = txt(ctx, steps[initStep] + " ms", 12f, C_TEXT, false);
        root.addView(tvWin, wrapW());
        SeekBar seek = new SeekBar(ctx);
        seek.setMax(45);
        seek.setProgress(initStep);
        seek.setOnSeekBarChangeListener(new SeekBar.OnSeekBarChangeListener() {
            public void onProgressChanged(SeekBar sb, int p, boolean u) {
                windowMs[0] = steps[p]; tvWin.setText(steps[p] + " ms"); }
            public void onStartTrackingTouch(SeekBar sb) {}
            public void onStopTrackingTouch(SeekBar sb) {}
        });
        root.addView(seek, wrapW());
        root.addView(space(ctx, 16));

        root.addView(sectionLabel(ctx, "Acoes"));
        LinearLayout actContainer = new LinearLayout(ctx);
        actContainer.setOrientation(LinearLayout.VERTICAL);
        root.addView(actContainer, wrapW());

        final Runnable[] rebuildAct = {null};
        rebuildAct[0] = () -> {
            actContainer.removeAllViews();
            for (int i = 0; i < actions.size(); i++) {
                actContainer.addView(buildActionCard(actions, i, rebuildAct));
                actContainer.addView(space(ctx, 6));
            }
        };
        rebuildAct[0].run();

        LinearLayout addRow = new LinearLayout(ctx);
        addRow.setOrientation(LinearLayout.HORIZONTAL);
        addRow.addView(txt(ctx, "+ ", 11f, C_TEXT_DIM, false));
        String[][] addTypes = {{"text","Texto"},{"command","Comando"},{"wait","Pausa"},{"layer","Camada"}};
        for (String[] at : addTypes) {
            Button b = pill(ctx, at[1], C_BORDER, C_TEXT);
            b.setTextSize(android.util.TypedValue.COMPLEX_UNIT_SP, 11f);
            final String type = at[0];
            b.setOnClickListener(v -> {
                actions.add(new MacroBinding.MacroAction(type, defaultValueFor(type)));
                rebuildAct[0].run();
            });
            addRow.addView(b);
            addRow.addView(spaceH(ctx, 4));
        }
        root.addView(addRow, wrapW());
        root.addView(space(ctx, 20));

        View sep = new View(ctx);
        sep.setBackgroundColor(C_BORDER);
        root.addView(sep, new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, dp(1)));
        root.addView(space(ctx, 12));

        if (!isNew) {
            Button btnDel = pill(ctx, "Deletar esta macro", C_DANGER, C_TEXT);
            root.addView(btnDel, wrapW());
            root.addView(space(ctx, 8));
            btnDel.setOnClickListener(v ->
                    new AlertDialog.Builder(ctx)
                            .setTitle("Confirmar")
                            .setMessage("Deletar \"" + draft.name + "\"?")
                            .setPositiveButton("Deletar", (d, w) -> {
                                List<MacroBinding> all = MacroConfig.load(ctx);
                                all.removeIf(m -> m.id.equals(draft.id));
                                MacroConfig.save(ctx, all);
                                if (onEngineReload != null) onEngineReload.run();
                                refresh();
                            })
                            .setNegativeButton("Cancelar", null)
                            .show());
        }

        new AlertDialog.Builder(ctx)
                .setTitle(isNew ? "Nova macro" : "Editar: " + draft.name)
                .setView(sv)
                .setPositiveButton("Salvar", (d, w) -> {
                    draft.name = etName.getText().toString().trim();
                    if (draft.name.isEmpty()) draft.name = "Macro sem nome";
                    if (isNew || draft.id == null || draft.id.isEmpty())
                        draft.id = "macro_" + System.currentTimeMillis();
                    draft.triggerSequence = new int[seqIds.size()];
                    for (int i = 0; i < seqIds.size(); i++) draft.triggerSequence[i] = seqIds.get(i);
                    draft.triggerWindowMs = windowMs[0];
                    draft.actions = new ArrayList<>(actions);

                    List<MacroBinding> all = MacroConfig.load(ctx);
                    if (isNew) {
                        all.add(draft);
                    } else {
                        for (int i = 0; i < all.size(); i++)
                            if (all.get(i).id.equals(draft.id)) { all.set(i, draft); break; }
                    }
                    boolean saved = MacroConfig.save(ctx, all);
                    if (saved) {
                        if (onEngineReload != null) onEngineReload.run();
                        refresh();
                        Toast.makeText(ctx, "Salvo: " + draft.name, Toast.LENGTH_SHORT).show();
                    } else {
                        Toast.makeText(ctx, "Erro ao salvar", Toast.LENGTH_LONG).show();
                    }
                })
                .setNegativeButton("Cancelar", null)
                .create()
                .show();
    }

    private View buildActionCard(ArrayList<MacroBinding.MacroAction> actions,
                                 int idx, Runnable[] rebuildRef) {
        MacroBinding.MacroAction action = actions.get(idx);

        LinearLayout card = new LinearLayout(ctx);
        card.setOrientation(LinearLayout.VERTICAL);
        card.setBackgroundColor(0xFF1E1E30);
        card.setPadding(dp(12), dp(10), dp(12), dp(10));

        LinearLayout topRow = new LinearLayout(ctx);
        topRow.setOrientation(LinearLayout.HORIZONTAL);
        topRow.setGravity(Gravity.CENTER_VERTICAL);

        String[][] typeLabels = {{"text","Texto"},{"command","Cmd"},{"wait","Pausa"},{"layer","Camada"}};
        for (String[] tl : typeLabels) {
            boolean sel = tl[0].equals(action.type);
            Button bt = pill(ctx, tl[1], sel ? C_MACROS : C_BORDER, sel ? C_BG : C_TEXT_DIM);
            bt.setTextSize(android.util.TypedValue.COMPLEX_UNIT_SP, 10f);
            final String newType = tl[0];
            bt.setOnClickListener(v -> {
                actions.set(idx, new MacroBinding.MacroAction(newType, defaultValueFor(newType)));
                rebuildRef[0].run();
            });
            topRow.addView(bt);
            topRow.addView(spaceH(ctx, 4));
        }
        topRow.addView(new View(ctx), new LinearLayout.LayoutParams(0, 1, 1f));
        Button btnRem = pill(ctx, "X", C_DANGER, C_TEXT);
        btnRem.setTextSize(android.util.TypedValue.COMPLEX_UNIT_SP, 12f);
        btnRem.setOnClickListener(v -> { actions.remove(idx); rebuildRef[0].run(); });
        topRow.addView(btnRem);
        card.addView(topRow, wrapW());
        card.addView(space(ctx, 8));

        switch (action.type) {
            case "text": {
                EditText et = styledInput(ctx, action.value, "Texto a inserir...");
                et.addTextChangedListener(new android.text.TextWatcher() {
                    public void beforeTextChanged(CharSequence s, int a, int b, int c) {}
                    public void onTextChanged(CharSequence s, int a, int b, int c) {
                        actions.set(idx, new MacroBinding.MacroAction("text", s.toString())); }
                    public void afterTextChanged(android.text.Editable s) {}
                });
                card.addView(et, wrapW());
                break;
            }
            case "command": {
                card.addView(buildCommandGrid(action.value,
                        cmd -> { actions.set(idx, new MacroBinding.MacroAction("command", cmd));
                            rebuildRef[0].run(); }), wrapW());
                break;
            }
            case "wait": {
                LinearLayout row = new LinearLayout(ctx);
                row.setOrientation(LinearLayout.HORIZONTAL);
                row.addView(txt(ctx, "Aguardar: ", 11f, C_TEXT_DIM, false));
                int[] presets = {100, 300, 500, 1000, 2000};
                String[] labels = {"100ms","300ms","500ms","1s","2s"};
                long cur; try { cur = Long.parseLong(action.value); } catch (Exception e) { cur=300; }
                for (int pi = 0; pi < presets.length; pi++) {
                    boolean sel = presets[pi] == cur;
                    Button bp = pill(ctx, labels[pi], sel ? C_ACCENT2 : C_BORDER, sel ? C_BG : C_TEXT);
                    bp.setTextSize(android.util.TypedValue.COMPLEX_UNIT_SP, 11f);
                    final String val = String.valueOf(presets[pi]);
                    bp.setOnClickListener(v -> {
                        actions.set(idx, new MacroBinding.MacroAction("wait", val));
                        rebuildRef[0].run(); });
                    row.addView(bp); row.addView(spaceH(ctx, 4));
                }
                card.addView(row, wrapW());
                break;
            }
            case "layer": {
                LinearLayout row = new LinearLayout(ctx);
                row.setOrientation(LinearLayout.HORIZONTAL);
                row.addView(txt(ctx, "Camada: ", 11f, C_TEXT_DIM, false));
                String[][] layers = {{"BASE","Base"},{"SHIFT","Shift"},{"NUM","Num"},{"EMOJI","Emoji"}};
                for (String[] lyr : layers) {
                    boolean sel = lyr[0].equals(action.value);
                    Button bl = pill(ctx, lyr[1], sel ? C_ACCENT : C_BORDER, sel ? C_TEXT : C_TEXT_DIM);
                    bl.setTextSize(android.util.TypedValue.COMPLEX_UNIT_SP, 11f);
                    final String val = lyr[0];
                    bl.setOnClickListener(v -> {
                        actions.set(idx, new MacroBinding.MacroAction("layer", val));
                        rebuildRef[0].run(); });
                    row.addView(bl); row.addView(spaceH(ctx, 4));
                }
                card.addView(row, wrapW());
                break;
            }
        }
        return card;
    }

    private LinearLayout buildCommandGrid(String selected, CommandCallback cb) {
        LinearLayout grid = new LinearLayout(ctx);
        grid.setOrientation(LinearLayout.VERTICAL);
        LinearLayout row = null;
        for (int i = 0; i < COMMANDS.length; i++) {
            if (i % 3 == 0) {
                row = new LinearLayout(ctx);
                row.setOrientation(LinearLayout.HORIZONTAL);
                grid.addView(row, wrapW());
                grid.addView(space(ctx, 4));
            }
            String cmd = COMMANDS[i][0], label = COMMANDS[i][1];
            boolean sel = cmd.equals(selected);
            Button b = pill(ctx, label, sel ? C_MACROS : C_BORDER, sel ? C_BG : C_TEXT);
            b.setTextSize(android.util.TypedValue.COMPLEX_UNIT_SP, 10f);
            b.setOnClickListener(v -> cb.onCommand(cmd));
            LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                    0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f);
            lp.setMargins(0, 0, dp(4), 0);
            row.addView(b, lp);
        }
        if (row != null && COMMANDS.length % 3 != 0) {
            int rem = 3 - (COMMANDS.length % 3);
            for (int i = 0; i < rem; i++)
                row.addView(new View(ctx), new LinearLayout.LayoutParams(0, 1, 1f));
        }
        return grid;
    }

    private void showGesturePicker(ArrayList<Integer> seqIds, Runnable onPick) {
        ScrollView sv = new ScrollView(ctx);
        sv.setBackgroundColor(C_SURFACE);
        LinearLayout grid = new LinearLayout(ctx);
        grid.setOrientation(LinearLayout.VERTICAL);
        grid.setPadding(dp(12), dp(12), dp(12), dp(12));
        sv.addView(grid);

        LinearLayout row = null;
        for (int gid = 0; gid < GESTURE_EMOJI.length; gid++) {
            if (gid % 3 == 0) {
                row = new LinearLayout(ctx);
                row.setOrientation(LinearLayout.HORIZONTAL);
                grid.addView(row, wrapW());
                grid.addView(space(ctx, 6));
            }
            final int g = gid;
            LinearLayout cell = new LinearLayout(ctx);
            cell.setOrientation(LinearLayout.VERTICAL);
            cell.setGravity(Gravity.CENTER);
            cell.setBackgroundColor(C_CARD);
            cell.setPadding(dp(6), dp(10), dp(6), dp(10));

            TextView te = txt(ctx, GESTURE_EMOJI[gid], 24f, C_TEXT, false);
            te.setGravity(Gravity.CENTER);
            cell.addView(te);
            TextView tn = txt(ctx, GESTURE_SHORT[gid], 9f, C_TEXT_DIM, false);
            tn.setGravity(Gravity.CENTER);
            tn.setSingleLine(true);
            cell.addView(tn);
            cell.setOnClickListener(v -> { seqIds.add(g); onPick.run(); });

            LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                    0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f);
            lp.setMargins(dp(3), 0, dp(3), 0);
            row.addView(cell, lp);
        }
        int rem = GESTURE_EMOJI.length % 3;
        if (rem != 0 && row != null)
            for (int i = 0; i < 3 - rem; i++)
                row.addView(new View(ctx), new LinearLayout.LayoutParams(
                        0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f));

        new AlertDialog.Builder(ctx)
                .setTitle("Escolha um gesto")
                .setView(sv)
                .setNegativeButton("Fechar", null)
                .show();
    }

    private String defaultValueFor(String type) {
        switch (type) {
            case "command": return "ENTER";
            case "wait":    return "300";
            case "layer":   return "BASE";
            default:        return "";
        }
    }

    private MacroBinding cloneMacro(MacroBinding src) {
        MacroBinding dst = new MacroBinding();
        dst.id              = src.id;
        dst.name            = src.name;
        dst.description     = src.description;
        dst.enabled         = src.enabled;
        dst.triggerSequence = src.triggerSequence != null ? src.triggerSequence.clone() : new int[0];
        dst.triggerWindowMs = src.triggerWindowMs;
        dst.actions         = new ArrayList<>(src.actions);
        return dst;
    }

    private int dp(int v) { return GkUI.dp(ctx, v); }
}

final class PageDiagnostic {
    private static final int POLL_MS = 100;
    private static final int MAX_LOG = 20;
    private static final int TOP_N   = 5;

    private final Activity ctx;
    private final Handler  handler;

    private TextView tvMotorStatus, tvModelInfo;

    private TextView tvHandPresent, tvPalmFacing, tvApex;

    private TextView tvGeoGesture, tvGeoConf;
    private View     geoBar;

    private final TextView[] tvNeuralName = new TextView[TOP_N];
    private final TextView[] tvNeuralConf = new TextView[TOP_N];
    private final View[]     neuralBar    = new View[TOP_N];

    private TextView tvFinalGesture, tvFinalConf, tvFinalStable, tvSource;

    private TextView tvActiveMode, tvActiveZone, tvPalmDwell;
    private View     palmDwellBar;

    private LinearLayout logContainer;

    private final java.util.ArrayDeque<String> eventLog = new java.util.ArrayDeque<>();
    private int  lastLoggedGestureId = -2;
    private long lastLoggedMs        = 0L;
    private Runnable pollRunnable;
    private boolean  active = false;

    public PageDiagnostic(Activity ctx, Handler handler) {
        this.ctx = ctx; this.handler = handler;
    }

    public View build() {
        android.widget.ScrollView scroll = new android.widget.ScrollView(ctx);
        scroll.setBackgroundColor(C_BG);
        LinearLayout page = new LinearLayout(ctx);
        page.setOrientation(LinearLayout.VERTICAL);
        page.setPadding(dp(16), dp(16), dp(16), dp(32));

        LinearLayout diagHeader = new LinearLayout(ctx);
        diagHeader.setOrientation(LinearLayout.VERTICAL);
        diagHeader.setBackground(GkUI.roundedBgBorder(ctx, C_DIAG_DIM, C_DIAG & 0x44FFFFFF, GkUI.R_CARD));
        diagHeader.setPadding(dp(16), dp(14), dp(16), dp(14));
        diagHeader.setGravity(Gravity.CENTER_HORIZONTAL);

        TextView title = txt(ctx, "◬  Diagnóstico", 17f, C_DIAG, true);
        title.setGravity(Gravity.CENTER);
        diagHeader.addView(title, wrapW());
        diagHeader.addView(space(ctx, 3));
        TextView sub = txt(ctx, "Pipeline de reconhecimento em tempo real", 11f, C_TEXT_DIM, false);
        sub.setGravity(Gravity.CENTER);
        diagHeader.addView(sub, wrapW());
        page.addView(diagHeader, wrapW());
        page.addView(space(ctx, 14));

        page.addView(sectionHdr("Serviço & Modelo"));
        LinearLayout sc = card(ctx);
        LinearLayout mr = row(); mr.addView(lbl("Motor:")); mr.addView(spaceH(ctx, 6));
        tvMotorStatus = txt(ctx, "Aguardando...", 12f, C_WARNING, true); tvMotorStatus.setTypeface(android.graphics.Typeface.MONOSPACE); mr.addView(tvMotorStatus);
        sc.addView(mr, wrapW()); sc.addView(space(ctx, 4));
        LinearLayout mo = row(); mo.addView(lbl("Modelo neural:")); mo.addView(spaceH(ctx, 6));
        tvModelInfo = txt(ctx, "—", 12f, C_TEXT_DIM, false); mo.addView(tvModelInfo);
        sc.addView(mo, wrapW());
        page.addView(sc, wrapW()); page.addView(space(ctx, 12));

        page.addView(sectionHdr("Contexto do Frame"));
        LinearLayout cc = card(ctx);
        LinearLayout hr = row(); hr.addView(lbl("Mão:")); hr.addView(spaceH(ctx, 6));
        tvHandPresent = txt(ctx, "—", 12f, C_TEXT_DIM, false); hr.addView(tvHandPresent);
        cc.addView(hr, wrapW()); cc.addView(space(ctx, 4));
        LinearLayout fr = row(); fr.addView(lbl("Palm facing:")); fr.addView(spaceH(ctx, 6));
        tvPalmFacing = txt(ctx, "—", 12f, C_TEXT_DIM, false);
        fr.addView(tvPalmFacing, new LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f));
        cc.addView(fr, wrapW()); cc.addView(space(ctx, 4));
        LinearLayout ar = row(); ar.addView(lbl("HMM apex:")); ar.addView(spaceH(ctx, 6));
        tvApex = txt(ctx, "—", 12f, C_TEXT_DIM, false); ar.addView(tvApex);
        cc.addView(ar, wrapW());
        page.addView(cc, wrapW()); page.addView(space(ctx, 12));

        page.addView(sectionHdr("Classificador Geométrico (PalmHandTaskEngine)"));
        LinearLayout gc = card(ctx);
        LinearLayout gnr = row();
        tvGeoGesture = txt(ctx, "—", 14f, C_TEXT, true);
        gnr.addView(tvGeoGesture, new LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f));
        tvGeoConf = txt(ctx, "0%", 13f, C_TEXT_DIM, false); gnr.addView(tvGeoConf);
        gc.addView(gnr, wrapW()); gc.addView(space(ctx, 6));
        geoBar = addBar(gc, C_ACCENT2);
        page.addView(gc, wrapW()); page.addView(space(ctx, 12));

        page.addView(sectionHdr("Top-5 Neural  (probs pós-temperatura + EWA)"));
        LinearLayout nc = card(ctx);
        for (int i = 0; i < TOP_N; i++) {
            LinearLayout nr = row();
            tvNeuralName[i] = txt(ctx, "—", 12f, C_TEXT_DIM, false);
            nr.addView(tvNeuralName[i], new LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f));
            tvNeuralConf[i] = txt(ctx, "0%", 12f, C_TEXT_DIM, false); nr.addView(tvNeuralConf[i]);
            nc.addView(nr, wrapW());
            neuralBar[i] = addBar(nc, C_ACCENT);
            if (i < TOP_N - 1) nc.addView(space(ctx, 4));
        }
        page.addView(nc, wrapW()); page.addView(space(ctx, 12));

        page.addView(sectionHdr("Resultado Final (GestureProcessor)"));
        LinearLayout fc2 = card(ctx);
        LinearLayout fnr = row();
        tvFinalGesture = txt(ctx, "—", 20f, C_SUCCESS, true);
        fnr.addView(tvFinalGesture, new LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f));
        tvFinalConf = txt(ctx, "0%", 16f, C_TEXT_DIM, false); fnr.addView(tvFinalConf);
        fc2.addView(fnr, wrapW()); fc2.addView(space(ctx, 6));
        LinearLayout fmr = row();
        tvSource = txt(ctx, "—", 11f, C_TEXT_DIM, false);
        fmr.addView(tvSource, new LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f));
        tvFinalStable = txt(ctx, "stable: —", 11f, C_TEXT_DIM, false); fmr.addView(tvFinalStable);
        fc2.addView(fmr, wrapW());
        page.addView(fc2, wrapW()); page.addView(space(ctx, 12));

        page.addView(sectionHdr("Modo Palma (PalmZoneDetector)"));
        LinearLayout pc = card(ctx);

        LinearLayout pmr = row();
        pmr.addView(lbl("Modo ativo:"));
        pmr.addView(spaceH(ctx, 6));
        tvActiveMode = txt(ctx, "—", 14f, C_TEXT_DIM, true);
        pmr.addView(tvActiveMode);
        pc.addView(pmr, wrapW());
        pc.addView(space(ctx, 6));

        LinearLayout pzr = row();
        pzr.addView(lbl("Zona ativa:"));
        pzr.addView(spaceH(ctx, 6));
        tvActiveZone = txt(ctx, "—", 12f, C_TEXT_DIM, false);
        pzr.addView(tvActiveZone, new LinearLayout.LayoutParams(
                0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f));
        pc.addView(pzr, wrapW());
        pc.addView(space(ctx, 6));

        LinearLayout pdr = row();
        pdr.addView(lbl("Dwell:"));
        pdr.addView(spaceH(ctx, 6));
        tvPalmDwell = txt(ctx, "—", 12f, C_TEXT_DIM, false);
        pdr.addView(tvPalmDwell);
        pc.addView(pdr, wrapW());
        pc.addView(space(ctx, 4));
        palmDwellBar = addBar(pc, GkUI.C_ACCENT2);

        page.addView(pc, wrapW()); page.addView(space(ctx, 12));

        page.addView(sectionHdr("Últimos " + MAX_LOG + " Gestos Disparados"));
        LinearLayout lo = card(ctx);
        lo.addView(txt(ctx, "Apenas gestos estáveis que chegaram ao dispatcher.", 10f, C_TEXT_DIM, false), wrapW());
        lo.addView(space(ctx, 8));
        logContainer = new LinearLayout(ctx); logContainer.setOrientation(LinearLayout.VERTICAL);
        lo.addView(logContainer, wrapW());
        page.addView(lo, wrapW());

        scroll.addView(page);
        return scroll;
    }

    public void onStart() { active = true; schedPoll(); }

    public void onStop() {
        active = false;
        if (pollRunnable != null) { handler.removeCallbacks(pollRunnable); pollRunnable = null; }
    }

    private void schedPoll() {
        if (!active) return;
        pollRunnable = this::tick;
        handler.postDelayed(pollRunnable, POLL_MS);
    }

    private void tick() { if (active) { updateUI(CollectorBridge.lastSnapshot); schedPoll(); } }

    private void updateUI(CollectorBridge.DiagnosticSnapshot s) {
        if (tvMotorStatus == null) return;

        boolean svcAlive = CollectorBridge.getService() != null;

        if (!svcAlive) {
            tvMotorStatus.setText("INATIVO");
            tvMotorStatus.setTextColor(C_DANGER);
            tvModelInfo.setText("Não iniciado"); tvModelInfo.setTextColor(C_TEXT_DIM);
        } else if (s == null) {
            tvMotorStatus.setText("Inicializando..."); tvMotorStatus.setTextColor(C_WARNING);
        } else {
            tvMotorStatus.setText(s.engineStatus.isEmpty() ? "Ativo" : s.engineStatus);
            tvMotorStatus.setTextColor(C_SUCCESS);
            if (s.neuralActive) {
                String nm = s.neuralInputSize == 78 ? "Rico (78 features)" : "Legado (42 features)";
                tvModelInfo.setText("Neural ATIVO — " + nm); tvModelInfo.setTextColor(C_SUCCESS);
            } else {
                tvModelInfo.setText("Sem TFLite — apenas geométrico"); tvModelInfo.setTextColor(C_WARNING);
            }
        }
        if (s == null) return;

        tvHandPresent.setText(s.handPresent ? "Detectada ✓" : "Ausente");
        tvHandPresent.setTextColor(s.handPresent ? C_SUCCESS : C_TEXT_DIM);

        String fl;
        int    fc;
        if      (s.palmFacing > 0.65f) { fl = String.format(java.util.Locale.ROOT, "%.2f — palma para câmera ✓", s.palmFacing); fc = C_SUCCESS; }
        else if (s.palmFacing > 0.35f) { fl = String.format(java.util.Locale.ROOT, "%.2f — lateral/mista",       s.palmFacing); fc = C_WARNING; }
        else                           { fl = String.format(java.util.Locale.ROOT, "%.2f — palma de costas ✗",   s.palmFacing); fc = C_DANGER;  }
        tvPalmFacing.setText(fl); tvPalmFacing.setTextColor(fc);

        tvApex.setText(String.format(java.util.Locale.ROOT, "%.2f%s", s.apexProbability, s.apexProbability > 0.60f ? " ✓ APEX" : ""));
        tvApex.setTextColor(s.apexProbability > 0.60f ? C_SUCCESS : C_TEXT_DIM);

        if (s.geoGestureId >= 0 && s.geoGestureId < GkUI.GESTURE_NAMES.length) {
            tvGeoGesture.setText(GkUI.GESTURE_NAMES[s.geoGestureId]);
            tvGeoGesture.setTextColor(s.geoStable ? C_ACCENT2 : C_TEXT_DIM);
        } else { tvGeoGesture.setText("—"); tvGeoGesture.setTextColor(C_TEXT_DIM); }
        tvGeoConf.setText(pct(s.geoConfidence));
        updateBar(geoBar, s.geoConfidence, C_ACCENT2);

        if (s.neuralTopProbs != null && s.neuralTopProbs.length >= 35) {
            int[] top = topN(s.neuralTopProbs, TOP_N);
            int   win = maxIdx(s.neuralTopProbs);
            for (int i = 0; i < TOP_N; i++) {
                int   idx = top[i];
                float p   = s.neuralTopProbs[idx];
                String nm = idx < GkUI.GESTURE_NAMES.length ? GkUI.GESTURE_NAMES[idx] : "ID" + idx;
                tvNeuralName[i].setText((i + 1) + ". " + nm);
                tvNeuralConf[i].setText(String.format(java.util.Locale.ROOT, "%.1f%%", p * 100f));
                boolean win_ = (idx == win && p > 0.01f);
                int tc = win_ ? C_TEXT : C_TEXT_DIM;
                int bc = win_ ? C_ACCENT : C_BORDER;
                tvNeuralName[i].setTextColor(tc); tvNeuralConf[i].setTextColor(tc);
                updateBar(neuralBar[i], p * 3f, bc);
            }
        } else {
            for (int i = 0; i < TOP_N; i++) {
                tvNeuralName[i].setText("—"); tvNeuralConf[i].setText("—");
                tvNeuralName[i].setTextColor(C_TEXT_DIM); updateBar(neuralBar[i], 0f, C_BORDER);
            }
        }

        if (s.finalGestureId >= 0 && s.finalGestureId < GkUI.GESTURE_NAMES.length) {
            tvFinalGesture.setText(GkUI.GESTURE_NAMES[s.finalGestureId]);
            tvFinalGesture.setTextColor(s.finalStable ? C_SUCCESS : C_WARNING);
        } else { tvFinalGesture.setText("SEM GESTO"); tvFinalGesture.setTextColor(C_TEXT_DIM); }
        tvFinalConf.setText(pct(s.finalConfidence));
        tvSource.setText("Fonte: " + s.source); tvSource.setTextColor(srcColor(s.source));
        tvFinalStable.setText(s.finalStable ? "✓ stable" : "aguardando...");
        tvFinalStable.setTextColor(s.finalStable ? C_SUCCESS : C_TEXT_DIM);

        if (tvActiveMode != null) {
            boolean isPalm = "PALM".equals(s.activeMode);
            tvActiveMode.setText(isPalm ? "🖐 PALMA" : "👌 GESTOS");
            tvActiveMode.setTextColor(isPalm ? GkUI.C_ACCENT2 : GkUI.C_ACCENT);

            if (isPalm && s.activeZoneId >= 0) {
                tvActiveZone.setText("Zona " + s.activeZoneId
                        + "  (f" + (s.activeZoneId / 5) + " r" + (s.activeZoneId % 5) + ")");
                tvActiveZone.setTextColor(C_TEXT);
            } else {
                tvActiveZone.setText(isPalm ? "Nenhuma zona detectada" : "—");
                tvActiveZone.setTextColor(C_TEXT_DIM);
            }

            float dp = Math.max(0f, Math.min(1f, s.dwellProgress));
            tvPalmDwell.setText(isPalm && dp > 0f
                    ? String.format(java.util.Locale.ROOT, "%.0f%%", dp * 100f) : "—");
            tvPalmDwell.setTextColor(dp > 0.8f ? C_SUCCESS : dp > 0f ? C_WARNING : C_TEXT_DIM);
            updateBar(palmDwellBar, dp, dp > 0.8f ? C_SUCCESS : GkUI.C_ACCENT2);
        }

        if (s.finalStable && s.finalGestureId >= 0 && s.finalGestureId != lastLoggedGestureId) {
            long now = android.os.SystemClock.elapsedRealtime();
            long dt  = lastLoggedMs > 0 ? now - lastLoggedMs : 0;
            lastLoggedMs = now; lastLoggedGestureId = s.finalGestureId;
            String gn  = s.finalGestureId < GkUI.GESTURE_NAMES.length
                    ? GkUI.GESTURE_NAMES[s.finalGestureId] : "ID" + s.finalGestureId;
            eventLog.addFirst(String.format("[+%dms] %-18s %3.0f%%  %s",
                    dt, gn, s.finalConfidence * 100f, s.source));
            while (eventLog.size() > MAX_LOG) eventLog.removeLast();
            rebuildLog();
        }
    }

    private void rebuildLog() {
        if (logContainer == null) return;
        logContainer.removeAllViews();
        int i = 0;
        for (String e : eventLog) {
            TextView tv = txt(ctx, e, 10f, i == 0 ? C_TEXT : C_TEXT_DIM, i == 0);
            tv.setTypeface(android.graphics.Typeface.MONOSPACE);
            tv.setPadding(0, dp(2), 0, dp(2));
            logContainer.addView(tv, wrapW()); i++;
        }
        if (eventLog.isEmpty())
            logContainer.addView(txt(ctx, "(nenhum gesto ainda)", 11f, C_TEXT_DIM, false), wrapW());
    }

    private TextView sectionHdr(String t) {
        TextView tv = txt(ctx, t, 11f, C_TEXT_DIM, true);
        tv.setPadding(dp(2), 0, 0, dp(4)); return tv;
    }
    private TextView lbl(String t) { return txt(ctx, t, 12f, C_TEXT_DIM, false); }
    private LinearLayout row() {
        LinearLayout r = new LinearLayout(ctx);
        r.setOrientation(LinearLayout.HORIZONTAL);
        r.setGravity(android.view.Gravity.CENTER_VERTICAL);
        return r;
    }

    private View addBar(LinearLayout container, int color) {
        android.widget.FrameLayout frame = new android.widget.FrameLayout(ctx);
        View bg = new View(ctx); bg.setBackgroundColor(C_BORDER);
        frame.addView(bg, new android.widget.FrameLayout.LayoutParams(
                android.widget.FrameLayout.LayoutParams.MATCH_PARENT, dp(4)));
        View fill = new View(ctx); fill.setBackgroundColor(color);
        frame.addView(fill, new android.widget.FrameLayout.LayoutParams(0, dp(4)));
        container.addView(frame, new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, dp(4)));
        return fill;
    }

    private void updateBar(View fill, float fraction, int color) {
        if (fill == null) return;
        float f = Math.max(0f, Math.min(1f, fraction));
        fill.setBackgroundColor(color);
        fill.post(() -> {
            android.view.ViewGroup p = (android.view.ViewGroup) fill.getParent();
            if (p == null) return;
            android.view.ViewGroup.LayoutParams lp = fill.getLayoutParams();
            lp.width = (int)(p.getWidth() * f);
            fill.setLayoutParams(lp);
        });
    }

    private static int[] topN(float[] a, int n) {
        int len = Math.min(a.length, 35);
        int[] idx = new int[n]; boolean[] used = new boolean[len];
        for (int i = 0; i < n; i++) {
            int b = -1; float bv = -1f;
            for (int j = 0; j < len; j++) if (!used[j] && a[j] > bv) { bv = a[j]; b = j; }
            idx[i] = b >= 0 ? b : 0; if (b >= 0) used[b] = true;
        }
        return idx;
    }

    private static int maxIdx(float[] a) {
        int b = 0; for (int i = 1; i < a.length; i++) if (a[i] > a[b]) b = i; return b;
    }

    private static String pct(float v) { return String.format("%d%%", Math.round(v * 100)); }

    private static int srcColor(String s) {
        if (s == null) return C_TEXT_DIM;
        switch (s) {
            case "NEURAL_TEMPORAL":    return 0xFF6C63FF;
            case "NEURAL":             return 0xFF9C8FFF;
            case "DTW":                return 0xFFFF6EC7;
            case "LEARNING_CORRECTED": return 0xFFFFD740;
            case "GEOMETRIC":          return 0xFF00D4AA;
            case "LOW_QUALITY":        return 0xFFFF4B6E;
            default:                   return C_TEXT_DIM;
        }
    }

    private int dp(int v) { return GkUI.dp(ctx, v); }
}

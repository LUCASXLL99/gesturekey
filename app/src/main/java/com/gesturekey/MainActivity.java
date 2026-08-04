package com.gesturekey;

import static com.gesturekey.GkUI.*;

import android.app.Activity;
import android.graphics.Color;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.util.TypedValue;
import android.view.Gravity;
import android.view.View;
import android.widget.FrameLayout;
import android.widget.LinearLayout;
import android.widget.TextView;

public class MainActivity extends Activity {
    private static final int REQUEST_CAMERA = 100;

    private PageSetup      pageSetup;
    private PageColetar    pageColetar;
    private PageEditor     pageEditor;
    private PageMacros     pageMacros;
    private PageDiagnostic pageDiag;

    private View vSetup, vColetar, vEditor, vMacros, vDiag;

    private TabItem[] tabItems;
    private int       currentTab = 0;

    private CollectorBridge bridge;
    private final Handler   handler = new Handler(Looper.getMainLooper());
    private Runnable        tickRunnable;

    private static final String[] TAB_ICONS   = {
        GkUI.ICON_SETUP, GkUI.ICON_COLLECT, GkUI.ICON_GESTOS,
        GkUI.ICON_MACROS, GkUI.ICON_DIAG
    };
    private static final String[] TAB_LABELS  = {"Setup","Coletar","Gestos","Macros","Diagnóst."};
    private static final int[]    TAB_COLORS  = {C_ACCENT, C_ACCENT2, C_WARNING, C_MACROS, C_DIAG};

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);

        // Inicializa o banco de dados local de gestos
        LocalGestureLog.init(this);

        bridge = new CollectorBridge(this);
        bridge.setListener(new CollectorBridge.Listener() {
            @Override public void onProgress(int label, int kpCount) {
                pageColetar.onProgress(kpCount);
            }
            @Override public void onStatusChanged(boolean running, String message) {
                pageColetar.onStatusChanged(running);
            }
        });

        pageSetup   = new PageSetup(this, getPackageName());
        pageColetar = new PageColetar(this, bridge, handler);
        pageEditor  = new PageEditor(this, handler);
        pageMacros  = new PageMacros(this, this::reloadMacroEngine);
        pageDiag    = new PageDiagnostic(this, handler);

        setContentView(buildRoot());
    }

    @Override
    protected void onResume() {
        super.onResume();
        bridge.register();
        pageSetup.refresh();
        pageColetar.refresh();
        startTick();
    }

    @Override
    protected void onPause() {
        super.onPause();
        bridge.unregister();
        stopTick();
        pageDiag.onStop();
    }

    @Override
    public void onRequestPermissionsResult(int req, String[] perms, int[] results) {
        super.onRequestPermissionsResult(req, perms, results);
        if (req == REQUEST_CAMERA) pageSetup.refresh();
    }

    private View buildRoot() {
        FrameLayout root = new FrameLayout(this);
        root.setBackgroundColor(C_BG);

        LinearLayout main = new LinearLayout(this);
        main.setOrientation(LinearLayout.VERTICAL);

        main.addView(buildTabBar());

        FrameLayout content = new FrameLayout(this);
        vSetup   = pageSetup.build();
        vColetar = pageColetar.build();
        vEditor  = pageEditor.build();
        vMacros  = pageMacros.build();
        vDiag    = pageDiag.build();

        content.addView(vSetup,   matchFill());
        content.addView(vColetar, matchFill());
        content.addView(vEditor,  matchFill());
        content.addView(vMacros,  matchFill());
        content.addView(vDiag,    matchFill());

        vColetar.setVisibility(View.GONE);
        vEditor.setVisibility(View.GONE);
        vMacros.setVisibility(View.GONE);
        vDiag.setVisibility(View.GONE);

        main.addView(content, new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, 0, 1f));

        root.addView(main, matchFill());
        return root;
    }

    private static class TabItem {
        final TextView icon;
        final TextView label;
        final View     indicator;
        final int      color;

        TabItem(TextView icon, TextView label, View indicator, int color) {
            this.icon      = icon;
            this.label     = label;
            this.indicator = indicator;
            this.color     = color;
        }
    }

    private View buildTabBar() {
        LinearLayout outer = new LinearLayout(this);
        outer.setOrientation(LinearLayout.VERTICAL);
        outer.setBackgroundColor(C_SURFACE);

        LinearLayout bar = new LinearLayout(this);
        bar.setOrientation(LinearLayout.HORIZONTAL);
        bar.setPadding(dp(4), 0, dp(4), 0);

        tabItems = new TabItem[TAB_ICONS.length];

        for (int i = 0; i < TAB_ICONS.length; i++) {
            final int idx = i;
            LinearLayout tab = buildTab(idx);
            tab.setOnClickListener(v -> switchTab(idx));
            bar.addView(tab, new LinearLayout.LayoutParams(0,
                    LinearLayout.LayoutParams.WRAP_CONTENT, 1f));
        }

        outer.addView(bar, new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, dp(62)));

        View border = new View(this);
        border.setBackgroundColor(C_BORDER);
        outer.addView(border, new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, 1));

        updateTabColors(0);
        return outer;
    }

    private LinearLayout buildTab(int idx) {
        LinearLayout tab = new LinearLayout(this);
        tab.setOrientation(LinearLayout.VERTICAL);
        tab.setGravity(Gravity.CENTER_HORIZONTAL);
        tab.setPadding(dp(2), dp(4), dp(2), dp(4));

        tab.addView(space(this, 6));

        TextView icon = new TextView(this);
        icon.setText(TAB_ICONS[idx]);
        icon.setTextSize(TypedValue.COMPLEX_UNIT_SP, 18f);
        icon.setGravity(Gravity.CENTER_HORIZONTAL);
        icon.setTextColor(C_TEXT_DIM);
        tab.addView(icon, new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                LinearLayout.LayoutParams.WRAP_CONTENT));

        tab.addView(space(this, 4));

        TextView label = new TextView(this);
        label.setText(TAB_LABELS[idx]);
        label.setTextSize(TypedValue.COMPLEX_UNIT_SP, 9f);
        label.setGravity(Gravity.CENTER_HORIZONTAL);
        label.setTextColor(C_TEXT_DIM);
        label.setLetterSpacing(0.02f);
        tab.addView(label, new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                LinearLayout.LayoutParams.WRAP_CONTENT));

        tab.addView(space(this, 5));

        FrameLayout indicatorWrapper = new FrameLayout(this);
        View indicator = new View(this);
        indicator.setVisibility(View.INVISIBLE);
        GradientDrawable indBg = roundedBg(this, TAB_COLORS[idx], 2);
        indicator.setBackground(indBg);

        FrameLayout.LayoutParams indLp = new FrameLayout.LayoutParams(dp(24), dp(3));
        indLp.gravity = Gravity.CENTER_HORIZONTAL;
        indicatorWrapper.addView(indicator, indLp);
        tab.addView(indicatorWrapper, new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, dp(5)));

        tabItems[idx] = new TabItem(icon, label, indicator, TAB_COLORS[idx]);
        return tab;
    }

    private void switchTab(int tab) {
        if (currentTab == 4 && tab != 4) pageDiag.onStop();

        currentTab = tab;
        vSetup.setVisibility(tab == 0 ? View.VISIBLE : View.GONE);
        vColetar.setVisibility(tab == 1 ? View.VISIBLE : View.GONE);
        vEditor.setVisibility(tab == 2 ? View.VISIBLE : View.GONE);
        vMacros.setVisibility(tab == 3 ? View.VISIBLE : View.GONE);
        vDiag.setVisibility(tab == 4 ? View.VISIBLE : View.GONE);
        updateTabColors(tab);

        switch (tab) {
            case 0: pageSetup.refresh();   break;
            case 1: pageColetar.refresh(); break;
            case 2: pageEditor.refresh();  break;
            case 3: pageMacros.refresh();  break;
            case 4: pageDiag.onStart();    break;
        }
    }

    private void updateTabColors(int active) {
        if (tabItems == null) return;
        for (int i = 0; i < tabItems.length; i++) {
            TabItem t = tabItems[i];
            if (t == null) continue;
            if (i == active) {
                t.icon.setTextColor(t.color);
                t.label.setTextColor(t.color);
                t.label.setTypeface(Typeface.DEFAULT_BOLD);
                t.label.setAlpha(1f);
                t.icon.setAlpha(1f);
                t.indicator.setVisibility(View.VISIBLE);
            } else {
                t.icon.setTextColor(C_TEXT_DIM);
                t.label.setTextColor(C_TEXT_DIM);
                t.label.setTypeface(Typeface.DEFAULT);

                t.label.setAlpha(0.7f);
                t.icon.setAlpha(0.7f);
                t.indicator.setVisibility(View.INVISIBLE);
            }
        }
    }

    private void startTick() {
        stopTick();
        tickRunnable = new Runnable() {
            @Override public void run() {
                if (currentTab == 1) pageColetar.refresh();
                handler.postDelayed(this, 800);
            }
        };
        handler.postDelayed(tickRunnable, 800);
    }

    private void stopTick() {
        if (tickRunnable != null) {
            handler.removeCallbacks(tickRunnable);
            tickRunnable = null;
        }
    }

    private void reloadMacroEngine() {
        GestureKeyboardService svc = CollectorBridge.getService();
        MacroEngine me = (svc != null) ? svc.getMacroEngine() : null;
        if (me != null) me.reloadMacros();
    }

    private int dp(int v) { return GkUI.dp(this, v); }
}

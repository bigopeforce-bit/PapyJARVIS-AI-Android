package com.papyjarvis.al;

import android.Manifest;
import android.app.Activity;
import android.app.AlertDialog;
import android.content.Context;
import android.content.Intent;
import android.content.SharedPreferences;
import android.content.pm.PackageManager;
import android.os.Build;
import android.os.Bundle;
import android.provider.Settings;
import android.view.Gravity;
import android.view.View;
import android.widget.Button;
import android.widget.EditText;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;
import android.widget.Toast;

public class SetupWizardActivity extends Activity {

    public static final String PREFS_SETUP = "papy_setup";
    public static final String KEY_SETUP_DONE = "papy_setup_done";

    private int step = 0;
    private TextView titleView;
    private TextView bodyView;
    private LinearLayout contentBox;
    private Button backBtn;
    private Button nextBtn;
    private Button skipBtn;
    private String selectedProvider = PapyJarvisPrefs.AI_FREE;
    private String wakeWord = "hey papy";

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        if (isSetupDone(this)) { goToMain(); return; }
        setContentView(buildUi());
        renderStep();
    }

    public static boolean isSetupDone(Context ctx) {
        try { return ctx.getSharedPreferences(PREFS_SETUP, MODE_PRIVATE).getBoolean(KEY_SETUP_DONE, false); }
        catch (Throwable t) { return false; }
    }

    public static void markSetupDone(Context ctx) {
        try { ctx.getSharedPreferences(PREFS_SETUP, MODE_PRIVATE).edit().putBoolean(KEY_SETUP_DONE, true).apply(); }
        catch (Throwable ignored) {}
    }

    private View buildUi() {
        LinearLayout root = new LinearLayout(this);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setPadding(dp(20), dp(24), dp(20), dp(20));
        root.setBackgroundColor(0xFF101318);

        titleView = new TextView(this);
        titleView.setTextColor(0xFFFFFFFF); titleView.setTextSize(24f);
        root.addView(titleView, lpMM());

        bodyView = new TextView(this);
        bodyView.setTextColor(0xFFCBD5E1); bodyView.setTextSize(15f);
        bodyView.setPadding(0, dp(12), 0, dp(12));
        root.addView(bodyView, lpMM());

        ScrollView scroll = new ScrollView(this);
        contentBox = new LinearLayout(this);
        contentBox.setOrientation(LinearLayout.VERTICAL);
        scroll.addView(contentBox, lpMM());
        root.addView(scroll, new LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, 0, 1f));

        LinearLayout buttons = new LinearLayout(this);
        buttons.setOrientation(LinearLayout.HORIZONTAL);
        buttons.setPadding(0, dp(12), 0, 0);
        backBtn = makeButton("Back", 0xFF334155);
        nextBtn = makeButton("Next", 0xFF2563EB);
        skipBtn = makeButton("Skip", 0xFF475569);
        LinearLayout.LayoutParams bLp = new LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f);
        bLp.setMargins(dp(4), 0, dp(4), 0);
        buttons.addView(backBtn, bLp); buttons.addView(skipBtn, bLp); buttons.addView(nextBtn, bLp);
        root.addView(buttons, lpMM());

        backBtn.setOnClickListener(v -> { if (step > 0) { step--; renderStep(); } });
        skipBtn.setOnClickListener(v -> nextStep());
        nextBtn.setOnClickListener(v -> onNext());
        return root;
    }

    private void renderStep() {
        contentBox.removeAllViews();
        backBtn.setVisibility(step == 0 ? View.INVISIBLE : View.VISIBLE);
        skipBtn.setVisibility(step == 1 ? View.VISIBLE : View.GONE);
        nextBtn.setText(step == 3 ? "Finish" : "Next");
        if (step == 0) {
            titleView.setText("Welcome to PapyJARVIS");
            bodyView.setText("Quick setup: PapyJARVIS can listen for your wake word, help with phone tasks, and answer by voice or text. You control permissions and settings.");
            addInfo("What it can do", "• Voice assistant with wake word\n• Phone actions and reminders\n• AI chat with your chosen provider");
            addInfo("Privacy", "Only grant permissions you want. You can change everything later in Settings.");
        } else if (step == 1) {
            titleView.setText("Permissions");
            bodyView.setText("Grant what you need now. You can skip and do it later.");
            addPermButton("Microphone (voice/wake)", Manifest.permission.RECORD_AUDIO, 101);
            if (Build.VERSION.SDK_INT >= 33) addPermButton("Notifications", Manifest.permission.POST_NOTIFICATIONS, 102);
            addPermButton("Calendar (read)", Manifest.permission.READ_CALENDAR, 103);
            addPermButton("Location (optional)", Manifest.permission.ACCESS_FINE_LOCATION, 104);
            addSettingsButton("Notification Listener (read notifications)", Settings.ACTION_NOTIFICATION_LISTENER_SETTINGS);
        } else if (step == 2) {
            titleView.setText("AI & Wake Word");
            bodyView.setText("Choose an AI provider and a wake word. Change these anytime in Settings.");
            addInfo("AI provider (tap to select)", "Selected: " + providerLabel(selectedProvider));
            addProviderOption("Free (no key)", PapyJarvisPrefs.AI_FREE);
            addProviderOption("Kilo Free", PapyJarvisPrefs.AI_KILO_FREE);
            addProviderOption("Gemini (needs key)", PapyJarvisPrefs.AI_GEMINI);
            addWakeWordEditor();
        } else {
            titleView.setText("Wake Training & Finish");
            bodyView.setText("For best wake-word detection, open Settings to train/tune wake. Then finish setup.");
            addSettingsButton("Open PapyJARVIS Settings (wake training)", null);
            addInfo("Ready", "Tap Finish to start using PapyJARVIS.");
        }
    }

    private void addInfo(String heading, String text) {
        TextView h = new TextView(this); h.setText(heading); h.setTextColor(0xFFFFFFFF); h.setTextSize(16f); h.setPadding(0, dp(8), 0, dp(4));
        contentBox.addView(h, lpMM());
        TextView t = new TextView(this); t.setText(text); t.setTextColor(0xFFCBD5E1); t.setTextSize(14f); t.setPadding(0, 0, 0, dp(8));
        t.setTag("info_" + heading);
        contentBox.addView(t, lpMM());
    }

    private void addPermButton(String label, final String permission, final int reqCode) {
        Button b = makeButton(label, 0xFF1F2937);
        b.setOnClickListener(v -> {
            try {
                if (Build.VERSION.SDK_INT >= 23) {
                    if (checkSelfPermission(permission) == PackageManager.PERMISSION_GRANTED) {
                        Toast.makeText(this, "Already granted.", Toast.LENGTH_SHORT).show();
                    } else { requestPermissions(new String[]{permission}, reqCode); }
                } else { Toast.makeText(this, "Granted on this Android version.", Toast.LENGTH_SHORT).show(); }
            } catch (Throwable t) { Toast.makeText(this, "Could not request permission.", Toast.LENGTH_SHORT).show(); }
        });
        LinearLayout.LayoutParams lp = lpMM(); lp.setMargins(0, dp(6), 0, dp(6)); contentBox.addView(b, lp);
    }

    private void addSettingsButton(String label, final String action) {
        Button b = makeButton(label, 0xFF1F2937);
        b.setOnClickListener(v -> {
            try {
                Intent i = (action == null) ? new Intent(this, SettingsActivity.class) : new Intent(action);
                startActivity(i);
            } catch (Throwable t) { Toast.makeText(this, "Could not open settings screen.", Toast.LENGTH_SHORT).show(); }
        });
        LinearLayout.LayoutParams lp = lpMM(); lp.setMargins(0, dp(6), 0, dp(6)); contentBox.addView(b, lp);
    }

    private void addProviderOption(String label, final String value) {
        Button b = makeButton(label, 0xFF334155);
        b.setOnClickListener(v -> { selectedProvider = value; refreshProviderNote(); Toast.makeText(this, "Selected: " + providerLabel(value), Toast.LENGTH_SHORT).show(); });
        LinearLayout.LayoutParams lp = lpMM(); lp.setMargins(0, dp(4), 0, dp(4)); contentBox.addView(b, lp);
    }

    private void refreshProviderNote() {
        for (int i = 0; i < contentBox.getChildCount(); i++) {
            View v = contentBox.getChildAt(i);
            if (v instanceof TextView && "info_AI provider (tap to select)".equals(v.getTag())) {
                ((TextView) v).setText("Selected: " + providerLabel(selectedProvider));
                return;
            }
        }
    }

    private void addWakeWordEditor() {
        TextView h = new TextView(this); h.setText("Wake word"); h.setTextColor(0xFFFFFFFF); h.setTextSize(16f); h.setPadding(0, dp(12), 0, dp(4));
        contentBox.addView(h, lpMM());
        final EditText input = new EditText(this);
        input.setTextColor(0xFFFFFFFF); input.setHintTextColor(0xFF94A3B8); input.setHint("e.g. hey papy");
        input.setText(wakeWord); input.setSingleLine(true); input.setBackgroundColor(0xFF1F2937);
        input.setPadding(dp(12), dp(10), dp(12), dp(10));
        contentBox.addView(input, lpMM());
        Button save = makeButton("Save wake word", 0xFF334155);
        save.setOnClickListener(v -> {
            String t = input.getText() == null ? "" : input.getText().toString().trim();
            if (t.isEmpty()) { Toast.makeText(this, "Wake word cannot be empty.", Toast.LENGTH_SHORT).show(); return; }
            wakeWord = t; Toast.makeText(this, "Wake word saved for setup.", Toast.LENGTH_SHORT).show();
        });
        LinearLayout.LayoutParams lp = lpMM(); lp.setMargins(0, dp(6), 0, dp(6)); contentBox.addView(save, lp);
    }

    private void onNext() {
        if (step == 2) applySelections();
        if (step >= 3) { finishSetup(); return; }
        nextStep();
    }

    private void nextStep() { if (step < 3) { step++; renderStep(); } }

    private void applySelections() {
        try { PapyJarvisPrefs.setAiProvider(this, selectedProvider); } catch (Throwable ignored) {}
        try { PapyJarvisPrefs.setWakeWord(this, (wakeWord == null || wakeWord.trim().isEmpty()) ? "hey papy" : wakeWord.trim()); } catch (Throwable ignored) {}
    }

    private void finishSetup() {
        applySelections();
        markSetupDone(this);
        Toast.makeText(this, "Setup complete, Sir.", Toast.LENGTH_SHORT).show();
        goToMain();
    }

    private void goToMain() {
        try { Intent i = new Intent(this, MainActivity.class); i.addFlags(Intent.FLAG_ACTIVITY_CLEAR_TOP | Intent.FLAG_ACTIVITY_NEW_TASK); startActivity(i); }
        catch (Throwable ignored) {}
        finish();
    }

    private Button makeButton(String text, int bg) {
        Button b = new Button(this); b.setText(text); b.setAllCaps(false); b.setTextColor(0xFFFFFFFF);
        b.setBackgroundColor(bg); b.setPadding(dp(10), dp(10), dp(10), dp(10)); return b;
    }

    private LinearLayout.LayoutParams lpMM() { return new LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT); }
    private int dp(int v) { return (int) (v * getResources().getDisplayMetrics().density + 0.5f); }
    private String providerLabel(String p) {
        if (PapyJarvisPrefs.AI_GEMINI.equals(p)) return "Gemini";
        if (PapyJarvisPrefs.AI_KILO_FREE.equals(p)) return "Kilo Free";
        return "Free";
    }

    @Override
    public void onBackPressed() {
        if (step > 0) { step--; renderStep(); return; }
        new AlertDialog.Builder(this).setTitle("Exit setup?").setMessage("You can finish setup later, but PapyJARVIS may not be fully ready.")
                .setPositiveButton("Exit", (d, w) -> { markSetupDone(this); goToMain(); })
                .setNegativeButton("Stay", null).show();
    }
}

package com.papyjarvis.al;

import android.Manifest;
import android.app.Activity;
import android.app.AlertDialog;
import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;
import android.content.IntentFilter;
import android.content.pm.PackageManager;
import android.graphics.Bitmap;
import android.graphics.Color;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.os.Build;
import android.provider.MediaStore;
import android.provider.Settings;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.speech.RecognitionListener;
import android.speech.RecognizerIntent;
import android.speech.SpeechRecognizer;
import android.view.Gravity;
import android.view.View;
import android.view.inputmethod.EditorInfo;
import android.widget.Button;
import android.widget.EditText;
import android.widget.HorizontalScrollView;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;
import java.text.SimpleDateFormat;
import java.util.ArrayList;
import java.util.Date;
import java.util.List;
import java.util.Locale;

public class MainActivity extends Activity {

    private static final int REQ_PERMS = 1002;
    private static final int REQ_CAMERA = 1003;

    private ArcReactorView reactorView;
    private TextView stateLabel;
    private TextView rootBadge, subTitleTv;
    private TextView cpuCard, ramCard, batCard;
    private LinearLayout chatContainer;
    private ScrollView logScroll;
    private EditText inputBox;

    private final Handler handler = new Handler(Looper.getMainLooper());
    private boolean rootAvailable = false;
    private SpeechRecognizer inAppRecognizer;
    private boolean inAppListening = false;

    private final BroadcastReceiver serviceReceiver = new BroadcastReceiver() {
        @Override
        public void onReceive(Context context, Intent intent) {
            String type = intent.getStringExtra(PapyJarvisService.EXTRA_EVENT_TYPE);
            String text = intent.getStringExtra(PapyJarvisService.EXTRA_TEXT);
            if ("WAKE".equals(type)) {
                reactorView.setState(ArcReactorView.State.LISTENING);
                reactorView.setActiveNode("VOICE");
                stateLabel.setText("LISTENING // THE GROVE IS AWAKE");
            } else if ("USER".equals(type) && text != null) {
                appendLog("YOU", text, "#A7F3D0");
            } else if ("AGENT".equals(type) && text != null) {
                reactorView.setState(ArcReactorView.State.THINKING);
                reactorView.setActiveNode("VISION");
                appendLog("AGENT", text, "#FDE68A");
            } else if ("PAPYJARVIS".equals(type) && text != null) {
                appendLog("PapyJARVIS-Al-Android", text, "#7CFF9B");
                reactorView.setState(ArcReactorView.State.STANDBY);
                stateLabel.setText("BIO-CORE ONLINE // TAP THE SEED TO SPEAK");
            }
        }
    };

    private final Runnable telemetryTicker = new Runnable() {
        @Override
        public void run() {
            updateTelemetry();
            handler.postDelayed(this, 3000);
        }
    };


    @Override
    protected void onNewIntent(Intent intent) {
        super.onNewIntent(intent);
        setIntent(intent);
        handleIntentAction(intent);
    }

    private void handleIntentAction(Intent intent) {
        if (intent == null) return;
        String a = intent.getStringExtra("papy_action");
        if ("ocr_camera".equals(a)) {
            PapyJarvisPrefs.setPendingCameraMode(this, "ocr");
            try {
                Intent cam = new Intent(MediaStore.ACTION_IMAGE_CAPTURE);
                startActivityForResult(cam, REQ_CAMERA);
            } catch (Throwable t) { appendLog("VISION", "Camera unavailable: " + t.getMessage(), "#FDE68A"); }
        }
        if ("camera_capture".equals(a)) {
            String mode = intent.getStringExtra("papy_camera_mode");
            PapyJarvisPrefs.setPendingCameraMode(this, mode == null ? "vision" : mode);
            try {
                Intent cam = new Intent(MediaStore.ACTION_IMAGE_CAPTURE);
                if ("selfie".equals(mode)) cam.putExtra("android.intent.extras.CAMERA_FACING", 1);
                startActivityForResult(cam, REQ_CAMERA);
            } catch (Throwable t) { appendLog("VISION", "Camera unavailable: " + t.getMessage(), "#FDE68A"); }
        }
    }
    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        RootShell.init(this);
        buildCyberpunkHud();
        requestNeededPermissions();
        if (!SetupWizardActivity.isSetupDone(this)) {
            startActivity(new Intent(this, SetupWizardActivity.class));
        }

        new Thread(() -> {
            String priv = RootShell.getActivePrivilegeMode();
            rootAvailable = !RootShell.PRIV_NONE.equals(priv);
            if (rootAvailable) {
                RootShell.grantSystemPermissionsSelf(this);
            }
            runOnUiThread(() -> {
                applyPrivilegeBadge(priv);
                startPapyJarvisService();
                handleIntentAction(getIntent());
            });
        }).start();

        appendLog("PapyJARVIS-Al-Android", "Bio-neural systems awake and ready, " + PapyJarvisPrefs.getCallName(this) + ".", "#7CFF9B");
    }

    private void applyPrivilegeBadge(String priv) {
        if (rootBadge == null) return;
        if (RootShell.PRIV_ROOT.equals(priv)) {
            rootBadge.setText("● ROOT");
            rootBadge.setTextColor(Color.parseColor("#7CFF9B"));
            rootBadge.setBackground(cyberBox(themeFill("#331A4D36","#0B2218"), "#A7F3D0", 1, 20));
        } else if (RootShell.PRIV_ADB.equals(priv)) {
            rootBadge.setText("● IN-APP ADB");
            rootBadge.setTextColor(Color.parseColor("#7CFF9B"));
            rootBadge.setBackground(cyberBox(themeFill("#33164A44","#0A2320"), "#99A7F3D0", 1, 20));
        } else {
            rootBadge.setText("● NO PRIV");
            rootBadge.setTextColor(Color.parseColor("#FF3366"));
            rootBadge.setBackground(cyberBox(themeFill("#334A1A22","#2A1116"), "#AAFB7185", 1, 20));
        }
    }

    private void buildCyberpunkHud() {
        LinearLayout root = new LinearLayout(this);
        root.setOrientation(LinearLayout.VERTICAL);
        if (isGlassTheme()) {
            GradientDrawable bg = new GradientDrawable(GradientDrawable.Orientation.TOP_BOTTOM,
                new int[]{Color.parseColor("#0B1F18"), Color.parseColor("#07110D"), Color.parseColor("#050D0A")});
            root.setBackground(bg);
        } else {
            root.setBackgroundColor(Color.parseColor("#07110D"));
        }
        int pad = dp(14);
        root.setPadding(pad, dp(10), pad, pad);

        // Top Header Bar
        LinearLayout header = new LinearLayout(this);
        header.setOrientation(LinearLayout.HORIZONTAL);
        header.setGravity(Gravity.CENTER_VERTICAL);

        LinearLayout titleCol = new LinearLayout(this);
        titleCol.setOrientation(LinearLayout.VERTICAL);

        TextView title = new TextView(this);
        title.setText("PapyJARVIS-Al-Android");
        title.setTextColor(Color.parseColor("#ECFDF5"));
        title.setTextSize(19f);
        title.setTypeface(Typeface.SANS_SERIF, Typeface.BOLD);
        title.setLetterSpacing(0.12f);
        titleCol.addView(title);

        subTitleTv = new TextView(this);
        subTitleTv.setText("BIO-NEURAL CORE • " + PapyJarvisPrefs.getProviderLabel(PapyJarvisPrefs.getAiProvider(this)));
        subTitleTv.setTextColor(Color.parseColor("#7CFF9B"));
        subTitleTv.setTextSize(9.5f);
        subTitleTv.setTypeface(Typeface.MONOSPACE, Typeface.BOLD);
        subTitleTv.setLetterSpacing(0.14f);
        titleCol.addView(subTitleTv);

        header.addView(titleCol, new LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f));

        rootBadge = new TextView(this);
        rootBadge.setText("● AWAKENING");
        rootBadge.setTextColor(Color.parseColor("#FDE68A"));
        rootBadge.setTextSize(10.5f);
        rootBadge.setTypeface(Typeface.MONOSPACE, Typeface.BOLD);
        rootBadge.setPadding(dp(10), dp(5), dp(10), dp(5));
        rootBadge.setBackground(cyberBox(themeFill("#1A1C3A2E","#10241B"), themeStroke("#66CFFAE3","#2F6B56"), 1, 22));
        header.addView(rootBadge);

        Button settingsBtn = new Button(this);
        settingsBtn.setText("⚙ SETTINGS");
        settingsBtn.setTextColor(Color.parseColor("#ECFDF5"));
        settingsBtn.setTextSize(10.5f);
        settingsBtn.setTypeface(Typeface.SANS_SERIF, Typeface.BOLD);
        settingsBtn.setPadding(dp(12), 0, dp(12), 0);
        settingsBtn.setBackground(cyberBox(themeFill("#1A1C3A2E","#10241B"), themeStroke("#88CFFAE3","#7CFF9B"), 1, 22));
        LinearLayout.LayoutParams cfgLp = new LinearLayout.LayoutParams(LinearLayout.LayoutParams.WRAP_CONTENT, dp(34));
        cfgLp.leftMargin = dp(8);
        settingsBtn.setOnClickListener(v -> startActivity(new Intent(this, SettingsActivity.class)));
        header.addView(settingsBtn, cfgLp);

        root.addView(header);

        // Neon gradient divider line
        View div = new View(this);
        GradientDrawable divGrad = new GradientDrawable(
            GradientDrawable.Orientation.LEFT_RIGHT,
            new int[]{Color.TRANSPARENT, Color.parseColor("#7CFF9B"), Color.parseColor("#2DD4BF"), Color.TRANSPARENT}
        );
        div.setBackground(divGrad);
        LinearLayout.LayoutParams divLp = new LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, dp(1));
        divLp.topMargin = dp(8);
        root.addView(div, divLp);

        // Sleek Telemetry Strip
        LinearLayout telRow = new LinearLayout(this);
        telRow.setOrientation(LinearLayout.HORIZONTAL);
        LinearLayout.LayoutParams telLp = new LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT);
        telLp.topMargin = dp(8);

        cpuCard = makeTelemetryCard("CPU\n-- MHz", "#7CFF9B");
        ramCard = makeTelemetryCard("RAM\n-- / --", "#2DD4BF");
        batCard = makeTelemetryCard("POWER\n--%", "#7CFF9B");

        telRow.addView(cpuCard, cardLp(0));
        telRow.addView(ramCard, cardLp(dp(8)));
        telRow.addView(batCard, cardLp(dp(8)));
        root.addView(telRow, telLp);

        // Arc Reactor & Reasoning-Graph Centerpiece
        reactorView = new ArcReactorView(this);
        LinearLayout.LayoutParams arcLp = new LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, dp(210));
        arcLp.gravity = Gravity.CENTER_HORIZONTAL;
        arcLp.topMargin = dp(2);
        reactorView.setOnCoreClickListener(this::startVoiceInput);
        reactorView.setOnNodeClickListener(this::showNodeOverview);
        root.addView(reactorView, arcLp);

        stateLabel = new TextView(this);
        stateLabel.setText("BIO-CORE ONLINE // TAP THE SEED TO SPEAK");
        stateLabel.setTextColor(Color.parseColor("#A7F3D0"));
        stateLabel.setTextSize(10.5f);
        stateLabel.setTypeface(Typeface.MONOSPACE, Typeface.BOLD);
        stateLabel.setGravity(Gravity.CENTER);
        root.addView(stateLabel);

        // Quick Action Pills
        HorizontalScrollView chipScroll = new HorizontalScrollView(this);
        chipScroll.setHorizontalScrollBarEnabled(false);
        LinearLayout.LayoutParams chipScrollLp = new LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT);
        chipScrollLp.topMargin = dp(8);

        LinearLayout chipRow = new LinearLayout(this);
        chipRow.setOrientation(LinearLayout.HORIZONTAL);
        String qa = PapyJarvisPrefs.getQuickActions(this);
        String[] chips = qa.split("\\|");
        boolean had = false;
        for (String raw : chips) {
            final String label = raw == null ? "" : raw.trim();
            if (label.isEmpty()) continue;
            had = true;
            addChip(chipRow, label.toUpperCase(Locale.ROOT), () -> runQuickAction(label));
        }
        if (!had) {
            addChip(chipRow, "BRIEF", () -> runQuickAction("BRIEF"));
        }
        addChip(chipRow, "MORNING", () -> runQuickAction("MORNING ROUTINE"));
        addChip(chipRow, "NIGHT", () -> runQuickAction("NIGHT ROUTINE"));
        addChip(chipRow, "DIAG", () -> showDiagnostics());
        addChip(chipRow, "LOG", () -> showActionLog());
        addChip(chipRow, "UNDO", () -> submitCommand("undo"));
        addChip(chipRow, "STOP", () -> {
            Intent si = new Intent(this, PapyJarvisService.class);
            si.setAction(PapyJarvisService.ACTION_STOP_AGENT);
            startForegroundService(si);
            appendLog("SYSTEM", "All agents/actions stopped.", "#FDE68A");
        });
        addChip(chipRow, "CONFIRM", () -> {
            Intent ci = new Intent(this, PapyJarvisService.class);
            ci.setAction(PapyJarvisService.ACTION_CONFIRM_DANGEROUS);
            startForegroundService(ci);
        });
        addChip(chipRow, "REMIND", () -> submitCommand("remind me in 10 minutes to drink water"));
        addChip(chipRow, "CALENDAR", () -> submitCommand("what is on my calendar today"));
        addChip(chipRow, "HOME", () -> submitCommand("home assistant status"));
        addChip(chipRow, "PLUGINS", () -> showPluginsQuickDialog());
        addChip(chipRow, "TRAIN WAKE", () -> startActivity(new Intent(this, SettingsActivity.class)));
        addChip(chipRow, "CAMERA", () -> {
            PapyJarvisPrefs.setPendingCameraMode(this, "vision");
            Intent cam = new Intent(MediaStore.ACTION_IMAGE_CAPTURE);
            try { startActivityForResult(cam, REQ_CAMERA); }
            catch (Throwable t) { appendLog("VISION", "Camera unavailable: " + t.getMessage(), "#FDE68A"); }
        });
        addChip(chipRow, "OCR CAM", () -> {
            PapyJarvisPrefs.setPendingCameraMode(this, "ocr");
            Intent cam = new Intent(MediaStore.ACTION_IMAGE_CAPTURE);
            try { startActivityForResult(cam, REQ_CAMERA); }
            catch (Throwable t) { appendLog("VISION", "Camera unavailable: " + t.getMessage(), "#FDE68A"); }
        });
        addChip(chipRow, "CLEAR", () -> {
            chatContainer.removeAllViews();
            GeminiBrain.clearHistory();
            appendLog("PapyJARVIS-Al-Android", "Console cleared, " + PapyJarvisPrefs.getCallName(this) + ".", "#7CFF9B");
        });
        chipScroll.addView(chipRow);
        root.addView(chipScroll, chipScrollLp);

        // Chat Bubble Feed
        logScroll = new ScrollView(this);
        logScroll.setBackground(cyberBox(themeFill("#1414271F","#0A1914"), themeStroke("#44A7F3D0","#2F6B56"), 1, 22));
        logScroll.setPadding(dp(10), dp(10), dp(10), dp(10));
        logScroll.setVerticalScrollBarEnabled(false);
        LinearLayout.LayoutParams logLp = new LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, 0, 1f);
        logLp.topMargin = dp(8);

        chatContainer = new LinearLayout(this);
        chatContainer.setOrientation(LinearLayout.VERTICAL);
        chatContainer.addOnLayoutChangeListener((v, l, t, r, b, ol, ot, or, ob) -> {
            if (b != ob) {
                logScroll.post(() -> logScroll.smoothScrollTo(0, b));
            }
        });
        logScroll.addOnLayoutChangeListener((v, l, t, r, b, ol, ot, or, ob) -> {
            if ((b - t) != (ob - ot)) {
                logScroll.postDelayed(() -> logScroll.smoothScrollTo(0, chatContainer.getBottom()), 50);
            }
        });
        logScroll.addView(chatContainer, new LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT));
        root.addView(logScroll, logLp);

        // Modern Pill Input Dock
        LinearLayout inputBar = new LinearLayout(this);
        inputBar.setOrientation(LinearLayout.HORIZONTAL);
        inputBar.setGravity(Gravity.CENTER_VERTICAL);
        inputBar.setBackground(cyberBox(themeFill("#181A332A","#0D211A"), themeStroke("#55A7F3D0","#2F6B56"), 1, 26));
        inputBar.setPadding(dp(14), dp(5), dp(6), dp(5));
        LinearLayout.LayoutParams barLp = new LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT);
        barLp.topMargin = dp(10);

        inputBox = new EditText(this);
        inputBox.setHint("Whisper to the bio-core...");
        inputBox.setHintTextColor(Color.parseColor("#6B9A86"));
        inputBox.setTextColor(Color.parseColor("#ECFDF5"));
        inputBox.setTextSize(14f);
        inputBox.setTypeface(Typeface.SANS_SERIF);
        inputBox.setBackground(null);
        inputBox.setPadding(0, dp(6), dp(8), dp(6));
        inputBox.setImeOptions(EditorInfo.IME_ACTION_SEND);
        inputBox.setSingleLine(true);
        inputBox.setOnEditorActionListener((v, actionId, event) -> {
            sendFromInput();
            return true;
        });
        inputBox.setOnFocusChangeListener((v, hasFocus) -> {
            if (hasFocus) {
                logScroll.postDelayed(() -> logScroll.smoothScrollTo(0, chatContainer.getBottom()), 250);
            }
        });
        inputBar.addView(inputBox, new LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f));

        Button micBtn = new Button(this);
        micBtn.setText("MIC");
        micBtn.setTextColor(Color.parseColor("#07110D"));
        micBtn.setTextSize(11f);
        micBtn.setTypeface(Typeface.SANS_SERIF, Typeface.BOLD);
        micBtn.setBackground(cyberBox(themeFill("#997CFF9B","#7CFF9B"), "#CCECFDF5", 1, 22));
        micBtn.setPadding(0, 0, 0, 0);
        LinearLayout.LayoutParams micLp = new LinearLayout.LayoutParams(dp(48), dp(36));
        micLp.rightMargin = dp(6);
        micBtn.setOnClickListener(v -> startVoiceInput());
        inputBar.addView(micBtn, micLp);

        Button sendBtn = new Button(this);
        sendBtn.setText("➤");
        sendBtn.setTextColor(Color.parseColor("#7CFF9B"));
        sendBtn.setTextSize(15f);
        sendBtn.setBackground(cyberBox(themeFill("#22245A40","#123126"), themeStroke("#99CFFAE3","#7CFF9B"), 1, 22));
        sendBtn.setPadding(0, 0, 0, 0);
        LinearLayout.LayoutParams sendLp = new LinearLayout.LayoutParams(dp(44), dp(36));
        sendBtn.setOnClickListener(v -> sendFromInput());
        inputBar.addView(sendBtn, sendLp);

        root.addView(inputBar, barLp);
        root.setOnApplyWindowInsetsListener((v, insets) -> {
            android.graphics.Insets sys = insets.getInsets(android.view.WindowInsets.Type.systemBars() | android.view.WindowInsets.Type.ime());
            v.setPadding(pad + sys.left, dp(10) + sys.top, pad + sys.right, pad + sys.bottom);
            return insets;
        });
        setContentView(root);
    }


    private void showPluginsQuickDialog() {
        EditText et = new EditText(this);
        et.setHint("e.g. check status");
        new AlertDialog.Builder(this).setTitle("Run voice plugin")
            .setMessage(PluginEngine.listPlugins(this))
            .setView(et)
            .setPositiveButton("RUN", (d, w) -> {
                String r = PluginEngine.handleCommand(this, et.getText().toString());
                if (r != null) { appendLog("PLUGIN", r, "#7CFF9B"); speakIfEnabled(r); }
                else appendLog("PLUGIN", "No plugin matched that phrase.", "#FDE68A");
            })
            .setNegativeButton("MANAGE", (d, w) -> startActivity(new Intent(this, SettingsActivity.class)))
            .setNeutralButton("CLOSE", null).show();
    }

    private void runQuickAction(String label) {
        String l = label.trim().toUpperCase(Locale.ROOT);
        if (l.equals("BRIEF") || l.equals("BRIEFING")) {
            appendLog("YOU", "Daily Briefing", "#A7F3D0");
            reactorView.setState(ArcReactorView.State.THINKING);
            reactorView.setActiveNode("TOOLS");
            stateLabel.setText("GENERATING BRIEFING...");
            new Thread(() -> {
                String brief = GeminiBrain.generateBriefing(this);
                runOnUiThread(() -> {
                    appendLog("PapyJARVIS-Al-Android", brief, "#7CFF9B");
                    speakIfEnabled(brief);
                    reactorView.setState(ArcReactorView.State.STANDBY);
                    stateLabel.setText("BIO-CORE ONLINE // TAP THE SEED TO SPEAK");
                });
            }).start();
            return;
        }
        if (l.equals("NEWS")) { submitCommand("Search latest top world and tech news today"); return; }
        if (l.equals("WEATHER")) { submitCommand("What is the weather right now?"); return; }
        if (l.equals("MEM") || l.equals("MEMORY")) { appendLog("MEMORY", PapyJarvisMemory.getSummary(this), "#FDE68A"); return; }
        if (l.equals("BOOST")) {
            appendLog("ROOT $", "am kill-all && drop_caches", "#7CFF9B");
            new Thread(() -> {
                RootShell.exec("am kill-all && sync && echo 3 > /proc/sys/vm/drop_caches", 5000);
                runOnUiThread(() -> {
                    appendLog("PapyJARVIS-Al-Android", "Background memory optimized.", "#7CFF9B");
                    speakIfEnabled("Background memory optimized.");
                });
            }).start();
            return;
        }
        if (l.equals("STATUS") || l.equals("SYS CHECK")) { submitCommand("battery status"); return; }
        if (l.equals("MORNING ROUTINE") || l.equals("MORNING")) { submitCommand(PapyJarvisPrefs.getRoutineMorning(this)); return; }
        if (l.equals("NIGHT ROUTINE") || l.equals("NIGHT")) { submitCommand(PapyJarvisPrefs.getRoutineNight(this)); return; }
        submitCommand(label);
    }

    private void showDiagnostics() {
        StringBuilder sb = new StringBuilder();
        sb.append("Mic: ").append(checkSelfPermission(android.Manifest.permission.RECORD_AUDIO) == android.content.pm.PackageManager.PERMISSION_GRANTED ? "OK" : "MISSING").append("\n");
        sb.append("Overlay: ").append(Settings.canDrawOverlays(this) ? "OK" : "MISSING").append("\n");
        sb.append("Notifications: ").append((Build.VERSION.SDK_INT < 33 || checkSelfPermission(android.Manifest.permission.POST_NOTIFICATIONS) == android.content.pm.PackageManager.PERMISSION_GRANTED) ? "OK" : "MISSING").append("\n");
        sb.append("Wake: ").append(PapyJarvisPrefs.getWakeMode(this)).append(" / ").append(PapyJarvisPrefs.getWakeEngine(this)).append("\n");
        sb.append("Wake word: ").append(PapyJarvisPrefs.getWakeWord(this)).append("\n");
        sb.append("Speech: ").append(android.speech.SpeechRecognizer.isRecognitionAvailable(this) ? "OK" : "MISSING").append("\n");
        sb.append("AI: ").append(PapyJarvisPrefs.getProviderLabel(PapyJarvisPrefs.getAiProvider(this))).append("\n");
        sb.append("ADB/Root: ").append(AdbBridge.isAdbReady(this) ? "ADB ready" : "not ready").append("\n");
        appendLog("DIAG", sb.toString().trim(), "#FDE68A");
        speakIfEnabled("Diagnostics complete, Sir. Check the console.");
    }

    private void showActionLog() {
        String log = PapyJarvisPrefs.getActionLog(this);
        if (log == null || log.trim().isEmpty()) log = "No actions logged yet.";
        appendLog("ACTION LOG", log.length() > 1200 ? log.substring(0, 1200) + "\n..." : log, "#D1FAE5");
    }
    private TextView makeTelemetryCard(String text, String accentHex) {
        TextView tv = new TextView(this);
        tv.setText(text);
        tv.setTextColor(Color.parseColor("#ECFDF5"));
        tv.setTextSize(11f);
        tv.setTypeface(Typeface.MONOSPACE, Typeface.BOLD);
        tv.setGravity(Gravity.CENTER);
        tv.setLineSpacing(2f, 1.15f);
        tv.setPadding(dp(8), dp(9), dp(8), dp(9));
        if (isGlassTheme()) {
            GradientDrawable gd = new GradientDrawable(
                GradientDrawable.Orientation.TOP_BOTTOM,
                new int[]{Color.parseColor("#2A1C3A2E"), Color.parseColor("#1414271F")}
            );
            gd.setStroke(dp(1), Color.parseColor(accentHex));
            gd.setCornerRadius(dp(18));
            tv.setBackground(gd);
        } else {
            GradientDrawable gd = new GradientDrawable(
                GradientDrawable.Orientation.TOP_BOTTOM,
                new int[]{Color.parseColor("#123126"), Color.parseColor("#0A1914")}
            );
            gd.setStroke(dp(1), Color.parseColor(accentHex));
            gd.setCornerRadius(dp(14));
            tv.setBackground(gd);
        }
        return tv;
    }

    private LinearLayout.LayoutParams cardLp(int leftMargin) {
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f);
        lp.leftMargin = leftMargin;
        return lp;
    }

    private void addChip(LinearLayout parent, String label, Runnable action) {
        Button b = new Button(this);
        b.setText(label);
        b.setTextColor(Color.parseColor("#A7F3D0"));
        b.setTextSize(10.5f);
        b.setTypeface(Typeface.SANS_SERIF, Typeface.BOLD);
        b.setBackground(cyberBox(themeFill("#1A1E3D30","#10281F"), themeStroke("#88CFFAE3","#2F6B56"), 1, 22));
        b.setPadding(dp(12), 0, dp(12), 0);
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(LinearLayout.LayoutParams.WRAP_CONTENT, dp(32));
        lp.rightMargin = dp(6);
        b.setOnClickListener(v -> action.run());
        parent.addView(b, lp);
    }

    private GradientDrawable cyberBox(String fillHex, String strokeHex, int strokeDp, int radiusDp) {
        GradientDrawable gd = new GradientDrawable();
        gd.setColor(Color.parseColor(fillHex));
        gd.setStroke(dp(strokeDp), Color.parseColor(strokeHex));
        gd.setCornerRadius(dp(radiusDp));
        return gd;
    }


    private boolean isGlassTheme() {
        try { return PapyJarvisPrefs.THEME_GLASS.equals(PapyJarvisPrefs.getAppearanceTheme(this)); }
        catch (Throwable t) { return true; }
    }

    private String themeFill(String glass, String solid) {
        return isGlassTheme() ? glass : solid;
    }

    private String themeStroke(String glass, String solid) {
        return isGlassTheme() ? glass : solid;
    }
    private int dp(int v) {
        return (int) (v * getResources().getDisplayMetrics().density);
    }

    private void sendFromInput() {
        String txt = inputBox.getText().toString().trim();
        if (txt.isEmpty()) return;
        inputBox.setText("");
        submitCommand(txt);
    }

    private void submitCommand(String text) {
        appendLog("YOU", text, "#A7F3D0");
        if (SafePanic.isPanic(text)) {
            chatContainer.removeAllViews();
            appendLog("PAPYJARVIS", "Panic mode activated. Cleared screen, stopping agents, locking.", "#FCA5A5");
            Intent si = new Intent(this, PapyJarvisService.class);
            si.setAction(PapyJarvisService.ACTION_STOP_AGENT);
            startForegroundService(si);
            AppLock.setEnabled(this, true); AppLock.markLocked();
            return;
        }
        reactorView.setState(ArcReactorView.State.THINKING);
        reactorView.setActiveNode("NEURAL");
        stateLabel.setText("PROCESSING // NEURAL CORE");

        new Thread(() -> {
            try {
                String resolvedPhrase = CustomPhrases.resolve(this, text);
                if (resolvedPhrase != null && !resolvedPhrase.isEmpty()) {
                    submitCommand(resolvedPhrase);
                    return;
                }
            } catch (Throwable ignored) {}
            String offline = RootShell.tryOfflineCommand(this, text);
            if (offline == null) {
                offline = PluginEngine.handleCommand(this, text);
                if (offline == null) offline = SmartHomeBridge.handleCommand(this, text);
                if (offline == null) offline = CalendarBridge.handleCommand(this, text);
                if (offline == null) offline = MemoryPlus.handleCommand(this, text);
                if (offline == null) offline = Journal.handleCommand(this, text);
                if (offline == null) offline = RoutineEngine.handleCommand(this, text);
                if (offline == null) offline = NotificationBridge.handleCommand(this, text);
                if (offline == null) offline = MediaControl.handleCommand(this, text);
                if (offline == null) offline = ScreenReaderVoice.handleCommand(this, text);
                if (offline == null) offline = TranslationEngine.handleCommand(this, text);
                if (offline == null) offline = EmergencyBridge.handleCommand(this, text);
                if (offline == null) offline = LocationRoutines.handleCommand(this, text);
                if (offline == null) offline = BtDeviceRoutines.handleCommand(this, text);
                if (offline == null) offline = Briefings.handleCommand(this, text);
                if (offline == null) offline = AppLock.handleCommand(this, text);
                if (offline == null) offline = VoiceSettingsParser.handleCommand(this, text);
            if (offline == null) offline = ClipboardBridge.handleCommand(this, text);
            if (offline == null) offline = TimerReminder.handleCommand(this, text);
            if (offline == null) offline = QuickTemplates.handleCommand(this, text);
            if (offline == null) offline = Diagnostics.handleCommand(this, text);
            if (offline == null) offline = ShellCraft.handleCommand(this, text);
            if (offline == null) offline = ScreenDump.handleCommand(this, text);
            if (offline == null) offline = Scenes.handleCommand(this, text);
            if (offline == null) offline = NightlySummary.handleCommand(this, text);
            if (offline == null) offline = DataExport.handleCommand(this, text);
            if (offline == null) offline = OpenByVoice.handleCommand(this, text);
            if (offline == null) offline = ScreenshotBridge.handleCommand(this, text);
            if (offline == null) offline = WeatherTrigger.handleCommand(this, text);
            if (offline == null) offline = DeviceActions.handleCommand(this, text);
            if (offline == null) offline = FocusSchedule.handleCommand(this, text);
            if (offline == null) offline = FlashlightTools.handleCommand(this, text);
            if (offline == null) offline = QuickCalc.handleCommand(this, text);
            if (offline == null) offline = ContactsBridge.handleCommand(this, text);
            if (offline == null) offline = OcrBridge.handleCommand(this, text);
            if (offline == null) offline = FindFiles.handleCommand(this, text);
            if (offline == null) offline = Profiles.handleCommand(this, text);
            if (offline == null) offline = Macros.handleCommand(this, text);
            if (offline == null) offline = BackupRestore.handleCommand(this, text);
            if (offline == null) offline = SmartNotify.handleCommand(this, text);
            if (offline == null) offline = QuickLists.handleCommand(this, text);
            if (offline == null) offline = ParkingSpot.handleCommand(this, text);
            if (offline == null) offline = ChargingRoutines.handleCommand(this, text);
            if (offline == null) offline = PrivacyMode.handleCommand(this, text);
            if (offline == null) offline = DrivingDashboard.handleCommand(this, text);
            if (offline == null) offline = HelpCatalog.handleCommand(this, text);
            if (offline == null) offline = CalendarAware.handleCommand(this, text);
            if (offline == null) offline = FindMyPhone.handleCommand(this, text);
            if (offline == null) offline = CaptureInbox.handleCommand(this, text);
            if (offline == null) offline = ThermalGuard.handleCommand(this, text);
            if (offline == null) offline = SavedPlaces.handleCommand(this, text);
            if (offline == null) offline = CustomPhrases.handleCommand(this, text);
            if (offline == null) offline = Habits.handleCommand(this, text);
            if (offline == null) offline = HealthLog.handleCommand(this, text);
            if (offline == null) offline = MoneyLog.handleCommand(this, text);
            if (offline == null) offline = AppTimeLimits.handleCommand(this, text);
            if (offline == null) offline = SmartHomeGroups.handleCommand(this, text);
            if (offline == null) offline = PermissionAudit.handleCommand(this, text);
            if (offline == null) offline = WeeklyReview.handleCommand(this, text);
            if (offline == null) offline = VoiceCamera.handleCommand(this, text);
            if ("OPEN_CAMERA_OCR".equals(offline)) {
                PapyJarvisPrefs.setPendingCameraMode(this, "ocr");
                try {
                    Intent cam = new Intent(MediaStore.ACTION_IMAGE_CAPTURE);
                    startActivityForResult(cam, REQ_CAMERA);
                    offline = "Opening camera for OCR, Sir.";
                } catch (Throwable t) { offline = "Camera unavailable: " + t.getMessage(); }
            }
            }
            if (offline != null) {
                if (offline.startsWith("OPEN_URL:")) {
                    String url = offline.substring("OPEN_URL:".length());
                    try {
                        Intent bi = new Intent(Intent.ACTION_VIEW, android.net.Uri.parse(url));
                        bi.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
                        startActivity(bi);
                        offline = "Opening that now, Sir.";
                    } catch (Throwable t) { offline = "Cannot open: " + url; }
                } else if (offline.startsWith("CONFIRM_EMERGENCY:")) {
                    offline = "Emergency ready. Say CONFIRM EMERGENCY to send, or CANCEL.";
                } else if (offline.equals("HIDE_PAPY")) {
                    offline = "Papy hidden, Sir.";
                }
                final String reply = offline;
                MemoryPlus.learn(this, text, reply);
                runOnUiThread(() -> {
                    appendLog("PapyJARVIS-Al-Android", reply, "#7CFF9B");
                    speakIfEnabled(reply);
                    reactorView.setState(ArcReactorView.State.STANDBY);
                    stateLabel.setText("BIO-CORE ONLINE // TAP THE SEED TO SPEAK");
                });
                return;
            }

            GeminiBrain.BrainResponse resp = GeminiBrain.ask(this, text);
            MemoryPlus.learn(this, text, resp.reply);
            if (resp.isAgentMode) {
                String goal = (resp.agentGoal != null && !resp.agentGoal.isEmpty()) ? resp.agentGoal : text;
                runOnUiThread(() -> {
                    appendLog("PapyJARVIS-Al-Android", resp.reply, "#7CFF9B");
                    speakIfEnabled(resp.reply);
                    Intent ag = new Intent(this, PapyJarvisService.class);
                    ag.setAction(PapyJarvisService.ACTION_RUN_AGENT);
                    ag.putExtra(PapyJarvisService.EXTRA_TEXT, goal);
                    startService(ag);
                });
                return;
            }
            boolean hasDanger = false;
            for (String c : resp.commands) {
                if (RootShell.isDangerousCommand(c)) hasDanger = true;
            }

            if ((resp.requiresConfirm || hasDanger) && !resp.commands.isEmpty() && PapyJarvisPrefs.isSafetyShieldEnabled(this)) {
                runOnUiThread(() -> showDangerDialog(resp));
            } else {
                executeCommandsAndFinish(resp);
            }
        }).start();
    }

    private void executeCommandsAndFinish(GeminiBrain.BrainResponse resp) {
        StringBuilder cmdOut = new StringBuilder();
        for (String c : resp.commands) {
            runOnUiThread(() -> {
                reactorView.setActiveNode("ROOT");
                appendLog("ROOT $", c, "#7CFF9B");
            });
            RootShell.ExecResult res = RootShell.exec(c, 10000);
            String out = res.combined();
            if (!out.isEmpty()) cmdOut.append(out).append("\n");
        }
        runOnUiThread(() -> {
            appendLog("PapyJARVIS-Al-Android", resp.reply, "#7CFF9B");
            if (cmdOut.length() > 0) {
                appendLog("OUTPUT", cmdOut.toString().trim(), "#94A3B8");
            }
            speakIfEnabled(resp.reply);
            reactorView.setState(ArcReactorView.State.STANDBY);
            stateLabel.setText("BIO-CORE ONLINE // TAP THE SEED TO SPEAK");
        });
    }

    private void showNodeOverview(String nodeId) {
        String title = "NODE // " + nodeId;
        String body;
        String actionLabel = "OK";
        Runnable action = null;

        switch (nodeId) {
            case "NEURAL":
                body = "Model: " + PapyJarvisPrefs.getModel(this) +
                       "\nFallback: gemini-3.5-flash -> gemini-2.5-flash-lite" +
                       "\nAPI Key: " + (PapyJarvisPrefs.getApiKey(this).isEmpty() ? "NOT SET" : "CONFIGURED");
                actionLabel = "CLEAR CTX";
                action = () -> {
                    GeminiBrain.clearHistory();
                    appendLog("NEURAL", "Conversation context reset.", "#7CFF9B");
                };
                break;
            case "ROOT":
                RootShell.Telemetry t = RootShell.getTelemetry(this);
                body = "Root Status: " + (rootAvailable ? "ACTIVE (uid=0)" : "DENIED") +
                       "\nCPU: " + t.cpuFreqMhz + " MHz" +
                       "\nRAM: " + t.ramUsedMb + " / " + t.ramTotalMb + " MB" +
                       "\nPower: " + t.batteryPct + "% (" + String.format(Locale.US, "%.1f°C", t.batteryTempC) + ")";
                actionLabel = "SYS CHECK";
                action = () -> submitCommand("battery status");
                break;
            case "VISION":
                body = "Engine: Root-First Hybrid + UIAutomator + Screenshot\nMax Steps: 15\nUnicode Paste Typing: ENABLED";
                actionLabel = "SCAN SCREEN";
                action = () -> submitCommand("Summarize what is currently on my screen");
                break;
            case "MEMORY":
                body = PapyJarvisMemory.getSummary(this);
                break;
            case "TOOLS":
                body = "Active Tools:\n- Real-Time Google Search\n- Live Weather (wttr.in)\n- Alarm Reminders\n- Daily Briefing";
                actionLabel = "BRIEFING";
                action = () -> {
                    appendLog("YOU", "Daily Briefing", "#A7F3D0");
                    new Thread(() -> {
                        String brief = GeminiBrain.generateBriefing(this);
                        runOnUiThread(() -> {
                            appendLog("PapyJARVIS-Al-Android", brief, "#7CFF9B");
                            speakIfEnabled(brief);
                        });
                    }).start();
                };
                break;
            case "VOICE":
                body = "Engine: " + PapyJarvisPrefs.getVoiceEngine(this) +
                       "\nWake Mode: " + PapyJarvisPrefs.getWakeMode(this) +
                       "\nLanguage: " + PapyJarvisPrefs.getVoiceLang(this);
                actionLabel = "SETTINGS";
                action = () -> startActivity(new Intent(this, SettingsActivity.class));
                break;
            default:
                body = "Subsystem online.";
                break;
        }

        AlertDialog.Builder dlg = new AlertDialog.Builder(this)
            .setTitle(title)
            .setMessage(body)
            .setNegativeButton("CLOSE", null);
        if (action != null) {
            final Runnable run = action;
            dlg.setPositiveButton(actionLabel, (d, w) -> run.run());
        }
        dlg.show();
    }

    private void showDangerDialog(GeminiBrain.BrainResponse resp) {
        reactorView.setState(ArcReactorView.State.ALERT);
        stateLabel.setText("SAFETY SHIELD // CONFIRMATION REQUIRED");

        StringBuilder sb = new StringBuilder();
        sb.append(resp.reply).append("\n\nCommands:\n");
        for (String c : resp.commands) sb.append("$ ").append(c).append("\n");

        new AlertDialog.Builder(this)
            .setTitle("ROOT SAFETY SHIELD")
            .setMessage(sb.toString())
            .setPositiveButton("EXECUTE", (d, w) -> new Thread(() -> executeCommandsAndFinish(resp)).start())
            .setNegativeButton("ABORT", (d, w) -> {
                appendLog("SHIELD", "Command execution aborted by user.", "#FF3366");
                reactorView.setState(ArcReactorView.State.STANDBY);
                stateLabel.setText("BIO-CORE ONLINE // TAP THE SEED TO SPEAK");
            })
            .show();
    }

    private void speakIfEnabled(String text) {
        if (!PapyJarvisPrefs.isVoiceReplyEnabled(this)) return;
        Intent i = new Intent(this, PapyJarvisService.class);
        i.setAction(PapyJarvisService.ACTION_SPEAK);
        i.putExtra(PapyJarvisService.EXTRA_TEXT, text);
        startService(i);
    }

    private void startVoiceInput() {
        if (GeminiTts.isSpeaking()) {
            GeminiTts.stop();
            reactorView.setState(ArcReactorView.State.STANDBY);
            stateLabel.setText("SPEECH INTERRUPTED // TAP CORE TO SPEAK");
            return;
        }
        if (inAppListening) {
            stopInAppListening();
            return;
        }
        if (!SpeechRecognizer.isRecognitionAvailable(this)) {
            appendLog("ERROR", "Speech recognizer unavailable on device.", "#FF3366");
            return;
        }
        stopInAppListening();
        inAppListening = true;
        reactorView.setState(ArcReactorView.State.LISTENING);
        reactorView.setActiveNode("VOICE");
        stateLabel.setText("LISTENING // SPEAK NOW");

        try {
            inAppRecognizer = SpeechRecognizer.createSpeechRecognizer(this);
            inAppRecognizer.setRecognitionListener(new RecognitionListener() {
                @Override public void onReadyForSpeech(Bundle params) {}
                @Override public void onBeginningOfSpeech() {}
                @Override public void onBufferReceived(byte[] buffer) {}
                @Override public void onEndOfSpeech() { reactorView.setAudioLevel(0f); }
                @Override public void onEvent(int eventType, Bundle params) {}

                @Override
                public void onRmsChanged(float rmsdB) {
                    float norm = Math.max(0f, Math.min(1f, (rmsdB + 2f) / 10f));
                    reactorView.setAudioLevel(norm);
                }

                @Override
                public void onPartialResults(Bundle partialResults) {
                    ArrayList<String> part = partialResults.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION);
                    if (part != null && !part.isEmpty()) {
                        stateLabel.setText("HEARING: " + part.get(0));
                    }
                }

                @Override
                public void onError(int error) {
                    stopInAppListening();
                    stateLabel.setText("BIO-CORE ONLINE // TAP THE SEED TO SPEAK");
                }

                @Override
                public void onResults(Bundle results) {
                    ArrayList<String> res = results.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION);
                    stopInAppListening();
                    if (res != null && !res.isEmpty()) {
                        submitCommand(res.get(0));
                    } else {
                        stateLabel.setText("BIO-CORE ONLINE // TAP THE SEED TO SPEAK");
                    }
                }
            });

            Intent intent = new Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH);
            intent.putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL, RecognizerIntent.LANGUAGE_MODEL_FREE_FORM);
            intent.putExtra(RecognizerIntent.EXTRA_PARTIAL_RESULTS, true);
            String lang = PapyJarvisPrefs.getVoiceLang(this);
            if (!"auto".equals(lang)) {
                intent.putExtra(RecognizerIntent.EXTRA_LANGUAGE, lang);
            }
            inAppRecognizer.startListening(intent);
        } catch (Throwable t) {
            stopInAppListening();
            appendLog("ERROR", "Mic error: " + t.getMessage(), "#FF3366");
        }
    }

    private void stopInAppListening() {
        inAppListening = false;
        if (inAppRecognizer != null) {
            try { inAppRecognizer.destroy(); } catch (Throwable ignored) {}
            inAppRecognizer = null;
        }
        reactorView.setAudioLevel(0f);
        if (reactorView.getState() == ArcReactorView.State.LISTENING) {
            reactorView.setState(ArcReactorView.State.STANDBY);
        }
    }

    private void appendLog(String tag, String msg, String hexColor) {
        String time = new SimpleDateFormat("HH:mm", Locale.US).format(new Date());
        boolean isUser = "YOU".equals(tag);
        boolean isCode = "ROOT $".equals(tag) || "OUTPUT".equals(tag);

        LinearLayout row = new LinearLayout(this);
        row.setOrientation(LinearLayout.VERTICAL);
        row.setGravity(isUser ? Gravity.END : Gravity.START);
        LinearLayout.LayoutParams rowLp = new LinearLayout.LayoutParams(
            LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT);
        rowLp.bottomMargin = dp(8);

        LinearLayout bubble = new LinearLayout(this);
        bubble.setOrientation(LinearLayout.VERTICAL);
        bubble.setPadding(dp(12), dp(8), dp(12), dp(8));

        if (isUser) {
            bubble.setBackground(cyberBox(themeFill("#2E1E6B4A","#123126"), themeStroke("#99A7F3D0","#7CFF9B"), 1, 20));
        } else if (isCode) {
            bubble.setBackground(cyberBox(themeFill("#14121F1A","#0E1F19"), themeStroke("#557CFF9B","#5EEAD4"), 1, 18));
        } else if ("AGENT".equals(tag)) {
            bubble.setBackground(cyberBox(themeFill("#22303A14","#1F2A12"), themeStroke("#77FDE68A","#FDE68A"), 1, 20));
        } else {
            bubble.setBackground(cyberBox(themeFill("#1C18382D","#122A20"), themeStroke("#666BE7A8","#34D399"), 1, 20));
        }

        TextView head = new TextView(this);
        head.setText(tag + " • " + time);
        head.setTextColor(Color.parseColor(hexColor));
        head.setTextSize(9.5f);
        head.setTypeface(Typeface.MONOSPACE, Typeface.BOLD);
        bubble.addView(head);

        TextView body = new TextView(this);
        body.setText(msg);
        body.setTextColor(Color.parseColor(isCode ? "#A7F3D0" : "#ECFDF5"));
        body.setTextSize(isCode ? 11.5f : 13.5f);
        body.setTypeface(isCode ? Typeface.MONOSPACE : Typeface.SANS_SERIF);
        body.setLineSpacing(3f, 1.15f);
        body.setTextIsSelectable(true);
        LinearLayout.LayoutParams bLp = new LinearLayout.LayoutParams(
            LinearLayout.LayoutParams.WRAP_CONTENT, LinearLayout.LayoutParams.WRAP_CONTENT);
        bLp.topMargin = dp(3);
        bubble.addView(body, bLp);

        LinearLayout.LayoutParams bubLp = new LinearLayout.LayoutParams(
            LinearLayout.LayoutParams.WRAP_CONTENT, LinearLayout.LayoutParams.WRAP_CONTENT);
        if (isUser) bubLp.leftMargin = dp(42);
        else bubLp.rightMargin = dp(24);
        row.addView(bubble, bubLp);

        if (chatContainer.getChildCount() > 80) {
            chatContainer.removeViewAt(0);
        }
        chatContainer.addView(row, rowLp);
        logScroll.postDelayed(() -> logScroll.smoothScrollTo(0, chatContainer.getBottom()), 40);
    }

    private void updateTelemetry() {
        new Thread(() -> {
            RootShell.Telemetry t = RootShell.getTelemetry(this);
            runOnUiThread(() -> {
                cpuCard.setText("CPU\n" + t.cpuFreqMhz + " MHz");
                ramCard.setText("RAM\n" + t.ramUsedMb + "/" + t.ramTotalMb + "M");
                batCard.setText("POWER\n" + t.batteryPct + "% • " + String.format(Locale.US, "%.0f°C", t.batteryTempC));
            });
        }).start();
    }

    private void requestNeededPermissions() {
        List<String> perms = new ArrayList<>();
        if (checkSelfPermission(Manifest.permission.RECORD_AUDIO) != PackageManager.PERMISSION_GRANTED) {
            perms.add(Manifest.permission.RECORD_AUDIO);
        }
        if (checkSelfPermission(Manifest.permission.READ_CALENDAR) != PackageManager.PERMISSION_GRANTED) {
            perms.add(Manifest.permission.READ_CALENDAR);
        }
        if (checkSelfPermission(Manifest.permission.WRITE_CALENDAR) != PackageManager.PERMISSION_GRANTED) {
            perms.add(Manifest.permission.WRITE_CALENDAR);
        }
        if (Build.VERSION.SDK_INT >= 33 && checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED) {
            perms.add(Manifest.permission.POST_NOTIFICATIONS);
        }
        if (!perms.isEmpty()) {
            requestPermissions(perms.toArray(new String[0]), REQ_PERMS);
        }
    }

    private void startPapyJarvisService() {
        Intent i = new Intent(this, PapyJarvisService.class);
        i.setAction(PapyJarvisService.ACTION_UPDATE);
        startForegroundService(i);
    }

    @Override
    protected void onActivityResult(int req, int res, Intent data) {
        super.onActivityResult(req, res, data);
        if (req == REQ_CAMERA && res == RESULT_OK && data != null) {
            Bitmap bmp = (Bitmap) data.getExtras().get("data");
            if (bmp == null) return;
            final String mode = PapyJarvisPrefs.getPendingCameraMode(this);
            PapyJarvisPrefs.setPendingCameraMode(this, "vision");
            String label = "doc".equals(mode) ? "Scan this document" : ("qr".equals(mode) ? "Read this code"
                    : ("selfie".equals(mode) ? "Describe my selfie" : "What am I looking at?"));
            appendLog("YOU", label, "#A7F3D0");
            reactorView.setState(ArcReactorView.State.THINKING);
            new Thread(() -> {
                String desc;
                if ("doc".equals(mode) || "ocr".equals(mode) || "qr".equals(mode)) {
                    desc = OcrBridge.extractFromBitmap(bmp, this);
                    if ("doc".equals(mode)) {
                        String pdf = VoiceCamera.saveDocumentPdf(this, bmp);
                        desc = "Document scanned" + (pdf == null ? "" : " and saved to " + pdf) + ".\n" + desc;
                    }
                } else {
                    desc = CameraVision.describeBitmap(bmp, this);
                    String photo = VoiceCamera.savePhoto(this, bmp, "selfie".equals(mode) ? "selfie" : "photo");
                    if (photo != null) desc = desc + "\n(Saved: " + photo + ")";
                }
                final String out = desc;
                runOnUiThread(() -> {
                    appendLog("PapyJARVIS-Al-Android", out, "#7CFF9B");
                    reactorView.setState(ArcReactorView.State.STANDBY);
                    speakIfEnabled(out);
                });
            }).start();
        }
    }

    @Override
    protected void onResume() {
        super.onResume();
        IntentFilter f = new IntentFilter(PapyJarvisService.ACTION_EVENT);
        if (Build.VERSION.SDK_INT >= 33) {
            registerReceiver(serviceReceiver, f, RECEIVER_NOT_EXPORTED);
        } else {
            registerReceiver(serviceReceiver, f);
        }
        handler.post(telemetryTicker);
        if (subTitleTv != null) {
            subTitleTv.setText("BIO-NEURAL CORE • " + PapyJarvisPrefs.getProviderLabel(PapyJarvisPrefs.getAiProvider(this)));
        }
        new Thread(() -> {
            String priv = RootShell.getActivePrivilegeMode();
            rootAvailable = !RootShell.PRIV_NONE.equals(priv);
            runOnUiThread(() -> applyPrivilegeBadge(priv));
        }).start();
    }

    @Override
    protected void onPause() {
        super.onPause();
        stopInAppListening();
        try { unregisterReceiver(serviceReceiver); } catch (Throwable ignored) {}
        handler.removeCallbacks(telemetryTicker);
    }
}

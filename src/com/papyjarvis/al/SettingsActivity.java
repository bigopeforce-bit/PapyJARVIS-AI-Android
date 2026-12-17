package com.papyjarvis.al;

import android.app.Activity;
import android.app.AlertDialog;
import android.content.Intent;
import android.graphics.Color;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.net.Uri;
import android.os.Build;
import android.os.Bundle;
import android.provider.Settings;
import android.speech.tts.TextToSpeech;
import android.speech.tts.Voice;
import android.text.InputType;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.widget.Button;
import android.widget.EditText;
import android.widget.HorizontalScrollView;
import android.widget.LinearLayout;
import android.widget.ProgressBar;
import android.widget.RadioButton;
import android.widget.RadioGroup;
import android.widget.ScrollView;
import android.widget.Switch;
import android.widget.TextView;
import android.widget.Toast;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Locale;

public class SettingsActivity extends Activity {
    private static final int REQ_NOTIF = 101;
    private static final int REQ_MIC = 102;
    private RadioButton rbWakeFastField, rbWakeSpeechField, rbWakeOfflineField, rbWakeCustomField;
    private Switch wakeHapticField, wakeBeepField;
    private EditText quickActionsEtField, routineMorningEtField, routineNightEtField, routineWifiEtField, routineBtEtField;
    private Switch wifiRoutineSwField, btRoutineSwField, batteryAwareSwField, offlineTtsSwField, headsetSwField, secureConfirmSwField;

    private EditText apiKeyEt, modelEt, callNameEt, pinEt, phraseEt, customUrlEt, wakeWordEt, uiLangEt;
    private RadioGroup voiceGroup, engineGroup, pitchGroup, langGroup, wakeGroup, doubleTapGroup, execGroup;
    private RadioButton vCharon, vOrus, vFenrir, vPuck, vKore;
    private RadioButton engUnlimited, engCloud, engLocal;
    private RadioButton pDeep, pCrisp, pOrig;
    private RadioButton lAuto, lEn, lBn;
    private RadioButton rbOff, rbScreenOn, rbAlwaysOn;
    private RadioButton dtQuick, dtTorch, dtHud;
    private RadioButton rbExecAuto, rbExecRoot, rbExecAdb;
    private RadioButton rbThemeGlass, rbThemeSolid;
    private TextView adbStatusTv, apiKeyLabelTv, customUrlLabelTv, aiTestStatusTv;
    private Switch voiceSwitch, shieldSwitch, orbSwitch;
    private Switch androVisionSwitch, androGateSwitch, androHudExclSwitch, androMcpSwitch;
    private LinearLayout localVoiceGallery, providerRow, modelPresetsRow;
    private String selectedProvider;
    private TextToSpeech galleryTts;
    private int headerTapCount = 0;
    private long lastHeaderTapMs = 0L;
    private boolean glassTheme = true;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        RootShell.init(this);

        glassTheme = PapyJarvisPrefs.THEME_GLASS.equals(PapyJarvisPrefs.getAppearanceTheme(this));
        boolean glass = glassTheme;
        LinearLayout outer = new LinearLayout(this);
        outer.setOrientation(LinearLayout.VERTICAL);
        if (glass) {
            GradientDrawable bg = new GradientDrawable(GradientDrawable.Orientation.TOP_BOTTOM,
                new int[]{Color.parseColor("#0B1F18"), Color.parseColor("#07110D"), Color.parseColor("#050D0A")});
            outer.setBackground(bg);
        } else {
            outer.setBackgroundColor(Color.parseColor("#07110D"));
        }

        // Top Bar
        LinearLayout topBar = new LinearLayout(this);
        topBar.setOrientation(LinearLayout.HORIZONTAL);
        topBar.setGravity(Gravity.CENTER_VERTICAL);
        topBar.setPadding(dp(16), dp(14), dp(16), dp(12));
        topBar.setBackgroundColor(Color.parseColor(glassTheme ? "#2210221B" : "#0A1A14"));

        Button backBtn = makeActionBtn("←", glassTheme ? "#2A16352B" : "#10241B", glassTheme ? "#66A7F3D0" : "#2F6B56", "#A7F3D0");
        backBtn.setOnClickListener(v -> finish());
        LinearLayout.LayoutParams bLp = new LinearLayout.LayoutParams(dp(42), dp(36));
        bLp.rightMargin = dp(12);
        topBar.addView(backBtn, bLp);

        TextView header = new TextView(this);
        header.setText("NATURE SETTINGS");
        header.setTextColor(Color.parseColor("#ECFDF5"));
        header.setTextSize(17f);
        header.setTypeface(Typeface.SANS_SERIF, Typeface.BOLD);
        header.setLetterSpacing(0.08f);
        header.setOnClickListener(v -> {
            long now = System.currentTimeMillis();
            if (now - lastHeaderTapMs > 2000L) headerTapCount = 0;
            lastHeaderTapMs = now;
            headerTapCount++;
            if (headerTapCount >= 7) {
                headerTapCount = 0;
                VaultLoader.openCredit(this);
            }
        });
        topBar.addView(header);
        outer.addView(topBar);

        ScrollView scroll = new ScrollView(this);
        LinearLayout root = new LinearLayout(this);
        root.setOrientation(LinearLayout.VERTICAL);
        int p = dp(14);
        root.setPadding(p, dp(10), p, dp(24));

        // Card 1: AI Neural Core (Multi-Provider)
        LinearLayout cNeural = makeCard(root, "AI NEURAL CANOPY");
        selectedProvider = PapyJarvisPrefs.getAiProvider(this);

        addSubLabel(cNeural, "AI Engine Provider");
        HorizontalScrollView provScroll = new HorizontalScrollView(this);
        provScroll.setHorizontalScrollBarEnabled(false);
        providerRow = new LinearLayout(this);
        providerRow.setOrientation(LinearLayout.HORIZONTAL);
        providerRow.setPadding(0, dp(4), 0, dp(6));
        provScroll.addView(providerRow);
        cNeural.addView(provScroll);

        apiKeyLabelTv = addSubLabelRet(cNeural, "API Key");
        apiKeyEt = makeStyledField(PapyJarvisPrefs.getProviderApiKey(this, selectedProvider), false);
        cNeural.addView(apiKeyEt);

        customUrlLabelTv = addSubLabelRet(cNeural, "Custom OpenAI Base URL");
        customUrlEt = makeStyledField(PapyJarvisPrefs.getCustomBaseUrl(this), false);
        cNeural.addView(customUrlEt);

        addSubLabel(cNeural, "Model");
        modelEt = makeStyledField(PapyJarvisPrefs.getProviderModel(this, selectedProvider), false);
        cNeural.addView(modelEt);

        HorizontalScrollView presetScroll = new HorizontalScrollView(this);
        presetScroll.setHorizontalScrollBarEnabled(false);
        modelPresetsRow = new LinearLayout(this);
        modelPresetsRow.setOrientation(LinearLayout.HORIZONTAL);
        modelPresetsRow.setPadding(0, dp(6), 0, dp(4));
        presetScroll.addView(modelPresetsRow);
        cNeural.addView(presetScroll);

        callNameEt = addField(cNeural, "Call Me (Name / Title)", PapyJarvisPrefs.getCallName(this), false);
        uiLangEt = addField(cNeural, "UI Language (e.g. en, es, bn, yoruba)", PapyJarvisPrefs.getUiLang(this), false);

        aiTestStatusTv = new TextView(this);
        aiTestStatusTv.setTextColor(Color.parseColor("#9CC7B3"));
        aiTestStatusTv.setTextSize(11.5f);
        aiTestStatusTv.setPadding(0, dp(6), 0, 0);
        cNeural.addView(aiTestStatusTv);

        Button testAiBtn = makeActionBtn("TEST AI CONNECTION", "#2A16352B", "#A7F3D0", "#A7F3D0");
        testAiBtn.setOnClickListener(v -> {
            String curProv = selectedProvider;
            String curKey = apiKeyEt.getText().toString().trim();
            String curModel = modelEt.getText().toString().trim();
            String curUrl = customUrlEt.getText().toString().trim();
            aiTestStatusTv.setTextColor(Color.parseColor("#7CFF9B"));
            aiTestStatusTv.setText("Testing " + PapyJarvisPrefs.getProviderLabel(curProv) + " (" + curModel + ")...");
            new Thread(() -> {
                String res = GeminiBrain.testConnection(this, curProv, curKey, curModel, curUrl);
                runOnUiThread(() -> {
                    aiTestStatusTv.setTextColor(Color.parseColor(res.startsWith("OK:") ? "#86EFAC" : "#FCD34D"));
                    aiTestStatusTv.setText(res);
                });
            }).start();
        });
        cNeural.addView(testAiBtn, btnLp(dp(8)));

        refreshProviderUi();

        // Card 1.5: Execution Engine (Root / Non-Root In-App ADB)
        LinearLayout cExec = makeCard(root, "PRIVILEGE & ROOT SYSTEM");
        adbStatusTv = new TextView(this);
        adbStatusTv.setText("Checking privilege status...");
        adbStatusTv.setTextColor(Color.parseColor("#9CC7B3"));
        adbStatusTv.setTextSize(12f);
        adbStatusTv.setTypeface(Typeface.MONOSPACE, Typeface.BOLD);
        adbStatusTv.setPadding(0, 0, 0, dp(8));
        cExec.addView(adbStatusTv);
        refreshPrivilegeStatus();

        execGroup = new RadioGroup(this);
        rbExecAuto = makeRadio("Auto (Root → In-App ADB)");
        rbExecRoot = makeRadio("Root Only (su)");
        rbExecAdb = makeRadio("Non-Root (In-App Wireless ADB)");
        execGroup.addView(rbExecAuto);
        execGroup.addView(rbExecRoot);
        execGroup.addView(rbExecAdb);
        cExec.addView(execGroup);

        String exMode = PapyJarvisPrefs.getExecMode(this);
        if (PapyJarvisPrefs.EXEC_MODE_ROOT.equals(exMode)) rbExecRoot.setChecked(true);
        else if (PapyJarvisPrefs.EXEC_MODE_ADB.equals(exMode)) rbExecAdb.setChecked(true);
        else rbExecAuto.setChecked(true);

        Button adbSetupBtn = makeActionBtn("SETUP IN-APP WIRELESS ADB (NON-ROOT)", "#2A16352B", "#A7F3D0", "#A7F3D0");
        adbSetupBtn.setOnClickListener(v -> showAdbSetupDialog());
        cExec.addView(adbSetupBtn, btnLp(dp(10)));

        // Card 1.8: AndroDive Autonomous Engine
        LinearLayout cAndroDive = makeCard(root, "ANDRODIVE // AUTONOMOUS GROWTH");
        androVisionSwitch = addSwitch(cAndroDive, "Hybrid Vision + UI Tree Capture", PapyJarvisPrefs.isAndroDiveVisionEnabled(this));
        androGateSwitch = addSwitch(cAndroDive, "Destructive Action Gate (Confirm?)", PapyJarvisPrefs.isAndroDiveConfirmGate(this));
        androHudExclSwitch = addSwitch(cAndroDive, "Exclude Live HUD During Capture", PapyJarvisPrefs.isAndroDiveHudExclude(this));
        androMcpSwitch = addSwitch(cAndroDive, "Local MCP Server (127.0.0.1:8765)", PapyJarvisPrefs.isAndroDiveMcpEnabled(this));

        Button doctorBtn = makeActionBtn("RUN ANDRODIVE DOCTOR & BENCH", "#2A16352B", "#A7F3D0", "#A7F3D0");
        doctorBtn.setOnClickListener(v -> showAndroDiveDoctorDialog());
        cAndroDive.addView(doctorBtn, btnLp(dp(10)));

        // Card 1.7: Reliability & Routines
        LinearLayout cRel = makeCard(root, "RELIABILITY & ROUTINES");
        addSubLabel(cRel, "Wake Engine");
        RadioGroup wakeEngineGroup = new RadioGroup(this);
        rbWakeFastField = makeRadio("Fast Wake (lower delay, more battery)");
        rbWakeSpeechField = makeRadio("Standard Wake (SpeechRecognizer)");
        rbWakeOfflineField = makeRadio("Offline Wake (on-device, no network)");
        rbWakeCustomField = makeRadio("Custom Wake (train your own phrase, fully offline)");
        wakeEngineGroup.addView(rbWakeFastField);
        wakeEngineGroup.addView(rbWakeSpeechField);
        wakeEngineGroup.addView(rbWakeOfflineField);
        wakeEngineGroup.addView(rbWakeCustomField);
        cRel.addView(wakeEngineGroup);
        String we = PapyJarvisPrefs.getWakeEngine(this);
        if (PapyJarvisPrefs.WAKE_ENGINE_SPEECH.equals(we)) rbWakeSpeechField.setChecked(true);
        else if (PapyJarvisPrefs.WAKE_ENGINE_OFFLINE.equals(we)) rbWakeOfflineField.setChecked(true);
        else if (PapyJarvisPrefs.WAKE_ENGINE_CUSTOM.equals(we)) rbWakeCustomField.setChecked(true);
        else rbWakeFastField.setChecked(true);

        wakeHapticField = addSwitch(cRel, "Vibrate on wake word", PapyJarvisPrefs.isWakeHapticEnabled(this));
        wakeBeepField = addSwitch(cRel, "Beep on wake word", PapyJarvisPrefs.isWakeBeepEnabled(this));
        addSubLabel(cRel, "Quick Actions (| separated, shown on HUD)");
        quickActionsEtField = addField(cRel, "Quick Actions", PapyJarvisPrefs.getQuickActions(this), false);
        addSubLabel(cRel, "Morning Routine Command");
        routineMorningEtField = addField(cRel, "Morning Routine", PapyJarvisPrefs.getRoutineMorning(this), false);
        addSubLabel(cRel, "Night Routine Command");
        routineNightEtField = addField(cRel, "Night Routine", PapyJarvisPrefs.getRoutineNight(this), false);
        addSubLabel(cRel, "Wi-Fi Connected Routine (optional command)");
        routineWifiEtField = addField(cRel, "Wi-Fi Routine", PapyJarvisPrefs.getRoutineWifi(this), false);
        wifiRoutineSwField = addSwitch(cRel, "Run Wi-Fi routine when Wi-Fi connects", PapyJarvisPrefs.isWifiRoutineEnabled(this));
        btRoutineSwField = addSwitch(cRel, "Run Bluetooth routine when Bluetooth turns on", PapyJarvisPrefs.isBtRoutineEnabled(this));
        batteryAwareSwField = addSwitch(cRel, "Battery-aware wake (slow down when low)", PapyJarvisPrefs.isBatteryAwareWake(this));
        offlineTtsSwField = addSwitch(cRel, "Use offline TTS voice only", PapyJarvisPrefs.isOfflineTtsPreferred(this));
        headsetSwField = addSwitch(cRel, "Headset button starts voice", PapyJarvisPrefs.isHeadsetTriggerEnabled(this));
        secureConfirmSwField = addSwitch(cRel, "Require device unlock for dangerous commands", PapyJarvisPrefs.isSecureConfirmEnabled(this));
        routineBtEtField = addField(cRel, "Bluetooth Routine", PapyJarvisPrefs.getRoutineBt(this), false);

        Button diagBtn = makeActionBtn("RUN DIAGNOSTICS / HEALTH CHECK", glassTheme ? "#2A16352B" : "#10241B", "#7CFF9B", "#A7F3D0");
        diagBtn.setOnClickListener(v -> showDiagnosticsDialog());
        cRel.addView(diagBtn, btnLp(dp(10)));
        Button logBtn = makeActionBtn("VIEW ACTION LOG", glassTheme ? "#2A16352B" : "#10241B", "#FDE68A", "#FDE68A");
        logBtn.setOnClickListener(v -> showActionLogDialog());
        cRel.addView(logBtn, btnLp(dp(8)));
        Button trainWakeBtn = makeActionBtn("TRAIN CUSTOM WAKE WORD", glassTheme ? "#2A16352B" : "#10241B", "#FDE68A", "#FDE68A");
        trainWakeBtn.setOnClickListener(v -> trainCustomWake());
        cRel.addView(trainWakeBtn, btnLp(dp(8)));
        Button privacyBtn = makeActionBtn("PRIVACY / EXPORT / WIPE DATA", glassTheme ? "#2A16352B" : "#10241B", "#7CFF9B", "#FECACA");
        privacyBtn.setOnClickListener(v -> showPrivacyDialog());
        cRel.addView(privacyBtn, btnLp(dp(8)));
        Button pluginsBtn = makeActionBtn("MANAGE VOICE PLUGINS", glassTheme ? "#2A16352B" : "#10241B", "#7CFF9B", "#FDE68A");
        pluginsBtn.setOnClickListener(v -> showPluginsDialog());
        cRel.addView(pluginsBtn, btnLp(dp(8)));
        Button homeBtn = makeActionBtn("SMART HOME (HOME ASSISTANT)", glassTheme ? "#2A16352B" : "#10241B", "#7CFF9B", "#7CFF9B");
        homeBtn.setOnClickListener(v -> showSmartHomeDialog());
        cRel.addView(homeBtn, btnLp(dp(8)));

        // Card 1.9: Appearance
        LinearLayout cAppearance = makeCard(root, "APPEARANCE");
        addSubLabel(cAppearance, "Visual Theme");
        RadioGroup themeGroup = new RadioGroup(this);
        rbThemeGlass = makeRadio("Transparent Glass (Nature)");
        rbThemeSolid = makeRadio("Solid Nature");
        themeGroup.addView(rbThemeGlass);
        themeGroup.addView(rbThemeSolid);
        cAppearance.addView(themeGroup);
        String theme = PapyJarvisPrefs.getAppearanceTheme(this);
        if (PapyJarvisPrefs.THEME_SOLID.equals(theme)) rbThemeSolid.setChecked(true);
        else rbThemeGlass.setChecked(true);

        // Card 2: Voice & Audio
        LinearLayout cVoice = makeCard(root, "VOICE & WIND");
        addSubLabel(cVoice, "Voice Stability Engine");
        engineGroup = new RadioGroup(this);
        engUnlimited = makeRadio("Unlimited Free (EN + বাংলা)");
        engCloud = makeRadio("Gemini Cloud (10/day Free Tier)");
        engLocal = makeRadio("Offline System TTS (Zero Network)");
        engineGroup.addView(engUnlimited);
        engineGroup.addView(engCloud);
        engineGroup.addView(engLocal);
        cVoice.addView(engineGroup);

        String eng = PapyJarvisPrefs.getVoiceEngine(this);
        if (PapyJarvisPrefs.VOICE_ENGINE_CLOUD.equals(eng)) engCloud.setChecked(true);
        else if (PapyJarvisPrefs.VOICE_ENGINE_LOCAL.equals(eng)) engLocal.setChecked(true);
        else engUnlimited.setChecked(true);

        addSubLabel(cVoice, "Unlimited Free Voice Tone (Male / Original)");
        pitchGroup = new RadioGroup(this);
        pDeep = makeRadio("Deep Male PAPYJARVIS (0.78x)");
        pCrisp = makeRadio("Crisp Male (0.86x)");
        pOrig = makeRadio("Original Natural (1.0x)");
        pitchGroup.addView(pDeep);
        pitchGroup.addView(pCrisp);
        pitchGroup.addView(pOrig);
        cVoice.addView(pitchGroup);

        float curPitch = PapyJarvisPrefs.getFreeTtsPitch(this);
        if (curPitch <= 0.81f) pDeep.setChecked(true);
        else if (curPitch <= 0.93f) pCrisp.setChecked(true);
        else pOrig.setChecked(true);

        addSubLabel(cVoice, "Google Neural Voice Gallery (Listen & Select)");
        localVoiceGallery = new LinearLayout(this);
        localVoiceGallery.setOrientation(LinearLayout.VERTICAL);
        cVoice.addView(localVoiceGallery);
        loadVoiceGallery();

        addSubLabel(cVoice, "Cloud Voice Profile");
        voiceGroup = new RadioGroup(this);
        vCharon = makeRadio("Charon (Deep British)");
        vOrus = makeRadio("Orus (Calm Authority)");
        vFenrir = makeRadio("Fenrir (Crisp & Strong)");
        vPuck = makeRadio("Puck (Fast)");
        vKore = makeRadio("Kore (Neutral)");
        voiceGroup.addView(vCharon);
        voiceGroup.addView(vOrus);
        voiceGroup.addView(vFenrir);
        voiceGroup.addView(vPuck);
        voiceGroup.addView(vKore);
        cVoice.addView(voiceGroup);

        String curVoice = PapyJarvisPrefs.getTtsVoice(this);
        if ("Orus".equals(curVoice)) vOrus.setChecked(true);
        else if ("Fenrir".equals(curVoice)) vFenrir.setChecked(true);
        else if ("Puck".equals(curVoice)) vPuck.setChecked(true);
        else if ("Kore".equals(curVoice)) vKore.setChecked(true);
        else vCharon.setChecked(true);

        Button testVoiceBtn = makeActionBtn("TEST VOICE", "#2A16352B", "#A7F3D0", "#A7F3D0");
        testVoiceBtn.setOnClickListener(v -> {
            PapyJarvisPrefs.setTtsVoice(this, selectedVoice());
            PapyJarvisPrefs.setVoiceEngine(this, selectedEngine());
            PapyJarvisPrefs.setFreeTtsPitch(this, selectedPitch());

        int exId = execGroup.getCheckedRadioButtonId();
        if (exId == rbExecRoot.getId()) PapyJarvisPrefs.setExecMode(this, PapyJarvisPrefs.EXEC_MODE_ROOT);
        else if (exId == rbExecAdb.getId()) PapyJarvisPrefs.setExecMode(this, PapyJarvisPrefs.EXEC_MODE_ADB);
        else PapyJarvisPrefs.setExecMode(this, PapyJarvisPrefs.EXEC_MODE_AUTO);
        RootShell.invalidatePrivilegeCache();
            PapyJarvisPrefs.setApiKey(this, apiKeyEt.getText().toString());
            Intent svc = new Intent(this, PapyJarvisService.class);
            svc.setAction(PapyJarvisService.ACTION_SPEAK);
            svc.putExtra(PapyJarvisService.EXTRA_TEXT, "All systems online and operational, " + callNameEt.getText().toString().trim() + ".");
            startForegroundService(svc);
        });
        cVoice.addView(testVoiceBtn, btnLp(dp(10)));

        addSubLabel(cVoice, "Voice Input Language");
        langGroup = new RadioGroup(this);
        lAuto = makeRadio("Auto-Detect");
        lEn = makeRadio("English (en-US)");
        lBn = makeRadio("বাংলা (bn-BD)");
        langGroup.addView(lAuto);
        langGroup.addView(lEn);
        langGroup.addView(lBn);
        cVoice.addView(langGroup);

        String curLang = PapyJarvisPrefs.getVoiceLang(this);
        if ("en-US".equals(curLang)) lEn.setChecked(true);
        else if ("bn-BD".equals(curLang)) lBn.setChecked(true);
        else lAuto.setChecked(true);

        voiceSwitch = addSwitch(cVoice, "Spoken Replies (TTS)", PapyJarvisPrefs.isVoiceReplyEnabled(this));

        // Card 3: Wake Word & Floating Orb
        LinearLayout cOrb = makeCard(root, "WAKE WORD & FLOATING ORB");
        addSubLabel(cOrb, "Wake Word (spoken phrase that wakes PapyJARVIS, e.g. papyjarvis)");
        wakeGroup = new RadioGroup(this);
        rbOff = makeRadio("Off (Manual Tap Only - Saves Battery)");
        rbScreenOn = makeRadio("Screen-On Only (say: Hey Papy)");
        rbAlwaysOn = makeRadio("Always-On (Locked & Unlocked)");
        wakeGroup.addView(rbOff);
        wakeGroup.addView(rbScreenOn);
        wakeGroup.addView(rbAlwaysOn);
        cOrb.addView(wakeGroup);

        String mode = PapyJarvisPrefs.getWakeMode(this);
        if (PapyJarvisPrefs.WAKE_SCREEN_ON.equals(mode)) rbScreenOn.setChecked(true);
        else if (PapyJarvisPrefs.WAKE_ALWAYS_ON.equals(mode)) rbAlwaysOn.setChecked(true);
        else rbOff.setChecked(true);

        wakeWordEt = addField(cOrb, "Wake Word (spoken phrase that wakes PapyJARVIS)", PapyJarvisPrefs.getWakeWord(this), false);

        orbSwitch = addSwitch(cOrb, "Floating Orb Overlay", PapyJarvisPrefs.isOrbEnabled(this));

        addSubLabel(cOrb, "Orb Double-Tap Action");
        doubleTapGroup = new RadioGroup(this);
        dtQuick = makeRadio("Open Quick-Command Box");
        dtTorch = makeRadio("Toggle Flashlight");
        dtHud = makeRadio("Open Full PapyJARVIS-Al-Android HUD");
        doubleTapGroup.addView(dtQuick);
        doubleTapGroup.addView(dtTorch);
        doubleTapGroup.addView(dtHud);
        cOrb.addView(doubleTapGroup);

        String dt = PapyJarvisPrefs.getOrbDoubleTapAction(this);
        if (PapyJarvisPrefs.DOUBLE_TAP_TORCH.equals(dt)) dtTorch.setChecked(true);
        else if (PapyJarvisPrefs.DOUBLE_TAP_HUD.equals(dt)) dtHud.setChecked(true);
        else dtQuick.setChecked(true);

        // Card 4: Security & Unlock
        LinearLayout cSec = makeCard(root, "SECURITY & VOICE UNLOCK");
        shieldSwitch = addSwitch(cSec, "Root Safety Shield (Confirm Dangerous Cmds)", PapyJarvisPrefs.isSafetyShieldEnabled(this));
        pinEt = addField(cSec, "Device Unlock PIN", PapyJarvisPrefs.getUnlockPin(this), true);
        phraseEt = addField(cSec, "Unlock Passphrase", PapyJarvisPrefs.getUnlockPassphrase(this), false);

        // Card 5: Maintenance
        LinearLayout cMaint = makeCard(root, "STORAGE & MAINTENANCE");
        LinearLayout maintRow = new LinearLayout(this);
        maintRow.setOrientation(LinearLayout.HORIZONTAL);
        Button clrMem = makeActionBtn("CLEAR MEMORY", "#2A221A3A", "#AA86EFAC", "#D7FBE8");
        clrMem.setOnClickListener(v -> {
            PapyJarvisMemory.clearAll(this);
            Toast.makeText(this, "Long-term memory cleared", Toast.LENGTH_SHORT).show();
        });
        maintRow.addView(clrMem, new LinearLayout.LayoutParams(0, dp(40), 1f));

        Button clrTts = makeActionBtn("CLEAR AUDIO CACHE", "#2A2A141A", "#AAFB7185", "#FECACA");
        clrTts.setOnClickListener(v -> {
            GeminiTts.clearCache(this);
            Toast.makeText(this, "TTS audio cache cleared", Toast.LENGTH_SHORT).show();
        });
        LinearLayout.LayoutParams rLp = new LinearLayout.LayoutParams(0, dp(40), 1f);
        rLp.leftMargin = dp(8);
        maintRow.addView(clrTts, rLp);
        cMaint.addView(maintRow);

        Button saveBtn = makeActionBtn("SAVE & APPLY", "#7CFF9B", "#7CFF9B", "#07110D");
        saveBtn.setOnClickListener(v -> saveAndClose());
        root.addView(saveBtn, btnLp(dp(12)));

        scroll.addView(root);
        outer.addView(scroll, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f));

        outer.setOnApplyWindowInsetsListener((v, insets) -> {
            android.graphics.Insets sys = insets.getInsets(android.view.WindowInsets.Type.systemBars() | android.view.WindowInsets.Type.ime());
            v.setPadding(sys.left, sys.top, sys.right, sys.bottom);
            return insets;
        });
        setContentView(outer);
    }

    private LinearLayout makeCard(LinearLayout parent, String titleText) {
        LinearLayout card = new LinearLayout(this);
        card.setOrientation(LinearLayout.VERTICAL);
        GradientDrawable gd = new GradientDrawable();
        gd.setColor(Color.parseColor("#0B1221"));
        gd.setStroke(dp(1), Color.parseColor("#1B2E4B"));
        gd.setCornerRadius(dp(16));
        card.setBackground(gd);
        card.setPadding(dp(14), dp(14), dp(14), dp(14));
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        lp.bottomMargin = dp(12);

        TextView tv = new TextView(this);
        tv.setText(titleText);
        tv.setTextColor(Color.parseColor("#7CFF9B"));
        tv.setTextSize(11.5f);
        tv.setTypeface(Typeface.MONOSPACE, Typeface.BOLD);
        tv.setLetterSpacing(0.10f);
        tv.setPadding(0, 0, 0, dp(8));
        card.addView(tv);

        parent.addView(card, lp);
        return card;
    }

    private void addSubLabel(LinearLayout parent, String text) {
        TextView tv = new TextView(this);
        tv.setText(text);
        tv.setTextColor(Color.parseColor("#9CC7B3"));
        tv.setTextSize(12f);
        tv.setTypeface(Typeface.SANS_SERIF, Typeface.BOLD);
        tv.setPadding(0, dp(10), 0, dp(4));
        parent.addView(tv);
    }

    private EditText addField(LinearLayout parent, String label, String value, boolean isPassword) {
        addSubLabel(parent, label);
        EditText et = new EditText(this);
        et.setText(value);
        et.setTextColor(Color.parseColor("#ECFDF5"));
        et.setTextSize(14f);
        et.setTypeface(Typeface.SANS_SERIF);
        if (isPassword) {
            et.setInputType(InputType.TYPE_CLASS_NUMBER | InputType.TYPE_NUMBER_VARIATION_PASSWORD);
        }
        GradientDrawable gd = new GradientDrawable();
        gd.setColor(Color.parseColor("#1F10261E"));
        gd.setStroke(dp(1), Color.parseColor("#2F6B56"));
        gd.setCornerRadius(dp(16));
        et.setBackground(gd);
        et.setPadding(dp(12), dp(10), dp(12), dp(10));
        parent.addView(et);
        return et;
    }

    private RadioButton makeRadio(String label) {
        RadioButton rb = new RadioButton(this);
        rb.setText(label);
        rb.setTextColor(Color.parseColor("#ECFDF5"));
        rb.setTextSize(13.5f);
        rb.setTypeface(Typeface.SANS_SERIF);
        return rb;
    }

    private Switch addSwitch(LinearLayout parent, String label, boolean checked) {
        Switch sw = new Switch(this);
        sw.setText(label);
        sw.setChecked(checked);
        sw.setTextColor(Color.parseColor("#ECFDF5"));
        sw.setTextSize(13.5f);
        sw.setTypeface(Typeface.SANS_SERIF);
        sw.setPadding(0, dp(10), 0, dp(6));
        parent.addView(sw);
        return sw;
    }

    private Button makeActionBtn(String label, String fillHex, String strokeHex, String textHex) {
        Button b = new Button(this);
        b.setText(label);
        b.setTextColor(Color.parseColor(textHex));
        b.setTextSize(12f);
        b.setTypeface(Typeface.SANS_SERIF, Typeface.BOLD);
        GradientDrawable gd = new GradientDrawable();
        gd.setColor(Color.parseColor(fillHex));
        gd.setStroke(dp(1), Color.parseColor(strokeHex));
        gd.setCornerRadius(dp(12));
        b.setBackground(gd);
        return b;
    }

    private LinearLayout.LayoutParams btnLp(int topMargin) {
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, dp(46));
        lp.topMargin = topMargin;
        return lp;
    }

    private float selectedPitch() {
        int id = pitchGroup.getCheckedRadioButtonId();
        if (id == pCrisp.getId()) return 0.86f;
        if (id == pOrig.getId()) return 1.0f;
        return 0.78f;
    }

    private void loadVoiceGallery() {
        galleryTts = new TextToSpeech(this, status -> {
            if (status != TextToSpeech.SUCCESS || galleryTts == null) return;
            List<Voice> picked = new ArrayList<>();
            try {
                for (Voice v : galleryTts.getVoices()) {
                    String lang = v.getLocale().getLanguage();
                    if (("en".equals(lang) || "bn".equals(lang)) && v.getQuality() >= Voice.QUALITY_NORMAL) {
                        picked.add(v);
                    }
                }
                Collections.sort(picked, (a, b) -> {
                    int sa = voiceScore(a);
                    int sb = voiceScore(b);
                    return Integer.compare(sb, sa);
                });
            } catch (Throwable ignored) {}

            runOnUiThread(() -> {
                localVoiceGallery.removeAllViews();
                if (picked.isEmpty()) {
                    addSubLabel(localVoiceGallery, "No extra system voices found.");
                    return;
                }
                boolean localActive = PapyJarvisPrefs.VOICE_ENGINE_LOCAL.equals(PapyJarvisPrefs.getVoiceEngine(this));
                for (Voice v : picked) {
                    boolean isBn = "bn".equals(v.getLocale().getLanguage());
                    String selected = isBn ? PapyJarvisPrefs.getLocalBnVoice(this) : PapyJarvisPrefs.getLocalEnVoice(this);
                    boolean isSel = v.getName().equals(selected);

                    LinearLayout row = new LinearLayout(this);
                    row.setOrientation(LinearLayout.HORIZONTAL);
                    row.setGravity(Gravity.CENTER_VERTICAL);
                    GradientDrawable gd = new GradientDrawable();
                    gd.setColor(Color.parseColor(isSel ? "#3A1E5A3A" : "#1A10261E"));
                    gd.setStroke(dp(1), Color.parseColor(isSel ? "#7CFF9B" : "#2F6B56"));
                    gd.setCornerRadius(dp(16));
                    row.setBackground(gd);
                    row.setPadding(dp(10), dp(6), dp(8), dp(6));
                    LinearLayout.LayoutParams rLp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
                    rLp.bottomMargin = dp(6);

                    TextView lbl = new TextView(this);
                    String country = v.getLocale().getCountry();
                    String shortName = v.getName();
                    int idx = shortName.lastIndexOf('-');
                    if (idx > 0 && idx + 1 < shortName.length()) {
                        shortName = shortName.substring(idx + 1);
                    }
                    String tag = (isBn ? "[বাংলা" : "[EN") + (country.isEmpty() ? "] " : "-" + country + "] ")
                        + shortName + (v.isNetworkConnectionRequired() ? " • HD" : " • Offline");
                    lbl.setText(tag + (isSel && localActive ? " ✓" : ""));
                    lbl.setTextColor(Color.parseColor("#ECFDF5"));
                    lbl.setTextSize(12f);
                    row.addView(lbl, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));

                    Button prev = makeActionBtn("▶", "#2A16352B", "#A7F3D0", "#A7F3D0");
                    prev.setOnClickListener(x -> {
                        Intent svc = new Intent(this, PapyJarvisService.class);
                        svc.setAction(PapyJarvisService.ACTION_PREVIEW_LOCAL);
                        svc.putExtra(PapyJarvisService.EXTRA_VOICE_NAME, v.getName());
                        svc.putExtra(PapyJarvisService.EXTRA_TEXT, isBn ? "সব সিস্টেম চালু আছে স্যার।" : "All systems online and operational, Sir.");
                        startForegroundService(svc);
                    });
                    LinearLayout.LayoutParams pLp = new LinearLayout.LayoutParams(dp(40), dp(30));
                    pLp.rightMargin = dp(6);
                    row.addView(prev, pLp);

                    Button useBtn = makeActionBtn((isSel && localActive) ? "ACTIVE" : "USE", (isSel && localActive) ? "#AA7CFF9B" : "#2A16352B", "#A7F3D0", (isSel && localActive) ? "#062014" : "#D7FBE8");
                    useBtn.setOnClickListener(x -> {
                        if (isBn) PapyJarvisPrefs.setLocalBnVoice(this, v.getName());
                        else PapyJarvisPrefs.setLocalEnVoice(this, v.getName());
                        PapyJarvisPrefs.setVoiceEngine(this, PapyJarvisPrefs.VOICE_ENGINE_LOCAL);
                        engLocal.setChecked(true);
                        Intent svc = new Intent(this, PapyJarvisService.class);
                        svc.setAction(PapyJarvisService.ACTION_UPDATE);
                        startForegroundService(svc);
                        loadVoiceGallery();
                        Toast.makeText(this, "Neural Voice active: " + tag, Toast.LENGTH_SHORT).show();
                    });
                    row.addView(useBtn, new LinearLayout.LayoutParams(dp(64), dp(30)));
                    localVoiceGallery.addView(row, rLp);
                }
            });
        });
    }

    @Override
    protected void onDestroy() {
        if (galleryTts != null) {
            try { galleryTts.shutdown(); } catch (Throwable ignored) {}
        }
        super.onDestroy();
    }

    private String selectedVoice() {
        int id = voiceGroup.getCheckedRadioButtonId();
        if (id == vOrus.getId()) return "Orus";
        if (id == vFenrir.getId()) return "Fenrir";
        if (id == vPuck.getId()) return "Puck";
        if (id == vKore.getId()) return "Kore";
        return "Charon";
    }

    private String selectedEngine() {
        int id = engineGroup.getCheckedRadioButtonId();
        if (id == engCloud.getId()) return PapyJarvisPrefs.VOICE_ENGINE_CLOUD;
        if (id == engLocal.getId()) return PapyJarvisPrefs.VOICE_ENGINE_LOCAL;
        return PapyJarvisPrefs.VOICE_ENGINE_UNLIMITED;
    }

    private void saveAndClose() {
        PapyJarvisPrefs.setAiProvider(this, selectedProvider);
        PapyJarvisPrefs.setProviderApiKey(this, selectedProvider, apiKeyEt.getText().toString());
        PapyJarvisPrefs.setProviderModel(this, selectedProvider, modelEt.getText().toString());
        PapyJarvisPrefs.setCustomBaseUrl(this, customUrlEt.getText().toString());
        PapyJarvisPrefs.setWakeWord(this, wakeWordEt.getText().toString());
        PapyJarvisPrefs.setCallName(this, callNameEt.getText().toString());
        PapyJarvisPrefs.setUiLang(this, uiLangEt.getText().toString());
        PapyJarvisPrefs.setUnlockPin(this, pinEt.getText().toString());
        PapyJarvisPrefs.setUnlockPassphrase(this, phraseEt.getText().toString());
        PapyJarvisPrefs.setTtsVoice(this, selectedVoice());
        PapyJarvisPrefs.setVoiceEngine(this, selectedEngine());
        PapyJarvisPrefs.setFreeTtsPitch(this, selectedPitch());

        int exId = execGroup.getCheckedRadioButtonId();
        if (exId == rbExecRoot.getId()) PapyJarvisPrefs.setExecMode(this, PapyJarvisPrefs.EXEC_MODE_ROOT);
        else if (exId == rbExecAdb.getId()) PapyJarvisPrefs.setExecMode(this, PapyJarvisPrefs.EXEC_MODE_ADB);
        else PapyJarvisPrefs.setExecMode(this, PapyJarvisPrefs.EXEC_MODE_AUTO);
        RootShell.invalidatePrivilegeCache();

        int lId = langGroup.getCheckedRadioButtonId();
        if (lId == lEn.getId()) PapyJarvisPrefs.setVoiceLang(this, "en-US");
        else if (lId == lBn.getId()) PapyJarvisPrefs.setVoiceLang(this, "bn-BD");
        else PapyJarvisPrefs.setVoiceLang(this, "auto");

        int id = wakeGroup.getCheckedRadioButtonId();
        if (id == rbOff.getId()) PapyJarvisPrefs.setWakeMode(this, PapyJarvisPrefs.WAKE_OFF);
        else if (id == rbAlwaysOn.getId()) PapyJarvisPrefs.setWakeMode(this, PapyJarvisPrefs.WAKE_ALWAYS_ON);
        else PapyJarvisPrefs.setWakeMode(this, PapyJarvisPrefs.WAKE_SCREEN_ON);

        int dtId = doubleTapGroup.getCheckedRadioButtonId();
        if (dtId == dtTorch.getId()) PapyJarvisPrefs.setOrbDoubleTapAction(this, PapyJarvisPrefs.DOUBLE_TAP_TORCH);
        else if (dtId == dtHud.getId()) PapyJarvisPrefs.setOrbDoubleTapAction(this, PapyJarvisPrefs.DOUBLE_TAP_HUD);
        else PapyJarvisPrefs.setOrbDoubleTapAction(this, PapyJarvisPrefs.DOUBLE_TAP_QUICK_BOX);

        PapyJarvisPrefs.setVoiceReplyEnabled(this, voiceSwitch.isChecked());
        PapyJarvisPrefs.setSafetyShieldEnabled(this, shieldSwitch.isChecked());
        PapyJarvisPrefs.setOrbEnabled(this, orbSwitch.isChecked());
        PapyJarvisPrefs.setAndroDiveVisionEnabled(this, androVisionSwitch.isChecked());
        PapyJarvisPrefs.setAndroDiveConfirmGate(this, androGateSwitch.isChecked());
        PapyJarvisPrefs.setAndroDiveHudExclude(this, androHudExclSwitch.isChecked());
        PapyJarvisPrefs.setAndroDiveMcpEnabled(this, androMcpSwitch.isChecked());
        if (androMcpSwitch.isChecked()) AndroDiveMcpServer.start(this);
        else AndroDiveMcpServer.stop();

        PapyJarvisPrefs.setAppearanceTheme(this, rbThemeSolid.isChecked() ? PapyJarvisPrefs.THEME_SOLID : PapyJarvisPrefs.THEME_GLASS);
        PapyJarvisPrefs.setWakeEngine(this, rbWakeCustomField.isChecked()
            ? PapyJarvisPrefs.WAKE_ENGINE_CUSTOM : rbWakeOfflineField.isChecked()
            ? PapyJarvisPrefs.WAKE_ENGINE_OFFLINE
            : (rbWakeSpeechField.isChecked() ? PapyJarvisPrefs.WAKE_ENGINE_SPEECH : PapyJarvisPrefs.WAKE_ENGINE_FAST));
        PapyJarvisPrefs.setWakeHapticEnabled(this, wakeHapticField.isChecked());
        PapyJarvisPrefs.setWakeBeepEnabled(this, wakeBeepField.isChecked());
        PapyJarvisPrefs.setQuickActions(this, quickActionsEtField.getText().toString());
        PapyJarvisPrefs.setRoutineMorning(this, routineMorningEtField.getText().toString());
        PapyJarvisPrefs.setRoutineNight(this, routineNightEtField.getText().toString());
        PapyJarvisPrefs.setRoutineWifi(this, routineWifiEtField.getText().toString());
        PapyJarvisPrefs.setWifiRoutineEnabled(this, wifiRoutineSwField.isChecked());
        PapyJarvisPrefs.setBtRoutineEnabled(this, btRoutineSwField.isChecked());
        PapyJarvisPrefs.setBatteryAwareWake(this, batteryAwareSwField.isChecked());
        PapyJarvisPrefs.setOfflineTtsPreferred(this, offlineTtsSwField.isChecked());
        PapyJarvisPrefs.setHeadsetTriggerEnabled(this, headsetSwField.isChecked());
        PapyJarvisPrefs.setSecureConfirmEnabled(this, secureConfirmSwField.isChecked());
        PapyJarvisPrefs.setRoutineBt(this, routineBtEtField.getText().toString());

        if (orbSwitch.isChecked() && !Settings.canDrawOverlays(this)) {
            startActivity(new Intent(Settings.ACTION_MANAGE_OVERLAY_PERMISSION, Uri.parse("package:" + getPackageName())));
        }

        Intent svc = new Intent(this, PapyJarvisService.class);
        svc.setAction(PapyJarvisService.ACTION_UPDATE);
        startForegroundService(svc);

        Toast.makeText(this, "Settings saved", Toast.LENGTH_SHORT).show();
        finish();
    }

    private int voiceScore(Voice v) {
        int s = v.getQuality();
        if (v.isNetworkConnectionRequired()) s += 500;
        String c = v.getLocale().getCountry();
        if ("GB".equals(c) || "BD".equals(c)) s += 200;
        else if ("US".equals(c)) s += 150;
        return s;
    }

    private void refreshPrivilegeStatus() {
        new Thread(() -> {
            if (PapyJarvisPrefs.isAdbAutoConnect(this) && !AdbBridge.isAdbReady(this)) {
                AdbBridge.ensureAdbConnected(this);
            }
            String mode = RootShell.getActivePrivilegeMode();
            boolean shizuku = AdbBridge.isShizukuInstalled(this);
            runOnUiThread(() -> {
                if (adbStatusTv == null) return;
                if (RootShell.PRIV_ROOT.equals(mode)) {
                    adbStatusTv.setText("● ACTIVE: ROOT (uid=0)" + (shizuku ? " • Shizuku detected" : ""));
                    adbStatusTv.setTextColor(Color.parseColor("#86EFAC"));
                } else if (RootShell.PRIV_ADB.equals(mode)) {
                    adbStatusTv.setText("● ACTIVE: IN-APP ADB (uid=2000, port " + PapyJarvisPrefs.getAdbPort(this) + ")");
                    adbStatusTv.setTextColor(Color.parseColor("#7CFF9B"));
                } else {
                    adbStatusTv.setText("● LIMITED: NO ROOT / ADB NOT CONNECTED");
                    adbStatusTv.setTextColor(Color.parseColor("#FCD34D"));
                }
            });
        }).start();
    }

    private void showAndroDiveDoctorDialog() {
        TextView tv = new TextView(this);
        tv.setText("Running AndroDive Doctor & Latency Bench...");
        tv.setTextColor(Color.parseColor("#7CFF9B"));
        tv.setTextSize(12f);
        tv.setTypeface(Typeface.MONOSPACE);
        tv.setPadding(dp(18), dp(14), dp(18), dp(14));
        tv.setBackgroundColor(Color.parseColor("#0B1221"));

        AlertDialog dlg = new AlertDialog.Builder(this)
            .setTitle("AndroDive Doctor & Bench")
            .setView(tv)
            .setPositiveButton("CLOSE", null)
            .create();
        dlg.show();

        new Thread(() -> {
            String report = AndroDiveEngine.runDoctorAndBenchText(this);
            runOnUiThread(() -> tv.setText(report));
        }).start();
    }


    private void showDiagnosticsDialog() {
        StringBuilder sb = new StringBuilder();
        sb.append("Mic permission: ").append(checkSelfPermission(android.Manifest.permission.RECORD_AUDIO) == android.content.pm.PackageManager.PERMISSION_GRANTED ? "OK" : "MISSING").append("\n");
        sb.append("Overlay permission: ").append(Settings.canDrawOverlays(this) ? "OK" : "MISSING").append("\n");
        sb.append("Notifications: ").append((Build.VERSION.SDK_INT < 33 || checkSelfPermission(android.Manifest.permission.POST_NOTIFICATIONS) == android.content.pm.PackageManager.PERMISSION_GRANTED) ? "OK" : "MISSING").append("\n");
        sb.append("Wake mode: ").append(PapyJarvisPrefs.getWakeMode(this)).append("\n");
        sb.append("Wake engine: ").append(PapyJarvisPrefs.getWakeEngine(this)).append("\n");
        sb.append("Wake word: ").append(PapyJarvisPrefs.getWakeWord(this)).append("\n");
        sb.append("Speech recognizer: ").append(android.speech.SpeechRecognizer.isRecognitionAvailable(this) ? "OK" : "MISSING").append("\n");
        sb.append("AI provider: ").append(PapyJarvisPrefs.getProviderLabel(PapyJarvisPrefs.getAiProvider(this))).append("\n");
        sb.append("Accessibility: ").append(isAccessibilityServiceEnabled() ? "ON" : "OFF").append("\n");
        sb.append("ADB/Root: ").append(AdbBridge.isAdbReady(this) ? "ADB ready" : "ADB not ready").append("\n");
        sb.append("Battery optimizations: check system settings if wake stops.\n");
        new AlertDialog.Builder(this).setTitle("Diagnostics / Health Check").setMessage(sb.toString()).setPositiveButton("OK", null).show();
    }

    private boolean isAccessibilityServiceEnabled() {
        try {
            android.content.ComponentName expected = new android.content.ComponentName(this, PapyJarvisAccessibilityService.class);
            String enabled = android.provider.Settings.Secure.getString(getContentResolver(), android.provider.Settings.Secure.ENABLED_ACCESSIBILITY_SERVICES);
            if (enabled == null) return false;
            for (String part : enabled.split(":")) {
                android.content.ComponentName cn = android.content.ComponentName.unflattenFromString(part);
                if (cn != null && cn.equals(expected)) return true;
            }
        } catch (Throwable ignored) {}
        return false;
    }

    private void showActionLogDialog() {
        String log = PapyJarvisPrefs.getActionLog(this);
        if (log == null || log.trim().isEmpty()) log = "No actions logged yet.";
        TextView tv = new TextView(this);
        tv.setText(log);
        tv.setTextColor(Color.parseColor("#A7F3D0"));
        tv.setTextSize(11f);
        tv.setTypeface(Typeface.MONOSPACE);
        tv.setPadding(dp(16), dp(12), dp(16), dp(12));
        tv.setTextIsSelectable(true);
        ScrollView sv = new ScrollView(this); sv.addView(tv);
        new AlertDialog.Builder(this).setTitle("Action Log").setView(sv)
            .setPositiveButton("CLOSE", null)
            .setNegativeButton("CLEAR", (d,w) -> { PapyJarvisPrefs.clearActionLog(this); Toast.makeText(this,"Log cleared",Toast.LENGTH_SHORT).show(); })
            .show();
    }
    private void trainCustomWake() {
        final EditText et = new EditText(this);
        et.setHint("Phrase, e.g. hey papy");
        et.setText(PapyJarvisPrefs.getWakeWord(this));
        new AlertDialog.Builder(this).setTitle("Train Custom Wake Word")
            .setMessage("Speak the phrase clearly for 3 seconds after tapping TRAIN. Keep quiet for 1 second before starting.")
            .setView(et)
            .setPositiveButton("TRAIN", (d, w) -> {
                String phrase = et.getText().toString().trim();
                if (phrase.isEmpty()) { Toast.makeText(this, "Enter a phrase first", Toast.LENGTH_SHORT).show(); return; }
                if (checkSelfPermission(android.Manifest.permission.RECORD_AUDIO) != android.content.pm.PackageManager.PERMISSION_GRANTED) {
                    requestPermissions(new String[]{android.Manifest.permission.RECORD_AUDIO}, 102);
                    Toast.makeText(this, "Grant mic permission, then tap TRAIN again", Toast.LENGTH_LONG).show();
                    return;
                }
                showLiveWakeTraining(phrase);
            })
            .setNegativeButton("CLEAR", (d, w) -> { LocalWakeEngine.clear(this); Toast.makeText(this, "Custom wake cleared", Toast.LENGTH_SHORT).show(); })
            .setNeutralButton("CANCEL", null).show();
    }

    private void showLiveWakeTraining(final String phrase) {
        final TextView liveTv = new TextView(this);
        liveTv.setText("Ready. Say the phrase for 3 seconds.");
        liveTv.setTextColor(0xFFFFFFFF);
        ProgressBar pb = new ProgressBar(this);
        LinearLayout lv = new LinearLayout(this);
        lv.setOrientation(LinearLayout.VERTICAL);
        lv.addView(pb, new LinearLayout.LayoutParams(LinearLayout.LayoutParams.WRAP_CONTENT, LinearLayout.LayoutParams.WRAP_CONTENT));
        lv.addView(liveTv, new LinearLayout.LayoutParams(LinearLayout.LayoutParams.WRAP_CONTENT, LinearLayout.LayoutParams.WRAP_CONTENT));
        final AlertDialog[] dlgBox = new AlertDialog[1];
        dlgBox[0] = new AlertDialog.Builder(this)
            .setTitle("Training: " + phrase)
            .setMessage("Live feedback while the phrase is captured")
            .setView(lv)
            .setPositiveButton("ABORT", (d,w) -> { LocalWakeEngine.setTrainingListener(null); dlgBox[0].dismiss(); })
            .setNegativeButton("CANCEL", null)
            .show();
        final Runnable updater = () -> runOnUiThread(() -> {
            liveTv.setText("Listening... amplitude " + (int)(LocalWakeEngine.getLastTrainingAmplitude() * 32767));
        });
        LocalWakeEngine.setTrainingListener(updater);
        new Thread(() -> {
            boolean ok = false;
            try { ok = LocalWakeEngine.train(this, phrase, 3000); } catch (Throwable t) {}
            final boolean okFinal = ok;
            final String phraseFinal = phrase;
            runOnUiThread(() -> {
                LocalWakeEngine.setTrainingListener(null);
                dlgBox[0].dismiss();
                Toast.makeText(this, okFinal ? "Wake word trained: " + phraseFinal : "Training failed", Toast.LENGTH_LONG).show();
                if (okFinal) rbWakeCustomField.setChecked(true);
            });
        }).start();
    }

    private void showPrivacyDialog() {
        String summary = PrivacyManager.exportSummary(this);
        TextView tv = new TextView(this);
        tv.setText(summary);
        tv.setTextIsSelectable(true);
        tv.setTextSize(10f);
        tv.setTypeface(Typeface.MONOSPACE);
        ScrollView sv = new ScrollView(this); sv.addView(tv);
        new AlertDialog.Builder(this).setTitle("Privacy / Stored Data")
            .setView(sv)
            .setPositiveButton("SHARE EXPORT", (d, w) -> {
                android.content.Intent si = new android.content.Intent(android.content.Intent.ACTION_SEND);
                si.setType("text/plain");
                si.putExtra(android.content.Intent.EXTRA_TEXT, summary);
                startActivity(android.content.Intent.createChooser(si, "Export PapyJARVIS data"));
            })
            .setNegativeButton("WIPE ALL", (d, w) -> {
                PrivacyManager.wipeAll(this);
                Toast.makeText(this, "All local data wiped", Toast.LENGTH_LONG).show();
            })
            .setNeutralButton("CLOSE", null).show();
    }

    private void showPluginsDialog() {
        String list = PluginEngine.listPlugins(this);
        TextView tv = new TextView(this);
        tv.setText(list);
        tv.setTextColor(Color.parseColor("#A7F3D0"));
        tv.setTextSize(11f);
        tv.setTypeface(Typeface.MONOSPACE);
        tv.setTextIsSelectable(true);
        ScrollView sv = new ScrollView(this); sv.addView(tv);
        new AlertDialog.Builder(this).setTitle("Voice Plugins")
            .setMessage("Add: trigger phrase | shell command. Say the trigger to run it.")
            .setView(sv)
            .setPositiveButton("ADD", (d, w) -> {
                EditText trig = new EditText(this); trig.setHint("trigger phrase");
                EditText cmd = new EditText(this); cmd.setHint("shell command");
                LinearLayout box = new LinearLayout(this); box.setOrientation(LinearLayout.VERTICAL);
                box.addView(trig); box.addView(cmd);
                new AlertDialog.Builder(this).setTitle("New Plugin").setView(box)
                    .setPositiveButton("SAVE", (d2, w2) -> {
                        boolean ok = PluginEngine.addPlugin(this, trig.getText().toString(), cmd.getText().toString());
                        Toast.makeText(this, ok ? "Plugin saved" : "Rejected (invalid/refused command)", Toast.LENGTH_SHORT).show();
                    }).setNegativeButton("CANCEL", null).show();
            })
            .setNegativeButton("REMOVE", (d, w) -> {
                EditText trig = new EditText(this); trig.setHint("trigger phrase to remove");
                new AlertDialog.Builder(this).setTitle("Remove Plugin").setView(trig)
                    .setPositiveButton("REMOVE", (d2, w2) -> Toast.makeText(this,
                        PluginEngine.removePlugin(this, trig.getText().toString()) ? "Removed" : "Not found", Toast.LENGTH_SHORT).show())
                    .setNegativeButton("CANCEL", null).show();
            })
            .setNeutralButton("CLOSE", null).show();
    }

    private void showSmartHomeDialog() {
        android.content.SharedPreferences sp = getSharedPreferences("papy_smarthome", MODE_PRIVATE);
        EditText url = new EditText(this); url.setHint("http://192.168.1.10:8123");
        url.setText(sp.getString("ha_url", ""));
        EditText token = new EditText(this); token.setHint("Long-lived access token");
        token.setText(sp.getString("ha_token", ""));
        EditText entity = new EditText(this); entity.setHint("Default entity (e.g. light.living_room)");
        entity.setText(sp.getString("entity", ""));
        LinearLayout box = new LinearLayout(this); box.setOrientation(LinearLayout.VERTICAL);
        box.addView(url); box.addView(token); box.addView(entity);
        new AlertDialog.Builder(this).setTitle("Smart Home - Home Assistant")
            .setMessage("Use a local IP and a long-lived token. Try: 'turn on the living room lights'.")
            .setView(box)
            .setPositiveButton("SAVE", (d, w) -> {
                SmartHomeBridge.configure(this, url.getText().toString().trim(), token.getText().toString().trim());
                sp.edit().putString("entity", entity.getText().toString().trim()).apply();
                Toast.makeText(this, "Smart home saved", Toast.LENGTH_SHORT).show();
            })
            .setNegativeButton("CANCEL", null).show();
    }

    private void showAdbSetupDialog() {
        LinearLayout box = new LinearLayout(this);
        box.setOrientation(LinearLayout.VERTICAL);
        box.setPadding(dp(18), dp(14), dp(18), dp(8));
        box.setBackgroundColor(Color.parseColor("#0B1221"));

        TextView info = new TextView(this);
        info.setText("Non-root users can grant PAPYJARVIS full shell power (Screen Agent, Voice Unlock, App Control, Boost) via In-App Wireless ADB:\n\n"
            + "Wireless ADB is auto-detected (saved port or common ports) and auto-connects.\n"
            + "If not reachable, enable Wireless Debugging in Developer Options, then allow the prompt.\n"
            + "Optional: paste the pairing code shown in Developer Options and set the ADB port manually.");
        info.setTextColor(Color.parseColor("#D7FBE8"));
        info.setTextSize(12.5f);
        box.addView(info);

        EditText portEt = new EditText(this);
        portEt.setInputType(InputType.TYPE_CLASS_NUMBER);
        int autoPort = AdbBridge.detectAdbPort(this);
        portEt.setText(String.valueOf(autoPort > 0 ? autoPort : PapyJarvisPrefs.getAdbPort(this)));
        portEt.setTextColor(Color.parseColor("#ECFDF5"));
        portEt.setHint("ADB Port (default 5555)");
        portEt.setHintTextColor(Color.parseColor("#64748B"));
        GradientDrawable gd = new GradientDrawable();
        gd.setColor(Color.parseColor("#1F10261E"));
        gd.setStroke(dp(1), Color.parseColor("#2F6B56"));
        gd.setCornerRadius(dp(16));
        portEt.setBackground(gd);
        portEt.setPadding(dp(12), dp(10), dp(12), dp(10));
        LinearLayout.LayoutParams pLp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        pLp.topMargin = dp(12);
        box.addView(portEt, pLp);

        EditText pairEt = new EditText(this);
        pairEt.setInputType(InputType.TYPE_CLASS_TEXT);
        pairEt.setText(PapyJarvisPrefs.getAdbPairCode(this));
        pairEt.setTextColor(Color.parseColor("#ECFDF5"));
        pairEt.setHint("ADB Pairing Code (optional, from Developer Options)");
        pairEt.setHintTextColor(Color.parseColor("#64748B"));
        GradientDrawable gd2 = new GradientDrawable();
        gd2.setColor(Color.parseColor("#1F10261E"));
        gd2.setStroke(dp(1), Color.parseColor("#2F6B56"));
        gd2.setCornerRadius(dp(10));
        pairEt.setBackground(gd2);
        pairEt.setPadding(dp(12), dp(10), dp(12), dp(10));
        LinearLayout.LayoutParams pLp2 = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        pLp2.topMargin = dp(12);
        box.addView(pairEt, pLp2);

        TextView resTv = new TextView(this);
        resTv.setTextColor(Color.parseColor("#7CFF9B"));
        resTv.setTextSize(12f);
        resTv.setPadding(0, dp(10), 0, 0);
        box.addView(resTv);

        Button devBtn = makeActionBtn("OPEN DEVELOPER OPTIONS", "#2A16352B", "#66A7F3D0", "#A7F3D0");
        devBtn.setOnClickListener(v -> {
            try {
                startActivity(new Intent(Settings.ACTION_APPLICATION_DEVELOPMENT_SETTINGS));
            } catch (Throwable t) {
                startActivity(new Intent(Settings.ACTION_SETTINGS));
            }
        });
        box.addView(devBtn, btnLp(dp(10)));

        AlertDialog dlg = new AlertDialog.Builder(this)
            .setTitle("In-App Wireless ADB Setup")
            .setView(box)
            .setPositiveButton("CONNECT & AUTHORIZE", null)
            .setNegativeButton("CLOSE", null)
            .create();
        dlg.show();
        dlg.getButton(AlertDialog.BUTTON_POSITIVE).setOnClickListener(v -> {
            int port = AdbBridge.detectAdbPort(this);
            if (port <= 0) {
                try {
                    port = Integer.parseInt(portEt.getText().toString().trim());
                } catch (Exception ignored) {}
            }
            if (port > 0) PapyJarvisPrefs.setAdbPort(this, port);
            PapyJarvisPrefs.setAdbPairCode(this, pairEt.getText().toString().trim());
            resTv.setText("Connecting to 127.0.0.1:" + (port > 0 ? port : "auto-detect") + "...");
            new Thread(() -> {
                boolean connected = AdbBridge.ensureAdbConnected(this);
                RootShell.ExecResult r = connected
                    ? new RootShell.ExecResult(0, "uid=2000(shell)", "")
                    : new RootShell.ExecResult(-1, "", "ADB not connected");
                runOnUiThread(() -> {
                    if (r.exitCode == 0) {
                        resTv.setTextColor(Color.parseColor("#86EFAC"));
                        resTv.setText("CONNECTED: " + r.stdout);
                        RootShell.invalidatePrivilegeCache();
                        refreshPrivilegeStatus();
                    } else {
                        resTv.setTextColor(Color.parseColor("#FCD34D"));
                        resTv.setText("Failed: " + r.combined());
                    }
                });
            }).start();
        });
    }

    private TextView addSubLabelRet(LinearLayout parent, String text) {
        TextView tv = new TextView(this);
        tv.setText(text);
        tv.setTextColor(Color.parseColor("#9CC7B3"));
        tv.setTextSize(12f);
        tv.setTypeface(Typeface.SANS_SERIF, Typeface.BOLD);
        tv.setPadding(0, dp(10), 0, dp(4));
        parent.addView(tv);
        return tv;
    }

    private EditText makeStyledField(String value, boolean isPassword) {
        EditText et = new EditText(this);
        et.setText(value);
        et.setTextColor(Color.parseColor("#ECFDF5"));
        et.setTextSize(14f);
        et.setTypeface(Typeface.SANS_SERIF);
        if (isPassword) {
            et.setInputType(InputType.TYPE_CLASS_NUMBER | InputType.TYPE_NUMBER_VARIATION_PASSWORD);
        }
        GradientDrawable gd = new GradientDrawable();
        gd.setColor(Color.parseColor("#1F10261E"));
        gd.setStroke(dp(1), Color.parseColor("#2F6B56"));
        gd.setCornerRadius(dp(16));
        et.setBackground(gd);
        et.setPadding(dp(12), dp(10), dp(12), dp(10));
        return et;
    }

    private void refreshProviderUi() {
        String[] providers = {
            PapyJarvisPrefs.AI_FREE, PapyJarvisPrefs.AI_KILO_FREE, PapyJarvisPrefs.AI_GEMINI, PapyJarvisPrefs.AI_OPENAI,
            PapyJarvisPrefs.AI_CLAUDE, PapyJarvisPrefs.AI_GROK, PapyJarvisPrefs.AI_DEEPSEEK,
            PapyJarvisPrefs.AI_QWEN, PapyJarvisPrefs.AI_GROQ, PapyJarvisPrefs.AI_OPENROUTER,
            PapyJarvisPrefs.AI_CUSTOM
        };
        providerRow.removeAllViews();
        for (String p : providers) {
            boolean active = p.equals(selectedProvider);
            Button chip = makeActionBtn(
                PapyJarvisPrefs.getProviderLabel(p),
                active ? "#AA7CFF9B" : "#2A16352B",
                active ? "#7CFF9B" : "#2F6B56",
                active ? "#07110D" : "#D7FBE8"
            );
            chip.setPadding(dp(12), 0, dp(12), 0);
            LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, dp(34));
            lp.rightMargin = dp(6);
            chip.setOnClickListener(v -> {
                if (p.equals(selectedProvider)) return;
                PapyJarvisPrefs.setProviderApiKey(this, selectedProvider, apiKeyEt.getText().toString());
                PapyJarvisPrefs.setProviderModel(this, selectedProvider, modelEt.getText().toString());
                selectedProvider = p;
                apiKeyEt.setText(PapyJarvisPrefs.getProviderApiKey(this, selectedProvider));
                modelEt.setText(PapyJarvisPrefs.getProviderModel(this, selectedProvider));
                refreshProviderUi();
            });
            providerRow.addView(chip, lp);
        }

        boolean isFree = PapyJarvisPrefs.isNoKeyProvider(selectedProvider);
        boolean isCustom = PapyJarvisPrefs.AI_CUSTOM.equals(selectedProvider);
        String freeLabel = PapyJarvisPrefs.AI_KILO_FREE.equals(selectedProvider)
            ? "API Key (Kilo Auto Free — No Sign Up, No Key Needed)"
            : "API Key (Free Unlimited — No Key Needed)";
        apiKeyLabelTv.setText(isFree ? freeLabel : PapyJarvisPrefs.getProviderLabel(selectedProvider) + " API Key");
        apiKeyLabelTv.setVisibility(isFree ? View.GONE : View.VISIBLE);
        apiKeyEt.setVisibility(isFree ? View.GONE : View.VISIBLE);
        customUrlLabelTv.setVisibility(isCustom ? View.VISIBLE : View.GONE);
        customUrlEt.setVisibility(isCustom ? View.VISIBLE : View.GONE);

        modelPresetsRow.removeAllViews();
        String[] presets = getPresetsForProvider(selectedProvider);
        for (String m : presets) {
            Button mChip = makeActionBtn(m, "#2214271F", "#66A7F3D0", "#D7FBE8");
            mChip.setTextSize(10.5f);
            mChip.setPadding(dp(10), 0, dp(10), 0);
            LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, dp(28));
            lp.rightMargin = dp(6);
            mChip.setOnClickListener(v -> modelEt.setText(m));
            modelPresetsRow.addView(mChip, lp);
        }
    }

    private String[] getPresetsForProvider(String p) {
        if (PapyJarvisPrefs.AI_GEMINI.equals(p)) return new String[] {"gemini-3.5-flash-lite", "gemini-2.5-flash", "gemini-2.5-pro"};
        if (PapyJarvisPrefs.AI_OPENAI.equals(p)) return new String[] {"gpt-4o-mini", "gpt-4o", "o3-mini"};
        if (PapyJarvisPrefs.AI_CLAUDE.equals(p)) return new String[] {"claude-3-7-sonnet-latest", "claude-3-5-haiku-latest"};
        if (PapyJarvisPrefs.AI_GROK.equals(p)) return new String[] {"grok-3-mini", "grok-3", "grok-2-vision-1212"};
        if (PapyJarvisPrefs.AI_DEEPSEEK.equals(p)) return new String[] {"deepseek-chat", "deepseek-reasoner"};
        if (PapyJarvisPrefs.AI_QWEN.equals(p)) return new String[] {"qwen-plus", "qwen-max", "qwen-turbo"};
        if (PapyJarvisPrefs.AI_GROQ.equals(p)) return new String[] {"llama-3.3-70b-versatile", "deepseek-r1-distill-llama-70b"};
        if (PapyJarvisPrefs.AI_OPENROUTER.equals(p)) return new String[] {"deepseek/deepseek-chat-v3-0324:free", "qwen/qwen3-235b-a22b:free", "meta-llama/llama-3.3-70b-instruct:free"};
        if (PapyJarvisPrefs.AI_CUSTOM.equals(p)) return new String[] {"llama3.2", "qwen2.5", "deepseek-r1"};
        if (PapyJarvisPrefs.AI_KILO_FREE.equals(p)) return new String[] {"kilo-auto/free", "kilo-auto/small"};
        return new String[] {"openai", "deepseek", "qwen", "llama"};
    }

    private int dp(int v) {
        return (int) (v * getResources().getDisplayMetrics().density);
    }
}

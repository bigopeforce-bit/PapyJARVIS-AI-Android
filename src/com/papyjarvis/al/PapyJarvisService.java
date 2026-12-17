package com.papyjarvis.al;

import android.app.Notification;
import android.app.NotificationChannel;
import android.app.NotificationManager;
import android.app.PendingIntent;
import android.app.Service;
import android.content.Context;
import android.content.Intent;
import android.graphics.Color;
import android.graphics.PixelFormat;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.os.Bundle;
import android.os.Handler;
import android.os.IBinder;
import android.os.Looper;
import android.os.PowerManager;
import android.speech.RecognitionListener;
import android.speech.RecognizerIntent;
import android.speech.SpeechRecognizer;
import android.speech.tts.TextToSpeech;
import android.media.AudioManager;
import android.media.ToneGenerator;
import android.os.VibrationEffect;
import android.os.Vibrator;
import android.view.Gravity;
import android.view.MotionEvent;
import android.view.View;
import android.view.ViewGroup;
import android.view.WindowManager;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.atomic.AtomicBoolean;
import android.view.inputmethod.EditorInfo;
import android.widget.Button;
import android.widget.EditText;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;
import java.util.ArrayList;
import java.util.Locale;

public class PapyJarvisService extends Service {

    private static volatile Context serviceCtx;

    public static final String ACTION_UPDATE = "com.papyjarvis.al.ACTION_UPDATE";
    public static final String ACTION_SPEAK = "com.papyjarvis.al.ACTION_SPEAK";
    public static final String ACTION_PREVIEW_LOCAL = "com.papyjarvis.al.ACTION_PREVIEW_LOCAL";
    public static final String ACTION_RUN_AGENT = "com.papyjarvis.al.ACTION_RUN_AGENT";
    public static final String ACTION_CONFIRM_DANGEROUS = "com.papyjarvis.al.ACTION_CONFIRM_DANGEROUS";
    public static final String ACTION_CANCEL_DANGEROUS = "com.papyjarvis.al.ACTION_CANCEL_DANGEROUS";
    public static final String ACTION_STOP_AGENT = "com.papyjarvis.al.ACTION_STOP_AGENT";
    public static final String ACTION_HEADSET_TOGGLE = "com.papyjarvis.al.ACTION_HEADSET_TOGGLE";
    public static final String ACTION_EVENT = "com.papyjarvis.al.EVENT";
    public static final String EXTRA_TEXT = "text";
    public static final String EXTRA_VOICE_NAME = "voice_name";
    public static final String EXTRA_EVENT_TYPE = "event_type";

    private static final String CHANNEL_ID = "papyjarvis_core_channel";
    private final Handler mainHandler = new Handler(Looper.getMainLooper());
    private PowerManager powerManager;
    private PowerManager.WakeLock wakeLock;
    private TextToSpeech tts;
    private boolean ttsReady = false;

    private SpeechRecognizer recognizer;
    private boolean listeningActive = false;
    private boolean onDemandListening = false;
    private boolean awaitingCommandAfterWake = false;

    private WindowManager windowManager;
    private ImageView orbView;
    private TextView statusPillView;
    private View quickBoxView;
    private TextView quickBoxOutput;
    private View agentBannerView;
    private TextView agentBannerText;
    private final Runnable hidePillRunnable = this::hideStatusPill;
    private ToneGenerator toneGen;
    private final java.util.List<String> pendingDangerCommands = new ArrayList<>();
    private View dangerConfirmView;
    private int pillStreamToken = 0;
    private String retryCommand;
    private boolean retryFromOverlay;
    private int retryAttempts = 0;
    private final Runnable retryTickRunnable = this::tickRetry;
    private EmergencyBridge.ShakeDetector shakeDetector;
    private final Runnable locationCheckTick = new Runnable() {
        @Override
        public void run() {
            checkLocationRoutine();
            mainHandler.postDelayed(this, 60000);
        }
    };

    private void playWakeCue() {
        try {
            if (PapyJarvisPrefs.isWakeHapticEnabled(this)) {
                Vibrator v = (Vibrator) getSystemService(VIBRATOR_SERVICE);
                if (v != null) v.vibrate(VibrationEffect.createOneShot(80, VibrationEffect.DEFAULT_AMPLITUDE));
            }
            if (PapyJarvisPrefs.isWakeBeepEnabled(this)) {
                if (toneGen == null) toneGen = new ToneGenerator(AudioManager.STREAM_MUSIC, 70);
                toneGen.startTone(ToneGenerator.TONE_PROP_ACK, 120);
            }
        } catch (Throwable ignored) {}
    }

    private void syncHeadsetTrigger() {
        try {
            android.media.AudioManager am = (android.media.AudioManager) getSystemService(AUDIO_SERVICE);
            if (am == null) return;
            android.content.ComponentName cn = new android.content.ComponentName(this, HeadsetButtonReceiver.class);
            if (PapyJarvisPrefs.isHeadsetTriggerEnabled(this)) {
                am.registerMediaButtonEventReceiver(cn);
            } else {
                try { am.unregisterMediaButtonEventReceiver(cn); } catch (Throwable ignored) {}
            }
        } catch (Throwable ignored) {}
    }

    private boolean isLowLatencyEngine() {
        String e = PapyJarvisPrefs.getWakeEngine(this);
        return PapyJarvisPrefs.WAKE_ENGINE_FAST.equals(e) || PapyJarvisPrefs.WAKE_ENGINE_OFFLINE.equals(e);
    }

    @Override
    public void onCreate() {
        super.onCreate();
        serviceCtx = this;
        RootShell.init(this);
        powerManager = (PowerManager) getSystemService(POWER_SERVICE);
        windowManager = (WindowManager) getSystemService(WINDOW_SERVICE);
        createNotificationChannel();
        startForeground(101, buildNotification("PapyJARVIS-Al-Android Core Online"));
        GeminiTts.prewarm(this, "Yes, Sir?");

        AndroDiveEngine.setHudVisibilityDelegate(visible -> mainHandler.post(() -> {
            if (agentBannerView != null) {
                agentBannerView.setVisibility(visible ? View.VISIBLE : View.INVISIBLE);
            }
        }));
        AndroDiveEngine.setConfirmDelegate((title, detail, decision, latch) ->
            mainHandler.post(() -> showAndroDiveConfirmOverlay(title, detail, decision, latch))
        );
        syncAndroDiveMcp();
        syncHeadsetTrigger();
        startShakeDetector();
        locationCheckTick.run();

        tts = new TextToSpeech(this, status -> {
            if (status == TextToSpeech.SUCCESS) {
                int res = tts.setLanguage(Locale.UK);
                if (res == TextToSpeech.LANG_MISSING_DATA || res == TextToSpeech.LANG_NOT_SUPPORTED) {
                    tts.setLanguage(Locale.US);
                }
                try {
                    for (android.speech.tts.Voice v : tts.getVoices()) {
                        boolean offlineOk = !PapyJarvisPrefs.isOfflineTtsPreferred(this) || !v.isNetworkConnectionRequired();
                        if (offlineOk && v.getLocale().getLanguage().equals("en") && !v.isNetworkConnectionRequired()
                            && (v.getName().contains("gb") || v.getName().contains("male") || v.getQuality() >= 400)) {
                            tts.setVoice(v);
                            break;
                        }
                    }
                } catch (Throwable ignored) {}
                tts.setPitch(0.92f);
                tts.setSpeechRate(1.05f);
                ttsReady = true;
            }
        });
    }

    @Override
    public int onStartCommand(Intent intent, int flags, int startId) {
        if (intent != null && ACTION_SPEAK.equals(intent.getAction())) {
            String msg = intent.getStringExtra(EXTRA_TEXT);
            if (msg != null && !msg.isEmpty()) speak(msg);
        } else if (intent != null && ACTION_EVENT.equals(intent.getAction())) {
            String event = intent.getStringExtra(EXTRA_EVENT_TYPE);
            String text = intent.getStringExtra(EXTRA_TEXT);
            if (event != null && "OCR_CAMERA".equals(event)) {
                // not used now
            }
        } else if (intent != null && ACTION_PREVIEW_LOCAL.equals(intent.getAction())) {
            String vName = intent.getStringExtra(EXTRA_VOICE_NAME);
            String msg = intent.getStringExtra(EXTRA_TEXT);
            previewLocalVoice(vName, msg);
        } else if (intent != null && ACTION_RUN_AGENT.equals(intent.getAction())) {
            String goal = intent.getStringExtra(EXTRA_TEXT);
            if (goal != null && !goal.isEmpty()) startAutonomousAgent(goal);
        } else if (intent != null && ACTION_CONFIRM_DANGEROUS.equals(intent.getAction())) {
            confirmDangerousCommands();
        } else if (intent != null && ACTION_CANCEL_DANGEROUS.equals(intent.getAction())) {
            cancelDangerousCommands();
        } else if (intent != null && ACTION_STOP_AGENT.equals(intent.getAction())) {
            stopAgentNow();
        } else if (intent != null && ACTION_HEADSET_TOGGLE.equals(intent.getAction())) {
            startOnDemandVoice();
        } else {
            refreshState();
        }
        return START_STICKY;
    }

    private void refreshState() {
        String mode = PapyJarvisPrefs.getWakeMode(this);
        updateWakeLock(PapyJarvisPrefs.WAKE_ALWAYS_ON.equals(mode));
        updateFloatingOrb(PapyJarvisPrefs.isOrbEnabled(this));

        String status = "Wake: " + mode + (PapyJarvisPrefs.isOrbEnabled(this) ? " | Orb ON" : "");
        NotificationManager nm = (NotificationManager) getSystemService(NOTIFICATION_SERVICE);
        if (nm != null) nm.notify(101, buildNotification(status));

        if (PapyJarvisPrefs.WAKE_OFF.equals(mode)) {
            if (!onDemandListening) stopWakeLoop();
        } else {
            startWakeLoop();
        }
    }

    private void updateWakeLock(boolean alwaysOn) {
        if (alwaysOn) {
            if (wakeLock == null && powerManager != null) {
                wakeLock = powerManager.newWakeLock(PowerManager.PARTIAL_WAKE_LOCK, "PapyJARVIS-Al-Android:AlwaysOnWake");
            }
            if (wakeLock != null && !wakeLock.isHeld()) {
                wakeLock.acquire();
            }
        } else {
            if (wakeLock != null && wakeLock.isHeld()) {
                wakeLock.release();
            }
        }
    }

    private void startWakeLoop() {
        if (listeningActive) return;
        if (PapyJarvisPrefs.WAKE_ENGINE_CUSTOM.equals(PapyJarvisPrefs.getWakeEngine(this)) && LocalWakeEngine.hasTemplate(this)) {
            listeningActive = true;
            LocalWakeEngine.start(this, () -> {
                PapyJarvisPrefs.appendActionLog(this, "CUSTOM WAKE: " + LocalWakeEngine.getLabel(this));
                playWakeCue();
                speak("Yes, Sir.");
                awaitingCommandAfterWake = true;
                mainHandler.post(() -> {
                    showStatusPill("Yes, Sir. Listening...", "#7CFF9B", 0);
                    startOnDemandVoice();
                });
            });
            return;
        }
        listeningActive = true;
        scheduleNextListen(300);
    }

    private void stopWakeLoop() {
        listeningActive = false;
        LocalWakeEngine.stop();
        mainHandler.removeCallbacksAndMessages(null);
        destroyRecognizer();
    }

    private void scheduleNextListen(long delayMs) {
        if (!listeningActive) return;
        if (PapyJarvisPrefs.isBatteryAwareWake(this)) {
            try {
                android.content.Intent bi = registerReceiver(null, new android.content.IntentFilter(android.content.Intent.ACTION_BATTERY_CHANGED));
                if (bi != null) {
                    int level = bi.getIntExtra(android.os.BatteryManager.EXTRA_LEVEL, -1);
                    int scale = bi.getIntExtra(android.os.BatteryManager.EXTRA_SCALE, 100);
                    int pct = (level >= 0 && scale > 0) ? level * 100 / scale : 100;
                    int plugged = bi.getIntExtra(android.os.BatteryManager.EXTRA_PLUGGED, 0);
                    if (plugged == 0 && pct <= PapyJarvisPrefs.getBatteryWakeThreshold(this)) {
                        delayMs = Math.max(delayMs, 3000L);
                    }
                }
            } catch (Throwable ignored) {}
        }
        mainHandler.postDelayed(() -> listenOnce(false), delayMs);
    }

    private void startOnDemandVoice() {
        if (onDemandListening) {
            onDemandListening = false;
            destroyRecognizer();
            setOrbColor("#00F0FF");
            hideStatusPill();
            return;
        }
        onDemandListening = true;
        setOrbColor("#00FFCC");
        showStatusPill("LISTENING...", "#00FFCC", 0);
        listenOnce(true);
    }

    private void listenOnce(boolean isOnDemand) {
        if (!isOnDemand && !listeningActive) return;
        if (!isOnDemand) {
            String mode = PapyJarvisPrefs.getWakeMode(this);
            if (PapyJarvisPrefs.WAKE_OFF.equals(mode)) {
                listeningActive = false;
                return;
            }
            if (PapyJarvisPrefs.WAKE_SCREEN_ON.equals(mode) && powerManager != null && !powerManager.isInteractive()) {
                scheduleNextListen(isLowLatencyEngine() ? 700 : 1500);
                return;
            }
        }
        if (!SpeechRecognizer.isRecognitionAvailable(this)) {
            if (isOnDemand) {
                onDemandListening = false;
                setOrbColor("#00F0FF");
                showStatusPill("Speech unavailable", "#FF2A5F", 2500);
            } else {
                scheduleNextListen(5000);
            }
            return;
        }

        destroyRecognizer();
        try {
            recognizer = SpeechRecognizer.createSpeechRecognizer(this);
            recognizer.setRecognitionListener(new RecognitionListener() {
                @Override public void onReadyForSpeech(Bundle params) {
                    if (isOnDemand || awaitingCommandAfterWake) {
                        showStatusPill("Listening...", "#00FFCC", 0);
                    }
                }
                @Override public void onBeginningOfSpeech() {
                    if (isOnDemand || awaitingCommandAfterWake) {
                        showStatusPill("Hearing you...", "#00FFCC", 0);
                    }
                }
                @Override public void onRmsChanged(float rmsdB) {}
                @Override public void onBufferReceived(byte[] buffer) {}
                @Override public void onEndOfSpeech() {
                    if (isOnDemand || awaitingCommandAfterWake) {
                        showStatusPill("Processing speech...", "#38BDF8", 0);
                    }
                }
                @Override public void onEvent(int eventType, Bundle params) {}

                @Override
                public void onError(int error) {
                    if (isOnDemand) {
                        onDemandListening = false;
                        setOrbColor("#00F0FF");
                        showStatusPill("No speech detected", "#FF2A5F", 2000);
                        destroyRecognizer();
                        return;
                    }
                    if (awaitingCommandAfterWake) {
                        awaitingCommandAfterWake = false;
                        showStatusPill("Didn't catch that. Say \"Hey Papy\" again.", "#FFB020", 2500);
                    }
                    scheduleNextListen(error == SpeechRecognizer.ERROR_RECOGNIZER_BUSY ? 700 : (isLowLatencyEngine() ? 250 : 700));
                }

                @Override
                public void onPartialResults(Bundle partialResults) {
                    ArrayList<String> part = partialResults.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION);
                    if (part != null && !part.isEmpty()) {
                        String heard = part.get(0);
                        if (isOnDemand || awaitingCommandAfterWake) {
                            showStatusPill("Hearing: " + heard, "#00FFCC", 0);
                            setOrbColor("#00FF9D");
                        }
                    }
                }

                @Override
                public void onResults(Bundle results) {
                    ArrayList<String> list = results.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION);
                    if (isOnDemand) {
                        onDemandListening = false;
                        destroyRecognizer();
                        if (list != null && !list.isEmpty()) {
                            String cmd = list.get(0);
                            setOrbColor("#38BDF8");
                            showStatusPill("You said: " + cmd, "#38BDF8", 0);
                            emitEvent("USER", cmd);
                            processCommandInBackground(cmd, true);
                        } else {
                            setOrbColor("#00F0FF");
                            hideStatusPill();
                        }
                        return;
                    }
                    if (list != null && !list.isEmpty()) {
                        handleHeardPhrase(list.get(0));
                    } else {
                        if (awaitingCommandAfterWake) {
                            awaitingCommandAfterWake = false;
                            showStatusPill("Didn't catch that. Say \"Hey Papy\" again.", "#FFB020", 2500);
                        }
                        scheduleNextListen(500);
                    }
                }
            });

            Intent intent = new Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH);
            intent.putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL, RecognizerIntent.LANGUAGE_MODEL_FREE_FORM);
            intent.putExtra(RecognizerIntent.EXTRA_PARTIAL_RESULTS, true);
            intent.putExtra(RecognizerIntent.EXTRA_MAX_RESULTS, 1);
            if (PapyJarvisPrefs.WAKE_ENGINE_OFFLINE.equals(PapyJarvisPrefs.getWakeEngine(this))) {
                intent.putExtra(RecognizerIntent.EXTRA_PREFER_OFFLINE, true);
            }
            String lang = PapyJarvisPrefs.getVoiceLang(this);
            if (!"auto".equals(lang)) {
                intent.putExtra(RecognizerIntent.EXTRA_LANGUAGE, lang);
            } else {
                intent.putExtra(RecognizerIntent.EXTRA_LANGUAGE, Locale.getDefault().toLanguageTag());
            }
            recognizer.startListening(intent);
        } catch (Throwable t) {
            if (isOnDemand) {
                onDemandListening = false;
                setOrbColor("#00F0FF");
                showStatusPill("Mic error", "#FF2A5F", 2000);
            } else {
                scheduleNextListen(2000);
            }
        }
    }

    private void handleHeardPhrase(String phrase) {
        String lower = phrase.toLowerCase(Locale.ROOT).trim();
        if (awaitingCommandAfterWake) {
            awaitingCommandAfterWake = false;
            String cmd = phrase == null ? "" : phrase.trim();
            // if user just repeats wake word, keep waiting
            String rem = extractAfterWakeWord(lower);
            if (rem != null && rem.isEmpty()) {
                awaitingCommandAfterWake = true;
                playWakeCue();
                speak("Yes, Sir.");
                emitEvent("PAPYJARVIS", "Yes, Sir.");
                showStatusPill("Yes, Sir. Listening...", "#7CFF9B", 0);
                setOrbColor("#00FF9D");
                scheduleNextListen(isLowLatencyEngine() ? 450 : 900);
                return;
            }
            if (cmd.isEmpty()) { scheduleNextListen(500); return; }
            emitEvent("USER", cmd);
            showStatusPill("You said: " + cmd, "#38BDF8", 0);
            setOrbColor("#38BDF8");
            processCommandInBackground(cmd, false);
            scheduleNextListen(isLowLatencyEngine() ? 700 : 1500);
            return;
        }

        String remainder = extractAfterWakeWord(lower);
        if (remainder != null) {
            if (remainder.isEmpty()) {
                awaitingCommandAfterWake = true;
                playWakeCue();
                speak("Yes, Sir.");
                emitEvent("WAKE", "Wake word detected");
                emitEvent("PAPYJARVIS", "Yes, Sir.");
                showStatusPill("Yes, Sir. Listening...", "#7CFF9B", 0);
                setOrbColor("#00FF9D");
                scheduleNextListen(isLowLatencyEngine() ? 450 : 900);
            } else {
                emitEvent("USER", remainder);
                showStatusPill("You said: " + remainder, "#38BDF8", 0);
                setOrbColor("#38BDF8");
                processCommandInBackground(remainder, false);
                scheduleNextListen(isLowLatencyEngine() ? 700 : 1500);
            }
        } else {
            // no wake word; keep listening quietly
            scheduleNextListen(isLowLatencyEngine() ? 180 : 400);
        }
    }

    private String extractAfterWakeWord(String lowerRaw) {
        String lower = lowerRaw.toLowerCase(Locale.ROOT)
            .replaceAll("[^a-z0-9\\s]", " ")
            .replaceAll("\\s+", " ")
            .trim();
        String wake = PapyJarvisPrefs.getWakeWord(this);
        String w = wake.toLowerCase(Locale.ROOT).replaceAll("[^a-z0-9\\s]", " ").replaceAll("\\s+", " ").trim();

        java.util.ArrayList<String> wakes = new java.util.ArrayList<String>();
        if (!w.isEmpty()) wakes.add(w);
        // common aliases / speech-recognition variants
        wakes.add("hey papy");
        wakes.add("ok papy");
        wakes.add("hi papy");
        wakes.add("papy jarvis");
        wakes.add("papyjarvis");
        wakes.add("papy al");
        wakes.add("hey papy jarvis");
        wakes.add("hey papyjarvis");
        wakes.add("ok papyjarvis");
        wakes.add("hey papi");
        wakes.add("hey pappy");
        wakes.add("ok papi");
        wakes.add("papi");
        wakes.add("pappy");
        wakes.add("papy");
        wakes.add("jarvis");
        wakes.add("jervis");

        // prefer longest match first to avoid stripping just "papy" from "hey papy ..."
        java.util.Collections.sort(wakes, (a,b) -> Integer.compare(b.length(), a.length()));

        for (String x : wakes) {
            if (x == null || x.isEmpty()) continue;
            int i = lower.indexOf(x);
            if (i >= 0) {
                // require word boundary-ish start (or start of string)
                if (i > 0 && Character.isLetterOrDigit(lower.charAt(i - 1))) continue;
                int end = i + x.length();
                if (end < lower.length() && Character.isLetterOrDigit(lower.charAt(end))) continue;
                return lower.substring(end).trim();
            }
        }
        return null;
    }

    private void processCommandInBackground(String cmdText, boolean fromOverlay) {
        new Thread(() -> {
            PapyJarvisPrefs.appendActionLog(this, "CMD: " + cmdText);
            String lowCmd = cmdText == null ? "" : cmdText.toLowerCase(Locale.ROOT).trim();
            // user-defined phrase -> command aliases
            try {
                String resolvedPhrase = CustomPhrases.resolve(this, cmdText);
                if (resolvedPhrase != null && !resolvedPhrase.isEmpty()) {
                    processCommandInBackground(resolvedPhrase, fromOverlay);
                    return;
                }
            } catch (Throwable ignored) {}
            // driving dashboard quick replies when driving mode active
            String dash = DrivingDashboard.handleCommand(this, cmdText);
            if (dash != null) { emitEvent("PAPYJARVIS", dash); return; }

            if (SafePanic.isPanic(cmdText)) {
                pendingEmergency = null;
                mainHandler.removeCallbacks(retryTickRunnable);
                retryCommand = null; retrySecondsRef = null;
                hideDangerConfirmOverlay();
                stopAgentNow();
                AppLock.setEnabled(this, true); AppLock.markLocked();
                mainHandler.post(() -> { updateFloatingOrb(false); hideStatusPill(); hideQuickCommandBox(); });
                emitEvent("PAPYJARVIS", "Panic mode activated. Stopped, hidden, locked.");
                return;
            }
            if (lowCmd.contains("confirm emergency") && pendingEmergency != null) {
                sendEmergency();
                return;
            }
            if ((lowCmd.equals("cancel") || lowCmd.equals("cancel emergency")) && pendingEmergency != null) {
                pendingEmergency = null;
                hideDangerConfirmOverlay();
                showStatusPill("Emergency cancelled, Sir.", "#FFB020", 3000);
                return;
            }
            if (lowCmd.equals("confirm") || lowCmd.equals("approve") || lowCmd.contains("confirm command")) {
                confirmDangerousCommands();
                return;
            }
            if (lowCmd.equals("cancel") || lowCmd.equals("cancel command") || lowCmd.equals("no don't")) {
                cancelDangerousCommands();
                return;
            }
            if (lowCmd.contains("stop agent") || lowCmd.equals("stop") || lowCmd.contains("stop androdive")) {
                stopAgentNow();
                return;
            }
            if (AppLock.isEnabled(this) && AppLock.isLockedNow(this)
                    && (lowCmd.contains("unlock app") || lowCmd.contains("unlock papy")
                        || lowCmd.contains("unlock papyjarvis"))) {
                try {
                    startActivity(AppLock.unlockIntent(this));
                } catch (Throwable ignored) {}
                showStatusPill("Please confirm your identity to unlock PapyJARVIS, Sir.", "#FFB020", 0);
                return;
            }
            String langCmd = PapyJarvisPrefs.parseLanguageCommand(cmdText);
            if (langCmd != null) {
                PapyJarvisPrefs.setUiLang(this, langCmd);
                PapyJarvisPrefs.setVoiceLang(this, langCmd);
                emitEvent("SYSTEM", "Language set to " + langCmd);
                speak("Language set to " + langCmd + ".");
                scheduleNextListen(isLowLatencyEngine() ? 700 : 1500);
                return;
            }
            String offline = RootShell.tryOfflineCommand(this, cmdText);
            if (offline == null) offline = PluginEngine.handleCommand(this, cmdText);
            if (offline == null) offline = SmartHomeBridge.handleCommand(this, cmdText);
            if (offline == null) offline = CalendarBridge.handleCommand(this, cmdText);
            if (offline == null) offline = MemoryPlus.handleCommand(this, cmdText);
            if (offline == null) offline = Journal.handleCommand(this, cmdText);
            if (offline == null) offline = RoutineEngine.handleCommand(this, cmdText);
            if (offline == null) offline = NotificationBridge.handleCommand(this, cmdText);
            if (offline == null) offline = MediaControl.handleCommand(this, cmdText);
            if (offline == null) offline = ScreenReaderVoice.handleCommand(this, cmdText);
            if (offline == null) offline = TranslationEngine.handleCommand(this, cmdText);
            if (offline == null) offline = EmergencyBridge.handleCommand(this, cmdText);
            if (offline == null) offline = LocationRoutines.handleCommand(this, cmdText);
            if (offline == null) offline = BtDeviceRoutines.handleCommand(this, cmdText);
            if (offline == null) offline = Briefings.handleCommand(this, cmdText);
            if (offline == null) offline = AppLock.handleCommand(this, cmdText);
            if (offline == null) offline = VoiceSettingsParser.handleCommand(this, cmdText);
            if (offline == null) offline = ClipboardBridge.handleCommand(this, cmdText);
            if (offline == null) offline = TimerReminder.handleCommand(this, cmdText);
            if (offline == null) offline = QuickTemplates.handleCommand(this, cmdText);
            if (offline == null) offline = Diagnostics.handleCommand(this, cmdText);
            if (offline == null) offline = ShellCraft.handleCommand(this, cmdText);
            if (offline == null) offline = ScreenDump.handleCommand(this, cmdText);
            if (offline == null) offline = Scenes.handleCommand(this, cmdText);
            if (offline == null) offline = NightlySummary.handleCommand(this, cmdText);
            if (offline == null) offline = DataExport.handleCommand(this, cmdText);
            if (offline == null) offline = OpenByVoice.handleCommand(this, cmdText);
            if (offline == null) offline = ScreenshotBridge.handleCommand(this, cmdText);
            if (offline == null) offline = WeatherTrigger.handleCommand(this, cmdText);
            if (offline == null) offline = DeviceActions.handleCommand(this, cmdText);
            if (offline == null) offline = FocusSchedule.handleCommand(this, cmdText);
            if (offline == null) offline = FlashlightTools.handleCommand(this, cmdText);
            if (offline == null) offline = QuickCalc.handleCommand(this, cmdText);
            if (offline == null) offline = ContactsBridge.handleCommand(this, cmdText);
            if (offline == null) offline = OcrBridge.handleCommand(this, cmdText);
            if (offline == null) offline = FindFiles.handleCommand(this, cmdText);
            if (offline == null) offline = Profiles.handleCommand(this, cmdText);
            if (offline == null) offline = Macros.handleCommand(this, cmdText);
            if (offline == null) offline = BackupRestore.handleCommand(this, cmdText);
            if (offline == null) offline = SmartNotify.handleCommand(this, cmdText);
            if (offline == null) offline = QuickLists.handleCommand(this, cmdText);
            if (offline == null) offline = ParkingSpot.handleCommand(this, cmdText);
            if (offline == null) offline = ChargingRoutines.handleCommand(this, cmdText);
            if (offline == null) offline = PrivacyMode.handleCommand(this, cmdText);
            if (offline == null) offline = HelpCatalog.handleCommand(this, cmdText);
            if (offline == null) offline = CalendarAware.handleCommand(this, cmdText);
            if (offline == null) offline = FindMyPhone.handleCommand(this, cmdText);
            if (offline == null) offline = CaptureInbox.handleCommand(this, cmdText);
            if (offline == null) offline = ThermalGuard.handleCommand(this, cmdText);
            if (offline == null) offline = SavedPlaces.handleCommand(this, cmdText);
            if (offline == null) offline = CustomPhrases.handleCommand(this, cmdText);
            if (offline == null) offline = Habits.handleCommand(this, cmdText);
            if (offline == null) offline = HealthLog.handleCommand(this, cmdText);
            if (offline == null) offline = MoneyLog.handleCommand(this, cmdText);
            if (offline == null) offline = AppTimeLimits.handleCommand(this, cmdText);
            if (offline == null) offline = SmartHomeGroups.handleCommand(this, cmdText);
            if (offline == null) offline = PermissionAudit.handleCommand(this, cmdText);
            if (offline == null) offline = WeeklyReview.handleCommand(this, cmdText);
            if (offline == null) offline = VoiceCamera.handleCommand(this, cmdText);
            if (offline != null) {
                String handled = offline;
                if (handled.startsWith("OPEN_URL:")) {
                    String url = handled.substring("OPEN_URL:".length());
                    Intent bi = new Intent(Intent.ACTION_VIEW, android.net.Uri.parse(url));
                    bi.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
                    try { startActivity(bi); handled = "Opening that now, Sir."; }
                    catch (Throwable t) { handled = "Cannot open: " + url; }
                } else if (handled.equals("OPEN_CAMERA_OCR")) {
                    try {
                        Intent cam = new Intent(this, MainActivity.class);
                        cam.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_SINGLE_TOP);
                        cam.putExtra("papy_action", "ocr_camera");
                        startActivity(cam);
                        handled = "Opening camera for OCR, Sir.";
                    } catch (Throwable e) {
                        handled = "Camera unavailable: " + e.getMessage();
                    }
                } else if (handled.startsWith("CONFIRM_EMERGENCY:")) {
                    String payload = handled.substring("CONFIRM_EMERGENCY:".length());
                    pendingEmergency = payload;
                    handled = "Emergency ready. Say CONFIRM EMERGENCY to send, or CANCEL.";
                    mainHandler.post(() -> showDangerConfirmOverlay(java.util.Collections.singletonList("SEND EMERGENCY SMS (say confirm)")));
                } else if (handled.equals("HIDE_PAPY")) {
                    handled = "Papy hidden, Sir.";
                    mainHandler.post(() -> { updateFloatingOrb(false); hideStatusPill(); });
                }
                final String finalOffline = handled;
                PapyJarvisPrefs.setLastReversibleAction(this, cmdText);
                PapyJarvisPrefs.appendActionLog(this, "REPLY: " + finalOffline);
                emitEvent("PAPYJARVIS", finalOffline);
                mainHandler.post(() -> {
                    setOrbColor("#00F0FF");
                    showStatusPill("Papy: " + finalOffline, "#7CFF9B", 6000);
                    appendQuickBoxOutput("PAPYJARVIS: " + finalOffline);
                });
                if (PapyJarvisPrefs.isVoiceReplyEnabled(this)) speak(finalOffline);
                return;
            }
            GeminiBrain.BrainResponse resp = GeminiBrain.ask(this, cmdText);
            PapyJarvisPrefs.appendActionLog(this, "REPLY: " + (resp.reply == null ? "" : resp.reply));
            if (resp.isAgentMode) {
                String goal = (resp.agentGoal != null && !resp.agentGoal.isEmpty()) ? resp.agentGoal : cmdText;
                if (PapyJarvisPrefs.isVoiceReplyEnabled(this) && !resp.reply.isEmpty()) speak(resp.reply);
                mainHandler.post(() -> {
                    hideQuickCommandBox();
                    hideStatusPill();
                    startAutonomousAgent(goal);
                });
                return;
            }
            StringBuilder fullReply = new StringBuilder(resp.reply);
            if (!resp.commands.isEmpty() && !resp.requiresConfirm) {
                for (String c : resp.commands) {
                    if (PapyJarvisPrefs.isSafetyShieldEnabled(this) && RootShell.isDangerousCommand(c)) {
                        fullReply.append("\n[Blocked dangerous command: ").append(c).append("]");
                    } else {
                        RootShell.ExecResult r = RootShell.exec(c, 8000);
                        String out = r.combined();
                        if (!out.isEmpty()) fullReply.append("\n").append(out);
                    }
                }
            } else if (resp.requiresConfirm && !resp.commands.isEmpty()) {
                pendingDangerCommands.clear();
                pendingDangerCommands.addAll(resp.commands);
                PapyJarvisPrefs.appendActionLog(this, "PENDING CONFIRM: " + resp.commands);
                fullReply.append("\n[Awaiting your confirmation: tap APPROVE on the overlay, say 'confirm', or use the HUD log.]");
                mainHandler.post(() -> showDangerConfirmOverlay(resp.commands));
            }
            if (!pendingDangerCommands.isEmpty() && !resp.requiresConfirm) {
                // stale pending cleared when a new normal command runs
                pendingDangerCommands.clear();
            }
            String outMsg = fullReply.toString();
            emitEvent("PAPYJARVIS", outMsg);
            final String reply = resp.reply;
            final boolean fromOv = fromOverlay;
            mainHandler.post(() -> {
                setOrbColor("#00F0FF");
                streamReply("Papy: " + reply);
                appendQuickBoxOutput("PAPYJARVIS: " + outMsg);
            });
            if (PapyJarvisPrefs.isVoiceReplyEnabled(this)) speak(reply);
            if (isRateLimitReply(reply) && retryAttempts < 2) {
                retryCommand = cmdText;
                retryFromOverlay = fromOv;
                mainHandler.post(this::startRetryCountdown);
            }
        }).start();
    }

    private boolean isRateLimitReply(String reply) {
        if (reply == null) return false;
        String r = reply.toLowerCase(Locale.ROOT);
        return r.contains("rate limited") || r.contains("429") || r.contains("402") || r.contains("free_limit");
    }

    /** Show a reply word-by-word in the overlay for a live, streamed feel. */
    private void streamReply(String full) {
        final int token = ++pillStreamToken;
        String[] words = full.split(" ");
        StringBuilder sb = new StringBuilder();
        mainHandler.post(() -> showStatusPill(words.length > 0 ? words[0] : full, "#7CFF9B", 0));
        for (int i = 1; i < words.length; i++) {
            final String w = words[i];
            final boolean last = i == words.length - 1;
            mainHandler.postDelayed(() -> {
                if (token != pillStreamToken) return;
                String cur = statusPillView != null && statusPillView.getText() != null ? statusPillView.getText().toString() : "";
                showStatusPill(cur + " " + w, "#7CFF9B", last ? 7000 : 0);
            }, i * 55L);
        }
    }

    private void startRetryCountdown() {
        if (retryCommand == null) return;
        retryAttempts++;
        final int attempt = retryAttempts;
        final int[] left = {45};
        mainHandler.removeCallbacks(retryTickRunnable);
        mainHandler.post(retryTickRunnable);
        PapyJarvisPrefs.appendActionLog(this, "RETRY: rate limited, attempt " + attempt + " in 45s");
        retrySecondsRef = left;
    }

    private int[] retrySecondsRef;
    private String pendingEmergency;

    private void tickRetry() {
        if (retryCommand == null || retrySecondsRef == null) return;
        int left = retrySecondsRef[0];
        if (left <= 0) {
            String cmd = retryCommand;
            boolean ov = retryFromOverlay;
            retryCommand = null;
            retrySecondsRef = null;
            showStatusPill("Retrying, Sir...", "#38BDF8", 0);
            processCommandInBackground(cmd, ov);
            return;
        }
        showStatusPill("Rate limited, Sir. Retrying in " + left + "s...", "#FFB020", 0);
        retrySecondsRef[0] = left - 1;
        mainHandler.postDelayed(retryTickRunnable, 1000);
    }

    private void startShakeDetector() {
        try {
            shakeDetector = new EmergencyBridge.ShakeDetector(this, () -> {
                mainHandler.post(() -> {
                    try {
                        String out = EmergencyBridge.handleCommand(this, "help");
                        if (out != null && out.startsWith("CONFIRM_EMERGENCY:")) {
                            String payload = out.substring("CONFIRM_EMERGENCY:".length());
                            pendingEmergency = payload;
                            showDangerConfirmOverlay(java.util.Collections.singletonList("SEND EMERGENCY SMS (say confirm)"));
                        } else if (out != null && !out.isEmpty()) {
                            showStatusPill("Papy: " + out, "#7CFF9B", 5000);
                            if (PapyJarvisPrefs.isVoiceReplyEnabled(this)) speak(out);
                        }
                    } catch (Throwable ignored) {}
                });
            });
            shakeDetector.start();
        } catch (Throwable ignored) {}
    }

    private void checkLocationRoutine() {
        try {
            FocusSchedule.check(this);
            String res = LocationRoutines.check(this);
            if (res != null && !res.isEmpty()) {
                PapyJarvisPrefs.appendActionLog(this, "LOCATION: " + res);
                mainHandler.post(() -> {
                    setOrbColor("#00E5FF");
                    showStatusPill("Papy: " + res, "#7CFF9B", 7000);
                    if (PapyJarvisPrefs.isVoiceReplyEnabled(this)) speak(res);
                });
            }
            // GPS-based driving mode auto-toggle (best-effort via speed)
            try {
                android.location.LocationManager lm = (android.location.LocationManager) getSystemService(Context.LOCATION_SERVICE);
                if (lm != null && (checkSelfPermission(android.Manifest.permission.ACCESS_FINE_LOCATION) == android.content.pm.PackageManager.PERMISSION_GRANTED
                        || checkSelfPermission(android.Manifest.permission.ACCESS_COARSE_LOCATION) == android.content.pm.PackageManager.PERMISSION_GRANTED)) {
                    android.location.Location best = null;
                    for (String prov : lm.getProviders(true)) {
                        try { android.location.Location l = lm.getLastKnownLocation(prov); if (l != null && (best == null || l.getTime() > best.getTime())) best = l; } catch (Throwable ignored) {}
                    }
                    if (best != null && best.hasSpeed()) {
                        float kmh = best.getSpeed() * 3.6f;
                        android.content.SharedPreferences msp = getSharedPreferences("papy_modes", Context.MODE_PRIVATE);
                        boolean driving = msp.getBoolean("driving", false);
                        boolean auto = msp.getBoolean("driving_auto", true);
                        if (auto && !driving && kmh > 25f) {
                            msp.edit().putBoolean("driving", true).putBoolean("driving_auto_active", true).apply();
                            RootShell.exec("settings put global zen_mode 1 2>/dev/null", 2000);
                            mainHandler.post(() -> { showStatusPill("Papy: Driving mode on (speed " + (int)kmh + " km/h)", "#38BDF8", 5000); if (PapyJarvisPrefs.isVoiceReplyEnabled(this)) speak("Driving mode on, Sir."); });
                        } else if (auto && driving && msp.getBoolean("driving_auto_active", false) && kmh < 8f) {
                            msp.edit().putBoolean("driving", false).putBoolean("driving_auto_active", false).apply();
                            RootShell.exec("settings put global zen_mode 0 2>/dev/null", 2000);
                            mainHandler.post(() -> { showStatusPill("Papy: Driving mode off", "#7CFF9B", 4000); if (PapyJarvisPrefs.isVoiceReplyEnabled(this)) speak("Driving mode off, Sir."); });
                        }
                    }
                }
            } catch (Throwable ignored) {}
            String briefing = Briefings.check(this);
            if (briefing != null && !briefing.isEmpty()) {
                PapyJarvisPrefs.appendActionLog(this, "BRIEFING: " + briefing);
                mainHandler.post(() -> {
                    setOrbColor("#7CFF9B");
                    showStatusPill("Papy: " + briefing, "#7CFF9B", 9000);
                    if (PapyJarvisPrefs.isVoiceReplyEnabled(this)) speak(briefing);
                });
            }
            String timer = TimerReminder.check(this);
            if (timer != null && !timer.isEmpty()) {
                PapyJarvisPrefs.appendActionLog(this, "TIMER: " + timer);
                final String tmsg = timer;
                mainHandler.post(() -> {
                    setOrbColor("#F59E0B");
                    // If it's a scheduled action, execute it (RUN: prefix)
                    if (tmsg.startsWith("RUN:")) {
                        String action = tmsg.substring(4).trim();
                        showStatusPill("Papy: running scheduled action", "#F59E0B", 5000);
                        processCommandInBackground(action, false);
                    } else {
                        showStatusPill("Papy: " + tmsg, "#F59E0B", 9000);
                        if (PapyJarvisPrefs.isVoiceReplyEnabled(this)) speak(tmsg);
                    }
                });
            }
            String weather = WeatherTrigger.check(this);
            if (weather != null && !weather.isEmpty()) {
                PapyJarvisPrefs.appendActionLog(this, "WEATHER: " + weather);
                mainHandler.post(() -> {
                    setOrbColor("#38BDF8");
                    showStatusPill("Papy: " + weather, "#38BDF8", 9000);
                    if (PapyJarvisPrefs.isVoiceReplyEnabled(this)) speak(weather);
                });
            }
            String batt = DeviceActions.checkBattery(this);
            if (batt != null && !batt.isEmpty()) {
                PapyJarvisPrefs.appendActionLog(this, "BATTERY: " + batt);
                mainHandler.post(() -> {
                    showStatusPill("Papy: " + batt, "#FFB020", 7000);
                    if (PapyJarvisPrefs.isVoiceReplyEnabled(this)) speak(batt);
                });
            }
            String chg = ChargingRoutines.check(this);
            if (chg != null && !chg.isEmpty()) {
                PapyJarvisPrefs.appendActionLog(this, "CHARGING: " + chg);
                final String cmsg = chg;
                mainHandler.post(() -> {
                    if (cmsg.startsWith("RUN:")) {
                        processCommandInBackground(cmsg.substring(4).trim(), false);
                    } else {
                        showStatusPill("Papy: " + cmsg, "#7CFF9B", 6000);
                        if (PapyJarvisPrefs.isVoiceReplyEnabled(this)) speak(cmsg);
                    }
                });
            }
            String cal = CalendarAware.check(this);
            if (cal != null && !cal.isEmpty()) {
                PapyJarvisPrefs.appendActionLog(this, "CALENDAR: " + cal);
                final String cmsg = cal;
                mainHandler.post(() -> { showStatusPill("Papy: " + cmsg, "#7CFF9B", 7000); if (PapyJarvisPrefs.isVoiceReplyEnabled(this)) speak(cmsg); });
            }
            String th = ThermalGuard.check(this);
            if (th != null && !th.isEmpty()) {
                PapyJarvisPrefs.appendActionLog(this, "THERMAL: " + th);
                final String tmsg = th;
                mainHandler.post(() -> { showStatusPill("Papy: " + tmsg, "#FFB020", 8000); if (PapyJarvisPrefs.isVoiceReplyEnabled(this)) speak(tmsg); });
            }
            // saved places arrival/departure rules
            try {
                java.util.List<String> places = SavedPlaces.check(this);
                if (places != null) for (String p : places) {
                    if (p == null || p.isEmpty()) continue;
                    PapyJarvisPrefs.appendActionLog(this, "PLACE: " + p);
                    final String pmsg = p;
                    if (pmsg.startsWith("RUN:")) {
                        processCommandInBackground(pmsg.substring(4).trim(), false);
                    } else {
                        mainHandler.post(() -> { showStatusPill("Papy: " + pmsg, "#00E5FF", 7000); if (PapyJarvisPrefs.isVoiceReplyEnabled(this)) speak(pmsg); });
                    }
                }
            } catch (Throwable ignored) {}
            checkAndAnnounce(Habits.check(this), "HABIT", "#A7F3D0");
            checkAndAnnounce(HealthLog.check(this), "HEALTH", "#7CFF9B");
            checkAndAnnounce(AppTimeLimits.check(this), "APP-TIME", "#F59E0B");
        } catch (Throwable ignored) {}
    }

    private void checkAndAnnounce(String msg, String tag, String color) {
        if (msg == null || msg.isEmpty()) return;
        try {
            PapyJarvisPrefs.appendActionLog(this, tag + ": " + msg);
            final String m = msg;
            mainHandler.post(() -> { showStatusPill("Papy: " + m, color, 8000); if (PapyJarvisPrefs.isVoiceReplyEnabled(this)) speak(m); });
        } catch (Throwable ignored) {}
    }

    private void sendEmergency() {
        if (pendingEmergency == null) return;
        String payload = pendingEmergency;
        pendingEmergency = null;
        hideDangerConfirmOverlay();
        final String fPayload = payload;
        final int[] left = {5};
        final Runnable[] tick = new Runnable[1];
        tick[0] = () -> {
            // abort if cancelled or replaced
            if (pendingEmergency == null || !pendingEmergency.equals("__COUNTDOWN__" + fPayload)) {
                return;
            }
            int n = left[0];
            if (n <= 0) {
                pendingEmergency = null;
                try {
                    String number = "";
                    String body = "";
                    for (String part : fPayload.split(";")) {
                        if (part.startsWith("number=")) number = part.substring("number=".length()).trim();
                        else if (part.startsWith("body=")) body = part.substring("body=".length()).trim();
                    }
                    android.content.Intent si = new android.content.Intent(android.content.Intent.ACTION_SENDTO);
                    si.setData(android.net.Uri.parse("smsto:" + number));
                    si.putExtra("sms_body", body);
                    si.addFlags(android.content.Intent.FLAG_ACTIVITY_NEW_TASK);
                    startActivity(si);
                    showStatusPill("Emergency SMS opened for your final send, Sir.", "#7CFF9B", 5000);
                    PapyJarvisPrefs.appendActionLog(this, "EMERGENCY: opened SMS draft");
                } catch (Throwable t) {
                    showStatusPill("Emergency failed: " + t.getMessage(), "#FF2A5F", 5000);
                }
                return;
            }
            showStatusPill("Emergency SMS in " + n + "s... say CANCEL", "#FF2A5F", 0);
            left[0] = n - 1;
            mainHandler.postDelayed(tick[0], 1000);
        };
        pendingEmergency = "__COUNTDOWN__" + fPayload;
        tick[0].run();
    }

    private void confirmDangerousCommands() {
        if (PapyJarvisPrefs.isSecureConfirmEnabled(this) && !pendingDangerCommands.isEmpty()) {
            Intent ci = new Intent(this, SecureConfirmActivity.class);
            ci.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
            ci.putExtra("confirm", true);
            startActivity(ci);
            return;
        }
        if (pendingDangerCommands.isEmpty()) {
            speak("Nothing awaiting confirmation, Sir.");
            return;
        }
        java.util.List<String> cmds = new ArrayList<>(pendingDangerCommands);
        pendingDangerCommands.clear();
        hideDangerConfirmOverlay();
        StringBuilder sb = new StringBuilder("Confirmed. Executing, Sir.");
        for (String c : cmds) {
            PapyJarvisPrefs.appendActionLog(this, "CONFIRMED EXEC: " + c);
            RootShell.ExecResult r = RootShell.exec(c, 10000);
            String out = r.combined();
            if (!out.isEmpty()) sb.append("\n").append(out);
        }
        emitEvent("PAPYJARVIS", sb.toString());
        mainHandler.post(() -> {
            setOrbColor("#00F0FF");
            showStatusPill(sb.toString(), "#7CFF9B", 7000);
        });
        if (PapyJarvisPrefs.isVoiceReplyEnabled(this)) speak("Done, Sir.");
    }

    private void cancelDangerousCommands() {
        if (pendingDangerCommands.isEmpty()) return;
        PapyJarvisPrefs.appendActionLog(this, "CANCELLED: " + pendingDangerCommands);
        pendingDangerCommands.clear();
        hideDangerConfirmOverlay();
        showStatusPill("Cancelled, Sir.", "#FFB020", 3000);
        speak("Cancelled, Sir.");
    }

    private void stopAgentNow() {
        ScreenAgent.stop();
        PapyJarvisPrefs.appendActionLog(this, "STOP requested");
        showStatusPill("Stopped, Sir.", "#FFB020", 3000);
    }

    private void hideDangerConfirmOverlay() {
        mainHandler.post(() -> {
            if (dangerConfirmView != null && windowManager != null) {
                try { windowManager.removeView(dangerConfirmView); } catch (Throwable ignored) {}
                dangerConfirmView = null;
            }
        });
    }

    private void showDangerConfirmOverlay(java.util.List<String> cmds) {
        if (windowManager == null || !android.provider.Settings.canDrawOverlays(this)) return;
        hideDangerConfirmOverlay();
        LinearLayout box = new LinearLayout(this);
        box.setOrientation(LinearLayout.VERTICAL);
        GradientDrawable bg = new GradientDrawable();
        bg.setColor(Color.parseColor("#F2161E2A"));
        bg.setStroke(dp(2), Color.parseColor("#FFB020"));
        bg.setCornerRadius(dp(16));
        box.setBackground(bg);
        TextView t = new TextView(this);
        t.setText("CONFIRM ACTION?\n" + String.join("\n", cmds));
        t.setTextColor(Color.parseColor("#FDE68A"));
        t.setTextSize(11f);
        t.setTypeface(Typeface.MONOSPACE);
        t.setPadding(dp(14), dp(10), dp(14), dp(8));
        box.addView(t);
        LinearLayout row = new LinearLayout(this);
        row.setOrientation(LinearLayout.HORIZONTAL);
        Button yes = new Button(this); yes.setText("APPROVE");
        yes.setTextColor(Color.parseColor("#07110D"));
        yes.setBackground(new GradientDrawable()); ((GradientDrawable)yes.getBackground()).setColor(Color.parseColor("#7CFF9B"));
        ((GradientDrawable)yes.getBackground()).setCornerRadius(dp(12));
        yes.setOnClickListener(v -> confirmDangerousCommands());
        Button no = new Button(this); no.setText("CANCEL");
        no.setTextColor(Color.parseColor("#FECACA"));
        GradientDrawable ng = new GradientDrawable(); ng.setColor(Color.parseColor("#7F1D1D")); ng.setCornerRadius(dp(12));
        no.setBackground(ng);
        no.setOnClickListener(v -> cancelDangerousCommands());
        row.addView(yes); row.addView(no);
        box.addView(row);
        WindowManager.LayoutParams lp = new WindowManager.LayoutParams(
            WindowManager.LayoutParams.WRAP_CONTENT, WindowManager.LayoutParams.WRAP_CONTENT,
            WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY,
            WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE | WindowManager.LayoutParams.FLAG_WATCH_OUTSIDE_TOUCH,
            PixelFormat.TRANSLUCENT);
        lp.gravity = Gravity.TOP | Gravity.CENTER_HORIZONTAL;
        lp.y = dp(110);
        try {
            windowManager.addView(box, lp);
            dangerConfirmView = box;
        } catch (Throwable ignored) {}
    }

    private void startAutonomousAgent(String goal) {
        setOrbColor("#A855F7");
        showAgentBanner("ANDRODIVE: Initializing...");
        ScreenAgent.runTask(this, goal, new ScreenAgent.AgentListener() {
            @Override
            public void onStep(int step, int maxSteps, String status) {
                String msg = "ANDRODIVE [" + step + "/" + maxSteps + "] " + status;
                mainHandler.post(() -> showAgentBanner(msg));
                emitEvent("AGENT", msg);
            }

            @Override
            public void onFinished(String finalReply) {
                mainHandler.post(() -> {
                    hideAgentBanner();
                    setOrbColor("#00F0FF");
                    showStatusPill(finalReply, "#00F0FF", 5000);
                });
                emitEvent("PAPYJARVIS", finalReply);
                if (PapyJarvisPrefs.isVoiceReplyEnabled(PapyJarvisService.this)) speak(finalReply);
            }
        });
    }

    private void showAgentBanner(String text) {
        if (windowManager == null || !android.provider.Settings.canDrawOverlays(this)) return;
        if (agentBannerView == null) {
            LinearLayout bar = new LinearLayout(this);
            bar.setOrientation(LinearLayout.HORIZONTAL);
            bar.setGravity(Gravity.CENTER_VERTICAL);
            GradientDrawable bg = new GradientDrawable();
            bg.setColor(Color.parseColor("#EE070D1F"));
            bg.setStroke(dp(1), Color.parseColor("#A855F7"));
            bg.setCornerRadius(dp(14));
            bar.setBackground(bg);
            bar.setPadding(dp(12), dp(6), dp(8), dp(6));

            agentBannerText = new TextView(this);
            agentBannerText.setTextColor(Color.parseColor("#E6F7FF"));
            agentBannerText.setTextSize(11f);
            agentBannerText.setTypeface(Typeface.MONOSPACE);
            agentBannerText.setMaxWidth(dp(220));
            bar.addView(agentBannerText, new LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f));

            Button stopBtn = makeBoxBtn("STOP", "#FF2A5F", "#FF2A5F", "#FFFFFF");
            stopBtn.setOnClickListener(v -> {
                ScreenAgent.stop();
                hideAgentBanner();
                setOrbColor("#00F0FF");
            });
            LinearLayout.LayoutParams sLp = new LinearLayout.LayoutParams(dp(52), dp(28));
            sLp.leftMargin = dp(8);
            bar.addView(stopBtn, sLp);

            WindowManager.LayoutParams lp = new WindowManager.LayoutParams(
                WindowManager.LayoutParams.WRAP_CONTENT,
                WindowManager.LayoutParams.WRAP_CONTENT,
                WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY,
                WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE,
                PixelFormat.TRANSLUCENT
            );
            lp.gravity = Gravity.TOP | Gravity.CENTER_HORIZONTAL;
            lp.y = dp(44);
            try {
                windowManager.addView(bar, lp);
                agentBannerView = bar;
            } catch (Throwable t) {
                return;
            }
        }
        if (agentBannerText != null) agentBannerText.setText(text);
    }

    private void hideAgentBanner() {
        if (agentBannerView != null && windowManager != null) {
            try { windowManager.removeView(agentBannerView); } catch (Throwable ignored) {}
            agentBannerView = null;
            agentBannerText = null;
        }
    }

    private void emitEvent(String type, String text) {
        Intent i = new Intent(ACTION_EVENT);
        i.setPackage(getPackageName());
        i.putExtra(EXTRA_EVENT_TYPE, type);
        i.putExtra(EXTRA_TEXT, text);
        sendBroadcast(i);
    }

    private void previewLocalVoice(String voiceName, String text) {
        if (!ttsReady || tts == null) return;
        GeminiTts.stop();
        try {
            if (voiceName != null && !voiceName.isEmpty()) {
                for (android.speech.tts.Voice v : tts.getVoices()) {
                    if (voiceName.equals(v.getName())) {
                        tts.setVoice(v);
                        break;
                    }
                }
            }
            tts.setPitch(0.94f);
            tts.setSpeechRate(1.02f);
            tts.speak(text != null ? text : "All systems online.", TextToSpeech.QUEUE_FLUSH, null, "papyjarvis_prev");
        } catch (Throwable ignored) {}
    }

    private void speak(String text) {
        final String t = text == null ? "" : text;
        mainHandler.post(() -> {
            if (statusPillView != null && t != null && !t.isEmpty()) {
                // keep live reply visible while speaking
            }
        });
        GeminiTts.speakAsync(this, t, () -> {
            if (ttsReady && tts != null) {
                try {
                    boolean isBn = GeminiTts.containsBangla(text);
                    String targetName = isBn ? PapyJarvisPrefs.getLocalBnVoice(this) : PapyJarvisPrefs.getLocalEnVoice(this);
                    boolean applied = false;
                    if (!targetName.isEmpty()) {
                        for (android.speech.tts.Voice v : tts.getVoices()) {
                            if (targetName.equals(v.getName())) {
                                tts.setVoice(v);
                                applied = true;
                                break;
                            }
                        }
                    }
                    if (!applied) {
                        try {
                            String uiLang = PapyJarvisPrefs.getUiLang(this);
                            if (uiLang != null && !uiLang.isEmpty() && !"en".equalsIgnoreCase(uiLang)) {
                                tts.setLanguage(new Locale(uiLang));
                            } else {
                                tts.setLanguage(isBn ? new Locale("bn", "BD") : Locale.UK);
                            }
                        } catch (Throwable ignored) {}
                    }
                } catch (Throwable ignored) {}
                tts.speak(text, TextToSpeech.QUEUE_FLUSH, null, "papyjarvis_utt");
            }
        });
    }

    private void destroyRecognizer() {
        if (recognizer != null) {
            try { recognizer.destroy(); } catch (Throwable ignored) {}
            recognizer = null;
        }
    }

    private void setOrbColor(String hex) {
        mainHandler.post(() -> {
            if (orbView == null) return;
            try {
                if ("#00FF9D".equalsIgnoreCase(hex) || "#00E5FF".equalsIgnoreCase(hex) || "#7CFF9B".equalsIgnoreCase(hex)) {
                    orbView.setImageResource(R.drawable.orb_3d_listening);
                } else if ("#A855F7".equalsIgnoreCase(hex) || "#FF2A5F".equalsIgnoreCase(hex) || "#FF4444".equalsIgnoreCase(hex)) {
                    orbView.setImageResource(R.drawable.orb_3d_alert);
                } else {
                    orbView.setImageResource(R.drawable.orb_3d);
                }
                orbView.setColorFilter(null);
                orbView.setAlpha(0.96f);
            } catch (Throwable ignored) {}
        });
    }

    private void showStatusPill(String text, String strokeHex, long autoHideMs) {
        mainHandler.removeCallbacks(hidePillRunnable);
        if (windowManager == null || !android.provider.Settings.canDrawOverlays(this)) return;

        if (statusPillView == null) {
            TextView tv = new TextView(this);
            tv.setTextColor(Color.parseColor("#E6F7FF"));
            tv.setTextSize(12f);
            tv.setTypeface(Typeface.MONOSPACE);
            tv.setPadding(dp(12), dp(8), dp(12), dp(8));
            tv.setMaxWidth(dp(280));
            WindowManager.LayoutParams lp = new WindowManager.LayoutParams(
                WindowManager.LayoutParams.WRAP_CONTENT,
                WindowManager.LayoutParams.WRAP_CONTENT,
                WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY,
                WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE,
                PixelFormat.TRANSLUCENT
            );
            lp.gravity = Gravity.TOP | Gravity.CENTER_HORIZONTAL;
            lp.y = dp(48);
            try {
                windowManager.addView(tv, lp);
                statusPillView = tv;
            } catch (Throwable t) {
                return;
            }
        }
        GradientDrawable gd = new GradientDrawable();
        gd.setColor(Color.parseColor("#EE070D1F"));
        gd.setStroke(dp(1), Color.parseColor(strokeHex));
        gd.setCornerRadius(dp(14));
        statusPillView.setBackground(gd);
        statusPillView.setText(text);

        if (autoHideMs > 0) {
            mainHandler.postDelayed(hidePillRunnable, autoHideMs);
        }
    }

    private void hideStatusPill() {
        if (statusPillView != null && windowManager != null) {
            try { windowManager.removeView(statusPillView); } catch (Throwable ignored) {}
            statusPillView = null;
        }
    }

    private void showQuickCommandBox() {
        if (quickBoxView != null || windowManager == null || !android.provider.Settings.canDrawOverlays(this)) return;

        LinearLayout box = new LinearLayout(this);
        box.setOrientation(LinearLayout.VERTICAL);
        GradientDrawable bg = new GradientDrawable();
        bg.setColor(Color.parseColor("#F2050814"));
        bg.setStroke(dp(2), Color.parseColor("#00F0FF"));
        bg.setCornerRadius(dp(14));
        box.setBackground(bg);
        box.setPadding(dp(14), dp(12), dp(14), dp(12));

        // Top bar
        LinearLayout top = new LinearLayout(this);
        top.setOrientation(LinearLayout.HORIZONTAL);
        top.setGravity(Gravity.CENTER_VERTICAL);

        TextView title = new TextView(this);
        title.setText("PapyJARVIS-Al-Android // QUICK CMD");
        title.setTextColor(Color.parseColor("#00F0FF"));
        title.setTextSize(13f);
        title.setTypeface(Typeface.MONOSPACE, Typeface.BOLD);
        top.addView(title, new LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f));

        Button hudBtn = makeBoxBtn("HUD", "#0A1128", "#0077FF", "#00F0FF");
        hudBtn.setOnClickListener(v -> {
            hideQuickCommandBox();
            Intent launch = new Intent(PapyJarvisService.this, MainActivity.class);
            launch.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_SINGLE_TOP);
            startActivity(launch);
        });
        LinearLayout.LayoutParams hLp = new LinearLayout.LayoutParams(dp(50), dp(30));
        hLp.rightMargin = dp(6);
        top.addView(hudBtn, hLp);

        Button closeBtn = makeBoxBtn("X", "#0A1128", "#FF2A5F", "#FF2A5F");
        closeBtn.setOnClickListener(v -> hideQuickCommandBox());
        top.addView(closeBtn, new LinearLayout.LayoutParams(dp(38), dp(30)));
        box.addView(top);

        // Quick Action Row
        LinearLayout qRow = new LinearLayout(this);
        qRow.setOrientation(LinearLayout.HORIZONTAL);
        LinearLayout.LayoutParams qRowLp = new LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT);
        qRowLp.topMargin = dp(8);

        Button scanBtn = makeBoxBtn("SCAN", "#0A1128", "#A855F7", "#A855F7");
        scanBtn.setOnClickListener(v -> {
            appendQuickBoxOutput("Scanning current screen...");
            new Thread(() -> {
                String fg = ScreenVision.getForegroundApp();
                java.util.List<String> els = ScreenVision.dumpUiElements();
                StringBuilder sum = new StringBuilder("App: " + fg + "\nElements: " + els.size());
                for (int idx = 0; idx < Math.min(8, els.size()); idx++) {
                    sum.append("\n").append(els.get(idx));
                }
                GeminiBrain.BrainResponse r = GeminiBrain.ask(this, "Briefly summarize what is on my screen right now based on these UI elements:\n" + sum.toString());
                mainHandler.post(() -> appendQuickBoxOutput("SCREEN: " + r.reply));
                if (PapyJarvisPrefs.isVoiceReplyEnabled(this)) speak(r.reply);
            }).start();
        });
        qRow.addView(scanBtn, new LinearLayout.LayoutParams(0, dp(28), 1f));

        Button wifiBtn = makeBoxBtn("WIFI", "#0A1128", "#0077FF", "#00F0FF");
        wifiBtn.setOnClickListener(v -> processCommandInBackground("wifi on", false));
        LinearLayout.LayoutParams wLp = new LinearLayout.LayoutParams(0, dp(28), 1f);
        wLp.leftMargin = dp(6);
        qRow.addView(wifiBtn, wLp);

        Button torchBtn = makeBoxBtn("TORCH", "#0A1128", "#0077FF", "#00F0FF");
        torchBtn.setOnClickListener(v -> processCommandInBackground("torch on", false));
        qRow.addView(torchBtn, wLp);

        Button boostBtn = makeBoxBtn("BOOST", "#0A1128", "#00FF9D", "#00FF9D");
        boostBtn.setOnClickListener(v -> {
            appendQuickBoxOutput("Trimming background caches...");
            new Thread(() -> {
                RootShell.exec("am kill-all && sync && echo 3 > /proc/sys/vm/drop_caches", 5000);
                mainHandler.post(() -> appendQuickBoxOutput("PAPYJARVIS: Background RAM optimized, Sir."));
                if (PapyJarvisPrefs.isVoiceReplyEnabled(this)) speak("Background memory optimized, Sir.");
            }).start();
        });
        qRow.addView(boostBtn, wLp);
        box.addView(qRow, qRowLp);

        // Mini output area
        ScrollView outScroll = new ScrollView(this);
        quickBoxOutput = new TextView(this);
        quickBoxOutput.setTextColor(Color.parseColor("#94A3B8"));
        quickBoxOutput.setTextSize(12f);
        quickBoxOutput.setTypeface(Typeface.MONOSPACE);
        quickBoxOutput.setLineSpacing(3f, 1.12f);
        quickBoxOutput.setText("Ready, Sir. Type any command.");
        quickBoxOutput.addOnLayoutChangeListener((v, l, t, r, b, ol, ot, or, ob) -> {
            if (b != ob) outScroll.post(() -> outScroll.smoothScrollTo(0, b));
        });
        outScroll.addView(quickBoxOutput);
        LinearLayout.LayoutParams outLp = new LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, dp(100));
        outLp.topMargin = dp(8);
        box.addView(outScroll, outLp);

        // Input row
        LinearLayout row = new LinearLayout(this);
        row.setOrientation(LinearLayout.HORIZONTAL);
        row.setGravity(Gravity.CENTER_VERTICAL);
        LinearLayout.LayoutParams rowLp = new LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT);
        rowLp.topMargin = dp(8);

        EditText et = new EditText(this);
        et.setHint("Order PapyJARVIS-Al-Android..");
        et.setHintTextColor(Color.parseColor("#476B85"));
        et.setTextColor(Color.parseColor("#E6F7FF"));
        et.setTextSize(14f);
        et.setTypeface(Typeface.MONOSPACE);
        GradientDrawable etBg = new GradientDrawable();
        etBg.setColor(Color.parseColor("#0A1128"));
        etBg.setStroke(dp(1), Color.parseColor("#00F0FF"));
        etBg.setCornerRadius(dp(8));
        et.setBackground(etBg);
        et.setPadding(dp(10), dp(8), dp(10), dp(8));
        et.setSingleLine(true);
        et.setImeOptions(EditorInfo.IME_ACTION_SEND);
        row.addView(et, new LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f));

        Runnable submit = () -> {
            String cmd = et.getText().toString().trim();
            if (cmd.isEmpty()) return;
            et.setText("");
            appendQuickBoxOutput("YOU: " + cmd);
            emitEvent("USER", cmd);
            processCommandInBackground(cmd, false);
        };
        et.setOnEditorActionListener((v, actionId, e) -> { submit.run(); return true; });

        Button runBtn = makeBoxBtn("RUN", "#00F0FF", "#00F0FF", "#050814");
        runBtn.setOnClickListener(v -> submit.run());
        LinearLayout.LayoutParams rLp = new LinearLayout.LayoutParams(dp(56), dp(38));
        rLp.leftMargin = dp(6);
        row.addView(runBtn, rLp);

        box.addView(row, rowLp);

        int width = (int) (getResources().getDisplayMetrics().widthPixels * 0.90f);
        WindowManager.LayoutParams lp = new WindowManager.LayoutParams(
            width,
            WindowManager.LayoutParams.WRAP_CONTENT,
            WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY,
            WindowManager.LayoutParams.FLAG_NOT_TOUCH_MODAL,
            PixelFormat.TRANSLUCENT
        );
        lp.gravity = Gravity.CENTER_HORIZONTAL | Gravity.TOP;
        lp.y = dp(90);
        lp.softInputMode = WindowManager.LayoutParams.SOFT_INPUT_STATE_VISIBLE;

        try {
            windowManager.addView(box, lp);
            quickBoxView = box;
            et.requestFocus();
        } catch (Throwable ignored) {}
    }

    private void appendQuickBoxOutput(String line) {
        if (quickBoxOutput == null) return;
        String cur = quickBoxOutput.getText().toString();
        if ("Ready, Sir. Type any command.".equals(cur)) cur = "";
        quickBoxOutput.setText((cur.isEmpty() ? "" : cur + "\n\n") + line);
    }

    private void hideQuickCommandBox() {
        if (quickBoxView != null && windowManager != null) {
            try { windowManager.removeView(quickBoxView); } catch (Throwable ignored) {}
            quickBoxView = null;
            quickBoxOutput = null;
        }
    }

    private Button makeBoxBtn(String label, String fillHex, String strokeHex, String textHex) {
        Button b = new Button(this);
        b.setText(label);
        b.setTextColor(Color.parseColor(textHex));
        b.setTextSize(11f);
        b.setTypeface(Typeface.MONOSPACE, Typeface.BOLD);
        b.setPadding(0, 0, 0, 0);
        GradientDrawable gd = new GradientDrawable();
        gd.setColor(Color.parseColor(fillHex));
        gd.setStroke(dp(1), Color.parseColor(strokeHex));
        gd.setCornerRadius(dp(8));
        b.setBackground(gd);
        return b;
    }

    private void updateFloatingOrb(boolean show) {
        if (!show) {
            if (orbView != null && windowManager != null) {
                try { windowManager.removeView(orbView); } catch (Throwable ignored) {}
                orbView = null;
            }
            hideStatusPill();
            hideQuickCommandBox();
            return;
        }
        if (orbView != null || windowManager == null) return;
        if (!android.provider.Settings.canDrawOverlays(this)) return;

        ImageView orb = new ImageView(this);
        orb.setImageResource(R.drawable.orb_3d);
        orb.setScaleType(ImageView.ScaleType.FIT_CENTER);
        orb.setAlpha(0.96f);
        orb.setPadding(dp(2), dp(2), dp(2), dp(2));

        int size = dp(62);
        WindowManager.LayoutParams lp = new WindowManager.LayoutParams(
            size, size,
            WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY,
            WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE,
            PixelFormat.TRANSLUCENT
        );
        lp.gravity = Gravity.TOP | Gravity.START;
        lp.x = 30;
        lp.y = 350;

        orb.setOnTouchListener(new View.OnTouchListener() {
            private int initX, initY;
            private float touchX, touchY;
            private boolean moved;
            private boolean longTriggered;
            private long lastTapTime = 0;
            private boolean torchOn = false;
            private final Runnable singleTapTask = () -> startOnDemandVoice();
            private final Runnable longPressTask = () -> {
                if (!moved) {
                    longTriggered = true;
                    showQuickCommandBox();
                }
            };

            @Override
            public boolean onTouch(View v, MotionEvent e) {
                switch (e.getAction()) {
                    case MotionEvent.ACTION_DOWN:
                        initX = lp.x; initY = lp.y;
                        touchX = e.getRawX(); touchY = e.getRawY();
                        moved = false;
                        longTriggered = false;
                        mainHandler.postDelayed(longPressTask, 450);
                        return true;
                    case MotionEvent.ACTION_MOVE:
                        int dx = (int) (e.getRawX() - touchX);
                        int dy = (int) (e.getRawY() - touchY);
                        if (Math.abs(dx) > 12 || Math.abs(dy) > 12) {
                            moved = true;
                            mainHandler.removeCallbacks(longPressTask);
                        }
                        lp.x = initX + dx;
                        lp.y = initY + dy;
                        windowManager.updateViewLayout(orb, lp);
                        return true;
                    case MotionEvent.ACTION_UP:
                    case MotionEvent.ACTION_CANCEL:
                        mainHandler.removeCallbacks(longPressTask);
                        if (!moved && !longTriggered) {
                            long now = System.currentTimeMillis();
                            if (now - lastTapTime < 280) {
                                mainHandler.removeCallbacks(singleTapTask);
                                lastTapTime = 0;
                                String dtAct = PapyJarvisPrefs.getOrbDoubleTapAction(PapyJarvisService.this);
                                if (PapyJarvisPrefs.DOUBLE_TAP_TORCH.equals(dtAct)) {
                                    torchOn = !torchOn;
                                    RootShell.setTorch(PapyJarvisService.this, torchOn);
                                    showStatusPill(torchOn ? "TORCH ON" : "TORCH OFF", "#00F0FF", 1800);
                                } else if (PapyJarvisPrefs.DOUBLE_TAP_HUD.equals(dtAct)) {
                                    Intent launch = new Intent(PapyJarvisService.this, MainActivity.class);
                                    launch.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_SINGLE_TOP);
                                    startActivity(launch);
                                } else {
                                    showQuickCommandBox();
                                }
                            } else {
                                lastTapTime = now;
                                mainHandler.postDelayed(singleTapTask, 290);
                            }
                        }
                        return true;
                }
                return false;
            }
        });

        try {
            windowManager.addView(orb, lp);
            orbView = orb;
        } catch (Throwable ignored) {}
    }

    private int dp(int v) {
        return (int) (v * getResources().getDisplayMetrics().density);
    }

    private void createNotificationChannel() {
        NotificationChannel ch = new NotificationChannel(CHANNEL_ID, "PapyJARVIS-Al-Android Core", NotificationManager.IMPORTANCE_LOW);
        NotificationManager nm = (NotificationManager) getSystemService(NOTIFICATION_SERVICE);
        if (nm != null) nm.createNotificationChannel(ch);
    }

    private Notification buildNotification(String text) {
        Intent i = new Intent(this, MainActivity.class);
        PendingIntent pi = PendingIntent.getActivity(this, 0, i, PendingIntent.FLAG_IMMUTABLE);
        return new Notification.Builder(this, CHANNEL_ID)
            .setContentTitle("PapyJARVIS-Al-Android // ROOT AI")
            .setContentText(text)
            .setSmallIcon(android.R.drawable.ic_btn_speak_now)
            .setContentIntent(pi)
            .setOngoing(true)
            .build();
    }

    private void syncAndroDiveMcp() {
        if (PapyJarvisPrefs.isAndroDiveMcpEnabled(this)) {
            AndroDiveMcpServer.start(this);
        } else {
            AndroDiveMcpServer.stop();
        }
    }

    private void showAndroDiveConfirmOverlay(String title, String detail, AtomicBoolean decision, CountDownLatch latch) {
        if (windowManager == null || !android.provider.Settings.canDrawOverlays(this)) {
            decision.set(false);
            latch.countDown();
            return;
        }
        LinearLayout card = new LinearLayout(this);
        card.setOrientation(LinearLayout.VERTICAL);
        card.setPadding(dp(18), dp(16), dp(18), dp(16));
        GradientDrawable bg = new GradientDrawable();
        bg.setColor(Color.parseColor("#F50A1224"));
        bg.setStroke(dp(2), Color.parseColor("#F59E0B"));
        bg.setCornerRadius(dp(18));
        card.setBackground(bg);

        TextView tTv = new TextView(this);
        tTv.setText("⚠ ANDRODIVE SAFETY GATE // " + title);
        tTv.setTextColor(Color.parseColor("#F59E0B"));
        tTv.setTextSize(13f);
        tTv.setTypeface(Typeface.MONOSPACE, Typeface.BOLD);
        card.addView(tTv);

        TextView dTv = new TextView(this);
        dTv.setText(detail);
        dTv.setTextColor(Color.parseColor("#E6F7FF"));
        dTv.setTextSize(13f);
        dTv.setPadding(0, dp(10), 0, dp(14));
        card.addView(dTv);

        LinearLayout row = new LinearLayout(this);
        row.setOrientation(LinearLayout.HORIZONTAL);
        Button cancelBtn = makeBoxBtn("CANCEL", "#220A14", "#FF3366", "#FF3366");
        Button confirmBtn = makeBoxBtn("CONFIRM", "#00E5FF", "#00E5FF", "#060A17");
        LinearLayout.LayoutParams bLp = new LinearLayout.LayoutParams(0, dp(40), 1f);
        bLp.rightMargin = dp(8);
        row.addView(cancelBtn, bLp);
        row.addView(confirmBtn, new LinearLayout.LayoutParams(0, dp(40), 1f));
        card.addView(row);

        WindowManager.LayoutParams lp = new WindowManager.LayoutParams(
            dp(300),
            WindowManager.LayoutParams.WRAP_CONTENT,
            WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY,
            WindowManager.LayoutParams.FLAG_NOT_TOUCH_MODAL,
            PixelFormat.TRANSLUCENT
        );
        lp.gravity = Gravity.CENTER;

        cancelBtn.setOnClickListener(v -> {
            decision.set(false);
            try { windowManager.removeView(card); } catch (Throwable ignored) {}
            latch.countDown();
        });
        confirmBtn.setOnClickListener(v -> {
            decision.set(true);
            try { windowManager.removeView(card); } catch (Throwable ignored) {}
            latch.countDown();
        });

        try {
            windowManager.addView(card, lp);
        } catch (Throwable t) {
            decision.set(false);
            latch.countDown();
        }
    }

    @Override
    public void onDestroy() {
        if (shakeDetector != null) { shakeDetector.stop(); shakeDetector = null; }
        stopWakeLoop();
        updateWakeLock(false);
        updateFloatingOrb(false);
        AndroDiveMcpServer.stop();
        AndroDiveEngine.closePersistent();
        if (tts != null) tts.shutdown();
        super.onDestroy();
    }

    @Override
    public IBinder onBind(Intent intent) {
        return null;
    }
}

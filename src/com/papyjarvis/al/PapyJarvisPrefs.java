package com.papyjarvis.al;

import android.content.Context;
import android.content.SharedPreferences;

public final class PapyJarvisPrefs {
    private static final String PREF_NAME = "papyjarvis_config";

    public static final String WAKE_OFF = "OFF";
    public static final String WAKE_SCREEN_ON = "SCREEN_ON";
    public static final String WAKE_ALWAYS_ON = "ALWAYS_ON";

    public static final String DOUBLE_TAP_QUICK_BOX = "QUICK_BOX";
    public static final String DOUBLE_TAP_TORCH = "TORCH";
    public static final String DOUBLE_TAP_HUD = "HUD";

    public static final String VOICE_ENGINE_UNLIMITED = "UNLIMITED";
    public static final String VOICE_ENGINE_CLOUD = "CLOUD";
    public static final String VOICE_ENGINE_LOCAL = "LOCAL";

    public static final String EXEC_MODE_AUTO = "AUTO";
    public static final String EXEC_MODE_ROOT = "ROOT";
    public static final String EXEC_MODE_ADB = "ADB";

    public static final String THEME_GLASS = "GLASS";
    public static final String THEME_SOLID = "SOLID";

    public static final String WAKE_ENGINE_SPEECH = "SPEECH";
    public static final String WAKE_ENGINE_FAST = "FAST";
    public static final String WAKE_ENGINE_OFFLINE = "OFFLINE";
    public static final String WAKE_ENGINE_CUSTOM = "CUSTOM";

    public static final String AI_FREE = "FREE";
    public static final String AI_KILO_FREE = "KILO_FREE";
    public static final String AI_GEMINI = "GEMINI";
    public static final String AI_OPENAI = "OPENAI";
    public static final String AI_CLAUDE = "CLAUDE";
    public static final String AI_GROK = "GROK";
    public static final String AI_DEEPSEEK = "DEEPSEEK";
    public static final String AI_QWEN = "QWEN";
    public static final String AI_GROQ = "GROQ";
    public static final String AI_OPENROUTER = "OPENROUTER";
    public static final String AI_CUSTOM = "CUSTOM";

    private static SharedPreferences prefs(Context ctx) {
        return ctx.getApplicationContext().getSharedPreferences(PREF_NAME, Context.MODE_PRIVATE);
    }

    public static String getApiKey(Context ctx) {
        return prefs(ctx).getString("api_key", "").trim();
    }

    public static void setApiKey(Context ctx, String key) {
        prefs(ctx).edit().putString("api_key", key == null ? "" : key.trim()).apply();
    }

    public static String getModel(Context ctx) {
        String m = prefs(ctx).getString("model", "gemini-3.5-flash-lite");
        if (m == null || m.trim().isEmpty() || "gemini-2.5-flash".equals(m.trim())) {
            return "gemini-3.5-flash-lite";
        }
        return m.trim();
    }

    public static void setModel(Context ctx, String model) {
        prefs(ctx).edit().putString("model", model == null || model.isEmpty() ? "gemini-3.5-flash-lite" : model.trim()).apply();
    }

    public static String getTtsVoice(Context ctx) {
        return prefs(ctx).getString("tts_voice", "Charon");
    }

    public static String getVoiceEngine(Context ctx) {
        return prefs(ctx).getString("voice_engine", VOICE_ENGINE_UNLIMITED);
    }

    public static void setVoiceEngine(Context ctx, String eng) {
        prefs(ctx).edit().putString("voice_engine", eng).apply();
    }

    public static float getFreeTtsPitch(Context ctx) {
        return prefs(ctx).getFloat("free_tts_pitch", 0.78f);
    }

    public static void setFreeTtsPitch(Context ctx, float pitch) {
        prefs(ctx).edit().putFloat("free_tts_pitch", pitch).apply();
    }

    public static String getLocalEnVoice(Context ctx) {
        return prefs(ctx).getString("local_en_voice", "");
    }

    public static void setLocalEnVoice(Context ctx, String name) {
        prefs(ctx).edit().putString("local_en_voice", name == null ? "" : name).apply();
    }

    public static String getLocalBnVoice(Context ctx) {
        return prefs(ctx).getString("local_bn_voice", "");
    }

    public static void setLocalBnVoice(Context ctx, String name) {
        prefs(ctx).edit().putString("local_bn_voice", name == null ? "" : name).apply();
    }

    public static void setTtsVoice(Context ctx, String voice) {
        prefs(ctx).edit().putString("tts_voice", voice == null || voice.isEmpty() ? "Charon" : voice.trim()).apply();
    }

    public static String getVoiceLang(Context ctx) {
        return prefs(ctx).getString("voice_lang", "auto");
    }

    public static void setVoiceLang(Context ctx, String lang) {
        prefs(ctx).edit().putString("voice_lang", lang == null || lang.isEmpty() ? "auto" : lang).apply();
    }

    public static String getUiLang(Context ctx) {
        return prefs(ctx).getString("ui_lang", "en");
    }

    public static void setUiLang(Context ctx, String lang) {
        String v = lang == null ? "" : lang.trim();
        if (v.isEmpty()) v = "en";
        prefs(ctx).edit().putString("ui_lang", v).apply();
    }

    public static String parseLanguageCommand(String cmd) {
        if (cmd == null) return null;
        java.util.regex.Matcher m = java.util.regex.Pattern.compile(
            "(?i)\\b(?:switch|set|change|use)\\s+(?:the\\s+)?language\\s*(?:to|in)?\\s*[:\\s]*([a-zA-Z-]+)")
            .matcher(cmd.trim());
        if (m.find()) return m.group(1).toLowerCase(java.util.Locale.ROOT);
        return null;
    }

    public static String getCallName(Context ctx) {
        String n = prefs(ctx).getString("call_name", "Sir").trim();
        return n.isEmpty() ? "Sir" : n;
    }

    public static void setCallName(Context ctx, String name) {
        String n = (name == null || name.trim().isEmpty()) ? "Sir" : name.trim();
        prefs(ctx).edit().putString("call_name", n).apply();
    }

    public static String getOrbDoubleTapAction(Context ctx) {
        return prefs(ctx).getString("orb_double_tap", DOUBLE_TAP_QUICK_BOX);
    }

    public static void setOrbDoubleTapAction(Context ctx, String act) {
        prefs(ctx).edit().putString("orb_double_tap", act).apply();
    }

    public static String getWakeMode(Context ctx) {
        return prefs(ctx).getString("wake_mode", WAKE_SCREEN_ON);
    }

    public static void setWakeMode(Context ctx, String mode) {
        prefs(ctx).edit().putString("wake_mode", mode).apply();
    }

    public static String getWakeWord(Context ctx) {
        return prefs(ctx).getString("wake_word", "hey papy");
    }

    public static void setWakeWord(Context ctx, String word) {
        String v = word == null ? "" : word.trim();
        if (v.isEmpty()) v = "papyjarvis";
        prefs(ctx).edit().putString("wake_word", v).apply();
    }

    public static boolean isVoiceReplyEnabled(Context ctx) {
        return prefs(ctx).getBoolean("voice_reply", true);
    }

    public static void setVoiceReplyEnabled(Context ctx, boolean enabled) {
        prefs(ctx).edit().putBoolean("voice_reply", enabled).apply();
    }

    public static boolean isSafetyShieldEnabled(Context ctx) {
        return prefs(ctx).getBoolean("safety_shield", true);
    }

    public static void setSafetyShieldEnabled(Context ctx, boolean enabled) {
        prefs(ctx).edit().putBoolean("safety_shield", enabled).apply();
    }

    public static boolean isOrbEnabled(Context ctx) {
        return prefs(ctx).getBoolean("orb_enabled", false);
    }

    public static void setOrbEnabled(Context ctx, boolean enabled) {
        prefs(ctx).edit().putBoolean("orb_enabled", enabled).apply();
    }

    public static String getAppearanceTheme(Context ctx) {
        return prefs(ctx).getString("appearance_theme", THEME_GLASS);
    }

    public static void setAppearanceTheme(Context ctx, String theme) {
        String v = THEME_SOLID.equals(theme) ? THEME_SOLID : THEME_GLASS;
        prefs(ctx).edit().putString("appearance_theme", v).apply();
    }
    public static String getWakeEngine(Context ctx) {
        return prefs(ctx).getString("wake_engine", WAKE_ENGINE_FAST);
    }
    public static void setWakeEngine(Context ctx, String v) {
        prefs(ctx).edit().putString("wake_engine", v == null ? WAKE_ENGINE_FAST : v).apply();
    }

    public static boolean isWakeHapticEnabled(Context ctx) { return prefs(ctx).getBoolean("wake_haptic", true); }
    public static void setWakeHapticEnabled(Context ctx, boolean v) { prefs(ctx).edit().putBoolean("wake_haptic", v).apply(); }

    public static boolean isWakeBeepEnabled(Context ctx) { return prefs(ctx).getBoolean("wake_beep", true); }
    public static void setWakeBeepEnabled(Context ctx, boolean v) { prefs(ctx).edit().putBoolean("wake_beep", v).apply(); }

    public static String getQuickActions(Context ctx) {
        return prefs(ctx).getString("quick_actions", "BRIEF|NEWS|WEATHER|MEM|BOOST|STATUS|WIFI ON|WIFI OFF");
    }
    public static void setQuickActions(Context ctx, String v) {
        prefs(ctx).edit().putString("quick_actions", v == null || v.trim().isEmpty() ? "BRIEF|NEWS|WEATHER|MEM|BOOST|STATUS|WIFI ON|WIFI OFF" : v.trim()).apply();
    }

    public static String getRoutineMorning(Context ctx) {
        return prefs(ctx).getString("routine_morning", "Good morning briefing");
    }
    public static void setRoutineMorning(Context ctx, String v) { prefs(ctx).edit().putString("routine_morning", v==null?"":v.trim()).apply(); }

    public static String getRoutineNight(Context ctx) {
        return prefs(ctx).getString("routine_night", "battery status");
    }
    public static void setRoutineNight(Context ctx, String v) { prefs(ctx).edit().putString("routine_night", v==null?"":v.trim()).apply(); }

    public static String getRoutineWifi(Context ctx) {
        return prefs(ctx).getString("routine_wifi", "");
    }
    public static void setRoutineWifi(Context ctx, String v) { prefs(ctx).edit().putString("routine_wifi", v==null?"":v.trim()).apply(); }


    public static String getPendingCameraMode(Context ctx) { return prefs(ctx).getString("pending_camera_mode", "vision"); }
    public static void setPendingCameraMode(Context ctx, String v) { prefs(ctx).edit().putString("pending_camera_mode", v == null ? "vision" : v).apply(); }
    public static String getActionLog(Context ctx) {
        return prefs(ctx).getString("action_log", "");
    }
    public static void appendActionLog(Context ctx, String line) {
        try {
            android.content.SharedPreferences pm = ctx.getSharedPreferences("papy_privacy_mode", Context.MODE_PRIVATE);
            if (pm.getBoolean("enabled", false)) return;
        } catch (Throwable ignored) {}
        String old = getActionLog(ctx);
        String ts = new java.text.SimpleDateFormat("MM-dd HH:mm:ss", java.util.Locale.US).format(new java.util.Date());
        String next = "["+ts+"] " + line + "\n" + old;
        if (next.length() > 8000) next = next.substring(0, 8000);
        prefs(ctx).edit().putString("action_log", next).apply();
    }
    public static void clearActionLog(Context ctx) { prefs(ctx).edit().putString("action_log","").apply(); }


    public static String getUnlockPin(Context ctx) {
        return prefs(ctx).getString("unlock_pin", "");
    }

    public static void setUnlockPin(Context ctx, String pin) {
        prefs(ctx).edit().putString("unlock_pin", pin == null ? "" : pin.trim()).apply();
    }

    public static String getUnlockPassphrase(Context ctx) {
        return prefs(ctx).getString("unlock_passphrase", "unlock my phone");
    }

    public static void setUnlockPassphrase(Context ctx, String phrase) {
        String val = (phrase == null || phrase.trim().isEmpty()) ? "unlock my phone" : phrase.trim().toLowerCase();
        prefs(ctx).edit().putString("unlock_passphrase", val).apply();
    }

    public static String getExecMode(Context ctx) {
        return prefs(ctx).getString("exec_mode", EXEC_MODE_AUTO);
    }

    public static void setExecMode(Context ctx, String mode) {
        if (mode == null) mode = EXEC_MODE_AUTO;
        prefs(ctx).edit().putString("exec_mode", mode).apply();
    }

    public static int getAdbPort(Context ctx) {
        return prefs(ctx).getInt("adb_port", 5555);
    }

    public static void setAdbPort(Context ctx, int port) {
        if (port <= 0 || port > 65535) port = 5555;
        prefs(ctx).edit().putInt("adb_port", port).apply();
    }

    public static int getAdbPairPort(Context ctx) {
        return prefs(ctx).getInt("adb_pair_port", 0);
    }

    public static void setAdbPairPort(Context ctx, int port) {
        if (port < 0 || port > 65535) port = 0;
        prefs(ctx).edit().putInt("adb_pair_port", port).apply();
    }

    public static String getAdbPairCode(Context ctx) {
        return prefs(ctx).getString("adb_pair_code", "");
    }

    public static void setAdbPairCode(Context ctx, String code) {
        prefs(ctx).edit().putString("adb_pair_code", code == null ? "" : code.trim()).apply();
    }

    public static boolean isAdbAutoConnect(Context ctx) {
        return prefs(ctx).getBoolean("adb_auto_connect", true);
    }

    public static void setAdbAutoConnect(Context ctx, boolean v) {
        prefs(ctx).edit().putBoolean("adb_auto_connect", v).apply();
    }

    public static String getAiProvider(Context ctx) {
        String p = prefs(ctx).getString("ai_provider", null);
        if (p == null) return AI_FREE;
        if (isNoKeyProvider(p)) return p;
        // Permanent free AI: if the stored provider has no API key, fall back to FREE.
        String key = AI_GEMINI.equals(p) ? getApiKey(ctx) : prefs(ctx).getString("api_key_" + p, "");
        if (key == null || key.isEmpty()) return AI_FREE;
        return p;
    }

    public static void setAiProvider(Context ctx, String provider) {
        prefs(ctx).edit().putString("ai_provider", provider == null ? AI_FREE : provider).apply();
    }

    public static boolean isNoKeyProvider(String provider) {
        return AI_FREE.equals(provider) || AI_KILO_FREE.equals(provider);
    }

    public static String getDefaultModelForProvider(String provider) {
        if (AI_FREE.equals(provider)) return "ovh-reasoning";
        if (AI_KILO_FREE.equals(provider)) return "kilo-auto/free";
        if (AI_GEMINI.equals(provider)) return "gemini-3.5-flash-lite";
        if (AI_OPENAI.equals(provider)) return "gpt-4o-mini";
        if (AI_CLAUDE.equals(provider)) return "claude-3-7-sonnet-latest";
        if (AI_GROK.equals(provider)) return "grok-3-mini";
        if (AI_DEEPSEEK.equals(provider)) return "deepseek-chat";
        if (AI_QWEN.equals(provider)) return "qwen-plus";
        if (AI_GROQ.equals(provider)) return "llama-3.3-70b-versatile";
        if (AI_OPENROUTER.equals(provider)) return "deepseek/deepseek-chat-v3-0324:free";
        if (AI_CUSTOM.equals(provider)) return "llama3.2";
        return "openai";
    }

    public static String getProviderApiKey(Context ctx, String provider) {
        if (AI_GEMINI.equals(provider)) return getApiKey(ctx);
        if (isNoKeyProvider(provider)) return "";
        return prefs(ctx).getString("api_key_" + provider, "");
    }

    public static void setProviderApiKey(Context ctx, String provider, String key) {
        if (AI_GEMINI.equals(provider)) {
            setApiKey(ctx, key);
            return;
        }
        prefs(ctx).edit().putString("api_key_" + provider, key == null ? "" : key.trim()).apply();
    }

    public static String getProviderModel(Context ctx, String provider) {
        if (AI_GEMINI.equals(provider)) return getModel(ctx);
        String m = prefs(ctx).getString("model_" + provider, "");
        if (m.isEmpty()) m = getDefaultModelForProvider(provider);
        // Pollinations model aliases can be unstable; normalize to a working one.
        if (AI_FREE.equals(provider)) {
            String ml = m.trim().toLowerCase(java.util.Locale.ROOT);
            if (ml.equals("openai") || ml.equals("openai-fast") || ml.equals("gpt-oss-20b") || ml.equals("gpt-oss")) {
                m = "ovh-reasoning";
            }
        }
        return m;
    }

    public static void setProviderModel(Context ctx, String provider, String model) {
        if (AI_GEMINI.equals(provider)) {
            setModel(ctx, model);
            return;
        }
        String val = (model == null || model.trim().isEmpty()) ? getDefaultModelForProvider(provider) : model.trim();
        prefs(ctx).edit().putString("model_" + provider, val).apply();
    }

    public static String getCustomBaseUrl(Context ctx) {
        return prefs(ctx).getString("custom_base_url", "http://127.0.0.1:11434/v1/chat/completions");
    }

    public static void setCustomBaseUrl(Context ctx, String url) {
        prefs(ctx).edit().putString("custom_base_url", url == null ? "" : url.trim()).apply();
    }

    public static boolean isAutoFallbackFree(Context ctx) {
        // Permanent: the free unlimited AI is always available as a fallback.
        return true;
    }

    public static void setAutoFallbackFree(Context ctx, boolean enabled) {
        // no-op: auto-fallback to the free AI is always on.
    }

    public static String getProviderLabel(String provider) {
        if (AI_GEMINI.equals(provider)) return "GEMINI";
        if (AI_OPENAI.equals(provider)) return "CHATGPT";
        if (AI_CLAUDE.equals(provider)) return "CLAUDE";
        if (AI_GROK.equals(provider)) return "GROK";
        if (AI_DEEPSEEK.equals(provider)) return "DEEPSEEK";
        if (AI_QWEN.equals(provider)) return "QWEN";
        if (AI_GROQ.equals(provider)) return "GROQ";
        if (AI_OPENROUTER.equals(provider)) return "OPENROUTER";
        if (AI_KILO_FREE.equals(provider)) return "KILO AUTO FREE";
        if (AI_CUSTOM.equals(provider)) return "CUSTOM AI";
        return "FREE AI";
    }

    public static boolean isAndroDiveVisionEnabled(Context ctx) {
        return prefs(ctx).getBoolean("androdive_vision", true);
    }

    public static void setAndroDiveVisionEnabled(Context ctx, boolean enabled) {
        prefs(ctx).edit().putBoolean("androdive_vision", enabled).apply();
    }

    public static boolean isAndroDiveConfirmGate(Context ctx) {
        return prefs(ctx).getBoolean("androdive_confirm_gate", true);
    }

    public static void setAndroDiveConfirmGate(Context ctx, boolean enabled) {
        prefs(ctx).edit().putBoolean("androdive_confirm_gate", enabled).apply();
    }

    public static boolean isAndroDiveHudExclude(Context ctx) {
        return prefs(ctx).getBoolean("androdive_hud_exclude", true);
    }

    public static void setAndroDiveHudExclude(Context ctx, boolean enabled) {
        prefs(ctx).edit().putBoolean("androdive_hud_exclude", enabled).apply();
    }

    public static boolean isAndroDiveMcpEnabled(Context ctx) {
        return prefs(ctx).getBoolean("androdive_mcp", false);
    }

    public static void setAndroDiveMcpEnabled(Context ctx, boolean enabled) {
        prefs(ctx).edit().putBoolean("androdive_mcp", enabled).apply();
    }

    // Last reversible action for "undo"
    public static String getLastReversibleAction(Context ctx) { return prefs(ctx).getString("last_reversible_action", ""); }
    public static void setLastReversibleAction(Context ctx, String v) { prefs(ctx).edit().putString("last_reversible_action", v == null ? "" : v).apply(); }

    // Triggers
    public static boolean isWifiRoutineEnabled(Context ctx) { return prefs(ctx).getBoolean("wifi_routine_enabled", false); }
    public static void setWifiRoutineEnabled(Context ctx, boolean v) { prefs(ctx).edit().putBoolean("wifi_routine_enabled", v).apply(); }
    public static boolean isBtRoutineEnabled(Context ctx) { return prefs(ctx).getBoolean("bt_routine_enabled", false); }
    public static void setBtRoutineEnabled(Context ctx, boolean v) { prefs(ctx).edit().putBoolean("bt_routine_enabled", v).apply(); }
    public static String getRoutineBt(Context ctx) { return prefs(ctx).getString("routine_bt", ""); }
    public static void setRoutineBt(Context ctx, String v) { prefs(ctx).edit().putString("routine_bt", v == null ? "" : v.trim()).apply(); }

    // Battery-aware wake
    public static boolean isBatteryAwareWake(Context ctx) { return prefs(ctx).getBoolean("battery_aware_wake", true); }
    public static void setBatteryAwareWake(Context ctx, boolean v) { prefs(ctx).edit().putBoolean("battery_aware_wake", v).apply(); }
    public static int getBatteryWakeThreshold(Context ctx) { return prefs(ctx).getInt("battery_wake_threshold", 20); }
    public static void setBatteryWakeThreshold(Context ctx, int v) { prefs(ctx).edit().putInt("battery_wake_threshold", Math.max(5, Math.min(90, v))).apply(); }

    // Offline TTS preference
    public static boolean isOfflineTtsPreferred(Context ctx) { return prefs(ctx).getBoolean("offline_tts", false); }
    public static void setOfflineTtsPreferred(Context ctx, boolean v) { prefs(ctx).edit().putBoolean("offline_tts", v).apply(); }

    // Headset button
    public static boolean isHeadsetTriggerEnabled(Context ctx) { return prefs(ctx).getBoolean("headset_trigger", false); }
    public static void setHeadsetTriggerEnabled(Context ctx, boolean v) { prefs(ctx).edit().putBoolean("headset_trigger", v).apply(); }

    // Secure confirm gate
    public static boolean isSecureConfirmEnabled(Context ctx) { return prefs(ctx).getBoolean("secure_confirm", false); }
    public static void setSecureConfirmEnabled(Context ctx, boolean v) { prefs(ctx).edit().putBoolean("secure_confirm", v).apply(); }
}

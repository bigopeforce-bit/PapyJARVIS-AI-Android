package com.papyjarvis.al;

import android.content.Context;

import java.util.Locale;

public final class VoiceSettingsParser {

    private VoiceSettingsParser() {}

    /**
     * Handles voice/text settings commands. Returns a human-readable result string
     * when the command was recognized, or null if it is not a settings command.
     */
    public static String handleCommand(Context ctx, String cmd) {
        if (ctx == null || cmd == null) return null;
        String raw = cmd.trim();
        if (raw.isEmpty()) return null;
        String c = raw.toLowerCase(Locale.ROOT).trim();

        try {
            // Wake word: "change wake word to <phrase>" or "wake word <phrase>"
            String wake = extractWakeWord(raw, c);
            if (wake != null) {
                if (wake.isEmpty()) return "Tell me the wake word, Sir. Example: change wake word to hey papy.";
                PapyJarvisPrefs.setWakeWord(ctx, wake);
                return "Wake word set to \"" + PapyJarvisPrefs.getWakeWord(ctx) + "\", Sir.";
            }

            // Theme
            if (containsAny(c, "switch to solid theme", "solid theme", "use solid theme", "set theme to solid")) {
                PapyJarvisPrefs.setAppearanceTheme(ctx, PapyJarvisPrefs.THEME_SOLID);
                return "Theme switched to solid, Sir.";
            }
            if (containsAny(c, "switch to glass theme", "glass theme", "use glass theme", "set theme to glass")) {
                PapyJarvisPrefs.setAppearanceTheme(ctx, PapyJarvisPrefs.THEME_GLASS);
                return "Theme switched to glass, Sir.";
            }

            // Language: "set language to <lang>"
            String lang = extractLanguage(raw, c);
            if (lang != null) {
                if (lang.isEmpty()) return "Which language, Sir? I can set English, Bengali, Banglish, or Yoruba.";
                String code = mapLanguageCode(lang);
                String label = mapLanguageLabel(lang);
                try { PapyJarvisPrefs.setVoiceLang(ctx, code); } catch (Throwable ignored) {}
                try { PapyJarvisPrefs.setUiLang(ctx, mapUiLangCode(lang)); } catch (Throwable ignored) {}
                return "Language set to " + label + ", Sir.";
            }

            // Voice replies
            if (matchesVoiceReplies(c, true)) {
                PapyJarvisPrefs.setVoiceReplyEnabled(ctx, true);
                return "Voice replies enabled, Sir.";
            }
            if (matchesVoiceReplies(c, false)) {
                PapyJarvisPrefs.setVoiceReplyEnabled(ctx, false);
                return "Voice replies disabled, Sir.";
            }

            // Wake enable/disable
            if (matchesWakeToggle(c, true)) {
                PapyJarvisPrefs.setWakeMode(ctx, PapyJarvisPrefs.WAKE_ALWAYS_ON);
                return "Wake word enabled, Sir.";
            }
            if (matchesWakeToggle(c, false)) {
                PapyJarvisPrefs.setWakeMode(ctx, PapyJarvisPrefs.WAKE_OFF);
                return "Wake word disabled, Sir.";
            }

            // AI provider
            String provider = extractProvider(raw, c);
            if (provider != null) {
                if (provider.isEmpty()) return "Which AI provider, Sir? Options include free, Kilo, Gemini, or OpenRouter.";
                String normalized = normalizeProvider(provider);
                if (normalized == null) {
                    return "I don't recognize that AI provider, Sir. Try free, Kilo, Gemini, or OpenRouter.";
                }
                PapyJarvisPrefs.setAiProvider(ctx, normalized);
                return "AI provider set to " + providerLabel(normalized) + ", Sir.";
            }

            // Settings summary request
            if (c.equals("current settings") || c.equals("show settings") || c.equals("settings summary")
                    || c.equals("what are my settings") || c.equals("read settings")) {
                return currentSettingsSummary(ctx);
            }

            return null;
        } catch (Throwable t) {
            return null;
        }
    }

    public static String currentSettingsSummary(Context ctx) {
        if (ctx == null) return "Settings unavailable.";
        try {
            String wakeWord = safe(PapyJarvisPrefs.getWakeWord(ctx), "hey papy");
            String theme = PapyJarvisPrefs.THEME_SOLID.equals(PapyJarvisPrefs.getAppearanceTheme(ctx)) ? "Solid" : "Glass";
            String lang = safe(PapyJarvisPrefs.getVoiceLang(ctx), "auto");
            String provider = providerLabel(safe(PapyJarvisPrefs.getAiProvider(ctx), PapyJarvisPrefs.AI_FREE));
            boolean voiceReply = PapyJarvisPrefs.isVoiceReplyEnabled(ctx);
            String wakeMode = safe(PapyJarvisPrefs.getWakeMode(ctx), PapyJarvisPrefs.WAKE_SCREEN_ON);
            String wakeStatus = PapyJarvisPrefs.WAKE_OFF.equals(wakeMode) ? "off" : "on";
            return "Current settings: wake word \"" + wakeWord + "\", theme " + theme
                    + ", language " + lang + ", AI provider " + provider
                    + ", voice replies " + (voiceReply ? "on" : "off")
                    + ", wake " + wakeStatus + ".";
        } catch (Throwable t) {
            return "Settings unavailable.";
        }
    }

    private static String extractWakeWord(String raw, String c) {
        String[] prefixes = {
                "change wake word to ",
                "set wake word to ",
                "set wakeword to ",
                "wake word to ",
                "wake word "
        };
        for (int i = 0; i < prefixes.length; i++) {
            String p = prefixes[i];
            int idx = c.indexOf(p);
            if (idx >= 0) {
                String value = raw.substring(idx + p.length()).trim();
                value = trimPunctuation(value);
                return value;
            }
        }
        return null;
    }

    private static String extractLanguage(String raw, String c) {
        String[] prefixes = {
                "set language to ",
                "change language to ",
                "switch language to ",
                "set the language to ",
                "change the language to ",
                "switch the language to "
        };
        for (int i = 0; i < prefixes.length; i++) {
            String p = prefixes[i];
            int idx = c.indexOf(p);
            if (idx >= 0) {
                String value = raw.substring(idx + p.length()).trim();
                value = trimPunctuation(value);
                return value;
            }
        }
        return null;
    }

    private static String extractProvider(String raw, String c) {
        String[] prefixes = {
                "set ai provider to ",
                "set provider to ",
                "change ai provider to ",
                "change provider to ",
                "switch ai provider to ",
                "switch provider to ",
                "use ai provider ",
                "use provider "
        };
        for (int i = 0; i < prefixes.length; i++) {
            String p = prefixes[i];
            int idx = c.indexOf(p);
            if (idx >= 0) {
                String value = raw.substring(idx + p.length()).trim();
                value = trimPunctuation(value);
                return value;
            }
        }
        return null;
    }

    private static boolean matchesVoiceReplies(String c, boolean enable) {
        if (enable) {
            return c.equals("voice replies on") || c.equals("turn voice replies on")
                    || c.equals("enable voice replies") || c.equals("voice reply on")
                    || c.equals("turn on voice replies");
        }
        return c.equals("voice replies off") || c.equals("turn voice replies off")
                || c.equals("disable voice replies") || c.equals("voice reply off")
                || c.equals("turn off voice replies");
    }

    private static boolean matchesWakeToggle(String c, boolean enable) {
        if (enable) {
            return c.equals("enable wake") || c.equals("wake on") || c.equals("turn wake on")
                    || c.equals("enable wake word") || c.equals("turn on wake word");
        }
        return c.equals("disable wake") || c.equals("wake off") || c.equals("turn wake off")
                || c.equals("disable wake word") || c.equals("turn off wake word");
    }

    private static String mapLanguageCode(String lang) {
        String l = lang.toLowerCase(Locale.ROOT).trim();
        if (l.equals("english") || l.equals("en")) return "en-US";
        if (l.equals("yoruba") || l.equals("yo")) return "yo-NG";
        if (l.equals("bengali") || l.equals("bn") || l.equals("bangla")) return "bn-BD";
        if (l.equals("banglish")) return "bn-BD";
        if (l.equals("hindi") || l.equals("hi")) return "hi-IN";
        if (l.equals("auto")) return "auto";
        return l;
    }

    private static String mapUiLangCode(String lang) {
        String l = lang.toLowerCase(Locale.ROOT).trim();
        if (l.equals("english") || l.equals("en")) return "en";
        if (l.equals("yoruba") || l.equals("yo")) return "yo";
        if (l.equals("bengali") || l.equals("bn") || l.equals("bangla") || l.equals("banglish")) return "bn";
        if (l.equals("hindi") || l.equals("hi")) return "hi";
        return "en";
    }

    private static String mapLanguageLabel(String lang) {
        String l = lang.toLowerCase(Locale.ROOT).trim();
        if (l.equals("english") || l.equals("en")) return "English";
        if (l.equals("yoruba") || l.equals("yo")) return "Yoruba";
        if (l.equals("bengali") || l.equals("bn") || l.equals("bangla")) return "Bengali";
        if (l.equals("banglish")) return "Banglish";
        if (l.equals("hindi") || l.equals("hi")) return "Hindi";
        if (l.isEmpty()) return "unknown";
        return lang.trim();
    }

    private static String normalizeProvider(String provider) {
        String p = provider.toLowerCase(Locale.ROOT).trim();
        if (p.isEmpty()) return null;
        if (p.equals("free") || p.equals("papy free") || p.equals("default")) return PapyJarvisPrefs.AI_FREE;
        if (p.equals("kilo") || p.equals("kilo free") || p.equals("kilocode") || p.equals("kilo_code")) return PapyJarvisPrefs.AI_KILO_FREE;
        if (p.equals("gemini") || p.equals("google") || p.equals("google gemini")) return PapyJarvisPrefs.AI_GEMINI;
        if (p.equals("openrouter") || p.equals("open router")) return PapyJarvisPrefs.AI_OPENROUTER;
        if (p.equals("openai") || p.equals("gpt")) return PapyJarvisPrefs.AI_OPENAI;
        if (p.equals("claude") || p.equals("anthropic")) return PapyJarvisPrefs.AI_CLAUDE;
        if (p.equals("grok")) return PapyJarvisPrefs.AI_GROK;
        if (p.equals("deepseek")) return PapyJarvisPrefs.AI_DEEPSEEK;
        if (p.equals("qwen")) return PapyJarvisPrefs.AI_QWEN;
        if (p.equals("groq")) return PapyJarvisPrefs.AI_GROQ;
        if (p.equals("custom")) return PapyJarvisPrefs.AI_CUSTOM;
        return null;
    }

    private static String providerLabel(String provider) {
        if (PapyJarvisPrefs.AI_FREE.equals(provider)) return "Free";
        if (PapyJarvisPrefs.AI_KILO_FREE.equals(provider)) return "Kilo Free";
        if (PapyJarvisPrefs.AI_GEMINI.equals(provider)) return "Gemini";
        if (PapyJarvisPrefs.AI_OPENROUTER.equals(provider)) return "OpenRouter";
        if (PapyJarvisPrefs.AI_OPENAI.equals(provider)) return "OpenAI";
        if (PapyJarvisPrefs.AI_CLAUDE.equals(provider)) return "Claude";
        if (PapyJarvisPrefs.AI_GROK.equals(provider)) return "Grok";
        if (PapyJarvisPrefs.AI_DEEPSEEK.equals(provider)) return "DeepSeek";
        if (PapyJarvisPrefs.AI_QWEN.equals(provider)) return "Qwen";
        if (PapyJarvisPrefs.AI_GROQ.equals(provider)) return "Groq";
        if (PapyJarvisPrefs.AI_CUSTOM.equals(provider)) return "Custom";
        return provider == null || provider.isEmpty() ? "Free" : provider;
    }

    private static boolean containsAny(String c, String... values) {
        if (c == null || values == null) return false;
        for (int i = 0; i < values.length; i++) {
            String v = values[i];
            if (v != null && c.equals(v)) return true;
        }
        return false;
    }

    private static String trimPunctuation(String s) {
        if (s == null) return "";
        String t = s.trim();
        while (t.length() > 0) {
            char ch = t.charAt(t.length() - 1);
            if (ch == '.' || ch == '!' || ch == '?' || ch == ',' || ch == ';' || ch == ':') {
                t = t.substring(0, t.length() - 1).trim();
            } else {
                break;
            }
        }
        // also strip leading quotes
        while (t.length() > 0) {
            char ch = t.charAt(0);
            if (ch == '"' || ch == '\'' || ch == '`') t = t.substring(1).trim();
            else break;
        }
        while (t.length() > 0) {
            char ch = t.charAt(t.length() - 1);
            if (ch == '"' || ch == '\'' || ch == '`') t = t.substring(0, t.length() - 1).trim();
            else break;
        }
        return t;
    }

    private static String safe(String v, String def) {
        return (v == null || v.trim().isEmpty()) ? def : v.trim();
    }
}

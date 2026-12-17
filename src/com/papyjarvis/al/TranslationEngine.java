package com.papyjarvis.al;

import android.content.Context;
import android.net.ConnectivityManager;
import android.net.NetworkInfo;

import org.json.JSONObject;

import java.io.BufferedReader;
import java.io.InputStreamReader;
import java.net.HttpURLConnection;
import java.net.URL;
import java.net.URLEncoder;
import java.nio.charset.StandardCharsets;
import java.util.HashMap;
import java.util.Locale;
import java.util.Map;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

public final class TranslationEngine {

    private static final int CONNECT_TIMEOUT_MS = 8000;
    private static final int READ_TIMEOUT_MS = 10000;
    private static final Map<String, String> PHRASEBOOK = new HashMap<>();

    static {
        // key format: lc(text) + "|" + from + "|" + to
        pb("hello", "en", "es", "hola");
        pb("hello", "en", "fr", "bonjour");
        pb("hello", "en", "hi", "namaste");
        pb("hello", "en", "yo", "bawo");
        pb("hello", "en", "bn", "nomoshkar");
        pb("hello", "en", "de", "hallo");
        pb("good morning", "en", "es", "buenos dias");
        pb("good morning", "en", "fr", "bonjour");
        pb("good morning", "en", "hi", "suprabhat");
        pb("good morning", "en", "yo", "e kaaro");
        pb("good morning", "en", "bn", "shuprobhat");
        pb("good morning", "en", "de", "guten morgen");
        pb("good night", "en", "es", "buenas noches");
        pb("good night", "en", "fr", "bonne nuit");
        pb("good night", "en", "hi", "shubh ratri");
        pb("good night", "en", "yo", "odaaro");
        pb("good night", "en", "bn", "shubho ratri");
        pb("good night", "en", "de", "gute nacht");
        pb("thank you", "en", "es", "gracias");
        pb("thank you", "en", "fr", "merci");
        pb("thank you", "en", "hi", "dhanyavaad");
        pb("thank you", "en", "yo", "e se");
        pb("thank you", "en", "bn", "dhonnobad");
        pb("thank you", "en", "de", "danke");
        pb("how are you", "en", "es", "como estas");
        pb("how are you", "en", "fr", "comment allez-vous");
        pb("how are you", "en", "hi", "aap kaise hain");
        pb("how are you", "en", "yo", "bawo ni");
        pb("how are you", "en", "bn", "kemon acho");
        pb("how are you", "en", "de", "wie geht es dir");
        pb("yes", "en", "es", "si");
        pb("yes", "en", "fr", "oui");
        pb("yes", "en", "hi", "haan");
        pb("yes", "en", "yo", "beeni");
        pb("yes", "en", "bn", "ha");
        pb("yes", "en", "de", "ja");
        pb("no", "en", "es", "no");
        pb("no", "en", "fr", "non");
        pb("no", "en", "hi", "nahin");
        pb("no", "en", "yo", "rara");
        pb("no", "en", "bn", "na");
        pb("no", "en", "de", "nein");
        pb("please", "en", "es", "por favor");
        pb("please", "en", "fr", "s'il vous plait");
        pb("please", "en", "hi", "kripya");
        pb("please", "en", "yo", "jowo");
        pb("please", "en", "bn", "doya kore");
        pb("please", "en", "de", "bitte");
        pb("goodbye", "en", "es", "adios");
        pb("goodbye", "en", "fr", "au revoir");
        pb("goodbye", "en", "hi", "alvida");
        pb("goodbye", "en", "yo", "odabo");
        pb("goodbye", "en", "bn", "biday");
        pb("goodbye", "en", "de", "auf wiedersehen");
        pb("i love you", "en", "es", "te quiero");
        pb("i love you", "en", "fr", "je t'aime");
        pb("i love you", "en", "hi", "main tumse pyar karta hoon");
        pb("i love you", "en", "yo", "mo nifẹ rẹ");
        pb("i love you", "en", "bn", "ami tomake bhalobashi");
        pb("i love you", "en", "de", "ich liebe dich");
        pb("help", "en", "es", "ayuda");
        pb("help", "en", "fr", "aidez-moi");
        pb("help", "en", "hi", "madad");
        pb("help", "en", "yo", "egbami");
        pb("help", "en", "bn", "shahajjo");
        pb("help", "en", "de", "hilfe");
    }

    private TranslationEngine() {}

    private static void pb(String text, String from, String to, String translated) {
        PHRASEBOOK.put(key(text, from, to), translated);
    }

    private static String key(String text, String from, String to) {
        return norm(text) + "|" + from + "|" + to;
    }

    private static String norm(String s) {
        return s == null ? "" : s.trim().toLowerCase(Locale.US).replaceAll("\\s+", " ");
    }

    public static String handleCommand(Context ctx, String cmd) {
        if (cmd == null) return null;
        String c = cmd.trim();
        if (c.isEmpty()) return null;
        String lc = c.toLowerCase(Locale.US);

        // "translate <text> to <language>"
        Matcher m1 = Pattern.compile("(?i)^translate\\s+(.+?)\\s+(?:to|into)\\s+([a-zA-Z ]+?)\\s*$").matcher(c);
        if (m1.find()) {
            return doTranslate(ctx, m1.group(1), "en", langToCode(m1.group(2)));
        }

        // "translate this to <lang>" (no text provided)
        Matcher m1b = Pattern.compile("(?i)^translate\\s+(?:this|that)\\s+(?:to|into)\\s+([a-zA-Z ]+?)\\s*$").matcher(c);
        if (m1b.find()) {
            return "What text should I translate to " + langToCode(m1b.group(1)) + "? Say: translate <text> to " + m1b.group(1).trim() + ".";
        }

        // "say <text> in <language>"
        Matcher m2 = Pattern.compile("(?i)^say\\s+(.+?)\\s+in\\s+([a-zA-Z ]+?)\\s*$").matcher(c);
        if (m2.find()) {
            return doTranslate(ctx, m2.group(1), "en", langToCode(m2.group(2)));
        }

        // "how do you say <text> in <language>"
        Matcher m3 = Pattern.compile("(?i)^(?:how\\s+do\\s+you\\s+say|how\\s+to\\s+say)\\s+(.+?)\\s+in\\s+([a-zA-Z ]+?)\\s*$").matcher(c);
        if (m3.find()) {
            return doTranslate(ctx, m3.group(1), "en", langToCode(m3.group(2)));
        }

        if (lc.startsWith("translate ")) return "Say: translate <text> to <language> (e.g. translate hello to Spanish).";
        return null;
    }

    private static String doTranslate(Context ctx, String text, String from, String to) {
        String t = cleanText(text);
        if (t.isEmpty()) return "Nothing to translate.";
        if (to == null || to.isEmpty()) return "I don't recognize that target language. Try English, Yoruba, Bengali, Spanish, French, Hindi, or German.";
        String result = translate(t, from, to);
        if (result == null || result.trim().isEmpty()) {
            return "Translation failed. Check your connection and try again.";
        }
        return result;
    }

    private static String cleanText(String s) {
        if (s == null) return "";
        String t = s.trim();
        if ((t.startsWith("\"") && t.endsWith("\"")) || (t.startsWith("'") && t.endsWith("'"))) {
            t = t.substring(1, t.length() - 1).trim();
        }
        return t;
    }

    public static String translate(String text, String from, String to) {
        try {
            String src = (from == null || from.trim().isEmpty()) ? "en" : langToCode(from);
            String dst = langToCode(to);
            if (dst == null || dst.isEmpty()) return "Unknown target language.";
            String t = cleanText(text);
            if (t.isEmpty()) return "Nothing to translate.";

            // Offline phrasebook first for exact phrases
            String pb = PHRASEBOOK.get(key(t, src, dst));
            if (pb != null) return pb + " (" + src + " -> " + dst + ", phrasebook)";

            // Network fallback: MyMemory
            String q = URLEncoder.encode(t, "UTF-8");
            String url = "https://api.mymemory.translated.net/get?q=" + q + "&langpair=" +
                    URLEncoder.encode(src, "UTF-8") + "%7C" + URLEncoder.encode(dst, "UTF-8");
            String raw = httpGet(url);
            if (raw == null || raw.trim().isEmpty()) return "Translation unavailable (network error).";
            JSONObject root = new JSONObject(raw);
            JSONObject rd = root.optJSONObject("responseData");
            String translated = rd != null ? rd.optString("translatedText", "") : "";
            if (translated == null || translated.trim().isEmpty()) {
                String respStatus = String.valueOf(root.opt("responseStatus"));
                if ("403".equals(respStatus)) return "Translation unavailable (rate limited). Try again shortly.";
                return "Translation unavailable.";
            }
            // MyMemory sometimes returns the query back on failure
            if (translated.equalsIgnoreCase(t) && !src.equalsIgnoreCase(dst)) {
                // still return it but mark as best-effort
                return translated + " (" + src + " -> " + dst + ")";
            }
            return translated + " (" + src + " -> " + dst + ")";
        } catch (Throwable t) {
            return "Translation error: " + safeMsg(t);
        }
    }

    public static boolean isOnlineAvailable(Context ctx) {
        try {
            if (ctx == null) return false;
            Object svc = ctx.getSystemService(Context.CONNECTIVITY_SERVICE);
            if (!(svc instanceof ConnectivityManager)) return false;
            ConnectivityManager cm = (ConnectivityManager) svc;
            NetworkInfo ni = cm.getActiveNetworkInfo();
            return ni != null && ni.isConnected();
        } catch (Throwable t) {
            return false;
        }
    }

    private static String langToCode(String name) {
        if (name == null) return "";
        String n = name.trim().toLowerCase(Locale.US);
        if (n.isEmpty()) return "";
        if (n.equals("en") || n.equals("english")) return "en";
        if (n.equals("yo") || n.equals("yoruba")) return "yo";
        if (n.equals("bn") || n.equals("bengali") || n.equals("bangla")) return "bn";
        if (n.equals("es") || n.equals("spanish")) return "es";
        if (n.equals("fr") || n.equals("french")) return "fr";
        if (n.equals("hi") || n.equals("hindi")) return "hi";
        if (n.equals("de") || n.equals("german")) return "de";
        // allow direct 2-letter code
        if (n.length() == 2) return n;
        return "";
    }

    private static String httpGet(String urlStr) {
        HttpURLConnection conn = null;
        BufferedReader br = null;
        try {
            URL url = new URL(urlStr);
            conn = (HttpURLConnection) url.openConnection();
            conn.setRequestMethod("GET");
            conn.setConnectTimeout(CONNECT_TIMEOUT_MS);
            conn.setReadTimeout(READ_TIMEOUT_MS);
            conn.setRequestProperty("User-Agent", "PapyJARVIS/1.0");
            conn.setRequestProperty("Accept", "application/json,text/plain,*/*");
            int code = conn.getResponseCode();
            java.io.InputStream is = (code >= 200 && code < 300) ? conn.getInputStream() : conn.getErrorStream();
            if (is == null) return null;
            br = new BufferedReader(new InputStreamReader(is, StandardCharsets.UTF_8));
            StringBuilder sb = new StringBuilder();
            String line;
            while ((line = br.readLine()) != null) {
                sb.append(line);
                if (sb.length() > 20000) break;
            }
            return sb.toString();
        } catch (Throwable t) {
            return null;
        } finally {
            try { if (br != null) br.close(); } catch (Throwable ignored) {}
            try { if (conn != null) conn.disconnect(); } catch (Throwable ignored) {}
        }
    }

    private static String safeMsg(Throwable t) {
        if (t == null) return "unknown error";
        String m = t.getMessage();
        return (m == null || m.trim().isEmpty()) ? t.getClass().getSimpleName() : m.trim();
    }
}

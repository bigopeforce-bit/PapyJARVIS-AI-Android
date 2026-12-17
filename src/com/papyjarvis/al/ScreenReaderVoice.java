package com.papyjarvis.al;

import android.content.Context;

import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

public final class ScreenReaderVoice {

    private ScreenReaderVoice() {}

    private static final Pattern TEXT_ATTR = Pattern.compile("text=\"([^\"]*)\"");
    private static final Pattern DESC_ATTR = Pattern.compile("desc=\"([^\"]*)\"");
    private static final Pattern TAG_PAT = Pattern.compile("<[^>]*>");
    private static final Pattern XML_ENTITY = Pattern.compile("&(amp|lt|gt|quot|apos|#\\d+);");

    public static String handleCommand(Context ctx, String cmd) {
        try {
            if (cmd == null) return null;
            String lc = cmd.trim().toLowerCase(Locale.ROOT)
                    .replace("?", "").replace("!", "").replace(".", "").trim();
            if (!lc.equals("read this screen") && !lc.equals("read screen")
                    && !lc.equals("read the screen") && !lc.equals("what's on screen")
                    && !lc.equals("whats on screen") && !lc.equals("what is on screen")
                    && !lc.equals("describe screen") && !lc.equals("describe the screen")) {
                return null;
            }

            String fg = ScreenVision.getForegroundApp();
            String appLabel = simplifyForegroundApp(fg);

            List<String> raw = ScreenVision.dumpUiElements();
            Set<String> seen = new LinkedHashSet<String>();
            List<String> texts = new ArrayList<String>();

            if (raw != null) {
                for (String line : raw) {
                    if (line == null) continue;
                    String clean = stripTags(line);
                    clean = decodeEntities(clean);
                    String candidate = extractSpokenValue(clean);
                    if (candidate.isEmpty()) continue;
                    candidate = collapse(candidate);
                    String key = candidate.toLowerCase(Locale.ROOT);
                    if (seen.add(key)) texts.add(candidate);
                    if (texts.size() >= 25) break;
                }
            }

            StringBuilder sb = new StringBuilder();
            if (!appLabel.isEmpty()) {
                sb.append("You are on ").append(appLabel).append(", Sir. ");
            }
            if (texts.isEmpty()) {
                sb.append("I can't read any text on this screen right now, Sir.");
                return sb.toString().trim();
            }

            sb.append("The screen shows: ");
            for (int i = 0; i < texts.size(); i++) {
                if (i > 0) {
                    if (i == texts.size() - 1) sb.append(", and ");
                    else sb.append(", ");
                }
                String t = texts.get(i);
                if (t.length() > 90) t = t.substring(0, 90) + "...";
                sb.append(t);
            }
            sb.append(".");
            return sb.toString();
        } catch (Throwable t) {
            try {
                return "Couldn't read the screen, Sir: " + safeMsg(t);
            } catch (Throwable ignored) {
                return "Couldn't read the screen, Sir.";
            }
        }
    }

    private static String extractSpokenValue(String line) {
        try {
            // dumpUiElements lines look like: "[x,y] TextView (CLICK) text=\"Hi\" desc=\"...\" id=..."
            String value = "";
            Matcher text = TEXT_ATTR.matcher(line);
            if (text.find()) value = text.group(1);
            if (value.trim().isEmpty()) {
                Matcher desc = DESC_ATTR.matcher(line);
                if (desc.find()) value = desc.group(1);
            }
            if (value.trim().isEmpty()) {
                // fallback: drop leading "[x,y] Class (TAG)" prefix and take remainder
                int idIdx = line.indexOf(" id=");
                String s = idIdx > 0 ? line.substring(0, idIdx) : line;
                s = s.replaceAll("^\\[[^\\]]*\\]\\s*", "");
                s = s.replaceAll("\\((INPUT|CLICK)\\)", "").trim();
                value = s;
            }
            return value == null ? "" : value.trim();
        } catch (Throwable t) {
            return "";
        }
    }

    private static String stripTags(String s) {
        if (s == null) return "";
        try {
            return TAG_PAT.matcher(s).replaceAll(" ").trim();
        } catch (Throwable t) {
            return s;
        }
    }

    private static String decodeEntities(String s) {
        try {
            String out = s.replace("&amp;", "&").replace("&lt;", "<").replace("&gt;", ">")
                    .replace("&quot;", "\"").replace("&apos;", "'");
            Matcher m = XML_ENTITY.matcher(out);
            StringBuilder sb = new StringBuilder();
            int last = 0;
            while (m.find()) {
                sb.append(out, last, m.start());
                String token = m.group(1);
                if (token.startsWith("#")) {
                    try {
                        int cp = Integer.parseInt(token.substring(1));
                        sb.append((char) cp);
                    } catch (Throwable ignored) {
                        sb.append(m.group(0));
                    }
                } else {
                    sb.append(m.group(0));
                }
                last = m.end();
            }
            sb.append(out, last, out.length());
            return sb.toString();
        } catch (Throwable t) {
            return s;
        }
    }

    private static String collapse(String s) {
        if (s == null) return "";
        return s.replaceAll("\\s+", " ").trim();
    }

    private static String simplifyForegroundApp(String fg) {
        try {
            if (fg == null || fg.trim().isEmpty()) return "";
            String s = fg.trim();
            // Common dumpsys shape: "... com.whatsapp/.MainActivity ..."
            Matcher slash = Pattern.compile("([\\w.]+)/[\\w.$]+").matcher(s);
            String pkg = null;
            if (slash.find()) pkg = slash.group(1);
            else {
                Matcher word = Pattern.compile("([a-zA-Z][\\w.]*\\.[\\w.]+)").matcher(s);
                if (word.find()) pkg = word.group(1);
            }
            if (pkg == null || pkg.isEmpty()) return "";
            int dot = pkg.lastIndexOf('.');
            String last = dot >= 0 && dot < pkg.length() - 1 ? pkg.substring(dot + 1) : pkg;
            return niceName(last);
        } catch (Throwable t) {
            return "";
        }
    }

    private static String niceName(String s) {
        if (s == null || s.isEmpty()) return "";
        // Split camelCase / known chunks for readability (e.g. "WhatsApp" -> "WhatsApp")
        return s.substring(0, 1).toUpperCase(Locale.ROOT)
                + (s.length() > 1 ? s.substring(1) : "");
    }

    private static String safeMsg(Throwable t) {
        if (t == null) return "unknown error";
        String m = t.getMessage();
        return (m == null || m.isEmpty()) ? t.getClass().getSimpleName() : m;
    }
}

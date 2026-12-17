package com.papyjarvis.al;

import android.content.Context;
import android.content.Intent;
import android.content.SharedPreferences;

import java.util.Locale;
import java.util.List;

/** Auto-read notifications and AI-drafted reply helper (confirm before send). */
public final class SmartNotify {
    private static final String PREF = "papy_smart_notify";

    private SmartNotify() {}

    public static String handleCommand(Context ctx, String cmd) {
        if (ctx == null || cmd == null) return null;
        String c = cmd.trim();
        String lc = c.toLowerCase(Locale.ROOT);
        try {
            SharedPreferences sp = ctx.getSharedPreferences(PREF, Context.MODE_PRIVATE);
            if (lc.equals("auto read notifications on") || lc.equals("read notifications aloud on")) {
                sp.edit().putBoolean("auto_read", true).apply();
                return "Auto-read notifications on, Sir. I'll speak incoming notifications.";
            }
            if (lc.equals("auto read notifications off") || lc.equals("read notifications aloud off")) {
                sp.edit().putBoolean("auto_read", false).apply();
                return "Auto-read notifications off, Sir.";
            }
            if (lc.equals("auto read notifications status")) {
                return "Auto-read notifications is " + (sp.getBoolean("auto_read", false) ? "on" : "off") + " (mode: " + sp.getString("auto_read_mode","driving_focus") + "), Sir.";
            }
            if (lc.equals("auto read notifications always") || lc.equals("auto read notifications always on")) {
                sp.edit().putBoolean("auto_read", true).putString("auto_read_mode","always").apply();
                return "Auto-read notifications on (always), Sir.";
            }
            if (lc.startsWith("mute notifications from ")) {
                String app = c.substring("mute notifications from ".length()).trim().toLowerCase(Locale.ROOT);
                if (app.isEmpty()) return "Which app, Sir?";
                sp.edit().putString("muted_" + app, "1").apply();
                return "Muted notification readouts from " + app + ", Sir.";
            }
            if (lc.startsWith("unmute notifications from ")) {
                String app = c.substring("unmute notifications from ".length()).trim().toLowerCase(Locale.ROOT);
                sp.edit().remove("muted_" + app).apply();
                return "Unmuted " + app + ", Sir.";
            }
            if (lc.startsWith("set mute word ")) {
                String w = c.substring("set mute word ".length()).trim().toLowerCase(Locale.ROOT);
                if (w.isEmpty()) return "Tell me the mute word, Sir.";
                sp.edit().putString("mute_word", w).apply();
                return "Mute word set to '" + w + "', Sir.";
            }
            if (lc.equals("clear mute word") || lc.equals("remove mute word")) {
                sp.edit().remove("mute_word").apply();
                return "Mute word cleared, Sir.";
            }
            if (lc.equals("show mute word")) {
                String w = sp.getString("mute_word", "");
                return w.isEmpty() ? "No mute word set, Sir." : "Mute word: " + w;
            }
            if (lc.startsWith("draft reply to ") || lc.equals("draft reply")) {
                String who = lc.startsWith("draft reply to ") ? c.substring("draft reply to ".length()).trim() : "";
                NotificationBridge.Record rec = findRecord(who);
                if (rec == null) return "I couldn't find a recent message" + (who.isEmpty() ? "" : " from " + who) + ", Sir.";
                String prompt = "Draft a short, polite reply to this message. Return only the reply text.\nFrom: " + rec.title + "\nMessage: " + rec.text;
                GeminiBrain.BrainResponse br = GeminiBrain.ask(ctx, prompt);
                String draft = (br != null && br.reply != null) ? br.reply.trim() : "";
                if (draft.isEmpty()) draft = "Thanks for your message. I'll get back to you soon.";
                draft = draft.replace("\"", "").trim();
                sp.edit().putString("draft_reply", draft).putString("draft_who", rec.title).putLong("draft_ts", System.currentTimeMillis()).apply();
                return "Draft reply for " + (rec.title.isEmpty() ? "them" : rec.title) + ": " + draft + "\nSay 'edit draft to ...', or 'confirm send drafted reply'.";
            }
            if (lc.startsWith("edit draft to ") || lc.startsWith("change draft to ") || lc.startsWith("set draft to ")) {
                String d = c.substring(c.toLowerCase(Locale.ROOT).indexOf("draft to ") + "draft to ".length()).trim();
                if (d.isEmpty()) return "What should the draft say, Sir?";
                sp.edit().putString("draft_reply", d).apply();
                return "Draft updated: " + d + "\nSay 'confirm send drafted reply' to send.";
            }
            if (lc.startsWith("redraft reply") || lc.startsWith("redraft")) {
                String instruction = c.replaceFirst("(?i)^redraft( reply)?\s*", "").trim();
                String prev = sp.getString("draft_reply", "");
                String who = sp.getString("draft_who", "");
                if (prev.isEmpty()) return "No draft to redraft, Sir. Say 'draft reply'.";
                String prompt = "Rewrite this reply draft. Return only the new reply text.\nRecipient: " + who + "\nCurrent draft: " + prev + (instruction.isEmpty() ? "" : "\nInstruction: " + instruction);
                GeminiBrain.BrainResponse br = GeminiBrain.ask(ctx, prompt);
                String draft = (br != null && br.reply != null) ? br.reply.trim() : prev;
                draft = draft.replace("\"", "").trim();
                sp.edit().putString("draft_reply", draft).apply();
                return "Draft updated: " + draft + "\nSay 'confirm send drafted reply' to send.";
            }
            if (lc.equals("show drafted reply") || lc.equals("show draft reply") || lc.equals("show draft")) {
                String d = sp.getString("draft_reply", "");
                if (d.isEmpty()) return "No drafted reply, Sir.";
                return "Drafted reply: " + d;
            }
            if (lc.equals("cancel drafted reply") || lc.equals("cancel draft reply") || lc.equals("cancel draft")) {
                sp.edit().remove("draft_reply").remove("draft_who").apply();
                return "Drafted reply cancelled, Sir.";
            }
            if (lc.equals("confirm send drafted reply") || lc.equals("send drafted reply")) {
                String d = sp.getString("draft_reply", "");
                String who = sp.getString("draft_who", "");
                if (d.isEmpty()) return "No drafted reply to send, Sir.";
                // only actually send on explicit "confirm ..."
                if (!lc.startsWith("confirm ")) {
                    return "Say 'confirm send drafted reply' to send this: " + d;
                }
                String res = NotificationBridge.replyToLastMatched(ctx, d);
                sp.edit().remove("draft_reply").remove("draft_who").apply();
                return res == null ? "Couldn't send the reply, Sir." : res;
            }
        } catch (Throwable t) {
            return "Smart notify failed: " + t.getMessage();
        }
        return null;
    }

    /** Called by NotificationBridge when a notification is posted. */
    public static void maybeAnnounce(Context ctx, NotificationBridge.Record r) {
        if (ctx == null || r == null) return;
        try {
            SharedPreferences sp = ctx.getSharedPreferences(PREF, Context.MODE_PRIVATE);
            if (!sp.getBoolean("auto_read", false)) return;
            String mode = sp.getString("auto_read_mode", "driving_focus");
            if (!"always".equals(mode)) {
                boolean driving = ctx.getSharedPreferences("papy_modes", Context.MODE_PRIVATE).getBoolean("driving", false);
                boolean focus = ctx.getSharedPreferences("papy_focus_schedule", Context.MODE_PRIVATE).getBoolean("applied", false);
                boolean headset = PapyJarvisPrefs.isHeadsetTriggerEnabled(ctx);
                if (!driving && !focus && !headset) return;
            }
            String pkg = r.pkg == null ? "" : r.pkg.toLowerCase(Locale.ROOT);
            // muted?
            String appName = pkg;
            int dot = pkg.lastIndexOf('.');
            if (dot >= 0 && dot + 1 < pkg.length()) appName = pkg.substring(dot + 1);
            if (sp.contains("muted_" + pkg) || sp.contains("muted_" + appName)) return;
            // mute self
            if (pkg.contains("papyjarvis")) return;
            String msg = (r.title == null ? "" : r.title);
            if (r.text != null && !r.text.isEmpty()) msg += (msg.isEmpty() ? "" : ": ") + r.text;
            msg = msg.trim();
            if (msg.isEmpty()) return;
            String muteWord = sp.getString("mute_word", "").trim().toLowerCase(Locale.ROOT);
            if (!muteWord.isEmpty() && msg.toLowerCase(Locale.ROOT).contains(muteWord)) return;
            if (msg.length() > 180) msg = msg.substring(0, 180) + "...";
            // broadcast to service to speak
            Intent i = new Intent(ctx, PapyJarvisService.class);
            i.setAction(PapyJarvisService.ACTION_SPEAK);
            i.putExtra("text", "Notification. " + msg);
            ctx.startService(i);
        } catch (Throwable ignored) {}
    }

    private static NotificationBridge.Record findRecord(String who) {
        try {
            java.util.List<NotificationBridge.Record> recs = NotificationBridge.getRecent();
            if (recs == null || recs.isEmpty()) return null;
            if (who == null || who.trim().isEmpty()) return recs.get(0);
            String needle = who.toLowerCase(Locale.ROOT).trim();
            for (NotificationBridge.Record r : recs) {
                String t = (r.title == null ? "" : r.title).toLowerCase(Locale.ROOT);
                String p = (r.pkg == null ? "" : r.pkg).toLowerCase(Locale.ROOT);
                if (t.contains(needle) || p.contains(needle)) return r;
            }
        } catch (Throwable ignored) {}
        return null;
    }
}

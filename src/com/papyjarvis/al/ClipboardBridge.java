package com.papyjarvis.al;

import android.content.ClipData;
import android.content.ClipboardManager;
import android.content.Context;

import java.util.List;
import java.util.Locale;

/** Voice clipboard helpers. */
public final class ClipboardBridge {
    private ClipboardBridge() {}

    public static String handleCommand(Context ctx, String cmd) {
        if (ctx == null || cmd == null) return null;
        String c = cmd.trim().toLowerCase(Locale.ROOT);
        try {
            if (c.equals("read my clipboard") || c.equals("what's on my clipboard")
                    || c.equals("whats on my clipboard") || c.equals("show my clipboard")
                    || c.equals("read clipboard")) {
                ClipboardManager cm = (ClipboardManager) ctx.getSystemService(Context.CLIPBOARD_SERVICE);
                if (cm == null || !cm.hasPrimaryClip()) return "Clipboard is empty, Sir.";
                ClipData clip = cm.getPrimaryClip();
                if (clip == null || clip.getItemCount() == 0) return "Clipboard is empty, Sir.";
                CharSequence t = clip.getItemAt(0).coerceToText(ctx);
                String text = t == null ? "" : t.toString().trim();
                if (text.isEmpty()) return "Clipboard is empty, Sir.";
                if (text.length() > 800) text = text.substring(0, 800) + "...";
                return "Clipboard: " + text;
            }
            if (c.equals("copy last message") || c.equals("copy last notification text")
                    || c.equals("copy last notification") || c.equals("copy the last message")) {
                List<NotificationBridge.Record> recs = NotificationBridge.getRecent();
                if (recs == null || recs.isEmpty()) return "I don't have a last message, Sir.";
                NotificationBridge.Record r = recs.get(0);
                String text = r.text != null && !r.text.trim().isEmpty() ? r.text.trim() : (r.title == null ? "" : r.title.trim());
                if (text.isEmpty()) return "The last notification had no text, Sir.";
                ClipboardManager cm = (ClipboardManager) ctx.getSystemService(Context.CLIPBOARD_SERVICE);
                if (cm == null) return "Clipboard unavailable, Sir.";
                cm.setPrimaryClip(ClipData.newPlainText("Papy", text));
                String show = text.length() > 120 ? text.substring(0, 120) + "..." : text;
                return "Copied: " + show;
            }
        } catch (Throwable t) {
            return "Clipboard command failed: " + t.getMessage();
        }
        return null;
    }
}

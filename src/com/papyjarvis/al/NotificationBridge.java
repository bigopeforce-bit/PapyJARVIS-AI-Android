package com.papyjarvis.al;

import android.app.Notification;
import android.app.PendingIntent;
import android.app.RemoteInput;
import android.content.Context;
import android.content.Intent;
import android.os.Bundle;
import android.provider.Settings;
import android.service.notification.NotificationListenerService;
import android.service.notification.StatusBarNotification;
import android.text.TextUtils;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Locale;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

public class NotificationBridge extends NotificationListenerService {

    public static final class Record {
        public final String pkg;
        public final String title;
        public final String text;
        public final String key;
        public final PendingIntent contentIntent;
        public final long when;
        public final Notification.Action[] actions;

        Record(String pkg, String title, String text, String key,
               PendingIntent contentIntent, long when, Notification.Action[] actions) {
            this.pkg = pkg;
            this.title = title;
            this.text = text;
            this.key = key;
            this.contentIntent = contentIntent;
            this.when = when;
            this.actions = actions;
        }
    }

    private static volatile List<Record> recent = Collections.synchronizedList(new ArrayList<Record>());
    private static volatile Record lastMatched = null;
    private static final int CAP = 30;

    @Override
    public void onNotificationPosted(StatusBarNotification sbn) {
        try {
            if (sbn == null) return;
            Notification n = sbn.getNotification();
            if (n == null) return;
            Bundle ex = n.extras;
            String pkg = sbn.getPackageName() != null ? sbn.getPackageName() : "";
            String title = ex != null ? safeChar(ex.getCharSequence(Notification.EXTRA_TITLE)) : "";
            String text = ex != null ? safeChar(ex.getCharSequence(Notification.EXTRA_TEXT)) : "";
            CharSequence big = ex != null ? ex.getCharSequence(Notification.EXTRA_BIG_TEXT) : null;
            if (big != null && big.length() > text.length()) text = safeChar(big);
            if (title.isEmpty() && text.isEmpty()) return;
            Record r = new Record(pkg, title, text, sbn.getKey(), n.contentIntent, sbn.getPostTime(), n.actions);
            List<Record> list = recent;
            synchronized (list) {
                list.add(0, r);
                while (list.size() > CAP) list.remove(list.size() - 1);
            }
            lastMatched = r;
            try { SmartNotify.maybeAnnounce(getApplicationContext(), r); } catch (Throwable ignored) {}
        } catch (Throwable ignored) {}
    }

    @Override
    public void onNotificationRemoved(StatusBarNotification sbn) {
        try {
            if (sbn == null) return;
            String key = sbn.getKey();
            List<Record> list = recent;
            synchronized (list) {
                for (int i = list.size() - 1; i >= 0; i--) {
                    Record r = list.get(i);
                    if (r.key != null && r.key.equals(key)) list.remove(i);
                }
            }
            if (lastMatched != null && lastMatched.key != null && lastMatched.key.equals(key)) {
                lastMatched = null;
            }
        } catch (Throwable ignored) {}
    }


    /** Reply to the last matched notification with given text (used by SmartNotify confirm flow). */
    public static String replyToLastMatched(Context ctx, String text) {
        try {
            Record r = lastMatched;
            if (r == null) {
                List<Record> list = getRecent();
                if (list != null && !list.isEmpty()) r = list.get(0);
            }
            if (r == null) return "No notification to reply to, Sir.";
            return sendReply(ctx, r, text);
        } catch (Throwable t) {
            return "Reply failed: " + t.getMessage();
        }
    }
    public static String handleCommand(Context ctx, String cmd) {
        try {
            if (cmd == null) return null;
            String c = cmd.trim();
            String lc = c.toLowerCase(Locale.ROOT);

            if (lc.equals("read my notifications") || lc.equals("read notifications")
                    || lc.equals("what are my notifications") || lc.equals("show notifications")
                    || lc.equals("any notifications")) {
                return readNotifications(ctx);
            }

            if (lc.startsWith("what did ") && (lc.endsWith(" say") || lc.endsWith(" say?") || lc.contains(" say "))) {
                String name = extractNameFromWhatDid(c);
                if (name != null && !name.isEmpty()) return whatDidSay(ctx, name);
            }

            if (lc.startsWith("reply to ")) {
                return replyTo(ctx, c);
            }

            if (lc.equals("dismiss that notification") || lc.equals("dismiss notification")
                    || lc.equals("clear that notification") || lc.equals("dismiss it")) {
                return dismissLast(ctx);
            }

            if (lc.equals("open that link") || lc.equals("open the link")
                    || lc.equals("open link from notification")) {
                return openLinkFromLast();
            }

            return null;
        } catch (Throwable t) {
            return "Notification command failed, Sir: " + safeMsg(t);
        }
    }

    private static String readNotifications(Context ctx) {
        if (!isListening(ctx)) {
            return "Notification access is not enabled, Sir. Please grant notification access in Settings.";
        }
        List<Record> snap;
        synchronized (recent) { snap = new ArrayList<Record>(recent); }
        if (snap.isEmpty()) return "No recent notifications, Sir.";
        StringBuilder sb = new StringBuilder();
        int n = Math.min(snap.size(), 8);
        sb.append("You have ").append(snap.size()).append(" recent notifications, Sir. ");
        for (int i = 0; i < n; i++) {
            Record r = snap.get(i);
            String who = !r.title.isEmpty() ? r.title : appName(r.pkg);
            String msg = r.text;
            if (msg.length() > 80) msg = msg.substring(0, 80) + "...";
            sb.append(i + 1).append(") ").append(who);
            if (!msg.isEmpty()) sb.append(": ").append(msg);
            sb.append(". ");
        }
        return sb.toString().trim();
    }

    private static String whatDidSay(Context ctx, String name) {
        if (!isListening(ctx)) {
            return "Notification access is not enabled, Sir.";
        }
        Record r = findByName(name);
        if (r == null) return "I don't see a notification from " + name + ", Sir.";
        lastMatched = r;
        String who = !r.title.isEmpty() ? r.title : name;
        String msg = r.text.isEmpty() ? "(no text)" : r.text;
        if (msg.length() > 300) msg = msg.substring(0, 300) + "...";
        return who + " said: " + msg;
    }

    private static String replyTo(Context ctx, String cmd) {
        if (!isListening(ctx)) {
            return "Notification access is not enabled, Sir.";
        }
        // Format: "reply to <name>: <message>" or "reply to <name> <message>"
        String body = cmd.substring("reply to ".length()).trim();
        if (body.isEmpty()) return "Who should I reply to, and what message, Sir?";
        String name;
        String message;
        int colon = body.indexOf(':');
        if (colon > 0) {
            name = body.substring(0, colon).trim();
            message = body.substring(colon + 1).trim();
        } else {
            // try "reply to Sam hello there" -> split on first space after a likely name
            int sp = body.indexOf(' ');
            if (sp <= 0) return "What should I reply to " + body + ", Sir?";
            name = body.substring(0, sp).trim();
            message = body.substring(sp + 1).trim();
        }
        if (message.isEmpty()) return "What should I reply to " + name + ", Sir?";
        Record r = findByName(name);
        if (r == null) return "I don't see a notification from " + name + " to reply to, Sir.";
        lastMatched = r;
        return sendReply(ctx, r, message);
    }

    private static String sendReply(Context ctx, Record r, String message) {
        try {
            if (r.actions != null) {
                for (Notification.Action action : r.actions) {
                    if (action == null || action.actionIntent == null) continue;
                    RemoteInput[] ris = action.getRemoteInputs();
                    if (ris == null || ris.length == 0) continue;
                    Intent fill = new Intent();
                    Bundle bundle = new Bundle();
                    for (RemoteInput ri : ris) {
                        bundle.putCharSequence(ri.getResultKey(), message);
                    }
                    RemoteInput.addResultsToIntent(ris, fill, bundle);
                    fill.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
                    action.actionIntent.send(ctx, 0, fill);
                    return "Reply sent to " + (!r.title.isEmpty() ? r.title : appName(r.pkg)) + ", Sir.";
                }
            }
            // Fallback: try content intent to open the conversation (can't inject text)
            if (r.contentIntent != null) {
                Intent open = new Intent();
                open.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
                r.contentIntent.send(ctx, 0, open);
                return "No direct reply action available, Sir. I opened the conversation so you can reply.";
            }
            return "No reply action available, Sir.";
        } catch (Throwable t) {
            return "No reply action available, Sir.";
        }
    }

    private static String dismissLast(Context ctx) {
        if (!isListening(ctx)) {
            return "Notification access is not enabled, Sir.";
        }
        Record r = lastMatched;
        if (r == null) {
            synchronized (recent) { if (!recent.isEmpty()) r = recent.get(0); }
        }
        if (r == null) return "No notification to dismiss, Sir.";
        try {
            NotificationBridge svc = getServiceInstance();
            if (svc != null) {
                svc.cancelNotification(r.key);
                removeByKey(r.key);
                lastMatched = null;
                return "Notification dismissed, Sir.";
            }
            // Fallback: try static cancel via active service not directly available
            return "Unable to dismiss right now, Sir. Notification listener service is not active.";
        } catch (Throwable t) {
            return "Unable to dismiss that notification, Sir.";
        }
    }

    private static volatile NotificationBridge instance = null;

    @Override
    public void onListenerConnected() {
        super.onListenerConnected();
        instance = this;
    }

    @Override
    public void onListenerDisconnected() {
        instance = null;
        super.onListenerDisconnected();
    }

    @Override
    public void onDestroy() {
        instance = null;
        super.onDestroy();
    }

    private static NotificationBridge getServiceInstance() {
        return instance;
    }

    private static String openLinkFromLast() {
        Record r = lastMatched;
        if (r == null) {
            synchronized (recent) { if (!recent.isEmpty()) r = recent.get(0); }
        }
        if (r == null) return "No recent notification to pull a link from, Sir.";
        lastMatched = r;
        String hay = (r.title + " " + r.text);
        String url = extractFirstUrl(hay);
        if (url == null) return "No link found in that notification, Sir.";
        return "OPEN_URL:" + url;
    }

    private static String extractFirstUrl(String s) {
        if (s == null) return null;
        Matcher m = Pattern.compile("(https?://[\\w\\-._~:/?#\\[\\]@!$&'()*+,;=%]+)").matcher(s);
        if (m.find()) {
            String url = m.group(1);
            // trim trailing punctuation common in text
            while (url.length() > 0) {
                char ch = url.charAt(url.length() - 1);
                if (ch == '.' || ch == ',' || ch == ')' || ch == ']' || ch == '!' || ch == '?' || ch == ';') {
                    url = url.substring(0, url.length() - 1);
                } else {
                    break;
                }
            }
            return url;
        }
        return null;
    }

    private static Record findByName(String name) {
        if (name == null) return null;
        String needle = name.trim().toLowerCase(Locale.ROOT);
        if (needle.isEmpty()) return null;
        List<Record> snap;
        synchronized (recent) { snap = new ArrayList<Record>(recent); }
        // prefer exact title match, then contains
        for (Record r : snap) {
            String t = r.title.toLowerCase(Locale.ROOT);
            if (t.equals(needle)) return r;
        }
        for (Record r : snap) {
            String t = r.title.toLowerCase(Locale.ROOT);
            String p = appName(r.pkg).toLowerCase(Locale.ROOT);
            if (t.contains(needle) || needle.contains(t) || p.contains(needle)) return r;
        }
        for (Record r : snap) {
            String body = (r.title + " " + r.text).toLowerCase(Locale.ROOT);
            if (body.contains(needle)) return r;
        }
        return null;
    }

    private static String extractNameFromWhatDid(String cmd) {
        try {
            String s = cmd.trim();
            String lc = s.toLowerCase(Locale.ROOT);
            int a = lc.indexOf("what did ");
            if (a < 0) return null;
            String rest = s.substring(a + "what did ".length()).trim();
            // strip trailing " say..." / " say?"
            String restLc = rest.toLowerCase(Locale.ROOT);
            int say = restLc.lastIndexOf(" say");
            if (say > 0) rest = rest.substring(0, say).trim();
            if (rest.endsWith("?")) rest = rest.substring(0, rest.length() - 1).trim();
            return rest;
        } catch (Throwable t) {
            return null;
        }
    }

    private static void removeByKey(String key) {
        if (key == null) return;
        List<Record> list = recent;
        synchronized (list) {
            for (int i = list.size() - 1; i >= 0; i--) {
                Record r = list.get(i);
                if (key.equals(r.key)) list.remove(i);
            }
        }
    }

    /** Snapshot of the recent notification records (for other modules/tools). */
    public static List<Record> getRecent() {
        synchronized (recent) { return new ArrayList<Record>(recent); }
    }

    public static void clear(Context ctx) {
        try {
            synchronized (recent) { recent.clear(); }
            lastMatched = null;
        } catch (Throwable ignored) {}
    }

    public static boolean isListening(Context ctx) {
        try {
            if (ctx == null) return false;
            String enabled = Settings.Secure.getString(ctx.getContentResolver(), "enabled_notification_listeners");
            if (enabled == null || enabled.isEmpty()) return false;
            String pkg = ctx.getPackageName();
            String needle = pkg + "/" + NotificationBridge.class.getName();
            if (enabled.contains(needle)) return true;
            // also accept component flattened short form
            String flat = pkg + "/." + NotificationBridge.class.getSimpleName();
            if (enabled.contains(flat)) return true;
            // loose check by class name
            return enabled.contains(NotificationBridge.class.getName());
        } catch (Throwable t) {
            return false;
        }
    }

    private static String safeChar(CharSequence cs) {
        if (cs == null) return "";
        return cs.toString().trim();
    }

    private static String appName(String pkg) {
        if (pkg == null || pkg.isEmpty()) return "app";
        int dot = pkg.lastIndexOf('.');
        return dot >= 0 && dot < pkg.length() - 1 ? pkg.substring(dot + 1) : pkg;
    }

    private static String safeMsg(Throwable t) {
        if (t == null) return "unknown error";
        String m = t.getMessage();
        return (m == null || m.isEmpty()) ? t.getClass().getSimpleName() : m;
    }
}

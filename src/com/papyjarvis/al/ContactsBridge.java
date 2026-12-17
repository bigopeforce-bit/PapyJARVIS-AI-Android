package com.papyjarvis.al;

import android.content.Context;
import android.content.Intent;
import android.database.Cursor;
import android.net.Uri;
import android.provider.ContactsContract;

import java.util.Locale;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/** Contact lookup + confirm-gated call/SMS drafts. */
public final class ContactsBridge {
    private ContactsBridge() {}

    public static String handleCommand(Context ctx, String cmd) {
        if (ctx == null || cmd == null) return null;
        String c = cmd.trim();
        String lc = c.toLowerCase(Locale.ROOT);
        try {
            // "call mom"
            Matcher call = Pattern.compile("^(?:call|phone|dial)\\s+(.+)$", Pattern.CASE_INSENSITIVE).matcher(c);
            if (call.find()) {
                String who = call.group(1).trim();
                if (who.isEmpty()) return "Who should I call, Sir?";
                String number = lookupNumber(ctx, who);
                if (number == null) return "I couldn't find a number for '" + who + "', Sir.";
                // confirm gate: return OPEN_URL-like marker handled by service? easier: open dialer with ACTION_DIAL (no CALL permission) and report
                Intent i = new Intent(Intent.ACTION_DIAL, Uri.parse("tel:" + Uri.encode(number)));
                i.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
                ctx.startActivity(i);
                PapyJarvisPrefs.appendActionLog(ctx, "DIAL: " + who + " -> " + number);
                return "Dialer opened for " + who + " (" + number + "). Tap call to confirm, Sir.";
            }

            // "text sam I'm on my way" / "sms sam hello"
            Matcher sms = Pattern.compile("^(?:text|sms|message)\\s+([a-zA-Z0-9_ .'-]+?)\\s+(?:that\\s+|saying\\s+)?(.+)$", Pattern.CASE_INSENSITIVE).matcher(c);
            if (sms.find()) {
                String who = sms.group(1).trim();
                String body = sms.group(2).trim();
                if (body.isEmpty()) return "What should I text, Sir?";
                String number = lookupNumber(ctx, who);
                if (number == null) {
                    // maybe they said a number directly
                    if (who.replaceAll("[+\\d -]","" ).isEmpty() && who.replaceAll("\\D","").length() >= 5) number = who;
                }
                if (number == null) return "I couldn't find a number for '" + who + "', Sir.";
                Intent si = new Intent(Intent.ACTION_SENDTO, Uri.parse("smsto:" + Uri.encode(number)));
                si.putExtra("sms_body", body);
                si.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
                ctx.startActivity(si);
                PapyJarvisPrefs.appendActionLog(ctx, "SMS_DRAFT: " + who + " -> " + number);
                return "SMS draft opened for " + who + " (" + number + "). Review and tap send, Sir.";
            }

            if (lc.startsWith("find contact ")) {
                String who = c.substring("find contact ".length()).trim();
                String number = lookupNumber(ctx, who);
                if (number == null) return "No contact found for '" + who + "', Sir.";
                return who + ": " + number;
            }
        } catch (Throwable t) {
            return "Contact action failed: " + t.getMessage();
        }
        return null;
    }

    private static String lookupNumber(Context ctx, String name) {
        Cursor cur = null;
        try {
            Uri uri = ContactsContract.CommonDataKinds.Phone.CONTENT_URI;
            String[] proj = new String[]{ContactsContract.CommonDataKinds.Phone.DISPLAY_NAME, ContactsContract.CommonDataKinds.Phone.NUMBER};
            cur = ctx.getContentResolver().query(uri, proj, null, null, null);
            if (cur == null) return null;
            String needle = name.toLowerCase(Locale.ROOT).trim();
            String best = null;
            while (cur.moveToNext()) {
                String dn = cur.getString(0);
                String num = cur.getString(1);
                if (dn == null || num == null) continue;
                String dnl = dn.toLowerCase(Locale.ROOT);
                if (dnl.equals(needle)) { best = num; break; }
                if (best == null && (dnl.contains(needle) || needle.contains(dnl))) best = num;
            }
            return best;
        } catch (Throwable t) {
            return null;
        } finally {
            try { if (cur != null) cur.close(); } catch (Throwable ignored) {}
        }
    }
}

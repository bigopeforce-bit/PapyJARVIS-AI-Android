package com.papyjarvis.al;

import android.content.Context;

import java.io.File;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.List;
import java.util.Locale;

/** Find recent files (screenshots/photos/pdfs) by name. */
public final class FindFiles {
    private FindFiles() {}

    public static String handleCommand(Context ctx, String cmd) {
        if (ctx == null || cmd == null) return null;
        String c = cmd.trim();
        String lc = c.toLowerCase(Locale.ROOT);
        try {
            if (lc.startsWith("find file ") || lc.startsWith("find my ") || lc.startsWith("find latest ") || lc.startsWith("find recent ")) {
                String q = c.replaceFirst("(?i)^(find file|find my|find latest|find recent)\\s+", "").trim();
                if (q.isEmpty()) return "What should I find, Sir?";
                String needle = q.toLowerCase(Locale.ROOT);
                String ext = null;
                if (needle.contains("screenshot")) { needle = "screenshot"; ext = ".png"; }
                else if (needle.contains("photo") || needle.contains("image")) { ext = ".jpg"; if (needle.equals("photo")||needle.equals("photos")||needle.equals("image")||needle.equals("images")) needle = ""; }
                else if (needle.contains("pdf")) { ext = ".pdf"; needle = needle.replace("pdf","").trim(); }

                List<File> roots = new ArrayList<File>();
                add(roots, new File("/sdcard/Pictures"));
                add(roots, new File("/sdcard/DCIM"));
                add(roots, new File("/sdcard/Download"));
                add(roots, new File("/sdcard/Documents"));
                try { File extDir = ctx.getExternalFilesDir(null); if (extDir != null) add(roots, extDir); } catch (Throwable ignored) {}

                List<File> matches = new ArrayList<File>();
                for (File r : roots) scan(r, needle, ext, matches, 3);
                if (matches.isEmpty()) return "No matching files found for '" + q + "', Sir.";
                Collections.sort(matches, new Comparator<File>() { public int compare(File a, File b) { return Long.compare(b.lastModified(), a.lastModified()); } });
                StringBuilder sb = new StringBuilder("Found files:\n");
                int n = 0;
                for (File f : matches) {
                    sb.append("- ").append(f.getAbsolutePath()).append('\n');
                    if (++n >= 8) break;
                }
                sb.append("Say 'open file <path>' to open one.");
                return sb.toString().trim();
            }
            if (lc.startsWith("open file ")) {
                String path = c.substring("open file ".length()).trim();
                File f = new File(path);
                if (!f.exists()) return "File not found, Sir.";
                String mime = guessMime(path);
                RootShell.exec("am start -a android.intent.action.VIEW -d 'file://" + path.replace("'", "") + "' -t '" + mime + "'", 5000);
                return "Opening " + f.getName() + ", Sir.";
            }
            if (lc.startsWith("share file ")) {
                String path = c.substring("share file ".length()).trim();
                File f = new File(path);
                if (!f.exists()) return "File not found, Sir.";
                String mime = guessMime(path);
                // Use ACTION_SEND with file:// via shell am; may be limited on newer Android but best-effort.
                String cmdline = "am start -a android.intent.action.SEND -t '" + mime + "' --eu android.intent.extra.STREAM 'file://" + path.replace("'","") + "' --grant-read-uri-permission";
                RootShell.ExecResult r = RootShell.exec(cmdline, 5000);
                if (r.exitCode != 0) {
                    // fallback to view chooser
                    RootShell.exec("am start -a android.intent.action.VIEW -d 'file://" + path.replace("'","") + "' -t '" + mime + "'", 5000);
                    return "Share sheet unavailable; opened file instead, Sir.";
                }
                return "Share sheet opened for " + f.getName() + ", Sir.";
            }
        } catch (Throwable t) {
            return "File search failed: " + t.getMessage();
        }
        return null;
    }

    private static void scan(File dir, String needle, String ext, List<File> out, int depth) {
        if (dir == null || !dir.exists() || !dir.isDirectory() || depth < 0) return;
        File[] kids = dir.listFiles();
        if (kids == null) return;
        for (File f : kids) {
            if (f.isDirectory()) { if (depth > 0) scan(f, needle, ext, out, depth - 1); continue; }
            String name = f.getName().toLowerCase(Locale.ROOT);
            if (ext != null && !name.endsWith(ext)) continue;
            if (needle != null && !needle.isEmpty() && !name.contains(needle)) continue;
            out.add(f);
            if (out.size() > 60) return;
        }
    }
    private static void add(List<File> l, File f) { if (f != null && f.exists()) l.add(f); }
    private static String guessMime(String path) {
        String p = path.toLowerCase(Locale.ROOT);
        if (p.endsWith(".png")) return "image/png";
        if (p.endsWith(".jpg") || p.endsWith(".jpeg")) return "image/jpeg";
        if (p.endsWith(".pdf")) return "application/pdf";
        if (p.endsWith(".txt")) return "text/plain";
        return "*/*";
    }
    private static String UriEncode(String s) { return s.replace(" ", "%20"); }
}

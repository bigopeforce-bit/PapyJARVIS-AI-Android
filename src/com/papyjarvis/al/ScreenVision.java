package com.papyjarvis.al;

import android.content.ClipData;
import android.content.ClipboardManager;
import android.content.Context;
import android.content.pm.ApplicationInfo;
import android.content.pm.PackageManager;
import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.os.Handler;
import android.os.Looper;
import android.util.Base64;
import android.util.Xml;
import java.io.ByteArrayOutputStream;
import java.io.File;
import java.io.StringReader;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import org.xmlpull.v1.XmlPullParser;

public final class ScreenVision {

    private static final Pattern BOUNDS_PAT = Pattern.compile("\\[(\\d+),(\\d+)\\]\\[(\\d+),(\\d+)\\]");
    private static Map<String, String> cachedApps = null;

    public static synchronized Map<String, String> getInstalledApps(Context ctx) {
        if (cachedApps != null) return cachedApps;
        Map<String, String> map = new HashMap<>();
        try {
            PackageManager pm = ctx.getPackageManager();
            List<ApplicationInfo> list = pm.getInstalledApplications(0);
            for (ApplicationInfo ai : list) {
                if (pm.getLaunchIntentForPackage(ai.packageName) == null) continue;
                CharSequence label = pm.getApplicationLabel(ai);
                if (label != null) {
                    map.put(label.toString().toLowerCase(Locale.ROOT).trim(), ai.packageName);
                }
            }
        } catch (Throwable ignored) {}
        cachedApps = map;
        return map;
    }

    public static String resolvePackage(Context ctx, String nameOrPkg) {
        if (nameOrPkg == null) return "";
        String q = nameOrPkg.trim().toLowerCase(Locale.ROOT);
        if (q.contains(".") && !q.contains(" ")) return nameOrPkg.trim();
        Map<String, String> apps = getInstalledApps(ctx);
        if (apps.containsKey(q)) return apps.get(q);
        for (Map.Entry<String, String> e : apps.entrySet()) {
            if (e.getKey().contains(q) || q.contains(e.getKey())) {
                return e.getValue();
            }
        }
        return nameOrPkg.trim();
    }

    public static String getForegroundApp() {
        RootShell.ExecResult res = RootShell.exec(
            "dumpsys activity activities | grep -m 1 -E 'topResumedActivity|mResumedActivity' || dumpsys window | grep -m 1 mCurrentFocus",
            3000
        );
        return res.stdout != null ? res.stdout.trim() : "";
    }

    public static List<String> dumpUiElements() {
        List<String> items = new ArrayList<>();
        RootShell.ExecResult res = RootShell.exec(
            "uiautomator dump /data/local/tmp/papyjarvis_ui.xml >/dev/null 2>&1 && cat /data/local/tmp/papyjarvis_ui.xml && rm -f /data/local/tmp/papyjarvis_ui.xml",
            7000
        );
        String xml = res.stdout;
        if (xml == null || !xml.contains("<node")) return items;

        try {
            XmlPullParser parser = Xml.newPullParser();
            parser.setInput(new StringReader(xml));
            int event = parser.getEventType();
            while (event != XmlPullParser.END_DOCUMENT && items.size() < 85) {
                if (event == XmlPullParser.START_TAG && "node".equals(parser.getName())) {
                    String text = safeAttr(parser, "text");
                    String desc = safeAttr(parser, "content-desc");
                    String resId = safeAttr(parser, "resource-id");
                    String cls = safeAttr(parser, "class");
                    String clickable = safeAttr(parser, "clickable");
                    String bounds = safeAttr(parser, "bounds");

                    boolean isEdit = cls.contains("EditText");
                    boolean isClick = "true".equals(clickable);
                    if (!text.isEmpty() || !desc.isEmpty() || isEdit || isClick) {
                        Matcher m = BOUNDS_PAT.matcher(bounds);
                        if (m.find()) {
                            int x1 = Integer.parseInt(m.group(1));
                            int y1 = Integer.parseInt(m.group(2));
                            int x2 = Integer.parseInt(m.group(3));
                            int y2 = Integer.parseInt(m.group(4));
                            int cx = (x1 + x2) / 2;
                            int cy = (y1 + y2) / 2;
                            if (x2 > x1 && y2 > y1 && (!text.isEmpty() || !desc.isEmpty() || isEdit)) {
                                String shortId = resId.contains("/") ? resId.substring(resId.indexOf('/') + 1) : resId;
                                String shortCls = cls.contains(".") ? cls.substring(cls.lastIndexOf('.') + 1) : cls;
                                StringBuilder line = new StringBuilder();
                                line.append("[").append(cx).append(",").append(cy).append("] ");
                                line.append(shortCls);
                                if (isEdit) line.append(" (INPUT)");
                                else if (isClick) line.append(" (CLICK)");
                                if (!text.isEmpty()) line.append(" text=\"").append(trimTo(text, 45)).append("\"");
                                if (!desc.isEmpty()) line.append(" desc=\"").append(trimTo(desc, 45)).append("\"");
                                if (!shortId.isEmpty()) line.append(" id=").append(shortId);
                                items.add(line.toString());
                            }
                        }
                    }
                }
                event = parser.next();
            }
        } catch (Throwable ignored) {}
        return items;
    }

    private static String safeAttr(XmlPullParser p, String name) {
        String v = p.getAttributeValue(null, name);
        return v == null ? "" : v.trim();
    }

    private static String trimTo(String s, int max) {
        String clean = s.replace("\n", " ").replace("\"", "'");
        return clean.length() > max ? clean.substring(0, max) + "..." : clean;
    }

    public static String captureScreenshotBase64(Context ctx) {
        File out = new File(ctx.getCacheDir(), "papyjarvis_scr.png");
        RootShell.exec("screencap -p '" + out.getAbsolutePath() + "' && chmod 644 '" + out.getAbsolutePath() + "'", 5000);
        if (!out.exists() || out.length() == 0) return null;
        try {
            Bitmap bmp = BitmapFactory.decodeFile(out.getAbsolutePath());
            out.delete();
            if (bmp == null) return null;
            int maxW = 720;
            if (bmp.getWidth() > maxW) {
                int h = (int) (bmp.getHeight() * (maxW / (float) bmp.getWidth()));
                Bitmap scaled = Bitmap.createScaledBitmap(bmp, maxW, h, true);
                bmp.recycle();
                bmp = scaled;
            }
            ByteArrayOutputStream baos = new ByteArrayOutputStream();
            bmp.compress(Bitmap.CompressFormat.JPEG, 70, baos);
            bmp.recycle();
            return Base64.encodeToString(baos.toByteArray(), Base64.NO_WRAP);
        } catch (Throwable t) {
            return null;
        }
    }

    public static void typeTextUnicode(Context ctx, String text) {
        if (text == null || text.isEmpty()) return;
        CountDownLatch latch = new CountDownLatch(1);
        new Handler(Looper.getMainLooper()).post(() -> {
            try {
                ClipboardManager cm = (ClipboardManager) ctx.getSystemService(Context.CLIPBOARD_SERVICE);
                if (cm != null) {
                    cm.setPrimaryClip(ClipData.newPlainText("papyjarvis", text));
                }
            } catch (Throwable ignored) {}
            latch.countDown();
        });
        try { latch.await(1500, TimeUnit.MILLISECONDS); } catch (InterruptedException ignored) {}
        RootShell.exec("sleep 0.15 && input keyevent 279", 3000);
    }
}

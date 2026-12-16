package com.papyjarvis.al;

import android.content.Context;
import android.content.SharedPreferences;
import java.util.Iterator;
import org.json.JSONObject;

public final class PapyJarvisMemory {
    private static final String PREF = "papyjarvis_memory";
    private static final String KEY_FACTS = "facts_json";

    private static JSONObject load(Context ctx) {
        SharedPreferences sp = ctx.getApplicationContext().getSharedPreferences(PREF, Context.MODE_PRIVATE);
        try {
            return new JSONObject(sp.getString(KEY_FACTS, "{}"));
        } catch (Throwable t) {
            return new JSONObject();
        }
    }

    private static void save(Context ctx, JSONObject obj) {
        ctx.getApplicationContext().getSharedPreferences(PREF, Context.MODE_PRIVATE)
            .edit().putString(KEY_FACTS, obj.toString()).apply();
    }

    public static void remember(Context ctx, String key, String value) {
        if (key == null || key.trim().isEmpty()) return;
        JSONObject obj = load(ctx);
        try {
            obj.put(key.trim(), value == null ? "" : value.trim());
            save(ctx, obj);
        } catch (Throwable ignored) {}
    }

    public static void forget(Context ctx, String key) {
        if (key == null) return;
        JSONObject obj = load(ctx);
        obj.remove(key.trim());
        save(ctx, obj);
    }

    public static void clearAll(Context ctx) {
        save(ctx, new JSONObject());
    }

    public static String getSummary(Context ctx) {
        JSONObject obj = load(ctx);
        if (obj.length() == 0) return "No saved long-term memories yet.";
        StringBuilder sb = new StringBuilder();
        Iterator<String> keys = obj.keys();
        while (keys.hasNext()) {
            String k = keys.next();
            sb.append("- ").append(k).append(": ").append(obj.optString(k)).append("\n");
        }
        return sb.toString().trim();
    }
}

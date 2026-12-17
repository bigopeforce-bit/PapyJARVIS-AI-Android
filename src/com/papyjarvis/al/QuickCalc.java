package com.papyjarvis.al;

import java.util.Locale;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/** Offline calculator/unit/currency-like conversions. */
public final class QuickCalc {
    private QuickCalc() {}

    public static String handleCommand(android.content.Context ctx, String cmd) {
        if (cmd == null) return null;
        String c = cmd.trim();
        String lc = c.toLowerCase(Locale.ROOT);
        try {
            // "18% tip on 42" / "15 percent tip on 80"
            Matcher tip = Pattern.compile("^(\\d+(?:\\.\\d+)?)\\s*%?\\s*(?:percent\\s+)?tip\\s+on\\s+(\\d+(?:\\.\\d+)?)$").matcher(lc);
            if (tip.find()) {
                double pct = Double.parseDouble(tip.group(1));
                double base = Double.parseDouble(tip.group(2));
                double tval = base * pct / 100.0;
                return String.format(Locale.US, "Tip: %.2f. Total: %.2f, Sir.", tval, base + tval);
            }
            // simple math "calculate 12*3+4" or "what is 12 * 3"
            Matcher calc = Pattern.compile("^(?:calculate|calc|what is|what's|whats)\\s+(.+)$").matcher(lc);
            if (calc.find()) {
                String expr = calc.group(1).replace("x","*").replace("×","*").replace("÷","/").trim();
                Double v = eval(expr);
                if (v != null) return "Result: " + strip(v) + ", Sir.";
            }
            // direct expression like "12+3" 
            if (lc.matches("^[0-9][0-9+\\-*/(). %]+$") && lc.matches(".*[+\\-*/].*")) {
                Double v = eval(lc);
                if (v != null) return "Result: " + strip(v) + ", Sir.";
            }
            // unit conversions
            Matcher conv = Pattern.compile("^(?:convert\\s+)?(\\d+(?:\\.\\d+)?)\\s*(km|kilometers|kilometres|miles|mi|kg|kilograms|lbs|pounds|c|celsius|f|fahrenheit|m|meters|metres|feet|ft|cm|inches|in|l|liters|litres|gallons|gal)\\s+(?:to|in)\\s+(km|kilometers|kilometres|miles|mi|kg|kilograms|lbs|pounds|c|celsius|f|fahrenheit|m|meters|metres|feet|ft|cm|inches|in|l|liters|litres|gallons|gal)$").matcher(lc);
            if (conv.find()) {
                double val = Double.parseDouble(conv.group(1));
                String from = norm(conv.group(2));
                String to = norm(conv.group(3));
                Double out = convert(val, from, to);
                if (out != null) return strip(val) + " " + from + " = " + strip(out) + " " + to + ", Sir.";
                return "I can't convert " + from + " to " + to + ", Sir.";
            }
            // currency conversion (offline/static rates): "convert 100 usd to eur" / "100 usd to ngn"
            Matcher cur = Pattern.compile("^(?:convert\\s+)?(\\d+(?:\\.\\d+)?)\\s*(usd|eur|gbp|ngn|cad|aud|jpy|inr|ghs|kes|zar)\\s+(?:to|in)\\s*(usd|eur|gbp|ngn|cad|aud|jpy|inr|ghs|kes|zar)$").matcher(lc);
            if (cur.find()) {
                double val = Double.parseDouble(cur.group(1));
                String from = cur.group(2).toUpperCase(Locale.ROOT);
                String to = cur.group(3).toUpperCase(Locale.ROOT);
                Double out = convertCurrency(ctx, val, from, to);
                if (out != null) return strip(val) + " " + from + " = " + strip(out) + " " + to + " (approx, Sir).";
            }
            Matcher rate = Pattern.compile("^set (?:currency )?rate ([a-z]{3})\\s*(?:to|=)\\s*([a-z]{3})\\s+(\\d+(?:\\.\\d+)?)$", Pattern.CASE_INSENSITIVE).matcher(c);
            if (rate.find()) {
                String from = rate.group(1).toUpperCase(Locale.ROOT);
                String to = rate.group(2).toUpperCase(Locale.ROOT);
                float r = Float.parseFloat(rate.group(3));
                ctx.getSharedPreferences("papy_fx", android.content.Context.MODE_PRIVATE).edit().putFloat(from + "_" + to, r).apply();
                return "Rate set: 1 " + from + " = " + strip(r) + " " + to + ", Sir.";
            }
        } catch (Throwable t) {
            return "Calc failed: " + t.getMessage();
        }
        return null;
    }

    private static String norm(String u) {
        if (u.equals("kilometers")||u.equals("kilometres")) return "km";
        if (u.equals("miles")) return "mi";
        if (u.equals("kilograms")) return "kg";
        if (u.equals("pounds")) return "lbs";
        if (u.equals("celsius")) return "c";
        if (u.equals("fahrenheit")) return "f";
        if (u.equals("meters")||u.equals("metres")) return "m";
        if (u.equals("feet")) return "ft";
        if (u.equals("inches")) return "in";
        if (u.equals("liters")||u.equals("litres")) return "l";
        if (u.equals("gallons")) return "gal";
        return u;
    }

    private static Double convertCurrency(android.content.Context ctx, double v, String from, String to) {
        if (from.equals(to)) return v;
        // user override
        try {
            android.content.SharedPreferences sp = ctx.getSharedPreferences("papy_fx", android.content.Context.MODE_PRIVATE);
            float custom = sp.getFloat(from + "_" + to, -1f);
            if (custom > 0) return v * custom;
            float inv = sp.getFloat(to + "_" + from, -1f);
            if (inv > 0) return v / inv;
        } catch (Throwable ignored) {}
        // rough static rates to USD (approx)
        double fromUsd = usdRate(from);
        double toUsd = usdRate(to);
        if (fromUsd <= 0 || toUsd <= 0) return null;
        double usd = v / fromUsd; // amount in USD
        return usd * toUsd;
    }
    private static double usdRate(String code) {
        // units per 1 USD
        if ("USD".equals(code)) return 1.0;
        if ("EUR".equals(code)) return 0.92;
        if ("GBP".equals(code)) return 0.79;
        if ("NGN".equals(code)) return 1600.0;
        if ("CAD".equals(code)) return 1.36;
        if ("AUD".equals(code)) return 1.52;
        if ("JPY".equals(code)) return 150.0;
        if ("INR".equals(code)) return 83.0;
        if ("GHS".equals(code)) return 13.0;
        if ("KES".equals(code)) return 130.0;
        if ("ZAR".equals(code)) return 18.5;
        return -1;
    }

    private static Double convert(double v, String from, String to) {
        if (from.equals(to)) return v;
        if (from.equals("km") && to.equals("mi")) return v * 0.621371;
        if (from.equals("mi") && to.equals("km")) return v * 1.60934;
        if (from.equals("kg") && to.equals("lbs")) return v * 2.20462;
        if (from.equals("lbs") && to.equals("kg")) return v * 0.453592;
        if (from.equals("c") && to.equals("f")) return v * 9/5 + 32;
        if (from.equals("f") && to.equals("c")) return (v - 32) * 5/9;
        if (from.equals("m") && to.equals("ft")) return v * 3.28084;
        if (from.equals("ft") && to.equals("m")) return v * 0.3048;
        if (from.equals("cm") && to.equals("in")) return v * 0.393701;
        if (from.equals("in") && to.equals("cm")) return v * 2.54;
        if (from.equals("l") && to.equals("gal")) return v * 0.264172;
        if (from.equals("gal") && to.equals("l")) return v * 3.78541;
        return null;
    }

    private static String strip(double v) {
        if (Math.abs(v - Math.round(v)) < 0.0001) return String.valueOf(Math.round(v));
        return String.format(Locale.US, "%.4f", v).replaceAll("0+$", "").replaceAll("\\.$", "");
    }

    // tiny expression evaluator (+ - * / parentheses)
    private static Double eval(String s) {
        try { return new Object() {
            int pos = -1, ch;
            void next() { ch = (++pos < s.length()) ? s.charAt(pos) : -1; }
            boolean eat(int c) { while (ch == ' ') next(); if (ch == c) { next(); return true; } return false; }
            double parse() { next(); double x = parseExpression(); if (pos < s.length()) throw new RuntimeException(); return x; }
            double parseExpression() { double x = parseTerm(); for (;;) { if (eat('+')) x += parseTerm(); else if (eat('-')) x -= parseTerm(); else return x; } }
            double parseTerm() { double x = parseFactor(); for (;;) { if (eat('*')) x *= parseFactor(); else if (eat('/')) x /= parseFactor(); else if (eat('%')) x = x % parseFactor(); else return x; } }
            double parseFactor() { if (eat('+')) return parseFactor(); if (eat('-')) return -parseFactor(); double x; int start = this.pos; if (eat('(')) { x = parseExpression(); eat(')'); } else if ((ch >= '0' && ch <= '9') || ch == '.') { while ((ch >= '0' && ch <= '9') || ch == '.') next(); x = Double.parseDouble(s.substring(start, this.pos)); } else throw new RuntimeException(); return x; }
        }.parse(); } catch (Throwable t) { return null; }
    }
}

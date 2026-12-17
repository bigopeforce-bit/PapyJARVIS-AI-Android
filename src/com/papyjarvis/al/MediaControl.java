package com.papyjarvis.al;

import android.content.Context;
import android.media.AudioManager;
import android.os.SystemClock;
import android.view.KeyEvent;

import java.net.URLEncoder;
import java.util.Locale;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

public final class MediaControl {

    private MediaControl() {}

    public static String handleCommand(Context ctx, String cmd) {
        try {
            if (ctx == null || cmd == null) return null;
            String c = cmd.trim();
            String lc = c.toLowerCase(Locale.ROOT);
            if (lc.isEmpty()) return null;

            // play <query> on <service> (must be checked before plain "play")
            if (lc.startsWith("play ") && (lc.contains(" on spotify") || lc.contains(" on youtube music")
                    || lc.contains(" on youtube") || lc.contains(" on yt music"))) {
                return handlePlayQuery(c);
            }

            if (lc.equals("play") || lc.equals("resume") || lc.equals("resume music")) {
                dispatchMediaKey(ctx, KeyEvent.KEYCODE_MEDIA_PLAY);
                return "Playing, Sir.";
            }
            if (lc.equals("pause") || lc.equals("pause music")) {
                dispatchMediaKey(ctx, KeyEvent.KEYCODE_MEDIA_PAUSE);
                return "Paused, Sir.";
            }
            if (lc.equals("play pause") || lc.equals("play/pause") || lc.equals("toggle music")) {
                dispatchMediaKey(ctx, KeyEvent.KEYCODE_MEDIA_PLAY_PAUSE);
                return "Toggled playback, Sir.";
            }
            if (lc.equals("stop music") || lc.equals("stop") || lc.equals("stop playback")) {
                dispatchMediaKey(ctx, KeyEvent.KEYCODE_MEDIA_STOP);
                return "Music stopped, Sir.";
            }
            if (lc.equals("next song") || lc.equals("next") || lc.equals("skip") || lc.equals("next track")) {
                dispatchMediaKey(ctx, KeyEvent.KEYCODE_MEDIA_NEXT);
                return "Next track, Sir.";
            }
            if (lc.equals("previous song") || lc.equals("previous") || lc.equals("prev")
                    || lc.equals("previous track") || lc.equals("last song") || lc.equals("go back a song")) {
                dispatchMediaKey(ctx, KeyEvent.KEYCODE_MEDIA_PREVIOUS);
                return "Previous track, Sir.";
            }

            // volume commands
            if (lc.equals("volume up") || lc.equals("louder") || lc.equals("turn it up")) {
                return adjustVolume(ctx, AudioManager.ADJUST_RAISE, "Volume up, Sir.");
            }
            if (lc.equals("volume down") || lc.equals("quieter") || lc.equals("turn it down")) {
                return adjustVolume(ctx, AudioManager.ADJUST_LOWER, "Volume down, Sir.");
            }
            if (lc.equals("mute") || lc.equals("silence")) {
                return setMute(ctx, true);
            }
            if (lc.equals("unmute")) {
                return setMute(ctx, false);
            }

            // "volume 50", "set volume to 50", "volume to 50"
            int vol = parseVolume(lc);
            if (vol >= 0) {
                return setVolume(ctx, vol);
            }

            // "play <query>" generic (no service named) -> youtube music search by default? No, be conservative.
            // Only handle explicit "play X on spotify/youtube..." as requested. But also "play <query> on youtube music"
            // was covered above. If user says just "play daft punk on youtube" also covered.
            if (lc.startsWith("play ") && lc.length() > 5) {
                // If it looks like a search request with "on ..." but service unknown, still try to route.
                String rest = c.substring(5).trim();
                if (rest.toLowerCase(Locale.ROOT).startsWith("on ")) return null; // malformed
                // If no service specified but it's clearly a "play X" media query, we can open YouTube search.
                // Only trigger when it has more than a single word or contains common cue "song"/"music".
                // To avoid stealing non-media "play ..." commands, require a media-ish hint.
                String restLc = rest.toLowerCase(Locale.ROOT);
                if (restLc.contains("song") || restLc.contains("music") || restLc.contains("album")
                        || restLc.contains("playlist") || restLc.contains("artist")) {
                    return "OPEN_URL:https://music.youtube.com/search?q=" + enc(rest);
                }
            }

            return null;
        } catch (Throwable t) {
            return "Media command failed, Sir: " + safeMsg(t);
        }
    }

    private static String handlePlayQuery(String cmd) {
        try {
            String lc = cmd.toLowerCase(Locale.ROOT);
            String service = null;
            String query = null;

            int onSpotify = lc.lastIndexOf(" on spotify");
            int onYtMusic = lc.lastIndexOf(" on youtube music");
            int onYtMusic2 = lc.lastIndexOf(" on yt music");
            int onYoutube = lc.lastIndexOf(" on youtube");

            int idx = -1;
            if (onYtMusic >= 0) { idx = onYtMusic; service = "youtube_music"; }
            else if (onYtMusic2 >= 0) { idx = onYtMusic2; service = "youtube_music"; }
            else if (onSpotify >= 0) { idx = onSpotify; service = "spotify"; }
            else if (onYoutube >= 0) { idx = onYoutube; service = "youtube"; }

            if (idx <= 5) return null;
            query = cmd.substring(5, idx).trim(); // after "play "
            if (query.isEmpty()) return "What should I play, Sir?";

            String url;
            if ("spotify".equals(service)) {
                url = "https://open.spotify.com/search/" + enc(query);
            } else if ("youtube".equals(service)) {
                url = "https://www.youtube.com/results?search_query=" + enc(query);
            } else {
                url = "https://music.youtube.com/search?q=" + enc(query);
            }
            return "OPEN_URL:" + url;
        } catch (Throwable t) {
            return "Couldn't build that play request, Sir.";
        }
    }

    private static void dispatchMediaKey(Context ctx, int keyCode) {
        try {
            AudioManager am = (AudioManager) ctx.getSystemService(Context.AUDIO_SERVICE);
            if (am == null) return;
            long now = SystemClock.uptimeMillis();
            KeyEvent down = new KeyEvent(now, now, KeyEvent.ACTION_DOWN, keyCode, 0);
            KeyEvent up = new KeyEvent(now, now + 50, KeyEvent.ACTION_UP, keyCode, 0);
            am.dispatchMediaKeyEvent(down);
            am.dispatchMediaKeyEvent(up);
        } catch (Throwable ignored) {}
    }

    private static String adjustVolume(Context ctx, int direction, String okMsg) {
        try {
            AudioManager am = (AudioManager) ctx.getSystemService(Context.AUDIO_SERVICE);
            if (am == null) return "Audio service unavailable, Sir.";
            am.adjustStreamVolume(AudioManager.STREAM_MUSIC, direction, AudioManager.FLAG_SHOW_UI);
            return okMsg;
        } catch (Throwable t) {
            return "Couldn't adjust volume, Sir.";
        }
    }

    private static String setMute(Context ctx, boolean mute) {
        try {
            AudioManager am = (AudioManager) ctx.getSystemService(Context.AUDIO_SERVICE);
            if (am == null) return "Audio service unavailable, Sir.";
            // adjustStreamVolume with ADJUST_MUTE/UNMUTE works across API levels; on newer APIs it may be no-op
            // but also try setStreamVolume to 0 as fallback for mute.
            if (mute) {
                try {
                    am.adjustStreamVolume(AudioManager.STREAM_MUSIC, AudioManager.ADJUST_MUTE, AudioManager.FLAG_SHOW_UI);
                } catch (Throwable ignored) {
                    am.setStreamVolume(AudioManager.STREAM_MUSIC, 0, AudioManager.FLAG_SHOW_UI);
                }
                return "Muted, Sir.";
            } else {
                try {
                    am.adjustStreamVolume(AudioManager.STREAM_MUSIC, AudioManager.ADJUST_UNMUTE, AudioManager.FLAG_SHOW_UI);
                } catch (Throwable ignored) {
                    int max = am.getStreamMaxVolume(AudioManager.STREAM_MUSIC);
                    am.setStreamVolume(AudioManager.STREAM_MUSIC, Math.max(1, max / 5), AudioManager.FLAG_SHOW_UI);
                }
                return "Unmuted, Sir.";
            }
        } catch (Throwable t) {
            return "Couldn't change mute state, Sir.";
        }
    }

    private static String setVolume(Context ctx, int percent) {
        try {
            AudioManager am = (AudioManager) ctx.getSystemService(Context.AUDIO_SERVICE);
            if (am == null) return "Audio service unavailable, Sir.";
            int max = am.getStreamMaxVolume(AudioManager.STREAM_MUSIC);
            int target = (int) Math.round((percent / 100.0) * max);
            if (target < 0) target = 0;
            if (target > max) target = max;
            am.setStreamVolume(AudioManager.STREAM_MUSIC, target, AudioManager.FLAG_SHOW_UI);
            return "Volume set to " + percent + " percent, Sir.";
        } catch (Throwable t) {
            return "Couldn't set volume, Sir.";
        }
    }

    private static int parseVolume(String lc) {
        try {
            Pattern p = Pattern.compile("(?:set\\s+)?volume(?:\\s+to)?\\s+(\\d{1,3})(?:\\s*percent|%)?");
            Matcher m = p.matcher(lc);
            if (m.find()) {
                int v = Integer.parseInt(m.group(1));
                if (v >= 0 && v <= 100) return v;
            }
            return -1;
        } catch (Throwable t) {
            return -1;
        }
    }

    private static String enc(String s) {
        try {
            return URLEncoder.encode(s, "UTF-8");
        } catch (Throwable t) {
            return s.replace(" ", "+");
        }
    }

    private static String safeMsg(Throwable t) {
        if (t == null) return "unknown error";
        String m = t.getMessage();
        return (m == null || m.isEmpty()) ? t.getClass().getSimpleName() : m;
    }
}

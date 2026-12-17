package com.liav.remotefix;

import android.content.Context;
import android.content.Intent;
import android.content.SharedPreferences;
import android.view.KeyEvent;

import java.util.ArrayList;
import java.util.List;

/** What each remote button should do.
 *  The key service runs in its own process (":keys", so the settings screen's WebView can never slow the remote down),
 *  so state is split by writer:
 *   - "rules" — written only by the settings screen: "k<keycode>" = "block" | "app:<package>", "open:<pkg>" = "<pkg>"
 *   - "seen"  — written only by the key service: "list" = codes pressed so far ("," separated)
 *  Both are opened with MODE_MULTI_PROCESS, which re-reads the file when the other process changed it. */
final class Rules {
    static final String PREFS = "rules", SEEN = "seen";
    static final String ACTION_KEY = "com.liav.remotefix.KEY";
    static final String ACTION_LEARN = "com.liav.remotefix.LEARN";

    /** Service process only: true while the settings screen is open (keys are just recorded then). */
    static volatile boolean learning = false;

    private Rules() {}

    @SuppressWarnings("deprecation")
    static SharedPreferences prefs(Context c) { return c.getSharedPreferences(PREFS, Context.MODE_MULTI_PROCESS); }

    @SuppressWarnings("deprecation")
    private static SharedPreferences seenPrefs(Context c) { return c.getSharedPreferences(SEEN, Context.MODE_MULTI_PROCESS); }

    /** settings screen → service: start / stop learning */
    static void setLearning(Context c, boolean on) {
        c.sendBroadcast(new Intent(ACTION_LEARN).setPackage(c.getPackageName()).putExtra("on", on));
    }

    /** Navigation keys can never be blocked — otherwise the remote could lock you out of the TV. */
    static boolean isProtected(int code) {
        switch (code) {
            case KeyEvent.KEYCODE_DPAD_UP: case KeyEvent.KEYCODE_DPAD_DOWN:
            case KeyEvent.KEYCODE_DPAD_LEFT: case KeyEvent.KEYCODE_DPAD_RIGHT:
            case KeyEvent.KEYCODE_DPAD_CENTER: case KeyEvent.KEYCODE_ENTER:
            case KeyEvent.KEYCODE_BACK: case KeyEvent.KEYCODE_HOME:
                return true;
            default:
                return false;
        }
    }

    static boolean isDigit(int code) {
        return (code >= KeyEvent.KEYCODE_0 && code <= KeyEvent.KEYCODE_9)
            || (code >= KeyEvent.KEYCODE_NUMPAD_0 && code <= KeyEvent.KEYCODE_NUMPAD_9);
    }

    /** "Pause" switch on the screen: while on, every button acts normal (rules are kept for later) */
    static boolean paused(Context c) { return prefs(c).getBoolean("paused", false); }

    static void setPaused(Context c, boolean on) { prefs(c).edit().putBoolean("paused", on).commit(); }

    /** null = leave the button alone */
    static String ruleFor(Context c, int code) {
        if (isProtected(code)) return null;
        SharedPreferences p = prefs(c);
        String r = p.getString("k" + code, null);
        if (r != null) return r;
        if (isDigit(code) && p.getBoolean("digits", false)) return "block";
        return null;
    }

    static void setRule(Context c, int code, String rule) {
        SharedPreferences.Editor e = prefs(c).edit();
        if (rule == null) e.remove("k" + code); else e.putString("k" + code, rule);
        e.commit(); // written now, so the key service sees it on the very next press
    }

    static List<Integer> seen(Context c) {
        List<Integer> out = new ArrayList<>();
        String s = seenPrefs(c).getString("list", null);
        if (s == null) s = prefs(c).getString("seen", ""); // older versions kept it in "rules"
        for (String x : s.split(",")) if (!x.isEmpty()) out.add(Integer.parseInt(x));
        return out;
    }

    /** service only. Returns true when this is the first time we see the button. */
    static boolean markSeen(Context c, int code) {
        List<Integer> all = seen(c);
        if (all.contains(code)) return false;
        all.add(0, code);
        StringBuilder b = new StringBuilder();
        for (int x : all) b.append(x).append(',');
        seenPrefs(c).edit().putString("list", b.toString()).apply();
        return true;
    }

    static String label(int code) {
        if (code == KeyEvent.KEYCODE_UNKNOWN) return "Unknown button"; // a button the firmware gives no code
        String nm = Remote.name(code);
        if (nm != null) return nm;
        String s = KeyEvent.keyCodeToString(code);
        return s.startsWith("KEYCODE_") ? s.substring(8) : s;
    }

    // ---------- app redirects: "when <from> opens, open <to> instead" — stored as "open:<from>" = "<to>" ----------
    static String redirectFor(Context c, String from) { return from == null ? null : prefs(c).getString("open:" + from, null); }

    static void setRedirect(Context c, String from, String to) {
        SharedPreferences.Editor e = prefs(c).edit();
        if (to == null) e.remove("open:" + from); else e.putString("open:" + from, to);
        e.commit();
    }

    static List<String[]> redirects(Context c) {
        List<String[]> out = new ArrayList<>();
        for (java.util.Map.Entry<String, ?> e : prefs(c).getAll().entrySet()) {
            if (e.getKey().startsWith("open:")) out.add(new String[] { e.getKey().substring(5), String.valueOf(e.getValue()) });
        }
        return out;
    }
}

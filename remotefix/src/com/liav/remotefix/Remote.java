package com.liav.remotefix;

import android.view.KeyEvent;

/** The buttons of the TiVo Stream 4K remote (Vendor_0471_Product_1207.kl) and the Google TV Streamer remote;
 *  the screen only shows the ones the connected remote really has (MainActivity.remoteKeys),
 *  so every button shows up in the list before it is ever pressed. */
final class Remote {
    private Remote() {}

    /** { Android key name (without KEYCODE_), English label (the page translates it, assets/i18n.js), group, icon }. */
    static final String[][] BUTTONS = {
        { "1", "1", "digits", "1" }, { "2", "2", "digits", "2" }, { "3", "3", "digits", "3" }, { "4", "4", "digits", "4" }, { "5", "5", "digits", "5" },
        { "6", "6", "digits", "6" }, { "7", "7", "digits", "7" }, { "8", "8", "digits", "8" }, { "9", "9", "digits", "9" }, { "0", "0", "digits", "0" },
        { "STEM_1", "Netflix", "special", "N" },
        { "NES_SHORTCUT_10", "Special shortcut", "special", "★" },
        { "DVR", "Recordings / TiVo", "special", "⏺" },
        { "ASSIST", "Google Assistant", "special", "🎤" },
        { "ALL_APPS", "All apps", "special", "▦" },
        // Google TV Streamer remote (Vendor_18d1_Product_9451.kl): YouTube, Netflix and its own extra button
        { "BUTTON_3", "YouTube", "special", "▶" }, { "BUTTON_4", "Netflix (Google)", "special", "N" }, { "MACRO_1", "Google extra button", "special", "☆" },
        { "GUIDE", "Channel guide", "media", "☰" },
        { "INFO", "Info", "media", "ⓘ" },
        { "MEDIA_PLAY_PAUSE", "Play / Pause", "media", "⏯" },
        { "MEDIA_SKIP_FORWARD", "Skip forward", "media", "⏭" },
        { "CHANNEL_UP", "Channel +", "media", "⌃" }, { "CHANNEL_DOWN", "Channel −", "media", "⌄" },
        { "PAGE_UP", "Page up", "media", "⇞" },
        { "VOLUME_UP", "Volume +", "media", "🔊" }, { "VOLUME_DOWN", "Volume −", "media", "🔉" }, { "VOLUME_MUTE", "Mute", "media", "🔇" },
        { "DPAD_UP", "Up", "nav", "▲" }, { "DPAD_DOWN", "Down", "nav", "▼" }, { "DPAD_LEFT", "Left", "nav", "◀" }, { "DPAD_RIGHT", "Right", "nav", "▶" },
        { "DPAD_CENTER", "OK", "nav", "●" }, { "BACK", "Back", "nav", "↩" }, { "HOME", "Home", "nav", "⌂" },
    };

    /** Buttons whose press never reaches apps and can't be watched. None left: the Netflix button (STEM_1) is
     *  picked up from the system log (see KeyService.startLogWatch), so it is edited like any other button. */
    static boolean systemHandled(int code) { return false; }

    static int code(String name) {
        int c = KeyEvent.keyCodeFromString("KEYCODE_" + name);
        if (c != KeyEvent.KEYCODE_UNKNOWN) return c;
        return name.equals("NES_SHORTCUT_10") ? 5124 : KeyEvent.KEYCODE_UNKNOWN;
    }

    static String[] info(int code) {
        if (code == KeyEvent.KEYCODE_UNKNOWN) return null; // MACRO_1 has no code before Android 14 (the TiVo) and reads as 0
        for (String[] b : BUTTONS) if (code(b[0]) == code) return b;
        return null;
    }

    static String name(int code) {
        String[] b = info(code);
        return b == null ? null : b[1];
    }
}

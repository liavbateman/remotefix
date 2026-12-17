package com.liav.remotefix;

import android.app.Activity;
import android.content.BroadcastReceiver;
import android.content.ComponentName;
import android.content.Context;
import android.content.Intent;
import android.content.IntentFilter;
import android.content.pm.PackageManager;
import android.content.pm.ResolveInfo;
import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.drawable.Drawable;
import android.os.Build;
import android.os.Bundle;
import android.provider.Settings;
import android.util.Base64;
import android.util.Log;
import android.view.InputDevice;
import android.webkit.JavascriptInterface;
import android.webkit.WebView;

import org.json.JSONArray;
import org.json.JSONException;
import org.json.JSONObject;

import java.io.ByteArrayOutputStream;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;

/** The settings screen is HTML (assets/index.html) — the same page runs on a PC browser with assets/mock.js,
 *  so the design can be edited and previewed there. This activity only hosts it and exposes `Android.*` to it. */
public class MainActivity extends Activity {
    private WebView web;

    private final BroadcastReceiver onKey = new BroadcastReceiver() {
        @Override public void onReceive(Context c, Intent i) {
            int code = i.getIntExtra("code", -1);
            web.evaluateJavascript("window.onRemoteKey && window.onRemoteKey(" + code + ")", null);
        }
    };

    @Override
    protected void onCreate(Bundle b) {
        super.onCreate(b);
        web = new WebView(this);
        web.setBackgroundColor(0xFF0D0A2E);
        web.getSettings().setJavaScriptEnabled(true);
        web.getSettings().setDomStorageEnabled(true);
        web.addJavascriptInterface(new Bridge(), "Android");
        web.loadUrl("file:///android_asset/index.html");
        setContentView(web);
        web.requestFocus();
    }

    @Override protected void onResume() {
        super.onResume();
        Rules.setLearning(this, true);
        IntentFilter f = new IntentFilter(Rules.ACTION_KEY);
        if (Build.VERSION.SDK_INT >= 33) registerReceiver(onKey, f, Context.RECEIVER_NOT_EXPORTED);
        else registerReceiver(onKey, f);
        web.evaluateJavascript("window.refresh && window.refresh()", null);
    }

    @Override protected void onPause() {
        super.onPause();
        Rules.setLearning(this, false);
        unregisterReceiver(onKey);
    }

    /** Back closes an open dialog in the page first; only then leaves the app. */
    @Override public void onBackPressed() {
        web.evaluateJavascript("window.onBack ? window.onBack() : false", v -> { if (!"true".equals(v)) finish(); });
    }

    private boolean serviceOn() {
        String on = Settings.Secure.getString(getContentResolver(), Settings.Secure.ENABLED_ACCESSIBILITY_SERVICES);
        return on != null && on.contains(new ComponentName(this, KeyService.class).flattenToString());
    }

    private String appName(String pkg) {
        try {
            PackageManager pm = getPackageManager();
            return pm.getApplicationLabel(pm.getApplicationInfo(pkg, 0)).toString();
        } catch (PackageManager.NameNotFoundException e) { return pkg; }
    }

    private static String iconData(Drawable d) {
        Bitmap bmp = Bitmap.createBitmap(96, 96, Bitmap.Config.ARGB_8888);
        Canvas c = new Canvas(bmp);
        d.setBounds(0, 0, 96, 96);
        d.draw(c);
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        bmp.compress(Bitmap.CompressFormat.PNG, 100, out);
        return "data:image/png;base64," + Base64.encodeToString(out.toByteArray(), Base64.NO_WRAP);
    }

    /** Keys that the remote paired with this device can send, from its key layout: only external input devices (the
     *  Bluetooth remote), not built-in keypads, CEC or Google's virtual remotes. Empty if no remote is connected. */
    private Set<Integer> remoteKeys(List<Integer> candidates) {
        int[] codes = new int[candidates.size()];
        for (int i = 0; i < codes.length; i++) codes[i] = candidates.get(i);
        Set<Integer> out = new HashSet<>();
        for (int id : InputDevice.getDeviceIds()) {
            InputDevice d = InputDevice.getDevice(id);
            if (d == null || d.isVirtual() || Build.VERSION.SDK_INT < 29 || !d.isExternal()) continue; // built-in keypads, CEC
            // Google's virtual-remote / virtual-search (phone remote app, vendor 18d1 product 0100) claim digits, F-keys...
            if (d.getVendorId() == 0x18d1 && d.getProductId() == 0x0100) continue;
            if (d.getKeyboardType() == InputDevice.KEYBOARD_TYPE_ALPHABETIC) continue; // a real keyboard has every key
            boolean[] has = d.hasKeys(codes);
            for (int i = 0; i < codes.length; i++) if (has[i]) out.add(codes[i]);
        }
        Log.d("RemoteFix", "keys on the remote: " + out);
        return out;
    }

    /** What the page can call. Everything goes in and out as JSON strings. */
    private class Bridge {
        @JavascriptInterface public String state() throws JSONException {
            JSONObject o = new JSONObject();
            o.put("serviceOn", serviceOn());
            o.put("paused", Rules.paused(MainActivity.this));
            o.put("lang", Rules.prefs(MainActivity.this).getString("lang", ""));   // "" = follow the TV's language
            // without READ_LOGS (granted once over adb) the Netflix and mic buttons cannot be caught
            o.put("logsOk", checkSelfPermission(android.Manifest.permission.READ_LOGS) == PackageManager.PERMISSION_GRANTED);
            List<Integer> seen = Rules.seen(MainActivity.this);
            Set<Integer> codes = new LinkedHashSet<>();
            // only the buttons this device's remote really has (a Google TV remote has no digits), plus any pressed so far
            List<Integer> all = new ArrayList<>();
            for (String[] btn : Remote.BUTTONS) { int c = Remote.code(btn[0]); if (c != 0) all.add(c); }
            Set<Integer> onRemote = remoteKeys(all);
            for (int c : all) if (onRemote.isEmpty() || onRemote.contains(c) || Rules.isProtected(c) || seen.contains(c)) codes.add(c);
            codes.addAll(seen);
            JSONArray keys = new JSONArray();
            for (int c : codes) {
                String[] info = Remote.info(c);
                JSONObject k = new JSONObject();
                k.put("code", c);
                k.put("label", Rules.label(c));
                k.put("group", info == null ? "other" : info[2]);
                k.put("icon", info == null ? "•" : info[3]);
                k.put("rule", Rules.ruleFor(MainActivity.this, c) == null ? JSONObject.NULL : Rules.ruleFor(MainActivity.this, c));
                k.put("seen", seen.contains(c));
                k.put("protected", Rules.isProtected(c));
                k.put("system", Remote.systemHandled(c));
                keys.put(k);
            }
            o.put("keys", keys);
            JSONArray reds = new JSONArray();
            for (String[] r : Rules.redirects(MainActivity.this)) {
                reds.put(new JSONObject().put("from", r[0]).put("fromName", appName(r[0])).put("to", r[1]).put("toName", appName(r[1])));
            }
            o.put("redirects", reds);
            return o.toString();
        }

        @JavascriptInterface public String apps() throws JSONException {
            PackageManager pm = getPackageManager();
            List<String> pkgs = new ArrayList<>();
            JSONArray out = new JSONArray();
            for (String cat : new String[] { Intent.CATEGORY_LEANBACK_LAUNCHER, Intent.CATEGORY_LAUNCHER }) {
                for (ResolveInfo r : pm.queryIntentActivities(new Intent(Intent.ACTION_MAIN).addCategory(cat), 0)) {
                    String p = r.activityInfo.packageName;
                    if (pkgs.contains(p) || p.equals(getPackageName())) continue;
                    pkgs.add(p);
                    out.put(new JSONObject().put("pkg", p).put("name", r.loadLabel(pm).toString()).put("icon", iconData(r.loadIcon(pm))));
                }
            }
            return out.toString();
        }

        /** codes = JSON array of key codes; rule = "block" | "app:<pkg>" | "" (normal) */
        @JavascriptInterface public void setRule(String codes, String rule) throws JSONException {
            // the old "all digits" switch becomes per-button blocks, so turning it off below unblocks nothing
            if (Rules.prefs(MainActivity.this).getBoolean("digits", false)) {
                for (int d = 0; d <= 9; d++) {
                    int c = Remote.code(String.valueOf(d));
                    if (Rules.prefs(MainActivity.this).getString("k" + c, null) == null) Rules.setRule(MainActivity.this, c, "block");
                }
            }
            JSONArray a = new JSONArray(codes);
            for (int i = 0; i < a.length(); i++) {
                int c = a.getInt(i);
                if (!Rules.isProtected(c)) Rules.setRule(MainActivity.this, c, rule.isEmpty() ? null : rule);
            }
            Rules.prefs(MainActivity.this).edit().putBoolean("digits", false).commit(); // per-button rules replace the old switch
        }

        @JavascriptInterface public void setRedirect(String from, String to) {
            Rules.setRedirect(MainActivity.this, from, to.isEmpty() ? null : to);
        }

        @JavascriptInterface public void setPaused(boolean on) { Rules.setPaused(MainActivity.this, on); }

        /** the screen's language: "en", "he", "es"… or "" for the TV's own language */
        @JavascriptInterface public void setLang(String lang) { Rules.prefs(MainActivity.this).edit().putString("lang", lang).commit(); }

        @JavascriptInterface public String version() {
            try { return getPackageManager().getPackageInfo(getPackageName(), 0).versionName; } catch (PackageManager.NameNotFoundException e) { return ""; }
        }

        /** "try it now" in the editor: open the app this button is set to */
        @JavascriptInterface public void openApp(String pkg) { KeyService.launch(MainActivity.this, pkg); }

        @JavascriptInterface public void openAccessibility() {
            startActivity(new Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS));
        }
    }
}

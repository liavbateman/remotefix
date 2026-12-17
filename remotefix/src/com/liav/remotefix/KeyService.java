package com.liav.remotefix;

import android.accessibilityservice.AccessibilityService;
import android.app.ActivityManager;
import android.content.BroadcastReceiver;
import android.content.IntentFilter;
import android.content.Context;
import android.content.Intent;
import android.content.pm.PackageManager;
import android.os.Build;
import android.os.Handler;
import android.os.Looper;
import android.os.SystemClock;
import android.util.Log;
import android.util.SparseLongArray;
import android.view.KeyEvent;
import android.view.accessibility.AccessibilityEvent;

import java.io.BufferedReader;
import java.io.InputStreamReader;

/** Sees every remote button before apps do: records it, then blocks it or opens another app according to Rules.
 *  The Netflix button never reaches onKeyEvent (TiVo turns it into a NETFLIX_KEY_START intent below the accessibility
 *  layer). With READ_LOGS granted over adb, a log watcher spots that intent and treats it as a normal press of STEM_1.
 *  The mic button is the same: the remote's BLE service starts the Google Assistant itself, so the press is spotted in
 *  the log ("Assistant has been requested") and the Assistant screen is closed with Back when it shows up.
 *  Also watches which app comes to the front, for "when <app> opens, open <other app> instead"; the replaced app is
 *  closed in the background afterwards.
 *  No full-screen cover any more (v10): an opaque overlay that is never lifted hides the whole TV. */
public class KeyService extends AccessibilityService {
    private static final String TAG = "RemoteFix";
    private static final String ASSISTANT = "com.google.android.katniss";
    private final Handler ui = new Handler(Looper.getMainLooper());
    private long lastRedirect = 0;
    private volatile boolean watching;
    private final SparseLongArray lastSystemKey = new SparseLongArray();
    /** until this time, the Assistant screen is closed as soon as it shows up */
    private long closeAssistantUntil = 0;

    /** the settings screen (another process) tells us when it opens and closes */
    private final BroadcastReceiver onLearn = new BroadcastReceiver() {
        @Override public void onReceive(Context c, Intent i) { Rules.learning = i.getBooleanExtra("on", false); }
    };

    /** Runs on this process's main thread for every remote press, and Android holds the press until it returns:
     *  it must stay fast, or a held key turns into auto-repeated double/triple presses all over the TV. */
    @Override
    protected boolean onKeyEvent(KeyEvent e) {
        long t0 = SystemClock.uptimeMillis();
        try {
            return handleKey(e);
        } catch (RuntimeException ex) {
            Log.e(TAG, "key " + e.getKeyCode(), ex);
            return false; // never eat a key because of our own bug
        } finally {
            long ms = SystemClock.uptimeMillis() - t0;
            if (ms > 30) Log.w(TAG, "slow key " + e.getKeyCode() + ": " + ms + "ms");
        }
    }

    private boolean handleKey(KeyEvent e) {
        int code = e.getKeyCode();
        if (e.getAction() == KeyEvent.ACTION_DOWN && e.getRepeatCount() == 0) {
            Rules.markSeen(this, code);
            sendBroadcast(new Intent(Rules.ACTION_KEY).setPackage(getPackageName()).putExtra("code", code));
        }
        // while the settings screen is open, buttons are only learned (navigation still works)
        if (Rules.learning) return !Rules.isProtected(code);
        if (Rules.paused(this)) return false;

        String rule = Rules.ruleFor(this, code);
        if (rule == null) return false;
        // start the app after onKeyEvent has returned: startActivity takes 40-70 ms and the press is held until we return
        if (rule.startsWith("app:") && e.getAction() == KeyEvent.ACTION_UP) { String pkg = rule.substring(4); ui.post(() -> launch(this, pkg)); }
        return true; // "block" and "app:" both swallow the original button
    }

    @Override
    public void onAccessibilityEvent(AccessibilityEvent ev) {
        if (ev.getEventType() != AccessibilityEvent.TYPE_WINDOW_STATE_CHANGED || ev.getPackageName() == null) return;
        String pkg = ev.getPackageName().toString();
        if (pkg.equals(ASSISTANT) && SystemClock.elapsedRealtime() < closeAssistantUntil) {
            closeAssistantUntil = 0;
            performGlobalAction(GLOBAL_ACTION_BACK);
            Log.d(TAG, "closed the Assistant");
            return;
        }
        if (Rules.learning) return;
        if (Rules.paused(this)) return;
        String to = Rules.redirectFor(this, pkg);
        if (to == null || to.equals(pkg)) return;
        long now = SystemClock.elapsedRealtime();
        if (now - lastRedirect < 1500) return; // one redirect per press
        lastRedirect = now;
        Log.d(TAG, "redirect " + pkg + " -> " + to);
        launch(this, to);
        // close the replaced app so it doesn't keep running in the background
        ui.postDelayed(() -> {
            ((ActivityManager) getSystemService(ACTIVITY_SERVICE)).killBackgroundProcesses(pkg);
            Log.d(TAG, "closed " + pkg);
        }, 1500);
    }

    static void launch(Context c, String pkg) {
        PackageManager pm = c.getPackageManager();
        Intent i = pm.getLeanbackLaunchIntentForPackage(pkg);
        if (i == null) i = pm.getLaunchIntentForPackage(pkg);
        if (i == null) return;
        i.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_RESET_TASK_IF_NEEDED);
        c.startActivity(i);
    }

    // ---------- system-handled buttons, seen through the log ----------
    @Override protected void onServiceConnected() {
        // Android 13+ (the Google TV Streamer) refuses a receiver without this flag; the TiVo (Android 12) has none
        IntentFilter f = new IntentFilter(Rules.ACTION_LEARN);
        if (Build.VERSION.SDK_INT >= 33) registerReceiver(onLearn, f, Context.RECEIVER_NOT_EXPORTED);
        else registerReceiver(onLearn, f);
        startLogWatch();
    }

    @Override public boolean onUnbind(Intent intent) {
        watching = false;
        try { unregisterReceiver(onLearn); } catch (RuntimeException ignored) {}
        return super.onUnbind(intent);
    }

    /** needs: adb shell pm grant com.liav.remotefix android.permission.READ_LOGS (without it logcat shows nothing) */
    private void startLogWatch() {
        if (watching) return;
        watching = true;
        new Thread(() -> {
            while (watching) {
                try {
                    Process p = Runtime.getRuntime().exec(new String[] { "logcat", "-v", "brief", "-T", "1",
                        "ActivityTaskManager:I", "AtvRemote.BleRemoteDevice:I", "*:S" });
                    BufferedReader r = new BufferedReader(new InputStreamReader(p.getInputStream()));
                    r.readLine(); // -T 1 replays the last old line first: skip it
                    String line;
                    while (watching && (line = r.readLine()) != null) {
                        if (line.contains("act=com.netflix.action.NETFLIX_KEY_START")) ui.post(() -> systemKey(Remote.code("STEM_1")));
                        else if (line.contains("Assistant has been requested")) ui.post(() -> systemKey(KeyEvent.KEYCODE_ASSIST));
                    }
                    p.destroy();
                } catch (Exception e) { Log.w(TAG, "log watch: " + e); }
                SystemClock.sleep(2000);
            }
        }, "RemoteFix-logwatch").start();
    }

    /** a button the system handled itself: learn it, then apply its rule like any other button */
    private void systemKey(int code) {
        long now = SystemClock.elapsedRealtime();
        if (now - lastSystemKey.get(code) < 800) return;
        lastSystemKey.put(code, now);
        Log.d(TAG, "system key " + code);
        Rules.markSeen(this, code);
        sendBroadcast(new Intent(Rules.ACTION_KEY).setPackage(getPackageName()).putExtra("code", code));
        // while learning, the Assistant is closed too, so the capture screen stays in front
        if (!Rules.learning && Rules.paused(this)) return;
        String rule = Rules.learning ? "block" : Rules.ruleFor(this, code);
        if (rule == null) return;
        if (code == KeyEvent.KEYCODE_ASSIST) closeAssistantUntil = now + 3000;
        if (!Rules.learning && rule.startsWith("app:")) launch(this, rule.substring(4));
        // "block": Netflix opens nothing (it is disabled on the TV), and the Assistant is closed when it shows up
    }

    @Override public void onInterrupt() {}
}

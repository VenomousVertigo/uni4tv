package local.uni4tv;

import android.app.AlertDialog;
import android.content.ActivityNotFoundException;
import android.content.Context;
import android.content.Intent;
import android.content.pm.PackageInfo;
import android.content.pm.PackageManager;
import android.os.Build;
import android.os.Handler;
import android.os.Looper;
import android.os.SystemClock;
import android.util.Log;
import android.widget.Toast;

import java.io.ByteArrayOutputStream;
import java.io.File;
import java.io.FileOutputStream;
import java.io.IOException;
import java.io.OutputStream;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;

import org.json.JSONArray;
import org.json.JSONObject;

/**
 * Opens an app that is published on GitHub, and installs it when it is missing. An app with fallbacks
 * (SmartTube) is also updated when it closes right after starting, and if that doesn't help, one of the
 * fallbacks opens.
 *
 * Another app can't be watched from here, so "closes right after starting" means that the home screen
 * is back within a few seconds.
 */
final class PlayerApp {
    private static final String TAG = "uni4tv";
    private static final long TOO_SOON_MS = 12_000;
    private static final long INSTALL_WAIT_MS = 60_000;
    private static final int MAX_BYTES = 100 * 1024 * 1024;

    /** Set by Updater when Android has finished with the install, well or not. */
    static volatile boolean installDone;

    private final MainActivity activity;
    private final Handler handler = new Handler(Looper.getMainLooper());
    private AlertDialog message;
    private Tile tile;
    private long openedAt;
    private boolean repaired;
    private boolean installing;
    /** Goes up when a repair ends, so that a late answer from its thread is ignored. */
    private int run;

    PlayerApp(MainActivity activity) {
        this.activity = activity;
    }

    void open(Tile app) {
        if (message != null) return;
        tile = app;
        repaired = false;
        if (!launch(app.packages.get(0))) repair();
    }

    /** Call when the home screen is in front again. True while this is still busy. */
    boolean onReturn() {
        if (message != null) {
            if (installing) waitForInstall(SystemClock.elapsedRealtime() + INSTALL_WAIT_MS);
            return true;
        }
        if (openedAt == 0) return false;
        boolean tooSoon = SystemClock.elapsedRealtime() - openedAt < TOO_SOON_MS;
        openedAt = 0;
        if (!tooSoon || tile.fallback.isEmpty()) return false;
        Log.w(TAG, tile.name + " closed right after starting");
        if (repaired) openFallback();
        else repair();
        return true;
    }

    void stop() {
        run++;
        handler.removeCallbacksAndMessages(null);
        if (message != null) message.dismiss();
        message = null;
    }

    private void repair() {
        repaired = true;
        installing = false;
        int mine = ++run;
        message = new AlertDialog.Builder(activity)
                .setMessage(activity.getString(R.string.checking_app, tile.name))
                .setOnCancelListener(dialog -> retry()) // Back skips the update
                .show();
        Context context = activity.getApplicationContext();
        Tile app = tile;
        new Thread(() -> {
            boolean started = false;
            try {
                File apk = newVersion(context, app, () -> handler.post(() -> {
                    if (mine == run) message.setMessage(activity.getString(R.string.updating_app, app.name));
                }));
                if (apk != null && mine == run) {
                    handler.post(() -> {
                        if (mine == run) installing = true;
                    });
                    installDone = false;
                    Updater.commit(context, apk, app.packages.get(0));
                    started = true;
                }
                if (apk != null) apk.delete(); // Android has its own copy by now
            } catch (Exception e) {
                Log.w(TAG, "Could not update " + app.name, e);
            }
            boolean wait = started;
            handler.post(() -> {
                if (mine != run) return;
                if (wait) waitForInstall(SystemClock.elapsedRealtime() + INSTALL_WAIT_MS);
                else retry();
            });
        }, "player-update").start();
    }

    private void waitForInstall(long until) {
        handler.removeCallbacksAndMessages(null);
        // While Android's prompt covers the home screen, onReturn starts this again with the full time.
        if (!MainActivity.isOpen()) return;
        if (installDone || SystemClock.elapsedRealtime() > until) retry();
        else handler.postDelayed(() -> waitForInstall(until), 500);
    }

    private void retry() {
        stop();
        if (!launch(tile.packages.get(0))) openFallback();
    }

    private void openFallback() {
        openedAt = 0;
        for (String app : tile.fallback) {
            if (!launch(app)) continue;
            openedAt = 0;
            Log.w(TAG, "Opened " + app + " instead of " + tile.name);
            Toast.makeText(activity, activity.getString(R.string.using_fallback, tile.name), Toast.LENGTH_LONG).show();
            return;
        }
        Toast.makeText(activity, activity.getString(R.string.no_app, tile.name), Toast.LENGTH_LONG).show();
    }

    private boolean launch(String app) {
        PackageManager packages = activity.getPackageManager();
        Intent intent = packages.getLeanbackLaunchIntentForPackage(app);
        if (intent == null) intent = packages.getLaunchIntentForPackage(app);
        if (intent == null) return false;
        try {
            activity.startActivity(intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK));
            openedAt = SystemClock.elapsedRealtime();
            return true;
        } catch (ActivityNotFoundException | SecurityException e) {
            return false;
        }
    }

    /** Downloads and checks the newest release, or returns null when the installed one is the newest. */
    private static File newVersion(Context context, Tile app, Runnable downloading) throws Exception {
        if (app.repo.isEmpty() || app.signer.isEmpty()) return null;
        ByteArrayOutputStream text = new ByteArrayOutputStream();
        Updater.download("https://api.github.com/repos/" + app.repo + "/releases/latest", text, 1024 * 1024);
        JSONArray files = new JSONObject(new String(text.toByteArray(), StandardCharsets.UTF_8)).getJSONArray("assets");
        JSONObject file = null;
        for (String abi : Build.SUPPORTED_ABIS) {
            for (int i = 0; file == null && i < files.length(); i++) {
                if (files.getJSONObject(i).getString("name").endsWith("_" + abi + ".apk")) file = files.getJSONObject(i);
            }
        }
        for (int i = 0; file == null && i < files.length(); i++) { // one file for every device
            if (files.getJSONObject(i).getString("name").equals("app-release.apk")) file = files.getJSONObject(i);
        }
        if (file == null) throw new IOException("No file for this device");

        PackageManager packages = context.getPackageManager();
        String name = app.packages.get(0);
        if (packages.getLeanbackLaunchIntentForPackage(name) != null) {
            String installed = packages.getPackageInfo(name, 0).versionName;
            if (file.getString("name").contains("_" + installed + "_")) return null;
        }

        downloading.run();
        String sha256 = file.getString("digest").replace("sha256:", "");
        File apk = new File(context.getCacheDir(), "player.apk");
        try (OutputStream out = new FileOutputStream(apk)) {
            Updater.download(file.getString("browser_download_url"), out, MAX_BYTES);
        }
        if (!sha256.equalsIgnoreCase(Updater.sha256(apk)) || !isSignedBy(packages, apk, name, app.signer)) {
            apk.delete();
            throw new IOException("The downloaded app is not the real one");
        }
        return apk;
    }

    @SuppressWarnings("deprecation") // the newer call returns nothing for files on Android 9
    private static boolean isSignedBy(PackageManager packages, File apk, String name, String signer) throws Exception {
        PackageInfo info = packages.getPackageArchiveInfo(apk.getPath(), PackageManager.GET_SIGNATURES);
        if (info == null || !name.equals(info.packageName)
                || info.signatures == null || info.signatures.length != 1) return false;
        byte[] digest = MessageDigest.getInstance("SHA-256").digest(info.signatures[0].toByteArray());
        return signer.equalsIgnoreCase(Updater.hex(digest));
    }
}

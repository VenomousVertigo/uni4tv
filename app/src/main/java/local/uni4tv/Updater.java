package local.uni4tv;

import android.annotation.SuppressLint;
import android.app.PendingIntent;
import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;
import android.content.SharedPreferences;
import android.content.pm.PackageInstaller;
import android.os.Build;
import android.os.SystemClock;
import android.util.Log;

import java.io.ByteArrayOutputStream;
import java.io.File;
import java.io.FileInputStream;
import java.io.FileOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.net.HttpURLConnection;
import java.net.URL;
import java.nio.charset.StandardCharsets;
import java.security.DigestInputStream;
import java.security.MessageDigest;

import org.json.JSONObject;

/**
 * Keeps the app current from one small file on the internet (BuildConfig.UPDATE_URL):
 * {"versionCode": 3, "apk": "https://...", "sha256": "...", "channels": {the channels.json content}}
 *
 * A new channel list is used the next time the home screen opens. A new app is installed without asking
 * where Android allows it (12 and newer), and through the system's own prompt elsewhere. Android refuses
 * any update that isn't signed with this app's key.
 */
public final class Updater extends BroadcastReceiver {
    private static final String TAG = "uni4tv";
    private static final long CHECK_EVERY_MS = 60 * 60 * 1000L;
    private static final long ASK_AGAIN_MS = 20 * 60 * 60 * 1000L;
    private static final int MAX_INFO_BYTES = 512 * 1024;
    private static final int MAX_APK_BYTES = 100 * 1024 * 1024;

    private static long lastCheck;
    private static boolean checking;
    /** A downloaded and checked app file, waiting for a good moment. */
    private static File ready;

    /** Call when the home screen opens. Runs {@code found} on the worker thread when an update is waiting. */
    static synchronized void check(Context context, Runnable found) {
        if (BuildConfig.UPDATE_URL.isEmpty() || checking) return;
        if (ready != null) {
            found.run();
            return;
        }
        long now = SystemClock.elapsedRealtime();
        if (lastCheck != 0 && now - lastCheck < CHECK_EVERY_MS) return;
        checking = true;
        Context app = context.getApplicationContext();
        new Thread(() -> {
            boolean waiting = false;
            try {
                waiting = fetch(app);
                synchronized (Updater.class) {
                    lastCheck = SystemClock.elapsedRealtime();
                }
            } catch (Exception e) {
                Log.w(TAG, "Update check failed", e); // tried again when the home screen next opens
            } finally {
                synchronized (Updater.class) {
                    checking = false;
                }
            }
            if (waiting) found.run();
        }, "update").start();
    }

    /** True when Android lets the app replace itself without asking. */
    static boolean isSilent(Context context) {
        return Build.VERSION.SDK_INT >= Build.VERSION_CODES.S
                && prefs(context).getInt("mustAskIn", 0) != BuildConfig.VERSION_CODE;
    }

    /** True when the viewer hasn't seen the system's prompt in the last day. */
    static boolean mayAsk(Context context) {
        long ago = System.currentTimeMillis() - prefs(context).getLong("askedAt", 0);
        return ago < 0 || ago > ASK_AGAIN_MS;
    }

    static synchronized void install(Context context) {
        if (ready == null) return;
        File apk = ready;
        ready = null;
        lastCheck = 0; // if this install doesn't happen, the next check finds the file again
        Context app = context.getApplicationContext();
        new Thread(() -> {
            try {
                commit(app, apk, app.getPackageName());
            } catch (Exception e) {
                Log.w(TAG, "Update install failed", e);
            }
        }, "install").start();
    }

    private static boolean fetch(Context context) throws Exception {
        ByteArrayOutputStream text = new ByteArrayOutputStream();
        download(BuildConfig.UPDATE_URL, text, MAX_INFO_BYTES);
        JSONObject info = new JSONObject(new String(text.toByteArray(), StandardCharsets.UTF_8));

        JSONObject channels = info.optJSONObject("channels");
        if (channels != null) {
            try {
                Tile.save(context, channels);
            } catch (Exception e) {
                Log.w(TAG, "Ignored a broken channel list", e); // must not stop an app update that fixes it
            }
        }

        File folder = new File(context.getCacheDir(), "update");
        int version = info.optInt("versionCode");
        File apk = new File(folder, version + ".apk");
        File[] old = folder.listFiles();
        for (int i = 0; old != null && i < old.length; i++) {
            if (version <= BuildConfig.VERSION_CODE || !old[i].equals(apk)) old[i].delete();
        }
        if (version <= BuildConfig.VERSION_CODE) return false;

        String sha256 = info.getString("sha256");
        if (!apk.exists() || !sha256.equalsIgnoreCase(sha256(apk))) {
            folder.mkdirs();
            File part = new File(folder, version + ".part");
            try (OutputStream out = new FileOutputStream(part)) {
                download(info.getString("apk"), out, MAX_APK_BYTES);
            }
            if (!sha256.equalsIgnoreCase(sha256(part))) {
                part.delete();
                throw new IOException("The downloaded app doesn't match its checksum");
            }
            apk.delete();
            if (!part.renameTo(apk)) throw new IOException("Could not store the downloaded app");
        }
        Log.i(TAG, "Update " + version + " is ready");
        synchronized (Updater.class) {
            ready = apk;
        }
        return true;
    }

    static void download(String address, OutputStream out, int limit) throws IOException {
        HttpURLConnection connection = (HttpURLConnection) new URL(address).openConnection();
        connection.setConnectTimeout(15_000);
        connection.setReadTimeout(30_000);
        connection.setUseCaches(false);
        try {
            if (connection.getResponseCode() != 200) {
                throw new IOException("HTTP " + connection.getResponseCode() + " for an update file");
            }
            try (InputStream in = connection.getInputStream()) {
                byte[] buffer = new byte[64 * 1024];
                int total = 0;
                for (int n; (n = in.read(buffer)) > 0; ) {
                    total += n;
                    if (total > limit) throw new IOException("An update file is too big");
                    out.write(buffer, 0, n);
                }
            }
        } finally {
            connection.disconnect();
        }
    }

    static String sha256(File file) throws Exception {
        MessageDigest digest = MessageDigest.getInstance("SHA-256");
        try (InputStream in = new DigestInputStream(new FileInputStream(file), digest)) {
            byte[] buffer = new byte[64 * 1024];
            while (in.read(buffer) > 0) ;
        }
        return hex(digest.digest());
    }

    static String hex(byte[] bytes) {
        StringBuilder hex = new StringBuilder();
        for (byte b : bytes) hex.append(String.format("%02x", b));
        return hex.toString();
    }

    @SuppressLint("RequestInstallPackagesPolicy")
    static void commit(Context context, File apk, String packageName) throws IOException {
        PackageInstaller installer = context.getPackageManager().getPackageInstaller();
        for (PackageInstaller.SessionInfo old : installer.getMySessions()) {
            try {
                installer.abandonSession(old.getSessionId()); // left over from a prompt nobody answered
            } catch (RuntimeException e) {
                Log.i(TAG, "Left an old install session alone: " + e.getMessage());
            }
        }
        PackageInstaller.SessionParams params =
                new PackageInstaller.SessionParams(PackageInstaller.SessionParams.MODE_FULL_INSTALL);
        params.setAppPackageName(packageName);
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            params.setRequireUserAction(PackageInstaller.SessionParams.USER_ACTION_NOT_REQUIRED);
        }
        int id = installer.createSession(params);
        try (PackageInstaller.Session session = installer.openSession(id)) {
            try (InputStream in = new FileInputStream(apk);
                 OutputStream out = session.openWrite("base.apk", 0, apk.length())) {
                byte[] buffer = new byte[64 * 1024];
                for (int n; (n = in.read(buffer)) > 0; ) out.write(buffer, 0, n);
                session.fsync(out);
            }
            int flags = PendingIntent.FLAG_UPDATE_CURRENT;
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) flags |= PendingIntent.FLAG_MUTABLE;
            PendingIntent result = PendingIntent.getBroadcast(
                    context, id, new Intent(context, Updater.class).putExtra("package", packageName), flags);
            Log.i(TAG, "Installing " + packageName);
            session.commit(result.getIntentSender());
        }
    }

    /** Android's answer about an install. */
    @Override
    @SuppressWarnings("deprecation")
    public void onReceive(Context context, Intent intent) {
        int status = intent.getIntExtra(PackageInstaller.EXTRA_STATUS, PackageInstaller.STATUS_FAILURE);
        boolean self = context.getPackageName().equals(intent.getStringExtra("package"));
        if (!self && status != PackageInstaller.STATUS_PENDING_USER_ACTION) PlayerApp.installDone = true;
        if (status == PackageInstaller.STATUS_SUCCESS) return;
        if (status == PackageInstaller.STATUS_PENDING_USER_ACTION) {
            // This version has to ask, so from now on only install while the home screen is open. Once the
            // viewer agrees, Android counts the app as its own installer and the next version need not ask.
            if (self) prefs(context).edit().putInt("mustAskIn", BuildConfig.VERSION_CODE).apply();
            Intent confirm = intent.getParcelableExtra(Intent.EXTRA_INTENT);
            if (confirm != null && MainActivity.isOpen()) {
                // Counted when asking: Android doesn't always report a prompt closed with Back.
                if (self) prefs(context).edit().putLong("askedAt", System.currentTimeMillis()).apply();
                context.startActivity(confirm.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK));
            }
            return;
        }
        Log.w(TAG, "Update not installed: " + status + " "
                + intent.getStringExtra(PackageInstaller.EXTRA_STATUS_MESSAGE));
    }

    private static SharedPreferences prefs(Context context) {
        return context.getSharedPreferences("update", Context.MODE_PRIVATE);
    }
}

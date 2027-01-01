package local.uni4tv;

import android.content.Context;
import android.graphics.Color;
import android.util.Log;

import java.io.ByteArrayOutputStream;
import java.io.File;
import java.io.FileInputStream;
import java.io.FileOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;

import org.json.JSONArray;
import org.json.JSONException;
import org.json.JSONObject;

/** One button. The whole set comes from a channels.json. */
final class Tile {
    final String name;
    final int color;
    /** app, youtube, stream, group or help. */
    final String type;
    /** Steps shown before the app opens, or on their own for the type help. */
    final String help;
    final String handle;
    final String url;
    final String asin;
    final String search;
    final List<String> packages = new ArrayList<>();
    /** Apps to open when this one doesn't start, best first (PlayerApp). */
    final List<String> fallback = new ArrayList<>();
    /** Where a new version of the app is published (owner/name on GitHub), and the SHA-256 of its signer. */
    final String repo;
    final String signer;
    final List<Tile> tiles = new ArrayList<>();
    /** Apps that can show a YouTube video when this app can't, best first. Only set on the whole list. */
    final List<Tile> players = new ArrayList<>();

    private Tile(JSONObject json) throws JSONException {
        name = json.has("name") ? json.getString("name") : json.getString("title");
        color = Color.parseColor(json.optString("color", "#455A64"));
        type = json.optString("type", "group");
        help = json.optString("help");
        handle = json.optString("handle");
        url = json.optString("url");
        asin = json.optString("asin");
        search = json.optString("search", name);
        JSONArray apps = json.optJSONArray("packages");
        for (int i = 0; apps != null && i < apps.length(); i++) packages.add(apps.getString(i));
        JSONArray backups = json.optJSONArray("fallback");
        for (int i = 0; backups != null && i < backups.length(); i++) fallback.add(backups.getString(i));
        repo = json.optString("repo");
        signer = json.optString("signer");
        JSONArray children = json.optJSONArray("tiles");
        for (int i = 0; children != null && i < children.length(); i++) {
            tiles.add(new Tile(children.getJSONObject(i)));
        }
        // Buttons that TV Aberta 0.6 and older can't open. Those versions don't read this name.
        JSONArray newer = json.optJSONArray("tiles7");
        for (int i = 0; newer != null && i < newer.length(); i++) {
            tiles.add(new Tile(newer.getJSONObject(i)));
        }
        JSONArray others = json.optJSONArray("players");
        for (int i = 0; others != null && i < others.length(); i++) {
            players.add(new Tile(others.getJSONObject(i)));
        }
    }

    /** The newer of the list built into the app and the one the updater downloaded. */
    static Tile load(Context context) {
        try {
            JSONObject json = read(context.getAssets().open("channels.json"));
            File downloaded = downloaded(context);
            if (downloaded.exists()) {
                try {
                    JSONObject newer = read(new FileInputStream(downloaded));
                    if (newer.optInt("version") > json.optInt("version")) return checked(newer);
                } catch (IOException | JSONException | IllegalArgumentException e) {
                    Log.w("uni4tv", "Ignored the downloaded channel list", e);
                }
            }
            return checked(json);
        } catch (IOException | JSONException e) {
            throw new IllegalStateException("channels.json is broken", e);
        }
    }

    /** Stores a downloaded list, after checking that it can be shown. */
    static void save(Context context, JSONObject json) throws IOException, JSONException {
        checked(json);
        File part = new File(context.getFilesDir(), "channels.part");
        try (FileOutputStream out = new FileOutputStream(part)) {
            out.write(json.toString().getBytes(StandardCharsets.UTF_8));
        }
        if (!part.renameTo(downloaded(context))) throw new IOException("Could not store the channel list");
    }

    private static Tile checked(JSONObject json) throws JSONException {
        Tile home = new Tile(json);
        if (home.tiles.isEmpty()) throw new JSONException("The channel list is empty");
        for (Tile tile : home.tiles) {
            if (tile.type.equals("group") && tile.tiles.isEmpty()) {
                throw new JSONException(tile.name + " is an empty group");
            }
        }
        return home;
    }

    private static File downloaded(Context context) {
        return new File(context.getFilesDir(), "channels.json");
    }

    private static JSONObject read(InputStream stream) throws IOException, JSONException {
        try (InputStream in = stream) {
            ByteArrayOutputStream out = new ByteArrayOutputStream();
            byte[] buffer = new byte[8192];
            for (int n; (n = in.read(buffer)) > 0; ) out.write(buffer, 0, n);
            return new JSONObject(new String(out.toByteArray(), StandardCharsets.UTF_8));
        }
    }
}

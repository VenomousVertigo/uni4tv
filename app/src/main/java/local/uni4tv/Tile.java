package local.uni4tv;

import android.content.Context;
import android.graphics.Color;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;

import org.json.JSONArray;
import org.json.JSONException;
import org.json.JSONObject;

/** One button. The whole set comes from assets/channels.json. */
final class Tile {
    final String name;
    final int color;
    /** app, youtube, stream or group. */
    final String type;
    final String handle;
    final String url;
    final String asin;
    final String search;
    final List<String> packages = new ArrayList<>();
    final List<Tile> tiles = new ArrayList<>();

    private Tile(JSONObject json) throws JSONException {
        name = json.has("name") ? json.getString("name") : json.getString("title");
        color = Color.parseColor(json.optString("color", "#455A64"));
        type = json.optString("type", "group");
        handle = json.optString("handle");
        url = json.optString("url");
        asin = json.optString("asin");
        search = json.optString("search", name);
        JSONArray apps = json.optJSONArray("packages");
        for (int i = 0; apps != null && i < apps.length(); i++) packages.add(apps.getString(i));
        JSONArray children = json.optJSONArray("tiles");
        for (int i = 0; children != null && i < children.length(); i++) {
            tiles.add(new Tile(children.getJSONObject(i)));
        }
    }

    static Tile load(Context context) {
        try (InputStream in = context.getAssets().open("channels.json")) {
            ByteArrayOutputStream out = new ByteArrayOutputStream();
            byte[] buffer = new byte[8192];
            for (int n; (n = in.read(buffer)) > 0; ) out.write(buffer, 0, n);
            return new Tile(new JSONObject(new String(out.toByteArray(), StandardCharsets.UTF_8)));
        } catch (IOException | JSONException e) {
            throw new IllegalStateException("channels.json is broken", e);
        }
    }
}

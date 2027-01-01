package local.uni4tv;

import android.app.Activity;
import android.content.ActivityNotFoundException;
import android.content.Intent;
import android.net.Uri;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.util.Log;
import android.util.TypedValue;
import android.view.Gravity;
import android.view.View;
import android.view.WindowManager;
import android.widget.Button;
import android.widget.FrameLayout;
import android.widget.LinearLayout;
import android.widget.TextView;

import androidx.annotation.OptIn;
import androidx.media3.common.C;
import androidx.media3.common.AudioAttributes;
import androidx.media3.common.MediaItem;
import androidx.media3.common.MimeTypes;
import androidx.media3.common.PlaybackException;
import androidx.media3.common.Player;
import androidx.media3.common.util.UnstableApi;
import androidx.media3.datasource.DefaultHttpDataSource;
import androidx.media3.exoplayer.ExoPlayer;
import androidx.media3.exoplayer.source.DefaultMediaSourceFactory;
import androidx.media3.ui.PlayerView;

import org.schabi.newpipe.extractor.exceptions.GeographicRestrictionException;

/** Full-screen live video. Back returns to the buttons. */
@OptIn(markerClass = UnstableApi.class)
public final class PlayerActivity extends Activity implements Player.Listener {
    private static final String TAG = "uni4tv";
    private static final int MAX_RETRIES = 3;

    private final Handler main = new Handler(Looper.getMainLooper());
    private String name;
    private String handle;
    private String url;
    private volatile String watchUrl;
    private ExoPlayer player;
    private PlayerView video;
    private LinearLayout panel;
    private TextView message;
    private Button retry;
    private int retries;
    /** Goes up on every start and stop, so a late answer for an earlier attempt is dropped. */
    private int attempt;

    @Override
    protected void onCreate(Bundle state) {
        super.onCreate(state);
        name = getIntent().getStringExtra("name");
        handle = getIntent().getStringExtra("handle");
        url = getIntent().getStringExtra("url");
        getWindow().addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON);

        video = new PlayerView(this);
        video.setUseController(false);
        video.setShowBuffering(PlayerView.SHOW_BUFFERING_ALWAYS);
        video.setFocusable(false);

        message = new TextView(this);
        message.setTextColor(0xFFFFFFFF);
        message.setTextSize(TypedValue.COMPLEX_UNIT_DIP, 30);
        message.setGravity(Gravity.CENTER);

        retry = button(R.string.retry, view -> {
            retries = 0;
            load();
        });
        panel = new LinearLayout(this);
        panel.setOrientation(LinearLayout.VERTICAL);
        panel.setGravity(Gravity.CENTER);
        panel.addView(message);
        panel.addView(retry, wrap());
        if (!handle.isEmpty()) addOtherPlayers();
        panel.addView(button(R.string.back, view -> finish()), wrap());

        FrameLayout root = new FrameLayout(this);
        root.setBackgroundColor(0xFF000000);
        root.addView(video);
        root.addView(panel);
        setContentView(root);
    }

    @Override
    protected void onStart() {
        super.onStart();
        retries = 0;
        load();
    }

    @Override
    protected void onStop() {
        super.onStop();
        attempt++;
        main.removeCallbacksAndMessages(null);
        release();
    }

    private void load() {
        release();
        int current = ++attempt;
        showMessage(getString(R.string.loading, name), false);
        if (handle.isEmpty()) {
            play(url);
            return;
        }
        new Thread(() -> {
            try {
                watchUrl = YouTubeLive.watchUrl(handle);
                String hls = YouTubeLive.hlsUrl(watchUrl);
                main.post(() -> {
                    if (current == attempt) play(hls);
                });
            } catch (YouTubeLive.NotLive e) {
                main.post(() -> {
                    if (current == attempt) showMessage(getString(R.string.not_live, name), true);
                });
            } catch (GeographicRestrictionException e) {
                main.post(() -> {
                    if (current == attempt) showMessage(getString(R.string.wrong_country, name), true);
                });
            } catch (Exception | LinkageError e) {
                Log.w(TAG, "Could not resolve " + handle, e);
                main.post(() -> {
                    if (current == attempt) failed();
                });
            }
        }, "resolve").start();
    }

    private void play(String address) {
        DefaultHttpDataSource.Factory http = new DefaultHttpDataSource.Factory()
                .setUserAgent(HttpDownloader.USER_AGENT)
                .setAllowCrossProtocolRedirects(true);
        player = new ExoPlayer.Builder(this)
                .setMediaSourceFactory(new DefaultMediaSourceFactory(http))
                .setAudioAttributes(new AudioAttributes.Builder()
                        .setUsage(C.USAGE_MEDIA)
                        .setContentType(C.AUDIO_CONTENT_TYPE_MOVIE)
                        .build(), true)
                .build();
        player.addListener(this);
        video.setPlayer(player);
        player.setMediaItem(new MediaItem.Builder()
                .setUri(address)
                .setMimeType(MimeTypes.APPLICATION_M3U8)
                .build());
        player.setPlayWhenReady(true);
        player.prepare();
    }

    @Override
    public void onPlaybackStateChanged(int state) {
        if (state == Player.STATE_READY) {
            panel.setVisibility(View.GONE);
            retries = 0;
            Log.i(TAG, "Playing " + name);
        } else if (state == Player.STATE_ENDED) {
            load(); // the broadcast ended, or moved to a new video
        }
    }

    @Override
    public void onPlayerError(PlaybackException error) {
        Log.w(TAG, "Playback of " + name + " failed: " + error.getErrorCodeName(), error);
        if (error.errorCode == PlaybackException.ERROR_CODE_BEHIND_LIVE_WINDOW) {
            player.seekToDefaultPosition();
            player.prepare();
            return;
        }
        failed();
    }

    /** Tries again with a fresh address a few times before asking the viewer. */
    private void failed() {
        if (retries < MAX_RETRIES) {
            retries++;
            main.postDelayed(this::load, 2000L * retries);
        } else {
            showMessage(getString(R.string.failed, name), true);
        }
    }

    private void showMessage(String text, boolean choices) {
        message.setText(text);
        for (int i = 1; i < panel.getChildCount(); i++) {
            panel.getChildAt(i).setVisibility(choices ? View.VISIBLE : View.GONE);
        }
        panel.setVisibility(View.VISIBLE);
        if (choices) retry.requestFocus();
    }

    /** One button for each installed app that can show the channel, in the order of channels.json. */
    private void addOtherPlayers() {
        for (Tile other : Tile.load(this).players) {
            for (String app : other.packages) {
                if (getPackageManager().getLaunchIntentForPackage(app) == null
                        && getPackageManager().getLeanbackLaunchIntentForPackage(app) == null) continue;
                Button button = button(R.string.open_in, view -> openIn(app, other.name));
                button.setText(getString(R.string.open_in, other.name));
                panel.addView(button, wrap());
                break;
            }
        }
    }

    private void openIn(String app, String title) {
        String address = watchUrl != null ? watchUrl : "https://www.youtube.com/" + handle;
        try {
            startActivity(new Intent(Intent.ACTION_VIEW, Uri.parse(address)).setPackage(app));
        } catch (ActivityNotFoundException | SecurityException e) {
            showMessage(getString(R.string.no_app, title), true);
        }
    }

    private void release() {
        if (player == null) return;
        video.setPlayer(null);
        player.release();
        player = null;
    }

    private Button button(int text, View.OnClickListener action) {
        Button button = new Button(this);
        button.setText(text);
        button.setAllCaps(false);
        button.setTextSize(TypedValue.COMPLEX_UNIT_DIP, 24);
        button.setOnClickListener(action);
        return button;
    }

    private LinearLayout.LayoutParams wrap() {
        float density = getResources().getDisplayMetrics().density;
        LinearLayout.LayoutParams params = new LinearLayout.LayoutParams(
                Math.round(360 * density), LinearLayout.LayoutParams.WRAP_CONTENT);
        params.topMargin = Math.round(8 * density);
        return params;
    }
}

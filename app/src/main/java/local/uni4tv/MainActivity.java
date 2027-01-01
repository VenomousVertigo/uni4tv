package local.uni4tv;

import android.app.Activity;
import android.app.AlertDialog;
import android.content.ActivityNotFoundException;
import android.content.Intent;
import android.content.pm.PackageManager;
import android.content.pm.ResolveInfo;
import android.graphics.Typeface;
import android.graphics.drawable.Drawable;
import android.graphics.drawable.GradientDrawable;
import android.net.Uri;
import android.os.Bundle;
import android.util.TypedValue;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.widget.GridLayout;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;
import android.widget.Toast;

/** The home screen: big buttons, and one level of groups below it. */
public final class MainActivity extends Activity {
    private static final int COLUMNS = 3;

    private Tile home;
    private Tile shown;
    private boolean openingPlayer;
    private final PlayerApp playerApp = new PlayerApp(this);
    private static boolean open;

    /** True while the home screen is in front. */
    static boolean isOpen() {
        return open;
    }

    @Override
    protected void onCreate(Bundle state) {
        super.onCreate(state);
        home = Tile.load(this);
        int group = state == null ? -1 : state.getInt("group", -1);
        show(group < 0 || group >= home.tiles.size() ? home : home.tiles.get(group), 0);
    }

    @Override
    protected void onRestart() {
        super.onRestart();
        if (shown == home) { // a newer channel list may have arrived
            int focused = focusedButton();
            home = Tile.load(this);
            show(home, Math.min(focused, home.tiles.size() - 1));
        }
    }

    @Override
    protected void onResume() {
        super.onResume();
        open = true;
        openingPlayer = false;
        if (playerApp.onReturn()) return; // busy: no update prompt on top
        Updater.check(this, () -> runOnUiThread(() -> {
            // Where Android asks first, ask here, never over a video.
            if (open && !Updater.isSilent(this) && Updater.mayAsk(this)) Updater.install(this);
        }));
    }

    @Override
    protected void onPause() {
        super.onPause();
        open = false;
    }

    @Override
    protected void onStop() {
        super.onStop();
        // A silent install closes the app, so do it once the viewer has left.
        if (!openingPlayer && !isChangingConfigurations() && Updater.isSilent(this)) Updater.install(this);
    }

    @Override
    protected void onDestroy() {
        super.onDestroy();
        playerApp.stop();
    }

    private int focusedButton() {
        View focused = getCurrentFocus();
        return focused == null ? 0 : Math.max(0, ((ViewGroup) focused.getParent()).indexOfChild(focused));
    }

    @Override
    protected void onSaveInstanceState(Bundle state) {
        super.onSaveInstanceState(state);
        state.putInt("group", home.tiles.indexOf(shown));
    }

    @Override
    @SuppressWarnings("deprecation")
    public void onBackPressed() {
        if (shown == home) super.onBackPressed();
        else show(home, home.tiles.indexOf(shown));
    }

    private void show(Tile group, int focused) {
        shown = group;

        LinearLayout page = new LinearLayout(this);
        page.setOrientation(LinearLayout.VERTICAL);
        page.setGravity(Gravity.CENTER);
        page.setPadding(dp(48), dp(27), dp(48), dp(27)); // TVs may cut off the edges
        page.setClipChildren(false);
        page.setClipToPadding(false);

        TextView title = new TextView(this);
        title.setText(group.name);
        title.setTextColor(0xFFFFFFFF);
        title.setTextSize(TypedValue.COMPLEX_UNIT_DIP, 32);
        title.setPadding(0, 0, 0, dp(16));
        page.addView(title);

        GridLayout grid = new GridLayout(this);
        grid.setColumnCount(COLUMNS);
        grid.setClipChildren(false);
        int width = (getResources().getDisplayMetrics().widthPixels - dp(96)) / COLUMNS - dp(20);
        for (Tile tile : group.tiles) {
            // TOP: otherwise a two-line name pushes its button below the others in the row.
            GridLayout.LayoutParams place = new GridLayout.LayoutParams(
                    GridLayout.spec(GridLayout.UNDEFINED, GridLayout.TOP),
                    GridLayout.spec(GridLayout.UNDEFINED));
            place.width = width;
            place.height = dp(group.tiles.size() > 6 ? 118 : 150);
            place.setMargins(dp(10), dp(10), dp(10), dp(10));
            grid.addView(button(tile), place);
        }
        page.addView(grid);

        ScrollView scroll = new ScrollView(this);
        scroll.setFillViewport(true);
        scroll.setClipChildren(false);
        scroll.addView(page);
        setContentView(scroll);
        grid.getChildAt(focused).requestFocus();
    }

    private View button(Tile tile) {
        GradientDrawable background = new GradientDrawable();
        background.setColor(tile.color);
        background.setCornerRadius(dp(10));

        TextView button = new TextView(this);
        button.setText(tile.name);
        button.setTextColor(0xFFFFFFFF);
        button.setTextSize(TypedValue.COMPLEX_UNIT_DIP, 30);
        button.setTypeface(Typeface.DEFAULT_BOLD);
        button.setGravity(Gravity.CENTER);
        button.setPadding(dp(12), dp(8), dp(12), dp(8));
        button.setBackground(background);
        button.setFocusable(true);
        button.setClickable(true);
        button.setAlpha(0.75f);
        button.setOnFocusChangeListener((view, focused) -> {
            background.setStroke(focused ? dp(5) : 0, 0xFFFFFFFF);
            view.setAlpha(focused ? 1f : 0.75f);
            view.animate().scaleX(focused ? 1.06f : 1f).scaleY(focused ? 1.06f : 1f).setDuration(120);
        });
        button.setOnClickListener(view -> press(tile));
        if (!tile.repo.isEmpty()) addIcon(button, tile);
        return button;
    }

    private void addIcon(TextView button, Tile tile) {
        try {
            Drawable icon = getPackageManager().getApplicationIcon(tile.packages.get(0));
            icon.setBounds(0, 0, dp(48), dp(48));
            button.setCompoundDrawables(null, icon, null, null);
            button.setPadding(dp(12), dp(12), dp(12), dp(8));
        } catch (PackageManager.NameNotFoundException e) {
            // not installed: only the name
        }
    }

    private void press(Tile tile) {
        if (tile.help.isEmpty()) {
            open(tile);
            return;
        }
        boolean app = tile.type.equals("app");
        AlertDialog.Builder steps = new AlertDialog.Builder(this)
                .setTitle(tile.name)
                .setMessage(tile.help)
                .setPositiveButton(app ? R.string.open : R.string.understood, (view, which) -> {
                    if (app) open(tile);
                });
        if (app) steps.setNegativeButton(R.string.back, null);
        AlertDialog dialog = steps.show();
        TextView text = dialog.findViewById(android.R.id.message);
        text.setTextSize(TypedValue.COMPLEX_UNIT_DIP, 21); // readable from the sofa
        dialog.getButton(AlertDialog.BUTTON_POSITIVE).requestFocus();
    }

    private void open(Tile tile) {
        switch (tile.type) {
            case "group":
                show(tile, 0);
                break;
            case "app":
                if (tile.repo.isEmpty()) openApp(tile);
                else playerApp.open(tile);
                break;
            default:
                openingPlayer = true;
                startActivity(new Intent(this, PlayerActivity.class)
                        .putExtra("name", tile.name)
                        .putExtra("handle", tile.handle)
                        .putExtra("url", tile.url));
        }
    }

    /** Opens the official app, or its page in the store when it isn't installed. */
    private void openApp(Tile tile) {
        if (!tile.url.isEmpty()) { // a page, such as a playlist, for the first of these apps that is installed
            for (String app : tile.packages) {
                if (start(new Intent(Intent.ACTION_VIEW, Uri.parse(tile.url)).setPackage(app))) return;
            }
        }
        Intent app = installedApp(tile);
        if (app != null && start(app)) return;
        String store = tile.asin.isEmpty()
                ? "amzn://apps/android?s=" + Uri.encode(tile.search)
                : "amzn://apps/android?asin=" + tile.asin;
        if (start(new Intent(Intent.ACTION_VIEW, Uri.parse(store)))) return;
        Toast.makeText(this, getString(R.string.no_app, tile.name), Toast.LENGTH_LONG).show();
    }

    private Intent installedApp(Tile tile) {
        PackageManager packages = getPackageManager();
        for (String name : tile.packages) {
            Intent intent = packages.getLeanbackLaunchIntentForPackage(name);
            if (intent == null) intent = packages.getLaunchIntentForPackage(name);
            if (intent != null) return intent;
        }
        // The Fire TV version of an app can have another package name, so also look for its title.
        for (String category : new String[] {Intent.CATEGORY_LEANBACK_LAUNCHER, Intent.CATEGORY_LAUNCHER}) {
            Intent main = new Intent(Intent.ACTION_MAIN).addCategory(category);
            for (ResolveInfo found : packages.queryIntentActivities(main, 0)) {
                if (tile.search.equalsIgnoreCase(found.loadLabel(packages).toString().trim())) {
                    return main.setClassName(found.activityInfo.packageName, found.activityInfo.name);
                }
            }
        }
        return null;
    }

    private boolean start(Intent intent) {
        try {
            startActivity(intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK));
            return true;
        } catch (ActivityNotFoundException | SecurityException e) {
            return false;
        }
    }

    private int dp(int value) {
        return Math.round(value * getResources().getDisplayMetrics().density);
    }
}

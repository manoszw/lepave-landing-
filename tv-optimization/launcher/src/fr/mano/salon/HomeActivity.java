package fr.mano.salon;

import android.app.Activity;
import android.app.AlertDialog;
import android.content.Context;
import android.content.Intent;
import android.content.SharedPreferences;
import android.content.pm.PackageManager;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.LinearGradient;
import android.graphics.Outline;
import android.graphics.Paint;
import android.graphics.Shader;
import android.graphics.Typeface;
import android.graphics.drawable.Drawable;
import android.graphics.drawable.GradientDrawable;
import android.media.tv.TvContract;
import android.media.tv.TvInputInfo;
import android.media.tv.TvInputManager;
import android.net.Uri;
import android.os.Bundle;
import android.provider.Settings;
import android.util.TypedValue;
import android.view.Gravity;
import android.view.KeyEvent;
import android.view.View;
import android.view.ViewGroup;
import android.view.ViewOutlineProvider;
import android.view.animation.DecelerateInterpolator;
import android.content.pm.ResolveInfo;
import android.widget.FrameLayout;
import android.widget.HorizontalScrollView;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.TextClock;
import android.widget.TextView;
import android.widget.Toast;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.Calendar;
import java.util.Collections;
import java.util.List;

/** Écran d'accueil minimaliste : l'heure, les tuiles des applis choisies, rien d'autre. */
public class HomeActivity extends Activity {

    /** Une tuile : soit une appli (premier paquet installé de la liste), soit l'entrée HDMI de la PS5. */
    private static final class Tile {
        final String title;
        final int color1, color2;
        final String[] packages;
        Tile(String title, int color1, int color2, String... packages) {
            this.title = title;
            this.color1 = color1;
            this.color2 = color2;
            this.packages = packages;
        }
        boolean isPs5() { return packages.length == 0; }
    }

    private static final Tile[] TILES = {
        new Tile("Stremio", 0xFF7B5BF5, 0xFF3B1F8F, "com.stremio.one", "com.stremio.android"),
        new Tile("YouTube", 0xFFFF2D2D, 0xFF8A0000, "com.google.android.youtube.tv", "com.google.android.youtube.googletv"),
        new Tile("YouTube Music", 0xFFFF4E45, 0xFF3A0A0A, "com.google.android.youtube.tvmusic", "com.google.android.apps.youtube.music"),
        new Tile("PS5", 0xFF13284F, 0xFF030509),
    };

    private static final int PAD = 64;
    private static final int GAP = 28;

    private static final String PREFS = "salon";
    private static final String PREF_PS5_INPUT = "ps5_input";
    /** Applis ajoutées à l'accueil, dans l'ordre, séparées par des virgules. */
    private static final String PREF_PINNED = "pinned";

    private TextView title;
    private TextView greeting;
    private LinearLayout row;
    private String rowState;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        getWindow().getDecorView().setSystemUiVisibility(
                View.SYSTEM_UI_FLAG_FULLSCREEN | View.SYSTEM_UI_FLAG_HIDE_NAVIGATION
                        | View.SYSTEM_UI_FLAG_IMMERSIVE_STICKY);

        FrameLayout root = new FrameLayout(this);
        root.setBackgroundColor(0xFF07070C);
        ImageView wallpaper = new ImageView(this);
        wallpaper.setImageResource(R.drawable.wallpaper);
        wallpaper.setScaleType(ImageView.ScaleType.CENTER_CROP);
        root.addView(wallpaper, match());
        root.addView(new ScrimView(this), match());

        LinearLayout content = new LinearLayout(this);
        content.setOrientation(LinearLayout.VERTICAL);
        content.setPadding(dp(PAD), dp(44), dp(PAD), dp(56));
        content.setClipChildren(false);
        content.setClipToPadding(false);
        root.addView(content, match());

        content.addView(buildHeader(), new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));
        content.addView(new View(this), new LinearLayout.LayoutParams(0, 0, 1f));

        title = text("", 34, Color.WHITE, Typeface.create("sans-serif-medium", Typeface.NORMAL));
        LinearLayout.LayoutParams tlp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        tlp.bottomMargin = dp(20);
        content.addView(title, tlp);

        // Rangée qui défile quand il y a plus de 4 tuiles ; elle déborde du padding
        // pour que les tuiles agrandies au focus ne soient pas coupées.
        HorizontalScrollView scroll = new HorizontalScrollView(this);
        scroll.setHorizontalScrollBarEnabled(false);
        scroll.setClipChildren(false);
        scroll.setClipToPadding(false);
        scroll.setFillViewport(true);
        row = new LinearLayout(this);
        row.setOrientation(LinearLayout.HORIZONTAL);
        row.setClipChildren(false);
        row.setClipToPadding(false);
        row.setPadding(dp(PAD), dp(18), dp(PAD), dp(18));
        scroll.addView(row);
        LinearLayout.LayoutParams rlp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        rlp.leftMargin = -dp(PAD);
        rlp.rightMargin = -dp(PAD);
        rlp.topMargin = -dp(18);
        rlp.bottomMargin = -dp(18);
        content.addView(scroll, rlp);

        setContentView(root);
        fillRow();
    }

    @Override
    protected void onResume() {
        super.onResume();
        int h = Calendar.getInstance().get(Calendar.HOUR_OF_DAY);
        greeting.setText(h < 5 ? "BONNE NUIT" : h < 12 ? "BONJOUR" : h < 18 ? "BON APRÈS-MIDI" : "BONSOIR");
        // Une appli a pu être installée ou désinstallée entre-temps.
        if (!rowSignature().equals(rowState)) fillRow();
    }

    /** Les 4 tuiles de base, puis les applis ajoutées à l'accueil. */
    private List<Tile> tiles() {
        List<Tile> out = new ArrayList<>(Arrays.asList(TILES));
        for (String pkg : pinned()) {
            if (installed(new String[]{pkg}) != null) {
                out.add(new Tile(label(pkg), 0xFF2A2A35, 0xFF0E0E14, pkg));
            }
        }
        return out;
    }

    private String rowSignature() {
        StringBuilder sb = new StringBuilder();
        for (Tile t : tiles()) sb.append(t.title).append(t.isPs5() ? "" : installed(t.packages)).append(';');
        return sb.toString();
    }

    private void fillRow() {
        row.removeAllViews();
        // 4 tuiles remplissent la largeur de l'écran, au format 16:9 des bannières.
        int avail = getResources().getDisplayMetrics().widthPixels - 2 * dp(PAD);
        int cardW = (avail - (TILES.length - 1) * dp(GAP)) / TILES.length;
        int cardH = cardW * 9 / 16;
        List<Tile> tiles = tiles();
        for (int i = 0; i < tiles.size(); i++) {
            LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(cardW, cardH);
            if (i > 0) lp.leftMargin = dp(GAP);
            row.addView(buildCard(tiles.get(i)), lp);
        }
        row.getChildAt(0).requestFocus();
        rowState = rowSignature();
    }

    // ---------- En-tête : salutation, heure, date, raccourcis ----------

    private View buildHeader() {
        LinearLayout header = new LinearLayout(this);
        header.setOrientation(LinearLayout.HORIZONTAL);
        header.setGravity(Gravity.TOP);

        LinearLayout left = new LinearLayout(this);
        left.setOrientation(LinearLayout.VERTICAL);
        greeting = text("", 13, 0xB3FFFFFF, Typeface.create("sans-serif-medium", Typeface.NORMAL));
        greeting.setLetterSpacing(0.25f);
        left.addView(greeting);

        TextClock clock = new TextClock(this);
        clock.setFormat24Hour("HH:mm");
        clock.setFormat12Hour("HH:mm");
        clock.setTextColor(Color.WHITE);
        clock.setTextSize(TypedValue.COMPLEX_UNIT_SP, 76);
        clock.setTypeface(Typeface.create("sans-serif-thin", Typeface.NORMAL));
        clock.setIncludeFontPadding(false);
        left.addView(clock);

        TextClock date = new TextClock(this);
        date.setFormat24Hour("EEEE d MMMM");
        date.setFormat12Hour("EEEE d MMMM");
        date.setTextColor(0x99FFFFFF);
        date.setTextSize(TypedValue.COMPLEX_UNIT_SP, 16);
        date.setTypeface(Typeface.create("sans-serif-light", Typeface.NORMAL));
        left.addView(date);
        header.addView(left);

        header.addView(new View(this), new LinearLayout.LayoutParams(0, 1, 1f));
        View[] pills = {
            pill("Applis", v -> showApps()),
            pill("Play Store", v -> openPackage("com.android.vending", "Play Store")),
            pill("Entrées", v -> pickInput(false)),
            pill("Paramètres", v -> openSettings()),
        };
        for (int i = 0; i < pills.length; i++) {
            LinearLayout.LayoutParams plp = new LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
            if (i > 0) plp.leftMargin = dp(12);
            header.addView(pills[i], plp);
        }
        return header;
    }

    private TextView pill(String label, View.OnClickListener onClick) {
        TextView p = text(label, 14, Color.WHITE, Typeface.create("sans-serif-medium", Typeface.NORMAL));
        p.setPadding(dp(20), dp(9), dp(20), dp(9));
        GradientDrawable bg = new GradientDrawable();
        bg.setCornerRadius(dp(999));
        bg.setColor(0x26FFFFFF);
        p.setBackground(bg);
        p.setFocusable(true);
        p.setOnClickListener(onClick);
        p.setOnFocusChangeListener((v, has) -> {
            bg.setColor(has ? Color.WHITE : 0x26FFFFFF);
            p.setTextColor(has ? Color.BLACK : Color.WHITE);
            v.animate().scaleX(has ? 1.08f : 1f).scaleY(has ? 1.08f : 1f)
                    .setDuration(140).setInterpolator(new DecelerateInterpolator()).start();
        });
        return p;
    }

    // ---------- Tuiles ----------

    private View buildCard(Tile tile) {
        FrameLayout card = new FrameLayout(this);
        GradientDrawable bg = new GradientDrawable(GradientDrawable.Orientation.TL_BR,
                new int[]{tile.color1, tile.color2});
        bg.setCornerRadius(dp(22));
        card.setBackground(bg);
        card.setOutlineProvider(new ViewOutlineProvider() {
            @Override
            public void getOutline(View view, Outline outline) {
                outline.setRoundRect(0, 0, view.getWidth(), view.getHeight(), dp(22));
            }
        });
        card.setClipToOutline(true);
        card.setFocusable(true);
        card.setElevation(dp(4));

        String pkg = tile.isPs5() ? null : installed(tile.packages);
        Drawable banner = pkg == null ? null : banner(pkg);
        if (banner != null) {
            ImageView img = new ImageView(this);
            img.setImageDrawable(banner);
            img.setScaleType(ImageView.ScaleType.CENTER_CROP);
            card.addView(img, match());
        } else {
            LinearLayout box = new LinearLayout(this);
            box.setOrientation(LinearLayout.VERTICAL);
            box.setGravity(Gravity.CENTER);
            Drawable icon = pkg == null ? null : icon(pkg);
            if (icon != null) {
                ImageView img = new ImageView(this);
                img.setImageDrawable(icon);
                box.addView(img, new LinearLayout.LayoutParams(dp(56), dp(56)));
            }
            if (tile.isPs5()) {
                TextView name = text("PS5", 42, Color.WHITE, Typeface.create("sans-serif-light", Typeface.NORMAL));
                name.setLetterSpacing(0.22f);
                box.addView(name);
                View line = new View(this);
                line.setBackgroundColor(0xFF2E8BFF);
                LinearLayout.LayoutParams llp = new LinearLayout.LayoutParams(dp(28), dp(2));
                llp.topMargin = dp(8);
                llp.bottomMargin = dp(8);
                box.addView(line, llp);
                TextView sub = text("PLAYSTATION", 10, 0x99FFFFFF, Typeface.create("sans-serif-medium", Typeface.NORMAL));
                sub.setLetterSpacing(0.45f);
                box.addView(sub);
                card.addView(box, match());
                return finishCard(card, tile);
            }
            box.addView(text(tile.title, 20, Color.WHITE, Typeface.create("sans-serif-medium", Typeface.NORMAL)));
            if (pkg == null) {
                box.addView(text("Appuie pour l'installer", 12, 0xB3FFFFFF, Typeface.DEFAULT));
            }
            card.addView(box, match());
        }
        return finishCard(card, tile);
    }

    private View finishCard(FrameLayout card, Tile tile) {
        GradientDrawable ring = new GradientDrawable();
        ring.setCornerRadius(dp(22));
        ring.setStroke(dp(3), Color.WHITE);
        card.setOnFocusChangeListener((v, has) -> {
            card.setForeground(has ? ring : null);
            v.animate().scaleX(has ? 1.12f : 1f).scaleY(has ? 1.12f : 1f)
                    .translationZ(has ? dp(18) : 0)
                    .setDuration(160).setInterpolator(new DecelerateInterpolator()).withLayer().start();
            if (has) title.setText(tile.title);
        });
        card.setOnClickListener(v -> {
            if (tile.isPs5()) openPs5();
            else openApp(tile);
        });
        if (tile.isPs5()) {
            card.setOnLongClickListener(v -> { pickInput(true); return true; });
        } else if (pinned().contains(tile.packages[0])) {
            card.setOnLongClickListener(v -> { appMenu(tile.packages[0]); return true; });
        }
        return card;
    }

    // ---------- Actions ----------

    private void openApp(Tile tile) {
        String pkg = installed(tile.packages);
        if (pkg == null) {
            launch(new Intent(Intent.ACTION_VIEW, Uri.parse("market://details?id=" + tile.packages[0])),
                    "Play Store indisponible");
            return;
        }
        openPackage(pkg, tile.title);
    }

    private void openPackage(String pkg, String name) {
        PackageManager pm = getPackageManager();
        Intent i = pm.getLeanbackLaunchIntentForPackage(pkg);
        if (i == null) i = pm.getLaunchIntentForPackage(pkg);
        launch(i, name + " ne peut pas s'ouvrir");
    }

    // ---------- Toutes les applis, et celles ajoutées à l'accueil ----------

    private void showApps() {
        PackageManager pm = getPackageManager();
        Intent query = new Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LEANBACK_LAUNCHER);
        List<String[]> apps = new ArrayList<>();
        for (ResolveInfo ri : pm.queryIntentActivities(query, 0)) {
            String pkg = ri.activityInfo.packageName;
            if (pkg.equals(getPackageName())) continue;
            apps.add(new String[]{String.valueOf(ri.loadLabel(pm)), pkg});
        }
        Collections.sort(apps, (a, b) -> a[0].compareToIgnoreCase(b[0]));
        CharSequence[] labels = new CharSequence[apps.size()];
        for (int i = 0; i < labels.length; i++) {
            labels[i] = apps.get(i)[0] + (pinned().contains(apps.get(i)[1]) ? "   ★" : "");
        }
        new AlertDialog.Builder(this, android.R.style.Theme_DeviceDefault_Dialog_Alert)
                .setTitle("Applis")
                .setItems(labels, (d, which) -> appMenu(apps.get(which)[1]))
                .show();
    }

    private void appMenu(String pkg) {
        boolean isPinned = pinned().contains(pkg);
        String name = label(pkg);
        CharSequence[] actions = {"Ouvrir", isPinned ? "Retirer de l'accueil" : "Ajouter à l'accueil"};
        new AlertDialog.Builder(this, android.R.style.Theme_DeviceDefault_Dialog_Alert)
                .setTitle(name)
                .setItems(actions, (d, which) -> {
                    if (which == 0) {
                        openPackage(pkg, name);
                        return;
                    }
                    List<String> list = pinned();
                    if (isPinned) list.remove(pkg);
                    else list.add(pkg);
                    getSharedPreferences(PREFS, MODE_PRIVATE).edit()
                            .putString(PREF_PINNED, String.join(",", list)).apply();
                    fillRow();
                })
                .show();
    }

    private List<String> pinned() {
        String raw = getSharedPreferences(PREFS, MODE_PRIVATE).getString(PREF_PINNED, "");
        List<String> out = new ArrayList<>();
        for (String p : raw.split(",")) {
            if (!p.isEmpty()) out.add(p);
        }
        return out;
    }

    private String label(String pkg) {
        PackageManager pm = getPackageManager();
        try {
            return String.valueOf(pm.getApplicationLabel(pm.getApplicationInfo(pkg, 0)));
        } catch (PackageManager.NameNotFoundException e) {
            return pkg;
        }
    }

    private void openPs5() {
        SharedPreferences prefs = getSharedPreferences(PREFS, MODE_PRIVATE);
        String saved = prefs.getString(PREF_PS5_INPUT, null);
        List<TvInputInfo> inputs = hdmiInputs();
        for (TvInputInfo in : inputs) {
            if (in.getId().equals(saved)) { openInput(in); return; }
        }
        for (TvInputInfo in : inputs) {
            String label = String.valueOf(in.loadLabel(this)).toLowerCase();
            if (label.contains("playstation") || label.contains("ps5")) {
                prefs.edit().putString(PREF_PS5_INPUT, in.getId()).apply();
                openInput(in);
                return;
            }
        }
        pickInput(true);
    }

    /** Liste les entrées HDMI ; si forPs5, mémorise le choix pour la tuile PS5. */
    private void pickInput(boolean forPs5) {
        List<TvInputInfo> inputs = hdmiInputs();
        if (inputs.isEmpty()) {
            Toast.makeText(this, "Aucune entrée HDMI trouvée", Toast.LENGTH_LONG).show();
            return;
        }
        CharSequence[] labels = new CharSequence[inputs.size()];
        for (int i = 0; i < labels.length; i++) labels[i] = inputs.get(i).loadLabel(this);
        new AlertDialog.Builder(this, android.R.style.Theme_DeviceDefault_Dialog_Alert)
                .setTitle(forPs5 ? "Sur quelle prise HDMI est la PS5 ?" : "Entrées")
                .setItems(labels, (d, which) -> {
                    TvInputInfo in = inputs.get(which);
                    if (forPs5) {
                        getSharedPreferences(PREFS, MODE_PRIVATE).edit()
                                .putString(PREF_PS5_INPUT, in.getId()).apply();
                    }
                    openInput(in);
                })
                .show();
    }

    private List<TvInputInfo> hdmiInputs() {
        List<TvInputInfo> out = new ArrayList<>();
        TvInputManager tim = (TvInputManager) getSystemService(Context.TV_INPUT_SERVICE);
        if (tim == null) return out;
        for (TvInputInfo in : tim.getTvInputList()) {
            if (in.getType() == TvInputInfo.TYPE_HDMI) out.add(in);
        }
        return out;
    }

    private void openInput(TvInputInfo in) {
        Uri uri = TvContract.buildChannelUriForPassthroughInput(in.getId());
        launch(new Intent(Intent.ACTION_VIEW, uri), "Impossible d'ouvrir " + in.loadLabel(this));
    }

    private void openSettings() {
        launch(new Intent(Settings.ACTION_SETTINGS), "Paramètres indisponibles");
    }

    private void launch(Intent i, String error) {
        try {
            if (i == null) throw new IllegalStateException();
            i.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
            startActivity(i);
        } catch (Exception e) {
            Toast.makeText(this, error, Toast.LENGTH_LONG).show();
        }
    }

    @Override
    public boolean onKeyDown(int keyCode, KeyEvent event) {
        if (keyCode == KeyEvent.KEYCODE_SETTINGS || keyCode == KeyEvent.KEYCODE_NOTIFICATION
                || keyCode == KeyEvent.KEYCODE_MENU) {
            openSettings();
            return true;
        }
        if (keyCode == KeyEvent.KEYCODE_BACK) return true; // on est déjà à l'accueil
        return super.onKeyDown(keyCode, event);
    }

    // ---------- Utilitaires ----------

    private String installed(String[] packages) {
        PackageManager pm = getPackageManager();
        for (String p : packages) {
            try {
                if (pm.getApplicationInfo(p, 0).enabled) return p;
            } catch (PackageManager.NameNotFoundException ignored) {
            }
        }
        return null;
    }

    private Drawable banner(String pkg) {
        try {
            return getPackageManager().getApplicationBanner(pkg);
        } catch (PackageManager.NameNotFoundException e) {
            return null;
        }
    }

    private Drawable icon(String pkg) {
        try {
            return getPackageManager().getApplicationIcon(pkg);
        } catch (PackageManager.NameNotFoundException e) {
            return null;
        }
    }

    private TextView text(String s, int sp, int color, Typeface tf) {
        TextView t = new TextView(this);
        t.setText(s);
        t.setTextSize(TypedValue.COMPLEX_UNIT_SP, sp);
        t.setTextColor(color);
        t.setTypeface(tf);
        t.setIncludeFontPadding(false);
        return t;
    }

    private FrameLayout.LayoutParams match() {
        return new FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT);
    }

    private int dp(int v) {
        return Math.round(v * getResources().getDisplayMetrics().density);
    }

    /** Assombrit le fond d'écran à gauche et en bas pour que l'heure et les tuiles restent lisibles. */
    private static final class ScrimView extends View {
        private final Paint paint = new Paint();

        ScrimView(Context c) { super(c); }

        @Override
        protected void onDraw(Canvas canvas) {
            float w = getWidth(), h = getHeight();
            paint.setShader(new LinearGradient(0, 0, w * 0.6f, 0,
                    0xB3000000, 0x00000000, Shader.TileMode.CLAMP));
            canvas.drawRect(0, 0, w, h, paint);
            paint.setShader(new LinearGradient(0, h * 0.45f, 0, h,
                    0x00000000, 0xD9000000, Shader.TileMode.CLAMP));
            canvas.drawRect(0, 0, w, h, paint);
        }
    }
}

package id.moto.link;

import android.app.Activity;
import android.content.ActivityNotFoundException;
import android.content.Context;
import android.content.Intent;
import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.Typeface;
import android.net.Uri;
import android.os.Bundle;
import android.text.TextUtils;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.view.Window;
import android.widget.FrameLayout;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.TextView;
import androidx.core.graphics.Insets;
import androidx.core.view.ViewCompat;
import androidx.core.view.WindowCompat;
import androidx.core.view.WindowInsetsCompat;
import androidx.core.view.WindowInsetsControllerCompat;
import java.io.ByteArrayOutputStream;
import java.io.File;
import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.util.Locale;
import org.maplibre.android.MapLibre;
import org.maplibre.android.camera.CameraUpdateFactory;
import org.maplibre.android.geometry.LatLng;
import org.maplibre.android.geometry.LatLngBounds;
import org.maplibre.android.maps.MapLibreMap;
import org.maplibre.android.maps.MapView;
import org.maplibre.android.maps.Style;
import org.maplibre.android.maps.UiSettings;
import org.maplibre.android.style.expressions.Expression;
import org.maplibre.android.style.layers.CircleLayer;
import org.maplibre.android.style.layers.LineLayer;
import org.maplibre.android.style.layers.Property;
import org.maplibre.android.style.layers.PropertyFactory;
import org.maplibre.android.style.layers.SymbolLayer;
import org.maplibre.android.style.sources.GeoJsonSource;

/// Fullscreen 2D Light MapLibre viewer with floating Cockpit top bar and bottom card for Bike or Ride.
public final class InteractiveMapActivity extends Activity
{
  static final String EXTRA_MODE = "mode";
  static final String EXTRA_TITLE = "title";
  static final String EXTRA_SUBTITLE = "subtitle";
  static final String EXTRA_LAT = "lat";
  static final String EXTRA_LON = "lon";
  static final String EXTRA_ZOOM = "zoom";
  static final String EXTRA_START_COLOR = "start_color";
  static final String EXTRA_END_COLOR = "end_color";
  static final int MODE_PIN = 0;
  static final int MODE_BIKE = 1;
  static final int MODE_RIDE = 2;

  private static final int VIA = 0xFF2F6BEB;
  private static final int DEFAULT_START = 0xFF16A34A;
  private static final int LIGHT_BG = 0xFFF5F5F6;

  private LinkTheme mTheme;
  private String mThemeMode;
  private MapView mMapView;
  private MapLibreMap mMap;
  private boolean mDestroyed;

  private int mMode;
  private double mLat;
  private double mLon;
  private double mZoom;
  private double[] mLine;
  private int mStartColor;
  private int mEndColor;
  private String mSubtitle;

  private LinearLayout mTopBar;
  private LinearLayout mBottomCard;
  private LinearLayout mBikeNoteBar;
  private ImageView mBikeNoteIcon;
  private TextView mBikeNoteText;
  private ImageView mBikeNoteThumb;
  private long mThumbMod = -1L;
  private LinearLayout mBikeNoteBtn;
  private ImageView mBikeNoteBtnIcon;
  private TextView mBikeNoteBtnLabel;

  private int dp(int v)
  {
    return LinkTheme.dp(this, v);
  }

  @Override
  protected void onCreate(Bundle savedInstanceState)
  {
    super.onCreate(savedInstanceState);
    I18n.init(this);
    MapLibre.getInstance(getApplicationContext());
    mThemeMode = LinkTheme.getMode(this);
    mTheme = LinkTheme.of(this);
    mTheme.applyWindow(this);
    Window w = getWindow();
    if (w != null)
    {
      w.setStatusBarColor(Color.TRANSPARENT);
      w.setNavigationBarColor(Color.TRANSPARENT);
      WindowCompat.setDecorFitsSystemWindows(w, false);
      WindowInsetsControllerCompat ic = WindowCompat.getInsetsController(w, w.getDecorView());
      ic.setAppearanceLightStatusBars(true);
      ic.setAppearanceLightNavigationBars(true);
    }

    Intent intent = getIntent();
    mMode = intent.getIntExtra(EXTRA_MODE, MODE_PIN);
    String title = intent.getStringExtra(EXTRA_TITLE);
    if (title == null)
      title = "";
    mSubtitle = intent.getStringExtra(EXTRA_SUBTITLE);
    if (mSubtitle == null)
      mSubtitle = "";
    mLat = intent.getDoubleExtra(EXTRA_LAT, 0);
    mLon = intent.getDoubleExtra(EXTRA_LON, 0);
    mZoom = intent.getDoubleExtra(EXTRA_ZOOM, 16);
    mStartColor = intent.getIntExtra(EXTRA_START_COLOR, DEFAULT_START);
    mEndColor = intent.getIntExtra(EXTRA_END_COLOR, VIA);
    mLine = InteractiveMap.consumePendingLine();

    FrameLayout root = new FrameLayout(this);
    root.setBackgroundColor(LIGHT_BG);

    mMapView = new MapView(this);
    mMapView.onCreate(savedInstanceState);
    root.addView(mMapView, new FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT,
                                                        ViewGroup.LayoutParams.MATCH_PARENT));

    // Floating Top Cockpit Bar
    mTopBar = new LinearLayout(this);
    mTopBar.setOrientation(LinearLayout.HORIZONTAL);
    mTopBar.setGravity(Gravity.CENTER_VERTICAL);

    ImageView back = mTheme.backButton(this, () -> LinkTheme.navigateBack(this));
    back.setBackground(mTheme.cardBg(this));
    mTopBar.addView(back, new LinearLayout.LayoutParams(dp(44), dp(44)));

    LinearLayout titlePill = new LinearLayout(this);
    titlePill.setOrientation(LinearLayout.VERTICAL);
    titlePill.setPadding(dp(14), dp(8), dp(14), dp(8));
    titlePill.setBackground(mTheme.cardBg(this));
    TextView tvTitle = text(title, 16, true, mTheme.text);
    tvTitle.setSingleLine(true);
    tvTitle.setEllipsize(TextUtils.TruncateAt.END);
    titlePill.addView(tvTitle);
    if (!mSubtitle.isEmpty() && mMode != MODE_RIDE)
    {
      TextView tvSub = text(mSubtitle, 13, false, mTheme.dim);
      tvSub.setSingleLine(true);
      tvSub.setEllipsize(TextUtils.TruncateAt.END);
      titlePill.addView(tvSub);
    }
    LinearLayout.LayoutParams tpLp = new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f);
    tpLp.leftMargin = dp(10);
    tpLp.rightMargin = dp(10);
    mTopBar.addView(titlePill, tpLp);

    ImageView recenter = new ImageView(this);
    int pad10 = dp(10);
    recenter.setPadding(pad10, pad10, pad10, pad10);
    recenter.setScaleType(ImageView.ScaleType.CENTER_INSIDE);
    recenter.setImageDrawable(LinkTheme.recenterIcon(this, mTheme.text));
    recenter.setBackground(mTheme.cardBg(this));
    recenter.setContentDescription(mLine != null && mLine.length >= 4 ? I18n.t("Fit route") : I18n.t("Re-center"));
    recenter.setOnClickListener(v -> recenterCamera(true));
    mTopBar.addView(recenter, new LinearLayout.LayoutParams(dp(44), dp(44)));

    FrameLayout.LayoutParams topLp = new FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT,
                                                                  ViewGroup.LayoutParams.WRAP_CONTENT, Gravity.TOP);
    root.addView(mTopBar, topLp);

    // Floating Bottom Cockpit Card (Bike or Ride)
    if (mMode == MODE_BIKE || (mMode == MODE_RIDE && !mSubtitle.isEmpty()))
    {
      mBottomCard = new LinearLayout(this);
      mBottomCard.setOrientation(LinearLayout.VERTICAL);
      mBottomCard.setPadding(dp(16), dp(14), dp(16), dp(14));
      mBottomCard.setBackground(mTheme.cardBg(this));

      if (mMode == MODE_BIKE)
        buildBikeBottomCard();
      else
      {
        TextView stats = text(mSubtitle, 15, true, mTheme.text);
        stats.setSingleLine(true);
        stats.setEllipsize(TextUtils.TruncateAt.END);
        stats.setGravity(Gravity.CENTER);
        mBottomCard.addView(stats);
      }

      FrameLayout.LayoutParams botLp = new FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT,
                                                                    ViewGroup.LayoutParams.WRAP_CONTENT,
                                                                    Gravity.BOTTOM);
      root.addView(mBottomCard, botLp);
    }

    ViewCompat.setOnApplyWindowInsetsListener(root, (v, insets) -> {
      Insets bars = insets.getInsets(WindowInsetsCompat.Type.systemBars());
      int m16 = dp(16);
      FrameLayout.LayoutParams tLp = (FrameLayout.LayoutParams) mTopBar.getLayoutParams();
      tLp.setMargins(bars.left + m16, bars.top + m16, bars.right + m16, 0);
      mTopBar.setLayoutParams(tLp);
      if (mBottomCard != null)
      {
        FrameLayout.LayoutParams bLp = (FrameLayout.LayoutParams) mBottomCard.getLayoutParams();
        bLp.setMargins(bars.left + m16, 0, bars.right + m16, bars.bottom + m16);
        mBottomCard.setLayoutParams(bLp);
      }
      return WindowInsetsCompat.CONSUMED;
    });

    setContentView(root);
    initMap();
  }

  private void buildBikeBottomCard()
  {
    mBikeNoteBar = new LinearLayout(this);
    mBikeNoteBar.setOrientation(LinearLayout.HORIZONTAL);
    mBikeNoteBar.setGravity(Gravity.CENTER_VERTICAL);
    mBikeNoteBar.setMinimumHeight(dp(52));
    mBikeNoteBar.setPadding(dp(12), dp(8), dp(12), dp(8));
    mBikeNoteBar.setBackground(mTheme.recessedBg(this, 14));
    mBikeNoteBar.setOnClickListener(v -> startActivity(new Intent(this, BikeNoteActivity.class)));

    mBikeNoteIcon = new ImageView(this);
    mBikeNoteIcon.setScaleType(ImageView.ScaleType.CENTER_INSIDE);
    LinearLayout.LayoutParams iconLp = new LinearLayout.LayoutParams(dp(30), dp(20));
    iconLp.rightMargin = dp(10);
    mBikeNoteBar.addView(mBikeNoteIcon, iconLp);

    mBikeNoteText = text("", 15, false, mTheme.text);
    mBikeNoteText.setMaxLines(2);
    mBikeNoteText.setEllipsize(TextUtils.TruncateAt.END);
    mBikeNoteBar.addView(mBikeNoteText, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));

    mBikeNoteThumb = new ImageView(this);
    mBikeNoteThumb.setScaleType(ImageView.ScaleType.CENTER_CROP);
    mBikeNoteThumb.setClipToOutline(true);
    mBikeNoteThumb.setBackground(LinkTheme.rounded(mTheme.subtle, 0, 0, dp(8)));
    LinearLayout.LayoutParams thLp = new LinearLayout.LayoutParams(dp(38), dp(38));
    thLp.leftMargin = dp(8);
    mBikeNoteBar.addView(mBikeNoteThumb, thLp);

    TextView chev = text("›", 20, false, mTheme.dim);
    chev.setPadding(dp(8), 0, 0, 0);
    mBikeNoteBar.addView(chev);

    LinearLayout.LayoutParams barLp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT,
                                                                   ViewGroup.LayoutParams.WRAP_CONTENT);
    barLp.bottomMargin = dp(10);
    mBottomCard.addView(mBikeNoteBar, barLp);

    LinearLayout actions = new LinearLayout(this);
    actions.setOrientation(LinearLayout.HORIZONTAL);

    TextView walk = mTheme.button(this, I18n.t("Walk to bike"), true, this::walkToBike);
    walk.setMinHeight(dp(50));
    actions.addView(walk, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));

    mBikeNoteBtn = new LinearLayout(this);
    mBikeNoteBtn.setOrientation(LinearLayout.HORIZONTAL);
    mBikeNoteBtn.setGravity(Gravity.CENTER);
    mBikeNoteBtn.setMinimumHeight(dp(50));
    mBikeNoteBtn.setPadding(dp(12), dp(10), dp(12), dp(10));
    mBikeNoteBtn.setOnClickListener(v -> startActivity(new Intent(this, BikeNoteActivity.class)));
    mBikeNoteBtnIcon = new ImageView(this);
    mBikeNoteBtnIcon.setScaleType(ImageView.ScaleType.CENTER_INSIDE);
    mBikeNoteBtn.addView(mBikeNoteBtnIcon, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, dp(20)));
    mBikeNoteBtnLabel = text("", 15, true, mTheme.text);
    mBikeNoteBtnLabel.setSingleLine(true);
    mBikeNoteBtnLabel.setEllipsize(TextUtils.TruncateAt.END);
    mBikeNoteBtnLabel.setPadding(dp(8), 0, 0, 0);
    mBikeNoteBtn.addView(mBikeNoteBtnLabel);

    LinearLayout.LayoutParams nbLp = new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.MATCH_PARENT, 1f);
    nbLp.leftMargin = dp(10);
    actions.addView(mBikeNoteBtn, nbLp);
    mBottomCard.addView(actions);
  }

  private void refreshBikeBottom()
  {
    if (mMode != MODE_BIKE || mBikeNoteBar == null)
      return;
    BikeStore store = BikeStore.get(this);
    boolean hasText = !store.note().isEmpty();
    boolean hasPhoto = store.hasPhoto();
    boolean saved = hasText || hasPhoto;

    mBikeNoteBar.setVisibility(saved ? View.VISIBLE : View.GONE);
    if (saved)
    {
      mBikeNoteIcon.setImageDrawable(LinkTheme.noteIcon(this, hasText, hasPhoto, mTheme.accent));
      mBikeNoteText.setText(hasText ? store.note() : I18n.t("Parking photo saved"));
      if (hasPhoto)
      {
        File pf = store.photo();
        long mod = pf.lastModified();
        if (mThumbMod != mod)
        {
          mThumbMod = mod;
          mBikeNoteThumb.setImageBitmap(decodeThumb(pf, dp(38)));
        }
        mBikeNoteThumb.setVisibility(View.VISIBLE);
      }
      else
      {
        mBikeNoteThumb.setVisibility(View.GONE);
      }
    }

    String lbl = hasText && hasPhoto ? I18n.t("Note & photo")
                 : hasPhoto          ? I18n.t("Photo")
                 : hasText           ? I18n.t("Note")
                                     : I18n.t("Add note");
    mBikeNoteBtnLabel.setText(lbl);
    mBikeNoteBtnIcon.setImageDrawable(LinkTheme.noteIcon(this, hasText, hasPhoto, saved ? mTheme.accent : mTheme.text));
    mBikeNoteBtn.setBackground(saved ? LinkTheme.rounded(mTheme.subtle, Math.round(LinkTheme.dp(this, 1.5f)), mTheme.accent, dp(14))
                                     : LinkTheme.rounded(mTheme.subtle, Math.max(1, dp(1)), mTheme.stroke, dp(14)));
  }

  private static Bitmap decodeThumb(File file, int targetPx)
  {
    BitmapFactory.Options o = new BitmapFactory.Options();
    o.inJustDecodeBounds = true;
    BitmapFactory.decodeFile(file.getPath(), o);
    int sample = 1;
    while (o.outWidth / (sample * 2) >= targetPx && o.outHeight / (sample * 2) >= targetPx)
      sample *= 2;
    o.inJustDecodeBounds = false;
    o.inSampleSize = sample;
    return BitmapFactory.decodeFile(file.getPath(), o);
  }

  private void walkToBike()
  {
    Uri nav = Uri.parse("google.navigation:q=" + mLat + "," + mLon + "&mode=w");
    Uri geo = Uri.parse("geo:" + mLat + "," + mLon + "?q=" + mLat + "," + mLon + "(RYDNEX)");
    try
    {
      startActivity(new Intent(Intent.ACTION_VIEW, nav));
    }
    catch (ActivityNotFoundException e)
    {
      try
      {
        startActivity(new Intent(Intent.ACTION_VIEW, geo));
      }
      catch (ActivityNotFoundException ignored)
      {
      }
    }
  }

  private void initMap()
  {
    String styleJson = readAsset(this, "mapstyle/rydnex-light.json");
    mMapView.getMapAsync(map -> {
      if (mDestroyed)
        return;
      mMap = map;
      UiSettings ui = map.getUiSettings();
      ui.setZoomGesturesEnabled(true);
      ui.setScrollGesturesEnabled(true);
      ui.setRotateGesturesEnabled(false);
      ui.setTiltGesturesEnabled(false);
      ui.setCompassEnabled(false);
      ui.setLogoEnabled(false);
      ui.setAttributionEnabled(false);

      int casing = Color.WHITE;
      Style.Builder builder = new Style.Builder().fromJson(styleJson);
      if (mLine != null && mLine.length >= 4)
      {
        GeoJsonSource route = new GeoJsonSource("route");
        route.setGeoJson(routeGeoJson(mLine));
        builder.withSource(route);
        builder.withLayer(new LineLayer("route-casing", "route").withProperties(
            PropertyFactory.lineCap(Property.LINE_CAP_ROUND), PropertyFactory.lineJoin(Property.LINE_JOIN_ROUND),
            PropertyFactory.lineColor(casing), PropertyFactory.lineWidth(7f)));
        builder.withLayer(new LineLayer("route-line", "route").withProperties(
            PropertyFactory.lineCap(Property.LINE_CAP_ROUND), PropertyFactory.lineJoin(Property.LINE_JOIN_ROUND),
            PropertyFactory.lineColor(VIA), PropertyFactory.lineWidth(4f)));

        GeoJsonSource endpoints = new GeoJsonSource("route-endpoints");
        endpoints.setGeoJson(endpointsGeoJson(mLine, mStartColor, mEndColor));
        builder.withSource(endpoints);
        builder.withLayer(new CircleLayer("route-endpoints-casing", "route-endpoints").withProperties(
            PropertyFactory.circleColor(casing), PropertyFactory.circleRadius(9.5f)));
        builder.withLayer(new CircleLayer("route-endpoints-fill", "route-endpoints").withProperties(
            PropertyFactory.circleColor(Expression.get("color")), PropertyFactory.circleRadius(7f)));
      }
      else
      {
        builder.withImage("rydnex-pin", pinBitmap(this, mEndColor, casing));
        GeoJsonSource pinSrc = new GeoJsonSource("pin");
        pinSrc.setGeoJson(pointGeoJson(mLat, mLon));
        builder.withSource(pinSrc);
        builder.withLayer(new SymbolLayer("pin-layer", "pin").withProperties(
            PropertyFactory.iconImage("rydnex-pin"),
            PropertyFactory.iconAllowOverlap(true),
            PropertyFactory.iconAnchor(Property.ICON_ANCHOR_BOTTOM)));
      }
      map.setStyle(builder, style -> recenterCamera(false));
    });
  }

  private void recenterCamera(boolean animate)
  {
    if (mMap == null)
      return;
    if (mLine != null && mLine.length >= 4)
    {
      double minLat = 90, maxLat = -90, minLon = 180, maxLon = -180;
      for (int i = 0; i + 1 < mLine.length; i += 2)
      {
        minLat = Math.min(minLat, mLine[i]);
        maxLat = Math.max(maxLat, mLine[i]);
        minLon = Math.min(minLon, mLine[i + 1]);
        maxLon = Math.max(maxLon, mLine[i + 1]);
      }
      if (maxLat - minLat >= 1e-4 || maxLon - minLon >= 1e-4)
      {
        LatLngBounds bounds = new LatLngBounds.Builder()
            .include(new LatLng(minLat, minLon))
            .include(new LatLng(maxLat, maxLon))
            .build();
        int padH = dp(48);
        int padTop = dp(104);
        int padBot = dp(120);
        if (animate)
          mMap.animateCamera(CameraUpdateFactory.newLatLngBounds(bounds, padH, padTop, padH, padBot), 300);
        else
          mMap.moveCamera(CameraUpdateFactory.newLatLngBounds(bounds, padH, padTop, padH, padBot));
        return;
      }
    }
    LatLng target = new LatLng(mLat, mLon);
    if (animate)
      mMap.animateCamera(CameraUpdateFactory.newLatLngZoom(target, (float) mZoom), 250);
    else
      mMap.moveCamera(CameraUpdateFactory.newLatLngZoom(target, (float) mZoom));
  }

  @Override
  protected void onStart()
  {
    super.onStart();
    mMapView.onStart();
  }

  @Override
  protected void onResume()
  {
    super.onResume();
    if (mTheme != null && (!LinkTheme.getMode(this).equals(mThemeMode) || LinkTheme.isDark(this) != mTheme.dark))
    {
      recreate();
      return;
    }
    mMapView.onResume();
    refreshBikeBottom();
  }

  @Override
  protected void onPause()
  {
    mMapView.onPause();
    super.onPause();
  }

  @Override
  protected void onStop()
  {
    mMapView.onStop();
    super.onStop();
  }

  @Override
  protected void onSaveInstanceState(Bundle outState)
  {
    super.onSaveInstanceState(outState);
    mMapView.onSaveInstanceState(outState);
  }

  @Override
  public void onLowMemory()
  {
    super.onLowMemory();
    mMapView.onLowMemory();
  }

  @Override
  protected void onDestroy()
  {
    mDestroyed = true;
    mMap = null;
    mMapView.onDestroy();
    super.onDestroy();
  }

  @Override
  public void onBackPressed()
  {
    LinkTheme.navigateBack(this);
  }

  private TextView text(String s, float sp, boolean bold, int color)
  {
    TextView t = new TextView(this);
    t.setText(s);
    LinkTheme.setTextSize(t, sp);
    t.setTextColor(color);
    if (bold)
      t.setTypeface(Typeface.create(Typeface.DEFAULT, Typeface.BOLD));
    return t;
  }

  private static String readAsset(Context ctx, String name)
  {
    try (InputStream in = ctx.getAssets().open(name))
    {
      ByteArrayOutputStream out = new ByteArrayOutputStream();
      byte[] buf = new byte[8192];
      int n;
      while ((n = in.read(buf)) > 0)
        out.write(buf, 0, n);
      return out.toString(StandardCharsets.UTF_8.name());
    }
    catch (IOException e)
    {
      return "{\"version\":8,\"sources\":{},\"layers\":[{\"id\":\"bg\",\"type\":\"background\",\"paint\":{\"background-color\":\"#F5F5F6\"}}]}";
    }
  }

  private static String routeGeoJson(double[] line)
  {
    int stride = Math.max(1, line.length / 2 / 2000);
    StringBuilder coords = new StringBuilder(line.length * 16);
    boolean first = true;
    for (int i = 0; i + 1 < line.length; i += 2 * stride)
    {
      if (!first)
        coords.append(',');
      first = false;
      coords.append(String.format(Locale.US, "[%.6f,%.6f]", line[i + 1], line[i]));
    }
    return "{\"type\":\"FeatureCollection\",\"features\":[{"
        + "\"type\":\"Feature\",\"geometry\":{\"type\":\"LineString\",\"coordinates\":["
        + coords + "]},\"properties\":{}}]}";
  }

  private static String endpointsGeoJson(double[] line, int startColor, int endColor)
  {
    double startLat = line[0];
    double startLon = line[1];
    double endLat = line[line.length - 2];
    double endLon = line[line.length - 1];
    String startHex = String.format(Locale.US, "#%06X", 0xFFFFFF & startColor);
    String endHex = String.format(Locale.US, "#%06X", 0xFFFFFF & endColor);
    return "{\"type\":\"FeatureCollection\",\"features\":["
        + String.format(Locale.US,
            "{\"type\":\"Feature\",\"geometry\":{\"type\":\"Point\",\"coordinates\":[%.6f,%.6f]},"
                + "\"properties\":{\"role\":\"start\",\"color\":\"%s\"}}",
            startLon, startLat, startHex)
        + ","
        + String.format(Locale.US,
            "{\"type\":\"Feature\",\"geometry\":{\"type\":\"Point\",\"coordinates\":[%.6f,%.6f]},"
                + "\"properties\":{\"role\":\"end\",\"color\":\"%s\"}}",
            endLon, endLat, endHex)
        + "]}";
  }

  private static String pointGeoJson(double lat, double lon)
  {
    return String.format(Locale.US,
        "{\"type\":\"FeatureCollection\",\"features\":[{"
            + "\"type\":\"Feature\",\"geometry\":{\"type\":\"Point\",\"coordinates\":[%.6f,%.6f]},"
            + "\"properties\":{}}]}",
        lon, lat);
  }

  private static Bitmap pinBitmap(Context ctx, int color, int innerColor)
  {
    float d = ctx.getResources().getDisplayMetrics().density;
    Bitmap b = Bitmap.createBitmap((int) (48 * d), (int) (48 * d), Bitmap.Config.ARGB_8888);
    Canvas c = new Canvas(b);
    Paint p = new Paint(Paint.ANTI_ALIAS_FLAG);
    float r = 13 * d, cx = 24 * d, cy = 15 * d;
    Path pin = new Path();
    pin.moveTo(cx, 46 * d);
    pin.lineTo(cx - r * 0.72f, cy + r * 0.55f);
    pin.lineTo(cx + r * 0.72f, cy + r * 0.55f);
    pin.close();
    p.setColor(color);
    c.drawPath(pin, p);
    c.drawCircle(cx, cy, r, p);
    p.setColor(innerColor);
    c.drawCircle(cx, cy, r * 0.42f, p);
    return b;
  }
}

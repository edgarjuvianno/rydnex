package id.moto.nav.moto;

import android.app.Dialog;
import android.content.Context;
import android.graphics.Canvas;
import android.graphics.ColorFilter;
import android.graphics.Outline;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.PixelFormat;
import android.graphics.Rect;
import android.graphics.Typeface;
import android.graphics.drawable.Drawable;
import android.os.Bundle;
import android.text.TextUtils;
import android.util.TypedValue;
import android.view.Gravity;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;
import android.view.ViewOutlineProvider;
import android.view.Window;
import android.widget.FrameLayout;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.TextView;
import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.appcompat.app.AppCompatActivity;
import androidx.core.view.WindowCompat;
import androidx.core.view.WindowInsetsCompat;
import androidx.core.view.WindowInsetsControllerCompat;
import androidx.fragment.app.DialogFragment;
import androidx.fragment.app.FragmentManager;
import id.moto.nav.engine.map.MapSceneController;
import id.moto.nav.engine.packs.IslandPackManager;
import java.util.ArrayList;
import java.util.List;
import org.maplibre.android.MapLibre;
import org.maplibre.android.camera.CameraUpdateFactory;
import org.maplibre.android.geometry.LatLng;
import org.maplibre.android.geometry.LatLngBounds;
import org.maplibre.android.maps.MapLibreMap;
import org.maplibre.android.maps.MapView;
import org.maplibre.android.maps.Style;
import org.maplibre.android.maps.UiSettings;
import org.maplibre.android.style.layers.CircleLayer;
import org.maplibre.android.style.layers.LineLayer;
import org.maplibre.android.style.layers.Property;
import org.maplibre.android.style.layers.PropertyFactory;
import org.maplibre.android.style.sources.GeoJsonSource;
import org.maplibre.geojson.Feature;
import org.maplibre.geojson.FeatureCollection;
import org.maplibre.geojson.LineString;
import org.maplibre.geojson.Point;

/**
 * Offline MapLibre preview of a recorded trip route with scrub-highlight dot and fullscreen viewer.
 */
public final class MotoTripMapView extends FrameLayout
{
  private static final String SRC_ROUTE = "trip-route-src";
  private static final String SRC_START = "trip-start-src";
  private static final String SRC_END = "trip-end-src";
  private static final String SRC_SCRUB = "trip-scrub-src";
  private static final String LYR_CASING = "trip-route-casing";
  private static final String LYR_LINE = "trip-route-line";
  private static final String LYR_START = "trip-start-dot";
  private static final String LYR_END = "trip-end-dot";
  private static final String LYR_SCRUB = "trip-scrub-dot";
  private static final int COLOR_START = 0xFF16A34A;
  private static final int COLOR_SCRUB = 0xFFFFD23F;
  private static final int COLOR_CASING_DAY = 0xFFFFFFFF;
  private static final int COLOR_CASING_NIGHT = 0xFF14202E;
  private static final String FULLSCREEN_TAG = "moto_trip_map_fullscreen";

  private final MotoColors mColors;
  private final double[] mPath;
  private final MapView mMapView;
  private final View mClickOverlay;
  private final FrameLayout mExpandButton;
  private @Nullable GeoJsonSource mScrubSource;
  private int mHighlightIndex = -1;
  private boolean mDestroyed;

  public MotoTripMapView(@NonNull Context context, @NonNull double[] path, @NonNull MotoColors colors)
  {
    super(context);
    mColors = colors;
    mPath = path;
    MapLibre.getInstance(context.getApplicationContext());

    final float radiusPx = MotoUiScale.dp(context, 16);
    setBackground(MotoColors.rounded(colors.card, (int) radiusPx));
    setClipToOutline(true);
    setOutlineProvider(new ViewOutlineProvider()
    {
      @Override
      public void getOutline(View view, Outline outline)
      {
        outline.setRoundRect(0, 0, view.getWidth(), view.getHeight(), radiusPx);
      }
    });

    mMapView = new MapView(context);
    addView(mMapView, new LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));

    // Transparent overlay intercepts taps so MapView does not swallow preview clicks.
    mClickOverlay = new View(context);
    mClickOverlay.setClickable(true);
    mClickOverlay.setFocusable(true);
    mClickOverlay.setContentDescription(MotoI18n.t("Expand map"));
    addView(mClickOverlay, new LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));

    mExpandButton = new FrameLayout(context);
    mExpandButton.setClickable(true);
    mExpandButton.setFocusable(true);
    mExpandButton.setContentDescription(MotoI18n.t("Expand map"));
    ImageView expandIcon = new ImageView(context);
    expandIcon.setImageDrawable(new ExpandIconDrawable(context, colors.text));
    expandIcon.setScaleType(ImageView.ScaleType.CENTER_INSIDE);
    int iconPad = MotoUiScale.dp(context, 7);
    expandIcon.setPadding(iconPad, iconPad, iconPad, iconPad);
    expandIcon.setBackground(MotoColors.hudSurface(context, colors, 9));
    int visualSize = MotoUiScale.dp(context, 34);
    int visualInset = MotoUiScale.dp(context, 7);
    LayoutParams visualLp = new LayoutParams(visualSize, visualSize, Gravity.TOP | Gravity.END);
    visualLp.setMargins(0, visualInset, visualInset, 0);
    mExpandButton.addView(expandIcon, visualLp);
    int touchSize = MotoUiScale.dp(context, 48);
    addView(mExpandButton, new LayoutParams(touchSize, touchSize, Gravity.TOP | Gravity.END));

    mMapView.onCreate(null);
    mMapView.getMapAsync(map -> {
      if (mDestroyed)
        return;
      UiSettings ui = map.getUiSettings();
      ui.setAllGesturesEnabled(false);
      ui.setAttributionEnabled(false);
      ui.setLogoEnabled(false);
      ui.setCompassEnabled(false);

      String styleJson = MapSceneController.buildOfflineStyleJson(
          context, IslandPackManager.get(context).mapsDir(), colors.dark);
      if (styleJson == null || styleJson.isEmpty())
        return;
      map.setStyle(new Style.Builder().fromJson(styleJson), style -> {
        if (mDestroyed)
          return;
        MapSceneController.applyLightMapStyle(style, true);
        mScrubSource = installRouteLayers(style, mPath, colors, true);
        applyScrubPoint();
        fitCamera(map, mPath, MotoUiScale.dp(context, 28), false);
      });
    });
  }

  public void setOnExpandClickListener(@Nullable OnClickListener listener)
  {
    mClickOverlay.setOnClickListener(listener);
    mExpandButton.setOnClickListener(listener);
  }

  public void setHighlight(int pathIndex)
  {
    if (mHighlightIndex == pathIndex)
      return;
    mHighlightIndex = pathIndex;
    applyScrubPoint();
  }

  private void applyScrubPoint()
  {
    if (mScrubSource == null)
      return;
    int offset = mHighlightIndex * 2;
    if (mHighlightIndex < 0 || offset + 1 >= mPath.length)
    {
      mScrubSource.setGeoJson(FeatureCollection.fromFeatures(new Feature[0]));
      return;
    }
    Point pt = Point.fromLngLat(mPath[offset + 1], mPath[offset]);
    mScrubSource.setGeoJson(Feature.fromGeometry(pt));
  }

  public void onStart()
  {
    mMapView.onStart();
  }

  public void onResume()
  {
    mMapView.onResume();
  }

  public void onPause()
  {
    mMapView.onPause();
  }

  public void onStop()
  {
    mMapView.onStop();
  }

  public void onLowMemory()
  {
    mMapView.onLowMemory();
  }

  public void onSaveInstanceState(@NonNull Bundle outState)
  {
    mMapView.onSaveInstanceState(outState);
  }

  public void onDestroy()
  {
    mDestroyed = true;
    mScrubSource = null;
    mMapView.onDestroy();
  }

  public static void showFullscreen(@NonNull AppCompatActivity activity, @NonNull String title,
                                    @Nullable String subtitle, @Nullable String statsLine, @NonNull double[] path)
  {
    if (path.length < 4 || activity.isFinishing() || activity.isDestroyed())
      return;
    FragmentManager fm = activity.getSupportFragmentManager();
    if (fm.findFragmentByTag(FULLSCREEN_TAG) != null)
      return;
    FullscreenDialog dialog = new FullscreenDialog();
    Bundle args = new Bundle();
    args.putString(FullscreenDialog.ARG_TITLE, title);
    args.putString(FullscreenDialog.ARG_SUBTITLE, subtitle == null ? "" : subtitle);
    args.putString(FullscreenDialog.ARG_STATS, statsLine == null ? "" : statsLine);
    args.putDoubleArray(FullscreenDialog.ARG_PATH, path);
    dialog.setArguments(args);
    dialog.show(fm, FULLSCREEN_TAG);
  }

  @Nullable
  private static GeoJsonSource installRouteLayers(@NonNull Style style, @NonNull double[] path,
                                                  @NonNull MotoColors colors, boolean includeScrub)
  {
    if (path.length < 4)
      return null;
    List<Point> points = new ArrayList<>(path.length / 2);
    for (int i = 0; i + 1 < path.length; i += 2)
      points.add(Point.fromLngLat(path[i + 1], path[i]));
    if (points.size() < 2)
      return null;

    style.addSource(new GeoJsonSource(SRC_ROUTE, Feature.fromGeometry(LineString.fromLngLats(points))));
    style.addSource(new GeoJsonSource(SRC_START, Feature.fromGeometry(points.get(0))));
    style.addSource(new GeoJsonSource(SRC_END, Feature.fromGeometry(points.get(points.size() - 1))));

    int casingColor = colors.dark ? COLOR_CASING_NIGHT : COLOR_CASING_DAY;
    style.addLayer(new LineLayer(LYR_CASING, SRC_ROUTE).withProperties(
        PropertyFactory.lineColor(casingColor),
        PropertyFactory.lineWidth(7.5f),
        PropertyFactory.lineCap(Property.LINE_CAP_ROUND),
        PropertyFactory.lineJoin(Property.LINE_JOIN_ROUND)));

    style.addLayer(new LineLayer(LYR_LINE, SRC_ROUTE).withProperties(
        PropertyFactory.lineColor(colors.accent),
        PropertyFactory.lineWidth(4.5f),
        PropertyFactory.lineCap(Property.LINE_CAP_ROUND),
        PropertyFactory.lineJoin(Property.LINE_JOIN_ROUND)));

    style.addLayer(new CircleLayer(LYR_START, SRC_START).withProperties(
        PropertyFactory.circleColor(COLOR_START),
        PropertyFactory.circleRadius(5.5f),
        PropertyFactory.circleStrokeColor(0xFFFFFFFF),
        PropertyFactory.circleStrokeWidth(1.5f)));

    style.addLayer(new CircleLayer(LYR_END, SRC_END).withProperties(
        PropertyFactory.circleColor(colors.accent),
        PropertyFactory.circleRadius(5.5f),
        PropertyFactory.circleStrokeColor(0xFFFFFFFF),
        PropertyFactory.circleStrokeWidth(1.5f)));

    if (!includeScrub)
      return null;

    GeoJsonSource scrubSource = new GeoJsonSource(SRC_SCRUB, FeatureCollection.fromFeatures(new Feature[0]));
    style.addSource(scrubSource);
    style.addLayer(new CircleLayer(LYR_SCRUB, SRC_SCRUB).withProperties(
        PropertyFactory.circleColor(COLOR_SCRUB),
        PropertyFactory.circleRadius(6.5f),
        PropertyFactory.circleStrokeColor(COLOR_CASING_NIGHT),
        PropertyFactory.circleStrokeWidth(2.0f)));
    return scrubSource;
  }

  private static void fitCamera(@NonNull MapLibreMap map, @NonNull double[] path, int paddingPx, boolean animate)
  {
    fitCamera(map, path, paddingPx, paddingPx, paddingPx, paddingPx, animate);
  }

  private static void fitCamera(@NonNull MapLibreMap map, @NonNull double[] path, int padLeft, int padTop,
                                int padRight, int padBottom, boolean animate)
  {
    if (path.length < 4)
      return;
    double minLat = 90, maxLat = -90, minLon = 180, maxLon = -180;
    for (int i = 0; i + 1 < path.length; i += 2)
    {
      double lat = path[i];
      double lon = path[i + 1];
      if (lat < minLat) minLat = lat;
      if (lat > maxLat) maxLat = lat;
      if (lon < minLon) minLon = lon;
      if (lon > maxLon) maxLon = lon;
    }
    double latSpan = maxLat - minLat;
    double lonSpan = maxLon - minLon;
    if (latSpan < 1e-4 && lonSpan < 1e-4)
    {
      LatLng center = new LatLng((minLat + maxLat) * 0.5, (minLon + maxLon) * 0.5);
      if (animate)
        map.animateCamera(CameraUpdateFactory.newLatLngZoom(center, 15.5), 250);
      else
        map.moveCamera(CameraUpdateFactory.newLatLngZoom(center, 15.5));
      return;
    }
    LatLngBounds bounds = new LatLngBounds.Builder()
        .include(new LatLng(minLat, minLon))
        .include(new LatLng(maxLat, maxLon))
        .build();
    if (animate)
      map.animateCamera(CameraUpdateFactory.newLatLngBounds(bounds, padLeft, padTop, padRight, padBottom), 300);
    else
      map.moveCamera(CameraUpdateFactory.newLatLngBounds(bounds, padLeft, padTop, padRight, padBottom));
  }

  public static final class FullscreenDialog extends DialogFragment
  {
    static final String ARG_TITLE = "title";
    static final String ARG_SUBTITLE = "subtitle";
    static final String ARG_STATS = "stats";
    static final String ARG_PATH = "path";

    private @Nullable MapView mMapView;
    private @Nullable MapLibreMap mMap;
    private @Nullable double[] mPath;
    private boolean mDestroyed;

    @Override
    public void onCreate(@Nullable Bundle savedInstanceState)
    {
      super.onCreate(savedInstanceState);
      setStyle(DialogFragment.STYLE_NO_TITLE, android.R.style.Theme_Black_NoTitleBar_Fullscreen);
    }

    @NonNull
    @Override
    public Dialog onCreateDialog(@Nullable Bundle savedInstanceState)
    {
      Dialog dialog = super.onCreateDialog(savedInstanceState);
      Window w = dialog.getWindow();
      if (w != null)
      {
        WindowCompat.setDecorFitsSystemWindows(w, false);
        WindowInsetsControllerCompat bars = WindowCompat.getInsetsController(w, w.getDecorView());
        bars.setSystemBarsBehavior(WindowInsetsControllerCompat.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE);
        bars.hide(WindowInsetsCompat.Type.systemBars());
      }
      return dialog;
    }

    @Nullable
    @Override
    public View onCreateView(@NonNull LayoutInflater inflater, @Nullable ViewGroup container,
                             @Nullable Bundle savedInstanceState)
    {
      mDestroyed = false;
      Context ctx = requireContext();
      MapLibre.getInstance(ctx.getApplicationContext());
      MotoColors colors = MotoColors.of(ctx);
      Bundle args = getArguments();
      String title = args != null ? args.getString(ARG_TITLE, "") : "";
      String subtitle = args != null ? args.getString(ARG_SUBTITLE, "") : "";
      String stats = args != null ? args.getString(ARG_STATS, "") : "";
      mPath = args != null ? args.getDoubleArray(ARG_PATH) : null;

      FrameLayout root = new FrameLayout(ctx);
      root.setBackgroundColor(colors.background);

      mMapView = new MapView(ctx);
      root.addView(mMapView, new FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT,
                                                          ViewGroup.LayoutParams.MATCH_PARENT));

      // Top floating HUD bar.
      int pad12 = MotoUiScale.dp(ctx, 12);
      int pad8 = MotoUiScale.dp(ctx, 8);
      int btn48 = MotoUiScale.dp(ctx, 48);

      LinearLayout topBar = new LinearLayout(ctx);
      topBar.setOrientation(LinearLayout.HORIZONTAL);
      topBar.setGravity(Gravity.CENTER_VERTICAL);
      topBar.setPadding(pad8, pad8, pad12, pad8);
      topBar.setBackground(MotoColors.hudSurface(ctx, colors, 16));

      ImageView closeBtn = MotoColors.backButton(ctx, colors.surfaceHigh, colors.text,
                                                 v -> dismissAllowingStateLoss());
      closeBtn.setContentDescription(MotoI18n.t("Close"));
      topBar.addView(closeBtn, MotoColors.backParams(ctx));

      LinearLayout titles = new LinearLayout(ctx);
      titles.setOrientation(LinearLayout.VERTICAL);
      titles.setPadding(pad8, 0, pad8, 0);

      TextView titleView = new TextView(ctx);
      titleView.setText(title);
      titleView.setTextSize(TypedValue.COMPLEX_UNIT_SP, MotoUiScale.sp(ctx, 15));
      titleView.setTypeface(Typeface.DEFAULT_BOLD);
      titleView.setTextColor(colors.text);
      titleView.setMaxLines(1);
      titleView.setEllipsize(TextUtils.TruncateAt.END);
      titles.addView(titleView);

      if (!subtitle.isEmpty())
      {
        TextView subView = new TextView(ctx);
        subView.setText(subtitle);
        subView.setTextSize(TypedValue.COMPLEX_UNIT_SP, MotoUiScale.sp(ctx, 12));
        subView.setTextColor(colors.textDim);
        subView.setMaxLines(1);
        subView.setEllipsize(TextUtils.TruncateAt.END);
        titles.addView(subView);
      }
      topBar.addView(titles, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));

      if (!stats.isEmpty())
      {
        TextView statsPill = new TextView(ctx);
        statsPill.setText(stats);
        statsPill.setTextSize(TypedValue.COMPLEX_UNIT_SP, MotoUiScale.sp(ctx, 12));
        statsPill.setTypeface(Typeface.DEFAULT_BOLD);
        statsPill.setTextColor(colors.text);
        statsPill.setMaxLines(1);
        statsPill.setEllipsize(TextUtils.TruncateAt.END);
        statsPill.setPadding(pad12, MotoUiScale.dp(ctx, 6), pad12, MotoUiScale.dp(ctx, 6));
        statsPill.setBackground(MotoColors.hudSolidSurface(ctx, colors, 12));
        topBar.addView(statsPill);
      }

      FrameLayout.LayoutParams topLp = new FrameLayout.LayoutParams(
          ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT, Gravity.TOP);
      topLp.setMargins(pad12, pad12, pad12, 0);
      root.addView(topBar, topLp);

      // Bottom-right zoom + fit controls (48x48dp touch targets).
      LinearLayout controls = new LinearLayout(ctx);
      controls.setOrientation(LinearLayout.VERTICAL);

      TextView zoomIn = mapControlButton(ctx, colors, "+", MotoI18n.t("Zoom in"), v -> {
        if (mMap != null)
          mMap.animateCamera(CameraUpdateFactory.zoomIn(), 200);
      });
      TextView zoomOut = mapControlButton(ctx, colors, "\u2212", MotoI18n.t("Zoom out"), v -> {
        if (mMap != null)
          mMap.animateCamera(CameraUpdateFactory.zoomOut(), 200);
      });
      TextView fitBtn = mapControlButton(ctx, colors, "Fit", MotoI18n.t("Fit route"), v -> {
        if (mMap != null && mPath != null)
          fitCamera(mMap, mPath, MotoUiScale.dp(ctx, 48), MotoUiScale.dp(ctx, 104), MotoUiScale.dp(ctx, 84),
                    MotoUiScale.dp(ctx, 48), true);
      });
      fitBtn.setTextSize(TypedValue.COMPLEX_UNIT_SP, MotoUiScale.sp(ctx, 13));

      LinearLayout.LayoutParams ctrlLp = new LinearLayout.LayoutParams(btn48, btn48);
      controls.addView(zoomIn, ctrlLp);
      LinearLayout.LayoutParams zoomOutLp = new LinearLayout.LayoutParams(btn48, btn48);
      zoomOutLp.topMargin = pad8;
      controls.addView(zoomOut, zoomOutLp);
      LinearLayout.LayoutParams fitLp = new LinearLayout.LayoutParams(btn48, btn48);
      fitLp.topMargin = pad8;
      controls.addView(fitBtn, fitLp);

      FrameLayout.LayoutParams ctrlsLp = new FrameLayout.LayoutParams(
          ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT, Gravity.BOTTOM | Gravity.END);
      ctrlsLp.setMargins(0, 0, pad12, pad12);
      root.addView(controls, ctrlsLp);

      mMapView.onCreate(savedInstanceState);
      mMapView.getMapAsync(map -> {
        if (mDestroyed)
          return;
        mMap = map;
        UiSettings ui = map.getUiSettings();
        ui.setAllGesturesEnabled(true);
        ui.setAttributionEnabled(false);
        ui.setLogoEnabled(false);
        ui.setCompassEnabled(false);

        String styleJson = MapSceneController.buildOfflineStyleJson(
            ctx, IslandPackManager.get(ctx).mapsDir(), colors.dark);
        if (styleJson == null || styleJson.isEmpty())
          return;
        map.setStyle(new Style.Builder().fromJson(styleJson), style -> {
          if (mDestroyed)
            return;
          MapSceneController.applyLightMapStyle(style, true);
          if (mPath != null)
          {
            installRouteLayers(style, mPath, colors, false);
            fitCamera(map, mPath, MotoUiScale.dp(ctx, 48), MotoUiScale.dp(ctx, 104), MotoUiScale.dp(ctx, 84),
                      MotoUiScale.dp(ctx, 48), false);
          }
        });
      });

      return root;
    }

    @NonNull
    private static TextView mapControlButton(@NonNull Context ctx, @NonNull MotoColors colors, @NonNull String label,
                                             @NonNull String desc, @NonNull View.OnClickListener onClick)
    {
      TextView btn = new TextView(ctx);
      btn.setText(label);
      btn.setTextSize(TypedValue.COMPLEX_UNIT_SP, MotoUiScale.sp(ctx, 20));
      btn.setTypeface(Typeface.DEFAULT_BOLD);
      btn.setTextColor(colors.text);
      btn.setGravity(Gravity.CENTER);
      btn.setBackground(MotoColors.hudSurface(ctx, colors, 12));
      btn.setContentDescription(desc);
      btn.setOnClickListener(onClick);
      return btn;
    }

    @Override
    public void onStart()
    {
      super.onStart();
      if (mMapView != null)
        mMapView.onStart();
    }

    @Override
    public void onResume()
    {
      super.onResume();
      if (mMapView != null)
        mMapView.onResume();
      Dialog d = getDialog();
      if (d != null && d.getWindow() != null)
      {
        Window w = d.getWindow();
        WindowInsetsControllerCompat bars = WindowCompat.getInsetsController(w, w.getDecorView());
        bars.setSystemBarsBehavior(WindowInsetsControllerCompat.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE);
        bars.hide(WindowInsetsCompat.Type.systemBars());
      }
    }

    @Override
    public void onPause()
    {
      if (mMapView != null)
        mMapView.onPause();
      super.onPause();
    }

    @Override
    public void onStop()
    {
      if (mMapView != null)
        mMapView.onStop();
      super.onStop();
    }

    @Override
    public void onLowMemory()
    {
      super.onLowMemory();
      if (mMapView != null)
        mMapView.onLowMemory();
    }

    @Override
    public void onSaveInstanceState(@NonNull Bundle outState)
    {
      super.onSaveInstanceState(outState);
      if (mMapView != null)
        mMapView.onSaveInstanceState(outState);
    }

    @Override
    public void onDestroyView()
    {
      mDestroyed = true;
      mMap = null;
      if (mMapView != null)
      {
        mMapView.onDestroy();
        mMapView = null;
      }
      super.onDestroyView();
    }
  }

  /// Crisp 1.8dp round-capped/joined expand arrows (↗ top-right & ↙ bottom-left).
  private static final class ExpandIconDrawable extends Drawable
  {
    private final Paint mPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Path mPath = new Path();

    ExpandIconDrawable(@NonNull Context context, int color)
    {
      mPaint.setStyle(Paint.Style.STROKE);
      mPaint.setStrokeWidth(MotoUiScale.dp(context, 1.8f));
      mPaint.setStrokeCap(Paint.Cap.ROUND);
      mPaint.setStrokeJoin(Paint.Join.ROUND);
      mPaint.setColor(color);
    }

    @Override
    public void draw(@NonNull Canvas canvas)
    {
      Rect b = getBounds();
      float l = b.left;
      float t = b.top;
      float w = b.width();
      float h = b.height();
      if (w <= 0f || h <= 0f)
        return;

      float pad = w * 0.14f;
      float x0 = l + pad;
      float y0 = t + pad;
      float x1 = l + w - pad;
      float y1 = t + h - pad;
      float arm = (x1 - x0) * 0.36f;
      float gap = (x1 - x0) * 0.14f;
      float cx = l + w * 0.5f;
      float cy = t + h * 0.5f;

      mPath.reset();
      // Top-right arrow (↗)
      mPath.moveTo(cx + gap, cy - gap);
      mPath.lineTo(x1, y0);
      mPath.moveTo(x1 - arm, y0);
      mPath.lineTo(x1, y0);
      mPath.lineTo(x1, y0 + arm);
      // Bottom-left arrow (↙)
      mPath.moveTo(cx - gap, cy + gap);
      mPath.lineTo(x0, y1);
      mPath.moveTo(x0 + arm, y1);
      mPath.lineTo(x0, y1);
      mPath.lineTo(x0, y1 - arm);

      canvas.drawPath(mPath, mPaint);
    }

    @Override
    public void setAlpha(int alpha)
    {
      mPaint.setAlpha(alpha);
    }

    @Override
    public void setColorFilter(@Nullable ColorFilter colorFilter)
    {
      mPaint.setColorFilter(colorFilter);
    }

    @Override
    public int getOpacity()
    {
      return PixelFormat.TRANSLUCENT;
    }
  }
}

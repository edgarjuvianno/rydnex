package id.moto.link;

import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.Outline;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.drawable.GradientDrawable;
import android.util.TypedValue;
import android.view.Gravity;
import android.view.MotionEvent;
import android.view.View;
import android.view.ViewConfiguration;
import android.view.ViewGroup;
import android.view.ViewOutlineProvider;
import android.widget.FrameLayout;
import android.widget.ImageView;
import id.moto.link.protocol.Gpx;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.Locale;
import org.maplibre.android.MapLibre;
import org.maplibre.android.camera.CameraPosition;
import org.maplibre.android.camera.CameraUpdateFactory;
import org.maplibre.android.geometry.LatLng;
import org.maplibre.android.geometry.LatLngBounds;
import org.maplibre.android.maps.MapLibreMap;
import org.maplibre.android.maps.MapLibreMapOptions;
import org.maplibre.android.maps.MapView;
import org.maplibre.android.maps.OnMapReadyCallback;
import org.maplibre.android.maps.Style;
import org.maplibre.android.maps.UiSettings;
import org.maplibre.android.style.expressions.Expression;
import org.maplibre.android.style.layers.CircleLayer;
import org.maplibre.android.style.layers.LineLayer;
import org.maplibre.android.style.layers.Property;
import org.maplibre.android.style.layers.PropertyFactory;
import org.maplibre.android.style.layers.SymbolLayer;
import org.maplibre.android.style.sources.GeoJsonSource;

/// Static non-interactive map preview using MapLibre vector tiles with the shared RYDNEX palette
/// (assets/mapstyle/rydnex-light.json & rydnex-dark.json). Tap events still bubble/trigger click
/// to open InteractiveMap.
final class MapPreview extends FrameLayout
{
  private static final int VIA = 0xFF2F6BEB;
  private static final int LIGHT_BG = 0xFFF5F5F6;
  private static final int DARK_BG = 0xFF1A2A3E;
  private static final int DARK_CASING = 0xFF14202E;

  private final double mLat;
  private final double mLon;
  private final int mPinColor;
  private final Gpx.Trip mTrip;
  private final int mStartColor;
  private final boolean mDark;
  private final int mTouchSlop;

  private final MapView mMapView;
  private ImageView mExpandBadge;
  private MapLibreMap mMap;
  private boolean mDestroyed;
  private float mDownX;
  private float mDownY;
  private boolean mTapCandidate;

  MapPreview(Context context, double lat, double lon, int backdrop, int pinColor, boolean dark)
  {
    super(context);
    mLat = lat;
    mLon = lon;
    mPinColor = pinColor;
    mTrip = null;
    mStartColor = pinColor;
    mDark = dark;
    mTouchSlop = ViewConfiguration.get(context).getScaledTouchSlop();
    mMapView = initMapView(context, backdrop);
  }

  MapPreview(Context context, Gpx.Trip trip, int backdrop, int stopColor, int startColor, boolean dark)
  {
    super(context);
    mLat = 0;
    mLon = 0;
    mPinColor = stopColor;
    mTrip = trip;
    mStartColor = startColor;
    mDark = dark;
    mTouchSlop = ViewConfiguration.get(context).getScaledTouchSlop();
    mMapView = initMapView(context, backdrop);
  }

  private MapView initMapView(Context context, int backdrop)
  {
    MapLibre.getInstance(context.getApplicationContext());

    LinkTheme t = LinkTheme.of(context);
    int bgColor = backdrop != 0 ? backdrop : (t.dark ? DARK_BG : LIGHT_BG);
    GradientDrawable bg = new GradientDrawable();
    bg.setColor(bgColor);
    bg.setCornerRadius(dp(16));
    bg.setStroke(Math.max(1, LinkTheme.dp(context, 1)), t.stroke);
    setBackground(bg);
    setClipToOutline(true);
    setOutlineProvider(new ViewOutlineProvider()
    {
      @Override
      public void getOutline(View view, Outline outline)
      {
        outline.setRoundRect(0, 0, view.getWidth(), view.getHeight(), dp(16));
      }
    });

    setClickable(true);
    setFocusable(true);

    MapLibreMapOptions opts = MapLibreMapOptions.createFromAttributes(context).textureMode(true);
    MapView mapView = new MapView(context, opts);
    mapView.setClickable(false);
    mapView.setFocusable(false);
    mapView.setEnabled(false);
    mapView.onCreate(null);
    addView(mapView, new LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));

    mExpandBadge = new ImageView(context);
    int badgeSz = LinkTheme.dp(context, 32);
    int badgePad = LinkTheme.dp(context, 7);
    int badgeMargin = LinkTheme.dp(context, 8);
    mExpandBadge.setPadding(badgePad, badgePad, badgePad, badgePad);
    mExpandBadge.setScaleType(ImageView.ScaleType.CENTER_INSIDE);
    mExpandBadge.setImageDrawable(LinkTheme.expandIcon(context, t.text));
    mExpandBadge.setBackground(LinkTheme.rounded(t.card, Math.max(1, LinkTheme.dp(context, 1)), t.stroke,
                                                LinkTheme.dp(context, 10f)));
    mExpandBadge.setVisibility(View.GONE);
    LayoutParams badgeLp = new LayoutParams(badgeSz, badgeSz, Gravity.TOP | Gravity.END);
    badgeLp.setMargins(0, badgeMargin, badgeMargin, 0);
    addView(mExpandBadge, badgeLp);

    String styleJson = readAsset(
        context,
        "mapstyle/rydnex-light.json",
        false);

    mapView.getMapAsync(new OnMapReadyCallback()
    {
      @Override
      public void onMapReady(MapLibreMap map)
      {
        if (mDestroyed)
          return;
        mMap = map;

        UiSettings ui = map.getUiSettings();
        ui.setAllGesturesEnabled(false);
        ui.setZoomGesturesEnabled(false);
        ui.setScrollGesturesEnabled(false);
        ui.setRotateGesturesEnabled(false);
        ui.setTiltGesturesEnabled(false);
        ui.setCompassEnabled(false);
        ui.setLogoEnabled(false);
        ui.setAttributionEnabled(false);

        int casing = Color.WHITE;
        Style.Builder builder = new Style.Builder().fromJson(styleJson);

        if (mTrip != null && mTrip.line != null && mTrip.line.length >= 4)
        {
          GeoJsonSource routeSrc = new GeoJsonSource("preview-route");
          routeSrc.setGeoJson(routeGeoJson(mTrip.line));
          builder.withSource(routeSrc);

          builder.withLayer(new LineLayer("preview-route-casing", "preview-route").withProperties(
              PropertyFactory.lineCap(Property.LINE_CAP_ROUND),
              PropertyFactory.lineJoin(Property.LINE_JOIN_ROUND),
              PropertyFactory.lineColor(casing),
              PropertyFactory.lineWidth(7f)));

          builder.withLayer(new LineLayer("preview-route-line", "preview-route").withProperties(
              PropertyFactory.lineCap(Property.LINE_CAP_ROUND),
              PropertyFactory.lineJoin(Property.LINE_JOIN_ROUND),
              PropertyFactory.lineColor(VIA),
              PropertyFactory.lineWidth(4f)));

          String stopsJson = buildStopsGeoJson(mTrip, mStartColor, mPinColor);
          if (stopsJson != null)
          {
            GeoJsonSource stopsSrc = new GeoJsonSource("preview-stops");
            stopsSrc.setGeoJson(stopsJson);
            builder.withSource(stopsSrc);

            builder.withLayer(new CircleLayer("preview-stops-casing", "preview-stops").withProperties(
                PropertyFactory.circleColor(casing),
                PropertyFactory.circleRadius(8f)));

            builder.withLayer(new CircleLayer("preview-stops-fill", "preview-stops").withProperties(
                PropertyFactory.circleColor(Expression.get("color")),
                PropertyFactory.circleRadius(6f)));
          }
        }
        else
        {
          builder.withImage("rydnex-preview-pin", pinBitmap(context, mPinColor, casing));
          GeoJsonSource pinSrc = new GeoJsonSource("preview-pin");
          pinSrc.setGeoJson(pointGeoJson(mLat, mLon));
          builder.withSource(pinSrc);

          builder.withLayer(new SymbolLayer("preview-pin-layer", "preview-pin").withProperties(
              PropertyFactory.iconImage("rydnex-preview-pin"),
              PropertyFactory.iconAllowOverlap(true),
              PropertyFactory.iconAnchor(Property.ICON_ANCHOR_BOTTOM)));
        }

        map.setStyle(builder, style -> applyInitialCamera(map));
      }
    });

    return mapView;
  }

  private void applyInitialCamera(MapLibreMap map)
  {
    if (mTrip != null && mTrip.line != null && mTrip.line.length >= 4)
    {
      LatLngBounds.Builder bounds = new LatLngBounds.Builder();
      boolean hasPoint = false;
      for (int i = 0; i + 1 < mTrip.line.length; i += 2)
      {
        bounds.include(new LatLng(mTrip.line[i], mTrip.line[i + 1]));
        hasPoint = true;
      }
      if (hasPoint)
      {
        int pad = Math.round(dp(24));
        map.moveCamera(CameraUpdateFactory.newLatLngBounds(bounds.build(), pad));
        return;
      }
    }
    map.moveCamera(CameraUpdateFactory.newCameraPosition(
        new CameraPosition.Builder()
            .target(new LatLng(mLat, mLon))
            .zoom(15.0)
            .build()));
  }

  @Override
  public boolean onInterceptTouchEvent(MotionEvent ev)
  {
    int action = ev.getActionMasked();
    if (action == MotionEvent.ACTION_DOWN)
    {
      mDownX = ev.getX();
      mDownY = ev.getY();
      mTapCandidate = true;
    }
    else if (action == MotionEvent.ACTION_MOVE)
    {
      if (Math.hypot(ev.getX() - mDownX, ev.getY() - mDownY) > mTouchSlop)
        mTapCandidate = false;
    }
    return true;
  }

  @Override
  public boolean onTouchEvent(MotionEvent ev)
  {
    int action = ev.getActionMasked();
    if (action == MotionEvent.ACTION_DOWN)
    {
      mDownX = ev.getX();
      mDownY = ev.getY();
      mTapCandidate = true;
      return true;
    }
    if (action == MotionEvent.ACTION_MOVE)
    {
      if (Math.hypot(ev.getX() - mDownX, ev.getY() - mDownY) > mTouchSlop)
        mTapCandidate = false;
      return true;
    }
    if (action == MotionEvent.ACTION_UP)
    {
      if (mTapCandidate && isEnabled())
        performClick();
      mTapCandidate = false;
      return true;
    }
    if (action == MotionEvent.ACTION_CANCEL)
    {
      mTapCandidate = false;
      return true;
    }
    return super.onTouchEvent(ev);
  }

  @Override
  public void setOnClickListener(@androidx.annotation.Nullable OnClickListener l)
  {
    super.setOnClickListener(l);
    if (mExpandBadge != null)
      mExpandBadge.setVisibility(l != null ? View.VISIBLE : View.GONE);
  }

  @Override
  public boolean performClick()
  {
    return super.performClick();
  }

  void onStart()
  {
    if (!mDestroyed)
      mMapView.onStart();
  }

  void onResume()
  {
    if (!mDestroyed)
      mMapView.onResume();
  }

  void onPause()
  {
    if (!mDestroyed)
      mMapView.onPause();
  }

  void onStop()
  {
    if (!mDestroyed)
      mMapView.onStop();
  }

  void onLowMemory()
  {
    if (!mDestroyed)
      mMapView.onLowMemory();
  }

  void onDestroy()
  {
    if (mDestroyed)
      return;
    mDestroyed = true;
    mMap = null;
    mMapView.onDestroy();
  }

  private float dp(float v)
  {
    return TypedValue.applyDimension(TypedValue.COMPLEX_UNIT_DIP, v, getResources().getDisplayMetrics());
  }

  private static int casingColor(boolean dark)
  {
    return dark ? DARK_CASING : Color.WHITE;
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

  private static String buildStopsGeoJson(Gpx.Trip trip, int startColor, int stopColor)
  {
    List<Gpx.Point> pts = trip.points;
    if (pts != null && !pts.isEmpty())
      return stopsGeoJson(pts, startColor, stopColor);

    double[] line = trip.line;
    if (line == null || line.length < 4)
      return null;

    double startLat = line[0];
    double startLon = line[1];
    double endLat = line[line.length - 2];
    double endLon = line[line.length - 1];
    String startHex = String.format(Locale.US, "#%06X", 0xFFFFFF & startColor);
    String endHex = String.format(Locale.US, "#%06X", 0xFFFFFF & stopColor);
    return "{\"type\":\"FeatureCollection\",\"features\":["
        + String.format(Locale.US,
            "{\"type\":\"Feature\",\"geometry\":{\"type\":\"Point\",\"coordinates\":[%.6f,%.6f]},\"properties\":{\"color\":\"%s\"}}",
            startLon, startLat, startHex)
        + ","
        + String.format(Locale.US,
            "{\"type\":\"Feature\",\"geometry\":{\"type\":\"Point\",\"coordinates\":[%.6f,%.6f]},\"properties\":{\"color\":\"%s\"}}",
            endLon, endLat, endHex)
        + "]}";
  }

  private static String stopsGeoJson(List<Gpx.Point> pts, int startColor, int stopColor)
  {
    StringBuilder features = new StringBuilder(pts.size() * 96);
    for (int i = 0; i < pts.size(); i++)
    {
      Gpx.Point p = pts.get(i);
      if (i > 0)
        features.append(',');
      int color = i == 0 ? startColor : (p.via ? VIA : stopColor);
      String hex = String.format(Locale.US, "#%06X", 0xFFFFFF & color);
      features.append(String.format(Locale.US,
          "{\"type\":\"Feature\",\"geometry\":{\"type\":\"Point\",\"coordinates\":[%.6f,%.6f]},"
              + "\"properties\":{\"color\":\"%s\"}}",
          p.lon, p.lat, hex));
    }
    return "{\"type\":\"FeatureCollection\",\"features\":[" + features + "]}";
  }

  private static String pointGeoJson(double lat, double lon)
  {
    return String.format(Locale.US,
        "{\"type\":\"FeatureCollection\",\"features\":[{"
            + "\"type\":\"Feature\",\"geometry\":{\"type\":\"Point\",\"coordinates\":[%.6f,%.6f]},"
            + "\"properties\":{}}]}",
        lon, lat);
  }

  private static String readAsset(Context ctx, String name, boolean dark)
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
      String hex = String.format(Locale.US, "#%06X", 0xFFFFFF & (dark ? DARK_BG : LIGHT_BG));
      return "{\"version\":8,\"sources\":{},\"layers\":[{\"id\":\"bg\",\"type\":\"background\",\"paint\":{\"background-color\":\"" + hex + "\"}}]}";
    }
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
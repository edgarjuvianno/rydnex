package id.moto.nav.engine.map;

import android.animation.ValueAnimator;
import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.RadialGradient;
import android.graphics.RectF;
import android.graphics.Shader;
import android.os.Bundle;
import android.util.Log;
import android.view.animation.LinearInterpolator;
import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import id.moto.nav.engine.util.GeoMath;
import java.io.File;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.List;
import java.util.Locale;
import org.json.JSONArray;
import org.json.JSONObject;
import org.maplibre.android.MapLibre;
import org.maplibre.android.camera.CameraPosition;
import org.maplibre.android.camera.CameraUpdateFactory;
import org.maplibre.android.geometry.LatLng;
import org.maplibre.android.geometry.LatLngBounds;
import org.maplibre.android.maps.MapLibreMap;
import org.maplibre.android.maps.MapView;
import org.maplibre.android.maps.Style;

/// Owns the MapLibre MapView for the cockpit: local PMTiles source, day/night
/// cockpit styles, GPS-follow camera. Routing/search layers attach in Phases 2-6.
public final class MapSceneController
{
  private static final String TAG = "MapSceneController";
  public static final String PMTILES_PLACEHOLDER = "__PMTILES_URL__";

  private final Context mContext;
  private final MapView mMapView;
  @Nullable private LocalPmtilesServer mServer;
  @Nullable private MapLibreMap mMap;
  @Nullable private File mPmtilesFile;
  @Nullable private File mPacksDir;
  @Nullable private RouteLayerRenderer mRouteRenderer;
  private final TrafficLayerRenderer mTrafficRenderer = new TrafficLayerRenderer();
  private final CameraDirector mCamera = new CameraDirector();
  @Nullable private id.moto.nav.engine.navigation.NavSnapshot mLastNav;
  private boolean mNight;
  private boolean mStyleLoadedOnce;
  private int mStyleGen;
  private boolean mLightMap;
  private int mPadLeft;
  private int mPadTop;
  private int mPadRight;
  private int mPadBottom;
  private boolean mPaddingAppliedOnce;
  private double mCenterLat = -6.2;
  private double mCenterLon = 106.816666;
  private double mRiderLat;
  private double mRiderLon;
  private boolean mHasRiderFix;
  private float mCompassHeadingDeg = Float.NaN;
  private double mAnimLat;
  private double mAnimLon;
  private float mAnimBearing = Float.NaN;
  private boolean mHasAnimState;
  @Nullable private ValueAnimator mPuckAnimator;
  @Nullable private volatile double[] mCachedViewportRect;
  @Nullable private volatile double[] mCachedCameraCenter;
  @NonNull private org.maplibre.geojson.FeatureCollection mCachedSavedPlaces =
      org.maplibre.geojson.FeatureCollection.fromFeatures(new org.maplibre.geojson.Feature[0]);
  @NonNull private org.maplibre.geojson.FeatureCollection mCachedSelectedPlace =
      org.maplibre.geojson.FeatureCollection.fromFeatures(new org.maplibre.geojson.Feature[0]);
  private boolean mCameraListenersAttached;
  @Nullable private OnMapTapListener mMapTapListener;
  @Nullable private OnUserPanListener mUserPanListener;
  @Nullable private RouteLayerRenderer.Listener mRouteSelectListener;

  public interface OnMapTapListener
  {
    void onMapTap(double lat, double lon);
  }

  public interface OnUserPanListener
  {
    void onUserPan();
  }

  public MapSceneController(@NonNull Context context)
  {
    MapLibre.getInstance(context.getApplicationContext());
    // Offline-first: every tile source is a local file served on loopback, so the
    // OS connectivity state (airplane mode) must never gate tile loading. Without
    // this, MapLibre's scheduler issues zero requests in airplane mode (verified
    // on SM-S711B: blank map offline, renders the moment connectivity returns).
    MapLibre.setConnected(Boolean.TRUE);
    mContext = context.getApplicationContext();
    mTrafficRenderer.setDensity(mContext.getResources().getDisplayMetrics().density);
    mMapView = new MapView(context);
  }

  @NonNull
  public MapView getMapView()
  {
    return mMapView;
  }

  public void onCreate(@Nullable Bundle savedInstanceState)
  {
    mMapView.onCreate(savedInstanceState);
  }

  public void onStart() { mMapView.onStart(); }
  public void onResume() { mMapView.onResume(); }
  public void onPause() { mMapView.onPause(); }
  public void onStop() { mMapView.onStop(); }
  public void onLowMemory() { mMapView.onLowMemory(); }
  @Nullable
  public RouteLayerRenderer getRouteRenderer()
  {
    return mRouteRenderer;
  }

  @NonNull
  public TrafficLayerRenderer getTrafficRenderer()
  {
    return mTrafficRenderer;
  }

  @Nullable
  public double[] getViewportRect()
  {
    return mCachedViewportRect;
  }

  @Nullable
  public double[] getCameraCenter()
  {
    return mCachedCameraCenter;
  }

  public static final class SavedPin
  {
    public final double lat;
    public final double lon;
    @NonNull public final String title;

    public SavedPin(double lat, double lon, @NonNull String title)
    {
      this.lat = lat;
      this.lon = lon;
      this.title = title;
    }
  }

  public static final String SOURCE_SAVED_PLACES = "saved-places-source";
  public static final String LAYER_SAVED_PLACES = "saved-places-layer";
  public static final String SOURCE_SELECTED_PLACE = "selected-place-source";
  public static final String LAYER_SELECTED_PLACE = "selected-place-layer";
  private static final String ICON_SAVED_PLACE = "rydnex-saved-place-icon";
  private static final String ICON_SELECTED_PLACE = "rydnex-selected-place-icon";

  public void setSavedPlaces(@NonNull List<SavedPin> pins)
  {
    List<org.maplibre.geojson.Feature> features = new ArrayList<>(pins.size());
    for (SavedPin p : pins)
    {
      org.maplibre.geojson.Feature f =
          org.maplibre.geojson.Feature.fromGeometry(org.maplibre.geojson.Point.fromLngLat(p.lon, p.lat));
      f.addStringProperty("title", p.title);
      features.add(f);
    }
    mCachedSavedPlaces = org.maplibre.geojson.FeatureCollection.fromFeatures(features);
    mMapView.getMapAsync(map -> {
      Style s = map.getStyle();
      if (s == null || !s.isFullyLoaded())
        return;
      org.maplibre.android.style.sources.GeoJsonSource src = s.getSourceAs(SOURCE_SAVED_PLACES);
      if (src != null)
        src.setGeoJson(mCachedSavedPlaces);
    });
  }

  public void clearSavedPlaces()
  {
    setSavedPlaces(Collections.emptyList());
  }

  public void setSelectedPlace(double lat, double lon, @NonNull String title)
  {
    org.maplibre.geojson.Feature f =
        org.maplibre.geojson.Feature.fromGeometry(org.maplibre.geojson.Point.fromLngLat(lon, lat));
    f.addStringProperty("title", title);
    mCachedSelectedPlace = org.maplibre.geojson.FeatureCollection.fromFeatures(new org.maplibre.geojson.Feature[]{f});
    mMapView.getMapAsync(map -> {
      Style s = map.getStyle();
      if (s == null || !s.isFullyLoaded())
        return;
      org.maplibre.android.style.sources.GeoJsonSource src = s.getSourceAs(SOURCE_SELECTED_PLACE);
      if (src != null)
        src.setGeoJson(mCachedSelectedPlace);
    });
  }

  public void clearSelectedPlace()
  {
    mCachedSelectedPlace = org.maplibre.geojson.FeatureCollection.fromFeatures(new org.maplibre.geojson.Feature[0]);
    mMapView.getMapAsync(map -> {
      Style s = map.getStyle();
      if (s == null || !s.isFullyLoaded())
        return;
      org.maplibre.android.style.sources.GeoJsonSource src = s.getSourceAs(SOURCE_SELECTED_PLACE);
      if (src != null)
        src.setGeoJson(mCachedSelectedPlace);
    });
  }

  private void attachPlaceLayers(@NonNull Style style)
  {
    float density = Math.max(1f, mContext.getResources().getDisplayMetrics().density);
    if (style.getImage(ICON_SAVED_PLACE) == null)
      style.addImage(ICON_SAVED_PLACE, drawGoogleDropPinBitmap(0xFFFBBC04, 0xFFB06000, Math.round(30f * density)));
    if (style.getImage(ICON_SELECTED_PLACE) == null)
      style.addImage(ICON_SELECTED_PLACE, drawGoogleDropPinBitmap(0xFFEA4335, 0xFFB31412, Math.round(38f * density)));

    if (style.getSource(SOURCE_SAVED_PLACES) == null)
    {
      style.addSource(new org.maplibre.android.style.sources.GeoJsonSource(SOURCE_SAVED_PLACES, mCachedSavedPlaces));
      TrafficLayerRenderer.addBelowPuck(style,
          new org.maplibre.android.style.layers.SymbolLayer(LAYER_SAVED_PLACES, SOURCE_SAVED_PLACES).withProperties(
              org.maplibre.android.style.layers.PropertyFactory.iconImage(ICON_SAVED_PLACE),
              org.maplibre.android.style.layers.PropertyFactory.iconAllowOverlap(true),
              org.maplibre.android.style.layers.PropertyFactory.iconIgnorePlacement(true),
              org.maplibre.android.style.layers.PropertyFactory.iconAnchor(
                  org.maplibre.android.style.layers.Property.ICON_ANCHOR_BOTTOM)));
    }
    if (style.getSource(SOURCE_SELECTED_PLACE) == null)
    {
      style.addSource(new org.maplibre.android.style.sources.GeoJsonSource(SOURCE_SELECTED_PLACE, mCachedSelectedPlace));
      TrafficLayerRenderer.addBelowPuck(style,
          new org.maplibre.android.style.layers.SymbolLayer(LAYER_SELECTED_PLACE, SOURCE_SELECTED_PLACE).withProperties(
              org.maplibre.android.style.layers.PropertyFactory.iconImage(ICON_SELECTED_PLACE),
              org.maplibre.android.style.layers.PropertyFactory.iconAllowOverlap(true),
              org.maplibre.android.style.layers.PropertyFactory.iconIgnorePlacement(true),
              org.maplibre.android.style.layers.PropertyFactory.iconAnchor(
                  org.maplibre.android.style.layers.Property.ICON_ANCHOR_BOTTOM)));
    }
  }

  /// Authentic Google Maps teardrop pin (#EA4335 body + #B31412 inner dot + soft shadow at tip).
  @NonNull
  private static Bitmap drawGoogleDropPinBitmap(int bodyColor, int innerDotColor, int size)
  {
    Bitmap bmp = Bitmap.createBitmap(size, size, Bitmap.Config.ARGB_8888);
    Canvas c = new Canvas(bmp);
    float cx = size * 0.5f;
    float cy = size * 0.36f;
    float r = size * 0.29f;
    float tipY = size * 0.94f;

    Paint shadow = new Paint(Paint.ANTI_ALIAS_FLAG);
    shadow.setColor(0x36000000);
    c.drawOval(new RectF(cx - r * 0.48f, tipY - 3.5f, cx + r * 0.48f, tipY + 2.5f), shadow);

    Path pin = new Path();
    pin.addCircle(cx, cy, r, Path.Direction.CW);
    Path tail = new Path();
    tail.moveTo(cx - r * 0.86f, cy + r * 0.46f);
    tail.quadTo(cx - r * 0.26f, cy + r * 1.38f, cx, tipY);
    tail.quadTo(cx + r * 0.26f, cy + r * 1.38f, cx + r * 0.86f, cy + r * 0.46f);
    tail.close();
    pin.op(tail, Path.Op.UNION);

    Paint rim = new Paint(Paint.ANTI_ALIAS_FLAG);
    rim.setStyle(Paint.Style.STROKE);
    rim.setStrokeWidth(Math.max(2.2f, size * 0.042f));
    rim.setColor(0xFFFFFFFF);

    Paint fill = new Paint(Paint.ANTI_ALIAS_FLAG);
    fill.setColor(bodyColor);
    c.drawPath(pin, fill);
    c.drawPath(pin, rim);

    Paint dot = new Paint(Paint.ANTI_ALIAS_FLAG);
    dot.setColor(innerDotColor);
    c.drawCircle(cx, cy, r * 0.38f, dot);
    return bmp;
  }

  private void updateCachedCamera(@NonNull MapLibreMap map)
  {
    try
    {
      LatLngBounds bounds = map.getProjection().getVisibleRegion().latLngBounds;
      mCachedViewportRect = new double[]{
          bounds.getLatSouth(), bounds.getLonWest(),
          bounds.getLatNorth(), bounds.getLonEast()
      };
      LatLng target = map.getCameraPosition().target;
      if (target != null)
        mCachedCameraCenter = new double[]{target.getLatitude(), target.getLongitude()};
    }
    catch (Exception ignored)
    {
    }
  }

  /// Renders routes once the map/style are ready (queued via getMapAsync).
  public void showRoutes(@NonNull List<id.moto.nav.engine.routing.RouteOption> routes)
  {
    showRoutes(routes, 0, true);
  }

  public void showRoutes(@NonNull List<id.moto.nav.engine.routing.RouteOption> routes, boolean fitCamera)
  {
    showRoutes(routes, 0, fitCamera);
  }

  public void showRoutes(@NonNull List<id.moto.nav.engine.routing.RouteOption> routes, int activeIndex,
                         boolean fitCamera)
  {
    int idx = routes.isEmpty() ? 0 : Math.max(0, Math.min(activeIndex, routes.size() - 1));
    NavSessionState.get().setActiveRoute(routes.isEmpty() ? null : routes.get(idx));
    mMapView.getMapAsync(map -> {
      if (mRouteRenderer != null)
        mRouteRenderer.setRoutes(routes, idx, fitCamera);
    });
  }

  public void setActiveRouteIndex(int index, boolean notify)
  {
    mMapView.getMapAsync(map -> {
      if (mRouteRenderer != null)
        mRouteRenderer.setActiveRouteIndex(index, notify);
    });
  }

  public void setRouteSelectListener(@Nullable RouteLayerRenderer.Listener listener)
  {
    mRouteSelectListener = listener;
    if (mRouteRenderer != null)
      mRouteRenderer.setListener(listener);
  }

  public void clearRoutes()
  {
    NavSessionState.get().setActiveRoute(null);
    mMapView.getMapAsync(map -> {
      if (mRouteRenderer != null)
        mRouteRenderer.clear();
    });
  }

  public void setRouteTrafficSegments(@NonNull List<TrafficLayerRenderer.FlowSegment> segments)
  {
    final List<TrafficLayerRenderer.FlowSegment> copy =
        segments.isEmpty() ? Collections.emptyList() : new ArrayList<>(segments);
    mMapView.getMapAsync(map -> {
      if (mRouteRenderer != null)
        mRouteRenderer.setRouteTrafficSegments(copy);
    });
  }

  public void clearRouteTraffic()
  {
    setRouteTrafficSegments(Collections.emptyList());
  }

  public void showPreviewLine(@Nullable double[] flatLatLon, boolean fitCamera)
  {
    NavSessionState.get().setActiveRouteLine(flatLatLon);
    mMapView.getMapAsync(map -> {
      if (mRouteRenderer != null)
        mRouteRenderer.setPreviewLine(flatLatLon, fitCamera);
    });
  }

  public void showDetour(@Nullable double[] leg1, @Nullable double[] leg2)
  {
    mMapView.getMapAsync(map -> {
      if (mRouteRenderer != null)
        mRouteRenderer.setDetourLine(leg1, leg2);
    });
  }

  public void hideDetour()
  {
    mMapView.getMapAsync(map -> {
      if (mRouteRenderer != null)
        mRouteRenderer.clearDetour();
    });
  }

  public void setOnMapTapListener(@Nullable OnMapTapListener listener)
  {
    mMapTapListener = listener;
  }

  public void setOnUserPanListener(@Nullable OnUserPanListener listener)
  {
    mUserPanListener = listener;
  }

  public void setLightMap(boolean lightMap)
  {
    mLightMap = lightMap;
    mMapView.getMapAsync(map -> {
      Style s = map.getStyle();
      if (s != null && s.isFullyLoaded())
        applyLightMap(s);
    });
  }

  private void applyLightMap(@NonNull Style style)
  {
    applyLightMapStyle(style, mLightMap);
  }

  public static void applyLightMapStyle(@NonNull Style style, boolean lightMap)
  {
    String vis = lightMap ? org.maplibre.android.style.layers.Property.NONE
                          : org.maplibre.android.style.layers.Property.VISIBLE;
    for (org.maplibre.android.style.layers.Layer l : style.getLayers())
    {
      String id = l.getId();
      if ("buildings-3d".equals(id) || l instanceof org.maplibre.android.style.layers.FillExtrusionLayer)
        l.setProperties(org.maplibre.android.style.layers.PropertyFactory.visibility(vis));
    }
  }

  @Nullable
  public static String buildOfflineStyleJson(@NonNull Context context, @NonNull File packsDir, boolean night)
  {
    Context appCtx = context.getApplicationContext();
    MapLibre.getInstance(appCtx);
    MapLibre.setConnected(Boolean.TRUE);
    if (!packsDir.isDirectory())
      //noinspection ResultOfMethodCallIgnored
      packsDir.mkdirs();
    ensureWorldBaseExtracted(appCtx, packsDir);

    String json = readStyleAsset(appCtx, night ? "styles/rydnex_night.json" : "styles/rydnex_day.json");
    if (json == null)
      json = readStyleAsset(appCtx, "styles/rydnex_day.json");
    if (json == null)
      return null;

    LocalPmtilesServer server = null;
    String worldBaseUrl = "";
    String glyphsUrl = "";
    List<File> islandPacks = new ArrayList<>();
    try
    {
      server = LocalPmtilesServer.forDirectory(packsDir, appCtx);
      glyphsUrl = server.getGlyphsUrlTemplate();
      File worldBase = id.moto.nav.engine.packs.IslandPackManager.worldBaseFile(appCtx);
      if (!worldBase.isFile())
        worldBase = new File(packsDir, "world-base.pmtiles");
      if (worldBase.isFile())
        worldBaseUrl = "pmtiles://" + server.getUrlFor(worldBase.getName());
      File[] found = packsDir.listFiles((d, n) -> n.endsWith(".pmtiles") && !n.equals("world-base.pmtiles"));
      if (found != null)
      {
        Arrays.sort(found);
        islandPacks.addAll(Arrays.asList(found));
      }
    }
    catch (Exception e)
    {
      Log.e(TAG, "Cannot start loopback PMTiles server", e);
    }

    json = json.replace("__WORLD_BASE_URL__", worldBaseUrl)
               .replace("__GLYPHS_URL__", glyphsUrl);
    try
    {
      return buildMultiPackStyle(json, server, islandPacks);
    }
    catch (Exception e)
    {
      Log.e(TAG, "Cannot build multi-pack style, falling back to single pack", e);
      String single = "";
      if (server != null && !islandPacks.isEmpty())
        single = "pmtiles://" + server.getUrlFor(islandPacks.get(0).getName());
      return json.replace(PMTILES_PLACEHOLDER, single);
    }
  }

  private static void ensureWorldBaseExtracted(@NonNull Context context, @NonNull File packsDir)
  {
    id.moto.nav.engine.packs.IslandPackManager.ensureWorldBase(context);
  }

  public void setVisiblePadding(int left, int top, int right, int bottom)
  {
    setViewportPadding(left, top, right, bottom);
  }

  /// Sets the HUD-unobscured right-corridor viewport padding in pixels so MapLibre's optical center,
  /// rotation pivot, route bounds, and 3D navigation vanishing point align to the open right map corridor.
  public void setViewportPadding(int leftPx, int topPx, int rightPx, int bottomPx)
  {
    int l = Math.max(0, leftPx);
    int t = Math.max(0, topPx);
    int r = Math.max(0, rightPx);
    int b = Math.max(0, bottomPx);
    boolean changed = l != mPadLeft || t != mPadTop || r != mPadRight || b != mPadBottom;
    boolean firstNonZero = !mPaddingAppliedOnce && (l > 0 || t > 0 || r > 0 || b > 0);
    if (l > 0 || t > 0 || r > 0 || b > 0)
      mPaddingAppliedOnce = true;
    mPadLeft = l;
    mPadTop = t;
    mPadRight = r;
    mPadBottom = b;
    if (mRouteRenderer != null)
      mRouteRenderer.setVisiblePadding(mPadLeft, mPadTop, mPadRight, mPadBottom);
    if (mMap != null)
    {
      mMap.setPadding(mPadLeft, mPadTop, mPadRight, mPadBottom);
      if (changed)
      {
        if (mCamera.isNavigating() && mLastNav != null)
        {
          int availH = Math.max(0, mMapView.getHeight() - mPadTop - mPadBottom);
          double navPadTop = mPadTop + Math.round(availH * 0.36f);
          mMap.easeCamera(CameraUpdateFactory.newCameraPosition(
              mCamera.follow(mLastNav, mPadLeft, navPadTop, mPadRight, mPadBottom)), 220, false);
        }
        else if (firstNonZero && mStyleLoadedOnce)
        {
          CameraPosition cur = mMap.getCameraPosition();
          LatLng target = mHasRiderFix ? new LatLng(mRiderLat, mRiderLon)
                        : (cur.target != null ? cur.target : new LatLng(mCenterLat, mCenterLon));
          mMap.moveCamera(CameraUpdateFactory.newCameraPosition(
              new CameraPosition.Builder(cur)
                  .target(target)
                  .padding(mPadLeft, mPadTop, mPadRight, mPadBottom)
                  .build()));
        }
      }
    }
  }

  public void fitRouteBounds(@NonNull LatLngBounds bounds, int extraPadPx)
  {
    int pad = Math.max(0, extraPadPx);
    mMapView.getMapAsync(map -> {
      try
      {
        map.animateCamera(CameraUpdateFactory.newLatLngBounds(
            bounds, mPadLeft + pad, mPadTop + pad, mPadRight + pad, mPadBottom + pad));
      }
      catch (Exception ignored)
      {
      }
    });
  }

  public void moveToPoint(double lat, double lon, double zoom, boolean animate)
  {
    mCenterLat = lat;
    mCenterLon = lon;
    mMapView.getMapAsync(map -> {
      map.setPadding(mPadLeft, mPadTop, mPadRight, mPadBottom);
      CameraPosition pos = new CameraPosition.Builder()
          .target(new LatLng(lat, lon))
          .zoom(zoom)
          .padding(mPadLeft, mPadTop, mPadRight, mPadBottom)
          .build();
      if (animate)
        map.animateCamera(CameraUpdateFactory.newCameraPosition(pos), 500);
      else
        map.moveCamera(CameraUpdateFactory.newCameraPosition(pos));
    });
  }

  public void zoomBy(double delta)
  {
    mMapView.getMapAsync(map -> {
      double z = Math.max(4.0, Math.min(20.0, map.getCameraPosition().zoom + delta));
      map.animateCamera(CameraUpdateFactory.zoomTo(z), 250);
    });
  }

  public void updateRiderLocation(double lat, double lon, boolean follow)
  {
    updateRiderLocation(lat, lon, follow, Float.NaN);
  }

  public void updateRiderLocation(double lat, double lon, boolean follow, float targetBearingDeg)
  {
    mCenterLat = lat;
    mCenterLon = lon;
    if (lat != 0 || lon != 0)
    {
      mRiderLat = lat;
      mRiderLon = lon;
      mHasRiderFix = true;
    }
    mMapView.getMapAsync(map -> {
      Style style = map.getStyle();
      if (style != null)
        animatePuckTo(style, lat, lon, mCompassHeadingDeg, !Float.isNaN(mCompassHeadingDeg));
      if (follow && !mCamera.isNavigating() && (lat != 0 || lon != 0))
      {
        double z = Math.max(15.5, map.getCameraPosition().zoom);
        double bearing = Float.isNaN(targetBearingDeg) ? map.getCameraPosition().bearing : targetBearingDeg;
        map.easeCamera(CameraUpdateFactory.newCameraPosition(
            new CameraPosition.Builder()
                .target(new LatLng(lat, lon))
                .zoom(z)
                .tilt(0)
                .bearing(bearing)
                .padding(mPadLeft, mPadTop, mPadRight, mPadBottom)
                .build()), 550, false);
      }
    });
  }

  /// Live landscape compass azimuth [0, 360). Rotates the Blue Dot's direction cone and, in FOLLOW_AND_ROTATE,
  /// smoothly rotates the map camera around the rider's position.
  public void onCompassHeading(float headingDeg, boolean rotateCamera)
  {
    mCompassHeadingDeg = headingDeg;
    mMapView.getMapAsync(map -> {
      Style style = map.getStyle();
      if (style != null && mHasRiderFix && !mCamera.isNavigating())
      {
        mAnimBearing = headingDeg;
        double pLat = mHasAnimState ? mAnimLat : mRiderLat;
        double pLon = mHasAnimState ? mAnimLon : mRiderLon;
        updatePuckSource(style, pLat, pLon, headingDeg, true);
      }
      if (rotateCamera && !mCamera.isNavigating() && mHasRiderFix)
      {
        double z = Math.max(15.5, map.getCameraPosition().zoom);
        map.easeCamera(CameraUpdateFactory.newCameraPosition(
            new CameraPosition.Builder()
                .target(new LatLng(mRiderLat, mRiderLon))
                .zoom(z)
                .tilt(0)
                .bearing(headingDeg)
                .padding(mPadLeft, mPadTop, mPadRight, mPadBottom)
                .build()), 180, false);
      }
    });
  }

  public static final String SRC_PUCK = "rydnex-rider-puck-src";
  public static final String LAYER_PUCK_HALO = "rydnex-rider-puck-halo";
  public static final String LAYER_PUCK_BEAM = "rydnex-rider-puck-beam";
  public static final String LAYER_PUCK_RING = "rydnex-rider-puck-ring";
  public static final String LAYER_PUCK = "rydnex-rider-puck";
  public static final String LAYER_PUCK_NAV = "rydnex-rider-puck-nav";
  private static final String ICON_PUCK_BEAM = "rydnex-puck-beam-icon";
  private static final String ICON_NAV_CHEVRON = "rydnex-nav-chevron-icon";

  /// Smoothly interpolates SRC_PUCK at 60 FPS across GPS ticks; snaps directly on first fix or jumps > 200 m.
  private void animatePuckTo(@NonNull Style initialStyle, double targetLat, double targetLon,
                             float targetBearing, boolean hasHeading)
  {
    if (targetLat == 0 && targetLon == 0)
      return;
    if (mPuckAnimator != null)
    {
      mPuckAnimator.cancel();
      mPuckAnimator = null;
    }
    double distM = mHasAnimState ? GeoMath.haversineMeters(mAnimLat, mAnimLon, targetLat, targetLon) : Double.MAX_VALUE;
    if (!mHasAnimState || distM > 200.0 || distM < 0.12)
    {
      mAnimLat = targetLat;
      mAnimLon = targetLon;
      if (!Float.isNaN(targetBearing))
        mAnimBearing = targetBearing;
      mHasAnimState = true;
      updatePuckSource(initialStyle, mAnimLat, mAnimLon, mAnimBearing, hasHeading && !Float.isNaN(mAnimBearing));
      return;
    }
    final double sLat = mAnimLat;
    final double sLon = mAnimLon;
    final boolean interpBearing = !Float.isNaN(targetBearing);
    final float sBrg = Float.isNaN(mAnimBearing) ? targetBearing : mAnimBearing;
    final float deltaBrg = interpBearing ? (((targetBearing - sBrg + 540f) % 360f) - 180f) : 0f;

    ValueAnimator anim = ValueAnimator.ofFloat(0f, 1f);
    anim.setDuration(620L);
    anim.setInterpolator(new LinearInterpolator());
    anim.addUpdateListener(a -> {
      float t = (float) a.getAnimatedValue();
      mAnimLat = sLat + (targetLat - sLat) * t;
      mAnimLon = sLon + (targetLon - sLon) * t;
      if (interpBearing)
        mAnimBearing = ((sBrg + deltaBrg * t) % 360f + 360f) % 360f;
      Style cur = mMap != null ? mMap.getStyle() : null;
      if (cur != null)
        updatePuckSource(cur, mAnimLat, mAnimLon, mAnimBearing, hasHeading && !Float.isNaN(mAnimBearing));
    });
    mPuckAnimator = anim;
    anim.start();
  }

  private void updatePuckSource(@NonNull Style style, double lat, double lon, float bearingDeg, boolean hasHeading)
  {
    if (lat == 0 && lon == 0)
      return;
    org.maplibre.android.style.sources.GeoJsonSource puck = style.getSourceAs(SRC_PUCK);
    if (puck == null)
      return;
    org.maplibre.geojson.Feature f =
        org.maplibre.geojson.Feature.fromGeometry(org.maplibre.geojson.Point.fromLngLat(lon, lat));
    f.addNumberProperty("bearing", Float.isNaN(bearingDeg) ? 0f : bearingDeg);
    f.addBooleanProperty("hasHeading", hasHeading && !Float.isNaN(bearingDeg));
    puck.setGeoJson(f);
  }

  /// Adds the Google Maps Blue Dot (halo + compass beam + white ring + blue core) for idle mode
  /// and Google Maps Blue Chevron inside a white circle for active navigation.
  private void attachPuck(@NonNull Style style)
  {
    if (style.getImage(ICON_PUCK_BEAM) == null)
      style.addImage(ICON_PUCK_BEAM, buildCompassBeamBitmap());
    if (style.getImage(ICON_NAV_CHEVRON) == null)
      style.addImage(ICON_NAV_CHEVRON, buildNavChevronBitmap());

    if (style.getSource(SRC_PUCK) == null)
    {
      style.addSource(new org.maplibre.android.style.sources.GeoJsonSource(SRC_PUCK));
      style.addLayer(new org.maplibre.android.style.layers.CircleLayer(LAYER_PUCK_HALO, SRC_PUCK).withProperties(
          org.maplibre.android.style.layers.PropertyFactory.circleRadius(15.5f),
          org.maplibre.android.style.layers.PropertyFactory.circleColor("rgba(66, 133, 244, 0.16)"),
          org.maplibre.android.style.layers.PropertyFactory.circlePitchAlignment(
              org.maplibre.android.style.layers.Property.CIRCLE_PITCH_ALIGNMENT_MAP)));

      org.maplibre.android.style.layers.SymbolLayer beam =
          new org.maplibre.android.style.layers.SymbolLayer(LAYER_PUCK_BEAM, SRC_PUCK).withProperties(
              org.maplibre.android.style.layers.PropertyFactory.iconImage(ICON_PUCK_BEAM),
              org.maplibre.android.style.layers.PropertyFactory.iconSize(0.58f),
              org.maplibre.android.style.layers.PropertyFactory.iconRotate(
                  org.maplibre.android.style.expressions.Expression.get("bearing")),
              org.maplibre.android.style.layers.PropertyFactory.iconRotationAlignment(
                  org.maplibre.android.style.layers.Property.ICON_ROTATION_ALIGNMENT_MAP),
              org.maplibre.android.style.layers.PropertyFactory.iconPitchAlignment(
                  org.maplibre.android.style.layers.Property.ICON_PITCH_ALIGNMENT_MAP),
              org.maplibre.android.style.layers.PropertyFactory.iconAllowOverlap(true),
              org.maplibre.android.style.layers.PropertyFactory.iconIgnorePlacement(true));
      beam.setFilter(org.maplibre.android.style.expressions.Expression.eq(
          org.maplibre.android.style.expressions.Expression.get("hasHeading"), true));
      style.addLayer(beam);

      style.addLayer(new org.maplibre.android.style.layers.CircleLayer(LAYER_PUCK_RING, SRC_PUCK).withProperties(
          org.maplibre.android.style.layers.PropertyFactory.circleRadius(9f),
          org.maplibre.android.style.layers.PropertyFactory.circleColor("#FFFFFF"),
          org.maplibre.android.style.layers.PropertyFactory.circlePitchAlignment(
              org.maplibre.android.style.layers.Property.CIRCLE_PITCH_ALIGNMENT_MAP)));
      style.addLayer(new org.maplibre.android.style.layers.CircleLayer(LAYER_PUCK, SRC_PUCK).withProperties(
          org.maplibre.android.style.layers.PropertyFactory.circleRadius(6.5f),
          org.maplibre.android.style.layers.PropertyFactory.circleColor(
              mNight ? RouteLayerRenderer.GOOGLE_BLUE_NIGHT : RouteLayerRenderer.GOOGLE_BLUE_DAY),
          org.maplibre.android.style.layers.PropertyFactory.circlePitchAlignment(
              org.maplibre.android.style.layers.Property.CIRCLE_PITCH_ALIGNMENT_MAP)));

      style.addLayer(new org.maplibre.android.style.layers.SymbolLayer(LAYER_PUCK_NAV, SRC_PUCK).withProperties(
          org.maplibre.android.style.layers.PropertyFactory.iconImage(ICON_NAV_CHEVRON),
          org.maplibre.android.style.layers.PropertyFactory.iconSize(0.76f),
          org.maplibre.android.style.layers.PropertyFactory.iconRotate(
              org.maplibre.android.style.expressions.Expression.get("bearing")),
          org.maplibre.android.style.layers.PropertyFactory.iconRotationAlignment(
              org.maplibre.android.style.layers.Property.ICON_ROTATION_ALIGNMENT_MAP),
          org.maplibre.android.style.layers.PropertyFactory.iconPitchAlignment(
              org.maplibre.android.style.layers.Property.ICON_PITCH_ALIGNMENT_MAP),
          org.maplibre.android.style.layers.PropertyFactory.iconAllowOverlap(true),
          org.maplibre.android.style.layers.PropertyFactory.iconIgnorePlacement(true)));
    }
    if (mHasRiderFix)
    {
      float b = mCamera.isNavigating() && mLastNav != null && mLastNav.courseDeg >= 0
          ? (float) mLastNav.courseDeg : mCompassHeadingDeg;
      updatePuckSource(style, mRiderLat, mRiderLon, b, !Float.isNaN(b));
    }
    syncPuckMode(style);
  }

  private void syncPuckMode(@NonNull Style style)
  {
    boolean nav = mCamera.isNavigating();
    String idleVis = nav ? org.maplibre.android.style.layers.Property.NONE
                         : org.maplibre.android.style.layers.Property.VISIBLE;
    String navVis = nav ? org.maplibre.android.style.layers.Property.VISIBLE
                        : org.maplibre.android.style.layers.Property.NONE;
    for (String id : new String[]{LAYER_PUCK_HALO, LAYER_PUCK_BEAM, LAYER_PUCK_RING, LAYER_PUCK})
    {
      org.maplibre.android.style.layers.Layer l = style.getLayer(id);
      if (l != null)
        l.setProperties(org.maplibre.android.style.layers.PropertyFactory.visibility(idleVis));
    }
    org.maplibre.android.style.layers.Layer dot = style.getLayer(LAYER_PUCK);
    if (dot != null)
      dot.setProperties(org.maplibre.android.style.layers.PropertyFactory.circleColor(
          mNight ? RouteLayerRenderer.GOOGLE_BLUE_NIGHT : RouteLayerRenderer.GOOGLE_BLUE_DAY));
    org.maplibre.android.style.layers.Layer navLayer = style.getLayer(LAYER_PUCK_NAV);
    if (navLayer != null)
      navLayer.setProperties(org.maplibre.android.style.layers.PropertyFactory.visibility(navVis));
  }

  /// Translucent Google Blue heading cone pointing North (up = 0 deg) from the center of the bitmap.
  @NonNull
  private static Bitmap buildCompassBeamBitmap()
  {
    int s = 112;
    float cx = s * 0.5f;
    float cy = s * 0.5f;
    float r = s * 0.48f;
    Bitmap bmp = Bitmap.createBitmap(s, s, Bitmap.Config.ARGB_8888);
    Canvas c = new Canvas(bmp);
    Paint p = new Paint(Paint.ANTI_ALIAS_FLAG);
    p.setShader(new RadialGradient(
        cx, cy, r,
        new int[]{0x754285F4, 0x384285F4, 0x004285F4},
        new float[]{0.15f, 0.65f, 1.0f},
        Shader.TileMode.CLAMP));
    c.drawArc(new RectF(cx - r, cy - r, cx + r, cy + r), -122f, 64f, true, p);
    return bmp;
  }

  /// Google Maps active-navigation puck: soft drop-shadowed white circle with a bold Google Blue (#1A73E8) chevron.
  @NonNull
  private static Bitmap buildNavChevronBitmap()
  {
    int s = 80;
    float cx = s * 0.5f;
    float cy = s * 0.5f;
    float r = s * 0.38f;
    Bitmap bmp = Bitmap.createBitmap(s, s, Bitmap.Config.ARGB_8888);
    Canvas c = new Canvas(bmp);

    Paint shadow = new Paint(Paint.ANTI_ALIAS_FLAG);
    shadow.setColor(0x38000000);
    c.drawCircle(cx, cy + 2.5f, r + 1.5f, shadow);

    Paint disc = new Paint(Paint.ANTI_ALIAS_FLAG);
    disc.setColor(0xFFFFFFFF);
    c.drawCircle(cx, cy, r, disc);

    Paint border = new Paint(Paint.ANTI_ALIAS_FLAG);
    border.setStyle(Paint.Style.STROKE);
    border.setStrokeWidth(2f);
    border.setColor(0x22000000);
    c.drawCircle(cx, cy, r, border);

    Path chevron = new Path();
    chevron.moveTo(cx, cy - r * 0.58f);
    chevron.lineTo(cx + r * 0.48f, cy + r * 0.48f);
    chevron.lineTo(cx, cy + r * 0.20f);
    chevron.lineTo(cx - r * 0.48f, cy + r * 0.48f);
    chevron.close();

    Paint arrow = new Paint(Paint.ANTI_ALIAS_FLAG);
    arrow.setColor(0xFF1A73E8);
    c.drawPath(chevron, arrow);
    return bmp;
  }

  /// UI thread. Moves the rider puck and, while navigating, drives the 45 deg bearing-follow camera.
  public void onNavSnapshot(@NonNull id.moto.nav.engine.navigation.NavSnapshot snap)
  {
    mLastNav = snap;
    mMapView.getMapAsync(map -> {
      Style style = map.getStyle();
      if (style == null)
        return;
      boolean offRoute = snap.state == id.moto.nav.engine.navigation.NavSnapshot.State.OFF_ROUTE
                      || snap.state == id.moto.nav.engine.navigation.NavSnapshot.State.REROUTING;
      double lat = offRoute ? snap.lat : snap.snappedLat;
      double lon = offRoute ? snap.lon : snap.snappedLon;
      if (lat != 0 || lon != 0)
      {
        mRiderLat = lat;
        mRiderLon = lon;
        mHasRiderFix = true;
        float bearing = snap.courseDeg >= 0 ? (float) snap.courseDeg
                      : (!Float.isNaN(mAnimBearing) ? mAnimBearing
                      : (!Float.isNaN(mCompassHeadingDeg) ? mCompassHeadingDeg : (float) map.getCameraPosition().bearing));
        animatePuckTo(style, lat, lon, bearing, true);
      }
      if (mCamera.isNavigating() && (lat != 0 || lon != 0))
      {
        int availH = Math.max(0, mMapView.getHeight() - mPadTop - mPadBottom);
        double lookAheadTop = mPadTop + Math.round(availH * 0.36f);
        map.easeCamera(CameraUpdateFactory.newCameraPosition(
            mCamera.follow(snap, mPadLeft, lookAheadTop, mPadRight, mPadBottom)), 620, false);
      }
    });
  }

  public void setNavigationCamera(boolean navigating)
  {
    mCamera.setNavigating(navigating);
    NavSessionState.get().setNavigating(navigating);
    if (mRouteRenderer != null)
      mRouteRenderer.setNavigating(navigating);
    mMapView.getMapAsync(map -> {
      Style s = map.getStyle();
      if (s != null)
        syncPuckMode(s);
      if (navigating)
      {
        int availH = Math.max(0, mMapView.getHeight() - mPadTop - mPadBottom);
        double lookAheadTop = mPadTop + Math.round(availH * 0.36f);
        if (mLastNav != null && (mLastNav.snappedLat != 0 || mLastNav.snappedLon != 0 || mLastNav.lat != 0))
        {
          map.easeCamera(CameraUpdateFactory.newCameraPosition(
              mCamera.follow(mLastNav, mPadLeft, lookAheadTop, mPadRight, mPadBottom)), 500, false);
        }
        else if (mHasRiderFix)
        {
          double bearing = !Float.isNaN(mCompassHeadingDeg) ? mCompassHeadingDeg : map.getCameraPosition().bearing;
          map.easeCamera(CameraUpdateFactory.newCameraPosition(
              new CameraPosition.Builder()
                  .target(new LatLng(mRiderLat, mRiderLon))
                  .zoom(CameraDirector.ZOOM_CRUISE)
                  .tilt(CameraDirector.TILT_NAV)
                  .bearing(bearing)
                  .padding(mPadLeft, lookAheadTop, mPadRight, mPadBottom)
                  .build()), 500, false);
        }
      }
      else
      {
        map.setPadding(mPadLeft, mPadTop, mPadRight, mPadBottom);
        final double lat = mLastNav != null && (mLastNav.snappedLat != 0 || mLastNav.snappedLon != 0)
            ? mLastNav.snappedLat : (mHasRiderFix ? mRiderLat : mCenterLat);
        final double lon = mLastNav != null && (mLastNav.snappedLat != 0 || mLastNav.snappedLon != 0)
            ? mLastNav.snappedLon : (mHasRiderFix ? mRiderLon : mCenterLon);
        map.animateCamera(CameraUpdateFactory.newCameraPosition(
            mCamera.overview(lat, lon, 15.5, mPadLeft, mPadTop, mPadRight, mPadBottom)), 800);
      }
    });
  }

  @NonNull
  public CameraDirector getCameraDirector()
  {
    return mCamera;
  }

  public void onDestroy()
  {
    if (mPuckAnimator != null)
    {
      mPuckAnimator.cancel();
      mPuckAnimator = null;
    }
    if (mRouteRenderer != null)
    {
      mRouteRenderer.detach();
      mRouteRenderer = null;
    }
    mTrafficRenderer.detach();
    // LocalPmtilesServer is a process-lifecycle singleton: do not close it here;
    // the next loadStyle() health-checks and rebinds it if the OS killed the socket.
    mServer = null;
    mMapView.onDestroy();
  }
  public void onSaveInstanceState(@NonNull Bundle outState) { mMapView.onSaveInstanceState(outState); }

  public void setPmtilesFile(@Nullable File file)
  {
    mPmtilesFile = file;
    if (file != null && mPacksDir == null)
      mPacksDir = file.getParentFile();
  }

  public void setPacksDir(@Nullable File dir)
  {
    mPacksDir = dir;
  }

  public void setNightMode(boolean night)
  {
    mTrafficRenderer.setNightMode(night);
    if (mNight == night && mStyleLoadedOnce)
      return;
    mNight = night;
    if (mStyleLoadedOnce)
      loadStyle();
  }

  public void followLastKnown(double lat, double lon)
  {
    mCenterLat = lat;
    mCenterLon = lon;
    mMapView.getMapAsync(map -> {
      map.setPadding(mPadLeft, mPadTop, mPadRight, mPadBottom);
      map.animateCamera(CameraUpdateFactory.newCameraPosition(
          new CameraPosition.Builder()
              .target(new LatLng(lat, lon))
              .zoom(15.5)
              .padding(mPadLeft, mPadTop, mPadRight, mPadBottom)
              .build()));
    });
  }

  public void loadStyle()
  {
    final int styleGen = ++mStyleGen;
    mMapView.getMapAsync(map -> {
      if (styleGen != mStyleGen)
        return;
      mMap = map;
      org.maplibre.android.maps.UiSettings ui = map.getUiSettings();
      ui.setCompassEnabled(false);
      ui.setLogoEnabled(false);
      ui.setAttributionEnabled(false);
      // Glove-friendly zoom-out floor + camera locked to the world-base bbox
      // (90E..144E, 13S..9N): the rider can never pan outside the bundled base map.
      map.setMinZoomPreference(4.0);
      map.setLatLngBoundsForCameraTarget(new LatLngBounds.Builder()
          .include(new LatLng(9.0, 90.0)).include(new LatLng(-13.0, 144.0)).build());
      boolean wantNight = mNight;
      if (wantNight && readStyleAsset(mContext, "styles/rydnex_night.json") == null)
        wantNight = false;
      final boolean effectiveNight = wantNight;
      mTrafficRenderer.setNightMode(effectiveNight);

      File packsDir = mPacksDir != null ? mPacksDir
                    : (mPmtilesFile != null ? mPmtilesFile.getParentFile() : mContext.getFilesDir());
      String json = buildOfflineStyleJson(mContext, packsDir, effectiveNight);
      if (json == null)
      {
        Log.e(TAG, "No cockpit style asset found");
        return;
      }
      try
      {
        mServer = LocalPmtilesServer.forDirectory(packsDir, mContext);
      }
      catch (Exception ignored)
      {
      }
      File[] found = packsDir.listFiles((d, n) -> n.endsWith(".pmtiles") && !n.equals("world-base.pmtiles"));
      if (found == null || found.length == 0)
        Log.w(TAG, "No island PMTiles pack yet; world-base only");
      final String url = (found != null && found.length > 0) ? found[0].getName() : "";
      final boolean hadStyle = mStyleLoadedOnce;
      final CameraPosition prevCam = hadStyle ? map.getCameraPosition() : null;
      map.setStyle(new Style.Builder().fromJson(json), loaded -> {
        if (styleGen != mStyleGen)
          return;
        mStyleLoadedOnce = true;
        if (mRouteRenderer == null)
          mRouteRenderer = new RouteLayerRenderer(map);
        mRouteRenderer.setVisiblePadding(mPadLeft, mPadTop, mPadRight, mPadBottom);
        mRouteRenderer.setListener(mRouteSelectListener);
        mRouteRenderer.attach(loaded, effectiveNight, mCamera.isNavigating());
        attachPuck(loaded);
        mTrafficRenderer.setNightMode(effectiveNight);
        mTrafficRenderer.attach(loaded);
        attachPlaceLayers(loaded);
        applyLightMap(loaded);
        map.setPadding(mPadLeft, mPadTop, mPadRight, mPadBottom);
        if (!mCameraListenersAttached)
        {
          map.addOnCameraIdleListener(() -> updateCachedCamera(map));
          map.addOnCameraMoveListener(() -> updateCachedCamera(map));
          map.addOnCameraMoveStartedListener(reason -> {
            if (reason == MapLibreMap.OnCameraMoveStartedListener.REASON_API_GESTURE && mUserPanListener != null)
              mUserPanListener.onUserPan();
          });
          map.addOnMapClickListener(point -> {
            if (mRouteRenderer != null && mRouteRenderer.onMapClick(point))
              return true;
            if (mMapTapListener != null)
            {
              mMapTapListener.onMapTap(point.getLatitude(), point.getLongitude());
              return true;
            }
            return false;
          });
          mCameraListenersAttached = true;
        }
        if (prevCam != null && prevCam.target != null)
        {
          double topPad = mPadTop;
          if (mCamera.isNavigating())
          {
            int availH = Math.max(0, mMapView.getHeight() - mPadTop - mPadBottom);
            topPad = mPadTop + Math.round(availH * 0.36f);
          }
          map.moveCamera(CameraUpdateFactory.newCameraPosition(
              new CameraPosition.Builder(prevCam)
                  .padding(mPadLeft, topPad, mPadRight, mPadBottom)
                  .build()));
        }
        else
        {
          map.moveCamera(CameraUpdateFactory.newCameraPosition(
              new CameraPosition.Builder()
                  .target(new LatLng(mCenterLat, mCenterLon))
                  .zoom(15.5)
                  .padding(mPadLeft, mPadTop, mPadRight, mPadBottom)
                  .build()));
        }
        updateCachedCamera(map);
        StringBuilder srcInfo = new StringBuilder();
        for (org.maplibre.android.style.sources.Source s : loaded.getSources())
        {
          srcInfo.append(s.getId()).append('=');
          if (s instanceof org.maplibre.android.style.sources.VectorSource)
            srcInfo.append(((org.maplibre.android.style.sources.VectorSource) s).getUrl());
          srcInfo.append(' ');
        }
        Log.i(TAG, String.format(Locale.US, "style loaded night=%s firstPack=%s center=%.5f,%.5f zoom=%.1f sources=[%s]",
                                  effectiveNight, url, mCenterLat, mCenterLon, map.getCameraPosition().zoom, srcInfo));
      });
    });
  }

  /// Expands the single-template "basemap" source into one source per installed
  /// regional pack (world_base stays at the bottom). Overlap handling (first-match
  /// muxing approximation): road/building geometry cut from one full archive is
  /// byte-identical across packs, so double-draw in overlap bands is idempotent;
  /// the place-dot layer is emitted only for the first pack to avoid doubled dots.
  /// True tile-level union merging arrives with the Phase 5 pack installer.
  @NonNull
  private static String buildMultiPackStyle(@NonNull String jsonText,
                                            @Nullable LocalPmtilesServer server,
                                            @NonNull List<File> islandPacks) throws Exception
  {
    JSONObject style = new JSONObject(jsonText);
    JSONObject sources = style.optJSONObject("sources");
    if (sources == null)
      return jsonText;
    JSONArray origLayers = style.optJSONArray("layers");
    List<JSONObject> baseLayers = new ArrayList<>();
    JSONArray kept = new JSONArray();
    if (origLayers != null)
    {
      for (int i = 0; i < origLayers.length(); i++)
      {
        JSONObject layer = origLayers.getJSONObject(i);
        if ("basemap".equals(layer.optString("source")))
          baseLayers.add(layer);
        else
          kept.put(layer);
      }
    }
    sources.remove("basemap");
    List<String> packSourceIds = new ArrayList<>();
    if (server != null)
    {
      for (File pack : islandPacks)
      {
        String region = pack.getName().replace(".pmtiles", "");
        String sourceId = "pack_" + region;
        packSourceIds.add(sourceId);
        // pmtiles:// selects the native PMTiles reader (range reads over HTTP);
        // a bare http:// URL would be treated as TileJSON and loaded whole into heap.
        sources.put(sourceId, new JSONObject()
            .put("type", "vector")
            .put("url", "pmtiles://" + server.getUrlFor(pack.getName())));
      }
    }
    // Group by layer stage across all regional packs so labels & 3D buildings stay above every pack's roads/fills.
    for (JSONObject base : baseLayers)
    {
      String origId = base.optString("id");
      for (String sourceId : packSourceIds)
      {
        JSONObject clone = new JSONObject(base.toString());
        clone.put("source", sourceId);
        clone.put("id", sourceId + "-" + origId);
        kept.put(clone);
      }
    }
    style.put("sources", sources);
    style.put("layers", kept);
    return style.toString();
  }

  @Nullable
  private static String readStyleAsset(@NonNull Context context, @NonNull String path)
  {
    try (InputStream in = context.getAssets().open(path))
    {
      byte[] buf = id.moto.nav.engine.util.IoCompat.readAllBytes(in);
      return new String(buf, StandardCharsets.UTF_8);
    }
    catch (Exception e)
    {
      Log.e(TAG, "Cannot read " + path, e);
      return null;
    }
  }
}

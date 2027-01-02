package id.moto.nav.engine.map;

import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.PointF;
import android.graphics.RectF;
import android.graphics.Typeface;
import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import id.moto.nav.engine.routing.PolylineCodec;
import id.moto.nav.engine.routing.RouteOption;
import id.moto.nav.engine.routing.ValhallaOfflineRouter;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import org.maplibre.android.camera.CameraUpdateFactory;
import org.maplibre.android.geometry.LatLng;
import org.maplibre.android.geometry.LatLngBounds;
import org.maplibre.android.maps.MapLibreMap;
import org.maplibre.android.maps.Style;
import org.maplibre.android.style.expressions.Expression;
import org.maplibre.android.style.layers.Layer;
import org.maplibre.android.style.layers.LineLayer;
import org.maplibre.android.style.layers.Property;
import org.maplibre.android.style.layers.PropertyFactory;
import org.maplibre.android.style.layers.SymbolLayer;
import org.maplibre.android.style.sources.GeoJsonSource;
import org.maplibre.geojson.Feature;
import org.maplibre.geojson.FeatureCollection;
import org.maplibre.geojson.LineString;
import org.maplibre.geojson.Point;

/// Draws Valhalla route + alternates as Google Maps-styled MapLibre layers:
/// - Planning (Mode.ROUTE): Google Blue (#1A73E8 Day / #4285F4 Night) + dark blue casing,
///   light blue-grey alternates (#7BAAF7 / #8AB4F8) + Google Maps white/dark delta callout pills.
/// - Active Navigation: Vibrant Google Nav Blue (#0F53FF Day / #4285F4 Night) with bold casing
///   (#0B3599) and crisp white direction chevrons along the route; alternates/callouts hidden.
public final class RouteLayerRenderer
{
  public static final String SOURCE_ROUTES = "rydnex-routes-src";
  public static final String SOURCE_ROUTE_TRAFFIC = "rydnex-route-traffic-src";
  public static final String SOURCE_CALLOUTS = "rydnex-route-callouts-src";
  public static final String SOURCE_DETOUR = "rydnex-route-detour-src";
  public static final String LAYER_ALT_CASING = "rydnex-route-alt-casing";
  public static final String LAYER_ALT = "rydnex-route-alt";
  public static final String LAYER_ACTIVE_CASING = "rydnex-route-active-casing";
  public static final String LAYER_ACTIVE = "rydnex-route-active";
  public static final String LAYER_ROUTE_TRAFFIC = "rydnex-route-traffic";
  public static final String LAYER_ROUTE_ARROWS = "rydnex-route-arrows";
  public static final String LAYER_DETOUR = "rydnex-route-detour";
  public static final String LAYER_CALLOUT = "rydnex-route-callout";

  public static final String RACING_RED = "#E10600";
  public static final String GOOGLE_BLUE_DAY = "#1A73E8";
  public static final String GOOGLE_BLUE_NIGHT = "#4285F4";
  public static final String GOOGLE_NAV_BLUE_DAY = "#0F53FF";
  private static final String GOOGLE_CASING_DAY = "#1557B0";
  private static final String GOOGLE_CASING_NIGHT = "#174EA6";
  private static final String GOOGLE_NAV_CASING = "#0B3599";
  private static final String ALT_COLOR_DAY = "#7BAAF7";
  private static final String ALT_COLOR_NIGHT = "#8AB4F8";
  private static final String ALT_CASING = "#5F6368";
  private static final String ICON_ROUTE_ARROW = "rydnex-route-dir-arrow";

  public interface Listener
  {
    void onActiveRouteChanged(int index, @NonNull RouteOption route);
  }

  private final MapLibreMap mMap;
  private final List<RouteOption> mRoutes = new ArrayList<>();
  private final List<List<ValhallaOfflineRouter.LatLon>> mShapes = new ArrayList<>();
  @Nullable private List<ValhallaOfflineRouter.LatLon> mPreviewShape;
  @NonNull private FeatureCollection mRouteTrafficFeatures = FeatureCollection.fromFeatures(new Feature[0]);
  @NonNull private FeatureCollection mDetourFeatures = FeatureCollection.fromFeatures(new Feature[0]);
  private int mActive;
  private int mImageSerial;
  private int mPadLeft;
  private int mPadTop;
  private int mPadRight;
  private int mPadBottom;
  private boolean mNight;
  private boolean mNavigating;
  @Nullable private Style mStyle;
  @Nullable private Listener mListener;

  public RouteLayerRenderer(@NonNull MapLibreMap map)
  {
    mMap = map;
  }

  public void setListener(@Nullable Listener listener)
  {
    mListener = listener;
  }

  public void setNightMode(boolean night)
  {
    if (mNight == night)
      return;
    mNight = night;
    applyThemeAndMode();
    refresh();
  }

  public void setNavigating(boolean navigating)
  {
    if (mNavigating == navigating)
      return;
    mNavigating = navigating;
    applyThemeAndMode();
    refresh();
  }

  /// Call after every style load (setStyle wipes custom sources/layers).
  public void attach(@NonNull Style style, boolean night, boolean navigating)
  {
    mNight = night;
    mNavigating = navigating;
    attach(style);
  }

  public void attach(@NonNull Style style)
  {
    mStyle = style;
    if (style.getImage(ICON_ROUTE_ARROW) == null)
      style.addImage(ICON_ROUTE_ARROW, buildRouteArrowBitmap());

    if (style.getSource(SOURCE_ROUTES) == null)
    {
      style.addSource(new GeoJsonSource(SOURCE_ROUTES, FeatureCollection.fromFeatures(new Feature[0])));
      style.addSource(new GeoJsonSource(SOURCE_ROUTE_TRAFFIC, mRouteTrafficFeatures));
      style.addSource(new GeoJsonSource(SOURCE_CALLOUTS, FeatureCollection.fromFeatures(new Feature[0])));
      style.addSource(new GeoJsonSource(SOURCE_DETOUR, mDetourFeatures));

      Expression isActive = Expression.eq(Expression.get("active"), true);
      Expression isAlt = Expression.eq(Expression.get("active"), false);
      String anchorBelowLabels = findFirstLabelLayerId(style);

      addLayerBelowIfPresent(style, line(LAYER_ALT_CASING, ALT_CASING, 9f, 0.75f, isAlt), anchorBelowLabels);
      addLayerBelowIfPresent(style, line(LAYER_ALT, mNight ? ALT_COLOR_NIGHT : ALT_COLOR_DAY, 5.5f, 0.92f, isAlt),
                             anchorBelowLabels);
      addLayerBelowIfPresent(style, line(LAYER_ACTIVE_CASING, GOOGLE_CASING_DAY, 13.5f, 1f, isActive),
                             anchorBelowLabels);
      addLayerBelowIfPresent(style, line(LAYER_ACTIVE, GOOGLE_BLUE_DAY, 8.5f, 1f, isActive),
                             anchorBelowLabels);

      LineLayer routeTraffic = new LineLayer(LAYER_ROUTE_TRAFFIC, SOURCE_ROUTE_TRAFFIC).withProperties(
          PropertyFactory.lineColor(Expression.match(
              Expression.get("level"),
              Expression.literal("#FF9100"),
              Expression.stop(1, "#FF9100"),
              Expression.stop(2, "#EA4335"),
              Expression.stop(3, "#7F1D1D"))),
          PropertyFactory.lineWidth(mNavigating ? 10.5f : 8.5f),
          PropertyFactory.lineOpacity(1.0f),
          PropertyFactory.lineCap(Property.LINE_CAP_ROUND),
          PropertyFactory.lineJoin(Property.LINE_JOIN_ROUND));
      addLayerBelowIfPresent(style, routeTraffic, anchorBelowLabels);

      SymbolLayer arrows = new SymbolLayer(LAYER_ROUTE_ARROWS, SOURCE_ROUTES).withProperties(
          PropertyFactory.symbolPlacement(Property.SYMBOL_PLACEMENT_LINE),
          PropertyFactory.symbolSpacing(95f),
          PropertyFactory.iconImage(ICON_ROUTE_ARROW),
          PropertyFactory.iconSize(0.85f),
          PropertyFactory.iconRotationAlignment(Property.ICON_ROTATION_ALIGNMENT_MAP),
          PropertyFactory.iconAllowOverlap(false),
          PropertyFactory.iconIgnorePlacement(false));
      arrows.setFilter(isActive);
      addLayerBelowIfPresent(style, arrows, anchorBelowLabels);

      LineLayer detour = new LineLayer(LAYER_DETOUR, SOURCE_DETOUR).withProperties(
          PropertyFactory.lineColor("#F59E0B"),
          PropertyFactory.lineWidth(5.5f),
          PropertyFactory.lineDasharray(new Float[]{2f, 1.5f}),
          PropertyFactory.lineCap(Property.LINE_CAP_ROUND),
          PropertyFactory.lineJoin(Property.LINE_JOIN_ROUND));
      addLayerBelowIfPresent(style, detour, anchorBelowLabels);

      style.addLayer(new SymbolLayer(LAYER_CALLOUT, SOURCE_CALLOUTS).withProperties(
          PropertyFactory.iconImage(Expression.get("icon")),
          PropertyFactory.iconAllowOverlap(true),
          PropertyFactory.iconIgnorePlacement(true),
          PropertyFactory.iconAnchor(Property.ICON_ANCHOR_CENTER)));
    }
    else
    {
      GeoJsonSource rt = style.getSourceAs(SOURCE_ROUTE_TRAFFIC);
      if (rt != null)
        rt.setGeoJson(mRouteTrafficFeatures);
    }
    applyThemeAndMode();
    refresh();
  }

  @Nullable
  private static String findFirstLabelLayerId(@NonNull Style style)
  {
    for (Layer l : style.getLayers())
    {
      String id = l.getId();
      if ("road-labels".equals(id) || id.endsWith("-road-labels")
          || "places".equals(id) || id.endsWith("-places"))
        return id;
    }
    return null;
  }

  private static void addLayerBelowIfPresent(@NonNull Style style, @NonNull Layer layer, @Nullable String belowId)
  {
    if (belowId != null && style.getLayer(belowId) != null)
      style.addLayerBelow(layer, belowId);
    else
      style.addLayer(layer);
  }

  private void applyThemeAndMode()
  {
    Style s = mStyle;
    if (s == null)
      return;
    String activeColor = mNavigating
        ? (mNight ? GOOGLE_BLUE_NIGHT : GOOGLE_NAV_BLUE_DAY)
        : (mNight ? GOOGLE_BLUE_NIGHT : GOOGLE_BLUE_DAY);
    String activeCasing = mNavigating
        ? GOOGLE_NAV_CASING
        : (mNight ? GOOGLE_CASING_NIGHT : GOOGLE_CASING_DAY);
    float activeW = mNavigating ? 10.5f : 8.5f;
    float casingW = mNavigating ? 15.5f : 13.5f;
    String altColor = mNight ? ALT_COLOR_NIGHT : ALT_COLOR_DAY;
    String altVis = mNavigating ? Property.NONE : Property.VISIBLE;
    String arrowVis = mNavigating ? Property.VISIBLE : Property.NONE;

    Layer active = s.getLayer(LAYER_ACTIVE);
    if (active != null)
      active.setProperties(PropertyFactory.lineColor(activeColor), PropertyFactory.lineWidth(activeW));
    Layer routeTraffic = s.getLayer(LAYER_ROUTE_TRAFFIC);
    if (routeTraffic != null)
      routeTraffic.setProperties(PropertyFactory.lineWidth(activeW));
    Layer casing = s.getLayer(LAYER_ACTIVE_CASING);
    if (casing != null)
      casing.setProperties(PropertyFactory.lineColor(activeCasing), PropertyFactory.lineWidth(casingW));
    Layer alt = s.getLayer(LAYER_ALT);
    if (alt != null)
      alt.setProperties(PropertyFactory.lineColor(altColor), PropertyFactory.visibility(altVis));
    Layer altCas = s.getLayer(LAYER_ALT_CASING);
    if (altCas != null)
      altCas.setProperties(PropertyFactory.visibility(altVis));
    Layer callout = s.getLayer(LAYER_CALLOUT);
    if (callout != null)
      callout.setProperties(PropertyFactory.visibility(altVis));
    Layer arrows = s.getLayer(LAYER_ROUTE_ARROWS);
    if (arrows != null)
      arrows.setProperties(PropertyFactory.visibility(arrowVis));
  }

  /// Release listeners (Activity onStop/onDestroy).
  public void detach()
  {
    mStyle = null;
    mListener = null;
  }

  @NonNull
  private static LineLayer line(String id, String color, float width, float opacity, Expression filter)
  {
    LineLayer layer = new LineLayer(id, SOURCE_ROUTES).withProperties(
        PropertyFactory.lineColor(color),
        PropertyFactory.lineWidth(width),
        PropertyFactory.lineOpacity(opacity),
        PropertyFactory.lineCap(Property.LINE_CAP_ROUND),
        PropertyFactory.lineJoin(Property.LINE_JOIN_ROUND));
    layer.setFilter(filter);
    return layer;
  }

  /// Replaces the shown routes (index 0 = primary becomes active) and optionally fits the camera.
  public void setRoutes(@NonNull List<RouteOption> routes, boolean fitCamera)
  {
    setRoutes(routes, 0, fitCamera);
  }

  public void setRoutes(@NonNull List<RouteOption> routes, int activeIndex, boolean fitCamera)
  {
    mPreviewShape = null;
    mRoutes.clear();
    mShapes.clear();
    mRoutes.addAll(routes);
    for (RouteOption r : routes)
      mShapes.add(PolylineCodec.decode(r.geometryEncoded, 6));
    mActive = routes.isEmpty() ? 0 : Math.max(0, Math.min(activeIndex, routes.size() - 1));
    refresh();
    if (fitCamera)
      fitToRoutes();
  }

  /// Draws a flat [lat0, lon0, ...] polyline preview (Saved Trips / GPX import) before routing builds.
  public void setPreviewLine(@Nullable double[] flatLatLon, boolean fitCamera)
  {
    mRoutes.clear();
    mShapes.clear();
    mActive = 0;
    clearRouteTraffic();
    if (flatLatLon == null || flatLatLon.length < 4)
    {
      mPreviewShape = null;
      refresh();
      return;
    }
    List<ValhallaOfflineRouter.LatLon> shape = new ArrayList<>(flatLatLon.length / 2);
    for (int i = 0; i + 1 < flatLatLon.length; i += 2)
      shape.add(new ValhallaOfflineRouter.LatLon(flatLatLon[i], flatLatLon[i + 1]));
    mPreviewShape = shape;
    refresh();
    if (fitCamera)
      fitToShape(shape);
  }

  public void setDetourLine(@Nullable double[] leg1, @Nullable double[] leg2)
  {
    List<Feature> feats = new ArrayList<>(2);
    addDetourLeg(feats, leg1);
    addDetourLeg(feats, leg2);
    mDetourFeatures = FeatureCollection.fromFeatures(feats);
    if (mStyle != null)
    {
      GeoJsonSource src = mStyle.getSourceAs(SOURCE_DETOUR);
      if (src != null)
        src.setGeoJson(mDetourFeatures);
    }
  }

  public void clearDetour()
  {
    setDetourLine(null, null);
  }

  private static void addDetourLeg(@NonNull List<Feature> out, @Nullable double[] leg)
  {
    if (leg == null || leg.length < 4)
      return;
    List<Point> pts = new ArrayList<>(leg.length / 2);
    for (int i = 0; i + 1 < leg.length; i += 2)
      pts.add(Point.fromLngLat(leg[i + 1], leg[i]));
    out.add(Feature.fromGeometry(LineString.fromLngLats(pts)));
  }

  public void setRouteTrafficSegments(@NonNull List<TrafficLayerRenderer.FlowSegment> segments)
  {
    List<Feature> feats = new ArrayList<>(segments.size());
    for (TrafficLayerRenderer.FlowSegment seg : segments)
    {
      int pairs = seg.latLons.length / 2;
      if (pairs < 2)
        continue;
      List<Point> pts = new ArrayList<>(pairs);
      for (int i = 0; i < pairs; i++)
        pts.add(Point.fromLngLat(seg.latLons[i * 2 + 1], seg.latLons[i * 2]));
      Feature f = Feature.fromGeometry(LineString.fromLngLats(pts));
      f.addNumberProperty("level", seg.level);
      feats.add(f);
    }
    mRouteTrafficFeatures = FeatureCollection.fromFeatures(feats);
    if (mStyle != null)
    {
      GeoJsonSource src = mStyle.getSourceAs(SOURCE_ROUTE_TRAFFIC);
      if (src != null)
        src.setGeoJson(mRouteTrafficFeatures);
    }
  }

  public void clearRouteTraffic()
  {
    setRouteTrafficSegments(java.util.Collections.emptyList());
  }

  public void clear()
  {
    mPreviewShape = null;
    mRoutes.clear();
    mShapes.clear();
    mActive = 0;
    clearRouteTraffic();
    clearDetour();
    refresh();
  }

  public int getActiveRouteIndex()
  {
    return mActive;
  }

  /// Instantly swaps the highlighted route; no recomputation.
  public void setActiveRouteIndex(int index)
  {
    setActiveRouteIndex(index, true);
  }

  public void setActiveRouteIndex(int index, boolean notify)
  {
    if (index < 0 || index >= mRoutes.size() || index == mActive)
      return;
    mActive = index;
    clearRouteTraffic();
    refresh();
    if (notify && mListener != null)
      mListener.onActiveRouteChanged(index, mRoutes.get(index));
  }

  public void setVisiblePadding(int left, int top, int right, int bottom)
  {
    mPadLeft = Math.max(0, left);
    mPadTop = Math.max(0, top);
    mPadRight = Math.max(0, right);
    mPadBottom = Math.max(0, bottom);
  }

  private void fitToShape(@NonNull List<ValhallaOfflineRouter.LatLon> shape)
  {
    if (shape.size() < 2)
      return;
    LatLngBounds.Builder b = new LatLngBounds.Builder();
    for (ValhallaOfflineRouter.LatLon p : shape)
      b.include(new LatLng(p.lat, p.lon));
    fitBounds(b.build());
  }

  private void fitToRoutes()
  {
    LatLngBounds.Builder b = new LatLngBounds.Builder();
    int n = 0;
    for (List<ValhallaOfflineRouter.LatLon> shape : mShapes)
      for (ValhallaOfflineRouter.LatLon p : shape)
      {
        b.include(new LatLng(p.lat, p.lon));
        n++;
      }
    if (n < 2)
      return;
    fitBounds(b.build());
  }

  private void fitBounds(@NonNull LatLngBounds bounds)
  {
    try
    {
      int pad = 64;
      mMap.animateCamera(CameraUpdateFactory.newLatLngBounds(
          bounds, mPadLeft + pad, mPadTop + pad, mPadRight + pad, mPadBottom + pad));
    }
    catch (Exception ignored)
    {
    }
  }

  private void refresh()
  {
    Style style = mStyle;
    if (style == null)
      return;
    GeoJsonSource routes = style.getSourceAs(SOURCE_ROUTES);
    GeoJsonSource callouts = style.getSourceAs(SOURCE_CALLOUTS);
    if (routes == null || callouts == null)
      return;
    List<Feature> lines = new ArrayList<>();
    List<Feature> pills = new ArrayList<>();
    if (mPreviewShape != null && mPreviewShape.size() >= 2)
    {
      List<Point> pts = new ArrayList<>(mPreviewShape.size());
      for (ValhallaOfflineRouter.LatLon p : mPreviewShape)
        pts.add(Point.fromLngLat(p.lon, p.lat));
      Feature f = Feature.fromGeometry(LineString.fromLngLats(pts));
      f.addNumberProperty("index", 0);
      f.addBooleanProperty("active", true);
      lines.add(f);
      routes.setGeoJson(FeatureCollection.fromFeatures(lines));
      callouts.setGeoJson(FeatureCollection.fromFeatures(pills));
      return;
    }
    RouteOption active = mRoutes.isEmpty() ? null : mRoutes.get(Math.min(mActive, mRoutes.size() - 1));
    for (int i = 0; i < mShapes.size(); i++)
    {
      List<ValhallaOfflineRouter.LatLon> shape = mShapes.get(i);
      if (shape.size() < 2)
        continue;
      if (mNavigating && i != mActive)
        continue;
      List<Point> pts = new ArrayList<>(shape.size());
      for (ValhallaOfflineRouter.LatLon p : shape)
        pts.add(Point.fromLngLat(p.lon, p.lat));
      Feature f = Feature.fromGeometry(LineString.fromLngLats(pts));
      f.addNumberProperty("index", i);
      f.addBooleanProperty("active", i == mActive);
      lines.add(f);
      if (!mNavigating && i != mActive && active != null)
      {
        // Stagger callout anchor slightly by route index (35%, 52%, 68%) so multiple alternate pills don't stack.
        double frac = i == 1 ? 0.42 : (i == 2 ? 0.62 : 0.50);
        int midIdx = Math.max(0, Math.min(shape.size() - 1, (int) Math.round(shape.size() * frac)));
        ValhallaOfflineRouter.LatLon mid = shape.get(midIdx);
        String imageId = "route-callout-" + (mNight ? "n-" : "d-") + i + "-" + (mImageSerial++ % 4);
        style.addImage(imageId, pill(deltaLabel(mRoutes.get(i), active), mNight,
                                     mRoutes.get(i).hasToll ? tollTag() : null));
        Feature c = Feature.fromGeometry(Point.fromLngLat(mid.lon, mid.lat));
        c.addStringProperty("icon", imageId);
        c.addNumberProperty("index", i);
        pills.add(c);
      }
      else if (!mNavigating && i == mActive && active != null && active.hasToll)
      {
        // The selected toll track is labeled right on the map: [TOL] <road> (or duration when the road is unknown).
        ValhallaOfflineRouter.LatLon anchor = shape.get(shape.size() / 2);
        if (!Double.isNaN(active.tollMidLat) && !Double.isNaN(active.tollMidLon) && shape.size() >= 4)
        {
          int bestIdx = -1;
          double bestD2 = Double.MAX_VALUE;
          for (int k = 0; k < shape.size(); k++)
          {
            ValhallaOfflineRouter.LatLon p = shape.get(k);
            double dLat = p.lat - active.tollMidLat;
            double dLon = p.lon - active.tollMidLon;
            double d2 = dLat * dLat + dLon * dLon;
            if (d2 < bestD2)
            {
              bestD2 = d2;
              bestIdx = k;
            }
          }
          int lo = (int) Math.round(shape.size() * 0.25);
          int hi = (int) Math.round(shape.size() * 0.70);
          if (bestIdx >= Math.round(shape.size() * 0.20) && bestIdx <= Math.round(shape.size() * 0.75))
            anchor = shape.get(Math.max(lo, Math.min(hi, bestIdx)));
        }
        double lat = anchor.lat;
        double lon = anchor.lon;
        String label = active.viaSummary.isEmpty()
            ? Math.max(1, Math.round(active.timeSec / 60.0)) + " min"
            : (active.viaSummary.length() > 22 ? active.viaSummary.substring(0, 21).trim() + "\u2026"
                                               : active.viaSummary);
        String imageId = "route-callout-" + (mNight ? "n-" : "d-") + "toll-" + (mImageSerial++ % 4);
        style.addImage(imageId, pill(label, mNight, tollTag()));
        Feature c = Feature.fromGeometry(Point.fromLngLat(lon, lat));
        c.addStringProperty("icon", imageId);
        c.addNumberProperty("index", i);
        pills.add(c);
      }
    }
    routes.setGeoJson(FeatureCollection.fromFeatures(lines));
    callouts.setGeoJson(FeatureCollection.fromFeatures(pills));
  }

  @NonNull
  static String deltaLabel(@NonNull RouteOption alt, @NonNull RouteOption active)
  {
    long dMin = Math.round((alt.timeSec - active.timeSec) / 60.0);
    double dKm = alt.lengthKm - active.lengthKm;
    String t = dMin == 0 ? "Same time" : String.format(Locale.US, "%+d min", dMin);
    return String.format(Locale.US, "%s · %+.1f km", t, dKm);
  }

  /// "TOL" for Indonesian devices, "TOLL" otherwise.
  @NonNull
  static String tollTag()
  {
    String lang = Locale.getDefault().getLanguage();
    return "in".equals(lang) || "id".equals(lang) ? "TOL" : "TOLL";
  }

  @NonNull
  private static Bitmap pill(@NonNull String text, boolean night)
  {
    return pill(text, night, null);
  }

  /// Google Maps style alternate route callout pill (Day: white #FFFFFF + #DADCE0 border + #1A73E8 bold text;
  /// Night: #303134 + #5F6368 border + #8AB4F8 bold text), with an optional amber badge on its left.
  @NonNull
  private static Bitmap pill(@NonNull String text, boolean night, @Nullable String badge)
  {
    Paint tp = new Paint(Paint.ANTI_ALIAS_FLAG);
    tp.setTextSize(28f);
    tp.setTypeface(Typeface.DEFAULT_BOLD);
    tp.setColor(night ? 0xFF8AB4F8 : 0xFF1A73E8);
    float padX = 20f;
    Paint bp = null;
    float badgeW = 0f;
    float badgeGap = 10f;
    if (badge != null)
    {
      bp = new Paint(Paint.ANTI_ALIAS_FLAG);
      bp.setTextSize(22f);
      bp.setTypeface(Typeface.DEFAULT_BOLD);
      bp.setColor(0xFF111827);
      badgeW = bp.measureText(badge) + 18f;
    }
    int w = (int) Math.ceil(tp.measureText(text) + padX * 2 + (badge != null ? badgeW + badgeGap - 8f : 0f)) + 8;
    int h = 58;
    Bitmap bmp = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888);
    Canvas c = new Canvas(bmp);

    RectF rect = new RectF(4f, 3f, w - 4f, h - 5f);
    Paint shadow = new Paint(Paint.ANTI_ALIAS_FLAG);
    shadow.setColor(0x33000000);
    c.drawRoundRect(new RectF(rect.left, rect.top + 2.5f, rect.right, rect.bottom + 2.5f),
                    rect.height() / 2f, rect.height() / 2f, shadow);

    Paint bg = new Paint(Paint.ANTI_ALIAS_FLAG);
    bg.setColor(night ? 0xF5303134 : 0xFAFFFFFF);
    c.drawRoundRect(rect, rect.height() / 2f, rect.height() / 2f, bg);

    Paint stroke = new Paint(Paint.ANTI_ALIAS_FLAG);
    stroke.setStyle(Paint.Style.STROKE);
    stroke.setStrokeWidth(2.2f);
    stroke.setColor(night ? 0xFF5F6368 : 0xFFDADCE0);
    c.drawRoundRect(rect, rect.height() / 2f, rect.height() / 2f, stroke);

    float textX = 4f + padX;
    if (badge != null && bp != null)
    {
      RectF tag = new RectF(rect.left + 8f, rect.top + 7f, rect.left + 8f + badgeW, rect.bottom - 7f);
      Paint tagBg = new Paint(Paint.ANTI_ALIAS_FLAG);
      tagBg.setColor(0xFFF59E0B);
      c.drawRoundRect(tag, tag.height() / 2f, tag.height() / 2f, tagBg);
      Paint.FontMetrics bfm = bp.getFontMetrics();
      c.drawText(badge, tag.left + 9f, tag.centerY() - (bfm.ascent + bfm.descent) / 2f, bp);
      textX = tag.right + badgeGap;
    }

    Paint.FontMetrics fm = tp.getFontMetrics();
    c.drawText(text, textX, rect.centerY() - (fm.ascent + fm.descent) / 2f, tp);
    return bmp;
  }

  /// Crisp white forward-pointing chevron ('>') drawn along the active navigation polyline.
  @NonNull
  private static Bitmap buildRouteArrowBitmap()
  {
    int s = 28;
    Bitmap bmp = Bitmap.createBitmap(s, s, Bitmap.Config.ARGB_8888);
    Canvas c = new Canvas(bmp);
    Path p = new Path();
    p.moveTo(s * 0.30f, s * 0.20f);
    p.lineTo(s * 0.72f, s * 0.50f);
    p.lineTo(s * 0.30f, s * 0.80f);

    Paint halo = new Paint(Paint.ANTI_ALIAS_FLAG);
    halo.setStyle(Paint.Style.STROKE);
    halo.setStrokeCap(Paint.Cap.ROUND);
    halo.setStrokeJoin(Paint.Join.ROUND);
    halo.setStrokeWidth(5.5f);
    halo.setColor(0x800B3599);
    c.drawPath(p, halo);

    Paint fg = new Paint(Paint.ANTI_ALIAS_FLAG);
    fg.setStyle(Paint.Style.STROKE);
    fg.setStrokeCap(Paint.Cap.ROUND);
    fg.setStrokeJoin(Paint.Join.ROUND);
    fg.setStrokeWidth(3.4f);
    fg.setColor(0xFFFFFFFF);
    c.drawPath(p, fg);
    return bmp;
  }

  public boolean onMapClick(@NonNull LatLng point)
  {
    if (mStyle == null || mNavigating || mRoutes.size() < 2)
      return false;
    PointF px = mMap.getProjection().toScreenLocation(point);
    float r = 28f;
    RectF box = new RectF(px.x - r, px.y - r, px.x + r, px.y + r);
    List<Feature> hits = mMap.queryRenderedFeatures(box, LAYER_ALT, LAYER_ALT_CASING, LAYER_CALLOUT);
    for (Feature f : hits)
    {
      Number idx = f.getNumberProperty("index");
      if (idx != null)
      {
        setActiveRouteIndex(idx.intValue());
        return true;
      }
    }
    return false;
  }
}

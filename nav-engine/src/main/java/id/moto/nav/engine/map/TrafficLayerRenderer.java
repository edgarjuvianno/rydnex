package id.moto.nav.engine.map;

import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.Path;
import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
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

/// Draws TomTom traffic flow segments + incident pins as MapLibre GeoJSON layers (Phase 6, T6.2).
/// All layers are inserted below {@link MapSceneController#LAYER_PUCK_RING} and survive style reloads.
public final class TrafficLayerRenderer
{
  public static final String SOURCE_FLOW = "rydnex-traffic-flow-src";
  public static final String LAYER_FLOW_CASING = "rydnex-traffic-flow-casing-layer";
  public static final String LAYER_FLOW = "rydnex-traffic-flow-layer";
  public static final String SOURCE_INCIDENTS = "rydnex-traffic-incidents-src";
  public static final String LAYER_INCIDENTS = "rydnex-traffic-incidents-layer";

  private static final String ICON_ACCIDENT = "rydnex-inc-accident";
  private static final String ICON_CLOSED = "rydnex-inc-closed";
  private static final String ICON_WORKS = "rydnex-inc-works";
  private static final String ICON_JAM = "rydnex-inc-jam";

  public static final class FlowSegment
  {
    public final int level;
    @NonNull public final double[] latLons;

    public FlowSegment(int level, @NonNull double[] latLons)
    {
      this.level = level;
      this.latLons = latLons;
    }
  }

  public static final class IncidentPin
  {
    @NonNull public final String id;
    public final int category;
    public final double lat;
    public final double lon;
    @NonNull public final String title;

    public IncidentPin(@NonNull String id, int category, double lat, double lon, @NonNull String title)
    {
      this.id = id;
      this.category = category;
      this.lat = lat;
      this.lon = lon;
      this.title = title;
    }
  }

  @Nullable private Style mStyle;
  private float mDensity = 2.625f;
  private boolean mNight;
  @NonNull private FeatureCollection mCachedFlow = FeatureCollection.fromFeatures(new Feature[0]);
  @NonNull private FeatureCollection mCachedIncidents = FeatureCollection.fromFeatures(new Feature[0]);

  public void setDensity(float density)
  {
    if (density > 0f)
      mDensity = density;
  }

  public void setNightMode(boolean night)
  {
    mNight = night;
    Style s = mStyle;
    if (s == null || !s.isFullyLoaded())
      return;
    Layer casing = s.getLayer(LAYER_FLOW_CASING);
    if (casing instanceof LineLayer)
      ((LineLayer) casing).setProperties(PropertyFactory.lineColor(night ? "#D8E2F0" : "#1E293B"));
  }

  public void attach(@NonNull Style style)
  {
    mStyle = style;
    registerIncidentIcons(style, mDensity);

    if (style.getSource(SOURCE_FLOW) == null)
    {
      style.addSource(new GeoJsonSource(SOURCE_FLOW, mCachedFlow));
      Expression leftLaneOffset = Expression.interpolate(
          Expression.linear(), Expression.zoom(),
          Expression.stop(8, -0.5f),
          Expression.stop(11, -1.1f),
          Expression.stop(14, -2.1f),
          Expression.stop(17, -3.6f));
      LineLayer casingLayer = new LineLayer(LAYER_FLOW_CASING, SOURCE_FLOW).withProperties(
          PropertyFactory.lineColor(mNight ? "#D8E2F0" : "#1E293B"),
          PropertyFactory.lineWidth(Expression.interpolate(
              Expression.linear(), Expression.zoom(),
              Expression.stop(8, 2.0f),
              Expression.stop(11, 3.4f),
              Expression.stop(14, 4.8f),
              Expression.stop(17, 7.2f))),
          PropertyFactory.lineOffset(leftLaneOffset),
          PropertyFactory.lineOpacity(0.78f),
          PropertyFactory.lineCap(Property.LINE_CAP_ROUND),
          PropertyFactory.lineJoin(Property.LINE_JOIN_ROUND));
      insertTrafficLayer(style, casingLayer);

      LineLayer flowLayer = new LineLayer(LAYER_FLOW, SOURCE_FLOW).withProperties(
          PropertyFactory.lineColor(Expression.match(
              Expression.get("level"),
              Expression.literal("#16B857"),
              Expression.stop(0, "#16B857"),
              Expression.stop(1, "#FF7A00"),
              Expression.stop(2, "#E51C23"),
              Expression.stop(3, "#6B0F1A"))),
          PropertyFactory.lineWidth(Expression.interpolate(
              Expression.linear(), Expression.zoom(),
              Expression.stop(8, 1.2f),
              Expression.stop(11, 2.2f),
              Expression.stop(14, 3.3f),
              Expression.stop(17, 5.2f))),
          PropertyFactory.lineOffset(leftLaneOffset),
          PropertyFactory.lineOpacity(1.0f),
          PropertyFactory.lineCap(Property.LINE_CAP_ROUND),
          PropertyFactory.lineJoin(Property.LINE_JOIN_ROUND));
      insertTrafficLayer(style, flowLayer);
    }
    else
    {
      GeoJsonSource src = style.getSourceAs(SOURCE_FLOW);
      if (src != null)
        src.setGeoJson(mCachedFlow);
    }

    if (style.getSource(SOURCE_INCIDENTS) == null)
    {
      style.addSource(new GeoJsonSource(SOURCE_INCIDENTS, mCachedIncidents));
      SymbolLayer incLayer = new SymbolLayer(LAYER_INCIDENTS, SOURCE_INCIDENTS).withProperties(
          PropertyFactory.iconImage(Expression.get("icon")),
          PropertyFactory.iconAllowOverlap(true),
          PropertyFactory.iconIgnorePlacement(true),
          PropertyFactory.iconAnchor(Property.ICON_ANCHOR_CENTER));
      addBelowPuck(style, incLayer);
    }
    else
    {
      GeoJsonSource src = style.getSourceAs(SOURCE_INCIDENTS);
      if (src != null)
        src.setGeoJson(mCachedIncidents);
    }
  }

  public void detach()
  {
    mStyle = null;
  }

  public void setTrafficSegments(@NonNull List<FlowSegment> segments)
  {
    List<Feature> features = new ArrayList<>(segments.size());
    for (FlowSegment seg : segments)
    {
      int pairs = seg.latLons.length / 2;
      if (pairs < 2)
        continue;
      List<Point> pts = new ArrayList<>(pairs);
      for (int i = 0; i < pairs; i++)
        pts.add(Point.fromLngLat(seg.latLons[i * 2 + 1], seg.latLons[i * 2]));
      Feature f = Feature.fromGeometry(LineString.fromLngLats(pts));
      f.addNumberProperty("level", seg.level);
      features.add(f);
    }
    mCachedFlow = FeatureCollection.fromFeatures(features);
    applyFlow();
  }

  public void clearTraffic()
  {
    mCachedFlow = FeatureCollection.fromFeatures(Collections.emptyList());
    applyFlow();
  }

  public void setIncidents(@NonNull List<IncidentPin> incidents)
  {
    List<Feature> features = new ArrayList<>(incidents.size());
    for (IncidentPin inc : incidents)
    {
      Feature f = Feature.fromGeometry(Point.fromLngLat(inc.lon, inc.lat));
      f.addStringProperty("id", inc.id);
      f.addStringProperty("icon", iconForCategory(inc.category));
      f.addStringProperty("title", inc.title);
      features.add(f);
    }
    mCachedIncidents = FeatureCollection.fromFeatures(features);
    applyIncidents();
  }

  public void clearIncidents()
  {
    mCachedIncidents = FeatureCollection.fromFeatures(Collections.emptyList());
    applyIncidents();
  }

  private void applyFlow()
  {
    Style s = mStyle;
    if (s == null || !s.isFullyLoaded())
      return;
    GeoJsonSource src = s.getSourceAs(SOURCE_FLOW);
    if (src != null)
      src.setGeoJson(mCachedFlow);
  }

  private void applyIncidents()
  {
    Style s = mStyle;
    if (s == null || !s.isFullyLoaded())
      return;
    GeoJsonSource src = s.getSourceAs(SOURCE_INCIDENTS);
    if (src != null)
      src.setGeoJson(mCachedIncidents);
  }

  static void insertTrafficLayer(@NonNull Style style, @NonNull Layer layer)
  {
    for (String anchor : new String[]{
        RouteLayerRenderer.LAYER_ALT_CASING,
        RouteLayerRenderer.LAYER_ALT,
        RouteLayerRenderer.LAYER_ACTIVE_CASING,
        RouteLayerRenderer.LAYER_ACTIVE,
        "road-labels",
        MapSceneController.LAYER_PUCK_RING})
    {
      if (style.getLayer(anchor) != null)
      {
        style.addLayerBelow(layer, anchor);
        return;
      }
    }
    style.addLayer(layer);
  }

  static void addBelowPuck(@NonNull Style style, @NonNull Layer layer)
  {
    if (style.getLayer(MapSceneController.LAYER_PUCK_RING) != null)
      style.addLayerBelow(layer, MapSceneController.LAYER_PUCK_RING);
    else
      style.addLayer(layer);
  }

  @NonNull
  private static String iconForCategory(int category)
  {
    if (category == 1)
      return ICON_ACCIDENT;
    if (category == 7 || category == 8)
      return ICON_CLOSED;
    if (category == 9)
      return ICON_WORKS;
    return ICON_JAM;
  }

  private static void registerIncidentIcons(@NonNull Style style, float density)
  {
    int size = Math.max(44, Math.round(30f * density));
    if (style.getImage(ICON_ACCIDENT) == null)
      style.addImage(ICON_ACCIDENT, drawBadgeBitmap(0xFFDC2626, "!", size));
    if (style.getImage(ICON_CLOSED) == null)
      style.addImage(ICON_CLOSED, drawBadgeBitmap(0xFF7F1D1D, "X", size));
    if (style.getImage(ICON_WORKS) == null)
      style.addImage(ICON_WORKS, drawBadgeBitmap(0xFFD97706, "W", size));
    if (style.getImage(ICON_JAM) == null)
      style.addImage(ICON_JAM, drawBadgeBitmap(0xFFEA580C, "=", size));
  }

  @NonNull
  private static Bitmap drawBadgeBitmap(int fillColor, @NonNull String glyph, int size)
  {
    Bitmap bmp = Bitmap.createBitmap(size, size, Bitmap.Config.ARGB_8888);
    Canvas c = new Canvas(bmp);
    float cx = size * 0.5f;
    float cy = size * 0.5f;

    Paint ring = new Paint(Paint.ANTI_ALIAS_FLAG);
    ring.setColor(0xFFFFFFFF);
    c.drawCircle(cx, cy, size * 0.46f, ring);

    Paint fill = new Paint(Paint.ANTI_ALIAS_FLAG);
    fill.setColor(fillColor);
    c.drawCircle(cx, cy, size * 0.38f, fill);

    Paint text = new Paint(Paint.ANTI_ALIAS_FLAG);
    text.setColor(0xFFFFFFFF);
    text.setTextAlign(Paint.Align.CENTER);
    text.setTextSize(size * 0.42f);
    text.setFakeBoldText(true);
    Paint.FontMetrics fm = text.getFontMetrics();
    c.drawText(glyph, cx, cy - (fm.ascent + fm.descent) * 0.5f, text);
    return bmp;
  }
}

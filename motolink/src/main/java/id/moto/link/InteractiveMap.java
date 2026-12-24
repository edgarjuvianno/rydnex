package id.moto.link;

import android.app.Activity;
import android.app.Dialog;
import android.app.DialogFragment;
import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.Typeface;
import android.graphics.drawable.ColorDrawable;
import android.graphics.drawable.GradientDrawable;
import android.os.Bundle;
import android.util.TypedValue;
import android.view.Gravity;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;
import android.view.Window;
import android.widget.LinearLayout;
import android.widget.TextView;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.util.Locale;
import org.maplibre.android.MapLibre;
import org.maplibre.android.camera.CameraUpdateFactory;
import org.maplibre.android.geometry.LatLng;
import org.maplibre.android.maps.MapLibreMap;
import org.maplibre.android.maps.MapView;
import org.maplibre.android.maps.OnMapReadyCallback;
import org.maplibre.android.maps.Style;
import org.maplibre.android.maps.UiSettings;
import org.maplibre.android.style.expressions.Expression;
import org.maplibre.android.style.layers.CircleLayer;
import org.maplibre.android.style.layers.LineLayer;
import org.maplibre.android.style.layers.PropertyFactory;
import org.maplibre.android.style.layers.SymbolLayer;
import org.maplibre.android.style.sources.GeoJsonSource;

/// Tap-to-expand interactive map: a bottom sheet with a MapLibre vector view (pinch zoom, pan)
/// styled with the shared RYDNEX palette (assets/mapstyle, OpenFreeMap = OpenStreetMap data).
/// Used for the parked-bike map and ride route maps; the small static chips stay MapPreview.
final class InteractiveMap
{
  private static final int VIA = 0xFF2F6BEB;
  private static final int DEFAULT_START = 0xFF16A34A;
  private static final int LIGHT_BG = 0xFFF5F5F6;
  private static final int DARK_BG = 0xFF1A2A3E;
  private static final int DARK_CASING = 0xFF14202E;

  private InteractiveMap() {}

  /// @param line lat/lon pairs to draw as a route, or null for a single pin at centre.
  static void show(Activity activity, String title, double lat, double lon, double zoom,
                   double[] line, int pinColor, boolean dark)
  {
    int startColor = DEFAULT_START;
    int endColor = pinColor != 0 ? pinColor : VIA;
    show(activity, title, lat, lon, zoom, line, startColor, endColor, dark);
  }

  static void show(Activity activity, String title, double lat, double lon, double zoom,
                   double[] line, int startColor, int endColor, boolean dark)
  {
    if (line != null && line.length >= 4 && zoom < 0)
    {
      double minLat = 90, maxLat = -90, minLon = 180, maxLon = -180;
      for (int i = 0; i + 1 < line.length; i += 2)
      {
        minLat = Math.min(minLat, line[i]);
        maxLat = Math.max(maxLat, line[i]);
        minLon = Math.min(minLon, line[i + 1]);
        maxLon = Math.max(maxLon, line[i + 1]);
      }
      double span = Math.max((maxLon - minLon) * 1.4, (maxLat - minLat) * 1.8);
      zoom = span <= 0 ? 15 : Math.max(3, Math.min(18, Math.floor(Math.log(360.0 / span) / Math.log(2))));
      lat = (minLat + maxLat) / 2;
      lon = (minLon + maxLon) / 2;
    }
    SheetFragment f = new SheetFragment();
    Bundle args = new Bundle();
    args.putString("title", title);
    args.putDouble("lat", lat);
    args.putDouble("lon", lon);
    args.putDouble("zoom", zoom < 0 ? 15 : zoom);
    args.putBoolean("dark", dark);
    args.putInt("pin", endColor);
    args.putInt("startColor", startColor != 0 ? startColor : DEFAULT_START);
    args.putInt("endColor", endColor);
    if (line != null)
      args.putDoubleArray("line", line);
    f.setArguments(args);
    f.show(activity.getFragmentManager(), "interactive-map");
  }

  public static final class SheetFragment extends DialogFragment
  {
    private MapView mMapView;

    private static int dp(Context c, float v)
    {
      return Math.round(TypedValue.applyDimension(TypedValue.COMPLEX_UNIT_DIP, v,
                                                   c.getResources().getDisplayMetrics()));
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

    @Override
    public void onCreate(Bundle savedInstanceState)
    {
      super.onCreate(savedInstanceState);
      MapLibre.getInstance(getActivity());
    }

    @Override
    public Dialog onCreateDialog(Bundle savedInstanceState)
    {
      Dialog d = super.onCreateDialog(savedInstanceState);
      d.requestWindowFeature(Window.FEATURE_NO_TITLE);
      return d;
    }

    @Override
    public View onCreateView(LayoutInflater inflater, ViewGroup container, Bundle savedInstanceState)
    {
      Bundle a = getArguments() != null ? getArguments() : new Bundle();
      boolean dark = a.getBoolean("dark");
      Context ctx = getActivity();
      int surface = dark ? 0xFF1F252D : 0xFFFFFFFF;
      int text = dark ? 0xFFF2F4F7 : 0xFF171B21;
      int casing = Color.WHITE;

      LinearLayout root = new LinearLayout(ctx);
      root.setOrientation(LinearLayout.VERTICAL);
      GradientDrawable bg = new GradientDrawable();
      bg.setColor(surface);
      int r = dp(ctx, 24);
      bg.setCornerRadii(new float[] {r, r, r, r, 0, 0, 0, 0});
      root.setBackground(bg);
      root.setClipToOutline(true);

      View handle = new View(ctx);
      GradientDrawable hg = new GradientDrawable();
      hg.setColor(dark ? 0xFF3A4552 : 0xFFD3D9E0);
      hg.setCornerRadius(dp(ctx, 2));
      handle.setBackground(hg);
      LinearLayout.LayoutParams handleLp = new LinearLayout.LayoutParams(dp(ctx, 36), dp(ctx, 4));
      handleLp.gravity = Gravity.CENTER_HORIZONTAL;
      handleLp.topMargin = dp(ctx, 10);
      handleLp.bottomMargin = dp(ctx, 8);
      root.addView(handle, handleLp);

      LinearLayout head = new LinearLayout(ctx);
      head.setGravity(Gravity.CENTER_VERTICAL);
      head.setPadding(dp(ctx, 20), 0, dp(ctx, 12), 0);
      TextView title = new TextView(ctx);
      String rawTitle = a.getString("title");
      title.setText(rawTitle != null ? rawTitle : "");
      title.setTextSize(TypedValue.COMPLEX_UNIT_SP, 18);
      title.setTypeface(Typeface.create(Typeface.DEFAULT, Typeface.BOLD));
      title.setTextColor(text);
      head.addView(title, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
      TextView close = new TextView(ctx);
      close.setText("✕");
      close.setTextSize(TypedValue.COMPLEX_UNIT_SP, 18);
      close.setTextColor(text);
      close.setPadding(dp(ctx, 8), dp(ctx, 8), dp(ctx, 8), dp(ctx, 8));
      close.setOnClickListener(v -> dismiss());
      head.addView(close);
      root.addView(head);

      mMapView = new MapView(ctx);
      mMapView.setBackgroundColor(LIGHT_BG);
      mMapView.onCreate(savedInstanceState);
      root.addView(mMapView, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f));

      double lat = a.getDouble("lat"), lon = a.getDouble("lon"), zoom = a.getDouble("zoom");
      double[] line = a.getDoubleArray("line");
      int pin = a.getInt("pin");
      int startColor = a.getInt("startColor", DEFAULT_START);
      int endColor = a.getInt("endColor", pin != 0 ? pin : VIA);
      String styleJson = readAsset(ctx, "mapstyle/rydnex-light.json", false);
      mMapView.getMapAsync(new OnMapReadyCallback() {
        @Override
        public void onMapReady(MapLibreMap map)
        {
          UiSettings ui = map.getUiSettings();
          ui.setZoomGesturesEnabled(true);
          ui.setScrollGesturesEnabled(true);
          ui.setRotateGesturesEnabled(false);
          ui.setTiltGesturesEnabled(false);

          Style.Builder builder = new Style.Builder().fromJson(styleJson);
          if (line != null && line.length >= 4)
          {
            GeoJsonSource route = new GeoJsonSource("route");
            route.setGeoJson(routeGeoJson(line));
            builder.withSource(route);
            builder.withLayer(new LineLayer("route-casing", "route").withProperties(
                PropertyFactory.lineCap("round"), PropertyFactory.lineJoin("round"),
                PropertyFactory.lineColor(casing), PropertyFactory.lineWidth(7f)));
            builder.withLayer(new LineLayer("route-line", "route").withProperties(
                PropertyFactory.lineCap("round"), PropertyFactory.lineJoin("round"),
                PropertyFactory.lineColor(VIA), PropertyFactory.lineWidth(4f)));

            GeoJsonSource endpoints = new GeoJsonSource("route-endpoints");
            endpoints.setGeoJson(endpointsGeoJson(line, startColor, endColor));
            builder.withSource(endpoints);
            builder.withLayer(new CircleLayer("route-endpoints-casing", "route-endpoints").withProperties(
                PropertyFactory.circleColor(casing),
                PropertyFactory.circleRadius(9.5f)));
            builder.withLayer(new CircleLayer("route-endpoints-fill", "route-endpoints").withProperties(
                PropertyFactory.circleColor(Expression.get("color")),
                PropertyFactory.circleRadius(7f)));
          }
          else
          {
            builder.withImage("rydnex-pin", pinBitmap(ctx, pin, casing));
            GeoJsonSource pinSrc = new GeoJsonSource("pin");
            pinSrc.setGeoJson(pointGeoJson(lat, lon));
            builder.withSource(pinSrc);
            builder.withLayer(new SymbolLayer("pin-layer", "pin").withProperties(
                PropertyFactory.iconImage("rydnex-pin"),
                PropertyFactory.iconAllowOverlap(true),
                PropertyFactory.iconAnchor("bottom")));
          }
          map.setStyle(builder, style ->
              map.moveCamera(CameraUpdateFactory.newLatLngZoom(new LatLng(lat, lon), (float) zoom)));
        }
      });
      return root;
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

    @Override
    public void onStart()
    {
      super.onStart();
      if (mMapView != null)
        mMapView.onStart();
      Dialog d = getDialog();
      if (d != null && d.getWindow() != null)
      {
        int h = (int) (getResources().getDisplayMetrics().heightPixels * 0.78);
        d.getWindow().setLayout(ViewGroup.LayoutParams.MATCH_PARENT, h);
        d.getWindow().setGravity(Gravity.BOTTOM);
        d.getWindow().setBackgroundDrawable(new ColorDrawable(Color.TRANSPARENT));
      }
    }

    @Override
    public void onResume()
    {
      super.onResume();
      if (mMapView != null)
        mMapView.onResume();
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
    public void onSaveInstanceState(Bundle outState)
    {
      super.onSaveInstanceState(outState);
      if (mMapView != null)
        mMapView.onSaveInstanceState(outState);
    }

    @Override
    public void onLowMemory()
    {
      super.onLowMemory();
      if (mMapView != null)
        mMapView.onLowMemory();
    }

    @Override
    public void onDestroyView()
    {
      if (mMapView != null)
      {
        mMapView.onDestroy();
        mMapView = null;
      }
      super.onDestroyView();
    }
  }
}
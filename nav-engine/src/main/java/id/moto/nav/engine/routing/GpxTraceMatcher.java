package id.moto.nav.engine.routing;

import androidx.annotation.NonNull;
import java.util.ArrayList;
import java.util.List;
import org.json.JSONArray;
import org.json.JSONObject;

/// GPX map-matching via Valhalla trace_route (meili, map_snap): turns a raw
/// GPX track from Kurviger/Calimoto/RYDNEX LINK into road-snapped turn-by-turn
/// instructions (blueprint T2.4).
public final class GpxTraceMatcher
{
  private GpxTraceMatcher() {}

  private static final int MAX_TRACE_POINTS = 1500;

  /// Evenly thins very long GPX tracks (keeps first/last) so meili stays interactive.
  @NonNull
  public static List<ValhallaOfflineRouter.LatLon> decimate(@NonNull List<ValhallaOfflineRouter.LatLon> shape,
                                                           int max)
  {
    if (shape.size() <= max || max < 2)
      return shape;
    List<ValhallaOfflineRouter.LatLon> out = new ArrayList<>(max);
    double step = (shape.size() - 1) / (double) (max - 1);
    for (int i = 0; i < max; i++)
      out.add(shape.get((int) Math.round(i * step)));
    return out;
  }

  /// Minimal GPX reader: collects every trkpt/rtept lat/lon in document order.
  @NonNull
  public static List<ValhallaOfflineRouter.LatLon> parseGpx(@NonNull String gpxXml)
  {
    List<ValhallaOfflineRouter.LatLon> out = new ArrayList<>();
    java.util.regex.Matcher m = java.util.regex.Pattern
        .compile("<(?:trkpt|rtept)\\s+([^>]*?)/?>").matcher(gpxXml);
    java.util.regex.Pattern attr = java.util.regex.Pattern.compile("(lat|lon)\\s*=\\s*[\"']([^\"']+)[\"']");
    while (m.find())
    {
      Double lat = null;
      Double lon = null;
      java.util.regex.Matcher a = attr.matcher(m.group(1));
      while (a.find())
      {
        try
        {
          double v = Double.parseDouble(a.group(2));
          if ("lat".equals(a.group(1)))
            lat = v;
          else
            lon = v;
        }
        catch (NumberFormatException ignored)
        {
        }
      }
      if (lat != null && lon != null)
        out.add(new ValhallaOfflineRouter.LatLon(lat, lon));
    }
    return out;
  }

  @NonNull
  public static List<RouteOption> traceRoute(@NonNull List<ValhallaOfflineRouter.LatLon> shape,
                                             @NonNull MotoCostingProfile profile)
  {
    List<RouteOption> out = new ArrayList<>();
    if (shape.size() < 2)
      return out;
    String response = ValhallaEngine.traceRoute(buildTraceRequest(decimate(shape, MAX_TRACE_POINTS), profile));
    if (response == null)
    {
      android.util.Log.w("GpxTraceMatcher", "trace_route returned null (see ValhallaJNI log)");
      return out;
    }
    List<RouteOption> parsed = ValhallaOfflineRouter.parseOsrmRoutes(response);
    if (!parsed.isEmpty())
      return parsed;
    android.util.Log.w("GpxTraceMatcher", "no routes in response: " + response.substring(0, Math.min(400, response.length())));
    try
    {
      JSONObject trip = new JSONObject(response).optJSONObject("trip");
      if (trip != null)
        out.add(new RouteOption(0, trip.optJSONObject("summary") == null ? 0
                                 : trip.getJSONObject("summary").optDouble("length"),
                                 trip.optJSONObject("summary") == null ? 0
                                 : trip.getJSONObject("summary").optDouble("time"),
                                 trip.optString("shape", ""), 0, response));
    }
    catch (Exception ignored)
    {
    }
    return out;
  }

  @NonNull
  public static String buildTraceRequest(@NonNull List<ValhallaOfflineRouter.LatLon> shape,
                                         @NonNull MotoCostingProfile profile)
  {
    try
    {
      JSONObject req = new JSONObject();
      JSONArray pts = new JSONArray();
      for (ValhallaOfflineRouter.LatLon p : shape)
        pts.put(new JSONObject().put("lat", p.lat).put("lon", p.lon));
      req.put("shape", pts);
      req.put("costing", profile.costingName());
      req.put("costing_options", new JSONObject("{\"" + profile.costingName() + "\":"
                                                  + profile.toCostingOptionsJson() + "}"));
      req.put("shape_match", "map_snap");
      req.put("units", "kilometers");
      req.put("format", "osrm");
      req.put("shape_format", ValhallaOfflineRouter.GEOMETRY_FORMAT);
      req.put("banner_instructions", true);
      req.put("voice_instructions", true);
      req.put("directions_options", new JSONObject().put("language", "id-ID"));
      return req.toString();
    }
    catch (Exception e)
    {
      throw new IllegalStateException(e);
    }
  }
}

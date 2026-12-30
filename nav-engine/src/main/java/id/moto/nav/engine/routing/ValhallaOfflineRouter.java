package id.moto.nav.engine.routing;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import java.util.ArrayList;
import java.util.List;
import org.json.JSONArray;
import org.json.JSONObject;

/// Offline Valhalla routing over JNI. Requests use OSRM format with
/// banner_instructions + voice_instructions so Ferrostar's parser consumes the
/// response directly (Phase 3), and alternates:2 yields up to 3 routes
/// (verified against jawa.valhalla.tar in Phase 0).
public final class ValhallaOfflineRouter
{
  private ValhallaOfflineRouter() {}

  /// Geometry precision shared with PolylineCodec.decode() (Valhalla/OSRM polyline6).
  public static final String GEOMETRY_FORMAT = "polyline6";
  private static final long CACHE_BYTES_32 = 64L * 1024 * 1024;
  private static final long CACHE_BYTES_64 = 128L * 1024 * 1024;

  /// 32-bit processes get a 64 MB tile cache, 64-bit processes 128 MB (OOM guardrail).
  public static long maxCacheSizeBytes()
  {
    boolean is64;
    try
    {
      is64 = android.os.Process.is64Bit();
    }
    catch (Throwable t)
    {
      String arch = System.getProperty("os.arch", "");
      is64 = arch.contains("64") && !arch.contains("armv7") && !arch.contains("i686");
    }
    return is64 ? CACHE_BYTES_64 : CACHE_BYTES_32;
  }

  public static final class LatLon
  {
    public final double lat;
    public final double lon;

    public LatLon(double lat, double lon)
    {
      this.lat = lat;
      this.lon = lon;
    }
  }

  @NonNull
  public static String buildRouteRequest(@NonNull List<LatLon> points, @NonNull MotoCostingProfile profile)
  {
    return buildRouteRequest(points, profile, -1);
  }

  /// @param originHeadingDeg rider course (0..360) or negative when unknown. When known, the origin carries
  ///        heading + heading_tolerance 60 so an offline reroute never demands a sudden U-turn.
  @NonNull
  public static String buildRouteRequest(@NonNull List<LatLon> points, @NonNull MotoCostingProfile profile,
                                         double originHeadingDeg)
  {
    try
    {
      JSONObject req = new JSONObject();
      JSONArray locations = new JSONArray();
      for (int i = 0; i < points.size(); i++)
      {
        LatLon p = points.get(i);
        JSONObject loc = new JSONObject().put("lat", p.lat).put("lon", p.lon);
        if (i == 0 && originHeadingDeg >= 0)
          loc.put("heading", Math.round(originHeadingDeg) % 360).put("heading_tolerance", 60);
        locations.put(loc);
      }
      req.put("locations", locations);
      req.put("costing", profile.costingName());
      req.put("costing_options", new JSONObject("{\"" + profile.costingName() + "\":"
                                                  + profile.toCostingOptionsJson() + "}"));
      req.put("alternates", 2);
      req.put("units", "kilometers");
      req.put("format", "osrm");
      req.put("shape_format", GEOMETRY_FORMAT);
      req.put("geometries", GEOMETRY_FORMAT);
      req.put("banner_instructions", true);
      req.put("voice_instructions", true);
      req.put("directions_options", new JSONObject().put("language", "id-ID"));
      // Per-segment annotations (speed + posted maxspeed) consumed by SpeedLimitLookup via Ferrostar.
      req.put("filters", new JSONObject().put("action", "include").put("attributes", new JSONArray()
          .put("shape_attributes.time").put("shape_attributes.length")
          .put("shape_attributes.speed").put("shape_attributes.speed_limit")));
      return req.toString();
    }
    catch (Exception e)
    {
      throw new IllegalStateException(e);
    }
  }

  @NonNull
  public static List<RouteOption> route(@NonNull List<LatLon> points, @NonNull MotoCostingProfile profile)
  {
    return route(points, profile, -1);
  }

  @NonNull
  public static List<RouteOption> route(@NonNull List<LatLon> points, @NonNull MotoCostingProfile profile,
                                        double originHeadingDeg)
  {
    String response = ValhallaEngine.route(buildRouteRequest(points, profile, originHeadingDeg));
    if (response == null)
      return new ArrayList<>();
    if (profile == MotoCostingProfile.CAR_TOLL)
      response = promoteTollRoute(response);
    return parseOsrmRoutes(response);
  }

  private static final java.util.regex.Pattern TOLL_NAME =
      java.util.regex.Pattern.compile("(?i)\\b(jalan\\s+tol|jl\\.?\\s*tol|tol|toll)\\b");

  private static final class TollInfo
  {
    boolean hasToll;
    String name = "";
    double midLat = Double.NaN;
    double midLon = Double.NaN;
    String summary = "";
  }

  @NonNull
  private static TollInfo tollInfo(@NonNull JSONObject route)
  {
    TollInfo info = new TollInfo();
    List<JSONObject> tollSteps = new ArrayList<>();
    String namedToll = "";
    JSONArray legs = route.optJSONArray("legs");
    if (legs == null)
      return info;
    for (int l = 0; l < legs.length(); l++)
    {
      JSONObject leg = legs.optJSONObject(l);
      if (leg == null)
        continue;
      String summary = leg.optString("summary", "");
      if (l == 0)
        info.summary = summary;
      boolean summaryToll = TOLL_NAME.matcher(summary).find();
      if (summaryToll)
      {
        info.hasToll = true;
        if (namedToll.isEmpty())
          namedToll = summary;
      }
      JSONArray steps = leg.optJSONArray("steps");
      if (steps == null)
        continue;
      for (int s = 0; s < steps.length(); s++)
      {
        JSONObject step = steps.optJSONObject(s);
        if (step == null)
          continue;
        String name = step.optString("name", "");
        String ref = step.optString("ref", "");
        boolean toll = TOLL_NAME.matcher(name).find() || TOLL_NAME.matcher(ref).find();
        JSONArray inters = step.optJSONArray("intersections");
        if (inters != null)
          for (int k = 0; k < inters.length() && !toll; k++)
          {
            JSONObject inter = inters.optJSONObject(k);
            JSONArray classes = inter == null ? null : inter.optJSONArray("classes");
            if (classes != null)
              for (int c = 0; c < classes.length(); c++)
                if ("toll".equalsIgnoreCase(classes.optString(c)))
                {
                  toll = true;
                  break;
                }
          }
        if (!toll)
          continue;
        info.hasToll = true;
        tollSteps.add(step);
        if (namedToll.isEmpty() && !name.isEmpty() && TOLL_NAME.matcher(name).find())
          namedToll = name;
      }
    }
    if (namedToll.isEmpty())
      for (JSONObject st : tollSteps)
      {
        String name = st.optString("name", "");
        if (!name.isEmpty())
        {
          namedToll = name;
          break;
        }
      }
    if (info.hasToll)
    {
      info.name = namedToll.isEmpty() ? info.summary : namedToll;
      if (!tollSteps.isEmpty())
      {
        JSONObject man = tollSteps.get(tollSteps.size() / 2).optJSONObject("maneuver");
        JSONArray loc = man == null ? null : man.optJSONArray("location");
        if (loc != null && loc.length() >= 2)
        {
          info.midLon = loc.optDouble(0, Double.NaN);
          info.midLat = loc.optDouble(1, Double.NaN);
        }
      }
    }
    return info;
  }

  /// CAR_TOLL: when the first route avoids toll but an alternate uses it, the fastest toll route moves to index 0
  /// (others keep their relative order) before parsing so RouteOption.index and responseJson stay aligned.
  @NonNull
  private static String promoteTollRoute(@NonNull String response)
  {
    try
    {
      JSONObject root = new JSONObject(response);
      JSONArray routes = root.optJSONArray("routes");
      if (routes == null || routes.length() < 2)
        return response;
      boolean[] toll = new boolean[routes.length()];
      for (int i = 0; i < toll.length; i++)
        toll[i] = tollInfo(routes.getJSONObject(i)).hasToll;
      if (toll[0])
        return response;
      int best = -1;
      for (int i = 1; i < toll.length; i++)
        if (toll[i] && (best < 0 || routes.getJSONObject(i).optDouble("duration", Double.MAX_VALUE)
                                         < routes.getJSONObject(best).optDouble("duration", Double.MAX_VALUE)))
          best = i;
      if (best < 0)
        return response;
      JSONArray reordered = new JSONArray();
      reordered.put(routes.get(best));
      for (int i = 0; i < routes.length(); i++)
        if (i != best)
          reordered.put(routes.get(i));
      root.put("routes", reordered);
      return root.toString();
    }
    catch (Exception e)
    {
      return response;
    }
  }

  @NonNull
  public static List<RouteOption> parseOsrmRoutes(@NonNull String responseJson)
  {
    List<RouteOption> out = new ArrayList<>();
    try
    {
      JSONObject root = new JSONObject(responseJson);
      JSONArray routes = root.optJSONArray("routes");
      if (routes == null)
        routes = root.optJSONArray("matchings");  // trace_route + format=osrm (OSRM /match style)
      if (routes == null)
        return out;
      for (int i = 0; i < routes.length(); i++)
      {
        JSONObject route = routes.getJSONObject(i);
        int maneuvers = 0;
        JSONArray legs = route.optJSONArray("legs");
        if (legs != null && legs.length() > 0)
        {
          JSONArray steps = legs.getJSONObject(0).optJSONArray("steps");
          maneuvers = steps == null ? 0 : steps.length();
        }
        TollInfo toll = tollInfo(route);
        String via = toll.hasToll ? toll.name : toll.summary;
        out.add(new RouteOption(i, route.optDouble("distance") / 1000.0,
                                 route.optDouble("duration"),
                                 route.optString("geometry", ""), maneuvers, route.toString(),
                                 responseJson, toll.hasToll, via == null ? "" : via, toll.midLat, toll.midLon));
      }
    }
    catch (Exception ignored)
    {
    }
    return out;
  }

  /// Multi-pack tile_dir config (locked decision): regional .gph subsets extracted
  /// into ONE shared tile tree by ValhallaPackInstaller; tile_extract stays empty
  /// because Valhalla accepts only a single .tar there. Motorcycle-only diet:
  /// include_driving covers costing "motorcycle" in full (Phase 0 verified).
  @Nullable
  public static String configForPacksDir(@NonNull java.io.File packsDir)
  {
    try
    {
      java.io.File tiles = new java.io.File(packsDir, "valhalla_tiles");
      JSONObject mjolnir = new JSONObject()
          .put("tile_dir", tiles.getAbsolutePath())
          .put("tile_extract", "")
          .put("traffic_extract", "")
          .put("max_cache_size", maxCacheSizeBytes())
          .put("include_driving", true)
          .put("include_pedestrian", false)
          .put("include_bicycle", false)
          .put("include_motorcycle", true);
      return new JSONObject().put("mjolnir", mjolnir).toString();
    }
    catch (Exception e)
    {
      return null;
    }
  }

  @Nullable
  public static String buildConfigJson(@NonNull String tileExtractTarPath)
  {
    try
    {
      JSONObject mjolnir = new JSONObject()
          .put("tile_extract", tileExtractTarPath)
          .put("traffic_extract", "")
          .put("max_cache_size", maxCacheSizeBytes())
          .put("include_driving", true)
          .put("include_motorcycle", true);
      return new JSONObject().put("mjolnir", mjolnir).toString();
    }
    catch (Exception e)
    {
      return null;
    }
  }
}

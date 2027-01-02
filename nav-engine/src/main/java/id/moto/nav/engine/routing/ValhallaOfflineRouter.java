package id.moto.nav.engine.routing;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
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
    response = sanitizeTrivialCurveSteps(response);
    return parseOsrmRoutes(response);
  }

  private static final java.util.regex.Pattern DEPART_ANNOUNCEMENT =
      java.util.regex.Pattern.compile("(?i)^(?:Drive|Head|Bike|Ride|Walk|Start|Proceed|Mulai)\\b.*");
  private static final java.util.regex.Pattern THEN_TAIL =
      java.util.regex.Pattern.compile("(?i)\\.\\s+(?:Then|Lalu)\\b.*$");
  private static final java.util.regex.Pattern POST_CONTINUE_FOR =
      java.util.regex.Pattern.compile("(?i)^(?:Continue|Lurus\\s+terus)\\b.*\\b(?:for|sejauh)\\s+\\d.*");
  private static final java.util.regex.Pattern ARRIVE_ANNOUNCEMENT =
      java.util.regex.Pattern.compile("(?i).*\\b(?:arrive|arrived|destination|waypoint|tujuan|sampai|tiba)\\b.*");

  /// Suppresses false turn voice/banner cues on degree-2 curves & OSM way-tag splits along winding roads
  /// (e.g. Lembang) while preserving real branching intersections, U-turns, ramps, merges, and roundabouts.
  @NonNull
  public static String sanitizeTrivialCurveSteps(@NonNull String response)
  {
    try
    {
      JSONObject root = new JSONObject(response);
      JSONArray routes = root.optJSONArray("routes");
      if (routes == null || routes.length() == 0)
        return response;
      boolean mutated = false;
      for (int r = 0; r < routes.length(); r++)
      {
        JSONObject route = routes.optJSONObject(r);
        JSONArray legs = route == null ? null : route.optJSONArray("legs");
        if (legs == null)
          continue;
        for (int l = 0; l < legs.length(); l++)
        {
          JSONObject leg = legs.optJSONObject(l);
          JSONArray steps = leg == null ? null : leg.optJSONArray("steps");
          if (steps == null || steps.length() < 3)
            continue;
          int len = steps.length();
          boolean[] trivial = new boolean[len];
          for (int s = 1; s < len - 1; s++)
          {
            JSONObject step = steps.optJSONObject(s);
            JSONObject prevStep = steps.optJSONObject(s - 1);
            if (step != null && prevStep != null && isTrivialFollowRoadStep(step, prevStep))
              trivial[s] = true;
          }
          for (int s = 1; s < len - 1; s++)
          {
            if (!trivial[s])
              continue;
            mutated = true;
            JSONObject step = steps.optJSONObject(s);
            JSONObject prevStep = steps.optJSONObject(s - 1);
            if (step != null)
            {
              JSONObject man = step.optJSONObject("maneuver");
              if (man != null)
              {
                man.put("type", "continue");
                man.put("modifier", "straight");
              }
              // In OSRM format, step's own voiceInstructions/bannerInstructions describe step s+1 (the upcoming
              // maneuver at the end of step s), EXCEPT optional post-transition "Continue on X for Y km" chatter
              // at the start of step s or synthetic step-local fixtures.
              boolean nextIsArrive = (s + 1 == len - 1);
              if (trivial[s + 1])
              {
                step.put("voiceInstructions", new JSONArray());
                straightenBanners(step.optJSONArray("bannerInstructions"));
              }
              else
              {
                JSONArray stepVoices = step.optJSONArray("voiceInstructions");
                if (stepVoices != null && stepVoices.length() > 0)
                {
                  JSONArray kept = new JSONArray();
                  for (int v = 0; v < stepVoices.length(); v++)
                  {
                    JSONObject vi = stepVoices.optJSONObject(v);
                    if (vi == null)
                      continue;
                    String ann = vi.optString("announcement", "").trim();
                    if (POST_CONTINUE_FOR.matcher(ann).matches())
                      continue;
                    if (nextIsArrive && !ARRIVE_ANNOUNCEMENT.matcher(ann).matches())
                      continue;
                    kept.put(vi);
                  }
                  step.put("voiceInstructions", kept);
                }
                if (nextIsArrive)
                {
                  JSONArray sb = step.optJSONArray("bannerInstructions");
                  if (sb != null)
                  {
                    for (int b = 0; b < sb.length(); b++)
                    {
                      JSONObject bi = sb.optJSONObject(b);
                      JSONObject pri = bi == null ? null : bi.optJSONObject("primary");
                      if (pri != null && !"arrive".equalsIgnoreCase(pri.optString("type", "")))
                      {
                        pri.put("type", "continue");
                        pri.put("modifier", "straight");
                      }
                    }
                  }
                }
              }
            }

            // OSRM/Valhalla attaches the pre-transition voiceInstructions & bannerInstructions leading INTO step s
            // onto prevStep (steps[s - 1]).
            if (prevStep != null)
            {
              if (s - 1 == 0)
              {
                JSONArray v0 = prevStep.optJSONArray("voiceInstructions");
                JSONArray kept0 = new JSONArray();
                if (v0 != null)
                {
                  for (int v = 0; v < v0.length(); v++)
                  {
                    JSONObject vi = v0.optJSONObject(v);
                    if (vi == null)
                      continue;
                    String ann = vi.optString("announcement", "").trim();
                    if (DEPART_ANNOUNCEMENT.matcher(ann).matches())
                    {
                      String stripped = THEN_TAIL.matcher(ann).replaceFirst(".");
                      vi.put("announcement", stripped);
                      if (vi.has("ssmlAnnouncement"))
                        vi.put("ssmlAnnouncement", stripped);
                      kept0.put(vi);
                    }
                  }
                }
                prevStep.put("voiceInstructions", kept0);
              }
              else
              {
                prevStep.put("voiceInstructions", new JSONArray());
              }
              straightenBanners(prevStep.optJSONArray("bannerInstructions"));
            }
          }
        }
      }
      return mutated ? root.toString() : response;
    }
    catch (Exception e)
    {
      return response;
    }
  }

  private static boolean isTrivialFollowRoadStep(@NonNull JSONObject step, @NonNull JSONObject prevStep)
  {
    JSONObject man = step.optJSONObject("maneuver");
    if (man == null)
      return false;
    String type = man.optString("type", "").toLowerCase(Locale.ROOT).trim();
    String modifier = man.optString("modifier", "").toLowerCase(Locale.ROOT).trim();
    if ("uturn".equals(modifier))
      return false;
    if ("depart".equals(type) || "arrive".equals(type) || "roundabout".equals(type) || "rotary".equals(type)
        || "roundabout turn".equals(type) || type.startsWith("exit") || "on ramp".equals(type)
        || "off ramp".equals(type) || "merge".equals(type) || "end of road".equals(type)
        || "fork".equals(type))
    {
      return false;
    }
    String mode = step.optString("mode", "");
    String prevMode = prevStep.optString("mode", "");
    if ("ferry".equalsIgnoreCase(mode) || !mode.equalsIgnoreCase(prevMode))
      return false;

    int bearingCount = 99;
    JSONArray inters = step.optJSONArray("intersections");
    JSONObject inter0 = (inters != null && inters.length() > 0) ? inters.optJSONObject(0) : null;
    JSONArray bearings = inter0 == null ? null : inter0.optJSONArray("bearings");
    if (bearings != null)
      bearingCount = bearings.length();

    // (a) Degree-2 node: zero side-road branches at this vertex.
    if (bearingCount <= 2)
      return true;

    double turnAngle = computeStepTurnAngleDeg(man, inter0, bearings);

    // (b) "new name" / "notification" with gentle deflection (< 55 deg).
    if (("new name".equals(type) || "notification".equals(type)) && turnAngle < 55.0)
      return true;

    String curName = normalizeRoadName(step.optString("name", ""));
    String prevName = normalizeRoadName(prevStep.optString("name", ""));
    boolean straightOrSlight = modifier.isEmpty() || "straight".equals(modifier)
                               || "slight left".equals(modifier) || "slight right".equals(modifier);

    // (c) "continue" or same non-empty road name with straight/slight modifier or turnAngle < 50 deg.
    if (("continue".equals(type) || (!curName.isEmpty() && curName.equals(prevName)))
        && (straightOrSlight || turnAngle < 50.0))
    {
      return true;
    }

    // (d) Both unnamed on continue / slight * with turnAngle < 45 deg.
    if (curName.isEmpty() && prevName.isEmpty()
        && ("continue".equals(type) || modifier.startsWith("slight "))
        && turnAngle < 45.0)
    {
      return true;
    }
    return false;
  }

  private static double computeStepTurnAngleDeg(@NonNull JSONObject man, @Nullable JSONObject inter0,
                                                @Nullable JSONArray bearings)
  {
    if (man.has("bearing_before") && man.has("bearing_after"))
    {
      double before = man.optDouble("bearing_before", Double.NaN);
      double after = man.optDouble("bearing_after", Double.NaN);
      if (!Double.isNaN(before) && !Double.isNaN(after))
        return angularDiffDeg(before, after);
    }
    if (inter0 != null && bearings != null && inter0.has("in") && inter0.has("out"))
    {
      int inIdx = inter0.optInt("in", -1);
      int outIdx = inter0.optInt("out", -1);
      if (inIdx >= 0 && inIdx < bearings.length() && outIdx >= 0 && outIdx < bearings.length())
      {
        double travelBefore = (bearings.optDouble(inIdx) + 180.0) % 360.0;
        double travelAfter = bearings.optDouble(outIdx);
        return angularDiffDeg(travelBefore, travelAfter);
      }
    }
    return 180.0;
  }

  private static double angularDiffDeg(double a, double b)
  {
    double d = Math.abs(a - b) % 360.0;
    return d > 180.0 ? 360.0 - d : d;
  }

  @NonNull
  private static String normalizeRoadName(@Nullable String raw)
  {
    if (raw == null)
      return "";
    String s = raw.trim().toLowerCase(Locale.ROOT);
    if (s.isEmpty())
      return "";
    s = s.replaceAll("(?:\\s*/\\s*\\d+[a-z]?\\b)+|(?:\\s*;\\s*.*)$", "");
    s = s.replaceAll("^jln\\.?\\s+", "jalan ").replaceAll("^jl\\.?\\s+", "jalan ");
    return s.replaceAll("\\s+", " ").trim();
  }

  private static void straightenBanners(@Nullable JSONArray banners) throws org.json.JSONException
  {
    if (banners == null)
      return;
    for (int b = 0; b < banners.length(); b++)
    {
      JSONObject bi = banners.optJSONObject(b);
      if (bi == null)
        continue;
      JSONObject pri = bi.optJSONObject("primary");
      if (pri != null)
      {
        pri.put("type", "continue");
        pri.put("modifier", "straight");
      }
    }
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

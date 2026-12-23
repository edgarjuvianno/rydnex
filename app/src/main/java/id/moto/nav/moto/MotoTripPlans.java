package id.moto.nav.moto;

import android.content.Context;
import android.content.SharedPreferences;
import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import id.moto.nav.engine.routing.RouteMarkData;
import id.moto.nav.engine.routing.RouteMarkType;
import id.moto.link.protocol.Geo;
import id.moto.link.protocol.StopType;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.Comparator;
import java.util.List;
import org.json.JSONArray;
import org.json.JSONException;
import org.json.JSONObject;

// Saved multi-stop rides: a start, stops in riding order, and the destination as the last waypoint.
public final class MotoTripPlans
{
  public static final class Waypoint
  {
    public final String title;
    public final double lat;
    public final double lon;
    // Passed silently to keep the route on an imported GPX line; not announced as a stop.
    public final boolean via;
    @NonNull
    public final StopType type;

    public Waypoint(@NonNull String title, double lat, double lon)
    {
      this(title, lat, lon, false, StopType.STOP);
    }

    public Waypoint(@NonNull String title, double lat, double lon, boolean via, @NonNull StopType type)
    {
      this.title = title;
      this.lat = lat;
      this.lon = lon;
      this.via = via;
      this.type = type;
    }
  }

  // The line of the route as built when the ride was saved, shown again without routing when it is opened.
  public static final class SavedRoute
  {
    // Flat [lat0, lon0, lat1, lon1, ...].
    public final double[] line;
    public final double meters;
    public final int seconds;

    public SavedRoute(@NonNull double[] line, double meters, int seconds)
    {
      this.line = line;
      this.meters = meters;
      this.seconds = seconds;
    }
  }

  public static final class Plan
  {
    public final String name;
    // Where the ride was planned from; null only for plans saved before the start was stored.
    @Nullable
    public final Waypoint start;
    public final List<Waypoint> waypoints;
    // Null for plans saved before the route line was stored.
    @Nullable
    public final SavedRoute route;
    // Imported and not opened yet: the list shows a New label.
    public final boolean fresh;

    public Plan(@NonNull String name, @Nullable Waypoint start, @NonNull List<Waypoint> waypoints,
                @Nullable SavedRoute route)
    {
      this(name, start, waypoints, route, false);
    }

    public Plan(@NonNull String name, @Nullable Waypoint start, @NonNull List<Waypoint> waypoints,
                @Nullable SavedRoute route, boolean fresh)
    {
      this.name = name;
      this.start = start;
      this.waypoints = Collections.unmodifiableList(new ArrayList<>(waypoints));
      this.route = route;
      this.fresh = fresh;
    }

    @NonNull
    public Waypoint destination()
    {
      return waypoints.get(waypoints.size() - 1);
    }

    // Stops between start and destination, not counting via points.
    public int stopCount()
    {
      return waypoints.size() - 1 - viaCount();
    }

    public int viaCount()
    {
      int n = 0;
      for (Waypoint w : waypoints)
        if (w.via)
          n++;
      return n;
    }
  }

  private static final String PREFS = "moto_plans";
  private static final String KEY = "plans";
  // A route line within this many meters of the full one looks the same on the map at any zoom a rider uses.
  static final double LINE_TOLERANCE_M = 2.0;

  private MotoTripPlans() {}

  @NonNull
  static SavedRoute savedRoute(@NonNull double[] line, int seconds)
  {
    double[] simplified = Geo.simplify(line, LINE_TOLERANCE_M);
    return new SavedRoute(simplified, Geo.lengthMeters(line), seconds);
  }

  @Nullable
  static Waypoint startFrom(@NonNull RouteMarkData[] points, @NonNull String myPositionTitle)
  {
    for (RouteMarkData p : points)
      if (p.mPointType == RouteMarkType.Start)
        return new Waypoint(p.mIsMyPosition ? myPositionTitle : titleOf(p), p.mLat, p.mLon);
    return null;
  }

  @NonNull
  private static String titleOf(@NonNull RouteMarkData p)
  {
    return p.mTitle == null || p.mTitle.isEmpty() ? MotoI18n.t("Point") : p.mTitle;
  }

  // Stops and the destination in riding order, without the start.
  @NonNull
  static List<Waypoint> waypointsFrom(@NonNull RouteMarkData[] points)
  {
    List<RouteMarkData> ordered = new ArrayList<>(Arrays.asList(points));
    ordered.removeIf(p -> p.mPointType == RouteMarkType.Start);
    ordered.sort(Comparator.comparingInt((RouteMarkData p) -> p.mPointType == RouteMarkType.Finish ? 1 : 0)
                     .thenComparingInt(p -> p.mIntermediateIndex));
    List<Waypoint> out = new ArrayList<>();
    for (RouteMarkData p : ordered)
      out.add(new Waypoint(titleOf(p), p.mLat, p.mLon, MotoGpxImport.VIA_TITLE.equals(p.mTitle),
                           MotoStopTypes.fromSymbol(p.mSymbol)));
    return out;
  }

  @NonNull
  private static SharedPreferences prefs(@NonNull Context c)
  {
    return c.getApplicationContext().getSharedPreferences(PREFS, Context.MODE_PRIVATE);
  }

  @NonNull
  public static List<Plan> load(@NonNull Context c)
  {
    List<Plan> out = new ArrayList<>();
    try
    {
      JSONArray arr = new JSONArray(prefs(c).getString(KEY, "[]"));
      for (int i = 0; i < arr.length(); i++)
      {
        JSONObject o = arr.getJSONObject(i);
        JSONArray pts = o.getJSONArray("w");
        List<Waypoint> waypoints = new ArrayList<>();
        for (int j = 0; j < pts.length(); j++)
        {
          JSONObject w = pts.getJSONObject(j);
          waypoints.add(new Waypoint(w.optString("t"), w.optDouble("la"), w.optDouble("lo"), w.optBoolean("v"),
                                     StopType.fromCode(w.optString("k"))));
        }
        JSONObject s = o.optJSONObject("s");
        Waypoint start = s == null ? null : new Waypoint(s.optString("t"), s.optDouble("la"), s.optDouble("lo"));
        if (!waypoints.isEmpty())
          out.add(new Plan(o.optString("n"), start, waypoints, readRoute(o.optJSONObject("r")), o.optBoolean("new")));
      }
    }
    catch (JSONException ignored)
    {}
    return out;
  }

  @Nullable
  private static SavedRoute readRoute(@Nullable JSONObject r) throws JSONException
  {
    if (r == null)
      return null;
    JSONArray l = r.getJSONArray("l");
    double[] line = new double[l.length()];
    for (int i = 0; i < line.length; i++)
      line[i] = l.getDouble(i);
    return line.length < 4 ? null : new SavedRoute(line, r.optDouble("m"), r.optInt("t"));
  }

  private static void save(@NonNull Context c, @NonNull List<Plan> plans)
  {
    JSONArray arr = new JSONArray();
    try
    {
      for (Plan p : plans)
      {
        JSONArray pts = new JSONArray();
        for (Waypoint w : p.waypoints)
        {
          JSONObject wo = new JSONObject().put("t", w.title).put("la", w.lat).put("lo", w.lon);
          if (w.via)
            wo.put("v", true);
          if (w.type != StopType.STOP)
            wo.put("k", w.type.code);
          pts.put(wo);
        }
        JSONObject o = new JSONObject().put("n", p.name).put("w", pts);
        if (p.fresh)
          o.put("new", true);
        if (p.start != null)
          o.put("s", new JSONObject().put("t", p.start.title).put("la", p.start.lat).put("lo", p.start.lon));
        if (p.route != null)
        {
          JSONArray line = new JSONArray();
          for (double v : p.route.line)
            line.put(Math.round(v * 1e6) / 1e6);
          o.put("r", new JSONObject().put("l", line).put("m", p.route.meters).put("t", p.route.seconds));
        }
        arr.put(o);
      }
    }
    catch (JSONException ignored)
    {}
    prefs(c).edit().putString(KEY, arr.toString()).commit();
    MotoPersistentData.backup(c);
  }

  // A plan with the same name is replaced, so re-saving an edited ride updates it.
  public static void add(@NonNull Context c, @NonNull Plan plan)
  {
    List<Plan> plans = load(c);
    plans.removeIf(p -> p.name.equalsIgnoreCase(plan.name));
    plans.add(0, plan);
    save(c, plans);
  }

  // "Lembang loop" becomes "Lembang loop (2)" when that name is taken.
  @NonNull
  public static String uniqueName(@NonNull Context c, @NonNull String name)
  {
    return uniqueName(load(c), name);
  }

  @NonNull
  static String uniqueName(@NonNull List<Plan> plans, @NonNull String name)
  {
    String candidate = name;
    for (int n = 2; taken(plans, candidate); n++)
      candidate = name + " (" + n + ")";
    return candidate;
  }

  private static boolean taken(@NonNull List<Plan> plans, @NonNull String name)
  {
    for (Plan p : plans)
      if (p.name.equalsIgnoreCase(name))
        return true;
    return false;
  }

  public static void markSeen(@NonNull Context c, @NonNull String name)
  {
    List<Plan> plans = load(c);
    boolean changed = false;
    for (int i = 0; i < plans.size(); i++)
    {
      Plan p = plans.get(i);
      if (p.fresh && p.name.equals(name))
      {
        plans.set(i, new Plan(p.name, p.start, p.waypoints, p.route, false));
        changed = true;
      }
    }
    if (changed)
      save(c, plans);
  }

  public static void delete(@NonNull Context c, @NonNull String name)
  {
    List<Plan> plans = load(c);
    plans.removeIf(p -> p.name.equals(name));
    save(c, plans);
  }
}

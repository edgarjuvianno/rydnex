package id.moto.nav.moto;

import android.content.Context;
import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import id.moto.link.protocol.Geo;
import id.moto.link.protocol.Gpx;
import id.moto.link.protocol.Messages;
import id.moto.link.protocol.StopType;
import id.moto.nav.engine.routing.GpxTraceMatcher;
import id.moto.nav.engine.routing.MotoCostingProfile;
import id.moto.nav.engine.routing.PolylineCodec;
import id.moto.nav.engine.routing.RouteOption;
import id.moto.nav.engine.routing.ValhallaEngine;
import id.moto.nav.engine.routing.ValhallaOfflineRouter;
import java.util.ArrayList;
import java.util.List;

// Turns a parsed GPX file into a saved trip, and cuts a trip to join it from where the rider is.
final class MotoGpxImport
{
  static final String VIA_TITLE = MotoI18n.t("Via point");
  // Used when the file and the map have no name for the start.
  static final String START_TITLE = MotoI18n.t("Start");
  // A trip starting further away than this is joined at its nearest point instead.
  static final double JOIN_AFTER_M = 2_000;
  // Rough motorbike average over mixed roads, for a ride time before RYDNEX builds the route.
  static final double ESTIMATE_KMH = id.moto.nav.BuildConfig.MOTO_CAR ? 55 : 40;
  // A join point this close to the next stop is not worth its own detour.
  private static final double JOIN_SKIP_M = 500;

  interface Namer
  {
    // An address for the spot, or empty when none is known.
    @NonNull
    String nameAt(double lat, double lon);

    // For a stop the file gives no type: the map feature there.
    @NonNull
    default StopType typeAt(double lat, double lon)
    {
      return StopType.STOP;
    }
  }

  /// Names and types from the map; needs the core up.
  static final Namer MAP = new Namer() {
    @NonNull
    @Override
    public String nameAt(double lat, double lon)
    {
      return MotoPlaces.spotName(lat, lon);
    }

    @NonNull
    @Override
    public StopType typeAt(double lat, double lon)
    {
      return MotoStopTypes.near(lat, lon);
    }
  };

  private MotoGpxImport() {}

  @NonNull
  static MotoTripPlans.Plan toPlan(@NonNull Gpx.Trip trip, @NonNull String name, @NonNull Namer namer)
  {
    List<Gpx.Point> points = trip.points;
    List<MotoTripPlans.Waypoint> waypoints = new ArrayList<>();
    int stop = 0;
    for (int i = 1; i < points.size(); i++)
    {
      Gpx.Point p = points.get(i);
      boolean last = i == points.size() - 1;
      if (!p.via && !last)
        stop++;
      String fallback = last ? MotoI18n.t("Destination") : MotoI18n.t("Stop ") + stop;
      waypoints.add(new MotoTripPlans.Waypoint(p.via ? VIA_TITLE : title(p, namer, fallback), p.lat, p.lon, p.via,
                                               p.via || p.type != StopType.STOP ? p.type : namer.typeAt(p.lat, p.lon)));
    }
    Gpx.Point s = points.get(0);
    MotoTripPlans.Waypoint start = new MotoTripPlans.Waypoint(title(s, namer, START_TITLE), s.lat, s.lon);
    MotoTripPlans.SavedRoute route =
        namer == MAP
            ? matchToRoad(trip, id.moto.nav.BuildConfig.MOTO_CAR ? MotoCostingProfile.CAR_TOLL
                                                                 : MotoCostingProfile.TOURING)
            : null;
    if (route == null)
    {
      int seconds = (int) Math.round(trip.meters / (ESTIMATE_KMH / 3.6));
      route = new MotoTripPlans.SavedRoute(trip.line, trip.meters, seconds);
    }
    return new MotoTripPlans.Plan(name, start, waypoints, route, true);
  }

  /// Map-matches a raw GPX track onto installed Valhalla tiles; falls back to raw {@code trip.line}
  /// + {@link #ESTIMATE_KMH} if Valhalla is not ready or tracing fails.
  @NonNull
  static MotoTripPlans.SavedRoute matchToRoad(@NonNull Gpx.Trip trip, @NonNull MotoCostingProfile profile)
  {
    if (ValhallaEngine.isLibraryLoaded() && trip.line.length >= 4)
    {
      try
      {
        List<ValhallaOfflineRouter.LatLon> shape = new ArrayList<>(trip.line.length / 2);
        for (int i = 0; i + 1 < trip.line.length; i += 2)
          shape.add(new ValhallaOfflineRouter.LatLon(trip.line[i], trip.line[i + 1]));
        List<RouteOption> matched = GpxTraceMatcher.traceRoute(shape, profile);
        if (!matched.isEmpty())
        {
          RouteOption best = matched.get(0);
          List<ValhallaOfflineRouter.LatLon> snapped = PolylineCodec.decode(best.geometryEncoded, 6);
          if (snapped.size() >= 2)
          {
            double[] line = new double[snapped.size() * 2];
            for (int i = 0; i < snapped.size(); i++)
            {
              line[i * 2] = snapped.get(i).lat;
              line[i * 2 + 1] = snapped.get(i).lon;
            }
            double meters = best.lengthKm > 0 ? best.lengthKm * 1000.0 : trip.meters;
            int seconds = best.timeSec > 0 ? (int) Math.round(best.timeSec)
                                           : (int) Math.round(meters / (ESTIMATE_KMH / 3.6));
            return new MotoTripPlans.SavedRoute(line, meters, seconds);
          }
        }
      }
      catch (Exception ignored)
      {
      }
    }
    int seconds = (int) Math.round(trip.meters / (ESTIMATE_KMH / 3.6));
    return new MotoTripPlans.SavedRoute(trip.line, trip.meters, seconds);
  }

  @NonNull
  static Gpx.Trip fromMessage(@NonNull Messages.Trip t)
  {
    return new Gpx.Trip(t.name, t.points, t.line, t.meters, 1, 0);
  }

  /// Saves a trip from the phone as a new plan, named from the map when the core is up.
  @NonNull
  static MotoTripPlans.Plan save(@NonNull Context context, @NonNull Gpx.Trip trip)
  {
    MotoTripPlans.Plan plan = toPlan(trip, MotoTripPlans.uniqueName(context, trip.name), MAP);
    MotoTripPlans.add(context, plan);
    return plan;
  }

  @NonNull
  private static String title(@NonNull Gpx.Point p, @NonNull Namer namer, @NonNull String fallback)
  {
    if (!p.name.isEmpty())
      return p.name;
    String address = namer.nameAt(p.lat, p.lon);
    return address.isEmpty() ? fallback : address;
  }

  static final class Join
  {
    // Where the rider meets the trip's line.
    final double lat;
    final double lon;
    // From the rider to that point, straight.
    final double meters;
    // The point (as a silent via when it is not next to a stop), then the stops after it.
    final List<MotoTripPlans.Waypoint> waypoints;

    Join(double lat, double lon, double meters, List<MotoTripPlans.Waypoint> waypoints)
    {
      this.lat = lat;
      this.lon = lon;
      this.meters = meters;
      this.waypoints = waypoints;
    }
  }

  // Null when the trip has no line or starts close enough to ride from its start.
  @Nullable
  static Join join(@NonNull MotoTripPlans.Plan plan, double lat, double lon)
  {
    if (plan.route == null || plan.start == null || plan.route.line.length < 4
        || Geo.distance(lat, lon, plan.start.lat, plan.start.lon) <= JOIN_AFTER_M)
      return null;
    double[] line = plan.route.line;
    int n = line.length / 2;
    double[] cum = new double[n];
    for (int i = 1; i < n; i++)
      cum[i] = cum[i - 1] + Geo.distance(line[2 * i - 2], line[2 * i - 1], line[2 * i], line[2 * i + 1]);

    double[] me = project(line, cum, lat, lon);
    double bestAt = me[3];
    double bestLat = me[1];
    double bestLon = me[2];

    List<MotoTripPlans.Waypoint> rest = new ArrayList<>();
    List<MotoTripPlans.Waypoint> all = plan.waypoints;
    for (int i = 0; i < all.size(); i++)
    {
      MotoTripPlans.Waypoint w = all.get(i);
      if (i == all.size() - 1 || project(line, cum, w.lat, w.lon)[3] > bestAt)
        rest.add(w);
    }
    MotoTripPlans.Waypoint next = rest.get(0);
    if (Geo.distance(bestLat, bestLon, next.lat, next.lon) > JOIN_SKIP_M)
      rest.add(0, new MotoTripPlans.Waypoint(VIA_TITLE, bestLat, bestLon, true, StopType.STOP));
    return new Join(bestLat, bestLon, me[0], rest);
  }

  // The nearest point on the line, on a local flat projection: {distance, lat, lon, distance along the line}.
  @NonNull
  private static double[] project(@NonNull double[] line, @NonNull double[] cum, double lat, double lon)
  {
    double kx = Math.cos(Math.toRadians(lat));
    double[] best = {Double.MAX_VALUE, line[0], line[1], 0};
    for (int i = 1; i < cum.length; i++)
    {
      double ay = line[2 * i - 2];
      double ax = line[2 * i - 1] * kx;
      double dy = line[2 * i] - ay;
      double dx = line[2 * i + 1] * kx - ax;
      double len2 = dx * dx + dy * dy;
      double t = len2 == 0 ? 0 : Math.max(0, Math.min(1, ((lon * kx - ax) * dx + (lat - ay) * dy) / len2));
      double pLat = ay + t * dy;
      double pLon = (ax + t * dx) / kx;
      double d = Geo.distance(lat, lon, pLat, pLon);
      if (d < best[0])
        best = new double[] {d, pLat, pLon, cum[i - 1] + t * (cum[i] - cum[i - 1])};
    }
    return best;
  }
}

package id.moto.nav.moto;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import java.util.Locale;

/// A rough detour to a place off the remaining route, without routing: the distance to the closest point of the route
/// ahead, driven there and back on roads ~30% longer than the straight line, at the route's own average speed.
/// Good enough to sort stop candidates; the real route is built once the rider picks one.
final class MotoDetour
{
  static final double kOnRouteM = 150;
  private static final double kRoadFactor = 1.3;
  // Slowing down, turning in and getting back up to speed.
  private static final int kBaseMin = 1;

  final double offM;
  final int minutes;
  /// Where the detour leaves the route.
  final double joinLat;
  final double joinLon;

  private MotoDetour(double offM, int minutes, double joinLat, double joinLon)
  {
    this.offM = offM;
    this.minutes = minutes;
    this.joinLat = joinLat;
    this.joinLon = joinLon;
  }

  /// @param line route as [lat0, lon0, lat1, lon1, ...]
  /// @param done part of the route already driven, 0..1
  /// @param mps average speed on the rest of the route
  @Nullable
  static MotoDetour estimate(@NonNull double[] line, double done, double lat, double lon, double mps)
  {
    int n = line.length / 2;
    if (n < 2)
      return null;
    double kx = 111_320 * Math.cos(Math.toRadians(lat));
    double ky = 110_540;
    double total = 0;
    for (int i = 1; i < n; i++)
      total += dist(line, i - 1, i, kx, ky);
    double skip = total * Math.max(0, Math.min(1, done));

    double best = Double.MAX_VALUE;
    double bestLat = line[0];
    double bestLon = line[1];
    double along = 0;
    for (int i = 1; i < n; i++)
    {
      double len = dist(line, i - 1, i, kx, ky);
      double end = along + len;
      if (end < skip)
      {
        along = end;
        continue;
      }
      // Segment from the point reached so far, in metres around the place.
      double t0 = len > 0 && skip > along ? (skip - along) / len : 0;
      double ax = (line[2 * i - 1] - lon) * kx;
      double ay = (line[2 * i - 2] - lat) * ky;
      double bx = (line[2 * i + 1] - lon) * kx;
      double by = (line[2 * i] - lat) * ky;
      double dx = bx - ax;
      double dy = by - ay;
      double l2 = dx * dx + dy * dy;
      double t = l2 == 0 ? 0 : -(ax * dx + ay * dy) / l2;
      t = Math.max(t0, Math.min(1, t));
      double px = ax + dx * t;
      double py = ay + dy * t;
      double d = Math.hypot(px, py);
      if (d < best)
      {
        best = d;
        bestLat = lat + py / ky;
        bestLon = lon + px / kx;
      }
      along = end;
    }
    double speed = Math.max(5, Math.min(25, mps));
    int minutes = kBaseMin + (int) Math.round(2 * kRoadFactor * best / speed / 60);
    return new MotoDetour(best, minutes, bestLat, bestLon);
  }

  /// Average speed over the part of the route still ahead.
  static double speed(@NonNull double[] line, double done, int remainingSeconds)
  {
    if (remainingSeconds <= 0)
      return 0;
    double total = 0;
    for (int i = 1; i < line.length / 2; i++)
    {
      double kx = 111_320 * Math.cos(Math.toRadians(line[2 * i]));
      total += dist(line, i - 1, i, kx, 110_540);
    }
    return total * (1 - Math.max(0, Math.min(1, done))) / remainingSeconds;
  }

  private static double dist(double[] line, int a, int b, double kx, double ky)
  {
    return Math.hypot((line[2 * b + 1] - line[2 * a + 1]) * kx, (line[2 * b] - line[2 * a]) * ky);
  }

  boolean onRoute()
  {
    return offM < kOnRouteM;
  }

  /// "on route" or "1.3 km off".
  @NonNull
  String offLabel()
  {
    if (onRoute())
      return MotoI18n.t("on route");
    if (offM < 1000)
      return Math.round(offM / 10) * 10 + " m off";
    return String.format(Locale.US, "%.1f km off", offM / 1000);
  }
}

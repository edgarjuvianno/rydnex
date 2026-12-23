package id.moto.link.protocol;

import java.util.ArrayDeque;

// Line helpers on flat [lat0, lon0, lat1, lon1, ...] arrays, shared by saved trips and GPX import.
public final class Geo
{
  public static final double EARTH_RADIUS_M = 6_371_008.8;

  private Geo() {}

  public static double distance(double lat1, double lon1, double lat2, double lon2)
  {
    double p1 = Math.toRadians(lat1);
    double p2 = Math.toRadians(lat2);
    double dp = p2 - p1;
    double dl = Math.toRadians(lon2 - lon1);
    double h = Math.sin(dp / 2) * Math.sin(dp / 2) + Math.cos(p1) * Math.cos(p2) * Math.sin(dl / 2) * Math.sin(dl / 2);
    return 2 * EARTH_RADIUS_M * Math.asin(Math.min(1, Math.sqrt(h)));
  }

  public static double lengthMeters(double[] latLons)
  {
    double total = 0;
    for (int i = 2; i + 1 < latLons.length; i += 2)
      total += distance(latLons[i - 2], latLons[i - 1], latLons[i], latLons[i + 1]);
    return total;
  }

  // Douglas-Peucker on a local flat projection, which is exact enough within one ride.
  public static double[] simplify(double[] latLons, double toleranceM)
  {
    int n = latLons.length / 2;
    if (n < 3)
      return latLons.clone();
    double metersPerDegLat = Math.toRadians(EARTH_RADIUS_M);
    double metersPerDegLon = metersPerDegLat * Math.cos(Math.toRadians(latLons[0]));
    double[] x = new double[n];
    double[] y = new double[n];
    for (int i = 0; i < n; i++)
    {
      x[i] = latLons[2 * i + 1] * metersPerDegLon;
      y[i] = latLons[2 * i] * metersPerDegLat;
    }
    boolean[] keep = new boolean[n];
    keep[0] = true;
    keep[n - 1] = true;
    ArrayDeque<int[]> ranges = new ArrayDeque<>();
    ranges.push(new int[] {0, n - 1});
    while (!ranges.isEmpty())
    {
      int[] r = ranges.pop();
      int farthest = -1;
      double maxDist = toleranceM;
      for (int i = r[0] + 1; i < r[1]; i++)
      {
        double d = segmentDistance(x[i], y[i], x[r[0]], y[r[0]], x[r[1]], y[r[1]]);
        if (d > maxDist)
        {
          maxDist = d;
          farthest = i;
        }
      }
      if (farthest < 0)
        continue;
      keep[farthest] = true;
      ranges.push(new int[] {r[0], farthest});
      ranges.push(new int[] {farthest, r[1]});
    }
    int kept = 0;
    for (boolean k : keep)
      if (k)
        kept++;
    double[] out = new double[kept * 2];
    for (int i = 0, j = 0; i < n; i++)
      if (keep[i])
      {
        out[j++] = latLons[2 * i];
        out[j++] = latLons[2 * i + 1];
      }
    return out;
  }

  private static double segmentDistance(double px, double py, double ax, double ay, double bx, double by)
  {
    double dx = bx - ax;
    double dy = by - ay;
    double len2 = dx * dx + dy * dy;
    double t = len2 == 0 ? 0 : Math.max(0, Math.min(1, ((px - ax) * dx + (py - ay) * dy) / len2));
    return Math.hypot(px - (ax + t * dx), py - (ay + t * dy));
  }
}

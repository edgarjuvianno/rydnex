package id.moto.link.protocol;

// Encoded polyline (the Google format, 1e-5 degrees, ~1 m): a few ASCII bytes per point instead of two JSON numbers.
public final class Polyline
{
  private static final double SCALE = 1e5;

  private Polyline() {}

  public static String encode(double[] latLons)
  {
    StringBuilder sb = new StringBuilder(latLons.length * 3);
    long prevLat = 0;
    long prevLon = 0;
    for (int i = 0; i + 1 < latLons.length; i += 2)
    {
      long lat = Math.round(latLons[i] * SCALE);
      long lon = Math.round(latLons[i + 1] * SCALE);
      put(sb, lat - prevLat);
      put(sb, lon - prevLon);
      prevLat = lat;
      prevLon = lon;
    }
    return sb.toString();
  }

  public static double[] decode(String s) throws ProtocolException
  {
    double[] out = new double[16];
    int n = 0;
    long lat = 0;
    long lon = 0;
    int[] pos = {0};
    while (pos[0] < s.length())
    {
      lat += next(s, pos);
      lon += next(s, pos);
      if (n + 2 > out.length)
        out = java.util.Arrays.copyOf(out, out.length * 2);
      out[n++] = lat / SCALE;
      out[n++] = lon / SCALE;
    }
    return java.util.Arrays.copyOf(out, n);
  }

  private static void put(StringBuilder sb, long v)
  {
    long u = v < 0 ? ~(v << 1) : v << 1;
    while (u >= 0x20)
    {
      sb.append((char) ((0x20 | (u & 0x1f)) + 63));
      u >>= 5;
    }
    sb.append((char) (u + 63));
  }

  private static long next(String s, int[] pos) throws ProtocolException
  {
    long result = 0;
    int shift = 0;
    while (true)
    {
      if (pos[0] >= s.length() || shift > 60)
        throw new ProtocolException("bad polyline");
      int b = s.charAt(pos[0]++) - 63;
      if (b < 0 || b > 63)
        throw new ProtocolException("bad polyline");
      result |= (long) (b & 0x1f) << shift;
      shift += 5;
      if (b < 0x20)
        break;
    }
    return (result & 1) != 0 ? ~(result >> 1) : result >> 1;
  }
}

package id.moto.nav.engine.routing;

import androidx.annotation.NonNull;
import java.util.ArrayList;
import java.util.List;

/// Google polyline decode for Valhalla/OSRM route geometry (precision 6).
public final class PolylineCodec
{
  private PolylineCodec() {}

  @NonNull
  public static List<ValhallaOfflineRouter.LatLon> decode(@NonNull String encoded)
  {
    return decode(encoded, 6);
  }

  @NonNull
  public static List<ValhallaOfflineRouter.LatLon> decode(@NonNull String encoded, int precision)
  {
    List<ValhallaOfflineRouter.LatLon> out = new ArrayList<>();
    int idx = 0;
    int lat = 0;
    int lon = 0;
    double scale = Math.pow(10.0, precision);
    while (idx < encoded.length())
    {
      int[] r = decodeDelta(encoded, idx);
      lat += r[0];
      idx = r[1];
      r = decodeDelta(encoded, idx);
      lon += r[0];
      idx = r[1];
      out.add(new ValhallaOfflineRouter.LatLon(lat / scale, lon / scale));
    }
    return out;
  }

  private static int[] decodeDelta(@NonNull String s, int idx)
  {
    int result = 0;
    int shift = 0;
    int b;
    do
    {
      b = s.charAt(idx++) - 63;
      result |= (b & 0x1f) << shift;
      shift += 5;
    }
    while (b >= 0x20);
    int delta = (result & 1) != 0 ? ~(result >> 1) : (result >> 1);
    return new int[]{delta, idx};
  }
}

package id.moto.nav.engine.navigation;

import androidx.annotation.Nullable;
import org.json.JSONObject;

/// Extracts the posted speed limit of the current road segment from the per-segment annotation JSON that
/// Ferrostar derives from Valhalla's OSRM `leg.annotation.maxspeed` array.
public final class SpeedLimitLookup
{
  public static final int UNKNOWN = -1;
  public static final int UNLIMITED = 0;

  private SpeedLimitLookup() {}

  /// @return km/h, {@link #UNLIMITED} for "none" (e.g. unlimited autobahn) or {@link #UNKNOWN}.
  public static int fromAnnotation(@Nullable String annotationJson)
  {
    if (annotationJson == null || annotationJson.isEmpty())
      return UNKNOWN;
    try
    {
      JSONObject root = new JSONObject(annotationJson);
      JSONObject max = root.optJSONObject("maxspeed");
      if (max == null)
        return UNKNOWN;
      if (max.optBoolean("none", false))
        return UNLIMITED;
      if (max.optBoolean("unknown", false) || !max.has("speed"))
        return UNKNOWN;
      double speed = max.optDouble("speed", -1);
      if (speed <= 0)
        return UNKNOWN;
      String unit = max.optString("unit", "km/h");
      return (int) Math.round(unit.startsWith("mph") ? speed * 1.609344 : speed);
    }
    catch (Exception e)
    {
      return UNKNOWN;
    }
  }
}

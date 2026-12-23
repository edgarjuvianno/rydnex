package id.moto.link.protocol;

import java.util.Locale;

/// What a trip stop is for. Stored and sent by code; unknown codes read as STOP so newer types don't break old apps.
public enum StopType
{
  STOP("stop"),
  FUEL("fuel"),
  FOOD("food"),
  COFFEE("coffee"),
  STAY("stay"),
  SIGHT("sight"),
  PARKING("parking"),
  REPAIR("repair"),
  TOILET("toilet");

  public final String code;

  StopType(String code)
  {
    this.code = code;
  }

  public static StopType fromCode(String code)
  {
    for (StopType t : values())
      if (t.code.equals(code))
        return t;
    return STOP;
  }

  /// From a GPX <sym> or <type>: Garmin symbol names and the plain words other planners write.
  public static StopType fromGpx(String value)
  {
    if (value == null)
      return STOP;
    String v = value.toLowerCase(Locale.ROOT);
    if (has(v, "gas", "fuel", "petrol", "spbu"))
      return FUEL;
    if (has(v, "coffee", "cafe", "café"))
      return COFFEE;
    if (has(v, "restaurant", "food", "dining", "pizza", "meal", "lunch", "dinner", "breakfast"))
      return FOOD;
    if (has(v, "lodging", "hotel", "motel", "camp", "hostel", "accommodation", "sleep", "overnight"))
      return STAY;
    if (has(v, "scenic", "viewpoint", "view", "photo", "attraction", "summit", "museum", "landmark"))
      return SIGHT;
    if (has(v, "parking"))
      return PARKING;
    if (has(v, "repair", "workshop", "mechanic", "service"))
      return REPAIR;
    if (has(v, "restroom", "toilet") || v.trim().equals("wc"))
      return TOILET;
    return STOP;
  }

  private static boolean has(String v, String... words)
  {
    for (String w : words)
      if (v.contains(w))
        return true;
    return false;
  }
}

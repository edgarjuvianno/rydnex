package id.moto.nav.moto;

import androidx.annotation.DrawableRes;
import androidx.annotation.NonNull;
import id.moto.nav.R;
import id.moto.link.protocol.StopType;
import id.moto.nav.engine.search.PoiResult;
import id.moto.nav.engine.search.SpatialRTreeQuery;

/// How a stop type looks on the map: the map's own POI icon, so pins match the map style.
public final class MotoStopTypes
{
  // A stop picked on the map or in search sits on its feature; a GPX stop may be placed a little off it.
  static final double NEAR_M = 50;

  private MotoStopTypes() {}

  /// The type of the nearest map feature that has one, answered by {@code poi_rtree}.
  @NonNull
  public static StopType near(double lat, double lon)
  {
    PoiResult nearest = SpatialRTreeQuery.nearestAt(lat, lon, NEAR_M);
    if (nearest == null)
      return StopType.STOP;
    return switch (nearest.category)
    {
      case "Fuel" -> StopType.FUEL;
      case "Food" -> StopType.FOOD;
      case "Parking" -> StopType.PARKING;
      case "Repair" -> StopType.REPAIR;
      case "Toilet" -> StopType.TOILET;
      case "Tourism" -> StopType.SIGHT;
      default -> StopType.STOP;
    };
  }

  /// From one feature's classifier types, like "amenity-fuel building".
  @NonNull
  static StopType fromMapTypes(@NonNull String types)
  {
    for (String t : types.split(" "))
    {
      StopType type = fromMapType(t);
      if (type != StopType.STOP)
        return type;
    }
    return StopType.STOP;
  }

  @NonNull
  private static StopType fromMapType(@NonNull String t)
  {
    return switch (t)
    {
      case "amenity-fuel" -> StopType.FUEL;
      case "amenity-restaurant", "amenity-fast_food", "amenity-food_court", "amenity-bbq" -> StopType.FOOD;
      case "amenity-cafe", "shop-coffee" -> StopType.COFFEE;
      case "tourism-hotel", "tourism-motel", "tourism-guest_house", "tourism-hostel", "tourism-camp_site",
          "tourism-chalet", "tourism-apartment", "tourism-alpine_hut" ->
        StopType.STAY;
      case "tourism-viewpoint", "tourism-attraction", "tourism-museum", "tourism-theme_park", "natural-peak",
          "natural-volcano", "waterway-waterfall" ->
        StopType.SIGHT;
      case "amenity-motorcycle_parking", "amenity-parking" -> StopType.PARKING;
      case "shop-motorcycle_repair", "shop-car_repair", "shop-motorcycle", "shop-tyres" -> StopType.REPAIR;
      case "amenity-toilets" -> StopType.TOILET;
      default -> t.startsWith("amenity-parking-") ? StopType.PARKING : StopType.STOP;
    };
  }

  /// List icon, converted from the map symbol; 0 for a plain stop, which keeps its dot or number.
  @DrawableRes
  static int icon(@NonNull StopType type)
  {
    return switch (type)
    {
      case STOP -> 0;
      case FUEL -> R.drawable.ic_moto_stop_fuel;
      case FOOD -> R.drawable.ic_moto_stop_food;
      case COFFEE -> R.drawable.ic_moto_stop_coffee;
      case STAY -> R.drawable.ic_moto_stop_stay;
      case SIGHT -> R.drawable.ic_moto_stop_sight;
      case PARKING -> R.drawable.ic_moto_stop_parking;
      case REPAIR -> R.drawable.ic_moto_stop_repair;
      case TOILET -> R.drawable.ic_moto_stop_toilet;
    };
  }

  /// Route mark symbol: empty keeps the numbered pin, a dot marks a via point.
  @NonNull
  static String symbol(@NonNull StopType type, boolean via)
  {
    if (via)
      return "via-dot";
    return switch (type)
    {
      case STOP -> "";
      // Search result pins where the map has one, else the round POI icon.
      case FUEL -> "search-result-fuel";
      case FOOD -> "search-result-restaurant";
      case COFFEE -> "search-result-cafe";
      case STAY -> "search-result-hotel";
      case SIGHT -> "search-result-viewpoint";
      case PARKING -> "motorcycle-parking-m";
      case REPAIR -> "motorcycle_repair-m";
      case TOILET -> "toilets-m";
    };
  }

  @NonNull
  static StopType fromSymbol(@NonNull String symbol)
  {
    for (StopType t : StopType.values())
      if (!symbol.isEmpty() && symbol.equals(symbol(t, false)))
        return t;
    return StopType.STOP;
  }
}

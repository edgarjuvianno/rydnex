package id.moto.nav.engine.routing;

import androidx.annotation.NonNull;

/// Costing presets: motorcycle (blueprint T2.2, all no-toll) and the car-flavor Valhalla "auto" profiles.
public enum MotoCostingProfile
{
  FASTEST(0.8, 0.0),
  TOURING(0.2, 0.0),
  ADVENTURE(0.3, 0.6),
  CAR_TOLL(1.0, 0.0),
  CAR_NO_TOLL(0.7, 0.0),
  CAR_SCENIC(0.3, 0.0);

  public final double useHighways;
  public final double useTrails;

  MotoCostingProfile(double useHighways, double useTrails)
  {
    this.useHighways = useHighways;
    this.useTrails = useTrails;
  }

  public boolean isCar()
  {
    return this == CAR_TOLL || this == CAR_NO_TOLL || this == CAR_SCENIC;
  }

  /// Valhalla costing model: "auto" for the car profiles, "motorcycle" otherwise.
  @NonNull
  public String costingName()
  {
    return isCar() ? "auto" : "motorcycle";
  }

  /// Value for Valhalla costing_options.<costingName()>.
  @NonNull
  public String toCostingOptionsJson()
  {
    switch (this)
    {
    case CAR_TOLL:
      return "{\"use_tolls\":1.0,\"use_highways\":1.0,\"toll_booth_cost\":0,\"toll_booth_penalty\":0,"
          + "\"alley_factor\":2.0,\"use_living_streets\":0.1,\"use_tracks\":0.0}";
    case CAR_NO_TOLL:
      return "{\"use_tolls\":0.0,\"use_highways\":0.7,\"alley_factor\":2.0,\"use_living_streets\":0.1,\"use_tracks\":0.0}";
    case CAR_SCENIC:
      return "{\"use_tolls\":0.0,\"use_highways\":0.3,\"alley_factor\":3.0,\"use_living_streets\":0.05,\"use_tracks\":0.0}";
    default:
      return "{\"use_tolls\":0.0,\"use_highways\":" + useHighways + ",\"use_trails\":" + useTrails + "}";
    }
  }
}

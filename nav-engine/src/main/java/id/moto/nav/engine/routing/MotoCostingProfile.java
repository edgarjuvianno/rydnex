package id.moto.nav.engine.routing;

import androidx.annotation.NonNull;

/// Motorcycle costing presets (blueprint T2.2). All are no-toll by construction.
public enum MotoCostingProfile
{
  FASTEST(0.8, 0.0),
  TOURING(0.2, 0.0),
  ADVENTURE(0.3, 0.6);

  public final double useHighways;
  public final double useTrails;

  MotoCostingProfile(double useHighways, double useTrails)
  {
    this.useHighways = useHighways;
    this.useTrails = useTrails;
  }

  /// Value for Valhalla costing_options.motorcycle.
  @NonNull
  public String toCostingOptionsJson()
  {
    return "{\"use_tolls\":0.0,\"use_highways\":" + useHighways + ",\"use_trails\":" + useTrails + "}";
  }
}

package id.moto.nav.engine.navigation;

import androidx.annotation.NonNull;
import id.moto.nav.engine.routing.RouteOption;
import java.nio.charset.StandardCharsets;
import java.util.List;

/// Bridges Valhalla's OSRM response to Ferrostar: Ferrostar's native OSRM parser (polyline6, banner +
/// voice instructions, annotations) turns the full response into routes; no custom step/snapping logic here.
public final class ValhallaRouteAdapter
{
  private ValhallaRouteAdapter() {}

  /// Full Valhalla response bytes backing this option (all alternates + waypoints), or null.
  public static byte[] responseBytes(@NonNull RouteOption option)
  {
    return option.responseJson == null ? null : option.responseJson.getBytes(StandardCharsets.UTF_8);
  }

  /// Creates a Ferrostar engine for alternate {@code index} of the response behind {@code options}.
  @NonNull
  public static FerrostarEngine createEngine(@NonNull List<RouteOption> options, int index, double maxDeviationM)
  {
    byte[] bytes = responseBytes(options.get(0));
    if (bytes == null)
      throw new IllegalArgumentException("RouteOption has no Valhalla OSRM response attached");
    return FerrostarEngine.create(bytes, index, maxDeviationM);
  }
}

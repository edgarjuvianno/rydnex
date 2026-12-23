package id.moto.nav.moto;

import android.content.Context;
import androidx.annotation.NonNull;
import java.util.Locale;

/// Metric distance with the HUD's "250 m" / "1.4 km" formatting.
final class MotoDistance
{
  final double meters;

  MotoDistance(double meters)
  {
    this.meters = Math.max(0, meters);
  }

  @NonNull
  String toString(@NonNull Context context)
  {
    return toString();
  }

  @NonNull
  @Override
  public String toString()
  {
    if (meters >= 10_000)
      return String.format(Locale.US, "%d km", Math.round(meters / 1000.0));
    if (meters >= 1000)
      return String.format(Locale.US, "%.1f km", meters / 1000.0);
    return String.format(Locale.US, "%d m", (int) (Math.round(meters / 10.0) * 10));
  }
}

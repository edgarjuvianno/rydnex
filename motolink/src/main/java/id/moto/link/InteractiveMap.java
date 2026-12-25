package id.moto.link;

import android.app.Activity;
import android.content.Intent;
import androidx.annotation.Nullable;

/// Launches the fullscreen 2D Light MapLibre viewer ({@link InteractiveMapActivity}) without Binder IPC overflow.
final class InteractiveMap
{
  private static final int VIA = 0xFF2F6BEB;
  private static final int DEFAULT_START = 0xFF16A34A;
  private static @Nullable double[] sPendingLine;

  private InteractiveMap() {}

  @Nullable
  static double[] consumePendingLine()
  {
    double[] out = sPendingLine;
    sPendingLine = null;
    return out;
  }

  static void show(Activity activity, String title, double lat, double lon, double zoom,
                   @Nullable double[] line, int pinColor, boolean dark)
  {
    int endColor = pinColor != 0 ? pinColor : VIA;
    launch(activity, InteractiveMapActivity.MODE_PIN, title, "", lat, lon, zoom, line, DEFAULT_START, endColor);
  }

  static void show(Activity activity, String title, double lat, double lon, double zoom,
                   @Nullable double[] line, int startColor, int endColor, boolean dark)
  {
    launch(activity, InteractiveMapActivity.MODE_PIN, title, "", lat, lon, zoom, line,
           startColor != 0 ? startColor : DEFAULT_START, endColor != 0 ? endColor : VIA);
  }

  static void showBike(Activity activity, String title, String subtitle, double lat, double lon, int pinColor)
  {
    launch(activity, InteractiveMapActivity.MODE_BIKE, title, subtitle, lat, lon, 16, null, DEFAULT_START,
           pinColor != 0 ? pinColor : VIA);
  }

  static void showRide(Activity activity, String title, String statsSubtitle, double[] line, int endColor)
  {
    launch(activity, InteractiveMapActivity.MODE_RIDE, title, statsSubtitle, 0, 0, 15, line, DEFAULT_START,
           endColor != 0 ? endColor : VIA);
  }

  private static void launch(Activity activity, int mode, String title, String subtitle,
                             double lat, double lon, double zoom, @Nullable double[] line,
                             int startColor, int endColor)
  {
    sPendingLine = downsample(line);
    Intent i = new Intent(activity, InteractiveMapActivity.class)
                   .putExtra(InteractiveMapActivity.EXTRA_MODE, mode)
                   .putExtra(InteractiveMapActivity.EXTRA_TITLE, title)
                   .putExtra(InteractiveMapActivity.EXTRA_SUBTITLE, subtitle)
                   .putExtra(InteractiveMapActivity.EXTRA_LAT, lat)
                   .putExtra(InteractiveMapActivity.EXTRA_LON, lon)
                   .putExtra(InteractiveMapActivity.EXTRA_ZOOM, zoom < 0 ? 15 : zoom)
                   .putExtra(InteractiveMapActivity.EXTRA_START_COLOR, startColor)
                   .putExtra(InteractiveMapActivity.EXTRA_END_COLOR, endColor);
    activity.startActivity(i);
  }

  @Nullable
  private static double[] downsample(@Nullable double[] line)
  {
    if (line == null || line.length <= 4000)
      return line;
    int pts = line.length / 2;
    int stride = Math.max(1, pts / 2000);
    int outPts = (pts + stride - 1) / stride;
    double[] out = new double[outPts * 2 + 2];
    int k = 0;
    for (int i = 0; i < pts; i += stride)
    {
      out[k++] = line[2 * i];
      out[k++] = line[2 * i + 1];
    }
    out[k++] = line[line.length - 2];
    out[k++] = line[line.length - 1];
    double[] trimmed = new double[k];
    System.arraycopy(out, 0, trimmed, 0, k);
    return trimmed;
  }
}

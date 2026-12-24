package id.moto.nav.moto;

import android.content.Context;
import android.content.res.Configuration;
import androidx.annotation.NonNull;

/// Proportional cockpit scaling relative to the 823x387dp reference head-unit display (1.00f on Asus).
/// Both dp and sp share the exact same scale factor, and sp normalizes OS fontScale >= 1f so text and
/// layout bounds never diverge.
public final class MotoUiScale
{
  private static final float REF_W_DP = 823f;
  private static final float REF_H_DP = 387f;
  private static final float MIN_SCALE = 0.80f;
  private static final float MAX_SCALE = 1.35f;

  private MotoUiScale() {}

  public static float scale(@NonNull Context context)
  {
    Configuration cfg = context.getResources().getConfiguration();
    float wDp = cfg.screenWidthDp > 0 ? cfg.screenWidthDp : REF_W_DP;
    float hDp = cfg.screenHeightDp > 0 ? cfg.screenHeightDp : REF_H_DP;
    float raw = Math.min(wDp / REF_W_DP, hDp / REF_H_DP);
    return Math.max(MIN_SCALE, Math.min(MAX_SCALE, raw));
  }

  public static float textScale(@NonNull Context context)
  {
    return scale(context);
  }

  public static int dp(@NonNull Context context, float v)
  {
    return Math.round(v * context.getResources().getDisplayMetrics().density * scale(context));
  }

  public static float sp(@NonNull Context context, float v)
  {
    Configuration cfg = context.getResources().getConfiguration();
    float fontScale = cfg.fontScale;
    if (!(fontScale > 0f))
      fontScale = 1f;
    return v * scale(context) / fontScale;
  }

  /// Autosize floor: the effective sp value for {@code v} sp (10sp by default at call sites),
  /// so autosize never drops below a legible 10sp effective size.
  public static float minSp(@NonNull Context context, float v)
  {
    return sp(context, v);
  }
}

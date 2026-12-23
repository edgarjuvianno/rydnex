package id.moto.nav.moto;

import android.content.Context;
import android.content.res.Configuration;
import android.util.DisplayMetrics;
import androidx.annotation.NonNull;

/// Responsive cockpit scaling relative to the 823x387dp reference display.
/// Layout geometry (dp) stays conservative so panels never overflow, while typography (sp)
/// scales dynamically on high-resolution displays (e.g. ~1.17x on 2340x1080).
public final class MotoUiScale
{
  private static final float REF_W_DP = 823f;
  private static final float REF_H_DP = 387f;
  private static final float MIN_SCALE = 0.95f;
  private static final float MAX_SCALE = 1.45f;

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
    Configuration cfg = context.getResources().getConfiguration();
    DisplayMetrics dm = context.getResources().getDisplayMetrics();
    float wDp = cfg.screenWidthDp > 0 ? cfg.screenWidthDp : REF_W_DP;
    float minSidePx = Math.min(dm.widthPixels, dm.heightPixels);
    return Math.max(scale(context), Math.min(1.30f, Math.max(wDp / 770f, minSidePx / 920f)));
  }

  public static int dp(@NonNull Context context, float v)
  {
    return Math.round(v * context.getResources().getDisplayMetrics().density * scale(context));
  }

  public static float sp(@NonNull Context context, float v)
  {
    return v * textScale(context);
  }
}

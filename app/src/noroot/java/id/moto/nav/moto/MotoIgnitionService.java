package id.moto.nav.moto;

import android.content.Context;
import androidx.annotation.NonNull;

/// Non-Service no-op stub for the noroot flavor (zero AlarmManager, zero shell).
public final class MotoIgnitionService
{
  static final int AUTO_OFF_STEP_HOURS = 12;
  static final int AUTO_OFF_MAX_HOURS = 96;

  private MotoIgnitionService() {}

  public static boolean isEnabled(@NonNull Context context)
  {
    return false;
  }

  public static void setEnabled(@NonNull Context context, boolean enabled) {}

  public static boolean isAutoOffEnabled(@NonNull Context context)
  {
    return false;
  }

  public static int autoOffHours(@NonNull Context context)
  {
    return 48;
  }

  public static void setAutoOffHours(@NonNull Context context, int hours) {}

  public static void setAutoOffEnabled(@NonNull Context context, boolean enabled) {}

  public static void start(@NonNull Context context) {}

  public static void startFromBoot(@NonNull Context context) {}
}

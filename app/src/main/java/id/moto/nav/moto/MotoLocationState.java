package id.moto.nav.moto;

import androidx.annotation.Nullable;
import java.util.function.IntConsumer;

/// Map follow mode (replaces core LocationState). The rider puck is always shown; FOLLOW keeps the camera on it.
public final class MotoLocationState
{
  public static final int PENDING_POSITION = 0;
  public static final int NOT_FOLLOW_NO_POSITION = 1;
  public static final int NOT_FOLLOW = 2;
  public static final int FOLLOW = 3;
  public static final int FOLLOW_AND_ROTATE = 4;

  private static volatile int sMode = PENDING_POSITION;
  @Nullable private static volatile Runnable sSwitcher;
  @Nullable private static volatile IntConsumer sObserver;

  private MotoLocationState() {}

  public static int getMode()
  {
    return sMode;
  }

  public static void setMode(int mode)
  {
    if (sMode == mode)
      return;
    sMode = mode;
    IntConsumer obs = sObserver;
    if (obs != null)
      obs.accept(mode);
  }

  public static void setSwitcher(@Nullable Runnable r)
  {
    sSwitcher = r;
  }

  public static void setObserver(@Nullable IntConsumer obs)
  {
    sObserver = obs;
    if (obs != null)
      obs.accept(sMode);
  }

  public static void nativeSwitchToNextMode()
  {
    int m = sMode;
    int next = (m == FOLLOW) ? FOLLOW_AND_ROTATE : FOLLOW;
    setMode(next);
    Runnable r = sSwitcher;
    if (r != null)
      r.run();
  }
}

package id.moto.nav.moto;

import android.os.Handler;
import android.os.Looper;
import androidx.annotation.NonNull;

/// Zero-shell no-op stub for the noroot flavor.
public final class MotoRoot
{
  private static final Handler MAIN = new Handler(Looper.getMainLooper());

  public interface Callback
  {
    void onResult(boolean granted);
  }

  private MotoRoot() {}

  public static void bringMainToFront(@NonNull String pkg) {}

  public static void setHeadsUpEnabled(boolean hidePopups) {}

  @NonNull
  public static String runSync(@NonNull String command)
  {
    return "no root access";
  }

  public static void check(@NonNull Callback callback)
  {
    MAIN.post(() -> callback.onResult(false));
  }

  public static void recheck(@NonNull Callback callback)
  {
    MAIN.post(() -> callback.onResult(false));
  }

  public static void run(@NonNull String... commands) {}
}

package id.moto.nav.moto;

import android.content.Context;
import android.content.Intent;
import androidx.annotation.NonNull;

/// Zero-PackageInstaller no-op stub for the noroot flavor.
final class MotoApkInstaller
{
  private MotoApkInstaller() {}

  static void cleanup(@NonNull Context context) {}

  static boolean isBusy()
  {
    return false;
  }

  static void downloadAndInstall(@NonNull Context context, @NonNull MotoUpdater.Release release,
                                 @NonNull MotoUpdater.InstallCallback callback)
  {
  }

  static void onStatusReceive(@NonNull Context context, @NonNull Intent intent) {}
}

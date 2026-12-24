package id.moto.nav.moto;

import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;
import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

/// Starts MotoIgnitionService after device boot or in-place APK update when ignition watch is enabled.
public final class MotoBootReceiver extends BroadcastReceiver
{
  @Override
  public void onReceive(@NonNull Context context, @Nullable Intent intent)
  {
    if (intent == null)
      return;
    String action = intent.getAction();
    if (Intent.ACTION_BOOT_COMPLETED.equals(action) || Intent.ACTION_MY_PACKAGE_REPLACED.equals(action))
    {
      if (MotoIgnitionService.isEnabled(context))
        MotoIgnitionService.startFromBoot(context);
    }
  }
}

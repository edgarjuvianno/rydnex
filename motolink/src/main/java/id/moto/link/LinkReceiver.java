package id.moto.link;

import android.bluetooth.BluetoothDevice;
import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;

/// Restarts the link after boot or an update, on the reconnect alarm, and when Android brings up a Bluetooth link
/// to the head unit for any other reason.
public final class LinkReceiver extends BroadcastReceiver
{
  @Override
  @SuppressWarnings("deprecation")
  public void onReceive(Context context, Intent intent)
  {
    String action = intent.getAction();
    if (action == null)
      return;
    switch (action)
    {
    case Intent.ACTION_BOOT_COMPLETED:
    case Intent.ACTION_MY_PACKAGE_REPLACED: LinkService.start(context, "boot"); break;
    case LinkService.ACTION_RECONNECT: LinkService.start(context, "alarm"); break;
    case FindPhone.ACTION_FOUND: FindPhone.stop(true); break;
    case BluetoothDevice.ACTION_ACL_CONNECTED:
      BluetoothDevice device = intent.getParcelableExtra(BluetoothDevice.EXTRA_DEVICE);
      String address = device == null ? null : LinkState.get(context).find(device.getAddress());
      if (address != null)
        LinkService.start(context, "acl", address);
      break;
    default: break;
    }
  }
}

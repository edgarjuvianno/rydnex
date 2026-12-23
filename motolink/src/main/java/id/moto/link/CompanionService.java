package id.moto.link;

import android.companion.AssociationInfo;
import android.companion.CompanionDeviceService;
import android.companion.DevicePresenceEvent;
import android.os.Build;
import android.util.Log;
import androidx.annotation.RequiresApi;

/// Woken by CompanionDeviceManager when Moto Nav comes into range; all it does is start the link service.
/// The disappeared callbacks stay empty: a drop is noticed by the GATT link itself.
public final class CompanionService extends CompanionDeviceService
{
  private static final String TAG = "MotoLink";

  private void appeared(String how, String address)
  {
    Log.i(TAG, "RYDNEX appeared (" + how + ")");
    LinkService.start(this, "presence", address);
  }

  private String byAssociation(int id)
  {
    LinkState state = LinkState.get(this);
    String address = state.findByAssociation(id);
    if (address != null || Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU)
      return address;
    for (AssociationInfo a : getSystemService(android.companion.CompanionDeviceManager.class).getMyAssociations())
      if (a.getId() == id && a.getDeviceMacAddress() != null)
        return state.find(a.getDeviceMacAddress().toString());
    return null;
  }

  @Override
  @SuppressWarnings("deprecation")
  public void onDeviceAppeared(String address)
  {
    appeared("legacy", address);
  }

  @Override
  @SuppressWarnings("deprecation")
  public void onDeviceDisappeared(String address) {}

  @Override
  @SuppressWarnings("deprecation")
  public void onDeviceAppeared(AssociationInfo info)
  {
    appeared("association", byAssociation(info.getId()));
  }

  @Override
  @SuppressWarnings("deprecation")
  public void onDeviceDisappeared(AssociationInfo info) {}

  @Override
  @RequiresApi(Build.VERSION_CODES.BAKLAVA)
  public void onDevicePresenceEvent(DevicePresenceEvent event)
  {
    int e = event.getEvent();
    if (e == DevicePresenceEvent.EVENT_BLE_APPEARED || e == DevicePresenceEvent.EVENT_BT_CONNECTED)
      appeared("event " + e, byAssociation(event.getAssociationId()));
  }
}

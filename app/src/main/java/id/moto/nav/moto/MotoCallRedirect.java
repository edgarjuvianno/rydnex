package id.moto.nav.moto;

import android.net.Uri;
import android.telecom.CallRedirectionService;
import android.telecom.PhoneAccountHandle;
import android.util.Log;
import androidx.annotation.NonNull;
import androidx.annotation.RequiresApi;

@RequiresApi(29)
public final class MotoCallRedirect extends CallRedirectionService
{
  private static final String TAG = "MotoRedial";

  @Override
  public void onPlaceCall(@NonNull Uri handle, @NonNull PhoneAccountHandle initialPhoneAccount,
                          boolean allowInteractiveResponse)
  {
    String number = handle.getSchemeSpecificPart();
    if (number == null
        || !MotoIntercomRedial.normalize(number).equals(MotoIntercomRedial.normalize(MotoIntercomRedial.MAGIC_NUMBER))
        || !MotoIntercomRedial.isEnabled(this))
    {
      placeCallUnmodified();
      return;
    }
    cancelCall();
    Log.i(TAG, "Intercom redial intercepted, starting voice command");
    MotoIntercomRedial.dispatchVoiceCommand(this);
  }
}

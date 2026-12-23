package id.moto.nav.moto;

import android.content.Context;
import android.location.Location;
import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

/// Replacement for the Organic Maps LocationHelper facade over MotoGpsLocation.
final class MotoLocationHelper
{
  private final Context mContext;

  private MotoLocationHelper(Context c)
  {
    mContext = c.getApplicationContext();
  }

  @NonNull
  static MotoLocationHelper get(@NonNull Context c)
  {
    return new MotoLocationHelper(c);
  }

  @Nullable
  Location getSavedLocation()
  {
    return MotoGpsLocation.get(mContext);
  }

  @Nullable
  MotoMapObject getMyPosition()
  {
    Location l = getSavedLocation();
    return l == null ? null : MotoMapObject.createMapObject(MotoMapObject.MY_POSITION, "My position", "", l.getLatitude(), l.getLongitude());
  }
}

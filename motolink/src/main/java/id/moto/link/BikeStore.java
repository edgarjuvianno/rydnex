package id.moto.link;

import android.content.Context;
import android.content.SharedPreferences;
import id.moto.link.protocol.Rides;
import java.io.File;

/// Where the bike is parked, as last reported by RYDNEX, and the rider's note and photo for it. Phone only.
final class BikeStore
{
  private static final String PREFS = "bike";
  private static BikeStore sInstance;

  /// A position and when it arrived.
  static final class Pos
  {
    final double lat;
    final double lon;
    final int accuracyM;
    final long fixTime;
    final long receivedAt;
    final boolean parked;

    Pos(double lat, double lon, int accuracyM, long fixTime, long receivedAt, boolean parked)
    {
      this.lat = lat;
      this.lon = lon;
      this.accuracyM = accuracyM;
      this.fixTime = fixTime;
      this.receivedAt = receivedAt;
      this.parked = parked;
    }

    /// The last fix is old or coarse: probably parked indoors, so the pin is only where the signal was lost.
    boolean approximate()
    {
      return parked && (receivedAt - fixTime > 120_000 || accuracyM > 50);
    }
  }

  private final Context mContext;
  private final SharedPreferences mPrefs;

  private BikeStore(Context context)
  {
    mContext = context.getApplicationContext();
    mPrefs = mContext.getSharedPreferences(PREFS, Context.MODE_PRIVATE);
  }

  static synchronized BikeStore get(Context context)
  {
    if (sInstance == null)
      sInstance = new BikeStore(context);
    return sInstance;
  }

  /// A new parking (the bike was riding before) starts without the old note.
  void onPos(Rides.BikePos p)
  {
    boolean wasParked = mPrefs.getBoolean("parked", false);
    if (p.parked && !wasParked)
      clearNote();
    mPrefs.edit()
        .putBoolean("has", true)
        .putString("lat", Double.toString(p.lat))
        .putString("lon", Double.toString(p.lon))
        .putInt("acc", p.accuracyM)
        .putLong("fix", p.fixTime)
        .putLong("at", System.currentTimeMillis())
        .putBoolean("parked", p.parked)
        .remove(p.parked && !wasParked ? "addr" : "")
        .apply();
  }

  Pos pos()
  {
    if (!mPrefs.getBoolean("has", false))
      return null;
    return new Pos(Double.parseDouble(mPrefs.getString("lat", "0")), Double.parseDouble(mPrefs.getString("lon", "0")),
                   mPrefs.getInt("acc", -1), mPrefs.getLong("fix", 0), mPrefs.getLong("at", 0),
                   mPrefs.getBoolean("parked", false));
  }

  /// Switching the feature off forgets everything.
  void clearAll()
  {
    clearNote();
    mPrefs.edit().clear().apply();
  }

  String address()
  {
    return mPrefs.getString("addr", "");
  }

  void setAddress(String address)
  {
    mPrefs.edit().putString("addr", address).apply();
  }

  String note()
  {
    return mPrefs.getString("note", "");
  }

  long noteTime()
  {
    return mPrefs.getLong("note_at", 0);
  }

  File photo()
  {
    return new File(mContext.getFilesDir(), "bike/photo.jpg");
  }

  boolean hasPhoto()
  {
    return photo().isFile() && photo().length() > 0;
  }

  boolean hasNote()
  {
    return !note().isEmpty() || hasPhoto();
  }

  void saveNote(String text)
  {
    mPrefs.edit().putString("note", text).putLong("note_at", System.currentTimeMillis()).apply();
  }

  void clearNote()
  {
    mPrefs.edit().remove("note").remove("note_at").apply();
    photo().delete();
  }
}

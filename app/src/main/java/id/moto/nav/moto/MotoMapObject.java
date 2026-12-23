package id.moto.nav.moto;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

/// Plain map point (replaces Organic Maps MapObject): a tapped place, search result, saved place or the rider.
public class MotoMapObject
{
  public static final int POI = 0;
  public static final int API_POINT = 1;
  public static final int BOOKMARK = 2;
  public static final int MY_POSITION = 3;
  public static final int SEARCH = 4;

  private final int mType;
  private final String mTitle;
  private final String mSubtitle;
  private final double mLat;
  private final double mLon;

  public MotoMapObject(int type, @NonNull String title, @NonNull String subtitle, double lat, double lon)
  {
    mType = type;
    mTitle = title;
    mSubtitle = subtitle;
    mLat = lat;
    mLon = lon;
  }

  @NonNull
  public static MotoMapObject createMapObject(int type, @Nullable String title, @Nullable String subtitle,
                                              double lat, double lon)
  {
    return new MotoMapObject(type, title == null ? "" : title, subtitle == null ? "" : subtitle, lat, lon);
  }

  public int getMapObjectType() { return mType; }
  @NonNull public String getTitle() { return mTitle; }
  @NonNull public String getName() { return mTitle; }
  @NonNull public String getSubtitle() { return mSubtitle; }
  public double getLat() { return mLat; }
  public double getLon() { return mLon; }
  public boolean isMyPosition() { return mType == MY_POSITION; }
  public boolean isTrackRecording() { return false; }
  @NonNull public String getAddress() { return mSubtitle; }
}

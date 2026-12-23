package id.moto.nav.moto;

import androidx.annotation.NonNull;

/// A saved place shown as a map pin (MotoPlaces entry).
final class MotoBookmark extends MotoMapObject
{
  private final long mCategoryId;

  MotoBookmark(@NonNull String title, @NonNull String subtitle, double lat, double lon, long categoryId)
  {
    super(BOOKMARK, title, subtitle, lat, lon);
    mCategoryId = categoryId;
  }

  long getCategoryId() { return mCategoryId; }
}

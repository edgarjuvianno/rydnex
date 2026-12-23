package id.moto.nav.moto;

import androidx.annotation.NonNull;
import java.util.ArrayList;
import java.util.List;

/// Bookmarks live in MotoPlaces; while the Bookmarks screen is open, replaceCategoryPins mirrors them onto
/// MapSceneController's saved-places layer.
final class MotoBookmarkManager
{
  static final MotoBookmarkManager INSTANCE = new MotoBookmarkManager();

  interface BookmarksLoadingListener
  {
    void onBookmarksLoadingFinished();
  }

  private MotoBookmarkManager() {}

  void addLoadingListener(@NonNull BookmarksLoadingListener l) {}

  boolean isAsyncBookmarksLoadingInProgress()
  {
    return false;
  }

  @NonNull
  List<MotoBookmarkCategory> getCategories()
  {
    return new ArrayList<>();
  }

  long createCategory(@NonNull String name)
  {
    return 1L;
  }

  void replaceCategoryPins(long catId, @NonNull String[] names, @NonNull double[] lats, @NonNull double[] lons,
                           int selected)
  {
    MotoFramework.setSavedPins(names, lats, lons, selected);
  }
}

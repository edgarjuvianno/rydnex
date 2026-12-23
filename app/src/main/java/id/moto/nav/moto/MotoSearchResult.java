package id.moto.nav.moto;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import id.moto.nav.engine.search.PoiResult;

/// One search row (offline FTS5 / R-Tree hit, or an online-relayed place).
final class MotoSearchResult
{
  static final int TYPE_RESULT = 0;
  static final int TYPE_SUGGEST = 1;

  static final class Description
  {
    @NonNull String localizedFeatureType = "";
    @NonNull String region = "";
    @Nullable Distance distance;
  }

  static final class Distance
  {
    final double meters;

    Distance(double meters)
    {
      this.meters = meters;
    }

    boolean isValid()
    {
      return meters >= 0;
    }

    @NonNull
    String toString(@NonNull android.content.Context c)
    {
      return new MotoDistance(meters).toString();
    }
  }

  final int type = TYPE_RESULT;
  @NonNull final String name;
  final double lat;
  final double lon;
  @Nullable final Description description;
  final boolean online;

  MotoSearchResult(@NonNull PoiResult r)
  {
    name = r.name;
    lat = r.lat;
    lon = r.lon;
    online = r.online;
    Description d = new Description();
    d.localizedFeatureType = MotoI18n.t(r.category.isEmpty() ? "Place" : categoryLabel(r.category));
    d.region = r.extra;
    d.distance = r.distanceM >= 0 ? new Distance(r.distanceM) : null;
    description = d;
  }

  @NonNull
  private static String categoryLabel(@NonNull String c)
  {
    return c.substring(0, 1).toUpperCase(java.util.Locale.ROOT) + c.substring(1);
  }
}

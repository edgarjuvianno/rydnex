package id.moto.nav.moto;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import java.util.Arrays;
import java.util.List;

/// The Maps page shows the Indonesia map parts grouped by island.
enum MotoIslands
{
  JAWA("Jawa", "Jawa", "Banten", "DKI", "DI"),
  SUMATERA("Sumatera", "Sumatera", "Aceh", "Riau", "Kepulauan", "Jambi", "Bengkulu", "Lampung"),
  BALI_NT("Bali & Nusa Tenggara", "Bali", "Nusa"),
  SULAWESI("Sulawesi", "Sulawesi", "Gorontalo"),
  KALIMANTAN("Kalimantan", "Kalimantan"),
  MALUKU_PAPUA("Maluku & Papua", "Maluku", "Papua");

  static final String COUNTRY = "Indonesia";
  /// Required by the map engine, so they can't be removed.
  static final String[] WORLD = {"World", "WorldCoasts"};

  @NonNull
  final String title;
  private final List<String> mProvinces;

  MotoIslands(@NonNull String title, @NonNull String... provinces)
  {
    this.title = title;
    mProvinces = Arrays.asList(provinces);
  }

  /// The island of a part such as Indonesia_Jawa_Barat_1, by its first word after the country.
  @Nullable
  static MotoIslands of(@NonNull String partId)
  {
    String[] words = partId.split("_");
    if (words.length < 2 || !words[0].equals(COUNTRY))
      return null;
    for (MotoIslands island : values())
      if (island.mProvinces.contains(words[1]))
        return island;
    return null;
  }

  /// Indonesia_Jawa_Barat_1 -> Jawa Barat 1.
  @NonNull
  static String partName(@NonNull String partId)
  {
    return partId.startsWith(COUNTRY + "_") ? partId.substring(COUNTRY.length() + 1).replace('_', ' ') : partId;
  }
}

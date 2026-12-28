package id.moto.nav.engine.packs;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import java.util.ArrayList;
import java.util.Iterator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import org.json.JSONArray;
import org.json.JSONObject;

/// Parsed {@code latest.json} (or the bundled {@code regions_catalog.json} fallback): 9 Indonesian regions, each
/// with three assets - {@code <id>.pmtiles}, {@code <id>.valhalla.tar.zst}, {@code <id>.poi.db.zst} - and their
/// download size + SHA-256. Regions without published assets are listed with {@link Region#available} == false.
public final class PackManifest
{
  public static final String KIND_PMTILES = "pmtiles";
  public static final String KIND_VALHALLA = "valhalla";
  public static final String KIND_POI = "poi";

  public static final class Asset
  {
    @NonNull public final String kind;
    @NonNull public final String name;
    public final long size;
    @NonNull public final String sha256;
    public final long unpackedSize;

    Asset(@NonNull String kind, @NonNull String name, long size, @NonNull String sha256, long unpackedSize)
    {
      this.kind = kind;
      this.name = name;
      this.size = size;
      this.sha256 = sha256;
      this.unpackedSize = unpackedSize;
    }
  }

  public static final class Region
  {
    @NonNull public final String id;
    @NonNull public final String name;
    @NonNull public final List<String> provinces;
    /// Install order: pmtiles, poi, valhalla. Empty when the region is not published yet.
    @NonNull public final List<Asset> assets;

    Region(@NonNull String id, @NonNull String name, @NonNull List<String> provinces, @NonNull List<Asset> assets)
    {
      this.id = id;
      this.name = name;
      this.provinces = provinces;
      this.assets = assets;
    }

    public boolean available()
    {
      return assets.size() == 3;
    }

    public long totalDownloadBytes()
    {
      long t = 0;
      for (Asset a : assets)
        t += a.size;
      return t;
    }

    /// Disk needed on top of the download while installing (decompressed outputs).
    public long unpackedBytes()
    {
      long t = 0;
      for (Asset a : assets)
        t += a.unpackedSize;
      return t;
    }

    @Nullable
    public Asset asset(@NonNull String kind)
    {
      for (Asset a : assets)
        if (a.kind.equals(kind))
          return a;
      return null;
    }

    @NonNull
    public String provincesShort()
    {
      if (provinces.size() <= 2)
        return subtitle();
      return provinces.get(0) + ", " + provinces.get(1) + " +" + (provinces.size() - 2);
    }

    @NonNull
    public String subtitle()
    {
      StringBuilder sb = new StringBuilder();
      for (int i = 0; i < provinces.size(); i++)
        sb.append(i == 0 ? "" : ", ").append(provinces.get(i));
      return sb.toString();
    }
  }

  @NonNull public final String baseUrl;
  public final long version;
  @NonNull public final Map<String, Region> regions;

  private PackManifest(@NonNull String baseUrl, long version, @NonNull Map<String, Region> regions)
  {
    this.baseUrl = baseUrl;
    this.version = version;
    this.regions = regions;
  }

  @NonNull
  public String urlFor(@NonNull Asset a)
  {
    return baseUrl.endsWith("/") ? baseUrl + a.name : baseUrl + "/" + a.name;
  }

  /// Same regions/assets served from a different base URL (staging / loopback tests).
  @NonNull
  public static PackManifest reBase(@NonNull PackManifest m, @NonNull String baseUrl)
  {
    return new PackManifest(baseUrl, m.version, m.regions);
  }

  /// @param baseUrlFallback used when the JSON has no {@code base_url}
  @NonNull
  public static PackManifest parse(@NonNull String json, @NonNull String baseUrlFallback) throws Exception
  {
    JSONObject root = new JSONObject(json);
    Map<String, Region> out = new LinkedHashMap<>();
    JSONObject regions = root.getJSONObject("regions");
    Iterator<String> it = regions.keys();
    while (it.hasNext())
    {
      String id = it.next();
      JSONObject r = regions.getJSONObject(id);
      List<String> provinces = new ArrayList<>();
      JSONArray pa = r.optJSONArray("provinces");
      if (pa != null)
        for (int i = 0; i < pa.length(); i++)
          provinces.add(pa.getString(i));
      List<Asset> assets = new ArrayList<>();
      JSONObject files = r.optJSONObject("files");
      if (files != null)
      {
        for (String kind : new String[]{KIND_PMTILES, KIND_POI, KIND_VALHALLA})
        {
          JSONObject f = files.optJSONObject(kind);
          if (f == null)
            continue;
          assets.add(new Asset(kind, f.getString("name"), f.getLong("size"),
                               f.getString("sha256").toLowerCase(java.util.Locale.ROOT),
                               f.optLong("unpacked_size", 0)));
        }
      }
      out.put(id, new Region(id, r.optString("name", id), provinces, assets));
    }
    return new PackManifest(root.optString("base_url", baseUrlFallback), root.optLong("version", 0), out);
  }
}

package id.moto.nav.engine.search;

import android.util.Log;
import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import java.io.File;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.locks.ReentrantReadWriteLock;

/// Thread-safe multi-pack offline POI FTS5 search across all {@code *.poi.db} files in the maps directory.
/// Backed by native SQLite 3 (compiled with FTS5 + R*Tree) in {@code libvalhalla_jni.so}.
public final class SqlitePoiSearch
{
  private static final String TAG = "SqlitePoiSearch";
  private static final int DEFAULT_LIMIT = 30;

  private static boolean sLibLoaded;

  static
  {
    try
    {
      System.loadLibrary("valhalla_jni");
      sLibLoaded = true;
    }
    catch (UnsatisfiedLinkError e)
    {
      Log.w(TAG, "libvalhalla_jni.so not available", e);
    }
  }

  static final class PackHandle
  {
    final File file;
    final long handle;

    PackHandle(@NonNull File file, long handle)
    {
      this.file = file;
      this.handle = handle;
    }
  }

  private static final SqlitePoiSearch INSTANCE = new SqlitePoiSearch();

  private final ReentrantReadWriteLock mLock = new ReentrantReadWriteLock();
  private final List<PackHandle> mHandles = new ArrayList<>();
  @Nullable private File mMapsDir;

  private SqlitePoiSearch() {}

  @NonNull
  public static SqlitePoiSearch get()
  {
    return INSTANCE;
  }

  /// Opens all {@code *.poi.db} packs in {@code mapsDir} if not already loaded for that directory.
  public void ensureLoaded(@NonNull File mapsDir)
  {
    mLock.readLock().lock();
    try
    {
      if (mapsDir.equals(mMapsDir) && !mHandles.isEmpty())
        return;
    }
    finally
    {
      mLock.readLock().unlock();
    }
    reload(mapsDir);
  }

  /// Closes existing handles and opens all {@code *.poi.db} files in {@code mapsDir} read-only.
  public void reload(@NonNull File mapsDir)
  {
    if (!sLibLoaded)
      return;
    mLock.writeLock().lock();
    try
    {
      closeHandlesLocked();
      mMapsDir = mapsDir;
      File[] files = mapsDir.listFiles((dir, name) -> name.endsWith(".poi.db"));
      if (files == null || files.length == 0)
        return;
      Arrays.sort(files, Comparator.comparing(File::getName));
      for (File f : files)
      {
        if (!f.isFile() || f.length() == 0)
          continue;
        long h = nativeOpen(f.getAbsolutePath(), isRemovable(f));
        if (h != 0)
          mHandles.add(new PackHandle(f, h));
        else
          Log.w(TAG, "Failed to open " + f.getName());
      }
      Log.i(TAG, "Loaded " + mHandles.size() + " POI DB pack(s) from " + mapsDir);
    }
    finally
    {
      mLock.writeLock().unlock();
    }
  }

  /// Closes all open SQLite handles so map pack files can be swapped safely.
  public void closeAll()
  {
    if (!sLibLoaded)
      return;
    mLock.writeLock().lock();
    try
    {
      closeHandlesLocked();
      mMapsDir = null;
    }
    finally
    {
      mLock.writeLock().unlock();
    }
  }

  private void closeHandlesLocked()
  {
    List<PackHandle> snapshot = new ArrayList<>(mHandles);
    mHandles.clear();
    for (PackHandle h : snapshot)
      nativeClose(h.handle);
  }

  <T> T withHandles(@NonNull HandleVisitor<T> visitor)
  {
    mLock.readLock().lock();
    try
    {
      return visitor.visit(mHandles);
    }
    finally
    {
      mLock.readLock().unlock();
    }
  }

  interface HandleVisitor<T>
  {
    T visit(@NonNull List<PackHandle> handles);
  }

  /// Sanitizes arbitrary user text into an FTS5 prefix query, e.g. {@code "indomaret dago"} -> {@code "indomaret"* "dago"*}.
  @Nullable
  public static String sanitizeFtsQuery(@NonNull String raw)
  {
    String[] tokens = raw.trim().split("[^\\p{L}\\p{Nd}]+");
    StringBuilder sb = new StringBuilder();
    for (String t : tokens)
    {
      if (t.isEmpty())
        continue;
      if (sb.length() > 0)
        sb.append(' ');
      sb.append('"').append(t).append("\"*");
    }
    return sb.length() == 0 ? null : sb.toString();
  }

  @NonNull
  public List<PoiResult> search(@NonNull String query, double originLat, double originLon)
  {
    return search(query, originLat, originLon, DEFAULT_LIMIT);
  }

  /// Executes a multi-region FTS5 prefix search, deduplicates cross-region OSM IDs, and ranks by BM25 + distance.
  @NonNull
  public List<PoiResult> search(@NonNull String query, double originLat, double originLon, int limit)
  {
    if (!sLibLoaded || limit <= 0)
      return Collections.emptyList();
    String ftsQuery = sanitizeFtsQuery(query);
    if (ftsQuery == null)
      return Collections.emptyList();

    final int perDbLimit = Math.max(limit * 3, 45);
    return withHandles(handles -> {
      if (handles.isEmpty())
        return Collections.emptyList();

      Map<String, PoiResult> dedup = new HashMap<>();
      for (PackHandle h : handles)
      {
        PoiResult[] rows = nativeFtsSearch(h.handle, ftsQuery, originLat, originLon, perDbLimit);
        if (rows == null)
          continue;
        for (PoiResult r : rows)
        {
          String key = r.dedupKey();
          PoiResult prev = dedup.get(key);
          if (prev == null || r.score < prev.score)
            dedup.put(key, r);
        }
      }

      List<PoiResult> out = new ArrayList<>(dedup.values());
      out.sort(Comparator.comparingDouble((PoiResult r) -> r.score)
                         .thenComparingDouble(r -> r.distanceM));
      if (out.size() > limit)
        return new ArrayList<>(out.subList(0, limit));
      return out;
    });
  }

  private static native long nativeOpen(@NonNull String path, boolean disableMmap);

  /// mmap over a removable SD card can SIGBUS when the card is pulled, so those packs are read with plain I/O.
  private static boolean isRemovable(@NonNull File f)
  {
    try
    {
      return android.os.Environment.isExternalStorageRemovable(f);
    }
    catch (RuntimeException e)
    {
      return false;
    }
  }

  private static native void nativeClose(long handle);

  @Nullable
  private static native PoiResult[] nativeFtsSearch(long handle, @NonNull String ftsQuery,
                                                    double originLat, double originLon, int limit);
}

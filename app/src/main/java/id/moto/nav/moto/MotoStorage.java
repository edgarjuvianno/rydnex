package id.moto.nav.moto;

import android.content.Context;
import android.os.Handler;
import android.os.Looper;
import androidx.annotation.NonNull;
import id.moto.nav.engine.packs.IslandPackManager;
import java.io.File;
import java.nio.file.Files;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

/**
 * Disk usage shown on the Maps settings page: where the app's own data goes.
 */
public final class MotoStorage
{
  public interface Callback
  {
    void onSnapshot(@NonNull Snapshot snapshot);
  }

  public static final class Snapshot
  {
    public long maps;
    public long trips;
    public long maintenance;
    public long voices;
    public long cache;
    public long total;
    public long freeBytes;
    /// Per category: size, active folder and whether its card is out (shown as a warning on that row).
    public final Map<MotoDataFolders.Category, CategoryInfo> categories = new LinkedHashMap<>();
  }

  public static final class CategoryInfo
  {
    public long size;
    public File path;
    /// Label to show: real path with file access, "Internal app storage (maps)" without.
    public String displayPath = "";
    public boolean unmounted;
    public boolean custom;
  }

  private static final ExecutorService EXECUTOR = Executors.newSingleThreadExecutor();
  private static final long THROTTLE_MS = 3000;

  private static final Object LOCK = new Object();
  private static boolean sBusy;
  private static boolean sRerun;
  private static long sLastDoneMs;
  private static Snapshot sLastSnapshot;

  private MotoStorage() {}

  /**
   * Computes fresh sizes on the executor and posts the snapshot to {@code callback}.
   * Requests within {@link #THROTTLE_MS} of the last computation are dropped (the page
   * re-renders on every download tick), and concurrent requests coalesce into one run.
   */
  public static void request(@NonNull Context context, @NonNull Callback callback)
  {
    Handler main = new Handler(Looper.getMainLooper());
    boolean start;
    synchronized (LOCK)
    {
      long now = System.currentTimeMillis();
      if (sLastSnapshot != null && now - sLastDoneMs < THROTTLE_MS)
        return;
      if (sBusy)
      {
        sRerun = true;
        return;
      }
      sBusy = true;
      start = true;
    }
    if (start)
      runSnapshot(context.getApplicationContext(), main, callback);
  }

  private static void runSnapshot(@NonNull Context context, @NonNull Handler main, @NonNull Callback callback)
  {
    EXECUTOR.execute(() -> {
      Snapshot snapshot = compute(context);
      Callback rerunCallback = null;
      synchronized (LOCK)
      {
        sLastSnapshot = snapshot;
        sLastDoneMs = System.currentTimeMillis();
        sBusy = false;
        if (sRerun)
        {
          sRerun = false;
          sBusy = true;
          rerunCallback = callback;
        }
      }
      main.post(() -> callback.onSnapshot(snapshot));
      if (rerunCallback != null)
        runSnapshot(context, main, rerunCallback);
    });
  }

  public static void clearCache(@NonNull Context context, @NonNull Runnable done)
  {
    Handler main = new Handler(Looper.getMainLooper());
    EXECUTOR.execute(() -> {
      deleteChildren(context.getCacheDir());
      invalidate();
      main.post(done);
    });
  }

  public static void clearMaintenance(@NonNull Context context, @NonNull Runnable done)
  {
    Handler main = new Handler(Looper.getMainLooper());
    EXECUTOR.execute(() -> {
      MotoMaintenanceLog.clearAll(context);
      invalidate();
      main.post(done);
    });
  }

  /// Forces the next request() to measure again (a folder moved or was cleared).
  public static void invalidate()
  {
    synchronized (LOCK)
    {
      sLastSnapshot = null;
      sLastDoneMs = 0;
    }
  }

  @NonNull
  private static Snapshot compute(@NonNull Context context)
  {
    Snapshot s = new Snapshot();

    // Maps = canonical internal pack dir (*.pmtiles, *.poi.db, valhalla_tiles/, world-base.pmtiles, manifests,
    // .dl partial downloads) plus any legacy external copy.
    s.maps = dirSize(IslandPackManager.mapsDir(context));
    File legacy = context.getExternalFilesDir("maps");
    if (legacy != null)
      s.maps += dirSize(legacy);

    File extDir = context.getApplicationContext().getExternalFilesDir(null);
    File tripsDir = extDir != null ? new File(extDir, "organicmaps_trips") : new File(context.getFilesDir(), "trips");
    s.trips = dirSize(tripsDir);
    s.maintenance =
        dirSize(new File(new File(context.getApplicationInfo().dataDir, "shared_prefs"), "moto_maintenance.xml"));
    s.voices = dirSize(MotoDataFolders.dir(context, MotoDataFolders.Category.VOICES));
    s.cache = dirSize(context.getCacheDir());

    s.total = s.maps + s.trips + s.maintenance + s.voices + s.cache;
    try
    {
      s.freeBytes = new android.os.StatFs(android.os.Environment.getDataDirectory().getPath()).getAvailableBytes();
    }
    catch (Exception ignored)
    {
    }
    for (MotoDataFolders.Category cat : MotoDataFolders.Category.values())
    {
      CategoryInfo info = new CategoryInfo();
      info.path = MotoDataFolders.dir(context, cat);
      info.displayPath = MotoDataFolders.displayPath(context, cat);
      info.unmounted = MotoDataFolders.isUnmounted(context, cat);
      info.custom = MotoDataFolders.isCustom(context, cat);
      info.size = cat == MotoDataFolders.Category.MAPS ? s.maps
                : cat == MotoDataFolders.Category.VOICES ? s.voices
                : MotoDataFolders.sizeOfCategory(context, cat);
      s.categories.put(cat, info);
    }
    return s;
  }

  private static long dirSize(@NonNull File dir)
  {
    if (!dir.exists())
      return 0;
    if (!dir.isDirectory())
      return dir.length();
    long total = 0;
    ArrayDeque<File> stack = new ArrayDeque<>();
    stack.push(dir);
    while (!stack.isEmpty())
    {
      File[] children = stack.pop().listFiles();
      if (children == null)
        continue;
      for (File child : children)
      {
        if (child.isDirectory() && !id.moto.nav.engine.util.IoCompat.isSymlink(child))
          stack.push(child);
        else
        {
          String n = child.getName();
          if (n.equals(".rydnex-owners.json") || n.startsWith("world-base")
              || (n.equals(".installed.json") && child.length() <= 4L))
            continue;
          total += child.length();
        }
      }
    }
    return total;
  }

  private static void deleteChildren(@NonNull File dir)
  {
    File[] children = dir.listFiles();
    if (children == null)
      return;
    for (File child : children)
      deleteRecursively(child);
  }

  private static void deleteRecursively(@NonNull File file)
  {
    if (file.isDirectory() && !id.moto.nav.engine.util.IoCompat.isSymlink(file))
    {
      File[] children = file.listFiles();
      if (children != null)
        for (File child : children)
          deleteRecursively(child);
    }
    // Best effort: a locked file (e.g. in-use cache) simply stays behind.
    file.delete();
  }

  @NonNull
  public static String format(long bytes)
  {
    if (bytes < 1024)
      return bytes + " B";
    if (bytes < 1024L * 1024)
      return String.format(Locale.ENGLISH, "%.1f KB", bytes / 1024.0);
    if (bytes < 1024L * 1024 * 1024)
      return String.format(Locale.ENGLISH, "%.1f MB", bytes / 1048576.0);
    return String.format(Locale.ENGLISH, "%.1f GB", bytes / 1073741824.0);
  }
}

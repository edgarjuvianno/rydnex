package id.moto.nav.moto;

import android.content.Context;
import android.os.Environment;
import androidx.annotation.NonNull;
import id.moto.nav.engine.packs.IslandPackManager;
import androidx.annotation.Nullable;
import android.util.Log;
import java.io.File;
import java.io.FileInputStream;
import java.io.FileOutputStream;
import java.io.FilenameFilter;
import java.io.IOException;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.TimeoutException;

/**
 * Persistent data that survives app uninstall.
 *
 * When {@link MotoSetup.Feature#PERSISTENT_DATA} is on and granted (MANAGE_EXTERNAL_STORAGE),
 * user data (bookmarks, saved places, recorded trips, trip planner plans) is copied
 * to a public directory on external storage that Android does NOT delete on uninstall.
 *
 * On first launch after a re-install, data is restored from the public directory back to the
 * app-private storage so the app keeps working as before.
 */
public final class MotoPersistentData
{
  private static final String TAG = "RydnexPersistentData";

  // Public directory on external storage. Not app-specific, so it survives uninstall.
  private static final String ROOT_DIR_NAME =
      id.moto.nav.BuildConfig.MOTO_CAR ? "RydnexCarPersistent" : "RydnexPersistent";
  // Name used by older builds; restore/hasBackup fall back to it so old backups stay readable.
  private static final String LEGACY_ROOT_DIR_NAME = "OrganicMapsPersistent";

  // App-private data locations that must survive uninstall.
  private static final String PREFS_TRIPS = "moto_trips";
  private static final String PREFS_MAINTENANCE = "moto_maintenance";
  private static final String PREFS_PLANS = "moto_plans";
  private static final String PREFS_PLACES = "moto_places";
  private static final String TRIPS_SUBDIR = "organicmaps_trips";

  private static final ExecutorService BACKUP_EXECUTOR = Executors.newSingleThreadExecutor();
  private static volatile boolean sRestoring;
  private static final Object RESTORE_LOCK = new Object();
  private static CompletableFuture<Void> sPendingRestore;

  private MotoPersistentData() {}

  /// Public backup directory name of this build (the car flavor keeps its own, apart from the motorcycle one).
  public static String rootDirName()
  {
    return ROOT_DIR_NAME;
  }

  private static String[] backupDirNames()
  {
    return id.moto.nav.BuildConfig.MOTO_CAR ? new String[] {ROOT_DIR_NAME}
                                            : new String[] {ROOT_DIR_NAME, LEGACY_ROOT_DIR_NAME};
  }

  /**
   * Root public directory where persistent data is kept.
   */
  public static File rootDir(@NonNull Context context)
  {
    File root = publicRoot(context);
    if (root == null)
      return null;
    return new File(root, ROOT_DIR_NAME);
  }

  private static File publicRoot(@NonNull Context context)
  {
    // Prefer the public Documents directory. Falls back to the root of external storage.
    File docs = Environment.getExternalStoragePublicDirectory(Environment.DIRECTORY_DOCUMENTS);
    if (docs != null && (docs.exists() || docs.mkdirs()))
      return docs;
    File ext = Environment.getExternalStorageDirectory();
    if (ext != null && (ext.exists() || ext.mkdirs()))
      return ext;
    return null;
  }

  /**
   * True if PERSISTENT_DATA is wanted and its permission is granted.
   */
  public static boolean isActive(@NonNull Context context)
  {
    return MotoSetup.isOn(context, MotoSetup.Feature.PERSISTENT_DATA);
  }

  /**
   * True if the public persistent directory exists and is writable.
   */
  public static boolean isAvailable(@NonNull Context context)
  {
    File dir = rootDir(context);
    return dir != null && (dir.isDirectory() || dir.mkdirs());
  }

  /**
   * Copy all user data from app-private storage to the public persistent directory.
   * Called when the user turns PERSISTENT_DATA on, and periodically while it stays on.
   */
  public static void backup(@NonNull Context context)
  {
    if (sRestoring || !isActive(context) || !isAvailable(context))
      return;

    Context appCtx = context.getApplicationContext();
    BACKUP_EXECUTOR.execute(() -> {
      if (!sRestoring)
        backupNow(appCtx);
    });
  }

  private static void backupNow(@NonNull Context context)
  {
    File dest = rootDir(context);
    if (dest == null)
      return;

    Log.i(TAG, "Backing up persistent data to " + dest.getAbsolutePath());

    backupBookmarks(context, dest);
    backupTrips(context, dest);
    backupMaintenance(context, dest);
    backupPlans(context, dest);
    backupPlaces(context, dest);
    backupMaps(context, dest);
  }

  /**
   * Restore user data from the public persistent directory to app-private storage.
   * Called on first launch after re-install, when internal data is missing or empty.
   * Non-destructive: only fills in data that is not there yet, so running this on
   * every launch can never roll back newer local data.
   */
  public static void restore(@NonNull Context context)
  {
    restore(context, false);
  }

  /**
   * Restore unconditionally, overwriting current data with the backup.
   * Only for the explicit "restore now" action in settings, never on launch.
   */
  public static void restoreForced(@NonNull Context context)
  {
    restore(context, true);
  }

  private static void restore(@NonNull Context context, boolean force)
  {
    if (!isActive(context) || !isAvailable(context))
      return;

    sRestoring = true;
    try
    {
      restoreNow(context, force);
    }
    finally
    {
      sRestoring = false;
    }
  }

  /**
   * Non-destructive restore on the backup executor, for app startup: the file
   * copies must finish before the core loads bookmarks, but they must not block
   * the main thread while the splash screen is up. The returned future is handed
   * out once via {@link #takePendingRestore()}; the core init chains onto it.
   */
  public static void restoreAsync(@NonNull Context context)
  {
    if (!isActive(context))
      return;

    Context appCtx = context.getApplicationContext();
    CompletableFuture<Void> future = new CompletableFuture<>();
    synchronized (RESTORE_LOCK)
    {
      if (sPendingRestore != null)
        return;
      sPendingRestore = future;
      // Block backup() from now on, before the task even starts running.
      sRestoring = true;
    }

    BACKUP_EXECUTOR.execute(() -> {
      try
      {
        if (isAvailable(appCtx))
          restoreNow(appCtx, false);
        future.complete(null);
      }
      catch (RuntimeException e)
      {
        future.completeExceptionally(e);
      }
      finally
      {
        sRestoring = false;
        synchronized (RESTORE_LOCK)
        {
          if (sPendingRestore == future)
            sPendingRestore = null;
        }
      }
    });
  }

  @Nullable
  public static CompletableFuture<Void> takePendingRestore()
  {
    synchronized (RESTORE_LOCK)
    {
      CompletableFuture<Void> future = sPendingRestore;
      sPendingRestore = null;
      return future;
    }
  }

  /**
   * Blocks until a pending async restore finishes. Only for the rare cold-start path
   * that must touch native code before the normal Splash init sequence (see
   * MotoSettingsActivity); the copies involved are small and local.
   */
  public static void awaitPendingRestore()
  {
    CompletableFuture<Void> future = takePendingRestore();
    if (future == null)
      return;
    try
    {
      future.get(60, TimeUnit.SECONDS);
    }
    catch (InterruptedException e)
    {
      Thread.currentThread().interrupt();
    }
    catch (ExecutionException e)
    {
      Log.e(TAG, "Persistent data restore failed", e.getCause());
    }
    catch (TimeoutException e)
    {
      Log.e(TAG, "Persistent data restore timed out");
    }
  }

  // Caller must hold the sRestoring guard (see restore() / restoreAsync()).
  private static void restoreNow(@NonNull Context context, boolean force)
  {
    File src = existingBackupDir(context);
    if (src == null)
      return;

    Log.i(TAG, "Restoring persistent data from " + src.getAbsolutePath());

    restoreBookmarks(context, src, force);
    restoreTrips(context, src, force);
    restoreMaintenance(context, src, force);
    restorePlans(context, src, force);
    restorePlaces(context, src, force);
    restoreMaps(context, src, force);
  }

  // ------------------------------------------------------------------ maps

  /// Only the tiny list of installed regions is backed up (the packs are re-downloadable); a restore queues
  /// those regions for download once the manifest is available.
  private static void backupMaps(@NonNull Context context, File dest)
  {
    File list = new File(IslandPackManager.mapsDir(context), ".installed.json");
    if (list.isFile())
      copyFile(list, new File(new File(dest, "maps"), "installed.json"), true);
  }

  private static void restoreMaps(@NonNull Context context, File src, boolean force)
  {
    File list = new File(new File(src, "maps"), "installed.json");
    if (!list.isFile())
      return;
    File target = new File(IslandPackManager.mapsDir(context), ".restore_regions.json");
    if (!force && target.exists())
      return;
    //noinspection ResultOfMethodCallIgnored
    target.getParentFile().mkdirs();
    copyFile(list, target, true);
  }

  // ------------------------------------------------------------- bookmarks

  private static void backupBookmarks(@NonNull Context context, File dest)
  {
    File filesDir = context.getFilesDir();
    if (filesDir == null || !filesDir.isDirectory())
      return;

    File bookmarksSrc = new File(filesDir, "bookmarks");
    if (!bookmarksSrc.exists() || !bookmarksSrc.isDirectory())
      return;

    File bookmarksDest = new File(dest, "bookmarks");
    copyDirectory(bookmarksSrc, bookmarksDest, null, true);
  }

  private static void restoreBookmarks(@NonNull Context context, File src, boolean force)
  {
    File bookmarksSrc = new File(src, "bookmarks");
    if (!bookmarksSrc.exists() || !bookmarksSrc.isDirectory())
      return;

    File filesDir = context.getFilesDir();
    if (filesDir == null)
      return;

    File bookmarksDst = new File(filesDir, "bookmarks");
    if (!force && dirHasFiles(bookmarksDst))
      return;

    copyDirectory(bookmarksSrc, bookmarksDst, null, true);
  }

  // ------------------------------------------------------------------ trips

  private static void backupTrips(@NonNull Context context, File dest)
  {
    // SharedPreferences file for trips.
    copyPrefsFile(context, PREFS_TRIPS, new File(dest, "trips"), true);

    // Trip sample/track files in external files dir.
    File extDir = context.getApplicationContext().getExternalFilesDir(null);
    if (extDir != null)
    {
      File tripsDir = new File(extDir, TRIPS_SUBDIR);
      if (tripsDir.exists() && tripsDir.isDirectory())
        copyDirectory(tripsDir, new File(dest, "trips_files"), null, true);
    }
  }

  private static void restoreTrips(@NonNull Context context, File src, boolean force)
  {
    File tripsPrefsSrc = new File(src, "trips");
    if (tripsPrefsSrc.exists() && tripsPrefsSrc.isFile())
    {
      File tripsPrefsDst = prefsFile(context, PREFS_TRIPS);
      if (force || !tripsPrefsDst.exists())
        copyFile(tripsPrefsSrc, tripsPrefsDst, true);
    }

    File tripsFilesSrc = new File(src, "trips_files");
    if (tripsFilesSrc.exists() && tripsFilesSrc.isDirectory())
    {
      File extDir = context.getApplicationContext().getExternalFilesDir(null);
      if (extDir != null)
      {
        File tripsDir = new File(extDir, TRIPS_SUBDIR);
        if (force || !dirHasFiles(tripsDir))
          copyDirectory(tripsFilesSrc, tripsDir, null, true);
      }
    }
  }

  // ------------------------------------------------------------ maintenance

  private static void backupMaintenance(@NonNull Context context, File dest)
  {
    copyPrefsFile(context, PREFS_MAINTENANCE, new File(dest, "maintenance"), true);
  }

  private static void restoreMaintenance(@NonNull Context context, File src, boolean force)
  {
    File prefsSrc = new File(src, "maintenance");
    if (prefsSrc.exists() && prefsSrc.isFile())
    {
      File prefsDst = prefsFile(context, PREFS_MAINTENANCE);
      if (force || !prefsDst.exists())
        copyFile(prefsSrc, prefsDst, true);
    }
    MotoMaintenanceLog.invalidateCache();
  }

  // ------------------------------------------------------------ trip plans

  private static void backupPlans(@NonNull Context context, File dest)
  {
    copyPrefsFile(context, PREFS_PLANS, new File(dest, "plans"), true);
  }

  private static void restorePlans(@NonNull Context context, File src, boolean force)
  {
    File plansPrefsSrc = new File(src, "plans");
    if (plansPrefsSrc.exists() && plansPrefsSrc.isFile())
    {
      File plansPrefsDst = prefsFile(context, PREFS_PLANS);
      if (force || !plansPrefsDst.exists())
        copyFile(plansPrefsSrc, plansPrefsDst, true);
    }
  }

  // ------------------------------------------------------------ saved places
  // The "Bookmarks" screen in MotoPanels lists MotoPlaces, not native KML bookmarks.

  private static void backupPlaces(@NonNull Context context, File dest)
  {
    copyPrefsFile(context, PREFS_PLACES, new File(dest, "places"), true);
  }

  private static void restorePlaces(@NonNull Context context, File src, boolean force)
  {
    File placesPrefsSrc = new File(src, "places");
    if (placesPrefsSrc.exists() && placesPrefsSrc.isFile())
    {
      File placesPrefsDst = prefsFile(context, PREFS_PLACES);
      if (force || !placesPrefsDst.exists())
        copyFile(placesPrefsSrc, placesPrefsDst, true);
    }
  }

  private static boolean dirHasFiles(@NonNull File dir)
  {
    if (!dir.isDirectory())
      return false;
    File[] files = dir.listFiles();
    return files != null && files.length > 0;
  }

  // -------------------------------------------------------------- helpers

  private static File prefsFile(@NonNull Context context, @NonNull String name)
  {
    File appDir = context.getFilesDir().getParentFile();
    return new File(new File(appDir, "shared_prefs"), name + ".xml");
  }

  private static void copyPrefsFile(@NonNull Context context, @NonNull String name, File dest, boolean overwrite)
  {
    File src = prefsFile(context, name);
    if (!src.exists() || !src.isFile())
      return;
    copyFile(src, dest, overwrite);
  }

  /**
   * Copy all files (optionally filtered) from srcDir to dstDir.
   * @param overwrite if true, overwrite existing files in dstDir;
   *                  if false, never overwrite.
   */
  private static void copyDirectory(@NonNull File srcDir, @NonNull File dstDir, FilenameFilter filter,
                                    boolean overwrite)
  {
    if (!srcDir.isDirectory())
      return;
    if (!dstDir.exists() && !dstDir.mkdirs())
      return;

    File[] files = srcDir.listFiles(filter);
    if (files == null)
      return;

    for (File srcFile : files)
    {
      if (srcFile.isDirectory())
      {
        copyDirectory(srcFile, new File(dstDir, srcFile.getName()), filter, overwrite);
        continue;
      }
      copyFile(srcFile, new File(dstDir, srcFile.getName()), overwrite);
    }
  }

  private static void copyFile(@NonNull File src, @NonNull File dst, boolean overwrite)
  {
    if (!src.exists() || !src.isFile())
      return;

    if (dst.exists() && !overwrite)
      return;

    File parent = dst.getParentFile();
    if (parent != null && !parent.exists() && !parent.mkdirs())
      return;

    try (FileInputStream fis = new FileInputStream(src); FileOutputStream fos = new FileOutputStream(dst))
    {
      byte[] buffer = new byte[8192];
      int length;

      while ((length = fis.read(buffer)) != -1)
        fos.write(buffer, 0, length);

      fos.flush();

      Log.i(TAG, "Copied: " + src.getName() + " | size=" + dst.length());
    }
    catch (IOException e)
    {
      Log.e(TAG, "Failed to copy " + src.getAbsolutePath(), e);
    }
  }

  public static boolean hasBackup(@NonNull Context context)
  {
    return existingBackupDir(context) != null;
  }

  /**
   * Existing persistent roots (current name first, then the legacy one), for
   * listing/measuring/clearing the backup from settings. Never creates anything.
   */
  @NonNull
  public static List<File> backupRoots(@NonNull Context context)
  {
    List<File> roots = new ArrayList<>();
    File root = publicRoot(context);
    if (root == null)
      return roots;
    for (String name : backupDirNames())
    {
      File dir = new File(root, name);
      if (dir.isDirectory())
        roots.add(dir);
    }
    return roots;
  }

  // First of the current/legacy persistent dirs that actually holds files, else null.
  private static File existingBackupDir(@NonNull Context context)
  {
    File root = publicRoot(context);
    if (root == null)
      return null;
    for (String name : backupDirNames())
    {
      File dir = new File(root, name);
      if (!dir.isDirectory())
        continue;
      File[] files = dir.listFiles();
      if (files != null && files.length > 0)
        return dir;
    }
    return null;
  }
}

package id.moto.nav.engine.packs;

import android.content.Context;
import android.content.SharedPreferences;
import android.os.Handler;
import id.moto.nav.engine.util.IoCompat;
import android.os.Looper;
import android.util.Log;
import androidx.annotation.MainThread;
import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import id.moto.nav.engine.routing.ValhallaEngine;
import id.moto.nav.engine.routing.ValhallaOfflineRouter;
import id.moto.nav.engine.search.SqlitePoiSearch;
import java.io.File;
import java.io.InputStream;
import java.net.HttpURLConnection;
import java.net.URL;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.function.BooleanSupplier;
import java.util.function.Function;
import org.json.JSONObject;

/// One-click regional map packs. Owns the canonical maps directory ({@code filesDir/maps}: pmtiles, poi.db and
/// {@code valhalla_tiles/} all on internal storage so routing stays free of FUSE lag), the manifest, per-region
/// download/install/delete state and the SIGBUS-safe handle lifecycle. UI listeners are called on the main thread.
public final class IslandPackManager
{
  private static final String TAG = "IslandPackManager";
  private static final String CATALOG_ASSET = "regions_catalog.json";
  private static final String INSTALLED_FILE = ".installed.json";

  public enum State { NOT_PUBLISHED, NOT_INSTALLED, QUEUED, DOWNLOADING, VERIFYING, WAITING_RIDE, INSTALLING, INSTALLED, FAILED }

  public static final class Status
  {
    @NonNull public final State state;
    public final int percent;
    public final long doneBytes;
    public final long totalBytes;
    public final boolean updateAvailable;
    @Nullable public final String error;

    Status(@NonNull State state, int percent, long done, long total, boolean update, @Nullable String error)
    {
      this.state = state;
      this.percent = percent;
      this.doneBytes = done;
      this.totalBytes = total;
      this.updateAvailable = update;
      this.error = error;
    }

    public boolean busy()
    {
      return state == State.QUEUED || state == State.DOWNLOADING || state == State.VERIFYING
          || state == State.WAITING_RIDE || state == State.INSTALLING;
    }
  }

  public interface Listener
  {
    @MainThread
    void onPacksChanged();
  }

  private static IslandPackManager sInstance;

  private final Context mContext;
  private volatile File mMapsDir;
  private final Handler mMain = new Handler(Looper.getMainLooper());
  private final ExecutorService mExec = Executors.newSingleThreadExecutor(r -> new Thread(r, "island-packs"));
  private final List<Listener> mListeners = Collections.synchronizedList(new ArrayList<>());
  private final Map<String, Status> mStatus = new HashMap<>();
  private final Map<String, AtomicBoolean> mCancel = new HashMap<>();
  private volatile PackManifest mManifest;
  @Nullable private volatile String mBaseUrlOverride;
  private volatile BooleanSupplier mRiding = () -> false;
  @Nullable private volatile Runnable mMapReload;

  private IslandPackManager(@NonNull Context context)
  {
    mContext = context.getApplicationContext();
    mMapsDir = mapsDir(context);
    //noinspection ResultOfMethodCallIgnored
    mMapsDir.mkdirs();
    try
    {
      mManifest = PackManifest.parse(readAsset(CATALOG_ASSET), "");
    }
    catch (Exception e)
    {
      Log.e(TAG, "cannot read bundled catalog", e);
      mManifest = null;
    }
    mExec.execute(() -> {
      ensureWorldBase(mContext);
      purgeLegacyOrganicMapsIfNeeded();
    });
  }

  private static final Set<String> LEGACY_OM_RESOURCES = new HashSet<>(Arrays.asList(
      "packed_polygons.bin", "countries.txt", "countries_obsolete.txt",
      "fonts_blacklist.txt", "fonts_whitelist.txt", "unicode_blocks.txt",
      "classificator.txt", "types.txt", "categories.txt"));

  /// One-time background purge of legacy Organic Maps `.mwm` and engine resource files
  /// on upgrade, leaving `maps`, `organicmaps_trips`, `bookmarks`, and `sherpa` untouched.
  private void purgeLegacyOrganicMapsIfNeeded()
  {
    try
    {
      SharedPreferences prefs = mContext.getSharedPreferences("island_packs", Context.MODE_PRIVATE);
      if (prefs.getBoolean("legacy_om_purged", false))
        return;

      List<File> roots = new ArrayList<>();
      File internal = mContext.getFilesDir();
      if (internal != null)
        roots.add(internal);
      File[] externals = mContext.getExternalFilesDirs(null);
      if (externals != null)
      {
        for (File ext : externals)
        {
          if (ext != null)
            roots.add(ext);
        }
      }

      long[] stats = {0L, 0L}; // [freedBytes, deletedCount]
      boolean[] allOk = {true};
      for (File root : roots)
      {
        if (root == null || !root.isDirectory())
          continue;
        String rootBase = root.getCanonicalPath() + File.separator;
        sweepLegacyDir(root, rootBase, stats, allOk, true);
      }

      Log.i(TAG, "legacy OM map cleanup freed " + (stats[0] / (1024 * 1024))
                 + " MB (" + stats[1] + " files, complete=" + allOk[0] + ")");
      if (allOk[0])
        prefs.edit().putBoolean("legacy_om_purged", true).apply();
    }
    catch (Exception e)
    {
      Log.w(TAG, "legacy OM map cleanup skipped", e);
    }
  }

  private static void sweepLegacyDir(@NonNull File dir, @NonNull String rootBase, @NonNull long[] stats,
                                     @NonNull boolean[] allOk, boolean recurseVersionDirs)
  {
    File[] entries = dir.listFiles();
    if (entries == null)
      return;
    for (File f : entries)
    {
      try
      {
        if (IoCompat.isSymlink(f))
          continue;
        String canonical = f.getCanonicalPath();
        if (!canonical.startsWith(rootBase))
          continue;
        String name = f.getName();
        if (f.isDirectory())
        {
          if (recurseVersionDirs && name.matches("\\d{6}"))
          {
            sweepLegacyDir(f, rootBase, stats, allOk, false);
            String[] remaining = f.list();
            if (remaining != null && remaining.length == 0)
              //noinspection ResultOfMethodCallIgnored
              f.delete();
          }
          continue;
        }
        if (f.isFile() && isLegacyOmFile(name))
        {
          long len = f.length();
          if (f.delete())
          {
            stats[0] += len;
            stats[1] += 1;
          }
          else
          {
            allOk[0] = false;
          }
        }
      }
      catch (Exception e)
      {
        allOk[0] = false;
      }
    }
  }

  private static boolean isLegacyOmFile(@NonNull String name)
  {
    String lower = name.toLowerCase(Locale.ROOT);
    if (lower.endsWith(".mwm") || lower.contains(".mwm."))
      return true;
    if (LEGACY_OM_RESOURCES.contains(lower))
      return true;
    return (lower.startsWith("drules_proto") || lower.startsWith("icudt"))
        && (lower.endsWith(".bin") || lower.endsWith(".dat"));
  }

  @NonNull
  public static synchronized IslandPackManager get(@NonNull Context context)
  {
    if (sInstance == null)
      sInstance = new IslandPackManager(context);
    return sInstance;
  }

  /// Canonical maps directory shared by routing, POI search, the map style, storage accounting and backup.
  /// Defaults to internal files/maps; the app can plug in a user-chosen folder (see setMapsDirProvider).
  @NonNull
  public static File mapsDir(@NonNull Context context)
  {
    Function<Context, File> provider = sMapsDirProvider;
    if (provider != null)
    {
      try
      {
        File f = provider.apply(context.getApplicationContext());
        if (f != null)
          return f;
      }
      catch (RuntimeException e)
      {
        Log.w(TAG, "maps dir provider failed, using internal", e);
      }
    }
    return new File(context.getApplicationContext().getFilesDir(), "maps");
  }

  private static volatile Function<Context, File> sMapsDirProvider;

  public static void setMapsDirProvider(@Nullable Function<Context, File> provider)
  {
    sMapsDirProvider = provider;
  }

  @NonNull
  public static File worldBaseFile(@NonNull Context context)
  {
    return new File(context.getApplicationContext().getFilesDir(), "world-base.pmtiles");
  }

  /// Ensures bundled world-base.pmtiles lives strictly inside app-internal filesDir (never inside mapsDir),
  /// and cleans up any legacy copy left inside mapsDir.
  public static synchronized void ensureWorldBase(@NonNull Context context)
  {
    Context app = context.getApplicationContext();
    File mDir = mapsDir(app);
    //noinspection ResultOfMethodCallIgnored
    new File(mDir, "world-base.pmtiles").delete();
    //noinspection ResultOfMethodCallIgnored
    new File(mDir, "world-base.pmtiles.tmp").delete();

    File dest = worldBaseFile(app);
    if (dest.isFile() && dest.length() > 0)
      return;
    File tmp = new File(dest.getParentFile(), "world-base.pmtiles.tmp");
    try (InputStream in = app.getAssets().open("world-base.pmtiles");
         java.io.OutputStream out = new java.io.FileOutputStream(tmp))
    {
      IoCompat.copy(in, out);
      out.flush();
      IoCompat.moveReplace(tmp, dest, true);
    }
    catch (Exception e)
    {
      Log.w(TAG, "Cannot extract world-base.pmtiles asset", e);
      //noinspection ResultOfMethodCallIgnored
      tmp.delete();
    }
  }

  /// Re-reads the maps dir from the provider and moves every native handle onto it. Call from a background
  /// thread, after the files were moved/adopted. Closes the POI DBs and Valhalla first so nothing keeps the
  /// old folder open, then ensures world-base.pmtiles is ready in app-internal storage.
  public void reloadMapsDir()
  {
    SqlitePoiSearch.get().closeAll();
    ValhallaEngine.close();
    File dir = mapsDir(mContext);
    mMapsDir = dir;
    //noinspection ResultOfMethodCallIgnored
    dir.mkdirs();
    ensureWorldBase(mContext);
    reloadNative();
    notifyChanged();
  }

  @NonNull
  public File mapsDir()
  {
    return mMapsDir;
  }

  public void setRidingSupplier(@NonNull BooleanSupplier riding)
  {
    mRiding = riding;
  }

  /// Runs on the main thread after native handles were reopened (e.g. MapSceneController.loadStyle()).
  public void setMapReload(@Nullable Runnable r)
  {
    mMapReload = r;
  }

  /// Test / staging hook: serve assets from another base URL (e.g. loopback).
  public void setBaseUrlOverride(@Nullable String baseUrl)
  {
    mBaseUrlOverride = baseUrl;
  }

  public void addListener(@NonNull Listener l)
  {
    mListeners.add(l);
  }

  public void removeListener(@NonNull Listener l)
  {
    mListeners.remove(l);
  }

  @NonNull
  public List<PackManifest.Region> regions()
  {
    PackManifest m = mManifest;
    return m == null ? new ArrayList<>() : new ArrayList<>(m.regions.values());
  }

  @Nullable
  public PackManifest.Region region(@NonNull String id)
  {
    PackManifest m = mManifest;
    return m == null ? null : m.regions.get(id);
  }

  public boolean isInstalled(@NonNull String id)
  {
    return new File(mMapsDir, id + ".pmtiles").isFile() && new File(mMapsDir, id + ".manifest").isFile();
  }

  @NonNull
  public synchronized Status status(@NonNull String id)
  {
    Status s = mStatus.get(id);
    if (s != null && (s.busy() || s.state == State.FAILED))
      return s;
    PackManifest.Region r = region(id);
    if (isInstalled(id))
      return new Status(State.INSTALLED, 100, 0, 0, r != null && r.available() && updateAvailable(r), null);
    if (r == null || !r.available())
      return new Status(State.NOT_PUBLISHED, 0, 0, 0, false, null);
    return new Status(State.NOT_INSTALLED, 0, 0, r.totalDownloadBytes(), false, null);
  }

  public boolean anyBusy()
  {
    for (PackManifest.Region r : regions())
      if (status(r.id).busy())
        return true;
    return false;
  }

  // ---- manifest -----------------------------------------------------------------------------------------

  /// Fetches the live manifest (best effort, background); keeps the bundled catalog when offline.
  public void refreshManifest(@NonNull String latestJsonUrl)
  {
    mExec.execute(() -> {
      try
      {
        HttpURLConnection c = (HttpURLConnection) new URL(latestJsonUrl).openConnection();
        c.setConnectTimeout(10_000);
        c.setReadTimeout(15_000);
        String base = latestJsonUrl.substring(0, latestJsonUrl.lastIndexOf('/'));
        try (InputStream in = c.getInputStream())
        {
          byte[] data = IoCompat.readAllBytes(in);
          mManifest = PackManifest.parse(new String(data, StandardCharsets.UTF_8), base);
        }
        finally
        {
          c.disconnect();
        }
        Log.i(TAG, "manifest refreshed: " + mManifest.regions.size() + " regions from " + latestJsonUrl);
        notifyChanged();
        mMain.post(this::resumeRestoredRegions);
      }
      catch (Exception e)
      {
        Log.w(TAG, "manifest refresh failed (" + e + "), keeping current catalog");
      }
    });
  }

  /// Offline staging: parse a manifest string directly.
  public void setManifest(@NonNull String json, @NonNull String baseUrl) throws Exception
  {
    mManifest = PackManifest.parse(json, baseUrl);
    notifyChanged();
  }

  /// After a backup restore (MotoPersistentData) the previously installed regions are re-downloaded.
  @MainThread
  public void resumeRestoredRegions()
  {
    File f = new File(mMapsDir, ".restore_regions.json");
    if (!f.isFile())
      return;
    try
    {
      JSONObject o = new JSONObject(IoCompat.readFileUtf8(f));
      java.util.Iterator<String> it = o.keys();
      while (it.hasNext())
      {
        String id = it.next();
        PackManifest.Region r = region(id);
        if (r != null && r.available() && !isInstalled(id))
          download(id);
      }
      //noinspection ResultOfMethodCallIgnored
      f.delete();
    }
    catch (Exception e)
    {
      Log.w(TAG, "cannot resume restored regions", e);
    }
  }

  // ---- actions ------------------------------------------------------------------------------------------

  public void download(@NonNull String id)
  {
    PackManifest.Region r = region(id);
    PackManifest m = mManifest;
    if (r == null || m == null || !r.available() || status(id).busy())
      return;
    final PackManifest effective = withBase(m);
    final AtomicBoolean cancel = new AtomicBoolean();
    synchronized (this)
    {
      mCancel.put(id, cancel);
      mStatus.put(id, new Status(State.QUEUED, 0, 0, r.totalDownloadBytes(), false, null));
    }
    notifyChanged();
    mExec.execute(() -> runInstall(r, effective, cancel));
  }

  public void retry(@NonNull String id)
  {
    synchronized (this)
    {
      mStatus.remove(id);
    }
    download(id);
  }

  public void cancel(@NonNull String id)
  {
    synchronized (this)
    {
      AtomicBoolean c = mCancel.get(id);
      if (c != null)
        c.set(true);
    }
  }

  /// Installs the update for every installed region that has a newer manifest entry.
  public void updateAll()
  {
    for (PackManifest.Region r : regions())
      if (isInstalled(r.id) && r.available() && updateAvailable(r))
        download(r.id);
  }

  public void delete(@NonNull String id)
  {
    if (status(id).busy())
      return;
    synchronized (this)
    {
      mStatus.put(id, new Status(State.INSTALLING, 0, 0, 0, false, null));
    }
    notifyChanged();
    PackManifest m = mManifest;
    mExec.execute(() -> {
      try
      {
        installer(m == null ? emptyManifest() : m).uninstall(id);
        synchronized (this)
        {
          mStatus.remove(id);
        }
        writeInstalled(id, null);
      }
      catch (Exception e)
      {
        Log.e(TAG, "delete failed", e);
        synchronized (this)
        {
          mStatus.put(id, new Status(State.FAILED, 0, 0, 0, false, String.valueOf(e.getMessage())));
        }
      }
      notifyChanged();
    });
  }

  /// Housekeeping: drop stale partial downloads (> 7 days) and every leftover temp file.
  public void cleanup()
  {
    PackManifest m = mManifest;
    if (m != null)
      mExec.execute(() -> installer(m).cleanupStale(7L * 24 * 3600 * 1000));
  }

  // ---- internals ----------------------------------------------------------------------------------------

  private void runInstall(PackManifest.Region r, PackManifest m, AtomicBoolean cancel)
  {
    try
    {
      installer(m).install(r, (phase, done, total) -> {
        State st = "verifying".equals(phase) ? State.VERIFYING
                 : "waiting".equals(phase) ? State.WAITING_RIDE
                 : "installing".equals(phase) ? State.INSTALLING : State.DOWNLOADING;
        int pct = total <= 0 ? 0 : (int) Math.min(100, done * 100 / total);
        synchronized (this)
        {
          mStatus.put(r.id, new Status(st, pct, done, total, false, null));
        }
        notifyChanged();
      }, cancel);
      writeInstalled(r.id, r);
      synchronized (this)
      {
        mStatus.remove(r.id);
      }
      Log.i(TAG, "installed region " + r.id);
    }
    catch (AtomicPackInstaller.CancelledException e)
    {
      synchronized (this)
      {
        mStatus.remove(r.id);
      }
      Log.i(TAG, "cancelled " + r.id);
    }
    catch (Exception e)
    {
      Log.e(TAG, "install failed for " + r.id, e);
      synchronized (this)
      {
        mStatus.put(r.id, new Status(State.FAILED, 0, 0, r.totalDownloadBytes(), false, String.valueOf(e.getMessage())));
      }
    }
    notifyChanged();
  }

  @NonNull
  private PackManifest withBase(@NonNull PackManifest m)
  {
    String override = mBaseUrlOverride;
    if (override == null)
      return m;
    try
    {
      return PackManifest.reBase(m, override);
    }
    catch (Exception e)
    {
      return m;
    }
  }

  @NonNull
  private PackManifest emptyManifest()
  {
    try
    {
      return PackManifest.parse("{\"regions\":{}}", "");
    }
    catch (Exception e)
    {
      throw new IllegalStateException(e);
    }
  }

  @NonNull
  private AtomicPackInstaller installer(@NonNull PackManifest m)
  {
    return new AtomicPackInstaller(mMapsDir, m, new AtomicPackInstaller.Hooks()
    {
      @Override public boolean isRiding()
      {
        return mRiding.getAsBoolean();
      }

      @Override public void closeHandles()
      {
        ValhallaEngine.close();
        SqlitePoiSearch.get().closeAll();
      }

      @Override public void reloadHandles()
      {
        reloadNative();
      }
    });
  }

  /// Reopens POI packs and the routing engine against the (new) pack set, then refreshes the map on main.
  public void reloadNative()
  {
    try
    {
      SqlitePoiSearch.get().reload(mMapsDir);
      if (!ValhallaPackInstaller.installedRegions(mMapsDir).isEmpty())
      {
        String cfg = ValhallaOfflineRouter.configForPacksDir(mMapsDir);
        if (cfg != null)
          ValhallaEngine.init("", cfg);
      }
    }
    catch (Exception e)
    {
      Log.e(TAG, "native reload failed", e);
    }
    Runnable r = mMapReload;
    if (r != null)
      mMain.post(r);
  }

  private boolean updateAvailable(@NonNull PackManifest.Region r)
  {
    try
    {
      File f = new File(mMapsDir, INSTALLED_FILE);
      if (!f.isFile())
        return false;
      JSONObject o = new JSONObject(IoCompat.readFileUtf8(f));
      JSONObject have = o.optJSONObject(r.id);
      if (have == null)
        return false;  // installed outside the manager (staged): do not nag
      for (PackManifest.Asset a : r.assets)
        if (!a.sha256.equals(have.optString(a.kind)))
          return true;
    }
    catch (Exception ignored)
    {
    }
    return false;
  }

  private synchronized void writeInstalled(@NonNull String id, @Nullable PackManifest.Region r)
  {
    try
    {
      File f = new File(mMapsDir, INSTALLED_FILE);
      JSONObject o = f.isFile() ? new JSONObject(IoCompat.readFileUtf8(f))
                                : new JSONObject();
      if (r == null)
        o.remove(id);
      else
      {
        JSONObject have = new JSONObject();
        for (PackManifest.Asset a : r.assets)
          have.put(a.kind, a.sha256);
        o.put(id, have);
      }
      IoCompat.writeFileUtf8(f, o.toString());
    }
    catch (Exception e)
    {
      Log.w(TAG, "cannot record installed versions", e);
    }
  }

  private void notifyChanged()
  {
    mMain.post(() -> {
      List<Listener> copy;
      synchronized (mListeners)
      {
        copy = new ArrayList<>(mListeners);
      }
      for (Listener l : copy)
        l.onPacksChanged();
    });
  }

  @NonNull
  private String readAsset(@NonNull String name) throws Exception
  {
    try (InputStream in = mContext.getAssets().open(name))
    {
      return new String(IoCompat.readAllBytes(in), StandardCharsets.UTF_8);
    }
  }
}

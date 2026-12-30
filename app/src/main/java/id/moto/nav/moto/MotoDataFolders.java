package id.moto.nav.moto;

import android.content.Context;
import android.content.SharedPreferences;
import android.net.Uri;
import android.os.Environment;
import android.os.Handler;
import android.os.Looper;
import android.provider.DocumentsContract;
import android.util.Log;
import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import id.moto.nav.engine.packs.IslandPackManager;
import id.moto.nav.engine.packs.PackManifest;
import id.moto.nav.engine.routing.ValhallaEngine;
import id.moto.nav.engine.search.SqlitePoiSearch;
import java.io.File;
import java.io.FileInputStream;
import java.io.FileOutputStream;
import java.io.IOException;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import org.json.JSONObject;

/// Where each kind of user data lives. Everything stays in the app's own storage until the rider explicitly picks a
/// folder for a category (Settings -> Data folder locations -> Actions -> Move folder); that needs "all files
/// access". Maps and voices are then used live from the folder, the other four are mirrored there. The chosen paths
/// live only in the app's own preferences; nothing is created outside the app on its own. A folder can be shared
/// between RYDNEX and RYDNEX CAR (existing files are adopted, never overwritten or downloaded twice).
public final class MotoDataFolders
{
  private static final String TAG = "MotoDataFolders";
  private static final String PREFS = "moto_data_folders";
  private static final int BUFFER = 64 * 1024;
  private static final Pattern VOLUME = Pattern.compile("^/storage/([^/]+)(?:/.*)?$");
  private static final String OWNERS_FILE = ".rydnex-owners.json";
  private static final String INSTALLED_FILE = ".installed.json";

  public enum Category
  {
    MAPS("maps"),
    VOICES("voices"),
    TRIPS("trips"),
    PLACES("places"),
    PLANS("plans"),
    MAINTENANCE("maintenance");

    public final String key;

    Category(String key)
    {
      this.key = key;
    }

    /// Maps and voices are read straight from their folder; the rest only keep backup files there.
    public boolean isLive()
    {
      return this == MAPS || this == VOICES;
    }
  }

  public static final class Item
  {
    @NonNull public final String name;
    @NonNull public final String meta;

    Item(@NonNull String name, @NonNull String meta)
    {
      this.name = name;
      this.meta = meta;
    }
  }

  public interface Progress
  {
    void onProgress(int percent);
  }

  public interface Done
  {
    void onDone(boolean ok);
  }

  private static final ExecutorService EXEC = Executors.newSingleThreadExecutor(r -> new Thread(r, "moto-folders"));
  private static final Handler MAIN = new Handler(Looper.getMainLooper());
  private static final Object JSON_LOCK = new Object();

  private MotoDataFolders() {}

  /// Plugs the maps folder into the engine; call once at process start (MotoApp).
  public static void install(@NonNull Context c)
  {
    IslandPackManager.setMapsDirProvider(ctx -> dir(ctx, Category.MAPS));
    claimFolders(c);
  }

  /// Records this app as an owner of the maps/voices folders it uses, so a sibling install can tell they are shared.
  public static void claimFolders(@NonNull Context c)
  {
    Context app = c.getApplicationContext();
    EXEC.execute(() -> {
      if (!enabled(app))
        return;
      for (Category cat : new Category[] {Category.MAPS, Category.VOICES})
      {
        File d = configuredDir(app, cat);
        if (d != null && d.isDirectory() && !isUnmounted(app, cat))
          addOwner(d, app.getPackageName());
      }
    });
  }

  // ------------------------------------------------------------ ownership

  @NonNull
  private static java.util.Set<String> owners(@NonNull File dir)
  {
    java.util.Set<String> out = new java.util.LinkedHashSet<>();
    File f = new File(dir, OWNERS_FILE);
    if (!f.isFile() || f.length() > 64 * 1024)
      return out;
    try
    {
      org.json.JSONArray a = new org.json.JSONArray(readText(f));
      for (int i = 0; i < a.length(); i++)
        out.add(a.optString(i));
    }
    catch (IOException | org.json.JSONException e)
    {
      Log.w(TAG, "Cannot read owners of " + dir, e);
    }
    return out;
  }

  private static void writeOwners(@NonNull File dir, @NonNull java.util.Set<String> owners)
  {
    if (!dir.isDirectory() && !dir.mkdirs())
      return;
    try
    {
      writeAtomic(new File(dir, OWNERS_FILE), new org.json.JSONArray(owners).toString());
    }
    catch (IOException e)
    {
      Log.w(TAG, "Cannot write owners of " + dir, e);
    }
  }

  static void addOwner(@NonNull File dir, @NonNull String pkg)
  {
    java.util.Set<String> o = owners(dir);
    if (o.add(pkg))
      writeOwners(dir, o);
  }

  static void removeOwner(@NonNull File dir, @NonNull String pkg)
  {
    java.util.Set<String> o = owners(dir);
    if (o.remove(pkg))
      writeOwners(dir, o);
  }

  /// True when another RYDNEX app (RYDNEX / RYDNEX CAR) uses {@code dir} too: its package is in the folder's
  /// owners file.
  public static boolean isSharedWithOtherApp(@NonNull Context c, @NonNull Category cat, @NonNull File dir)
  {
    Context app = c.getApplicationContext();
    String me = app.getPackageName();
    android.content.pm.PackageManager pm = app.getPackageManager();
    boolean shared = false;
    for (String o : owners(dir))
    {
      if (o.equals(me))
        continue;
      try
      {
        pm.getPackageInfo(o, 0);
        shared = true;
      }
      catch (android.content.pm.PackageManager.NameNotFoundException ignored)
      {
        removeOwner(dir, o);
      }
    }
    return shared;
  }

  @NonNull
  private static String readText(@NonNull File f) throws IOException
  {
    try (FileInputStream in = new FileInputStream(f))
    {
      java.io.ByteArrayOutputStream out = new java.io.ByteArrayOutputStream();
      byte[] buf = new byte[BUFFER];
      int n;
      while ((n = in.read(buf)) > 0)
        out.write(buf, 0, n);
      return new String(out.toByteArray(), java.nio.charset.StandardCharsets.UTF_8);
    }
  }

  private static void writeAtomic(@NonNull File to, @NonNull String text) throws IOException
  {
    File tmp = new File(to.getPath() + ".part");
    try (FileOutputStream out = new FileOutputStream(tmp))
    {
      out.write(text.getBytes(java.nio.charset.StandardCharsets.UTF_8));
      out.getFD().sync();
    }
    if (!tmp.renameTo(to))
    {
      tmp.delete();
      throw new IOException("rename " + tmp);
    }
  }

  /// Merges two .installed.json maps key by key (inner objects too); entries already in {@code to} win.
  private static void mergeInstalled(@NonNull File from, @NonNull File to) throws IOException
  {
    try
    {
      JSONObject a = new JSONObject(readText(from));
      JSONObject b = to.isFile() ? new JSONObject(readText(to)) : new JSONObject();
      java.util.Iterator<String> keys = a.keys();
      while (keys.hasNext())
      {
        String k = keys.next();
        JSONObject av = a.optJSONObject(k);
        JSONObject bv = b.optJSONObject(k);
        if (bv == null)
          b.put(k, a.get(k));
        else if (av != null)
        {
          java.util.Iterator<String> ik = av.keys();
          while (ik.hasNext())
          {
            String key = ik.next();
            if (!bv.has(key))
              bv.put(key, av.get(key));
          }
        }
      }
      writeAtomic(to, b.toString());
    }
    catch (org.json.JSONException e)
    {
      throw new IOException(e);
    }
  }

  public static boolean enabled(@NonNull Context c)
  {
    return MotoPersistentData.isActive(c);
  }

  // --------------------------------------------------------------- paths

  @NonNull
  public static File internalDir(@NonNull Context c, @NonNull Category cat)
  {
    return new File(c.getApplicationContext().getFilesDir(), cat.key);
  }

  /// Human label of where a category lives: the real path of the folder the rider chose (also when its card is
  /// out, so the rider sees which one), otherwise "Internal app storage (maps)".
  @NonNull
  public static String displayPath(@NonNull Context c, @NonNull Category cat)
  {
    File cfg = configuredDir(c, cat);
    if (cfg == null)
      return MotoI18n.t("Internal app storage") + " (" + cat.key + ")";
    return cfg.getAbsolutePath();
  }

  /// The folder the rider explicitly chose for this category; null means internal app storage (also whenever file
  /// access is off). Never a default: nothing outside the app is used until the rider picks it.
  @Nullable
  public static File configuredDir(@NonNull Context c, @NonNull Category cat)
  {
    if (!enabled(c))
      return null;
    String saved = prefs(c).getString(cat.key, null);
    return saved == null || saved.isEmpty() ? null : new File(saved);
  }

  public static boolean isCustom(@NonNull Context c, @NonNull Category cat)
  {
    return configuredDir(c, cat) != null;
  }

  /// The folder in use right now. Maps and voices fall back to the internal copy while their SD card is out.
  @NonNull
  public static File dir(@NonNull Context c, @NonNull Category cat)
  {
    File cfg = configuredDir(c, cat);
    if (cfg == null)
      return internalDir(c, cat);
    if (cat.isLive() && isUnmounted(c, cat))
      return internalDir(c, cat);
    return cfg;
  }

  /// True when the configured folder is on a removable volume that is not mounted (card taken out).
  public static boolean isUnmounted(@NonNull Context c, @NonNull Category cat)
  {
    File cfg = configuredDir(c, cat);
    if (cfg == null)
      return false;
    Matcher m = VOLUME.matcher(cfg.getAbsolutePath());
    if (!m.matches())
      return false;
    String vol = m.group(1);
    if ("emulated".equals(vol) || "self".equals(vol))
      return false;
    File mountRoot = new File("/storage/" + vol);
    if (!mountRoot.exists())
      return true;
    try
    {
      return !Environment.MEDIA_MOUNTED.equals(Environment.getExternalStorageState(cfg));
    }
    catch (RuntimeException e)
    {
      return false;
    }
  }

  private static SharedPreferences prefs(@NonNull Context c)
  {
    return c.getApplicationContext().getSharedPreferences(PREFS, Context.MODE_PRIVATE);
  }

  private static void persistPath(@NonNull Context c, @NonNull Category cat, @NonNull File dir)
  {
    prefs(c).edit().putString(cat.key, dir.getAbsolutePath()).commit();
  }

  /// Turns a folder picked with the system tree picker into a real path ("primary:", "home:", "raw:" or an SD volume).
  @Nullable
  public static File resolveTreeUri(@NonNull Context c, @NonNull Uri tree)
  {
    String id;
    try
    {
      id = DocumentsContract.getTreeDocumentId(tree);
    }
    catch (RuntimeException e)
    {
      return null;
    }
    if (id == null)
      return null;
    int colon = id.indexOf(':');
    String vol = colon < 0 ? id : id.substring(0, colon);
    String rel = colon < 0 ? "" : id.substring(colon + 1);
    File base;
    switch (vol)
    {
    case "primary": base = Environment.getExternalStorageDirectory(); break;
    case "home": base = Environment.getExternalStoragePublicDirectory(Environment.DIRECTORY_DOCUMENTS); break;
    case "raw": return rel.isEmpty() ? null : new File(rel);
    default: base = volumeRoot(c, vol);
    }
    if (base == null)
      return null;
    return rel.isEmpty() ? base : new File(base, rel);
  }

  @NonNull
  private static File volumeRoot(@NonNull Context c, @NonNull String vol)
  {
    File[] dirs = c.getExternalFilesDirs(null);
    if (dirs != null)
      for (File d : dirs)
      {
        if (d == null)
          continue;
        String p = d.getAbsolutePath();
        String marker = "/" + vol + "/";
        int i = p.indexOf(marker);
        if (i >= 0)
          return new File(p.substring(0, i + marker.length() - 1));
      }
    return new File("/storage/" + vol);
  }

  // --------------------------------------------------------------- moving

  /// Moves everything of {@code cat} into {@code target} and makes it the new folder. Files that already exist
  /// there with the same size are adopted as they are, so two installs can share one maps/voices folder.
  public static void moveFolderAsync(@NonNull Context c, @NonNull Category cat, @NonNull File target,
                                     @Nullable Progress progress, @Nullable Done done)
  {
    Context app = c.getApplicationContext();
    if (cat == Category.MAPS && IslandPackManager.get(app).anyBusy())
    {
      finish(done, false);
      return;
    }
    EXEC.execute(() -> {
      boolean ok = false;
      try
      {
        File src = dir(app, cat);
        ok = cat.isLive() ? moveCore(app, cat, src, target, progress) : moveBackup(app, cat, target);
        if (ok)
        {
          persistPath(app, cat, target);
          addOwner(target, app.getPackageName());
          afterChange(app, cat);
        }
      }
      catch (RuntimeException e)
      {
        Log.w(TAG, "Move failed for " + cat, e);
      }
      finish(done, ok);
    });
  }

  /// Backup categories (trips, places, plans, maintenance): pointing at a folder first imports what it already
  /// holds (a backup from before a re-install, or a folder shared with the other RYDNEX app) into the live data,
  /// then writes the local data out without replacing populated files, then leaves the old folder.
  private static boolean moveBackup(@NonNull Context app, @NonNull Category cat, @NonNull File target)
  {
    if (!target.isDirectory() && !target.mkdirs())
      return false;
    File old = configuredDir(app, cat);
    String me = app.getPackageName();
    MotoPersistentData.importCategory(app, cat, target);
    persistPath(app, cat, target);
    MotoPersistentData.backupCategory(app, cat, target);
    addOwner(target, me);
    if (old != null && !sameFile(old, target))
    {
      if (!isSharedWithOtherApp(app, cat, old))
        deleteBackupNames(old, cat);
      removeOwner(old, me);
    }
    return true;
  }

  /// Reopens maps when the active maps folder changed (card inserted or removed) since the engine last looked.
  public static void syncRuntimeDirs(@NonNull Context c)
  {
    Context app = c.getApplicationContext();
    EXEC.execute(() -> {
      IslandPackManager packs = IslandPackManager.get(app);
      File now = dir(app, Category.MAPS);
      if (!now.equals(packs.mapsDir()))
        packs.reloadMapsDir();
    });
  }

  private static void afterChange(@NonNull Context c, @NonNull Category cat)
  {
    switch (cat)
    {
    case MAPS: IslandPackManager.get(c).reloadMapsDir(); break;
    case VOICES: MAIN.post(MotoVoices::reload); break;
    case MAINTENANCE: MotoMaintenanceLog.invalidateCache(); MotoPersistentData.backup(c); break;
    default: MotoPersistentData.backup(c);
    }
    MotoStorage.invalidate();
  }

  private static boolean moveCore(@NonNull Context c, @NonNull Category cat, @NonNull File src, @NonNull File dst,
                                  @Nullable Progress progress)
  {
    try
    {
      String s = src.getCanonicalPath();
      String d = dst.getCanonicalPath();
      if (s.equals(d))
        return true;
      if (cat.isLive() && (d.startsWith(s + File.separator) || s.startsWith(d + File.separator)))
        return false;
      if (cat == Category.MAPS)
      {
        // Nothing may hold the old folder open while it is emptied.
        SqlitePoiSearch.get().closeAll();
        ValhallaEngine.close();
      }
      if (!dst.isDirectory() && !dst.mkdirs())
        return false;
      // Another RYDNEX app still uses this folder: copy out, never delete or move its files.
      boolean shared = isSharedWithOtherApp(c, cat, src);
      List<File[]> pairs = new ArrayList<>();
      long total = 0;
      for (File top : roots(cat, src))
        total += collect(top, new File(dst, relative(src, top)), pairs);
      long[] done = {0};
      for (File[] pair : pairs)
      {
        long len = pair[0].length();
        moveFile(pair[0], pair[1], len, done, total, progress, shared);
      }
      String me = c.getPackageName();
      if (shared)
        removeOwner(src, me);
      else if (cat.isLive())
        pruneEmpty(src, false);
      else
        for (File top : roots(cat, src))
          pruneEmpty(top, true);
      if (cat == Category.MAPS)
      {
        //noinspection ResultOfMethodCallIgnored
        new File(src, "world-base.pmtiles").delete();
        //noinspection ResultOfMethodCallIgnored
        new File(src, "world-base.pmtiles.tmp").delete();
      }
      addOwner(dst, me);
      return true;
    }
    catch (IOException e)
    {
      Log.w(TAG, "moveCore " + cat + " failed", e);
      return false;
    }
  }

  @NonNull
  private static List<File> roots(@NonNull Category cat, @NonNull File src)
  {
    List<File> out = new ArrayList<>();
    if (cat.isLive())
    {
      File[] kids = src.listFiles();
      if (kids != null)
        for (File k : kids)
          out.add(k);
      return out;
    }
    for (String n : backupNames(cat))
    {
      File f = new File(src, n);
      if (f.exists())
        out.add(f);
    }
    return out;
  }

  /// Names of the backup items of a non-live category inside its folder (prefixed on Car to isolate from Moto).
  @NonNull
  static String[] backupNames(@NonNull Category cat)
  {
    String p = id.moto.nav.BuildConfig.MOTO_CAR ? "car_" : "";
    switch (cat)
    {
    case TRIPS: return new String[] {p + "trips", p + "trips_files"};
    case PLACES: return new String[] {p + "places"};
    case PLANS: return new String[] {p + "plans"};
    case MAINTENANCE: return new String[] {p + "maintenance"};
    default: return new String[0];
    }
  }

  @NonNull
  private static String relative(@NonNull File base, @NonNull File f)
  {
    return f.getName();
  }

  private static long collect(@NonNull File from, @NonNull File to, @NonNull List<File[]> out)
  {
    String n = from.getName();
    // Partial downloads, ownership markers, and bundled world-base never travel.
    if (n.equals(".dl") || n.equals(OWNERS_FILE) || n.startsWith("world-base")
        || n.endsWith(".tmp") || n.endsWith(".part"))
      return 0;
    if (from.isDirectory())
    {
      long sum = 0;
      File[] kids = from.listFiles();
      if (kids != null)
        for (File k : kids)
          sum += collect(k, new File(to, k.getName()), out);
      return sum;
    }
    if (!from.isFile())
      return 0;
    out.add(new File[] {from, to});
    return from.length();
  }

  private static void moveFile(@NonNull File from, @NonNull File to, long len, @NonNull long[] done, long total,
                               @Nullable Progress progress, boolean copyOnly) throws IOException
  {
    if (from.getName().equals(INSTALLED_FILE))
    {
      // Both apps keep their region metadata: merge instead of replacing.
      File parent = to.getParentFile();
      if (parent != null && !parent.isDirectory() && !parent.mkdirs())
        throw new IOException("mkdirs " + parent);
      mergeInstalled(from, to);
      if (!copyOnly)
        from.delete();
    }
    else if (to.isFile() && to.length() > 0)
    {
      // Already there (shared folder): keep it exactly as it is, never overwrite.
      if (!copyOnly)
        from.delete();
    }
    else
    {
      File parent = to.getParentFile();
      if (parent != null && !parent.isDirectory() && !parent.mkdirs())
        throw new IOException("mkdirs " + parent);
      if (copyOnly || !from.renameTo(to))
      {
        File part = new File(to.getPath() + ".part");
        try (FileInputStream in = new FileInputStream(from); FileOutputStream out = new FileOutputStream(part))
        {
          byte[] buf = new byte[BUFFER];
          int n;
          long copied = 0;
          while ((n = in.read(buf)) > 0)
          {
            out.write(buf, 0, n);
            copied += n;
            if (progress != null && total > 0)
              postProgress(progress, (int) Math.min(99, (done[0] + copied) * 100 / total));
          }
          out.getFD().sync();
        }
        if (!part.renameTo(to))
        {
          part.delete();
          throw new IOException("rename " + part);
        }
        if (!copyOnly)
          from.delete();
      }
    }
    done[0] += len;
    if (progress != null && total > 0)
      postProgress(progress, (int) Math.min(99, done[0] * 100 / total));
  }

  private static void postProgress(@NonNull Progress p, int percent)
  {
    MAIN.post(() -> p.onProgress(percent));
  }

  private static void pruneEmpty(@NonNull File dir, boolean includeSelf)
  {
    File[] kids = dir.listFiles();
    if (kids != null)
      for (File k : kids)
        if (k.isDirectory())
          pruneEmpty(k, true);
    if (includeSelf)
      dir.delete();
  }

  private static void finish(@Nullable Done done, boolean ok)
  {
    if (done != null)
      MAIN.post(() -> done.onDone(ok));
  }

  // ------------------------------------------------------------- contents

  /// What is stored in a category, one row per item (map regions, voices, trips, places, plans, service notes).
  @NonNull
  public static List<Item> describeContents(@NonNull Context c, @NonNull Category cat)
  {
    List<Item> out = new ArrayList<>();
    File dir = dir(c, cat);
    switch (cat)
    {
    case MAPS:
    {
      File[] packs = dir.listFiles((d, n) -> n.endsWith(".pmtiles") && !n.startsWith("world-base"));
      if (packs != null)
      {
        java.util.Arrays.sort(packs);
        java.util.Map<String, PackManifest.Region> regionMap = new java.util.HashMap<>();
        for (PackManifest.Region r : IslandPackManager.get(c).regions())
          regionMap.put(r.id, r);

        java.util.List<String> ids = new ArrayList<>(packs.length);
        java.util.List<List<String>> allEntries = new ArrayList<>(packs.length);
        java.util.Map<String, Integer> refCount = new java.util.HashMap<>();
        for (File p : packs)
        {
          String id = p.getName().substring(0, p.getName().length() - ".pmtiles".length());
          ids.add(id);
          List<String> entries = readManifestLines(new File(dir, id + ".manifest"));
          allEntries.add(entries);
          for (String rel : entries)
            refCount.put(rel, refCount.getOrDefault(rel, 0) + 1);
        }

        File tilesDir = new File(dir, "valhalla_tiles");
        boolean hasTilesDir = tilesDir.isDirectory();
        java.util.Set<String> remainderGiven = new java.util.HashSet<>();
        for (int i = 0; i < packs.length; i++)
        {
          File p = packs[i];
          String id = ids.get(i);
          File mf = new File(dir, id + ".manifest");
          long size = p.length() + new File(dir, id + ".poi.db").length() + mf.length();
          List<String> entries = allEntries.get(i);
          PackManifest.Region region = regionMap.get(id);
          if (!entries.isEmpty())
          {
            for (String rel : entries)
            {
              File tf = new File(tilesDir, rel);
              long len = tf.isFile() ? tf.length() : 0L;
              int refs = Math.max(1, refCount.getOrDefault(rel, 1));
              long share = len / refs;
              long rem = len % refs;
              if (rem > 0 && remainderGiven.add(rel))
                share += rem;
              size += share;
            }
          }
          else if (region != null && hasTilesDir)
          {
            PackManifest.Asset v = region.asset(PackManifest.KIND_VALHALLA);
            if (v != null)
              size += v.unpackedSize;
          }
          String displayName = (region != null && region.name != null && !region.name.isEmpty())
                                   ? region.name
                                   : prettify(id);
          out.add(new Item(displayName, MotoStorage.format(size)));
        }
      }
      break;
    }
    case VOICES:
    {
      File[] voices = dir.listFiles(File::isDirectory);
      if (voices != null)
      {
        java.util.Arrays.sort(voices);
        for (File v : voices)
        {
          MotoVoices.Voice known = MotoVoices.find(v.getName());
          out.add(new Item(known != null ? known.name : v.getName(), MotoStorage.format(sizeOf(v))));
        }
      }
      break;
    }
    case TRIPS:
    {
      File ext = c.getApplicationContext().getExternalFilesDir(null);
      File tracks = ext != null ? new File(ext, "organicmaps_trips") : new File(c.getFilesDir(), "trips");
      File[] files = tracks.listFiles();
      int n = files == null ? 0 : files.length;
      if (n > 0)
        out.add(new Item(n + (n == 1 ? MotoI18n.t(" trip") : MotoI18n.t(" trips")),
                         MotoStorage.format(sizeOf(tracks))));
      break;
    }
    case PLACES:
      for (MotoPlaces.Place p : MotoPlaces.load(c))
        out.add(new Item(p.nickname, p.title));
      break;
    case PLANS:
      for (MotoTripPlans.Plan p : MotoTripPlans.load(c))
        out.add(new Item(p.name, ""));
      break;
    case MAINTENANCE:
    {
      int oil = 0;
      int fuel = 0;
      int service = 0;
      for (MotoMaintenanceLog.Entry e : MotoMaintenanceLog.load(c))
      {
        if (e.type == MotoMaintenanceLog.Type.OIL)
          oil++;
        else if (e.type == MotoMaintenanceLog.Type.FUEL)
          fuel++;
        else
          service++;
      }
      if (oil > 0)
        out.add(new Item(MotoI18n.t("Oil Change"), String.valueOf(oil)));
      if (fuel > 0)
        out.add(new Item(MotoI18n.t("Refuel"), String.valueOf(fuel)));
      if (service > 0)
        out.add(new Item(MotoI18n.t("Service Note"), String.valueOf(service)));
      break;
    }
    }
    return out;
  }

  @NonNull
  private static List<String> readManifestLines(@NonNull File manifest)
  {
    if (!manifest.isFile())
      return java.util.Collections.emptyList();
    java.util.LinkedHashSet<String> lines = new java.util.LinkedHashSet<>();
    try (java.io.BufferedReader br = new java.io.BufferedReader(
             new java.io.InputStreamReader(new FileInputStream(manifest), java.nio.charset.StandardCharsets.UTF_8)))
    {
      String line;
      while ((line = br.readLine()) != null)
      {
        String trimmed = line.trim();
        if (!trimmed.isEmpty())
          lines.add(trimmed);
      }
    }
    catch (IOException ignored)
    {
    }
    return new ArrayList<>(lines);
  }

  @NonNull
  private static String prettify(@NonNull String id)
  {
    String s = id.replace('_', ' ').replace('-', ' ').trim();
    if (s.isEmpty())
      return id;
    StringBuilder sb = new StringBuilder();
    for (String w : s.split(" "))
    {
      if (w.isEmpty())
        continue;
      if (sb.length() > 0)
        sb.append(' ');
      sb.append(w.substring(0, 1).toUpperCase(Locale.ROOT)).append(w.substring(1));
    }
    return sb.toString();
  }

  public static long sizeOf(@NonNull File f)
  {
    if (f.isFile())
    {
      String n = f.getName();
      if (n.equals(OWNERS_FILE) || n.startsWith("world-base"))
        return 0;
      if (n.equals(".installed.json") && f.length() <= 4L)
        return 0;
      return f.length();
    }
    long sum = 0;
    File[] kids = f.listFiles();
    if (kids != null)
      for (File k : kids)
        sum += sizeOf(k);
    return sum;
  }

  /// Size of the data of one category in its active folder.
  public static long sizeOfCategory(@NonNull Context c, @NonNull Category cat)
  {
    File dir = dir(c, cat);
    if (cat.isLive())
      return sizeOf(dir);
    File custom = configuredDir(c, cat);
    long sum = 0;
    if (custom != null)
    {
      for (String n : backupNames(cat))
        sum += sizeOf(new File(custom, n));
      return sum;
    }
    // Internal: the preference file(s) plus, for trips, the recorded tracks.
    File prefs = new File(c.getFilesDir().getParentFile(), "shared_prefs");
    switch (cat)
    {
    case TRIPS:
      File ext = c.getApplicationContext().getExternalFilesDir(null);
      sum += sizeOf(new File(prefs, "moto_trips.xml"));
      sum += sizeOf(ext != null ? new File(ext, "organicmaps_trips") : new File(c.getFilesDir(), "trips"));
      break;
    case PLACES: sum += sizeOf(new File(prefs, "moto_places.xml")); break;
    case PLANS: sum += sizeOf(new File(prefs, "moto_plans.xml")); break;
    default: sum += sizeOf(new File(prefs, "moto_maintenance.xml")); break;
    }
    return sum;
  }

  // ---------------------------------------------------------------- clear

  /// Empties a category: its folder and the app's own state, then reloads whatever used it.
  public static void clearCategoryAsync(@NonNull Context c, @NonNull Category cat, @Nullable Done done)
  {
    Context app = c.getApplicationContext();
    if (cat == Category.MAPS && IslandPackManager.get(app).anyBusy())
    {
      finish(done, false);
      return;
    }
    EXEC.execute(() -> {
      boolean ok = true;
      try
      {
        File dir = dir(app, cat);
        switch (cat)
        {
        case MAPS:
          SqlitePoiSearch.get().closeAll();
          ValhallaEngine.close();
          clearLiveFolder(app, cat, dir);
          //noinspection ResultOfMethodCallIgnored
          new File(dir, "world-base.pmtiles").delete();
          //noinspection ResultOfMethodCallIgnored
          new File(dir, "world-base.pmtiles.tmp").delete();
          IslandPackManager.get(app).reloadMapsDir();
          break;
        case VOICES:
          clearLiveFolder(app, cat, dir);
          MAIN.post(MotoVoices::reload);
          break;
        case TRIPS:
          app.getSharedPreferences("moto_trips", Context.MODE_PRIVATE).edit().clear().commit();
          File ext = app.getExternalFilesDir(null);
          deleteChildren(ext != null ? new File(ext, "organicmaps_trips") : new File(app.getFilesDir(), "trips"));
          wipeBackupFolder(app, cat);
          break;
        case PLACES:
          app.getSharedPreferences("moto_places", Context.MODE_PRIVATE).edit().clear().commit();
          wipeBackupFolder(app, cat);
          break;
        case PLANS:
          app.getSharedPreferences("moto_plans", Context.MODE_PRIVATE).edit().clear().commit();
          wipeBackupFolder(app, cat);
          break;
        case MAINTENANCE:
          MotoMaintenanceLog.clearAll(app);
          wipeBackupFolder(app, cat);
          MotoMaintenanceLog.invalidateCache();
          break;
        }
      }
      catch (RuntimeException e)
      {
        Log.w(TAG, "clear " + cat + " failed", e);
        ok = false;
      }
      MotoStorage.invalidate();
      finish(done, ok);
    });
  }

  /// Maps/voices "Delete data". A folder another RYDNEX app also uses is never touched: this app only unlinks
  /// itself (back to internal app storage) and starts over there, so the sibling keeps every file.
  private static void clearLiveFolder(@NonNull Context app, @NonNull Category cat, @NonNull File dir)
  {
    String me = app.getPackageName();
    File custom = configuredDir(app, cat);
    if (custom == null || isUnmounted(app, cat))
    {
      deleteChildren(internalDir(app, cat));
      return;
    }
    if (isSharedWithOtherApp(app, cat, custom))
    {
      removeOwner(custom, me);
      prefs(app).edit().remove(cat.key).commit();
      deleteChildren(internalDir(app, cat));
      return;
    }
    deleteChildren(custom);
    addOwner(custom, me);
  }

  /// Backup categories: the folder's files go only when no other RYDNEX app uses it; otherwise this app just
  /// unlinks itself back to internal storage.
  private static void wipeBackupFolder(@NonNull Context app, @NonNull Category cat)
  {
    File custom = configuredDir(app, cat);
    if (custom == null || isUnmounted(app, cat))
      return;
    if (isSharedWithOtherApp(app, cat, custom))
    {
      removeOwner(custom, app.getPackageName());
      prefs(app).edit().remove(cat.key).commit();
      return;
    }
    deleteBackupNames(custom, cat);
  }

  private static boolean sameFile(@NonNull File a, @NonNull File b)
  {
    try
    {
      return a.getCanonicalPath().equals(b.getCanonicalPath());
    }
    catch (IOException e)
    {
      return a.equals(b);
    }
  }

  private static void deleteBackupNames(@NonNull File dir, @NonNull Category cat)
  {
    for (String n : backupNames(cat))
      deleteTree(new File(dir, n));
  }

  private static void deleteChildren(@NonNull File dir)
  {
    File[] kids = dir.listFiles();
    if (kids != null)
      for (File k : kids)
        deleteTree(k);
  }

  private static void deleteTree(@NonNull File f)
  {
    if (f.isDirectory())
      deleteChildren(f);
    //noinspection ResultOfMethodCallIgnored
    f.delete();
  }
}

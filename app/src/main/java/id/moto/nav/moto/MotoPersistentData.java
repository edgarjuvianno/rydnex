package id.moto.nav.moto;

import android.content.Context;
import android.content.SharedPreferences;
import android.util.Log;
import android.util.Xml;
import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import java.io.File;
import java.io.FileInputStream;
import java.io.FileOutputStream;
import java.io.IOException;
import java.util.HashSet;
import java.util.Set;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import org.json.JSONArray;
import org.json.JSONException;
import org.json.JSONObject;
import org.xmlpull.v1.XmlPullParser;
import org.xmlpull.v1.XmlPullParserException;

/**
 * Optional external copies of trips, places, trip plans and the maintenance log.
 *
 * Nothing is written outside the app unless the rider explicitly picked a folder for that category (Settings ->
 * Data folder locations -> Actions -> Move folder). Only those categories are mirrored to their folder, and picking a
 * folder that already holds a backup (after a re-install, or a folder shared with the other RYDNEX app) imports it
 * straight into the live preferences without clobbering what is already there.
 */
public final class MotoPersistentData
{
  private static final String TAG = "MotoPersistentData";

  private static final String PREFS_TRIPS = "moto_trips";
  private static final String PREFS_MAINTENANCE = "moto_maintenance";
  private static final String PREFS_PLANS = "moto_plans";
  private static final String PREFS_PLACES = "moto_places";
  private static final String TRIPS_SUBDIR = "organicmaps_trips";

  private static final ExecutorService BACKUP_EXECUTOR = Executors.newSingleThreadExecutor();
  private static final Object LOCK = new Object();

  private MotoPersistentData() {}

  /// True whenever the OS file access is granted.
  public static boolean isActive(@NonNull Context context)
  {
    return MotoSetup.granted(context, MotoSetup.Feature.PERSISTENT_DATA);
  }

  /// Mirrors every category that has a rider-chosen folder; categories without one stay internal.
  public static void backup(@NonNull Context context)
  {
    if (!isActive(context))
      return;
    Context app = context.getApplicationContext();
    BACKUP_EXECUTOR.execute(() -> {
      for (MotoDataFolders.Category cat : MotoDataFolders.Category.values())
      {
        if (cat.isLive())
          continue;
        File dir = MotoDataFolders.configuredDir(app, cat);
        if (dir != null && !MotoDataFolders.isUnmounted(app, cat))
          backupCategory(app, cat, dir);
      }
    });
  }

  @NonNull
  private static String backupPrefix()
  {
    return id.moto.nav.BuildConfig.MOTO_CAR ? "car_" : "";
  }

  /// Writes one category's data to {@code dir} (never replacing a populated backup file with empty data).
  static void backupCategory(@NonNull Context context, @NonNull MotoDataFolders.Category cat, @NonNull File dir)
  {
    synchronized (LOCK)
    {
      String p = backupPrefix();
      switch (cat)
      {
      case TRIPS:
        copyPrefsFile(context, PREFS_TRIPS, new File(dir, p + "trips"));
        File tracks = tripsDir(context);
        if (tracks.isDirectory())
          copyDirectory(tracks, new File(dir, p + "trips_files"), false);
        break;
      case PLACES: copyPrefsFile(context, PREFS_PLACES, new File(dir, p + "places")); break;
      case PLANS: copyPrefsFile(context, PREFS_PLANS, new File(dir, p + "plans")); break;
      case MAINTENANCE: copyPrefsFile(context, PREFS_MAINTENANCE, new File(dir, p + "maintenance")); break;
      default: break;
      }
    }
  }

  /// Pulls the backup found in {@code dir} into the live data: empty live data is replaced, lists present on both
  /// sides are merged (local entries first), track files never overwrite existing ones. Blocking; call off main.
  static void importCategory(@NonNull Context context, @NonNull MotoDataFolders.Category cat, @NonNull File dir)
  {
    synchronized (LOCK)
    {
      String p = backupPrefix();
      switch (cat)
      {
      case TRIPS:
        importPrefs(context, PREFS_TRIPS, new File(dir, p + "trips"));
        File files = new File(dir, p + "trips_files");
        if (files.isDirectory())
          copyDirectory(files, tripsDir(context), false);
        break;
      case PLACES: importPrefs(context, PREFS_PLACES, new File(dir, p + "places")); break;
      case PLANS: importPrefs(context, PREFS_PLANS, new File(dir, p + "plans")); break;
      case MAINTENANCE:
        importPrefs(context, PREFS_MAINTENANCE, new File(dir, p + "maintenance"));
        MotoMaintenanceLog.invalidateCache();
        break;
      default: break;
      }
    }
  }

  @NonNull
  private static File tripsDir(@NonNull Context context)
  {
    File ext = context.getApplicationContext().getExternalFilesDir(null);
    return ext != null ? new File(ext, TRIPS_SUBDIR) : new File(context.getFilesDir(), "trips");
  }

  // ----------------------------------------------------------- prefs xml

  private static File prefsFile(@NonNull Context context, @NonNull String name)
  {
    File appDir = context.getFilesDir().getParentFile();
    return new File(new File(appDir, "shared_prefs"), name + ".xml");
  }

  /// A prefs file only counts as holding data when it stores at least one JSON object; empty "[]" lists or no
  /// file at all neither block an import nor may they replace an existing backup.
  static boolean isPrefsMeaningfullyPopulated(@NonNull File prefsXml)
  {
    if (!prefsXml.isFile() || prefsXml.length() == 0 || prefsXml.length() > 4L * 1024 * 1024)
      return false;
    try (FileInputStream in = new FileInputStream(prefsXml))
    {
      java.io.ByteArrayOutputStream out = new java.io.ByteArrayOutputStream();
      byte[] buf = new byte[8192];
      int n;
      while ((n = in.read(buf)) > 0)
        out.write(buf, 0, n);
      return new String(out.toByteArray(), java.nio.charset.StandardCharsets.UTF_8).contains("{");
    }
    catch (IOException e)
    {
      return false;
    }
  }

  private static void copyPrefsFile(@NonNull Context context, @NonNull String name, @NonNull File dest)
  {
    File src = prefsFile(context, name);
    if (!src.isFile())
      return;
    if (!isPrefsMeaningfullyPopulated(src) && isPrefsMeaningfullyPopulated(dest))
      return;
    copyFile(src, dest);
  }

  /// Parses a SharedPreferences xml file into a typed map: String/Integer/Long/Float/Boolean/Set<String>.
  @Nullable
  private static java.util.Map<String, Object> readPrefsXml(@NonNull File xml)
  {
    java.util.Map<String, Object> out = new java.util.LinkedHashMap<>();
    try (FileInputStream in = new FileInputStream(xml))
    {
      XmlPullParser p = Xml.newPullParser();
      p.setInput(in, "UTF-8");
      int ev = p.getEventType();
      String setName = null;
      Set<String> set = null;
      while (ev != XmlPullParser.END_DOCUMENT)
      {
        if (ev == XmlPullParser.START_TAG)
        {
          String tag = p.getName();
          String name = p.getAttributeValue(null, "name");
          String value = p.getAttributeValue(null, "value");
          switch (tag)
          {
          case "string":
            if (set != null)
              set.add(p.nextText());
            else if (name != null)
              out.put(name, p.nextText());
            break;
          case "int": if (name != null && value != null) out.put(name, Integer.valueOf(value)); break;
          case "long": if (name != null && value != null) out.put(name, Long.valueOf(value)); break;
          case "float": if (name != null && value != null) out.put(name, Float.valueOf(value)); break;
          case "boolean": if (name != null && value != null) out.put(name, Boolean.valueOf(value)); break;
          case "set":
            setName = name;
            set = new HashSet<>();
            break;
          default: break;
          }
        }
        else if (ev == XmlPullParser.END_TAG && "set".equals(p.getName()) && set != null)
        {
          if (setName != null)
            out.put(setName, set);
          set = null;
          setName = null;
        }
        ev = p.next();
      }
      return out;
    }
    catch (IOException | XmlPullParserException | NumberFormatException e)
    {
      Log.w(TAG, "Cannot read " + xml, e);
      return null;
    }
  }

  /// Imports a backup prefs file into the live preferences (commit, so it is visible at once).
  private static void importPrefs(@NonNull Context context, @NonNull String name, @NonNull File backupXml)
  {
    if (!backupXml.isFile())
      return;
    java.util.Map<String, Object> incoming = readPrefsXml(backupXml);
    if (incoming == null || incoming.isEmpty())
      return;
    SharedPreferences live = context.getApplicationContext().getSharedPreferences(name, Context.MODE_PRIVATE);
    SharedPreferences.Editor ed = live.edit();
    for (java.util.Map.Entry<String, Object> e : incoming.entrySet())
    {
      String key = e.getKey();
      Object val = e.getValue();
      if (!live.contains(key))
      {
        put(ed, key, val);
        continue;
      }
      Object cur = live.getAll().get(key);
      if (cur instanceof String && val instanceof String)
      {
        String merged = mergeJsonLists((String) cur, (String) val);
        if (merged != null)
          ed.putString(key, merged);
      }
      // Anything else (settings): what is already here stays.
    }
    ed.commit();
  }

  private static void put(@NonNull SharedPreferences.Editor ed, @NonNull String key, @NonNull Object v)
  {
    if (v instanceof String) ed.putString(key, (String) v);
    else if (v instanceof Integer) ed.putInt(key, (Integer) v);
    else if (v instanceof Long) ed.putLong(key, (Long) v);
    else if (v instanceof Float) ed.putFloat(key, (Float) v);
    else if (v instanceof Boolean) ed.putBoolean(key, (Boolean) v);
    else if (v instanceof Set)
    {
      @SuppressWarnings("unchecked") Set<String> s = (Set<String>) v;
      ed.putStringSet(key, s);
    }
  }

  @NonNull
  private static String itemIdentityKey(@NonNull Object item)
  {
    if (item instanceof JSONObject)
    {
      JSONObject o = (JSONObject) item;
      String id = o.optString("id", "");
      if (!id.isEmpty())
        return "id:" + id;
      if (o.has("s"))
        return "s:" + o.opt("s");
      if (o.has("nickname") && o.has("lat") && o.has("lon"))
        return "place:" + o.optString("nickname") + "|" + o.opt("lat") + "|" + o.opt("lon");
      String name = o.optString("name", "");
      if (!name.isEmpty())
        return "name:" + name;
    }
    return String.valueOf(item);
  }

  /// Union of two JSON arrays (local entries first, then the backup entries not present yet); null when either
  /// value is not a JSON array.
  @Nullable
  private static String mergeJsonLists(@NonNull String local, @NonNull String backup)
  {
    String l = local.trim();
    String b = backup.trim();
    if (!l.startsWith("[") || !b.startsWith("["))
      return null;
    try
    {
      JSONArray a = new JSONArray(l);
      JSONArray c = new JSONArray(b);
      Set<String> seen = new HashSet<>();
      for (int i = 0; i < a.length(); i++)
        seen.add(itemIdentityKey(a.get(i)));
      boolean changed = false;
      for (int i = 0; i < c.length(); i++)
        if (seen.add(itemIdentityKey(c.get(i))))
        {
          a.put(c.get(i));
          changed = true;
        }
      return changed ? a.toString() : null;
    }
    catch (JSONException e)
    {
      return null;
    }
  }

  // ------------------------------------------------------------- copying

  private static void copyDirectory(@NonNull File srcDir, @NonNull File dstDir, boolean overwrite)
  {
    if (!srcDir.isDirectory() || (!dstDir.isDirectory() && !dstDir.mkdirs()))
      return;
    File[] files = srcDir.listFiles();
    if (files == null)
      return;
    for (File f : files)
    {
      File to = new File(dstDir, f.getName());
      if (f.isDirectory())
        copyDirectory(f, to, overwrite);
      else if (overwrite || !to.exists() || to.length() == 0)
        copyFile(f, to);
    }
  }

  private static void copyFile(@NonNull File src, @NonNull File dst)
  {
    if (!src.isFile())
      return;
    File parent = dst.getParentFile();
    if (parent != null && !parent.isDirectory() && !parent.mkdirs())
      return;
    File part = new File(dst.getPath() + ".part");
    try (FileInputStream in = new FileInputStream(src); FileOutputStream out = new FileOutputStream(part))
    {
      byte[] buf = new byte[64 * 1024];
      int n;
      while ((n = in.read(buf)) > 0)
        out.write(buf, 0, n);
      out.getFD().sync();
    }
    catch (IOException e)
    {
      Log.e(TAG, "Failed to copy " + src, e);
      part.delete();
      return;
    }
    if (!part.renameTo(dst))
      part.delete();
  }
}

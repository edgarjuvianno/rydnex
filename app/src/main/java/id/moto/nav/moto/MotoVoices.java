package id.moto.nav.moto;

import android.content.Context;
import android.os.Handler;
import android.os.Looper;
import android.util.Log;
import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import java.io.File;
import java.io.FileOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.net.HttpURLConnection;
import java.net.URL;
import java.util.Arrays;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

public final class MotoVoices
{
  public static final class Voice
  {
    public final String lang;
    public final String id;
    public final String name;
    public final String description;

    Voice(String lang, String id, String name, String description)
    {
      this.lang = lang;
      this.id = id;
      this.name = name;
      this.description = description;
    }

    @NonNull
    String repo()
    {
      return "https://huggingface.co/csukuangfj/vits-piper-" + lang + "-" + id + "/resolve/main/";
    }

    @NonNull
    String modelFile()
    {
      return lang + "-" + id + ".onnx";
    }

    /// The language code of the turn instructions this voice reads, as the core names it.
    @NonNull
    String code()
    {
      return lang.substring(0, 2);
    }
  }

  public interface Listener
  {
    void onVoicesChanged();
  }

  public static final List<Voice> CATALOG = Arrays.asList(
      new Voice("en_US", "amy-medium", "Amy", "Female · warm and friendly"),
      new Voice("en_US", "lessac-medium", "Lessac", "Female · clear and neutral"),
      new Voice("en_US", "kristin-medium", "Kristin", "Female · bright"),
      new Voice("en_US", "hfc_female-medium", "HFC Female", "Female · natural"),
      new Voice("en_US", "ryan-medium", "Ryan", "Male · calm"),
      new Voice("en_US", "joe-medium", "Joe", "Male · relaxed"),
      new Voice("en_US", "john-medium", "John", "Male · deep"),
      new Voice("en_US", "hfc_male-medium", "HFC Male", "Male · natural"),
      new Voice("id_ID", "news_tts-medium", "Bahasa Indonesia", MotoI18n.t("Indonesian · news reader")));

  private static final String TAG = "MotoVoices";
  private static final String PREFS = "moto";
  private static final String KEY_VOICE = "voice_id";
  private static final String KEY_SPEED = "voice_speed";
  private static final ExecutorService EXECUTOR = Executors.newSingleThreadExecutor();
  private static final Map<String, Integer> PROGRESS = new ConcurrentHashMap<>();
  private static final Handler MAIN = new Handler(Looper.getMainLooper());
  @Nullable
  private static Listener sListener;

  private MotoVoices() {}

  public static void setListener(@Nullable Listener listener)
  {
    sListener = listener;
  }

  /// Root folder holding every voice: user-chosen (live direct storage) or internal files/voices.
  @NonNull
  static File voicesRoot(@NonNull Context context)
  {
    return MotoDataFolders.dir(context, MotoDataFolders.Category.VOICES);
  }

  @NonNull
  static File dir(@NonNull Context context, @NonNull Voice v)
  {
    return new File(voicesRoot(context), v.id);
  }

  /// Called after the voices folder moved: reloads the selected voice and refreshes the lists.
  static void reload()
  {
    MotoTtsService.reset();
    MotoTtsPlayer.reload();
    notifyChanged();
  }

  @Nullable
  public static Voice find(@Nullable String id)
  {
    for (Voice v : CATALOG)
      if (v.id.equals(id))
        return v;
    return null;
  }

  public static boolean isInstalled(@NonNull Context context, @NonNull Voice v)
  {
    File d = dir(context, v);
    return new File(d, v.modelFile()).isFile() && new File(d, "tokens.txt").isFile();
  }

  public static int progress(@NonNull Voice v)
  {
    Integer p = PROGRESS.get(v.id);
    return p == null ? -1 : p;
  }

  @Nullable
  public static Voice selected(@NonNull Context context)
  {
    Voice v = find(context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).getString(KEY_VOICE, null));
    return v != null && isInstalled(context, v) ? v : null;
  }

  public static void select(@NonNull Context context, @NonNull Voice v)
  {
    context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit().putString(KEY_VOICE, v.id).apply();
    // The turn instructions follow the voice's language.
    MotoTtsService.reset();
    MotoTtsPlayer.reload();
    notifyChanged();
  }

  public static float speed(@NonNull Context context)
  {
    return context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).getFloat(KEY_SPEED, 1.0f);
  }

  public static void setSpeed(@NonNull Context context, float speed)
  {
    context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit().putFloat(KEY_SPEED, speed).apply();
  }

  public static void delete(@NonNull Context context, @NonNull Voice v)
  {
    boolean wasSelected = selected(context) == v;
    File d = dir(context, v);
    File[] files = d.listFiles();
    if (files != null)
      for (File f : files)
        if (!f.delete())
          Log.w(TAG, "Unable to delete " + f);
    if (!d.delete())
      Log.w(TAG, "Unable to delete " + d);
    if (wasSelected)
    {
      MotoTtsService.reset();
      MotoTtsPlayer.reload();
    }
    notifyChanged();
  }

  public static void download(@NonNull Context context, @NonNull Voice v)
  {
    if (PROGRESS.containsKey(v.id))
      return;
    Context app = context.getApplicationContext();
    PROGRESS.put(v.id, 0);
    notifyChanged();
    EXECUTOR.execute(() -> {
      File d = dir(app, v);
      try
      {
        if (!d.exists() && !d.mkdirs())
          throw new IOException("mkdirs " + d);
        fetch(v.repo() + "tokens.txt", new File(d, "tokens.txt"), null);
        fetch(v.repo() + v.modelFile(), new File(d, v.modelFile()), p -> {
          PROGRESS.put(v.id, p);
          notifyChanged();
        });
        PROGRESS.remove(v.id);
        if (selected(app) == null)
          select(app, v);
        else
          notifyChanged();
      }
      catch (IOException e)
      {
        Log.w(TAG, "Download failed for " + v.id, e);
        PROGRESS.remove(v.id);
        new File(d, v.modelFile()).delete();
        MAIN.post(() -> android.widget.Toast.makeText(app, MotoI18n.t("Download failed. Check your connection."),
                                                      android.widget.Toast.LENGTH_SHORT).show());
        notifyChanged();
      }
    });
  }

  private interface ProgressSink
  {
    void onProgress(int percent);
  }

  private static void fetch(@NonNull String url, @NonNull File target, @Nullable ProgressSink sink) throws IOException
  {
    File tmp = new File(target.getPath() + ".part");
    HttpURLConnection c = (HttpURLConnection) new URL(url).openConnection();
    c.setInstanceFollowRedirects(true);
    c.setConnectTimeout(15000);
    c.setReadTimeout(30000);
    int code = c.getResponseCode();
    if (code / 100 == 3)
    {
      String next = c.getHeaderField("Location");
      c.disconnect();
      if (next == null)
        throw new IOException("Redirect without location");
      c = (HttpURLConnection) new URL(new URL(url), next).openConnection();
      c.setConnectTimeout(15000);
      c.setReadTimeout(30000);
      code = c.getResponseCode();
    }
    if (code != 200)
      throw new IOException("HTTP " + code + " for " + url);
    long total = c.getContentLengthLong();
    long done = 0;
    int last = -1;
    try (InputStream in = c.getInputStream(); OutputStream out = new FileOutputStream(tmp))
    {
      byte[] buf = new byte[65536];
      int n;
      while ((n = in.read(buf)) > 0)
      {
        out.write(buf, 0, n);
        done += n;
        if (sink != null && total > 0)
        {
          int p = (int) (done * 100 / total);
          if (p != last)
          {
            last = p;
            sink.onProgress(p);
          }
        }
      }
    }
    finally
    {
      c.disconnect();
    }
    if (!tmp.renameTo(target))
      throw new IOException("rename " + tmp);
  }

  private static void notifyChanged()
  {
    MAIN.post(() -> {
      Listener l = sListener;
      if (l != null)
        l.onVoicesChanged();
    });
  }
}

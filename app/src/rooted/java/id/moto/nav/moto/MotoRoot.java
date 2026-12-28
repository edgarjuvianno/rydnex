package id.moto.nav.moto;

import android.os.Handler;
import android.os.Looper;
import android.os.SystemClock;
import android.util.Log;
import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import id.moto.nav.BuildConfig;
import java.io.BufferedReader;
import java.io.DataOutputStream;
import java.io.InputStreamReader;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;

public final class MotoRoot
{
  private static final String TAG = "MotoRoot";
  private static final ExecutorService EXECUTOR = Executors.newSingleThreadExecutor();
  private static final long CACHE_TTL_MS = 5 * 60 * 1000L;

  public interface Callback
  {
    void onResult(boolean granted);
  }

  private static final Object LOCK = new Object();
  private static final List<Callback> sPending = new ArrayList<>();
  @Nullable
  private static volatile Boolean sGranted;
  private static volatile long sCheckedAtMs;
  private static boolean sInFlight;

  private MotoRoot() {}

  public static void bringMainToFront(@NonNull String pkg)
  {
    run("am start -n " + pkg + "/id.moto.nav.MotoMainActivity");
  }

  public static void setHeadsUpEnabled(boolean hidePopups)
  {
    run("settings put global heads_up_notifications_enabled " + (hidePopups ? 0 : 1));
  }

  @NonNull
  public static String runSync(@NonNull String command)
  {
    if (!BuildConfig.MOTO_ROOTED)
      return "no root access";
    try
    {
      Process p = Runtime.getRuntime().exec(new String[] {"su", "-c", command + " 2>&1"});
      StringBuilder sb = new StringBuilder();
      Thread reader = new Thread(() -> {
        try (BufferedReader r = new BufferedReader(new InputStreamReader(p.getInputStream())))
        {
          String line;
          while ((line = r.readLine()) != null)
          {
            synchronized (sb)
            {
              sb.append(line).append('\n');
            }
          }
        }
        catch (Exception ignored)
        {
        }
      });
      reader.start();
      boolean finished = waitForProcess(p, 180);
      if (!finished)
        p.destroy();
      reader.join(5000);
      if (!finished)
        return "no root access";
      String out;
      synchronized (sb)
      {
        out = sb.toString();
      }
      Log.i(TAG, command + " -> " + out.trim());
      return out;
    }
    catch (Exception e)
    {
      Log.w(TAG, "Root command failed", e);
      return "no root access";
    }
  }

  public static void check(@NonNull Callback callback)
  {
    request(callback, false);
  }

  public static void recheck(@NonNull Callback callback)
  {
    request(callback, true);
  }

  private static void request(@NonNull Callback callback, boolean force)
  {
    Handler main = new Handler(Looper.getMainLooper());
    if (!BuildConfig.MOTO_ROOTED)
    {
      main.post(() -> callback.onResult(false));
      return;
    }

    synchronized (LOCK)
    {
      if (sInFlight)
      {
        sPending.add(callback);
        return;
      }
      Boolean cached = sGranted;
      boolean fresh = cached != null && SystemClock.uptimeMillis() - sCheckedAtMs < CACHE_TTL_MS;
      if (fresh && (!force || cached == Boolean.TRUE))
      {
        main.post(() -> callback.onResult(cached));
        return;
      }
      sInFlight = true;
      sPending.add(callback);
    }

    EXECUTOR.execute(() -> {
      boolean ok = probe();
      List<Callback> pending;
      synchronized (LOCK)
      {
        sGranted = ok;
        sCheckedAtMs = SystemClock.uptimeMillis();
        sInFlight = false;
        pending = new ArrayList<>(sPending);
        sPending.clear();
      }
      for (Callback cb : pending)
        main.post(() -> cb.onResult(ok));
    });
  }

  private static boolean probe()
  {
    try
    {
      Process p = Runtime.getRuntime().exec(new String[] {"su", "-c", "id -u"});
      if (!waitForProcess(p, 20))
      {
        p.destroy();
        return false;
      }
      String line;
      try (BufferedReader r = new BufferedReader(new InputStreamReader(p.getInputStream())))
      {
        line = r.readLine();
      }
      return p.exitValue() == 0 && line != null && line.trim().equals("0");
    }
    catch (Exception e)
    {
      Log.i(TAG, "No root: " + e.getMessage());
      return false;
    }
  }

  public static void run(@NonNull String... commands)
  {
    if (!BuildConfig.MOTO_ROOTED)
      return;
    EXECUTOR.execute(() -> {
      try
      {
        Process p = Runtime.getRuntime().exec("su");
        StringBuilder sb = new StringBuilder();
        Thread reader = new Thread(() -> {
          try (BufferedReader r = new BufferedReader(new InputStreamReader(p.getInputStream())))
          {
            String line;
            while ((line = r.readLine()) != null)
            {
              synchronized (sb)
              {
                sb.append(line).append('\n');
              }
            }
          }
          catch (Exception ignored)
          {
          }
        });
        reader.start();
        try (DataOutputStream out = new DataOutputStream(p.getOutputStream()))
        {
          for (String c : commands)
            out.writeBytes(c + "\n");
          out.writeBytes("exit\n");
          out.flush();
        }
        boolean finished = waitForProcess(p, 30);
        if (!finished)
          p.destroy();
        reader.join(5000);
        String output;
        synchronized (sb)
        {
          output = sb.toString().trim();
        }
        Log.i(TAG, "su " + (finished ? "exit " + p.exitValue() : "timeout")
                   + " for " + String.join("; ", commands) + (output.isEmpty() ? "" : " output: " + output));
      }
      catch (Exception e)
      {
        Log.w(TAG, "Root command failed", e);
      }
    });
  }

  private static boolean waitForProcess(@NonNull Process p, long seconds) throws InterruptedException
  {
    if (android.os.Build.VERSION.SDK_INT >= 26)
      return Api26.waitFor(p, seconds);
    long deadline = android.os.SystemClock.elapsedRealtime() + seconds * 1000L;
    while (true)
    {
      try
      {
        p.exitValue();
        return true;
      }
      catch (IllegalThreadStateException ignored)
      {
      }
      if (android.os.SystemClock.elapsedRealtime() >= deadline)
        return false;
      Thread.sleep(50L);
    }
  }

  @androidx.annotation.RequiresApi(26)
  private static final class Api26
  {
    static boolean waitFor(@NonNull Process p, long seconds) throws InterruptedException
    {
      return p.waitFor(seconds, TimeUnit.SECONDS);
    }
  }
}

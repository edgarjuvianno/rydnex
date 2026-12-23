package id.moto.nav.moto;

import id.moto.nav.BuildConfig;
import android.os.Handler;
import android.os.Looper;
import android.os.SystemClock;
import android.util.Log;
import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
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
  // A granted verdict is trusted this long; a denied one is never trusted (see request()).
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

  @NonNull
  public static String runSync(@NonNull String command)
  {
    if (!BuildConfig.MOTO_ROOTED)
      return "no root access";
    try
    {
      Process p = Runtime.getRuntime().exec(new String[] {"su", "-c", command + " 2>&1"});
      // Drain stdout on a side thread while waiting: reading only after waitFor()
      // deadlocks on chatty commands, reading first hangs forever if the su
      // permission dialog is never answered.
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
      boolean finished = p.waitFor(180, TimeUnit.SECONDS);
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
      // Coalesce onto the su run already in progress instead of spawning another.
      if (sInFlight)
      {
        sPending.add(callback);
        return;
      }
      Boolean cached = sGranted;
      boolean fresh = cached != null && SystemClock.uptimeMillis() - sCheckedAtMs < CACHE_TTL_MS;
      // A granted verdict is trusted until the TTL expires. A denied one is
      // re-asked on every recheck, so root granted in the meantime (the whole
      // point of recheck) is picked up without a process restart.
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
      // Wait first: if the permission dialog is never answered, readLine() would
      // block this (single-threaded) executor forever and no timeout would apply.
      // `id -u` output is a few bytes, so there is no pipe-buffer deadlock risk.
      if (!p.waitFor(20, TimeUnit.SECONDS))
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
        // Drain stdout on a side thread (see runSync): never reading it can deadlock a chatty
        // command, and discarding it hides per-command failures behind the shell's exit code.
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
        // Bounded: an unanswered su prompt must not wedge the executor forever.
        boolean finished = p.waitFor(30, TimeUnit.SECONDS);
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
}

package id.moto.nav.moto;

import android.app.PendingIntent;
import android.content.Context;
import android.content.Intent;
import android.content.pm.PackageInstaller;
import android.os.Build;
import android.os.Handler;
import android.os.Looper;
import android.util.Log;
import android.widget.Toast;
import androidx.annotation.NonNull;
import id.moto.nav.BuildConfig;
import java.io.File;
import java.io.FileInputStream;
import java.io.FileOutputStream;
import java.io.InputStream;
import java.io.OutputStream;
import java.net.HttpURLConnection;
import java.net.URL;
import java.security.MessageDigest;
import java.util.Locale;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

/// Rooted-flavor APK downloader and self-installer (root pm install or PackageInstaller session).
final class MotoApkInstaller
{
  private static final String TAG = "MotoUpdater";
  private static final String ACTION_INSTALL_STATUS = "id.moto.nav.UPDATE_STATUS";
  private static final ExecutorService EXECUTOR = Executors.newSingleThreadExecutor();
  private static final Handler MAIN = new Handler(Looper.getMainLooper());
  private static volatile boolean sBusy;

  private MotoApkInstaller() {}

  static void cleanup(@NonNull Context context)
  {
    if (sBusy)
      return;
    File dir = new File(context.getCacheDir(), "update");
    EXECUTOR.execute(() -> {
      File[] files = dir.listFiles();
      if (files != null)
        for (File f : files)
          f.delete();
    });
  }

  static boolean isBusy()
  {
    return sBusy;
  }

  static void downloadAndInstall(@NonNull Context context, @NonNull MotoUpdater.Release release,
                                 @NonNull MotoUpdater.InstallCallback callback)
  {
    if (!BuildConfig.MOTO_ROOTED || sBusy)
      return;
    sBusy = true;
    Context app = context.getApplicationContext();
    EXECUTOR.execute(() -> {
      File dir = new File(app.getCacheDir(), "update");
      File apk = new File(dir, "MotoNav-" + release.version + ".apk");
      try
      {
        dir.mkdirs();
        File[] old = dir.listFiles();
        if (old != null)
          for (File f : old)
            if (!f.equals(apk))
              f.delete();
        download(release, apk, callback);
        if (!release.sha256.equals(sha256(apk)))
          throw new IllegalStateException(MotoI18n.t("Checksum mismatch"));
        post(callback, MotoI18n.t("Installing…"), false);
        install(app, apk, callback);
      }
      catch (Exception e)
      {
        Log.w(TAG, "Update failed", e);
        apk.delete();
        sBusy = false;
        post(callback, MotoI18n.t("Update failed: ") + (e.getMessage() == null ? "error" : e.getMessage()), true);
      }
    });
  }

  private static void download(@NonNull MotoUpdater.Release release, @NonNull File out,
                               @NonNull MotoUpdater.InstallCallback callback) throws Exception
  {
    HttpURLConnection c = (HttpURLConnection) new URL(release.apkUrl).openConnection();
    c.setConnectTimeout(15_000);
    c.setReadTimeout(30_000);
    c.setInstanceFollowRedirects(true);
    c.setRequestProperty("User-Agent", "MotoNav/" + MotoUpdater.currentVersion());
    long total = c.getContentLengthLong() > 0 ? c.getContentLengthLong() : release.size;
    try (InputStream in = c.getInputStream(); OutputStream os = new FileOutputStream(out))
    {
      byte[] buf = new byte[64 * 1024];
      long done = 0;
      int last = -1;
      int n;
      while ((n = in.read(buf)) > 0)
      {
        os.write(buf, 0, n);
        done += n;
        int pct = total > 0 ? (int) (done * 100 / total) : 0;
        if (pct != last)
        {
          last = pct;
          int p = pct;
          MAIN.post(() -> callback.onProgress(p));
        }
      }
    }
    finally
    {
      c.disconnect();
    }
  }

  private static void install(@NonNull Context context, @NonNull File apk,
                              @NonNull MotoUpdater.InstallCallback callback)
  {
    MotoRoot.check(granted -> EXECUTOR.execute(() -> {
      if (granted)
        installWithRoot(apk, callback);
      else
        installWithSession(context, apk, callback);
    }));
  }

  private static void installWithRoot(@NonNull File apk, @NonNull MotoUpdater.InstallCallback callback)
  {
    String out =
        MotoRoot.runSync("pm install -r -i " + BuildConfig.APPLICATION_ID + " \"" + apk.getAbsolutePath() + "\"");
    sBusy = false;
    apk.delete();
    post(callback, out.contains("Success") ? MotoI18n.t("Updated, restarting…") : MotoI18n.t("Update failed: ") + out.trim(), true);
  }

  private static void installWithSession(@NonNull Context context, @NonNull File apk,
                                         @NonNull MotoUpdater.InstallCallback callback)
  {
    try
    {
      PackageInstaller installer = context.getPackageManager().getPackageInstaller();
      PackageInstaller.SessionParams params =
          new PackageInstaller.SessionParams(PackageInstaller.SessionParams.MODE_FULL_INSTALL);
      params.setAppPackageName(context.getPackageName());
      if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S)
        params.setRequireUserAction(PackageInstaller.SessionParams.USER_ACTION_NOT_REQUIRED);
      int id = installer.createSession(params);
      try (PackageInstaller.Session session = installer.openSession(id))
      {
        try (InputStream in = new FileInputStream(apk);
             OutputStream out = session.openWrite("base.apk", 0, apk.length()))
        {
          byte[] buf = new byte[64 * 1024];
          int n;
          while ((n = in.read(buf)) > 0)
            out.write(buf, 0, n);
          session.fsync(out);
        }
        Intent status = new Intent(context, MotoUpdater.StatusReceiver.class).setAction(ACTION_INSTALL_STATUS);
        int flags = PendingIntent.FLAG_UPDATE_CURRENT
                  | (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S ? PendingIntent.FLAG_MUTABLE : 0);
        session.commit(PendingIntent.getBroadcast(context, id, status, flags).getIntentSender());
      }
      post(callback, MotoI18n.t("Confirm the update to finish installing"), false);
    }
    catch (Exception e)
    {
      Log.w(TAG, "Session install failed", e);
      sBusy = false;
      post(callback, MotoI18n.t("Update failed: ") + (e.getMessage() == null ? "error" : e.getMessage()), true);
    }
  }

  static void onStatusReceive(@NonNull Context context, @NonNull Intent intent)
  {
    int status = intent.getIntExtra(PackageInstaller.EXTRA_STATUS, PackageInstaller.STATUS_FAILURE);
    if (status == PackageInstaller.STATUS_PENDING_USER_ACTION)
    {
      Intent confirm = intent.getParcelableExtra(Intent.EXTRA_INTENT);
      if (confirm != null)
        context.startActivity(confirm.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK));
      return;
    }
    sBusy = false;
    if (status != PackageInstaller.STATUS_SUCCESS)
    {
      String msg = intent.getStringExtra(PackageInstaller.EXTRA_STATUS_MESSAGE);
      Toast.makeText(context, MotoI18n.t("Update not installed") + (msg == null ? "" : ": " + msg), Toast.LENGTH_LONG).show();
    }
  }

  private static void post(@NonNull MotoUpdater.InstallCallback callback, @NonNull String message, boolean finished)
  {
    MAIN.post(() -> callback.onStatus(message, finished));
  }

  @NonNull
  private static String sha256(@NonNull File f) throws Exception
  {
    MessageDigest md = MessageDigest.getInstance("SHA-256");
    try (InputStream in = new FileInputStream(f))
    {
      byte[] buf = new byte[64 * 1024];
      int n;
      while ((n = in.read(buf)) > 0)
        md.update(buf, 0, n);
    }
    StringBuilder sb = new StringBuilder();
    for (byte b : md.digest())
      sb.append(String.format(Locale.ROOT, "%02x", b));
    return sb.toString();
  }
}

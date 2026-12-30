package id.moto.nav.moto;

import android.Manifest;
import android.content.ContentValues;
import android.content.Context;
import android.content.Intent;
import android.content.pm.PackageManager;
import android.database.ContentObserver;
import android.database.Cursor;
import android.os.Handler;
import android.os.Looper;
import android.provider.CallLog;
import android.util.Log;
import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.core.content.ContextCompat;
import id.moto.nav.MotoMainActivity;

/// API-25-safe state and call-log seeding for intercom redial voice trigger.
/// Isolated from {@link MotoCallRedirect} (API 29+) so ART class verification on API < 29 never fails.
public final class MotoIntercomRedial
{
  public static final String MAGIC_NUMBER = "*#668#";
  private static final String TAG = "MotoRedial";
  private static final String PREFS = "moto";
  private static final String KEY_ENABLED = "intercom_redial";

  @Nullable
  private static Runnable sTrigger;
  private static boolean sPendingVoice;
  @Nullable
  private static ContentObserver sObserver;

  private MotoIntercomRedial() {}

  public static void setTrigger(@Nullable Runnable trigger)
  {
    if (id.moto.nav.BuildConfig.MOTO_CAR)
      return;
    sTrigger = trigger;
  }

  public static boolean consumePendingVoice()
  {
    if (id.moto.nav.BuildConfig.MOTO_CAR)
      return false;
    boolean pending = sPendingVoice;
    sPendingVoice = false;
    return pending;
  }

  @NonNull
  static String normalize(@NonNull String number)
  {
    return number.replace("%23", "#").replace(" ", "");
  }

  static void dispatchVoiceCommand(@NonNull Context context)
  {
    new Handler(Looper.getMainLooper()).post(() -> {
      Runnable trigger = sTrigger;
      if (trigger != null)
      {
        trigger.run();
        return;
      }
      sPendingVoice = true;
      Intent intent = new Intent(context, MotoMainActivity.class)
                          .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_REORDER_TO_FRONT);
      try
      {
        context.startActivity(intent);
      }
      catch (RuntimeException e)
      {
        Log.w(TAG, "Unable to bring launcher to front", e);
      }
    });
  }

  public static boolean isEnabled(@NonNull Context c)
  {
    return !id.moto.nav.BuildConfig.MOTO_CAR
        && android.os.Build.VERSION.SDK_INT >= android.os.Build.VERSION_CODES.Q
        && MotoSetup.wanted(c, MotoSetup.Feature.INTERCOM) && MotoVoice.available(c);
  }

  public static void setEnabled(@NonNull Context c, boolean enabled)
  {
    c.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit().putBoolean(KEY_ENABLED, enabled).apply();
    install(c);
  }

  public static void install(@NonNull Context context)
  {
    if (id.moto.nav.BuildConfig.MOTO_CAR)
      return;
    Context app = context.getApplicationContext();
    if (!hasPermissions(app))
      return;
    if (!isEnabled(app))
    {
      uninstall(app);
      return;
    }
    seed(app);
    if (sObserver != null)
      return;
    sObserver = new ContentObserver(new Handler(Looper.getMainLooper())) {
      @Override
      public void onChange(boolean selfChange)
      {
        seed(app);
      }
    };
    app.getContentResolver().registerContentObserver(CallLog.Calls.CONTENT_URI, true, sObserver);
  }

  // Drops the seeded entry so the intercom redials the real last number again.
  private static void uninstall(@NonNull Context app)
  {
    if (sObserver != null)
    {
      app.getContentResolver().unregisterContentObserver(sObserver);
      sObserver = null;
    }
    try
    {
      if (app.getContentResolver().delete(CallLog.Calls.CONTENT_URI, CallLog.Calls.NUMBER + "=?",
                                          new String[] {MAGIC_NUMBER})
          > 0)
        Log.i(TAG, "Removed intercom redial entry");
    }
    catch (RuntimeException e)
    {
      Log.w(TAG, "Call log delete failed", e);
    }
  }

  private static boolean hasPermissions(@NonNull Context context)
  {
    return ContextCompat.checkSelfPermission(context, Manifest.permission.READ_CALL_LOG)
            == PackageManager.PERMISSION_GRANTED
        && ContextCompat.checkSelfPermission(context, Manifest.permission.WRITE_CALL_LOG)
               == PackageManager.PERMISSION_GRANTED;
  }

  private static void seed(@NonNull Context context)
  {
    try (Cursor c = context.getContentResolver().query(
             CallLog.Calls.CONTENT_URI, new String[] {CallLog.Calls.NUMBER},
             CallLog.Calls.TYPE + "=" + CallLog.Calls.OUTGOING_TYPE, null, CallLog.Calls.DATE + " DESC"))
    {
      if (c != null && c.moveToFirst() && MAGIC_NUMBER.equals(c.getString(0)))
        return;
    }
    catch (RuntimeException e)
    {
      Log.w(TAG, "Call log query failed", e);
      return;
    }
    try
    {
      context.getContentResolver().delete(CallLog.Calls.CONTENT_URI, CallLog.Calls.NUMBER + "=?",
                                          new String[] {MAGIC_NUMBER});
      ContentValues v = new ContentValues();
      v.put(CallLog.Calls.NUMBER, MAGIC_NUMBER);
      v.put(CallLog.Calls.TYPE, CallLog.Calls.OUTGOING_TYPE);
      v.put(CallLog.Calls.DATE, System.currentTimeMillis());
      v.put(CallLog.Calls.DURATION, 0);
      v.put(CallLog.Calls.NEW, 0);
      v.put(CallLog.Calls.CACHED_NAME, MotoI18n.t("RYDNEX voice"));
      context.getContentResolver().insert(CallLog.Calls.CONTENT_URI, v);
      Log.i(TAG, "Seeded intercom redial entry");
    }
    catch (RuntimeException e)
    {
      Log.w(TAG, "Call log insert failed", e);
    }
  }
}

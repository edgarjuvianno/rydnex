package id.moto.link;

import android.app.Notification;
import android.app.NotificationChannel;
import android.app.NotificationManager;
import android.app.PendingIntent;
import android.content.Context;
import android.content.Intent;
import android.media.AudioAttributes;
import android.media.AudioManager;
import android.media.MediaPlayer;
import android.media.RingtoneManager;
import android.net.Uri;
import android.os.Handler;
import android.os.Looper;
import android.os.SystemClock;
import android.util.Log;
import id.moto.link.protocol.Messages;

/// Rings the phone when RYDNEX looks for it: the alarm sound at full alarm volume (so silent mode doesn't mute it),
/// a full-screen I18n.t("Found it") screen over the lock screen, and a stop after {@link #TIMEOUT_MS}. Main thread only.
final class FindPhone
{
  private static final String TAG = "MotoLink";
  static final String ACTION_FOUND = "id.moto.link.FOUND";
  static final long TIMEOUT_MS = 60_000L;
  private static final String CHANNEL = "find";
  private static final int NOTIFICATION_ID = 2;

  /// Lets the full-screen screen close itself when ringing stops elsewhere.
  interface Listener
  {
    void onFindStopped();
  }

  private static final Handler sMain = new Handler(Looper.getMainLooper());
  private static MediaPlayer sPlayer;
  private static int sSavedVolume = -1;
  private static long sStopsAt;
  private static Listener sListener;
  private static Context sApp;
  private static final Runnable sTimeout = () -> stop(true);

  private FindPhone() {}

  static boolean isRinging()
  {
    return sPlayer != null;
  }

  /// elapsedRealtime when ringing stops by itself.
  static long stopsAt()
  {
    return sStopsAt;
  }

  static void setListener(Listener l)
  {
    sListener = l;
  }

  static void start(Context context)
  {
    I18n.init(context);
    if (sPlayer != null)
      return;
    sApp = context.getApplicationContext();
    AudioManager am = sApp.getSystemService(AudioManager.class);
    try
    {
      sSavedVolume = am.getStreamVolume(AudioManager.STREAM_ALARM);
      am.setStreamVolume(AudioManager.STREAM_ALARM, am.getStreamMaxVolume(AudioManager.STREAM_ALARM), 0);
    }
    catch (SecurityException e)
    {
      // Do Not Disturb may forbid volume changes; ring at the current volume.
      sSavedVolume = -1;
    }
    Uri sound = RingtoneManager.getActualDefaultRingtoneUri(sApp, RingtoneManager.TYPE_ALARM);
    if (sound == null)
      sound = RingtoneManager.getDefaultUri(RingtoneManager.TYPE_RINGTONE);
    MediaPlayer p = new MediaPlayer();
    try
    {
      p.setAudioAttributes(new AudioAttributes.Builder()
                               .setUsage(AudioAttributes.USAGE_ALARM)
                               .setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION)
                               .build());
      p.setDataSource(sApp, sound);
      p.setLooping(true);
      p.prepare();
      p.start();
    }
    catch (Exception e)
    {
      Log.w(TAG, "Unable to play the find sound", e);
    }
    sPlayer = p;
    sStopsAt = SystemClock.elapsedRealtime() + TIMEOUT_MS;
    sMain.postDelayed(sTimeout, TIMEOUT_MS);
    notify(sApp);
  }

  /// Stops ringing; {@code tellHead} reports it to RYDNEX (found on the phone or timed out).
  static void stop(boolean tellHead)
  {
    MediaPlayer p = sPlayer;
    if (p == null)
      return;
    sPlayer = null;
    sMain.removeCallbacks(sTimeout);
    try
    {
      p.stop();
    }
    catch (IllegalStateException e)
    {
      // Never started.
    }
    p.release();
    AudioManager am = sApp.getSystemService(AudioManager.class);
    if (sSavedVolume >= 0)
    {
      try
      {
        am.setStreamVolume(AudioManager.STREAM_ALARM, sSavedVolume, 0);
      }
      catch (SecurityException e)
      {
        Log.w(TAG, "Unable to restore the alarm volume", e);
      }
    }
    sApp.getSystemService(NotificationManager.class).cancel(NOTIFICATION_ID);
    if (tellHead)
      LinkService.forward(Messages.findState(false));
    if (sListener != null)
      sListener.onFindStopped();
  }

  private static void notify(Context app)
  {
    NotificationManager nm = app.getSystemService(NotificationManager.class);
    NotificationChannel channel = new NotificationChannel(CHANNEL, I18n.t("Find phone"), NotificationManager.IMPORTANCE_HIGH);
    channel.setSound(null, null);
    nm.createNotificationChannel(channel);
    PendingIntent screen = PendingIntent.getActivity(app, 1, new Intent(app, FindActivity.class),
                                                     PendingIntent.FLAG_IMMUTABLE | PendingIntent.FLAG_UPDATE_CURRENT);
    PendingIntent found = PendingIntent.getBroadcast(app, 2,
                                                     new Intent(app, LinkReceiver.class).setAction(ACTION_FOUND),
                                                     PendingIntent.FLAG_IMMUTABLE | PendingIntent.FLAG_UPDATE_CURRENT);
    Notification n = new Notification.Builder(app, CHANNEL)
                         .setSmallIcon(R.drawable.ic_link)
                         .setContentTitle(I18n.t("RYDNEX is looking for this phone"))
                         .setContentText(I18n.t("Tap Found it to stop the sound"))
                         .setCategory(Notification.CATEGORY_ALARM)
                         .setOngoing(true)
                         .setContentIntent(screen)
                         .setFullScreenIntent(screen, true)
                         .addAction(new Notification.Action.Builder(null, I18n.t("Found it"), found).build())
                         .build();
    nm.notify(NOTIFICATION_ID, n);
  }
}

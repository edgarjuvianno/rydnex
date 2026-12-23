package id.moto.nav.moto;

import android.content.ComponentName;
import android.content.Context;
import android.content.Intent;
import android.content.pm.PackageManager;
import android.graphics.Bitmap;
import android.media.AudioManager;
import android.media.MediaMetadata;
import android.media.session.MediaController;
import android.media.session.MediaSessionManager;
import android.media.session.PlaybackState;
import android.os.Handler;
import android.os.Looper;
import android.os.SystemClock;
import android.view.KeyEvent;
import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import java.util.Collections;
import java.util.List;
import java.util.Objects;

public final class MotoMedia
{
  public interface Listener
  {
    void onMediaChanged(boolean access, @Nullable String title, @Nullable String artist, boolean playing);
  }

  private final Context mContext;
  private final MediaSessionManager mSessions;
  private final AudioManager mAudio;
  private final ComponentName mComponent;
  private final Handler mHandler = new Handler(Looper.getMainLooper());
  @Nullable
  private MediaController mController;
  @Nullable
  private Listener mListener;
  private boolean mListening;
  private boolean mAccess;

  private final MediaSessionManager.OnActiveSessionsChangedListener mSessionsListener = this::pick;

  private final MediaController.Callback mCallback = new MediaController.Callback() {
    @Override
    public void onMetadataChanged(@Nullable MediaMetadata metadata)
    {
      publish();
    }

    @Override
    public void onPlaybackStateChanged(@Nullable PlaybackState state)
    {
      publish();
    }

    @Override
    public void onSessionDestroyed()
    {
      refresh();
    }
  };

  public MotoMedia(@NonNull Context context)
  {
    mContext = context.getApplicationContext();
    mSessions = mContext.getSystemService(MediaSessionManager.class);
    mAudio = mContext.getSystemService(AudioManager.class);
    mComponent = new ComponentName(mContext, MotoMediaListener.class);
  }

  public void setListener(@Nullable Listener listener)
  {
    mListener = listener;
    publish();
  }

  public boolean hasAccess()
  {
    return MotoSetup.isOn(mContext, MotoSetup.Feature.MUSIC);
  }

  public void start()
  {
    mAccess = hasAccess();
    if (!mAccess)
    {
      publish();
      return;
    }
    if (!mListening)
    {
      try
      {
        mSessions.addOnActiveSessionsChangedListener(mSessionsListener, mComponent, mHandler);
        mListening = true;
      }
      catch (SecurityException e)
      {
        mAccess = false;
        publish();
        return;
      }
    }
    refresh();
  }

  public void stop()
  {
    if (mListening)
    {
      mSessions.removeOnActiveSessionsChangedListener(mSessionsListener);
      mListening = false;
    }
    if (mController != null)
      mController.unregisterCallback(mCallback);
    mController = null;
  }

  private void refresh()
  {
    List<MediaController> list;
    try
    {
      list = mSessions.getActiveSessions(mComponent);
    }
    catch (SecurityException e)
    {
      list = Collections.emptyList();
    }
    pick(list);
  }

  private void pick(@Nullable List<MediaController> list)
  {
    MediaController chosen = null;
    if (list != null)
    {
      for (MediaController c : list)
      {
        PlaybackState s = c.getPlaybackState();
        if (s != null && s.getState() == PlaybackState.STATE_PLAYING)
        {
          chosen = c;
          break;
        }
      }
      if (chosen == null && !list.isEmpty())
        chosen = list.get(0);
    }
    MediaController current = mController;
    boolean same = current != null && chosen != null
                   && Objects.equals(current.getSessionToken(), chosen.getSessionToken());
    if (!same)
    {
      if (current != null)
        current.unregisterCallback(mCallback);
      mController = chosen;
      if (chosen != null)
      {
        chosen.registerCallback(mCallback, mHandler);
        if (!chosen.getPackageName().equals(lastApp()))
          mContext.getSharedPreferences("moto", Context.MODE_PRIVATE)
              .edit()
              .putString(kLastApp, chosen.getPackageName())
              .apply();
      }
    }
    publish();
  }

  private void publish()
  {
    Listener listener = mListener;
    if (listener == null)
      return;
    MediaController c = mController;
    if (c == null)
    {
      listener.onMediaChanged(mAccess, null, null, false);
      return;
    }
    MediaMetadata md = c.getMetadata();
    String title = md == null ? null : md.getString(MediaMetadata.METADATA_KEY_TITLE);
    if (title == null && md != null)
      title = md.getString(MediaMetadata.METADATA_KEY_DISPLAY_TITLE);
    String artist = md == null ? null : md.getString(MediaMetadata.METADATA_KEY_ARTIST);
    if (artist == null && md != null)
      artist = md.getString(MediaMetadata.METADATA_KEY_ALBUM_ARTIST);
    PlaybackState s = c.getPlaybackState();
    boolean playing = s != null
                      && (s.getState() == PlaybackState.STATE_PLAYING || s.getState() == PlaybackState.STATE_BUFFERING);
    if (title == null || title.isEmpty())
    {
      listener.onMediaChanged(mAccess, null, null, playing);
      return;
    }
    if (artist == null || artist.isEmpty())
      artist = appLabel(c.getPackageName());
    listener.onMediaChanged(mAccess, title, artist, playing);
  }

  // Cover of the current track, if the player shares one.
  @Nullable
  public Bitmap art()
  {
    MediaController c = mController;
    MediaMetadata md = c == null ? null : c.getMetadata();
    if (md == null)
      return null;
    Bitmap b = md.getBitmap(MediaMetadata.METADATA_KEY_ALBUM_ART);
    if (b == null)
      b = md.getBitmap(MediaMetadata.METADATA_KEY_ART);
    return b != null ? b : md.getBitmap(MediaMetadata.METADATA_KEY_DISPLAY_ICON);
  }

  // Share of the current track played, 0..1, or -1 when the player doesn't tell.
  public float progress()
  {
    MediaController c = mController;
    MediaMetadata md = c == null ? null : c.getMetadata();
    PlaybackState s = c == null ? null : c.getPlaybackState();
    long duration = md == null ? 0 : md.getLong(MediaMetadata.METADATA_KEY_DURATION);
    if (s == null || duration <= 0)
      return -1f;
    long pos = s.getPosition();
    if (s.getState() == PlaybackState.STATE_PLAYING)
      pos += (long) ((SystemClock.elapsedRealtime() - s.getLastPositionUpdateTime()) * s.getPlaybackSpeed());
    return Math.max(0f, Math.min(1f, pos / (float) duration));
  }

  @NonNull
  private String appLabel(@NonNull String packageName)
  {
    PackageManager pm = mContext.getPackageManager();
    try
    {
      return pm.getApplicationLabel(pm.getApplicationInfo(packageName, 0)).toString();
    }
    catch (PackageManager.NameNotFoundException e)
    {
      return packageName;
    }
  }

  private void sendKey(int code)
  {
    long time = SystemClock.uptimeMillis();
    mAudio.dispatchMediaKeyEvent(new KeyEvent(time, time, KeyEvent.ACTION_DOWN, code, 0));
    mAudio.dispatchMediaKeyEvent(new KeyEvent(time, time, KeyEvent.ACTION_UP, code, 0));
  }

  private static final String kLastApp = "last_music_app";

  /// The package of the last app that had a media session, or null if none yet.
  @Nullable
  public String lastApp()
  {
    return mContext.getSharedPreferences("moto", Context.MODE_PRIVATE).getString(kLastApp, null);
  }

  @Nullable
  public String lastAppLabel()
  {
    String app = lastApp();
    return app == null ? null : appLabel(app);
  }

  @Nullable
  public android.graphics.drawable.Drawable lastAppIcon()
  {
    String app = lastApp();
    try
    {
      return app == null ? null : mContext.getPackageManager().getApplicationIcon(app);
    }
    catch (PackageManager.NameNotFoundException e)
    {
      return null;
    }
  }

  public void playPause()
  {
    MediaController c = mController;
    if (c == null)
    {
      // Nothing to resume: start the last music app, or let the rider pick one.
      String app = lastApp();
      if (app != null && MotoApps.launchPackage(mContext, app))
        sendKey(KeyEvent.KEYCODE_MEDIA_PLAY);
      else if (app == null)
      {
        Intent pick = Intent.makeMainSelectorActivity(Intent.ACTION_MAIN, Intent.CATEGORY_APP_MUSIC);
        MotoApps.start(mContext, Intent.createChooser(pick, MotoI18n.t("Music app")));
      }
      else
        sendKey(KeyEvent.KEYCODE_MEDIA_PLAY_PAUSE);
      return;
    }
    PlaybackState s = c.getPlaybackState();
    if (s != null && s.getState() == PlaybackState.STATE_PLAYING)
      c.getTransportControls().pause();
    else
      c.getTransportControls().play();
  }

  public void play()
  {
    if (mController != null)
      mController.getTransportControls().play();
    else
      sendKey(KeyEvent.KEYCODE_MEDIA_PLAY);
  }

  public void pause()
  {
    if (mController != null)
      mController.getTransportControls().pause();
    else
      sendKey(KeyEvent.KEYCODE_MEDIA_PAUSE);
  }

  public void next()
  {
    if (mController != null)
      mController.getTransportControls().skipToNext();
    else
      sendKey(KeyEvent.KEYCODE_MEDIA_NEXT);
  }

  public void previous()
  {
    if (mController != null)
      mController.getTransportControls().skipToPrevious();
    else
      sendKey(KeyEvent.KEYCODE_MEDIA_PREVIOUS);
  }
}

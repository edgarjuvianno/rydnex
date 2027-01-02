package id.moto.nav.moto;

import android.content.Context;
import android.media.AudioAttributes;
import android.media.AudioFocusRequest;
import android.media.AudioManager;
import android.os.Build;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.speech.tts.TextToSpeech;
import android.speech.tts.UtteranceProgressListener;
import android.util.Log;
import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.annotation.RequiresApi;
import java.util.ArrayDeque;
import java.util.HashSet;
import java.util.Locale;
import java.util.Set;

/// Spoken turn-by-turn prompts. Prefers the bundled Sherpa-ONNX Piper engine (MotoTtsService) when a voice
/// is installed; otherwise falls back to the system default android.speech.tts engine.
public final class MotoTtsController
{
  private static final String TAG = "MotoTts";
  private static final long FOCUS_RELEASE_DELAY_MS = 350L;

  private static final AudioAttributes NAV_AUDIO_ATTRS = new AudioAttributes.Builder()
      .setUsage(AudioAttributes.USAGE_ASSISTANCE_NAVIGATION_GUIDANCE)
      .setContentType(AudioAttributes.CONTENT_TYPE_SPEECH)
      .build();

  private final Context mContext;
  private final Handler mMain = new Handler(Looper.getMainLooper());
  @Nullable private final AudioManager mAudioManager;
  private final AudioManager.OnAudioFocusChangeListener mFocusListener = focusChange -> {};
  private final Runnable mAbandonFocusRunnable = this::abandonAudioFocusImmediate;
  private final ArrayDeque<String> mPending = new ArrayDeque<>();
  private final Set<String> mInFlight = new HashSet<>();
  @Nullable private Object mFocusRequest;
  private boolean mHasAudioFocus;
  private TextToSpeech mTts;
  private boolean mReady;
  private boolean mUsingPiper;
  private boolean mTriedFallback;
  private int mSpoken;
  private long mSerial;
  private long mGen;

  public MotoTtsController(@NonNull Context context)
  {
    mContext = context.getApplicationContext();
    mAudioManager = (AudioManager) mContext.getSystemService(Context.AUDIO_SERVICE);
    boolean piper = MotoTtsService.hasVoice(mContext);
    init(piper ? mContext.getPackageName() : null);
  }

  @NonNull
  private Locale targetLocale()
  {
    MotoVoices.Voice voice = MotoVoices.selected(mContext);
    if (voice != null)
      return Locale.forLanguageTag("id".equals(voice.code()) ? "id-ID" : "en-US");
    String lang = MotoI18n.locale().getLanguage();
    return Locale.forLanguageTag(("id".equals(lang) || "in".equals(lang)) ? "id-ID" : "en-US");
  }

  private synchronized void init(@Nullable String engine)
  {
    mInFlight.clear();
    abandonAudioFocusImmediate();
    if (mTts != null)
    {
      try { mTts.stop(); mTts.shutdown(); } catch (Exception ignored) {}
      mTts = null;
    }
    mUsingPiper = engine != null;
    mReady = false;
    final long gen = ++mGen;
    TextToSpeech.OnInitListener l = status -> onInit(status, gen);
    mTts = engine != null ? new TextToSpeech(mContext, l, engine) : new TextToSpeech(mContext, l);
  }

  private synchronized void onInit(int status, long gen)
  {
    if (gen != mGen || mTts == null)
      return;
    if (status != TextToSpeech.SUCCESS)
    {
      Log.w(TAG, "TTS init failed (piper=" + mUsingPiper + ")");
      if (mUsingPiper && !mTriedFallback)
      {
        mTriedFallback = true;
        init(null);
      }
      return;
    }
    mTts.setAudioAttributes(NAV_AUDIO_ATTRS);
    mTts.setLanguage(targetLocale());
    mTts.setOnUtteranceProgressListener(new UtteranceProgressListener()
    {
      @Override public void onStart(String id) { Log.i(TAG, "tts start " + id); }
      @Override public void onDone(String id)
      {
        Log.i(TAG, "tts done " + id);
        onUtteranceEnded(id);
      }
      @Override
      @SuppressWarnings("deprecation")
      public void onError(String id)
      {
        Log.w(TAG, "tts error " + id);
        onUtteranceEnded(id);
      }
      @Override public void onError(String id, int errorCode)
      {
        Log.w(TAG, "tts error " + id + " code=" + errorCode);
        onUtteranceEnded(id);
      }
      @Override public void onStop(String id, boolean interrupted)
      {
        onUtteranceEnded(id);
      }
    });
    mReady = true;
    Log.i(TAG, "TTS ready engine=" + mTts.getDefaultEngine() + " piper=" + mUsingPiper
        + " locale=" + targetLocale().toLanguageTag());
    if (!mPending.isEmpty())
    {
      String latest = mPending.peekLast();
      mPending.clear();
      if (latest != null)
        speakNow(latest);
    }
  }

  private synchronized void onUtteranceEnded(@Nullable String id)
  {
    if (id != null)
      mInFlight.remove(id);
    if (mInFlight.isEmpty())
    {
      mMain.removeCallbacks(mAbandonFocusRunnable);
      mMain.postDelayed(mAbandonFocusRunnable, FOCUS_RELEASE_DELAY_MS);
    }
  }

  public synchronized void reload()
  {
    boolean wantPiper = MotoTtsService.hasVoice(mContext);
    mTriedFallback = false;
    if (mTts == null || wantPiper != mUsingPiper)
    {
      init(wantPiper ? mContext.getPackageName() : null);
      return;
    }
    if (mReady)
    {
      mTts.setAudioAttributes(NAV_AUDIO_ATTRS);
      mTts.setLanguage(targetLocale());
    }
  }

  public synchronized void speak(@NonNull String text)
  {
    if (text.isEmpty())
      return;
    if (!mReady)
    {
      mPending.clear();
      mPending.add(text);
      return;
    }
    speakNow(text);
  }

  private synchronized void speakNow(String text)
  {
    if (text == null || text.isEmpty() || mTts == null)
      return;
    requestAudioFocusLocked();
    String id = "nav-" + (mSerial++);
    mSpoken++;
    mInFlight.clear();
    mInFlight.add(id);
    Bundle params = new Bundle();
    params.putFloat(TextToSpeech.Engine.KEY_PARAM_VOLUME, 1.0f);
    Log.i(TAG, "speak #" + mSpoken + " [" + id + "]: " + text);
    int rc = mTts.speak(text, TextToSpeech.QUEUE_FLUSH, params, id);
    if (rc == TextToSpeech.ERROR)
      onUtteranceEnded(id);
  }

  @SuppressWarnings("deprecation")
  private void requestAudioFocusLocked()
  {
    mMain.removeCallbacks(mAbandonFocusRunnable);
    if (mHasAudioFocus || mAudioManager == null)
      return;
    try
    {
      int res;
      if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O)
      {
        res = Api26Focus.request(this, mAudioManager);
      }
      else
      {
        res = mAudioManager.requestAudioFocus(
            mFocusListener, AudioManager.STREAM_MUSIC, AudioManager.AUDIOFOCUS_GAIN_TRANSIENT_MAY_DUCK);
      }
      mHasAudioFocus = (res == AudioManager.AUDIOFOCUS_REQUEST_GRANTED);
    }
    catch (Exception e)
    {
      Log.w(TAG, "Audio focus request failed", e);
    }
  }

  @SuppressWarnings("deprecation")
  private synchronized void abandonAudioFocusImmediate()
  {
    mMain.removeCallbacks(mAbandonFocusRunnable);
    if (!mHasAudioFocus || mAudioManager == null)
    {
      mHasAudioFocus = false;
      return;
    }
    try
    {
      if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O)
        Api26Focus.abandon(this, mAudioManager);
      else
        mAudioManager.abandonAudioFocus(mFocusListener);
    }
    catch (Exception ignored)
    {
    }
    mHasAudioFocus = false;
  }

  @RequiresApi(Build.VERSION_CODES.O)
  private static final class Api26Focus
  {
    static int request(@NonNull MotoTtsController c, @NonNull AudioManager am)
    {
      AudioFocusRequest req;
      if (c.mFocusRequest instanceof AudioFocusRequest existing)
      {
        req = existing;
      }
      else
      {
        req = new AudioFocusRequest.Builder(AudioManager.AUDIOFOCUS_GAIN_TRANSIENT_MAY_DUCK)
            .setAudioAttributes(NAV_AUDIO_ATTRS)
            .setWillPauseWhenDucked(false)
            .setOnAudioFocusChangeListener(c.mFocusListener, c.mMain)
            .build();
        c.mFocusRequest = req;
      }
      return am.requestAudioFocus(req);
    }

    static void abandon(@NonNull MotoTtsController c, @NonNull AudioManager am)
    {
      if (c.mFocusRequest instanceof AudioFocusRequest req)
        am.abandonAudioFocusRequest(req);
    }
  }

  public synchronized int spokenCount()
  {
    return mSpoken;
  }

  public boolean isUsingPiper()
  {
    return mUsingPiper;
  }

  public synchronized void stopSpeaking()
  {
    mPending.clear();
    mInFlight.clear();
    if (mTts != null)
      mTts.stop();
    abandonAudioFocusImmediate();
  }

  public synchronized void setLanguage(@NonNull String code)
  {
    if (mTts != null && mReady)
      mTts.setLanguage(Locale.forLanguageTag("id".equals(code) ? "id-ID" : ("en".equals(code) ? "en-US" : code)));
  }

  public synchronized void shutdown()
  {
    mPending.clear();
    mInFlight.clear();
    mReady = false;
    mGen++;
    if (mTts != null)
    {
      mTts.stop();
      mTts.shutdown();
      mTts = null;
    }
    abandonAudioFocusImmediate();
  }
}

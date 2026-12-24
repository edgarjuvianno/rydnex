package id.moto.nav.moto;

import android.content.Context;
import android.os.Bundle;
import android.speech.tts.TextToSpeech;
import android.speech.tts.UtteranceProgressListener;
import android.util.Log;
import androidx.annotation.NonNull;
import java.util.ArrayDeque;
import java.util.Locale;

/// Spoken turn-by-turn prompts. Prefers the bundled Sherpa-ONNX Piper engine (MotoTtsService) when a voice
/// is installed; otherwise falls back to the system default android.speech.tts engine.
public final class MotoTtsController
{
  private static final String TAG = "MotoTts";

  private final Context mContext;
  private final ArrayDeque<String> mPending = new ArrayDeque<>();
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
    boolean piper = MotoTtsService.hasVoice(mContext);
    init(piper ? mContext.getPackageName() : null);
  }

  private synchronized void init(String engine)
  {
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
    mTts.setLanguage(Locale.forLanguageTag("id-ID"));
    mTts.setOnUtteranceProgressListener(new UtteranceProgressListener()
    {
      @Override public void onStart(String id) { Log.i(TAG, "tts start " + id); }
      @Override public void onDone(String id) { Log.i(TAG, "tts done " + id); }
      @Override public void onError(String id) { Log.w(TAG, "tts error " + id); }
    });
    mReady = true;
    Log.i(TAG, "TTS ready engine=" + mTts.getDefaultEngine() + " piper=" + mUsingPiper);
    while (!mPending.isEmpty())
      speakNow(mPending.poll());
  }

  public synchronized void speak(@NonNull String text)
  {
    if (!mReady)
    {
      if (mPending.size() < 4)
        mPending.add(text);
      return;
    }
    speakNow(text);
  }

  private void speakNow(String text)
  {
    String id = "nav-" + (mSerial++);
    mSpoken++;
    Log.i(TAG, "speak #" + mSpoken + " [" + id + "]: " + text);
    mTts.speak(text, TextToSpeech.QUEUE_ADD, new Bundle(), id);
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
    if (mTts != null)
      mTts.stop();
  }

  public synchronized void setLanguage(@NonNull String code)
  {
    if (mTts != null && mReady)
      mTts.setLanguage(Locale.forLanguageTag("id".equals(code) ? "id-ID" : code));
  }

  public synchronized void shutdown()
  {
    mPending.clear();
    mReady = false;
    mGen++;
    if (mTts != null)
    {
      mTts.stop();
      mTts.shutdown();
      mTts = null;
    }
  }
}

package id.moto.nav.moto;

import android.content.Context;
import android.content.res.AssetManager;
import android.media.AudioFormat;
import android.speech.tts.SynthesisCallback;
import android.speech.tts.SynthesisRequest;
import android.speech.tts.TextToSpeech;
import android.speech.tts.TextToSpeechService;
import android.util.Log;
import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import com.k2fsa.sherpa.onnx.GeneratedAudio;
import com.k2fsa.sherpa.onnx.OfflineTts;
import com.k2fsa.sherpa.onnx.OfflineTtsConfig;
import java.io.File;
import java.io.FileOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;

public final class MotoTtsService extends TextToSpeechService
{
  private static final String TAG = "MotoTts";
  private static final String ASSET_DIR = "moto-tts";
  private static final int DATA_VERSION = 2;

  @Nullable
  private static OfflineTts sTts;
  @Nullable
  private static String sVoiceId;
  @Nullable
  private static Context sAppContext;

  static void reset()
  {
    synchronized (sLock)
    {
      if (sTts != null)
        sTts.release();
      sTts = null;
      sVoiceId = null;
    }
    new android.os.Handler(android.os.Looper.getMainLooper()).post(() -> {
      if (sAppContext != null)
        new Thread(() -> engine(sAppContext), "MotoTtsInit").start();
    });
  }

  static boolean hasVoice(@NonNull Context context)
  {
    return MotoVoices.selected(context) != null;
  }
  private static final Object sLock = new Object();
  private volatile boolean mStopped;

  @Nullable
  static OfflineTts engine(@NonNull Context context)
  {
    synchronized (sLock)
    {
      sAppContext = context.getApplicationContext();
      MotoVoices.Voice voice = MotoVoices.selected(context);
      if (voice == null)
        return null;
      if (sTts != null && voice.id.equals(sVoiceId))
        return sTts;
      if (sTts != null)
      {
        sTts.release();
        sTts = null;
      }
      try
      {
        File data = new File(context.getFilesDir(), "moto-tts/espeak-ng-data");
        File stamp = new File(context.getFilesDir(), "moto-tts/version");
        if (!stamp.exists() || !String.valueOf(DATA_VERSION).equals(read(stamp)))
        {
          copyAssets(context.getAssets(), ASSET_DIR + "/espeak-ng-data", data);
          write(stamp, String.valueOf(DATA_VERSION));
        }
        File vdir = MotoVoices.dir(context, voice);
        OfflineTtsConfig config = new OfflineTtsConfig();
        config.model.vits.model = new File(vdir, voice.modelFile()).getAbsolutePath();
        config.model.vits.tokens = new File(vdir, "tokens.txt").getAbsolutePath();
        config.model.vits.dataDir = data.getAbsolutePath();
        config.model.numThreads = 2;
        sTts = new OfflineTts(null, config);
        sVoiceId = voice.id;
        Log.i(TAG, "Engine ready with " + voice.id + ", sample rate " + sTts.sampleRate());
      }
      catch (Throwable e)
      {
        Log.e(TAG, "Engine init failed", e);
        sTts = null;
      }
      return sTts;
    }
  }

  @Override
  public void onCreate()
  {
    super.onCreate();
    new Thread(() -> engine(getApplicationContext()), "MotoTtsInit").start();
  }

  @Override
  protected int onIsLanguageAvailable(String lang, String country, String variant)
  {
    boolean english = lang != null && (lang.equalsIgnoreCase("eng") || lang.equalsIgnoreCase("en"));
    boolean indonesian = lang != null && (lang.equalsIgnoreCase("ind") || lang.equalsIgnoreCase("id")
                                          || lang.equalsIgnoreCase("in"));
    if (!english && !indonesian)
      return TextToSpeech.LANG_NOT_SUPPORTED;
    MotoVoices.Voice voice = MotoVoices.selected(getApplicationContext());
    if (voice == null)
      return TextToSpeech.LANG_MISSING_DATA;
    // One voice at a time: only its own language is ready.
    if (!(english ? "en" : "id").equals(voice.code()))
      return TextToSpeech.LANG_NOT_SUPPORTED;
    if (country == null || country.isEmpty() || indonesian)
      return TextToSpeech.LANG_AVAILABLE;
    return country.equalsIgnoreCase("USA") || country.equalsIgnoreCase("US") ? TextToSpeech.LANG_COUNTRY_AVAILABLE
                                                                          : TextToSpeech.LANG_AVAILABLE;
  }

  @Override
  protected String[] onGetLanguage()
  {
    MotoVoices.Voice voice = MotoVoices.selected(getApplicationContext());
    return voice != null && "id".equals(voice.code()) ? new String[] {"ind", "IDN", ""}
                                                       : new String[] {"eng", "USA", ""};
  }

  @Override
  protected int onLoadLanguage(String lang, String country, String variant)
  {
    return onIsLanguageAvailable(lang, country, variant);
  }

  @Override
  protected void onStop()
  {
    mStopped = true;
  }

  @Override
  protected void onSynthesizeText(SynthesisRequest request, SynthesisCallback callback)
  {
    mStopped = false;
    String text = request.getCharSequenceText() == null ? request.getText() : request.getCharSequenceText().toString();
    if (text == null)
    {
      callback.error();
      return;
    }
    float speed = Math.max(0.5f,
                           Math.min(2.0f, request.getSpeechRate() / 100f * MotoVoices.speed(getApplicationContext())));
    GeneratedAudio audio;
    synchronized (sLock)
    {
      OfflineTts tts = engine(getApplicationContext());
      if (tts == null)
      {
        callback.error();
        return;
      }
      audio = tts.generate(text, 0, speed);
    }
    if (audio == null)
    {
      callback.error();
      return;
    }
    if (mStopped)
      return;
    callback.start(audio.sampleRate, AudioFormat.ENCODING_PCM_16BIT, 1);
    byte[] pcm = toPcm(audio.samples);
    int max = callback.getMaxBufferSize();
    for (int off = 0; off < pcm.length && !mStopped; off += max)
      callback.audioAvailable(pcm, off, Math.min(max, pcm.length - off));
    callback.done();
  }

  @NonNull
  private static byte[] toPcm(@NonNull float[] samples)
  {
    if (samples.length == 0)
      return new byte[0];

    float peak = 0f;
    double activeSumSq = 0.0;
    int activeCount = 0;
    for (float s : samples)
    {
      if (Float.isNaN(s) || Float.isInfinite(s))
        continue;
      float a = Math.abs(s);
      if (a > peak)
        peak = a;
      if (a > 0.008f)
      {
        activeSumSq += (double) s * (double) s;
        activeCount++;
      }
    }

    float gain = 1.0f;
    if (activeCount > 0)
    {
      float activeRms = (float) Math.sqrt(activeSumSq / activeCount);
      gain = Math.max(1.0f, Math.min(4.2f, 0.20f / Math.max(1e-4f, activeRms)));
    }
    else if (peak > 1e-4f)
    {
      gain = Math.max(1.0f, Math.min(4.2f, 0.82f / peak));
    }

    final float knee = 0.82f;
    final float headroom = 0.14f; // 0.82f + 0.14f = 0.96f soft ceiling
    byte[] out = new byte[samples.length * 2];
    for (int i = 0; i < samples.length; i++)
    {
      float s = samples[i];
      if (Float.isNaN(s) || Float.isInfinite(s))
        s = 0f;
      float x = s * gain;
      float ax = Math.abs(x);
      if (ax > knee)
      {
        float limited = knee + headroom * (float) Math.tanh((ax - knee) / headroom);
        x = x >= 0f ? limited : -limited;
      }
      int v = Math.round(Math.max(-1f, Math.min(1f, x)) * 32767f);
      out[2 * i] = (byte) (v & 0xFF);
      out[2 * i + 1] = (byte) ((v >> 8) & 0xFF);
    }
    return out;
  }

  private static void copyAssets(@NonNull AssetManager assets, @NonNull String path, @NonNull File target)
      throws IOException
  {
    String[] children = assets.list(path);
    if (children == null || children.length == 0)
    {
      File parent = target.getParentFile();
      if (parent != null && !parent.exists() && !parent.mkdirs())
        throw new IOException("mkdirs " + parent);
      try (InputStream in = assets.open(path); OutputStream out = new FileOutputStream(target))
      {
        byte[] buf = new byte[16384];
        int n;
        while ((n = in.read(buf)) > 0)
          out.write(buf, 0, n);
      }
      return;
    }
    if (!target.exists() && !target.mkdirs())
      throw new IOException("mkdirs " + target);
    for (String child : children)
      copyAssets(assets, path + "/" + child, new File(target, child));
  }

  @NonNull
  private static String read(@NonNull File f) throws IOException
  {
    try (InputStream in = new java.io.FileInputStream(f))
    {
      byte[] b = new byte[32];
      int n = in.read(b);
      return n > 0 ? new String(b, 0, n).trim() : "";
    }
  }

  private static void write(@NonNull File f, @NonNull String s) throws IOException
  {
    File parent = f.getParentFile();
    if (parent != null && !parent.exists() && !parent.mkdirs())
      throw new IOException("mkdirs " + parent);
    try (OutputStream out = new FileOutputStream(f))
    {
      out.write(s.getBytes());
    }
  }
}

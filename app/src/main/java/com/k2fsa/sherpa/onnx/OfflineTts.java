package com.k2fsa.sherpa.onnx;

import android.content.res.AssetManager;

public class OfflineTts
{
  private static final boolean sLibLoaded;

  static
  {
    boolean ok = false;
    try
    {
      System.loadLibrary("sherpa-onnx-jni");
      ok = true;
    }
    catch (Throwable ignored)
    {
    }
    sLibLoaded = ok;
  }

  private long mPtr;

  public OfflineTts(AssetManager assetManager, OfflineTtsConfig config)
  {
    if (!sLibLoaded)
      throw new IllegalStateException("sherpa-onnx-jni not loaded");
    mPtr = assetManager != null ? newFromAsset(assetManager, config) : newFromFile(config);
    if (mPtr == 0)
      throw new IllegalStateException("Invalid OfflineTtsConfig");
  }

  public synchronized int sampleRate()
  {
    if (mPtr == 0)
      return 0;
    return getSampleRate(mPtr);
  }

  public synchronized GeneratedAudio generate(String text, int sid, float speed)
  {
    if (mPtr == 0)
      return null;
    return generateImpl(mPtr, text, sid, speed);
  }

  public synchronized void release()
  {
    if (mPtr != 0)
    {
      delete(mPtr);
      mPtr = 0;
    }
  }

  private native long newFromAsset(AssetManager assetManager, OfflineTtsConfig config);

  private native long newFromFile(OfflineTtsConfig config);

  private native void delete(long ptr);

  private native int getSampleRate(long ptr);

  private native int getNumSpeakers(long ptr);

  private native GeneratedAudio generateImpl(long ptr, String text, int sid, float speed);
}

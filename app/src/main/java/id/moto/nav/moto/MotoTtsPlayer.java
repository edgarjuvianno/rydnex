package id.moto.nav.moto;

import android.content.Context;
import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import java.util.concurrent.CopyOnWriteArrayList;

/// Replacement for the Organic Maps TtsPlayer on top of MotoTtsController (Piper engine when a voice is
/// installed, system TTS otherwise).
public final class MotoTtsPlayer
{
  enum State { READY_ON, READY_OFF, NEEDS_LANGUAGE, NOT_AVAILABLE }

  static final MotoTtsPlayer INSTANCE = new MotoTtsPlayer();

  private static Context sContext;
  private static MotoTtsController sController;
  private static volatile boolean sEnabled = true;
  private static final CopyOnWriteArrayList<Runnable> LISTENERS = new CopyOnWriteArrayList<>();

  private MotoTtsPlayer() {}

  public static synchronized void init(@NonNull Context context)
  {
    sContext = context.getApplicationContext();
    if (sController == null)
      sController = new MotoTtsController(sContext);
  }

  @Nullable
  static Context appContext()
  {
    return sContext;
  }

  public static synchronized void reload()
  {
    if (sController != null)
      sController.reload();
    else if (sContext != null)
      sController = new MotoTtsController(sContext);
  }

  static synchronized MotoTtsController controller()
  {
    return sController;
  }

  static State getState()
  {
    if (sController == null)
      return State.NOT_AVAILABLE;
    return sEnabled ? State.READY_ON : State.READY_OFF;
  }

  static void setEnabled(boolean on)
  {
    sEnabled = on;
    for (Runnable r : LISTENERS)
      r.run();
  }

  static void addStateChangedListener(@NonNull Runnable r)
  {
    LISTENERS.addIfAbsent(r);
  }

  void refreshLanguages()
  {
    reload();
  }

  void speak(@NonNull String text)
  {
    MotoTtsController c = sController;
    if (c != null && sEnabled)
      c.speak(text);
  }

  void stop()
  {
    MotoTtsController c = sController;
    if (c != null)
      c.stopSpeaking();
  }
}

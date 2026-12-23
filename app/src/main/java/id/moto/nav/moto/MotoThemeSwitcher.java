package id.moto.nav.moto;

import id.moto.nav.MotoMainActivity;

/// Day/night switch bridge: MotoBar decides, MotoMainActivity applies it to the map style.
public final class MotoThemeSwitcher
{
  static final MotoThemeSwitcher INSTANCE = new MotoThemeSwitcher();

  private static volatile boolean sDark = true;

  private MotoThemeSwitcher() {}

  public static boolean isDark()
  {
    return sDark;
  }

  void setMotoDark(boolean dark)
  {
    sDark = dark;
  }
}

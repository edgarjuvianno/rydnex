package id.moto.link;

import android.content.Context;
import android.graphics.Typeface;

/// Roboto Condensed for titles and Roboto Mono for coordinates, bundled (SIL OFL 1.1, see assets/fonts/OFL.txt)
/// because many phones, Samsung's among them, ship neither and fall back to their own sans-serif.
final class Fonts
{
  private static Typeface sCondensedBold;
  private static Typeface sMono;

  private Fonts() {}

  static Typeface condensedBold(Context context)
  {
    if (sCondensedBold == null)
      sCondensedBold = load(context, "fonts/RobotoCondensed.ttf", 700, Typeface.DEFAULT_BOLD);
    return sCondensedBold;
  }

  static Typeface mono(Context context)
  {
    if (sMono == null)
      sMono = load(context, "fonts/RobotoMono.ttf", 400, Typeface.MONOSPACE);
    return sMono;
  }

  // The files are variable fonts; pick the weight through the wght axis.
  private static Typeface load(Context context, String path, int weight, Typeface fallback)
  {
    Typeface t = new Typeface.Builder(context.getAssets(), path)
                     .setFontVariationSettings("'wght' " + weight)
                     .setWeight(weight)
                     .build();
    return t != null ? t : fallback;
  }
}

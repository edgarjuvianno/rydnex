package id.moto.nav.moto;

import android.graphics.Canvas;
import android.graphics.ColorFilter;
import android.graphics.Paint;
import android.graphics.PixelFormat;
import android.graphics.Rect;
import android.graphics.RectF;
import android.graphics.drawable.Drawable;
import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

/// Four rising bars for the phone's mobile signal, as in the RYDNEX spec: lit bars in the given colour, the rest
/// faint. Drawn rather than an icon set, so one drawable covers every level and theme.
final class MotoSignalDrawable extends Drawable
{
  private static final int kBars = 4;

  private final Paint mPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
  private final RectF mBar = new RectF();
  private int mLevel;
  private int mColor;

  /// One bar is a weak signal (grey-white), two or three a middling one (orange), all four a full one (green).
  static int colorFor(@NonNull MotoColors colors, int level)
  {
    if (level >= kBars)
      return colors.ok;
    return level >= 2 ? colors.warn : colors.textDim;
  }

  void set(int level, int color)
  {
    mLevel = level;
    mColor = color;
    invalidateSelf();
  }

  @Override
  public void draw(@NonNull Canvas canvas)
  {
    Rect b = getBounds();
    float gap = b.width() * 0.08f;
    float w = (b.width() - gap * (kBars - 1)) / kBars;
    float r = w * 0.25f;
    for (int i = 0; i < kBars; ++i)
    {
      float h = b.height() * (i + 1) / kBars;
      float left = b.left + i * (w + gap);
      mBar.set(left, b.bottom - h, left + w, b.bottom);
      mPaint.setColor(i < mLevel ? mColor : (mColor & 0x00FFFFFF) | 0x40000000);
      canvas.drawRoundRect(mBar, r, r, mPaint);
    }
  }

  @Override
  public void setAlpha(int alpha)
  {}

  @Override
  public void setColorFilter(@Nullable ColorFilter colorFilter)
  {}

  @Override
  public int getOpacity()
  {
    return PixelFormat.TRANSLUCENT;
  }
}

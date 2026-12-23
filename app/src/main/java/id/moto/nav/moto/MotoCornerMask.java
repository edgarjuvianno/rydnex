package id.moto.nav.moto;

import android.annotation.SuppressLint;
import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.RectF;
import android.view.View;
import androidx.annotation.NonNull;

@SuppressLint("ViewConstructor")
public final class MotoCornerMask extends View
{
  private final Paint mPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
  private final Path mPath = new Path();
  private final RectF mRect = new RectF();
  private final float mRadius;
  private float mPanelLeft;
  private float mPanelRight;
  private float mMapLeft;
  private float mMapRight = -1;

  public MotoCornerMask(@NonNull Context context, float radius)
  {
    super(context);
    mRadius = radius;
    setClickable(false);
    setFocusable(false);
  }

  public void setColor(int color)
  {
    mPaint.setColor(color);
    invalidate();
  }

  // Two windows through the mask: the side panel [panelLeft, panelRight] and the map [mapLeft, mapRight].
  public void setHoles(float panelLeft, float panelRight, float mapLeft, float mapRight)
  {
    mPanelLeft = panelLeft;
    mPanelRight = panelRight;
    mMapLeft = mapLeft;
    mMapRight = mapRight;
    invalidate();
  }

  @Override
  protected void onDraw(@NonNull Canvas canvas)
  {
    mPath.reset();
    mPath.setFillType(Path.FillType.EVEN_ODD);
    mPath.addRect(0, 0, getWidth(), getHeight(), Path.Direction.CW);
    if (mPanelRight - mPanelLeft > 1)
    {
      mRect.set(mPanelLeft, 0, mPanelRight, getHeight());
      mPath.addRoundRect(mRect, mRadius, mRadius, Path.Direction.CW);
    }
    float right = mMapRight < 0 ? getWidth() : Math.min(mMapRight, getWidth());
    mRect.set(mMapLeft, 0, right, getHeight());
    mPath.addRoundRect(mRect, mRadius, mRadius, Path.Direction.CW);
    canvas.drawPath(mPath, mPaint);
  }
}

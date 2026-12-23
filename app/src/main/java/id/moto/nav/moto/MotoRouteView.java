package id.moto.nav.moto;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.Path;
import android.util.TypedValue;
import android.view.View;
import androidx.annotation.NonNull;

/// A recorded trip line scaled into its box: the Trips thumbnail, and the trip detail map with start and end dots
/// and the moment under the finger on the chart.
final class MotoRouteView extends View
{
  private static final int kScrub = 0xFFFFD23F;

  private final double[] mPath;
  private final boolean mEnds;
  private final Paint mLine = new Paint(Paint.ANTI_ALIAS_FLAG);
  private final Paint mDot = new Paint(Paint.ANTI_ALIAS_FLAG);
  private final Paint mEdge = new Paint(Paint.ANTI_ALIAS_FLAG);
  private final Path mDrawn = new Path();
  private final int mColor;
  private int mHighlight = -1;
  @androidx.annotation.Nullable
  private android.graphics.drawable.Drawable mPlaceholder;

  MotoRouteView(@NonNull Context context, @NonNull double[] path, int color, boolean ends)
  {
    super(context);
    mPath = path;
    mEnds = ends;
    mColor = color;
    mLine.setStyle(Paint.Style.STROKE);
    mLine.setStrokeWidth(dp(ends ? 4 : 3));
    mLine.setStrokeCap(Paint.Cap.ROUND);
    mLine.setStrokeJoin(Paint.Join.ROUND);
    mLine.setColor(color);
    mEdge.setStyle(Paint.Style.STROKE);
    mEdge.setStrokeWidth(dp(2));
  }

  /// A faint route icon drawn instead of an empty box when the trip has no recorded line.
  void setPlaceholder(int color)
  {
    android.graphics.drawable.Drawable d = getContext().getDrawable(id.moto.nav.R.drawable.ic_moto_route);
    if (d != null)
    {
      d = d.mutate();
      d.setTint(color);
    }
    mPlaceholder = d;
    invalidate();
  }

  boolean hasPath()
  {
    return mPath.length >= 4;
  }

  /// Marks path point `index` (-1 hides the mark).
  void setHighlight(int index)
  {
    if (index != mHighlight)
    {
      mHighlight = index;
      invalidate();
    }
  }

  // Mercator y in degrees, so the line keeps the map's proportions.
  private static double latToY(double lat)
  {
    return Math.toDegrees(Math.log(Math.tan(Math.PI / 4 + Math.toRadians(lat) / 2)));
  }

  @Override
  protected void onDraw(@NonNull Canvas canvas)
  {
    if (!hasPath())
    {
      if (mPlaceholder != null)
      {
        int size = Math.round(Math.min(getWidth(), getHeight()) * 0.5f);
        int l = (getWidth() - size) / 2;
        int t = (getHeight() - size) / 2;
        mPlaceholder.setBounds(l, t, l + size, t + size);
        mPlaceholder.draw(canvas);
      }
      return;
    }
    double minX = Double.MAX_VALUE, maxX = -Double.MAX_VALUE, minY = Double.MAX_VALUE, maxY = -Double.MAX_VALUE;
    for (int i = 0; i + 1 < mPath.length; i += 2)
    {
      double x = mPath[i + 1];
      double y = latToY(mPath[i]);
      minX = Math.min(minX, x);
      maxX = Math.max(maxX, x);
      minY = Math.min(minY, y);
      maxY = Math.max(maxY, y);
    }
    float pad = dp(mEnds ? 20 : 8);
    float w = getWidth() - 2 * pad;
    float h = getHeight() - 2 * pad;
    double span = Math.max(Math.max((maxX - minX) / w, (maxY - minY) / h), 1e-9);
    float ox = pad + (float) (w - (maxX - minX) / span) / 2;
    float oy = pad + (float) (h - (maxY - minY) / span) / 2;
    mDrawn.reset();
    int n = mPath.length / 2;
    float[] xs = new float[n];
    float[] ys = new float[n];
    for (int i = 0; i < n; i++)
    {
      xs[i] = ox + (float) ((mPath[2 * i + 1] - minX) / span);
      ys[i] = oy + (float) ((maxY - latToY(mPath[2 * i])) / span);
      if (i == 0)
        mDrawn.moveTo(xs[i], ys[i]);
      else
        mDrawn.lineTo(xs[i], ys[i]);
    }
    canvas.drawPath(mDrawn, mLine);
    if (mEnds)
    {
      dot(canvas, xs[0], ys[0], 0xFFFFFFFF, 6);
      dot(canvas, xs[n - 1], ys[n - 1], mColor, 7);
    }
    if (mHighlight >= 0 && mHighlight < n)
      dot(canvas, xs[mHighlight], ys[mHighlight], kScrub, 7);
  }

  private void dot(@NonNull Canvas canvas, float x, float y, int color, float r)
  {
    mDot.setColor(color);
    canvas.drawCircle(x, y, dp(r), mDot);
    mEdge.setColor(color == 0xFFFFFFFF || color == kScrub ? 0xFF151A21 : 0xFFFFFFFF);
    canvas.drawCircle(x, y, dp(r), mEdge);
  }

  private float dp(float value)
  {
    return TypedValue.applyDimension(TypedValue.COMPLEX_UNIT_DIP, value, getResources().getDisplayMetrics());
  }
}

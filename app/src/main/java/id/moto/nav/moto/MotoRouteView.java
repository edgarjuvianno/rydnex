package id.moto.nav.moto;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.RectF;
import android.graphics.Typeface;
import android.location.Location;
import android.util.TypedValue;
import android.view.View;
import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

/// A recorded trip line scaled into its box: the Trips thumbnail (radar grid mode), and the trip detail map with
/// start and end dots and the moment under the finger on the chart.
final class MotoRouteView extends View
{
  private static final int kScrub = 0xFFFFD23F;
  private static final int kStartGreen = 0xFF16A34A;
  private static final String[] kCardinals = {"N", "NE", "E", "SE", "S", "SW", "W", "NW"};

  private final double[] mPath;
  private final boolean mEnds;
  private final Paint mLine = new Paint(Paint.ANTI_ALIAS_FLAG);
  private final Paint mDot = new Paint(Paint.ANTI_ALIAS_FLAG);
  private final Paint mEdge = new Paint(Paint.ANTI_ALIAS_FLAG);
  private final Path mDrawn = new Path();
  private final int mColor;
  private int mHighlight = -1;
  @Nullable
  private android.graphics.drawable.Drawable mPlaceholder;

  // Preallocated buffers for zero-allocation onDraw.
  private float[] mXs = new float[0];
  private float[] mYs = new float[0];

  // Radar grid mode fields (active when !mEnds and setRadarTheme is called).
  private boolean mRadarMode;
  private float mRadarCornerRadius;
  private float mRadarBorderInset;
  private float mRadarGridStep;
  private final RectF mClipRect = new RectF();
  private final RectF mBorderRect = new RectF();
  private final RectF mBadgeRect = new RectF();
  private final Path mClipPath = new Path();
  private final Paint mRadarBgPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
  private final Paint mRadarGridPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
  private final Paint mRadarBorderPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
  private final Paint mRadarGlowPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
  private final Paint mRadarPinRingPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
  private final Paint mBadgeBgPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
  private final Paint mBadgeBorderPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
  private final Paint mBadgeTextPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
  private @Nullable String mDirectionTag;
  private float mBadgeTextWidth;
  private float mBadgeTextHeight;
  private float mBadgeTextAscent;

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

  /// Enables Cockpit Radar Grid mode for list thumbnails (`!mEnds`).
  void setRadarTheme(@NonNull MotoColors colors)
  {
    mRadarMode = !mEnds;
    if (!mRadarMode)
      return;

    mRadarCornerRadius = dp(12f);
    mRadarBorderInset = dp(0.5f);
    mRadarGridStep = dp(1f);

    mRadarBgPaint.setStyle(Paint.Style.FILL);
    mRadarBgPaint.setColor(colors.background);

    mRadarGridPaint.setStyle(Paint.Style.STROKE);
    mRadarGridPaint.setStrokeWidth(mRadarGridStep);
    mRadarGridPaint.setColor(colors.dark ? 0x14FFFFFF : 0x120F172A);

    mRadarBorderPaint.setStyle(Paint.Style.STROKE);
    mRadarBorderPaint.setStrokeWidth(dp(1f));
    mRadarBorderPaint.setColor(colors.hudStroke);

    mRadarGlowPaint.setStyle(Paint.Style.STROKE);
    mRadarGlowPaint.setStrokeWidth(dp(6f));
    mRadarGlowPaint.setStrokeCap(Paint.Cap.ROUND);
    mRadarGlowPaint.setStrokeJoin(Paint.Join.ROUND);
    mRadarGlowPaint.setColor((mColor & 0x00FFFFFF) | (colors.dark ? 0x3D000000 : 0x2B000000));

    mLine.setStrokeWidth(dp(2.4f));

    mRadarPinRingPaint.setStyle(Paint.Style.STROKE);
    mRadarPinRingPaint.setStrokeWidth(dp(1.2f));
    mRadarPinRingPaint.setColor(0xFFFFFFFF);

    mBadgeBgPaint.setStyle(Paint.Style.FILL);
    mBadgeBgPaint.setColor(colors.card);

    mBadgeBorderPaint.setStyle(Paint.Style.STROKE);
    mBadgeBorderPaint.setStrokeWidth(dp(0.7f));
    mBadgeBorderPaint.setColor(colors.hudStroke);

    mBadgeTextPaint.setTypeface(Typeface.DEFAULT_BOLD);
    mBadgeTextPaint.setTextSize(TypedValue.applyDimension(
        TypedValue.COMPLEX_UNIT_SP, MotoUiScale.sp(getContext(), 9f), getResources().getDisplayMetrics()));
    mBadgeTextPaint.setColor(colors.textDim);
    Paint.FontMetrics fm = mBadgeTextPaint.getFontMetrics();
    mBadgeTextAscent = -fm.ascent;
    mBadgeTextHeight = fm.descent - fm.ascent;

    mDirectionTag = computeDirectionTag();
    mBadgeTextWidth = mDirectionTag != null ? mBadgeTextPaint.measureText(mDirectionTag) : 0f;

    updateClipBounds(getWidth(), getHeight());
    invalidate();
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

  @Nullable
  private String computeDirectionTag()
  {
    if (!hasPath())
      return null;
    int n = mPath.length / 2;
    double lat1 = mPath[0];
    double lon1 = mPath[1];
    double lat2 = mPath[2 * n - 2];
    double lon2 = mPath[2 * n - 1];

    float[] res = new float[3];
    Location.distanceBetween(lat1, lon1, lat2, lon2, res);
    float startEndMeters = res[0];

    double minLat = lat1, maxLat = lat1, minLon = lon1, maxLon = lon1;
    for (int i = 1; i < n; i++)
    {
      double la = mPath[2 * i];
      double lo = mPath[2 * i + 1];
      if (la < minLat) minLat = la;
      if (la > maxLat) maxLat = la;
      if (lo < minLon) minLon = lo;
      if (lo > maxLon) maxLon = lo;
    }
    float[] spanRes = new float[1];
    Location.distanceBetween(minLat, minLon, maxLat, maxLon, spanRes);
    float totalSpan = spanRes[0];

    if ((startEndMeters < 350f && totalSpan > 600f) || (n >= 8 && startEndMeters < 200f))
      return "LOOP";

    double bearing = ((res[1] % 360.0) + 360.0) % 360.0;
    int idx = (int) Math.round(bearing / 45.0) % 8;
    return kCardinals[idx];
  }

  @Override
  protected void onSizeChanged(int w, int h, int oldw, int oldh)
  {
    super.onSizeChanged(w, h, oldw, oldh);
    if (mRadarMode)
      updateClipBounds(w, h);
  }

  private void updateClipBounds(int w, int h)
  {
    if (w <= 0 || h <= 0)
      return;
    mClipRect.set(0f, 0f, w, h);
    mClipPath.reset();
    mClipPath.addRoundRect(mClipRect, mRadarCornerRadius, mRadarCornerRadius, Path.Direction.CW);
    mBorderRect.set(mRadarBorderInset, mRadarBorderInset, w - mRadarBorderInset, h - mRadarBorderInset);
  }

  // Mercator y in degrees, so the line keeps the map's proportions.
  private static double latToY(double lat)
  {
    return Math.toDegrees(Math.log(Math.tan(Math.PI / 4 + Math.toRadians(lat) / 2)));
  }

  @Override
  protected void onDraw(@NonNull Canvas canvas)
  {
    int vw = getWidth();
    int vh = getHeight();
    int saveCount = -1;
    if (mRadarMode)
    {
      saveCount = canvas.save();
      canvas.clipPath(mClipPath);
      canvas.drawRect(mClipRect, mRadarBgPaint);
      float x1 = vw / 3f;
      float x2 = 2f * vw / 3f;
      float y1 = vh / 3f;
      float y2 = 2f * vh / 3f;
      canvas.drawLine(0f, y1, vw, y1, mRadarGridPaint);
      canvas.drawLine(0f, y2, vw, y2, mRadarGridPaint);
      canvas.drawLine(x1, 0f, x1, vh, mRadarGridPaint);
      canvas.drawLine(x2, 0f, x2, vh, mRadarGridPaint);
    }

    if (!hasPath())
    {
      if (mPlaceholder != null)
      {
        int size = Math.round(Math.min(vw, vh) * 0.5f);
        int l = (vw - size) / 2;
        int t = (vh - size) / 2;
        mPlaceholder.setBounds(l, t, l + size, t + size);
        mPlaceholder.draw(canvas);
      }
      if (mRadarMode)
      {
        canvas.restoreToCount(saveCount);
        canvas.drawRoundRect(mBorderRect, mRadarCornerRadius, mRadarCornerRadius, mRadarBorderPaint);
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
    float padL = mRadarMode ? dp(9) : dp(mEnds ? 20 : 8);
    float padT = mRadarMode ? dp(12) : dp(mEnds ? 20 : 8);
    float padR = mRadarMode ? dp(13) : dp(mEnds ? 20 : 8);
    float padB = mRadarMode ? dp(9) : dp(mEnds ? 20 : 8);
    float w = vw - padL - padR;
    float h = vh - padT - padB;
    double span = Math.max(Math.max((maxX - minX) / w, (maxY - minY) / h), 1e-9);
    float ox = padL + (float) (w - (maxX - minX) / span) / 2;
    float oy = padT + (float) (h - (maxY - minY) / span) / 2;
    mDrawn.reset();
    int n = mPath.length / 2;
    if (mXs.length < n)
    {
      mXs = new float[n];
      mYs = new float[n];
    }
    for (int i = 0; i < n; i++)
    {
      mXs[i] = ox + (float) ((mPath[2 * i + 1] - minX) / span);
      mYs[i] = oy + (float) ((maxY - latToY(mPath[2 * i])) / span);
      if (i == 0)
        mDrawn.moveTo(mXs[i], mYs[i]);
      else
        mDrawn.lineTo(mXs[i], mYs[i]);
    }

    if (mRadarMode)
      canvas.drawPath(mDrawn, mRadarGlowPaint);
    canvas.drawPath(mDrawn, mLine);

    if (mEnds)
    {
      dot(canvas, mXs[0], mYs[0], 0xFFFFFFFF, 6);
      dot(canvas, mXs[n - 1], mYs[n - 1], mColor, 7);
    }
    else if (mRadarMode)
    {
      float halo = dp(1.15f);
      float rStart = dp(2.8f);
      mDot.setColor(0xFFFFFFFF);
      canvas.drawCircle(mXs[0], mYs[0], rStart + halo, mDot);
      mDot.setColor(kStartGreen);
      canvas.drawCircle(mXs[0], mYs[0], rStart, mDot);

      float rEnd = dp(3.1f);
      mDot.setColor(0xFFFFFFFF);
      canvas.drawCircle(mXs[n - 1], mYs[n - 1], rEnd + halo, mDot);
      mDot.setColor(mColor);
      canvas.drawCircle(mXs[n - 1], mYs[n - 1], rEnd, mDot);

      if (mDirectionTag != null)
      {
        float inset = dp(3f);
        float padH = dp(4f);
        float padV = dp(1.5f);
        float pillW = mBadgeTextWidth + padH * 2f;
        float pillH = mBadgeTextHeight + padV * 2f;
        float right = vw - inset;
        float top = inset;
        mBadgeRect.set(right - pillW, top, right, top + pillH);
        float pillR = dp(4f);
        canvas.drawRoundRect(mBadgeRect, pillR, pillR, mBadgeBgPaint);
        canvas.drawRoundRect(mBadgeRect, pillR, pillR, mBadgeBorderPaint);
        canvas.drawText(mDirectionTag, mBadgeRect.left + padH, mBadgeRect.top + padV + mBadgeTextAscent,
                        mBadgeTextPaint);
      }
    }
    else
    {
      mDot.setColor(kStartGreen);
      canvas.drawCircle(mXs[0], mYs[0], dp(2.5f), mDot);
      mDot.setColor(mColor);
      canvas.drawCircle(mXs[n - 1], mYs[n - 1], dp(2.5f), mDot);
    }

    if (mHighlight >= 0 && mHighlight < n)
      dot(canvas, mXs[mHighlight], mYs[mHighlight], kScrub, 7);

    if (mRadarMode)
    {
      canvas.restoreToCount(saveCount);
      canvas.drawRoundRect(mBorderRect, mRadarCornerRadius, mRadarCornerRadius, mRadarBorderPaint);
    }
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

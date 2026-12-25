package id.moto.link;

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

/// Cockpit Radar Grid thumbnail (`60x50dp`) for rides: renders a 3x3 hairline grid with glow + route polyline
/// when downloaded, or a clean vector route-download glyph when only summary metadata is on the phone.
final class LinkRadarView extends View
{
  private static final int START_GREEN = 0xFF16A34A;
  private static final String[] CARDINALS = {"N", "NE", "E", "SE", "S", "SW", "W", "NW"};

  private final @Nullable double[] mLat;
  private final @Nullable double[] mLon;
  private final LinkTheme mTheme;

  private final float mCornerRadius;
  private final float mBorderInset;
  private final RectF mClipRect = new RectF();
  private final RectF mBorderRect = new RectF();
  private final RectF mBadgeRect = new RectF();
  private final Path mClipPath = new Path();
  private final Path mRoutePath = new Path();
  private final Path mPlaceholderPath = new Path();

  private final Paint mBgPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
  private final Paint mGridPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
  private final Paint mBorderPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
  private final Paint mGlowPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
  private final Paint mLinePaint = new Paint(Paint.ANTI_ALIAS_FLAG);
  private final Paint mDotPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
  private final Paint mBadgeBgPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
  private final Paint mBadgeBorderPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
  private final Paint mBadgeTextPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
  private final Paint mGlyphPaint = new Paint(Paint.ANTI_ALIAS_FLAG);

  private float[] mXs = new float[0];
  private float[] mYs = new float[0];
  private @Nullable String mDirectionTag;
  private float mBadgeTextWidth;
  private float mBadgeTextHeight;
  private float mBadgeTextAscent;

  LinkRadarView(@NonNull Context ctx, @Nullable double[] lat, @Nullable double[] lon, @NonNull LinkTheme t)
  {
    super(ctx);
    mLat = lat;
    mLon = lon;
    mTheme = t;

    mCornerRadius = dp(12f);
    mBorderInset = dp(0.5f);

    mBgPaint.setStyle(Paint.Style.FILL);
    mBgPaint.setColor(t.bg);

    mGridPaint.setStyle(Paint.Style.STROKE);
    mGridPaint.setStrokeWidth(dp(1f));
    mGridPaint.setColor(t.dark ? 0x14FFFFFF : 0x120F172A);

    mBorderPaint.setStyle(Paint.Style.STROKE);
    mBorderPaint.setStrokeWidth(dp(1f));
    mBorderPaint.setColor(t.stroke);

    mGlowPaint.setStyle(Paint.Style.STROKE);
    mGlowPaint.setStrokeWidth(dp(6f));
    mGlowPaint.setStrokeCap(Paint.Cap.ROUND);
    mGlowPaint.setStrokeJoin(Paint.Join.ROUND);
    mGlowPaint.setColor((t.accent & 0x00FFFFFF) | (t.dark ? 0x3D000000 : 0x2B000000));

    mLinePaint.setStyle(Paint.Style.STROKE);
    mLinePaint.setStrokeWidth(dp(2.3f));
    mLinePaint.setStrokeCap(Paint.Cap.ROUND);
    mLinePaint.setStrokeJoin(Paint.Join.ROUND);
    mLinePaint.setColor(t.accent);

    mDotPaint.setStyle(Paint.Style.FILL);

    mBadgeBgPaint.setStyle(Paint.Style.FILL);
    mBadgeBgPaint.setColor(t.card);

    mBadgeBorderPaint.setStyle(Paint.Style.STROKE);
    mBadgeBorderPaint.setStrokeWidth(dp(0.7f));
    mBadgeBorderPaint.setColor(t.stroke);

    mBadgeTextPaint.setTypeface(Typeface.DEFAULT_BOLD);
    mBadgeTextPaint.setTextSize(TypedValue.applyDimension(
        TypedValue.COMPLEX_UNIT_SP, 9f, getResources().getDisplayMetrics()));
    mBadgeTextPaint.setColor(t.dim);
    Paint.FontMetrics fm = mBadgeTextPaint.getFontMetrics();
    mBadgeTextAscent = -fm.ascent;
    mBadgeTextHeight = fm.descent - fm.ascent;

    mGlyphPaint.setStyle(Paint.Style.STROKE);
    mGlyphPaint.setStrokeWidth(dp(1.8f));
    mGlyphPaint.setStrokeCap(Paint.Cap.ROUND);
    mGlyphPaint.setStrokeJoin(Paint.Join.ROUND);
    mGlyphPaint.setColor(t.dim);

    if (hasTrack())
    {
      mDirectionTag = computeDirectionTag();
      mBadgeTextWidth = mDirectionTag != null ? mBadgeTextPaint.measureText(mDirectionTag) : 0f;
      int n = Math.min(mLat.length, mLon.length);
      mXs = new float[n];
      mYs = new float[n];
    }
  }

  private boolean hasTrack()
  {
    return mLat != null && mLon != null && mLat.length >= 2 && mLon.length >= 2;
  }

  @Nullable
  private String computeDirectionTag()
  {
    if (!hasTrack())
      return null;
    int n = Math.min(mLat.length, mLon.length);
    double lat1 = mLat[0];
    double lon1 = mLon[0];
    double lat2 = mLat[n - 1];
    double lon2 = mLon[n - 1];
    float[] res = new float[3];
    Location.distanceBetween(lat1, lon1, lat2, lon2, res);
    float startEndMeters = res[0];

    double minLat = lat1, maxLat = lat1, minLon = lon1, maxLon = lon1;
    for (int i = 1; i < n; i++)
    {
      if (mLat[i] < minLat) minLat = mLat[i];
      if (mLat[i] > maxLat) maxLat = mLat[i];
      if (mLon[i] < minLon) minLon = mLon[i];
      if (mLon[i] > maxLon) maxLon = mLon[i];
    }
    float[] spanRes = new float[1];
    Location.distanceBetween(minLat, minLon, maxLat, maxLon, spanRes);
    if ((startEndMeters < 350f && spanRes[0] > 600f) || (n >= 8 && startEndMeters < 200f))
      return "LOOP";

    double bearing = ((res[1] % 360.0) + 360.0) % 360.0;
    return CARDINALS[(int) Math.round(bearing / 45.0) % 8];
  }

  private static double latToY(double lat)
  {
    return Math.toDegrees(Math.log(Math.tan(Math.PI / 4 + Math.toRadians(lat) / 2)));
  }

  @Override
  protected void onSizeChanged(int w, int h, int oldw, int oldh)
  {
    super.onSizeChanged(w, h, oldw, oldh);
    if (w <= 0 || h <= 0)
      return;
    mClipRect.set(0f, 0f, w, h);
    mClipPath.reset();
    mClipPath.addRoundRect(mClipRect, mCornerRadius, mCornerRadius, Path.Direction.CW);
    mBorderRect.set(mBorderInset, mBorderInset, w - mBorderInset, h - mBorderInset);
  }

  @Override
  protected void onDraw(@NonNull Canvas canvas)
  {
    int vw = getWidth();
    int vh = getHeight();
    if (vw <= 0 || vh <= 0)
      return;

    int save = canvas.save();
    canvas.clipPath(mClipPath);
    canvas.drawRect(mClipRect, mBgPaint);

    float x1 = vw / 3f;
    float x2 = 2f * vw / 3f;
    float y1 = vh / 3f;
    float y2 = 2f * vh / 3f;
    canvas.drawLine(0f, y1, vw, y1, mGridPaint);
    canvas.drawLine(0f, y2, vw, y2, mGridPaint);
    canvas.drawLine(x1, 0f, x1, vh, mGridPaint);
    canvas.drawLine(x2, 0f, x2, vh, mGridPaint);

    if (!hasTrack())
    {
      // Centered vector route-download glyph: vertical arrow down onto a base tray.
      float cx = vw * 0.5f;
      float cy = vh * 0.5f;
      float r = Math.min(vw, vh) * 0.18f;
      mPlaceholderPath.reset();
      mPlaceholderPath.moveTo(cx, cy - r * 1.05f);
      mPlaceholderPath.lineTo(cx, cy + r * 0.55f);
      mPlaceholderPath.moveTo(cx - r * 0.55f, cy + r * 0.05f);
      mPlaceholderPath.lineTo(cx, cy + r * 0.55f);
      mPlaceholderPath.lineTo(cx + r * 0.55f, cy + r * 0.05f);
      mPlaceholderPath.moveTo(cx - r * 0.85f, cy + r * 1.05f);
      mPlaceholderPath.lineTo(cx + r * 0.85f, cy + r * 1.05f);
      canvas.drawPath(mPlaceholderPath, mGlyphPaint);
    }
    else
    {
      int n = Math.min(mLat.length, mLon.length);
      double minX = Double.MAX_VALUE, maxX = -Double.MAX_VALUE, minY = Double.MAX_VALUE, maxY = -Double.MAX_VALUE;
      for (int i = 0; i < n; i++)
      {
        double x = mLon[i];
        double y = latToY(mLat[i]);
        if (x < minX) minX = x;
        if (x > maxX) maxX = x;
        if (y < minY) minY = y;
        if (y > maxY) maxY = y;
      }
      float padL = dp(8f);
      float padT = dp(11f);
      float padR = dp(12f);
      float padB = dp(8f);
      float w = vw - padL - padR;
      float h = vh - padT - padB;
      double span = Math.max(Math.max((maxX - minX) / w, (maxY - minY) / h), 1e-9);
      float ox = padL + (float) (w - (maxX - minX) / span) / 2f;
      float oy = padT + (float) (h - (maxY - minY) / span) / 2f;

      mRoutePath.reset();
      for (int i = 0; i < n; i++)
      {
        mXs[i] = ox + (float) ((mLon[i] - minX) / span);
        mYs[i] = oy + (float) ((maxY - latToY(mLat[i])) / span);
        if (i == 0)
          mRoutePath.moveTo(mXs[i], mYs[i]);
        else
          mRoutePath.lineTo(mXs[i], mYs[i]);
      }

      canvas.drawPath(mRoutePath, mGlowPaint);
      canvas.drawPath(mRoutePath, mLinePaint);

      float halo = dp(1.1f);
      float rStart = dp(2.6f);
      mDotPaint.setColor(0xFFFFFFFF);
      canvas.drawCircle(mXs[0], mYs[0], rStart + halo, mDotPaint);
      mDotPaint.setColor(START_GREEN);
      canvas.drawCircle(mXs[0], mYs[0], rStart, mDotPaint);

      float rEnd = dp(2.9f);
      mDotPaint.setColor(0xFFFFFFFF);
      canvas.drawCircle(mXs[n - 1], mYs[n - 1], rEnd + halo, mDotPaint);
      mDotPaint.setColor(mTheme.accent);
      canvas.drawCircle(mXs[n - 1], mYs[n - 1], rEnd, mDotPaint);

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

    canvas.restoreToCount(save);
    canvas.drawRoundRect(mBorderRect, mCornerRadius, mCornerRadius, mBorderPaint);
  }

  private float dp(float v)
  {
    return TypedValue.applyDimension(TypedValue.COMPLEX_UNIT_DIP, v, getResources().getDisplayMetrics());
  }
}

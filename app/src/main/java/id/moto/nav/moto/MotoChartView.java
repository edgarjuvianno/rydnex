package id.moto.nav.moto;

import android.annotation.SuppressLint;
import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.RectF;
import android.graphics.Typeface;
import android.util.TypedValue;
import android.view.MotionEvent;
import android.view.View;
import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import java.text.SimpleDateFormat;
import java.util.Date;
import java.util.Locale;

/// One per-second series of a trip as a line with a soft fill over a time axis. The peak gets a dot with its value;
/// a finger on the chart reads the value at that moment and reports the second to the listener.
final class MotoChartView extends View
{
  interface Listener
  {
    /// The second under the finger, or -1 when it lifts.
    void onScrub(int second);
  }

  private static final int kScrub = 0xFFFFD23F;

  private final Paint mLine = new Paint(Paint.ANTI_ALIAS_FLAG);
  private final Paint mFill = new Paint(Paint.ANTI_ALIAS_FLAG);
  private final Paint mGrid = new Paint(Paint.ANTI_ALIAS_FLAG);
  private final Paint mLabel = new Paint(Paint.ANTI_ALIAS_FLAG);
  private final Paint mPeak = new Paint(Paint.ANTI_ALIAS_FLAG);
  private final Paint mDot = new Paint(Paint.ANTI_ALIAS_FLAG);
  private final Paint mScrubLine = new Paint(Paint.ANTI_ALIAS_FLAG);
  private final Paint mScrubText = new Paint(Paint.ANTI_ALIAS_FLAG);
  private final Path mPath = new Path();
  private final Path mArea = new Path();
  private final SimpleDateFormat mTime = new SimpleDateFormat("HH:mm", Locale.ENGLISH);

  private float[] mValues = new float[0];
  private String mUnit = "";
  private boolean mSigned;
  private int mDecimals;
  @Nullable
  private String mTopTag;
  @Nullable
  private String mBottomTag;
  private long mStartMs;
  private int mScrubIndex = -1;
  @Nullable
  private Listener mListener;

  MotoChartView(@NonNull Context context, @NonNull MotoColors colors)
  {
    super(context);
    mLine.setStyle(Paint.Style.STROKE);
    mLine.setStrokeWidth(dp(2.5f));
    mLine.setStrokeJoin(Paint.Join.ROUND);
    mLine.setColor(colors.accent);
    mFill.setColor((colors.accent & 0x00FFFFFF) | 0x2E000000);
    mGrid.setStrokeWidth(dp(1));
    mGrid.setColor((colors.textDim & 0x00FFFFFF) | 0x33000000);
    mLabel.setColor(colors.textDim);
    mLabel.setTextSize(sp(12));
    mPeak.setColor(colors.text);
    mPeak.setTextSize(sp(13));
    mPeak.setTypeface(Typeface.DEFAULT_BOLD);
    mDot.setColor(colors.text);
    mScrubLine.setColor(kScrub);
    mScrubLine.setStrokeWidth(dp(2));
    mScrubText.setColor(0xFF000000);
    mScrubText.setTextSize(sp(12));
    mScrubText.setTypeface(Typeface.DEFAULT_BOLD);
  }

  void setListener(@Nullable Listener listener)
  {
    mListener = listener;
  }

  // Signed charts mark their largest swing each way; tags name the top and bottom halves (e.g. L and R).
  void setData(@NonNull float[] values, @NonNull String unit, boolean signed, int decimals, @Nullable String topTag,
               @Nullable String bottomTag, long startMs)
  {
    mValues = values;
    mUnit = unit;
    mSigned = signed;
    mDecimals = decimals;
    mTopTag = topTag;
    mBottomTag = bottomTag;
    mStartMs = startMs;
    mScrubIndex = -1;
    invalidate();
  }

  private float left()
  {
    return dp(mSigned && mTopTag != null ? 52 : 40);
  }

  private float right()
  {
    return getWidth() - dp(8);
  }

  @SuppressLint("ClickableViewAccessibility")
  @Override
  public boolean onTouchEvent(@NonNull MotionEvent e)
  {
    int n = mValues.length;
    if (n == 0)
      return false;
    switch (e.getActionMasked())
    {
    case MotionEvent.ACTION_DOWN, MotionEvent.ACTION_MOVE ->
    {
      getParent().requestDisallowInterceptTouchEvent(true);
      float f = (e.getX() - left()) / Math.max(1f, right() - left());
      int index = Math.max(0, Math.min(n - 1, Math.round(f * (n - 1))));
      if (index != mScrubIndex)
      {
        mScrubIndex = index;
        if (mListener != null)
          mListener.onScrub(index);
        invalidate();
      }
      return true;
    }
    case MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL ->
    {
      mScrubIndex = -1;
      if (mListener != null)
        mListener.onScrub(-1);
      invalidate();
      return true;
    }
    default ->
    {
      return true;
    }
    }
  }

  @Override
  protected void onDraw(@NonNull Canvas canvas)
  {
    float left = left();
    float right = right();
    float top = dp(10);
    float bottom = getHeight() - dp(24);
    if (right <= left || bottom <= top)
      return;

    int n = mValues.length;
    float min = Float.POSITIVE_INFINITY;
    float max = Float.NEGATIVE_INFINITY;
    int hiIndex = -1;
    int loIndex = -1;
    for (int i = 0; i < n; i++)
    {
      float v = mValues[i];
      if (Float.isNaN(v))
        continue;
      if (v > max)
      {
        max = v;
        hiIndex = i;
      }
      if (v < min)
      {
        min = v;
        loIndex = i;
      }
    }
    if (hiIndex < 0)
    {
      mLabel.setTextAlign(Paint.Align.CENTER);
      canvas.drawText(MotoI18n.t("No data"), (left + right) / 2, (top + bottom) / 2, mLabel);
      return;
    }

    float lo;
    float hi;
    if (mSigned)
    {
      hi = Math.max(1f, Math.max(Math.abs(min), Math.abs(max))) * 1.15f;
      lo = -hi;
    }
    else
    {
      // Altitude rarely starts at sea level, so the axis hugs the ride instead of starting at zero.
      float span = Math.max(1f, max - min);
      lo = min > 0 && min > span ? min - span * 0.1f : Math.min(0, min);
      hi = max + span * 0.15f;
    }
    float base = mSigned ? 0 : lo;
    float baseY = y(base, lo, hi, top, bottom);

    // Grid and labels: top, middle (or zero), bottom.
    mLabel.setTextAlign(Paint.Align.RIGHT);
    float mid = (lo + hi) / 2;
    float[] marks = {hi, mSigned ? 0 : mid, lo};
    for (int i = 0; i < 3; i++)
    {
      float my = y(marks[i], lo, hi, top, bottom);
      canvas.drawLine(left, my, right, my, mGrid);
      String tag = i == 0 ? mTopTag : i == 2 ? mBottomTag : null;
      String text = mSigned ? (tag != null ? tag + " " : "") + format(Math.abs(marks[i])) : format(marks[i]);
      canvas.drawText(text, left - dp(6), my + dp(4), mLabel);
    }
    // Time axis: start, middle, end.
    float timeY = bottom + dp(18);
    mLabel.setTextAlign(Paint.Align.LEFT);
    canvas.drawText(time(0), left, timeY, mLabel);
    mLabel.setTextAlign(Paint.Align.CENTER);
    canvas.drawText(time(n / 2), (left + right) / 2, timeY, mLabel);
    mLabel.setTextAlign(Paint.Align.RIGHT);
    canvas.drawText(time(n - 1), right, timeY, mLabel);

    // One averaged point per ~2 dp column; gaps (NaN) break the line.
    // Buckets containing hiIndex/loIndex preserve the exact extreme point(s) so the peak dot never floats.
    int columns = Math.max(1, Math.min(n, (int) ((right - left) / dp(2))));
    mPath.reset();
    mArea.reset();
    boolean open = false;
    float lastX = 0;
    for (int c = 0; c < columns; c++)
    {
      int from = (int) ((long) c * n / columns);
      int to = Math.min(n, Math.max(from + 1, (int) ((long) (c + 1) * n / columns)));
      float sum = 0;
      int count = 0;
      for (int i = from; i < to; i++)
        if (!Float.isNaN(mValues[i]))
        {
          sum += mValues[i];
          count++;
        }
      if (count == 0)
      {
        if (open)
          mArea.lineTo(lastX, baseY);
        open = false;
        continue;
      }
      boolean hasHi = hiIndex >= from && hiIndex < to;
      boolean hasLo = loIndex >= from && loIndex < to && loIndex != hiIndex;
      int pts = (hasHi && hasLo) ? 2 : 1;
      for (int p = 0; p < pts; p++)
      {
        float px;
        float val;
        if (hasHi && hasLo)
        {
          int idx = p == 0 ? Math.min(hiIndex, loIndex) : Math.max(hiIndex, loIndex);
          px = xOf(idx, left, right);
          val = mValues[idx];
        }
        else if (hasHi || hasLo)
        {
          int idx = hasHi ? hiIndex : loIndex;
          px = xOf(idx, left, right);
          val = mValues[idx];
        }
        else
        {
          px = left + (columns == 1 ? 0.5f : c / (float) (columns - 1)) * (right - left);
          val = sum / count;
        }
        float py = y(val, lo, hi, top, bottom);
        if (!open)
        {
          mPath.moveTo(px, py);
          mArea.moveTo(px, baseY);
          mArea.lineTo(px, py);
          open = true;
        }
        else
        {
          mPath.lineTo(px, py);
          mArea.lineTo(px, py);
        }
        lastX = px;
      }
    }
    if (open)
      mArea.lineTo(lastX, baseY);
    canvas.drawPath(mArea, mFill);
    canvas.drawPath(mPath, mLine);

    // While reading a moment, the peak labels would collide with its pill.
    if (mScrubIndex < 0)
      peak(canvas, hiIndex, lo, hi, top, bottom, left, right, true);
    if (mScrubIndex < 0 && mSigned && min < 0)
      peak(canvas, loIndex, lo, hi, top, bottom, left, right, false);

    if (mScrubIndex >= 0)
    {
      float x = xOf(mScrubIndex, left, right);
      canvas.drawLine(x, top, x, bottom, mScrubLine);
      float v = mValues[mScrubIndex];
      String text = time(mScrubIndex) + " · " + (Float.isNaN(v) ? "–" : valueText(v));
      float w = mScrubText.measureText(text) + dp(14);
      float bx = Math.max(left, Math.min(right - w, x - w / 2));
      RectF pill = new RectF(bx, top, bx + w, top + dp(20));
      canvas.drawRoundRect(pill, dp(10), dp(10), mScrubLine);
      canvas.drawText(text, bx + dp(7), top + dp(14), mScrubText);
    }
  }

  private void peak(@NonNull Canvas canvas, int index, float lo, float hi, float top, float bottom, float left,
                    float right, boolean upper)
  {
    float v = mValues[index];
    float x = xOf(index, left, right);
    float py = y(v, lo, hi, top, bottom);
    canvas.drawCircle(x, py, dp(4.5f), mDot);
    String label = valueText(v);
    float w = mPeak.measureText(label);
    // Kept inside the chart: flips left near the right edge, below near the top.
    float lx = x + dp(8) + w > right ? x - dp(8) - w : x + dp(8);
    float ly = upper ? (py - dp(8) < top + dp(12) ? py + dp(18) : py - dp(8))
                     : (py + dp(18) > bottom ? py - dp(8) : py + dp(18));
    canvas.drawText(label, lx, ly, mPeak);
  }

  @NonNull
  private String valueText(float v)
  {
    if (!mSigned)
      return format(v) + unitSuffix(mUnit);
    // Signed values read as a size and a side: "32° L", or "2.3 m/s² braking" rather than a minus sign.
    String tag = mTopTag != null ? (v >= 0 ? mTopTag : mBottomTag) : (v < 0 ? "braking" : "");
    return format(Math.abs(v)) + unitSuffix(mUnit) + (tag == null || tag.isEmpty() ? "" : " " + tag);
  }

  private float xOf(int index, float left, float right)
  {
    int n = mValues.length;
    return left + (n <= 1 ? 0.5f : index / (float) (n - 1)) * (right - left);
  }

  @NonNull
  private String time(int second)
  {
    return mTime.format(new Date(mStartMs + second * 1000L));
  }

  // Degrees sit right against the number; other units get a space.
  @NonNull
  static String unitSuffix(@NonNull String unit)
  {
    return unit.isEmpty() || unit.equals("°") ? unit : " " + unit;
  }

  private static float y(float v, float lo, float hi, float top, float bottom)
  {
    return bottom - (v - lo) / (hi - lo) * (bottom - top);
  }

  @NonNull
  private String format(float v)
  {
    return mDecimals == 0 ? String.valueOf(Math.round(v)) : String.format(Locale.US, "%." + mDecimals + "f", v);
  }

  private float dp(float value)
  {
    return TypedValue.applyDimension(TypedValue.COMPLEX_UNIT_DIP, value, getResources().getDisplayMetrics());
  }

  private float sp(float value)
  {
    return TypedValue.applyDimension(
        TypedValue.COMPLEX_UNIT_SP, MotoUiScale.sp(getContext(), value), getResources().getDisplayMetrics());
  }
}

package id.moto.link;

import android.content.ContentResolver;
import android.content.ContentValues;
import android.content.Intent;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.Path;
import android.net.Uri;
import android.os.Bundle;
import android.os.Environment;
import android.provider.MediaStore;
import android.view.View;
import android.view.ViewGroup;
import android.widget.LinearLayout;
import android.widget.TextView;
import android.widget.Toast;
import id.moto.link.protocol.Gpx;
import id.moto.link.protocol.RideGpx;
import id.moto.link.protocol.Rides;
import java.io.IOException;
import java.io.OutputStream;
import java.nio.charset.StandardCharsets;
import java.text.SimpleDateFormat;
import java.util.ArrayList;
import java.util.Date;
import java.util.List;
import java.util.Locale;

/// One ride: downloads it first, then shows the route, six numbers and a chart, and saves or shares it as GPX.
public final class RideDetailActivity extends LinkScreen implements RidesRepo.Listener
{
  private RidesRepo mRepo;
  private long mId;
  private boolean mAltitude;
  private Uri mSaved;
  private ChartView mChart;
  private TextView mPeakReadout;
  private TextView mSpeedTab;
  private TextView mAltitudeTab;
  private int[] mSpeedValues;
  private int[] mAltitudeValues;
  private MapPreview mPreviewMap;
  private boolean mResumed;

  @Override
  protected void onCreate(Bundle savedInstanceState)
  {
    super.onCreate(savedInstanceState);
    mRepo = RidesRepo.get(this);
    mId = getIntent().getLongExtra("id", 0);
    setScreenTitle(I18n.t("Ride"));
  }

  @Override
  protected void onStart()
  {
    super.onStart();
    if (mPreviewMap != null)
      mPreviewMap.onStart();
    mRepo.addListener(this);
    mRepo.open(mId);
    render();
  }

  @Override
  protected void onResume()
  {
    super.onResume();
    mResumed = true;
    if (mPreviewMap != null)
      mPreviewMap.onResume();
  }

  @Override
  protected void onPause()
  {
    mResumed = false;
    if (mPreviewMap != null)
      mPreviewMap.onPause();
    super.onPause();
  }

  @Override
  protected void onStop()
  {
    if (mPreviewMap != null)
      mPreviewMap.onStop();
    super.onStop();
    mRepo.removeListener(this);
  }

  @Override
  public void onLowMemory()
  {
    super.onLowMemory();
    if (mPreviewMap != null)
      mPreviewMap.onLowMemory();
  }

  @Override
  protected void onDestroy()
  {
    destroyPreviewMap();
    super.onDestroy();
  }

  private void destroyPreviewMap()
  {
    if (mPreviewMap != null)
    {
      mPreviewMap.onPause();
      mPreviewMap.onStop();
      mPreviewMap.onDestroy();
      mPreviewMap = null;
    }
  }

  @Override
  public void onRidesChanged()
  {
    render();
  }

  private void render()
  {
    destroyPreviewMap();
    mBody.removeAllViews();
    mChart = null;
    mPeakReadout = null;
    mSpeedTab = null;
    mAltitudeTab = null;
    mSpeedValues = null;
    mAltitudeValues = null;
    RidesRepo.State st = mRepo.state(mId);
    Rides.Summary s = mRepo.summary(mId);
    Rides.Track t = st.phase == RidesRepo.Phase.READY ? mRepo.track(mId) : null;
    if (t == null)
    {
      LinearLayout c = card();
      String msg;
      switch (st.phase)
      {
      case LOADING: msg = I18n.t("Downloading from RYDNEX…") + (st.total > 0 ? " " + st.got + "/" + st.total : ""); break;
      case GONE: msg = I18n.t("RYDNEX no longer has this ride."); break;
      default: msg = I18n.t("Connect to RYDNEX to download this ride.");
      }
      c.addView(text(msg, 16, true, mText));
      if (st.phase == RidesRepo.Phase.LOADING)
      {
        TextView cancel = pill(I18n.t("Cancel"), false);
        cancel.setOnClickListener(v -> mRepo.cancel(mId));
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT,
                                                                     ViewGroup.LayoutParams.WRAP_CONTENT);
        lp.topMargin = dp(10);
        c.addView(cancel, lp);
      }
      else if (st.phase != RidesRepo.Phase.GONE)
      {
        TextView retry = pill(I18n.t("Try again"), true);
        retry.setOnClickListener(v -> mRepo.open(mId));
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT,
                                                                     ViewGroup.LayoutParams.WRAP_CONTENT);
        lp.topMargin = dp(10);
        c.addView(retry, lp);
      }
      mBody.addView(c);
      return;
    }

    SimpleDateFormat day = new SimpleDateFormat("EEE d MMM yyyy · HH:mm", I18n.locale());
    long startMs = mId * 1000;
    TextView when = text(day.format(new Date(startMs)), 18, true, mText);
    when.setPadding(dp(4), dp(4), 0, 0);
    mBody.addView(when);
    if (t.size() >= 2)
    {
      List<Gpx.Point> pts = new ArrayList<>();
      pts.add(new Gpx.Point("", t.lat[0], t.lon[0], false));
      pts.add(new Gpx.Point("", t.lat[t.size() - 1], t.lon[t.size() - 1], false));
      double[] line = new double[t.size() * 2];
      for (int i = 0; i < t.size(); i++)
      {
        line[2 * i] = t.lat[i];
        line[2 * i + 1] = t.lon[i];
      }
      MapPreview map = new MapPreview(this, new Gpx.Trip("", pts, line, s == null ? 0 : s.meters, 1, 0),
                                      mTheme.subtle, mAccent, mOk, mDark);
      mPreviewMap = map;
      if (mResumed)
      {
        map.onStart();
        map.onResume();
      }
      LinearLayout.LayoutParams mlp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, dp(220));
      mlp.topMargin = dp(8);
      mlp.bottomMargin = dp(12);
      mBody.addView(map, mlp);
      String statsSub = s == null ? ""
                                  : RidesActivity.km(s.meters) + " · " + RidesActivity.duration(s.movingMs) + " · "
                                        + Math.round(s.maxKmh) + " km/h";
      map.setOnClickListener(v -> InteractiveMap.showRide(this, day.format(new Date(startMs)), statsSub, line, mAccent));
    }
    if (s != null)
    {
      LinearLayout r1 = new LinearLayout(this);
      r1.addView(tile(I18n.t("Distance"), RidesActivity.km(s.meters), mText, 0));
      r1.addView(tile(I18n.t("Moving"), RidesActivity.duration(s.movingMs), mText, 1));
      r1.addView(tile(I18n.t("Average"), Math.round(s.avgKmh) + " km/h", mText, 2));
      LinearLayout.LayoutParams r1Lp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT,
                                                                     ViewGroup.LayoutParams.WRAP_CONTENT);
      r1Lp.bottomMargin = dp(10);
      mBody.addView(r1, r1Lp);
      LinearLayout r2 = new LinearLayout(this);
      r2.addView(tile(I18n.t("Top speed"), Math.round(s.maxKmh) + " km/h", mAccent, 0));
      r2.addView(tile(I18n.t("Climb"), t.ele == null ? "–" : s.climbM + " m", mText, 1));
      r2.addView(tile(I18n.t("Max lean"), s.maxLeanDeg < 0 ? "–" : s.maxLeanDeg + "°", mText, 2));
      LinearLayout.LayoutParams r2Lp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT,
                                                                     ViewGroup.LayoutParams.WRAP_CONTENT);
      r2Lp.bottomMargin = dp(12);
      mBody.addView(r2, r2Lp);
    }
    if (t.speedChart.length > 1 || t.altChart.length > 1)
    {
      mSpeedValues = t.speedChart;
      mAltitudeValues = t.altChart;
      LinearLayout c = card();
      LinearLayout tabs = new LinearLayout(this);
      tabs.setGravity(android.view.Gravity.CENTER_VERTICAL);
      mSpeedTab = pill(I18n.t("Speed"), !mAltitude);
      mSpeedTab.setOnClickListener(v -> showChart(false));
      mAltitudeTab = pill(I18n.t("Altitude"), mAltitude);
      mAltitudeTab.setOnClickListener(v -> showChart(true));
      LinearLayout.LayoutParams tl = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT,
                                                                   ViewGroup.LayoutParams.WRAP_CONTENT);
      tl.rightMargin = dp(8);
      tabs.addView(mSpeedTab, tl);
      tabs.addView(mAltitudeTab);
      mPeakReadout = text(peakLabel(mAltitude, mAltitude ? mAltitudeValues : mSpeedValues), 13, true, mAccent);
      mPeakReadout.setGravity(android.view.Gravity.END);
      tabs.addView(mPeakReadout, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
      c.addView(tabs);
      mChart = new ChartView(mAltitude ? mAltitudeValues : mSpeedValues);
      LinearLayout.LayoutParams clp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, dp(130));
      clp.topMargin = dp(8);
      c.addView(mChart, clp);
      mBody.addView(c);
    }
    if (s != null && t.size() > 1 && s.meters / (t.size() - 1) >= 90)
    {
      TextView rough = text(I18n.t("Recorded before RYDNEX 2.7: the route is rough."), 13, false, mWarn);
      rough.setPadding(dp(4), 0, dp(4), dp(8));
      mBody.addView(rough);
    }

    LinearLayout row = new LinearLayout(this);
    TextView save = pill(mSaved == null ? I18n.t("Save GPX") : I18n.t("Open GPX"), true);
    save.setOnClickListener(v -> {
      if (mSaved == null)
        saveGpx(t);
      else
      {
        Intent view = new Intent(Intent.ACTION_VIEW).setDataAndType(mSaved, "application/gpx+xml")
                          .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION);
        if (view.resolveActivity(getPackageManager()) == null)
        {
          Toast.makeText(this, I18n.t("Saved in Downloads/RYDNEX"), Toast.LENGTH_SHORT).show();
          return;
        }
        try
        {
          startActivity(view);
        }
        catch (android.content.ActivityNotFoundException e)
        {
          Toast.makeText(this, I18n.t("Saved in Downloads/RYDNEX"), Toast.LENGTH_SHORT).show();
        }
      }
    });
    TextView share = pill(I18n.t("Share GPX"), false);
    share.setOnClickListener(v -> {
      if (mSaved == null && !saveGpx(t))
        return;
      startActivity(Intent.createChooser(new Intent(Intent.ACTION_SEND).setType("application/gpx+xml")
                                             .putExtra(Intent.EXTRA_STREAM, mSaved)
                                             .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION),
                                         null));
    });
    LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f);
    lp.rightMargin = dp(12);
    row.addView(save, lp);
    row.addView(share, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
    LinearLayout.LayoutParams rlp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT,
                                                                  ViewGroup.LayoutParams.WRAP_CONTENT);
    rlp.topMargin = 0;
    mBody.addView(row, rlp);
  }

  private void showChart(boolean altitude)
  {
    if (mAltitude == altitude || mChart == null)
      return;
    mAltitude = altitude;
    int[] values = altitude ? mAltitudeValues : mSpeedValues;
    mChart.setValues(values);
    if (mPeakReadout != null)
      mPeakReadout.setText(peakLabel(altitude, values));
    styleTab(mSpeedTab, !altitude);
    styleTab(mAltitudeTab, altitude);
  }

  private static String peakLabel(boolean altitude, int[] values)
  {
    if (values == null || values.length == 0)
      return "";
    int max = Integer.MIN_VALUE;
    for (int v : values)
      if (v > max) max = v;
    return altitude ? I18n.t("Max ") + max + " m" : I18n.t("Peak ") + max + " km/h";
  }

  private void styleTab(TextView tab, boolean active)
  {
    tab.setTextColor(active ? 0xFFFFFFFF : mText);
    tab.setBackground(active ? LinkTheme.rounded(mAccent, 0, 0, dp(14))
                             : LinkTheme.rounded(mHigh, Math.max(1, dp(1)), mStroke, dp(14)));
  }

  private boolean saveGpx(Rides.Track t)
  {
    String name = new SimpleDateFormat("yyyy-MM-dd HH-mm", Locale.ENGLISH).format(new Date(mId * 1000));
    String gpx = RideGpx.write(t, "RYDNEX ride " + name);
    Uri uri;
    if (android.os.Build.VERSION.SDK_INT >= 29)
    {
      uri = Api29.saveGpx(getContentResolver(), name, gpx);
    }
    else
    {
      java.io.File dir = new java.io.File(getExternalFilesDir(Environment.DIRECTORY_DOWNLOADS), "RYDNEX");
      if (!dir.exists())
        dir.mkdirs();
      java.io.File outFile = new java.io.File(dir, "RYDNEX ride " + name + ".gpx");
      try (java.io.FileOutputStream out = new java.io.FileOutputStream(outFile))
      {
        out.write(gpx.getBytes(StandardCharsets.UTF_8));
        uri = androidx.core.content.FileProvider.getUriForFile(this, "id.moto.link.fileprovider", outFile);
      }
      catch (IOException e)
      {
        uri = null;
      }
    }
    if (uri == null)
    {
      Toast.makeText(this, I18n.t("Could not save the file."), Toast.LENGTH_LONG).show();
      return false;
    }
    mSaved = uri;
    Toast.makeText(this, I18n.t("Saved in Downloads/RYDNEX"), Toast.LENGTH_SHORT).show();
    render();
    return true;
  }

  @androidx.annotation.RequiresApi(29)
  private static final class Api29
  {
    static Uri saveGpx(ContentResolver cr, String name, String gpx)
    {
      ContentValues v = new ContentValues();
      v.put(MediaStore.Downloads.DISPLAY_NAME, "RYDNEX ride " + name + ".gpx");
      v.put(MediaStore.Downloads.MIME_TYPE, "application/gpx+xml");
      v.put(MediaStore.Downloads.RELATIVE_PATH, Environment.DIRECTORY_DOWNLOADS + "/RYDNEX");
      String file = "RYDNEX ride " + name + ".gpx";
      cr.delete(MediaStore.Downloads.EXTERNAL_CONTENT_URI,
                MediaStore.Downloads.DISPLAY_NAME + "=? AND " + MediaStore.Downloads.RELATIVE_PATH + " LIKE ?",
                new String[] {file, Environment.DIRECTORY_DOWNLOADS + "/RYDNEX%"});
      Uri uri = cr.insert(MediaStore.Downloads.EXTERNAL_CONTENT_URI, v);
      try (OutputStream out = uri == null ? null : cr.openOutputStream(uri))
      {
        if (out == null)
          throw new IOException("no output");
        out.write(gpx.getBytes(StandardCharsets.UTF_8));
        return uri;
      }
      catch (IOException e)
      {
        if (uri != null)
          cr.delete(uri, null, null);
        return null;
      }
    }
  }

  private View tile(String label, String value, int valueColor, int col)
  {
    LinearLayout c = card();
    c.setPadding(dp(12), dp(10), dp(12), dp(10));
    TextView lbl = label(label, mDim);
    lbl.setSingleLine(true);
    lbl.setEllipsize(android.text.TextUtils.TruncateAt.END);
    c.addView(lbl);
    TextView val = text(value, 19, true, valueColor);
    val.setSingleLine(true);
    val.setEllipsize(android.text.TextUtils.TruncateAt.END);
    c.addView(val);
    LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.MATCH_PARENT, 1f);
    lp.leftMargin = col == 0 ? 0 : dp(10);
    lp.rightMargin = 0;
    lp.bottomMargin = 0;
    c.setLayoutParams(lp);
    return c;
  }

  private final class ChartView extends View
  {
    private int[] mValues;
    private final Paint mPaint = new Paint(Paint.ANTI_ALIAS_FLAG);

    ChartView(int[] values)
    {
      super(RideDetailActivity.this);
      mValues = values;
    }

    void setValues(int[] values)
    {
      mValues = values;
      invalidate();
    }

    @Override
    protected void onDraw(Canvas canvas)
    {
      if (mValues == null || mValues.length < 2)
        return;
      int min = Integer.MAX_VALUE;
      int max = Integer.MIN_VALUE;
      int peakIdx = 0;
      for (int i = 0; i < mValues.length; i++)
      {
        int v = mValues[i];
        min = Math.min(min, v);
        if (v > max)
        {
          max = v;
          peakIdx = i;
        }
      }
      if (max == min)
        max = min + 1;
      float left = dp(48);
      float rightPad = dp(8);
      float w = getWidth() - left - rightPad;
      float h = getHeight() - dp(16);
      Path p = new Path();
      float peakX = left;
      float peakY = dp(8);
      for (int i = 0; i < mValues.length; i++)
      {
        float x = left + w * i / (mValues.length - 1);
        float y = dp(8) + h * (1 - (mValues[i] - min) / (float) (max - min));
        if (i == peakIdx)
        {
          peakX = x;
          peakY = y;
        }
        if (i == 0)
          p.moveTo(x, y);
        else
          p.lineTo(x, y);
      }
      mPaint.setStyle(Paint.Style.STROKE);
      mPaint.setStrokeWidth(dp(2));
      mPaint.setColor(mAccent);
      mPaint.setStrokeJoin(Paint.Join.ROUND);
      canvas.drawPath(p, mPaint);

      mPaint.setStyle(Paint.Style.FILL);
      mPaint.setColor(0xFFFFFFFF);
      canvas.drawCircle(peakX, peakY, dp(5), mPaint);
      mPaint.setColor(mAccent);
      canvas.drawCircle(peakX, peakY, dp(3), mPaint);

      mPaint.setColor(mDim);
      mPaint.setTextSize(dp(11));
      canvas.drawText(String.valueOf(max), 0, dp(14), mPaint);
      canvas.drawText(String.valueOf(min), 0, getHeight() - dp(4), mPaint);
      mPaint.setStrokeWidth(dp(1));
      mPaint.setColor(mStroke);
      canvas.drawLine(left, getHeight() - dp(8), getWidth() - rightPad, getHeight() - dp(8), mPaint);
    }
  }
}

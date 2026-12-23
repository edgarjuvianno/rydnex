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
  private TextView mChartUnit;
  private TextView mSpeedTab;
  private TextView mAltitudeTab;
  private int[] mSpeedValues;
  private int[] mAltitudeValues;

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
    mRepo.addListener(this);
    mRepo.open(mId);
    render();
  }

  @Override
  protected void onStop()
  {
    super.onStop();
    mRepo.removeListener(this);
  }

  @Override
  public void onRidesChanged()
  {
    render();
  }

  private void render()
  {
    mBody.removeAllViews();
    mChart = null;
    mChartUnit = null;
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
                                      mDark ? 0xFF1C2A3A : 0xFFC9D3DD, mAccent, mOk, mDark);
      LinearLayout.LayoutParams mlp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, dp(220));
      mlp.topMargin = dp(8);
      mlp.bottomMargin = dp(12);
      mBody.addView(map, mlp);
      map.setOnClickListener(v -> InteractiveMap.show(this, I18n.t("Ride route"), 0, 0, -1, line, mAccent,
                                                      mDark));
    }
    if (s != null)
    {
      LinearLayout r1 = new LinearLayout(this);
      r1.setPadding(0, 0, 0, 0);
      r1.addView(tile(I18n.t("Distance"), RidesActivity.km(s.meters)));
      r1.addView(tile(I18n.t("Moving"), RidesActivity.duration(s.movingMs)));
      r1.addView(tile(I18n.t("Average"), Math.round(s.avgKmh) + " km/h"));
      mBody.addView(r1);
      LinearLayout r2 = new LinearLayout(this);
      r2.addView(tile(I18n.t("Top speed"), Math.round(s.maxKmh) + " km/h"));
      r2.addView(tile(I18n.t("Climb"), t.ele == null ? "–" : s.climbM + " m"));
      r2.addView(tile(I18n.t("Max lean"), s.maxLeanDeg < 0 ? "–" : s.maxLeanDeg + "°"));
      mBody.addView(r2);
    }
    if (t.speedChart.length > 1 || t.altChart.length > 1)
    {
      mSpeedValues = t.speedChart;
      mAltitudeValues = t.altChart;
      LinearLayout c = card();
      LinearLayout tabs = new LinearLayout(this);
      mSpeedTab = pill(I18n.t("Speed"), !mAltitude);
      mSpeedTab.setOnClickListener(v -> showChart(false));
      mAltitudeTab = pill(I18n.t("Altitude"), mAltitude);
      mAltitudeTab.setOnClickListener(v -> showChart(true));
      LinearLayout.LayoutParams tl = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT,
                                                                   ViewGroup.LayoutParams.WRAP_CONTENT);
      tl.rightMargin = dp(8);
      tabs.addView(mSpeedTab, tl);
      tabs.addView(mAltitudeTab);
      c.addView(tabs);
      mChartUnit = text(mAltitude ? "m" : "km/h", 12, false, mDim);
      mChartUnit.setPadding(dp(4), dp(8), 0, 0);
      c.addView(mChartUnit);
      mChart = new ChartView(mAltitude ? mAltitudeValues : mSpeedValues);
      c.addView(mChart, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, dp(120)));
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
        startActivity(new Intent(Intent.ACTION_VIEW).setDataAndType(mSaved, "application/gpx+xml")
                          .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION));
    });
    TextView share = pill(I18n.t("Share"), false);
    share.setOnClickListener(v -> {
      if (mSaved == null && !saveGpx(t))
        return;
      startActivity(Intent.createChooser(new Intent(Intent.ACTION_SEND).setType("application/gpx+xml")
                                             .putExtra(Intent.EXTRA_STREAM, mSaved)
                                             .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION),
                                         null));
    });
    LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f);
    lp.rightMargin = dp(8);
    row.addView(save, lp);
    row.addView(share, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
    LinearLayout.LayoutParams rlp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT,
                                                                  ViewGroup.LayoutParams.WRAP_CONTENT);
    rlp.topMargin = dp(8);
    mBody.addView(row, rlp);
  }

  private void showChart(boolean altitude)
  {
    if (mAltitude == altitude || mChart == null)
      return;
    mAltitude = altitude;
    mChart.setValues(altitude ? mAltitudeValues : mSpeedValues);
    mChartUnit.setText(altitude ? "m" : "km/h");
    styleTab(mSpeedTab, !altitude);
    styleTab(mAltitudeTab, altitude);
  }

  private void styleTab(TextView tab, boolean active)
  {
    tab.setTextColor(active ? 0xFFFFFFFF : mText);
    tab.setBackground(rounded(active ? mAccent : mHigh, dp(24)));
  }

  private boolean saveGpx(Rides.Track t)
  {
    String name = new SimpleDateFormat("yyyy-MM-dd HH-mm", Locale.ENGLISH).format(new Date(mId * 1000));
    ContentResolver cr = getContentResolver();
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
      out.write(RideGpx.write(t, "RYDNEX ride " + name).getBytes(StandardCharsets.UTF_8));
    }
    catch (IOException e)
    {
      if (uri != null)
        cr.delete(uri, null, null);
      Toast.makeText(this, I18n.t("Could not save the file."), Toast.LENGTH_LONG).show();
      return false;
    }
    mSaved = uri;
    Toast.makeText(this, I18n.t("Saved in Downloads/RYDNEX"), Toast.LENGTH_SHORT).show();
    render();
    return true;
  }

  private View tile(String label, String value)
  {
    LinearLayout c = card();
    c.setPadding(dp(12), dp(10), dp(12), dp(10));
    c.addView(label(label, mDim));
    c.addView(text(value, 18, true, mText));
    LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.MATCH_PARENT, 1f);
    lp.leftMargin = dp(4);
    lp.rightMargin = dp(4);
    lp.bottomMargin = dp(8);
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
      if (mValues.length < 2)
        return;
      int min = Integer.MAX_VALUE;
      int max = Integer.MIN_VALUE;
      for (int v : mValues)
      {
        min = Math.min(min, v);
        max = Math.max(max, v);
      }
      if (max == min)
        max = min + 1;
      float left = dp(52);
      float w = getWidth() - left;
      float h = getHeight() - dp(12);
      Path p = new Path();
      for (int i = 0; i < mValues.length; i++)
      {
        float x = left + w * i / (mValues.length - 1);
        float y = dp(6) + h * (1 - (mValues[i] - min) / (float) (max - min));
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
      mPaint.setColor(mDim);
      mPaint.setTextSize(dp(11));
      canvas.drawText(String.valueOf(max), 0, dp(14), mPaint);
      canvas.drawText(String.valueOf(min), 0, getHeight() - dp(4), mPaint);
      mPaint.setStrokeWidth(dp(1));
      mPaint.setColor(mHigh);
      canvas.drawLine(left, getHeight() - dp(6), getWidth(), getHeight() - dp(6), mPaint);
    }
  }
}

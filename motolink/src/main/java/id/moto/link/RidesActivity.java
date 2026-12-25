package id.moto.link;

import android.content.Intent;
import android.os.Bundle;
import android.text.TextUtils;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.widget.LinearLayout;
import android.widget.TextView;
import id.moto.link.protocol.Rides;
import java.text.SimpleDateFormat;
import java.util.Date;
import java.util.Locale;

/// Rides recorded on RYDNEX: totals for the week, month and all time, then the latest rides. Tap one to open it.
public final class RidesActivity extends LinkScreen implements RidesRepo.Listener
{
  private RidesRepo mRepo;
  private boolean mAsked;

  @Override
  protected void onCreate(Bundle savedInstanceState)
  {
    super.onCreate(savedInstanceState);
    mRepo = RidesRepo.get(this);
    setScreenTitle(I18n.t("Rides"));
  }

  @Override
  protected void onStart()
  {
    super.onStart();
    mRepo.addListener(this);
    if (!mAsked && LinkService.isLinked())
    {
      mAsked = true;
      mRepo.requestList();
    }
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

  static String km(double meters)
  {
    return meters >= 100_000 ? String.format(Locale.US, "%.0f km", meters / 1000)
                             : String.format(Locale.US, "%.1f km", meters / 1000);
  }

  static String duration(long ms)
  {
    long min = Math.round(ms / 60000.0);
    return min >= 60 ? (min / 60) + " " + I18n.t("h") + " " + (min % 60) + " " + I18n.t("min") : min + " " + I18n.t("min");
  }

  private void render()
  {
    mBody.removeAllViews();
    Rides.RidesList list = mRepo.list();
    if (list == null)
    {
      TextView t = text(mRepo.listLoading() ? I18n.t("Loading rides…")
                        : LinkService.isLinked() ? I18n.t("No rides yet.")
                                                 : I18n.t("Connect to RYDNEX to see its rides."),
                        16, false, mDim);
      t.setPadding(dp(4), dp(8), dp(4), dp(8));
      mBody.addView(t);
      return;
    }
    LinearLayout totals = new LinearLayout(this);
    totals.addView(total(I18n.t("Week"), list.week, 0));
    totals.addView(total(I18n.t("Month"), list.month, dp(10)));
    totals.addView(total(I18n.t("All time"), list.all, dp(10)));
    LinearLayout.LayoutParams totalsLp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT,
                                                                       ViewGroup.LayoutParams.WRAP_CONTENT);
    totalsLp.bottomMargin = dp(12);
    mBody.addView(totals, totalsLp);
    if (!LinkService.isLinked())
    {
      TextView off = text(I18n.t("Not connected: showing the last list."), 14, false, mWarn);
      off.setPadding(dp(4), 0, dp(4), dp(12));
      mBody.addView(off);
    }
    if (list.rides.isEmpty())
      mBody.addView(text(I18n.t("No rides yet."), 16, false, mDim));
    SimpleDateFormat day = new SimpleDateFormat("EEE d MMM · HH:mm", I18n.locale());
    for (Rides.Summary s : list.rides)
    {
      LinearLayout c = card();
      c.setOrientation(LinearLayout.HORIZONTAL);
      c.setGravity(Gravity.CENTER_VERTICAL);
      c.setPadding(dp(12), dp(12), dp(14), dp(12));
      c.setBackground(mTheme.pressableCardBg(this));

      boolean onPhone = mRepo.onPhone(s.id);
      Rides.Track tr = onPhone ? mRepo.track(s.id) : null;
      LinkRadarView radar = new LinkRadarView(this, tr != null ? tr.lat : null, tr != null ? tr.lon : null, mTheme);
      LinearLayout.LayoutParams radarLp = new LinearLayout.LayoutParams(dp(60), dp(50));
      radarLp.rightMargin = dp(12);
      c.addView(radar, radarLp);

      LinearLayout info = new LinearLayout(this);
      info.setOrientation(LinearLayout.VERTICAL);

      LinearLayout head = new LinearLayout(this);
      head.setGravity(Gravity.CENTER_VERTICAL);
      TextView when = text(day.format(new Date(s.id * 1000)), 15, true, mText);
      when.setSingleLine(true);
      when.setEllipsize(TextUtils.TruncateAt.END);
      head.addView(when, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));

      TextView statusPill = text(onPhone ? I18n.t("On phone") : "BLE \u2193", 11, true, onPhone ? mOk : mDim);
      statusPill.setSingleLine(true);
      statusPill.setPadding(dp(7), dp(2), dp(7), dp(2));
      statusPill.setBackground(mTheme.recessedBg(this, 6));
      LinearLayout.LayoutParams pillLp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT,
                                                                       ViewGroup.LayoutParams.WRAP_CONTENT);
      pillLp.leftMargin = dp(8);
      head.addView(statusPill, pillLp);
      info.addView(head);

      android.text.SpannableStringBuilder stats = new android.text.SpannableStringBuilder();
      String distDur = km(s.meters) + " · " + duration(s.movingMs);
      stats.append(distDur, new android.text.style.StyleSpan(android.graphics.Typeface.BOLD), 0);
      stats.setSpan(new android.text.style.ForegroundColorSpan(mText), 0, distDur.length(), 0);
      int avgStart = stats.length();
      stats.append(" · " + Math.round(s.avgKmh) + " km/h · ");
      stats.setSpan(new android.text.style.ForegroundColorSpan(mDim), avgStart, stats.length(), 0);
      int maxStart = stats.length();
      stats.append(Math.round(s.maxKmh) + " km/h", new android.text.style.StyleSpan(android.graphics.Typeface.BOLD), 0);
      stats.setSpan(new android.text.style.ForegroundColorSpan(mAccent), maxStart, stats.length(), 0);
      TextView statsView = text("", 14, false, mDim);
      statsView.setText(stats);
      statsView.setSingleLine(true);
      statsView.setEllipsize(TextUtils.TruncateAt.END);
      statsView.setPadding(0, dp(4), 0, 0);
      info.addView(statsView);

      c.addView(info, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
      c.setOnClickListener(v -> startActivity(new Intent(this, RideDetailActivity.class).putExtra("id", s.id)));
      mBody.addView(c);
    }
  }

  private View total(String label, Rides.Totals t, int leftMargin)
  {
    LinearLayout c = card();
    c.setPadding(dp(12), dp(10), dp(12), dp(10));
    TextView lbl = text(label, 12.5f, true, mDim);
    lbl.setSingleLine(true);
    lbl.setEllipsize(TextUtils.TruncateAt.END);
    c.addView(lbl);
    TextView val = text(km(t.meters), 19, true, mText);
    val.setSingleLine(true);
    val.setEllipsize(TextUtils.TruncateAt.END);
    c.addView(val);
    TextView cnt = text(t.count + (t.count == 1 ? I18n.t(" ride") : I18n.t(" rides")), 13, false, mDim);
    cnt.setSingleLine(true);
    cnt.setEllipsize(TextUtils.TruncateAt.END);
    c.addView(cnt);
    LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f);
    lp.leftMargin = leftMargin;
    lp.bottomMargin = 0;
    c.setLayoutParams(lp);
    return c;
  }
}

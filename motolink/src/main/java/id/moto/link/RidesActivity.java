package id.moto.link;

import android.content.Intent;
import android.os.Bundle;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.widget.LinearLayout;
import android.widget.TextView;
import id.moto.link.protocol.Protocol;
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
    totals.addView(total(I18n.t("This week"), list.week));
    totals.addView(total(I18n.t("This month"), list.month));
    totals.addView(total(I18n.t("All time"), list.all));
    mBody.addView(totals);
    if (!LinkService.isLinked())
    {
      TextView off = text(I18n.t("Not connected: showing the last list."), 14, false, mWarn);
      off.setPadding(dp(4), dp(10), dp(4), 0);
      mBody.addView(off);
    }
    LinearLayout.LayoutParams gap = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, dp(10));
    mBody.addView(new View(this), gap);
    if (list.rides.isEmpty())
      mBody.addView(text(I18n.t("No rides yet."), 16, false, mDim));
    SimpleDateFormat day = new SimpleDateFormat("EEE d MMM · HH:mm", I18n.locale());
    for (Rides.Summary s : list.rides)
    {
      LinearLayout c = card();
      LinearLayout head = new LinearLayout(this);
      head.setGravity(Gravity.CENTER_VERTICAL);
      TextView when = text(day.format(new Date(s.id * 1000)), 16, true, mText);
      head.addView(when, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
      if (mRepo.onPhone(s.id))
        head.addView(text(I18n.t("On phone"), 12, true, mOk));
      head.addView(text("  ›", 20, false, mDim));
      c.addView(head);
      c.addView(text(km(s.meters) + " · " + duration(s.movingMs) + " · " + Math.round(s.avgKmh) + " km/h " + I18n.t("avg") + " · "
                         + Math.round(s.maxKmh) + " " + I18n.t("max"),
                     14, false, mDim));
      c.setOnClickListener(v -> startActivity(new Intent(this, RideDetailActivity.class).putExtra("id", s.id)));
      mBody.addView(c);
    }
  }

  private View total(String label, Rides.Totals t)
  {
    LinearLayout c = card();
    c.setPadding(dp(12), dp(10), dp(12), dp(10));
    c.addView(label(label, mAccent));
    c.addView(text(km(t.meters), 18, true, mText));
    c.addView(text(t.count + (t.count == 1 ? I18n.t(" ride") : I18n.t(" rides")), 13, false, mDim));
    LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f);
    lp.rightMargin = dp(6);
    c.setLayoutParams(lp);
    return c;
  }
}

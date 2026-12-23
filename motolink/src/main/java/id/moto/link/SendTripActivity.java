package id.moto.link;

import android.app.Activity;
import android.content.ContentResolver;
import android.content.Intent;
import android.database.Cursor;
import android.graphics.Insets;
import android.graphics.drawable.GradientDrawable;
import android.graphics.Typeface;
import android.net.Uri;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.provider.OpenableColumns;
import android.util.TypedValue;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.view.WindowInsets;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;
import id.moto.link.protocol.Gpx;
import id.moto.link.protocol.Messages;
import id.moto.link.protocol.Protocol;
import java.io.BufferedInputStream;
import java.io.IOException;
import java.io.InputStream;
import java.util.List;
import java.util.Locale;


/// Picks a .gpx file, shows what RYDNEX will get, and sends or queues it for one head unit.
public final class SendTripActivity extends Activity implements LinkState.Listener
{
  private static final int PICK = 1;

  private LinkState mState;
  private boolean mDark;
  private int mCard, mHigh, mText, mDim, mAccent, mOk, mWarn;
  private LinearLayout mBody;
  private TextView mBack;
  private final Handler mHandler = new Handler(Looper.getMainLooper());

  private Gpx.Trip mTrip;
  private String mError;
  private boolean mLoading;
  private String mTarget;
  private Boolean mSentNow;
  private String mSentTo;

  private int dp(int v)
  {
    return Math.round(TypedValue.applyDimension(TypedValue.COMPLEX_UNIT_DIP, v, getResources().getDisplayMetrics()));
  }

  @Override
  protected void onCreate(Bundle savedInstanceState)
  {
    super.onCreate(savedInstanceState);
    I18n.init(this);
    mState = LinkState.get(this);
    mDark = getResources().getConfiguration().isNightModeActive();
    mCard = mDark ? 0xFF151A21 : 0xFFFFFFFF;
    mHigh = mDark ? 0xFF1F252D : 0xFFDDE2E8;
    mText = mDark ? 0xFFF2F4F7 : 0xFF0B0D10;
    mDim = mDark ? 0xFFB4BCC8 : 0xFF4A515B;
    mAccent = mDark ? 0xFFF01826 : 0xFFD8101C;
    mOk = mDark ? 0xFF3DDC84 : 0xFF00702A;
    mWarn = mDark ? 0xFFFFB300 : 0xFF9A5B00;

    ScrollView scroll = new ScrollView(this);
    scroll.setFillViewport(true);
    scroll.setBackgroundColor(mDark ? 0xFF12161B : 0xFFEFF2F5);
    LinearLayout root = new LinearLayout(this);
    root.setOrientation(LinearLayout.VERTICAL);
    root.setPadding(dp(16), dp(8), dp(16), dp(24));
    scroll.addView(root);
    scroll.setOnApplyWindowInsetsListener((v, insets) -> {
      Insets bars = insets.getInsets(WindowInsets.Type.systemBars());
      v.setPadding(bars.left, bars.top, bars.right, bars.bottom);
      return WindowInsets.CONSUMED;
    });
    LinearLayout top = new LinearLayout(this);
    top.setOrientation(LinearLayout.HORIZONTAL);
    top.setGravity(Gravity.CENTER_VERTICAL);
    top.setPadding(dp(2), dp(8), 0, dp(10));
    mBack = pill(I18n.t("Cancel"), false);
    mBack.setOnClickListener(v -> finish());
    top.addView(mBack);
    TextView title = text(I18n.t("Send trip"), 26, true, mText);
    title.setTypeface(Fonts.condensedBold(this));
    title.setPadding(dp(12), 0, 0, 0);
    top.addView(title);
    root.addView(top);
    mBody = new LinearLayout(this);
    mBody.setOrientation(LinearLayout.VERTICAL);
    root.addView(mBody, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f));
    setContentView(scroll);

    if (savedInstanceState == null)
    {
      Intent pick = new Intent(Intent.ACTION_OPEN_DOCUMENT).addCategory(Intent.CATEGORY_OPENABLE).setType("*/*")
                        .putExtra(Intent.EXTRA_MIME_TYPES, new String[] {"application/gpx+xml",
                                                                         "application/octet-stream",
                                                                         "application/xml", "text/xml"});
      startActivityForResult(pick, PICK);
    }
  }

  @Override
  protected void onActivityResult(int requestCode, int resultCode, Intent data)
  {
    super.onActivityResult(requestCode, resultCode, data);
    if (requestCode != PICK)
      return;
    Uri uri = data == null ? null : data.getData();
    if (resultCode != RESULT_OK || uri == null)
    {
      finish();
      return;
    }
    mLoading = true;
    render();
    ContentResolver cr = getContentResolver();
    new Thread(() -> {
      String error = null;
      Gpx.Trip trip = null;
      String name = I18n.t("Trip");
      long size = -1;
      try (Cursor c = cr.query(uri, null, null, null, null))
      {
        if (c != null && c.moveToFirst())
        {
          int n = c.getColumnIndex(OpenableColumns.DISPLAY_NAME);
          int z = c.getColumnIndex(OpenableColumns.SIZE);
          if (n >= 0 && !c.isNull(n))
            name = c.getString(n);
          if (z >= 0 && !c.isNull(z))
            size = c.getLong(z);
        }
      }
      catch (RuntimeException ignored)
      {
      }
      if (size > Gpx.MAX_BYTES)
        error = I18n.t("File too large (max 5 MB)");
      else
        try (InputStream in = cr.openInputStream(uri))
        {
          if (in == null)
            error = I18n.t("Can't read this file");
          else
            trip = Gpx.parse(new BufferedInputStream(in), name);
        }
        catch (Gpx.GpxException e)
        {
          error = switch (e.reason)
          {
            case TOO_LARGE -> I18n.t("File too large (max 5 MB)");
            case BROKEN -> I18n.t("This is not a GPX file");
            case NO_ROUTE -> I18n.t("No route in this file");
          };
        }
        catch (IOException | RuntimeException e)
        {
          error = I18n.t("Can't read this file");
        }
      Gpx.Trip parsed = trip;
      String failed = error;
      mHandler.post(() -> {
        mLoading = false;
        mTrip = parsed;
        mError = failed;
        render();
      });
    }, "GpxRead").start();
  }

  @Override
  protected void onResume()
  {
    super.onResume();
    mState.addListener(this);
    render();
  }

  @Override
  protected void onPause()
  {
    super.onPause();
    mState.removeListener(this);
  }

  @Override
  public void onLinkStateChanged()
  {
    render();
  }

  private boolean linked()
  {
    return mState.status() == LinkState.Status.CONNECTED;
  }

  private void render()
  {
    mBody.removeAllViews();
    if (mSentNow != null)
    {
      renderDone();
      return;
    }
    if (mLoading)
    {
      mBody.addView(text(I18n.t("Reading the file…"), 16, false, mDim));
      return;
    }
    if (mError != null)
    {
      LinearLayout card = card();
      card.addView(label(I18n.t("Can't send"), mAccent));
      card.addView(text(mError, 20, true, mText));
      card.addView(text(I18n.t("Pick another .gpx file."), 15, false, mDim));
      mBody.addView(card);
      spacer();
      mBody.addView(wide(I18n.t("Pick another file"), true, v -> recreate()));
      return;
    }
    if (mTrip == null)
      return;

    LinearLayout card = card();
    card.addView(label(I18n.t("From GPX"), mAccent));
    TextView name = text(mTrip.name, 24, true, mText);
    name.setTypeface(Fonts.condensedBold(this));
    card.addView(name);
    card.addView(text(summary(), 15, false, mDim));
    MapPreview shape = new MapPreview(this, mTrip, mDark ? 0xFF1C2A3A : 0xFFC9D3DD, mAccent, mOk, mDark);
    LinearLayout.LayoutParams slp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, dp(200));
    slp.topMargin = dp(10);
    card.addView(shape, slp);
    int named = namedStops();
    if (mTrip.routePoints > Gpx.MAX_STOPS)
      card.addView(note(mTrip.routePoints + I18n.t(" route points → ") + named + (named == 1 ? I18n.t(" named stop") : I18n.t(" named stops"))
                        + I18n.t(" kept"), mWarn));
    int vias = vias();
    if (vias > 0)
      card.addView(note(vias + (vias == 1 ? I18n.t(" via point keeps") : I18n.t(" via points keep"))
                        + I18n.t(" the route on the track."), mDim));
    if (mTrip.routeCount > 1)
      card.addView(note(I18n.t("Only the first of ") + mTrip.routeCount + I18n.t(" routes is sent."), mDim));
    mBody.addView(card);

    String address = target();
    LinkState.HeadUnit unit = mState.unit(address);
    LinearLayout who = card();
    if (linked() && address != null && address.equals(mState.address()))
    {
      who.addView(label(I18n.t("Connected"), mOk));
      who.addView(text(unit == null ? I18n.t("RYDNEX") : unit.name, 17, true, mText));
      if (unit != null && !Protocol.supportsTrips(unit.minor))
        who.addView(note(I18n.t("This head unit runs an older RYDNEX. Update it to 1.12 or newer to receive trips."), mWarn));
    }
    else
    {
      who.addView(label(I18n.t("Send to"), mAccent));
      for (LinkState.HeadUnit u : mState.units())
      {
        TextView row = text((u.address.equals(address) ? "●  " : "○  ") + u.name, 17, u.address.equals(address),
                            mText);
        row.setPadding(0, dp(8), 0, dp(8));
        row.setOnClickListener(v -> {
          mTarget = u.address;
          render();
        });
        who.addView(row);
      }
      who.addView(note(I18n.t("Not connected now: it is sent when this head unit connects."), mDim));
    }
    mBody.addView(who);
    spacer();
    boolean blocked = address == null
                      || (linked() && address.equals(mState.address()) && unit != null
                          && !Protocol.supportsTrips(unit.minor));
    TextView send = wide(I18n.t("Send to ") + (unit == null ? I18n.t("RYDNEX") : unit.name), true, v -> send(address));
    send.setAlpha(blocked ? 0.45f : 1f);
    send.setEnabled(!blocked);
    mBody.addView(send);
  }

  private void renderDone()
  {
    mBack.setVisibility(View.GONE);
    LinearLayout card = card();
    card.setGravity(Gravity.CENTER_HORIZONTAL);
    card.setPadding(dp(16), dp(24), dp(16), dp(24));
    if (mSentNow)
    {
      TextView big = text(I18n.t("Sent ✓"), 26, true, mText);
      big.setTypeface(Fonts.condensedBold(this));
      card.addView(big);
      String msg = String.format(I18n.locale(),
                                 I18n.t("%s is on %s. Save or ride it from the head unit."),
                                 mTrip.name, mSentTo);
      TextView s = text(msg, 15, false, mDim);
      s.setGravity(Gravity.CENTER);
      card.addView(s);
    }
    else
    {
      TextView label = label(I18n.t("Waiting"), mWarn);
      label.setGravity(Gravity.CENTER);
      card.addView(label);
      TextView title = text(mSentTo + I18n.t(" is not nearby"), 17, true, mText);
      title.setGravity(Gravity.CENTER);
      card.addView(title);
      TextView s = text(I18n.t("Sends by itself when it connects. Cancel in LINK → Trips."), 15, false, mDim);
      s.setGravity(Gravity.CENTER);
      card.addView(s);
    }
    mBody.addView(card);
    spacer();
    mBody.addView(wide(I18n.t("Done"), false, v -> finish()));
  }

  private void send(String address)
  {
    Messages.Trip trip = new Messages.Trip(TripQueue.newId(), mTrip.name, mTrip.points, mTrip.line, mTrip.meters);
    LinkState.HeadUnit unit = mState.unit(address);
    mSentTo = unit == null ? I18n.t("RYDNEX") : unit.name;
    mSentNow = LinkService.sendTrip(this, trip, namedStops(), address);
    render();
  }

  private String target()
  {
    if (linked())
      return mState.address();
    if (mTarget != null && mState.unit(mTarget) != null)
      return mTarget;
    List<LinkState.HeadUnit> units = mState.units();
    String current = mState.address();
    if (current != null && mState.unit(current) != null)
      return current;
    return units.isEmpty() ? null : units.get(0).address;
  }

  private int namedStops()
  {
    int n = 0;
    for (int i = 1; i < mTrip.points.size() - 1; i++)
      if (!mTrip.points.get(i).via)
        n++;
    return n;
  }

  private int vias()
  {
    int n = 0;
    for (Gpx.Point p : mTrip.points)
      if (p.via)
        n++;
    return n;
  }

  private String summary()
  {
    List<Gpx.Point> pts = mTrip.points;
    String from = pts.get(0).name;
    String to = pts.get(pts.size() - 1).name;
    int stops = namedStops();
    StringBuilder sb = new StringBuilder();
    sb.append(from.isEmpty() ? I18n.t("Start") : from).append(" → ");
    if (stops > 0)
      sb.append(stops).append(stops == 1 ? I18n.t(" stop → ") : I18n.t(" stops → "));
    sb.append(to.isEmpty() ? I18n.t("End") : to).append(" · ");
    double km = mTrip.meters / 1000;
    sb.append(km < 10 ? String.format(Locale.ENGLISH, "%.1f km", km) : Math.round(km) + " km");
    return sb.toString();
  }

  private void spacer()
  {
    mBody.addView(new View(this), new LinearLayout.LayoutParams(1, 0, 1f));
  }

  private LinearLayout card()
  {
    LinearLayout c = new LinearLayout(this);
    c.setOrientation(LinearLayout.VERTICAL);
    c.setPadding(dp(16), dp(14), dp(16), dp(14));
    c.setBackground(rounded(mCard, dp(18)));
    LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT,
                                                                 ViewGroup.LayoutParams.WRAP_CONTENT);
    lp.bottomMargin = dp(8);
    c.setLayoutParams(lp);
    return c;
  }

  private TextView label(String s, int color)
  {
    TextView t = text(s, 12, true, color);
    t.setAllCaps(true);
    t.setLetterSpacing(0.08f);
    return t;
  }

  private TextView note(String s, int color)
  {
    TextView t = text(s, 14, false, color);
    t.setPadding(0, dp(8), 0, 0);
    return t;
  }

  private TextView wide(String label, boolean primary, View.OnClickListener onClick)
  {
    TextView b = text(label, 16, true, primary ? 0xFFFFFFFF : mText);
    b.setGravity(Gravity.CENTER);
    b.setPadding(dp(16), dp(14), dp(16), dp(14));
    b.setBackground(rounded(primary ? mAccent : mHigh, dp(24)));
    b.setOnClickListener(onClick);
    return b;
  }

  private TextView pill(String label, boolean primary)
  {
    TextView t = text(label, 15, true, primary ? 0xFFFFFFFF : mText);
    t.setGravity(Gravity.CENTER);
    t.setPadding(dp(16), dp(8), dp(16), dp(8));
    t.setBackground(rounded(primary ? mAccent : mHigh, dp(24)));
    return t;
  }

  private static GradientDrawable rounded(int color, int radius)
  {
    GradientDrawable d = new GradientDrawable();
    d.setColor(color);
    d.setCornerRadius(radius);
    return d;
  }

  private TextView text(String s, int sp, boolean bold, int color)
  {
    TextView t = new TextView(this);
    t.setText(s);
    t.setTextSize(TypedValue.COMPLEX_UNIT_SP, sp);
    t.setTextColor(color);
    if (bold)
      t.setTypeface(Typeface.create(Typeface.DEFAULT, Typeface.BOLD));
    return t;
  }
}

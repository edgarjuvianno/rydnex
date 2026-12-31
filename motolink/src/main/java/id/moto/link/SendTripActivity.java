package id.moto.link;

import android.app.Activity;
import android.content.ContentResolver;
import android.content.Intent;
import android.database.Cursor;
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
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;
import android.widget.Toast;
import androidx.core.graphics.Insets;
import androidx.core.view.ViewCompat;
import androidx.core.view.WindowInsetsCompat;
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
  private LinkTheme mTheme;
  private String mThemeMode;
  private boolean mDark;
  private int mCard, mHigh, mText, mDim, mAccent, mOk, mWarn;
  private LinearLayout mBody;
  private View mBack;
  private final Handler mHandler = new Handler(Looper.getMainLooper());

  private Gpx.Trip mTrip;
  private String mError;
  private boolean mLoading;
  private String mTarget;
  private MapPreview mPreviewMap;
  private boolean mResumed;
  private Boolean mSentNow;
  private String mSentTo;
  private String mSendingTripId;
  private final Runnable mTripSendTimeout = () -> {
    if (isFinishing() || isDestroyed())
      return;
    if (mSendingTripId != null)
    {
      mSendingTripId = null;
      mSentNow = false;
      render();
    }
  };

  private int dp(int v)
  {
    return LinkTheme.dp(this, v);
  }

  @Override
  protected void onCreate(Bundle savedInstanceState)
  {
    super.onCreate(savedInstanceState);
    I18n.init(this);
    mState = LinkState.get(this);
    mThemeMode = LinkTheme.getMode(this);
    mTheme = LinkTheme.of(this);
    mDark = mTheme.dark;
    mCard = mTheme.card;
    mHigh = mTheme.subtle;
    mText = mTheme.text;
    mDim = mTheme.dim;
    mAccent = mTheme.accent;
    mOk = mTheme.ok;
    mWarn = mTheme.warn;
    mTheme.applyWindow(this);

    ScrollView scroll = new ScrollView(this);
    scroll.setFillViewport(true);
    scroll.setBackgroundColor(mTheme.bg);
    LinearLayout root = new LinearLayout(this);
    root.setOrientation(LinearLayout.VERTICAL);
    root.setPadding(dp(16), dp(8), dp(16), dp(24));
    scroll.addView(root);
    ViewCompat.setOnApplyWindowInsetsListener(scroll, (v, insets) -> {
      Insets bars = insets.getInsets(WindowInsetsCompat.Type.systemBars());
      v.setPadding(bars.left, bars.top, bars.right, bars.bottom);
      return WindowInsetsCompat.CONSUMED;
    });
    LinearLayout top = new LinearLayout(this);
    top.setOrientation(LinearLayout.HORIZONTAL);
    top.setGravity(Gravity.CENTER_VERTICAL);
    top.setPadding(dp(2), dp(8), 0, dp(12));
    mBack = mTheme.backButton(this, this::handleBack);
    top.addView(mBack, new LinearLayout.LayoutParams(dp(42), dp(42)));
    TextView title = text(I18n.t("Send trip"), 26, true, mText);
    title.setTypeface(Fonts.condensedBold(this));
    title.setPadding(dp(12), 0, 0, 0);
    top.addView(title);
    root.addView(top);
    mBody = new LinearLayout(this);
    mBody.setOrientation(LinearLayout.VERTICAL);
    root.addView(mBody, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f));
    setContentView(scroll);
  }

  private void pickFile()
  {
    Intent pick = new Intent(Intent.ACTION_OPEN_DOCUMENT).addCategory(Intent.CATEGORY_OPENABLE).setType("*/*")
                      .putExtra(Intent.EXTRA_MIME_TYPES, new String[] {"application/gpx+xml",
                                                                       "application/octet-stream",
                                                                       "application/xml", "text/xml"});
    startActivityForResult(pick, PICK);
  }

  private void handleBack()
  {
    if (mSendingTripId != null)
    {
      mHandler.removeCallbacks(mTripSendTimeout);
      mSendingTripId = null;
      Toast.makeText(this, I18n.t("Trip continues sending in background"), Toast.LENGTH_SHORT).show();
    }
    LinkTheme.navigateBack(this);
  }

  @Override
  @SuppressWarnings("deprecation")
  public void onBackPressed()
  {
    handleBack();
  }

  @Override
  protected void onActivityResult(int requestCode, int resultCode, Intent data)
  {
    super.onActivityResult(requestCode, resultCode, data);
    if (requestCode != PICK)
      return;
    Uri uri = data == null ? null : data.getData();
    if (resultCode != RESULT_OK || uri == null)
      return;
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
        if (isFinishing() || isDestroyed())
          return;
        mLoading = false;
        mTrip = parsed;
        mError = failed;
        render();
      });
    }, "GpxRead").start();
  }

  @Override
  protected void onStart()
  {
    super.onStart();
    if (mPreviewMap != null)
      mPreviewMap.onStart();
  }

  @Override
  protected void onResume()
  {
    super.onResume();
    if (mTheme != null && (!LinkTheme.getMode(this).equals(mThemeMode) || LinkTheme.isDark(this) != mDark))
    {
      recreate();
      return;
    }
    mResumed = true;
    if (mPreviewMap != null)
      mPreviewMap.onResume();
    mState.addListener(this);
    checkSendingTrip();
    render();
  }

  @Override
  protected void onPause()
  {
    mResumed = false;
    if (mPreviewMap != null)
      mPreviewMap.onPause();
    super.onPause();
    mState.removeListener(this);
  }

  @Override
  protected void onStop()
  {
    if (mPreviewMap != null)
      mPreviewMap.onStop();
    super.onStop();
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
    mHandler.removeCallbacksAndMessages(null);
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
  public void onLinkStateChanged()
  {
    if (isFinishing() || isDestroyed())
      return;
    checkSendingTrip();
    render();
  }

  private void checkSendingTrip()
  {
    if (mSendingTripId == null)
      return;
    Messages.Ack ack = mState.lastTripAck(mSendingTripId);
    if (ack != null && ack.ok)
    {
      mHandler.removeCallbacks(mTripSendTimeout);
      mSendingTripId = null;
      mSentNow = true;
    }
    else if (ack != null)
    {
      mHandler.removeCallbacks(mTripSendTimeout);
      mSendingTripId = null;
      mError = I18n.t("RYDNEX couldn't import this GPX route.");
    }
    else if (!linked())
    {
      mHandler.removeCallbacks(mTripSendTimeout);
      mSendingTripId = null;
      mSentNow = false;
    }
  }

  private boolean linked()
  {
    return mState.status() == LinkState.Status.CONNECTED;
  }

  private void render()
  {
    destroyPreviewMap();
    mBody.removeAllViews();
    if (mSentNow != null)
    {
      renderDone();
      return;
    }
    mBack.setVisibility(View.VISIBLE);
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
      mBody.addView(wide(I18n.t("Pick another file"), true, v -> pickFile()));
      return;
    }
    if (mTrip == null)
    {
      LinearLayout gpxCard = card();
      gpxCard.addView(label(I18n.t("GPX route"), mAccent));
      TextView gpxTitle = text(I18n.t("Send a .gpx file"), 20, true, mText);
      gpxTitle.setTypeface(Fonts.condensedBold(this));
      gpxTitle.setPadding(0, dp(4), 0, dp(4));
      gpxCard.addView(gpxTitle);
      gpxCard.addView(text(I18n.t("Pick a .gpx route or track (up to 5 MB) for RYDNEX. If RYDNEX is offline, LINK queues it and sends automatically when connected."),
                           14, false, mDim));
      TextView choose = wide(I18n.t("Choose .gpx file"), true, v -> pickFile());
      LinearLayout.LayoutParams clp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT,
                                                                    ViewGroup.LayoutParams.WRAP_CONTENT);
      clp.topMargin = dp(12);
      gpxCard.addView(choose, clp);
      mBody.addView(gpxCard);

      LinearLayout mapsCard = card();
      mapsCard.addView(label(I18n.t("From Maps app"), mAccent));
      TextView mapsTitle = text(I18n.t("Share a place from Maps"), 17, true, mText);
      mapsTitle.setPadding(0, dp(4), 0, dp(4));
      mapsCard.addView(mapsTitle);
      mapsCard.addView(text(I18n.t("In Google Maps or any map app, tap Share → Send to RYDNEX to navigate, preview on map, or save the pin."),
                            14, false, mDim));
      mBody.addView(mapsCard);
      return;
    }

    LinearLayout card = card();
    card.addView(label(I18n.t("From GPX"), mAccent));
    TextView name = text(mTrip.name, 24, true, mText);
    name.setTypeface(Fonts.condensedBold(this));
    card.addView(name);
    card.addView(text(summary(), 15, false, mDim));
    MapPreview shape = new MapPreview(this, mTrip, mHigh, mAccent, mOk, mDark);
    mPreviewMap = shape;
    if (mResumed)
    {
      shape.onStart();
      shape.onResume();
    }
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

    if (mSendingTripId != null)
    {
      LinearLayout sending = card();
      LinearLayout row = new LinearLayout(this);
      row.setOrientation(LinearLayout.HORIZONTAL);
      row.setGravity(Gravity.CENTER_VERTICAL);

      android.widget.ProgressBar spinner = new android.widget.ProgressBar(this);
      spinner.setIndeterminate(true);
      spinner.setIndeterminateTintList(android.content.res.ColorStateList.valueOf(mAccent));
      LinearLayout.LayoutParams spLp = new LinearLayout.LayoutParams(dp(26), dp(26));
      spLp.rightMargin = dp(14);
      row.addView(spinner, spLp);

      LinearLayout col = new LinearLayout(this);
      col.setOrientation(LinearLayout.VERTICAL);
      String toName = mSentTo == null || mSentTo.isEmpty() ? I18n.t("RYDNEX") : mSentTo;
      col.addView(text(I18n.t("Sending to ") + toName + "…", 17, true, mText));
      TextView sub = text(I18n.t("Waiting for RYDNEX to import and save the route…"), 14, false, mDim);
      sub.setPadding(0, dp(3), 0, 0);
      col.addView(sub);
      row.addView(col, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
      sending.addView(row);
      mBody.addView(sending);
      return;
    }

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
    mHandler.removeCallbacks(mTripSendTimeout);
    if (LinkService.sendTrip(this, trip, namedStops(), address))
    {
      mSendingTripId = trip.id;
      mSentNow = null;
      mHandler.postDelayed(mTripSendTimeout, 20_000L);
    }
    else
    {
      mSendingTripId = null;
      mSentNow = false;
    }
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
    c.setBackground(mTheme.cardBg(this));
    LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT,
                                                                 ViewGroup.LayoutParams.WRAP_CONTENT);
    lp.bottomMargin = dp(12);
    c.setLayoutParams(lp);
    return c;
  }

  private TextView label(String s, int color)
  {
    TextView t = text(s, 12.5f, true, color);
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
    TextView b = mTheme.button(this, label, primary, null);
    b.setTextSize(TypedValue.COMPLEX_UNIT_SP, 15);
    b.setPadding(dp(16), dp(14), dp(16), dp(14));
    b.setOnClickListener(onClick);
    return b;
  }

  private TextView pill(String label, boolean primary)
  {
    return mTheme.button(this, label, primary, null);
  }

  private static GradientDrawable rounded(int color, int radius)
  {
    GradientDrawable d = new GradientDrawable();
    d.setColor(color);
    d.setCornerRadius(radius);
    return d;
  }

  private TextView text(String s, float sp, boolean bold, int color)
  {
    TextView t = new TextView(this);
    t.setText(s);
    LinkTheme.setTextSize(t, sp);
    t.setTextColor(color);
    if (bold)
      t.setTypeface(Typeface.create(Typeface.DEFAULT, Typeface.BOLD));
    return t;
  }
}

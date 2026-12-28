package id.moto.link;

import android.annotation.SuppressLint;
import android.app.Activity;
import android.app.AlertDialog;
import android.bluetooth.BluetoothAdapter;
import android.bluetooth.BluetoothDevice;
import android.bluetooth.BluetoothManager;
import android.companion.AssociationInfo;
import android.companion.CompanionDeviceManager;
import android.content.Context;
import android.content.Intent;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.os.Build;
import android.os.Bundle;
import android.text.SpannableString;
import android.text.Spanned;
import android.text.style.ForegroundColorSpan;
import android.util.Log;
import android.util.TypedValue;
import android.view.Gravity;
import android.view.ViewGroup;
import android.widget.EditText;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;
import androidx.annotation.RequiresApi;
import androidx.core.graphics.Insets;
import androidx.core.view.ViewCompat;
import androidx.core.view.WindowInsetsCompat;
import java.text.SimpleDateFormat;
import java.util.Date;
import java.util.List;
import java.util.Locale;
import java.util.TimeZone;

/// The paired head units, or one of them when started with {@link #EXTRA_ADDRESS}: status, Rename and Forget.
public final class HeadUnitsActivity extends Activity implements LinkState.Listener
{
  private static final String TAG = "MotoLink";
  static final String EXTRA_ADDRESS = "address";

  private LinkState mState;
  private LinkTheme mTheme;
  private String mThemeMode;
  private String mAddress;
  private int mCard, mHigh, mText, mDim, mAccent, mOk, mWarn, mStroke;
  private LinearLayout mBody;
  private TextView mTitle;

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
    mAddress = getIntent().getStringExtra(EXTRA_ADDRESS);
    mThemeMode = LinkTheme.getMode(this);
    mTheme = LinkTheme.of(this);
    mCard = mTheme.card;
    mHigh = mTheme.subtle;
    mStroke = mTheme.stroke;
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
    ImageView back = mTheme.backButton(this, this::handleBack);
    top.addView(back, new LinearLayout.LayoutParams(dp(42), dp(42)));
    mTitle = text(I18n.t("Head units"), 26, true, mText);
    mTitle.setTypeface(Fonts.condensedBold(this));
    mTitle.setPadding(dp(12), 0, 0, 0);
    mTitle.setSingleLine(true);
    top.addView(mTitle);
    root.addView(top);
    mBody = new LinearLayout(this);
    mBody.setOrientation(LinearLayout.VERTICAL);
    root.addView(mBody, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f));
    setContentView(scroll);
  }

  @Override
  protected void onResume()
  {
    super.onResume();
    if (mTheme != null && (!LinkTheme.getMode(this).equals(mThemeMode) || LinkTheme.isDark(this) != mTheme.dark))
    {
      recreate();
      return;
    }
    mState.addListener(this);
    render();
  }

  @Override
  protected void onPause()
  {
    super.onPause();
    mState.removeListener(this);
  }

  private void handleBack()
  {
    if (mAddress != null && !isTaskRoot())
      finish();
    else
      LinkTheme.navigateBack(this);
  }

  @Override
  @SuppressWarnings("deprecation")
  public void onBackPressed()
  {
    handleBack();
  }

  @Override
  public void onLinkStateChanged()
  {
    render();
  }

  private void render()
  {
    mBody.removeAllViews();
    if (mAddress != null)
    {
      LinkState.HeadUnit u = mState.unit(mAddress);
      if (u == null)
      {
        finish();
        return;
      }
      renderDetail(u);
      return;
    }
    List<LinkState.HeadUnit> units = mState.units();
    for (LinkState.HeadUnit u : units)
      mBody.addView(unitRow(u));
    if (units.isEmpty())
      mBody.addView(text(I18n.t("No head unit paired yet."), 15, false, mDim));
    mBody.addView(new android.view.View(this), new LinearLayout.LayoutParams(0, 0, 1f));
    TextView hint = text(I18n.t("Connects to whichever RYDNEX is on nearby. If two are on, the one used last wins."), 14,
                         false, mDim);
    hint.setPadding(dp(4), dp(12), dp(4), dp(10));
    mBody.addView(hint);
    TextView add = pill(I18n.t("+  Add head unit"), true);
    add.setOnClickListener(v -> {
      startActivity(new Intent(this, MainActivity.class).putExtra(MainActivity.EXTRA_ADD_HEAD_UNIT, true));
      finish();
    });
    mBody.addView(add, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, dp(52)));
  }

  private boolean isLinked(LinkState.HeadUnit u)
  {
    return u.address.equals(mState.address()) && mState.status() == LinkState.Status.CONNECTED;
  }

  private String status(LinkState.HeadUnit u)
  {
    if (isLinked(u))
      return I18n.t("Connected");
    if (u.forgotten)
      return I18n.t("Forgot this phone");
    if (u.refused)
      return I18n.t("Uses another phone");
    if (u.address.equals(mState.address()) && mState.status() == LinkState.Status.CONNECTING)
      return I18n.t("Connecting");
    return u.seen > 0 ? I18n.t("Seen ") + day(u.seen) : I18n.t("Not seen yet");
  }

  private int statusColor(LinkState.HeadUnit u)
  {
    return isLinked(u) ? mOk : u.refused ? mWarn : mDim;
  }

  private LinearLayout unitRow(LinkState.HeadUnit u)
  {
    LinearLayout row = new LinearLayout(this);
    row.setOrientation(LinearLayout.HORIZONTAL);
    row.setGravity(Gravity.CENTER_VERTICAL);
    row.setPadding(dp(16), dp(14), dp(16), dp(14));
    GradientDrawable bg = isLinked(u) ? LinkTheme.rounded(mCard, dp(2), mAccent, dp(18)) : mTheme.cardBg(this);
    row.setBackground(bg);
    LinearLayout texts = new LinearLayout(this);
    texts.setOrientation(LinearLayout.VERTICAL);
    TextView name = text(u.name, 17, true, mText);
    name.setSingleLine(true);
    texts.addView(name);
    SpannableString line = new SpannableString("● " + status(u));
    line.setSpan(new ForegroundColorSpan(statusColor(u)), 0, 1, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
    TextView st = text("", 14, false, u.refused ? mWarn : mDim);
    st.setText(line);
    texts.addView(st);
    row.addView(texts, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
    row.addView(text("›", 22, false, mDim));
    row.setOnClickListener(
        v -> startActivity(new Intent(this, HeadUnitsActivity.class).putExtra(EXTRA_ADDRESS, u.address)));
    LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT,
                                                                 ViewGroup.LayoutParams.WRAP_CONTENT);
    lp.bottomMargin = dp(12);
    row.setLayoutParams(lp);
    return row;
  }

  private void renderDetail(LinkState.HeadUnit u)
  {
    mTitle.setText(u.name);
    LinearLayout card = new LinearLayout(this);
    card.setOrientation(LinearLayout.VERTICAL);
    card.setPadding(dp(16), dp(14), dp(16), dp(16));
    card.setBackground(mTheme.cardBg(this));
    TextView label = text(status(u), 12, true, statusColor(u));
    label.setAllCaps(true);
    label.setLetterSpacing(0.1f);
    card.addView(label);
    TextView name = text(u.name, 30, true, mText);
    name.setTypeface(Fonts.condensedBold(this));
    card.addView(name);
    String seen = u.seen > 0 ? I18n.t("Last seen ") + day(u.seen) + " "
                                   + new SimpleDateFormat("HH:mm", I18n.locale()).format(new Date(u.seen))
                             : I18n.t("Not seen yet");
    card.addView(text(u.app.isEmpty() ? seen : seen + I18n.t(" · RYDNEX ") + u.app, 14, false, mDim));
    if (u.refused)
    {
      TextView why = text(u.name + I18n.t(" refused this phone. On ") + u.name + I18n.t(" open Settings → Phone link, pick this ")
                              + I18n.t("phone and tap Use this phone."),
                          14, false, mDim);
      why.setPadding(0, dp(10), 0, 0);
      card.addView(why);
    }
    LinearLayout buttons = new LinearLayout(this);
    buttons.setOrientation(LinearLayout.HORIZONTAL);
    buttons.setPadding(0, dp(14), 0, 0);
    TextView rename = pill(I18n.t("Rename"), false);
    rename.setOnClickListener(v -> rename(u));
    LinearLayout.LayoutParams half = new LinearLayout.LayoutParams(0, dp(48), 1f);
    half.rightMargin = dp(12);
    buttons.addView(rename, half);
    TextView forget = pill(I18n.t("Forget"), false);
    forget.setTextColor(mAccent);
    forget.setOnClickListener(v -> confirmForget(u));
    buttons.addView(forget, new LinearLayout.LayoutParams(0, dp(48), 1f));
    card.addView(buttons);
    LinearLayout.LayoutParams cardLp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT,
                                                                     ViewGroup.LayoutParams.WRAP_CONTENT);
    cardLp.bottomMargin = dp(12);
    mBody.addView(card, cardLp);
    TextView note = text(I18n.t("Forget removes ") + u.name + I18n.t(" from this phone and from Android's Bluetooth list, so ")
                             + I18n.t("pairing again asks for the 6-digit code."),
                         14, false, mDim);
    note.setPadding(dp(4), dp(12), dp(4), 0);
    mBody.addView(note);
  }

  private void rename(LinkState.HeadUnit u)
  {
    EditText input = new EditText(this);
    input.setSingleLine(true);
    input.setText(u.name);
    input.setSelectAllOnFocus(true);
    new AlertDialog.Builder(this)
        .setTitle(I18n.t("Rename head unit"))
        .setView(input)
        .setPositiveButton(I18n.t("Save"), (d, w) -> mState.setAlias(u.address, input.getText().toString()))
        .setNegativeButton(I18n.t("Cancel"), null)
        .show();
  }

  private void confirmForget(LinkState.HeadUnit u)
  {
    new AlertDialog.Builder(this)
        .setTitle(I18n.t("Forget ") + u.name + "?")
        .setMessage(I18n.t("This phone stops connecting to it. Pair it again to use it."))
        .setPositiveButton(I18n.t("Forget"), (d, w) -> forget(this, u))
        .setNegativeButton(I18n.t("Cancel"), null)
        .show();
  }

  /// Drops one head unit: presence observation, bond, association and what we stored about it.
  @SuppressLint("MissingPermission")
  @SuppressWarnings("deprecation")
  static void forget(Context context, LinkState.HeadUnit u)
  {
    LinkState state = LinkState.get(context);
    boolean current = u.address.equals(state.address());
    if (current)
      LinkService.stop(context);
    CompanionDeviceManager cdm = context.getSystemService(CompanionDeviceManager.class);
    if (cdm != null)
    {
      if (Build.VERSION.SDK_INT >= 31)
      {
        try
        {
          cdm.stopObservingDevicePresence(u.address);
        }
        catch (RuntimeException ignored)
        {
        }
      }
      removeBond(context, cdm, u);
      try
      {
        if (Build.VERSION.SDK_INT >= 33)
          Api33.disassociate(cdm, u);
        else
          cdm.disassociate(u.address);
      }
      catch (RuntimeException e)
      {
        Log.w(TAG, "disassociate failed", e);
      }
    }
    state.removeUnit(u.address);
    if (current)
      LinkService.start(context, "forget");
  }

  @SuppressLint("MissingPermission")
  private static void removeBond(Context context, CompanionDeviceManager cdm, LinkState.HeadUnit u)
  {
    if (Build.VERSION.SDK_INT >= 36 && u.association >= 0 && Api36.removeBond(cdm, u.association))
      return;
    BluetoothManager bm = context.getSystemService(BluetoothManager.class);
    BluetoothAdapter adapter = bm == null ? null : bm.getAdapter();
    if (adapter == null)
      return;
    for (BluetoothDevice d : adapter.getBondedDevices())
    {
      if (!d.getAddress().equalsIgnoreCase(u.address))
        continue;
      try
      {
        // Hidden API, but the only way below Android 16.
        d.getClass().getMethod("removeBond").invoke(d);
      }
      catch (ReflectiveOperationException | RuntimeException e)
      {
        Log.w(TAG, "removeBond failed", e);
      }
    }
  }

  /// "today", "yesterday" or "12 Nov".
  private static String day(long time)
  {
    TimeZone tz = TimeZone.getDefault();
    long now = System.currentTimeMillis();
    long days = (now + tz.getOffset(now)) / 86_400_000L - (time + tz.getOffset(time)) / 86_400_000L;
    if (days == 0)
      return "today";
    if (days == 1)
      return "yesterday";
    return new SimpleDateFormat("d MMM", I18n.locale()).format(new Date(time));
  }

  // ---- Views ----

  private TextView pill(String label, boolean primary)
  {
    return mTheme.button(this, label, primary, null);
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

  @RequiresApi(33)
  private static final class Api33
  {
    static void disassociate(CompanionDeviceManager cdm, LinkState.HeadUnit u)
    {
      for (AssociationInfo a : cdm.getMyAssociations())
        if (a.getId() == u.association || (a.getDeviceMacAddress() != null
                                           && a.getDeviceMacAddress().toString().equalsIgnoreCase(u.address)))
          cdm.disassociate(a.getId());
    }
  }

  @RequiresApi(36)
  @SuppressLint("MissingPermission")
  private static final class Api36
  {
    static boolean removeBond(CompanionDeviceManager cdm, int associationId)
    {
      try
      {
        return cdm.removeBond(associationId);
      }
      catch (RuntimeException e)
      {
        Log.w(TAG, "CDM removeBond failed", e);
        return false;
      }
    }
  }
}

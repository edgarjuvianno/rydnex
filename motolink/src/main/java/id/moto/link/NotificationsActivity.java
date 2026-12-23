package id.moto.link;

import android.app.Activity;
import android.content.Intent;
import android.content.pm.ApplicationInfo;
import android.content.pm.PackageManager;
import android.content.pm.ResolveInfo;
import android.content.res.ColorStateList;
import android.graphics.Insets;
import android.graphics.Typeface;
import android.graphics.drawable.Drawable;
import android.graphics.drawable.GradientDrawable;
import android.graphics.drawable.StateListDrawable;
import android.os.Bundle;
import android.text.Editable;
import android.text.TextWatcher;
import android.util.TypedValue;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.view.WindowInsets;
import android.view.inputmethod.EditorInfo;
import android.widget.EditText;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.Switch;
import android.widget.TextView;
import java.text.Collator;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

/// What gets sent to Moto Nav: the master switch, privacy and silence options, and one switch per app.
public final class NotificationsActivity extends Activity
{
  private NotifPrefs mPrefs;
  private int mCard, mHigh, mText, mDim, mAccent;
  private LinearLayout mList;
  /// Installed apps once loaded, switched-on ones first; null while loading.
  private List<App> mApps;
  private String mQuery = "";

  private int dp(int v)
  {
    return Math.round(TypedValue.applyDimension(TypedValue.COMPLEX_UNIT_DIP, v, getResources().getDisplayMetrics()));
  }

  @Override
  protected void onCreate(Bundle savedInstanceState)
  {
    super.onCreate(savedInstanceState);
    I18n.init(this);
    mPrefs = new NotifPrefs(this);
    boolean dark = getResources().getConfiguration().isNightModeActive();
    mCard = dark ? 0xFF151A21 : 0xFFFFFFFF;
    mHigh = dark ? 0xFF1F252D : 0xFFDDE2E8;
    mText = dark ? 0xFFF2F4F7 : 0xFF0B0D10;
    mDim = dark ? 0xFFB4BCC8 : 0xFF4A515B;
    mAccent = dark ? 0xFFF01826 : 0xFFD8101C;

    ScrollView scroll = new ScrollView(this);
    scroll.setBackgroundColor(dark ? 0xFF12161B : 0xFFEFF2F5);
    LinearLayout root = new LinearLayout(this);
    root.setOrientation(LinearLayout.VERTICAL);
    root.setPadding(dp(16), dp(8), dp(16), dp(24));
    // Keeps the search field from grabbing focus and popping the keyboard on open.
    root.setFocusableInTouchMode(true);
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
    TextView back = text(I18n.t("Back"), 14, true, mText);
    back.setPadding(dp(16), dp(8), dp(16), dp(8));
    back.setBackground(rounded(mHigh, dp(20)));
    back.setOnClickListener(v -> finish());
    top.addView(back);
    TextView title = text(I18n.t("Notifications"), 26, true, mText);
    title.setTypeface(Fonts.condensedBold(this));
    title.setPadding(dp(12), 0, 0, 0);
    top.addView(title);
    root.addView(top);

    LinearLayout options = card();
    add(options, row(null, I18n.t("Hide message text"), I18n.t("RYDNEX shows only the app and sender"), mPrefs.hideText(),
                     mPrefs::setHideText));
    add(options, row(null, I18n.t("Skip silent notifications"), I18n.t("Low-priority ones stay on the phone"),
                     mPrefs.skipSilent(), mPrefs::setSkipSilent));
    root.addView(options);

    TextView apps = text(I18n.t("Apps"), 12, true, mAccent);
    apps.setAllCaps(true);
    apps.setLetterSpacing(0.08f);
    apps.setPadding(dp(4), dp(12), 0, dp(4));
    root.addView(apps);
    TextView hint = text(I18n.t("Only apps switched on are sent, calls included. Calls from the Phone app always come through."),
                         13, false, mDim);
    hint.setPadding(dp(4), 0, dp(4), dp(8));
    root.addView(hint);
    EditText search = new EditText(this);
    search.setHint(I18n.t("Search apps"));
    search.setSingleLine(true);
    search.setTextSize(TypedValue.COMPLEX_UNIT_SP, 16);
    search.setTextColor(mText);
    search.setHintTextColor(mDim);
    search.setPadding(dp(16), dp(12), dp(16), dp(12));
    search.setBackground(rounded(mCard, dp(18)));
    search.setImeOptions(EditorInfo.IME_ACTION_SEARCH);
    search.addTextChangedListener(new TextWatcher() {
      @Override
      public void beforeTextChanged(CharSequence s, int start, int count, int after) {}

      @Override
      public void onTextChanged(CharSequence s, int start, int before, int count) {}

      @Override
      public void afterTextChanged(Editable s)
      {
        mQuery = s.toString().trim().toLowerCase(Locale.getDefault());
        showApps();
      }
    });
    LinearLayout.LayoutParams searchLp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT,
                                                                       ViewGroup.LayoutParams.WRAP_CONTENT);
    searchLp.bottomMargin = dp(8);
    root.addView(search, searchLp);
    mList = card();
    mList.addView(text(I18n.t("Loading apps…"), 14, false, mDim));
    root.addView(mList);
    // Labels and icons of every installed app take a moment; keep the screen responsive meanwhile.
    new Thread(() -> {
      List<App> found = installedApps();
      runOnUiThread(() -> {
        mApps = found;
        showApps();
      });
    }, "apps").start();

    setContentView(scroll);
  }

  private static final class App
  {
    final String pkg;
    final String label;
    final Drawable icon;

    App(String pkg, String label, Drawable icon)
    {
      this.pkg = pkg;
      this.label = label;
      this.icon = icon;
    }
  }

  /// Every app in the launcher, plus apps without one that already posted a notification. Apps that are on come
  /// first; the order stays put while the rider flips switches.
  private List<App> installedApps()
  {
    PackageManager pm = getPackageManager();
    Map<String, App> apps = new HashMap<>();
    Intent launcher = new Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER);
    for (ResolveInfo ri : pm.queryIntentActivities(launcher, 0))
    {
      String pkg = ri.activityInfo.packageName;
      if (!pkg.equals(getPackageName()) && !apps.containsKey(pkg))
      {
        ApplicationInfo info = ri.activityInfo.applicationInfo;
        apps.put(pkg, new App(pkg, info.loadLabel(pm).toString(), info.loadIcon(pm)));
      }
    }
    for (String pkg : mPrefs.seen())
    {
      if (apps.containsKey(pkg))
        continue;
      try
      {
        ApplicationInfo info = pm.getApplicationInfo(pkg, 0);
        apps.put(pkg, new App(pkg, info.loadLabel(pm).toString(), info.loadIcon(pm)));
      }
      catch (PackageManager.NameNotFoundException e)
      {
        // Uninstalled since.
      }
    }
    List<App> sorted = new ArrayList<>(apps.values());
    Collator collator = Collator.getInstance(Locale.getDefault());
    sorted.sort((a, b) -> {
      boolean aOn = mPrefs.isAllowed(a.pkg);
      if (aOn != mPrefs.isAllowed(b.pkg))
        return aOn ? -1 : 1;
      return collator.compare(a.label, b.label);
    });
    return sorted;
  }

  private void showApps()
  {
    if (isDestroyed() || mApps == null)
      return;
    mList.removeAllViews();
    for (App app : mApps)
    {
      if (!mQuery.isEmpty() && !app.label.toLowerCase(Locale.getDefault()).contains(mQuery)
          && !app.pkg.contains(mQuery))
        continue;
      ImageView icon = new ImageView(this);
      icon.setImageDrawable(app.icon);
      add(mList, row(icon, app.label, null, mPrefs.isAllowed(app.pkg), on -> mPrefs.setAllowed(app.pkg, on)));
    }
    if (mList.getChildCount() == 0)
      mList.addView(text(I18n.t("No app matches “") + mQuery + "”", 14, false, mDim));
  }

  private interface Toggle
  {
    void set(boolean on);
  }

  private LinearLayout row(ImageView icon, String title, String desc, boolean on, Toggle toggle)
  {
    LinearLayout row = new LinearLayout(this);
    row.setOrientation(LinearLayout.HORIZONTAL);
    row.setGravity(Gravity.CENTER_VERTICAL);
    row.setPadding(0, dp(10), 0, dp(10));
    if (icon != null)
    {
      LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(dp(32), dp(32));
      lp.rightMargin = dp(12);
      row.addView(icon, lp);
    }
    LinearLayout texts = new LinearLayout(this);
    texts.setOrientation(LinearLayout.VERTICAL);
    texts.addView(text(title, 16, true, mText));
    if (desc != null)
      texts.addView(text(desc, 13, false, mDim));
    row.addView(texts, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
    Switch sw = toggle();
    sw.setChecked(on);
    sw.setOnCheckedChangeListener((b, checked) -> toggle.set(checked));
    row.addView(sw);
    row.setOnClickListener(v -> sw.toggle());
    return row;
  }

  /// Adds a row to a card, with a thin divider after the previous one.
  private void add(LinearLayout card, LinearLayout row)
  {
    if (card.getChildCount() > 0)
    {
      View div = new View(this);
      div.setBackgroundColor(mHigh);
      card.addView(div, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, Math.max(1, dp(1))));
    }
    card.addView(row);
  }

  /// Red pill switch matching RYDNEX: white knob on red when on, dim knob on grey when off.
  private GradientDrawable knob(int fill, int ring)
  {
    GradientDrawable d = new GradientDrawable();
    d.setShape(GradientDrawable.OVAL);
    d.setSize(dp(24), dp(24));
    d.setColor(fill);
    d.setStroke(dp(3), ring);
    return d;
  }

  private Switch toggle()
  {
    int[][] states = {{android.R.attr.state_checked}, {}};
    GradientDrawable track = new GradientDrawable();
    track.setCornerRadius(dp(12));
    track.setSize(dp(44), dp(24));
    // The knob carries a ring in the track colour, so a white knob still shows on a white card.
    StateListDrawable knob = new StateListDrawable();
    knob.addState(new int[] {android.R.attr.state_checked}, knob(0xFFFFFFFF, mAccent));
    knob.addState(new int[0], knob(mDim, mHigh));
    Switch sw = new Switch(this);
    sw.setTrackDrawable(track);
    sw.setTrackTintList(new ColorStateList(states, new int[] {mAccent, mHigh}));
    sw.setThumbDrawable(knob);
    sw.setSwitchMinWidth(dp(44));
    sw.setShowText(false);
    return sw;
  }

  private static GradientDrawable rounded(int color, int radius)
  {
    GradientDrawable d = new GradientDrawable();
    d.setColor(color);
    d.setCornerRadius(radius);
    return d;
  }

  private LinearLayout card()
  {
    LinearLayout c = new LinearLayout(this);
    c.setOrientation(LinearLayout.VERTICAL);
    c.setPadding(dp(16), dp(4), dp(16), dp(4));
    c.setBackground(rounded(mCard, dp(18)));
    LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT,
                                                                 ViewGroup.LayoutParams.WRAP_CONTENT);
    lp.bottomMargin = dp(8);
    c.setLayoutParams(lp);
    return c;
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

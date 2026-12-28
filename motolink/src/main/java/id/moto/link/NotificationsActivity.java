package id.moto.link;

import android.app.Activity;
import android.content.Intent;
import android.content.pm.ApplicationInfo;
import android.content.pm.PackageManager;
import android.content.pm.ResolveInfo;
import android.graphics.Typeface;
import android.graphics.drawable.Drawable;
import android.os.Bundle;
import android.text.Editable;
import android.text.TextUtils;
import android.text.TextWatcher;
import android.util.TypedValue;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.view.inputmethod.EditorInfo;
import android.widget.EditText;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.Switch;
import android.widget.TextView;
import androidx.core.graphics.Insets;
import androidx.core.view.ViewCompat;
import androidx.core.view.WindowInsetsCompat;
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
  private LinkTheme mTheme;
  private String mThemeMode;
  private LinearLayout mList;
  private TextView mSubtitle;
  private TextView mChipAll;
  private TextView mChipOn;
  /// Installed apps once loaded, switched-on ones first; null while loading.
  private List<App> mApps;
  private String mQuery = "";
  private boolean mFilterOnOnly;

  private int dp(int v)
  {
    return LinkTheme.dp(this, v);
  }

  @Override
  protected void onCreate(Bundle savedInstanceState)
  {
    super.onCreate(savedInstanceState);
    I18n.init(this);
    mPrefs = new NotifPrefs(this);
    mThemeMode = LinkTheme.getMode(this);
    mTheme = LinkTheme.of(this);
    mTheme.applyWindow(this);

    ScrollView scroll = new ScrollView(this);
    scroll.setBackgroundColor(mTheme.bg);
    LinearLayout root = new LinearLayout(this);
    root.setOrientation(LinearLayout.VERTICAL);
    root.setPadding(dp(16), dp(8), dp(16), dp(24));
    // Keeps the search field from grabbing focus and popping the keyboard on open.
    root.setFocusableInTouchMode(true);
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
    ImageView back = mTheme.backButton(this, () -> LinkTheme.navigateBack(this));
    top.addView(back, new LinearLayout.LayoutParams(dp(42), dp(42)));
    LinearLayout titles = new LinearLayout(this);
    titles.setOrientation(LinearLayout.VERTICAL);
    titles.setPadding(dp(12), 0, 0, 0);
    TextView title = text(I18n.t("Notifications"), 26, true, mTheme.text);
    title.setTypeface(Fonts.condensedBold(this));
    title.setSingleLine(true);
    title.setEllipsize(TextUtils.TruncateAt.END);
    titles.addView(title);
    mSubtitle = text("", 14, false, mTheme.dim);
    mSubtitle.setSingleLine(true);
    mSubtitle.setEllipsize(TextUtils.TruncateAt.END);
    titles.addView(mSubtitle);
    top.addView(titles, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
    root.addView(top);

    LinearLayout options = card();
    add(options, row(null, I18n.t("Hide message text"), I18n.t("RYDNEX shows only the app and sender"), mPrefs.hideText(),
                     mPrefs::setHideText));
    add(options, row(null, I18n.t("Skip silent notifications"), I18n.t("Low-priority ones stay on the phone"),
                     mPrefs.skipSilent(), mPrefs::setSkipSilent));
    root.addView(options);

    // Single horizontal row: [Search box (weight 1f)] [All] [On (N)]
    LinearLayout filterRow = new LinearLayout(this);
    filterRow.setOrientation(LinearLayout.HORIZONTAL);
    filterRow.setGravity(Gravity.CENTER_VERTICAL);

    LinearLayout searchBox = new LinearLayout(this);
    searchBox.setOrientation(LinearLayout.HORIZONTAL);
    searchBox.setGravity(Gravity.CENTER_VERTICAL);
    searchBox.setMinimumHeight(dp(46));
    searchBox.setPadding(dp(12), 0, dp(12), 0);
    searchBox.setBackground(LinkTheme.rounded(mTheme.card, Math.max(1, dp(1)), mTheme.stroke, dp(12)));

    ImageView searchIcon = new ImageView(this);
    searchIcon.setImageDrawable(new SearchIconDrawable(this, mTheme.dim));
    LinearLayout.LayoutParams siLp = new LinearLayout.LayoutParams(dp(16), dp(16));
    siLp.rightMargin = dp(8);
    searchBox.addView(searchIcon, siLp);

    EditText search = new EditText(this);
    search.setHint(I18n.t("Search installed apps…"));
    search.setSingleLine(true);
    LinkTheme.setTextSize(search, 16);
    search.setTextColor(mTheme.text);
    search.setHintTextColor(mTheme.dim);
    search.setBackground(null);
    search.setPadding(0, dp(8), 0, dp(8));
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
    searchBox.addView(search, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
    filterRow.addView(searchBox, new LinearLayout.LayoutParams(0, dp(46), 1f));

    mChipAll = chip(I18n.t("All"), true, v -> {
      if (mFilterOnOnly)
      {
        mFilterOnOnly = false;
        updateCounts();
        showApps();
      }
    });
    mChipOn = chip(I18n.t("On") + " (0)", false, v -> {
      if (!mFilterOnOnly)
      {
        mFilterOnOnly = true;
        updateCounts();
        showApps();
      }
    });
    LinearLayout.LayoutParams allLp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, dp(46));
    allLp.leftMargin = dp(8);
    filterRow.addView(mChipAll, allLp);
    LinearLayout.LayoutParams onLp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, dp(46));
    onLp.leftMargin = dp(8);
    filterRow.addView(mChipOn, onLp);

    LinearLayout.LayoutParams frLp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT,
                                                                   ViewGroup.LayoutParams.WRAP_CONTENT);
    frLp.bottomMargin = dp(12);
    root.addView(filterRow, frLp);

    mList = card();
    mList.addView(text(I18n.t("Loading apps…"), 14, false, mTheme.dim));
    root.addView(mList);
    updateCounts();

    // Labels and icons of every installed app take a moment; keep the screen responsive meanwhile.
    new Thread(() -> {
      List<App> found = installedApps();
      runOnUiThread(() -> {
        if (isFinishing() || isDestroyed())
          return;
        mApps = found;
        updateCounts();
        showApps();
      });
    }, "apps").start();

    setContentView(scroll);
  }

  @Override
  protected void onResume()
  {
    super.onResume();
    if (mTheme != null && (!LinkTheme.getMode(this).equals(mThemeMode) || LinkTheme.isDark(this) != mTheme.dark))
      recreate();
  }

  @Override
  @SuppressWarnings("deprecation")
  public void onBackPressed()
  {
    LinkTheme.navigateBack(this);
  }

  private int countAllowed()
  {
    if (mApps == null)
      return 0;
    int n = 0;
    for (App app : mApps)
      if (mPrefs.isAllowed(app.pkg))
        n++;
    return n;
  }

  private void updateCounts()
  {
    int on = countAllowed();
    mSubtitle.setText(on + " " + I18n.t("apps allowed · banking stays off"));
    mChipOn.setText(I18n.t("On") + " (" + on + ")");
    styleChip(mChipAll, !mFilterOnOnly);
    styleChip(mChipOn, mFilterOnOnly);
  }

  private TextView chip(String label, boolean active, View.OnClickListener onClick)
  {
    TextView t = text(label, 13.5f, true, active ? 0xFFFFFFFF : mTheme.text);
    t.setSingleLine(true);
    t.setPadding(dp(14), dp(8), dp(14), dp(8));
    t.setMinHeight(dp(46));
    t.setGravity(Gravity.CENTER);
    styleChip(t, active);
    t.setOnClickListener(onClick);
    return t;
  }

  private void styleChip(TextView t, boolean active)
  {
    t.setTextColor(active ? 0xFFFFFFFF : mTheme.text);
    t.setBackground(active ? LinkTheme.rounded(mTheme.accent, 0, 0, dp(12))
                           : LinkTheme.rounded(mTheme.card, Math.max(1, dp(1)), mTheme.stroke, dp(12)));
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
      boolean allowed = mPrefs.isAllowed(app.pkg);
      if (mFilterOnOnly && !allowed)
        continue;
      if (!mQuery.isEmpty() && !app.label.toLowerCase(Locale.getDefault()).contains(mQuery)
          && !app.pkg.contains(mQuery))
        continue;
      ImageView icon = new ImageView(this);
      icon.setImageDrawable(app.icon);
      add(mList, row(icon, app.label, null, allowed, on -> {
        mPrefs.setAllowed(app.pkg, on);
        updateCounts();
      }));
    }
    if (mList.getChildCount() == 0)
      mList.addView(text(mQuery.isEmpty() ? I18n.t("No apps") : I18n.t("No app matches “") + mQuery + "”",
                         14, false, mTheme.dim));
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
    texts.addView(text(title, 16, true, mTheme.text));
    if (desc != null)
      texts.addView(text(desc, 14, false, mTheme.dim));
    row.addView(texts, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
    Switch sw = mTheme.toggle(this);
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
      div.setBackgroundColor(mTheme.stroke);
      card.addView(div, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, Math.max(1, dp(1))));
    }
    card.addView(row);
  }

  private LinearLayout card()
  {
    LinearLayout c = new LinearLayout(this);
    c.setOrientation(LinearLayout.VERTICAL);
    c.setPadding(dp(16), dp(8), dp(16), dp(8));
    c.setBackground(mTheme.cardBg(this));
    LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT,
                                                                 ViewGroup.LayoutParams.WRAP_CONTENT);
    lp.bottomMargin = dp(12);
    c.setLayoutParams(lp);
    return c;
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

  private static final class SearchIconDrawable extends Drawable
  {
    private final android.graphics.Paint mPaint = new android.graphics.Paint(android.graphics.Paint.ANTI_ALIAS_FLAG);

    SearchIconDrawable(android.content.Context ctx, int color)
    {
      mPaint.setStyle(android.graphics.Paint.Style.STROKE);
      mPaint.setStrokeWidth(LinkTheme.dp(ctx, 1.7f));
      mPaint.setStrokeCap(android.graphics.Paint.Cap.ROUND);
      mPaint.setColor(color);
    }

    @Override
    public void draw(android.graphics.Canvas canvas)
    {
      android.graphics.Rect b = getBounds();
      float w = b.width();
      float h = b.height();
      if (w <= 0f || h <= 0f)
        return;
      float r = w * 0.30f;
      float cx = b.left + w * 0.42f;
      float cy = b.top + h * 0.42f;
      canvas.drawCircle(cx, cy, r, mPaint);
      canvas.drawLine(cx + r * 0.72f, cy + r * 0.72f, b.left + w * 0.88f, b.top + h * 0.88f, mPaint);
    }

    @Override
    public void setAlpha(int alpha)
    {
      mPaint.setAlpha(alpha);
    }

    @Override
    public void setColorFilter(android.graphics.ColorFilter colorFilter)
    {
      mPaint.setColorFilter(colorFilter);
    }

    @Override
    public int getOpacity()
    {
      return android.graphics.PixelFormat.TRANSLUCENT;
    }
  }
}

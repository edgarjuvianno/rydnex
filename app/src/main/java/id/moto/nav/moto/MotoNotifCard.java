package id.moto.nav.moto;

import android.content.Context;
import android.graphics.Typeface;
import android.graphics.drawable.Drawable;
import android.graphics.drawable.GradientDrawable;
import android.text.TextUtils;
import android.util.TypedValue;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.widget.FrameLayout;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;
import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import id.moto.nav.R;
import java.util.List;

// The notifications card of the left column (spec home-cards.html). Navigation off: a list that scrolls inside the
// card with a fixed MotoI18n.t("Clear all") under it. Navigation on: one notification at a time, swiped left / right,
// no clear. Empty: a bell and MotoI18n.t("No notifications"); no phone linked: MotoI18n.t("Phone not connected") with a
// shortcut to Phone link settings.
final class MotoNotifCard extends FrameLayout
{
  interface Listener
  {
    void onClearAll();

    void onOpenPhoneLink();

    default void onOpenList() {}

    default void onItemClick(int index)
    {
      onOpenList();
    }
  }

  static final class Item
  {
    @Nullable
    final Drawable icon;
    final String title;
    final String text;
    final String time;

    Item(@Nullable Drawable icon, @NonNull String title, @NonNull String text, @NonNull String time)
    {
      this.icon = icon;
      this.title = title;
      this.text = text;
      this.time = time;
    }
  }

  static final int kItems = 0;
  static final int kEmpty = 1;
  static final int kNotLinked = 2;

  private final Listener mListener;
  private final ScrollView mScroll;
  private final LinearLayout mList;
  private final LinearLayout mHome;
  private final TextView mClear;
  private final View mClearLine;
  private final LinearLayout mNav;
  private final MotoPager mPager;
  private final LinearLayout mDots;
  private final TextView mCount;
  private final LinearLayout mState;
  @Nullable
  private MotoColors mColors;
  private boolean mNavMode;
  private int mKind = -1;
  @NonNull
  private List<Item> mItems = java.util.Collections.emptyList();

  MotoNotifCard(@NonNull Context context, @NonNull Listener listener)
  {
    super(context);
    mListener = listener;
    setClipToOutline(true);

    mHome = new LinearLayout(context);
    mHome.setOrientation(LinearLayout.VERTICAL);
    mScroll = new ScrollView(context);
    mScroll.setVerticalScrollBarEnabled(true);
    mScroll.setScrollbarFadingEnabled(false);
    mScroll.setOverScrollMode(View.OVER_SCROLL_NEVER);
    mScroll.setFadingEdgeLength(dp(17));
    mScroll.setVerticalFadingEdgeEnabled(true);
    mList = new LinearLayout(context);
    mList.setOrientation(LinearLayout.VERTICAL);
    mList.setPadding(dp(14), dp(10), dp(14), dp(6));
    mScroll.addView(
        mList, new ViewGroup.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));
    mHome.addView(mScroll, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f));
    mClearLine = new View(context);
    mHome.addView(mClearLine, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, hairline()));
    mClear = new TextView(context);
    mClear.setText(MotoI18n.t("Clear all"));
    mClear.setTextSize(TypedValue.COMPLEX_UNIT_SP, MotoUiScale.sp(getContext(), 13f));
    mClear.setTypeface(Typeface.DEFAULT_BOLD);
    mClear.setLetterSpacing(0.02f);
    mClear.setGravity(Gravity.CENTER);
    mClear.setMinHeight(dp(44));
    mClear.setMinimumHeight(dp(44));
    mClear.setOnClickListener(v -> mListener.onClearAll());
    mHome.addView(mClear, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, dp(44)));
    addView(mHome, fill());

    mNav = new LinearLayout(context);
    mNav.setOrientation(LinearLayout.VERTICAL);
    mNav.setGravity(Gravity.CENTER_VERTICAL);
    mNav.setPadding(dp(12), dp(5), dp(12), dp(5));
    mPager = new MotoPager(context);
    mNav.addView(mPager, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, dp(42)));
    LinearLayout dotsRow = new LinearLayout(context);
    dotsRow.setOrientation(LinearLayout.HORIZONTAL);
    dotsRow.setGravity(Gravity.CENTER_VERTICAL);
    dotsRow.setPadding(dp(38), dp(2), 0, 0);
    mDots = new LinearLayout(context);
    mDots.setOrientation(LinearLayout.HORIZONTAL);
    mDots.setGravity(Gravity.CENTER_VERTICAL);
    dotsRow.addView(mDots);
    mCount = new TextView(context);
    mCount.setTextSize(TypedValue.COMPLEX_UNIT_SP, MotoUiScale.sp(getContext(), 11f));
    mCount.setPadding(dp(4), 0, 0, 0);
    dotsRow.addView(mCount);
    mNav.addView(dotsRow);
    mPager.setListener(new MotoPager.Listener() {
      @Override
      public void onPageChanged(int page, boolean byUser)
      {
        updateDots();
      }

      @Override
      public void onInteraction()
      {}
    });
    addView(mNav, fill());

    mState = new LinearLayout(context);
    mState.setGravity(Gravity.CENTER);
    addView(mState, fill());
  }

  void setColors(@NonNull MotoColors c)
  {
    mColors = c;
    setBackground(MotoColors.hudSurface(getContext(), c, 22));
    MotoColors.applyRoundOutline(this, 22);
    mClearLine.setBackgroundColor(c.hudStroke);
    mCount.setTextColor(c.textDim);
    mClear.setTextColor(c.accent);
    render();
  }

  void setNavMode(boolean nav)
  {
    if (nav == mNavMode)
      return;
    mNavMode = nav;
    render();
  }

  void show(int kind, @NonNull List<Item> items)
  {
    mKind = kind;
    mItems = items;
    render();
  }

  private void render()
  {
    MotoColors c = mColors;
    if (c == null || mKind < 0)
      return;
    boolean items = mKind == kItems && !mItems.isEmpty();
    mHome.setVisibility(items && !mNavMode ? VISIBLE : GONE);
    mNav.setVisibility(items && mNavMode ? VISIBLE : GONE);
    mState.setVisibility(items ? GONE : VISIBLE);
    if (!items)
    {
      renderState(c, mKind == kNotLinked);
      return;
    }
    if (mNavMode)
    {
      int page = Math.min(mPager.getPage(), mItems.size() - 1);
      while (mPager.getPageCount() > 0)
        mPager.removePage(mPager.getChildAt(0));
      for (int i = 0; i < mItems.size(); i++)
      {
        final int idx = i;
        View pageView = row(c, mItems.get(idx));
        pageView.setOnClickListener(v -> mListener.onItemClick(idx));
        mPager.addPage(pageView);
      }
      mPager.setPage(Math.max(0, page), false);
      mDots.removeAllViews();
      int dots = Math.min(mItems.size(), 5);
      for (int i = 0; i < dots; i++)
        mDots.addView(new View(getContext()));
      updateDots();
      return;
    }
    mList.removeAllViews();
    for (int i = 0; i < mItems.size(); i++)
    {
      if (i > 0)
      {
        View div = new View(getContext());
        div.setBackgroundColor(c.hudStroke);
        LinearLayout.LayoutParams divLp =
            new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, hairline());
        divLp.setMargins(0, dp(6), 0, dp(6));
        mList.addView(div, divLp);
      }
      final int idx = i;
      View row = row(c, mItems.get(idx));
      row.setOnClickListener(v -> mListener.onItemClick(idx));
      mList.addView(row);
    }
  }

  private void updateDots()
  {
    MotoColors c = mColors;
    if (c == null)
      return;
    int n = mDots.getChildCount();
    int page = mPager.getPage();
    int on = n == 0 ? 0 : Math.min(page, n - 1);
    for (int i = 0; i < n; i++)
    {
      View d = mDots.getChildAt(i);
      boolean active = i == on;
      LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(dp(active ? 12 : 4), dp(4));
      lp.rightMargin = dp(4);
      d.setLayoutParams(lp);
      d.setBackground(MotoColors.rounded(active ? c.text : (c.textDim & 0x00FFFFFF) | 0x66000000, dp(2)));
    }
    mCount.setText((page + 1) + " / " + mItems.size());
  }

  @NonNull
  private View row(@NonNull MotoColors c, @NonNull Item it)
  {
    LinearLayout row = new LinearLayout(getContext());
    row.setOrientation(LinearLayout.HORIZONTAL);
    row.setGravity(Gravity.CENTER_VERTICAL);
    ImageView icon = new ImageView(getContext());
    if (it.icon != null)
      icon.setImageDrawable(it.icon);
    else
    {
      icon.setImageResource(R.drawable.ic_moto_bell);
      icon.setColorFilter(c.textDim);
      icon.setPadding(dp(5), dp(5), dp(5), dp(5));
      icon.setBackground(MotoColors.oval(c.hudSubtle));
    }
    int iconSize = dp(mNavMode ? 28 : 26);
    row.addView(icon, new LinearLayout.LayoutParams(iconSize, iconSize));
    LinearLayout col = new LinearLayout(getContext());
    col.setOrientation(LinearLayout.VERTICAL);
    LinearLayout top = new LinearLayout(getContext());
    top.setOrientation(LinearLayout.HORIZONTAL);
    top.setGravity(Gravity.CENTER_VERTICAL);
    TextView title = text(13.5f, c.text);
    title.setTypeface(Typeface.DEFAULT_BOLD);
    title.setText(it.title);
    top.addView(title, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
    TextView time = text(11.5f, c.textDim);
    time.setText(it.time);
    time.setPadding(dp(6), 0, 0, 0);
    top.addView(time);
    col.addView(top);
    if (!it.text.isEmpty())
    {
      TextView msg = text(12f, c.textDim);
      msg.setText(it.text);
      col.addView(msg);
    }
    LinearLayout.LayoutParams colLp = new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f);
    colLp.leftMargin = dp(9);
    row.addView(col, colLp);
    return row;
  }

  private void renderState(@NonNull MotoColors c, boolean notLinked)
  {
    mState.removeAllViews();
    ImageView icon = new ImageView(getContext());
    icon.setImageResource(notLinked ? R.drawable.ic_moto_phone : R.drawable.ic_moto_bell);
    icon.setColorFilter(notLinked ? c.accent : c.textDim);
    if (!notLinked)
      icon.setAlpha(0.5f);
    TextView title = text(mNavMode ? 12.5f : 13.5f, notLinked ? c.text : c.textDim);
    title.setTypeface(notLinked ? Typeface.DEFAULT_BOLD : Typeface.create("sans-serif-medium", Typeface.NORMAL));
    title.setText(notLinked ? MotoI18n.t("Phone not connected") : MotoI18n.t("No notifications"));
    TextView pill = null;
    if (notLinked)
    {
      pill = text(mNavMode ? 12f : 12.5f, c.text);
      pill.setTypeface(Typeface.DEFAULT_BOLD);
      pill.setText(mNavMode ? MotoI18n.t("Settings") : MotoI18n.t("Phone link settings"));
      pill.setSingleLine(false);
      pill.setMaxLines(1);
      pill.setHorizontallyScrolling(false);
      int minSp = Math.max(8, Math.round(MotoUiScale.minSp(getContext(), 10f)));
      int maxSp = Math.max(minSp + 1, Math.round(MotoUiScale.sp(getContext(), mNavMode ? 12f : 13f)));
      androidx.core.widget.TextViewCompat.setAutoSizeTextTypeUniformWithConfiguration(
          pill, minSp, maxSp, 1, TypedValue.COMPLEX_UNIT_SP);
      pill.setGravity(Gravity.CENTER);
      int ph = 44;
      int pad = mNavMode ? 12 : 16;
      GradientDrawable pbg = MotoColors.rounded(c.hudSubtle, dp(ph / 2f));
      pbg.setStroke(Math.max(1, dp(1)), c.hudStroke);
      pill.setBackground(pbg);
      pill.setMinHeight(dp(ph));
      pill.setMinimumHeight(dp(ph));
      pill.setPadding(dp(pad), 0, dp(pad), 0);
      pill.setOnClickListener(v -> mListener.onOpenPhoneLink());
    }
    if (mNavMode)
    {
      // One row: icon, text, and the Settings pill on the right when the phone is missing.
      mState.setOrientation(LinearLayout.HORIZONTAL);
      mState.setPadding(dp(12), dp(6), dp(10), dp(6));
      mState.setGravity(notLinked ? Gravity.CENTER_VERTICAL : Gravity.CENTER);
      mState.addView(icon, new LinearLayout.LayoutParams(dp(notLinked ? 19 : 18), dp(notLinked ? 19 : 18)));
      LinearLayout col = new LinearLayout(getContext());
      col.setOrientation(LinearLayout.VERTICAL);
      col.addView(title);
      if (notLinked)
      {
        TextView sub = text(11f, c.textDim);
        sub.setText(MotoI18n.t("Connect RYDNEX LINK"));
        col.addView(sub);
      }
      LinearLayout.LayoutParams colLp =
          notLinked
              ? new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f)
              : new LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
      colLp.leftMargin = dp(notLinked ? 8 : 7);
      colLp.rightMargin = dp(6);
      mState.addView(col, colLp);
      if (pill != null)
        mState.addView(pill, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, dp(44)));
      return;
    }
    mState.setOrientation(LinearLayout.VERTICAL);
    mState.setPadding(dp(12), dp(6), dp(12), dp(6));
    mState.setGravity(Gravity.CENTER);
    if (notLinked)
    {
      LinearLayout head = new LinearLayout(getContext());
      head.setOrientation(LinearLayout.HORIZONTAL);
      head.setGravity(Gravity.CENTER);
      head.addView(icon, new LinearLayout.LayoutParams(dp(18), dp(18)));
      LinearLayout.LayoutParams tLp =
          new LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
      tLp.leftMargin = dp(6);
      head.addView(title, tLp);
      mState.addView(head,
                     new LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT));
    }
    else
    {
      mState.addView(icon, new LinearLayout.LayoutParams(dp(24), dp(24)));
      LinearLayout.LayoutParams titleLp =
          new LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
      titleLp.topMargin = dp(3);
      mState.addView(title, titleLp);
    }
    TextView sub = text(11.5f, c.textDim);
    sub.setSingleLine(false);
    sub.setMaxLines(2);
    sub.setEllipsize(TextUtils.TruncateAt.END);
    sub.setGravity(Gravity.CENTER);
    sub.setPadding(dp(6), 0, dp(6), 0);
    sub.setText(notLinked ? MotoI18n.t("Connect RYDNEX LINK to see phone notifications")
                          : MotoI18n.t("Messages from your phone show here"));
    if (!notLinked)
      sub.setAlpha(0.8f);
    LinearLayout.LayoutParams subLp =
        new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
    subLp.topMargin = dp(2);
    mState.addView(sub, subLp);
    if (pill != null)
    {
      LinearLayout.LayoutParams pillLp =
          new LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, dp(44));
      pillLp.topMargin = dp(6);
      mState.addView(pill, pillLp);
    }
  }

  @NonNull
  private TextView text(float sp, int color)
  {
    TextView t = new TextView(getContext());
    t.setTextSize(TypedValue.COMPLEX_UNIT_SP, MotoUiScale.sp(getContext(), sp));
    t.setTextColor(color);
    t.setSingleLine(true);
    t.setEllipsize(TextUtils.TruncateAt.END);
    return t;
  }

  @NonNull
  private static LayoutParams fill()
  {
    return new LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT);
  }

  private int hairline()
  {
    return Math.max(1, dp(1) / 2);
  }

  private int dp(float v)
  {
    return MotoUiScale.dp(getContext(), v);
  }
}

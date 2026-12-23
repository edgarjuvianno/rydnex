package id.moto.nav.engine.routing;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

/// Minimal route-mark value (replaces Organic Maps SDK RouteMarkData) used by
/// MotoTripPlans while Valhalla/Ferrostar routing lands in Phases 2-3.
public final class RouteMarkData
{
  public final RouteMarkType mPointType;
  public final boolean mIsMyPosition;
  public final double mLat;
  public final double mLon;
  @Nullable public final String mTitle;
  public final int mIntermediateIndex;
  @NonNull public final String mSymbol;
  public final boolean mIsPassed;

  public RouteMarkData(@NonNull RouteMarkType type, boolean isMyPosition, double lat, double lon,
                       @Nullable String title, int intermediateIndex, @Nullable String symbol)
  {
    this(type, isMyPosition, lat, lon, title, intermediateIndex, symbol, false);
  }

  public RouteMarkData(@NonNull RouteMarkType type, boolean isMyPosition, double lat, double lon,
                       @Nullable String title, int intermediateIndex, @Nullable String symbol,
                       boolean isPassed)
  {
    mPointType = type;
    mIsMyPosition = isMyPosition;
    mLat = lat;
    mLon = lon;
    mTitle = title;
    mIntermediateIndex = intermediateIndex;
    mSymbol = symbol == null ? "" : symbol;
    mIsPassed = isPassed;
  }
}

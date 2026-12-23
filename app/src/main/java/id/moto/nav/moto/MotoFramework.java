package id.moto.nav.moto;

import android.content.Context;
import android.net.Uri;
import android.view.View;
import android.view.Window;
import android.view.WindowManager;
import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import id.moto.nav.MotoMainActivity;
import id.moto.nav.engine.map.MapSceneController;
import id.moto.nav.engine.routing.RouteMarkData;
import id.moto.nav.engine.routing.RouteMarkType;
import id.moto.nav.engine.util.SolarCalculator;
import java.lang.ref.WeakReference;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

/// Bridges legacy cockpit calls onto MapSceneController, MotoRoutingController, SolarCalculator and MotoPlaces.
public final class MotoFramework
{
  public enum RequestType { EMPTY, MAP, ROUTE, SEARCH, CROSSHAIR }

  @Nullable private static WeakReference<MotoMainActivity> sActivity;
  private static double sApiLat;
  private static double sApiLon;
  @NonNull private static String sApiName = "";
  private static boolean sHasApiPoint;

  private MotoFramework() {}

  public static void bind(@Nullable MotoMainActivity activity)
  {
    sActivity = activity == null ? null : new WeakReference<>(activity);
  }

  @Nullable
  private static MotoMainActivity activity()
  {
    return sActivity == null ? null : sActivity.get();
  }

  @Nullable
  private static MapSceneController mapScene()
  {
    MotoMainActivity a = activity();
    return a == null ? null : a.getMapScene();
  }

  @NonNull
  static double[] cameraOrDefaultLatLon()
  {
    MapSceneController m = mapScene();
    double[] c = m == null ? null : m.getCameraCenter();
    if (c != null && c.length >= 2 && (c[0] != 0 || c[1] != 0))
      return c;
    return new double[]{-6.9175, 107.6191};
  }

  static void keepScreenOn(boolean on, @NonNull Window window)
  {
    if (on)
      window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON);
    else
      window.clearFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON);
  }

  @NonNull
  static String keyboardLocale(@NonNull Context context)
  {
    String lang = Locale.getDefault().getLanguage();
    return lang == null || lang.isEmpty() ? "en" : lang;
  }

  static boolean nativeIsDayTime(long utcSeconds, double lat, double lon)
  {
    return SolarCalculator.isDayTime(lat, lon, utcSeconds);
  }

  static boolean nativeIsTransitSchemeEnabled() { return false; }
  static void nativeSaveSettingSchemeEnabled(boolean enabled) {}
  static void nativeSetTransitSchemeEnabled(boolean enabled) {}
  static boolean nativeIsIsolinesLayerEnabled() { return false; }
  static void nativeSetIsolinesLayerEnabled(boolean enabled) {}
  static boolean nativeIsOutdoorsLayerEnabled() { return false; }
  static void nativeSetOutdoorsLayerEnabled(boolean enabled) {}

  static void nativeSetVisibleRect(int left, int top, int right, int bottom)
  {
    MapSceneController m = mapScene();
    if (m == null)
      return;
    View mv = m.getMapView();
    int w = mv.getWidth();
    int h = mv.getHeight();
    int padRight = w > right && right > 0 ? w - right : 0;
    int padBottom = h > bottom && bottom > 0 ? h - bottom : 0;
    m.setVisiblePadding(Math.max(0, left), Math.max(0, top), padRight, padBottom);
  }

  static void nativeSetViewportCenter(double lat, double lon, int zoom)
  {
    MapSceneController m = mapScene();
    if (m != null)
      m.moveToPoint(lat, lon, zoom, true);
  }

  static void nativeZoomToPoint(double lat, double lon, int zoom, boolean animate)
  {
    MapSceneController m = mapScene();
    if (m != null)
      m.moveToPoint(lat, lon, zoom, animate);
  }

  static void nativeStopLocationFollow()
  {
    MotoLocationState.setMode(MotoLocationState.NOT_FOLLOW);
  }

  @NonNull
  static RequestType nativeParseAndSetApiUrl(@NonNull String url)
  {
    sHasApiPoint = false;
    try
    {
      Uri u = Uri.parse(url);
      String ll = u.getQueryParameter("ll");
      if (ll == null)
        return RequestType.EMPTY;
      String[] parts = ll.split(",");
      if (parts.length != 2)
        return RequestType.EMPTY;
      sApiLat = Double.parseDouble(parts[0].trim());
      sApiLon = Double.parseDouble(parts[1].trim());
      String n = u.getQueryParameter("n");
      sApiName = n == null ? "" : n;
      sHasApiPoint = true;
      return RequestType.MAP;
    }
    catch (Exception e)
    {
      return RequestType.EMPTY;
    }
  }

  static void executeMapApiRequest()
  {
    if (!sHasApiPoint)
      return;
    MapSceneController m = mapScene();
    if (m != null)
    {
      m.setSelectedPlace(sApiLat, sApiLon, sApiName);
      m.moveToPoint(sApiLat, sApiLon, 16, true);
    }
  }

  static void setSavedPins(@NonNull String[] names, @NonNull double[] lats, @NonNull double[] lons, int selected)
  {
    MapSceneController m = mapScene();
    if (m == null)
      return;
    if (names.length == 0)
    {
      m.clearSavedPlaces();
      return;
    }
    List<MapSceneController.SavedPin> pins = new ArrayList<>(names.length);
    for (int i = 0; i < names.length && i < lats.length && i < lons.length; i++)
      pins.add(new MapSceneController.SavedPin(lats[i], lons[i], names[i]));
    m.setSavedPlaces(pins);
    if (selected >= 0 && selected < pins.size())
    {
      MapSceneController.SavedPin sel = pins.get(selected);
      m.setSelectedPlace(sel.lat, sel.lon, sel.title);
    }
  }

  @NonNull
  static String nativeGetAddress(double lat, double lon)
  {
    return MotoPlaces.spotName(lat, lon);
  }

  @Nullable
  static double[] nativeGetRouteLine()
  {
    return MotoRoutingController.get().getRouteLine();
  }

  @Nullable
  static RouteMarkData[] nativeGetRoutePoints()
  {
    return MotoRoutingController.get().getRoutePoints();
  }

  static boolean nativeIsRoutePointsLimitReached()
  {
    return MotoRoutingController.get().isPointsLimitReached();
  }

  static void nativeRemoveRoutePoint(@NonNull RouteMarkType type, int intermediateIndex)
  {
    MotoRoutingController.get().removePoint(type, intermediateIndex);
  }

  static void nativeMoveRoutePoint(int from, int to)
  {
    MotoRoutingController.get().movePoint(from, to);
  }

  static void nativeReplaceRoutePoint(@NonNull String title, @NonNull String sub, @NonNull RouteMarkType type,
                                      int idx, boolean isMyPos, double lat, double lon)
  {
    MotoRoutingController.get().replacePoint(title, sub, type, idx, isMyPos, lat, lon);
  }

  static double nativeGetDistanceToStop(double lat, double lon)
  {
    return MotoRoutingController.get().getDistanceToStop(lat, lon);
  }

  static void nativeShowDetour(@Nullable double[] leg1, @Nullable double[] leg2)
  {
    MapSceneController m = mapScene();
    if (m != null)
      m.showDetour(leg1, leg2);
  }

  static void nativeHideDetour()
  {
    MapSceneController m = mapScene();
    if (m != null)
      m.hideDetour();
  }
}

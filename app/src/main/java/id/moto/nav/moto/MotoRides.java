package id.moto.nav.moto;

import android.content.Context;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import id.moto.link.protocol.Message;
import id.moto.link.protocol.Rides;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;

/// Builds the ride history messages for the phone from the same trip data the Trips screen reads, so the numbers
/// match the head unit.
final class MotoRides
{
  private MotoRides() {}

  @NonNull
  static Message list(@NonNull Context context, int limit)
  {
    MotoTrips store = MotoTrips.get(context);
    List<MotoTrips.Trip> trips = store.load();
    long now = System.currentTimeMillis();
    List<Rides.Summary> rides = new ArrayList<>();
    for (int i = 0; i < Math.min(limit, trips.size()); i++)
      rides.add(summary(store, trips.get(i)));
    return Rides.tripsList(new Rides.RidesList(totals(trips, MotoTripsActivity.startOfWeek(), now),
                                               totals(trips, MotoTripsActivity.startOfMonth(), now),
                                               totals(trips, 0, now), rides));
  }

  @NonNull
  private static Rides.Totals totals(@NonNull List<MotoTrips.Trip> trips, long from, long to)
  {
    double meters = 0;
    int count = 0;
    long ms = 0;
    for (MotoTrips.Trip t : trips)
    {
      if (t.start < from || t.start >= to)
        continue;
      meters += t.meters;
      ++count;
      ms += t.end - t.start;
    }
    return new Rides.Totals(meters, count, ms);
  }

  @NonNull
  private static Rides.Summary summary(@NonNull MotoTrips store, @NonNull MotoTrips.Trip t)
  {
    MotoTripSamples.Series series = store.series(t);
    int climb = series == null ? 0 : Math.round(MotoTripSamples.climb(series.altitudeM));
    int lean = -1;
    if (series != null)
    {
      float left = max(series.leanDeg, 1);
      float right = max(series.leanDeg, -1);
      float best = Math.max(Float.isNaN(left) ? 0 : left, Float.isNaN(right) ? 0 : right);
      if (!Float.isNaN(left) || !Float.isNaN(right))
        lean = Math.round(best);
    }
    return new Rides.Summary(t.start / 1000, t.end / 1000, t.meters, t.movingMs, t.maxKmh, t.avgKmh(), climb, lean,
                             t.path.length / 2);
  }

  private static float max(@NonNull float[] values, int sign)
  {
    float best = Float.NaN;
    for (float v : values)
      if (!Float.isNaN(v) && (Float.isNaN(best) || v * sign > best))
        best = v * sign;
    return best;
  }

  /// The parts of one ride, or null when no such ride is stored any more.
  @Nullable
  static List<Message> ride(@NonNull Context context, long id)
  {
    MotoTrips store = MotoTrips.get(context);
    MotoTrips.Trip trip = null;
    for (MotoTrips.Trip t : store.load())
    {
      if (t.start / 1000 == id)
      {
        trip = t;
        break;
      }
    }
    if (trip == null)
      return null;
    MotoTripSamples.Series series = store.series(trip);
    MotoTripTrack full = store.readTrack(trip.start);
    int n;
    double[] lat;
    double[] lon;
    long[] sec;
    float[] alt;
    if (full != null && full.size() >= 2)
    {
      n = full.size();
      lat = full.lat;
      lon = full.lon;
      alt = full.altitude;
      sec = new long[n];
      for (int i = 0; i < n; i++)
        sec[i] = full.sec[i];
    }
    else
    {
      // Rides from before 2.7 keep only a rough line of at most a few dozen points.
      n = trip.path.length / 2;
      lat = new double[n];
      lon = new double[n];
      sec = new long[n];
      alt = new float[n];
      long length = Math.max(1, (trip.end - trip.start) / 1000);
      for (int i = 0; i < n; i++)
      {
        lat[i] = trip.path[2 * i];
        lon[i] = trip.path[2 * i + 1];
        sec[i] = i < trip.pathSec.length ? trip.pathSec[i] : (n == 1 ? 0 : length * i / (n - 1));
        int index = (int) sec[i];
        alt[i] = series != null && index < series.altitudeM.length ? series.altitudeM[index] : Float.NaN;
      }
    }
    double[] ele = filled(alt);
    int[] speed = series == null ? new int[0] : Rides.decimate(series.speedKmh);
    int[] altitude = series == null ? new int[0] : Rides.decimate(series.altitudeM);
    return Rides.tripParts(new Rides.Track(id, Arrays.copyOf(lat, n), Arrays.copyOf(lon, n), sec, ele, speed,
                                           altitude));
  }

  /// Altitude with the gaps filled from the last known value; null when the ride has none at all.
  @Nullable
  private static double[] filled(@NonNull float[] altitude)
  {
    double[] out = new double[altitude.length];
    double last = Double.NaN;
    for (float a : altitude)
    {
      if (!Float.isNaN(a))
      {
        last = a;
        break;
      }
    }
    if (Double.isNaN(last))
      return null;
    for (int i = 0; i < altitude.length; i++)
    {
      if (!Float.isNaN(altitude[i]))
        last = altitude[i];
      out[i] = last;
    }
    return out;
  }
}

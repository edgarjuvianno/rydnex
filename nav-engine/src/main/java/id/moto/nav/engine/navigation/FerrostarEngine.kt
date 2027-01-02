package id.moto.nav.engine.navigation

import java.time.Instant
import java.util.UUID
import uniffi.ferrostar.CourseFiltering
import uniffi.ferrostar.CourseOverGround
import uniffi.ferrostar.GeographicCoordinate
import uniffi.ferrostar.NavState
import uniffi.ferrostar.NavigationControllerConfig
import uniffi.ferrostar.Navigator
import uniffi.ferrostar.Route
import uniffi.ferrostar.RouteDeviation
import uniffi.ferrostar.RouteDeviationTracking
import uniffi.ferrostar.Speed
import uniffi.ferrostar.TripState
import uniffi.ferrostar.UserLocation
import uniffi.ferrostar.WaypointAdvanceMode
import uniffi.ferrostar.createNavigator
import uniffi.ferrostar.createOsrmResponseParser
import uniffi.ferrostar.stepAdvanceDistanceEntryAndExit
import uniffi.ferrostar.stepAdvanceDistanceToEndOfStep

/**
 * Java-facing facade over Ferrostar's UniFFI [Navigator] (Rust state machine: snapping, step progression,
 * deviation detection, spoken/visual instruction triggers). Kotlin only because UniFFI exposes unsigned
 * value classes whose mangled names Java cannot call. NOT thread-safe: [FerrostarNavigationBridge] serializes access.
 */
class FerrostarEngine private constructor(
    private val navigator: Navigator,
    private val route: Route,
    val routeIndex: Int,
) : AutoCloseable {
    private var state: NavState? = null
    private var lastSpokenId: UUID? = null

    companion object {
        /** Parses a Valhalla `format=osrm` response (polyline6) and returns how many routes it holds. */
        @JvmStatic
        fun routeCount(osrmResponse: ByteArray): Int =
            createOsrmResponseParser(6u).parseResponse(osrmResponse).size

        @JvmStatic
        fun create(osrmResponse: ByteArray, routeIndex: Int, maxDeviationM: Double): FerrostarEngine {
            val routes = createOsrmResponseParser(6u).parseResponse(osrmResponse)
            val route = routes[routeIndex.coerceIn(0, routes.size - 1)]
            val config = NavigationControllerConfig(
                WaypointAdvanceMode.WaypointWithinRange(100.0),
                stepAdvanceDistanceEntryAndExit(30u, 5u, 32u),
                stepAdvanceDistanceToEndOfStep(30u, 32u),
                // T3.2: off-route policy, > maxDeviationM (35 m) from the route line.
                RouteDeviationTracking.StaticThreshold(25u, maxDeviationM),
                CourseFiltering.SNAP_TO_ROUTE,
            )
            return FerrostarEngine(createNavigator(route, config, false), route, routeIndex)
        }
    }

    /** Route geometry as [lat, lon] pairs. */
    fun geometry(): List<DoubleArray> = route.geometry.map { doubleArrayOf(it.lat, it.lng) }

    /** Maneuver (step end) points as [lat, lon]; excludes trivial CONTINUE+STRAIGHT / NEW_NAME splits so mid-curve OSM splits never mask hairpins. */
    fun maneuverPoints(): List<DoubleArray> =
        route.steps.mapNotNull { step ->
            val primary = step.visualInstructions.lastOrNull()?.primaryContent
            val t = primary?.maneuverType?.name ?: ""
            val m = primary?.maneuverModifier?.name ?: ""
            val trivial =
                t == "NEW_NAME" ||
                    t == "NOTIFICATION" ||
                    (t == "CONTINUE" && (m.isEmpty() || m == "STRAIGHT" || m == "SLIGHT_LEFT" || m == "SLIGHT_RIGHT"))
            if (trivial) null else step.geometry.lastOrNull()
        }.map { doubleArrayOf(it.lat, it.lng) }

    /** Intermediate + final waypoints as [lat, lon]. */
    fun waypoints(): List<DoubleArray> = route.waypoints.map { doubleArrayOf(it.coordinate.lat, it.coordinate.lng) }

    fun totalDistanceM(): Double = route.distance

    private fun location(lat: Double, lon: Double, speedMps: Double, courseDeg: Double, accuracyM: Double, timeMs: Long) =
        UserLocation(
            GeographicCoordinate(lat, lon),
            accuracyM,
            if (courseDeg >= 0.0) CourseOverGround(courseDeg.toInt().mod(360).toUShort(), 15u) else null,
            Instant.ofEpochMilli(timeMs),
            Speed(speedMps.coerceAtLeast(0.0), null),
        )

    fun start(lat: Double, lon: Double, speedMps: Double, courseDeg: Double, accuracyM: Double, timeMs: Long): NavSnapshot {
        val loc = location(lat, lon, speedMps, courseDeg, accuracyM, timeMs)
        state = navigator.getInitialState(loc)
        return snapshot(loc)
    }

    fun update(lat: Double, lon: Double, speedMps: Double, courseDeg: Double, accuracyM: Double, timeMs: Long): NavSnapshot {
        val loc = location(lat, lon, speedMps, courseDeg, accuracyM, timeMs)
        val current = state ?: return start(lat, lon, speedMps, courseDeg, accuracyM, timeMs)
        state = navigator.updateUserLocation(loc, current)
        return snapshot(loc)
    }

    fun advanceToNextStep(): NavSnapshot {
        val current = state ?: return NavSnapshot.idle()
        state = navigator.advanceToNextStep(current)
        return snapshot(null)
    }

    private fun snapshot(raw: UserLocation?): NavSnapshot {
        val b = NavSnapshot.Builder()
        b.routeIndex = routeIndex
        when (val trip = state?.tripState) {
            is TripState.Navigating -> {
                val snapped = trip.snappedUserLocation
                val user = trip.userLocation
                b.state =
                    if (trip.deviation is RouteDeviation.Deviation) NavSnapshot.State.OFF_ROUTE else NavSnapshot.State.NAVIGATING
                b.lat = user.coordinates.lat
                b.lon = user.coordinates.lng
                b.snappedLat = snapped.coordinates.lat
                b.snappedLon = snapped.coordinates.lng
                b.courseDeg = (snapped.courseOverGround ?: user.courseOverGround)?.degrees?.toDouble() ?: -1.0
                b.speedMps = user.speed?.value ?: 0.0
                b.distanceToManeuverM = trip.progress.distanceToNextManeuver
                b.distanceRemainingM = trip.progress.distanceRemaining
                b.durationRemainingS = trip.progress.durationRemaining
                trip.visualInstruction?.let { vi ->
                    b.primaryText = vi.primaryContent.text
                    b.secondaryText = vi.secondaryContent?.text
                    b.maneuverType = vi.primaryContent.maneuverType?.name ?: ""
                    b.maneuverModifier = vi.primaryContent.maneuverModifier?.name ?: ""
                }
                b.roadName = trip.remainingSteps.firstOrNull()?.roadName ?: ""
                b.stepsRemaining = trip.remainingSteps.size
                b.annotationJson = trip.annotationJson
                trip.spokenInstruction?.let { si ->
                    if (si.utteranceId != lastSpokenId) {
                        lastSpokenId = si.utteranceId
                        b.spokenText = si.text
                    }
                }
            }
            is TripState.Complete -> {
                b.state = NavSnapshot.State.ARRIVED
                b.lat = trip.userLocation.coordinates.lat
                b.lon = trip.userLocation.coordinates.lng
                b.snappedLat = b.lat
                b.snappedLon = b.lon
                b.primaryText = "Arrived"
                b.maneuverType = "ARRIVE"
                b.distanceRemainingM = 0.0
            }
            else -> {
                raw?.let {
                    b.lat = it.coordinates.lat
                    b.lon = it.coordinates.lng
                }
            }
        }
        return b.build()
    }

    override fun close() {
        state?.destroy()
        state = null
        navigator.close()
    }
}

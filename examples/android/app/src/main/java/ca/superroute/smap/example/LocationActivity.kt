package ca.superroute.smap.example

import android.Manifest
import android.app.Activity
import android.content.pm.PackageManager
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.view.ViewGroup
import android.widget.Button
import android.widget.FrameLayout
import android.widget.LinearLayout
import android.widget.TextView
import ca.superroute.smap.SMap
import ca.superroute.smap.SMapLine
import ca.superroute.smap.SMapLineProgressAt
import ca.superroute.smap.SMapLineOptions
import ca.superroute.smap.SMapLocation
import ca.superroute.smap.SMapLocationSource
import ca.superroute.smap.SMapOptions
import ca.superroute.smap.SMapPadding
import ca.superroute.smap.SMapTracking
import ca.superroute.smap.SMapTrackingOptions
import ca.superroute.smap.SMapUserIcon
import ca.superroute.smap.SMapUserLocationOptions
import org.maplibre.android.geometry.LatLng

/**
 * The user's location and the camera following it (MAP-SDK-DESIGN §17): the device's positions with a dot, or a
 * simulated drive handed over as the external source with a vehicle arrow, followed by the camera with room ahead.
 * The app asks for the location permission itself; the SDK never does.
 */
class LocationActivity : Activity() {
    private lateinit var map: SMap
    private lateinit var status: TextView
    private val main = Handler(Looper.getMainLooper())
    private var drive: Runnable? = null

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        map = SMap(
            this,
            SMapOptions(
                token = BuildConfig.SMAP_TOKEN.ifEmpty { null },
                baseUrl = BuildConfig.SMAP_BASE_URL.ifEmpty { SMapOptions.DEFAULT_BASE_URL },
                apiKey = BuildConfig.SMAP_API_KEY.ifEmpty { null },
                center = LatLng(43.6532, -79.3832),
                zoom = 13.0,
                language = "en",
                renderer = if (intent?.getStringExtra("renderer") == "maplibre") ca.superroute.smap.SMapRenderer.MAPLIBRE else ca.superroute.smap.SMapRenderer.SRENDER,
            ),
        )
        map.onCreate(savedInstanceState)
        status = TextView(this).apply { setPadding(24, 12, 24, 12) }
        map.addOnLocationListener { l -> status.text = "%.5f, %.5f  ±%s m".format(l.lat, l.lng, l.accuracy?.let { "%.0f".format(it) } ?: "?") }
        map.addOnLocationErrorListener { e -> status.text = "Location: ${e.code}" }
        map.addOnTrackingChangeListener { c -> status.text = "Tracking: ${c.mode.webName} (${c.reason})" }

        val bar = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL }
        fun button(text: String, action: () -> Unit) = bar.addView(Button(this).apply { this.text = text; setOnClickListener { action() } })
        button("Device") { useDevice() }
        button("Drive") { useDrive() }
        button("Follow") { map.setTracking(SMapTracking.FOLLOW) }
        button("Off") {
            stopDrive()
            map.setTracking(SMapTracking.NONE)
            map.setUserLocation(null)
            for (id in listOf("route", "route-casing")) if (id in map.layers()) map.removeLayer(id)
        }

        val column = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        column.addView(bar, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT))
        column.addView(status)
        column.addView(FrameLayout(this).apply { addView(map) }, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f))
        // Below the status bar and above the navigation bar (Android 15 draws apps edge to edge).
        column.fitsSystemWindows = true
        setContentView(column)
    }

    /** The device's positions: a dot, the camera turned to the direction of travel. */
    private fun useDevice() {
        stopDrive()
        if (checkSelfPermission(Manifest.permission.ACCESS_FINE_LOCATION) != PackageManager.PERMISSION_GRANTED) {
            requestPermissions(arrayOf(Manifest.permission.ACCESS_FINE_LOCATION, Manifest.permission.ACCESS_COARSE_LOCATION), 1)
            return
        }
        map.locationSource = SMapLocationSource.DEVICE
        map.setUserLocation(SMapUserLocationOptions())
        map.setTracking(SMapTracking.FOLLOW_COURSE, SMapTrackingOptions(zoom = 16.0, padding = SMapPadding(top = 0f, bottom = 0f, left = 0f, right = 0f)))
    }

    override fun onRequestPermissionsResult(requestCode: Int, permissions: Array<out String>, grantResults: IntArray) {
        super.onRequestPermissionsResult(requestCode, permissions, grantResults)
        if (grantResults.any { it == PackageManager.PERMISSION_GRANTED }) useDevice()
    }

    /**
     * A drive along a road route through downtown Toronto (assets/drive-toronto.json), 12 m/s, one position a second
     * through the external source: a vehicle arrow, the camera turned to the direction of travel with room ahead.
     * The positions are on the road because the route is; the map itself matches nothing to a road (M124).
     */
    private fun useDrive() {
        stopDrive()
        map.locationSource = SMapLocationSource.EXTERNAL
        map.setUserLocation(SMapUserLocationOptions(icon = SMapUserIcon.Vehicle, accuracyCircle = false))
        map.setTracking(SMapTracking.FOLLOW_COURSE, SMapTrackingOptions(zoom = 16.5, pitch = 50.0, padding = SMapPadding(top = 240f, bottom = 0f, left = 0f, right = 0f)))
        val json = org.json.JSONObject(assets.open("drive-toronto.json").bufferedReader().use { it.readText() })
        val arr = json.getJSONArray("points")
        val route = (0 until arr.length()).map { arr.getJSONArray(it).let { p -> LatLng(p.getDouble(0), p.getDouble(1)) } }
        // The route under the mark (an app's own line layers; the mark is drawn above every one of them).
        if ("route" !in map.layers()) {
            map.addLines("route-casing", listOf(SMapLine(route)), SMapLineOptions(color = "#ffffff", width = 10f, zIndex = 1))
            map.addLines("route", listOf(SMapLine(route)), SMapLineOptions(color = "#1e40af", width = 6f, zIndex = 2))
        }
        // The part already driven in grey, its split moving with the mark (M137).
        map.setLineProgress("route", SMapLineProgressAt.Location)
        // Metres from the start to each point.
        val along = DoubleArray(route.size)
        for (i in 1 until route.size) along[i] = along[i - 1] + route[i - 1].distanceTo(route[i])
        // Turns of the route (the direction changes by more than 30 degrees at a point), metres from the start: the
        // example's own idea of "the next turn" for the arrow and the closer camera (a navigation layer has maneuvers).
        fun bearing(a: LatLng, b: LatLng) = (Math.toDegrees(Math.atan2((b.longitude - a.longitude) * Math.cos(Math.toRadians(a.latitude)), b.latitude - a.latitude)) + 360) % 360
        val turns = (1 until route.size - 1).filter { i ->
            val d = Math.abs(((bearing(route[i], route[i + 1]) - bearing(route[i - 1], route[i]) + 540) % 360) - 180)
            d > 30 && route[i - 1].distanceTo(route[i]) > 0.5
        }.map { along[it] }
        var closer = false
        val speed = 12.0
        var travelled = 0.0
        val step = object : Runnable {
            override fun run() {
                if (travelled > along.last()) travelled = 0.0
                var i = along.indexOfLast { it <= travelled }.coerceIn(0, route.size - 2)
                while (i < route.size - 2 && along[i + 1] - along[i] == 0.0) i++
                val a = route[i]
                val b = route[i + 1]
                val k = ((travelled - along[i]) / (along[i + 1] - along[i]).coerceAtLeast(1e-9)).coerceIn(0.0, 1.0)
                val lat = a.latitude + (b.latitude - a.latitude) * k
                val lng = a.longitude + (b.longitude - a.longitude) * k
                val course = Math.toDegrees(Math.atan2((b.longitude - a.longitude) * Math.cos(Math.toRadians(lat)), b.latitude - a.latitude))
                map.pushLocation(SMapLocation(lat, lng, accuracy = 5.0, speed = speed, course = (course + 360) % 360))
                // The next turn: an arrow over it, and the camera closer while it is near (M141, M138).
                val next = turns.firstOrNull { it > travelled }
                if (next != null) map.setLineArrow("route", (next - 60).coerceAtLeast(0.0), next + 30) else map.setLineArrow("route", null, null)
                val near = next != null && next - travelled < 150
                if (near != closer) {
                    closer = near
                    map.setTrackingCamera(zoom = if (near) 18.0 else 16.5, durationMillis = 800)
                }
                travelled += speed
                main.postDelayed(this, 1000)
            }
        }
        drive = step
        step.run()
    }

    private fun stopDrive() {
        drive?.let { main.removeCallbacks(it) }
        drive = null
    }

    override fun onStart() { super.onStart(); map.onStart() }
    override fun onResume() { super.onResume(); map.onResume() }
    override fun onPause() { map.onPause(); super.onPause() }
    override fun onStop() { map.onStop(); super.onStop() }
    override fun onDestroy() { stopDrive(); map.onDestroy(); super.onDestroy() }
}

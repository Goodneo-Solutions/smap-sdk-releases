package ca.superroute.smap.example

import android.app.Activity
import android.os.Bundle
import android.util.Log
import ca.superroute.smap.SMap
import ca.superroute.smap.SMapFlavor
import ca.superroute.smap.SMapOptions
import ca.superroute.smap.SMapRenderer
import ca.superroute.smap.SMapTransitStop
import ca.superroute.smap.SMapTransitOptions
import org.maplibre.android.geometry.LatLng

/**
 * Public transit on a map of downtown Toronto: `adb shell am start -n ca.superroute.smap.example/.TransitActivity`, with
 * `--ez on true` (the layer from the start), `--es style dark`, `--es lang fr`, `--es renderer maplibre`, `--es key
 * smk_…` and `--es stop <country>,<stop_id>,<lat>,<lon>` (its timetable window at once).
 */
class TransitActivity : Activity() {
    private lateinit var map: SMap

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        map = SMap(
            this,
            SMapOptions(
                token = BuildConfig.SMAP_TOKEN.ifEmpty { null },
                apiKey = (intent.getStringExtra("key") ?: BuildConfig.SMAP_API_KEY).ifEmpty { null },
                baseUrl = BuildConfig.SMAP_BASE_URL.ifEmpty { SMapOptions.DEFAULT_BASE_URL },
                nearest = BuildConfig.SMAP_BASE_URL.isEmpty(),
                style = SMapFlavor.entries.firstOrNull { it.id == intent.getStringExtra("style") } ?: SMapFlavor.LIGHT,
                language = intent.getStringExtra("lang"),
                center = LatLng(43.6453, -79.3806),
                zoom = 15.0,
                transit = SMapTransitOptions(enabled = intent.getBooleanExtra("on", false)),
                renderer = if (intent.getStringExtra("renderer") == "maplibre") SMapRenderer.MAPLIBRE else SMapRenderer.SRENDER,
                onError = { e -> Log.w(TAG, "map: ${e.message}") },
            ),
        )
        setContentView(map)
        map.onCreate(savedInstanceState)
        map.addOnTransitChangeListener { s -> Log.i(TAG, "change $s") }
        map.addOnTransitStopClickListener { c -> Log.i(TAG, "stop ${c.stop} at ${c.point}") }
        map.ready { Log.i(TAG, "ready, ${it.currentRenderer}") }
        intent.getStringExtra("stop")?.split(',')?.takeIf { it.size == 4 }?.let { (country, id, lat, lon) ->
            map.ready { it.openTransitTimetable(SMapTransitStop(country, id, lat.toDouble(), lon.toDouble(), name = id)) }
        }
    }

    override fun onStart() { super.onStart(); map.onStart() }
    override fun onResume() { super.onResume(); map.onResume() }
    override fun onPause() { map.onPause(); super.onPause() }
    override fun onStop() { map.onStop(); super.onStop() }
    override fun onDestroy() { map.onDestroy(); super.onDestroy() }

    private companion object { const val TAG = "SMapTransit" }
}

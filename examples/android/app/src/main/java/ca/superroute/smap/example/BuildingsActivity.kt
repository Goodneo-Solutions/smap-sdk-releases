package ca.superroute.smap.example

import android.app.Activity
import android.os.Bundle
import android.util.Log
import android.widget.FrameLayout
import ca.superroute.smap.SMap
import ca.superroute.smap.SMapBuildings3DOptions
import ca.superroute.smap.SMapFlavor
import ca.superroute.smap.SMapLayersButtonOptions
import ca.superroute.smap.SMapOptions
import ca.superroute.smap.SMapRenderer
import org.maplibre.android.geometry.LatLng

/**
 * 3D buildings and the layers button on a map of downtown Montréal:
 * `adb shell am start -n ca.superroute.smap.example/.BuildingsActivity`, with `--ez on false` (off at the start),
 * `--ez button false` (every layer its own button), `--ez mark true` (one building highlighted), `--es style dark`,
 * `--es lang fr`, `--es renderer maplibre` and `--es key smk_…`.
 */
class BuildingsActivity : Activity() {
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
                center = LatLng(45.5017, -73.5685),
                zoom = 15.6,
                pitch = 55.0,
                buildings3D = SMapBuildings3DOptions(enabled = intent.getBooleanExtra("on", true)),
                layersButton = if (intent.getBooleanExtra("button", true)) SMapLayersButtonOptions.DEFAULT else SMapLayersButtonOptions.OFF,
                renderer = if (intent.getStringExtra("renderer") == "maplibre") SMapRenderer.MAPLIBRE else SMapRenderer.SRENDER,
                onError = { e -> Log.w(TAG, "map: ${e.message}") },
            ),
        )
        // The map between the system bars, so its buttons are not under them.
        setContentView(FrameLayout(this).apply { fitsSystemWindows = true; addView(map) })
        map.onCreate(savedInstanceState)
        map.onBuildings3DChange { s -> Log.i(TAG, "buildings $s") }
        if (intent.getBooleanExtra("mark", false)) map.highlightBuilding(LatLng(45.5017, -73.5685))
        map.ready { Log.i(TAG, "ready, ${it.currentRenderer}") }
    }

    override fun onStart() { super.onStart(); map.onStart() }
    override fun onResume() { super.onResume(); map.onResume() }
    override fun onPause() { map.onPause(); super.onPause() }
    override fun onStop() { map.onStop(); super.onStop() }
    override fun onDestroy() { map.onDestroy(); super.onDestroy() }

    private companion object { const val TAG = "SMapBuildings" }
}

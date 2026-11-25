package com.pico.theelectricfactory.vibelab.content

import android.util.Log
import com.pico.spatial.core.ecs.resource.MeshModel
import com.pico.spatial.core.ecs.resource.MeshResource
import java.util.concurrent.ConcurrentHashMap
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/**
 * Every mesh the game builds in code, created off the main thread while the scene loads.
 *
 * `MeshResource.createWithMeshModel` does blocking I/O (the SDK says so), about half a second per
 * mesh: built on the main thread while the counter is set up, the twenty-odd effect meshes would
 * freeze it for several seconds. [prepare] builds them all on [Dispatchers.IO] first; [get] hands
 * them out. Meshes whose
 * size depended on the scene (discs, the jar's column and ring) are unit-sized here and scaled by
 * their entity's transform.
 *
 * A prepared mesh may be shared by several entities; never destroy an entity holding one (it would
 * close the mesh for the others) — they are all built once and only shown or hidden.
 */
internal object MeshBank {
    private const val TAG = "MeshBank"
    private val ready = ConcurrentHashMap<String, MeshResource>()

    /** What [prepare] builds, by name. */
    private fun specs(): Map<String, () -> MeshModel> =
        buildMap {
            put(MARKER_DISC) { DropMarker.discMesh(1f) }
            put(LAND_DISC) { DropMarker.discMesh(1f) }
            TrailFx.segmentNames.forEachIndexed { i, name -> put(name) { TrailFx.segmentMeshAt(i) } }
            put(PUFF_QUAD) { PuffFx.quadMesh() }
            put(STREAM_QUAD) { TrailFx.segmentMesh(0f, 1f) }
            put(WARM_UP_QUAD) { TrailFx.segmentMesh(0f, 1f) }
            ConfettiFx.cellNames.forEachIndexed { k, name -> put(name) { ConfettiFx.cellQuadAt(k) } }
            put(JAR_COLUMN) { TipJar.unitColumnMesh() }
            put(JAR_RING) { TipJar.unitRingMesh() }
            put(TABLE_OVERLAY) { overlayQuad() }
            put(BACKDROP) { VirtualBackdrop.sphere() }
        }

    /** Builds every mesh in [specs] off the main thread. Call once, before the counter is built. */
    suspend fun prepare() =
        withContext(Dispatchers.IO) {
            for ((name, model) in specs()) {
                if (ready.containsKey(name)) continue
                runCatching { MeshResource.createWithMeshModel(model(), null, name) }
                    .onSuccess { ready[name] = it }
                    .onFailure { Log.w(TAG, "Could not build $name off the main thread", it) }
            }
        }

    /** The prepared mesh [name], or — if [prepare] has not built it — one built now, on this thread. */
    fun get(name: String, model: () -> MeshModel): MeshResource =
        ready[name] ?: MeshResource.createWithMeshModel(model(), null, name).also {
            Log.w(TAG, "$name built on the calling thread (not prepared)")
            ready[name] = it
        }

    const val MARKER_DISC = "marker_halo"
    const val LAND_DISC = "fx_land"
    const val PUFF_QUAD = "fx_puff"
    const val STREAM_QUAD = "fx_stream"
    const val WARM_UP_QUAD = "fx_warm_up"
    const val JAR_COLUMN = "jar_glow_column"
    const val JAR_RING = "jar_glow_ring"
    const val TABLE_OVERLAY = "table_overlay"
    const val BACKDROP = "virtual_backdrop"
}

package com.pico.theelectricfactory.vibelab.content

import android.util.Log
import androidx.compose.runtime.withFrameNanos
import com.pico.spatial.core.ecs.Entity
import com.pico.spatial.core.ecs.ModelComponent
import com.pico.spatial.core.ecs.TransformComponent
import com.pico.spatial.core.ecs.resource.MeshModel
import com.pico.spatial.core.ecs.resource.ShaderGraphMaterial
import com.pico.spatial.core.math.Color3
import com.pico.spatial.core.math.Vector2
import com.pico.spatial.core.math.Vector3
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.sin
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch

private const val TAG = "DropMarker"

/**
 * The Halo shader graph, found in the loaded scene: the [CARRIER] node under [GROUP] has it as its
 * material. The group
 * itself is hidden — it only carries the material.
 *
 * The graph's inputs, set from code: [TINT] (colour), [HEAT] (0 → 1 while a held piece is in the
 * drop area), [INTENSITY] (overall gain, faded in when the marker appears) and [SPEED] (how fast the
 * two comet sparks orbit the ring). The animation itself runs on time inside the graph.
 */
internal object MarkerMaterials {
    const val GROUP = "Marker_Materials"
    const val CARRIER = "Marker_Halo"
    const val TINT = "Tint"
    const val HEAT = "Heat"
    const val INTENSITY = "Intensity"
    const val SPEED = "Speed"

    fun scan(root: Entity): ShaderGraphMaterial? {
        val group = root.findEntity(GROUP)
        if (group == null) {
            Log.e(TAG, "No $GROUP in the scene: the drop marker is not drawn")
            return null
        }
        group.enabled = false
        val material = group.findEntity(CARRIER)?.shaderGraph()
        if (material == null) {
            Log.e(TAG, "No shader graph on $CARRIER: the drop marker is not drawn")
            return null
        }
        val names = runCatching { material.getParameterNames().toSet() }.getOrDefault(emptySet())
        if (!names.containsAll(listOf(TINT, HEAT, INTENSITY))) {
            Log.e(TAG, "$CARRIER's material lacks $TINT/$HEAT/$INTENSITY (has $names): the drop marker is not drawn")
            return null
        }
        return material
    }

    /** This entity's, or its first descendant's, shader graph material. */
    private fun Entity.shaderGraph(): ShaderGraphMaterial? {
        components[ModelComponent::class.java]?.materials?.let { materials ->
            for (i in 0 until materials.size) (materials[i] as? ShaderGraphMaterial)?.let { return it }
        }
        for (child in getChildren()) child.shaderGraph()?.let { return it }
        return null
    }
}

/**
 * Where the next layer goes: a Halo — a crisp ring of light with two comet sparks orbiting it — lying
 * at the next layer's height while the 1st order is unfinished. Its colour climbs [COLOR_RAMP] as the
 * sandwich grows (the bottom bread in honey, the top bread in mint). It fades and pops in when it
 * appears, glides up to each new height, and while a held piece is inside the drop area it grows a
 * touch ([HOT_SCALE]) and glows brighter (the graph's `Heat`).
 *
 * The ring's size is only its look: the drop area is separate ([CounterSceneDrop]).
 *
 * @param radius the marker's nominal radius (about the width of a slice), meters.
 * @param material the Halo shader graph ([MarkerMaterials.scan]); null draws nothing.
 */
internal class DropMarker(
    root: Entity,
    radius: Float,
    private val material: ShaderGraphMaterial?,
) {
    private val node = Entity().apply {
        ensureTransform()
        enabled = false
        root.addChild(this)
    }

    private var hot = false
    private var heat = 0f
    private var visible = false
    private var appear = 0f
    private var target = Vector3.ZERO
    private var shown = Vector3.ZERO
    /** Where the colour should be on [COLOR_RAMP] (0 → 1), and where it is (eased toward it). */
    private var progress = 0f
    private var shownProgress = 0f

    init {
        if (material != null) {
            Entity().apply {
                // A unit disc (prepared off the main thread), scaled to size here.
                components.set(ModelComponent(MeshBank.get(MeshBank.MARKER_DISC) { discMesh(1f) }, material))
                ensureTransform()
                // Flat on the spot, a hair above the layer below so it never fights it.
                transform?.position = Vector3(0f, DISC_LIFT_M, 0f)
                transform?.scaleVector = Vector3(radius * DISC_SCALE)
                node.addChild(this)
            }
            material.setParameterAsync(MarkerMaterials.TINT, colorAt(0f))
            // Dark until it first shows ([run] writes it then): the shader warm-up draws it unseen.
            material.setParameterAsync(MarkerMaterials.INTENSITY, 0f)
            // An older scene's graph may lack the input: it then spins at its built-in speed.
            val m: ShaderGraphMaterial = material
            runCatching { m.setParameterAsync(MarkerMaterials.SPEED, SPIN_SPEED) }
                .onFailure { Log.w(TAG, "The Halo graph has no ${MarkerMaterials.SPEED} input: spinning at its own speed") }
        }
    }

    /**
     * @param progress how far up the sandwich the next layer is: 0 for the bottom bread, 1 for the
     *   top bread. Picks the colour.
     */
    fun show(visible: Boolean, position: Vector3, progress: Float) {
        val fresh = visible && !this.visible
        if (fresh) {
            // Appears where it is wanted (no glide from where it was last), from nothing, in its colour.
            shown = position
            appear = 0f
            shownProgress = progress
        }
        this.visible = visible
        this.progress = progress.coerceIn(0f, 1f)
        target = position
        node.enabled = visible && material != null
        if (!visible) node.transform?.position = position
    }

    fun setHot(hot: Boolean) {
        this.hot = hot
    }

    private suspend fun run() {
        val m = material ?: return
        var last = 0L
        var scale = 1f
        var lastHeat = -1f
        var lastAppear = -1f
        var lastTint = -1f
        while (true) {
            withFrameNanos { now ->
                val dt = if (last == 0L) 0f else ((now - last) / 1e9f).coerceAtMost(0.1f)
                last = now
                if (!visible) return@withFrameNanos
                heat += ((if (hot) 1f else 0f) - heat) * (dt * 12f).coerceAtMost(1f)
                appear += (1f - appear) * (dt * APPEAR_RATE).coerceAtMost(1f)
                shownProgress += (progress - shownProgress) * (dt * COLOR_RATE).coerceAtMost(1f)
                val goal = if (hot) HOT_SCALE else 1f
                scale += (goal - scale) * (dt * 14f).coerceAtMost(1f)
                // Glides to a new height as the stack grows, rather than jumping.
                shown = shown + (target - shown) * (dt * GLIDE_RATE).coerceAtMost(1f)
                node.transform?.apply {
                    position = shown
                    // Pops in from a little smaller as it fades in.
                    scaleVector = Vector3(scale * (0.82f + 0.18f * appear))
                }
                // The graph animates itself; only the eased inputs are written, and only when they move.
                if (abs(heat - lastHeat) > PARAM_EPSILON) {
                    m.setParameterAsync(MarkerMaterials.HEAT, heat)
                    lastHeat = heat
                }
                if (abs(appear - lastAppear) > PARAM_EPSILON) {
                    m.setParameterAsync(MarkerMaterials.INTENSITY, appear)
                    lastAppear = appear
                }
                if (abs(shownProgress - lastTint) > PARAM_EPSILON) {
                    m.setParameterAsync(MarkerMaterials.TINT, colorAt(shownProgress))
                    lastTint = shownProgress
                }
            }
        }
    }

    /** Starts the marker's per-frame animation in [scope]. */
    fun start(scope: CoroutineScope): Job = scope.launch { run() }

    companion object {
        /** In the drop area the marker grows a touch (and the graph glows brighter with `Heat`). */
        private const val HOT_SCALE = 1.4f
        /** How fast it fades in on appearing (per second, exponential). */
        private const val APPEAR_RATE = 7f
        /** How fast it glides to a new height (per second, exponential). */
        private const val GLIDE_RATE = 16f
        /** How fast its colour follows the height (per second, exponential): a little slower than the glide. */
        private const val COLOR_RATE = 6f
        /** Shader inputs are written only when they change by more than this. */
        private const val PARAM_EPSILON = 0.004f

        /** The disc, as a share of the marker's nominal radius; the ring sits at 0.8 of the disc. */
        private const val DISC_SCALE = 0.7f
        /** How fast the comet sparks orbit the ring (pattern turns per second; the sign is the direction). */
        private const val SPIN_SPEED = 0.95f
        private const val DISC_LIFT_M = 0.002f
        private const val SEGMENTS = 96
        private const val DISC_RINGS = 8

        /** The colours the Halo climbs through, bottom bread to top bread: honey, tomato, berry, lilac, sky, mint. */
        private val COLOR_RAMP = listOf(
            floatArrayOf(1f, 0.72f, 0.25f),
            floatArrayOf(1f, 0.42f, 0.28f),
            floatArrayOf(1f, 0.38f, 0.62f),
            floatArrayOf(0.72f, 0.52f, 1f),
            floatArrayOf(0.35f, 0.72f, 1f),
            floatArrayOf(0.35f, 1f, 0.7f),
        )

        /** The colour at [t] (0 → 1) along [COLOR_RAMP], blended between neighbouring stops. */
        fun colorAt(t: Float): Color3 {
            val x = t.coerceIn(0f, 1f) * (COLOR_RAMP.size - 1)
            val i = x.toInt().coerceAtMost(COLOR_RAMP.size - 2)
            val f = x - i
            val a = COLOR_RAMP[i]
            val b = COLOR_RAMP[i + 1]
            return Color3(a[0] + (b[0] - a[0]) * f, a[1] + (b[1] - a[1]) * f, a[2] + (b[2] - a[2]) * f)
        }

        /**
         * A flat disc of radius [r] in the XZ plane, facing up. uv0 = (angle / 2π, radius / [r]):
         * polar, which is what the Halo graph reads.
         */
        fun discMesh(r: Float): MeshModel {
            val positions = ArrayList<Vector3>()
            val normals = ArrayList<Vector3>()
            val uv0 = ArrayList<Vector2>()
            for (j in 0..DISC_RINGS) {
                val rr = r * j / DISC_RINGS
                for (i in 0..SEGMENTS) {
                    val a = 2f * PI.toFloat() * i / SEGMENTS
                    positions += Vector3(rr * cos(a), 0f, rr * sin(a))
                    normals += Vector3(0f, 1f, 0f)
                    uv0 += Vector2(i.toFloat() / SEGMENTS, j.toFloat() / DISC_RINGS)
                }
            }
            val indices = ArrayList<Int>(DISC_RINGS * SEGMENTS * 6)
            val stride = SEGMENTS + 1
            for (j in 0 until DISC_RINGS) for (i in 0 until SEGMENTS) {
                val a = j * stride + i
                val c = a + stride
                indices += listOf(a, c, a + 1, a + 1, c, c + 1)
            }
            return MeshModel(positions, indices, normals, null, uv0, null)
        }
    }
}

private val Entity.transform: TransformComponent?
    get() = components[TransformComponent::class.java]

private fun Entity.ensureTransform() {
    if (components[TransformComponent::class.java] == null) components.set(TransformComponent())
}

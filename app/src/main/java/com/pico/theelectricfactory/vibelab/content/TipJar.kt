package com.pico.theelectricfactory.vibelab.content

import android.util.Log
import androidx.compose.runtime.withFrameNanos
import com.pico.spatial.core.ecs.Entity
import com.pico.spatial.core.ecs.ModelComponent
import com.pico.spatial.core.ecs.TransformComponent
import com.pico.spatial.core.ecs.resource.BlendingMode
import com.pico.spatial.core.ecs.resource.MeshModel
import com.pico.spatial.core.ecs.resource.MeshResource
import com.pico.spatial.core.ecs.resource.ShaderGraphMaterial
import com.pico.spatial.core.ecs.resource.UnlitMaterial
import com.pico.spatial.core.math.Color4
import com.pico.spatial.core.math.Quat
import com.pico.spatial.core.math.Vector2
import com.pico.spatial.core.math.Vector3
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.exp
import kotlin.math.sin
import kotlin.math.sqrt
import kotlin.random.Random
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch

private const val TAG = "TipJar"

/**
 * The tip jar's Glow shader graph, found in the loaded scene like the marker's ([MarkerMaterials]):
 * the [CARRIER] node under the hidden [GROUP] carries it.
 *
 * Inputs set from code: [TINT], [INTENSITY] (the burst's envelope) and [PROGRESS] (0 → 1 over the
 * burst: where the sweep is). Sparkles run on time inside the graph.
 */
internal object JarMaterials {
    const val GROUP = "Jar_Materials"
    const val CARRIER = "Jar_Glow"
    const val TINT = "Tint"
    const val INTENSITY = "Intensity"
    const val PROGRESS = "Progress"

    fun scan(root: Entity): ShaderGraphMaterial? {
        val group = root.findEntity(GROUP)
        if (group == null) {
            Log.w(TAG, "No $GROUP in the scene: the tip jar bounces without its glow")
            return null
        }
        group.enabled = false
        val material = group.findEntity(CARRIER)?.shaderGraph()
        val names = material?.let { m -> runCatching { m.getParameterNames().toSet() }.getOrDefault(emptySet()) }.orEmpty()
        if (material == null || !names.containsAll(listOf(INTENSITY, PROGRESS))) {
            Log.w(TAG, "No usable shader graph on $CARRIER (inputs $names): the tip jar bounces without its glow")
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
 * The coin jar by the till (`Coin_Jar`), celebrating a fast serve: it crouches, hops with a little
 * twist, lands with a squash and wobbles to rest; a handful of coins fountain out of its mouth and
 * drop back in; and a golden Glow ([JarMaterials]) sweeps up a light column around it while a ring
 * of the same light spreads across the counter beneath it.
 *
 * The jar is re-parented to the scene root (like the sauce bottles) so it moves in root space; its
 * origin is the middle of its base, so squash and rock pivot there. Everything here is built once
 * and only shown or hidden — never destroyed, as destroying an entity closes the resources it shares.
 */
internal class TipJar private constructor(
    private val jar: Entity,
    private val material: ShaderGraphMaterial?,
    private val home: Vector3,
    private val homeRotation: Quat,
    private val homeScale: Vector3,
    /** Which of the jar's local axes (0 = X, 1 = Y, 2 = Z) points up in the room. */
    private val upAxis: Int,
    private val glow: List<Entity>,
    private val coins: List<Entity>,
    /** The jar's mouth, in root space: where the coins come out and drop back in. */
    private val mouth: Vector3,
) {
    private var job: Job? = null
    private val random = Random(System.nanoTime())

    /** Sets the jar off (again, from the start, if it is already going). */
    /** The jar's mouth, in root space: where its sound comes from. */
    val position: Vector3 get() = mouth

    fun celebrate(scope: CoroutineScope) {
        job?.cancel()
        // From rest, now: the cancelled run's own clean-up comes later, and is skipped (below).
        rest()
        job = scope.launch {
            val me = coroutineContext[Job]
            try {
                run()
            } finally {
                if (job === me) rest()
            }
        }
    }

    /** Whether the glow is on: `enabled` is only written when it changes. */
    private var glowOn = false
    /** What the glow's shader was last given: only changes are written. */
    private var shownIntensity = 0f
    private var shownProgress = -1f

    private fun showGlow(on: Boolean) {
        if (on == glowOn) return
        glow.forEach { it.enabled = on }
        glowOn = on
    }

    private class CoinFlight(
        val entity: Entity,
        val delay: Float,
        val duration: Float,
        val outward: Vector3,
        val height: Float,
        val spinAxis: Vector3,
        val spinRate: Float,
    ) {
        /** Whether it is on: `enabled` is only written when it changes. */
        var on = false
    }

    private suspend fun run() {
        val flights = coins.mapIndexed { i, coin ->
            val a = 2f * PI.toFloat() * (i + random.nextFloat() * 0.6f) / coins.size
            val reach = COIN_REACH_M * (0.6f + 0.4f * random.nextFloat())
            CoinFlight(
                entity = coin,
                delay = COIN_START_SEC + i * COIN_STAGGER_SEC,
                duration = COIN_FLIGHT_SEC * (0.85f + 0.3f * random.nextFloat()),
                outward = Vector3(cos(a) * reach, 0f, sin(a) * reach),
                height = COIN_HEIGHT_M * (0.7f + 0.5f * random.nextFloat()),
                spinAxis = Vector3(random.nextFloat() - 0.5f, random.nextFloat() - 0.5f, random.nextFloat() - 0.5f).unit(),
                spinRate = 10f + 8f * random.nextFloat(),
            )
        }
        showGlow(material != null)
        var start = 0L
        var t = 0f
        while (t < DURATION_SEC) {
            withFrameNanos { now ->
                if (start == 0L) start = now
                t = (now - start) / 1e9f
                pose(t)
                light(t)
                flights.forEach { fly(it, t) }
            }
        }
    }

    /** The jar's hop: crouch, jump with a twist, land with a squash, wobble to rest. */
    private fun pose(t: Float) {
        var lift = 0f
        var stretch = 1f
        var twist = 0f
        var rock = 0f
        when {
            t < CROUCH_END -> {
                val k = easeOut(t / CROUCH_END)
                stretch = 1f - CROUCH * k
            }
            t < HOP_END -> {
                val k = (t - CROUCH_END) / (HOP_END - CROUCH_END)
                lift = JUMP_M * 4f * k * (1f - k)
                // Stretched while it moves fast (take-off and fall), round at the top.
                stretch = 1f + STRETCH * abs(2f * k - 1f)
                twist = TWIST_RAD * sin(PI.toFloat() * k)
            }
            t < LAND_END -> {
                val k = (t - HOP_END) / (LAND_END - HOP_END)
                stretch = 1f - LAND_SQUASH * sin(PI.toFloat() * k)
            }
            else -> {
                val k = t - LAND_END
                val damp = exp(-WOBBLE_DAMP * k)
                stretch = 1f + WOBBLE * damp * sin(2f * PI.toFloat() * WOBBLE_HZ * k)
                rock = ROCK_RAD * damp * sin(2f * PI.toFloat() * ROCK_HZ * k)
            }
        }
        // Keeps its volume: as tall as it stretches, as thin.
        val side = 1f / sqrt(stretch)
        val scale = when (upAxis) {
            0 -> Vector3(homeScale.x * stretch, homeScale.y * side, homeScale.z * side)
            1 -> Vector3(homeScale.x * side, homeScale.y * stretch, homeScale.z * side)
            else -> Vector3(homeScale.x * side, homeScale.y * side, homeScale.z * stretch)
        }
        jar.transform?.apply {
            position = home + Vector3(0f, lift, 0f)
            quaternion = Quat(UP, twist) * Quat(ROCK_AXIS, rock) * homeRotation
            scaleVector = scale
        }
    }

    /** The Glow: fades in fast, sweeps up through the burst, fades out. */
    private fun light(t: Float) {
        val m = material ?: return
        val intensity = smooth(0f, GLOW_IN_SEC, t) * (1f - smooth(GLOW_OUT_FROM_SEC, GLOW_OUT_TO_SEC, t))
        val progress = easeOut(((t - GLOW_SWEEP_FROM_SEC) / GLOW_SWEEP_SEC).coerceIn(0f, 1f))
        val gain = intensity * GLOW_GAIN
        if (abs(gain - shownIntensity) > SHADER_PARAM_EPSILON) {
            m.setParameterAsync(JarMaterials.INTENSITY, gain)
            shownIntensity = gain
        }
        if (abs(progress - shownProgress) > SHADER_PARAM_EPSILON || (progress == 1f && shownProgress != 1f)) {
            m.setParameterAsync(JarMaterials.PROGRESS, progress)
            shownProgress = progress
        }
        showGlow(intensity > 0.002f || t < GLOW_IN_SEC)
    }

    /** A coin's fountain: out of the mouth, up and out, and back down into the jar, spinning. */
    private fun fly(c: CoinFlight, t: Float) {
        val s = (t - c.delay) / c.duration
        if (s <= 0f || s >= 1f) {
            if (c.on) {
                c.entity.enabled = false
                c.on = false
            }
            return
        }
        if (!c.on) {
            c.entity.enabled = true
            c.on = true
        }
        val up = c.height * 4f * s * (1f - s)
        val out = sin(PI.toFloat() * s)
        // Pops in at the mouth, shrinks back into the jar.
        val size = smooth(0f, 0.12f, s) * (1f - smooth(0.86f, 1f, s))
        c.entity.transform?.apply {
            position = mouth + c.outward * out + Vector3(0f, up, 0f)
            quaternion = Quat(c.spinAxis, c.spinRate * (t - c.delay))
            scaleVector = Vector3(size.coerceAtLeast(0.01f))
        }
    }

    private fun rest() {
        jar.transform?.apply {
            position = home
            quaternion = homeRotation
            scaleVector = homeScale
        }
        showGlow(false)
        coins.forEach { it.enabled = false }
        material?.setParameterAsync(JarMaterials.INTENSITY, 0f)
        shownIntensity = 0f
        shownProgress = -1f
    }

    companion object {
        const val JAR = "Coin_Jar"

        /** The whole celebration. */
        private const val DURATION_SEC = 1.9f

        // The hop (seconds from the start, and how much).
        private const val CROUCH_END = 0.11f
        private const val CROUCH = 0.16f
        private const val HOP_END = 0.44f
        private const val JUMP_M = 0.04f
        private const val STRETCH = 0.14f
        private const val TWIST_RAD = 0.45f
        private const val LAND_END = 0.58f
        private const val LAND_SQUASH = 0.2f
        private const val WOBBLE = 0.07f
        private const val WOBBLE_HZ = 3.4f
        private const val WOBBLE_DAMP = 4.5f
        private const val ROCK_RAD = 0.09f
        private const val ROCK_HZ = 2.6f

        // The coins.
        private const val COIN_COUNT = 7
        private const val COIN_RADIUS_M = 0.012f
        private const val COIN_THICKNESS_M = 0.0028f
        private const val COIN_START_SEC = 0.14f
        private const val COIN_STAGGER_SEC = 0.045f
        private const val COIN_FLIGHT_SEC = 0.85f
        private const val COIN_HEIGHT_M = 0.17f
        private const val COIN_REACH_M = 0.075f

        // The Glow.
        private const val GLOW_IN_SEC = 0.08f
        private const val GLOW_OUT_FROM_SEC = 0.9f
        private const val GLOW_OUT_TO_SEC = 1.6f
        private const val GLOW_SWEEP_FROM_SEC = 0.06f
        private const val GLOW_SWEEP_SEC = 1.0f
        private const val GLOW_GAIN = 1.3f
        /** The light column: hugging the glass (a hair outside it), and taller than the jar. */
        private const val COLUMN_WIDEN = 1.06f
        private const val COLUMN_HEIGHTEN = 1.4f
        /**
         * The ring on the counter: it starts at the jar's wall ([RING_FROM] jar radii) and spreads
         * out to [RING_REACH] jar radii.
         */
        private const val RING_FROM = 1.0f
        private const val RING_REACH = 1.6f
        private const val SEGMENTS = 64
        private const val RINGS = 10

        private val UP = Vector3(0f, 1f, 0f)
        private val ROCK_AXIS = Vector3(1f, 0f, 0.35f).unit()

        /** Gold for the coins (linear), two tones. */
        private val GOLD = Color4(1f, 0.6f, 0.06f, 1f)
        private val GOLD_DEEP = Color4(0.8f, 0.36f, 0.02f, 1f)

        /** Finds the jar and builds the glow and coins; null (and a log) without a `Coin_Jar`. */
        fun create(root: Entity, material: ShaderGraphMaterial?): TipJar? {
            val jar = root.findEntity(JAR)
            if (jar == null) {
                Log.w(TAG, "No $JAR in the scene: no tip jar")
                return null
            }
            // Re-parented to the root, keeping its place and size, so it moves in root space.
            val home = jar.convertPositionTo(Vector3.ZERO, root)
            val rotation = jar.convertRotationTo(Quat.identity(), root)
            val size = jar.getVisualBounds(root).size
            val scale0 = jar.transform?.scaleVector ?: Vector3(1f)
            jar.setParent(root)
            jar.transform?.apply {
                position = home
                quaternion = rotation
                scaleVector = scale0
            }
            val now = jar.getVisualBounds(root).size.y
            val homeScale = if (now > 1e-5f) scale0 * (size.y / now) else scale0
            jar.transform?.scaleVector = homeScale

            val bounds = jar.getVisualBounds(root)
            val base = Vector3(bounds.center.x, bounds.min.y, bounds.center.z)
            val upAxis = (0..2).maxBy { i ->
                val axis = when (i) { 0 -> Vector3(1f, 0f, 0f); 1 -> Vector3(0f, 1f, 0f); else -> Vector3(0f, 0f, 1f) }
                abs(rotation.rotateVector(axis).y)
            }
            // Measured in the jar's own frame: root-space bounds are a box around the turned jar,
            // which a yaw inflates (by ~1.24× at its 16°). Its parent is the root, so local size ×
            // its scale is the size in root space.
            val local = jar.getVisualBounds(jar).size
            val sizes = listOf(local.x * homeScale.x, local.y * homeScale.y, local.z * homeScale.z).map { abs(it) }
            val height = sizes[upAxis]
            val radius = sizes.filterIndexed { i, _ -> i != upAxis }.max() / 2f

            val glow = mutableListOf<Entity>()
            if (material != null) {
                material.setParameterAsync(JarMaterials.INTENSITY, 0f)
                // Unit meshes (prepared off the main thread), sized by their entity's scale.
                glow += node(root, base + Vector3(0f, 0.001f, 0f), MeshBank.get(MeshBank.JAR_COLUMN) { unitColumnMesh() }, material).also {
                    it.transform?.scaleVector = Vector3(radius * COLUMN_WIDEN, height * COLUMN_HEIGHTEN, radius * COLUMN_WIDEN)
                }
                glow += node(root, base + Vector3(0f, 0.002f, 0f), MeshBank.get(MeshBank.JAR_RING) { unitRingMesh() }, material).also {
                    it.transform?.scaleVector = Vector3(radius)
                }
            }
            val coinMesh = MeshResource.createCylinder(COIN_THICKNESS_M, COIN_RADIUS_M)
            val gold = UnlitMaterial.create(BlendingMode.OPAQUE).apply { setBaseColor(GOLD) }
            val goldDeep = UnlitMaterial.create(BlendingMode.OPAQUE).apply { setBaseColor(GOLD_DEEP) }
            val coins = (0 until COIN_COUNT).map { i -> node(root, base, coinMesh, if (i % 3 == 2) goldDeep else gold) }
            return TipJar(jar, material, home, rotation, homeScale, upAxis, glow, coins, base + Vector3(0f, height * 0.85f, 0f))
        }

        /** The column at radius 1 and height 1, and the ring for a jar of radius 1 ([MeshBank]). */
        internal fun unitColumnMesh() = columnMesh(1f, 1f)
        internal fun unitRingMesh() = ringMesh(RING_FROM, RING_REACH)

        private fun node(root: Entity, at: Vector3, mesh: MeshResource, material: com.pico.spatial.core.ecs.resource.Material): Entity =
            Entity().apply {
                components.set(TransformComponent())
                components.set(ModelComponent(mesh, material))
                transform?.position = at
                enabled = false
                root.addChild(this)
            }

        /**
         * An open upright cylinder of radius [r] and height [h], its base at the origin, with
         * uv0 = (angle / 2π, height / [h]) — what the Glow graph reads (its sweep climbs v).
         */
        private fun columnMesh(r: Float, h: Float): MeshModel {
            val positions = ArrayList<Vector3>()
            val normals = ArrayList<Vector3>()
            val uv0 = ArrayList<Vector2>()
            for (j in 0..RINGS) {
                val y = h * j / RINGS
                for (i in 0..SEGMENTS) {
                    val a = 2f * PI.toFloat() * i / SEGMENTS
                    positions += Vector3(r * cos(a), y, r * sin(a))
                    normals += Vector3(cos(a), 0f, sin(a))
                    uv0 += Vector2(i.toFloat() / SEGMENTS, j.toFloat() / RINGS)
                }
            }
            val indices = ArrayList<Int>(RINGS * SEGMENTS * 6)
            val stride = SEGMENTS + 1
            for (j in 0 until RINGS) for (i in 0 until SEGMENTS) {
                val a = j * stride + i
                val c = a + stride
                indices += listOf(a, c, a + 1, a + 1, c, c + 1)
            }
            return MeshModel(positions, indices, normals, null, uv0, null)
        }

        /**
         * A flat ring in the XZ plane, facing up, from radius [inner] to [outer], with
         * uv0 = (angle / 2π, (r − [inner]) / ([outer] − [inner])): the Glow's sweep starts at the
         * jar's wall and runs outward.
         */
        private fun ringMesh(inner: Float, outer: Float): MeshModel {
            val positions = ArrayList<Vector3>()
            val normals = ArrayList<Vector3>()
            val uv0 = ArrayList<Vector2>()
            for (j in 0..RINGS) {
                val rr = inner + (outer - inner) * j / RINGS
                for (i in 0..SEGMENTS) {
                    val a = 2f * PI.toFloat() * i / SEGMENTS
                    positions += Vector3(rr * cos(a), 0f, rr * sin(a))
                    normals += Vector3(0f, 1f, 0f)
                    uv0 += Vector2(i.toFloat() / SEGMENTS, j.toFloat() / RINGS)
                }
            }
            val indices = ArrayList<Int>(RINGS * SEGMENTS * 6)
            val stride = SEGMENTS + 1
            for (j in 0 until RINGS) for (i in 0 until SEGMENTS) {
                val a = j * stride + i
                val c = a + stride
                indices += listOf(a, c, a + 1, a + 1, c, c + 1)
            }
            return MeshModel(positions, indices, normals, null, uv0, null)
        }

        private fun easeOut(t: Float) = 1f - (1f - t) * (1f - t) * (1f - t)

        private fun smooth(a: Float, b: Float, x: Float): Float {
            val k = ((x - a) / (b - a)).coerceIn(0f, 1f)
            return k * k * (3f - 2f * k)
        }

        private fun Vector3.unit(): Vector3 {
            val l = sqrt(x * x + y * y + z * z)
            return if (l < 1e-6f) Vector3(0f, 1f, 0f) else Vector3(x / l, y / l, z / l)
        }
    }
}

private val Entity.transform: TransformComponent?
    get() = components[TransformComponent::class.java]

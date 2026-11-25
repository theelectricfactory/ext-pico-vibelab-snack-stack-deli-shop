package com.pico.theelectricfactory.vibelab.content

import android.util.Log
import androidx.compose.runtime.withFrameNanos
import com.pico.spatial.core.ecs.Entity
import com.pico.spatial.core.ecs.ModelComponent
import com.pico.spatial.core.ecs.TransformComponent
import com.pico.spatial.core.ecs.resource.AssetBundle
import com.pico.spatial.core.ecs.resource.MeshModel
import com.pico.spatial.core.ecs.resource.ShaderGraphMaterial
import com.pico.spatial.core.math.Color3
import com.pico.spatial.core.math.Quat
import com.pico.spatial.core.math.Vector2
import com.pico.spatial.core.math.Vector3
import com.pico.theelectricfactory.vibelab.game.Ingredient
import kotlin.math.abs
import kotlin.math.sqrt
import kotlin.random.Random
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch

private const val TAG = "Fx"

/** Shader inputs are written only when they change by more than this (each write crosses into the engine). */
internal const val SHADER_PARAM_EPSILON = 0.004f

/**
 * Draws every shader graph once before play, so their GPU pipelines are built then and not the
 * first time an effect shows mid-shift (PICO's guidance: hundreds of ms per graph on first use, again
 * after a ROM update — a hitch in the middle of play).
 *
 * Each material goes on a speck ([SIZE_M] across) in front of the player for [FRAMES] frames, one
 * material after the other, then the specks are switched off — never destroyed (destroying closes
 * the materials they share). The effects and markers rest at intensity 0, and a speck is a few
 * pixels at most: nothing shows.
 */
internal object ShaderWarmUp {
    private const val FRAMES = 3
    private const val SIZE_M = 0.003f

    /** Draws [materials] at [at] in [parent]'s space. Call once the frame loop is running. */
    suspend fun run(parent: Entity, at: Vector3, materials: List<Pair<String, ShaderGraphMaterial>>) {
        val unique = materials.distinctBy { System.identityHashCode(it.second) }
        if (unique.isEmpty()) return
        val mesh = MeshBank.get(MeshBank.WARM_UP_QUAD) { TrailFx.segmentMesh(0f, 1f) }
        val specks = unique.map { (_, material) ->
            Entity().apply {
                components.set(TransformComponent())
                components.set(ModelComponent(mesh, material))
                components[TransformComponent::class.java]?.apply {
                    position = at
                    scaleVector = Vector3(SIZE_M)
                }
                enabled = false
                parent.addChild(this)
            }
        }
        try {
            specks.forEach { speck ->
                speck.enabled = true
                repeat(FRAMES + 1) { withFrameNanos {} }
                speck.enabled = false
            }
        } finally {
            specks.forEach { it.enabled = false }
        }
    }
}

/**
 * The effects' shader graphs. Each lives on a carrier plane under the hidden [GROUP] of the Editor
 * scene (`Fx_Materials/<Name>`); its name is `<Effect>_<Look>`, e.g. `Land_Toon` (Toon: hard-edged
 * shapes; Glow: soft light).
 *
 * A [ShaderGraphMaterial] cannot be copied, and every play of an effect sets its own inputs, so each
 * graph is loaded a few times (its count in [CARRIERS]) from the bundle ([load], while it is open) — independent instances,
 * so a few of the same effect can run at once. Inputs every effect graph has: [TINT], [INTENSITY]
 * (its envelope), [PROGRESS] (0 → 1 over the effect) and [SEED] (varies the pattern per play).
 */
internal object FxMaterials {
    const val GROUP = "Fx_Materials"
    const val TINT = "Tint"
    const val INTENSITY = "Intensity"
    const val PROGRESS = "Progress"
    const val SEED = "Seed"

    /**
     * Every carrier under [GROUP], with how many instances of it are loaded: how many plays of that
     * effect can overlap (each instance costs a load, so only as many as are used).
     */
    val CARRIERS = mapOf(
        LandingBurst.TOON to 3, LandingBurst.GLOW to 2, TrailFx.CARRIER to TrailFx.RIBBONS,
        PuffFx.CARRIER to 2, StreamFx.CARRIER to 1,
        ConfettiFx.CARRIER to 1,
        TABLE_OVERLAY_CARRIER to 1,
    )

    /**
     * The instances of every graph in [CARRIERS], read from [bundle] (open). A graph that does not
     * load is left out; [FxBank] then falls back to its carrier's own material.
     */
    fun load(bundle: AssetBundle, scene: String): Map<String, List<ShaderGraphMaterial>> =
        CARRIERS.mapValues { (name, count) ->
            val path = "$scene/Root/$GROUP/$name/DefaultMaterial"
            (0 until count).mapNotNull { _ ->
                runCatching { ShaderGraphMaterial.loadFromAssetBundle(bundle, path) }
                    .onFailure { Log.w(TAG, "Could not load $path from the bundle", it) }
                    .getOrNull()
            }
        }
}

/** The effects' materials, ready to use: the loaded instances, or the scene carrier's own one. */
internal class FxBank(root: Entity, loaded: Map<String, List<ShaderGraphMaterial>>) {
    private val pools: Map<String, List<ShaderGraphMaterial>>

    init {
        val group = root.findEntity(FxMaterials.GROUP)
        group?.enabled = false
        if (group == null) Log.w(TAG, "No ${FxMaterials.GROUP} in the scene")
        pools = FxMaterials.CARRIERS.keys.associateWith { name ->
            val usable = loaded[name].orEmpty().filter { it.hasInputs() }
            usable.ifEmpty {
                // One instance only: plays of this effect then share it (the latest wins).
                listOfNotNull(group?.findEntity(name)?.shaderGraph()?.takeIf { it.hasInputs() })
            }
        }
    }

    fun materials(carrier: String): List<ShaderGraphMaterial> = pools[carrier].orEmpty()

    private fun ShaderGraphMaterial.hasInputs(): Boolean {
        val names = runCatching { getParameterNames().toSet() }.getOrDefault(emptySet())
        return names.containsAll(listOf(FxMaterials.TINT, FxMaterials.INTENSITY, FxMaterials.PROGRESS, FxMaterials.SEED))
    }

    private fun Entity.shaderGraph(): ShaderGraphMaterial? {
        components[ModelComponent::class.java]?.materials?.let { materials ->
            for (i in 0 until materials.size) (materials[i] as? ShaderGraphMaterial)?.let { return it }
        }
        for (child in getChildren()) child.shaderGraph()?.let { return it }
        return null
    }
}

/**
 * A layer lands on the sandwich (and, smaller, a piece is picked up): a cartoon wave runs out from
 * under it — a chunky hard-edged ring in the marker's colour with a lighter rim and a white
 * highlight, diamond sparks and dots shooting out ahead of it (`Land_Toon`). Its soft-light twin,
 * [GLOW] (`Land_Glow`), is the lost order's implosion and the served sandwich's arrival.
 *
 * One flat disc per material instance, all built once and only shown or hidden — never destroyed
 * (destroying closes resources they share). A play takes the instance that has rested longest.
 *
 * @param radius how far the wave reaches, meters.
 */
internal class LandingBurst(root: Entity, private val radius: Float, bank: FxBank, carrier: String = TOON) {
    private class Slot(val entity: Entity, val material: ShaderGraphMaterial) {
        var job: Job? = null
        var startedAt = 0L
    }

    private val slots: List<Slot>

    init {
        // A unit disc (prepared off the main thread), scaled to [radius] by the entity.
        val mesh = MeshBank.get(MeshBank.LAND_DISC) { DropMarker.discMesh(1f) }
        slots = bank.materials(carrier).map { material ->
            material.setParameterAsync(FxMaterials.INTENSITY, 0f)
            val entity = Entity().apply {
                components.set(TransformComponent())
                components.set(ModelComponent(mesh, material))
                enabled = false
                root.addChild(this)
            }
            Slot(entity, material)
        }
    }

    /**
     * Plays it at [at] (root space), in [tint], [size] × its radius. It lies flat unless [facing]
     * turns it (its disc's normal is +Y). [reverse] runs it backwards: it implodes.
     */
    fun play(scope: CoroutineScope, at: Vector3, tint: Color3, size: Float = 1f, facing: Quat? = null, reverse: Boolean = false) {
        val slot = slots.minByOrNull { if (it.job?.isActive == true) it.startedAt else Long.MIN_VALUE } ?: return
        slot.job?.cancel()
        slot.startedAt = System.nanoTime()
        val m = slot.material
        m.setParameterAsync(FxMaterials.TINT, tint)
        m.setParameterAsync(FxMaterials.SEED, Random.nextFloat())
        m.setParameterAsync(FxMaterials.PROGRESS, 0f)
        m.setParameterAsync(FxMaterials.INTENSITY, 0f)
        slot.entity.components[TransformComponent::class.java]?.apply {
            position = at + Vector3(0f, LIFT_M, 0f)
            val spin = Quat(Vector3(0f, 1f, 0f), Random.nextFloat() * 6.2831855f)
            quaternion = if (facing != null) facing * spin else spin
            scaleVector = Vector3(size * radius)
        }
        slot.entity.enabled = true
        slot.job = scope.launch {
            val me = coroutineContext[Job]
            try {
                var start = 0L
                var t = 0f
                var shownIntensity = 0f
                var popping = true
                while (t < DURATION_SEC) {
                    withFrameNanos { now ->
                        if (start == 0L) start = now
                        t = (now - start) / 1e9f
                        val k = (t / DURATION_SEC).coerceIn(0f, 1f)
                        m.setParameterAsync(FxMaterials.PROGRESS, if (reverse) 1f - easeOut(k) * 0.92f else easeOut(k))
                        // The shapes thin away by themselves; the intensity only cuts the very end.
                        val intensity = 1f - smooth(0.88f, 1f, k)
                        if (abs(intensity - shownIntensity) > SHADER_PARAM_EPSILON) {
                            m.setParameterAsync(FxMaterials.INTENSITY, intensity)
                            shownIntensity = intensity
                        }
                        // A little pop as it starts (over by 0.4: written until then, and once at its rest size).
                        if (popping) {
                            val pop = size * (1f + 0.12f * smooth(0f, 0.12f, k) * (1f - smooth(0.12f, 0.4f, k)))
                            slot.entity.components[TransformComponent::class.java]?.scaleVector = Vector3(pop * radius, size * radius, pop * radius)
                            popping = k < 0.4f
                        }
                    }
                }
            } finally {
                // A slot taken over by a newer play is that play's now: leave it be.
                if (slot.job === me) {
                    m.setParameterAsync(FxMaterials.INTENSITY, 0f)
                    slot.entity.enabled = false
                }
            }
        }
    }

    companion object {
        const val TOON = "Land_Toon"
        const val GLOW = "Land_Glow"
        private const val DURATION_SEC = 0.5f
        /** Above the layer's top, so the disc never fights it. */
        private const val LIFT_M = 0.002f
    }
}

/**
 * A held piece's trail (`Trail_Glow`): a ribbon behind it, as long as where it was [LIFE_SEC] ago,
 * turned to face the player — a comet tail tapering to nothing, a white-hot core near the piece,
 * glitter drifting through it.
 *
 * The ribbon is [SEGMENTS] quads, each its own fixed mesh whose uv0 carries its stretch of the trail
 * (u across, v = age: 0 at the piece, 1 at the tail), so the shader draws one continuous shape and
 * every frame only moves the quads along the recent path — no mesh is rebuilt. A quad whose stretch
 * has no length (the hand still) is hidden, so a still piece has no trail.
 */
internal class TrailFx(root: Entity, bank: FxBank) {
    /** A running trail: [release] lets it shrink into where the piece was let go. */
    class Handle internal constructor(private val ribbon: Ribbon) {
        fun release() {
            ribbon.released = true
        }
    }

    internal class Ribbon(val material: ShaderGraphMaterial, val quads: List<Entity>) {
        var job: Job? = null
        var startedAt = 0L
        var width = WIDTH_M
        @Volatile var released = false
        /** Which quads are on: `enabled` is only written when it changes. */
        private val on = BooleanArray(quads.size)

        fun show(i: Int, visible: Boolean) {
            if (on[i] == visible) return
            quads[i].enabled = visible
            on[i] = visible
        }

        fun hideAll() {
            for (i in quads.indices) show(i, false)
        }
    }

    /**
     * Where the head has been lately: a ring of (time, x, y, z) samples, oldest first, in plain
     * floats so following it every frame allocates nothing.
     */
    private class Path {
        private val t = FloatArray(CAPACITY)
        private val x = FloatArray(CAPACITY)
        private val y = FloatArray(CAPACITY)
        private val z = FloatArray(CAPACITY)
        private var first = 0
        var size = 0
            private set

        private fun at(i: Int) = (first + i) % CAPACITY

        fun time(i: Int) = t[at(i)]

        fun add(time: Float, p: Vector3) {
            // Full (frames far shorter than usual): the oldest goes.
            if (size == CAPACITY) dropFirst()
            val k = at(size)
            t[k] = time
            x[k] = p.x
            y[k] = p.y
            z[k] = p.z
            size++
        }

        fun dropFirst() {
            first = (first + 1) % CAPACITY
            size--
        }

        /** Where the head was at [time], interpolated (clamped to the ends), into out[o], out[o + 1], out[o + 2]. */
        fun sample(time: Float, out: FloatArray, o: Int) {
            // Before the oldest sample: the oldest; after the newest: the newest.
            var a = if (time <= t[at(0)]) 0 else size - 1
            var b = a
            var k = 0f
            if (a > 0) {
                for (i in size - 1 downTo 1) {
                    val t0 = t[at(i - 1)]
                    if (t0 <= time) {
                        val span = t[at(i)] - t0
                        a = i - 1
                        b = i
                        k = (if (span > 1e-6f) (time - t0) / span else 1f).coerceIn(0f, 1f)
                        break
                    }
                }
            }
            val ia = at(a)
            val ib = at(b)
            out[o] = x[ia] + (x[ib] - x[ia]) * k
            out[o + 1] = y[ia] + (y[ib] - y[ia]) * k
            out[o + 2] = z[ia] + (z[ib] - z[ia]) * k
        }

        companion object {
            /** About 0.6 s of samples at 90 Hz: [LIFE_SEC] with plenty of room. */
            const val CAPACITY = 64
        }
    }

    private val ribbons: List<Ribbon>

    init {
        val meshes = segmentNames.mapIndexed { i, name -> MeshBank.get(name) { segmentMeshAt(i) } }
        ribbons = bank.materials(CARRIER).take(RIBBONS).map { material ->
            material.setParameterAsync(FxMaterials.INTENSITY, 0f)
            Ribbon(material, meshes.map { mesh ->
                Entity().apply {
                    components.set(TransformComponent())
                    components.set(ModelComponent(mesh, material))
                    enabled = false
                    root.addChild(this)
                }
            })
        }
    }

    /**
     * Starts a trail behind [head] (root space, read every frame), facing [viewer] (root space), in
     * [tint], [width] meters wide at the head. Null without its material.
     */
    fun start(scope: CoroutineScope, head: () -> Vector3, viewer: () -> Vector3, tint: Color3, width: Float = WIDTH_M): Handle? {
        val ribbon = ribbons.minByOrNull { if (it.job?.isActive == true) it.startedAt else Long.MIN_VALUE } ?: return null
        ribbon.job?.cancel()
        ribbon.hideAll()
        ribbon.released = false
        ribbon.width = width
        ribbon.startedAt = System.nanoTime()
        val m = ribbon.material
        m.setParameterAsync(FxMaterials.TINT, tint)
        m.setParameterAsync(FxMaterials.SEED, Random.nextFloat())
        m.setParameterAsync(FxMaterials.INTENSITY, 0f)
        ribbon.job = scope.launch {
            val me = coroutineContext[Job]
            val path = Path()
            // samples[3k..3k+2]: where the trail is k / SEGMENTS of the way back.
            val samples = FloatArray(3 * (SEGMENTS + 1))
            var start = 0L
            var last = head()
            var releasedAt = -1f
            var shownIntensity = 0f
            try {
                while (true) {
                    var done = false
                    withFrameNanos { now ->
                        if (start == 0L) start = now
                        val t = (now - start) / 1e9f
                        if (ribbon.released && releasedAt < 0f) releasedAt = t
                        // Once let go, the head stays where the piece was released: the tail catches up.
                        if (releasedAt < 0f) last = head()
                        path.add(t, last)
                        while (path.size > 2 && path.time(1) < t - LIFE_SEC) path.dropFirst()
                        for (k in 0..SEGMENTS) path.sample(t - LIFE_SEC * k / SEGMENTS, samples, 3 * k)
                        val fadeIn = smooth(0f, 0.06f, t)
                        val fadeOut = if (releasedAt < 0f) 1f else 1f - smooth(0f, LIFE_SEC, t - releasedAt)
                        val intensity = fadeIn * fadeOut
                        if (abs(intensity - shownIntensity) > SHADER_PARAM_EPSILON) {
                            m.setParameterAsync(FxMaterials.INTENSITY, intensity)
                            shownIntensity = intensity
                        }
                        place(ribbon, samples, viewer(), ribbon.width)
                        done = releasedAt >= 0f && t - releasedAt > LIFE_SEC
                    }
                    if (done) break
                }
            } finally {
                // A ribbon taken over by a newer trail is that trail's now: leave it be.
                if (ribbon.job === me) {
                    m.setParameterAsync(FxMaterials.INTENSITY, 0f)
                    ribbon.hideAll()
                }
            }
        }
        return Handle(ribbon)
    }

    /**
     * Lays each quad from sample i to sample i + 1 (in [s], three floats each), its face turned
     * toward [viewer]. Plain floats: this runs for every quad of every trail, every frame.
     */
    private fun place(ribbon: Ribbon, s: FloatArray, viewer: Vector3, width: Float) {
        for (i in ribbon.quads.indices) {
            val o = 3 * i
            val ax = s[o]
            val ay = s[o + 1]
            val az = s[o + 2]
            val dx = s[o + 3] - ax
            val dy = s[o + 4] - ay
            val dz = s[o + 5] - az
            val len = sqrt(dx * dx + dy * dy + dz * dz)
            if (len < MIN_SEGMENT_M) {
                ribbon.show(i, false)
                continue
            }
            // y: along the stretch; z: toward the viewer, square to y; x = y × z.
            val yx = dx / len
            val yy = dy / len
            val yz = dz / len
            val vx = viewer.x - ax
            val vy = viewer.y - ay
            val vz = viewer.z - az
            val along = vx * yx + vy * yy + vz * yz
            var zx = vx - yx * along
            var zy = vy - yy * along
            var zz = vz - yz * along
            var zl = sqrt(zx * zx + zy * zy + zz * zz)
            if (zl < 1e-5f) {
                if (abs(yy) < 0.9f) {
                    zx = -yx * yy; zy = 1f - yy * yy; zz = -yz * yy
                } else {
                    zx = -yx * yz; zy = -yy * yz; zz = 1f - yz * yz
                }
                zl = sqrt(zx * zx + zy * zy + zz * zz)
            }
            zx /= zl; zy /= zl; zz /= zl
            val xx = yy * zz - yz * zy
            val xy = yz * zx - yx * zz
            val xz = yx * zy - yy * zx
            ribbon.quads[i].components[TransformComponent::class.java]?.apply {
                position = Vector3(ax, ay, az)
                quaternion = quatFromBasis(xx, xy, xz, yx, yy, yz, zx, zy, zz)
                // A little longer than its stretch, so neighbours overlap where the path bends.
                scaleVector = Vector3(width, len * 1.08f, 1f)
            }
            ribbon.show(i, true)
        }
    }

    companion object {
        const val CARRIER = "Trail_Glow"
        /** Trails that can run at once (one in each hand, one still fading, a sandwich in the air). */
        const val RIBBONS = 4
        private const val SEGMENTS = 8
        /** How far back in time the trail reaches. */
        const val LIFE_SEC = 0.22f
        /** Its width at the piece, meters. */
        const val WIDTH_M = 0.05f
        private const val MIN_SEGMENT_M = 0.0005f

        /** The ribbon's quads' meshes, by name ([MeshBank]). */
        val segmentNames = (0 until SEGMENTS).map { "fx_trail_$it" }
        internal fun segmentMeshAt(i: Int) = segmentMesh(i.toFloat() / SEGMENTS, (i + 1f) / SEGMENTS)

        /**
         * One quad of the ribbon, 1 × 1 in its XY plane: x across (−½ … ½, u 0 → 1), y along
         * (0 → 1, v from [v0] to [v1]), facing +Z.
         */
        internal fun segmentMesh(v0: Float, v1: Float): MeshModel {
            val positions = arrayListOf(Vector3(-0.5f, 0f, 0f), Vector3(0.5f, 0f, 0f), Vector3(-0.5f, 1f, 0f), Vector3(0.5f, 1f, 0f))
            val normals = arrayListOf(Vector3(0f, 0f, 1f), Vector3(0f, 0f, 1f), Vector3(0f, 0f, 1f), Vector3(0f, 0f, 1f))
            val uv0 = arrayListOf(Vector2(0f, v0), Vector2(1f, v0), Vector2(0f, v1), Vector2(1f, v1))
            return MeshModel(positions, arrayListOf(0, 2, 1, 1, 2, 3), normals, null, uv0, null)
        }

    }
}

private fun dot(a: Vector3, b: Vector3) = a.x * b.x + a.y * b.y + a.z * b.z
private fun cross(a: Vector3, b: Vector3) = Vector3(a.y * b.z - a.z * b.y, a.z * b.x - a.x * b.z, a.x * b.y - a.y * b.x)
private fun length(a: Vector3) = sqrt(dot(a, a))
private fun unit(a: Vector3, fallback: Vector3): Vector3 = length(a).let { l -> if (l < 1e-6f) fallback else a * (1f / l) }

/** A rotation whose +Z faces from [at] toward [viewer], kept upright (+Y up as far as it can). */
internal fun facingViewer(at: Vector3, viewer: Vector3): Quat {
    val z = unit(viewer - at, Vector3(0f, 0f, 1f))
    val x = unit(cross(Vector3(0f, 1f, 0f), z), Vector3(1f, 0f, 0f))
    return quatFromAxes(x, cross(z, x), z)
}

/** A rotation whose +Y (a burst disc's normal) points from [at] toward [viewer]. */
internal fun normalTowardViewer(at: Vector3, viewer: Vector3): Quat {
    val y = unit(viewer - at, Vector3(0f, 1f, 0f))
    val x = unit(cross(y, Vector3(0f, 1f, 0f)), Vector3(1f, 0f, 0f))
    return quatFromAxes(x, y, cross(x, y))
}

/**
 * A poof of soft light (`Puff_Glow`), with a bright rim and sparkles: one quad per spot, each
 * turned to face the player with its own roll and size, all driven by one material instance so
 * they bloom together. Used when a customer walks out: a puff on each layer as the sandwich falls
 * apart.
 */
internal class PuffFx(root: Entity, bank: FxBank) {
    private class Set(val material: ShaderGraphMaterial, val quads: List<Entity>) {
        var job: Job? = null
        var startedAt = 0L
    }

    private val sets: List<Set>

    init {
        val mesh = MeshBank.get(MeshBank.PUFF_QUAD) { quadMesh() }
        sets = bank.materials(CARRIER).take(SETS).map { material ->
            material.setParameterAsync(FxMaterials.INTENSITY, 0f)
            Set(material, (0 until MAX_QUADS).map {
                Entity().apply {
                    components.set(TransformComponent())
                    components.set(ModelComponent(mesh, material))
                    enabled = false
                    root.addChild(this)
                }
            })
        }
    }

    /** Puffs at each of [spots] (root space, up to [MAX_QUADS]), facing [viewer], [size] meters across. */
    fun play(scope: CoroutineScope, spots: List<Vector3>, viewer: Vector3, tint: Color3, size: Float) {
        val set = sets.minByOrNull { if (it.job?.isActive == true) it.startedAt else Long.MIN_VALUE } ?: return
        set.job?.cancel()
        set.startedAt = System.nanoTime()
        val m = set.material
        m.setParameterAsync(FxMaterials.TINT, tint)
        m.setParameterAsync(FxMaterials.SEED, Random.nextFloat())
        m.setParameterAsync(FxMaterials.PROGRESS, 0f)
        m.setParameterAsync(FxMaterials.INTENSITY, 1f)
        // A set taken over from an earlier poof may still have more quads on than this one uses.
        set.quads.forEach { it.enabled = false }
        val used = set.quads.take(spots.size)
        used.forEachIndexed { i, quad ->
            val roll = Quat(Vector3(0f, 0f, 1f), Random.nextFloat() * 6.2831855f)
            quad.components[TransformComponent::class.java]?.apply {
                position = spots[i]
                quaternion = facingViewer(spots[i], viewer) * roll
                scaleVector = Vector3(size * (0.8f + 0.4f * Random.nextFloat()))
            }
            quad.enabled = true
        }
        set.job = scope.launch {
            val me = coroutineContext[Job]
            try {
                var start = 0L
                var t = 0f
                while (t < DURATION_SEC) {
                    withFrameNanos { now ->
                        if (start == 0L) start = now
                        t = (now - start) / 1e9f
                        m.setParameterAsync(FxMaterials.PROGRESS, (t / DURATION_SEC).coerceIn(0f, 1f))
                    }
                }
            } finally {
                // A set taken over by a newer poof is that poof's now: leave it be.
                if (set.job === me) {
                    m.setParameterAsync(FxMaterials.INTENSITY, 0f)
                    used.forEach { it.enabled = false }
                }
            }
        }
    }

    companion object {
        const val CARRIER = "Puff_Glow"
        private const val SETS = 2
        const val MAX_QUADS = 12
        private const val DURATION_SEC = 0.75f

        /** A 1 × 1 quad centred on the origin, facing +Z, uv0 0 → 1 both ways. */
        internal fun quadMesh(): MeshModel {
            val positions = arrayListOf(Vector3(-0.5f, -0.5f, 0f), Vector3(0.5f, -0.5f, 0f), Vector3(-0.5f, 0.5f, 0f), Vector3(0.5f, 0.5f, 0f))
            val normals = arrayListOf(Vector3(0f, 0f, 1f), Vector3(0f, 0f, 1f), Vector3(0f, 0f, 1f), Vector3(0f, 0f, 1f))
            val uv0 = arrayListOf(Vector2(0f, 0f), Vector2(1f, 0f), Vector2(0f, 1f), Vector2(1f, 1f))
            return MeshModel(positions, arrayListOf(0, 2, 1, 1, 2, 3), normals, null, uv0, null)
        }
    }
}

/**
 * A sauce pouring (`Stream_Toon`: a hard-edged ribbon in the sauce's colour, blobs running down it,
 * a lighter rim and a white highlight): one quad from the sandwich up to the nozzle,
 * turned about its length to face the player, following the bottle every frame. It pours in from
 * the nozzle down (the graph's Progress), and fades out on [Handle.release].
 */
internal class StreamFx(root: Entity, bank: FxBank) {
    class Handle internal constructor(private val stream: Stream) {
        fun release() {
            stream.released = true
        }
    }

    internal class Stream(val material: ShaderGraphMaterial, val quad: Entity) {
        var job: Job? = null
        @Volatile var released = false
    }

    private val stream: Stream?

    init {
        val mesh = MeshBank.get(MeshBank.STREAM_QUAD) { TrailFx.segmentMesh(0f, 1f) }
        stream = bank.materials(CARRIER).firstOrNull()?.let { material ->
            material.setParameterAsync(FxMaterials.INTENSITY, 0f)
            Stream(material, Entity().apply {
                components.set(TransformComponent())
                components.set(ModelComponent(mesh, material))
                enabled = false
                root.addChild(this)
            })
        }
    }

    /** Pours from [nozzle] down to [surface] (both root space, read every frame), facing [viewer]. */
    fun start(scope: CoroutineScope, nozzle: () -> Vector3, surface: () -> Vector3, viewer: () -> Vector3, tint: Color3, width: Float): Handle? {
        val s = stream ?: return null
        s.job?.cancel()
        s.quad.enabled = false
        s.released = false
        val m = s.material
        m.setParameterAsync(FxMaterials.TINT, tint)
        m.setParameterAsync(FxMaterials.SEED, Random.nextFloat())
        m.setParameterAsync(FxMaterials.PROGRESS, 0f)
        m.setParameterAsync(FxMaterials.INTENSITY, 0f)
        s.job = scope.launch {
            val me = coroutineContext[Job]
            var start = 0L
            var releasedAt = -1f
            // What the shader and the quad were last given: only changes are written.
            var shownProgress = 0f
            var shownFade = 0f
            var quadOn = false
            try {
                while (true) {
                    var done = false
                    withFrameNanos { now ->
                        if (start == 0L) start = now
                        val t = (now - start) / 1e9f
                        if (s.released && releasedAt < 0f) releasedAt = t
                        val progress = smooth(0f, POUR_IN_SEC, t)
                        if (abs(progress - shownProgress) > SHADER_PARAM_EPSILON || (progress == 1f && shownProgress != 1f)) {
                            m.setParameterAsync(FxMaterials.PROGRESS, progress)
                            shownProgress = progress
                        }
                        val fade = if (releasedAt < 0f) 1f else 1f - smooth(0f, FADE_SEC, t - releasedAt)
                        if (abs(fade - shownFade) > SHADER_PARAM_EPSILON || (fade == 1f && shownFade != 1f)) {
                            m.setParameterAsync(FxMaterials.INTENSITY, fade)
                            shownFade = fade
                        }
                        val bottom = surface()
                        val d = nozzle() - bottom
                        val len = length(d)
                        if (len > 1e-3f) {
                            val y = d * (1f / len)
                            val toViewer = viewer() - bottom
                            val z = unit(toViewer - y * dot(toViewer, y), Vector3(0f, 0f, 1f))
                            s.quad.components[TransformComponent::class.java]?.apply {
                                position = bottom
                                quaternion = quatFromAxes(cross(y, z), y, z)
                                scaleVector = Vector3(width, len, 1f)
                            }
                            if (!quadOn) {
                                s.quad.enabled = true
                                quadOn = true
                            }
                        }
                        done = releasedAt >= 0f && t - releasedAt > FADE_SEC
                    }
                    if (done) break
                }
            } finally {
                // A stream taken over by a newer pour is that pour's now: leave it be.
                if (s.job === me) {
                    m.setParameterAsync(FxMaterials.INTENSITY, 0f)
                    s.quad.enabled = false
                }
            }
        }
        return Handle(s)
    }

    companion object {
        const val CARRIER = "Stream_Toon"
        private const val POUR_IN_SEC = 0.15f
        private const val FADE_SEC = 0.18f
    }
}

/**
 * Confetti of light (`Confetti_Glow`: soft glowing sparks with a white core, each twinkling on its
 * own beat): [PIECES] small quads shot up from a few spots,
 * tumbling as they fall back and settling on the table, all on one material instance. Each piece's
 * mesh carries its colour in uv0 (u inside one of [COLOURS] cells), so one material draws them all
 * in different colours.
 */
internal class ConfettiFx(root: Entity, bank: FxBank) {
    /** Position and velocity in plain floats: 56 pieces move every frame. */
    private class Piece(val entity: Entity) {
        var px = 0f
        var py = 0f
        var pz = 0f
        var vx = 0f
        var vy = 0f
        var vz = 0f
        var axis = Vector3(0f, 1f, 0f)
        var spin = 0f
        var angle = 0f
        var resting = false
    }

    private val material = bank.materials(CARRIER).firstOrNull()
    private val pieces: List<Piece>
    private var job: Job? = null

    init {
        material?.setParameterAsync(FxMaterials.INTENSITY, 0f)
        val meshes = cellNames.mapIndexed { k, name -> MeshBank.get(name) { cellQuadAt(k) } }
        pieces = material?.let { m ->
            (0 until PIECES).map { i ->
                Piece(Entity().apply {
                    components.set(TransformComponent().apply { scaleVector = Vector3(WIDTH_M, LENGTH_M, 1f) })
                    components.set(ModelComponent(meshes[i % COLOURS], m))
                    enabled = false
                    root.addChild(this)
                })
            }
        }.orEmpty()
    }

    /**
     * Shoots the confetti up from [spots] (root space), leaning toward [toward]; it falls back and
     * comes to rest on [floorY].
     */
    fun play(scope: CoroutineScope, spots: List<Vector3>, toward: Vector3, floorY: Float, tint: Color3) {
        val m = material ?: return
        if (spots.isEmpty() || pieces.isEmpty()) return
        job?.cancel()
        m.setParameterAsync(FxMaterials.TINT, tint)
        m.setParameterAsync(FxMaterials.SEED, Random.nextFloat())
        m.setParameterAsync(FxMaterials.PROGRESS, 0f)
        m.setParameterAsync(FxMaterials.INTENSITY, 1f)
        pieces.forEachIndexed { i, piece ->
            val from = spots[i % spots.size]
            val inward = unit(Vector3(toward.x - from.x, 0f, toward.z - from.z), Vector3(0f, 0f, -1f))
            // Sideways: square to inward, level (−inward.z, 0, inward.x).
            val ahead = rnd(0.1f, 0.55f)
            val aside = rnd(-0.35f, 0.35f)
            piece.px = from.x
            piece.py = from.y
            piece.pz = from.z
            piece.vx = inward.x * ahead - inward.z * aside
            piece.vy = rnd(UP_MIN, UP_MAX)
            piece.vz = inward.z * ahead + inward.x * aside
            piece.axis = unit(Vector3(rnd(-1f, 1f), rnd(-1f, 1f), rnd(-1f, 1f)), Vector3(1f, 0f, 0f))
            piece.spin = rnd(7f, 16f)
            piece.angle = rnd(0f, 6.2831855f)
            piece.resting = false
            piece.entity.components[TransformComponent::class.java]?.position = from
            piece.entity.enabled = true
        }
        job = scope.launch {
            val me = coroutineContext[Job]
            try {
                var last = 0L
                var t = 0f
                var shownIntensity = 1f
                while (t < LIFE_SEC) {
                    withFrameNanos { now ->
                        val dt = if (last == 0L) 0f else ((now - last) / 1e9f).coerceAtMost(0.05f)
                        last = now
                        t += dt
                        val drag = 1f - DRAG * dt
                        for (piece in pieces) {
                            // At rest on the table it was placed for the last time as it landed.
                            if (piece.resting) continue
                            // Air drag slows it (falling confetti flutters down slowly); gravity pulls.
                            piece.vx *= drag
                            piece.vy = piece.vy * drag - GRAVITY * dt
                            piece.vz *= drag
                            piece.px += piece.vx * dt
                            piece.py += piece.vy * dt
                            piece.pz += piece.vz * dt
                            piece.angle += piece.spin * dt
                            if (piece.py <= floorY && piece.vy < 0f) {
                                piece.py = floorY
                                piece.resting = true
                            }
                            piece.entity.components[TransformComponent::class.java]?.apply {
                                position = Vector3(piece.px, piece.py, piece.pz)
                                quaternion = Quat(piece.axis, piece.angle)
                            }
                        }
                        // Full until the fade, at the end: written only as it changes.
                        val intensity = 1f - smooth(LIFE_SEC - FADE_SEC, LIFE_SEC, t)
                        if (abs(intensity - shownIntensity) > SHADER_PARAM_EPSILON) {
                            m.setParameterAsync(FxMaterials.INTENSITY, intensity)
                            shownIntensity = intensity
                        }
                    }
                }
            } finally {
                // Confetti thrown again since is that throw's now: leave it be.
                if (job === me) {
                    m.setParameterAsync(FxMaterials.INTENSITY, 0f)
                    pieces.forEach { it.entity.enabled = false }
                }
            }
        }
    }

    companion object {
        const val CARRIER = "Confetti_Glow"
        private const val PIECES = 56
        private const val COLOURS = 8
        private const val WIDTH_M = 0.018f
        private const val LENGTH_M = 0.028f
        /** Launch speed upward, m/s. */
        private const val UP_MIN = 1.5f
        private const val UP_MAX = 2.2f
        private const val GRAVITY = 3.2f
        /** Velocity lost per second to the air. */
        private const val DRAG = 1.1f
        private const val LIFE_SEC = 3.2f
        private const val FADE_SEC = 0.7f

        private fun rnd(a: Float, b: Float) = a + (b - a) * Random.nextFloat()

        /** The confetti's colour cells' meshes, by name ([MeshBank]). */
        val cellNames = (0 until COLOURS).map { "fx_confetti_$it" }
        internal fun cellQuadAt(k: Int) = cellQuad((k + 0.02f) / COLOURS, (k + 0.98f) / COLOURS)

        /** A 1 × 1 quad centred on the origin, facing +Z, uv0 u from [u0] to [u1], v 0 → 1. */
        private fun cellQuad(u0: Float, u1: Float): MeshModel {
            val positions = arrayListOf(Vector3(-0.5f, -0.5f, 0f), Vector3(0.5f, -0.5f, 0f), Vector3(-0.5f, 0.5f, 0f), Vector3(0.5f, 0.5f, 0f))
            val normals = arrayListOf(Vector3(0f, 0f, 1f), Vector3(0f, 0f, 1f), Vector3(0f, 0f, 1f), Vector3(0f, 0f, 1f))
            val uv0 = arrayListOf(Vector2(u0, 0f), Vector2(u1, 0f), Vector2(u0, 1f), Vector2(u1, 1f))
            return MeshModel(positions, arrayListOf(0, 2, 1, 1, 2, 3), normals, null, uv0, null)
        }
    }
}

/** The colour of an ingredient's effects (its trail, its pick-up ring): bright, for additive light. */
internal fun Ingredient.fxColor(): Color3 =
    when (this) {
        Ingredient.BREAD -> Color3(1f, 0.78f, 0.42f)
        Ingredient.HAM -> Color3(1f, 0.55f, 0.62f)
        Ingredient.SALAMI -> Color3(0.95f, 0.3f, 0.36f)
        Ingredient.BACON -> Color3(1f, 0.45f, 0.32f)
        Ingredient.CHICKEN -> Color3(1f, 0.74f, 0.4f)
        Ingredient.PATTY -> Color3(0.95f, 0.55f, 0.3f)
        Ingredient.EGG -> Color3(1f, 0.86f, 0.3f)
        Ingredient.CHEESE -> Color3(1f, 0.8f, 0.2f)
        Ingredient.LETTUCE -> Color3(0.45f, 0.92f, 0.35f)
        Ingredient.TOMATO -> Color3(1f, 0.32f, 0.26f)
        Ingredient.ONION -> Color3(0.82f, 0.52f, 1f)
        Ingredient.PICKLES -> Color3(0.55f, 0.88f, 0.3f)
        Ingredient.AVOCADO -> Color3(0.62f, 0.92f, 0.4f)
        Ingredient.PEPPER -> Color3(1f, 0.38f, 0.22f)
        Ingredient.PINEAPPLE -> Color3(1f, 0.88f, 0.3f)
        Ingredient.ANCHOVIES -> Color3(0.6f, 0.76f, 0.95f)
        Ingredient.MUSHROOM -> Color3(0.88f, 0.72f, 0.56f)
        Ingredient.KIWI -> Color3(0.56f, 0.95f, 0.35f)
        Ingredient.CUCUMBER -> Color3(0.5f, 1f, 0.62f)
        Ingredient.KETCHUP -> Color3(1f, 0.26f, 0.2f)
        Ingredient.MAYO -> Color3(1f, 0.96f, 0.84f)
        Ingredient.MUSTARD -> Color3(1f, 0.8f, 0.2f)
        Ingredient.BBQ -> Color3(0.92f, 0.45f, 0.25f)
    }

private fun easeOut(t: Float) = 1f - (1f - t) * (1f - t) * (1f - t)

private fun smooth(a: Float, b: Float, x: Float): Float {
    val k = ((x - a) / (b - a)).coerceIn(0f, 1f)
    return k * k * (3f - 2f * k)
}

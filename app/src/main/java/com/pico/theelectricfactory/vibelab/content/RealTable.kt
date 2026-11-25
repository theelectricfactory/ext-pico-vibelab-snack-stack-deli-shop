package com.pico.theelectricfactory.vibelab.content

import android.util.Log
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import com.pico.spatial.core.ecs.Entity
import com.pico.spatial.core.ecs.ModelComponent
import com.pico.spatial.core.ecs.TransformComponent
import com.pico.spatial.core.ecs.resource.MeshModel
import com.pico.spatial.core.ecs.resource.MeshResource
import com.pico.spatial.core.ecs.resource.ShaderGraphMaterial
import com.pico.spatial.core.ecs.resource.UnlitMaterial
import com.pico.spatial.core.lifecycle.Cancellable
import com.pico.spatial.core.math.Color3
import com.pico.spatial.core.math.Color4
import com.pico.spatial.core.math.Quat
import com.pico.spatial.core.math.Vector2
import com.pico.spatial.core.math.Vector3
import com.pico.spatial.sense.base.AnchorUpdate
import com.pico.spatial.sense.base.SemanticLabelType
import com.pico.spatial.sense.plane.PlaneAnchor
import com.pico.spatial.sense.plane.PlaneOrientation
import com.pico.spatial.sense.plane.PlaneTrackingManager
import java.util.UUID
import kotlin.math.PI
import kotlin.math.atan2
import kotlin.math.hypot
import kotlin.random.Random
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch

private const val TAG = "RealTable"

/**
 * The counter's size. The layout's origin (the table frame) is the middle of its front edge, on its
 * top, so fitting it to a real table is just putting that point on the table's edge.
 */
internal object CounterFrame {
    /** The counter's width along the front edge, and its depth. */
    const val WIDTH_M = 1.325f
    const val DEPTH_M = 0.525f
}

/**
 * Where the whole layout goes so the virtual counter's front edge lies on a real table's: a yaw
 * about Y and a translation, applied to the layout root (Stage space). [smallerThanCounter]: the
 * real table is narrower or shallower than the counter, so things may hang over its edge.
 */
internal data class TableFit(
    val uuid: UUID,
    val translation: Vector3,
    val rotation: Quat,
    val smallerThanCounter: Boolean,
)

/**
 * Finds real tables with plane detection (horizontal planes labelled TABLE) while [start]ed, and
 * fits the counter to the one nearest the player: its front edge on the table edge facing them.
 * The found table is shown in the room: an overlay shader on its top (a holo grid over a red and
 * cream gingham tablecloth, `Table_Grid`), with the counter's
 * footprint where it will go — or, until the scene's effect materials are in ([fx]), thin bars
 * along its edge. [stop] ends tracking and hides it.
 */
internal class TableFinder(
    private val scope: CoroutineScope,
    /** Stage space: the layout root's parent; anchors come in world space. */
    private val stage: () -> Entity?,
    /** The player's head, in Stage space (null until known). */
    private val head: () -> Vector3?,
) {
    var fit by mutableStateOf<TableFit?>(null)
        private set

    private val tables = mutableMapOf<UUID, PlaneAnchor>()
    private var subscription: Cancellable? = null
    private var outline: Entity? = null
    private var outlinedSignature: String? = null

    /** The effect materials loaded with the scene ([FxMaterials.load]): the overlay's graph is among them. */
    var fx: Map<String, List<ShaderGraphMaterial>> = emptyMap()
    /** The overlay, made the first time it is shown, then only moved, shown or hidden. */
    private var overlay: Entity? = null
    /** The table the overlay last revealed itself on: a new one reveals again. */
    private var revealed: UUID? = null
    private var revealJob: Job? = null

    fun start() {
        if (subscription != null) return
        subscription =
            PlaneTrackingManager.subscribeAnchorUpdate { update ->
                val anchor = update.anchor
                val isTable = anchor.semantics == SemanticLabelType.TABLE && anchor.planeOrientation == PlaneOrientation.HORIZONTAL_UPWARD
                when (update.event) {
                    AnchorUpdate.Event.REMOVED -> tables.remove(anchor.anchorUUID)
                    else -> if (isTable) tables[anchor.anchorUUID] = anchor else tables.remove(anchor.anchorUUID)
                }
                scope.launch { refit() }
            }
        PlaneTrackingManager.start()
        // Tables the system already knows about.
        scope.launch {
            runCatching { PlaneTrackingManager.loadAllAnchors() }
                .onSuccess { all ->
                    all.filter { it.semantics == SemanticLabelType.TABLE && it.planeOrientation == PlaneOrientation.HORIZONTAL_UPWARD }
                        .forEach { tables[it.anchorUUID] = it }
                    refit()
                }
                .onFailure { Log.w(TAG, "loadAllAnchors failed", it) }
        }
    }

    fun stop() {
        subscription?.cancel()
        subscription = null
        runCatching { PlaneTrackingManager.stop() }
        tables.clear()
        clearOutline()
        fit = null
    }

    /** Head moved, or a table changed: picks the nearest table again. */
    fun refit() {
        val stageRoot = stage() ?: return
        val eye = head() ?: Vector3(0f, 1.6f, 0f)
        val best =
            tables.values
                .mapNotNull { anchor -> fitTo(anchor, stageRoot, eye)?.let { it to anchor } }
                .minByOrNull { (f, _) -> hypot(f.translationTarget.x - eye.x, f.translationTarget.z - eye.z) }
        val found = best?.first
        fit = found?.fit
        if (found == null) clearOutline() else showOutline(found, stageRoot)
    }

    /**
     * [outline]: the table's edge (Stage space, at its height); [front]: the edge the counter goes on.
     * [box]: the table seen from that edge — its middle on the front edge ([boxCentre]), [boxWidth]
     * along it, [boxDepth] behind it, and where the counter's middle is along it ([footX], from its
     * left end).
     */
    private class Candidate(
        val fit: TableFit,
        val translationTarget: Vector3,
        val outline: List<Vector3>,
        val front: Pair<Vector3, Vector3>,
        val boxCentre: Vector3,
        val boxWidth: Float,
        val boxDepth: Float,
        val footX: Float,
    )

    /**
     * The table's outline (its vertices in Stage space, projected on the floor plane), the edge of
     * its convex hull that faces the player, and the transform that puts the counter's front edge
     * on it — centred on the point of that edge nearest the player, as far as the counter fits.
     */
    private fun fitTo(anchor: PlaneAnchor, stageRoot: Entity, eye: Vector3): Candidate? {
        val t = anchor.transform
        val world = anchor.vertices.map { v -> t.quaternion.rotateVector(v) + t.position }
        if (world.size < 3) return null
        val points = world.map { stageRoot.convertPositionFrom(it, null) }
        val height = points.map { it.y }.average().toFloat()
        val hull = convexHull(points.map { Pair(it.x, it.z) })
        if (hull.size < 3) return null
        val cx = hull.map { it.first }.average().toFloat()
        val cz = hull.map { it.second }.average().toFloat()
        // The hull edge whose nearest point is closest to the player.
        var best: Triple<Pair<Float, Float>, Pair<Float, Float>, Float>? = null
        for (i in hull.indices) {
            val a = hull[i]
            val b = hull[(i + 1) % hull.size]
            val p = closestOnSegment(a, b, eye.x, eye.z)
            val d = hypot(p.first - eye.x, p.second - eye.z)
            if (best == null || d < best.third) best = Triple(a, b, d)
        }
        val (a, b, _) = best ?: return null
        val ex = b.first - a.first
        val ez = b.second - a.second
        val len = hypot(ex, ez)
        if (len < 1e-3f) return null
        // Outward normal: away from the table's centre.
        var nx = -ez / len
        var nz = ex / len
        val mx = (a.first + b.first) / 2
        val mz = (a.second + b.second) / 2
        if (nx * (mx - cx) + nz * (mz - cz) < 0) {
            nx = -nx
            nz = -nz
        }
        // Along the edge: the point nearest the player, kept far enough from the corners for the counter.
        val ux = ex / len
        val uz = ez / len
        val along = ((eye.x - a.first) * ux + (eye.z - a.second) * uz)
        val half = CounterFrame.WIDTH_M / 2
        val s = if (len > CounterFrame.WIDTH_M) along.coerceIn(half, len - half) else len / 2
        val target = Vector3(a.first + ux * s, height, a.second + uz * s)
        // The counter's front faces +Z by default: turn it to face along the outward normal.
        val yaw = atan2(nx, nz)
        val rotation = Quat(Vector3(0f, 1f, 0f), yaw)
        val translation = target
        // How deep the table is behind that edge.
        val depth = hull.maxOf { (x, z) -> (mx - x) * nx + (mz - z) * nz }
        val smaller = len < CounterFrame.WIDTH_M - 0.02f || depth < CounterFrame.DEPTH_M - 0.02f
        val outline = hull.map { (x, z) -> Vector3(x, height, z) }
        val front = Vector3(a.first, height, a.second) to Vector3(b.first, height, b.second)
        // The table in the counter's frame: across (its +X, which the rotation turns onto (nz, −nx))
        // and back from the front edge.
        val acrossX = nz
        val acrossZ = -nx
        var minX = Float.MAX_VALUE
        var maxX = -Float.MAX_VALUE
        var maxBack = 0f
        for ((x, z) in hull) {
            val dx = x - target.x
            val dz = z - target.z
            val across = dx * acrossX + dz * acrossZ
            minX = minOf(minX, across)
            maxX = maxOf(maxX, across)
            maxBack = maxOf(maxBack, -(dx * nx + dz * nz))
        }
        val mid = (minX + maxX) / 2
        val boxCentre = Vector3(target.x + acrossX * mid, height, target.z + acrossZ * mid)
        return Candidate(
            TableFit(anchor.anchorUUID, translation, rotation, smaller), target, outline, front,
            boxCentre, maxX - minX, maxBack, -minX,
        )
    }

    /**
     * The found table outlined in the room: a thin bar along each edge, the front edge (where the
     * counter's front will go) thicker and red. Drawn from the same points the fit uses, and redrawn
     * only when the table changes.
     */
    private fun showOutline(found: Candidate, stageRoot: Entity) {
        val material = fx[TABLE_OVERLAY_CARRIER]?.firstOrNull()
        if (material != null) {
            clearBars()
            showOverlay(found, stageRoot, material)
            return
        }
        hideOverlays()
        val signature = found.outline.joinToString { "%.2f,%.2f".format(it.x, it.z) } + found.front.first
        if (signature == outlinedSignature && outline != null) return
        clearOutline()
        outlinedSignature = signature
        val group = Entity().apply {
            if (components[TransformComponent::class.java] == null) components.set(TransformComponent())
        }
        stageRoot.addChild(group)
        val edge = UnlitMaterial.create().apply { setBaseColor(OUTLINE_COLOR) }
        val frontEdge = UnlitMaterial.create().apply { setBaseColor(FRONT_COLOR) }
        val lift = Vector3(0f, OUTLINE_LIFT_M, 0f)
        for (i in found.outline.indices) {
            val a = found.outline[i] + lift
            val b = found.outline[(i + 1) % found.outline.size] + lift
            group.addChild(bar(a, b, OUTLINE_RADIUS_M, edge))
        }
        group.addChild(bar(found.front.first + lift, found.front.second + lift, FRONT_RADIUS_M, frontEdge))
        outline = group
    }

    private fun clearOutline() {
        clearBars()
        hideOverlays()
    }

    private fun clearBars() {
        outline?.destroy()
        outline = null
        outlinedSignature = null
    }

    /**
     * The overlay on the found table: its quad laid over the table's box (front edge on the table's,
     * turned like the counter), told the table's size and where the counter goes. A new table
     * reveals it again, from the front edge back.
     */
    private fun showOverlay(found: Candidate, stageRoot: Entity, material: ShaderGraphMaterial) {
        val entity = overlay ?: Entity().apply {
            components.set(TransformComponent())
            components.set(ModelComponent(MeshBank.get(MeshBank.TABLE_OVERLAY) { overlayQuad() }, material))
            enabled = false
            stageRoot.addChild(this)
        }.also { overlay = it }
        entity.components[TransformComponent::class.java]?.apply {
            setPosition(found.boxCentre + Vector3(0f, OVERLAY_LIFT_M, 0f))
            setQuaternion(found.fit.rotation)
            scaleVector = Vector3(found.boxWidth.coerceAtLeast(0.05f), 1f, found.boxDepth.coerceAtLeast(0.05f))
        }
        material.setParameterAsync(SIZE_X, found.boxWidth)
        material.setParameterAsync(SIZE_Z, found.boxDepth)
        material.setParameterAsync(FOOT_X, found.footX)
        entity.enabled = true
        if (found.fit.uuid == revealed) return
        revealed = found.fit.uuid
        material.setParameterAsync(FxMaterials.TINT, CHECK_RED)
        material.setParameterAsync(TINT_2, CHECK_CREAM)
        material.setParameterAsync(ACCENT, LINES_MUSTARD)
        material.setParameterAsync(FxMaterials.SEED, Random.nextFloat())
        material.setParameterAsync(FxMaterials.INTENSITY, 1f)
        material.setParameterAsync(FxMaterials.PROGRESS, 0f)
        revealJob?.cancel()
        revealJob = scope.launch {
            var start = 0L
            var k = 0f
            while (k < 1f) {
                withFrameNanos { now ->
                    if (start == 0L) start = now
                    k = ((now - start) / 1e9f / REVEAL_SEC).coerceAtMost(1f)
                    material.setParameterAsync(FxMaterials.PROGRESS, k)
                }
            }
        }
    }

    private fun hideOverlays() {
        revealJob?.cancel()
        revealed = null
        overlay?.enabled = false
    }

    /** A thin cylinder from [a] to [b] (both level). */
    private fun bar(a: Vector3, b: Vector3, radius: Float, material: UnlitMaterial): Entity {
        val d = b - a
        val length = hypot(d.x, d.z).coerceAtLeast(0.001f)
        val e = Entity().apply {
            components.set(ModelComponent(MeshResource.createCylinder(length, radius), material))
            if (components[TransformComponent::class.java] == null) components.set(TransformComponent())
        }
        // The cylinder stands along Y: lay it down (Y → −X), then turn −X onto the edge.
        val yaw = atan2(d.z, -d.x)
        e.components[TransformComponent::class.java]?.apply {
            setPosition((a + b) * 0.5f)
            setQuaternion(Quat(Vector3(0f, 1f, 0f), yaw) * Quat(Vector3(0f, 0f, 1f), (PI / 2).toFloat()))
        }
        return e
    }
}

/** The overlay's graph, among the effect carriers ([FxMaterials.CARRIERS]). */
internal const val TABLE_OVERLAY_CARRIER = "Table_Grid"

/** The overlay's extra shader inputs. */
private const val TINT_2 = "Tint2"
private const val ACCENT = "Accent"
/** The tablecloth's checks (the kit's red and cream) and the grid, border and footprint (mustard). */
private val CHECK_RED = Color3(0.93f, 0.23f, 0.18f)
private val CHECK_CREAM = Color3(1f, 0.96f, 0.91f)
private val LINES_MUSTARD = Color3(1f, 0.72f, 0.2f)
private const val SIZE_X = "SizeX"
private const val SIZE_Z = "SizeZ"
private const val FOOT_X = "FootX"
private const val OVERLAY_LIFT_M = 0.004f
private const val REVEAL_SEC = 1.2f

/**
 * The overlay's quad: 1 × 1, its front edge on the origin along X (−½ … ½), reaching back to
 * z = −1, facing up; uv0 u across (0 → 1), v from the front edge (0) to the back (1).
 */
internal fun overlayQuad(): MeshModel {
    val positions = arrayListOf(Vector3(-0.5f, 0f, 0f), Vector3(0.5f, 0f, 0f), Vector3(-0.5f, 0f, -1f), Vector3(0.5f, 0f, -1f))
    val normals = arrayListOf(Vector3(0f, 1f, 0f), Vector3(0f, 1f, 0f), Vector3(0f, 1f, 0f), Vector3(0f, 1f, 0f))
    val uv0 = arrayListOf(Vector2(0f, 0f), Vector2(1f, 0f), Vector2(0f, 1f), Vector2(1f, 1f))
    return MeshModel(positions, arrayListOf(0, 2, 1, 1, 2, 3), normals, null, uv0, null)
}

private val OUTLINE_COLOR = Color4(1f, 0.82f, 0.25f, 1f)
private val FRONT_COLOR = Color4(0.9f, 0.2f, 0.15f, 1f)
private const val OUTLINE_RADIUS_M = 0.004f
private const val FRONT_RADIUS_M = 0.007f
/** Just above the table top, so the bars are not hidden in it. */
private const val OUTLINE_LIFT_M = 0.005f

private fun closestOnSegment(a: Pair<Float, Float>, b: Pair<Float, Float>, x: Float, z: Float): Pair<Float, Float> {
    val ex = b.first - a.first
    val ez = b.second - a.second
    val l2 = ex * ex + ez * ez
    if (l2 < 1e-8f) return a
    val t = (((x - a.first) * ex + (z - a.second) * ez) / l2).coerceIn(0f, 1f)
    return Pair(a.first + ex * t, a.second + ez * t)
}

/** Convex hull (monotone chain), counter-clockwise. */
private fun convexHull(points: List<Pair<Float, Float>>): List<Pair<Float, Float>> {
    val p = points.distinct().sortedWith(compareBy({ it.first }, { it.second }))
    if (p.size < 3) return p
    fun cross(o: Pair<Float, Float>, a: Pair<Float, Float>, b: Pair<Float, Float>) =
        (a.first - o.first) * (b.second - o.second) - (a.second - o.second) * (b.first - o.first)
    val lower = mutableListOf<Pair<Float, Float>>()
    for (pt in p) {
        while (lower.size >= 2 && cross(lower[lower.size - 2], lower.last(), pt) <= 0) lower.removeAt(lower.lastIndex)
        lower += pt
    }
    val upper = mutableListOf<Pair<Float, Float>>()
    for (pt in p.asReversed()) {
        while (upper.size >= 2 && cross(upper[upper.size - 2], upper.last(), pt) <= 0) upper.removeAt(upper.lastIndex)
        upper += pt
    }
    return lower.dropLast(1) + upper.dropLast(1)
}

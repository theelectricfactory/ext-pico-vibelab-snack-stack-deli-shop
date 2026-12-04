package com.pico.theelectricfactory.vibelab.content

import android.os.SystemClock
import android.util.Log
import com.pico.spatial.ui.foundation.gesture.data.InteractionKind
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.tween
import androidx.compose.runtime.withFrameNanos
import com.pico.spatial.core.ecs.CollisionComponent
import com.pico.spatial.core.ecs.Entity
import com.pico.spatial.core.ecs.HoverEffectComponent
import com.pico.spatial.core.ecs.InteractableComponent
import com.pico.spatial.core.ecs.ModelComponent
import com.pico.spatial.core.ecs.TransformComponent
import com.pico.spatial.core.ecs.resource.BlendingMode
import com.pico.spatial.core.ecs.resource.MeshResource
import com.pico.spatial.core.ecs.resource.PhysicsMaterialResource
import com.pico.spatial.core.ecs.resource.ShaderGraphMaterial
import com.pico.spatial.core.ecs.resource.ShapeResource
import com.pico.spatial.core.ecs.resource.UnlitMaterial
import com.pico.spatial.core.math.Color3
import com.pico.spatial.core.math.Color4
import com.pico.spatial.core.math.Quat
import com.pico.spatial.core.math.Vector3
import com.pico.theelectricfactory.vibelab.game.Action
import com.pico.theelectricfactory.vibelab.game.GameEvent
import com.pico.theelectricfactory.vibelab.game.GameState
import com.pico.theelectricfactory.vibelab.game.Ingredient
import com.pico.theelectricfactory.vibelab.game.OrderExit
import com.pico.theelectricfactory.vibelab.game.Phase
import com.pico.theelectricfactory.vibelab.game.SHUFFLE_WARN_SEC
import com.pico.theelectricfactory.vibelab.game.Tip
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.hypot
import kotlin.math.max
import kotlin.math.sin
import kotlin.math.sqrt
import kotlin.random.Random
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock

private const val TAG = "CounterScene"

/**
 * The 3D counter: the Spatial Editor scene (`MyScene`) made playable. It owns every 3D entity of the
 * game and drives them from its own coroutine scope — never from recomposition.
 *
 * - **Trays → board.** Pinching a slot or piece in the tray, the bread basket or a bread slice spawns a fresh copy
 *   of that ingredient, which follows the hand. Released inside the drop area above the board it is
 *   offered to the game: if it is the next step it slides into place on the stack, otherwise (or if
 *   released anywhere else) it flies back to its tray and vanishes.
 * - **Sauce.** Each sauce's bottle itself follows the hand; released on the marker as the right sauce, it
 *   turns over, draws a circle, the sauce layer appears and the bottle goes home.
 * - **Bell.** Tapping the bell rings it.
 * - **Marker.** A [DropMarker] at the height of the next layer while the 1st order is unfinished; it
 *   reacts while a held ingredient is inside the drop area (which is wider than the marker).
 * - **Stack.** Mirrors each board order's [Order.built]: a served sandwich lifts away, a lost one
 *   shrinks away.
 * - **Two boards** ([Shift.boards] = 2): `Double_Board` stands in for the cutting board, with a spot
 *   for each sandwich — the 1st order's on the right, the 2nd's on the left. Each spot has its own
 *   marker; a piece goes to the spot nearest the hand. When the right one leaves, the left
 *   sandwich slides over to the right.
 *
 * Scene nodes are found by name ([NodeNames]) — renaming them in the Editor breaks this class.
 *
 * @param root the loaded scene; every position here is in its space (meters).
 * @param pxToMeters converts a spatial gesture distance (px) to meters.
 */
internal class CounterScene(
    private val root: Entity,
    private val scope: CoroutineScope,
    private val dispatch: (Action) -> List<GameEvent>,
    private val pxToMeters: (Float) -> Float,
    /** Where a served sandwich flies to (the takings panel), in [root]'s space; read when it is served. */
    private val servedTarget: () -> Vector3,
    /** Where a lost order's sandwich (bell rung too early) flies off to (up and to the left), in [root]'s space. */
    private val lostTarget: () -> Vector3,
    /**
     * Called when a served sandwich reaches the takings panel (at once if it had nothing to fly),
     * with what it paid.
     */
    private val onServedArrived: (amount: Int) -> Unit,
    /** The effects' shader graph instances, loaded with the scene ([FxMaterials.load]). */
    fx: Map<String, List<ShaderGraphMaterial>> = emptyMap(),
    /** A second instance of the drop marker's Halo graph, for the left board's marker. */
    extraHalo: ShaderGraphMaterial? = null,
    /** The player's eyes in [root]'s space, or null until tracked: trails turn to face them. */
    private val viewer: () -> Vector3? = { null },
    /** The counter's sounds, from where they happen (null: silent). */
    private val sfx: SpatialSfx? = null,
) {
    /** Where an ingredient comes from: what to pinch, what to copy, and where it goes back to. */
    private class Source(
        /** What it gives. A tray slot's changes while the trays are shuffled. */
        var ingredient: Ingredient,
        /** The tray, basket or bottle that is pinched. */
        val grab: Entity,
        /** The model copied for every new piece (null: the bottle itself moves, sauces). */
        var template: Entity?,
        /** Where a piece appears and flies back to. */
        var home: Vector3,
        /** For a sauce: its bottle, which itself moves. */
        val bottle: Bottle? = null,
        /** In the large tray's extra row: only live while that tray is on the counter. */
        val extra: Boolean = false,
        /** The tray item this belongs to. */
        val item: TrayItem? = null,
    )

    /**
     * One ingredient in a tray: its pieces gathered in a [group] that carries the hover area (the
     * whole slot), so hovering anywhere on the slot lights up the pieces, not the tray.
     */
    private class TrayItem(
        val ingredient: Ingredient,
        val group: Entity,
        /** The group's place in its parent's space (the slot's centre), for the shuffle to come back to. */
        val rest: Vector3,
        val extra: Boolean,
        val template: Entity,
        /** Where a piece of it appears and flies back to (above its slot), in root space. */
        val home: Vector3,
    )

    /**
     * A sauce bottle, re-parented to the root; [home] and [homeRotation] are in root space. [tip] is
     * where its nozzle is, from its pivot, standing at home (root space): the top of its bounds.
     */
    private class Bottle(val entity: Entity, val home: Vector3, val homeRotation: Quat, val height: Float, val tip: Vector3)

    /** One slice on the board. [entity] is null for an ingredient with no 3D model yet. */
    private class Layer(val entity: Entity?, val thickness: Float)

    /**
     * A place on the board where a sandwich is built: its centre (on the board's top) and the
     * board's top height, with its own marker.
     */
    private class Spot(var centre: Vector3, var top: Float, val marker: DropMarker)

    private class Held(
        /** The hand (pointer) that holds it. */
        val hand: Long,
        val source: Source,
        /** The new piece, or the bottle for a sauce. */
        val entity: Entity,
        /** Where the hand has it: decides the drop area. */
        var position: Vector3,
        /** Its rotation at rest; the drag tilt is applied on top. */
        val baseRotation: Quat,
        /** Taken from the tray's front row: its drop area sits [DROP_FRONT_ROW_SHIFT_M] nearer the player. */
        val fromFrontRow: Boolean = false,
    ) {
        /** What it is: read once, as a shuffled slot may give something else later. */
        val ingredient: Ingredient = source.ingredient

        /** Where it is drawn: follows [position] on a spring, lifted by the hand's speed. */
        var shown: Vector3 = position
        var velocity: Vector3 = Vector3.ZERO
        var lift: Float = 0f
        /** 0 → 1 as the piece turns its face toward the player after being picked up. */
        var faceUser: Float = 0f
        var follow: Job? = null
        /** Its trail, while it is held. */
        var trail: TrailFx.Handle? = null
        /**
         * The hand's moves since the last frame (gesture px), applied once a frame by the follow
         * loop: pointer events come faster than frames, so converting each one and testing the drop
         * area on its own would be wasted work.
         */
        val pending = floatArrayOf(0f, 0f, 0f)
        /** Whether the pinch is from a distance (see [onDrag]). */
        var far = false
        /** How far its lowest point hangs below its centre while held (tilt included): keeps it out of the board and table. */
        var below = 0f
    }

    private val sources = mutableListOf<Source>()
    /** The bread slice copied for every new slice: drawn [BREAD_THICKNESS] times thicker. */
    private var breadTemplate: Entity? = null
    /** Everything given an [InteractableComponent], for [setInteractive]. */
    private val interactables = mutableListOf<Entity>()
    private var interactive = true
    private val trayItems = mutableListOf<TrayItem>()
    /** The seed of the shuffle the trays are in, or null when they are in their places. */
    private var shuffledWith: Int? = null
    private var shuffleJob: Job? = null
    /** A shuffle has been announced: the trays shake until it starts. */
    private var shuffleWarned = false
    private var shakeJob: Job? = null
    private var breadBasket: Entity? = null
    private var pulsing: Entity? = null
    private var pulseBase: Vector3? = null
    private var pulseJob: Job? = null
    private var largeTray: Entity? = null
    private var smallTrayBody: Entity? = null
    /** The large tray (with its back row) is on the counter. */
    private var thirdRow = false
    private val sauceLayers = mutableMapOf<Ingredient, Entity>()
    private var bell: Entity? = null
    /** The cutting board's one spot (centre, top), and the double board's right and left spots. */
    private var singleSpot = Vector3.ZERO to 0f
    private var doubleSpots = listOf(Vector3.ZERO to 0f, Vector3.ZERO to 0f)
    private var singleBoard: Entity? = null
    /** The double board (`Double_Board`), or null: the two spots then sit either side of the cutting board's. */
    private var doubleBoard: Entity? = null
    /** How many boards are in play: 1, or 2 in shifts with two. */
    private var boards = 1
    /** [0]: the right spot (the 1st order, the only one with one board); [1]: the left one. */
    private val spots: List<Spot>
    private val boardCenter: Vector3
        get() = spots[0].centre
    private val boardTop: Float
        get() = spots[0].top
    /** Width of a bread slice at [INGREDIENT_SCALE]: sizes the fallback sauce disc and the marker. */
    private var layerWidth = 0.09f

    /** Each board order's sandwich, by order id. */
    private val stacks = mutableMapOf<Int, MutableList<Layer>>()
    /** Which spot each order's sandwich stands on, by order id. */
    private val drawnOn = mutableMapOf<Int, Int>()
    /** What each hand holds, by pointer: one piece (or bottle) per hand, both hands at once. */
    private val held = mutableMapOf<Long, Held>()
    /** Bottles that cannot be picked up: in a hand, pouring, or on their way home. */
    private val bottlesInUse = mutableSetOf<Bottle>()
    /**
     * One thing reaches the stack at a time: a pour adds its layer partway through, so a piece let
     * go meanwhile waits for it, and lands on top of the sauce.
     */
    private val stackLock = Mutex()
    private var state = GameState()

    /** The wave a layer sends out across the sandwich as it lands (and, smaller, a pick-up). */
    private val landingFx: LandingBurst
    /** The soft burst: the lost order's implosion and the served sandwich's arrival. */
    private val glowBurst: LandingBurst
    /** The ribbon behind a held piece, and behind a sandwich in the air. */
    private val trailFx: TrailFx
    /** The walk-out's poof on every layer. */
    private val puffFx: PuffFx
    /** The sauce pouring from the bottle's nozzle. */
    private val streamFx: StreamFx
    /** The confetti when a shift is passed. */
    private val confetti: ConfettiFx
    /** The table top: its middle (root space) and its size across (X) and deep (Z). */
    private val tableTop: Vector3
    private val tableSize: Vector3
    /** The coin jar by the till: it celebrates a fast serve. Null without `Coin_Jar` in the scene. */
    private var tipJar: TipJar? = null

    /**
     * Every shader graph instance the game draws (the markers', the tip jar's, every effect's and the
     * real table's overlay), named for the log: [ShaderWarmUp] draws each once before play.
     */
    val shaderGraphs: List<Pair<String, ShaderGraphMaterial>>

    init {
        scanScene()
        val halo = MarkerMaterials.scan(root)
        if (extraHalo == null) Log.w(TAG, "No second Halo instance: the left board's marker mirrors the right one's")
        spots = listOf(halo, extraHalo ?: halo).map { m ->
            val marker = DropMarker(root, layerWidth * 0.62f, m).also { it.start(scope) }
            Spot(singleSpot.first, singleSpot.second, marker)
        }
        setBoards(1)
        val jarGlow = JarMaterials.scan(root)
        tipJar = TipJar.create(root, jarGlow)
        shaderGraphs =
            listOfNotNull(
                halo?.let { MarkerMaterials.CARRIER to it },
                extraHalo?.let { "${MarkerMaterials.CARRIER} (left)" to it },
                jarGlow?.let { JarMaterials.CARRIER to it },
            ) + fx.flatMap { (name, instances) -> instances.mapIndexed { i, m -> "$name#$i" to m } }
        val bank = FxBank(root, fx)
        landingFx = LandingBurst(root, layerWidth * LAND_REACH, bank)
        glowBurst = LandingBurst(root, layerWidth * LAND_REACH, bank, LandingBurst.GLOW)
        trailFx = TrailFx(root, bank)
        puffFx = PuffFx(root, bank)
        streamFx = StreamFx(root, bank)
        val table = root.findEntity(NodeNames.TABLE)?.getVisualBounds(root)?.takeIf { it.size.x > 0.1f && it.size.z > 0.1f }
        tableTop = if (table != null) Vector3(table.center.x, table.max.y, table.center.z) else Vector3(boardCenter.x, boardTop - 0.02f, boardCenter.z)
        tableSize = if (table != null) table.size else Vector3(CounterFrame.WIDTH_M, 0f, CounterFrame.DEPTH_M)
        confetti = ConfettiFx(root, bank)
        // On a real table only (setVirtualTable).
        root.findEntity(NodeNames.TABLE_SHADOW)?.enabled = false
    }

    // -----------------------------------------------------------------------------------------
    // Scene lookup
    // -----------------------------------------------------------------------------------------

    private fun scanScene() {
        root.findEntity(NodeNames.BOARD)?.let { board ->
            singleBoard = board
            val b = board.getVisualBounds(root)
            // The board's bounds include its handle (off to one side): centre on the paper instead.
            val surface = (board.findEntity(NodeNames.BOARD_SURFACE) ?: board).getVisualBounds(root).center
            singleSpot = Vector3(surface.x, b.center.y, surface.z) + STACK_OFFSET to b.max.y
        } ?: Log.w(TAG, "No ${NodeNames.BOARD} in the scene")
        scanDoubleBoard()

        val nodes = root.breadthFirst()
        scanTrays(nodes)
        scanBread()

        // Sauce bottles ("<Sauce>_Bottle") move themselves: each is re-parented to the root so it
        // moves in root space.
        for (b in nodes) {
            val sauce = ingredientNamed(b.getName().removeSuffixOrNull(NodeNames.BOTTLE_SUFFIX) ?: continue) ?: continue
            if (!sauce.isSauce || sources.any { it.ingredient == sauce }) continue
            val home = b.convertPositionTo(Vector3.ZERO, root)
            val rotation = b.convertRotationTo(Quat.identity(), root)
            val size = b.getVisualBounds(root).size
            val scale = b.transform?.scaleVector ?: Vector3(1f)
            b.setParent(root)
            b.transform?.apply {
                position = home
                quaternion = rotation
                scaleVector = scale
            }
            // Its parents were scaled: keep the size it had on the counter.
            val now = b.getVisualBounds(root).size.y
            if (now > 1e-5f) b.transform?.scaleVector = scale * (size.y / now)
            val standing = b.getVisualBounds(root)
            val tip = Vector3(standing.center.x, standing.max.y, standing.center.z) - home
            val bottle = Bottle(b, home, rotation, size.y, tip)
            sources += Source(sauce, b, null, home, bottle)
            makeGrabbable(b)
        }
        // Sauce layers ("<Sauce>_Stack", in an invisible group), copied when poured.
        for (e in nodes) {
            val sauce = ingredientNamed(e.getName().removeSuffixOrNull(NodeNames.LAYER_SUFFIX) ?: continue) ?: continue
            if (sauce.isSauce) sauceLayers.putIfAbsent(sauce, e)
        }

        root.findEntity(NodeNames.BELL)?.let {
            bell = it
            makeGrabbable(it)
        }
    }

    /**
     * The double board ([NodeNames.DOUBLE_BOARD], hidden in the Editor) and its two spots
     * ([NodeNames.DOUBLE_SPOT_RIGHT], [NodeNames.DOUBLE_SPOT_LEFT]: a mesh on the board, or an empty
     * node, at each sandwich's centre). Without it the spots stand either side of the cutting board's.
     */
    private fun scanDoubleBoard() {
        val board = root.findEntity(NodeNames.DOUBLE_BOARD)
        if (board == null) {
            val (centre, top) = singleSpot
            val side = Vector3(DOUBLE_FALLBACK_HALF_GAP_M, 0f, 0f)
            doubleSpots = listOf(centre + side to top, centre - side to top)
            return
        }
        // Shown while it is measured (bounds need it on), then per shift.
        board.enabled = true
        val top = board.getVisualBounds(root).max.y
        fun spot(name: String, fallback: Vector3): Pair<Vector3, Float> {
            val e = board.findEntity(name) ?: run {
                Log.w(TAG, "No $name in ${NodeNames.DOUBLE_BOARD}")
                return fallback to top
            }
            val b = e.getVisualBounds(root)
            val c = if (b.size.x > 1e-4f || b.size.z > 1e-4f) b.center else e.convertPositionTo(Vector3.ZERO, root)
            return Vector3(c.x, b.center.y, c.z) to top
        }
        val middle = board.getVisualBounds(root).center
        val side = Vector3(DOUBLE_FALLBACK_HALF_GAP_M, 0f, 0f)
        val (right, left) = spot(NodeNames.DOUBLE_SPOT_RIGHT, middle + side) to spot(NodeNames.DOUBLE_SPOT_LEFT, middle - side)
        // Each spot moves DOUBLE_SPREAD_M away from the other, along the line between them.
        val apart = (right.first - left.first).let { d -> if (d.length() > 1e-4f) d.normalized() else Vector3(1f, 0f, 0f) }
        doubleSpots = listOf(right.first + apart * DOUBLE_SPREAD_M to right.second, left.first - apart * DOUBLE_SPREAD_M to left.second)
        board.enabled = false
        doubleBoard = board
    }

    /**
     * The ingredient trays: the small one ([NodeNames.TRAY_SMALL], two rows) is always there; the
     * large one ([NodeNames.TRAY_LARGE]) adds a back row and its 3-row body replaces the small
     * tray's body in shifts with the third row ([setThirdRow]).
     */
    private fun scanTrays(nodes: List<Entity>) {
        val small = nodes.firstOrNull { it.getName() == NodeNames.TRAY_SMALL }
        if (small == null) Log.w(TAG, "No ${NodeNames.TRAY_SMALL} in the scene")
        else {
            smallTrayBody = small.getChildren().firstOrNull { it.getName() == NodeNames.TRAY_SMALL_BODY }
            scanTray(small, extra = false)
        }
        largeTray = nodes.firstOrNull { it.getName() == NodeNames.TRAY_LARGE }?.also { large ->
            // Hidden in the Editor: shown while it is measured, then per shift.
            large.enabled = true
            scanTray(large, extra = true)
            large.enabled = thirdRow
        }
    }

    /**
     * One tray: each ingredient has a slot ("<Ingredient>_Slot") and the pieces lying in it
     * ("<Ingredient>_Tray", "<Ingredient>_Tray_2"). Pinching the slot or a piece gives a new piece,
     * copied from "<Ingredient>_Tray".
     */
    private fun scanTray(tray: Entity, extra: Boolean) {
        val slots = mutableMapOf<Ingredient, Entity>()
        val pieces = mutableMapOf<Ingredient, MutableList<Entity>>()
        for (e in tray.breadthFirst()) {
            val name = e.getName()
            name.removeSuffixOrNull(NodeNames.SLOT_SUFFIX)?.let { base ->
                ingredientNamed(base)?.let { slots.putIfAbsent(it, e) }
            }
            NodeNames.PIECE_SUFFIXES.firstNotNullOfOrNull { name.removeSuffixOrNull(it) }?.let { base ->
                ingredientNamed(base)?.let { pieces.getOrPut(it) { mutableListOf() } += e }
            }
        }
        for ((ingredient, found) in pieces) {
            if (ingredient == Ingredient.BREAD || ingredient.isSauce) continue
            // "<X>_Tray" is the template; pieces come shallowest first.
            val template = found.firstOrNull { it.getName().endsWith(NodeNames.PIECE_SUFFIXES.first()) } ?: found.first()
            val slot = slots[ingredient]
            val home = (slot ?: template).boxIn(root).center + Vector3(0f, 0.02f, 0f)
            val parent = found.first().getParent() ?: continue
            val group = hoverGroup(parent, found, listOfNotNull(slot) + found, around = slot ?: template)
            val item = TrayItem(ingredient, group, group.transform?.position ?: Vector3.ZERO, extra, template, home)
            trayItems += item
            sources += Source(ingredient, group, template, home, extra = extra, item = item)
        }
        slots.keys.filter { it !in pieces }.forEach { Log.w(TAG, "Slot for $it has no pieces in it") }
    }

    /** An axis-aligned box, in some entity's space. */
    private class Box(val min: Vector3, val max: Vector3) {
        val center get() = (min + max) * 0.5f
    }

    /**
     * Where this entity is, as a box in [space]'s axes: its visual bounds, or for an empty tray slot
     * (the model draws all the slots as one mesh, `Tray_Slots_Merged`, and keeps each
     * "<Ingredient>_Slot" only as a point at its centre) a slot-sized box around that point.
     */
    private fun Entity.boxIn(space: Entity): Box {
        if (getChildren().isNotEmpty() || !getName().endsWith(NodeNames.SLOT_SUFFIX)) {
            val b = getVisualBounds(space)
            return Box(b.min, b.max)
        }
        val h = SLOT_HALF_SIZE
        val corners = listOf(-1f, 1f).flatMap { x -> listOf(-1f, 1f).flatMap { y -> listOf(-1f, 1f).map { z ->
            convertPositionTo(Vector3(x * h.x, y * h.y, z * h.z), space)
        } } }
        return Box(
            Vector3(corners.minOf { it.x }, corners.minOf { it.y }, corners.minOf { it.z }),
            Vector3(corners.maxOf { it.x }, corners.maxOf { it.y }, corners.maxOf { it.z }),
        )
    }

    /** Bread: the slices ("Bread_1"…) in the basket; the first is the template. Basket and slices can be pinched. */
    private fun scanBread() {
        val basket = root.findEntity(NodeNames.BREAD_BASKET)?.also { breadBasket = it } ?: run {
            Log.w(TAG, "No ${NodeNames.BREAD_BASKET} in the scene")
            return
        }
        val slices = basket.getChildren().filter { NodeNames.BREAD_SLICE.matches(it.getName()) }.sortedBy { it.getName() }
        val bread = slices.firstOrNull() ?: run {
            Log.w(TAG, "No bread slices in ${NodeNames.BREAD_BASKET}")
            return
        }
        breadTemplate = bread
        copyFlat(bread)?.let { probe ->
            layerWidth = widthOf(probe.getVisualBounds(root).size)
            probe.destroy()
        }
        val home = bread.getVisualBounds(root).center + Vector3(0f, 0.03f, 0f)
        // Hovering the basket or any slice lights up all the slices (not the basket). The basket
        // stands just in front of the cheese: its area loses its back part, so a ray aimed at the
        // cheese over the basket reaches the cheese.
        val group = hoverGroup(basket, slices, listOf(basket) + slices, around = basket, trimBack = BREAD_HOVER_BACK_TRIM)
        sources += Source(Ingredient.BREAD, group, bread, home)
    }

    /**
     * Gathers [pieces] (children of [parent]) under a new group centred on [around], whose hover
     * area is a box covering all of [covered]. The group is what gets pinched and lit on hover, so
     * only the pieces light up — not the tray or basket they lie in, which keep no hover of their own.
     * [trimBack] (0–1) takes that share of the box off its far side, away from the player.
     */
    private fun hoverGroup(parent: Entity, pieces: List<Entity>, covered: List<Entity>, around: Entity, trimBack: Float = 0f): Entity {
        val centre = around.boxIn(parent).center
        val group = Entity().apply {
            if (components[TransformComponent::class.java] == null) components.set(TransformComponent())
            components[TransformComponent::class.java]?.position = centre
        }
        parent.addChild(group)
        for (piece in pieces) {
            val t = piece.transform ?: continue
            val (position, rotation, scale) = Triple(t.position, t.quaternion, t.scaleVector)
            piece.setParent(group)
            piece.transform?.apply {
                this.position = position - centre
                quaternion = rotation
                scaleVector = scale
            }
        }
        // A box around the centre reaching every covered thing, a little generous.
        var half = Vector3.ZERO
        for (e in covered) {
            val b = e.boxIn(parent)
            half = Vector3(
                max(half.x, max(kotlin.math.abs(b.min.x - centre.x), kotlin.math.abs(b.max.x - centre.x))),
                max(half.y, max(kotlin.math.abs(b.min.y - centre.y), kotlin.math.abs(b.max.y - centre.y))),
                max(half.z, max(kotlin.math.abs(b.min.z - centre.z), kotlin.math.abs(b.max.z - centre.z))),
            )
        }
        group.components.set(CollisionComponent(listOf(hoverBox(parent, half * (2f * HOVER_MARGIN), trimBack)), PhysicsMaterialResource()))
        group.components.set(InteractableComponent())
        group.components.set(HoverEffectComponent())
        interactables += group
        return group
    }

    /**
     * A box of [size] (in [parent]'s axes) centred on the group, less [trimBack] of it on the side
     * facing away from the player (the scene's −Z, along whichever of [parent]'s axes points most that way).
     */
    private fun hoverBox(parent: Entity, size: Vector3, trimBack: Float): ShapeResource {
        if (trimBack <= 0f) return ShapeResource.createBox(size)
        val away = parent.convertPositionFrom(Vector3(0f, 0f, -1f), root) - parent.convertPositionFrom(Vector3.ZERO, root)
        val ax = kotlin.math.abs(away.x)
        val ay = kotlin.math.abs(away.y)
        val az = kotlin.math.abs(away.z)
        val cut: Float
        val trimmed: Vector3
        val shift: Vector3
        when {
            ax >= ay && ax >= az -> {
                cut = size.x * trimBack
                trimmed = Vector3(size.x - cut, size.y, size.z)
                shift = Vector3(-kotlin.math.sign(away.x) * cut / 2f, 0f, 0f)
            }
            ay >= az -> {
                cut = size.y * trimBack
                trimmed = Vector3(size.x, size.y - cut, size.z)
                shift = Vector3(0f, -kotlin.math.sign(away.y) * cut / 2f, 0f)
            }
            else -> {
                cut = size.z * trimBack
                trimmed = Vector3(size.x, size.y, size.z - cut)
                shift = Vector3(0f, 0f, -kotlin.math.sign(away.z) * cut / 2f)
            }
        }
        return ShapeResource.createBox(trimmed).offsetByTranslation(shift)
    }

    // -----------------------------------------------------------------------------------------
    // Shuffle and tutorial highlight
    // -----------------------------------------------------------------------------------------

    /**
     * Swaps the trays around ([seed]) or puts them back (null): every ingredient's group (its
     * pieces and hover area) flies to another slot, so pinching there gives what now lies there.
     */
    private fun shuffleTrays(seed: Int?) {
        // Out, or back from a real shuffle (not the reset every other phase change does).
        if (seed != null) sfx?.play(Cue.SWAP_OUT, trayCentre())
        else if (shuffledWith != null) sfx?.play(Cue.SWAP_BACK, trayCentre())
        shuffledWith = seed
        shakeJob?.cancel()
        val items = trayItems.filter { !it.extra || thirdRow }
        // Where each item goes: item i lies in the slot of items[to[i]].
        val to = if (seed == null || items.size < 2) items.indices.toList() else derangement(items.size, Random(seed))
        val moves = mutableListOf<Triple<Entity, Vector3, Vector3>>()
        for ((i, item) in items.withIndex()) {
            val target = items[to[i]]
            val parent = item.group.getParent() ?: continue
            val inRoot = (target.group.getParent() ?: root).convertPositionTo(target.rest, root)
            val goal = parent.convertPositionFrom(inRoot, root)
            moves += Triple(item.group, item.group.transform?.position ?: goal, goal)
            // Its pieces now fly back to the new slot.
            for (src in sources) if (src.item === item) src.home = target.home
        }
        shuffleJob?.cancel()
        shuffleJob =
            scope.launch {
                animate(SHUFFLE_FLIGHT_MS) { t ->
                    val e = easeInOut(t)
                    val arc = SHUFFLE_ARC_M * 4f * e * (1f - e)
                    for ((piece, from, goal) in moves) piece.transform?.position = lerp(from, goal, e) + Vector3(0f, 0f, arc)
                }
            }
    }

    /** A shuffle is coming: every tray item shakes, harder and harder, until it starts. */
    private fun warnShuffle() {
        sfx?.play(Cue.RATTLE, trayCentre())
        val items = trayItems.filter { !it.extra || thirdRow }
        val bases = items.map { it.group to (it.group.transform?.position ?: it.rest) }
        val phases = items.map { Random.nextFloat() * 6.2831855f }
        shakeJob?.cancel()
        shakeJob = scope.launch {
            try {
                animate((SHUFFLE_WARN_SEC * 1000).toInt()) { t ->
                    val a = SHAKE_M * t * t
                    val w = SHAKE_RAD_PER_SEC * SHUFFLE_WARN_SEC * t
                    bases.forEachIndexed { i, (group, base) ->
                        val ph = phases[i]
                        // Sideways in the tray's plane (its +Z is up), with a little hop.
                        group.transform?.position = base + Vector3(a * sin(w + ph), a * cos(w * 1.3f + ph), a * 0.6f * abs(sin(w * 0.7f + ph)))
                    }
                }
            } finally {
                // Unless the shuffle has taken over, they settle back where they were.
                if (shuffledWith == null) bases.forEach { (group, base) -> group.transform?.position = base }
            }
        }
    }

    /**
     * What the tutorial points at for [tip]: the bread basket, the bell, the sauce's bottle, or the
     * tray of the filling to add next ([next]). While the guided sandwich is under way ([guiding])
     * with no tip up, it keeps pointing at whatever goes on next.
     */
    private fun focusOf(tip: Tip?, guiding: Boolean, next: Ingredient?): Entity? {
        fun source(i: Ingredient?) =
            when {
                i == null -> bell
                i == Ingredient.BREAD -> breadBasket
                i.isSauce -> sources.firstOrNull { it.ingredient == i && it.bottle != null }?.bottle?.entity
                else -> sources.firstOrNull { it.ingredient == i && it.item != null }?.item?.group
            }
        return when (tip) {
            Tip.BREAD_FIRST, Tip.BREAD_ON_TOP -> breadBasket
            Tip.BELL -> bell
            Tip.SAUCE, Tip.FILLINGS -> next?.let(::source)
            null -> if (guiding && stackOn(0)?.isNotEmpty() == true) source(next) else null
            else -> null
        }
    }

    /** The tutorial makes what it asks for breathe (see [focusOf]). */
    fun highlight(tip: Tip?, guiding: Boolean, next: Ingredient?) {
        val target = focusOf(tip, guiding, next)
        if (target == pulsing) return
        pulseJob?.cancel()
        pulsing?.let { e -> pulseBase?.let { e.transform?.scaleVector = it } }
        pulsing = target
        pulseBase = target?.transform?.scaleVector
        val base = pulseBase ?: return
        // Tray pieces are small: they swell more to be seen.
        val swell = if (trayItems.any { it.group == target }) PULSE_SCALE_TRAY else PULSE_SCALE
        pulseJob =
            scope.launch {
                val start = System.nanoTime()
                while (true) {
                    withFrameNanos { now ->
                        val t = (now - start) / 1e9f
                        val k = 1f + swell * (0.5f - 0.5f * cos(2f * PI.toFloat() * t / PULSE_PERIOD_SEC))
                        target?.transform?.scaleVector = base * k
                    }
                }
            }
    }

    /**
     * Where the thing [tip] points at stands (min and max corners of its bounds, at rest), in the
     * scene's space, for the tip to stand beside it. Null when it points at nothing in 3D.
     */
    fun focusBounds(tip: Tip, next: Ingredient?): Pair<Vector3, Vector3>? {
        val target = focusOf(tip, guiding = false, next = next) ?: return null
        val b = target.getVisualBounds(root)
        // Measured mid-pulse it would be a touch big: take it back to rest about its centre.
        val k = if (target == pulsing) (pulseBase?.x ?: 1f) / max(target.transform?.scaleVector?.x ?: 1f, 1e-4f) else 1f
        val half = (b.max - b.min) * (0.5f * k)
        return (b.center - half) to (b.center + half)
    }

    /**
     * Where a panel goes to sit on the cash register's screen (`CR_Screen`), in the scene's space:
     * just in front of it, facing the player's side, upright along the screen. Null without one.
     */
    fun tillScreenPose(): Pair<Vector3, Quat>? {
        // Looked up inside the register: the model also has a *material* called `CR_Screen`, which
        // comes first in the tree and is no screen at all (no geometry, at the origin).
        val screen = root.findEntity(NodeNames.CASH_REGISTER)?.findEntity(NodeNames.TILL_SCREEN) ?: return null
        // The screen is a thin slab: thin along its local Y, its up along local Z (the model is Z-up).
        // Its two big faces, measured in its own space and taken to the scene's (so any scale counts):
        // the panel goes in front of the one facing the player (+Z), not in front of the centre —
        // the slab is thicker than the offset, which would bury the figures inside it.
        val local = screen.getVisualBounds(screen)
        val faceA = screen.convertPositionTo(Vector3(local.center.x, local.max.y, local.center.z), root)
        val faceB = screen.convertPositionTo(Vector3(local.center.x, local.min.y, local.center.z), root)
        val aFaces = faceA.z >= faceB.z
        val front = if (aFaces) faceA else faceB
        val back = if (aFaces) faceB else faceA
        val normal = (front - back).normalized()
        val q = screen.convertRotationTo(Quat.identity(), root)
        val upRaw = q.rotateVector(Vector3(0f, 0f, 1f))
        val up = (upRaw - normal * upRaw.dot(normal)).normalized()
        val right = up.cross(normal)
        return (front + normal * TILL_TEXT_OFFSET_M) to quatFromAxes(right, up, normal)
    }

    /** Shows or hides the virtual table itself (hidden when the counter stands on a real table). */
    fun setVirtualTable(visible: Boolean) {
        root.findEntity(NodeNames.TABLE)?.enabled = visible
        // The virtual table has the counter's shadows baked into it; a real one gets them from this.
        root.findEntity(NodeNames.TABLE_SHADOW)?.enabled = !visible
    }

    /** Puts the large tray (3-row body and back row) on the counter, or takes it away. */
    private fun setThirdRow(on: Boolean) {
        if (shuffledWith != null) shuffleTrays(null)
        thirdRow = on
        largeTray?.enabled = on
        smallTrayBody?.enabled = !on
    }

    /**
     * One board (the cutting board, one spot) or two (the double board, a right and a left spot).
     * The left spot's marker only shows with two.
     */
    private fun setBoards(n: Int) {
        boards = n.coerceIn(1, 2)
        val two = boards == 2
        doubleBoard?.let {
            it.enabled = two
            singleBoard?.enabled = !two
        }
        val places = if (two) doubleSpots else listOf(singleSpot, doubleSpots[1])
        spots.forEachIndexed { i, spot ->
            spot.centre = places[i].first
            spot.top = places[i].second
        }
    }

    private fun makeGrabbable(entity: Entity) {
        entity.createCollisionShapes(recursive = true)
        entity.forEachInTree { e ->
            if (e.components[CollisionComponent::class.java] != null) {
                e.components.set(InteractableComponent())
                e.components.set(HoverEffectComponent())
                interactables += e
            }
        }
    }

    /**
     * Whether the trays, bottles and bell take the pointer. Off while a menu or a big tip stands
     * over the counter: their hover areas sit between the player and that panel's lower buttons,
     * and would catch the ray first.
     */
    fun setInteractive(on: Boolean) {
        if (on == interactive) return
        interactive = on
        for (e in interactables) {
            if (on) e.components.set(InteractableComponent()) else e.components.remove(InteractableComponent::class.java)
        }
    }

    /** The grabbable source an entity (or one of its ancestors) belongs to. */
    private fun sourceOf(entity: Entity?): Source? {
        var e = entity
        while (e != null) {
            val hit = e
            sources.firstOrNull { it.grab == hit }?.let { return if (it.extra && !thirdRow) null else it }
            e = e.getParent()
        }
        return null
    }

    fun isGrabbable(entity: Entity): Boolean = sourceOf(entity) != null

    fun isBell(entity: Entity): Boolean {
        val b = bell ?: return false
        var e: Entity? = entity
        while (e != null) {
            if (e == b) return true
            e = e.getParent()
        }
        return false
    }

    // -----------------------------------------------------------------------------------------
    // Game state in
    // -----------------------------------------------------------------------------------------

    /** Called whenever the game state changes. */
    fun sync(newState: GameState) {
        val before = state
        state = newState
        if (state.phase != Phase.PLAYING) cancelDrags()

        // A sandwich whose order is gone from the boards: served, lost, walked out, or the shift
        // was left. A served order with nothing drawn still pays when "it lands".
        val onBoards = state.boardOrders.map { it.id }.toSet()
        // Taken before clearing: a sandwich being cleared lands (and pays) at the end of its toss,
        // so only one that was never drawn arrives straight away — once, not twice.
        val drawn = stacks.keys.toSet()
        for (id in drawn) {
            if (id in onBoards) continue
            clearStack(id, state.orders.firstOrNull { it.id == id }?.exit)
        }
        for (o in state.orders) {
            val served = o.exit as? OrderExit.Served ?: continue
            if (before.orders.firstOrNull { it.id == o.id }?.exit == null && o.id !in drawn) arrived(served)
        }

        if (state.shift.boards != boards) setBoards(state.shift.boards)
        // Each board order's sandwich: on its spot (sliding over if the order moved right), with any
        // layers that arrived without a drag dropping in from above.
        state.boardOrders.forEachIndexed { spot, o ->
            val layers = stacks.getOrPut(o.id) { mutableListOf() }
            val was = drawnOn.put(o.id, spot)
            if (was != null && was != spot) slide(layers, was, spot)
            while (layers.size < o.built.size) spawnLayer(o.id, spot, o.built[layers.size], drop = true)
        }

        if (state.shift.thirdRow != thirdRow) setThirdRow(state.shift.thirdRow)
        // The trays stay swapped through a pause; any other phase puts them back.
        val coming = state.phase == Phase.PLAYING && state.shuffleComing
        if (coming && !shuffleWarned) warnShuffle()
        shuffleWarned = coming
        val shuffle = if ((state.phase == Phase.PLAYING || state.phase == Phase.PAUSED) && state.shuffling) state.shuffleSeed else null
        if (shuffle != shuffledWith) shuffleTrays(shuffle)

        spots.forEachIndexed { i, spot ->
            val o = state.boardOrders.getOrNull(i)
            val on = state.phase == Phase.PLAYING && o?.nextNeeded != null
            // How far up the sandwich the next layer is: the marker's colour climbs with it.
            val steps = o?.recipe?.steps?.size ?: 0
            val progress = if (o != null && steps > 1) o.built.size.toFloat() / (steps - 1) else 0f
            spot.marker.show(on, markerPosition(i), progress)
        }

    }

    /** One-shot game events: a passed shift's confetti; a wrong ingredient's bonk on the board. */
    fun onEvent(event: GameEvent) {
        if (event is GameEvent.ShiftEnded && event.passed) shiftPassedEffect()
        if (event is GameEvent.Wrong) sfx?.play(Cue.WRONG, markerPosition(drawnOn[event.orderId] ?: 0))

    }

    /** A shift is passed: confetti shoots up from both ends of the counter's front edge. */
    private fun shiftPassedEffect() {
        val front = tableTop.z + tableSize.z * 0.5f - CONFETTI_IN_M
        val half = tableSize.x * 0.5f - CONFETTI_IN_M
        val spots = listOf(Vector3(tableTop.x - half, tableTop.y + 0.02f, front), Vector3(tableTop.x + half, tableTop.y + 0.02f, front))
        confetti.play(scope, spots, tableTop - Vector3(0f, 0f, tableSize.z * 0.5f), tableTop.y + 0.003f, CONFETTI_TINT)
        spots.forEach { sfx?.play(Cue.POPPER, it) }
    }

    // -----------------------------------------------------------------------------------------
    // Gestures in
    // -----------------------------------------------------------------------------------------

    /**
     * [hand] pinched [target]: it takes a new piece from that tray (or the sauce's bottle). False
     * when there is nothing to take — that hand already holds something, the bottle is in use, or
     * the game is not being played.
     */
    fun onDragStart(hand: Long, target: Entity?, kind: InteractionKind): Boolean {
        if (hand in held || state.phase != Phase.PLAYING) return false
        val source = sourceOf(target) ?: return false
        if (source.template == null) {
            val b = source.bottle ?: return false
            if (b in bottlesInUse) return false
            bottlesInUse += b
            grab(Held(hand, source, b.entity, b.home, b.homeRotation), kind)
            return true
        }
        val template = source.template ?: return false
        val piece = copyFlat(template) ?: return false
        piece.transform?.position = source.home
        val frontRow = source.item != null && isFrontRow(source.home)
        grab(Held(hand, source, piece, source.home, piece.transform?.quaternion ?: Quat.identity(), frontRow), kind)
        val full = piece.transform?.scaleVector ?: return true
        scope.launch { animate(140) { t -> piece.transform?.scaleVector = full * (0.6f + 0.4f * easeOutBack(t)) } }
        return true

    }

    private fun grab(h: Held, kind: InteractionKind) {
        h.far = kind != InteractionKind.DirectPinch
        if (h.source.template != null) {
            // Lying flat: half its thickness; tipped toward the player and banked, its edge dips by
            // up to half its width times the sine of the tilt.
            val size = h.entity.getVisualBounds(root).size
            val tilt = Math.toRadians((HOLD_TILT_DEG + MAX_TILT_DEG).toDouble())
            h.below = size.y / 2f + max(size.x, size.z) / 2f * kotlin.math.sin(tilt).toFloat()
        }
        held[h.hand] = h
        startFollow(h)
        pickUpEffects(h)
    }

    /**
     * [hand] moved by ([dx], [dy], [dz]) gesture px. [far]: a pinch from a distance (ray or gaze),
     * where the system stretches the hand's reach in depth — that part is scaled by
     * [FAR_DEPTH_GAIN] so pulling a piece toward you does not throw it past you. A pinch on the
     * piece itself ([far] false) follows the hand one to one.
     */
    fun onDrag(hand: Long, dx: Float, dy: Float, dz: Float, far: Boolean) {
        val h = held[hand] ?: return
        val size = pxToMeters(kotlin.math.sqrt(dx * dx + dy * dy + dz * dz))
        if (size > MAX_DRAG_STEP_M) {
            // One event moving this far is a jump of the pointer (e.g. from the hit point to the
            // hand), not the hand: dropping it keeps the piece from leaping.
            Log.w(TAG, "drag step of $size m ignored (hand $hand, far=$far)")
            return
        }
        h.far = far
        h.pending[0] += dx
        h.pending[1] += dy
        h.pending[2] += dz
    }

    /**
     * Applies the hand's moves gathered since the last frame to [Held.position]. Gesture space: +Y
     * down, so it flips; X and Z follow the room. The scene may be turned (on a real table the
     * whole layout is rotated), so the move is turned into the scene's own axes.
     */
    private fun applyPending(h: Held): Boolean {
        val (dx, dy, dz) = h.pending
        if (dx == 0f && dy == 0f && dz == 0f) return false
        h.pending.fill(0f)
        val inRoom = Vector3(pxToMeters(dx), -pxToMeters(dy), pxToMeters(dz))
        var step = root.convertPositionFrom(inRoom, null) - root.convertPositionFrom(Vector3.ZERO, null)
        if (h.far) step = scaleDepth(step, h.position, FAR_DEPTH_GAIN)
        h.position = h.position + step
        return true
    }

    /**
     * Scales the part of [step] along the line from the player to [at] (level, toward or away from
     * them) by [gain]; across and up/down stay as they are.
     */
    private fun scaleDepth(step: Vector3, at: Vector3, gain: Float): Vector3 {
        val eye = viewerOrDefault()
        val dx = at.x - eye.x
        val dz = at.z - eye.z
        val len = hypot(dx, dz)
        if (len < 1e-3f) return step
        val ax = dx / len
        val az = dz / len
        val along = step.x * ax + step.z * az
        val cut = along * (1f - gain)
        return Vector3(step.x - ax * cut, step.y, step.z - az * cut)
    }

    /** [hand] let go: on the marker it is offered to the game, anywhere else it goes home. */
    fun onDragEnd(hand: Long) {
        val h = held.remove(hand) ?: return
        applyPending(h)
        stopFollow(h)
        updateHot()
        val spot = dropTarget(h.position, h.dropShift)
        if (spot == null || state.phase != Phase.PLAYING) {
            sendHome(h)
            return
        }
        // The order it is for: if it moves board before the piece gets there (a pour ahead of it),
        // the piece follows it.
        val order = state.boardOrders.getOrNull(spot)?.id
        if (h.ingredient.isSauce) pour(h, order) else offer(h, order)
    }

    /** Every hand lets go and its piece goes home (the game stopped, or the gesture was lost). */
    fun cancelDrags() {
        if (held.isEmpty()) return
        val all = held.values.toList()
        held.clear()
        all.forEach {
            stopFollow(it)
            sendHome(it)
        }
        updateHot()
    }

    /** A spot's marker glows while either hand holds something inside its drop area. */
    private fun updateHot() {
        val targets = held.values.map { dropTarget(it.position, it.dropShift) }
        spots.forEachIndexed { i, spot ->
            val hot = i in targets
            spot.marker.setHot(hot)
        }
    }

    /** How far toward the player a held piece's drop area is moved: only for the tray's front row. */
    private val Held.dropShift: Float get() = if (fromFrontRow) DROP_FRONT_ROW_SHIFT_M else 0f

    /** The tray's front row (nearest the player), where the trays are now: z of its slots, in root space. */
    private val frontRowZ: Float? by lazy { trayItems.maxOfOrNull { it.home.z } }

    /** Whether [home] (a tray slot's, where it is now) is in the tray's front row. */
    private fun isFrontRow(home: Vector3): Boolean {
        val z = frontRowZ ?: return false
        return home.z >= z - FRONT_ROW_TOLERANCE_M
    }

    /**
     * While held, the drawn piece trails the hand on a critically damped spring, rises with the
     * hand's horizontal speed (a toss: fast moves arc up, stopping lets it settle back to the hand)
     * and banks toward where it is going. The drop area still reads the hand's own position.
     */
    private fun startFollow(h: Held) {
        h.follow = scope.launch {
            val damping = 2f * kotlin.math.sqrt(FOLLOW_STIFFNESS)
            var last = 0L
            var lastHand = h.position
            while (true) {
                withFrameNanos { now ->
                    val dt = if (last == 0L) 0f else ((now - last) / 1e9f).coerceAtMost(0.05f)
                    last = now
                    if (applyPending(h)) updateHot()
                    if (dt <= 0f) return@withFrameNanos
                    // The hand's horizontal speed, smoothed into the lift.
                    val hand = h.position
                    val moved = hand - lastHand
                    lastHand = hand
                    val speed = hypot(moved.x, moved.z) / dt
                    val wanted = (speed * LIFT_PER_SPEED).coerceAtMost(MAX_LIFT_M)
                    val rate = if (wanted > h.lift) LIFT_RISE else LIFT_DECAY
                    h.lift += (wanted - h.lift) * (dt * rate).coerceAtMost(1f)
                    // Spring toward the (lifted) hand.
                    val target = hand + Vector3(0f, h.lift, 0f)
                    val accel = (target - h.shown) * FOLLOW_STIFFNESS - h.velocity * damping
                    h.velocity = h.velocity + accel * dt
                    h.shown = h.shown + h.velocity * dt
                    // Never into the board, a sandwich or the table: it rides on top of what is under it.
                    if (h.below > 0f) {
                        val floor = surfaceUnder(h.shown.x, h.shown.z) + h.below
                        if (h.shown.y < floor) {
                            h.shown = Vector3(h.shown.x, floor, h.shown.z)
                            if (h.velocity.y < 0f) h.velocity = Vector3(h.velocity.x, 0f, h.velocity.z)
                        }
                    }
                    // Bank toward the motion: tilt about the horizontal axis across the velocity.
                    val v = h.velocity
                    val horizontal = hypot(v.x, v.z)
                    val maxTilt = Math.toRadians(MAX_TILT_DEG.toDouble()).toFloat()
                    val tilt = (horizontal * TILT_PER_SPEED).coerceAtMost(maxTilt)
                    val bank =
                        if (horizontal > 1e-4f) Quat(Vector3(v.z / horizontal, 0f, -v.x / horizontal), tilt)
                        else Quat.identity()
                    // Ingredients (not the bottle) tip their top toward the player while held.
                    val toUser = if (h.source.template != null) HOLD_TILT_DEG else 0f
                    h.faceUser += (1f - h.faceUser) * (dt * HOLD_TILT_EASE).coerceAtMost(1f)
                    // About +X: the top (+Y) turns toward +Z, where the player stands.
                    val face = Quat(Vector3(1f, 0f, 0f), Math.toRadians((toUser * h.faceUser).toDouble()).toFloat())
                    val rotation = bank * face * h.baseRotation
                    h.entity.transform?.apply {
                        position = h.shown
                        quaternion = rotation
                    }
                }
            }
        }
    }

    /** Stops the follow loop and takes the tilt off, leaving the piece where it is drawn. */
    private fun stopFollow(h: Held) {
        h.follow?.cancel()
        h.follow = null
        h.trail?.release()
        h.trail = null
        h.entity.transform?.quaternion = h.baseRotation
    }

    /** When the bell last rang (uptime ms): a finger touching it twice in a jiggle rings once. */
    private var lastRing = 0L

    fun onTapBell() {
        if (state.phase != Phase.PLAYING) return
        val now = SystemClock.uptimeMillis()
        if (now - lastRing < BELL_COOLDOWN_MS) return
        lastRing = now
        bell?.let { sfx?.play(Cue.BELL, it.getVisualBounds(root).center) }
        dispatch(Action.RingBell)
        val b = bell ?: return
        val base = b.transform?.scaleVector ?: return
        scope.launch {
            animate(90) { t -> b.transform?.scaleVector = Vector3(base.x * (1 + 0.06f * t), base.y * (1 - 0.15f * t), base.z * (1 + 0.06f * t)) }
            animate(160) { t -> val k = 1 - easeOutBack(t); b.transform?.scaleVector = Vector3(base.x * (1 + 0.06f * k), base.y * (1 - 0.15f * k), base.z * (1 + 0.06f * k)) }
            b.transform?.scaleVector = base
        }

    }

    // -----------------------------------------------------------------------------------------
    // Dropping
    // -----------------------------------------------------------------------------------------

    /**
     * The spot whose drop area [p] is in, or null. The two boards' areas can overlap: the nearest
     * spot wins. [shift]: the area moved this far toward the player (a front-row piece).
     */
    private fun dropTarget(p: Vector3, shift: Float): Int? =
        (0 until boards)
            .map { it to markerPosition(it) }
            .filter { (_, m) ->
                val dx = p.x - m.x
                val dy = p.y - m.y
                val dz = p.z - m.z - shift
                dx * dx + dy * dy + dz * dz <= DROP_RADIUS_M * DROP_RADIUS_M
            }
            .minByOrNull { (_, m) -> hypot(p.x - m.x, p.z - m.z) }
            ?.first

    /** The board [order] is on now (0 right, 1 left), or null when it has left. */
    private fun spotOf(order: Int?): Int? = state.boardOrders.indexOfFirst { it.id == order }.takeIf { it >= 0 }

    /** Offers a held piece to the game for [order]'s sandwich: it lands on it, or goes back to its tray. */
    private fun offer(h: Held, order: Int?) {
        scope.launch { stackLock.withLock { place(h, order) } }
    }

    private fun place(h: Held, order: Int?) {
        val spot = spotOf(order)
        if (state.phase != Phase.PLAYING || spot == null) {
            sendHome(h)
            return
        }
        val added = dispatch(Action.AddIngredient(h.ingredient, spot)).filterIsInstance<GameEvent.Added>().firstOrNull()
        if (added == null) {
            sendHome(h)
            return
        }
        val layers = stacks.getOrPut(added.orderId) { mutableListOf() }
        drawnOn.putIfAbsent(added.orderId, spot)
        val thickness = h.entity.getVisualBounds(root).size.y
        val landing = landingSpot(spot, h.ingredient, thickness)
        val impact = landingImpact(spot, landing, thickness)
        layers += Layer(h.entity, thickness)
        val from = h.shown
        scope.launch {
            var hit = false
            animate(LAND_MS) { t ->
                h.entity.transform?.position = lerp(from, landing, easeOutBack(t, 1.2f))
                // easeOutBack(·, 1.2) first reaches the spot at t ≈ 0.45: the moment it touches down.
                if (!hit && t >= 0.45f) {
                    hit = true
                    impact()
                }
            }
        }

    }

    /** The sauce bottle turns over above [order]'s sandwich, draws a circle, and the sauce lands. */
    private fun pour(h: Held, order: Int?) {
        val b = h.entity
        val sauce = h.ingredient
        val bottle = h.source.bottle ?: return sendHome(h)
        scope.launch { stackLock.withLock { pourNow(h, b, sauce, bottle, order) } }
    }

    private suspend fun pourNow(h: Held, b: Entity, sauce: Ingredient, bottle: Bottle, order: Int?) {
        val spot = spotOf(order)
        if (state.phase != Phase.PLAYING || spot == null || state.nextNeeded(spot) != sauce) {
            // Wrong: the game counts the mistake.
            if (state.phase == Phase.PLAYING && spot != null) dispatch(Action.AddIngredient(sauce, spot))
            sendHome(h)
            return
        }
        run {
            val centre = spots[spot].centre
            val top = stackTop(spot)
            val tilt = { t: Float -> Quat(Vector3(0f, 0f, 1f), (PI * POUR_TILT * t).toFloat()) }
            // Turned over (not quite upside down), its nozzle is off to one side of its pivot: place
            // the bottle so the nozzle itself hangs over the middle of the stack, a little above it.
            val nozzleOffset = tilt(1f).rotateVector(bottle.tip)
            val over = Vector3(centre.x, top + NOZZLE_ABOVE_M, centre.z) - nozzleOffset
            val from = h.shown
            val upright = bottle.homeRotation
            val flip = { t: Float -> tilt(t) * upright }
            animate(260) { t ->
                val e = easeInOut(t)
                b.transform?.position = lerp(from, over, e)
                b.transform?.quaternion = flip(e)
            }
            var layerShown = false
            // The sauce falls straight down from the nozzle onto the stack.
            val nozzle = { (b.transform?.position ?: over) + nozzleOffset }
            sfx?.play(Cue.SQUEEZE, nozzle())
            val pour = streamFx.start(scope, nozzle, { nozzle().let { n -> Vector3(n.x, top, n.z) } }, ::viewerOrDefault, sauce.fxColor(), STREAM_WIDTH_M)
            animate(POUR_MS) { t ->
                val a = 2f * PI.toFloat() * t
                b.transform?.position = over + Vector3(POUR_CIRCLE_M * sin(a), 0f, POUR_CIRCLE_M * (cos(a) - 1f))
                if (!layerShown && t > 0.35f) {
                    layerShown = true
                    dispatch(Action.AddIngredient(sauce, spot)).filterIsInstance<GameEvent.Added>().firstOrNull()?.let {
                        spawnLayer(it.orderId, spot, sauce, drop = false)
                    }
                }
            }
            pour?.release()
            // The sauce is down: the stack is free again while the bottle goes home.
            scope.launch {
                animate(220) { t -> b.transform?.quaternion = flip(1f - easeInOut(t)) }
                animate(SEND_HOME_MS) { t -> b.transform?.position = lerp(over, bottle.home, easeInOut(t)) }
                b.transform?.quaternion = bottle.homeRotation
                bottlesInUse -= bottle
            }
        }
    }

    /** Back to where it came from: a copied piece shrinks away there, the bottle simply stands back. */
    private fun sendHome(h: Held) {
        if (held[h.hand] === h) held.remove(h.hand)
        val from = h.shown
        sfx?.play(Cue.SEND_BACK, from)
        scope.launch {
            val bottle = h.source.bottle
            if (bottle != null) {
                animate(SEND_HOME_MS) { t -> h.entity.transform?.position = lerp(from, bottle.home, easeInOut(t)) }
                h.entity.transform?.quaternion = bottle.homeRotation
                bottlesInUse -= bottle
            } else {
                val scale = h.entity.transform?.scaleVector ?: Vector3(1f)
                animate(SEND_HOME_MS) { t ->
                    // A little arc, so it flies over the tray's edges rather than through them.
                    h.entity.transform?.position = lerp(from, h.source.home, easeInOut(t)) + Vector3(0f, SEND_HOME_ARC_M * 4f * t * (1f - t), 0f)
                    if (t > 0.6f) h.entity.transform?.scaleVector = scale * (1f - (t - 0.6f) / 0.4f).coerceAtLeast(0.01f)
                }
                h.entity.destroy()
            }
        }

    }

    // -----------------------------------------------------------------------------------------
    // The stack
    // -----------------------------------------------------------------------------------------

    /** The sandwich standing on [spot] (0 right, 1 left), or null. */
    private fun stackOn(spot: Int): MutableList<Layer>? =
        drawnOn.entries.firstOrNull { it.value == spot }?.key?.let { stacks[it] }

    private fun stackTop(spot: Int): Float =
        spots[spot].top + (stackOn(spot)?.sumOf { it.thickness.toDouble() }?.toFloat() ?: 0f) * LAYER_OVERLAP

    /**
     * Where the next layer on [spot] settles: on top of its stack, a little off-centre at random (up
     * to [LAYER_MAX_OFFSET_M] each way across the board) — except bread, which always sits centred.
     */
    private fun landingSpot(spot: Int, ingredient: Ingredient, thickness: Float): Vector3 {
        val jitter = { if (ingredient == Ingredient.BREAD) 0f else (Random.nextFloat() * 2f - 1f) * LAYER_MAX_OFFSET_M }
        val c = spots[spot].centre
        return Vector3(c.x + jitter(), stackTop(spot) + thickness / 2f, c.z + jitter())
    }

    private fun markerPosition(spot: Int): Vector3 {
        val c = spots[spot].centre
        return Vector3(c.x, stackTop(spot) + MARKER_LIFT_M, c.z)
    }

    /**
     * The height of what lies under ([x], [z]) on the counter: a sandwich's top or the board's top
     * near a spot, else the table top over the table, else nothing (far below).
     */
    private fun surfaceUnder(x: Float, z: Float): Float {
        for (i in 0 until boards) {
            val c = spots[i].centre
            if (abs(x - c.x) <= BOARD_HALF_M && abs(z - c.z) <= BOARD_HALF_M) return stackTop(i)
        }
        val overTable = abs(x - tableTop.x) <= tableSize.x / 2f && abs(z - tableTop.z) <= tableSize.z / 2f
        return if (overTable) tableTop.y else Float.NEGATIVE_INFINITY
    }

    /**
     * What a layer about to be added to [spot] sets off when it touches down: the landing wave, on
     * the stack's top under it, in the marker's colour for its height. Read before the layer joins
     * the stack.
     */
    private fun landingImpact(spot: Int, landing: Vector3, thickness: Float): () -> Unit {
        val c = spots[spot].centre
        val at = Vector3(c.x, landing.y - thickness / 2f, c.z)
        val index = stackOn(spot)?.size ?: 0
        val tint = DropMarker.colorAt(layerProgress(spot, index))
        // Its note climbs the scale with the sandwich, the top bread like any other layer.
        return {
            landingFx.play(scope, at, tint)
            sfx?.play(Cue.LAND, at, index)
        }
    }

    /** How far up [spot]'s sandwich layer [index] is: 0 for the bottom bread, 1 for the top. */
    private fun layerProgress(spot: Int, index: Int): Float {
        val steps = state.boardOrders.getOrNull(spot)?.recipe?.steps?.size ?: 0
        return if (steps > 1) (index.toFloat() / (steps - 1)).coerceIn(0f, 1f) else 0f
    }

    /** Where trails turn to face: the player's eyes, or a spot in front of the counter until tracked. */
    private fun viewerOrDefault(): Vector3 = viewer() ?: (boardCenter + Vector3(0f, VIEWER_ABOVE_M, VIEWER_FRONT_M))

    /**
     * Picking something up: a small ring pops at the tray (or bottle) and a trail starts behind it,
     * in the ingredient's colour.
     */
    private fun pickUpEffects(h: Held) {
        val tint = h.ingredient.fxColor()
        landingFx.play(scope, h.position, tint, PICK_UP_RING)
        h.trail = trailFx.start(scope, { h.shown }, ::viewerOrDefault, tint)

    }

    /** The middle of the tray pieces: where the trays' own sounds come from. */
    private fun trayCentre(): Vector3 {
        val homes = sources.filter { it.template != null && (!it.extra || thirdRow) }.map { it.home }
        if (homes.isEmpty()) return boardSpot()
        return homes.reduce { a, b -> a + b } * (1f / homes.size)
    }

    private fun boardSpot(lift: Float = 0f) = Vector3(boardCenter.x, boardTop + lift, boardCenter.z)

    /**
     * Adds a layer to [order]'s sandwich, on [spot], that did not come from a drag: it drops in
     * from above, or (sauce) spreads out.
     */
    private fun spawnLayer(order: Int, spot: Int, ingredient: Ingredient, drop: Boolean) {
        val layers = stacks.getOrPut(order) { mutableListOf() }
        drawnOn.putIfAbsent(order, spot)
        val entity =
            if (ingredient.isSauce) sauceLayer(ingredient)
            else sources.firstOrNull { it.ingredient == ingredient && it.template != null }
                ?.let { copyFlat(it.template!!) }
        if (entity == null) {
            layers += Layer(null, 0f) // No 3D model for it yet: keeps the count, draws nothing.
            return
        }
        val thickness = entity.getVisualBounds(root).size.y
        val landing = landingSpot(spot, ingredient, thickness)
        val impact = landingImpact(spot, landing, thickness)
        layers += Layer(entity, thickness)
        val full = entity.transform?.scaleVector ?: Vector3(1f)
        entity.transform?.position = landing
        scope.launch {
            if (drop) {
                val from = landing + Vector3(0f, 0.12f, 0f)
                var hit = false
                animate(LAND_MS + 120) { t ->
                    entity.transform?.position = lerp(from, landing, easeOutBounce(t))
                    // The bounce's first touch-down is at t = 1 / 2.75.
                    if (!hit && t >= 0.364f) {
                        hit = true
                        impact()
                    }
                }
            } else {
                // A sauce spreads out: the wave goes with it.
                impact()
                animate(260) { t -> entity.transform?.scaleVector = Vector3(full.x * easeOutBack(t), full.y, full.z * easeOutBack(t)) }
            }
        }

    }

    private fun sauceLayer(sauce: Ingredient): Entity? {
        sauceLayers[sauce]?.let { template ->
            return copyFlat(template)?.also { it.enabled = true }
        }
        // No model authored yet: a flat disc in the sauce's colour.
        val material = UnlitMaterial.create(BlendingMode.OPAQUE).apply { setBaseColor(sauce.sauceColor()) }
        return Entity().apply {
            components.set(ModelComponent(MeshResource.createCylinder(SAUCE_THICKNESS_M, layerWidth * SAUCE_WIDTH / 2f), material))
            components.set(TransformComponent())
            transform?.quaternion = Quat(Vector3(0f, 1f, 0f), Random.nextFloat() * 2f * PI.toFloat())
            root.addChild(this)
        }
    }

    /**
     * A walked-out customer's sandwich falls apart: every layer hops off sideways in its own
     * direction, tumbling, and drops off the board as it shrinks away — the top ones first and furthest.
     */
    private suspend fun fallApart(gone: List<Entity>, starts: List<Pair<Vector3, Vector3>>) {
        val random = Random(System.nanoTime())
        val count = gone.size
        val flights = gone.mapIndexed { i, e ->
            val angle = random.nextFloat() * 2f * PI.toFloat()
            // Higher layers go further.
            val reach = FALL_REACH_M * (0.5f + 0.5f * (i + 1f) / count) * (0.7f + 0.6f * random.nextFloat())
            val axis = Vector3(-sin(angle), 0f, cos(angle))
            Triple(Vector3(cos(angle) * reach, 0f, sin(angle) * reach), axis, e.transform?.quaternion ?: Quat.identity())
        }
        animate(FALL_MS) { t ->
            gone.forEachIndexed { i, e ->
                val (p, s) = starts[i]
                val (out, axis, rotation) = flights[i]
                // A little hop, then gravity takes it down past the board.
                val y = FALL_HOP_M * 4f * t * (1f - t) - FALL_DROP_M * t * t
                val at = p + out * easeOutCubic(t)
                // It lands on whatever is under it (table or board) rather than sinking through.
                val floor = surfaceUnder(at.x, at.z) - p.y
                e.transform?.position = at + Vector3(0f, max(y, floor), 0f)
                e.transform?.quaternion = Quat(axis, FALL_TUMBLE_RAD * t) * rotation
                val shrink = if (t < 0.6f) 1f else 1f - (t - 0.6f) / 0.4f
                e.transform?.scaleVector = s * shrink.coerceAtLeast(0.01f)
            }
        }
        gone.forEach { it.destroy() }
    }

    /** A served sandwich has reached the takings: the till rings, and a fast serve sets the tip jar off. */
    private fun arrived(served: OrderExit.Served) {
        onServedArrived(served.amount)
        sfx?.play(Cue.REGISTER, servedTarget())
        if (served.fast) tipJar?.let {
            it.celebrate(scope)
            sfx?.play(Cue.TIP_JAR, it.position)
        }
    }

    /**
     * The left sandwich moves to the right spot (its order is the 1st now): it slides across the
     * board with a little hop, once the right one has taken off. Layers keep their offsets.
     */
    private fun slide(layers: List<Layer>, from: Int, to: Int) {
        val entities = layers.mapNotNull { it.entity }
        if (entities.isEmpty()) return
        val move = Vector3(spots[to].centre.x - spots[from].centre.x, spots[to].top - spots[from].top, spots[to].centre.z - spots[from].centre.z)
        scope.launch {
            delay(SLIDE_DELAY_MS)
            val starts = entities.map { it.transform?.position ?: Vector3.ZERO }
            sfx?.play(Cue.SLIDE, starts.first())
            animate(SLIDE_MS) { t ->
                val hop = Vector3(0f, SLIDE_HOP_M * 4f * t * (1f - t), 0f)
                entities.forEachIndexed { i, e -> e.transform?.position = starts[i] + move * easeInOut(t) + hop }
            }
        }
    }

    /**
     * Removes [order]'s sandwich, which left the board as [exit] (null: the shift was left — it goes
     * like a lost one). Served: it is tossed to the takings panel on a parabola (straight across,
     * arcing up and down), shrinking as it arrives. Lost (bell rung too early): the same toss, up
     * and away to the left. Walked out: it falls apart ([fallApart]). A fast serve sets the tip jar
     * off as the sandwich lands.
     */
    private fun clearStack(order: Int, exit: OrderExit?) {
        val servedExit = exit as? OrderExit.Served
        val served = servedExit != null
        val spot = drawnOn.remove(order) ?: 0
        val gone = stacks.remove(order).orEmpty().mapNotNull { it.entity }
        val arrived = { servedExit?.let { arrived(it) } }
        if (gone.isEmpty()) {
            arrived()
            return
        }
        val boardAt = Vector3(spots[spot].centre.x, spots[spot].top, spots[spot].centre.z)
        val starts = gone.map { (it.transform?.position ?: Vector3.ZERO) to (it.transform?.scaleVector ?: Vector3(1f)) }
        scope.launch {
            if (exit == OrderExit.WalkedOut) {
                // A poof on every layer as it falls apart.
                sfx?.play(Cue.POOF, starts.first().first)
                puffFx.play(scope, starts.take(PuffFx.MAX_QUADS).map { it.first }, viewerOrDefault(), WALKOUT_TINT, PUFF_SIZE_M)
                fallApart(gone, starts)
                return@launch
            }
            delay(SERVE_DELAY_MS)
            val base = starts.first().first
            val target = if (served) servedTarget() else lostTarget()
            val rotations = gone.map { it.transform?.quaternion ?: Quat.identity() }
            // Lost: a cold ring implodes where it stood. Either way a trail follows it through the air.
            if (!served) {
                glowBurst.play(scope, boardAt, LOST_TINT, IMPLODE_SIZE, reverse = true)
                sfx?.play(Cue.IMPLODE, boardAt)
            }
            sfx?.play(Cue.TOSS, base)
            val middle = (starts.last().first - base) * 0.5f
            var centre = base + middle
            val trail = trailFx.start(scope, { centre }, ::viewerOrDefault, if (served) SERVED_TINT else LOST_TINT, SANDWICH_TRAIL_M)
            animate(SERVE_FLIGHT_MS) { t ->
                // Projectile: steady across, a parabola in height.
                val arc = SERVE_ARC_M * 4f * t * (1f - t)
                val shrink = if (t < SERVE_SHRINK_FROM) 1f else 1f - (t - SERVE_SHRINK_FROM) / (1f - SERVE_SHRINK_FROM)
                val turn = Quat(Vector3(0f, 1f, 0f), SERVE_SPIN_RAD * t)
                // Like a held piece, the whole sandwich tips its top toward the player as it goes.
                val tiltIn = (t / SERVE_TILT_IN).coerceAtMost(1f)
                val face = Quat(Vector3(1f, 0f, 0f), Math.toRadians((HOLD_TILT_DEG * easeInOut(tiltIn)).toDouble()).toFloat())
                gone.forEachIndexed { i, e ->
                    val (p, s) = starts[i]
                    // Layers keep their place in the (tilted) stack, closing up toward its base as it lands.
                    val offset = face.rotateVector((p - base) * shrink.coerceAtLeast(0f))
                    e.transform?.position = lerp(base, target, t) + offset + Vector3(0f, arc, 0f)
                    e.transform?.scaleVector = s * shrink.coerceAtLeast(0.01f)
                    e.transform?.quaternion = face * turn * rotations[i]
                }
                centre = lerp(base, target, t) + face.rotateVector(middle * shrink.coerceAtLeast(0f)) + Vector3(0f, arc, 0f)
            }
            trail?.release()
            gone.forEach { it.destroy() }
            if (served) {
                // It lands in the takings: a golden burst, facing the player.
                glowBurst.play(scope, target, SERVED_TINT, ARRIVAL_SIZE, facing = normalTowardViewer(target, viewerOrDefault()))
                arrived()
            }
        }

    }

    /**
     * A copy of [template], lying flat with a random spin, at [INGREDIENT_SCALE] — the same for every
     * ingredient, whatever size it has in its tray.
     *
     * The ingredient models are Z-up: in the Editor a node needs −90° about X to lie flat (the trays
     * do it with the box's tilt plus their own rotation).
     */
    private fun copyFlat(template: Entity): Entity? {
        val copy = template.clone(Entity.CloneOptions(recursive = true)) ?: return null
        copy.enabled = true
        if (copy.transform == null) copy.components.set(TransformComponent())
        // The model under it ("<X>_Tray_0") may lie tilted or off-centre in its tray: straighten it.
        for (child in copy.getChildren()) {
            child.enabled = true
            child.transform?.apply {
                position = Vector3.ZERO
                quaternion = Quat.identity()
            }
        }
        root.addChild(copy)
        val yaw = Quat(Vector3(0f, 1f, 0f), Random.nextFloat() * 2f * PI.toFloat())
        // The models are Z-up: their local Z is the slice's thickness once laid flat.
        val thick = if (template === breadTemplate) BREAD_THICKNESS else 1f
        copy.transform?.apply {
            quaternion = yaw * Quat(Vector3(1f, 0f, 0f), (-PI / 2).toFloat())
            scaleVector = Vector3(INGREDIENT_SCALE, INGREDIENT_SCALE, INGREDIENT_SCALE * thick)
        }
        return copy

    }

    // -----------------------------------------------------------------------------------------
    // Helpers
    // -----------------------------------------------------------------------------------------

    private suspend fun animate(ms: Int, frame: (Float) -> Unit) {
        val t = Animatable(0f)
        t.animateTo(1f, tween(ms, easing = LinearEasing)) { frame(value) }
        frame(1f)
    }

    private companion object {
        /**
         * A pinch from a distance: how much of the hand's move toward or away from the player the
         * piece follows (1 = all of it, as the system gives it). The system stretches depth by how
         * far the piece is, so a small pull of the hand sent it well past the player.
         */
        const val FAR_DEPTH_GAIN = 0.8f
        /** One drag event moving the piece more than this (m) is a pointer jump, and is dropped. */
        const val MAX_DRAG_STEP_M = 0.25f

        /** After the bell rings, touches within this long (ms) are ignored: one ring per touch. */
        const val BELL_COOLDOWN_MS = 400L

        /**
         * Scale of every ingredient piece — in the hand and on the sandwich — the same for all of
         * them (sauce layers included), independent of how big they look in their trays. It is the
         * entity's own scale, like the Scale field in the Editor (the trays use roughly 0.33–0.53).
         */
        const val INGREDIENT_SCALE = 0.6f
        /** Bread slices are drawn this much thicker than the model (on the sandwich and in the hand). */
        const val BREAD_THICKNESS = 1.8f
        /** Around a sandwich spot, this far each way (m), a held piece rides on the board or the stack. */
        const val BOARD_HALF_M = 0.12f
        /** Height of the arc a piece flies home on (m). */
        const val SEND_HOME_ARC_M = 0.05f

        /** Tray shuffle: how long the pieces take to fly to another slot (and back), and their arc (model units, ×0.5 = m). */
        const val SHUFFLE_FLIGHT_MS = 650
        const val SHUFFLE_ARC_M = 0.14f
        /** How far the trays' pieces shake just before a shuffle, at its strongest (model units, ×0.5 = m), and how fast. */
        const val SHAKE_M = 0.012f
        const val SHAKE_RAD_PER_SEC = 55f
        val CONFETTI_TINT = Color3(1f, 0.85f, 0.4f)
        /** The confetti shoots from this far in from the counter's front corners. */
        const val CONFETTI_IN_M = 0.08f

        /** Tutorial highlight: how much the pointed-at object swells, and how fast it breathes. */
        const val PULSE_SCALE = 0.08f
        const val PULSE_SCALE_TRAY = 0.18f
        const val PULSE_PERIOD_SEC = 1.1f

        /** How far in front of the till screen's front face its figures float (m). */
        const val TILL_TEXT_OFFSET_M = 0.003f

        /**
         * Half the size of a tray slot, in its own axes (model units): the model keeps each
         * "<Ingredient>_Slot" only as its centre (all the slots are drawn as one mesh), and every
         * slot is this size. Change it with the model's slots.
         */
        val SLOT_HALF_SIZE = Vector3(0.1175f, 0.1053f, 0.0516f)

        /** How much bigger than the slot (or basket) its hover area is. */
        const val HOVER_MARGIN = 1.05f
        /**
         * The share of the bread basket's hover area cut off its back: the basket stands in front
         * of the cheese, and a ray aimed at the cheese passes just over it.
         */
        const val BREAD_HOVER_BACK_TRIM = 0.3f
        /**
         * Where the sandwich is built, relative to the centre of the top of `Cutting_Board`, in the
         * scene's meters: +x right, +y up, +z toward the player. The marker follows it.
         */
        val STACK_OFFSET = Vector3(0f, 0f, 0f)
        /**
         * Without a `Double_Board` in the scene, the two spots stand this far either side of the
         * cutting board's (m).
         */
        const val DOUBLE_FALLBACK_HALF_GAP_M = 0.11f
        /**
         * With `Cutting_Board_Long`: how far each sandwich stands out from its paper's centre, away
         * from the other one (m), so the two sit wider apart than the papers.
         */
        const val DOUBLE_SPREAD_M = 0.01f
        /** The left sandwich sliding over to the right spot: after the right one took off, how long, how high. */
        const val SLIDE_DELAY_MS = 220L
        const val SLIDE_MS = 380
        const val SLIDE_HOP_M = 0.03f
        const val DROP_RADIUS_M = CounterSceneDrop.RADIUS_M
        const val DROP_FRONT_ROW_SHIFT_M = CounterSceneDrop.FRONT_ROW_SHIFT_M
        /** A slot within this of the frontmost slot's z is in the front row (rows are ~0.11 m apart). */
        const val FRONT_ROW_TOLERANCE_M = 0.04f
        /** The marker floats this much above the stack. */
        const val MARKER_LIFT_M = 0.012f
        /**
         * How far (meters) a filling may sit off the sandwich's centre, at random, on each horizontal
         * axis. Bread is always centred.
         */
        const val LAYER_MAX_OFFSET_M = 0.018f
        /** Layers nest a little into each other. */
        const val LAYER_OVERLAP = 1.6f
        const val LAND_MS = 220
        /** How far a layer's landing wave reaches, in slice widths (radius). */
        const val LAND_REACH = 0.56f
        /** A served or lost sandwich's trail, wider than a held piece's. */
        const val SANDWICH_TRAIL_M = 0.08f
        val SERVED_TINT = Color3(1f, 0.8f, 0.3f)
        val LOST_TINT = Color3(0.7f, 0.42f, 1f)
        val WALKOUT_TINT = Color3(0.86f, 0.8f, 0.9f)
        const val PUFF_SIZE_M = 0.11f
        /** The lost order's imploding ring and the served sandwich's arrival burst, × the landing wave. */
        const val IMPLODE_SIZE = 1.5f
        const val ARRIVAL_SIZE = 1.3f
        const val SPLASH_SIZE = 0.6f
        const val STREAM_WIDTH_M = 0.014f
        /** How far above the stack's top the turned-over bottle's nozzle pours from. */
        const val NOZZLE_ABOVE_M = 0.05f
        /** The ring a pick-up sets off, as a share of the landing wave. */
        const val PICK_UP_RING = 0.8f
        /** Until the head is tracked, trails face a spot this far above and in front of the board. */
        const val VIEWER_ABOVE_M = 0.45f
        const val VIEWER_FRONT_M = 0.7f
        const val SEND_HOME_MS = 320
        const val POUR_MS = 700
        const val POUR_CIRCLE_M = 0.025f
        /** How far the bottle turns over, as a fraction of a half turn. */
        const val POUR_TILT = 0.85
        const val SAUCE_THICKNESS_M = 0.004f

        // A served sandwich's flight to the takings panel.
        const val SERVE_DELAY_MS = 120L
        const val SERVE_FLIGHT_MS = 750
        /** Peak height of the parabola above the straight line. */
        const val SERVE_ARC_M = 0.35f
        /** It starts shrinking at this fraction of the flight, and is gone on arrival. */
        const val SERVE_SHRINK_FROM = 0.55f
        /** Where a walked-out customer's sandwich is tossed, from where it stood (up and to the left). */
        /** An unfinished sandwich falling apart: its time, how far layers fly, hop up, drop and tumble. */
        const val FALL_MS = 950
        const val FALL_REACH_M = 0.18f
        const val FALL_HOP_M = 0.16f
        const val FALL_DROP_M = 0.3f
        const val FALL_TUMBLE_RAD = 2.2f
        /** Fraction of the flight over which it tips toward the player (by [HOLD_TILT_DEG]). */
        const val SERVE_TILT_IN = 0.3f
        /** Half a turn about Y on the way. */
        const val SERVE_SPIN_RAD = 3.1416f

        // Drag feel: how the held piece trails and tosses after the hand.
        /** Spring stiffness of the follow (1/s²): higher sticks closer to the hand, lower lags more. */
        const val FOLLOW_STIFFNESS = 500f
        /** Extra height per m/s of horizontal hand speed (s): how much a quick move arcs it up. */
        const val LIFT_PER_SPEED = 0.05f
        /** Cap on that extra height. */
        const val MAX_LIFT_M = 0.06f
        /** How fast the lift builds up and settles back (1/s). */
        const val LIFT_RISE = 10f
        const val LIFT_DECAY = 6f
        /** Bank angle per m/s of the piece's horizontal speed (rad·s/m), and its cap. */
        const val TILT_PER_SPEED = 0.6f
        const val MAX_TILT_DEG = 12f
        /**
         * While held, an ingredient tips its top toward the player by this much (degrees), on top of
         * the motion tilt, so it shows its face. Eased in at [HOLD_TILT_EASE] (1/s); undone on release.
         */
        const val HOLD_TILT_DEG = 30f
        const val HOLD_TILT_EASE = 8f
        /** The fallback sauce disc (no sauce model) is a little narrower than the bread. */
        const val SAUCE_WIDTH = 0.8f
    }
}

/**
 * The drop area: a sphere of [RADIUS_M] around the marker (independent of the ring's size), tested
 * against the hand's position: generous, so pieces land easily. It reaches
 * over the tray's front row (about 0.11 m behind the board's centre), so a piece let go there lands
 * on the sandwich rather than flying home. A piece taken from the front row has its sphere moved
 * [FRONT_ROW_SHIFT_M] toward the player. Meters, in the scene's frame.
 */
internal object CounterSceneDrop {
    const val RADIUS_M = 0.255f
    const val FRONT_ROW_SHIFT_M = 0.05f
}


/** Names of the scene nodes [CounterScene] looks up. They are the contract with the Editor scene. */
internal object NodeNames {
    const val BOARD = "Cutting_Board"
    /**
     * The long board for shifts with two boards: it stands in for [BOARD] then. On it, a paper for
     * each sandwich: [DOUBLE_SPOT_RIGHT] (+X, the player's right: the 1st order) and
     * [DOUBLE_SPOT_LEFT] (the 2nd). The model has a mesh of the same name under the board's node:
     * the node comes first.
     */
    const val DOUBLE_BOARD = "Cutting_Board_Long"
    const val DOUBLE_SPOT_RIGHT = "Board_Paper_2"
    const val DOUBLE_SPOT_LEFT = "Board_Paper_1"
    /** The cash register's screen: the takings are shown on it. */
    const val CASH_REGISTER = "Cash_Register"
    const val TILL_SCREEN = "CR_Screen"
    /** The virtual table top, hidden when playing on a real table. */
    const val TABLE = "Table"
    /** A transparent plane over the virtual table's top with the counter's baked shadows: shown only on a real table. */
    const val TABLE_SHADOW = "Table_Shadow"
    /** The paper on the board: the sandwich is built at its centre. */
    const val BOARD_SURFACE = "Board_Paper"
    const val BELL = "Service_Bell"
    /** The two-row ingredient tray, always on the counter. */
    const val TRAY_SMALL = "Tray_Small"
    /** Its body (the wooden tray), hidden while the large tray's 3-row body stands in for it. */
    const val TRAY_SMALL_BODY = "Ingredient_Tray"
    /** The back row of extra ingredients and a 3-row body: on the counter in third-row shifts. */
    const val TRAY_LARGE = "Tray_Large"
    /**
     * In the tray: "<Ingredient>_Slot" marks the hollow (an empty node at its centre: the hollows
     * are drawn together as `Tray_Slots_Merged`), "<Ingredient>_Tray" / "_Tray_2" the pieces in it.
     */
    const val SLOT_SUFFIX = "_Slot"
    val PIECE_SUFFIXES = listOf("_Tray", "_Tray_2")
    const val BREAD_BASKET = "Bread_Basket"
    /** The slices in the basket: `Bread_1`, `Bread_2`… */
    val BREAD_SLICE = Regex("Bread_\\d+")
    /** "<Sauce>_Bottle": `Ketchup_Bottle`, `Mayo_Bottle`, `Mustard_Bottle`, `BBQ_Bottle`. */
    const val BOTTLE_SUFFIX = "_Bottle"
    /** "<Sauce>_Stack": the sauce layer models, in the invisible `Sauce_Stack` group. */
    const val LAYER_SUFFIX = "_Stack"
}

/** Scene names spelt differently from the ingredient: the pickles are `Pickle_…`, the chicken `Grilled_Chicken_…`. */
private val NAME_ALIASES = mapOf("pickle" to Ingredient.PICKLES, "grilled_chicken" to Ingredient.CHICKEN)

/** The ingredient a name stands for exactly: `Ham`, `Pickle`, `BBQ`, `Grilled_Chicken`… */
private fun ingredientNamed(name: String): Ingredient? {
    val n = name.lowercase()
    NAME_ALIASES[n]?.let { return it }
    return Ingredient.entries.firstOrNull { n == it.name.lowercase() }
}

private fun String.removeSuffixOrNull(suffix: String): String? = if (endsWith(suffix)) dropLast(suffix.length) else null

/** Every node under (and including) this one, shallowest first. */
private fun Entity.breadthFirst(): List<Entity> {
    val out = mutableListOf(this)
    var i = 0
    while (i < out.size) out += out[i++].getChildren()
    return out
}

private fun Ingredient.sauceColor(): Color4 =
    when (this) {
        Ingredient.MAYO -> Color4(1f, 0.96f, 0.84f, 1f)
        Ingredient.MUSTARD -> Color4(1f, 0.78f, 0.24f, 1f)
        Ingredient.BBQ -> Color4(0.43f, 0.17f, 0.1f, 1f)
        else -> Color4(0.84f, 0.15f, 0.12f, 1f)
    }

private fun widthOf(size: Vector3) = max(size.x, size.z)

private val Entity.transform: TransformComponent?
    get() = components[TransformComponent::class.java]

private fun Entity.forEachInTree(block: (Entity) -> Unit) {
    block(this)
    for (child in getChildren()) child.forEachInTree(block)
}

private fun lerp(a: Vector3, b: Vector3, t: Float) = a + (b - a) * t

/** A random order of 0 until [n] in which nothing stays in its place (n ≥ 2). */
private fun derangement(n: Int, random: Random): List<Int> {
    while (true) {
        val p = (0 until n).shuffled(random)
        if (p.withIndex().none { (i, v) -> i == v }) return p
    }
}

private fun easeOutCubic(t: Float) = 1f - (1f - t) * (1f - t) * (1f - t)

private fun easeInOut(t: Float) = if (t < 0.5f) 4 * t * t * t else 1 - (-2 * t + 2).let { it * it * it } / 2

private fun easeOutBack(t: Float, overshoot: Float = 1.70158f): Float {
    val c3 = overshoot + 1
    val u = t - 1
    return 1 + c3 * u * u * u + overshoot * u * u
}

private fun easeOutBounce(t: Float): Float {
    val n = 7.5625f
    val d = 2.75f
    return when {
        t < 1 / d -> n * t * t
        t < 2 / d -> (t - 1.5f / d).let { n * it * it + 0.75f }
        t < 2.5f / d -> (t - 2.25f / d).let { n * it * it + 0.9375f }
        else -> (t - 2.625f / d).let { n * it * it + 0.984375f }
    }
}


private fun Vector3.dot(o: Vector3) = x * o.x + y * o.y + z * o.z

private fun Vector3.cross(o: Vector3) = Vector3(y * o.z - z * o.y, z * o.x - x * o.z, x * o.y - y * o.x)

private fun Vector3.normalized(): Vector3 {
    val l = kotlin.math.sqrt(x * x + y * y + z * z)
    return if (l < 1e-6f) this else Vector3(x / l, y / l, z / l)
}

/** The rotation whose local X, Y, Z axes are [x], [y], [z] (orthonormal, right-handed). */
internal fun quatFromAxes(x: Vector3, y: Vector3, z: Vector3): Quat =
    quatFromBasis(x.x, x.y, x.z, y.x, y.y, y.z, z.x, z.y, z.z)

/**
 * [quatFromAxes] from the axes' components (X axis (xx, xy, xz), …): allocates nothing but the
 * [Quat], for loops that run every frame.
 */
internal fun quatFromBasis(xx: Float, xy: Float, xz: Float, yx: Float, yy: Float, yz: Float, zx: Float, zy: Float, zz: Float): Quat {
    val trace = xx + yy + zz
    return when {
        trace > 0f -> {
            val s = kotlin.math.sqrt(trace + 1f) * 2f
            Quat((yz - zy) / s, (zx - xz) / s, (xy - yx) / s, 0.25f * s)
        }
        xx > yy && xx > zz -> {
            val s = kotlin.math.sqrt(1f + xx - yy - zz) * 2f
            Quat(0.25f * s, (yx + xy) / s, (zx + xz) / s, (yz - zy) / s)
        }
        yy > zz -> {
            val s = kotlin.math.sqrt(1f + yy - xx - zz) * 2f
            Quat((yx + xy) / s, 0.25f * s, (zy + yz) / s, (zx - xz) / s)
        }
        else -> {
            val s = kotlin.math.sqrt(1f + zz - xx - yy) * 2f
            Quat((zx + xz) / s, (zy + yz) / s, 0.25f * s, (xy - yx) / s)
        }
    }
}

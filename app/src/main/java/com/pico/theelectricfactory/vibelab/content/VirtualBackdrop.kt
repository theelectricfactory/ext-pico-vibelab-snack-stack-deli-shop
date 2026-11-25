package com.pico.theelectricfactory.vibelab.content

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.LinearGradient
import android.graphics.Paint
import android.graphics.Shader
import android.util.Log
import com.pico.spatial.core.ecs.Entity
import com.pico.spatial.core.ecs.ModelComponent
import com.pico.spatial.core.ecs.TransformComponent
import com.pico.spatial.core.ecs.resource.BlendingMode
import com.pico.spatial.core.ecs.resource.MaterialCullingMode
import com.pico.spatial.core.ecs.resource.MeshModel
import com.pico.spatial.core.ecs.resource.TextureResource
import com.pico.spatial.core.ecs.resource.UnlitMaterial
import com.pico.spatial.core.math.Color4
import com.pico.spatial.core.math.Vector2
import com.pico.spatial.core.math.Vector3
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.sin

/**
 * The virtual counter's surroundings: a big sphere around the table, seen from inside, painted with
 * a vertical gradient in the kit's warm colours (cream overhead, mustard-peach at the horizon, deep
 * red-brown underfoot), so the virtual table stands in a place of its own rather than in the room.
 * Only shown with the virtual table ([DeliStage] enables it with the move bar); a real table keeps
 * the kitchen in view.
 *
 * One unlit, opaque draw with a 4 × 256 texture: cheap however much of the view it fills.
 */
internal object VirtualBackdrop {
    private const val TAG = "VirtualBackdrop"

    /** Big enough that the player never reaches it, small enough to stay well inside the far plane. */
    const val RADIUS_M = 8f
    private const val SEGMENTS = 48
    private const val RINGS = 24

    /**
     * The gradient from the top of the sphere (0) to its bottom (1), as (position, sRGB colour).
     * The horizon is at 0.5: just above it the warm glow, just below a darker band reads as a floor.
     */
    private val STOPS =
        listOf(
            0.00f to 0xFFFBEBD3.toInt(), // cream overhead
            0.30f to 0xFFFCDDB0.toInt(),
            0.47f to 0xFFF6B874.toInt(), // mustard-peach glow at the horizon
            0.53f to 0xFFD9774E.toInt(), // terracotta just below
            0.75f to 0xFF9C4330.toInt(),
            1.00f to 0xFF5E271D.toInt(), // deep red-brown underfoot
        )

    /** The sphere, disabled, centred on its parent's origin. Null if it cannot be built. */
    fun create(): Entity? =
        try {
            val material =
                UnlitMaterial.create(BlendingMode.OPAQUE).apply {
                    setBaseColor(Color4(1f, 1f, 1f, 1f))
                    setBaseColorTexture(TextureResource.create(gradientBitmap()))
                    // Seen from inside: never culled, whichever way the triangles wind.
                    setCullingMode(MaterialCullingMode.NONE)
                    // The colours are the kit's as they are, not tone mapped.
                    setApplyToneMapping(false)
                }
            Entity().apply {
                components.set(TransformComponent())
                components.set(ModelComponent(MeshBank.get(MeshBank.BACKDROP) { sphere() }, material))
                enabled = false
            }
        } catch (e: Exception) {
            Log.w(TAG, "No backdrop: ${e.message}")
            null
        }

    private fun gradientBitmap(): Bitmap {
        val height = 256
        val bitmap = Bitmap.createBitmap(4, height, Bitmap.Config.ARGB_8888)
        val paint =
            Paint().apply {
                shader =
                    LinearGradient(
                        0f, 0f, 0f, height.toFloat(),
                        STOPS.map { it.second }.toIntArray(),
                        STOPS.map { it.first }.toFloatArray(),
                        Shader.TileMode.CLAMP,
                    )
            }
        Canvas(bitmap).drawRect(0f, 0f, 4f, height.toFloat(), paint)
        return bitmap
    }

    /** A latitude-longitude sphere facing inward; uv0.v runs 1 at the top to 0 at the bottom. */
    internal fun sphere(): MeshModel {
        val positions = ArrayList<Vector3>()
        val normals = ArrayList<Vector3>()
        val uvs = ArrayList<Vector2>()
        for (r in 0..RINGS) {
            val v = r.toFloat() / RINGS
            val polar = v * PI.toFloat()
            val y = cos(polar)
            val ring = sin(polar)
            for (s in 0..SEGMENTS) {
                val u = s.toFloat() / SEGMENTS
                val azimuth = u * 2f * PI.toFloat()
                val dir = Vector3(ring * cos(azimuth), y, ring * sin(azimuth))
                positions += dir * RADIUS_M
                normals += dir * -1f
                // Textures are read bottom-up (v = 0 is the bitmap's last row): flipped, so the
                // bitmap's top (cream) lands overhead.
                uvs += Vector2(u, 1f - v)
            }
        }
        val indices = ArrayList<Int>()
        val row = SEGMENTS + 1
        for (r in 0 until RINGS) {
            for (s in 0 until SEGMENTS) {
                val a = r * row + s
                val b = a + row
                // Wound to face the centre.
                indices += listOf(a, a + 1, b, a + 1, b + 1, b)
            }
        }
        return MeshModel(positions, indices, normals, null, uvs, null)
    }
}

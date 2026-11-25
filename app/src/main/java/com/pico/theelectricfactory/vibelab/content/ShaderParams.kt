package com.pico.theelectricfactory.vibelab.content

import android.util.Log
import com.pico.spatial.core.ecs.resource.ShaderGraphMaterial
import com.pico.spatial.core.math.Color3
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.Executors
import java.util.concurrent.atomic.AtomicBoolean

/**
 * Shader graph inputs, written off the main thread.
 *
 * `ShaderGraphMaterial.setParameter` blocks until the SDK's schedule thread takes it
 * (`runBlocking`). The effects write inputs every frame while they play (the landing wave's
 * Progress, a trail's fade, the marker's glow, the tip jar's sweep), so writing them from the frame
 * callbacks would stall the main thread whenever that thread is busy. Here a write is
 * queued and applied from a thread of our own; only the latest value of each (material, input)
 * is kept, so a backlog never builds up. An input may land a frame late — invisible for effects.
 */
internal object ShaderParams {
    private const val TAG = "ShaderParams"

    private class Key(val material: ShaderGraphMaterial, val name: String) {
        override fun equals(other: Any?) = other is Key && other.material === material && other.name == name
        override fun hashCode() = System.identityHashCode(material) * 31 + name.hashCode()
    }

    private val pending = ConcurrentHashMap<Key, () -> Unit>()
    private val scheduled = AtomicBoolean(false)
    private val writer = Executors.newSingleThreadExecutor { r -> Thread(r, "ShaderParams").apply { isDaemon = true } }

    fun put(material: ShaderGraphMaterial, name: String, write: () -> Unit) {
        pending[Key(material, name)] = write
        if (scheduled.compareAndSet(false, true)) writer.execute(::drain)
    }

    private fun drain() {
        scheduled.set(false)
        for (key in pending.keys.toList()) {
            val write = pending.remove(key) ?: continue
            runCatching(write).onFailure { Log.w(TAG, "Could not set ${key.name}", it) }
        }
    }
}

internal fun ShaderGraphMaterial.setParameterAsync(name: String, value: Float) =
    ShaderParams.put(this, name) { setParameter(name, value) }

internal fun ShaderGraphMaterial.setParameterAsync(name: String, value: Color3) =
    ShaderParams.put(this, name) { setParameter(name, value) }

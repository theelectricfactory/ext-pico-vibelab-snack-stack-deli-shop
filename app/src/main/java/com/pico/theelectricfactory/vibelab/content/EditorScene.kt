package com.pico.theelectricfactory.vibelab.content

import android.util.Log
import com.pico.spatial.core.ecs.Entity
import com.pico.spatial.core.ecs.resource.AssetBundle
import com.pico.spatial.core.ecs.resource.ShaderGraphMaterial
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/** The packed scene, in `app/src/main/assets/`. */
private const val SCENE_BUNDLE = "editor-asset.bundle"

/** The basename of the Spatial Editor scene file packed into that bundle. */
private const val SCENE_NAME = "MyScene"

/**
 * The loaded scene, and the effects' shader graph instances read from the same bundle
 * ([FxMaterials.load]): a material cannot be loaded once the bundle is closed.
 */
internal class EditorScene(
    val root: Entity,
    val fx: Map<String, List<ShaderGraphMaterial>>,
    /** A second instance of the drop marker's Halo graph: the left board's marker has its own colour and glow. */
    val extraHalo: ShaderGraphMaterial? = null,
)

/**
 * Loads the scene authored in Spatial Editor (the project in `editor-asset/`).
 *
 * The bundle is packed by hand, not by the build: pack it again after editing the scene (see the
 * README). Load off the main thread, and close the bundle straight after — the [Entity]
 * and the materials outlive the handle.
 *
 * Every call returns a fresh [Entity].
 */
internal suspend fun loadEditorScene(): EditorScene {
    val bundle = withContext(Dispatchers.IO) { AssetBundle.load("asset://$SCENE_BUNDLE") }
    val scene = Entity.loadSuspend(modelName = SCENE_NAME, bundle = bundle)
    val fx = FxMaterials.load(bundle, SCENE_NAME)
    val halo = "$SCENE_NAME/Root/${MarkerMaterials.GROUP}/${MarkerMaterials.CARRIER}/DefaultMaterial"
    val extraHalo =
        runCatching { ShaderGraphMaterial.loadFromAssetBundle(bundle, halo) }
            .onFailure { Log.w("EditorScene", "Could not load $halo from the bundle", it) }
            .getOrNull()
    bundle.close()
    return EditorScene(scene, fx, extraHalo)
}

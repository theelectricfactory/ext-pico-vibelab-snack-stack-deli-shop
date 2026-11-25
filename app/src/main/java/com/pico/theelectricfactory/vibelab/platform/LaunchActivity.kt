package com.pico.theelectricfactory.vibelab.platform

import com.pico.spatial.ui.platform.stub.SpatialLaunchActivity

/**
 * The whole activity. [SpatialLaunchActivity] hosts the Stage described by the
 * `pico.spatial.stage.*` meta-data in the manifest, and routes PICO OS controller/hand
 * ray hits into the hosted view hierarchy as ordinary Android pointer events — which is what makes
 * tapping panels work without any extra input plumbing.
 */
class LaunchActivity : SpatialLaunchActivity()

package com.pico.theelectricfactory.vibelab

import com.pico.spatial.ui.foundation.dsl.DefaultStage
import com.pico.spatial.ui.foundation.dsl.SpatialAppScope
import com.pico.theelectricfactory.vibelab.content.DeliStage
import com.pico.theelectricfactory.vibelab.theme.SnackStackTheme

/**
 * Snack Stack Deli Shop opens straight into full space: the default spatial container is a Stage
 * (declared in the manifest as `SnackStackStage`, Mixed style so the player's real kitchen stays
 * visible), so the game owns the room from launch.
 */
fun mainApp(scope: SpatialAppScope) = with(scope) { DefaultStage { SnackStackTheme { DeliStage() } } }

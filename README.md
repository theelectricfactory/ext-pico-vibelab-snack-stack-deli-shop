# Snack Stack Deli Shop

## Overview

Snack Stack Deli Shop is a mixed-reality sandwich game for PICO headsets. A deli counter appears on a real table (found with plane detection) or on a virtual counter; orders queue above it, and the player builds each sandwich bottom to top by dragging ingredients from their trays onto the board, then rings the bell to serve. Five shifts unlock in order, plus a free-play Chill mode and an endless Rush mode, with a guided tutorial and English / Simplified Chinese panels.

## Tech Stack

### Platform

- PICO OS 6.
- A Stage app (full space from launch), Mixed style: the virtual content sits over the room's video see-through, so the player's real room stays visible.
- 2D panels (orders, recipe ticket, takings, menus, tutorial tips) are attachment panels placed around the 3D counter.

### Language and SDK

- Kotlin 2.0.0.
- Jetpack Compose (through PICO SpatialUI) for every panel.
- PICO Spatial SDK 6.2.8 (BOM `com.pico.spatial:bom`):
  - `com.pico.spatial.core:core` — entities, components, meshes, materials, shader graphs and spatial audio for the 3D counter.
  - `com.pico.spatial.ui:platform` — the Stage container and the launch activity.
  - `com.pico.spatial.ui:foundation` — the spatial view, attachment panels and spatial gestures (grabbing ingredients, the bell).
  - `com.pico.spatial.ui:design` — the PICO theme the panels are built on.
  - `com.pico.spatial.tracking:tracking` — the head pose (the table choice follows the player; effects face them).
  - `com.pico.spatial.sense:sense` — plane detection, to play on a real table.
- PICO Spatial Editor 6.2 scene (`editor-asset/`), packed into the app by the `com.pico.spatial.tools` Gradle plugin 6.2.2.

### Build

| | |
|---|---|
| Gradle | 8.13 (wrapper included) |
| Android Gradle Plugin | 8.11.2 |
| Java | 11 (source and target) |
| compileSdk / minSdk / targetSdk | 35 / 35 / 35 |
| ABI | `arm64-v8a` |

### Content creation tools

- ElevenLabs
- Tripo AI
- Figma Make
- Weavy
- Blender
- OpenAI

## AI Model

Claude Opus 5.5 (Anthropic).

## Requirements and Setup

- PICO Spatial SDK 6.2 installed, including the Spatial Editor 6.2.
- JDK 17 or newer (needed to run the Android Gradle Plugin 8.x; the code itself targets Java 11).
- Android SDK with API level 35.
- A PICO headset running PICO OS 6, or the PICO emulator.
- Recommended: the PICO CLI (`npm install -g @picoxr/pico-cli`), to run the PICO emulator and install the app on a headset or emulator.

Create a `local.properties` file in the project root with the path to the Android SDK and to the root of the PICO SDK (the Spatial Editor module needs it to pack the 3D scene):

```properties
sdk.dir=/path/to/Android/sdk
spatial.tools.dir=/path/to/PICO/sdk
```

## Build

```bash
./gradlew :app:assembleDebug
```

The APK is written to `app/build/outputs/apk/debug/app-debug.apk`. A release build needs its own signing configuration.

## Project Structure

```
app/                     The application
  src/main/java/.../game/      Game rules: recipes, shifts, orders, tutorial, progress (pure Kotlin)
  src/main/java/.../content/   The Stage: panels, the 3D counter, effects, audio, texts
  src/main/java/.../platform/  Application and launch activity
  src/main/res/                Icons, fonts, music and sound effects, strings
editor-asset/            Spatial Editor project: the 3D counter scene and its shader graphs
gradle/                  Version catalog and Gradle wrapper
```

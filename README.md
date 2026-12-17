# Snack Stack Deli Shop

## Overview

Snack Stack Deli Shop is made to be published on **PICO VibeLab**.

Snack Stack Deli Shop is a mixed-reality sandwich game for PICO headsets. A deli counter appears on a real table (found with plane detection) or on a virtual counter; orders queue above it, and the player builds each sandwich bottom to top by dragging ingredients from their trays onto the board, then rings the bell to serve. Five shifts unlock in order, plus a free-play Chill mode and an endless Rush mode, with a guided tutorial and English / Simplified Chinese panels.

- **Shifts that grow:** longer recipes with repeated fillings and bread in the middle, trays that shuffle, a third row of ingredients, VIP customers who pay more and wait less, and two boards at once in the last shift.
- **Chill mode:** no patience, no clock to beat and no end. Opens after the first shift is passed.
- **Rush mode:** customers come faster and faster until the stars run out, with personal records for time, takings and sandwiches served. Opens after the second shift is passed.
- **Two hands:** each hand can hold its own ingredient or sauce bottle.
- **Progress:** best stars and best takings are kept for every shift.
- **Sound:** background music, interface sounds and spatial audio coming from the counter.
- **Settings:** music and sound effects levels, language, changing table and replaying the tutorial.

## Tech Stack

### Platform

- PICO OS 6.
- A Stage app (full space from launch), Mixed style: the virtual content sits over the room's video see-through, so on a real table the player's room stays visible. The virtual counter comes with its own backdrop around the player.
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
- PICO Spatial Editor 6.2 scene, already packed in the repository (`app/src/main/assets/editor-asset.bundle`). Its source project is in `editor-asset/`, which is not part of the build.

### Build

| | |
|---|---|
| Gradle | 8.13 (wrapper included) |
| Android Gradle Plugin | 8.13.2 |
| Java | 11 (source and target) |
| compileSdk / minSdk / targetSdk | 35 / 35 / 35 |
| ABI | `arm64-v8a` |

### Permissions

- `com.picovr.permission.SPATIAL_DATA` — plane detection, to find a real table. The app asks for it when the player chooses to play on a real table; the virtual counter works without it.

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

- JDK 17 or newer (needed to run the Android Gradle Plugin 8.x; the code itself targets Java 11).
- Android SDK with API level 35.
- An internet connection for the first build: Gradle downloads the PICO Spatial SDK and the other dependencies from public Maven repositories.
- A PICO headset running PICO OS 6, or the PICO emulator.
- Recommended: the PICO CLI (`npm install -g @picoxr/pico-cli`), to run the PICO emulator and install the app on a headset or emulator.

Create a `local.properties` file in the project root with the path to the Android SDK:

```properties
sdk.dir=/path/to/Android/sdk
```

The 3D scene is already included as a packed bundle in `app/src/main/assets/`, so Spatial Editor is not needed to build the app. It is only needed to change the scene, which then has to be packed again with `spatialbundle`, the packing tool that comes with Spatial Editor:

```bash
SCENE="$PWD/editor-asset/src/main/res3d/SpatialPackContent"
/path/to/PICO/sdk/6.2/editor/spatialbundle/spatialbundle pack \
  -p "$SCENE" -s "$SCENE/Sources/Scenes" \
  -o "$PWD/app/src/main/assets/editor-asset.bundle" \
  --formats usda --recursive --override-output --force-build --compress-textures astc4x4
```

## Build

For testing, build the debug APK:

```bash
./gradlew :app:assembleDebug
```

It is written to `app/build/outputs/apk/debug/app-debug.apk`, signed with the local debug key and ready to install.

For publishing, build the release APK:

```bash
./gradlew assembleRelease
```

It is written to `app/build/outputs/apk/release/app-release-unsigned.apk`. It is unsigned on purpose: PICO signs it when the app is published.

## Project Structure

```
app/                     The application
  src/main/java/.../game/      Game rules: recipes, shifts, orders, tutorial, progress (pure Kotlin)
  src/main/java/.../content/   The Stage: panels, the 3D counter, effects, audio, texts
  src/main/java/.../platform/  Application and launch activity
  src/main/assets/             The packed 3D scene (editor-asset.bundle)
  src/main/res/                Icons, fonts, music and sound effects, strings
editor-asset/            Spatial Editor project: the source of the 3D scene (not part of the build)
gradle/                  Version catalog and Gradle wrapper
licenses/                Licenses of the bundled fonts
```

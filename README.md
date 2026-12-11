# VoxelGame

A [libGDX](https://libgdx.com/) project generated with [gdx-liftoff](https://github.com/libgdx/gdx-liftoff).

This project was generated with a template including simple application launchers and an empty `ApplicationListener` implementation.

## Modules

- `engine` contains finite voxel storage, deterministic terrain generation, mesh generation, grid raycasting and AABB collision in pure Java.
- `core`: Main module with the application logic shared by all platforms.
- `lwjgl3`: Primary desktop platform using LWJGL3; was called 'desktop' in older docs.
- `android`: Android mobile platform. Needs Android SDK.

## Desktop controls

- **WASD** walks relative to the direction you face. The mouse aims the centered crosshair. Looking up or down keeps your walking speed at 5 units per second.
- **Space** jumps from the ground. Walk off a ledge or break the floor beneath you to fall.
- **Left click** breaks the first block under the crosshair within 6 world units.
- **1**, **2** and **3** select grass, dirt and stone. Grass is selected at startup.
- **Right click** places the selected block against the targeted face if the adjacent cell is empty, inside the world and clear of your whole body. A block may touch your side or feet.
- **Escape** releases or recaptures the cursor. Block edits and the crosshair are active while the cursor is captured.

The player is 0.6 units wide and 1.8 tall, with eyes 1.62 units above the feet. Physics runs at 60 steps per second, with up to eight catch-up steps per frame. Gravity is 20 units/s² and the initial jump speed is 7 units/s. Collision reads the edited voxel data immediately. Below Y = −8 the game rechecks the edited terrain and respawns the player on a surface with room for the entire body.

## Android controls

- Drag the joystick at the lower left to walk. Drag the right half of the screen to look around while walking.
- Tap **↑** above **+** to jump while grounded. You can jump while holding the joystick.
- Tap the green, brown or gray square at the top to select grass, dirt or stone. The white border shows the selected block.
- Aim with the centered crosshair and tap **+** to place or **−** to break. Each tap edits one block within reach, and placing still requires clearance from the player's body.

## World generation

Desktop and Android start in a finite 128 × 64 × 128 world built from 16 × 16 × 16 chunks. Each chunk samples seeded 2D noise at global X and Z. The surface is grass, with up to three dirt blocks underneath and stone below that.

Edit `WORLD_SEED` in [GameConfig.java](core/src/main/java/com/juaneuse/voxel/core/GameConfig.java) and rebuild to play another terrain. The default long seed is `742019L`. The `TERRAIN` settings use a base height of 24, amplitude 12, frequency 0.025, four octaves, persistence 0.5 and lacunarity 2.0. Generation and meshing happen synchronously at startup.

`ChunkCoordinates` converts global coordinates into chunk indices and local cells on all three axes. For example, global −1 belongs to chunk −1 at local 15. Invalid local coordinates and integer overflow throw. A `Chunk` owns its position and allocates a 4,096-byte voxel array only while it contains solid data.

`TerrainGenerator.generateChunk` creates an independent chunk from its position and the world height. Horizontal coordinates can be negative. Startup uses `generateColumn` to share a temporary heightmap between vertical chunks. The finite world copies chunks on installation, clips partial edge chunks and rejects installation over an edited or previously installed slot. It invalidates the owner and the neighbors along populated faces.

Meshing, raycasting and collision read through `VoxelAccess`. A world may provide a smaller bounds envelope to clip queries. Inside it, unavailable voxels hide neighboring mesh faces, stop rays and block collision sweeps. Beyond the envelope there is air. The playable world still uses a finite grid starting at zero. Infinite storage, streaming and asynchronous generation remain future work.

Set `USE_COLLISION_TEST_WORLD` to `true` and rebuild to use the original 32 × 16 × 32 development layout with its flat floor, L-shaped wall and elevated platform. Near X = 20, Z = 7, jump up the steps or jump underneath the platform to test the low ceiling.

## Rendering diagnostics

Desktop **F3** toggles a debug overlay. It starts hidden. Set `ANDROID_DEBUG_OVERLAY` in [GameConfig.java](core/src/main/java/com/juaneuse/voxel/core/GameConfig.java) and rebuild to show it on Android.

- `CHUNK_FRUSTUM_CULLING` controls whether the renderer skips meshes outside the camera frustum. It uses a cached world-space box per mesh and keeps intersecting chunks. Voxel data, simulation and GPU meshes remain resident when culled.
- Startup generation and meshing are synchronous. During play, `MAX_MESH_REBUILDS_PER_FRAME` and `MESH_REBUILD_BUDGET_NS` default to two attempts and four milliseconds. A rebuild already in progress can exceed the budget. The frame stops starting work after the budget is spent.
- Rebuilds prefer nearby chunks by squared distance to their centers, and prefer visible chunks within the same distance band. Equal distances use chunk coordinates. Every fourth attempt takes the oldest eligible entry. The world owns pending entries and repeated edits update the same entry. Failures retain the old mesh and retry after 15, 30, 60 and then 120 frames at most between attempts. A fresh edit makes the entry eligible immediately.

**Frame** is the backend's frame interval and **FPS** its sampled frame rate. **Chunk slots** is finite world capacity, **Allocated** counts instantiated voxel chunk objects including cleared ones, and **Meshes** counts nonempty GPU meshes. **Submitted** and **Culled** partition those meshes for the current view. Submitted vertices and triangles describe submitted geometry, without measuring GPU processing. **Dirty** counts pending chunks after the frame's work, including retries. **Attempts**, **Done**, **Failed** and **Rebuild** cover the current frame. Rebuild time includes selection, construction, upload and cleanup. Java heap shows sampled JVM used and committed memory. The overlay refreshes its text four times per second.

To compare culling, use the same seed, camera position and direction, viewport, graphics settings and frame cap. Compare identical scenes after startup and warm-up with `CHUNK_FRUSTUM_CULLING` on and off. Record submitted geometry, frame times and heap across multiple frames.

For a reproducible edit workload, use the default seed and change the highest solid block to dirt at local X = 3, Z = 3 in each of the first 5 × 4 horizontal chunk columns. Apply all 20 edits before the next render, record peak frame time and the number of frames until the pending count reaches zero, then restore the surface to grass before repeating. Culling reduces submissions where meshes lie outside the view. Its effect on frame time depends on the scene and hardware. Meshing and upload remain on the rendering thread.

## Block textures

The original placeholder pixel art lives in [assets/in/blocks](assets/in/blocks).

To replace the artwork, edit the four opaque PNGs in `assets/in/blocks/` and keep their filenames and dimensions consistent. The current tiles are 16 × 16 pixels. Grass uses the green tile above, the grass-over-dirt tile on its sides and dirt underneath. From the repository root, regenerate the runtime atlas with the Gradle wrapper and JDK 21.

```sh
./gradlew packBlockAtlas --max-workers=1
```

The task generates the runtime atlas in `assets/out/terrain/`. Desktop and Android package assets from `assets/out/` and run the task automatically as part of asset processing. For IDE launch configurations that set a working directory, use `assets/out/`. The task uses the JDK's image tools and writes one atlas page with unrotated, untrimmed regions and two duplicated border pixels on every side. The renderer uses nearest-neighbor filtering without mipmaps. The engine stores local face UVs and texture identifiers, and the renderer maps them to atlas coordinates.

## Gradle

This project uses [Gradle](https://gradle.org/) to manage dependencies.
The Gradle wrapper was included, so you can run Gradle tasks using `gradlew.bat` or `./gradlew` commands.
Useful Gradle tasks and flags:

- `--continue`: when using this flag, errors will not stop the tasks from running.
- `--daemon`: thanks to this flag, Gradle daemon will be used to run chosen tasks.
- `--offline`: when using this flag, cached dependency archives will be used.
- `--refresh-dependencies`: this flag forces validation of all dependencies. Useful for snapshot versions.
- `android:lint`: performs Android project validation.
- `build`: builds sources and archives of every project.
- `cleanEclipse`: removes Eclipse project data.
- `cleanIdea`: removes IntelliJ project data.
- `clean`: removes `build` folders, which store compiled classes and built archives.
- `eclipse`: generates Eclipse project data.
- `idea`: generates IntelliJ project data.
- `lwjgl3:jar`: builds application's runnable jar, which can be found at `lwjgl3/build/libs`.
- `lwjgl3:run`: starts the application.
- `test`: runs unit tests (if any).

Note that most tasks that are not specific to a single project can be run with `name:` prefix, where the `name` should be replaced with the ID of a specific project.
For example, `core:clean` removes `build` folder only from the `core` project.

## Build an Android APK

Use JDK 21 and an Android SDK with platform 36. Set `sdk.dir` in the project's `local.properties` or set `ANDROID_HOME` to the SDK directory. From the repository root, run:

```sh
./gradlew :android:assembleDebug --max-workers=1
```

Gradle signs the debug build and writes it to `android/build/outputs/apk/debug/android-debug.apk`. Copy that file to your phone and open it to install. If Android prompts you, allow installation from the app you used to open the APK.

## Tests

Use JDK 21. The engine tests run on JUnit Platform and require no graphics context.

```sh
./gradlew :engine:test --max-workers=1
./gradlew :engine:check :core:compileJava :lwjgl3:compileJava --max-workers=1
```

Open `engine/build/reports/tests/test/index.html` for the HTML report. XML results are in `engine/build/test-results/test/`.

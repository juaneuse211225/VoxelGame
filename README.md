# Stratawild

*A world that lives*

Stratawild is the provisional commercial name of the voxel sandbox in the `VoxelGame` repository. Trademark clearance is pending. This pre-alpha runs on desktop and Android with Java 21 and LibGDX 1.14.2.

## Starting a session

Choose **Jugar** in the main menu. **Créditos** opens the credits and **Salir** exits on desktop. Android uses system Back to leave the main menu. The menu does not create a playable world.

In **Crear mundo**, enter a nonempty name of up to 40 characters. Leading and trailing whitespace is removed. The seed accepts signed 64-bit integers, including zero and both extremes. The form starts at `742019` to reproduce the reference world. Clear the field to draw a random long at creation, or use **Aleatoria** to fill it before starting. The resolved seed stays with the session and appears in loading and the F3 overlay. The terrain selector switches between the procedural world and the collision test layout.

Loading shows work completed. Storage preparation accounts for 5%, completed terrain columns for 45%, spawn validation and graphics setup for 5%, completed initial meshes for 40%, and gameplay initialization for the last 5%. The first loading frame is drawn before initialization. The default infinite world loads 81 columns before starting play. The finite procedural reference has 64 column tasks, and the collision-test layout uses one. Initial mesh work comes from allocated chunks, and each successful upload acknowledges its own dirty revision.

`LOAD_COLUMNS_PER_FRAME`, `LOAD_MESHES_PER_FRAME` and `LOAD_BUDGET_NS` in [GameConfig.java](core/src/main/java/com/juaneuse/voxel/core/GameConfig.java) control the loading limits. A frame works on one stage. The default infinite streamer attempts one column per update. Finite loading can generate up to two columns, and initial mesh loading can attempt up to two meshes. The deadline is a cooperative four milliseconds. One operation can take longer than the deadline. **Cancelar** discards the partially built session and returns to the form. Recoverable errors also preserve the form and show an error message.

## Application lifecycle

`Main` uses LibGDX `Game`. The menu, creation, loading and gameplay screens request transitions that apply at the next safe frame boundary. The application owns the shared Scene2D skin, and each menu owns its Stage. Loading owns the terrain renderer until gameplay initialization succeeds. The completed gameplay screen owns the player, controls, renderer, crosshair, debug overlay and pause Stage. The terrain renderer owns the atlas, batch and chunk meshes. Returning to the main menu releases those session resources.

**Escape** on desktop or **Ⅱ** / system Back on Android opens **Pausa**. **Continuar** or another Back/Escape resumes the same session. While paused, the current world remains visible and physics, block input, streaming and pending mesh rebuilds wait. Resuming clears queued input and discards paused frame time. The active menu Stage receives input exclusively. Android gameplay uses its multitouch processor exclusively.

**Volver al menú principal** asks for confirmation because modifications will be lost. Worlds are temporary. Each creation starts with independent terrain and player data.

## Modules

- `engine` contains finite and streamed voxel storage, deterministic terrain generation, mesh generation, grid raycasting and AABB collision in pure Java.
- `core`: Main module with the application logic shared by all platforms.
- `lwjgl3`: Primary desktop platform using LWJGL3; was called 'desktop' in older docs.
- `android`: Android mobile platform. Needs Android SDK.

## Desktop controls

- **WASD** walks relative to the direction you face. The mouse aims the centered crosshair. Looking up or down keeps your walking speed at 5 units per second.
- **Space** jumps from the ground. Walk off a ledge or break the floor beneath you to fall.
- **Left click** breaks the first block under the crosshair within 6 world units.
- **1**, **2** and **3** select grass, dirt and stone. Grass is selected at startup.
- **Right click** places the selected block against the targeted face if the adjacent cell is empty, inside the world and clear of your whole body. A block may touch your side or feet.
- **Escape** opens or closes the pause menu. The desktop cursor is captured during gameplay.

The player is 0.6 units wide and 1.8 tall, with eyes 1.62 units above the feet. Physics runs at 60 steps per second, with up to eight catch-up steps per frame. Gravity is 20 units/s² and the initial jump speed is 7 units/s. Collision reads the edited voxel data immediately. Below Y = −8 the game rechecks the edited terrain and respawns the player on a surface with room for the entire body.

## Android controls

- Drag the joystick at the lower left to walk. Drag the right half of the screen to look around while walking.
- Tap **↑** above **+** to jump while grounded. You can jump while holding the joystick.
- Tap the green, brown or gray square at the top to select grass, dirt or stone. The white border shows the selected block.
- Aim with the centered crosshair and tap **+** to place or **−** to break. Each tap edits one block within reach, and placing still requires clearance from the player's body.

## World generation

The default new game uses an infinite procedural world with 64 vertical blocks and 16 × 16 × 16 chunks. The finite 128 × 64 × 128 reference configuration and the collision-test preset remain available for development. Each chunk samples seeded 2D noise at global X and Z. The surface is grass, with up to three dirt blocks underneath and stone below that.

The default terrain parameters use a base height of 24, amplitude 12, frequency 0.025, four octaves, persistence 0.5 and lacunarity 2.0. `WorldSettings` passes the session seed through the engine's `TerrainSettings`.

`ChunkCoordinates` converts global coordinates into chunk indices and local cells on all three axes. For example, global −1 belongs to chunk −1 at local 15. Invalid local coordinates and integer overflow throw. A `Chunk` owns its position and allocates a 4,096-byte voxel array only while it contains solid data.

`TerrainGenerator.generateChunk` creates an independent chunk from its position and the world height. Horizontal coordinates can be negative. Startup uses `generateColumn` to share a temporary heightmap between vertical chunks. The finite world copies chunks on installation, clips partial edge chunks and rejects installation over an edited or previously installed slot. It invalidates the owner and the neighbors along populated faces.

Meshing, raycasting and collision read through `VoxelAccess`. A world may provide a smaller bounds envelope to clip queries. Inside it, unavailable voxels hide neighboring mesh faces, stop rays and block collision sweeps. Beyond the envelope there is air.

`VoxelWorld` adds block edits. `ChunkedVoxelAccess` supplies the renderer with allocated chunk positions, counts and `DirtyChunkAccess`. Rebuilds acknowledge the revision they built, so an older acknowledgment leaves newer edits pending. Reads, edits, scheduling and acknowledgment share the world thread. Revision checks provide ordering guarantees on that thread.

An unallocated slot in the finite world is known air. If availability changes in another implementation, invalidate the changed chunk and its face neighbors where sampled boundaries change. Bodies already overlapping unavailable space can move out under the same rules as embedded bodies. Placement beyond the signed integer grid is ignored. Float-based camera coordinates and mesh transforms lose sub-block precision at large distances and can merge adjacent voxel positions near ±2²⁴. Exploration far from the origin can show graphics and interaction precision loss.

Select **Terreno: prueba de colisiones** to use the original 32 × 16 × 32 development layout with its flat floor, L-shaped wall and elevated platform. Near X = 20, Z = 7, jump up the steps or jump underneath the platform to test the low ceiling.

### Sparse horizontal storage (Sprint 11.1)

`InfiniteVoxelWorld` is an engine-only implementation of `VoxelWorld` and `ChunkedVoxelAccess`. Its map stores resident 16 × 16 columns, each with sparse vertical `Chunk` objects. X and Z use signed `int` voxel coordinates, corresponding to chunk coordinates −134,217,728 to 134,217,727. Y spans `[0, height)` with a positive `int` height and a default of 64. The number of represented vertical slots must fit the existing `int` metadata contract. Practical rendering precision remains subject to the float limits above.

On the owning world thread, call `installColumn(position, generator.generateColumn(position.x(), position.z(), height))` to install authored or generated data. Installation validates positions and duplicates, clips cells past a partial top, copies the supplied chunks and applies retained edits before publication. Pass an empty list to make a column known air. An omitted vertical chunk in a resident column also reads as air. A missing column reads as `UNAVAILABLE` inside the envelope. Queries perform no generation, and edits to missing columns and out-of-height cells are ignored.

`removeColumn(position)` returns whether it removed a resident column. It drops resident chunk data and pending work for that column. Installation and removal invalidate resident neighbors with blocks on shared faces. Actual boundary edits also invalidate relevant face neighbors. The ordered dirty map assigns revisions across the world's lifetime, and acknowledgments only clear the matching revision. A future mesh cache must evict all its meshes for a successfully removed column and process the dirty entries for the surviving neighbors.

The world retains one sparse override per edited cell, including edits to air. It keeps the latest value across removal and reinstallation. Editing a cell back to the supplied baseline clears its override. Memory for resident chunks follows the loaded columns, while overrides can grow with distinct edits until the session ends. Resident columns, represented slots, instantiated chunks and allocated 4,096-byte arrays are reported separately. A cleared chunk can remain instantiated without an array until removal.

The CPU-only traversal test can be selected with `./gradlew :engine:test --tests '*InfiniteVoxelWorldIntegrationTest' --max-workers=1`. It reports the bounded resident footprint and local timing in the test XML.

### Chunk streaming (Sprint 11.2)

Create `ChunkStreamingController(world, terrainSettings, streamingSettings)` on the owning world thread. Give it exclusive control of column installation and removal while it is in use. Block edits and dirty acknowledgments still go to the world. `update(x, z)` accepts finite horizontal block coordinates and floors them before locating the focus column. Inputs whose floor falls outside the signed `int` voxel grid are rejected. Load and safety squares are clipped at the grid edges.

`StreamingSettings.DEFAULT` loads a radius of 4, retains a radius of 5 and gives priority to a safety radius of 1. All radii use Chebyshev distance. Missing columns load from nearest to farthest, with the focus first. Resident columns outside retention are removed from farthest to nearest. Both orders break ties by ascending X and then Z. Only focus-column changes rebuild the target. Requests and retry entries that fall outside their active regions are discarded.

The default streaming update can submit one generation request, install one completed column and attempt two removals within the same 4 ms cooperative budget. In synchronous mode generation and installation are one operation. The clock includes selection and scheduling. The first eligible operation can start after selection, and an indivisible operation may overrun the budget. Work alternates when both kinds are eligible. At capacity, cleanup comes first. The hard limit is `(2 × retention radius + 1)²`, which is **121** at the default setting, including during rapid transitions. Distant columns can occupy part of that limit while cleanup catches up. Supported radii run from 0 through 16 with safety ≤ load ≤ retention. Each operation limit is between 1 and 64, and the nanosecond budget must be positive. The retention region must fit the world's represented slot capacity.

`statistics()` reports focus, terrain readiness, pending work, attempt and failure counts, duration, peak residency and retained edits. Unloaded target columns remain `UNAVAILABLE`. Available empty space remains air. Recoverable failures leave the operation eligible for retry eight updates later if relevant, and `lastFailure()` exposes the cause from the latest update. Other eligible work continues. Fatal errors propagate. Session edits survive streaming and can grow with the number of modified cells.

`removedColumns()` reports only the latest update. The dynamic renderer consumes it synchronously and reconciles its mesh cache against the current column identities. Gameplay waits for the destination safety region before spawning or respawning the player.

Run the CPU exploration workload with `./gradlew :engine:test --tests '*ChunkStreamingIntegrationTest' --max-workers=1`. The prolonged traversal uses a fixed test clock for deterministic scheduling and measures actual update times separately. Its test XML reports successful operations, peak pending work and residency, retained edits, mean, maximum and P95 update time. Dirty acknowledgments in the workload simulate consumption of revisions.

## Rendering diagnostics

### Dynamic chunk rendering (Sprint 11.3)

The streamed `WorldRenderer(streaming, seed, renderRadius)` applies terrain updates and consumes removals on the rendering thread. Its default radius is 3 columns by Chebyshev distance. The load radius must exceed the render radius by at least one column. Reference radii for rendering, loading and retention are 3, 4 and 5. The collision-test preset and finite reference still use the finite renderer path.

The cache keeps graphical resources only for allocated chunks in the render square. It requests a first build even when the world has no pending revision and remembers empty results until the chunk leaves that square. Leaving the square releases its mesh immediately. Frustum culling limits submissions and keeps the mesh cached. During initial streaming, unavailable neighbors suppress shared faces until their data arrives and invalidates them.

Streaming removals cancel queued retries for those columns. Residency identities also detect unload and reload between renders, including when the latest removal list is empty. A build publishes only while its residency and revision still match and acknowledges only the exact completed revision. The renderer releases replaced, empty, obsolete and closing meshes on the rendering thread. Failed builds keep the previous mesh for the same residency and leave the work pending.

### Infinite gameplay

Choose the default **Terreno: infinito procedural**, a name and a seed. Loading first shows the screen, then incrementally generates the 81 initial columns with a bounded streaming update per frame. It finds a supported spawn with full body clearance in the origin column, then builds the 3-column render square with a 1-column data halo. The loading task reports completed terrain and mesh work. It transfers the prepared world, renderer and controls once all required results are ready. Cancellation or a generation or upload failure releases the partial session.

Each session owns its voxel data, retained edits and streaming controller. The renderer owns the graphical cache. Each active game frame chooses the player or respawn focus, advances streaming when scheduled, consumes removals and evicts stale meshes before physics. Input and fixed-step physics run once per frame through the existing controller. Block actions read and edit the same resident data. After physics, the camera and mesh focus follow the player's new position, then mesh work consumes the remaining time before drawing. Movement uses floor-based columns and checks the swept horizontal body even above the world height.

Streaming and reconstruction share the cooperative `GAMEPLAY_WORLD_BUDGET_NS` of 4 ms. Input, fixed-step physics, camera work and drawing have separate costs. With pending meshes, an incomplete safety region gives streaming three turns in four. On a reserved mesh turn, mandatory eviction or reconciliation can use the budget, but one eligible rebuild may still start. One generation or upload can exceed the deadline. Streaming keeps its one-generation and two-removal attempt caps, and meshing keeps its two-attempt cap. A pending respawn prioritizes terrain. Initial loading has a separate budget.

A fall below the world freezes normal movement and edits while the origin safety square reloads. Respawn prefers the origin column and then searches the nearby resident safety square in deterministic order. It moves the streaming focus to the candidate and waits for that destination's own safety square. The player moves only after support and complete clearance are rechecked. Velocity and input are reset. Five active seconds without a decrease in missing safety columns, or the absence of a safe candidate, opens the pause menu with a retry or exit path. Paused time is excluded. Respawn does not modify terrain. There is no permanent save. Closing a session discards its changes, and the in-memory edit store can grow independently of the 121-column residency cap.

Run `./gradlew :lwjgl3:run --max-workers=1` to check loading, F3, traversal, pause and re-entry on desktop. Use the Android build command below and a device to check touch input, resizing and activity lifecycle. The signed integer world envelope and floating-point rendering still limit distant exploration. Floating origin and permanent persistence remain future work.

### Overlay and measurements

Desktop **F3** toggles a debug overlay. It starts hidden. Set `ANDROID_DEBUG_OVERLAY` in [GameConfig.java](core/src/main/java/com/juaneuse/voxel/core/GameConfig.java) and rebuild to show it on Android.

- `CHUNK_FRUSTUM_CULLING` controls whether the renderer skips meshes outside the camera frustum. It uses a cached world-space box per mesh and keeps intersecting chunks. Voxel data, simulation and GPU meshes remain resident when culled.
- Infinite-world loading submits terrain and mesh computation to the CPU pool. The render thread captures snapshots, installs terrain and uploads meshes incrementally. During play, `MAX_MESH_REBUILDS_PER_FRAME` and `MESH_REBUILD_BUDGET_NS` default to two attempts and four milliseconds. A rebuild already in progress can exceed the budget. A reserved mesh turn may start one rebuild after mandatory cleanup uses the remaining budget.
- Rebuilds prefer nearby chunks by squared distance to their centers, and prefer visible chunks within the same distance band. Equal distances use chunk coordinates. Every fourth attempt takes the oldest eligible entry. The world owns pending entries and repeated edits update the same entry. Recoverable failures retain the old mesh and retry after 15, 30, 60 and then at most 120 frames between attempts. An upload that reports `GL_OUT_OF_MEMORY` leaves its revision pending and stops retries for that revision until an edit or renewed residency makes the chunk eligible again. JVM memory exhaustion propagates. Obsolete meshes are retired even when a removal notification is missed, using their residency identity.

**Frame** is the backend's frame interval and **FPS** its sampled frame rate. **Chunk slots** counts represented slots, **Allocated** counts instantiated voxel chunks including cleared ones, and **Meshes** counts active nonempty meshes. **Submitted** and **Culled** partition them for the current view. Submitted vertices and triangles describe submitted geometry. **Pending** counts work eligible by render distance, including first builds and retries. **Attempts**, **Done**, **Failed**, **Rebuild**, **Residency** and **Removed meshes** cover the current frame. The removal total covers the renderer's lifetime and includes replacements. Rebuild time includes selection, construction, upload and cleanup. The CPU geometry and upload timers are subsets of it. Upload timing includes CPU-side preparation and submitting buffer commands. Residency time covers streaming, eviction and cache reconciliation. Pending stream counts refer to the last streaming focus, and a skipped update is labeled explicitly. Java heap shows sampled JVM used and committed memory. The sampled heap peak and active-mesh peak are session counters.

To compare culling, use the same seed, camera position and direction, viewport, graphics settings and frame cap. Compare identical scenes after startup and warm-up with `CHUNK_FRUSTUM_CULLING` on and off. Record submitted geometry, frame times and heap across multiple frames.

For a reproducible edit workload, use the default seed and change the highest solid block to dirt at local X = 3, Z = 3 in each of the first 5 × 4 horizontal chunk columns. Apply all 20 edits before the next render, record peak frame time and the number of frames until the pending count reaches zero, then restore the surface to grass before repeating. Culling reduces submissions where meshes lie outside the view. Its effect on frame time depends on the scene and hardware. Meshing and upload remain on the rendering thread.

The scheduler scans pending entries for each attempt. One expensive upload can overrun the cooperative budget, including an upload during progressive loading. The renderer owns its chunk meshes, material, batch and shared atlas. It validates a replacement upload before publishing it and releases old meshes after replacement. The gameplay screen owns the crosshair and debug overlay. The overlay owns its font and batch. A zero-sized drawable suspends rendering until a positive resize. Android pause clears queued input. Managed resource restoration after Android context loss requires on-device verification.


### Sprint 11.5 performance measurements

Measured on Linux, AMD 3020e with Radeon Vega 3 (Mesa/radeonsi), JDK 21.0.2, 960 × 540, 120 FPS cap, VSync off, Java heap settings 64–512 MiB and seed 742019. The desktop scripted smoke test used a real OpenGL context and fixed input/simulation increments for comparable routes. After 40 warm-up frames it sampled 140 idle frames and about 615 exploration frames. The route crossed Z = −98 and Z = +18, changed direction, broke and placed blocks, unloaded the edited terrain and checked both edits on return. The run also canceled a load, paused and resumed, exercised distant respawn and reopened an independent session. Frame percentiles are wall-clock frame intervals, including the cap. The samples below are individual runs and their longest frames vary.

| Desktop sample | Baseline balanced | Sprint 11.5 balanced | Sprint 11.5 low-resource |
| --- | ---: | ---: | ---: |
| Safety / render / load / retention radii | 1 / 3 / 4 / 5 | 1 / 3 / 4 / 5 | 1 / 2 / 3 / 4 |
| Initial columns / wall-clock loading | 81 / 1,279 ms | 81 / 1,355 ms | 49 / 842 ms |
| Terrain stage / initial mesh stage | 37.5 / 213.3 ms | 40.3 / 370.0 ms | 32.0 / 177.7 ms |
| Slowest loading update | 42.4 ms | 45.0 ms | 39.0 ms |
| Idle P50 / P95 / P99 / max | 8.33 / 9.09 / 9.43 / 10.15 ms | 8.33 / 9.17 / 10.37 / 11.27 ms | 8.33 / 8.71 / 9.58 / 9.74 ms |
| Exploration FPS | 119.28 | 119.14 | 118.90 |
| Exploration P50 / P95 / P99 / max | 8.33 / 9.02 / 10.05 / 46.66 ms | 8.33 / 8.50 / 9.73 / 52.88 ms | 8.33 / 8.68 / 9.69 / 64.52 ms |
| Peak resident columns / active meshes / pending meshes | 90 / 101 / 14 | 90 / 101 / 14 | 56 / 51 / 10 |
| Columns generated / removed during the sampled route | 170 / 163 | 176 / 171 | 139 / 135 |
| Sampled Java heap peak | 46.1 MiB | 46.0 MiB | 46.2 MiB |

The balanced loading update breakdown was 0.05 ms for preparation, 0.68 ms for spawn search and 45.0 ms for graphics initialization. Within the 370.0 ms initial mesh stage, CPU geometry used 318.8 ms and mesh allocation and upload calls used 44.9 ms. The low-resource equivalents were 0.05, 0.81, 39.0, 147.3 and 28.2 ms. The exploration runs accumulated 78.1 / 74.4 / 54.1 ms of streaming and 590.6 / 534.3 / 474.9 ms of rebuild time in table order. In the instrumented balanced and low-resource runs, separate eviction and reconciliation timers reported 8.1 / 74.5 ms and 6.0 / 62.2 ms. These timers measure the CPU side, and heap sampling covers the Java heap only. A second run of each updated profile loaded in 1,306 ms (balanced) and 888 ms (low-resource). Exploration peaked at 45.82 ms and 49.23 ms there, with the same resident-column, mesh and pending-mesh peaks as in the table.

A separate CPU check warmed up the full 81-column target, then timed five batches of 30,000 calls at a stationary origin after two warm-up batches. Median time per `ChunkStreamingController.update` went from 1.066 µs to 0.077 µs with zero generation and removal attempts. Including `statistics()`, it went from 1.614 µs to 0.617 µs. The fast path is invalidated by a focus or column-residency change, even if the number of columns stays the same. The renderer also skips a duplicate pre-physics eviction pass on updates that removed no columns, and still reconciles actual residency before drawing.

The low-resource run shortened loading and reduced active meshes and resident data. It showed similar capped FPS and a higher maximum frame time in this sample. Balanced remains the default. To compare locally, use the matching safety, load and retention radii in `StreamingSettings.DEFAULT` and render radius in `GameConfig.INFINITE_RENDER_RADIUS`. Preserve one loaded column of halo. Use the same seed, resolution, frame cap and route. Run the CPU regression workloads separately with `./gradlew :engine:test --tests '*ChunkStreamingIntegrationTest' :core:test --tests '*InfiniteGameplayIntegrationTest' --max-workers=1`.

Desktop cancellation, return to menu, re-entry and shutdown were exercised with real OpenGL. A separate run cleared the origin column, traveled until it unloaded, and confirmed that respawn waited for a safe neighboring destination. The CPU-only 1,381-update stress route generated 1,380 columns and removed 1,299, with a peak of 82 resident columns. In the 700-frame simulation with fake graphics, the peaks were 90 resident columns, 49 active meshes and 47 pending mesh requests. Both workloads restored edits after reloading. The simulated tests additionally count mesh releases and cover upload failure, obsolete residency and bounded pending work. Android was built with the SDK. Device runtime, managed-resource restoration after context loss and GPU execution time remain unverified. Before persistence, retained edits are still session-owned and grow with the number of distinct edited cells. The integer world envelope and float rendering precision remain practical limits.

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

## Run on desktop

With JDK 21, run `./gradlew :lwjgl3:run --max-workers=1` from the repository root.

## Build an Android APK

Use JDK 21 and an Android SDK with platform 36. Set `sdk.dir` in the project's `local.properties` or set `ANDROID_HOME` to the SDK directory. From the repository root, run:

```sh
./gradlew :android:assembleDebug --max-workers=1
```

Gradle signs the debug build and writes it to `android/build/outputs/apk/debug/android-debug.apk`. Copy that file to your phone and open it to install. If Android prompts you, allow installation from the app you used to open the APK.

## Tests

Use JDK 21. The engine and core test suites run on JUnit Platform without an OpenGL context.

```sh
./gradlew :engine:test :core:test --max-workers=1
./gradlew :engine:check :core:check :lwjgl3:compileJava --max-workers=1
```

Each module writes its HTML report to `build/reports/tests/test/index.html` and its XML results to `build/test-results/test/`.

## Scope and limitations

One world-loading or mesh-upload operation can exceed its cooperative time target. Loading coordination, simulation and OpenGL run on the application thread. Persistence, floating-origin rendering and Android context-restoration verification on a device remain pending.

## CPU jobs and infinite-world rendering

The application creates one pool lazily and shares it across successive infinite sessions. The default uses one named platform worker. On desktop use `JAVA_TOOL_OPTIONS=-Dstratawild.cpuWorkers=0 ./gradlew :lwjgl3:run --max-workers=1` for the synchronous reference, or choose 1–4 workers. Finite development worlds retain their original path. Android uses the same ordinary Java threads, monitors and interrupts.

The world thread determines generation priorities, records the request and installs completed columns after checking the active target and resident capacity. Edits are restored during installation. Physics sees an unavailable column until publication. Initial loading and respawn wait for published terrain. Pausing suspends owner-thread integration. Already admitted work may finish while paused.

The render thread checks admission before sampling a chunk and its six face neighbors. Each snapshot uses an 18³ short array (11,664 bytes of cell payload) to distinguish air, unsigned IDs and unavailable cells. The existing mesher consumes that snapshot on a worker. The session owns the request handle, residency identity and expected revision. Only the render thread can upload, replace and dispose meshes or acknowledge a result. Eviction and session closure cancel affected handles. Failed uploads preserve dirty work and the existing backoff policy.

Admission counts queued, executing and unconsumed jobs. The defaults are 16 queued and 32 total with half reserved per workload. Lower numeric priorities run first: safety terrain, visible or nearby meshes, other target terrain, then other meshes. Every fourth dispatch serves the oldest queued job. Saturation defers submission. The limits bound task counts. At height 64, a complete generated column can own four 4096-byte voxel arrays (16 KiB of voxel payload). Each emitted mesh face adds four 8-float vertices, six 16-bit indices and one texture reference. A result with 12,288 faces therefore retains about 1.64 MiB of vertex and index payload, plus its references and array headers. Temporary buffers, driver resources and retained edits are additional costs. Edits can grow throughout a session.

Submission and completion use the same monitor for memory visibility. A running job owns its input until it returns. Cancellation discards publication and requests interruption. Algorithms check interruption between slabs. A non-cooperative computation retains its slot until it exits. Session cleanup cancels handles; application shutdown closes the pool without waiting on the render thread. Tools may use bounded `awaitTermination`. Ordinary failures surface on consumption. A worker JVM error stops scheduling and is rethrown by the pool health check.

Example for an owner-thread mesh producer (keep the handle between updates):

```java
if (request == null && jobs.available(CpuJobs.Kind.MESH)) {
    var snapshot = new ChunkSnapshot(world, position);
    request = jobs.submit(CpuJobs.Kind.MESH, 1, snapshot::build);
}
if (request != null && request.ready()) {
    var completed = request;
    request = null;
    var geometry = completed.take();
    // Check session, residency and revision before publishing geometry on this thread.
}
```

### Historical Sprint 11.6 desktop comparison

The benchmark at commit `671ab3e` created six independent sessions in synchronous, one-worker and two-worker order, twice. It uses seed 742019, balanced radii, a 960×540 window, VSync disabled, a 120 FPS cap and a 384 MiB Java heap limit. Each session has 60 warm-up frames and 480 sampled frames. The fixed camera route crosses zero, edits terrain, turns back and returns to the origin. CPU-observed upload durations include driver calls. Work totals include warm-up; heap values are sampled.

| Second run on AMD 3020e / Vega 3 | Synchronous | One worker | Two workers |
|---|---:|---:|---:|
| Initial loading (ms) | 1129 | 1149 | 1149 |
| FPS | 120.0 | 120.0 | 120.0 |
| Frame P50 / P95 (ms) | 8.33 / 8.49 | 8.33 / 8.37 | 8.33 / 8.38 |
| Frame P99 / maximum (ms) | 9.62 / 13.05 | 9.14 / 14.97 | 9.80 / 10.60 |
| Owner-thread residency and rebuild work (ms, accumulated) | 940.1 | 338.6 | 357.0 |
| CPU-observed upload (ms, accumulated) | 79.5 | 58.3 | 63.6 |
| Peak resident columns / active meshes | 90 / 101 | 89 / 101 | 89 / 101 |
| Sampled peak heap (MiB) | 31.1 | 32.9 | 33.5 |

One worker leaves more CPU capacity for the game and reduces measured owner-thread work. The samples do not establish an improvement to tail latency. Snapshot capture still consumed 196.0 ms in the one-worker run. Pool statistics expose cumulative queue wait, CPU job wall durations, cancellations, failures and peak admitted work. The one-worker run completed 288 columns and 535 mesh jobs, with 50.4 and 400.6 ms of aggregate worker execution respectively. Queue wait summed to 227.6 ms across jobs. It peaked at six admitted jobs; ten were cancelled and none failed. The JVM reported three collections taking 25 ms in aggregate, compared with three taking 15 ms in synchronous mode and two taking 14 ms with two workers. These are JVM collection statistics. GPU execution time and physical Android performance were not measured. The scripted route exercises world loading, streaming, editing, mesh upload and teardown; respawn and cancellation are covered separately in automated tests.

### Queued priorities and diagnostics (Sprint 12.1)

A request keeps its handle and insertion order while queued. The same pool monitor protects reprioritization and dequeue. When the streaming focus changes, retained terrain requests move into or out of the safety priority class. Each mesh reconciliation also refreshes priorities for outstanding requests using the current render focus and frustum. Running jobs finish normally. The oldest-job turn and both admission limits still apply. Results must pass the existing residency and revision checks before publication.

| Scope | Meaning |
|---|---|
| Streaming update | `acceptedRequests` counts admitted jobs or synchronous starts. `completedGenerations` counts successful generation results received by the owner. Generation failures, installation attempts, installed columns, installation failures and focus-driven cancellations are separate. Integration of an old request can produce one installation and zero new admissions. |
| Render observation | F3 shows owner-thread rebuild elapsed time and CPU-observed upload duration. Geometry elapsed is the difference between successive samples of session geometry time. Worker duration is credited at completion, including work finished between frames. |
| Session | The stream owns a job accounting scope shared with its renderer. Worker terrain and geometry durations include cancelled or failed execution. Wait time accrues at dispatch. Queued, running and ready counts are instantaneous. Cancellation and failure counts are cumulative. Late completion continues to charge the submitting session. Snapshot capture and column installation are measured on the owner. The loading log separates stage time from geometry and upload durations. |
| Application | `CpuJobs.statistics()` covers every session using that pool, including closing sessions. F3 reads detailed session statistics only when refreshing its text. |

All durations use monotonic elapsed time. Worker durations can overlap each other and the frame. Installation and upload are components of owner-thread work. Adding these measurements would double-count elapsed time. The synchronous path times the same generator and mesher on the owner.

Run `./gradlew :lwjgl3:streamingBenchmark --max-workers=1` on a desktop display. It runs two sessions per mode (synchronous, one and two workers), with seed 742019, balanced radii, 960×540, VSync off and a 120 FPS cap. It reports loading, 60 warm-up frames and 480 exploration frames separately. Each phase takes differences of cumulative counters at its boundaries and resets its own work totals. Frame percentiles use presentation intervals for the 480 exploration frames, including the interval after the final draw. All modes follow the same camera positions and edit schedule. Each requested edit checks availability, chooses a different block ID and reads back the result. Exploration requires 30 verified edits. An unavailable target aborts that run. Differences in completed work are reported alongside timing because the route ends on a fixed frame, even with pending work.

On the AMD 3020e / Radeon Vega 3 desktop, the second repetition of Sprint 12.1 produced:

| Exploration unless specified | Synchronous | One worker | Two workers |
|---|---:|---:|---:|
| Initial loading / warm-up (ms) | 1130.7 / 508.3 | 1149.1 / 508.4 | 1181.0 / 528.0 |
| FPS / frame P50 (ms) | 120.0 / 8.33 | 120.0 / 8.33 | 120.0 / 8.33 |
| Frame P95 / P99 / maximum (ms) | 8.43 / 9.58 / 11.49 | 8.61 / 10.25 / 15.54 | 8.59 / 9.40 / 12.26 |
| Owner-thread residency and rebuild work (ms) | 792.9 | 346.1 | 340.0 |
| Generation / geometry elapsed (ms) | 21.2 / 587.7 | 35.4 / 277.5 | 31.8 / 273.3 |
| Snapshot / installation / observed upload (ms) | 0 / 7.9 / 95.2 | 135.1 / 9.6 / 82.7 | 137.8 / 7.9 / 64.1 |
| Installed columns / published mesh results including empty | 213 / 713 | 204 / 412 | 204 / 412 |
| Worker columns / worker meshes completed | — | 207 / 423 | 207 / 422 |
| Queue wait (ms, summed) / cancelled jobs | — | 177.9 / 13 | 142.6 / 10 |
| Peak resident columns / active meshes | 90 / 101 | 89 / 101 | 89 / 101 |
| Sampled heap peak (MiB) / collections / collection time (ms) | 34.1 / 3 / 13 | 33.9 / 2 / 15 | 34.1 / 2 / 6 |

All six runs verified 30 exploration edits and four warm-up edits. Worker failures were zero. FPS was capped in every run. Publishing fewer mesh results over the same route affects any comparison of total owner work. Results retained at an interval boundary may be consumed in the following phase. The heap sample is taken every 30 gameplay frames. The JVM collection counts and collection times come from its management beans.

Verification on this revision passed 256 engine and 88 core cases, desktop compilation, and Android debug assembly. Android runtime and device-specific frame times remain unverified.

For a comparable baseline, the same phase boundaries, camera path, verified edits and frame sampler were run against an isolated copy of `671ab3e`. Only counters available in both revisions are compared. The second reference repetition gave:

| Reference exploration | Synchronous | One worker | Two workers |
|---|---:|---:|---:|
| Initial load (ms) | 1133.1 | 1157.9 | 1149.3 |
| Owner work (ms) | 809.9 | 314.0 | 320.5 |
| Frame P95 / P99 / maximum (ms) | 8.60 / 10.49 / 15.49 | 8.62 / 9.62 / 10.34 | 8.61 / 9.54 / 10.17 |

With one worker, the two owner-work observations were 392.5 and 314.0 ms on the reference and 413.9 and 346.1 ms on Sprint 12.1. The second run completed 421 reference mesh jobs versus 423 with dynamic priorities. These short capped runs show higher observed owner work in this mode. They cannot isolate the cost of instrumentation, changing scheduling order, driver calls or run-to-run variation. One worker remains the default.

### Snapshot capture (Sprint 12.2)

An interior snapshot reads 4,096 central samples and 1,536 face samples. The original loop converted global coordinates and traversed column/chunk storage for each individual sample. The one-column cache could avoid a map lookup on a hit, but each hit still looked up a vertical chunk. The snapshot now clips each X row against the envelope using long arithmetic. An infinite world resolves its column and vertical chunk once per contiguous portion of that row. A known-empty span is filled with air and a missing column with the unavailable sentinel. Allocated chunks widen their private bytes to unsigned values directly in the destination. The destination belongs to the caller; readers must never retain it. Other voxel sources inherit the scalar implementation of `VoxelAccess.copyRow`.

Capture still takes place on the world thread and publishes the same 18³ short array to the worker. Array payload is 11,664 bytes per snapshot. Row copying needs no temporary arrays. The unsigned conversion precludes a direct byte-to-short arraycopy. Bounds clipping preserves air outside the integer grid and above partial-height terrain. The original face-only policy still leaves unsampled padded edges and corners unavailable.

For the CPU-only comparison compile the engine, then run the source launcher with JDK 21:

```sh
./gradlew :engine:classes --max-workers=1
java -Xmx128m -cp engine/build/classes/java/main engine/src/test/java/com/juaneuse/voxel/engine/mesh/SnapshotBenchmark.java
java -Xmx128m -cp engine/build/classes/java/main engine/src/test/java/com/juaneuse/voxel/engine/mesh/SnapshotBenchmark.java scalar
```

Each round publishes 2,400 independent snapshots across 12 sparsely edited columns. Discarding the first round, the original revision took 265.1–277.8 ms; bulk reads took 79.1–83.3 ms on the same machine. Timing assertions are excluded from the regression suite. The desktop benchmark additionally reports accumulated cache reconciliation time, already included in owner-thread residency work.

The Sprint 12.1 OpenGL workload was repeated on the AMD 3020e / Vega 3 with seed 742019, the same route, edit checks, resolution and frame cap. Each cell below gives reference commit `f44780a` followed by Sprint 12.2, for the second exploration repetition.

| Observed over 480 frames | Synchronous | One worker | Two workers |
|---|---:|---:|---:|
| Capture (ms) | 0 → 0 | 159.8 → 37.4 | 155.7 → 39.6 |
| Owner work (ms) | 900.8 → 908.8 | 329.2 → 204.3 | 341.7 → 243.8 |
| Reconciliation (ms) | 21.7 → 21.0 | 29.3 → 28.8 | 28.8 → 28.8 |
| Peak sampled Java heap (MiB) | 30.0 → 33.1 | 33.8 → 32.4 | 34.3 → 34.1 |
| JVM collections / collection ms | 3/16 → 3/20 | 2/10 → 2/15 | 2/9 → 2/19 |
| Installed columns / published mesh results | 213/715 → 213/714 | 204/414 → 204/414 | 204/413 → 204/412 |
| Frame P99 / maximum (ms) | 9.84/15.13 → 10.03/15.47 | 9.75/10.55 → 9.38/11.01 | 9.99/10.23 → 9.89/12.35 |

With one worker the first repetition also reduced capture, from 146.4 to 39.9 ms. Initial load in the second repetition took 1146.0 and 1146.5 ms respectively. All runs verified 30 exploration edits. The heap samples include other JVM allocations. Two short runs do not establish improvements to GC or worst-frame latency.

A diagnostic counter in the reference checkout recorded 742 and 734 mesh priority evaluations across the two one-worker sessions. In each case the handle had already left the queue. Reconciliation now checks the monotonic, volatile started flag before calculating priority or acquiring the scheduler monitor. A dispatch racing this check still goes through the synchronized priority update. A regression test exercises both queued promotion and skipped priority evaluation after completion. The broader residency scan remains necessary for missed removals. Its aggregate timing showed little change. The engine and core suites passed 348 cases; Android debug assembly and the desktop OpenGL workload completed. Physical Android performance remains unmeasured.

# AGENTS.md — VoxelGame

## Project overview

Stratawild is the provisional commercial name of the voxel sandbox in the VoxelGame repository. Trademark clearance is pending. The game uses Java and LibGDX.

The current priority is to develop a lightweight, reusable voxel engine independently from game-specific logic.

Multiplayer, modding and community-created content are long-term goals, not current implementation requirements.

## Technology stack

- Development JDK: Java 21.
- Framework: LibGDX 1.14.2.
- Rendering: OpenGL.
- Build system: Gradle.
- Version control: Git.
- Development environment: Linux and Eclipse.
- Target platforms: Desktop and Android.

Verify the existing Gradle configuration and Android Java compatibility before making changes.

Do not upgrade dependencies without approval.

## Project modules

The intended project structure is:

- `engine`: reusable voxel engine.
- `core`: game-specific logic and integration with the engine.
- `lwjgl3`: desktop launcher.
- `android`: Android launcher.

The engine must not depend on core or platform launcher modules.

Keep platform-specific code outside the engine.

Preserve the existing project structure unless a change is explicitly requested.

## Current development phase

Focus on establishing the foundations of the voxel engine.

Initial objectives:

- Create an independent engine module.
- Preserve the existing working 3D prototype.
- Implement a finite voxel world incrementally.
- Separate world data from rendering.
- Prepare the foundations for chunks, meshes and collision detection.

Chunks are independent voxel containers. Meshing, raycasting and collision use read-only voxel access with explicit bounds and distinct unavailable data. New games use the streamed infinite world, with finite development and collision-test modes retained. `InfiniteVoxelWorld` provides engine-only storage and in-memory session edits. `ChunkStreamingController` owns residency for its world and installs and removes columns in bounded updates on the owning world thread. Infinite sessions submit generation and isolated chunk snapshots to the application-owned bounded CPU pool. Workers return exclusively owned CPU data. Keep uploads, disposal, revision validation and publication on the rendering thread. Keep synchronous execution available for comparison. The renderer owns its meshes and validates residency identities and dirty revisions before publication. Gameplay shares a cooperative streaming and reconstruction deadline, consumes removals before physics, and waits for resident terrain before spawning or respawning.

Keep world access, edits and dirty revision acknowledgment on the owning world thread. Mesh rebuilds acknowledge the exact revision they read. Core regression tests share the engine's centralized test versions and run without OpenGL.

The application owns its shared Scene2D skin. Each session owns its world and graphics resources, transferred from progressive loading only when ready. Apply screen changes between frames on the rendering thread.

Implement only the objective requested by the developer.

Do not implement infinite worlds, networking, modding, survival mechanics or community services during this phase unless explicitly requested.

## Architecture guidelines

- Prefer simple and maintainable solutions.
- Separate simulation from rendering.
- World data must not require an OpenGL context.
- Keep reusable engine logic independent from game-specific behavior.
- Prefer composition over deep inheritance.
- Avoid unnecessary abstractions and design patterns.
- Manage LibGDX native resources correctly.
- Keep OpenGL operations on the rendering thread.
- Do not create one renderable object per voxel.

The engine should eventually support headless world simulation without requiring a graphical application.

Do not introduce networking abstractions prematurely.

## Development constraints

The development computer has 4 GB of RAM.

- Keep dependencies minimal.
- Avoid unnecessary background processes.
- Avoid excessive Gradle parallelism.
- Use memory-conscious data structures.
- Avoid premature optimization.
- Prioritize correctness and simplicity.

## Coding conventions

- Use descriptive English names for classes, methods and variables.
- Follow standard Java conventions.
- Keep classes focused on their responsibilities.
- Document non-obvious behavior.
- Follow existing project conventions.

Communicate with the developer in Spanish.

## Testing conventions

- Put unit tests in `src/test/java` and mirror the production packages.
- Use JUnit Jupiter 6.1.3 through the JUnit BOM and AssertJ Core 3.27.7 for fluent assertions. Give test methods descriptive English names and parameterize repeated cases.
- Keep engine unit tests independent of LibGDX and OpenGL.
- Keep test dependency versions in `gradle.properties`. In `engine` and `core`, declare the BOM, Jupiter, and AssertJ as `testImplementation` and the JUnit Platform launcher as `testRuntimeOnly`.
- Configure JUnit Platform and one test fork in the root build for Java modules. Android manages its test configuration separately.
- Add Mockito only when a test genuinely requires mocking. Other new dependencies and version upgrades require developer approval.
- Run the Gradle wrapper with `--max-workers=1` for local verification.

## Development workflow

For each task:

1. Inspect the relevant existing code.
2. Identify the files that need modification.
3. Implement the smallest complete solution.
4. Preserve existing working functionality.
5. Compile and run relevant tests using the Gradle wrapper.
6. Review the resulting Git diff.
7. Report changes, verification results and known limitations.

Request approval before major architectural changes, new dependencies, destructive operations, commits or pushes.

Never discard uncommitted user changes.

Do not claim that tests or graphical verification were performed unless they actually were.

## Commercial requirements

Use original or appropriately licensed code and assets.

Do not copy proprietary source code or assets from other games.

The engine and game licensing strategy remains undecided.

## Scope control

Do not implement future features without explicit authorization.

Do not create empty systems, interfaces or packages merely to anticipate future requirements.

Stop after completing the requested task.

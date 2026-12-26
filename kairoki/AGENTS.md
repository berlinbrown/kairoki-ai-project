# Working on Kairoki

Build an organism that acquires knowledge through experience. Keep implementation in Scala or Java. Preserve the standalone core and the dependency graph in ARCHITECTURE.md.

- Give the controller sensory signals and motor commands only. Never pass coordinates, world objects, resource labels, outcome rules or a mutable body into cognitive code.
- Keep the clock in Lab and deterministic state transitions in Simulation. Use ticks and checkpointed randomness. Wall time is for playback and diagnostics.
- Keep observer overlays out of camera pixels. Bound visual retention. Keep the random baseline available for comparison.
- Bump binary versions or supply migrations when state layouts or generated geometry change. Preserve user data under data/.
- Run sbt test from the build directory. Add replay and boundary tests for behavioral changes. Verify dashboard changes against the running local server and update protocol and experiment documentation.

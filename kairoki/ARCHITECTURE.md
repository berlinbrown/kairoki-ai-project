# Architecture

Each row lists one application or library and its direct sbt project dependencies.

| Project | Depends on | Owns |
|---|---|---|
| core | none | Signals, motor vocabulary, controller, experience history and policy state |
| world | core | Seeded geometry, camera projection, collision, resource timers and pose |
| body | core | Metabolism, gut contents and physiological transitions |
| runtime | core, body, world | Ordered integration and conversion from an ingested item to a meal |
| persistence | runtime | Versioned binary codecs and SQLite transactions |
| neural | none | Standalone spiking population, plasticity and KNL1 checkpoints |
| experiments | runtime, neural | Aggregate metrics, CSV, headless trials and Experiment 001 |
| consoleLab | experiments | Terminal session and scripted examples in kairoki-console |
| server | persistence, experiments | Clock, Javalin HTTP and WebSockets, Java2D display and integration tests |

## Ownership

The neural console owns a separate population and integer millisecond clock. The console and batch entry points share SequenceLab. Each controlled trial creates its own population. The lab never opens the active organism archive, and it can run alongside the server. See the [example](examples/neural-lab/README.md).

A file lock guards the data directory. Lab serializes commands and ticks, and uses a single scheduled executor. Replacing a scheduled job invalidates its generation. No client advances continuous time. Simulated time is the integer tick divided by the run rate. A slow host can fall behind at high speed.

Simulation passes sensory observations into Brain, applies its command in Scene, translates intake, advances Body and completes one experience. The brain's compile classpath excludes the other projects. Keep observer data outside the controller. Replace Scene and Camera at the runtime boundary when connecting hardware.

Camera rasterizes projected spheres against a textured plane with a depth buffer. World dimensions, shadows, lighting and ripple phase use simulation state. The overhead view cuts away nearby obstructing trees. Only the independent first-person projection feeds Vision. Future mesh adapters can replace the primitive drawing inside Camera while preserving item IDs and collision radii.

## Recovery

Each successful tick appends an experience and replaces the latest snapshot in one SQLite transaction. A separate checkpoint slot supports deliberate rewind. The binary v1 layout in Codec includes identity, seed, clock, random stream, held action, body, recent history, pose, changed resource timers, measurements and one camera sample. Geometry is regenerated from the seed. Changing generation order or the codec requires migration or a version bump.

Snapshot v2 retains the v1 payload after the version field and appends the selected autonomous controller, path estimate, most recent sparse activation and forecast, votes, scores, pending motor interval and learned projections in LRU order. The reader upgrades v1 in memory with an empty cortex. Experience rows stay v1. New snapshots require the v2 reader. Motor ordinal order, feature layout and column count are part of the v2 format.

Snapshot v3 appends the autonomous controller name, running error totals and up to 512 remembered state transitions. Versions 1 and 2 load with empty transition memory. State encoding, controller names and transition layout belong to the v3 format. Hypothetical rollouts are temporary. Only completed observations update the graph.

The active file contains a UUID. To revisit an archived run, stop the server and replace that file's contents with the existing directory's UUID without a trailing newline. Checkpoints capture organism state. Operator settings such as playback speed, Scan and manual override are outside the experiment state. A rewind preserves earlier database rows, so tick numbers may repeat in the append log. Use entry order for auditing and separate runs for statistical comparisons.

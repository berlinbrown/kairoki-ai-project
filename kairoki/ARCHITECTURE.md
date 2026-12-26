# Architecture

The monolith has seven sbt projects. Each row lists direct project dependencies.

| Project | Depends on | Owns |
|---|---|---|
| core | none | Signals, motor vocabulary, controller, experience history and policy state |
| world | core | Seeded geometry, camera projection, collision, resource timers and pose |
| body | core | Metabolism, gut contents and physiological transitions |
| runtime | core, body, world | Ordered integration and conversion from an ingested item to a meal |
| persistence | runtime | Versioned binary codecs and SQLite transactions |
| experiments | runtime | Aggregate metrics, CSV and headless trials |
| server | persistence, experiments | Clock, Javalin HTTP and WebSockets, Java2D display and integration tests |

## Ownership

A file lock guards the data directory. Lab serializes commands and ticks, and uses a single scheduled executor. Replacing a scheduled job invalidates its generation. No client advances continuous time. Simulated time is the integer tick divided by the run rate. A slow host can fall behind at high speed.

Simulation passes sensory observations into Brain, applies its command in Scene, translates intake, advances Body and completes one experience. The brain's compile classpath excludes the other projects. Keep observer data outside the controller. Replace Scene and Camera at the runtime boundary when connecting hardware.

Camera rasterizes projected spheres against a textured plane with a depth buffer. World dimensions, shadows, lighting and ripple phase use simulation state. The overhead view cuts away nearby obstructing trees. Only the independent first-person projection feeds Vision. Future mesh adapters can replace the primitive drawing inside Camera while preserving item IDs and collision radii.

## Recovery

Each successful tick appends an experience and replaces the latest snapshot in one SQLite transaction. A separate checkpoint slot supports deliberate rewind. The binary v1 layout in Codec includes identity, seed, clock, random stream, held action, body, recent history, pose, changed resource timers, measurements and one camera sample. Geometry is regenerated from the seed. Changing generation order or the codec requires migration or a version bump.

The active file contains a UUID. To revisit an archived run, stop the server and replace that file's contents with the existing directory's UUID without a trailing newline. Checkpoints capture organism state. Operator settings such as playback speed and manual override are outside the experiment state. A rewind preserves earlier database rows, so tick numbers may repeat in the append log. Use entry order for auditing and separate runs for statistical comparisons.

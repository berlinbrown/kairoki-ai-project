# Kairoki AI

A small animal with a camera, a body and an initially empty history lives in a seeded 50 × 50 m habitat. Three cortical columns learn how visual features change with movement. The organism starts without a map or food classifier.

![Field station showing the overhead scene and 64 by 64 camera](docs/dashboard.png)

## Run locally

Use a recent JDK (25 recommended) and sbt. The build pins Scala 3.9.0 and sbt 2.1.2. The first build downloads JVM dependencies from Maven Central. Run from the directory containing build.sbt.

```sh
sbt test
sbt server/run
```

Open [the field station](http://127.0.0.1:7070/) in Chrome. Press **Run** for autonomous exploration. **Pause** freezes simulation time. **Step +1** applies one action while paused. Selecting a motor holds that command until another motor or **Random** is selected. On a fresh run, try **Eat**, **Step +1**, **Rest**, then **Run** to watch digestion.

**Save** replaces the active organism's named checkpoint. **Restore** returns to that checkpoint paused with the saved autonomous policy. **New run** creates another identity with the same seed. Stop with Ctrl+C. Restarting automatically loads the latest committed tick paused. Local SQLite databases live in `data/<uuid>/`. Keep the whole data directory together when backing up a stopped server.

## Run the standalone neural console

For continuous training, run `sbt 'consoleLab/run --live'`. Press **Ctrl+C** to stop.

From the same directory, run `sbt consoleLab/run` in an interactive terminal. Type `train ABCDEF 20`, then `predict C`. Use `experiment` to compare learning with a frozen control and `quit` to exit. No server is needed.

For a guided example run `sbt 'consoleLab/run --script examples/neural-lab/sequence.lab'`. The [neural lab guide](examples/neural-lab/README.md) covers cell inspection, checkpoints, CSV output and the limits of the experiment.

## Watch the cortex learn

1. Choose **Scan** and **Run** at the default 20 Hz. The head sweeps repeatedly. Wait about 15 simulated seconds.
2. **Pause** and look at the cortical wall. Each column votes for a stored view. Gold cells fired without a correct prediction, mint cells were predicted correctly and violet cells were predicted but silent.
3. Choose **Inspect axons** to see the learned wiring for that view. Hover over a connection for its permanence. The inspector is a snapshot. Refresh after stepping.
4. Choose **Curiosity** and **Run** to let learned predictions influence action selection. **Random** returns to the seeded baseline. Learning continues under all controllers, including manual actions.

## Explore internal simulations

Choose **Plan**, run for 10–20 simulated seconds, then pause. Open **Internal rehearsal** to compare the expected effects of remembered actions. Change the horizon from one to eight ticks. Rehearsal reads memory and leaves the organism, clock and world unchanged.

![Internal rehearsal comparing possible motor sequences](docs/rehearsal.png)

For a camera-free experiment run `sbt 'experiments/run internal.csv --internal'`. This exercises the learner with synthetic internal signals only. The [model](docs/brain-design.md) and [experimental protocol](docs/experiment-design.md) explain the assumptions and controls.

The current reader accepts v1 and v2 snapshots. Older saves start with an empty rehearsal model. Back up the data directory before upgrading because earlier builds cannot read v3 snapshots.

For port 8080 and 40 ticks per second use `sbt 'server/run 8080 40'`. The rate applies to new runs. Restored runs retain their own rate. Supported rates are multiples of 10 from 10 to 200. One server owns each data directory. The API is unauthenticated and intended for trusted local use.

## Server logs

The server prints timestamped events to the terminal. Look for `event=command` for control changes and checkpoints, `event=intake` for consumption and `event=summary` every ten simulated seconds. Summaries include the brain ID, seed, tick, controller, action, energy, health, distance, last step duration, synapse count and learned transition count.

Use `KAIROKI_LOG_LEVEL=debug sbt server/run` for individual ticks including manual steps and collisions. Use `KAIROKI_LOG_LEVEL=warn sbt server/run` for quieter application logs. To keep a copy of the terminal output, run `sbt server/run 2>&1 | tee -a kairoki.log`.

## Work with the platform

- Run `sbt core/packageBin` to package the independent cognitive library.
- Run `sbt 'experiments/run trials.csv 200 42 43 42'` for a reproducibility check. Use a new filename each time.
- Read [architecture](ARCHITECTURE.md), [brain design](docs/brain-design.md), [API and sensors](docs/sensory-protocol.md), [biology](docs/biological-model.md), [experiments](docs/experiment-design.md) and [roadmap](ROADMAP.md).

All application logic runs on the JVM. Scala generates the dashboard markup and CSS, handles form submissions and renders a lossless image stream. No browser scripting, external database or GPU is required. The renderer uses simple procedural geometry on flat ground. The observer stream may skip ticks and is designed for local desktop use. Learned foraging and mesh import remain future work.

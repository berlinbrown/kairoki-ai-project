# Kairoki Neural Laboratory · Experiment 001

Can the timing of spikes teach a recurrent population to associate one sensory pulse with the next? This example runs on the JVM without a browser, server, SQLite file or virtual ecosystem. Run commands from the repository directory containing build.sbt.

## Continuous demo

```sh
sbt 'consoleLab/run --live'
```

One population trains until you press **Ctrl+C**. It switches between ABCDEF and ACEBFD every 15 simulated seconds without resetting the weights. Each line reports elapsed simulated time, full and half cue scores, excitatory and inhibitory spike totals for the latest second, and the number of strengthened connections. Output is paced at about one line per second. Live mode starts fresh and does not save on exit.

## Try the example

```sh
sbt 'consoleLab/run --script examples/neural-lab/sequence.lab'
```

The [script](sequence.lab) probes C before training, teaches ABCDEF, removes half the cue, inspects a neuron and its outgoing connections, then changes the order. With seed 42 the top prediction moves from S to D to E. The initial S comes from random connectivity.

## Work interactively

```sh
sbt consoleLab/run
```

Use a terminal with standard input enabled. Leave off sbt's `-batch` flag for interactive use. Enter these commands at the `kairoki>` prompt.

```text
help
reset 42
predict C
train ABCDEF 20
predict C
predict C 32
activity
neuron 184
synapses 184
save first.knl
train ACEBFD 30
predict C
load first.knl
predict C
experiment
quit
```

Each session starts fresh. Only `save` writes a neural checkpoint. Choose a new filename for each save. Loading replaces the in-memory population. The KNL1 binary format stores the seed, clock, learning flag, voltages, pending currents, spike times, counts and weights. The seed reconstructs wiring and cue assignments. KNL1 is separate from the organism's SQLite snapshots.

`learning off` freezes synaptic changes while continuing neural activity. `step 500` advances 500 simulated milliseconds without external stimulation. `stimulate B` delivers one pulse. The clock advances only on explicit stimulation, training or stepping. Inspecting a cell, probing a prediction or running the independent experiment leaves the session unchanged.

## Run the controlled experiment

```sh
sbt 'consoleLab/run --demo'
sbt 'experiments/run --lab sequence-learning results.csv 42'
```

The demo prints the comparison. The second command also writes a new CSV. Change the final integer to test another seed. Compare with [seed-42.csv](seed-42.csv). Both conditions start with identical wiring, input codes and zero prior spikes. One condition disables plasticity throughout.

| Simulated interval | Procedure |
|---|---|
| 0–24 s | Repeat ABCDEF 200 times, probing before training, after one pass and after training |
| 24–30 s | No stimulation, then probe the original and changed orders |
| 30–60 s | Repeat ACEBFD 250 times, then score both orders |

Each probe tests the six cyclic transitions, including the return to A. The winner competes against all 26 letter ensembles. Full uses all 64 cue cells and Half uses the first 32. Columns E and I are cumulative spike counts. Stronger counts plastic connections above their initial weight. At seed 42 the trained model gets all six original transitions correct after training and after silence. After adapting to the new order it gets all six new transitions and zero original ones. This exposes forgetting when associations conflict.

## Model and limits

- The 1,000 leaky integrate-and-fire cells include 800 excitatory and 200 inhibitory cells. Each has 20 distinct outgoing targets and no self-edge. A seed fixes both the connections and 26 overlapping sensory ensembles.
- Each 1 ms tick integrates the previous tick's current, leaks toward −70 mV with a 10 ms time constant, and fires at −55 mV. A spike resets the cell and suppresses firing for two further ticks. A letter adds a 25 mV equivalent pulse to 64 excitatory cells every 20 ms.
- Excitatory-to-inhibitory connections have weight 5 and inhibitory outputs have weight −4. For an excitatory source whose most recent spike was exactly 20 ms earlier, excitatory targets firing now gain 0.35, and silent targets lose 0.025. Weights stay between 0.65 and 4. This timing rule assumes the stimulus cadence.
- The prediction readout sums outgoing excitatory weights from the cue and averages the resulting input over each candidate ensemble. These are current scores in voltage-equivalent units, not probabilities. The readout does not advance the clock or cause new spikes.
- This experiment measures single-cue successor associations. It cannot resolve two continuations of C based on earlier context. The quiet interval tests short retention, not sleep consolidation. The existing animal controller remains independent.

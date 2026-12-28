# Experiment design

For standalone spiking neural trials see [Experiment 001](../examples/neural-lab/README.md). Those trials use synthetic cue ensembles and a learning-disabled control. The following protocols exercise the organism and cognitive core.

Use the same seeds, tick budget, rate and software revision for each controller. The default 20 Hz trials start with an empty history, the same initial body and a berry within reach. This placement supports manual diagnostics and biases early intake. A day lasts 180 seconds.

Run the following from the build directory.

```sh
sbt 'experiments/run trials.csv 200 42 43 42'
```

Each seed starts an independent random trial that ends at death or the requested tick limit. The output file must be new. The first and third rows should match except for UUID, heap and timing. The batch runner holds state in memory and writes summary rows only. Server trials additionally save full experience histories. Keep operator interventions and software revision with exported data.

Seconds counts simulated survival up to the observation time. Distance counts successful movement in meters. Encountered counts unique item IDs in interaction range, including obstacles. Consumed counts successful meals including regrown items. Spent is cumulative metabolic expenditure. Change columns give terminal minus initial readings. Heap bytes measures the whole JVM. Step milliseconds measures the last server tick including storage or the batch mean without storage. Browser rendering and network delivery have independent rates.

Compare survival distributions across many paired seeds. Retain censored runs that reached the time limit. Report manual interventions separately. Random trials alone cannot demonstrate learning.

## Sensorimotor learning assay

Use a separate output path per protocol. Each command runs three independent 24-second trials at 20 Hz. Scan alternates 12 ticks of right head rotation and 12 ticks of left rotation. The other protocols let the controller choose.

```sh
sbt 'experiments/run scan.csv 480 --scan 42 43 44'
sbt 'experiments/run random.csv 480 42 43 44'
sbt 'experiments/run curiosity.csv 480 --curiosity 42 43 44'
```

Score before updating on each new frame. Each trial has 240 transitions × 12 tile targets. Coverage is the fraction of targets with a prediction. Accuracy is exact cell matches among predictions. Matched persistence copies the previous feature on those same targets. Combined accuracy substitutes persistence wherever the network abstains. Full persistence copies every target. A zero denominator yields zero in the API and an em dash in the dashboard.

Observed arithmetic means across the three seeds for the initial cortical implementation follow.

| Protocol | Coverage | Accuracy | Matched persistence | Combined accuracy | Full persistence | Distance |
|---|---:|---:|---:|---:|---:|---:|
| Scan | 76.5% | 85.7% | 62.6% | 83.9% | 66.3% | 0 m |
| Random | 32.0% | 95.6% | 95.5% | 85.5% | 85.5% | 17.96 m |
| Curiosity | 38.9% | 93.7% | 79.4% | 90.4% | 85.0% | 4.04 m |

The strongest gain occurred during repeated scanning. Random exploration often predicted features that were already stationary. The policies visit different scenes and have different action durations. Compare each predictor with persistence on its own trajectory. Three seeds do not establish generalization, object recognition or a survival advantage. Run a frozen-weight evaluation on unseen trajectories before drawing broader conclusions.

## Internal signal assay

Run `sbt 'experiments/run internal.csv --internal'` with a new output filename. No camera, world, body simulator or SQLite database is opened. Each independent trial uses a fresh Brain. The experiment supplies individual before and after observations, resetting the input between demonstrations. It retains learning across the demonstrations within a trial.

All seven first actions are demonstrated from energy 41 and hunger 61. Six reduce hunger to 59. One costs two energy units. Its demonstrated continuation reduces hunger to 59 and brings energy to 65 under recovery or 40 under weak recovery. Rotate the costly motor across all seven labels. Hold memory fixed and compare one-step and two-step rankings from the initial state. Rankings exclude exploratory draws.

All seven recovery trials preferred immediate relief at depth one and the costly route at depth two. Under weak recovery every depth-two ranking avoided that route. This checks delayed valuation and motor-label independence under fully demonstrated outcomes. It does not establish autonomous discovery.

## Ecosystem check

```sh
sbt 'experiments/run plan.csv 1200 --plan 42 43 44'
sbt 'experiments/run control.csv 1200 42 43 44'
```

Arithmetic means after 60 simulated seconds at 20 Hz follow. Relief MAE is the mean absolute error predicting the next observed change in burden when the state and action have been sampled before. The no-change estimate is evaluated on those same ticks.

| Controller | Distance (m) | Objects consumed | Final energy | Final health | Relief MAE | No-change MAE |
|---|---:|---:|---:|---:|---:|---:|
| Plan | 2.88 | 2.33 | 95.69 | 94.80 | 0.00424 | 0.01260 |
| Random | 44.40 | 4.67 | 89.51 | 94.80 | 0.01218 | 0.02447 |

Plan traveled much less and consumed fewer resources. It finished with more energy on average. Initial forage, different action durations and the short horizon make these exploratory results. Compare prediction error with each controller's own no-change estimate because their trajectories differ.

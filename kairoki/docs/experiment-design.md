# Experiment design

Use the same seeds, tick budget, rate and software revision for each controller. The default 20 Hz trials start with an empty history, the same initial body and a berry within reach. This placement supports manual diagnostics and biases early intake. A day lasts 180 seconds.

Run the following from the build directory.

```sh
sbt 'experiments/run trials.csv 200 42 43 42'
```

Each seed starts an independent random trial that ends at death or the requested tick limit. The output file must be new. The first and third rows should match except for UUID, heap and timing. The batch runner holds state in memory and writes summary rows only. Server trials additionally save full experience histories. Keep operator interventions and software revision with exported data.

Seconds counts simulated survival up to the observation time. Distance counts successful movement in meters. Encountered counts unique item IDs in interaction range, including obstacles. Consumed counts successful meals including regrown items. Spent is cumulative metabolic expenditure. Change columns give terminal minus initial readings. Heap bytes measures the whole JVM. Step milliseconds measures the last server tick including storage or the batch mean without storage. Browser rendering and network delivery have independent rates.

Compare survival distributions across many paired seeds. Retain censored runs that reached the time limit. Report manual interventions separately. Random trials alone cannot demonstrate learning.

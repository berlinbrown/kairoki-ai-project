# Sensory and observer protocol v1

For decision n the input tick is n−1 and the outcome tick is n. Touch reports blocked movement. Motion reports actual meters, body turn and relative head turn in radians. Internal state is Vitals. Vision is 64 × 64 pixels, row-major RGB8 from the upper left. The initial observation has an image. A new image arrives every hz/10 ticks. Other ticks have no new visual signal. The display retains the most recent sample. Signals count newly completed samples, including three nonvisual signals per tick. Extend Signal and Observation.extra for audio, smell or temperature.

## HTTP

The versioned JSON response includes v, event, id, tick, hz, running, speed, mode, motor, alive, brightness, focus, drive, predictedEnergyChange and the experiment fields. Motor is the last applied command. Brightness is −1 when no fresh outcome image exists. Reads share one observer schema.

| Method | Path | Effect |
|---|---|---|
| GET | /v1/brain, /v1/body, /v1/metrics | Inspect one snapshot |
| GET | /v1/export.csv | Header and current measurement row |
| POST | /v1/create?value=42 | New UUID and optional signed 64-bit seed |
| POST | /v1/reset | New UUID with current seed |
| POST | /v1/start, /v1/resume, /v1/pause | Change playback |
| POST | /v1/step | Advance while paused |
| POST | /v1/speed?value=4 | Select 1, 2, 4 or 8 |
| POST | /v1/manual?value=Forward | Hold Forward, Left, Right, LookLeft, LookRight, Eat or Rest |
| POST | /v1/random | Select the random policy |
| POST | /v1/curiosity | Select exploration driven by learned predictions |
| POST | /v1/plan | Select the four-tick rehearsal controller |
| GET | /mind?depth=4 | Inspect internal alternatives in the browser |
| GET | /v1/mind?depth=4 | Read a JSON rehearsal without advancing time |
| POST | /v1/scan | Alternate LookRight and LookLeft every 12 ticks |
| GET | /cortex | HTML snapshot of the current view's outgoing synapses |
| POST | /v1/checkpoint, /v1/restore | Save or load the single named slot |

Invalid commands return 400. A missing checkpoint, stepping during playback or advancing a dead organism returns 409. The HTML dashboard uses form adapters under /controls, a multipart PNG stream at /live and a still image at /frame.png.

The JSON cortex object includes trace, active, forecast and votes. A zero trace or vote denotes no match. Active and forecast arrays hold cell IDs for the most recent completed image. The first image has no forecast. Top-level corticalFrames, traces, synapses, targets, predicted, hits, coverage, accuracy, matchedPersistence, combinedAccuracy and persistence also appear in CSV. Rates are fractions. Mode reports the active controller. The curiosity flag records the underlying autonomous policy even during manual and scan overrides.

Depth defaults to 4. Values outside 1–8 return 400. The rehearsal response includes id, tick, context, depth, alternatives in descending value order and unknown motors. Each alternative reports motor, samples, immediate mean relief, discounted value, likely successor ID, that successor's empirical probability and a representative route. The route follows the most frequent successor at each step. The value includes **all** observed successor branches. Before the first completed step, context is null and alternatives is empty.

Metrics, WebSocket activity and CSV now include planning, transitions, reliefTests, reliefMAE and noChangeMAE. Planning indicates the underlying Plan policy even under manual control. Errors report zero when there are no scored predictions.

## WebSocket

Connect to ws://127.0.0.1:7070/v1/live. Every 100 ms the server sends a JSON activity snapshot and the latest binary sample. The envelope contains version byte 1, signed big-endian 64-bit sample tick and 12,288 RGB bytes. Samples can repeat or skip under pause or acceleration. Use the SQLite record for complete action history.

An inbound binary envelope may replace the next camera sample only when paused immediately before a capture tick. The server accepts one pending sample and replies with a v and accepted JSON object. Step to apply it. This input cannot move the clock. External frames must be supplied again to reproduce an externally driven run. Use the in-process sensory interface for cognitive code. The socket also exposes privileged researcher measurements.

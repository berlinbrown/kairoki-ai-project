# Brain design

Construct a Brain from Memory with a unique ID, zero age and signal count, a seed, Motor.Rest and zero remaining ticks. A Controller accepts one Observation through decide and one resulting Observation through complete. Its FIFO allows one outstanding decision. Snapshot is valid only between actions. In the library the caller owns sensory buffers and must leave them unchanged during processing.

The default policy advances a 64-bit linear congruential generator at the end of each action hold. Forward has five of twelve draws. Eat has two and the remaining commands have one each. Eating lasts one tick. Other commands last 5–17 ticks. This distribution is independent of the scene and the sensed values.

Working state contains the current action and hold counter. Each episode stores before and after perceptions, the motor, sequence and manual flag. The default retention is 32 episodes, configurable through Brain's capacity parameter. Image processing keeps mean unsigned RGB intensity. Persistent experiences contain no image arrays.

Baseline still reports the mean energy change for the last motor, a priority signal and a drive estimate from internal deficits. The cortical network separately learns sensory transitions. Its predictions concern discrete camera features.

## Research basis and limits

[Hawkins, Ahmad and Cui (2017)](https://www.frontiersin.org/journals/neural-circuits/articles/10.3389/fncir.2017.00081/full) propose combining features with location signals in cortical columns and using lateral connections to resolve ambiguity. Monty's [learning modules](https://docs.thousandbrains.org/docs/learning-modules) combine sensory evidence over movement. Its [reference frame transformations](https://docs.thousandbrains.org/docs/reference-frame-transformations) let modules reason about object pose.

Kairoki borrows the ideas of movement-conditioned prediction and voting. Each column reads a separate camera strip. A shared trace represents a local view in a frame anchored at the start of a run. The model has no object-centered coordinate transform, learned 3D object graph, explicit cortical laminae or biophysical action potentials. The cortical wall is an activity display. Cells, axons and dendritic branches are discrete computational abstractions. All numeric thresholds below are design choices.

## From photons to predictions

1. **Encode.** Three vertical strips each contain four tiles. Each tile activates one of 32 cells from four luminance bins, four dominant-color bins including gray and two horizontal contrast bins. This yields 12 active cells out of 384. Cell IDs include tile position. The initial frame seeds the model once. Subsequent frames arrive at 10 Hz.
2. **Integrate.** Every tick updates a private path estimate from measured displacement, yaw change and head rotation. A blocked step adds zero distance. The code has no access to world coordinates or labels.
3. **Predict.** The previous view and the motor held during the interval select a projection. Each column has its own branch. A firing source cell sends its ID along an axon. Connections with permanence at least 4 transmit. At least three active connections must converge on a target. Each tile selects its strongest qualifying target by summed permanence, breaking ties by lower cell ID. The projection can abstain. Mixed-command intervals abstain and skip training.
4. **Score, then adapt.** The prediction uses only the previous activation and motor. The new sample supplies the target. Coactive source and target cells start a synapse at 3 or strengthen it by 3 up to 15. An active input paired with a silent target loses 2. Synapses reaching zero disappear. Each branch retains at most 64 edges. Unused inputs do not decay.
5. **Vote.** Candidate views must be within 0.65 estimated meters and 0.32 radians of the current viewing direction. Each column votes for its best candidate with at least three of four local features matching, preferring recent ties. Two votes reactivate a trace and gate its outgoing projections. Otherwise a new trace is allocated. At most 128 views survive in least-recently-used order. Eviction also removes their connections.

## Choosing actions

Random ignores cortical output. Curiosity holds a command until an image arrives. For each candidate motor it adds an exploration bonus of 1 / √(1 + trials from this view) to 0.65 times the fraction of all 12 tiles predicted to change. A seeded cyclic ordering resolves ties. This can favor head movements over locomotion. It optimizes neither nutrition nor survival. Scan is a controlled head-motion sequence. Manual commands override autonomous selection.

The inspector shows the current trace's learned outgoing connections for each observed motor. The dashboard compares the last completed forecast against what actually arrived. These address different time intervals.

![Axon inspector showing actual source cells, synaptic connections and predicted outputs](axons.png)

## Internal state and rehearsal

Kairoki's internal simulations run entirely inside the core library. The planner receives no physical scene, food category, future sensor stream or external reward. It learns under all control modes. Its objective and initial state encoding are designed by the developer.

Each tick combines the latest cortical activation with internal signals. Context uses the third tile of each column, including a distinct code for absent vision. Eight binary indicators encode contact, nonempty stomach, pain, energy below 40, hydration below 40, fatigue above 60, hunger above 60 and depleted health. Similar sensations can share one context across locations. This compression can also merge states with different consequences.

The physiological burden is the sum of squared energy, hydration and health deficits plus squared hunger, fatigue and pain, divided by 100. Relief is burden before a step minus burden afterward. The model stores counts and mean relief for each observed combination of source context, motor and successor context. It retains the 512 most recently updated combinations. A prediction is scored before inserting the new outcome, and only when that source and action have prior data.

For each known action, rehearsal calculates mean immediate relief plus 0.9 times the expected best continuation value. Each successor is weighted by its observed frequency. The continuation value is zero at the horizon or an unseen state. Search is bounded by depth and caches repeated subproblems for one query. Rendered sequences show one likely path. They never enter the experience log.

Plan repeats this evaluation every tick with a four-tick horizon. It tries unobserved actions first. Once all have samples it takes a seeded exploratory draw roughly one tick in eight and otherwise selects the highest value. Each action lasts one tick. At 20 Hz this looks ahead only 0.2 seconds. Digestion, delayed discomfort and long-term survival can take much longer. The model can assign an effect of prior behavior to the latest action. A low prediction error alone cannot establish causation or a useful survival strategy.

# Brain design

Construct a Brain from Memory with a unique ID, zero age and signal count, a seed, Motor.Rest and zero remaining ticks. A Controller accepts one Observation through decide and one resulting Observation through complete. Its FIFO allows one outstanding decision. Snapshot is valid only between actions. In the library the caller owns sensory buffers and must leave them unchanged during processing.

The default policy advances a 64-bit linear congruential generator at the end of each action hold. Forward has five of twelve draws. Eat has two and the remaining commands have one each. Eating lasts one tick. Other commands last 5–17 ticks. This distribution is independent of the scene and the sensed values.

Working state contains the current action and hold counter. Each episode stores before and after perceptions, the motor, sequence and manual flag. The default retention is 32 episodes, configurable through Brain's capacity parameter. Image processing keeps mean unsigned RGB intensity. Persistent experiences contain no image arrays.

Cognition provides replaceable measurements. Baseline prioritizes touch, then fresh vision, movement and internal state. Drive is the maximum current deficit. Associations group recent episodes by motor. The prediction for another use of that motor is its mean observed energy change. Learning currently appends to the bounded history. None of these measurements steers exploration. Future Hebbian or predictive processing can use this boundary. Implement action selection in Policy and persist any new learned parameters before comparing a reinforcement learner to Explore.

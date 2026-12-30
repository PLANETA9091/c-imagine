# Real-input 16-panel private stress control

Sixteen original Create Copycat panels placed and mined by real stock
Minecraft 26.3 hand input, not synthetic server block writes. Vanilla
stone floor and anchors only are prepared by the test fixture.

- Original route: 16 panels, 576 Shulkers, 576 Interaction targets.
- Exact column merge: 16 panels, 576 Shulkers, 96 Interaction targets.
- Both routes removed every panel and returned entity counts to zero.
- Three 101-tick steady windows per route. Median of mean durations
  5.2344 ms vs 3.6155 ms; about 31% lower in this single sequential
  comparison. Median tick duration 4.6756 ms vs 3.2199 ms.
- The highest sampled steady tick is 30.0877 ms off, 18.6100 ms on.
  None exceeded 50 ms in these windows. Placement time is separate.

Order OFF then ON can favor the warmer JVM. This is measured private
fixture progress, not a universal improvement claim or an owner rollout.
The owner-connected arch and original modded source comparison remain
separate. Shulker collision generation and shape are unchanged.

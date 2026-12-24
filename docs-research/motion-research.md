# Motion & component research (UI kit v2)

Searched GitHub with `gh api search/repositories` (repo READMEs were not reachable from this session, so licences come from search metadata). **No code was copied.** Every piece is a fresh reimplementation on the Android framework, using our existing `Spring` class.

| Repo | Licence (per GitHub) | Idea taken |
|---|---|---|
| facebookarchive/rebound (5.3k★) | NOASSERTION (BSD-style, archived) | Tension and friction springs that drive touch-follow and release. We already had this; reused for SwipeRow, StepPager and the odometer. |
| facebookarchive/pop (19.5k★) | NOASSERTION (BSD-style, archived) | When a gesture ends, the spring starts from the finger's fling velocity. Swipe, pager and scroll settles keep that velocity. |
| pmndrs/react-spring (29k★) | MIT | Interruptible springs: a new target never jumps. Springs keep their velocity when re-targeted. |
| material-components-android (17.5k★) | Apache-2.0 | Material motion: container transform (bounds plus corner radius morph, content fade at 30–100%), shared axis, fade through; durations of 250–400 ms. Navigator gains `Transition.CONTAINER`. |
| HeroTransitions/Hero (22.5k★) | MIT | The tapped element "becomes" the next screen, starting from its window rect. |
| barvian/number-flow (8k★) | MIT | Digit-by-digit rolling numbers with tabular figures, each column moving on its own (OdometerText). |
| facebookarchive/shimmer-android (5.3k★) | NOASSERTION (BSD-style) | A gradient band sweeps across skeleton shapes. We use a subtle, low-contrast version (Shimmer). |
| DanielMartinus/Konfetti (3.4k★) | ISC | Particle bursts with gravity, drag and fade. Gave us the small particle ring in CheckBurst. |
| airbnb/lottie-android (35.8k★) | Apache-2.0 | The success-check grammar: the circle draws, the check strokes in, then a burst. Rebuilt with path measure, no JSON. |
| brnunes/SwipeableRecyclerView (Apache-2.0), SSJetpackComposeSwipeableView (MIT) | — | Swipe to dismiss with a threshold, then reveal, commit and collapse. Only horizontal drags are intercepted. |
| iOS UIScrollView behaviour (no repo) | — | Rubber-band formula `f(x) = (1 − 1/(x·c/d + 1))·d` with c ≈ 0.55. Used for overscroll and the swipe edge. |

## Rules applied
- Every motion gives feedback, continuity or attention, and lasts 400 ms or less. Celebrations (CheckBurst, confetti) are the exception.
- When `Motion.reduced` is on, animations jump to their end states.
- Haptics: a tap on crossing a threshold, success on commit, error on reject.
- Battery: looping views stop redrawing when they are off screen or hidden (FrameGate). Pip idles at 30 fps.

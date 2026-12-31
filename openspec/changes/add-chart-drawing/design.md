# Design

## Context

Correct candles exist, and the Bitcoin screen shows a placeholder.

## Goals / Non-Goals

**Goals:**
- One Swift file knows how the chart is drawn, so the tool can be replaced.

**Non-Goals:**
- Comparing more than the three options below.
- Indicators and drawings on the Bitcoin screen.

## Decisions

1. **Positions are worked out in our own code** and tested with known answers, so a wrong picture can be traced to either the sums or the drawing.
2. **The tool is chosen by the test below, not by opinion.**

Test three options, in this order:

1. **TradingChart** (`github.com/pavellunev/trading_chart`), a free (MIT) SwiftUI library built on Swift Charts. It is the only one with drawing tools and indicators included.
2. **Swift Charts** from Apple, with our own code.
3. SwiftUI **`Canvas`**, with our own code.

Use no other chart library. DGCharts and KSChart are UIKit, TradingView's library runs in a web view, SciChart needs a paid licence, and ChartKit and CandleKit offer less than TradingChart.

Build one small throwaway screen per option, in a Release build. Check on the simulator first, and on a real iPhone before release. Use the same saved candles, 150 on screen, 4 live updates a second, and the gestures in 3.4. **Use the first option that passes every check**, and stop there. Record the measured results here.

**The iPhone:** the owner's own, with a free Apple account. Test apps stop opening after 7 days and are then installed again. A free account allows only a few test apps at a time, so the throwaway chart app uses the Debug build's bundle ID. Write the model and iOS version beside every measured number.

| Check | Pass |
|---|---|
| Swipe and pinch smoothness | Within N-9 |
| Pinch | The point between the fingers stays in place |
| Glide | As in C-55 |
| New candle while scrolled back | The view does not move |
| Older page added | The view does not move |
| Candles and labels | Match C-16 to C-23 and C-39 |
| VoiceOver | Meets C-37 |
| Ruler | Can be added as in C-47 without changing the library's code |
| Library only: its own tests | All pass on a local Mac |
| Library only: its code | No network requests, no tracking, no other libraries. The owner has read it and understands how it draws, zooms and scrolls |

The small Home candles (F-84) always use SwiftUI `Canvas`, whichever option wins.

### Simulator result: `Canvas`

iPhone 17e simulator, iOS 27.2, Release build, on a Mac. 150 candles and 4 updates a second. Each number is the lowest and highest of three rounds.

| | TradingChart 0.1.4 | Swift Charts | `Canvas` |
|---|---|---|---|
| CPU while watching, of one core | 24 to 25% | 6 to 8% | **1 to 2%** |
| CPU while moving | 37 to 42% | 68 to 73% | **16 to 20%** |
| Frames a second while moving, of 60 | 48 to 50 | 43 to 48 | **60** |
| Late frames while moving | 121 to 143 ms/s | 100 to 144 ms/s | **0 ms/s** |
| Memory of the test app | 34 MB | 28 MB | 29 MB |
| No blank space where Binance has no candles (C-23) | **Fails** | Passes | Passes |
| The point between the fingers stays in place (C-25) | **Fails**: it zooms around the middle | Same touch code as `Canvas`, not tried by hand | Passes |
| Swipe glides, and a new candle or older page does not move the view | Glides, the rest was not tried | Same touch code as `Canvas`, not tried by hand | Passes |
| Its own tests | All pass | - | - |

- TradingChart places candles by time, so the 80 minutes without Binance on 24 March 2023 stay blank. This cannot be turned off without changing its code. It has no network requests, tracking or other libraries.
- "Late frames" is a simple count of the time between frames on the main thread. It is not Apple's hitch time, so it does not prove N-9.
- **Simulator speed does not prove phone speed.** The iPhone test decides N-9, N-10 and the final N-18.
- Not checked for any option: VoiceOver (C-37), the crosshair by touch, the ruler, and iPad.

## Risks / Trade-offs

- [`Canvas` is not smooth enough on the iPhone] → Stop and show the owner the numbers.

## Open Questions

The final CPU limit (N-18), from the iPhone test. How many price lines to show when 3 or 4 is not possible (C-19): group 2 waits for this answer.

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

Build one small throwaway screen per option on a real iPhone, in a Release build. Use the same saved candles, 150 on screen, 4 live updates a second, and the gestures in 3.4. **Use the first option that passes every check**, and stop there. Record the measured results here.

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

**What we know about TradingChart so far**, from its page and package file only: version 0.1.4, first released in October 2026, 9 commits, one author, no other libraries, its own test suite. It has not been built or run here.

## Risks / Trade-offs

- [The library has one author and is new] → It is pinned, used in one file, and the owner reads its code first.
- [None of the options is smooth enough] → Stop and show the owner the numbers.

## Open Questions

Which tool wins, and the CPU limit (N-18). Both are answered by group 1 and written into the specs before group 2 starts.

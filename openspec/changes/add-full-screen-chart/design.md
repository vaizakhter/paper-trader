# Design

## Context

The chart on the Bitcoin screen works. There is no picture of full screen in `design/`, so the drawing in the spec is the only layout.

## Goals / Non-Goals

**Goals:**
- The same chart, larger, with nothing loaded again.

**Non-Goals:**
- Trading from full screen.
- Building our own indicators or drawing tools.

## Decisions

1. **Full screen shows the same chart object**, so interval, zoom and position cannot differ.
2. **The ruler's sums are Kotlin**, tested without a screen.
3. **Drawings are never money data.** They stay in the library's own storage, so a fault there cannot reach balances.

**Only if TradingChart wins the iPhone test in the design of `add-chart-drawing`.** Otherwise do not build C-50 to C-54, and the Tools button is replaced by a Ruler button.

## Risks / Trade-offs

- [A drag could mean measure or move] → While Ruler is on, one finger only measures.

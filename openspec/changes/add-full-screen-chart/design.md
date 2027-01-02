# Design

## Context

The chart on the Bitcoin screen works. There is no picture of full screen in `design/`, so the drawing in the spec is the only layout.

## Goals / Non-Goals

**Goals:**
- The same chart, larger, with nothing loaded again.

**Non-Goals:**
- Trading from full screen.
- Indicators and drawing tools other than the ruler.

## Decisions

1. **Full screen shows the same chart object**, so interval, zoom and position cannot differ.
2. **The ruler's sums are Kotlin**, tested without a screen.
3. **A Ruler button, no Tools menu.** `Canvas` draws the chart, so there is no library with drawing tools. C-50 to C-54 are removed.

## Risks / Trade-offs

- [A drag could mean measure or move] → While Ruler is on, one finger only measures.

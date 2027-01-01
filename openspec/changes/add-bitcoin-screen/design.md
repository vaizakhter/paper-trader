# Design

## Context

The chart is separate from trading: trades never use a chart price, and a broken chart never blocks a trade. The candles and the chart are built after trading, so this feature shows a placeholder where the candles will be.

## Goals / Non-Goals

**Goals:**
- A screen with the live price, the time tabs, Buy and Sell.

**Non-Goals:**
- Loading candles (`add-candle-data`), and drawing them or reacting to touch (`add-chart-drawing`).

## Risks / Trade-offs

- [The screen looks unfinished until the chart is drawn] → Accepted. The price, Buy and Sell work.

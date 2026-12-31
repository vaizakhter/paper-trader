# Design

## Context

Balances and the live price exist, but no screen shows them. The pictures are in `design/home.png`.

## Goals / Non-Goals

**Goals:**
- Balances visible before the network answers.
- One state object from Kotlin, so Swift decides nothing.

**Non-Goals:**
- The BTC/USD card's tap and small candles, and the Order history row. They come with the features they open.
- A percentage, a graph of the total, or the last orders.

## Decisions

1. **Kotlin sends finished text.** Home gets strings, colours by meaning (up, down, quiet) and what is loading. It never gets a number to work with (K-16).
2. **Home appears in steps.** Balances come from the database, then the price. Neither waits for the other.

## Risks / Trade-offs

- [The bottom half looks empty] → Accepted for a calm screen.

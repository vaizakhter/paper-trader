# Design

## Context

For comparison, measured once on 31 December 2026 on one network: a candle request took 1.4 s, and opening the WebSocket took 0.7 and 1.2 s. Every feature is on `main` with its own proof. What needed a real iPhone is still Not proven.

## Goals / Non-Goals

**Goals:**
- Every ID is Pass on one final commit.

**Non-Goals:**
- New features.

## Decisions

1. **Everything is verified again on the final commit**, because proof belongs to a commit (V-15).
2. **The verifier is tested first** with five hidden bugs (V-17).
3. **A missed budget is written in the README with its measured value.** It is never hidden and never rounded into a pass.

## Risks / Trade-offs

- [Test apps on a free Apple account stop opening after 7 days] → Install again just before measuring.
- [A check finds a fault] → Fix it in a small pull request and verify that feature again.

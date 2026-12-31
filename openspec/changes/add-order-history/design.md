# Design

## Context

Every order is already saved. Nothing lists them. Pictures are in `design/order-history.png`.

## Goals / Non-Goals

**Goals:**
- No order missing or shown twice, whatever arrives while the user scrolls.

**Non-Goals:**
- Searching, exporting or deleting orders.

## Decisions

1. **Pages continue from the last order number, not from a row count.** With a row count, a new order moves every row and one is shown twice.
2. **The database filters.** Filtering only the loaded rows would hide older matches.
3. **No extra database index.** With 100,000 orders the slowest filter took 3.6 ms on a Mac.

## Risks / Trade-offs

- [A new order arrives while a page loads] → T-17 plays this at random and compares the rows with the ledger after every event.

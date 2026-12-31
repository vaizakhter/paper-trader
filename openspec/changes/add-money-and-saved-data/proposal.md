# Proposal

Feature 2 of 10. Needs: 1 setup-project.

## Why

Losing or inventing money is the worst thing this app can do. The sums and the ledger come first, without any screen, so they can be tested millions of times.

## What Changes

- Types for cents, satoshis and price, and every rounding rule.
- Reading typed amounts and writing every number, date and time for the phone's region.
- Tables, settings, opening, first balances and start fresh.
- Saving an order and both balances together, exactly once.
- Replaying the ledger at each start.

## Capabilities

### New Capabilities
- `money`: The sums of the app: how amounts are stored, traded and rounded, so that no cent or satoshi is lost.
- `number-format`: How amounts, dates and times are read from the user and shown in the phone's region.
- `saved-data`: What is kept on the phone, how orders are saved exactly once, and how balances are proven to match the history.

### Modified Capabilities

None.

## Impact

New: `shared/.../money`, `shared/.../storage`, the database tables, `tools/check-ledger`. Adds SQLDelight queries. No screens.

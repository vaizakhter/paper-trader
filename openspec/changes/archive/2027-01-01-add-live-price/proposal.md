# Proposal

Feature 3 of 11. Needs: 1 setup-project.

## Why

Every trade fills at the live price, so the app must know at each moment whether the price is really live. A frozen or lost connection must never look live.

## What Changes

- Reading Binance messages and deciding which prices are good.
- The state machine, the 10-second rule and the single queue.
- Connecting, retrying, waiting for Binance and the backup host.
- Status words and the speed limits.

## Capabilities

### New Capabilities
- `live-price`: The live BTC price from Binance: when it is safe to trade on, how it recovers and what the user is told.

### Modified Capabilities

None.

## Impact

New: `shared/.../price`, the fake Binance server in `fakes/`. Adds Ktor's WebSocket and HTTP client.

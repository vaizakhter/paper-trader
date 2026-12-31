# Proposal

Feature 6 of 10. Needs: 2 add-money-and-saved-data, 3 add-live-price, 5 add-bitcoin-screen.

## Why

This is what the app is for. An order must fill once, at the price of that moment, and the user must always know what happened.

## What Changes

- The order ticket: amounts, units, percentages and when the button works.
- The order state machine and the engine.
- Confirm, receipt, failures and their exact words.
- The banner when the sheet is closed.

## Capabilities

### New Capabilities
- `trading`: Placing a practice order: the ticket, the confirmation, the result, and an order that runs exactly once.

### Modified Capabilities

None.

## Impact

New: `shared/.../orders`, `iosApp/Ticket`, the banner.

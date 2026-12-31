# Open questions

Only the owner answers. After an answer, the spec changes first, then the test, then the code.

| # | Question | Requirement | Blocks | Answered by |
|---|---|---|---|---|
| 1 | Which tool draws the chart? | C-35 | `add-chart-drawing`, `add-full-screen-chart` | The iPhone test in the design of `add-chart-drawing` |
| 2 | What is the CPU limit? | N-18 | `release-check` | The same test |
| 4 | When is the verifier tested with five hidden bugs? V-17 says before its first use, but money, orders and live price do not exist in feature 1. Options: (a) use bugs in the parts that exist, and all five before release, (b) start after feature 6 | V-17 | The proof of `setup-project` | Owner |
| 5 | How does the app read balances, save the last price and save an order whose price was lost? The `Ledger` in the design has no function for these, and `save` always needs a price | F-25, F-65, M-10 | `add-money-and-saved-data` | Owner |
| 6 | An order that already filled is sent again while the price is not live. F-66 checks the key before the price, but the engine takes a price before it calls `save`. Options: (a) let `save` accept "no price" and check the key first, (b) look for the key before taking a price | F-66, F-59 | `add-money-and-saved-data`, `add-trading` | Owner |
| 7 | How does Home go back to the gray bars during Try again and Start fresh? SM-6 has no event that returns to `Loading`. Option: add that event | SM-6, F-95 | `add-home` | Owner |

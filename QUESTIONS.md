# Open questions

Only the owner answers. After an answer, the spec changes first, then the test, then the code.

| # | Question | Requirement | Blocks | Answered by |
|---|---|---|---|---|
| 1 | Does `Canvas` also pass on a real iPhone? | C-35 | `release-check` | The iPhone test, CT-9 |
| 2 | What is the final CPU limit? 10% is for the simulator | N-18 | `release-check` | The same test |
| 3 | Which words show when the price moves while the Confirm order step is open and the order would now return less than 1 cent or 1 satoshi? Proposed, and in the table: "Price moved" and "The amount is now too small. Nothing was traded." To see it: sell a whole balance of a few satoshis and let the price fall. Another answer: "The amount is now too small." alone | F-28, F-56 | The proof of `add-trading` | The owner |

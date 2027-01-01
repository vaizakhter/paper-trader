# Open questions

Only the owner answers. After an answer, the spec changes first, then the test, then the code.

| # | Question | Requirement | Blocks | Answered by |
|---|---|---|---|---|
| 1 | Does `Canvas` also pass on a real iPhone? | C-35 | `release-check` | The iPhone test, CT-9 |
| 2 | What is the final CPU limit? 10% is for the simulator | N-18 | `release-check` | The same test |
| 3 | How large can an amount get on Home? At the largest text size, a profit above about $100 million breaks inside the number. Above about $922 million of bitcoin, the sum does not fit, and Home shows gray bars for ever. Nobody gets there from $10,000 at real prices. Answers: accept it and write the limit down, or fix it | "What Home shows in each state" | `release-check` | The owner |

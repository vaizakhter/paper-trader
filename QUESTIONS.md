# Open questions

Only the owner answers. After an answer, the spec changes first, then the test, then the code.

| # | Question | Requirement | Blocks | Answered by |
|---|---|---|---|---|
| 1 | Does `Canvas` also pass on a real iPhone? | C-35 | `release-check` | The iPhone test, CT-9 |
| 2 | What is the final CPU limit? 10% is for the simulator | N-18 | `release-check` | The same test |
| 3 | How many price lines, when 3 or 4 is not possible? With steps of 1, 2 or 5, about 1 in 5 views of real 1h candles has no step that gives 3 or 4. Example: a range of $560 gives 5 or 6 lines at $100, and 2 or 3 at $200. Possible answers: allow 2 to 5 lines, which always works, or also allow steps of 2.5 | C-19 | `add-chart-drawing` group 2 | The owner |

# number-format Specification

## Purpose

How amounts, dates and times are read from the user and shown in the phone's region.

## Requirements

### Requirement: F-20 Reading a typed amount

MUST: Accept the decimal separator of the user's region. Reject over 2 decimals for USD or 8 for BTC.

#### Scenario: Reading a typed amount

- **WHEN** a German phone types "0,5" for BTC
- **THEN** it is read as 0.50000000 BTC, and 9 decimals are refused

### Requirement: F-96 Numbers and time follow the region

MUST: Every number uses the separators of the phone's region, and every time uses the phone's 12 or 24-hour setting. This includes chart labels, banners and VoiceOver. The app's text stays English, digits are always 0 to 9, "$" always comes first, and a minus goes before it: "-$500.00". Dates always look like "31 Dec 2026". Other examples in the specs show the US separators with a 24-hour clock.

#### Scenario: Numbers and time follow the region

- **WHEN** $1,234,567.89 is shown with the India setting
- **THEN** it reads "$12,34,567.89"

### Requirement: F-97 Region never changes a value

MUST: Region changes only how a number looks, never its value. Saved data and sums use whole cents and satoshis (F-13). If the user changes the region or clock setting, the app shows it when it returns to the screen, and an amount being typed keeps its value.

#### Scenario: Region never changes a value

- **WHEN** the user types 0.5 BTC and then changes the phone's region
- **THEN** the amount is still 50,000,000 satoshis

### Requirement: F-98 Pasted text is never guessed

MUST: Pasted text of two or more characters may have a "$", spaces around it, and the region's thousands separators if they are in the right places. Anything else in such a paste shows "Check the amount". Never guess: in the US "1.000,50" is refused, not read as 1. A one-character edit is typing and follows F-50.

#### Scenario: Pasted text is never guessed

- **WHEN** "1.000,50" is pasted on a US phone
- **THEN** "Check the amount" shows and no amount is set

### Requirement: Region examples

The app MUST match everything below.

| Region | $10,009.73 | $1,234,567.89 | 0.00978951 BTC | 14:32 |
|---|---|---|---|---|
| United States | $10,009.73 | $1,234,567.89 | 0.00978951 BTC | 2:32 PM |
| Germany | $10.009,73 | $1.234.567,89 | 0,00978951 BTC | 14:32 |
| India | $10,009.73 | $12,34,567.89 | 0.00978951 BTC | 2:32 PM |

The times show each region's usual setting. The phone's own setting wins.

The 24-hour clock has two digits for the hour: "09:05". The day of a date has no 0 in front: "1 Jan 2027". Months have three letters, so September is "Sep".

**Reading an amount.** Text that can only mean one amount is read, and anything else is refused.

| Text | Read as |
|---|---|
| "0." and "5." while typing, ".5", "007" | 0, 5, 0.5 and 7 |
| Digits of another alphabet, such as Arabic ones | The same digits from 0 to 9 |
| Digits of a few rare alphabets that Kotlin stores as two characters, such as Adlam and Chakma | Refused |
| Pasted "$500", with or without spaces around the whole text | $500.00 if the amount is in USD. Refused if it is in BTC |
| Pasted "0.5 BTC" | 0.50000000 BTC if the amount is in BTC. Refused if it is in USD |
| Pasted "$ 500", "500$" or "500 $" | Refused |
| Typed "$" or thousands separator | Refused. The ticket never lets them in, because it ignores such characters (F-50) |
| Nothing, or only a decimal separator | Refused |

#### Scenario: Example

- **WHEN** each amount is shown and then read back in each region
- **THEN** the text equals the table and the value is unchanged

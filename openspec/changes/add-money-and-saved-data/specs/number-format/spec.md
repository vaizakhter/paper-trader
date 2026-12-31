# Spec Delta

## Purpose

How amounts, dates and times are read from the user and shown in the phone's region.

## ADDED Requirements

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

MUST: Pasted text may have a "$", spaces around it, and the region's thousands separators if they are in the right places. Anything else shows "Check the amount". Never guess: in the US "1.000,50" is refused, not read as 1.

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

#### Scenario: Example

- **WHEN** each amount is shown and then read back in each region
- **THEN** the text equals the table and the value is unchanged

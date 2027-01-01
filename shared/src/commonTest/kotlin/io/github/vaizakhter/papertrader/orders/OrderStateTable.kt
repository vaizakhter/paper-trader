package io.github.vaizakhter.papertrader.orders

// The table of SM-5, word for word.
private val events =
    row(
        "InputCleared | InputInvalid | InputValid | PriceFresh | PriceStale | " +
            "Review | Confirm | Cancel | SaveOK | SaveFailed | SaveUnknown | " +
            "RuleFailed | Dismiss",
    )

private val table =
    mapOf(
        "Empty" to
            row(
                "- | Invalid | Ready / Blocked | - | - | - | - | - | - | - | - | - | -",
            ),
        "Invalid" to
            row(
                "Empty | Invalid | Ready / Blocked | Ready / Invalid | - | - | - | - | " +
                    "- | - | - | - | -",
            ),
        "Blocked" to
            row(
                "Empty | Invalid | Blocked | Ready / Invalid | - | - | - | - | - | - | " +
                    "- | - | -",
            ),
        "Ready" to
            row(
                "Empty | Invalid | Ready / Blocked | Ready / Invalid | Blocked | Confirming | " +
                    "- | - | - | - | - | - | -",
            ),
        "Confirming" to
            row(
                "- | - | - | Confirming / ConfirmOff | ConfirmOff | - | Submitting | " +
                    "Ready / Blocked / Invalid | - | - | - | - | -",
            ),
        "ConfirmOff" to
            row(
                "- | - | - | Confirming / ConfirmOff | ConfirmOff | - | - | " +
                    "Ready / Blocked / Invalid | - | - | - | - | -",
            ),
        "Submitting" to
            row(
                "- | - | - | - | - | - | - | - | Filled | Rejected | Unknown | " +
                    "Rejected | -",
            ),
        "Filled" to
            row(
                "- | - | - | - | - | - | - | - | - | - | - | - | Empty",
            ),
        "Rejected" to
            row(
                "- | - | - | - | - | - | - | - | - | - | - | - | " +
                    "Empty / Ready / Blocked / Invalid",
            ),
        "Unknown" to
            row(
                "- | - | - | - | - | - | - | - | Filled | Rejected | Unknown | Rejected | " +
                    "Empty",
            ),
    )

private fun row(cells: String): List<String> = cells.split("|").map { it.trim() }

internal fun cell(
    state: String,
    event: String,
): List<String> = table.getValue(state)[events.indexOf(event)].split("/").map { it.trim() }

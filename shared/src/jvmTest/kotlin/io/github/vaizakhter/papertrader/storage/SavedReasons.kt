package io.github.vaizakhter.papertrader.storage

// Source: the "Reason" row of "Fields of a saved order".
internal val savedReasons =
    mapOf(
        "price_moved" to Reason.PriceMoved,
        "under_minimum" to Reason.UnderMinimum,
        "too_small" to Reason.TooSmall,
        "price_lost" to Reason.PriceLost,
        "save_failed" to Reason.SaveFailed,
    )

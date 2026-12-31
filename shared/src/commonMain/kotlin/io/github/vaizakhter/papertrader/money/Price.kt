package io.github.vaizakhter.papertrader.money

import kotlin.jvm.JvmInline

/** US dollar cents for 1 BTC (K-4). */
@JvmInline
value class Price(
    val cents: Long,
)

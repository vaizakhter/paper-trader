package io.github.vaizakhter.papertrader.money

import kotlin.jvm.JvmInline

/** A quantity of BTC. 1 BTC is 100,000,000 satoshis (K-4). */
@JvmInline
value class Satoshis(
    val value: Long,
)

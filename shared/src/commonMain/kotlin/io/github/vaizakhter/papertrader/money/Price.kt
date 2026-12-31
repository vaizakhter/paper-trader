package io.github.vaizakhter.papertrader.money

import kotlin.jvm.JvmInline

@JvmInline
value class Price(
    val cents: Long,
)

package io.github.vaizakhter.papertrader.money

import kotlin.jvm.JvmInline

/** An amount of US dollars. 1 dollar is 100 cents (K-4). */
@JvmInline
value class Cents(
    val value: Long,
)

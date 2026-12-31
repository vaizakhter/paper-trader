package io.github.vaizakhter.papertrader.price

import kotlin.test.Test
import kotlin.test.assertEquals

class ReplyMessageTest {
    // 2.8: the successful reply is {"result":null,"id":1}.
    @Test
    fun `2_8 a reply in another format than the successful one is a bad price`() {
        val replies =
            listOf(
                """{"result":null}""",
                """{"id":1}""",
                """{"result":[],"id":1}""",
                """{"result":"null","id":1}""",
                """{"stream":null,"result":null,"id":1}""",
            )

        for (text in replies) {
            assertEquals(PriceMessage.BadPrice, readPriceMessage(text, SYMBOL), text)
        }
    }
}

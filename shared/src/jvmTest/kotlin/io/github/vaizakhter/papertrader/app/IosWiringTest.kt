package io.github.vaizakhter.papertrader.app

import java.io.File
import kotlin.test.Test
import kotlin.test.assertContains

// No test can see these calls to iOS from outside the app, so their code is read instead.
class IosWiringTest {
    private val iosMain = "shared/src/iosMain/kotlin/io/github/vaizakhter/papertrader/app"

    private fun codeOf(path: String): String =
        File("../$path")
            .readLines()
            .map { it.trim() }
            .filterNot { it.startsWith("//") || it.startsWith("import ") }
            .joinToString(" ")

    @Test
    fun `X-8 the app on iOS asks for time to save when it leaves`() {
        assertContains(codeOf("$iosMain/JoinParts.kt"), " keepAwakeFor = ::keepPhoneAwakeFor,")
        assertContains(
            codeOf("$iosMain/KeepPhoneAwake.kt"),
            " NSProcessInfo.processInfo.performExpiringActivityWithReason(",
        )
    }

    @Test
    fun `F-97 the region is read again each time the app returns to the screen`() {
        assertContains(
            codeOf("iosApp/App/RunningApp.swift"),
            " case .active: paperTrader.readRegion() paperTrader.enterForeground() case ",
        )
    }

    // The end of that requirement: VoiceOver reads the title and the line as soon as they appear.
    @Test
    fun `Exact words for data problems reach VoiceOver when the message appears`() {
        assertContains(
            codeOf("iosApp/Home/DataProblemView.swift"),
            " .onAppear { AccessibilityNotification.Announcement( " +
                "\"\\(problem.title). \\(DataProblemWords.nothingDeleted)\" ).post() }",
        )
    }
}

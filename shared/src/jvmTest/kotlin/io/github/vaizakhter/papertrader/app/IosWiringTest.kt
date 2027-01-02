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
        val code = codeOf("$iosMain/KeepPhoneAwake.kt")
        assertContains(code, " NSProcessInfo.processInfo.performExpiringActivityWithReason(")
        assertContains(code, " LONGEST_SECONDS = 5L ")
        assertContains(code, " if (!isOver) { ")
        assertContains(code, " job.invokeOnCompletion { dispatch_semaphore_signal(done) } ")
        assertContains(code, " dispatch_semaphore_wait(done, end) ")
    }

    // In iOS, the source behind `TimeSource.Monotonic` also runs during sleep: P1 in
    // proof/add-home.md compared it with both clocks of the system.
    @Test
    fun `L-2 L-10 the live price on iOS gets the time source that runs during sleep`() {
        val code = codeOf("$iosMain/JoinParts.kt")

        assertContains(code, " val time = TimeSource.Monotonic ")
        assertContains(code, " livePrice = LivePrice(socket, network, time, ")
    }

    @Test
    fun `F-97 the region is read again each time the app returns to the screen`() {
        assertContains(
            codeOf("iosApp/App/RunningApp.swift"),
            " case .active: paperTrader.readRegion() paperTrader.enterForeground() case ",
        )
        assertContains(
            codeOf("$iosMain/PhoneRegion.kt"),
            " NSTimeZone.resetSystemTimeZone() changeRegion(phoneRegion()) ",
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

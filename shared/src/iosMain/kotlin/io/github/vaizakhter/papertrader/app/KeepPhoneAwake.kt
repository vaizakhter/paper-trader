package io.github.vaizakhter.papertrader.app

import kotlinx.coroutines.Job
import platform.Foundation.NSProcessInfo
import platform.Foundation.performExpiringActivityWithReason
import platform.darwin.DISPATCH_TIME_NOW
import platform.darwin.NSEC_PER_SEC
import platform.darwin.dispatch_semaphore_create
import platform.darwin.dispatch_semaphore_signal
import platform.darwin.dispatch_semaphore_wait
import platform.darwin.dispatch_time

private const val LONGEST_SECONDS = 5L

// iOS may stop an app right after it leaves the screen, except while this block runs. It stops
// an app that takes too long by force, so the wait has an end.
internal fun keepPhoneAwakeFor(job: Job) {
    NSProcessInfo.processInfo.performExpiringActivityWithReason("Save the last price") { isOver ->
        if (!isOver) {
            val done = dispatch_semaphore_create(0)
            job.invokeOnCompletion { dispatch_semaphore_signal(done) }
            val end = dispatch_time(DISPATCH_TIME_NOW, LONGEST_SECONDS * NSEC_PER_SEC.toLong())
            dispatch_semaphore_wait(done, end)
        }
    }
}

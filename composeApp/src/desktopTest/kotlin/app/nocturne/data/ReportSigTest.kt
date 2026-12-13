package app.nocturne.data

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

class ReportSigTest {
    // what Errors.crashed() writes: "Simple: message", then the stack
    private val crashText = """
        IllegalStateException: boom at 12:30
        java.lang.IllegalStateException: boom at 12:30
        	at kotlinx.coroutines.DispatchedTask.run(DispatchedTask.kt:108)
        	at app.nocturne.ui.screens.HomeKt${'$'}Home${'$'}1${'$'}2.invokeSuspend(Home.kt:412)
        	at app.nocturne.player.Player.play(Player.kt:88)
    """.trimIndent()

    @Test fun crashGroupsByClassAndFirstAppFrame() {
        val title = crashText.lineSequence().first()
        assertEquals("IllegalStateException|ui.screens.HomeKt\$Home.invokeSuspend", Errors.signature("crash", title, crashText))
    }

    @Test fun lineNumbersAndLambdaIndicesDontSplitGroups() {
        val newer = crashText.replace("Home.kt:412", "Home.kt:530").replace("\$1\$2", "\$3")
        val title = crashText.lineSequence().first()
        assertEquals(Errors.signature("crash", title, crashText), Errors.signature("crash", title, newer))
    }

    @Test fun messageTextDoesNotSplitGroups() {
        val a = Errors.signature("crash", "IllegalStateException: id 1", crashText)
        val b = Errors.signature("crash", "IllegalStateException: id 2", crashText)
        assertEquals(a, b)
    }

    @Test fun errorReportsUseTheSameRule() {
        val details = "background\njava.lang.NullPointerException\n\tat app.nocturne.player.Player.play\$lambda\$3(Player.kt:99)"
        assertEquals("NullPointerException|player.Player.play\$lambda", Errors.signature("error", "NullPointerException: x", details))
    }

    @Test fun noAppFrameKeepsTheClass() {
        assertEquals("OutOfMemoryError|", Errors.signature("crash", "OutOfMemoryError: Java heap space", "OutOfMemoryError: Java heap space\n\tat java.util.Arrays.copyOf(Arrays.java:3)"))
    }

    @Test fun noClassFallsBackToKindAndTitleWithoutDigits() {
        assertEquals("crash|null: oops #", Errors.signature("crash", "null: oops 42", "whatever"))
        assertEquals("error|Several songs failed to play: HTTP #", Errors.signature("error", "Several songs failed to play: HTTP 403", "player"))
        // a bug title that looks like "Class:" is still just a title
        assertEquals("bug|Crash: when I tap #", Errors.signature("bug", "Crash: when I tap 3", ""))
    }

    @Test fun signatureIsShort() {
        val long = "X".repeat(500)
        assertTrue(Errors.signature("crash", "$long: m", "at app.nocturne.$long.f(F.kt:1)").length <= 200)
        assertTrue(Errors.signature("bug", long, "").length <= 200)
    }

    @Test fun overTheLimitIsNotAConnectionProblem() {
        assertEquals(Errors.Sent.OK, Errors.outcome(201, ""))
        assertEquals(Errors.Sent.TOO_OFTEN, Errors.outcome(429, """{"code":"PT429","message":"slow down: too many reports"}"""))
        // in case the gateway maps it to a plain 400
        assertEquals(Errors.Sent.TOO_OFTEN, Errors.outcome(400, """{"code":"P0001","message":"slow down"}"""))
        assertEquals(Errors.Sent.FAILED, Errors.outcome(500, "oops"))
        assertEquals(Errors.Sent.FAILED, Errors.outcome(401, """{"message":"JWT expired"}"""))
    }

    @Test fun olderServerWithoutSigColumnIsRecognized() {
        assertTrue(Errors.unknownColumn(400, """{"code":"PGRST204","message":"Could not find the 'sig' column of 'reports' in the schema cache"}"""))
        assertTrue(!Errors.unknownColumn(400, """{"code":"23514","message":"violates check constraint"}"""))
        assertTrue(!Errors.unknownColumn(429, "slow down"))
    }

    @Test fun socialSlowDownGetsAFriendlyMessage() {
        val e = Cloud.CloudError(400, "P0001", "slow down")
        assertEquals("You're doing that too often. Wait a bit and try again.", SocialErrors.message(e))
        assertEquals("Too many tries. Wait a minute and try again.", SocialErrors.message(Cloud.CloudError(429, "PT429", "slow down: too many reports")))
    }
}

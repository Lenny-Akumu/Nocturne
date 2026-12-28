package app.nocturne.data

import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.yield
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

class OutboxTest {
    private fun msg(o: Outgoing, id: Long) = ChatMessage(id, "me", o.to, "text", o.text, null, 0, false)

    @Test
    fun offlineMessagesAllStayAndGoOutOnRetry() = runBlocking(Dispatchers.Unconfined) {
        var online = false
        var saved = emptyList<Outgoing>()
        val sent = mutableListOf<String>()
        val box = Outbox(CoroutineScope(coroutineContext), { saved = it }) { o -> yield(); if (online) { sent += o.text; msg(o, sent.size.toLong()) } else null }
        box.post("a", "one"); box.post("a", "two"); box.post("a", "three")
        repeat(20) { yield() }
        assertEquals(listOf("one", "two", "three"), box.items.value.map { it.text })
        assertTrue(box.items.value.all { it.failed })
        assertEquals(box.items.value, saved)
        online = true
        box.items.value.map { it.id }.forEach(box::retry)
        repeat(20) { yield() }
        assertEquals(listOf("one", "two", "three"), sent)
        assertTrue(box.items.value.isEmpty() && saved.isEmpty())
    }

    @Test
    fun aSlowFirstMessageKeepsItsPlace() = runBlocking(Dispatchers.Unconfined) {
        val gate = CompletableDeferred<Unit>()
        val sent = mutableListOf<String>()
        val box = Outbox(CoroutineScope(coroutineContext), {}) { o -> if (o.text == "first") gate.await(); sent += o.text; msg(o, sent.size.toLong()) }
        box.post("a", "first"); box.post("a", "second")
        assertTrue(sent.isEmpty())
        gate.complete(Unit)
        repeat(20) { yield() }
        assertEquals(listOf("first", "second"), sent)
    }

    @Test
    fun onesAfterAFailureWaitForIt() = runBlocking(Dispatchers.Unconfined) {
        val gate = CompletableDeferred<Unit>()
        var fail = true
        val sent = mutableListOf<String>()
        val box = Outbox(CoroutineScope(coroutineContext), {}) { o -> gate.await(); if (fail && o.text == "one") { fail = false; error("boom") }; sent += o.text; msg(o, sent.size.toLong()) }
        box.post("a", "one"); box.post("a", "two"); box.post("b", "other")
        gate.complete(Unit)
        repeat(20) { yield() }
        assertEquals(listOf("other"), sent)
        assertTrue(box.items.value.all { it.failed })
        box.retry(box.items.value.first().id)
        repeat(20) { yield() }
        assertEquals(listOf("other", "one", "two"), sent)
    }

    @Test
    fun restoredOnesWaitForATapAndCanBeDiscarded() = runBlocking(Dispatchers.Unconfined) {
        val box = Outbox(CoroutineScope(coroutineContext), {}) { null }
        box.restore(listOf(Outgoing(4, "a", "old")))
        assertTrue(box.items.value.single().failed)
        box.post("a", "   ")
        assertEquals(1, box.items.value.size)
        box.discard(4)
        assertTrue(box.items.value.isEmpty())
    }
}

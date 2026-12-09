package com.wangzan101.mika.core.cap.phone.game

import org.junit.Assert.*
import org.junit.Test
import java.util.ArrayDeque

/** Exhaustive refinement check for a FINITE abstraction, not a proof of Android scheduling or arbitrary input. */
class GameMailboxModelCheckTest {
    private data class State(val highest: Int = 0, val pending: Int? = null, val closed: Boolean = false)
    private sealed interface Op {
        data class Offer(val sequence: Int) : Op
        data object WrongOwner : Op
        data object Expired : Op
        data object Take : Op
        data object Close : Op
    }
    private val ops = listOf(Op.Offer(1), Op.Offer(2), Op.Offer(3), Op.WrongOwner, Op.Expired, Op.Take, Op.Close)
    private fun step(state: State, op: Op): Pair<State, Any?> = when (op) {
        Op.Close -> state.copy(pending = null, closed = true) to null
        Op.Take -> state.copy(pending = null) to state.pending
        Op.WrongOwner -> state to if (state.closed) "control_closed" else "wrong_session"
        Op.Expired -> state to if (state.closed) "control_closed" else "stale_command"
        is Op.Offer -> when {
            state.closed -> state to "control_closed"
            op.sequence <= state.highest -> state to "superseded_command"
            else -> State(op.sequence, op.sequence) to "control_queued"
        }
    }
    private fun command(sequence: Int, session: String = "s", expiry: Long = 1500) =
        GameControlCommand(session, sequence.toLong(), 1000, 1000, expiry)
    private fun apply(mailbox: GameControlMailbox, op: Op): Any? = when (op) {
        Op.Take -> mailbox.take()?.sequence?.toInt()
        Op.Close -> { mailbox.close(); null }
        Op.WrongOwner -> mailbox.offer(command(Int.MAX_VALUE, "stranger"))
        Op.Expired -> mailbox.offer(command(Int.MAX_VALUE, expiry = 1000))
        is Op.Offer -> mailbox.offer(command(op.sequence))
    }
    @Test fun allReachableAbstractStatesAndEveryOutgoingTransitionRefineTheOneSlotModel() {
        val profile = GameProfile("demo", "Demo", "com.example.game", realtime = true, useJev = true, controlLeaseMs = 600)
        val paths = linkedMapOf(State() to emptyList<Op>())
        val queue = ArrayDeque<State>().apply { add(State()) }
        var transitions = 0
        while (queue.isNotEmpty()) {
            val state = queue.removeFirst(); val prefix = paths.getValue(state)
            for (op in ops) {
                val mailbox = GameControlMailbox(GameControlSpec("s", profile, 2000)) { 1000 }
                prefix.forEach { apply(mailbox, it) }
                val (next, expected) = step(state, op)
                assertEquals("state=$state op=$op path=$prefix", expected, apply(mailbox, op))
                assertEquals("pending state=$state op=$op", next.pending, mailbox.take()?.sequence?.toInt())
                assertNull(mailbox.take())
                if (next.closed) assertEquals("control_closed", mailbox.offer(command(Int.MAX_VALUE)))
                assertTrue(next.highest >= state.highest)
                transitions++
                if (next !in paths) { paths[next] = prefix + op; queue.add(next) }
            }
        }
        assertEquals(11, paths.size)
        assertEquals(77, transitions)
    }
}

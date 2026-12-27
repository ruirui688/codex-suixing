package com.codex.remote

import com.codex.remote.data.rpc.AppServerEvent.TurnDiffUpdated
import com.codex.remote.data.rpc.AppServerEvent.TurnRunning
import com.codex.remote.domain.AppUiState
import com.codex.remote.domain.TimelineItem
import com.codex.remote.domain.TimelineKind
import com.codex.remote.ui.screens.groupConsecutiveCommands
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertSame
import org.junit.Test

class TurnDiffTest {
    private val row = TimelineItem("edit", TimelineKind.FILE_CHANGE, turnId = "t1")
    private val state = AppUiState(selectedThreadId = "a", timeline = listOf(row), activeTurnId = "t2")

    @Test fun snapshotsReplaceAndClearOnlyTheirOwnTurnWithoutChangingHistory() {
        val otherDevice = state.copy()
        val before = state.withTurnDiff(TurnDiffUpdated("a", "t1", "+first"))
            .withTurnDiff(TurnDiffUpdated("a", "t2", "+second"))
        val after = before.withTurnDiff(TurnDiffUpdated("a", "t2", "-replacement"))
        assertEquals(mapOf("t1" to "+first", "t2" to "-replacement"), after.turnDiffs)
        assertEquals(mapOf("t1" to "+first"), after.withTurnDiff(TurnDiffUpdated("a", "t2", "")).turnDiffs)
        assertSame(state.timeline, after.timeline)
        assertEquals(emptyMap<String, String>(), otherDevice.turnDiffs)
        assertSame(after, after.withTurnDiff(TurnDiffUpdated("b", "t2", "+wrong thread")))
        assertSame(after, after.withTurnDiff(TurnDiffUpdated("a", "unknown", "+wrong turn")))
    }

    @Test fun commandOnlyChangesAreVisibleOnceAndReplacedByTheServerFileCard() {
        val commands = listOf("c1", "c2").map { TimelineItem(it, TimelineKind.COMMAND, turnId = "t2") }
        val active = state.withTurnDiff(TurnDiffUpdated("a", "t2", "+new"))
        val complete = active.withTurnEvent(TurnRunning("a", false, "t2", commands))
        val rows = groupConsecutiveCommands(complete.timeline, complete.turnDiffs)
        assertEquals(3, rows.size)
        assertNull(rows.first().turnDiff)
        assertEquals(listOf("c1", "c2"), rows[1].sourceItemIds)
        assertEquals(TimelineKind.FILE_CHANGE, rows.last().item.kind)
        assertEquals("+new", rows.last().turnDiff)
        val edits = listOf("e1", "e2").map { row.copy(id = it, turnId = "t2") }
        val merged = groupConsecutiveCommands(complete.timeline + edits, complete.turnDiffs)
        assertEquals(listOf("+new"), merged.mapNotNull { it.turnDiff })
        assertEquals(edits.last(), merged.single { it.turnDiff != null }.item)
        assertEquals(4, merged.size)
    }

    @Test fun commandsInAdjacentTurnsNeverShareOneAggregate() {
        val commands = listOf("t1", "t2").map { TimelineItem("command-$it", TimelineKind.COMMAND, turnId = it) }
        val rows = groupConsecutiveCommands(commands, mapOf("t1" to "+one", "t2" to "-two"))
        assertEquals(listOf("t1", "t1", "t2", "t2"), rows.map { it.item.turnId })
        assertEquals(listOf("+one", "-two"), rows.mapNotNull { it.turnDiff })
    }
}

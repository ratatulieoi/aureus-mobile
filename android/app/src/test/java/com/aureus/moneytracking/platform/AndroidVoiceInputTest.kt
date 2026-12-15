package com.aureus.moneytracking.platform

import com.aureus.moneytracking.platform.AndroidVoiceInput.Event
import com.aureus.moneytracking.platform.AndroidVoiceInput.Session
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class AndroidVoiceInputTest {
    @Test fun stopWaitsForTheFinalTranscriptAndReleasesExactlyOnce() {
        val events = mutableListOf<Event>()
        val releases = mutableListOf<Boolean>()
        val session = Session({ events += it }, { releases += it })
        val partial = Event.Transcript("beli nasi", false)
        val result = Event.Transcript("beli nasi 15 ribu", true)
        session.deliver(Event.Listening)
        session.deliver(partial)
        session.stop { }
        session.stop { error("Second stop") }
        session.deliver(Event.Listening)
        session.deliver(Event.Processing)
        assertEquals(listOf(Event.Listening, partial, Event.Processing), events)
        assertTrue(releases.isEmpty())
        session.deliver(result)
        session.deliver(Event.Error("late error"))
        session.cancel()
        assertEquals(listOf(Event.Listening, partial, Event.Processing, result), events)
        assertEquals(listOf(false), releases)
    }

    @Test fun cancellationInvalidatesTheListenerBeforeReleasingTheEngine() {
        val events = mutableListOf<Event>()
        var canceled = 0
        lateinit var old: Session
        old = Session({ events += it }) { cancel ->
            assertTrue(cancel)
            canceled++
            old.deliver(Event.Error("callback during destroy"))
        }
        old.cancel()
        old.cancel()
        val next = Session({ events += it }) { }
        next.deliver(Event.Listening)
        old.deliver(Event.Transcript("beli nasi 15 ribu", true))
        old.stop { error("Stopped a canceled session") }
        assertEquals(listOf(Event.Listening), events)
        assertEquals(1, canceled)
    }

    @Test fun stopFailureIsTerminalButDoesNotDiscardPartialSpeech() {
        val events = mutableListOf<Event>()
        val session = Session({ events += it }) { assertTrue(it) }
        val partial = Event.Transcript("beli nasi", false)
        session.deliver(partial)
        session.stop { throw IllegalStateException("service disconnected") }
        session.deliver(Event.Transcript("old result", true))
        assertEquals(2, events.size)
        assertEquals(partial, events.first())
        assertTrue(events.last() is Event.Error)
    }
}

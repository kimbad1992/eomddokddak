package com.liquidglass.timer.alarm

import com.liquidglass.timer.alarm.AlarmRingingCoordinator.DismissInput
import com.liquidglass.timer.alarm.AlarmRingingCoordinator.Effect
import com.liquidglass.timer.alarm.mission.*
import org.junit.Assert.*
import org.junit.Test
import java.time.ZoneId
import java.time.ZonedDateTime

class NfcReaderSessionTest {
    private val zone = ZoneId.of("Asia/Seoul")
    private val at = ZonedDateTime.of(2027, 1, 2, 7, 0, 0, 0, zone).toInstant().toEpochMilli()

    private class Harness : NfcReader {
        var state = ReaderState.PAUSED
        var result = ReaderState.LISTENING
        val callbacks = mutableListOf<(String) -> Unit>()
        var task: (() -> Unit)? = null
        var wait = 0L
        var stops = 0
        override fun start(onRead: (String) -> Unit): ReaderState {
            callbacks += onRead
            return result
        }
        override fun stop() { stops++ }
        fun session(read: (String) -> Boolean) = NfcReaderSession(
            this, { ms, retry -> wait = ms; task = retry }, { task = null }, { state = it }, read
        )
    }

    @Test fun savedTagCompletesOneShotAtFirstRingOrDeadlineAndNeverReplays() {
        for (length in listOf(4, 7, 10)) for (auto in listOf(false, true)) for (limit in listOf(null, 420, 450)) {
            val uid = NfcMissionHelper.formatUid(ByteArray(length) { (it * 37).toByte() })
            val tags = SavedNfcTagLibrary.upsert(emptyList(), uid, "저장한 태그", at).first
            val saved = SavedNfcTagCodec.decode(SavedNfcTagCodec.encode(tags)).single()
            val draft = AlarmItem(id = 7, hour = 7, minute = 0, missionType = AlarmMissionType.NFC,
                nfcTagUid = saved.uid, nfcTagName = saved.name, deleteAfterRing = auto,
                scheduledTriggerEpochMillis = at, deadlineMinuteOfDay = limit)
            val item = AlarmCodec.decode(AlarmCodec.encode(listOf(draft))).single()
            val machine = AlarmRingingCoordinator(zoneId = zone)
            machine.onTrigger(item, item.id, false, false, false, at) { item }
            val ring = requireNotNull(machine.active)
            val hardware = Harness()
            var matches = 0
            val reader = hardware.session { scan ->
                if (checkNfcTag(scan, ring.alarm.nfcTagUid) != NfcObservation.MATCHED) false
                else {
                    matches++
                    machine.onSilenceForCapture(item.id, DismissInput.MISSION).isNotEmpty()
                }
            }
            reader.resume()
            val scan = hardware.callbacks.last()
            scan("")
            scan("other")
            assertFalse(machine.isCapturingDismiss)
            assertTrue(machine.onDismiss(item.id, at + 10) { item }.isEmpty())
            scan(uid)
            scan(uid)
            assertEquals(1, matches)
            assertTrue(machine.isCapturingDismiss)
            val effects = machine.onDismiss(item.id, at + 1000) { ring.alarm }
            assertTrue(effects.any { if (auto) it is Effect.DeleteOneShotAlarm else it is Effect.DisableOneShotAlarm })
            assertFalse(effects.filterIsInstance<Effect.RecordWakeLog>().single().dismissedViaEmergency)
            assertNull(machine.active)
            assertNull(hardware.task)
        }
    }

    @Test fun failedActivationRetriesWithBackoffAndStaleCallbacksAreRejected() {
        val hardware = Harness()
        var calls = 0
        val reader = hardware.session { calls++; true }
        hardware.result = ReaderState.FAILED
        reader.resume()
        assertEquals(ReaderState.FAILED, hardware.state)
        hardware.callbacks.single()("failed")
        assertEquals(0, calls)
        assertEquals(1, hardware.stops)
        assertEquals(500L, hardware.wait)
        hardware.task!!()
        assertEquals(1500L, hardware.wait)
        hardware.result = ReaderState.LISTENING
        hardware.task!!()
        assertEquals(ReaderState.LISTENING, hardware.state)
        hardware.callbacks.first().invoke("old")
        assertEquals(0, calls)
        hardware.callbacks.last().invoke("new")
        assertEquals(1, calls)
    }

    @Test fun pauseAndRearmNeverDismissAndOnlyFreshDeliveryCounts() {
        val hardware = Harness()
        var accepted = 0
        val reader = hardware.session { accepted++; true }
        reader.resume()
        val early = hardware.callbacks.single()
        val queued = hardware.task!!
        reader.pause()
        queued()
        early("stale")
        assertNull(hardware.task)
        assertEquals(1, hardware.callbacks.size)
        reader.resume()
        reader.refresh()
        hardware.callbacks[1]("stale")
        assertEquals(0, accepted)
        hardware.callbacks.last()("new")
        assertEquals(1, accepted)
        reader.refresh()
        assertEquals(3, hardware.callbacks.size)
    }

    @Test fun adapterChangeRecoversWithoutAnActivityRestartAndDoesNotAutoComplete() {
        val hardware = Harness()
        var read = 0
        val session = hardware.session { read++; false }
        hardware.result = ReaderState.OFF
        session.resume()
        assertNull(hardware.task)
        for (state in listOf(ReaderState.READER_OFF, ReaderState.UNSUPPORTED, ReaderState.LISTENING)) {
            hardware.result = state
            session.refresh()
            assertEquals(state, hardware.state)
        }
        hardware.task!!()
        assertNull(hardware.task)
        assertEquals(0, read)
        hardware.callbacks.last()("first")
        hardware.callbacks.last()("second")
        assertEquals(2, read)
    }

    @Test fun emptyIdentifierNeverCompletesEvenForAnyTag() {
        assertEquals(NfcObservation.EMPTY, checkNfcTag("", null))
        assertFalse(NfcMissionHelper.matchesExpectedUid("  ", null))
        assertEquals(NfcObservation.MATCHED, checkNfcTag("present", null))
    }

    @Test fun observationIsScopedToCurrentRingAndCompatibleWithOldLogs() {
        val alarm = AlarmItem(id = 13, hour = 7, minute = 0, missionType = AlarmMissionType.NFC)
        val ring = ActiveRingingAlarm(alarm, at, isFromSnooze = false, isDeadlineReached = false)
        try {
            AlarmRepository.setActiveRinging(ring)
            AlarmRepository.observeNfc(ring, NfcObservation.LOCKED)
            assertEquals(NfcObservation.LOCKED, AlarmRepository.nfcObservationFor(alarm.id, at))
            AlarmRepository.observeNfc(ring, NfcObservation.DIFFERENT)
            AlarmRepository.observeNfc(ring, NfcObservation.WAITING)
            val note = AlarmRepository.nfcObservationFor(alarm.id, at)
            assertEquals(NfcObservation.DIFFERENT, note)
            val log = AlarmLogEntry(1, alarm.id, "", at, at + 1000, 0, 1, AlarmMissionType.NFC,
                dismissedViaEmergency = true, nfcObservation = note)
            val encoded = AlarmLogCodec.encode(listOf(log))
            assertEquals(log, AlarmLogCodec.decode(encoded).single())
            assertNull(AlarmLogCodec.decode(encoded.substringBeforeLast('|')).single().nfcObservation)
            AlarmRepository.setActiveRinging(ring.copy(triggeredAtMillis = at + 5000))
            AlarmRepository.observeNfc(ring, NfcObservation.MATCHED)
            assertNull(AlarmRepository.nfcObservationFor(alarm.id, at))
        } finally {
            AlarmRepository.setActiveRinging(null)
        }
    }
}

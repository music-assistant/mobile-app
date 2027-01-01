package io.music_assistant.sendspin.player

import io.music_assistant.sendspin.api.AudioPhase
import io.music_assistant.sendspin.api.EncoderFactory
import io.music_assistant.sendspin.api.FailureCause
import io.music_assistant.sendspin.api.FormatRejection
import io.music_assistant.sendspin.api.PlayerEvent
import io.music_assistant.sendspin.api.PlayerState
import io.music_assistant.sendspin.api.SourceConfig
import io.music_assistant.sendspin.api.SourceSignal
import io.music_assistant.sendspin.api.SourceStatus
import io.music_assistant.sendspin.api.StopCause
import io.music_assistant.sendspin.api.VolumeLevel
import io.music_assistant.sendspin.api.WarningCode
import io.music_assistant.sendspin.api.WireVersion
import io.music_assistant.sendspin.fakes.FakeCapture
import io.music_assistant.sendspin.fakes.FakeEncoderFactory
import io.music_assistant.sendspin.fakes.FakeNoiseServer
import io.music_assistant.sendspin.fakes.FakeVolumeControl
import io.music_assistant.sendspin.wire.SendspinJson
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.currentTime
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.yield
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlin.io.encoding.Base64
import kotlin.math.abs
import kotlin.test.Test
import kotlin.test.assertContentEquals
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertFalse
import kotlin.test.assertIs
import kotlin.test.assertTrue

/** Every public-API scenario on the 9.x wire, plus its `client/state` cadence. */
@OptIn(ExperimentalCoroutinesApi::class)
internal class LegacySendspinPlayerTest : SendspinPlayerScenarios(WireVersion.LEGACY_9) {
    @Test
    fun stateIsSynchronizedOnceAfterActivationAndThenEveryTwoSecondsWhilePlaying() = playerTest { h ->
        val server = h.connectServer()
        h.awaitConnected()
        h.nextEvent()
        assertEquals(1, server.clientStates.size)
        assertEquals("synchronized", server.clientStates.single().player().getValue("state").jsonPrimitive.content)

        server.startStream()
        val start = currentTime * 1_000
        repeat(10) { i -> server.sendAudio(4, start + i * 500_000L, h.pcm(500)) }
        runCurrent()
        assertIs<PlayerEvent.PlaybackStarted>(h.nextEvent())
        advanceTimeBy(4_100)
        runCurrent()
        assertTrue(server.clientStates.size >= 3, "states: ${server.clientStates.size}")
    }

    @Test
    fun noVolumeControlOffersNoCommandsAndReportsNoLevel() = playerTest { h ->
        val server = h.connectServer()
        h.awaitConnected()
        assertEquals(0, server.helloPayload().playerSupport().getValue("supported_commands").jsonArray.size)
        val player = server.clientStates.single().player()
        assertFalse(player.containsKey("volume"))
        assertFalse(player.containsKey("muted"))
    }

    @Test
    fun aVolumeControlIsOfferedInTheHelloAndItsLevelIsInEveryState() = volumeTest { h, control ->
        val server = h.connectServer()
        h.awaitConnected()
        assertEquals(listOf("volume", "mute"), server.helloPayload().playerSupport().commands())
        val first = server.clientStates.single().player()
        assertEquals("synchronized", first.getValue("state").jsonPrimitive.content)
        assertEquals(VolumeLevel(40, muted = false), first.level())

        server.playerCommand("volume", volume = 55)
        runCurrent()
        assertEquals(listOf(55), control.volumeCommands)
        assertEquals(VolumeLevel(55, muted = false), server.clientStates.last().player().level())

        server.playerCommand("mute", mute = true)
        runCurrent()
        assertEquals(listOf(true), control.muteCommands)
        assertEquals(VolumeLevel(55, muted = true), server.clientStates.last().player().level())

        // A change on the device, for example the hardware keys.
        control.level.value = VolumeLevel(30, muted = false)
        runCurrent()
        assertEquals(VolumeLevel(30, muted = false), server.clientStates.last().player().level())
        assertEquals(4, server.clientStates.size, "one state for each level, no periodic resend while idle")
    }

    @Test
    fun theSourceRoleIsNotOfferedOnThe9xWire() = playerTest(source = SourceConfig(FakeCapture())) { h ->
        val server = h.connectServer()
        assertEquals(SourceStatus.Off, h.awaitConnected().source)
        assertEquals(listOf("player@v1"), server.helloPayload().roles())
    }
}

/** Every public-API scenario on spec 1.0.0-rc1, plus its `client/state` shape and timing. */
@OptIn(ExperimentalCoroutinesApi::class)
internal class SpecSendspinPlayerTest : SendspinPlayerScenarios(WireVersion.SPEC_1_0) {
    @Test
    fun stateIsSentOnceTheClockIsSyncedAndAgainOnlyWhenTheDelayChanges() = playerTest { h ->
        val server = h.connectServer()
        h.awaitConnected()
        h.nextEvent()
        runCurrent()

        // The first burst is enough: the spec needs a filter count of at least 1.
        val first = server.clientStates.single()
        assertEquals("true", first.getValue("available").jsonPrimitive.content)
        val player = first.player()
        assertFalse(player.containsKey("state"))
        assertEquals(0, player.getValue("output_delay_ms").jsonPrimitive.content.toInt())
        assertEquals(
            SendspinPlayerImpl.REQUIRED_LEAD_TIME_MS,
            player.getValue("required_lead_time_ms").jsonPrimitive.content.toInt(),
        )
        assertEquals(SendspinPlayerImpl.MIN_BUFFER_MS, player.getValue("min_buffer_ms").jsonPrimitive.content.toInt())
        assertEquals(0, player.getValue("supported_commands").jsonArray.size)

        h.config.value = h.config.value!!.copy(userDelayMs = 500)
        runCurrent()
        assertEquals(500, server.clientStates[1].player().getValue("output_delay_ms").jsonPrimitive.content.toInt())

        // A negative lag is local latency compensation; the wire range starts at 0.
        h.config.value = h.config.value!!.copy(userDelayMs = -200)
        runCurrent()
        assertEquals(0, server.clientStates[2].player().getValue("output_delay_ms").jsonPrimitive.content.toInt())

        server.startStream()
        val start = currentTime * 1_000
        repeat(10) { i -> server.sendAudio(4, start + i * 500_000L, h.pcm(500)) }
        runCurrent()
        assertIs<PlayerEvent.PlaybackStarted>(h.nextEvent())
        advanceTimeBy(10_000)
        runCurrent()
        assertEquals(3, server.clientStates.size, "no periodic resend on spec 1.0.0-rc1")
    }

    @Test
    fun aVolumeControlIsOfferedInTheStateWithItsLevel() = volumeTest { h, control ->
        val server = h.connectServer()
        h.awaitConnected()
        val support = server.helloPayload().playerSupport()
        assertFalse(support.containsKey("supported_commands"), "spec: commands are in the state")
        advanceTimeBy(1_000)
        runCurrent()
        val first = server.clientStates.single().player()
        assertEquals(listOf("volume", "mute"), first.commands())
        assertEquals(VolumeLevel(40, muted = false), first.level())

        server.playerCommand("volume", volume = 55)
        runCurrent()
        assertEquals(listOf(55), control.volumeCommands)
        val afterVolume = server.clientStates.last().player()
        assertEquals(VolumeLevel(55, muted = false), afterVolume.level())
        assertEquals(listOf("volume", "mute"), afterVolume.commands(), "every state carries the full player object")

        server.playerCommand("mute", mute = true)
        runCurrent()
        assertEquals(VolumeLevel(55, muted = true), server.clientStates.last().player().level())

        control.level.value = VolumeLevel(30, muted = true)
        runCurrent()
        assertEquals(VolumeLevel(30, muted = true), server.clientStates.last().player().level())
        assertEquals(4, server.clientStates.size)
    }

    @Test
    fun aVolumeOutsideTheSpecRangeIsClampedAndAnUnknownCommandIsIgnored() = volumeTest { h, control ->
        val server = h.connectServer()
        h.awaitConnected()
        advanceTimeBy(1_000)
        runCurrent()
        server.playerCommand("volume", volume = 150)
        server.playerCommand("set_output_delay")
        server.playerCommand("mute")
        runCurrent()
        assertEquals(listOf(100), control.volumeCommands)
        assertTrue(control.muteCommands.isEmpty(), "a mute without its state changes nothing")
    }

    @Test
    fun aPlayerCommandIsIgnoredWithoutAVolumeControl() = playerTest { h ->
        val server = h.connectServer()
        h.awaitConnected()
        advanceTimeBy(1_000)
        runCurrent()
        server.playerCommand("volume", volume = 10)
        runCurrent()
        assertIs<PlayerState.Connected>(h.player.state.value)
        assertEquals(1, server.clientStates.size)
    }

    @Test
    fun addingAVolumeControlRestartsTheConnectionAndDisablingStopsItsCollection() {
        val control = FakeVolumeControl()
        playerTest { h ->
            h.connectServer()
            h.awaitConnected()
            h.config.value = h.config.value?.copy(volume = control)
            runCurrent()
            val server = h.connectServer()
            h.awaitConnected()
            advanceTimeBy(1_000)
            runCurrent()
            assertEquals(2, h.handedOut.size)
            assertEquals(listOf("volume", "mute"), server.clientStates.single().player().commands())
            assertEquals(1, control.collectors)

            h.config.value = null
            runCurrent()
            assertEquals(0, control.collectors)
        }
    }

    @Test
    fun noStateBeforeTheClockIsSynced() = playerTest { h ->
        val server = h.connectServer(silent = true)
        h.awaitConnected()
        advanceTimeBy(1_500)
        runCurrent()
        assertTrue(server.clientStates.isEmpty())
    }

    @Test
    fun theRc2WireIgnoresAPlayerStreamUntilTheConnectionDeclaresPlayback() =
        playerTest(wire = WireVersion.SPEC_1_0_RC2) { h ->
            val server = h.connectServer(activities = "[]")
            h.awaitConnected()
            server.startStream()
            server.sendAudio(4, currentTime * 1_000, h.pcm(10))
            runCurrent()
            assertTrue(h.sink.handles.isEmpty(), "spec 1.0.0-rc2: no player stream without the playback activity")

            server.activate()
            server.startStream()
            server.sendAudio(4, currentTime * 1_000, h.pcm(10))
            runCurrent()
            assertEquals(1, h.sink.handles.size)
        }

    @Test
    fun theRc1WireTakesAPlayerStreamWithoutThePlaybackActivity() = playerTest(wire = WireVersion.SPEC_1_0) { h ->
        val server = h.connectServer(activities = "[]")
        h.awaitConnected()
        server.startStream()
        server.sendAudio(4, currentTime * 1_000, h.pcm(10))
        runCurrent()
        assertEquals(1, h.sink.handles.size, "aiosendspin 10.x streams without declaring playback")
    }

    @Test
    fun applicationRolesAreOfferedAfterTheLibraryRoles() = playerTest(
        wire = WireVersion.SPEC_1_0_RC2,
        source = SourceConfig(FakeCapture()),
        applicationRoles = listOf("_example_display@v1"),
    ) { h ->
        val server = h.connectServer()
        h.awaitConnected()
        val hello = server.helloPayload()
        assertEquals(listOf("player@v1", "source@v1", "_example_display@v1"), hello.roles())
        assertFalse(hello.containsKey("_example_display@v1_support"))
    }

    @Test
    fun anApplicationRoleWithoutUnderscoreOrVersionIsRefused() {
        listOf("display@v1", "_display", "_display@", "_display@v1@v2").forEach { id ->
            assertFailsWith<IllegalArgumentException>(id) { playerTest(applicationRoles = listOf(id)) {} }
        }
    }

    @Test
    fun theRc2WireClosesOnAnUnlistedStreamFormatAndWarns() = playerTest(wire = WireVersion.SPEC_1_0_RC2) { h ->
        val server = h.connectServer()
        h.awaitConnected()
        server.startStream(sampleRate = 32_000)
        runCurrent()
        val warning = awaitWarning(h)
        assertEquals(
            WarningCode.StreamFormatRejected("flac", 32_000, 2, 16, FormatRejection.NotListed),
            warning.code,
        )
        h.awaitReconnecting()
        assertTrue(h.sink.handles.isEmpty())
    }

    @Test
    fun theRc1WireTakesAnUnlistedStreamFormat() = playerTest(wire = WireVersion.SPEC_1_0) { h ->
        val server = h.connectServer()
        h.awaitConnected()
        server.startStream(sampleRate = 32_000)
        runCurrent()
        assertIs<PlayerState.Connected>(h.player.state.value)
    }

    private suspend fun awaitWarning(h: Harness): PlayerEvent.Warning {
        while (true) (h.nextEvent() as? PlayerEvent.Warning)?.let { return it }
    }

    // --- source@v1 ---

    /** The source role has the rc2 shape on [WireVersion.SPEC_1_0_RC2] and the rc1 shape on [WireVersion.SPEC_1_0]. */
    private fun sourceTest(
        wire: WireVersion = WireVersion.SPEC_1_0_RC2,
        encoders: EncoderFactory? = null,
        block: suspend TestScope.(Harness, FakeCapture) -> Unit,
    ) {
        val capture = FakeCapture()
        playerTest(wire = wire, sharedPsk = SHARED_PSK, source = SourceConfig(capture), encoders = encoders) { h ->
            block(h, capture)
        }
    }

    /** A paired server that grants the source role, with the clock converged and the state reported. */
    private suspend fun TestScope.connectSource(
        h: Harness,
        activities: String = """["playback"]""",
        serverClockOffsetMicros: Long = 0L,
    ): FakeNoiseServer {
        val server = h.connectServer(
            psk = SHARED_PSK,
            serverClockOffsetMicros = serverClockOffsetMicros,
            activities = activities,
            activeRoles = """["player@v1","source@v1"]""",
        )
        advanceTimeBy(1_000)
        runCurrent()
        return server
    }

    private fun Harness.sourceStatus(): SourceStatus = (player.state.value as PlayerState.Connected).source

    @Test
    fun theSourceIsNotReadyBeforeTheStateReport() = sourceTest { h, _ ->
        val server = h.connectServer(psk = SHARED_PSK, activeRoles = """["player@v1","source@v1"]""", silent = true)
        assertEquals(SourceStatus.Off, h.awaitConnected().source, "the server lists no source before client/state")
        assertTrue(server.clientStates.isEmpty())

        server.silent = false
        advanceTimeBy(2_500) // the next burst syncs the clock, and the state follows
        runCurrent()
        assertEquals(1, server.clientStates.size)
        assertEquals(SourceStatus.Ready, h.sourceStatus())
    }

    @Test
    fun theSourceRoleIsOfferedWithoutASupportObjectAndWaitsForAStart() = sourceTest { h, capture ->
        val server = connectSource(h)
        val hello = server.helloPayload()
        assertEquals(listOf("player@v1", "source@v1"), hello.roles())
        assertFalse(hello.containsKey("source@v1_support"), "the current spec has no source object in the hello")
        val source = server.clientStates.single().getValue("source").jsonObject
        assertEquals("present", source.getValue("signal").jsonPrimitive.content)
        assertEquals(SourceStatus.Ready, h.sourceStatus())

        capture.capture(currentTime * 1_000)
        runCurrent()
        assertEquals(0, capture.recordings, "only the server starts a stream")
        assertTrue(server.clientStreamStarts.isEmpty())
    }

    @Test
    fun aSourceOnlyConnectionOffersNoPlayerAndStreams() = sourceTest { h, capture ->
        h.nextTransport() // The change below abandons this connection.
        h.config.value = h.config.value!!.copy(player = false)
        runCurrent()
        val server = h.connectServer(
            psk = SHARED_PSK,
            activities = """["playback"]""",
            activeRoles = """["source@v1"]""",
        )
        advanceTimeBy(1_000)
        runCurrent()
        val hello = server.helloPayload()
        assertEquals(listOf("source@v1"), hello.roles())
        assertFalse(hello.containsKey("player@v1_support"))
        assertFalse(server.clientStates.single().containsKey("player"))
        assertEquals(SourceStatus.Ready, h.sourceStatus())

        server.sourceCommand("start")
        runCurrent()
        val pcm = capture.capture(currentTime * 1_000)
        runCurrent()
        assertContentEquals(pcm, server.sourceChunks.single().second)
    }

    @Test
    fun aSourceOnlyConnectionFailsOnTheWireWithoutTheSourceRole() = sourceTest(WireVersion.LEGACY_9) { h, _ ->
        h.nextTransport() // The change below abandons this connection.
        h.config.value = h.config.value!!.copy(player = false)
        advanceTimeBy(60_000)
        runCurrent()
        assertEquals(PlayerState.Failed(FailureCause.IncompatibleProtocol), h.player.state.value)
        assertEquals(1, h.handedOut.size, "no connection without a role")

        h.config.value = h.config.value!!.copy(player = true)
        h.connectServer()
        h.awaitConnected()
    }

    @Test
    fun theLossOfThePlayerRoleEndsThePlayback() = sourceTest { h, _ ->
        val server = connectSource(h)
        server.startStream()
        val now = currentTime * 1_000
        server.sendAudio(4, now, h.pcm(10))
        server.sendAudio(4, now + 3_000_000, h.pcm(10)) // Still in the buffer at the change below.
        runCurrent()
        while (h.nextEvent() !is PlayerEvent.PlaybackStarted) Unit
        val writes = h.sink.handles.single().writes.size

        h.config.value = h.config.value!!.copy(player = false)
        runCurrent()
        assertEquals(PlayerEvent.PlaybackStopped(StopCause.Disabled), h.nextEvent())
        h.connectServer(psk = SHARED_PSK, activeRoles = """["source@v1"]""")
        advanceTimeBy(5_000)
        runCurrent()
        assertEquals(AudioPhase.Idle, h.awaitConnected().audio.phase)
        assertEquals(writes, h.sink.handles.single().writes.size, "the buffered audio does not play")
    }

    @Test
    fun aConnectionReportsThePlayerThatItsHelloOffered() {
        // Each count of yields stops the state report of the old connection at another step.
        repeat(6) { yields ->
            sourceTest { h, _ ->
                val server = connectSource(h)
                h.config.value = h.config.value!!.copy(userDelayMs = 500)
                repeat(yields) { yield() }
                h.config.value = h.config.value!!.copy(player = false)
                runCurrent()
                assertTrue(server.clientStates.all { "player" in it }, "after $yields yields")
            }
        }
    }

    @Test
    fun theRc1WireOffersTheSourceWithItsSupportObject() = sourceTest(WireVersion.SPEC_1_0) { h, _ ->
        val server = connectSource(h)
        val support = server.helloPayload().getValue("source@v1_support").jsonObject
        assertEquals("true", support.getValue("features").jsonObject.getValue("line_sense").jsonPrimitive.content)
    }

    @Test
    fun aStartStreamsPcmInServerTimeAndAStopEndsTheStream() = sourceTest { h, capture ->
        val server = connectSource(h, serverClockOffsetMicros = 5_000_000)
        server.sourceCommand("start")
        runCurrent()
        assertTrue(capture.recording)
        val capturedAt = currentTime * 1_000
        val pcm = capture.capture(capturedAt)
        runCurrent()

        val start = server.clientStreamStarts.single()
        assertEquals("pcm", start.codec())
        assertEquals(48_000, start.getValue("sample_rate").jsonPrimitive.content.toInt())
        assertEquals(2, start.getValue("channels").jsonPrimitive.content.toInt())
        assertEquals(16, start.getValue("bit_depth").jsonPrimitive.content.toInt())
        assertFalse(start.containsKey("codec_header"))
        val (timestamp, data) = server.sourceChunks.single()
        assertTrue(abs(timestamp - (capturedAt + 5_000_000)) <= 2, "server time, was $timestamp")
        assertContentEquals(pcm, data)
        assertEquals(SourceStatus.Streaming, h.sourceStatus())

        server.sourceCommand("start") // A duplicate start has no effect.
        runCurrent()
        assertEquals(1, capture.recordings)

        server.sourceCommand("stop")
        runCurrent()
        assertFalse(capture.recording)
        assertEquals("client-stream/end", server.clientMessageTypes.last())
        assertEquals(SourceStatus.Ready, h.sourceStatus())

        server.sourceCommand("start")
        runCurrent()
        capture.capture(currentTime * 1_000)
        runCurrent()
        assertEquals(2, server.clientStreamStarts.size, "a new start opens a new stream")
    }

    /** [millis] of input in 500 ms blocks, each captured live; [marker] 0 is digital silence. */
    private fun TestScope.captureFor(capture: FakeCapture, millis: Int, marker: Byte) {
        repeat(millis / 500) {
            capture.capture(currentTime * 1_000, millis = 500, marker = marker)
            advanceTimeBy(500)
            runCurrent()
        }
    }

    private fun FakeNoiseServer.signals(): List<String> =
        clientStates.map { it.getValue("source").jsonObject.getValue("signal").jsonPrimitive.content }

    private fun Harness.sourceSignal(): SourceSignal = (player.state.value as PlayerState.Connected).sourceSignal

    @Test
    fun rc1ReportsAbsentAfterFiveSecondsOfSilenceAndPresentWhenAudioReturns() = sourceTest(
        WireVersion.SPEC_1_0,
    ) { h, capture ->
        val server = connectSource(h)
        server.sourceCommand("start")
        runCurrent()
        captureFor(capture, millis = 4_500, marker = 0)
        assertEquals(listOf("present"), server.signals(), "the hold has not passed")
        assertEquals(SourceSignal.Present, h.sourceSignal())

        captureFor(capture, millis = 500, marker = 0)
        assertEquals(listOf("present", "absent"), server.signals())
        assertEquals(SourceSignal.Absent, h.sourceSignal())
        assertEquals(0, server.clientStates.last().player().getValue("output_delay_ms").jsonPrimitive.content.toInt())

        capture.capture(currentTime * 1_000, marker = 1)
        runCurrent()
        assertEquals(listOf("present", "absent", "present"), server.signals(), "the first loud block is enough")
        assertEquals(SourceSignal.Present, h.sourceSignal())
    }

    @Test
    fun rc1KeepsAbsentAfterTheStopAndStartsANewStreamPresent() = sourceTest(WireVersion.SPEC_1_0) { h, capture ->
        val server = connectSource(h)
        server.sourceCommand("start")
        runCurrent()
        captureFor(capture, millis = 5_000, marker = 0)
        assertEquals("absent", server.signals().last())

        // The server's line-sense autostop: a present now would let it start the source again.
        server.sourceCommand("stop")
        runCurrent()
        advanceTimeBy(10_000)
        runCurrent()
        assertEquals(listOf("present", "absent"), server.signals())
        assertEquals(SourceSignal.Absent, h.sourceSignal())

        // A new stream starts present, so a silent one is a new change to absent.
        server.sourceCommand("start")
        runCurrent()
        capture.capture(currentTime * 1_000, marker = 0)
        runCurrent()
        assertEquals(listOf("present", "absent", "present"), server.signals())
    }

    @Test
    fun shortGapsInTheAudioDoNotReportAbsent() = sourceTest(WireVersion.SPEC_1_0) { h, capture ->
        val server = connectSource(h)
        server.sourceCommand("start")
        runCurrent()
        repeat(3) {
            captureFor(capture, millis = 4_500, marker = 0)
            capture.capture(currentTime * 1_000, marker = 1)
            runCurrent()
        }
        assertEquals(listOf("present"), server.signals())
        assertEquals(SourceSignal.Present, h.sourceSignal())
    }

    @Test
    fun theCurrentSpecReportsAbsentToo() = sourceTest { h, capture ->
        val server = connectSource(h)
        server.sourceCommand("start")
        runCurrent()
        captureFor(capture, millis = 10_000, marker = 0)
        assertEquals(listOf("present", "absent"), server.signals(), "signal is required in the current spec")
        assertEquals(SourceSignal.Absent, h.sourceSignal())
    }

    @Test
    fun aLongCaptureBlockIsCutIntoTwentyMillisecondChunks() = sourceTest { h, capture ->
        val server = connectSource(h)
        server.sourceCommand("start")
        runCurrent()
        val capturedAt = currentTime * 1_000
        capture.capture(capturedAt, millis = 50)
        runCurrent()
        assertEquals(listOf(capturedAt, capturedAt + 20_000), server.sourceChunks.map { it.first })
        assertTrue(server.sourceChunks.all { it.second.size == 20 * 48 * 4 })
    }

    @Test
    fun aStartWithoutThePlaybackActivityIsIgnored() = sourceTest { h, capture ->
        val server = connectSource(h, activities = "[]")
        server.sourceCommand("start")
        runCurrent()
        assertEquals(0, capture.recordings)
        assertFalse("client-stream/end" in server.clientMessageTypes)
    }

    @Test
    fun rc1ObeysAStartWithoutThePlaybackActivity() = sourceTest(WireVersion.SPEC_1_0) { h, capture ->
        val server = connectSource(h, activities = "[]")
        server.sourceCommand("start")
        runCurrent()
        capture.capture(currentTime * 1_000)
        runCurrent()
        assertEquals(1, server.sourceChunks.size)
    }

    @Test
    fun theStreamEndsWhenThePlaybackActivityGoes() = sourceTest { h, capture ->
        val server = connectSource(h)
        server.sourceCommand("start")
        runCurrent()
        capture.capture(currentTime * 1_000)
        runCurrent()
        server.activate(activities = "[]", activeRoles = null)
        runCurrent()
        assertFalse(capture.recording)
        assertEquals("client-stream/end", server.clientMessageTypes.last())
        assertEquals(SourceStatus.Ready, h.sourceStatus())
    }

    @Test
    fun theStreamEndsWhenTheRoleGoes() = sourceTest { h, capture ->
        val server = connectSource(h)
        server.sourceCommand("start")
        runCurrent()
        capture.capture(currentTime * 1_000)
        runCurrent()
        server.activate(activeRoles = """["player@v1"]""")
        runCurrent()
        assertFalse(capture.recording)
        assertEquals("client-stream/end", server.clientMessageTypes.last())
        assertEquals(SourceStatus.Refused, h.sourceStatus())
    }

    @Test
    fun aPairedServerThatLeavesTheRoleOutRefusesIt() = sourceTest { h, _ ->
        h.connectServer(psk = SHARED_PSK)
        assertEquals(SourceStatus.Refused, h.awaitConnected().source)
    }

    @Test
    fun anUnpairedSessionIsNotARefusal() = playerTest(source = SourceConfig(FakeCapture())) { h ->
        h.connectServer()
        assertEquals(SourceStatus.Unpaired, h.awaitConnected().source, "the app must ask for a pairing, not retry")
    }

    @Test
    fun anInputThatEndsBeforeItGivesAudioDeclinesTheStart() = sourceTest { h, capture ->
        val server = connectSource(h)
        capture.end()
        server.sourceCommand("start")
        runCurrent()
        assertTrue(server.clientStreamStarts.isEmpty())
        assertEquals("client-stream/end", server.clientMessageTypes.last())
        assertEquals(SourceStatus.Ready, h.sourceStatus())
    }

    @Test
    fun rc1HasNoDecline() = sourceTest(WireVersion.SPEC_1_0) { h, capture ->
        val server = connectSource(h)
        capture.end()
        server.sourceCommand("start")
        runCurrent()
        assertFalse("client-stream/end" in server.clientMessageTypes)
    }

    @Test
    fun audioOlderThanTheBacklogLimitIsDropped() = sourceTest { h, capture ->
        val server = connectSource(h)
        server.sourceCommand("start")
        runCurrent()
        capture.capture(currentTime * 1_000 - 600_000)
        val live = capture.capture(currentTime * 1_000, marker = 2)
        runCurrent()
        assertContentEquals(live, server.sourceChunks.single().second)
    }

    // --- source latency: a 20 ms capture into a link that stalls ---

    /**
     * Drives a PCM stream for 1 s, stalls the transport for 1 s, runs 1 s, stalls it for 3 s,
     * and runs 1 s more. Each block is captured 20 ms before it is handed over, as a real
     * 20 ms read is. The ages are the time from capture to arrival at the server.
     *
     * This checks the age limit across a stall, not the queue's size: the queue holds more
     * than the age limit's worth of PCM, so the age check alone decides what goes out.
     */
    private suspend fun TestScope.measureStalls(h: Harness, capture: FakeCapture): List<StallReport> {
        val server = connectSource(h)
        server.sourceCommand("start")
        runCurrent()
        val transport = h.handedOut.last()
        val ages = mutableListOf<Long>()
        var captured = 0
        fun arrivals(): List<Long> = server.sourceChunks.drop(ages.size)
            .map { (timestamp, _) -> (currentTime * 1_000 - timestamp) / 1_000 }
            .also { ages += it }

        suspend fun run(millis: Int): List<Long> = buildList {
            repeat(millis / BLOCK_MILLIS) {
                capture.capture(currentTime * 1_000 - BLOCK_MILLIS * 1_000L)
                captured++
                runCurrent()
                addAll(arrivals())
                advanceTimeBy(BLOCK_MILLIS.toLong())
            }
        }

        suspend fun stall(millis: Int): StallReport {
            val capturedBefore = captured
            val arrivedBefore = ages.size
            transport.stalled.value = true
            run(millis)
            transport.stalled.value = false
            runCurrent()
            val burst = arrivals()
            val after = run(RECOVERY_MILLIS)
            return StallReport(
                stallMillis = millis,
                steadyAgeMs = 0,
                inFlightAgeMs = burst.firstOrNull() ?: -1,
                queuedChunks = (burst.size - 1).coerceAtLeast(0),
                maxQueuedAgeMs = burst.drop(1).maxOrNull() ?: -1,
                maxAgeAfterMs = after.maxOrNull() ?: -1,
                // The chunk in flight was captured before the stall.
                lostChunks = (captured - capturedBefore) - (ages.size - arrivedBefore - 1),
            )
        }

        val steady = run(STEADY_MILLIS)
        return listOf(stall(SHORT_STALL_MILLIS), stall(LONG_STALL_MILLIS))
            .map { it.copy(steadyAgeMs = steady.max()) }
    }

    private fun assertAgeLimitAcrossStalls(reports: List<StallReport>) = reports.forEach { report ->
        assertEquals(BLOCK_MILLIS.toLong(), report.steadyAgeMs, "one block of delay in steady state: $report")
        assertTrue(report.maxQueuedAgeMs in 0..MAX_LATENCY_MILLIS, "age bound of the backlog: $report")
        assertEquals(BLOCK_MILLIS.toLong(), report.maxAgeAfterMs, "live again after the backlog: $report")
    }

    @Test
    fun aStalledLinkSendsNoAudioOlderThanTheAgeLimit() = sourceTest { h, capture ->
        assertAgeLimitAcrossStalls(measureStalls(h, capture))
    }

    @Test
    fun flacStreamsWithItsCodecHeader() = sourceTest(encoders = FakeEncoderFactory()) { h, capture ->
        val server = connectSource(h)
        server.sourceCommand("start")
        runCurrent()
        val pcm = capture.capture(currentTime * 1_000)
        runCurrent()
        val start = server.clientStreamStarts.single()
        assertEquals("flac", start.codec())
        assertContentEquals(
            FakeEncoderFactory.HEADER,
            Base64.decode(start.getValue("codec_header").jsonPrimitive.content),
        )
        assertContentEquals(pcm, server.sourceChunks.single().second)
    }

    @Test
    fun audioFromBeforeTheFlacHeaderIsKept() {
        val encoders = FakeEncoderFactory(headerAfter = 2)
        sourceTest(encoders = encoders) { h, capture -> audioFromBeforeTheHeader(h, capture) }
    }

    private suspend fun TestScope.audioFromBeforeTheHeader(h: Harness, capture: FakeCapture) {
        val server = connectSource(h)
        server.sourceCommand("start")
        runCurrent()
        capture.capture(currentTime * 1_000)
        runCurrent()
        assertTrue(server.clientStreamStarts.isEmpty(), "no stream before the header")
        capture.capture(currentTime * 1_000 + 20_000)
        runCurrent()
        assertEquals("flac", server.clientStreamStarts.single().codec())
        assertEquals(2, server.sourceChunks.size)
    }

    @Test
    fun aFlacFailureReplacesTheFormatWithPcmForThisAndLaterStreams() {
        val encoders = FakeEncoderFactory(failAt = 2)
        sourceTest(encoders = encoders) { h, capture ->
            val server = connectSource(h)
            server.sourceCommand("start")
            runCurrent()
            capture.capture(currentTime * 1_000)
            capture.capture(currentTime * 1_000 + 20_000)
            runCurrent()
            assertEquals(listOf("flac", "pcm"), server.clientStreamStarts.map { it.codec() })
            assertEquals(2, server.sourceChunks.size)
            assertTrue(encoders.created.single().released)
            assertFalse("client-stream/end" in server.clientMessageTypes, "the open stream gets a new format")

            server.sourceCommand("stop")
            server.sourceCommand("start")
            runCurrent()
            capture.capture(currentTime * 1_000)
            runCurrent()
            assertEquals("pcm", server.clientStreamStarts.last().codec())
            assertEquals(1, encoders.created.size, "no new FLAC encoder after a failure")
        }
    }

    @Test
    fun aFlacEncoderWithoutAHeaderGivesWayToPcm() {
        val encoders = FakeEncoderFactory(headerAfter = null)
        sourceTest(encoders = encoders) { h, capture ->
            val server = connectSource(h)
            server.sourceCommand("start")
            runCurrent()
            capture.capture(currentTime * 1_000)
            runCurrent()
            assertTrue(server.clientStreamStarts.isEmpty())
            advanceTimeBy(2_100)
            capture.capture(currentTime * 1_000)
            runCurrent()
            assertEquals("pcm", server.clientStreamStarts.single().codec())
            assertEquals(1, server.sourceChunks.size)
        }
    }
}

private fun JsonObject.player(): JsonObject = getValue("player").jsonObject

private fun JsonObject.playerSupport(): JsonObject = getValue("player@v1_support").jsonObject

private fun JsonObject.commands(): List<String> =
    getValue("supported_commands").jsonArray.map { it.jsonPrimitive.content }

private fun JsonObject.level() = VolumeLevel(
    volume = getValue("volume").jsonPrimitive.content.toInt(),
    muted = getValue("muted").jsonPrimitive.content.toBooleanStrict(),
)

private fun FakeNoiseServer.helloPayload(): JsonObject =
    SendspinJson.parseToJsonElement(clientHello ?: "").jsonObject.getValue("payload").jsonObject

private fun JsonObject.codec(): String = getValue("codec").jsonPrimitive.content

private fun JsonObject.roles(): List<String> = getValue("supported_roles").jsonArray.map { it.jsonPrimitive.content }

/** What the server got around one stall of the link. Ages in ms from capture to arrival. */
private data class StallReport(
    val stallMillis: Int,
    val steadyAgeMs: Long,
    /** The chunk whose send was in progress when the link stalled: it cannot be called back. */
    val inFlightAgeMs: Long,
    /** The queued chunks that the client sent when the link came back. It dropped the older ones. */
    val queuedChunks: Int,
    val maxQueuedAgeMs: Long,
    /** The worst age in the second after the link came back. */
    val maxAgeAfterMs: Long,
    val lostChunks: Int,
)

private const val BLOCK_MILLIS = 20

/** The source's age limit for audio at send time. */
private const val MAX_LATENCY_MILLIS = 500
private const val STEADY_MILLIS = 1_000
private const val RECOVERY_MILLIS = 1_000
private const val SHORT_STALL_MILLIS = 1_000
private const val LONG_STALL_MILLIS = 3_000

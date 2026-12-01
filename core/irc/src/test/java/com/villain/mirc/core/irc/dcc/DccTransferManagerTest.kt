package com.villain.mirc.core.irc.dcc

import com.villain.mirc.core.irc.IrcEvent
import com.villain.mirc.core.irc.IrcEventBus
import com.villain.mirc.core.irc.client.IrcConnectionManager
import com.villain.mirc.core.irc.state.IrcStateTracker
import io.ktor.network.selector.SelectorManager
import io.ktor.network.sockets.InetSocketAddress
import io.ktor.network.sockets.aSocket
import io.ktor.network.sockets.openReadChannel
import io.ktor.network.sockets.openWriteChannel
import io.ktor.utils.io.readFully
import io.ktor.utils.io.writeFully
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.io.FilterOutputStream
import java.nio.ByteBuffer
import kotlin.time.Duration.Companion.milliseconds

class DccTransferManagerTest {

    private class RecordingCommitableStream(
        val buffer: ByteArrayOutputStream = ByteArrayOutputStream(),
    ) : FilterOutputStream(buffer), CommitableDccStream {
        var committed = false
        var aborted = false

        override fun write(b: ByteArray, off: Int, len: Int) {
            out.write(b, off, len)
        }

        override fun commit() {
            committed = true
        }

        override fun abort() {
            aborted = true
        }
    }

    @Test
    fun blocksDangerousExtensionsAutomatically() = runBlocking {
        val bus = IrcEventBus()
        val manager = DccTransferManager(bus, IrcConnectionManager(bus, IrcStateTracker()))
        val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
        try {
            manager.start(scope)
            delay(50.milliseconds)

            for (badFile in listOf("trojan.exe", "dropper.apk", "run.bat", "pwn.ps1", "sneaky.exe.")) {
                bus.emit(
                    IrcEvent.Ctcp(
                        serverId = 1L,
                        senderNick = "Attacker",
                        senderHost = "bad@host",
                        target = "ViLLaiN",
                        command = "DCC",
                        args = "SEND $badFile 2130706433 45001 1024",
                    )
                )
            }

            waitUntil { manager.transfers.value.size == 5 }
            assertTrue(manager.transfers.value.all { it.status == DccTransferStatus.BLOCKED_EXTENSION })
        } finally {
            manager.stop()
            scope.cancel()
        }
    }

    @Test
    fun downloadsSafeFileOverLoopbackAndCommitsStream() = runBlocking {
        val payload = "ViLLaiN mIRC DCC loopback download payload!".encodeToByteArray()
        val bus = IrcEventBus()
        val manager = DccTransferManager(bus, IrcConnectionManager(bus, IrcStateTracker()))
        val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
        val sink = RecordingCommitableStream()

        SelectorManager(Dispatchers.IO).use { selector ->
            aSocket(selector).tcp().bind("127.0.0.1", 0).use { server ->
                val port = (server.localAddress as InetSocketAddress).port
                var receivedAck = 0
                val serverJob = scope.launch {
                    server.accept().use { client ->
                        val writeCh = client.openWriteChannel(autoFlush = true)
                        val readCh = client.openReadChannel()
                        writeCh.writeFully(payload, 0, payload.size)
                        writeCh.flush()
                        val ackBuf = ByteArray(4)
                        readCh.readFully(ackBuf, 0, 4)
                        receivedAck = ByteBuffer.wrap(ackBuf).int
                    }
                }

                try {
                    manager.start(scope)
                    delay(50.milliseconds)

                    bus.emit(
                        IrcEvent.Ctcp(
                            serverId = 1L,
                            senderNick = "Friend",
                            senderHost = "friend@127.0.0.1",
                            target = "ViLLaiN",
                            command = "DCC",
                            args = "SEND hello.txt ${DccProtocol.ipv4ToUint32("127.0.0.1")} $port ${payload.size}",
                        )
                    )
                    waitUntil { manager.transfers.value.size == 1 }
                    val item = manager.transfers.value.first()
                    assertEquals(DccTransferStatus.OFFERED, item.status)

                    manager.acceptDownload(scope, item.id) { sink }
                    waitUntil { manager.transfers.value.first().status == DccTransferStatus.COMPLETED }
                    serverJob.join()

                    assertArrayEquals(payload, sink.buffer.toByteArray())
                    assertEquals(payload.size, receivedAck)
                    assertTrue(sink.committed)
                    assertFalse(sink.aborted)
                } finally {
                    manager.stop()
                    scope.cancel()
                }
            }
        }
    }

    @Test
    fun abortsStreamOnPrematureEof() = runBlocking {
        val partial = "only-half".encodeToByteArray()
        val bus = IrcEventBus()
        val manager = DccTransferManager(bus, IrcConnectionManager(bus, IrcStateTracker()))
        val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
        val sink = RecordingCommitableStream()

        SelectorManager(Dispatchers.IO).use { selector ->
            aSocket(selector).tcp().bind("127.0.0.1", 0).use { server ->
                val port = (server.localAddress as InetSocketAddress).port
                val serverJob = scope.launch {
                    server.accept().use { client ->
                        val writeCh = client.openWriteChannel(autoFlush = true)
                        writeCh.writeFully(partial, 0, partial.size)
                        writeCh.flush()
                    }
                }

                try {
                    manager.start(scope)
                    delay(50.milliseconds)

                    bus.emit(
                        IrcEvent.Ctcp(
                            serverId = 1L,
                            senderNick = "FlakyPeer",
                            senderHost = "flaky@127.0.0.1",
                            target = "ViLLaiN",
                            command = "DCC",
                            args = "SEND cut.txt ${DccProtocol.ipv4ToUint32("127.0.0.1")} $port ${partial.size * 4}",
                        )
                    )
                    waitUntil { manager.transfers.value.size == 1 }
                    val item = manager.transfers.value.first()

                    manager.acceptDownload(scope, item.id) { sink }
                    waitUntil { manager.transfers.value.first().status == DccTransferStatus.FAILED }
                    serverJob.join()

                    assertFalse(sink.committed)
                    assertTrue(sink.aborted)
                } finally {
                    manager.stop()
                    scope.cancel()
                }
            }
        }
    }

    @Test
    fun passiveSendVerifiesPeerAndUploadsOverLoopback() = runBlocking {
        val payload = "Passive reverse DCC upload test data".encodeToByteArray()
        val bus = IrcEventBus()
        val manager = DccTransferManager(bus, IrcConnectionManager(bus, IrcStateTracker()))
        val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

        SelectorManager(Dispatchers.IO).use { selector ->
            aSocket(selector).tcp().bind("127.0.0.1", 0).use { peerServer ->
                val port = (peerServer.localAddress as InetSocketAddress).port
                val received = ByteArray(payload.size)
                val peerJob = scope.launch {
                    peerServer.accept().use { incoming ->
                        incoming.openReadChannel().readFully(received, 0, received.size)
                    }
                }

                try {
                    manager.start(scope)
                    delay(50.milliseconds)

                    manager.initiatePassiveSend(
                        scope = scope,
                        serverId = 1L,
                        targetNick = "TrustedPeer",
                        fileName = "report.txt",
                        fileSize = payload.size.toLong(),
                        inputStreamProvider = { ByteArrayInputStream(payload) },
                    )

                    val sendItem = manager.transfers.value.first()
                    val token = sendItem.passiveToken!!
                    assertEquals(DccTransferStatus.OFFERED, sendItem.status)

                    // Spoofed reply from a different nick must NOT hijack the pending upload
                    bus.emit(
                        IrcEvent.Ctcp(
                            serverId = 1L,
                            senderNick = "Hijacker",
                            senderHost = "evil@127.0.0.1",
                            target = "ViLLaiN",
                            command = "DCC",
                            args = "SEND report.txt ${DccProtocol.ipv4ToUint32("127.0.0.1")} $port ${payload.size} $token",
                        )
                    )
                    delay(100.milliseconds)
                    assertEquals(
                        DccTransferStatus.OFFERED,
                        manager.transfers.value.first { it.id == sendItem.id }.status,
                    )

                    // Genuine passive reply from TrustedPeer triggers the outbound upload
                    bus.emit(
                        IrcEvent.Ctcp(
                            serverId = 1L,
                            senderNick = "TrustedPeer",
                            senderHost = "trusted@127.0.0.1",
                            target = "ViLLaiN",
                            command = "DCC",
                            args = "SEND report.txt ${DccProtocol.ipv4ToUint32("127.0.0.1")} $port ${payload.size} $token",
                        )
                    )

                    waitUntil {
                        manager.transfers.value.first { it.id == sendItem.id }.status == DccTransferStatus.COMPLETED
                    }
                    peerJob.join()
                    assertArrayEquals(payload, received)
                } finally {
                    manager.stop()
                    scope.cancel()
                }
            }
        }
    }

    private suspend fun waitUntil(timeoutMs: Long = 5_000L, predicate: () -> Boolean) {
        val deadline = System.currentTimeMillis() + timeoutMs
        while (System.currentTimeMillis() < deadline) {
            if (predicate()) return
            delay(25.milliseconds)
        }
        assertTrue("Condition timed out after ${timeoutMs}ms", predicate())
    }
}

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
import kotlinx.coroutines.CompletableDeferred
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
    fun rejectsLoopbackPrivateAndLinkLocalIpAddressesForSsrfProtection() = runBlocking {
        // Direct address classification checks
        val blockedHosts = listOf(
            "127.0.0.1",
            "127.255.255.254",
            "::1",
            "[::1]",
            "10.0.0.1",
            "10.255.12.34",
            "172.16.0.1",
            "172.31.255.254",
            "192.168.0.1",
            "192.168.1.42",
            "169.254.1.1",
            "fe80::1",
            "fe80::1%wlan0",
            "0.0.0.0",
            "::",
            "fc00::1",
            "fd12:3456:789a::1",
            "::ffff:127.0.0.1",
            "::ffff:10.0.0.1",
            "::ffff:192.168.1.1",
        )
        for (host in blockedHosts) {
            assertTrue("Expected $host to be blocked", DccTransferManager.isBlockedPeerAddress(host))
        }

        val allowedPublicHosts = listOf(
            "1.1.1.1",
            "8.8.8.8",
            "93.184.216.34",
            "172.15.255.255",
            "172.32.0.1",
            "2606:2800:220:1:248:1893:25c8:1946",
        )
        for (host in allowedPublicHosts) {
            assertFalse("Expected public address $host to be allowed", DccTransferManager.isBlockedPeerAddress(host))
        }

        // End-to-end rejection on incoming DCC downloads and passive DCC replies
        val bus = IrcEventBus()
        val manager = DccTransferManager(bus, IrcConnectionManager(bus, IrcStateTracker()))
        val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
        try {
            manager.start(scope)
            delay(50.milliseconds)

            val ssrfTargets = listOf(
                DccProtocol.ipv4ToUint32("127.0.0.1").toString(),
                DccProtocol.ipv4ToUint32("10.0.0.5").toString(),
                DccProtocol.ipv4ToUint32("172.16.10.2").toString(),
                DccProtocol.ipv4ToUint32("192.168.1.10").toString(),
                DccProtocol.ipv4ToUint32("169.254.169.254").toString(),
                "::1",
                "fe80::1",
            )

            for ((idx, ipToken) in ssrfTargets.withIndex()) {
                bus.emit(
                    IrcEvent.Ctcp(
                        serverId = 1L,
                        senderNick = "Attacker",
                        senderHost = "bad@host",
                        target = "Vill_User",
                        command = "DCC",
                        args = "SEND note_$idx.txt $ipToken 45001 128",
                    )
                )
            }
            waitUntil { manager.transfers.value.size == ssrfTargets.size }

            var streamFactoryInvoked = false
            for (item in manager.transfers.value) {
                manager.acceptDownload(scope, item.id) {
                    streamFactoryInvoked = true
                    RecordingCommitableStream()
                }
            }
            waitUntil { manager.transfers.value.all { it.status == DccTransferStatus.FAILED } }
            assertFalse("Output stream must never be opened for blocked SSRF IPs", streamFactoryInvoked)
            assertTrue(manager.transfers.value.all { it.errorMessage?.contains("Blocked non-public") == true })

            // Passive upload reply pointing to RFC1918 private IP must also fail immediately
            var inputOpened = false
            manager.initiatePassiveSend(
                scope = scope,
                serverId = 1L,
                targetNick = "Peer",
                fileName = "upload.txt",
                fileSize = 10L,
                inputStreamProvider = {
                    inputOpened = true
                    ByteArrayInputStream("0123456789".encodeToByteArray())
                },
            )
            val sendItem = manager.transfers.value.last()
            bus.emit(
                IrcEvent.Ctcp(
                    serverId = 1L,
                    senderNick = "Peer",
                    senderHost = "peer@host",
                    target = "Vill_User",
                    command = "DCC",
                    args = "SEND upload.txt ${DccProtocol.ipv4ToUint32("192.168.1.99")} 45555 10 ${sendItem.passiveToken}",
                )
            )
            waitUntil {
                manager.transfers.value.first { it.id == sendItem.id }.status == DccTransferStatus.FAILED
            }
            assertFalse("Input stream must never be opened for blocked passive SSRF IP", inputOpened)
        } finally {
            manager.stop()
            scope.cancel()
        }
    }

    @Test
    fun downloadsSafeFileOverLoopbackAndCommitsStream() = runBlocking {
        val payload = "ViLLaiN mIRC DCC loopback download payload!".encodeToByteArray()
        val bus = IrcEventBus()
        val manager = DccTransferManager(
            bus,
            IrcConnectionManager(bus, IrcStateTracker()),
            allowPrivateAddresses = true,
        )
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
        val manager = DccTransferManager(
            bus,
            IrcConnectionManager(bus, IrcStateTracker()),
            allowPrivateAddresses = true,
        )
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
    fun enforcesUnknownSizeByteCapAndIdleTimeout() = runBlocking {
        val bus = IrcEventBus()
        val manager = DccTransferManager(
            bus,
            IrcConnectionManager(bus, IrcStateTracker()),
            allowPrivateAddresses = true,
            maxUnknownSizeBytes = 32L,
            ioIdleTimeout = 250.milliseconds,
        )
        val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
        val capSink = RecordingCommitableStream()
        val stallSink = RecordingCommitableStream()
        val releaseStalledPeer = CompletableDeferred<Unit>()

        SelectorManager(Dispatchers.IO).use { selector ->
            aSocket(selector).tcp().bind("127.0.0.1", 0).use { server ->
                val port = (server.localAddress as InetSocketAddress).port
                val serverJob = scope.launch {
                    // 1. Oversized stream with unknown fileSize == 0
                    server.accept().use { client ->
                        val writeCh = client.openWriteChannel(autoFlush = true)
                        val huge = ByteArray(128) { 'X'.code.toByte() }
                        runCatching {
                            writeCh.writeFully(huge, 0, huge.size)
                            writeCh.flush()
                        }
                    }
                    // 2. Stalled peer that accepts TCP connection and sends nothing
                    server.accept().use {
                        releaseStalledPeer.await()
                    }
                }

                try {
                    manager.start(scope)
                    delay(50.milliseconds)

                    // Case 1: fileSize == 0L exceeds 32-byte cap
                    bus.emit(
                        IrcEvent.Ctcp(
                            serverId = 1L,
                            senderNick = "Flooder",
                            senderHost = "flood@127.0.0.1",
                            target = "Vill_User",
                            command = "DCC",
                            args = "SEND stream.txt ${DccProtocol.ipv4ToUint32("127.0.0.1")} $port 0",
                        )
                    )
                    waitUntil { manager.transfers.value.size == 1 }
                    manager.acceptDownload(scope, manager.transfers.value.first().id) { capSink }
                    waitUntil { manager.transfers.value.first().status == DccTransferStatus.FAILED }
                    assertTrue(capSink.aborted)
                    assertFalse(capSink.committed)

                    // Case 2: stalled peer triggers ioIdleTimeout
                    bus.emit(
                        IrcEvent.Ctcp(
                            serverId = 1L,
                            senderNick = "Staller",
                            senderHost = "stall@127.0.0.1",
                            target = "Vill_User",
                            command = "DCC",
                            args = "SEND hang.txt ${DccProtocol.ipv4ToUint32("127.0.0.1")} $port 1024",
                        )
                    )
                    waitUntil { manager.transfers.value.size == 2 }
                    val stallItem = manager.transfers.value[1]
                    manager.acceptDownload(scope, stallItem.id) { stallSink }
                    waitUntil { manager.transfers.value.first { it.id == stallItem.id }.status == DccTransferStatus.FAILED }
                    assertTrue(stallSink.aborted)
                    assertFalse(stallSink.committed)
                } finally {
                    releaseStalledPeer.complete(Unit)
                    serverJob.join()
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
        val manager = DccTransferManager(
            bus,
            IrcConnectionManager(bus, IrcStateTracker()),
            allowPrivateAddresses = true,
        )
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

    @Test
    fun acceptDownloadPreventsDuplicateConcurrentDownloads() = runBlocking {
        val payload = "Double-tap accept guard payload!".encodeToByteArray()
        val bus = IrcEventBus()
        val manager = DccTransferManager(
            bus,
            IrcConnectionManager(bus, IrcStateTracker()),
            allowPrivateAddresses = true,
        )
        val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
        val factoryCalls = java.util.concurrent.atomic.AtomicInteger(0)
        val acceptedConnections = java.util.concurrent.atomic.AtomicInteger(0)
        val sink = RecordingCommitableStream()

        SelectorManager(Dispatchers.IO).use { selector ->
            aSocket(selector).tcp().bind("127.0.0.1", 0).use { server ->
                val port = (server.localAddress as InetSocketAddress).port
                val serverJob = scope.launch {
                    server.accept().use { client ->
                        acceptedConnections.incrementAndGet()
                        val writeCh = client.openWriteChannel(autoFlush = true)
                        val readCh = client.openReadChannel()
                        // Hold briefly so concurrent accept calls overlap while transferring
                        delay(80.milliseconds)
                        writeCh.writeFully(payload, 0, payload.size)
                        writeCh.flush()
                        val ackBuf = ByteArray(4)
                        readCh.readFully(ackBuf, 0, 4)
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
                            target = "Vill_User",
                            command = "DCC",
                            args = "SEND guard.txt ${DccProtocol.ipv4ToUint32("127.0.0.1")} $port ${payload.size}",
                        )
                    )
                    waitUntil { manager.transfers.value.size == 1 }
                    val item = manager.transfers.value.first()
                    assertEquals(DccTransferStatus.OFFERED, item.status)

                    // Simulate rapid double-tap on Accept before coroutine runs
                    manager.acceptDownload(scope, item.id) {
                        factoryCalls.incrementAndGet()
                        sink
                    }
                    assertEquals(
                        DccTransferStatus.TRANSFERRING,
                        manager.transfers.value.first { it.id == item.id }.status,
                    )
                    manager.acceptDownload(scope, item.id) {
                        factoryCalls.incrementAndGet()
                        RecordingCommitableStream()
                    }
                    manager.acceptDownload(scope, item.id) {
                        factoryCalls.incrementAndGet()
                        RecordingCommitableStream()
                    }

                    waitUntil {
                        manager.transfers.value.first { it.id == item.id }.status == DccTransferStatus.COMPLETED
                    }
                    serverJob.join()

                    assertEquals(1, factoryCalls.get())
                    assertEquals(1, acceptedConnections.get())
                    assertArrayEquals(payload, sink.buffer.toByteArray())
                    assertTrue(sink.committed)
                } finally {
                    manager.stop()
                    scope.cancel()
                }
            }
        }
    }

    @Test
    fun passiveSendDrainsTrailingAckBeforeClosingSocket() = runBlocking {
        val payload = "mIRC trailing ACK drain payload".encodeToByteArray()
        val bus = IrcEventBus()
        val manager = DccTransferManager(
            bus,
            IrcConnectionManager(bus, IrcStateTracker()),
            allowPrivateAddresses = true,
        )
        val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

        SelectorManager(Dispatchers.IO).use { selector ->
            aSocket(selector).tcp().bind("127.0.0.1", 0).use { peerServer ->
                val port = (peerServer.localAddress as InetSocketAddress).port
                val received = ByteArray(payload.size)
                var ackSentCleanly = false
                val peerJob = scope.launch {
                    peerServer.accept().use { incoming ->
                        val readCh = incoming.openReadChannel()
                        val writeCh = incoming.openWriteChannel(autoFlush = true)
                        readCh.readFully(received, 0, received.size)
                        delay(50.milliseconds)
                        val ack = ByteBuffer.allocate(4).putInt(payload.size).array()
                        writeCh.writeFully(ack, 0, 4)
                        writeCh.flush()
                        ackSentCleanly = true
                    }
                }

                try {
                    manager.start(scope)
                    delay(50.milliseconds)

                    manager.initiatePassiveSend(
                        scope = scope,
                        serverId = 1L,
                        targetNick = "MircPeer",
                        fileName = "acktest.txt",
                        fileSize = payload.size.toLong(),
                        inputStreamProvider = { ByteArrayInputStream(payload) },
                    )
                    val sendItem = manager.transfers.value.first()
                    val token = sendItem.passiveToken!!

                    bus.emit(
                        IrcEvent.Ctcp(
                            serverId = 1L,
                            senderNick = "MircPeer",
                            senderHost = "mirc@127.0.0.1",
                            target = "Vill_User",
                            command = "DCC",
                            args = "SEND acktest.txt ${DccProtocol.ipv4ToUint32("127.0.0.1")} $port ${payload.size} $token",
                        )
                    )

                    waitUntil {
                        manager.transfers.value.first { it.id == sendItem.id }.status == DccTransferStatus.COMPLETED
                    }
                    peerJob.join()
                    assertTrue(ackSentCleanly)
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

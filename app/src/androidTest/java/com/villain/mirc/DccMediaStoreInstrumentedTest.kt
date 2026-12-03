package com.villain.mirc

import android.content.ContentUris
import android.os.Build
import android.os.Environment
import android.provider.MediaStore
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.villain.mirc.core.irc.IrcEvent
import com.villain.mirc.core.irc.IrcEventBus
import com.villain.mirc.core.irc.client.IrcConnectionManager
import com.villain.mirc.core.irc.dcc.DccProtocol
import com.villain.mirc.core.irc.dcc.DccTransferManager
import com.villain.mirc.core.irc.dcc.DccTransferStatus
import com.villain.mirc.core.irc.state.IrcStateTracker
import com.villain.mirc.service.MediaStoreDccStorage
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import java.io.DataInputStream
import java.net.InetAddress
import java.net.ServerSocket
import kotlin.time.Duration.Companion.milliseconds

@RunWith(AndroidJUnit4::class)
class DccMediaStoreInstrumentedTest {

    @Test
    fun dccDownloadSavesToMediaStoreDownloadsAndBlocksDangerousExtensions() = runBlocking {
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        val storage = MediaStoreDccStorage(context)
        val bus = IrcEventBus()
        val manager = DccTransferManager(
            bus,
            IrcConnectionManager(bus, IrcStateTracker()),
            allowPrivateAddresses = true,
        )
        val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

        val uniqueName = "villain_m5_verify_${System.currentTimeMillis()}.txt"
        val payload = "Android 17 MediaStore Downloads/ViLLaiN-mIRC Scoped Storage OK!".encodeToByteArray()

        ServerSocket(0, 1, InetAddress.getByName("127.0.0.1")).use { server ->
            val port = server.localPort
            var receivedAck = 0
            val serverJob = scope.launch(Dispatchers.IO) {
                server.accept().use { client ->
                    client.getOutputStream().write(payload)
                    client.getOutputStream().flush()
                    receivedAck = DataInputStream(client.getInputStream()).readInt()
                }
            }

            try {
                manager.start(scope)
                delay(50.milliseconds)

                // 1. Dangerous extensions must be blocked automatically
                for (bad in listOf("evil.exe", "dropper.apk", "run.bat", "pwn.ps1")) {
                    bus.emit(
                        IrcEvent.Ctcp(
                            serverId = 1L,
                            senderNick = "MaliciousPeer",
                            senderHost = "bad@host",
                            target = "ViLLaiN",
                            command = "DCC",
                            args = "SEND $bad ${DccProtocol.ipv4ToUint32("127.0.0.1")} $port 1024",
                        )
                    )
                }
                waitUntil { manager.transfers.value.size == 4 }
                assertTrue(manager.transfers.value.all { it.status == DccTransferStatus.BLOCKED_EXTENSION })

                // 2. Safe file offer downloads via Ktor TCP socket straight into MediaStore Downloads/ViLLaiN-mIRC/
                bus.emit(
                    IrcEvent.Ctcp(
                        serverId = 1L,
                        senderNick = "TrustedPeer",
                        senderHost = "peer@127.0.0.1",
                        target = "ViLLaiN",
                        command = "DCC",
                        args = "SEND $uniqueName ${DccProtocol.ipv4ToUint32("127.0.0.1")} $port ${payload.size}",
                    )
                )
                waitUntil { manager.transfers.value.size == 5 }
                val safeOffer = manager.transfers.value.last()
                assertEquals(DccTransferStatus.OFFERED, safeOffer.status)

                manager.acceptDownload(scope, safeOffer.id) { fileName ->
                    storage.openDownloadStream(fileName)
                }
                waitUntil {
                    manager.transfers.value.first { it.id == safeOffer.id }.status == DccTransferStatus.COMPLETED
                }
                serverJob.join()
                assertEquals(payload.size, receivedAck)

                // 3. Verify the committed file exists in MediaStore.Downloads with IS_PENDING=0 and exact bytes
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                    val resolver = context.contentResolver
                    val projection = arrayOf(
                        MediaStore.Downloads._ID,
                        MediaStore.Downloads.RELATIVE_PATH,
                        MediaStore.Downloads.IS_PENDING,
                    )
                    val uri = resolver.query(
                        MediaStore.Downloads.EXTERNAL_CONTENT_URI,
                        projection,
                        "${MediaStore.Downloads.DISPLAY_NAME} = ?",
                        arrayOf(uniqueName),
                        null,
                    )?.use { c ->
                        if (c.moveToFirst()) {
                            val id = c.getLong(0)
                            val relPath = c.getString(1)
                            val isPending = c.getInt(2)
                            assertTrue(
                                "Unexpected relative path: $relPath",
                                relPath.contains("${Environment.DIRECTORY_DOWNLOADS}/ViLLaiN-mIRC"),
                            )
                            assertEquals(0, isPending)
                            ContentUris.withAppendedId(MediaStore.Downloads.EXTERNAL_CONTENT_URI, id)
                        } else {
                            null
                        }
                    }
                    assertNotNull("File not found in MediaStore.Downloads", uri)
                    val savedBytes = resolver.openInputStream(uri!!)?.use { it.readBytes() }
                    assertArrayEquals(payload, savedBytes)
                    // Clean up verification file
                    resolver.delete(uri, null, null)
                }

                // 4. Verify aborted MediaStore download cleans up pending row
                val abortedName = "villain_m5_aborted_${System.currentTimeMillis()}.txt"
                storage.openDownloadStream(abortedName)?.use { os ->
                    os.write("partial".encodeToByteArray())
                    // Closing without commit() must abort and remove the IS_PENDING row
                }
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                    val foundAfterAbort = context.contentResolver.query(
                        MediaStore.Downloads.EXTERNAL_CONTENT_URI,
                        arrayOf(MediaStore.Downloads._ID),
                        "${MediaStore.Downloads.DISPLAY_NAME} = ?",
                        arrayOf(abortedName),
                        null,
                    )?.use { if (it.moveToFirst()) it.getLong(0) else null }
                    assertNull("Aborted pending file should have been deleted", foundAfterAbort)
                }
            } finally {
                manager.stop()
                scope.cancel()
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

package com.zeren.aera

import com.zeren.aera.data.ChatLine
import com.zeren.aera.data.OfflineHistorySnapshot
import com.zeren.aera.data.OfflineStore
import com.zeren.aera.data.SessionRow
import com.zeren.aera.data.validateTransferUrl
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.nio.file.Files

class Phase1HardeningTest {

    @Test
    fun validateTransferUrlAllowsHttpsAndPrivateOrLoopbackHttpAndRejectsPublicCleartextOrUnsupportedSchemes() {
        assertNull(validateTransferUrl("https://updates.example.com/latest.json"))
        assertNull(validateTransferUrl("http://localhost:8080/latest.json"))
        assertNull(validateTransferUrl("http://127.0.0.1:3000/app.apk"))
        assertNull(validateTransferUrl("http://192.168.1.42:8080/app.apk"))
        assertNull(validateTransferUrl("http://10.0.0.12:8080/latest.json"))
        assertNull(validateTransferUrl("http://100.64.0.1:8080/latest.json"))
        assertNull(validateTransferUrl("http://100.127.255.1:8080/latest.json"))
        assertNull(validateTransferUrl("http://devbox.tailnet.ts.net:8080/app.apk"))

        assertNotNull(validateTransferUrl("http://example.com/latest.json"))
        assertNotNull(validateTransferUrl("http://203.0.113.10:8080/app.apk"))
        assertNotNull(validateTransferUrl("ftp://example.com/app.apk"))
        assertNotNull(validateTransferUrl("file:///sdcard/app.apk"))
        assertNotNull(validateTransferUrl("not a url"))
    }

    @Test
    fun validateDshLaunchUrlBlocksPublicCleartextAndAllowsHttpsLanAndTailscale() {
        assertNull(validateDshLaunchUrl("https://dsh.example.com"))
        assertNull(validateDshLaunchUrl("http://localhost:3000"))
        assertNull(validateDshLaunchUrl("http://127.0.0.1:8080"))
        assertNull(validateDshLaunchUrl("http://192.168.0.10:8080"))
        assertNull(validateDshLaunchUrl("http://10.1.2.3:8080"))
        assertNull(validateDshLaunchUrl("http://100.100.100.100:8080"))
        assertNull(validateDshLaunchUrl("http://mybox.ts.net:8080"))

        assertEquals(PUBLIC_CLEARTEXT_DSH_ERROR, validateDshLaunchUrl("http://example.com:8080"))
        assertEquals(PUBLIC_CLEARTEXT_DSH_ERROR, validateDshLaunchUrl("http://203.0.113.5:8080"))
    }

    @Test
    fun offlineStoreClearAllRemovesSessionsAndHistory() {
        val tempRoot = Files.createTempDirectory("aera-offline-test").toFile()
        try {
            val store = OfflineStore(tempRoot)
            val sessions = listOf(SessionRow("s1", "Test session", false, "/work"))
            val history = OfflineHistorySnapshot(
                sessionId = "s1",
                savedAtMs = 1234L,
                lines = listOf(ChatLine(role = "user", text = "hello", seq = 1L)),
                hasMore = false,
            )
            store.saveSessions(sessions)
            store.saveHistory(history)

            assertEquals(sessions, store.loadSessions())
            assertEquals(history, store.loadHistory("s1"))
            assertTrue(tempRoot.exists())

            store.clearAll()

            assertFalse(tempRoot.exists())
            assertTrue(store.loadSessions().isEmpty())
            assertNull(store.loadHistory("s1"))
        } finally {
            tempRoot.deleteRecursively()
        }
    }
}

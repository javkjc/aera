package com.zeren.aera.data

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Test

class QrLoginTest {
    private val credential = "A".repeat(43)

    @Test
    fun builtInQrOnHttpHostParses() {
        val ticket = parseQrLoginTicket("http://100.64.1.2:3080/?login=qr#$credential")
        assertNotNull(ticket)
        ticket!!
        assertEquals(credential, ticket.credential)
        assertEquals("http://100.64.1.2:3080/?login=qr", ticket.exchangeUrl)
        assertEquals("100.64.1.2", ticket.link.host)
        assertEquals(3080, ticket.link.port)
        assertEquals("http://100.64.1.2:3080", ticket.link.baseUrl)
    }

    @Test
    fun builtInQrWithBasePathAndHttpsParses() {
        val ticket = parseQrLoginTicket("https://vm.example.com:8443/dsh/?login=qr#$credential")
        assertNotNull(ticket)
        ticket!!
        assertEquals("https://vm.example.com:8443/dsh", ticket.link.baseUrl)
        assertEquals("wss://vm.example.com:8443/dsh", ticket.link.wsBaseUrl)
        assertEquals("https://vm.example.com:8443/dsh/?login=qr", ticket.exchangeUrl)
    }

    @Test
    fun malformedOrNonBuiltInQrIsRejected() {
        assertNull(parseQrLoginTicket("http://h:3080/?login=qr#short"))
        assertNull(parseQrLoginTicket("http://h:3080/#$credential"))
        assertNull(parseQrLoginTicket("hello"))
    }

    @Test
    fun launchLinkQrRemainsAcceptedAsTokenLink() {
        val link = DshLink.parse("https://box.tailnet.ts.net/?token=t0k")
        assertNotNull(link)
        assertEquals("t0k", link!!.token)
        assertEquals("https://box.tailnet.ts.net/?token=t0k", link.launchLinkText())
    }
}

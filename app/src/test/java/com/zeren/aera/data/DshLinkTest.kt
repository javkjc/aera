package com.zeren.aera.data

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Test

class DshLinkTest {
    @Test
    fun plainHttpHostAndPort() {
        val link = DshLink.parse("http://100.64.1.2:3080/?token=abc_-123")
        assertNotNull(link)
        link!!
        assertEquals("100.64.1.2", link.host)
        assertEquals(3080, link.port)
        assertEquals("abc_-123", link.token)
        assertEquals("http://100.64.1.2:3080", link.origin)
        assertEquals("", link.pathPrefix)
        assertEquals("http://100.64.1.2:3080", link.baseUrl)
        assertEquals("ws://100.64.1.2:3080", link.wsBaseUrl)
    }

    @Test
    fun httpsDomainWithDefaultPortAndNoPort() {
        val link = DshLink.parse("https://box.tailnet.ts.net/?token=t0k")
        assertNotNull(link)
        link!!
        assertEquals("box.tailnet.ts.net", link.host)
        assertEquals(443, link.port)
        assertEquals("https://box.tailnet.ts.net", link.baseUrl)
        assertEquals("wss://box.tailnet.ts.net", link.wsBaseUrl)
    }

    @Test
    fun httpsWithBasePathAndExtraQuery() {
        val link = DshLink.parse("https://vm.example.com:8443/dsh/?token=t0k&other=1")
        assertNotNull(link)
        link!!
        assertEquals("https://vm.example.com:8443", link.origin)
        assertEquals("/dsh", link.pathPrefix)
        assertEquals("https://vm.example.com:8443/dsh", link.baseUrl)
        assertEquals("wss://vm.example.com:8443/dsh", link.wsBaseUrl)
    }

    @Test
    fun linkInsidePastedText() {
        val link = DshLink.parse("dsh web: http://10.0.0.5:3080/?token=abc\n")
        assertNotNull(link)
        assertEquals("10.0.0.5", link!!.host)
    }

    @Test
    fun missingTokenOrWrongSchemeIsRejected() {
        assertNull(DshLink.parse("http://host:3080/"))
        assertNull(DshLink.parse("ftp://host/?token=abc"))
        assertNull(DshLink.parse("not a url"))
    }
}

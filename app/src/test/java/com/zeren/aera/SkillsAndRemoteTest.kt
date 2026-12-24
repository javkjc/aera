package com.zeren.aera

import com.zeren.aera.data.parseRemoteLoginUrl
import com.zeren.aera.data.parseRemotePairingRequests
import com.zeren.aera.data.parseSkillList
import kotlinx.serialization.json.Json
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class SkillsAndRemoteTest {
    @Test
    fun parsesSessionSkillEntryShape() {
        val skills = parseSkillList(Json.parseToJsonElement(
            """{"skills":[
              {"path":"/skills/github/SKILL.md","name":"github","description":"Work with gh CLI",
               "whenToUse":"When a task touches GitHub","modelInvocable":true},
              {"name":"human","description":"Human-only flow","modelInvocable":false}
            ]}""",
        ))
        assertEquals(2, skills.size)
        assertEquals("github", skills[0].id)
        assertEquals("github", skills[0].name)
        assertEquals("Work with gh CLI", skills[0].description)
        assertEquals("When a task touches GitHub", skills[0].whenToUse)
        assertEquals("/skills/github/SKILL.md", skills[0].path)
        assertTrue(skills[0].modelInvocable)
        assertEquals("human", skills[1].id)
        assertFalse(skills[1].modelInvocable)
        assertNull(skills[1].path)
    }

    @Test
    fun parsesRemoteLoginUrlAndPendingPairingRequests() {
        assertEquals(
            "https://host.example/connect?t=1",
            parseRemoteLoginUrl(Json.parseToJsonElement("""{"loginUrl":"https://host.example/connect?t=1"}""")),
        )
        assertEquals(
            "https://host.example/direct",
            parseRemoteLoginUrl(Json.parseToJsonElement(""""https://host.example/direct"""")),
        )
        assertNull(parseRemoteLoginUrl(Json.parseToJsonElement("""{}""")))

        val requests = parseRemotePairingRequests(Json.parseToJsonElement(
            """{"requests":[{"id":"r1","code":"123456","authority":"https://host.example","sourceIp":"1.2.3.4","expiresInMs":90000}],"pollIntervalMs":1000}""",
        ))
        assertEquals(1, requests.size)
        assertEquals("r1", requests[0].id)
        assertEquals("123456", requests[0].code)
        assertEquals("https://host.example", requests[0].authority)
        assertEquals("1.2.3.4", requests[0].sourceIp)
        assertEquals(90000L, requests[0].expiresInMs)
    }
}

package com.zeren.aera

import com.zeren.aera.data.connectorStateLabel
import com.zeren.aera.data.parseConnectorList
import com.zeren.aera.data.parseMarketPluginList
import kotlinx.serialization.json.Json
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class ConnectorsTest {
    @Test
    fun parsesConnectorAccountViewsAndCommands() {
        val connectors = parseConnectorList(Json.parseToJsonElement(
            """{"accounts":[
              {"key":"github","copy":{"title":{"en":"GitHub"},"hint":"Sign in to GitHub"},
               "display":{"phase":"connected","status":{"en":"Connected as javkjc"},"badge":{"en":"Ready"},
                 "buttons":[{"label":{"en":"Reconnect"},"command":{"kind":"start","operation":"connect"}}]}},
              {"key":"slack","copy":{"title":{"en":"Slack"},"hint":"Sign in to Slack"},
               "display":{"phase":"disconnected","status":{"en":"Not connected"},
                 "buttons":[],
                 "failure":{"text":{"en":"Token expired"},"details":["re-run auth"]}},
               "operation":{"id":"op-1","cancellable":true,"authorizationUrl":"https://example.com/auth"}}
            ]}""",
        ))
        assertEquals(2, connectors.size)
        assertTrue(connectors[0].isConnected)
        assertEquals("GitHub", connectors[0].name)
        assertEquals("Sign in to GitHub", connectors[0].description)
        assertEquals("Connected as javkjc", connectors[0].accountLabel)
        assertEquals("Ready", connectors[0].badge)
        assertEquals("connect", connectors[0].startOperation)

        assertFalse(connectors[1].isConnected)
        assertEquals("Token expired", connectors[1].error)
        assertEquals("op-1", connectors[1].operationId)
        assertTrue(connectors[1].operationCancellable)
        assertEquals("https://example.com/auth", connectors[1].authUrl)

        assertEquals("Connected", connectorStateLabel("connected"))
        assertEquals("Checking", connectorStateLabel("checking"))
        assertEquals("Connecting", connectorStateLabel("connecting"))
        assertEquals("Unavailable", connectorStateLabel("unavailable"))
    }

    @Test
    fun parsesMarketSearchResultEntries() {
        val plugins = parseMarketPluginList(Json.parseToJsonElement(
            """{"url":"https://market.example/index.json","title":{"en":"Market"},"fetchedAt":1,
               "entries":[
                 {"name":"dsh-web","title":{"en":"Web Search"},"description":{"en":"Search tool"},
                  "author":"dsh","defaultVersion":"1.2.0",
                  "installation":{"status":"installed","installedVersion":"1.2.0"},
                  "versions":[{"version":"1.2.0","compatibility":{"compatible":true},"install":{"spec":"dsh-web@1.2.0"}}]},
                 {"name":"dsh-new","title":{"en":"New Plugin"},"installation":{"status":"not-installed"},
                  "versions":[{"version":"2.0.0","compatibility":{"compatible":true},"install":{"spec":"dsh-new@2.0.0"}}]}
               ],"total":2,"nextOffset":null}""",
        ))
        assertEquals(2, plugins.size)
        assertEquals("Web Search", plugins[0].name)
        assertEquals("Search tool", plugins[0].description)
        assertEquals("1.2.0", plugins[0].version)
        assertTrue(plugins[0].installed)
        assertEquals("dsh", plugins[0].publisher)
        assertEquals("dsh-web@1.2.0", plugins[0].installSpec)

        assertEquals("New Plugin", plugins[1].name)
        assertFalse(plugins[1].installed)
        assertEquals("2.0.0", plugins[1].version)
        assertEquals("dsh-new@2.0.0", plugins[1].installSpec)
    }
}

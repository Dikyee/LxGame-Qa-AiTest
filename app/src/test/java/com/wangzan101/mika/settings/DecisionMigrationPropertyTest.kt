package com.wangzan101.mika.settings

import com.wangzan101.mika.core.decision.*
import com.wangzan101.mika.core.testing.Properties
import kotlinx.serialization.json.*
import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import javax.crypto.KeyGenerator

class DecisionMigrationPropertyTest {
    @get:Rule val tmp = TemporaryFolder()
    private val cipher = AesGcmKeyCipher { key }
    private val key = KeyGenerator.getInstance("AES").apply { init(256) }.generateKey()
    @Test fun legacyJevMigrationPreservesStateAndCredentialsButNewExplicitProtocolsAreNeverOverwritten() {
        Properties.check("legacy-jev-protocol-migration", cases = 180, generate = { r ->
            Triple(r.nextInt(1, 10000), r.nextBoolean(), r.nextBoolean())
        }) { (n, enabled, versioned) ->
            val dir = tmp.newFolder()
            val endpoint = "https://gateway$n.example/openrouter/api/alpha/decisions"
            val model = "typesafe/jev-$n"; val token = "synthetic-key-$n"
            val record = buildJsonObject {
                put("enabled", enabled); put("endpoint", endpoint); put("model", model)
                put("protocol", "Google"); put("apiKey", token)
                if (versioned) put("protocolVersion", 1)
            }
            dir.resolve("decision-model.bin").writeBytes(cipher.encrypt(record.toString().toByteArray()))
            val settings = DecisionSettings(dir, cipher)
            assertEquals(enabled, settings.state.value.enabled); assertEquals(model, settings.state.value.model)
            assertEquals(endpoint, settings.state.value.endpoint); assertEquals(token, settings.apiKey())
            assertEquals(if (versioned) DecisionProtocol.Google else DecisionProtocol.SystemOne, settings.state.value.protocol)
            settings.save(settings.state.value, token)
            val restored = DecisionSettings(dir, cipher)
            assertEquals(settings.state.value, restored.state.value); assertEquals(token, restored.apiKey())
        }
    }
}

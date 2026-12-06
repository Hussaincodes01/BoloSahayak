package com.bolosahayak.app.core

import android.net.Uri
import androidx.test.ext.junit.runners.AndroidJUnit4
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config

@RunWith(AndroidJUnit4::class)
@Config(sdk = [35])
class ServerConfigTest {
    private fun parse(s: String) = ServerConfig.parse(Uri.parse(s))
    private val pin = "sha256:wEFP9MDtZXnTFpn8tluOYAbMKrgdTK95g_-ytYwNegM"

    @Test fun acceptsAnHttpsTunnel() {
        val s = parse("bolosahayak://server?url=https%3A%2F%2Fcalm-river.trycloudflare.com&pin=$pin")!!
        assertEquals("https://calm-river.trycloudflare.com/v1/", s.apiBase)
        assertEquals(pin, s.pin)
    }

    @Test fun acceptsTheEmulatorHostOverHttp() {
        assertEquals("http://10.0.2.2:8080/v1/", parse("bolosahayak://server?url=http%3A%2F%2F10.0.2.2%3A8080")!!.apiBase)
    }

    @Test fun rejectsUnsafeLinks() {
        assertNull(parse("bolosahayak://server?url=http%3A%2F%2Fevil.example.com"))          // plain http on the internet
        assertNull(parse("bolosahayak://server?url=https%3A%2F%2Fuser%3Apw%40evil.com"))     // credentials
        assertNull(parse("bolosahayak://server?url=https%3A%2F%2Fevil.com%2Fphish"))         // a path
        assertNull(parse("bolosahayak://server?url=https%3A%2F%2Fok.com&pin=nonsense"))     // malformed pin
        assertNull(parse("bolosahayak://other?url=https%3A%2F%2Fok.com"))
    }
}

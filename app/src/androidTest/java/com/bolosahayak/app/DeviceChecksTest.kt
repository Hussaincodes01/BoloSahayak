package com.bolosahayak.app

import android.os.Build
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.bolosahayak.app.core.designsystem.components.GlassShader
import com.bolosahayak.app.core.templates.DraftTemplates
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import org.junit.Assert.assertTrue
import org.junit.Assume.assumeTrue
import org.junit.Test
import org.junit.runner.RunWith

/** Checks that need a real Android runtime (run on the CI emulator). */
@RunWith(AndroidJUnit4::class)
class DeviceChecksTest {
    /** The glass-bubble AGSL shader must compile on the device GPU stack (Android 13+). */
    @Test fun glassShaderCompiles() {
        assumeTrue(Build.VERSION.SDK_INT >= 33)
        assertTrue(GlassShader.compiles())
    }

    /** Post-quantum crypto on the real Android runtime: ML-DSA-65 check of the signed keys, then an ML-KEM-768 seal. */
    @Test fun postQuantumWorksOnDevice() {
        val text = javaClass.classLoader!!.getResource("pq/vectors.json").readText()
        val vec = com.bolosahayak.app.data.remote.Network.json.parseToJsonElement(text).jsonObject
        val doc = com.bolosahayak.app.data.remote.Network.json.decodeFromJsonElement(com.bolosahayak.app.data.remote.PqKeysDto.serializer(), vec["keys"]!!)
        val keys = com.bolosahayak.app.core.crypto.PqEnvelope.verifyOrThrow(doc, vec["sig_public"]!!.jsonPrimitive.content)
        val env = com.bolosahayak.app.core.crypto.PqEnvelope.seal(keys, "{}".toByteArray(), com.bolosahayak.app.core.crypto.PqEnvelope.aad("case", "device"))
        assertTrue(env.ct.length > 1400)
    }

    /** The template library is bundled as an asset and loads on the device. */
    @Test fun templatesAreBundled() {
        val ctx = InstrumentationRegistry.getInstrumentation().targetContext
        assertTrue(DraftTemplates.load(ctx).size >= 10)
    }
}

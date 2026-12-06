package com.bolosahayak.app

import android.os.Build
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.bolosahayak.app.core.designsystem.components.GlassShader
import com.bolosahayak.app.core.templates.DraftTemplates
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

    /** The template library is bundled as an asset and loads on the device. */
    @Test fun templatesAreBundled() {
        val ctx = InstrumentationRegistry.getInstrumentation().targetContext
        assertTrue(DraftTemplates.load(ctx).size >= 10)
    }
}

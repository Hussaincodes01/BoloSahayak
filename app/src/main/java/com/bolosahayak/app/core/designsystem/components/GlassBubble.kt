package com.bolosahayak.app.core.designsystem.components

import android.graphics.RuntimeShader
import android.os.Build
import androidx.annotation.RequiresApi
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.LinearOutSlowInEasing
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.animation.core.withInfiniteAnimationFrameMillis
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.ShaderBrush
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.max
import kotlin.math.sin

/**
 * The assistant's voice as a liquid glass bubble.
 *
 * - [speakLevel] (0..1): loudness of Sahayak's voice. The fluid inside churns, the surface ripples and the glow grows.
 * - [listenLevel] (0..1): the user's microphone level while Sahayak listens. Gentler ripples.
 * - [thinking]: slow swirl while a reply is being prepared.
 *
 * Android 13+ draws it with an AGSL shader (refraction, Fresnel rim, specular highlights, caustics);
 * older phones get a Canvas version with the same shape and motion.
 */
@Composable
fun GlassBubble(
    modifier: Modifier = Modifier,
    size: Dp = 220.dp,
    speakLevel: Float = 0f,
    listenLevel: Float = 0f,
    thinking: Boolean = false,
    core: Color = Color(0xFFF26B3A),
    edge: Color = Color(0xFFFFB38F),
) {
    var time by remember { mutableFloatStateOf(0f) }
    LaunchedEffect(Unit) {
        // withInfiniteAnimationFrameMillis lets tests and "remove animations" settings pause the loop.
        val start = withInfiniteAnimationFrameMillis { it }
        while (true) withInfiniteAnimationFrameMillis { time = (it - start) / 1000f }
    }
    val speak by animateFloatAsState(speakLevel.coerceIn(0f, 1f), tween(140, easing = LinearOutSlowInEasing), label = "speak")
    val listen by animateFloatAsState(listenLevel.coerceIn(0f, 1f), tween(220, easing = FastOutSlowInEasing), label = "listen")
    val think by animateFloatAsState(if (thinking) 1f else 0f, tween(500), label = "think")
    val label = when {
        speakLevel > 0.05f -> "Sahayak is speaking"
        listenLevel > 0.05f -> "Sahayak is listening"
        thinking -> "Sahayak is thinking"
        else -> "Sahayak"
    }
    Box(modifier.size(size).semantics { contentDescription = label }, contentAlignment = Alignment.Center) {
        val shaderOk = Build.VERSION.SDK_INT >= 33 && remember { GlassShader.compiles() }
        if (shaderOk) {
            ShaderBubble(Modifier.size(size), time, speak, listen, think, core, edge)
        } else {
            CanvasBubble(Modifier.size(size), time, speak, listen, think, core, edge)
        }
    }
}

@RequiresApi(33)
@Composable
private fun ShaderBubble(modifier: Modifier, time: Float, speak: Float, listen: Float, think: Float, core: Color, edge: Color) {
    val shader = remember { RuntimeShader(GlassShader.SRC) }
    Box(
        modifier.drawWithCache {
            val brush = ShaderBrush(shader)
            onDrawBehind {
                shader.setFloatUniform("size", this.size.width, this.size.height)
                shader.setFloatUniform("time", time + think * time * 0.3f)
                shader.setFloatUniform("speak", speak)
                shader.setFloatUniform("listen", listen)
                shader.setFloatUniform("colorA", core.red, core.green, core.blue, 1f)
                shader.setFloatUniform("colorB", edge.red, edge.green, edge.blue, 1f)
                drawRect(brush)
            }
        },
    )
}

/** Same bubble for Android 8–12: a wobbling outline, layered fluid blobs, rim light and a specular glint. */
@Composable
private fun CanvasBubble(modifier: Modifier, time: Float, speak: Float, listen: Float, think: Float, core: Color, edge: Color) {
    Canvas(modifier) {
        val c = center
        val base = this.size.minDimension * 0.39f
        val energy = max(speak, listen * 0.7f)
        val wob = base * (0.02f + 0.06f * energy)
        val path = Path()
        val steps = 96
        for (i in 0..steps) {
            val a = (i.toFloat() / steps) * 2f * PI.toFloat()
            val r = base + wob * (0.6f * sin(a * 3f + time * 1.7f) + 0.3f * sin(a * 5f - time * 2.3f) + 0.25f * sin(a * 2f + time * 0.9f))
            val p = Offset(c.x + r * cos(a), c.y + r * sin(a))
            if (i == 0) path.moveTo(p.x, p.y) else path.lineTo(p.x, p.y)
        }
        path.close()
        // Glow
        drawCircle(Brush.radialGradient(listOf(edge.copy(alpha = 0.18f + 0.35f * energy), Color.Transparent), c, base * 1.45f), base * 1.45f, c)
        // Glass body
        drawPath(path, Brush.radialGradient(listOf(core, edge, edge.copy(alpha = 0.75f)), Offset(c.x - base * 0.2f, c.y - base * 0.25f), base * 1.25f))
        // Fluid blobs drifting inside
        val swirl = time * (0.6f + 1.4f * energy + 0.4f * think)
        for (k in 0 until 3) {
            val ang = swirl + k * 2.1f
            val rr = base * (0.25f + 0.12f * k)
            val bc = Offset(c.x + cos(ang) * rr * 0.7f, c.y + sin(ang * 1.3f) * rr * 0.6f)
            drawCircle(Brush.radialGradient(listOf(core.copy(alpha = 0.55f), Color.Transparent), bc, base * (0.55f + 0.2f * energy)), base * (0.55f + 0.2f * energy), bc)
        }
        // Rim light (Fresnel) and specular glints
        drawPath(path, Color.White.copy(alpha = 0.55f), style = Stroke(width = base * 0.045f))
        drawOval(
            Brush.radialGradient(listOf(Color.White.copy(alpha = 0.85f), Color.Transparent), Offset(c.x - base * 0.35f, c.y - base * 0.42f), base * 0.32f),
            topLeft = Offset(c.x - base * 0.62f, c.y - base * 0.66f), size = Size(base * 0.55f, base * 0.42f),
        )
        drawCircle(Color.White.copy(alpha = 0.35f), base * 0.07f, Offset(c.x + base * 0.42f, c.y + base * 0.5f))
    }
}

object GlassShader {
    /** AGSL. Outputs premultiplied colour; transparent outside the bubble apart from a soft glow. */
    const val SRC = """
uniform float2 size;
uniform float time;
uniform float speak;
uniform float listen;
uniform float4 colorA;
uniform float4 colorB;

float hash(float2 p) { return fract(sin(dot(p, float2(127.1, 311.7))) * 43758.5453); }
float noise(float2 p) {
    float2 i = floor(p);
    float2 f = fract(p);
    float2 u = f * f * (3.0 - 2.0 * f);
    return mix(mix(hash(i), hash(i + float2(1.0, 0.0)), u.x), mix(hash(i + float2(0.0, 1.0)), hash(i + float2(1.0, 1.0)), u.x), u.y);
}
float fbm(float2 p) {
    float v = 0.0;
    float a = 0.5;
    for (int i = 0; i < 4; i++) { v += a * noise(p); p = p * 2.03; a *= 0.5; }
    return v;
}

half4 main(float2 frag) {
    float2 uv = (frag - size * 0.5) / (min(size.x, size.y) * 0.5);
    float r = length(uv);
    float ang = atan(uv.y, uv.x);
    float energy = clamp(max(speak, listen * 0.7), 0.0, 1.0);
    float wob = 0.02 + 0.06 * energy;
    // Noise is sampled on a circle (cos, sin) so the outline has no seam where the angle wraps around.
    float2 ring = float2(cos(ang), sin(ang)) * 1.3 + float2(time * 0.35, -time * 0.25);
    float edgeR = 0.76 + wob * (sin(ang * 3.0 + time * 1.7) * 0.6 + sin(ang * 5.0 - time * 2.3) * 0.3 + (fbm(ring) - 0.5) * 1.2);
    float d = r - edgeR;
    float inside = 1.0 - smoothstep(-0.012, 0.012, d);
    // The glow fades to nothing before the edge of the view, so no square shows around the bubble.
    float glow = exp(-max(d, 0.0) * 9.0) * (0.22 + 0.45 * energy) * (1.0 - inside) * (1.0 - smoothstep(0.86, 0.99, r));

    float2 p = uv / edgeR;
    float rr = min(length(p), 1.0);
    float lens = sqrt(max(0.0, 1.0 - rr * rr));
    float2 q = p * (1.2 - 0.5 * lens);
    float2 drift = float2(sin(time * 3.0), cos(time * 2.6)) * 0.5 * energy;
    float flow = fbm(q * 2.2 + float2(time * 0.25, -time * 0.18) + drift);
    float swirl = fbm(q * 3.5 - float2(time * 0.4, time * 0.3) + flow * 1.5);
    float3 fluid = mix(colorB.rgb, colorA.rgb, smoothstep(0.25, 0.85, swirl + 0.25 * energy));
    float3 col = fluid * (0.55 + 0.45 * lens);
    float fres = pow(1.0 - lens, 3.0);
    col = mix(col, float3(1.0, 0.97, 0.95), fres * 0.65);
    float spec = exp(-pow(length(p - float2(-0.35, -0.42)) * 3.2, 2.0));
    float spec2 = exp(-pow(length(p - float2(0.42, 0.5)) * 6.0, 2.0)) * 0.35;
    col = col + float3(1.0, 1.0, 1.0) * (spec * 0.85 + spec2);
    col = col + float3(1.0, 0.9, 0.8) * pow(swirl, 6.0) * energy * 0.6;
    col = min(col, float3(1.0, 1.0, 1.0));
    float a = inside * (0.82 + 0.18 * fres);
    float3 outCol = col * a + colorB.rgb * glow;
    return half4(half3(outCol), half(a + glow));
}
"""

    /** A shader that fails to compile on some GPU driver must never crash the screen: fall back to Canvas. */
    fun compiles(): Boolean = Build.VERSION.SDK_INT >= 33 && runCatching { RuntimeShader(SRC) }.isSuccess
}

/** Turns word-by-word speech events into a smooth voice level: each word kicks the level up, then it decays. */
@Composable
fun rememberVoiceLevel(pulse: Long, speaking: Boolean): Float {
    val level = remember { Animatable(0f) }
    LaunchedEffect(pulse) {
        if (!speaking) return@LaunchedEffect
        level.animateTo(0.55f + (pulse % 5) * 0.09f, tween(90))
        level.animateTo(0.25f, tween(380, easing = LinearOutSlowInEasing))
    }
    LaunchedEffect(speaking) {
        if (!speaking) level.animateTo(0f, tween(400)) else level.animateTo(0.35f, tween(200))
    }
    return level.value
}

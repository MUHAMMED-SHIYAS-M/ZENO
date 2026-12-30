package com.zeno.assistant.core.designsystem

import android.graphics.SurfaceTexture
import android.opengl.EGL14
import android.opengl.EGLConfig
import android.opengl.EGLContext
import android.opengl.EGLDisplay
import android.opengl.EGLSurface
import android.opengl.GLES20
import android.view.TextureView
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import com.zeno.assistant.core.common.ZenoOrbState
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.nio.FloatBuffer
import kotlin.math.cos
import kotlin.math.exp
import kotlin.math.max
import kotlin.math.sin

/**
 * Renders the EXACT Stitch Holographic Glass-Plasma AI Orb GLSL shader natively
 * using Android OpenGL ES 2.0 on a transparent TextureView:
 * - Pixel-faithful FBM swirling plasma ring, 3D glass rim bevels, speculars & listening ripples
 * - Zero WebView process / zero translucent blank-window bug on Samsung One UI
 * - Scrolls & clips seamlessly inside Compose LazyColumn AND floats over translucent overlays
 * - Falls back cleanly to ZenoNeuralOrb if EGL initialization ever fails
 */
@Composable
fun ZenoPlasmaOrb(
    state: ZenoOrbState,
    audioLevel: Float,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    size: Dp = 256.dp
) {
    var rendererRef by remember { mutableStateOf<PlasmaOrbGlThread?>(null) }
    var glFailed by remember { mutableStateOf(false) }

    LaunchedEffect(state, rendererRef) {
        rendererRef?.setOrbState(state)
    }
    LaunchedEffect(audioLevel, rendererRef) {
        rendererRef?.setAudioLevel(audioLevel)
    }

    Box(
        modifier = modifier.size(size),
        contentAlignment = Alignment.Center
    ) {
        if (glFailed) {
            ZenoNeuralOrb(state = state, audioLevel = audioLevel, onClick = onClick, size = size)
        } else {
            AndroidView(
                modifier = Modifier.fillMaxSize(),
                factory = { ctx ->
                    TextureView(ctx).apply {
                        isOpaque = false
                        surfaceTextureListener = object : TextureView.SurfaceTextureListener {
                            override fun onSurfaceTextureAvailable(surface: SurfaceTexture, width: Int, height: Int) {
                                val thread = PlasmaOrbGlThread(
                                    surfaceTexture = surface,
                                    width = width,
                                    height = height,
                                    onError = { glFailed = true }
                                ).apply {
                                    setOrbState(state)
                                    setAudioLevel(audioLevel)
                                    start()
                                }
                                rendererRef = thread
                            }

                            override fun onSurfaceTextureSizeChanged(surface: SurfaceTexture, width: Int, height: Int) {
                                rendererRef?.resize(width, height)
                            }

                            override fun onSurfaceTextureDestroyed(surface: SurfaceTexture): Boolean {
                                rendererRef?.requestStop()
                                rendererRef = null
                                return true
                            }

                            override fun onSurfaceTextureUpdated(surface: SurfaceTexture) = Unit
                        }
                    }
                }
            )
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .clickable(
                        interactionSource = remember { MutableInteractionSource() },
                        indication = null,
                        onClick = onClick
                    )
            )
        }
    }
}

private class PlasmaOrbGlThread(
    private val surfaceTexture: SurfaceTexture,
    @Volatile private var width: Int,
    @Volatile private var height: Int,
    private val onError: () -> Unit
) : Thread("ZenoPlasmaOrbGL") {

    @Volatile private var running = true
    @Volatile private var currentState: ZenoOrbState = ZenoOrbState.IDLE
    @Volatile private var rawAmp: Float = 0f

    private var eglDisplay: EGLDisplay = EGL14.EGL_NO_DISPLAY
    private var eglContext: EGLContext = EGL14.EGL_NO_CONTEXT
    private var eglSurface: EGLSurface = EGL14.EGL_NO_SURFACE

    fun setOrbState(state: ZenoOrbState) {
        currentState = state
    }

    fun setAudioLevel(level: Float) {
        rawAmp = level.coerceIn(0f, 1f)
    }

    fun resize(w: Int, h: Int) {
        width = w.coerceAtLeast(1)
        height = h.coerceAtLeast(1)
    }

    fun requestStop() {
        running = false
        interrupt()
    }

    override fun run() {
        if (!initEgl()) {
            onError()
            return
        }

        val program = createProgram(ORB_VS, ORB_FS)
        if (program == 0) {
            releaseEgl()
            onError()
            return
        }

        val quadVerts = floatArrayOf(-1f, -1f, 1f, -1f, -1f, 1f, 1f, 1f)
        val quadBuffer: FloatBuffer = ByteBuffer.allocateDirect(quadVerts.size * 4)
            .order(ByteOrder.nativeOrder())
            .asFloatBuffer()
            .put(quadVerts)
        quadBuffer.position(0)

        val aPosLoc = GLES20.glGetAttribLocation(program, "a_pos")
        val uResLoc = GLES20.glGetUniformLocation(program, "u_res")
        val uTimeLoc = GLES20.glGetUniformLocation(program, "u_time")
        val uIdleLoc = GLES20.glGetUniformLocation(program, "u_idle")
        val uListenLoc = GLES20.glGetUniformLocation(program, "u_listening")
        val uThinkLoc = GLES20.glGetUniformLocation(program, "u_thinking")
        val uSpeakLoc = GLES20.glGetUniformLocation(program, "u_speaking")
        val uAmpLoc = GLES20.glGetUniformLocation(program, "u_amp")

        var wIdle = 1f
        var wListen = 0f
        var wThink = 0f
        var wSpeak = 0f
        var smoothAmp = 0f
        var speakTimer = 0f
        val startNs = System.nanoTime()
        var lastNs = startNs

        try {
            while (running) {
                val nowNs = System.nanoTime()
                val dt = ((nowNs - lastNs) / 1_000_000_000f).coerceIn(0.001f, 0.05f)
                lastNs = nowNs
                val t = (nowNs - startNs) / 1_000_000_000f

                val st = currentState
                val lerpRate = (1f - exp(-dt * 4.5f))
                val tIdle = if (st == ZenoOrbState.IDLE || st == ZenoOrbState.OFFLINE || st == ZenoOrbState.ERROR) 1f else 0f
                val tListen = if (st == ZenoOrbState.LISTENING) 1f else 0f
                val tThink = if (st == ZenoOrbState.THINKING || st == ZenoOrbState.EXECUTING) 1f else 0f
                val tSpeak = if (st == ZenoOrbState.SPEAKING) 1f else 0f

                wIdle += (tIdle - wIdle) * lerpRate
                wListen += (tListen - wListen) * lerpRate
                wThink += (tThink - wThink) * lerpRate
                wSpeak += (tSpeak - wSpeak) * lerpRate

                var targetAmp = rawAmp
                if (st == ZenoOrbState.SPEAKING && targetAmp < 0.08f) {
                    speakTimer += dt
                    val syl = max(0f, sin(speakTimer * 8.2f)) * 0.45f +
                        max(0f, sin(speakTimer * 13.7f + 1.1f)) * 0.30f +
                        max(0f, cos(speakTimer * 4.3f)) * 0.25f
                    targetAmp = (syl * (0.55f + 0.45f * sin(speakTimer * 1.9f))).coerceIn(0f, 1f)
                }
                val ampRate = 1f - exp(-dt * if (targetAmp > smoothAmp) 18f else 7.5f)
                smoothAmp += (targetAmp - smoothAmp) * ampRate

                GLES20.glViewport(0, 0, width, height)
                GLES20.glClearColor(0f, 0f, 0f, 0f)
                GLES20.glClear(GLES20.GL_COLOR_BUFFER_BIT)
                GLES20.glDisable(GLES20.GL_BLEND)

                GLES20.glUseProgram(program)
                GLES20.glEnableVertexAttribArray(aPosLoc)
                GLES20.glVertexAttribPointer(aPosLoc, 2, GLES20.GL_FLOAT, false, 0, quadBuffer)

                GLES20.glUniform2f(uResLoc, width.toFloat(), height.toFloat())
                GLES20.glUniform1f(uTimeLoc, t)
                GLES20.glUniform1f(uIdleLoc, wIdle)
                GLES20.glUniform1f(uListenLoc, wListen)
                GLES20.glUniform1f(uThinkLoc, wThink)
                GLES20.glUniform1f(uSpeakLoc, wSpeak)
                GLES20.glUniform1f(uAmpLoc, smoothAmp)

                GLES20.glDrawArrays(GLES20.GL_TRIANGLE_STRIP, 0, 4)
                EGL14.eglSwapBuffers(eglDisplay, eglSurface)

                // ~60 FPS cap to stay cool on Samsung battery
                sleep(14)
            }
        } catch (_: InterruptedException) {
            // Normal exit
        } finally {
            GLES20.glDeleteProgram(program)
            releaseEgl()
        }
    }

    private fun initEgl(): Boolean {
        return runCatching {
            eglDisplay = EGL14.eglGetDisplay(EGL14.EGL_DEFAULT_DISPLAY)
            if (eglDisplay == EGL14.EGL_NO_DISPLAY) return false
            val version = IntArray(2)
            if (!EGL14.eglInitialize(eglDisplay, version, 0, version, 1)) return false

            val configAttribs = intArrayOf(
                EGL14.EGL_RENDERABLE_TYPE, EGL14.EGL_OPENGL_ES2_BIT,
                EGL14.EGL_RED_SIZE, 8,
                EGL14.EGL_GREEN_SIZE, 8,
                EGL14.EGL_BLUE_SIZE, 8,
                EGL14.EGL_ALPHA_SIZE, 8,
                EGL14.EGL_NONE
            )
            val configs = arrayOfNulls<EGLConfig>(1)
            val numConfigs = IntArray(1)
            EGL14.eglChooseConfig(eglDisplay, configAttribs, 0, configs, 0, 1, numConfigs, 0)
            val config = configs[0] ?: return false

            val ctxAttribs = intArrayOf(EGL14.EGL_CONTEXT_CLIENT_VERSION, 2, EGL14.EGL_NONE)
            eglContext = EGL14.eglCreateContext(eglDisplay, config, EGL14.EGL_NO_CONTEXT, ctxAttribs, 0)
            if (eglContext == EGL14.EGL_NO_CONTEXT) return false

            val surfAttribs = intArrayOf(EGL14.EGL_NONE)
            eglSurface = EGL14.eglCreateWindowSurface(eglDisplay, config, surfaceTexture, surfAttribs, 0)
            if (eglSurface == EGL14.EGL_NO_SURFACE) return false

            EGL14.eglMakeCurrent(eglDisplay, eglSurface, eglSurface, eglContext)
        }.getOrDefault(false)
    }

    private fun releaseEgl() {
        runCatching {
            if (eglDisplay != EGL14.EGL_NO_DISPLAY) {
                EGL14.eglMakeCurrent(eglDisplay, EGL14.EGL_NO_SURFACE, EGL14.EGL_NO_SURFACE, EGL14.EGL_NO_CONTEXT)
                if (eglSurface != EGL14.EGL_NO_SURFACE) EGL14.eglDestroySurface(eglDisplay, eglSurface)
                if (eglContext != EGL14.EGL_NO_CONTEXT) EGL14.eglDestroyContext(eglDisplay, eglContext)
                EGL14.eglTerminate(eglDisplay)
            }
        }
        eglDisplay = EGL14.EGL_NO_DISPLAY
        eglContext = EGL14.EGL_NO_CONTEXT
        eglSurface = EGL14.EGL_NO_SURFACE
    }

    private fun compileShader(type: Int, src: String): Int {
        val shader = GLES20.glCreateShader(type)
        GLES20.glShaderSource(shader, src)
        GLES20.glCompileShader(shader)
        val compiled = IntArray(1)
        GLES20.glGetShaderiv(shader, GLES20.GL_COMPILE_STATUS, compiled, 0)
        if (compiled[0] == 0) {
            GLES20.glDeleteShader(shader)
            return 0
        }
        return shader
    }

    private fun createProgram(vsSrc: String, fsSrc: String): Int {
        val vs = compileShader(GLES20.GL_VERTEX_SHADER, vsSrc)
        val fs = compileShader(GLES20.GL_FRAGMENT_SHADER, fsSrc)
        if (vs == 0 || fs == 0) return 0
        val prog = GLES20.glCreateProgram()
        GLES20.glAttachShader(prog, vs)
        GLES20.glAttachShader(prog, fs)
        GLES20.glLinkProgram(prog)
        val linked = IntArray(1)
        GLES20.glGetProgramiv(prog, GLES20.GL_LINK_STATUS, linked, 0)
        GLES20.glDeleteShader(vs)
        GLES20.glDeleteShader(fs)
        if (linked[0] == 0) {
            GLES20.glDeleteProgram(prog)
            return 0
        }
        return prog
    }

    companion object {
        private const val ORB_VS = """
            attribute vec2 a_pos;
            varying vec2 v_uv;
            void main() {
                v_uv = a_pos * 0.5 + 0.5;
                gl_Position = vec4(a_pos, 0.0, 1.0);
            }
        """

        // Exact Stitch Holographic Glass-Plasma AI Orb shader (with clean alpha transparency outside sphere)
        private const val ORB_FS = """
            precision highp float;
            varying vec2 v_uv;

            uniform vec2 u_res;
            uniform float u_time;
            uniform float u_idle;
            uniform float u_listening;
            uniform float u_thinking;
            uniform float u_speaking;
            uniform float u_amp;

            mat2 rot2(float a) {
                float s = sin(a);
                float c = cos(a);
                return mat2(c, -s, s, c);
            }

            float hash2(vec2 p) {
                p = fract(p * vec2(123.34, 456.21));
                p += dot(p, p + 45.32);
                return fract(p.x * p.y);
            }

            float noise2(vec2 p) {
                vec2 i = floor(p);
                vec2 f = fract(p);
                f = f * f * (3.0 - 2.0 * f);
                float a = hash2(i);
                float b = hash2(i + vec2(1.0, 0.0));
                float c = hash2(i + vec2(0.0, 1.0));
                float d = hash2(i + vec2(1.0, 1.0));
                return mix(mix(a, b, f.x), mix(c, d, f.x), f.y);
            }

            float fbm2(vec2 p) {
                float v = 0.0;
                float a = 0.5;
                mat2 m = mat2(0.8, -0.6, 0.6, 0.8);
                for (int i = 0; i < 5; i++) {
                    v += a * noise2(p);
                    p = m * p * 2.05 + vec2(13.1, 7.7);
                    a *= 0.5;
                }
                return v;
            }

            void main() {
                vec2 aspect = vec2(u_res.x / max(1.0, u_res.y), 1.0);
                vec2 p = (v_uv - 0.5) * aspect * 2.0;
                float minDim = min(aspect.x, aspect.y);
                p /= minDim;

                float floatY = sin(u_time * 0.85) * 0.012;
                p.y -= floatY;

                float breath = sin(u_time * 1.15) * 0.014 * u_idle;
                float listenPulse = sin(u_time * 2.4) * 0.012 * u_listening;
                float speakScale = u_amp * 0.075 * u_speaking;
                p /= (1.0 + breath + listenPulse + speakScale);

                float dist = length(p);
                float angle = atan(p.y, p.x);

                vec3 bgCol    = vec3(0.0196, 0.0196, 0.0353); // #050509
                vec3 cBlue    = vec3(0.0000, 0.4196, 1.0000); // #006BFF
                vec3 cCyan    = vec3(0.0000, 0.7843, 1.0000); // #00C8FF
                vec3 cViolet  = vec3(0.4392, 0.1569, 1.0000); // #7028FF
                vec3 cPurple  = vec3(0.6902, 0.1490, 1.0000); // #B026FF
                vec3 cMagenta = vec3(1.0000, 0.2941, 0.7961); // #FF4BCB

                vec3 col = vec3(0.0);
                float glowBoost = 1.0 + u_listening * 0.35 + u_thinking * 0.25 + u_speaking * (0.25 + u_amp * 0.85);
                float swirlSpeed = 0.35 + u_thinking * 1.65 + u_speaking * (0.4 + u_amp * 0.85);
                float sphereR = 0.70;

                // Soft volumetric outer atmosphere
                float outerHalo = exp(-max(0.0, dist - sphereR) * 7.2) * smoothstep(sphereR - 0.02, sphereR + 0.05, dist);
                col += mix(cBlue, cViolet, 0.42) * outerHalo * 0.28 * glowBoost;

                // Listening state concentric ripples
                float rippleAlpha = 0.0;
                if (u_listening > 0.005) {
                    for (int i = 0; i < 3; i++) {
                        float phase = fract(u_time * 0.42 + float(i) * 0.3333);
                        float rippleR = sphereR + phase * 0.27;
                        float ring = exp(-pow((dist - rippleR) / (0.012 + phase * 0.015), 2.0));
                        float fade = (1.0 - phase) * (1.0 - phase);
                        float c = ring * fade * 0.55 * u_listening;
                        col += mix(cBlue, cCyan, 0.75) * c;
                        rippleAlpha += c;
                    }
                }

                if (dist < sphereR) {
                    float z = sqrt(max(0.0, sphereR * sphereR - dist * dist));
                    vec3 N = normalize(vec3(p.x, p.y, z));
                    vec3 V = vec3(0.0, 0.0, 1.0);

                    vec2 q = rot2(u_time * swirlSpeed * 0.22) * p;
                    float qAng = atan(q.y, q.x);

                    vec2 warp = vec2(
                        fbm2(q * 4.8 + vec2(u_time * 0.32, -u_time * 0.24)),
                        fbm2(q * 4.8 + vec2(-u_time * 0.28, u_time * 0.35) + vec2(5.2, 1.3))
                    );
                    float n1 = fbm2(q * 6.4 + warp * 1.9 + vec2(cos(qAng) * 0.4, sin(qAng) * 0.4));
                    float n2 = fbm2(q * 13.0 - warp * 1.6 + vec2(u_time * 0.45));
                    float n3 = fbm2(q * 21.0 + warp * 1.1 - vec2(u_time * 0.6));

                    float ringCenter = 0.40 + (n1 - 0.5) * 0.085 + sin(qAng * 3.0 + u_time * 0.9) * 0.015;
                    float ringDist = abs(dist - ringCenter);

                    float ridge = pow(clamp(1.0 - abs(n2 - 0.5) * 3.8, 0.0, 1.0), 2.4);
                    float fineArc = pow(clamp(1.0 - abs(n3 - 0.5) * 4.2, 0.0, 1.0), 3.0);
                    float plasmaBand = exp(-ringDist * (22.0 - n1 * 7.5));
                    float outerWisp = exp(-ringDist * 11.5) * n1 * 0.42;

                    float centerHollow = smoothstep(0.21, 0.35, dist);
                    float shellFade = smoothstep(sphereR - 0.05, sphereR - 0.20, dist);
                    float plasmaIntensity = (plasmaBand * (0.42 + ridge * 0.85 + fineArc * 0.55) + outerWisp) * centerHollow * shellFade;

                    float topRight = smoothstep(-0.2, 0.85, sin(angle + 0.45));
                    float botLeft  = smoothstep(-0.15, 0.9, -sin(angle + 0.55));
                    float leftSide = smoothstep(0.0, 0.9, -cos(angle));

                    vec3 ringCol = mix(cBlue, cCyan, smoothstep(0.32, 0.88, n2) * (0.35 + 0.65 * topRight));
                    ringCol = mix(ringCol, cViolet, leftSide * 0.78);
                    ringCol = mix(ringCol, cPurple, smoothstep(0.1, 0.9, botLeft) * 0.72);
                    ringCol = mix(ringCol, cMagenta, pow(botLeft, 1.8) * (0.45 + 0.55 * n1));

                    float hotCrest = pow(clamp(plasmaIntensity, 0.0, 1.3), 3.2);
                    vec3 crestTint = mix(cCyan, vec3(0.92, 0.98, 1.0), 0.55);
                    col += ringCol * plasmaIntensity * 1.25 * glowBoost + crestTint * hotCrest * 0.65 * glowBoost;

                    float ndotv = clamp(dot(N, V), 0.0, 1.0);
                    float fresnel3D = pow(1.0 - ndotv, 3.6);
                    float fresnelEdge = pow(1.0 - ndotv, 7.5);

                    vec3 H1 = normalize(normalize(vec3(-0.56, 0.60, 0.57)) + V);
                    float specSoft = pow(max(0.0, dot(N, H1)), 18.0) * 0.14;
                    float specSharp = pow(max(0.0, dot(N, H1)), 90.0) * 0.24;
                    float domeArc = smoothstep(0.58, 0.92, dot(N, normalize(vec3(-0.68, 0.68, 0.26)))) * smoothstep(0.55, 0.96, dist / sphereR);

                    vec3 H2 = normalize(normalize(vec3(0.55, -0.58, 0.60)) + V);
                    float specBounce = pow(max(0.0, dot(N, H2)), 24.0) * 0.07;

                    float rimOuter = exp(-pow((dist - (sphereR - 0.005)) / 0.006, 2.0));
                    float rimInner = exp(-pow((dist - (sphereR - 0.026)) / 0.010, 2.0));
                    float rimBevel = exp(-pow((dist - (sphereR - 0.056)) / 0.026, 2.0));

                    float hlTopLeft = pow(max(0.0, cos(angle - 2.45)), 3.6);
                    float hlTop     = pow(max(0.0, cos(angle - 1.57)), 6.5);
                    float hlRight   = pow(max(0.0, cos(angle + 0.15)), 3.0);
                    float hlBottom  = pow(max(0.0, cos(angle + 1.57)), 14.0);

                    vec3 glassRimCol =
                        mix(cCyan, vec3(0.88, 0.97, 1.0), 0.45) * (rimOuter * (0.14 + hlTopLeft * 1.35) + rimInner * hlTopLeft * 1.40) +
                        mix(cViolet, cPurple, 0.5) * (rimOuter + rimInner * 0.7) * hlTop * 0.78 +
                        cBlue * (rimOuter * 0.30 + rimBevel * 0.65 + fresnel3D * 0.32) * hlRight +
                        mix(cMagenta, vec3(1.0, 0.85, 0.95), 0.55) * (rimOuter * 1.40 + rimInner * 0.55) * hlBottom;

                    vec3 domeReflection =
                        mix(cCyan, vec3(0.92, 0.98, 1.0), 0.5) * (specSoft + specSharp + domeArc * 0.22) +
                        mix(cPurple, cMagenta, 0.5) * specBounce;

                    col += glassRimCol * (0.95 + u_listening * 0.35 + u_speaking * u_amp * 0.4);
                    col += domeReflection;
                    col += mix(cBlue, cViolet, 0.35) * fresnel3D * 0.18;
                    col += cCyan * fresnelEdge * 0.24;
                    col = bgCol + col;
                }

                float sphereMask = smoothstep(sphereR + 0.008, sphereR - 0.004, dist);
                float alpha = clamp(sphereMask * 0.96 + outerHalo * 0.58 + rippleAlpha, 0.0, 1.0);

                col = col / (1.0 + col * 0.22);
                col = pow(col, vec3(0.98));
                col = clamp(col, 0.0, 1.0);
                // Safe premultiplied alpha for Android TextureView across Adreno/Mali GPUs
                gl_FragColor = vec4(min(col, vec3(alpha)), alpha);
            }
        """
    }
}

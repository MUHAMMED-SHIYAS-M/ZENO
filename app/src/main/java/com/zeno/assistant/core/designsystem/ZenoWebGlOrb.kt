package com.zeno.assistant.core.designsystem

import android.annotation.SuppressLint
import android.graphics.Color
import android.view.View
import android.webkit.WebSettings
import android.webkit.WebView
import android.webkit.WebViewClient
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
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

/**
 * Hosts the offline WebGL 3D neural glowing AI globe (assets/zeno_orb.html)
 * with transparent background and live voice/state synchronization.
 */
@SuppressLint("SetJavaScriptEnabled")
@Composable
fun ZenoWebGlOrb(
    state: ZenoOrbState,
    audioLevel: Float,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    size: Dp = 240.dp
) {
    val jsState = when (state) {
        ZenoOrbState.LISTENING -> "listening"
        ZenoOrbState.THINKING, ZenoOrbState.EXECUTING -> "thinking"
        ZenoOrbState.SPEAKING -> "speaking"
        else -> "idle"
    }

    var webViewRef by remember { mutableStateOf<WebView?>(null) }
    var pageLoaded by remember { mutableStateOf(false) }

    LaunchedEffect(jsState, pageLoaded) {
        if (pageLoaded) {
            webViewRef?.evaluateJavascript("window.ZENO && window.ZENO.setState('$jsState');", null)
        }
    }

    LaunchedEffect(audioLevel, pageLoaded) {
        if (pageLoaded) {
            val amp = audioLevel.coerceIn(0f, 1f)
            webViewRef?.evaluateJavascript("window.ZENO && window.ZENO.setAmplitude($amp);", null)
        }
    }

    DisposableEffect(Unit) {
        onDispose {
            webViewRef?.apply {
                stopLoading()
                destroy()
            }
            webViewRef = null
        }
    }

    Box(
        modifier = modifier.size(size),
        contentAlignment = Alignment.Center
    ) {
        AndroidView(
            modifier = Modifier.fillMaxSize(),
            factory = { ctx ->
                WebView(ctx).apply {
                    setBackgroundColor(Color.TRANSPARENT)
                    setLayerType(View.LAYER_TYPE_HARDWARE, null)
                    isVerticalScrollBarEnabled = false
                    isHorizontalScrollBarEnabled = false
                    overScrollMode = View.OVER_SCROLL_NEVER
                    settings.apply {
                        javaScriptEnabled = true
                        allowFileAccess = true
                        allowContentAccess = false
                        cacheMode = WebSettings.LOAD_NO_CACHE
                        domStorageEnabled = false
                        blockNetworkLoads = true
                    }
                    webViewClient = object : WebViewClient() {
                        override fun onPageFinished(view: WebView?, url: String?) {
                            pageLoaded = true
                            view?.evaluateJavascript(
                                "window.ZENO && window.ZENO.setState('$jsState');",
                                null
                            )
                        }
                    }
                    loadUrl("file:///android_asset/zeno_orb.html")
                    webViewRef = this
                }
            }
        )

        // Transparent tap layer so Compose handles clicks and LazyColumn scrolling cleanly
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

package com.example.ui.components

import android.content.Context
import android.view.MotionEvent
import android.view.ViewConfiguration
import android.view.ViewGroup
import android.widget.FrameLayout
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import org.mozilla.geckoview.GeckoSession
import org.mozilla.geckoview.GeckoView
import kotlin.math.abs
import kotlin.math.roundToInt

@Composable
fun GeckoWebViewContainer(
    session: GeckoSession?,
    isAtTop: Boolean,
    isLoading: Boolean,
    onRefresh: () -> Unit,
    modifier: Modifier = Modifier
) {
    if (session == null || !session.isOpen) return

    var pullFraction by remember { mutableFloatStateOf(0f) }
    val triggerPx = with(LocalDensity.current) { 92.dp.toPx() }

    Box(modifier = modifier.fillMaxSize()) {
        AndroidView(
            modifier = Modifier.fillMaxSize(),
            factory = { context ->
                val wrapper = PullRefreshGeckoWrapper(
                    context = context,
                    triggerDistancePx = triggerPx,
                    onPullFractionChanged = { pullFraction = it },
                    onRefreshTriggered = onRefresh
                )
                val geckoView = GeckoView(context).apply {
                    layoutParams = FrameLayout.LayoutParams(
                        ViewGroup.LayoutParams.MATCH_PARENT,
                        ViewGroup.LayoutParams.MATCH_PARENT
                    )
                    runCatching {
                        if (session.isOpen) {
                            setSession(session)
                        }
                    }
                }
                wrapper.geckoView = geckoView
                wrapper.addView(geckoView)
                wrapper.canPull = isAtTop && !isLoading
                wrapper
            },
            update = { wrapper ->
                wrapper.canPull = isAtTop && !isLoading
                wrapper.onRefreshTriggered = onRefresh
                val geckoView = wrapper.geckoView
                if (geckoView.session !== session) {
                    runCatching {
                        if (geckoView.session != null) {
                            geckoView.releaseSession()
                        }
                        if (session.isOpen) {
                            geckoView.setSession(session)
                        }
                    }
                }
            },
            onRelease = { wrapper ->
                runCatching {
                    if (wrapper.geckoView.session != null) {
                        wrapper.geckoView.releaseSession()
                    }
                }
            }
        )

        AnimatedVisibility(
            visible = pullFraction > 0.08f,
            enter = fadeIn(),
            exit = fadeOut(),
            modifier = Modifier
                .align(Alignment.TopCenter)
                .padding(top = 8.dp)
        ) {
            val offsetY = ((pullFraction.coerceIn(0f, 1.15f)) * 44f).roundToInt()
            Surface(
                shape = CircleShape,
                tonalElevation = 6.dp,
                shadowElevation = 4.dp,
                color = if (pullFraction >= 1f) {
                    MaterialTheme.colorScheme.primaryContainer
                } else {
                    MaterialTheme.colorScheme.surface
                },
                modifier = Modifier
                    .offset { IntOffset(0, offsetY) }
                    .size(40.dp)
            ) {
                Box(contentAlignment = Alignment.Center) {
                    Icon(
                        imageVector = Icons.Rounded.Refresh,
                        contentDescription = "Pull to refresh",
                        tint = if (pullFraction >= 1f) {
                            MaterialTheme.colorScheme.primary
                        } else {
                            MaterialTheme.colorScheme.onSurfaceVariant
                        },
                        modifier = Modifier
                            .size(22.dp)
                            .rotate(pullFraction * 300f)
                    )
                }
            }
        }
    }
}

private class PullRefreshGeckoWrapper(
    context: Context,
    private val triggerDistancePx: Float,
    private val onPullFractionChanged: (Float) -> Unit,
    var onRefreshTriggered: () -> Unit
) : FrameLayout(context) {

    lateinit var geckoView: GeckoView
    var canPull: Boolean = true

    private val touchSlop = ViewConfiguration.get(context).scaledTouchSlop.toFloat()
    private var downX = 0f
    private var downY = 0f
    private var isPulling = false
    private var lastFraction = 0f

    override fun dispatchTouchEvent(ev: MotionEvent): Boolean {
        when (ev.actionMasked) {
            MotionEvent.ACTION_DOWN -> {
                downX = ev.x
                downY = ev.y
                isPulling = false
                lastFraction = 0f
                onPullFractionChanged(0f)
            }
            MotionEvent.ACTION_MOVE -> {
                if (ev.pointerCount > 1) {
                    if (isPulling) {
                        resetPull()
                    }
                    return super.dispatchTouchEvent(ev)
                }
                val dx = ev.x - downX
                val dy = ev.y - downY
                if (!isPulling && canPull && dy > touchSlop * 1.5f && abs(dy) > abs(dx) * 1.4f) {
                    isPulling = true
                    val cancelEvent = MotionEvent.obtain(ev).apply {
                        action = MotionEvent.ACTION_CANCEL
                    }
                    geckoView.dispatchTouchEvent(cancelEvent)
                    cancelEvent.recycle()
                }
                if (isPulling) {
                    val pullPx = (dy - touchSlop).coerceAtLeast(0f)
                    lastFraction = (pullPx / triggerDistancePx).coerceIn(0f, 1.25f)
                    onPullFractionChanged(lastFraction)
                    if (dy <= 0f) {
                        resetPull()
                    }
                    return true
                }
            }
            MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> {
                if (isPulling) {
                    val shouldRefresh = ev.actionMasked == MotionEvent.ACTION_UP && lastFraction >= 1f
                    resetPull()
                    if (shouldRefresh) {
                        onRefreshTriggered()
                    }
                    return true
                }
            }
        }
        return super.dispatchTouchEvent(ev)
    }

    private fun resetPull() {
        isPulling = false
        lastFraction = 0f
        onPullFractionChanged(0f)
    }
}

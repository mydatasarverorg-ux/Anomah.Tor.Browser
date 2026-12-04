package com.example.ui.components

import android.view.ViewGroup
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.viewinterop.AndroidView
import org.mozilla.geckoview.GeckoSession
import org.mozilla.geckoview.GeckoView

@Composable
fun GeckoWebViewContainer(
    session: GeckoSession?,
    modifier: Modifier = Modifier
) {
    if (session == null || !session.isOpen) return
    AndroidView(
        modifier = modifier.fillMaxSize(),
        factory = { context ->
            GeckoView(context).apply {
                layoutParams = ViewGroup.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT,
                    ViewGroup.LayoutParams.MATCH_PARENT
                )
                runCatching {
                    if (session.isOpen) {
                        setSession(session)
                    }
                }
            }
        },
        update = { view ->
            if (view.session !== session) {
                runCatching {
                    if (view.session != null) {
                        view.releaseSession()
                    }
                    if (session.isOpen) {
                        view.setSession(session)
                    }
                }
            }
        },
        onRelease = { view ->
            runCatching {
                if (view.session != null) {
                    view.releaseSession()
                }
            }
        }
    )
}

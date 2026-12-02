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
    if (session == null) return
    AndroidView(
        modifier = modifier.fillMaxSize(),
        factory = { context ->
            GeckoView(context).apply {
                layoutParams = ViewGroup.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT,
                    ViewGroup.LayoutParams.MATCH_PARENT
                )
                setSession(session)
            }
        },
        update = { view ->
            if (view.session !== session) {
                view.setSession(session)
            }
        }
    )
}

package org.johnbrenof.dowtube.playback

import android.content.Context
import android.content.Intent
import android.webkit.WebView
import androidx.core.content.ContextCompat

object PlaybackController {

    private var webView: WebView? = null

    fun attach(view: WebView) {
        webView = view
    }

    fun detach(view: WebView) {
        if (webView === view) webView = null
    }

    fun onPlayingChanged(context: Context, playing: Boolean, title: String) {
        val app = context.applicationContext
        if (playing) {
            val intent = Intent(app, PlaybackService::class.java)
                .setAction(PlaybackService.ACTION_START)
                .putExtra(PlaybackService.EXTRA_TITLE, title)
            ContextCompat.startForegroundService(app, intent)
        } else {
            stop(context)
        }
    }

    fun stop(context: Context) {
        val app = context.applicationContext
        app.stopService(Intent(app, PlaybackService::class.java))
    }

    fun pause() {
        val view = webView ?: return
        view.post {
            view.evaluateJavascript(
                "(function(){var v=document.querySelector('video'); if(v) v.pause();})()",
                null,
            )
        }
    }

    fun resume() {
        val view = webView ?: return
        view.post {
            view.evaluateJavascript(
                "(function(){var v=document.querySelector('video'); if(v) v.play().catch(function(){});})()",
                null,
            )
        }
    }
}

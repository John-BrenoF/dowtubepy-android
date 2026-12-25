package org.johnbrenof.dowtube

import android.webkit.WebView
import com.chaquo.python.android.PyApplication

class DowTubeApplication : PyApplication() {
    override fun onCreate() {
        super.onCreate()
        if (BuildConfig.DEBUG) {
            WebView.setWebContentsDebuggingEnabled(true)
        }
    }
}

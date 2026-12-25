package org.johnbrenof.dowtube.ui

import android.app.Activity
import android.content.Context
import android.content.ContextWrapper
import android.content.pm.ActivityInfo
import android.view.View
import android.view.ViewGroup
import android.webkit.CookieManager
import android.webkit.JavascriptInterface
import android.webkit.WebChromeClient
import android.webkit.WebResourceRequest
import android.webkit.WebResourceResponse
import android.webkit.WebSettings
import android.webkit.WebView
import android.webkit.WebViewClient
import android.widget.FrameLayout
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Language
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Text
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.WindowInsetsControllerCompat
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.viewmodel.compose.viewModel
import org.johnbrenof.dowtube.R
import org.johnbrenof.dowtube.download.DownloadViewModel
import org.johnbrenof.dowtube.playback.PlaybackController
import org.johnbrenof.dowtube.settings.AppSettings
import org.johnbrenof.dowtube.ui.components.AppDivider
import org.johnbrenof.dowtube.ui.theme.Black
import org.johnbrenof.dowtube.ui.theme.Rose
import org.johnbrenof.dowtube.ui.theme.RoseDeep
import org.johnbrenof.dowtube.ui.theme.TextMutedDark
import org.johnbrenof.dowtube.ui.theme.TextMutedLight
import org.johnbrenof.dowtube.ui.theme.White
import org.json.JSONObject

private const val YOUTUBE_URL = "https://m.youtube.com"

private val AD_HOSTS = listOf(
    "doubleclick.net",
    "googlesyndication.com",
    "googleadservices.com",
    "adservice.google.com",
    "google-analytics.com",
    "googletagmanager.com",
    "admob.com",
    "2mdn.net",
    "ads.google.com",
    "ad.google.com",
)

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun YoutubeWebScreen(
    viewModel: DownloadViewModel = viewModel(),
    onDownloadStarted: () -> Unit = {},
    initialUrl: String? = null,
    onUrlChanged: (String) -> Unit = {},
    onFullscreenChange: (Boolean) -> Unit = {},
) {
    val preview by viewModel.preview.collectAsState()
    val selectedItems by viewModel.selectedItems.collectAsState()
    val maxQuality by AppSettings.maxQualityVideo.collectAsState()
    val theme by AppSettings.theme.collectAsState()
    val dark = when (theme) {
        "light" -> false
        "dark" -> true
        else -> isSystemInDarkTheme()
    }
    val downloadLabel = stringResource(R.string.download)

    val context = LocalContext.current
    val activity = remember(context) { context.findActivity() }
    val lifecycleOwner = LocalLifecycleOwner.current

    val webView = remember { mutableStateOf<WebView?>(null) }
    val canGoBack = remember { mutableStateOf(false) }
    val fullscreenView = remember { mutableStateOf<View?>(null) }
    val fullscreenCallback = remember { mutableStateOf<WebChromeClient.CustomViewCallback?>(null) }
    val previousOrientation =
        remember { mutableStateOf(ActivityInfo.SCREEN_ORIENTATION_UNSPECIFIED) }
    val isFullscreen = fullscreenView.value != null
    var sheetUrl by remember { mutableStateOf<String?>(null) }

    fun requestDownload(url: String) {
        sheetUrl = url
        viewModel.onUrlChange(url)
    }

    fun leaveFullscreen(notifyPage: Boolean) {
        val view = fullscreenView.value ?: return
        val callback = fullscreenCallback.value
        (view.parent as? ViewGroup)?.removeView(view)
        fullscreenView.value = null
        fullscreenCallback.value = null
        if (notifyPage) callback?.onCustomViewHidden()
    }

    BackHandler(enabled = !isFullscreen && canGoBack.value) {
        webView.value?.goBack()
    }

    BackHandler(enabled = isFullscreen) {
        leaveFullscreen(notifyPage = true)
    }

    LaunchedEffect(isFullscreen) {
        onFullscreenChange(isFullscreen)
        val act = activity
        val window = act?.window
        if (isFullscreen) {
            previousOrientation.value =
                act?.requestedOrientation ?: ActivityInfo.SCREEN_ORIENTATION_UNSPECIFIED
            act?.requestedOrientation = ActivityInfo.SCREEN_ORIENTATION_SENSOR_LANDSCAPE
            if (window != null) {
                WindowInsetsControllerCompat(window, window.decorView).apply {
                    systemBarsBehavior =
                        WindowInsetsControllerCompat.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE
                    hide(WindowInsetsCompat.Type.systemBars())
                }
            }
        } else {
            act?.requestedOrientation = previousOrientation.value
            if (window != null) {
                WindowInsetsControllerCompat(window, window.decorView)
                    .show(WindowInsetsCompat.Type.systemBars())
            }
        }
    }

    DisposableEffect(lifecycleOwner) {
        val observer = LifecycleEventObserver { _, event ->
            val view = webView.value
            when (event) {
                Lifecycle.Event.ON_PAUSE -> view?.evaluateJavascript(
                    "window.__dowtubeInBackground = true;",
                    null,
                )
                Lifecycle.Event.ON_RESUME -> view?.evaluateJavascript(
                    "window.__dowtubeInBackground = false;",
                    null,
                )
                else -> Unit
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
    }

    LaunchedEffect(dark, downloadLabel) {
        webView.value?.let { injectYoutube(it, dark, downloadLabel) }
    }

    Box(modifier = Modifier.fillMaxSize()) {
        Column(modifier = Modifier.fillMaxSize()) {
            if (!isFullscreen) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 16.dp, vertical = 10.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Icon(
                        imageVector = Icons.Filled.Language,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.primary,
                        modifier = Modifier.size(18.dp),
                    )
                    Spacer(Modifier.width(8.dp))
                    Text(
                        text = stringResource(R.string.nav_youtube),
                        style = MaterialTheme.typography.titleSmall,
                        color = MaterialTheme.colorScheme.onBackground,
                    )
                }
                AppDivider()
            }
            AndroidView(
                modifier = Modifier.fillMaxSize(),
                factory = { webContext ->
                    BackgroundWebView(webContext).apply {
                        settings.javaScriptEnabled = true
                        settings.domStorageEnabled = true
                        settings.cacheMode = WebSettings.LOAD_DEFAULT
                        settings.mediaPlaybackRequiresUserGesture = false
                        settings.useWideViewPort = true
                        settings.loadWithOverviewMode = true
                        settings.setSupportZoom(false)
                        settings.builtInZoomControls = false
                        settings.displayZoomControls = false
                        CookieManager.getInstance().setAcceptCookie(true)
                        CookieManager.getInstance().setAcceptThirdPartyCookies(this, true)
                        PlaybackController.attach(this)
                        addJavascriptInterface(
                            YoutubeBridge(
                                webView = this,
                                onDownload = { url -> requestDownload(url) },
                                onPlaybackChanged = { playing, title ->
                                    PlaybackController.onPlayingChanged(
                                        webContext.applicationContext,
                                        playing,
                                        title,
                                    )
                                },
                            ),
                            "DowTube",
                        )
                        webChromeClient = object : WebChromeClient() {
                            override fun onShowCustomView(
                                view: View,
                                callback: CustomViewCallback,
                            ) {
                                if (fullscreenView.value != null) {
                                    callback.onCustomViewHidden()
                                    return
                                }
                                fullscreenView.value = view
                                fullscreenCallback.value = callback
                            }

                            override fun onHideCustomView() {
                                leaveFullscreen(notifyPage = false)
                            }
                        }
                        webViewClient = YoutubeWebClient(
                            onNavigationChanged = { canGoBack.value = it },
                            onPageReady = { view, url ->
                                if (!url.isNullOrBlank()) onUrlChanged(url)
                                injectYoutube(view, dark, downloadLabel)
                            },
                        )
                        loadUrl(initialUrl ?: YOUTUBE_URL)
                    }
                },
                update = { view ->
                    view.visibility = if (fullscreenView.value != null) View.GONE else View.VISIBLE
                    webView.value = view
                },
                onRelease = { view ->
                    if (fullscreenView.value != null) {
                        activity?.requestedOrientation = previousOrientation.value
                    }
                    PlaybackController.detach(view)
                    PlaybackController.stop(view.context)
                    view.stopLoading()
                    view.removeJavascriptInterface("DowTube")
                    CookieManager.getInstance().flush()
                    webView.value = null
                    view.destroy()
                },
            )
        }

        fullscreenView.value?.let { videoView ->
            AndroidView(
                modifier = Modifier
                    .fillMaxSize()
                    .background(Black),
                factory = { containerContext ->
                    FrameLayout(containerContext).apply {
                        setBackgroundColor(android.graphics.Color.BLACK)
                        (videoView.parent as? ViewGroup)?.removeView(videoView)
                        addView(
                            videoView,
                            FrameLayout.LayoutParams(
                                ViewGroup.LayoutParams.MATCH_PARENT,
                                ViewGroup.LayoutParams.MATCH_PARENT,
                            ),
                        )
                    }
                },
                onRelease = { container -> container.removeAllViews() },
            )
        }

        sheetUrl?.let { url ->
            ModalBottomSheet(
                onDismissRequest = { sheetUrl = null },
                sheetState = rememberModalBottomSheetState(),
                containerColor = MaterialTheme.colorScheme.background,
                dragHandle = {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(top = 12.dp),
                        horizontalArrangement = Arrangement.Center,
                    ) {
                        Spacer(
                            modifier = Modifier
                                .width(36.dp)
                                .height(3.dp)
                                .background(
                                    color = MaterialTheme.colorScheme.outlineVariant,
                                    shape = RoundedCornerShape(50),
                                ),
                        )
                    }
                },
            ) {
                DownloadOptionsContent(
                    url = url,
                    preview = preview,
                    selectedItems = selectedItems,
                    maxQualityDefault = maxQuality,
                    onDismiss = { sheetUrl = null },
                    onStart = { media, quality, playlist ->
                        sheetUrl = null
                        viewModel.startDownload(url, media, quality, playlist)
                        onDownloadStarted()
                    },
                )
            }
        }
    }
}

private class BackgroundWebView @JvmOverloads constructor(
    context: Context,
    attrs: android.util.AttributeSet? = null,
    defStyleAttr: Int = 0,
) : WebView(context, attrs, defStyleAttr) {

    override fun onWindowVisibilityChanged(visibility: Int) {
        super.onWindowVisibilityChanged(View.VISIBLE)
    }
}

private class YoutubeWebClient(
    private val onNavigationChanged: (Boolean) -> Unit,
    private val onPageReady: (WebView, String?) -> Unit,
) : WebViewClient() {

    override fun shouldInterceptRequest(
        view: WebView,
        request: WebResourceRequest,
    ): WebResourceResponse? {
        val url = request.url.toString()
        val host = request.url.host.orEmpty()
        val path = request.url.encodedPath.orEmpty()
        val isAd = AD_HOSTS.any { host == it || host.endsWith(".$it") } ||
            url.contains("/pagead/") ||
            (host.endsWith("youtube.com") && path.contains("/api/stats/ads"))
        if (isAd) {
            return WebResourceResponse("text/plain", "UTF-8", ByteArray(0).inputStream())
        }
        return super.shouldInterceptRequest(view, request)
    }

    override fun onPageFinished(view: WebView, url: String?) {
        onNavigationChanged(view.canGoBack())
        onPageReady(view, url ?: view.url)
    }

    override fun doUpdateVisitedHistory(view: WebView, url: String?, isReload: Boolean) {
        onNavigationChanged(view.canGoBack())
        val current = url ?: view.url
        view.postDelayed({ onPageReady(view, current) }, 500)
        super.doUpdateVisitedHistory(view, url, isReload)
    }
}

private class YoutubeBridge(
    private val webView: WebView,
    private val onDownload: (String) -> Unit,
    private val onPlaybackChanged: (Boolean, String) -> Unit,
) {
    @JavascriptInterface
    fun download() {
        webView.post {
            webView.url?.let(onDownload)
        }
    }

    @JavascriptInterface
    fun playback(playing: Boolean, title: String) {
        webView.post {
            onPlaybackChanged(playing, title)
        }
    }
}

private fun Context.findActivity(): Activity? {
    var current: Context? = this
    while (current is ContextWrapper) {
        if (current is Activity) return current
        current = current.baseContext
    }
    return current as? Activity
}

private fun injectYoutube(webView: WebView, dark: Boolean, downloadLabel: String) {
    injectBackgroundPlay(webView)
    injectPlayerLayoutFix(webView)
    injectPlaybackBridge(webView)

    val accent = if (dark) Rose.css() else RoseDeep.css()
    val background = if (dark) Black.css() else White.css()
    val foreground = if (dark) White.css() else Black.css()
    val muted = if (dark) TextMutedDark.css() else TextMutedLight.css()
    val onPrimary = White.css()
    val css = """
        :root {
          --yt-spec-brand-primary: $accent;
          --yt-spec-call-to-action: $accent;
          --yt-spec-base-background: $background;
          --yt-spec-raised-background: $background;
          --yt-spec-menu-background: $background;
          --yt-spec-text-primary: $foreground;
          --yt-spec-text-secondary: $muted;
        }
        html, body, ytd-app, ytd-masthead, ytm-app-header { background: $background !important; color: $foreground !important; }
        ytm-bottom-nav, ytm-bottom-navigation-bar { background: $background !important; }
        ytm-bottom-nav .ytm-bottom-navigation-bar__active-indicator { background: $accent !important; }
        ytd-thumbnail, ytd-thumbnail img { border-radius: 14px !important; }
        ytd-ad-slot-renderer, ytd-in-feed-ad-layout-renderer, ytd-ad-banner,
        ytd-companion-slot-renderer, ytd-player-legacy-desktop-watch-ads-renderer,
        .ytp-ad-overlay-container, .ytp-ad-text-overlay, .ytp-ad-player-overlay,
        .ytp-ad-module, .ytp-ad-image, .ytp-ad-progress-list, .ytp-ad-message-container,
        .ytp-ad-action-interceptor, .ytp-ad-preview-container, .ytp-ad-time-remaining,
        .video-ads, #ad-container { display: none !important; }
    """.trimIndent()
    val script = """
        (function run() {
          if (!document.body) { setTimeout(run, 200); return; }
          var style = document.getElementById('dowtube-style');
          if (!style) {
            style = document.createElement('style');
            style.id = 'dowtube-style';
            document.head.appendChild(style);
          }
          style.textContent = ${JSONObject.quote(css)};
          var sync = function () {
            var selectors = [
              'ytd-ad-slot-renderer', 'ytd-in-feed-ad-layout-renderer', 'ytd-ad-banner',
              'ytd-companion-slot-renderer', 'ytd-player-legacy-desktop-watch-ads-renderer',
              '.ytp-ad-overlay-container', '.ytp-ad-text-overlay', '.ytp-ad-player-overlay',
              '.ytp-ad-module', '.ytp-ad-image', '.video-ads', '#ad-container'
            ];
            for (var i = 0; i < selectors.length; i++) {
              var nodes = document.querySelectorAll(selectors[i]);
              for (var j = 0; j < nodes.length; j++) nodes[j].remove();
            }
            var skip = document.querySelector(
              '.ytp-ad-skip-button, .ytp-ad-skip-button-modern, .ytp-ad-skip-button-text, .ytp-ad-skip-button-icon'
            );
            if (skip) skip.click();
            if (document.querySelector('.ad-showing')) {
              var video = document.querySelector('video');
              if (video) {
                video.muted = true;
                try {
                  video.currentTime = video.duration && isFinite(video.duration) ? video.duration : 9999;
                } catch (e) {}
              }
            }
            var button = document.getElementById('dowtube-download');
            var watch = location.pathname.indexOf('/watch') === 0 ||
              location.pathname.indexOf('/shorts') === 0;
            if (watch) {
              if (!button) {
                button = document.createElement('button');
                button.id = 'dowtube-download';
                var svg = document.createElementNS('http://www.w3.org/2000/svg', 'svg');
                svg.setAttribute('width', '24');
                svg.setAttribute('height', '24');
                svg.setAttribute('viewBox', '0 0 24 24');
                svg.setAttribute('fill', 'currentColor');
                var path = document.createElementNS('http://www.w3.org/2000/svg', 'path');
                path.setAttribute('d', 'M5 20h14v-2H5v2zM19 9h-4V3H9v6H5l7 7 7-7z');
                svg.appendChild(path);
                button.appendChild(svg);
                button.setAttribute('aria-label', ${JSONObject.quote(downloadLabel)});
                button.style.cssText = 'position:fixed;right:16px;bottom:88px;z-index:2147483647;display:flex;align-items:center;justify-content:center;width:48px;height:48px;padding:0;border:0;border-radius:50%;background:$accent;color:$onPrimary;box-shadow:0 4px 12px rgba(0,0,0,0.35);cursor:pointer;';
                button.onclick = function () { DowTube.download(); };
                document.body.appendChild(button);
              }
            } else if (button) {
              button.remove();
            }
          };
          sync();
          if (!window.__dowtubeTimer) window.__dowtubeTimer = setInterval(sync, 1000);
        })();
    """.trimIndent()
    webView.evaluateJavascript(script, null)
}

private fun injectBackgroundPlay(webView: WebView) {
    val script = """
        (function () {
          if (window.__dowtubeBackground) return;
          window.__dowtubeBackground = true;
          var define = function (target, name, value) {
            try {
              Object.defineProperty(target, name, {
                get: function () { return value; },
                configurable: true
              });
            } catch (e) {}
          };
          define(Document.prototype, 'hidden', false);
          define(Document.prototype, 'visibilityState', 'visible');
          define(Document.prototype, 'webkitHidden', false);
          define(Document.prototype, 'webkitVisibilityState', 'visible');
          var nativeHasFocus = Document.prototype.hasFocus;
          Document.prototype.hasFocus = function () {
            if (window.__dowtubeInBackground) return true;
            return nativeHasFocus.apply(this, arguments);
          };
          setInterval(function () {
            var video = document.querySelector('video');
            if (video && !video.paused) window.__dowtubeLastPlay = Date.now();
          }, 500);
          var resume = function () {
            if (!window.__dowtubeInBackground) return;
            var video = document.querySelector('video');
            if (!video || !video.paused) return;
            if (Date.now() - (window.__dowtubeLastPlay || 0) > 4000) return;
            setTimeout(function () { video.play().catch(function () {}); }, 150);
          };
          document.addEventListener('visibilitychange', resume, true);
          window.addEventListener('blur', function () { setTimeout(resume, 150); }, true);
        })();
    """.trimIndent()
    webView.evaluateJavascript(script, null)
}

private fun injectPlayerLayoutFix(webView: WebView) {
    val script = """
        (function () {
          if (window.__dowtubePlayerLayout) return;
          window.__dowtubePlayerLayout = true;
          var apply = function () {
            var style = document.getElementById('dowtube-player-size');
            var portrait = window.innerHeight >= window.innerWidth;
            if (portrait && !style) {
              style = document.createElement('style');
              style.id = 'dowtube-player-size';
              style.textContent = '@media (max-width: 930px) and (orientation: landscape) {' +
                '.player-container .player-size, ytm-watch .player-size { padding-bottom: 56.25% !important; }' +
                '}';
              document.head.appendChild(style);
            } else if (!portrait && style) {
              style.remove();
            }
          };
          apply();
          window.addEventListener('resize', apply);
        })();
    """.trimIndent()
    webView.evaluateJavascript(script, null)
}

private fun injectPlaybackBridge(webView: WebView) {
    val script = """
        (function () {
          if (window.__dowtubePlaybackHook) return;
          window.__dowtubePlaybackHook = true;
          var last = null;
          var notify = function () {
            var video = document.querySelector('video');
            if (!video) return;
            var playing = !video.paused && !video.ended;
            if (playing === last) return;
            last = playing;
            try { DowTube.playback(playing, document.title || ''); } catch (e) {}
          };
          setInterval(notify, 1000);
          document.addEventListener('play', notify, true);
          document.addEventListener('playing', notify, true);
          document.addEventListener('pause', notify, true);
          document.addEventListener('ended', notify, true);
        })();
    """.trimIndent()
    webView.evaluateJavascript(script, null)
}

private fun Color.css(): String = "#%02X%02X%02X".format(
    (red * 255).toInt(),
    (green * 255).toInt(),
    (blue * 255).toInt(),
)

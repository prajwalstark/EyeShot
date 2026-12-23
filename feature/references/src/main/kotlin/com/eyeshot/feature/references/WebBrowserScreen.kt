package com.eyeshot.feature.references

import android.annotation.SuppressLint
import android.content.Intent
import android.graphics.Bitmap
import android.net.Uri
import android.view.View
import android.view.ViewGroup
import android.webkit.WebChromeClient
import android.webkit.WebResourceError
import android.webkit.WebResourceRequest
import android.webkit.WebResourceResponse
import android.webkit.WebView
import android.webkit.WebViewClient
import android.widget.FrameLayout
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.OpenInNew
import androidx.compose.material.icons.rounded.AutoAwesomeMotion
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.CloudOff
import androidx.compose.material.icons.rounded.Download
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LifecycleEventEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.eyeshot.core.common.Format
import com.eyeshot.core.designsystem.component.MessageBanner
import com.eyeshot.core.designsystem.theme.EyeColors
import com.eyeshot.core.navigation.Navigator
import com.eyeshot.domain.model.ReferenceSite
import com.eyeshot.domain.model.SiteDownloads as SiteDownloadPolicy

/**
 * Shows a reference site's own pages, so its example clips play live from the site. Only the three reference sites load
 * here; other links open in the user's browser. Nothing is copied unless the site itself offers a download and the user agrees.
 */
@SuppressLint("SetJavaScriptEnabled")
@Composable
fun WebBrowserScreen(vm: WebReferenceViewModel, site: ReferenceSite, startUrl: String, techniqueHint: String?, navigator: Navigator) {
    val context = LocalContext.current
    val snackbar = remember { SnackbarHostState() }

    var currentUrl by rememberSaveable { mutableStateOf(startUrl) }
    var pageTitle by remember { mutableStateOf<String?>(null) }
    var progress by remember { mutableIntStateOf(0) }
    var loadError by remember { mutableStateOf<String?>(null) }
    var canGoBack by remember { mutableStateOf(false) }
    /** The page never arrived, so WebView shows its own error page. That page and its title aren't the site's. */
    var unreachable by remember { mutableStateOf(false) }
    var webView by remember { mutableStateOf<WebView?>(null) }
    var fullscreen by remember { mutableStateOf<Pair<View, WebChromeClient.CustomViewCallback>?>(null) }
    var pendingDownload by remember { mutableStateOf<PendingDownload?>(null) }
    var showRecreate by rememberSaveable { mutableStateOf(false) }
    val downloadStatus by vm.downloadStatus.collectAsStateWithLifecycle()

    LaunchedEffect(vm) {
        vm.events.collect { e ->
            when (e) {
                is WebReferenceViewModel.Event.Open -> { showRecreate = false; navigator.navigate(e.route) }
                is WebReferenceViewModel.Event.Message -> snackbar.showSnackbar(e.text)
            }
        }
    }

    fun openExternally(url: String) {
        runCatching { context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(url)).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) }
    }

    val client = remember {
        object : WebViewClient() {
            override fun shouldOverrideUrlLoading(view: WebView, request: WebResourceRequest): Boolean {
                val url = request.url.toString()
                val scheme = request.url.scheme?.lowercase()
                if (!request.isForMainFrame) return false // embedded players load inside the page
                if (scheme == "http" || scheme == "https") {
                    if (ReferenceSite.forUrl(url) == null) { openExternally(url); return true }
                    if (scheme == "http") { view.loadUrl("https://" + url.substringAfter("://")); return true }
                    return false
                }
                // mailto:, app links and the like: only when the user tapped something.
                if (request.hasGesture() && (scheme == "mailto" || scheme == "tel")) openExternally(url)
                return true
            }

            override fun onPageStarted(view: WebView, url: String, favicon: Bitmap?) {
                loadError = null
                unreachable = false
                currentUrl = url
            }

            override fun onPageFinished(view: WebView, url: String) {
                currentUrl = url
                canGoBack = view.canGoBack()
                if (!unreachable) view.title?.let { pageTitle = it }
            }

            // These sites change pages without reloading, so history updates are where the address changes.
            override fun doUpdateVisitedHistory(view: WebView, url: String, isReload: Boolean) {
                currentUrl = url
                canGoBack = view.canGoBack()
            }

            override fun onReceivedError(view: WebView, request: WebResourceRequest, error: WebResourceError) {
                if (!request.isForMainFrame) return
                unreachable = true
                pageTitle = null
                loadError = "Couldn't load ${site.displayName}: ${error.description}. Check your connection."
            }

            override fun onReceivedHttpError(view: WebView, request: WebResourceRequest, response: WebResourceResponse) {
                if (request.isForMainFrame && response.statusCode >= 400) loadError = "${site.displayName} answered with error ${response.statusCode}."
            }
        }
    }
    val chrome = remember {
        object : WebChromeClient() {
            override fun onProgressChanged(view: WebView, newProgress: Int) { progress = newProgress }
            override fun onReceivedTitle(view: WebView, title: String?) { if (!title.isNullOrBlank() && !unreachable) pageTitle = title }
            override fun onShowCustomView(view: View, callback: CustomViewCallback) { fullscreen = view to callback }
            override fun onHideCustomView() { fullscreen = null }
        }
    }

    LifecycleEventEffect(Lifecycle.Event.ON_PAUSE) { webView?.onPause() }
    LifecycleEventEffect(Lifecycle.Event.ON_RESUME) { webView?.onResume() }
    BackHandler(enabled = fullscreen == null && canGoBack) { webView?.goBack() }
    BackHandler(enabled = fullscreen != null) {
        fullscreen?.second?.onCustomViewHidden()
        fullscreen = null
    }

    val pageSite = ReferenceSite.forUrl(currentUrl) ?: site

    Box(Modifier.fillMaxSize().background(Color.Black)) {
        Scaffold(
            containerColor = Color.Black,
            topBar = {
                TopAppBar(
                    navigationIcon = { IconButton(onClick = navigator::back) { Icon(Icons.Rounded.Close, "Close browser") } },
                    title = {
                        Column {
                            Text(pageTitle?.takeIf { it.isNotBlank() } ?: pageSite.displayName, style = MaterialTheme.typography.titleMedium, maxLines = 1, overflow = TextOverflow.Ellipsis)
                            Text(ReferenceSite.hostOf(currentUrl) ?: pageSite.host, style = MaterialTheme.typography.bodySmall, color = EyeColors.Muted, maxLines = 1)
                        }
                    },
                    actions = {
                        IconButton(onClick = { loadError = null; webView?.reload() }) { Icon(Icons.Rounded.Refresh, "Reload") }
                        IconButton(onClick = { openExternally(currentUrl) }) { Icon(Icons.AutoMirrored.Rounded.OpenInNew, "Open in your browser") }
                    },
                    colors = TopAppBarDefaults.topAppBarColors(containerColor = Color.Black),
                )
            },
            snackbarHost = { SnackbarHost(snackbar) },
            // Docked below the page, so it never covers the site's own buttons, such as cookie choices.
            bottomBar = {
                if (fullscreen == null) Button(
                    onClick = { showRecreate = true },
                    modifier = Modifier.fillMaxWidth().navigationBarsPadding().padding(horizontal = 16.dp, vertical = 8.dp).height(52.dp),
                ) {
                    Icon(Icons.Rounded.AutoAwesomeMotion, null)
                    Spacer(Modifier.width(8.dp))
                    Text("Recreate this shot")
                }
            },
        ) { pad ->
            Column(Modifier.fillMaxSize().padding(pad).consumeWindowInsets(pad).imePadding()) {
                if (progress in 1..99) LinearProgressIndicator(
                    progress = { progress / 100f }, modifier = Modifier.fillMaxWidth().height(2.dp),
                    color = EyeColors.Amber, trackColor = Color.Transparent, drawStopIndicator = {},
                )
                loadError?.let {
                    MessageBanner(it, Modifier.padding(12.dp), color = EyeColors.Danger, icon = Icons.Rounded.CloudOff,
                        action = "Retry", onAction = { loadError = null; webView?.reload() })
                }
                downloadStatus?.let { MessageBanner(it, Modifier.padding(horizontal = 12.dp, vertical = 6.dp), color = EyeColors.Info, icon = Icons.Rounded.Download) }
                AndroidView(
                    factory = { ctx ->
                        WebView(ctx).apply {
                            layoutParams = ViewGroup.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT)
                            setBackgroundColor(android.graphics.Color.BLACK)
                            with(settings) {
                                javaScriptEnabled = true
                                domStorageEnabled = true
                                mediaPlaybackRequiresUserGesture = false // the sites' example loops are muted autoplay
                                loadWithOverviewMode = true
                                useWideViewPort = true
                                allowFileAccess = false
                                allowContentAccess = false
                                setSupportMultipleWindows(false)
                            }
                            webViewClient = client
                            webChromeClient = chrome
                            setDownloadListener { dlUrl, userAgent, contentDisposition, mimeType, length ->
                                pendingDownload = PendingDownload(dlUrl, userAgent, contentDisposition, mimeType, url, length)
                            }
                            loadUrl(currentUrl)
                            webView = this
                        }
                    },
                    update = { it.visibility = if (unreachable) View.INVISIBLE else View.VISIBLE },
                    onRelease = { it.stopLoading(); it.destroy() },
                    modifier = Modifier.fillMaxWidth().weight(1f),
                )
            }
        }

        // A clip the page plays full screen.
        fullscreen?.let { (view, _) ->
            key(view) {
                AndroidView(
                    factory = { ctx ->
                        (view.parent as? ViewGroup)?.removeView(view)
                        FrameLayout(ctx).apply {
                            setBackgroundColor(android.graphics.Color.BLACK)
                            addView(view, FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT))
                        }
                    },
                    modifier = Modifier.fillMaxSize(),
                )
            }
        }
    }

    pendingDownload?.let { d ->
        DownloadConsentDialog(
            d, ReferenceSite.forUrl(d.pageUrl ?: currentUrl) ?: pageSite,
            onDismiss = { pendingDownload = null },
            onOpenInBrowser = { pendingDownload = null; openExternally(d.pageUrl ?: currentUrl) },
            onDownload = { analyse -> pendingDownload = null; vm.download(context.applicationContext, d, analyse) },
        )
    }

    if (showRecreate) {
        RecreateSheet(
            vm = vm,
            page = PageInfo(currentUrl, pageTitle, ReferenceSite.forUrl(currentUrl)),
            techniqueHint = techniqueHint,
            onDismiss = { showRecreate = false },
        )
    }
}

@Composable
private fun DownloadConsentDialog(
    d: PendingDownload,
    site: ReferenceSite,
    onDismiss: () -> Unit,
    onOpenInBrowser: () -> Unit,
    onDownload: (analyse: Boolean) -> Unit,
) {
    val size = d.contentLength.takeIf { it > 0 }?.let { " · ${Format.fileSize(it)}" }.orEmpty()
    val terms = when (site.downloads) {
        SiteDownloadPolicy.PERSONAL_REFERENCE -> site.usageNote
        SiteDownloadPolicy.NONE -> "EyeShot couldn't find download terms for ${site.displayName}. Only keep it if you're allowed to, for private reference."
    }
    when {
        d.isInPage -> AlertDialog(
            onDismissRequest = onDismiss,
            title = { Text("Download in your browser") },
            text = { Text("This file is generated inside the page, so EyeShot can't save it. Open the page in your browser to download it, then import the file in Recreate.") },
            confirmButton = { TextButton(onClick = onOpenInBrowser) { Text("Open in browser") } },
            dismissButton = { TextButton(onClick = onDismiss) { Text("Close") } },
        )
        d.isVideo -> AlertDialog(
            onDismissRequest = onDismiss,
            title = { Text("Download this clip?") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text("${d.fileName}$size from ${site.displayName}", style = MaterialTheme.typography.titleSmall)
                    Text(terms, style = MaterialTheme.typography.bodySmall)
                    Text(
                        "It's saved to ${SiteDownloads.savedLocation}. If you choose Analyse, EyeShot measures its shots on this phone — nothing is uploaded.",
                        style = MaterialTheme.typography.bodySmall, color = EyeColors.Muted,
                    )
                }
            },
            confirmButton = { TextButton(onClick = { onDownload(true) }) { Text("Download & analyse") } },
            dismissButton = {
                Row {
                    TextButton(onClick = onDismiss) { Text("Cancel") }
                    TextButton(onClick = { onDownload(false) }) { Text("Only save") }
                }
            },
        )
        else -> AlertDialog(
            onDismissRequest = onDismiss,
            title = { Text("Save this file?") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text("${d.fileName}$size from ${site.displayName}", style = MaterialTheme.typography.titleSmall)
                    Text(terms, style = MaterialTheme.typography.bodySmall)
                    Text(
                        "EyeShot can only analyse video files (MP4, MOV or WebM)${d.mimeType?.let { "; this is $it" }.orEmpty()}. " +
                            "If the site offers an MP4 version, choose that to analyse it.",
                        style = MaterialTheme.typography.bodySmall, color = EyeColors.Muted,
                    )
                }
            },
            confirmButton = { TextButton(onClick = { onDownload(false) }) { Text("Save to ${SiteDownloads.savedLocation}") } },
            dismissButton = { TextButton(onClick = onDismiss) { Text("Cancel") } },
        )
    }
}

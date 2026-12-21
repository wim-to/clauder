package to.wim.clauder.ui.claudeai

import to.wim.clauder.ui.theme.IconTooltip
import androidx.compose.material3.IconButtonDefaults
import android.graphics.Bitmap
import android.webkit.CookieManager
import android.webkit.WebChromeClient
import android.webkit.WebView
import android.webkit.WebViewClient
import androidx.activity.compose.BackHandler
import androidx.activity.compose.LocalActivity
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import kotlinx.coroutines.launch
import to.wim.clauder.ClauderApp
import to.wim.clauder.R
import to.wim.clauder.claudeai.ClaudeAi
import to.wim.clauder.claudeai.ClaudeAiLogin

/**
 * claude.ai's own sign-in page. As soon as claude.ai has set its sign-in cookie, Clauder keeps an
 * encrypted copy (ClaudeAiLogin), clears the page's cookies and closes the page.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ClaudeAiLoginScreen(app: ClauderApp, onDone: () -> Unit) {
    val scope = rememberCoroutineScope()
    var saved by remember { mutableStateOf(false) }
    // The page's load progress, 0 to 100; the bar under the app bar shows while it is below 100.
    var progress by remember { mutableIntStateOf(0) }
    BackHandler { onDone() }

    fun checkCookie() {
        if (saved) return
        val cookies = CookieManager.getInstance().getCookie(ClaudeAi.ORIGIN)
        val key = ClaudeAi.sessionKeyFrom(cookies) ?: return
        saved = true
        scope.launch {
            // Not in this screen's scope: turning the phone now must not stop it halfway.
            app.scope.launch {
                app.signInClaudeAi(key, ClaudeAi.organizationFrom(cookies))
                ClaudeAiLogin.forgetWebLogin()
            }.join()
            onDone()
        }
    }

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text(stringResource(R.string.claude_ai_login_title)) },
                navigationIcon = {
                    IconTooltip(stringResource(R.string.action_back)) {
                        IconButton(onClick = onDone, shapes = IconButtonDefaults.shapes()) {
                            Icon(painterResource(R.drawable.ic_arrow_back), contentDescription = stringResource(R.string.action_back))
                        }
                    }
                },
            )
        },
    ) { padding ->
        Column(Modifier.padding(padding).fillMaxSize()) {
            if (progress < 100) {
                LinearProgressIndicator(progress = { progress / 100f }, modifier = Modifier.fillMaxWidth())
            } else {
                Spacer(Modifier.height(4.dp))
            }
            Text(
                stringResource(R.string.claude_ai_login_help),
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(horizontal = 16.dp, vertical = 8.dp),
            )
            AndroidView(
                factory = { context -> signInWebView(context, onPage = { checkCookie() }, onProgress = { progress = it }) },
                modifier = Modifier.fillMaxSize(),
                // Its cache would keep pages of claude.ai, and a WebView isn't freed by itself.
                onRelease = { view ->
                    view.stopLoading()
                    view.clearCache(true)
                    view.destroy()
                },
            )
        }
    }
    // Leaving the page without signing in leaves nothing behind. Rotating the phone or switching
    // theme also disposes this page, and must not throw away a sign-in that is half done.
    val activity = LocalActivity.current
    DisposableEffect(Unit) {
        onDispose { if (!saved && activity?.isChangingConfigurations != true) ClaudeAiLogin.forgetWebLogin() }
    }
}

// claude.ai's sign-in page needs JavaScript. The WebView exposes no app objects to the page
// (no addJavascriptInterface), so lint's SetJavaScriptEnabled warning is expected here.
private fun signInWebView(context: android.content.Context, onPage: () -> Unit, onProgress: (Int) -> Unit): WebView = WebView(context).apply {
    settings.javaScriptEnabled = true
    settings.domStorageEnabled = true
    CookieManager.getInstance().setAcceptCookie(true)
    webViewClient = object : WebViewClient() {
        override fun onPageStarted(view: WebView, url: String, favicon: Bitmap?) = onPage()
        override fun onPageFinished(view: WebView, url: String) = onPage()
        override fun doUpdateVisitedHistory(view: WebView, url: String, isReload: Boolean) = onPage()
    }
    webChromeClient = object : WebChromeClient() {
        override fun onProgressChanged(view: WebView, newProgress: Int) = onProgress(newProgress)
    }
    loadUrl(ClaudeAi.LOGIN_URL)
}

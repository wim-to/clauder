package to.wim.clauder.ui.claudeai

import android.graphics.Bitmap
import android.os.Bundle
import android.webkit.CookieManager
import android.webkit.RenderProcessGoneDetail
import android.webkit.WebChromeClient
import android.webkit.WebView
import android.webkit.WebViewClient
import android.widget.Toast
import androidx.activity.compose.BackHandler
import androidx.activity.compose.LocalActivity
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.consumeWindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.Saver
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import java.io.IOException
import java.security.GeneralSecurityException
import java.security.ProviderException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import to.wim.clauder.ClauderApp
import to.wim.clauder.R
import to.wim.clauder.claudeai.ClaudeAi
import to.wim.clauder.claudeai.ClaudeAiLogin
import to.wim.clauder.ui.theme.BackButton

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
    // How often Android stopped the page's own process (low memory while in another app); the page then starts again.
    var lost by remember { mutableIntStateOf(0) }
    val page = rememberSaveable(saver = SignInPage.Saver) { SignInPage() }
    BackHandler { onDone() }

    fun checkCookie() {
        if (saved) return
        val cookies = CookieManager.getInstance().getCookie(ClaudeAi.ORIGIN)
        val key = ClaudeAi.sessionKeyFrom(cookies) ?: return
        saved = true
        scope.launch {
            // Not in this screen's scope: turning the phone now must not stop it halfway.
            app.scope.launch {
                val problem = try {
                    app.signInClaudeAi(key, ClaudeAi.organizationFrom(cookies))
                    null
                } catch (e: GeneralSecurityException) {
                    // The phone's key store refused.
                    R.string.claude_ai_not_stored
                } catch (e: ProviderException) {
                    // The same, from the key store's own process.
                    R.string.claude_ai_not_stored
                } catch (e: IOException) {
                    // No room to store it.
                    R.string.storage_full
                }
                // The page closes and the app still offers to sign in: say why.
                if (problem != null) withContext(Dispatchers.Main) { Toast.makeText(app, problem, Toast.LENGTH_LONG).show() }
                ClaudeAiLogin.forgetWebLogin()
            }.join()
            onDone()
        }
    }

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text(stringResource(R.string.claude_ai_login_title)) },
                navigationIcon = { BackButton(label = stringResource(R.string.action_back), onClick = onDone) },
            )
        },
    ) { padding ->
        Column(Modifier.padding(padding).consumeWindowInsets(padding).imePadding().fillMaxSize()) {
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
            key(lost) {
                AndroidView(
                    factory = { context ->
                        signInWebView(
                            context, page.state.takeIf { lost == 0 }, onPage = { checkCookie() }, onProgress = { progress = it },
                            onLost = {
                                page.view = null
                                if (lost < MAX_LOST) lost++ else onDone()
                            },
                        ).also { page.view = it }
                    },
                    modifier = Modifier.fillMaxSize(),
                    // Its cache would keep pages of claude.ai, and a WebView isn't freed by itself. One that lost its
                    // process can only be destroyed.
                    onRelease = { view ->
                        if (page.view === view) {
                            page.view = null
                            view.stopLoading()
                            view.clearCache(true)
                        }
                        view.destroy()
                    },
                )
            }
        }
    }
    // Leaving the page without signing in leaves nothing behind. Rotating the phone or switching
    // theme also disposes this page, and must not throw away a sign-in that is half done.
    val activity = LocalActivity.current
    DisposableEffect(Unit) {
        onDispose { if (!saved && activity?.isChangingConfigurations != true) ClaudeAiLogin.forgetWebLogin() }
    }
}

private const val MAX_LOST = 3

/** Where the person was on the sign-in page, so that turning the phone doesn't start it over. */
private class SignInPage(val state: Bundle? = null) {
    var view: WebView? = null

    companion object {
        val Saver = Saver<SignInPage, Bundle>(
            save = { page -> Bundle().also { page.view?.saveState(it) } },
            restore = { SignInPage(it) },
        )
    }
}

// claude.ai's sign-in page needs JavaScript. The WebView exposes no app objects to the page
// (no addJavascriptInterface), so lint's SetJavaScriptEnabled warning is expected here.
private fun signInWebView(
    context: android.content.Context,
    state: Bundle?,
    onPage: () -> Unit,
    onProgress: (Int) -> Unit,
    onLost: () -> Unit,
): WebView = WebView(context).apply {
    settings.javaScriptEnabled = true
    settings.domStorageEnabled = true
    CookieManager.getInstance().setAcceptCookie(true)
    webViewClient = object : WebViewClient() {
        override fun onPageStarted(view: WebView, url: String, favicon: Bitmap?) = onPage()
        override fun onPageFinished(view: WebView, url: String) = onPage()
        override fun doUpdateVisitedHistory(view: WebView, url: String, isReload: Boolean) = onPage()
        override fun onRenderProcessGone(view: WebView, detail: RenderProcessGoneDetail): Boolean {
            // Unanswered, Android stops the whole app.
            onLost()
            return true
        }
    }
    webChromeClient = object : WebChromeClient() {
        override fun onProgressChanged(view: WebView, newProgress: Int) = onProgress(newProgress)
    }
    if (state == null || restoreState(state) == null) loadUrl(ClaudeAi.LOGIN_URL)
}

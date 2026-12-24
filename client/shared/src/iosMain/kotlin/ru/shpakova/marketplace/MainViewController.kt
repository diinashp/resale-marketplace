package ru.shpakova.marketplace

import androidx.compose.runtime.remember
import androidx.compose.ui.uikit.LocalUIViewController
import androidx.compose.ui.window.ComposeUIViewController
import androidx.lifecycle.viewmodel.compose.viewModel
import platform.AuthenticationServices.ASWebAuthenticationPresentationContextProvidingProtocol
import platform.AuthenticationServices.ASWebAuthenticationSession
import platform.Foundation.NSURL
import platform.UIKit.UIViewController
import platform.UIKit.UIWindow
import platform.darwin.NSObject
import ru.shpakova.marketplace.viewmodel.MarketViewModel

private class LoginWindow(private val controller: UIViewController) : NSObject(), ASWebAuthenticationPresentationContextProvidingProtocol {
    override fun presentationAnchorForWebAuthenticationSession(session: ASWebAuthenticationSession): UIWindow =
        checkNotNull(controller.view.window)
}

fun MainViewController(): UIViewController = ComposeUIViewController {
    val model = viewModel { MarketViewModel() }
    val controller = LocalUIViewController.current
    val window = remember(controller) { LoginWindow(controller) }
    App(model) { url ->
        val session = ASWebAuthenticationSession(
            uRL = checkNotNull(NSURL.URLWithString(url)),
            callbackURLScheme = "ru.shpakova.marketplace",
        ) { callback, _ ->
            callback?.absoluteString?.let(model::finishLogin)
        }
        session.presentationContextProvider = window
        session.prefersEphemeralWebBrowserSession = true
        session.start()
    }
}

import Shared
import SwiftUI

@main
struct MarketplaceApp: App {
    var body: some Scene {
        WindowGroup {
            MarketplaceView().ignoresSafeArea()
        }
    }
}

private struct MarketplaceView: UIViewControllerRepresentable {
    func makeUIViewController(context: Context) -> UIViewController {
        MainViewControllerKt.MainViewController()
    }

    func updateUIViewController(_ uiViewController: UIViewController, context: Context) {}
}

import SwiftUI

@main
struct WeldStockApp: App {
    @StateObject private var appStore = AppStore()

    var body: some Scene {
        WindowGroup {
            MainTabView()
                .environmentObject(appStore)
                .preferredColorScheme(.light)
                .task {
                    await appStore.initializeSession()
                }
        }
    }
}

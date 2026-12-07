import SwiftUI

@main
struct DaymarkMacApp: App {
    @StateObject private var store = SyncStore()

    var body: some Scene {
        WindowGroup {
            MainView()
                .environmentObject(store)
                .frame(minWidth: 760, minHeight: 525)
                .task { store.startSync() }
        }
        .defaultSize(width: 1040, height: 760)
    }
}

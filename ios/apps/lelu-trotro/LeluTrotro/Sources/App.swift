import SwiftUI

@main
struct LeluTrotroApp: App {
    var body: some Scene {
        WindowGroup {
            Group {
                if Flags.number("at") != nil || Flags.number("measure") != nil { RideView() } else { RaceView() }
            }
            .statusBarHidden()
            .persistentSystemOverlays(.hidden)   // steering is at the bottom edge
        }
    }
}

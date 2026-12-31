import XCTest

final class LeluTrotroUITests: XCTestCase {
    @MainActor func testTheRideDrawsUprightAndSideways() {
        let app = XCUIApplication()
        app.launchArguments = ["--at=560"]
        app.launch()
        let report = app.staticTexts["speed-report"]
        XCTAssertTrue(report.waitForExistence(timeout: 15))
        let drawing = expectation(for: NSPredicate(format: "label CONTAINS 'fps'"), evaluatedWith: report)
        wait(for: [drawing], timeout: 20)

        XCUIDevice.shared.orientation = .landscapeLeft
        defer { XCUIDevice.shared.orientation = .portrait }
        let turned = expectation(for: NSPredicate { _, _ in app.frame.width > app.frame.height }, evaluatedWith: app)
        wait(for: [turned], timeout: 10)
        XCTAssertTrue(report.isHittable)
        let shot = XCTAttachment(screenshot: XCUIScreen.main.screenshot())
        shot.name = "landscape"; shot.lifetime = .keepAlways
        add(shot)
    }
}

import XCTest

final class RaceUITests: XCTestCase {
    @MainActor func testARaceFromStartToRaceAgain() {
        let app = XCUIApplication()
        app.launchArguments = ["--autopilot", "--laps=1", "--fast=6"]
        app.launch()
        XCTAssertTrue(app.staticTexts["result-time"].waitForExistence(timeout: 60))
        app.buttons["race-again"].tap()
        XCTAssertTrue(app.buttons["pause"].waitForExistence(timeout: 5))
        XCTAssertFalse(app.staticTexts["result-time"].exists)
    }

    @MainActor func testSteeringAndPausingSideways() {
        XCUIDevice.shared.orientation = .landscapeLeft
        defer { XCUIDevice.shared.orientation = .portrait }
        let app = XCUIApplication()
        app.launch()
        let left = app.buttons["steer-left"], right = app.buttons["steer-right"]
        XCTAssertTrue(left.waitForExistence(timeout: 20))
        right.press(forDuration: 4)
        left.press(forDuration: 1)
        let shot = XCTAttachment(screenshot: XCUIScreen.main.screenshot())
        shot.name = "race-landscape"; shot.lifetime = .keepAlways
        add(shot)
        app.buttons["pause"].tap()
        XCTAssertTrue(app.buttons["resume"].waitForExistence(timeout: 5))
        app.buttons["resume"].tap()
        XCTAssertTrue(left.waitForExistence(timeout: 5))
    }
}

import XCTest

final class RaceUITests: XCTestCase {
    @MainActor func testARaceFromStartToRaceAgain() {
        let app = XCUIApplication()
        app.launchArguments = ["--autopilot", "--laps=1", "--fast=6"]
        app.launch()
        XCTAssertTrue(app.buttons["race"].waitForExistence(timeout: 15))
        shoot("home")
        app.buttons["race"].tap()
        XCTAssertTrue(app.staticTexts["result-time"].waitForExistence(timeout: 60))
        app.buttons["race-again"].tap()
        XCTAssertTrue(app.buttons["pause"].waitForExistence(timeout: 5))
        XCTAssertFalse(app.staticTexts["result-time"].exists)
        app.buttons["pause"].tap()
        app.buttons["home"].tap()
        XCTAssertTrue(app.buttons["race"].waitForExistence(timeout: 5))
    }

    @MainActor func testPassingThePhone() {
        let app = XCUIApplication()
        app.launchArguments = ["--autopilot", "--fast=8"]
        app.launch()
        let pass = app.buttons["pass"]
        XCTAssertTrue(pass.waitForExistence(timeout: 15))
        pass.tap(); app.buttons["2 players"].firstMatch.tap()
        let next = app.buttons["next-turn"]
        XCTAssertTrue(next.waitForExistence(timeout: 60))
        shoot("pass-the-phone")
        next.tap()
        XCTAssertTrue(app.staticTexts["A draw!"].waitForExistence(timeout: 60), "the autopilot drives both turns alike")
        shoot("pass-the-phone-over")
    }

    @MainActor private func shoot(_ name: String) {
        let shot = XCTAttachment(screenshot: XCUIScreen.main.screenshot())
        shot.name = name; shot.lifetime = .keepAlways
        add(shot)
    }

    @MainActor func testSteeringAndPausingSideways() {
        XCUIDevice.shared.orientation = .landscapeLeft
        defer { XCUIDevice.shared.orientation = .portrait }
        let app = XCUIApplication()
        app.launchArguments = ["--race"]
        app.launch()
        let left = app.buttons["steer-left"], right = app.buttons["steer-right"]
        XCTAssertTrue(left.waitForExistence(timeout: 20))
        right.press(forDuration: 4)
        left.press(forDuration: 1)
        shoot("race-landscape")
        app.buttons["pause"].tap()
        XCTAssertTrue(app.buttons["resume"].waitForExistence(timeout: 5))
        app.buttons["resume"].tap()
        XCTAssertTrue(left.waitForExistence(timeout: 5))
    }
}

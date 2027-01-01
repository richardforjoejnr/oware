import XCTest
import SwiftUI
import UIKit
@testable import Oware

final class ActionIconsTests: XCTestCase {
    private let box = CGRect(x: 0, y: 0, width: 100, height: 100)

    func testBothIconsFillTheirBoxWithoutLeavingIt() {
        for path in [ActionIcon.Back().path(in: box), ActionIcon.Bulb().path(in: box)] {
            XCTAssertFalse(path.isEmpty)
            XCTAssertTrue(box.contains(path.boundingRect), "\(path.boundingRect)")
            XCTAssertGreaterThan(path.boundingRect.height, 70)
        }
    }

    func testTheBulbIsSymmetric() {
        XCTAssertEqual(ActionIcon.Bulb().path(in: box).boundingRect.midX, 50, accuracy: 0.5)
    }

    func testIconsScaleWithTheirRect() {
        let small = ActionIcon.Back().path(in: CGRect(x: 10, y: 10, width: 20, height: 20)).boundingRect
        XCTAssertTrue(CGRect(x: 10, y: 10, width: 20, height: 20).contains(small), "\(small)")
    }

    /// Kente and Adinkra designs need permission in Ghana, so none ships (docs/DESIGN_PRINCIPLES.md).
    func testNoProtectedPatternShips() {
        for name in ["rimAdinkra", "rimCarved", "kenteBand", "kenteLine", "wood-knot"] { XCTAssertNil(UIImage(named: name), name) }
        XCTAssertNotNil(UIImage(named: "wood-riddle"))
    }
}

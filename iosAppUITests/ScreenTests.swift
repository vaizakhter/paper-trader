import XCTest

@MainActor
final class ScreenTests: XCTestCase {
  override func tearDown() async throws {
    XCUIDevice.shared.orientation = .portrait
  }

  func testN14N15ScreensHaveTheirColoursAndPassTheAudit() throws {
    let mode = try XCTUnwrap(
      ProcessInfo.processInfo.environment["APPEARANCE"], "tools/full.sh gives the mode")
    let expected = try XCTUnwrap(["dark": "0B0C0E", "light": "F2F3F5"][mode])
    let realApp: DebugScreen? = nil
    for screen in [realApp] + DebugScreen.allCases {
      for size in ["UICTContentSizeCategoryL", "UICTContentSizeCategoryAccessibilityXXXL"] {
        XCUIDevice.shared.orientation = .portrait
        let app = openedApp(showing: screen, textSize: size)
        for orientation in [UIDeviceOrientation.portrait, .landscapeLeft] {
          XCUIDevice.shared.orientation = orientation
          waitUntilSettled(app, landscape: orientation == .landscapeLeft)
          let name = "\(screen?.rawValue ?? "Home"), \(size), \(orientation.rawValue)"
          XCTAssertEqual(try edgeColours(), [expected], name)
          for text in app.staticTexts.allElementsBoundByIndex {
            XCTAssertTrue(
              app.frame.contains(text.frame), "\(name): \(text.label) is off the screen")
          }
          try app.performAccessibilityAudit()
        }
      }
    }
  }

  func testB10NoScreenSaysUSDT() {
    for screen in DebugScreen.allCases {
      let app = openedApp(showing: screen)
      let texts = app.descendants(matching: .any)
        .matching(NSPredicate(format: "label CONTAINS[c] 'USDT' OR value CONTAINS[c] 'USDT'"))
      XCTAssertEqual(texts.count, 0, screen.rawValue)
    }
  }

  func testF90PicturesOfEveryState() {
    for screen in DebugScreen.allCases {
      let app = openedApp(showing: screen)
      XCTAssertEqual(app.buttons.count, 0, screen.rawValue)
      let picture = XCTAttachment(screenshot: XCUIScreen.main.screenshot())
      picture.name = screen.rawValue
      picture.lifetime = .keepAlways
      add(picture)
    }
  }
}

import XCTest

@MainActor
final class ScreenTests: XCTestCase {
  override func tearDown() async throws {
    XCUIDevice.shared.orientation = .portrait
  }

  // One test for all of them, because opening the app takes most of the time.
  func testB10F90N14N15EveryScreenInEverySizeAndDirection() throws {
    let mode = try XCTUnwrap(
      ProcessInfo.processInfo.environment["APPEARANCE"], "tools/full.sh gives the mode")
    // The chart background in "App colours and text sizes".
    let expected = try XCTUnwrap(["dark": "0B0C0E", "light": "F2F3F5"][mode])
    let normalSize = "UICTContentSizeCategoryL"
    let realApp: DebugScreen? = nil
    for screen in [realApp] + DebugScreen.allCases {
      for size in [normalSize, "UICTContentSizeCategoryAccessibilityXXXL"] {
        XCUIDevice.shared.orientation = .portrait
        let app = openedApp(showing: screen, textSize: size)
        checkNoUSDT(in: app)
        for orientation in [UIDeviceOrientation.portrait, .landscapeLeft] {
          XCUIDevice.shared.orientation = orientation
          try waitUntilSettled(
            app, landscape: orientation == .landscapeLeft, background: expected)
          let name = "\(screen?.rawValue ?? "Home"), \(size), \(orientation.rawValue)"
          if let screen, size == normalSize, orientation == .portrait {
            takePicture(of: screen, in: app)
          }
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

  private func checkNoUSDT(in app: XCUIApplication) {
    let texts = app.descendants(matching: .any)
      .matching(NSPredicate(format: "label CONTAINS[c] 'USDT' OR value CONTAINS[c] 'USDT'"))
    XCTAssertEqual(texts.count, 0)
  }

  private func takePicture(of screen: DebugScreen, in app: XCUIApplication) {
    XCTAssertEqual(app.buttons.count, 0, screen.rawValue)
    let picture = XCTAttachment(screenshot: XCUIScreen.main.screenshot())
    picture.name = screen.rawValue
    picture.lifetime = .keepAlways
    add(picture)
  }
}

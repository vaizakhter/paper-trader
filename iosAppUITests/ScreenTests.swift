import XCTest

/// Rules that hold on every screen. The screens come from the list of the debug page, so a new
/// state in that list is tested here by itself (F-90).
@MainActor
final class ScreenTests: XCTestCase {
  override func tearDown() async throws {
    XCUIDevice.shared.orientation = .portrait
  }

  // "App colours and text sizes", N-14, N-15, F-77: the screen has the colour of the phone's
  // setting up to its edges, all text is on the screen, and Apple's audit finds no cut text, low
  // contrast or part without a name. tools/full.sh sets light and dark, and says which it is, so a
  // wrong mode is noticed.
  func testN14N15ScreensHaveTheirColoursAndPassTheAudit() throws {
    let mode = try XCTUnwrap(
      ProcessInfo.processInfo.environment["APPEARANCE"], "tools/full.sh gives the mode")
    let expected = try XCTUnwrap(["dark": "0B0C0E", "light": "F2F3F5"][mode])
    // No name is the real app, where Home has the Debug row.
    for screen in [nil] + DebugScreen.allCases {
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

  // B-10
  func testB10NoScreenSaysUSDT() {
    for screen in DebugScreen.allCases {
      let app = openedApp(showing: screen)
      let texts = app.descendants(matching: .any)
        .matching(NSPredicate(format: "label CONTAINS[c] 'USDT' OR value CONTAINS[c] 'USDT'"))
      XCTAssertEqual(texts.count, 0, screen.rawValue)
    }
  }

  // F-90: the pictures are taken by name, without the "Debug" row and "Close debug".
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

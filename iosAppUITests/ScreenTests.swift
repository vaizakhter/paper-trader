import XCTest

/// Rules that hold on every screen. The screens come from the list of the debug page, so a new
/// state in that list is tested here by itself (F-90).
@MainActor
final class ScreenTests: XCTestCase {
  override func tearDown() async throws {
    XCUIDevice.shared.orientation = .portrait
  }

  // "App colours and text sizes", N-14, N-15, F-77: the screen has the colour of the phone's
  // setting, and Apple's audit finds no cut text, low contrast or part without a name.
  // tools/full.sh runs this in light and in dark. A test cannot switch by itself, because on
  // iOS 27.2 an app keeps the setting that the simulator had when the test started.
  func testN14N15ScreensHaveTheirColoursAndPassTheAudit() throws {
    let expected = XCUIDevice.shared.appearance == .dark ? "0B0C0E" : "F2F3F5"
    // No name is the real app, where Home has the Debug row.
    for screen in [nil] + DebugScreen.allCases {
      for size in ["UICTContentSizeCategoryL", "UICTContentSizeCategoryAccessibilityXXXL"] {
        XCUIDevice.shared.orientation = .portrait
        let app = openedApp(showing: screen, textSize: size)
        XCTAssertEqual(try edgeColour(of: app), expected, screen?.rawValue ?? "Home")
        for orientation in [UIDeviceOrientation.portrait, .landscapeLeft] {
          XCUIDevice.shared.orientation = orientation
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
      let picture = XCTAttachment(screenshot: app.screenshot())
      picture.name = screen.rawValue
      picture.lifetime = .keepAlways
      add(picture)
    }
  }
}

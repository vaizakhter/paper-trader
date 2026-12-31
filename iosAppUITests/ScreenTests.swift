import XCTest

/// Rules that hold on every screen. Later features add their screens here.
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
    for size in ["UICTContentSizeCategoryL", "UICTContentSizeCategoryAccessibilityXXXL"] {
      XCUIDevice.shared.orientation = .portrait
      let app = opened(textSize: size)
      XCTAssertEqual(try cornerColour(of: app), expected)
      for orientation in [UIDeviceOrientation.portrait, .landscapeLeft] {
        XCUIDevice.shared.orientation = orientation
        try app.performAccessibilityAudit()
      }
    }
  }

  // B-10
  func testB10NoScreenSaysUSDT() {
    let app = opened()
    let texts = app.descendants(matching: .any)
      .matching(NSPredicate(format: "label CONTAINS[c] 'USDT' OR value CONTAINS[c] 'USDT'"))
    XCTAssertEqual(texts.count, 0)
  }

  private func opened(textSize: String = "UICTContentSizeCategoryL") -> XCUIApplication {
    let app = XCUIApplication()
    app.launchArguments = ["-UIPreferredContentSizeCategoryName", textSize]
    app.launch()
    XCTAssertTrue(app.staticTexts["sample"].waitForExistence(timeout: 20))
    return app
  }

  /// The colour of one point at the edge of the screen, inside the side margin.
  private func cornerColour(of app: XCUIApplication) throws -> String {
    let image = try XCTUnwrap(app.screenshot().image.cgImage)
    let spot = CGRect(x: 4, y: image.height / 3, width: 1, height: 1)
    let pixel = try XCTUnwrap(image.cropping(to: spot))
    var bytes = [UInt8](repeating: 0, count: 4)
    let space = try XCTUnwrap(CGColorSpace(name: CGColorSpace.sRGB))
    let context = try XCTUnwrap(
      CGContext(
        data: &bytes, width: 1, height: 1, bitsPerComponent: 8, bytesPerRow: 4, space: space,
        bitmapInfo: CGImageAlphaInfo.premultipliedLast.rawValue))
    context.draw(pixel, in: CGRect(x: 0, y: 0, width: 1, height: 1))
    return bytes.prefix(3).map { String(format: "%02X", $0) }.joined()
  }
}

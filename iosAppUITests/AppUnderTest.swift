import XCTest

/// What more than one test class does with the app.
@MainActor
extension XCTestCase {
  /// Opens the real app, or one state of the debug page's list.
  func openedApp(
    showing screen: DebugScreen? = nil, textSize: String = "UICTContentSizeCategoryL"
  ) -> XCUIApplication {
    let app = XCUIApplication()
    app.launchArguments = ["-UIPreferredContentSizeCategoryName", textSize]
    if let screen {
      app.launchArguments += ["-\(DebugScreen.launchArgument)", screen.rawValue]
    }
    app.launch()
    XCTAssertTrue(app.staticTexts["sample"].waitForExistence(timeout: 20))
    return app
  }

  /// How often the database that is open now was opened.
  func openings(in app: XCUIApplication) throws -> Int {
    let text = app.staticTexts["sample"]
    let opened = NSPredicate(format: "label BEGINSWITH 'Opened: '")
    wait(for: [expectation(for: opened, evaluatedWith: text)], timeout: 20)
    return try XCTUnwrap(Int(text.label.dropFirst("Opened: ".count)))
  }

  /// The colour of one point at the edge of the screen, inside the side margin.
  func edgeColour(of app: XCUIApplication) throws -> String {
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

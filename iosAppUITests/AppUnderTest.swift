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

  /// Waits until the window has turned and two pictures in a row are the same.
  func waitUntilSettled(_ app: XCUIApplication, landscape: Bool) {
    let end = Date(timeIntervalSinceNow: 20)
    var last = XCUIScreen.main.screenshot().pngRepresentation
    while Date() < end {
      let next = XCUIScreen.main.screenshot().pngRepresentation
      if (app.frame.width > app.frame.height) == landscape && next == last { return }
      last = next
    }
    XCTFail("The screen did not come to rest")
  }

  /// The colours at the corners of the screen and in the middle of its two sides. A background that
  /// stops at the safe area leaves another colour there. It is a picture of the whole screen, because
  /// the picture of only the app is wrong in landscape on iOS 27.2.
  func edgeColours() throws -> Set<String> {
    let image = try XCTUnwrap(XCUIScreen.main.screenshot().image.cgImage)
    let (right, bottom) = (image.width - 5, image.height - 5)
    let points = [4, right].flatMap { x in [4, image.height / 2, bottom].map { (x, $0) } }
    return Set(try points.map { try colour(of: image, x: $0.0, y: $0.1) })
  }

  private func colour(of image: CGImage, x: Int, y: Int) throws -> String {
    let pixel = try XCTUnwrap(image.cropping(to: CGRect(x: x, y: y, width: 1, height: 1)))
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

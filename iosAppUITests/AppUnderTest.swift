import XCTest

@MainActor
extension XCTestCase {
  func openedApp(
    showing screen: DebugScreen? = nil, textSize: String = "UICTContentSizeCategoryL"
  ) -> XCUIApplication {
    let app = XCUIApplication()
    app.launchArguments = ["-UIPreferredContentSizeCategoryName", textSize]
    if let screen {
      app.launchArguments += ["-\(DebugScreen.launchArgument)", screen.rawValue]
    }
    app.launch()
    // A wait takes a second even when the text is there already, so look first.
    let sample = app.staticTexts["sample"]
    XCTAssertTrue(sample.exists || sample.waitForExistence(timeout: 20))
    return app
  }

  func openings(in app: XCUIApplication) throws -> Int {
    let text = app.staticTexts["sample"]
    if !text.label.hasPrefix("Opened: ") {
      let opened = NSPredicate(format: "label BEGINSWITH 'Opened: '")
      wait(for: [expectation(for: opened, evaluatedWith: text)], timeout: 20)
    }
    return try XCTUnwrap(Int(text.label.dropFirst("Opened: ".count)))
  }

  /// Right after turning an iPad, the audit once found low contrast that was not there, and once the
  /// edges were still black in two pictures in a row.
  func waitUntilSettled(_ app: XCUIApplication, landscape: Bool, background: String) throws {
    let end = Date(timeIntervalSinceNow: 20)
    var last = XCUIScreen.main.screenshot().pngRepresentation
    while Date() < end {
      let next = XCUIScreen.main.screenshot().pngRepresentation
      let hasTurned = (app.frame.width > app.frame.height) == landscape
      if try hasTurned && next == last && edgeColours() == [background] { return }
      last = next
    }
    XCTFail("The screen did not come to rest")
  }

  /// On iOS 27.2, app.screenshot() is cropped wrongly in landscape.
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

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
    let title = app.staticTexts["Practice portfolio"]
    XCTAssertTrue(title.exists || title.waitForExistence(timeout: 20))
    return app
  }

  /// The texts behind a sheet are still in the tree, but nobody can touch them.
  func showsInFront(_ text: String, in app: XCUIApplication) -> Bool {
    app.staticTexts.matching(NSPredicate(format: "label == %@", text))
      .allElementsBoundByIndex.contains(where: \.isHittable)
  }

  func openDebugPage(in app: XCUIApplication) {
    app.buttons["Debug"].tap()
    XCTAssertTrue(app.switches["Dark"].waitForExistence(timeout: 5))
  }

  func switchScenarios(in app: XCUIApplication) {
    let row = app.switches["Use scenarios"]
    scroll(to: row, in: app)
    row.switches.firstMatch.tap()
  }

  func chooseDatabase(_ choice: String, in app: XCUIApplication) {
    let row = app.buttons.matching(NSPredicate(format: "label BEGINSWITH 'Database'")).firstMatch
    scroll(to: row, in: app)
    row.tap()
    app.buttons[choice].tap()
  }

  /// A list has only the rows near the screen in its tree.
  func scroll(to row: XCUIElement, in app: XCUIApplication) {
    for _ in 0..<5 where !(row.exists && row.isHittable) { app.swipeUp() }
  }

  /// Right after turning an iPad, the audit once found low contrast that was not there, and once the
  /// edges were still black in two pictures in a row.
  func waitUntilSettled(
    _ app: XCUIApplication, landscape: Bool, background: String?, isMoving: Bool = false
  ) throws {
    let end = Date(timeIntervalSinceNow: 20)
    var last = XCUIScreen.main.screenshot().pngRepresentation
    while Date() < end {
      let next = XCUIScreen.main.screenshot().pngRepresentation
      let hasTurned = (app.frame.width > app.frame.height) == landscape
      let edges = try edgeColours()
      // A page that scrolls can have a letter at the edge, so the background need not be alone.
      let isRight = background.map { edges.contains($0) && !edges.contains("000000") } ?? true
      if hasTurned && (isMoving || next == last) && isRight { return }
      last = next
    }
    add(XCTAttachment(screenshot: XCUIScreen.main.screenshot()))
    XCTFail("The screen did not come to rest: \(try edgeColours())")
  }

  /// On iOS 27.2, app.screenshot() is cropped wrongly in landscape.
  func edgeColours() throws -> Set<String> {
    let image = try XCTUnwrap(XCUIScreen.main.screenshot().image.cgImage)
    let (right, bottom) = (image.width - 5, image.height - 5)
    let points = [4, right].flatMap { x in [4, image.height / 2, bottom].map { (x, $0) } }
    return Set(try points.map { try colour(of: image, x: $0.0, y: $0.1) })
  }

  func colours(of element: XCUIElement) throws -> Set<String> {
    let image = try XCTUnwrap(element.screenshot().image.cgImage)
    let pixels = try pixels(of: image, width: image.width, height: image.height)
    return Set(pixels.map(hex))
  }

  func pixels(of image: CGImage, width: Int, height: Int) throws -> [UInt32] {
    var pixels = [UInt32](repeating: 0, count: width * height)
    let space = try XCTUnwrap(CGColorSpace(name: CGColorSpace.sRGB))
    let context = try XCTUnwrap(
      CGContext(
        data: &pixels, width: width, height: height, bitsPerComponent: 8, bytesPerRow: 4 * width,
        space: space, bitmapInfo: CGImageAlphaInfo.premultipliedLast.rawValue))
    context.draw(image, in: CGRect(x: 0, y: 0, width: width, height: height))
    return pixels
  }

  private func colour(of image: CGImage, x: Int, y: Int) throws -> String {
    let pixel = try XCTUnwrap(image.cropping(to: CGRect(x: x, y: y, width: 1, height: 1)))
    return hex(try pixels(of: pixel, width: 1, height: 1)[0])
  }

  private func hex(_ pixel: UInt32) -> String {
    withUnsafeBytes(of: pixel) { bytes in
      bytes.prefix(3).map { String(format: "%02X", $0) }.joined()
    }
  }
}

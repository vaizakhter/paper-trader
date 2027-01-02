import XCTest

extension DebugScreen {
  var isDetails: Bool { [.historyFilledDetails, .historyNotFilledDetails].contains(self) }
  var isHome: Bool { !isBitcoin && !isHistory }
}

@MainActor
extension XCTestCase {
  func openedApp(
    showing screen: DebugScreen? = nil, textSize: String = "UICTContentSizeCategoryL"
  ) -> XCUIApplication {
    // A run that was stopped can leave the simulator turned, and then a swipe skips rows of a list.
    XCUIDevice.shared.orientation = .portrait
    let app = XCUIApplication()
    app.launchArguments = ["-UIPreferredContentSizeCategoryName", textSize]
    if let screen {
      app.launchArguments += ["-\(DebugScreen.launchArgument)", screen.rawValue]
    }
    app.launch()
    // A wait takes a second even when the text is there already, so look first.
    let title = app.staticTexts[
      screen?.isBitcoin == true
        ? SpokenWords.market : screen?.isHistory == true ? "Order history" : "Practice portfolio"]
    XCTAssertTrue(title.exists || title.waitForExistence(timeout: 20))
    return app
  }

  /// The texts behind a sheet are still in the tree, but nobody can touch them.
  func showsInFront(_ text: String, in app: XCUIApplication) -> Bool {
    app.staticTexts.matching(NSPredicate(format: "label == %@", text))
      .allElementsBoundByIndex.contains(where: \.isHittable)
  }

  /// The pad exists at once but slides up a moment later, with the sheet. A tap before that lands
  /// where a button was.
  func settle(_ app: XCUIApplication) {
    let pad = app.keyboards.firstMatch
    let close = app.buttons["Close"]
    var top = close.frame.minY
    for _ in 0..<40 {
      _ = app.staticTexts["nothing here"].waitForExistence(timeout: 0.3)
      let isUp = !pad.exists || pad.frame.minY < app.frame.height
      if isUp && close.frame.minY == top { return }
      top = close.frame.minY
    }
    XCTFail("The sheet keeps moving")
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

  func chooseSaving(_ choice: String, in app: XCUIApplication) {
    let row = app.buttons.matching(NSPredicate(format: "label BEGINSWITH 'Saving an order'"))
      .firstMatch
    scroll(to: row, in: app)
    row.tap()
    app.buttons[choice].tap()
  }

  /// Only on the simulator can a test reach the files of the app.
  func appFolder() throws -> URL {
    let files = FileManager.default
    let apps = URL(filePath: NSHomeDirectory()).deletingLastPathComponent()
    let bundle = "io.github.vaizakhter.papertrader.debug"
    let folder = try files.contentsOfDirectory(at: apps, includingPropertiesForKeys: nil).first {
      let about = $0.appending(path: ".com.apple.mobile_container_manager.metadata.plist")
      return NSDictionary(contentsOf: about)?["MCMMetadataIdentifier"] as? String == bundle
    }
    return try XCTUnwrap(folder).appending(path: "Library/Application Support")
  }

  /// Each save changes the wal file (F-27).
  func timeOfSave(in file: String) throws -> Date {
    let path = try appFolder().appending(path: "\(file)-wal").path(percentEncoded: false)
    let time = try FileManager.default.attributesOfItem(atPath: path)[.modificationDate]
    return try XCTUnwrap(time as? Date)
  }

  /// A list has only the rows near the screen in its tree.
  func scroll(to row: XCUIElement, in app: XCUIApplication) {
    for _ in 0..<10 where !(row.exists && row.isHittable) { app.swipeUp() }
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
      let isRight = background.map { edges == [$0] } ?? true
      if hasTurned && (isMoving || next == last) && isRight { return }
      last = next
    }
    add(XCTAttachment(screenshot: XCUIScreen.main.screenshot()))
    XCTFail("The screen did not come to rest: \(try edgeColours())")
  }

  /// On iOS 27.2, app.screenshot() is cropped wrongly in landscape.
  func edgeColours() throws -> Set<String> {
    let screenshot = XCUIScreen.main.screenshot().image
    let image = try XCTUnwrap(screenshot.cgImage)
    let (right, bottom) = (image.width - 5, image.height - 5)
    let corners = [(4, 4), (4, bottom), (right, 4), (right, bottom)]
    // The pixels stay in portrait when the screen turns. On a page that scrolls, only the left and
    // right edges never have a letter.
    let isTurned = screenshot.size.width > screenshot.size.height
    let middles =
      isTurned
      ? [(image.width / 2, 4), (image.width / 2, bottom)]
      : [(4, image.height / 2), (right, image.height / 2)]
    let points = corners + middles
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

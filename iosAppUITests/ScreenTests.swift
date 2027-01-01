import XCTest

@MainActor
final class ScreenTests: XCTestCase {
  private let normalSize = "UICTContentSizeCategoryL"

  override func tearDown() async throws {
    XCUIDevice.shared.orientation = .portrait
  }

  // One test for all of them, because opening the app takes most of the time.
  func testB10F90N14N15EveryScreenInEverySizeAndDirection() throws {
    for size in [normalSize, "UICTContentSizeCategoryAccessibilityXXXL"] {
      try check(nil, in: openedApp(textSize: size), size: size)
      let app = openedApp(showing: DebugScreen.allCases[0], textSize: size)
      for screen in DebugScreen.allCases {
        if screen != DebugScreen.allCases[0] { goToNextScreen(in: app) }
        if size == normalSize || hasOwnLayout(screen) {
          try check(screen, in: app, size: size)
        }
        if screen == .question { app.alerts.buttons["Cancel"].tap() }
      }
    }
  }

  /// Without a name, it is the real app.
  private func check(_ screen: DebugScreen?, in app: XCUIApplication, size: String) throws {
    let mode = try XCTUnwrap(
      ProcessInfo.processInfo.environment["APPEARANCE"], "tools/full.sh gives the mode")
    // The chart background in "App colours and text sizes".
    let expected = try XCTUnwrap(["dark": "0B0C0E", "light": "F2F3F5"][mode])
    checkNoUSDT(in: app)
    for orientation in hasOwnLayout(screen)
      ? [UIDeviceOrientation.portrait, .landscapeLeft] : [.portrait]
    {
      XCUIDevice.shared.orientation = orientation
      // The system's alert makes everything behind it darker.
      let background = screen == .question ? nil : expected
      try waitUntilSettled(
        app, landscape: orientation == .landscapeLeft, background: background,
        isMoving: screen == nil)
      let name = "\(screen?.rawValue ?? "Home"), \(size), \(orientation.rawValue)"
      if let screen, size == normalSize, orientation == .portrait {
        try checkPicture(of: screen, mode: mode, in: app)
      }
      // The page scrolls up and down when it does not fit, and never sideways.
      for text in app.staticTexts.allElementsBoundByIndex {
        XCTAssertTrue(
          text.frame.minX >= 0 && text.frame.maxX <= app.frame.width,
          "\(name): \(text.label) is off the screen")
      }
      try app.performAccessibilityAudit { self.isAllowed($0, on: screen) }
    }
    XCUIDevice.shared.orientation = .portrait
  }

  /// The other states have the same layout, only with other values.
  private func hasOwnLayout(_ screen: DebugScreen?) -> Bool {
    [nil, .inProfit, .notLive, .opening, .cannotOpen].contains(screen)
  }

  private func goToNextScreen(in app: XCUIApplication) {
    let before = app.staticTexts.allElementsBoundByIndex.map(\.label)
    // No button is in the margin.
    app.coordinate(withNormalizedOffset: CGVector(dx: 0.01, dy: 0.5)).doubleTap()
    XCTAssertNotEqual(app.staticTexts.allElementsBoundByIndex.map(\.label), before)
  }

  /// VoiceOver gets its words in part 2 of this feature (F-80), and until then it reads an amount
  /// without its name. The text of the question is drawn by iOS, in its own sizes.
  private func isAllowed(_ issue: XCUIAccessibilityAuditIssue, on screen: DebugScreen?) -> Bool {
    switch issue.auditType {
    case .sufficientElementDescription: issue.element?.label.hasPrefix("$") == true
    case .dynamicType: screen == .question
    default: false
    }
  }

  private func checkNoUSDT(in app: XCUIApplication) {
    let texts = app.descendants(matching: .any)
      .matching(NSPredicate(format: "label CONTAINS[c] 'USDT' OR value CONTAINS[c] 'USDT'"))
    XCTAssertEqual(texts.count, 0)
  }

  private func checkPicture(
    of screen: DebugScreen, mode: String, in app: XCUIApplication
  ) throws {
    XCTAssertFalse(app.buttons["Debug"].exists || app.buttons["Close debug"].exists)
    let fileName = "\(screen.rawValue)-\(mode).png"
      .lowercased().replacingOccurrences(of: ", ", with: "-")
      .replacingOccurrences(of: " ", with: "-")
    let picture = try halfSizePicture(of: app)
    let attachment = XCTAttachment(
      data: try XCTUnwrap(picture.pngData()), uniformTypeIdentifier: "public.png")
    attachment.name = fileName
    attachment.lifetime = .keepAlways
    add(attachment)

    // The approved pictures of this part are from the iPhone 17e only (R-18).
    guard app.frame.size == CGSize(width: 390, height: 844) else { return }
    let file = URL(filePath: #filePath).deletingLastPathComponent()
      .appending(path: "../screenshots/home/\(fileName)")
    guard let approved = UIImage(contentsOfFile: file.path(percentEncoded: false)) else {
      return XCTFail("There is no approved picture \(fileName)")
    }
    let share = try shareOfDifferentPixels(picture, approved)
    XCTAssertLessThanOrEqual(share, 0.001, "\(fileName) differs from the approved picture")
  }

  /// Saved at 2 pixels per point (R-18).
  private func halfSizePicture(of app: XCUIApplication) throws -> UIImage {
    let format = UIGraphicsImageRendererFormat()
    format.scale = 2
    format.opaque = true
    format.preferredRange = .standard
    let image = XCUIScreen.main.screenshot().image
    return UIGraphicsImageRenderer(size: app.frame.size, format: format).image { _ in
      image.draw(in: CGRect(origin: .zero, size: app.frame.size))
    }
  }

  /// iOS draws the clock at the top and the home bar at the bottom, and both change by themselves.
  private func shareOfDifferentPixels(_ one: UIImage, _ other: UIImage) throws -> Double {
    let images = try [one, other].map { try XCTUnwrap($0.cgImage) }
    let (width, height) = (images[0].width, images[0].height)
    guard images[1].width == width, images[1].height == height else { return 1 }
    let pixels = try images.map { try self.pixels(of: $0, width: width, height: height) }
    let (statusBar, homeBar) = (47 * 2, 34 * 2)
    let compared = statusBar * width..<(height - homeBar) * width
    return Double(compared.filter { pixels[0][$0] != pixels[1][$0] }.count) / Double(compared.count)
  }
}

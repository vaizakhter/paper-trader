import XCTest

/// The debug page by hand, the way a tester uses it.
@MainActor
final class DebugPageTests: XCTestCase {
  // F-88
  func testF88DebugRowIsLastOnHomeAndOpensTheList() {
    let app = openedApp()

    let row = app.buttons["Debug"]
    XCTAssertGreaterThan(row.frame.minY, app.staticTexts["sample"].frame.maxY)
    openPage(in: app)

    XCTAssertTrue(app.staticTexts["Screens"].exists)
    XCTAssertTrue(app.staticTexts["Scenarios"].exists)
  }

  // F-89, F-90 and "States listed in Screens": every state is in the list under its name, opens,
  // and "Close debug" goes back to the list.
  func testF89EveryStateOpensAndClosesAgain() {
    let app = openedApp()
    openPage(in: app)

    for screen in DebugScreen.allCases {
      app.buttons[screen.rawValue].tap()
      let close = app.buttons["Close debug"]
      XCTAssertTrue(close.waitForExistence(timeout: 5), screen.rawValue)
      XCTAssertTrue(
        inFront("sample", in: app).contains { $0.label == exampleText(of: screen) }, screen.rawValue
      )
      XCTAssertLessThan(close.frame.midX, app.frame.midX)
      XCTAssertGreaterThan(close.frame.minY, app.frame.height * 0.8)
      close.tap()
      XCTAssertTrue(app.buttons[screen.rawValue].waitForExistence(timeout: 5))
    }
  }

  // F-89: the switch decides, and not the phone, so both values are tried.
  func testF89LightAndDarkApplyToTheOpenedScreen() throws {
    let app = openedApp()
    openPage(in: app)

    for (choice, colour) in [("Dark", "0B0C0E"), ("Light", "F2F3F5"), ("Dark", "0B0C0E")] {
      app.buttons[choice].tap()
      app.buttons[DebugScreen.sampleOpened.rawValue].tap()
      let close = app.buttons["Close debug"]
      XCTAssertTrue(close.waitForExistence(timeout: 5))
      XCTAssertEqual(try edgeColours(), [colour], choice)
      close.tap()
    }
  }

  // F-89: an example runs no logic and no database, so the real app counts no opening for it.
  func testF89AnExampleDoesNotOpenTheDatabase() throws {
    let before = try openings(in: openedApp())
    _ = openedApp(showing: .sampleOpened)
    let after = try openings(in: openedApp())

    XCTAssertEqual(after, before + 1)
  }

  // F-91: the fake is only the database. The app itself finds out that it does not open.
  // "Choices listed in Scenarios": the first choice is the default.
  func testF91DatabaseThatDoesNotOpen() {
    let app = openedApp()
    openPage(in: app)
    XCTAssertTrue(app.buttons["Database, Opens"].exists)

    chooseDatabase("Does not open", in: app)
    switchScenarios(in: app)
    waitForSample("Could not open", in: app)

    openPage(in: app)
    chooseDatabase("Opens", in: app)
    waitForSample("Opened: ", in: app)
  }

  // F-92: both files count their own openings. With one file, the numbers would go on together.
  func testF92ScenariosHaveTheirOwnDatabase() throws {
    let app = openedApp()
    let real = try openings(in: app)

    let debug = try openingsAfterSwitch(in: app)
    XCTAssertEqual(try openingsAfterSwitch(in: app), real + 1)
    XCTAssertEqual(try openingsAfterSwitch(in: app), debug + 1)
    XCTAssertEqual(try openingsAfterSwitch(in: app), real + 2)
  }

  // F-93
  func testF93LabelShowsWhileScenariosAreOnAndARestartTurnsThemOff() {
    let app = openedApp()
    XCTAssertFalse(showsDebugLabel(app))

    openPage(in: app)
    switchScenarios(in: app)
    waitForSample("Opened: ", in: app)
    XCTAssertTrue(showsDebugLabel(app), "Home")
    openPage(in: app)
    XCTAssertTrue(showsDebugLabel(app), "debug page")
    app.buttons[DebugScreen.sampleOpened.rawValue].tap()
    XCTAssertTrue(app.buttons["Close debug"].waitForExistence(timeout: 5))
    XCTAssertTrue(showsDebugLabel(app), "example")

    app.terminate()
    let again = openedApp()
    XCTAssertFalse(showsDebugLabel(again))
    openPage(in: again)
    XCTAssertEqual(again.switches["Use scenarios"].value as? String, "0")
  }

  private func openPage(in app: XCUIApplication) {
    app.buttons["Debug"].tap()
    XCTAssertTrue(app.switches["Use scenarios"].waitForExistence(timeout: 5))
  }

  private func switchScenarios(in app: XCUIApplication) {
    app.switches["Use scenarios"].switches.firstMatch.tap()
  }

  private func chooseDatabase(_ choice: String, in app: XCUIApplication) {
    app.buttons.matching(NSPredicate(format: "label BEGINSWITH 'Database'")).firstMatch.tap()
    app.buttons[choice].tap()
  }

  private func openingsAfterSwitch(in app: XCUIApplication) throws -> Int {
    let wasOn = showsDebugLabel(app)
    openPage(in: app)
    switchScenarios(in: app)
    XCTAssertTrue(app.switches["Use scenarios"].waitForNonExistence(timeout: 5))
    XCTAssertNotEqual(showsDebugLabel(app), wasOn)
    return try openings(in: app)
  }

  private func showsDebugLabel(_ app: XCUIApplication) -> Bool {
    inFront("debugLabel", in: app).contains {
      $0.label == "Debug" && $0.frame.maxY < app.frame.height * 0.2
    }
  }

  /// The texts on the screen in front. Those of the screens behind it cannot be touched.
  private func inFront(_ identifier: String, in app: XCUIApplication) -> [XCUIElement] {
    app.staticTexts.matching(identifier: identifier).allElementsBoundByIndex.filter(\.isHittable)
  }

  private func waitForSample(_ start: String, in app: XCUIApplication) {
    let right = NSPredicate(format: "label BEGINSWITH %@", start)
    wait(for: [expectation(for: right, evaluatedWith: app.staticTexts["sample"])], timeout: 20)
  }

  /// What the sample screen says in each state. There is no spec for these words.
  private func exampleText(of screen: DebugScreen) -> String {
    switch screen {
    case .sampleOpening: "Opening"
    case .sampleFailed: "Could not open"
    case .sampleOpened: "Opened: 3"
    }
  }
}

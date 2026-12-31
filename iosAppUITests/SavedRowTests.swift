import XCTest

final class SavedRowTests: XCTestCase {
  @MainActor
  func testK15OpeningAgainCountsOneMore() throws {
    let first = try openings(in: openedApp())
    let second = try openings(in: openedApp())

    XCTAssertEqual(second, first + 1)
  }
}

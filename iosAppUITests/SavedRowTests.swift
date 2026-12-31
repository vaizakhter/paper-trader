import XCTest

final class SavedRowTests: XCTestCase {
  // K-15: the row saved at the first opening is still there at the second.
  @MainActor
  func testK15OpeningAgainCountsOneMore() throws {
    let first = try openings(in: openedApp())
    let second = try openings(in: openedApp())

    XCTAssertEqual(second, first + 1)
  }
}

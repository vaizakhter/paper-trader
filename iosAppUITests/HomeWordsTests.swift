import XCTest

/// The expected words come from "Home layout", F-75, F-26 and "Exact words for data problems".
final class HomeWordsTests: XCTestCase {
  func testF86F73F75F26HomeHasItsWords() {
    XCTAssertEqual(HomeWords.title, "Practice portfolio")
    XCTAssertEqual(
      [HomeWords.usd, HomeWords.btc, HomeWords.market], ["US dollars", "Bitcoin", "BTC/USD"])
    XCTAssertEqual([HomeWords.up, HomeWords.down], ["▲", "▼"])
    XCTAssertEqual(HomeWords.sinceStart("$9.73"), "$9.73 since start")
    XCTAssertEqual(HomeWords.asOf("14:32"), "as of 14:32")
  }

  func testF94F95DataProblemsHaveTheirExactWords() {
    XCTAssertEqual(DataProblemText.cannotOpen.title, "Couldn’t open your data")
    XCTAssertEqual(DataProblemText.doesNotMatch.title, "Let’s check your data")
    XCTAssertEqual(DataProblemWords.nothingDeleted, "Nothing was deleted.")
    XCTAssertEqual(DataProblemWords.tryAgain, "Try again")
    XCTAssertEqual(DataProblemWords.startFresh, "Start fresh")
    XCTAssertEqual(DataProblemWords.question("$10,000"), "Start again with $10,000?")
    XCTAssertEqual(DataProblemWords.question("$10.000"), "Start again with $10.000?")
    XCTAssertEqual(DataProblemWords.oldDataIsKept, "Your old data is kept on this phone.")
    XCTAssertEqual(DataProblemWords.cancel, "Cancel")
  }

  func testF80AmountsAreReadAsWords() {
    XCTAssertEqual(SpokenWords.usd("10,009", cents: "73"), "10,009 dollars 73")
    XCTAssertEqual(SpokenWords.usd("9,500"), "9,500 dollars")
    XCTAssertEqual(SpokenWords.usd("1", cents: "05"), "1 dollar 05")
  }
}

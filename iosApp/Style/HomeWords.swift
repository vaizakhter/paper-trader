enum HomeWords {
  static let title = "Practice portfolio"
  static let usd = "US dollars"
  static let btc = "Bitcoin"
  static let market = "BTC/USD"
  static let up = "▲"
  static let down = "▼"

  static func sinceStart(_ amount: String) -> String { "\(amount) since start" }
  static func asOf(_ time: String) -> String { "as of \(time)" }
}

enum DataProblemWords {
  static let nothingDeleted = "Nothing was deleted."
  static let tryAgain = "Try again"
  static let startFresh = "Start fresh"
  static let question = "Start again with $10,000?"
  static let oldDataIsKept = "Your old data is kept on this phone."
  static let cancel = "Cancel"
}

/// The screen tests are built with this folder too, and they cannot import `Shared`.
enum DataProblemText {
  case cannotOpen
  case doesNotMatch

  var title: String {
    switch self {
    case .cannotOpen: "Couldn’t open your data"
    case .doesNotMatch: "Let’s check your data"
    }
  }
}

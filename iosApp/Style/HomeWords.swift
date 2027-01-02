enum HomeWords {
  static let title = "Practice portfolio"
  static let usd = "US dollars"
  static let btc = "Bitcoin"
  static let market = "BTC/USD"
  static let noPrice = "--"
  static let up = "▲"
  static let down = "▼"

  static func sinceStart(_ amount: String) -> String { "\(amount) since start" }
  static func asOf(_ time: String) -> String { "as of \(time)" }
}

/// The words of VoiceOver (F-80).
enum SpokenWords {
  static let market = "BTC USD"

  static func usd(_ dollars: String, cents: String? = nil) -> String {
    let whole = "\(dollars) \(dollars == "1" ? "dollar" : "dollars")"
    return cents.map { "\(whole) \($0)" } ?? whole
  }

  static func up(_ amount: String) -> String { "up \(HomeWords.sinceStart(amount))" }
  static func down(_ amount: String) -> String { "down \(HomeWords.sinceStart(amount))" }

  static func item(_ parts: String?...) -> String {
    parts.compactMap { $0 }.joined(separator: ", ")
  }
}

enum DataProblemWords {
  static let nothingDeleted = "Nothing was deleted."
  static let tryAgain = "Try again"
  static let startFresh = "Start fresh"
  static func question(_ amount: String) -> String { "Start again with \(amount)?" }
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

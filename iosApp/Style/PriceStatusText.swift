import SwiftUI

/// The screen tests are built with this folder too, and they cannot import `Shared`.
enum PriceStatusText {
  case connecting
  case live
  case waiting
  case reconnecting
  case offline
  case busy(retryTime: String)

  var word: String {
    switch self {
    case .connecting: "Connecting"
    case .live: "Live"
    case .waiting: "Waiting"
    case .reconnecting: "Reconnecting"
    case .offline: "Offline"
    case .busy(let retryTime): "Retry \(retryTime)"
    }
  }

  var spoken: String { word.prefix(1).lowercased() + word.dropFirst() }

  var message: String? {
    switch self {
    case .live: nil
    case .connecting, .waiting, .reconnecting: "Getting the live price…"
    case .offline: "Offline. Trading paused."
    case .busy(let retryTime): "Price service busy. Retrying at \(retryTime)"
    }
  }

  var colour: Color {
    switch self {
    case .live: .buy
    case .connecting, .waiting, .reconnecting, .offline, .busy: .waiting
    }
  }
}

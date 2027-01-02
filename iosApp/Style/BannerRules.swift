/// "Banner words and times": when a banner leaves by itself and when a swipe leaves it.
enum BannerKind: CaseIterable {
  case filledBuy
  case filledSell
  case notFilled
  case unknown
}

enum BannerRules {
  static func autoLeaves(_ kind: BannerKind, isLive: Bool, voiceOver: Bool) -> Bool {
    guard isLive, !voiceOver else { return false }
    switch kind {
    case .filledBuy, .filledSell: return true
    case .notFilled, .unknown: return false
    }
  }

  static func swipeLeaves(_ kind: BannerKind) -> Bool {
    switch kind {
    case .filledBuy, .filledSell, .notFilled: return true
    case .unknown: return false
    }
  }
}

import SwiftUI

enum Motion {
  static let ticketOpen = Animation.easeOut(duration: 0.48)
  static let ticketClose = Animation.easeOut(duration: 0.28)
  static let highlight = Animation.easeOut(duration: 0.28)
  static let step = Animation.easeOut(duration: 0.32)
  static let priceArrow = Animation.easeOut(duration: 0.3)
  static let warning = Animation.easeOut(duration: 0.22)
  static let warningRise: CGFloat = 12
  static let failure = Animation.easeOut(duration: 0.35)
  static let receipt = Animation.easeOut(duration: 0.85)
  static let receiptCircle = Animation.spring(response: 0.32, dampingFraction: 0.6)
  static let receiptRing = Animation.easeOut(duration: 0.5)
  static let receiptTick = Animation.easeOut(duration: 0.25).delay(0.12)
  static var asymmetricConfirm: AnyTransition {
    .asymmetric(insertion: .move(edge: .trailing).combined(with: .opacity), removal: .opacity)
  }
  static let spinner = Animation.linear(duration: 0.8).repeatForever(autoreverses: false)
  static let placingDelay = Duration.milliseconds(300)
  static let filter = Animation.easeOut(duration: 0.2)
  static let historyCard = Animation.easeOut(duration: 0.3)
  static let banner = Animation.easeOut(duration: 0.3)
  static let bannerStay = Duration.seconds(4)

  static func receiptRise(_ step: Int) -> Animation {
    .easeOut(duration: 0.2).delay(0.35 + Double(step) * 0.15)
  }
}

import SwiftUI

enum Motion {
  static let ticketOpen = Animation.easeOut(duration: 0.48)
  static let ticketClose = Animation.easeOut(duration: 0.28)
  static let highlight = Animation.easeOut(duration: 0.28)
  static let step = Animation.easeOut(duration: 0.32)
  static let warning = Animation.easeOut(duration: 0.22)
  static let warningRise: CGFloat = 12
  static var asymmetricConfirm: AnyTransition {
    .asymmetric(insertion: .move(edge: .trailing).combined(with: .opacity), removal: .opacity)
  }
  static let spinner = Animation.linear(duration: 0.8).repeatForever(autoreverses: false)
  static let placingDelay = Duration.milliseconds(300)
  static let banner = Animation.easeOut(duration: 0.3)
  static let bannerStay = Duration.seconds(4)
}

import Shared
import SwiftUI

extension OrderBanner {
  var kind: BannerKind {
    if isFilled { return side == .buy ? .filledBuy : .filledSell }
    guard let problem else { return .notFilled }
    switch problem {
    case .notSure: return .unknown
    case .short, .underMinimum, .tooSmall, .priceNotLive, .saveFailed: return .notFilled
    }
  }

  var title: String {
    if isFilled { return side == .buy ? OrderWords.buyFilled : OrderWords.sellFilled }
    guard let problem else { return "" }
    switch problem {
    case .short, .underMinimum, .tooSmall: return OrderWords.priceJustMoved
    case .priceNotLive: return OrderWords.connectionDropped
    case .saveFailed: return OrderWords.orderFailed
    case .notSure: return OrderWords.checkOrder
    }
  }

  var line: String {
    if isFilled { return OrderWords.bannerLine(quantity: quantity, price: price) }
    guard let problem else { return "" }
    switch problem {
    case .short: return OrderWords.shortRejected(missing)
    case .underMinimum: return OrderWords.underMinimumRejected
    case .tooSmall: return OrderWords.tooSmallRejected
    case .priceNotLive: return OrderWords.notTradedSoon
    case .saveFailed: return OrderWords.notTradedAgain
    case .notSure: return OrderWords.notSureSaved
    }
  }
}

struct BannerView: View {
  let banner: OrderBanner
  let isLive: Bool
  let open: () -> Void
  let dismiss: () -> Void
  @Environment(\.accessibilityVoiceOverEnabled) private var voiceOver
  @Environment(\.scenePhase) private var scenePhase
  @State private var appearances = 0

  var body: some View {
    Button(action: open) { content }
      .buttonStyle(.plain)
      .accessibilityLabel(SpokenWords.item(banner.title, banner.line))
      .accessibilityIdentifier("orderBanner")
      .simultaneousGesture(swipeUp)
      .sensoryFeedback(trigger: hapticKey) { _, _ in haptic }
      .task(id: timerKey) { await leaveWhenDue() }
      .onAppear {
        appearances += 1
        announce()
      }
      .onChange(of: banner.title + banner.line) { announce() }
  }

  private var hapticKey: String {
    "\(appearances)|\(banner.title)|\(banner.line)"
  }

  private var content: some View {
    HStack(spacing: Layout.sheetGap) {
      ZStack {
        if banner.isFilled {
          Circle().fill(Color.buy)
        } else {
          Circle().strokeBorder(Color.waiting, lineWidth: Layout.underline)
        }
        Text(banner.isFilled ? OrderWords.tick : OrderWords.bang)
          .textSize(.small)
          .fontWeight(.bold)
          .foregroundStyle(banner.isFilled ? Color.onBuy : .waiting)
      }
      .frame(width: Layout.bannerIcon, height: Layout.bannerIcon)
      .accessibilityHidden(true)
      VStack(alignment: .leading, spacing: Layout.tightGap) {
        Text(banner.title)
          .textSize(.row)
          .fontWeight(.semibold)
          .foregroundStyle(Color.mainText)
        Text(banner.line)
          .textSize(.small)
          .foregroundStyle(Color.quietText)
      }
      Spacer(minLength: 0)
    }
    .padding(Layout.cardPadding)
    .background(Color.sheet, in: .rect(cornerRadius: Layout.corner))
    .overlay {
      RoundedRectangle(cornerRadius: Layout.corner)
        .strokeBorder(Color.line, lineWidth: Layout.stroke)
    }
    .contentWidth()
    .padding(.vertical, Layout.tightGap)
  }

  private var swipeUp: some Gesture {
    DragGesture().onEnded { value in
      let isUp =
        value.translation.height < -Layout.swipeDistance
        && abs(value.translation.height) > abs(value.translation.width)
      if isUp, !BannerRules.swipeLeaves(banner.kind) { dismiss() }
    }
  }

  private var haptic: SensoryFeedback? {
    guard isLive else { return nil }
    switch banner.kind {
    case .filledBuy, .filledSell: return .success
    case .notFilled: return .error
    case .unknown: return nil
    }
  }

  private var timerKey: String {
    let isActive = scenePhase == .active
    return "\(banner.kind)|\(banner.title)|\(banner.line)|\(isLive)|\(voiceOver)|\(isActive)"
  }

  // The screen counts the 4 s because only it knows VoiceOver (design 7, F-62).
  private func leaveWhenDue() async {
    guard scenePhase == .active,
      BannerRules.autoLeaves(banner.kind, isLive: isLive, voiceOver: voiceOver)
    else { return }
    do { try await Task.sleep(for: Motion.bannerStay) } catch { return }
    dismiss()
  }

  private func announce() {
    guard voiceOver else { return }
    AccessibilityNotification.Announcement(SpokenWords.item(banner.title, banner.line)).post()
  }
}

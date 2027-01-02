import Shared
import SwiftUI

struct BannerText: Equatable {
  let kind: BannerKind
  let title: String
  let line: String

  init?(_ step: OrderStep) {
    switch onEnum(of: step) {
    case .confirm: return nil
    case .filled(let filled):
      kind = filled.side == .buy ? .filledBuy : .filledSell
      title = filled.side == .buy ? OrderWords.buyFilled : OrderWords.sellFilled
      line = OrderWords.bannerLine(quantity: filled.quantity, price: filled.price)
    case .failed(let failed):
      if case .notSure = onEnum(of: failed.problem) { kind = .unknown } else { kind = .notFilled }
      title = failed.problem.title
      line = failed.problem.line
    }
  }

  var isFilled: Bool { kind == .filledBuy || kind == .filledSell }
}

struct BannerView: View {
  let banner: BannerText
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
      .onChange(of: banner) { announce() }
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
      if isUp, BannerRules.swipeLeaves(banner.kind) { dismiss() }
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

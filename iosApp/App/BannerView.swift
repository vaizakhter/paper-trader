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

  var spoken: String { SpokenWords.item(title, line) }
  var isFilled: Bool { kind == .filledBuy || kind == .filledSell }
}

struct BannerView: View {
  let banner: BannerText
  let open: () -> Void
  let dismiss: () -> Void

  var body: some View {
    Button(action: open) { content }
      .buttonStyle(.plain)
      .accessibilityLabel(banner.spoken)
      .accessibilityIdentifier("orderBanner")
      .accessibilityAction(.escape) { leave() }
      .highPriorityGesture(swipeUp)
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
      // The circle does not grow, so its sign does not either.
      .dynamicTypeSize(.large)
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
      if isUp { leave() }
    }
  }

  private func leave() {
    if BannerRules.swipeLeaves(banner.kind) { dismiss() }
  }
}

struct BannerTime: ViewModifier {
  let banner: BannerText?
  /// Also the result that the sheet shows, so that one result is felt once.
  let result: BannerText?
  let isLive: Bool
  let dismiss: () -> Void
  @Environment(\.accessibilityVoiceOverEnabled) private var voiceOver
  @Environment(\.scenePhase) private var scenePhase

  private struct Showing: Equatable {
    let banner: BannerText?
    let voiceOver: Bool
    let isInFront: Bool
  }

  func body(content: Content) -> some View {
    content
      .sensoryFeedback(trigger: result) { old, new in
        // The same result in the words of a new region is not felt again.
        isLive && old?.kind != new?.kind ? haptic(of: new) : nil
      }
      .task(
        id: Showing(banner: banner, voiceOver: voiceOver, isInFront: scenePhase != .background)
      ) { await leaveWhenDue() }
  }

  private func haptic(of result: BannerText?) -> SensoryFeedback? {
    switch result?.kind {
    case .filledBuy, .filledSell: .success
    case .notFilled: .error
    case .unknown, nil: nil
    }
  }

  private func leaveWhenDue() async {
    guard let banner, isLive, scenePhase != .background else { return }
    if voiceOver { AccessibilityNotification.Announcement(banner.spoken).post() }
    guard BannerRules.autoLeaves(banner.kind, isLive: isLive, voiceOver: voiceOver) else { return }
    do { try await Task.sleep(for: Motion.bannerStay) } catch { return }
    dismiss()
  }
}

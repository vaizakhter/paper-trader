import Shared
import SwiftUI

struct TimeTabs: View {
  let chosen: TimeTab
  let choose: (TimeTab) -> Void
  @Environment(\.dynamicTypeSize) private var textSize

  var body: some View {
    // Equal columns would shrink "15m" more than the others at the accessibility text sizes.
    HStack(spacing: textSize.isAccessibilitySize ? Layout.largeTabGap : 0) {
      ForEach(TimeTab.allCases, id: \.self) { tab in
        button(tab)
      }
    }
    .textSize(.small)
    .fontWeight(.semibold)
  }

  private func button(_ tab: TimeTab) -> some View {
    Button {
      choose(tab)
    } label: {
      Text(words(of: tab).shown)
        .oneLineNumber()
        .foregroundStyle(tab == chosen ? Color.mainText : .quietText)
        .frame(
          minWidth: Layout.controlHeight,
          maxWidth: textSize.isAccessibilitySize ? nil : .infinity,
          minHeight: Layout.controlHeight
        )
        .overlay(alignment: .bottom) {
          if tab == chosen {
            Color.mainText.frame(height: Layout.underline)
          }
        }
        .contentShape(.rect)
    }
    .accessibilityLabel(words(of: tab).spoken)
    .accessibilityAddTraits(tab == chosen ? .isSelected : [])
  }

  private func words(of tab: TimeTab) -> (shown: String, spoken: String) {
    switch tab {
    case .oneMinute: (BitcoinWords.oneMinute, BitcoinWords.spokenOneMinute)
    case .fifteenMinutes: (BitcoinWords.fifteenMinutes, BitcoinWords.spokenFifteenMinutes)
    case .oneHour: (BitcoinWords.oneHour, BitcoinWords.spokenOneHour)
    case .fourHours: (BitcoinWords.fourHours, BitcoinWords.spokenFourHours)
    case .oneDay: (BitcoinWords.oneDay, BitcoinWords.spokenOneDay)
    }
  }
}

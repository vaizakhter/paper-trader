import Shared
import SwiftUI

struct BitcoinScreen: View {
  let card: PriceCard
  let chart: ChartArea
  let chooseTab: (TimeTab) -> Void
  let canTrade: Bool
  let ticket: TicketState?
  let confirm: ConfirmView?
  let end: OrderEnd?
  let placingFixed: Bool?
  let trader: PaperTrader?
  @State private var bottomInset: CGFloat = 0
  @Environment(\.accessibilityReduceMotion) private var reduceMotion

  var body: some View {
    VStack(spacing: 0) {
      if hasSheet {
        ticketHeader(card)
        // The place of the candles, which is the first thing to get smaller (F-54).
        Spacer(minLength: 0)
        sheet
          .layoutPriority(1)
          .transition(.move(edge: .bottom))
          .simultaneousGesture(
            DragGesture().onEnded { value in
              if value.translation.height > Layout.swipeDistance,
                value.translation.height > abs(value.translation.width)
              {
                swipeDown()
              }
            })
      } else {
        priceRow
          .contentWidth()
          .padding(.vertical, 8)
        // A scroll view only when the chart and the tabs do not fit, so nothing bounces (3.3).
        ViewThatFits(in: .vertical) {
          middle
          ScrollView { middle }
        }
        tradeBar
      }
    }
    .background(Color.chartBackground)
    .onGeometryChange(for: CGFloat.self) {
      $0.safeAreaInsets.bottom
    } action: {
      bottomInset = $0
    }
    .animation(
      reduceMotion ? nil : hasSheet ? Motion.ticketOpen : Motion.ticketClose, value: hasSheet
    )
    .animation(reduceMotion ? nil : Motion.step, value: stepKind)
    .toolbar(hasSheet ? .hidden : .automatic, for: .navigationBar)
    .navigationBarTitleDisplayMode(.inline)
    .toolbar {
      ToolbarItem(placement: .principal) {
        Text(HomeWords.market)
          .textSize(.row)
          .fontWeight(.semibold)
          .foregroundStyle(Color.mainText)
          .oneLineNumber()
          .accessibilityLabel(SpokenWords.market)
          .accessibilityAddTraits(.isHeader)
      }
    }
  }

  private var hasSheet: Bool { ticket != nil || confirm != nil || end != nil }
  private var stepKind: Int { confirm != nil ? 1 : end == nil ? 0 : 2 }

  @ViewBuilder private var sheet: some View {
    if let confirm {
      ConfirmSheet(step: confirm, trader: trader, placingFixed: placingFixed)
        .transition(reduceMotion ? .identity : Motion.asymmetricConfirm)
        .sheetChrome()
    } else if let end {
      ResultFallback(end: end, trader: trader).sheetChrome()
    } else if let ticket {
      TicketSheet(state: ticket, trader: trader)
    }
  }

  private func swipeDown() {
    if let confirm {
      if confirm.isPlacing { trader?.hide() }
    } else if let end {
      if end.isFilled { trader?.closeOrder() }
    } else {
      trader?.closeTicket()
    }
  }

  private func ticketHeader(_ market: PriceCard) -> some View {
    OneOrTwoLines {
      Text(HomeWords.market)
        .textSize(.row)
        .fontWeight(.semibold)
        .foregroundStyle(Color.mainText)
        .oneLineNumber()
        .accessibilityLabel(SpokenWords.market)
        .accessibilityAddTraits(.isHeader)
      HStack {
        market.shownPrice
          .textSize(.row)
          .oneLineNumber()
          .frame(maxWidth: .infinity, alignment: .leading)
        PriceStatusLabel(status: market.statusText)
      }
      .accessibilityElement(children: .combine)
      .accessibilityLabel(spokenPrice(of: market))
    }
    .contentWidth()
    .padding(.vertical, 8)
    .onChange(of: market.statusText.word) {
      AccessibilityNotification.Announcement(market.statusText.spoken).post()
    }
  }

  private func spokenPrice(of card: PriceCard) -> String {
    SpokenWords.item(card.spokenDollars.map { SpokenWords.usd($0) }, card.statusText.spoken)
  }

  private var priceRow: some View {
    OneOrTwoLines {
      card.shownPrice
        .textSize(.total)
        .fontWeight(.bold)
        .oneLineNumber()
        .frame(maxWidth: .infinity, alignment: .leading)
      PriceStatusLabel(status: card.statusText)
    }
    .accessibilityElement(children: .combine)
    .accessibilityLabel(spokenPrice(of: card))
  }

  private var middle: some View {
    VStack(spacing: 0) {
      // The place of the candles.
      Color.clear
        .frame(
          minHeight: Layout.chartHeight, idealHeight: Layout.chartHeight, maxHeight: .infinity
        )
        .opacity(chart.isFaded ? Layout.notLiveChartOpacity : 1)
      TimeTabs(chosen: chart.tab, choose: chooseTab)
        .contentWidth()
        .padding(.bottom, Layout.tabsBottom)
    }
  }

  private var tradeBar: some View {
    VStack(spacing: 0) {
      Color.line.frame(height: 1)
      HStack(spacing: Layout.tradeButtonGap) {
        tradeButton(BitcoinWords.buy, side: .buy, fill: .buy, text: .onBuy)
        tradeButton(BitcoinWords.sell, side: .sell, fill: .sell, text: .onSell)
      }
      .contentWidth()
      .padding(.top, Layout.barPadding)
      // Without a home indicator, the buttons would touch the edge.
      .padding(.bottom, bottomInset > 0 ? 0 : Layout.barPadding)
    }
  }

  private func tradeButton(_ word: String, side: Side, fill: Color, text: Color) -> some View {
    Button {
      trader?.openTicket(side: side)
    } label: {
      Text(word)
        .textSize(.row)
        .fontWeight(.semibold)
        .foregroundStyle(canTrade ? text : .quietText)
        .frame(maxWidth: .infinity, minHeight: Layout.mainButtonHeight)
        .background(canTrade ? fill : .line, in: .rect(cornerRadius: Layout.corner))
    }
    .disabled(!canTrade)
  }
}

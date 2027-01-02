import Shared
import SwiftUI

struct BitcoinScreen: View {
  let card: PriceCard
  let chart: ChartArea
  let chooseTab: (TimeTab) -> Void
  let canTrade: Bool
  let ticket: TicketState?
  let order: OrderStep?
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
    .animation(reduceMotion ? nil : stepMotion, value: stepKind)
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

  private var hasSheet: Bool { ticket != nil || order != nil }

  private var stepKind: Int {
    guard let order else { return ticket == nil ? 0 : 1 }
    return switch onEnum(of: order) {
    case .confirm: 1
    case .filled: 2
    case .failed: 3
    }
  }

  private var stepMotion: Animation {
    [2: Motion.receipt, 3: Motion.failure][stepKind] ?? Motion.step
  }

  @ViewBuilder private var sheet: some View {
    if let order {
      Group {
        switch onEnum(of: order) {
        case .confirm(let step):
          ConfirmSheet(step: step, trader: trader, placingFixed: placingFixed)
            .transition(reduceMotion ? .identity : Motion.asymmetricConfirm)
        case .filled(let step): FilledSheet(step: step, trader: trader)
        case .failed(let step): FailedSheet(step: step, trader: trader)
        }
      }.sheetChrome()
    } else if let ticket {
      TicketSheet(state: ticket, trader: trader)
    }
  }

  private func swipeDown() {
    guard let order else {
      trader?.closeTicket()
      return
    }
    switch onEnum(of: order) {
    case .confirm(let step): if step.isPlacing { trader?.hide() }
    case .filled: trader?.closeOrder()
    case .failed: break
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
          .contentTransition(.interpolate)
          .animation(reduceMotion ? nil : Motion.step, value: market.direction)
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
        .contentTransition(.interpolate)
        .animation(reduceMotion ? nil : Motion.step, value: card.direction)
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

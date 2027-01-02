import Shared
import SwiftUI

struct BigChartView: View {
  let chart: BigChart
  let isFaded: Bool
  let retry: () -> Void

  var body: some View {
    switch onEnum(of: chart) {
    case .loading:
      inPlace { ChartPlaceholder() }
    case .failed:
      inPlace { failure }
    case .shown(let shown):
      ShownChart(chart: shown, isFaded: isFaded, retry: retry)
    }
  }

  /// The place of the chart without a line above it, so nothing jumps when the candles come.
  private func inPlace(@ViewBuilder _ content: () -> some View) -> some View {
    VStack(spacing: 0) {
      Color.clear.frame(height: Layout.controlHeight)
      content().chartHeight()
    }
  }

  private var failure: some View {
    VStack(spacing: 0) {
      Text(ChartWords.couldNotLoad)
        .textSize(.row)
        .foregroundStyle(Color.mainText)
      RetryButton(retry: retry)
    }
    .multilineTextAlignment(.center)
    .contentWidth()
  }
}

extension BigChartView: @MainActor Equatable {
  static func == (one: Self, other: Self) -> Bool {
    one.chart === other.chart && one.isFaded == other.isFaded
  }
}

extension View {
  fileprivate func chartHeight() -> some View {
    frame(minHeight: Layout.chartHeight, idealHeight: Layout.chartHeight, maxHeight: .infinity)
  }
}

private struct ShownChart: View {
  let chart: BigChartShown
  let isFaded: Bool
  let retry: () -> Void
  @State private var size = CGSize.zero
  @State private var timeWidth: CGFloat = 0
  @State private var dateWidth: CGFloat = 0
  @Environment(\.displayScale) private var displayScale

  var body: some View {
    let view = ChartTouchKt.newestView(candles: chart.candles)
    let chartSize = ChartSize(width: size.width, height: size.height, pixel: 1 / displayScale)
    let drawing = chart.drawing(
      view: view, size: chartSize, widths: LabelWidths(time: timeWidth, date: dateWidth))
    VStack(spacing: 0) {
      informationRow(chart.information(view: view, size: chartSize))
      HStack(spacing: 0) {
        Color.clear
          .onGeometryChange(for: CGSize.self) {
            $0.size
          } action: {
            size = $0
          }
        WidestText(texts: drawing?.prices ?? [])
          .padding(.horizontal, Layout.priceGap)
      }
      .overlay {
        if let drawing {
          ZStack(alignment: .leading) {
            CandleChart(places: drawing.places, isFaded: isFaded)
              .frame(width: size.width)
            ChartLabels(
              places: drawing.places, prices: drawing.prices, times: drawing.times,
              candlesWidth: size.width)
          }
        }
      }
      .background { labelSamples }
      .chartHeight()
    }
  }

  private func informationRow(_ line: InformationLine?) -> some View {
    HStack {
      if let line {
        InformationLineView(line: line)
        if line is InformationLineCouldNotRefresh { RetryButton(retry: retry) }
      }
    }
    .frame(maxWidth: .infinity, minHeight: Layout.controlHeight, alignment: .leading)
    .contentWidth()
  }

  private var labelSamples: some View {
    ZStack {
      WidestText(texts: chart.labelSamples.times)
        .padding(.horizontal, Layout.chartLabelGap / 2)
        .onGeometryChange(for: CGFloat.self) {
          $0.size.width
        } action: {
          timeWidth = $0
        }
      WidestText(texts: chart.labelSamples.dates)
        .padding(.horizontal, Layout.chartLabelGap / 2)
        .onGeometryChange(for: CGFloat.self) {
          $0.size.width
        } action: {
          dateWidth = $0
        }
    }
  }
}

/// Nothing to see, only as wide as the widest of these chart labels.
private struct WidestText: View {
  let texts: [String]

  var body: some View {
    ZStack {
      ForEach(texts, id: \.self) { Text($0) }
    }
    .lineLimit(1)
    .fixedSize()
    .textSize(.chartLabel)
    .hidden()
  }
}

private struct RetryButton: View {
  let retry: () -> Void

  var body: some View {
    Button(action: retry) {
      Text(ChartWords.retry)
        .textSize(.small)
        .fontWeight(.semibold)
        .foregroundStyle(Color.mainText)
        .oneLineNumber()
        .frame(minWidth: Layout.controlHeight, minHeight: Layout.controlHeight)
        .contentShape(.rect)
    }
  }
}

private struct ChartPlaceholder: View {
  /// A shape and no prices.
  private let heights: [CGFloat] = [
    0.2, 0.3, 0.25, 0.4, 0.5, 0.45, 0.6, 0.5, 0.35, 0.45, 0.55, 0.65, 0.6, 0.5, 0.6, 0.7,
  ]

  var body: some View {
    GeometryReader { area in
      HStack(alignment: .bottom, spacing: 8) {
        ForEach(heights.indices, id: \.self) { bar in
          Color.line.frame(height: heights[bar] * area.size.height)
        }
      }
      .frame(height: area.size.height, alignment: .bottom)
    }
    .contentWidth()
    .accessibilityHidden(true)
  }
}

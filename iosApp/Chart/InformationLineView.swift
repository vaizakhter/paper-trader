import Shared
import SwiftUI

struct InformationLineView: View {
  let line: InformationLine

  var body: some View {
    HStack {
      Text(words)
        .lineLimit(1)
        .minimumScaleFactor(Layout.smallestInformationLine)
      if line is InformationLineRefreshing {
        ProgressView().controlSize(.mini).dynamicTypeSize(.large)
      }
    }
    .textSize(.chartLabel)
    .foregroundStyle(Color.quietText)
  }

  private var words: String {
    switch onEnum(of: line) {
    case .candle(let candle):
      ChartWords.candle(
        time: candle.texts.time, open: candle.texts.open, high: candle.texts.high,
        low: candle.texts.low, close: candle.texts.close)
    case .refreshing(let line): ChartWords.updated(line.updated)
    case .couldNotRefresh(let line): ChartWords.couldNotRefresh(line.updated)
    }
  }
}

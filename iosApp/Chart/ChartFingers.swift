import Shared
import SwiftUI

extension View {
  /// It goes on the scroll view: on the chart itself it would stop the page from scrolling.
  func chartFingers(
    touch: ChartTouch, chart: CGRect, send: @escaping (TouchEvent) -> Void
  ) -> some View {
    modifier(ChartFingers(touch: touch, chart: chart, send: send))
  }

  func chartPinch(send: @escaping (TouchEvent) -> Void) -> some View {
    modifier(ChartPinch(send: send))
  }
}

private let holdTime = Duration.seconds(0.3)

private struct ChartFingers: ViewModifier {
  let touch: ChartTouch
  let chart: CGRect
  let send: (TouchEvent) -> Void
  @GestureState private var isDown = false
  @State private var startedOnChart: Bool?
  @State private var fingerX: CGFloat = 0
  @State private var wasLifted = false
  @State private var glideStart = Date.now

  func body(content: Content) -> some View {
    content
      .scrollDisabled(holdsThePage)
      .simultaneousGesture(drag)
      .task(id: isDown) {
        guard isDown else { return }
        do { try await Task.sleep(for: holdTime) } catch { return }
        // The finger can leave at the very moment that the wait ends.
        if isDown, !wasLifted, startedOnChart == true { send(TouchEventHeld(x: fingerX)) }
      }
      // The system can take a touch away without an end.
      .onChange(of: isDown) {
        if !isDown, !wasLifted { send(TouchEventCancelled.shared) }
        wasLifted = false
        if !isDown { startedOnChart = nil }
      }
      .background {
        if touch is ChartTouchGliding {
          TimelineView(.animation) { frame in
            Color.clear.onChange(of: frame.date, initial: true) { _, now in
              let time = max(now.timeIntervalSince(glideStart), 0)
              send(TouchEventGlided(milliseconds: time * 1_000))
            }
          }
        }
      }
  }

  private var holdsThePage: Bool {
    touch is ChartTouchScrolling || touch is ChartTouchPinching || touch is ChartTouchCrosshair
  }

  private var drag: some Gesture {
    DragGesture(minimumDistance: 0, coordinateSpace: .global)
      .updating($isDown) { _, isDown, _ in isDown = true }
      .onChanged { finger in
        // The page can move the chart under the finger, so only the first place counts.
        if startedOnChart == nil {
          let isOnChart = chart.contains(finger.startLocation)
          startedOnChart = isOnChart
          wasLifted = false
          send(TouchEventTouched(onChart: isOnChart))
        }
        fingerX = finger.location.x - chart.minX
        guard startedOnChart == true, finger.translation != .zero else { return }
        send(
          TouchEventDragged(
            startFromScreenEdge: finger.startLocation.x, x: fingerX,
            right: finger.translation.width, down: finger.translation.height))
      }
      .onEnded { finger in
        wasLifted = true
        defer { startedOnChart = nil }
        guard startedOnChart == true else { return }
        glideStart = .now
        send(TouchEventLifted(pointsPerSecond: finger.velocity.width))
      }
  }
}

private struct ChartPinch: ViewModifier {
  let send: (TouchEvent) -> Void
  @GestureState private var isPinching = false

  func body(content: Content) -> some View {
    content
      .contentShape(.rect)
      .gesture(
        MagnifyGesture()
          .updating($isPinching) { _, isPinching, _ in isPinching = true }
          .onChanged {
            send(TouchEventPinched(by: $0.magnification, startAt: $0.startAnchor.x))
          }
      )
      // Also when the system takes the touches away, which gives no end.
      .onChange(of: isPinching) {
        if !isPinching { send(TouchEventPinchEnded.shared) }
      }
  }
}

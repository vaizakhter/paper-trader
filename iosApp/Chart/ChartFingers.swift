import Shared
import SwiftUI

extension View {
  /// Reports what the fingers do on a chart inside this page. Kotlin decides what it means (3.3).
  /// It goes on the scroll view: on the chart itself it would stop the page from scrolling.
  func chartFingers(
    touch: ChartTouch, chart: CGRect, send: @escaping (TouchEvent) -> Void
  ) -> some View {
    modifier(ChartFingers(touch: touch, chart: chart, send: send))
  }

  /// The pinch goes on the chart itself.
  func chartPinch(send: @escaping (TouchEvent) -> Void) -> some View {
    contentShape(.rect)
      .gesture(
        MagnifyGesture()
          .onChanged {
            send(TouchEventPinched(by: $0.magnification, startAt: $0.startAnchor.x))
          }
          .onEnded { _ in send(TouchEventPinchEnded.shared) })
  }
}

private struct ChartFingers: ViewModifier {
  let touch: ChartTouch
  let chart: CGRect
  let send: (TouchEvent) -> Void
  @GestureState private var heldAt: CGFloat?
  @State private var wasLifted = false
  @State private var glideStart: Date?

  func body(content: Content) -> some View {
    content
      .scrollDisabled(holdsThePage)
      .simultaneousGesture(drag)
      .task(id: heldAt == nil) {
        guard heldAt != nil else { return }
        do { try await Task.sleep(for: .seconds(0.3)) } catch { return }
        if let heldAt { send(TouchEventHeld(x: heldAt)) }
      }
      // The system can take a touch away without an end.
      .onChange(of: heldAt == nil) { _, isUp in
        // A new touch stops a glide and ends what was left of the last one (C-55).
        if !isUp || !wasLifted { send(TouchEventStopped.shared) }
        wasLifted = false
      }
      .background {
        if touch is ChartTouchGliding {
          TimelineView(.animation) { frame in
            Color.clear.onChange(of: frame.date) { _, now in
              let start = glideStart ?? now
              glideStart = start
              send(TouchEventGlided(milliseconds: now.timeIntervalSince(start) * 1_000))
            }
          }
          .onAppear { glideStart = nil }
        }
      }
  }

  /// While a finger moves the candles or the crosshair, the page does not scroll (3.3).
  private var holdsThePage: Bool {
    touch is ChartTouchScrolling || touch is ChartTouchPinching || touch is ChartTouchCrosshair
  }

  private var drag: some Gesture {
    DragGesture(minimumDistance: 0, coordinateSpace: .global)
      .updating($heldAt) { finger, start, _ in
        if chart.contains(finger.startLocation) { start = finger.startLocation.x - chart.minX }
      }
      .onChanged { finger in
        guard chart.contains(finger.startLocation), finger.translation != .zero else { return }
        send(
          TouchEventDragged(
            startFromScreenEdge: finger.startLocation.x, x: finger.location.x - chart.minX,
            right: finger.translation.width, down: finger.translation.height))
      }
      .onEnded { finger in
        guard chart.contains(finger.startLocation) else { return }
        wasLifted = true
        send(TouchEventLifted(pointsPerSecond: finger.velocity.width))
      }
  }
}

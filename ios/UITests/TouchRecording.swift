import XCTest

// Mỗi helper chờ 0,6 giây, chạm, rồi in dòng TOUCH_TAP / TOUCH_SWIPE. Marker được vẽ từ đầu khoảng chờ,
// nên clip cho thấy chỗ sắp chạm trước khi màn hình phản ứng (định dạng: ~/.claude/tools/touch_markers.py).
enum TouchLog {
    /// Khoảng chờ giữa lúc báo và lúc chạm; LEAD trong touch_markers.py.
    static let lead: TimeInterval = 0.6

    /// Chờ `lead`, chạy `action`, rồi in: lúc bắt đầu chờ, `points`, cỡ màn hình và số giây từ lúc bắt đầu
    /// chờ tới khi ngón tay đã chạm. Đó là lúc `action` trả về, hoặc `lead + landsWithin` nếu sớm hơn:
    /// tap() chạm sau khi gọi khoảng 0,15 giây nhưng chỉ trả về khi app rảnh lại, trễ thêm 0,25 tới hơn
    /// 0,6 giây; giữ marker tới lúc đó thì nó nằm trên màn hình mà cú chạm mở ra.
    static func marked(_ kind: String, _ points: [CGFloat], screen: CGRect, landsWithin: TimeInterval = .infinity,
                       action: () -> Void) {
        let announced = Date().timeIntervalSince1970
        Thread.sleep(forTimeInterval: lead)
        action()
        let dur = min(Date().timeIntervalSince1970 - announced, lead + landsWithin)
        let numbers = [announced] + points.map(Double.init) + [Double(screen.width), Double(screen.height), dur]
        // Số thập phân thường: Double có thể in ra "5e-05" hay "1.7e+16".
        let line = ([kind] + numbers.map { String(format: "%.3f", $0) }).joined(separator: " ")
        FileHandle.standardOutput.write(Data((line + "\n").utf8))
    }
}

extension XCUIElement {
    /// Tap and log the element's centre. `app` gives the screen size for scaling.
    func recordedTap(in app: XCUIApplication) {
        XCTAssertTrue(waitForExistence(timeout: 10))
        for _ in 0..<40 {
            if isHittable && !frame.isInfinite && !frame.isEmpty { break }
            Thread.sleep(forTimeInterval: 0.1)
        }
        let f = frame
        XCTAssertFalse(f.isInfinite)
        TouchLog.marked("TOUCH_TAP", [f.midX, f.midY], screen: app.frame, landsWithin: 0.25) { tap() }
    }
}

extension XCUIApplication {
    /// Swipe between two normalized points (0...1) and log it.
    func recordedSwipe(from a: CGVector, to b: CGVector, hold: TimeInterval = 0.1) {
        let s = frame
        TouchLog.marked("TOUCH_SWIPE", [s.width * a.dx, s.height * a.dy, s.width * b.dx, s.height * b.dy], screen: s) {
            coordinate(withNormalizedOffset: a).press(forDuration: hold, thenDragTo: coordinate(withNormalizedOffset: b))
        }
    }
}

// Real OS-level input for the "os" self test (macOS only).
//
// Waits until the game writes <dir>/os-ready (containing its PID), focuses the game window with
// one click (only if the game's window is the topmost window under that point), signals
// <dir>/os-start, then posts keyboard, wheel and mouse events with CGEvent.postToPid so they only
// reach the game process and travel the same path as a real keyboard / mouse:
// macOS -> GLFW (26.1, 26.2) or SDL (26.3) -> Minecraft -> Better Keystrokes. Ends with <dir>/os-done.
//
// usage: swift tools/os_input.swift <dir>
import AppKit
import CoreGraphics
import Foundation

guard CommandLine.arguments.count == 2 else {
    print("usage: os_input.swift <dir>")
    exit(2)
}
let dir = URL(fileURLWithPath: CommandLine.arguments[1])
let readyFile = dir.appendingPathComponent("os-ready").path

func pause(_ ms: UInt32) {
    RunLoop.current.run(until: Date().addingTimeInterval(Double(ms) / 1000))
}

var waited = 0
while !FileManager.default.fileExists(atPath: readyFile) {
    pause(250)
    waited += 1
    if waited > 4 * 600 { print("timed out waiting for \(readyFile)"); exit(1) }
}
let pidText = (try? String(contentsOfFile: readyFile, encoding: .utf8))?.trimmingCharacters(in: .whitespacesAndNewlines) ?? ""
guard let pid = pid_t(pidText) else { print("bad pid '\(pidText)'"); exit(1) }
print("game pid \(pid)")
pause(1000)

/// Normal (layer 0) on-screen windows, front to back.
func windows() -> [(pid: pid_t, rect: CGRect)] {
    guard let list = CGWindowListCopyWindowInfo([.optionOnScreenOnly, .excludeDesktopElements], kCGNullWindowID) as? [[String: Any]] else { return [] }
    return list.compactMap { info in
        guard (info[kCGWindowLayer as String] as? Int) == 0,
              let owner = info[kCGWindowOwnerPID as String] as? pid_t,
              let dict = info[kCGWindowBounds as String] as? NSDictionary,
              let rect = CGRect(dictionaryRepresentation: dict) else { return nil }
        return (owner, rect)
    }
}

/// A point inside the game window that no other window covers, or nil.
func uncoveredGamePoint() -> CGPoint? {
    let all = windows()
    guard let game = all.filter({ $0.pid == pid }).max(by: { $0.rect.width * $0.rect.height < $1.rect.width * $1.rect.height }) else { return nil }
    let c = CGPoint(x: game.rect.midX, y: game.rect.midY)
    let topmost = all.first { $0.rect.contains(c) }
    return topmost?.pid == pid ? c : nil
}

let source = CGEventSource(stateID: .hidSystemState)

func click(_ p: CGPoint, global: Bool) {
    let down = CGEvent(mouseEventSource: source, mouseType: .leftMouseDown, mouseCursorPosition: p, mouseButton: .left)
    let up = CGEvent(mouseEventSource: source, mouseType: .leftMouseUp, mouseCursorPosition: p, mouseButton: .left)
    if global { down?.post(tap: .cghidEventTap) } else { down?.postToPid(pid) }
    pause(60)
    if global { up?.post(tap: .cghidEventTap) } else { up?.postToPid(pid) }
}

func abort(_ reason: String) -> Never {
    print(reason)
    try? reason.write(to: dir.appendingPathComponent("os-abort"), atomically: true, encoding: .utf8)
    exit(3)
}

// 1) focus the game window like a user would: click on it (never if something else is on top)
if NSWorkspace.shared.frontmostApplication?.bundleIdentifier == "com.apple.loginwindow" {
    abort("the macOS session is locked (loginwindow is frontmost): real input cannot reach the game")
}
NSRunningApplication(processIdentifier: pid)?.activate(options: [.activateAllWindows])
pause(500)
guard let focusPoint = uncoveredGamePoint() else {
    abort("the game window is covered by another window, not clicking")
}
click(focusPoint, global: true)
pause(1000)
if NSWorkspace.shared.frontmostApplication?.processIdentifier != pid {
    abort("the game did not become the active app after clicking its window")
}
FileManager.default.createFile(atPath: dir.appendingPathComponent("os-start").path, contents: Data())
pause(1000) // the game clears what it recorded so far (the focus click)

// 2) the actual input, posted to the game process only
func key(_ code: CGKeyCode, _ down: Bool) {
    CGEvent(keyboardEventSource: source, virtualKey: code, keyDown: down)?.postToPid(pid)
}

func tap(_ code: CGKeyCode, holdMs: UInt32 = 60) {
    key(code, true)
    pause(holdMs)
    key(code, false)
}

// macOS virtual key codes (kVK_ANSI_*)
let kW: CGKeyCode = 13, kA: CGKeyCode = 0, kD: CGKeyCode = 2, kSpace: CGKeyCode = 49, k1: CGKeyCode = 18

tap(kW, holdMs: 300)                 // W held 300 ms
pause(400)
tap(kSpace)                          // Space
pause(400)
key(kA, true); key(kD, true)         // A and D in the same instant -> same tick -> [A D]
pause(80)
key(kA, false); key(kD, false)
pause(400)
for _ in 0..<2 {                     // wheel up twice -> one stroke "x2"
    CGEvent(scrollWheelEvent2Source: source, units: .line, wheelCount: 1, wheel1: 1, wheel2: 0, wheel3: 0)?.postToPid(pid)
    pause(40)
}
pause(400)
tap(k1)                              // hotbar 1
pause(400)
if let p = uncoveredGamePoint() {    // left click (attack)
    click(p, global: false)
}
pause(600)
FileManager.default.createFile(atPath: dir.appendingPathComponent("os-done").path, contents: Data())
print("input sent")

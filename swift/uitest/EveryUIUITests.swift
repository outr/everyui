// EveryUI's example app on the Apple TV simulator, driven from outside it as tvos/macCheck runs it
// (tools/tvos-mac-check.sh, project/TvosMacCheck.scala). The app is already running, launched by simctl so its console
// is kept; each test attaches to it by its bundle id (`activate`, which never relaunches a running app) and does what a
// person with the Siri Remote does. What the app heard is read off its console by the script; what VoiceOver reads of
// it is read here, through the accessibility tree XCTest sees.

import XCTest

final class EveryUIUITests: XCTestCase {
    let app = XCUIApplication(bundleIdentifier: "com.outr.everyui")

    override func setUp() {
        continueAfterFailure = true
    }

    /// What the test did, on the test's log, for the script to line up with the app's console.
    private func said(_ line: String) {
        print("[uitest] " + line)
    }

    /// The TV button pressed: the home screen comes in front of the app.
    func testHome() {
        app.activate()
        sleep(1)
        said("home")
        XCUIRemote.shared.press(.home)
    }

    /// The TV button pressed twice quickly: the app switcher comes over the app (pressed for a moment each, as a person
    /// double-clicks it; two plain presses come too far apart and are Home twice).
    func testSwitcher() {
        app.activate()
        sleep(1)
        said("switcher")
        XCUIRemote.shared.press(.home, forDuration: 0.02)
        XCUIRemote.shared.press(.home, forDuration: 0.02)
    }

    /// The app brought back to the front, as a person opens it again from the home screen or the app switcher.
    func testBack() {
        said("back")
        app.activate()
    }

    /// demo=input with `edit=1`: the remote's arrows and its middle pressed as a person presses them, along the three
    /// boxes and back; then the platform's keyboard opened from the last and closed with Menu, and the arrows pressed
    /// again. What the app heard is read off its console.
    func testRemote() {
        app.activate()
        sleep(1)
        let remote = XCUIRemote.shared
        for (name, button) in [("right", XCUIRemote.Button.right), ("select", .select), ("right", .right)] {
            said(name)
            remote.press(button)
            sleep(1)
        }
        said("the keyboard")
        remote.press(.select)
        sleep(3)
        remote.press(.menu)
        sleep(3)
        for (name, button) in [("left", XCUIRemote.Button.left), ("left", .left), ("select", .select)] {
            said(name)
            remote.press(button)
            sleep(1)
        }
        said("done")
    }

    /// One element as the accessibility tree has it: its type, label, value and traits (XCTest's snapshot
    /// carries no hint: the hints are read off the console).
    private func described(_ s: XCUIElementSnapshot) -> String {
        let o = s as AnyObject
        let traits = o.responds(to: NSSelectorFromString("traits")) ? "\(o.value(forKey: "traits") ?? "")" : "?"
        return "type=\(s.elementType.rawValue) label=\(s.label) value=\(s.value ?? "") traits=\(traits) " +
            "frame=\(Int(s.frame.minX)),\(Int(s.frame.minY)),\(Int(s.frame.width))x\(Int(s.frame.height))"
    }

    private func walk(_ s: XCUIElementSnapshot, _ depth: Int, _ out: inout [XCUIElementSnapshot]) {
        out.append(s)
        print("[a11y] " + String(repeating: "  ", count: depth) + described(s))
        for c in s.children { walk(c, depth + 1, &out) }
    }

    /// demo=speech (SpeechDemo): a heading, a button its hint describes, a check box and a slider named by the words
    /// beside it. What VoiceOver reads of each: its label, its traits (UIKit's: button, header, adjustable) and its
    /// value, each as `uiAccess` and `uiReaderFocus` set them on the node's view.
    func testSpeech() throws {
        app.activate()
        // the demo's focus walk is done three seconds in
        sleep(5)
        var all: [XCUIElementSnapshot] = []
        walk(try app.snapshot(), 0, &all)
        func find(_ label: String) -> XCUIElementSnapshot? { all.first(where: { $0.label == label }) }
        func traitsOf(_ s: XCUIElementSnapshot) -> UInt64? {
            let o = s as AnyObject
            guard o.responds(to: NSSelectorFromString("traits")) else { return nil }
            return (o.value(forKey: "traits") as? NSNumber)?.uint64Value
        }
        func has(_ s: XCUIElementSnapshot, _ trait: UIAccessibilityTraits, _ name: String) {
            guard let t = traitsOf(s) else { XCTFail("the snapshot carries no traits"); return }
            XCTAssertTrue(t & trait.rawValue != 0, "\(s.label) is not \(name) (traits \(t))")
            said("\(s.label): \(name)")
        }
        let save = find("Save")
        XCTAssertNotNil(save, "no element labelled Save")
        if let s = save {
            XCTAssertEqual(s.elementType, .button, "Save is not a button")
            has(s, .button, "button")
        }
        let check = find("Remember me")
        XCTAssertNotNil(check, "no element labelled Remember me")
        if let s = check {
            XCTAssertEqual(s.value as? String, "checked", "Remember me's value")
            has(s, .button, "button")
        }
        let heading = all.first(where: { ($0.value as? String) == "level 1" })
        XCTAssertNotNil(heading, "no element whose value is the heading's level")
        if let s = heading { has(s, .header, "header") }
        let slider = all.first(where: { ($0.value as? String) == "40%" })
        XCTAssertNotNil(slider, "no element whose value is the slider's 40%")
        if let s = slider { has(s, .adjustable, "adjustable") }
        // with VoiceOver on, uiReaderFocus named each as the focus landed: the heading by its words, the slider by the
        // words beside it, and Save hinted by the words that describe it
        if ProcessInfo.processInfo.environment["EVERYUI_VOICEOVER"] == "1" {
            XCTAssertEqual(heading?.label, "Speech check", "the heading's label as the focus landed")
            XCTAssertEqual(slider?.label, "Volume", "the slider's label as the focus landed")
        } else {
            // and with it off, named all the same by the words drawn in it (NodeView), as a button is by its words
            XCTAssertEqual(heading?.label, "Speech check", "the heading named by its words with VoiceOver off")
        }
        said("done")
    }

    /// demo=speech with `dialog=1`: a dialog goes up over the demo's parts once its focus walk is done, and what it
    /// covers is hidden from VoiceOver (`uiReaderHidden`, as the dialog's sheet covers them): the accessibility tree has
    /// the dialog's title and button and none of the parts under it; once its button (which has the focus) is pressed
    /// and it goes down, they are read again.
    func testSpeechDialog() throws {
        app.activate()
        // the dialog goes up three and a half seconds in
        var up: [XCUIElementSnapshot] = []
        for _ in 0..<20 where up.first(where: { $0.label == "Leave without saving?" }) == nil {
            sleep(1)
            up = []
            walk(try app.snapshot(), 0, &up)
        }
        XCTAssertNotNil(up.first(where: { $0.label == "Leave without saving?" }), "the dialog's title is not read")
        XCTAssertNotNil(up.first(where: { $0.elementType == .button }), "the dialog's button is not in the tree")
        for hidden in ["Save", "Remember me"] {
            XCTAssertNil(up.first(where: { $0.label == hidden }), "\(hidden), under the dialog, is read")
        }
        XCTAssertNil(up.first(where: { ($0.value as? String) == "40%" }), "the slider, under the dialog, is read")
        said("covered hidden")
        XCUIRemote.shared.press(.select)
        sleep(2)
        var down: [XCUIElementSnapshot] = []
        walk(try app.snapshot(), 0, &down)
        XCTAssertNil(down.first(where: { $0.label == "Leave without saving?" }), "the dialog's title is read once it is down")
        for shown in ["Save", "Remember me"] {
            XCTAssertNotNil(down.first(where: { $0.label == shown }), "\(shown) is not read once the dialog is down")
        }
        said("uncovered read")
        said("done")
    }
}

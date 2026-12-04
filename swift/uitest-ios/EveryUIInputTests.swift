// EveryUI's example app on the iPhone simulator, typed into as a person types (tvos/iosInputCheck:
// tools/ios-input-check.sh, project/IosInputCheck.scala). The app is already running demo=fields (FieldsDemo), launched
// by simctl so its console is kept; each test attaches to it by its bundle id (`activate`, which never relaunches a
// running app), taps what a finger would, reads the keyboard XCTest sees, and types on it. What reached the app is read
// off its console by the script, in order, between the steps; an input method's marked text is put in by the script
// through the app's drive (`mark`, `unmark`), which XCTest cannot type.
//
// A field's touches are its own only while it has the keyboard (FieldBox): a tap before that goes through it to the
// app, which gives it the keyboard; so a field is tapped at its middle (`press`), never by XCTest's tap on the element,
// which waits for the element itself to be hit.

import XCTest

final class EveryUIInputTests: XCTestCase {
    let app = XCUIApplication(bundleIdentifier: "com.outr.everyui")

    override func setUp() {
        continueAfterFailure = false
        app.activate()
    }

    /// What the test did, on the test's log, for the script to line up with the app's console.
    private func said(_ line: String) {
        print("[uitest] " + line)
    }

    /// A tap at the middle of `element`, as a finger's.
    private func press(_ element: XCUIElement, _ what: String) {
        XCTAssertTrue(element.waitForExistence(timeout: 10), "\(what) is not on the screen")
        element.coordinate(withNormalizedOffset: CGVector(dx: 0.5, dy: 0.5)).tap()
        said("pressed " + what)
    }

    /// The keyboard on the screen, once it is up.
    private func keyboardUp(_ why: String) -> XCUIElement {
        let keyboard = app.keyboards.firstMatch
        XCTAssertTrue(keyboard.waitForExistence(timeout: 10), "no keyboard came up: \(why)")
        said("keyboard up: " + why)
        return keyboard
    }

    /// The keyboard gone from the screen.
    private func keyboardDown(_ why: String) {
        let gone = XCTNSPredicateExpectation(predicate: NSPredicate(format: "exists == false"),
                                             object: app.keyboards.firstMatch)
        XCTAssertEqual(XCTWaiter().wait(for: [gone], timeout: 10), .completed, "the keyboard stayed up: \(why)")
        said("keyboard down: " + why)
    }

    /// Whether `element` has the keyboard's focus (the first responder the keyboard types into).
    private func hasFocus(_ element: XCUIElement) -> Bool {
        (element.value(forKey: "hasKeyboardFocus") as? Bool) == true
    }

    /// Whether the keyboard has a key or a button labelled `label` (in any case), as its return key and its letters are.
    private func hasKey(_ keyboard: XCUIElement, _ label: String) -> Bool {
        let wanted = label.lowercased()
        let all = keyboard.keys.allElementsBoundByIndex + keyboard.buttons.allElementsBoundByIndex
        return all.contains(where: { $0.label.lowercased() == wanted || $0.identifier.lowercased() == wanted })
    }

    /// The keyboard's keys and buttons, on the test's log, for a failure to be read by.
    private func keysOf(_ keyboard: XCUIElement) -> String {
        let all = keyboard.keys.allElementsBoundByIndex + keyboard.buttons.allElementsBoundByIndex
        return all.map { $0.label }.joined(separator: " ")
    }

    /// A field of one line: tapped, the keyboard up and in it, its return key "done" (InputView.action's default),
    /// "Ann" typed and Return pressed, which a TextInput hears as Enter: it submits and puts the keyboard away.
    func testName() {
        let name = app.textFields["Name"]
        press(name, "the name field")
        let keyboard = keyboardUp("the name field tapped")
        XCTAssertTrue(hasFocus(name), "the name field does not have the keyboard")
        XCTAssertTrue(hasKey(keyboard, "done"), "the return key does not say done: \(keysOf(keyboard))")
        app.typeText("Ann")
        XCTAssertEqual(name.value as? String, "Ann", "the name field's words")
        said("typed Ann")
        app.typeText("\n")
        keyboardDown("Return in the name field")
        said("done")
    }

    /// An email address's keyboard (Autofill.Email): its @ key; typed, and the keyboard put away by moving the focus off
    /// (the app's `focusInput(false)`).
    func testEmail() {
        press(app.textFields["Email"], "the email field")
        let keyboard = keyboardUp("the email field tapped")
        XCTAssertTrue(hasKey(keyboard, "@"), "the email field's keyboard has no @: \(keysOf(keyboard))")
        app.typeText("ann@example.com")
        said("typed ann@example.com")
        press(app.buttons["Stop typing"], "Stop typing")
        keyboardDown("the focus moved off the email field")
        said("done")
    }

    /// The email address's return key says Next (`TextInput.action` "next"): Return there submits nothing and moves the
    /// focus on to the PIN, which takes the keyboard, kept up; then the focus moved off.
    func testNext() {
        let email = app.textFields["Email"]
        press(email, "the email field")
        let keyboard = keyboardUp("the email field tapped")
        XCTAssertTrue(hasKey(keyboard, "next"), "the return key does not say next: \(keysOf(keyboard))")
        app.typeText("\n")
        said("Return in the email field")
        let pin = app.secureTextFields["PIN"]
        let moved = XCTNSPredicateExpectation(predicate: NSPredicate(format: "hasKeyboardFocus == true"), object: pin)
        XCTAssertEqual(XCTWaiter().wait(for: [moved], timeout: 10), .completed,
                       "Next in the email field did not give the PIN the keyboard")
        XCTAssertTrue(app.keyboards.firstMatch.exists, "Next in the email field put the keyboard away")
        said("the PIN has the keyboard")
        press(app.buttons["Stop typing"], "Stop typing")
        keyboardDown("the focus moved off the PIN field")
        said("done")
    }

    /// A hidden PIN on the number pad (`secure`, `numeric`): a secure text field, digits and no letters on its keyboard.
    func testPin() {
        let pin = app.secureTextFields["PIN"]
        XCTAssertTrue(pin.waitForExistence(timeout: 10), "the PIN is not a secure text field")
        press(pin, "the PIN field")
        let keyboard = keyboardUp("the PIN field tapped")
        XCTAssertTrue(hasKey(keyboard, "5"), "the PIN's keyboard has no 5: \(keysOf(keyboard))")
        XCTAssertFalse(hasKey(keyboard, "q"), "the PIN's keyboard has letters: \(keysOf(keyboard))")
        said("number pad")
        app.typeText("1234")
        XCTAssertNotEqual(pin.value as? String, "1234", "the PIN shows what is typed")
        said("typed 1234")
        press(app.buttons["Stop typing"], "Stop typing")
        keyboardDown("the focus moved off the PIN field")
        said("done")
    }

    /// NaboTV's DeviceField: a bare InputView in a box the focus stops on, its return key "search" heard as its action
    /// (onInputAction), the keyboard put away first (onInputDone), as Android's action key is heard.
    func testSearch() {
        press(app.textFields["Search"], "the search box")
        let keyboard = keyboardUp("the search box pressed")
        XCTAssertTrue(hasKey(keyboard, "search"), "the return key does not say search: \(keysOf(keyboard))")
        app.typeText("dune\n")
        keyboardDown("the search key")
        said("done")
    }

    /// The app giving a field the keyboard itself (`focusInput(true)`: "Edit name" focuses the name field and starts
    /// editing it), with no tap on the field: the keyboard up and in it, "!" typed after its words. The keyboard is left
    /// up for the script's input method (`mark`, `unmark`).
    func testEditName() {
        press(app.buttons["Edit name"], "Edit name")
        _ = keyboardUp("Edit name pressed")
        let name = app.textFields["Name"]
        XCTAssertTrue(hasFocus(name), "the name field does not have the keyboard the app gave it")
        app.typeText("!")
        said("typed !")
        said("done")
    }

    /// The keyboard taken away by the app (the focus moved off the field typed in).
    func testStop() {
        press(app.buttons["Stop typing"], "Stop typing")
        keyboardDown("Stop typing")
        said("done")
    }

    /// A box of lines at the foot of the screen, under where the keyboard comes up: tapped, the page laid out above the
    /// keyboard and scrolled to it, so it is in sight; five lines typed, Return a line break (the keyboard stays), and
    /// the box, grown, still above the keyboard.
    func testNotes() {
        let notes = app.textViews["Notes"]
        press(notes, "the notes box")
        let keyboard = keyboardUp("the notes box tapped")
        sleep(1)
        XCTAssertTrue(hasFocus(notes), "the notes box does not have the keyboard")
        XCTAssertLessThanOrEqual(notes.frame.maxY, keyboard.frame.minY + 2,
                                 "the notes box (\(notes.frame)) is under the keyboard (\(keyboard.frame))")
        said("notes above the keyboard: \(Int(notes.frame.maxY)) <= \(Int(keyboard.frame.minY))")
        app.typeText("one\ntwo\nthree\nfour\nfive")
        sleep(1)
        XCTAssertTrue(app.keyboards.firstMatch.exists, "Return in the notes box put the keyboard away")
        XCTAssertEqual(notes.value as? String, "one\ntwo\nthree\nfour\nfive", "the notes box's words")
        XCTAssertLessThanOrEqual(notes.frame.maxY, keyboard.frame.minY + 2,
                                 "the notes box, grown (\(notes.frame)), is under the keyboard (\(keyboard.frame))")
        said("notes grown above the keyboard: \(Int(notes.frame.maxY)) <= \(Int(keyboard.frame.minY))")
        said("done")
    }
}

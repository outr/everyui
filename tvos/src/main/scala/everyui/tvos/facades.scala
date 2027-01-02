package everyui.tvos

import everyui.compiler.api.native

/** A UIKit view — an opaque handle. */
@native
class SGNode

/** everyui's tvOS support runtime (`swift/runtime/UniversalRuntime.swift`,
  * built into the app by tools/tvos-run.sh).
  *
  * Every primitive the render seam needs, as a plain Swift function over `V`.
  * Each facade below is `@native`, so the compiler emits the call verbatim and emits
  * NO code for the declaration — `uiSetText(n, s)` in Scala is `uiSetText(n, s)`
  * in the channel. The web backend declares the same nine names against a DOM
  * element (see `web/.../everyui/dom/facades.scala`), which is why the shared
  * `RenderNode` implementations stay line-for-line parallel.
  */
@native object uiRoot {
  def apply(): SGNode = native.value
}
@native object uiText {
  def apply(): SGNode = native.value
}
@native object uiGetText {
  def apply(node: SGNode): String = native.value
}
@native object uiSetText {
  def apply(node: SGNode, text: String): Unit = native.value
}
@native object uiGetX {
  def apply(node: SGNode): Double = native.value
}
@native object uiSetX {
  def apply(node: SGNode, x: Double): Unit = native.value
}
@native object uiGetY {
  def apply(node: SGNode): Double = native.value
}
@native object uiSetY {
  def apply(node: SGNode, y: Double): Unit = native.value
}
@native object uiImage {
  def apply(uri: String, width: Double, height: Double): SGNode = native.value
}
@native object uiGetRotation {
  def apply(node: SGNode): Double = native.value
}
@native object uiSetRotation {
  def apply(node: SGNode, radians: Double): Unit = native.value
}
/** Drawn larger or smaller about the node's own centre. */
@native object uiSetScale {
  def apply(node: SGNode, factor: Double): Unit = native.value
}
/** The whole app drawn `factor` times its size, from the screen's top left (everyui.theme.UiScale). */
@native object uiSetRootScale {
  def apply(factor: Double): Unit = native.value
}
@native object uiSetFontSize {
  def apply(node: SGNode, size: Double): Unit = native.value
}
@native object uiScreenWidth {
  def apply(): Double = native.value
}
@native object uiScreenHeight {
  def apply(): Double = native.value
}
@native object uiAppend {
  def apply(parent: SGNode, child: SGNode): Unit = native.value
}
@native object uiLog {
  def apply(message: String): Unit = native.value
}
/** Milliseconds since channel start — the animation clock. */
@native object uiTicks {
  def apply(): Double = native.value
}
/** `f` once `seconds` have passed, on the main queue. */
@native object uiAfter {
  def apply(seconds: Double, f: () => Unit): Unit = native.value
}
/** `f` on the main queue's next turn, after what runs now. */
@native object uiLater {
  def apply(f: () => Unit): Unit = native.value
}
/** Run `tick` once per render frame (a `CADisplayLink`). */
@native object uiAnimate {
  def apply(tick: () => Unit): Unit = native.value
}
/** The math intrinsics, through the runtime. */
/** A number from 0 up to 1, at random. */
@native object uiRandom {
  def apply(): Double = native.value
}
@native object uiSqrt {
  def apply(x: Double): Double = native.value
}
@native object uiPow {
  def apply(x: Double, y: Double): Double = native.value
}
@native object uiSin {
  def apply(x: Double): Double = native.value
}
@native object uiCos {
  def apply(x: Double): Double = native.value
}
/** `"#rrggbb"` onto a Label's color. */
@native object uiSetColor {
  def apply(node: SGNode, hex: String): Unit = native.value
}
/** An edge `width` each side round a label's letters in `hex`, or none for "". */
@native object uiSetTextOutline {
  def apply(node: SGNode, width: Double, hex: String): Unit = native.value
}
/** Extra space after each letter of a label, in points (0 for the face's own). */
@native object uiSetLetterSpacing {
  def apply(node: SGNode, px: Double): Unit = native.value
}
/** A label's face made italic: its own italic where it has one, else its letters slanted. */
@native object uiSetItalic {
  def apply(node: SGNode): Unit = native.value
}
/** A face by its file in the bundle's `fonts/` (the system's at the CSS weight where it has no such file), and a size
  * in points (the label's own for 0). */
@native object uiSetFont {
  def apply(node: SGNode, file: String, weight: Int, size: Double): Unit = native.value
}
/** The node's laid-out bounding box. */
@native object uiGetWidth {
  def apply(node: SGNode): Double = native.value
}
@native object uiGetHeight {
  def apply(node: SGNode): Double = native.value
}
/** An edge `width` wide in `hex` inside the node's box, under what it holds, or none for "". */
@native object uiSetBorder {
  def apply(node: SGNode, width: Double, hex: String): Unit = native.value
}
/** A gradient over the node's box: at `angle` degrees where `radius` is negative, else round `x`, `y`; none for "". */
@native object uiSetGradient {
  def apply(node: SGNode, angle: Double, x: Double, y: Double, radius: Double, stops: String): Unit = native.value
}
/** A label's letters painted with a gradient, or in their own colour for "". */
@native object uiSetTextGradient {
  def apply(node: SGNode, angle: Double, stops: String): Unit = native.value
}
/** How much of the node shows, by the cover of a gradient given as `uiSetGradient`'s is; whole for "". */
@native object uiSetMask {
  def apply(node: SGNode, angle: Double, x: Double, y: Double, radius: Double, stops: String): Unit = native.value
}
/** The node's ends faded to clear over `start` and `end`: left and right where `horizontal`, else top and bottom. */
@native object uiSetEdgeFade {
  def apply(node: SGNode, horizontal: Boolean, start: Double, end: Double): Unit = native.value
}
/** The node drawn `share` darker, from 0 to 1. */
@native object uiSetDarken {
  def apply(node: SGNode, share: Double): Unit = native.value
}
/** What is behind the node blurred by a gaussian of deviation `radius`, or not for 0. */
@native object uiSetBackdropBlur {
  def apply(node: SGNode, radius: Double): Unit = native.value
}
/** A drawing's figure `index`: a path of steps `kinds` ("MLCZ") over `values`, filled and stroked in colours, "" none. */
@native object uiFigure {
  def apply(node: SGNode, index: Int, kinds: String, values: List[Double], fill: String, stroke: String, width: Double,
            evenOdd: Boolean): Unit = native.value
}
/** A drawing left with `count` figures. */
@native object uiFigures {
  def apply(node: SGNode, count: Int): Unit = native.value
}
/** A node's motions stopped. */
@native object uiMotionStop {
  def apply(node: SGNode): Unit = native.value
}
/** A node's property (`everyui.motion.Track`) moved through keys at `at` of each cycle of `seconds`, until stopped. */
@native object uiMotion {
  def apply(node: SGNode, index: Int, property: String, seconds: Double, delay: Double, at: List[Double],
            a: List[Double], b: List[Double]): Unit = native.value
}
/** A label's words as styled runs, 17 strings each (`RenderNode.setRuns`). */
@native object uiSetRuns {
  def apply(node: SGNode, fields: List[String]): Unit = native.value
}
/** Whether the pictures among a label's words that have more than one frame move (`RenderNode.setRunsPlaying`). */
@native object uiSetRunsPlaying {
  def apply(node: SGNode, on: Boolean): Unit = native.value
}
/** What a link in a label's words is followed by, given its address. */
@native object uiFollowRuns {
  def apply(node: SGNode, follow: String => Unit): Unit = native.value
}
/** Asked of a link held (its address, words, title and where, in the app's units): whether a menu went up for it. */
@native object uiOnLinkHeld {
  def apply(held: (String, String, String, Double, Double) => Boolean): Unit = native.value
}
/** The letter of a label's words under `x`, `y` in its own box, or -1. */
@native object uiLetterAt {
  def apply(node: SGNode, x: Double, y: Double): Int = native.value
}
/** Where a label's words from `from` up to `to` are: left, top, width and height of each stretch of a line in turn. */
@native object uiWordBoxes {
  def apply(node: SGNode, from: Int, to: Int): List[Double] = native.value
}
/** The selected words' answers: `copy` them, and the edit menu's two words, Copy and Select all. */
@native object uiOnWords {
  def apply(copy: () => Unit, menu: () => List[String]): Unit = native.value
}
/** Whether the words of the node, and those under it, can be selected. */
@native object uiSetSelectable {
  def apply(node: SGNode, on: Boolean): Unit = native.value
}
/** What the node is when words selected across it are copied (`Component.copyAs`). */
@native object uiSetCopyAs {
  def apply(node: SGNode, tag: String): Unit = native.value
}
/** Every word under the node selected. */
@native object uiSelectWords {
  def apply(node: SGNode): Unit = native.value
}
/** Whether the node holds some of the words selected. */
@native object uiHoldsWords {
  def apply(node: SGNode): Boolean = native.value
}
/** The words selected, each label's a line apart. */
@native object uiWordsText {
  def apply(): String = native.value
}
/** The selection's outline, four strings a line of it (`everyui.render.TextSelection`). */
@native object uiWordsOutline {
  def apply(): List[String] = native.value
}
/** A label's or a field's tab stops `columns` of its face apart. */
@native object uiSetTabSize {
  def apply(node: SGNode, columns: Int): Unit = native.value
}
/** A variable face's optical sizing ("auto", "none", "") and its axes, as CSS writes them. */
@native object uiSetFontAxes {
  def apply(node: SGNode, optical: String, variations: String): Unit = native.value
}
/** The shadows under the node's box, as `everyui.Shadow.encode` writes them, or none for "". */
@native object uiSetShadows {
  def apply(node: SGNode, layers: String): Unit = native.value
}
/** A ring in `hex` outside the node's box (2.5 wide and 2 out where negative), or none for "". */
@native object uiSetFocusRing {
  def apply(node: SGNode, hex: String, width: Double, offset: Double): Unit = native.value
}
/** A Label's text width at exactly `size` pixels of the face at `uri`. */
@native object uiTextWidth {
  def apply(node: SGNode, uri: String, size: Double): Double = native.value
}
/** A transparent `Rectangle`: a group that can also paint a background. */
@native object uiContainer {
  def apply(): SGNode = native.value
}
@native object uiSetWidth {
  def apply(node: SGNode, width: Double): Unit = native.value
}
@native object uiSetHeight {
  def apply(node: SGNode, height: Double): Unit = native.value
}
/** `"#rrggbb"`, or `""` for transparent. */
@native object uiSetBackgroundColor {
  def apply(node: SGNode, hex: String): Unit = native.value
}
@native object uiSetImageSource {
  def apply(node: SGNode, uri: String): Unit = native.value
}
@native object uiRemove {
  def apply(node: SGNode): Unit = native.value
}
/** `f` told whether the picture the node was given last is drawn: (true, false) as it comes, (false, false) as it fails
  * (nothing is drawn then: the one before it went as this one was asked for); and nobody told any more. */
@native object uiHearImage {
  def apply(node: SGNode, f: (Boolean, Boolean) => Unit): Unit = native.value
}
@native object uiUnhearImage {
  def apply(node: SGNode): Unit = native.value
}
/** Whether the node's picture moves, where it has more than one frame. */
@native object uiSetImagePlaying {
  def apply(node: SGNode, on: Boolean): Unit = native.value
}
/** Whether the node's picture is smoothed as it is drawn larger than it is. */
@native object uiSetImageSmooth {
  def apply(node: SGNode, on: Boolean): Unit = native.value
}
/** `f` told whether the picture the node has moves: at once, and as another takes its place. */
@native object uiHearImageMoves {
  def apply(node: SGNode, f: Boolean => Unit): Unit = native.value
}
/** Load `uri` and report its natural size. */
@native object uiLoadImage {
  def apply(uri: String, loaded: (Double, Double) => Unit): Unit = native.value
}
/** A text file as UTF-8 (a path in the bundle, a `file:` URL or an http(s) one), read off the main thread and given to
  * `done` on it; "" where it is not there or will not read, which is logged. */
@native object uiReadTextThen {
  def apply(path: String, done: String => Unit): Unit = native.value
}
/** An ARB file's messages, parsed natively, its metadata left out ("" is none). */
@native object uiArbMessages {
  def apply(text: String): Map[String, String] = native.value
}
/** Both coordinates at once. */
@native object uiSetTranslation {
  def apply(node: SGNode, x: Double, y: Double): Unit = native.value
}
/** An iPhone's selection tick (UISelectionFeedbackGenerator); nothing on an Apple TV. */
@native object uiHapticTick {
  def apply(): Unit = native.value
}
/** Whether Reduce Motion is on in Accessibility. */
@native object uiReduceMotion {
  def apply(): Boolean = native.value
}
/** Seconds from `--freeze=` on the launch, or -1. */
@native object uiFreezeSeconds {
  def apply(): Double = native.value
}
/** `--<name>=value` on the launch, or "". */
@native object uiLaunchArg {
  def apply(name: String): String = native.value
}
/** Exit the process. */
@native object uiQuit {
  def apply(): Unit = native.value
}
/** Rounded corners; a SceneGraph Rectangle has none, so the Roku ignores it. */
@native object uiSetRadius {
  def apply(node: SGNode, radius: Double): Unit = native.value
}
/** Milliseconds since the epoch as local `yyyy-MM-dd HH:mm:ss`. */
@native object uiLocalDateTime {
  def apply(millis: Double): String = native.value
}
/** How far the device's clock is ahead of UTC at `millis`, in milliseconds. */
@native object uiZoneOffset {
  def apply(millis: Double): Double = native.value
}
/** The time zone the device is in, as IANA names it ("America/Chicago"). */
@native object uiTimeZone {
  def apply(): String = native.value
}
/** Whether the menu just asked for was put up (`Pointer.menuAnswered`), for a hold passed up to what has one. */
@native object uiMenuAnswered {
  def apply(on: Boolean): Unit = native.value
}
/** A pointer event of `kind` on the node, if the platform has a pointer. */
@native object uiOnPointer {
  def apply(node: SGNode, kind: String, f: (Double, Double) => Unit): Unit = native.value
}
/** Every key, by the web's name, pressed or released. */
@native object uiOnKey {
  def apply(f: (String, Boolean) => Boolean): Unit = native.value
}
/** Clip the node to `width` by `height`. */
@native object uiSetClip {
  def apply(node: SGNode, width: Double, height: Double): Unit = native.value
}
/** Let what the node holds show past it again (`uiSetClip` undone). */
@native object uiClearClip {
  def apply(node: SGNode): Unit = native.value
}
/** Draw the node past the root's edges, to the window's, or keep it to them (an iPhone's or an iPad's safe area). */
@native object uiSetPastScreen {
  def apply(node: SGNode, on: Boolean): Unit = native.value
}
/** The window round the root in `hex` while a dialog's sheet covers the screen, "" for its own. */
@native object uiSetEdges {
  def apply(hex: String): Unit = native.value
}
/** Whether the node and everything under it is drawn. */
@native object uiSetVisible {
  def apply(node: SGNode, visible: Boolean): Unit = native.value
}
/** How opaque the node and all it holds are drawn, 0 to 1. */
@native object uiSetOpacity {
  def apply(node: SGNode, opacity: Double): Unit = native.value
}
/** The character at a Unicode code point, as a string. */
@native object uiChr {
  def apply(codePoint: Int): String = native.value
}
/** New words from the platform's keyboard: a text field in a dialog, headed `title`, holding `value`, hiding what is
  * typed when `secure`, asking for `autofill` (an `autocomplete` token, as its `textContentType`); `done` hears the
  * words when it is closed with Done. */
@native object uiEditText {
  def apply(title: String, value: String, secure: Boolean, autofill: String, done: String => Unit): Unit = native.value
}
/** A document the device kept between launches (under Caches), or "" where there is none — which a cache the system
  * emptied and a document never written are both allowed to be. */
@native object uiStoreGet {
  def apply(space: String, key: String): String = native.value
}
/** Forget one document. */
@native object uiStoreDelete {
  def apply(space: String, key: String): Unit = native.value
}
/** The keys a space holds. */
@native object uiStoreKeys {
  def apply(space: String): List[String] = native.value
}
/** Forget every document in a space. */
@native object uiStoreClear {
  def apply(space: String): Unit = native.value
}
/** The viewer's caption setting as MediaAccessibility has it ("On", "Automatic", "Off") and the first language they
  * prefer captions in ("" for none); a change heard (`uiCaptionsListen`, an id to stop it with) and no longer. */
@native object uiCaptionsMode {
  def apply(): String = native.value
}
@native object uiCaptionsLanguage {
  def apply(): String = native.value
}
@native object uiCaptionsListen {
  def apply(changed: () => Unit): Int = native.value
}
@native object uiCaptionsUnlisten {
  def apply(id: Int): Unit = native.value
}
/** `resumed()` when the application is active again and `away()` when it resigns active or goes into the background
  * (UIApplication's notifications), from the first call on; a later call changes nothing. */
@native object uiOnLifecycle {
  def apply(resumed: () => Unit, away: () => Unit): Unit = native.value
}
/** `warned()` each time the system warns the app that memory is short (UIApplication's memory warning), from the first
  * call on; a later call changes nothing. */
@native object uiOnMemoryWarning {
  def apply(warned: () => Unit): Unit = native.value
}
/** A page of the web (everyui.component.WebView): a WKWebView on iOS, lent `window.<bridge>.postMessage(string)`; on
  * tvOS, which has no WebKit, an empty view, and every call after it does nothing (`uiWebViews` is false there). */
@native object uiWebViews {
  def apply(): Boolean = native.value
}
@native object uiWebPrewarm {
  def apply(): Unit = native.value
}
@native object uiWeb {
  def apply(bridge: String): SGNode = native.value
}
/** Show `url`: a path the app's bundle holds is that file, a site-absolute one it does not is `origin`'s. */
@native object uiWebLoad {
  def apply(node: SGNode, url: String, origin: String): Unit = native.value
}
@native object uiWebAgent {
  def apply(node: SGNode, agent: String): Unit = native.value
}
/** Sandboxed (`on`) with `flags` allowed, by commas, and the page loaded again. */
@native object uiWebSandbox {
  def apply(node: SGNode, on: Boolean, flags: String): Unit = native.value
}
@native object uiWebHearSandboxed {
  def apply(node: SGNode, on: Boolean): Unit = native.value
}
@native object uiWebClear {
  def apply(node: SGNode, clear: Boolean): Unit = native.value
}
/** What the page is drawn on where it is not clear, a colour as #rrggbb (WebView's ground). */
@native object uiWebGround {
  def apply(node: SGNode, colour: String): Unit = native.value
}
/** Told as the page last shown has finished loading, whether it loaded or not (WebKit says no first paint). */
@native object uiWebOnLoaded {
  def apply(node: SGNode, f: () => Unit): Unit = native.value
}
/** Told the page's address as each navigation of its top document commits (WebView.address); never a sandboxed one's. */
@native object uiWebOnAddress {
  def apply(node: SGNode, f: String => Unit): Unit = native.value
}
/** Asked (`on`) of each address the page's top document is about to go to, before anything is sent there: true, and it
  * does not go (WebView.stopAt). */
@native object uiWebStopAt {
  def apply(node: SGNode, on: Boolean, f: String => Boolean): Unit = native.value
}
/** The page in a data store of its own, kept in memory alone and gone with it (WebView.fresh), or back in the shared one:
  * nothing is loaded in it until the next uiWebLoad. */
@native object uiWebFresh {
  def apply(node: SGNode, on: Boolean): Unit = native.value
}
/** The page made the first to answer a hardware keyboard's keys (`on`), or the app again where it was. */
@native object uiWebFocus {
  def apply(node: SGNode, on: Boolean): Unit = native.value
}
/** The colour scheme ("light" or "dark") sandboxed pages' framing documents are in: the theme's, put on each shown. */
@native object uiWebScheme {
  def apply(scheme: String): Unit = native.value
}
@native object uiWebRun {
  def apply(node: SGNode, script: String): Unit = native.value
}
@native object uiWebAsk {
  def apply(node: SGNode, id: Int, request: String): Boolean = native.value
}
@native object uiWebOnMessage {
  def apply(node: SGNode, f: String => Unit): Unit = native.value
}
@native object uiWebOnReply {
  def apply(node: SGNode, f: (Int, String) => Unit): Unit = native.value
}
/** Told as the page last shown first draws something; never a sandboxed one's. */
@native object uiWebOnPainted {
  def apply(node: SGNode, f: () => Unit): Unit = native.value
}
/** Told as the page comes to have the keyboard's keys or to have them no more, and whether it has them. */
@native object uiWebOnKeys {
  def apply(node: SGNode, f: () => Unit): Unit = native.value
}
@native object uiWebHasKeys {
  def apply(node: SGNode): Boolean = native.value
}
/** Told (`on`) what each frame inside the page posts to its window, with the frame's origin first. */
@native object uiWebOnFrames {
  def apply(node: SGNode, on: Boolean, f: (String, String) => Unit): Unit = native.value
}
/** Told of each file the page downloads, as its answer comes: a number for it, its address, its Content-Disposition, its
  * type, the name WebKit would give it, and its size, below 0 where the answer did not say. */
@native object uiWebOnDownload {
  def apply(node: SGNode, f: (Int, String, String, String, String, Double) => Unit): Unit = native.value
}
/** The download of that number handed to the system's sheet as `name`, once it is all in. */
@native object uiWebSaveDownload {
  def apply(id: Int, name: String): Unit = native.value
}
/** Files dragged from another app may be dropped on the node: `over(whether they are there, x, y)` as they come, move and
  * go; then each that lands to `file`, as uiFilePick's is, and `dropped(x, y)`. */
@native object uiFileOnDrop {
  def apply(node: SGNode, over: (Boolean, Double, Double) => Unit, file: (String, String, Double, String) => Unit,
            dropped: (Double, Double) => Unit): Unit = native.value
}
/** Files kept on the device by space and name (everyui.render.Downloads): where one is, one fetched ("" where it could not
  * be), what a space holds (each name and its size in turn), and all of it gone. */
@native object uiKeptAddress {
  def apply(space: String, name: String): String = native.value
}
@native object uiKeptFetch {
  def apply(url: String, space: String, name: String, done: String => Unit): Unit = native.value
}
@native object uiKeptList {
  def apply(space: String, got: List[String] => Unit): Unit = native.value
}
@native object uiKeptDrop {
  def apply(space: String, done: () => Unit): Unit = native.value
}
/** Whether guests run in embeds here: on an iPhone or an iPad, where the app's bundle has one's files. */
@native object uiEmbedsHere {
  def apply(): Boolean = native.value
}
/** A web guest in a view of its own: `page` of the files under `root` in the app's bundle, `script` its end of the
  * channel (everyui.component.EmbedGuest). */
@native object uiGuest {
  def apply(name: String, root: String, page: String, script: String): SGNode = native.value
}
@native object uiGuestId {
  def apply(node: SGNode): String = native.value
}
@native object uiGuestSend {
  def apply(node: SGNode, message: String): Unit = native.value
}
@native object uiGuestHear {
  def apply(node: SGNode, f: String => Unit): Unit = native.value
}
/** Told true as the guest is pressed in. */
@native object uiGuestOnFocus {
  def apply(node: SGNode, f: Boolean => Unit): Unit = native.value
}
/** A keyboard's keys given to the guest, or taken back. */
@native object uiGuestFocus {
  def apply(node: SGNode, on: Boolean): Unit = native.value
}
@native object uiGuestRelease {
  def apply(node: SGNode): Unit = native.value
}
/** The name of the embed whose guest has the keys, "" for none. */
@native object uiKeysGuest {
  def apply(): String = native.value
}
/** Heard no more, its page stopped and left on about:blank, and taken off the screen. */
@native object uiWebRelease {
  def apply(node: SGNode): Unit = native.value
}
/** What the app runs on, by UIKit's idiom: "tv", "phone", "pad", "mac", "vision" or "car". */
@native object uiIdiom {
  def apply(): String = native.value
}
/** What the device calls itself ("iPhone", "iPad", "Apple TV"), and the hardware's name for itself ("iPhone18,1"). */
@native object uiDeviceName {
  def apply(): String = native.value
}
/** The system's version, as UIDevice has it ("26.0"). */
@native object uiOsVersion {
  def apply(): String = native.value
}
@native object uiDeviceModel {
  def apply(): String = native.value
}
/** The bundle's CFBundleVersion as a number, and its CFBundleShortVersionString. */
@native object uiAppVersion {
  def apply(): Int = native.value
}
@native object uiAppVersionName {
  def apply(): String = native.value
}
/** The first language the person prefers, as a BCP 47 tag. */
@native object uiLanguage {
  def apply(): String = native.value
}
/** The system's "light" or "dark", and `f` told each as it changes. */
@native object uiColorScheme {
  def apply(): String = native.value
}
@native object uiOnColorScheme {
  def apply(f: String => Unit): Unit = native.value
}
/** Points to a unit: 1 but on an Apple TV the app lays out at a height of its own (sbt-everyui's `AppleApp.tvHeight`). */
@native object uiUnitPoints {
  def apply(): Double = native.value
}
/** Screen pixels to a point. */
@native object uiScreenScale {
  def apply(): Double = native.value
}
/** The safe area the root is placed inside, in points, at one edge: 0 top, 1 right, 2 bottom, 3 left. */
@native object uiSafeInset {
  def apply(edge: Int): Double = native.value
}
/** `f` each time the root changes size (a rotation, a split view). */
@native object uiOnResize {
  def apply(f: () => Unit): Unit = native.value
}
/** Whether a hardware keyboard is attached, and a mouse or a trackpad. */
@native object uiHasKeyboard {
  def apply(): Boolean = native.value
}
@native object uiHasPointer {
  def apply(): Boolean = native.value
}
/** The event being reported: one of its modifiers (0 ctrl, 1 meta, 2 alt, 3 shift), whether a finger made it, and
  * its button. */
@native object uiModifier {
  def apply(which: Int): Boolean = native.value
}
/** What Option makes of the key being reported: the letter or digit it is without it, a line's end, and the character
  * it types ("Dead" for an accent), or "". */
@native object uiOptionKey {
  def apply(): String = native.value
}
@native object uiPointerFinger {
  def apply(): Boolean = native.value
}
@native object uiPointerButton {
  def apply(): Int = native.value
}
/** The hold the view hears is only watched (`only`), and left to what it is in. */
@native object uiWatchesHold {
  def apply(node: SGNode, only: Boolean): Unit = native.value
}
/** A view that scrolls its content down or across: a finger's drag along it is its own. */
@native object uiSetScrollable {
  def apply(node: SGNode, vertical: Boolean, horizontal: Boolean): Unit = native.value
}
// ---- what hands and ears meet (swift/runtime/HandsRuntime.swift) ----
/** Where a scroll's content is, from its top or its left, and how far it can go: its thin mark shown as that moves, and
  * a drag it cannot take left to the scroll it is in. */
@native object uiSetScrolled {
  def apply(node: SGNode, at: Double, furthest: Double): Unit = native.value
}
/** Whether a scroll's thin mark shows, and its colour ("" the system's). */
@native object uiSetScrollMark {
  def apply(node: SGNode, on: Boolean): Unit = native.value
}
@native object uiSetScrollMarkColor {
  def apply(node: SGNode, hex: String): Unit = native.value
}
/** A flick still carries the node's content on, or no longer: a finger put down in it then stops it and taps nothing. */
@native object uiSetGliding {
  def apply(node: SGNode, on: Boolean): Unit = native.value
}
/** Whether the wheel's turn being heard is a trackpad's, in its own pixels; and what of it went unused, in bits (2
  * across, 4 down), said after it is heard. */
@native object uiWheelFine {
  def apply(): Boolean = native.value
}
@native object uiWheelLeft {
  def apply(bits: Int): Unit = native.value
}
/** `f` told whether the pointer is over the node as what is under a still one moves. */
@native object uiOnOver {
  def apply(node: SGNode, f: Boolean => Unit): Unit = native.value
}
/** The words a pointer resting on the node shows, and its shape over it by its CSS name; "" for none. */
@native object uiSetTooltip {
  def apply(node: SGNode, text: String): Unit = native.value
}
@native object uiSetCursor {
  def apply(node: SGNode, name: String): Unit = native.value
}
/** Those tips held back while the app's own shows. */
@native object uiPlainTips {
  def apply(held: Boolean): Unit = native.value
}
/** Whether the key being reported is one held down repeating. */
@native object uiKeyRepeat {
  def apply(): Boolean = native.value
}
/** The shortcuts iPadOS lists while Command is held, asked for as it wants them: three strings each, what it is called,
  * its key by the web's name and the modifiers with it ("m", "c", "a", "s"). */
@native object uiOnShortcuts {
  def apply(f: () => List[String]): Unit = native.value
}
/** What labels the node, or describes it, on the screen (null for nothing): its words read by VoiceOver as it comes to
  * the node, where the node has none of its own, or after its own description. */
@native object uiSetLabelledBy {
  def apply(node: SGNode, by: SGNode): Unit = native.value
}
@native object uiSetDescribedBy {
  def apply(node: SGNode, by: SGNode): Unit = native.value
}
/** The node up as a dialog, which VoiceOver stays in (accessibilityViewIsModal). */
@native object uiSetModal {
  def apply(node: SGNode, on: Boolean): Unit = native.value
}

/** A view that drags itself keeps a drag from the scroll it is in. */
@native object uiSetTouchDrags {
  def apply(node: SGNode, on: Boolean): Unit = native.value
}
/** A finger's tap a little outside a view is the view's; and the rule for how near is near enough (`TapSlop.distance`:
  * the finger, then the view's left, top, width and height). */
@native object uiSetTapReach {
  def apply(node: SGNode, on: Boolean): Unit = native.value
}
@native object uiOnTapReach {
  def apply(f: (Double, Double, Double, Double, Double, Double) => Double): Unit = native.value
}
/** `f(message, stack)` for each error nothing caught (the program's, Objective-C's, and the crash the last run ended
  * on); how many this run has seen. */
@native object uiOnError {
  def apply(f: (String, String) => Unit): Unit = native.value
}
@native object uiErrorsSeen {
  def apply(): Int = native.value
}
/** Whether the Swift was compiled with `-D EVERYUI_DRIVE` or `-D DEBUG`: a build made to be tried. */
@native object uiDebugBuild {
  def apply(): Boolean = native.value
}
/** Whether this build takes a test's input (compiled with `-D EVERYUI_DRIVE` and launched with `--drive=<port>`), and
  * the program's answer to each line it is sent. */
@native object uiDriveOn {
  def apply(): Boolean = native.value
}
@native object uiOnDrive {
  def apply(f: String => String): Unit = native.value
}
/** `text` on the pasteboard with `html` beside it where it is not "", and the pasteboard's text ("" for none): on an
  * iPhone or an iPad; an Apple TV has no pasteboard. */
@native object uiClipboardSet {
  def apply(text: String, html: String): Unit = native.value
}
@native object uiClipboardGet {
  def apply(): String = native.value
}
/** `url` opened by the system (the browser, or the app that owns the address), logged where nothing opens it, and
  * `done` told whether it was. */
@native object uiOpenUrl {
  def apply(url: String, done: Boolean => Unit): Unit = native.value
}
/** The text size the person chose (Dynamic Type) as a scale of the default, and `f` told it each time it changes: on
  * an iPhone or an iPad; 1 on an Apple TV. */
@native object uiTextScale {
  def apply(): Double = native.value
}
@native object uiOnTextScale {
  def apply(f: Double => Unit): Unit = native.value
}
/** The screen kept on, or let dim and lock again (the system's idle timer). */
@native object uiKeepAwake {
  def apply(on: Boolean): Unit = native.value
}
/** Words read out by VoiceOver, where it is on. */
@native object uiAnnounce {
  def apply(words: String): Unit = native.value
}
/** A value kept across launches (UserDefaults), "" for none; "" kept forgets it. */
@native object uiSettingGet {
  def apply(name: String): String = native.value
}
@native object uiSettingPut {
  def apply(name: String, value: String): Unit = native.value
}
/** A value kept across launches (UserDefaults) and written to disk before this returns (`synchronize`); whether it was. */
@native object uiSettingPutNow {
  def apply(name: String, value: String): Boolean = native.value
}
/** A value kept across launches in the Keychain, "" for none; "" kept forgets it. */
@native object uiSecretGet {
  def apply(name: String): String = native.value
}
@native object uiSecretPut {
  def apply(name: String, value: String): Unit = native.value
}

// ---- pictures: loaded, decoded at their size, tinted and blurred (UniversalRuntime.swift's Pictures) ----
/** The picture in one colour (`"#rrggbb"`), or as it is for "". */
@native object uiSetTint {
  def apply(node: SGNode, hex: String): Unit = native.value
}
/** A gaussian blur of deviation `radius` over an image node's picture. */
@native object uiSetBlur {
  def apply(node: SGNode, radius: Double): Unit = native.value
}
/** The program's SVG painter `(address, text, pixels)`, and its word on a picture that would not load
  * `(address, why)`. */
@native object uiPictureHooks {
  def apply(svg: (String, String, Double) => Unit, failed: (String, String) => Unit): Unit = native.value
}
/** A picture's bytes of a type held in memory: the address an image node shows them from. */
@native object uiPictureHold {
  def apply(bytes: Array[Byte], mime: String): String = native.value
}
/** The bytes held at an address let go, and the picture decoded from them; nothing for any other address. */
@native object uiPictureRelease {
  def apply(address: String): Unit = native.value
}
/** The User-Agent pictures are fetched with; URLSession's own for "". */
@native object uiPictureAgent {
  def apply(agent: String): Unit = native.value
}
/** Whether the app bundle holds a file at this path. */
@native object uiBundled {
  def apply(path: String): Boolean = native.value
}
/** The canvas an SVG is drawn on, `width` by `height` pixels, the art's own size `naturalWidth` by `naturalHeight`. */
@native object uiArtBegin {
  def apply(width: Double, height: Double, naturalWidth: Double, naturalHeight: Double): Unit = native.value
}
@native object uiArtMove {
  def apply(x: Double, y: Double): Unit = native.value
}
@native object uiArtLine {
  def apply(x: Double, y: Double): Unit = native.value
}
@native object uiArtCurve {
  def apply(x1: Double, y1: Double, x2: Double, y2: Double, x: Double, y: Double): Unit = native.value
}
@native object uiArtClose {
  def apply(): Unit = native.value
}
/** The path made so far filled, `red`, `green`, `blue` 0 to 255 and `alpha` 0 to 1. */
@native object uiArtFill {
  def apply(red: Double, green: Double, blue: Double, alpha: Double, evenOdd: Boolean): Unit = native.value
}
@native object uiArtStroke {
  def apply(red: Double, green: Double, blue: Double, alpha: Double, width: Double, cap: String,
            join: String): Unit = native.value
}
/** The width, or the height, in pixels of the picture written into the SVG being drawn at a `data:` address; 0 where it
  * cannot be decoded. */
@native object uiArtPictureSide {
  def apply(data: String, high: Boolean): Double = native.value
}
/** That picture drawn at `at` (x, y, width, height) through `matrix` (a to f), cut to `box` where `cut`, at `opacity`. */
@native object uiArtPicture {
  def apply(data: String, matrix: List[Double], at: List[Double], box: List[Double], cut: Boolean,
            opacity: Double): Unit = native.value
}

// ---- text: wrapped at a width, aligned, spaced, shadowed ----
/** Whether a label wraps at its width (as many lines as it takes) or keeps the lines its words were written with. */
@native object uiSetWraps {
  def apply(node: SGNode, on: Boolean): Unit = native.value
}
/** How tall a label's words are wrapped at `width`, as UIKit draws them. */
@native object uiTextHeight {
  def apply(node: SGNode, width: Double): Double = native.value
}
/** Where a label's lines sit ("start", "center", "end") and which way its words run ("", "auto", "ltr", "rtl"). */
@native object uiSetTextAlign {
  def apply(node: SGNode, align: String, direction: String): Unit = native.value
}
/** The app's reading direction, which every label's start follows. */
@native object uiSetDirection {
  def apply(rtl: Boolean): Unit = native.value
}
/** Each wrapped line `px` below the last (0: the face's own spacing). */
@native object uiSetLineHeight {
  def apply(node: SGNode, px: Double): Unit = native.value
}
/** A shadow behind a label's letters, or none for "". */
@native object uiSetTextShadow {
  def apply(node: SGNode, x: Double, y: Double, blur: Double, hex: String): Unit = native.value
}
/** Core Location's leave for the app: 0 not asked, 1 refused (or restricted), 2 while the app is in use, 3 always;
  * -1 where the device has no location for an app (an Apple TV). */
@native object uiLocationStatus {
  def apply(): Int = native.value
}
/** The location asked for, while in use or `always`, and `done` with the status after (`uiLocationStatus`). */
@native object uiLocationAsk {
  def apply(always: Boolean, done: Int => Unit): Unit = native.value
}
/** One fresh fix, as precise as asked, and `done` with it ("L,lat,lon,accuracy,altitude,heading,speed,time", an unknown
  * one empty), or "D" refused, "U" none in `timeout` seconds, "F,<message>". */
@native object uiLocationCurrent {
  def apply(precise: Boolean, timeout: Double, done: String => Unit): Unit = native.value
}
/** The last fix Core Location kept, as `uiLocationCurrent` gives one, or "" where there is none. */
@native object uiLocationLast {
  def apply(): String = native.value
}
/** Each fix `distance` metres from the last given to `heard` as `uiLocationCurrent` gives one, until
  * `uiLocationUnwatch` with the id answered. */
@native object uiLocationWatch {
  def apply(precise: Boolean, distance: Double, heard: String => Unit): Int = native.value
}
@native object uiLocationUnwatch {
  def apply(id: Int): Unit = native.value
}
/** The system's visits (CLVisit) to `heard`, as "A" (arrived) or "D" (departed) and
  * ",lat,lon,accuracy,arrivedMillis,departedMillis" (-1 where it has not departed), including those that woke the app;
  * whether they are monitored. */
@native object uiVisitsStart {
  def apply(heard: String => Unit): Boolean = native.value
}
@native object uiVisitsStop {
  def apply(): Unit = native.value
}
/** Whether VoiceOver is on: what it is given of a node is worked out only then. */
@native object uiVoiceOverOn {
  def apply(): Boolean = native.value
}
/** What VoiceOver reads of a node's view: whether it is an element of its own, or a group of others, its label, its traits by UIKit's names
  * ("button link header image adjustable searchField selected notEnabled"), its value and its hint. */
@native object uiAccess {
  def apply(node: SGNode, element: Boolean, group: Boolean, label: String, traits: String, value: String,
            hint: String): Unit = native.value
}
/** A node's view, and all under it, passed over by VoiceOver (accessibilityElementsHidden), or not. */
@native object uiReaderHidden {
  def apply(node: SGNode, hidden: Boolean): Unit = native.value
}
/** The app's focus landed on a node: VoiceOver's moves to its view (a layout change naming it), its label and hint
  * those given where they are not "", where VoiceOver is on. */
@native object uiReaderFocus {
  def apply(node: SGNode, label: String, hint: String): Unit = native.value
}
/** PDFs (swift/runtime/PdfRuntime.swift, over PDFKit): whether it is here, a document opened from its bytes (its
  * number, or -1 damaged, -2 locked), its pages and their sizes in points, a page drawn as a picture held in
  * memory (its address) and let go, a page's words ("word\tleft\ttop\twidth\theight" a line each), the document let
  * go. */
@native object uiPdfAvailable {
  def apply(): Boolean = native.value
}
@native object uiPdfOpen {
  def apply(bytes: Array[Byte]): Int = native.value
}
@native object uiPdfPages {
  def apply(doc: Int): Int = native.value
}
@native object uiPdfPageWidth {
  def apply(doc: Int, page: Int): Double = native.value
}
@native object uiPdfPageHeight {
  def apply(doc: Int, page: Int): Double = native.value
}
@native object uiPdfRender {
  def apply(doc: Int, page: Int, scale: Double): String = native.value
}
@native object uiPdfRelease {
  def apply(address: String): Unit = native.value
}
@native object uiPdfWords {
  def apply(doc: Int, page: Int): String = native.value
}
@native object uiPdfClose {
  def apply(doc: Int): Unit = native.value
}

// ---- a field of the platform's own: on an iPhone or an iPad a UITextField, or a UITextView for a box of lines, in a
// view of the runtime's (FieldBox, swift/runtime/UniversalRuntime.swift); an Apple TV's fields are words the platform's
// keyboard asks for (uiEditText), so on tvOS these make an empty view and do nothing ----
/** A field: hiding what is typed (`secure`), or a box of lines (`multiline`). */
@native object uiField {
  def apply(secure: Boolean, multiline: Boolean): SGNode = native.value
}
/** The keyboard given to the field (its touches its own while it has it) or taken away. */
@native object uiFieldFocus {
  def apply(node: SGNode, on: Boolean): Unit = native.value
}
/** What it says while it is empty. */
@native object uiFieldPlaceholder {
  def apply(node: SGNode, text: String): Unit = native.value
}
/** What it asks for, by its `autocomplete` token (`Autofill.token`, "" for nothing said): its `textContentType`, its
  * keyboard, and its capitals and corrections, none where `literal`; a number pad where `numeric`. */
@native object uiFieldHint {
  def apply(node: SGNode, token: String, literal: Boolean, numeric: Boolean): Unit = native.value
}
/** What the keyboard's return key says ("done", "search", "next", "go", "send"). */
@native object uiFieldAction {
  def apply(node: SGNode, action: String): Unit = native.value
}
/** Read-only (chosen and copied, never typed into, no keyboard), or a field again; out of use, or in use again. */
@native object uiFieldReadOnly {
  def apply(node: SGNode, on: Boolean): Unit = native.value
}
@native object uiFieldEnabled {
  def apply(node: SGNode, on: Boolean): Unit = native.value
}
/** All of it chosen as it takes the keyboard, or not. */
@native object uiFieldSelectOnFocus {
  def apply(node: SGNode, on: Boolean): Unit = native.value
}
/** Where what is chosen starts (`end` false) or ends, in UTF-16 units; `start` to `end` chosen (each kept within its
  * words); `start` to `end` replaced by `words`, as typed, the caret after them. */
@native object uiFieldSelection {
  def apply(node: SGNode, end: Boolean): Int = native.value
}
@native object uiFieldSelect {
  def apply(node: SGNode, start: Int, end: Int): Unit = native.value
}
@native object uiFieldReplace {
  def apply(node: SGNode, start: Int, end: Int, words: String): Unit = native.value
}
/** A box of lines' caret: the top of its line in the box as it shows (its words' scroll taken), its words scrolled to
  * it first where `show`; then that line's height. 0 and 0 for a field of one line, or with no caret. */
@native object uiFieldCaretTop {
  def apply(node: SGNode, show: Boolean): Double = native.value
}
@native object uiFieldCaretHeight {
  def apply(node: SGNode): Double = native.value
}
/** How far a box of lines' words are scrolled, down or (`across`) along their lines. */
@native object uiFieldScrolled {
  def apply(node: SGNode, across: Boolean): Double = native.value
}
/** Each edit, with its words; the keyboard taken by the field (a tap, or the app); the keyboard gone from it; its
  * return key, where the app hears it (else the app hears Enter, as a keyboard's); what is chosen, as it changes; a box
  * of lines' words' height as it lays them out. */
@native object uiFieldOnValue {
  def apply(node: SGNode, f: String => Unit): Unit = native.value
}
@native object uiFieldOnFocus {
  def apply(node: SGNode, f: () => Unit): Unit = native.value
}
@native object uiFieldOnDone {
  def apply(node: SGNode, f: () => Unit): Unit = native.value
}
@native object uiFieldOnAction {
  def apply(node: SGNode, f: () => Unit): Unit = native.value
}
@native object uiFieldOnSelection {
  def apply(node: SGNode, f: (Int, Int) => Unit): Unit = native.value
}
@native object uiFieldOnHeight {
  def apply(node: SGNode, f: Double => Unit): Unit = native.value
}
/** A paste's words put to `f` before they land, which answers "I" (they land), "N" (nothing does) or "T" and the words
  * that land in their place. */
@native object uiFieldOnPaste {
  def apply(node: SGNode, f: String => String): Unit = native.value
}
/** A paste's pictures, each to `f` as its type and its bytes, where `wanted` says the field takes them now. */
@native object uiFieldOnPasteFiles {
  def apply(node: SGNode, wanted: () => Boolean, f: (String, Array[Byte]) => Unit): Unit = native.value
}
/** How much of the root the on-screen keyboard covers from its bottom, in the root's points: 0 where it is down, on
  * an Apple TV, and where the keyboard floats over the screen (an iPad's undocked one). */
@native object uiKeyboardHeight {
  def apply(): Double = native.value
}

// ---- a rich document's editing surface (Nodes.richEditor), on an iPhone or an iPad: a UITextView drawing the document
// it is given and saying what the person does (WritingBox, swift/runtime/RichRuntime.swift). A stretch of the document
// is four numbers: a block and an offset in it, twice. On tvOS these make an empty view and do nothing ----
@native object uiRich {
  def apply(): SGNode = native.value
}
/** `removed` blocks from `from` on made those `fields` says (AppleRichEditor.fields), and `at` chosen. */
@native object uiRichDraw {
  def apply(node: SGNode, from: Int, removed: Int, fields: List[String], at: List[Int]): Unit = native.value
}
/** Its words' size, its faces' files, its colours, its line's box and its placeholder (AppleRichEditor.look). */
@native object uiRichLook {
  def apply(node: SGNode, fields: List[String], readOnly: Boolean): Unit = native.value
}
/** A suggestion's lines drawn dimmed after a place, or none. */
@native object uiRichGhost {
  def apply(node: SGNode, block: Int, offset: Int, lines: List[String]): Unit = native.value
}
/** The keyboard given to it with `at` chosen, or where a tap on it fell; given up; and whether one has it. */
@native object uiRichFocus {
  def apply(node: SGNode, at: List[Int]): Unit = native.value
}
@native object uiRichBlur {
  def apply(node: SGNode): Unit = native.value
}
@native object uiRichTyping {
  def apply(): Boolean = native.value
}
/** What is chosen in it; its caret's line's top in its box as it shows, its words scrolled to it, and then its height. */
@native object uiRichSelection {
  def apply(node: SGNode): List[Int] = native.value
}
@native object uiRichCaretTop {
  def apply(node: SGNode): Double = native.value
}
@native object uiRichCaretHeight {
  def apply(node: SGNode): Double = native.value
}
/** What the person did, by its name, where, and its words; a key of the name given, and whether the editor took it; its
  * words' height; the keyboard taken; the HTML and the text a copy of a stretch takes; pictures pasted or dropped, by
  * their types and their bytes. */
@native object uiRichOnInput {
  def apply(node: SGNode, f: (String, List[Int], List[String]) => Unit): Unit = native.value
}
@native object uiRichOnKey {
  def apply(node: SGNode, f: String => Boolean): Unit = native.value
}
@native object uiRichOnHeight {
  def apply(node: SGNode, f: Double => Unit): Unit = native.value
}
@native object uiRichOnFocus {
  def apply(node: SGNode, f: () => Unit): Unit = native.value
}
@native object uiRichOnCopy {
  def apply(node: SGNode, f: List[Int] => List[String]): Unit = native.value
}
@native object uiRichOnPictures {
  def apply(node: SGNode, f: (List[Int], List[String], List[Array[Byte]]) => Unit): Unit = native.value
}
/** Worked as a keyboard works it, in a build made to be driven: `what` "type", "back", "mark" or "unmark". The
  * characters it holds after, "" in any other build. */
@native object uiRichTry {
  def apply(node: SGNode, what: String, words: String): String = native.value
}

// ---- speech turned into words (Platform.dictate), on an iPhone or an iPad: swift/runtime/RichRuntime.swift, left out of
// an app that never asks for it ----
/** Whether it can, in `language` or the device's. */
@native object uiDictation {
  def apply(language: String): Boolean = native.value
}
/** One utterance listened for: its number, which stops it (`uiDictateStop`). */
@native object uiDictate {
  def apply(language: String, heard: (String, Boolean) => Unit, ended: () => Unit): Int = native.value
}
@native object uiDictateStop {
  def apply(id: Int): Unit = native.value
}

// ---- pictures of the app (everyui.capture.Snapshot, Platform.screenshot): UIKit draws the app's own window or a node
// again (drawHierarchy), with no leave to ask; never the screen, the keyboard or another app ----
/** A node and all in it, over the colour behind it, `scale` times its size: a PNG's bytes and its size in pixels, no
  * bytes where it has no size or cannot be drawn (the app in the background). Written off the main queue. */
@native object uiSnapshot {
  def apply(node: SGNode, scale: Double, done: (Array[Byte], Int, Int) => Unit): Unit = native.value
}
/** The app's window, the same: `scale` times its size in the app's units. */
@native object uiSnapshotWindow {
  def apply(scale: Double, done: (Array[Byte], Int, Int) => Unit): Unit = native.value
}
/** The app's window as a PNG in base64, in the screen's own pixels but no more than 1920 across, here and now; "" where
  * it cannot be drawn. */
@native object uiScreenshot {
  def apply(): String = native.value
}

// ---- files the person picks (everyui.file.Files) on an iPhone or an iPad; an Apple TV has no picker ----
/** The system's picker for `types` (the web's `accept` words, a line each; "" for any): the photo library for pictures
  * and videos alone, Files for the rest. Each file chosen to `file`, in order, as its name, its type ("" where the
  * system names none), its size and the address of the app's own copy of it; then `done`, with none before it where
  * nothing was chosen. */
@native object uiFilePick {
  def apply(types: String, multiple: Boolean, file: (String, String, Double, String) => Unit, done: () => Unit): Unit =
    native.value
}
/** `length` bytes of the file at an address uiFilePick gave, from `offset` (all the rest for a `length` below 0): fewer
  * where it ends first, none where it cannot be read. */
@native object uiFileRead {
  def apply(address: String, offset: Double, length: Int, done: Array[Byte] => Unit): Unit = native.value
}

// ---- pages and files (PagesRuntime.swift) ----
/** `bytes` in a file of the app's own named with `extension`, as an address of type `mime` a picture, a player and a page
  * read; "" where it could not be written (Files.source). */
@native object uiFileSource {
  def apply(bytes: Array[Byte], mime: String, extension: String): String = native.value
}
/** A source let go: its file and the picture drawn from it. */
@native object uiFileUnsource {
  def apply(address: String): Unit = native.value
}
/** An empty file named `name` in a directory of its own of the app's, for what is saved: its address, "" where none could
  * be made. */
@native object uiFileMake {
  def apply(name: String): String = native.value
}
/** `bytes` written after what the file holds, off the main queue: whether they are in. */
@native object uiFileAppend {
  def apply(address: String, bytes: Array[Byte], done: Boolean => Unit): Unit = native.value
}
/** What `url` holds (a server's, one of the app's own files, a `data:` address) put in the file as it comes: "", or why it
  * could not be had. */
@native object uiFileFetch {
  def apply(url: String, address: String, done: String => Unit): Unit = native.value
}
/** The file handed to the system's sheet, then deleted: 0 and the name it was saved as, 1 where the person closed it, 2 and
  * why it could not be. */
@native object uiFileExport {
  def apply(address: String, done: (Int, String) => Unit): Unit = native.value
}
/** The file deleted, never saved. */
@native object uiFileDiscard {
  def apply(address: String): Unit = native.value
}

// ---- servers held to a key (everyui.network.AppleOrigins; UniversalRuntime.swift's Pins, PinRuntime.swift) ----
/** What the runtime asks the program of its pinned origins: `find(url)`, the address of the one it is on or "";
  * `headers(address)`, its headers now, name and value in turn, or None; and `renew(address, ticket)`, its `refreshed`,
  * answered with uiPinRenewed within `patience` seconds. */
@native object uiPinHooks {
  def apply(patience: Double, find: String => String, headers: String => Option[List[String]],
            renew: (String, Int) => Unit): Unit = native.value
}
/** The pinned origins told again: uiPinBegin, each by uiPinOrigin (`literal` the IP address it is at, or ""), then
  * uiPinEnd. */
@native object uiPinBegin {
  def apply(): Unit = native.value
}
@native object uiPinOrigin {
  def apply(address: String, literal: String, keys: List[String], strict: Boolean): Unit = native.value
}
@native object uiPinEnd {
  def apply(): Unit = native.value
}
/** `refreshed`'s answer: the headers, name and value in turn, or none where `some` is false. */
@native object uiPinRenewed {
  def apply(ticket: Int, some: Boolean, headers: List[String]): Unit = native.value
}

// ---- what is kept sealed (everyui.secure; UniversalRuntime.swift, SealRuntime.swift): off the main thread, each
// answered on it ----
/** Bytes sealed under the key `name`, made the first time: `done(status, box)`, 0 or why not (SecureKeysBackend). */
@native object uiSeal {
  def apply(name: String, plain: Array[Byte], done: (Int, Array[Byte]) => Unit): Unit = native.value
}
/** What `box` holds under the key `name`: `done(status, plain)`. */
@native object uiUnseal {
  def apply(name: String, box: Array[Byte], done: (Int, Array[Byte]) => Unit): Unit = native.value
}
/** The key `name` deleted: `done(status, nothing)`. */
@native object uiSealForget {
  def apply(name: String, done: (Int, Array[Byte]) => Unit): Unit = native.value
}
/** 0 where the Keychain keeps keys for this app, or the status it refuses with. */
@native object uiSealUsable {
  def apply(): Int = native.value
}
/** A sealed record put, read, deleted, listed and all of a store's cleared, in the directory `place` or the app's own
  * for "": each answered with why it failed, or "". */
@native object uiSealedPut {
  def apply(place: String, store: String, id: String, box: Array[Byte], done: String => Unit): Unit = native.value
}
@native object uiSealedGet {
  def apply(place: String, store: String, id: String, done: (String, Boolean, Array[Byte]) => Unit): Unit = native.value
}
@native object uiSealedDelete {
  def apply(place: String, store: String, id: String, done: String => Unit): Unit = native.value
}
@native object uiSealedIds {
  def apply(place: String, store: String, done: (String, List[String]) => Unit): Unit = native.value
}
@native object uiSealedClear {
  def apply(place: String, store: String, done: String => Unit): Unit = native.value
}

/** The path the app was opened at by the system before now (a notification pressed), or "", and `opened(path)` for each
  * after (Platform.path). */
@native object uiOnOpenPath {
  def apply(opened: String => Unit): String = native.value
}

// ---- notifications (everyui.push) on an iPhone or an iPad (NoticeRuntime.swift); an Apple TV has none to read or press.
// Keys and values go as a list, each name before its value ----
/** `heard(kind, ticket, action, text, keys)` for all that is done of the app's notifications: "press", "act" (`action`
  * the button, `text` the words typed), "dismiss", "front" (a push that came with the app in front) or "push" (one handed
  * to the app itself in the background). Each is answered with uiNoticeDone, or the app is held for 25 seconds. */
@native object uiNoticeListen {
  def apply(heard: (String, Int, String, String, List[String]) => Unit): Unit = native.value
}
/** The program is done with what it was told by `ticket`; with `again`, the notification it was of stands again. */
@native object uiNoticeDone {
  def apply(ticket: Int, again: Boolean): Unit = native.value
}
@native object uiNoticeFront {
  def apply(): Boolean = native.value
}
/** `done(state)`: 0 not asked, 1 refused, 2 allowed. */
@native object uiNoticePermission {
  def apply(done: Int => Unit): Unit = native.value
}
@native object uiNoticeAsk {
  def apply(done: Boolean => Unit): Unit = native.value
}
/** A notification shown as `look` says, keeping `kept` (everyui.push.AppleNotice), then `done()`. */
@native object uiNoticeShow {
  def apply(look: List[String], kept: List[String], done: () => Unit): Unit = native.value
}
@native object uiNoticeClose {
  def apply(tag: String): Unit = native.value
}
@native object uiNoticeCloseAll {
  def apply(done: () => Unit): Unit = native.value
}
@native object uiNoticeBadge {
  def apply(count: Int): Unit = native.value
}
/** A copy button's text on the pasteboard, once the app is active. */
@native object uiNoticeCopy {
  def apply(text: String): Unit = native.value
}
@native object uiNoticeSettings {
  def apply(done: Boolean => Unit): Unit = native.value
}
/** The mark of who is signed in, for the notification service extension: whether it was written, true where there is no
  * app group to write it to. */
@native object uiNoticeMark {
  def apply(mark: String): Boolean = native.value
}
/** A token asked of Apple's push service: `heard(token, service, why)`, now and at each registration after. */
@native object uiPushRegister {
  def apply(heard: (String, String, String) => Unit): Unit = native.value
}
@native object uiPushForget {
  def apply(): Unit = native.value
}

// ---- passkeys and signing in with another site (everyui.passkey, everyui.auth; SignInRuntime.swift) ----
@native object uiPasskeySupported {
  def apply(): Boolean = native.value
}
/** Whether a site's passkeys can be offered over a username field's keyboard: iOS 16 and later. */
@native object uiPasskeyAutofills {
  def apply(): Boolean = native.value
}
/** A passkey made ("create"), signed in with ("get") or offered over the keyboard ("autofill"), from the server's
  * `options` as WebAuthn's JSON. Where `prf` is asked, its salts are `firsts` and `seconds` (empty for none), each for the
  * passkey of the id beside it, "" for any. `done(how, words, enabled, first, second)`: "credential" with its JSON, the
  * PRF's `enabled` (1, 0, or -1 for not said) and its results (empty for none); "cancelled"; "unsupported"; or "failed"
  * with why. A request still waiting is cancelled by the next. */
@native object uiPasskeyAsk {
  def apply(mode: String, options: String, prf: Boolean, ids: List[String], firsts: List[Array[Byte]],
            seconds: List[Array[Byte]], done: (String, String, Int, Array[Byte], Array[Byte]) => Unit): Unit = native.value
}
@native object uiSignInSupported {
  def apply(): Boolean = native.value
}
/** The system's sign-in sheet at `url`, its number answered: `done` told the address of `scheme` it was sent to ("" to
  * wait for none), or "" where it was closed or would not show. One at a time: the one up is closed first. */
@native object uiSignInShow {
  def apply(url: String, scheme: String, done: String => Unit): Int = native.value
}
/** The sheet of that number closed, where it is still up. */
@native object uiSignInClose {
  def apply(number: Int): Unit = native.value
}

// ---- the platform underneath: frames, the network, the device (everyui.render.Platform; SystemRuntime.swift) ----
/** `f` once, on the display's next frame, before it is drawn. */
@native object uiNextFrame {
  def apply(f: () => Unit): Unit = native.value
}
/** `f(ms, built)` after each frame the app runs: how long it took until all of it was handed on to be drawn, and until
  * the program was done with it. */
@native object uiFrameTimes {
  def apply(f: (Double, Double) => Unit): Unit = native.value
}
/** How often frames come, in Hz. */
@native object uiRefreshRate {
  def apply(): Double = native.value
}
/** `f` on a thread of its own while the main one has nothing else to do, after what was put off before it. */
@native object uiOffThread {
  def apply(f: () => Unit): Unit = native.value
}
/** Whether what runs is on the main thread, and not work put off. */
@native object uiOnMain {
  def apply(): Boolean = native.value
}
/** Something large was let go of: what is left of it is collected as the app next rests. */
@native object uiCollect {
  def apply(): Unit = native.value
}
/** A store's document written off the main thread, then `done` on it; what is asked of the store after finds it. */
@native object uiStoreKeep {
  def apply(space: String, key: String, value: String, done: () => Unit): Unit = native.value
}
/** `child` put before the node at `index` among its parent's others, or moved there. */
@native object uiInsert {
  def apply(parent: SGNode, child: SGNode, index: Int): Unit = native.value
}
/** Whether an input method is composing words in the field; and whether the key being reported is the input method's. */
@native object uiFieldComposing {
  def apply(node: SGNode): Boolean = native.value
}
@native object uiKeyComposing {
  def apply(): Boolean = native.value
}
/** Whether there is a network, and `heard` as that changes. */
@native object uiOnline {
  def apply(heard: Boolean => Unit): Boolean = native.value
}
/** The device's 0: bytes the app uses, 1: bytes it may have more (0 where not said), 2: bytes of memory, 3: cores, 4: how
  * many of the program's objects there are. */
@native object uiDeviceNumber {
  def apply(which: Int): Double = native.value
}
@native object uiMemoryLevel {
  def apply(): String = native.value
}
@native object uiDeviceProfile {
  def apply(): List[(String, String)] = native.value
}
/** The bundle id of the store the app came from, "" for none. */
@native object uiInstallStore {
  def apply(): String = native.value
}
/** `closing` as the system ends the app while it runs. */
@native object uiOnClosing {
  def apply(closing: () => Unit): Unit = native.value
}
/** The viewer's subtitles: the words' colour, what is behind them and the window ("#rrggbbaa"), the edge, the size. */
@native object uiCaptionStyle {
  def apply(): List[String] = native.value
}
/** The app's functions the exception was thrown under, a line each; "" where that is not known any more. */
@native object uiStackOf {
  def apply(t: Throwable): String = native.value
}
/** A picture's cells, each its average colour (0xRRGGBB), row by row; none where it cannot be had. */
@native object uiPictureCells {
  def apply(uri: String, across: Int, down: Int, read: List[Int] => Unit): Unit = native.value
}

// ---- the app's windows (everyui.render.AppleWindow; WindowsRuntime.swift): an iPad's, where its build asks for several
/** Whether the app's windows are scenes of UIKit's, of which it may have several. */
@native object uiWindowed {
  def apply(): Boolean = native.value
}
/** `heard(what, window, path, name)` for all that happens to them, from the first call: "opened" (its content to be made),
  * "closed", "acts" (an event came to it), "focus" and "blur", "shown" and "hidden", and "named". */
@native object uiOnWindows {
  def apply(heard: (String, Int, String, String) => Unit): Unit = native.value
}
/** The window the program works in from now on: what is asked with no node is that one's. */
@native object uiWindowActs {
  def apply(window: Int): Unit = native.value
}
/** The path the window shows, by which it comes back. */
@native object uiWindowPath {
  def apply(window: Int, path: String): Unit = native.value
}
/** The name it was opened under, "" for none, and that name kept no longer. */
@native object uiWindowName {
  def apply(window: Int): String = native.value
}
@native object uiWindowForget {
  def apply(window: Int): Unit = native.value
}
/** Another window asked for at `path`, under `name` or "": whether it was. */
@native object uiWindowOpen {
  def apply(path: String, name: String): Boolean = native.value
}
/** With no window left, the next one at `path`. */
@native object uiWindowStart {
  def apply(path: String): Unit = native.value
}
@native object uiWindowClose {
  def apply(window: Int): Unit = native.value
}
@native object uiWindowRaise {
  def apply(window: Int): Unit = native.value
}
/** What the system calls the window acting. */
@native object uiWindowTitle {
  def apply(title: String): Unit = native.value
}
/** The program's `main` again, in the window acting. */
@native object uiWindowMain {
  def apply(): Unit = native.value
}

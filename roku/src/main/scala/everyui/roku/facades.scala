package everyui.roku

import everyui.compiler.api.native

/** A Roku SceneGraph node (`roSGNode`) — an opaque handle. */
@native
class SGNode

/** everyui's Roku support runtime (`roku/runtime/UniversalRuntime.brs`,
  * copied into the emitted channel by `emitRoku`).
  *
  * Every primitive the render seam needs, as a plain BrightScript global.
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
/** `child` at `index` among `parent`'s children (SceneGraph's `insertChild`). */
@native object uiInsert {
  def apply(parent: SGNode, child: SGNode, index: Int): Unit = native.value
}
@native object uiLog {
  def apply(message: String): Unit = native.value
}
/** Milliseconds since channel start — the animation clock. */
@native object uiTicks {
  def apply(): Double = native.value
}
/** Run `tick` once per render frame (a SceneGraph `Timer` at `duration=0`). */
@native object uiAnimate {
  def apply(tick: () => Unit): Unit = native.value
}
/** BrightScript's math intrinsics (`Sqr`, `^`, `Sin`, `Cos`). */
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
/** A bundled face (`pkg:/fonts/`) by family and CSS weight; size in pixels. */
@native object uiSetFont {
  def apply(node: SGNode, family: String, weight: Int, size: Double): Unit = native.value
}
/** The node's laid-out bounding box. */
@native object uiGetWidth {
  def apply(node: SGNode): Double = native.value
}
@native object uiGetHeight {
  def apply(node: SGNode): Double = native.value
}
/** A Label's text width at exactly `size` pixels of the face at `uri`. */
@native object uiTextWidth {
  def apply(node: SGNode, uri: String, size: Double): Double = native.value
}
/** How tall one line of the face at `uri` is at `size` pixels, as a Label draws it. */
@native object uiLineBox {
  def apply(uri: String, size: Double): Double = native.value
}
/** How many lines a wrapping Label draws its text in at its width, in the face at `uri` at `size` pixels. */
@native object uiWrappedLines {
  def apply(label: SGNode, uri: String, size: Double): Int = native.value
}
/** The pixels a Label leaves between its lines. */
@native object uiGetLineSpacing {
  def apply(node: SGNode): Double = native.value
}
/** A `Group`, which draws nothing of its own (see uiFill). */
@native object uiContainer {
  def apply(): SGNode = native.value
}
/** A transparent `Rectangle`, to be given a colour and a size: a square edge. */
@native object uiRect {
  def apply(): SGNode = native.value
}
/** A container's colour, `width` by `height` behind its children: `existing`, a new Rectangle, or none for `""`. */
@native object uiFill {
  def apply(node: SGNode, existing: Option[SGNode], hex: String, width: Double, height: Double): Option[SGNode] = native.value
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
/** The picture, decoded at the size it is drawn. */
@native object uiSetImageSized {
  def apply(node: SGNode, uri: String, width: Double, height: Double): Unit = native.value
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
/** Load `uri` and report its natural size once SceneGraph has it. */
@native object uiLoadImage {
  def apply(uri: String, loaded: (Double, Double) => Unit): Unit = native.value
}
/** Both coordinates at once. */
@native object uiSetTranslation {
  def apply(node: SGNode, x: Double, y: Double): Unit = native.value
}
/** Seconds from `pkg:/freeze.txt`, or -1. */
@native object uiFreezeSeconds {
  def apply(): Double = native.value
}
/** The text of `pkg:/<name>.txt`, or "". */
@native object uiLaunchArg {
  def apply(name: String): String = native.value
}
/** Which of the channel ids (comma-separated) are installed on this Roku, comma-separated. */
@native object uiAppsInstalled {
  def apply(ids: String): String = native.value
}
/** A packaged text file by its `pkg:/` path, or "". */
@native object uiReadText {
  def apply(path: String): String = native.value
}
/** Whether a packaged file is one the channel fetches (RokuChannel.remote) and has not yet: its fetch begun. */
@native object uiAssetDue {
  def apply(path: String): Boolean = native.value
}
/** The text of a packaged file the channel fetches, handed to `done` as it arrives ("" where it cannot be had). */
@native object uiReadLater {
  def apply(path: String, done: String => Unit): Unit = native.value
}
/** Whether `label`'s words are drawn in their own faces: false while one is a face the channel fetches and has not yet,
  * drawn in a stand-in meanwhile, `ready` then called once it has arrived (or will not). */
@native object uiFontWait {
  def apply(label: SGNode, ready: () => Unit): Boolean = native.value
}
/** Draw `text` in `label`, in runs of faces that have its glyphs when its own has not: the width drawn, or -1. */
@native object uiRichText {
  def apply(label: SGNode, text: String, baseUri: String, weight: Int, size: Double, color: String): Double = native.value
}
/** The language the app is in (a code such as `zh_Hant`): which CJK glyphs text takes. */
@native object uiSetLanguage {
  def apply(code: String): Unit = native.value
}
/** The panel's UI pixels per design pixel (2/3 on a 720p UI): a 9-patch's corners are drawn in panel pixels. */
@native object uiPanelScale {
  def apply(): Double = native.value
}
/** Layout units to pixels (2, or 1 for a sideload with `viewport.txt`). */
@native object uiScale {
  def apply(): Double = native.value
}
/** A tinted shape (a rounded fill or edge) behind `parent`'s children at `index`: `existing`, or a new one. */
@native object uiShape {
  def apply(parent: SGNode, existing: Option[SGNode], uri: String, hex: String, width: Double, height: Double, index: Int): SGNode = native.value
}
/** A font file (`pkg:/fonts/Roboto-Regular.ttf`) at `size` pixels. */
@native object uiSetFontFile {
  def apply(node: SGNode, uri: String, size: Double): Unit = native.value
}
/** Run `f` on a later turn of the event loop, on a fresh stack. */
@native object uiLater {
  def apply(f: () => Unit): Unit = native.value
}
/** An ARB file's messages as a string-keyed table (a Map to the runtime), parsed natively. */
@native object uiArbMessages {
  def apply(text: String): Map[String, String] = native.value
}
/** A saved setting (the registry), or "". */
@native object uiSetting {
  def apply(name: String): String = native.value
}
/** Keep a setting; "" forgets it. */
@native object uiSaveSetting {
  def apply(name: String, value: String): Unit = native.value
}
/** Keep a setting, the registry flushed before this returns; whether the flush wrote it. */
@native object uiSaveSettingNow {
  def apply(name: String, value: String): Boolean = native.value
}
/** A document the device kept between launches (`cachefs:`), or "" where there is none — which a cleared cache and
  * a document never written are both allowed to be. */
@native object uiStoreGet {
  def apply(space: String, key: String): String = native.value
}
/** Keep a document under a key within a space. */
@native object uiStorePut {
  def apply(space: String, key: String, value: String): Unit = native.value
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
/** The device's language, as a BCP 47 tag. */
@native object uiLanguage {
  def apply(): String = native.value
}
/** What the person calls this device. */
@native object uiDeviceName {
  def apply(): String = native.value
}
/** The Roku OS version: major, minor and revision ("15.0.4"). */
@native object uiOsVersion {
  def apply(): String = native.value
}
/** One fact of the device and its memory, as text ("" where it does not say): "model", "graphics" (opengl or directfb),
  * "appLimitKb" (the most the channel may use, in the foreground), "appMemoryKb" (what it has left of that), "memoryLevel"
  * (normal, low, critical) or "memoryPct" (the share of its limit in use). */
@native object uiDeviceFact {
  def apply(name: String): String = native.value
}
/** This device's own address on its network. */
@native object uiLocalAddress {
  def apply(): String = native.value
}
/** This device's own stable id. */
@native object uiDeviceSerial {
  def apply(): String = native.value
}
/** Rounded corners; a SceneGraph Rectangle has none, so the Roku ignores it. */
@native object uiSetRadius {
  def apply(node: SGNode, radius: Double): Unit = native.value
}
/** Milliseconds since the epoch as local `yyyy-MM-dd HH:mm:ss`. */
@native object uiLocalDateTime {
  def apply(millis: Long): String = native.value
}
/** How far the device's clock is ahead of UTC at `millis`, in milliseconds. */
@native object uiZoneOffset {
  def apply(millis: Long): Long = native.value
}
/** The time zone the device is set to, by its name for it ("US/Central"). */
@native object uiTimeZone {
  def apply(): String = native.value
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
/** A gradient (`angle` as CSS has it, `stops` in the seam's encoding) drawn behind `parent`'s children: `existing`, or a new
  * Poster. */
@native object uiGradient {
  def apply(parent: SGNode, existing: Option[SGNode], angle: Double, stops: String, width: Double, height: Double): SGNode = native.value
}
/** Cut `node`'s children to a rounded rectangle: `existing`, or a new MaskGroup they are moved into. */
@native object uiRoundClip {
  def apply(node: SGNode, existing: Option[SGNode], width: Double, height: Double, radius: Double): SGNode = native.value
}
/** The pixels between a Label's lines. */
@native object uiSetLineSpacing {
  def apply(node: SGNode, spacing: Double): Unit = native.value
}
/** Whether a Label wraps its words at its width. */
@native object uiSetWrap {
  def apply(node: SGNode, wrap: Boolean): Unit = native.value
}
/** Where a Label's lines sit in its width: "start", "center" or "end", by the reading direction. */
@native object uiSetTextAlign {
  def apply(node: SGNode, align: String): Unit = native.value
}
/** The reading direction, which every Label's start follows. */
@native object uiSetDirection {
  def apply(rtl: Boolean): Unit = native.value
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
/** A field of `node` moving through keyframes (`fractions`, with values `a`, and `b` for a translation or a scale) over
  * `seconds`, repeating, after `delay`: the Animation node that runs it. `owner` names what it is for, when the channel
  * logs its motions (everyui_debug_motion). */
@native object uiMotion {
  def apply(node: SGNode, property: String, seconds: Double, delay: Double, fractions: List[Double], a: List[Double], b: List[Double], owner: () => String): SGNode = native.value
}
/** Stop an Animation from uiMotion and take it away. */
@native object uiStopMotion {
  def apply(animation: SGNode): Unit = native.value
}
/** Run `f` once `seconds` have passed, from a one-shot Timer. */
@native object uiAfter {
  def apply(seconds: Double, f: () => Unit): Unit = native.value
}
/** A Poster's picture in one colour (`"#rrggbb"`, over a white picture), or as it is for `""`. */
@native object uiSetTint {
  def apply(node: SGNode, hex: String): Unit = native.value
}
/** A SceneGraph `Video` with no UI of its own. */
@native object uiVideo {
  def apply(): SGNode = native.value
}
/** A SceneGraph `Audio`. */
@native object uiAudio {
  def apply(): SGNode = native.value
}
@native object uiSetMediaSource {
  def apply(node: SGNode, url: String): Unit = native.value
}
/** Where the next source starts, in seconds: its content node's PlayStart. */
@native object uiSetMediaStart {
  def apply(node: SGNode, seconds: Double): Unit = native.value
}
@native object uiSetMediaPlaying {
  def apply(node: SGNode, playing: Boolean): Unit = native.value
}
@native object uiSetMediaLoop {
  def apply(node: SGNode, loop: Boolean): Unit = native.value
}
@native object uiSetMediaMuted {
  def apply(node: SGNode, muted: Boolean): Unit = native.value
}
@native object uiGetMediaPosition {
  def apply(node: SGNode): Double = native.value
}
/** How long what it is playing runs, or 0 where it cannot say yet. */
@native object uiGetMediaDuration {
  def apply(node: SGNode): Double = native.value
}
@native object uiSeekMedia {
  def apply(node: SGNode, seconds: Double): Unit = native.value
}
/** `f` hears `ready`, `ended` and `error`. */
@native object uiOnMediaEvent {
  def apply(node: SGNode, f: String => Unit): Unit = native.value
}
@native object uiReleaseMedia {
  def apply(node: SGNode): Unit = native.value
}
/** An Audio node's turns at the player (everyui.audio.PlayerStack): stopped where it was, the player handed to another;
  * playing on from there; about to play having taken it (a first refusal is tried again); and its id. */
@native object uiMediaYield {
  def apply(node: SGNode): Unit = native.value
}
@native object uiMediaReclaim {
  def apply(node: SGNode): Unit = native.value
}
@native object uiMediaHandoff {
  def apply(node: SGNode): Unit = native.value
}
@native object uiMediaId {
  def apply(node: SGNode): String = native.value
}
/** A player's last failure, "" while it has none (MediaDiagnostics.failure). */
@native object uiMediaFailure {
  def apply(node: SGNode): String = native.value
}
/** Whether the device decodes a format (roDeviceInfo's CanDecodeVideo for `kind` "video", CanDecodeAudio for "audio"),
  * each of `profile`, `level` and `container` asked only where it is not "" (RokuCodecs). */
@native object uiCanDecode {
  def apply(kind: String, codec: String, profile: String, level: String, container: String): Boolean = native.value
}
/** The device's whole answer to the last uiCanDecode, as JSON. */
@native object uiDecodeAnswer {
  def apply(): String = native.value
}
/** A sound effect (SceneGraph's SoundEffect, a WAV on the device): loaded to play later, played at a volume of 0 to
  * 1, and stopped. */
@native object uiLoadEffect {
  def apply(uri: String): Unit = native.value
}
@native object uiPlayEffect {
  def apply(uri: String, volume: Double): Unit = native.value
}
@native object uiStopEffect {
  def apply(uri: String): Unit = native.value
}
/** An error reported as one nothing caught is (`[error] …`, the app's error hook), the first time `key` is. */
@native object uiReportOnce {
  def apply(key: String, message: String): Unit = native.value
}
/** Each deep link, as its contentId and mediaType: the launch's, and those sent while the channel runs or resumes. */
@native object uiOnDeepLink {
  def apply(f: (String, String) => Unit): Unit = native.value
}
/** Each launch that reaches the channel once it runs (a deep link to it, a resume with parameters), as its parameters. */
@native object uiOnLaunch {
  def apply(f: Map[String, String] => Unit): Unit = native.value
}
/** What to call when the channel comes back to the front, and when it goes behind another (Instant Resume). */
@native object uiOnLifecycle {
  def apply(resumed: () => Unit, away: () => Unit): Unit = native.value
}
/** What to call as memory is short, with "moderate" (the box's warning that the channel nears its limit, the device's
  * level gone low) or "critical" (the device's level gone critical). */
@native object uiOnMemoryPressure {
  def apply(f: String => Unit): Unit = native.value
}
/** Roku's AppLaunchComplete beacon, once. */
@native object uiLaunchComplete {
  def apply(): Unit = native.value
}
/** One of Roku's certification beacons by name (`AppDialogInitiate`, `AppDialogComplete`; `AppLaunchComplete` once, as
  * uiLaunchComplete sends it). */
@native object uiBeacon {
  def apply(name: String): Unit = native.value
}
/** Roku's own keyboard over the app (a StandardKeyboardDialog, with voice entry), headed `title`, holding `value`, its
  * `keyboardDomain` `domain`, hiding what is typed when `secure`, its buttons `ok` and `cancel`: `ok` hands the words
  * to `done`; `cancel`, Back and a second dialog asked for over it hand nothing. */
@native object uiEditText {
  def apply(title: String, value: String, secure: Boolean, domain: String, ok: String, cancel: String,
            done: String => Unit): Unit = native.value
}
/** The details of the person's Roku account named in `fields` ("email,firstname"), asked through a ChannelStore's
  * getUserData, as for signing in where `signIn`: Roku's own dialog asks the person to share them, and `done` is
  * handed what was shared, each a non-empty value, or None where they declined or shared nothing. */
@native object uiUserData {
  def apply(fields: String, signIn: Boolean, done: Option[Map[String, String]] => Unit): Unit = native.value
}
/** The build's number (the manifest's app_version_code), its release, and where it was installed from. */
@native object uiAppVersion {
  def apply(): Int = native.value
}
@native object uiAppVersionName {
  def apply(): String = native.value
}
@native object uiInstallStore {
  def apply(): String = native.value
}
/** A player's headers ("Name:Value"), subtitle files ([url, label, language]) and languages, for its next source. */
@native object uiSetMediaHeaders {
  def apply(node: SGNode, headers: List[String]): Unit = native.value
}
@native object uiSetMediaSidecars {
  def apply(node: SGNode, sidecars: List[List[String]]): Unit = native.value
}
@native object uiSetMediaLanguages {
  def apply(node: SGNode, audio: String, text: String): Unit = native.value
}
/** Its tracks, each "kind|id|language|label", and one chosen. */
@native object uiMediaTracks {
  def apply(node: SGNode): List[String] = native.value
}
@native object uiSelectMediaTrack {
  def apply(node: SGNode, kind: String, id: String): Unit = native.value
}
/** Whether it is waiting, what the link carries (bits a second), and the picture's size ([width, height]). */
@native object uiMediaBuffering {
  def apply(node: SGNode): Boolean = native.value
}
@native object uiMediaBandwidth {
  def apply(node: SGNode): Long = native.value
}
@native object uiMediaSize {
  def apply(node: SGNode): List[Double] = native.value
}
/** What to call with each error a platform callback throws: its message and backtrace. */
@native object uiOnError {
  def apply(f: (String, String) => Unit): Unit = native.value
}
/** The cycle collector, run once the channel has been quiet for a moment. */
@native object uiCollect {
  def apply(): Unit = native.value
}
/** The device's caption mode ("On", "Off", "Instant replay", "When mute") and preferred caption language ("" where
  * the box does not say); a change heard (`uiCaptionsListen`, an id to stop it with) and no longer. */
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
/** The device's caption appearance (roDeviceInfo.GetCaptionsOption) as fourteen numbers: the text's red, green, blue
  * and alpha (0 to 255), the background's, the window's, the edge (0 none, 1 outline, 2 shadow, 3 raised, 4 depressed)
  * and the size as a multiple of the usual; empty where the box does not say or every one is left at Default. */
@native object uiCaptionStyle {
  def apply(): List[Double] = native.value
}
/** A video's captions as the app chose them: a track shown, the device's mode written On, or "" for none, written Off.
  * As the device has them, with a track to read where one is known (uiCaptionsFollow). The device's mode written as the
  * viewer would, and heard as theirs (uiCaptionsSetMode; false where the box refused it). */
@native object uiCaptionsChosen {
  def apply(node: SGNode, id: String): Unit = native.value
}
@native object uiCaptionsFollow {
  def apply(node: SGNode, id: String): Unit = native.value
}
@native object uiCaptionsSetMode {
  def apply(mode: String): Boolean = native.value
}
/** Run `f` at the end of the turn under way, before the scene is drawn: once, however often it is asked for before then
  * (the backgrounds and edges a turn changed, painted once each: RenderNode.paintLater). */
@native object uiPaintSoon {
  def apply(f: () => Unit): Unit = native.value
}
/** `length` bytes of `url` from byte `from` (a `Range` request, `headers` as "name:value" with it) through the HTTP
  * workers, off the render thread: `done(status, bytes)`, the bytes the worker's own byte array (each 0 to 255), none
  * where the answer was longer than `length` (a server that sent the whole file) or there was none (status -1). */
@native object uiByteRange {
  def apply(url: String, headers: List[String], from: Int, length: Int, done: (Int, Array[Byte]) => Unit): Unit =
    native.value
}
/** The same range written to a file of its own in tmp: (a frame for a Poster), `done(status, path)`: the path only for
  * a 206 of exactly `length` bytes, the file taken away otherwise. */
@native object uiRangeFile {
  def apply(url: String, headers: List[String], from: Int, length: Int, done: (Int, String) => Unit): Unit =
    native.value
}
/** A picture's bytes in a file of their own in tmp:, named with an extension: its path, "" where it could not be
  * written. */
@native object uiTmpPicture {
  def apply(bytes: Array[Byte], extension: String): String = native.value
}
/** A file in tmp: taken away. */
@native object uiTmpDelete {
  def apply(path: String): Unit = native.value
}
/** That the viewer is signed in, said to Roku through the Roku Event Dispatcher (RED, the roku_analytics component
  * library): its `Roku_Authenticated` event, which certification's 4.3 asks of an app that needs a sign-in. */
@native object uiSignedIn {
  def apply(): Unit = native.value
}
/** Whether a screen reader is on: Roku's Audio Guide (roDeviceInfo.IsAudioGuideEnabled), or what it is told is heard
  * on the console (the launch's `speech=heard`). */
@native object uiAudioGuideOn {
  def apply(): Boolean = native.value
}
/** Words said by the Audio Guide (roAudioGuide.Say): over what it was saying (`flush`) or after it. */
@native object uiSay {
  def apply(words: String, flush: Boolean): Unit = native.value
}

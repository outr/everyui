package everyui.render

/** What the web bundle runs in when it is an installed app rather than a page (`AppHosts.current`), where that differs
  * from a browser: a TV's web runtime (LG's webOS: `WebOSTv`; Vizio's: `VizioTv`; Samsung's Tizen next), or a native shell's web view
  * talking to the page over a bridge (Amazon's Vega OS, whose React Native shell posts messages to the page and hears
  * `ReactNativeWebView.postMessage`). Each says what it is, gives its remote's keys, leaves the app its own way, and
  * says what the app was launched with and each launch while it runs; the web backend asks it rather than the
  * browser. */
trait AppHost {
  /** Which platform this is (`Platform.kind`). */
  def kind: everyui.PlatformKind

  /** The system's version as its maker names it (`Platform.osVersion`). */
  def osVersion: String

  /** The device's name (`Platform.deviceName`). */
  def deviceName: String

  /** The web's name for a key the page's own `keydown` gives as `keyCode`, where the engine's `key` cannot be relied
    * on. */
  def keyName(keyCode: Int): Option[String]
  /** The same, knowing what the engine itself names it (`named`): by its code alone by default. */
  def keyName(keyCode: Int, named: String): Option[String] = keyName(keyCode)

  /** Whether `keyCode` only says the remote's pointer showed (true) or hid (false), and is no key of the app's. */
  def pointerKey(keyCode: Int): Option[Boolean]

  /** Hear the keys the host sends itself rather than as the page's `keydown` (a shell's bridge), by the web's names,
    * pressed or released: told as the page's own keys are, Back at the root leaving the app too. None by default. */
  def hearKeys(key: (String, Boolean) => Unit): Unit = ()

  /** Hear the system's keyboard on the screen shown (true) and hidden (false), where the host says (`SystemKeyboard`).
    * None by default: a host that does not say has its fields let go only by the app. */
  def hearKeyboard(shown: Boolean => Unit): Unit = ()

  /** Hear the app go out of sight (`away`) and come back (`back`) where the host says so beyond the page's
    * `visibilitychange` (webOS before 6 leaves the page shown, under its launcher, after Back at the root). None by
    * default. */
  def hearPresence(away: () => Unit, back: () => Unit): Unit = ()

  /** Leave the app, as Back at its root does (the system's own way: its launcher, or its exit prompt). */
  def exit(): Unit

  /** Close the app outright (`Platform.quit`). */
  def quit(): Unit

  /** Where in the app it starts: "/" for an app packaged with its pages, the default; a page on a server, opened by its
    * address (Vizio's), starts where that says. The path is the app's own from then on, with no address bar. */
  def startPath: String = "/"

  /** What the app was launched with. */
  def launchParams(): Map[String, String]

  /** Hear each launch of the app while it runs, with its parameters, and the remote's pointer showing or hiding. */
  def listen(relaunched: Map[String, String] => Unit, pointer: Boolean => Unit): Unit

  /** Whether it opens other apps (`everyui.apps.Apps`). Not by default. */
  def launchesApps: Boolean = false

  /** Open another app as `link` asks, and whether the system took it (webOS's Application Manager, Tizen's
    * AppControl, Vega's linking). False by default. */
  def launchApp(link: everyui.apps.AppLink, done: Boolean => Unit): Unit = done(false)

  /** Open `url` in the system's browser (`Platform.openUrl`), and whether the system took it: never in the app's own
    * window, which has no way back from another site on a TV (webOS's Application Manager launching its browser;
    * Tizen's and Vega's next). False by default: a host with no browser to open it opens nothing. */
  def openUrl(url: String, done: Boolean => Unit): Unit = done(false)

  /** Whether the app `id` is installed, None where the host cannot say (the default). */
  def appInstalled(id: String, done: Option[Boolean] => Unit): Unit = done(None)

  /** What the device says it shows or plays beyond its engine's answers (`Platform.decodes`): "hdr10", "hlg",
    * "dolbyvision", "atmos", "uhd". None where it does not say, the default. */
  def display(feature: String): Option[Boolean] = None

  /** Whether the system tells its caption switch (`everyui.text.Captions`), what it says now (None until it has), and each
    * change of it heard, until the function it answers is called. Not by default. */
  def followsCaptions: Boolean = false
  def captions: Option[everyui.text.CaptionPreference] = None
  def hearCaptions(changed: () => Unit): () => Unit = () => ()

  /** Whether the system's text to speech is on and says only what the app tells it, as a Roku's Audio Guide: what has the
    * focus as it lands, and what is announced. Not by default: a screen reader reads the page. */
  def speaks: Boolean = false
  /** `words` said, cutting short what is being said where `cut`. */
  def speak(words: String, cut: Boolean): Unit = ()

  /** Whether a video plays an HLS stream with the system's own player rather than hls.js, where both could. */
  def nativeHls: Boolean
}

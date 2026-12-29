package everyui.render

import everyui.font.{Face, Faces}
import everyui.PlatformKind
import everyui.qt.{Abi, Host, Ids, Settings}

import java.io.File
import java.nio.file.Files
/** The platform's services, over the Qt layer and the system: what the JavaFX desktop has, the same way where Qt has
  * it (the clipboard, the system's scheme, its language and time zone, the browser), and where Qt has more, that too
  * (the screen kept awake through the desktop portal, the reader's announcements through AT-SPI). */
object Platform {
  /** The sizes of `nodes` (`MeasuredFeature`'s batch), each read in turn. */
  def sizesOf(nodes: List[RenderNode]): List[(Double, Double)] = nodes.map(_.getSize())

  /** Whether a WebView shows a page here: where the app was built with Qt WebEngine (`WebPage`). */
  def webViews(): Boolean = WebGuest.available
  def prewarmWeb(): Unit = ()
  /** Whether a sound or a video of `contentType` (`video/mp4`, `audio/ogg; codecs=opus`) plays `in` a WebView's page or
    * a player: by what this build has, asked of it. A page's is Qt WebEngine's own answer (`canPlayType`; the bundle's is
    * built without H.264 and AAC, a distribution's often with them), the engine started for it the first time; a
    * player's is what Qt Multimedia's FFmpeg decodes. False without the module, and for anything not a sound or a video. */
  def canPlay(contentType: String, in: everyui.media.PlayIn): Boolean =
    everyui.media.MediaTypes.isMedia(contentType) && (in match {
      case everyui.media.PlayIn.WebView => WebGuest.plays(contentType)
      case everyui.media.PlayIn.VideoView => QtMedia.found.exists(_.plays(contentType))
    })
  /** Whether a web guest runs in an embed here: where the app was built with Qt WebEngine (`WebGuest`). */
  def embeds(): Boolean = WebGuest.available
  /** Why what is behind a WebView does not show through it where its page is clear (`WebView.seenThrough`), None where
    * it does: wherever the app was built with Qt WebEngine, under either renderer, under raster as an embed's guest is
    * (`embedNotSeenThrough`; since 0.1.107). */
  def webNotSeenThrough(): Option[String] = embedNotSeenThrough()
  /** Whether a WebView says where its page has gone and asks of where it goes (`WebView.followsAddress`,
    * `stopsNavigations`): wherever the app was built with Qt WebEngine. */
  def webFollowsAddress(): Boolean = WebGuest.available
  def webStopsNavigations(): Boolean = WebGuest.available
  /** Why a WebView's page has no profile of its own here (`WebView.whyNotFresh`), None where it has: wherever the app was
    * built with Qt WebEngine, an off-the-record one. */
  def webNotFresh(): Option[String] =
    if (WebGuest.available) None else Some("built without everyui-qt-web: no engine shows a page")
  /** Why what is behind an embed's guest does not show through its translucent ground (`Embed.seenThrough`, a terminal on
    * a translucent theme), None where it does: wherever the app was built with Qt WebEngine, under either renderer. Under
    * raster it is laid over the window's own pixels while nothing of the app's is drawn over it and no box it is in is
    * drawn through its effect (one that cuts what it holds at rounded corners, or fades it), and is drawn on the colour it
    * sits on meanwhile. */
  def embedNotSeenThrough(): Option[String] =
    if (WebGuest.available) None else Some("built without everyui-qt-web: no engine shows a page")
  // each embed's name, by its node
  private[render] val embedNames = scala.collection.mutable.LongMap.empty[String]
  def corners(): Boolean = false
  def toCorner(): Boolean = false

  /** What to do when the app is shown again after being away: its window restored, or back on the screen (its
    * workspace), told once and never at launch. Another window in front of it is not away. */
  def onResume(f: () => Unit): () => Unit = facts.onResume(f)
  def resumed(): Unit = facts.resumed()

  /** What to do when the app is no longer shown: its window minimised, or none of it shown by the system for a moment (on
    * another workspace, hidden, a compositor's suspended window), never as it closes (`onClose`). Returns what stops it
    * being told. */
  def onAway(f: () => Unit): () => Unit = facts.onAway(f)
  def away(): Unit = facts.away()

  /** `f` told as the platform says memory is short, on the thread that draws, after EveryUI's own caches are let go
    * (`everyui.perf.MemoryPressures`): on the JVM its tenured heap past 85% of its most after a collection, critical
    * past 95% (`everyui.qt.Os.watchHeap`); never on Scala Native. Returns what stops it being told. */
  def onMemoryPressure(f: everyui.MemoryPressure => Unit): () => Unit = {
    watchMemory()
    everyui.perf.MemoryPressures.listen(f)
  }

  private var memoryWatched = false

  /** Memory pressure heard from now on, and the layer's decoded pictures cut down at each (`Pictures.trim`). Once: as
    * the desktop starts (`QtDesktop`), and as the app first listens. */
  private[everyui] def watchMemory(): Unit = {
    val first = synchronized {
      val was = memoryWatched
      memoryWatched = true
      !was
    }
    if (first) {
      everyui.perf.MemoryPressures.cache(level => Pictures.trim(level))
      everyui.qt.Os.watchHeap(level => Host.after(0.0, () => everyui.perf.MemoryPressures.press(level)))
    }
  }

  // what the desktop keeps of the window acting (its paths, its values, who hears it): each window its own
  private def facts: everyui.window.WindowFacts = everyui.qt.QtWindow.current.facts

  /** The app asks before it is left while `guard` answers true, or any other guard does: here its window's close asks
    * Stay or Leave (`WindowLeave`). What removes it. */
  def leaveGuard(guard: () => Boolean): () => Unit = everyui.app.LeaveGuards.add(guard)
  def leaveGuardWhile(flag: reactify.Val[Boolean]): () => Unit = everyui.app.LeaveGuards.addWhile(flag)
  /** Leave the app as Back from its first screen does: nothing, and false, as Back leaves no window here. A window closes
    * with `everyui.Window.close`, and the app ends with `quit`. (0.1.119) */
  def leaveApp(): Boolean = false

  // (an address's secrets masked, a stream's token with them, whatever is logged: everyui.log.Redact)
  def log(message: String): Unit = {
    val line = everyui.log.Redact("[ui] " + message)
    // (its end with it, in one write: Chromium's processes write to the same place, and one of theirs came between the two)
    print(line + "\n")
    // out at once: Scala Native holds what goes to a file or a pipe until its buffer fills, and lost the last lines a
    // run logged where it ended (a check reading them, a journal)
    System.out.flush()
    heard(line)
  }
  /** What hears each line logged besides the console: a walk waiting for one (`QtWalk`'s `until`). */
  private[everyui] var heard: String => Unit = _ => ()

  /** A failure with its cause: the console gets the stack, an address's secrets in it masked as well. */
  def logError(message: String, t: Throwable): Unit = {
    print(everyui.log.Redact("[ui] ERROR " + message + ": " + t.toString) + "\n")
    System.err.print(everyui.log.Redact(stackOf(t)))
  }

  def ticks(): Double = System.nanoTime() / 1.0e6

  def imagePath(name: String): String = resolvePath("/images/" + name)

  def kind: PlatformKind = PlatformKind.Desktop
  /** A window has a pointer and a keyboard; `--pointer=false` on the launch tries a phone's touch, and `--remote=true` or
    * `--keyboard=false` a TV's behaviour, as on the JavaFX desktop. */
  def pointerSupport(): Boolean = !Host.args.get("pointer").contains("false")
  def touchSupport(): Boolean = Host.args.get("pointer").contains("false")
  def remoteNavigation(): Boolean = Host.args.get("remote").contains("true")
  def keyboardSupport(): Boolean = !remoteNavigation() && !Host.args.get("keyboard").contains("false")

  /** The shared ScrollContainer scrolls. */
  def nativeScroll(): Boolean = false
  /** The system's browser (or the app that owns the address) at `url` (QDesktopServices, through the portal where the
    * app is sandboxed), and `done` told whether it was opened. */
  def openUrl(url: String, done: Boolean => Unit = _ => ()): Unit = {
    val opened = Abi.eui_open_url(url) == 0
    if (!opened) log("openUrl: nothing opens " + everyui.log.Redact(url))
    done(opened)
  }
  def navigate(url: String): Unit = openUrl(url)
  /** A page's description of itself (`everyui.seo.SEO`): only its title has a place here. */
  def setSEO(meta: everyui.seo.SEO): Unit = setTitle(meta.title)
  def drawn(): Unit = ()
  def measuresInBatches: Boolean = false
  /** Whether a line of words held to a limit is cut there with an ellipsis, and wrapping words wrapped there, by the
    * platform itself, with nothing measured (`TextView`): not here, where the words are measured and cut. */
  def cutsAtLimit: Boolean = false
  def beforePaint(f: () => Unit): Unit = f()
  def afterFirstPaint(f: () => Unit): Unit = f()

  /** The window's title, after what the app at work says of itself there where it asked (`BusyDisplay`). */
  def setTitle(title: String): Unit = {
    BusyDisplay.title = title
    Host.setStr(Host.root, Ids.Title, BusyDisplay.prefix + title)
  }
  /** Whether a `Backdrop` plays its video behind a screen: where the build has Qt Multimedia (everyui-qt-media), muted (its
    * player then opens no stream of sound), looping, covering its box under what is over it, and resting while the
    * window is away (`onAway`) or nobody has used the app for its `idleSeconds`, under either renderer. */
  def backdropVideo(): Boolean = QtMedia.found.nonEmpty

  /** A light tick under the finger (`everyui.event.Haptics`): nothing here has one to give. */
  def hapticTick(): Unit = ()

  /** Whether people ask for less motion: no setting of the desktop's is read here, as on the JavaFX desktop. */
  def reduceMotion(): Boolean = false
  def watchReduceMotion(f: Boolean => Unit): Unit = ()
  def systemTextScale(): Double = 1.0
  def watchTextScale(f: Double => Unit): Unit = ()
  def timeScale(): Double = 1.0
  /** "dark" or "light": the desktop's own scheme, as Qt reads it (the portal's, KDE's or GNOME's setting). */
  def systemColorScheme(): String = Host.getStr(0L, Ids.ColorScheme)
  /** The scheme as the person changes it. */
  def watchColorScheme(f: String => Unit): Unit = Host.onWindow(Ids.Scheme, (_, _, s) => f(s))
  /** `words` read out by a screen reader (AT-SPI's announcement), politely, after what it is saying. */
  def announce(words: String): Unit = Abi.eui_announce(words, 0)
  /** At once, over what it is saying. */
  def alert(words: String): Unit = Abi.eui_announce(words, 1)
  /** The screen kept on and the session kept from going idle while `on` (the desktop portal's Inhibit, else the
    * session's screensaver), or let go again. */
  def keepAwake(on: Boolean): Unit = everyui.qt.Portal.keepAwake(on)
  /** A count of what is new on the app's icon: on its entry in the dock or the task manager (`BusyDisplay`), none for 0. */
  def setBadge(count: Int): Unit = {
    BusyDisplay.count = if (count > 0) count else -1
    BusyDisplay.told()
  }
  /** The app's own notifications, through the desktop's notification server (or the portal's inside Flatpak), over the
    * session bus (`everyui.tray.DesktopNotices`): Granted while one answers, Refused while none does. */
  def notificationPermission: reactify.Val[everyui.Permission] = notices.permission
  /** A Linux desktop has no prompt: the server looked for again. */
  def askNotificationPermission(): Unit = notices.ask()
  /** A notification, its tag replacing the one before, a click bringing the window that asked to the front. */
  def showNotice(notice: everyui.push.Notice, onClick: () => Unit): Unit = notices.show(notice, onClick)
  private[everyui] lazy val notices: everyui.tray.DesktopNotices = new everyui.tray.DesktopNotices(() => Host.app,
    () => true, token => Abi.eui_activation_token(token))
  /** Every colour on the screen scaled, channel by channel (1 each leaves it as it is). */
  def tint(red: Double, green: Double, blue: Double): Boolean = {
    def channel(v: Double): String = { val h = math.round(math.max(0.0, math.min(1.0, v)) * 255.0).toInt.toHexString; if (h.length < 2) "0" + h else h }
    val multiply = if (red >= 0.999 && green >= 0.999 && blue >= 0.999) "" else "#" + channel(red) + channel(green) + channel(blue)
    // every window's
    everyui.qt.QtWindow.all.foreach(w => if (w.root != 0L) Host.setStr(w.root, Ids.Multiply, multiply))
    true
  }
  /** The app named (`NaboTV (tv.nabo.app)`) to the servers its pictures come from, as their User-Agent. */
  def identify(app: String): Unit = agent = app
  private[render] var agent: String = ""

  /** Whether copyText reaches a clipboard: it does, unless `--clipboard=false` on the launch tries a platform without one. */
  def clipboard(): Boolean = !Host.args.get("clipboard").contains("false")
  /** Whether people select text with the pointer (`Component.selectable`, `TextSelection`): as on the web, but for a
    * television's behaviour (`--remote=true`). */
  def selectsText(): Boolean = !remoteNavigation()
  /** The words selected with the pointer, or "". */
  def selectedText(): String = if (selectsText()) TextSelection.text() else ""
  /** The words selected as clean HTML and plain prose, where they lie in views that say how they copy
    * (`Component.copyAs`, `TextSelection`). */
  def selectedRich(): Option[(String, String)] = if (selectsText()) TextSelection.selection() else None
  def copyText(text: String): Unit = if (clipboard()) Abi.eui_clipboard_set(text, "")
  /** `text` on the clipboard, then `done` told whether it was put there (QClipboard holds it as asked). */
  def copyThen(text: String, done: Boolean => Unit): Unit =
    if (!clipboard()) done(false)
    else done(Abi.eui_clipboard_set(text, "") == 0)
  /** `html` and `text` on the clipboard together: an email or a document pastes the HTML, a plain field the text. */
  def copyRich(html: String, text: String): Unit =
    if (clipboard()) Abi.eui_clipboard_set(text, html)

  /** No address bar, but a path all the same: `--path=` to start at a screen, and whatever the app pushes after, kept
    * as a browser keeps its history (`everyui.app.PathHistory`). */
  def path(): String = facts.path
  def pushPath(path: String): Unit = {
    paths.push(path)
    facts.path = path
  }
  def onPath(f: String => Unit): Unit = paths.listen(f)
  private def paths: everyui.app.PathHistory = facts.paths

  def parseMessages(arb: String): Map[String, String] = everyui.i18n.Arb.parse(arb)

  /** A text file under the assets (a translation), by the address `resolvePath` makes, at once; or one at an http(s)
    * address, fetched and answered on the thread that draws; "" if it is not there. */
  def readText(path: String, done: String => Unit): Unit =
    if (path.startsWith("http://") || path.startsWith("https://"))
      everyui.network.NetworkBackend.http(everyui.network.HttpCall("GET", path, timeout = 30.0)).attempt.map { r =>
        val text = r.toOption.filter(_.ok).map(_.body).getOrElse("")
        later(() => done(text))
      }.start()
    else done(try new String(Files.readAllBytes(new File(Host.file(path)).toPath), "UTF-8") catch { case _: Exception => "" })

  def fromCodePoint(codePoint: Int): String = new String(Character.toChars(codePoint))

  /** The system's language, as a BCP 47 tag (`en-US`); `--language=` on the launch tries another. */
  def language(): String = Host.args.getOrElse("language", Host.getStr(0L, Ids.Language))
  def setLanguage(code: String): Unit = ()

  /** The window's reading direction: every text node and field follows it. */
  def setDirection(rtl: Boolean): Unit = Host.setStr(0L, Ids.Direction, if (rtl) "rtl" else "ltr")

  /** Back a path, which the app hears (`onPath`): whether there was one. */
  def historyBack(): Boolean = arrive(paths.back())
  def replacePath(path: String): Unit = {
    paths.replace(path)
    facts.path = path
  }
  /** The history of the window acting started afresh at the path showing, as at a launch there: nothing to go back or
    * forward to. The app is told nothing, its path being the same. (0.1.119) */
  def clearPaths(): Unit = paths.clear()
  def historyForward(): Boolean = arrive(paths.forward())
  private def arrive(step: Option[String]): Boolean = facts.arrive(step)
  /** A BrowserBack or BrowserForward nothing in the app took: a path back or forward where the app listens to its path
    * (`everyui.app.History.untaken`). Whether it went. */
  private[everyui] def untaken(key: String): Boolean = everyui.app.History.untaken(key, paths)

  /** Whether there is a path to go back to, or forward to again (`everyui.app.PathHistory`): for an app's own Back and
    * Forward buttons. */
  def canGoBack: reactify.Val[Boolean] = paths.canBack
  def canGoForward: reactify.Val[Boolean] = paths.canForward
  /** A step back or forward through the paths, as the keys made for it take one (`everyui.app.History`): whether
    * there was one. */
  def back(): Boolean = historyBack()
  def forward(): Boolean = historyForward()

  /** A value kept for the window acting alone, as long as it is open, as a browser window's session storage. "" when
    * there is none. */
  def windowSetting(name: String): String = facts.settings.getOrElse(name, "")
  def saveWindowSetting(name: String, value: String): Unit =
    facts.settings = if (value.isEmpty) facts.settings - name else facts.settings + (name -> value)

  /** The time zone the desktop is in, as IANA names it ("America/Chicago"). */
  def timeZone(): String = Host.getStr(0L, Ids.Zone)
  def onTimeZone(f: () => Unit): () => Unit = everyui.date.TimeZones.onChange(f)

  def openUrlLater(waiting: String = ""): everyui.app.UrlTarget = new everyui.app.UrlTarget(url => openUrl(url), () => ())

  def marked(name: String, at: Double): Unit = if (launchArg("marks") == "1") log("[mark] " + name + " " + at.toString)
  def expose(name: String, f: () => String, json: Boolean): Unit = ()

  /** What to do as the app's window gets the focus back from another window in front of it. */
  def onFocus(f: () => Unit): () => Unit = facts.onFocus(f)
  /** What to do as the app's window loses the focus to another, though it may still be in sight. */
  def onBlur(f: () => Unit): () => Unit = facts.onBlur(f)
  /** Whether the app's window has the focus now: the window's own say (Qt's active window). */
  def windowFocused(): Boolean = everyui.qt.QtWindow.current.facts5(1) != 0.0
  /** Said by the layer as the window gets the focus (`has`) or loses it; told once each way. */
  def windowFocus(has: Boolean): Unit = facts.focusNow(has)

  /** What to do as the window acting is closed for good (the app with it, where it is the last): only what can be done
    * at once, then and there. */
  def onClose(f: () => Unit): () => Unit = facts.onClose(f)
  def closing(): Unit = facts.closing()

  /** A new window of this app at `path` (in the app: `/w/3`, never another site), in this process, its content made by
    * the launch's `run` with it acting (`everyui.Window`, `QtDesktop`): the size of this one and 32 pixels below and to
    * the right of it, where the window manager lets an app say (X11; under Wayland it chooses). Named (`name`), it is
    * kept under the name between runs (`Window.name`): opened under it again, it comes back on its screen, its place, size
    * and state, where the compositor keeps them (Wayland's session management). False where the path is not the app's. */
  def openWindow(path: String, geometry: Option[everyui.WindowGeometry] = None, name: String = ""): Boolean =
    everyui.window.Windows.valid(path) && everyui.window.Windows.openAt(path, geometry, name)
  def richEditing(): Boolean = false
  def safeArea(): everyui.layout.Insets = everyui.layout.Insets.none
  /** The whole window, where it reaches past the screen the app is laid out in, behind a phone's bars: nowhere here. */
  def windowBox(): Option[everyui.spatial.Rect] = None
  def setEdges(hex: String): Unit = ()
  def declareColorScheme(on: Boolean): Unit = ()

  /** Which build is running, as the launch says it (`--build=…`); "" where it does not. */
  def buildId(): String = launchArg("build")
  def reload(): Boolean = false

  // the system's network as Qt's network information says it (`eui_online`), followed from the first time it is asked;
  // asked first off the thread that draws, it is read there on the next turn (true meanwhile)
  private lazy val onlineNow: reactify.Var[Boolean] = {
    val v = reactify.Var[Boolean](true)
    def read(): Unit = {
      Host.onWindow(Ids.Online, (a, _, _) => v @= a != 0.0)
      v @= Abi.eui_online() != 0
    }
    if (onDrawingThread()) read() else later(() => read())
    v
  }
  /** Whether the device has a network, as Qt's network information says (QNetworkInformation's reachability:
    * NetworkManager's, GLib's or ConnMan's), followed as it changes: false only where the system says it is
    * disconnected, true where it has a network (the local one is enough), and true where nothing says (no backend). A
    * socket still finds out whether the server answers by trying. */
  def online: reactify.Val[Boolean] = onlineNow

  /** `f` on a thread that does not draw, for work a frame should not wait on; whatever it hands back goes by `later`.
    * A failure is logged, told (`Errors.onCallbackThrow`, as "Platform.offThread") and goes no further. */
  def offThread(f: () => Unit): Unit =
    work.execute(() => try f() catch { case t: Throwable => everyui.error.Errors.callbackThrew("Platform.offThread", t) })
  private lazy val work: java.util.concurrent.ExecutorService = java.util.concurrent.Executors.newSingleThreadExecutor(r => {
    val thread = new Thread(() => { everyui.qt.Os.nameThread("everyui-work"); r.run() }, "everyui-work")
    thread.setDaemon(true)
    thread
  })
  /** Whether this is the thread that draws, the one the window was made on. */
  def onDrawingThread(): Boolean = Thread.currentThread() eq Host.drawing
  def readsLater(node: RenderNode): Boolean = false

  /** `f` on the thread that draws, on a later turn of its loop: from any thread. */
  def later(f: () => Unit): Unit = Host.after(0.0, () => guarded("Platform.later", f))
  def afterTurn(f: () => Unit): Unit = later(f)
  /** `f` on the thread that draws once `seconds` have passed (a precise QTimer). */
  def after(seconds: Double, f: () => Unit): Unit = Host.after(seconds * 1000.0, () => guarded("Platform.after", f))
  // A callback run on the thread that draws for the app (`later`, `after`): a throw out of it, which the layer's timer
  // caught and logged (`uncaughtHere`), caught here, counted (`errorsSeen`) and told (`Errors.onCallbackThrow`) as on
  // the other platforms; only the VM's own breakdowns go on.
  private def guarded(where: String, f: () => Unit): Unit =
    try f() catch {
      case t: Throwable =>
        if (t.isInstanceOf[InternalError] || t.isInstanceOf[UnknownError]) throw t
        uncaught.incrementAndGet()
        everyui.error.Errors.callbackThrew(where, t)
    }

  /** A value kept across launches (`Settings`: a file in XDG_CONFIG_HOME), or "" when there is none. */
  def setting(name: String): String = Settings.get(name)
  def saveSetting(name: String, value: String): Unit = { Settings.put(name, value); () }
  /** Keep `value` under `name` on disk before this returns ("" forgets it): written as `saveSetting` writes it, and the
    * file synced to the disk before it is moved into place. Whether it was written. */
  def saveSettingNow(name: String, value: String): Boolean = Settings.put(name, value, durable = true)
  // nowhere safer than the settings to keep a secret here, as on the JavaFX desktop
  def secret(name: String): String = setting(name)
  def saveSecret(name: String, value: String): Unit = saveSetting(name, value)
  def secretThen(name: String, got: String => Unit): Unit = got(secret(name))

  /** The device's own store of documents (see [[everyui.store.Store]]): a file each under the app's own directory in
    * XDG_DATA_HOME (~/.local/share/<app>/store/<space>/<key>.json). */
  private def storeSafe(name: String): String = name.map(c => if (c.isLetterOrDigit || c == '.' || c == '-') c else '_')
  private def storeDir(space: String): File = {
    val dir = new File(new File(Settings.directory("data"), "store"), storeSafe(space))
    dir.mkdirs()
    dir
  }
  private def storeFile(space: String, key: String): File = new File(storeDir(space), storeSafe(key) + ".json")

  def storeGet(space: String, key: String, got: Option[String] => Unit): Unit = got(
    try {
      val file = storeFile(space, key)
      if (!file.isFile) None
      else {
        val text = new String(Files.readAllBytes(file.toPath), "UTF-8")
        if (text.isEmpty) None else Some(text)
      }
    } catch { case _: Throwable => None })
  def storePut(space: String, key: String, value: String, done: () => Unit): Unit = {
    try Files.write(storeFile(space, key).toPath, value.getBytes("UTF-8")) catch { case _: Throwable => () }
    done()
  }
  def storeDelete(space: String, key: String, done: () => Unit): Unit = {
    try storeFile(space, key).delete() catch { case _: Throwable => () }
    done()
  }
  def storeKeys(space: String, got: List[String] => Unit): Unit = got(
    Option(storeDir(space).listFiles()).getOrElse(Array.empty[File]).toList
      .map(_.getName).filter(_.endsWith(".json")).map(n => n.substring(0, n.length - 5)))
  def storeClear(space: String, done: () => Unit): Unit = {
    Option(storeDir(space).listFiles()).getOrElse(Array.empty[File]).foreach(f => try f.delete() catch { case _: Throwable => () })
    done()
  }

  def deviceModel(): String = deviceName()
  def launchesApps(): Boolean = false
  def deviceProfile(): List[(String, String)] = Nil
  /** What the machine says of itself (`everyui.perf.Perf.device`): its system, the memory it has and its cores. */
  def deviceHint(): everyui.perf.DeviceHint = everyui.perf.DeviceHint(
    model = Some("Linux " + System.getProperty("os.arch", "")),
    appMemoryMb = memInfo("MemTotal").map(kb => (kb / 1024L).toInt),
    cores = Some(Runtime.getRuntime.availableProcessors))
  def memoryLevel(): String = ""
  /** The share of the machine's memory in use. */
  def memoryUsedPct(): Int = (for (total <- memInfo("MemTotal"); free <- memInfo("MemAvailable")) yield
    ((total - free).toDouble * 100.0 / total.toDouble).toInt).getOrElse(-1)
  /** Its memory in words, for `everyui.perf.FrameLog` and `Debug`'s heap line: what the process holds, of the
    * machine's, what of it the system has swapped out, and the page faults so far that read from disk (the swap among
    * them): a collection marks and sweeps the whole heap, so one whose pages were swapped out reads them back, and a
    * count that climbs with a long pause says the pause was the disk's. */
  def memoryNote(): String = {
    val status = read("/proc/self/status")
    def kb(name: String): Long = status.linesIterator.find(_.startsWith(name + ":"))
      .flatMap(_.split("\\s+").lift(1)).flatMap(_.toLongOption).getOrElse(0L)
    val faults = read("/proc/self/stat").split(')').lastOption.map(_.trim.split(' '))
      .flatMap(_.lift(9)).getOrElse("?")
    "rss " + everyui.perf.FrameLog.megabytes(kb("VmRSS").toDouble * 1024.0) + " of " +
      memInfo("MemTotal").map(kb => math.round(kb.toDouble / 1024.0).toString).getOrElse("?") + " MB, swapped " +
      everyui.perf.FrameLog.megabytes(kb("VmSwap").toDouble * 1024.0) + " MB, " + faults + " faults from disk"
  }
  private def memInfo(name: String): Option[Long] = read("/proc/meminfo").linesIterator.find(_.startsWith(name + ":"))
    .flatMap(_.split("\\s+").lift(1)).flatMap(_.toLongOption)
  private def read(path: String): String = try new String(Files.readAllBytes(new File(path).toPath), "UTF-8") catch { case _: Throwable => "" }

  /** How often the screen the window is on is drawn, in Hz. */
  def refreshRate(): Double = everyui.qt.QtWindow.current.facts5(2)
  /** How many errors nothing caught this run has seen: a handler the layer called (a key, a pointer, a frame, a
    * timer), or a thread's uncaught exception. */
  def errorsSeen(): Int = {
    hearUncaught
    uncaught.get
  }
  def turnsCutOff(): Int = 0
  /** `f` told the message and the stack of every exception nothing catches, as it goes to the console. */
  def onUncaught(f: (String, String) => Unit): Unit = {
    hearUncaught
    uncaughtHooks = uncaughtHooks :+ f
  }
  /** An exception out of a handler the layer called (`Host.dispatch`): told, logged, and the app goes on. */
  private[everyui] def uncaughtHere(what: String, t: Throwable): Unit = {
    uncaught.incrementAndGet()
    uncaughtHooks.foreach(f => try f(t.toString, stackOf(t)) catch { case _: Throwable => () })
    logError("in a " + what, t)
  }
  def launchComplete(): Unit = ()
  def beacon(name: String): Unit = ()
  def signedIn(on: Boolean): Unit = ()
  def stackOf(t: Throwable): String = {
    val out = new java.io.StringWriter
    t.printStackTrace(new java.io.PrintWriter(out))
    out.toString
  }
  @volatile private var uncaughtHooks: List[(String, String) => Unit] = Nil
  private val uncaught = new java.util.concurrent.atomic.AtomicInteger(0)
  private lazy val hearUncaught: Unit = {
    val before = Thread.getDefaultUncaughtExceptionHandler
    Thread.setDefaultUncaughtExceptionHandler((thread: Thread, t: Throwable) => {
      uncaught.incrementAndGet()
      uncaughtHooks.foreach(f => try f(t.toString, stackOf(t)) catch { case _: Throwable => () })
      if (before != null) before.uncaughtException(thread, t)
      else {
        System.err.print("Exception in thread \"" + thread.getName + "\" ")
        t.printStackTrace(System.err)
      }
    })
  }

  /** Whether this platform can take a picture of the app's own window (`everyui.capture.Snapshot`): the layer draws it. */
  def screenshots: Boolean = SnapshotAccess.supported()
  /** What the window acting shows, as a PNG in base64, no more than 1920 across; "" where it cannot be had, and off the
    * thread that draws. Its own window, never the screen, so the compositor is asked nothing. */
  def screenshot(): String = SnapshotAccess.screenshot()
  def decodes(codec: String): Boolean = true
  def decodes(codec: String, container: String, profile: String = "", level: String = "", bitDepth: Int = 0): Boolean =
    decodes(codec)
  def canInstallApps(): Boolean = false
  def openInstallSettings(): Unit = ()
  def installApp(url: String, progress: Double => Unit, done: Option[String] => Unit): Unit =
    done(Some("Updates install only on Android"))
  def relatedApps(): everyui.async.Task[Option[List[everyui.RelatedApp]]] = everyui.async.Task.pure(None)
  def collect(): Unit = ()
  /** Whether `blur` is drawn: it is, but below Full (`everyui.perf.Quality`). */
  def blurs(): Boolean = everyui.perf.Quality.effects
  def emoji(): Boolean = true
  def dictation(): Boolean = false
  def dictate(heard: (String, Boolean) => Unit, ended: () => Unit): () => Unit = {
    ended()
    () => ()
  }
  def localAddress(): String = ""
  def deviceSerial(): String = ""

  /** Whether this is a build made to be tried, not one people are given (CONSUMING, "A build made to be tried"): one
    * run with `-Deveryui.debugBuild=true`, as nothing else tells it here (a native program takes no such option: it is
    * false there, unless the app sets the property itself as it starts). */
  def debugBuild: Boolean = System.getProperty("everyui.debugBuild") == "true"
  def installStore(): String = ""
  def appVersion(): Int = 0
  def appVersionName(): String = ""
  def captionStyle(): Option[everyui.text.CaptionStyle] = None

  /** The kernel's release ("6.17.2"), as the JVM's os.version has it on Linux. */
  def osVersion(): String = read("/proc/sys/kernel/osrelease").trim
  /** The machine's name. */
  def deviceName(): String = Option(read("/proc/sys/kernel/hostname").trim).filter(_.nonEmpty).getOrElse("Desktop")

  /** A desktop has text fields of its own. */
  def nativeInput(): Boolean = true
  def editText(title: String, value: String, secure: Boolean, done: String => Unit): Unit = ()
  def editField(title: String, value: String, secure: Boolean, autofill: String, numeric: Boolean,
                done: String => Unit): Unit = editText(title, value, secure, done)

  /** A face of the app's own, registered with Qt from its file beside EveryUI's. */
  def registerFont(face: Face): Unit = {
    val file = new File(Host.assets, "fonts/" + face.file)
    if (file.isFile) fontFile(file.getAbsolutePath)
  }
  /** A colour emoji face of the app's own (`Faces.colorEmoji`), registered where this Qt draws it in colour: a COLRv1
    * face is drawn by a Qt whose FreeType has COLRv1's paints (Arch's 6.12.0) and as nothing by one without (the
    * bundle's 6.12.1, Ubuntu 24.04's 6.4.2), where it is left out, so the system's own colour emoji (a CBDT face,
    * which every Qt draws) are drawn in its place, and the answer is false. */
  def registerColorEmoji(face: Face): Boolean = {
    val file = new File(Host.assets, "fonts/" + face.file)
    file.isFile && fontFile(file.getAbsolutePath) == 0
  }
  // each font file loaded, once, and what came of it (`eui_load_font`: 0 taken, 1 no face, 2 a colour face this Qt draws
  // as nothing, left out): the launch loads every file of fonts/, and a face the app registers is one of them
  private val fontsLoaded = scala.collection.mutable.Map.empty[String, Int]
  private[everyui] def fontFile(path: String): Int = fontsLoaded.getOrElseUpdate(path, Abi.eui_load_font(path))

  /** The window in the app's units: its size over the size the app is drawn at (everyui.theme.UiScale). */
  def screenWidth(): Double = Host.width / everyui.theme.UiScale()
  def screenHeight(): Double = Host.height / everyui.theme.UiScale()
  def screenRoom(): Double = Host.width
  /** Screen pixels to a layout unit: the screen's own scale (2 on a HiDPI display), times the size the app is drawn at. */
  def pixelRatio(): Double = math.max(1.0, everyui.qt.QtWindow.current.facts5(0)) * everyui.theme.UiScale()
  /** The app drawn `factor` times its size (everyui.theme.UiScale): every node's place, size and words scaled by the
    * layer from the window's top left, and the pointer's places scaled back. */
  def setUiScale(factor: Double): Unit = if (factor != Host.uiScale || !scaled) {
    // the app's, every window's: told once, though each window's screen asks
    scaled = true
    Host.uiScale = factor
    Abi.eui_set_f64(0L, Ids.Scale, factor)
  }
  private var scaled = false

  /** `--freeze=<seconds>`: step the animation that far on a virtual clock and stop. Negative when absent. */
  def freezeSeconds(): Double = if (launchWords("freeze")) Host.freeze else -1.0
  /** The frozen frame is complete: with `--screenshot=`, saved as a PNG, and the app ends. */
  def frozen(): Unit = if (Host.screenshot.nonEmpty) later(() => {
    val saved = Abi.eui_screenshot(Host.screenshot)
    log(if (saved == 0) "screenshot " + Host.screenshot else "screenshot failed (" + saved + ")")
    quit()
  })

  def installedApps(ids: List[String]): List[String] = Nil
  def findMediaServers(seconds: Double, found: List[everyui.MediaServer] => Unit): Unit = later(() => found(Nil))

  /** `--name=value` on the launch, or "". */
  def launchArg(name: String): String =
    if (!launchWords(name)) "" else relaunched.getOrElse(name, Host.args.getOrElse(name, ""))

  /** Which of the words a launch says count, by name (`path`, `debug`, the app's own), for `launchArg`, `onLaunch` and what
    * EveryUI itself reads (`freeze`, `debug` and the rest): every one until the app says otherwise, once, as the first
    * thing it does. The desktop's own options (`QtDesktop.launch`'s) are not
    * among them: they are read as it starts, from the command line alone. (0.1.126)
    *
    * {{{ Platform.launchWords = name => name == "path" || name == "data" }}} */
  var launchWords: String => Boolean = _ => true

  // what later launches told the app (`--tell=`), each value in the place of the one before it
  private var relaunched: Map[String, String] = Map.empty
  /** A launch of the app again told its parameters (`--tell=`, `everyui.window.Windows`): whether anything here hears. */
  private[everyui] def toldLaunch(params: Map[String, String]): Boolean = launchers.nonEmpty && {
    relaunched = relaunched ++ params
    launched(params)
    true
  }
  /** Each launch of the running app that names what to tell it (`--tell=data --data=…`), with those parameters. */
  def onLaunch(f: Map[String, String] => Unit): () => Unit = {
    launchers = launchers :+ f
    () => launchers = launchers.filterNot(_ eq f)
  }
  /** The launch told, with those of its parameters that count (`launchWords`); not one that says nothing else. */
  def launched(params: Map[String, String]): Unit = {
    val counted = params.filter(p => launchWords(p._1))
    if (counted.nonEmpty || params.isEmpty) launchers.foreach(f => f(counted))
  }
  private var launchers: List[Map[String, String] => Unit] = Nil

  /** The window closed and the loop ended: the process ends once `main` returns. Its windows closing so keep what the
    * compositor keeps of them (`Window.name`). */
  def quit(): Unit = {
    everyui.qt.QtDesktop.quitting = true
    Abi.eui_quit()
  }

  /** `millis` since the epoch as local `yyyy-MM-dd HH:mm:ss`, by the zone's offset then (Qt's QTimeZone). */
  def localDateTime(millis: Long): String = {
    val t = java.time.LocalDateTime.ofEpochSecond(Math.floorDiv(millis, 1000L), 0,
      java.time.ZoneOffset.ofTotalSeconds((zoneOffset(millis) / 1000L).toInt))
    f"${t.getYear}%04d-${t.getMonthValue}%02d-${t.getDayOfMonth}%02d ${t.getHour}%02d:${t.getMinute}%02d:${t.getSecond}%02d"
  }
  /** How far the device's clock is ahead of UTC at `millis`, in milliseconds. */
  def zoneOffset(millis: Long): Long = Abi.eui_zone_offset(millis.toDouble).toLong
  /** The first moment after `millis` the zone's offset changes, from its rules; Long.MaxValue where it never does. */
  def zoneChangeAfter(millis: Long): Long = {
    val next = Abi.eui_zone_next(millis.toDouble)
    if (next < 0.0) Long.MaxValue else next.toLong
  }

  def webSocketOrigin(): String = ""
  /** Where this app's server is, to resolve its relative URLs against: the setting "everyui.origin", else "". */
  def origin(): String = setting("everyui.origin")

  /** Every key in the window, by the web's name, pressed or released; a chord of the path history's (Alt+Left: where
    * nothing that types has the key) by the name of the key made for it, and a BrowserBack or BrowserForward nothing
    * took steps through the path's history (`everyui.app.History`). */
  def onKey(f: (String, Boolean) => Boolean): Unit = Host.onKey((key, pressed) => {
    if (pressed && everyui.perf.Perf.on) everyui.perf.Perf.keyed()
    val name = everyui.app.History.named(key)
    f(name, pressed) || (pressed && untaken(name))
  })
  def modifiers(): everyui.event.Modifiers = {
    val b = Host.modifierBits
    everyui.event.Modifiers((b & 1) != 0, (b & 2) != 0, (b & 4) != 0, (b & 8) != 0)
  }
  /** What Option makes of the key being reported, on a Mac. */
  def optionKey(): everyui.event.OptionKey = Host.option
  def keyRepeat(): Boolean = (Host.modifierBits & 16) != 0
  /** Words an input method composes go to the field itself, never as keys. */
  def keyComposing(): Boolean = false
  /** Which of the window's pointer events is being reported: the same number for each node one climbs through. */
  def pointerEvent(): Long = Host.pointerSerial
  def pointerButton(): Int = Host.button
  def pointerFinger(): Boolean = false
  /** The embed the key being reported is meant for, "" for none: the one whose web view has the focus. */
  def keyEmbed(): String = embedNames.getOrElse(Host.keyNode, "")
  def commandKey(): Boolean = false

  def onResize(f: () => Unit): Unit = everyui.qt.QtWindow.current.onWindow(Ids.Resize, (_, _, _) => f())

  def random(): Double = math.random()
  def sqrt(x: Double): Double = math.sqrt(x)
  def pow(x: Double, y: Double): Double = math.pow(x, y)
  def sin(x: Double): Double = math.sin(x)
  def cos(x: Double): Double = math.cos(x)

  /** A site-absolute path: the app's own file under the assets where it has one, else its server's (`address`). */
  def resolvePath(path: String): String =
    if (path.startsWith("/") && !path.startsWith("//")) address(path)
    else "file://" + new File(Host.assets, path).getAbsolutePath

  /** Where `uri` is read from: a site-absolute path (`/api/portrait/3`) is the app's own file under the assets where
    * it has one, else its server's (`origin`); anything else as it is. */
  def address(uri: String): String =
    if (!uri.startsWith("/") || uri.startsWith("//")) uri
    else {
      val packaged = new File(Host.assets, uri.stripPrefix("/").takeWhile(c => c != '?' && c != '#'))
      val server = origin()
      if (packaged.isFile || server.isEmpty) "file://" + packaged.getAbsolutePath else server.stripSuffix("/") + uri
    }

  /** The picture at `uri` as `across` by `down` cells, each its average colour (0xRRGGBB, row by row): what words over
    * it are judged against (`everyui.access.Access`). Nothing where it will not load. */
  def pictureCells(uri: String, across: Int, down: Int, read: List[Int] => Unit): Unit = Pictures.load(uri) { name =>
    if (name.isEmpty || across <= 0 || down <= 0) read(Nil)
    else {
      val cells = new Array[Int](across * down)
      val ok = Abi.eui_image_cells(name, across, down, cells)
      read(if (ok == 0) cells.toList else Nil)
    }
  }

  /** Load `uri` and report its natural size (an SVG's own): at once from a file, once it arrives from the network, 0 x 0
    * if it cannot be had or decoded. */
  def loadImage(uri: String, loaded: (Double, Double) => Unit): Unit = Pictures.load(uri) { name =>
    if (name.isEmpty) {
      if (Pictures.notThere(uri)) everyui.image.PictureLoad.missing(uri)
      Pictures.refusal(uri).foreach(s => everyui.image.PictureLoad.refused(uri, s))
      loaded(0.0, 0.0)
    }
    else {
      val (w, h) = Pictures.size(name)
      loaded(w, h)
    }
  }

  /** The bundled faces are registered with Qt at launch. */
  def loadFont(family: String, weight: Int, loaded: () => Unit): Unit = loaded()
  def whenFontsReady(f: () => Unit): Unit = f()

  def frameTimings(f: (Double, Double) => Unit): Boolean = false
  /** Frames on demand (`everyui.task.Frames`): the app asks for each frame it needs, and the window is drawn only when
    * something changed. */
  def framesOnDemand(): Boolean = true
  /** `f` once, on the next tick of the window's frame clock. */
  def nextFrame(f: () => Unit): Unit = Host.nextFrame(f)
  def animate(tick: () => Unit): Unit = {
    def frame(): Unit = {
      tick()
      Host.nextFrame(() => frame())
    }
    Host.nextFrame(() => frame())
  }
}

package everyui.activity

import android.app.Activity
import android.graphics.Color
import android.os.Bundle
import android.view.{InputDevice, KeyEvent, MotionEvent, View, ViewGroup, WindowInsets, WindowInsetsController, WindowManager}
import everyui.render.{Host, NodeGroup}

/** The Android entry point an app's activity extends: a full-screen window whose content view is the render root,
  * then `run` (the app's `main`).
  *
  * tools/check.sh launches it with `--es freeze 0.434` to freeze a frame, and `--es viewport 1920x1080` to lay out at
  * that size whatever the screen — so a phone emulator produces the same frame as a 1080p TV (and shows its top-left
  * corner). */
abstract class EveryUIActivity extends Activity {
  /** The app: build its screens. */
  protected def run(): Unit

  override def onCreate(savedInstanceState: Bundle): Unit = {
    super.onCreate(savedInstanceState)
    ServiceRuntime.init(this)
    Host.activity = this
    EveryUIActivity.presence.created(this)
    everyui.render.Platform.launchWords = launchWords
    // what another app says as if it were EveryUI's own is not read (LaunchSeal)
    setIntent(everyui.render.LaunchSeal.opened(this, getIntent))
    // a notice's button that opened the app: the notice taken away (everyui.push.Notice's actions)
    everyui.render.BackgroundAccess.cancelled(this, getIntent)
    everyui.network.NetworkBackend.init()   // rapid on a thread pool, before anything starts a Task
    EveryUIActivity.agent(this)
    // the time zone read again as Android says it changed, for the local times worked out from it
    everyui.render.ZoneWatch.start(this)
    // a frame the loop asked for and never had is asked for again, and logged with where the loop was woken from
    everyui.task.Frames.guarded = true
    everyui.task.Frames.origin = () => new everyui.render.WokeFrom
    // where a change made off the main thread was made, logged in a debug build or where the launch asks (`--es hops 1`)
    // and where a secret asks the keystore on the main thread (Secrets)
    everyui.render.Hop.audit = (getApplicationInfo.flags & android.content.pm.ApplicationInfo.FLAG_DEBUGGABLE) != 0 ||
      everyui.render.Platform.launchArg("hops") == "1"
    if (everyui.render.Hop.audit) everyui.render.Secrets.audit = true
    Host.freeze = extra("freeze").flatMap(_.toDoubleOption).getOrElse(-1.0)
    Host.path = extra("path").getOrElse("")
    // or where the app's path history is, an activity before this one having gone (Host.resumePaths), unless a new intent
    // says where to be (released)
    Host.resumePaths(savedInstanceState)
    extra("viewport").map(_.split('x')).foreach {
      case Array(w, h) =>
        Host.viewportWidth = w.toDouble
        Host.viewportHeight = h.toDouble
      case _ => ()
    }

    // The process can outlive its activity: Android takes an activity away to make room (a 4K film in another app, on a
    // SHIELD) and makes a new one when the app is returned to, in the same process, with the app still running and its
    // screens built. The new activity takes over the view the app is drawing into. Starting the app a second time into
    // an empty one left nothing but the launch logo on the screen, while the first went on drawing where nobody saw it.
    val adopted = Host.root != null
    if (adopted) adopt() else build()

    // what has been downloaded is kept on disk, as the image servers' own headers allow: a cold start shows the rails'
    // posters from the device rather than fetching every one of them again
    try android.net.http.HttpResponseCache.install(new java.io.File(getCacheDir, "http"), 64L * 1024L * 1024L)
    catch { case t: java.io.IOException => android.util.Log.w("everyui", "no disk cache: " + t.getMessage) }
    // before anything goes out over HTTPS: the Let's Encrypt roots, on Android too old to know them
    everyui.render.LegacyTrust.install()
    val window = getWindow
    window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
    // a television's whole screen, a phone's or a tablet's with its bars (everyui.render.Platform.safeArea)
    Host.wholeWindow = everyui.render.Platform.remoteNavigation()
    if (Host.wholeWindow) immersive(window) else edgeToEdge(window)
    // before Android 11 the keyboard comes in the window's insets only where the window is to be resized for it, which
    // the insets listener then does not do (`keyboard`); left to Android, a television's window was panned instead
    if (android.os.Build.VERSION.SDK_INT < 30) window.setSoftInputMode(
      (window.getAttributes.softInputMode & ~WindowManager.LayoutParams.SOFT_INPUT_MASK_ADJUST) |
        WindowManager.LayoutParams.SOFT_INPUT_ADJUST_RESIZE)
    // the frames it draws, measured again for this window where the app is listening (FrameTimings)
    everyui.render.FrameTimings.attach(this)

    // Back through the dispatcher, where the system sends it nowhere else
    BackCallback.register(this)

    // made anew for a launch of the app already running in this process (a notification tapped, an intent sent, where
    // Android made another activity rather than handing this one's the new intent): told as onNewIntent tells it.
    // Not one made again from its saved state or brought back from the recent apps, whose intent was told already.
    val fresh = everyui.render.LaunchParams.fresh(savedInstanceState != null, getIntent.getFlags)
    if (adopted) {
      if (fresh) arrived(getIntent)
      settled()
    }
    // the process ended and its activity kept: not run until what started it now is known (onNewIntent, released)
    else if (everyui.render.LaunchParams.waits(savedInstanceState != null, adopted)) held = Some(Nil)
    else start(fresh)
  }

  /** The new intents handed over before the app has run (`LaunchParams.waits`), oldest first; None where it waits for
    * none. */
  private var held: Option[List[android.content.Intent]] = None

  /** The app run, where it waited for its new intents: afresh at the last of them that says where to be, as a launch
    * with no saved state starts there (the last run's paths let go, their screens never built), or else from where the
    * last run was, any new intent told to it as to a running app. */
  private def released(): Unit = held.foreach { intents =>
    held = None
    val at = everyui.render.LaunchParams.startsAt(intents.map(i =>
      everyui.render.LaunchParams.places(everyui.render.Platform.launchParams(i), Option(i.getDataString))))
    if (at >= 0) {
      setIntent(intents(at))
      // a notice's button that opened the app: the notice taken away, as in onCreate
      everyui.render.BackgroundAccess.cancelled(this, getIntent)
      Host.startAt(extra("path").getOrElse(""))
    }
    start(at >= 0)
    // (those before the one it started at are behind it)
    intents.drop(at + 1).foreach(arrived)
  }

  /** The app run for the first time in this process; `fresh`, for a launch rather than a return (`LaunchParams.fresh`). */
  private def start(fresh: Boolean): Unit = {
    run()
    if (fresh) {
      // started by a push notification's button that opens the app: Push.acted hears it, the app now listening
      everyui.render.PushAccess.launched(getIntent)
      // or by a notice's button that had to be unlocked first, whose action runs now (NoticeAction.opensToUnlock)
      everyui.render.BackgroundAccess.unlocked(this, getIntent)
    }
    // an update of the app's own on its way (everyui.update.SelfUpdate), where the build has it and there is one
    everyui.render.SelfUpdateAccess.opened()
    settled()
  }

  /** What each activity made does once the app is running. */
  private def settled(): Unit = {
    // debug logging, where the launch asks (`--es debug perf,memory`, `--es idleAudit 1`)
    everyui.debug.Debug.launch()
    everyui.render.MotionLog.start(this)
    // what a run that ended without its pages' own profiles emptied left of them (WebView.fresh)
    everyui.render.WebFresh.started()
    // the APK's baseline profile, to ART where the installer did not hand it over (ProfileInstall)
    ProfileInstall.later(this)
  }

  /** The render root, made. */
  private def build(): Unit = {
    val root = new NodeGroup(this)
    // The render root is a viewport: content past its edges is clipped, as on every other backend. At its own edge
    // (its outline), not each of its children at theirs (clipChildren), so what hangs out of a component placed on
    // the root, a badge past a rail's edge, shows as it does on the web (RenderNode.setBoxClip).
    root.setClipToOutline(true)
    // see-through until the app paints its own ground, so the window's launch background (an app's splash) shows
    // from the moment the process starts rather than a white view over it
    root.setBackgroundColor(Color.TRANSPARENT)
    // no veil of Android's own over the whole app as a hardware key is pressed while the root has the focus: what is
    // focused shows it itself
    if (android.os.Build.VERSION.SDK_INT >= 26) root.setDefaultFocusHighlightEnabled(false)
    def extent(size: Double): Int = if (size > 0.0) size.toInt else ViewGroup.LayoutParams.MATCH_PARENT
    setContentView(root, new ViewGroup.LayoutParams(extent(Host.viewportWidth), extent(Host.viewportHeight)))
    Host.root = root
    followWindow(root)
    // the window is drawn under the bars, so the keyboard resizes nothing (adjustResize included): its height comes
    // as an inset instead, and the app is laid out above it
    root.setOnApplyWindowInsetsListener((view, insets) => {
      Host.keyboardInset(keyboard(insets))
      // and what the bars, a cutout and the rounded corners leave, which the app is laid out inside
      Host.safeFrom(insets)
      view.onApplyWindowInsets(insets)
    })
    // laid out in the density's units, times the size the app is drawn at (everyui.theme.UiScale)
    if (Host.viewportWidth <= 0.0) Host.density = getResources.getDisplayMetrics.density.toDouble
    Host.scaleRoot()
  }

  /** How much of the window the on-screen keyboard covers, in pixels from its bottom, as Android 11's ime inset says.
    * Before 11 the window's own bottom inset holds the keyboard on top of the navigation bar, which the stable inset
    * is alone, so the keyboard is up while the one is past the other. */
  private def keyboard(insets: WindowInsets): Int =
    if (android.os.Build.VERSION.SDK_INT >= 30) ImeInsets.bottom(insets)
    else {
      val bottom = insets.getSystemWindowInsetBottom
      if (bottom > insets.getStableInsetBottom) bottom else 0
    }

  /** The render root a previous activity of this process made, moved into this one, as it is. */
  private def adopt(): Unit = {
    val root = Host.root
    root.getParent match {
      case parent: ViewGroup => parent.removeView(root)
      case _ => ()
    }
    setContentView(root, root.getLayoutParams)
    // this activity's view about it lets its picture past the screen, as the last one's did
    root.openHolder()
    followWindow(root)
  }

  /** The app told as the window changes size: turned, folded, split or dragged larger. Heard from what holds the root,
    * which is as large as the window: the root is laid out at the app's own size, which only this changes, and the bars'
    * insets can be the same after a turn as before it. After that layout, not in it, where what the app asks to be laid
    * out again could be passed over. */
  private def followWindow(root: NodeGroup): Unit = root.getParent match {
    case holder: View => holder.addOnLayoutChangeListener((_, l, t, r, b, oldL, oldT, oldR, oldB) =>
      if (r - l != oldR - oldL || b - t != oldB - oldT) holder.post(() => Host.resized())
    )
    case _ => ()
  }

  /** Whether the app took the Back being held, so its release is the app's too. */
  private var backTaken = false
  /** Whether a Back nothing took is held to ask before the app is left (LeaveBack). */
  private var leaveHeld = false
  /** Whether a Back nothing took is held to go back a path as it is released (`everyui.app.PathHistory.takesBack`). */
  private var pathHeld = false

  /** A touch read over the scale the app is drawn at as it began (Host.touchScale), whatever it changes as it is heard. */
  override def dispatchTouchEvent(e: MotionEvent): Boolean = {
    Host.touchScale = Host.scale
    super.dispatchTouchEvent(e)
  }
  /** A mouse's moves and wheel, read over the scale they began at, as a touch is. */
  override def dispatchGenericMotionEvent(e: MotionEvent): Boolean = {
    Host.touchScale = Host.scale
    super.dispatchGenericMotionEvent(e)
  }

  /** Every key to the shared layer's hook, by the web's name. Back goes there first, then back a path where the app
    * listens to its path (`everyui.app.PathHistory.takesBack`), and is Android's (leaving the app) only when the app
    * has nowhere to go back to (asked first while it is guarded: LeaveBack); a Back the app took
    * keeps its release, or Android would act on that. A mouse's back button (its BUTTON_BACK, which Android sends as KEYCODE_BACK from the mouse) is BrowserBack: Back
    * all the same, but told from a remote's by its source, so a keymap's chord can take it alone; its forward button
    * (KEYCODE_FORWARD) is BrowserForward. */
  override def dispatchKeyEvent(e: KeyEvent): Boolean = {
    val hook = Host.key
    Host.modifiers = everyui.event.Modifiers(e.isCtrlPressed, e.isMetaPressed, e.isAltPressed, e.isShiftPressed)
    // a key is an embed's while its web view has the focus, but a remote's Back is always the app's: a web view does
    // nothing with it, and passed on it would leave the app (and a mouse's back and forward buttons are the app's too)
    Host.embedded = getCurrentFocus match {
      case embed: everyui.render.EmbedView if e.getKeyCode != KeyEvent.KEYCODE_BACK && e.getKeyCode != KeyEvent.KEYCODE_FORWARD =>
        embed.name
      case _ => ""
    }
    if (hook == null || e.getAction == KeyEvent.ACTION_MULTIPLE) super.dispatchKeyEvent(e)
    else if (e.getKeyCode == KeyEvent.KEYCODE_BACK) {
      val back = if (e.isFromSource(InputDevice.SOURCE_MOUSE)) "BrowserBack" else "Back"
      if (e.getAction == KeyEvent.ACTION_DOWN) {
        if (e.getRepeatCount == 0) {
          backTaken = hook(back, true)
          pathHeld = !backTaken && Host.paths.takesBack
          leaveHeld = !backTaken && !pathHeld && LeaveBack.holds()
        }
        backTaken || pathHeld || leaveHeld || super.dispatchKeyEvent(e)
      }
      else {
        hook(back, false)
        val taken = backTaken || pathHeld || leaveHeld
        if (pathHeld) everyui.render.Platform.historyBack()
        if (leaveHeld) LeaveBack.ask(this)
        backTaken = false
        pathHeld = false
        leaveHeld = false
        taken || super.dispatchKeyEvent(e)
      }
    }
    else {
      val down = e.getAction == KeyEvent.ACTION_DOWN
      Host.repeat = down && e.getRepeatCount > 0
      Host.option = Host.optionOf(e)
      val taken = try hook(Host.keyName(e), down) finally {
        Host.repeat = false
        Host.option = everyui.event.OptionKey.none
      }
      taken || super.dispatchKeyEvent(e)
    }
  }

  /** Edge to edge with the system bars hidden, by whichever means this Android has.
    *
    * The inset controller is Android 11's; the cutout mode, Android 9's. Called unguarded on anything older they
    * were a crash before the first frame — the app runs back to Android 6, whose televisions are still in living
    * rooms. There the older flags do the same job: laid out under the bars, bars hidden, and back again after a
    * swipe shows them. A television has no bars to speak of either way; a phone does. */
  private def immersive(window: android.view.Window): Unit =
    if (android.os.Build.VERSION.SDK_INT >= 30) {
      window.setDecorFitsSystemWindows(false)
      val attributes = window.getAttributes
      attributes.layoutInDisplayCutoutMode = WindowManager.LayoutParams.LAYOUT_IN_DISPLAY_CUTOUT_MODE_ALWAYS
      window.setAttributes(attributes)
      val insets = window.getInsetsController
      if (insets != null) {
        insets.hide(WindowInsets.Type.systemBars())
        insets.setSystemBarsBehavior(WindowInsetsController.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE)
      }
    }
    else {
      if (android.os.Build.VERSION.SDK_INT >= 28) {
        val attributes = window.getAttributes
        attributes.layoutInDisplayCutoutMode = WindowManager.LayoutParams.LAYOUT_IN_DISPLAY_CUTOUT_MODE_SHORT_EDGES
        window.setAttributes(attributes)
      }
      window.getDecorView.setSystemUiVisibility(
        android.view.View.SYSTEM_UI_FLAG_LAYOUT_STABLE | android.view.View.SYSTEM_UI_FLAG_LAYOUT_HIDE_NAVIGATION |
          android.view.View.SYSTEM_UI_FLAG_LAYOUT_FULLSCREEN | android.view.View.SYSTEM_UI_FLAG_HIDE_NAVIGATION |
          android.view.View.SYSTEM_UI_FLAG_FULLSCREEN | android.view.View.SYSTEM_UI_FLAG_IMMERSIVE_STICKY)
    }

  /** A phone's or a tablet's window: drawn edge to edge behind its status and navigation bars, which stay, and into
    * a cutout, the app laid out inside the safe area they leave (`Host.safeFrom`), the window's ground painted in the
    * theme's background behind them (`Host.paintEdges`). On Android before 11 the older flags do the same. */
  private def edgeToEdge(window: android.view.Window): Unit = {
    if (android.os.Build.VERSION.SDK_INT >= 28) {
      val attributes = window.getAttributes
      attributes.layoutInDisplayCutoutMode =
        if (android.os.Build.VERSION.SDK_INT >= 30) WindowManager.LayoutParams.LAYOUT_IN_DISPLAY_CUTOUT_MODE_ALWAYS
        else WindowManager.LayoutParams.LAYOUT_IN_DISPLAY_CUTOUT_MODE_SHORT_EDGES
      window.setAttributes(attributes)
    }
    if (android.os.Build.VERSION.SDK_INT >= 30) window.setDecorFitsSystemWindows(false)
    else window.getDecorView.setSystemUiVisibility(android.view.View.SYSTEM_UI_FLAG_LAYOUT_STABLE |
      android.view.View.SYSTEM_UI_FLAG_LAYOUT_HIDE_NAVIGATION | android.view.View.SYSTEM_UI_FLAG_LAYOUT_FULLSCREEN)
    window.setStatusBarColor(Color.TRANSPARENT)
    window.setNavigationBarColor(Color.TRANSPARENT)
    if (android.os.Build.VERSION.SDK_INT >= 29) window.setNavigationBarContrastEnforced(false)
    Host.paintEdges()
  }

  // the system's answer to a permission asked for (Permissions.ask)
  override def onRequestPermissionsResult(code: Int, permissions: Array[String], results: Array[Int]): Unit = {
    super.onRequestPermissionsResult(code, permissions, results)
    released()
    everyui.render.Permissions.answered(code,
      results.nonEmpty && results.forall(_ == android.content.pm.PackageManager.PERMISSION_GRANTED))
  }

  // the app, already running, launched again: by a tap on one of its push notifications (everyui.push.Push) or its
  // notices (Platform.showNotice), or with extras of its own (Platform.onLaunch), which launchArg reads from now on
  override def onNewIntent(sent: android.content.Intent): Unit = {
    super.onNewIntent(sent)
    // (asked for by the app itself, to take a sign-in's tab away, it is told nothing)
    val intent = if (everyui.render.SignInAccess.closed(sent)) null else everyui.render.LaunchSeal.opened(this, sent)
    if (intent != null) held match {
      // run now rather than as it resumes: an app's own onNewIntent finds its app running once this returns
      case Some(before) =>
        held = Some(before :+ intent)
        released()
      case None => arrived(intent)
    }
  }

  /** An intent to the app already running, told to it as a cold launch tells the app what it started with: the intent
    * the activity has from now on (`launchArg` reads its extras and data), each tap's own handler, the path of a plain
    * launch gone to (as a cold launch starts there: `LaunchParams.path`), and `Platform.onLaunch` told of its
    * parameters. Nothing that is done once as the app starts is done again. */
  private def arrived(intent: android.content.Intent): Unit = {
    // the redirect of a sign-in with another site (everyui.auth.SignIn), back from its Custom Tab, which is the
    // sign-in's alone: launchArg does not read it as the launch's data
    val signIn = Option(intent.getData).exists(uri => everyui.render.SignInAccess.returned(uri.toString))
    setIntent(if (signIn) new android.content.Intent(intent).setData(null) else intent)
    everyui.render.PushAccess.tapped(intent)
    everyui.render.Notices.tapped(intent)
    // a home-screen widget's tap, to its path (everyui.widget.WidgetTap.Open)
    everyui.render.WidgetAccess.tapped(intent)
    // an ongoing notice's tap that opens the app at a path (everyui.push.NoticeTap.OpenApp)
    everyui.render.BackgroundAccess.tapped(intent)
    val params = everyui.render.Platform.launchParams(getIntent)
    everyui.render.LaunchParams.path(params).filter(_ => everyui.render.Platform.launchWords("path")).foreach { p =>
      if (everyui.app.screen.ScreenManager.running.nonEmpty) everyui.app.screen.ScreenManager.navigate(p)
      else Host.path = p
    }
    everyui.render.Platform.launched(params)
  }

  // what an activity started for its answer said: the document picker's files (FileAccess.pick), or what an optional
  // module started (ActivityResults.start: Health Connect's permission screen)
  override def onActivityResult(code: Int, result: Int, data: android.content.Intent): Unit = {
    super.onActivityResult(code, result, data)
    // an answer comes after any new intent and before onResume: the app is there to hear it
    released()
    if (!everyui.render.FileAccess.answered(code, result, data)) everyui.render.ActivityResults.answered(code, result, data)
  }

  /** The app's path history, kept for the activity Android makes in this one's place (Host.savePaths). */
  override def onSaveInstanceState(state: Bundle): Unit = {
    // (told before onStop on Android before 9: a history nothing listens to yet would not be saved)
    released()
    super.onSaveInstanceState(state)
    Host.savePaths(state)
  }

  /** Somebody is in front of it again: the app was away and is back, which is a sign of use like any key. Not the
    * first time it is in front, which Android also calls resuming: a launch is not a return, and an app that read
    * everything again on its way back read it all twice on the way in. */
  override def onResume(): Unit = {
    super.onResume()
    released()
    EveryUIActivity.presence.resumed(this)
    // opened by a notification's press perhaps, the last of its group, whose head goes with it
    everyui.render.NoticeGroups.settleSoon(this)
  }

  /** A change it takes itself (`configChanges`): the night mode among them, which the app hears as the system's scheme
    * (`everyui.theme.SystemScheme`). */
  override def onConfigurationChanged(config: android.content.res.Configuration): Unit = {
    super.onConfigurationChanged(config)
    everyui.render.Platform.configurationChanged()
  }

  /** Nobody can see it now — another app has the screen, or the device is going to sleep. Stop rather than pause,
    * which a picture-in-picture or a dialog over the top also brings, and neither means nobody is watching. */
  override def onStop(): Unit = {
    // made only to be stopped, never in front: the app runs all the same
    released()
    EveryUIActivity.presence.stopped(this)
    super.onStop()
  }

  /** Its window's focus, which a dialog of the system's or a window in front of it in a split screen takes: on a phone
    * or a television this is mostly the same as being in front. */
  override def onWindowFocusChanged(hasFocus: Boolean): Unit = {
    super.onWindowFocusChanged(hasFocus)
    everyui.render.Platform.windowFocus(hasFocus)
  }

  /** Android says memory is short: EveryUI's caches let go and the app told (`Platform.onMemoryPressure`), as the
    * application's callbacks say it too (`MemoryTrim`, which tells the same level once). An app's activity that
    * overrides this calls on to it. */
  override def onTrimMemory(level: Int): Unit = {
    super.onTrimMemory(level)
    everyui.render.MemoryTrim.trimmed(level)
  }

  /** Android says the whole device is short of memory: a critical pressure (`onTrimMemory`). */
  override def onLowMemory(): Unit = {
    super.onLowMemory()
    everyui.render.MemoryTrim.low()
  }

  /** The shared layer's singletons (`ui`, the app) live as long as the process, as they live as long as a page or a
    * channel, so leaving the app ends the process and the next launch starts fresh. */
  override def onDestroy(): Unit = {
    if (isFinishing) everyui.render.Platform.closing()
    super.onDestroy()
    if (isFinishing && !ServiceRuntime.active) android.os.Process.killProcess(android.os.Process.myPid())
  }

  /** Which of a launch's words count (`Platform.launchWords`), as it is set here before anything reads one: all of them
    * unless the app overrides this. */
  def launchWords: String => Boolean = everyui.render.Platform.launchWords

  // a word of the launch, where it counts
  private def extra(name: String): Option[String] =
    Some(everyui.render.Platform.launchArg(name)).filter(_.nonEmpty)
}

object EveryUIActivity {
  /** Whether the app has been out of sight since it was last in front, told once each way, across the activities the
    * process makes (ActivityPresence). */
  private val presence = new ActivityPresence(new everyui.app.Presence(() => everyui.render.Platform.away(),
    () => everyui.render.Platform.resumed()))

  /** Whether an activity of the app's is there and has not been out of sight since. */
  private[everyui] def inSight: Boolean = Host.activity != null && presence.inSight

  /** What the network client says it is (`UserAgent`), as the first activity is made: the app by its label and its
    * version's name where it has not named itself, on Android's release and the device's model. */
  private def agent(activity: Activity): Unit = {
    if (!everyui.network.UserAgent.named) {
      val label = String.valueOf(activity.getApplicationInfo.loadLabel(activity.getPackageManager)).trim.replace(' ', '-')
      val version = try Option(activity.getPackageManager.getPackageInfo(activity.getPackageName, 0).versionName).getOrElse("")
        catch { case _: Throwable => "" }
      everyui.network.UserAgent.name(label, version)
    }
    everyui.network.UserAgent.runsOn("Android " + android.os.Build.VERSION.RELEASE + "; " + android.os.Build.MODEL)
  }
}

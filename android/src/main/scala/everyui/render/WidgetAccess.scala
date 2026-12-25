package everyui.render

import android.appwidget.AppWidgetManager
import android.content.{ComponentName, Context, Intent}
import android.content.pm.PackageManager
import android.content.res.Configuration
import android.os.{Build, Bundle, Handler, Looper}
import android.util.SizeF
import android.widget.RemoteViews
import everyui.activity.ServiceRuntime
import everyui.app.screen.ScreenManager
import everyui.async.Task
import everyui.widget.{WidgetApp, WidgetCodec, WidgetColour, WidgetKind, WidgetNode, WidgetPicture, WidgetRequest,
  WidgetSetup, WidgetSize, WidgetTap, WidgetText, Widgets}
import java.util.concurrent.{ConcurrentHashMap, Executors}
import java.util.concurrent.atomic.{AtomicBoolean, AtomicInteger}
import scala.jdk.CollectionConverters.*

/** Home-screen widgets (`everyui.widget.Widgets`) on Android: `WidgetReceiver` hears the launcher, and this draws.
  *
  * A launcher asks with the app closed, so nothing here needs the activity: the app's `WidgetApp` is loaded by the
  * name its manifest gives under the application's meta-data "everyui.widgets", and each receiver's kind is the key
  * under its own meta-data "everyui.widget.kind" (the app's first kind where there is none). What each placed widget
  * was set to (`WidgetSetup`) and the last tree it drew at each size are files of the app's own, by its id, forgotten
  * as it is removed; files rather than the settings, as the configure screen runs in a process of its own. Each request
  * carries the kind's settings as `WidgetSetup.settled` resolves them, so a widget placed with its configure screen
  * passed by, or kept before its kind offered a setting, draws with the defaults.
  *
  * One placed from the app (`pin`) has its choices already: the launcher tells the kind's receiver the new widget's id
  * (`pinned`), often after it was first drawn, and a draw begun before its widget was set is not shown (`draw`).
  *
  * A draw shows what the widget drew last at once, asks the kind's `content` for each size the launcher may show it
  * at (on the thread that draws, as the app would), and draws again as they answer, or with what has answered once
  * `deadline` passes; an answer later than that is drawn when it comes, while the process lasts. */
object WidgetAccess {
  /** An open tap's extra, which the activity's new intent is told by (`tapped`). */
  val openedExtra = "everyui.widget"
  val actionIntent = "everyui.widget.ACTION"
  val actionExtra = "everyui.widget.action"
  val argsExtra = "everyui.widget.args"
  /** A list's template's extra: the receiver that draws the widget, flattened, where its rows' actions go. */
  val receiverExtra = "everyui.widget.receiver"
  /** The launcher has put a widget the app asked for on the home screen (`pin`), and what it is set to. */
  val pinnedIntent = "everyui.widget.PINNED"
  val setupExtra = "everyui.widget.setup"
  private val appMeta = "everyui.widgets"
  private val kindMeta = "everyui.widget.kind"

  /** How long a draw waits for its content, and an action for its kind, before going on: a receiver has seconds. */
  val deadline: Long = 5000L
  // how long the launcher is not asked for a widget while its look is awaited
  private val previewWait: Long = 1500L

  private lazy val main = new Handler(Looper.getMainLooper)
  // the drawing, off the thread that draws the app: a picture may be fetched for it
  private lazy val work = Executors.newSingleThreadExecutor(r => {
    val thread = new Thread(r, "everyui-widgets")
    thread.setDaemon(true)
    thread
  })
  @volatile private var ready = false

  /** The app's widgets made ready in this process, once: the runtime, the network where no activity has made it
    * ready, and the app's `WidgetApp`, whose kinds are registered. */
  def start(context: Context): Unit = synchronized {
    ServiceRuntime.init(context)
    if (!ready) {
      ready = true
      if (Host.activity == null) everyui.network.NetworkBackend.init()
      app(context).foreach(Widgets.start)
    }
  }

  private def app(context: Context): Option[WidgetApp] = try {
    val info = context.getPackageManager.getApplicationInfo(context.getPackageName, PackageManager.GET_META_DATA)
    Option(info.metaData).flatMap(m => Option(m.getString(appMeta))) match {
      case Some(name) =>
        // a Scala object: its class, and the one instance it holds
        val module = Class.forName(name + "$", true, context.getClassLoader).getField("MODULE$")
        Some(module.get(null).asInstanceOf[WidgetApp])
      case None =>
        Platform.log("widgets: the manifest names no WidgetApp (meta-data " + appMeta + ")")
        None
    }
  }
  catch {
    case t: Throwable =>
      Platform.logError("widgets: the app's WidgetApp could not be loaded", t)
      None
  }

  private def manager(context: Context): AppWidgetManager = AppWidgetManager.getInstance(context)

  /** The kind a receiver draws, by its key. */
  def kindKey(context: Context, provider: ComponentName): Option[String] = {
    val named =
      try Option(context.getPackageManager.getReceiverInfo(provider, PackageManager.GET_META_DATA).metaData)
        .flatMap(m => Option(m.getString(kindMeta)))
      catch { case _: PackageManager.NameNotFoundException => None }
    named.orElse(Widgets.kinds.headOption.map(_.key))
  }

  /** The receiver widget `id` is drawn by. */
  def provider(context: Context, id: Int): Option[ComponentName] =
    Option(manager(context).getAppWidgetInfo(id)).map(_.provider)

  def kindOf(context: Context, id: Int): Option[WidgetKind] =
    provider(context, id).flatMap(kindKey(context, _)).flatMap(Widgets.kind)

  private def providers(context: Context): Vector[ComponentName] =
    // the package's own by name before Android 8, which has no call for them
    if (Build.VERSION.SDK_INT >= 26)
      manager(context).getInstalledProvidersForPackage(context.getPackageName, null).asScala.map(_.provider).toVector
    else manager(context).getInstalledProviders.asScala.map(_.provider)
      .filter(_.getPackageName == context.getPackageName).toVector

  // --- what each widget was set to, and what it drew last -------------------------------------------------------

  private def folder(context: Context): java.io.File = {
    val dir = new java.io.File(context.getFilesDir, "everyui-widgets")
    dir.mkdirs()
    dir
  }

  def setup(context: Context, id: Int): Option[WidgetSetup] =
    read(new java.io.File(folder(context), id.toString + ".setup")).flatMap(WidgetCodec.decodeSetup)

  def save(context: Context, id: Int, setup: WidgetSetup): Unit =
    write(new java.io.File(folder(context), id.toString + ".setup"), WidgetCodec.encode(setup))

  private def cacheFile(context: Context, id: Int, look: WidgetLook): java.io.File =
    new java.io.File(folder(context), id.toString + "-" + look.name + ".node")

  private def cached(context: Context, id: Int, look: WidgetLook): Option[WidgetNode] =
    read(cacheFile(context, id, look)).flatMap(WidgetCodec.decode)

  private def keep(context: Context, id: Int, look: WidgetLook, node: WidgetNode): Unit = {
    val before = cached(context, id, look).map(WidgetPicture.addresses).getOrElse(Set.empty[String])
    write(cacheFile(context, id, look), WidgetCodec.encode(node))
    release(context, before -- WidgetPicture.addresses(node))
  }

  /** Widget `id` removed: what it was set to and what it drew go with it, and the pictures no other widget shows. */
  def forget(context: Context, id: Int): Unit = {
    val gone = files(context).filter(f => f.getName.startsWith(id.toString + ".") ||
      f.getName.startsWith(id.toString + "-"))
    val pictures = addresses(gone)
    delete(gone)
    release(context, pictures)
  }

  private def delete(files: Vector[java.io.File]): Unit =
    files.foreach(f => try f.delete() catch { case _: Throwable => () })

  private def files(context: Context): Vector[java.io.File] =
    Option(folder(context).listFiles()).map(_.toVector).getOrElse(Vector.empty)

  // the addresses of the pictures in the trees kept in `files`
  private def addresses(files: Vector[java.io.File]): Set[String] =
    files.filter(_.getName.endsWith(".node")).flatMap(f => read(f)).flatMap(t => WidgetCodec.decode(t))
      .flatMap(WidgetPicture.addresses).toSet

  // the pictures at `gone` no longer kept on the device, but for those a widget still shows
  private def release(context: Context, gone: Set[String]): Unit =
    if (gone.nonEmpty) LauncherPictures.drop(context, gone -- addresses(files(context)))

  private def read(file: java.io.File): Option[String] =
    if (!file.isFile) None
    else try {
      val in = new java.io.FileInputStream(file)
      try {
        // by hand: InputStream.readAllBytes is Android 13's
        val out = new java.io.ByteArrayOutputStream
        val buffer = new Array[Byte](8192)
        var n = in.read(buffer)
        while (n > 0) {
          out.write(buffer, 0, n)
          n = in.read(buffer)
        }
        Some(new String(out.toByteArray, "UTF-8"))
      }
      finally in.close()
    }
    catch { case _: Throwable => None }

  // written whole beside it, then put in its place: a draw never reads one half written
  private def write(file: java.io.File, text: String): Unit = try {
    val next = new java.io.File(file.getParentFile, file.getName + ".next")
    val out = new java.io.FileOutputStream(next)
    try out.write(text.getBytes("UTF-8")) finally out.close()
    if (!next.renameTo(file)) Platform.log("widgets: " + file.getName + " not kept")
  }
  catch { case t: Throwable => Platform.logError("widgets: " + file.getName + " not kept", t) }

  // --- sizes ---------------------------------------------------------------------------------------------------

  // a size the launcher lists (none before Android 12), its look, and its width and height in points
  private type Sized = (Option[SizeF], WidgetLook, (Double, Double))

  /** Each size the launcher may show widget `id` at, with its look and itself in points: the sizes it lists from
    * Android 12, and before it the one its options give for the screen's orientation (its least width and most height
    * upright, and the other way about on its side). */
  private def sizes(context: Context, id: Int, kind: WidgetKind): Vector[Sized] = {
    val options = manager(context).getAppWidgetOptions(id)
    val listed: Vector[SizeF] =
      if (Build.VERSION.SDK_INT < 31) Vector.empty
      else Option(listedSizes(options)).map(_.asScala.toVector).getOrElse(Vector.empty)
    if (listed.nonEmpty)
      listed.take(16).map(s => (Some(s), looking(kind, s.getWidth.toDouble, s.getHeight.toDouble),
        (s.getWidth.toDouble, s.getHeight.toDouble)))
    else {
      val upright = context.getResources.getConfiguration.orientation != Configuration.ORIENTATION_LANDSCAPE
      val width = options.getInt(if (upright) AppWidgetManager.OPTION_APPWIDGET_MIN_WIDTH
        else AppWidgetManager.OPTION_APPWIDGET_MAX_WIDTH)
      val height = options.getInt(if (upright) AppWidgetManager.OPTION_APPWIDGET_MAX_HEIGHT
        else AppWidgetManager.OPTION_APPWIDGET_MIN_HEIGHT)
      Vector((None, looking(kind, width.toDouble, height.toDouble), (width.toDouble, height.toDouble)))
    }
  }

  private def looking(kind: WidgetKind, width: Double, height: Double): WidgetLook =
    WidgetLook.of(WidgetSize.within(WidgetSize.of(width, height), kind.sizes), width, height)

  /** The least room the widget may be shown in with the look `look`, inside the ground's margin
    * (`WidgetRequest.marginOf`): what its content fits. */
  private def room(shown: Vector[Sized], look: WidgetLook): (Double, Double) = {
    val of = shown.filter(_._2 == look).map(_._3)
    def inside(d: Double): Double = if (d <= 0.0) 0.0 else math.max(0.0, d - 2.0 * WidgetRequest.marginOf(look.size))
    if (of.isEmpty) (0.0, 0.0) else (inside(of.map(_._1).min), inside(of.map(_._2).min))
  }

  /** What widget `id` of `kind` asks for with the look `look`, set to `set`, where it may be `shown`. */
  private def request(context: Context, id: Int, kind: WidgetKind, look: WidgetLook, set: WidgetSetup,
                      shown: Vector[Sized]): WidgetRequest = {
    val (w, h) = room(shown, look)
    WidgetRequest(id, kind.key, look.size, WidgetSetup.held(kind, set).choices, set.countsOnly, dark(context), w, h,
      WidgetSetup.settled(kind, set.settings), context.getResources.getConfiguration.fontScale.toDouble,
      WidgetSetup.chosen(kind, set.settings))
  }

  @annotation.nowarn("cat=deprecation")
  private def listedSizes(options: android.os.Bundle): java.util.ArrayList[SizeF] =
    if (Build.VERSION.SDK_INT >= 33)
      options.getParcelableArrayList(AppWidgetManager.OPTION_APPWIDGET_SIZES, classOf[SizeF])
    else options.getParcelableArrayList[SizeF](AppWidgetManager.OPTION_APPWIDGET_SIZES)

  private def dark(context: Context): Boolean =
    (context.getResources.getConfiguration.uiMode & Configuration.UI_MODE_NIGHT_MASK) == Configuration.UI_MODE_NIGHT_YES

  // --- from the app --------------------------------------------------------------------------------------------

  def refresh(kind: String): Unit = {
    val context = ServiceRuntime.context
    start(context)
    providers(context).filter(p => kindKey(context, p).contains(kind)).foreach(p => ask(context, p, None))
  }

  def refreshAll(): Unit = {
    val context = ServiceRuntime.context
    start(context)
    providers(context).foreach(p => ask(context, p, None))
  }

  /** Widget `id` drawn again, from wherever: the configure screen's own process, once it is set. */
  def redraw(context: Context, id: Int): Unit = provider(context, id).foreach(p => ask(context, p, Some(id)))

  // the receiver asked to draw, as the launcher asks it: in the app's process, whichever process asks
  private def ask(context: Context, provider: ComponentName, only: Option[Int]): Unit = {
    val ids = only.map(Array(_)).getOrElse(manager(context).getAppWidgetIds(provider))
    if (ids.nonEmpty) context.sendBroadcast(new Intent(AppWidgetManager.ACTION_APPWIDGET_UPDATE).setComponent(provider)
      .putExtra(AppWidgetManager.EXTRA_APPWIDGET_IDS, ids))
  }

  def placed(kind: String): Vector[WidgetRequest] = {
    val context = ServiceRuntime.context
    start(context)
    Widgets.kind(kind).toVector.flatMap { k =>
      providers(context).filter(p => kindKey(context, p).contains(kind))
        .flatMap(p => manager(context).getAppWidgetIds(p).toVector).map { id =>
          val set = setup(context, id).getOrElse(WidgetSetup(kind, Set.empty, countsOnly = false))
          val shown = sizes(context, id, k)
          val look = shown.headOption.map(_._2).getOrElse(WidgetLook(WidgetSize.Compact))
          request(context, id, k, look, set, shown)
        }
    }
  }

  def configure(id: Int): Unit = {
    val context: Context = Option[Context](Host.activity).getOrElse(ServiceRuntime.context)
    val intent = new Intent(context, classOf[everyui.activity.WidgetConfigureActivity])
      .putExtra(AppWidgetManager.EXTRA_APPWIDGET_ID, id)
    if (Host.activity == null) intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
    context.startActivity(intent)
  }

  // --- placed from the app ---------------------------------------------------------------------------------------

  def canPin: Boolean =
    if (Build.VERSION.SDK_INT < 26) false
    else try {
      // none on a device with no widgets, a television
      val widgets = manager(ServiceRuntime.context)
      widgets != null && widgets.isRequestPinAppWidgetSupported && providers(ServiceRuntime.context).nonEmpty
    }
    catch {
      case t: Throwable =>
        Platform.logError("widgets: whether one can be placed", t)
        false
    }

  /** The launcher asked to put a widget of `kind`, set to `setup`, on the home screen, shown there as it would be at
    * `size`; whether it was asked. */
  def pin(kind: String, setup: WidgetSetup, size: WidgetSize): Task[Boolean] = Task.async[Boolean] { told =>
    if (!canPin) told(false)
    else {
      val context = ServiceRuntime.context
      start(context)
      (Widgets.kind(kind), providers(context).find(p => kindKey(context, p).contains(kind))) match {
        case (Some(k), Some(receiver)) =>
          val set = WidgetSetup.held(k, setup.copy(kind = kind))
          preview(context, receiver, k, set, WidgetSize.within(size, k.sizes))(views =>
            told(requestPin(context, receiver, set, views)))
        case _ =>
          Platform.log("widgets: no kind " + kind + " to place")
          told(false)
      }
    }
  }

  /** `f` on the main thread with the look of a widget of `kind` not placed yet, or None where its content is slow to
    * come. */
  private def preview(context: Context, receiver: ComponentName, kind: WidgetKind, set: WidgetSetup, size: WidgetSize)
                     (f: Option[RemoteViews] => Unit): Unit = {
    val once = new AtomicBoolean(false)
    val told = (views: Option[RemoteViews]) => main.post(() => if (once.compareAndSet(false, true)) f(views))
    main.postDelayed(() => told(None), previewWait)
    // about what a phone's launcher gives each
    val shown: (Double, Double) = size match {
      case WidgetSize.Cell => (73.0, 85.0)
      case WidgetSize.Compact => (150.0, 150.0)
      case WidgetSize.Medium => (276.0, 130.0)
      case WidgetSize.Large => (276.0, 276.0)
    }
    val look = WidgetLook(size)
    onMain(kind.content(request(context, 0, kind, look, set, Vector((None, look, shown))))) { node =>
      work.execute(() => told(
        try Some(new WidgetViews(context, 0, dark(context), receiver, pressing = Some((_: WidgetTap) => null))
          .root(node, kind.name, kind.groundOpacity, size == WidgetSize.Cell))
        catch {
          case t: Throwable =>
            Platform.logError("widgets: a widget to place not drawn", t)
            None
        }))
    }
  }

  private def requestPin(context: Context, receiver: ComponentName, set: WidgetSetup,
                         views: Option[RemoteViews]): Boolean =
    if (Build.VERSION.SDK_INT < 26) false
    else {
      val extras = new Bundle
      if (views.nonEmpty) extras.putParcelable(AppWidgetManager.EXTRA_APPWIDGET_PREVIEW, views.get)
      try manager(context).requestPinAppWidget(receiver, extras, WidgetViews.pinning(context, receiver,
        WidgetCodec.encode(set)))
      catch {
        // a look too large to hand over, say
        case t: Throwable if views.nonEmpty =>
          Platform.logError("widgets: placed with no preview", t)
          requestPin(context, receiver, set, None)
        // the app not in front
        case t: Throwable =>
          Platform.logError("widgets: the launcher not asked", t)
          false
      }
    }

  /** The launcher has put a widget the app asked for on the home screen: it is set as it was asked for, and drawn again,
    * `finish` as that draw finishes. Only `receiver`'s own widgets, whatever the launcher filled in. */
  def pinned(context: Context, receiver: ComponentName, intent: Intent, finish: () => Unit): Unit = {
    val id = intent.getIntExtra(AppWidgetManager.EXTRA_APPWIDGET_ID, AppWidgetManager.INVALID_APPWIDGET_ID)
    val set = Option(intent.getStringExtra(setupExtra)).flatMap(WidgetCodec.decodeSetup)
    if (set.nonEmpty && provider(context, id).contains(receiver)) {
      save(context, id, set.get)
      // what it drew before it was set, from the kind's defaults; its pictures stay, as it may show them again
      delete(files(context).filter(_.getName.startsWith(id.toString + "-")))
      update(context, receiver, Array(id), finish)
    }
    else {
      Platform.log("widget " + id.toString + ": placed, but not one to set")
      finish()
    }
  }

  /** The activity's new intent: a widget's open tap while the app runs, to its path (a launch has it as
    * `Host.path`). Where the app's screens are not running yet, the path is the app's, where they start: an app
    * that reads its session first, say, tapped meanwhile, and the tap went nowhere. */
  def tapped(intent: Intent): Unit =
    if (intent != null && intent.getBooleanExtra(openedExtra, false))
      Option(intent.getStringExtra("path")).filter(_.nonEmpty).foreach { p =>
        if (ScreenManager.running.nonEmpty) ScreenManager.navigate(p)
        else {
          Host.path = p
          Platform.log("widget: opened at " + p + " before the app's screens run: they start there")
        }
      }

  // --- drawing ---------------------------------------------------------------------------------------------------

  /** Widgets `ids` of `provider` drawn, and `finish` once each has its content or the deadline has passed. */
  def update(context: Context, provider: ComponentName, ids: Array[Int], finish: () => Unit): Unit = {
    val once = new AtomicBoolean(false)
    val finished = () => if (once.compareAndSet(false, true)) finish()
    val left = new AtomicInteger(ids.length)
    val settled = () => if (left.decrementAndGet() <= 0) finished()
    // whatever happens to the drawing, the receiver lets go in time
    main.postDelayed(() => finished(), deadline * 2)
    if (ids.isEmpty) finished()
    ids.foreach { id =>
      try draw(context, provider, id, settled)
      catch {
        case t: Throwable =>
          Platform.logError("widget " + id.toString + " not drawn", t)
          settled()
      }
    }
  }

  private def draw(context: Context, provider: ComponentName, id: Int, settled: () => Unit): Unit =
    kindKey(context, provider).flatMap(Widgets.kind) match {
      case None =>
        Platform.log("widget " + id.toString + ": no kind registered to draw it")
        settled()
      case Some(kind) =>
        // what it is set to as the draw begins: one set again since (placed from the app, its configure screen done) has a
        // draw of its own coming, and this one's answers are neither shown nor kept over it
        val began = setup(context, id)
        def fresh(draw: () => Unit): Unit = if (setup(context, id) == began) draw()
        withSetup(context, id, kind) { set =>
          val shown = sizes(context, id, kind)
          val looks = shown.map(_._2).distinct
          val night = dark(context)
          val before = looks.map(c => c -> cached(context, id, c).getOrElse(waiting(kind))).toMap
          work.execute(() => fresh(() => show(context, provider, id, kind, shown, before, night)))
          val answers = new ConcurrentHashMap[WidgetLook, WidgetNode]
          val done = new AtomicBoolean(false)
          val drawn = () => before ++ answers.asScala
          val redraw = () => fresh(() => show(context, provider, id, kind, shown, drawn(), night))
          val enough = () => if (done.compareAndSet(false, true)) work.execute(() => try redraw() finally settled())
          main.postDelayed(() => enough(), deadline)
          looks.foreach { look =>
            onMain(kind.content(request(context, id, kind, look, set, shown))) { node =>
              answers.put(look, node)
              work.execute(() => fresh(() => keep(context, id, look, node)))
              // one come after the deadline drawn as it comes
              if (done.get) work.execute(() => redraw())
              else if (answers.size == looks.size) enough()
            }
          }
        }
    }

  /** What a widget shows before its content has ever answered: its kind's name. */
  private def waiting(kind: WidgetKind): WidgetNode =
    WidgetNode.Column(Vector(WidgetNode.Text(kind.name, WidgetText.Caption, WidgetColour.Muted)))

  /** `f` with what widget `id` was set to, or, where nothing was chosen, the kind's defaults among its choices as
    * they are now (`WidgetSetup.resolved`), as its configure screen opens on them. They are not kept: a widget placed
    * while the app had no choices to offer (signed out) kept none, and its configure screen opened with nothing ticked
    * though it drew everything. Its settings are left as they were kept, which each request resolves (`request`), so that
    * one never chosen is told from its default. Nothing chosen where its choices are slow to come. */
  private def withSetup(context: Context, id: Int, kind: WidgetKind)(f: WidgetSetup => Unit): Unit = {
    val saved = setup(context, id).filter(_.kind == kind.key)
    saved match {
      case Some(set) if set.choices.nonEmpty => f(set)
      case _ =>
        val once = new AtomicBoolean(false)
        main.postDelayed(() => if (once.compareAndSet(false, true))
          f(saved.getOrElse(WidgetSetup(kind.key, Set.empty, countsOnly = false))), deadline / 2)
        onMain(kind.choices()) { offered =>
          if (once.compareAndSet(false, true)) f(WidgetSetup.resolved(kind, offered, saved)
            .copy(settings = saved.map(_.settings).getOrElse(Map.empty)))
        }
    }
  }

  /** `task` started on the thread that draws, as the app's own tasks are, and `f` with its answer. */
  private def onMain[T](task: => Task[T])(f: T => Unit): Unit = main.post(() =>
    try task.map(answer => try f(answer) catch { case t: Throwable => Platform.logError("widget: answer", t) }).start()
    catch { case t: Throwable => Platform.logError("widget: a kind failed", t) })

  // the trees as the widget's views: one for each size the launcher lists, from Android 12, or the one
  private def show(context: Context, provider: ComponentName, id: Int, kind: WidgetKind,
                   shown: Vector[Sized], nodes: Map[WidgetLook, WidgetNode],
                   night: Boolean): Unit = try {
    val drawing = new WidgetViews(context, id, night, provider)
    val tree = (look: WidgetLook) => drawing.root(nodes.getOrElse(look, waiting(kind)), kind.name,
      kind.groundOpacity, look.size == WidgetSize.Cell)
    val sized = shown.collect { case (Some(s), c, _) => s -> c }
    val views =
      if (sized.isEmpty || Build.VERSION.SDK_INT < 31) tree(shown.head._2)
      else {
        // each size a RemoteViews of its own: the map records its size on it
        val bySize = new java.util.LinkedHashMap[SizeF, RemoteViews]
        sized.foreach((s, c) => bySize.put(s, tree(c)))
        new RemoteViews(bySize)
      }
    manager(context).updateAppWidget(id, views)
  }
  catch { case t: Throwable => Platform.logError("widget " + id.toString + " not drawn", t) }

  /** A tap on a list's row, heard by EveryUI's tap activity (`everyui.activity.WidgetTapActivity`) from the list's
    * template with the row's part's tap filled in (`WidgetTap.of`): an open tap opens the app at its path, as a tap
    * outside a list does (the activity in the foreground, as the launcher started it, may), and an action is sent to
    * the widget's receiver, which runs it and draws the widget again (`act`) with the app left where it was. */
  def relay(context: Context, intent: Intent): Unit = {
    val extras = words(intent)
    val id = intent.getIntExtra(AppWidgetManager.EXTRA_APPWIDGET_ID, AppWidgetManager.INVALID_APPWIDGET_ID)
    val receiver = extras.get(receiverExtra).flatMap(r => Option(ComponentName.unflattenFromString(r)))
      .orElse(provider(context, id))
    WidgetTap.of(extras) match {
      case Some(WidgetTap.Open(path)) => context.startActivity(WidgetViews.launching(context, path))
      case Some(WidgetTap.Action(name, args)) => receiver match {
        case Some(r) => context.sendBroadcast(WidgetViews.action(r, id, name, args))
        case None => Platform.log("widget " + id.toString + ": no receiver for its row's action " + name)
      }
      case None => Platform.log("widget " + id.toString + ": a row's tap with nothing to do")
    }
  }

  // an intent's extras that are words: the template's and the row's tap's, among the widget's id
  @annotation.nowarn("cat=deprecation")
  private def words(intent: Intent): Map[String, String] = Option(intent.getExtras).map(b =>
    b.keySet.asScala.toList.flatMap(k => Option(b.get(k)).collect { case s: String => k -> s }).toMap)
    .getOrElse(Map.empty[String, String])

  /** The action a widget's tap sent (`WidgetTap.Action`) run by its kind, then the widget drawn again; `finish` as
    * that draw finishes. */
  def act(context: Context, intent: Intent, finish: () => Unit): Unit = {
    val id = intent.getIntExtra(AppWidgetManager.EXTRA_APPWIDGET_ID, AppWidgetManager.INVALID_APPWIDGET_ID)
    val name = Option(intent.getStringExtra(actionExtra)).getOrElse("")
    val args = Option(intent.getBundleExtra(argsExtra)).map(b =>
      b.keySet.asScala.toList.flatMap(k => Option(b.getString(k)).map(k -> _)).toMap)
      .getOrElse(Map.empty[String, String])
    (provider(context, id), kindOf(context, id)) match {
      case (Some(p), Some(kind)) => withSetup(context, id, kind) { set =>
        val shown = sizes(context, id, kind)
        val look = shown.headOption.map(_._2).getOrElse(WidgetLook(WidgetSize.Compact))
        val once = new AtomicBoolean(false)
        val next = () => if (once.compareAndSet(false, true)) update(context, p, Array(id), finish)
        main.postDelayed(() => next(), deadline)
        onMain(kind.action(request(context, id, kind, look, set, shown), name, args))(_ => next())
      }
      case _ =>
        Platform.log("widget " + id.toString + ": no kind for its action " + name)
        finish()
    }
  }
}

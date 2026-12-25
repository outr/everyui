package everyui.render

import android.content.Context
import android.content.pm.{ShortcutInfo, ShortcutManager}
import android.graphics.Bitmap
import android.graphics.drawable.Icon
import android.os.{Build, Handler, Looper, PersistableBundle}
import everyui.activity.ServiceRuntime
import everyui.async.Task
import everyui.launcher.{LauncherShortcut, ShortcutBudget, ShortcutOutcome, ShortcutsShown}
import everyui.widget.{WidgetPicture, Widgets}
import java.util.concurrent.Executors
import java.util.concurrent.atomic.AtomicInteger
import scala.jdk.CollectionConverters.*

/** The app's own shortcuts on the launcher (`everyui.launcher.LauncherShortcuts`), Android 7.1 and later, beside the
  * conversations' (`ConversationNotices`) in the one list Android keeps (`ShortcutBudget`): changed by adding and
  * taking away, never with setDynamicShortcuts, which would empty it of theirs.
  *
  * Changes are made in turn on a thread of their own, as their pictures are fetched for them. A sign-out (`clear`) does
  * not wait for those: it empties the list where it is called, and what was asked for before it finds the list cleared
  * since (`cleared`) and changes nothing. */
private[render] object AppShortcuts {
  // a shortcut's extra: the address its picture is fetched from
  private val address = "everyui.picture"
  private lazy val main = new Handler(Looper.getMainLooper)
  private lazy val work = Executors.newSingleThreadExecutor(r => {
    val thread = new Thread(r, "everyui-shortcuts")
    thread.setDaemon(true)
    thread
  })
  // how many times the list has been cleared
  private val cleared = new AtomicInteger
  private val lock = new Object

  /** `f` with the list changed by nothing else meanwhile, here or for a conversation. */
  def held[T](f: => T): T = lock.synchronized(f)

  // null where the device has none
  private def manager(context: Context): Option[ShortcutManager] =
    Option(context.getSystemService(classOf[ShortcutManager]))

  /** The shortcuts set at run time, each with its rank: the app's own, the conversations' and any others. */
  def dynamic(shortcuts: ShortcutManager): Vector[(String, Int)] =
    shortcuts.getDynamicShortcuts.asScala.toVector.map(s => (s.getId, s.getRank))

  /** The places the app's own and the conversations' have between them. */
  def free(shortcuts: ShortcutManager, have: Vector[(String, Int)]): Int =
    ShortcutBudget.free(shortcuts.getMaxShortcutCountPerActivity, shortcuts.getManifestShortcuts.size, have)

  // the conversations' shortcuts are Android 11's (ConversationNotices)
  private def most(shortcuts: ShortcutManager): Int =
    ShortcutBudget.app(free(shortcuts, dynamic(shortcuts)), Build.VERSION.SDK_INT >= 30)

  def supported: Boolean = Build.VERSION.SDK_INT >= 25 && manager(ServiceRuntime.context).nonEmpty

  def limit: Int = if (Build.VERSION.SDK_INT >= 25) read(0)(most) else 0

  def canPin: Boolean = if (Build.VERSION.SDK_INT >= 26) read(false)(_.isRequestPinShortcutSupported) else false

  def pinned: Vector[String] = if (Build.VERSION.SDK_INT >= 25) read(Vector.empty[String])(s =>
    pins(s).flatMap(ShortcutBudget.own)) else Vector.empty

  // Android's ids of the app's own pinned
  private def pins(shortcuts: ShortcutManager): Vector[String] =
    shortcuts.getPinnedShortcuts.asScala.toVector.map(_.getId).filter(id => ShortcutBudget.own(id).nonEmpty)

  // (a manager answers nothing before the device is first unlocked: it throws)
  private def read[T](none: T)(f: ShortcutManager => T): T =
    try manager(ServiceRuntime.context).fold(none)(f)
    catch { case t: Throwable =>
      Platform.logError("shortcuts: not read", t)
      none
    }

  def set(asked: Vector[LauncherShortcut]): Task[ShortcutsShown] =
    if (Build.VERSION.SDK_INT < 25)
      Task.pure(ShortcutsShown(Vector.empty, asked.map(_.id), ShortcutOutcome.Unsupported))
    else changed[(Vector[String], ShortcutOutcome)]((Vector.empty, ShortcutOutcome.Unsupported),
      (listedNow, ShortcutOutcome.Cleared), (listedNow, ShortcutOutcome.Failed)) { (context, shortcuts) =>
      // the pictures of those that will be shown alone
      val wanted = ShortcutBudget.usable(asked).take(most(shortcuts))
      val icons = pictures(context, shortcuts, wanted)
      () => {
        val outcome = put(context, shortcuts, wanted, icons)
        (listed(shortcuts), outcome)
      }
    }.map((ids, outcome) => ShortcutsShown(ids, asked.map(_.id).filterNot(ids.contains).distinct, outcome))

  // the ids of the app's own in the list, in order
  private def listed(shortcuts: ShortcutManager): Vector[String] =
    dynamic(shortcuts).sortBy(_._2).flatMap((id, _) => ShortcutBudget.own(id))
  private def listedNow: Vector[String] = read(Vector.empty[String])(s => listed(s))

  private def put(context: Context, shortcuts: ShortcutManager, wanted: Vector[LauncherShortcut],
                  icons: Map[String, Icon]): ShortcutOutcome =
    // before anything is taken away, as what replaces it would be refused (taking away alone never is)
    if (wanted.nonEmpty && shortcuts.isRateLimitingActive) ShortcutOutcome.Limited
    else {
      val have = dynamic(shortcuts)
      val plan = ShortcutBudget.plan(wanted.map(s => ShortcutBudget.named(s.id)), have, free(shortcuts, have),
        Build.VERSION.SDK_INT >= 30)
      val away = plan.gone ++ plan.evicted
      if (away.nonEmpty) shortcuts.removeDynamicShortcuts(away.asJava)
      val infos = wanted.take(plan.shown.length).zipWithIndex
        .map((s, i) => described(context, s, icons).setRank(i).build())
      if (infos.nonEmpty && !shortcuts.addDynamicShortcuts(infos.asJava)) ShortcutOutcome.Limited
      else {
        val behind = ShortcutBudget.behind(dynamic(shortcuts))
        // (only their ranks: what an update leaves out stays as it is)
        if (behind.nonEmpty && !shortcuts.updateShortcuts(behind.map((id, rank) =>
          new ShortcutInfo.Builder(context, id).setRank(rank).build()).asJava))
          Platform.log("shortcuts: the conversations' left among the app's")
        ShortcutOutcome.Done
      }
    }

  def update(shortcut: LauncherShortcut): Task[ShortcutOutcome] =
    if (Build.VERSION.SDK_INT < 25) Task.pure(ShortcutOutcome.Unsupported)
    else changed[ShortcutOutcome](ShortcutOutcome.Unsupported, ShortcutOutcome.Cleared,
      ShortcutOutcome.Failed) { (context, shortcuts) =>
      if (ShortcutBudget.usable(Vector(shortcut)).isEmpty || !there(shortcuts, shortcut.id)) {
        () => ShortcutOutcome.NotThere
      }
      else {
        val icons = pictures(context, shortcuts, Vector(shortcut))
        () => {
          val changed = shortcuts.updateShortcuts(Vector(described(context, shortcut, icons).build()).asJava)
          if (changed) ShortcutOutcome.Done else ShortcutOutcome.Limited
        }
      }
    }

  // whether `id` is in the list or pinned
  private def there(shortcuts: ShortcutManager, id: String): Boolean = {
    val named = ShortcutBudget.named(id)
    dynamic(shortcuts).exists(_._1 == named) || pins(shortcuts).contains(named)
  }

  def disable(ids: Vector[String], words: String): Unit = if (Build.VERSION.SDK_INT >= 25) {
    val named = ids.filter(_.nonEmpty).map(ShortcutBudget.named)
    if (named.nonEmpty) changed[Unit]((), (), ())((_, shortcuts) => () => grey(shortcuts, named, words)).start()
  }

  private def grey(shortcuts: ShortcutManager, named: Vector[String], words: String): Unit =
    if (words.isEmpty) shortcuts.disableShortcuts(named.asJava) else shortcuts.disableShortcuts(named.asJava, words)

  def enable(ids: Vector[String]): Unit = if (Build.VERSION.SDK_INT >= 25) {
    val named = ids.filter(_.nonEmpty).map(ShortcutBudget.named)
    if (named.nonEmpty) changed[Unit]((), (), ())((_, shortcuts) => () => shortcuts.enableShortcuts(named.asJava)).start()
  }

  def pin(shortcut: LauncherShortcut): Task[Boolean] =
    if (Build.VERSION.SDK_INT < 26 || ShortcutBudget.usable(Vector(shortcut)).isEmpty) Task.pure(false)
    else changed[Boolean](false, false, false) { (context, shortcuts) =>
      if (!shortcuts.isRequestPinShortcutSupported) {
        () => false
      }
      else {
        val icons = pictures(context, shortcuts, Vector(shortcut))
        () => {
          val info = described(context, shortcut, icons).build()
          // one there already is pinned as it is there, and only where it is enabled
          if (there(shortcuts, shortcut.id)) {
            shortcuts.enableShortcuts(Vector(info.getId).asJava)
            shortcuts.updateShortcuts(Vector(info).asJava)
          }
          shortcuts.requestPinShortcut(info, null)
        }
      }
    }

  /** The list emptied of the app's own, and those pinned made the app's own in name and icon, and disabled, as a
    * conversation's are (`ConversationNotices.unlisted`). */
  def clear(words: String): Unit = if (Build.VERSION.SDK_INT >= 25) {
    cleared.incrementAndGet()
    val context = ServiceRuntime.context
    held(try manager(context).foreach { shortcuts =>
      val infos = (shortcuts.getDynamicShortcuts.asScala ++ shortcuts.getPinnedShortcuts.asScala).toVector
        .filter(s => ShortcutBudget.own(s.getId).nonEmpty)
      if (infos.nonEmpty) shortcuts.removeDynamicShortcuts(infos.map(_.getId).distinct.asJava)
      // and the pictures of theirs kept on the device
      LauncherPictures.forget()
      LauncherPictures.drop(context,
        infos.flatMap(s => Option(s.getExtras)).flatMap(e => Option(e.getString(address))).toSet)
      val pinned = pins(shortcuts)
      if (pinned.nonEmpty) {
        val name = context.getPackageManager.getApplicationLabel(context.getApplicationInfo).toString
        try {
          val renamed = shortcuts.updateShortcuts(pinned.map(id => new ShortcutInfo.Builder(context, id)
            .setShortLabel(name).setLongLabel(name).setIntent(WidgetViews.launching(context, "")).setIcon(plain(context))
            .setExtras(new PersistableBundle).build()).asJava)
          // (Android lets an app change them only so often while it is not in front)
          if (!renamed) Platform.log("shortcuts: the pinned disabled, their names left as they were")
        }
        catch { case t: Throwable => Platform.logError("shortcuts: the pinned not made the app's own", t) }
        grey(shortcuts, pinned, words)
      }
    }
    catch { case t: Throwable => Platform.logError("shortcuts: not cleared", t) })
  }

  /** A change made in its turn: `prepare` with the list free to change, as pictures may take seconds, then what it
    * answers with the list held, unless it was cleared since the change was asked for (`gone`); `none` where the device
    * has no shortcuts and `failed` where the change threw. The answer comes on the thread that draws. */
  private def changed[T](none: => T, gone: => T, failed: => T)
                        (prepare: (Context, ShortcutManager) => () => T): Task[T] = Task.async[T] { done =>
    val since = cleared.get
    work.execute { () =>
      val answer =
        try {
          val context = ServiceRuntime.context
          manager(context).fold(none) { shortcuts =>
            if (cleared.get != since) gone
            else {
              val change = prepare(context, shortcuts)
              held(if (cleared.get == since) change() else gone)
            }
          }
        }
        catch { case t: Throwable =>
          Platform.logError("shortcuts: not changed", t)
          failed
        }
      main.post(() => done(answer))
    }
  }

  /** `shortcut` as Android has it, a press opening the app at its path as a widget's tap does
    * (`WidgetAccess.tapped`). */
  private def described(context: Context, shortcut: LauncherShortcut, icons: Map[String, Icon]): ShortcutInfo.Builder =
    new ShortcutInfo.Builder(context, ShortcutBudget.named(shortcut.id))
      .setShortLabel(shortcut.label)
      .setLongLabel(shortcut.longLabel.filter(_.trim.nonEmpty).getOrElse(shortcut.label))
      .setIcon(icons.getOrElse(shortcut.id, plain(context)))
      .setIntent(WidgetViews.launching(context, shortcut.path))
      .setExtras(fetched(shortcut.picture))

  // where its picture was fetched from, for a sign-out to find what is kept of it (`clear`)
  private def fetched(picture: WidgetPicture): PersistableBundle = {
    val extras = new PersistableBundle
    WidgetPicture.core(picture) match {
      case WidgetPicture.Url(url) if !url.startsWith("data:") => extras.putString(address, url)
      case _ => ()
    }
    extras
  }

  // the app's icon
  private def plain(context: Context): Icon = Icon.createWithResource(context, context.getApplicationInfo.icon)

  /** Each shortcut's picture as its icon, by its id, all fetched at once; none for one that could not be had. The size
    * is what an adaptive icon shows of the most Android keeps. */
  private def pictures(context: Context, shortcuts: ShortcutManager,
                       wanted: Vector[LauncherShortcut]): Map[String, Icon] = {
    val side = math.max(1, shortcuts.getIconMaxWidth)
    val fetching = wanted.map(s =>
      s.id -> LauncherPictures.bitmap(context, grounded(s.picture), side).attempt.start.sync())
    fetching.flatMap((id, fiber) => fiber.sync().toOption.flatten.map(b => id -> icon(b))).toMap
  }

  // an icon, white on nothing by itself, on a circle of the accent
  private def grounded(picture: WidgetPicture): WidgetPicture = WidgetPicture.core(picture) match {
    case WidgetPicture.Icon(icon) => WidgetPicture.Disc(icon, Widgets.light.accent)
    case _ => picture
  }

  private def icon(picture: Bitmap): Icon =
    if (Build.VERSION.SDK_INT >= 26) Icon.createWithAdaptiveBitmap(ConversationNotices.padded(picture))
    else Icon.createWithBitmap(picture)
}

package everyui.widget

import everyui.async.Task
import everyui.render.WidgetAccess
import everyui.theme.Palette

/** Home-screen widgets: the kinds the app offers, and redrawing those placed. Android draws them from the tree each
  * kind's `content` answers (RemoteViews); the other platforms have none yet, where `placed` is empty, `canPin`
  * is false and the rest does nothing.
  *
  * The app names a `WidgetApp` for the platform to load where the app is not running, and registers the same kinds
  * as it starts, so `refresh` from the app redraws them with what it has just learned:
  *
  * {{{
  *   MailWidgets.kinds.foreach(Widgets.register)
  *   mail.unread.attach(_ => Widgets.refresh("mail"))
  *   signedOut.attach(_ => Widgets.refreshAll())
  * }}} */
object Widgets {
  /** The colours a widget's `WidgetColour`s are drawn in, in the device's light mode and its dark one. */
  @volatile var light: Palette = Palette.light
  @volatile var dark: Palette = Palette.dark

  @volatile private var registered: Vector[WidgetKind] = Vector.empty
  @volatile private var started: Option[WidgetApp] = None

  /** Offer `kind`, in place of one registered with its key. */
  def register(kind: WidgetKind): Unit = synchronized {
    registered = registered.filterNot(_.key == kind.key) :+ kind
  }

  def kinds: Vector[WidgetKind] = registered

  def kind(key: String): Option[WidgetKind] = registered.find(_.key == key)

  /** Every placed widget of the kind drawn again (the app open, its data changed). */
  def refresh(kind: String): Unit = WidgetAccess.refresh(kind)

  /** Every placed widget of every kind drawn again: the person signed out, and nothing they had may show. */
  def refreshAll(): Unit = WidgetAccess.refreshAll()

  /** The widgets of the kind on the home screen now, as each would be asked for. */
  def placed(kind: String): Vector[WidgetRequest] = WidgetAccess.placed(kind)

  /** A placed widget's configure screen opened (from the app's settings). */
  def configure(id: Int): Unit = WidgetAccess.configure(id)

  /** Whether the launcher can be asked to put one of the app's widgets on the home screen (`pin`): Android 8 and later,
    * where the launcher does it, and nowhere else (0.1.116). */
  def canPin: Boolean = WidgetAccess.canPin

  /** Ask for a widget of `kind` on the home screen, set to `setup` already, so its configure screen is not needed ("Chat
    * with Ada", from Ada's own page): the launcher asks the person, who may say no, and shows them the widget as it would
    * be at `size` (as the kind has it, `WidgetSize.within`). It is placed at the kind's smallest size, wherever the
    * launcher puts it or the person drags it. Whether the launcher was asked, which it is only with the app in front;
    * `placed` has the widget once they have said yes (0.1.116). */
  def pin(kind: String, setup: WidgetSetup, size: WidgetSize = WidgetSize.Cell): Task[Boolean] =
    WidgetAccess.pin(kind, setup, size)

  /** `app` made ready and its kinds registered, once a process: the platform's, where the app's `main` may not run. */
  private[everyui] def start(app: WidgetApp): Unit = synchronized {
    if (!started.exists(_ eq app)) {
      started = Some(app)
      app.prepare()
      app.kinds.foreach(register)
    }
  }
}

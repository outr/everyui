package everyui.tray

import everyui.{Permission, Window}
import everyui.app.screen.ScreenManager
import everyui.background.Background
import everyui.network.{HttpCall, NetworkBackend}
import everyui.push.{Notice, NoticeImportance, NoticeTap}
import everyui.render.Platform
import reactify.*

import java.io.File
import java.nio.charset.StandardCharsets.UTF_8

/** The app's own notifications on the Linux desktop (`Platform.showNotice`), the Qt backend's (both editions) and the
  * JavaFX desktop's, through the session bus with EveryUI's own D-Bus client: the desktop's notification server
  * (`org.freedesktop.Notifications`: KDE's, GNOME's, dunst, mako, any), or, inside Flatpak, the desktop portal's
  * (`org.freedesktop.portal.Notification`), which the sandbox lets through.
  *
  * The permission is Granted while a server answers on the bus (its name owned, or one the bus starts when asked), and
  * Refused while none does, followed as one comes and goes; a Linux desktop has no prompt of its own, so asking reads
  * it again. A notice's tag replaces the one before with the same tag and `close` takes it away; its picture (`icon`, a
  * file, an http(s) address fetched first, a `data:` address, or an icon's name in the desktop's theme) and its
  * importance (the urgency) go with it; its buttons are the spec's actions (`ActionInvoked`). A click on it brings the
  * window that asked to the front, with the activation token the server gives (`activate`, so Wayland lets the window
  * take the focus), and runs `onClick` in it; where that window has closed since, another of the app's is brought to
  * the front and nothing runs, the window that asked being gone.
  *
  * `appName` names the app to the server, `linux` says whether the desktop is Linux's (the JavaFX desktop runs on
  * others, which show nothing here), and `activate` hands the server's activation token to the window system before a
  * window is raised. What the bus says is heard on the thread that draws (`Platform.later`). */
final class DesktopNotices(appName: () => String, linux: () => Boolean, private[everyui] var activate: String => Unit) {
  import DesktopNotices.*

  private def deliver(f: () => Unit): Unit = Platform.later(f)

  private var connection: Option[DBusConnection] = None
  private def bus: Option[DBusConnection] = synchronized {
    if (!linux()) None
    else {
      if (!connection.exists(_.isOpen)) {
        connection = busPath.fold(DBusConnection.session(deliver))(p => DBusConnection.open(p, deliver))
        connection.foreach(listen)
      }
      connection
    }
  }

  private def sandboxed: Boolean = DesktopNotices.sandboxed.getOrElse(new File("/.flatpak-info").exists)

  // the permission, as a server answers or not; read as it is first wanted
  private var state: Var[Permission] = null

  /** Granted while a notification server answers on the bus, Refused while none does. */
  def permission: Val[Permission] = {
    if (state == null) state = Var(read())
    state
  }

  /** The server looked for again: a Linux desktop has no prompt of its own. */
  def ask(): Unit = {
    permission
    state @= read()
  }

  private def read(): Permission = bus match {
    case Some(b) if answers(b) => Permission.Granted
    case _ => Permission.Refused
  }

  // the server's name owned, or one the bus would start for a call
  private def answers(b: DBusConnection): Boolean = {
    val name = if (sandboxed) PortalService else Notifications
    owned(b, name) || b.ask(DBusConnection.Bus, DBusConnection.BusPath, DBusConnection.Bus, "ListActivatableNames")
      .flatMap(_.body.headOption).exists { case names: Vector[?] => names.contains(name); case _ => false }
  }

  private def owned(b: DBusConnection, name: String): Boolean =
    b.ask(DBusConnection.Bus, DBusConnection.BusPath, DBusConnection.Bus, "NameHasOwner", "s", List(name))
      .flatMap(_.body.headOption).contains(true)

  // the notices showing, by their key (the server's number, or the portal's id), the key of each tag, the activation
  // token a server gave for one before its action, and, for a tag whose Notify waits for its number, what comes after
  private var shown = Map.empty[String, NoticeShown]
  private var tags = Map.empty[String, String]
  private var tokens = Map.empty[String, String]
  private var waiting = Map.empty[String, Option[() => Unit]]
  private var numbered = 0
  // how many times all were closed: one asked for before the last of them is closed as its number comes
  private var closings = 0

  private def listen(b: DBusConnection): Unit = {
    b.addMatch("type='signal',interface='" + Notifications + "'")
    b.addMatch("type='signal',interface='" + PortalNotification + "'")
    b.addMatch("type='signal',sender='" + DBusConnection.Bus + "',interface='" + DBusConnection.Bus +
      "',member='NameOwnerChanged'")
    b.onSignal { m =>
      if (m.interface == Notifications) m.member match {
        case "ActionInvoked" => invoked(key(m.body.headOption), m.body.lift(1).fold("")(_.toString))
        case "ActivationToken" => tokens += key(m.body.headOption) -> m.body.lift(1).fold("")(_.toString)
        case "NotificationClosed" => forget(key(m.body.headOption))
        case _ => ()
      }
      else if (m.interface == PortalNotification && m.member == "ActionInvoked") {
        val id = m.body.headOption.fold("")(_.toString)
        portalToken(m.body.lift(2)).foreach(t => tokens += id -> t)
        invoked(id, m.body.lift(1).fold("")(_.toString))
      }
      else if (m.interface == DBusConnection.Bus && m.member == "NameOwnerChanged" &&
        m.body.headOption.exists(n => n == Notifications || n == PortalService) && state != null)
        state @= read()
    }
  }

  // a server's number as the key it is kept by
  private def key(v: Option[Any]): String = v.fold("")(n => (n.asInstanceOf[Number].longValue & 0xffffffffL).toString)

  // the activation token in a portal action's platform data, where it gives one
  private def portalToken(parameter: Option[Any]): Option[String] = parameter.toList.flatMap {
    case items: Vector[?] => items.toList
    case _ => Nil
  }.map {
    case DBusVariant(_, v) => v
    case v => v
  }.flatMap {
    case entries: Vector[?] => entries.collect { case ("activation-token", DBusVariant(_, t)) => t.toString }
    case _ => Vector.empty
  }.headOption

  private def forget(key: String): Unit = {
    shown -= key
    tokens -= key
    tags = tags.filter(_._2 != key)
  }

  /** `notice` shown, where the permission is given and the person is not looking at the window that asked while it
    * wants to be shown only then (`Notice.onlyWhenHidden`). */
  def show(notice: Notice, onClick: () => Unit): Unit =
    if (permission() == Permission.Granted && !(notice.onlyWhenHidden && looking(Window.current)))
      post(notice, onClick, Window.current)

  // the window that asked in front and not minimised
  private def looking(w: Window): Boolean = w.isOpen && w.focused() && !w.away()

  private def post(notice: Notice, onClick: () => Unit, window: Window): Unit = bus.foreach { b =>
    val tag = notice.tag
    if (tag.nonEmpty && waiting.contains(tag)) waiting += tag -> Some(() => post(notice, onClick, window))
    else {
      if (tag.nonEmpty) waiting += tag -> None
      val entry = NoticeShown(tag, window, Notice.clicked(notice, onClick), notice.shownActions)
      val title = notice.conversation.map(_.heading(notice.title)).filter(_.nonEmpty).getOrElse(notice.title)
      val icon = if (notice.icon.trim.nonEmpty) notice.icon.trim
        else notice.conversation.flatMap(c => c.fetchedSender.orElse(c.fetchedPicture)).getOrElse("")
      val asked = closings
      picture(icon) { picture =>
        // all closed while its picture was fetched
        if (asked != closings) settled(tag)
        else if (sandboxed) toPortal(b, notice, title, picture, entry)
        else toServer(b, notice, title, picture, entry)
      }
    }
  }

  // the Notify in flight for `tag` answered: what waited for it
  private def settled(tag: String): Unit = if (tag.nonEmpty) {
    val next = waiting.get(tag).flatten
    waiting -= tag
    next.foreach(_())
  }

  private def toServer(b: DBusConnection, notice: Notice, title: String, picture: NoticePicture,
                       entry: NoticeShown): Unit = {
    val replaces = tags.get(entry.tag).flatMap(_.toLongOption).getOrElse(0L)
    val actions = (Vector("default", "") ++ entry.actions.zipWithIndex.flatMap { case (a, i) => Vector("a" + i.toString, a.label) })
    val asked = closings
    val hints = Vector[(String, DBusVariant)]("urgency" -> DBusVariant("y", urgency(notice.importance))) ++
      (if (everyui.window.Windows.id.nonEmpty) Vector("desktop-entry" -> DBusVariant("s", everyui.window.Windows.id)) else Vector.empty) ++
      picture.file.map(f => "image-path" -> DBusVariant("s", f)).toVector
    b.call(Notifications, NotificationsPath, Notifications, "Notify", "susssasa{sv}i",
      List(appName(), replaces.toInt, picture.themed.getOrElse(""), title, notice.body, actions, hints, -1)) { reply =>
      if (reply.kind == DBusMessage.Return) reply.body.headOption.foreach { n =>
        val k = key(Some(n))
        if (replaces != 0L && replaces.toString != k) forget(replaces.toString)
        shown += k -> entry
        if (entry.tag.nonEmpty) tags += entry.tag -> k
        if (asked != closings) take(k)
      }
      else Platform.log("notice: the notification server refused it: " + reply.errorName)
      settled(entry.tag)
    }
  }

  private def toPortal(b: DBusConnection, notice: Notice, title: String, picture: NoticePicture,
                       entry: NoticeShown): Unit = {
    val id = if (entry.tag.nonEmpty) "tag:" + entry.tag else {
      numbered += 1
      "n" + numbered.toString
    }
    val asked = closings
    val priority = notice.importance match {
      case NoticeImportance.Min | NoticeImportance.Low => "low"
      case NoticeImportance.Default => "normal"
      case NoticeImportance.High => "high"
      case NoticeImportance.Urgent => "urgent"
    }
    val icon = picture.bytes.map(bs => DBusVariant("(sv)", DBusStruct(List("bytes", DBusVariant("ay", bs)))))
      .orElse(picture.themed.map(n => DBusVariant("(sv)", DBusStruct(List("themed", DBusVariant("as", Vector(n)))))))
    val buttons = entry.actions.zipWithIndex.map { case (a, i) =>
      Map("label" -> DBusVariant("s", a.label), "action" -> DBusVariant("s", "a" + i.toString))
    }
    val fields = Map[String, DBusVariant]("title" -> DBusVariant("s", title), "body" -> DBusVariant("s", notice.body),
      "priority" -> DBusVariant("s", priority), "default-action" -> DBusVariant("s", "default")) ++
      icon.map(i => "icon" -> i).toMap ++
      (if (buttons.nonEmpty) Map("buttons" -> DBusVariant("aa{sv}", buttons)) else Map.empty)
    b.call(PortalService, PortalPath, PortalNotification, "AddNotification", "sa{sv}", List(id, fields)) { reply =>
      if (reply.kind == DBusMessage.Return) {
        shown += id -> entry
        if (entry.tag.nonEmpty) tags += entry.tag -> id
        if (asked != closings) take(id)
      }
      else Platform.log("notice: the portal refused it: " + reply.errorName)
      settled(entry.tag)
    }
  }

  /** The notice showing with `tag` taken away (`Push.close`). */
  def close(tag: String): Unit = if (tag.nonEmpty) {
    if (waiting.contains(tag)) waiting += tag -> Some(() => close(tag))
    else tags.get(tag).foreach(take)
  }

  /** Every notice showing taken away, those without a tag too, and those on their way (`Push.closeAll`): what waited
    * to replace one of them is not shown. */
  def closeAll(): Unit = {
    closings += 1
    waiting = waiting.map((tag, _) => tag -> None)
    shown.keys.toVector.foreach(take)
  }

  private def take(key: String): Unit = {
    bus.foreach { b =>
      if (sandboxed) b.call(PortalService, PortalPath, PortalNotification, "RemoveNotification", "s", List(key))()
      else b.call(Notifications, NotificationsPath, Notifications, "CloseNotification", "u", List(key.toLong.toInt))()
    }
    forget(key)
  }

  // a notice's action chosen: a click on it ("default") or one of its buttons
  private def invoked(key: String, action: String): Unit = shown.get(key).foreach { s =>
    val token = tokens.get(key)
    tokens -= key
    if (action == "default") {
      bring(s.window, token)
      if (s.window.isOpen) s.window.within(s.onClick())
    }
    else action.stripPrefix("a").toIntOption.flatMap(s.actions.lift).foreach(_.tap match {
      case NoticeTap.OpenApp(path) =>
        bring(s.window, token)
        if (s.window.isOpen && path.nonEmpty) s.window.within(ScreenManager.running.foreach(_.go(path)))
      case NoticeTap.RunAction(name, args) =>
        Background.noticeAction(s.tag, name, args).start()
    })
  }

  // the window that asked brought to the front, or another of the app's where it has closed
  private def bring(window: Window, token: Option[String]): Unit = {
    token.filter(_.nonEmpty).foreach(activate)
    (if (window.isOpen) Some(window) else Window.all.find(_.isOpen)).foreach(_.raise())
  }

  // what the server is given to show of `icon`: a file it reads, an icon of the theme by its name, or, for the portal,
  // the picture's bytes; an address fetched first (off the thread that draws), told on the thread that draws
  private def picture(icon: String)(f: NoticePicture => Unit): Unit = {
    val none = NoticePicture(None, None, None)
    def ofFile(file: File): NoticePicture =
      if (!file.isFile) none
      else NoticePicture(Some("file://" + new java.net.URI(null, null, file.getAbsolutePath, null).getRawPath), None,
        if (sandboxed) (try Some(java.nio.file.Files.readAllBytes(file.toPath)) catch { case _: Exception => None }) else None)
    if (icon.isEmpty) f(none)
    else if (icon.startsWith("file:")) f(ofFile(new File(try new java.net.URI(icon).getPath catch { case _: Exception => icon.stripPrefix("file:") })))
    else if (icon.startsWith("/")) f(ofFile(new File(icon)))
    else if (icon.startsWith("data:")) f(saved(dataBytes(icon)).map(ofFile).getOrElse(none))
    else if (icon.startsWith("http://") || icon.startsWith("https://"))
      NetworkBackend.http(HttpCall("GET", icon, timeout = 15.0, binary = true)).attempt.map { r =>
        val bytes = r.toOption.filter(_.ok).flatMap(_.bytes)
        Platform.later(() => f(saved(bytes).map(ofFile).getOrElse(none)))
      }.start()
    else f(NoticePicture(None, Some(icon), None))
  }

  // a `data:` address's bytes (base64, or as they are)
  private def dataBytes(address: String): Option[Array[Byte]] = {
    val comma = address.indexOf(',')
    if (comma < 0) None
    else {
      val head = address.substring(0, comma)
      val data = address.substring(comma + 1)
      try Some(if (head.endsWith(";base64")) java.util.Base64.getDecoder.decode(data)
        else java.net.URLDecoder.decode(data, UTF_8).getBytes(UTF_8))
      catch { case _: Exception => None }
    }
  }

  // bytes kept in a file of the app's own for the server to read, named by what they hold (a hash and their length)
  private def saved(bytes: Option[Array[Byte]]): Option[File] = bytes.filter(_.nonEmpty).flatMap { bs =>
    try {
      val dir = new File(Option(System.getenv("XDG_RUNTIME_DIR")).filter(_.nonEmpty).getOrElse(System.getProperty("java.io.tmpdir")),
        "everyui-notices-" + everyui.window.Windows.id)
      dir.mkdirs()
      val file = new File(dir, Integer.toHexString(java.util.Arrays.hashCode(bs)) + "-" + bs.length.toString)
      java.nio.file.Files.write(file.toPath, bs)
      Some(file)
    } catch { case _: Exception => None }
  }

  /** The bus let go of, and everything shown forgotten: a spec's bus of its own from now on. */
  private[everyui] def reset(): Unit = synchronized {
    connection.foreach(_.close())
    connection = None
    shown = Map.empty
    tags = Map.empty
    tokens = Map.empty
    waiting = Map.empty
    if (state != null) state @= read()
  }

  private def urgency(importance: NoticeImportance): Int = importance match {
    case NoticeImportance.Min | NoticeImportance.Low => 0
    case NoticeImportance.Default => 1
    case NoticeImportance.High | NoticeImportance.Urgent => 2
  }
}

object DesktopNotices {
  val Notifications: String = "org.freedesktop.Notifications"
  val NotificationsPath: String = "/org/freedesktop/Notifications"
  val PortalService: String = "org.freedesktop.portal.Desktop"
  val PortalPath: String = "/org/freedesktop/portal/desktop"
  val PortalNotification: String = "org.freedesktop.portal.Notification"

  /** A bus of a spec's own, by its socket's path, in place of the session's. */
  @volatile private[everyui] var busPath: Option[String] = None
  /** Whether the app is taken to run inside Flatpak (the portal's notifications), in place of what `/.flatpak-info`
    * says: a spec's. */
  @volatile private[everyui] var sandboxed: Option[Boolean] = None
}

package everyui.window

import everyui.tray.DBusConnection

/** The primary chosen on the session bus: the holder of a well-known name. Asked for without queueing first, so that a
  * launch that hands itself over finds the primary there; then in the line, so that the next takes the name as its
  * holder ends (the bus tells it with NameAcquired). The primary answers the others' calls on `Path`: `Open` (a new
  * window at a path, "" the app's own start) and `Raise` (its own window brought forward), on the thread that reads the
  * bus as soon as it hears them (`Windows.heard`), the window opened after on the app's thread: a launch handed over
  * ends on that answer, however long the window takes, and goes its own way only where none comes in
  * `Windows.HandOverWait`. A launch asks with the time it stops waiting (`OpenBy`, `RaiseBy`), and what is heard after
  * it (a primary stopped a while, then going on) is answered no and left undone, as the launch has gone its own way.
  * One with a token to raise a window with, or parameters for the app, asks with them (`HandBy`: "raise" or "open", the
  * path, the token, the parameters, the time), and as before of a primary that does not know it;
  * `Open` and `Raise`, without it, are what a launch of an older EveryUI asks, and what is asked of an older primary
  * where it knows no other. */
private[window] object WindowBus {
  val Path: String = "/everyui/Windows"
  val Interface: String = "everyui.Windows"

  // RequestName's flags and answers
  private val Queue = 0
  private val DoNotQueue = 4
  private val PrimaryOwner = 1

  /** This launch's place, `ask` being what it hands over where the app runs already ("open" and the path, "raise"; None
    * for nothing): false where it handed itself over, and so is to end. */
  def elect(bus: DBusConnection, name: String, ask: Option[Handed]): Boolean = {
    bus.serveNow(Path) { m =>
      def path: String = m.body.headOption.fold("")(_.toString)
      // the time the launch asking stops waiting, as its clock (this machine's) says
      def by(at: Int): Long = m.body.lift(at).collect { case n: Long => n }.getOrElse(0L)
      (m.interface, m.member) match {
        case (Interface, "HandBy") =>
          def field(at: Int): String = m.body.lift(at).fold("")(_.toString)
          Some(("b", List(Windows.heardBy(Handed.of(field(0), field(1), field(2), field(3)), by(4)))))
        case (Interface, "OpenBy") => Some(("b", List(Windows.heardBy(Handed("open", path), by(1)))))
        case (Interface, "RaiseBy") => Some(("b", List(Windows.heardBy(Handed("raise"), by(0)))))
        case (Interface, "Open") => Some(("b", List(Windows.heard(Handed("open", path)))))
        case (Interface, "Raise") => Some(("b", List(Windows.heard(Handed("raise")))))
        case ("org.freedesktop.DBus.Introspectable", "Introspect") => Some(("s", List(introspection)))
        case _ => None
      }
    }
    bus.onSignal { m =>
      if (m.member == "NameAcquired" && m.body.headOption.contains(name)) Windows.tookOver()
    }
    def request(flags: Int): Int = bus.ask(DBusConnection.Bus, DBusConnection.BusPath, DBusConnection.Bus,
      "RequestName", "su", List(name, flags)).flatMap(_.body.headOption).collect { case n: Int => n }.getOrElse(0)
    if (request(DoNotQueue) == PrimaryOwner) true
    else {
      val handed = ask.exists { h =>
        import h.{path, what}
        val began = System.nanoTime()
        val until = System.currentTimeMillis() + Windows.HandOverWait
        def left: Long = math.max(1L, until - System.currentTimeMillis())
        def plain(): Option[everyui.tray.DBusMessage] = {
          val (member, signature, body) = if (what == "raise") ("RaiseBy", "x", List(until)) else ("OpenBy", "sx", List(path, until))
          bus.ask(name, Path, Interface, member, signature, body, left, errors = true)
        }
        val asked =
          if (!h.more) plain()
          else bus.ask(name, Path, Interface, "HandBy", "ssssx", List(what, path, h.token, h.encoded, until), left, errors = true) match {
            // (a primary of an EveryUI before 0.1.125: its window opened or raised, the rest left behind)
            case Some(m) if m.errorName == "org.freedesktop.DBus.Error.UnknownMethod" => plain()
            case other => other
          }
        // a primary of an EveryUI before the hand-off had two steps knows neither: asked as it was, in the time left
        val answer = asked match {
          case Some(m) if m.errorName == "org.freedesktop.DBus.Error.UnknownMethod" =>
            val (old, oldSignature, oldBody) = if (what == "raise") ("Raise", "", Nil) else ("Open", "s", List(path))
            bus.ask(name, Path, Interface, old, oldSignature, oldBody, left)
          case other => other.filter(_.errorName.isEmpty)
        }
        if (answer.isEmpty) Windows.unanswered((System.nanoTime() - began) / 1000000L)
        answer.flatMap(_.body.headOption).contains(true)
      }
      if (handed) {
        bus.close()
        false
      }
      else {
        // in the line, or the primary itself where the one before has just gone
        if (request(Queue) != PrimaryOwner) Windows.secondary()
        true
      }
    }
  }

  private val introspection: String =
    """<!DOCTYPE node PUBLIC "-//freedesktop//DTD D-BUS Object Introspection 1.0//EN"
      | "http://www.freedesktop.org/standards/dbus/1.0/introspect.dtd">
      |<node>
      | <interface name="everyui.Windows">
      |  <method name="Open"><arg name="path" type="s" direction="in"/><arg type="b" direction="out"/></method>
      |  <method name="Raise"><arg type="b" direction="out"/></method>
  <method name="OpenBy"><arg name="path" type="s" direction="in"/><arg name="until" type="x" direction="in"/><arg type="b" direction="out"/></method>
  <method name="RaiseBy"><arg name="until" type="x" direction="in"/><arg type="b" direction="out"/></method>
      |  <method name="HandBy"><arg name="what" type="s" direction="in"/><arg name="path" type="s" direction="in"/><arg name="token" type="s" direction="in"/><arg name="params" type="s" direction="in"/><arg name="until" type="x" direction="in"/><arg type="b" direction="out"/></method>
      | </interface>
      |</node>""".stripMargin
}

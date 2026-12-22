package everyui.qt

import everyui.tray.{DBusConnection, DBusPath}

/** Keys pressed into a Mutter of a spec's own as its keyboard would press them, through Mutter's remote desktop
  * (org.gnome.Mutter.RemoteDesktop) on that Mutter's own bus, never the person's: one session, which lasts only as long
  * as the connection that made it (Mutter ends a session whose client goes), so this holds both until `close()`. What
  * the keys do is Mutter's own: its keybindings (org.gnome.desktop.wm.keybindings, their defaults under
  * GSETTINGS_BACKEND=memory) act on the focused window. */
class MutterKeys private (bus: DBusConnection, session: String) {
  private def ask(member: String, signature: String = "", args: List[Any] = Nil): Boolean =
    bus.ask(MutterKeys.Service, session, MutterKeys.Session, member, signature, args).nonEmpty

  /** `keysyms` pressed in order and let go of in the reverse, as a chord is (Super, Shift, Right): whether Mutter took
    * each. */
  def chord(keysyms: Int*): Boolean = {
    val down = keysyms.forall(k => ask("NotifyKeyboardKeysym", "ub", List(k, true)))
    keysyms.reverse.map(k => ask("NotifyKeyboardKeysym", "ub", List(k, false))).forall(identity) && down
  }

  /** The focused window moved to the output beside its own, left or right, by Mutter's move-to-monitor-left/-right
    * (Super+Shift+Left/Right); at the last output there is none beside it, and it stays. */
  def moveToOutput(right: Boolean): Boolean =
    chord(MutterKeys.Super, MutterKeys.Shift, if (right) MutterKeys.Right else MutterKeys.Left)

  /** The session stopped and the connection let go of. */
  def close(): Unit = {
    ask("Stop")
    bus.close()
  }
}

object MutterKeys {
  private val Service = "org.gnome.Mutter.RemoteDesktop"
  private val Session = "org.gnome.Mutter.RemoteDesktop.Session"
  val Super: Int = 0xffeb
  val Shift: Int = 0xffe1
  val Left: Int = 0xff51
  val Right: Int = 0xff53

  /** A session on the Mutter whose bus is at `address` ("unix:path=…"), started; None where the bus or Mutter's remote
    * desktop is not there (a Mutter built without it). */
  def open(address: String): Option[MutterKeys] =
    DBusConnection.open(address.stripPrefix("unix:path="), f => f()).flatMap { bus =>
      val session = bus.ask(Service, "/org/gnome/Mutter/RemoteDesktop", Service, "CreateSession")
        .flatMap(_.body.headOption).collect {
          case p: DBusPath => p.path
          case p: String => p
        }
      val started = session.filter(s => bus.ask(Service, s, Session, "Start").nonEmpty)
      if (started.isEmpty) bus.close()
      started.map(s => new MutterKeys(bus, s))
    }
}

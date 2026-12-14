package everyui.secure

import everyui.tray.{DBusConnection, DBusPath, DBusStruct, DBusVariant, QuietBus}

/** A Secret Service of a spec's own (`org.freedesktop.secrets`) on a spec's bus (`QuietBus`), as GNOME Keyring answers:
  * sessions, a default collection (`login`) that may be locked, items found by their attributes, their secrets, made
  * (replacing one of the same attributes) and deleted, and a prompt to unlock that the spec has the person answer or
  * dismiss (`dismiss`, after `answerAfter`). As GNOME Keyring (`asGnomeKeyring`) it owns `org.gnome.keyring` too, and
  * its prompter's name where it has one; with no default collection (`hasCollection` false) it makes one through a
  * prompt, and a prompt may fail to be shown at all (`promptFails`: its Prompt call refused). It records the prompts
  * shown and keeps each item's attributes and secret for the spec to look at. `stop()` lets the name and the connection
  * go. */
class FakeSecretService(bus: QuietBus) {
  import SecretServiceKeys.*

  // its calls answered on a thread of its own, and a prompt's Completed sent from there after the call's answer
  private val worker = java.util.concurrent.Executors.newSingleThreadExecutor { r =>
    val t = new Thread(r, "everyui-fake-secrets")
    t.setDaemon(true)
    t
  }
  private val connection = DBusConnection.open(bus.path, f => worker.execute(() => f()))
    .getOrElse(throw new IllegalStateException("no connection to the spec's bus at " + bus.path))
  private def said(f: => Unit): Unit = worker.execute(() => f)

  val Collection: String = "/org/freedesktop/secrets/collection/login"

  /** Whether the collection is locked: until a prompt to unlock it is answered. */
  @volatile var locked: Boolean = false
  /** Whether the person dismisses the prompts shown. */
  @volatile var dismiss: Boolean = false
  /** How long the person takes to answer a prompt, in milliseconds. */
  @volatile var answerAfter: Long = 0L
  /** Whether the default collection is there; while not, CreateCollection makes it through a prompt. */
  @volatile var hasCollection: Boolean = true
  /** Whether a prompt's Prompt call is refused, as where nothing can show it. */
  @volatile var promptFails: Boolean = false
  /** How many prompts were shown. */
  @volatile var prompts: Int = 0
  /** The items, by path: their attributes and their secret's bytes. */
  @volatile var items: Map[String, (Map[String, String], Array[Byte])] = Map.empty
  private var next = 0

  private def paths(v: Any): Vector[String] = v match {
    case s: Seq[?] => s.toVector.map {
      case p: DBusPath => p.path
      case other => other.toString
    }
    case _ => Vector.empty
  }

  private def pairs(v: Any): Map[String, String] = v match {
    case s: Seq[?] => s.collect { case (k, x) => k.toString -> x.toString }.toMap
    case m: Map[?, ?] => m.map(kv => kv._1.toString -> kv._2.toString)
    case _ => Map.empty
  }

  private def bytesOf(v: Any): Array[Byte] = v match {
    case a: Array[Byte] => a
    case s: Seq[?] => s.map(_.asInstanceOf[Number].byteValue).toArray
    case _ => Array.empty[Byte]
  }

  private def matching(wanted: Map[String, String]): Vector[String] =
    items.toVector.filter(i => wanted.forall(kv => i._2._1.get(kv._1).contains(kv._2))).map(_._1).sorted

  // a prompt to unlock `asked`
  private def prompt(asked: Vector[String]): String =
    prompt(DBusVariant("ao", Vector.empty[DBusPath]), DBusVariant("ao", asked.map(DBusPath(_))),
      () => { locked = false })

  // a prompt answering `nothing` where it is dismissed, else `result` once `answered` has made it so
  private def prompt(nothing: DBusVariant, result: DBusVariant, answered: () => Unit): String = synchronized {
    next += 1
    val path = "/org/freedesktop/secrets/prompt/p" + next
    connection.serve(path) { m =>
      if (m.interface == PromptInterface && m.member == "Prompt" && !promptFails) {
        prompts += 1
        val dismissed = dismiss
        val wait = answerAfter
        val person = new Thread(() => {
          if (wait > 0L) Thread.sleep(wait)
          said {
            if (!dismissed) answered()
            connection.signal(path, PromptInterface, "Completed", "bv",
              List(dismissed, if (dismissed) nothing else result))
          }
        }, "everyui-fake-person")
        person.setDaemon(true)
        person.start()
        Some(("", Nil))
      }
      else if (m.interface == PromptInterface && m.member == "Dismiss") Some(("", Nil))
      else None
    }
    path
  }

  /** It answers as GNOME Keyring does: `org.gnome.keyring` owned by the same connection, and its system prompter's
    * name too where it has one (`prompter`). */
  def asGnomeKeyring(prompter: Boolean): Unit = {
    connection.ask(DBusConnection.Bus, DBusConnection.BusPath, DBusConnection.Bus, "RequestName", "su",
      List(GnomeKeyring, 4))
    if (prompter) connection.ask(DBusConnection.Bus, DBusConnection.BusPath, DBusConnection.Bus, "RequestName", "su",
      List(Prompters.head, 4))
  }

  private def serveItem(path: String): Unit = connection.serve(path) { m =>
    m.member match {
      case "GetSecret" if !locked => items.get(path).map(i =>
        ("(oayays)", List(DBusStruct(List(m.body.head, Array.empty[Byte], i._2, "text/plain")))))
      case "Delete" =>
        synchronized { items = items - path }
        Some(("o", List(DBusPath("/"))))
      case _ => None
    }
  }

  connection.serve(ServicePath) { m =>
    m.member match {
      case "OpenSession" =>
        val n = synchronized { next += 1; next }
        Some(("vo", List(DBusVariant("s", ""), DBusPath("/org/freedesktop/secrets/session/s" + n))))
      case "SearchItems" =>
        val found = matching(pairs(m.body.head)).map(DBusPath(_))
        if (locked) Some(("aoao", List(Vector.empty[DBusPath], found)))
        else Some(("aoao", List(found, Vector.empty[DBusPath])))
      case "Unlock" =>
        val asked = paths(m.body.head)
        if (!locked) Some(("aoo", List(asked.map(DBusPath(_)), DBusPath("/"))))
        else Some(("aoo", List(Vector.empty[DBusPath], DBusPath(prompt(asked)))))
      case "ReadAlias" =>
        val found = m.body.headOption.contains("default") && hasCollection
        Some(("o", List(DBusPath(if (found) Collection else "/"))))
      case "CreateCollection" =>
        // as GNOME Keyring makes one: through a prompt asking for its password
        if (hasCollection) Some(("oo", List(DBusPath(Collection), DBusPath("/"))))
        else Some(("oo", List(DBusPath("/"), DBusPath(prompt(DBusVariant("o", DBusPath("/")),
          DBusVariant("o", DBusPath(Collection)), () => { hasCollection = true; locked = false })))))
      case _ => None
    }
  }

  connection.serve(Collection) { m =>
    if (m.interface == PropertiesInterface && m.member == "Get") Some(("v", List(DBusVariant("b", locked))))
    else if (m.member == "CreateItem" && !locked) {
      val properties = pairsOfVariants(m.body.head)
      val attributes = properties.get("org.freedesktop.Secret.Item.Attributes").map(pairs).getOrElse(Map.empty)
      val secret = m.body(1) match {
        case s: DBusStruct => bytesOf(s.fields(2))
        case _ => Array.empty[Byte]
      }
      val replace = m.body(2) == true
      val path = synchronized {
        val same = items.toVector.find(_._2._1 == attributes).map(_._1)
        val p = same.filter(_ => replace).getOrElse {
          next += 1
          Collection + "/i" + next
        }
        items = items + (p -> (attributes, secret))
        p
      }
      serveItem(path)
      Some(("oo", List(DBusPath(path), DBusPath("/"))))
    }
    else None
  }

  private def pairsOfVariants(v: Any): Map[String, Any] = v match {
    case s: Seq[?] => s.collect { case (k, DBusVariant(_, x)) => k.toString -> x }.toMap
    case _ => Map.empty
  }

  connection.ask(DBusConnection.Bus, DBusConnection.BusPath, DBusConnection.Bus, "RequestName", "su", List(Service, 4))

  /** The service gone from the bus (its name let go, its connection closed). */
  def stop(): Unit = {
    connection.ask(DBusConnection.Bus, DBusConnection.BusPath, DBusConnection.Bus, "ReleaseName", "s", List(Service))
    connection.close()
    worker.shutdown()
  }
}

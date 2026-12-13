package everyui.secure

import everyui.tray.{DBusConnection, DBusMessage, DBusPath, DBusStruct, DBusVariant}

import java.nio.charset.StandardCharsets
import java.util.concurrent.{CompletableFuture, TimeUnit, TimeoutException}

/** Keys kept by the freedesktop Secret Service (`org.freedesktop.secrets`: GNOME Keyring, KWallet, KeePassXC) on the
  * session bus, with EveryUI's own D-Bus client (the tray's, `everyui.tray.DBusConnection`), on the Linux desktop of
  * both backends (JavaFX, and Qt on Scala Native and the JVM). A key is an item in the default collection, its secret
  * the key's 32 bytes written in hex, its attributes `application=everyui`, `app=<SecureKeys.appName>`, `key=<name>`
  * (and the schema `com.everyui.SecureKey`). The secret goes over a "plain" session: the bus is a Unix socket of the
  * person's own, which the transport's encryption would add nothing to.
  *
  * A locked collection or item is unlocked through the service's prompt (`Prompt`, then its `Completed` signal); a
  * prompt the person dismisses fails the call, saying so. Where the default collection is missing it is made (a prompt
  * too). `busPath` is the bus's socket (a spec's own, passed explicitly); None is the session's
  * (`DBUS_SESSION_BUS_ADDRESS`, else `/run/user/<uid>/bus`). Inside Flatpak only an app given `--talk-name` for the
  * service reaches it (the portal's own secret is not used). Calls wait for their answers on the caller's thread,
  * never the bus's: `SecureKeys` makes them inside its tasks. */
final class SecretServiceKeys(busPath: () => Option[String]) extends SecureKeyHolder {
  import SecretServiceKeys.*

  /** The session's bus: what the backend makes by its name. */
  def this() = this(() => None)

  def kind: SecureKeyKind = SecureKeyKind.Os

  private var connection: Option[DBusConnection] = None
  // the open session, on that connection ("" for none yet)
  private var session: String = ""
  // the prompts waited for, by their path, their Completed signal handed over as it is heard
  @volatile private var waiting: Map[String, CompletableFuture[DBusMessage]] = Map.empty

  private def bus(): Option[DBusConnection] = synchronized {
    if (!connection.exists(_.isOpen)) {
      session = ""
      // heard on the thread that reads the bus: the Completed signals are handed over as they come
      val run: (() => Unit) => Unit = f => f()
      connection = busPath().fold(DBusConnection.session(run))(p => DBusConnection.open(p, run))
      connection.foreach(_.onSignal(heard))
    }
    connection
  }

  private def heard(m: DBusMessage): Unit =
    if (m.interface == PromptInterface && m.member == "Completed") waiting.get(m.path).foreach(_.complete(m))

  /** Whether the service answers: its name owned on the bus, or one the bus starts when asked. */
  def available: Boolean = synchronized {
    bus().exists { b =>
      b.ask(DBusConnection.Bus, DBusConnection.BusPath, DBusConnection.Bus, "NameHasOwner", "s", List(Service))
        .flatMap(_.body.headOption).contains(true) ||
      b.ask(DBusConnection.Bus, DBusConnection.BusPath, DBusConnection.Bus, "ListActivatableNames")
        .flatMap(_.body.headOption).exists {
          case names: Seq[?] => names.contains(Service)
          case _ => false
        }
    }
  }

  def load(name: String): Option[Array[Byte]] = synchronized {
    val b = reach()
    val found = search(b, name)
    val open = if (found._1.nonEmpty) found._1 else if (found._2.nonEmpty) unlock(b, found._2, name) else Vector.empty
    open.headOption.map(item => secretOf(b, item, name))
  }

  def save(name: String, key: Array[Byte]): Unit = synchronized {
    val b = reach()
    val collection = defaultCollection(b)
    val secret = DBusStruct(List(DBusPath(sessionOf(b)), Array.empty[Byte], hex(key).getBytes(StandardCharsets.UTF_8),
      "text/plain"))
    val properties = Map(
      "org.freedesktop.Secret.Item.Label" -> DBusVariant("s", "EveryUI key " + name + " (" + SecureKeys.appName + ")"),
      "org.freedesktop.Secret.Item.Attributes" -> DBusVariant("a{ss}", attributes(name)))
    val body = call(b, collection, CollectionInterface, "CreateItem", "a{sv}(oayays)b", List(properties, secret, true))
    if (pathOf(body.headOption) == "/") {
      val prompt = pathOf(body.lift(1))
      if (prompt != "/") prompted(b, prompt, "keep the key " + name)
    }
  }

  def delete(name: String): Unit = synchronized {
    val b = reach()
    val found = search(b, name)
    // a locked item is unlocked before it is deleted, as some services ask
    val items = found._1 ++ (if (found._2.nonEmpty) unlock(b, found._2, name) else Vector.empty)
    items.foreach { item =>
      val prompt = pathOf(call(b, item, ItemInterface, "Delete").headOption)
      if (prompt != "/") prompted(b, prompt, "delete the key " + name)
    }
  }

  private def reach(): DBusConnection = bus().getOrElse(throw new SecureKeyException("No session bus to reach the " +
    "Secret Service on"))

  private def attributes(name: String): Map[String, String] =
    Map("xdg:schema" -> Schema, "application" -> "everyui", "app" -> SecureKeys.appName, "key" -> name)

  // a method of the service's, its answer's values; throws, naming the call, where it answers an error or nothing
  private def call(b: DBusConnection, path: String, interface: String, member: String, signature: String = "",
                   args: List[Any] = Nil): List[Any] = {
    val reply = b.ask(Service, path, interface, member, signature, args, CallWait, errors = true)
      .getOrElse(throw new SecureKeyException("The Secret Service did not answer " + member))
    if (reply.kind == DBusMessage.Error) {
      if (reply.errorName.endsWith(".NoSession")) session = ""
      throw new SecureKeyException("The Secret Service refused " + member + ": " + reply.errorName +
        reply.body.headOption.fold("")(m => " (" + m + ")"))
    }
    reply.body
  }

  private def sessionOf(b: DBusConnection): String = {
    if (session.isEmpty)
      session = pathOf(call(b, ServicePath, ServiceInterface, "OpenSession", "sv", List("plain", DBusVariant("s", "")))
        .lift(1))
    session
  }

  // the items of `name`'s key: those unlocked, and those locked
  private def search(b: DBusConnection, name: String): (Vector[String], Vector[String]) = {
    val body = call(b, ServicePath, ServiceInterface, "SearchItems", "a{ss}", List(attributes(name)))
    (paths(body.headOption), paths(body.lift(1)))
  }

  // `objects` unlocked, through the service's prompt where it has one; what it unlocked
  private def unlock(b: DBusConnection, objects: Vector[String], name: String): Vector[String] = {
    val body = call(b, ServicePath, ServiceInterface, "Unlock", "ao", List(objects.map(DBusPath(_))))
    val prompt = pathOf(body.lift(1))
    val done = if (prompt == "/") paths(body.headOption) else paths(Some(prompted(b, prompt, "unlock the key " + name)))
    if (done.isEmpty) throw new SecureKeyException("The keyring stayed locked: the key " + name + " cannot be reached")
    done
  }

  // the default collection, made where there is none, unlocked
  private def defaultCollection(b: DBusConnection): String = {
    val alias = pathOf(call(b, ServicePath, ServiceInterface, "ReadAlias", "s", List("default")).headOption)
    val collection = if (alias != "/") alias else {
      val body = call(b, ServicePath, ServiceInterface, "CreateCollection", "a{sv}s",
        List(Map("org.freedesktop.Secret.Collection.Label" -> DBusVariant("s", "Login")), "default"))
      val made = pathOf(body.headOption)
      if (made != "/") made else pathOf(Some(prompted(b, pathOf(body.lift(1)), "make a keyring")))
    }
    val locked = call(b, collection, PropertiesInterface, "Get", "ss", List(CollectionInterface, "Locked")).headOption
      .exists {
        case DBusVariant(_, v: Boolean) => v
        case v: Boolean => v
        case _ => false
      }
    if (locked && !unlock(b, Vector(collection), "keyring").contains(collection))
      throw new SecureKeyException("The keyring stayed locked: no key can be kept in it")
    collection
  }

  // the secret of `item`: the key, from its hex
  private def secretOf(b: DBusConnection, item: String, name: String): Array[Byte] =
    call(b, item, ItemInterface, "GetSecret", "o", List(DBusPath(sessionOf(b)))).headOption match {
      case Some(s: DBusStruct) if s.fields.length >= 3 =>
        unhex(new String(bytesOf(s.fields(2)), StandardCharsets.UTF_8).trim)
          .getOrElse(throw new SecureKeyException("The Secret Service's item for " + name + " holds no key of EveryUI's"))
      case _ => throw new SecureKeyException("The Secret Service gave no secret for " + name)
    }

  // a prompt shown and waited for (the person's answer, up to PromptWait): its result, or a failure where it was
  // dismissed or never answered
  private def prompted(b: DBusConnection, prompt: String, what: String): Any = {
    val answer = new CompletableFuture[DBusMessage]()
    waiting = waiting + (prompt -> answer)
    val rule = "type='signal',interface='" + PromptInterface + "',member='Completed',path='" + prompt + "'"
    try {
      // (the bus takes the match before the call that follows it on the same connection)
      b.addMatch(rule)
      call(b, prompt, PromptInterface, "Prompt", "s", List(""))
      val m = try answer.get(PromptWait, TimeUnit.MILLISECONDS)
        catch { case _: TimeoutException => throw new SecureKeyException("No answer to the keyring's prompt to " + what) }
      if (m.body.headOption.contains(true))
        throw new SecureKeyException("The person dismissed the keyring's prompt to " + what)
      m.body.lift(1) match {
        case Some(DBusVariant(_, v)) => v
        case Some(v) => v
        case None => Vector.empty
      }
    }
    finally {
      waiting = waiting - prompt
      b.call(DBusConnection.Bus, DBusConnection.BusPath, DBusConnection.Bus, "RemoveMatch", "s", List(rule))()
    }
  }
}

object SecretServiceKeys {
  val Service: String = "org.freedesktop.secrets"
  val ServicePath: String = "/org/freedesktop/secrets"
  val ServiceInterface: String = "org.freedesktop.Secret.Service"
  val CollectionInterface: String = "org.freedesktop.Secret.Collection"
  val ItemInterface: String = "org.freedesktop.Secret.Item"
  val PromptInterface: String = "org.freedesktop.Secret.Prompt"
  val PropertiesInterface: String = "org.freedesktop.DBus.Properties"
  val Schema: String = "com.everyui.SecureKey"
  // a call's wait: the bus may start the service for it (D-Bus's own default)
  private val CallWait = 25000L
  // a prompt's: the person reading it and typing a password
  private val PromptWait = 300000L

  private def pathOf(v: Option[Any]): String = v match {
    case Some(p: DBusPath) => p.path
    case Some(s: String) => s
    case _ => "/"
  }

  private def paths(v: Option[Any]): Vector[String] = v match {
    case Some(s: Seq[?]) => s.toVector.map {
      case p: DBusPath => p.path
      case other => other.toString
    }
    case _ => Vector.empty
  }

  private def bytesOf(v: Any): Array[Byte] = v match {
    case a: Array[Byte] => a
    case s: Seq[?] => s.map {
      case b: Byte => b
      case n: Number => n.byteValue
      case _ => 0.toByte
    }.toArray
    case _ => Array.empty[Byte]
  }

  private[secure] def hex(bytes: Array[Byte]): String = bytes.map(b => "%02x".format(b & 0xff)).mkString

  private[secure] def unhex(s: String): Option[Array[Byte]] =
    if (s.length != 64 || !s.forall(c => (c >= '0' && c <= '9') || (c >= 'a' && c <= 'f') || (c >= 'A' && c <= 'F'))) None
    else Some(Array.tabulate(32)(i => Integer.parseInt(s.substring(2 * i, 2 * i + 2), 16).toByte))
}

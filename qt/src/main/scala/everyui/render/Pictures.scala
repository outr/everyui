package everyui.render

import everyui.file.HeldBytes
import everyui.network.{HttpCall, NetworkBackend}
import everyui.qt.{Abi, Host, Ids}

import scala.collection.mutable
/** The pictures nodes show, by the name the Qt layer knows each by: a file's path, read there; or, for one from the
  * network or a `data:` address, the address itself, its bytes handed to the layer, which keeps them decoded in its
  * cache (an SVG as its document). A picture asked for while it is on its way waits for it, once.
  *
  * What a node shows is decoded off the thread that draws (`eui_image_decode`: the layer's two threads), a file's as
  * it is shown (`shown`) and the network's as its bytes come, and handed back to that thread in the order the pictures
  * were asked for: decoding there held a launch 0.1 to 0.4 s (Voidcraft's). A `data:` address is decoded as it is
  * asked for, as it always was, and a file's size is read from its header at once (`load`), never waiting on a decode. */
private[render] object Pictures {
  private val waiting = mutable.Map.empty[String, List[String => Unit]]
  private val failed = mutable.Set.empty[String]
  // the addresses whose latest download was answered that the picture is not there (a 404 or a 410), each until it is
  // downloaded again
  private val missingAt = mutable.Set.empty[String]

  /** Whether the latest download of the picture asked for as `uri` was answered that it is not there: such a picture
    * is asked again only a few times (`everyui.image.PictureLoad`). */
  def notThere(uri: String): Boolean = missingAt.contains(Platform.address(uri))
  // the HTTP status each address's latest download was refused with, until it is downloaded again
  private val refusedAt = mutable.Map.empty[String, Int]

  /** The HTTP status the latest download of the picture asked for as `uri` was refused with, where it was. */
  def refusal(uri: String): Option[Int] = refusedAt.get(Platform.address(uri))
  // the decodes asked of the layer, by their request's number, and what waits for each picture, by its name
  private val decoding = mutable.LongMap.empty[String]
  private val decoded = mutable.Map.empty[String, List[Boolean => Unit]]
  private var listening = false

  /** `done` told the name the layer knows `uri`'s picture by, once it has it: at once for a file, once the bytes have
    * come from the network and been decoded; "" where it cannot be had. */
  def load(uri: String)(done: String => Unit): Unit = {
    val at = Platform.address(uri)
    if (at.startsWith("data:")) done(added(at, everyui.image.DataAddress(at).map(_._2)))
    else if (HeldBytes.is(at)) held(at, done)
    else if (at.startsWith("everyui-pdf:")) done(if (known(at)) at else "")   // (a PDF's page, kept by the layer: QtPdfDocument)
    else if (!at.startsWith("http://") && !at.startsWith("https://")) done(Host.file(at))
    else if (known(at)) done(at)
    else if (waiting.contains(at)) waiting(at) = done :: waiting(at)
    else {
      waiting(at) = List(done)
      missingAt -= at
      refusedAt -= at
      NetworkBackend.http(HttpCall("GET", at, binary = true, timeout = 30.0)).attempt.map { result =>
        val bytes = result.toOption.filter(r => r.status >= 200 && r.status < 300).flatMap(_.bytes)
        val gone = result.toOption.exists(r => r.status == 404 || r.status == 410)
        Host.after(0.0, () => {
          if (gone) missingAt += at
          result.toOption.map(_.status).filter(_ >= 400).foreach(s => refusedAt(at) = s)
          def told(name: String): Unit = {
            if (name.isEmpty && !failed.contains(at)) {
              failed += at
              Platform.log("image: " + everyui.log.Redact(at) + " could not be had (" +
                result.fold(_.toString, r => "status " + r.status) + ")")
            }
            waiting.remove(at).getOrElse(Nil).reverse.foreach(f => f(name))
          }
          bytes match {
            case Some(b) if b.nonEmpty => decode(at, b)(ok => told(if (ok) at else ""))
            case _ => told("")
          }
        })
      }.start()
    }
  }

  /** As `load`, for a node to show: a file's picture decoded off the thread that draws first (an SVG's drawn from its
    * document, at once, as it was); "" where there is none to show. */
  def shown(uri: String)(done: String => Unit): Unit = {
    val at = Platform.address(uri)
    if (at.startsWith("data:") || at.startsWith("everyui-pdf:") || HeldBytes.is(at) || at.startsWith("http://") ||
      at.startsWith("https://")) load(uri)(done)
    else {
      val path = Host.file(at)
      // (one that did not decode but has a size is still the layer's to read there, as it was; one that is no file, or no
      // picture, has failed)
      decode(path, Array.emptyByteArray)(ok => done(if (ok || size(path)._1 > 0.0) path else ""))
    }
  }

  // a picture held in memory (`Files.source`), decoded off the thread that draws as the network's are, and again where
  // the layer's cache has let it go
  private def held(at: String, done: String => Unit): Unit =
    if (known(at)) done(at)
    else HeldBytes(at) match {
      case Some((_, bytes)) if bytes.nonEmpty => decode(at, bytes) { ok =>
        // (released meanwhile: nothing kept of it)
        val still = HeldBytes(at).nonEmpty
        if (!still) forget(at)
        done(if (ok && still) at else "")
      }
      case _ => done("")
    }

  /** The layer's picture of `name` let go: its bytes are gone (`FileAccess.release`). A node showing it keeps its own. */
  def forget(name: String): Unit = {
    Abi.eui_image_add(name, Array.emptyByteArray)
    ()
  }

  /** The name a run of words has its picture at `uri` by, asked for as the run is set: one held in memory decoded at
    * once, one from the network drawn among the words as it comes (the layer sees to it). One the layer has is not
    * decoded again, as the words of an answer streaming in are given again at each token. */
  def inWords(uri: String): String =
    if (HeldBytes.is(uri)) { if (known(uri)) uri else added(uri, HeldBytes(uri).map(_._2)) }
    else if (uri.startsWith("data:")) { if (known(uri)) uri else added(uri, everyui.image.DataAddress(uri).map(_._2)) }
    else {
      load(uri)(_ => ())
      Host.file(uri)
    }

  // `name`'s picture decoded by the layer's threads, from its file (`bytes` empty) or its bytes: `done` told whether it
  // was, once it is handed over, the pictures asked for one after another handed over in that order; asked again while
  // on its way, told with the first
  private def decode(name: String, bytes: Array[Byte])(done: Boolean => Unit): Unit = {
    if (!listening) {
      listening = true
      Host.onWindow(Ids.Picture, (ticket, ok, _) => decoding.remove(ticket.toLong).foreach { n =>
        decoded.remove(n).getOrElse(Nil).reverse.foreach(f => f(ok != 0.0))
      })
    }
    if (decoded.contains(name)) decoded(name) = done :: decoded(name)
    else {
      val ticket = Abi.eui_image_decode(name, bytes)
      // (an SVG's file, drawn from its document as it is shown: there or not)
      if (ticket == 0L) done(new java.io.File(name).isFile)
      else {
        decoding(ticket) = name
        decoded(name) = List(done)
      }
    }
  }

  /** The picture's natural size, (0, 0) where it has none to give. */
  def size(name: String): (Double, Double) = {
    val out = new Array[Double](2)
    if (Abi.eui_image_size(name, out) != 0) (0.0, 0.0) else (out(0), out(1))
  }

  /** The layer's cache of decoded pictures, in kB: its budget as the layer starts (everyui_qt.cpp's `images`). */
  val budgetKb: Double = 192.0 * 1024.0

  /** The layer's cache of decoded pictures cut down, as memory is short: to a quarter of its budget at a moderate
    * pressure, a sixteenth at a critical one, the pictures wanted longest ago let go first; then its budget as it was.
    * A node showing a picture keeps its own copy; a picture let go is decoded again as it is next asked for (one from
    * the network fetched again). A picture inside a text run that came from the network is drawn from the cache, so a
    * run whose picture was let go shows its space empty until it is set again. */
  def trim(level: everyui.MemoryPressure): Unit = {
    val entries = new Array[Int](1)
    Abi.eui_image_cache(entries, if (level == everyui.MemoryPressure.Critical) budgetKb / 16.0 else budgetKb / 4.0)
    Abi.eui_image_cache(entries, budgetKb)
  }

  private def known(name: String): Boolean = {
    Abi.eui_image_size(name, new Array[Double](2)) == 0
  }

  // the bytes handed to the layer under `name`: the name, or "" where they are no picture it decodes
  private def added(name: String, bytes: Option[Array[Byte]]): String = bytes match {
    case Some(b) if b.nonEmpty =>
      val ok = Abi.eui_image_add(name, b) == 0
      if (ok) name else ""
    case _ => ""
  }
}

package everyui.render

import everyui.network.{HttpCall, NetworkBackend}
import everyui.qt.{Abi, Host}

import scala.collection.mutable
import scala.scalanative.unsafe.*
import scala.scalanative.unsigned.*

/** The pictures nodes show, by the name the Qt layer knows each by: a file's path, read there; or, for one from the
  * network or a `data:` address, the address itself, its bytes handed to the layer (`eui_image_add`, which decodes them
  * once and keeps them in its cache, an SVG as its document). A picture asked for while it is on its way waits for it,
  * once. */
private[render] object Pictures {
  private val waiting = mutable.Map.empty[String, List[String => Unit]]
  private val failed = mutable.Set.empty[String]

  /** `done` told the name the layer knows `uri`'s picture by, once it has it: at once for a file, once the bytes have
    * come from the network; "" where it cannot be had. */
  def load(uri: String)(done: String => Unit): Unit = {
    val at = Platform.address(uri)
    if (at.startsWith("data:")) done(added(at, everyui.image.DataAddress(at).map(_._2)))
    else if (!at.startsWith("http://") && !at.startsWith("https://")) done(Host.file(at))
    else if (known(at)) done(at)
    else if (waiting.contains(at)) waiting(at) = done :: waiting(at)
    else {
      waiting(at) = List(done)
      NetworkBackend.http(HttpCall("GET", at, binary = true, timeout = 30.0)).attempt.map { result =>
        val bytes = result.toOption.filter(r => r.status >= 200 && r.status < 300).flatMap(_.bytes)
        Host.after(0.0, () => {
          val name = bytes.map(b => added(at, Some(b))).getOrElse("")
          if (name.isEmpty && !failed.contains(at)) {
            failed += at
            Platform.log("image: " + everyui.log.Redact(at) + " could not be had (" +
              result.fold(_.toString, r => "status " + r.status) + ")")
          }
          waiting.remove(at).getOrElse(Nil).reverse.foreach(f => f(name))
        })
      }.start()
    }
  }

  /** The picture's natural size, (0, 0) where it has none to give. */
  def size(name: String): (Double, Double) = {
    val out = stackalloc[CDouble](2)
    if (Host.str(name)(n => Abi.eui_image_size(n, out, out + 1)) != 0) (0.0, 0.0) else (out(0), out(1))
  }

  private def known(name: String): Boolean = {
    val out = stackalloc[CDouble](2)
    Host.str(name)(n => Abi.eui_image_size(n, out, out + 1)) == 0
  }

  // the bytes handed to the layer under `name`: the name, or "" where they are no picture it decodes
  private def added(name: String, bytes: Option[Array[Byte]]): String = bytes match {
    case Some(b) if b.nonEmpty =>
      val ok = Host.str(name)(n => Abi.eui_image_add(n, b.at(0), b.length.toCSize)) == 0
      if (ok) name else ""
    case _ => ""
  }
}

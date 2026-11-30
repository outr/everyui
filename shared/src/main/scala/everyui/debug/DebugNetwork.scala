package everyui.debug

import everyui.log.NetworkTrace

/** `Debug`'s network (`DebugCategory.Network`), through EveryUI's network module (`everyui.network.Network`, Spice
  * where it runs): each request as it settles, with its method and address (its query left off), status, time and the
  * bytes sent and heard; each socket as it opens (with how long it took) and closes; and each window, a socket's
  * frames sent and heard with their bytes and the largest. A body or a frame `Debug.largeBytes` or larger is said under
  * memory too, where memory is on. A log's own endpoint (`Network.unobserved`, `RemoteLog`'s) is not said, whose send
  * would be said and sent again. An app that talks to its server some other way is not seen. */
object DebugNetwork {
  private[debug] def start(): Unit = {
    NetworkTrace.largeBytes = Debug.largeBytes
    NetworkTrace.heard = (reason: String, owner: String, fields: List[(String, String)]) =>
      Debug.say(DebugCategory.Network, reason, owner, fields)
    NetworkTrace.large = (kind: String, bytes: Double, owner: String, why: String) =>
      Debug.large(kind, bytes, owner, why)
    NetworkTrace.on = true
  }

  private[debug] def stop(): Unit = {
    NetworkTrace.on = false
    NetworkTrace.forget()
    NetworkTrace.heard = (_: String, _: String, _: List[(String, String)]) => ()
    NetworkTrace.large = (_: String, _: Double, _: String, _: String) => ()
  }

  /** Each socket's window. */
  private[debug] def report(seconds: Double): Unit = {
    NetworkTrace.largeBytes = Debug.largeBytes
    NetworkTrace.report()
  }
}

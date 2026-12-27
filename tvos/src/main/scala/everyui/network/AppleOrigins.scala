package everyui.network

import everyui.tvos.{uiMediaPlays, uiPinBegin, uiPinEnd, uiPinHooks, uiPinOrigin, uiPinRenewed}

/** What the Swift runtime asks of `Network.origins` (swift/runtime/UniversalRuntime.swift's Pins) before each request,
  * socket, picture and part of a video: whether an address is on one, its headers as they are now, and its `refreshed`
  * after a 401. All of it on the main thread, where alone the program runs. Lent the runtime with the first
  * `Network.origins`. */
object AppleOrigins {
  private var lent = false
  // the origins as the runtime was last told them
  private var told: List[(String, PinnedOrigin)] = Nil

  def lend(): Unit = if (!lent) {
    lent = true
    // the player (VLC) sends no Authorization and has no word on a certificate: what it plays of a pinned origin comes
    // through a relay in the app (RelayRuntime.swift), which there is where the app was built with VLCKit
    PinnedOrigins.app.heldMedia = uiMediaPlays()
    uiPinHooks(PinnedOrigin.patience, (url: String) => at(url), (address: String) => headers(address),
      (address: String, ticket: Int) => renew(address, ticket))
  }

  // the address of the origin `url` is on, "" for none; the runtime is told the origins first where they were set again
  private def at(url: String): String = {
    val now = PinnedOrigins.app.entries
    if (now ne told) {
      told = now
      uiPinBegin()
      now.foreach(e => uiPinOrigin(e._1, OriginAddress.literal(e._1).getOrElse(""), e._2.keys, e._2.strict))
      uiPinEnd()
    }
    PinnedOrigins.app.address(url).getOrElse("")
  }

  private def origin(address: String): Option[PinnedOrigin] = told.find(e => e._1 == address).map(e => e._2)

  // None where the app's own function failed: of its exception nothing is told, as its words may hold what was read
  private def headers(address: String): Option[List[String]] =
    try origin(address).map(o => flat(o.headers()))
    catch { case _: Throwable => None }

  private def renew(address: String, ticket: Int): Unit =
    try origin(address) match {
      case Some(o) => o.refreshed(answer => renewed(ticket, answer))
      case None => renewed(ticket, None)
    }
    catch { case _: Throwable => renewed(ticket, None) }

  private def renewed(ticket: Int, answer: Option[List[(String, String)]]): Unit = answer match {
    case Some(fresh) => uiPinRenewed(ticket, true, flat(fresh))
    case None => uiPinRenewed(ticket, false, Nil)
  }

  // name and value in turn, with EveryUI's User-Agent where none is named
  private def flat(pairs: List[(String, String)]): List[String] = {
    val named = pairs.exists(h => h._1.toLowerCase == "user-agent")
    val all = if (named) pairs else pairs :+ ("User-Agent" -> UserAgent())
    all.flatMap(h => List(h._1, h._2))
  }
}

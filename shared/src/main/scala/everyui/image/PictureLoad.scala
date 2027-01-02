package everyui.image

import everyui.component.Component
import everyui.network.{OriginRefusal, PinnedOrigins}
import everyui.render.Platform
import reactify.{Val, Var}
import reactify.reaction.Reaction

/** A picture asked for by its address for `owner` (an avatar, a picture view), handed to `came` once it has loaded, and
  * asked for again by itself where it failed: a phone back on the network, a server that was restarting, a picture
  * that timed out in a burst. Never asked again once it has loaded.
  *
  * A failure is asked again after a wait that grows (`PictureLoad.waits`: 2, 5, 15, 30 and 60 s, then every
  * `PictureLoad.steady`), and at once as the network comes back (`Platform.online`), as the app comes back to the
  * front (`Platform.onResume`) and as the app says its server is back (`PictureLoad.again`), each of which starts the
  * waits over. Only while `owner` is on the screen (`isActive`): one at rest (a tab not in front, a screen kept for
  * Back, the window away) or taken off the screen asks for nothing, and asks at once as it is shown again where a try
  * fell due, the network came back or the app came back to the front meanwhile. One the platform says is not there
  * (`PictureLoad.missing`: a 404 or 410, no such file) is asked again `PictureLoad.missingRetries` times more, then
  * given up until its address changes or the app comes back to the front. A new address starts afresh, and nothing
  * more is asked once `owner` is disposed of.
  *
  * The address is asked for as it is, with nothing added to it: each try is a new load by the platform's own loader,
  * none of which keeps a failure (CONSUMING.md, under the pictures each platform draws). Nothing that lives on holds
  * `owner` but a wait under way (at most `steady`) and, while it is on the screen, the list of those to ask again. */
class PictureLoad(owner: Component, came: Image => Unit) {
  private val loadedNow: Var[Boolean] = owner.own(Var(false))
  private val failedNow: Var[Boolean] = owner.own(Var(false))

  /** Whether the picture asked for last has loaded (and has been handed to `came`). */
  val loaded: Val[Boolean] = loadedNow
  /** Whether the latest try at the picture asked for last failed, so no picture of it is shown: false again as it is
    * asked for anew, and once a try loads it. */
  val failed: Val[Boolean] = failedNow

  // the address asked for ("" none) and as the platform is handed it (`Image.address`)
  private var asked = ""
  private var uri = ""
  // the number of the latest try: an answer to an older one (another address's, or one superseded) is not heard
  private var attempt = 0
  private var inFlight = false
  // the failures in a row since the waits last started over, and those the platform said were sure (`missing`)
  private var failures = 0
  private var sure = 0
  private var givenUp = false
  // the number of the wait that counts: one since called off does nothing
  private var timer = 0
  // a try owed for as it is shown again: one fell due while it was not
  private var owed = false
  // the network's comings back and the app's returns to the front as they were at the latest try
  private var seenBacks = 0
  private var seenResumes = 0
  private var ended = false
  // the reaction on `owner.isActive`, while a failure is waiting
  private var watching: Reaction[Boolean] = null

  owner.onDispose(() => stop())

  /** The picture at `source` asked for (a site-absolute path, a relative path to the app's own file, an address with a
    * scheme, as `Image(source)` takes): "" asks for none. The same address again changes nothing; another starts
    * afresh, and an answer still coming for the one before is not heard. */
  def load(source: String): Unit = if (!ended && source != asked) {
    asked = source
    attempt += 1
    timer += 1
    inFlight = false
    failures = 0
    sure = 0
    givenUp = false
    owed = false
    settle()
    loadedNow @= false
    failedNow @= false
    if (source.nonEmpty) {
      uri = Image.address(source)
      ask()
    }
    else uri = ""
  }

  /** The address being asked for, as `load` was given it ("" none). */
  def source: String = asked

  // a try at it now
  private def ask(): Unit = {
    attempt += 1
    val n = attempt
    inFlight = true
    owed = false
    seenBacks = PictureLoad.backs
    seenResumes = PictureLoad.resumes
    PictureLoad.forget(uri)
    PictureLoad.loader(uri, (w, h) => answered(n, w, h))
  }

  private def answered(n: Int, w: Double, h: Double): Unit = if (!ended && n == attempt) {
    inFlight = false
    if (w > 0.0 && h > 0.0) {
      settle()
      failedNow @= false
      came(new Image(uri, w, h))
      loadedNow @= true
    }
    else {
      failures += 1
      if (PictureLoad.isMissing(uri)) {
        sure += 1
        if (sure > PictureLoad.missingRetries) givenUp = true
      }
      failedNow @= true
      PictureLoad.listen()
      watch()
      if (owner.isActive.get) PictureLoad.list(this)
      if (!givenUp) retryIn(PictureLoad.waitAfter(failures))
    }
  }

  // the next try in `seconds`, where it is shown then, else as it is shown again
  private def retryIn(seconds: Double): Unit = {
    timer += 1
    val t = timer
    PictureLoad.after(seconds, () => if (!ended && t == timer && !inFlight) {
      if (owner.isActive.get) ask() else owed = true
    })
  }

  /** Asked again now, the waits starting over: the network back or the app's word that its server is back, or the app
    * at the front again (`fresh`, which gives one found missing another round). One with a try under way waits for
    * it, the waits after it starting over. */
  private[image] def nudge(fresh: Boolean): Unit = if (!ended && failedNow.get) {
    seenBacks = PictureLoad.backs
    seenResumes = PictureLoad.resumes
    if (fresh) {
      sure = 0
      givenUp = false
    }
    if (!givenUp) {
      failures = 0
      if (!inFlight) {
        timer += 1
        if (owner.isActive.get) ask() else owed = true
      }
    }
  }

  // on the screen again (on the list of those asked again, and what it missed caught up on a turn later), or off it
  // (off the list)
  private def woke(on: Boolean): Unit =
    if (!on) PictureLoad.unlist(this)
    else if (!ended && failedNow.get) {
      PictureLoad.list(this)
      Platform.later(() => caughtUp())
    }

  // a try now where one fell due, the network came back or the app came back to the front while it was not on the
  // screen: a turn after it is shown again, so the app's return, said to each that follows it in turn, is one try
  // however the window's return and this one's are ordered
  private def caughtUp(): Unit = if (!ended && failedNow.get && !inFlight && owner.isActive.get) {
    if (PictureLoad.resumes != seenResumes) nudge(true)
    else if (PictureLoad.backs != seenBacks) nudge(false)
    else if (owed && !givenUp) {
      timer += 1
      ask()
    }
  }

  private def watch(): Unit = if (watching == null) watching = owner.isActive.attach(on => woke(on))

  // nothing waiting any more: off the list of failures, and no longer following `owner`
  private def settle(): Unit = {
    PictureLoad.unlist(this)
    if (watching != null) {
      owner.isActive.reactions -= watching
      watching = null
    }
  }

  private def stop(): Unit = if (!ended) {
    ended = true
    timer += 1
    attempt += 1
    settle()
  }
}

object PictureLoad {
  /** How long a failed picture waits before each of its first tries again, in seconds; then `steady` between each. */
  val waits: List[Double] = List(2.0, 5.0, 15.0, 30.0, 60.0)

  /** How long a failed picture waits between tries once `waits` are used up: five minutes. */
  val steady: Double = 300.0

  /** How many more times a picture the platform says is not there (`missing`) is asked for before it is given up until
    * its address changes or the app comes back to the front. */
  val missingRetries: Int = 3

  /** The wait before the try after `failures` failures in a row. */
  def waitAfter(failures: Int): Double = waits.drop(failures - 1).headOption.getOrElse(steady)

  /** Every picture that failed asked for again now, its waits starting over: what the app calls as it knows its server
    * is back (its socket connected again), which the network's coming back does not always say. One not on the screen
    * asks as it is shown again; one found missing stays given up. */
  def again(): Unit = nudgeAll(false)

  /** Said by a backend, before it answers a load of `uri` (the address it was handed) with no picture: the answer is
    * sure, the picture is not there (an HTTP 404 or 410, no such file), so it is asked again only `missingRetries`
    * times more. A backend that cannot tell (a browser's `<img>`, a Roku's Poster) says nothing, and each failure is
    * taken as one that may pass. On the thread that draws. */
  def missing(uri: String): Unit = if (uri.nonEmpty) gone = gone + (uri -> true)

  /** Said by a backend that can tell, before it answers a load of `uri` with no picture: the HTTP status the server
    * refused it with (403, 429, 500), for what reports it (`everyui.map.MapView.tileFailed`). A browser's `<img>` and a
    * Roku's Poster say none. On the thread that draws. */
  def refused(uri: String, status: Int): Unit =
    if (uri.nonEmpty && status >= 400) refusals = refusals + (uri -> status)

  /** The HTTP status the latest load of `uri` was refused with, where the platform told it (`refused`). */
  def statusOf(uri: String): Option[Int] = refusals.get(uri)

  /** What loads a picture, `(address, (width, height))`, 0 by 0 for none: the platform's own loader. A spec stands one
    * in. */
  private[everyui] var loader: (String, (Double, Double) => Unit) => Unit = (uri, done) => ask(uri, done)

  /** The picture at `uri` asked of the platform, but for one on an origin held to a key (`Network.origins`) where the
    * platform cannot hold it to one: that fails, and is not asked for. */
  private[everyui] def ask(uri: String, done: (Double, Double) => Unit): Unit =
    if (PinnedOrigins.app.unpinnable(uri)) {
      refusedAs(uri, OriginRefusal.RefusedUnpinned)
      Platform.log("images: " + PinnedOrigins.app.address(uri).getOrElse("") + " cannot be pinned here: not asked for")
      done(0.0, 0.0)
    }
    else Platform.loadImage(uri, done)

  /** Said by a backend, before it answers a load of `uri` with no picture: why one on an origin held to a key was
    * refused. On the thread that draws. */
  def refusedAs(uri: String, why: OriginRefusal): Unit = if (uri.nonEmpty) reasons = reasons + (uri -> why)

  /** Why the latest load of `uri`, on one of `Network.origins`, was refused: a wrong key, a redirect, the server's
    * status. None where it was not, or the server could not be reached. */
  def whyOf(uri: String): Option[OriginRefusal] = reasons.get(uri)
  /** What waits before a try, `(seconds, f)`: the platform's timer. A spec stands one in. */
  private[everyui] var after: (Double, () => Unit) => Unit = (seconds, f) => Platform.after(seconds, f)

  // the addresses said to be missing, each until it is asked for again
  private var gone: Map[String, Boolean] = Map.empty
  // and the statuses others were refused with, each until it is asked for again
  private var refusals: Map[String, Int] = Map.empty
  // and why those on an origin held to a key were
  private var reasons: Map[String, OriginRefusal] = Map.empty
  // what else asks again for what failed as pictures do (a map's tiles), told as they are (`follow`)
  private var followers: List[Boolean => Unit] = Nil
  // the loads on the screen whose latest try failed, and whether the network and the app's return are followed yet
  private var failing: List[PictureLoad] = Nil
  private var listening = false
  /** How many times the network has come back (or the app said its server is back), and the app come back to the
    * front, since the first failure: what a load not on the screen then compares as it is shown again. */
  private[image] var backs: Int = 0
  private[image] var resumes: Int = 0

  private[everyui] def isMissing(uri: String): Boolean = gone.contains(uri)
  private[everyui] def forget(uri: String): Unit = {
    if (gone.contains(uri)) gone = gone - uri
    if (refusals.contains(uri)) refusals = refusals - uri
    if (reasons.contains(uri)) reasons = reasons - uri
  }

  /** `f` told each time failed pictures are to be asked for again now, until what this returns is called: with false as
    * the network or the app's server is back, with true as the app is at the front again (one given up may be tried
    * afresh). For what keeps many pictures of its own and asks for them in its own order (a map's tiles). */
  private[everyui] def follow(f: Boolean => Unit): () => Unit = {
    listen()
    followers = f :: followers
    () => followers = followers.filterNot(_ eq f)
  }

  private[image] def list(p: PictureLoad): Unit = if (!failing.exists(_ eq p)) failing = p :: failing

  private[image] def unlist(p: PictureLoad): Unit = if (failing.exists(_ eq p)) failing = failing.filterNot(_ eq p)

  /** How many loads on the screen are waiting on a failed picture now. */
  private[everyui] def failingCount: Int = failing.size

  /** The network and the app's return to the front followed, from the first failure on. */
  private[image] def listen(): Unit = if (!listening) {
    listening = true
    Platform.online.attach(on => if (on) nudgeAll(false))
    everyui.app.AppFront.onResume(() => nudgeAll(true))
  }

  private def nudgeAll(fresh: Boolean): Unit = {
    if (fresh) resumes += 1 else backs += 1
    failing.foreach(p => p.nudge(fresh))
    followers.foreach(f => f(fresh))
  }
}

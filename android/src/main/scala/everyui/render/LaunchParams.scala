package everyui.render

/** What an intent the app's activity is given says to the app, apart from Android's classes so that it is checked on
  * the JVM (LaunchParamsSpec): its parameters, which `Platform.launchArg` reads and `Platform.onLaunch` hears, the
  * same for the launch the app started with and for one that reaches it running (`onNewIntent`, or an activity made
  * anew in the running process); the path a plain launch goes to; whether an activity made anew was launched or only
  * brought back; and where a process started again for an activity Android kept starts the app. */
private[everyui] object LaunchParams {
  /** The parameter an intent's data (its URI: `am start -d`, a link the app opens) is read as, where no extra of that
    * name says otherwise. */
  val dataKey: String = "data"

  /** Intent.FLAG_ACTIVITY_LAUNCHED_FROM_HISTORY, as the framework numbers it: an activity brought back from the
    * recent apps with the intent it was first launched with. */
  val fromHistory: Int = 0x00100000

  /** The extra that seals an intent as EveryUI's own (`LaunchSeal`), which nothing past the activity sees. */
  val sealKey: String = "everyui.seal"

  /** Whether an extra is EveryUI's own word: a notification's, a widget's, a tile's. */
  def ours(name: String): Boolean = name.startsWith("everyui.")

  /** The extras of an intent that the activity never reads: its seal, and where it was not `trusted` (sealed by this
    * installation) every one of EveryUI's own words. The rest are the launch's, whoever made it. */
  def dropped(names: Set[String], trusted: Boolean): Set[String] =
    names.filter(n => n == sealKey || (!trusted && ours(n)))

  /** The parameters that count: those `counts` (`Platform.launchWords`) says do, and EveryUI's own words, sealed as they
    * are, with the path one of its own taps goes to. */
  def counted(params: Map[String, String], counts: String => Boolean): Map[String, String] = {
    val own = params.keys.exists(ours)
    params.filter(p => ours(p._1) || (own && p._1 == "path") || counts(p._1))
  }

  /** An intent's parameters: each extra that is text (a String or any CharSequence), a number, a Boolean or a Char,
    * as text (`am start --es`, `--ei`, `--ez`), and its data under `dataKey` where it has any and no extra is named
    * so. Anything else an extra holds (a Bundle, an array, a Parcelable) is EveryUI's or the system's, and left out. */
  def of(extras: Map[String, Any], data: Option[String]): Map[String, String] = {
    val read = extras.toList.flatMap { e =>
      val text: Option[String] = e._2 match {
        case s: String => Some(s)
        case c: CharSequence => Some(c.toString)
        case b: java.lang.Boolean => Some(b.toString)
        case n: java.lang.Number => Some(n.toString)
        case c: java.lang.Character => Some(c.toString)
        case _ => None
      }
      text.map(t => e._1 -> t)
    }.toMap
    data.filter(d => d.nonEmpty && !read.contains(dataKey)).fold(read)(d => read + (dataKey -> d))
  }

  /** Whether an activity made anew in a process whose app is already running was launched (a notification tapped, an
    * intent sent), and so is told as a running app is told of one (`onNewIntent`): not where it is made again from its
    * saved state (`restored`: Android took it away and the person came back), nor brought back from the recent apps
    * (`fromHistory` among its `flags`), whose intent is the one it was first launched with and was told then. */
  def fresh(restored: Boolean, flags: Int): Boolean = !restored && (flags & fromHistory) == 0

  /** The path a launch of the running app goes to, as a cold launch starts at it (`Host.path`): its "path" where it
    * has one and is no tap of EveryUI's own (a push's, a notice's, a widget's, an ongoing notice's, each of which goes
    * to its path itself) or of a notification the system showed for Firebase (keys from "everyui.", "google." and
    * "gcm."). */
  def path(params: Map[String, String]): Option[String] =
    params.get("path").filter(_.nonEmpty).filter(_ => !ownTap(params))

  // a tap of EveryUI's own, or of a notification the system showed for Firebase
  private def ownTap(params: Map[String, String]): Boolean = params.keys.exists(k => k.startsWith("everyui.") ||
    k.startsWith("google.") || k.startsWith("gcm."))

  /** Whether an activity being made waits to run the app until Android has handed over what it was started for: made
    * again from its saved state (`restored`) in a process that has not run the app. Android makes it with the intent it
    * was first launched with, whatever starts it now, and hands over the new one (`onNewIntent`) after `onStart` and
    * before `onResume`, in the same turn of the main thread; none comes where it is only returned to. */
  def waits(restored: Boolean, running: Boolean): Boolean = restored && !running

  /** Whether a launch says where the app is to be: a path, whoever's tap it is, or a link (`link`, its intent's data),
    * which the app reads as `launchArg("data")`. The launcher's icon says neither. */
  def places(params: Map[String, String], link: Option[String]): Boolean =
    params.get("path").exists(_.nonEmpty) || (link.exists(_.nonEmpty) && !ownTap(params))

  /** Of the launches handed to an activity that waited (`waits`), oldest first, each whether it `places` the app: the one
    * the app starts afresh at, the last that does, or -1 to go on from where the last run was. */
  def startsAt(launches: List[Boolean]): Int = launches.lastIndexOf(true)
}

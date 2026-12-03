package everyui.network

/** What EveryUI's network client says it is, its User-Agent: `<App>/<version> EveryUI/<version> (<system>)`, as
  * `Voidcraft/1.4.0 EveryUI/0.1.80 (Linux; Qt 6.12.0)`. The app names itself once as it starts (`name`), and the
  * backend says what it runs on (`runsOn`: the system and the toolkit); an app that wants another agent altogether says
  * it whole (`set`). Sent with every request and socket of `Network` and `NetworkBackend` where the client lets a
  * request say its own (the JVM's, Qt's libcurl, Android's OkHttp), in place of the client's own (`Java-http-client`,
  * none at all, `okhttp`); a request with a User-Agent of its own keeps it. A browser always sends its own. */
object UserAgent {
  private var app = ""
  private var system = ""
  private var whole = ""

  /** The app at the front of the agent: `name`/`version` (`Voidcraft`, `1.4.0`). */
  def name(name: String, version: String): Unit = app = if (version.isEmpty) name else name + "/" + version

  /** Whether the app has named itself (`name`): a backend names it by its title, and by its build where the launch says
    * one (`--build=`), where it has not. */
  def named: Boolean = app.nonEmpty

  /** The whole agent, in place of EveryUI's; "" for EveryUI's again. */
  def set(agent: String): Unit = whole = agent

  /** What the app runs on, said by the backend as it starts (`Linux; Qt 6.12.0`). */
  def runsOn(what: String): Unit = system = what

  /** The agent now. */
  def apply(): String =
    if (whole.nonEmpty) whole
    else (if (app.nonEmpty) app + " " else "") + "EveryUI/" + everyui.EveryUIRelease.version +
      (if (system.nonEmpty) " (" + system + ")" else "")
}

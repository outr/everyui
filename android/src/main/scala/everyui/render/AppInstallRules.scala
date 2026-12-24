package everyui.render

import everyui.update.UpdateFailure

/** What `Platform.installApp` decides ([[AppInstaller]]), apart from Android's classes so that it is checked on the JVM
  * (AppInstallRulesSpec): whether a file may be handed to the system, what is said where it may not, and whether what
  * the system asks to have shown is its own question. */
private[render] object AppInstallRules {
  /** The actions of the system's question before it installs (PackageInstallerSession): CONFIRM_PERMISSIONS up to
    * Android 9, CONFIRM_INSTALL since. */
  val questions: Set[String] = Set("android.content.pm.action.CONFIRM_INSTALL",
    "android.content.pm.action.CONFIRM_PERMISSIONS")

  /** Why `offered` is not to be installed over `installed`, as an update's rules have it (`SelfUpdateRules.refused`), but
    * that the same version may go in again, as it always might here. */
  def refused(installed: UpdateFacts, offered: Option[UpdateFacts], sdk: Int): Option[UpdateFailure] =
    SelfUpdateRules.refused(installed.copy(code = installed.code - 1L), offered, sdk)

  /** What the viewer is told of it. */
  def words(why: UpdateFailure): String = why match {
    case UpdateFailure.NotAnApp => "The download is not an app that can be installed."
    case UpdateFailure.OtherApp => "The download is another app, not an update of this one."
    case UpdateFailure.OtherSigner => "The download was not signed by the makers of this app."
    case UpdateFailure.NotNewer => "The download is older than the version installed."
    case UpdateFailure.InstallIncompatible => "The update needs a newer version of Android."
    case _ => "The update could not be installed."
  }

  /** What the viewer is told where `t` stopped it. Its own message is not: it may hold the address. */
  def trouble(t: Throwable): String = t match {
    case _: java.net.UnknownHostException | _: java.net.ConnectException | _: java.net.NoRouteToHostException =>
      "The update failed: the server could not be reached."
    case _: java.net.SocketTimeoutException => "The update failed: the server took too long to answer."
    case _: javax.net.ssl.SSLException => "The update failed: no secure connection to the server."
    case _ => "The update failed: " + t.getClass.getSimpleName
  }

  /** Whether `url` is fetched with nothing to keep others from reading it, or putting another file in its place. */
  def open(url: String): Boolean = url.trim.toLowerCase.startsWith("http:")

  /** Whether an intent the system's answer holds is its own question, to be shown: it names the package it is for
    * (`pkg`, which every Android's does), that is not this app (`self`), whose screens no other app may open, and it is
    * one that came with the device (`system`). None is a package Android does not let this app see (Android 11 and
    * later), which is taken where the action is the question's. */
  def asks(self: String, pkg: Option[String], system: Option[Boolean], action: String): Boolean =
    pkg.exists(p => p.nonEmpty && p != self) && system.getOrElse(questions.contains(action))
}

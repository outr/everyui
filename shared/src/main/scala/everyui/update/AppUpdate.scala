package everyui.update

/** A newer build of the app for it to install over itself (`SelfUpdate.offer`): where its APK comes from, its `size` in
  * bytes and its SHA-256 in hexadecimal, both as the app's own server says them, `when` to install it, and whether to
  * download it only over a network that is not metered (`unmetered`: Wi-Fi, for most). */
case class AppUpdate(source: UpdateSource, size: Long, sha256: String, when: UpdateWhen = UpdateWhen.WhenUnused,
                     unmetered: Boolean = false) {
  /** Its SHA-256 as it is compared: lower case, with nothing round it. */
  def hash: String = sha256.trim.toLowerCase

  /** What is wrong with it before anything is fetched, or None. */
  def problem: Option[UpdateFailure] =
    if (size <= 0L) Some(UpdateFailure.WrongSize)
    else if (hash.length != 64 || !hash.forall(c => (c >= '0' && c <= '9') || (c >= 'a' && c <= 'f')))
      Some(UpdateFailure.WrongHash)
    else source match {
      case UpdateSource.FromAddress(url, _) =>
        if (AppUpdate.secure(url)) None else Some(UpdateFailure.InsecureAddress)
      case UpdateSource.FromPath(path) => if (path.isEmpty) Some(UpdateFailure.FileUnreadable) else None
    }
}

object AppUpdate {
  /** Whether a file may be fetched from `url`: over https, or over http from this device itself (a test's server). One
    * with a user and password in it may not: they belong in a header, which is kept sealed. */
  def secure(url: String): Boolean = {
    val at = url.indexOf("://")
    if (at < 0) false
    else {
      val scheme = url.substring(0, at).toLowerCase
      val host = hostOf(url)
      if (host.isEmpty || host.contains("@") || host.contains("\\") || host.contains(" ")) false
      else scheme == "https" || (scheme == "http" && loopback(host))
    }
  }

  // what is between the scheme and the path: the host and its port, and a user where there is one
  private def hostOf(url: String): String = {
    val rest = url.substring(url.indexOf("://") + 3)
    var end = 0
    while (end < rest.length && !"/?#".contains(rest.charAt(end).toString)) end += 1
    rest.substring(0, end)
  }

  private def loopback(host: String): Boolean =
    List("localhost", "127.0.0.1", "[::1]").exists(l => host == l || host.startsWith(l + ":"))
}

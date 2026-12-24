package everyui.render

import everyui.update.{AppUpdate, UpdateFailure}

/** What an app that updates itself decides (`SelfUpdateAccess`), apart from Android's classes so that it is checked on the
  * JVM (SelfUpdateRulesSpec): whether a store has the say over it, whether a file is an update of it, what a server's
  * answer means, what Android's means, and whether Android may install it with no question asked. */
private[render] object SelfUpdateRules {
  /** Stores by their packages: one of these as the installer of record, and the app is its to update. */
  val stores: Set[String] = Set("com.android.vending", "com.google.android.feedback", "com.amazon.venezia",
    "com.sec.android.app.samsungapps", "com.huawei.appmarket", "com.hihonor.appmarket", "com.xiaomi.market",
    "com.xiaomi.mipicks", "com.oppo.market", "com.heytap.market", "com.bbk.appstore", "com.vivo.appstore",
    "com.lenovo.leos.appstore", "com.tencent.android.qqdownloader", "com.epicgames.portal", "com.uptodown",
    "com.aurora.store", "org.fdroid.fdroid", "org.fdroid.basic", "cm.aptoide.pt", "com.apkpure.aegon",
    "com.machiav3lli.fdroid", "com.looker.droidify", "app.accrescent.client")

  /** PackageInstaller.PACKAGE_SOURCE_STORE: the installer said it is a store (Android 13). */
  val storeSource: Int = 2

  /** The store the app is left to, if any: the app that owns its updates (Android 14), where that is not itself; an
    * installer of record that is a known store, or that said it is one as it installed it. Installed by adb (none, or
    * the shell), by the system's installer from a downloaded file, or by itself, it is nobody's. */
  def store(self: String, installer: Option[String], owner: Option[String], source: Int): Option[String] =
    owner.filter(o => o.nonEmpty && o != self).orElse(
      installer.filter(i => i.nonEmpty && i != self && (stores.contains(i) || source == storeSource)))

  /** Whether `offered` is signed as `installed` is: by the same certificates, or, each signed by one, by a newer one
    * that proves it took over from the installed one's. A file signed by an older key than the installed one's is not,
    * though Android may let it be: a key is changed because the old one is no longer trusted. Neither is one whose
    * signers could not be read. */
  def sameSigner(installed: UpdateSigners, offered: UpdateSigners): Boolean =
    if (installed.now.isEmpty || offered.now.isEmpty) false
    else if (installed.now == offered.now) true
    else installed.now.size == 1 && offered.now.size == 1 && offered.before.contains(installed.now.head)

  /** Why `offered` (None where Android could not read the file as an app) is no update of `installed` on a device of
    * Android `sdk`, or None where it is one. */
  def refused(installed: UpdateFacts, offered: Option[UpdateFacts], sdk: Int): Option[UpdateFailure] = offered match {
    case None => Some(UpdateFailure.NotAnApp)
    case Some(o) =>
      if (o.pkg != installed.pkg) Some(UpdateFailure.OtherApp)
      else if (!sameSigner(installed.signers, o.signers)) Some(UpdateFailure.OtherSigner)
      else if (o.code <= installed.code) Some(UpdateFailure.NotNewer)
      else if (o.minSdk > sdk) Some(UpdateFailure.InstallIncompatible)
      else None
  }

  /** The least Android an update must be made for (its targetSdk) to go in with no question asked on Android `sdk`, or
    * None where Android always asks (before 12). As PackageInstallerSession has it: 29 on Android 12, 30 on 13, 31 on
    * 14, 33 on 15, 34 on 16, 35 on 17; and taken as going up by one a year after that. */
  def silentTarget(sdk: Int): Option[Int] =
    if (sdk < 31) None
    else if (sdk <= 32) Some(29)
    else if (sdk == 33) Some(30)
    else if (sdk == 34) Some(31)
    else Some(sdk - 2)

  /** Whether Android `sdk` may install an update made for `target` with no question asked. It may ask all the same. */
  def maySilently(sdk: Int, target: Int): Boolean = silentTarget(sdk).exists(target >= _)

  /** What the server's answer is, with `have` bytes of `size` kept from before: `status`, where a 206 says its bytes
    * begin (`Content-Range`), and whether it named another address. */
  def answered(status: Int, contentRange: Option[String], moved: Boolean, have: Long, size: Long): UpdateAnswer =
    if (status == 206 && have > 0L && beginsAt(contentRange).contains(have)) UpdateAnswer.Rest
    else if (status == 206) UpdateAnswer.StartOver
    else if (status == 200) UpdateAnswer.Whole
    else if (status == 416) if (have == size) UpdateAnswer.AllThere else UpdateAnswer.StartOver
    else if (status < 100) UpdateAnswer.Refused(0)
    else if (moved && Set(301, 302, 303, 307, 308).contains(status)) UpdateAnswer.Elsewhere
    else if (status == 408 || status == 425 || status == 429 || status >= 500) UpdateAnswer.Later
    else UpdateAnswer.Refused(status)

  /** Where the bytes of a `Content-Range` ("bytes 100-999/1000") begin. */
  def beginsAt(contentRange: Option[String]): Option[Long] =
    contentRange.map(_.trim).filter(_.startsWith("bytes ")).flatMap { r =>
      val range = r.substring(6).trim
      val dash = range.indexOf('-')
      if (dash <= 0) None else range.substring(0, dash).trim.toLongOption
    }

  /** Where a redirect from `url` to `location` leads, with the headers that go there: none to another host, or another
    * port of it, as they are the first one's to read. None where it leads to an address no update is fetched from. */
  def redirected(url: String, location: String, headers: Map[String, String]): Option[(String, Map[String, String])] =
    try {
      val from = new java.net.URI(url)
      val to = from.resolve(new java.net.URI(location))
      if (!AppUpdate.secure(to.toString)) None
      else Some((to.toString, if (origin(from) == origin(to)) headers else Map.empty))
    }
    catch { case _: java.net.URISyntaxException | _: IllegalArgumentException => None }

  private def origin(uri: java.net.URI): (String, String, Int) = {
    val scheme = Option(uri.getScheme).getOrElse("").toLowerCase
    val port = if (uri.getPort >= 0) uri.getPort else if (scheme == "https") 443 else 80
    (scheme, Option(uri.getHost).getOrElse("").toLowerCase, port)
  }

  /** The headers of the app's that a request is sent with: not those the download has its own of. */
  def sent(headers: Map[String, String]): Map[String, String] = {
    val own = Set("range", "if-range", "accept-encoding", "host", "content-length", "connection")
    headers.filterNot((k, _) => own.contains(k.trim.toLowerCase))
  }

  /** What Android's answer to an install (PackageInstaller.EXTRA_STATUS, other than done or to be confirmed) is:
    * `legacy` its finer one (INSTALL_FAILED_*, 0 where it said none), which tells a verifier's no (Play Protect, the
    * check of the app's developer: -21, -22) from the person's, both "aborted"; `developer` whether it said the check of
    * the developer failed. */
  def failure(status: Int, legacy: Int, developer: Boolean): UpdateFailure =
    if (developer || legacy == -21 || legacy == -22) UpdateFailure.InstallBlocked
    else if (legacy == -25) UpdateFailure.NotNewer
    else status match {
      case 2 => UpdateFailure.InstallBlocked
      case 3 => UpdateFailure.InstallAborted
      case 4 => UpdateFailure.InstallInvalid
      case 5 => UpdateFailure.InstallConflict
      case 6 => UpdateFailure.InstallNoRoom
      case 7 => UpdateFailure.InstallIncompatible
      case other => UpdateFailure.InstallFailed(other)
    }

  /** Whether the checked file is kept after `failure`, to be tried again as the app asks (`SelfUpdate.install`): what
    * the person, or room made, may change. The file itself is not at fault. */
  def keeps(failure: UpdateFailure): Boolean = failure match {
    case UpdateFailure.InstallAborted | UpdateFailure.InstallNoRoom | UpdateFailure.InstallNotAllowed => true
    case _ => false
  }

  /** The room an update needs: what is still to come of it, and as much as all of it again for Android's own copy. */
  def room(size: Long, have: Long): Long = math.max(0L, size - have) + size

  /** Bytes in hexadecimal, lower case. */
  def hex(bytes: Array[Byte]): String = {
    val digits = "0123456789abcdef"
    val out = new StringBuilder(bytes.length * 2)
    bytes.foreach(b => out.append(digits.charAt((b >> 4) & 15)).append(digits.charAt(b & 15)))
    out.toString
  }
}

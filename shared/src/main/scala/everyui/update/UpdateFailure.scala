package everyui.update

/** Why an update was refused or did not go in, kept until the app has read it (`SelfUpdate.failure`).
  *
  * Refused by EveryUI before Android is asked: this copy cannot update itself (`UpdateNotOffered`); an address that is not
  * https (`InsecureAddress`); one the server refused, by its status, 0 where what it sent was no answer
  * (`DownloadRefused`); a file that is not there or not to be read (`FileUnreadable`); more or fewer bytes than said
  * (`WrongSize`) or others (`WrongHash`); a file that is no app (`NotAnApp`), another app (`OtherApp`), no newer than this
  * one (`NotNewer`) or signed by someone else (`OtherSigner`).
  *
  * Then Android's own: the person has not let the app install apps (`InstallNotAllowed`), no room (`InstallNoRoom`), a
  * conflict with what is installed (`InstallConflict`), blocked by the device's policy, Play Protect or the check of its
  * developer (`InstallBlocked`), the person said no (`InstallAborted`), an app this device cannot run
  * (`InstallIncompatible`), a file Android finds broken (`InstallInvalid`), or anything else, by Android's status
  * (`InstallFailed`). */
enum UpdateFailure {
  case UpdateNotOffered
  case InsecureAddress
  case DownloadRefused(status: Int)
  case FileUnreadable
  case WrongSize
  case WrongHash
  case NotAnApp
  case OtherApp
  case NotNewer
  case OtherSigner
  case InstallNotAllowed
  case InstallNoRoom
  case InstallConflict
  case InstallBlocked
  case InstallAborted
  case InstallIncompatible
  case InstallInvalid
  case InstallFailed(status: Int)
}

object UpdateFailure {
  // each without a number, by the word it is kept as
  private def plain: List[(String, UpdateFailure)] = List("not-offered" -> UpdateNotOffered,
    "insecure" -> InsecureAddress, "unreadable" -> FileUnreadable, "size" -> WrongSize, "hash" -> WrongHash,
    "not-an-app" -> NotAnApp, "other-app" -> OtherApp, "not-newer" -> NotNewer, "other-signer" -> OtherSigner,
    "not-allowed" -> InstallNotAllowed, "no-room" -> InstallNoRoom, "conflict" -> InstallConflict,
    "blocked" -> InstallBlocked, "aborted" -> InstallAborted, "incompatible" -> InstallIncompatible,
    "invalid" -> InstallInvalid)

  /** As kept in the app's settings, and said in the log: "hash", "download:403". */
  def written(failure: UpdateFailure): String = failure match {
    case DownloadRefused(status) => "download:" + status.toString
    case InstallFailed(status) => "failed:" + status.toString
    case other => plain.find(_._2 == other).map(_._1).getOrElse("failed:0")
  }

  /** One as `written` kept it, or None. */
  def read(text: String): Option[UpdateFailure] = {
    val colon = text.indexOf(':')
    if (colon < 0) plain.find(_._1 == text).map(_._2)
    else try {
      val status = text.substring(colon + 1).toInt
      val kind = text.substring(0, colon)
      if (kind == "download") Some(DownloadRefused(status))
      else if (kind == "failed") Some(InstallFailed(status))
      else None
    }
    catch { case _: NumberFormatException => None }
  }
}

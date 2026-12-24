package everyui.render

/** Who signed an app, each by the SHA-256 of its certificate: those that sign it now (several where it is signed by more
  * than one), and, where its key was changed, the ones before, as the file itself proves (APK Signature Scheme v3's
  * proof of rotation, which Android verifies as it reads the file). */
private[render] case class UpdateSigners(now: Set[String], before: Set[String] = Set.empty)

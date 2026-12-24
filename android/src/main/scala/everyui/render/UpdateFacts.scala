package everyui.render

/** What Android reads of an app, installed or a file (`UpdateFiles`), that an update is judged by: its package, its
  * version, the Android it needs (0 where it is not told) and is made for, and who signed it. */
private[render] case class UpdateFacts(pkg: String, code: Long, name: String, minSdk: Int, targetSdk: Int,
                                       signers: UpdateSigners)

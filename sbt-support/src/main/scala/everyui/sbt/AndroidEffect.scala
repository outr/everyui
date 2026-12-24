package everyui.sbt

/** A picture that plays once over a notice's own look on Android (`everyuiNoticeEffects`, `NoticeView.effect`): `name` is
  * the app's animated vector (its `res/drawable/<name>.xml`), and `milliseconds` how long it plays, after which nothing of
  * it shows. It is drawn at the size its vector says, which AndroidEffects reads from the file. */
case class AndroidEffect(name: String, milliseconds: Int)

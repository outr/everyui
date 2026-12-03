package everyui.activity

/** The example app on Android: `everyui.app.main` in the activity (the manifest names this class). */
class MainActivity extends EveryUIActivity {
  override protected def run(): Unit = {
    everyui.app.main()
    // a check's tap on a notice's button (`--es tap Pause`, tools/check.sh's notices)
    NoticeTaps.whenAsked(this)
  }
}

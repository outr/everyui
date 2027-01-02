package everyui.monaco.gallery

import everyui.activity.EveryUIActivity

/** The gallery on Android: `sbt monacoAndroid/packageApk`, Monaco in a web view served from the APK. `--es scale 1.5` to
  * start at a size (everyui.theme.UiScale). */
class GalleryActivity extends EveryUIActivity {
  override protected def run(): Unit = {
    everyui.render.Platform.launchArg("scale").toDoubleOption.foreach(z => everyui.theme.UiScale.factor @= z)
    Gallery.main()
  }
}

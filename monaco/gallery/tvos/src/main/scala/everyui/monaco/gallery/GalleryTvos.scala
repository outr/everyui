package everyui.monaco.gallery

import everyui.render.Platform

/** The gallery on an iPhone and an iPad (`PROJECT=monacoTvos tools/tvos-run.sh --ios`), Monaco in a WebKit view from the
  * app's bundle; `--demo=<n>` opens the demo at that place in the list. An Apple TV shows each editor's text. */
@main def galleryTvos(): Unit = {
  Gallery.main()
  Platform.launchArg("demo").toIntOption.foreach(n => GalleryScreen.choose(n))
}

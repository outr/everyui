package everyui.component

/** The files a web guest is made of (an editor, a terminal): what an [[Embed]] runs when it hosts a page's worth of
  * script rather than one of the app's own components.
  *
  * `root` is the one place the files are found by, on every platform: the address they are served at next to the app's
  * own page on the web (relative to it, or whole), the classpath directory they are read from on the desktop, and the
  * directory under the APK's assets on Android, and in the app's bundle on an iPhone and an iPad (named `everyui-…`, as
  * every guest's is). A version in it (`everyui-monaco/0.55.1`) lets them be cached for
  * good.
  *
  * On the web the guest runs in the app's own page, so its `scripts` are loaded there, in order, once for however
  * many embeds show it. Everywhere else each embed is a web view of its own, showing `page` from a private origin
  * that serves `root` (and nothing else); the page loads what it needs itself, and the channel script
  * (`everyui-embed.js`, served beside it) first.
  *
  * `warm` names files of the root a web view of its own asks for early beyond what the page names itself (an editor's
  * loader and first module, loaded by script): where the app serves the files itself (Qt), they are read ahead with
  * the page as the first embed is made, before the web engine has started. */
case class EmbedSite(name: String, root: String, page: String = "index.html", scripts: List[String] = Nil,
                     warm: List[String] = Nil) {
  /** `path` under the root, as the web asks for it. */
  def resolve(path: String): String = (if (root.endsWith("/")) root else root + "/") + path.stripPrefix("/")
}

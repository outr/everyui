package everyui.qt

import everyui.component.{TextView, WebView}
import everyui.render.Platform
import everyui.ui

/** `--demo=signin` (the Qt example only): a sign-in at a site (`SignInSite`, on the loopback) in a WebView, finished by
  * itself at its last address, which the site is never sent (`WebView.address`, `stopAt`, `fresh`): by hand, press
  * Sign in, and the page goes and the app says it is signed in. Its page is fresh but with `--fresh=0`.
  *
  * For the checks (QtSignInSpec): `--start=<path>` where it begins (`/`); `--end=dispose` (the default) takes the view
  * apart from inside `stopAt`, `keep` leaves it, `off` asks of nothing; `--again=1` shows another page once it has gone;
  * `--steps=<names, by commas>` what is done in the page, one as each page says where it is and one after each address
  * taken (`SignInDemo.steps`), `signin steps done` after the last; and `--cookies=1` instead shows, one after another, a
  * page in the shared profile that keeps a cookie, a fresh one that keeps its own, another fresh one, one more of the
  * shared, and, the first fresh one gone, a third. Logs `signin address <path>` as it changes, `signin asked <address>`,
  * `signin taken <address>`, `signin heard <what a page said>`, `signin finished`, and `signin none` where the build has
  * no web view. (An app logs none of these: a real sign-in's last address holds its code.) */
object SignInDemo {
  /** What each step does in the page. */
  val steps: Map[String, String] = Map(
    "say" -> "say()",
    "link" -> "document.getElementById('link').click()",
    "push" -> "history.pushState({}, '', '/pushed'); say()",
    "done" -> "document.getElementById('done').click()",
    "own" -> "document.getElementById('own').click()",
    "other" -> "document.getElementById('other').click(); say()",
    "enter" -> "document.getElementById('form').submit()",
    "two" -> "location.href = '/two'")

  private def arg(name: String, otherwise: String): String = Host.args.getOrElse(name, otherwise)

  private def shown(fresh: Boolean): WebView = {
    val view = new WebView("signin")
    view.fresh @= fresh
    view.position.left @= 20.0
    view.position.top @= 20.0
    view.size.width := ui.size.width() - 40.0
    view.size.height := ui.size.height() - 40.0
    ui.children += view
    view
  }

  def run(): Unit = {
    ui.backgroundColor @= everyui.Color.fromHex("#808080")
    if (!Platform.webViews()) Platform.log("signin none")
    else {
      val site = new SignInSite
      if (arg("cookies", "") == "1") cookies(site) else signIn(site)
    }
  }

  private def signIn(site: SignInSite): Unit = {
    val view = shown(arg("fresh", "1") != "0")
    var left = arg("steps", "").split(',').filter(_.nonEmpty).toList
    var ended = left.isEmpty
    def next(): Unit = left match {
      case step :: rest =>
        left = rest
        view.run(steps(step))
      case Nil => if (!ended) {
        ended = true
        Platform.log("signin steps done loaded " + view.loaded().toString)
      }
    }
    def path(url: String): String = url.stripPrefix(site.base)
    // the next step once the page that says where it is (`at /two …`) is also the address the view tells: the page's word
    // and the browser's come by ways of their own, and a step taken on the first alone put another address in the place of
    // one that was never told
    var due: Option[String] = None
    def there(page: String): Boolean = path(view.address()).takeWhile(c => c != '?' && c != '#') == page
    view.hear { said =>
      Platform.log("signin heard " + said)
      val page = if (said.startsWith("at ")) said.substring(3).takeWhile(c => c != ' ' && c != '?' && c != '#') else ""
      if (page.isEmpty || there(page)) next() else due = Some(page)
    }
    view.address.attach { a =>
      Platform.log("signin address " + path(a))
      if (due.exists(there)) {
        due = None
        next()
      }
    }
    val end = arg("end", "dispose")
    if (end != "off") view.stopAt @= Some { url =>
      Platform.log("signin asked " + path(url))
      val last = url.startsWith(site.base + "/done") || url.startsWith("everyui-demo:")
      if (last) {
        Platform.log("signin taken " + path(url))
        if (end == "dispose") finish(view, site)
        else Platform.after(0.0, () => next())
      }
      last
    }
    view.source @= site.base + arg("start", "/")
    Platform.log("signin up")
  }

  // the view taken apart, from inside `stopAt`
  private def finish(view: WebView, site: SignInSite): Unit = {
    ui.children -= view
    view.dispose()
    Platform.log("signin finished")
    if (arg("again", "") == "1") {
      val another = shown(fresh = true)
      another.hear(said => Platform.log("signin again " + said))
      another.source @= site.base + "/two"
    }
    else {
      val words = new TextView
      words.content @= "Signed in"
      words.position.left @= 40.0
      words.position.top @= 40.0
      ui.children += words
    }
  }

  // each page shown once the last has said what it has
  private def cookies(site: SignInSite): Unit = {
    var first: Option[WebView] = None
    def look(name: String, fresh: Boolean, path: String)(after: WebView => Unit): Unit = {
      val view = shown(fresh)
      var heard = false
      view.hear { said =>
        Platform.log("signin " + name + " " + said)
        if (!heard) {
          heard = true
          Platform.after(0.0, () => after(view))
        }
      }
      view.source @= site.base + path
    }
    look("shared", fresh = false, "/set?who=shared") { _ =>
      look("fresh", fresh = true, "/set?who=freshly-kept") { one =>
        first = Some(one)
        look("other", fresh = true, "/look") { _ =>
          look("beside", fresh = false, "/look") { _ =>
            first.foreach { v =>
              ui.children -= v
              v.dispose()
            }
            look("after", fresh = true, "/look")(_ => Platform.log("signin cookies done"))
          }
        }
      }
    }
  }
}

package everyui.qt

import org.scalatest.matchers.should.Matchers
import org.scalatest.wordspec.AnyWordSpec

import java.io.File

/** A sign-in at another site in a WebView, finished by itself at its last address (`WebView.address`, `stopAt`, `fresh`):
  * the example's `--demo=signin` (SignInDemo) at a site of its own on this machine alone, which logs each request it is
  * sent before it answers it, under each renderer, on an X display of the spec's own (QtOnDisplay). An address the app
  * takes is shown not to have been sent by a page asked of the same site after it: by then a request made for it would
  * be in the log. Every wait is for a line of the app's (QtWalk's `until`). */
class QtSignInSpec extends AnyWordSpec with Matchers {
  QtLayerSpec.started

  private val root = SpecTarget("everyui-qt-signin-spec").getAbsoluteFile

  private def run(renderer: String, name: String, walk: String, args: String*): QtOnDisplay.Ran =
    run(renderer, name, walk, args, Map.empty[String, String])

  private def run(renderer: String, name: String, walk: String, args: Seq[String], env: Map[String, String]): QtOnDisplay.Ran = {
    val dir = new File(root, renderer + "/" + name)
    ChromePage.removeAll(dir)
    dir.mkdirs()
    val ran = QtOnDisplay.run(SpecApps.example, Seq("--demo=signin", "--size=900x640") ++ args, walk, "1", dir,
      renderer = renderer, env = _ => QtWebFileSpec.silent ++ env)
    withClue(ran.lines.takeRight(40).mkString("\n")) {
      ran.code shouldBe 0
      ran.lines.exists(_.contains("[walk] until ran out")) shouldBe false
    }
    ran
  }

  // what the app said after `signin <what> `, in turn
  private def said(ran: QtOnDisplay.Ran, what: String): List[String] = {
    val mark = "signin " + what + " "
    ran.lines.filter(l => l.contains(mark) && !l.contains("[walk]")).map(_.split(mark, 2).last.trim).toList
  }

  for (renderer <- QtOnDisplay.renderers) {
    s"A sign-in in a WebView under the $renderer renderer" should {
      "say its page's address as each navigation commits: a redirect's last, a link's, one the page's script puts there" in {
        val ran = run(renderer, "address", "until:signin address /pushed:60;until:signin steps done:30;quit",
          "--start=/hop", "--end=off", "--steps=link,push")
        said(ran, "address") shouldBe List("/page", "/two", "/pushed")
      }
      "send nothing to an address the app takes: a link's, a redirect's after a form is posted, one of the app's own scheme" in {
        val ran = run(renderer, "taken", "until:signin steps done:60;until:signin address /two:30;quit",
          "--start=/page", "--end=keep", "--steps=done,enter,own,say,two")
        withClue(ran.lines.filter(_.contains("signin ")).mkString("\n")) {
          said(ran, "taken") shouldBe List("/done?code=link", "/done?code=entered", "everyui-demo://done?code=own")
          val sent = said(ran, "site").filterNot(_.contains("favicon"))
          sent shouldBe List("GET /page", "POST /enter", "GET /two")
          said(ran, "asked") should contain inOrder ("/enter", "/done?code=entered", "/two")
          // (the page as it was between them)
          said(ran, "address") shouldBe List("/page", "/two")
          said(ran, "heard").count(_.startsWith("at /page ")) shouldBe 2
        }
      }
      "ask of where its source redirects, the source itself not asked of, and be taken apart from inside the answer" in {
        val ran = run(renderer, "source", "until:signin again at /two:60;quit", "--start=/start", "--again=1")
        said(ran, "asked") shouldBe List("/done?code=start")
        said(ran, "site").exists(_.contains("/done")) shouldBe false
        ran.lines.count(l => l.contains("signin finished") && !l.contains("[walk]")) shouldBe 1
      }
      "be taken apart from inside the answer to a posted form's redirect, and the app go on" in {
        val ran = run(renderer, "apart", "until:signin again at /two:60;quit", "--start=/page", "--steps=enter", "--again=1")
        said(ran, "taken") shouldBe List("/done?code=entered")
        said(ran, "site").exists(_.contains("/done")) shouldBe false
      }
      "ask of an address for another program, which opens, where the app lets it, only as the person has pressed something" in {
        // (what opens it is a stand-in, first on the path: nothing of the machine's own is started)
        def opened(name: String, walk: String, ends: Boolean, args: String*): (QtOnDisplay.Ran, Boolean) = {
          val bin = new File(root, renderer + "/" + name + "-bin")
          ChromePage.removeAll(bin)
          bin.mkdirs()
          val note = new File(bin, "opened")
          val opener = new File(bin, "xdg-open")
          java.nio.file.Files.write(opener.toPath, ("#!/bin/sh\necho \"$1\" > '" + note.getPath + "'\n").getBytes("UTF-8"))
          opener.setExecutable(true)
          val ran = run(renderer, name, walk, args, Map("PATH" -> (bin.getPath + ":/usr/bin:/bin")))
          if (ends) Progress.until(Nil, 20.0, 0.05)(note.isFile)
          (ran, note.isFile)
        }
        val (alone, without) = opened("unpressed", "until:signin steps done:60;quit", false,
          "--start=/page", "--end=keep", "--steps=other,two")
        said(alone, "asked") shouldBe List("everyui-other://open", "/two")
        without shouldBe false
        val (pressed, open) = opened("pressed", "until:signin heard at /outside:60;wait:1;click:450:320;" +
          "until:signin asked everyui-other:30;quit", true, "--start=/outside", "--end=keep")
        said(pressed, "asked") shouldBe List("everyui-other://open")
        open shouldBe true
      }
      "ask of a new window that would take the page's place, and show there one it lets" in {
        val stopped = run(renderer, "window", "until:signin heard at /window:60;wait:1;click:450:320;" +
          "until:signin taken:30;until:signin again at /two:60;quit", "--start=/window", "--again=1")
        said(stopped, "taken") shouldBe List("/done?code=window")
        said(stopped, "site").exists(_.contains("/done")) shouldBe false
        val let = run(renderer, "window-let", "until:signin heard at /window-two:60;wait:1;click:450:320;" +
          "until:signin heard at /two:60;quit", "--start=/window-two", "--end=keep")
        said(let, "asked") shouldBe List("/two")
      }
      "keep a fresh page's cookies and storage its own, on no disk, and gone with it" in {
        val ran = run(renderer, "cookies", "until:signin cookies done:120;quit", "--cookies=1")
        said(ran, "shared").head shouldBe "at /set cookie who=shared kept shared"
        said(ran, "fresh").head shouldBe "at /set cookie who=freshly-kept kept freshly-kept"
        said(ran, "other").head shouldBe "at /look cookie none kept none"
        said(ran, "beside").head shouldBe "at /look cookie who=shared kept shared"
        said(ran, "after").head shouldBe "at /look cookie none kept none"
        // nothing the engine left in the app's home holds the fresh page's words
        def files(f: File): List[File] =
          if (f.isDirectory) Option(f.listFiles()).toList.flatten.flatMap(files) else List(f)
        val holding = files(new File(root, renderer + "/cookies")).filter(f => f.isFile && f.getPath.contains("QtWebEngine"))
          .filter(f => new String(java.nio.file.Files.readAllBytes(f.toPath), "ISO-8859-1").contains("freshly-kept"))
        withClue(holding) { holding shouldBe empty }
      }
    }
  }
}

package everyui.qt

import org.scalatest.matchers.should.Matchers
import org.scalatest.wordspec.AnyWordSpec

import java.io.File

/** Calls on Qt (everyui.render.QtCalls: LiveKit's client in a page of Qt WebEngine's) against a LiveKit server of the
  * spec's own on the loopback (`LocalLiveKit`), the example's `--demo=call` on an X display of the spec's own
  * (QtOnDisplay), under each renderer, in an environment built from nothing: Chromium's fake camera and microphone, its
  * sound muted, no sound server, no bus of the desktop's. Ada previews her devices and joins from the preview, Ben joins
  * from the same app; Ada's fake camera and microphone are published and Ben's received, his picture drawn in his tile
  * and hers in hers; her microphone muted and unmuted as Ben sees it; a screen shared (the first, by `CallPrompts`);
  * she leaves, as Ben sees her go. A second run has the preview through a spell in which the program does not run at all
  * (its processes stopped 20 s: Chromium ended the microphone's capture as dead, and the preview said NoDevice under a
  * loaded run of the specs), its microphone opened again. A third refuses the devices at EveryUI's own dialog, the
  * microphone turned on twice at once refused both times (LiveKit's second ask said it was sent), and cancels its
  * screen picker. Under the first renderer, three more encrypt the call end to end (0.1.99): both with the same key
  * (both sealed, Ben's picture opened and drawn, no key in the log), Ben with another (Ada told his frames will not
  * open), and Ben in the clear (nothing of his drawn, nor counted as sealed). */
class QtCallSpec extends AnyWordSpec with Matchers {
  QtLayerSpec.started

  // the fake camera's ground, a green, under the tiles' lower left (it is drawn filling them)
  private val green = "008a00"

  for (renderer <- QtOnDisplay.renderers) {
    s"A call under the $renderer renderer" should {
      lazy val dir = CallSpecs.fresh(SpecTarget("everyui-qt-call-spec/" + renderer).getAbsoluteFile)
      lazy val server = new LocalLiveKit(new File(dir, "server"))
      lazy val ran = {
        assume(server.available, "no LiveKit server to run (EVERYUI_LIVEKIT_SERVER, or its image in podman)")
        try QtOnDisplay.run(SpecApps.example, Seq("--demo=call", "--size=900x520", "--url=" + server.url,
          "--token=" + server.token("ada", "Ada"), "--token2=" + server.token("ben", "Ben"), "--allow=1", "--share=1"),
          List("until:preview camera Live:60", "until:preview level heard:30", "until:ben state Connected:60",
            "key:j", "until:call state Connected:60",
            "until:call people ada:mic:cam:- ben:mic:cam:-:60", "until:ben people ben:mic:cam:- ada:mic:cam:-:60",
            // Ben's picture in his tile, Ada's in hers
            s"shows:560:220:$green:48:60", s"shows:120:220:$green:48:60", "screen:" + new File(dir, "call.png"),
            "until:call speaking :60",
            "key:m", "until:ben people ben:mic:cam:- ada:-:cam:-:30", "key:m",
            // (heard by Ben again, said since the key, before the screen is shared)
            "settle:ben people ben:mic:cam:- ada:mic:cam:-:0.1", "until:call send Microphone true None:30", "key:s",
            "until:ben people ben:mic:cam:- ada:mic:cam:screen:60",
            "key:l", "until:call state Ended(Left):30", "until:ben left ada:30", "quit").mkString(";"), "1", dir,
          seconds = 300,
          renderer = renderer, env = _ => CallSpecs.env(dir), scratch = true)
        finally server.stop()
      }
      // what the app said (the walk's own lines say what it waited for, and are not)
      def lines: List[String] = ran.lines.filterNot(_.contains("[walk]"))
      def clue = (ran.lines.filter(l => l.contains("ran out") || l.contains("preview ")) ++ lines.takeRight(50)).mkString("\n")
      def after(mark: String): List[String] = lines.dropWhile(!_.contains(mark))

      "have a call engine, with the web guests' module" in {
        withClue(clue) {
          lines.exists(_.contains("call supported true")) shouldBe true
          ran.code shouldBe 0
          ran.lines.exists(_.contains("until ran out")) shouldBe false
          ran.lines.exists(_.contains("shows ran out")) shouldBe false
        }
      }
      "preview the fake camera and microphone, then join the room from the preview" in {
        withClue(clue) {
          lines.exists(_.contains("preview camera Live")) shouldBe true
          lines.exists(_.contains("preview level heard")) shouldBe true
          lines.exists(_.contains("call state Connected")) shouldBe true
        }
      }
      "publish Ada's camera and microphone, and receive Ben's" in {
        withClue(clue) {
          lines.exists(_.contains("call people ada:mic:cam:- ben:mic:cam:-")) shouldBe true
          lines.exists(_.contains("ben people ben:mic:cam:- ada:mic:cam:-")) shouldBe true
          ran.lines.exists(_.contains("[walk] shows:560:220")) shouldBe true
          ran.lines.exists(_.contains("[walk] shows:120:220")) shouldBe true
          lines.exists(_.contains("call speaking ")) shouldBe true
        }
      }
      "mute and unmute Ada's microphone, as Ben hears it" in {
        withClue(clue) {
          val muted = after("call send Microphone false None")
          muted.exists(_.contains("ben people ben:mic:cam:- ada:-:cam:-")) shouldBe true
          after("call send Microphone true None").exists(_.contains("ben people ben:mic:cam:- ada:mic:cam:")) shouldBe true
        }
      }
      "share a screen, chosen by the app" in {
        withClue(clue) {
          lines.exists(_.contains("call send Screen true None")) shouldBe true
          lines.exists(_.contains("ben people ben:mic:cam:- ada:mic:cam:screen")) shouldBe true
        }
      }
      "leave, Ben seeing Ada go" in {
        withClue(clue) {
          val left = after("call state Ended(Left)")
          left.nonEmpty shouldBe true
          left.exists(_.contains("ben left ada")) shouldBe true
          left.exists(_.matches(".*ben people ben:mic:cam:-\\s*$")) shouldBe true
        }
      }
    }

    s"A call's preview through a spell in which the program did not run, under the $renderer renderer" should {
      lazy val dir = CallSpecs.fresh(SpecTarget("everyui-qt-call-spec/" + renderer + "-frozen").getAbsoluteFile)
      lazy val server = new LocalLiveKit(new File(dir, "server"))
      lazy val thawed = new File(dir, "thawed")
      lazy val ran = {
        assume(server.available, "no LiveKit server to run (EVERYUI_LIVEKIT_SERVER, or its image in podman)")
        val token = server.token("ada", "Ada")
        // the app and Qt WebEngine's processes stopped for 20 s once the microphone is heard (Chromium takes a capture
        // that gives nothing for 12 s as dead), then the level heard again some 15 s after
        try QtOnDisplay.run(SpecApps.example, Seq("--demo=call", "--size=900x520", "--url=" + server.url,
          "--token=" + token, "--allow=1"), List("until:preview level heard:60", "log:freeze", "await:" + thawed.getAbsolutePath + ":60",
            // (on the clock: the page opens an ended capture again itself and says nothing of it, so there is no line to
            // wait for, and the level said before the capture ends is the old capture's)
            "wait:15", "key:h", "until:preview level heard again:30", "quit").mkString(";"), "1", dir, seconds = 240,
          renderer = renderer, env = _ => CallSpecs.env(dir), scratch = true, alongside = log => {
            val heard = Progress.patiently(120.0)(log.isFile &&
              new String(java.nio.file.Files.readAllBytes(log.toPath), "UTF-8").contains("[walk] log:freeze"))
            if (heard) CallSpecs.frozen("--token=" + token, 20)
            java.nio.file.Files.write(thawed.toPath, Array[Byte]())
          })
        finally server.stop()
      }
      def said: List[String] = ran.lines.filterNot(_.contains("[walk]"))
      def clue = ran.lines.takeRight(60).mkString("\n")

      "keep its microphone, heard again once the program runs" in {
        withClue(clue) {
          ran.code shouldBe 0
          ran.lines.exists(_.contains("ran out")) shouldBe false
          said.exists(_.contains("preview mic NoDevice")) shouldBe false
          said.exists(_.contains("preview level heard again")) shouldBe true
        }
      }
    }

    // encrypted end to end (0.1.99): the sealing is the call page's, whatever draws, so under the first renderer alone
    if (QtOnDisplay.renderers.headOption.contains(renderer)) {
      // what a run of the example's call demo with `keys` (its --key and --key2) logged, the walk's own lines left out
      def encrypted(name: String, keys: Seq[String], walk: List[String]): (QtOnDisplay.Ran, List[String]) = {
        val dir = CallSpecs.fresh(SpecTarget("everyui-qt-call-spec/" + renderer + "-" + name).getAbsoluteFile)
        val server = new LocalLiveKit(new File(dir, "server"))
        assume(server.available, "no LiveKit server to run (EVERYUI_LIVEKIT_SERVER, or its image in podman)")
        val ran = try QtOnDisplay.run(SpecApps.example, Seq("--demo=call", "--size=900x520", "--url=" + server.url,
          "--token=" + server.token("ada", "Ada"), "--token2=" + server.token("ben", "Ben"), "--allow=1") ++ keys,
          walk.mkString(";"), "1", dir, seconds = 240, renderer = renderer, env = _ => CallSpecs.env(dir), scratch = true)
        finally server.stop()
        (ran, ran.lines.filterNot(_.contains("[walk]")))
      }
      val key = "--key=000102030405060708090a0b0c0d0e0f101112131415161718191a1b1c1d1e1f"
      val key2 = "--key2=000102030405060708090a0b0c0d0e0f101112131415161718191a1b1c1d1e1f"
      val other = "--key2=f0e0d0c0b0a090807060504030201000f0e0d0c0b0a090807060504030201000"

      s"A call encrypted end to end under the $renderer renderer" should {
        lazy val run = encrypted("sealed", Seq(key, key2), List("until:ben state Connected:60", "key:j",
          "until:call state Connected:60", "until:call people ada:mic:cam:- ben:mic:cam:-:60",
          "until:ben people ben:mic:cam:- ada:mic:cam:-:60", "until:call encrypted true:60", "until:ben encrypted true:60",
          "until:call sealed ada ben:60",
          // Ben's picture, opened with the key, in his tile
          s"shows:560:220:$green:48:60", "key:l", "until:call state Ended(Left):30", "quit"))
        def ran = run._1
        def said = run._2
        def clue = ran.lines.takeRight(60).mkString("\n")

        "be one the call's page can encrypt" in {
          withClue(clue) {
            said.exists(_.contains("call encryption true -")) shouldBe true
            ran.code shouldBe 0
            ran.lines.exists(_.contains("ran out")) shouldBe false
          }
        }
        "have both sides sealed, and Ada see Ben through the same key" in {
          withClue(clue) {
            said.exists(_.contains("call encrypted true")) shouldBe true
            said.exists(_.contains("ben encrypted true")) shouldBe true
            said.exists(_.contains("call sealed ada ben")) shouldBe true
            ran.lines.exists(_.contains("[walk] shows:560:220")) shouldBe true
            said.exists(_.contains("call decrypt ")) shouldBe false
          }
        }
        "never log a key" in {
          withClue(clue) {
            ran.lines.exists(l => l.contains("000102030405") || l.contains("AAECAwQFBgcICQoLDA0ODxAREhMUFRYXGBkaGxwdHh8"))
              .shouldBe(false)
          }
        }
      }

      s"A call encrypted end to end with another's key under the $renderer renderer" should {
        lazy val run = encrypted("wrong-key", Seq(key, other), List("until:ben state Connected:60", "key:j",
          "until:call state Connected:60", "until:call encrypted true:60", "until:call decrypt ben InvalidKey:60", "quit"))
        def ran = run._1
        def said = run._2
        def clue = ran.lines.takeRight(60).mkString("\n")

        "tell the app Ben's frames will not open" in {
          withClue(clue) {
            ran.code shouldBe 0
            ran.lines.exists(_.contains("ran out")) shouldBe false
            said.exists(_.contains("call decrypt ben InvalidKey")) shouldBe true
          }
        }
      }

      s"A call encrypted end to end that someone joins in the clear under the $renderer renderer" should {
        lazy val run = encrypted("clear-joiner", Seq(key), List("until:ben state Connected:60", "key:j",
          "until:call state Connected:60", "until:ben people ben:mic:cam:- ada:mic:cam:-:60",
          "until:call people ada:mic:cam:- ben:mic:-:-:60", "wait:5", "quit"))
        def ran = run._1
        def said = run._2
        def clue = ran.lines.takeRight(60).mkString("\n")

        "neither draw nor count as sealed what Ben sends in the clear" in {
          withClue(clue) {
            ran.code shouldBe 0
            ran.lines.exists(_.contains("ran out")) shouldBe false
            said.exists(_.contains("call people ada:mic:cam:- ben:mic:-:-")) shouldBe true
            said.exists(_.contains("call people ada:mic:cam:- ben:mic:cam:")) shouldBe false
            said.exists(_.matches(".*call sealed .*ben.*")) shouldBe false
          }
        }
      }
    }

    s"A call whose devices are refused under the $renderer renderer" should {
      lazy val dir = CallSpecs.fresh(SpecTarget("everyui-qt-call-spec/" + renderer + "-refused").getAbsoluteFile)
      lazy val server = new LocalLiveKit(new File(dir, "server"))
      lazy val ran = {
        assume(server.available, "no LiveKit server to run (EVERYUI_LIVEKIT_SERVER, or its image in podman)")
        // EveryUI's own dialogs: Escape presses "Don't allow" (Return would press Allow, its default), and Return the
        // picker's Cancel, which has the focus
        try QtOnDisplay.run(SpecApps.example, Seq("--demo=call", "--size=900x520", "--url=" + server.url,
          "--token=" + server.token("ada", "Ada")),
          List("until:[call] asking for the microphone and the camera:60", "wait:1", "key:Escape",
            "until:preview camera Denied:30", "key:j", "until:call state Connected:60", "key:m",
            "until:call send Microphone true:30", "key:n", "until:call twice 2 :40", "key:s",
            "until:[call] asking which screen to share:30", "wait:1",
            "key:Enter", "until:call send Screen true:30", "quit").mkString(";"), "1", dir, seconds = 240,
          renderer = renderer, env = _ => CallSpecs.env(dir), scratch = true)
        finally server.stop()
      }
      def clue = ran.lines.takeRight(60).mkString("\n")
      def said: List[String] = ran.lines.filterNot(_.contains("[walk]"))

      "refuse the camera and the microphone, as the person said at EveryUI's dialog" in {
        withClue(clue) {
          ran.code shouldBe 0
          ran.lines.exists(_.contains("until ran out")) shouldBe false
          said.exists(_.contains("preview camera Denied(ByPerson)")) shouldBe true
          said.exists(_.contains("call access microphone MediaPermission(Refused,Some(ByPerson))")) shouldBe true
        }
      }
      "join all the same, and answer the microphone turned on with the refusal, not asking again" in {
        withClue(clue) {
          said.exists(_.contains("call state Connected")) shouldBe true
          said.exists(_.contains("call send Microphone true Some(ByPerson)")) shouldBe true
          said.count(_.contains("[call] asking for")) shouldBe 1
        }
      }
      "answer the microphone turned on twice at once with the refusal both times, never as let" in {
        // (LiveKit's second ask waits for the first's track and, where there is none, resolves with nothing sent:
        // each is sent once the last is answered)
        withClue(clue) {
          said.filter(_.contains("call twice ")).map(l => l.substring(l.indexOf("call twice ")))
            .shouldBe(List("call twice 1 Some(ByPerson)", "call twice 2 Some(ByPerson)"))
          said.exists(_.contains("call access microphone MediaPermission(Granted")) shouldBe false
        }
      }
      "refuse a screen whose picker was cancelled" in {
        withClue(clue) {
          said.exists(_.contains("call send Screen true Some(ByPerson)")) shouldBe true
        }
      }
    }
  }
}

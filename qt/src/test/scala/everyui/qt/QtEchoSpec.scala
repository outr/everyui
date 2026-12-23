package everyui.qt

import org.scalatest.matchers.should.Matchers
import org.scalatest.wordspec.AnyWordSpec

import java.io.File

/** The microphone with its echo cancelled on Linux (PipeWire's own canceller, loaded in the app's process), on a sound of
  * the spec's own (`EchoStage`: no device, bus or sound server of the person's): the example's `--demo=echo` (EchoDemo),
  * which logs how loud each quarter of a second it heard is, while a voice is played to the default speakers, which the
  * microphone hears 30 ms on, or a person speaks into the microphone alone. The devices are changed under it as a
  * person changes them. How much of an echo is left, the delay and what a person speaking over it loses are measured by
  * tools/qt-echo. */
class QtEchoSpec extends AnyWordSpec with Matchers {
  QtLayerSpec.started

  /** `body` beside the example on a stage of its own, the desktop's `canceller` asked for or not, `more` in its
    * environment, and ended after it: what the example said. */
  private def on(name: String, canceller: Boolean, more: File => Map[String, String] = _ => Map.empty)
                (body: HeardApp => Unit): List[String] = {
    val dir = CallSpecs.fresh(SpecTarget("everyui-qt-echo-spec/" + name))
    val stage = new EchoStage(new File(dir, "stage"))
    try {
      assume(stage.available, "no PipeWire, WirePlumber or pipewire-pulse: " + new File(dir, "stage").getPath)
      val voice = EchoStage.voice(new File(dir, "voice.wav"), 7, 90.0, 160.0, -20.0)
      val person = EchoStage.voice(new File(dir, "person.wav"), 11, 170.0, 290.0, -26.0)
      stage.ask("room speakers").trim shouldBe ""
      val until = new File(dir, "until")
      QtOnDisplay.run(SpecApps.example, Seq("--demo=echo", "--size=360x280", "--until=" + until.getPath,
        "--canceller=" + (if (canceller) "1" else "0")), "", "1", dir,
        seconds = 600, env = _ => stage.env ++ more(dir), scratch = true, alongside = log => {
          val app = new HeardApp(stage, log, voice, person)
          try body(app)
          catch {
            case t: org.scalatest.exceptions.TestFailedException =>
              throw t.modifyMessage(_.map(_ + "\nthe example:\n" + app.said.takeRight(30).mkString("\n") + "\nlinked:\n" +
                stage.links.mkString("\n")))
          }
          java.nio.file.Files.write(until.toPath, Array.emptyByteArray)
        }).lines
    } finally stage.stop()
  }

  // where a distribution keeps PipeWire's parts
  private def parts(of: String): Option[File] =
    Seq("/usr/lib/", "/usr/lib64/", "/usr/lib/x86_64-linux-gnu/", "/usr/lib/aarch64-linux-gnu/").map(d => new File(d + of))
      .find(_.isDirectory)

  // whether PipeWire here has its canceller and that its WebRTC plugin (a package apart on some distributions)
  private def cancels: Boolean = parts("pipewire-0.3").exists(new File(_, "libpipewire-module-echo-cancel.so").isFile) &&
    parts("spa-0.2").exists(new File(_, "aec/libspa-aec-webrtc.so").isFile)

  // PipeWire's directory `of` with everything in it but `without`, as on a machine that has not got that part
  private def lacking(dir: File, of: String, without: String): String = {
    val to = new File(dir, "lacking-" + of)
    if (!to.isDirectory) {
      to.mkdirs()
      parts(of).flatMap(d => Option(d.listFiles())).toList.flatten.filterNot(_.getName.contains(without))
        .foreach(f => java.nio.file.Files.createSymbolicLink(new File(to, f.getName).toPath, f.toPath))
    }
    to.getAbsolutePath
  }

  "A capture with the desktop's canceller" should {
    "take the played voice out, hear the person, follow the devices, and leave nothing as it is killed" in {
      assume(cancels, "PipeWire here has no canceller")
      val lines = on("cancelling", canceller = true) { app =>
        val stage = app.stage
        app.hears(_.exists(_._2)) shouldBe true
        app.said.exists(_.contains("echo can true")) shouldBe true
        app.reference shouldBe List("speakers")
        app.silences() shouldBe true
        app.hearsPerson(cancelling = true) shouldBe true

        // what the speakers play is heard by the canceller alone (and here by the room); what is recorded is what the
        // canceller gives, and only the canceller hears the microphone
        def node(port: String): String = port.takeWhile(_ != ':')
        val links = stage.links.toList
        links.filter(_._2.exists(_.startsWith("speakers:monitor"))).map(l => node(l._1).replaceAll("\\d+", "N")).toSet shouldBe
          Set("room-speakers", "everyui-echo-N-N-speakers")
        links.filter(_._1.contains("-recording:")).flatMap(_._2).map(node(_).replaceAll("\\d+", "N")) shouldBe List("everyui-echo-N-N")
        links.filter(_._2.exists(_.startsWith("mic:"))).map(l => node(l._1).replaceAll("\\d+", "N")) shouldBe List("everyui-echo-N-N-microphone")
        // none of it is a device, and no default has changed
        stage.ask("pw-cli ls Node").linesIterator.count(_.contains("media.class = \"Audio/")) shouldBe 2
        stage.default("sink") shouldBe "speakers"
        stage.default("source") shouldBe "mic"

        // headphones plugged in, and out again
        stage.ask("device headphones Audio/Sink FL,FR 2000; room headphones").trim shouldBe ""
        app.waits(app.reference == List("headphones")) shouldBe true
        app.silences() shouldBe true
        app.hearsPerson(cancelling = true) shouldBe true
        stage.ask("unplug headphones")
        app.waits(app.reference == List("speakers")) shouldBe true
        app.silences() shouldBe true
        app.hearsPerson(cancelling = true) shouldBe true

        // the last speakers taken away
        stage.ask("unplug speakers")
        app.waits(!app.reference.contains("speakers")) shouldBe true
        app.hearsPerson(cancelling = true) shouldBe true

        // the only microphone taken away: what the canceller gives is not made the default one, and the canceller takes up
        // the next to be plugged in
        stage.ask("unplug mic")
        app.waits(stage.default("source") != "mic") shouldBe true
        stage.default("source") should not include "everyui"
        stage.ask("device mic Audio/Source/Virtual MONO 1000")
        app.waits(stage.links.exists((port, from) => port.contains("-microphone:") && from.exists(_.startsWith("mic:")))) shouldBe true
        app.hearsPerson(cancelling = true) shouldBe true
        stage.default("source") shouldBe "mic"

        // killed: nothing of it left, among the nodes or in what is kept
        val pid = stage.nodes.flatMap("everyui-echo-(\\d+)-".r.findFirstMatchIn(_).map(_.group(1))).distinct
        pid.size shouldBe 1
        stage.ask("kill -9 " + pid.head)
        app.waits(!stage.nodes.exists(_.contains("everyui"))) shouldBe true
        stage.kept("everyui").trim shouldBe ""
        stage.default("source") shouldBe "mic"
        stage.ask("pw-metadata") should not include "everyui"
      }
      lines.exists(_.contains("echo ended")) shouldBe false
    }

    "be the microphone's own sound, the played voice in it, unless the app asks for the desktop's canceller" in {
      val lines = on("off", canceller = false) { app =>
        app.hearsVoice(_.count(l => l._1 > HeardApp.spoken && !l._2) >= 4) shouldBe true
        app.stage.nodes.filter(_.contains("everyui-echo")) shouldBe Nil
        app.hearsPerson(cancelling = false) shouldBe true
      }
      lines.exists(_.contains("echo ended Stopped")) shouldBe true
    }

    "go on with the microphone's own sound where the canceller is taken away, and leave nothing as it stops" in {
      assume(cancels, "PipeWire here has no canceller")
      val lines = on("taken", canceller = true) { app =>
        app.hearsPerson(cancelling = true) shouldBe true
        val ours = app.stage.nodes.filter(_.matches("everyui-echo-\\d+-\\d+"))
        ours.size shouldBe 1
        app.stage.ask("unplug " + ours.head)
        app.hearsPerson(cancelling = false) shouldBe true
        java.nio.file.Files.write(new File(app.log.getParentFile, "until").toPath, Array.emptyByteArray)
        app.waits(!app.stage.nodes.exists(_.startsWith("everyui-echo-"))) shouldBe true
      }
      lines.exists(_.contains("echo ended Stopped")) shouldBe true
    }

    "be the microphone's own sound while the sound server works in longer pieces than the canceller's" in {
      assume(cancels, "PipeWire here has no canceller")
      on("pieces", canceller = true) { app =>
        app.hearsPerson(cancelling = true) shouldBe true
        // (as in a virtual machine, or by a person's own setting: PipeWire's module then loses the rest of each cycle)
        app.stage.ask("pw-metadata -n settings 0 clock.force-quantum 1024")
        app.hearsPerson(cancelling = false) shouldBe true
        app.stage.ask("pw-metadata -n settings 0 clock.force-quantum 0")
        app.hearsPerson(cancelling = true) shouldBe true
      }
    }
  }

  "A capture where PipeWire cannot cancel an echo" should {
    // (each by an environment that leaves it out, for the example alone)
    val ways: List[(String, File => Map[String, String])] = List(
      "has no echo-cancel module" -> (dir => Map("PIPEWIRE_MODULE_DIR" -> lacking(dir, "pipewire-0.3", "echo-cancel"))),
      "has no WebRTC plugin" -> (dir => Map("SPA_PLUGIN_DIR" -> lacking(dir, "spa-0.2", "aec"))),
      "is not there, as with PulseAudio alone" -> (_ => Map("PIPEWIRE_REMOTE" -> "/nonexistent/everyui-echo-spec-pipewire")))
    for (((why, env), i) <- ways.zipWithIndex)
      s"open all the same, and say it does not cancel, where it $why" in {
        val lines = on("without-" + i, canceller = true, env)(app => app.hearsPerson(cancelling = false) shouldBe true)
        lines.exists(_.contains("echo can false")) shouldBe true
        lines.exists(_.contains("cancelled true")) shouldBe false
      }
  }
}

package everyui.qt

import java.io.File

/** The example's `--demo=echo` at work on an `EchoStage` (QtEchoSpec), by the `log` it writes as it runs: a `voice` that
  * can be played to the default speakers, and a `person` who can speak into the microphone. Each wait counts progress,
  * not the clock. */
class HeardApp(val stage: EchoStage, val log: File, voice: File, person: File) {
  def said: List[String] =
    if (log.isFile) new String(java.nio.file.Files.readAllBytes(log.toPath), "UTF-8").linesIterator.toList else Nil

  /** How loud each quarter of a second heard so far was, in decibels, and whether the capture said its echo cancelled. */
  def levels: List[(Long, Boolean)] = said.filter(_.contains("echo heard ")).map(_.split("echo heard ", 2).last.split(' ').toList)
    .collect { case db :: _ :: b :: _ if db.toLongOption.nonEmpty => (db.toLong, b == "true") }

  def waits(ok: => Boolean): Boolean = Progress.patiently(50.0)(ok)

  /** Waits until `ok` of what is heard from now on: whether it came. */
  def hears(ok: List[(Long, Boolean)] => Boolean): Boolean = {
    val from = levels.size
    waits(ok(levels.drop(from)))
  }

  /** The voice played to the default speakers: whether what is then heard is `ok`. */
  def hearsVoice(ok: List[(Long, Boolean)] => Boolean): Boolean = {
    val played = stage.ask("on=1 play " + voice.getPath).trim
    val heard = played.isEmpty && hears(ok)
    stage.ask("hush")
    heard
  }

  /** The voice played to the default speakers, those the canceller hears: whether nothing of it is then heard, two
    * seconds on end. */
  def silences(): Boolean =
    hearsVoice(l => reference.exists(d => stage.links.exists((port, from) => port.startsWith(d + ":playback") &&
      from.exists(_.startsWith("voice:")))) && silent(l))

  private def silent(heard: List[(Long, Boolean)]): Boolean =
    heard.sliding(8).exists(w => w.size == 8 && w.forall(l => l._1 < HeardApp.cancelled && l._2))

  /** A person speaking into the microphone: whether they are heard, the capture saying `cancelling` of its echo. */
  def hearsPerson(cancelling: Boolean): Boolean = {
    val speaking = stage.ask("on=1 say " + person.getPath + " person").trim
    val heard = speaking.isEmpty && hears(_.exists(l => l._1 > HeardApp.spoken && l._2 == cancelling))
    stage.ask("hush")
    heard
  }

  /** The devices whose sound the canceller takes for the speakers' (its own ports: the room's are `room-speakers`). */
  def reference: List[String] = stage.links.toList.filter(_._1.matches("everyui-echo-.*-speakers:input.*")).flatMap(_._2)
    .map(_.takeWhile(_ != ':')).distinct
}

object HeardApp {
  /** A person, or an echo not cancelled, is heard over `spoken`; an echo cancelled is under `cancelled`, in decibels. */
  val spoken: Long = -35L
  val cancelled: Long = -50L
}

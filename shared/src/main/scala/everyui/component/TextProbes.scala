package everyui.component

import everyui.render.Platform
import everyui.text.TextRun
import reactify.*

/** Words measured out of sight, once, for how wide they are, and what measured them let go: a paragraph's lines each on
  * one line (how narrow a chat's bubble may be), a table's cells on one line and a word to a line (how wide its
  * columns are). The probes (`RichText`s set as the words are drawn, so they measure as the words do) go in a container
  * of their own in `owner`, which takes no room and is not drawn, so they inherit what the words do; they are read with
  * the turn's other sizes where the platform reads sizes in a batch (the web), and once each has been read in the faces
  * its words are drawn in (`RenderNode.textMeasurable`) only the numbers are kept (`widths`) and they are taken apart,
  * on the next turn, what this one still has for them heard first. A twin kept beside each line for as long as it
  * showed cost as much again as the line. A probe whose face is still coming is kept until it has been read in it, as
  * it measures again once it has (`RichText`).
  *
  * Words that keep changing (an answer streaming in, `follow`) keep their probes while they do, each line's runs
  * written into the probe already measuring it, so a line that did not change is not measured again and none is made
  * again: they are let go once the words have rested for `TextProbes.rest` seconds. */
private[everyui] class TextProbes(owner: Container) {
  /** How wide each probe last measured was, in the order they were given: none until every one has been read. */
  val widths: Var[Option[Vector[Double]]] = owner.own(Var[Option[Vector[Double]]](None))
  private var box: Option[Container] = None
  private var probes: Vector[RichText] = Vector.empty
  // (the probes being put in place: a platform that reads sizes as they are asked for reads them there)
  private var placing = false
  private val noted: () => Unit = () => ()
  // when `follow` was last asked, and whether the probes are kept while the words change
  private var asked = Double.NegativeInfinity
  private var changing = false
  private var resting = false

  /** The container the probes being measured are in, while there are some: whatever `owner` sets its children to
    * keeps it. */
  def held: Vector[Component] = box.toVector

  /** `made` measured in place of whatever was being measured; `fresh`, the widths there were forgotten until then (the
    * words are other lines now), else kept until these are read. */
  def measure(made: Vector[RichText], fresh: Boolean = false): Unit = {
    drop()
    if (fresh) widths @= None
    if (made.isEmpty) widths @= Some(Vector.empty)
    else if (!owner.takenApart) {
      val b = new Container {
        size.width @= 0.0
        size.height @= 0.0
        visible @= false
        copyAs @= "none"
      }
      probes = Vector.empty
      box = Some(b)
      placing = true
      try {
        add(made)
        owner.children += b
      } finally placing = false
      check()
    }
  }

  /** `lines` measured, each line's runs in a probe `make` makes: where the words changed within `TextProbes.rest`
    * seconds of the last time, the probes still held take them in place (those whose runs are the same measure
    * nothing again), more made or the last let go as the lines grow or shrink in number, and they are held until the
    * words rest. `fresh` is as `measure`'s. */
  def follow(lines: Vector[List[TextRun]], make: List[TextRun] => RichText, fresh: Boolean): Unit = {
    val now = Platform.ticks()
    changing = now - asked < TextProbes.rest * 1000.0
    asked = now
    if (box.isEmpty || lines.isEmpty || owner.takenApart) measure(lines.map(make), fresh)
    else {
      // (not let go on the next turn, as it was to be: these words are still to be read)
      leaving = None
      if (fresh) widths @= None
      val n = math.min(lines.size, probes.size)
      var i = 0
      while (i < n) {
        // (a line that is the one it measured, as a streaming answer's lines before its last are, written nothing)
        if (!(probes(i).runs.get eq lines(i))) probes(i).runs @= lines(i)
        i += 1
      }
      if (probes.size > lines.size) {
        val gone = probes.drop(lines.size)
        probes = probes.take(lines.size)
        box.get.children @= probes
        gone.foreach(_.dispose())
      }
      else if (lines.size > probes.size) {
        placing = true
        try add(lines.drop(probes.size).map(make)) finally placing = false
      }
      check()
    }
  }

  /** Whatever is being measured let go, unread. */
  def dispose(): Unit = drop()

  // `made` added to the probes, each heard as it is read
  private def add(made: Vector[RichText]): Unit = {
    made.foreach { p =>
      p.measured.known.attach(_ => check())
      p.size.width.attach(_ => check())
    }
    probes = probes ++ made
    box.get.children ++= made
  }

  // every probe read, in its faces: the numbers kept, and the probes let go on the next turn (or, while the words keep
  // changing, once they rest). Not at once: a change that runs through a long chain of values runs the rest flat once
  // the stack unwinds (reactify), so the words, face and size a probe was given may reach its node, and be read, after
  // it already read once without them, still in this turn; kept till the next, it is heard again then (an Android
  // phone's chat had a message a letter wide, every letter on a line of its own, from a probe read before its words
  // were in it and let go at once)
  private def check(): Unit = if (!placing && probes.nonEmpty && TextProbes.allRead(probes, noted)) {
    // (the widths made again only where one changed: each probe read heard here, at every token of an answer)
    if (!widths().exists(w => TextProbes.same(w, probes))) widths @= Some(probes.map(_.size.width()))
    if (changing) rest()
    else if (!leaving.exists(b => box.exists(_ eq b))) {
      val those = box
      leaving = those
      Platform.later(() => if (box.exists(b => those.exists(_ eq b)) && leaving.exists(b => those.exists(_ eq b))) drop())
    }
  }
  // the probes' container to be let go on the next turn
  private var leaving: Option[Container] = None

  // the probes let go once the words have rested: one timer at a time, waiting again for as long as they did not
  private def rest(): Unit = if (!resting) {
    resting = true
    def wait(seconds: Double): Unit = Platform.after(seconds, () => {
      val quiet = (Platform.ticks() - asked) / 1000.0
      if (box.isEmpty || owner.takenApart) {
        // (taken apart with its owner)
        resting = false
        probes = Vector.empty
        box = None
      }
      else if (quiet >= TextProbes.rest) {
        resting = false
        changing = false
        drop()
      }
      else wait(TextProbes.rest - quiet)
    })
    wait(TextProbes.rest)
  }

  private def drop(): Unit = {
    val gone = box
    probes = Vector.empty
    box = None
    gone.foreach { b =>
      owner.children -= b
      b.dispose()
    }
  }
}

object TextProbes {
  // whether every one of `probes` has been read, in its faces
  private def allRead(probes: Vector[RichText], noted: () => Unit): Boolean = {
    var i = 0
    while (i < probes.size && probes(i).measured.known() && probes(i).node.textMeasurable(noted)) i += 1
    i == probes.size
  }

  // whether `widths` are what `probes` read
  private def same(widths: Vector[Double], probes: Vector[RichText]): Boolean = widths.size == probes.size && {
    var i = 0
    while (i < probes.size && widths(i) == probes(i).size.width()) i += 1
    i == probes.size
  }

  /** How long, in seconds, words that keep changing must rest before their probes are let go (`TextProbes.follow`). */
  val rest: Double = 1.0
}

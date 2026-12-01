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
  * again: they are let go once the words have rested for `TextProbes.rest` seconds, or once they are done (`settle`).
  * Where they share a `shelf` (a view's paragraphs), what one lets go, read, stays where it is, lent to the next to
  * measure in (`ProbeShelf`): a paragraph coming into an answer writes its lines into the probes one before it made,
  * rather than making a container and probes of its own and changing its children for them. */
private[everyui] class TextProbes(owner: Container, shelf: ProbeShelf = null) {
  /** How wide each probe last measured was, in the order they were given: none until every one has been read. */
  val widths: Var[Option[Vector[Double]]] = owner.own(Var[Option[Vector[Double]]](None))
  // the container the probes measuring now are in: this one's own, in `owner`'s children, or one lent to it (`lent`),
  // in another's
  private var box: Option[Container] = None
  private var lent: ProbeSet = null
  private var probes: Vector[RichText] = Vector.empty
  // what hears each probe read, two for each (`ProbeHeard`): pointed at whatever measures in it now
  private var heards: Vector[ProbeHeard[?]] = Vector.empty
  // its own containers it let go of and the shelf keeps where they are, in `owner`'s children, for others
  private var hosted: List[ProbeSet] = Nil
  // whether `owner` being taken apart is heard (`gone`): once it lends or borrows a set
  private var hearsGone = false
  // (the probes being put in place: a platform that reads sizes as they are asked for reads them there)
  private var placing = false
  private val noted: () => Unit = () => ()
  // when `follow` was last asked, and whether the probes are kept while the words change
  private var asked = Double.NegativeInfinity
  private var changing = false
  private var resting = false

  /** Whether `owner` puts the container in its children itself, with its own, and says so (`placed`): set while it is
    * made, so that it changes its children once rather than twice. */
  private[everyui] var waits = false

  /** The container put in place by `owner` (`waits`): the probes read from now on. */
  def placed(): Unit = check()

  /** The containers of probes in `owner`'s children, while there are some: whatever `owner` sets its children to keeps
    * them. */
  def held: Vector[Component] = {
    var all: Vector[Component] = if (lent == null) box.toVector else Vector.empty
    var rest = hosted
    while (rest.nonEmpty) {
      all = all :+ rest.head.box
      rest = rest.tail
    }
    all
  }

  /** Whether `c` is one of `held`. */
  def holds(c: Component): Boolean =
    (lent == null && box.exists(_ eq c)) || hosted.exists(_.box eq c)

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
        if (!waits) owner.children += b
      } finally placing = false
      if (!waits) check()
    }
  }

  /** `lines` measured, each line's runs in a probe `make` makes: where the words changed within `TextProbes.rest`
    * seconds of the last time, the probes still held take them in place (those whose runs are the same measure
    * nothing again), more made or the last let go as the lines grow or shrink in number, and they are held until the
    * words rest. Where none are held and the `shelf` has some to lend, they are measured in where they are, each made
    * to measure as `make`'s would (`suit`) and given its line. `fresh` is as `measure`'s. */
  def follow(lines: Vector[List[TextRun]], make: List[TextRun] => RichText, fresh: Boolean,
             suit: RichText => Unit = TextProbes.asMade): Unit = {
    val now = Platform.ticks()
    changing = now - asked < TextProbes.rest * 1000.0
    asked = now
    val taken = box.isEmpty && lines.nonEmpty && !owner.takenApart && shelf != null && shelf.lend(this)
    if (box.isEmpty || lines.isEmpty || owner.takenApart) measure(lines.map(make), fresh)
    else {
      // (not let go on the next turn, as it was to be: these words are still to be read)
      leaving = None
      if (fresh) widths @= None
      val n = math.min(lines.size, probes.size)
      var i = 0
      while (i < n) {
        if (taken) suit(probes(i))
        // (a line that is the one it measured, as a streaming answer's lines before its last are, written nothing)
        if (!(probes(i).runs.get eq lines(i))) probes(i).runs @= lines(i)
        i += 1
      }
      if (probes.size > lines.size) {
        val gone = probes.drop(lines.size)
        probes = probes.take(lines.size)
        heards = heards.take(lines.size * 2)
        box.get.children @= probes
        gone.foreach(_.dispose())
      }
      else if (lines.size > probes.size) {
        placing = true
        try add(lines.drop(probes.size).map(make)) finally placing = false
      }
      if (!waits) check()
    }
  }

  /** The words are done changing (a paragraph an answer went on past): the probes let go on the turn after they are
    * read, as words that do not change have them, rather than once they rest, and lent from the `shelf` to the next.
    * (Not at once: what they were last given may still be on its way to them in this turn, `check`, and the next to
    * write into them would put it by, its read never heard.) */
  def settle(): Unit = if (changing) {
    changing = false
    check()
  }

  /** Whatever is being measured let go, unread. */
  def dispose(): Unit = drop()

  // whether `owner` has been taken apart
  private[component] def ownerGone: Boolean = owner.takenApart

  // set `s` lent from the shelf, its probes measured in where they are, in another's children
  private[component] def borrow(s: ProbeSet): Unit = {
    hearGone()
    lent = s
    box = Some(s.box)
    probes = s.probes
    heards = s.heards
  }

  // set `s`, made here and kept on the shelf, measured in here again as this one's own
  private[component] def reclaim(s: ProbeSet): Unit = {
    hosted = hosted.filterNot(_ eq s)
    box = Some(s.box)
    probes = s.probes
    heards = s.heards
    point(this)
  }

  // set `s`, lent to this, this one's own now, its host being taken apart: put in `owner`'s children, out of the host's
  private[component] def inherit(s: ProbeSet): Unit = if (lent eq s) {
    lent = null
    placing = true
    try owner.children += s.box finally placing = false
  }

  // set `s`, kept by the shelf where it is, let go: out of `owner`'s children, and taken apart
  private[component] def release(s: ProbeSet): Unit = {
    hosted = hosted.filterNot(_ eq s)
    if (!owner.takenApart) owner.children -= s.box
    s.box.dispose()
  }

  // `owner` taken apart heard, once: a set lent to it given back, and one it made that is lent to another goes to that one
  // (`ProbeShelf.hostGone`), any other with it
  private def hearGone(): Unit = if (!hearsGone) {
    hearsGone = true
    owner.onDispose(() => {
      if (lent != null) drop()
      val all = hosted
      hosted = Nil
      all.foreach(s => shelf.hostGone(s))
    })
  }

  // a probe read, as heard (`ProbeHeard`)
  private[component] def heard(): Unit = check()

  private def point(to: TextProbes): Unit = {
    var i = 0
    while (i < heards.size) {
      heards(i).to = to
      i += 1
    }
  }

  // `made` added to the probes, each heard as it is read
  private def add(made: Vector[RichText]): Unit = {
    var hs = heards
    var i = 0
    while (i < made.size) {
      val p = made(i)
      val known = new ProbeHeard[Boolean](this)
      val wide = new ProbeHeard[Double](this)
      p.measured.known.reactions += known
      p.size.width.reactions += wide
      hs = hs :+ known :+ wide
      i += 1
    }
    heards = hs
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
        // (taken apart with its owner, or let go already: `settle`)
        resting = false
        if (owner.takenApart) drop()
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

  // the probes let go: one lent given back to the shelf; one of its own read kept where it is for others where the
  // shelf has room, else (or still to be read, or with its owner taken apart) out of the children and taken apart
  private def drop(): Unit = {
    val gone = box
    val those = probes
    val hs = heards
    val was = lent
    probes = Vector.empty
    heards = Vector.empty
    box = None
    lent = null
    if (was != null) shelf.back(was, those, hs)
    else gone.foreach { b =>
      val kept = if (shelf != null && !b.takenApart && !owner.takenApart && those.nonEmpty &&
        TextProbes.allRead(those, noted)) shelf.host(this, b, those, hs) else null
      if (kept != null) {
        hosted = kept :: hosted
        hearGone()
      }
      else {
        if (!owner.takenApart) owner.children -= b
        b.dispose()
      }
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

  // a probe taken as it was made
  private val asMade: RichText => Unit = _ => ()

  /** How long, in seconds, words that keep changing must rest before their probes are let go (`TextProbes.follow`). */
  val rest: Double = 1.0
}

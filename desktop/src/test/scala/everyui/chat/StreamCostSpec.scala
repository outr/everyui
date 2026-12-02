package everyui.chat

import everyui.component.{Component, Container}
import everyui.focus.Focus
import everyui.kit.TabGroups
import everyui.markdown.{MarkdownStream, MarkdownView}
import everyui.render.{Platform, TextSelection}
import everyui.{FxSpec, ui}
import reactify.*

/** A reply streaming into a chat costs about its own words a token: counted in bytes allocated (the least of three
  * runs, as SeamCostSpec counts, the JIT warmed first) and in work counted, never in time. Its Markdown is parsed from
  * where it can have changed (`MarkdownStream`, `Inlines.resume`), so a token at the end of a long reply costs its last
  * line and a cell for each piece before it, not the whole parsed again; drawn into a transcript it costs a bounded
  * number of bytes on the FX thread, everything JavaFX lays out for its line among them (93 KB a token, then 22, now
  * 19); the transcript lays out and measures the growing row alone, however many rows it shows; an entry added to it
  * costs that entry whether it holds 10 or 300 (`VirtualList.reindex` and `Transcript.reshow` take entries added at the
  * end in place); a new paragraph costs a bounded number of bytes, its lines measured in the probes a paragraph before
  * it let go (`ProbeShelf`), and no more as there are more before it (`NaturalWidth`); a reply streaming into a tab
  * behind another costs next to nothing and shows all of it as the tab comes to the front; and words selected in what
  * streamed before stay selected as more comes. */
class StreamCostSpec extends FxSpec {
  private val you = Participant("u-you", "You")
  private val agent = Participant("agent-coder", "Coder")
  private val reply = "The build is green on every platform. I read the failing spec first, then the change that " +
    "broke it: the frame clock asked for a tick while the window was hidden, and the tick never came. Here is the " +
    "fix, with a spec that holds the window hidden for a second and checks that nothing waits on it.\n\n" +
    "- `Frames.request` asks only while the window is shown\n- the spec runs on every backend\n\n" +
    "```scala\nif (shown) Platform.nextFrame(step)\n```\n"
  // a long answer, a line at a time, as a chat's messages break them: forty lines of a paragraph
  private val long = (1 to 40).map(i => "Line " + i + " of the answer goes on with *some* words and `code` here.")
    .mkString("\n")
  private val bean = java.lang.management.ManagementFactory.getThreadMXBean.asInstanceOf[com.sun.management.ThreadMXBean]

  private def tokens(text: String, size: Int = 6): Vector[String] =
    (size to text.length by size).toVector.appended(text.length).distinct.map(text.substring(0, _))

  // the least of three runs of `f`, warmed once first: a method compiled again under a busy machine puts back the
  // objects it had done away with, which is the JIT's allocation and not the work's
  private def least(f: () => Long): Long = {
    f()
    math.min(f(), math.min(f(), f()))
  }

  private def chat(entries: Var[Vector[ChatEntry]]): ChatView = fx {
    val v = new ChatView(entries)
    v.size.width @= 1300.0
    v.size.height @= 800.0
    v
  }

  private def history(n: Int): Vector[ChatEntry] = (0 until n).toVector.map { i =>
    if (i % 2 == 0) ChatEntry.message("y" + i, you, self = true, "And the Android side?", Some(1790000000000L + i))
    else ChatEntry.message("c" + i, agent, self = false, reply, Some(1790000000000L + i))
  }

  private def streaming(entries: Var[Vector[ChatEntry]], id: String): ChatEntry.Message = fx {
    val m = ChatEntry.message(id, agent, self = false, time = Some(1790000100000L), streaming = true)
    entries @= entries() :+ m
    m
  }

  // each of `words` given to `m` as a socket's token is, a frame apart, and the FX thread's bytes for all of them
  private def streamed(m: ChatEntry.Message, words: Vector[String]): Long = {
    val id = fx(Thread.currentThread().threadId())
    fx(())
    val before = bean.getThreadAllocatedBytes(id)
    words.foreach { w =>
      fx(m.text @= w)
      Thread.sleep(20L)
      fx(())
    }
    fx(())
    bean.getThreadAllocatedBytes(id) - before
  }

  private def onScreen[T](c: Component)(test: => T): T = {
    fx {
      ui.children.clear()
      ui.children += c
    }
    try test finally fx {
      ui.children.clear()
      c.dispose()
      Focus.focused @= None
    }
  }

  "A reply streaming in" should {
    "be parsed at the cost of its own words a token, at its end a fraction of the whole parsed again" in {
      val words = tokens(long)
      val half = words.size / 2
      def parsed(from: Int, until: Int): Long = {
        val stream = new MarkdownStream
        stream.update(words(from - 1))
        val before = bean.getCurrentThreadAllocatedBytes
        var i = from
        while (i < until) {
          stream.update(words(i))
          i += 1
        }
        (bean.getCurrentThreadAllocatedBytes - before) / (until - from)
      }
      val early = least(() => parsed(1, half))
      val late = least(() => parsed(half, words.size))
      val whole = least { () =>
        val before = bean.getCurrentThreadAllocatedBytes
        everyui.markdown.Markdown.parse(long)
        bean.getCurrentThreadAllocatedBytes - before
      }
      info(s"a token parsed: $early bytes in the first half of a ${long.length}-character answer, $late in the " +
        s"second; the whole parsed at once $whole")
      early should be < 4500L
      // the end of a long answer costs its last line and a cell for each piece before it, not the whole parsed again
      late should be < whole / 8
    }

    "parse and draw a token at the end of a 40-line paragraph at about the cost of one early in it" in {
      // the tokens that only grow a line of the 3rd and 4th lines against those of the 38th to the 40th, each counted
      // alone (one that brings a line break parses the paragraph's lines again, counted apart)
      val words = tokens(long)
      def grows(i: Int): Boolean = i > 0 && words(i).lastIndexOf('\n') == words(i - 1).lastIndexOf('\n')
      def within(from: String, until: Int): IndexedSeq[Int] = words.indices.filter { i =>
        i > 0 && words(i - 1).length >= long.indexOf(from) + 6 && words(i).length <= until
      }
      val early = within("Line 3 ", long.indexOf("Line 5 "))
      val late = within("Line 38 ", long.length)
      // the bytes of each token of `at` that `counted` says, all of them given in turn, and of each token that breaks a line
      def each(at: IndexedSeq[Int], give: Int => Unit, bytes: () => Long): (Long, Long) = {
        var grew, grewN, broke, brokeN = 0L
        at.foreach { i =>
          val before = bytes()
          give(i)
          val b = bytes() - before
          if (grows(i)) {
            grew += b
            grewN += 1
          } else {
            broke += b
            brokeN += 1
          }
        }
        (grew / math.max(1L, grewN), broke / math.max(1L, brokeN))
      }
      def parsed(at: IndexedSeq[Int]): (Long, Long) = {
        val stream = new MarkdownStream
        stream.update(words(at.head - 1))
        each(at, i => stream.update(words(i)), () => bean.getCurrentThreadAllocatedBytes)
      }
      def leastOf(f: () => (Long, Long)): (Long, Long) = {
        f()
        val runs = List(f(), f(), f())
        (runs.map(_._1).min, runs.map(_._2).min)
      }
      val (parseEarly, breakEarly) = leastOf(() => parsed(early))
      val (parseLate, breakLate) = leastOf(() => parsed(late))
      // drawn in a message's words, measured as a chat's are (`MessageMarkdown`)
      def drawn(at: IndexedSeq[Int]): (Long, Long) = {
        val shown = Var(words(at.head - 1))
        val m = fx(new MessageMarkdown(shown, Val(560.0)))
        onScreen(m) {
          Thread.sleep(100L)
          val id = fx(Thread.currentThread().threadId())
          fx(())
          each(at, i => {
            fx(shown @= words(i))
            fx(())
          }, () => bean.getThreadAllocatedBytes(id))
        }
      }
      val (drawEarly, _) = leastOf(() => drawn(early))
      val (drawLate, _) = leastOf(() => drawn(late))
      info(s"a token growing a line of a 40-line paragraph, parsed: $parseEarly bytes at its 3rd and 4th lines, " +
        s"$parseLate at its 38th to 40th (a token breaking a line: $breakEarly and $breakLate); parsed and drawn in a " +
        s"message's words: $drawEarly and $drawLate")
      // a cell for each piece before it was 5.5 KB more at the 40th line
      parseLate should be < parseEarly + 1000L
    }

    "cost the FX thread a bounded number of bytes a token in a transcript" in {
      val entries = Var(history(8))
      val view = chat(entries)
      onScreen(view) {
        eventually(view.transcript.list.rows.nonEmpty) shouldBe true
        var n = 0
        val words = tokens(reply)
        val each = least { () =>
          n += 1
          val m = streaming(entries, "s" + n)
          Thread.sleep(200L)
          val bytes = streamed(m, words)
          fx(m.streaming @= false)
          bytes / words.size
        }
        info(s"a token of the reply: $each bytes on the FX thread, JavaFX's text layout among them (93 KB, then 22.5)")
        each should be < 30000L
      }
    }

    "lay out and measure the growing row alone, however many rows show" in {
      def work(rows: Int): (Int, Int) = {
        val entries = Var(history(rows))
        val view = chat(entries)
        onScreen(view) {
          eventually(view.transcript.list.rows.nonEmpty) shouldBe true
          val m = streaming(entries, "s")
          Thread.sleep(300L)
          fx(())
          val words = tokens(long.take(600), 6)
          fx {
            everyui.perf.PerfCounters.on = true
            everyui.perf.PerfCounters.reset()
          }
          words.foreach { w =>
            fx(m.text @= w)
            Thread.sleep(20L)
            fx(())
          }
          fx(())
          val counts = fx(everyui.perf.PerfCounters.counts.toMap)
          fx {
            everyui.perf.PerfCounters.reset()
            everyui.perf.PerfCounters.on = false
          }
          (counts("placed"), counts("measured"))
        }
      }
      val few = work(2)
      val many = work(14)
      info(s"containers placed and sizes measured streaming 100 tokens: $few beside 2 rows, $many beside 14")
      many._1 shouldBe few._1 +- (few._1 / 10)
      many._2 shouldBe few._2 +- (few._2 / 10)
    }


    "add an entry to a long transcript at the cost of that entry, not of the transcript" in {
      def added(n: Int): Long = {
        val entries = Var(history(n))
        val view = chat(entries)
        onScreen(view) {
          eventually(view.transcript.list.rows.nonEmpty) shouldBe true
          Thread.sleep(300L)
          var k = 0
          least { () =>
            val id = fx(Thread.currentThread().threadId())
            fx(())
            val before = bean.getThreadAllocatedBytes(id)
            (0 until 4).foreach { _ =>
              k += 1
              val next = ChatEntry.message("n" + k, you, self = true, "Next?", Some(1790000200000L + k))
              fx(entries @= entries() :+ next)
              Thread.sleep(40L)
              fx(())
            }
            (bean.getThreadAllocatedBytes(id) - before) / 4
          }
        }
      }
      val short = added(10)
      val long = added(300)
      info(s"an entry added: $short bytes on the FX thread beside 10 entries, $long beside 300 (494 KB beside 300 " +
        "before, 266 KB beside 10)")
      long.toDouble should be < short * 1.15 + 8000.0
    }

    "make a new block of a reply at a bounded cost, each measured in the probes of one before it" in {
      val entries = Var(history(4))
      val view = chat(entries)
      onScreen(view) {
        eventually(view.transcript.list.rows.nonEmpty) shouldBe true
        // each token a paragraph more, against a token that only grows the last
        val blocks = (1 to 24).map(i => (1 to i).map(j => "Paragraph " + j + " says a word.").mkString("\n\n")).toVector
        var n = 0
        // the containers of probes the reply's paragraphs measured in, each once, as the tokens came
        val boxes = scala.collection.mutable.ArrayBuffer.empty[Container]
        def costs(words: Vector[String]): Vector[Long] = {
          n += 1
          val m = streaming(entries, "b" + n)
          Thread.sleep(200L)
          val id = fx(Thread.currentThread().threadId())
          boxes.clear()
          val each = words.map { w =>
            fx(())
            val before = bean.getThreadAllocatedBytes(id)
            fx(m.text @= w)
            Thread.sleep(20L)
            fx(())
            val bytes = bean.getThreadAllocatedBytes(id) - before
            fx(probeBoxes(view, "b" + n)).foreach(b => if (!boxes.exists(_ eq b)) boxes += b)
            bytes
          }
          fx(m.streaming @= false)
          each
        }
        costs(blocks)
        val made = costs(blocks).drop(4)
        // (a paragraph measures in a container of probes one before it let go, `ProbeShelf`: a few for 24 paragraphs,
        // where each made its own; and none is left once the reply rests)
        val lent = boxes.size
        eventually(probeBoxes(view, "b" + n).isEmpty) shouldBe true
        val grown = costs((1 to 24).toVector.map(i => "Paragraph one says a word" + " and another" * i + ".")).drop(4)
        def median(v: Vector[Long]): Long = v.sorted.apply(v.size / 2)
        val block = median(made)
        val token = median(grown)
        // (the 5th to 9th paragraphs against the 20th to 24th)
        val early = median(made.take(5))
        val late = median(made.takeRight(5))
        info(s"a token making a new paragraph: $block bytes on the FX thread (the median; 66 KB, then 38), one growing " +
          s"the last: $token; the 5th to 9th paragraphs $early, the 20th to 24th $late; $lent containers of probes for " +
          "24 paragraphs")
        block should be < 50000L
        // and the blocks before it cost nothing more as there are more of them
        late.toDouble should be < early * 1.3 + 4000.0
        lent should be <= 4
      }
    }

    "cost next to nothing in a tab behind another, and show all of it as the tab comes to the front" in {
      val entries = Var(history(4))
      var made: Option[ChatView] = None
      val tabs = fx(new TabGroups[String](k => k, k => if (k == "chat") {
        val v = new ChatView(entries)
        made = Some(v)
        v
      } else new Container, k => k))
      fx {
        tabs.size.width @= 1200.0
        tabs.size.height @= 800.0
      }
      onScreen(tabs) {
        fx(tabs.open("chat"))
        eventually(made.exists(_.transcript.list.rows.nonEmpty)) shouldBe true
        val words = tokens(reply)
        // a reply streamed behind the tab, then the tab brought to the front: its tokens' bytes on the FX thread
        def behind(id: String): Long = {
          val m = streaming(entries, id)
          fx(m.text @= "Starting")
          Thread.sleep(300L)
          fx(tabs.open("other"))
          val each = streamed(m, words) / words.size
          fx(tabs.open("chat"))
          eventually(made.get.transcript.list.rows.exists(r => r.asInstanceOf[ChatRow].message.exists(v =>
            MessageWords.markdownOf(v.bubble).exists(_.content() == reply)))) shouldBe true
          each
        }
        // the least of three, after one that warms the JIT: run first, alone (a run of this spec by itself), a token
        // costs 1.5 KB the compiler takes away (about 130 bytes from the second reply on)
        val runs = (1 to 4).map(i => behind("s" + i))
        info(s"a token behind the tab: ${runs.mkString(", ")} bytes on the FX thread, reply by reply")
        runs.tail.min should be < 1000L
      }
    }

    "keep the words selected in what streamed before as more streams in" in {
      val entries = Var(history(2))
      val view = chat(entries)
      onScreen(view) {
        eventually(view.transcript.list.rows.nonEmpty) shouldBe true
        val m = streaming(entries, "s")
        val words = tokens(reply)
        val firstPart = words.indexWhere(_.contains("- the spec"))
        words.take(firstPart).foreach(w => fx(m.text @= w))
        eventually(markdownOf(view, "s").exists(_.children().size >= 2)) shouldBe true
        // the reply's first paragraph and its list selected, as a drag would
        fx {
          val md = markdownOf(view, "s").get
          TextSelection.selectAll(md.children().head.node.fx)
        }
        val chosen = fx(Platform.selectedText())
        chosen should not be empty
        words.drop(firstPart).foreach { w =>
          fx(m.text @= w)
          Thread.sleep(20L)
          fx(())
        }
        eventually(markdownOf(view, "s").exists(_.content() == reply)) shouldBe true
        fx(Platform.selectedText()) shouldBe chosen
        fx(TextSelection.letGo())
      }
    }
  }

  private def markdownOf(view: ChatView, id: String): Option[MarkdownView] =
    view.transcript.list.rowAt(view.transcript.list.indexOf(id)).flatMap(_.asInstanceOf[ChatRow].message)
      .flatMap(v => MessageWords.markdownOf(v.bubble))

  // the containers of probes in message `id`'s paragraphs (`TextProbes`): what of a paragraph is not a line of words
  private def probeBoxes(view: ChatView, id: String): Vector[Container] = markdownOf(view, id).toVector.flatMap { md =>
    def under(c: Component): Vector[Container] = c match {
      case p: everyui.markdown.ParagraphView => p.children.get.collect { case k: Container => k }
      case k: Container => k.children.get.flatMap(under)
      case _ => Vector.empty
    }
    under(md)
  }
}

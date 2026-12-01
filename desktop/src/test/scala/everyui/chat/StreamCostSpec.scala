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
  * number of bytes on the FX thread, everything JavaFX lays out for its line among them (93 KB a token before, 22 now);
  * the transcript lays out and measures the growing row alone, however many rows it shows; a reply streaming into a tab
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
      early should be < 6000L
      // the end of a long answer costs its last line and a cell for each piece before it, not the whole parsed again
      late should be < whole / 4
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
        info(s"a token of the reply: $each bytes on the FX thread, JavaFX's text layout among them (93 KB before)")
        each should be < 45000L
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
        val m = streaming(entries, "s")
        fx(m.text @= "Starting")
        Thread.sleep(300L)
        fx(tabs.open("other"))
        val words = tokens(reply)
        val behind = streamed(m, words) / words.size
        info(s"a token behind the tab: $behind bytes on the FX thread")
        behind should be < 2000L
        fx(tabs.open("chat"))
        eventually(made.get.transcript.list.rows.exists(r => r.asInstanceOf[ChatRow].message.exists(v =>
          MessageWords.markdownOf(v.bubble).exists(_.content() == reply)))) shouldBe true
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
}

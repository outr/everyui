package everyui.chat

import everyui.Color
import everyui.component.{Button, Component, Container, RichText, Row, TextView}
import everyui.event.Pointer
import everyui.focus.Focus
import everyui.i18n.Direction
import javafx.scene.input.KeyCode
import reactify.*

/** Each of the ready-made looks (`Transcript.looks`: bubbles, plain rows and compact), set as a transcript's
  * `conversationLook`, on the desktop's real nodes, with all that EveryUI keeps whatever the look: words selected
  * across messages; the actions bar shown as the pointer rests, by the bubble piece's box, and reached by the keys; a
  * press target the app puts in the header put in the focus chain first (`PieceCtx.stop`), pressed with Enter, on to
  * the message's own actions and back, and left with Up; highlights marked in EveryUI's words and in words drawn from
  * nothing (`MessagePieces.marked`); words arriving as they stream; each row read out as in bubbles; everything
  * mirrored right to left; and every kind of row placed as the look's `RowPlaces` says, within the row: the app's
  * card, a tool call, reasoning and somebody at work in line with the look's messages, their face at the size and place a
  * message's has, a note with its time and the day's separator in the middle. Compact on a phone (390) puts the
  * header over the words, wider on their first line. */
class ConversationLookSpec extends LookSpecSupport {
  private val red = Color.fromHex("#e5484d")
  private val reply: String = "Groups are ready. Shall I start with group 1? It is the smaller one.\n\n" +
    "- `Socket.scala` backs off\n- Do you want the old flag kept?"
  private val questions = Vector("Shall I start with group 1?", "Do you want the old flag kept?")
    .map(MessageHighlight(_, label = "Question for you"))

  // somebody else's run of two, one's own, and another's
  private def talk(): Vector[ChatEntry] = Vector(
    ChatEntry.message("k0", ada, self = false, "The socket drops after a minute idle.", time = Some(t0)),
    ChatEntry.message("k1", ada, self = false, "I ran the tests again and they pass.", time = Some(t0 + minute)),
    ChatEntry.message("k2", me, self = true, "Good. Ship it.", time = Some(t0 + 2 * minute)),
    ChatEntry.message("k3", bo, self = false, long, time = Some(t0 + 3 * minute)))

  // the first line of words drawn under `c`
  private def firstText(c: Component): RichText = onFx(texts(c).head)

  // whether `c` draws something of its own: a leaf (words, an icon), or a box with a fill or an edge
  private def draws(c: Component): Boolean = c match {
    case k: Container => k.children().isEmpty || !(k.backgroundColor() == Color.Clear) || k.borderWidth() > 0.0
    case _ => true
  }
  /** Where what `c` draws starts across `from`, faces aside, left to right. */
  private def startOf(c: Component, from: Component): Double = onFx {
    val drawn = allBut(c, _.isInstanceOf[Avatar]).filter(x => !(x eq c) && showing(x, c) && x.size.width() > 0.5 &&
      x.size.height() > 0.5 && draws(x))
    drawn.map(x => x.absoluteLeft - from.absoluteLeft).min
  }
  /** The face of somebody at work, in the row showing `key`, from its corner: left, top, width, height. */
  private def workingFace(t: Transcript, key: String): (Double, Double, Double, Double) = {
    val r = row(t, key)
    rel(onFx(all(r).collectFirst { case a: Avatar if showing(a, r) => a }.get), r)
  }
  /** Where what `c` draws ends across `from`. */
  private def endOf(c: Component, from: Component): Double = onFx {
    val drawn = all(c).filter(x => !(x eq c) && showing(x, c) && x.size.width() > 0.5 && draws(x))
    drawn.map(x => x.absoluteLeft - from.absoluteLeft + x.size.width()).max
  }

  looks.foreach { case (name, look) =>
    s"A transcript in $name" should {
      "let words be selected across messages, and Select all take every message's" in {
        val t = transcript(Var(talk()), Some(look), 600.0, 500.0)
        onScreen(t) {
          settle(t)
          val first = firstText(wordsOf(view(t, "k0")))
          val second = firstText(wordsOf(view(t, "k1")))
          val (x, y, _, h) = fx((first.absoluteLeft, first.absoluteTop, first.size.width(), first.size.height()))
          val (x2, y2, w2, h2) =
            fx((second.absoluteLeft, second.absoluteTop, second.size.width(), second.size.height()))
          drag(x + 1.0, y + h / 2.0, x2 + w2 * 0.6, y2 + h2 / 2.0)
          val chosen = selected()
          chosen should startWith("The socket drops")
          chosen should include("I ran the tests")
          fx(t.list.selectText())
          selected() should (include("The socket drops") and include("Good. Ship it.") and include("A reply long"))
        }
      }

      "show the actions bar by the bubble's box as the pointer rests, and reach it by the forward arrow" in {
        val t = transcript(Var(talk()), Some(look))
        onScreen(t) {
          settle(t)
          List("k1", "k2").foreach { id =>
            hover(t, id)
            eventually(barShows(t, id)) shouldBe true
            val v = view(t, id)
            val (bl, bt, bw, bh) = rel(v.box, t)
            val (al, at, aw, ah) = fx {
              val b = t.actions.get
              (b.absoluteLeft - t.absoluteLeft, b.absoluteTop - t.absoluteTop, b.size.width(), b.size.height())
            }
            // beside the box, away from its edge, or on its corner where there is no room
            val after = math.abs(al - (bl + bw + MessageActions.gap)) <= 0.5
            val before = math.abs(al + aw - (bl - MessageActions.gap)) <= 0.5
            val corner = math.abs(al + aw - (bl + bw)) <= 0.5 || math.abs(al - bl) <= 0.5
            (after || before || corner) shouldBe true
            at should be >= bt - ah
            at should be <= bt + bh
          }
          // the keys: the cursor on a message shows them, the forward arrow goes onto them, Escape back
          leave(t)   // (the pointer's message comes first while it is over one)
          fx(Pointer.usedAt = -1.0e9)
          fx(t.focus())
          fx(t.list.current @= Some("k1"))
          eventually(barShows(t, "k1")) shouldBe true
          press(KeyCode.RIGHT)
          eventually(Focus.focused().exists(f => t.actions.exists(_.actionButtons.headOption.exists(_ eq f)))) shouldBe
            true
          press(KeyCode.ESCAPE)
          eventually(Focus.focused().exists(_ eq t.list)) shouldBe true
          fx(t.list.current()) shouldBe Some("k1")
        }
      }

      "put a press target of the app's in the header first in the message's focus chain" in {
        var pressed: List[String] = Nil
        fx(MessageView.parts.header.decorate("pin") { (c, h) =>
          if (c.m.id == "k3") Row(4.0, middle = true)(h, c.stop(new Button("Pin", () => pressed = pressed :+ c.m.id)))
          else h
        })
        val entries = Var(talk())
        entries().collectFirst { case m: ChatEntry.Message if m.id == "k3" => m }.get.actions @=
          List(MessageAction(everyui.font.MaterialIcon.VisibilityOff, "Ignore", () => pressed = pressed :+ "ignore"))
        val t = transcript(entries, Some(look))
        onScreen(t) {
          settle(t)
          val v = view(t, "k3")
          val pin = onFx(all(v).collectFirst { case b: Button if words(b).contains("Pin") => b }.get)
          fx(pin.focusable()) shouldBe true
          fx(Pointer.usedAt = -1.0e9)
          fx(t.focus())
          fx(t.list.current @= Some("k3"))
          // the header's first, then on to the message's own under the bubble
          press(KeyCode.RIGHT)
          eventually(Focus.focused().exists(_ eq pin)) shouldBe true
          press(KeyCode.ENTER)
          eventually(pressed == List("k3")) shouldBe true
          press(KeyCode.RIGHT)
          eventually(Focus.focused().exists(f => v.actionButtons.headOption.exists(_ eq f))) shouldBe true
          // and back, and Up out to the transcript
          press(KeyCode.LEFT)
          eventually(Focus.focused().exists(_ eq pin)) shouldBe true
          press(KeyCode.UP)
          eventually(Focus.focused().exists(_ eq t.list)) shouldBe true
          // no other message has it
          onFx(all(view(t, "k1")).exists { case b: Button => words(b).contains("Pin"); case _ => false }) shouldBe false
        }
      }

      "mark highlights in EveryUI's words, and in words drawn from nothing with MessagePieces.marked" in {
        val m = ChatEntry.message("h1", bo, self = false, reply, time = Some(t0))
        m.highlights @= questions
        val t = transcript(Var[Vector[ChatEntry]](Vector(m)), Some(look))
        onScreen(t) {
          settle(t)
          eventually(markedNow(view(t, "h1")).size == 2) shouldBe true
          onFx(markedNow(view(t, "h1"))) shouldBe questions.map(_.text)
          // words drawn from nothing, marked from what they are handed
          fx(MessageView.parts.words.render @= (w => MessagePieces.marked(w)))
          settle(t)
          eventually(markedRuns(view(t, "h1")).size == 2) shouldBe true
          onFx(markedRuns(view(t, "h1"))) shouldBe questions.map(_.text)
          // and changed in place
          fx(m.highlights @= questions.take(1))
          eventually(markedRuns(view(t, "h1")).size == 1) shouldBe true
        }
      }

      "take the words as they stream in, the spinner under them until they are whole" in {
        val m = ChatEntry.message("s1", bo, self = false, time = Some(t0), streaming = true)
        val t = transcript(Var[Vector[ChatEntry]](Vector(ChatEntry.message("s0", ada, self = false, "Go on",
          time = Some(t0)), m)), Some(look))
        onScreen(t) {
          settle(t)
          val text = "Here is where things stand: two TODOs remain, and one test fails."
          (1 to text.length by 7).foreach(i => fx(m.text @= text.take(i)))
          fx(m.text @= text)
          eventually(words(view(t, "s1")).exists(_.contains("one test fails."))) shouldBe true
          fx(view(t, "s1").spinning.nonEmpty) shouldBe true
          fx(m.streaming @= false)
          settle(t)
          eventually(view(t, "s1").spinning.isEmpty) shouldBe true
          words(view(t, "s1")).exists(_.contains("one test fails.")) shouldBe true
        }
      }

      "read every row out as it is read in bubbles" in {
        def flow(): Vector[ChatEntry] = talk() ++ Vector(
          ChatEntry.activity("a1", "Ran the test suite", ActivityStatus.Succeeded, time = Some(t0 + 4 * minute)),
          ChatEntry.thinking("t1", t0 + 5 * minute, "Two blockers.", Some(4000L)),
          ChatEntry.marker("n1", "Topic renamed", Some(t0 + 6 * minute)),
          ChatEntry.custom("c1", () => new Container {
            size.width @= 300.0
            size.height @= 60.0
          }, Some(t0 + 7 * minute)))
        def said(t: Transcript): Map[String, String] = fx(flow().map(_.id).map(id =>
          id -> t.list.rowAt(t.list.indexOf(id)).map(_.semantics().label).getOrElse("")).toMap)
        val plain = transcript(Var(flow()), Some(Transcript.looks.bubbles))
        val inBubbles = onScreen(plain) {
          settle(plain)
          said(plain)
        }
        val t = transcript(Var(flow()), Some(look))
        onScreen(t) {
          settle(t)
          said(t) shouldBe inBubbles
          inBubbles("k0") should include("Ada")
          inBubbles("k0") should include("The socket drops")
        }
      }

      "mirror right to left" in {
        val width = 800.0
        // where the face, the header and the bubble of each message are, and the card, across the row
        def spans(t: Transcript): Map[String, (Double, Double)] = onFx {
          val messages = List("k0" -> "Ada", "k1" -> "Ada", "k2" -> "Me", "k3" -> "Bo").flatMap { case (id, who) =>
            val v = view(t, id)
            val r = row(t, id)
            def across(c: Component): (Double, Double) = {
              val (l, _, w, _) = rel(c, r)
              (l, l + w)
            }
            List(Some(id + " box" -> across(v.box)), faceOf(v).map(f => id + " face" -> across(f)),
              nameOf(v, who).filter(n => showing(n, v)).map(n => id + " name" -> across(n)))
              .flatten
          }
          val card = {
            val r = row(t, "c1")
            val c = all(r).collectFirst { case cv: CustomView => cv.component }.get
            val (l, _, w, _) = rel(c, r)
            "c1" -> (l, l + w)
          }
          (messages :+ card).toMap
        }
        def flow(): Vector[ChatEntry] = talk() :+ ChatEntry.custom("c1", () => new Container {
          size.width @= 300.0
          size.height @= 60.0
        })
        val ltr = transcript(Var(flow()), Some(look), width)
        val leftToRight = onScreen(ltr) {
          settle(ltr)
          spans(ltr)
        }
        fx(Direction.set(true))
        val rtl = transcript(Var(flow()), Some(look), width)
        onScreen(rtl) {
          settle(rtl)
          val rightToLeft = spans(rtl)
          rightToLeft.keySet shouldBe leftToRight.keySet
          leftToRight.foreach { case (k, (l, r)) =>
            withClue(k + ": ") {
              rightToLeft(k)._1 shouldBe (width - r) +- 0.5
              rightToLeft(k)._2 shouldBe (width - l) +- 0.5
            }
          }
        }
      }

      "place the app's card, a tool call, reasoning, a note, the day and somebody at work as the look says" in {
        val width = 800.0
        val day = 86400000L
        val entries = Var[Vector[ChatEntry]](Vector(
          ChatEntry.message("p0", ada, self = false, "Yesterday's words", time = Some(t0 - day)),
          ChatEntry.message("p1", ada, self = false, "Morning!", time = Some(t0)),
          ChatEntry.activity("pa", "Ran the test suite", ActivityStatus.Succeeded, time = Some(t0 + minute)),
          ChatEntry.thinking("pt", t0 + 2 * minute, "Two blockers.", Some(4000L)),
          ChatEntry.marker("pm", "Topic renamed: Release 2.0", Some(t0 + 3 * minute)),
          ChatEntry.custom("pc", () => new Container {
            size.width @= 300.0
            size.height @= 60.0
            backgroundColor @= red
          }, Some(t0 + 4 * minute)),
          ChatEntry.message("p2", bo, self = false, "On it.", time = Some(t0 + 5 * minute))))
        val t = transcript(entries, Some(look), width, 1200.0, days = true)
        fx(t.working @= Vector(Working("w1", bo, "reading 14 files", t0 + 6 * minute)))
        onScreen(t) {
          settle(t)
          val room = roomOf(look)
          val rows = look.rows
          // where a leading message of somebody else's starts what it draws, past its face
          val p1 = row(t, "p1")
          val messageStart = startOf(p1.shown.get, p1)
          val work = Grouping.workKey("w1")
          val dayRow = fx((0 until t.list.count).flatMap(i => t.list.itemAt(i)).find(Grouping.isDay).map(_.id))
          dayRow.nonEmpty shouldBe true
          // the card, the tool call and the reasoning: where the look starts its kind, in line with the messages
          List("pc" -> rows.custom, "pa" -> rows.activity, "pt" -> rows.thinking).foreach {
            case (id, place) =>
              withClue(id + ": ") {
                val r = row(t, id)
                val start = startOf(r.shown.get, r)
                start shouldBe place.start.map(f => f(width)).getOrElse(messageStart) +- 0.5
                start shouldBe messageStart +- 0.5
                endOf(r.shown.get, r) should be <= width + 0.5
              }
          }
          // somebody at work, in line with the messages as every other kind is, their face as a message's
          withClue("working: ") {
            val r = row(t, work)
            val start = startOf(r.shown.get, r)
            start shouldBe rows.working.start.map(f => f(width)).getOrElse(messageStart) +- 0.5
            start shouldBe messageStart +- 0.5
            endOf(r.shown.get, r) should be <= width + 0.5
            val (left, top, size, high) = workingFace(t, work)
            faceOf(view(t, "p1")) match {
              case Some(face) =>
                val (messageLeft, _, messageSize, _) = rel(face, p1)
                left shouldBe messageLeft +- 0.5
                size shouldBe messageSize +- 0.5
              // compact, whose messages have no face by themselves: small, in the name's line at the side margin
              case None =>
                left shouldBe room.side +- 0.5
                size shouldBe room.smallAvatar +- 0.5
                val name = onFx(all(r).collectFirst {
                  case w: TextView if w.content() == "Bo" && showing(w, r) => w
                }.get)
                val (nameLeft, nameTop, _, nameHigh) = rel(name, r)
                nameLeft should be >= left + size
                (nameTop + nameHigh / 2.0) shouldBe (top + high / 2.0) +- 1.0
            }
          }

          // the card's room over it as the look's room keeps it, and what its place adds
          val card = onFx(all(row(t, "pc")).collectFirst { case cv: CustomView => cv.component }.get)
          val top = rel(card, row(t, "pc"))._2
          List(room.groupGap, fx(Transcript.defaults.look().groupGap)).exists(g =>
            math.abs(top - (g + rows.custom.above)) <= 0.5) shouldBe true
          // the note and the day: in the middle unless the look starts them, within the row, the note's time shown
          List("pm" -> rows.marker, dayRow.get -> rows.day).foreach { case (id, place) =>
            withClue(id + ": ") {
              val r = row(t, id)
              val s = startOf(r.shown.get, r)
              val e = endOf(r.shown.get, r)
              place.start match {
                case Some(f) => s shouldBe f(width) +- 0.5
                case None => ((s + e) / 2.0) shouldBe (width / 2.0) +- 1.0
              }
              e should be <= width + 0.5
            }
          }
          val noted = fx(ChatTime.relative(t0 + 3 * minute, t.ticker.now(), dated = false))
          words(row(t, "pm")).exists(_.contains(noted)) shouldBe true
        }
      }
    }
  }

  "Compact with faces put in its messages" should {
    "have them and the face of somebody at work at one size and place, at any width" in {
      List(800.0, phone).foreach { width =>
        val entries = Var[Vector[ChatEntry]](Vector(
          ChatEntry.message("f1", ada, self = false, "Morning!", time = Some(t0))))
        val look = Transcript.looks.compact.copy(face = c => MessagePieces.face(c))
        val t = transcript(entries, Some(look), width)
        fx(t.working @= Vector(Working("w1", bo, "reading 14 files", t0 + minute)))
        onScreen(t) {
          settle(t)
          withClue(width.toString + " wide: ") {
            val (left, _, size, _) = workingFace(t, Grouping.workKey("w1"))
            val (messageLeft, _, messageSize, _) = rel(faceOf(view(t, "f1")).get, row(t, "f1"))
            left shouldBe messageLeft +- 0.5
            size shouldBe messageSize +- 0.5
          }
        }
      }
    }
  }

  "Compact on a phone" should {
    "put the header over the words, and on their first line where there is room" in {
      val entries = Var[Vector[ChatEntry]](Vector(
        ChatEntry.message("c1", ada, self = false, long, time = Some(t0)),
        ChatEntry.message("c2", bo, self = false, "Short.", time = Some(t0 + minute))))
      val narrow = transcript(entries, Some(Transcript.looks.compact), phone)
      onScreen(narrow) {
        settle(narrow)
        List("c1" -> "Ada", "c2" -> "Bo").foreach { case (id, who) =>
          val v = view(narrow, id)
          val n = nameOf(v, who).get
          val w = wordsOf(v)
          val (_, nt, _, nh) = rel(n, v)
          val (wl, wt, ww, _) = rel(w, v)
          withClue(id + " on a phone: ") {
            (nt + nh) should be <= wt + 0.5
            (wl + ww) should be <= phone + 0.5
          }
        }
      }
      val wide = transcript(Var[Vector[ChatEntry]](Vector(ChatEntry.message("c1", ada, self = false, long,
        time = Some(t0)))), Some(Transcript.looks.compact), 800.0)
      onScreen(wide) {
        settle(wide)
        val v = view(wide, "c1")
        val n = nameOf(v, "Ada").get
        val (_, nt, _, nh) = rel(n, v)
        val (_, wt, _, _) = rel(firstText(wordsOf(v)), v)
        // level with the words' first line
        nt should be < wt + nh
        (nt + nh) should be > wt
      }
    }
  }
}

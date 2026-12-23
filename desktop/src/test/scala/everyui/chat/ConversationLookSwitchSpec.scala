package everyui.chat

import reactify.*

/** A conversation's look changed live and a long conversation opened in each look, on the desktop's real nodes. A
  * switch in mid-history, to each look and back, draws again only the rows in view (each once), and keeps the entry at
  * the top of the view where it was, to the pixel, however the heights change (`list.forgetHeights`, then each look's
  * `estimate`); the bottom still kept as the bottom. And right after a long conversation opens in each look (a turn,
  * with hundreds of rows never drawn, their heights the look's guesses): at the bottom, its newest entry's foot at the
  * view's; the first unread under its marker ("12 new since you left") brought to the top; a jump to the latest back at
  * the bottom; the oldest brought to the top too. */
class ConversationLookSwitchSpec extends LookSpecSupport {
  // `n` entries of a long conversation: messages by three, some wrapping, a tool call and a note now and then, and the
  // marker over the first unread `unread` from the end
  private def history(n: Int, unread: Int = 0): Vector[ChatEntry] = {
    val made = (0 until n).toVector.map { i =>
      val time = Some(t0 + i * minute)
      if (i % 23 == 7) ChatEntry.activity("h" + i, "Ran the nightly build #" + i, ActivityStatus.Succeeded, time = time)
      else if (i % 41 == 13) ChatEntry.marker("h" + i, "Topic renamed: Sprint " + i, time)
      else {
        val who = i % 3 match {
          case 0 => ada
          case 1 => bo
          case _ => me
        }
        ChatEntry.message("h" + i, who, self = who == me,
          "Message " + i + (if (i % 4 == 0) ": " + long else ""), time)
      }
    }
    if (unread <= 0) made
    else made.patch(n - unread, Vector(ChatEntry.marker("unread", unread + " new since you left")), 0)
  }

  private def lastFoot(t: Transcript): Double = {
    val i = t.list.count - 1
    t.list.top(i) + t.list.heightAt(i) - t.list.offset()
  }

  "A live switch of look" should {
    looks.filterNot(_._2 eq Transcript.looks.bubbles).foreach { case (name, look) =>
      s"draw again only the rows in view, and keep the place, to $name and back" in {
        val t = transcript(Var(history(300)), None, 600.0, 600.0)
        onScreen(t) {
          settle(t)
          fx(t.reveal("h150"))
          settle(t)
          fx(below(t, "h150")) shouldBe 0.0 +- 0.5
          fx(t.pin.pinned()) shouldBe false
          // the messages drawn from here on, by id
          var made: List[String] = Nil
          fx(Transcript.parts.message.decorate("count") { (c, drawn) =>
            made = made :+ c.entry.id
            drawn
          })
          settle(t)
          List(look, Transcript.looks.bubbles).foreach { to =>
            made = Nil
            val before = placed(t)
            fx(t.conversationLook @= to)
            settle(t)
            withClue("to " + (if (to eq look) name else "bubbles") + ": ") {
              made.distinct shouldBe made
              made.toSet.subsetOf(before ++ placed(t)) shouldBe true
              made.nonEmpty shouldBe true
              fx(below(t, "h150")) shouldBe 0.0 +- 0.5
              fx(t.pin.pinned()) shouldBe false
            }
          }
        }
      }

      s"keep the bottom the bottom, to $name and back" in {
        val entries = Var(history(200))
        val t = transcript(entries, None, 600.0, 600.0)
        onScreen(t) {
          settle(t)
          eventually(atBottom(t)) shouldBe true
          fx(t.conversationLook @= look)
          settle(t)
          eventually(atBottom(t)) shouldBe true
          fx(t.pin.pinned()) shouldBe true
          fx(lastFoot(t)) shouldBe fx(t.list.size.height()) +- 1.0
          // and what arrives is still followed
          fx(entries @= entries() :+ ChatEntry.message("new", ada, self = false, "Arrived", time = Some(t0)))
          settle(t)
          eventually(atBottom(t)) shouldBe true
          fx(t.list.keyAt(t.list.count - 1)) shouldBe "new"
          fx(t.conversationLook @= Transcript.looks.bubbles)
          settle(t)
          eventually(atBottom(t)) shouldBe true
        }
      }
    }
  }

  "A long conversation opened" should {
    looks.foreach { case (name, look) =>
      s"open at the bottom in $name, and right after it reach the first unread, the latest and the oldest" in {
        val entries = Var(history(600, unread = 40))   // (more than a view of the shortest rows holds)
        val t = transcript(entries, Some(look), 600.0, 600.0)
        onScreen(t) {
          // a turn: what shows measured, the rest of the rows the look's guesses
          fx(t.list.refresh())
          eventually(atBottom(t)) shouldBe true
          settle(t)
          fx(lastFoot(t)) shouldBe fx(t.list.size.height()) +- 1.0
          // the first unread, at once
          var found: Option[Boolean] = None
          fx(t.reveal("unread", found = f => found = Some(f)))
          found shouldBe Some(true)
          fx(t.list.refresh())
          fx(below(t, "unread")) shouldBe 0.0 +- 0.5
          settle(t)
          fx(below(t, "unread")) shouldBe 0.0 +- 0.5
          fx(t.pin.pinned()) shouldBe false
          fx(t.list.current()) shouldBe Some("unread")
          // a jump to the latest, at the bottom again with the newest's foot at the view's
          fx(t.toLatest())
          settle(t)
          eventually(atBottom(t)) shouldBe true
          fx(lastFoot(t)) shouldBe fx(t.list.size.height()) +- 1.0
          fx(t.pin.pinned()) shouldBe true
          // the oldest, far from anything drawn yet
          fx(t.reveal("h1"))
          settle(t)
          fx(below(t, "h1")) shouldBe 0.0 +- 0.5
          // and back down
          fx(t.toLatest())
          settle(t)
          eventually(atBottom(t)) shouldBe true
          fx(lastFoot(t)) shouldBe fx(t.list.size.height()) +- 1.0
        }
      }

      s"guess the rows of $name it has not drawn near what they draw" in {
        val entries = Var(history(120))
        val t = transcript(entries, Some(look), 600.0, 4000.0)
        onScreen(t) {
          settle(t)
          val width = fx(t.rowWidth())
          // every row drawn here (the view is tall): each guess near what it drew, a message's no less
          val drawnHere = placed(t)
          drawnHere.size should be > 20
          entries().filter(e => drawnHere.contains(e.id)).foreach { e =>
            val drawn = fx(t.list.heightAt(t.list.indexOf(e.id)))
            val guessed = fx(look.estimate(e, width).getOrElse(Transcript.estimate(e, width, t.bodyLines())))
            withClue(e.id + ": ") {
              e match {
                case _: ChatEntry.Message => guessed should be >= drawn - 0.5
                case _ => ()
              }
              guessed shouldBe drawn +- math.max(24.0, drawn * 0.5)
            }
          }
        }
      }
    }
  }
}

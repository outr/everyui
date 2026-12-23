package everyui.chat

import everyui.Color
import everyui.component.{Button, Container, Row, TextView}
import reactify.*

/** A message drawn from its pieces (`MessageView.parts`: face, header, words, bubble and foot), on the desktop's real
  * nodes. With nothing set it is drawn as it always was: the look is `Transcript.looks.bubbles`, every piece EveryUI's
  * own, and the face, the header, the bubble and the words where EveryUI's own sums put them, wide and on a phone, for
  * a leading message, one under it and one's own. Each rung of the ladder works: a setting (the room's group gap), a
  * decoration of EveryUI's header, EveryUI's header with its time swapped, a bubble drawn from nothing, the actions bar
  * then anchoring to the app's box. And replacing one piece leaves the rest EveryUI's: the others' renders the same,
  * drawn where and as large as they were, each made once a row. */
class MessagePiecesSpec extends LookSpecSupport {
  private val red = Color.fromHex("#e5484d")

  // somebody else's run of two (the second within the group gap), and one's own
  private def talk(): Vector[ChatEntry] = Vector(
    ChatEntry.message("a1", ada, self = false, "Hello there", time = Some(t0)),
    ChatEntry.message("a2", ada, self = false, long, time = Some(t0 + minute)),
    ChatEntry.message("m1", me, self = true, "Morning", time = Some(t0 + 2 * minute)),
    ChatEntry.message("b1", bo, self = false, "On it.", time = Some(t0 + 3 * minute)))

  "A transcript with nothing set" should {
    "be drawn in bubbles, every piece EveryUI's own" in {
      fx(Transcript.conversationLook() eq Transcript.looks.bubbles) shouldBe true
      val t = transcript(Var(talk()))
      fx(t.conversationLook() eq Transcript.looks.bubbles) shouldBe true
      // the pieces' renders are EveryUI's own, undecorated: the fast path
      fx(MessageView.parts.face.all) shouldBe Nil
      fx(MessageView.parts.header.all) shouldBe Nil
      fx(MessageView.parts.words.all) shouldBe Nil
      fx(MessageView.parts.bubble.all) shouldBe Nil
      fx(MessageView.parts.foot.all) shouldBe Nil
      fx(MessageView.parts.face.render() eq MessagePieces.ownFace) shouldBe true
      fx(MessageView.parts.header.render() eq MessagePieces.ownHeader) shouldBe true
      fx(MessageView.parts.words.render() eq MessagePieces.ownWords) shouldBe true
      fx(MessageView.parts.bubble.render() eq MessagePieces.ownBubble) shouldBe true
      fx(MessageView.parts.foot.render() eq MessagePieces.ownFoot) shouldBe true
      fx(t.conversationLook().room eq ConversationLook.sameRoom) shouldBe true
      fx(t.conversationLook().estimate eq ConversationLook.noEstimate) shouldBe true
      fx(t.conversationLook().rows eq RowPlaces.asIs) shouldBe true
      // and the ready-made bubbles as the design gives them
      val b = Transcript.looks.bubbles
      b.layout shouldBe MessageLayout.bubbles
      b.ownAtEnd shouldBe true
      fx(t.dispose())
    }

    "put the face, the header, the bubble and the words where EveryUI's own sums put them" in {
      val t = transcript(Var(talk()))
      onScreen(t) {
        settle(t)
        val room = fx(Transcript.defaults.look())
        val look = fx(MessageView.defaults.look())
        val width = fx(row(t, "a1").inner)
        width shouldBe 800.0 +- 0.5

        // the group's first: the avatar at the start in its own room, the name and time over the bubble
        val a1 = view(t, "a1")
        val face = faceOf(a1).get
        rel(face, a1) shouldBe ((room.side, room.groupGap, room.avatar, room.avatar))
        val header = headerOf(a1, nameOf(a1, "Ada").get)
        val (hl, ht, _, hh) = rel(header, a1)
        hl shouldBe room.indent(width) +- 0.5
        ht shouldBe room.groupGap +- 0.5
        val (bl, bt, _, _) = rel(a1.bubble, a1)
        bl shouldBe room.indent(width) +- 0.5
        bt shouldBe (room.groupGap + hh + look.headerUnder) +- 0.5
        val (wl, wt, _, _) = rel(wordsOf(a1), a1.bubble)
        wl shouldBe room.padX +- 0.5
        wt shouldBe room.padY +- 0.5
        // its time beside the name, in the header
        within(timeOf(a1, t0).get, header) shouldBe true

        // the one under it: no face, no header shown, the bubble close under the one before
        val a2 = view(t, "a2")
        faceOf(a2) shouldBe None
        nameOf(a2, "Ada").forall(n => !onFx(showing(n, a2))) shouldBe true
        val (l2, t2, w2, _) = rel(a2.bubble, a2)
        l2 shouldBe room.indent(width) +- 0.5
        t2 shouldBe room.lineGap +- 0.5
        w2 should be <= room.widest(width) + 0.5

        // one's own: at the end edge, its time over it, no face
        val m1 = view(t, "m1")
        faceOf(m1) shouldBe None
        val (ml, _, mw, _) = rel(m1.bubble, m1)
        (ml + mw) shouldBe (width - room.side) +- 0.5
        val mine = headerOf(m1, timeOf(m1, t0 + 2 * minute).get)
        val (ohl, _, ohw, _) = rel(mine, m1)
        (ohl + ohw) shouldBe (width - room.side) +- 0.5
      }
    }

    "put them where EveryUI's own sums put them on a phone: the small face on the name's line" in {
      val t = transcript(Var(talk()), width = phone)
      onScreen(t) {
        settle(t)
        val room = fx(Transcript.defaults.look())
        val look = fx(MessageView.defaults.look())
        val a1 = view(t, "a1")
        val header = headerOf(a1, nameOf(a1, "Ada").get)
        val (hl, ht, _, hh) = rel(header, a1)
        val line = math.max(hh, room.smallAvatar)
        hl shouldBe (room.side + room.smallAvatar + room.smallGap) +- 0.5
        ht shouldBe (room.groupGap + (line - hh) / 2.0) +- 0.5
        rel(faceOf(a1).get, a1) shouldBe ((room.side, room.groupGap + (line - room.smallAvatar) / 2.0, room.smallAvatar,
          room.smallAvatar))
        val (bl, bt, _, _) = rel(a1.bubble, a1)
        bl shouldBe room.side +- 0.5
        bt shouldBe (room.groupGap + line + look.headerUnder) +- 0.5
      }
    }
  }

  "The ladder of effort" should {
    "(a) take a setting: the room's group gap" in {
      fx(Transcript.defaults.look @= TranscriptLook.fromTokens.copy(groupGap = 18.0))
      val t = transcript(Var(talk()))
      onScreen(t) {
        settle(t)
        val a1 = view(t, "a1")
        rel(faceOf(a1).get, a1)._2 shouldBe 18.0 +- 0.5
        rel(headerOf(a1, nameOf(a1, "Ada").get), a1)._2 shouldBe 18.0 +- 0.5
      }
    }

    "(b) take a decoration of EveryUI's header, a press target in it heard, the rest as it was" in {
      var pressed: List[String] = Nil
      val t = transcript(Var(talk()))
      onScreen(t) {
        settle(t)
        val before = rel(view(t, "a1").bubble, view(t, "a1"))
        fx(MessageView.parts.header.decorate("pin") { (c, h) =>
          if (c.m.id == "a1") Row(4.0, middle = true)(h, c.stop(new Button("Pin", () => pressed = pressed :+ c.m.id)))
          else h
        })
        settle(t)
        val a1 = view(t, "a1")
        val pin = onFx(all(a1).collectFirst { case b: Button if words(b).contains("Pin") => b }.get)
        // in the header, beside the name, which is still EveryUI's
        val header = headerOf(a1, nameOf(a1, "Ada").get)
        within(pin, header) shouldBe true
        timeOf(a1, t0).nonEmpty shouldBe true
        // the bubble under the header as before, no other message decorated
        rel(a1.bubble, a1)._1 shouldBe before._1 +- 0.5
        rel(a1.bubble, a1)._2 shouldBe (rel(header, a1)._2 + rel(header, a1)._4 + fx(MessageView.defaults.look()
          .headerUnder)) +- 0.5
        onFx(all(view(t, "b1")).exists { case b: Button => words(b).contains("Pin"); case _ => false }) shouldBe false
        fx(pin.event.click @= everyui.event.PointerEvent(everyui.event.PointerKind.Click, 0.0, 0.0))
        pressed shouldBe List("a1")
      }
    }

    "(c) take EveryUI's header with its time swapped for the exact time" in {
      val recent = Transcript.clock() - 2 * minute
      val entries = Var[Vector[ChatEntry]](Vector(
        ChatEntry.message("r1", ada, self = false, "Hello", time = Some(recent))))
      val t = transcript(entries)
      onScreen(t) {
        settle(t)
        val relative = fx(timeOf(view(t, "r1"), recent).get.content())
        relative shouldBe fx(ChatTime.relative(recent, t.ticker.now(), dated = true))
        fx(MessageView.parts.header.render @= (c =>
          MessagePieces.header(c, time = MessagePieces.time(c, absolute = true))))
        settle(t)
        val v = view(t, "r1")
        val header = headerOf(v, nameOf(v, "Ada").get)
        val stamp = onFx(all(header).collect { case w: TextView if w.content() != "Ada" && w.content().nonEmpty => w }
          .head)
        // the time of day, not how long ago, in EveryUI's header beside EveryUI's name
        val exact = fx(stamp.content())
        exact should not be relative
        List(ChatTime.clock(recent), everyui.util.Format.time(recent)) should contain(exact)
      }
    }

    "(d) take a bubble drawn from nothing, the words and their time in it, the actions bar anchored to it" in {
      val t = transcript(Var(talk()))
      onScreen(t) {
        fx(MessageView.parts.bubble.render @= (b => new Container {
          borderWidth @= 2.0
          borderColor @= red
          size.width := b.content.size.width() + 20.0
          size.height := b.content.size.height() + b.foot.map(_.size.height()).getOrElse(0.0) + 20.0
          b.content.position.left @= 10.0
          b.content.position.top @= 10.0
          children += b.content
          b.foot.foreach { f =>
            f.position.left @= 10.0
            f.position.top := 10.0 + b.content.size.height()
            children += f
          }
        }))
        settle(t)
        val a2 = view(t, "a2")
        val card = onFx(a2.box)
        // the box the app drew, round EveryUI's content, which is what the actions bar anchors to
        within(a2.bubble, card) shouldBe true
        fx(card.asInstanceOf[Container].borderColor()) shouldBe red
        within(wordsOf(a2), card) shouldBe true
        // its words still selectable, as EveryUI keeps them whatever the box
        fx(wordsOf(a2).selectable()) shouldBe true
        // the time at its foot handed to the app's box
        fx(a2.footStamp.exists(s => within(s, card))) shouldBe true
        // the actions bar beside the app's box, or on its corner
        hover(t, "a2")
        eventually(barShows(t, "a2")) shouldBe true
        val (cl, ct, cw, ch) = fx((card.absoluteLeft - t.absoluteLeft, card.absoluteTop - t.absoluteTop,
          card.size.width(), card.size.height()))
        val (al, at, aw, ah) = fx {
          val b = t.actions.get
          (b.absoluteLeft - t.absoluteLeft, b.absoluteTop - t.absoluteTop, b.size.width(), b.size.height())
        }
        val beside = math.abs(al - (cl + cw + MessageActions.gap)) <= 0.5
        val corner = math.abs(al + aw - (cl + cw)) <= 0.5
        (beside || corner) shouldBe true
        at should be >= ct - ah
        at should be <= ct + ch
      }
    }
  }

  "Replacing one piece" should {
    "leave the others EveryUI's own: their renders, where and how large they draw, each made once a row" in {
      val t = transcript(Var(talk()))
      onScreen(t) {
        settle(t)
        val faceRender = fx(MessageView.parts.face.render())
        val wordsRender = fx(MessageView.parts.words.render())
        val bubbleRender = fx(MessageView.parts.bubble.render())
        val footRender = fx(MessageView.parts.foot.render())
        // the faces made from here on, by message
        var faces: List[String] = Nil
        fx(MessageView.parts.face.decorate("count") { (c, f) =>
          faces = faces :+ c.m.id
          f
        })
        settle(t)
        val a1 = view(t, "a1")
        val face = rel(faceOf(a1).get, a1)
        val bubble = rel(a1.bubble, a1)
        val inWords = rel(wordsOf(a1), a1.bubble)
        faces = Nil
        fx(MessageView.parts.header.render @= (c =>
          MessagePieces.header(c, time = MessagePieces.time(c, absolute = true))))
        settle(t)
        // the other pieces' renders untouched
        fx(MessageView.parts.face.render() eq faceRender) shouldBe true
        fx(MessageView.parts.words.render() eq wordsRender) shouldBe true
        fx(MessageView.parts.bubble.render() eq bubbleRender) shouldBe true
        fx(MessageView.parts.foot.render() eq footRender) shouldBe true
        // the face where and as large as it was, the words in the bubble as they were, the bubble as wide
        val after = view(t, "a1")
        rel(faceOf(after).get, after) shouldBe face
        rel(wordsOf(after), after.bubble) shouldBe inWords
        rel(after.bubble, after)._1 shouldBe bubble._1 +- 0.5
        rel(after.bubble, after)._3 shouldBe bubble._3 +- 0.5
        // each row's face made at most once, and only for the rows placed
        faces.distinct shouldBe faces
        faces.toSet.subsetOf(placed(t)) shouldBe true
      }
    }
  }
}

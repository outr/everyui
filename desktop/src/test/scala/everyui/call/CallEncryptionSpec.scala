package everyui.call

import everyui.FxSpec

/** A call encrypted end to end (`CallKeys`) over an engine standing in for LiveKit's: refused, never joined in the
  * clear, where the engine cannot encrypt; its keys held until the room takes them and handed on in order, copied and
  * zeroed, those set during the call handed on at once; its room told to encrypt before it connects; whether this
  * person's sealing is on, and frames that would not open, reaching the app; and nothing of it in a call without keys.
  * (0.1.99) */
class CallEncryptionSpec extends FxSpec {
  private class SealingRoom(val feed: CallFeed) extends CallRoom {
    // what was asked, in order: "encrypt", "connect", "key <who> <index> <bytes>", "ratchet <who> <index>"
    var asked: Vector[String] = Vector.empty
    var options: Option[CallKeys] = None
    // the arrays handed in, to see them zeroed once setKey returned
    var handed: Vector[Array[Byte]] = Vector.empty
    var left = false

    override def encrypt(keys: CallKeys): Unit = {
      options = Some(keys)
      asked :+= "encrypt"
    }
    override def setKey(participant: Option[String], index: Int, key: Array[Byte]): Unit = {
      handed :+= key
      asked :+= s"key ${participant.getOrElse("all")} $index ${key.mkString(",")}"
    }
    override def ratchet(participant: Option[String], index: Option[Int]): Unit =
      asked :+= s"ratchet ${participant.getOrElse("all")} ${index.fold("now")(_.toString)}"
    def connect(url: String, token: String, devices: Map[DeviceKind, String]): Unit = asked :+= "connect"
    def leave(): Unit = left = true
    def send(source: TrackSource, on: Boolean, device: Option[String], done: Option[MediaRefusal] => Unit): Unit =
      done(None)
    def device(kind: DeviceKind, id: Option[String]): Unit = ()
    def audible(on: Boolean): Unit = ()
    def startAudio(): Unit = ()
    def show(track: CallTrack, into: CallVideo): Unit = ()
    def hide(track: CallTrack, into: CallVideo): Unit = ()
  }

  private class SealingEngine(why: Option[String] = None) extends CallEngine {
    var rooms: Vector[SealingRoom] = Vector.empty
    def name: String = "sealing"
    def supported: Boolean = true
    override def whyNotEncrypted: Option[String] = why
    def room(feed: CallFeed): CallRoom = {
      val r = new SealingRoom(feed)
      rooms :+= r
      r
    }
  }

  // an engine that never said it encrypts (CallEngine's default)
  private class PlainEngine extends CallEngine {
    var rooms: Vector[SealingRoom] = Vector.empty
    def name: String = "plain"
    def supported: Boolean = true
    def room(feed: CallFeed): CallRoom = {
      val r = new SealingRoom(feed)
      rooms :+= r
      r
    }
  }

  "An encrypted call" should {
    "be refused where the engine cannot encrypt, never joined in the clear" in fx {
      val plain = new PlainEngine
      val call = new Call(plain)
      call.encryptionSupported shouldBe false
      call.whyNotEncrypted shouldBe Some("the call engine plain does not encrypt calls end to end")
      val keys = new CallKeys
      keys.setKey(None, 0, Array[Byte](1, 2, 3))
      call.connect("wss://calls.example.test", "token-1", encryption = Some(keys))
      call.state() shouldBe CallState.Ended(CallEnd.NotEncrypted("the call engine plain does not encrypt calls end to end"))
      plain.rooms.head.asked shouldBe empty
      keys.inUse shouldBe false

      val browser = new SealingEngine(Some("this browser cannot encrypt a call's media"))
      val refused = new Call(browser)
      refused.encryptionSupported shouldBe false
      refused.connect("wss://calls.example.test", "token-1", encryption = Some(new CallKeys))
      refused.state() shouldBe CallState.Ended(CallEnd.NotEncrypted("this browser cannot encrypt a call's media"))
      browser.rooms.head.asked shouldBe empty

      // a call without keys is joined as before, on either
      val clear = new Call(plain)
      clear.connect("wss://calls.example.test", "token-2")
      plain.rooms.last.asked shouldBe Vector("connect")
      clear.encryption shouldBe None
    }

    "end as unavailable where nothing runs calls, as a call without keys does" in fx {
      val call = new Call(CallEngine.Unavailable)
      call.encryptionSupported shouldBe false
      call.whyNotEncrypted shouldBe Some("nothing runs calls here")
      call.connect("wss://calls.example.test", "token-1", encryption = Some(new CallKeys))
      call.state() shouldBe CallState.Ended(CallEnd.Unavailable)
    }

    "tell its room to encrypt before it connects, and hand on the keys held in order, copied and zeroed" in fx {
      val engine = new SealingEngine
      val call = new Call(engine)
      call.encryptionSupported shouldBe true
      call.whyNotEncrypted shouldBe None
      val keys = new CallKeys(keyringSize = 8)
      val first = Array[Byte](1, 2, 3, 4)
      keys.setKey(None, 0, first)
      // the app's own array is its own: copied, not zeroed
      first shouldBe Array[Byte](1, 2, 3, 4)
      keys.setKey(None, 1, Array[Byte](5, 6))
      keys.ratchet()
      keys.inUse shouldBe false
      call.connect("wss://calls.example.test", "token-1", encryption = Some(keys))
      val room = engine.rooms.head
      room.asked shouldBe Vector("encrypt", "key all 0 1,2,3,4", "key all 1 5,6", "ratchet all now", "connect")
      room.options.map(_.keyringSize) shouldBe Some(8)
      room.handed.foreach(k => k.forall(_ == 0) shouldBe true)
      call.encryption shouldBe Some(keys)
      keys.inUse shouldBe true

      // a new epoch's key, set during the call, goes to the room at once
      room.feed.state(CallState.Connected)
      keys.setKey(None, 2, Array[Byte](7, 8, 9))
      room.asked.last shouldBe "key all 2 7,8,9"
      keys.ratchet(None, Some(2))
      room.asked.last shouldBe "ratchet all 2"
      room.handed.last.forall(_ == 0) shouldBe true

      // once the call ends nothing more reaches its room, and a key set then is held for another
      call.leave()
      room.left shouldBe true
      keys.inUse shouldBe false
      val before = room.asked
      keys.setKey(None, 3, Array[Byte](1))
      room.asked shouldBe before
      keys.forget()
    }

    "take a key for each sender where the keys are each their own, and refuse one set the wrong way" in fx {
      val shared = new CallKeys
      an[IllegalArgumentException] should be thrownBy shared.setKey(Some("u-ada"), 0, Array[Byte](1))
      an[IllegalArgumentException] should be thrownBy shared.setKey(None, -1, Array[Byte](1))
      an[IllegalArgumentException] should be thrownBy shared.setKey(None, 0, Array.empty[Byte])
      an[IllegalArgumentException] should be thrownBy new CallKeys(keyringSize = 0)
      an[IllegalArgumentException] should be thrownBy new CallKeys(failureTolerance = -2)

      val own = new CallKeys(perParticipant = true)
      an[IllegalArgumentException] should be thrownBy own.setKey(None, 0, Array[Byte](1))
      val engine = new SealingEngine
      val call = new Call(engine)
      own.setKey(Some("u-me"), 0, Array[Byte](1))
      own.setKey(Some("u-ada"), 0, Array[Byte](2))
      call.connect("wss://calls.example.test", "token-1", encryption = Some(own))
      engine.rooms.head.asked shouldBe Vector("encrypt", "key u-me 0 1", "key u-ada 0 2", "connect")
      engine.rooms.head.options.map(_.perParticipant) shouldBe Some(true)
    }

    "say whether this person's sealing is on, and tell the app of frames that would not open" in fx {
      val engine = new SealingEngine
      val call = new Call(engine)
      val keys = new CallKeys
      keys.setKey(None, 0, Array[Byte](1, 2, 3))
      call.connect("wss://calls.example.test", "token-1", encryption = Some(keys))
      val room = engine.rooms.head
      var failures = Vector.empty[DecryptFailure]
      call.decryptFailed.attach(f => failures :+= f)
      call.encrypted() shouldBe false
      room.feed.state(CallState.Connected)
      room.feed.encrypted(true)
      call.encrypted() shouldBe true
      val ada = CallParticipant("u-ada", "Ada", encrypted = true)
      room.feed.people(Some(CallParticipant("u-me", "Me", local = true, encrypted = true)), Vector(ada))
      call.participants().map(_.encrypted) shouldBe Vector(true)
      room.feed.decryptFailed(DecryptFailure(Some("u-ada"), DecryptFailure.InvalidKey, "InvalidKey: decryption failed"))
      failures shouldBe Vector(DecryptFailure(Some("u-ada"), DecryptFailure.InvalidKey, "InvalidKey: decryption failed"))
      DecryptFailure.reasonOf("MissingKey: no key at index 3") shouldBe DecryptFailure.MissingKey
      DecryptFailure.reasonOf("InvalidKey: decryption failed") shouldBe DecryptFailure.InvalidKey
      DecryptFailure.reasonOf("the worker failed") shouldBe DecryptFailure.Internal

      call.leave()
      call.encrypted() shouldBe false
      room.feed.decryptFailed(DecryptFailure(None, DecryptFailure.Internal, "late"))
      failures.size shouldBe 1
    }

    "say nothing of encryption in a call without keys" in fx {
      val engine = new SealingEngine
      val call = new Call(engine)
      var failures = 0
      call.decryptFailed.attach(_ => failures += 1)
      call.connect("wss://calls.example.test", "token-1")
      val room = engine.rooms.head
      room.asked shouldBe Vector("connect")
      room.feed.state(CallState.Connected)
      room.feed.encrypted(true)
      call.encrypted() shouldBe false
      room.feed.decryptFailed(DecryptFailure(None, DecryptFailure.Internal, "stray"))
      failures shouldBe 0
    }

    "not take a preview over where it cannot be encrypted" in fx {
      val engine = new SealingEngine(Some("no way to reach the frames"))
      val call = new Call(engine)
      val preview = new CallPreview(engine)
      call.join("wss://calls.example.test", "token-1", preview, encryption = Some(new CallKeys))
      call.state() shouldBe CallState.Ended(CallEnd.NotEncrypted("no way to reach the frames"))
      engine.rooms.head.asked shouldBe empty
      preview.handed shouldBe false
      preview.dispose()
    }
  }
}

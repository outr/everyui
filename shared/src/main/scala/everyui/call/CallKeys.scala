package everyui.call

/** The keys of a call encrypted end to end (`Call.connect` or `Call.join` with `encryption = Some(keys)`): each
  * frame of sound and picture, and each data message, sealed on the device that sends it (LiveKit's own end-to-end
  * encryption: AES-GCM, frame by frame) and opened only on those that hold its key, so the media server forwards what
  * it cannot read. The app holds the object through the call and gives it the keys; EveryUI carries them to the
  * engine and derives none itself (Voidcraft's come from its MLS group: an exporter secret of the call's id and the
  * group's epoch).
  *
  * A key is bytes (32 random bytes, or an exporter secret of that length; LiveKit draws the AES key from them with
  * HKDF), at an `index` (0 up to `keyringSize` - 1, the index taken modulo it): the last one set is the one this
  * device seals with, and a frame names the index it was sealed under, so one sealed under the key before it still
  * opens while that key is in the ring. A new key (a member joined or left, a new epoch) is set at the next index,
  * and the old one stays for the frames still in flight until its index comes round again.
  *
  *  - `perParticipant` false (the default): one key for everyone (`setKey(None, ...)`), each device sealing and opening
  *    with it; true: a key of each sender's own, set by their identity (`setKey(Some(identity), ...)`), this person's
  *    own sealing what they send and the others' opening theirs.
  *  - `ratchetWindow`: how many times a frame that will not open is tried again under a key ratcheted forward (LiveKit's
  *    `ratchetWindowSize`), for senders that ratchet their keys themselves (`ratchet`); 0 (the default) tries none, as
  *    for keys the app sets afresh.
  *  - `failureTolerance`: how many frames in a row may fail to open before the key is taken as wrong and not tried
  *    again until it is set anew (LiveKit's `failureTolerance`); -1 (the default) never gives a key up.
  *  - `keyringSize`: how many keys each sender may have at once, by index (1 to 256, LiveKit's `keyringSize`).
  *
  * A key set before the call is joined is held until it is, and handed on then; one set during the call goes to it at
  * once. Neither is kept here once handed on (its copy is zeroed): the engine holds what it imported (on the web a
  * `CryptoKey` that cannot be read back) until the call ends. The app's own array is its own to zero. Nothing of a key
  * is logged, or kept in settings. As the call ends, a key held and not yet handed on is zeroed and dropped.
  *
  * {{{
  *   val keys = new CallKeys
  *   keys.setKey(None, epoch % 16, group.exporter("voidcraft call", callId ++ epochBytes, 32))
  *   call.join(url, token, preview, encryption = Some(keys))
  *   group.epochChanged.attach(e => keys.setKey(None, e % 16, group.exporter(...)))
  * }}}
  *
  * (0.1.99) */
final class CallKeys(val perParticipant: Boolean = false,
                     val ratchetWindow: Int = 0,
                     val failureTolerance: Int = -1,
                     val keyringSize: Int = 16) {
  CallKeys.check(keyringSize >= 1 && keyringSize <= 256, "a call's keyring holds 1 to 256 keys")
  CallKeys.check(ratchetWindow >= 0, "a ratchet window is 0 or more")
  CallKeys.check(failureTolerance >= -1, "a failure tolerance is -1 (none) or more")

  // keys set before a call took them, each a copy of the app's: (participant, index, key)
  private var held: Vector[(Option[String], Int, Array[Byte])] = Vector.empty
  // ratchets asked for before a call took them
  private var ratchets: Vector[(Option[String], Option[Int])] = Vector.empty
  private var room: Option[CallRoom] = None

  /** Seal and open with `key` at `index` from now on: for everyone (`participant` None) where the keys are shared, or
    * for the sender of that identity where they are `perParticipant`. The key is copied: the app may zero its own as
    * this returns. */
  def setKey(participant: Option[String], index: Int, key: Array[Byte]): Unit = {
    CallKeys.check(index >= 0, "a key's index is 0 or more")
    CallKeys.check(key.length > 0, "a key has bytes")
    CallKeys.check(perParticipant || participant.isEmpty, "a shared key is set for everyone (None), not one participant")
    CallKeys.check(!perParticipant || participant.exists(_.nonEmpty), "a participant's key is set by their identity")
    val copy = CallKeys.copy(key)
    room match {
      case Some(r) => hand(r, participant, index, copy)
      case None => held = held :+ ((participant, index, copy))
    }
  }

  /** Ratchet the key at `index` (None: the one sealed with now) forward, for everyone or for `participant`'s, as
    * LiveKit's `ratchetKey` does (an HKDF step of the key, the same on every device that does it): for keys that move
    * on without being set again. A call whose keys are set afresh from the app's own (MLS) never needs it. */
  def ratchet(participant: Option[String] = None, index: Option[Int] = None): Unit = room match {
    case Some(r) => r.ratchet(participant, index)
    case None => ratchets = ratchets :+ ((participant, index))
  }

  /** The keys held and not yet handed to a call, zeroed and dropped. */
  def forget(): Unit = {
    held.foreach(h => CallKeys.zero(h._3))
    held = Vector.empty
    ratchets = Vector.empty
  }

  /** Whether a call has the keys now. */
  def inUse: Boolean = room.nonEmpty

  /** The call's room takes the keys: those held handed to it, in the order they were set, and every one set from now
    * on. */
  private[call] def attach(to: CallRoom): Unit = {
    room = Some(to)
    val keys = held
    held = Vector.empty
    keys.foreach(k => hand(to, k._1, k._2, k._3))
    val asked = ratchets
    ratchets = Vector.empty
    asked.foreach(r => to.ratchet(r._1, r._2))
  }

  /** The call ended: nothing more goes to its room, and what is held is dropped. */
  private[call] def detach(): Unit = {
    room = None
    forget()
  }

  private def hand(to: CallRoom, participant: Option[String], index: Int, key: Array[Byte]): Unit =
    try to.setKey(participant, index, key) finally CallKeys.zero(key)
}

object CallKeys {
  private def check(holds: Boolean, why: String): Unit = if (!holds) throw new IllegalArgumentException(why)

  private def copy(key: Array[Byte]): Array[Byte] = {
    val c = new Array[Byte](key.length)
    var i = 0
    while (i < key.length) {
      c(i) = key(i)
      i += 1
    }
    c
  }

  /** `key`'s bytes set to 0. */
  private[call] def zero(key: Array[Byte]): Unit = {
    var i = 0
    while (i < key.length) {
      key(i) = 0
      i += 1
    }
  }
}

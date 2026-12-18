package everyui.call

/** One call as an engine carries it (`CallEngine.room`): what `Call` asks of it. It tells its `CallFeed` what comes
  * of each (the state, who is there, what this person sends) rather than answering, but for `send`, which answers why
  * a source could not be had. Everything is asked and told on the thread that draws. */
trait CallRoom {
  /** Join the room at `url` with `token` (minted by the app's server), recording from and playing to the `devices`
    * chosen (by kind; one not given is the system's own). */
  def connect(url: String, token: String, devices: Map[DeviceKind, String]): Unit

  /** Take over a preview's devices (`Call.join`), before `connect`: once in the room, `send` sends the open camera's
    * and microphone's tracks rather than opening them again, and the room closes them as it is left. A room that
    * cannot (the media is another engine's, or this one has no preview) closes them, and opens its own. */
  def take(media: PreviewMedia): Unit = media.stop()

  /** Record, film and send as `choices` say (`CallSettings.current`): told before `connect`, and again whenever they
    * change, to change what is being sent where the engine can (the microphone's processing, the camera's quality).
    * Nothing by default, for an engine that sends as it always has. */
  def choose(choices: CallChoices): Unit = ()

  /** This person's own microphone as it is sent, its loudness (0 to 1) told to `level` as it changes, until the
    * function answered is called: a settings dialog's meter during a call, from the very track sent, not a second
    * capture. Nothing by default (the level stays at 0). */
  def meter(level: Double => Unit): () => Unit = () => ()

  /** Encrypt the call end to end, as `keys` says (shared or each sender's own, its ratchet window, failure tolerance
    * and keyring): told once, before `connect`, and only by an engine whose `whyNotEncrypted` is None. From then on the
    * room seals all it sends and opens all it hears with the keys `setKey` gives it, tells whether its sealing is on
    * (`CallFeed.encrypted`) and of frames that would not open (`CallFeed.decryptFailed`), and plays or draws nothing
    * any other sender sends in the clear. Where it finds as it connects that it cannot (the browser has no way to
    * reach the frames, its worker would not start) it ends the call, `CallEnd.NotEncrypted`, and never joins in the
    * clear. Nothing by default. (0.1.99) */
  def encrypt(keys: CallKeys): Unit = ()

  /** Seal and open with `key` at `index` from now on (for everyone where `participant` is None, else that sender's):
    * before `connect` as well as after. `key` is zeroed as this returns: the room copies what it keeps (and keeps it
    * no longer than it must, letting it go as the call is left), and never logs it. Nothing by default. (0.1.99) */
  def setKey(participant: Option[String], index: Int, key: Array[Byte]): Unit = ()

  /** Ratchet the key at `index` (None: the current one) forward, for everyone or for `participant`'s (`CallKeys.ratchet`).
    * Nothing by default. (0.1.99) */
  def ratchet(participant: Option[String], index: Option[Int]): Unit = ()

  /** Leave the room and let go of everything it holds: its devices, its tracks, its elements. */
  def leave(): Unit

  /** Start or stop sending `source` (the microphone, the camera or a screen), from `device` where one is chosen;
    * `done` hears why it could not be (None: it is done). Asked only while connected. */
  def send(source: TrackSource, on: Boolean, device: Option[String], done: Option[MediaRefusal] => Unit): Unit

  /** Record from, film with or play to another device of `kind` (None: the system's own), as the call goes on. */
  def device(kind: DeviceKind, id: Option[String]): Unit

  /** Play the others' sound (true) or keep it silent (false), every track of it. */
  def audible(on: Boolean): Unit

  /** Start the sound a browser held back until the page was used (`CallFeed.audioBlocked`): called from a click. */
  def startAudio(): Unit

  /** Draw `track` (a camera's or a screen's) in `into`, as `into.cover` and `into.mirror` say, until `hide`. */
  def show(track: CallTrack, into: CallVideo): Unit

  /** Stop drawing `track` in `into`. */
  def hide(track: CallTrack, into: CallVideo): Unit
}

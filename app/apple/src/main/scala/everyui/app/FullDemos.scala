package everyui.app

/** The demos an Apple device runs beside `Main`'s: of `app/full`'s, the pinned origin's, and what it keeps sealed. */
object FullDemos {
  /** Run the demo named `demo`, if it is one of these. Whether it was. */
  def run(demo: String): Boolean =
    if (demo == "pinned") {
      // a server held to a key it was given (Network.origins): a call and a picture from it, and a video refused
      PinnedDemo.run()
      true
    }
    else if (demo == "sealed") {
      // records kept sealed (SealedStore) under a key in the Keychain (SecureKeys), one of them from the launch before
      SealedDemo.run()
      true
    }
    else false
}

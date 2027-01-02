package everyui.app

import everyui.render.Platform
import everyui.tvos.uiNoticeFront

/** The demos an Apple device runs beside `Main`'s: of `app/full`'s, the pinned origin's and the
  * picker; what it keeps sealed, and signing in; and, on an iPhone or an iPad, its rich editor and dictation, and its notifications;
  * and, on an iPad, its windows. */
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
    else if (demo == "picker") {
      // a picker narrowed by what is typed, its rows chosen by a tap with the keyboard up
      PickerDemo.run()
      true
    }
    else if (demo == "movingwords") {
      // pictures that move among a paragraph's words
      MovingWordsDemo.run()
      true
    }
    else if (demo == "pages") {
      // pages and files made of bytes, and files saved
      PagesDemo.run()
      true
    }
    else if (demo == "passkeys") {
      // passkeys (`rp=`) and another site's page to sign in at (`page=`)
      PasskeyDemo.run()
      true
    }
    else if (demo == "richedit") {
      // a rich editor on the system's text view, and speech turned into words (RichEditDemo)
      RichEditDemo.run()
      true
    }
    // (a window of it brought back by iPadOS in another run has only its path)
    else if (demo == "windows" || Platform.path().startsWith("/windows/")) {
      // several windows on an iPad, each a scene (`auto=1` opens one, looks at both and closes it)
      ScenesDemo.run()
      true
    }
    // (iOS starts the app with no demo named for a press on one of its notifications, and in the background for a button)
    else if (demo == "notices" || Platform.path().startsWith("/notices") ||
      (demo.isEmpty && !Platform.tv() && !uiNoticeFront())) {
      // an iPhone's and an iPad's notifications: shown, replied to, approved, pressed and closed
      PhoneNoticesDemo.run()
      true
    }
    else false
}

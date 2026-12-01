package everyui

/** youi's `ui`: the root container of the window acting (`Window.current.root`), the size of its screen, measured again
  * whenever that changes. Where the app has one window (every platform but the desktop, and the desktop until it opens
  * another) it is that window's, always. With several, it is the one an event came to, or the one being opened while
  * its content is made: what is bound to it and read again later (`size.width := ui.size.width()`) is best bound to a
  * root kept as it was made (`val root = ui`), or to `Component.window`. */
def ui: WindowRoot = Window.current.root

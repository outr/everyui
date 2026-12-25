package everyui.launcher

/** How a change to the launcher's shortcuts went: made; no shortcut of that id there (`NotThere`); refused as the app
  * has changed them too often while not in front (`Limited`: once it is in front it may again); not made, the shortcuts
  * having been cleared since it was asked (`Cleared`); failed, the log saying why; or no shortcuts here at all. */
enum ShortcutOutcome {
  case Done, NotThere, Limited, Cleared, Failed, Unsupported
}

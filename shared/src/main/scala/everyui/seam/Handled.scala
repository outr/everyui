package everyui.seam

/** What the app's intercept of a Signal says: it took it over (`Yes`, EveryUI's own handling does not run), or not
  * (`No`, it does). */
enum Handled {
  case Yes, No
}

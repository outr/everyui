package everyui.component

/** Why something is out of sight while it is still kept (`Activity`): hidden while taking no room (`visible` off with
  * `collapses` on: a closed `SectionCard`'s rows, a folded `StackedPane`'s content), a tab not in front in its group
  * (`TabGroups`), a screen left for another and kept for Back (`UIScreen`), or the window away (minimised, the page
  * hidden, another app in front). */
enum RestCause {
  case Hidden, Tab, Screen, Window
}

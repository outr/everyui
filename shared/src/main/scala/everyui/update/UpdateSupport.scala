package everyui.update

/** Whether this copy of the app can update itself (`SelfUpdate.support`): it can; it could, once the person lets it
  * install apps (`SelfUpdate.askLeave` opens the page); a store installed it or owns its updates, by its package
  * ("com.android.vending"), so it is never offered; or it cannot, and why. */
enum UpdateSupport {
  case CanUpdate
  case NeedsLeave
  case FromStore(store: String)
  case NoSelfUpdate(why: NoUpdateReason)
}

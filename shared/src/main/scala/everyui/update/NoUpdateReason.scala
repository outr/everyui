package everyui.update

/** Why an app cannot update itself where it runs (`UpdateSupport.NoSelfUpdate`): the platform has no such thing (every
  * one but Android), the app was built without it (`everyuiSelfUpdate`, as a build for a store is), or the device's owner
  * forbids apps installed from outside a store (a work profile, a child's account). */
enum NoUpdateReason {
  case OtherPlatform, NotInBuild, ForbiddenByDevice
}

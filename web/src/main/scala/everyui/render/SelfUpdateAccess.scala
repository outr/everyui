package everyui.render

import everyui.update.{AppUpdate, NoUpdateReason, UpdateFailure, UpdateState, UpdateSupport, UpdatedFrom}

/** An app updating itself (`everyui.update.SelfUpdate`), which is Android's.
  * A page is as new as its server makes it (`Platform.reload`): nothing is offered, and nothing is
  * fetched. */
object SelfUpdateAccess {
  def support(): UpdateSupport = UpdateSupport.NoSelfUpdate(NoUpdateReason.OtherPlatform)

  def askLeave(done: UpdateSupport => Unit): Unit = done(support())

  def offer(update: AppUpdate): Option[UpdateFailure] = Some(UpdateFailure.UpdateNotOffered)

  def install(): Boolean = false

  def cancel(): Unit = ()

  def state(): UpdateState = UpdateState.NoUpdate

  def updated(): Option[UpdatedFrom] = None

  def failure(): Option[UpdateFailure] = None

  def read(): Unit = ()
}

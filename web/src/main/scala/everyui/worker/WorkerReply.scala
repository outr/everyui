package everyui.worker

import scala.scalajs.js
import scala.scalajs.js.typedarray.Uint8Array

/** What a worker posts back (`WorkerSide.serve`): for an ask, its `id` with the answer's `bytes` (transferred) or the
  * `error` it failed with; once it serves, `everyuiReady`; where it could not start, `everyuiFailed` with why. */
trait WorkerReply extends js.Object {
  val id: js.UndefOr[Int]
  val bytes: js.UndefOr[Uint8Array]
  val error: js.UndefOr[String]
  val everyuiReady: js.UndefOr[Boolean]
  val everyuiFailed: js.UndefOr[String]
}

package everyui.monaco

import reactify.*

import scala.concurrent.Future

/** Code lenses for a language (`MonacoLanguages.registerCodeLensProvider`): asked for a document as it is shown and as
  * its text changes, and again for each fired on `changed` (a test's result came: `provider.changed @= ()`). Presses
  * come to `pressed`. Those of one line stand side by side in their columns' order.
  *
  * `resolveCodeLens`, where given, fills in a lens given with no title, as it comes into view. */
trait MonacoCodeLensProvider {
  /** Fired, the lenses are out of date: every editor showing them asks again. */
  val changed: Channel[Unit] = Channel[Unit]
  def provideCodeLenses(params: MonacoCodeLensParams): Future[List[MonacoCodeLens]]
  def pressed(press: MonacoCodeLensPress): Unit
  def resolveCodeLens: Option[(MonacoCodeLens, MonacoCancellationToken) => Future[MonacoCodeLens]] = None
}

object MonacoCodeLensProvider {
  /** A provider from two functions: the lenses, and what a press on one does. */
  def apply(provide: MonacoCodeLensParams => Future[List[MonacoCodeLens]])
           (press: MonacoCodeLensPress => Unit): MonacoCodeLensProvider = new MonacoCodeLensProvider {
    def provideCodeLenses(params: MonacoCodeLensParams): Future[List[MonacoCodeLens]] = provide(params)
    def pressed(p: MonacoCodeLensPress): Unit = press(p)
  }
}

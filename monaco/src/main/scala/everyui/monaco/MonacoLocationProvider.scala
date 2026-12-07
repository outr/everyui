package everyui.monaco

import scala.concurrent.Future

/** Places in the code for the symbol at a position: its implementations (`MonacoLanguages.registerImplementationProvider`),
  * its type's definition (`registerTypeDefinitionProvider`), or its declaration (`registerDeclarationProvider`). One in
  * a file no editor shows goes to the app's opener, as go to definition does. */
trait MonacoLocationProvider {
  def provideLocations(params: MonacoProviderParams): Future[List[MonacoLocation]]
}

object MonacoLocationProvider {
  def apply(f: MonacoProviderParams => Future[List[MonacoLocation]]): MonacoLocationProvider = new MonacoLocationProvider {
    def provideLocations(params: MonacoProviderParams): Future[List[MonacoLocation]] = f(params)
  }
}

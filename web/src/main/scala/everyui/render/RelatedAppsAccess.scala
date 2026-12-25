package everyui.render

import everyui.RelatedApp
import everyui.async.Task
import org.scalajs.dom

import scala.scalajs.js

/** The site's own apps on this device (`Platform.relatedApps`), through `navigator.getInstalledRelatedApps`: Chrome's
  * and its kin's, in a page of its own over https. A browser without it, a frame (which it refuses) or an answer that
  * is not understood is None. */
object RelatedAppsAccess {
  private def navigator: js.Dynamic = dom.window.navigator.asInstanceOf[js.Dynamic]

  def installed(): Task[Option[List[RelatedApp]]] = Task.async[Option[List[RelatedApp]]] { done =>
    val asked = try {
      if (js.typeOf(navigator.getInstalledRelatedApps) != "function") None
      else Some(navigator.getInstalledRelatedApps().asInstanceOf[js.Promise[js.Array[js.Dynamic]]])
    } catch { case _: Throwable => None }
    asked match {
      case None => done(None)
      case Some(answer) =>
        answer
          .`then`[Option[List[RelatedApp]]]((apps: js.Array[js.Dynamic]) => read(apps))
          .`catch`[Option[List[RelatedApp]]]((_: Any) => None)
          .`then`[Unit]((apps: Option[List[RelatedApp]]) => done(apps))
    }
  }

  private def read(apps: js.Array[js.Dynamic]): Option[List[RelatedApp]] =
    Some(apps.toList.flatMap(a => RelatedApp.of(field(a.id), field(a.version))))

  private def field(v: js.Dynamic): Option[String] = if (js.typeOf(v) == "string") Some(v.asInstanceOf[String]) else None
}

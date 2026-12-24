package everyui.render

import android.webkit.{CookieManager, WebView}
import androidx.webkit.{ProfileStore, WebStorageCompat, WebViewCompat, WebViewFeature}

import scala.jdk.CollectionConverters.*

/** Profiles of their own for pages that are to leave nothing behind (`everyui.component.WebView.fresh`), through
  * androidx.webkit's (EveryUILibraries.webkit), where the app has it and the device's web view has more profiles than one.
  *
  * Android's web view has no profile kept in memory: each is a folder of the app's on the device, so one is made for each
  * such view, under a name nobody else is given, and emptied as its view goes (`empty`: its cookies, storage and cache).
  * The folder itself cannot be deleted by the process that used it (`ProfileStore.deleteProfile` refuses a profile
  * loaded in this process), so its name is kept, and it is deleted by a later one (`sweep`). A process that ended before
  * it emptied one (a crash, the app killed) left what was in it: such a one is `full`, and is deleted soon after the app
  * next starts, though that loads the engine; the emptied ones wait until a page loads it anyway. */
object WebFresh {
  private val Prefix = "everyui-fresh-"
  // the names of the profiles made and not yet deleted, by whether they were emptied
  private val Full = "everyui.web.fresh.full"
  private val Emptied = "everyui.web.fresh.emptied"

  private var asked: Option[Option[String]] = None
  /** Why a page can have no profile of its own here, None where it can. The first asking loads the engine. */
  def why: Option[String] = synchronized {
    asked.getOrElse {
      val answer =
        try {
          if (WebViewFeature.isFeatureSupported(WebViewFeature.MULTI_PROFILE)) None
          else Some("this device's web view has one profile alone (WebViewFeature.MULTI_PROFILE)")
        } catch {
          case _: NoClassDefFoundError => Some("androidx.webkit is not in the app (EveryUILibraries.webkit)")
          case t: Throwable => Some("the web view did not say whether it has profiles: " + t.getClass.getName)
        }
      asked = Some(answer)
      answer
    }
  }

  /** `view`, just made and nothing done with it yet, put in a new profile: its name, or why it could not be. */
  def give(view: WebView): Either[String, String] = {
    val name = Prefix + java.util.UUID.randomUUID().toString
    try {
      sweep()
      // (its name kept, on the disk, before there is anything in it)
      keep(Full, names(Full) + name)
      WebViewCompat.setProfile(view, name)
      Right(name)
    } catch { case t: Throwable =>
      Platform.log("[web] a page could not be given a profile of its own: " + t.getClass.getName)
      Left("the web view gave the page no profile of its own: " + t.getClass.getName)
    }
  }

  /** The cookies profile `name` has. */
  def cookies(name: String): Option[CookieManager] =
    try Option(ProfileStore.getInstance().getProfile(name)).map(_.getCookieManager)
    catch { case _: Throwable => None }

  /** Profile `name` emptied, its view destroyed: its cookies, what its pages stored, its cache. */
  def empty(name: String): Unit =
    try Option(ProfileStore.getInstance().getProfile(name)).foreach { profile =>
      val cookies = profile.getCookieManager
      cookies.removeAllCookies(null)
      cookies.flush()
      profile.getWebStorage.deleteAllData()
      profile.getGeolocationPermissions.clearAll()
      // (and all of it at once where the web view can, its cache, its databases and its workers with it, told as it is
      // done; where it cannot, the view cleared its cache as it went, RenderNode.releaseWeb, and what is left goes with
      // the folder)
      if (WebViewFeature.isFeatureSupported(WebViewFeature.DELETE_BROWSING_DATA))
        WebStorageCompat.deleteBrowsingData(profile.getWebStorage, () => emptied(name))
    } catch { case t: Throwable => Platform.log("[web] a page's own profile was not emptied: " + t.getClass.getName) }

  private def emptied(name: String): Unit = {
    keep(Emptied, names(Emptied) + name)
    keep(Full, names(Full) - name)
  }

  private var swept = false

  /** The profiles earlier processes left, deleted, once a process: on the main thread, as the engine is loaded for a page
    * anyway (Nodes.web), or soon after a start that has a full one to delete (`started`). */
  def sweep(): Unit = if (!swept) {
    swept = true
    val left = names(Full) ++ names(Emptied)
    if (left.nonEmpty && why.isEmpty) try {
      val store = ProfileStore.getInstance()
      val there = store.getAllProfileNames.asScala.toSet
      left.foreach { name =>
        val gone =
          try !there.contains(name) || store.deleteProfile(name)
          catch { case t: Throwable =>
            Platform.log("[web] a page's own profile was not deleted: " + t.getClass.getName)
            false
          }
        if (gone) {
          keep(Full, names(Full) - name)
          keep(Emptied, names(Emptied) - name)
        }
      }
    } catch { case t: Throwable => Platform.log("[web] pages' own profiles were not deleted: " + t.getClass.getName) }
  }

  /** The app started: a profile an earlier process ended with something in it is deleted, a few seconds on, as that loads
    * the engine on the main thread. Nothing is loaded where there is none. */
  def started(): Unit = if (names(Full).nonEmpty)
    new android.os.Handler(android.os.Looper.getMainLooper).postDelayed(() => sweep(), 5000L)

  private def names(key: String): Set[String] =
    Option(Host.settings.getStringSet(key, null)).map(_.asScala.toSet).getOrElse(Set.empty)
  private def keep(key: String, names: Set[String]): Unit =
    Host.settings.edit().putStringSet(key, new java.util.HashSet[String](names.asJava)).commit()
}

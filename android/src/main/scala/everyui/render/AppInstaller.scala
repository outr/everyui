package everyui.render

import android.content.{BroadcastReceiver, Context, Intent, IntentFilter}
import android.content.pm.{ApplicationInfo, PackageInstaller, PackageManager}
import android.os.Build
import java.io.{File, FileInputStream, FileOutputStream}
import java.net.{HttpURLConnection, URL}
import java.security.SecureRandom

/** An app installing a newer build of itself, for a copy no store installed (Platform.installApp): the APK fetched to
  * the cache, then handed to the system's PackageInstaller, which asks the viewer itself — nothing installs without
  * their say. A store install never does this: Play forbids it, and Amazon expects its own updates.
  *
  * The confirmation is not shown by committing the session. The system answers the commit with "pending user action"
  * and the screen to show, which the app has to start; left alone, the download ends in silence (the Flutter app's
  * "it says downloading but it doesn't install", 2026-08-17). The answer comes to a receiver made for the one install.
  *
  * That receiver needs nothing in the manifest, and before Android 13 any app may send to one. So it listens to an action
  * of its own, 128 random bits that only this process and the system know: the intent is held by the system as this
  * app's PendingIntent, for this package alone, and Android tells no app what another's receivers listen to. An answer must
  * also be for the session it was made for, and a screen is started only where it is the system's (`question`).
  *
  * Before the system has the file it must be this app, signed by the same key and no older (`AppInstallRules.refused`).
  *
  * An app that updates itself takes `everyui.update.SelfUpdate` (0.1.112) instead: it is told the file's size and hash and
  * checks them, takes only https, goes on with the app closed, and need not ask where Android allows. This one is kept for
  * the apps that have it, plain http with it, as an app may be fetching from a server that has no other: the file is
  * checked all the same, but others on the way can read it. */
object AppInstaller {
  private val Answer = "everyui.INSTALL_RESULT."
  private val random = new SecureRandom

  /** Whether it may install at all: Android 8's per-app "install unknown apps", which the viewer gives in Settings. */
  def allowed: Boolean = InstallSession.allowed(Host.activity)

  /** The Settings screen where that is given, for this app. */
  def openSettings(): Unit = {
    try Host.activity.startActivity(InstallSession.page(Host.activity))
    catch { case t: Throwable => Platform.logError("install: no settings screen", t) }
  }

  /** The APK at `url` fetched (`progress` from 0 to 1 while it comes) and handed to the installer; `done` hears
    * nothing when the system has it, or what went wrong. Everything the viewer sees is on the main thread. */
  def install(url: String, progress: Double => Unit, done: Option[String] => Unit): Unit = {
    def main(f: => Unit): Unit = Host.activity.runOnUiThread(() => f)
    if (AppInstallRules.open(url))
      Platform.log("install: WARNING the update is fetched over plain http, which others on the way can read: use https")
    new Thread(() => {
      var file: Option[File] = None
      val failure: Option[String] =
        try {
          // a file of its own, so that two at once do not write over each other
          val apk = File.createTempFile("update", ".apk", folder)
          file = Some(apk)
          fetched(url, apk, share => main(progress(share))).orElse(refused(apk)).orElse {
            commit(apk)
            None
          }
        }
        catch {
          case t: Throwable =>
            // (by its kind alone, as its message may hold the address)
            Platform.log("install: failed, " + t.getClass.getName)
            Some(AppInstallRules.trouble(t))
        }
      // the system has a copy of its own
      file.foreach(_.delete())
      main(done(failure))
    }).start()
  }

  /** Where the files come, in the cache; as it is first asked for, what a process that was killed left there is
    * removed. */
  private lazy val folder: File = {
    val cache = Host.activity.getCacheDir
    val folder = new File(cache, "everyui-install")
    // (where it was before 0.1.112)
    new File(cache, "update.apk").delete()
    folder.mkdirs()
    Option(folder.listFiles()).foreach(_.foreach(_.delete()))
    folder
  }

  // the APK at `url` in `file`, or what went wrong
  private def fetched(url: String, file: File, progress: Double => Unit): Option[String] = {
    // (one on a pinned origin cannot be held to its key here: Network.origins)
    everyui.network.PinnedFetch.refuse(url)
    val connection = new URL(url).openConnection().asInstanceOf[HttpURLConnection]
    connection.setConnectTimeout(15000)
    connection.setReadTimeout(30000)
    // an APK is not kept a second time, among the app's pictures
    connection.setUseCaches(false)
    if (connection.getResponseCode != 200) Some("The download failed (" + connection.getResponseCode.toString + ")")
    else {
      val total = connection.getContentLength.toLong
      var received = 0L
      val in = connection.getInputStream
      try {
        val out = new FileOutputStream(file)
        try InstallSession.copy(in, out) { (_, n) =>
          received += n
          if (total > 0) progress(received.toDouble / total)
        }
        finally out.close()
      }
      finally in.close()
      if (total > 0 && received < total) Some("The download was incomplete. Please try again.") else None
    }
  }

  // why the file is not to be installed over this app, in words, or None
  private def refused(file: File): Option[String] = {
    val context = Host.activity
    AppInstallRules.refused(UpdateFiles.installed(context), UpdateFiles.facts(context, file), Build.VERSION.SDK_INT)
      .map { why =>
        Platform.log("install: refused, " + why.toString)
        AppInstallRules.words(why)
      }
  }

  /** The file streamed into an installer session and committed; the system's answer comes to a receiver made for it. A
    * session that could not be is given up, as an app may have only so many. */
  private def commit(file: File): Unit = {
    val context = Host.activity.getApplicationContext
    val installer = context.getPackageManager.getPackageInstaller
    val id = installer.createSession(InstallSession.params(context))
    var listening: Option[BroadcastReceiver] = None
    try {
      val session = installer.openSession(id)
      try {
        val in = new FileInputStream(file)
        try {
          val out = session.openWrite("update.apk", 0, file.length())
          try {
            InstallSession.copy(in, out)((_, _) => ())
            session.fsync(out)
          }
          finally out.close()
        }
        finally in.close()
        val action = Answer + token()
        listening = Some(listen(context, action, id))
        val pending = InstallSession.answer(context, new Intent(action).setPackage(context.getPackageName), id)
        session.commit(pending.getIntentSender)
      }
      finally session.close()
    }
    catch {
      case t: Throwable =>
        listening.foreach(deaf(context, _))
        abandon(context, id)
        throw t
    }
  }

  // 128 bits nobody can guess, in hexadecimal
  private def token(): String = {
    val bytes = new Array[Byte](16)
    random.nextBytes(bytes)
    SelfUpdateRules.hex(bytes)
  }

  /** The system's answer to `session`, sent as `action`: its confirmation screen started where it asks for one, and heard
    * no more once it is done. */
  private def listen(context: Context, action: String, session: Int): BroadcastReceiver = {
    val receiver = new BroadcastReceiver {
      override def onReceive(from: Context, intent: Intent): Unit =
        if (intent.getIntExtra(PackageInstaller.EXTRA_SESSION_ID, -1) != session)
          Platform.log("install: an answer for another session")
        else intent.getIntExtra(PackageInstaller.EXTRA_STATUS, Int.MinValue) match {
          case PackageInstaller.STATUS_PENDING_USER_ACTION =>
            if (!Option(intent.getParcelableExtra[Intent](Intent.EXTRA_INTENT)).exists(ask(context, _))) {
              // nobody can answer it
              deaf(context, this)
              abandon(context, session)
            }
          case PackageInstaller.STATUS_SUCCESS =>
            Platform.log("install: done")
            deaf(context, this)
          case status =>
            Platform.log("install: status " + status.toString + " " +
              Option(intent.getStringExtra(PackageInstaller.EXTRA_STATUS_MESSAGE)).getOrElse(""))
            deaf(context, this)
        }
    }
    if (Build.VERSION.SDK_INT >= 33)
      context.registerReceiver(receiver, new IntentFilter(action), Context.RECEIVER_NOT_EXPORTED)
    else context.registerReceiver(receiver, new IntentFilter(action))
    receiver
  }

  // the system's question shown; whether it was
  private def ask(context: Context, confirm: Intent): Boolean =
    if (!question(context, confirm)) {
      Platform.log("install: what was to be shown is not the system's own question, and is not")
      false
    }
    else try {
      // nothing of this app's lent with it
      val lent = Intent.FLAG_GRANT_READ_URI_PERMISSION | Intent.FLAG_GRANT_WRITE_URI_PERMISSION |
        Intent.FLAG_GRANT_PERSISTABLE_URI_PERMISSION | Intent.FLAG_GRANT_PREFIX_URI_PERMISSION
      confirm.setFlags((confirm.getFlags & ~lent) | Intent.FLAG_ACTIVITY_NEW_TASK)
      Host.activity.startActivity(confirm)
      true
    }
    catch {
      case t: Throwable =>
        Platform.logError("install: the confirmation would not open", t)
        false
    }

  // whether `confirm` is the system's own question (AppInstallRules.asks)
  private def question(context: Context, confirm: Intent): Boolean = {
    val pkg = Option(confirm.getComponent).map(_.getPackageName).orElse(Option(confirm.getPackage))
    val system = pkg.flatMap { p =>
      try Some((context.getPackageManager.getApplicationInfo(p, 0).flags & ApplicationInfo.FLAG_SYSTEM) != 0)
      catch { case _: PackageManager.NameNotFoundException => None }
    }
    AppInstallRules.asks(context.getPackageName, pkg, system, Option(confirm.getAction).getOrElse(""))
  }

  private def deaf(context: Context, receiver: BroadcastReceiver): Unit =
    try context.unregisterReceiver(receiver)
    catch { case _: IllegalArgumentException => () }

  private def abandon(context: Context, session: Int): Unit =
    try context.getPackageManager.getPackageInstaller.abandonSession(session)
    catch { case _: Throwable => () }
}

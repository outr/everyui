package everyui.render

import android.content.{Context, Intent}
import android.content.pm.{PackageInstaller, PackageManager}
import android.net.ConnectivityManager
import android.os.{Build, Handler, Looper, UserManager}
import android.provider.Settings
import everyui.activity.{EveryUIActivity, ServiceRuntime}
import everyui.async.Task
import everyui.background.{Background, Work, WorkBackoff, WorkConstraints, WorkNetwork, WorkResult}
import everyui.update.{AppUpdate, NoUpdateReason, SelfUpdate, UpdateEvent, UpdateFailure, UpdateSource, UpdateState,
  UpdateSupport, UpdateWhen, UpdatedFrom}
import java.io.{File, FileInputStream, IOException}
import java.security.MessageDigest
import java.util.concurrent.{CountDownLatch, ExecutorService, Executors}
import java.util.concurrent.atomic.AtomicInteger

/** An app updating itself (`everyui.update.SelfUpdate`) on Android, where the build turns it on (`everyuiSelfUpdate`:
  * the meta-data "everyui.selfupdate", the permissions and `SelfUpdateReceiver`), in a copy no store installed.
  *
  * The update on its way is kept in the app's settings (`UpdateRecord`), its address and headers sealed
  * (`UpdateOrigin`), so each step may run in a process begun for it: its file is fetched (`UpdateFetch`), hashed and
  * looked at (`UpdateFiles`, `SelfUpdateRules.refused`) by scheduled work, and handed to Android's PackageInstaller by
  * that work, by another a minute after the app has gone out of sight, or as the app asks. What is handed over is hashed
  * as it is written into the session, and given up unless it is the very file that was checked.
  *
  * Android answers `SelfUpdateReceiver`. Where it would ask the person, its question is shown over the app if they see it;
  * otherwise the session is given up, the app told (`UpdateEvent.UpdateNeedsPerson`), and a new one made as it asks again
  * with the app in front: a question kept would be lost as the device starts again. Android ends the app's process as it
  * puts the new version in, which finds the record and says what it was updated from (`settle`).
  *
  * Everything that reads the file, or waits, runs on one thread of its own, one thing after another. */
object SelfUpdateAccess {
  private val appMeta = "everyui.selfupdate"
  private val answerIntent = "everyui.update.ANSWER"
  private val recordSetting = "everyui.update"
  private val originSecret = "everyui.update.origin"
  private val failureSetting = "everyui.update.failure"
  private val updatedSetting = "everyui.update.updated"
  private val toldSetting = "everyui.update.told"
  // PackageInstaller's extras that its public face does not name
  private val legacyExtra = "android.content.pm.extra.LEGACY_STATUS"
  private val developerExtra = "android.content.pm.extra.DEVELOPER_VERIFICATION_FAILURE_REASON"
  /** How long after the app has gone out of sight it is taken as not in use, in seconds: a look at another app is not
    * the end of it. */
  private val afterAway = 60.0
  /** How long until a busy app is asked again, in seconds. */
  private val whileBusy = 900.0
  /** How long one run fetches before it leaves the rest to the next, inside the ten minutes a job has. */
  private val runTime = 480000L

  private lazy val worker: ExecutorService = Executors.newSingleThreadExecutor(r => {
    val thread = new Thread(r, "everyui-update")
    thread.setDaemon(true)
    thread
  })
  private lazy val main = new Handler(Looper.getMainLooper)
  // what is being fetched is told to stop by this moving on
  private val turn = new AtomicInteger
  // the session this process handed to Android and has not been answered for
  @volatile private var handed = 0
  @volatile private var declared: Option[Boolean] = None
  private var watching = false

  private def context: Context = ServiceRuntime.context

  // --- whether it may -------------------------------------------------------------------------------------------

  private def inBuild: Boolean = declared.getOrElse {
    val is = try {
      val info = context.getPackageManager.getApplicationInfo(context.getPackageName, PackageManager.GET_META_DATA)
      Option(info.metaData).exists(_.getBoolean(appMeta, false)) && BackgroundAccess.supported()
    }
    catch { case _: Throwable => false }
    declared = Some(is)
    is
  }

  private def store: Option[String] = {
    val pm = context.getPackageManager
    val self = context.getPackageName
    if (Build.VERSION.SDK_INT >= 30) {
      val info = pm.getInstallSourceInfo(self)
      val owner = if (Build.VERSION.SDK_INT >= 34) Option(info.getUpdateOwnerPackageName) else None
      val source = if (Build.VERSION.SDK_INT >= 33) info.getPackageSource else 0
      SelfUpdateRules.store(self, Option(info.getInstallingPackageName), owner, source)
    }
    else SelfUpdateRules.store(self, Option(pm.getInstallerPackageName(self)), None, 0)
  }

  private def forbidden: Boolean = {
    val users = context.getSystemService(classOf[UserManager])
    users.hasUserRestriction(UserManager.DISALLOW_INSTALL_UNKNOWN_SOURCES) ||
      users.hasUserRestriction(UserManager.DISALLOW_INSTALL_APPS) ||
      (Build.VERSION.SDK_INT >= 29 &&
        users.hasUserRestriction(UserManager.DISALLOW_INSTALL_UNKNOWN_SOURCES_GLOBALLY))
  }

  def support(): UpdateSupport =
    if (!inBuild) UpdateSupport.NoSelfUpdate(NoUpdateReason.NotInBuild)
    else try store match {
      case Some(name) => UpdateSupport.FromStore(name)
      case None =>
        if (forbidden) UpdateSupport.NoSelfUpdate(NoUpdateReason.ForbiddenByDevice)
        else if (InstallSession.allowed(context)) UpdateSupport.CanUpdate
        else UpdateSupport.NeedsLeave
    }
    catch {
      // not known who installed it: not offered
      case t: Throwable =>
        Platform.logError("update: whether the app may update itself could not be read", t)
        UpdateSupport.NoSelfUpdate(NoUpdateReason.ForbiddenByDevice)
    }

  def askLeave(done: UpdateSupport => Unit): Unit = support() match {
    case UpdateSupport.NeedsLeave => SettingsPages.installs(_ => done(support()))
    case other => done(other)
  }

  // --- what is kept ---------------------------------------------------------------------------------------------

  private def record: Option[UpdateRecord] = UpdateRecord.read(Platform.setting(recordSetting))

  /** The record as `f` makes it, where there is one, on disk before this returns where `now`: the process may be ended
    * the next moment. */
  private def change(now: Boolean = false)(f: UpdateRecord => UpdateRecord): Option[UpdateRecord] = synchronized {
    val after = record.map(f)
    after.foreach(r => keep(r, now))
    after
  }

  private def keep(r: UpdateRecord, now: Boolean = false): Unit = synchronized {
    if (now) Platform.saveSettingNow(recordSetting, r.written) else Platform.saveSetting(recordSetting, r.written)
    ()
  }

  private def forget(): Unit = synchronized {
    Platform.saveSetting(recordSetting, "")
    Secrets.put(originSecret, "")
  }

  def state(): UpdateState = record.map(_.phase) match {
    case None => UpdateState.NoUpdate
    case Some(UpdateRecord.fetching) => UpdateState.UpdateWaiting
    case Some(UpdateRecord.person) => UpdateState.UpdateAsksPerson
    case Some(UpdateRecord.installing) => UpdateState.UpdateInstalling
    case Some(_) => UpdateState.UpdateStaged
  }

  def failure(): Option[UpdateFailure] = UpdateFailure.read(Platform.setting(failureSetting))

  def updated(): Option[UpdatedFrom] = {
    settle()
    UpdatedFrom.read(Platform.setting(updatedSetting))
  }

  def read(): Unit = {
    settle()
    Platform.saveSetting(failureSetting, "")
    Platform.saveSetting(updatedSetting, "")
  }

  /** Where the version running is newer than the one that last handed an update to Android, the update is done: what it
    * was updated from is kept for the app, and the rest forgotten. By whichever is first of Android's answer, its word that
    * the app was replaced, and the app itself as it starts. */
  private def settle(): Unit = synchronized {
    record.foreach { r =>
      val (code, name) = UpdateFiles.version(context)
      if (r.installed(code)) {
        Platform.log("update: done, " + r.fromCode.toString + " to " + code.toString)
        Platform.saveSetting(updatedSetting,
          UpdatedFrom(r.fromCode, r.fromName, code, name, r.asked, returned = false).written)
        Platform.saveSetting(toldSetting, "")
        Platform.saveSetting(failureSetting, "")
        Platform.saveSetting(recordSetting, "")
        show(UpdateState.NoUpdate)
        run("clearing") {
          Secrets.put(originSecret, "")
          UpdateFiles.clear(context)
        }
      }
    }
  }

  // --- what the app asks ----------------------------------------------------------------------------------------

  def offer(update: AppUpdate): Option[UpdateFailure] = {
    val refused = support() match {
      case UpdateSupport.CanUpdate => update.problem
      case UpdateSupport.NeedsLeave => Some(UpdateFailure.InstallNotAllowed)
      case _ => Some(UpdateFailure.UpdateNotOffered)
    }
    refused match {
      case Some(why) => said(why)
      case None =>
        turn.incrementAndGet()
        run("offering")(taken(update))
    }
    refused
  }

  private def taken(update: AppUpdate): Unit = {
    val before = record
    val same = before.filter(_.sameFile(update.size, update.hash))
    val checked = same.exists(_.phase != UpdateRecord.fetching) &&
      UpdateFiles.staged(context, update.hash).length == update.size
    // one the person asked for stays so, though the app offers it again in the ordinary way
    val asked = update.when == UpdateWhen.RightAway || same.exists(_.asked)
    val when = if (asked) UpdateWhen.RightAway else update.when
    Platform.saveSetting(failureSetting, "")
    if (same.exists(_.phase == UpdateRecord.installing) && handed != 0) Platform.log("update: already going in")
    else if (checked) {
      // the same one again: as it was, but for when it goes in (one that asks the person is not asked silently again)
      // and one whose installing was lost waits again
      change()(r => r.copy(phase = if (r.phase == UpdateRecord.installing) UpdateRecord.staged else r.phase,
        when = when, unmetered = update.unmetered, asked = asked))
      if (when == UpdateWhen.RightAway || !same.exists(_.phase == UpdateRecord.person)) next()
    }
    else {
      before.foreach(r => abandon(r.session))
      UpdateFiles.ready(context, update.hash)
      Secrets.put(originSecret, UpdateOrigin.written(update.source))
      keep(UpdateRecord(UpdateRecord.fetching, update.size, update.hash, when, update.unmetered, asked))
      Platform.log("update: offered, " + update.size.toString + " bytes, " + update.when.toString)
      show(UpdateState.UpdateWaiting)
      fetchLater(update.source, update.unmetered)
    }
  }

  private def fetchLater(source: UpdateSource, unmetered: Boolean): Unit = {
    val network = source match {
      case UpdateSource.FromPath(_) => WorkNetwork.NotNeeded
      case UpdateSource.FromAddress(_, _) => if (unmetered) WorkNetwork.Unmetered else WorkNetwork.Connected
    }
    Work.once(SelfUpdate.workKey, WorkConstraints(network = network), expedited = true)
    ()
  }

  private def installLater(seconds: Double): Unit = {
    Work.once(SelfUpdate.installKey, backoff = WorkBackoff(exponential = false, seconds = whileBusy), delay = seconds)
    ()
  }

  def install(): Boolean = {
    settle()
    val asked = change()(_.copy(when = UpdateWhen.RightAway, asked = true))
    // one being fetched goes in once it has been checked, as its record now says
    if (asked.exists(_.phase != UpdateRecord.fetching)) run("installing") {
      record.foreach { r =>
        if (r.phase == UpdateRecord.installing && handed != 0) Platform.log("update: already going in")
        else if (r.phase != UpdateRecord.fetching) hand(r)
      }
    }
    asked.nonEmpty
  }

  def cancel(): Unit = {
    turn.incrementAndGet()
    if (inBuild) {
      Work.cancel(SelfUpdate.workKey)
      Work.cancel(SelfUpdate.installKey)
      run("cancelling") {
        val before = record
        dropped()
        before.foreach(r => abandon(r.session))
      }
    }
  }

  // --- its work ------------------------------------------------------------------------------------------------

  /** Whether scheduled work `key` is an update's (`BackgroundWork`). */
  def owns(key: String): Boolean = key == SelfUpdate.workKey || key == SelfUpdate.installKey

  /** WorkManager stopped a run of `key`: its network is gone, or its time is up. */
  def stopped(key: String): Unit = if (key == SelfUpdate.workKey) {
    turn.incrementAndGet()
    ()
  }

  def work(key: String): Task[WorkResult] = Task.async[WorkResult] { done =>
    worker.execute(() => done(
      try {
        settle()
        record match {
          case Some(r) if r.phase == UpdateRecord.fetching => if (key == SelfUpdate.workKey) fetch(r) else WorkResult.Done
          case Some(r) if r.phase == UpdateRecord.staged => again(r, key)
          case _ => WorkResult.Done
        }
      }
      catch {
        case t: Throwable =>
          Platform.logError("update: its work failed", t)
          WorkResult.Retry
      }))
  }

  private def fetch(r: UpdateRecord): WorkResult = {
    val mine = turn.get
    val until = System.nanoTime + runTime * 1000000L
    val going = () => turn.get == mine && System.nanoTime < until
    UpdateFiles.ready(context, r.sha256)
    val part = UpdateFiles.part(context, r.sha256)
    val source = UpdateOrigin.read(Secrets.get(originSecret))
    val far = source.exists {
      case UpdateSource.FromAddress(_, _) => true
      case UpdateSource.FromPath(_) => false
    }
    if (far && r.unmetered && context.getSystemService(classOf[ConnectivityManager]).isActiveNetworkMetered)
      WorkResult.Retry
    else source match {
      case None =>
        // its address could not be unsealed: the app is to offer it again
        failed(UpdateFailure.DownloadRefused(0))
        WorkResult.Done
      case Some(from) =>
        var shown = 0L
        val progress = (received: Long) => {
          val now = System.nanoTime
          if (received == r.size || now - shown > 250000000L) {
            shown = now
            show(UpdateState.UpdateFetching(received, r.size))
          }
        }
        new UpdateFetch(part, r.size, going, progress).run(from) match {
          case UpdateFetched.Complete =>
            if (turn.get == mine) checked(r, part) else WorkResult.Retry
          case UpdateFetched.Failed(why) =>
            if (turn.get == mine) failed(why)
            WorkResult.Done
          case UpdateFetched.Interrupted | UpdateFetched.Stopped =>
            if (record.exists(_.phase == UpdateRecord.fetching)) show(UpdateState.UpdateWaiting)
            WorkResult.Retry
        }
    }
  }

  private def checked(r: UpdateRecord, part: File): WorkResult = {
    show(UpdateState.UpdateChecking)
    val why =
      if (UpdateFiles.hash(part) != r.sha256) Some(UpdateFailure.WrongHash)
      else SelfUpdateRules.refused(UpdateFiles.installed(context), UpdateFiles.facts(context, part), Build.VERSION.SDK_INT)
    val file = UpdateFiles.staged(context, r.sha256)
    why match {
      case Some(f) => failed(f)
      case None if !part.renameTo(file) => failed(UpdateFailure.InstallNoRoom)
      case None =>
        // (the app may have asked for it meanwhile: the record as it is now)
        change()(_.copy(phase = UpdateRecord.staged)).foreach { now =>
          Platform.log("update: checked, " + now.when.toString)
          show(UpdateState.UpdateStaged)
          if (now.when != UpdateWhen.RightAway) tell(UpdateEvent.UpdateReady)
          record.filter(_.phase == UpdateRecord.staged).foreach(again(_, SelfUpdate.workKey))
        }
    }
    WorkResult.Done
  }

  /** A checked update that goes in by itself, handed to Android where the app is not in use. */
  private def again(r: UpdateRecord, key: String): WorkResult = r.when match {
    case UpdateWhen.WhenAsked => WorkResult.Done
    case UpdateWhen.RightAway =>
      hand(r)
      WorkResult.Done
    case UpdateWhen.WhenUnused => onMain(use(), InUse.Busy) match {
      case InUse.Seen | InUse.Busy =>
        // told as it goes out of sight (`watch`), and looked at again now and then all the same: leaving the app may end
        // its process before what it schedules then is kept
        Platform.log("update: the app is in use, tried again later")
        later { watch() }
        if (key == SelfUpdate.installKey) WorkResult.Retry
        else {
          installLater(whileBusy)
          WorkResult.Done
        }
      case InUse.Free =>
        hand(r)
        WorkResult.Done
    }
  }

  // on the main thread, as the app's own answer is asked there
  private def use(): InUse =
    if (EveryUIActivity.inSight) InUse.Seen
    else if (SelfUpdate.held || ServiceRuntime.active || BackgroundAccess.atWork ||
      Background.app.exists(_.busyForUpdate())) InUse.Busy
    else InUse.Free

  /** What is to become of an update just checked, or offered again. */
  private def next(): Unit = record.foreach { r =>
    if (r.when == UpdateWhen.RightAway) hand(r)
    else if (r.when == UpdateWhen.WhenUnused) {
      later { watch() }
      installLater(0.0)
    }
  }

  // once a process: an update that waits goes in a while after the app has gone out of sight. On the main thread
  private def watch(): Unit = if (!watching) {
    watching = true
    Platform.onAway(() => if (record.exists(r => r.phase == UpdateRecord.staged && r.when != UpdateWhen.WhenAsked))
      installLater(afterAway))
    ()
  }

  // --- handed to Android ----------------------------------------------------------------------------------------

  private def hand(r: UpdateRecord): Unit = {
    val file = UpdateFiles.staged(context, r.sha256)
    support() match {
      case UpdateSupport.NeedsLeave => failed(UpdateFailure.InstallNotAllowed)
      case UpdateSupport.CanUpdate =>
        if (file.length != r.size) {
          // gone, which nothing of the app's does: fetched again
          change()(_.copy(phase = UpdateRecord.fetching, session = 0))
          show(UpdateState.UpdateWaiting)
          UpdateOrigin.read(Secrets.get(originSecret)).foreach(fetchLater(_, r.unmetered))
        }
        else {
          val installed = UpdateFiles.installed(context)
          val offered = UpdateFiles.facts(context, file)
          SelfUpdateRules.refused(installed, offered, Build.VERSION.SDK_INT) match {
            case Some(UpdateFailure.NotNewer) =>
              // this version or a later one came another way since: nothing to tell
              Platform.log("update: the app is as new already")
              dropped()
            case Some(why) => failed(why)
            case None =>
              abandon(r.session)
              val silent = offered.exists(o => SelfUpdateRules.maySilently(Build.VERSION.SDK_INT, o.targetSdk))
              if (!silent && !onMain(EveryUIActivity.inSight, false)) needsPerson()
              else commit(r, file, installed)
          }
        }
      case _ => failed(UpdateFailure.UpdateNotOffered)
    }
  }

  private def commit(r: UpdateRecord, file: File, installed: UpdateFacts): Unit = {
    val installer = context.getPackageManager.getPackageInstaller
    var id = 0
    try {
      val params = InstallSession.params(context)
      params.setSize(r.size)
      if (Build.VERSION.SDK_INT >= 31)
        params.setRequireUserAction(PackageInstaller.SessionParams.USER_ACTION_NOT_REQUIRED)
      id = installer.createSession(params)
      val session = installer.openSession(id)
      try {
        // hashed as it goes in, so what Android has is what was checked
        val digest = MessageDigest.getInstance("SHA-256")
        val in = new FileInputStream(file)
        try {
          val out = session.openWrite("update.apk", 0L, r.size)
          try {
            InstallSession.copy(in, out)((bytes, n) => digest.update(bytes, 0, n))
            session.fsync(out)
          }
          finally out.close()
        }
        finally in.close()
        if (SelfUpdateRules.hex(digest.digest()) != r.sha256) {
          abandon(id)
          failed(UpdateFailure.WrongHash)
        }
        else {
          val number = id
          change(now = true)(_.copy(phase = UpdateRecord.installing, session = number, fromCode = installed.code,
            fromName = installed.name))
          handed = id
          show(UpdateState.UpdateInstalling)
          Platform.log("update: handed to Android, session " + id.toString)
          val answer = new Intent(context, classOf[SelfUpdateReceiver]).setAction(answerIntent)
          session.commit(InstallSession.answer(context, answer, id).getIntentSender)
        }
      }
      finally session.close()
    }
    catch {
      case t: Throwable =>
        Platform.logError("update: not handed to Android", t)
        handed = 0
        abandon(id)
        val full = t.isInstanceOf[IOException] && file.getParentFile.getUsableSpace < r.size
        failed(if (full) UpdateFailure.InstallNoRoom else UpdateFailure.InstallFailed(1))
    }
  }

  // a session given up; its last answer, where it has one, is for a session no longer the record's
  private def abandon(session: Int): Unit = if (session != 0)
    try context.getPackageManager.getPackageInstaller.abandonSession(session)
    catch { case _: Throwable => () }

  private def needsPerson(): Unit = {
    val before = record.map(_.session).getOrElse(0)
    change()(_.copy(phase = UpdateRecord.person, session = 0, fromCode = 0L))
    abandon(before)
    show(UpdateState.UpdateAsksPerson)
    Platform.log("update: Android asks the person, and the app is not in front")
    tell(UpdateEvent.UpdateNeedsPerson)
  }

  /** Android's answer (`SelfUpdateReceiver`), `finish` once it has been dealt with. */
  def answered(context: Context, intent: Intent, finish: () => Unit): Unit = {
    BackgroundAccess.start(context)
    worker.execute(() =>
      try {
        val status = intent.getIntExtra(PackageInstaller.EXTRA_STATUS, Int.MinValue)
        val session = intent.getIntExtra(PackageInstaller.EXTRA_SESSION_ID, 0)
        val ours = record.exists(r => r.phase == UpdateRecord.installing && r.session == session && session != 0)
        if (session == handed) handed = 0
        if (status == PackageInstaller.STATUS_SUCCESS) settle()
        else if (!ours) Platform.log("update: an answer for a session given up")
        else if (status == PackageInstaller.STATUS_PENDING_USER_ACTION) {
          if (!onMain(asked(intent), false)) needsPerson()
        }
        else {
          val legacy = intent.getIntExtra(legacyExtra, 0)
          Platform.log("update: Android refused it, status " + status.toString + ", " + legacy.toString)
          failed(SelfUpdateRules.failure(status, legacy, intent.hasExtra(developerExtra)))
        }
      }
      catch { case t: Throwable => Platform.logError("update: Android's answer", t) }
      finally finish())
  }

  // Android's question shown over the app, where the person sees it
  private def asked(intent: Intent): Boolean = {
    val question =
      if (Build.VERSION.SDK_INT >= 33) Option(intent.getParcelableExtra(Intent.EXTRA_INTENT, classOf[Intent]))
      else Option(intent.getParcelableExtra[Intent](Intent.EXTRA_INTENT))
    EveryUIActivity.inSight && question.exists { q =>
      try {
        Host.activity.startActivity(q)
        true
      }
      catch {
        case t: Throwable =>
          Platform.logError("update: Android's question would not open", t)
          false
      }
    }
  }

  // --- what became of it ----------------------------------------------------------------------------------------

  private def said(why: UpdateFailure): Unit = {
    Platform.log("update: refused, " + UpdateFailure.written(why))
    Platform.saveSetting(failureSetting, UpdateFailure.written(why))
  }

  private def failed(why: UpdateFailure): Unit = {
    said(why)
    val kept = SelfUpdateRules.keeps(why) &&
      record.exists(r => UpdateFiles.staged(context, r.sha256).length == r.size)
    if (kept) {
      // not by itself again: as the app asks
      change()(_.copy(phase = UpdateRecord.staged, when = UpdateWhen.WhenAsked, asked = false, session = 0,
        fromCode = 0L))
      show(UpdateState.UpdateStaged)
    }
    else dropped()
    tell(UpdateEvent.UpdateRefused(why))
  }

  private def dropped(): Unit = {
    forget()
    UpdateFiles.clear(context)
    show(UpdateState.NoUpdate)
  }

  /** The app was replaced by another version (`BackgroundAccess`, before its `onRestart`): where that was its own update,
    * it is brought back for a person who asked, if Android lets it, and told. */
  def replaced(): Task[Unit] =
    if (Platform.setting(recordSetting).isEmpty && Platform.setting(updatedSetting).isEmpty) Task.unit
    else Task.async[Unit] { done =>
      worker.execute(() =>
        try {
          settle()
          UpdatedFrom.read(Platform.setting(updatedSetting)).filter(_ => Platform.setting(toldSetting).isEmpty)
            .foreach { u =>
              Platform.saveSetting(toldSetting, "1")
              val seen = onMain(EveryUIActivity.inSight, false)
              val told = u.copy(returned = u.asked && (seen || front()))
              Platform.saveSetting(updatedSetting, told.written)
              tell(UpdateEvent.UpdateDone(told))
            }
        }
        catch { case t: Throwable => Platform.logError("update: after it", t) }
        finally later { done(()) })
    }

  // the app started again from the background, which Android 10 and later let no app do but one the person lets show
  // over others
  private def front(): Boolean =
    (Build.VERSION.SDK_INT < 29 || Settings.canDrawOverlays(context)) && {
      val pm = context.getPackageManager
      Option(pm.getLaunchIntentForPackage(context.getPackageName))
        .orElse(Option(pm.getLeanbackLaunchIntentForPackage(context.getPackageName))).exists { launch =>
          try {
            context.startActivity(launch.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
            true
          }
          catch { case _: Throwable => false }
        }
    }

  /** The app opened (`EveryUIActivity`): an update on its way looked at again, nothing where there is none. One this
    * process did not hand over and that has not gone in was lost (the device started again, the question left): it is
    * checked still, and waits. */
  def opened(): Unit = if (Platform.setting(recordSetting).nonEmpty && inBuild) {
    watch()
    run("looking again") {
      settle()
      record.foreach { r =>
        if (r.phase == UpdateRecord.installing && handed == 0) {
          // (not at once, in front of a person who has just opened the app, though they had asked for it then)
          change()(now => now.copy(phase = UpdateRecord.staged, session = 0, fromCode = 0L, asked = false,
            when = if (now.when == UpdateWhen.RightAway) UpdateWhen.WhenUnused else now.when))
          abandon(r.session)
          show(UpdateState.UpdateStaged)
          if (r.when != UpdateWhen.WhenAsked) installLater(whileBusy)
        }
        else if (r.phase == UpdateRecord.fetching && !Work.pending(SelfUpdate.workKey))
          UpdateOrigin.read(Secrets.get(originSecret)).foreach(fetchLater(_, r.unmetered))
      }
    }
  }

  // the app's BackgroundApp told, and waited for as long as a receiver has. On the worker
  private def tell(event: UpdateEvent): Unit = {
    val answered = new CountDownLatch(1)
    onMain(BackgroundAccess.start(context), ())
    BackgroundAccess.run("update " + event.toString.takeWhile(_ != '('), Background.update(event),
      BackgroundAccess.receiverDeadline, ())(_ => answered.countDown())
    answered.await()
  }

  // --- threads -------------------------------------------------------------------------------------------------

  private def run(what: String)(f: => Unit): Unit = worker.execute(() =>
    try f catch { case t: Throwable => Platform.logError("update: " + what, t) })

  private def later(f: => Unit): Unit = {
    main.post(() => f)
    ()
  }

  // `f` asked on the main thread and waited for, `otherwise` where it throws. From the worker alone
  private def onMain[T](f: => T, otherwise: T): T = {
    val answered = new CountDownLatch(1)
    var answer = otherwise
    main.post { () =>
      try answer = f
      catch { case t: Throwable => Platform.logError("update: asked on the main thread", t) }
      finally answered.countDown()
    }
    answered.await()
    answer
  }

  private def show(state: UpdateState): Unit = later {
    if (SelfUpdate.current.get != state) SelfUpdate.current @= state
  }
}

package everyui.sbt

import sbt.*
import sbt.Keys.*
import sbt.librarymanagement.DependencyResolution

/** An EveryUI app's build side for the desktop, Android, the Roku and the Apple TV, on every project of a build that has
  * the plugin (`addSbtPlugin("com.outr" % "sbt-everyui" % …)`): the packaging helpers (AndroidApk, AndroidRuntime,
  * Aars, RokuChannel, AppleApp, EveryUILibraries), and tasks that take what those need out of the published EveryUI
  * artifacts, so an app builds every target with no EveryUI checkout:
  *
  * {{{
  *   libraryDependencies += "com.outr" %% "everyui-roku" % everyuiVersion.value,
  *   emitRoku := Def.uncached {
  *     (Compile / compile).value
  *     val conv = fileConverter.value
  *     val out = RokuChannel.emit(streams.value.log.info(_), everyuiCompiler.value, (Compile / classDirectory).value,
  *       (Compile / fullClasspath).value.map(e => conv.toPath(e.data).toFile), everyuiEmitLibraries.value,
  *       baseDirectory.value / "out-roku", baseDirectory.value, "MyApp")
  *     RokuChannel.assemble(out, everyuiRokuRuntime.value, Seq(images), Seq(everyuiFonts.value), Nil, Some(icons))
  *   }
  * }}}
  *
  * Each task finds its EveryUI artifact on the project's classpath, and says which one to add when it is missing. */
object EveryUIPlugin extends AutoPlugin {
  override def requires: Plugins = plugins.JvmPlugin
  override def trigger: PluginTrigger = allRequirements

  object autoImport {
    // defs, not vals: each helper is loaded only when a build uses it, so loading the plugin never loads what one of
    // them needs (AndroidRuntime's ASM) for a build that packages no Android app
    def AndroidApk: everyui.sbt.AndroidApk.type = everyui.sbt.AndroidApk
    def AndroidRuntime: everyui.sbt.AndroidRuntime.type = everyui.sbt.AndroidRuntime
    def AndroidApiCheck: everyui.sbt.AndroidApiCheck.type = everyui.sbt.AndroidApiCheck
    def Aars: everyui.sbt.Aars.type = everyui.sbt.Aars
    def RokuChannel: everyui.sbt.RokuChannel.type = everyui.sbt.RokuChannel
    def AppleApp: everyui.sbt.AppleApp.type = everyui.sbt.AppleApp
    def VLCKit: everyui.sbt.VLCKit.type = everyui.sbt.VLCKit
    def EveryUILibraries: everyui.sbt.EveryUILibraries.type = everyui.sbt.EveryUILibraries
    def ProfileCollector: everyui.sbt.ProfileCollector.type = everyui.sbt.ProfileCollector
    // a Roku channel's split into its package and the remote bundle (RokuChannel.remote)
    type RokuRemote = everyui.sbt.RokuRemote
    def RokuRemote: everyui.sbt.RokuRemote.type = everyui.sbt.RokuRemote
    def RokuAssets: everyui.sbt.RokuAssets.type = everyui.sbt.RokuAssets

    val everyuiVersion = settingKey[String]("The EveryUI release this plugin belongs to, for the app's EveryUI dependencies")
    @transient val everyuiFonts = taskKey[File]("EveryUI's fonts, taken out of the EveryUI backend on the classpath, with everyuiAppFonts: a directory of .ttf files for the app's assets")
    val everyuiAppFonts = settingKey[Seq[File]]("The app's own font files (a face it registers with Faces.register), copied in beside EveryUI's by everyuiFonts and everyuiWebFonts; a name one of EveryUI's has fails the build")
    @transient val everyuiCompiler = taskKey[Seq[File]]("EveryUI's Roku and Swift compiler (everyui-compiler at everyuiVersion) and what it runs with: the classpath RokuChannel.emit and AppleApp.emit run it on")
    @transient val everyuiEmitLibraries = taskKey[Seq[File]]("What the compiler compiles through with the app: the everyui-roku or everyui-tvos jar, reactify's, and Spice's durable client")
    @transient val everyuiRokuRuntime = taskKey[File]("The Roku runtime (BrightScript and SceneGraph), taken out of the everyui-roku jar: a directory for RokuChannel.assemble")
    @transient val everyuiSwiftRuntime = taskKey[Seq[File]]("The Swift runtime and launcher, taken out of the everyui-tvos jar, for AppleApp.assemble")
    @transient val everyuiNoticeExtension = taskKey[Seq[File]]("The notification service extension of an iPhone or iPad app (its Swift and its Info.plist), taken out of the everyui-tvos jar, for AppleApp.noticeExtension")
    @transient val everyuiAppleInfoPlist = taskKey[File]("The Info.plist the Apple app is packaged with: EveryUI's template, out of the everyui-tvos jar, unless the app gives its own")
    @transient val everyuiCommit = taskKey[Option[String]]("The EveryUI commit the everyui jars on the classpath were published from (their manifest's EveryUI-Commit, \"-dirty\" after it if the tree had uncommitted changes), or None where there is none: for recording which EveryUI a build has")
    @transient val everyuiAndroidRules =taskKey[File]("The Android backend's shrinker rules, taken out of the everyui-android jar, for AndroidApk.build")
    @transient val everyuiEmbedAssets = taskKey[File]("The files of the embeds on the classpath (everyui-monaco-android's or -tvos's Monaco, everyui-terminal-android's or -tvos's xterm.js: everyui-monaco/<version>/, everyui-terminal/<version>/), taken out of their jars: a directory whose contents go into an APK's assets as they are; empty where there are none")

    // home-screen widgets on Android (AndroidWidgets): none unless everyuiWidgets names the app's WidgetApp
    type AndroidWidget = everyui.sbt.AndroidWidget
    def AndroidWidget: everyui.sbt.AndroidWidget.type = everyui.sbt.AndroidWidget
    val everyuiWidgets = settingKey[Option[String]]("The app's home-screen widgets on Android: the WidgetApp object with its kinds (\"com.example.MyWidgets\"), or None, the default, for none")
    val everyuiWidgetKinds = settingKey[Seq[AndroidWidget]]("Each widget kind as the launcher knows it (key, label, sizes, description, preview, update period, configurable): its key, label, description and sizes are checked against the WidgetApp's own kinds, and a difference fails the build")
    val everyuiAndroidManifestSource = settingKey[File]("The app's own AndroidManifest.xml, which everyuiAndroidManifest adds the widgets to (android/AndroidManifest.xml under the project)")
    @transient val everyuiAndroidManifest = taskKey[File]("The manifest for AndroidApk.build: the app's own as it is, or with its widgets' receivers, their meta-data and the configure screen where everyuiWidgets names any, and with what runs with the app closed where everyuiBackground names it, and with the provider and receiver of push notifications' pictures where it declares PushService, and with the services of its quick settings tiles where everyuiTiles names any")
    val everyuiAndroidRes = settingKey[File]("The app's own Android resources (res under the project), which everyuiAndroidResources adds the widgets' to")
    val everyuiToolJavaOptions = settingKey[Seq[String]]("JVM options for the tools the build runs in a java of their own: R8, L8 and bundletool (pass `javaOptions = everyuiToolJavaOptions.value` to AndroidApk.build) and EveryUI's compiler. `-Xmx8g`, collected by four threads, unless -Deveryui.toolJavaOptions or EVERYUI_TOOL_JAVA_OPTIONS says otherwise: with none, a JVM takes a quarter of the machine's memory")
    @transient val everyuiAndroidResources = taskKey[File]("The resources for AndroidApk.build: the app's own as they are, or with EveryUI's widget layouts (everyuiWidgetLayouts) and each kind's appwidget-provider where everyuiWidgets names any (the layouts alone where only everyuiBackground names one: a notice's own look is drawn with them), and a layout for each of everyuiNoticeEffects")
    @transient val everyuiWidgetLayouts = taskKey[File]("EveryUI's layouts and drawables a widget is drawn with, taken out of the everyui-android jar: a resource directory")
    @transient val everyuiWidgetRules = taskKey[Seq[File]]("The shrinker's rules for the widgets: the WidgetApp object and each kind's receiver, or none without widgets (everyuiAndroidRules has them too)")

    // quick settings tiles on Android (AndroidTiles): none unless named
    type AndroidTile = everyui.sbt.AndroidTile
    def AndroidTile: everyui.sbt.AndroidTile.type = everyui.sbt.AndroidTile
    val everyuiTiles = settingKey[Seq[AndroidTile]]("The app's tiles among Android's quick settings: each its key (everyui.launcher.Tiles), its label, its icon (\"@drawable/quick_chat\", white on transparent) and the path a press opens the app at; none by default")
    @transient val everyuiTileRules = taskKey[Seq[File]]("The shrinker's rules for the quick settings tiles: each tile's service, or none without everyuiTiles (everyuiAndroidRules has them too)")

    // pictures that play over a notice's own look (AndroidEffects): none unless named
    type AndroidEffect = everyui.sbt.AndroidEffect
    def AndroidEffect: everyui.sbt.AndroidEffect.type = everyui.sbt.AndroidEffect
    val everyuiNoticeEffects = settingKey[Seq[AndroidEffect]]("The app's pictures that play once over a notice's own look on Android (NoticeView.effect): each an animated vector among its resources (drawable/<name>.xml) and how long it plays in milliseconds, for which everyuiAndroidResources writes a layout; none by default")

    // what runs with the app closed on Android (AndroidBackground): nothing unless everyuiBackground names one
    val everyuiBackground = settingKey[Option[String]]("What runs with the app closed on Android: the BackgroundApp object (\"com.example.Background\"), whose handlers hear scheduled work, an ongoing notice's actions and the device starting again, or None, the default, for none")
    @transient val everyuiAndroidLibraries = taskKey[Seq[AndroidArchive]]("Every Android archive among the project's dependencies, each once (one a module, at the version resolved), opened: its classes, which the plugin puts on the compile classpath, its shrinker rules, and its resources where its classes read their own R class, for AndroidApk.build's libraries, which dexes, applies and links them")
    // an app that updates itself on Android (AndroidSelfUpdate): nothing of it unless the build turns it on
    val everyuiSelfUpdate = settingKey[Boolean]("Whether the app updates itself on Android (everyui.update.SelfUpdate), for one installed outside a store: writes the permissions to install apps and to update them with no question, and the receiver Android answers, into the manifest; it needs everyuiBackground. False, the default, writes none of it: a store's build of the same app has it false")
    // the location's permissions (LocationUse): none written unless everyuiLocation says
    type LocationUse = everyui.sbt.LocationUse
    def LocationUse: everyui.sbt.LocationUse.type = everyui.sbt.LocationUse
    val everyuiLocation = settingKey[Option[LocationUse]]("The app's use of the location: Some(LocationUse(background, purpose, sensors)) writes the Android manifest's location permissions (ACCESS_BACKGROUND_LOCATION with background, which needs everyuiBackground; the visits' foreground service with sensors) and the iOS Info.plist's reasons; declaring a permission asks the person nothing. None, the default, writes none")
    @transient val everyuiBackgroundRules = taskKey[Seq[File]]("The shrinker's rules for what runs with the app closed: the BackgroundApp object, EveryUI's receiver and job service, or none without everyuiBackground (everyuiAndroidRules has them too)")
    // Health Connect (HealthUse): nothing written unless everyuiHealth names what the app reads
    type HealthUse = everyui.sbt.HealthUse
    def HealthUse: everyui.sbt.HealthUse.type = everyui.sbt.HealthUse
    val everyuiHealth = settingKey[Option[HealthUse]]("The health data the app reads on Android through everyui-health-android: Some(HealthUse(types, medical, background, history)), the types named as everyui.health.HealthType's and MedicalType's cases, writes their Health Connect read permissions, the privacy policy's activity and alias, and Health Connect's package among the queries into the manifest, and the shrinker's rules; it needs everyuiHealthPrivacyPolicy, and background reading everyuiBackground. None, the default, writes none")
    val everyuiHealthPrivacyPolicy = settingKey[String]("The address of the app's privacy policy, which Health Connect links to from its permissions screen (opened in the browser): needed with everyuiHealth")
    @transient val everyuiHealthRules = taskKey[Seq[File]]("The shrinker's rules for Health Connect: the store EveryUI loads by name and what the manifest names, or none without everyuiHealth (everyuiAndroidRules has them too)")

    // the APK's baseline profile (BaselineProfile): EveryUI's rules and the archives' come by themselves, the app's own
    // are its baseline-prof.txt, which everyuiCollectProfile writes from a run on an emulator
    val everyuiProfileRules = settingKey[Seq[File]]("The app's own baseline profile rules, for AndroidApk.build's profileRules: baseline-prof.txt under the project (a file that is not there is passed over), the first of them the one everyuiCollectProfile writes")
    @transient val everyuiProfileApk = taskKey[File]("The APK everyuiCollectProfile runs: the app's own build of it (everyuiProfileApk := androidApk.value), whose R8 mapping AndroidApk.build keeps beside it")
    val everyuiProfileLaunches = settingKey[Seq[Seq[String]]]("The cold starts everyuiCollectProfile runs, each the extras of its launch (Seq(\"--es\", \"demo\", \"chat\")): one plain launch unless others are named")
    val everyuiProfileSeconds = settingKey[Int]("How long everyuiCollectProfile leaves each launch running, in seconds (20)")
    val everyuiProfileKeep = settingKey[Seq[String]]("The classes everyuiCollectProfile keeps rules for, by the start of their names (\"everyui/\"), one starting with - left out (\"-everyui/app/\"): every class where none is named")
    val everyuiProfileDevice = settingKey[Option[String]]("The device or emulator everyuiCollectProfile runs on (its adb serial; ANDROID_SERIAL's, or the only one, by default): Android 14 or later")
    val everyuiAndroidSdk = settingKey[File]("The Android SDK whose adb and aapt2 everyuiCollectProfile runs (ANDROID_HOME's)")
    @transient val everyuiCollectProfile = taskKey[File]("Run the APK (everyuiProfileApk) on an emulator, cold, once for each of everyuiProfileLaunches, and write the methods and classes it ran, named as in the source, as the first of everyuiProfileRules")

    // the app's own native libraries (NativeLibs): on the desktop in a bundle's lib/, on Android at lib/<abi>/ of the APK
    type NativeLib = everyui.sbt.NativeLib
    def NativeLib: everyui.sbt.NativeLib.type = everyui.sbt.NativeLib
    type NativePlatform = everyui.sbt.NativePlatform
    def NativePlatform: everyui.sbt.NativePlatform.type = everyui.sbt.NativePlatform
    type AbiLib = everyui.sbt.AbiLib
    def AbiLib: everyui.sbt.AbiLib.type = everyui.sbt.AbiLib
    val everyuiNativeLibraries = settingKey[Seq[NativeLib]]("The app's own native libraries on the desktop, each its name and its file for each platform (NativeLib(\"voidcraft_mls\", Map(NativePlatform.LinuxX64 -> file(...)))): a Qt bundle carries the file for the platform it is made on in its lib/, the JVM's launcher with lib/ on java.library.path, and the JVM's `run` has them on it too, for NativeLibrary.load; none by default")
    val everyuiAndroidJniLibs = settingKey[Seq[AbiLib]]("The app's own native libraries on Android, one for each ABI (AbiLib(\"arm64-v8a\", file(.../libvoidcraft_mls.so))), for AndroidApk.build's jniLibs: the APK and the bundle carry each at lib/<abi>/, stored and on a 16 KB page, the manifest says extractNativeLibs=\"false\", and the shrinker keeps every native method's class and name; none by default")
    val everyuiAndroidKeep = settingKey[Seq[String]]("Classes the shrinker keeps whole (\"e2ee.JniMls\"), in everyuiAndroidRules: what an app's native library calls back into by name, which R8 cannot see; none by default")
  }
  import autoImport.*

  /** The release in the plugin's jar; none where a build compiles the plugin from source, as EveryUI's own does. */
  private lazy val published: Option[String] = Option(getClass.getResourceAsStream("/everyui/sbt/everyui.properties")).map { in =>
    val properties = new java.util.Properties()
    try properties.load(in) finally in.close()
    properties.getProperty("version")
  }

  /** The first jar on `classpath` of one of the `artifacts` (named without their Scala suffix), or an error saying what
    * to depend on. */
  private def jar(classpath: Seq[File], artifacts: String*): File =
    classpath.find(f => artifacts.exists(a => f.getName.startsWith(a + "_"))).getOrElse(sys.error(
      s"sbt-everyui: ${artifacts.mkString(" or ")} is not on the classpath: add \"com.outr\" %% \"${artifacts.head}\" to libraryDependencies"))

  /** The entries of `jar` under `path`, unpacked afresh into `out`: the directory they are in. */
  private def unpack(jar: File, path: String, out: File): File = {
    IO.delete(out)
    IO.unzip(jar, out, (entry: String) => entry.startsWith(path + "/"))
    out / path
  }

  private val classpath = Def.task {
    val conv = fileConverter.value
    (Compile / dependencyClasspath).value.map(e => conv.toPath(e.data).toFile)
  }

  /** `module` and what it depends on, fetched with the build's resolvers into `dir`. */
  private def fetch(resolution: DependencyResolution, module: ModuleID, dir: File, log: Logger): Seq[File] =
    resolution.retrieve(resolution.wrapDependencyInModule(module), dir, log) match {
      case Right(files) => files.filter(_.getName.endsWith(".jar")).distinct
      case Left(problem) => sys.error(s"sbt-everyui: could not fetch $module: ${problem.resolveException.getMessage}")
    }

  /** The kinds declared for `app`, or the build failed with what is wrong with them. */
  private def widgetKinds(app: String, kinds: Seq[AndroidWidget]): Seq[AndroidWidget] = {
    val wrong = AndroidWidgets.problems(app, kinds)
    if (wrong.nonEmpty) sys.error("sbt-everyui: " + wrong.mkString("\n  ", "\n  ", ""))
    kinds
  }

  /** The tiles declared, or the build failed with what is wrong with them. */
  private def tilesOf(tiles: Seq[AndroidTile]): Seq[AndroidTile] = {
    val wrong = AndroidTiles.problems(tiles)
    if (wrong.nonEmpty) sys.error("sbt-everyui: " + wrong.mkString("\n  ", "\n  ", ""))
    tiles
  }

  override def projectSettings: Seq[Setting[?]] = Seq(
    // a snapshot republished to the local repository with other dependencies of its own is resolved again (LocalSnapshots)
    transitiveUpdate := Def.uncached {
      val reports = transitiveUpdate.value
      val repository = LocalSnapshots.repository(ivyPaths.value.ivyHome)
      val cross = CrossVersion(scalaVersion.value, scalaBinaryVersion.value)
      val stamp = LocalSnapshots.stamp(LocalSnapshots.descriptors(repository, libraryDependencies.value.map(cross)))
      LocalSnapshots.recorded(target.value / "everyui-local-snapshots", stamp)
      reports ++ stamp.map(LocalSnapshots.report(repository, _))
    },
    everyuiVersion := published.getOrElse((ThisBuild / version).value),
    everyuiAppFonts := Nil,
    everyuiFonts := Def.uncached {
      val fonts = unpack(jar(classpath.value, "everyui-desktop", "everyui-qt", "everyui-android", "everyui-roku", "everyui-tvos", "everyui-web"),
        "everyui/fonts", target.value / "everyui-fonts")
      ModuleFiles.appFonts(everyuiAppFonts.value, fonts)
      fonts
    },
    everyuiCompiler := Def.uncached {
      fetch(dependencyResolution.value, "com.outr" % "everyui-compiler_3" % everyuiVersion.value,
        target.value / "everyui-compiler", streams.value.log)
    },
    everyuiEmitLibraries := Def.uncached {
      val cp = classpath.value
      val spiceCore = jar(cp, "spice-core")
      Seq(jar(cp, "everyui-roku", "everyui-tvos"), jar(cp, "reactify"),
        RokuChannel.spiceTasty(spiceCore, target.value / "everyui-spice-tasty")) ++
        // and an iPhone's editor and terminal, where the app has them
        cp.filter(f => Seq("everyui-monaco-tvos_", "everyui-terminal-tvos_").exists(a => f.getName.startsWith(a)))
    },
    everyuiRokuRuntime := Def.uncached {
      unpack(jar(classpath.value, "everyui-roku"), "everyui/roku/runtime", target.value / "everyui-roku-runtime")
    },
    everyuiSwiftRuntime := Def.uncached {
      val dir = unpack(jar(classpath.value, "everyui-tvos"), "everyui/swift", target.value / "everyui-swift")
      (dir * "*.swift").get()
    },
    everyuiNoticeExtension := Def.uncached {
      val dir = unpack(jar(classpath.value, "everyui-tvos"), "everyui/swift-extension", target.value / "everyui-swift-extension")
      (dir * ("*.swift" | "*.plist")).get()
    },
    everyuiAppleInfoPlist := Def.uncached {
      val plist = unpack(jar(classpath.value, "everyui-tvos"), "everyui/swift", target.value / "everyui-plist") / "Info.plist"
      // with the location's reasons where the app says why it asks
      everyuiLocation.value.foreach(use => IO.write(plist, LocationUse.infoPlist(IO.read(plist), use)))
      plist
    },
    everyuiCommit := Def.uncached {
      val commits = classpath.value.filter(f => f.getName.startsWith("everyui-") && f.getName.endsWith(".jar")).flatMap { f =>
        scala.util.Try {
          val jar = new java.util.jar.JarFile(f)
          try Option(jar.getManifest).flatMap(m => Option(m.getMainAttributes.getValue("EveryUI-Commit")))
          finally jar.close()
        }.toOption.flatten
      }.distinct
      // jars from more than one commit mean an EveryUI republished part-way through: say so rather than pick one
      if (commits.size > 1) streams.value.log.warn(s"sbt-everyui: the everyui jars come from ${commits.size} commits: ${commits.mkString(", ")}")
      commits.headOption
    },
    everyuiAndroidRules := Def.uncached {
      val unpacked = unpack(jar(classpath.value, "everyui-android"), "everyui/android", target.value / "everyui-android")
      val backend = unpacked / "proguard-rules.pro"
      // and the native libraries' (their classes' JNI names, and what they call back into), where there are any
      val nativeRules = target.value / "everyui-native-rules" / "native-rules.pro"
      val jniRules = NativeLibs.rules(everyuiAndroidJniLibs.value.nonEmpty, everyuiAndroidKeep.value).toSeq.map { r =>
        IO.write(nativeRules, r)
        nativeRules
      }
      // with the widgets' and the background's, where there are any: one file, as before
      val more = everyuiWidgetRules.value ++ everyuiTileRules.value ++ everyuiBackgroundRules.value ++ everyuiHealthRules.value ++ jniRules
      if (more.isEmpty) backend
      else {
        val all = target.value / "everyui-app-rules" / "proguard-rules.pro"
        IO.write(all, (backend +: more).map(IO.read(_)).mkString("\n"))
        all
      }
    },
    everyuiNativeLibraries := Nil,
    everyuiAndroidJniLibs := Nil,
    everyuiAndroidKeep := Nil,
    everyuiWidgets := None,
    everyuiWidgetKinds := Nil,
    everyuiTiles := Nil,
    everyuiAndroidManifestSource := baseDirectory.value / "AndroidManifest.xml",
    everyuiAndroidRes := baseDirectory.value / "res",
    everyuiNoticeEffects := Nil,
    everyuiToolJavaOptions := ToolJava.options,
    everyuiWidgetLayouts := Def.uncached {
      unpack(jar(classpath.value, "everyui-android"), "everyui/android/res", target.value / "everyui-widget-res")
    },
    everyuiAndroidManifest := Def.uncached {
      val source = everyuiAndroidManifestSource.value
      val conv = fileConverter.value
      val program = (Compile / fullClasspath).value.map(e => conv.toPath(e.data).toFile)
      val log = streams.value.log
      val widgets = everyuiWidgets.value
      val background = everyuiBackground.value
      val location = everyuiLocation.value
      if (location.exists(_.background) && background.isEmpty)
        sys.error("sbt-everyui: everyuiLocation's background location needs everyuiBackground: the BackgroundApp " +
          "its positions and visits are heard in")
      // an app that updates itself: its work runs, and it is told, where what runs with the app closed does
      val selfUpdate = everyuiSelfUpdate.value
      if (selfUpdate && background.isEmpty)
        sys.error("sbt-everyui: everyuiSelfUpdate needs everyuiBackground: the BackgroundApp that is told of the update")
      // Health Connect's entries, only where the app names what it reads, with the module and the library there
      val health = everyuiHealth.value
      health.foreach { use =>
        val wrong = HealthUse.problems(use, everyuiHealthPrivacyPolicy.value, background.nonEmpty)
        if (wrong.nonEmpty) sys.error("sbt-everyui: " + wrong.mkString("\n  ", "\n  ", ""))
        if (!program.exists(_.getName.startsWith("everyui-health-android")))
          sys.error("sbt-everyui: everyuiHealth needs everyui-health-android: add libraryDependencies += " +
            "\"com.outr\" %% \"everyui-health-android\" % everyuiVersion.value")
        if (!program.exists(_.getName.startsWith("connect-client-")))
          sys.error("sbt-everyui: everyuiHealth needs Health Connect's client library: add libraryDependencies ++= " +
            "EveryUILibraries.health")
      }
      // an app with push (PushService declared) gets the provider and receiver of its notifications' pictures
      val pushes = source.exists && AndroidNotices.wanted(IO.read(source))
      val tiles = tilesOf(everyuiTiles.value)
      if (widgets.isEmpty && background.isEmpty && location.isEmpty && !pushes && health.isEmpty && tiles.isEmpty) source
      else {
        def written(step: Either[String, String]): String = step match {
          case Right(text) => text
          case Left(why) => sys.error(s"sbt-everyui: $why ($source)")
        }
        // the widgets' entries, then the background's after them
        val withWidgets = widgets.fold(IO.read(source)) { app =>
          val kinds = widgetKinds(app, everyuiWidgetKinds.value)
          // the build's kinds and the app's own, compared where the app's can be read
          AndroidWidgets.declaredIn(program, app) match {
            case Right(found) =>
              val wrong = AndroidWidgets.mismatches(kinds, found)
              if (wrong.nonEmpty) sys.error("sbt-everyui: " + wrong.mkString("\n  ", "\n  ", ""))
            case Left(why) => log.warn(s"sbt-everyui: $app's widget kinds could not be read to check ($why)")
          }
          written(AndroidWidgets.manifest(IO.read(source), app, kinds))
        }
        val text = background.fold(withWidgets) { app =>
          AndroidBackground.problem(app).foreach(p => sys.error("sbt-everyui: " + p))
          // WorkManager runs the app's scheduled work, and its components are in the manifest from here
          if (!program.exists(_.getName.startsWith("work-runtime-")))
            sys.error("sbt-everyui: everyuiBackground needs WorkManager: add libraryDependencies ++= " +
              "EveryUILibraries.work (EveryUILibraries.android has it)")
          AndroidBackground.check(program, app) match {
            case (Some(wrong), _) => sys.error("sbt-everyui: " + wrong)
            case (None, Some(why)) =>
              log.warn(s"sbt-everyui: $app could not be read to check it is a BackgroundApp ($why)")
            case _ => ()
          }
          written(AndroidBackground.manifest(withWidgets, app))
        }
        // and the location's permissions before the application
        val withLocation = location.fold(text)(use => written(LocationUse.manifest(text, use)))
        // and Health Connect's permissions and queries before it, and its entries at the end of the application
        val withHealth = written(HealthUse.manifest(withLocation, health, everyuiHealthPrivacyPolicy.value))
        // and the entries for the pictures inside push notifications, at the end of the application
        val withNotices = written(AndroidNotices.manifest(withHealth))
        // and what an app that updates itself needs, only where the build turns it on
        val withUpdate = written(AndroidSelfUpdate.manifest(withNotices, selfUpdate))
        // and the quick settings tiles' services
        val withTiles = written(AndroidTiles.manifest(withUpdate, tiles))
        val out = target.value / "everyui-manifest" / "AndroidManifest.xml"
        IO.write(out, withTiles)
        out
      }
    },
    everyuiAndroidResources := Def.uncached {
      val res = everyuiAndroidRes.value
      val layouts = everyuiWidgetLayouts.value
      val out = target.value / "everyui-widgets" / "res"
      val widgets = everyuiWidgets.value
      val named = everyuiWidgetKinds.value
      val effects = everyuiNoticeEffects.value
      // the layouts where the app has widgets, or a BackgroundApp, which may show a notice of its own look
      // (Notice.view) drawn from the same ones
      (widgets, everyuiBackground.value) match {
        case (None, None) =>
          if (effects.nonEmpty) sys.error("sbt-everyui: everyuiNoticeEffects needs everyuiBackground (or widgets): a " +
            "notice's own look, which they play over, is drawn where the app has either")
          res
        case _ =>
          val kinds = widgets.toSeq.flatMap(app => widgetKinds(app, named))
          IO.delete(out)
          if (res.exists) IO.copyDirectory(res, out)
          (layouts ** "*").get().filter(_.isFile).foreach { f =>
            val to = out / IO.relativize(layouts, f).getOrElse(f.getName)
            if (to.exists)
              sys.error(s"sbt-everyui: the app's resources have ${to.getName}, which EveryUI's widgets and notices draw with")
            IO.copyFile(f, to)
          }
          kinds.foreach(k =>
            IO.write(out / "xml" / (AndroidWidgets.providerName(k.key) + ".xml"), AndroidWidgets.provider(k)))
          AndroidWidgets.strings(kinds).foreach(s => IO.write(out / "values" / "everyui_widgets.xml", s))
          // and each effect's, which names the app's own picture (so nothing that drops unused resources drops it)
          val drawables = (name: String) => (out ** (name + ".xml")).get().filter(_.getParentFile.getName.startsWith("drawable"))
            .sortBy(_.getParentFile.getName).headOption.map(f => IO.read(f))
          val wrong = AndroidEffects.problems(effects, drawables)
          if (wrong.nonEmpty) sys.error("sbt-everyui: " + wrong.mkString("\n  ", "\n  ", ""))
          for (e <- effects; (width, height) <- AndroidEffects.size(e.name, drawables).toSeq;
               (path, text) <- AndroidEffects.files(e, width, height)) IO.write(out / path, text)
          out
      }
    },
    everyuiWidgetRules := Def.uncached {
      everyuiWidgets.value match {
        case None => Nil
        case Some(app) =>
          val out = target.value / "everyui-widgets" / "widget-rules.pro"
          IO.write(out, AndroidWidgets.rules(app, widgetKinds(app, everyuiWidgetKinds.value)))
          Seq(out)
      }
    },
    everyuiTileRules := Def.uncached {
      val tiles = tilesOf(everyuiTiles.value)
      if (tiles.isEmpty) Nil
      else {
        val out = target.value / "everyui-tiles" / "tile-rules.pro"
        IO.write(out, AndroidTiles.rules(tiles))
        Seq(out)
      }
    },
    everyuiBackground := None,
    everyuiSelfUpdate := false,
    everyuiLocation := None,
    everyuiHealth := None,
    everyuiHealthPrivacyPolicy := "",
    everyuiHealthRules := Def.uncached {
      everyuiHealth.value match {
        case None => Nil
        case Some(_) =>
          val out = target.value / "everyui-health" / "health-rules.pro"
          IO.write(out, HealthUse.rules)
          Seq(out)
      }
    },
    everyuiAndroidLibraries := Def.uncached(Aars.archives(streams.value.log.info(_), update.value, Aars.room)),
    // every archive's classes on the classpath, so the app compiles against them and its program holds them: an app
    // opens none itself (uncached: the task is transient, so a cached list would never hear of an archive added since)
    Compile / unmanagedJars ++= Def.uncached(everyuiAndroidLibraries.value.flatMap(_.classes)
      .map(j => Attributed.blank[xsbti.HashedVirtualFileRef](fileConverter.value.toVirtualFile(j.toPath)))),
    everyuiBackgroundRules := Def.uncached {
      everyuiBackground.value match {
        case None => Nil
        case Some(app) =>
          AndroidBackground.problem(app).foreach(p => sys.error("sbt-everyui: " + p))
          val out = target.value / "everyui-background" / "background-rules.pro"
          IO.write(out, AndroidBackground.rules(app) + AndroidSelfUpdate.rules(everyuiSelfUpdate.value))
          Seq(out)
      }
    },
    // each kind's receiver, EveryUI's under a name of its own, compiled with the app
    Compile / sourceGenerators += Def.task {
      val dir = (Compile / sourceManaged).value / "everyui-widgets"
      everyuiWidgets.value match {
        case None => Nil
        case Some(app) => widgetKinds(app, everyuiWidgetKinds.value).map { k =>
          val out = dir / (AndroidWidgets.receiverName(k.key) + ".scala")
          IO.write(out, AndroidWidgets.receiverSource(k))
          out
        }
      }
    }.taskValue,
    // and each tile's service
    Compile / sourceGenerators += Def.task {
      val dir = (Compile / sourceManaged).value / "everyui-tiles"
      tilesOf(everyuiTiles.value).map { t =>
        val out = dir / (AndroidTiles.serviceName(t.key) + ".scala")
        IO.write(out, AndroidTiles.serviceSource(t))
        out
      }
    }.taskValue,
    // each embed's files under its own directory, as its EmbedSite asks for them (EmbedClient reads the APK's assets)
    everyuiEmbedAssets := Def.uncached {
      val out = target.value / "everyui-embeds"
      IO.delete(out)
      classpath.value.filter(f => Seq("everyui-monaco", "everyui-terminal").exists(a => f.getName.startsWith(a + "-")))
        .foreach(jar => IO.unzip(jar, out, (entry: String) =>
          (entry.startsWith("everyui-monaco/") || entry.startsWith("everyui-terminal/")) && !entry.endsWith("/")))
      IO.createDirectory(out)
      out
    },
    everyuiProfileRules := Seq(baseDirectory.value / "baseline-prof.txt"),
    everyuiProfileApk := Def.uncached(sys.error("sbt-everyui: everyuiCollectProfile runs the app's own APK: set " +
      "everyuiProfileApk := androidApk.value (the task that calls AndroidApk.build)")),
    everyuiProfileLaunches := Seq(Nil),
    everyuiProfileSeconds := 20,
    everyuiProfileKeep := Nil,
    everyuiProfileDevice := sys.env.get("ANDROID_SERIAL").filter(_.nonEmpty),
    everyuiAndroidSdk := file(sys.env.get("ANDROID_HOME").orElse(sys.env.get("ANDROID_SDK_ROOT"))
      .getOrElse(sys.props("user.home") + "/Android/Sdk")),
    everyuiCollectProfile := Def.uncached {
      val sdk = everyuiAndroidSdk.value
      val buildTools = Option((sdk / "build-tools").listFiles()).toSeq.flatten.filter(d => (d / "aapt2").isFile)
        .sortWith((a, b) => AndroidArchive.newer(a.getName, b.getName)).headOption
        .getOrElse(sys.error(s"sbt-everyui: no build-tools with aapt2 in $sdk (everyuiAndroidSdk)"))
      val keep = everyuiProfileKeep.value
      val (out, in) = keep.partition(_.startsWith("-"))
      val rules = ProfileCollector.collect(streams.value.log.info(_), sdk / "platform-tools" / "adb", buildTools,
        everyuiProfileDevice.value, everyuiProfileApk.value, everyuiProfileLaunches.value, everyuiProfileSeconds.value,
        c => (in.isEmpty || in.exists(c.startsWith)) && !out.exists(p => c.startsWith(p.drop(1))))
      val to = everyuiProfileRules.value.headOption.getOrElse(sys.error("sbt-everyui: everyuiProfileRules names no file"))
      ProfileCollector.write(rules, to, "Baseline profile rules collected by sbt-everyui's everyuiCollectProfile")
    }
  )
}

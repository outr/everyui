package everyui.sbt

import sbt.*

/** An Android app as a signed APK, from a Scala program's classpath: R8 over the program (shrinking from the
  * classes the rules keep, then dexing), aapt2 over the resources and manifest, the dex added, aligned and signed with
  * the given key (`Signing.debug` for iteration, a release key to ship). No Gradle and no Android plugin: the SDK's
  * own tools.
  *
  * With `bundletool`, an app bundle (`.aab`) instead: the same dex, resources and manifest, linked in the protocol
  * buffer form a bundle wants and signed as a jar, for a store that builds the per-device APKs itself (Play).
  *
  * EveryUI's `android/packageApk` calls it, and so does an app's build, from the sbt-everyui plugin. */
object AndroidApk {
  /** A keystore to sign with, and the words to open it. `debug` is the SDK's own throwaway key — fine to test with,
    * but a store update must be signed with the same release key every time, so a shipping build passes its own. */
  final case class Signing(keystore: File, storePass: String, keyPass: String, alias: String)
  def debug: Signing = Signing(file(sys.props("user.home")) / ".android" / "debug.keystore", "android", "android", "androiddebugkey")

  /** Core library desugaring: Java library classes newer than the device (`java.time`, streams, `Optional` — Android 7
    * and 8 additions) rewritten onto Google's back-port, which is dexed into the APK beside the program. `config` is
    * the `desugar.json` from `desugar_jdk_libs_configuration`, `library` the `desugar_jdk_libs` jar of that version,
    * and `configuration` that `desugar_jdk_libs_configuration` jar itself, whose classes are dexed with the back-port:
    * since 2.0 the conversions between the platform's types and the back-port's (`StreamApiFlips`, `TimeConversions`,
    * `OptionalConversions`) are there, not in the library. Without them the back-port names them and no dex has them,
    * and the first framework call to hand one across failed (`NoClassDefFoundError: j$/util/stream/StreamApiFlips`, a
    * media session's route discovery, playing anything at all). */
  final case class Desugar(config: File, library: File, configuration: Option[File] = None)

  /** A copy of R8's mapping kept for good, gzipped, under `mappings/<map id>-v<versionCode>.txt.gz`: a crash from the
    * field names its build only by the map id in its frames (`r8-map-id-...`), and the build's own mapping.txt is
    * overwritten by the next, which left every report from an older build unreadable. Retrace with the file whose
    * name starts with the id the report carries. */
  def keepMapping(mapping: File, into: File, versionCode: Int, log: String => Unit): Unit = if (mapping.exists) {
    // the id is in the header: read no further than it
    val source = scala.io.Source.fromFile(mapping, "UTF-8")
    val id = try source.getLines().take(20).find(_.startsWith("# pg_map_id:")).map(_.stripPrefix("# pg_map_id:").trim)
      .getOrElse("unknown") finally source.close()
    IO.createDirectory(into)
    val kept = into / s"$id-v$versionCode.txt.gz"
    IO.gzip(mapping, kept)
    log(s"AndroidApk: mapping kept as ${kept.getName} (${kept.length / 1048576} MB)")
  }

  /** `libraries` are the app's Android archives (`everyuiAndroidLibraries`, every one among its dependencies): each
    * one's classes are dexed with the program unless it holds them already, its rules applied with `rules`, and its
    * resources, where its classes read them, linked with its R class written. An app opens no archive of its own.
    *
    * The APK carries a baseline profile (BaselineProfile) unless `baselineProfile` is false: the rules of the jars
    * on `program` (everyui-android's), of the archives (`libraries`) and the app's own (`profileRules`, the plugin's
    * `everyuiProfileRules`), renamed by R8 as it renames the program and compiled against the dex (Profgen).
    *
    * `jniLibs` are the app's own native libraries (`everyuiAndroidJniLibs`), each at lib/<abi>/ of the APK or the
    * bundle's module: in an APK stored, not compressed, their data on a 16 KB page (NativeLibs.store, then zipalign -P 16,
    * which needs build-tools 35 or later, and apksigner keeping that alignment), checked once the APK is signed; in a
    * bundle with bundletool told to make its APKs the same way (NativeLibs.bundleConfig). The manifest gets
    * android:extractNativeLibs="false" unless it says otherwise, so the libraries are mapped from the APK as it is. */
  def build(log: String => Unit, sdk: File, platform: String, buildTools: String, minSdk: String, targetSdk: String,
            program: Seq[File], manifest: File, resources: File, assets: File, rules: Seq[File], work: File, apk: File,
            versionName: String, versionCode: Int, signing: Signing, desugar: Option[Desugar] = None,
            bundletool: Option[Seq[File]] = None, libraries: Seq[AndroidArchive] = Nil, profileRules: Seq[File] = Nil,
            baselineProfile: Boolean = true, javaOptions: Seq[String] = ToolJava.options, jniLibs: Seq[AbiLib] = Nil): File = {
    val tools = sdk / "build-tools" / buildTools
    val androidJar = sdk / "platforms" / platform / "android.jar"
    IO.delete(work)
    IO.createDirectory(work)
    def exec(cmd: Seq[String], env: (String, String)*): Unit = {
      val rc = sys.process.Process(cmd, None, env*).!
      if (rc != 0) sys.error(s"AndroidApk: ${cmd.head} exited $rc")
    }

    // the app's native libraries checked before anything is built: each for its ABI's processor and 16 KB pages
    val jniProblems = NativeLibs.androidProblems(jniLibs)
    if (jniProblems.nonEmpty) sys.error("AndroidApk: " + jniProblems.mkString("\n  "))
    if (jniLibs.nonEmpty && bundletool.isEmpty && !buildTools.takeWhile(_.isDigit).toIntOption.exists(_ >= 35))
      sys.error(s"AndroidApk: native libraries are page-aligned to 16 KB by zipalign -P 16, which build-tools 35 and " +
        s"later have, not $buildTools")
    // and mapped from the APK, not copied out at install
    val linkedManifest = if (jniLibs.isEmpty) manifest else {
      val out = work / "manifest" / "AndroidManifest.xml"
      NativeLibs.manifest(IO.read(manifest)) match {
        case Left(why) => sys.error(s"AndroidApk: $why ($manifest)")
        case Right(text) => IO.write(out, text)
      }
      out
    }

    // the resources first: linked with those of the archives whose classes read them (`libraries`), whose R classes
    // are written here and compiled, to be shrunk and dexed with the program (an archive's R is the app's to write,
    // since the ids are the app's); one an R package, the first, where two archives name the same
    val linking = libraries.flatMap(_.resources).groupBy(_.packageName).values.map(_.head).toSeq.sortBy(_.name)
    val compiled = work / "res.zip"
    exec(Seq((tools / "aapt2").toString, "compile", "--dir", resources.toString, "-o", compiled.toString))
    val libraryZips = linking.zipWithIndex.map { case (l, i) =>
      val zip = work / "libraries" / s"$i-${l.name}.zip"
      IO.createDirectory(zip.getParentFile)
      exec(Seq((tools / "aapt2").toString, "compile", "--dir", l.res.toString, "-o", zip.toString))
      zip
    }
    val rSources = work / "r-java"
    val linked = work / "linked.apk"
    // the libraries the base, the app's own over them (it may give one of theirs its own value)
    val resourceInputs =
      if (linking.isEmpty) Seq(compiled.toString)
      else libraryZips.map(_.toString) ++ Seq("-R", compiled.toString, "--auto-add-overlay",
        "--java", rSources.toString, "--extra-packages", linking.map(_.packageName).mkString(":"))
    exec(Seq((tools / "aapt2").toString, "link", "-o", linked.toString, "--manifest", linkedManifest.toString,
      "-I", androidJar.toString, "-A", assets.toString) ++ resourceInputs ++
      Seq("--min-sdk-version", minSdk, "--target-sdk-version", targetSdk,
        "--version-code", versionCode.toString, "--version-name", versionName) ++
      (if (bundletool.nonEmpty) Seq("--proto-format") else Nil))
    val rJar = if (linking.isEmpty) None else Some(compileR(rSources, work / "r-classes", work / "r.jar", log))
    // the program (not android.jar, nor an archive itself, which is not dexable) with each archive's classes it
    // does not hold already, each jar once (AndroidArchive.dexed); d8 and R8 read jars, so class directories are
    // zipped first
    val dexable = program.filterNot(f => f == androidJar || f.getName.endsWith(".aar"))
    val inputs = (AndroidArchive.dexed(dexable, libraries) ++ rJar.toSeq).zipWithIndex.map { case (f, i) =>
      if (f.isDirectory) {
        val jar = work / "classes" / s"$i.jar"
        IO.zip(Path.allSubpaths(f).filterNot(_._1.isDirectory), jar, None)
        jar
      } else f
    }
    val dex = work / "dex"
    IO.createDirectory(dex)
    // what the rules matched, and what R8 removed — the record when a shrunk build misbehaves
    val diagnostics = work / "diagnostics.pro"
    IO.write(diagnostics, s"-printseeds ${work / "seeds.txt"}\n-printusage ${work / "usage.txt"}\n")
    // R8, not D8: the rules keep what reflection reaches, and the shrinking is what keeps the dex under the
    // method limit without a second file.
    //
    // A note for whoever meets an APK that runs on one television and not another: R8 is not usually the
    // culprit. On 2026-09-20 a build that ran perfectly on a Google TV Streamer (API 34) died on an NVIDIA
    // SHIELD (API 30) before its first frame, and R8 was blamed for an afternoon. The real cause was the
    // Scala 3 standard library, whose lazy vals are held in a java.lang.invoke.VarHandle: that method is
    // signature-polymorphic, Android has no such thing before API 33, and the verifier throws out every class
    // holding one. AndroidRuntime rewrites those lazy vals before dexing.
    log(s"AndroidApk: R8 over ${inputs.size} inputs")
    // with desugaring, R8 rewrites the program's newer library calls onto the back-port's names, and L8 below dexes
    // the back-port itself. (The command line has no way to hand L8 the list of back-port classes the program
    // reaches, so the back-port goes in whole rather than shrunk to them.)
    val desugarArgs = desugar.toList.flatMap(d => Seq("--desugared-lib", d.config.toString))
    // the profile's rules, named as in the source, which R8 renames with the program (and follows into what it
    // inlines and makes, as the Gradle plugin has it do)
    val sourceRules = work / "baseline-prof.txt"
    val renamedRules = work / "baseline-prof-r8.txt"
    val profiled = baselineProfile && {
      val found = BaselineProfile.onClasspath(dexable, work / "profiles") ++ libraries.flatMap(_.profile) ++ profileRules
      val count = BaselineProfile.merge(found, sourceRules)
      log(s"AndroidApk: baseline profile of $count rules from ${found.count(_.isFile)} files")
      // R8 renames exact rules only (the Gradle plugin widens a pattern over the classes first)
      val patterns = IO.readLines(sourceRules).count(_.contains('*'))
      if (patterns > 0) log(s"AndroidApk: $patterns baseline profile rules with wildcards (*) passed over")
      count > 0
    }
    exec(ToolJava.command(Seq("-cp", (tools / "lib" / "d8.jar").toString, "com.android.tools.r8.R8",
      "--release", "--min-api", minSdk, "--lib", androidJar.toString, "--thread-count", ToolJava.r8Threads.toString) ++
      desugarArgs ++ AndroidArchive.rules(rules, libraries).flatMap(r => Seq("--pg-conf", r.toString)) ++
      (if (profiled) Seq("--art-profile", sourceRules.toString, renamedRules.toString) else Nil) ++
      Seq("--pg-map-output", (work / "mapping.txt").toString, "--pg-conf", diagnostics.toString, "--output", dex.toString) ++
      inputs.map(_.toString), javaOptions))
    keepMapping(work / "mapping.txt", apk.getParentFile / "mappings", versionCode, log)
    desugar.foreach { d =>
      val lib = work / "dexlib"
      IO.createDirectory(lib)
      if (d.configuration.isEmpty)
        log("AndroidApk: warning: no desugar_jdk_libs_configuration jar (Desugar.configuration): its conversions " +
          "(StreamApiFlips, TimeConversions, OptionalConversions) are not dexed, and a framework call handing one of " +
          "those types across fails with NoClassDefFoundError")
      exec(ToolJava.command(Seq("-cp", (tools / "lib" / "d8.jar").toString, "com.android.tools.r8.L8", "--release",
        "--min-api", minSdk, "--lib", androidJar.toString, "--desugared-lib", d.config.toString,
        "--output", lib.toString, d.library.toString) ++ d.configuration.map(_.toString).toList, javaOptions))
      // after the program's own dex files, numbered on from them
      val next = (dex * "*.dex").get().size + 1
      (lib * "*.dex").get().sortBy(_.getName).zipWithIndex.foreach { case (f, i) =>
        IO.move(f, dex / s"classes${next + i}.dex")
      }
      log("AndroidApk: desugared Java library dexed for min-api " + minSdk)
    }
    (dex * "*.dex").get().foreach(d => log(s"AndroidApk: ${d.getName} ${d.length / 1024} KB"))
    // the profile compiled against the dex: as profileinstaller reads it (Android 7 to 13), and as ART reads it at
    // install (14 and later)
    val prof = work / "dexopt" / "baseline.prof"
    val profm = work / "dexopt" / "baseline.profm"
    val art = work / "art-profile" / "baseline.prof"
    if (profiled) {
      val problems = Profgen.compile(Profgen.classpath(log), renamedRules,
        BaselineProfile.dexOrder((dex * "*.dex").get()), prof, profm, art)
      problems.take(5).foreach(p => log("AndroidApk: warning: baseline profile: " + p))
      log(s"AndroidApk: baseline profile ${prof.length / 1024} KB (${IO.readLines(renamedRules).size} rules as renamed)")
    }

    if (!signing.keystore.exists) sys.error(s"AndroidApk: no keystore at ${signing.keystore}")
    IO.createDirectory(apk.getParentFile)
    bundletool match {
      case Some(tool) =>
        // a bundle's one module: the manifest under manifest/, the dex under dex/, the resources and assets where
        // they are, and anything else the linked APK carries under root/
        val module = work / "base.zip"
        val in = new java.util.zip.ZipFile(linked)
        val out = new java.util.zip.ZipOutputStream(new java.io.FileOutputStream(module))
        try {
          val entries = in.entries()
          while (entries.hasMoreElements) {
            val e = entries.nextElement()
            val name = e.getName
            val to =
              if (name == "AndroidManifest.xml") "manifest/AndroidManifest.xml"
              else if (name == "resources.pb" || name.startsWith("res/") || name.startsWith("assets/")) name
              else "root/" + name
            if (!e.isDirectory) {
              out.putNextEntry(new java.util.zip.ZipEntry(to))
              out.write(in.getInputStream(e).readAllBytes())
              out.closeEntry()
            }
          }
          (dex * "*.dex").get().sortBy(_.getName).foreach { d =>
            out.putNextEntry(new java.util.zip.ZipEntry("dex/" + d.getName))
            out.write(IO.readBytes(d))
            out.closeEntry()
          }
          // the native libraries at the module's lib/<abi>/, where bundletool takes them from
          jniLibs.sortBy(_.entry).foreach { l =>
            out.putNextEntry(new java.util.zip.ZipEntry(l.entry))
            out.write(IO.readBytes(l.file))
            out.closeEntry()
          }
        } finally {
          in.close()
          out.close()
        }
        IO.delete(apk)
        // with native libraries, the APKs made from the bundle carry them uncompressed on 16 KB pages
        val config = work / "BundleConfig.json"
        if (jniLibs.nonEmpty) IO.write(config, NativeLibs.bundleConfig)
        exec(ToolJava.command(Seq("-cp", tool.mkString(java.io.File.pathSeparator), "com.android.tools.build.bundletool.BundleToolMain") ++
          Seq("build-bundle", "--modules=" + module, "--output=" + apk) ++
          (if (jniLibs.nonEmpty) Seq("--config=" + config) else Nil) ++
          // where Play takes a bundle's profile from, as the Gradle plugin puts it
          (if (profiled) Seq(prof, profm).map(f => s"--metadata-file=com.android.tools.build.profiles/${f.getName}:$f") else Nil), javaOptions))
        // a bundle is signed as a jar is, not as an APK: apksigner will not take one
        exec(Seq("jarsigner", "-keystore", signing.keystore.toString, "-storepass:env", "APK_KS_PASS",
          "-keypass:env", "APK_KEY_PASS", "-sigalg", "SHA256withRSA", "-digestalg", "SHA-256", apk.toString, signing.alias),
          "APK_KS_PASS" -> signing.storePass, "APK_KEY_PASS" -> signing.keyPass)
        log(s"AndroidApk: $apk (bundle, v$versionCode $versionName, signed ${signing.keystore.getName} alias ${signing.alias})")
        apk
      case None =>
        // the linked APK, entry for entry (stored entries keep their sizes and CRCs), with the dex files added
        val withDex = work / "with-dex.apk"
        val in = new java.util.zip.ZipFile(linked)
        // counted, so a native library's header is padded to put its data on a page (NativeLibs.store)
        val counting = new CountingOutput(new java.io.BufferedOutputStream(new java.io.FileOutputStream(withDex)))
        val out = new java.util.zip.ZipOutputStream(counting)
        try {
          val entries = in.entries()
          while (entries.hasMoreElements) {
            val e = entries.nextElement()
            val copy = new java.util.zip.ZipEntry(e.getName)
            copy.setMethod(e.getMethod)
            if (e.getMethod == java.util.zip.ZipEntry.STORED) {
              copy.setSize(e.getSize)
              copy.setCompressedSize(e.getSize)
              copy.setCrc(e.getCrc)
            }
            out.putNextEntry(copy)
            out.write(in.getInputStream(e).readAllBytes())
            out.closeEntry()
          }
          (dex * "*.dex").get().sortBy(_.getName).foreach { d =>
            out.putNextEntry(new java.util.zip.ZipEntry(d.getName))
            out.write(IO.readBytes(d))
            out.closeEntry()
          }
          // the profiles stored, not compressed, where profileinstaller and ART look for them
          if (profiled) BaselineProfile.entries(prof, profm, art).foreach { case (name, f) => BaselineProfile.store(out, name, f) }
          // the native libraries stored at lib/<abi>/, each one's data on a 16 KB page
          jniLibs.sortBy(_.entry).foreach(l => NativeLibs.store(out, counting, l.entry, IO.readBytes(l.file)))
        } finally {
          in.close()
          out.close()
        }

        val aligned = work / "aligned.apk"
        // with native libraries, page-aligned to 16 KB (-P 16, which -p's 4 KB would undo); without, as ever
        exec(Seq((tools / "zipalign").toString, "-f") ++ (if (jniLibs.nonEmpty) Seq("-P", "16") else Seq("-p")) ++
          Seq("4", withDex.toString, aligned.toString))
        // the passwords go through the environment, never the argument list, so they stay out of `ps` and any command echo
        exec(Seq((tools / "apksigner").toString, "sign", "--ks", signing.keystore.toString,
          "--ks-pass", "env:APK_KS_PASS", "--key-pass", "env:APK_KEY_PASS", "--ks-key-alias", signing.alias) ++
          // zipalign's 16 KB pages kept as they are (an older apksigner's own was 4 KB)
          (if (jniLibs.nonEmpty) Seq("--alignment-preserved") else Nil) ++
          Seq("--out", apk.toString, aligned.toString),
          "APK_KS_PASS" -> signing.storePass, "APK_KEY_PASS" -> signing.keyPass)
        if (profiled) BaselineProfile.problem(apk).foreach(p => sys.error("AndroidApk: " + p))
        // and the native libraries where the system maps them from: stored, each on a 16 KB page
        if (jniLibs.nonEmpty) {
          val misplaced = NativeLibs.problems(apk)
          if (misplaced.nonEmpty) sys.error("AndroidApk: " + misplaced.mkString("\n  "))
          log(s"AndroidApk: native libraries ${jniLibs.map(_.entry).sorted.mkString(", ")}, stored on 16 KB pages")
        }
        log(s"AndroidApk: $apk (v$versionCode $versionName, signed ${signing.keystore.getName} alias ${signing.alias})")
        apk
    }
  }

  /** The R classes aapt2 wrote under `sources` compiled into `jar`: by the JDK's own compiler where sbt runs on one,
    * else `javac`. */
  private def compileR(sources: File, classes: File, jar: File, log: String => Unit): File = {
    val files = (sources ** "*.java").get().map(_.toString)
    IO.delete(classes)
    IO.createDirectory(classes)
    val args = Seq("--release", "17", "-nowarn", "-d", classes.toString) ++ files
    val compiler = javax.tools.ToolProvider.getSystemJavaCompiler
    val rc = if (compiler != null) compiler.run(null, null, null, args*) else sys.process.Process("javac" +: args).!
    if (rc != 0) sys.error("AndroidApk: the R classes did not compile")
    IO.zip(Path.allSubpaths(classes).filterNot(_._1.isDirectory), jar, None)
    log(s"AndroidApk: ${files.size} R classes written for the app and its libraries")
    jar
  }
}

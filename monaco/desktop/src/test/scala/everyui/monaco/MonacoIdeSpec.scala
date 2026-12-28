package everyui.monaco

import everyui.ui
import fabric.*
import fabric.rw.*

import scala.concurrent.{Future, Promise}

/** What an IDE asks of the editor beyond suggestions: code actions (asked with their markers, resolved, applied across
  * files, their command run), rename (prepared or refused, its edits across files), formatting, implementations, type
  * definitions and declarations, and edits across files (MonacoWorkspace); against a guest the spec plays, and then in
  * Monaco itself. */
class MonacoIdeSpec extends MonacoFxSpec {
  // the guest: a model open there takes its edits as Monaco does, saying what it holds after; of any other file,
  // `applies` says, by uri, whether it is held there and whether its edits take
  private def answering(applies: String => Option[Boolean])(method: String, args: Json): Option[Json] = method match {
    case "bridge.init" => Some(obj("version" -> str(Monaco.version)))
    case "models.open" => Some(obj("uri" -> args("uri"), "versionId" -> num(1), "value" -> args("value")))
    case "models.applyTextEdits" => Some(applies(Wire.string(args, "uri")) match {
      case Some(ok) => obj("found" -> bool(true), "applied" -> bool(ok))
      case None => obj("found" -> bool(false), "applied" -> bool(false))
    })
    case _ => Some(Null)
  }

  private def ready(name: String, applies: String => Option[Boolean] = _ => None): (FakeGuest, MonacoBridge) = {
    var texts = Map.empty[String, String]
    lazy val guest: FakeGuest = new FakeGuest(name, (method, args) => {
      val uri = Wire.string(args, "uri")
      if (method == "models.open") texts += uri -> Wire.string(args, "value")
      if (method == "models.applyTextEdits" && texts.contains(uri))
        Some(MonacoTextEdit.applyTo(texts(uri), MonacoTextEdit.list(args.get("edits"))) match {
          case Some(value) =>
            texts += uri -> value
            guest.say("model.contentChange", obj("uri" -> str(uri), "versionId" -> num(2), "changes" -> arr(), "value" -> str(value)))
            obj("found" -> bool(true), "applied" -> bool(true))
          case None => obj("found" -> bool(true), "applied" -> bool(false))
        })
      else answering(applies)(method, args)
    })
    fx(guest)
    val bridge = fx(Monaco.bridge(guest))
    fx(bridge.attach(guest))
    eventually()(bridge.isReady) shouldBe true
    guest -> bridge
  }

  private def answer(guest: FakeGuest, requestId: String): Option[Json] =
    fx(guest.calls.filter(c => c._1 == "languages.respond" && Wire.string(c._2, "requestId") == requestId).lastOption.map(_._2))

  private def result(guest: FakeGuest, requestId: String): Json = {
    eventually()(answer(guest, requestId).nonEmpty) shouldBe true
    answer(guest, requestId).get.get("result").getOrElse(Null)
  }

  private def providerId(guest: FakeGuest, method: String): Int =
    fx(guest.calls.filter(_._1 == method).last._2("providerId").asInt)

  private def asking(kind: String, id: Int, requestId: String, line: Int, column: Int, extra: (String, Json)*): Json =
    obj((List("providerId" -> num(id), "requestId" -> str(requestId), "uri" -> str("inmemory://model/ide"),
      "languageId" -> str("scala"), "versionId" -> num(1), "line" -> num(line), "column" -> num(column)) ++ extra)*)

  private def done[T](f: Future[T]): T = {
    eventually(10.0)(f.isCompleted) shouldBe true
    f.value.get.get
  }

  "A code lens provider" should {
    "answer its lenses, resolve one, say they changed, and hear one pressed" in {
      val (guest, bridge) = ready("ide-lens")
      val at = MonacoRange(3, 1, 3, 1)
      var pressed: List[MonacoCodeLensPress] = Nil
      val offered = List(MonacoCodeLens(at, "Run", Some("Run it"), Some("run")), MonacoCodeLens(at))
      val plain = MonacoCodeLensProvider(_ => Future.successful(offered))(p => pressed = pressed :+ p)
      val first = fx(MonacoLanguages.registerCodeLensProvider("scala", plain))
      val id = providerId(guest, "languages.registerCodeLensProvider")
      fx(guest.say("language.codeLens.request", asking("codeLens", id, "l1", 1, 1)))
      // (one with no title and nothing to give it one is left out)
      result(guest, "l1").asVector.map(MonacoCodeLens.fromJson) shouldBe Vector(offered.head)
      fx(plain.changed @= ())
      fx(guest.calls.filter(_._1 == "languages.codeLensesChanged").map(_._2("providerId").asInt)) shouldBe List(id)
      fx(guest.say("codeLens.pressed", obj("providerId" -> num(id), "uri" -> str("inmemory://model/ide"),
        "editorId" -> str("gone"), "lens" -> offered.head.toJson)))
      pressed shouldBe List(MonacoCodeLensPress(offered.head, "inmemory://model/ide", None, None))
      val registered = done(first)
      fx(registered.dispose())
      fx(plain.changed @= ())
      fx(guest.calls.count(_._1 == "languages.codeLensesChanged")) shouldBe 1

      val lazily = new MonacoCodeLensProvider {
        override def provideCodeLenses(params: MonacoCodeLensParams): Future[List[MonacoCodeLens]] = Future.successful(offered)
        override def pressed(press: MonacoCodeLensPress): Unit = ()
        override def resolveCodeLens: Option[(MonacoCodeLens, MonacoCancellationToken) => Future[MonacoCodeLens]] =
          Some((lens, _) => Future.successful(lens.copy(title = "3 usages")))
      }
      val second = fx(MonacoLanguages.registerCodeLensProvider("scala", lazily))
      val other = providerId(guest, "languages.registerCodeLensProvider")
      fx(guest.say("language.codeLens.request", asking("codeLens", other, "l2", 1, 1)))
      result(guest, "l2").asVector.size shouldBe 2
      fx(guest.say("language.codeLens.resolve.request", obj("providerId" -> num(other), "requestId" -> str("l3"),
        "lens" -> offered(1).toJson)))
      MonacoCodeLens.fromJson(result(guest, "l3")) shouldBe MonacoCodeLens(at, "3 usages")
      val again = done(second)
      fx(again.dispose())
      fx(bridge.close())
    }
  }

  "A mark in the margin" should {
    "have the app's glyph for its class, with the hand where it is pressable" in {
      val glyph = MonacoGlyph("run", "M8 5v14l11-7z", "#3fb950")
      val options = MonacoDecoration.mark(3, glyph).options.toJson
      Wire.string(options, "glyphMarginClassName").split(' ').toSet shouldBe
        Set("everyui-monaco-glyph", glyph.className, "everyui-monaco-pressable")
      Wire.string(MonacoDecoration.mark(3, glyph, pressable = false).options.toJson, "glyphMarginClassName") should
        not include "pressable"
      glyph.css should include("M8 5v14l11-7z")
      glyph.css should not include "everyui-monaco-turn"
      glyph.copy(spins = true).css should include("everyui-monaco-turn")
    }
  }

  "A code action provider" should {
    "be asked with the range, the markers there and why, and answer its actions" in {
      val (guest, bridge) = ready("ide-1")
      var asked: List[MonacoCodeActionParams] = Nil
      val fix = MonacoCodeAction("Import scala.concurrent.Future", Some(MonacoCodeActionKind.QuickFix), isPreferred = true,
        data = Some("fix-1"), disabled = None)
      val registration = fx(MonacoLanguages.registerCodeActionProvider("scala",
        MonacoCodeActionProvider(MonacoCodeActionKind.QuickFix) { p =>
          asked = asked :+ p
          Future.successful(List(fix))
        }))
      fx(guest.calls.filter(_._1 == "languages.registerCodeActionProvider").last._2("kinds").asVector.map(_.asString)) shouldBe
        Vector("quickfix")
      val id = providerId(guest, "languages.registerCodeActionProvider")
      val marker = MonacoMarker(MonacoRange(3, 2, 3, 8), MonacoMarkerSeverity.Error, "not found: Future", Some("scalac"),
        Some("E1"), Some("https://example.com/E1"), List(MonacoMarkerTag.Unnecessary))
      fx(guest.say("language.codeAction.request", asking("codeAction", id, "a1", 3, 2, "range" -> MonacoRange(3, 2, 3, 8).json,
        "markers" -> arr(marker.toJson), "only" -> str("quickfix"), "trigger" -> num(2))))
      val actions = result(guest, "a1")
      asked.map(_.range) shouldBe List(MonacoRange(3, 2, 3, 8))
      asked.head.markers shouldBe List(marker)
      asked.head.trigger shouldBe MonacoCodeActionTriggerKind.Auto
      asked.head.only shouldBe Some("quickfix")
      actions.asVector.map(MonacoCodeAction.fromJson) shouldBe Vector(fix)
      fx(registration.value.get.get.dispose())
      fx(bridge.close())
    }

    "apply a chosen action: resolved for its edit, across an open model, one only a Monaco holds and a file not open, " +
      "then its command" in {
      val (guest, bridge) = ready("ide-2", uri => if (uri == "inmemory://model/own") Some(true) else None)
      val open = fx(MonacoModels.open("file:///ide2/Open.scala", "object Open\n", "scala"))
      var written: List[(String, List[MonacoTextEdit])] = Nil
      val files = fx(MonacoWorkspace.registerFileEditor { (uri, edits) =>
        written = written :+ (uri -> edits)
        Future.successful(!uri.endsWith("Gone.scala"))
      })
      var ran: List[List[Json]] = Nil
      val command = fx(MonacoLanguages.registerCommand("spec.fixed")(args => ran = ran :+ args))
      val edit = MonacoWorkspaceEdit.of(
        open.uri -> List(MonacoTextEdit.insert(MonacoPosition(1, 1), "import x\n")),
        "inmemory://model/own" -> List(MonacoTextEdit(MonacoRange(1, 1, 1, 4), "val")),
        "file:///ide2/Closed.scala" -> List(MonacoTextEdit.insert(MonacoPosition(2, 1), "// closed\n")))
      var resolvedWith: List[Option[String]] = Nil
      val registration = fx(MonacoLanguages.registerCodeActionProvider("scala",
        MonacoCodeActionProvider.resolving()(_ => Future.successful(Nil)) { (action, _) =>
          resolvedWith = resolvedWith :+ action.data
          Future.successful(action.copy(edit = Some(edit)))
        }))
      val id = providerId(guest, "languages.registerCodeActionProvider")
      val chosen = MonacoCodeAction("Fix everything", Some(MonacoCodeActionKind.QuickFix), data = Some("fix-1"),
        command = Some(MonacoCommand("spec.fixed", "", List(str("done")))))
      def apply(requestId: String, action: MonacoCodeAction): Json = {
        fx(guest.say("language.codeAction.apply.request", obj("providerId" -> num(id), "requestId" -> str(requestId),
          "uri" -> str(open.uri), "action" -> action.toJson)))
        result(guest, requestId)
      }
      val first = apply("p1", chosen)
      resolvedWith shouldBe List(Some("fix-1"))
      // the open model edited in the Monaco that has a copy of it; the model only the guest holds, there; the file it is
      // asked for and has not, by the app
      fx(open.value()) shouldBe "import x\nobject Open\n"
      fx(guest.calls.filter(_._1 == "models.applyTextEdits").map(c => Wire.string(c._2, "uri"))) should
        contain theSameElementsAs List(open.uri, "inmemory://model/own", "file:///ide2/Closed.scala")
      written shouldBe List("file:///ide2/Closed.scala" -> List(MonacoTextEdit.insert(MonacoPosition(2, 1), "// closed\n")))
      ran shouldBe List(List(str("done")))
      first.get("command") shouldBe None
      // one that has its edit is not resolved; Monaco's own command is answered, for the editor to run
      val format = MonacoCodeAction("Format", Some(MonacoCodeActionKind.Source),
        edit = Some(MonacoWorkspaceEdit.of(open.uri -> List(MonacoTextEdit.insert(MonacoPosition(1, 1), " ")))),
        command = Some(MonacoCommand("editor.action.formatDocument")))
      apply("p2", format)("command")("id").asString shouldBe "editor.action.formatDocument"
      resolvedWith should have size 1
      ran should have size 1
      // a file that cannot take its edits: named, and the action's command not run
      val gone = chosen.copy(edit = Some(MonacoWorkspaceEdit.of("file:///ide2/Gone.scala" ->
        List(MonacoTextEdit.insert(MonacoPosition(1, 1), "x")))))
      apply("p3", gone)("failed").asVector.map(_.asString) shouldBe Vector("file:///ide2/Gone.scala")
      ran should have size 1
      fx {
        registration.value.get.get.dispose()
        command.value.get.get.dispose()
        files.value.get.get.dispose()
        MonacoModels.close(open.uri)
        bridge.close()
      }
    }
  }

  "A rename provider" should {
    "prepare or refuse, and rename across two open models and a file not open" in {
      val (guest, bridge) = ready("ide-3")
      val a = fx(MonacoModels.open("file:///ide3/A.scala", "class Greeter\n", "scala"))
      val b = fx(MonacoModels.open("file:///ide3/B.scala", "val g = new Greeter\n", "scala"))
      var written: List[String] = Nil
      val files = fx(MonacoWorkspace.registerFileEditor { (uri, _) =>
        written = written :+ uri
        Future.successful(!uri.endsWith("ReadOnly.scala"))
      })
      var names: List[String] = Nil
      val hold = Promise[Option[MonacoWorkspaceEdit]]()
      def everywhere(name: String, extra: String*): MonacoWorkspaceEdit = MonacoWorkspaceEdit(Map(
        a.uri -> List(MonacoTextEdit(MonacoRange(1, 7, 1, 14), name)),
        b.uri -> List(MonacoTextEdit(MonacoRange(1, 13, 1, 20), name)),
        "file:///other/C.scala" -> List(MonacoTextEdit(MonacoRange(3, 1, 3, 8), name))) ++
        extra.map(uri => uri -> List(MonacoTextEdit.insert(MonacoPosition(1, 1), name))))
      val registration = fx(MonacoLanguages.registerRenameProvider("scala", MonacoRenameProvider.preparing(p =>
        Future.successful(if (p.position.line == 1 && p.position.column < 6) Left("Cannot rename a keyword")
          else Right(MonacoRenameLocation(MonacoRange(1, 7, 1, 14), "Greeter")))) { p =>
        names = names :+ p.newName
        p.newName match {
          case "Held" => hold.future
          case "Nothing" => Future.successful(None)
          case "Partly" => Future.successful(Some(everywhere("Partly", "file:///other/ReadOnly.scala")))
          case name => Future.successful(Some(everywhere(name)))
        }
      }))
      fx(guest.calls.filter(_._1 == "languages.registerRenameProvider").last._2("prepares").asBoolean) shouldBe true
      val id = providerId(guest, "languages.registerRenameProvider")
      // prepared: the symbol's range and its text; refused: the reason
      fx(guest.say("language.renameLocation.request", asking("renameLocation", id, "r1", 1, 9)))
      val location = result(guest, "r1")
      location("range").as[MonacoRange] shouldBe MonacoRange(1, 7, 1, 14)
      location("text").asString shouldBe "Greeter"
      fx(guest.say("language.renameLocation.request", asking("renameLocation", id, "r2", 1, 2)))
      result(guest, "r2")("rejectReason").asString shouldBe "Cannot rename a keyword"
      // renamed: both open models in their own copies, the file not open through the file editor
      fx(guest.say("language.rename.request", asking("rename", id, "r3", 1, 9, "newName" -> str("Welcomer"))))
      result(guest, "r3")("changed").asVector.map(_.asString).toSet shouldBe Set(a.uri, b.uri, "file:///other/C.scala")
      names shouldBe List("Welcomer")
      fx(a.value()) shouldBe "class Welcomer\n"
      fx(b.value()) shouldBe "val g = new Welcomer\n"
      fx(a.dirty() && b.dirty()) shouldBe true
      written shouldBe List("file:///other/C.scala")
      // a file that could not take its edits is the reason Monaco shows; the rest are made
      fx(guest.say("language.rename.request", asking("rename", id, "r4", 1, 9, "newName" -> str("Partly"))))
      result(guest, "r4")("rejectReason").asString should include("file:///other/ReadOnly.scala")
      // nothing to rename: nothing
      fx(guest.say("language.rename.request", asking("rename", id, "r5", 1, 9, "newName" -> str("Nothing"))))
      result(guest, "r5").isNull shouldBe true
      // Monaco no longer waiting (the box closed): the edits that come after are not made
      val before = fx(a.value())
      val writes = written.size
      fx(guest.say("language.rename.request", asking("rename", id, "r6", 1, 9, "newName" -> str("Held"))))
      fx(guest.say("language.cancel", obj("requestId" -> str("r6"))))
      fx(hold.success(Some(everywhere("Held"))))
      result(guest, "r6").isNull shouldBe true
      fx(a.value()) shouldBe before
      written should have size writes
      fx {
        registration.value.get.get.dispose()
        files.value.get.get.dispose()
        MonacoModels.close(a.uri)
        MonacoModels.close(b.uri)
        bridge.close()
      }
    }
  }

  "Formatting and jump providers" should {
    "be asked with the indentation and the range, and answer edits and locations" in {
      val (guest, bridge) = ready("ide-4")
      var formatted: List[MonacoFormattingParams] = Nil
      val formatter = MonacoFormattingProvider { p =>
        formatted = formatted :+ p
        Future.successful(List(MonacoTextEdit(MonacoRange(2, 1, 2, 3), "    ")))
      }
      val there = MonacoLocation("file:///ide4/Other.scala", MonacoRange(2, 7, 2, 12))
      val registrations = fx(Future.sequence(List(
        MonacoLanguages.registerDocumentFormattingEditProvider("scala", formatter),
        MonacoLanguages.registerDocumentRangeFormattingEditProvider("scala", formatter),
        MonacoLanguages.registerImplementationProvider("scala", MonacoLocationProvider(_ => Future.successful(List(there)))),
        MonacoLanguages.registerTypeDefinitionProvider("scala", MonacoLocationProvider(_ => Future.successful(List(there)))),
        MonacoLanguages.registerDeclarationProvider("scala", MonacoLocationProvider(_ => Future.successful(Nil)))))(using
        scala.collection.BuildFrom.buildFromIterableOps, Monaco.uiThread))
      fx(guest.say("language.formatting.request", asking("formatting",
        providerId(guest, "languages.registerDocumentFormattingEditProvider"), "f1", 1, 1, "tabSize" -> num(4),
        "insertSpaces" -> bool(true))))
      MonacoTextEdit.list(Some(result(guest, "f1"))) shouldBe List(MonacoTextEdit(MonacoRange(2, 1, 2, 3), "    "))
      fx(guest.say("language.rangeFormatting.request", asking("rangeFormatting",
        providerId(guest, "languages.registerDocumentRangeFormattingEditProvider"), "f2", 2, 1,
        "range" -> MonacoRange(2, 1, 4, 1).json, "tabSize" -> num(2), "insertSpaces" -> bool(false))))
      result(guest, "f2").asVector should have size 1
      formatted.map(p => (p.range, p.tabSize, p.insertSpaces)) shouldBe List((None, 4, true), (Some(MonacoRange(2, 1, 4, 1)), 2, false))
      List("implementation" -> "languages.registerImplementationProvider",
        "typeDefinition" -> "languages.registerTypeDefinitionProvider").foreach { case (kind, method) =>
        fx(guest.say("language." + kind + ".request", asking(kind, providerId(guest, method), "j-" + kind, 2, 18)))
        result(guest, "j-" + kind).asVector.map(j => MonacoLocation(Wire.string(j, "uri"), j("range").as[MonacoRange])) shouldBe
          Vector(there)
      }
      fx(guest.say("language.declaration.request", asking("declaration",
        providerId(guest, "languages.registerDeclarationProvider"), "j-declaration", 2, 18)))
      result(guest, "j-declaration").isNull shouldBe true
      fx(registrations.value.foreach(_.foreach(_.foreach(_.dispose()))))
      fx(bridge.close())
    }
  }

  "Monaco in a JavaFX web view" should {
    "apply a workspace edit across two open models and a file not open, each a step of its own, and none of a file " +
      "a range is outside" in {
      val textA = "object A {\n  val x = 1\n}\n"
      val a = fx(MonacoModels.open("file:///ws/A.scala", textA, "scala"))
      val b = fx(MonacoModels.open("file:///ws/B.scala", "object B\n", "scala"))
      var written: List[(String, List[MonacoTextEdit])] = Nil
      val files = fx(MonacoWorkspace.registerFileEditor { (uri, edits) =>
        written = written :+ (uri -> edits)
        Future.successful(true)
      })
      val (left, right) = fx {
        val l = MonacoEditor.of(a)
        val r = MonacoEditor.of(b)
        List(l, r).zipWithIndex.foreach { case (e, i) =>
          e.size.width @= 600.0
          e.size.height @= 400.0
          e.position.left @= i * 620.0
          ui.children += e
        }
        l -> r
      }
      try {
        eventually(120.0)(left.controller.isAttached && right.controller.isAttached) shouldBe true
        val first = done(fx(MonacoWorkspace.applyWorkspaceEdit(MonacoWorkspaceEdit.of(
          a.uri -> List(MonacoTextEdit(MonacoRange(2, 7, 2, 8), "renamed"), MonacoTextEdit.insert(MonacoPosition(1, 1), "// top\n")),
          b.uri -> List(MonacoTextEdit(MonacoRange(1, 8, 1, 9), "Bee")),
          "file:///ws/C.scala" -> List(MonacoTextEdit.insert(MonacoPosition(1, 1), "// C\n"))))))
        first.changed should contain theSameElementsAs List(a.uri, b.uri, "file:///ws/C.scala")
        first.failed shouldBe Nil
        first.applied shouldBe true
        eventually(10.0)(a.value() == "// top\nobject A {\n  val renamed = 1\n}\n") shouldBe true
        eventually(10.0)(b.value() == "object Bee\n") shouldBe true
        done(fx(left.controller.getValue())) shouldBe a.value()
        done(fx(right.controller.getValue())) shouldBe "object Bee\n"
        written shouldBe List("file:///ws/C.scala" -> List(MonacoTextEdit.insert(MonacoPosition(1, 1), "// C\n")))
        // a rename's edits are the user's: heard as such, and one undo takes A's back
        fx(a.dirty()) shouldBe true
        done(fx(left.controller.undo()))
        eventually(10.0)(a.value() == textA) shouldBe true
        // a range outside B: B left as it was, A's edit made all the same
        val second = done(fx(MonacoWorkspace.applyWorkspaceEdit(MonacoWorkspaceEdit.of(
          a.uri -> List(MonacoTextEdit.insert(MonacoPosition(1, 1), "// again\n")),
          b.uri -> List(MonacoTextEdit(MonacoRange(9, 1, 9, 2), "no"), MonacoTextEdit.insert(MonacoPosition(1, 1), "yes"))))))
        second.changed shouldBe List(a.uri)
        second.failed shouldBe List(b.uri)
        second.applied shouldBe false
        eventually(10.0)(a.value() == "// again\n" + textA) shouldBe true
        done(fx(right.controller.getValue())) shouldBe "object Bee\n"
        fx(b.value()) shouldBe "object Bee\n"
      } finally {
        fx {
          left.dispose()
          right.dispose()
          files.value.get.get.dispose()
          MonacoModels.close(a.uri)
          MonacoModels.close(b.uri)
        }
      }
    }

    "apply the preferred quick fix (autofix): asked with its marker, its edit made here and in a file not open, its " +
      "command run" in {
      val text = "object Here {\n  val f: Future[Int] = null\n}\n"
      var asked: List[MonacoCodeActionParams] = Nil
      var written: List[String] = Nil
      var ran: List[List[Json]] = Nil
      val controller = fx(MonacoController(initialValue = text, language = "scala"))
      val registrations = fx(Future.sequence(List(
        MonacoLanguages.registerCodeActionProvider("scala", MonacoCodeActionProvider(MonacoCodeActionKind.QuickFix) { p =>
          asked = asked :+ p
          Future.successful(if (!p.markers.exists(_.message.contains("Future"))) Nil else List(
            MonacoCodeAction("Import scala.concurrent.Future", Some(MonacoCodeActionKind.QuickFix), isPreferred = true,
              edit = Some(MonacoWorkspaceEdit.of(
                p.uri -> List(MonacoTextEdit.insert(MonacoPosition(1, 1), "import scala.concurrent.Future\n")),
                "file:///fix/Imports.scala" -> List(MonacoTextEdit.insert(MonacoPosition(1, 1), "// used\n")))),
              command = Some(MonacoCommand("spec.fixed", "", List(str("Future")))),
              diagnostics = p.markers)))
        }),
        MonacoWorkspace.registerFileEditor { (uri, _) =>
          written = written :+ uri
          Future.successful(true)
        },
        MonacoLanguages.registerCommand("spec.fixed")(args => ran = ran :+ args)))(using
        scala.collection.BuildFrom.buildFromIterableOps, Monaco.uiThread))
      val editor = fx {
        val e = new MonacoEditor(controller)
        e.size.width @= 800.0
        e.size.height @= 400.0
        ui.children += e
        e
      }
      try {
        eventually(120.0)(controller.isAttached) shouldBe true
        done(fx(controller.setModelMarkers(List(MonacoMarker(MonacoRange(2, 10, 2, 16), MonacoMarkerSeverity.Error,
          "not found: type Future", Some("scalac"))))))
        done(fx(controller.setPosition(MonacoPosition(2, 12))))
        fx(controller.trigger("editor.action.autoFix"))
        withClue("the fix applied: ") {
          eventually(15.0)(controller.value().startsWith("import scala.concurrent.Future\n")) shouldBe true
        }
        fx(controller.value()) shouldBe "import scala.concurrent.Future\n" + text
        eventually(10.0)(ran.nonEmpty) shouldBe true
        ran shouldBe List(List(str("Future")))
        written shouldBe List("file:///fix/Imports.scala")
        val invoked = asked.filter(_.trigger == MonacoCodeActionTriggerKind.Invoke)
        invoked should not be empty
        invoked.head.only shouldBe Some(MonacoCodeActionKind.QuickFix)
        invoked.head.markers.map(_.message) shouldBe List("not found: type Future")
        invoked.head.markers.head.source shouldBe Some("scalac")
      } finally {
        fx(editor.dispose())
        fx(controller.dispose())
        fx(registrations.value.foreach(_.foreach(_.foreach(_.dispose()))))
      }
    }

    "format the document and a selection, each one undo step" in {
      val text = "object A {\nval x=1\nval y=2\n}\n"
      var ranges: List[Option[MonacoRange]] = Nil
      val formatter = MonacoFormattingProvider { p =>
        ranges = ranges :+ p.range
        val lines = p.range.map(r => r.startLine to r.endLine).getOrElse(2 to 3)
        Future.successful(lines.toList.filter(l => l == 2 || l == 3).map(l => MonacoTextEdit.insert(MonacoPosition(l, 1),
          " " * p.tabSize)))
      }
      val registrations = fx(Future.sequence(List(
        MonacoLanguages.registerDocumentFormattingEditProvider("scala", formatter),
        MonacoLanguages.registerDocumentRangeFormattingEditProvider("scala", formatter)))(using
        scala.collection.BuildFrom.buildFromIterableOps, Monaco.uiThread))
      val controller = fx(MonacoController(initialValue = text, language = "scala",
        options = MonacoEditorOptions(tabSize = Some(2), insertSpaces = Some(true), detectIndentation = Some(false))))
      val editor = fx {
        val e = new MonacoEditor(controller)
        e.size.width @= 800.0
        e.size.height @= 400.0
        ui.children += e
        e
      }
      try {
        eventually(120.0)(controller.isAttached) shouldBe true
        done(fx(controller.formatDocument()))
        eventually(15.0)(controller.value() == "object A {\n  val x=1\n  val y=2\n}\n") shouldBe true
        ranges shouldBe List(None)
        done(fx(controller.undo()))
        eventually(10.0)(controller.value() == text) shouldBe true
        done(fx(controller.setSelection(MonacoSelection.at(MonacoPosition(3, 1), MonacoPosition(3, 8)))))
        fx(controller.trigger("editor.action.formatSelection"))
        eventually(15.0)(controller.value() == "object A {\nval x=1\n  val y=2\n}\n") shouldBe true
        ranges.drop(1).flatten.map(_.startLine) shouldBe List(3)
      } finally {
        fx(editor.dispose())
        fx(controller.dispose())
        fx(registrations.value.foreach(_.foreach(_.foreach(_.dispose()))))
      }
    }

    "go to an implementation, a type definition and a declaration in a file the editor does not show, through the app" in {
      val other = "file:///jumps/Other.scala"
      val registrations = fx(Future.sequence(List(
        MonacoLanguages.registerImplementationProvider("scala", MonacoLocationProvider(_ =>
          Future.successful(List(MonacoLocation(other, MonacoRange(2, 7, 2, 12)))))),
        MonacoLanguages.registerTypeDefinitionProvider("scala", MonacoLocationProvider(_ =>
          Future.successful(List(MonacoLocation(other, MonacoRange(1, 8, 1, 13)))))),
        MonacoLanguages.registerDeclarationProvider("scala", MonacoLocationProvider(_ =>
          Future.successful(List(MonacoLocation(other, MonacoRange(3, 3, 3, 6)))))),
        MonacoLanguages.registerModelResolver(uri =>
          Future.successful(if (uri == other) Some(MonacoModelSource("object Other {\n  def thing = 1\n  val y = 2\n}\n",
            "scala")) else None))))(using
        scala.collection.BuildFrom.buildFromIterableOps, Monaco.uiThread))
      val controller = fx(MonacoController(initialValue = "object Here {\n  val x = Other.thing\n}\n", language = "scala"))
      var opened: List[MonacoLocation] = Nil
      fx(controller.onOpenLocation.attach(l => opened = opened :+ l))
      val editor = fx {
        val e = new MonacoEditor(controller)
        e.size.width @= 800.0
        e.size.height @= 400.0
        ui.children += e
        e
      }
      try {
        eventually(120.0)(controller.isAttached) shouldBe true
        List("editor.action.goToImplementation" -> MonacoRange(2, 7, 2, 7),
          "editor.action.goToTypeDefinition" -> MonacoRange(1, 8, 1, 8),
          "editor.action.revealDeclaration" -> MonacoRange(3, 3, 3, 3)).zipWithIndex.foreach { case ((action, at), i) =>
          withClue(action + ": ") {
            done(fx(controller.setPosition(MonacoPosition(2, 18))))
            fx(controller.trigger(action))
            eventually(15.0)(opened.size == i + 1) shouldBe true
            opened.last shouldBe MonacoLocation(other, at)
          }
        }
      } finally {
        fx(editor.dispose())
        fx(controller.dispose())
        fx(registrations.value.foreach(_.foreach(_.foreach(_.dispose()))))
      }
    }
  }
}

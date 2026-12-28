package everyui.monaco

import everyui.ui
import fabric.*

import scala.concurrent.{Future, Promise}

/** Suggestions as an IDE needs them: what an item carries across (its auto-import, its ranges, its tags, its label's
  * parts, its command), resolved lazily with its `data` given back untouched, the app's commands, and Monaco's
  * cancellation reaching the app; against a guest the spec plays, and then in Monaco itself. */
class MonacoCompletionSpec extends MonacoFxSpec {
  private def answering(method: String, args: Json): Option[Json] = method match {
    case "bridge.init" => Some(obj("version" -> str(Monaco.version)))
    case _ => Some(Null)
  }

  private def ready(name: String): (FakeGuest, MonacoBridge) = {
    val guest = fx(new FakeGuest(name, answering))
    val bridge = fx(Monaco.bridge(guest))
    fx(bridge.attach(guest))
    eventually()(bridge.isReady) shouldBe true
    guest -> bridge
  }

  private def answer(guest: FakeGuest, requestId: String): Option[Json] =
    fx(guest.calls.filter(c => c._1 == "languages.respond" && Wire.string(c._2, "requestId") == requestId).lastOption.map(_._2))

  private def providerId(guest: FakeGuest, method: String): Int =
    fx(guest.calls.filter(_._1 == method).last._2("providerId").asInt)

  private val future = MonacoCompletionItem("Future", MonacoCompletionKind.Class, "Future", detail = Some("scala.concurrent"),
    additionalTextEdits = List(MonacoTextEdit.insert(MonacoPosition(1, 1), "import scala.concurrent.Future\n")),
    data = Some("""{"symbol":"scala/concurrent/Future#"}"""), insertRange = Some(MonacoRange(2, 3, 2, 6)),
    replaceRange = Some(MonacoRange(2, 3, 2, 9)), tags = List(MonacoCompletionItemTag.Deprecated),
    labelDetail = Some("[T]"), labelDescription = Some("scala.concurrent"), command = Some(MonacoCommand.triggerParameterHints))

  "A completion item" should {
    "carry its auto-import, ranges, tags, label parts, command and data, and read back the same" in {
      val json = future.toJson
      json("additionalTextEdits").asVector.head("text").asString shouldBe "import scala.concurrent.Future\n"
      json("additionalTextEdits").asVector.head("range")("startLine").asInt shouldBe 1
      json("insertRange")("endColumn").asInt shouldBe 6
      json("replaceRange")("endColumn").asInt shouldBe 9
      json.get("range") shouldBe None
      json("tags").asVector.map(_.asInt) shouldBe Vector(1)
      json("labelDetail").asString shouldBe "[T]"
      json("labelDescription").asString shouldBe "scala.concurrent"
      json("command")("id").asString shouldBe "editor.action.triggerParameterHints"
      json("data").asString shouldBe """{"symbol":"scala/concurrent/Future#"}"""
      MonacoCompletionItem.fromJson(json) shouldBe future
      // the plain item, as before: none of them written
      val plain = MonacoCompletionItem("x", MonacoCompletionKind.Variable, "x").toJson
      plain.asMap.keySet shouldBe Set("label", "kind", "insertText", "insertTextRules")
      MonacoCompletionItem.fromJson(plain) shouldBe MonacoCompletionItem("x", MonacoCompletionKind.Variable, "x")
    }
  }

  "A completion provider" should {
    "say whether it resolves, answer with its items, and resolve one with its data untouched" in {
      val (guest, bridge) = ready("completion-1")
      var resolved: List[(MonacoCompletionItem, Boolean)] = Nil
      val plain = fx(MonacoLanguages.registerCompletionProvider("scala", MonacoCompletionProvider(".")(_ =>
        Future.successful(MonacoCompletionList(List(future))))))
      fx(guest.calls.filter(_._1 == "languages.registerCompletionProvider").last._2("resolves").asBoolean) shouldBe false
      val lazily = fx(MonacoLanguages.registerCompletionProvider("scala", MonacoCompletionProvider.resolving(".")(_ =>
        Future.successful(MonacoCompletionList(List(future.copy(documentation = None))))) { (item, token) =>
        resolved = resolved :+ (item -> token.isCancellationRequested)
        Future.successful(item.copy(documentation = Some("docs of " + item.data.getOrElse(""))))
      }))
      fx(guest.calls.filter(_._1 == "languages.registerCompletionProvider").last._2("resolves").asBoolean) shouldBe true
      val id = providerId(guest, "languages.registerCompletionProvider")
      fx(guest.say("language.completion.request", obj("providerId" -> num(id), "requestId" -> str("c1"),
        "uri" -> str("inmemory://model/c"), "languageId" -> str("scala"), "versionId" -> num(1), "line" -> num(2),
        "column" -> num(6), "context" -> obj("triggerKind" -> num(0)))))
      eventually()(answer(guest, "c1").nonEmpty) shouldBe true
      val item = answer(guest, "c1").get("result")("suggestions").asVector.head
      item("additionalTextEdits").asVector should have size 1
      item("data").asString shouldBe future.data.get
      // Monaco gives the item back as it was given: resolved, the data the provider sees is the app's own
      fx(guest.say("language.completion.resolve.request", obj("providerId" -> num(id), "requestId" -> str("c2"),
        "item" -> item)))
      eventually()(answer(guest, "c2").nonEmpty) shouldBe true
      resolved.map(_._1.data) shouldBe List(future.data)
      resolved.map(_._2) shouldBe List(false)
      resolved.head._1.additionalTextEdits shouldBe future.additionalTextEdits
      answer(guest, "c2").get("result")("documentation")("value").asString shouldBe "docs of " + future.data.get
      fx(plain.value.get.get.dispose())
      fx(lazily.value.get.get.dispose())
      fx(bridge.close())
    }

    "hand the app Monaco's cancellation as a token, cancelled as Monaco stops waiting" in {
      val (guest, bridge) = ready("completion-2")
      var tokens: List[MonacoCancellationToken] = Nil
      var stopped = 0
      val never = Promise[MonacoCompletionList]()
      val registration = fx(MonacoLanguages.registerCompletionProvider("scala", MonacoCompletionProvider() { p =>
        tokens = tokens :+ p.token
        p.token.onCancel { stopped += 1 }
        never.future
      }))
      val id = providerId(guest, "languages.registerCompletionProvider")
      fx(guest.say("language.completion.request", obj("providerId" -> num(id), "requestId" -> str("k1"),
        "uri" -> str("inmemory://model/k"), "languageId" -> str("scala"), "versionId" -> num(1), "line" -> num(1),
        "column" -> num(1))))
      eventually()(tokens.nonEmpty) shouldBe true
      tokens.head.isCancellationRequested shouldBe false
      // another request's cancellation is not this one's
      fx(guest.say("language.cancel", obj("requestId" -> str("k0"))))
      tokens.head.isCancellationRequested shouldBe false
      fx(guest.say("language.cancel", obj("requestId" -> str("k1"))))
      tokens.head.isCancellationRequested shouldBe true
      stopped shouldBe 1
      // listened to after, it runs at once; cancelled again, nothing more
      var late = false
      tokens.head.onCancel { late = true }
      late shouldBe true
      fx(guest.say("language.cancel", obj("requestId" -> str("k1"))))
      stopped shouldBe 1
      // the answer that comes after all the same is still sent (the guest lets go of it)
      fx(never.success(MonacoCompletionList()))
      eventually()(answer(guest, "k1").nonEmpty) shouldBe true
      fx(registration.value.get.get.dispose())
      fx(bridge.close())
    }

    "run the app's commands with their arguments, registered in every Monaco now and later" in {
      var ran: List[List[Json]] = Nil
      val registration = fx(MonacoLanguages.registerCommand("spec.imported")(args => ran = ran :+ args))
      val (guest, bridge) = ready("completion-3")
      fx(guest.calls.exists(c => c._1 == "commands.register" && Wire.string(c._2, "commandId") == "spec.imported")) shouldBe true
      fx(guest.say("command.invoked", obj("commandId" -> str("spec.imported"), "arguments" -> arr(str("Future"), num(2)))))
      ran shouldBe List(List(str("Future"), num(2)))
      fx(guest.say("command.invoked", obj("commandId" -> str("spec.other"))))
      ran should have size 1
      fx(registration.value.get.get.dispose())
      eventually()(guest.calls.exists(c => c._1 == "commands.unregister" && Wire.string(c._2, "commandId") == "spec.imported")) shouldBe true
      fx(guest.say("command.invoked", obj("commandId" -> str("spec.imported"))))
      ran should have size 1
      fx(bridge.close())
    }
  }

  "A parameter's label" should {
    "be its text, or where it is in the signature's label" in {
      MonacoParameterInformation("a: Int").toJson("label").asString shouldBe "a: Int"
      MonacoParameterInformation.at(4, 10, Some("the first")).toJson("label").asVector.map(_.asInt) shouldBe Vector(4, 10)
    }
  }

  "Monaco in a JavaFX web view" should {
    "accept a suggestion with its import in one undo step, run its command, and resolve it with its data" in {
      var commanded: List[List[Json]] = Nil
      var resolvedData: List[Option[String]] = Nil
      val item = future.copy(insertRange = None, replaceRange = None, tags = Nil, preselect = Some(true),
        command = Some(MonacoCommand("spec.accepted", "Accepted", List(str("Future")))))
      val registrations = fx(Future.sequence(List(
        MonacoLanguages.registerCompletionProvider("scala", MonacoCompletionProvider.resolving()(_ =>
          Future.successful(MonacoCompletionList(List(item)))) { (i, _) =>
          resolvedData = resolvedData :+ i.data
          Future.successful(i.copy(documentation = Some("A value that completes later.")))
        }),
        MonacoLanguages.registerCommand("spec.accepted")(args => commanded = commanded :+ args)))(using
        scala.collection.BuildFrom.buildFromIterableOps, Monaco.uiThread))
      val text = "object A {\n  Fut\n}\n"
      val controller = fx(MonacoController(initialValue = text, language = "scala",
        options = MonacoEditorOptions(wordBasedSuggestions = Some(MonacoWordBasedSuggestions.Off))))
      // (in a window: the list is placed by the page's size, which a web view in none has not)
      val stage = fx {
        javafx.application.Platform.setImplicitExit(false)
        val s = new javafx.stage.Stage()
        s.setScene(everyui.render.Host.scene)
        s.show()
        s
      }
      val editor = fx {
        val e = new MonacoEditor(controller)
        e.size.width @= 800.0
        e.size.height @= 400.0
        ui.children += e
        e
      }
      try {
        eventually(120.0)(controller.isAttached) shouldBe true
        fx(controller.setPosition(MonacoPosition(2, 6)))
        fx(controller.focus())
        fx(controller.trigger("editor.action.triggerSuggest"))
        // accepted once the list shows (Enter's command); until then it does nothing
        withClue("the suggestion accepted: ") {
          eventually(15.0) {
            if (!controller.value().startsWith("import")) controller.trigger("acceptSelectedSuggestion")
            controller.value().startsWith("import")
          } shouldBe true
        }
        fx(controller.value()) shouldBe "import scala.concurrent.Future\nobject A {\n  Future\n}\n"
        eventually(10.0)(commanded.nonEmpty) shouldBe true
        commanded shouldBe List(List(str("Future")))
        eventually(10.0)(resolvedData.nonEmpty) shouldBe true
        resolvedData.distinct shouldBe List(item.data)
        // the import and the name are one step
        fx(controller.undo())
        eventually(10.0)(controller.value() == text) shouldBe true
      } finally {
        fx(editor.dispose())
        fx {
          stage.setScene(null)
          stage.close()
        }
        fx(controller.dispose())
        fx(registrations.value.foreach(_.foreach(_.foreach(_.dispose()))))
      }
    }
  }
}

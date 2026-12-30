package everyui.monaco

import everyui.render.Platform
import fabric.*
import fabric.rw.*

import scala.concurrent.Future

/** Language providers: suggestions, hovers, signature help, definitions and other jumps, code actions, rename and
  * formatting for a language, worked out by the app.
  * Global to a page as Monaco's are, and given to every editor there is and every one made later. Each
  * registration hands back a MonacoDisposable that takes it away again.
  *
  * Monaco asks with the model's uri, version and the position; the text comes from the editor's own copy on this
  * side (TextMirror), fetched only when that copy is not of the version asked about. Each request carries a
  * MonacoCancellationToken, cancelled as Monaco stops waiting for it. */
object MonacoLanguages {
  // `answer` answers a request about a model and a position; `plain` one about neither (a suggestion to resolve)
  private case class Entry(languageId: String, method: String, args: Json,
                           answer: (MonacoBridge, String, Json, MonacoProviderParams) => Future[Json],
                           plain: (MonacoBridge, String, Json, MonacoCancellationToken) => Future[Json])

  private val entries = scala.collection.mutable.LinkedHashMap.empty[Int, Entry]
  private var next = 0
  // the requests being answered, by the bridge that asked and its id: cancelled as it says (language.cancel)
  private val asking = scala.collection.mutable.Map.empty[(MonacoBridge, String), MonacoCancellationToken]
  // the app's commands, by id (registerCommand)
  private val commands = scala.collection.mutable.LinkedHashMap.empty[String, List[Json] => Unit]

  // the languages of EveryUI's own, and the app's, by id (registerLanguage)
  private val builtIn: List[MonacoLanguage] = List(BloodLanguage.language)
  private val languages = scala.collection.mutable.LinkedHashMap.empty[String, MonacoLanguage]

  /** `language` in every editor there is and every one made later: coloured, commented, indented and its brackets closed
    * as it says, wherever its id is an editor's language. One registered again under an id takes the place of the one
    * before; "blood" is EveryUI's own (`BloodLanguage`), there without registering it. The disposable takes it away
    * (EveryUI's own coming back): its text is plain then, though Monaco keeps the name.
    *
    * It fails where Monaco does not take the tokenizer, saying why.
    * {{{
    *   MonacoLanguages.registerLanguage(MonacoLanguage("ini", List(".ini"), MonacoLanguage.monarch(
    *     """{ "tokenizer": { "root": [["^\\[.*\\]$", "type"], ["^\\s*[;#].*$", "comment"], ["^[^=]+(?==)", "keyword"]] } }"""),
    *     MonacoLanguageConfiguration(lineComment = Some(";"))))
    * }}} */
  def registerLanguage(language: MonacoLanguage): Future[MonacoDisposable] = {
    import Monaco.uiThread
    languages(language.id) = language
    everywhere("languages.register", language.toJson).map { _ =>
      new MonacoDisposable(() =>
        if (languages.get(language.id).exists(_ eq language)) {
          languages.remove(language.id)
          builtIn.find(_.id == language.id) match {
            case Some(own) => everywhere("languages.register", own.toJson)
            case None => everywhere("languages.unregister", obj("languageId" -> str(language.id)))
          }
        }
        else Future.unit)
    }
  }

  private def everywhere(method: String, args: Json): Future[Unit] = {
    import Monaco.uiThread
    Future.sequence(Monaco.live.map(_.call(method, args))).map(_ => ())
  }

  // the languages given to a Monaco that loads: one it does not take is logged, and the editor there all the same
  private def replayLanguages(bridge: MonacoBridge): List[Future[Json]] = {
    import Monaco.uiThread
    (builtIn.filterNot(l => languages.contains(l.id)) ++ languages.values).map { language =>
      bridge.send("languages.register", language.toJson, Monaco.callTimeout).recover { case t: Throwable =>
        Platform.log("[monaco] language " + language.id + " not taken: " + t.getMessage)
        Null
      }
    }
  }

  def registerCompletionProvider(languageId: String, provider: MonacoCompletionProvider): Future[MonacoDisposable] =
    register(languageId, "languages.registerCompletionProvider",
      obj("triggerCharacters" -> arr(provider.triggerCharacters.map(c => str(c))*),
        "resolves" -> bool(provider.resolveCompletionItem.nonEmpty)), (_, _, payload, p) => {
        import Monaco.uiThread
        val context = payload.get("context").getOrElse(obj())
        val params = MonacoCompletionParams(p.uri, p.languageId, p.value, p.position, MonacoCompletionContext(
          MonacoCompletionTriggerKind.fromWire(Wire.int(context, "triggerKind")),
          context.get("triggerCharacter").filter(_.isStr).map(_.asString)), p.token)
        provider.provideCompletionItems(params).map(list =>
          obj("suggestions" -> arr(list.suggestions.map(_.toJson)*), "incomplete" -> bool(list.incomplete)))
      }, (_, _, payload, token) => {
        import Monaco.uiThread
        // a suggestion the selection landed on, as it was given: filled in by the provider, or as it was
        val item = MonacoCompletionItem.fromJson(payload.get("item").getOrElse(obj()))
        provider.resolveCompletionItem match {
          case Some(resolve) => resolve(item, token).map(_.toJson)
          case None => Future.successful(item.toJson)
        }
      })

  /** `handler` run with the command's arguments whenever command `id` runs: a suggestion's or a code action's
    * `MonacoCommand`, or a keybinding's. Global as providers are, and given to every Monaco there is and every one made
    * later. A second handler for the same id replaces the first. */
  def registerCommand(id: String)(handler: List[Json] => Unit): Future[MonacoDisposable] = {
    import Monaco.uiThread
    commands(id) = handler
    Future.sequence(Monaco.live.map(_.call("commands.register", obj("commandId" -> str(id))))).map { _ =>
      new MonacoDisposable(() => {
        if (commands.get(id).exists(_ eq handler)) {
          commands.remove(id)
          Future.sequence(Monaco.live.map(_.call("commands.unregister", obj("commandId" -> str(id))))).map(_ => ())
        }
        else Future.unit
      })
    }
  }

  /** `command` run here if it is the app's (registerCommand): whether it was. */
  private[monaco] def runCommand(command: MonacoCommand): Boolean = commands.get(command.id) match {
    case Some(handler) =>
      try handler(command.arguments) catch {
        case t: Throwable => Platform.log("[monaco] command " + command.id + " failed: " + t.getMessage)
      }
      true
    case None => false
  }

  /** The guest running one of the app's commands (`command.invoked`). */
  private[monaco] def invoked(payload: Json): Unit =
    runCommand(MonacoCommand(Wire.string(payload, "commandId"), "",
      payload.get("arguments").filter(_.isArr).map(_.asVector.toList).getOrElse(Nil)))

  /** The guest no longer waiting for a request (`language.cancel`): its token cancelled. */
  private[monaco] def cancel(bridge: MonacoBridge, payload: Json): Unit =
    asking.remove(bridge -> Wire.string(payload, "requestId")).foreach(_.cancel())

  def registerHoverProvider(languageId: String, provider: MonacoHoverProvider): Future[MonacoDisposable] =
    register(languageId, "languages.registerHoverProvider", obj(), (_, _, _, p) => {
      import Monaco.uiThread
      provider.provideHover(p).map(_.map(_.toJson).getOrElse(Null))
    })

  def registerSignatureHelpProvider(languageId: String, provider: MonacoSignatureHelpProvider): Future[MonacoDisposable] =
    register(languageId, "languages.registerSignatureHelpProvider",
      obj("triggerCharacters" -> arr(provider.triggerCharacters.map(c => str(c))*),
        "retriggerCharacters" -> arr(provider.retriggerCharacters.map(c => str(c))*)), (_, _, payload, p) => {
        import Monaco.uiThread
        val context = payload.get("context").getOrElse(obj())
        val params = MonacoSignatureHelpParams(p.uri, p.languageId, p.value, p.position, MonacoSignatureHelpContext(
          MonacoSignatureHelpTriggerKind.fromWire(Wire.int(context, "triggerKind")),
          context.get("triggerCharacter").filter(_.isStr).map(_.asString), Wire.bool(context, "isRetrigger")), p.token)
        provider.provideSignatureHelp(params).map(_.map(_.toJson).getOrElse(Null))
      })

  def registerDefinitionProvider(languageId: String, provider: MonacoDefinitionProvider): Future[MonacoDisposable] =
    register(languageId, "languages.registerDefinitionProvider", obj(), (_, _, _, p) => {
      import Monaco.uiThread
      provider.provideDefinition(p).map(list => if (list.isEmpty) Null else arr(list.map(_.toJson)*))
    })

  def registerReferenceProvider(languageId: String, provider: MonacoReferenceProvider): Future[MonacoDisposable] =
    register(languageId, "languages.registerReferenceProvider", obj(), (_, _, payload, p) => {
      import Monaco.uiThread
      val context = payload.get("context").getOrElse(obj())
      provider.provideReferences(MonacoReferenceParams(p.uri, p.languageId, p.value, p.position,
        Wire.bool(context, "includeDeclaration"), p.token)).map(list => arr(list.map(_.toJson)*))
    })

  /** `displayName` names the provider in the outline where more than one gives symbols. */
  def registerDocumentSymbolProvider(languageId: String, provider: MonacoDocumentSymbolProvider,
                                     displayName: String = ""): Future[MonacoDisposable] =
    register(languageId, "languages.registerDocumentSymbolProvider",
      if (displayName.isEmpty) obj() else obj("displayName" -> str(displayName)), (_, _, _, p) => {
        import Monaco.uiThread
        provider.provideDocumentSymbols(p).map(list => arr(list.map(_.toJson)*))
      })

  /** Quick fixes and refactorings (MonacoCodeActionProvider), shown by the lightbulb and opened by Alt+Enter, Ctrl+. or a
    * tap on the lightbulb. A chosen action is resolved if it came without its edit, its edit applied across its files
    * (MonacoWorkspace), and then its command run: the app's own here (registerCommand), Monaco's in the editor. */
  def registerCodeActionProvider(languageId: String, provider: MonacoCodeActionProvider): Future[MonacoDisposable] =
    register(languageId, "languages.registerCodeActionProvider",
      obj("kinds" -> arr(provider.providedCodeActionKinds.map(k => str(k))*)), (_, _, payload, p) => {
        import Monaco.uiThread
        val params = MonacoCodeActionParams(p.uri, p.languageId, p.value,
          payload.get("range").filter(_.isObj).map(_.as[MonacoRange]).getOrElse(MonacoRange.collapsed(p.position)),
          payload.get("markers").filter(_.isArr).map(_.asVector.toList.map(MonacoMarker.fromJson)).getOrElse(Nil),
          MonacoCodeActionTriggerKind.fromWire(Wire.int(payload, "trigger")),
          payload.get("only").filter(_.isStr).map(_.asString), p.token)
        provider.provideCodeActions(params).map(list => arr(list.map(_.toJson)*))
      }, (bridge, _, payload, token) => {
        import Monaco.uiThread
        val chosen = MonacoCodeAction.fromJson(payload.get("action").getOrElse(obj()))
        val resolved = (chosen.edit, provider.resolveCodeAction) match {
          case (None, Some(resolve)) => resolve(chosen, token)
          case _ => Future.successful(chosen)
        }
        resolved.flatMap { action =>
          val applied = action.edit match {
            case Some(edit) => MonacoWorkspace.applying(edit, Some(bridge))
            case None => Future.successful(MonacoWorkspaceEditResult())
          }
          applied.map { result =>
            if (!result.applied) obj("failed" -> arr(result.failed.map(u => str(u))*))
            else action.command match {
              // the app's own run here; Monaco's in the editor the action was chosen in
              case Some(command) if !runCommand(command) => obj("command" -> command.toJson)
              case _ => obj()
            }
          }
        }
      })

  /** Lines of the app's own above the text (MonacoCodeLensProvider): a test's "Run | Debug", a definition's usages. Shown
    * where the editor's `codeLens` option is on, as it is unless turned off. */
  def registerCodeLensProvider(languageId: String, provider: MonacoCodeLensProvider): Future[MonacoDisposable] = {
    import Monaco.uiThread
    val resolves = provider.resolveCodeLens.nonEmpty
    val registered = register(languageId, "languages.registerCodeLensProvider", obj("resolves" -> bool(resolves)),
      (_, _, _, p) => provider.provideCodeLenses(MonacoCodeLensParams(p.uri, p.languageId, p.value, p.token)).map(list =>
        // one with nothing to say, now or later, is none
        arr(list.filter(l => resolves || l.title.nonEmpty).map(_.toJson)*)),
      (_, _, payload, token) => {
        val lens = MonacoCodeLens.fromJson(payload.get("lens").getOrElse(obj()))
        provider.resolveCodeLens match {
          case Some(resolve) => resolve(lens, token).map(_.toJson)
          case None => Future.successful(lens.toJson)
        }
      })
    val id = next
    lenses(id) = provider
    val again = provider.changed.attach(_ =>
      Monaco.live.foreach(_.call("languages.codeLensesChanged", obj("providerId" -> num(id)))))
    registered.map(d => new MonacoDisposable(() => {
      lenses.remove(id)
      provider.changed.reactions -= again
      d.dispose()
    }))
  }

  // the code lens providers, by the id each is registered under
  private val lenses = scala.collection.mutable.Map.empty[Int, MonacoCodeLensProvider]

  /** The guest saying a code lens was pressed (`codeLens.pressed`): its provider told. */
  private[monaco] def lensPressed(bridge: MonacoBridge, payload: Json): Unit =
    lenses.get(Wire.int(payload, "providerId")).foreach { provider =>
      val controller = bridge.controllers.get(Wire.string(payload, "editorId"))
      try provider.pressed(MonacoCodeLensPress(MonacoCodeLens.fromJson(payload.get("lens").getOrElse(obj())),
        Wire.string(payload, "uri"), controller, controller.flatMap(_.place(payload)))) catch {
        case t: Throwable => Platform.log("[monaco] a code lens failed: " + t.getMessage)
      }
    }

  /** Rename symbol (MonacoRenameProvider): the edits it answers applied across their files (MonacoWorkspace), open
    * files as one undo step each; a file that could not take its edits is named in the message Monaco shows. */
  def registerRenameProvider(languageId: String, provider: MonacoRenameProvider): Future[MonacoDisposable] =
    register(languageId, "languages.registerRenameProvider", obj("prepares" -> bool(provider.prepareRename.nonEmpty)),
      (bridge, kind, payload, p) => {
        import Monaco.uiThread
        if (kind == "language.renameLocation.request") {
          provider.prepareRename match {
            case Some(prepare) => prepare(p).map {
              case Right(location) => obj("range" -> location.range.json, "text" -> str(location.text))
              case Left(reason) => obj("rejectReason" -> str(reason))
            }
            case None => Future.successful(Null)
          }
        }
        else provider.provideRenameEdits(MonacoRenameParams(p.uri, p.languageId, p.value, p.position,
          Wire.string(payload, "newName"), p.token)).flatMap {
          // Monaco no longer waiting (the rename box closed): nothing is changed
          case Some(edit) if !p.token.isCancellationRequested => MonacoWorkspace.applying(edit, Some(bridge)).map { result =>
            if (result.applied) obj("changed" -> arr(result.changed.map(u => str(u))*))
            else obj("rejectReason" -> str("Not renamed in " + result.failed.mkString(", ")))
          }
          case _ => Future.successful(Null)
        }
      })

  /** Format Document (`editor.action.formatDocument`): the edits that format the whole document, made as one undo step. */
  def registerDocumentFormattingEditProvider(languageId: String, provider: MonacoFormattingProvider): Future[MonacoDisposable] =
    formatting(languageId, "languages.registerDocumentFormattingEditProvider", provider)

  /** Format Selection (`editor.action.formatSelection`): the edits that format a range of the document. */
  def registerDocumentRangeFormattingEditProvider(languageId: String, provider: MonacoFormattingProvider): Future[MonacoDisposable] =
    formatting(languageId, "languages.registerDocumentRangeFormattingEditProvider", provider)

  private def formatting(languageId: String, method: String, provider: MonacoFormattingProvider): Future[MonacoDisposable] =
    register(languageId, method, obj(), (_, _, payload, p) => {
      import Monaco.uiThread
      provider.provideFormattingEdits(MonacoFormattingParams(p.uri, p.languageId, p.value,
        payload.get("range").filter(_.isObj).map(_.as[MonacoRange]), Wire.int(payload, "tabSize"),
        Wire.bool(payload, "insertSpaces"), p.token)).map(MonacoTextEdit.json)
    })

  /** Go to Implementations (`editor.action.goToImplementation`, Ctrl+F12). */
  def registerImplementationProvider(languageId: String, provider: MonacoLocationProvider): Future[MonacoDisposable] =
    locations(languageId, "languages.registerImplementationProvider", provider)

  /** Go to Type Definition (`editor.action.goToTypeDefinition`). */
  def registerTypeDefinitionProvider(languageId: String, provider: MonacoLocationProvider): Future[MonacoDisposable] =
    locations(languageId, "languages.registerTypeDefinitionProvider", provider)

  /** Go to Declaration (`editor.action.revealDeclaration`). */
  def registerDeclarationProvider(languageId: String, provider: MonacoLocationProvider): Future[MonacoDisposable] =
    locations(languageId, "languages.registerDeclarationProvider", provider)

  private def locations(languageId: String, method: String, provider: MonacoLocationProvider): Future[MonacoDisposable] =
    register(languageId, method, obj(), (_, _, _, p) => {
      import Monaco.uiThread
      provider.provideLocations(p).map(list => if (list.isEmpty) Null else arr(list.map(_.toJson)*))
    })

  private var openers: List[(Int, (String, Option[MonacoRange]) => Boolean)] = Nil
  private var resolver: Option[String => Future[Option[MonacoModelSource]]] = None

  /** Go to definition, or a peek's "open", into a file no editor shows: `handler` is asked with its uri and the range
    * to show, and opens it the app's own way (a tab of its own, revealing the range), saying whether it did. Handlers
    * are asked newest first; the editor's own `MonacoController.onOpenLocation` after them. With none taking it,
    * Monaco does what it does by itself (nothing, for a file its editor does not show). */
  def registerEditorOpener(handler: (String, Option[MonacoRange]) => Boolean): Future[MonacoDisposable] = {
    next += 1
    val id = next
    openers = (id -> handler) :: openers
    Future.successful(new MonacoDisposable(() => {
      openers = openers.filterNot(_._1 == id)
      Future.unit
    }))
  }

  /** Another file's text for a model Monaco needs and has not got: the lines a peek shows of a definition or a
    * reference in another file, and the file go to definition goes to. `resolver` is asked by the file's uri, and
    * gives its text and language, or none. Models made this way are kept, the oldest no editor shows let go past
    * twenty. One resolver: a second replaces the first. */
  def registerModelResolver(resolver: String => Future[Option[MonacoModelSource]]): Future[MonacoDisposable] = {
    import Monaco.uiThread
    this.resolver = Some(resolver)
    Future.sequence(Monaco.live.map(_.call("models.setResolver", obj("enabled" -> bool(true))))).map { _ =>
      new MonacoDisposable(() => {
        if (this.resolver.contains(resolver)) this.resolver = None
        Future.sequence(Monaco.live.map(_.call("models.setResolver", obj("enabled" -> bool(this.resolver.nonEmpty))))).map(_ => ())
      })
    }
  }

  /** The guest asking for a file's model (a resolver's answer, or none). */
  private[monaco] def resolve(bridge: MonacoBridge, payload: Json): Unit = {
    import Monaco.uiThread
    val requestId = Wire.string(payload, "requestId")
    val asked = resolver.map(r => r(Wire.string(payload, "uri"))).getOrElse(Future.successful(None))
    asked.onComplete { result =>
      val source = result.toOption.flatten
      bridge.call("languages.respond", obj("requestId" -> str(requestId),
        "result" -> source.map(s => obj("text" -> str(s.text), "language" -> (if (s.language.isEmpty) Null else str(s.language)))).getOrElse(Null)))
    }
  }

  /** The guest asking to open another file: the openers, newest first, then the editor's own controller. */
  private[monaco] def open(bridge: MonacoBridge, payload: Json): Unit = {
    val uri = Wire.string(payload, "uri")
    val range = payload.get("range").filter(_.isObj).map(_.as[MonacoRange])
    val handled = openers.exists { case (_, handler) =>
      try handler(uri, range) catch {
        case t: Throwable =>
          Platform.log("[monaco] an editor opener failed: " + t.getMessage)
          false
      }
    } || bridge.controllers.get(Wire.string(payload, "editorId")).exists(_.opened(MonacoLocation(uri,
      range.getOrElse(MonacoRange(1, 1, 1, 1)))))
    bridge.call("languages.respond", obj("requestId" -> str(Wire.string(payload, "requestId")), "result" -> bool(handled)))
  }

  private def register(languageId: String, method: String, args: Json,
                       answer: (MonacoBridge, String, Json, MonacoProviderParams) => Future[Json],
                       plain: (MonacoBridge, String, Json, MonacoCancellationToken) => Future[Json] =
                         (_, _, _, _) => Future.successful(Null)): Future[MonacoDisposable] = {
    import Monaco.uiThread
    next += 1
    val id = next
    val entry = Entry(languageId, method, args, answer, plain)
    entries(id) = entry
    Future.sequence(Monaco.live.map(b => b.call(method, registration(id, entry)))).map { _ =>
      new MonacoDisposable(() => {
        entries.remove(id)
        Future.sequence(Monaco.live.map(_.call("languages.unregisterProvider", obj("providerId" -> num(id))))).map(_ => ())
      })
    }
  }

  private def registration(id: Int, entry: Entry): Json =
    Wire.merge(entry.args, obj("providerId" -> num(id), "languageId" -> str(entry.languageId)))

  /** What a copy of Monaco that has just loaded is given first. */
  private[monaco] def replay(bridge: MonacoBridge): List[Future[Json]] =
    replayLanguages(bridge) ++ entries.toList.map { case (id, entry) => bridge.send(entry.method, registration(id, entry), Monaco.callTimeout) } ++
      commands.keys.toList.map(id => bridge.send("commands.register", obj("commandId" -> str(id)), Monaco.callTimeout)) ++
      resolver.toList.map(_ => bridge.send("models.setResolver", obj("enabled" -> bool(true)), Monaco.callTimeout))

  // requests about no model or position: a suggestion to resolve, a code action to apply
  private def plain(kind: String): Boolean = kind.endsWith(".resolve.request") || kind.endsWith(".apply.request")

  /** Monaco asking a provider: the answer, or the failure, sent back (`languages.respond`). A provider gone since
    * answers nothing, so Monaco is not left waiting. Its token is cancelled should Monaco stop waiting first. */
  private[monaco] def answer(bridge: MonacoBridge, kind: String, payload: Json): Unit = {
    import Monaco.uiThread
    val requestId = Wire.string(payload, "requestId")
    val uri = Wire.string(payload, "uri")
    val version = Wire.int(payload, "versionId")
    def respond(result: Json, error: Option[String]): Unit =
      bridge.call("languages.respond", obj("requestId" -> str(requestId), "result" -> result,
        "error" -> error.map(e => str(e)).getOrElse(Null)))
    entries.get(Wire.int(payload, "providerId")) match {
      case None => respond(Null, None)
      case Some(entry) =>
        val token = new MonacoCancellationToken
        asking(bridge -> requestId) = token
        val answered: Future[Json] =
          if (plain(kind)) Future.unit.flatMap(_ => entry.plain(bridge, kind, payload, token))
          else {
            val text: Future[String] = bridge.texts.get(uri).filter(_.versionId == version) match {
              case Some(mirror) => Future.successful(mirror.value)
              case None => bridge.call("models.getValue", obj("uri" -> str(uri))).map(j => Wire.string(j, "value"))
            }
            text.flatMap { value =>
              val params = MonacoProviderParams(uri, Wire.string(payload, "languageId"), value,
                MonacoPosition(Wire.int(payload, "line"), Wire.int(payload, "column")), token)
              entry.answer(bridge, kind, payload, params)
            }
          }
        answered.onComplete { result =>
          asking.remove(bridge -> requestId)
          result.failed.foreach(t => Platform.log("[monaco] " + kind + " failed: " + t.getMessage))
          respond(result.getOrElse(Null), result.failed.toOption.map(t => String.valueOf(t.getMessage)))
        }
    }
  }
}

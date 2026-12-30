// A check of everyui-monaco's bridge (monaco/assets/bridge/monaco_bridge.js) in Node, with no browser and no Monaco:
// the bridge is loaded into a context of its own with a stand-in window, embed channel and monaco.languages that
// keeps each provider registered, and each provider is then asked as Monaco would ask it. A request the app never
// answers (after providerTimeoutMs) and one it answers with an error must each come back as nothing, as Monaco takes
// it (no hover, no suggestions, no locations), with a warning in the console, never a rejected promise, which Monaco
// throws into the page as an error nothing caught. A request answered comes back as before.
//
// Then what an IDE needs of it: suggestions as Monaco takes them (label parts, the word's insert and replace ranges,
// auto-imports, tags, commands) and resolved with the app's own item; Monaco's cancellation answered at once and told to
// the app; the app's commands; word-based suggestions by language; code actions handed back to the app as they are
// chosen; rename prepared and its edits left to the app; formatting; implementations, type definitions and
// declarations; and a file's part of a workspace edit made whole or not at all.
//
//   node tools/monaco-bridge-check.js [bridge.js]   (exits 1, saying what failed, where one does not)
'use strict';
const fs = require('fs');
const path = require('path');
const vm = require('vm');

const source = fs.readFileSync(process.argv[2] ||
  path.join(__dirname, '..', 'monaco', 'assets', 'bridge', 'monaco_bridge.js'), 'utf8');
const sent = [];
const warned = [];
const providers = {};
const commands = {};
const grammar = { gone: 0 };
const unhandled = [];
process.on('unhandledRejection', err => unhandled.push(String(err && err.message || err)));

const register = kind => (languageId, p) => { providers[kind] = p; return { dispose() {} }; };
class Position {
  constructor(l, c) { this.lineNumber = l; this.column = c; }
  isBefore(o) { return this.lineNumber < o.lineNumber || (this.lineNumber === o.lineNumber && this.column < o.column); }
}
class Range {
  constructor(a, b, c, d) { Object.assign(this, { a, b, c, d, startLineNumber: a, startColumn: b, endLineNumber: c, endColumn: d }); }
  getStartPosition() { return new Position(this.a, this.b); }
  getEndPosition() { return new Position(this.c, this.d); }
  static lift(r) { return new Range(r.startLineNumber, r.startColumn, r.endLineNumber, r.endColumn); }
  static equalsRange(x, y) {
    return x.startLineNumber === y.startLineNumber && x.startColumn === y.startColumn && x.endLineNumber === y.endLineNumber &&
      x.endColumn === y.endColumn;
  }
  static compareRangesUsingStarts(x, y) { return x.startLineNumber - y.startLineNumber || x.startColumn - y.startColumn; }
}
const monaco = {
  Range,
  Uri: { parse: s => ({ toString: () => s }) },
  KeyCode: new Proxy({}, { get: () => 1 }), KeyMod: new Proxy({}, { get: () => 1 }),
  editor: { getModel: () => null, registerEditorOpener() {},
            registerCommand: (id, fn) => { commands[id] = fn; return { dispose() { delete commands[id]; } }; } },
  languages: {
    register: named => { grammar.named = named; },
    setMonarchTokensProvider: (id, tokens) => { grammar.tokens = tokens; return { dispose() { grammar.gone++; } }; },
    setLanguageConfiguration: (id, c) => { grammar.configuration = c; return { dispose() { grammar.gone++; } }; },
    registerCompletionItemProvider: register('completion'), registerHoverProvider: register('hover'),
    registerSignatureHelpProvider: register('signatureHelp'), registerDefinitionProvider: register('definition'),
    registerReferenceProvider: register('references'), registerDocumentSymbolProvider: register('documentSymbols'),
    registerCodeActionProvider: (languageId, p, metadata) => {
      providers.codeAction = p;
      providers.codeActionKinds = metadata && metadata.providedCodeActionKinds || [];
      return { dispose() {} };
    },
    registerRenameProvider: register('rename'), registerDocumentFormattingEditProvider: register('formatting'),
    registerDocumentRangeFormattingEditProvider: register('rangeFormatting'),
    registerImplementationProvider: register('implementation'), registerTypeDefinitionProvider: register('typeDefinition'),
    registerDeclarationProvider: register('declaration'), registerCodeLensProvider: register('codeLens')
  }
};
const window = {
  everyuiEmbed: {
    hosted: false, container: () => ({}),
    channel: () => ({ send: text => sent.push(JSON.parse(text)), onMessage() {} })
  },
  addEventListener() {}
};
window.monaco = monaco;
const context = vm.createContext({
  window, monaco, document: { currentScript: null }, navigator: {}, setTimeout, clearTimeout, Promise, URL, Proxy,
  MutationObserver: class { observe() {} disconnect() {} },
  console: { log() {}, error: (...a) => warned.push(a.join(' ')), warn: (...a) => warned.push(a.join(' ')) }
});
vm.runInContext(source, context);
const bridge = window.monacoBridge;
bridge.providerTimeoutMs = 30;

const model = { uri: { toString: () => 'file:///a.scala' }, getLanguageId: () => 'scala', getVersionId: () => 1,
                getWordUntilPosition: () => ({ startColumn: 1, endColumn: 1 }) };
const position = { lineNumber: 1, column: 1 };
const asks = {
  completion: p => p.provideCompletionItems(model, position, { triggerKind: 0 }),
  hover: p => p.provideHover(model, position),
  signatureHelp: p => p.provideSignatureHelp(model, position, null, { triggerKind: 1 }),
  definition: p => p.provideDefinition(model, position),
  references: p => p.provideReferences(model, position, { includeDeclaration: true }),
  documentSymbols: p => p.provideDocumentSymbols(model)
};
// what each takes for nothing
const nothing = {
  completion: r => r && Array.isArray(r.suggestions) && r.suggestions.length === 0,
  hover: r => r === null, signatureHelp: r => r === null, definition: r => r === null,
  references: r => Array.isArray(r) && r.length === 0, documentSymbols: r => Array.isArray(r) && r.length === 0
};
const kinds = { completion: 'CompletionProvider', hover: 'HoverProvider', signatureHelp: 'SignatureHelpProvider',
                definition: 'DefinitionProvider', references: 'ReferenceProvider',
                documentSymbols: 'DocumentSymbolProvider' };

const failures = [];
const check = (what, ok) => { if (!ok) failures.push(what); };

(async () => {
  for (const kind of Object.keys(kinds)) {
    bridge.invoke('languages.register' + kinds[kind], { providerId: 'p-' + kind, languageId: 'scala' });
    check(kind + ' registered', !!providers[kind]);
    // never answered
    warned.length = 0;
    const timedOut = await asks[kind](providers[kind]).then(r => ({ r }), e => ({ e }));
    check(kind + ' timed out as nothing, not rejected (' + (timedOut.e && timedOut.e.message) + ')', !timedOut.e);
    check(kind + ' timed out as nothing (' + JSON.stringify(timedOut.r) + ')',
          !timedOut.e && nothing[kind](timedOut.r));
    check(kind + ' timeout warned', warned.some(w => w.includes('timed out after 30ms') && w.includes('nothing')));
    // answered with an error
    warned.length = 0;
    const failing = asks[kind](providers[kind]).then(r => ({ r }), e => ({ e }));
    bridge.invoke('languages.respond',
                  { requestId: sent[sent.length - 1].payload.requestId, error: 'the server fell over' });
    const failed = await failing;
    check(kind + ' error as nothing, not rejected', !failed.e && nothing[kind](failed.r));
    check(kind + ' error warned', warned.some(w => w.includes('the server fell over')));
  }
  // an answer still comes back as one
  const hovering = asks.hover(providers.hover);
  bridge.invoke('languages.respond', { requestId: sent[sent.length - 1].payload.requestId,
                                       result: { contents: [{ value: 'Int' }] } });
  const hover = await hovering;
  check('hover answered', hover && hover.contents[0].value === 'Int');

  // ---- suggestions as an IDE needs them ----
  const last = () => sent[sent.length - 1];
  bridge.invoke('languages.registerCompletionProvider', { providerId: 'p-items', languageId: 'scala', resolves: true });
  const items = providers.completion;
  check('a provider that resolves has resolveCompletionItem', typeof items.resolveCompletionItem === 'function');
  const word = Object.assign({}, model, { getWordUntilPosition: () => ({ startColumn: 3, endColumn: 6 }),
                                          getWordAtPosition: () => ({ startColumn: 3, endColumn: 9 }) });
  const listing = items.provideCompletionItems(word, { lineNumber: 2, column: 6 }, { triggerKind: 0 }, null);
  const at = (l, c) => ({ startLine: l, startColumn: c, endLine: l, endColumn: c });
  bridge.invoke('languages.respond', { requestId: last().payload.requestId, result: { suggestions: [
    { label: 'Future', kind: 5, insertText: 'Future', labelDetail: '[T]', labelDescription: 'scala.concurrent', data: 'd1',
      additionalTextEdits: [{ range: at(1, 1), text: 'import scala.concurrent.Future\n' }], tags: [1],
      command: { id: 'editor.action.triggerParameterHints', title: '', arguments: [] } },
    { label: 'plain', kind: 4, insertText: 'plain', range: { startLine: 2, startColumn: 4, endLine: 2, endColumn: 6 } },
    { label: 'replacing', kind: 4, insertText: 'r', replaceRange: { startLine: 2, startColumn: 3, endLine: 2, endColumn: 12 } }
  ] } });
  const [f, p, r] = (await listing).suggestions;
  check('label with its parts', f.label.label === 'Future' && f.label.detail === '[T]' && f.label.description === 'scala.concurrent');
  check('default ranges: the word until the caret inserted, the word at it replaced',
        f.range.insert.d === 6 && f.range.replace.d === 9 && f.range.insert.b === 3 && f.range.replace.b === 3);
  check('auto-import as an edit', f.additionalTextEdits.length === 1 && f.additionalTextEdits[0].range.startLineNumber === 1 &&
        f.additionalTextEdits[0].text === 'import scala.concurrent.Future\n');
  check('tags and command', f.tags[0] === 1 && f.command.id === 'editor.action.triggerParameterHints');
  check("the app's own item kept", f.__everyui && f.__everyui.data === 'd1');
  check('a plain label and one range as before', p.label === 'plain' && p.range.startColumn === 4 && p.range.endColumn === 6);
  check('a replace range given, the insert range the default',
        r.range.insert.d === 6 && r.range.replace.endColumn === 12);
  const resolving = items.resolveCompletionItem(f, null);
  const resolveAsked = last();
  check('resolve asked with the item as the app gave it', resolveAsked.type === 'language.completion.resolve.request' &&
        resolveAsked.payload.item.data === 'd1' && resolveAsked.payload.providerId === 'p-items');
  bridge.invoke('languages.respond', { requestId: resolveAsked.payload.requestId,
                                       result: Object.assign({}, f.__everyui, { documentation: { value: 'docs' } }) });
  const resolved = await resolving;
  check('resolved: what it filled in, not its label or range', resolved && resolved.documentation.value === 'docs' &&
        resolved.label === undefined && resolved.range === undefined && resolved.__everyui.data === 'd1');
  bridge.invoke('languages.registerCompletionProvider', { providerId: 'p-plain', languageId: 'scala' });
  check('a provider that does not resolve has no resolveCompletionItem', providers.completion.resolveCompletionItem === undefined);

  // ---- Monaco's cancellation ----
  let cancelIt = null;
  const token = { isCancellationRequested: false,
                  onCancellationRequested: f => { cancelIt = f; return { dispose() {} }; } };
  const hovered = providers.hover.provideHover(model, position, token);
  const hoverId = last().payload.requestId;
  cancelIt();
  check('cancelled: answered as nothing at once', (await hovered) === null);
  check('cancelled: the app told', sent.some(m => m.type === 'language.cancel' && m.payload.requestId === hoverId));
  bridge.invoke('languages.respond', { requestId: hoverId, result: { contents: [{ value: 'late' }] } });
  const before = sent.length;
  const gone = await providers.hover.provideHover(model, position,
    { isCancellationRequested: true, onCancellationRequested() { return { dispose() {} }; } });
  check('cancelled before it is asked: never asked', gone === null && sent.length === before);

  // ---- the app's commands ----
  bridge.invoke('commands.register', { commandId: 'app.imported' });
  commands['app.imported'](null, 'Future', 2);
  check('a command run is told to the app with its arguments', last().type === 'command.invoked' &&
        last().payload.commandId === 'app.imported' && last().payload.arguments.join() === 'Future,2');

  // ---- word-based suggestions by language ----
  const updates = [];
  const triggered = [];
  let made = null;
  const listeners = {};
  let language = 'scala';
  const shownModel = Object.assign({}, model, { getLanguageId: () => language, getValue: () => '', getEOL: () => '\n' });
  monaco.editor.create = (container, options) => {
    made = options;
    const own = { getModel: () => shownModel, updateOptions: o => updates.push(o), layout() {},
                  trigger: (source, id) => triggered.push(id),
                  getDomNode: () => ({}), getContainerDomNode: () => ({}) };
    return new Proxy(own, { get: (t, k) => k in t ? t[k] : String(k).startsWith('on') ?
      (fn => { (listeners[k] = listeners[k] || []).push(fn); return { dispose() {} }; }) : () => null });
  };
  const editor = bridge.invoke('editor.create', { containerId: 'c', options: { wordBasedSuggestions: 'currentDocument',
                                                  wordBasedSuggestionsByLanguage: { scala: 'off' } } });
  check('by language taken out of what Monaco is given', made && !('wordBasedSuggestionsByLanguage' in made) &&
        !('wordBasedSuggestions' in made));
  check("the model's language's mode set", updates.length === 1 && updates[0].wordBasedSuggestions === 'off');
  language = 'markdown';
  listeners.onDidChangeModelLanguage.forEach(fn => fn());
  check("another language: the editor's own mode", updates[updates.length - 1].wordBasedSuggestions === 'currentDocument');
  bridge.invoke('editor.updateOptions', { editorId: editor.editorId, options: { wordBasedSuggestionsByLanguage: { markdown: 'allDocuments' } } });
  check('by language changed: set again', updates[updates.length - 1].wordBasedSuggestions === 'allDocuments');
  language = 'scala';
  listeners.onDidChangeModel.forEach(fn => fn());
  check('another model: its language looked up again', updates[updates.length - 1].wordBasedSuggestions === 'currentDocument');

  // ---- code actions ----
  bridge.invoke('languages.registerCodeActionProvider', { providerId: 7, languageId: 'scala', kinds: ['quickfix'] });
  check('code actions registered with their kinds', providers.codeAction && providers.codeActionKinds.join() === 'quickfix');
  const offering = providers.codeAction.provideCodeActions(model, { startLineNumber: 3, startColumn: 2, endLineNumber: 3, endColumn: 8 }, {
    trigger: 1, only: 'quickfix',
    markers: [{ startLineNumber: 3, startColumn: 2, endLineNumber: 3, endColumn: 8, severity: 8, message: 'not found: Future',
                code: { value: 'E1', target: { toString: () => 'https://example.com/E1' } }, tags: [1] }] }, null);
  const offered = last();
  check('code actions asked with the range, the markers and why', offered.type === 'language.codeAction.request' &&
        offered.payload.range.startLine === 3 && offered.payload.range.endColumn === 8 && offered.payload.trigger === 1 &&
        offered.payload.only === 'quickfix' && offered.payload.markers[0].message === 'not found: Future' &&
        offered.payload.markers[0].code.target === 'https://example.com/E1' && offered.payload.markers[0].severity === 8);
  const fix = { title: 'Import scala.concurrent.Future', kind: 'quickfix', isPreferred: true, data: 'x',
                edit: { 'file:///a.scala': [{ range: at(1, 1), text: 'import scala.concurrent.Future\n' }] },
                command: { id: 'editor.action.formatDocument', title: '', arguments: [] } };
  bridge.invoke('languages.respond', { requestId: offered.payload.requestId, result: [fix] });
  const actions = (await offering).actions;
  check('an action for Monaco: its title, kind and preference, no edit of its own, our command',
        actions.length === 1 && actions[0].title === fix.title && actions[0].kind === 'quickfix' && actions[0].isPreferred &&
        actions[0].edit === undefined && actions[0].command.id === 'everyui.codeAction.apply' &&
        actions[0].command.arguments[0].action.data === 'x' && actions[0].command.arguments[0].providerId === 7);
  check('the apply command registered', typeof commands['everyui.codeAction.apply'] === 'function');
  listeners.onDidFocusEditorText.forEach(fn => fn());
  const applying = commands['everyui.codeAction.apply'](null, actions[0].command.arguments[0]);
  const applyAsked = last();
  check('chosen: the action handed back to the app', applyAsked.type === 'language.codeAction.apply.request' &&
        applyAsked.payload.action.title === fix.title && applyAsked.payload.providerId === 7);
  bridge.invoke('languages.respond', { requestId: applyAsked.payload.requestId, result: { command: fix.command } });
  await applying;
  check("Monaco's command answered run in the editor", triggered.indexOf('editor.action.formatDocument') >= 0);

  // ---- rename ----
  bridge.invoke('languages.registerRenameProvider', { providerId: 8, languageId: 'scala', prepares: true });
  const renames = providers.rename;
  check('rename prepares', typeof renames.resolveRenameLocation === 'function');
  let preparing = renames.resolveRenameLocation(model, position, null);
  check('prepare asked', last().type === 'language.renameLocation.request');
  bridge.invoke('languages.respond', { requestId: last().payload.requestId, result: { rejectReason: 'not a symbol' } });
  check('refused with its reason', (await preparing).rejectReason === 'not a symbol');
  preparing = renames.resolveRenameLocation(model, position, null);
  bridge.invoke('languages.respond', { requestId: last().payload.requestId,
                                       result: { range: { startLine: 1, startColumn: 7, endLine: 1, endColumn: 10 }, text: 'Foo' } });
  const prepared = await preparing;
  check('prepared: the range and text', prepared.range.startColumn === 7 && prepared.text === 'Foo' && !prepared.rejectReason);
  let renaming = renames.provideRenameEdits(model, position, 'Bar', null);
  check('rename asked with the new name', last().type === 'language.rename.request' && last().payload.newName === 'Bar');
  bridge.invoke('languages.respond', { requestId: last().payload.requestId, result: { changed: ['file:///a.scala'] } });
  const renamed = await renaming;
  check('renamed by the app: Monaco given no edits to make', renamed.edits.length === 0 && !renamed.rejectReason);
  renaming = renames.provideRenameEdits(model, position, 'Bar', null);
  bridge.invoke('languages.respond', { requestId: last().payload.requestId, result: { rejectReason: 'Not renamed in file:///b.scala' } });
  check('a file that failed is the reason shown', (await renaming).rejectReason === 'Not renamed in file:///b.scala');

  // ---- formatting ----
  bridge.invoke('languages.registerDocumentFormattingEditProvider', { providerId: 9, languageId: 'scala' });
  const formatting = providers.formatting.provideDocumentFormattingEdits(model, { tabSize: 2, insertSpaces: true }, null);
  check('format asked with the indentation', last().type === 'language.formatting.request' && last().payload.tabSize === 2 &&
        last().payload.insertSpaces === true);
  bridge.invoke('languages.respond', { requestId: last().payload.requestId, result: [{ range: at(2, 1), text: '  ' }] });
  const formatted = await formatting;
  check('format answered as edits', formatted.length === 1 && formatted[0].range.startLineNumber === 2 && formatted[0].text === '  ');
  bridge.invoke('languages.registerDocumentRangeFormattingEditProvider', { providerId: 10, languageId: 'scala' });
  const ranging = providers.rangeFormatting.provideDocumentRangeFormattingEdits(model,
    { startLineNumber: 2, startColumn: 1, endLineNumber: 4, endColumn: 1 }, { tabSize: 4, insertSpaces: false }, null);
  check('range format asked with its range', last().type === 'language.rangeFormatting.request' &&
        last().payload.range.endLine === 4 && last().payload.insertSpaces === false);
  bridge.invoke('languages.respond', { requestId: last().payload.requestId, error: 'formatter fell over' });
  check('a failed format is nothing', (await ranging).length === 0);

  // ---- implementations, type definitions, declarations ----
  for (const [name, kind] of [['Implementation', 'implementation'], ['TypeDefinition', 'typeDefinition'], ['Declaration', 'declaration']]) {
    bridge.invoke('languages.register' + name + 'Provider', { providerId: 'p-' + kind, languageId: 'scala' });
    const jumping = providers[kind]['provide' + name](model, position, null);
    check(kind + ' asked', last().type === 'language.' + kind + '.request');
    bridge.invoke('languages.respond', { requestId: last().payload.requestId,
                                         result: [{ uri: 'file:///b.scala', range: { startLine: 4, startColumn: 3, endLine: 4, endColumn: 9 } }] });
    const found = await jumping;
    check(kind + ' answered as locations', found.length === 1 && found[0].uri.toString() === 'file:///b.scala' &&
          found[0].range.startLineNumber === 4);
  }

  // ---- code lenses ----
  const above = { startLine: 3, startColumn: 1, endLine: 3, endColumn: 1 };
  bridge.invoke('languages.registerCodeLensProvider', { providerId: 21, languageId: 'scala', resolves: false });
  check('a provider that does not resolve has no resolveCodeLens', !providers.codeLens.resolveCodeLens);
  bridge.invoke('languages.registerCodeLensProvider', { providerId: 22, languageId: 'scala', resolves: true });
  const lenses = providers.codeLens;
  let changes = 0;
  const watching = lenses.onDidChange(() => changes++);
  bridge.invoke('languages.codeLensesChanged', { providerId: 22 });
  bridge.invoke('languages.codeLensesChanged', { providerId: 21 });
  watching.dispose();
  bridge.invoke('languages.codeLensesChanged', { providerId: 22 });
  check('told of a change once, and not once let go (' + changes + ')', changes === 1);
  const lensing = lenses.provideCodeLenses(model, null);
  check('code lenses asked', last().type === 'language.codeLens.request' && last().payload.providerId === 22);
  bridge.invoke('languages.respond', { requestId: last().payload.requestId,
                                       result: [{ range: above, title: 'Run', tooltip: 'Run it', data: 'r' }, { range: above, title: '', data: 'u' }] });
  const listed = (await lensing).lenses;
  check('one with a title has its command, one without is left to resolve', listed.length === 2 &&
        listed[0].command.title === 'Run' && listed[0].command.tooltip === 'Run it' && listed[0].range.startLineNumber === 3 &&
        !listed[1].command);
  const resolvingLens = lenses.resolveCodeLens(model, listed[1], null);
  check('a lens resolved by the app', last().type === 'language.codeLens.resolve.request' && last().payload.lens.data === 'u');
  bridge.invoke('languages.respond', { requestId: last().payload.requestId, result: { range: above, title: '3 usages', data: 'u' } });
  check('and shown as it says', (await resolvingLens).command.title === '3 usages');
  commands[listed[0].command.id]({}, ...listed[0].command.arguments);
  check('a press told to the app', last().type === 'codeLens.pressed' && last().payload.providerId === 22 &&
        last().payload.lens.data === 'r' && last().payload.uri === 'file:///a.scala' && last().payload.across === undefined);
  const unanswered = lenses.provideCodeLenses(model, null);
  check('code lenses never answered are none', (await unanswered).lenses.length === 0);

  // ---- a language of the app's ----
  const own = { languageId: 'x', extensions: ['.x'], tokens: { tokenizer: { root: [] } }, configuration: {
    wordPattern: '[a-z]+', indentationRules: { increaseIndentPattern: { pattern: '^IN', flags: 'i' } },
    onEnterRules: [{ beforeText: '^a', action: { indent: 'indent', appendText: '- ' } }],
    folding: { markers: { start: '^b', end: '^e' } }, autoClosingPairs: [['(', ')'], { open: '"', close: '"', notIn: ['string'] }],
    surroundingPairs: [['<', '>']], brackets: [['(', ')']] } };
  bridge.invoke('languages.register', own);
  const configured = grammar.configuration;
  check('a language registered by its id and files, with its tokenizer', grammar.named.id === 'x' &&
        grammar.named.extensions[0] === '.x' && grammar.tokens === own.tokens);
  check('its patterns regular expressions', configured.wordPattern.source === '[a-z]+' && configured.folding.markers.end.source === '^e' &&
        configured.indentationRules.increaseIndentPattern.flags === 'i' && configured.onEnterRules[0].beforeText.source === '^a');
  check('its pairs and what Enter does as Monaco has them', configured.autoClosingPairs[0].close === ')' &&
        configured.autoClosingPairs[1].notIn[0] === 'string' && configured.surroundingPairs[0].open === '<' &&
        configured.brackets[0][1] === ')' && configured.onEnterRules[0].action.indentAction === 1 &&
        configured.onEnterRules[0].action.appendText === '- ');
  bridge.invoke('languages.register', own);
  check('registered again, the one before let go', grammar.gone === 2);
  bridge.invoke('languages.unregister', { languageId: 'x' });
  check('unregistered, let go', grammar.gone === 4);

  // ---- a file's part of a workspace edit ----
  const lines = ['object A {', '  val x = 1', '}'];
  const pushed = [];
  const file = {
    uri: { toString: () => 'file:///w.scala' },
    validateRange: r => {
      const l = Math.max(1, Math.min(lines.length, r.startLineNumber)), e = Math.max(1, Math.min(lines.length, r.endLineNumber));
      return new Range(l, Math.max(1, Math.min(lines[l - 1].length + 1, r.startColumn)), e,
                       Math.max(1, Math.min(lines[e - 1].length + 1, r.endColumn)));
    },
    pushStackElement() { pushed.push('stop'); },
    pushEditOperations(_, edits) { pushed.push(edits); return null; }
  };
  bridge._shared['file:///w.scala'] = { model: file };
  const edit = (l1, c1, l2, c2, text) => ({ range: { startLine: l1, startColumn: c1, endLine: l2, endColumn: c2 }, text });
  let fileMade = bridge.invoke('models.applyTextEdits', { uri: 'file:///w.scala', edits: [edit(2, 7, 2, 8, 'y'), edit(1, 1, 1, 1, '// top\n')] });
  check('a file open: its edits made as one step', fileMade.found && fileMade.applied && pushed.length === 3 &&
        pushed[0] === 'stop' && pushed[1].length === 2 && pushed[2] === 'stop');
  pushed.length = 0;
  fileMade = bridge.invoke('models.applyTextEdits', { uri: 'file:///w.scala', edits: [edit(2, 7, 2, 8, 'y'), edit(2, 1, 2, 40, 'z')] });
  check('a range outside the text: none made', fileMade.found && !fileMade.applied && pushed.length === 0);
  fileMade = bridge.invoke('models.applyTextEdits', { uri: 'file:///w.scala', edits: [edit(2, 3, 2, 8, 'a'), edit(2, 7, 2, 10, 'b')] });
  check('two overlapping: none made', fileMade.found && !fileMade.applied && pushed.length === 0);
  fileMade = bridge.invoke('models.applyTextEdits', { uri: 'file:///elsewhere.scala', edits: [edit(1, 1, 1, 1, 'x')] });
  check('a file not here: not found', !fileMade.found && !fileMade.applied);
  await new Promise(r => setTimeout(r, 10));
  check('no unhandled rejection (' + unhandled.join('; ') + ')', unhandled.length === 0);
  if (failures.length) {
    console.log('FAILED:\n  ' + failures.join('\n  '));
    process.exit(1);
  }
  console.log('monaco bridge: ' + Object.keys(kinds).length + ' providers answer a timeout and an error as nothing, ' +
              'an answer as it was; suggestions, cancellation, commands, word suggestions, code actions, rename, formatting, ' +
              'jumps, code lenses, languages and file edits as Monaco and the app take them');
})();

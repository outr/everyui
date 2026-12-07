// A check of everyui-monaco's bridge (monaco/assets/bridge/monaco_bridge.js) in Node, with no browser and no Monaco:
// the bridge is loaded into a context of its own with a stand-in window, embed channel and monaco.languages that
// keeps each provider registered, and each provider is then asked as Monaco would ask it. A request the app never
// answers (after providerTimeoutMs) and one it answers with an error must each come back as nothing, as Monaco takes
// it (no hover, no suggestions, no locations), with a warning in the console, never a rejected promise, which Monaco
// throws into the page as an error nothing caught. A request answered comes back as before.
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
const unhandled = [];
process.on('unhandledRejection', err => unhandled.push(String(err && err.message || err)));

const register = kind => (languageId, p) => { providers[kind] = p; return { dispose() {} }; };
class Range { constructor(a, b, c, d) { Object.assign(this, { a, b, c, d }); } }
const monaco = {
  Range,
  Uri: { parse: s => ({ toString: () => s }) },
  KeyCode: new Proxy({}, { get: () => 1 }), KeyMod: new Proxy({}, { get: () => 1 }),
  editor: { getModel: () => null, registerEditorOpener() {},
            registerCommand: (id, fn) => { commands[id] = fn; return { dispose() { delete commands[id]; } }; } },
  languages: {
    registerCompletionItemProvider: register('completion'), registerHoverProvider: register('hover'),
    registerSignatureHelpProvider: register('signatureHelp'), registerDefinitionProvider: register('definition'),
    registerReferenceProvider: register('references'), registerDocumentSymbolProvider: register('documentSymbols')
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
  let made = null;
  const listeners = {};
  let language = 'scala';
  const shownModel = Object.assign({}, model, { getLanguageId: () => language, getValue: () => '', getEOL: () => '\n' });
  monaco.editor.create = (container, options) => {
    made = options;
    const own = { getModel: () => shownModel, updateOptions: o => updates.push(o), layout() {},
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
  await new Promise(r => setTimeout(r, 10));
  check('no unhandled rejection (' + unhandled.join('; ') + ')', unhandled.length === 0);
  if (failures.length) {
    console.log('FAILED:\n  ' + failures.join('\n  '));
    process.exit(1);
  }
  console.log('monaco bridge: ' + Object.keys(kinds).length + ' providers answer a timeout and an error as nothing, ' +
              'an answer as it was');
})();

# everyui — design & status

> **Handoff doc.** This project was spun out of work begun in the `sart` repo. Everything needed to
> continue lives here — this file is the source of truth.
>
> **Git:** everyui is a git repository (initialised 2026-09-12, branch
> `master`, no remote yet). Build output is ignored — regenerate Roku channels
> with `<project>/emitRoku` and the web bundle with scala-cli (see "Build / ops
> notes").
>
> **Sart is reference-only (decided 2026-09-12).** everyui owns its Roku
> toolchain — `compiler/`, `compiler-api/`, `roku/runtime/`, the `emitRoku`
> task — and depends on Sart in no way: no plugin, artifact, import or runtime
> name. Sections marked *history* describe work done in the sart repo before
> the extraction; see "Sart extraction".

## Vision

**One lean UI that deploys everywhere.** The original goal of Flutter, but
Flutter is too bloated and its "draw everything ourselves" model is arbitrarily
limiting/broad. We get there by merging:

- **youi**'s reactive UI model (`/home/mhicks/projects/open/youi`, Scala 3,
  Scala.js + DOM, reactive components) — the API and the render seam.
- **A Scala 3 → TASTy compiler** for runtimes with no Scala of their own (Roku).
  everyui's is `compiler/`. It started from Sart's Roku emitter
  (`/home/mhicks/projects/open/sart`), which is now a reference only.

**Flutter is DROPPED as a target.** The legacy Flutter app covers Apple
transitionally.

Naming: **EveryUI** (everyui.com registered 2026-09-13).
`everyui` is the project name (EveryUI, everyui.com; `universal-ui` was the working title until 2026-09-13).

## The "native" principle (settled)

Native = **the platform's own app runtime + a native feel** (Flutter is the
*quality* benchmark, not the mechanism). A VM is fine when it IS the platform
runtime.

| Platform | Native runtime | Notes |
|---|---|---|
| Android / Android TV | JVM/ART lineage | Scala-JVM is the native path — settled |
| Web | JS engine | Scala.js |
| Roku | BrightScript | via everyui's Roku compiler |
| iOS / tvOS | native | Scala Native → UIKit (research; undecided) |
| Desktop | *(none exists)* | → ship a **native binary**, not JVM+JRE |

**Desktop is the outlier**: no platform-standard app runtime exists, so bundling
a JVM ships a *foreign* runtime. Desktop should be a self-contained native
binary. Near-term: **GraalVM native-image / Gluon + JavaFX** (JavaFX already
self-renders like Flutter, mature, one backend, no JRE). Pure **Scala Native +
native UI** is a research item, justified mainly on **macOS** as a byproduct of
the iOS Scala-Native→UIKit work (AppKit sibling). Avoid speculative Win32/GTK
native bindings.

## Render-backend tiers (settled)

The render seam is an abstraction with per-tier backends — a feature, not a
failure. The reactive/component layer is written once; each platform provides a
render backend.

| Tier | Platforms | Backend |
|---|---|---|
| Drawn (apps ARE a rendered surface) | desktop, iOS, macOS, Win, Linux | **Skia** (via Scala Native) |
| Retained-semantic | web | **DOM** (Scala.js) |
| TV retained | Roku | **SceneGraph** |
| Android / ATV | phones, Android TV | **Views** (chosen 2026-09-12; see "AnimationExample on every platform") |

**Skia is explicitly REJECTED for web** (= Flutter Web / CanvasKit): it buys
pixel-consistency but loses the browser's native form semantics — 1Password /
password-manager integration, autofill, IME, **reliable text selection**,
find-in-page, the a11y tree — plus ~1.5–2.5 MB of WASM (contradicts "one lean
UI"). DOM stays web's backend: native-feeling *and* lean there.

Skia-on-Scala-Native is a future **de-risk spike** (like reactify-on-Roku was)
before betting desktop+mobile on it.

## Architecture — the key insight

youi's design is **already inherently multi-backend; it just never got a second
backend.** The chain is:

```
reactify (reactive core)  →  Prop[T](getter, setter)  →  backend node
       Var/Val                 = reactify.Var[T]           (DOM element today)
```

- **`Prop[T](getter, setter) extends reactify.Var[T]`** — a reactive Var that
  writes `setter(v)` on change and reads `getter` on refresh. **Backend-neutral
  already** — nothing in `Prop` knows about the DOM; only *which* getter/setter
  you hand it is DOM-specific. **Zero changes needed.**
- **`Component(val element: html.Element)`** — the ONLY DOM-bound part: it wraps
  a concrete `html.Element`, and its `id`/`classes`/`css = element.style`/`title`
  Props are built on it. `Feature`s (SizeFeature etc.) read/write via
  `parent.css` — and SizeFeature already *parameterizes* its setters, so it's
  half-abstracted already.
- **reactify** is already cross-platform (JS/JVM/Native, no macros) and — PROVEN
  — runs on Roku unmodified, compiled to BrightScript (see below).

**`shared/` uses reactify on every backend.** A hand-rolled `Var` stood in for
it until the Roku compiler could compile reactify (`class Var[T] extends
Val[T]() with Mutable[T]`, `AtomicBoolean`, `ThreadLocal`, by-name parameters).
reactify now runs on the Roku unmodified, identical to the JVM (see "reactify on
Roku, UNMODIFIED"), and the stand-in is gone.

Portability map:

| Layer | Status |
|---|---|
| reactify | ✅ JS/JVM/Native; emits to Roku |
| `Prop[T](getter, setter)` | ✅ backend-neutral, zero changes |
| youi `core` + `spatial` (crossProject) | ✅ cross-platform |
| `Component.element`, `css`, concrete Props | ⛔ the only DOM-bound code |

**everyui's one invention** = an abstract **render node** (attribute
get/set, a style/property bag, children, measure, events) that
`Component`/`Feature` build their `Prop`s against, instead of `html.Element`.
DOM becomes *one* implementation of it (youi's existing `dom`/`ui` code);
Roku-SceneGraph / Skia / Android-Views are others.

## Reuse from youi (agreed: bring the code into everyui)

Decision: bring youi's proven code **into everyui** and evolve it here (new
name, full control) rather than refactor the abandoned youi tree in place.

youi modules (`/home/mhicks/projects/open/youi`, Scala 3.8.2, reactify 4.2.0):

- `core` — crossProject(JS,JVM), depends on reactify. Portable primitives
  (Color, storage, streams, util). **Reusable.**
- `spatial` — crossProject(JS,JVM). Geometry (points/sizes/matrices).
  **Reusable.**
- `dom` — JS-only. DOM bindings. **= the web backend.**
- `ui` — JS-only. `Component`/`Feature`/`Prop` + widgets. **The component model
  to generalize** (extract the render-node seam out of it).
- `capacitor`, `optimizer`, `example`, `utilities` — later/optional.

Key files to study when extracting the seam:
- `ui/src/main/scala/youi/component/Component.scala` (the DOM coupling)
- `ui/src/main/scala/youi/component/types/Prop.scala` (the atomic seam — ~20 LOC)
- `ui/src/main/scala/youi/component/feature/{Feature,SizeFeature,...}.scala`
- `example/.../ui/HelloWorld.scala` (reference API shape)

## Early proof — *history* (done in the sart repo, before the extraction)

**Reactive-on-Roku — PROVEN on the physical device (2026-09-12).** A minimal
Sart-friendly reactive core (Var + observer list) authored in Scala, compiled
`--target=roku` → BrightScript, sideloaded to the Roku, printed the correct
reactive-propagation sequence in the debug console. Proves a Var→observer→
derived-Var→observer loop executes correctly on real Roku hardware — the exact
chain `Prop` will drive against a SceneGraph node.

**RokuEmitter generalizations landed** (sart master, commit `92128ca`;
100/100 emitter goldens green):
- operator-method name mangling (`::`→`_colon_colon`, `:=`→`_colon_eq`, …)
- cross-object user-method dispatch (`Owner_method(recv, args)`)
- user-instance `.apply()` (`v()` → `Var_apply(v)`)
- function-VALUE invocation via `SartInvoke`
- list `::`/`:::`/`++` + `_concat`/`println` runtime helpers
- `NoDenotation.owner` guard in `emitRef` (RokuEmitter + JsEmitter)

**Facade regression fixed** (sart master, commit `52d19bb`): phantom generic
type params now emit covariant (`+T`), fixing `RouterConfig[Any]` /
`MaterialApp.router` for downstream Flutter-target builds. (Flutter is dropped
here, but the fix unblocked another project.)

**Still pending for reactify-VERBATIM on Roku** — this early estimate listed
three items and under-counted; the measured list is ten, in
"Emitting reactify UNMODIFIED" below, derived by actually emitting the library
rather than by reading it.

## Render-node seam vertical slice — ✅ DONE (2026-09-12)

The abstraction is proven end to end on two backends that share ONE set of
sources. `shared/src/main/scala/everyui/` holds the whole portable layer:

| File | What it is |
|---|---|
| `ui/Prop.scala` | **the atomic seam** — youi's `Prop(getter, setter) extends reactify.Var` |
| `ui/Component.scala` | `x`/`y` Props built on a `RenderNode`, not an element |
| `ui/Label.scala` | `content` Prop |
| `app/HelloWorld.scala` | the app — names no DOM or SceneGraph type |
| `app/FrameProbe.scala` | the animation measurement |

Each backend supplies its own `everyui.render.RenderNode` with an identical
signature (`getText/setText/getX/setX/getY/setY/append`) plus `Nodes` and
`Platform`. **The backend is selected by SOURCE ROOT at compile time** — the
Scala.js / Scala Native pattern — not by subtype dispatch. One app targets one
backend, so nothing is lost and nothing pays for dispatch.

- **Roku** (`roku/`): `RenderNode` over a SceneGraph node via ten `@native`
  facades, backed by `roku/runtime/UniversalRuntime.brs`; `emitRoku` copies it
  into the channel and splices a `<script>` line into the generated
  `AppScene.xml`.
- **Web** (`web/`): REAL Scala.js over the live DOM — the web tier's whole
  argument (browser form semantics, a11y, find-in-page) only holds if the web
  backend genuinely IS the DOM. Published by sbt (sbt-scalajs 1.22.0 runs on sbt 2)
  as `everyui-web`; the example bundle is still built with **scala-cli**.

**Verified on the physical Roku** (Hisense 4Series-40 / K213X, 720p UI,
192.168.1.112): device screenshot shows the label rendered, and the debug
console reads back through the seam's getter half —

```
[ui] mounted: Hello, World!         | node: Hello, World!
[ui] updated: Hello, EveryUI!  | node: Hello, EveryUI!
[ui] x: 100 | node x: 100
```

The `node:` half is the real proof: it asks the SceneGraph node itself, so the
Prop's setter demonstrably reached the backend, not just the reactive cell.

**Verified in Chrome** (headless, same shared sources): `#app` contains
`<div style="left: 100px; ...">Hello, EveryUI!</div>`.

## Animation on the TV tier — ✅ MEASURED, and the answer is yes

Every frame pushes new values through the FULL chain — `Var.set` → observer →
`Prop.set` → `RenderNode.setX` → SceneGraph field — never poking nodes
directly, so these are the rates the ABSTRACTION sustains.

| Bound animated labels | FPS on the Roku |
|---|---|
| 1 | 59.94 |
| 25 | 59.94 |
| 100 | 59.94 |
| 150 | 51.6 |
| 200 | 38.0 |
| 250 | 31.3 |
| 400 | 19.5 |
| 1000 | 7.7 |

**Budget: ~100 simultaneously animated bound properties at a locked 60 fps.**

A three-way decomposition at n=400 says the reactive layer is NOT the
bottleneck:

| Configuration | FPS | Reads as |
|---|---|---|
| 400 nodes, 400 animated, bound | 19.5 | the full cost |
| 400 nodes, **1** animated | 30.0 | merely HAVING 400 SceneGraph Labels on screen already halves the frame rate — pure render cost, nothing to do with us |
| 400 animated, **unbound** (reactive only, no node writes) | 101.8 | 400 full chain traversals per frame cost ~10 ms total, and the Timer free-runs past vsync when the scene is never dirtied |

So the cost is dominated by SceneGraph node count and field writes (~45 µs per
`translation` write), not by reactive propagation (~25 µs per full traversal,
and that figure still includes timer overhead). **The framework can promise
real animation on the TV tier**; the thing to budget is how many nodes are on
screen and how many fields change per frame.

Caveat: the unbound row free-runs above vsync, so it is not frame-for-frame
comparable with the others — it bounds the reactive cost, it does not price a
frame. `FrameProbe`'s `Count` / `Animated` / `Bound` constants are the sweep
knobs; `/tmp/.../sweep2.sh`-style re-emit-and-sideload loops regenerate the
table.

## youi's `AnimationExample`, first reproduction — *history* (superseded by "youi's AnimationExample, verbatim")

youi's `example/.../ui/AnimationExample.scala` — one labelled row per easing
curve, each running `right → sleep → left → sleep` forever, plus an image
spinning while it bounces around the four edges — now runs from `shared/` on
both backends. This was the real test of whether youi's API survives the seam,
because it needs the two things youi does with subtyping.

**Easings** (`shared/ui/Easing.scala`) — all 31 curves, youi's verbatim,
renormalised from `(time, start, change, duration)` to 0..1 progress (which is
all youi's own `wrap` did). youi's `trait Easing { def calculate(p) }` is a SAM,
so here **an easing IS `Double => Double`**. Not a simplification for its own
sake: a heterogeneous `List[Easing]` cannot dispatch `calculate` virtually on a
flattened emitter, but a list of defunctionalised closures dispatches
perfectly — `RtInvoke` is exactly a vtable of one method. **Functions are the
cheapest polymorphism on every backend.**

**The task DSL** (`shared/ui/Animation.scala`) — `animate` / `sleep` / `sync` /
`sequential` / `parallel` / `forever`, plus an `Animator` pump. youi's
`trait Task { def update(delta, reset): Conclusion }` with five subclasses in a
`List[Task]` is textbook virtual dispatch; here **a `Task` IS its update
function**, same state machine line for line, closures instead of subclasses.
`Conclusion` becomes a Boolean (an emitted `enum` is its own gap). Per-task
state lives in a `Var`, never a captured local — the emitters capture a
closure's environment BY VALUE, so a mutated local silently resets each frame.

Departures from youi, both forced by what the seam does not have yet:
 - youi animates `position.right` / `position.bottom`, DERIVED coordinates that
   need the component's measured width and height. Rows animate `x` between
   explicit bounds instead — same motion, arithmetic done in the example.
 - youi's rotation is in turns; `RenderNode.setRotation` takes radians.

### The two backends agree, measured rather than eyeballed

Rather than compare by eye, the demo can run deterministically: `Deterministic`
steps the animation 180 virtual frames at a fixed 1/60 s SYNCHRONOUSLY at
startup, then freezes. Both backends then hold the identical animation time —
no dependence on either one's real frame rate — and report every position.

| Comparison | Result |
|---|---|
| 31 easing curves x 4 sample points | max difference **5.0e-6** |
| 31 row positions at frame 180 | max relative difference **8.2e-4** (sub-pixel; worst cases are values near zero) |
| icon x / rotation at frame 180 | 1319.8200 vs 1319.8181 px; 5.592030 vs 5.592035 rad |

That residue is exactly 32-bit float rounding: BrightScript floats are single
precision, Scala.js doubles are not. The one genuine difference is the icon's
`y` (440 on Roku, 396.5 on web) — the Roku lays out in its manifest's fixed
1920x1080 design space while the browser viewport was 1920x**993**, so
`height / 2 - IconSize / 2` differs. Correct behaviour, different screen.

**Live, the whole example holds 59.94 fps on the Roku** — 31 rows plus the
image is ~130 bound properties changing per frame, right at the budget the
FrameProbe sweep measured. (A headless browser under virtual time cannot be
asked for a frame rate; rAF is throttled there, so the web figure in that mode
is an artifact, not a measurement. `tools/check.sh --live` measures it in a
real browser instead — see "AnimationExample on every platform".)

## Web payload — the "one lean UI" claim, measured

Development builds stay unoptimized; `scala-cli --power package web --js-mode
release` runs the Closure compiler.

| | raw | gzip | **brotli** |
|---|---|---|---|
| Dev build (what we iterate on) | 484 KB | 66 KB | 50 KB |
| Release — AnimationExample (31 curves + task DSL + image) | 97 KB | 27 KB | **23 KB** |
| Release — framework floor (reactive core + Prop + Component + Label + DOM backend) | 25 KB | 8.2 KB | **7.3 KB** |

Whole page over the wire, release + brotli, icon PNG included: **29.4 KB**.

For the comparison DESIGN already makes against Flutter Web / CanvasKit
(~1.5–2.5 MB of WASM before any app code): **the framework floor here is 7.3 KB**,
roughly 200x smaller. The lean claim holds with a number behind it.

## Serving the web build — Spice, not `python3 -m http.server`

`server/` is a small JVM project on **spice-server + spice-server-undertow**
(outr's own stack, the one youi's example server used), consumed from
`~/.ivy2/local`. `sbt "server/run"` serves `web/out-js` on
http://localhost:8731/; `sbt "server/run 9000 some/dir"` overrides port and
root. This is the seam for the backend half of the system — API endpoints,
WebSocket hot-reload, OpenAPI — rather than a dev-only prop.

Spice ships `ClassLoaderPath`, which serves from the CLASSPATH. That is wrong
here: `web/out-js/main.js` is rewritten by every scala-cli build and a classpath
copy would be frozen at JVM start. `server/.../DirectoryPath.scala` reads
through to the file per request, so a rebuild shows up on the next reload with
no server restart. It resolves against the root's canonical path and rejects
anything that escapes it (verified: `/../../../etc/passwd` → 404).

## Roku compiler fixes — *history* (made in the sart repo, now in `compiler/`)

Three RokuEmitter/JsEmitter generalizations, all forced by the slice:

1. **`other.field` collapsed to `self.field`.** `inCurrentClass` tests symbol
   OWNERSHIP, so it was also true for another instance of the same class —
   `child.node` inside a `Component` method emitted `self.node`. Now guarded on
   the receiver actually being `this`; a paren-less getter on another user
   instance emits `Owner_getter(recv)` rather than reading a function ref.
   Same bug, same fix, in `JsEmitter`.
2. **A user class's own method lost to a builtin of the same name.** The
   collection/string cases match on NAME alone, so `Var.map` became `_arrMap`.
   User-owned methods now take precedence.
3. **Module member calls double-applied.** `emitRef` renders a module member as
   `Obj_m()`, assuming a no-arg getter, and the generic tail then applied it
   again — `Nodes_root()()`. Covers the bare-Ident form (`build(x)` inside the
   same object), which is how it actually surfaced, at runtime, on the device.

Three more, forced by the AnimationExample port — and these were not merely
missing, they were **silently wrong**:

4. **A `def` returning a lambda emitted `SartTodo("Closure")`.** Scala wraps a
   closure as `Block(List(defdef), Closure)`; `emitBody`'s general Block case
   tore that apart, dropped the DefDef and handed a bare `Closure` to
   `emitTerm`, which has no case for one. Every `Easing.backIn(overshoot)`-style
   curve became a placeholder Label node. Fixed in both emitters.
5. **`if` in return position dropped its branches' statements.** An `if` forced
   through `emitTerm` becomes `_iif(c, a, b)` — and BrightScript evaluates BOTH
   arguments, so a branch that is a block of statements loses them entirely,
   with no warning. `Task.sequential` emitted as nested `_iif`s with every
   `Var_set` gone, which is why the animation ran once and stopped.
   Return-position `if`s now emit as real if/else statements whose branches
   return.
6. **A control-flow tail after `val`s took the arg-hoist path.** `isStmtExpr`
   recognised only `Assign`, so `{ val demo = "animation"; if demo == "hello"
   then a() else b() }` folded into `_iif(..., HelloWorld_run_(),
   AnimationExample_run_())` and **ran both demos**. `If`/`Match`/`Try` tails
   are now statements.

Regression check: re-emitting sart's own 13 demos (`sartEmitRoku` +
`sartEmitJs`) with all six patches leaves the JS **byte-for-byte identical** and
changes the Roku output only where it was already broken:

 - `TvAppState.onKey` was emitting `_iif((key = Left), true, _iif(...))` — **all
   four of its `setState(...)` calls had been silently discarded.** The TV
   demo's remote handling never worked.
 - `_iif((d = 0), SartThrow("divide by zero"), 100.0 / d)` threw on EVERY call,
   because both arms evaluate.
 - `_iif(jsonDecode(payload)("name").isNull, ..., jsonDecode(payload)("name").str)`
   decoded the payload twice.

This is the case for Roku emitter goldens in one paragraph: six real bugs, three
of them silently wrong output in shipped demos, none of them visible to the 100
Dart goldens.

⚠️ **The 100 emitter goldens cover `DartEmitter` ONLY** — there is no test
coverage for the Roku or JS emitters at all. All three bugs above were found by
reading emitted BrightScript and by a device crash, with zero test signal. The
goldens stayed 100/100 green throughout, which means exactly nothing for these
changes.

## reactify on Roku, UNMODIFIED — ✅ IDENTICAL TO THE JVM (2026-09-12)

reactify v4.2.0 (1010 lines, 24 files) compiles to BrightScript
with **not one line of reactify changed**, and on the physical Roku it produces
output byte-identical to the JVM. This is the cross-build proof: the Roku
compiler consumes a library written for the JVM, not code written for it.

**The proof is reproducible.** `reactive-test/` is an acceptance suite over
reactify's public API: 42 checks (plus 22 hot-path edge cases, see the performance pass) covering Var/Val, automatic and dynamic
dependency tracking, attach/detach, changes/once, priorities and
stopPropagation, anonymous Reactions, Channel/Trigger/map, Dep, groups,
two-way bind, Transaction, the ListVar sugar and failures. On the JVM
(`sbt reactiveTest/run`) it writes `reactive-test/expected-output.txt`. The same
program, emitted with reactify compiled through as a library
(`sbt reactiveTest/emitRoku`) and run on the Roku, must match it line for
line. `ROKU_PASS=… tools/roku-acceptance.sh` sideloads, captures and diffs:

```
install: Install Success
captured 65 suite lines
PASS: device output is identical to the JVM (65 lines)
```

The static gap meter (`Checks gaps <channel>/components`, once `tools/emit-gaps.py`): `RtTodo`
markers, dangling symbols, duplicate definitions, unknown method calls. For
reactify alone and for the suite, every count is **0**.

### What the compiler needed (now in `compiler/`)

| Feature | What it does | reactify construct that needed it |
|---|---|---|
| Object model | vtable per concrete class from its linearization (most-derived wins), one table shared by the class's instances (`_vt`); `C_init` chains super → mixins (guarded for diamonds, the guards dropped once it is made) → own fields and constructor statements; calls on a model member dispatch `recv._vt.m(recv, …)` | `Var extends Val with Mutable`; groups overriding `set`/`get`; `GroupReactions` overriding `+=` |
| Super calls | resolved statically to the implementation TASTy names | `super.+=`, `super.static` |
| Lazy vals | virtual getter slot, value cached on first read | `override lazy val reactions` in every group |
| Vals overriding defs | slot holds a getter, value under `__v_<name>` | `override val priority` in `FunctionReaction` |
| Default arguments | instance defaults emitted as methods; companion defaults inlined; dropped only for callees the emitter doesn't write | `attach(f, priority = Priority.Normal)`, `fire(…, reactions = this.reactions())` |
| Namespaces | companion members take an `Obj` infix when they would collide with a type's; overloads get an arity suffix | `Val.set` vs companion `Val.set` (the instance one recursed into itself); `Transaction.commit()` / `commit(v)` |
| By-name parameters | a zero-arg thunk at the call site, forced at EVERY use in the callee | `Var(f)`, `Val(…)`, `:=`, `Transaction { … }` — dependency tracking depends on re-evaluation |
| Boxed captured `var`s | a `var` captured by a closure/thunk/local class becomes `{ v: … }` | `once`: `var reaction = null; … reaction = Reaction(function, …)` |
| A-normalisation | every expression is emitted INTO a sink (discard / return / assign); control flow in value position is hoisted into statements with left-to-right order preserved; `_iif` only for pure arms | `val evaluated = try … finally …`; `if useA() then a() else b()` must not touch `b` |
| try / catch / finally | real `throw`; unmatched exceptions rethrown; `finally` always runs, including after a throw from a handler | `Reactive.fire`, `bind`, `ChangeFunctionReaction.apply` |
| Local / anonymous classes | emitted out of line with `__outer` and captured locals; can extend runtime classes | `new Reaction[T] { … }`, `new ThreadLocal[…] { override def initialValue() … }` |
| Patterns | stable identifiers match by equality (they previously ALWAYS matched); `Some(x)` on a nullable Option; guards see their bindings; `MatchError` when nothing matches | `case BindSet.LeftToRight =>`, `case Some(e) if e.v eq v =>` |
| Module vals | evaluated once, as Scala objects are | `Val.evaluating` — previously a NEW ThreadLocal on every access |
| Stdlib shims | structural `_eq` and identity `RtIdentity` (objects stamped with an id on first ask); Set; object-keyed Map; Option/Try; ThreadLocal; AtomicBoolean; Promise/Future; Ordered sort; `synchronized`; `assert`; `Double.MinValue/MaxValue`; `->`; case-class `copy`; implicit-class factories; curried calls | throughout |

### Two bugs only the device found

Worth remembering, because both produced code that looked right:

- **`xs ::: ys` is right-associative** — it desugars to `ys.:::(xs)`, so the
  receiver is the SUFFIX. The emitter concatenated receiver-first, so every
  `list ::: List(x)` append was a prepend. Reactions fired in reverse; it had
  also been silently reversing lists in sart's own demos.
- **Boxed numbers change `type()`.** A value read back out of an array or assoc
  array reports `type() = "roInteger"`, which a type-name table missed, so
  `_eq(2, 2)` was false. Every Var re-fired on unchanged values, and a two-way
  `bind` recursed until the stack overflowed. `_rtKind` now classifies by
  interface (`ifInt`, `ifFloat`, `ifDouble`, `ifLongInt`, …), which is the same
  boxed or not.

### Regression

- sart's 13 demos: JS output **byte-identical**; Roku `RtTodo` count
  unchanged (4); brighterscript reports **no new diagnostics** and two
  pre-existing ones are gone (an undefined `global`, an arity mismatch).
- everyui's AnimationExample: brighterscript diagnostics unchanged; on the
  Roku it renders correctly and holds **59.94 fps**.
- The 100 Dart goldens stay green — they cover none of this.

### Known limitations (none reached by reactify)

- A match guard that itself needs hoisted statements emits a todo.
- A `while` condition that needs hoisted statements is hoisted once, not per
  iteration.
- `head :: tail` list patterns (a list is an array; there is no `_cls` to test).
- Local `def`s inside method bodies are dropped.
- `Some(())` collapses to `None`: Option lowers to a nullable. `RtUnit()`
  exists in the runtime but the emitter doesn't produce it yet.
- BrightScript is case-insensitive, so a parameter named `text` shadows the
  runtime's `Text()` (BS1104; pre-existing in everyui, harmless unless the
  function calls `Text`).
- A virtual call whose receiver isn't a simple value goes through
  `RtVcallN` — one extra call.
- `pureValue` never sees unary `!` / `-`: the general `Select` case above it
  matches first (the build's one "Unreachable case" warning, inherited with the
  port). A negated value is treated as impure, so it is hoisted instead of
  inlined — slower output, never wrong output.

## reactify in the product — correct on both backends (2026-09-12)

`shared/` now uses reactify on every backend: `Prop` is youi's
`Prop extends reactify.Var` again, bindings are reactify expressions
(`label.x := pos()`, `label.content := "Hello, " + name() + "!"`) resolved by
reactify's dependency tracking, and the hand-rolled `Var` is gone. Animation
bookkeeping (elapsed time, remaining sequence) is plain `var`s, as in youi's
own `DurationTask`. The seam proof prints identical lines on the Roku and in
the browser.

Switching cost a lot on the Roku at first: the 60 fps budget fell from ~100
animated properties (lean Var) to ~15–20, about 1.05 ms per bound property per
frame. The optimisation pass below halved that without changing any reactify
behaviour.

## reactify performance pass — 2.2× on Roku, ~2× on Scala.js, behaviour unchanged (2026-09-12)

⚠️ The library half is **uncommitted in the reactify repo**
(`/home/mhicks/projects/open/reactify`, 5 files, including the `_references`
fix below). The compiler half is in everyui's `compiler/`; it was made in
the sart repo before the extraction, which still holds it uncommitted.

### Frame rate (Roku FrameProbe sweep, every label bound and on screen)

| animated | lean Var | reactify, before | reactify, after |
|---|---|---|---|
| 15 | 59.9 | 59.9 | 59.9 |
| 25 | 59.9 | 38.3 | **59.9** |
| 50 | — | 19.4 | **37.4** |
| 100 | 59.9 | 9.5 | **18.9** |
| 100, unbound (no node) | — | 42.1 | **77.2** |

Above the knee fps ≈ 1890 / n: **~0.53 ms per animated property per frame**
(was 1.05), so the 60 fps budget is now **~30 bound properties**.
AnimationExample holds 59.9 fps. (The unbound row exceeds 60 because
`Platform.animate`'s Timer isn't vsync-locked when nothing renders.)

### Per operation (`ReactifyBench`, `val demo = "bench"`)

Roku, µs/op — before any performance work → after:

| step | before | after |
|---|---|---|
| read `v()` | 16 | 11 |
| `v @= x`, no reactions | 194 | 90 |
| `v @= x`, same value | 110 | 57 |
| `v @= x`, 1 attached reaction | 380 | 158 |
| `channel @= x`, 1 attached reaction | — | 94 |
| `v @= x`, 1 dependent Var | 685 | 299 |
| `v @= x` → bound Prop (no-op setter) | 867 | 376 |
| `v @= x` → bound Prop → node | **915** | **422** |
| direct node write (floor) | 29 | 35 |
| `Var(1.0)` creation | 260 | 164 |

Scala.js release (Closure), warm pass, median of 5, µs/op — original reactify →
optimised: 1 dependent Var 0.272 → 0.117, bound Prop 0.300 → 0.146, bound Prop
→ node 0.473 → 0.261, `@=` 0.058 → 0.042, read 0.006 → 0.002,
`reactions +=` of an attached reaction 0.139 → 0.004.

Where the Roku time went, measured step by step on bound Prop → node:
runtime fast paths 915 → 825; stable by-name args without thunks 825 → 804;
library fast paths plus the object-`var` fix they needed 804 → 757;
inline `synchronized` and no by-name `doFire` 757 → 666; **case objects
compared by identity** 666 → 422. That last one was the big one: `fire`
compared `status == ReactionStatus.Continue` three times per reaction through
`_eq`'s full structural walk.

### What changed

**reactify** (each change keeps the old observable behaviour exactly):
- `Val.evaluate` skips the reference diff when there are no dependencies (every
  `@=`). The `evaluating` ThreadLocal holds the `Evaluating` or null, so there's
  no `Option` per evaluation or per read. `option` no longer allocates a closure.
- `Var.set` builds one closure, shared by `Transaction.change` and the
  evaluation (`Val.setFunction`). `Var.static` calls `set` directly, which is
  the dispatch `super.static` → `Mutable.static` already did.
- `Reactive.fire` returns `Continue` at once when there are no reactions, the
  Reactive isn't `synchronize`d, and no propagation is active on this thread.
  A nested fire must still take the full path, because its `remove()` ends the
  outer propagation. The by-name `doFire` became a private `fireNow`.
- `Reactions.+=` skips the re-sort when that instance is already attached.
  Every re-evaluation of a dependent Val used to `sorted.distinct` its
  dependency's list.
- `Transaction` counts open transactions. While none are open, `change` (called
  on every set) skips the ThreadLocal.

**Roku compiler / runtime:**
- **Correctness fix:** an `object`'s `var` compiled to a getter returning the
  initialiser, and an assignment to it emitted invalid BrightScript
  (`X_open() = …`). It now has cached storage plus a `__set` function.
  reactify's transaction counter was the first code to hit this.
- `==` / `!=` / `Option.contains` against an `object` (case objects, `None`,
  `Nil`) → `RtIdentity`.
- `x == null` / `x ne null` on a class-typed value → `x = invalid`. Never
  applied to strings, numbers, functions or `Any`.
- `synchronized { … }` in statement or return position is inlined, since a
  BrightScript thread shares no memory.
- By-name arguments that are stable values (literals, immutable locals,
  `this`) pass without a thunk. `case None` is a direct test. A duplicate class
  test in typed extractor patterns is gone.
- Runtime fast paths: `RtIdentity` and `RtInvoke` check for an object
  first; earlier, `_rtKind`, `RtForce`, `_eq` and `_setDiff`.

### How it was verified

- **21 edge-case checks** were added to `reactive-test` (now 63 checks,
  64 lines). Their expected values come from the **unmodified** library, so a
  fast path that changes any corner fails. They cover:
  - self-reads seeing the previous value
  - a dropped dependency staying attached
  - `Reactions` distinct by equality
  - a nested empty fire ending the outer propagation
  - `status` during and after a fire
  - `Val.static`
  - `@=` with the same value
  - a failed first evaluation
  - nested, reverted and thrown `Transaction`s
- JVM output is identical to that golden, and the Roku is identical to the JVM
  (`tools/roku-acceptance.sh`, 64 lines).
- reactify's own 67 tests pass on the JVM and Scala.js. The compiler's goldens
  (still in the sart repo at the time) pass
  100/100, brighterscript reports no new error kinds, and the gap meter is 0.

### Found while pinning behaviour (reactify)

- **FIXED (approved 2026-09-12): `Val.evaluate` never assigned
  `_references`.** So `references` was always empty, a Val whose function
  switched dependencies stayed attached to the old ones forever, and every
  re-evaluation re-added its reaction to each dependency. It now records
  dependencies when they change, detaching from dropped ones and attaching to
  new ones, and `Val.static` detaches too.
  - Suite: `edge.refs.old.dep.detached = 0` and `edge.references = 1` replaced
    the pinned leak values; `edge.val.static.detached = 0` is new (64 checks).
  - reactify's 67 tests pass on the JVM and Scala.js; the Roku is identical to
    the JVM (65 lines); the Roku bench is unchanged (bound Prop → node 421 µs).

Not changed — still decisions:

- A Val whose **first** evaluation throws never records its dependencies, so it
  stays failed when they change (`edge.failure.first.eval.untracked`).
- A `Transaction` whose body throws is never closed; the thread stays in it
  (`edge.txn.throw.stays.active`).

### Remaining Roku candidates (not done)

- `Var` creation at 164 µs.
- Per fire: a `_getOrElseThunk` closure, repeated `status` ThreadLocal lookups,
  and a `_drop` array copy per `@tailrec` step.
- Per evaluation: the `Evaluating` and `Success` allocations, plus
  `_setAdd` / `_setDiff`.
- Pattern matches on case objects (`case BindSet.LeftToRight =>`) still use
  `_eq`.

## Sart extraction — everyui owns its Roku toolchain (2026-09-12)

Decision: **Sart is reference-only.** Nothing in the build, the sources or a
generated channel depends on it or carries its name.

### What moved, and where

| Was (sart repo / plugin) | Now (everyui) |
|---|---|
| `sbt-sart` plugin, compiler from `~/.ivy2/local` | `compiler/` — an in-build project on `scala3-tasty-inspector`; `everyui.compiler.Main` (Roku only) |
| `sart.dart.native` | `compiler-api/` — `everyui.compiler.api.native` |
| `sart.stdlib.math` for `Platform.sqrt/pow/sin/cos` | `uiSqrt` / `uiPow` / `uiSin` / `uiCos` facades in `UniversalRuntime.brs` |
| `sartEmitRoku` task | `emitRoku` (reactify compiled through via `--library`) |
| `SartScene.xml/.brs`, `SartRuntime.brs` | `AppScene.xml/.brs`, `ScalaRuntime.brs` |
| runtime names `Sart*`, `_sart*`, `__SART_*`, `ga.sartRoot` | `Rt*`, `_rt*`, `__RT_*`, `ga.appRoot` |
| `tools/sart-gaps.py` | the gap meter, now `everyui.checks.Checks gaps` |
| `example/` (the first Sart probe) | retired; a copy is in the session scratchpad only |

The GitHub Packages resolver (there for Sart's siblings) is gone; `server/`
still resolves Spice.

### What was removed

Sart's **Flutter-on-SceneGraph layer**, which everyui never used (its
render seam is `UniversalRuntime.brs`):
- the widget, theme/token, media-player, render-normalisation, facade-stub and
  D-pad-focus sections of the runtime, including `RtInitGlobals` and its
  Flutter facade namespaces;
- the scene's key routing into that focus system (Back now gets SceneGraph's
  default handling, verified: it returns to the Roku home screen);
- the emitter's `setState` path, the rounded 9-patch image, Dart
  `async`/`await` markers and `sart.stdlib` type aliases.

The compiler went from 3,816 to **2,962 lines**; the generated runtime from
1,804 to **980 lines**. What remains is the Scala semantics BrightScript lacks
(equality and identity, collections, Option/Try, closures, exceptions, the
object model, stdlib shims) plus generic facade calls.

### How it was verified

- JVM suite identical to the golden; on the Roku, `tools/roku-acceptance.sh`
  PASS (65 lines) after the port and again after the prune.
- Gap meter on all three channels (`reactive`, `reactive-test`, `roku`): 0
  todos, 0 dangling symbols, 0 unknown methods. brighterscript: no new error
  kinds. No generated file mentions Sart.
- Easings dump byte-identical to the pre-port Roku capture (proves the new
  math facades); AnimationExample 59.9 fps; ReactifyBench unchanged (bound Prop
  → node 421 µs).
- The sart repo was only read, never changed, during the extraction. It still
  holds the earlier emitter and reactify-performance work uncommitted.

## youi's AnimationExample, verbatim — youi's component model on both backends (2026-09-12)

`shared/src/main/scala/everyui/example/ui/AnimationExample.scala` is youi's
`example/.../ui/AnimationExample.scala` with only its package and imports
changed (`youi.*` → `everyui.*`, `rapid.Task` → `everyui.async.Task`,
`spice.net._` → `everyui.net._`). The class body is youi's, line for line:
`new TextView { content @= …; font.weight @= fnt; position.left @= 50.0 }`,
``label.position.right `to` container.size.width - 50.0 `in` 5.seconds `easing` easingFunction``,
`forever(sequential(…)).start(this)`, `container.children += label`,
`Image("/images/icon.png").flatMap { img => GoogleFont.`Open Sans`.`regular`.load().map { fnt => … } }`.

Deliberate differences from youi's file:
- One line reads `label.position.right.to(…).in(5.seconds).easing(easingFunction)`
  (method-call syntax) instead of youi's backtick infix form — changed on disk
  after the port was written; same meaning.
- **A youi bug, fixed.** youi puts the bouncing logo in `container` (which starts
  under the 75px header) but gives it screen coordinates: it starts at
  `container.size.middle + header.size.height`, bounces to
  `bottom to ui.size.height` and `top to header.size.height`. So it started 75px
  low, never reached the top, and ran 75px off the bottom (youi's own capture
  shows the doubled offset: centre at 75 + 502.5 + 75). everyui uses the
  container's coordinates — `container.size.middle`,
  `bottom to container.size.height`, `top to 0.0`. youi is the reference, not
  always correct: its bugs are fixed here and noted.

### What made that possible — youi's model, ported onto `RenderNode`

| Package (`shared/.../everyui/`) | From youi |
|---|---|
| `component/` — `Component`, `Container`, `TextView`, `ImageView` | `youi.component` over a `RenderNode` instead of an `html.Element` |
| `component/feature/` — measured, size, position (`left/center/right`, `top/middle/bottom` as reactify `Dep`s), font, container children | `youi.component.feature` |
| `component/types/` — `Prop` (youi's own), `SizeProperty`, `PositionType`, `WhiteSpace`, `FontWeight` | `youi.component.types` |
| `task/` — `Animation` (youi's `task.Task`), `AnimateIn`, `PartialAnimate`, `Sequential`, `Parallel`, `Repeat`, `Sleep`, `Action`, `TaskInstance`, `TaskSupport`, the `to`/`forever`/`sequential` DSL | `youi.task`, line for line |
| `easing/` | youi's `Easing` files, verbatim |
| `app/screen/` — `Screen`, `UIScreen`, `ScreenManager` (reduced to running one screen) | `youi.app.screen` |
| `example/` — `ExampleApp`, `UIExampleScreen`, `Header` | youi's example app |
| `ui`, `Color`, `scribe`, `async.Task`, `net`, `image.Image`, `font.GoogleFont` | the parts of youi / rapid / spice the example uses |

youi's `rapid.Task` becomes `everyui.async.Task` (callback-driven) and youi's
`task.Task` becomes `Animation`: the Roku compiler names classes by their simple
name, so two `Task`s would collide. The example never names the latter.

**Backends** gained what the model needs, with identical signatures:
containers, width/height, colour, background, font (family/weight/size), measured
size, image source, removal, a Material Icons node, async image and font loading,
`resolvePath`, `onResize`. **Assets:** `assets/fonts/` (Open Sans 400/600 and
Material Icons as TTF, from the same Google Fonts youi loads), the header logo (since 2026-09-13 EveryUI's, `logo.png`), and a
pre-rendered header gradient so both backends draw the same pixels.

### What the Roku compiler needed

- Objects that extend a user class or trait (including case objects) are
  singleton instances: `<Name>__module()`, stored before init as the JVM stores
  `MODULE$`; nested names owner-qualified (`ReactionStatus_Continue`).
- Superclass secondary constructors (`extends Var[T](getter)`), with constructor
  params read as locals and captured by closures in parent arguments.
- Trait super accessors (`pkg$T$$super$m`) resolved statically.
- Varargs to emitted functions as one array (`sequential(a, b, c)`, `Prop(…, callbacks*)`).
- A method named like a field (`AnimateIn(easing: Easing)` + `def easing(e)`) gets its own slot.
- Backtick names (`Open Sans`, `600`) sanitised; the init chain renamed `__init` so a user `init` can't collide.
- Stdlib: `Map(k -> v, …)`, `.toList`, `scala.math`, `scala.concurrent.duration`,
  `StringContext.s`, `String.length/isEmpty/indexOf`, `augmentString(…).nonEmpty`,
  case-class `toString` with Scala's `,`.
- Faster: `case SomeObject =>` is an identity test; `_eq` on class instances is identity.

### How it was verified

- **Web vs youi**, same frozen moment (`ExampleApp.freezeSeconds`, a virtual 60 Hz
  clock): logo, toggle, header gradient and all 31 rows within 2px of youi's own
  capture; the icon's centre identical.
- **Roku vs web**, component-tree dumps of the same frozen frame: row positions
  median 0.02px apart; text widths within 1% (after font calibration, below); row
  text at youi's height (median vertical offset 0px on the device screenshot).
- reactify: JVM golden unchanged, Roku acceptance PASS (65 lines); gap meter 0 and
  brighterscript 0 errors on both channels.

### Remaining differences (known)

- youi's header "600" weight is the browser's synthesized bold (its webfont loader
  only fetches Open Sans 400); everyui bundles the real SemiBold, ~9px wider.
- youi starts the icon's spin one async `rapid` step later, so its early rotation phase differs.
- youi shows scrollbars when the ElasticOut row or the icon overflows; the render seam clips.
- **Roku text:** on a 720p panel SceneGraph rasterises small text at fewer pixels
  and it comes out ~7.5% narrower. `uiSetFont` calibrates each face and size once
  (measures at 4× and picks the closest whole size), which brought widths within 1%.

### Roku frame rate — ✅ 60 fps, AnimationExample unchanged

Live on the Roku, youi's AnimationExample (31 moving rows plus the icon) now holds
**59.9 fps** — over 91 one-second samples: minimum 59.4, median 59.9, 90 of 91 at
≥59.5. None of it touched `AnimationExample.scala`.

How it got there, measured with `app/YouiBench.scala` (`val demo = "youibench"`,
µs on the device):

| | position write | `right := x` | frame: 32 moving rows | live fps while moving |
|---|---|---|---|---|
| as first ported | 849 | 931 | 39.5 ms | ~17–22.5 |
| lazy vals, derived positions, one-pass fire | 221 | 315 | 16.3 ms | ~49 |
| tasks stepped directly, cached accessors | 212 | 304 | 14.4 ms | ~54 |
| case objects inline, single-reaction fire, cached translation | 172 | 266 | 12.7 ms | 58–60 |
| closures called in place | — | — | — | **59.9** |

What changed, by layer:
- **Roku compiler.** A class with a `lazy val` goes through the object model —
  the flat class path had been evaluating lazy vals eagerly, so every component
  built all four position `Dep`s and every position write re-evaluated two of
  them (the biggest single cost: `position.x` had 3 reactions instead of 1).
  Case objects are created once in `rtMain` and read inline (`ga.__mod_…`);
  object and lazy-val accessors read the cached value first; a function value in
  a local or field is called in place (`cl.fn(cl.env, […])`); a discarded value
  expression becomes an assignment; locals of a `val` initialiser are captured.
- **Framework (`shared/`).** `center/right/middle/bottom` are a `DerivedPosition`:
  youi's `Dep` behaviour (reads derive from `left` + size, tracked; writes set
  `left := x - size`), but it only keeps a derived `Val` when something attaches
  to it. Each `TaskSupport` steps its running tasks directly, in start order, with
  youi's snapshot rules, instead of one reactive fire per task per frame. The Roku
  `RenderNode` keeps its x/y and writes `translation` once.
- **reactify** (uncommitted, in the reactify repo). `fireInternal` is one pass (no
  recursion on `reactions.tail`), with a direct path for a single reaction;
  `Val.evaluate` compares dependencies by identity before set equality. reactify's
  67 tests pass on the JVM and Scala.js; the Roku acceptance suite passes (65 lines).

⚠️ **A regression this caused, and its fix.** `DerivedPosition` no longer read
the size when created, so a component's measured size (lazy) came into being only
after `container.children += label` had already measured — widths stayed 0 and
the rows slid off the right edge. `SizeFeature` now creates the measured size with
the component, as youi's does. Verified on the frozen frame: Roku rows identical to
the earlier verified frame (no zero widths), web rows within 2px of youi's capture
(the four icon-covered rows aside, as before). **Lesson:** a frame-rate change needs
the frozen-frame position check, not only "runs without errors".

## One-command checks — `tools/check.sh` (2026-09-12)

The width regression above was caught by eye. Everything that verified it is now
one command that prints PASS/FAIL per check, exits non-zero on any failure, and
keeps every log in `target/check/`:

| check | offline | `--device` |
|---|---|---|
| one sbt run: `reactiveTest/run` + all three `emitRoku`s | ✓ | ✓ |
| reactify on the JVM identical to `reactive-test/expected-output.txt` (65 lines) | ✓ | ✓ |
| the gap meter (`Checks gaps`): TOTAL GAPS 0 on reactive, reactive-test, roku | ✓ | ✓ |
| brighterscript: 0 errors on all three (BS1054/BS1104 excluded) | ✓ | ✓ |
| web bundle builds (scala-cli) | ✓ | ✓ |
| the shared font table (`everyui.font.Faces`) matches `assets/fonts` | ✓ | ✓ |
| web: AnimationExample frozen at 0.434s in headless Chrome over `file://`, every component vs `tools/golden/animation-tree.txt` (±1px) | ✓ | ✓ |
| desktop: the same frame in JavaFX under Xvfb, vs the same golden | ✓ | ✓ |
| web (`--live`): 60s live in a headful Chrome on a virtual 1920x1080 display (RoboBrowser), median ≥ 59.5 fps and minimum ≥ 58.5 | | |
| Android (`--android`): the APK builds; the same frame on an emulator, vs the same golden; live frame rate and motion | | |
| tvOS (`--tvos`): the same frame on the Apple TV simulator (built on the Mac by tools/tvos-run.sh), and 60 s live | | |
| Roku: `tools/roku-acceptance.sh` | | ✓ |
| Roku: the same frozen frame vs the same golden | | ✓ |
| Roku: 60s live, median ≥ 59.5 fps and minimum ≥ 58.5, and two screenshots a second apart differ | | ✓ |

About 10s offline and 2.5 min with the device. `--update` rewrites the frame
goldens after an intended change; review the diff before committing it.

- **The freeze is now a runtime switch, not a code edit.** `ScreenManager.freezeSeconds`
  comes from `Platform.freezeSeconds()`: `?freeze=<seconds>` in the page URL on
  the web, `pkg:/freeze.txt` in the channel on Roku. The check adds that file to
  a test sideload, so the channel built for real use never freezes.
- **One golden for every backend** (since "AnimationExample on every platform"):
  identical geometry on every platform is what is checked, not each backend
  against its own past.
- **Proven to catch the regression:** with `SizeFeature`'s measured size made
  lazy again, the web frame check fails (text `w=0`, x positions off by up to
  94px). Two device runs gave identical Roku frames (0px) and 59.9 fps.
- Not a check: YouiBench's per-layer cost. The live frame-rate floor covers what
  it guarded, on the real workload.

## AnimationExample on every platform — one geometry (2026-09-12)

youi's AnimationExample runs unchanged on four backends, and they produce the
same frame: `tools/check.sh` compares each backend's frozen frame (0.434s) with
ONE golden, `tools/golden/animation-tree.txt` — every component's position,
size and rotation within 1px. "Identical" means that geometry, with the same
fonts and images; each platform still rasterises its own text.

| backend | tier | nodes | vs the golden | live |
|---|---|---|---|---|
| web | DOM (Scala.js) | `div`, `img` | 0 px (writes the golden) | 60.0 fps (headful Chrome on Xvfb, via RoboBrowser) |
| desktop | JavaFX 21 (JVM) | `Pane`, `Text`, `ImageView` | 0.096 px | 62 fps (Xvfb) |
| Android TV | Views (JVM → dex) | `NodeGroup`, `TextView`, `ImageView` | 0.043 px on the **Google TV Streamer** (API 34, real hardware) and on the Pixel 7 emulator | **60.0 fps on the Streamer** — 59 one-second samples, every one ≥ 59.98 after start-up; 60.0 on the emulator |
| Roku | SceneGraph | `Rectangle`, `Label`, `Poster` | **not yet re-measured** — the device was switched off | 59.9 fps before these changes |

The pixels agree too, not only the boxes: over the 1080x1080 area all three
screenshots share, fewer than 0.6% of pixels differ by more than 25% (glyph
anti-aliasing), and a row's text ink spans the same pixel rows on web, desktop
and Android (83–106 for "BackIn Example").

### What made the geometry identical

- **One line box for text — `shared/.../font/Faces.scala`.** Every platform's
  line height differs (at 24px Open Sans: Chrome 33, a Roku `Label` 37). Every
  backend now takes a text box's height from the bundled font's own metrics,
  `round((ascender + descender) × size / unitsPerEm)`, and puts the baseline in
  it from the same numbers; the web sets it as `line-height`. `tools/check.sh`
  fails if the table drifts from `assets/fonts`.
- **Widths stay native, measured exactly.** Chrome, JavaFX and Android shape
  Open Sans within 0.1px of each other. Two traps: Android's
  `Paint.measureText` rounds UP to a whole pixel (every width was the ceiling of
  the browser's) — `getRunAdvance` is exact; a Roku `Label` draws at whole-pixel
  font sizes, so its bounding rect is a few pixels off — `uiTextWidth` measures
  at a multiple of the size and scales back, reusing one probe `Label`. On the
  device the multiple mattered: at 4× a 720p panel still came out 1.3% narrow
  (glyph advances hint to the panel's pixels), at 16× the SemiBold header row
  was 1.3px off, at **32×** every row is within 0.92px of the golden
  (verified 2026-09-13: 41 components match).
- **Roku rotation was mirrored.** SceneGraph's `rotation` is counter-clockwise,
  CSS's clockwise, so the logo spun the wrong way on the Roku. The tree check
  could not see it (it logs the model's value); a screenshot did.
  `uiSetRotation` flips the sign.
- **The same viewport everywhere.** Headless Chrome lays out in its window minus
  87px of UI but screenshots at the full window, re-laying out first — so the web
  frame is logged from a 1920x1167 window and photographed from a 1920x1080 one.
  Android launches with `--es viewport 1920x1080`, so the phone emulator lays out
  the TV frame (and shows its top-left).

### The two new backends

- **`desktop/`** — JavaFX 21 (base + graphics) on the JVM, DESIGN's near-term
  desktop path (a GraalVM native image later). A `Pane` never moves its
  children, so nodes are placed absolutely; a `Text` is placed by its baseline.
  `sbt desktop/run` opens a 1920x1080 window.
- **`android/`** — native Views: `NodeGroup` (a `ViewGroup` that measures each
  child at its own size and lays it out at the origin; its translation places
  it), single-line `TextView` (no font padding, baseline moved onto the shared
  line box), `ImageView`. No Gradle: `sbt android/packageApk` runs d8 over the
  program, reactify and the Scala 3.8 library (5.6 MB of dex in 3s), aapt2 for
  the manifest and assets, zipalign, and apksigner with the debug key. minSdk 23,
  target 35, a LEANBACK launcher entry so it runs on Android TV — verified on the
  Google TV Streamer (2026-09-13): the app is listed by the TV launcher, the
  frozen frame matches the golden, and it holds 60 fps live at the Streamer's
  1920x1080 UI size (a 3840x2160 panel with a 1080p override).
- `Platform.frozen()` joined the seam: the desktop saves its screenshot and exits
  there; the other backends do nothing.

## tvOS — the Swift spike ✅ (2026-09-13)

**The question.** Native on Apple TV means no JVM: nothing compiles Scala for tvOS
today (RoboVM has no tvOS target; Multi-OS Engine's is a stub; Scala Native is
unofficial there, with open GC crashes on iOS; Kotlin/Native would add a third
toolchain). The candidate that fits the project is the one we already have for
Roku: **our own TASTy compiler, printing Swift**. The risk was never TASTy
coverage — Roku proved the feature set — but two things Swift adds: the emitted
code must type-check, and Swift's reference counting never frees a cycle, while
reactify's dependency graph (a `Val` holds its references, each holds the
`Val`'s reaction) is cyclic by design.

**The spike.** `compiler/.../SwiftEmitter.scala` is [[RokuEmitter]] with the syntax
swapped — the same object model (vtable slots, `<Type>__init` chain, singletons),
defunctionalised closures, A-normalisation, if-chain pattern matching and stdlib
shims, printed as Swift over one dynamic value type `V`
(`swift/runtime/ScalaRuntime.swift`, the BrightScript runtime's twin). It is
derived from the Roku source at build time (every template
replaced exactly once, so the two cannot drift silently). Type-erased on
purpose: instance fields are `this["name"]`, a method slot is called
`this["m"](this, …)`, every function is `throws -> V`. `--target=swift` on the
compiler; `sbt reactiveTest/emitSwift`; `tools/swift-spike.sh` ships the three
Swift files to the Mac (`ssh mbp`, Xcode 26.3), builds with `swiftc`, and runs
them.

| | result |
|---|---|
| reactify's acceptance suite, macOS (arm64) | **65 lines identical** to the JVM golden, 10 ms |
| the same, **Apple TV 4K simulator, tvOS 26.2** (`simctl spawn`) | **65 lines identical**, 3 ms |
| memory, reference counting alone | leaks **386 instances per suite run** (77,200 over 200 runs) — the cycles, as predicted |
| one cycle collection after those 200 runs | frees **all 77,200**, growth back to 0, in 68 ms |
| a collection after every run | growth **0**, peak **0**; 200 runs 555 ms vs 510 ms uncollected |

**Why the collector works.** Every reference the emitted code holds lives in an
`Obj`'s fields or an `Arr`'s items — nothing hides in a Swift closure context — so
the object graph is fully visible. `rtCollectCycles(roots)` marks from the global
table (where every singleton and cached object val lives) and clears the fields
of every unmarked instance, breaking its cycles; reference counting then frees
them. It runs only where no emitted code is on the stack (between frames, in an
app), because a Swift local is not a root. That is a mark phase over the live
graph, so its cost scales with the app's object count, not the garbage's.

**What the spike cost.** ~90 template replacements over the Roku emitter, a
650-line Swift runtime, and four fixes found by the Swift compiler and the
runs: `throw` is a Swift keyword (the emitter's `throw` detection); `-target`
belongs to swiftc, not xcrun; the probe must start from a fresh state (the
suite's last test leaves a transaction open on purpose); and case objects need
initialising before any code reads them (`rtInitModules`, now emitted). Nothing
in `RokuEmitter` changed but the trait it extends; `tools/check.sh` still passes.

**What it does not show.** No UIKit yet — this is reactify and the suite, not a
frame. Types are erased, so Swift-side interop (a `UILabel` from Scala) will
need typed facades at the boundary. And the collector's cost on a real UI graph
(41 components, ~130 bound properties, per-frame updates) is unmeasured.

**Decision it enables.** Scala → Swift is viable for tvOS: correctness proven on
the simulator, the cycle question answered. The next step is the real thing —
split the compiler into shared lowering + two printers (Roku green throughout),
then a UIKit `RenderNode` held to the shared golden and 60 fps on the Apple TV
simulator, with `rtCollectCycles` between frames.

## tvOS — AnimationExample on the Apple TV simulator ✅ (2026-09-13)

The spike became the backend the same day. `tvos/` is the Roku backend's twin:
the same 36 `@native` facade names (`tvos/.../facades.scala`), the same
`RenderNode` (copied, with the bundle in place of `pkg:/`), implemented by
`swift/runtime/UniversalRuntime.swift` over UIKit — a `UILabel` for text, a
`UIImageView` for an image, a `UIView` for a container, every view placed by
its own top-left and size from a side table (so a rotation `transform`, which
makes `frame` meaningless, never disturbs it) with rotation about the centre.
`swift/app/main.swift` is the UIApplication shell; there is no Xcode project —
`tools/tvos-run.sh` builds `EveryUI.app` with `swiftc` on the Mac, signs it
ad hoc, installs it with `simctl` and reads its console.

| | result |
|---|---|
| emitted program (shared layer + reactify) | 8,577 lines of Swift, 0 todos, compiles |
| frozen frame vs the shared golden | **41 components match, largest difference 0.096 px** |
| live, Apple TV 4K simulator at 1080p | **60.0 fps** (26 one-second samples, median 60.0, minimum 60.0) |
| the cycle collector, every frame | 4–5 ms per frame over ~8,400 live instances |

So youi's AnimationExample now produces the same frame on **five** backends:
web, JavaFX, Android, Roku (pending re-verification) and tvOS — the last one
compiled from Scala to Swift by everyui's own compiler.

What the simulator taught: `ui.size.width @= 1920` reaches `uiSetWidth(root)`
before the height is read, so a runtime that resized the root view left it
1920x0 — the screen height read 0 and the transparent window showed the tvOS
home screen behind it (the root's geometry is the screen's, never the model's);
a `UILabel` with no explicit size must take its natural size, as a `div` or a
SceneGraph `Label` does, or it draws nothing.

**iOS, the same day (2026-09-13).** The same app, built against the iPhone
simulator SDK (`tools/tvos-run.sh --ios`; the device family and a
`UILaunchScreen` key in the plist are the only differences): the frozen frame
laid out at a 1920x1080 viewport matches the shared golden (41 components,
0.096 px) and it runs at 60.0 fps on the iPhone 17 Pro simulator at the phone's
own 402x874 — where the TV layout simply overflows the screen (the header runs
under the status bar), as expected until there is a phone layout.

**What the emitted Swift costs, and where it went (2026-12-30).** Two small programs (a search over numbers, a tree of
ten million nodes) ran 9 and 12 times slower than Scala Native's builds of them. An object was a dictionary from its
fields' names, so each field read hashed a word, and each instance was given its class's every method, made anew: some
thirty functions for a `Var`. Three changes, none asking anything of an app but to be built again:

- **Names are numbers, and a class holds what its instances have alike** (`SwiftNames`, the emitter's last pass; `Obj`,
  `Shape`, `Cls` in ScalaRuntime.swift). `this["fire"]` is `this[Name(41)]`; an object's fields are in slots, its shape
  (the fields' names in the order they were written, shared by all objects written so) saying which is where; the
  class's name, tag, field names and methods are its `Cls`'s, made once. An instance's own field comes before its
  class's of that name. Data whose names are not the code's (JSON, a map by its keys) keeps a dictionary (`bag`), so no
  shape is made for it.
- **A call makes no array of its arguments** (`Fn.Code`, `callAsFunction`), where the method takes as many as it is given.
- **Numbers and truths are Swift's own inside a function** (`SwiftNumbers`): a local only ever given whole numbers is an
  `Int`, a condition a `Bool`. The emitter says which parameters and results are numbers in Scala; the rest is worked
  out from what each local is given, and whatever is not certain, or stands in a line of a form the pass does not know,
  stays a `V`. A parameter keeps `V` as its type, so slots, closures and callers are as they were.

The runtime's own storage is not checked for overlapping access (`@exclusivity(unchecked)`), which was a third of what
was left. On an M1 Pro, `swiftc -O` as apps are built, before and after: reactify's suite 0.55 s and 0.13 s for 300 runs,
11 MB and 4 MB; the tree (200,000 nodes) 1.45 s and 0.45 s, 103 MB and 43 MB; the search 3.58 s and 1.02 s.
Not taken: `-wmo`, which gave little more after this, and took more than eight minutes on one core and 5 GB for the
example app, two minutes in parts. What is left is mostly reference counting, and lists, whose numbers are each a `V`.

**What a screen's time goes on (2026-12-31).** The same, asked of an app: a table of 200 rows, five labels to each, built
in the Apple TV's simulator (`demo=rows`), took some 395 ms, and field reads were little of it. A profile
said what was:

- **UIKit's label, half of it.** Each thing set on a `UILabel` (words, face, colour, side) has it work the whole label
  out again, and each move or size asked how large it is. `OutlinedLabel` keeps what is set, gives it to UIKit in one
  attributed string as the label is next laid out, and is placed then. How wide a line of one face is, is asked of Core
  Text (`lineWidth`): the same, to the point, as the label says, compared over six faces, 21 sizes and 17 texts at the
  scales of a TV and a phone, in a fifth of the time; words that another face draws some of are still the label's to
  measure. (Words' width was measured before with a `.kern` of 0, which UIKit takes for no kerning at all: wider than
  they are drawn, by up to a twentieth.)
- **Lists copied whole at each item added, an eighth.** A list made by adding at one end of another, or by taking its
  first off, shares its storage (`Spine`), as Scala's do.
- **Closures.** One was three objects (its function, what it holds, and the two together), and each call made a list of
  its arguments. It is one object, its function made once (`SwiftClosures`, `SwiftNames`, `RtCall`), and is handed its
  first two arguments as they are. One that holds nothing is the same object each time, as the JVM's is: two made at one
  place are then equal, and a `Var` given both holds one.
- **Counting references that needed none.** A field's read held and let go of the object, and of its shape: the rare
  cases are in functions of their own, and a shape is plain memory. The fields are in the object itself, one trip to
  memory; a value is 16 bytes and not 24, its text apart.

The 200 rows take some 210 ms, a frame that moves 32 rows 97 µs where it took 214, a value that another follows is
changed in 1.3 µs and not 2.4. What is left is mostly UIKit's: making labels, adding them, drawing them.

### Deployment size, AnimationExample, as it stands

| platform | what ships | size |
|---|---|---|
| web (dev) | `main.js` | 1.88 MB raw, 230 KB gzip, 155 KB brotli |
| web (release, Closure) | `main.js` | 375 KB raw, 97 KB gzip, **77 KB brotli** |
| Roku | the channel zip (BrightScript + assets) | **331 KB** (App.brs 250 KB, runtimes 46 KB, before zip) |
| Android | `everyui.apk` (debug-signed, R8) | **423 KB** (classes.dex 260 KB; was 2.25 MB / 5.98 MB before R8) |
| tvOS | `EveryUI.app` | **1.55 MB** (binary 1.06 MB, 0.92 MB stripped; Swift runtime is the OS's) |
| iOS | `EveryUI.app` | **1.55 MB** (the same binary, iOS SDK) |
| desktop (JavaFX) | `everyui-desktop`, a GraalVM native image | **28.6 MB**, one self-contained binary (JavaFX's native libraries ride inside; links only libc and libz); was 14.6 MB of jars plus a JRE |
| assets, every platform | 3 images + 3 fonts | 501 KB (Material Icons alone 357 KB) |

The web figure is larger than the 97 KB release measured for the first slice
because the app now carries youi's whole component model, task DSL and
reactify.

### The desktop as a native binary (2026-09-13)

`tools/desktop-native.sh` builds the JavaFX backend with GraalVM `native-image`
into `desktop/out/native/everyui-desktop` and holds it to the same checks:
the frozen frame matches the golden (0.096 px) and it runs at 62 fps under Xvfb
— `tools/check.sh --native`. What it took:

- **No AWT.** The screenshot used `javax.imageio`; native-image on Linux does
  not take `java.desktop` gracefully, so the desktop writes its PNG by hand
  (`Png`, 40 lines over `java.util.zip`).
- **JavaFX's reflection, JNI and resources** come from GraalVM's tracing agent
  (`--trace`: a frozen run and a short live run under Xvfb), kept in
  `desktop/native-config/reachability-metadata.json` (25 KB). Rerun it when the
  app touches more of JavaFX.
- **`-Os`**: 23.5 MB against `-O2`'s 36.8, at the same frame rate (JavaFX 21);
  28.6 MB on JavaFX 26.
- **Self-contained, verified.** `ldd` lists libc and libz only; run with a fresh
  `HOME`, JavaFX reports every native library "loaded from resource". Build time
  19 s.

### Toolchain — the latest of everything (2026-09-13)

| | version |
|---|---|
| Scala | **3.10.0** (decided 2026-09-13: the RC then, the final when it landed; RC3 on 2026-09-28, 3.10.0 on 2026-11-09) — 3.9 needed no change; 3.10 needed two emitter cases, below |
| sbt | **2.0.12** (2.1 is at M3) |
| Scala.js | **1.22.0** (3.9 emits IR 1.22; the linker had to follow): sbt-scalajs for the published `everyui-web` and `everyui-network`, scala-cli **1.17.0** for the example bundle |
| JavaFX | **26.0.2** |
| GraalVM | **25.3.4** (Oracle GraalVM, JDK 25.0.4.1; sdkman default) |
| Android | build-tools **37.0.0** (R8 8.10), platform **android-37.0** (Android 17), target SDK 37, min 30 |
| RoboBrowser, spice, reactify | local snapshots / source, as before |

**What 3.10 changed for the compiler.** Two of its breaking changes alter the
TASTy the emitter reads: the `Rich*` wrappers became extension methods in the
primitive companions (`Int.until(0)(n)`, `Double.compare(a)(b)`, `Double.abs(a)`
instead of `intWrapper(0).until(n)`), and `k -> v` became a call of a top-level
`->` instead of `ArrowAssoc(k).->(v)`. `RokuEmitter` (and so `SwiftEmitter`,
regenerated) recognises both shapes — `isPrimitiveExtension`, restricted to the
wrapper methods it translates, since the same companions also hold the
implicit widening conversions the generic path already handles — so it reads
3.9's and 3.10's TASTy alike. Everything else in 3.10's notes (strict-equality
pattern matching by default, `with` as a type operator, `any2stringadd` gone)
passed without a change in our code or reactify.

Re-verified on 3.10.0-RC2: JVM golden, Roku emit (0 gaps, brighterscript
clean), web frame, desktop frame (JVM and native), Android frame on the
emulator. tvOS/iOS re-verified the same day (spike, frames), and the Roku (acceptance,
frame at 32×, 59.9 fps).

### R8 on the Android build (2026-09-13)

`android/packageApk` now runs R8 (it ships inside build-tools' `d8.jar`) in
place of D8: whole-program shrinking from the one class the manifest names,
then dexing. 5.98 MB of dex became 260 KB; the APK 2.25 MB → 423 KB; the frame
still matches the golden and the Google TV Streamer still holds 59.9–60.0 fps.
Two Scala-specific traps, both now rules in `android/proguard-rules.pro`:

- **Lazy vals.** Scala 3 reads a `lazy val`'s cell through a VarHandle the
  class initialiser finds *by name*. For a stdlib companion that
  `scala.package$`'s initialiser merely touches (`BigInt$`, `BigDecimal$`),
  no instance is live, so R8 removed the cell but kept the lookup — a
  `NoSuchFieldException` in `<clinit>`. `-keepclassmembers` needs a live
  instance and does not apply; an unconditional `-keep` pinned every class with
  a lazy val (233 KB → 1,045 KB). The precise rule is conditional: wherever a
  `$lzyHandle` survives, keep its `$lzy` cell, by name.
- **Trait super calls.** R8 merges a trait into its only implementor. A Scala
  `super.m()` reaches the parent trait through a super accessor that D8 lowers
  to `invoke-super` on that parent; after the merge it targets the child itself
  and recurses until the stack overflows (`UIExampleScreen.init →
  UIScreen.init`). `-keepnames interface **` pins every surviving interface
  against merging: +61 KB, no recursion.

The build writes R8's `seeds.txt`, `usage.txt` and `mapping.txt` next to the
dex (`target/out/…/everyui-android/apk/`), which is how both were found.

**The collector's cost, brought down (2026-09-13).** The first collector marked
through a `Set` of identifiers, swept a registry of weak references, and made a
`WeakObj` for every allocation: 4–5 ms of every 16.7 ms frame. Now every
instance sits on an intrusive doubly-linked list (unowned links, unlinked in
`deinit`, so acyclic garbage still goes the moment reference counting drops it)
and carries a mark epoch; a pass is one traversal stamping the epoch and one
walk of the list clearing what it did not stamp — no allocation, hashing or
weak load per object. And the frame driver runs it only when the allocations
since the last pass are worth a walk of the live graph (a quarter of it, at
least 2,000).

| | before | after |
|---|---|---|
| one pass over ~8,400 live instances | 4–5 ms | 2.6–3.4 ms |
| passes per second, live | 60 | 1–8 (the example allocates 20–300 instances a frame) |
| cost per frame, amortised | 4–5 ms | **0.05–0.35 ms** |
| the spike's probe: 200 suite runs, a pass each | 555 ms | 349 ms (a single pass over 77,200 garbage: 44 ms, was 68) |

Still 60.0 fps, still 0 growth. Remaining lever if a bigger app needs it: a
generational pass (young objects plus a remembered set) so a pass no longer
walks the whole live graph.

## EveryUI: the rename, the icons, and no Python (2026-09-13)

**The rename.** `universal.*` → `everyui.*` in every source root; sbt modules
`everyui-*`; the native binary `everyui-desktop`; app labels, the Android
package and Apple bundle `com.outr.everyui`, the Roku channel title, log tags,
scripts, docs. The emitted goldens did not change (package names never reach
the output). `youi.*` stays what it is in AnimationExample's header: that is
youi's example reproduced as the reference, not our branding.

**Icons.** `sbt makeIcons` (`project/Icons.scala`, rendering the SVGs in
`work/logo/svg` with `rsvg-convert` and composing with AWT) writes every
platform's icon from the logo: the mark alone at 256 px for the web favicon and
the desktop window icon (`assets/images/everyui-mark.png`); Android launcher
icons at five densities and the TV banner (`android/res`, compiled by aapt2
into the APK; `android:icon`/`android:banner` in the manifest); Roku channel
icons and splash screens at fhd/hd/sd (`roku/images`, declared in the manifest
by `emitRoku`); the Apple asset catalog (`swift/app/Assets.xcassets`: the iOS
1024 icon, the tvOS App Icon at 400x240 @1x/@2x, App Store 1280x768, Top Shelf
1920x720 and 2320x720), compiled into the bundle by `actool` in
`tools/tvos-run.sh` and merged into the plist. Verified on the desktop (window
icon), the web (favicon) and the Android emulator (launcher icon and banner
resolve); the Apple and Roku icons are wired but unverified until the Mac and
the Roku are back.

**No Python.** Tooling is Scala now:
- `checks/` — `everyui.checks.Checks`, one CLI behind `tools/check.sh` and the
  device scripts: frame extraction and comparison, the font table, frame-rate
  floors, the Roku gap meter, sideloading, console capture, Android waits, the
  suite-line extraction the acceptance script needs. Run from the classpath
  `sbt checks/checksClasspath` stages.
- `sbt makeIcons` — the icons, above.
- `SwiftEmitter.scala` is no longer checked in: `project/SwiftEmitterDerivation.scala`
  derives it from `RokuEmitter.scala` at build time (a source generator on the
  compiler project) by the replacements in `compiler/swift-derivation.txt`, a
  plain record file. Each replacement must match exactly the number of times the
  table says, so a change to the Roku emitter that moves a template fails the
  build. The first generated file was byte-identical to the last checked-in one.
The shell scripts remain as thin drivers (Chrome, adb, ssh, simctl); moving the
orchestration itself into sbt tasks is the next tooling step if wanted.

## The animation must visibly move — the motion check (2026-09-13)

A frame-rate line proves the tick loop runs, not that pixels change: a backend
whose `setX` did nothing would still report 60 fps. And a device left on the
`--freeze` build after a check sits on one frame by design — which is exactly
what a screen showed once (the Roku after a manual frozen sideload). So every
live check now also takes two screenshots a second apart and requires at least
1% of pixels to differ (`Checks motion`, a channel off by >12/255 counts), and
the device scripts leave the live build behind. Measured: Roku 7.5%, tvOS 6.4%,
iOS 22% (the phone shows a smaller, faster-moving region), Android 4.3%,
desktop 5.4%, web 5.4% — at 59.9–62 fps everywhere.

Screenshots per platform: the Roku's developer page (`plugin_inspect`),
`simctl io screenshot`, `adb screencap`, ImageMagick's `import` inside the Xvfb
session, RoboBrowser (a second capture a second before the last).


## Input: events and focus, one model on every backend (2026-09-13)

youi's `Events` over the render seam, and a focus model the platforms do not share, kept in the shared layer:

- `component.event.pointer.{down, up, move, enter, leave}` and `event.click` are reactify `Channel`s of a
  `PointerEvent(x, y)` in the render root's coordinates; `event.pointer.over` is a `Val`. Each channel listens on the
  node only once something asks for it. `event.key.{down, up}` carry a `KeyEvent(key)` while the component has the
  focus.
- Keys are named as the web names them, everywhere: `Enter`, `Escape`, `ArrowUp`…, `MediaPlayPause`, or the
  character typed. A remote's OK is `Enter`, its back is `Escape` (and is also left to the platform, so Back still
  leaves a Roku channel, a tvOS app, an Android activity).
- `Component.focusable`, `focused` and `focus()`; `everyui.focus.Focus` holds the focused component and routes every
  key to it: `Enter` clicks it, an arrow moves the focus to the nearest focusable component that way (the distance
  along the arrow plus twice the drift off it). A click on a focusable component focuses it. That is the same spatial
  navigation for a Roku remote, a Siri Remote, an Android TV D-pad, a keyboard and a TV browser — no platform focus
  engine is used (tvOS views stay out of UIKit's, so its presses arrive as keys).
- The seam grew two members: `RenderNode.onPointer(kind, f)` and `Platform.onKey(f)`. Web: DOM `pointer*`/`click`
  and `keydown`/`keyup` on the document. Desktop: JavaFX mouse handlers (`pickOnBounds`, so transparent panes hit)
  and key filters on the scene. Android: one touch/hover listener per node (an up inside the view is a click), the
  activity's `dispatchKeyEvent`. Roku: no pointer; `AppScene.onKeyEvent` → the generated runtime's `RtKeyEvent`
  → the hook `uiOnKey` set. tvOS: no pointer; `pressesBegan/Ended` → `uiKeyEvent` → the hook.
- `Component.parent` (kept by `ContainerFeature`) and `absoluteLeft/Top`, for the focus geometry.
- The key hook answers whether the focus layer took the key, so the platform leaves it be (the browser does not
  scroll on an arrow that moved the focus). With nothing focused, the first arrow focuses the first focusable
  component; a screen that was swapped out keeps its components, so only components under `ui` count.

`demo=input` (`everyui.app.InputDemo`): three focusable boxes; with `probe=1` it drives `Focus` itself and prints
`[ui] input ok focus=a focus=b click=b focus=a`. tools/check.sh runs the probe on the web, the desktop, Android and
tvOS, then real events: DOM keyboard and pointer events through RoboBrowser (`webcheck/WebInput`), the D-pad and a
tap through adb — both must reach the same channels (`focus=c click=c`, plus `enter c`/`leave c` where there is a
pointer). Verified 2026-09-13 on the web, the desktop and the Android emulator; the Roku (off) and the Apple TV
simulator (the Mac dropped off the network) compile clean and are not yet run.

## Screens, scrolling, and the rest of what a dashboard needs (2026-09-13)

What the DataWrangler dashboard's port asked of the shared layer, each on every backend:

- **Screens.** `ScreenManager` holds several screens and shows one at a time: each is init'd and loaded once, on
  its first showing, and activated after the last is deactivated. Showing a screen pushes its path; the browser's
  back and forward show the screen claiming the new path (`PathActivation.matches`, so `/run/<id>` is one screen);
  `run(first, others*)` starts on the screen claiming the page's path. The seam: `Platform.path`, `pushPath`,
  `onPath` (the DOM's history on the web; off it, the screen manager keeps its own and leaves the platform's path
  history, everyui.app.PathHistory, to an app that listens to its path).
- **Scrolling.** `ScrollContainer`: a viewport over `content`. The web scrolls the node itself (`overflow: auto`,
  so the browser's scrollbar, wheel, touch and keys); every other backend clips the node (`RenderNode.setClip`)
  and the shared container shifts the content on the wheel (`event.pointer.wheel`), a drag, or the arrows and page
  keys while focused. `Platform.nativeScroll` says which. What is out of view is not drawn: the web hides it from the
  page (`RenderNode.setCulled`), the rest mark it (`Component.scrollOut`, a flag of its own, so `visible` stays the
  app's), and its node is shown only where both have it shown. What asks whether something is drawn asks
  `Component.notHidden` (`shownNow` untracked, `showingNow` to follow); what the app said, `saidShown`.
- **Text.** `Icon`, a text view over a Material Icons glyph. `Component.tooltip` (the DOM's `title`, a JavaFX
  `Tooltip`, Android's tooltip text; nothing on a TV). `TextView.whiteSpace` defaults to `NoWrap`, which is what
  every node starts as; `Normal` with an explicit width wraps on the web. Roboto Mono joins the bundled faces
  (`Faces.RobotoMono`, registered by every runtime) for logs. A text view applies the font defaults to its node on
  construction, so a view that never sets a font still lays out by the shared line box.
- **Layouts.** `HorizontalLayout(spacing, middle = true)` centres a row's children on its tallest.
- **Colour.** `Color.withAlpha`; a translucent background reaches the node as `#rrggbbaa` (a dialog's dim sheet).
- **Pointer.** `PointerEvent.consume()` keeps a click from the components underneath, so a button's click is not
  also its card's.
- **Platform.** `openUrl` (a new tab, the desktop browser, an Android intent), `copyText` (the clipboard).

The dashboard itself (datawrangler `ui/`) is the reference use: five screens, dialogs on a `Modal` sheet, tables,
toggles, a run history that loads when opened, a log that follows, and every daemon action, all over the live
channel. tools/check.sh is unchanged and green.

## The widget layer, and the platform's identity (2026-09-14)

The DataWrangler dashboard's port left a lot of widget code in the app that belongs in the framework. It moved
into `shared/` — every backend compiles it, the Roku channel emits it with no gaps — and the dashboard went from
1,518 lines to about 900, all of them about the dashboard.

- **Icons.** `everyui.font.MaterialIcon`: every glyph of the bundled face, by name, generated from the font's own
  codepoint table (`tools/MaterialIcons.scala`; `assets/fonts/MaterialIcons-Regular.codepoints`). The emitter's
  reachability pass keeps only the icons an app names. `MaterialIconView(icon, size)` draws one, as youi has it.
- **Theme.** `everyui.theme.Theme`: the palette the widgets default to, as `Var`s an app sets once.
- **Widgets** in `everyui.component`, each a few lines over `Container` and the seam: `TextView(text, size,
  colour)`, `TextView.bound(...)`, `TextView.wrapped(text, width)`; `Button`, `IconButton`, `Choice`, `Chip`,
  `Checkbox`, `ProgressBar`, `Bars` (a trend or a sparkline), `Table[T]` with `Column`s, and `Dialog` on the
  `Modal` sheet (youi's Modal: one at a time, a click on the sheet or Escape closes it; the body scrolls when
  taller than the screen leaves room for).
- **Screens.** `ScreenManager.host` is where the screens go (`ui`, or a region under an app bar);
  `ScrollScreen` gives a screen a stacked, scrolling `body` and a reactive `heading`; `Tab` is a screen's name in
  an app bar. `everyui.util.Clock` ticks once a second from the frame loop, so a bound duration counts;
  `everyui.util.Format` has the time, span and count formats.
- **The platform.** `Platform.kind` is a `PlatformKind` (Web, Desktop, Android, Roku, TvOS), and what the platform
  can do is asked separately, since a TV browser is Web with a remote and a tablet is Android with touch:
  `Platform.pointerSupport()`, `touchSupport()`, `remoteNavigation()`, `keyboardSupport()`. The web reads the
  user agent, the touch points and the pointer media query; Android asks the UI mode, the touchscreen feature and
  the keyboard configuration; a Roku and an Apple TV are a remote and nothing else.
- A frozen frame (tools/check.sh) now waits for the faces to load before it measures, which the live path
  already did in effect; the check was racing the icon font.

DataWrangler's `ui/` is now a Scala.js module of its own sbt build (sbt 1.12 has sbt-scalajs; EveryUI's sbt 2
build does not), taking EveryUI's and reactify's sources as source directories until they are published.
`sbt ui/webBundle` writes `ui/out`, which `docker/stage.sh` ships.

### The second pass: what the layouts carry (2026-09-14)

youi's layouts were already here; what was missing around them was what made the dashboard verbose:

- A container given a layout sizes itself: its height always, its width when the layout `fitsWidth()` (a row,
  a column; not a flow or a grid, which wrap to the width they are given). `padding` keeps the children in from
  the edges and counts toward the content extents. `Row(spacing, middle, padding)(children*)` and
  `Column(spacing, padding)(children*)` build the common cases in one call; `GridLayout` joins the three.
- `children.bind(values)(render)`: the children follow a reactive list of *data*, rendered again when what it
  reads changes. Data, not components: a component built inside the tracked expression makes its own
  measurements dependencies, and the list rebuilds itself forever (the first port did exactly that, and the
  page's script thread never came back).
- `TextView.optional(value)`: a line that is out of the way, with no height, while there is nothing to say.
- A screen declares a `pattern` (`/run/:id`) and reads `parameter("id")`; the manager's path matching and the
  query fall out of it.
- `demo=widgets` (`everyui.app.WidgetsDemo`) builds every widget on one page and logs its size — the desktop's
  stack dump is how a stuck layout is found.
- The emitter prunes a module's unreferenced lazy vals (the icon table is 2,231 of them; the Roku channel
  carries the three the demo names). BrightScript names are case-insensitive, so the icon generator drops a
  name that repeats in a different case.
- One class per file: the layouts, the button family, the events, the modal, the bar, the table column, the
  easings, the font face, the derived position each have their own.

The dashboard is at 786 lines, with no size bindings, no path parsing, and two clear-and-refill blocks left.
## NaboTV's sign-in screens, and what they needed (2026-09-14)

NaboTV is EveryUI's primary target: it has to ship everywhere. Its port starts with the sign-in screens, built and
driven on the desktop first. The app lives in the NaboTV repo (`app/everyui/src`, one source tree for every platform,
and `app/everyui/desktop` for the desktop launcher; `sbt appDesktop/run`). What the screens needed from the framework:

- **Text fields.** `TextInput(label, secure, width)`: a labelled field whose `value` binds both ways and whose Enter
  fires `submitted`. It is the platform's own field — an `<input>`, a JavaFX `TextField`/`PasswordField`, an Android
  `EditText` — behind `InputView` and a new node, `Nodes.input(secure)`, so typing, the caret, selection, the
  clipboard, autofill and an input method are the platform's, as the web backend's argument for the DOM already
  said. The shared focus drives the native one (`focusInput`), and a click on the native one takes the shared focus
  (`onInputFocus`). Where there is no field of its own (`Platform.nativeInput()` false: a Roku, an Apple TV) the
  field shows its value and asks the platform keyboard for a new one (`Platform.editText`); **those two runtimes are
  still stand-ins** that return nothing.
- **Where the keyboard is on the screen, Enter edits.** With a keyboard at hand (`Platform.keyboardSupport()`) the
  focus on a field is the caret. Without one (a TV remote, a phone) the focus only lights the field; Enter or a tap
  starts `editing`, which brings the on-screen keyboard up, and the keyboard's Done or Back ends it (`onInputDone`),
  as the Flutter app's TV fields do. On Android the `EditText` (`FieldView`) takes no focus and no touches until then:
  a TV hands the first focusable view the focus as a window opens, and Google TV brings the keyboard up with it.
  Verified on the Google TV Streamer with its remote. `--remote=true` (or `--keyboard=false`) on the desktop launch
  tries the same behaviour in a window.
- **Android lays out in density units.** The root is scaled by the display's density, so a 1080p TV is a 960x540
  layout, as its own apps have it, rather than 1920x1080 at half the size. A launch that pins `viewport` stays 1:1,
  which the frame checks do. Android also loads images from the network now, and starts at `--es path`.
- **The focus scrolls into view.** A `ScrollContainer` scrolls the least that shows a component the focus lands on
  under its content: a remote has no other way to reach what is below the fold.
- **Shared packaging and launchers.** `AndroidApk` (in the sbt-everyui plugin) is the APK build (R8, aapt2, zipalign,
  apksigner) that `android/packageApk` and an app's build both call. `EveryUIActivity` is the activity an app extends, as
  `Desktop.launch` is the desktop's launcher, and the example's own `MainActivity` moved to `app/android`.
- **Keys a component keeps.** `Component.keepsKey(key)`: a focused text field keeps Enter and the keys along its
  line, so the arrows move the caret rather than the focus. Tab now moves the focus on in tree order.
- **Borders.** `borderColor` and `borderWidth`, drawn inside the box so a border never changes a size: an inset
  shadow on the web, a Region border on the desktop, a drawable stroke on Android. A Roku Rectangle has none.
- **Button styles.** `ButtonStyle` (Filled, Tonal, Outlined, Text) replaces the `primary` flag; a button takes an
  icon, a text size its padding follows, `enabled` (muted, still in place) and `minWidth` (content centred).
- **Settings.** `Platform.setting(name)` and `saveSetting(name, value)`: localStorage, the Java preferences store,
  SharedPreferences. The Roku registry and tvOS UserDefaults are not wired yet, so a session does not survive a
  relaunch there.
- **The UI thread.** `Platform.later(f)`: the desktop's and Android's HTTP clients answer on their own threads, and
  a reply has to reach the components on the UI one. (DataWrangler never saw this: the web has one thread.)
- **App faces.** `Faces.register(face)` adds an app's font (NaboTV's Roboto); `Theme.family` makes it the default
  for text made after it is set. The web adds a registered face through the FontFace API and waits for it. The Roku
  and tvOS runtimes still pick faces by family in their own tables, so registered faces are not used there yet.
- **The rest.** `Platform.deviceName()`; `Image` accepts a URL (the desktop loads it in the background); the desktop
  wraps text (`whiteSpace = Normal`), which it silently did not; `--path=` starts the desktop at a screen as a page's
  address would; `Desktop.launch(args, title, icon)(run)` is the launcher an app's `main` calls, and the example's
  own `DesktopApp` moved to `app/desktop`.

Two bugs the screens found: `MaterialIconView` let its text feature reset the node to the default family at 16px, so
the desktop drew icons in the system font and the web drew every icon at 16px whatever size was asked for; and
`ProgressBar` sized its fill from its constructor width, so a bar whose width was bound later never filled. The Roku
emitter cannot capture a lambda's parameter inside an anonymous class built in that lambda
(`glyph.map(g => new MaterialIconView(g) { ... })` emits a free `g`); build the instance, then configure it.

## Themes and languages, as core features (2026-09-14)

Both went in before any more of NaboTV was ported, because retrofitting either into finished screens means touching
every string and every colour again.

**Themes.** `Theme.palette` was already a reactive `Var[Palette]`, so a theme change re-colours every binding that
reads `Theme.x()`; the work was making sure nothing reads one only once. A default like `Var(Theme.accent())` is
already live (reactify tracks it as a binding until something assigns the Var); the one real capture was
`IconButton`'s colour parameter, now a live `tint` with an optional override. `Palette.extras` carries an app's own
named colours (NaboTV's gold, amber, cyanDim, backgroundTop) and `Theme.extra(name, fallback)` reads them. NaboTV maps
the server's theme JSON (the Flutter palette's names) onto the palette (`NaboTheme.palette`), keeps the choice on the
device, and puts it on before anything is built; the signed-in placeholder offers `/api/themes` and switches live.

**Languages.** `everyui.i18n`:

- `Strings`: the current language's messages. A read (`Strings("signIn")`) is reactive, so text bound to it changes
  language when `Strings.use(language)` loads another; a key the language lacks falls back to the template language.
  Translations are ARB files among the app's assets (`/l10n/app_<code>.arb` by default), loaded with
  `Platform.readText` before the app builds (`Strings.start(template, current)` in the manager's `load`).
- `Arb.parse` and `Icu.format`: ARB messages (metadata skipped, escapes resolved) and the ICU subset app translations
  use — placeholders, plurals with `=n`/`one`/`other` and `#`, selects, nested. Written with substrings and comparisons
  only, so the Roku emitter carries them; `demo=widgets` logs `i18n ok` after checking both.
- `tools/Arb.scala` generates an app's typed accessors from its template ARB: one `def` per message, an `Int` parameter
  where the ARB declares one. NaboTV's `nabo.l10n.Tr` has 1,811.
- `Direction.rtl`: a right-to-left language flips it. The platform takes it at its root (`Platform.setDirection`: the
  page's `dir`, the Android root's layout direction, each JavaFX field's orientation), rows, flows and grids mirror, and
  every container is laid out again (`Container.relayout`). `TextView.align` is logical (`TextAlign`: Start, Center,
  End) and each backend resolves it against the direction.
- `Language(code, native, english, rtl)`, and `Platform.language()` for the device's.

Text that should follow a language change has to be bound: `TextView.bound(Tr.x)`, `button.label := Tr.x`. A value
passed where a plain `String` is taken is read once, when the component is made, which the Streamer showed on the
pairing screen's links before they were bound.

EveryUI's own components say nothing in English alone: every word they show or say (a composer's "Message", the image
viewer's "Download image", a media track's language, the channel of a push that names none) is in `Words` in its
eleven languages. And what they say in those words follows a change of language after they are made (2026-11-30): a
`Command`'s label is read as it is asked for, so the tab menu's commands and a menu entry made of one follow it; an
`IconButton`'s tip, a `SendButton`'s labels, a date field's and a skip link's label are taken by name and bound; a
`Composer`'s `words` are read where they are said; and the long-lived tips and screen-reader names are bound
(`:=`) rather than set once. A label an app gives as words of its own language follows it the same way; one given as
plain words stays as it was given.

Verified on the desktop and the Google TV Streamer: the language screen first on a new device, German, Italian,
Traditional and Simplified Chinese (the platform fonts fill in the glyphs Roboto lacks), and Arabic mirrored (the pairing
row, right-aligned labels, a field's caret starting at the right, which needed `android:supportsRtl` in the manifest).
Themes switch live and survive a relaunch.

Not yet: the Roku and tvOS runtimes read no packaged text (`readText` returns nothing, so keys show), set no direction
and align no labels; right-to-left in custom components that place children by hand is theirs to mirror; dates and
numbers are not localised.

### What moved up from NaboTV (2026-09-14)

As with the dashboard, what the sign-in screens had built for themselves and any app would want went into the
framework, so the app keeps only what is NaboTV's:

- `FormScreen` (`everyui.app.screen`): a form on a card in the middle of the screen — header, fields, the error or
  notice, actions, links, scrolling when short, `busy`, a notice carried from the previous screen, the first focus —
  with `field`, `primary`, `secondary`, `link` and `note` whose words follow the language. NaboTV's `AuthScreen` is
  the logo, "Please wait…", and asking its server.
- `Centered(width)(child)`; `Notice(text, tone, width)`; `Button.bound(words, …)`, `TextInput.bound(label, value, …)`
  and `TextView.paragraph(words, width, …)`, each following what it reads; `ImageView(source, height)` scaled to a
  height; `Column(spacing, padding, center)`.
- `Format.countdown(millis)`; `Language.best(tag, supported, fallback)` (script, region, then language, with Taiwan,
  Hong Kong and Macau as Traditional Chinese); `Strings.remember` and `Strings.remembered`.
- `Network.postJson[Request, Response](url, request, headers)`, failing with `HttpFailure(status, body)` for the app to
  read its own error format from.

## Focus, as a core contract (2026-09-14)

NaboTV's Flutter app struggled with focus more than with anything else (its docs/ui-base-design.md: screens where
nothing had the focus after loading, zones that swallowed the keys running the other way, one-way doors, focus lost
on returning). EveryUI makes those shapes unwritable rather than patched per screen:

- **Every screen and dialog names its default focus.** `UIScreen.defaultFocus()` is abstract, and `Dialog.show` takes
  the component to focus, so a screen or dialog without one does not compile. The manager focuses it on every
  activation; a default not on screen yet (behind a loading state) takes the focus when it appears, unless the person
  has already moved it. Back returns to a screen with the focus where it was.
- **Layouts decide where arrows go.** `Layout.neighbour(container, children, from, direction)`: a row answers Left and
  Right (mirrored right to left), a column Up and Down, a flow or grid moves along a row and to the nearest item in the
  next. Moving the focus walks up from the focused component to the first container whose layout has a neighbour that
  way and enters it on its nearest line, most in line with where the focus was. A container without a layout looks
  among its own children by position, anything in line before anything aside, measured edge to edge. A container can
  state an exit (`exitFocus(direction, target)`) or stop the arrows at its edge (`stopFocus(directions*)`).
- **A dialog keeps the focus.** `Focus.scope` is the open dialog while one is up, so arrows never reach what it covers,
  and closing it returns the focus to where it was.

The theme list on NaboTV's placeholder home was the case that showed the old centre-to-centre search was wrong: with
buttons of different widths, the next button's centre could be farther than one a row up, so Right went up.

**Roku, running the widgets demo on the device for the first time** (the checks only compile it). What it took:

- **String literals.** The emitter wrote carriage returns and tabs raw into them, which the device refuses; they are
  now spliced as `Chr(13)`, `Chr(9)`.
- **`Map.getOrElse(key, default)`** was emitted as Option's; it is now `_mapGetOrElse`, with a Swift twin.
- **Shared code avoids** `Option.toList` (it is `.toList` on `invalid`) and a `def` nested in a method (not emitted).
- **The page collapsed into its corner** for two reasons. A `super` call forced its by-name argument, so every
  `size := contentWidth()` that went through an override became a one-off value; super-call arguments are now emitted
  against the super method's parameters. And `MaterialIconView(size)` overwrote `Component.size`, since a class is one
  flat associative array there; the parameter is now `points`, and the gap meter reports any constructor parameter
  that shadows an inherited member.
- **Keys did nothing.** A statement in an object's body is never run, and `Focus` took the platform's keys in its
  body. `ui` now calls `Focus.listen()`, and `Direction.set` replaced a body `attach`.
- **The background stayed white.** The root is a Group, so `ui.backgroundColor` now colours the scene's full-screen
  rectangle.
- **The stack is about 130 frames.** A reactive hop costs a dozen of them, and reactify's `Val` stored the overflow
  and rethrew it on a later read, so the failure surfaced far from its cause (now fixed in reactify). Opening a
  dialog overflowed it, because measuring a container fired each child's `measure`, one trigger per level.
  A container now refreshes everything under it in one loop, deepest first, and `Focus.candidates` walks with a
  list rather than recursion. Keep tree walks iterative in shared code.
- **No borders.** A SceneGraph Rectangle draws no edge, so every ring-style focus was invisible. The Roku
  `RenderNode` now draws a square border as four edge rectangles that follow the node's size, and a rounded one as a
  tinted 9-patch (see "NaboTV on the Roku").

With those fixes the page lays out as on the desktop (677×593 against 682×597). Arrows follow the layouts, a dialog
keeps the focus, and Back closes it and returns the focus. `i18n ok` passes.

The focus looks needed two more fixes, on every platform. A checkbox showed focus as the `raised` colour, invisible on
a dialog, so it now gets the accent ring. A chosen `Choice` did not change on focus at all, so it now turns to the
text colour as a filled button does.

### NaboTV on the Roku (2026-09-14)

`sbt appRoku/emitRoku` in the NaboTV repo builds the channel with `project/RokuChannel.scala`, shared with this build
the way `AndroidApk.scala` is; `compiler/compilerClasspath` hands an outside build the compiler. Getting NaboTV's own
code through took these, all in EveryUI:

- **Platform on the Roku:** packaged text (`ReadAsciiFile`), settings (the registry), the device's locale and name,
  and `Platform.parseMessages`, which parses a translation natively into a keyed table. The Scala ARB parser and
  entry-list Maps took the Roku past its launch watchdog on a 100 KB file.
- **Compiler:** `toMap`, a list's `indexOf`, `String.contains`, `stripPrefix`/`stripSuffix`, rapid's `attempt`, fabric's
  `isObj`/`isStr`/`value`, `Option.toList`/`filterNot`/`forall`. `Left`/`Right` are now `RtLeft`/`RtRight`, since
  BrightScript's own `Left` and `Right` are string functions. A spliced `obj(pairs*)` passes the array itself. A
  Char argument to `indexOf`/`split` is taken as its code. A facade returning a Map is no longer read as `Map(...)`.
  A by-name constructor parameter read from a closure or an inner class is forced from its field. Each has its
  Swift twin; the Swift side is not yet run on the Mac.
- **Stack:** reactify's `fire` now propagates in one function (`propagate`: the status, the loop over reactions, the
  stop rules), so a reactive hop is about 5 BrightScript frames rather than 7 to 9. `Platform.later` on the Roku runs
  on a later turn of the event loop (a one-shot Timer), as `runLater` and `setTimeout` do, and the screen manager
  makes every screen change on a turn of its own, so the chain that asked for it is not under it.
- **Layout:** batched (`LayoutPass`). A change asks for its container to be laid out; the pass lays out the deepest
  container asked for first, in a loop, so a child's layout that resizes it asks for the parent rather than laying the
  parent out inside itself. Outside a batch the request is laid out at once; a screen's `createUI` is one batch. The
  web and desktop golden frames are unchanged.
- **Runtime loops:** BrightScript's `for each` keeps its place in the object it walks, so a callback that walked the
  same array (a reaction reading a container's children while its flow layout placed them) ended the outer loop after
  four tiles. The runtime's callback helpers (`foreach`, `map`, `filter`, …) loop by index.
- **Screen changes:** each runs on a turn of its own (`Platform.later`), in one layout pass from leaving to arriving,
  so a change asked for by a key (under the key handling, the focus, the click and the action) does not also carry
  the new screen's build and layout on the Roku's stack; Back overflowed it before. A cons pattern on a List
  (`case previous :: rest`, the screen history) tested for a linked-list cell, but a List here is an array.
- **Patterns:** `case p: SomeCaseClass =>` can arrive as a plain `Typed` pattern, which matched anything; it is tested
  by the case class's tag now. (A type pattern on a class that is not a case class still matches anything.)
- **NaboTV:** translations load before the screens are constructed, so the first table fires nothing.

**Where it is:** Link your TV runs on the Roku against the NaboTV server run locally (`server/`, port 8200), the same
backend every platform is tested against (there is no stand-in API: one that invented its own codes made the same
screen look different on two TVs). It matches the Android TV build, after these fixes in the Roku backend:

- **Scale.** Android multiplies the layout by the display's density (2 on a Google TV Streamer, so 960x540 units).
  The Roku now lays out in the same units: `uiScale()` is 2 (1 for a sideload with `viewport.txt`, the golden frame),
  and the render node multiplies positions, sizes and font sizes by it. Scaling the root Group instead drew text at
  half size and enlarged it, pixelated; the node scaling draws it at its size on the screen.
- **Typeface.** Text was measured with its face's file but drawn in the Roku system font, since the runtime named
  only three families; it is now drawn with the same file it is measured with (`uiSetFontFile`).
- **Corners.** A SceneGraph Rectangle is square. A rounded fill or edge is now a Poster behind the node's children:
  a white 9-patch tinted with `blendColor` (and `opacity` for alpha), generated by `RokuChannel.corners` for every
  whole radius up to 64 pixels and edges up to 8. SceneGraph scales a node to the panel but draws a 9-patch's corners
  at the image's own pixels, so the image is chosen in panel pixels (`uiPanelScale`, 2/3 on a 720p UI); chosen in
  design pixels, a pill's ends came out as ellipses.
- **Reachability.** A module's lazy val was emitted only when something named it, so `family` on the `Open Sans`
  object, reached through its trait (`font.family`), was dropped and the example app failed on the device; an
  override is now kept when what it overrides is reached.
- **Long division.** `.toDouble` on a Long was emitted as nothing, and BrightScript keeps a LongInteger quotient
  whole, so the pairing countdown's fraction was 0 and its bar empty; it is `Cdbl` now.

- **Arabic and Chinese.** A Roku's system font has neither, and a Label draws in one face. Text in those scripts is
  drawn in runs (`uiRichText`): each a Label in a face that has its glyphs, Roboto for Latin and the channel's
  `fonts/fallback-*` for the rest (`RokuChannel.fallbackFonts`: Noto Sans Arabic, with the ASCII and punctuation it
  lacks put in from a Latin face by `FontMerge`, since the "…" or "/" in an Arabic word is drawn in the Arabic face; and
  Noto Sans CJK SC and TC cut down by hb-subset to the characters an app's translations use and that punctuation;
  `Platform.setLanguage` picks Traditional for zh_Hant). A
  Roku Label joins Arabic letters but lays them out left to right, mirroring each word, so an Arabic run arrives
  shaped (its letters in their presentation forms, lam-alef ligatures, marks kept with their letters, brackets
  mirrored) and reversed, and a paragraph that begins in Arabic draws its runs right to left. The shaping follows
  HarfBuzz's output for the NaboTV strings checked against it.
- **Batches end on a turn of their own.** The outermost `LayoutPass.batched` lays out on `Platform.later` and then
  completes (a screen change's focus still sees laid-out positions); flushed where it closed, at the bottom of a screen
  change's callbacks, the first screen's layout sometimes overflowed the stack on a fresh launch. A language change
  (`Strings.use`) is such a batch too.
- **Type patterns.** `case c: Container =>` on a class that is not a case class matches anything on the Roku (only
  case classes carry a tag to test), so the layout pass asks components by dispatch (`requestLayout`).
- **Backgrounds.** No screen shows an empty ground: the screen manager keeps a `Backdrop` in `ui`, behind every screen
  (a screen change swaps the screen in front of it and leaves it be), showing the active screen's own `background` or
  else `Theme.backgroundImage`, the whole screen covered at the image's own proportions. NaboTV sets a theme's artwork
  there; its build converts the WebP originals to JPEG (JavaFX draws no WebP), 1280 wide for the Roku. On Android an
  image from `http://` needs cleartext allowed in the app's manifest, which NaboTV's had not: its QR never loaded, and
  the loader now logs a failed load instead of dropping it.

Still to do there: text on the Roku does not wrap (a paragraph is one line with an ellipsis), `Platform.editText`
(the Roku keyboard) is not wired, and the gap meter's one `stepSize` (animation's `TaskInstance`, reachable, never
run) remains.

## The network module — Spice as the core, on every backend (2026-09-13)

The first release replaces Sart in DataWrangler's dashboard, and DataWrangler
moves to two-way sockets (it is a real-time dashboard). DataWrangler targets the
web only; the module exists on every backend so none is left behind.

**Decision: Spice is the core.** `spice.http.WebSocket`, `DurableSocketClient`
(sequenced, replayed events, typed RPC, reconnect with backoff) and the pluggable
client implementation are exactly the protocol and the seam we need, and they are
the same code DataWrangler's server runs. One module, `network/`, holds both
HTTP and DurableSocket for now; it can split later.

Layout (`build.sbt`, `backendSources`):
- `network/src` — the portable API: `Network.webSocket(url)`,
  `Network.durable[Event, Info](url, channel, info, config)`, `Network.http(HttpCall)`.
  Nothing in `shared/` depends on it.
  The servers held to a key (`Network.origins`) are the one thing both know: their registry is
  `shared/src/main/scala/everyui/network`, since pictures and videos must refuse what the network module would, and the
  builds of this module without the shared layer compile it by itself (`pinnedSources`).
- `network/spice` + `network/jvm` (desktop), `network/js` (web), `network/android`
  (OkHttp) — Spice's own client as published, named explicitly (`SpiceHttp.use`)
  because an APK or a native image has no `moduload.list` for the classpath scan.
- `network/native` — Roku and tvOS: the platform's socket and HTTP behind the same
  `WebSocket` trait via facades (`uiSocketOpen/Send/Close`, `uiHttp`). The Roku
  side is `roku/runtime/SocketTask.brs`, an `roStreamSocket` speaking RFC 6455 in
  a Task node (the render thread cannot own a socket; `ws://` only — no TLS),
  and `HttpTask.brs` (`roUrlTransfer`). tvOS: `URLSessionWebSocketTask` and
  `URLSession` in `swift/runtime/UniversalRuntime.swift`. A server held to a key is `swift/runtime/PinRuntime.swift`'s, a
  video on one `RelayRuntime.swift`'s and what is kept sealed `SealRuntime.swift`'s, each knowing nothing of the program,
  so `swift/pincheck` compiles the three alone and checks them; what a Roku and an Apple device do differently there is in
  `roku/` and `tvos/` (`OriginPins`, `SealedBackend`, `SecureKeysBackend`).
- Notifications on an iPhone and an iPad are `swift/runtime/NoticeRuntime.swift`'s, told how each looks by
  `everyui.push.AppleNotice` (`shared/`, checked on the JVM). What one is made of, its category and its attachment, is
  `NoticeKitRuntime.swift`'s, which knows nothing of the program or of UIKit, since the notification service extension
  (`swift/extension`) is another program and is compiled with it. Both are left out of an app that uses none
  (`// @needs`), and what asks for a push token out of one that shows only its own, as the App Store asks after that.
- A video on a pinned origin on an Apple device goes through a relay in the app, as VLCKit has no way to be told of a
  header or a key: a listener on 127.0.0.1 that VLC is given in place of the film's address. The server is asked on the
  main queue, as every pinned request is, and VLC is answered on the relay's. The main queue may wait for the relay's and
  never the other way: `RelaySession.end` closes VLC's connections before VLC is stopped, since stopping it waits for its
  reads. A playlist is written again with names that mean nothing outside its session, so VLC never holds an address of
  the server's, and a `data:` key is served by the relay too, as VLC reads keys over http alone.
- `app/` — the example app, moved out of `shared/` (`shared/` is the framework);
  `app/protocol` — the demo's wire types, fabric case classes with `RW.gen`,
  compiled by the app and by `server/`.
- `server/` — `/durable`: a real `DurableSocketServer[String, Tick, ClientInfo]`
  with a ticker and an RPC (`echo`, `drop`). `--host=0.0.0.0` for devices.

**Wire types are fabric case classes, never hand-built JSON** (the user's rule):
`Tick`, `ClientInfo`, `DemoRequest`, `DemoResponse` with `given rw = RW.gen`.

### What the emitter needed for Spice's durable client (Roku, tvOS)

The spike (`network/emitRoku`, the loopback probe `NetworkProbe`, golden
`network/expected-output.txt`) sized it; all of this is in `RokuEmitter`:
- **Reachability**: only what `main` reaches is emitted — a class is live when
  constructed or an ancestor of a live class, a member when reached on a live
  class; a call into a never-constructed type becomes `RtDead`. It dropped the
  file-transfer facet (and its java.nio) untouched, and shrank the app channel
  by 44 KB. A library emitted alone (no `@main`) keeps everything.
- **Shims** for the libraries left out of the TASTy, runtime-neutral names in
  both runtimes: rapid's `Task` (`RapidTask_*`: a continuation-passing task on
  one thread, `sleep` on a SceneGraph Timer / the main queue, `sync` only for a
  task that completes at once), fabric's `Json` (native JSON values;
  `ParseJson`/`FormatJson`, `JSONSerialization`), fabric `RW` (the emitter
  decides each codec as fabric's implicit search and `RW.gen` would, the macro's
  expansion not being in the TASTy: `_rwGen` for a case class, `_rwNamed` for
  an enum or case objects, `_rwPoly` for a sealed trait or `RW.poly`,
  `_rwVia` for `RW.string`/`RW.from`, with Option/List/Set/Map wrappers; a
  shape it cannot follow is a gap; FabricCodecSpec holds them to the JVM's
  JSON), scribe, `ConcurrentHashMap`,
  `ConcurrentLinkedQueue`, `AtomicLong`, `UUID`, `System.currentTimeMillis`,
  `FiniteDuration` arithmetic.
- Scala 3 enums' simple cases (`ProtocolState.Active`) as runtime singletons
  (`RtEnum`); case-class companions emitted (their `given rw`); a class extended
  only by an anonymous local class is now in the object model; case literals
  honour named and default arguments; constructors with several clauses.

Gaps: 0 on every channel; brighterscript clean; the probe's eight lines pass on
the JVM (the Roku and Swift runs wait for the devices).

### Status per backend (`tools/check.sh` → `tools/durable.sh`)

`DurableDemo` (`demo=durable`, `socket=<url>`): connect, five events, RPC echo,
a server-side drop, resume with the missed events replayed, five more events,
no gap in either sequence → `[ui] durable ok events=10 resumed=1 gaps=0`.
- ✅ on all five: desktop (JVM, `java.net.http`), web (Chrome via RoboBrowser),
  Android emulator (OkHttp, with the spice fix below), Roku (the Task-node socket)
  and the Apple TV simulator (`URLSessionWebSocketTask`). The probe is identical
  on the JVM, the Roku, macOS and the tvOS simulator; reactify's suite still is.

What the devices found that brighterscript and the JVM could not (all fixed):
- a block of user `val`s ending in a library call was treated as scalac's
  default-argument temporaries and its rhs inlined at every use — `val ws =
  createWebSocket()` made three sockets; the rule now needs compiler temporaries
- positional case-class arguments dropped (`isInstanceOf` on the Quotes API's
  abstract `NamedArg` erases to always-true); `Some("a" | "b")` alternatives
  matched anything; `"…".r` and parenthesis-less `json("k").asString` had no
  shim; the Swift task shim invoked bare functions where the runtime expects
  `{ fn, env }` closures; `m` is reserved as a loop variable on the device;
  case objects stringified by their emitted (qualified) name.

### Found on the way (library notes, for approval before any change)

- **spice-core's Scala.js artifact lists its dependencies by their JVM names**
  (`fabric-io_3`, `rapid-core_3`, …) in the locally published ivy; the web
  build names the `_sjs1` builds explicitly in `web/project.scala`.
- **`OkHttpWebSocket.onClosing` never completed the close handshake**, so a
  server-initiated close never reached `onClosed` and the durable client never
  learned the socket was gone; and a close frame without a status arrives as
  1005, which OkHttp refuses to echo. Fixed in spice (approved): `onClosing`
  replies with the peer's code, or 1000 for a status-less close. Published
  locally as 1.10.9-SNAPSHOT2; uncommitted in the spice repo.
- `String.split` in `URLPath.parse` needs the ES2018 regex engine on Scala.js;
  the web bundle targets ES2021 now.
- spice-core brings profig, which brings jackson (xml, yaml): the APK went from
  443 KB to 1.16 MB; R8 needs `-dontwarn` for `javax.xml.stream`. Worth an
  exclusion or a lighter spice-core split.
- Android has no Loom: `rapid.Task.Virtual = false` before any Task runs; R8
  must keep enum `values()` (`EnumSet` reflects on it).
- The native HTTP backends do not surface response headers yet.
- **reactify: `Val.evaluate` caught around `Reactive.fire` as well as the evaluation**, so an exception in any
  reaction (a stack overflow on the Roku, a bug in a binding) marked the value that was just set correctly as a
  `Failure`, was swallowed, and was rethrown by whichever later read came first. Fixed in reactify (4.2.1-SNAPSHOT,
  uncommitted there): only the value's own function is caught; a reaction's exception propagates to whoever set
  the value. Two new `VarSpec` cases cover both; the reactify suite, the JVM golden and the Roku acceptance run pass.
- **reactify: `fire` propagates in one function** (approved 2026-09-14, same snapshot): `fire` and a private
  `propagate` in place of fire, fireNow, fireInternal and fireOne, with the same status and stopping rules, so a
  change nested through many values costs a small stack (a Roku's) a fraction of the frames.
- **reactify: `Reactions +=` inserts in one pass** (approved 2026-09-15, same snapshot): the reaction goes where a
  stable sort of the list with it appended would put it, unless an equal one is there, instead of sorting and
  de-duplicating the whole list on every attach. The Roku runtime's sort and distinct are quadratic, and a screen's
  build attaches hundreds of reactions: NaboTV's sign-in screen went from 4.2 s to 0.9 s on the device.

## The Qt backend: Scala Native over Qt 6 Widgets (2026-11-28)

The Linux desktop's second backend, from the native-desktop spike (Qt beat GTK and JavaFX there on first frame, memory
and idle CPU, and gave Linux a screen reader's tree). **Scala Native runs the app; a thin C++ layer over Qt 6 Widgets
draws it, behind a small C ABI.** The ABI names no toolkit, so a Win32 layer or a Swift/AppKit one can carry the same
calls later and share every line of Scala.

- **Named `qt`**, not `native`: in this build `native` already means the Roku's and tvOS's emitted code (`app/native`,
  `network/native`, `backendSources("native")`).
- **Scala 3.10.0 with Scala Native 0.5.13** (sbt-scala-native in the meta-build, enabled only on `qt`), so nothing
  else in the build moves. The libraries are their Native builds: reactify 4.2.5, Spice 1.10.15 (`spice-client-curl`:
  HTTP/2 and WebSockets through libcurl), fabric 1.30.6, scala-java-time. `java.security.SecureRandom`, which Scala
  Native lacks and `UUID.randomUUID` needs, is the module's own over getrandom(2).
- **The C++ is a resource** (`qt/src/main/resources/scala-native/`): Scala Native compiles and links it with the app,
  with `pkg-config` flags for Qt6Widgets and Qt6Svg (Qt6Multimedia with `qt/media`, Qt6WebEngineWidgets with
  `qt/web`). **No moc**: everything connects with lambdas, and nothing of the layer is a QObject with signals or slots
  of its own. The desktop portal (the file chooser, Inhibit, Location), GeoClue and Unity's LauncherEntry are spoken
  by the program over EveryUI's own D-Bus client (`everyui.qt.Portal`, the tray's and the windows' client), since
  QtDBus delivers a signal (the portal's Response) only to a slot, which needs moc, and moc's output is tied to the Qt
  it came from (`Q_MOC_OUTPUT_REVISION`: 68 in Qt 6.4 and 6.8, 69 in 6.12): a jar carrying it would build against one
  side of that line only. QDBusVirtualObject is no way round it, as it hears calls to an object, never signals. So the
  layer links no QtDBus at all (Qt's Gui loads it for its own uses). The layer builds without RTTI (Scala Native's
  flags), so it tells widgets apart by their node's kind, never by `dynamic_cast`.
- **Qt 6.4 and later.** The floor is the oldest Qt of the distributions supported: Ubuntu 24.04 LTS (6.4.2; 25.04 has
  6.8.3), Debian 13 (6.8.2), Fedora (6.11). What came after 6.4 is behind `QT_VERSION` with the nearest older way:
  the switch role (6.11; a check box before it, with the same checked state), the colour scheme (6.5; the palette's
  words lighter than its window, and the application's palette changing, before it), `QTimeZone::UTC` (6.5;
  `QTimeZone::utc()`), announcements (6.8; an alert shown afresh, which a screen reader reads as it appears),
  precise timers in microseconds (6.8; whole milliseconds before it), the embeds' scheme's FetchApiAllowed (WebEngine
  6.6; XMLHttpRequest only before it), and `QProcess::setUnixProcessParameters` (6.6), which `eui_spawn` uses to start
  another window holding none of this one's descriptors: before it, `eui_spawn` forks twice itself, resets the
  signals, closes every descriptor past the standard three (`close_range`, else one at a time) and tells an exec's
  failure through a pipe closed on exec. Checked by compiling the layer against Ubuntu 24.04's and Debian 13's own Qt
  in containers and walking the example's demos there (CONSUMING.md's Qt section).
- **Threads**: everything runs on the thread that called `eui_init`, but `eui_after`, which any thread may call (a reply
  from libcurl's thread lands through it). `eui_run` is `@blocking`, so the collector never waits on the thread inside
  Qt's loop.
- **In root's aggregate**, with `everyui-qt`, `everyui-qt-web` and `everyui-qt-media` (published/qt, published/qt-web,
  published/qt-media), so the release builds, tests and publishes them. Publishing packages NIR and the C++ as
  resources and links nothing; a link (an app's, the specs') first checks pkg-config for Qt6Widgets and Svg
  (Multimedia with players, WebEngine with embeds) and libcurl, and names any missing.
  `qt/test` runs offscreen, so root's `test` needs no display of its own; `qt/qtSmoke`, which links the
  example and runs twenty demos (about three minutes), stays a task of its own.

### The ABI (everyui.h)

A node is a number (0: none, or the window); strings are borrowed UTF-8. One callback,
`(node, event, a, b, text) -> handled`, carries every event.

The program calls it in Scala's own types (`Abi`, and `MediaAbi` and `WebAbi` in the optional modules): words as
Strings, bytes and numbers as arrays, a value the call fills in given as an array it fills, and what the layer makes
(words, a PNG, pixels) copied out and given back. Under them, the externs are generated from everyui.h as the build
compiles (project/QtAbi.scala: `Lib`, `MediaLib`, `WebLib`, each module taking its own of the declarations), so no
copy of a declaration can drift from the C; a declaration the generator does not read fails the build, naming it.
Everything over `Abi` (qt/src/main) names nothing of Scala Native's: what is Scala Native's own is qt/src/native
(`Abi` over the externs; `Os`, the process's number, a file lock, the command that starts the app again and a class
found by name; `DBusSocket`, `LocalLock` and `SecureRandom` over POSIX).

| calls | what |
|---|---|
| `eui_app_id(id)`, `eui_share_gl`, `eui_init(app, w, h, cb)`, `eui_load_font`, `eui_run`, `eui_quit`, `eui_window(w, h, shown)`, `eui_window_place`, `eui_window_geometry`, `eui_spawn` | the window and its loop (OpenGL contexts shared before it for a web engine an embed may start; everything let go as the loop ends); shown 0 hidden, 1 shown, 2 to the front, 3 closed; its class (app_id, WM_CLASS), its place, and another window of the app started apart |
| `eui_node_new(kind)`, `eui_node_free`, `eui_set_root`, `eui_insert`, `eui_append`, `eui_remove` | box, text, image, field, secret, area (lines), video, audio |
| `eui_set_f64/i32/str`, `eui_get_f64/i32/str`, `eui_free_str` | ~70 properties: place and size, look (paints, border, shadows, focus ring, tint, darken, blur, fade, figures as SVG), words (face, line height, spacing, alignment, direction, outline, gradient), meaning (role, name, description, state), a field's caret and selection, a player's source, tracks, rate, volume, position |
| `eui_set_font` | a node's face and line at once (family, weight, size, slant, line height, baseline), its words laid out again once; words in no parent yet are not laid out to size them until they are put in one, a colour set draws them again without measuring them, and the joiner kept after a slash is the one their face has (U+2060, else U+FEFF), so no character is looked for in every fallback family |
| `eui_select`, `eui_measure_text`, `eui_runs_clear`, `eui_run_add`, `eui_motion` | a selection; words measured as they are drawn; styled runs (links heard as `EUI_LINK`); motion tracks the layer runs |
| `EUI_CUT`, `EUI_ELIDED`, `EUI_DRAWN_WIDTH`, `EUI_DRAWN_HEIGHT` | words the layer cuts itself as it draws them (`RenderNode.setTextCut`, "Qt cuts words itself"): a line at a width with its ellipsis at its end, start or middle, or wrapped words at a number of lines, by Qt's own elision; read, whether it cut them, the words as drawn, and the box they are drawn in, so no try is written and measured from the program |
| `eui_image_add`, `eui_image_size`, `eui_image_cells`, `eui_image_decode` | pictures by a file's path or by their bytes (an SVG kept as its document, drawn sharp at every size); what a node shows decoded by the layer's two threads and handed to the drawing thread in the order asked (EUI_PICTURE), a file's held for that turn alone, the bytes' kept in the cache |
| `eui_listen`, `eui_focus`, `eui_after`, `eui_next_frame` | events, focus, timers from any thread, the frame clock (Wayland's frame callbacks, else a timer at the screen's rate) |
| `eui_clipboard_set/get`, `eui_open_url`, `eui_file_dialog(_close)`, `eui_keep_running`, `eui_screen_area`, `eui_popup`, `eui_announce`, `eui_zone_offset/next`, `eui_collate` | the platform: QClipboard, QDesktopServices, Qt's own file dialog where there is no portal, the tray's needs, AT-SPI announcements, QTimeZone, QCollator |
| `eui_media_tracks/info` | a player's tracks and diagnostics (none, and a failure saying why, without everyui-qt-media) |
| `eui_media_install`, `eui_audio_*` | everyui-qt-media's: its players put in the tree; voice audio in and out (QAudioSource, QAudioSink; with an app's `desktopCanceller`, in through PipeWire's echo-cancel module loaded in the process, libpipewire opened at run time) |
| `eui_plain_tips` | Qt's own plain tips (a node's EUI_TOOLTIP) held back while EveryUI draws a tip (`Tooltip`, through `Gestures.plainTips`), the one showing hidden: a component's rich tip is the only tip over it, whatever its parts' or a neighbour's plain tips are |
| `eui_snapshot`, `eui_picture`, `eui_free_bytes` | PNGs of a node or the window, and of a picture or figures |
| `eui_screenshot`, `eui_frames_*`, `eui_calls`, `eui_now`, `eui_instructions`, `eui_test_key/click/type`, `eui_test_tooltip` | test hooks: input to the app's own nodes, never the system's |

### Drawing

Every node is a QWidget at its integer place. A box (EuiBox) paints its background or gradient, corners, border, its
figures (QSvgRenderer), and its children's shadows and focus rings; words (EuiText) are a QTextLayout, so what is
measured is drawn; a field is a frameless QLineEdit, a box of lines a QPlainTextEdit, both asking the program before a
paste lands. What a widget cannot be on its own (turned, scaled, blurred, darkened, tinted, multiplied, faded at its
edges, seen through, cut to its rounded corners) its EuiEffect, a QGraphicsEffect, draws offscreen. The window is
white under what the app draws, as JavaFX's scene is. Lengths are drawn times the app's UI scale
(`Platform.setUiScale`), and read back in its own units. Input is heard once at the application and bubbled up the
node chain; a box that lets the pointer through, or through between its children, sends it on to what is under it.

### Checked

`qt/test` runs QtLayerSpec (the layer offscreen: words, fields, the clipboard, pictures, zones, collation, snapshots,
release, settings) and shared specs of plain Scala on Scala Native; `qt/qtSmoke` walks twenty demos headless. The
frozen AnimationExample frame (`--freeze=0.434`) differs from JavaFX's in 0.43 % of its pixels (10 % fuzz).

The tray (`everyui.tray`, the same calls as the JavaFX desktop's) is the JavaFX desktop's own Linux tray, compiled
here unchanged: its D-Bus client over a POSIX socket of qt's own (`DBusSocket`, the JVM's SocketChannel behind the same
seam on the desktop), its StatusNotifierItem (`SniTray`, with NeedsAttention for `attention`) and its DBusMenu, and a
left click the app's (`activated`, its popover in a frameless window of its own, `eui_popup`). With an icon shown,
closing the window leaves the app running. Notifications go to the desktop's server over the same client, each button
heard back. Checked on a D-Bus of its own with a fake panel and notification server (`qt/check/QtTrayCheck.scala`,
over the JavaFX desktop's D-Bus client): the item registered, its properties, its menu's layout, Notify chosen and the
notification it sent, Stop chosen and the item's Status NeedsAttention, and a click. A wheel's notch glides over six
frames (40 % at once); a touchpad's pixels go as they come.

A notch is as far as Chrome on the same platform scrolls a page for it, times `QApplication::wheelScrollLines()` over
three where the platform has that setting: 120 of the window's pixels on Linux (Chrome's three lines of 40, measured in
Chromium 156, e59e9bb2), 100 on Windows (three of 100/3), and on macOS the system's own accelerated distance (a wheel
without precise deltas gives Qt its accelerated lines times 20 as `pixelDelta`; Chrome scrolls them 40 a line, so twice
that; `notch` and `macNotch` in everyui_qt.cpp). It was 100 on every platform from 2026-12-01 (b9963cce, Voidcraft's "the
JVM edition scrolls much slower than Chrome"), Chrome's Windows value, and 120 on Linux from 2026-12-02 (Matt's ruling:
a notch matches Chrome on the same platform). Before that it was 40, a browser's line. And on Wayland it was 15: Qt
from 6.10 (the Wayland plugin in qtbase) gives every axis event its compositor's
distance as `pixelDelta`, a wheel's too, where the plugin before held a wheel's back (`hasPixelDelta`). The layer took
any `pixelDelta` for a touchpad's and moved by it. The editions did the same on the same platform (QtWheelSpec reads
40 and 15 on both before the change), so the slow one in the report was the one running on Wayland. What tells them
apart now is where a turn came from (`smooth` in everyui_qt.cpp): a mouse wheel's is `MouseEventNotSynthesized` with
no phase, a finger's or a continuous source's on Wayland is the system's and comes in a phase, and X11 gives pixels
only for a touchpad's (its device a TouchPad; xcb's `rawDelta`, from an increment over 15). Off macOS a turn in a
phase, from the system, or with pixels and no angle is a touchpad's; so is one from a TouchPad device, but only where
the platform names devices (`devicesNamed`: not Wayland). Qt's Wayland plugin hands every turn from the seat's one
device (`QWaylandWindow::handleMouse`: `QPointingDevice::primaryPointingDevice` of the seat), and the seat registers
no mouse, only a TouchPad where the compositor offers pointer gestures, which `primaryPointingDevice` then returns: on
KDE Plasma (KWin 6.8, Qt 6.12) every wheel's turn came named a touchpad's, went its compositor's pixels, and a
notch some 15 pixels in place of 120, a Logitech MX Vertical's high-resolution eighths 2 each (Voidcraft, 2026-12-10).
Anything else is a wheel's, by its angle in proportion (KDE's ScrollFactor of 1.5 makes a click 180, scrolled 180,
as Chrome does). `eui_test_turn` (to the layer) and `eui_test_window_turn` (to the window, the walk's `turnat`) hand a
turn with any angle, pixels, phase, source and device, bit 8 as Wayland hands it; QtWheelDistanceSpec drives a
Transcript, a ScrollContainer and a VirtualList at wheelSpeed 1 and 2 by each kind of click and by a touchpad. A Wayland wheel with a
high-resolution notch gives its angle in fractions of 120, which the notch's share follows. A box of lines' own scroll
is still Qt's (three lines a notch, by the angle). QtWheelSpec, both editions and in qt/scaledTest at 1, 1.25, 1.75
and 2: a notch as X11 and as Wayland give it, two, one back, the desktop's lines at 5 and 1, with the app drawn at 1.75, a
touchpad's pixels, and a box
of lines that overflows taking both kinds before the page.

A turn goes up the components under the pointer, the nearest first, each having what the last left of it (2026-12-03,
Voidcraft: a nine-column DataTable in a box 660 wide would not scroll sideways on Qt at all). EUI_WHEEL's text is
"<fine> <modifiers>" (the modifiers were the last key's before: a Shift let go read as held), and the program answers
1 with bits 2 and 4 for what it left across and down (`Pointer.leaveWheel`, which a ScrollContainer says for a way it
cannot go: a rail for a turn down, a page for one sideways, either at its end); the layer zeroes the rest and goes on
up while any is left (`emitAnswer`). Before, the nearest that heard the wheel kept all of it, and a DataTable's rows, a
scroll down in its scroll sideways, took every turn over the table. JavaFX tells every component the whole turn, as it
did. A rail on the desktop draws its own thin bar (`ScrollContainer.placeThumb`), as neither Qt nor JavaFX draws one
for it. QtSidewaysSpec (`--demo=wheel`, WheelDemo), both editions and renderers, with QtWalk's `notchacross` and `pan`
(`eui_test_window_notch_across`, `eui_test_window_pan`).

A notch over a web guest (an embed's page, a WebView's) is handed on as Chrome on Linux gives one to a page: a tick
(`wheelDeltaY` 120) and 120 pixels of `deltaY`, whatever the scale (measured: Chromium 156 on X11 at 1 and 1.75, a
notch by the X server's button 5). Qt WebEngine reads a turn by its angle alone, whatever pixels it has
(web_event_factory.cpp, 6.11 and 6.12): the angle over 120 is the tick, and the distance is the tick times the
system's lines a notch times 20, the lines read once, as its first turn comes (a `static`). A notch was so a tick and
60 pixels: xterm.js's scrollback and Monaco, which count ticks (`StandardWheelEvent`), went as far as in Chrome, but a
page Chromium scrolls itself went half as far. The tick and the distance cannot be set apart in a QWheelEvent, so Qt
WebEngine is told twice the system's lines for that first read (`primeGuests` in everyui_qt.cpp, the style hints' own
setting put back at once to 0, the platform's), and a notch is then a tick and 40 pixels a line, 120 at three. A notch
goes on with its angle alone and no pixels (Wayland's 15 dropped); a touchpad's turn (`smooth`) with the angle that
goes its pixels exactly at that rate, its pixels and phase as they came (`forGuest`). Under raster the turn is copied
to the widget it was going to (`guestWheel`); under quick, through the window as before (`toGuest`). What a page does
not scroll Qt WebEngine hands back to its view with that distance as pixels and an angle of its own reckoning (another
`static`, read at the lines of the moment): it goes on to what the embed is in by its pixels, as a touchpad's. Under
quick the page says it (below: "What a web guest leaves of the wheel").
QtGuestWheelSpec (both editions, both renderers, X11 at 1 and 1.75 and a headless KWin at 1.75, a Wayland notch with
its 15 pixels) holds a plain page, xterm.js's scrollback and its mouse reports, and Monaco to the same pages in a
headless Chrome (ChromePage, its DevTools protocol by hand, so Scala Native runs it too) given Chrome's notch, and a
touchpad's 40 pixels to 40; before the change the page went 60 where Chrome went 120 on every one. EveryUI's own notch
is the same 120 pixels on Linux (above).

Embeds (`everyui.component.Embed`: everyui-monaco, everyui-terminal) run their web guests in Qt WebEngine, in the
optional `qt/web` (`qtNative(web = true)`), which only an app with embeds links, as the JavaFX desktop keeps javafx-web
out of an app without them: a QWebEngineView fills the embed's node, its site's files are the app's own resources
(embedded in the binary) served under the scheme `everyui-embed://`, the guest speaks to the host through the console
and the host to it through `runJavaScript`, and a key in its view is the embed's (`Platform.keyEmbed`). The guests are
found by name (`WebGuest`, through `Os.made`: an `Instantiable`, which Scala Native instantiates reflectively). `monacoQt` and `terminalQt` are the gallery and
the demo over it; `everyui-monaco-qt` and `everyui-terminal-qt` (published/monaco-qt, published/terminal-qt) are
Monaco and the terminal for an app, each over everyui-qt-web, their files resources the app's link embeds.

**WebEngine starts late (2026-11-29).** A Scala Native binary links no Qt WebEngine. Linked, it was mapped into every
window at launch, embed or none (their relocations and static data, and FFmpeg's libraries, which WebEngine needs). A
scratch app with Monaco and a terminal, under Xvfb: a window showing no embed went from 110 MB resident and 62 MB of
its own (PSS) to 86 and 40; one whose embeds are made but not shown takes 114 and 59 with no WebEngine process, where
before it ran them all (about 440 MB of its own, as with them shown); a window showing both is the same before and
after (about 520 MB resident, three WebEngine processes besides, 435 to 455 MB of its own in all). The web guests' layer (everyui_qt_web.cpp)
is a library apart, libeveryui_qt_web.so, which sbt-everyui builds as an app links (`QtWebLibrary`, against the
machine's Qt WebEngine, with Scala Native's clang++) and embeds in the binary as a resource; the binary's own
`eui_web_*` (everyui_qt_web_load.cpp, qt/web's native resources) open it from those bytes (memfd_create, then dlopen
of /proc/self/fd/N) at the first guest (`WebLibrary`), and go on to it. It calls the Qt layer's functions in the
program, which the link exports (`--export-dynamic-symbol=_ZN3eui*`: the layer's namespace, nothing of Scala's). Within
it, a guest's QWebEngineView is made only as its node is first shown (the node's Show event), so an embed made for a
screen not yet on view starts no web engine; what the app says to it waits as it waited for the page. The scheme is
registered as the first view is made, before WebEngine's first profile, which is all it needs (registering it before
the application is only for an engine that starts with the application). The OpenGL contexts WebEngine wants shared are
the core's to set before the window (`eui_share_gl`, from `QtWebGuests.prepare`), so on the JVM as well, whose edition
builds the same C++ into its own libeveryui_qt_web.so, that library is loaded by the first guest and not at launch. A
machine without WebEngine's runtime runs the app, its embeds empty, with the reason logged, where a linked binary did
not start at all.

**Overlays over embeds: the airspace (2026-12-01, Voidcraft's request).** A QWebEngineView draws into a texture (its
child is a QQuickWidget). Qt composes the window as it flushes:

1. it draws each texture;
2. it draws the window's raster pixels over the textures, through a transparent hole it leaves in them where each
   texture widget is;
3. it draws last any texture whose widget has `Qt::WA_AlwaysStackOnTop`.

Qt WebEngine sets that attribute on its picture's widget where the page's background is clear, and the layer made
every page clear (so the embed's own colour showed through a terminal's background). So every guest was drawn over
every widget in the window: dialogs, menus, toasts, tips and pickers were under it wherever it painted. A dialog's
dimming sheet dimmed the embed's box but not the guest's text.

Measured on Xvfb and on a headless KWin (Wayland, 1.75), with a probe of Qt alone: a clear page stacked on top, an
opaque page under.

The fix keeps the stacking that already holds for every other widget:

- The page is never clear. Its background is the colour the embed sits on (`backdrop` in everyui_qt_web.cpp): the
  window's white, and over it each box's background from the root down to the embed's own, a gradient as its stops'
  average. It is followed through `onBackdrop`, a seam the core calls as a background or gradient is set or a box is
  moved. It costs a null check until the web module sets it, and is coalesced to one pass a turn.
- Nothing of the view keeps `WA_AlwaysStackOnTop` (`under`), whenever WebEngine makes or remakes its picture's
  widget.

The overlays are the app's own nodes, as everywhere, so their focus, input order, scaling and accessibility are
unchanged.

The other approaches were weighed and set aside:

- **Overlays in native child windows raised over the embed.** On X11 without a compositor such a window cannot be
  seen through, so a dimming sheet, a shadow and rounded corners would be lost. On Wayland it is a subsurface, which
  changes how input and focus are found, and each overlay would need its own scaling path.
- **Overlays in top-level popups (Qt::Popup or ToolTip).** On Wayland a popup is an xdg_popup that grabs input and is
  placed relative to a parent. A modal sheet covering the window cannot be one, and the focus would leave the window
  (Focus, Back and the screen reader would all have to follow it).
- **The embed's frames composited through the scene** (grabbed each frame into a picture the layer draws). This reads
  every frame back from the GPU and adds a frame of latency to typing in a terminal.

What is lost: a picture behind an embed does not show through a clear guest (it shows its box's colour), and as before
the boxes' effects (blur, turning) do not reach the guest's picture. Under raster a box drawn through its effect (a
rounded box that cuts what it holds at its corners, a box fading) draws offscreen, where a texture widget punches its
hole in the effect's picture, or puts a grab of its frame there, never in the window's store: the guest showed the box's
ground, or its first frame at its first size (a WebView grown to its page's height, Voidcraft's email thread,
2026-12-03). The effect punches each guest's hole again where it draws its picture (EuiEffect's `holes`, only while a
guest's view is there: `guestViews`), with its cut and its opacity, so the guest's corners are cut and it fades with
the box (QtWebGrowSpec).

Input followed the same path. The layer took every press, move and wheel turn over a widget that was not an editor
(`return !inEditor(w)`), the web view's own among them. So a click never reached a guest, and Monaco placed no caret,
took no typing (it was never focused) and never scrolled. The terminal typed only because the app gives it the focus
itself. Over an embed's view (`inEmbed`) the layer now tells the app of the pointer and lets the event go on to the
guest; the wheel is the guest's alone. The view's focus proxy, made by WebEngine after the view, is followed once it
exists, so a click into a guest brings the app's focus to its embed.

A terminal's replies to a program's queries (DA, OSC 11, DSR) go back as promptly here as anywhere: from the output
written to `onInput` in 2 to 55 ms on both editions, on view or hidden (QtTerminalRepliesSpec), and fish 4.9 in a pty
had its replies in 20 to 60 ms. Voidcraft's late replies, echoed at fish's prompt, are the ones xterm makes to the
queries in a history written again (a shell attached late, taken up after a reconnect): they reach a program that
stopped waiting long ago. `Terminal.replay` writes such a history without them, on every platform, since it is the
shared bridge: the guest counts the replays being parsed (`quiet`, back down in xterm's write callback, which comes as
soon as that chunk is parsed, before the next) and drops what the terminal sends meanwhile, unless it is sent inside an
event of the page (`window.event`: xterm sends a key, a paste or a pointer report as it handles the event, while it
makes a reply as it parses, in a timer of its own) or by the app through it (`live`: `paste`, `arrow`). A history
written before the terminal is made is sent as a `replay` of its own, the writes after it as a `write`.

The first view also remade the window. A top-level first shown with raster pixels has its native window destroyed and
made again when the first texture widget comes (Qt changes a surface's type only so): a new X11 window id, a new
xdg_toplevel, and the window closing and opening on the screen. `eui_share_gl`, which the web module calls before the
window is made, now sets `QT_WIDGETS_RHI=1` (unless it is set, and not offscreen), so the window is composed through
the RHI from its first frame and the first view only adds a texture. Measured: the same window id, no surface let go,
on Xvfb and on KWin at 1.75; before, a new id and one surface let go on both. WebEngine and its library still load
with the first embed.

Voidcraft saw a second process (`--new-window`, the window's geometry) start as the first embed loaded. That command
line is only made by `Windows.command`, in the running app, for `Platform.openWindow` or for another launch handing
itself over (`Relaunch.NewWindow`). Nothing in EveryUI launches the app again, and none appeared here with the old
layer (X11 and KWin, a session bus and the lock both). So the second launch came from outside the process, reacting
to the window going away. With the window no longer remade, nothing has a window going away to react to.

`QtAirspaceSpec` and `QtMonacoInputSpec` run the example (`--demo=airspace`) and the Monaco gallery (`--check=input`)
as programs of their own on an Xvfb of the spec's own, on Qt's xcb platform. Only a real platform composes the
textures: the specs' offscreen one keeps the raster pixels alone, and `QWidget::grab` draws in widget order, so neither
would show the bug. They run at 1 and 1.75 and read what the screen shows (`eui_test_screen` grabs the window from the
X server while an embed is shown). Input goes in through the window (`eui_test_window_mouse`, `_wheel`, `_type`), so Qt
finds what is on top as it does for a person's. A run without a walk (`--auto=1`) is elected as a launch from the
desktop is, and checks that one process with one native window lasts from before the first view to after its page
has drawn.

The Native specs take the linked example and gallery from `Test / test / envVars`; the JVM's take their class paths
from `Test / envVars`. So `qt/test` links them, and the example now has qt/web (`qtNative(web = true)`, with only its
own guest page embedded).

**The end of the loop (2026-11-29).** `eui_run` lets go of everything once `exec` returns, on the thread that drew: the
program's callback first (it hears nothing of the teardown), then what the modules gave `onQuit` (the web guests' views,
their pages with them), the window and every node's widget, and last the QApplication, whose end runs WebEngine's own
shutdown (its post-routine), joining its threads. Before, the application was never deleted, so WebEngine's GPU thread
was still running as the process exited, and now and then called into a GL already torn down by the exit's static
destructors (`_glGetGraphicsResetStatus`, an unhandled SIGSEGV after the window had closed). The Monaco gallery shot
and quit 600 times, six at once: 6 crashed with WebEngine linked, 5 with it a library, none with this (0 in 1,500); the
terminal demo on the JVM 200 times, four at once: 4 crashed, then none. Freeing the pages on `aboutToQuit` instead, while the loop still ran, made it crash nearly every time.
`eui_after` from another thread is dropped once the application is gone (`onMain` holds it under a lock).

Players and voice audio are optional the same way: Qt Multimedia (and the FFmpeg or GStreamer under it) is in
`qt/media` (everyui-qt-media, `qtNative(media = true)`), which a tray or a form leaves out, so its binary needs no
libQt6Multimedia. The layer's players are behind an interface of its own (`eui::Media` in everyui_qt.h), which
everyui_qt_media.cpp implements and `eui_media_install` puts in place; the Scala half (`QtMultimedia`: the install,
the microphone and the speakers, `QtOutput`) is found by name as the guests are (`QtMedia`), the moment the first
player is made. Without it a video or a sound is a box: a source set on it fails at once (its `error`, its
diagnostics' failure "no player in this build"), it plays at no other rate, a capture ends unavailable and PCM is
played unheard (`SilentOutput`), as on a platform without them. The example (`qt`) has it; the Monaco and terminal
galleries do not, and link without it.

Where the device is (`everyui.location`) comes from the desktop portal's Location, a session the person allows as it
starts, else GeoClue's client on the system bus. It is opt-in: nothing asks by itself, and declaring a use of it asks
nothing; only `permit`, `current` and `watch`, which the app calls, start a session (over `Portal`'s buses), and the
permission is NotAsked until one has this run. No background location, no visits and no places watched, as on the JavaFX desktop.
PortalSpec checks it against a fake portal on a D-Bus of its own: nothing asked until the app asks, a fix heard, a
refusal heard as one. GeoClue's too, on a bus of the spec's own standing in for the system's, its Manager, Client and
Location faked: nothing asked, a fix with its altitude and time, a refusal. The same spec checks the file chooser (its
options and filters, the paths of its answer, a refusal as nothing), the screen kept awake and let go, and the dock's
progress; no spec reaches the desktop's own buses (QtLayerSpec points `Portal` at none).

Positions are fractional, as the program gives them: each widget stands on the whole pixel at or before its place
in the window (its parent's fraction carried down), and the painter draws the rest of it (`Node.ax`, `ownF`); a line's
baseline is where the face puts it in the line (`EUI_BASELINE`), as every backend places a line, rounded to the screen's
pixels as Chrome rounds it (`webBaseline`: the face's ascent and descent each to whole pixels, a system face's descent
rounded down taking one from its ascent above one pixel to the pixel, the leading above rounded down), so a count in a
small pill sits where the web draws it (PillsDemo, QtTextCentreSpec; it sat a screen pixel low at 2 to the pixel).
JavaFX places its `Text` by the same rule, written in Scala (`Face.webBaseline`, at the window's output scale, and
again when the window moves to a screen of another), the system's face from its own ascent and descent as JavaFX lays
a line of it out (TextCentreSpec: `Face.baseline`, unrounded, was 1.23 px off the web at 1). A weight a family has no
face of is drawn in the face a browser chooses (`cssWeight`, CSS's font matching over the family's faces in
QFontDatabase): Qt took the nearest, so the system's Noto Sans at a semibold 600, with Medium and Bold and no
SemiBold, was drawn Medium where Chrome draws Bold, a badge's count thinner than the web's (QtFontWeightSpec;
`QFontInfo::weight` says the weight asked for, so the face's own is read from its style). JavaFX's FontWeights takes
the same rule (`FontMatch`), where it drew every weight under 600 regular. Words are laid out eight times their size (16
where that makes a size whole) and drawn that much smaller (`fineOf`): Qt takes a size in points to the whole pixels
nearest it and has no fractional size of its own, so a 10 px label with the app drawn 1.25 times larger was 13 px, 4 %
wider than the web's, and a 10.5 px one 11 px at the app's own size; and a face's letters at a small whole size are not
as wide as its outlines say (Open Sans at 11 px 0.7 % wider, where a browser lays them out by their outlines). Laid out
larger, a size is the one asked for to an eighth of a pixel and its widths the outlines', measured, drawn, selected and
found under the pointer alike (QtFontSizeSpec). A field's and a box of lines' words are Qt's own widgets', drawn at the
whole pixel nearest their size. A
line that does not wrap is the face's line tall, Open Sans's where no family is named, and words that wrap measure in
whole pixels, as JavaFX's do. A box that does not clip grows its
widget to hold what of its children spills out of it (a QWidget cuts its children to itself), and the pointer goes
through that grown part to what is under it. A turned or scaled node is found by the pointer where it is drawn: Qt
finds widgets unturned, so while any node is turned the layer looks again through each one's transform (`drawnAt`).
Words are held together after a `/` followed by more (a URL, a path), as JavaFX holds them where Unicode's line
breaking would break: a word joiner laid there, drawn as nothing (`keepWhole`).

### Regular expressions on Scala Native (2026-11-29)

Scala Native's `java.util.regex` is its port of RE2, which runs in linear time and so has no look-ahead `(?=` `(?!`,
no look-behind `(?<=` `(?<!`, no atomic groups `(?>`, no backreferences `\1` `\k<name>`, no possessive quantifiers
`a++`, no `\G \R \X` and no flags beyond `i m s d U` (it throws `PatternSyntaxException` as the pattern is compiled),
and reads a class intersection `[a-z&&[^q]]` as characters. **The rule: no regular expression in code that runs on Scala Native uses one of them.** A pattern that
needs one is a plain scan of the string instead (spice's URLPath split is one: its `(?<=/)|(?=/)` became a loop).
Enforced by `everyui.regex.NativeRegexSpec` (desktop/test): it reads every Scala source compiled for Native
(`NativeRoots`: the shared layer, the network module, qt and its modules, monaco and terminal, the examples, the
specs run there), finds each string literal handed to a regex call (`"...".r`, `new Regex`, `Pattern.compile`,
`String`'s `matches`, `replaceAll`, `replaceFirst` and `split`, the pieces of a concatenated or interpolated pattern
too) and fails naming any that uses one (`RegexLiteral.unsupported`). On Native itself, `RegexOnNativeSpec` (qt/test)
compiles every whole pattern found with Native's own regex, and checks that what the guard calls refused is refused
there. None of EveryUI's own patterns needed a rewrite when the guard came; nor did reactify 4.2.5, fabric 1.30.6,
scribe 3.19.1, rapid 2.9.11, perfolation 1.3.1 or spice 1.10.15 (URLPath fixed before). A pattern a user or an app
writes at run time is the app's: the log panel's regular-expression search (`LogMatcher`) shows such a pattern as
broken and matches nothing, on Native as on any platform where it does not compile.

### Measured (release link, 2026-11-28)

`releaseFast` with thin LTO, the example's richlist demo (5000 conversations) at 1280x800, five runs each headless
(`--measure=1 --walk=…`: `memory`, `frames:on`, `wheel:40:400:150:400`, `frames:log`), medians; the machine loaded by
other work throughout. The spike's numbers are its own small demo's (text, buttons, fields and a list of 1000 rows),
so the backend here runs far more (the whole example, Spice, the network module).

| | Qt, Xvfb (xcb) | Qt, offscreen | the spike's Qt (xcb) |
|---|---|---|---|
| first paint after the process began | 150 ms (150–160) | 120 ms (120–130) | 269 ms |
| RSS / PSS idle 10 s | 148 / 122 MB | 121 / 105 MB | 90 / 41 MB |
| RSS / PSS after 400 frames of scrolling | 255 / 229 MB | 229 / 213 MB | 132 / 87 MB |
| CPU idle, 10 s to 40 s | 0–10 ms (≤ 0.03 %) | 0–10 ms | — |
| scroll frame interval median / p99 | 16.68 / 17.54 ms | 16.68 / 17.50 ms | — / 17.84 ms |
| frames over 25 ms (of 399) | 0 | 0 | 3 |
| the app's work a scroll frame, median / p95 | 0.50 / 1.12 ms | 0.45 / 1.07 ms | 1.11 / 2.26 ms |
| binary | 60.4 MB (53.3 stripped, 14.5 gzipped) | | 11.6 MB |

The memory scrolling adds (about 108 MB over 5000 rows, once, nothing more on the way back) is no leak: the nodes
stay at about 500 (rows taken apart are freed, `Component.dispose`), the pictures' cache is empty in that demo
(`memory` says its entries and bytes; its budget, 192 MB of decoded pixels, is counted as the desktop's is), and with
Scala Native's heap held to 32 MB (`GC_MAXIMUM_HEAP_SIZE=32m`) the same scrolling adds 6 MB and runs as well. It is
the Immix heap growing with garbage up to its ceiling, which by default is the machine's memory, as a JVM's heap grows
to its own; an app that wants less sets `GC_MAXIMUM_HEAP_SIZE` where it is launched.

### Idle, threads and the heap of a chat app (2026-11-29)

Voidcraft's desktop app (everyui-qt 0.1.66) sat at 40 to 170 % of a core with nothing on its screen moving, 300 to
3,559 threads, 0.8 to 1.4 GB resident and 4 to 5 GB swapped, and ran out of a 1 GB heap sending a file. Three things:

- **A thread for every task in hand.** rapid's fiber on Scala Native ran the task inside a `Future` that waited for
  its result, so a started task kept a thread of Scala's global context for as long as it took; the context is a
  ForkJoinPool, which meets a worker blocked on a lock's condition with a new thread. Every request on its way and
  every answer asked of a socket was a thread: 3,559 four minutes after a launch, in futex_wait, every one a stack the
  collector scans at each collection. A probe of 3,500 parked threads beside an allocating main thread: a collection
  took 24 ms in place of 3.7, and the stacks held 760 MB more resident. rapid 2.9.12 runs the fiber on its pool and
  completes a promise from its callback (a waiting fiber holds nothing); spice 1.10.16 is built on it. Scala Native
  names no thread for the system, so they could not even be told apart: rapid's pool is `rapid-<n>`, its timer
  `rapid-scheduler`, spice's driver `spice-curl`, and EveryUI's own `everyui-work`, `everyui-lock`, `everyui-window`
  and `everyui-signin`. QtIdleSpec starts a thousand requests to a server that never answers, a thousand sleeping
  tasks and a thousand pieces of work off the drawing thread: the threads stay within rapid's pool, and none is
  unnamed (with spice 1.10.15 and rapid 2.9.11, 34 unnamed threads came in the two seconds).
- **A motion's clock with nothing to draw.** A motion paused only when its widget was hidden, so a spinner in a row
  scrolled out of the transcript (a tool call still running) stepped sixty times a second, each step an update
  request on a widget with nothing in view: the chat demo standing still woke its loop 74 times a second (1 % of a
  core), 3 times once motions rest out of sight (0.4 %). A motion runs while its node is shown, the window is shown
  and exposed, and the place it stands in (without what the motion moves it by) meets what its box shows; the check
  is made once a turn of the loop after anything is placed, shown or hidden, never for the motion's own step.
- **Qt's raster painting spread over its pool.** The eight `Thread (pooled)` threads are Qt's: from Qt 6 its raster
  engine fills and draws images in bands over the global QThreadPool (seen under gdb: QRasterPaintEngine::fill and
  drawImage calling QThreadPool::start from EuiBox::paintEvent and EuiEffect::draw). They wake as the window paints,
  and their 900 switches a second each followed the main thread's paints. (Most of that was waste after all: the
  clip paths of the effects, below.)

The idle audit (`--idleAudit=1`, over the layer's `eui_audit` and `eui_audit_report`; since 2026-11-29 debug logging's
`idle` categories, its Qt part `DebugProbe`) is how an app finds
what keeps it busy: an event filter on the application counts every paint by its node, every timer by what it fired
for, every call posted from another thread and every update request, beside the frames, timers and effect renders
the layer counts at all times.

The idle window: QtIdleSpec holds that a window left alone wakes for nothing, with one exception, Qt's own. Qt's font
cache (`QFontCache`) trims itself on a timer, every 10 seconds and then every 5 minutes, while the font engines it keeps
(their glyph caches) cost more than its 4 MB, as text drawn at several sizes and scales makes them. Every Qt app has it,
it is bounded and cheap, and its limits are Qt's private API, which the layer does not use (the pixmap cache's timer,
which has a public limit, is stopped: `QPixmapCache::setCacheLimit(0)`). QtIdleSpec allows that timer by its identity
alone, the audit naming a plain QObject by its C++ class (`timer QObject (10QFontCache)`, from the symbol of its vtable,
which needs no RTTI), and fails on any other: a timer of the program's, a paint, an update request, or another plain
QObject's. It measures at once, with no wait for what an earlier spec left running: those leftovers are fixed where
they come from (each spec ends with nothing of its own running), so a wake of EveryUI's own is never waited out.
The audit hears every event Qt delivers on the application's thread through Qt's notify hook (QInternal's
EventNotifyCallback), not an application event filter, which hears only the objects of the thread Qt calls its main one,
the first to touch Qt: in Scala Native's spec binary that is not the application's, and the audit heard nothing there.
A player let go lets Qt Multimedia's player go at once (`free`, `letGo`), and one given another source is stopped first:
Qt 6.12's FFmpeg player given none while it played kept its position's timer running, 20 times a second, and its
widget's deferred deletion never came in the specs' pumped loop (QtBackdropVideoSpec). A player's view looks whether it
is still on the screen twice a second only while it holds a player or has one put away and the app is in front
(MediaSupport).

A chat soak (`--demo=chatsoak`) measures the rest: two conversations in a `ChatView`, an agent's reply streamed in a
token per socket event (server/'s ticker at 20 ms, fifty a second over a DurableSocket that the server drops every 30
seconds), the conversation on screen changed every 15 seconds (its view disposed and a new one made), each kept to
its last 300 entries, for twelve minutes under Xvfb at Matt's 1.75 scale, then idle, under a 64 MB heap
(`GC_MAXIMUM_HEAP_SIZE=64m`) to find what grows. Every change of conversation left the whole view behind, about 350
KB of it: the transcript's day markers bound their words to the language (`Strings.language`, which lives on), and a
message's view and a tool call's put reactions with `attach` on their entry's `reactions` and `lead`, which the app
keeps; each held the view and through it the transcript and everything in it. The heap was full three minutes in
(170 changes), and the collector ran without end (2,000 collections in 20 seconds). The transcript now unbinds its
markers as it is taken apart, and the views `follow` their entries; ChatViewDisposeSpec (the desktop's) shows six
views of a conversation with messages, a reaction, a streaming reply and two tool calls let go, where before each was
held (LeakPaths found the paths above). With that the soak runs its twelve minutes in 64 MB (10 to 15 collections
each 30 seconds, 200 to 300 ms of them), and 354 changes a second apart leave nothing. Each token costs the drawing
thread about 1.7 ms (the reply's last block parsed and drawn again, about 100,000 pixels painted) on a machine loaded
to 70. The threads stay at 19 (11 once it idles, rapid's workers gone), the nodes with handlers at 25, and the timers
waiting at 1 to 14. Under 1 GB the heap grows to its ceiling all the same, because collections on a loaded machine
take long enough for Immix to grow rather than collect (`Heap_shouldGrow`; Immix tells no live size, so the audit
says how far the heap has grown): a chat app's steady heap is tens of megabytes, and one sitting at a gigabyte has a
ceiling that high. Idle after it, the window costs 10 to 30 ms of a core in 30 seconds: a relative time ticking once
a second, and the audit's own.

Sending a file as base64 in a JSON message is what ran Voidcraft out of heap: on Scala Native `encodeToString` makes
the letters as bytes and decodes them once into the String's characters (two bytes each), which is the least a String
costs there (a String made from characters copies them again), so a 30 MB file is 40 MB of letters and 80 MB of
String beside its own 30, and then the message's text and its UTF-8. Bytes go as bytes (`bodyBytes`, a multipart
`FormPart.file`), and whatever is done to them is done off the drawing thread (`Task.off`), as `PickedFile.bytes`
completes on it. The sign-in's wait for the browser's redirect ran on the drawing thread (`Platform.later` of the wait
itself, where it meant only the answer): the window froze until the browser came back; it waits on its own thread now.

### Busy marks that turn: what an endless motion costs (2026-11-29)

With the threads fixed, Voidcraft's desktop app (both its windows, an hour on Matt's machine) still came in bursts: 1.4
to 2.4 % of a core quiet, 110 to 163 % with about 10,000 context switches a second whenever an agent worked anywhere
in the account. What moved then was its busy marks: a 13 px Spinner on a 17 px disc over a corner of each working
workspace's tile on the rail, one in each working conversation's row, one in the background bar. `--demo=spinners` is
that window (ten tiles, six of them busy, a rounded panel of fourteen conversations, three busy, a rounded card of a
transcript, the bar; `ring=1` puts a turning `Ring` on the tiles), measured under Xvfb on 0.1.71 and after, ten
seconds of each process's threads from /proc:

| `--demo=spinners`, 10 marks turning | 0.1.71, 1.0 | 0.1.71, 1.75 | now, 1.0 | now, 1.75 |
| --- | --- | --- | --- | --- |
| Qt (Scala Native), CPU / switches a second | 14.6 % / 538 | 25.6 % / 2,031 | 1.4 to 3.8 % / 112 to 185 | 2.0 to 5.1 % / 115 to 184 |
| Qt (JVM), CPU / switches a second | 14.6 % / 494 | 26.0 % / 1,866 | 2.2 % / 141 | 2.5 % / 115 |
| `ring=1` on Qt (Scala Native), 1.75 | | 17.4 % / 3,396 | | 3.5 % / 114 |
| JavaFX (its software pipeline under Xvfb) | 19.5 % / 824 | 18.2 % / 812 | 10.9 % / 605 | 12.7 to 14.5 % / 620 to 675 |
| web (headless Chrome, every process) | 19.7 % / 1,432 | 37.8 % / 1,810 | the same: nothing of EveryUI's to fix | |

(One busy mark alone costs 0.9 % at 1.0 and 1.4 % at 1.75 on Qt; seven cost 1.8 and 2.0 %. The ranges are the same
build measured again on a machine shared with other work.)

**Why it cost a core on Qt.** Each step drew far more than the mark:

- **The rounded boxes the mark is in, drawn again whole.** A box with a background and rounded corners clips what it
  holds (`clipsToBox`, 2026-11-04), and Qt's widgets cut only to rectangles, so such a box is drawn through its
  EuiEffect, offscreen first, then cut smoothly to its corners. `QGraphicsEffect::sourcePixmap` draws the whole widget
  and everything in it each time, and a widget's source is never cached by Qt (only a graphics item's is). A spinner's
  step in a row of the conversation panel drew the whole panel offscreen, 280 by 1,016 with its fourteen rows' words,
  62 times a second: 17.8 million pixels a second for three 12 px glyphs. Now an effect that only cuts, fades or tints
  draws again only the parts of its widget the window repaints (the painter's system clip, each rectangle of it apart
  unless they meet), so the panel draws again the squares under its three glyphs.
- **The mark itself drawn again each step.** A turned node is drawn through its effect too, offscreen and turned; its
  words were laid out and drawn again at every step. Now its effect keeps the picture it drew (`EuiEffect::kept`, for
  a node with a motion or a blur whose nodes are boxes, words and pictures, at most 64): kept while the program
  changes nothing (`looks`, moved on by every call that changes the tree, every event it hears and every input event)
  and nothing in it moves, and turned as a picture at each step. A still blurred backdrop is not blurred again either.
- **Qt's thread pool woken for every small cut.** Qt's raster engine spreads an operation of more than about 96 spans
  over its pool, and a clip path's smoothed edge is many spans a line: the disc under each tile's spinner (cut to its
  round box) and the panel's corners woke the eight `Thread (pooled)` threads at every step (gdb: QThreadPool::start
  from QRasterPaintEngine::drawImage from EuiEffect::draw, 490 a second). A small node (256 points or less) is now cut
  by a mask of its shape, kept, drawn straight with DestinationIn (the same smoothed edge), and a part drawn clear of a
  box's rounded corners is not cut at all. At 1.75 the switches went from 2,031 a second to about 150.
- **Every step a relayout.** A step applied the node's effect whole (`applyEffect`), which placed its parent again;
  a step now only redraws (`lookStepped`), unless it changes what the node is drawn through.
- **Sixty steps a second, and the effect's reach.** Qt's animations ran on its unified timer at 62.5 Hz (not the
  screen's 165: that suspicion was the web's and JavaFX's, not Qt's), and a turned node's effect reached half its
  size again past each side. Motions are now stepped by one clock of the layer's (`motionClock`, a QTimer named
  `motions`), all on one tick, so every mark in the window is drawn in one paint: at 30 a second while only small
  motions run (a node 24 points or less turning, breathing or fading in place: a 13 px glyph turning once a second
  moves under 1.5 px at its edge a step, which reads as smooth as at 60, and Android steps every motion at about 30),
  at 60 otherwise (a larger node, or one moving across, as a leaf falling). A turned node's effect reaches as far as
  its farthest corner turned, past its nearest edge, and a pixel.

What is left at 30 steps a second for ten marks is Qt's own repaint (about 0.6 ms a paint: its repaint manager, the
paints under the marks, the window's flush), 19 ms a second at 1.0 and 26 at 1.75, of which the effects take 7.5 and
11.6; the window repaints about 3,600 pixels a step (ten 19 px squares), and what the effects draw again offscreen is
about 4,000.

The idle audit's first line now says it: `effects <n>/s drawing <px>/s in <ms>/s` (what effects drew again offscreen
and their time), `steps <n>/s on <n> ticks/s` (motions stepped and the clock's ticks), `window painted <px>/s` (the area
of the root's paints, what the window repainted), and `painting took <ms>/s, stepping <ms>/s`; the motions' clock is
`timer QTimer motions`, and a paint's pixels are its region's, not its bounding rectangle's. `eui_test_screen` saves
what the window shows as its repaints left it (QtWalk's `screen:`), where `eui_screenshot` draws it all again. Those
numbers do not depend on the application's event filter, which in the specs' process counted nothing (QtIdleSpec's
"no paints" passed with nothing counted; it now reads the first line too).

QtSpinSpec is that window in the layer: nine glyphs turning, three in rows of a rounded panel and six on rounded discs.
They step on one clock 30 times a second (562 steps a second on 62.5 ticks with the fixes taken out); the window paints
and the effects draw again offscreen less than a 24 px square per glyph per step (11 million pixels a second offscreen
with them taken out, against a budget of 324,000); what the screen shows after each step is what a whole repaint draws,
pixel for pixel, at the app's size and 1.25, 1.75 and 2 times it; and a 48 px node turning, or a small one moving
across, steps at 60. Frame sequences of the demo before and after (spinners and rings, at 1.0 and 1.75) show the same
marks turning, the discs' and rows' corners whole.

An effect's picture starts on a pixel of the screen's (`onGrid`). The window's pixels are whole, a widget stands on one,
and on a screen of 1.25 or 1.75 pixels to each of them (QT_SCALE_FACTOR, as a desktop scaled to 175 % has it) most of
them are between two of the screen's: a widget at 98 is at 122.5. A picture made from a part's own corner, as
`QGraphicsEffect::sourcePixmap` and the parts above made it, held its pixels half a pixel off the screen's and was drawn
back between them: smoothed where it is turned, so what each step left of a glyph turning in the panel was softer and
about a pixel off what a whole repaint draws (237 to 369 pixels apart in QtSpinSpec), and put on the nearest pixel
where it is not, so a ring on a disc that cuts it had its lit wedge a screen pixel clockwise at 1.25 (QtRingSpec's
hung case, 0.05 lit reading purple). The picture now starts at a pixel of the widget's at or before the part that is on
one of the screen's too (every fourth at 1.25 and 1.75), and is drawn there; a fade across is laid from the widget's
own corner in it. `qt/scaledTest` and `qtJvm/scaledTest` run the specs that read pixels at QT_SCALE_FACTOR 1.25,
1.75 and 2 (QtScaled; `rasterTest` has them at 1), each of them drawing with the app at 1, 1.25, 1.75 and 2 times its size.

**JavaFX** had the same kind of waste, less of it: a node turning was drawn turned each pulse (words turned are laid out
again at each angle, a font strike for each: `FTFontFile.createStrike` in its samples), and a small motion changed the
scene 60 times a second, each change its bounds worked out again up the tree (`Parent.updateBounds`, most of the FX
thread's samples). A node turning or scaling is now cached as a picture while its motion runs (`CacheHint.ROTATE`, or
`SCALE_AND_ROTATE`; the app's own `cached` again after), and a small node's motion (24 points or less, given or laid
out, not moving across) is its keys sampled 30 times a second, each held (`Interpolator.DISCRETE`): 19.5 % to 10.9 % at
1.0. What is left is JavaFX's: one mark costs as much as ten (10.7 %), its software pipeline (Xvfb has no GPU for its
es2 one) putting the whole window on the screen at each pulse it renders. MotionPaceSpec: a 16 px node's turn changes
at most 30 times a second, a 30th of a turn at a time (whatever the load), and a 48 px one's between; each is cached
while it turns and given back after.

**The web** has none: a motion is the browser's own animation (`animate`), run by its compositor; over four seconds of
the demo its main thread ran no script, style or layout (0.1 % of a second a second in tasks), and painted nothing. What
headless Chrome spends is its compositor's software drawing of each frame (about 120 a second there), as it would for
any animation.

### A workspace switch over a faded photo (2026-11-30)

Voidcraft's Qt desktop at 2× (`--debug=perf,events`, switching workspaces) drew frames of 150 to 380 ms whose layout and
measure took 1 to 10: a spinner row's change 199 ms, a paragraph's 228, a tooltip's 162, and a frame caused only by a
container out of the window 150. The layer's own count said why: its effects drew 70 to 84 million pixels a second
offscreen while the window repainted 0.3 to 10 million, the window-sized box holding the photo (`Backdrop`, faded to
`Theme.surfaceOpacity`) 117 times a second. And 512 spinners were set moving out of any window in fifteen minutes, as
Voidcraft rebuilt its rows. The causes, and what each is now:

- **The box round every change, offscreen.** An effect drew again only the parts of its widget the window repaints, but
  took the box round them all where they were more than eight: a dozen spinners about the window, each its own square,
  made the photo's box and each rounded panel draw nearly all of themselves offscreen at every step. Each part is now
  drawn apart however many there are; only two that meet are drawn as one (`dirtyIn`).
- **The photo faded through an offscreen copy.** A box seen through with children was drawn offscreen and then faded,
  though the photo's box draws nothing of its own and holds one picture. Such a box now lends its opacity to the one
  thing it holds, which draws itself faded straight onto the window from its picture scaled once to the screen's pixels
  (`lendsOpacity`; EuiImage's `scaled`, made again only as its size changes).
- **Every rounded panel offscreen.** A rounded box that clips was drawn through its effect whatever it held, so a
  panel's change, and a switch of its content, was drawn offscreen and again onto the window, and once more for each
  rounded box in it. It now has an effect only while something it holds (a child's widget, what its effect draws round
  it, its shadow, its focus ring) reaches past its rounded corners or its own box (`reachesCorners`, looked at again as
  what it holds is placed, shown, shadowed or ringed); otherwise it is drawn as any widget is, its own rounded ground
  being all that is round about it. A radius set after the clip now applies the effect too.
- **Motions on what is in no window.** A motion was handed to the platform as it was set, wherever the component was.
  It now runs only while the component is in a window (`Component.inWindow`), starts as what it is in is put in one,
  and stops as that is taken out (`Component.showMotions`, walking only what has had a motion under it). On Qt a node
  put in or taken out of the window rests or runs its motion once the loop comes round, not at each insert.
- **Work charged to what changed nothing.** A frame that changed nothing in the window was charged the next paint of
  whatever else moved (a spinner's step), and every call into the layer, a read or a change out of the window, made
  each kept picture stale. Only a change to what is in a window moves `looks` on now, and a frame that made none is
  closed at once with nothing drawn.

QtPaintSpec is Voidcraft's window in the layer (a photo faded to 0.6 over 1,100 by 700, a rail of tiles with discs, a
rounded list of conversations, a rounded main panel with a tab bar, a transcript of paragraphs in rounded bubbles and a
working row, a tooltip with a shadow, ten glyphs turning), read from the layer's count of what it painted and drew
offscreen, never the clock. Before the fixes:
ten glyphs turning drew 19.4 million pixels a second offscreen for a window repainting 138,000 (the box round them
all, at every step), and a switch of the main panel's content 1.36 million offscreen for 504,000 painted. After them:
26,000 a second (the discs under the rail's glyphs, which reach past their corners), and none. On a machine shared with
other work, the same build measured back to back: at 1×, painting for the glyphs 78 ms a second before and 23 after, a
switch 9.9 ms before and 5.9 after; at 2×, 146 and 42 ms a second, and 22.8 and 17.5 ms a switch, what is left the
words and the photo drawn once at four times the pixels. Its specs: a change over the photo draws nothing offscreen
and scales no picture; a word's change deep in rounded boxes paints its own square and draws nothing offscreen; the
glyphs draw offscreen and paint under a small square each a step; a switch draws offscreen at most the rounded boxes'
corners; what the screen shows is what a whole repaint draws at the app's size and 1.25 and 2 times it; a rounded box
draws what it holds as a square box draws it, but round its corners; and a spinner in no window sets nothing moving and
paints nothing until it is put in the window, and stops as it is taken out. MotionWindowSpec (JavaFX) holds the
motion's rule as the platform is asked: nothing started in no window, once as it is put there however deep, stopped
and started again with what it is in, nothing again on a move within the window. QtSpinSpec holds as it was.

### A window composed through the RHI: what a frame costs (2026-12-01)

Voidcraft's desktop app (the Qt JVM edition, 0.1.78, KDE Wayland at 1.75, a 2194 by 1464 window) sat at about 74 %
of a core while an agent worked, its debug lines saying `steps 170.0/s on 15.8 ticks/s every 16 ms`, `painting took
794.70 ms/s` and, in a quieter window, `painting took 954.72 ms/s` for 24 ticks that repainted 23,000 pixels each.
What the window repainted was what moved (the photo and the panels only under the marks); what it cost was not.
Its window has an embed (Monaco), so it is composed through Qt's RHI (OpenGL), as every window of an app with the web
module is from its first frame since 0.1.79 (`eui_share_gl`), and there a frame costs what the repainted pixels do not
say:

- **Each swap held the drawing thread.** Qt asks for a swap interval of 1, and on Wayland it emulates that by waiting
  for the compositor's frame callback before each swap: a paint took most of a frame whatever it drew, and the app's
  own work (Voidcraft's socket, 115 to 312 calls posted a second) queued behind it, so the clock fell to 16 to 24 ticks.
  The default surface format now asks for 0 (`eui_share_gl`; `eui_test_swap_interval`, QtAirspaceSpec): frames are
  paced as before, by the motions' clock and the window's update requests, which on Wayland wait for the frame
  callbacks whatever the swap does.
- **Each frame composes the whole window, and sends the GPU the box round all it repainted.** QBackingStoreDefaultCompositor
  uploads `dirtyRegion.boundingRect()` of the backing store and draws the window again: two marks in far corners send
  nearly the whole window each step, however small the marks. Measured on a private headless KWin (GPU-backed EGL, 1.75,
  2194 by 1372): a frame through the RHI costs about 2.2 ms of the drawing thread fixed and about 1 ms more per
  million pixels of that box (two spinners close together 8.7 % of a core, with a third in the far corner 16.7 %, the
  same three drawn as plain raster pixels 2.2 %). Splitting a frame into a flush per group of marks costs the fixed
  part again for each, about what it saves, so the lever is the number of frames: a `BusyRing` round a 32 px avatar
  (40 across) ran the clock at 60 for the whole window, and in-place motions of nodes up to 48 points (was 24) now step
  at 30, as a glyph does. Debug logging's line says it: `window painted <px>/s, composed <px>/s` (the boxes uploaded,
  0 for raster pixels).

`--demo=agentwork` is that window (AgentWorkDemo: a photo under translucent rounded panels, a 12 px spinner on a 14 px
disc on the rail, a busy ring round the agent's face in the list and in the transcript, a 130 by 28 badge with a
spinner, how long the agent has been at it ticking each second, and a pill with a spinner in the transcript's far
corner). On the headless KWin at 1.75, ten seconds each:

| `--demo=agentwork` | before, RHI | now, RHI | before, raster | now, raster |
| --- | --- | --- | --- | --- |
| CPU (the process) | 22.8 % | 16.6 % | 6.5 % | 2.9 % |
| ticks, clock | 59.9/s every 16 ms | 30.3/s every 33 ms | 62.5/s every 16 ms | 30.4/s every 33 ms |
| painting took | 978 ms/s | 181 ms/s | 60 ms/s | 19 ms/s |
| effects, drawing offscreen | 304/s, 39,468 px/s | 246/s, 38,799 px/s | 315/s, 40,648 px/s | 246/s, 38,845 px/s |
| window painted, composed | 207,001 px/s | 122,113, 80.9 million px/s | 215,554 px/s | 122,260, 0 px/s |

With nothing moving (`busy=0`) it does nothing either way: no ticks, no paints, 0.0 to 0.2 % of a core. What is left
through the RHI is Qt's composition of the whole window at each frame, which only a window drawn without it (no embed;
the web view in a native child window of its own was set aside, `3ceaedca`) avoids. QtAgentWorkSpec (both editions) is
that window in the layer: everything that moves on one clock every 33 ms, the ring included; a tick a step and eight
effects at most; the window and the photo repainted only under the marks and the ring's turned reach; and with nothing
moving no frames, ticks or paints. The first two fail without the change of rate, at 62.5 ticks every 16 ms and 311
effects a second, and QtAirspaceSpec's swap interval was 1. QtSpinSpec's large motion is 64 px now.
### Seconds-long collections: the swap, the collector and its cap (2026-11-30)

Voidcraft's desktop (everyui-qt 0.1.74, Immix, `GC_MAXIMUM_HEAP_SIZE=3g`) froze for seconds now and then: frames of
1,089 and 3,716 ms almost all "draw", and its debug memory line, which counts Scala Native's collections from the
collector's own totals (`GC.getStatsCollectionTotal`, `getStatsCollectionDurationTotal`), said `gc=1 in 1708.7ms` to
`gc=1 in 9639.4ms` eleven times in its log, the heap grown to 2 and 2.9 GB with 1.1 to 2.8 GB of the process resident.
Scala Native's numbers were real all along; most windows said `gc=0` because a heap that large collects rarely.

A chat soak reproduced it: `--demo=chatsoak` streaming a reply a token per DurableSocket event (server/'s
`--ticker=20`), switching conversation every 15 s, with `ballast=150` (150 MB of small objects held, as an app holds
its history; about 205 MB alive in all), three minutes under each collector and cap side by side, a heartbeat on the
thread that draws every 16 ms (`--walk=beat:on`, `beat`) for how late it came, and the collector's own statistics
(`GC_STATS_FILE`, built with `withStatsEnabled(true)`: Immix's mark, sweep and sync per collection; Commix's stop,
mark and nullify, its sweep running beside the program). On this machine, with 80 GB in swap and a load of 12 to 50:

| cap | collector | collections | longest | p99 | heartbeat p99 / longest late | RSS |
|---|---|---|---|---|---|---|
| 256m | Immix | 25 | 118 ms | 68 ms | 4.2 / 113 ms | 365 MB |
| 256m | Commix (8 threads) | 14 | 26 ms | 23 ms | 4.6 / 84 ms | 369 MB |
| 256m | Commix (4) | 14 | 41 ms | 31 ms | 5.0 / 64 ms | 369 MB |
| 512m | Immix | 5 | 785 ms | 721 ms | 7.1 / 787 ms | 550 MB |
| 512m | Commix (8) | 5 | 258 ms | 11 ms | 7.7 / 256 ms | 554 MB |
| 512m | Commix (4) | 5 | 398 ms | 46 ms | 7.8 / 390 ms | 550 MB |
| 1g | Immix | 5 | 4,090 ms | 120 ms | 9.1 / 4,183 ms | 556 MB |
| 1g | Commix (8) | 5 | 1,048 ms | 60 ms | 9.2 / 1,061 ms | 570 MB |
| 1g | Commix (4) | 5 | 1,536 ms | 57 ms | 8.5 / 1,551 ms | 571 MB |
| 3g | Immix | 5 | 4,555 ms | 37 ms | 5.5 / 4,556 ms | 567 MB |
| 3g | Commix (8) | 5 | 1,009 ms | 15 ms | 5.3 / 1,090 ms | 574 MB |
| 3g | Commix (4) | 5 | 1,321 ms | 21 ms | 4.6 / 1,390 ms | 573 MB |

Uncapped past 512 MB the heap grew to 724 MB in each, and one collection in each run took seconds: in Immix's at 3g
the mark took 4.54 s where the others took 17 to 35 ms, and the process's page faults from disk went from 156 to
49,295 across it, 40 MB of it swapped (the memory line now says both). The kernel had put the heap's cold pages out to
swap, and the collection, marking everything alive with every thread stopped, read them back. Commix's parallel marking
overlaps those reads (a quarter of Immix's stall); a cap keeps the heap small enough to stay resident (256 MB: no stall
at all, Commix's longest 26 ms). With the machine quiet the same soak at 1g never stalled: Immix 35 to 40 ms a
collection, Commix 10 to 14. With no collector at all (`GC.none`) the heap only grows, 3.3 MB a second streaming. CPU
was the same across them (8 to 11 s in the run).

So the Qt plugin links Commix, and its binary caps the heap at 512 MB and Commix at 4 threads unless its environment
says otherwise: Scala Native reads `GC_*` from the environment as the collector starts in main, so the C++ layer's
constructor sets them first where they are not set (`setenv(…, 0)`), defined by `everyuiQtHeapCap` and
`everyuiQtGcThreads`. A value built in with `GarbageCollectorConfig` would do the same, but fails the build under a
collector that has no such setting (Immix has no thread count), so an app could not switch collector without undoing
it. 4 threads rather than Commix's own processors less one (up to 8): no measurable loss here, and a desktop shared
with other work is not all the collector's.

What a chat app allocates at rest is what its sockets bring. Under `GC.none` (whose heap size is every byte
allocated) the soak allocates 8.5 KB a second with nothing coming in, 540 KB a second with fifty small events a
second on its DurableSocket, and 3.3 MB a second streaming them into the transcript; debug logging's `perf,memory,
summary` added 30 KB a second (5 KB now, below), `all` 1.1 MB (every wake and frame said). Probed on Scala Native (spice's curl client, a
probe spec under `GC.none`), each event cost 13 KB: fabric's parser read every number through a `BigDecimal` and
built every string in a `StringBuilder` (5.8 KB for a 70-character event, 2.5 KB now); `String.getBytes(UTF_8)` costs
4.8 KB a call on Scala Native, for every frame sent (124 bytes through spice's own encoder); and the durable socket
acked the highest sequence every 100 ms whatever came in, a frame written, sent and read by the server ten times a
second from every idle socket. fabric 1.30.7 and spice 1.10.19 fix those: an event costs 10.1 KB in the probe, and the soak
at rest with its socket 421 KB a second where it was 540. Debug logging's summary counted the threads by reading
every thread's stat and status from /proc, 750 KB on the JVM every five seconds; it counts /proc/self/task's entries
now, and a report of perf, memory and summary costs 115 KB (QtIdleAllocSpec, with a window at rest allocating
nothing). Streaming, 3.2 MB a second, is the transcript re-parsing and re-laying the reply at each token. rapid
2.10.0 (spice 1.10.20 built on it) makes a task's trace a constant and a fiber one object with no lock: on Scala Native a
`map` made and run went from 360 bytes to 84, a started and awaited fiber from 4.0 KB to 0.9 (most of what is left
Scala Native's ForkJoinPool waking a worker and a thread's park). But rapid was never most of an event: the soak's
socket events cost 10.6 KB each before it and 10.1 KB after (541 to 514 KB a second at 49.6 events a second, 13.7 at
rest either way), and on the JVM's edition JFR puts 38% of an event's allocation in fabric's parser, 46% in the JDK's
socket and strings, 7% in EveryUI, 4% in spice and 4% in rapid.

## The Qt backend on the JVM: the same Scala, the layer over FFM (2026-11-29)

The qtjvm spike ran the Qt backend on the JVM, its C++ layer a shared library called through the JDK's Foreign
Function and Memory API, and found it beat JavaFX on every measure (first frame, memory, idle CPU, scroll work). It is
now an edition of the backend, `everyui-qt-jvm`, rather than a fork of it: **one backend, two editions**.

- **What is shared, and what is an edition's own.** Everything over the ABI is qt/src/main (and qt/web, qt/media),
  compiled unchanged on both: the tree, Platform, the tray and its D-Bus client, windows, the portal and GeoClue,
  settings, the players' and the guests' Scala. What differs is each edition's own directory: qt/src/native (Scala
  Native: `Abi` over the externs, `Os` over POSIX, `DBusSocket`, `LocalLock`, `SecureRandom`) and qt/src/jvm (the JVM:
  `Abi` over FFM, `Frame`, `QtLibrary`, `Os` over the JDK; the desktop's own `DBusSocket` and `LocalLock`, over the
  JDK's Unix sockets and file locks, compiled in as the JavaFX desktop has them), and the same for qt/web and qt/media
  (`WebAbi`, `MediaAbi`). Spice's client is the JDK's (network/jvm), as on the JavaFX desktop, not libcurl.
- **The bindings are generated** from everyui.h as the build compiles (project/QtAbi.scala): Scala Native's externs,
  and on the JVM a Java class per module (`Lib`, `MediaLib`, `WebLib`) with a static method per function in C's own
  types (pointers as MemorySegments). Its downcall handles are unbound (the function's address their first argument),
  static finals of a nested `Down` that needs no library to be made, so the JIT treats them as constants and inlines
  the call, and a native image makes them as it builds; the addresses are static-final MemorySegments found as the
  class is first used. The one callback is one upcall stub to a static method that catches whatever it is given to
  throw (an exception may not cross back into C) and hands the event to `Host.handle`. A declaration the generator
  does not read fails the build; each library's exports are checked against the header as it is built.
- **Words and out-values** go in a `Frame` for the call: on the thread that draws, a slice of one 1 MB scratch
  segment, a bump allocator marked as the call begins and reset as it ends (a call made from inside a callback ends
  first, so they unwind in order), and anything larger in an arena of the call's own; on any other thread (only
  `eui_after` is called from one), a confined arena of the call's own. Words the layer makes are read and given back
  (`eui_free_str`), PNGs and pixels copied out and freed, as on Scala Native.
- **The GUI thread.** `Abi.onGuiThread` starts a thread of its own, `everyui-qt`, with a 64 MB stack (as the JVM's
  first thread has by -Xss; a deep chain of reactions needs room), on which `eui_init` makes the window and `eui_run`
  runs Qt's loop; `main` waits on it. On Scala Native the program's first thread is it. Qt on Linux needs no more than
  that its GUI thread is the one that made the QApplication.
- **The libraries.** `libeveryui_qt.so` (Widgets, Gui, Core, Svg), and apart `libeveryui_qt_media.so` (Multimedia),
  `libeveryui_qt_pdf.so` (PDF) and `libeveryui_qt_web.so` (WebEngine), which need it (DT_NEEDED, found by RUNPATH
  `$ORIGIN`) and are loaded only as their module's class is first used, so a tray app never maps Qt Multimedia, a
  window maps Qt WebEngine only with its first embed, and Qt PDF only with its first PdfView. They are built with g++ against Qt
  6.4.2 in a podman container of Ubuntu 24.04 (QtFloor, qt/jvm/floor.Containerfile), each again only when its C++
  changed, and published as everyui-qt-jvm-natives-linux-x86_64 (`/native/linux-x86_64/`; the loader names
  `linux-aarch64` too). Built against the oldest Qt, they reference only `Qt_6.4` symbols and run on every later Qt 6:
  the same files run on the floor's 6.4.2 and the host's 6.12. The loader (`QtLibrary`) takes `-Deveryui.qt.lib`, else
  copies them out of the class path once into `$XDG_CACHE_HOME/everyui-qt/<hash of the core>/`, writing a file only
  where it differs, through a temporary file moved into place. sbt-everyui's `EveryUIQtJvmPlugin` adds the natives jar,
  or with `everyuiQtNatives := "host"` builds the same libraries against the machine's Qt from the C++ the jars carry.
- **Found by name.** The players and the guests are found as on Scala Native (`Os.made`, an `Instantiable`):
  `Class.forName` here, Scala Native's reflective instantiation there.
- **Relaunching.** Another window is the program started again: on Scala Native the binary, here the JVM's own
  command line as the process says it (`ProcessHandle.info`: java, its options, its class path and the main class),
  less the app's arguments, or a native image's binary; `eui_spawn` starts it apart from this process as before.
- **A native image** (GraalVM 25.3 or later; 25.0's downcalls ran some hundreds of times slower, and one build failed
  with an NPE): the jars carry native-image's metadata (META-INF/native-image): each binding's downcall shapes, the
  callback's direct upcall and its method, the module's class found by name, and `--initialize-at-build-time` for the
  `Down` classes, so their handles are made as the image builds. The metadata is generated from everyui.h and committed
  (qt/src/jvm/resources and its kin), and a compile fails where it is not as the header makes it (`sbt qtJvmMetadata`
  writes it). The natives jar tells native-image to carry its libraries, which the image copies out as it starts.
  `QtNativeImage` checks GraalVM's version (its release file) and names it where it is older.

### Checked

`qtJvm/testFull` runs QtLayerSpec, PortalSpec (the portal's chooser, Inhibit, the dock, the location, GeoClue: on
buses of the spec's own), QtSignInSpec and the shared specs on the JVM, forked, offscreen, with no bus of the
desktop's (DBUS_SESSION_BUS_ADDRESS at a path that is not there, given as the JVM is started): 101, as on Scala Native,
where QtSignInSpec runs too. `qtJvm/qtSmoke` walks the twenty demos, and `qtJvm/qtNativeImageSmoke` the same on a
native image; their screenshots match the Scala Native binary's but for what moves with the clock (a progress ring,
an elapsed time, a frame mid-animation). QtWindowsCheck and QtTrayCheck take a launch command as well as a binary,
and pass on the JVM and on the native image as on Scala Native: the primary, openWindow at a path, a plain launch
handed over (a second JVM started with this one's options and class path), the primary killed and another taking over,
a headless primary raised and given a window apart, on a private bus and by the lock file; the tray's item, menu,
notification, attention and click. The Monaco gallery and the terminal demo run their guests in Qt WebEngine on the JVM
(`monacoQtJvm`, `terminalQtJvm`). In the floor's container (Ubuntu 24.04, Qt 6.4.2, a PulseAudio null sink and source,
no network, no display) the JVM example walked the twenty demos, played a local video (VP8, its size and codec read
back), played the audio demo's four players to their ends, and recorded, played back and streamed the voice demo's
tones. A consumer's app built with sbt-everyui from published jars ran with the prebuilt libraries (copied out of
the natives jar into its cache) and with `everyuiQtNatives := "host"` (built here against Qt 6.12).

Building the libraries against 6.4 and running them on 6.12 found one thing a same-version build hides: a variant's
enum (`QVariant::value<QMediaFormat::VideoCodec>()`) reads as none across the two, so a player's codec and its tracks'
languages were empty; everyui_qt_media.cpp reads the enumerator from the variant's bytes, bounded by the enum, which
any version agrees on (Scala Native's links against the machine's own Qt, which never met it). Qt 6.4's Gui says
"Timers cannot be stopped from another thread" as a JVM process ends: its own globals are torn down by `exit()` on the
JVM launcher's thread, after the window and the loop are gone; 6.12 does not, and nothing is lost.

### Measured (2026-11-29)

The qtjvm spike's harness, rerun against the real module: the spike's screen (text, buttons, fields and a scrolled
list of 1000 rows, `everyui.spike.QtSpike`) compiled against everyui-qt-jvm, at 1280x800 under Xvfb (xcb), five runs
of each, medians. The machine was never quiet: other work kept its load at 17 to 35 (about 22 at the median) through
every run, so the times are high for all five alike; the spike's own runs were at loads of 6 to 9. "qt-native" is the
spike's Scala Native binary of the same screen (the backend as it was a release ago), "javafx" its JavaFX one.

| | Qt, JVM, Serial | Qt, JVM, G1 | Qt, native image | Qt, Scala Native | JavaFX |
|---|---|---|---|---|---|
| first frame | 730 ms | 770 ms | 259 ms | 217 ms | 1048 ms |
| RSS / PSS idle 10 s | 182 / 139 MB | 233 / 188 MB | 109 / 84 MB | 100 / 75 MB | 364 / 320 MB |
| RSS / PSS after scrolling | 219 / 176 MB | 199 / 159 MB | 120 / 98 MB | 241 / 218 MB | 436 / 391 MB |
| CPU idle, 10 s to 40 s | 0.20 % | 0.13 % | 0.07 % | 0.03 % | 0.30 % |
| scroll frame interval median / p99 / max | 16.61 / 17.80 / 18.1 ms | 16.65 / 17.95 / 93.1 ms | 16.67 / 17.79 / 44.4 ms | 16.69 / 17.56 / 23.8 ms | 16.06 / 16.13 / 16.3 ms |
| frames over 25 ms | 0 | 4 | 3 | 0 | 0 |
| the app's work a scroll frame, median / p95 | 1.02 / 2.12 ms | 1.29 / 2.95 ms | 0.83 / 1.88 ms | 0.95 / 1.98 ms | 1.04 / 1.71 ms |
| collections while scrolling | 36, 29 to 53 ms in all | 4, 15 to 173 ms | | | |

Serial is the JVM's collector to use: many small young collections, each a millisecond or so, where G1 took four of up
to 173 ms and dropped frames, and G1's heap stays larger idle. The native image starts in Scala Native's time, holds
about its memory idle and less after scrolling (its heap returned), and does the least work a frame; its worst frame (44 ms
at the median) is the one number where it trails. JavaFX keeps the steadiest interval (its own pulse, 16.06 ms) but starts
slowest and holds two to three times the memory. The binary of the example's native image is 92 MB (the libraries, the
JDK and the app in it), its build about two minutes.

## The Qt bundle: the app carries the current Qt (2026-12-01)

Matt's decision (2026-12-01): the Qt desktop app bundles the **current Qt release** and moves to each new Qt minor,
so that Qt WebEngine's (Chromium's) security fixes keep coming. There is no LTS pin, and no Flatpak for now.
`everyuiQtBundle` (sbt-everyui, both editions) lays an app out with that Qt (CONSUMING.md has the layout). The plain
path, built against the system's Qt from 6.4 up, is unchanged.

- **Qt's own binaries, unmodified.** `QtSdk` reads the online installer's package lists on download.qt.io
  (`Updates.xml`: the desktop repository, and Qt WebEngine's own extension repository, which now versions it
  apart from Qt, 6.140.0 beside 6.12.1). It fetches only the archives of the modules wanted, checks each against the
  SHA-1 Qt publishes beside it, records its SHA-256 and URL, and unpacks it with bsdtar (which keeps the links between
  a library's names) into a prefix in the cache. The unpacking runs in the bundle's podman image: Ubuntu 24.04 with a
  compiler, CMake and patchelf, and no Qt at all, so nothing there can be built against any other Qt. The archives are
  built on RHEL 9 (glibc 2.34) and run on any later distribution. No aqtinstall, no Python: the installer's lists are
  plain XML.
- **Built against it.** Qt's pkg-config files name the prefix they were built in, so pkg-config runs over the bundle
  alone (`PKG_CONFIG_LIBDIR`) with `--define-variable=prefix`. Each Qt library is passed to the link by its path,
  because Scala Native puts a `-L/usr/lib` of its own ahead of an app's options, and `-lQt6Core` then linked the
  system's 6.12.0. That failed only through a private symbol of a library it brings in
  (`QObjectPrivate(QtPrivate_6_12_1)`). libcurl stays the system's. `nativeConfig` is now uncached: its flags are what
  pkg-config says of the Qt it builds against, which none of its inputs say, and a cached one kept the system's flags
  after `everyuiQtBundled` was turned on.
- **Found by relative paths.** The binary's run path is `$ORIGIN/../lib`, set as DT_RPATH rather than RUNPATH. The
  web guests' library is opened from memory (memfd), so its own `$ORIGIN` means nothing, and it finds Qt WebEngine only
  by the executable's DT_RPATH, which glibc searches for an object with no RUNPATH. A person replaces a library by
  replacing its file in `lib/`, which is what the LGPL asks. Qt's libraries are relocatable (their prefix is the
  directory above the one QtCore is in), so plugins, `QtWebEngineProcess` and its data are found from `lib/` in the JVM
  too, where `qt.conf` beside `java` could not be. `qt.conf` beside the Scala Native binary and beside
  `QtWebEngineProcess` says the same. The JVM edition's libraries are built in the same container against the bundle,
  with run path `$ORIGIN`, and `-Deveryui.qt.lib` names `lib/`.
- **Only what is needed.** The bundle starts from the program (or the JVM's libraries), the plugins it carries and
  `QtWebEngineProcess`, and follows their `DT_NEEDED` (a small ELF reader, so no binutils) through Qt's `lib/`. A
  library of Qt's that nothing needs is never carried. Each one is copied under its soname. What is needed and is not
  Qt's is logged as the system's part. The platform theme is GTK-free: `xdgdesktopportal` is the launcher's default,
  and `libqgtk3` is not carried.
- **fcitx5-qt** is built from its 5.1.17 release (SHA-256 pinned) with `BUILD_ONLY_PLUGIN`, so its D-Bus proxies are
  compiled in and no fcitx5 library of the system's is needed. CMake's run path named the build's Qt, and a RUNPATH
  stops the executable's DT_RPATH from applying, so on the JVM it could not find `libQt6WaylandClient` (not loaded on
  X11). It is now built without one, and patchelf gives it Qt's own plugins' run path, `$ORIGIN/../../lib`. It is
  built again for each Qt version, or when its recipe changes.
- **The licence gate reads Qt's SPDX documents.** Since 6.8 every module ships an SPDX document listing each installed
  file and its licence. The gate looks up every file it takes from Qt and fails any whose licence offers no
  alternative free of the GPL and Qt's commercial licence. The Wayland compositor's libraries are caught this way
  (they are in the qtwayland archive), and Charts is caught in the check. A named list (Charts, Data Visualization,
  Graphs, Virtual Keyboard, Quick 3D, Lottie, Quick Timeline, the compositor, ...) is checked as well, whatever the
  documents say. Files the documents do not list must be ones the gate knows:
  - ICU, which is Unicode's licence;
  - FFmpeg's libraries, which must say "LGPL version 2.1 or later" and be built without `--enable-gpl` or `--enable-nonfree`;
  - Qt's FFmpeg stubs;
  - Qt WebEngine's data;
  - `QtWebEngineProcess`;
  - the QML modules' own files a guest stands on under the quick renderer (`QtPackages.webQml`: Qt Declarative's, Qt
    Quick Controls', Dialogs', folderlistmodel's and Qt WebEngine's qmldir, type descriptions, QML and pictures; their
    plugins the documents list), Qt's LGPL (`QtLicenceGate.qmlFiles`). The gate failed on all 392 of them as
    535ee5f3 first carried Controls (until 2026-12-02, when `qtBundleCheck` was first run on it); a module's file is
    named by its place now, not its name, so qml/QtQuick/Timeline/ is caught as Timeline's plugin is. The bundle no
    longer carries Qt Design Studio's `designer/` descriptions, nor Dialogs' QML for styles it has not (`+Material`,
    `+Universal`, `+Imagine`).

  The binary document labels `QtWebEngineProcess` with the build system's default for a program ("Commercial OR
  GPL-3.0 WITH Qt-GPL-exception"). Its one source file, `src/process/main.cpp`, carries Qt's LGPL, as qtwebengine's
  source document says, so it is listed as that.
- **Codecs.** Qt WebEngine's official build has proprietary codecs off, and the gate checks its summary for this.
  Qt Multimedia's FFmpeg (9.0.2) is an LGPL build and has FFmpeg's own H.264, HEVC and AAC decoders. Those are free
  software, but the formats are patent-encumbered in some countries. They are carried only by an app with players.
- **The tray** is EveryUI's own StatusNotifierItem and DBusMenu over D-Bus, in the app's process (`everyui.tray`). It
  has no Qt of its own and no separate process, so there is nothing to keep out of the bundle.
- **Not carried.** A JVM: the launcher takes `<bundle>/jre` if the app adds one, else `$JAVA_HOME` or `java`. Qt's
  translations: nothing in the layer loads a QTranslator. `qml/` imports: nothing loads QML. Qt's TLS plugins: Qt
  WebEngine has Chromium's network stack.
- **Checked** (`qtBundleCheck`) in a podman container of Arch Linux with no Qt at all, whose glibc is as new as the
  build machine's, so the host-linked binary runs there. The example and the Monaco gallery are checked on each edition:
  - starting on X11, with Qt's Core, the xcb platform and `QtWebEngineProcess` read from `/proc/<pid>/maps` and `/proc/<pid>/exe` as the bundle's;
  - starting on X11 drawn by the quick renderer, its web guest a WebEngineView whose QML plugin is the bundle's and no
    QML module missing (`start-quick`, 2026-12-02: the JVM edition's bundles of this build crashed there, a SIGSEGV in
    libQt6Quick, as `qtJvmBundle` built their Qt layer from the C++ alone, without the quick renderer's shaders, which
    an app's jars carry);
  - starting on headless Weston, with the Wayland plugin loaded from the bundle;
  - the file chooser over xdg-desktop-portal to its GTK backend (seen on the bus with `dbus-monitor`), through a new `pick` walk step;
  - the portal theme's settings read;
  - typing with xdotool's XTEST into that Xvfb, reaching Monaco (`--check=input`) through IBus and through fcitx5, each seen handling `ProcessKeyEvent` with its plugin mapped from the bundle;
  - the gate passing on the four bundles and failing on Qt Charts.

  Each run gets its own Xvfb, session bus and runtime directory. Every check passed in three runs in a row. Chromium's
  sandbox is off in the container, which gives its processes no user namespaces.
- **Sizes** (Qt 6.12.1): the example on Scala Native is 452 MB unpacked and 174 MB as .tar.gz, and on the JVM 417 MB
  and 189 MB. The Monaco gallery is 411 MB and 160 MB, and 398 MB and 183 MB. libQt6WebEngineCore is 196 MB of each,
  and ICU's data 31 MB.
- **The Quick renderer** has the bundled Qt's Quick, Qml and QmlModels (Qt WebEngine already needs them), and
  `everyuiQtQsb` gives the Qt's `qsb` for shaders compiled as the app builds. `qsb` is in the cache (Shader Tools is
  fetched with every bundle) and is never carried.
## The Qt layer's two renderers: raster and Qt Quick (2026-12-01)

Matt's decision of 2026-12-01: the Qt editions get a renderer that draws on the GPU through Qt Quick's scene graph, at
full parity with the raster one (Qt Widgets), and it becomes the default in 0.1.80; raster stays as the fallback. Both
sit behind the same ABI (everyui.h), chosen once as the layer starts, so neither the Scala nor an app changes, on Scala
Native and on the JVM alike. 0.1.80 is made of streams: A the raster's idle fix, B a bundled current Qt, C the Quick
foundation (this), D editing and input on Quick, E embeds as WebEngineView items, F accessibility on Quick, G several
windows in one runtime on both renderers, H the parity sweep, after which quick is the default.

- **The switch.** `EVERYUI_QT_RENDERER` is `quick` (the default from 0.1.80, once H closed parity; unset is quick) or
  `raster`, read once in `eui_init`; any other value is the default, said once on stderr. Quick needs a GPU API (OpenGL, Vulkan; Mesa's llvmpipe will do): where its scene
  graph comes up as Qt's software adaptation, which draws no custom material, or fails (`sceneGraphError`), every window is
  the raster's, with the same tree, said once on stderr with why and how to choose raster outright (`fallBack`).
  `EUI_INFO` names the renderer and its graphics API.
- **One model, two views.** `Node` (everyui_qt.h) is the model: what the program set, and what the layer derives from it
  (its place in the window `ax`/`ay`, its own box `ownF`, its words measured, its motion's values now). Neither renderer
  owns it. Each keeps a view of a node: raster a QWidget (`Node::widget`, as before), quick an item (`EuiItem`, a
  QQuickItem) in the quick view's table, by the node's number.
- **When quick draws.** Every change the program makes passes one place (`count(id)`), and the layer's own changes call
  the same hook (`viewTouched(id)`: a motion's step, the selection lit, a picture's bytes come); the app's size, the
  reading direction and a font loaded touch every node. The view keeps the nodes touched and brings their items up to
  date in one pass, in its root item's polish, before the scene graph's next frame; `updatePaintNode` then reads the
  model on the render thread while the GUI thread waits. Nothing is synced for a node in no window.
- **What an item is.** An item per node, its parent the node's parent's item, stacked in the children's order; at the
  node's place in its parent, `Z(x + moveX)` and `Z(y + moveY)`, in fractions of a pixel (no whole-pixel widget and
  fraction inside it, no widget grown to hold what spills: an item draws its children past its bounds); its size its own
  box (words measured as raster measures them); shown as raster shows it; turned and scaled about its box's middle; its
  opacity. Its scene-graph nodes, in order:
  - a box's fill (its colour, or its gradient's ramp, linear by the CSS angle or radial, as `brushOf` lays them), its
    rounded corners and its border, in one SDF material (`EuiBoxMaterial`, anti-aliased by the distance's own slope at
    any scale or turn); its figures (an SVG) drawn at the screen's pixels into a texture;
  - its children's shadows (raster's blurred picture of the box, made once per size, as a texture) and focus rings (the
    same SDF, a stroke alone), under every child, as raster's EuiBox paints them;
  - a picture: scaled once to its box in the screen's pixels as raster scales it, cached by picture and size, drawn
    through the texture material, which cuts it to its rounded corners by the same SDF and tints, darkens, multiplies and
    fades it in the same pass;
  - words: drawn by raster's own painting of them (EuiText's `paintWords`: the very glyphs, hinting and placing) into a
    texture on the screen's pixel grid where the node stands, made again only when the node is touched (not for a
    motion's step), its quad put on whole pixels of the screen (`snap`) however the boxes it is in move since. Painted
    twice, on black and on white, and read back as colour and coverage: Qt's raster engine places and blends glyphs
    otherwise on a picture seen through than on the window's opaque store (a line a fraction of a pixel down was drawn
    on whole ones), and its blending is linear, so the two recover exactly what raster draws (0 pixels apart at 1,
    1.25, 1.75 and 2). QSGTextNode was not used: from 6.7 only, it takes a size in whole pixels and draws glyphs scaled
    in the scene graph blurred, where EveryUI lays words out eight or sixteen times larger and draws them at a fraction
    of a pixel (`fineOf`). A glyph atlas is not needed: a long transcript makes rows only for what is in view, so what
    quick holds is about a window's worth of textures (measured: "The quick renderer at raster's parity").
  - a field, a box of lines: their editors' own paint, kept as they repaint themselves ("Input and editing on Quick",
    below); a player's frame, an embed's guest and a popup as "Embeds on Quick" has them (E).
- **Groups, clips and effects.** What raster draws through an EuiEffect, quick draws through the item's layer
  (QQuickItemLayer, reached by its properties) and an effect item of the layer's own (a C++ `QQmlComponent` that makes an
  `EuiEffectItem`; no QML engine is made): a box seen through that holds more than one thing (raster's group opacity),
  a rounded box that clips something reaching past its corners (cut by the SDF, anti-aliased), and tint, darken,
  multiply, fade and blur on what holds children, and a box that cuts something small turned at its exact edges
  (raster's `cutsExactly`). A layer's texture starts on a whole pixel of the screen where its item stands, in whole
  pixels, so it is drawn pixel for pixel; a layer's texture is taken as the frame is drawn, so its first frame is never
  empty. Qt puts the layer's source and effect in the item's parent right after it, and moves them only as the item
  moves: a box's children are stacked together, each item with its layer's items (`restackChildren`), so nothing stacked
  after it comes between the item and its effect. What is put in the window
  from out of it is brought up to date whole, all it holds with it, before anything else touched (`View::inserted`'s `back`,
  `putAside`): a change to what is in no window is told to no view, so a row taken out, changed and put back in one turn
  (a Composer's Stop and Send, with every reply) kept the item of a child it no longer held, and showed a child put back
  without the words it had let go of. QtPutBackSpec. A layer's texture is drawn again only as something in it changes, so whatever
  its texture came to hold stayed on the screen: Voidcraft's desktop (0.1.83, Qt 6.12.1, KDE, 2026-12-07) showed a
  Monaco tab's code blurred and squeezed into its theme's glow (a box blurred and cut round) until Chromium drew a fresh
  frame. An effect can now be renewed (`EuiEffectItem::renew`): before it is next drawn its layer is marked to be drawn
  again (QSGLayer's `markDirtyTexture`, a slot reached through its meta-object) and is drawn from its item in that frame.
  A layered child moved among its box's children is renewed, and every layer is (`renewAll`) once a web guest is put in
  the window, shown, or moved among its box's children, or the window comes back into sight, each guest's items then
  updated so Qt WebEngine's delegate puts its page's latest frame in the scene graph again: a frame's work at those
  moments, never at every frame. A blur's first pass is drawn inside its second's layer, so both are renewed, the second's
  grab renewing the first. QtEmbedLayerSpec: a page over part of a blurred glow, the page and the glow each its own
  colour straight after a restack and after the page's box is put away and shown. A rectangular clip is the item's own (`setClip`). Rotation, scale and
  opacity, motions' too, are the item's transform and opacity: nothing is drawn again for a step.
- **Shaders** are GLSL 440 in qt/src/main/resources/everyui-qt-quick/, baked with `qsb` (Qt Shader Tools) into packs
  for OpenGL and GLES, SPIR-V, HLSL and MSL, then into Qt resources by `rcc`, as the link compiles: EveryUIQtPlugin's
  `everyuiQtShaders` on Scala Native, QtNatives for the JVM edition (in the floor's container, with its Qt 6.4 qsb). A
  pack baked by a Qt is read by that Qt and later ones. The layer reads them at `:/everyui/quick/`.
- **Raster's widgets, undisplayed.** Quick keeps raster's widget tree beside its items, its top level never shown: it is
  what a person's input reaches (D: the window hands it every event, "Input and editing on Quick"), the editing engine
  of fields and boxes of lines, what a screen reader reads (F: "Accessibility on Quick", its places the items'), what
  `eui_snapshot` draws, and the fallback.
- **The window model, both renderers'.** A window is a `Surface` (everyui_qt_view.h): its top level (raster's
  EuiWindow, a QWidget; quick's EuiQuickWindow, a QQuickWindow), its root node, its frame clock (a frame asked, the
  first paint, the frame open), its size, place, title and icon, its screen's pixels, and a picture of it. The ABI's
  window calls (`eui_window*`, the window's own properties, the frame clock, the hooks that read the screen) go through
  it. Today there is one (`surface`), as there is one root.
- **G on it.** The layer holds a list of surfaces: `eui_init` makes the first, and a new call makes another with its own
  root. A node's window is the surface whose root it is under (`inWindow` already walks up to a root or a popup), so a
  change touches that surface's view alone; each surface's frame clock and first paint are its own; the ABI names a
  window by its root node (0 is the first, so every call today keeps its meaning). The globals that are a window's now
  (`root`, `window`, `painted`, `frameAsked`, `pendingFrame`, `startHidden`, `leaving`) become the surface's. Raster and
  quick share all of it; only a surface's top level and its view differ.
- **Where E and F go.** (D and F chose otherwise than first planned, for input and accessibility: below.) A WebEngineView is an item in the tree, drawn in the scene graph with the rest, so EveryUI's overlays over an embed are
  items above it, with no native window between. Accessibility was to be an interface per item, over `Node` as
  EuiAccessible is; F kept the model's tree and gave it the items' places ("Accessibility on Quick").
- **Checks.** `QtOnDisplay` takes the renderer, so every spec run as a program can run on both. Every spec runs with
  quick, the default, on an X display of its own (`test` and `testFull` on both editions, `qt/quickTest` and
  `qtJvm/quickTest` the display specs again at 1.75: Xvfb through Qt's xcb, GL by Mesa's llvmpipe; Qt's offscreen
  platform has no GL, and the software adaptation draws no custom material), and again with raster, the fallback,
  offscreen (`rasterTest`; `scaledTest` at three more scales); "The quick renderer, the default" below.
  `QtQuickParitySpec` draws the same tree both ways in one run, the quick window's pixels against raster's widgets
  drawn, and holds them to a small tolerance for anti-aliasing, for boxes, corners, borders, gradients, pictures,
  clips, transforms and words.

## Pages and files on an iPhone and an iPad (2026-12-31)

- **Each of an app's own pages is an origin of its own.** A `Files.source` is a file in the app's temporary directory, which a
  picture and VLC read, but never a page: a page of a `file:` address may read what is beside it, and one host for
  all of them would share one storage. So a page reads it at `everyui-page://source-<token>/`, a host no other page can guess,
  answered only to the view it was given to (`PageSource`, `PageAnswer` in swift/runtime/PagesRuntime.swift).
- **What EveryUI hears of a page it hears in a world of its own** (`WKContentWorld`): its script and its message handler
  are not in the page's, so what it says of who posted a message is WebKit's word.
- **An embed's guest is at `everyui-embed://<site>/`**, as Qt has it: WebKit takes a scheme an app answers for a secure
  origin, which workers from blobs and the clipboard need. Whether guests run is asked of the bundle (a directory named
  `everyui-…` at its root), so an app that has an editor but not its files keeps the read-only text rather than an empty box.
- **A save makes the file first, then opens the sheet**: UIDocumentPickerViewController exports a file that is there. A
  folder picked first would let the bytes come after, but asks the person for a folder rather than a place for a file.

## A secondary click in an embed (2026-12-02)

Voidcraft's desktop audit part 2: a right-click in a terminal showed nothing on Qt (the web views keep their own menus
away: raster's `Qt::NoContextMenu`, quick's `onContextMenuRequested` accepted, JavaFX's `setContextMenuEnabled(false)`),
where a browser showed its own. A secondary click in any guest is now heard by its `Embed` (`secondary`: where in the
embed, and whether a finger held it), so the app opens its own `Menu`, the same on every platform:

- **From the page's own `contextmenu`.** The engine decides what a secondary click is (a right-click, a finger held on
  Android's WebView and a phone's browser), so the guest's page says it, as it says everything else: in a web view of
  its own, the channel's script (`EmbedGuest.script`) hears it and says it to the host as words of the channel's own
  (`EmbedGuest.secondaryMark`), which `Embed.hear` keeps from the guest's listeners; on the web the page is the app's,
  and WebGuests hears it at the document, finds the embed by its element and says the same words with its id (every
  embed of a site hears the site's channel), preventing the browser's menu once a Menu opened as it was heard.
  Nothing is added to a backend's input: a press handed to a web view stays the page's (QtAirspaceSpec), and on
  Android a node that heard `pointer.menu` would take every touch from the WebView.
- **The terminal's menu is a seam.** `Terminal.menuActions` (an `Actions[TerminalSecondary]`, EveryUI's "terminal"
  provider first: Copy, Paste, Select all, Clear) and `term.menuActions` derived from it the first time it is asked
  for; `onSecondary` hears the click with the selection before the menu opens. Copy goes through `Clipboard.copy`,
  Paste through `Clipboard.read` and the terminal's `pasted` hook (a field's `PasteAction`), which the keys' paste
  meets too once set (the bridge's `offerPaste`: the textarea's paste event taken and its words sent back to the app).
- **Checked.** TerminalMenuSpec (JavaFX's web view), QtTerminalMenuSpec (a real right-click through the window under
  both renderers) and webcheck's TerminalMenuCheck (Chrome, the protocol's own right button).

## Embeds on Quick (2026-12-01)

Stream E of 0.1.80: under the quick renderer an embed's guest, a player and a popup are part of the window's scene
graph, where raster draws each as a native thing of its own beside its widgets (DESIGN.md: "The Qt layer's two
renderers"; raster keeps everything below as it was).

- **A web guest is a WebEngineView item.** Qt WebEngine Quick's `WebEngineView` is a QML type with no public C++ class,
  so the web guests' library (everyui_qt_web.cpp, still loaded with the first guest, the engine started with the first
  view, each view made as its node is first shown) makes it from a QML component by a QML engine of its own, made with
  the first guest under quick: public API only, as on every Qt from 6.4. Its words and its loading come back through a
  `QQmlPropertyMap` in its context that its QML handlers write (`heard`, numbered so the same words said twice are told
  twice): no moc, no private header. The embeds' scheme is installed on Qt WebEngine Quick's default profile. The
  library links Qt WebEngine Quick beside its widgets (`QtPackages.web`); a bundle carries the QML modules it is made
  of (qml/QtWebEngine, QtQuick's and QtQml's, and the Qt Quick Controls its delegates are: `QtPackages.webQml`), and
  without them the guest says why once and stays empty (and without Controls a page's tooltips, dialogs and pickers
  open nothing; its `<select>` is Chromium's own popup window). A link against the system's Qt with embeds checks the
  system has them (`everyuiQtCheck`).
- **Stacked like any item.** The view hangs in an item of the library's (`host`) that the window's view keeps in the
  embed's node's item, first among its children and filling it (`View::embed`, `QuickView::hold`), so the embed's
  children and every overlay after it (a dialog and its sheet, a menu, a toast, a tip, a picker) are drawn over it in
  the scene graph, and the boxes it is in seen through, clipped and turned with it. Nothing of raster's airspace
  workarounds (0.1.79) applies: the page's background is transparent, so a clear page shows what lies under it
  (`MonacoEditor(transparent = true)` over a picture shows the picture); no colour is taken from the boxes under it
  (`onBackdrop`) and no widget's stacking is stripped. Raster keeps all three.
- **Its input is its own, reached through the model.** The window's model (raster's widgets, undisplayed) is what a
  person's input is aimed at under quick (D), and the embed's node's widget is what lies under the pointer over a guest
  that nothing covers. The layer's input hears the pointer there as on the embed (the app hears a press) and hands the
  event on, at the window's point, to the Quick window's own delivery past what it does first (`View::deliver`,
  `EuiQuickWindow::deliver`), so the page has the press, its moves while held, the release, hover and the wheel; a
  click on an overlay over the guest is the overlay's, since the overlay's widget is what lies there. The guest's focus
  is its item's active focus: given by the program (`eui_web_focus`) or by a click in it, said as `EUI_WEB_FOCUS`, and
  the embed's node's widget takes the model's focus with it, so a key goes first to the program as on the embed
  (`Platform.keyEmbed`), and what the program leaves is handed to the guest the same way. A key the page leaves
  unhandled comes back from Qt WebEngine to the item it hangs in, which the layer's input hears and tells with the
  window's root: Monaco's unused Alt+Left steps back, as on raster. Its context menu is none, as raster's.
- **A page's picture is its own, or its ground (0.1.122).** Voidcraft's desktop (Qt 6.12.1, GNOME on Wayland, 2026-12-26)
  showed in an email page's box the words of a date from the header above it, blown up to fill it, or black, until the
  pointer moved over it. Qt WebEngine's delegate draws with a texture it made of the page's frame, known to Qt Quick by its
  OpenGL name alone. As the window stops being exposed the render loop tells it so (`QSGRenderThread`'s WM_Obscure:
  `sceneGraphAboutToStop`) and it deletes the texture (`releaseResources`); the scene graph is kept, the delegate's node
  with it, and exposed again with no new frame `updatePaintNode` finds no texture and leaves the node as it was, drawing
  with a name deleted (black) or given since to the next texture made (a text's words). On X11 that is a window hidden;
  Qt's Wayland plugin does it wherever the compositor asks no frame for a tenth of a second: covered, minimised, on
  another workspace, the screen locked. The same comes of a frame whose picture cannot be taken (the old texture goes
  first). And a guest taken out of the window and put back has no node until Chromium's next frame, so its box is empty.
  Each delegate is therefore given an item that draws nothing (`KeptItem`): its paint node stands beside the delegate's
  own, the one geometry node there, which public API reaches so (`parent()`, `firstChild()`, `type()`). As the window has
  synced (`afterSynchronizing`, the context current, nothing drawn yet) each guest's texture name is looked at: gone
  (`glIsTexture`), or given to another guest's texture since, and a pixel of the guest's ground takes its place in that
  frame (clear for an embed and a clear page, else the theme's background). A texture of the delegate's own making still
  there after the window was unseen (`sceneGraphAboutToStop`) is gone whatever its name says, as another window may have been
  given the name meanwhile; within a window a name can go to anything else only as the frame is drawn, after the look. The page is then asked for a frame (`mend`): its root element seen through by a
  thousandth for 80 ms, an animation from the app's own world that changes nothing the page can lay out or hear, up to
  three times; then its view a pixel narrower for 50 ms, twice; then it says so on stderr and stops. A guest shown and
  loaded with no node is asked the same after 250 ms. Asked of nothing else and costing no frame: one `glIsTexture` a guest in each
  frame the window draws. OpenGL alone, whose names are used again; under another API nothing is looked at. A video's
  frames are not in it: each is a picture of the layer's own (below), in a texture its node owns. `eui_web_lose` puts a
  guest in the fault for QtWebPictureSpec.
  **Copied before it is let go (0.1.124).** Voidcraft's pages, in plain sight, flickered to their ground every few seconds
  (0.1.122, KWin on Wayland, NVIDIA, several guests in a window). A tenth of a second without a frame is not only a window
  covered: the compositor late once does it, and the window is seen again at once, every guest in it without its picture,
  the still ones until asked for a frame. Reproduced with KWin held for 0.3 s. So as the window is about to stop
  (`sceneGraphAboutToStop`) each picture is copied on the graphics card before its delegate hears of it (`watch`: the
  layer's slot is connected first, which is the order they run in), and seen again with no new frame the copy is drawn, the
  same picture, until the page's next lets it go. The ground is left for what had no copy. Each loss is counted a guest by
  which condition decided (the window given no frame, with a copy or without; its name no texture's; its name another
  guest's) and said on stderr at 1, 2, 4, 8 and so on. Each copy is looked at as it is first drawn, nine rows of it read back,
  and timed until the delegate has a picture of the page's again (0.1.135): the line says how long the window was away
  and how much of the copy is black, a second one how long it stood, both at 1, 2, 4, 8 and so on of the copies, of those
  nearly all black, and of those that stood half a second or more.
  **Held while out of the window (0.1.139).** An item taken out of its window has its nodes deleted and its delegate lets
  its texture go; put back it has no node (`Compositor returned null texture`) until Chromium draws again. `HostItem`, what
  a guest hangs in, is told before the items in it (`releaseResources`), and asks for a job on the render thread that runs
  before the delegate's own: the picture is copied, and the copy is the guest's (`Kept::held`), not its node's. Back in a
  window with no picture yet, `KeptNode` draws it (`standsIn`), as large as it was and cut to the box, until the delegate
  has one. That one can be black all over, before Chromium has put the page in it (three of eight pages put back in one
  frame, at most returns), so while a picture is held each is looked at (nine rows read back, as a copy is), and an empty
  one drawn over by it until there is another, for half a second at most (`emptyYet`). No job runs for a window that is given no frame just then, whose pictures were copied as that began (`unseen`):
  the copy is handed on as the node goes. A load begun while away lets it go (`staleHeld`); at most 256 MB are held (`heldMost`); textures of a guest gone
  meanwhile are deleted at the next sync that has their context (`sweep`). `EVERYUI_WEB_PICTURES=unchecked` leaves the looking and the
  copying out.
- **A player's frame is a texture.** A video's frame (Qt Multimedia's video sink, made a picture as raster paints it)
  touches its node as it comes, and the view draws it as the node's picture, fitted in its box or covering it and cut
  to it (`Media::frame`): one texture a frame, with no widget painted.
- **A popup is a Quick window.** `eui_popup` (the tray's popover) under quick is a window of its own drawn by a view of
  its own (`popupViews`, by its node; `viewOf` finds it for any node under it), frameless and on top, its widget the
  model of its input; losing the focus is its `EUI_POPUP`, and it is let go as it closes. A field's or box of lines'
  own context menu stays Qt's (a native popup, D's editors).
- **Checked.** QtAirspaceSpec, QtMonacoInputSpec and QtTerminalRepliesSpec run under quick in `quickTest` (once, at the
  scales they choose), and QtAirspaceSpec's `--behind=1` holds a picture under a clear guest to the same picture drawn
  beside the panel. QtPopupSpec draws a popup by the renderer the app draws with on both renderers, and `EUI_INFO` read
  of a window's root or a popup's node names it.

## What a web guest leaves of the wheel (2026-12-03)

Voidcraft: in an email thread, each message a WebView sized to its page's full height inside a ScrollContainer, the
wheel over a message did not scroll the thread under the quick renderer (over a message's header it did, and under
raster everywhere). A turn the page cannot use must go on to the scrolls the guest is in; a page that can scroll still
scrolls first, and at its end the rest goes on, as a box of lines' words do (0f51ec30): the whole of a turn is the
page's where anything in it can move that way at all, and all of it goes on where nothing can.

Under raster Chromium says it: a scroll its page did not consume (the gesture's update acked not consumed) comes back
from Qt WebEngine to the widget the view is in (`unhandledWheelEvent`), which the layer passes up by its pixels
(`guestWheel`). Under quick Qt WebEngine drops it: the item's delegate hands an unhandled turn only to a widget
delegate (`RenderWidgetHostViewQtDelegateItem::unhandledWheelEvent`, set by QWebEngineView alone), and a WebEngineView
item has none, so the item kept every turn. Three ways to know what the page used were weighed:

- **Chromium's own answer, through the item's delegate.** Exact, but only by putting a widget delegate of the app's on
  a private class: its vtable changed between 6.6 and 6.8, and a delegate also changes how the item takes presses and
  hides. Not across the Qt versions the layer runs on (6.4 to 6.12).
- **The page's scroll before and after.** WebEngineView's `scrollPosition` is the top document's alone (a sandboxed
  page scrolls in its frame, an email in an inner box), and an answer after the scroll is a guess at when it is done.
- **The page says it (chosen).** A script of the app's own (`wheelScript` in everyui_qt_web.cpp), in a world of its
  own (ApplicationWorld: the page cannot see it, nor its mark), put on the guests' profiles so that it runs in every
  document and frame (a view's own scripts run only in its top document's process, Qt WebEngine keying them by its main
  frame, and a sandboxed page's frame, its origin opaque, is a process of its own: `chainWheel`), hears each turn on the
  window, capturing, before the page does; its listener is not passive, so Chromium waits for it before it scrolls, and
  what it reads is where things stand before the turn. It walks from what is under the pointer up to the document's
  own scroll as Chromium chains a scroll: a box whose overflow scrolls and that can go the turn's way takes it; one
  that cannot but keeps its scroll (`overscroll-behavior` contain or none) ends the chain; the document's scroll counts
  unless its overflow is hidden. What nothing takes, unless the page's own handlers took the turn (`defaultPrevented`
  once it has been dispatched: Monaco, xterm.js), it says on the console after the app's mark, across and down in
  pixels (`wheelSaid`); the layer hands that on to what the embed is in from the last turn's place, as raster does
  (`guestLeft`, a touchpad's pixels). A frame (a sandboxed page's, framed by its host document) says its own and the
  top document is asked at the turn's place for the chain round the frame (`everyuiWheelTop`), which says it again.

What it does not do: a frame in a frame has its middle document passed over (the top's chain round the outer frame and
the inner frame's own are asked); where the document round a frame reaches its end by the very turn the frame passed
up, it is asked after that scroll and the turn goes on too; and a page's own scroll by script on a wheel it does not
prevent is not seen. Each is beyond what an app's guest does today. QtWebChainSpec (both editions, both renderers):
a view grown to its 6000-pixel page, plain and in a rounded block clear and sandboxed, scrolls the thread by a notch,
a touchpad's pixels and a notch back; a view 300 high on a page 600 tall, plain and sandboxed, scrolls its page by
notches to its end and only then the thread, back up its page first, and by a touchpad's pixels the same.

## Input and editing on Quick (2026-12-01, stream D)

Everything a person does with the pointer, the wheel, a finger, the keys and an input method works under the quick
renderer exactly as under raster, on both editions, because it is handled by the same code: **raster's widget tree,
kept undisplayed beside the items, stays the model of input and the editing engine**, and the quick window hands it
what the system hands the window.

- **Why not items.** Qt Quick's own editors (QQuickTextInput, QQuickTextEdit) are private classes, reached only through
  a QML engine, and draw words with Qt Quick's text, not raster's paint, so a field would not be crisp as raster draws
  it; and every behaviour EveryUI built on QLineEdit and QPlainTextEdit (the paste offer, `fingerOn`, the scroll chain,
  the thin bar and its count of lines, undo, the context menu, password and read-only fields, `code`) would be written
  again. Aiming input by items (`QQuickItem::childAt`) would rewrite `Input` (enter and leave, the grab, double clicks,
  the context menu, the cursor) that QWidgetWindow already does. So the items draw and the widgets handle.
- **The window hands on its input** (EuiQuickWindow::event): the pointer's presses, moves and releases, the wheel,
  keys, touches, a tablet, enter and leave, native gestures, the context menu and drags of files go to the model's own
  QWidgetWindow (made, never shown: WA_DontShowOnScreen) through `QCoreApplication::notify`, so a real event stays
  spontaneous, as QTest hands one on (a wheel's turn goes up what it is over; a key is no replayed one). That window
  finds the widget under the pointer or with the focus, grabs the pointer for a press, makes enter and leave, double
  clicks and the context menu, and the layer's `Input` hears it all on the way, as under raster. One thing Qt does
  otherwise for a window never on the screen: it takes it for a widget in a QGraphicsView, whose proxy tracks the
  buttons, and never lets go of the press's widget (`qt_button_down`), which then had every move after a click; the
  layer lets it go as the last button is released (QtWidgets' exported `qt_button_down`, as QQuickWidget reaches it).
  Qt makes no enter and leave at a release for such a window either (they came with the next move, where raster's
  come at the release), so the quick window hands on a move with no button where the last button was let go, which
  makes them there; Input lets that move itself go by (`releaseMove`). QtWindowInputSpec: a card told the pointer has
  left it as a drag off it is let go, on both renderers.
- **The window is the tree's.** `QuickInput` makes the model QApplication's active window whenever the quick window has
  the system's focus (Qt makes the active widget window that of the focus window, which is none for a QQuickWindow;
  `QApplication::setActiveWindow`, deprecated since 6.5 but the only call that activates a window the system cannot):
  so its focus widget has the focus, hears FocusIn and FocusOut, its caret blinks and its selection is lit as active.
  The quick window's focus object is the model's (`focusObject()`), and its changes are the quick window's
  (`focusObjectChanged`), so the platform's input method (IBus, fcitx5) talks to the editor itself: preedit, commit,
  and its candidates at the editor's cursor rectangle through the input method's transform, which the widget sets
  relative to its top level, the same coordinates as the quick window's. Where the model's focus is an embed's guest's
  node (`euiGuest`), the focus object is the item Qt Quick gives the guest's keys (its active focus item), so a
  composition reaches the page; what Qt Quick tells of its own focus object is put right once heard, where it is not
  the window's. Each window (and a tray's popover) has its own `QuickInput` and `QuickEditors`, as its own view. The cursor a widget asks for (set on the model's window as raster's is) is the quick
  window's (its CursorChange). The model is kept at the quick window's place, so a point of the screen is the same for
  both (a context menu opens where it was asked).
- **Editors keep the focus under their own menu.** An editor's context menu (a QMenu) took the keyboard with a
  FocusOut the program read as the end of the typing, and it gave the focus to the window, which the field never had
  back: under raster too, what was typed after the menu's Paste went nowhere. `Input` no longer tells that going and
  coming back; nor, under quick, the going Qt makes as the system's focus comes back from a popup to the quick window,
  which `QuickInput` undoes at once.
- **And while their window is away** (Matt's ruling of 2026-12-01: the web focuses like the web). Alt+Tab to another app
  took the focus from a field for good on Qt (both renderers): Qt's FocusOut as the window lost the system's focus
  (ActiveWindowFocusReason) was the end of the typing, and TextInput gave the focus to the window, so the caret was
  nowhere once the window came back. Now it is not told: the field stays the focused component, as a browser's does, the window's own focus is
  told apart (`EUI_WINDOW_FOCUS`, `Platform.windowFocus`), and what is typed once the window is back lands in the field.
  Where the focus goes on elsewhere in the same window meanwhile, the field is told it lost it then; a field in another
  of the app's windows keeps its own (QtWindowFocusSpec, both renderers, `eui_test_window_away`). The JavaFX desktop
  kept it already (its field is no longer `focused` while the window is away, but stays the scene's focus owner, and
  TextInput's hand-off to the window acts only on a focused field): WindowAwaySpec holds it there.
- **The two focuses kept the same** (0.1.107, `InputView.typedIn`, every platform). An editor given
  Qt's focus while the layer refuses it (a dialog up: Qt hands it to the next editor as what had it leaves the window) is
  settled a turn later: it has the layer's focus where nothing else does, else gives Qt's back; left, it was typed into
  and its keys did nothing. A dialog a click opened gives the focus back to the field that click took the caret from
  (`WindowFocus.before`; a button takes none itself): the layer had nothing to go back to, and the leaving editor's
  FocusOut puts Qt's on the root, so letters went nowhere. A field focused before its window is shown keeps it
  (`eui_run` gives it to the root only where nothing has it). And Qt's focus is given again to the editor the layer still has it on, where Qt took
  it off by itself: after a press a drag took (a scrollbar's), and as an editor out of use (disabled, which Qt clears
  the focus of) is back in use. QtSuggestSpec (both renderers), ComposerFocusSpec on the JavaFX desktop.
- **Editors drawn as they repaint themselves** (`QuickEditors`). An editor's item is a picture of its widget's own paint
  (both grounds, as words are), made again when its editing engine asks to be drawn: QLineEdit's line control
  (`updateNeeded`) and QPlainTextEdit's text control (`updateRequest`), QObject children reached by their signals'
  names into a timer's start (Qt's own classes, no header): the caret's blink, words typed, a selection, a preedit, a
  scroll of its line; its bars' values (the wheel, a finger, the thin bar dragged); and its focus, the pointer over it,
  a child shown or hidden (the thin bar), its size and its state. Painted on a picture with an alpha channel, as raster's
  window paints them, so from Qt 6.12 the caret is drawn in its pen's colour as raster draws it (QTextLayout::drawCursor);
  on a Qt that draws it as RasterOp_NotDestination, what of the paint inverts is drawn apart as an inversion of what is
  under it in the scene graph (`EuiPictureNode::setInverts`: OneMinusDstColor, OneMinusSrcAlpha), its alpha kept.
- **Hooks drive the window as a person would.** `eui_test_window_*` hand events to the window on the screen (raster's,
  or the quick renderer's surface of it; the target window, `eui_test_target`): the pointer with any
  button and modifiers, moves, double clicks, enter and leave, a mouse's notches, keys with the focus asked of a
  shortcut first, an input method's preedit and commit (and where its candidates go), a finger (with the mouse Qt makes
  of an untaken touch), files dragged and dropped, and they read the cursor shown, the keyboard's focus and an open popup. QtWalk has a verb for
  each (`wclick`, `wdclick`, `wtclick`, `wdrag`, `hover`, `leave`, `wkey`, `notchat`, `notchacross`, `pan`, `touch`,
  `ime`, `cursor`, `focus`, `popup`, `drop`, `activate`). The layer's other hooks (`eui_test_mouse`, `_wheel`, `_keyin`...) give an event to
  the layer's hearing directly, as before: they drive the same code under either renderer, since an in-process spec's
  thread is not the one Qt runs the application's filters on.
- **Checks.** `QtWindowInputSpec` runs the example's `--demo=input` (InputDemo) as a program on a display of its own,
  drawn by raster and by quick at 1 and 1.75, its walk all window hooks: the pointer's events, cursor and a file drop on a card,
  Back and Forward by side buttons and Alt+Left/Right (a field keeping them), typing, undo, redo, selection by double,
  triple click and drag, copy, cut, paste through the program's offer by keys and by the context menu (opened where
  clicked), an input method, a password and a read-only field, Tab, code, notches over a box of lines and a page, a
  finger's drag and tap, the thin bar, the caret's blink; then quick's pictures of a field (its words, selection and
  caret) and of a box of lines with its thin bar against raster's at the same moment of the blink. `qt/quickTest` and
  `qtJvm/quickTest` add the input specs (QtHistorySpec, QtTextScrollSpec, QtPasteNameSpec, QtWordsSpec, QtIdleSpec;
  QtWheelSpec, QtSelectionSpec, QtAreaBarSpec, QtBlockActionsSpec already ran there). Under quick a node scrolled out of
  every box it is in is no longer taken as seen, so its motion rests as raster's does.

## Accessibility on Quick (2026-12-02, stream F)

A screen reader (Orca, through AT-SPI) reads the same tree under the quick renderer as under raster, with the same
objects, names, states, words and events, and each object where it is drawn: **raster's widget tree, the model of input
and editing under quick (D), stays the accessible tree**, and what the quick renderer changes is only where things are
and which windows the app has.

- **What EveryUI says on Qt (both renderers).** Every node is an `EuiAccessible` (a QAccessibleWidget over the node's
  widget): its role by ARIA's name (`Semantics.role`, else what its kind is: words are a label, a picture a graphic, a
  box a panel), its name (`Semantics.label`, `setAlt`, a text node's words, a control's words as ARIA computes them),
  its description (`accessibleDescription`, with "unavailable" and "busy" said as JavaFX says them), its states
  (checked, expanded, selected, disabled, busy, invalid, focused, focusable where it hears a click), its value, least
  and most (`SemanticRange`, the value interface), and Press where it hears a click (the action interface, which
  clicks it). Lists, tables, rows, cells, headers, tabs, menus, sliders, switches and the rest are those roles. Fields
  and boxes of lines are Qt's own editors' (QLineEdit's, QPlainTextEdit's): the text interface (the words, the caret,
  selections, words around a point), editable, multi-line, read-only, and Qt's own caret and text-changed events. The
  focus is told as it moves (`accessibleFocus`: the state focused and AT-SPI's Focus, from `RenderNode`; Qt's own for
  an editor); `LiveRegions` and `Platform.announce` are AT-SPI announcements from Qt 6.8 (an alert shown afresh before
  it); a window is a frame made active and inactive as the system's focus moves. An embed's web guest is its page's own
  tree (Chromium's, through Qt WebEngine), under the embed. What Qt's adaptor does not say the layer says beyond it
  (below).
- **Beyond Qt's adaptor (H, 2026-12-02).** Qt's AT-SPI adaptor is a virtual object on Qt's connection to the AT-SPI bus
  (named "a11y"). Once accessibility is on (an activation observer, a turn after Qt's bridge registers it), the layer
  puts its own virtual object in its place (`EuiSpiAdaptor`, everyui_qt_atspi.cpp, Linux only; Qt D-Bus is linked on
  Linux), which answers the calls below and hands every other to Qt's adaptor as it came. It is the same on every Qt
  from the 6.4 floor (the JVM edition's build) to the newest, whatever the running Qt's adaptor says of its own. What it
  knows of a node's interface beyond Qt's interfaces it asks through the interface's `interface_cast` of a type of the
  layer's own (`EuiSpiNode`: its unrounded place, and below what else it says).
- **A heading's level** is the AT-SPI attribute `level` (`GetAttributes`), from `Semantics.level`, as Chromium says an
  ARIA heading's. Qt says attributes only from 6.8 (its attributes interface), and the JVM edition builds against 6.4.
- **Relations.** `Component.labelledBy` and `describedBy` (the words on the screen that name or describe a control: a
  `TextInput`'s label labels its field) are AT-SPI's labelled-by and described-by on the control and label-for and
  description-for on the words (`GetRelationSet`, with Qt's own relations of the object), for a node and for Qt's editor
  of a field alike. Qt 6.4 has no relation for a description, so the wrapper says them all.
- **Tables.** A node whose role is a table, a grid or a tree grid is AT-SPI's table, and each cell, column header and
  row header in it a table cell, as a browser finds an ARIA table's: its rows are the rows under it, not those of a
  table inside it, and each row's cells the cells under it, not those of a row or a table inside it; what is not shown is
  left out, and every cell is one row and one column (EveryUI's tables say no span, on the web either). So the rows,
  the columns (the most cells of a row), the cell at a row and column, each cell's row, column, spans, table, and the
  header cells of its column (in other rows) and its row (in other columns); a row's `selected` chooses its cells, and
  nothing is chosen from a reader. Qt's adaptor numbers a table's cells by the table's own children, which here are
  its rows, so for the layer's tables the wrapper numbers them row by row as Chromium does (`GetIndexAt`,
  `GetRowAtIndex`, `GetColumnAtIndex`), and a column's and a row's header is the header cell in it (Qt's asks a cell
  of the first row for its column's headers, which here is the header itself). Each cell's table cell interface
  (`org.a11y.atspi.TableCell`) is the wrapper's too, on every Qt: its `Position`, `RowSpan`, `ColumnSpan` and `Table`
  (one at a time or all), `GetRowHeaderCells`, `GetColumnHeaderCells` and `GetRowColumnSpan`, as at-spi2 has them.
  Qt's adaptor has none before 6.5 (the JVM edition's 6.4 floor): there a cell's `GetInterfaces` is Qt 6.4's list (its
  `accessibleInterfaces`, word for word) and the table cell interface after it, and its introspection gains the
  interface's XML, so a reader (Orca, through libatspi) finds and reads it as on the newest Qt.
- **The app's windows are the models.** Qt lists every top-level window of the app to AT-SPI, which under quick were
  two for each of the app's: the Quick window on the screen, empty for a reader (no item is accessible to Qt Quick's own
  accessibility), and the model, never on the screen, holding the tree. The app's interface is now the layer's
  (`EuiApplicationAccessible`, a QAccessibleApplication): it lists each model in place of the Quick window drawing it,
  and no window no one sees (which also drops, under raster, Qt WebEngine's offscreen window, which held a second copy
  of a guest's page as a window of its own). A model's own interface (`EuiWindowAccessible`) is where the Quick window
  is (its place and size), shown and active as it is, and its `window()` that window; the app's focus is the model of
  the window with the system's focus. The tree's objects, paths and events are the model's under both renderers, so a
  reader's events (the focus, a state, the caret, an announcement, a window made active by D's activation of the model)
  need nothing of quick's.
- **Where each node is: its item.** `EuiAccessible::rect` under quick is the node's item's box mapped to the scene
  through every transform it is under (`View::extent`, which syncs what was touched first, as a reader may ask between
  a change and the frame), placed by the Quick window's place on the screen; under raster the node's own box (not its
  widget's, which stands on whole pixels and is grown to hold what of its children spills out), turned and scaled about
  its middle with every box it is in, as raster paints it. A turned box is where it stands on the screen either way.
  Qt's own editors say where their widgets are, so the model's native window is kept where the Quick window is
  (`EuiQuickWindow::placeModel`, as it is shown and moved; a window put somewhere before it is shown was told no move).
  `GetAccessibleAtPoint` (what the pointer is over) works from those boxes.
- **Coordinates: the screen's pixels on X11.** Every place a reader is given or gives (a component's extents, place and
  size, whether it holds a point, what is at a point, a letter's and a range's extents, the letter at a point) is in the
  screen's pixels on X11, and Qt's device-independent pixels elsewhere. On X11 Orca's pointer (`mouse:abs`) and its
  windows (Wnck) are the X screen's pixels, and Orca asks in a window's coordinates from those (`get_descendant_at_point`
  with WINDOW, its whole component use); a magnifier on X11 (GNOME Shell's, KWin's zoom) tracks the focus and the caret
  on the X screen too. So at a scale of 1.75 a box Qt says at 100 by 40 is 175 by 70 there, at 1.75 times its place from
  the screen's corner (where Qt keeps a screen's place). On Wayland a client knows no place on the screen, and a reader
  asks in the window's logical pixels, which are Qt's. What the others do: Qt's adaptor converts nothing (its
  device-independent pixels everywhere); Chromium says its DIPs (`kScreenDIPs`), the same; GTK 3 says its logical
  pixels, which its issue 1505 holds wrong (expected the scaled ones); GTK 4 says nothing on the screen (no screen
  coordinates) and a window's logical pixels. They all follow the toolkit rather than the reader, and are off by the
  scale on X11 for Orca's pointer; EveryUI gives the reader what it has. The wrapper answers those calls for every
  object of the app (a node's, a window's, Qt's editors', a guest's page's), so one tree has one space: a place is
  the object's Qt place (a node's unrounded) times the window's scale about the screen's corner, its edges rounded, and
  a point given goes back the same way before Qt's `childAt` and `offsetAtPoint` hear it. Each coordinate type is
  counted as Qt 6.12's adaptor counts it (the window: the window's interface above it; the parent: its parent's place),
  in the same pixels, where Qt 6.4's counted the window from its native position.
- **An embed's guest under quick** is Qt WebEngine Quick's WebEngineView, an item, where raster's is a widget child of
  the embed's node: raster's tree is the embed, its web view (a filler where the embed is), then the page's document.
  Under quick the node's interface lists, after its widgets, the item the guest hangs in (`View::guest`), whose
  interface (`EuiGuestAccessible`) stands where raster's web view stands: the node its parent, the item's box its place,
  and the document its child, where Qt WebEngine Quick's view would be a level of its own, with no place. The document
  says the view is its parent (Chromium's and Qt WebEngine's, out of the layer's reach), so the wrapper tells its
  parent as the item, and the tree reads the same down and up as raster's.
- **Made too early.** Qt asks for a widget's interface as it is made, before the layer has said whose node or window it
  is; that plain QAccessibleWidget was kept for good (a second window's nodes were fillers with no role). The layer
  makes the interface afresh once it knows (`accessibleAfresh`), and an announcer's likewise.
- **Why not an interface per item.** Qt Quick's accessibility (QAccessibleQuickItem) is private and reaches only items
  QML marks accessible; an interface per item over `Node` would duplicate EuiAccessible and lose Qt's editors' text
  interfaces and events, which live on the model's widgets (D keeps those widgets as the editing engine). The model is
  already the tree a reader needs; only its places were raster's.
- **Checks.** `QtAccessSpec` (both editions) runs the example's `--demo=access` (AccessDemo) as a program on a display of
  its own at 1 and 1.75, with an AT-SPI bus of its own (`AtSpiBus`: a session bus and an AT-SPI bus, each a
  `dbus-daemon` that starts no service, and `at-spi2-registryd` on them, every process's environment its own; not
  `at-spi-bus-launcher`, which from a systemd user unit starts the bus as `dbus-broker-launch --scope user` and hands the
  registry's start to the person's systemd) and a reader of its own (`AtSpi`, over EveryUI's D-Bus client), which says
  to the registry what Orca listens for, then reads, while the walk waits (`await:<file>`): the app's windows (two),
  each part's role, name, states, value, words and place, a turned box, what is at points of the screen, the guest's
  page under the embed, and the events as the keys move the focus (a window made active, the focus on a button, a check
  box, a field and a box of lines, the field's caret and text, an announcement). Places are in the screen's pixels, on
  the screen and in the window (where Orca asks), with what is at a point asked in the window, and a field's first
  letter inside the field.
  A heading says its level (two headings).
  What a reader is told to pass over (`readerHidden`) is out of the tree, with what it holds, until it is not.
  The field's label and a button's description are relations, both ways.
  A table (a chart's `ChartTableView`: a header row, a header cell leading each row) is read by its rows, columns,
  cells, numbering, positions, spans and headers.
  The guest's page is held as raster holds it (the embed, a filler, the document, down and up).
  Quick in `test`, raster in `rasterTest`.
  `QtFloorAccessSpec` (the JVM edition) runs the same demo on Qt 6.4 itself: in the floor's container (its image, the
  libraries built there, the spec's JVM and class path mounted where they are, no network, as the person whose files
  they are), on the spec's display and bus outside it, and reads the table there, each cell by its table cell
  interface. Qt 6.4 is not given the bus by AT_SPI_BUS_ADDRESS, which turns its accessibility off for good (its
  DBusConnection says it is on before its bridge listens): it finds it as on a desktop, through the session bus's
  `org.a11y.Bus` (`AtSpiLauncher`, what at-spi-bus-launcher says).

## Accessibility beyond Qt (2026-12-02)

What the other backends give a screen reader of what Quick's section above says on Qt.

- **JavaFX: labelled-by and described-by.** JavaFX links a node to its label through its own `Label.labelFor` alone,
  which sets a private field of the node; what that field answers is the node's accessible attribute `LABELED_BY`,
  and every node EveryUI makes (`Related`: a container's pane, a text, a picture, a paragraph, a field, a box of lines)
  answers it from `Component.labelledBy` instead. macOS (VoiceOver) reads it as the node's title element
  (`AXTitleUIElement`, which JavaFX gives every node). Windows (UI Automation: Narrator, NVDA, JAWS) takes the label's
  words as the name of a node that has none of its own, and of a text field, a box of lines and a combo box always:
  JavaFX names those by their label alone (their own text is their value), so a field had no name there before. JavaFX
  answers no `LabeledBy` property to UI Automation, so Windows has no relation object, only the name. JavaFX has no
  relation for a description and no attribute for either relation's other end (label-for, description-for): the words
  of what describes a node (`describedBy`: its accessible text, a text's words, a paragraph's, or what it holds) are
  said after its own help text (`HELP`: macOS's `AXHelp`, Windows' help text), as they stand when the reader asks, as a
  browser reads `aria-describedby`. On Linux JavaFX has no accessibility at all. `RelationSpec`.
- **What a reader passes over (`Component.readerHidden`)**, with all it holds: what an open dialog's sheet covers
  (`ModalStack`), as the web's `aria-hidden` and Android's `IMPORTANT_FOR_ACCESSIBILITY_NO_HIDE_DESCENDANTS` keep it.
  On Qt (both renderers, both editions: the tree is the model's either way) the node leaves AT-SPI's tree: its parent's
  interface lists its widget's children without it (`EUI_READER_HIDDEN`; while no node is hidden the children are
  Qt's as they were), so it is neither walked to nor found at a point, it and all under it say they are not showing
  (`invisible`) to one that holds them still, and the reader is told as it goes and comes (a hide or show, and the
  parent's children again). On JavaFX it is left out of the children its parent gives a reader (`CHILDREN`, through
  `Related`, which the window's root pane is too), which macOS and Windows walk the tree by; what is at a point is
  JavaFX's own pick, which a dialog's sheet covers. The web and Android kept it already; tvOS and a
  Roku below (their readers).
  `QtAccessSpec` (a covered button out of the tree until the popover's opener shows it again), `ReaderHiddenSpec`.
- **A Roku: the Audio Guide.** A Roku's screen reader reads its own components as the focus lands on them, and an app's
  own drawing not at all: EveryUI's nodes said nothing to it before. Now, as EveryUI's focus lands on a component
  (`WindowFocus`, `RenderNode.readerFocus`), and where the Audio Guide is on (`roDeviceInfo.IsAudioGuideEnabled`), it is
  told the whole of it at once over what it was saying (`roAudioGuide.Say`, `uiSay`), as `everyui.access.Spoken.focus`
  words it: its name (`Access.nameOf`, else the words of what labels it on the screen, `labelledBy`), what it is
  (button, link, check box, switch, radio button, tab, heading with its level, slider, text field, combo box, list,
  list item, picture, menu, menu item, dialog, table), how it stands (checked or not, on or off, expanded or
  collapsed, selected, its value), out of use, wrong, then its description and the words of what describes it on the
  screen (`describedBy`), and why it is wrong: "Save, button. Saves your changes", "Details, heading, level 2". The
  words are EveryUI's own, in the eleven languages (`Words`: `roleButton` and the rest). A list's row under its cursor
  is said as it moves (`setActiveRow`), and a live part's words after what is being said (`announce`) or over it
  (`alert`). A Roku has no tree of nodes to hide: what an open dialog covers is never focused, so never said. The
  example's `demo=speech` (SpeechDemo), launched with `speech=heard`, also says on the console what the guide is
  told, and `roku/demoCheck` runs it in brs-engine and fails unless the heading, the button its hint describes, the
  check box, the slider named by the words beside it and an announcement are said, in order (brs-engine has no
  roAudioGuide; the words are what a device's guide is given).
- **tvOS: VoiceOver.** VoiceOver reads UIKit's views: their label, traits, value and hint, and follows UIKit's focus,
  which EveryUI's own focus is not. Before, it heard a label's words and nothing else. Now a node's view is told what
  its component says (`ReaderState`, made once something is said): an element of its own where it has a name or a
  role that is not only a group of others; its name as its label; its role as UIKit's traits (button for a button,
  a menu item, a tab, a check box, a switch, a radio button, an option and a combo box; link; header; image;
  adjustable for a slider; search field); chosen as selected, out of use as not enabled; checked or not, on or off,
  expanded or collapsed, its number, a heading's level (UIKit has no level of its own) and "invalid entry" in its
  value; its description as its hint. As EveryUI's focus lands, VoiceOver's moves to the view (a layout change naming
  it, `uiReaderFocus`), named by its name, else its words, else the words of what labels it (UIKit has no relation),
  and hinted by its description and the words of what describes it; a list's row under its cursor likewise. What a
  reader passes over is `accessibilityElementsHidden`, with all under it. Announcements were VoiceOver's already
  (`uiAnnounce`). Checked as far as Linux allows: the strict `tvos/emitSwift` (every call the emitted Swift makes is
  the runtime's: `uiAccess`, `uiReaderHidden`, `uiReaderFocus`, `uiVoiceOverOn`) and the compiler's specs; the Swift
  itself waits for the Mac. `SpokenSpec` holds the words both are given.

## The quick renderer at raster's parity (2026-12-02, stream H)

Stream H of 0.1.80 closed what was left between the quick renderer and raster (DESIGN.md: "The Qt layer's two
renderers"), each with a spec run under quick on both editions (`quickTest`), so that making quick the default is the
one line that chooses it.

- **Shadows and rings child by child.** A box draws each child's shadow and then its focus ring, child after child, as
  raster's EuiBox paints them, so a later child's shadow lies over an earlier one's ring; quick drew every shadow and
  then every ring. A shadow is its own picture, put on the screen's pixels as raster's painter puts it: its corner on
  the nearest whole pixel, and one half way between two on the one further right and down (Qt rounds the corner; the
  vertex shader works that out on the screen's axes, which OpenGL counts upwards). QtQuickParitySpec: a ring with a
  later child's shadow over it.
- **A layer drawn where its picture is.** An item's layer (QQuickItemLayer) makes its effect the item's own size at
  the item's place, whatever the layer's `sourceRect`; the effect drew the layer's picture into that box, so a box
  seen through whose children spill past it was drawn squeezed into its own box, and turned about a point that was not
  its middle once squeezed. The effect now draws the picture at its rect in the item's coordinates (`Treatment.rect`,
  its own box `own` in the same), and turns about the item's middle, as raster turns a picture of the widget that holds
  the spill. QtQuickParitySpec: a box seen through with children hanging out of it on three sides, square, and turned
  by 20 and -36 degrees.
- **Small things turned are pictures turned.** Raster draws anything turned as a picture of it made square to the
  screen's pixels and turned with smoothing, which smooths its edges half a pixel outward; quick turned the shapes
  themselves, exactly, so a ring's half turned 18 degrees into view (11 and 16 px rings lit 0.05) was a pixel column
  narrower than raster's and read as track. A turned node no larger than 256 by 256 (raster's `small`, a ring's half, a
  spinner's glyph) is drawn through its layer, the picture made square to the screen (its own turn left out: the effect
  turns it), with a clear pixel round it so its edges are smoothed as raster's are. A large box that clips is cut by
  its scissor, as it was, even where raster cuts it exactly (`cutsExactly`, which a small thing turned in it sets):
  drawn apart, a panel would be drawn again whole at each step of a glyph turning in it. QtRingSpec runs under quick
  again.
- **Blur.** A node's blur is raster's: the node drawn into its layer from the pixel of its widget's at or before its
  corner that is on one of the screen's (as EuiEffect's `onGrid` makes the picture it blurs), then blurred across into
  a layer of the effect's own and down onto the window (two passes, each an EuiEffectItem: the first item's own layer
  makes the second, `EuiEffectComponent(2)`), by `blur.frag`. Raster's blur is a box of `blur / 2` screen pixels either
  side three times over, reading the picture's edge pixel past its edge at each pass and rounding its pixels down to
  whole levels at each (its integer division), so the shader makes each of the three passes as raster does, in whole
  levels rounded down, clamping at each, in one pass a direction: the third pass's sum of the second's pixels about
  this one, each the second's sum of the first's, kept as a sliding sum moved a pixel at a time with two sliding sums of
  the picture's pixels (the first pass's pixel leaving it and the one coming), some 16 reads a pixel for each pixel of
  the radius. (It counted each pixel's weight in the three passes exactly, as one kernel, until 2026-12-02: with no
  rounding, a level or so brighter than raster where raster's three roundings took it away.) Tint, darkening,
  multiplying and fading are done to each pixel as the first pass reads it, as raster treats a node before blurring it,
  and the cut to its rounded corners is the second pass's. QtQuickParitySpec: a box with children, a backdrop with a gradient to its edges, one
  seen through, one tinted, a picture, words and a rounded box that clips, at 1 and 1.75, held as every case is, and
  at 1, where nothing between the screen's pixels is sampled, the box, the one seen through, the tinted one, the
  picture and the words to a level of raster's in every pixel (they match to the level; before, 1,933 of the box's
  pixels were off by more). At 1.75 what is left is the pictures blurred: a box's edge between the screen's pixels is
  smoothed a little differently by each before the blur.
- **What a frame costs, counted.** Raster's paint specs count pixels painted and drawn offscreen; quick paints nothing
  of raster's and draws each frame whole on the GPU, so its cost is what it brings up to date and makes. The audit
  (`eui_audit_report`'s first line) adds, under quick: the frames put on the screen, the nodes synced (a motion's step
  among them), the items whose scene-graph nodes were made again, the pictures made into textures and their pixels, and
  the layers drawn again and their pixels (`QuickCounts`, everyui_qt_view.h, atomic as the render thread counts too).
  Counting showed two frames a step where a layer was drawn again: the layer's ShaderEffectSource asks for a frame
  each time its layer is to be drawn again (QSGLayer's `updateRequested`), though the effect takes the layer's picture
  again in the frame that changed it (`updateTexture` in its preprocess). The effect no longer hears that (it hears its
  texture changing only where it drew before the layer had a picture), and an effect is updated only where how it draws
  its node changed (a hash of its treatment), where it was updated at every sync. QtPaintSpec (Voidcraft's window):
  nothing at rest (no frame, nothing synced, made or drawn again); words changed over the photo, one texture each and
  no layer; a colour changed deep in rounded boxes, one texture; ten glyphs turning, no texture made and under 24 px
  square of layers drawn a step, a node synced each; a switch, under 40 textures and no layer. QtSpinSpec: nine
  glyphs turning, a frame a tick at most, a node synced a step, no texture made, and the six 17 px discs that cut
  them the only layers drawn.
- **A long conversation's memory.** Each item of words holds one texture, so a long transcript could have held a great
  deal; measured (QtTranscriptMemorySpec, the example's `--demo=chatperf` of 300 entries, 1100 by 800, at 1), it does
  not: the transcript makes rows only for what is in view and a node's textures go with it, so quick held 99 textures
  of 1.9 MB and layers of 1.0 MB as it opened, 133 of 2.4 MB and 1.3 MB scrolled up through it, and no more as it went
  on. RSS: raster 267 then 270 MB, quick 300 then 303 MB, the 33 MB between them Qt Quick's own (its scene graph,
  Mesa's llvmpipe here), not the words'. No glyph atlas is needed; the audit says what quick holds (`holding N textures
  of K KB and layers of L KB`, `QuickCounts`' gauges) and the walk logs it (`audit`), and the spec holds it to twice a
  window's pixels, opened and scrolled.
- **A player's frame** is drawn in its node's own box on both renderers: raster's player fitted it to its widget, which
  stands on whole pixels round that box, so a player a fraction of a pixel along drew its frame a fraction larger and
  off, where quick fitted it to the box; covering its box, quick cropped the frame to whole pixels of it and stretched
  that, where raster drew all of it over the box and cut it. Both now fit or cover the box as raster's painter does and
  cut a covering frame to the box. QtQuickParitySpec: colour bars fitted and covering, at whole pixels and between them.
  The case runs on both editions (the JVM edition's spec process crashed as it ended once players had been made in it:
  "Ending with Qt up").
- **Ending with Qt up** (2026-12-02): the JVM edition's spec process, once players had been made in it, crashed as it
  exited, every spec passed (SIGSEGV in libQt6Multimedia, from C's `exit` on the VM's thread; one run in several, with
  the session's PipeWire). The specs drive the layer without its loop, so nothing ever let Qt go: C++'s teardown of
  statics at the exit let go of Qt Multimedia's (its integration, meant to go with the application) with the
  application and its players still there, and it reached, emptying a list of work still pending, for a static of
  Qt's already gone (a Q_GLOBAL_STATIC read after its end: a null read on purpose). An app whose loop ends never gets
  there: `eui_run` lets go of the modules' things, the windows and the application first. Checked on the JVM edition
  with players playing (raster and quick, offscreen and on a display, with and without a PipeWire): quit, SIGTERM,
  System.exit on another thread and on the drawing thread all ended 0, so Voidcraft's desktop is not known to have
  met it; but a program can end with Qt up, which is the one way there, and three things now close it. The layer's end
  is `eui_end` too (what `eui_run` does after its loop), which the specs call on their Qt thread as their process
  ends; the players and the voice audio are let go of first (`mediaEnded`, an `onQuit` of the media module's: each
  player stopped, its source cleared, its player, sink and output deleted, before the windows and the application);
  and where Qt is still up at the exit (System.exit in a handler on the drawing thread, which never comes back to end
  it, or before the loop has run), the process ends there with its status and its output flushed, rather than run
  Qt's static teardown with the application alive (`eui_exit_guard`: glibc's `on_exit`, registered from a shutdown
  hook so that it runs before every static Qt registered, and it says so on stderr). QtExitSpec (both editions, as a
  program): a video and a sound playing, ended by quit, by System.exit on a thread of its own, in a handler and before
  the loop, each exits 0, with no SIGSEGV and no hs_err, the guard heard where Qt was up.
- **Ending with Qt up on Scala Native** (2026-12-02): the Scala Native spec binary (qt/test, qt/testFull, qt/quickTest,
  qt/scaledTest) died at every exit, after "All tests passed" (`ScalaNative: Unhandled signal 11`, in `~QBackingStore`,
  `QOffscreenWindow`'s destructor, `QPointingDevice::primaryPointingDevice` or `qt_call_post_routines` as
  `~QApplication` ran, as `eui_end` let the windows go), and sbt said `[success]`. Scala Native runs a program's
  shutdown hooks from a handler of C's `exit` it registers (`atexit`) as the first hook is added, and C runs those
  handlers the last registered first: every static Qt registers after it (its global statics, each made as it is first
  used) has gone before any hook runs. The specs' hook ended Qt with its statics gone. Apps met the same: Abi's
  `eui_exit_guard` was registered from a hook too, so it ran after Qt's statics had gone, and an app's System.exit let
  them go with the application up (on another thread, while its loop ran). The JVM is not affected (its hooks run
  before C's `exit`). Now EveryUIQtPlugin links a Scala Native program with `exit` wrapped (`-Wl,--wrap=exit`,
  `EVERYUI_EXIT_WRAPPED`; Linux), so every exit the program asks for comes to the layer before C's handlers, and Qt is
  let go first wherever it can be: on its own thread before or after the loop (`ended`, as `eui_end`); from another
  thread while the loop runs, the loop is asked to end and its thread, once Qt is let go, ends the process with the
  exit's status (`exitHandedOn`), the asking thread waiting unmanaged (the collector told so); where the loop has not
  ended within three seconds, in a handler on its own thread, or from another thread with no loop running, the exit
  is guarded as `eui_exit_guard` guards it (`endGuarded`). Native's Abi no longer registers the guard. The specs end the
  layer as a run ends in the process (`QtSpecFramework`, ScalaTest's framework with a runner whose `done` calls
  `QtLayerSpec.end`; the JVM's specs keep their hook). And the harness fails a run whose spec process ends badly after
  its specs (project/SpecExit.scala): sbt 2's forked tests (ForkTests hears a worker's exit only before its result)
  and Scala Native's test adapter (its process ends after the run, once the adapter is closed) never looked. Each spec
  process starts through a launcher of the build's own that writes down how it ended: Scala Native's test binary
  (qt's `loadedTestFrameworks`, QtScaled's runs) and the `java` of every forked spec JVM (`Test / forkOptions` with a
  Java home of the build's own: compiler, desktop, monacoDesktop, terminalDesktop, qtJvm). The run's cleanup ends each
  Native run (`done`, which sbt 2 asks only after the cleanup), closes the adapter and waits for each process (120 s);
  a signal, a status but 0 (Scala Native's handler ends with the signal's number) or a process still running fails the
  task, naming it. QtExitSpec on Scala Native: System.exit before the loop now lets Qt go (no guard).
  **On macOS, and main's return** (2026-12-03). macOS's linker has no `--wrap`, so a Scala Native Qt program linked
  on a Mac kept the bug, and on both OSes main's return never reached the wrap (C's start calls the system's `exit`
  itself). The first way out weighed, a handler of the layer's own registered with `atexit` from `eui_init` (after the
  application and the statics its constructor makes), does not hold: C runs `atexit`'s handlers and C++'s statics'
  teardown as one list, the last registered first, so every static Qt makes after the handler (as it first draws a
  window: its backing store, its fonts; Qt Multimedia's as the first player is made; WebEngine's with the first embed)
  is gone before the handler lets Qt go. Measured: a program of Qt Widgets alone that registers it after its
  QApplication, then draws its window and exits, dies in QThreadStorage's cleanup as `~QApplication` runs, on macOS
  (Homebrew's Qt 6.10.2, `ScalaNative: Unhandled signal 11`) and on Linux (Qt 6.12.0, SIGSEGV), as it does registered
  before Qt starts (Scala Native's hooks' handler, the specs' old end). No handler of C's exit can be late enough, and
  `__attribute__((destructor))` is earlier still (registered as the program loads). So the exit stays one the program
  calls before C's: the layer's exit is its own file (everyui_exit.cpp, with everyui_exit.h between it and the layer:
  `euiQtThread`, `eui_end` and `eui_quit` asked of the layer, `euiLoopStarts`, `euiLoopOver` and `euiLoopLetGo` told
  by its loop), and EveryUIQtPlugin links per OS (QtPackages.exitOptions): on Linux `-Wl,--wrap=exit -Wl,--wrap=main`
  (C's start calls `__wrap_main`, which calls the program's main and then `__wrap_exit` with what it returned;
  `__real_main` weak, so a program linked by an older sbt-everyui still links), on macOS the layer defines `exit`
  itself (the program's own calls are bound to it, an object's definition taken before libSystem's; the system's found
  by `dlsym(RTLD_NEXT, "exit")`) and the program's entry is the layer's `eui_entry` (`-Wl,-e,_eui_entry`: LC_MAIN names
  it, and it calls main, then that `exit`). Every way a program ends then comes to the layer first: System.exit on any
  thread, an exception out of main (Scala Native's main returns 1), main's return, Scala Native's SIGINT and SIGTERM
  handlers (they call `exit`). What does not: a library calling the system's `exit` itself (on macOS through two-level
  namespace, on Linux from inside libc), which Xlib does where its X connection breaks, on whichever thread's call
  failed (handled apart since 2026-12-03: "The window system going away" below). `NSApplication` plays no part: Qt's Cocoa platform answers AppKit's terminate by ending
  Qt's loop (`applicationShouldTerminate` sends the quit and cancels AppKit's), so it ends as a quit does, and the
  offscreen platform makes none. And the C++ library on macOS is libc++ (`QtPackages.cppLibrary`: Scala Native links
  with clang, and `-lstdc++` is Linux's). Scala Native Qt is built and checked on Linux (CONSUMING.md); its exit on
  macOS is checked by `qt/macExitCheck` (project/QtMacExitCheck.scala, tools/qt-mac-exit-check.sh): the layer's exit
  built on the Mac into a probe of Homebrew's Qt Widgets (qt/mac-exit, standing in for the rest of the layer, which
  needs Qt Quick, Multimedia and WebEngine), linked with the plugin's macOS options and once without, and run on the
  offscreen platform in each of QtExitSpec's ways (quit, exit on another thread, in a handler, before the loop, a throw
  out of main, main's return) and with a handler of C's exit ending Qt registered before Qt starts or as it starts.
  With the options each ends with its status, no signal and no crash report, Qt let go first but in the handler
  (guarded); without them the two late handlers die (status 11) and Qt is never let go in the others (each still
  ending cleanly with Widgets alone). QtExitSpec on Linux gains the throw (both editions: 1, Qt let go on Scala Native,
  guarded on the JVM); with main unwrapped it passes there as well, the layer's players surviving C's teardown with Qt
  up, so the wrap of main is the guarantee rather than a fix seen to fail without it.
- **The pages' processes before the engine** (0.1.135): the web guests' views and pages let go as the loop ends, their
  render processes are waited for (`pagesEnded`, everyui_qt_web.cpp: the loop given turns with no input, a third of a
  second at the most; some 40 ms as measured), and then the application goes, whose end stops the engine. Chromium's
  compositor, stopped with a page still joined to it that played a stream, could let its bundle of frame sinks go twice
  (`viz::FrameSinkBundleImpl::RemoveFrameSinkImpl` under `~FrameSinkManagerImpl`, Qt WebEngine 6.14: "free(): double free
  detected", SIGABRT as the app quit with its camera's preview live, seen once and never made to come again: the cause is
  read from its stack). A process that has gone has nothing joined.
- **NVIDIA's driver held loaded** (0.1.135, `holdDriver`, everyui_qt_web.cpp): `libGLX_nvidia` registers a handler of each
  fork (`pthread_atfork`), and Vulkan's loader loads and unloads it each time the graphics cards are looked for: twice by
  Qt WebEngine's in-process GPU thread as the engine starts, beside its thread that forks its processes. glibc 2.44's
  `fork` releases its lock before it reads the handler it is about to call, so one unloaded in that moment was called
  where it had been: SIGSEGV in `__libc_fork` as the app started, under raster (quick has the driver loaded for its own
  drawing), twice in some 600 starts on a busy machine. The driver is taken in once before the engine starts
  (`RTLD_NODELETE`), and its handler neither comes nor goes after (seen by logging every registration, unload and fork).
- **The window system going away** (2026-12-03): where the X server went away under a Qt app (an X session ending,
  Xwayland stopped, the server killed), the process crashed as it ended: a SIGSEGV in QThreadStorage's cleanup or in the
  GL driver's teardown (`ScalaNative: Unhandled signal 11`; on the JVM an hs_err in libnvidia-glsi), and QtDisplaySpec
  passed, asking only for a code but 0. Qt's xcb platform hears the broken connection and ends its loop with xcb's
  error (`QCoreApplication::exit`, Qt 6.12), but Xlib, which Qt's platform and the GL beneath it (Mesa's GLX, a
  driver's) share the connection through, often hears it first: Qt Quick's render thread swapping a frame (`XSync`
  under `QRhi::endFrame`), or Qt's own thread letting a window's GL go as the loop's end lets Qt go (`XGetGeometry`
  under `~QBackingStore`). Its fatal IO error handler calls libc's `exit(1)` from inside libX11, which neither the
  layer's exit (the wraps bind the program's own calls) nor the JVM's guard sees, and C++ let Qt's statics go with the
  application up and its threads drawing. Nothing of Qt's can be let go once its server is gone (its windows' and GL's
  teardown asks the server again), so the layer ends the process where the loss is first heard
  (everyui_display.cpp): on the xcb platform `eui_init` sets Xlib's IO error handler for every display of the process
  (`XSetIOErrorHandler`), and on Qt's own its exit handler (`XSetIOErrorExitHandler`, libX11 1.7 on: Qt's display's
  error handed on to it), both found by `dlsym` (the layer links no libX11; loaded with `dlopen` where Qt's platform has
  not, so GLX loaded later takes the same one); and `eui_run`, the loop over, ends it where xcb's connection has an
  error. Either way the process says so on stderr (`[everyui] the window system went away (the connection to the X
  server :N broke): the app ends (status 255), nothing of Qt's let go`), flushes and ends with `_exit(255)`
  (`DisplayGoneStatus`). 255 is Qt's own Wayland end, which the layer cannot change: Qt's Wayland platform ends the
  process itself where the compositor goes away (`_exit(-1)`, its line in Qt's log, the journal where stderr is no
  terminal), with no teardown. Where Qt is asked to reconnect (`QT_WAYLAND_RECONNECT=1`, which Plasma's session sets
  for every app so that apps outlive KWin restarting or crashing: kwin_wayland_wrapper holds the socket and starts KWin
  again on it), Qt's reconnect works, on both renderers and editions (raster draws through the RHI on Wayland; Qt's
  plain shm backing store does not reconnect at all, `_exit(-1)` from its blocking read, which EveryUI never uses).
  But it connects once, at once, and trusts what it reaches: with no compositor there it ends with 1, and with one
  that takes the connection and goes (KWin shutting down, the socket's last holder) it gets no globals and makes its
  windows' surfaces with no `wl_compositor`: a SIGSEGV in `QWaylandWindow::initializeWlSurface` under
  `QWaylandDisplay::reconnect` (an hs_err on the JVM), about one end in twelve where a plain KWin is stopped, and every
  time with a stand-in that shuts each connection; with one that never answers it waits for ever. That is Qt's own: a
  Qt Quick or Qt Widgets (RHI) program of Qt's alone (a window, QT_WAYLAND_RECONNECT=1, KWin killed and its socket
  taken by `socat UNIX-LISTEN:...,fork /dev/null`) dies the same, in the same frames, every time. So where Qt is asked to reconnect the layer guards it (`ReconnectGuard`):
  an event filter on the application looks at Qt's calls posted to its Wayland display before they run (its reconnect
  among them), and where Qt's own connection has failed (its wl_display from the Wayland platform's native interface,
  called by name: the JVM's natives build against Qt 6.4, which has no QWaylandApplication) or a connection of the
  layer's own (libwayland-client by `dlsym`) has heard the compositor go, it connects and waits up to two minutes for
  a compositor offering `wl_compositor` (one restarting behind the wrapper's socket takes the connection as it
  starts). One there, it says so and Qt reconnects (that connection the next watch; the watch alone was a moment late
  now and then, KWin closing its sockets one by one as it died, one stand-in run in ten); none, the process ends as on
  X, with the layer's line and 255. The window comes back on the new KWin and draws: KWin's own captures of it (its
  ScreenShot2 interface on a bus of the spec's own) are there after the restart and move. Under quick it hung about one
  run in three after the restart (2026-12-03, the flakes worker): Qt Quick's render thread drew unpaced (its window
  took eui_share_gl's default swap interval of 0, meant for raster's RHI composition: some 118 frames a second on a
  60 Hz output), so every buffer was with the compositor, and with the compositor gone it waited for their release
  for ever (nvidia's egl-wayland2, `drmSyncobjTimelineWait` under `eglSwapBuffers`, explicit sync), holding the lock
  Qt's reconnect needs to let EGL go (`QWaylandIntegration::reset`). The quick renderer's windows now ask for Qt
  Quick's own default, an interval of 1 (`EuiQuickWindow`): the render thread is paced by the compositor (60 frames a
  second there), meant to wait in its swap, and no longer hands the compositor every buffer; raster's windows keep 0.
  The wait was ten seconds until 0.1.148: KWin went on a desktop with NVIDIA's driver, which held its screens for
  six waits of three seconds ("Flip event timeout", once a screen and again), so the next KWin answered after 27 s, and
  the app and its tray had ended (their exit held by the driver as long). Nothing is lost by a longer one: with the
  socket held a compositor is on its way, and with nobody holding it the connection is refused at once.
  Under raster a web page's view then stayed empty where its page does not change: its picture went with the window's
  GPU context, and Chromium gives a new one for a change alone. Each embed's view is hidden and shown again, the keys
  left where they were, once Qt has told it that its context is lost (`WindowChangeInternal`, at the window's first flush
  after the reconnect: a picture made sooner goes with the old context); quick makes its pages' items again itself. The program's
  shutdown hooks do not run (they did not before: C's exit runs none of the JVM's, and on Scala Native Qt's statics
  went first). QtOnDisplay no longer passes the spec's QT_WAYLAND_RECONNECT on (a spec asks for it). QtDisplaySpec
  (both editions, both renderers): the X server stopped under the app, and the connection shut under a round trip of
  Xlib's on a thread of its own (`eui_test_display_lost`, the walk's `lose`), end with 255 and the line; the Wayland
  compositor stopped, with QT_WAYLAND_RECONNECT=1 and without, and the stand-in, 255; each by itself, no signal and no
  hs_err; and the compositor started again on the same socket (KWin behind the wrapper, killed), the app runs on and
  KWin's captures of its window show it drawn and moving after the restart.
- **The pointer leaving a guest.** Under quick a guest hears the pointer only through the moves handed to it over its
  embed, so as the pointer went onto an overlay over it (a menu) or out of the window, its page heard nothing and kept
  its hover. The embed's widget hearing the pointer leave now tells the quick window the pointer left (`QEvent::Leave`,
  which clears what Qt Quick has hovered), and the page hears `mouseout`. And Qt Quick tells an item the pointer has
  come over it with a HoverEnter alone, which Qt WebEngine does not hand its page (only HoverMove), so the first move
  over a guest was lost: it is handed on twice. Raster has no such gap (the web view's widget hears Qt's own enter
  and leave).
  QtAirspaceSpec (both renderers): the page hears the pointer gone as a menu comes up under it or as it moves onto
  one, back as it returns, and gone as it leaves the window.
- **A page's `<select>`** opens as Chromium's own list in a popup window of Qt WebEngine's (a QQuickWindow under quick,
  a widget under raster), over the guest: it needs no Qt Quick Controls. What does need them are Qt WebEngine Quick's
  delegates (QtWebEngine.ControlsDelegates: a page's tooltips, `alert`, `confirm` and `prompt`, its colour and file
  pickers), so a bundle carries them (`QtPackages.webQml`: Qt Quick Controls with its Fusion and Basic styles,
  Templates, Layouts, Window, Shapes, Dialogs, QtQml's Models and WorkerScript, Qt.labs.folderlistmodel), and a link
  against the system's Qt with embeds checks it has them. The test hooks hand a press to a popup of the app's that
  lies over the point (`eui_test_window_pointer` gives 2; `click` logs it), as the system gives a mouse's to the window
  on top. QtAirspaceSpec (both renderers): a dropdown opened, an option chosen, the page told, and the list gone.

## The quick renderer, the default (2026-12-02)

Matt's decision for 0.1.80: with every parity stream in (C, D, E, F, H1, H2, the crash and blur fixes, the a11y
follow-ups), the Qt editions draw with quick unless told otherwise, and raster is the fallback.

- **Choosing.** `eui_init` reads `EVERYUI_QT_RENDERER` once: unset or `quick` is quick, `raster` is raster, anything
  else is quick, said once on stderr. Both editions and both ways of carrying Qt (a bundle, the system's) take the same
  path: the choice is the layer's, in the one library, and a bundle's launcher passes the environment through.
- **Falling back, said once.** Quick gives way to raster, every window with the same tree, where Qt Quick is asked for
  its software adaptation (by the program, or by `QT_QUICK_BACKEND` or `QMLSCENE_DEVICE`, which Qt Quick reads only as
  its scene graph starts: QtRendererSpec found such a run crashed as the offscreen one below did), where the platform
  draws through no GPU API (Qt's offscreen, minimal, linuxfb and vnc platforms) or no OpenGL context can be made (both
  checked once, before the first window: `noGpuHere`, Qt's own answer where it has one, else a context made and dropped;
  "The quick renderer's first window" below), where its scene graph comes up as the software adaptation, or where it
  fails (`sceneGraphError`).
  Each says it on stderr itself, once whichever window finds it (`fallBack`): `[everyui] the quick renderer cannot draw here (<why>): raster, the fallback, draws every
  window. ...`, with what quick needs and how to choose raster outright; Qt's own log would go to the journal where
  stderr is no terminal. The check came of making quick the default: on Qt's offscreen platform (the smoke walk's, any
  headless run) Qt Quick takes its software adaptation by itself, unasked (the platform says it renders nothing through
  the RHI, which only Qt's private side reads; offscreen even where it can make a GLX context on an X display, as under
  xvfb-run), and its renderer crashed on the first frame over the layer's own materials (a null in its node walk,
  `__dynamic_cast` from `QSGNodeVisitorEx`), before `sceneGraphInitialized` could say it was software: every demo of
  the smoke walk ended with SIGSEGV. Now an offscreen run says why and draws with raster. QtRendererSpec (both
  editions, as a program): quick with nothing asked and for a name unknown (said once), raster asked for (nothing said),
  and raster, said once, offscreen with an X display and without, with no GL on xcb (`QT_XCB_GL_INTEGRATION=none`) and
  with the software adaptation asked for; the walk's `renderer` logs the layer's line.
- **The specs.** `test` and `testFull` on both editions run every spec under quick, on an X display of their own
  (`QtXvfb.shared`: one Xvfb per project for the sbt's life, named to the specs twice as `quickTest`'s are, stopped as
  sbt ends; `Test / envVars` gains it on top of `qtSpecApps`, the rest of their environment). `rasterTest` runs every
  spec again under raster, offscreen, with raster asked for by name (`QtXvfb.raster`), as `test` ran them before; the
  native edition's `SpecEnvironment` asks for raster itself wherever it is not a quick run, the JVM's requires it.
  `quickTest` is now the display specs at 1.75 alone (`test` has them at 1), and `scaledTest` stays raster's, at 1.25,
  1.75 and 2 (`rasterTest` has them at 1). The specs that run every app under both renderers themselves and look at
  nothing their own process draws are left out of `rasterTest` (`QtScaled.bothInTest`): `testFull` has run them whole. The landing tier runs `rasterTest` beside `testFull` wherever the Qt specs run (`Landing.qtRaster`), and
  `releaseCheck` with every check. A spec whose expectation is a renderer's says which by its `assume` and its name:
  raster's paint counts (QtPaintSpec, QtSpinSpec, QtAgentWorkSpec's repaint), quick's own counts (the same specs'
  quick cases, QtAgentWorkSpec's layers: the marks drawn again through their layers alone, within raster's reach, and no
  item or texture made again), the parity cases (QtQuickParitySpec, quick only: it draws both). The first run of the
  whole suite under quick found nothing else: 553 of 554 passed, the one QtAgentWorkSpec's raster repaint count; on
  master since (the calls, the backdrop video, the exit wrapped), 613 of 613 on Scala Native and 614 of 614 on the JVM
  (one earlier JVM run lost QtCallSpec's quick call at a load of 50; it passed alone, 18 of 18, and in the next run).
- **What the software RHI costs the specs.** Under quick the specs draw through Mesa's llvmpipe on the run's Xvfb;
  measured on the shared machine the same afternoon (load 25 to 65 from other builds, so the clock's times are loose):
  Scala Native's whole suite under raster offscreen 15 min 47 s (the old `testFull`, 538 passed) and 17 min 47 s
  (`rasterTest`), under quick 17 min 13 s (`testFull`, 554 run: the quick-only cases now run, raster's are canceled);
  the JVM's under raster 19 min 6 s (`rasterTest`), under quick 18 min 21 s (`testFull`). On master since, with more
  specs: Scala Native's raster 18 min 34 s, quick 18 min 33 s (613 run); the JVM's raster 19 min 33 s, quick 19 min
  40 s (614). Most of either is the
  specs that run apps as programs and wait on them, not drawing; quick adds nothing that matters, and the Qt checks now
  run the suite twice (`testFull` and `rasterTest`).
- **What the default buys** (`--demo=agentwork`, Voidcraft's window while an agent works, on a private headless KWin
  with GPU-backed EGL at 1.75, as "Qt: a window composed through the RHI" measured it; three runs of ten seconds each,
  the same binary): quick 3.5 to 4.6 % of a core (the drawing thread 0.9 to 1.3 %, Qt Quick's render thread 2.5 to
  3.2 %), raster's pixels 1.9 to 2.7 %, raster composed through the RHI (what an app with embeds had) 6.9 to 7.8 %.
  Quick draws 31.4 frames a second on the motions' 30.4 ticks, syncs 154 nodes a second, draws the marks again through
  92 layers a second (276,000 px/s) and makes 2 textures a second (the ticking time's words); raster paints 15 to 30
  ms/s, the RHI 69 to 101 ms/s and composes 54 million px/s. At rest (`busy=0`) quick does nothing: 0.1 %, no frames.
  So against what an app with an embed drew with before, quick takes about half the CPU and moves the drawing off the
  drawing thread; against plain raster pixels it costs about 1.5 % of a core more, and some 160 MB more memory (311
  MB against 148; the RHI's 347), Qt Quick's scene graph and the GL driver.

## The quick renderer's memory (2026-12-03)

Voidcraft's agentwork window (`--demo=agentwork` with its photo, on a private headless KWin with NVIDIA's GPU EGL,
3840 by 2400 at 1.75; Scala Native; the process's private dirty memory, smaps, three runs each) took 182 to 185 MB
under quick, 111 to 114 MB as raster's pixels and 195 to 197 MB through the RHI. What quick costs over raster:

- **The scene graph's GL context, on its render thread: about 50 MB, the driver's.** glibc's arena for Qt Quick's
  render thread held 48.5 MB in use (`malloc_stats`), and the allocations of 16 KB and more still held there (a preload
  logging each with its thread and caller) were 55 MB from `libnvidia-eglcore`, none from Qt or EveryUI: a 14 MB block
  that is the driver's shader disk cache (12 MB less with `__GL_SHADER_DISK_CACHE=0`), 6.4 MB of command buffers, and
  64 KB for each of about 190 buffers, a vertex and a uniform buffer for each of the scene graph's 98 batches (every
  node a batch of its own: each material's uniforms are its node's, and `RequiresFullMatrix`, so none merge). The
  mappings of `/dev/nvidiactl` hold 10 MB more. Raster pays the same for a context of its own where it composes through
  the RHI (its main heap 43 MB larger), and the web engine's share context is in both. Neither the basic render loop
  (the context on the GUI thread), nor no depth buffer, nor no threaded optimisation changed it.
- **What EveryUI held: the photo twice.** Its textures and layers were 8.7 MB and 56 KB, the window's photo, words,
  rings and badge; but each item kept the picture it made a texture of (`EuiItem::Picture`: Qt's texture lets go of its
  own copy as it uploads it), so the photo scaled to the window was held again on the CPU, beside the node's own
  decoded picture, which raster draws from. Each picture is now let go once it is in its texture (`picture`, `sent`):
  a piece already made for its key is kept as it is, and one whose texture went with its node (its item put in the
  window again: `remake`; its scene graph made again: `lost`, made again by the next sync) is made again. The audit
  says what the items still hold (`pictures of <n> KB`); shadows, which a parent draws from its children's, are kept.
- **glibc's free pages, under both renderers.** The pictures a frame makes and lets go (a text's paint on black and on
  white, a decoded or scaled picture) left the arenas holding 12 to 15 MB free. The layer hands them back
  (`malloc_trim`, half a millisecond) at most every 10 seconds while frames run, and as the motions come to rest at
  most every second, with no timer of its own (QtIdleSpec).

After both: 156 to 161 MB under quick, 100 to 102 MB as raster's pixels, the CPU the same (3.9 to 4.0 % of a core under
quick, 2.2 to 2.5 % under raster). What is left of quick's extra is the driver's context. QtQuickMemorySpec holds it, on
an X display of its own with Mesa's llvmpipe: under quick the textures and layers within a window and a half, no more
as it runs, and the items' pictures under 1 MB (4,042 KB before: the photo); on Scala Native quick's private dirty
memory within 64 MB of raster's (37 MB measured there), and neither growing by more than 16 MB as it runs.

## The quick renderer's first window (2026-12-04)

Voidcraft measured its desktop launch (the JVM edition, its jars cached) on 0.1.80's candidate d45778b5: its content
began ("window start", its own mark as the launch's `run` starts) 997 ms after the process under quick, 796 under raster
and 778 on 31a5f7fb, before quick. Everything before the content is `eui_init` and what QtDesktop does around it, and
what differs between the renderers is in `eui_init`, on the drawing thread:

- **Both:** the QApplication, the first window's widget (`madeWindow`, no native window yet), input and ticks.
- **Quick, before:** `quickView`, which (1) asked whether GL works by making a context and dropping it (`noGpuHere`'s
  probe: where GL had not come up yet, the driver loaded and set up here); (2) made the QQuickWindow, whose constructor
  chooses Qt Quick's render loop (`QSGRenderLoop::instance`) from the platform's ThreadedOpenGL capability, which on
  xcb's GLX makes a context of Qt's own and makes it current (`QGLXContext::queryDummyContext`) and on Wayland brings
  EGL up for its client buffers; and (3) made raster's undisplayed widget tree a native window for input
  (`QuickInput`: `model->winId()`). With `QT_WIDGETS_RHI=1`, which `eui_share_gl` set for any app with embeds
  (Voidcraft has them) so raster's window is composed through the RHI from the first, `QWidget::create` made that
  window an OpenGL surface and called `createRhi` at once: a GL context and a QRhi on the drawing thread for a window
  that is never on the screen and never flushes (`QWidgetRepaintManager::flush` returns for WA_DontShowOnScreen). Up to
  three GL contexts before the app's first component, two of them thrown away or never used.
- **Raster:** nothing of GL until its window is shown in `eui_run`, after the content is built.

After the content, quick's first frame is the render thread's (Qt's threaded loop wherever GL is threaded): its
context, the global share context (`AA_ShareOpenGLContexts`, made lazily by the first to ask, here the scene graph),
the QRhi, the shaders (the .qsb packs read from the layer's resources and made as each material is first drawn), and
the frame. None of it is on the drawing thread, so it runs while the drawing thread finishes its turn.

**What changed.**
- **No RHI for raster's widgets under quick.** `eui_share_gl` only asks for it (`rhiAsked`), and `eui_init` sets
  `QT_WIDGETS_RHI` once it knows raster draws (`composedByRhi`), before any widget has a native window: Qt reads the
  variable once, at the first (`QBackingStoreRhiSupport::checkForceRhi`). Under quick the model's window is a plain
  one with a backing store it never flushes, so it makes no GL surface, context or QRhi, and holds none of their memory.
  Every window and popup under quick gains the same (each `quickView` makes its model a native window). Raster, asked
  for or fallen back to in `eui_init`, is composed through the RHI as before (QtAirspaceSpec). One case loses it:
  where Qt Quick started and then failed (`sceneGraphError`, the software adaptation found late: `rasterNow`), the
  widgets' windows were made without the RHI, so the first embed there makes its window again, as before 0.1.79; a
  failure found before the first window (`noGpuHere`, the software adaptation asked for) still sets it.
- **Qt's answer, not a probe.** `noGpuHere` asks `QOpenGLContext::supportsThreadedOpenGL()`, the very question Qt
  Quick's constructor asks next, which Qt answers once and keeps. Yes (NVIDIA, a current Mesa on X11 or Wayland): GL
  is up and nothing more is made; a context that still cannot be made is the scene graph's error and raster takes the
  window, as for any failure. No (no GL integration, or GL Qt keeps to one thread: llvmpipe, nouveau, an old Mesa,
  `QT_XCB_NO_THREADED_OPENGL`): a context is made and dropped, as before, and that answers it. The offscreen, minimal,
  linuxfb and vnc platforms and the software adaptation asked for are refused before any of it, as before.

So before the content quick now makes one GL context on the drawing thread on X11 (Qt's own, to choose its render loop)
and none on Wayland (EGL brought up), where it made up to three.

**What stays, and why.**
- **The render loop's choice brings the platform's GL up in `eui_init`.** Qt Quick chooses its loop in the
  QQuickWindow's constructor, and the question needs the GUI thread (the dummy context's QOffscreenSurface is made on
  it). Making the QQuickWindow later, at `eui_run`, would move the same cost from before the content to before the
  first paint, and every node's item, the input model and the window's surface are the view's from `eui_init` on.
  Qt Quick's own GL work (the render thread's context, the RHI, the shaders) starts only as the window is first
  exposed; there is no public way to start it while the app builds. Loading the driver's libraries on a thread of
  EveryUI's own, outside Qt, would only overlap something if it started before `eui_init` (on X11 before Qt's
  XInitThreads, in QApplication's constructor): in the layer's library constructor, so in every process that loads
  the layer, raster's runs and the spec JVMs included, loading a GPU driver none of them may use. Not done; it is the
  lever left if the measure below shows quick's `window` still most of the gap to raster on the GPU.
- **Raster's widget tree beside the items** is the input model, the editors and what a screen reader reads; it is
  built once, from the same calls, and never painted (`unpainted`, and Qt's flush skips it). The items are made from
  the nodes in the view's first polish, before the first frame. Nothing is built twice.
- **The shaders** are read and made on the render thread as the first frame draws, not on the drawing thread.

**Measuring it.** With `--measure=1`, QtDesktop logs `[measure] Qt up: init <ms> app <ms> renderer <quick|raster>
rhi <0|1> check <ms> <how> window <ms>, <ms> after the process began` (`eui_start_report`: `eui_init`'s whole time, its
QApplication's, the renderer drawing, whether raster's widgets go through the RHI, quick's check and how it was answered:
`platform`, `api`, `qt`, `probe` or `asked`, and the first QuickView's making). QtLaunchSpec's "A chat app's first
window under the quick renderer" launches `--demo=startup` to its first paint three times under each renderer,
interleaved, and holds quick's model to no RHI (raster's to the RHI, the example having embeds), and quick's least work to
raster's: in `eui_init` 700 million instructions over it at the most, in building the content 1.5 times it, and from
there to the first paint 3,700 million over it (0.1.107; 280 million, 1.0 times and 2,000 million as measured). Work, not
time (`eui_instructions`, the kernel's count for the drawing thread and those it starts, in the log's `work`): the same
launch is the same instructions to 0.2% under any load, where its time differed by more than the margins it was held to
until then (100 ms and 250 ms). Those margins are for Xvfb with Mesa's llvmpipe, where Qt keeps GL to one thread (Qt Quick's basic loop: the first frame on the drawing thread); on the GPU the
numbers to read are Voidcraft's: `--demo=startup --measure=1` and Voidcraft's own launch on NVIDIA (X11 and Wayland),
quick against raster, 0.1.80 against this.

## Several windows in one runtime (2026-12-01)

Voidcraft asked for it and Matt approved it (0.1.80, stream G): every window of a desktop app in one process, where
since 0.1.64 each was a process of its own ("Windows on the desktop: one process per window", below, now history). A
process per window changed nothing that was one per app, but each window paid for a whole app (56 MB of its own on Qt,
a JVM each on JavaFX), shared nothing in memory, and kept its own sockets to the server. Qt (both editions) and the
JavaFX desktop have it, and since 0.2.8 an iPad whose app asks ("Several windows on an iPad"); the web, Android, a Roku
and an Apple TV keep the one window, with no change to them but the names below.

**The model, `everyui.Window`.** A window is an object of its own: its root (`WindowRoot`, which `ui` is while it acts:
`def ui = Window.current.root`, a top-level definition where `ui` was an object, so `ui.children`, `import everyui.ui`
and `ui eq x` read as before), and what is its own. `Window.current` is the window acting: the one an event came to (the
backend says so as it hands the event on: `Window.act`), the one a timer or `Platform.later` was asked in (on the thread
that draws: the backend carries it to the call, `Window.asked`), or the one being opened while the launch's `run` makes
its content (`Window.within`). The first is made as it is first asked for, as `ui` was, so a platform of one window never
sees another. `Component.window` walks up to a root (no field on every component; a component in none is the window
acting's). The backend keeps its own of a window on it (`Window.platform`: `QtWindow`, `FxWindow`).

**What became a window's**, each where a global stood, the global now the window acting's:
- the focus: `object Focus`'s state became `WindowFocus` (a class, one a window, `Window.focus`), and `Focus` forwards
  to the window acting's, or to a component's own window where it is given one (`focus()`, `admits`, `hears`, `confine`,
  `dropped`, `restore`); `offScreen` and `placed` look in every window. What is the app's once stays in `Focus`:
  `activity`, `remotePointer`, `settled`, the looks (`decorate`, `ring`) and the pure walks (`within`, `candidates`).
  The keys are listened to once (`Focus.listen`), and go to the window they came to;
- the screens: `ScreenManager.running` is the window acting's (`Window.screens`), and a manager's `window` is the one
  acting as it is first asked for, its `host` that window's root; its Back, home and page are its window's focus's;
- the shortcuts in force: `Keymap.shown` and `Keymap.layers` (a closer keeps the window it was opened in);
- the dialogs (`Modal`'s stack became `ModalStack`, `Window.modals`), the toast (`ToastSlot`), the tip (`TipSlot`), the
  leave guards (`WindowGuards`), coach marks (`Spotlight` keeps the root it was made over), the pointer followed
  (`Pointers` hears each window's root), a drag's catcher (`PointerDrag`, the target's window);
- the paths and their history, the window's values (`windowSetting`), its size, screen, focus among the system's
  windows, being away and closing: the desktop's backends keep these per window (`everyui.window.WindowFacts`, shared
  by JavaFX and Qt), and `Platform` reads the window acting's;
- rest: each root rests on its own window's away (`WindowRoot` hears its window's `onAway` and `onResume`).

Overlays bound to `ui`'s size (a menu's width, a sheet's height, a toast's place) read the root of the window they are in
(`window.root`, or a root kept as they were made), never `ui` again later: a binding is read again whenever what it
follows changes, in whatever window acts then. **The frame loop** stays one (`Frames` has one): the first manager to run
starts it, and it steps every window's manager, each as its window acts; the clock moves once a frame. A manager run
again in its own window takes the loop over, as before (the specs').

**What stays the app's**, once: settings, `UiScale` (the Qt layer's zoom applies to every node, so the app is drawn at one
size in all its windows: the size is the person's choice of the app's), the theme, language and direction, the seams,
`Keymap.global`, the tray and notifications, the network, and the words selected with the pointer (one window's at a
time, as one page's in a browser: a press in another lets them go).

**The Qt layer's windows** (everyui_qt.h: `Win`). A window is a top level (an `EuiWindow`), the node its content is (its
root; `Node::top` marks a root), and what of the frame clock and of closing is its own (its first paint, hidden before
it was shown, closing as the program asked, closed). The ABI names a window by its root (0: the first still open), so
every call that named the one window keeps its meaning: `eui_window`, `eui_window_place` and `eui_window_geometry` take
it first; `eui_window_open(root, w, h)` makes another (its content a node in no window), shown by `eui_window`;
`eui_window_of(node)` says the window a node is in; `eui_window_facts` a window's pixel ratio, focus, refresh rate,
minimised and shown. The window's events (`EUI_RESIZE`, `EUI_WINDOW_FOCUS`, `EUI_CLOSE`, `EUI_FIRST_PAINT`,
`EUI_PRESENCE`) and a key that came to it are told with its root as the node, and the program makes that window act
(`Host.handle`; a pointer's event finds its window by `eui_window_of`, only where more than one is open). The globals
`window` and `root` are the first window still open, for a call naming 0 and the modules. The frame clock is the app's:
ticks are paced by the first window that has painted and is shown, and any window's paint closes the frame. A window
closed for good is told (`EUI_CLOSE` 1, the program taking its content apart), then let go as the loop comes round; the
last ends the loop unless `eui_keep_running` (Qt's own count of windows is off: `setQuitOnLastWindowClosed(false)`). The
test hooks address a window chosen by `eui_test_target` (the first by default). `eui_spawn` is gone.

**The window model both renderers share.** `Win` is the window; a renderer's view of it hangs off it. Under the Qt
Quick renderer every window has its own `Surface` and `View` (`Win::surface`, `Win::view`, stream E), made by
`quickView` as `eui_init` makes the first and `eui_window_open` each after it, its raster widgets kept undisplayed as
the model of its input; under raster both are null and the window's top level is all. A change goes to the view of the
window the node is in (`viewOf(id)`, by `winOf`), a change of every node (the app's size, the direction, a font) to
every view (`eachView`), and a node let go to each view, as one it was in before may hold an item for it. Each call
naming a window goes to its surface where it has one (`eui_window*`, `eui_window_frame` and `eui_window_restore` among
them, the title and icon, `eui_window_facts`, `eui_test_screen`, `eui_test_window`, `eui_screenshot`), and the frame
clock's update requests on Wayland to the paced window's. The Quick window (`EuiQuickWindow`) tells its events with
its root, as the raster window does: focus, being away and `EUI_PLACED` as it moves, resizes, changes screen or state
(Qt tells a state the program set by `windowStateChanged` alone, with no event), its first paint, and closing, which
asks the program (`closingNow`) and then goes through `closed(w)` (`closedNow`): the last window ends the app unless a
tray or `keepRunning` keeps it, any other is let go with its view and surface as the loop comes round. A maximised
Quick window reports the size and place it goes back to, kept as it was last neither maximised nor full screen (read a
turn after it moves or resizes, as a system that maximises may resize before it says so). `EUI_INFO` read of a
window's root names the renderer drawing that window. The globals `view` and `surface` are the first window's
(`surface` is none while no window is open and a tray keeps the app); `view` says the quick renderer draws.
QtWindowsSpec, QtWindowsProcessSpec and QtWindowGeometrySpec run under it in `quickTest` (on its own X display, with
no window manager: a maximise is the window's own state, as Qt keeps it).

**Launches.** `Platform.openWindow`, a plain launch handed to the running app (`Relaunch.NewWindow`), and a launch with
`--new-window` or `--path=` (the desktop file's New Window) open the window in the primary's process, the launch ending
as soon as it has handed itself over; the bus's `Open` and the lock's socket now carry the path. The window is the size
of the window acting, 32 px below and to the right of it, its content made by the launch's `run` with it acting. The
launchers take `setup` (once, before the first window's `run`) beside `run` (each window). `Relaunch.Separate` is the
one way left to a second process: an app that asks for it gets a process of its own beside the primary, with the
primary's hand-over as before (the waiting tray, taking over). It is kept because it is an app's own choice (a second
profile, a sandbox), not how windows open; `Windows.command`, `Windows.start` and the layer's `eui_spawn` are gone.

**Where a window is** (Voidcraft's addition: its restart brings every window back by path, and they came back at the
default size and place). `Window.geometry` (`WindowGeometry`: frame corner and content size in logical pixels, maximised,
the screen by a stable name) is kept by the backends as the window moves, resizes, is maximised or changes screen: on Qt
the layer says `EUI_PLACED` (moved, resized, its state or screen changed) and the program reads `eui_window_frame` (a
maximised window's normal geometry, what it is restored to) and `eui_window_screen` (the screen's name, else its size and
place on the offscreen platform, which names none); on JavaFX the stage's place and maximised and the scene's size,
the screen by its bounds (JavaFX names none). `Windows.session` gives every window's path and geometry;
`Platform.openWindow(path, geometry)` (a default parameter on every backend, so every call stays as it was) opens one
there through `eui_window_restore` (size; place on the named screen, else the primary, clamped to its free area, never
under Wayland, where a client cannot place itself; maximised as it is shown). `--maximized` shows the first window
maximised. QtWindowGeometrySpec (both editions): followed as it moves, resizes, is maximised and restored; two windows,
one maximised, kept and brought back the same (paths and geometry); a window whose screen is gone on the primary, held
on it. QtWindowsProcessSpec and WindowsSpec: `--maximized`. WindowsInOneSpec (JavaFX): followed as the stage moves and
resizes, a session of two brought back the same.

**Closing.** A window's close asks its own leave guards (Stay or Leave in it); closed for good, its `onClose` and
`Platform.onClose` registered in it are told, its manager leaves the frame loop, and its root is taken apart. The last
window closed ends the app, unless it is kept going: a tray icon, or `Windows.keepRunning(true)`. JavaFX now exits
itself (`setImplicitExit(false)` always) as its last window closes, unless the tray keeps it.

**JavaFX.** Each window is a stage, scene and render root of its own (`FxWindow`), and `Host.scene`, `Host.root` and
`Host.path` read the window acting's (a spec's setting them sets the window acting's). The keys and the side buttons are
filtered on each window's scene (`Platform.hearIn`), each filter making its window act first: a filter of an event's
own type runs before one of all input, so the scene's input filter alone came too late for the keys. Its root is drawn at
the app's size per window (`Host.scaleRoot`, a scale each).

**What it costs.** On a platform of one window: `ui` is a call (`Window.current.root`, two reads), `Focus.focused` one
more read; no allocation, no field on a component. On the desktop a timer or a later call asked on the thread that draws
carries its window (a closure each). Memory (Qt, Scala Native, the example's `--demo=windows`, offscreen): one window
90 MB resident and 56 MB its own; four in one process 117 MB and 82 MB, about 9 MB a window, where a process each was
56 MB of its own a window.

**Checked.** QtWindowsSpec (both editions, in process): two windows opened beside the first, each its own window of the
layer's and its own screens (Back, as the keyboard gives it to one, is that one's), focus (Tab, a confined region),
paths (Alt+Left and Alt+Right, `back()`), dialogs, toasts, menus and tips (put up in their own window, Escape closing the
one in front), rest (one away writes nothing to the layer while the other draws) and closing (let go, the other working).
QtWindowsProcessSpec (both editions, the example as a program, no bus): a plain launch and a `--new-window` launch at a
path handed to the running app and ended, every window in the first process; windows closed and the last ending the
process; and `keepRunning` going on with none. WindowsInOneSpec (JavaFX, real key and mouse events on each scene) as
QtWindowsSpec; WindowsSpec (JavaFX, forked JVMs) and qt/check/QtWindowsCheck.scala on a private bus and on the lock: the
tray's New window, a plain launch and `--new-window` opening in the primary's process, closing, keeping going, a
headless primary. Before the change, the example on master opened the second launch and the `--new-window` launch as
processes of their own (three windows, three pids), so each of the process checks' one-process assertions fails there;
the in-process specs need the window model to exist at all.

**Reactions in their window** (0.1.80's follow-up). The windows share the app's values, so a change made in one window
(or on a socket's thread) fired every window's reactions with that window, or none, acting: a screen reading `ui`, its
path or its manager in a reaction read another window's. Voidcraft wrapped its shared values (`WindowedVar`,
`WindowedChannel`) and peeked into reactify's evaluation (`EvaluatingPeek`) to tell a value's window. reactify 4.3.0
has the seam for it, `ReactionContext`: what is current is captured as a reaction is attached (`attach`, `changes`,
`on`, `once`) or a value first worked out (its `Dependent`, made then), and made current again around each run; with none
installed each attach reads one field, and with nothing current it keeps nothing. EveryUI's is `WindowReactions`,
installed by the desktop's launchers (`Window.reactionsInWindows`): the window acting is captured (none before the
first), made the window acting on the drawing thread (as `within`), or on another thread that thread's own (a
thread-local `Window.current` reads first there, so the drawing thread's is never moved from elsewhere); a closed window
is not made to act. Every other platform has one window, always acting, so nothing is installed there and nothing is
made. WindowReactionsSpec (JavaFX) and QtWindowReactionsSpec (both editions): two windows sharing a `Var`, a change in
either running both windows' reactions each in its own, a channel, `changes` and `once` the same, a `Val` worked out
again in its first window, a change on another thread, and with no window acting a plain reaction, allocating no more
than with nothing installed (reactify's AllocationSpec, C1 alone, the same).

## Several windows on an iPad (2027-01-01)

The same model (`everyui.Window`, above) over UIKit's scenes, for an app whose build asks (`AppleApp.windows`).

- **Two that keep the window acting.** On the desktop a backend reads `Window.current` in each call. Here the runtime is
  Swift, and most of its functions are given no node, so it keeps its own (`Panes.acting`) beside the program's: each tells
  the other as it changes (`Window.onActing` and `uiWindowActs` one way, `Panes.act` and the hook of `uiOnWindows` the
  other), before anything is done in it. What UIKit tells is entered with `Pane.within`, or `RtGuardIn` for a view's own
  event, and the program's `Window.within` moves both. A touch, a key or a window made key moves it for good
  (`Panes.front`); a resize, a timer or a page's message only while it is heard.
- **A window's state is one object** (`Pane`, swift/runtime/WindowsRuntime.swift), and what were globals read the one
  acting's (`UI.root`, `UI.safe`, `FieldBox.editingNow`, `WebPage.keyed`): with one window, which is every app that does
  not ask, `Panes.several` is false, and nothing is looked for or told.
- **The manifest is an iPad's alone** (`UIApplicationSceneManifest~ipad`). A scene manifest changes an app's whole
  lifecycle, on an iPhone and an Apple TV as well, and the same Info.plist goes to all three. So both ways in are kept: the
  delegate's one window where there is no manifest, `WindowScene` where there is.
- **The first window is made before its scene**, and the first scene is given it: iOS starts an app in the background for a
  notification with no scene at all, and the program needs a root to start in.
- **Closed and let go of are one.** UIKit disconnects a scene for either and says which only later, if at all, so what is in
  the window is taken apart both times, and a window comes back by its path, kept in the scene's state restoration
  activity. Keeping the content of one let go of would keep the memory it was let go of for.
- **What the app has once but does only in front** (`AppFront`: the times that move on, pictures tried again, the time
  zone) followed the window it began in, and stopped with it. It follows them all now, on the desktop too.

## Windows on the desktop: one process per window (2026-11-29) — *history*, replaced by "Several windows in one runtime"

Voidcraft runs in several browser windows across KDE's workspaces and needs the same of its desktop app. The desktop
takes the web's model rather than inventing one: **each window is a process of its own**, as each of a browser's
windows is a page of its own. `Platform.openWindow(path)`, on the web `window.open` at an in-app path, launches the
app again at that path on the JavaFX desktop and on Qt. Several windows in one process would make every piece of
state that is one per app today (`ui`, the screen manager, `Platform`'s path, focus, the keymap) one per window. A
process per window changes none of it, and an app that works in two browser windows works in two desktop windows as
it is.

- **What the windows share** is what browser windows share: the server, each window's own sockets to it, and the
  settings files. JavaFX's preferences merge a change across processes. The Qt backend's settings file is now changed
  under an `flock` beside it and read again when another window has changed it; before, a process's copy was read once
  and written whole, so two windows would have undone each other's changes.
- **The primary** owns what the app has one of: the tray icon, notifications, and a second launch.
  - On Linux the primary is the holder of `<id>.EveryUI` on the session bus, over the tray's own D-Bus client. The
    launch asks for the name without queueing (`DO_NOT_QUEUE`). If the name is taken and the launch is a plain one,
    it calls `Open` or `Raise` on `/everyui/Windows` and exits. Otherwise it joins the queue, and the bus's
    NameAcquired says when it has taken over.
  - Elsewhere the primary is the holder of an exclusive lock on a file in `$XDG_RUNTIME_DIR/<id>/`, which answers a
    line on a Unix socket beside it. The others wait on the lock in a thread, and the system lets the lock go however
    the holder ends. On JavaFX this is the JDK's `FileChannel.lock` and its Unix domain sockets (on Windows 10 and
    later as well). On Qt it is `flock` and POSIX sockets of its own (qt's `LocalLock`, beside its `DBusSocket`).
  - Election runs before the toolkit starts, so a launch that hands itself over never opens a window. The other
    windows' calls are held until the app's thread is up (`Windows.ready`).
- **The tray in a secondary.** A secondary's `TrayIcon` is real but kept out of the tray (`WaitingTray`): the app sets
  its Vars as ever. When the window takes over, the platform's own (an SNI item, an NSStatusItem, a notification-area
  icon) is made and told the icon as it is then, and the app is kept going with its windows closed. So an app's tray
  code runs unchanged in every window, and the icon moves to the new primary with no code of the app's. Notifications
  from a secondary are dropped: the primary runs the same app against the same server, and showing them in every
  window would show each one N times.
- **A second launch** does what the app chose: open a new window (the default), raise the first, go on as a window of
  its own, or `Independent`, where there is no primary at all. Raising brings forward only a window already shown:
  a tray's primary, its window never shown (`--headless=1`), shows nothing as a launch is handed to it, where it once
  showed its blank window over the screen (`Windows.shown`, each backend's; WindowsSpec and QtWindowsCheck check a
  headless primary raised and asked for a window, its own staying hidden both times).
  A check's run (`--freeze=`, `--screenshot=`, `--walk=`) is always independent, so the build's checks, which launch
  the example side by side on the person's own session bus, never hand themselves to one another. For the same reason
  the example launches every demo but `windows` as `Independent`.
- **Identity.** On Qt `setDesktopFileName(id)` gives Wayland's app_id, and the program's name (argv[0]) and
  application name give X11's WM_CLASS. The application display name is the title, so window titles read as before.
  On JavaFX the id is Glass's application name (its WM_CLASS), set by reflection through `com.sun.glass.ui`, so it
  works only where JavaFX is on the class path.
- **Geometry.** The last window to close keeps its content size and place in the setting `everyui.window`. The next
  launch opens at that size, and at that place if it is the primary. A new window from `openWindow` opens 32 px below
  and to the right of the one that opened it (`--position=`). Under Wayland the compositor places every window, and Qt's
  `move` is ignored there. JavaFX, through XWayland, is placed where asked. KWin puts a new window on the current
  workspace.
- **Memory** per window is a whole app's. With `--demo=windows`, two windows under Xvfb and i3: Qt 117 and 118 MB
  resident, 56 and 57 MB proportional (Qt's libraries are shared between the windows); JavaFX 284 and 228 MB resident,
  227 and 186 MB proportional (a JVM each, the first the primary). It is the price of the web's model, the one a browser
  pays per window process, and a reason to prefer the Qt backend for an app opened in many windows.
- **A window is started apart.** On Qt a window is started through `QProcess::startDetached` with
  `CloseFileDescriptors` (`eui_spawn`, Qt 6.6 and later), and the backend's own sockets and lock files are opened
  close-on-exec. Scala Native's `ProcessBuilder` passes every descriptor on: the first check found a window holding
  the primary's bus connection and its lock, so the primary's end handed nothing over until that window ended too. The
  JDK closes them itself, so JavaFX starts windows with `ProcessBuilder`, a thread waiting on each.

Checked by `WindowsHarness` (desktop's test sources), on the JavaFX desktop by `WindowsSpec` (forked JVMs) and on Qt by
`qt/check/QtWindowsCheck.scala` (the linked binary, offscreen). Both run on a private dbus-daemon with a fake panel
watcher, and then with no bus at all (the lock and the socket). Every process is marked by a `--check=` of the run's
own, which the windows it opens inherit, and every one is found in `/proc` and stopped at the end. The checks:

- the first launch is the primary and registers the tray item;
- New window, chosen in that item's DBusMenu, starts a second process at `/w/<pid>-1` with `--path=` and
  `--new-window`, which is not the primary;
- a second plain launch exits 0 without showing anything, and the primary opens a window for it;
- only the primary registered a tray item;
- killing the primary makes another window the primary, which registers its item and holds the name;
- that window hears the next plain launch and opens a window for it.

Two windows at `/` and `/w/2` under Xvfb and i3, on each backend, read as their own: the primary and the other, each
in its path's colour, and both of WM_CLASS `everyui` (xprop), Qt's and JavaFX's alike.

## Debug logging: one system for perf, memory, threads, events and the network (2026-11-29)

Voidcraft asked for opt-in debug logging of performance and memory on every backend, off and free by default, turned
on by the environment, a launch argument, the web's URL or storage, or at runtime, and forwarded by the app. It is
`everyui.debug.Debug` in the shared layer, built on what was there rather than beside it:

- **The idle audit became its `idle` categories.** Qt's and Android's `IdleAudit` (`--idleAudit=1`, commit 605def98)
  are now each backend's `DebugProbe`: what only the platform can say (the stack, the heap and its collections, the
  threads from /proc, the loop's own count: Qt's `eui_audit`, Android's main-looper messages, how many nodes have
  handlers). Every backend has one (desktop, web, Android, Qt, Roku, tvOS), so the shared layer asks the same of each;
  the Roku's and the Apple TV's say what they cannot. `--idleAudit=1` and `EVERYUI_IDLE_AUDIT=1` still work, as
  `idle` (events, memory, threads, summary), under `[debug …]` rather than `[idle]`.
- **What the shared layer knows, it says itself.** The frames from the screen manager's loop (as `FrameLog` and `Perf`
  have them), what asked for each from `Frames`' watcher (the hook the idle audit used) and from the containers whose
  children change, the layout passes and containers placed (where `PerfCounters` counts), the words fitted and sizes
  read; the components from `Component.live`'s count, `countKinds` and the undisposed check (`warnUndisposed`'s, which
  memory turns on for itself), the pictures from `ImageBudget`; the motions by walking `ui` for those with a motion and
  looking at each one's boxes up to the window, so a motion scrolled out of view is said on every platform, the
  JavaFX desktop's too, which pauses one only when it is hidden or out of its scene.
- **The network module meets it in the log's model.** The network module compiles without the UI layer (a server's
  build of it), so `Network.http` and `Network.webSocket` tell `everyui.log.NetworkTrace` (in `shared/…/log/model`,
  which both compile), and `Debug` listens there; a socket is watched by a `SocketTrace` made only while it is on.
- **One line shape.** `DebugLine(category, reason, owner, fields, at)`, logged as `[debug <category>] <reason> |
  <owner> | k=v …` and fired on `Debug.lines` on the drawing thread (posted there from a network thread). The owner
  is `Debug.owner(c)`: the showing screen's class, then each component by its class with its label or its place.

**Off costs nothing.** Every hook tests a field (`Debug.perf`, `Debug.events`, …, `NetworkTrace.on`) before anything
else; no listener is attached and no timer runs until a category is on, and `Frames.watched` is false again once perf
and events are off. `DebugSpec` measures it on the desktop: the hooks as EveryUI calls them, 200,000 times each, 0
bytes allocated; 200 changes and posts allocate 22,400 bytes off, 1,180,984 with events on (a stack read for each post),
and 22,400 off again. `memory/memoryCheck`'s budgets are as they were.

**What it found at once.** The example app's first screen (AnimationExample) runs its frames for as long as it shows,
its AnimateIn tasks setting positions every frame (`causes=wake from …DerivedPosition.set … AnimateIn.act` on every
backend), and the web example's the same; the JavaFX desktop has 32 `llvmpipe` threads under Xvfb (the software GL's),
and Qt eight `Thread (pooled)`; Android's emulator (software GL) drew most frames past 50 ms.

**A Roku emitter gap, since closed.** Two methods of one name (`enable(categories: DebugCategory*)` and
`enable(spec: String)`) called the varargs one for a String on a Roku, and the String reached `_distinct` as the list
(brs-engine's micro debugger found it), so the String one was named `enableNamed`. The object model named a vtable slot
by a method's name and arity alone, so two overloads of one arity shared a slot, the second's implementation in it, and
every call of either ran that one (the Swift emitter, derived from the Roku's, the same); a slot is now told apart by
its parameters' types as an object's functions already were (`area__1_Int`, `area__1_String`, `tag__1_Seq`), where
another overload has its arity (OverloadSpec). `Debug.enable(spec: String)` is back beside `enableNamed`, and the
launch calls it.

## Component behaviour is a seam plus defaults (2026-11-30)

The principle, as Matt set it when Voidcraft asked for a quote's copy button "like we do for snippets": a component does
not grow a switch and a special case per behaviour an app asks for. It has a seam, an ordered list of providers an
app can read, extend, reorder and cut. EveryUI's own behaviour is the first providers on it, built through the same
seam an app uses, so the defaults prove the seam. The chrome (where the buttons sit, when they show, how big they are
for a finger, how the keys reach them, what they say when done) belongs to the seam, alike for every provider, so an
app's action looks and behaves as EveryUI's own do.

Markdown's block actions are the first: `MarkdownView.blockActions` (every view) and `view.blockActions` (one), each a
list of `MarkdownBlock => List[BlockAction]`. The code block's Copy, which had been a button built into
`CodeBlockView`, is now `BlockAction.copyCode` on the seam, its look and placement unchanged. A quote's Copy quote is
`BlockAction.copyQuote`. An app's "Run" on a code block or "Copy as CSV" on a table is one more provider. Nothing is
kept for a block no provider gives an action, so a plain message pays nothing for the seam.

Focus travel and a screen's Back are seams too (Phase 2, 0.1.80): where an arrow leaving a container goes is its
`focusTravel`, a Policy whose default (`FocusTravel.stated`) reads what the container stated, asked as the arrow comes
so an exit can follow what shows; and the screen manager's Back is the showing screen's `screen.back` command, asked
last of all (after a dialog's Back and `Focus.onBack`), so a screen unbinds or replaces it, rather than a hook on the
window. A kind's keys on an instance are made lazily, the first time a key asks, so a kind given keys costs nothing
until one comes.

## Seams: the kernel, `everyui.seam` (2026-11-30)

Matt asked why small app requests kept needing EveryUI changes. The audit (2026-11-30) found EveryUI's base layer built
as seams plus defaults (VirtualList's row factory and `emptyView`, VirtualTable's cell per column, `tipView`,
`Toast.presenter`, `Link.handle`, `Keymap`, the focus hand-offs) and the rich components on top of it not: each drew a
fixed record, so every new look became a field on the data and a branch in the drawing, and every rule (when a row is
lit) lived in several kinds at once. The principle now: **a component's behaviour is a seam plus defaults.** EveryUI
ships its own behaviour as the default value of a seam; the app changes the value, never EveryUI's code. Markdown's
block actions, above, are the first seam built so and the model for `Actions`: `BlockAction`'s fields are `Action`'s, and
its providers become `ActionProvider`s (`copy.code`, `copy.quote`) when the chat and Markdown work moves onto the kernel.

`everyui.seam` holds the kernel, built from plain classes, `Var`s, `Channel`s and functions, so the Roku and Swift
emitters take it with no lowering of their own (`demo=seam` exercises every type, strict on both, and passes in
brs-engine). Seven kinds, used the same way everywhere:

| Seam | Type | Use it for |
|---|---|---|
| **Token** | `Token[T]` on `Theme` (`shape`, `density`, `typeScale`, `elevation`, `focusLook`, `lighting`, `monoFamily`) and `Icons` (roles: `close`, `copy`, `more`, …) | one design value every kind reads, so one change restyles them all. Each starts at today's look: a role left None (`Shape.card`, `FocusLook.ring`) is drawn as EveryUI draws it now, and a scale of 1 changes nothing. |
| **Policy** | `Policy[T]`: a `Var` following its default until set, again after `reset` | a behaviour, timing, size or rule. The app-wide value is `X.defaults.y` (or a Token), the instance member `y`. **Presenter** (`Presenter[R, A]`) is its function-valued form, EveryUI's own way until the app gives one; **Registry** (`Registry[V]`) its keyed form, entries by a key the content names, each registration undone by the function it returns. |
| **Part** | `Part[C]`: `render`, `decorate(id)`, `derive(owner)` | what is drawn for one part (a bubble, a cell, a row, a tab). The context `C` carries the item, so a look reads the app's data from it and needs no new field. Replace the drawing, or decorate EveryUI's. |
| **Slot / Stack** | `Slot[C]` (a Policy of `C => Option[Component]`); `Stack[C]` of `StackItem`s | one place for the app's content (`emptyView`, `lead`, `trailing`), or an ordered set of places that is also the focus order (what is over and under a bubble). EveryUI's own content is items too. |
| **Actions** | `Action`, `ActionProvider[C]`, `Actions[C]` | what can be done to a part: an ordered list of providers, EveryUI's among them, each added before another, removed by id. `Action.toMenuItem` is the drawn form; `Actions.menu` rules one provider's from the next. |
| **Keys** | `KeyCommand[C]`, `Keys[C]` (`rebind`, `unbind`, `reset`, `derive`), `Component.keysFor`, `Keymap.layer` | a kind's keys as commands, app-wide on the companion, rebound or unbound per instance. A key goes to the layers (`Keymap.layer`: a dialog's, a picker's), the screen's keymap, the global one, then the focused component's keys, what it keeps itself, and the keys of what it is in, nearest first; a command whose `run` gives None passes the key on. `Chord("Onward")`/`"Backward"` mirror right to left. |
| **Signal** | `Signal[E]`: a Channel with `emit(e)(own)` and a lazily made `intercept` | the component says what happened; `Handled.Yes` from the app's intercept stops EveryUI's own handling. |

**Nothing set costs nothing.** An instance's Policy, Part, Stack or Actions is owned by its component (`own`), so it
stops following the app's once the component is disposed (SeamSpec counts the reactions left). Asked with nothing
set, every seam allocates nothing (SeamCostSpec: 200,000 asks of each, 0 bytes); a Signal makes its intercept only
when the app asks for it; `memory/memoryCheck` holds every case to its budget.

**The proof: lighting.** The rule for when a row is lit lived separately in ListRow (through VirtualList), TableRow,
RichRow, FilterPicker, MenuRow, the calendar's days and years, TabItem and DataTable's ring, and five rulings in two
months each landed in several of them. It is now one value, `Lighting(cursor: (focused, keyed) => Boolean, hover)`, the
Token `Theme.lighting` (`Lighting.keys`, today's rule, by default; `Lighting.focus` lights wherever the focus is), and a
`lighting` Policy on VirtualList, FilterPicker, Menu (a submenu follows its parent's), Calendar, TabBar and DataTable
that their rows read. Every existing spec of those kinds passes unchanged; `LightingSpec` does the requests app-side:
the cursor lit after a click on a menu, a table, a picker and a tab strip, hover off, one menu alone.

**Phase 1, lighting, focus look, presentation and hand-offs.** The lighting reaches the controls: a Button, a Select,
a TimeWheel, a SectionCard's header and rows, a StackedPane's header and a table's headings (by its list's), each
through `Lighting.litOn(c)`, which with EveryUI's own rule asks only `focusShown`, so a control never focused never
makes its `focused`. Every built-in focus drawing (about 45 kinds) reads `Theme.focusLook` through
`FocusLook.ringOf`/`widthOf`/`fillOf`/`groundOf`, each given what the kind drew before, so the default is the old
drawing exactly; the ring kinds take the ring and the fill under it, the cursor kinds (rows, cells, tabs, a menu's
entries) the fill only, and a kind whose focus was only a strong fill (a filled button, Send, a chosen choice) draws
the look's ring only where the look gives a ring colour. `Focus.ring` (the platform's ring round an app's own
component) takes the colour, the width and the offset (`setFocusRing(hex, radius, width, offset)`, a negative value
the platform's own; the desktop and Android draw no offset), and `Focus.decorate(c, on, own, ground)` draws the look on
an app's component on every platform, a television's too: NaboTV's Tile and TheStreams' six rings become a value and a
call (`FocusLookSpec`). The first arrow in a menu or a picker a click put up is one Policy, `FirstArrow` (`Lights`, a
menu's; `MovesOn`, a picker's), on `Menu.defaults`/`FilterPicker.defaults` and each instance; MenuRow keeps the arrow
only where its menu's says `Lights`, which replaces the bare `Focus.revealing` rule. How an overlay goes up is one
function-valued Policy, `presentation: OverlayAsk => OverlayForm` (`Drop`, `Sheet`, `Centred`, `Full`), on Menu,
FilterPicker, DateField, TimeField, Select and DialogPanel, with one sheet (`OverlaySheet`: the menu's grip, drag and
dimmed screen, lifted out; a menu keeps the grip inside its top, anything else on a strip of its own colour over it).
The defaults are today's ways, the finger read as the overlay is made (5f2df3f9). A Select's `inPlace` default keeps
its stepping (and the web's own list); any other answer puts its choices up as a menu. Hand-offs: a container's
`focusSuccessor` (`FocusSuccessor.nearest`, `first`, or the app's function, asked by `Focus.successor` at each
container on the way out), a panel's `returnFocus` (asked by `Modal` as it closes) and `Focus.settled` (a Signal,
told a turn after the focus comes to rest, only where something listens); a container's own are made the first time
one is asked for (`HandOffs`), so a container never given one holds a null.
**The second conversion: every kind's keys.** About thirty-five components matched keys by hand (`keepsKey` and
`key.down` stating each key twice, private `action(e)` matchers, `CalendarKeys`, `ComposerKeys`, a list's one shared
`var keys` that Voidcraft had to re-implement a list's arrows through to change two of them, a picker's option chords
pushed onto `Keymap.global` while it was up). Each kind's keys are now `KeyCommand`s in a `Keys` on its companion,
which each instance follows (`derive`), with ids the app rebinds, unbinds or adds beside by: `list.down`,
`list.extendDown`, `tree.expand`, `table.edit`, `picker.down`, `menu.open`, `tabs.first`, `calendar.nextMonth`,
`wheel.up`, `composer.send`, `queue.remove`, `rich.bold`, `chart.choose`, `zoom.in`, `graph.activate`, `log.copy`,
`split.on`, `pane.toggle`, `scroll.down`. The rules that were pure objects (`CalendarKeys`, `ComposerKeys`) are the
commands' bodies, each command doing what its default chord does, so a command rebound to J does what Down did. A kind
built on another goes over it (a tree's keys over a list's, a graph's over a canvas's), so `tree.keys` holds both and
an app rebinding `list.down` rebinds it in trees too. A row (a tab, a menu entry, a day, a chip in the queue) reads its
container's keys, which alone are derived. Where the matcher held a key whatever modifiers came with it, the command
binds the modifiers it meant (Shift, the primary modifier) and leaves the rest to the platform. The order a key is asked
in is the kernel's: the top dialog's keymap (`Modal.keymap(panel)`, a `Keymap.layer` that Modal keeps to the dialog on
top; the picker's option chords are its keymap's), the screen's, the global one, the focused component's keys, what it
keeps, what is typed, then the keys of what it is in, a screen's (`UIScreen.keys`) last, which replaces the global
`Focus.onBack`/`onKey` hooks NaboTV guarded with "is this the screen showing". `Keymap.listed` lists the focused
chain's keys after the app's shortcuts. In a window of its own, a dialog's keymap is a layer of that window's (`ModalStack`), and
the desktop's history chords (`History.keys`, Alt+Left and Alt+Right) give way to the focused chain's keys as to an app's
keymap, so a table's Alt+Left narrows its column. `Chord("Onward")` and `"Backward"` replace eight hand-made mirrors; a
command's `when` says where it applies at all (the "+"'s Down only off a remote); `Key` names Home, End, Delete and the
function keys; `Focus.onKeyEvent` and `onBackEvent` hear the whole press. Kept as shortcuts onto the seam: a list's and
a canvas's `keys = f` (the "legacy" command, seeing every press first; a list's `keys(e)` is what its commands do, so a
function may hand on to what was there), `keepsEvent` (a component keeps what its keys take), `Focus.onKey`/`onBack`.
Left as they were: typed keys (a list's and a menu's letters, a time wheel's digits) and the focus layer's own travel
(`exitFocus`, `focusAction`); a scroll's keys are heard, not kept, as before (an arrow scrolls it and moves on).
`KeysSpec` holds each kind's default, rebind, unbind and the dispatch order; `KeysReplaySpec` does the apps' requests
app-side: Voidcraft's mail list (j and k beside arrows that skip a header and a footer, Gmail's letters), its file
tree's Delete, its `keepsKey` cards, NaboTV's Back and Play as a screen's keys, and its carousel.

**Chat and Markdown on the kernel (Phase 1).** The area with the most requests (Voidcraft's, October to November) now
draws and offers through seams, each request it had made replayed app-side. A transcript's message, tool call and turn
header are `Part[MessageCtx]`s (`Transcript.parts`), the context carrying the entry, so a look reads the app's data
from it; the rail and the highlights, once fields a drawing learned to read, are EveryUI's own decorators ("rail",
"highlights") an app takes away or replaces, for every transcript or (a derived Part's decorator of an id its parent has now taking that one's place) for one. What is over a bubble's words and under the bubble are `Stack`s
(`MessageView.over`, `under`: "direction"; "attention", "replies", "reactions", "meta", "actions"), whose order is the
forward arrow's, so Voidcraft's actions under a waiting message (drawn before as an entry of its own, placed by copying
the transcript's metrics) are a place of the app's. A bubble's fill and edge are one Policy (`bubbleTone`), where
attention and direction each took a release; the buttons beside a message are `Actions` with Copy as "copy"; and how
long an entry's component lives is a Policy (`entryLifecycle`: `evictable`, `version`), which takes away Voidcraft's
fresh ids to force a card made again and its holder keeping typed words from eviction. The composer's row of chips is
a Stack (`extraChips` its "app"), its "+" menu, paused line and queued messages' actions are `Actions` (the four old
action types, `MessageAction`, `QueueAction`, `QueuedAction` and `ComposerItem`, kept as converters onto `Action`),
a queued message is drawn by a Part, and the app's own messages (`held`, `HeldDraft`) share the queue, never sent by
the composer, with Edit and Remove the app's and waiting on its answer: Voidcraft's own queue strip, drawn "in the look
of" EveryUI's, is no longer needed. Markdown's block actions are `Markdown.blockActions` ("copy.code", "copy.quote"),
`MarkdownView.blockActions` its older form as functions; a fence of the app's language is registered, with what it
is as plain text (`Markdown.blocks`, `FenceBlocks`), as are languages' colourings (`Highlight.languages`, "diff" and
"ansi" EveryUI's own); code is set in `Theme.monoFamily`. Every default reproduces what was drawn before, each
existing spec unchanged; `ChatSeamSpec`, `TranscriptLifecycleSpec`, `ComposerSeamSpec` and `MarkdownSeamSpec` replay
the requests app-side, and `demo=seam` probes them on the Roku and in Swift.

**The tokens swept in.** The literal corners, paddings, gaps, row heights, type sizes, shadows, mono family, glyphs
and out-of-use opacities of every built-in kind (98 radii, about 590 sizes, the shadows of raised parts) now read the
tokens: `Theme.shape().corner(Theme.shape().<role>, today's)`, `Theme.density().of(px)`,
`Theme.typeScale().size(role, points)`, `Theme.elevation().of(shadow)`, `Theme.monoFamily()`, `Theme.dim`,
`Icons.<role>()`, and `Theme.bubbleOpacity`/`Theme.codeOpacity` for the chat's see-through surfaces. Each token's
default returns the literal exactly, so the screenshots of the desktop, the web and Qt's smoke walk are pixel for
pixel what they were (the only differences, a spinner's phase or a video's first frame, differ between two runs of the
same build too). A component reads the tokens as it is made, never inside a binding, so no instance subscribes to them:
an app sets them as it starts. Kinds with many sizes read them through a look of their own (`X.defaults.look`, a
Policy following the tokens), read once by the instance and handed to its rows, so a row costs one field at most.
Companion constants (`SectionCard.pad`) stay as EveryUI's own values. `NaboTokensSpec` does NaboTV's corners and
television type app-side, the reason it kept about 1,000 lines of copied kit, and all three of its looks at once (the
focus look in depth is `FocusLookSpec`'s); `TokenCostSpec` holds every token, look and `Button.defaults.style`, asked
with nothing set, to no allocation.

**Phase 2, looks and presentation.** What Phase 1 left of the focus look and the overlays, each with a request-replay
spec and nothing allocated while unset (`LookCostSpec`):

- **Glow and grow** (`FocusLook.glow`, `grow`). NaboTV drew its one focus look by hand in `Tile` (121 tiles, 15 kinds
  on it): the navy behind, a cyan ring over what the tile holds, a cyan glow about it, and an avatar grown under the
  focus. The glow is a `Shadow` every kind that rings its focus casts while its ring shows (over its own shadow, which
  comes back at rest), and `Focus.decorate` gives an app's component the rest: `over` rings it on a layer of its own
  over what it holds (kept its last child, the pointer going through it; a ring on its edge lies under a poster that
  fills it), `rings = false` the fill alone (a menu's row), `glows = false` the ring without the light (a portrait),
  `grow` (else the look's) the scale under the focus, never on a Roku, which resamples what it drew. Glow and grow add
  to what a part draws, so they are read as it is made (`FocusLook.glowing`), and a kind made while the look has none
  binds nothing for them. `TileReplaySpec` is NaboTV's Tile through the look.
- **A drop's anchor** (`open(anchor = …)`, `OverlayDrop`). A picker and a dialog had nothing to drop from, so their
  presentation's `Drop` went up `Centred`. Opened with an anchor (the button that opened them), a `Drop` goes under it
  as a menu does (at its start, over it where below has no room, 8 from the screen's sides; a dialog over an undimmed
  screen), and the presentation is told whether it fits there (`OverlayAsk.fits`). Without one, and at EveryUI's own
  presentation, nothing changes. `DropAnchorSpec`.
- **A web select re-presented** (`Select.presentation` on the web). The page's own `<select>` keeps its list to the
  browser, which no presentation reaches, so a web select stepped through the page's list whatever the app said. Given
  a presentation of the app's, a web select now puts the page's select by and draws the chosen option's words itself,
  in its font and colour, its choices going up as an EveryUI menu in that form as they do on every other platform;
  back at `Select.inPlace` the page's select returns (its keyboard, its list, its accessibility), and the focus with
  it. The words are made the first time a select is listed so; the web's select listens to its presentation (one
  reaction each, the web's alone). `demo=seam` probes it in a browser and on every emitter.
- **One sheet width** (`OverlaySheet.widest`, the same `Var` as `Menu.sheetWidest`). A menu up as a sheet is as wide as
  the screen up to it; a picker or a dialog made one kept its own width (a picker 640 or less, a dialog 480), so an
  app's sheets lined up only where it copied the menu's. Each is as wide as a menu's sheet now, set once for all
  three (a picker's parts widened with it, a dialog's width a `Var` its sheet sets). `SheetWidthSpec`.
- **The sweep over what landed after Phase 1D's.** Every literal size added since the sweep began (multi-window, Qt
  Quick, the keys' and the chat's seams outside chat and Markdown, the closable tab's target, this phase's own) was
  read again. One reads the tokens now: a closable tab's close plate (`TabBarLook.closePlate`), which stayed 20 px and
  was centred in the raw 44 px bar (`TabBar.height`) while its tab followed the density, so it sat high in a taller
  tab and its target missed the glyph. The rest are the literals 1D left on purpose: screen-edge clamps (a menu's, a
  drop's and a picker's 8 and 16, a dialog's 220 of room), default sizes (a window's 1920 by 1080 before it is
  told its own), gesture thresholds (a sheet's or a toast's drag, a tab's 24 and 44 targets), hairlines and thin
  bars (a list's 6 px thumb, a grip's 4 px bar) and data (zoom factors, key steps). Qt Quick's chrome is the
  platform's own, drawn in C++, as a browser's scroll bars are. `SweepPhase2Spec`.
- **The last focus cues** (`FocusLook.ink`). What Phase 1 left in the accent follows the look: a text scroll's rail and
  a split's rule are drawn in the ring's colour and width while their focus is shown (the rule in the accent under a
  resting or dragging pointer, as before), a slider's halo in the fill (`groundOf`, so `fills = false` keeps its own),
  and the glyphs and words a kind lights apart for the focus (an icon button's glyph, a tab's words and its close and
  add glyphs, a segment chip's words, a rich row's action, Send's arrow, Jump to latest's, a queued message's
  buttons, a table's tools) in the look's `ink`, so they read on its fill. None draws each as before. `FocusCuesSpec`
  does them in NaboTV's look.
- **A menu's lit rows' corner** (`Shape.menuRow`). A menu's corner was a role (`menu`), its rows' a corner of no role
  following the words' size (`points * 0.35`), so NaboTV's menus, its rows lit as its tiles are at 10 px inside a 10 px
  menu, kept their own kit. The rows' corner is a role now, read by `MenuLook.rowCorner` and a completion list's rows;
  None is today's. `MenuRowCornerSpec`.
- **The ring set off** (`FocusLook.ringOffset`). It reached only the platform's ring round an app's component (a
  browser's outline, Qt's ring its parent draws); EveryUI's kinds ring their own edge, a border drawn inside the box, which
  no offset can move out. Where the look sets one, every kind that rings its focus, a table's cell ring and what
  `Focus.decorate` rings draw it as a ring of their own outside the part instead (`FocusLook.ringOutside`: a container
  `offset + width` out on every side, its corner the part's grown with it, the pointer going through it), the part's
  edge left at rest. A part's own clip would cut it, so the part lets what it holds hang out of it (`clipsToBox`
  Some(false)); one that lays out what it holds or clips by asking keeps the ring on its edge. Read as the kind is
  made, so nothing is made or bound without it, and a kind keeps no field for it: its edge asks `FocusLook.onEdge`,
  which looks for its `OutsideRing` only where the look sets an offset. `RingOffsetSpec`: a button, a switch, a select and a decorated card
  ringed 2 px out.

### For every future request

Ask in order, and stop at the first yes:

1. **Can the app already do it?** Point it at the seam or the component, and change nothing.
2. **Is it wrong on some platform, or against a ruling or the docs?** A core bug: fix it with a spec on every backend.
3. **Does it need the platform to do something EveryUI cannot reach?** A platform capability: one cross-platform API,
   with a Presenter where apps may want to replace how it is shown.
4. **Is it a new structure no composition of existing parts makes?** Core structure: build it with its own seams from
   its first commit.
5. **Otherwise it is a customisation.** Never add a field or flag for one app. Pick the seam: a look is a Part (a Token
   where every kind should change); a button or menu entry is Actions; the app's content in a place is a Slot or Stack;
   a key is Keys; a rule, size or timing is a Policy; "tell me, or let me handle it" is a Signal; keyed by content is a
   Registry. Where the component lacks the seam, add it with today's behaviour as its default and the request as the
   app's own code, in a request-replay spec. What is good for everyone ships as a new default on the same seam; a
   ruling that changes a default changes the value in `X.defaults` or the Token, never several components.

Red flags in a change: a field on an item record that only drawing reads; a `case` or `if` naming one app's need; a
literal size, colour or key in component code; the same rule edited in more than one component; a `val` that reads
like a default.

The build side follows the same order. A web app as a share target is a platform capability (step 3): one API,
`everyui.share.ShareTarget.received`, on every platform, written into the manifest by `WebAppManifest.shareTarget` and
its POST taken by the service worker. The rest of what a manifest can say is a customisation (step 5) with a seam of its
own: `extra` adds members EveryUI does not write and `overrides` replaces ones it does, as fabric JSON, each failing the
build where it says the other's job, so the next manifest member an app wants is app code, and one EveryUI comes to
type later is never written twice.

## Out of sight: activity and rest (2026-11-30)

Matt, through Voidcraft: "inactive tabs should have a different state and not be changing visually until focus is
given back to them". Voidcraft's Clients panel, open in a tab behind another, built its blocks again every 3 s, about
360 taken apart in ten minutes, each build measured, laid out and handed to the platform for nothing anyone saw. Two
parts: a state the app can follow, and what EveryUI itself does for what is out of sight.

**The state, `Component.isActive: Val[Boolean]`.** True only while it is on the screen: in a window (`windowRoot` up
its chain), neither it nor anything it is in hidden (`visible`) or kept out of sight (`Activity.hide`), and the window
not away. Named `isActive` rather than `active`, which ListRow (its cursor), Calendar (the date under the cursor) and
DataTable already have, public on the first two: taking the name would have broken them and any app's row. Lazy, as
motion is (`motionBelow`): the first read makes its Var and marks it and each container it is in (`activeBelow`), and a
change that may move it (`visible` written, a child put in or taken out, a subtree hidden or shown, a window root made)
walks only what is marked, top down, and tells each changed value once the walk is done; marks of what follows nothing
any more are let go. A component nobody asks about costs a test of a flag in those places. `whileActive(start)` and
`activeEvery(seconds)(f)` are built on it; `activeEvery` keeps no timer while inactive (a stale one finds its session
ended and does nothing), and runs one overdue at once as it is active again.

**The drivers.** `Activity.hide(c, cause, on)`, each cause a flag on the component's `Resting` (made only while
something hides it): `Tab` (TabGroup: every content made but the one in front, and that one too while the group is out
of sight; a content taken to another group is woken, and the other group decides), `Hidden` (a component hidden while
it takes no room: `visible` off with `collapses` on, from the two properties' own setters, so a closed SectionCard's row
holders rest with nothing of SectionCard's own; StackedPane says it for its body, which is 0 tall rather than
collapsing), `Screen` (UIScreen: the containers it takes out of the host as it activates, woken first thing as it
activates again, before `LayoutPass.settle`), `Window` (`ui` on `Platform.onAway`/`onResume`, which every backend
already says through `Presence`). There are no Pages, carousels or drawers in EveryUI's own kinds; an app's own
switcher calls `Activity.hide` for what it keeps aside. `visible` off alone (keeping its room) makes a component
inactive but does not rest it: a hidden component keeps its place and its size, so its words changing while hidden
still move what is beside it, and deferring them would have moved the shown layout.

**Rest, done above the backends.** Each component points at the nearest rest at or above it whose subtree waits
(`restsUnder`, set by a walk as a subtree goes to rest and as children join a container: `Activity.joined`, a test of
two nulls where nothing rests). Three points of the shared layer look at it, so every backend (the web, JavaFX,
Android, Qt on both editions, the Roku and tvOS through the emitters) gets it with nothing of its own:

- `Prop.written`: a property of a component at rest keeps its value, writes nothing out and wakes no frame; it is put
  once on its rest's list (`owed`), however often it is written after. `visible` never waits (it is what wakes a
  `Hidden` rest), nor do the players' and WebView's properties (`writesWhileResting`: their writes are commands; a
  video told to pause as the window goes away must pause). Each Prop learns its component in `Component.own`.
- `LayoutPass.ask`: a container at rest is put on the list instead of laid out.
- `MeasuredFeature.refresh`, and a container's children changing (`ContainerFeature.change`): no read, the container
  noted to measure its children and be laid out as it wakes (`regrown`), and no frame woken.

Waking walks the subtree back to what is above it, then, in one `LayoutPass.batch`, writes each owed property with its
latest value (`setter(get)` and its callbacks), reads each owed size and each noted container's children
(`measureUnder`), and lays out each noted container: one pass, before the platform draws (the drivers wake before they
put the subtree back: TabGroup before the body's children change, UIScreen before its settle, `ui` in the resume
callback), so nothing stale is ever drawn. Rests nest (a tab in a tab, everything under a window away): each piece
owed is moved to whatever rest still holds its component (`place`), and written out where none does. A list built
behind with `replaceMaking` takes its old rows apart while they are owed: past 64 pieces, and twice what was left, those
of components taken apart are swept, so a rest holds no row it was told of once the row is gone.

`Activity.catchUp(c)` brings a subtree at rest up to date without waking it (writes, reads now rather than with the
web's batch, layouts), for a size or a node something needs; a size read of something at rest otherwise is the one it
had as it went to rest. The seams: `Activity.defaults.rests: Policy[Rests]` (one flag per cause, all on; a change
applies to what is hidden already) and `Activity.changes: Signal[RestChange]` (each subtree going to rest and waking;
`Handled.Yes` from the intercept as one goes to rest keeps it up to date, though not active).

**Debug.** `--debug=events` says `rest` and `woke` (the writes, reads and layouts asked while at rest, and the pieces
caught up) as they happen, and in each report every subtree at rest with what came in its window (`at rest`, the
busiest twenty, and `resting` in all), so work for a hidden tab shows as a steady `deferred`.

**Checked.** ActivitySpec (desktop): `isActive` for the window, a hidden container, the window away, a tab, a folded
pane and a closed card's row; fifty writes of a tab behind lay out, read and wake nothing and leave the node's words as
they were, then in front the words are the last, the column laid out once and the width that of the same words
measured fresh; a list built twenty times behind is laid out once in front, its rows in order; `catchUp`; the
intercept and the Policy keeping a tab live; `activeEvery` and `whileActive` stopping behind, behind the window away,
and running an overdue poll at once; the debug lines' counts (20 writes, 2 owed, then `woke` with 2 writes); a write
allocating what a Prop of nothing does (40 bytes, the reactify Var's own), awake or at rest. ScreenRestSpec: a screen
left and kept rests, and shows what it was told as Back brings it. BackgroundPanelSpec replays Voidcraft's panel: with
`activeEvery`, sixty periods behind build nothing and leave `Component.liveNow` where it was, and it builds at once in
front; with its own timer, twenty builds behind are never measured or placed, and in front it shows the last build
laid out once. QtActivitySpec (both editions): a tab behind, and everything while the window is away, makes no call
of the layer (`eui_calls`) for sixty writes, and shows the last of them in front.

**What it costs.** Measured A/B against cf229caf in one sitting (memory/memoryCheck), about 1 % of the web's JS heap
per case: a TextView 3,727 to 3,771 bytes, a Button 13,089 to 13,180, a Container 3,396 to 3,438, a DataTable of 100 rows
1,002,266 to 1,012,898. It is a reference on each Prop (its component; its two flags, being pulled back in and owed,
folded into one Int where it had a Boolean), four fields on Component (`isActive`'s Var made on first ask, a mark,
what hides it, what it rests under) and one on MeasuredFeature; a Container's owed layout reuses the layout pass's own
flag and its changed children are kept on the rest's list. The first cut, with a lazy `isActive` and two flags on each
Container and Prop, cost 1.5 % and took a Button over its budget. A write allocates what a Prop of nothing does.

## A kept workspace switch on the web (2026-12-02)

Voidcraft, for 0.1.80 (everyui-web-switch-layout-cost.md): on a copy of production's largest account, switching
between workspaces shown before (tab groups set aside and put back whole, conversations kept, no server wait) was one
main-thread task of 140 to 460 ms, about 30 of it the app's: words cut to fit after the batch's writes, 432 reads after a
write a switch (`readsAfterAWrite`, led by `text`), `VirtualList` placing its rows through reactive steps, 700 to 1,600
style writes to elements with no box, and `WebHover` hit-testing the page every frame while the pointer rested. The
target was under about 50 ms.

**A list kept out of sight places nothing.** A list out of the page asked the rows beyond its view for after the next
frame (`makeAhead`), and the lay that came for them, waiting for the end of the turn, lost that it was for them: it made
none, asked again, and every kept conversation set aside placed its rows every frame for as long as it was aside (most
of the main thread's time in the replay below). The deferred lay now carries what it was for (`ahead`). A list at rest
(`Activity`: a tab behind, a view set aside) owes its place and makes it once as it wakes (`Container.woke`, which
`Activity` calls where it laid a container out); a list hidden, itself or by what it is in, is placed as it shows
(`isActive`, made only for a list once hidden); in a `LayoutPass.batch` it is placed once as the batch closes
(`LayoutPass.whenClosed`), with everything the batch changed, not at each step of it (its items, then its width, then
what it shows), and what reads its rows in the batch (`rowAt`, `rows`, `redecorate`) has them placed first. A row put
away rests (`Activity.hide(row, Hidden)`) until it is placed again, so what it is handed meanwhile (no item) is written
once, as it shows, with its next item's values.

**Words cut by the page.** Where the platform cuts a line at a limit with an ellipsis itself and wraps words there
(`Platform.cutsAtLimit`: the web, `text-overflow` and `max-width`), a `TextView` held to `maxWidth` with no lines, no
box of its own and an end cut is written whole and held to the limit, and nothing is measured (`cutByPlatform`):
measuring it, just after writing it, made the browser lay the page out for each row handed an item. Whether a line is
cut (`elided`, which a row's tip reads) is the canvas guess at its width (`textWidthGuess`); where there is none, and on
every other platform, the words are measured and cut as before (`measureCut`), as are a start or middle cut, `maxLines`
and words kept to their box. The web's `setTextLimit` writes nothing where the limit is as it was.

**Nothing written that cannot show.** On the web a node hidden itself (`setVisible(false)`, not one laid out to be
measured) keeps what changes nothing of its size, its place, colours, opacity and corners, and writes it once as it
shows; what decides its size is written at once, so a hidden component still measures as it is and keeps its room (the
rule above: what is hidden but takes its room is not put to rest).

**The pointer looks only where something under it changed.** `WebHover.changed` is told what changed, and looks once the
frame is drawn (a timeout from the frame's callback), when the page is laid out already: where something changed holds
what the pointer was over, or its box now holds the pointer (read then, which lays nothing out), or more than 64 things
changed, it hit-tests; else nothing. An agent's progress moving every frame away from a resting pointer made the page
hit-test, and lay itself out first, every frame.

**Checked.** webcheck's SwitchCheck (`switchPage/switchCheck`, in the landing tier for shared/ and web/) replays a large
kept switch on webcheck/switch-page's `SwitchScreen` (58 conversations with tips over four workspaces, five to eight
kept tabs of kept conversations each, a Folders tree put back, hidden in one, and an IDE's list of some 200 files, both
shared) in a headless, muted Chrome at 1600 by 1000, and holds each switch to budgets: the main thread's own time of its
tasks from the press until 1.5 s after (median of 12) at most 50 ms, at most 8 reads after a write, at most 100 style
writes to elements with no box (a MutationObserver's census, in switches of its own), and no hit test over 3 s of a
still pointer while a bar moves every frame elsewhere; and the pointer still follows tiles moved under it. Before and
after, on the same page and machine: main thread 185 ms to 27 (by the clock 213 to 28; the longest task 47 to 18),
`readsAfterAWrite` 573 to 4, writes 1,024 to 305, boxless writes 390 to 86, and 180 hit tests in 3 s of the still pointer
to none. memory/memoryCheck within its budgets; desktop/testFull passes.

## Qt cuts words itself (2026-12-04)

A Qt app's first window did about 5,600 layouts of words for 660 views (1003984a's `eui_text_report`), and
`eui_measure_text` was about 60 ms of the JVM edition's build: most of it `TextView`'s cut. A line held to `maxWidth`
with an ellipsis, or wrapped words held to `maxLines`, was cut by writing each try (half the letters, then half of what
was left) and measuring it, some ten layouts a line, each a call across the boundary. The web leaves its end cut to CSS
(`Platform.cutsAtLimit`, "A kept workspace switch on the web"); Qt now cuts in the layer, as it draws.

**The seam.** `RenderNode.setTextCut(width, lines, side)` hands the cut to the platform and says whether it took it;
`textElided()` says whether it cut the words short. Every backend but Qt takes none (false), and `TextView` measures and
cuts there as before (`measureTo`). On Qt, `TextView.cutTo` hands over (`cutWhereDrawn`) a line held to a width (no
wrap, no line break in it) with its ellipsis at its end, start or middle (`elide`), and words that wrap held to their
lines with no limit of their own (their own width, the box's, or the width `setTextLimit` holds them to); what is both
(a limit and lines) is measured as before. Words kept to their box hand over the line they are cut to there as well
(`single`, the box's room): the measures that decide whether they pass their box stay, the tries go. The cut is let go
of as the words are fitted again (`drawCut`), so what is read before it (the words whole, against the box) is read
whole.

**The layer** (`everyui_qt.cpp`, "words the layer cuts itself"): `EUI_CUT` ("<width> <lines> <side>", "" for none)
sets the cut; `cutOf` makes it once a change of the words, their face, the cut or the width they are drawn at
(`cutWidthOf`: a line's limit, or its own width where narrower; wrapped lines at the width `wordsBox` lays them out at),
with Qt's own `QFontMetricsF::elidedText` at that width, in the layout's fine units (`fineOf`). A line is cut only where
it is wider than its room measured whole, as before. Lines are laid out where they are drawn; past `lines`, the last kept
is the rest of the words elided to the width (two ellipses after them, so Qt cuts whatever fits), then back to the last
whole word where one ends past half of all that is kept, with an ellipsis, as `measureTo` cut them. `place` sizes the
widget by `wordsBox` (the words as drawn: whole, or as cut), `EuiText::ensure` lays the cut words out (`laidCut` follows
`cutSerial`), both renderers drawing them through `paintWords`; a selection is of the words as drawn. Read back:
`EUI_ELIDED`, and `EUI_DRAWN_WIDTH` / `EUI_DRAWN_HEIGHT`, the box the words are drawn in, which the Qt `RenderNode`'s
`getWidth` and `getHeight` read for words it handed a cut to (no `eui_measure_text`). `getText` is the words whole, as on
the web; `drawnText()` (Qt's alone) the words as drawn. `eui_text_report` adds `measured <n>` (the program's calls of
`eui_measure_text`) and `cut <n>` (words the layer cut).

**Where Qt's cut differs from the one measured before.** Pixel for pixel the same words draw the same (QtTextCutSpec
compares a cut drawn by the layer with the same words cut by measuring, where the two cut alike). The words kept can
differ:
- *End and start:* Qt measures the letters kept and the ellipsis apart and adds them, where the tries measured them laid
  out together; with a kerning pair or a ligature across the cut the two can keep a letter more or less. Qt cuts at a
  grapheme's edge (an emoji with a joiner, a letter and its accent kept whole), where the tries could split one.
- *Middle:* Qt balances the two ends by width; the tries kept half the letters before the ellipsis and half after, so a
  path of wide letters at one end and narrow at the other keeps a different number of each.
- *The ellipsis:* Qt draws U+2026 where the face has it, else three full stops; a room too narrow for anything is drawn
  as the ellipsis alone, as before.
- *Lines:* the last line is cut by width, where the tries cut by the height of the words with the ellipsis after them;
  the same where the last line ends in a word, and back to a whole word either way.

**Checked.** QtTextCutSpec (both editions): a line cut at its end, start and middle, its words, `elided` and its width
within the limit, within a letter of the cut measured before; drawn whole and not elided where it fits, cut again as its
limit and its words change; the same pixels as the measured cut where the two cut alike; a synopsis 220 wide cut to two
lines, back to a whole word, two lines tall; and 60 cut rows costing the program no more `eui_measure_text` calls than
the same 60 drawn whole (where 10 rows cut as before took one a try).

## The engine waits for the first content (2026-12-04)

Voidcraft measured 0.1.80's candidate (d45778b5) against 31a5f7fb under raster: "chat drawn" (a `Platform.later` after
its transcript is built) 3,312 ms after the process began against 2,883 on the terminal launch, 3,683 against 3,537 on
the chat launch, while Quick and the editor launch improved. Between the two, 8197df42 started the web engine ahead of
the first guest half a second after the first paint, on the drawing thread (`WebGuest.warm`: 0.5 to 0.6 s, its plays'
page on the next turn), and Qt Multimedia's backend a second after that. A chat's transcript waits for its server after
the first paint, so the engine's start lands in that wait, and the transcript that comes during it is built only once
it is over: the loss is up to what the start takes, and only where the two meet. Why raster and not Quick is not yet
measured (most likely the two first paints' times against the transcript's arrival); `--measure=1`'s "web engine
warmed in <ms> ms, <ms> ms after the first paint" against Voidcraft's `--marks=1` "chat drawn" says whether they met.
The other changes on that path cost nothing there: the pictures decoded off the thread (164c082c) are handed over on
turns of their own, which "chat drawn" does not wait for; 1003984a and 7414d07e took time off the build; the read-ahead
and the guests' files are read off the thread.

`everyui.app.FirstContent`: an app says it will tell when its first content is drawn (`expect`, before its first window
is drawn) and tells it (`drawn`); work a platform starts on its own after the first paint waits for it (`whenDrawn`),
each a tenth of a second after it on a turn of its own. On Qt that is the engine's start and Qt Multimedia's backend
(`QtDesktop`), never later than `QtDesktop.contentWait` (4 s) after the first paint (`stopWaiting`; a window never
drawn, 9 s after the build). An app that never says is not waited for: the engine starts half a second after the first
paint, as before. StartupDemo's `--content=<seconds>` tells it that long after the build; QtLaunchSpec holds the
engine's start after it, and still ahead of the guest.

## A reply streaming in costs about its own words (2026-11-30)

The chat soak streamed a reply into the transcript at 3.2 MB a second (efaa98aa). Measured per token: on the JVM by
the FX thread's allocated bytes and JFR's TLAB events (a TLAB of 8 KB, so each event is a sample), on Scala Native by
the soak under `GC.none` (`--switch=100000`: no conversation changed, so a change's rebuild is not counted), against
the same soak with the reply streamed in tokens of 60 (fewer tokens for as many replies) and with no reply at all, so
that what a token costs, what a reply costs and what the socket costs come apart; and where on Native, by sections
counting the heap around each piece (a temporary build) and by gdb taking the stack of every 301st allocation.

Where a token went, before (Native, debug build as apps ship, about 133 KB a token; the JVM 93 KB on the FX thread,
0.7 ms):
- the whole list re-made at every token while a list streamed, and the code block re-made while its fence's language
  arrived a letter at a time (`MarkdownBlocks.update` took neither in place): about 120 KB each time;
- the paragraph's measuring probes (`TextProbes`) made again, a `RichText` and its node for every line, at every token,
  and let go on the next turn;
- the Qt layer's words: `toCString` went through `getBytes`, whose encoder cost 4.8 KB of the heap a call, six calls a
  styled run;
- the row's name to a screen reader, the whole message read out of its Markdown again (`MarkdownPlain.spoken`) and
  written to the platform at every token;
- the inline parse cut the words at every `h` and `w` (a bare link's start) and joined them again;
- every read of a component's size boxed a `Double` (`ComponentSize.get` overrode a generic `get`);
- `Bidi` made a `Some` for every letter it looked at, and the desktop's `RichFlow` joined all its runs' words to look;
- the list's rows placed again twice a token: the growing row's height was recorded on its way (its line wrapped at
  the width its words had until the new width was read) and back, each a settle and every row written again, each
  property boxed and heard though almost none changed; and the rows' tops worked out again for every entry.

What it does now:
- `MarkdownBlocks.follow`, shared by `MarkdownView`, `ListView` and `QuoteView`: a block is kept where it is the same,
  takes its new words in place where it can (a list numbered and spaced as it was, its items followed and new ones
  added; a quote; a code block's code and language), else is made; the children are written only where one changed;
- `MarkdownStream` parses only the last block, and a paragraph's last line alone where a token only grows it
  (`lineGrew`: never a line that could make it a heading or a table, nor a paragraph that may be a definition), its
  words from their last settled line end (`Inlines.resume`, `InlineMark`: a line end with no emphasis, link or code
  left open nor anything left as itself for want of a closer, the emphasis closed so far matched there as it would be
  at the end); `Inlines` cuts at `h` and `w` only where a link may start;
- `TextProbes.follow`: words that keep changing keep their probes, each line's runs written into the probe already
  measuring it (an unchanged line measures nothing), let go once the words rest a second (`TextProbes.rest`); a line
  read at least `MarkdownView.measuredTo` wide (a bubble's widest, in `MessageMarkdown`) that only grows is not
  measured again (`ParagraphView.grew`);
- `MessageView` draws a streaming message's words at most once a frame however many tokens come in it, and not while
  it is out of sight (`isActive`), all of them at once as it shows again;
- `ChatRow`'s name takes a streaming message's words up at most every `Transcript.nameEvery` seconds, all at once
  when done;
- Qt: `Abi.cstr` and `Frame.str` write UTF-8 straight into the call's room, as `getBytes` would (an unpaired
  surrogate as `?`), with nothing made;
- `ComponentSize` keeps its value as set (`PeekedSize` only on the web, which peeks); `Bidi` answers with two values
  made once; `RichFlow` reads its runs' direction run by run and, left to right in the faces they had, keeps the runs
  that did not change with no face worked out again;
- `VirtualList` settles a row's height once it is read (`moved`), places its rows again only where one came out at
  another height, writes a row's property only where it changed, and works out the tops from the first row that may
  have moved, in place;
- `ListView` and `QuoteView` read which way they run from their first letter with a direction (`MarkdownBlocks.lean`,
  `MarkdownContext.rightToLeftBy`), not from all their words joined at every binding.

After: on Native 18 KB a token (133 before), and a reply 2.1 MB (2.5 MB; making its message and the transcript taking
two more entries, `Transcript.reshow` about 0.47 MB an entry on a transcript of 300, which a token does not touch);
the soak streaming at 1,577 KB a second (4,363 before, 543 of it the socket's in both; tokens of 60: 1,599 and 2,193).
On the JVM 22.5 KB a token on the FX thread (93 before), most of it JavaFX laying out the growing line, and 0.25 ms of
its time (0.7). A token behind a tab costs about 130 bytes once the JIT has compiled the path (1.5 KB the first time
through, all of it what C2 takes away: a run of StreamCostSpec alone read that as a rise, 2026-12-02, which reactify
4.2.5 and 4.2.8 read alike; the spec now warms with a reply first and takes the least of three); the transcript
places 159 containers and measures 611 sizes streaming 100 tokens beside 2 rows or 14. A long answer's token at its
end parses at about a ninth of the whole (10 KB to 89 KB for 2,590 characters): its last line, the paragraph's words
joined once and a list cell for each piece before it, which `MdBlock.Paragraph`'s `List` keeps.

StreamCostSpec holds it (bytes, the least of three runs; counts), StreamedMarkdownSpec holds that every prefix, a
character at a time and in tokens, parses and draws as the whole does (an open fence and its language, a list going
on, a table's row in parts, a link and emphasis split across lines, an autolink, a quote, right-to-left words), and
QtWordsSpec the words reaching the layer on both editions.

### Then: an entry, a token, a block (2026-11-30, later)

Measured as before (the soak on Native under `GC.none`, tokens of 6 against 60 and no reply; with `history=296` for a
long conversation, kept whole), and with a probe of Native specs under `GC.none` (the heap's growth around each step:
a token into a chat's reply, a token into a message's words alone, the parse alone, an entry added beside 10 and 300,
a token that makes a new paragraph, each component made), and gdb's samples of a demo doing one of these for ever.

Where it went:
- **an entry added** cost the whole transcript again: `VirtualList.reindex` threw away the estimates of every row not
  drawn and `Transcript.estimate` cut every line of each into a substring to guess it again, made the keys' map anew,
  worked out every top; `Transcript.reshow` grouped every entry by day again, made its ids, a set of them and the days
  on them, and the turn header asked every row whether it starts a turn (Native 417 KB beside 10 entries, 1,081 beside
  300; the soak's reply 2.1 MB on a new conversation, 3.5 on one of 296);
- **a token** parsed a paragraph's only line whole (`lineGrew` took only a paragraph's later lines, and most chat
  paragraphs are one line); Scala Native's `String.startsWith` at a place, `indexOf`, `endsWith` and `isWhitespace`
  made objects at each call (`startsWith` at every `h` and `w`), a zone of its own (`Zone.acquire`) cost 0.7 KB of the
  heap a call to the layer, its unsigned sizes boxed, and `Array.at` a pointer twice a measure; every line's runs were
  made again (`MarkdownRuns.parts`), `TextRun.merged` copied each run to compare it with the one before, every line's
  binding was evaluated again, and the probes and lines were handed runs equal to theirs but made anew, compared field
  by field (`String.equals` making a pointer on Native); `MarkdownRuns.links`, the layouts' closures and boxed places,
  `LayoutPass.flush`'s tuples, `measureUnder`'s arrays and `TextProbes.check`'s widths each made their bit;
- **a line break** in a paragraph made every line's `RichText` again and forgot every width read (a 40-line paragraph
  123 KB a token, its newlines 1.4 MB);
- **a block** added: `MarkdownView.natural` read every block's width in one value, and reactify kept a set of all it
  read, as many as the blocks, made again at every token; each change of a container's children filtered and mapped
  what came and went.

What it does now:
- `VirtualList.reindex` takes a few items changed after those the lists lead with in place (`leading`, `inPlace`): the
  keys, heights, estimates and tops of the rows before kept, the arrays grown half as long again as they fill;
  `Transcript.reshow` takes entries added at the end with ids of their own onto what it shows (the days from the last
  one's on, the separators bridged from there), and the turns' starts are kept for the rows that lead as they did;
  `Transcript.estimate` reads each line where it lies;
- `MarkdownStream` grows a paragraph's first line in place too, keeps a paragraph as its lines before the last and its
  last (`head`; `InlineMark` holds both, never joined) so a token copies nothing before its line; `BlockParser` takes a
  one-line paragraph as it is; `Inlines.at`, `find` and `findLast` read a character at a time, and `space` and
  `punctuation` tell ASCII at once;
- `ParagraphRuns` keeps a paragraph's lines up to its last line break at the top (each the very line it was where it is
  the same) and makes only those after; the look runs read (`RunsLook.now`: the code wash, link and mention colours
  written out once, the app's emoji) is one value; `ParagraphView` keeps its lines where they are the kind they were,
  hands each its runs only where they changed (`restyle`), and keeps the widths read as lines are added;
  `TextRun.merged` compares fields (`alike`); `MarkdownBlocks.follow` makes the children only once one is not the one
  there was and matches with no tuples;
- `NaturalWidth` keeps a view's, a list's and a quote's widest by hearing each block's own width (`naturalOf`,
  `naturalNow`), so a token reads none but its block;
- Qt: a call's words go into one buffer of C's kept for the program (`Abi.enter`, `put`, `leave`; up to 64 KB, longer
  words apart), passed where they are (`Raw`), and a measure is written into two places made once;
- `VerticalLayout`, `Layout.share` and `LayoutPass.flush` run in loops and write a place only where it moved
  (`Layout.place`); `ContainerFeature.missing` and a change of children make nothing where all or none come or go, and
  `measureUnder` keeps its small arrays; `TextProbes` writes a probe's runs only where they are other runs, and
  `check` makes the widths only where one changed.

After, on Native: a token of the soak's reply 12.1 KB (20 at 98f81d57, 149 at efaa98aa by the same reckoning), so at
fifty a second 0.6 MB a second where it was 7.5; the soak streaming at 1,258 KB a second (1,577; 4,363), 539 of it the
socket's; a reply 1.6 MB on a new conversation and on one of 296 alike (2.1 and 3.5). The probe: a token of a chat's
reply 10.4 KB (the median; 20.3 before), of a 40-line paragraph 15.7 (123), the parse of a reply's token 1.2 (4.2);
an entry added 336 KB beside 10 and 340 beside 300 (417 and 1,081); a token that makes a new paragraph 101 KB (128); a
message's words made 105 KB (134), a view of one paragraph 60 (74). On the JVM a token is 19 KB of the FX thread
(22.5), the containers placed and the sizes measured for 100 tokens 149 and 341 (159 and 611), an entry added 234 KB
beside 10 and 236 beside 300 (266 and 494), a new paragraph 66 KB.

Left, and why: a token at the end of a long multi-line paragraph still costs a list cell for each piece before it (7.5
KB at the 40th line on Native), since `MdBlock.Paragraph` holds a `List`, which apps match on and which cannot share
the part before a changed end; what is left of a token (about 10 KB) is spread thin, reactify's bookkeeping for the
ten or so values evaluated (a set of what each read and the objects of its propagation), `RenderNode.getSize`'s tuple,
the Qt host's timers; a new paragraph is its components (the view, its line, its probes' container and probe) and the
change of children each is put in with.

StreamCostSpec holds the entry (beside 300 within 15% of beside 10), the new paragraph (under 100 KB of the FX thread,
the 20th to 24th no dearer than the 5th to 9th) and tighter budgets for the token (under 30 KB) and the parse (4.5 KB
early, an eighth of the whole at the end).

### Then: a new paragraph (2026-12-01)

Measured on Native under `GC.none` by a probe of Native specs (the heap around each token that makes a new paragraph
of a message's words alone, `MessageMarkdown`, and in a chat, the 5th to the 30th; sections of the heap marked through
the step, a temporary build), and on the JVM by StreamCostSpec. A new paragraph cost 92.8 KB in a message's words and
101 KB in a chat on Native, 65 KB of the FX thread on the JVM (72 in another run). Where it went (Native, the words):
- its probes: a container of its own (2.8 KB made, more put in its paragraph's children), a `RichText` probe set as the
  line is (13 KB made, half of it its properties, each writing out and measuring again), heard by two functions, about
  30 KB in all with what put them in place; and the paragraph before it, its words done, held its own a second more,
  then took them out of its children (5.4 KB of a change of children, on the next turn);
- the paragraph's own values: its links and its lines' runs to measure were values of their own (`links`, `measured`),
  its focus (a binding of `focusable`, its fill bound to `focusShown`, a key's handler and `focusShown` heard) made for
  every paragraph though only one with links takes the focus, and its line's colour bound twice (the `RichText`'s
  `Theme.text()` and the paragraph's own, the same);
- its children put in twice: its line, then its probes' container after it;
- `NaturalWidth` let go of every block's width and heard each again at every change of the view's children;
- the parse: the paragraph before it parsed again (its words, as the last block was, now that a block came after it),
  and the blocks kept walked for link definitions, as a list made of them, at every block.

What it does now:
- `ProbeShelf`, one for a view that measures (`MarkdownContext.shelf`): a paragraph's probes, read and done while the
  view's words stream (shown again within `TextProbes.rest` of the time before), stay where they are, in its children,
  hidden and taking no room as ever (`ProbeSet`), and are lent to the next paragraph to measure, which writes its lines
  into them where they are (made to measure as its own would, `suit`: its size and direction) rather than making a
  container and probes and putting them in its children; two sets are kept (one lent to the paragraph streaming, one
  for the next), each taken out and taken apart once it has been idle `TextProbes.rest` seconds, or, its paragraph
  taken apart while lent, handed to the one measuring in it. What hears a probe read (`ProbeHeard`) is pointed at
  whoever measures in it, rather than a function of each left on it. A paragraph an answer goes on past is done
  (`MarkdownBlocks.settle`, as `follow` makes the block after it): its probes go on the turn after they are read, not
  a second after the answer rests. Words shown once (a transcript's messages) keep nothing: their probes go on the turn
  after they are read, as before;
- `ParagraphView` works out its links and measures its lines as it lays out its lines (`build`), with no values of
  their own; makes its focus, fill and keys with its first link (`focusOn`); puts its probes in its children with its
  lines, in one change (`TextProbes.waits`, `placed`); and binds its line's colour only where it is quiet;
- `NaturalWidth` keeps hearing the blocks it heard, in order, and hears only those that came (`cut` from the first that
  is not the one it was);
- `MarkdownStream` keeps the paragraph that was last as it was, its words not parsed again, where only blank lines and
  new blocks came after it, and walks the blocks kept for definitions only where the text had some.

After, on Native: a new paragraph 49.5 KB in a message's words (the median; 44.8 at the 5th, 52.5 at the 29th), 59.7 in
a chat; a token growing a paragraph 6.4 KB (6.8). On the JVM 39 KB of the FX thread (38.5 to 40 over four runs; 65),
a token growing the last 14 (16.1), a token of the reply 15.5 (18.5), the containers placed for 100 tokens 95 where
they were 149. The probes' containers for 24 paragraphs streamed: two, where each paragraph made its own.

Left, and why: the paragraph and its line are components, and what they cost is what any costs: a `RichText` made and
given its size, face size, direction, wrapping and runs (about 12 KB, each property written out and the words measured
again), a `Container` with a layout (6.8 KB: its height bound to how far its children reach, `contentHeight`), and two
changes of children (the line put in the paragraph, the paragraph in the view: 5.5 and 7.5 KB, each child watched for
its size and place and the heights carried up). A new paragraph's cost still rises a little with the paragraphs before
it (0.3 KB each, to the 30th): each paragraph binds its width to the view's and its runs to the view's mentions, and
reactify keeps a value's first 32 reactions as a list, added to by a copy (`Reactions.place`); past 32 they are an
index (`ReactionIndex`), and the rise stops.

StreamCostSpec holds the new paragraph under 50 KB of the FX thread (100 before), and that the paragraphs of a reply
streamed measure in at most four containers of probes, none left once the reply rests.

### Then: a long paragraph's pieces shared (2026-12-01)

What was left of a token at the end of a long multi-line paragraph: `MdBlock.Paragraph` held a `List` of its pieces,
and `Inlines.resume` gave the pieces settled before the token's line then those after it as `before ++ made`, a copy of
every piece before it at every token, and once more as it settled a line (`before ++ pieces`). A list cannot share the
part before a changed end; apps match on it (Matt approved the change of API on 2026-12-01).

Now a paragraph holds an `MdPieces`: the first `stored` pieces of a `PieceStore` (an array, its `count` the newest
pieces it holds) and its own `tail` (the pieces after its last settled line end). `resume` gives `before ++ made`, the
store's pieces shared and `made` as the tail, and settles a line with `settled`, which puts the pieces on the end of the
store in place where the pieces are the store's newest, and copies them into a store of their own otherwise; a
paragraph reads only its first `stored`, which are never written again, so a paragraph a token before is as it was.
Read in order by `walk` (`PieceWalk`: each at once, the tail walked once), by index, by `slice` (a list of a range: the
lines `ParagraphRuns` makes) or `toList` (made once, the deprecated `content` and `Paragraph(content)` view);
equality is element by element, the same store's shared part skipped. `ParagraphRuns` (the lines kept up to the last
line break), `MarkdownRuns.linksIn` and `MarkdownBlocks.leanOf` read the pieces where they are; `ParagraphView` holds
`pieces: Var[MdPieces]`. A heading, a table's cell and a list made by a parse whole are an `MdPieces` of their list,
copied nowhere. EveryUI's own matches read `p.pieces`, or `MdBlock.ParagraphList(content)` (a list, private) where
the code wants a list and a paragraph is not streaming. Not an exception that is not emitted: `IllegalArgumentException`
for a piece past the end (the Roku compiler has no `IndexOutOfBoundsException`).

Measured: on the JVM (StreamCostSpec, the least of three runs, tokens of six that only grow a line): a token parsed at
the 3rd and 4th lines of a 40-line paragraph 1,575 bytes and at the 38th to 40th 5,898 before, 1,293 and 2,086
after; a token of the 2,590-character answer's second half 6,452 then 3,386. On Scala Native under `GC.none` (the
probe of Native specs, medians): a token of a 40-line paragraph streaming into a chat 15,920 bytes before, 10,232
after; its parse 7,544 then 2,888; in a message's words alone 14,712 then 9,648. A token of the short reply 10,288 then
10,704 (the walks and the wrapper, about 0.4 KB).

Left, and why: a token that brings a line break still parses the paragraph's lines again from its start (on the JVM
3.8 KB at the 3rd line, 31 KB at the 40th: `MarkdownStream.update` runs `BlockParser` over the paragraph's lines to
see what block they make), and drawn in a message's words a token at the 40th line costs 54.8 KB of the FX thread
against 19.5 at the 3rd (59.6 before): the paragraph's lines laid out and measured by JavaFX, which a probe of Native
specs puts at about 1 KB more a token at the 40th line than at a reply's.

StreamCostSpec holds the parse of a token at the 40th line within 1 KB of one at the 3rd (it fails before, 5,898
against 1,575); MdPiecesSpec that a streaming paragraph's store is shared token after token and parses as the
whole does, that the pieces handed out a token before are unchanged as more settle, that index, walk, slice and list
agree, that a paragraph is equal to one of the same pieces however each holds them, and that `Paragraph(content)` still
matches and prints as it did.

### Then: reactify's bookkeeping (2026-12-01)

The rest of a token was spread thin over reactify's bookkeeping, and a new paragraph cost 0.3 KB more for each one
before it, as each added reactions to the view's width, mentions and `onMention` and reactify added a value's second
to 32nd reactions to a list by copying it. reactify 4.2.8 (4.2.6 to 4.2.8 released for this, each binary compatible
with 4.2.5) makes little of it: an evaluation notes what it reads in a small frame of its own (`Val.Frame`: four
references and a number, the first value read held in it), compared in place with what it read before, a set made only
where that changed (a set grown a value at a time and compared by its equality was most of what it cost); a fire's
propagation is the thread's for its depth; the value before is an `Option` only for a reaction that is not a value's
own; a value's reactions are an array added to in place, copied only where a fire is reading it and it changes
elsewhere than its end; and a channel's `@=` fires the event as it is, where it went through `set` and made a function
of it at every emit. Per step in reactify (its probe on the MacBook Pro; the JVM, macOS Native under GC.none in
brackets; 4.2.5 then 4.2.8): an evaluation of one dependency heard by its own reaction 152 bytes to 64 (304 to 160), of
six 872 to 188 (2,152 to 488), a change down ten values 1,080 to 584 (2,184 to 1,224), a reaction added 304 bytes to
about 2 (897 to 37), a channel's `@=` 40 to none (C1 alone).

Memory decided the shape. 4.2.6 put every component 100 to 500 bytes over 4.2.5 in memory/memoryCheck (a Button
13,600 against its budget of 13,204, an ImageView 4,017 against 3,959), found by landing: a value's reactions sat in an
object of their own beside its `Reactions`, with a cached list and arrays of at least four; the bit saying a fire had
read them was 1 << 30, past V8's 31-bit small integers, so each such count, once fired, became a heap number of its
own; and the frames, kept for each depth of evaluation, kept more than they saved. Measured apart, variant by variant
(4.2.5 with the new `Reactions` alone, then with all but the frames, then frames made for each evaluation, then a pool
of eight): 4.2.7 put the array, count and index back in `Reactions`, arrays as long as their reactions, the bit at
1 << 16, which gave the Button back (13,154); the ImageView stayed at 3,880 to 4,077 (4.2.5: 3,382 to 3,572) until 4.2.8
made a frame for each evaluation: 3,429 and 3,449, a TextView 3,658 and 3,641, a Button 13,017 and 13,147, a plain
message 66,033 and 66,012, each within its budget. A frame each evaluation is 32 bytes on the JVM, where a kept one was
none: the price of the web's memory.

In EveryUI, measured before and after the bump with the paragraph's pieces already shared, on hero. On Scala Native
under `GC.none` (the probe of Native specs, medians): a token of the chat's reply 10,704 bytes to 9,152; of a 40-line
paragraph 10,232 to 9,576; a message's words alone, a token of the reply 9,288 to 7,880 and of the 40-line paragraph
9,648 to 8,968; a new paragraph 60,600 to 50,192; an entry added beside 10 entries 328,736 to 267,232 and beside 300
334,944 to 273,096. On the JVM (StreamCostSpec, the FX thread): a token of the reply 16,333 to 15,923; a new paragraph
39,488 to 37,112, the 5th to 9th paragraphs against the 20th to 24th 38,744 and 39,952 before (1.2 KB more over 15
paragraphs), 36,952 and 37,288 after; an entry added 205,476 to 192,678 beside 10 and 203,842 to 194,628 beside 300.
Against the code before both (reactify 4.2.5, the list), on Native: a token of the reply 10,288 to 9,152, of a 40-line
paragraph 15,920 to 9,576, a new paragraph 60,480 to 50,192.

`Signal.emit` is `this @= e` again (499bc47a fired through `fire` to keep a thunk out of every emit), and SeamCostSpec
passes with C1 alone (`-XX:TieredStopAtLevel=1`), its deterministic check. The reactify suite in EveryUI
(`reactiveTest`), run on the JVM and emitted for a Roku and run in brs-engine, prints its golden line for line (176
lines), and the Roku and Apple emitters translate reactify whole (a first cut used `java.lang.Double.compare`, which the
Roku compiler has not; `Reaction.compare` writes its order out).

## A box of lines scrolls its own words first (2026-11-30)

Matt's ruling: a scroll over an editable `TextArea` whose words overflow, in a page that scrolls, is its words' until
they are at their end, and only then the page's (scroll chaining, a browser's `overscroll-behavior: auto`). What each
backend did: the web already did (the browser's own, its page keys too); the desktop did for a mouse's wheel (JavaFX's
scroll passes on a turn it cannot take) but not on a touch screen, where JavaFX's scroll keeps every turn; Qt gave
every turn to the page first (the layer offered the wheel up the nodes before the editor), and a mouse's drag choosing
words dragged the page under them too; Android gave a finger's drag on an editable box to the page (its field took
touches only while edited, or read-only) and the wheel was already chained; the page keys moved no page anywhere but
the web. Now every backend chains: the desktop decides each turn before JavaFX's scroll (`PastingTextArea`), Qt's layer
hands a turn the words can take to the editor and scrolls them under a finger (`fingerOn`), Android's box of lines
takes a finger where its words overflow (`FieldView.box`, `scrolls`), and a page key that moves neither the caret nor
the words moves the page (`TextArea`, where EveryUI scrolls the page itself). Read-only boxes and code follow the same
rule, as a browser's scroll does any box that overflows. It is a Policy, `TextArea.scrollChain` following
`TextArea.defaults.scrollChain`; `ScrollChain.Contain` keeps a scroll the way the words overflow (per axis, as
`overscroll-behavior` is). Left as it was: a field shows the end of a value the app gives it on the desktop and
Android (its caret put there, for typing on), its start on the web and Qt.

On Qt the box's words decide whether they fit by their height (2026-12-01, Voidcraft: a small grey bar in an empty
one-line composer at 1.75). QPlainTextEdit counts whole lines from the bottom against its viewport less a pixel
(`adjustScrollbars`), so a last line exactly as tall as the room for it, or a pixel or two taller, was a line that did
not show: one line to scroll, and with the vertical policy AsNeeded, Qt's bar. That happened at every scale, not only
1.75: QtAreaBarSpec read an empty composer's line at 21 in a viewport of 21, and a composer grown to four lines at 84
in 82 (the composer grows to EveryUI's measure of its lines, 20.5 each, where Qt's layout rounds each to 21). It cost
more than the bar: the wheel's scroll-first rule saw words that could scroll, so a turn over an empty composer scrolled
its one line out of sight rather than scrolling the page. `EuiArea` now puts Qt's count right (a range of one line,
where the words' height is within a pixel a line of the viewport and at most half a line over, is no range) and never
shows Qt's bar, which took room beside the words. Where they do overflow, a bar of the layer's own sits over their right
edge (`EuiThinBar`): eight pixels wide, a rounded handle on a clear track, following Qt's bar (its handle drags the
words, a press beside it pages them), shown while the pointer is over the box or for 0.9 s after words a person sees
last scrolled, as the web's overlay bars are. It is painted, not a QScrollBar: with a first cut that styled one,
QtIdleSpec, run after QtAreaBarSpec, saw an idle window woken once by the housekeeping timer of Qt's pixmap cache
(which a style draws parts of a QScrollBar through) and once by the bar's linger, started for a box being taken away.
A painted bar goes through no style and no cache, and the linger starts only for words a person sees scroll. The
horizontal bar of code that does not wrap is Qt's as before (`TextArea.barRoom` keeps room for it). Not done: the thin
bar does not take the theme's scrollbar colour (`ScrollContainer.scrollbar`, which only the web draws); it is a grey
that reads on light and dark. QtAreaBarSpec, both editions and qt/scaledTest at 1, 1.25, 1.75 and 2: an empty
composer, a grown one, a box taller than its lines (no bar, nothing to scroll, a notch over it the page's), and an
overflowing box and composer (the thin bar under the pointer and while the wheel scrolls its words, before the page;
never Qt's).

## Back and Forward through the desktop's paths (2026-12-01)

Voidcraft's request: on the web its routes follow the browser's history (`Platform.onPath`), and Android's Back walks
the path history since 0.1.60, but on the Qt desktop nothing seemed to drive it. Much was there: the desktop (JavaFX
and Qt) kept a `PathHistory` like Android's, and a BrowserBack or BrowserForward nothing took stepped through it, for
an app that listens to its path. What was missing or wrong: Alt+Right was nothing; Alt+Left was named BrowserBack by
each backend's key hook (`Host.keyName`, `webKey`), so it was Back even with a field, a box of lines, Monaco or a
terminal holding the key (a terminal's shell and a Mac's word moves lost it, and Monaco's Alt+Left stepped the app
back); nothing could rebind or turn it off; and an app had no way to light Back and Forward buttons of its own.

The pieces now:

- `PathHistory` (one a window: per window as the runtime gains windows of its own, as each browser window has one)
  says reactively whether it can step (`canBack`, `canForward`).
- `everyui.app.History` is the one place for the keys: a `Keys[PathHistory]` seam with "history.back" and
  "history.forward" (Alt+Left and Alt+Right; Cmd+[ and Cmd+] where shortcuts are made with Command), `steps` (a Policy
  that turns every step by a key off), `named` (what the key hook calls first: a chord of these becomes BrowserBack or
  BrowserForward, unless something that takes typing has the key, `Platform.keyEmbed` or `takesTyping`, or one of the
  app's keymaps has a shortcut on the chord, which comes first as an app's shortcuts always do) and `untaken`
  (the step, where nothing took the key). Renaming at the hook keeps what Alt+Left did before 0.1.80 everywhere else: it
  is Back to the focus layer, so a dialog closes first, a keymap's BrowserBack chord runs instead, a ScreenManager goes
  back a screen. The keys made for it (a keyboard's Back and Forward, a mouse's side buttons) are always these, as a
  browser's are; `steps` turns them off too.
- Both key hooks name Alt+Left as what it is, ArrowLeft with Alt held (the JavaFX desktop's `keyName`, the Qt layer's
  `webKey`), and call `History.named` and `History.untaken` (the desktop's and Qt's `Platform.onKey`; Qt's mouse
  buttons arrive as keys, so they go the same way).
- `Platform.canGoBack`, `canGoForward`, `back()` and `forward()` on every backend: the window's PathHistory on the
  desktop, Qt and Android; on the web the browser's history, through the Navigation API where the browser has it, else
  a count of the app's own entries carried in each entry's state (`BrowserSteps`: `replaceState` keeps it, the furthest
  pushed is remembered); false on a Roku, an Apple TV and a TV's browser app.

The web keeps the browser's own keys: Alt+Left, the side buttons and the browser's buttons are the browser's there, and
nothing in `History` runs. Checked: HistoryKeysSpec (the JavaFX desktop: real key and mouse events through its filter:
Alt+Left and Alt+Right, a field's and an embed's Alt+Left kept, Ctrl+Alt+Left nothing, the side buttons from a field,
rebinding, unbinding, `steps` off, the labels, `canGoBack` and `canGoForward` as they change), QtHistorySpec (both
editions, keys and buttons as the keyboard and the mouse give them to the layer, `eui_test_keyin` and `eui_test_side`:
the same, a box of lines too), and QtMonacoInputSpec (both editions on a display: Alt+Left in Monaco steps nothing,
the mouse's back button over it steps back). Without the change, a field's, a box's and Monaco's Alt+Left stepped
back, Alt+Right stepped nowhere, and the rebinding and turning off had nothing to act on. KeymapSpec (an app's chord on
Alt and an arrow still runs) caught a first cut that renamed the chord before the app's keymaps were asked.

## A picture's address: any scheme is an address (2026-12-01)

`everyui.image.Image.apply` told an address from a path by `contains("://")` (or `data:`), so any URI whose scheme has
no `//` was found as a path under the assets: a `file:` URI as Java writes one (`File.toURI`: `file:/home/...`), on the
desktop `<assets>/file:/home/...`, loaded at 0 by 0, and an `ImageView(source, height)` sized to nothing; a Roku's
`tmp:/` and `cachefs:` became `pkg:tmp:/...`. `CustomEmoji.source`, `TileLayer` and `VectorIcon` made the same test
(an emoji's `data:` address went through `resolvePath`). RichFlow's run pictures already asked for a scheme
(7542fc88). Now one test serves all of them: `Image.scheme` (RFC 3986: a letter, then letters, digits, `+`, `-`, `.`,
then a colon, at least two characters before it so that `C:/` is a path; read a character at a time, ASCII only, as
the emitters and Scala Native want), `Image.address` (the address as it is, or `Platform.resolvePath`), and
`RichFlow.scheme` is `Image.scheme`. Left as they were, as they ask something else: `MarkdownView.resolve` (a link
against a base), `Files.absolute` and the web's page metadata (an address against the page's origin).

ImageView on each backend, given a `file:` source: the desktop's JavaFX `Image` and Android's `java.net.URL` read any
form; tvOS reads `file:` by `URL(string:).path`; the web cannot read `file:` from a page, whatever the address; a Roku
has no `file:` (its `tmp:` and `pkg:` now pass as they are). Qt's `Host.file` took only `file://` and dropped the seven
letters, so `file:/x` was `<assets>/file:/x` and an escape (`%20`) stayed in the path: it now reads every form
(`FileUri`: one slash, three, `localhost`, escapes undone as UTF-8), keeping a path that names a file as it is first
(EveryUI's own `file://` addresses are paths unescaped).

ImageAddressSpec (the desktop): which strings are schemes and which paths; `Image.apply` of a one-slash and a
three-slash `file:` URI at the path's natural size; `ImageView(fileUri, 40)` sized from it; a custom emoji's `file:`,
`data:` and relative sources. Against the code before, the one-slash URI loaded at 0 by 0 from
`<assets>/file:/<assets>/...`, the ImageView stayed 0 wide and the emoji's source was mangled (three of its three cases
that the old code compiles). QtFileAddressSpec (both editions): five forms, a space escaped among them, each loading at
the path's natural size, through `Platform.loadImage` and `Image.apply`; against the code before, its first form
(`file:/...`, one slash) loaded at 0 by 0 (the JVM edition, the layer the same on both).

## A WebView on Qt, and the PDF viewer (2026-12-02)

Voidcraft's file viewer shows a PDF, a video or a sound by putting `Files.source(bytes, type)` into a `WebView`, which
works on the web; on Qt (0.1.79) a WebView was an empty box (`Platform.webViews()` false), so nothing showed.

- **A WebView's page is a web guest.** With everyui-qt-web a WebView is made as an embed's guest is (everyui_qt_web.cpp:
  a QWebEngineView in the node under raster, a WebEngineView item under quick, made as the node is first shown), but
  it loads the address the app gives it (`eui_web_page`, `eui_web_go`) rather than a site of the module's own, and
  takes the embeds' input, focus, airspace and stacking as they are (`euiEmbed`). `QtWebPage` is its Scala side, found
  through the same `WebGuests` as the guests (`WebGuest.page`); without the module `webViews()` stays false.
- **The PDF viewer is on.** Qt WebEngine shows a PDF only with `PdfViewerEnabled` and `PluginsEnabled` set; without
  them a PDF loads as nothing. Both are set for every guest under both renderers (the QML component's
  `settings.pdfViewerEnabled`, `pluginsEnabled`). The address needs nothing more: `Files.source` writes a file of the
  app's own named with the type's extension (`.pdf`, `.webm`, `.wav`), and Chromium opens a top-level `file://` PDF in
  its viewer and a video or a sound in its player. A `data:` address would not do (Chromium shows no PDF at the top of
  a page from one), and no scheme of EveryUI's own is needed. Qt WebEngine's codecs are the open ones (the bundle's
  is built without proprietary codecs): WebM and Ogg play, H.264 and AAC do not.
- **Its bridge, unforgeable.** The page's script (`QtWebPage.script`) runs at the start of each top document only
  (`runsOnSubFrames` false; QML's `runOnSubframes`): it lends `<bridge>.postMessage`, hands on what the page posts to
  itself (`WebViewParent`) and what a frame posts to it (`hearFrames`, with the frame's origin), and speaks through the
  console with a random mark (`told`) that no frame's console can know. A reply to `ask` comes back through the bridge
  and is told apart in the page (`session\nid\nreply`). Plain console words are not logged: a page of the web says a
  great deal.
- **Its sandbox, agent, ground and downloads.** As Android's: script, storage, forms (refused in
  `acceptNavigationRequest`, or by QML's `navigationRequested`), popups (a new window replaces the page, as
  `createWindow` answering the page itself) and file access by Qt WebEngine's settings. `agent` is a profile's in Qt
  WebEngine, so each agent has a profile of its own, shared by every page of it (a page made again with the new
  profile under raster; the item's `profile` set under quick). Not drawn clear, the page is on black; clear, it is the
  colour it sits on under raster (raster never lets a page be seen through: its picture would cover the overlays) and
  transparent under quick. A download goes into a folder of the program's own and is handed to `onDownload`, whose
  `save()` moves it where the person chooses once it is all in; under quick the download request's class is private
  before Qt 6.5, so the item's QML hears it (`Connections` on its profile) and hands it on.
- **Checked by pixels.** QtWebFileSpec runs `--demo=webfile` (the Qt example's own: bytes through `Files.source` into a
  WebView) under both renderers in both editions, and finds the sample PDF's first page drawn by the viewer, its red
  square at the window's point where the viewer puts it, then a WebM's colour bars in the player and a WAV's controls;
  QtWalk's `shows:x:y:rrggbb` waits for a colour on the screen (`eui_test_screen_pixel`), as an engine drawing on its
  own tells nothing as it draws. The players are muted (`--mute-audio`, and no sound server to reach).

## A WebView on Qt, the rest of its contract (2026-12-02)

What 205c9ef4 left of the contract the web's and Android's WebView keep, for Voidcraft's web tabs, HTML files, emails'
bodies, dashboards and the pages a terminal opens "In Voidcraft":

- **A profile of the app's own.** A page loaded in Qt WebEngine's default profile, which the embeds (Monaco, the
  terminal) load in too, and which keeps nothing on disk. It now loads in a named profile, `pages`, kept where Qt
  WebEngine keeps one (`QtWebEngine/pages` under the app's data, `QStandardPaths::AppDataLocation`, so the app's own
  name), cookies and storage from one run to the next as a browser's, and nothing shared with the embeds. An `agent`
  has a profile of its own beside it (`pages-<the agent's SHA-1, 16 hex>`), as Qt WebEngine says who is asking for a
  profile, not a page (`storageFor`, `profileFor`, `quickProfileFor`).
- **Where a page goes.** Unsandboxed it goes where a browser's tab goes, and a new window replaces it (as Android's).
  Sandboxed, as Android's `SandboxClient` and iOS's: to a page (`http:`, `https:`, `data:`, `blob:`, `about:`) or back
  to the address the app gave it, and nowhere that would hand the machine something else, a scheme of another
  program's or another file (`pageAllowed`, in `acceptNavigationRequest` under raster and QML's `navigationRequested`
  under quick, frames included). Its new windows as before: none without "allow-popups", in its place with it. The
  page still keeps its address's origin, as on Android and iOS (the web's iframe alone gives it `null`).
- **Every source.** An address as it is (`https:`, `http:`, `file:`, `data:`, `Files.source`'s file); a site-absolute
  path the app's own file under its assets where it has one, else its server's (`Platform.address`, as an ImageView's);
  a bare path the app's own file under its assets, as on iOS (`QtWebPage.resolved`).
- **What plays.** `Platform.canPlay(type, PlayIn.WebView)` is Qt WebEngine's own answer (`eui_web_plays`): a page of
  the module's own in a profile kept in memory, never shown, asked `canPlayType` of an audio and a video element once,
  for every container and codec a page commonly gives (`probeStart`: twenty containers, each alone and with each of
  twenty codecs), its answers kept in a table and the page let go. A question is answered from the table, a type with
  codecs by its container's answer and each codec's in it (a codec by itself, or else by its family: any `avc1` as
  `avc1.42E01E`), and never waits: the page is asked as the engine is started ahead of the first guest, half a second after
  the first window's first paint (`eui_web_warm`; where the app said it would tell, once its first content is drawn:
  "The engine waits for the first content"), or at the first question, and until its answers come (about a second) a question is answered from what every
  Chromium plays (WebM with VP8, VP9, AV1, Opus or Vorbis; Ogg with Opus, Vorbis or FLAC; MP3, FLAC, WAV), nothing of
  MP4's, H.264's, H.265's or AAC's. Before 2026-12-02 it asked once a type in an event loop of its own, up to fifteen
  seconds, the engine started for it: a nested loop, which could run anything that was waiting inside the asking. Qt's binaries, and so the bundle, are built without the codecs a licence is owed for,
  a distribution's (Arch's) often with them, so the build is asked rather than a list kept. `PlayIn.VideoView` is Qt
  Multimedia's FFmpeg (`eui_media_plays`): its reader of the container and a decoder of the codecs such a file is made
  with (an MP4 needs H.264, H.265 or AV1, an M4A AAC), asked of the very FFmpeg the players use, its functions found at
  run time through Qt's plugin (`Decoding`). Not QMediaFormat's decodable formats, which it was until 0.1.107: Qt's
  FFmpeg backend lists what the build can encode as what it can decode (qffmpegmediaformatinfo.cpp), and the FFmpeg in
  Qt's binaries has no encoder of MP3, Vorbis, Opus or Theora and only NVENC's and VA-API's of H.264, H.265, VP8, VP9 and
  AV1, so MP3 and Ogg were told no, and MP4 and WebM by the machine's card. It still answers under GStreamer. QtCanPlaySpec
  plays a file of each kind beside the answer. A WebView given a sound or a video its engine cannot play (shared, every backend: its type by
  `Files.typeOf`, a `Files.source`'s as given, a `data:` address's own, else its extension) does not load it, which in
  Qt WebEngine would download it: `problem` is `WebProblem.CannotPlay(type)` and the view shows the words ("This can't
  be played here.") on the theme's ground, a page of its own.
- **Read by a reader.** The page is a web document under the WebView's box, as an embed's is (the same view).
- **Its focus (0.1.126).** `EUI_WEB_FOCUS`, told of a page as of an embed's guest, is `WebView.focusedPage`
  (QtWebFocusedSpec); the web looks at `activeElement` as the focus may have moved (`FrameFocus`), never on a timer.
  Given by the app (`WebView.focusPage`, 0.1.140) by `eui_web_focus`, as an embed's, a sandboxed page's frame focused in
  its host each time; the waiting (for the view to show and its page to load) is the shared WebView's.
- Checked: QtWebViewSpec (both editions, both renderers; pages served on 127.0.0.1 by a server of the spec's own and
  by `openssl s_server` with a certificate made for the run, taken with `--ignore-certificate-errors` for the spec's
  app alone): each kind of source, `run`, the profile kept across two runs, the new window and its refusal, a sandboxed
  page sent to another page and kept from another file, `canPlay` and an MP4 said or played as the engine plays it, and
  the page's button and heading read over AT-SPI. WebViewProblemSpec (desktop): `Files.typeOf`, `canPlay`'s list there,
  and the problem said and shown in place of the address.

## Calls on Qt: LiveKit's client in a page of its own (2026-12-02)

Voidcraft's desktop audit: on Qt `CallAccess` answered `CallEngine.Unavailable`, so no huddle, meeting or voice channel
could be joined from the desktop app. With everyui-qt-web a call now runs as on the web, behind the same contract
(`CallAccess`, `CallEngine`, `CallRoom`, `PreviewMedia`), on both editions and both renderers.

- **The web's engine, in a page never shown.** LiveKit's browser client (the same livekit-client 2.23.0 the web ships,
  project/LiveKitAssets.scala staging it in everyui-qt-web under `everyui-qt-web/call/`) runs in `call.html`, served
  from the app's resources under the embeds' scheme (`everyui-embed://everyui-call/`, a secure context, so
  getUserMedia and WebRTC are there), in a profile of its own kept off the record (`eui_web_call`). Under raster its
  page has a QWebEngineView, hidden in the first window (a page with no view opens pages that are never drawn); under
  quick it is a WebEngineView item in the first window's scene, clear, under all, of no size. Either way it is told it
  is visible: a page Chromium thinks hidden runs its timers once a second (its meters, LiveKit's pings).
- **Driven as the web's is driven.** call.js is LiveKitRoom, LiveKitPreview and CallAccess (the web's Scala.js) written
  once more as the page's own script: the program's asks come in as JSON (`everyuiCall.go`, `eui_web_call_run`), what
  comes of them goes out on the console after a mark (EUI_WEB_CALL), each to what asked by its id (`QtCalls.listen`).
  `QtCallRoom` and `QtCallPreview` are thin: ids, JSON, and the feed told what the page says. The settings
  (`CallChoices`), the preview's tracks taken over by the room, the camera sent again at another quality, the
  microphone's processing changed in place, devices switched, the speaker chosen (`setSinkId`), the meters: all as on
  the web. The adaptive stream is the page's own (LiveKit's watches elements of its own document, and the pictures are
  in other documents): a remote picture is received only while a box draws it, at the size the largest draws it.
- **Pictures are embeds.** A `CallVideo`'s or a `CameraPreview`'s box is a tile (`eui_web_tile`): once its node is
  shown the call's page opens a page of its own origin for it (`window.open("tile.html#<node>")`), Qt WebEngine asks
  for a window (`newWindowRequested`, by that address), and the tile's view is made then in the node, as an embed's
  guest is (raster's QWebEngineView, quick's WebEngineView item, `openIn`), so EveryUI's overlays draw over it. The
  page draws the track in a `<video>` of the tile's document from the call's realm (`srcObject`; same origin, same
  process), and a track opened again (another camera, another size) is drawn again. A tile takes no pointer and no
  focus (a click on a call's tile is the app's). Opened before its node was shown, a raster tile was never drawn, hence
  the wait for the node (`tileShown`, EUI_WEB_CALL 5). A raster tile is painted again at the screen's pace (33 ms) while
  shown: a page's new frame reached the window only with a paint of the app's own, so a picture froze whenever the app
  was still.
- **A frame tick no longer eats a paint.** The raster window's frame clock took an update request that came while a
  frame was asked for as the tick alone (`Ticks`), leaving the window unpainted: on X11 an update request comes only
  for a paint, so a web view's picture moving beside a motion was never put up. The tick now runs and the request goes
  on to paint (everyui_qt.cpp).
- **EveryUI asks, not a browser.** Qt WebEngine asks its embedder for the microphone and the camera
  (`permissionRequested`, Qt 6.8 on; `featurePermissionRequested` before, QML's under quick) and for the screen to
  share (`desktopMediaRequested`, 6.7 on, its screens' and windows' lists). These go to the program (EUI_WEB_CALL 2
  and 3) and to `CallPrompts`: the app's own answer where it set one, else EveryUI's dialog (`QtCallPrompt`: Allow /
  Don't allow, Allow the default with the focus, which Return presses, and Don't allow the cancel, which Escape
  presses; a picker of screens and windows, Cancel with the focus and pressed by Escape). A let is kept on the
  device; a refusal holds for the run, and whatever the engine then calls the failure (an abort, a device it could not
  read, by version) the program says `MediaRefusal.ByPerson`, as a browser's refusal is. Before 6.7 Qt WebEngine has no
  picker's lists: the screen alone is offered. A screen's permission is the picker's choice and is let.
- **The devices named as they are opened.** Chromium lists the devices without ids or labels until the page has been
  let one, and a let kept on the device is told to `MediaDevices` as the app starts (`QtCalls.watch`), before the page
  has been let anything: the list read then was empty, and since the access was already Granted it was never read
  again, so Voidcraft's pre-join step said "Microphone: none found. Camera: none found." beside the fake camera's live
  picture. `MediaDevices` now lists them again each time a device opens, and lists the device a preview's track opened
  by the id and label the track gives (`PreviewFeed.opened`; call.js's `opened` carries them), where the platform lists
  none of its kind; one taken out is dropped. The web shared the logic but was not seen to fail (its first grant was a
  change, and listed them again): its check runs the same three cases. QtCallDevicesSpec (both editions, both
  renderers: let by the app, the let kept and nothing asked, refused) and the web's CallDevicesCheck
  (`callPage/callCheck`, headless Chrome's fake devices: let at the prompt, let before the page opened, refused).
- **Screen sharing.** On X11 Chromium captures the screen or the window chosen. On Wayland (Chromium sees
  XDG_SESSION_TYPE=wayland and WAYLAND_DISPLAY) it captures through the desktop portal's ScreenCast and PipeWire: Qt's
  list holds one entry, and the portal's own dialog chooses what is shared. Either way the call's page has
  `ScreenCaptureEnabled` on: off, as Qt WebEngine has it by default, every getDisplayMedia fails with "Invalid state".
- **Checked against a LiveKit of the spec's own.** `LocalLiveKit` runs livekit-server on the loopback alone (its
  binary, else its image in podman; ICE on `lo`, its STUN its own UDP port, so nothing leaves the machine), tokens
  signed in plain Scala (`LiveKitToken`, as Scala Native has no javax.crypto); the app runs on an X display of the
  spec's own in an environment built from nothing (`QtOnDisplay`'s `scratch`): Chromium's fake camera and microphone,
  `--mute-audio`, no sound server, no bus but the spec's, `--allow-loopback-in-peer-connection`. QtCallSpec (the
  example's `--demo=call`, Ada and Ben in one app): the preview, joining from it, both published and received (both
  pictures found by their pixels), someone speaking, mute and unmute as Ben hears it, a screen shared, leaving; then a
  refusal at EveryUI's dialog, the room joined all the same, the microphone turned on refused without asking again, and
  the picker cancelled. QtCallScreenSpec shares through a Wayland desktop of the spec's own (`ScreenCastStage`: a bus
  that starts no service, a PipeWire of its own fed GStreamer's SMPTE bars, a fake portal in C on sd-bus,
  everyui-fake-screencast.c, its Responses sent to the caller alone as the portal sends them, Chromium listening with
  no match rule) and finds the bars in Ben's view of Ada's screen.
- **JavaFX: not given calls.** JavaFX's WebView is WebKit without WebRTC or getUserMedia, so LiveKit's client cannot
  run in it, and there is no maintained WebRTC for the JVM to put LiveKit's Java client on (LiveKit's own is Android's).
  A JavaFX app would have to start Qt WebEngine or a browser beside itself; the desktop direction (Voidcraft: a web
  app with a native half) does not need it, so JavaFX keeps `CallEngine.Unavailable`.

## A dialog's default button: Return and Escape (2026-12-03)

Voidcraft, on Qt: Return on EveryUI's ask for the camera and microphone only closed it. `QtCallPrompt` put its
`Dialog` up with the focus on Don't allow (the safe side), Return clicked what had the focus, so it refused; and
`Dialog` had no default to press, while Escape closed it without answering the page's request at all. `DialogPanel`
already had a default action (with the focus as it opened); neither took Return anywhere but on the button itself.

- **One default button, drawn as the primary.** `Dialog.button(name, action, default, cancel)` makes a button that
  closes the dialog and then acts; the default is `ButtonStyle.Filled` and `defaultButton`, the cancel `cancelButton`;
  `open()` focuses the default, else the cancel, else the first. A `DialogPanel`'s default is its `DialogAction` with
  `default` (accent-drawn, as before).
- **Return presses it** (`DialogDefault`, asked by the focus layer after the focused component's own keys, fields that
  type Return and the screen's hooks, before Enter's click): with the focus in the dialog on nothing at all (a click on
  its words lets the focus go on the web), on the dialog, on what only scrolls (a `TextScroll` of its words), or on the
  default itself. Return on another of its buttons, a box ticked or a field still presses that, as Qt's own dialogs do
  (an auto-default button with the focus) and as OK does on a remote, where the focus is always on something and must
  be able to choose Don't allow; macOS's "Return is always the default" would take that choice away from a remote.
- **Escape, Back and a click outside are the cancel**: a `Dialog`'s cancel is pressed as it is put down (not when its
  own button or `close` took it down); a `DialogPanel`'s answer was already the one that changes nothing.
- EveryUI's own: `QtCallPrompt`'s ask (Allow the default, Don't allow the cancel) and its screen picker (Cancel the
  cancel, no default), `QtWebAuth`'s PIN (OK) and failure (Retry, else Close) dialogs; the `DialogPanel`s (`Dialogs`,
  `DateDialog`, `ColorDialog`, `CallSettings`, `TimeLimit`) each had a default. Checked by DialogDefaultSpec (JavaFX),
  QtCallPromptSpec (both editions, both renderers: Return lets the devices, Escape refuses them) and the web's
  DialogReturnCheck (`callPage/callCheck`).

## An iPhone's own text fields (2026-12-03)

NaboTV, at Matt's request: on an iPhone the app showed its remote's on-screen keyboard (a grid typed on with a finger),
since `Platform.nativeInput()` was false on every Apple device and `DeviceField` falls back to the TV's keyboard where
there is no field of its own. The proper fix is the platform's own field, typed in where it is, as on Android and the
web; no dialog (`uiEditText`, an Apple TV's way) on a phone.

- **`nativeInput` is `!tv()`.** One emitted app serves the Apple TV, the iPhone and the iPad, so the backend asks the
  idiom as it runs: on an Apple TV `Nodes.input` and `Nodes.textArea` are still a label and the fields ask the
  platform's keyboard (`editField`), and the field functions below are never asked of one; elsewhere they are a
  `FieldBox` (swift/runtime/UniversalRuntime.swift, `#if os(iOS)`, with stubs on tvOS so the same Swift compiles
  there): a plain view EveryUI places and sizes, holding a `UITextField` (`FieldLine`) or, for a box of lines, a
  `UITextView` (`FieldLines`) filling it, with no edge, ground, inset or line padding of its own. `RenderNode` knows
  it is one (`field`): it is as big as the app makes it, and every field method of the seam goes to it (`uiField*`
  facades); the label functions (words, face, size, colour, italic, letter spacing, alignment and direction, width,
  VoiceOver's label and hint) take a field too, so `InputView`'s styling is unchanged.
- **How a box looks is one object a view, `Look`** (swift/runtime/LooksRuntime.swift), made as something of it is first
  set. A setter writes what was asked and says so (`changed`); `apply` runs once in the view's next layout, however many
  were set, and gives it all to layers that are kept and changed, never made for a call. They ease nothing
  (`StillLayers`). A view's own ground is under every layer in it, so a solid one is drawn again over the shadows, and
  over a clear one each shadow has the box cut out of it, as CSS draws it. UIKit cuts a view's shadow with its children,
  so a view with both gets one view inside it that holds and cuts them (`inner`; a picture's is `face`).
- **One thread at a time runs the program, and what is put off has a thread of its own** (swift/runtime/WorkRuntime.swift,
  2027-01-01). Two at once was looked at and not done: every object made is linked into one list and counted, each name
  and shape may be added to a table, `ga` is written with no lock and no check (`@exclusivity(unchecked)`), and the
  collector walks all of it. A lock on each would cost what taking the checks off won; a second heap with copies between
  would change what a closure shares. So there is a baton. The main thread has it from its run loop's waking to its going
  to sleep (`QuietTurn`, after Core Animation has committed), which is every way into the program there is, so no way in
  takes it for itself; the worker has it between, and gives it up at a safe point (`rtSafe`) once it is wanted.
  - **Why that is sound.** The main thread takes the baton and gives it back with none of the program on its stack, so its
    turn begins and ends inside the one call the worker makes at a safe point. To the worker's code, compiled or the
    runtime's, it is a call that may do anything, which is what calling any closure of the program's is already; to the
    main thread's it is nothing at all. The lock is the barrier between the two processors' memories. The thread sanitizer
    finds one race in it, the flag `wanted`, which is meant.
  - **Where.** SwiftSafePoints writes them, last of the passes over the emitted Swift: each turn of a loop, each closure,
    and each function that calls by a slot or is in a ring of calls, outside its loops. The runtime has its own in the
    loops over nothing of the program's: a sort's comparison, a JSON document, a text's matches. None is inside a hash
    table's equality (`rtEq`, `rtHash`), which the table calls while it is being changed.
  - **What a turn in between can tell from a call** is the thread, and is looked after: `ThreadLocal` has a value for each
    (reactify's evaluations and propagations under way, its transaction, a window's reaction, rest on it), the names a
    regex's `case` binds are kept for each, `Platform.onDrawingThread` answers truly, and a `synchronized` block, a lazy
    val, an object's val and `computeIfAbsent` are noted as the worker's while it is in one (`rtEnter`): an object's val
    is marked begun before it has a value, so the main thread would have read null. Where the main thread comes to the same
    one it waits, and the worker goes on meanwhile. It notes none of its own, as it is never stopped in one.
  - **UIKit** is called by way of `at_uiSetText` and its like, which hand the call to the main thread's next waking and wait.
    Android's `Hop` queues it and goes on; here it answers, so a size read there is right. A view is held by an `RtView`,
    whose last letting go on the worker is done by the main thread.
  - **The collector** clears what its roots do not reach, and a Swift local is none of them: counts are not looked at. So
    with work under way it would clear what the work holds. It waits until none is (`Baton.busy`), and has a turn between
    two pieces. Counting an object's holders against those the walk finds would let it run during one; it would have to count
    an array's shared storage and a dictionary's too, and was not thought worth it.
  - **What it costs.** A safe point is a load and a branch, and a call to them where swiftc is not given the whole module.
    On an M1 Pro, `swiftc -O` as apps are built: a loop of eight queens that does next to nothing else 6% (none with
    `-wmo`), many small objects made and dropped none, reactify's suite 3%; on the Apple TV's simulator a `Var` changed 1%
    to 5%, a reaction attached a second time, which is mostly `synchronized` blocks, 50 ns; 200 rows built 2%. The main
    thread waits for the baton 0.5 ms at the most while a long document is parsed, and 0.1 ms most often (`waited=` in the
    console's line of each second); on a Mac busy with much else it was once 94 ms, the worker having lost its processor
    with the baton in its hand.
- **VLC plays, and AVPlayer where VLC cannot** (swift/runtime/PlayRuntime.swift). A node's player stays one `MediaView`:
  it hands its playing to a `PlayDeck` (an AVPlayer) for a silent loop, a sound listened to, or a corner of the screen,
  and every function of the seam asks whichever plays. AVPlayer is not the first choice for the rest, as it lacks MKV,
  sidecars, libass and the listening aids, and it never has what is on a pinned origin: that is the relay's. The corner
  is a hand-over each way: AVPlayer opens the video behind VLC's picture and takes over once the system offers the
  corner, and VLC opens it again under AVPlayer's last picture on the way back. What fails to open in AVPlayer is VLC's.
- **A selection is EveryUI's own, over labels that stay labels** (swift/runtime/WordsRuntime.swift), as the desktop's
  `TextSelection` is. UIKit's own (`UITextInteraction`, a `UITextView`) is of one view, takes that view's touches from
  the app (`uiTouch`: a scroll, a click, a menu asked for) and would have every paragraph another kind of view, measured
  another way. So a label is laid out a second time by TextKit only where something asks where its letters are
  (`Letters`, kept until the words or the box change, its height held against the label's own), the light is drawn under
  the letters by the label, the handles are in the labels they stand at, and `uiTouch` hands a touch over while it makes
  a selection or moves one. A label never asked pays for two checks as it is drawn.
- **A scroll on an iPhone is still the program's.** ScrollContainer and VirtualList move their content there as on
  Android, rather than UIScrollView: the rows a list makes, what is culled and what a fade follows all hang on `offset`.
  What UIKit's would do besides is added round it. Past an end the content is drawn further by `Stretch` (a rubber band and
  a spring of UIScrollView's numbers), which is no part of `offset`, and is made only where `Stretch.on` says the platform's
  scrolls give. The thin mark is a layer the runtime draws from what `setScrolled` tells it. UIKit tells a touch to the one
  view it went down on, so `Gliding` tells the runtime which scrolls a flick still carries, for a finger on a button in one
  to stop it. Trackpad turns, VoiceOver's pages and the status bar's tap all reach a scroll as a wheel's turn.
- **Android's model, not UIKit's.** The field's touches are its own only while it has the keyboard (`focus`), as
  `FieldView`'s are: until then a tap or a drag on it reaches the root's controller and the app (`uiTouch`), so the
  component round it starts editing it (`TextInput`, `TextArea`, DeviceField's stop) and a scroll it is in takes a drag
  that starts on it. Taking the keyboard is `onInputFocus`, giving it up `onInputDone` (the web's blur; Android's Back
  is the keyboard put away); the root's controller is made the first responder again as it goes, for a hardware
  keyboard's presses.
- **Return.** Where the app hears the field's action (`onInputAction`: DeviceField, NaboTV's search and sign-in steps),
  Return is `onInputDone` and then the action, Android's `acting`, which those screens were made against (TextPrompt's
  Next begins the next field: an Enter heard too would press the stop and begin this one again). Where it does not,
  Return is Enter pressed and let go through the app's key hook, as a keyboard's Return is on the web, so a
  `TextInput`'s `input.submit` runs (its typing ended first, with the keyboard on the screen); a hardware keyboard's
  Return in a field of one line is not passed to the hook as well (`fieldTakesReturn`), which would submit twice. A box
  of lines keeps Return as a line break, and an input method composing words takes Return to finish them before the
  field is asked. Since 0.1.81 this is every platform's rule (`everyui.text.ReturnKey`, CONSUMING.md "Return in a field
  of one line"): Android's action key, which had only ended the typing, is Enter to the app as Return is here; the
  keyboard on the screen is put away after where the field still has it and the app left Enter to it, on Android, here
  and in a phone's browser alike; `"send"` keeps it up; and a `TextInput`'s `action` of `"next"` moves the focus on to
  the next field, which takes the keyboard, rather than submitting.
- **Marked text.** Each edit is told with the field's words as UIKit has them, an input method's marked words in them
  (as the web's `input` and Android's `Editable` have them); words the app sets that are already the field's are not
  set again while words are marked, which would end the composition. The drive's `mark` and `unmark` compose words in
  the field the keyboard is in, XCTest having no input method to type with.
- **What a field asks for** is UIKit's traits from the same token `setAutofill` gives every backend: its
  `textContentType` (`uiContentType`, the dialog's already), its keyboard (as the dialog chose it, `numeric` the number
  pad whatever the token), a password's `isSecureTextEntry`, and capitals and corrections as Android's `prose` and its
  exceptions have them, no smart punctuation where it is held literal. The return key is `action`'s. No new shared
  option was needed: `secure`, `multiline`, `autofill`, `numeric`, `literal` and `action` already said all of it.
- **The keyboard over the app.** `keyboardWillChangeFrame` and `keyboardWillHide` give how much of the root the docked
  keyboard covers (`FieldKeyboard`, watched from the first field made; a floating one covers nothing); `screenHeight`
  is the root less it and `onResize` is told, as Android's insets do, so the app is laid out above the keyboard and a
  `ScrollContainer` brings the field being typed in back into sight (its height shrinking, `reveal`). The caret's
  reveal after each edit (`InputView.showCaret`, 4782cae5) reads a box of lines' caret from the `UITextView`
  (`caretRect`, its words scrolled to it first with `scrollRangeToVisible`), and a growing `TextArea` is as tall as the
  `UITextView` lays its lines out (`onWordsHeight`, as Qt's).
- **Pasting.** `FieldLine` and `FieldLines` override `paste(_:)`: the pasteboard's pictures to `pastedFiles` where the
  field takes them (Paste offered for a pasteboard of pictures alone then), its words to `pasted`, landing as they are
  (UIKit's own paste), not at all, or as other words through `replace(_:withText:)`, on UIKit's undo.
- **VoiceOver** reads the `UITextField` or `UITextView` itself, named and hinted by `uiAccess` and focused by
  `uiReaderFocus`, so it is read as a text field with its words as its value.

Not done here: a box of lines does not scroll sideways (`TextArea.code` wraps its long lines), and a field's line height
(`setLineHeight`) and tab stops are its face's. Checked by `tvos/iosInputCheck` (below, under "Build / ops notes");
an Apple TV's fields staying the platform keyboard's by `tvos/macCheck`'s demo=fields, and `roku/demoCheck`'s.

## A rich editor on an iPhone and an iPad (2026-12-31)

The surface `RichTextEditor` asks of a platform (`Nodes.richEditor`, the web's `WebRichEditor`), on a `UITextView`:
`WritingBox` in swift/runtime/RichRuntime.swift, lent by `AppleRichEditor`.

- **An edit lands, and is then said.** The web stops every change before it lands (`beforeinput`) and draws the model's
  answer. A UIKit keyboard whose every edit is refused and made again behind it loses its corrections, its predictions and
  a Korean syllable half typed, so what it types lands, what changed is read off the view (`settle`) and said as the same
  `RichInput`, and the document drawn again over it: where the characters are then what the model makes of them, which is
  nearly always, only their looks are set. What the model answers in its own way is stopped as on the web: Return, a
  deletion at a block's start or across blocks, a paste. Marked text is never touched, and is said whole as it ends.
- **One character a character.** The view holds the document's UTF-16 units, blocks joined by "\n", a break inside a
  block U+2028 and a picture U+FFFC, so a place is a block's start and an offset (`WritingPage`). The one extra is a
  zero-width space on a last empty line, which gives that line its block's height and indent; the caret is kept before it
  and it is never said.
- **TextKit 1**, chosen by giving the view a layout manager of its own: iOS 15 has it whole, and where a line is can be
  asked of it. Markers, bars and code's grounds are drawn by a view under the words, as large as what shows.
- **Told only what changed** (`RichChange`, shared and tested on the JVM): a key typed sends one block.

## PdfView: one component, each platform's renderer (2026-12-02)

`everyui.media.PdfView` shows a PDF on every platform. The layout is EveryUI's own, in shared code: the pages one under
another in a box of its own that it scrolls itself (an offset it clamps, the wheel's both axes, a finger's drag, the
keys), each a white `PdfPageSlot` holding an `ImageView` of the page and the selection's marks; a fit to the width or the
page, or a zoom, is units to a point (a zoom of 1 is a browser's 100%, 4/3 of a unit a point). Only the pages within a
view's height of the view are drawn, and each at `scale × Platform.pixelRatio()` pixels a point, so it is sharp at any
zoom and on any screen; a zoom or a scroll redraws once it has rested 0.12 s, the old picture stretched until the new
one comes, and a page two views away lets its picture go.

What each platform lends is small (`everyui.render.PdfAccess`, an object in each backend as `FileAccess` is, and
`PdfDocument`): open bytes (or say why not: `PdfProblem`), a page's size in points, a page drawn at a scale as a
picture's address (released when the slot is done with it), and a page's words with their boxes in points. Selection,
copying, paging and zoom are shared. So the platforms differ only in their renderers:

- **Web: pdf.js**, bundled (project/PdfJsAssets.scala: npm's `pdfjs-dist`, its integrity checked, as hls.js's is) and
  loaded only as the first PDF opens (`PdfJs`, through `PageScript` as an ES module: `load.mjs` imports pdf.js and
  puts it on `window.everyuiPdfjs`), its worker and data beside it. A page is drawn into a canvas, handed on as a PNG's
  object URL; its words come from `getTextContent`, the text layer's data, each run split at its spaces by its share of
  the run's width. No DOM text layer: the selection is the shared one, as everywhere.
- **Qt: Qt PDF**, in everyui-qt-media (beside the players, so a tray or a form maps none of it), in a library of its own
  (`libeveryui_qt_pdf.so`, everyui_qt_pdf.cpp) loaded by name as the first PdfView is given a source: on Scala Native
  embedded in the binary and opened from memory as the web guests' library is (everyui_qt_pdf_load.cpp answers
  `eui_pdf_*` until it is open, as nothing open), on the JVM a library beside the media one. It once was the media
  library's, which then needed Qt PDF, so a machine without it (Voidcraft's users') loaded no players either; now the
  build reads the binary's and each library's ELF `NEEDED` (`QtNeeded`, sbt-support's `Elf`) and fails where Qt PDF, or
  WebEngine, is needed directly. QtPdfLazySpec runs the example with Qt PDF hidden from the loader: its players load and
  play, a PdfView says it has no renderer. `QPdfPageRenderer`
  draws on its own threads; the picture goes straight into the layer's pictures (`keepPicture`, a QImage, no PNG) under
  a name `everyui-pdf:<doc>/<n>` that `Pictures` finds there, so raster's picture node and the quick renderer's texture
  both draw it as any picture. Words are `QPdfDocument::getAllText` split at spaces, each word's box from
  `getSelectionAtIndex`. It builds on Qt 6.4 (the floor, `qt6-pdf-dev` in its image, now `24.04-pdf`) and on the
  bundle's Qt (`qtpdf`, an extension repository of its own, as Qt WebEngine's is: QtSdk's extensions).
- **JavaFX: Apache PDFBox** 3.0.8: Apache-2.0 like EveryUI, pure Java, so nothing native is added to an app's
  distribution and it runs wherever the JVM does (the alternatives: pdf.js in JavaFX's WebView, which a PdfView would
  then be a page of, losing the shared layout; MuPDF, AGPL; PDFium through a binding, a native library per platform).
  A document has a thread of its own (PDFBox is not to be used from two at once); a page is a `BufferedImage` written
  as a PNG source; words from `PDFTextStripper` with each letter's place.
- **Android: PdfRenderer**, a page a bitmap on white (PdfRenderer draws on nothing). It reads no words before Android
  15, and since then only as runs with their lines' boxes, so no selection there.
- **Apple TV: PDFKit**, which the tvOS SDK has (checked against the tvOS 26.2 SDK on the Mac: PDFKit.framework with
  tvOS targets, typechecking at tvOS 15). Weakly linked (`@_weakLinked import`, and `-weak_framework` in
  tools/tvos-run.sh), so a tvOS without it starts and says `NoRenderer`. A page drawn with `PDFPage.draw` into a
  UIGraphicsImageRenderer on white, written as a PNG file whose `file:` address a picture shows; words from
  `PDFPage.string` and each word's `selection(for:)` bounds.
- **Roku: none**, said as such.

A problem is said in the view with what it offers: open elsewhere (`Files.source` and `Platform.openUrl`, where a
file opens in another app: the web, Qt and the JavaFX desktop) and save (`Files.save`, where the platform saves).

## A guest seen through under raster (2026-12-17, Voidcraft's request)

Voidcraft's terminal sits on a theme ground of a surface at 70% over the app's picture or video. It shows through on
the web, JavaFX, Android and Qt Quick; under raster it was opaque, as the airspace fix (0.1.79) gave every page the
colour of the boxes under it (`backdrop`, ancestors alone, so a picture beside them in the tree never counted).

How Qt composes a raster window with a web view (qtbase's QBackingStoreDefaultCompositor, QWidgetPrivate::drawWidget,
Qt WebEngine's WebEngineQuickWidget::SetClearColor), read for this:

- the render target is cleared to black (transparent only for a translucent top level);
- each texture widget not stacked on top is drawn with **no blending**, then the store over them with premultiplied
  blending, the texture widget having punched a transparent hole in the store as it was drawn;
- each texture widget with `WA_AlwaysStackOnTop` is drawn last, blended, and punches no hole;
- Qt WebEngine sets `WA_AlwaysStackOnTop` (and the QQuickWidget's clear colour) from the page's background: on where it
  has alpha.

So a clear page under a hole shows black, not what is behind; only on top is it blended with the window's pixels, and on
top it covers every overlay. No arithmetic in the hole gets both (the texture under it is drawn unblended, so the store
there can only add to it, never lie beneath it). What is done instead (everyui_qt_web.cpp, `seeThrough`):

- **Who asks.** A WebView drawn `clear` (since 0.1.107); an embed whose own box's ground is set and has alpha (a terminal on a translucent theme; an embed
  with no ground set keeps the colour, so `MonacoEditor(transparent = true)` asks by setting `backgroundColor` to
  `Color.Clear`). Never a call's tile.
- **Its clear colour held (0.1.107).** Laid over the window, a clear WebView's page first showed its ground over a colour
  of its own (#4473e3 where the blend over the red box is #6558a6), and came right only once something had covered it
  and gone. The page's own ground was drawn twice. As a page's frame comes, Chromium takes the root's background for the
  view's (RenderWidgetHostViewBase: a content background goes before the one the app gave), and Qt WebEngine clears the
  picture's QQuickWidget to it (UpdateBackgroundColor, SetClearColor), so the page's 70% blue was blended over the same
  blue at 70%: 9% of the red showed, not 30%. Under quick the item clears nothing. `holdClear` hears the widget's
  window change its colour (QQuickWindow::colorChanged) and sets it back at once, before a frame is drawn, then its
  stacking, which Qt WebEngine sets by the colour it meant. An embed's guest is held too, whose page may lay a ground on
  its root as well. Chromium's own compositor is not reached so: a page that changes its root from an opaque ground to a
  translucent one after it has loaded is still blended over the opaque one.
- **Seen through while uncovered.** Its page's background clear, its picture's widget left on top (`under` keeps the
  attribute on the QQuickWidget), so it is blended over the store, which holds the window's pixels under it, the box's
  own translucent ground among them.
- **Opaque while covered.** Something of the app's drawn over the view (the embed's own later children, and the later
  siblings of each box it is in, up to the window, recursing into those that draw nothing themselves, `drawsItself`;
  a widget that is no node's taken to draw), or any box it is in drawn through its effect (offscreen, where its
  picture's grab would be drawn twice): the page goes back to the colour it sits on and under the store, as before.
- **When.** Settled before every repaint of its window (`Lift`, a filter on the top level's UpdateRequest, installed
  once a guest asks), so an overlay is over the guest from its first frame; and as the backdrop changes (`restyle`).
- **No black frame.** Going opaque, the QQuickWidget's picture is drawn again on the new clear colour a few ms after,
  in its own timer; a hole punched at once would show the target's black for a frame. The widget stays on top 50 ms
  more (`lifting`), so the overlay is late by that rather than the guest black.

An opaque guest is not touched: it never asks, and every path it takes is the old one. Specs: QtSeeThroughSpec (both
renderers: an embed at 70% over a red box blends with it, a clear WebView too under quick and on the colour it sits on
under raster, a page not clear on its black, a box over the clear WebView drawn over it and the page back as it was once
it goes), TerminalSeenThroughSpec (the API on the JavaFX desktop).
`WebView.seenThrough`, `Embed.seenThrough` and `Terminal.seenThrough` (with `whyNotSeenThrough`) say per platform
whether a translucent ground shows what is behind, through each backend's `Platform.webNotSeenThrough()` and
`embedNotSeenThrough()`.

## The app's own window as a picture (2026-12-26, NaboTV's request)

`Snapshot.window()` (`everyui.capture`) is the one way to take the app's window on every platform, and answers in its own
time since a browser can do no other. `Platform.screenshot()`, Android's alone before, stays for an app that wants it at
once, and now answers on every backend but the web and a Roku. `Platform.screenshots` says whether there is a picture to
be had at all, so it is true on the web, where only the first of the two gives it.

- **Never the screen.** Each backend draws the app's own content again (JavaFX's `snapshot`, Android's PixelCopy of its own
  window, UIKit's `drawHierarchy`, Qt's own window), so nothing asks the person or a compositor's portal, and no other app
  can be in it. That is also why the web does not use `getDisplayMedia`: it asks each time, offers the whole screen, and is
  missing on phones.
- **Qt takes what its renderer draws.** `eui_snapshot` drew raster's widgets under either renderer, which hold no web guest
  and no player under quick. The window at no more than the screen's scale is now `Surface::grab`; anything else is still the
  widgets, which draw sharp at any scale. The ABI is as it was.
- **WebKit draws an SVG before it is ready.** It says the copy has loaded while the pictures and faces written in it are
  still being decoded. Nothing tells when they are, so it is drawn until two draws agree.
- **UIKit says when it lacks something** (`drawHierarchy` false: a player's picture, a view in no window), but not what, and
  what it drew may be blank. The layers are drawn themselves then, which leaves out only what UIKit lacked.
- **A picked file on iOS is a copy.** The library lends its file only while it is handed over, so it is copied into the
  app's temporary directory, and `bytes` and `read` read the copy. `Files.release(preview)` does not delete it, as a file's
  bytes are read after its preview goes everywhere else (a composer's attachment once sent); the next launch does.

## A 3D view: a plan, not begun (2026-12-27)

Asked for by Matt, to be taken up at some point: a view of lit 3D models among an app's ordinary components, so that a
game such as Mysthaven Academy (a portrait puzzle game in Unity: glass flasks, brass pipes, animated creatures on 2D
screens) could be written with EveryUI. Nothing of it is written. It is for 3D in a screen, not for a game engine: no
physics, no editor, no open worlds.

**Where (ruling, 2026-12-27).** Only where the device is up to it. A Roku and an LG TV (webOS) have no 3D view, being
of too little power or ability; a Samsung TV (Tizen) is taken to be the same. An LG TV runs the web build, so this is
asked as the app runs, not as it is built: `SceneView.supported`, as `Microphone.supported` and the rest. Where it is
false nothing of the engine is loaded, and the app shows what it gave in its place (a picture, a film, a 2D drawing).

| Platform | 3D view |
|---|---|
| Android phones and tablets, iPhone, iPad, the web in a computer's or phone's browser | yes |
| The desktop on Qt (Linux) | yes |
| Android TV | where `Quality` does not find the device slow; to be measured on real boxes |
| The desktop on JavaFX | open: no way yet to show the engine's picture in it without a copy each frame |
| Apple TV | open: not among the platforms the engine names |
| Roku, LG (webOS), Samsung (Tizen) | no |

**On what: Filament** (github.com/google/filament, looked at in its 1.82.0 of 2026-12-14). Lighting, glass, bloom,
shadows, glTF models with skinned animation, and custom materials; over Vulkan and OpenGL on Android and Linux, Metal
on iOS, WebGL 2 in a browser. On Android its library is 5.3 MB and its glTF loader 6.7 MB, as published for every
processor type together.

- *Not libGDX*: it is Java, and an EveryUI app is Swift on an iPhone and JavaScript on the web, so it could be used on
  Android and the JVM desktops alone.
- *Not Vulkan ourselves*: a browser has none and Apple's platforms want a translation, and the renderer over it
  (light, shadow, materials, models, animation) is the work, not the calls to it.

**What an app would write** (names to be settled): a `SceneView`, a component as any other, with models, lights and a
camera whose places, turns and colours are `Var`s moved by EveryUI's own animations; a press says which model was hit;
components lie over it as over a video. It draws only while something in it changes and it is on the screen.

**In this order**

1. A trial on Android: one glass flask, lit, turning and answering a touch, in an EveryUI screen. To learn: how it
   looks beside Unity's, frames per second on a phone and on a TV box, what it adds to the APK, memory, and whether
   text over it and a scroll with it in stay smooth. Go on only if these are good.
2. The shared component, its model of a scene, and `supported`, with the trial's code behind them.
3. The web, with the engine's WebAssembly fetched only by a page that shows a 3D view.
4. iPhone and iPad.
5. Qt. Then what is open above.

**To settle on the way**

- Materials are compiled as the app is built, by a tool of the very release the engine is of: a step in sbt-everyui.
- Models and their pictures as assets, small enough for a phone's download.
- Particles (steam, sparks), which the engine's list of features does not have.
- Android's older versions and OpenGL ES 3.0 as the least a device may have; EveryUI itself goes back further.
- Its licence (Apache 2.0) and those of what it holds, in THIRD-PARTY.md.

What else such a game wants, none of it here yet either: a 2D layer drawn each frame (sprites, particles, glow),
purchases, ads, and achievements and leaderboards. The 2D layer would serve more games than this does.

## IMMEDIATE NEXT STEP

**-2. NaboTV, a screen at a time** (app in the NaboTV repo, `app/everyui`). The sign-in screens run on the desktop
and on the Google TV Streamer (`sbt appAndroid/appApk`). Next: the profile picker, then home. Before NaboTV goes to a
Roku or an Apple TV, those runtimes need the keyboard (`Platform.editText`), the settings store and registered faces;
and text alignment, so a wrapped note can centre.

**-1. Run the durable demo on the Roku and the Apple TV simulator** once they are
back on the network: `ROKU_PASS=… tools/check.sh --device` and `--tvos` (the
`durable:` rows), plus the probe: `CHANNEL=network/out-roku
GOLDEN=network/expected-output.txt START=socket.open tools/roku-acceptance.sh`
and `PROJECT=network DIR=network GOLDEN=network/expected-output.txt
HARNESS=probe-main.swift tools/swift-spike.sh`. Then DataWrangler's server gets
a `DurableSocketServer` and its app the client.

**0. tvOS and iOS are real: keep them green.** `tools/check.sh --tvos` runs the frame and
frame-rate checks on the simulator via the Mac. Next: bring the collector's
per-frame cost down (above), then a physical Apple TV.

**1. The Roku is verified** (2026-09-13): acceptance identical, the frame matches
the shared golden at the 32× probe, 59.9 fps live, the EveryUI header and mark on
screen.

**2. Commit the reactify performance work** (pass, `_references` fix, fire and
dependency-comparison changes) in the reactify repo, once confirmed there.

**3. Port more of youi's widget layer** onto the model in `shared/`, starting with
focus handling. Run `tools/check.sh --android --device` before each commit.

## Build / ops notes

- **Checks, in two tiers, each one sbt run** (`project/Landing.scala`; every sbt here through
  `/data/storage/everyui-scratch/scripts/lowsbt`, which is headless, at nice 19, and gives the JVMs below):
  - `sbt landing [base]`, before a change lands: every project compiled with its specs (`Test/compile`), then the
    checks of what the change reaches, from `git diff --name-only` against `base` (where HEAD left origin/master by
    default) and the uncommitted and untracked files. The shared layer, the example app, reactify, the network module
    and the assets reach every backend: desktop's, qt's and qtJvm's specs (`testFull`), the web's link, Android's
    compile, both emitters (the Roku channel run in brs-engine besides: `roku/demoCheck`) and the web's memory. A
    backend's own directory reaches its own checks (qt/ its drawing checks too: both smoke walks and both scaled runs;
    android/ the R8 APK; published/android the API check; compiler/ and swift/ the compiler's specs and the emitters;
    seo/ its specs); words for people (`*.md`) nothing; a path no rule knows (build.sbt, project/) every check but the
    release's own.
  - `sbt releaseCheck`, before every release, in its clone: `clean`, `Test/compile`, every spec (`testFull`), every
    check `landing` can ask for, and the release's own: the R8 APK, the API check, every published Qt artifact and the
    galleries' native links. The tier a release is gated on; `landing` never stands in for it.
  - `roku/demoCheck` (project/RokuDemos.scala), wherever the Roku channel is emitted: the example channel's demos
    (chat, Markdown, the composer, `demo=seam` and two dozen more) each run 40 s in brs-engine (`brs-cli`, from npm's
    brs-node, by EVERYUI_BRS_CLI or the PATH; lowsbt names the one in the scratch directory), failing on any runtime
    error or a demo that never launched; the consoles are in roku/out-roku-demos. A demo may be launched with more
    (`launchedWith`) and must say lines of its own in order (`expected`): `demo=speech` with `speech=heard`, what the
    Audio Guide is told as the focus moves. A strict emit and the lint pass a
    channel that stops on its first `.` on `invalid`: `Double.NegativeInfinity`, written as a member of a module a Roku
    does not have, took the chat and Markdown demos down that way and landed past both.
  - `testFull`, never `test`, wherever every spec must run: sbt 2's `test` passes over a suite whose result its cache
    holds, and with one cache for every clone that is any clone's result.
- **Build cost** (measured 2026-11-30 on the 32-core, 124 GB desktop, CPU-seconds of the whole process tree; the
  table and the flow are in /data/storage/everyui-scratch/BUILD-FLOW.md):
  - one disk cache for every clone (`SharedDiskCache`: blobs and entries renamed into place, so two builds writing the
    same one never show a reader half of it, and `cleanFull` leaves it). A fresh clone's `Test/compile` from it took
    318 CPU-seconds and 55 s, from nothing 1,902 and 219 s. Scala Native's plugin keyed its compiles on each clone's
    absolute source paths (`positionRelativizationPaths`), so every native project compiled again in each clone:
    `portableNir` leaves them out, and its NIR's positions are relative to the build's root instead;
  - at most six compiles at once (`Tags.Compile`): a cold compile in sbt's 6 GB heap took 1,525 CPU-seconds rather
    than 1,844, collecting rather than compiling most of the time with all at once;
  - sbt's JVM in 6 GB with four collector threads (lowsbt), where it had 8 GB and G1's 23: an incremental compile of
    every backend took the same CPU in half the memory;
  - the forked specs' JVMs bounded and collected by four threads (`forkedJvm`): desktop/testFull 840 CPU-seconds and a
    4.4 GB JVM before, 475 to 560 and 2.2 GB after, its specs unchanged. Not C1 alone, which fails the specs that count
    allocations (escape analysis is C2's);
  - R8 with four threads and four collector threads, in 3 GB (ToolJava; EveryUI's APK needs 1.5 GB), where it took a
    quarter of the machine, 16.5 GB, and 995 CPU-seconds; the emitters need 512 MB;
  - and each sbt run costs 65 to 130 CPU-seconds and 2 to 5 GB before it does anything: a tier is one run.

- sbt: `~/.local/share/coursier/bin/sbt` (NOT on PATH).
- Scala 3.9.0. The Roku compiler is an in-build project (`compiler/`, with
  `compiler-api/` for `@native`). `<project>/emitRoku` compiles the project and
  runs `everyui.compiler.Main` over its TASTy, compiling `reactive` (reactify)
  through as a library. Nothing is consumed from the sart repo.
- Layout: `shared/` (portable UI layer + app), `roku/` (SceneGraph backend +
  `runtime/UniversalRuntime.brs`), `web/` (Scala.js DOM backend), `compiler/` +
  `compiler-api/` (the Roku compiler), `reactive/` (reactify's source, compiled
  for emission), `reactive-test/` (the acceptance suite), `server/` (Spice).
- Build: `roku/emitRoku` → `roku/out-roku/`. The example web bundle is scala-cli —
  `scala-cli --power package web -o web/out-js/main.js -f` (copy `web/index.html` into `web/out-js/` first);
  the published `everyui-web` is the sbt project `web` (`sbt publishLocal`, CONSUMING.md).
  Add `--js-mode release` for the Closure-optimized bundle.
- Serve the web build: `sbt "server/run"` → http://localhost:8731/ (Spice +
  Undertow, reads `web/out-js` from disk so a rebuild needs no restart).
- Sweeping the FPS table: edit `FrameProbe`'s `Count`/`Animated`/`Bound`, then
  re-emit → zip `roku/out-roku` → sideload → read the debug console.
- `shared/app/Main.scala` picks the demo: `"animation"` (youi's example app
  running youi's AnimationExample), `"hello"` (the seam proof + FrameProbe),
  `"bench"` (ReactifyBench), `"easings"` (the numeric curve dump).
- **The Swift spike:** `tools/swift-spike.sh` — emits reactify's suite as Swift
  (`sbt reactiveTest/emitSwift` → `reactive-test/out-swift/App.swift`), rsyncs it
  with `swift/runtime/ScalaRuntime.swift` and `swift/spike/main.swift` to the Mac
  (`ssh mbp`, `~/everyui-spike/`), builds for macOS and the tvOS simulator,
  runs both against `reactive-test/expected-output.txt`, then the memory probe.
  `MAC`, `MAC_DIR`, `TVOS_DEVICE` override the defaults. `SwiftEmitter.scala` is
  GENERATED at build time from `RokuEmitter.scala` (see "No Python").
- **tvOS:** `tools/tvos-run.sh` (live, 30 s, frame rate), `--freeze` (the frame vs the
  golden), `--show` (opens the Simulator window on the Mac and leaves the app
  running). `sbt tvos/emitSwift` → `tvos/out-swift/` (App.swift + the two runtimes,
  main.swift, Info.plist, assets). The Mac side lives in `~/everyui-spike/app`.
- **tvOS on the Mac, as a check:** `sbt tvos/macCheck` (project/TvosMacCheck.scala, tools/tvos-mac-check.sh)
  rsyncs the emitted app and `swift/uitest/` to `~/everyui-builds/tvos-mac-check` on the Mac (`EVERYUI_MAC`,
  default `mbp`), builds it there with swiftc -O (TVVLCKit linked, as an app that plays is) and a UI test runner with
  no Xcode project (XCTest's XCTRunner, the test bundle in its PlugIns, an `.xctestrun`), and runs it in a headless
  simulator of its own (`everyui-check`; no Simulator.app): roku/demoCheck's demos (each `--demo=<name>`, failing on
  `[error]`, a crash or no root drawn); the lifecycle (`demo=lifecycle open=App-prefs:` hands Settings an address,
  then the remote's Home and the app switcher, each away and resumed counted on the console); and VoiceOver
  (`demo=speech`, labels, traits and values read through XCTest's accessibility tree, then with `--voiceover=heard`,
  which a driven build takes for VoiceOver on and says on its console what VoiceOver is given, so no VoiceOver speaks
  on the Mac; and with `dialog=1`, a dialog up over the demo's parts, which the tree then holds none of, as
  `uiReaderHidden` hides them, and holds again once its button is pressed). Between them, servers held to a key and what
  is kept sealed: `swift/pincheck` over fixed certificates (`tools/pin-fixtures.sh` makes them again) and against two TLS
  servers of its own (`server.pl`, whose `media/` is a film of four seconds with no sound), then `demo=pinned` and
  `demo=sealed`. The checks on the Mac build with its newest Xcode, whichever is the default (`DEVELOPER_DIR` names
  another): an Xcode older than the Mac's macOS builds and launches, but its UI test runner never connects, six minutes
  a test (26.3 on macOS 27.3.1), so after one such no further UI test is run. Where the Mac does not answer it
  says "NOT RUN" and passes (EVERYUI_MAC_REQUIRED=1 fails it). A release runs it; landing does not.
- **iOS's sandboxed WebView on the Mac, as a check:** `sbt tvos/iosWebCheck` (project/IosWebCheck.scala,
  tools/ios-web-check.sh). There is no iOS app of its own: the emitted Swift has iOS branches (`#if os(iOS)`: the
  WebView over WKWebView, a sandboxed page framed by `WebFramed`), which tools/tvos-run.sh `--ios` builds by hand, and
  this builds the example for the iPhone simulator (swiftc -O, MobileVLCKit linked, in `~/everyui-builds/ios-web-check`,
  the binary reused while the Swift is unchanged) and runs it in a headless simulator of its own (`everyui-ios-check`,
  an iPhone 17 Pro): demo=webview's `sandbox.html` heard (`hear=1`), the app's own and the same served as a page of the
  web on the Mac's 127.0.0.1 with a cookie (a `nc` loop). With "allow-scripts" alone its origin is `null` and its parent
  and storage blocked, the web page's cookie read throwing (the app's own page reads "": WebKit keeps no cookies for
  `everyui-page:`, a scheme it takes for cookie-averse); with "allow-same-origin" beside it an origin of its address's,
  its parent still out of reach; each read off what the page posts (`webview heard {"sandboxProbe": …}`). "NOT RUN"
  where the Mac does not answer, as macCheck.
- **iOS's own text fields on the Mac, as a check:** `sbt tvos/iosInputCheck` (project/IosInputCheck.scala,
  tools/ios-input-check.sh, swift/uitest-ios/). The example built for the iPhone simulator as iosWebCheck builds it
  (its binary taken where the Swift is the same), with a UI test runner as macCheck makes one (no Xcode project), run
  in a headless simulator of its own (`everyui-ios-input`, its autocorrection and predictions off and the keyboard's
  first-use introduction marked seen inside it, nothing of the Mac's touched): demo=fields launched with its drive
  listening, and a UI test a step, the console read in order after each: the name tapped, the keyboard up and in it,
  "Ann" typed and the caret after it, Return submitting and the keyboard put away; the email address's @ key; the PIN
  a secure text field on the number pad; DeviceField's search box, its Search key heard after the keyboard's end;
  "Edit name" (`focusInput(true)`) and an input method's marked words through the drive (`mark にほ`, still marked
  after the app's round trip; `unmark`; `type ん`); "Stop typing" (`focusInput(false)`); and a box of lines under the
  keyboard scrolled above it, five lines typed with Return as line breaks, grown and still in sight. An Apple TV's
  `nativeInput` staying false is macCheck's (demo=fields among its demos). "NOT RUN" where the Mac does not answer, as
  macCheck.
- **Desktop native image:** `tools/desktop-native.sh` (build + frame + frame rate;
  `--trace` refreshes `desktop/native-config/` first). `tools/check.sh --native`.
- **Tooling is Scala:** `checks/` (the check helpers CLI), `sbt makeIcons`,
  `project/SwiftEmitterDerivation.scala` (SwiftEmitter is generated — edit
  `RokuEmitter.scala` or `compiler/swift-derivation.txt`). No Python.
- **Run every check:** `tools/check.sh` (offline: JVM, Roku emit, web, desktop),
  `--android` (adds an emulator), `ROKU_PASS=<password> tools/check.sh --device`
  (adds the Roku), `--update` to rewrite the golden from the web's frame.
- Desktop: `sbt desktop/run` (a window; `--freeze=0.434 --screenshot=out.png`
  as arguments to capture a frame). Android: `sbt android/packageApk` →
  `android/out-apk/everyui.apk`; SDK from `ANDROID_HOME` (default
  `~/opt/android-sdk`), build-tools 36.0.0, platform android-35. Test on an
  emulator; the only physical Android device to use is the Google TV Streamer
  (`ANDROID_SERIAL=192.168.1.73:5555 tools/check.sh --android`). Google TV turns
  network ADB off after a reboot or update — if `adb connect` is refused, it has
  to be re-enabled on the TV (Settings → System → Developer options).
  Helpers (sideload, console capture, tree extract/compare, fps) are the Scala
  CLI `everyui.checks.Checks` in `checks/`.
- **The web's live frame rate:** `tools/check.sh --live`. `webcheck/` (a tool
  project, not the app) uses RoboBrowser (`com.outr::robobrowser-cdp`
  2.4.7-SNAPSHOT from `~/.ivy2/local`, plus `spice-client-netty` — spice's HTTP
  client needs an implementation) to run a HEADFUL Chrome kiosk-fullscreen on
  its own Xvfb display, where rAF follows the display's 60 Hz, and relays the
  page's console; `Checks fps` reads the `[ui] fps=` lines as it does
  the Roku's. First run: 27 samples, median 60.0, minimum 59.9. (The kiosk
  window reports a 1919x1079 viewport — immaterial to a frame rate, which is
  why the frame check stays on headless Chrome.)
- Freezing a frame by hand: `--freeze=0.434` on the desktop, `am start … --es
  freeze 0.434` on Android, `?freeze=0.434` on the web build, or add
  `freeze.txt` containing `0.434` to the Roku channel (`Checks roku-install
  roku/out-roku --add freeze.txt=0.434`). It steps a virtual 60 Hz
  clock, stops, and logs `tree …` lines (every component's position and size).
- Shared assets live in `assets/images/` and `assets/fonts/`; `emitRoku` copies
  them into the channel (`pkg:/images/`, `pkg:/fonts/`), and the web bundle serves
  the same files from `web/out-js/` (copy `assets/images` and `assets/fonts` next
  to `index.html`), so the two backends are compared on identical pixels.
- Roku screenshot (the only way to see the device from here):
  `curl --digest -u rokudev:<pw> -F mysubmit=Screenshot -F archive= -F passwd=
  http://192.168.1.112/plugin_inspect` then GET `http://192.168.1.112/pkgs/dev.jpg`.
- reactify acceptance: `sbt "reactiveTest/emitRoku"`, then
  `ROKU_PASS=<password> tools/roku-acceptance.sh` (diffs the device against
  `reactive-test/expected-output.txt`; regenerate that with
  `sbt "reactiveTest/run" | grep '^RX ' > reactive-test/expected-output.txt`).
- Static gap meter for any emitted channel: `Checks gaps reactive-test/out-roku/components`
  (from the classpath `sbt checks/checksClasspath` stages).
- When running brighterscript on an emitted channel, pass `--stagingDir`
  somewhere outside it — its default stages INTO the channel directory, and
  the next sideload zip picks that up.
- Roku device: **192.168.1.112**, dev password **`skcihM26`**. Sideload:
  `curl --digest -u rokudev:skcihM26 -F mysubmit=Install -F archive=@<zip>
  http://192.168.1.112/plugin_install`. Debug console: `telnet` / TCP
  `192.168.1.112:8085` (reactive probe `println`s land there).
- brighterscript (static check): `node
  /home/mhicks/projects/clients/nabo/app/roku/node_modules/brighterscript/dist/cli.js`
  (from the channel dir). It flags `: if` one-liners in the hand-written runtime
  as BS1054 — those are brighterscript strictness; the real Roku accepts them
  (the emitted channels run on the device).

## Open questions

- ~~Android/ATV: Views vs Skia~~ — **Views**, decided 2026-09-12.
- **Units on Android:** screen pixels today, so a 1920x1080 Android TV lays out
  exactly as the Roku does (TV-first). A phone, or a 4K panel without a 1080p
  override, will want density or design-resolution scaling — decide with the
  widget layer.
- **iOS/tvOS path:** Scala Native → UIKit vs Kotlin interop vs bytecode routes.
- **Naming** (.com/.org available; retire "youi"/"Sart").
- **Skia-on-Scala-Native** de-risk before committing desktop + mobile to it.
- **Naming the seam's read half:** `Prop.refresh()` exists and works, but
  nothing in the slice calls it — measure/layout is where it earns its keep.
- **#1 vs #2 for Roku long-term:** decision was **#2 (generalize RokuEmitter)** —
  write idiomatic Scala once, compiles everywhere — with hand-written-runtime
  kept only as a per-construct fallback. The lean-core slice (next step) is the
  pragmatic near-term; the #2 climb makes reactify-verbatim viable later.

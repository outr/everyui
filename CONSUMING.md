# Using EveryUI from another build

EveryUI is published to Maven Central under the Apache License 2.0 (`LICENSE`), as `com.outr`. sbt resolves from
Central by default, so a build adds no resolver for EveryUI itself. Android is the exception: the Android archives
everyui-android compiles against, and leaves to the app (`EveryUILibraries.android`), are on Google's Maven
repository, which the app's Android project adds (`resolvers += EveryUILibraries.google`).

Between releases, `sbt publishLocal` in this repository publishes the working tree as the next version's snapshot
(now `0.1.1-SNAPSHOT`) to `~/.ivy2/local/com.outr/`, which a build takes by naming that version in place of the release.

## Coordinates

| Module | What it is | Platforms |
|---|---|---|
| `"com.outr" %% "everyui-web" % "0.1.0"` | the UI layer (components, layouts, focus, keymaps, screens, theme, i18n) over the DOM | Scala.js |
| `"com.outr" %% "everyui-desktop" % "0.1.0"` | the UI layer over JavaFX, with the network module | JVM |
| `"com.outr" %% "everyui-android" % "0.1.0"` | the UI layer over Android's Views, with the network module | JVM (Android) |
| `"com.outr" %% "everyui-qt" % "0.1.0"` | the UI layer over Qt 6 Widgets (its C++ compiled into the app's link), with the network module | Scala Native (Linux) |
| `"com.outr" %% "everyui-qt-web" % "0.1.0"` | web guests in embeds on the Qt backend, over Qt WebEngine | Scala Native (Linux) |
| `"com.outr" %% "everyui-qt-media" % "0.1.0"` | players and voice audio on the Qt backend, over Qt Multimedia | Scala Native (Linux) |
| `"com.outr" %% "everyui-qt-jvm" % "0.1.0"` | the same Qt backend on the JVM, its Qt layer a shared library called through FFM, with the network module | JVM 22+ (Linux) |
| `"com.outr" %% "everyui-qt-jvm-web"`, `"everyui-qt-jvm-media"` | web guests in embeds, and players and voice audio, on the JVM's Qt backend | JVM 22+ (Linux) |
| `"com.outr" % "everyui-qt-jvm-natives-linux-x86_64" % "0.1.0"` | the JVM Qt backend's libraries, built against Qt 6.4 (sbt-everyui adds it) | Linux x86-64 |
| `"com.outr" %% "everyui-roku" % "0.1.0"` | the UI layer over SceneGraph, with the network module, for the compiler | JVM (TASTy) |
| `"com.outr" %% "everyui-tvos" % "0.1.0"` | the UI layer over UIKit, with the network module, for the compiler | JVM (TASTy) |
| `"com.outr" %% "everyui-network" % "0.1.0"` | HTTP and DurableSocket, with Spice as the core: the web's, and a server's | JVM and Scala.js |
| `"com.outr" %% "everyui-seo" % "0.1.0"` | what an app's server writes for search and answer engines | JVM and Scala.js |
| `"com.outr" %% "everyui-monaco" % "0.1.0"` | Monaco as EveryUI components | Scala.js |
| `"com.outr" %% "everyui-monaco-desktop" % "0.1.0"` | the same, over everyui-desktop's web view | JVM (desktop) |
| `"com.outr" %% "everyui-monaco-android" % "0.1.0"` | the same, over everyui-android's web view | JVM (Android) |
| `"com.outr" %% "everyui-monaco-qt" % "0.1.0"` | the same, over everyui-qt-web's Qt WebEngine | Scala Native (Linux) |
| `"com.outr" %% "everyui-terminal" % "0.1.0"` | a terminal (xterm.js) as an EveryUI component | Scala.js |
| `"com.outr" %% "everyui-terminal-desktop" % "0.1.0"` | the same, over everyui-desktop's web view | JVM (desktop) |
| `"com.outr" %% "everyui-terminal-android" % "0.1.0"` | the same, over everyui-android's web view | JVM (Android) |
| `"com.outr" %% "everyui-terminal-qt" % "0.1.0"` | the same, over everyui-qt-web's Qt WebEngine | Scala Native (Linux) |
| `"com.outr" %% "everyui-compiler" % "0.1.0"` | Scala 3 TASTy to BrightScript and Swift, run by the plugin | JVM |
| `"com.outr" %% "everyui-compiler-api" % "0.1.0"` | `@native`, for a facade over a Roku or Apple TV global (comes with everyui-roku and everyui-tvos) | JVM |
| `addSbtPlugin("com.outr" % "sbt-everyui" % "0.1.0")` | an app's build: web targets, and packaging for every other platform | sbt 2 |

A local snapshot stays 0.1.0-SNAPSHOT from one publish to the next. What a build has is in each jar's manifest instead:
`EveryUI-Commit` is the commit it was published from (with `-dirty` after it if the tree had uncommitted changes), and
the plugin's `everyuiCommit` answers it (`sbt show everyuiCommit`), warning when the jars on a classpath come from more
than one commit. Record it with a deploy to say which EveryUI shipped.

Everything is built with Scala **3.10.0** and Scala.js **1.22.0**, so a consumer needs Scala 3.10 or later to read
it.

A backend is chosen when EveryUI is compiled: the shared layer names `everyui.render.RenderNode`, and each backend
supplies it. So there is no separate core artifact. The shared layer ships inside each backend module, and
`everyui-web` is the web one. An app builds every platform from these alone, with no EveryUI checkout: see
[The desktop, Android, the Roku and the Apple TV](#the-desktop-android-the-roku-and-the-apple-tv).

## sbt

`project/plugins.sbt`:

```scala
addSbtPlugin("org.scala-js" % "sbt-scalajs" % "1.22.0")
// the build side of EveryUI: web targets, and packaging for the desktop, Android, the Roku and the Apple TV
addSbtPlugin("com.outr" % "sbt-everyui" % "0.1.0")
```

sbt-everyui is an sbt 2 plugin (published as `sbt-everyui_sbt2_3`), so the app's build is on sbt 2. Its
`everyuiVersion` is the release it belongs to, and a project names the backends at it
(`"com.outr" %% "everyui-desktop" % everyuiVersion.value`) so the plugin and the artifacts stay at one release.

`build.sbt` (sbt 2 picks the `_sjs1` artifact for a Scala.js project from `%%`):

```scala
lazy val app = project.in(file("app"))
  .enablePlugins(ScalaJSPlugin)
  .settings(
    scalaVersion := "3.10.0",
    scalaJSUseMainModuleInitializer := true,
    Compile / mainClass := Some("myapp.main"),
    scalaJSLinkerConfig ~= (_.withModuleKind(ModuleKind.NoModule)
      .withESFeatures(_.withESVersion(org.scalajs.linker.interface.ESVersion.ES2021))),
    // Spice's Scala.js artifacts name some dependencies by their JVM names; keep the JVM reactify off the page
    excludeDependencies += ExclusionRule("com.outr", "reactify_3"),
    libraryDependencies ++= Seq(
      "com.outr" %% "everyui-web" % "0.1.0",
      "com.outr" %% "everyui-network" % "0.1.0"   // only if the app talks to a server
    )
  )
```

### Republished snapshots

Each publish replaces the last under the same version, and one may bring other dependencies of its own (a newer Spice).
sbt resolves again only when what a build declares changes, so a build used to keep the old resolution and run the new
EveryUI jars with the old Spice, failing with `NoSuchMethodError`. With sbt-everyui a build notices: each project hashes
the descriptors (`ivy.xml`) of its snapshot dependencies in `~/.ivy2/local`, and of the snapshots those depend on, and
resolves again once after a publish changed any of them (in a running sbt server too, whose in-memory resolutions it
lets go), and never when nothing changed. A build without the plugin, or with an sbt-everyui from before this, recovers
in a new server (`sbt shutdown`) by running `update` itself, which resolves afresh when it is the command, or `clean`;
in the server that resolved it, neither helps, since that server remembers the old resolution.

## A minimal web app

```scala
package myapp

import everyui.app.screen.{ScreenManager, UIScreen}
import everyui.async.Task
import everyui.component.{Component, TextView}
import everyui.keymap.{Chord, Keymap}
import everyui.net.URLPath
import everyui.theme.Theme
import reactify.*

object Hello extends UIScreen {
  override def manager: ScreenManager = App
  override def path: URLPath = URLPath("/")

  private val count: Var[Int] = Var(0)
  private lazy val greeting = new TextView {
    content := "Hello, EveryUI (" + count().toString + ")"
    font.size @= 32.0
    color := Theme.text()
    focusable @= true
  }

  // this screen's own shortcut, in force while it shows
  keymap.add("hello.count", "Count", Chord("K", primary = true)) { count @= count() + 1 }

  override def defaultFocus(): Component = greeting
  override def createUI(): Task[Unit] = Task(container.children += greeting)
}

object App extends ScreenManager

@main def main(): Unit = {
  Keymap.global.add("hello.reset", "Reset", Chord.parse("Primary+Shift+R")) {
    everyui.kit.Toast.show("Reset")
  }
  App.run(Hello)
}
```

Check `UIScreen` for the members a screen overrides. The example app in `app/src/main/scala` shows more.

### Don't build components inside `:=`

A `:=` binding depends on every `Var` its expression reads, and building a component reads plenty (a `TextView`
measures its words as it is made). So a binding that makes components depends on the ones it just made, fires again,
makes new ones, and the page hangs:

```scala
refs.children := item().toVector.flatMap(_.refs).map(r => new Tag(r.name))   // never ends
```

Bind the data and make the components outside the tracked expression. For children made from a list, use
`bindMaking`: `values` is tracked, `render` is not, a value still in the list keeps its component, and one that has
left it is disposed:

```scala
refs.children.bindMaking(item().toList.flatMap(_.refs))(r => new Tag(r.name))
```

`bind` is the same for components that are kept and handed back rather than made. Anything else built from a value
belongs in a listener: `item.attach(i => panel.children @= …)`. A `:=` is for values: words, sizes, colours, icons.

### Taking components apart

A component bound to something that lives on (a theme colour, the clock, the host's size, the focus) is held by it
until it is taken apart with `dispose`, and with it everything it holds, pictures and nodes included. So what is made
and then dropped must be disposed of, or a page that makes rows, boards or tiles as it goes grows until a television
closes the app for its memory:

```scala
stage.children.replaceMaking(Vector(board.build()))   // the last board is taken apart as this goes in
rows.children.bindMaking(items())(item => new Row(item))
```

`replaceMaking` and `bindMaking` take apart what leaves; `children @= …` does not, and suits only components that are
kept and shown again. A component made but left off the screen (rows a view drops with `children := …`) is not under
the board as it is taken apart, so whatever made it disposes of it with the board: `list.onDispose(() =>
rows.foreach(_.dispose()))`. A dialog is taken apart once it has closed (`Modal`), its panel too unless it was put up
with `keep = true` to be put up again. A screen made for one showing (`oneShowing`) is taken apart by its manager once
nothing can go back to it. Taking a large tree apart runs a slice a turn (`Component.disposeGradually(roots, done)`),
so a screen of thousands of components never outlasts a Roku's watchdog; disposing twice does nothing. A container is
taken apart before what it holds, so nothing is measured, laid out or sized again as its children go. Its console line
(`[dispose] dialog Container taken apart: 24 components in 52 ms over 5 turns, 1208 ms from start to end`) gives the
time its slices took first; the rest is whatever ran between them, a screen opening meanwhile.

A component's own parts that may never be placed (one shown on one branch alone, held aside while another stands in
its place, swapped out as something changes) are reached by no container's `dispose`, and one bound to the theme held
itself and the whole component through it: a person's own message kept its MessageView so, by a name never shown.
`ownView(view)` disposes of such a part with its maker unless it is in a container then (which takes it apart in turn)
or disposed of already (0.1.93):

```scala
private val footer: Container = ownView(Row(8.0, middle = true)(meta))   // placed only where the meta line is
```

### Moving a component to another container

A component put in another container (`children @=`, `+=`, `++=`, `replaceMaking`, `bind`) leaves the one it was in,
as the DOM's `appendChild` moves a node: that one's `children` no longer hold it, both are laid out again, and nothing
is taken apart, so `slot.children().contains(chat)` is true only while the chat is there. The container it left
changing again leaves it where it went, and a list that takes apart what leaves it (`bindMaking`, `replaceMaking`,
`dispose`) does not take apart one that has moved on. A list bound with `:=` keeps saying what it holds, and one `bind`
renders goes back to it at its next change while its value is still there. A focused field moved, or taken off the
screen and put back, keeps the focus and has the platform's again (its caret) as it is placed; `focus()` on what has
the focus already takes the platform's focus again. A click on the page's empty space lets go of the focus where a
pointer is used, as a browser does; on a remote's platform the focus stays where it is (see "Two focus models").

### Keeping views to show again

A view kept to be shown again (a workspace's panels, a conversation per tab, a route kept alive) is put back cheaply:
take it out with `children @= …` or `-=` (not `replaceMaking`, which takes it apart), keep the component, and put the
same component back. Put back in a room as wide as the one it left (the container's width, as it was laid out), nothing
in it is measured again, no words are fitted again, nothing is laid out again and nothing is made again: only the
container it goes into is read. What changed while it was out was measured as it changed, and a theme or a language
changed meanwhile shows on it already (it stays bound while it is out). On the web, what was measured while it was off
the page (lent to the page with no room around it) is read again, alone, as it comes back. Put back in a room of
another width, it is measured whole and laid out to it, words without a width of their own wrapping at their new box.
The width is looked at once the turn is over, so a view sized to its room as it goes in is compared at that size.

```scala
private val kept = mutable.Map.empty[String, Component]
def show(id: String): Unit = {
  val view = kept.getOrElseUpdate(id, makeView(id))
  view.size.width := holder.size.width()
  view.size.height := holder.size.height()
  holder.children @= Vector(view)   // the one showing comes out, kept; this one goes back whole
}
def forget(id: String): Unit = kept.remove(id).foreach(_.dispose())   // a kept view is the app's to take apart
```

A kept view out of every container is drawn nowhere: its words are not cut or wrapped again for no box while it is
out, so it comes back as it left. It holds what it holds (its bindings, its nodes) until it is disposed of. Tab groups
showing one workspace's tabs at a time set them aside and put them back whole (`TabGroups.setAside`, `putBack`, under
TabGroups), rather than `restore` a `tabLayout`, which makes every tab and slot again. `PerfCounters` counts each size
read for a component (`measured`), and on the web `demo=kept` in the example times putting kept panels back.

### Rebuilding a screen

Most changes need nothing rebuilt: text bound to `Strings` changes language, and anything bound to `Theme` changes
colour. Where a change reshapes the UI itself (a language whose screens are laid out differently, a theme that changes
structure), and there is no restarting the process (the web), the manager builds screens afresh in place:

```scala
Strings.use(french).flatMap(_ => App.rebuildAll()).startUnit()   // or App.rebuild(), App.rebuild(screen)
```

`rebuild()` rebuilds the showing screen on a turn of its own: it is deactivated, what its last build made is taken
apart (a slice a turn), `init` and so `createUI` run again, it is activated, and the focus goes to what stands where it
was (the same place under the screen, the same kind of component), else to `defaultFocus`. `rebuild(screen)` of a screen
not showing, and `rebuildAll()` for all but the showing one, mark it to be rebuilt the next time it is shown, Back
included, where its focus finds its equivalent the same way.

Keep state outside the built UI, so a rebuild has nothing to lose: what the screen shows lives in `Var`s on the screen
(or further out) and `createUI` reads them. Components a screen makes as fields, in its constructor, are kept, put back
where they were before its first build and placed again by `createUI`; everything `createUI` makes is made anew. So give
a field no lasting reaction in `createUI` (a `bind`, an `attach`), which a second build would add again: make that part
in `createUI` instead. What lives only in the built UI (a field's words, how far a list is scrolled) is carried across by
`onRebuild`, asked with the old UI still there, which answers what to do once the new one is built:

```scala
// search: the TextInput createUI last made
override protected def onRebuild(): () => Unit = {
  val typed = search.value()
  () => search.value @= typed
}
```

### A screen built over several turns

A Roku stops a turn that runs too long (an Execution timeout), and the screen whose build it was never shows. So a
screen's first showing is spread over turns of its own: the screen being left is deactivated on one, the new one's
`init` (and so `createUI`) runs on the next, its `load` on another and its `activate` on the last; a `FormScreen`'s
card, what `build` puts on it, and what a screen's own `createUI` adds after the form are a turn each. All of it is one
layout pass, laid out once it has arrived, before the focus moves; until then the screen being left shows and the new
one is in nothing drawn. A screen built afresh in sight (`rebuild()`) is built and arrives on one turn, so no frame
shows it half made. A change asked for while another is under way starts once that one is done (or once it has taken
`ScreenManager.stallSeconds`, when it is taken to have stalled and is waited for no longer).

A screen whose own `createUI` is long can give its parts turns of their own the same way, with the layout still held:

```scala
override def createUI(): Task[Unit] = Task(header()).flatMap(_ => Screen.turn(this)).map(_ => rails())
```

### When frames run

On the web, the desktop and Android (`Frames.onDemand`) the screen manager's frame loop runs only while something
needs it. A screen showing what it last heard asks the platform for no frames at all, so a dashboard left open for
days, or a laptop on battery, spends nothing on it. On a Roku and an Apple TV every frame runs, as before.

The loop wakes by itself, on the platform's next frame (the same one on the web), for:

- a change to anything drawn: a component's property, its size, its children. It runs the frame that draws it and
  the one after;
- a key or a pointer;
- an animation started on a `TaskSupport` (`x.to(1.0).in(…).start()`), for as long as it runs. A paused one needs
  none;
- a listener on a `TaskSupport`'s `delta`, for as long as it listens;
- the clock: while anything reads `Clock.now` (`Format.elapsed`) or listens to `Clock.tick`, a frame a second;
- a `Ticker` (a `Transcript`'s "5m" and live elapsed times, every second; a `RichList`'s times, every 20 s) moving on.
  Made with an owner (`Ticker.of(owner, seconds)`, as those two make theirs), it moves on only while the owner is on
  the screen (`OnScreen`: in `ui`, nothing it is in hidden) and the app at the front (`Platform.onAway`, `onResume`):
  a chat or list kept aside without being disposed of (in a tab not shown, taken out of its place) sets no timer and
  wakes nothing, and as it comes back it reads the clock at once, so its times are right the moment they show, and
  moves on from there. `stop()` ends one for good, as its owner disposed of does.

Motion (`Component.motion`) is run by the platform and needs no frames of the app's. Timers (`Platform.after`,
`Platform.later`) are not frames either.

A motion runs only while its component is in a window (`Component.inWindow`: under `ui`, or a window of its own such as
a tray's popover, `Component.showsWindow`). One set on a component in no window (a spinner in a row a list is still
building, a view kept out of the window) asks nothing of the platform until it is put there, and starts then, however
deep in what was put there it is; taken out with what it is in, it stops, and starts again as that comes back; moved from
one container in the window to another, it goes on. With the debug events on (`--debug=events`), `motion started` and
`motion stopped` are said as the platform is asked, so a list rebuilt out of sight says nothing.

Change what is drawn only on the thread that draws. What a socket, an HTTP call or a pool hands back on a thread of
its own goes there by `Platform.later` first. On Android a change made elsewhere once stopped the loop for good (its
frame was asked of that thread's Choreographer, which threw), and every scroll and animation after it stood still;
the frame now goes to the main thread whatever thread asks, and the first few such wakes are logged (`frames: woken
off the main thread`) with the stack that made them, to be moved.

A component changed off that thread anyway is drawn right on the desktop and Android (`Hop`). On the JVM a rapid task
goes on, after a socket's answer, an HTTP call or a `Task.sleep`, on a thread of rapid's own (a pool on Android, a
virtual thread on the desktop), so `ask(…).map { … }.startUnit()` changes its components there. The components (their
`Var`s, their children) change where they are changed; what that does to a node on the screen (a child added, removed
or moved, words, a colour, a size, the focus) is queued and made on the thread that draws, in the order it was made in,
before anything that thread changes after it. A node not on the screen yet (a row being built) is changed where it is,
as both platforms allow. What the change asks of the turn (a container laid out, words looked at against their box,
the count of components) is done on the thread that draws, on its next turn, there or not: two threads at those lists
lost what one of them put there, and words after it were never cut to their box nor containers laid out again. A
player and a web page are their thread's alone, and every call to one goes there. What is read off that thread is
answered as it was last made there: a size is read again on the thread that draws once the change has been made there
(`Platform.readsLater`), and a player's place, length, tracks and buffering are what it last said there. Nothing ever
waits for the other thread. Without this, JavaFX threw (`Not on FX application thread`) for a child added to a node in
a window, and Android threw `CalledFromWrongThreadException` (Android 11) or logged it and lost a child taken away
while it drew (a calendar left empty).

It costs each change made off the thread a closure, and its size a turn, so make the change there yourself where you
can. `onScreen` (`import everyui.network.onScreen`) runs a task's answer there, at once where it already is (the
web's one thread):

```scala
server.ask(Month(at)).onScreen(month => days.children @= month.days.map(DayCell(_))).startUnit()
```

The task answers with what the function gives back, or fails as it fails; what follows `onScreen` goes on on rapid's
thread again. To find what still changes components elsewhere, Android logs the first change from each place in the app
in a debug build, or launched with `--es hops 1`, and the desktop with `-Deveryui.hops=1` (or `EVERYUI_HOPS=1`):

```
[ui] hop: RenderNode.append made on rapid-v2-worker, off the main thread, taken there; from app.CalendarPanel.month(CalendarPanel.scala:88)
```

The place is the first frame outside EveryUI, reactify, rapid, Scala and the platform; in a shrunk build its names are
the shrinker's, retraced with the build's mapping. The example app's `demo=hops` changes a column of chips from
`Task.sleep` every 150 ms (`onscreen=1` makes the changes with `onScreen`).

Where the loop is guarded (Android) a frame asked for and not come in a second is asked for again, and a warning
says so (`frames: a frame asked for … ms ago has not come, asked again`). Which it was is known when one of the two
comes: the first frame coming after all means the main thread was only held up (a long build), said as info; the one
asked in its place coming first means the frame was lost, an error (`… never came, the one asked in its place did`).
A busy main thread so costs one warning, and only a frame really lost is an error.

Work done in `update` every frame must say it needs frames, or it stops when nothing else needs them:

```scala
override def update(delta: Double): Unit = {
  super.update(delta)
  if (counting()) now @= System.currentTimeMillis()
}
override def needsFrames: Boolean = super.needsFrames || counting()

// when it starts needing them, from a quiet screen
counting @= true
Frames.request()
```

Anything else can ask directly: `Frames.request()` for the next frame, `Frames.request(3)` for three, or
`Frames.hold()` for every frame until `release()`. The app's `frame(ms, updateMs)` hook is called on every frame that
runs. The first after an idle spell is timed from what woke it. `fps=1` at launch holds every frame, so the rate
it logs is the rate the app holds, not how often it idles.

On Android a component's motion runs only while its view is in the window, not hidden (`visible`) and in sight (some
of it inside every box that clips it and the window, as the web's IntersectionObserver reads it; what covers it is not
looked at): a spinner taken off the screen and never disposed of stops, one scrolled out of its box stops, and either
turns again as it comes back. In sight is read from everywhere the motion takes its view over its cycle, not where it
is at the moment, and the web reads it from the box the element is in where its motion moves it: a motion that takes
its own node off the screen to bring it back elsewhere (a leaf falling past the edge and in again at the top) runs on.
On Qt a motion runs only while its node is shown, the window is shown and not minimised, and the place it stands in
(without what the motion moves it by) is inside what the boxes that clip it show: a spinner in a row scrolled out of
the transcript rests, and turns again as the row comes back. Its clock otherwise ran at the screen's rate with
nothing drawn. Every motion steps on one clock of the layer's, all on one tick: 30 times a second while only small ones run (a
node 48 points or less turning, breathing or fading in place: a busy glyph, a ring, a `BusyRing` round a 32 px avatar), 60
otherwise (a larger node, or one moving across). A window with an embed is composed through Qt's RHI, and there every
frame sends the GPU the box round all it repainted and composes the whole window again, so what a frame costs is set by
how many there are and how far apart what moves is, not by the pixels painted; its swaps never wait for the screen
(the drawing thread was held in each one until the compositor's next frame). Debug logging's `platform loop` line says
it: `window painted <px>/s, composed <px>/s`, the second what went to the GPU. A turning node is turned as a picture of itself, drawn again only when the app changes something,
and the rounded boxes it is in draw again only the part under it: ten busy marks in a window cost Qt 2 to 5 % of a
core at 1.75, where they cost 26. A rounded box that clips is drawn through an offscreen picture only while
something it holds reaches past its corners, and then only the parts the window repaints, each apart however far apart
they are; a box seen through that draws nothing of its own and holds one thing (a `Backdrop`'s picture) lends that thing
its opacity rather than being drawn offscreen. JavaFX turns a turning node as a cached picture too
(`CacheHint.ROTATE`) and steps a small one 30 times a second; the web's motions are the browser's compositor's.
Android runs no app's animation on its RenderThread, so a motion is stepped on the main
thread about 30 times a second, whatever the display's rate (an animator stepped at 120 Hz drew 120 whole frames a
second for one busy glyph), and from Android 15 its view asks for a low frame rate. A turn or a breath reads the same.
A turning motion (a spinner, a ring) tells accessibility its bounds changed, so `uiautomator dump` finds no idle state
while one runs; a breathing glyph does not. To find what keeps an Android app
busy while nothing moves, launch it with `--es idleAudit 1` (release builds too), which is debug logging's `idle`
categories ([Debug logging](#debug-logging-everyuidebugdebug)): every five seconds it logs, under `[debug events]`,
`[debug memory]`, `[debug threads]` and `[debug summary]`, the frames the loop ran and what keeps it running (holds,
frames owed, what wants them, where each wake came from), the motions running and the main thread's messages by who
sent them with their time, where each `Platform.after` was asked for, the heap, and each thread's CPU. Off, it costs
nothing. For motions that stand still, launch it with `--es motionLog 1` (release builds too): each second
it logs, under `[motion]`, how many steps ran, whether a step is asked for and whether the app is away, how many
motions run and why each one set is not running, with the activities' lifecycle and the window's focus as they come.

A box seen through (`opacity` below 1) keeps its words sharp on Android. Android fades a view whose drawing overlaps
itself in a layer of the view's own size, and EveryUI's root is scaled by the display's density, so that layer was
drawn at a third of a phone's pixels and stretched: a `MarkdownView` at 0.72 drew its words soft. A box now says its
drawing overlaps only where it does, and Android fades the rest a draw at a time, at the screen's pixels: words, a
column of paragraphs and lines, and words on a ground (a code block's wash, a code span's) are faded that way, a wash
then showing faintly through the letters on it. A box with a ground under another ground (a card on a panel, a picture
on a fill), whose children's boxes cross where one has a ground, or that holds a field, a drawing, a web page, a video,
something raised (a shadow), blurred or faded at its edges, or more than 512 views, is still faded in a layer, so
nothing in it shows through another part of it, and its words are as soft as before. To dim words in such a box, dim
their colour (`MarkdownStyle.textColor`, a `TextView`'s `color`) rather than the box. A `cached` node is a layer of its
own size too, as soft on a phone; EveryUI caches only the screen's washes. Qt and JavaFX fade a box offscreen at the
screen's own pixels, and their words stay sharp.

### Out of sight: what rests (`Component.isActive`, `everyui.component.Activity`)

A component is active (`isActive: Val[Boolean]`) only while it is actually on the screen: in a window, neither it nor
anything it is in hidden (`visible`) or kept out of sight, and the window not away. Kept out of sight are:

- a tab not in front in its group (`TabGroups`), and every tab of a group hidden by another maximized;
- what is hidden and takes no room (`visible` off with `collapses` on): a closed `SectionCard`'s rows; a folded
  `StackedPane`'s content;
- a screen left for another and kept for Back (`UIScreen`);
- everything while the window is away (minimised, the page hidden, another app in front: `Platform.onAway`).

`isActive` is worked out once something asks for it, and from then on only as one of those changes, walking only what
follows it: a component nobody asks about costs nothing. An app stops its own work for what is out of sight with it:

```scala
clients.activeEvery(3.0)(reload())                 // every 3 s while shown; at once as it is shown again, if one fell due
chat.whileActive(() => feed.subscribe(update))      // subscribed while shown; what `start` returns unsubscribes
panel.isActive.attach(on => if (on) refresh())
```

`activeEvery` sets no timer while its component is not active, and `whileActive` runs what `start` returned as it stops
being active; both end as the component is taken apart, or as what they return is called.

What is kept out of sight also rests, whatever the app does: a property written to it or anything under it (its words,
its colours, its place; not `visible`) is kept and not handed to the platform, and a container's children changed, a
layout asked for and a size to be read are noted, each once however often. As it comes back, before it is drawn, each
property is written out once with its latest value, what was noted is measured, and everything is laid out in one pass:
it shows its latest state at once, never a stale frame. Nothing of it reaches the platform meanwhile (Qt's layer is
called for none of it, the browser and JavaFX are given no node to change and no frame to draw), on every backend,
since it is done above them. A panel built again every few seconds behind another tab still builds (the app's own
work), but nothing it builds is measured or laid out until it is in front; poll it with `activeEvery` and it builds
nothing.

What is hidden but takes its room (`visible` off alone) is not active, but does not rest: its size is part of the
layout of what is shown. Nor do a player's or a web page's writes wait (`VideoView`, `AudioPlayer`, `WebView`): they
are commands. A size read of something at rest is as it was when it went to rest; `Activity.catchUp(c)` brings `c` and
what is under it up to date (written out, measured, laid out) where a size or a node is needed, and it stays at rest.
`Activity.isResting(c)` says whether it rests now.

Which causes put things to rest is a Policy, and each subtree going to rest is a Signal the app may intercept:

```scala
Activity.defaults.rests @= Rests(window = false)           // a page hidden keeps drawing (a screen recorder's)
Activity.changes.intercept @= Some(e =>                     // this tab's canvas kept up to date behind
  if (e.component eq canvas) Handled.Yes else Handled.No)
Activity.changes.attach(e => log(e.cause.toString + " " + e.resting))
```

With `--debug=events`, each report says each subtree at rest with what was asked of it in the window
(`at rest | <owner> | why=tab deferred=<n> perSecond=<n> owed=<pieces> since=<s>`, the busiest twenty) and in all
(`resting | | subtrees=<n> deferred=<n>`), and each as it goes to rest (`rest`) and wakes (`woke | <owner> |
deferred=<n> writes=<n> reads=<n> layouts=<n> after=<s>`): a poll left running behind a tab shows as a steady
`deferred`.

## The page

The bundle expects an element with the id `app` (it makes one if there is none) and its faces. With the sbt-everyui
plugin the build writes the faces into the page (see [The faces](#the-faces-everyuiwebfaces) below), so a minimal
`index.html` is:

```html
<!doctype html>
<html>
<head>
  <meta charset="utf-8">
  <meta name="viewport" content="width=device-width, initial-scale=1, interactive-widget=resizes-content">
  <style>
    html, body { margin: 0; height: 100%; overflow: hidden; }
    #app { width: 100%; height: 100%; overflow: hidden; }
  </style>
</head>
<body>
  <div id="app"></div>
  <script src="main.js"></script>
</body>
</html>
```

The viewport is what lays the page out at a phone's own width: without one it is 980 pixels wide, and the app is laid
out for a laptop at under half its size. `everyuiWebScripts`' `writeTo` writes `width=device-width, initial-scale=1` at
the top of the page's head where it has none, and moves one that comes after a script ahead of them. One the browser
reads only after the app's script has started still gives a single first screen at the phone's width: the first
screen is built once the page has been painted.

On a phone the app is laid out in what the on-screen keyboard leaves showing: `ui` is as tall as the browser's visual
viewport (`window.visualViewport`), so what sits at its bottom (a chat's composer) stays just above the keyboard, and a
field being written in is brought into view in whatever scrolls it as the keyboard opens. The page is kept at its top,
so nothing is left shifted once the keyboard closes. iOS Safari always puts its keyboard over the page and says so only
in the visual viewport; `interactive-widget=resizes-content` asks Chrome on Android to make the window itself shorter
instead, so it never moves the page to show the field first.

The Android app does the same. The window is drawn under the system bars, so the keyboard resizes nothing there, and
`adjustResize` in the manifest has no effect. EveryUI reads the keyboard's height from the window's insets instead:
`ui` is as tall as what the keyboard leaves showing, and `Platform.onResize` is told as the keyboard comes, goes or
changes height.

A build without the plugin writes the bundled faces' rules itself, with the files in `fonts/` next to the page (copy
`assets/fonts/*.ttf` from this repository, and `assets/images` if the app uses them):

```html
  <style>
    @font-face { font-family: 'Open Sans'; font-weight: 400; src: url(fonts/OpenSans-Regular.ttf) format('truetype'); }
    @font-face { font-family: 'Open Sans'; font-weight: 600; src: url(fonts/OpenSans-SemiBold.ttf) format('truetype'); }
    @font-face { font-family: 'Material Icons'; font-weight: 400; src: url(fonts/MaterialIcons-Regular.ttf) format('truetype'); }
    @font-face { font-family: 'Roboto Mono'; font-weight: 400; src: url(fonts/RobotoMono-Regular.ttf) format('truetype'); }
    html, body { margin: 0; height: 100%; overflow: hidden; }
    #app { width: 100%; height: 100%; overflow: hidden; }
  </style>
```

That page still works as it always did: the runtime waits for Open Sans and Material Icons before the first frame, and
adds an app's own faces (`Faces.register`) from `fonts/<file>`. It ships every face whole, as TrueType, and fetches
Open Sans at the start whether the app draws in it or not.

Link with `fastLinkJS` or `fullLinkJS`, and serve `main.js` next to the page. DataWrangler's `ui/webBundle` task
(its `build.sbt`) does this, with a content hash on the script's URL.

## Keys

Every key goes through `everyui.focus.Focus`. A `KeyEvent` carries `ctrl`, `meta`, `alt` and `shift`. Remotes (Roku,
tvOS) report none.

Shortcuts are commands in a keymap. `Keymap.global` is always in force. Each screen has its own `keymap`, which is in
force only while that screen shows and is asked first. A chord that runs a command is taken before the focused
component and the focus layer, and is kept from the browser (`preventDefault`).

```scala
Keymap.global.add("tab.close", "Close tab", Chord("W", primary = true)) { closeTab() }  // Ctrl+W, Cmd+W on a Mac
keymap.add("file.new", "New file", Chord.parse("Primary+Shift+N")) { newFile() }       // in a screen
Keymap.global.rebind("tab.close", Chord("F4", ctrl = true))
Keymap.global("tab.close").foreach(_.enabled := tabs().nonEmpty)
Keymap.listed   // every command in force, with its label and chords, for a shortcut list
```

### A kind's keys (`everyui.seam.Keys`)

Each component kind's own keys are commands too: the arrows and Enter of a list, a table's F2, a tab's Delete, a
picker's Up and Down, a calendar's Page Up. Each is a `KeyCommand` with an id, words for a list of shortcuts and its
chords, in the kind's `keys` on its companion (`VirtualList.keys`, every list's), which each instance follows through
its own (`list.keys`). The app rebinds, unbinds or adds to them, for every one of the kind or for one alone; a command
unbound passes its key on as though it were not bound. The ids are the kind's and the key's: `list.down` (with Shift,
`list.extendDown`), `list.activate`, `list.rename`, `list.menu`, `tree.expand`, `table.edit`, `table.copy`,
`picker.down`, `menu.open`, `tabs.first`, `tabs.close`, `tabs.moveOn`, `calendar.nextMonth`, `wheel.up`,
`composer.send`, `queue.remove`, `rich.bold`, `chart.choose`, `zoom.in`, `graph.activate`, `log.nextMatch`,
`split.on`, `pane.toggle`, `scroll.down`; each kind's scaladoc lists its own.

```scala
VirtualList.keys.rebind("list.down", Chord("ArrowDown"), Chord("J"))   // j as well as Down, on every list
mail.keys.add(new KeyCommand[VirtualList.KeyCtx]("mail.archive", () => "Archive", List(Chord("E")),
  c => c.list.current().map(k => () => archive(k))))                  // one list's own key
tree.keys.unbind("tree.expandSiblings")                                // this tree's * passes on
TabBar.keys.rebind("tabs.close", Chord("W", primary = true))
Keymap.listed   // the app's shortcuts, then the keys of what has the focus and of what it is in
```

The order a key is asked in: the top dialog's own keymap (`Modal.keymap(panel)`, any `Keymap.layer`), the showing
screen's keymap, the global one; then the focused component's keys; what it keeps itself (`keepsEvent`); what is typed;
and then the keys of the components it is in, the nearest first (a tab bar's for its tab; a screen's last). A kind built
on another has its keys over that one's: a tree's (`Tree.keys`) over a list's, so `tree.keys` holds both.

- **Arrows that mirror** are bound as `Chord("Onward")` and `Chord("Backward")`, the arrow the words run towards and
  the other, so a right-to-left language turns them with nothing of the app's.
- **Per platform**: a command's `when` says where it applies at all (the "+"'s Down drops its menu only off a remote,
  `tabs.addDown`); a list of shortcuts leaves out what does not apply.
- **A function in place of a list's keys** still works (`list.keys = e => …`, the "legacy" command, which sees every
  press first and may hand on to `before(e)` read from `list.keys` first); a command is the better way.
- **Heard, not kept**: a scroll's keys (`ScrollContainer.keys`) scroll it and let the key go on to move the focus.
- **A screen's keys** (`UIScreen.keys`, every screen's under the app's `UIScreen.keys`) are heard after what has the
  focus, while the focus is on the screen: Back stepping out of a rail, Play playing the hero. No "is this the screen
  showing" test is needed, and nothing has to be taken off as it goes: another screen, or a dialog over this one, has
  the focus. (`Focus.onBack` and `Focus.onKey` still work, global and newest first; `onBackEvent` and `onKeyEvent` hear
  the whole press.)
- **A dialog's shortcuts**: `Modal.keymap(panel)` is the dialog's own keymap, in force while it is the one on top and
  gone as it closes. A picker's option chords are its keymap's.

```scala
object Board {   // an app's own component, its keys said once (no `keepsKey` and `key.down` twice)
  val keys: Keys[Board] = Keys(new KeyCommand[Board]("board.next", () => "Next", List(Chord("Onward")),
    b => if (b.atEnd) None else Some(() => b.next())))   // None at the end: the focus layer moves on
}
class Board extends Container {
  val keys: Keys[Board] = Board.keys.derive()
  override def keysFor(e: KeyEvent): Option[() => Unit] = keys.find(e, this)
}
home.keys.add(new KeyCommand[UIScreen]("home.play", () => "Play", List(Chord("MediaPlay")), _ => Some(() => play())))
Modal.over(panel, field)
Modal.keymap(panel).foreach(_.add("form.send", "Send", Chord("Enter", primary = true))(send()))
```

`Key` names Home, End, Delete and F1 to F12; a chord matches a key by its name, as before.

The rest of the kinds (0.1.80, Phase 2): a slider's and a range's thumbs' (`slider.on`, `slider.back`, `slider.up`,
`slider.pageUp`, `slider.start`, `range.other`), the colour area's and its sliders' (`color.right`, `color.adjust`,
`color.stop`, `colorSlider.left`), the emoji grid's (`emoji.down`, `emoji.choose`), a section card's toggle
(`section.toggle`, heard and left to go on as Space always was), a chart table's row buttons (`chartTable.press`, on
`pressKeys`), a field's and a search field's (`input.submit`, `input.endTyping`, `search.submit`, `search.clear`: heard,
the platform's field still typing Enter), a field's list of completions' (`CompletionList.keys`: `completion.next`,
`completion.choose`, `completion.close`, `completion.remove`; one field's own, `field.completionKeys`),
a message's note and actions (`MessageView.keys`: `message.jump`, `message.out`), its answers' chips
(`QuickReplies.keys`: `reply.press`, `reply.out`), a transcript's own (`transcript.messageKeys`, `replyKeys`), the row of
a message's actions (`messageActions.out`), a switch's (`switch.toggle`), the scale control's (`scale.larger`,
`scale.smaller`) and an embed's Escape (`embed.leave`). Each instance's `keys` is made the first time a key asks. Back
by every one of its names, a modifier held or not, is `Chord.back`.

**A screen's Back** is its command, `screen.back` (`UIScreen.back`) in `UIScreen.keys`: back to the screen before where
there is one. It is heard last of all, after a dialog's Back and the app's `Focus.onBack` hooks, as the screen
manager's hook was, and with nothing focused too. Unbound on a screen, Back there is the platform's; a screen's own
`screen.back` (added to its `keys`) goes where it says; rebound for every screen (`Escape` as well, on the desktop),
the screens go back on those.

```scala
home.keys.unbind(UIScreen.back)                                         // Back on Home leaves the app
settings.keys.add(new KeyCommand[UIScreen](UIScreen.back, () => "Home", Chord.back, _ => Some(() => manager.show(home))))
UIScreen.keys.rebind(UIScreen.back, (Chord("Escape") :: Chord.back)*)
```

**Focus travel** is a seam: where an arrow leaving a container goes, nothing inside it lying that way, is its
`focusTravel` (`FocusTravel`, asked with the container, the arrow and what has the focus as the arrow comes), following
`Container.defaults.focusTravel` until given its own. EveryUI's is `FocusTravel.stated`: what the container stated
(`exitFocus`, `stopFocus`, `exitAction`, as `statedExit` reads them). An exit that follows what shows is worked out at
the arrow, never set again by hand; an app's rule for every container wraps `stated`. `lastFocused` is the part of a
container that had the focus last.

```scala
header.focusTravel @= FocusTravel((box, way, from) =>
  if (way == Key.ArrowDown) Some(FocusExit.To(if (seasons.visible()) seasons else cast))
  else FocusTravel.stated.exit(box, way, from))
```

Tab and Shift+Tab move the focus through the screen in tree order.

### Two focus models: a remote's and a pointer's

Where a remote moves the focus (`Platform.remoteNavigation()`: Roku, Apple TV, Android TV, a TV browser, the desktop
run with `--remote=true`), something always has the focus and it is always drawn. A click focuses what it lands on, a
screen starts at its `defaultFocus` and comes back to where it was left, and the focus taken off the screen goes to
what took its place (`Focus.successor`), else to where the screen starts.

Everywhere else (a desktop browser, the JavaFX desktop, a phone or a tablet) the focus behaves as it does on a web page:

- A click focuses only what is typed into or worked by the keys: `TextInput`, `TextArea`, `SearchField`, an embed
  (Monaco, the terminal), a `VirtualList` (and so a `Tree`, a `RichList`, a log), a `DataTable`, a slider, a colour
  area, a `ZoomCanvas` or a map. They set `clickFocus @= true`; anything focusable of an app's own that is worked by
  the keys sets it too. A button, a chip, a tab, a header or a panel clicked takes no focus, and the click lets the
  focus go from where it was, as a click on the page's empty space does (a field so clicked away from loses its
  caret). The click itself is heard as ever, and the keymap's shortcuts work with nothing focused.
- The focus is drawn only while the keys are moving it (`Focus.visible`, the browser's `:focus-visible`). Tab, an
  arrow, Enter, Page Up and Down, Home and End on what has the focus, or any key the focus moves on, set it; a pointer
  put down clears it. What draws a focus ring, border or fill follows `focusShown` rather than `focused`; a field
  follows `focused`, since its caret shows however it was focused. A list's row draws its cursor while `cursorShown`.
- A screen shown has nothing focused, unless the keys are moving the focus, its `defaultFocus` is typed into
  (`takesTyping`: a field, an editor), or the screen says so (`override def startsFocused = true`). Back puts the focus
  back where it was only while the keys are moving it.
- The focus taken off the screen goes nowhere, unless the keys are moving it, when it goes to what took its place as
  on a remote; a field built again in its own place keeps it. With nothing focused, an arrow is the page's to scroll
  by, and Tab starts at the first part.
- A dialog still takes the focus as it opens, and gives it back as it closes, drawn only while the keys are moving it.
  A tip follows the focus only where it is drawn (`Tooltip.onFocus`).
- A menu (`Menu`: one dropped from a button, a context menu, a table's row menu, a chat message's ⋮) opened by a click
  or a tap has the focus on its first entry (or its current choice, half lit as ever) but lights nothing until a key is
  pressed or the mouse comes onto an entry: the first arrow lights the entry the focus is on (`Focus.revealing`), and
  the next moves on. One opened by a key (Enter, Space, the menu key, Shift+F10) has its entry lit at once.
- A picker (`FilterPicker`) put up by a click or a tap has its cursor on the first match (or the one in use, ringed as
  ever) but lights no row until the keys move it; typing lights nothing, and Enter chooses that row all the same. So
  that row counts as current: the first arrow (Up, Down, the page keys, from the field or from a phone's list) moves
  on from it and lights the row it comes to, as a quick open does, where a menu's first arrow only lights its entry
  (ruled 2026-11-30: one Down and Enter choose the second match). One put up by a key (a shortcut, Enter on a
  button) has its row lit at once. A mouse shades the row it rests on; a finger leaves none lit
  (`VirtualList.selectionShown`, `VirtualList.hoverShades`).
- A rich list's row (`RichList`), a virtual table's (`VirtualTable`) and a data table's that opens (`DataTable.onOpen`)
  are lit, with a rich row's ⋮ and grip, under a mouse alone: the list (the table's grid) follows the pointer over its
  rows, so a finger's tap, on a touch laptop as on a phone, leaves no row lit, and a mouse moving brings the light back.

```scala
val board = new Container {
  focusable @= true
  clickFocus @= true                                  // worked by the arrows once clicked
  borderWidth := (if (focusShown()) 2.0 else 0.0)     // drawn only for the keys
}
```

A screen reader follows the focus. What has it holds the platform's own focus as well, and is read by its `semantics`
(its role and its label), while the keys are still heard by the app as before. On the web the element takes
`document.activeElement`: it is made focusable while it holds it (`tabindex="-1"`, outside the browser's Tab order),
and it draws no outline of the browser's and scrolls nothing. On the JavaFX desktop the node takes the window's
focus, by its role and name (`setAccessibleRole`, `setAccessibleText`) for Narrator and VoiceOver. On Android
TalkBack's focus follows it. A field, an editor or an embed takes the platform's focus itself, as ever. A focusable
card should say what it is (`semantics @= Semantics.button("Unread: Lunch on Friday?")`), or it is read by its words.


A double-tap is a modifier on its own, pressed and released twice in quick succession. It works in any binding:

```scala
Keymap.global.add("palette", "Command palette", Chord.doubleTap("Shift")) { palette.open() }
keymap.add("search", "Search everywhere", Chord.parse("Primary Primary")) { search() }  // Ctrl Ctrl, Cmd Cmd on a Mac
Keymap.doubleTapWindow @= 300.0   // ms from the first press to the second release; 400 by default
```

The modifiers are `Control` (`Ctrl`), `Shift`, `Alt` (`Option`), `Meta` (`Cmd`) and `Primary`. `Chord.parse` takes
the name twice with a space between: "Ctrl Ctrl", "Shift Shift", "Alt Alt", "Primary Primary". The command runs on
the second release, and only when:

- both taps fall within `Keymap.doubleTapWindow`, from the first press to the second release;
- no other key goes down in between, and no words come into a field in between however they came (an input method's,
  whose words come with no key the app hears, ran Shift Shift across `&C` before, on Qt and JavaFX), and no other
  modifier is held (so Ctrl+C then Ctrl is not one);
- the modifier's own auto-repeat is ignored: holding it down is still one press.

A double-tap always runs, even while the focus is inside an embed, whether or not the command is `inEmbeds`: a
modifier on its own types nothing, so the embed loses nothing to it. `Keymap.listed` shows it as "Ctrl Ctrl",
"Shift Shift" or "Alt Alt", and as "Cmd Cmd" or "Option Option" on a Mac. While a double-tap of Alt runs a command, a
lone Alt is kept from the browser (`preventDefault`), so the browser's or the system's menu bar does not take the
focus. With no such command, Alt is left alone as before. Remotes (Roku, tvOS, a TV browser, Android TV) have no
double-taps.

The browser never hands some chords to a page: Ctrl+W, Ctrl+T, Ctrl+Tab and Ctrl+N in a normal tab. They work when
the app runs as an installed app window. Choose defaults with that in mind.

### The mouse's back and forward buttons

They are keys: "BrowserBack" and "BrowserForward", so a keymap binds them as it binds any chord, beside a keyboard's
own, and a Navigate Back command takes both:

```scala
keymap.add("nav.back", "Navigate Back", Chord("BrowserBack"), Chord.parse("Primary+Alt+ArrowLeft")) { editors.back() }
keymap.add("nav.forward", "Navigate Forward", Chord("BrowserForward"), Chord.parse("Primary+Alt+ArrowRight")) { editors.forward() }
```

A chord may hold modifiers (`Chord("BrowserBack", shift = true)`). The back button no chord takes is `Key.Back`, as a
remote's is (a dialog closes, the screen goes back); the forward one is `Key.Other`. Neither is a press on what is
under the pointer, and neither is an embed's: a chord on one runs over a Monaco editor, a terminal or a web view
without `inEmbeds` or `Keymap.embed`.

- **Web.** Heard on the window before anything in the page (`MouseEvent.button` 3 and 4), Monaco and the terminal
  included, and in a `WebView` frame of the app's own origin. Where the app takes the press, the release is
  prevented (`mouseup` and `pointerup`), and the page does not go back or forward: Chromium navigates as the button is
  let go, and goes all the same for a press or an `auxclick` prevented. Where nothing takes it the browser does as it
  does. A frame of another origin, or a sandboxed one, keeps the buttons from the page: over one they are the browser's.
- **Desktop.** JavaFX's `MouseButton.BACK` and `FORWARD`, heard by the window before any node, a web view (Monaco, a
  terminal, a `WebView`) included.
- **Android.** A mouse's back button arrives as `KEYCODE_BACK` from the mouse (`InputDevice.SOURCE_MOUSE`), which is
  "BrowserBack"; a remote's Back stays "Back" (both `Key.Back`). The forward button is `KEYCODE_FORWARD`. The
  activity hears them before any view, a web view included.
- **Roku, Apple TV.** No mouse.

A guest in a web view of its own (`EmbedGuest`) prevents its page's own back and forward for them; the app has heard
them already.

### Embeds

An embed is something in the page that handles its own keys, such as a code editor. It is marked
`data-everyui-embed="<name>"` on the web, or with the node property `Host.embedKey` on the desktop. Anything the app
did not make (outside `#app`: a field, a frame, a password manager's menu) counts as the embed `"field"`. While
the page's focus is inside an embed, every key is the embed's, Escape included. EveryUI does not move the focus and
does not `preventDefault`. Only two kinds of command still run:

```scala
Keymap.global("file.new").foreach(_.inEmbeds @= true)       // wins inside every embed
Keymap.embed("editor", Chord("W", primary = true))           // the chords this embed leaves to the app
```

An embed gives back a key it did not want. For example, an editor's Escape with no popup to close becomes Back:
`Focus.handBack("Escape")`.

On the web an embed's box is a stacking context of its own (`isolation: isolate`). Whatever the guest raises inside
it (Monaco's sticky lines, hovers and suggestions, a terminal's layers) stays under the menus, tooltips and dialogs
the app opens over it. A Monaco editor with `fixedOverflowWidgets` keeps its hovers inside that context too, so one
that spills past the editor's edge goes under a panel drawn after the editor.

### Typing without the platform's keyboard (`Container.typeInto`)

A Roku types characters as keys: its phone app's keyboard, voice entry and a remote with keys send ECP's
`keypress/Lit_<c>`, `Backspace` and `Enter`. The Roku backend reports a character as its own name (`"a"`, `" "`,
`"é"`, percent-decoded where it still is), Backspace as `"Backspace"`, and that Enter, which is not OK, as
`Keys.TypedEnter`. The remote's own keys are unchanged.

A container that takes typing says where it goes. While the focus is on it or in it, a character, a space,
Backspace and a typed Enter go to its `TextEntry` instead of to the focused part's `event.key.down`. The nearest
container that says takes them. OK still presses what has the focus, and the arrows still move. A `TextInput` and a
`SearchField` with no platform field under them (Roku, Apple TV) say it of themselves, so the field with the focus
is typed into. A keyboard drawn by the app says it once, for the field it edits:

```scala
keys.typeInto(TextEntry(query, () => done()))   // after the words; Backspace takes off the last; Enter runs done
keys.typeInto(new TextEntry {                    // or the keyboard's own editing (a selection being replaced)
  def typed(s: String): Unit = typeIn(s)
  def erase(): Unit = backspace()
  def enter(): Unit = done()
})
```

On every platform a keyboard's printable keys, Space and Backspace, with no Ctrl, Alt or Meta, reach the entry the
same way. Drop any per-key `event.key.down` typing (for example, a Bluetooth keyboard typed through each focused key)
once the keyboard states an entry. Those keys no longer reach `event.key.down` there.

### Coach marks (`Focus.confine`, `everyui.coach.Spotlight`)

A tour that has the viewer do one thing at a time holds the focus in that thing and dims the rest of the screen.

`Focus.confine(region, presses = true, holds = true, arrows = true)` holds the focus in `region` until the function
it returns is called:

- The arrows move only among what is in the region, by its layouts and the exits it states. An exit leading out of
  it goes nowhere, and where nothing lies that way the focus stays. Nothing is found by position.
- With the focus outside the region, any arrow lands in it (its entry, else the part last focused, else its first),
  and nothing else reaches what has the focus there: OK does nothing.
- `presses = false` holds back OK, a click and a tap in the region. `holds = false` holds back OK held (OK then
  presses at once, where presses are let), a long press, the secondary button and the menu key. With presses held back
  and holds let, a short OK does nothing and OK held still fires `event.hold`; its release is no press.
- `arrows = false` lets no arrow (nor Tab) move the focus in the region: it stays where it is. What the page itself
  focuses in it is still taken, so confine a container that stays (a menu's rows' parent) and the page may build its
  rows again and focus the new one.
- The focused part taken out of the region (a row built again, a card disposed) hands the focus to what took its
  place there, else the one before, else the region's entry or first, a turn later; never to nothing or out of it.
  The region itself taken off the screen holds nothing any more, and the focus moves on to what took its place.
- `focus()` on something outside the region is refused. So is the pointer at what was on the screen when the
  confinement began; what is put up afterwards (the note beside it) is pointed at as ever. The screen's key hooks
  (`Focus.onKey`) hear nothing while it holds; Back answers as ever.
- A dialog put up over it has the focus and the keys while it is up, and gives the focus back inside the region as it
  closes. A confinement over another holds until it is released, and the one under it then holds again.

`Spotlight.on(targets, radius, ring, margin)` dims the whole screen but for a hole round `targets` (one hole, round
them all, `margin` wider), and `release()` fades it out and takes it apart. The hole follows the targets as they move,
scroll and glide. Under the dim the pointer reaches nothing: a click, a tap, a hover or the wheel. In the hole it
reaches what is there. The dim is `Theme.backdrop` and the ring `Theme.accent` unless `shade` and `ringColor` are set.
Change `targets` to move the hole to the next stop without a flicker. Put the note up after the spotlight, so it is
above the dim. On a Roku the spotlight is a handful of nodes (four bands and a ring), and the hole is square under a
rounded ring; there and on the Apple TV no corner pieces are made.

NaboTV's stops, the card focused and the light on it:

```scala
val light = Spotlight.on(List(rail), radius = 14.0, ring = 3.0)
var held = Focus.confine(rail)                    // Browse: along the rail only
def stop(region: Component, presses: Boolean = true, holds: Boolean = true, arrows: Boolean = true): Unit = {
  held()
  held = Focus.confine(region, presses, holds, arrows)
  light.targets @= List(region)
}
stop(card, presses = false)                       // Hold: OK held opens its menu; a short OK does not open the title
stop(card, holds = false)                         // Open: OK opens it, and only that
stop(menuRows, presses = false, holds = false, arrows = false)  // Play: nothing but Back, the rows built again
stop(askNabo)                                     // Ask: any arrow from Home lands on it
held(); light.release()                           // done
```

The example's `demo=coach` walks the same stops (`probe=1` walks them itself).

## Rows and columns that fill the rest (`Component.flex`, `Fill`, `Panel`)

`Column` and `Row` (`VerticalLayout`, `HorizontalLayout`) put each child at its own size. A child with a `flex` above
0 is given the room left instead: where the column's height (the row's width) is its own, set or bound to what it sits
in, the other children keep their sizes and the filling child takes what they leave, less the padding and the gaps. So
a header that grows (a filter wrapped to a second line, a taller field) pushes the body down and shrinks it, and the two
never overlap; nothing is worked out from a guessed height. It is laid out again as the column is resized, as any child's
size changes and as a `flex` changes.

```scala
import everyui.component.{Fill, Panel}

// a filter over a tree that fills the rest of the panel
val panel = Panel(filter, tree, spacing = 8.0, padding = 12.0)    // = Column(8.0, 12.0)(filter, Fill(tree))
panel.size.width := host.size.width()
panel.size.height := host.size.height()
filter.size.width := panel.size.width() - 24.0
tree.size.width := panel.size.width() - 24.0
```

- `Fill(child, flex = 1.0)` sets `child.flex` and gives the child back, for use inside `Column(...)(...)` and
  `Row(...)(...)`. Several filling children share the room in proportion to their `flex` (1 and 2 take a third and two
  thirds). None is made smaller than nothing: where the others take all the room, a filling child has none.
- The layout sets the filling child's size along the column (or row), replacing whatever it was bound to. Its size
  across is its own, as for any child: bind it.
- A column sized to its children (`Column(...)` given no height, or a height bound to its children's) has no room left
  over to give, and its height would follow the very child it sized: a child with a `flex` keeps its own size there.
  Give the column its height to make the child fill.
- With no `flex` anywhere, rows and columns lay out exactly as before.
- A right-to-left row mirrors as it always has, the filling child included.

**A form that narrows.** A field follows its form both ways only when what it is bound to has a width of its own: the
card or the window, or a column whose width is bound to them. A column given no width is as wide as its widest child,
so a field bound to that column's width is bound to its own: the column grows with the field and the field with it,
and neither ever shrinks again, the fields left past the card's edge once the window narrows. Give the column its
width, or bind the fields past it:

```scala
form.size.width := card.size.width()                        // or bind each field to card.size.width() - 32.0
to.size.width := form.size.width() - 32.0                   // follows the card down to a phone's width and back
// not: to.size.width := Column(12.0, 16.0)(to, cc).size.width() - 32.0, a column sized to the field it sizes
fromRow.size.width := card.size.width() - 32.0              // a label and a field filling the rest of the row
fromRow.children ++= List(TextView("From"), Fill(from))
```

A row never puts a child on another line: where its children are wider than its box, they run past its edge, which a
box that draws itself cuts (`clipsToBox`), the words first in it wrapped between their words to give way (see "Words
kept to their box"). Links, chips or buttons that should go onto as many lines as they need are a flow
(`FlowLayout(gap, lineGap)`, its width bound to its box's). `demo=narrow` shows a form, a row of links and the same
links in a flow in a card that follows the window; with `cycle=1` its fields are bound to their column instead.

**A hidden child's room.** `visible := false` hides a child but keeps its place, as something that comes and goes (a
spinner, a badge) wants, so its neighbours don't move. With `collapses @= true`, a child takes no room while it is
hidden: it is left out of its column, row or flow, and out of its container's size, as a child with no size is, and it
takes its place back as it shows. A form's field shown only later then leaves no gap until it shows:

```scala
otherReason.collapses @= true
otherReason.visible := reason() == Reason.Other
```

### Masonry columns (`everyui.layout.MasonryLayout`)

`MasonryLayout(minColumnWidth, gap)` puts cards of different heights in columns, each card in the column that is
shortest when it comes, so the columns end close together. It makes as many columns as fit at least `minColumnWidth`
wide with `gap` between them (one, however narrow), shares the width equally, and makes each child a column wide. The
first column is at the start of the reading direction. The container lays it out again as its width changes and as a
card grows or shrinks (one unfolding), and grows to the tallest column. Tab, a screen reader, and Left and Right go
through the cards in the order they were added, whichever column each lands in; Up and Down go to the card above or
below in the same column.

```scala
clients.layout @= Some(MasonryLayout(minColumnWidth = 320.0, gap = 12.0))
clients.children ++= machines.map(m => new MachineCard(m))
```

### Seeing overlaps while building (`everyui.layout.Overlaps`)

`Overlaps.warn @= true` (off by default, and free while off) looks the screen over after each layout pass and every
second, and says once, through `scribe.warn`, each pair of siblings drawn over each other, with their kinds, boxes and
where they are; again only if their boxes change:

```
WARN overlap: TextArea (16,16 388x58) and VirtualList (16,62 388x622) in ProvidersPanel < Container < ui$
```

It reports any overlap between neighbours in a row, a column, a flow or a grid, and, among children an app places by
hand (a plain `Container`, or a kind of the app's own), two that overlap in part, neither wholly inside the other (a
picture behind words is layered on purpose). It leaves out what is hidden or has no size, what is marked as layered on
purpose (`Overlaps.allow(c)`: then neither `c` against its siblings nor the children it places by hand against one
another; a dialog's sheet, a map's pins and a graph's canvas are marked), and the parts EveryUI's own components place
by hand (a list's scrollbar over its rows). On a Roku only rows, columns, flows and grids are looked at.
`Overlaps.check(root)` looks now and answers the pairs. The example app turns it on with `overlaps=1` on the launch.

### Checking accessibility (`everyui.access.Access`)

EveryUI makes WCAG 2.2 AA its own concern, in stages. `Access` checks a screen against it, in development and in
tests, as `Overlaps` checks the layout. `Access.check(root)` returns what it finds, each an `AccessFinding` with
its rule, its component, how it falls short and where it is. `Access.warn @= true` (off by default, and free while
off) says each finding once through `scribe.warn` as the screen changes:

```
WARN access: name: Container (12,80 32x32) has nothing a screen reader can say for it in Toolbar < ui$
WARN access: contrast: TextView(Sent) (24,180 31x16) 2.9:1, #6b6b6b on #2a2a2a, under 4.5:1 in ChatRow < VirtualList
```

| Rule | What it finds | WCAG |
|---|---|---|
| `name` | Focusable or clicked, with nothing a screen reader can say: no `semantics` label, no words of its own or inside it, no alt, no tooltip | 4.1.2 |
| `role` | Clicked, with no role, so a screen reader does not say it is a button, a link or a switch | 4.1.2 |
| `keyboard` | Clicked, but neither it nor anything holding it is `focusable`, so the keys never reach it | 2.1.1 |
| `target` | Clicked, under 24×24, with another clicked thing within 24 of its middle | 2.5.8 |
| `contrast` | Words under 4.5:1 against what is drawn behind them (3:1 for large words and for icons), unless `disabled` | 1.4.3, 1.4.11 |
| `reflow` | Shown past the screen's left or right edge, outside anything that scrolls or cuts what it holds; the first part along only | 1.4.10 |
| `flash` | A motion of its own fading in and out more than three times a second over more than 21,824 square pixels | 2.3.1 |

What a screen reader is given for a component is `Access.nameOf(c)`: its `semantics` label; else its own words, a
picture's `alt` or a field's label; else its tooltip; else the words inside it in reading order, taking a part with
a label of its own by that label. A card whose words say what it is needs nothing more. Add a label only for what the
words do not show (`Semantics(label = "unread")` on a dot). Behind words is the theme's background, under the
backgrounds of what holds them and of what lies under them. Over a gradient or a picture, contrast cannot be told,
and nothing is said. Mark a component that meets a rule in its own way with `Access.allow(c, AccessRule.Target)`.
A browser check reads it once the app has called `Access.expose()` (on the web only, and harmless to leave on, since
nothing is looked at until a check asks). `window.everyuiAccess()` answers the findings as lines, "" for none, and
`window.everyuiAccessJson()` answers them as objects, `{rule, criterion, component, detail, where, left, top, width,
height}` each:

```js
const found = await page.evaluate(() => window.everyuiAccessJson());
expect(found).toEqual([]);
```

Motion follows what people ask for. Where less motion is asked for (`ReduceMotion`: the web's
`prefers-reduced-motion`, Android's animations off, an Apple TV's Reduce Motion), every animation EveryUI runs is at
its end at once: a scroll is where it goes, a pane is open, a row has faded in. That is every `AnimateIn`, the
task DSL's `to … in`. A pause (`sleep`) still waits. A busy glyph stands still and a busy ring stops turning, while a
`Spinner`, which is the loading itself, still turns. A motion an app sets on a component (`motion`) is its own to
leave off then; the check's `flash` rule finds one that fades in and out more than three times a second over more
than a small part of the screen.

Time follows what people need. `TimeLimits.factor` is how much longer than an app's own time people are to be given
to read or act: Android's "Time to take action", 1 elsewhere, or the app's own setting. A `Toast` stays that much
longer, longer again for a long message, and not while a pointer rests on it. A `TimeLimit(seconds, expired)` (in
`everyui.time`) is a time an app gives before something ends, such as a sign-in that lapses. It warns 20 seconds
before the end, scaled the same way, with a dialog ("Still there?", read out at once) whose "Keep going" starts it
again. `extend()` starts it again on whatever shows the person is there, `stop()` ends it with nothing run, and
`expired` runs only when the time runs out unanswered.

```scala
val session = new TimeLimit(15 * 60, () => signOut())
session.start()
ui.event.pointer.down.attach(_ => session.extend())
```

For reflow, check a screen at 320 across (`ui.size.width @= 320.0` in a test, or a browser window that narrow): what
the screen shows then must not run past its edges, and EveryUI's dialogs, menus, toasts and pickers fit. The device's
text size never leaves the app under 320 across (`UiScale.narrowest`). For target size, `target` holds a clicked part
to 24 by 24 or 24 apart (WCAG 2.5.8, AA); EveryUI's glyph buttons, check boxes and chips are larger, and on the web
a finger's tap a little outside one still reaches it (`tapSlop`), so a phone's 44 is met where the layout has no
room for it drawn.

Names and roles come by default. An app's own component that takes the focus and hears a click (a plain
`Container`, or a kind of the app's) is a button to a screen reader, with no `semantics` of its own. It is named
by the words it holds, in reading order, or by its tooltip where it holds none: on the web, and on the desktop,
where the name is worked out as it takes the focus. TalkBack reads what has the focus as a button by its words, as
before. EveryUI's own controls say what they are: a checkbox, a switch, a radio choice, a tab, a menu and its
entries (ticked or not, out of use or not), a select, and dialog and icon buttons. `semantics` is for what that
leaves out: another role (`Semantics("link")`), or meaning the words do not show (`Semantics(label = "unread")` on a
dot inside a card).

Where words on the screen name or describe a control, say so: `field.labelledBy @= Some(caption)` and
`button.describedBy @= Some(hint)`. A reader then relates the two (the web's `aria-labelledby` and `aria-describedby`,
AT-SPI's labelled-by and described-by on the Qt backend, Android's `labelFor`, JavaFX's `LABELED_BY` on the
desktop, which macOS reads as the title element and Windows as a field's name; JavaFX has no relation for a
description, so the describing words are said after the control's own help text there). The control keeps its own
name and description, so where nothing relates them it reads the same. A `TextInput`'s field is labelled by its
label already.

On a TV the focus is what is read: a Roku's Audio Guide is told, as the focus lands on a component, its name (else the
words of what labels it), what it is, how it stands and its description, then the words of what describes it
("Save, button. Saves your changes"), in EveryUI's own words in the app's language; tvOS's VoiceOver reads each
component's view by its name, role, state and description, and moves to what the focus lands on. Give a component
that says something its `semantics` there as everywhere, and its label and hint by `labelledBy` and `describedBy`.

A `VirtualList` is a list box to a screen reader, and its rows its options, each saying whether it is chosen. A
`RichList` is the same. A `Tree` is a tree of tree items, and a `VirtualTable` a grid of rows. The focus stays on the
list, and the row under its cursor is told as it moves: on the web as the list's `aria-activedescendant`, on the
desktop as the list's name, and on Android by TalkBack reading it out. A list is named by its label, not by its rows'
words: `list.semantics @= Semantics(label = "Inbox")`. A list a conversation or a log reads as says so itself
(`Semantics("list")`, as `Transcript` and `LogView` do), and its row under the cursor is read out as it moves.

The keys' focus is always seen. EveryUI's own controls draw it. An app's own focusable component that never asks
whether its focus is shown (`focusShown`) gets a ring in the accent round it while the keys move the focus: an
outline on the web, and the same shape on the desktop and Android. A component that draws its focus some other way
(on `focused`, or in a part of it) says so with `Focus.ownRing(c)`. Where a remote moves the focus the app draws it,
as a TV's screens are made to. Tab goes in the order the screen is built. The check's `order` rule finds a stop
that sits above the last in the same column, or before it in the same line, so build a screen in the order it reads.
A dialog holds the focus while it is up, and gives it back to where it was as it closes. A screen with a header or a
side bar on every screen puts a `SkipLink` last among its parts: Tab reaches it first, and Enter takes the focus past
them to the content:

```scala
children ++= List(header, sidebar, content, new SkipLink(content))
```

A component's state reaches a screen reader with it. `disabled` is said as out of use, and `invalid` (a component's
"Enter an email address", "" while nothing is wrong) as wrong, with why after its description: on the web as
`aria-invalid` and its description, on Android as TalkBack's error, and on the desktop in the help text. The words are
read out at once as they come while the focus is in it. A `TextInput` passes them to its own field and draws its edge
and label in the theme's danger. The words are still to be shown, for those who see the screen: a `Notice` beside the
field reads them out wherever the focus is. `updating` marks a part that is being filled or worked out (`aria-busy`,
and "busy" on Android and the desktop).

What a part of the screen says can be read out as it changes, as a status line, a count of results or an error is.
`liveRegion @= Live.Polite` reads its name (its label, else the words inside it) when the screen reader next can, as it
comes on the screen with something to say and each time that changes. `Live.Assertive` cuts in. Nothing is read while
it is hidden or `updating`, and it is read again once shown. It works the same on every platform, through the
platform's announcement (two hidden live regions on the web, TalkBack's announcement on Android; JavaFX has none to
make, and a Roku and an Apple TV read nothing out yet), so a part that comes with its words already in it is read
too. `LiveRegions.say(words, how)` reads out words that are on no part, and
`LiveRegions.announced` passes on everything read out, for a log or a test. EveryUI's own parts take part: a `Notice`
is a polite live part (set it to `Live.Assertive` for an error that stops the user), a `Toast` is read out as it shows,
`Spinner.centred` is a progress bar read out as "Loading…", and a `ProgressBar` says how far it is as a percentage.

```scala
val results = TextView("")
results.liveRegion @= Live.Polite
results.content := found().size.toString + " results"
email.invalid := (if (tried() && !valid(email.value())) "Enter an email address" else "")
```

## Customising components (`everyui.seam`)

A component's behaviour is a seam plus defaults: EveryUI's own look, keys, actions and rules are the default values of
seams the app can change, for every component of a kind at once or for one alone, without waiting on EveryUI. The
kinds of seam are the same everywhere (`everyui.seam`), and the member names follow one rule: the app-wide value is on
the companion or `Theme` (`X.defaults.y`, `Theme.lighting`), the instance's is `y`, and an instance follows the app's
until it is given its own.

| Seam | What the app changes | Shape |
|---|---|---|
| Token | a design value every kind reads | `Theme.shape`, `density`, `typeScale`, `elevation`, `focusLook`, `lighting`, `monoFamily`; `Icons.close`, `Icons.copy`, … |
| Policy | a behaviour, timing, size or rule | `x.y @= value`, `x.y.reset()`; a `Presenter` replaces how something is shown, a `Registry` adds entries by key |
| Part | what is drawn for a part | `part.render @= (ctx => mine(ctx))`, `part.decorate("id") { (ctx, drawn) => … }` |
| Slot / Stack | the app's content in a place | `slot @= (ctx => Some(view))`; `stack.add(StackItem("id", ctx => …), before = "other")`, `stack.remove("id")` |
| Actions | buttons and menu entries on a part | `actions.add(ActionProvider("id", ctx => List(Action.now("id", "Words")(() => …))))`, `actions.remove("id")` |
| Keys | a kind's keys | `X.keys.rebind("id", Chord(…))`, `x.keys.unbind("id")`, `x.keys.add(KeyCommand(…))`; a dialog's own shortcuts with `Modal.keymap(panel)` (see Keys) |
| Signal | hear what happened, or take it over | `x.chosen.attach(…)`; `x.chosen.intercept @= Some(e => Handled.Yes)` |

Where an action shows is one rule for every list of them (`Placement`, `Actions.placeOf`): where it says (`Inline`
always shown, `Hover` while the pointer or the focus is on the part, `Menu` in its ⋮ and context menu); an action that
says nothing (`Placement.Default`, what `Action.now` makes) goes where its list puts its actions (`Actions.natural`: beside
a message, in a Markdown block's corner, in the composer's "+" menu, on a paused queue's line, on a queued message's
chip), or in the menu where its provider's id starts "menu."; a part without that place offers it in the nearest it has
(a block or a chip, which have no menu, shows it; the "+" holds it), so nothing is dropped. `actions.shown(ctx)` and
`actions.menu(ctx)` are the two sides.

Tokens start at today's look: a role left None (`Shape.card`, `FocusLook.ring`, `TypeScale.body`) is drawn as
EveryUI draws it, and a scale of 1 changes nothing. Set them by platform or by app as the app starts:

```scala
Theme.shape @= Shape(card = Some(10.0), dialog = Some(10.0))
if (Platform.remoteNavigation()) Theme.typeScale @= TypeScale.tv
Icons.close @= MaterialIcon.named("cancel").get
```

Every built-in kind reads them: its corners by role (`Shape`: a card's, a button's, a dialog's, a chip's, a
menu's, a field's, an overlay's, a menu's lit row's (`menuRow`, a menu's and a completion list's); a corner of
no role, a highlight or a handle, follows `scale` alone), its paddings, gaps and row heights (`Density`), its
words by role (`TypeScale`: `caption` 11 points and less, `small` 12 and 13, `body` 14 to 16, `title` 17 up),
its shadows (`Elevation`), its code face (`monoFamily`), how faint what is out of use is (`Theme.dim`, `Dim`:
`disabled`, `faint`), how see-through everybody else's bubbles and the code wash are (`Theme.bubbleOpacity`,
`Theme.codeOpacity`, the same value as `MarkdownView.codeOpacity`) and its glyphs (`Icons`). A component reads
them as it is made, so set them before building anything; what is already on screen keeps the look it was made with.

A kind with a bundle of sizes has them as one value, its look, worked out from the tokens and followed as they
change, until the app gives its own: `SectionCard.defaults.look` (`SectionCardLook`), `Menu.defaults.look`
(`MenuLook`, from `Menu.textSize`), `DialogPanel.defaults.look` (from `DialogPanel.textSize`), `VirtualList`'s
(`ListLook`), `RichRow`'s, `VirtualTable`'s (`GridLook`), `DataTable`'s, `TabBar`'s, `SearchField`'s, and the chat's
`Transcript`, `MessageView`, `ActivityView`, `WorkingView`, `QueueChip` and `QuickReplies`, and Markdown's block
actions (`BlockActionBar`). A button's style where it is not given is
`Button.defaults.style` (Tonal):

```scala
Theme.shape @= Shape(card = Some(10.0), button = Some(10.0), dialog = Some(10.0), chip = Some(10.0), menu = Some(10.0))
Theme.dim @= Dim(disabled = Some(0.45))
Menu.defaults.look @= Menu.defaults.look().copy(inset = 8.0)   // every menu's rows set in 8 from its edge
Button.defaults.style @= ButtonStyle.Outlined
```

The components move onto these seams a few at a time; where one has its seam, its section here names it. A seam the
app sets nothing on costs nothing.

**Worked example: when a row is lit.** Every list, table, picker, menu, tab strip and calendar draws its cursor by one
rule, `Lighting`. EveryUI's own, `Lighting.keys`, lights the cursor only once the keys move it where a pointer is used
(a menu a click opened shows nothing lit), and always on a television. An app that wants the cursor lit wherever the
focus is, however it came, says so once, or for one component:

```scala
Theme.lighting @= Lighting.focus                         // every list, table, picker, menu, tab strip and calendar
menu.lighting @= Lighting.keys                           // this menu keeps EveryUI's rule (a submenu follows it)
table.lighting @= Lighting(Lighting.keys.cursor, hover = false)   // and this table shades no row under a mouse
menu.lighting.reset()                                    // following the app's again
// or a rule of its own: lit wherever the focus is, but only once the app's tour is done
Theme.lighting @= Lighting((focused, keyed) => focused && (keyed || tour.done()))
```

An app's own component takes part the same way: give it a Policy that follows the Token
(`val lighting = own(Policy.follow(Theme.lighting))`) and keys as commands:

```scala
object Board {
  val keys: Keys[Board] = Keys(new KeyCommand[Board]("board.flip", () => Words("board.flip"), List(Chord("F")),
    b => Some(() => b.flip())))
}
class Board extends Container {
  val keys: Keys[Board] = Board.keys.derive()
  override def keysFor(e: KeyEvent): Option[() => Unit] = keys.find(e, this)
}
Board.keys.rebind("board.flip", Chord("R"))    // every board
board.keys.unbind("board.flip")                // this one: F passes on to what it is in
```

The controls read the lighting too: a `Button`, a `Select`, a time's wheel, a `SectionCard`'s header, a
`StackedPane`'s header and a table's headings are lit by `Theme.lighting` (a table's headings by its list's), so
`Lighting.focus` lights them wherever the app or a click put the focus, and `hover = false` stops a resting mouse
shading a button, a card's header or a pane's header.

**How the focus is drawn: `Theme.focusLook`.** Every built-in focus drawing reads one `FocusLook`: a field left None is
each kind's own (a button's 2.5 accent ring, a row's lit fill, a menu's current choice half lit), `Some` gives every
kind that value. The kinds that ring their focus (buttons, fields' faces, chips, switches, wheels, a card's header)
take `ring` and `ringWidth`, and `fill` under the ring (`fills = false` keeps their own ground, the ring alone);
rows, cells, tabs and a menu's entries fill only, in `fill`; a menu's current choice is half lit in it. The ring the
platform draws round an app's own component (`Focus.ring`: a browser, Qt, the desktop, Android) takes the colour, the
width and `ringOffset`; so do EveryUI's own kinds and what `Focus.decorate` rings, which draw the ring that far outside
the part, a ring of their own (set it as the app starts: a kind reads it as it is made). An app's component that would
draw its focus by hand asks for the look instead, on every platform, a television's too:

```scala
// NaboTV's look, every button, row, menu and tile at once
Theme.focusLook @= FocusLook(ring = Some(Color.fromHex("00e5ff")), ringWidth = Some(2.5),
  fill = Some(Color.fromHex("1a2a4f")))
Focus.decorate(tile)                                         // ringed and filled where its focus is lit
Focus.decorate(card, on = Some(card.poster))                 // the poster ringed, for the card's focus
Focus.decorate(pill, own = () => Theme.text(), ground = () => Theme.accent())   // on the accent, ringed in words
```

The look's `ink` colours the glyphs and words a kind lights for the focus (an icon button's glyph, a tab's words),
so they read on the look's fill; a text scroll's rail and a split's rule take the ring's colour and width, and a
slider's halo the fill.

The look's `glow` (a `Shadow`) is cast by every kind that rings its focus while its ring shows, and by what an app
has decorated; `grow` draws a decorated component larger under the focus (never on a Roku, which blurs what it scales).
Both add to what a part draws, so set them as the app starts: a part reads them as it is made. `decorate`'s `over` rings a
card over what it holds (a layer of its own, kept its last child) rather than on its edge, under a poster that fills
it; `rings = false` draws the fill alone, `glows = false` the ring without the light, and `grow` is the card's own:

```scala
// NaboTV's Tile, retired: the navy, a cyan ring over the poster and a cyan glow, an avatar grown
Theme.focusLook @= FocusLook(ring = Some(cyan), ringWidth = Some(2.5), fill = Some(navy),
  glow = Some(Shadow(0.0, 0.0, 16.0, cyan.withAlpha(0.45))))
Focus.decorate(tile, over = true)                            // after what it holds
Focus.decorate(avatar, over = true, grow = Some(1.15))
Focus.decorate(menuRow, rings = false)                       // the navy alone
```

**What the first arrow does: `firstArrow`.** In a menu or a picker a click put up, its cursor unlit, the first arrow
either lights the entry the cursor is on (`FirstArrow.Lights`, a menu's) or moves on from it (`FirstArrow.MovesOn`, a
picker's: Enter chooses that row lit or not). `Menu.defaults.firstArrow`, `FilterPicker.defaults.firstArrow`, and
each one's own `firstArrow` (a submenu follows its menu's).

**How it goes up: `presentation`.** A menu, a picker, a date field's calendar, a time field's picker, a select's
choices and a dialog go up as their `presentation` says, a function of an `OverlayAsk` (the form the call asked for,
whether a finger opened it, whether it fits where it would drop, the screen's width) to an `OverlayForm`: `Drop`,
`Sheet` (the one sheet, `OverlaySheet`: from the foot of the screen with a grip to drag it down by), `Centred` or
`Full`. EveryUI's own ways are the defaults: a menu drops (a finger's too tall for its place as a sheet; a remote's
centred), a picker is centred a fifth of the way down, a date's calendar drops from the field where it is typed in
and the screen is 600 wide (else a dialog), a time's picker and a dialog are centred, and a select steps through its
choices in place (`Select.inPlace`; on the web the page's own `<select>`, its list the browser's). Each kind's is
`X.defaults.presentation` and its instances' `presentation`. A select given a presentation of the app's puts its
choices up as a menu in that form on every platform, the web included: there the browser draws the page's list, which
no presentation reaches, so the page's select is put by (EveryUI draws the chosen option's words, as elsewhere, in its
font), and comes back once the presentation is EveryUI's own again:

```scala
Menu.defaults.presentation @= (a => if (a.finger) OverlayForm.Sheet else a.asked)   // every finger's menu a sheet
DateField.defaults.presentation @= (_ => OverlayForm.Centred)                        // always in a dialog
select.presentation @= (_ => OverlayForm.Sheet)                                      // its choices as a sheet
```

A picker and a dialog have nothing to drop from unless they are opened with one: given an `anchor` (the button that
opened them), a `Drop` goes under it as a menu does (over it where below has no room, `OverlayDrop`), and `fits` says
whether it would; without one a `Drop` goes up `Centred`.

Every sheet, a menu's, a picker's and a dialog's, is as wide as the screen up to `OverlaySheet.widest` (640; the
same value as `Menu.sheetWidest`).

```scala
FilterPicker.defaults.presentation @= (a => if (a.fits) OverlayForm.Drop else OverlayForm.Sheet)
models.open(anchor = Some(modelButton))                    // under the button
rename.presentation @= (_ => OverlayForm.Drop)
rename.open(anchor = Some(renameButton))                   // a dialog as a popover
```

**Focus hand-offs.** Where the focus goes when what had it leaves the screen (a rail rebuilt) is a container's
`focusSuccessor` (`FocusSuccessor.nearest`, what took its place by where it was, by default; `FocusSuccessor.first`;
or the app's own, given the container and what left); where it goes back as a dialog, a menu or a picker closes is
its `returnFocus` (`ReturnFocus.before` by default); `Container.defaults` holds the app's for both. `Focus.settled`
says where the focus came to rest, once, a turn after the moves that brought it: for work that need not happen as the
focus moves (a backdrop following the card, a preview), and on a Roku must not.

```scala
rail.focusSuccessor @= FocusSuccessor((box, gone) => cards.find(_.key == keyOf(gone)))   // the same card again
dialog.returnFocus @= ReturnFocus(_ => Some(list))
Focus.settled.attach(c => backdrop.show(artOf(c)))
```

## General components

Each glyph of the bundled Material Icons is a `lazy val` of `everyui.font.MaterialIcon` (`MaterialIcon.Home`), and
`MaterialIcon.all` lists every one, 2,234 of them, in the face's order (by name), for an icon picker's "show more".
`MaterialIcon.named(name)` finds one by the face's name ("local_shipping"), None for a name it does not have, so a
choice is stored as `icon.name` and drawn again from it. Both are made the first time either is asked for, so an app
that never asks pays nothing. A web bundle that reaches them still starts with only the glyphs its code names; the rest
of the face is a file of its own, which the browser fetches only when it first draws one of them (`WebGlyphs.Reached`,
under the faces below). A name the face lists twice is at its first codepoint, as its `lazy val` is.

```scala
val picked = MaterialIcon.named(settings.icon).getOrElse(MaterialIcon.Folder)
val more = MaterialIcon.all.filter(_.name.contains(query))
```

An icon that is at work says so itself, with no ring drawn over it. `busy @= true` on an `IconButton` or any
`MaterialIconView` moves the glyph, run by the platform as any `motion` is. A glyph that is itself a turning symbol
(Sync, Autorenew, Refresh, Loop, Cached, the Rotate ones, HourglassEmpty: `BusyMotion.of`) turns once every 1.3
seconds, and any other breathes, its opacity easing down to a third and back every two seconds. `busyMotion` (on the
glyph: `IconButton.icon.busyMotion`) holds it to `BusyMotion.Spin` or `BusyMotion.Breathe`; `Auto`, the default, goes
by the glyph. A glyph's own motion (a `Spinner`'s turn) and its strength come back once it is set back.
Where less motion is asked for (`ReduceMotion`), it stands still instead. An `IconButton` then shows its glyph whole
in the accent, and a bare glyph at half strength. A busy `IconButton`'s tooltip and its name to a screen reader add
"busy" (`Words.busy`, in each language): "Queue, busy".

A `Button`'s `busy` (a save under way) turns a spinner in its glyph's place, or before its words where it has none,
made the first time it is busy. A press does nothing until it is set back, and a screen reader hears "Save, busy" (the
web's `aria-busy`).

An `IconButton`'s `badge` hangs over its top corner at the reading direction's end: `Some("3")` (or "9+",
`everyui.push.Badge.text`) a count in a pill, `Some("")` a dot, None nothing, in `badgeColour` (the accent unless set).
It is part of the button, drawn past its box: the pointer over it is over the button (its hover and cursor), a click
on it presses the button, and a screen reader hears one control with the count after its name ("Queue, 3"). A pill an
app places over a button from beside it is none of these; one inside a component of the app's own that is not an
`IconButton` (a rail's tile) gets them as its child, with the component's `clipsToBox @= Some(false)` so it is drawn
whole.

```scala
val queue = new IconButton(MaterialIcon.Queue, "Queue", () => openQueue())
queue.busy := agents.working()
queue.badge := (if (waiting() > 0) Some(Badge.text(waiting())) else None)
```

Beyond the core components (`Button`, `Dialog`, `Table`, `ScrollContainer`, and so on), `everyui.kit` has these:

- `TabBar` and `TabItem`: a strip of tabs, fixed (`TabBar(List(key -> label), current, width)`) or open-ended
  (`add`, `remove`, closable tabs, the `closing` channel), with `icon` and `marker` slots beside each label. `add(key, label, closable,
  at = i)` puts a tab at a place and `addAfter(key0, key, label)` beside another (a diff by its file); closing the tab
  shown shows the one now in its place, else the one before; a middle click closes a closable tab.
  `add(…, lead = TabLead.Person(p))` leads a tab with somebody's avatar (a conversation with an agent), and
  `TabLead.Icon(i)` with an icon (a file's type); `TabLead.None` by default, as before. A tab's `busy` and `busyDetail`
  Vars turn the busy ring (below) around its avatar, the avatar keeping the ring's room so the label never moves;
  right to left the lead is at the label's right. A tab's `lead` is a `Var[TabLead]`, changeable once it is made as its
  `label` is (`tab.lead @= TabLead.Person(renamed)`, or through `TabGroups.tab(k)` for a group's tabs, the groups'
  `lead` answering the same for tabs made later): a person for a person (a new name, a new portrait) and an icon for an
  icon show in the view they had, the tab exactly as wide; another kind is made afresh, the old view taken apart, and
  the tab widens or narrows by the difference (an avatar's room is 20 px and the ring's outset on each side, an icon
  18 px, and None has neither nor the 6 px gap after it). `leadView` is the view leading it now.
  `tabMenu` (`String => List[MenuItem]`, empty by default) gives a tab a context menu: the secondary button opens it
  at the pointer (keeping the browser's own away only where there is one), the menu key, Shift+F10 and OK held drop it
  from the tab. The bar is read as a tab list and each tab as a tab. Where the tabs overflow, the tab shown is scrolled
  wholly into view, label and close button with `revealMargin` (16 px) either side, as it is shown, opened, moved or
  renamed and as the bar narrows, never under the "+" or `trailing`, where the scroll ends.
  Home and End go to the first and the last tab, Alt+Shift with the arrow along the bar moves the focused tab one
  place that way (the browser keeps Ctrl+Shift+Page Up and Down for its own tabs), and Delete closes a closable tab
  as its close button does. A closable tab whose `tabMenu` is empty has a menu of Close, so the keys reach it.
  A closable tab's close button closes from a target round its × (`closeTarget`, a `TabClose`), 24 px square with a
  fine pointer and 44 without one, over the tab's padding so the tab is no wider: a click in it closes, anywhere else
  on the tab shows the tab. What it draws is 20 px round the × either way, clear of the words. A hovering pointer over
  it lights a round plate in `Theme.controlLit` and brightens the glyph, as the bar's `lighting` lets a resting
  mouse; a press, a finger's too, shows the plate until it lifts, and a finger leaves nothing lit. Tab reaches it after
  its tab where keys drive the app, ringed as the app's focus look says (`Focus.decorate`), and Enter or Space closes;
  a remote's arrows pass it. It is made only once the pointer or a press comes to it or its tab has the focus.
  `addMenu` (`Option[() => List[MenuItem]]`, None by default) puts a "+" after the last tab, as a browser's new-tab
  button, that drops the menu it makes afresh each time: just after the last tab, and kept at the bar's end while the
  tabs scroll before it once they overflow (at the left end, right to left). A click, a tap (a 48 px target), Enter,
  Space and OK open it under the "+" (a panel in the middle of the screen on a television), and so does Down where a
  keyboard drives the app; it closes as menus do, the focus going back where it was or where the chosen entry puts
  it. The arrow onward from the last tab (Right, or Left right to left) and Tab reach it, and the arrow back returns
  to the last tab. `addLabel` (default "New…", `Words("tabs.add")`) is its tooltip and its name to a screen reader.
  Its glyph is muted as a tab's close button is, brightening on a plate under the pointer, and it is lit as a tab is
  while focused. With `addMenu` None there is no "+" and the bar is exactly as it was.
- `TabGroups[K]`: tabs in groups split across and down, as an editor splits its files (below).
- `Toast.show(words, seconds, top, margin)`: one short message at a time. Each one's words pass through
  `Toast.shown` (a `Channel[String]`) as it shows, for the app to keep: `RemoteLog.install(toasts = true)` sends them
  to the server's log as warnings ("toast: ..."), so a message gone in seconds can still be read.
  Where toasts go is the app's to say once, not each call's: `Toast.placement` (a `Var[ToastPlacement]`,
  `ToastPlacement.Bottom` by default, or `ToastPlacement.Top`, or `ToastPlacement(top, margin)`) is what `show` uses
  when its own `top` and `margin` are not given. `Toast.topInset` is how far down a top toast starts at least: bind it
  to the app's header (`Toast.topInset := header.size.height()`); the system's bars and a camera's cutout are already
  outside the screen the app is laid out in (`Platform.safeArea`), so it is only what the app puts there.
  `Toast.keepClear(component)` keeps toasts clear of a component while it is on the screen (shown, in a container
  under `ui`): a bottom toast rises above it and a top toast sits below it, `Toast.clearance` (8) away, following its
  size and place as they change (a composer growing a line). Whether it counts at the head or the foot is where its
  middle is; of several at the foot a toast clears the highest, and of several at the head the lowest. It ends as the
  component is taken apart (`dispose`), or by the function `keepClear` returns. A tap on a toast closes it, and so does
  a swipe toward its edge (down at the foot, up at the head); a screen reader activates it to close it. A toast with an
  action keeps a tap for its button, still closes on a swipe, and has a close button after the action (where a
  pointer or a finger is used, not on a television). A toast never takes the focus, and on a television nothing
  changes unless the app sets a placement.
  An app that shows messages its own way (a notice dropping from its bell) sets `Toast.presenter`
  (`Var[Option[ToastRequest => Unit]]`, None by default): while it is set every `Toast.show`, EveryUI's own included
  ("Copied", "Saved", an export's count), goes to it and Toast draws nothing. A `ToastRequest` carries the `words`, the
  `seconds` the call asked for, `lasts` (how long it is to stay: longer for long words, `TimeLimits`, and four seconds
  more with an action, two more for an error, as Toast's own), `top`, the `action` (its words and what it does) and
  the `tone`. `Toast.show(words, tone = ToastTone.Error)` says what a message is: `Info` (the default), `Success`,
  `Warning` or `Error`; Toast's own draws all but Info with a bar of the theme's success, warning or danger colour at
  its start. `Toast.shown` still hears
  each message and a screen reader still reads it out, so the presenter need not. Set back to None, Toast shows them
  again.

  ```scala
  Toast.placement @= ToastPlacement.Top          // every toast at the head, under the header
  Toast.topInset := header.size.height()
  Toast.keepClear(composer)                      // and above the composer, while it shows
  Toast.show("Copied")                           // where the app said
  Toast.show("Archived", action = Some("Undo" -> (() => unarchive(thread))))
  ```
- `AsyncPress(spin, minSpin = 0.5)`: a press that runs slow work, with a delayed spinner, and failures toasted. The
  spinner (`spin(true)`, the app's own: a button swapped for a `Spinner`, say) shows only once the work has run
  `AsyncPress.spinAfter` (0.4 s), so quick work looks instant, and once shown stays at least `minSpin` seconds (Material's
  half second), so work ending just after it shows does not flash it for a frame. The work's answer applies at once (its
  failure toasted, the button pressable again); only `spin(false)` waits out the rest. A press while it is still up keeps
  it spinning for the new work. `running` says whether work is in flight, `spinning` whether the spinner is up. A
  dialog's async button (`DialogAction.async`) spins the same way.
- `Spinner` and `Ring`: an indeterminate spinner and a determinate dial.
- `LazyRows`: a long list made as it is scrolled toward.
- `Turns`: work split over frames.
- `TextView.line`: one line that closes up when it is empty.
- `TextScroll`: text scrolled with the arrows.
- `ImageViewer`: pictures shown full screen, one at a time, zoomed and moved about, on black to the window's edges.
- `Mirror`: parts placed by hand, mirrored for right-to-left languages.
- `TextOutline.overPicture` and `TextOutline.overPictureLight`: edges for text over pictures.

## App chrome

Pieces most apps need around their content, each in a package of its own. They work with a pointer, a keyboard and a
remote alike, and take their words from the app (or from `everyui.i18n.Words` for OK, Cancel and the like).

### SplitPane (`everyui.split`)

Two parts side by side, or one over the other with `vertical = true`, and a handle between them that a pointer drags.
`ratio` is the first side's share (0 to 1): pass a Var the app keeps and saves. Each side keeps to its minimum
(`minFirst`, `minSecond`) while there is room for both. The `collapsible` side folds away on a double-click on the
handle, when dragged most of the way past its minimum, or by `toggle()`, and comes back at its ratio. The arrows cross
from one side to the other, and a split can be a side of another.

```scala
import everyui.split.{SplitPane, SplitSide}

val sidebar = Var(Platform.setting("sidebar").toDoubleOption.getOrElse(0.25))
sidebar.attach(r => Platform.saveSetting("sidebar", r.toString))
val split = new SplitPane(tree, new SplitPane(editor, console, vertical = true, ratio = Var(0.7)),
  ratio = sidebar, collapsible = Some(SplitSide.First))
split.size.width := ui.size.width()
split.size.height := ui.size.height()

Keymap.global.add("sidebar.toggle", "Toggle sidebar", Chord("B", primary = true)) { split.toggle() }
Keymap.global.add("sidebar.grow", "Wider sidebar", Chord.parse("Primary+Alt+ArrowRight")) { split.grow() }
Keymap.global.add("sidebar.shrink", "Narrower sidebar", Chord.parse("Primary+Alt+ArrowLeft")) { split.shrink() }
```

The keys reach the handle, between the two sides in Tab's order, except where a remote moves the focus. The arrows
along it move it by `step`, Shift or Page Up and Page Down by four, Home and End to either end, and Enter folds. A
screen reader hears it as a divider at the first side's share. A click on it leaves the focus where it was.
Split across, the first side is at the start of the reading direction: on the right in a right-to-left language
(`Direction.rtl`), with the drag and the arrows mirrored.

A side can keep a length in pixels instead of a share, as an editor's sidebar keeps its width when the window is
resized: `length = Some(SplitSide.First -> width)`, `width` a Var the app keeps and saves, which a drag writes. As the
split grows or shrinks that side keeps its length and the other takes the change, the minimums still holding (a
window too narrow for both shows the side shorter, and the length kept comes back as it widens); `ratio` is not read.
`maxFirst` and `maxSecond` cap either side, in either kind of split (no cap unless set). A double-click still folds the
collapsible side, which comes back at its length.

```scala
val sidebar = Var(Platform.setting("sidebar").toDoubleOption.getOrElse(280.0))
sidebar.attach(w => Platform.saveSetting("sidebar", w.toString))
val split = new SplitPane(tree, editor, length = Some(SplitSide.First -> sidebar), collapsible = Some(SplitSide.First))
split.minFirst @= 180.0
split.maxFirst @= 480.0
```

### ResizeHandle (`everyui.split`)

The edge of a part an app lays out by hand (a sidebar between a tool rail and the main area), dragged to make the part
wider or narrower: the same handle as SplitPane's (`SplitHandle`), so it drags the same way, lit under the pointer,
with the resize cursor, 8 across for a pointer and 20 for a finger. `length` is the part's width (its height at its
top or bottom) in pixels, a Var the app keeps and lays the part out by, so the part keeps its width as the window
changes; it is kept between `min` and `max` (`minLength`, `maxLength`). `edge` is which edge of the part it is on, and
dragged away from the part it grows: `ResizeEdge.End` for a sidebar at the start (its left right to left, where the
drag is mirrored too), `Start` for a panel at the end, `Bottom` or `Top`. Given `collapsed`, a double-click folds the
part and back, as a drag most of the way past `min` does, and a drag out from the folded edge brings it back; the app
hides the part while it is folded. The keys reach it, except where a remote moves the focus: the arrows along it
move it by `step` (24), Shift or Page Up and Page Down by four, Home and End to `min` and `max`, and Enter folds.
The app places it, its middle on the edge:

```scala
import everyui.split.{ResizeEdge, ResizeHandle}
import everyui.kit.Mirror

val width = Var(Platform.setting("sidebar").toDoubleOption.getOrElse(280.0))
width.attach(w => Platform.saveSetting("sidebar", w.toString))
val folded = Var(false)
val edge = new ResizeHandle(width, min = 180.0, max = 480.0, collapsed = Some(folded))
val shown = Val(if (folded()) 0.0 else width())
sidebar.size.width := shown()
sidebar.visible := !folded()
edge.size.height := ui.size.height()
// from the reading direction's start: on the right in a right-to-left language
Mirror.place(sidebar, () => ui.size.width(), () => rail.size.width())
Mirror.place(edge, () => ui.size.width(), () => rail.size.width() + shown() - edge.size.width() / 2.0)
Mirror.place(main, () => ui.size.width(), () => rail.size.width() + shown())
main.size.width := ui.size.width() - rail.size.width() - shown()
```

### StackedPanes (`everyui.split`)

Panes one over another, each under a header that folds it away, as an editor's sidebar stacks its explorer's sections
(Folders over Conversations). A `StackedPane` is a title, an optional `icon`, header `actions` (`RichAction`s, as a
`RichList`'s) and its content; `collapsed` and `weight` are Vars the app keeps and saves. The open panes share the
height the headers leave by weight, none shorter than its `minHeight` (60 unless set) while there is room; the one left
open has it all; with every pane folded the headers stack at the top. A handle sits under each open pane that has an
open one somewhere below it, and drags the room between the two, kept to both minimums: what it leaves is written
back to the weights (each open pane's set to its share, their total kept), so a folded pane opens again at its own
weight. Folding and opening glide (`glide`, 160 ms; 0 for none), at once at `Quality`'s Minimal.

```scala
import everyui.split.{StackedPane, StackedPanes}
import everyui.list.RichAction

val folders = new StackedPane("Folders", fileTree, collapsed = kept.foldersClosed, weight = kept.foldersShare)
folders.icon @= Some(MaterialIcon.Folder)
folders.actions @= List(RichAction(MaterialIcon.CreateNewFolder, "New folder", () => newFolder()),
  RichAction(MaterialIcon.UnfoldLess, "Collapse folders", () => fileTree.expanded @= Set.empty))
val chats = new StackedPane("Conversations", conversations, collapsed = kept.chatsClosed, weight = kept.chatsShare)
chats.icon @= Some(MaterialIcon.Forum)
chats.actions @= List(RichAction(MaterialIcon.Add, "New conversation", () => startChat(), shown = true))
chats.minHeight @= 120.0
val sidebar = new StackedPanes(Vector(folders, chats))
sidebar.size.width @= 280.0
sidebar.size.height := ui.size.height()
```

- A click or a tap on a header folds the pane or opens it; so do Enter and Space with the header focused. A header
  reads as a button with its open state (`aria-expanded` on the web), and the content as a region named by its title.
- Actions sit at the header's end, the title cut short of their room: each shows while the pointer is over the header
  or the focus is in it, always where it says `shown`, and always on a touch screen. A click on one runs it and folds
  nothing. Right (Left, right to left) from a header goes onto them one by one, Enter runs one, Left goes back.
- Down from a header goes into its pane's content where it is open and holds something to focus, else to the next
  header; Up goes to the content of the pane above (where the focus last was there) or its header. Out of a pane's
  content, Up goes to its header and Down to the next. Past the first and the last header the arrows are left to what
  the stack is in (`exitFocus` on it). A pane folded with the focus in it hands the focus to its header.
- On a touch screen the headers are 44 tall and a handle reaches 17 into the header under it for a finger (a tap there
  still folds that header); with a mouse it is 6 across and shows the row-resize cursor. Right to left, the chevron,
  icon and title start from the right and the actions sit on the left.

### Menu (`everyui.menu`)

A list of choices: a context menu at the pointer (`Menu.at`), a menu dropped from a button (`Menu.below`), or a panel
in the middle of the screen under a title (`Menu.show`, what a remote wants). A `MenuItem` has a label, an action, an
optional icon, a line of detail, a shortcut hint (a keymap `Chord`) or a note, and may be disabled, dangerous,
checkable or a submenu; `MenuItem.separator` is a rule. Up and Down move round the entries that can be chosen, Home
and End go to the first and the last, a letter (or letters typed together) goes to the next entry they begin, the same
letter again on to the one after, and OK, Space or a click chooses (every menu closes, then the action runs). Right
opens a submenu (so does the pointer resting on its entry for `Menu.hoverDelay`) and Left, Back or Escape closes it,
and the pointer resting on an entry focuses it; over
the menu under an open submenu, another entry switches submenus and a plain one closes it, and a click outside every
menu closes them all. The focus goes back where it was. In a right-to-left language submenus open to the left, and Left and Right swap.
`Menu.context` wires a component's secondary click (`event.pointer.menu`, the new `PointerKind.Menu`; a long press on
Android), the menu key and OK held on a remote.

```scala
import everyui.menu.{Menu, MenuItem}

Menu.context(fileRow) {
  List(
    MenuItem("Open", () => open(file)),
    MenuItem.command(Keymap.global("file.rename").get),      // its label and its chord as the hint
    MenuItem.separator,
    MenuItem.sub("Copy", List(MenuItem("Path", () => copy(file.path)), MenuItem("Name", () => copy(file.name)))),
    MenuItem.check("Pinned", file.pinned, on => pin(file, on)),
    MenuItem("Delete", () => delete(file), MaterialIcon.Delete, danger = true))
}
moreButton.event.click.attach(_ => Menu.below(moreButton, items))
Menu.show(items, "Sort by")          // a television's menu
Menu.textSize @= 18.0                // set once, larger on a television
```

A box ticked before something else in the menu is picked keeps the menu open: `MenuItem.toggle(label, on, toggle)`
is ticked as the `Val[Boolean]` `on` is, and choosing it (a click, OK, or Space) hands `toggle` the other of `on`
and leaves the menu, and any it is in, open, the focus on it. The tick follows `on`, not the click, so a `toggle`
that refuses leaves it as it was, and the app changing `on` changes it in place. Escape, a click outside, or a plain
entry still close them all. Any entry may keep the menu open (`keepOpen = true`), and follow a value with its tick
(`on = Some(value)`).

```scala
MenuItem.sub("Send to workspace", List(
  MenuItem.toggle("Archive from inbox", archive, archive @= _),
  MenuItem.separator) ++ workspaces.map(w => MenuItem(w.name, () => send(w, archive()))))
```

On a touch screen a tall menu is a sheet. A menu a finger opens (`Menu.touch`: the press that opened it was a finger's,
a tap on a touch laptop as on a phone; or, with no pointer used just then, the screen is touched and has no fine
pointer) that would not fit its place with `Menu.tapRoom` (48) to spare goes up as a sheet from the foot of the
screen, over a dimmed screen: as wide as the screen (up to `Menu.sheetWidest`, 640, in the middle on a tablet), never
higher than `Menu.tapRoom` from the head of the screen, so there is always somewhere to tap outside it, and its
entries scroll within it. A grip at its top drags it down to close it (further than a quarter of it, or 64; less goes
back up), a tap on the dimmed screen above closes it, and a screen reader activates the grip, a Close button, to close
it. Everything else is a menu's: the same entries, keys, submenus, `dismissed`, and the focus given back. A mouse's
and the keys' menus drop as ever, however tall, and a menu that fits drops for a finger too. `menu.isSheet` says
which it is. Nothing in the API changes; `Menu.below`, `Menu.at` and `Menu.show` all do it.

An entry can have a tip: `MenuItem.tooltip` (words) or `MenuItem.tip` (`Option[TipContext => Component]`, a view of
its own, a `RichTip`, its `tooltip` then only what a screen reader hears). It shows in the one tip host as the pointer
rests on the entry, as the keys bring the focus to it, and at once as a finger is held on it (in a sheet too), the
menu staying open; it goes as the focus moves on. The menu's keys stay its own: Escape and Back close the menu, and
the tip with it, at one press; OK chooses the entry under the tip.

```scala
MenuItem(alert.title, () => open(alert), detail = alert.firstLine,
  tip = Some(_ => RichTip(alert.title, lines = List(RichTipLine(MaterialIcon.Terminal, alert.command)))))
```

Back closes the menu on top, sheet or dropdown, before anything under it (a dialog it was opened over, then the
screen), with nothing for the app to do: on Android it is the system's Back, by the gesture or the button, as a key
or, where the app has opted in to predictive back (`android:enableOnBackInvokedCallback="true"`), through the
callback EveryUI registers. A menu is a dialog (`Modal`), and Back goes to the newest `Focus.onBack` handler, which is
the menu's while it is up. That holds for any dialog (a `Modal`, a `Menu`) on every platform, a television's remote
over a playing video as much as a phone: with the focus outside the dialog on top (left on what it covers, a player
that took it back), Back and Escape go straight to the back handlers, so neither what has the focus (a field that
keeps Back) nor a screen's `Focus.onKey` hook hears them first. What can still take Back before a dialog: a keymap
command on a `Back` chord, a `Focus.onBack` registered after the dialog opened (a part of the dialog's own, as a date
picker's), and, with the focus inside the dialog, a component there that keeps it or a hook that answers it. An
overlay that is not a `Modal` (a panel an app adds over its player) is closed by the app's own `Focus.onBack`, which
hears Back only where nothing registered after it takes it first.

`Modal.show` and `Modal.over` take `dim = false` (leave what is under the dialog as it is) and `centre = false` (the
caller places the panel), which is how menus sit where they were opened. A panel is taken apart a turn after it closes,
as one made for its showing; `keep = true` leaves it whole, to be put up again.

### Dialogs (`everyui.dialog`)

Each helper puts its dialog up at once and answers as a `Task`, which completes once the dialog has closed and the
focus is back where it was. Back, Escape or a click outside gives the answer that changes nothing. The labels are the
app's; left out, they are EveryUI's own (`everyui.i18n.Words`).

```scala
import everyui.dialog.{DialogAction, DialogPanel, Dialogs, SaveChoice}

Dialogs.confirm("Delete notes.txt?", "It cannot be undone.", Words.delete, danger = true)   // opens on Cancel
  .map(yes => if (yes) delete()).start()

Dialogs.saveChanges("Save notes.txt?", "Your changes are lost if you don't save them.").map {
  case SaveChoice.Save => save()
  case SaveChoice.Discard => closeTab()
  case SaveChoice.Cancel => ()
}.start()

Dialogs.choose("Line endings", "", List("LF" -> "\n", "CRLF" -> "\r\n"), dismissed = current)   // any choice, as a T

// checked when OK or Enter is pressed: OK spins while `validate` works, and what it says shows under the field
Dialogs.prompt("Rename", file.name, label = "Name",
  validate = name => api.exists(name).map(taken => if (taken) Some("Already taken") else None))
  .map(_.foreach(rename)).start()

// any body, scrolling when it is taller than the screen, with async buttons (a spinner, a failure toasted)
Dialogs.show("Publish", List(summary), close => List(
  DialogAction(Words.cancel, close),
  DialogAction.async("Publish", default = true) { done =>
    api.publish().map(ok => if (ok) { close(); done(Right(())) } else done(Left("Publishing failed"))).start()
  })).start()
```

`DialogPanel` is the dialog those are made of, for a body the app builds (`new DialogPanel(title, body, actions).open()`).
A body of words taller than its room takes the focus, and Up and Down read through it with a remote. `DialogPanel.textSize`
and `Menu.textSize` are set once, larger, on a television.

Every dialog of EveryUI's has one default button (a `DialogAction` with `default`; a `Dialog`'s made with
`button(..., default = true)`): drawn as the primary, with the focus as it opens, and pressed by Return wherever the
focus in the dialog is on nothing that takes Return itself (its words, the dialog, nothing at all, as a click on its
words leaves it on the web), or on the default itself (`DialogDefault`). Return on another of its buttons presses that
one, as OK does on a remote, and a field being typed in or a box of lines keeps Return. Escape, Back and a click
outside are the cancel: a `DialogPanel`'s answer that changes nothing, a `Dialog`'s `button(..., cancel = true)`.

```scala
val d = new Dialog("Use your camera?")
d.button("Don't allow", () => refuse(), cancel = true)
d.button("Allow", () => allow(), default = true)   // Return; drawn filled
d.open()                                            // the focus on Allow
```

A dialog opened from a dialog stacks on it: a confirmation from a form's Delete, a `DateField`'s calendar, a
`TimeField`'s, a colour or a range picked in a dialog of its own, a menu, a `FilterPicker`. The form stays up, whole,
under it, with whatever was typed into it; only the top dialog is live (Back, Escape and a click on the dim around it
close it alone, the focus is kept in it, and a screen reader hears it alone, what is under it `aria-hidden` on the web
and hidden from TalkBack on Android), and as it closes, however it closes, the one under it is back with the focus on
what opened it. A dialog taken down with others open over it from it (`Modal.remove`, its own `close`) takes them down
first, each answering as it would to Back. `DialogPanel.open` and `Dialog.show` go over what is up; `open(over =
false)` and `Modal.show` put one up in place of the dialog on top. A `DateField` in a dialog drops its calendar over
the dialog, under the field, from a press as from its button (the focus in the calendar, and back on the field once a
day is chosen or it is put away), or opens `DatePicker.pick` over it where there is no room to drop it or nothing to
type on (a remote).

```scala
Dialogs.show("New task", List(title, new DateField("Date", date), priority, new Button("Delete", () =>
  Dialogs.confirm("Delete this task?", "It cannot be undone.", Words.delete, danger = true)
    .map(yes => if (yes) delete()).start())),   // over the form, which is there again, as it was, once it closes
  close => List(DialogAction(Words.done, close, default = true))).start()
```

`Words` holds OK, Cancel, Close, Done, Yes, No, Save, Don't save, Delete, Try again, Search, No results, Loading and
Back in English, German, Spanish, French, Italian, Dutch, Portuguese, Turkish, Arabic and Simplified and Traditional
Chinese, following `Strings.language`. `Words.add(code, messages)` adds a language or the app's own wording (messages by
key, as `Arb.parse` reads an ARB).

### Tooltip (`everyui.tooltip`)

One host for every tip: beside a component while the pointer rests on it or the focus is drawn on it (`focusShown`),
or once a finger is held on it; words, or a component the app makes. It comes after `Tooltip.delay` (0.6 s), goes as
the pointer leaves or presses, the focus moves on, Escape is pressed, what it is in scrolls (a `ScrollContainer`, a
`VirtualList`) or the component is taken apart. It sits under the component, over it where under has less room than
it needs and over has more (`TipContext.side` says which), never off the screen, its content no wider than
`Tooltip.maxWidth` (360), on the theme's raised surface with its edge and a shadow. One shows at a time, and it never
takes the focus. On a touch screen a tap is never a tip's: a finger held opens it at once (where that put up no menu of
the app's) for `Tooltip.held` (2.5 s).

A component's own tip is `Component.tipView`, made each time it opens and taken apart as it closes, so nothing of it
lives while it is hidden; its `tooltip` stays what a screen reader hears (its description: the web's
`aria-describedby`, TalkBack's hint, JavaFX's help text), and the platform's own plain tip is not shown beside it: on
Qt and JavaFX no plain tip shows while one EveryUI draws is up, not its parts' nor a neighbour's. A tip that is not
interactive never takes the pointer, which goes on to what is under it (the next of a rail's items); one closes as the
pointer comes onto another component, leaves for nothing, the window loses the system's focus, or its component is
hidden or taken apart. On a Roku and an Apple TV, which draw no app's view in a tip, the `tooltip`'s words are drawn
in its place (`Tooltip.drawsViews`). `RichTip` is the ready-made layout: a picture (a `MenuPicture`) beside its title,
icon lines, meters, any component (`extra`: a chart from `everyui.chart`) and a footer, each left out where not
given, 280 wide (`width`) and within `maxWidth`.

```scala
import everyui.tooltip.{RichTip, RichTipLine, RichTipMeter, Tooltip}

Tooltip(saveButton, "Save (" + Chord("S", primary = true).label + ")")
Tooltip.rich(fileTab)(() => new FilePreview(file))     // made afresh each time it shows

tile.tooltip @= "Sigil · 5 unread · working · 21.8 cores · 14.9 GB"   // what a screen reader hears
tile.tipView @= Some(tip => RichTip("Sigil", Some(MenuPicture.Letter("S", Color.fromHex("#7c4dff"))),
  lines = List(RichTipLine(MaterialIcon.Mail, "5 unread"), RichTipLine(MaterialIcon.Autorenew, "working", Some(Tone.Success))),
  meters = List(RichTipMeter("CPU", 0.68, Tone.Warning, "21.8 cores"), RichTipMeter("Memory", 0.23, words = "14.9 GB")),
  extra = Some(openButton(() => tip.close()))))
tile.tipInteractive @= true          // stays as the pointer moves into it; its button can be clicked
tile.tipViewOf(() => preview())      // a view that needs no TipContext
```

An interactive tip (`tipInteractive`) stays open while the pointer moves from the component into it (within
`Tooltip.grace`, 0.35 s), and what is in it can be clicked and focused; one a finger opened stays until a press outside
it, Escape or Back. Its `TipContext` closes it (`close()`, which closes nothing that opened since), and says what it
belongs to, the side it opened on and the width it may take. `Tooltip.open(c)` opens `c`'s own tip at once (an app's
own gesture, a check); `Tooltip.plate` is the tip showing.

On a platform driven by a remote (`Platform.remoteNavigation()`), tips do not follow the focus unless the app sets
`Tooltip.onFocus @= true`: the focus moves with every press there, and a tip would cover the next thing along. A
plain tip drawn by the platform itself is still `Component.tooltip`.

What owns a component that is not its own pointer's or focus's (a list's row, under its cursor) asks for its tip
itself: `Tooltip.askFor(row, () => words)`, the words read as it shows and none shown where they are None by then, and
`Tooltip.hideFor(row)`. `hideFor` takes away only that component's tip, the one showing or the one still to come for it
(`Tooltip.pendingFor` says whose that is); another's, showing or to come, is left, so taking apart something that never
asked for a tip calls off none. `Tooltip.hide()` takes away whatever shows or is to come. A list's rows have theirs
from `Decoration.tooltip` (Tree).
Its own view, where it has one, is `Tooltip.askView(row)` (after the delay, or at once with `finger = true` for a
finger held, for `Tooltip.held` or, interactive, until a press outside it); a `VirtualList` does both for its rows.

No tip costs anything until it is wanted. A drawn tip (`tipView`) is made as it opens. The platform's plain tip
(`tooltip`, and a styled run's `title` or picture) is only its words until the pointer first comes over it: the
desktop makes its JavaFX `Tooltip` then (`LazyTip`; 25 KB of the FX thread a tip where it was made at once, now
0.8 KB, so a chat message with a time's tip costs 213 KB to add where it cost 238), as JavaFX shows one on a hovering
pointer alone; the web's `title`, Qt's `setToolTip` and Android's hover tip were made only as shown already.

### FilterPicker (`everyui.picker`)

A field over the list of what matches it: go to a file, a symbol, a command. Each change to the words asks the app's
`query` once the typing pauses (`debounce`, 0.12 s), and an answer for words that have since changed is dropped. The
list is an `everyui.list.VirtualList`, so it makes only the rows that show, however many matches there are. Up, Down
and the page keys move through the matches from the field, Enter or a click chooses (the picker closes and `chosen`
hears it), and Escape, Back or a click outside closes it.

```scala
import everyui.picker.{FilterPicker, HighlightRow, Match}

FilterPicker.show[FileEntry](q => index.search(q), _.path, _.name, _.folder, placeholder = "Go to file") { f =>
  open(f)
}
```

Where a fine pointer or a remote is at hand, it opens with the focus in the field, to be typed into at once. On a phone
(`Platform.pointerSupport()` false), or where a finger opened it on a touch laptop, it opens on the list instead, as a
native switcher does: the rows show whole, a screen reader lands in the list, Back closes it, and the keyboard comes up
only once the field is tapped. `Focus.typesFirst` says which, as it is asked; an app that knows better says so with
`open(initial, focusField = …)` or `FilterPicker.show(…, focusField = …)`. `EmojiPicker.open(anchor, picked,
focusField = …)` does the same, opening on its grid.

```scala
picker.open(focusField = true)                      // the field first, even on a phone
```

By default a row is the item's label with what the query matched lit (`Match.spans(query, text)`: the query's letters in
order, as early as they fall) and its detail after it, muted. An app with its own matching gives its own rows, handed
the words in the field:

```scala
new FilterPicker[Symbol](q => symbols.find(q), _.id, _.name,
  row = Some(words => new HighlightRow[Symbol](_.name, s => s.matched, _.kind))).open()
```

Segment chips narrow the matches to one group, on top of what the query found: a model picker by its provider, say.
The app gives the segments (`Segment.all(label)` shows every match) and `groupOf`, the key of an item's group. The
first segment is chosen to begin with, and `segment` holds the key of the one chosen (`shown` is what the list shows).
The chips wrap to another row where they are many. A click or a tap chooses a chip; from the field, Tab and Shift+Tab
go round the segments while the focus stays in the field; on a remote the chips are a stop between the field and the
list, Left and Right along them and OK choosing.

```scala
import everyui.picker.{Segment, SegmentIcon}
import everyui.font.MaterialIcon

new FilterPicker[Model](q => models.find(q), _.id, _.name, _.providerName,
  segments = List(Segment.all("All"),
    Segment("local", "This machine", Some(SegmentIcon(MaterialIcon.Computer))),
    Segment("acme", "Acme", Some(SegmentIcon.Url("/providers/acme.svg"))),
    Segment("shapes", "Shapes", Some(SegmentIcon.Path("M12 2 2 22h20Z")))),
  groupOf = _.provider).open()
```

A segment may have an icon before its words (`Segment(key, label, icon)`, None by default): a provider's logo, a kind
of file, a machine. It is drawn in the chip's colour for its words, whatever colours the icon has of its own, so it
follows the theme, dark or light, the chip chosen and the focus. It is 14 pixels square (its ink, which a 24 box
leaves a margin round, about the height of the words' capitals and a little more), centred in the chip, 6 pixels
before the words, at the start of the chip and so on its right in a right-to-left language; the chip is that 20
pixels wider and no taller. A chip without an icon is exactly as it was. `SegmentIcon` is one of:

- `SegmentIcon(icon)` (`SegmentIcon.Material`): a glyph of the bundled Material Icons, shown wherever fonts are,
  the Roku and the Apple TV too.
- `SegmentIcon.Path(d, width = 24, height = 24, left = 0, top = 0, evenOdd = false)`: SVG path data (a `<path>`'s
  `d`, every command, arcs and all) in its viewBox, filled; `evenOdd` for SVG's `fill-rule="evenodd"`.
- `SegmentIcon.Url(url)`: a monochrome SVG file, read once (`everyui.draw.VectorIcon.load`) and kept for every chip
  that shows it; the chip shows its words at once, the icon's room kept, and the icon once the file has come. On the web
  the page fetches it: from its own origin (`/providers/acme.svg`, or relative to the page), or from another only if
  that origin allows it (CORS), since the page reads the file to draw it; a file the browser may not read, or that is
  missing, leaves the room empty, and the console says `VectorIcon: no SVG could be read from …`. On the desktop and
  Android it is an http(s) URL, or a path of the app's own assets (`Platform.resolvePath`).

What of an SVG file is drawn (`everyui.draw.VectorArt.parse`): its viewBox (or width and height), and each `<path>`,
`<circle>`, `<ellipse>`, `<rect>`, `<line>`, `<polygon>` and `<polyline>`, filled unless its fill is `none` and
stroked where it has a stroke, by the `fill-rule` and `stroke-width` it has or takes from the `<svg>` and `<g>` round it
(attributes or `style`). Anything in `<defs>`, a clip, a mask or a `<title>` is not drawn. A `transform`, `<use>`,
gradients and `<text>` are not followed, so an icon with them should be flattened to plain paths first; one-colour icon
sets (simple-icons, Material's SVGs, Lucide) are drawn as they are. Path icons are drawn as vectors on the web (inline
SVG), the desktop (JavaFX shapes) and Android (a canvas), crisp at any scale. A Roku and an Apple TV draw no paths:
there a chip with a `Path` or `Url` icon shows its words alone, as one without an icon does.

Options travel with the query, as in an IDE's find box: `toggles` (a `PickerToggle` each: Match case, Regex, Whole
word) are toggle buttons at the field's end, and `extraField` (a `PickerField`: a file mask) is a smaller field under
it. Each shows only while one of its `segments` is the chip chosen (every chip, where its `segments` is empty). The app
owns their `Var`s and reads them in `query`; turning an option over, or a change to the second field's words (once the
typing pauses, as the main field's do), asks the query again, and so does choosing a chip that shows or hides an
option, since what is in force has changed. `lazy val` lets `query` read the picker's own `segment`:

```scala
import everyui.picker.{FilterPicker, PickerField, PickerToggle, Segment}
import reactify.*

// kept by the app, so the options are as they were left the next time the picker opens
val matchCase = Var(false)
val regex = Var(false)
val wholeWord = Var(false)
val mask = Var("")          // "*.scala, !*Spec.scala"
val files = Set("files")

lazy val find: FilterPicker[Hit] = new FilterPicker[Hit](q =>
  if (find.segment() == "files") search.files(q, matchCase(), regex(), wholeWord(), mask())
  else search.everywhere(q),
  _.id, _.title, _.where,
  segments = List(Segment.all("All"), Segment("files", "Files"), Segment("conversations", "Conversations"),
    Segment("messages", "Messages")),
  groupOf = _.kind,
  toggles = List(PickerToggle.matchCase(matchCase, files), PickerToggle.regex(regex, files),
    PickerToggle.wholeWord(wholeWord, files)),
  extraField = Some(PickerField.fileMask(mask, files)))
find.chosen.attach(hit => open(hit))
find.open()
```

- `PickerToggle(key, label, on, tooltip = "", chord = None, segments = Set.empty, icon = MaterialIcon.Empty)`: `label`
  is what the button shows ("Aa", ".*", "W"), or `icon` in its place; `tooltip` is its name, for a screen reader and
  the tooltip, which says the chord after it ("Match case (Alt+C)"). `matchCase`, `regex` and `wholeWord` are ready
  made, in all eleven languages (`PickerWords`, Words' "picker.*").
- `PickerField(key, placeholder, text, segments = Set.empty, chord = None)`: `placeholder` is its name too.
  `PickerField.fileMask` says "File mask", and Alt+F goes to it.
- Chords: `PickerToggle.mnemonic(letter)` is Alt and the letter, or Cmd+Option and the letter on a Mac, where Option
  and a letter types a character (VS Code's choice): Alt+C, Alt+R and Alt+W for the three ready made, in force only
  while the picker is up and the option shows, from anywhere in it (the field, an option, the chips, the list), ahead of
  the app's global keymap (a screen's own keymap is asked first). On a Mac, Cmd+Option and a letter is named by its key
  on the web and the desktop, not by the character Option makes ("ç"), so `Chord("C", meta = true, alt = true)`
  matches there. A browser keeps a few of these for itself (Chrome on a Mac opens its tools on Cmd+Option+C), so an
  app may give its own: `PickerToggle.matchCase(on).copy(chord = Some(Chord.parse("Alt+Shift+C")))`.
- Layout: the options sit at the field's end, on its middle, and the field is short of them by their width and a gap
  (on its left, right to left); the second field is under the field, as wide as it was, and the chips move down under
  it. While the chosen chip shows neither, the picker is exactly as it is without them. A picker given neither is as it
  was before them, its field kept out of autofill (`Autofill.Off`, as the second field is too).
- The focus: the options are toggle buttons (`ToggleButton`, `Semantics.toggle`: `aria-pressed` on the web) and Enter
  or OK turns one over. Tab goes from an option to the next and on to the second field (from the field, Tab still goes
  round the segments). On a remote, Right goes from the field to the options (Left, right to left), Down from either
  to the second field, then the chips, then the list, and Up back.

A `heading` (`Option[Val[String]]`, None by default) is one muted line saying what is in effect among the choices,
where nothing else shows it by name: `heading = Some(Val("Current: " + current().name))`, or
`Some(Val("Showing: src/main/scala"))`. It sits under the field (and the second field), over the chips and the list it
speaks of, so the field is where it always is; it wraps to the picker's width and follows its value, and while it has
no words it is not drawn and takes no room. It is a label: never focused, on a remote too, and no row of the list or
its count. The field says it after its name (`accessibleDescription`: `aria-describedby` on the web, TalkBack's hint).

### Markdown (`everyui.markdown`)

`MarkdownView` draws Markdown with EveryUI's own components, so it looks the same on the web, the desktop and Android:
CommonMark (headings, paragraphs, emphasis, code, links, images, quotes, lists, rules, hard breaks, escapes and
entities) with GFM's tables, strikethrough, task lists and bare links. Raw HTML shows as the text it is. It lays out to
the width it is given and is as tall as its blocks, so it fits a chat's bubble or a measured list row
(`VirtualList(measuredRows = true)`).

```scala
import everyui.markdown.{MarkdownStyle, MarkdownView}

val answer = new MarkdownView(style = MarkdownStyle.compact, onLink = url => openInBrowser(url))
answer.size.width := bubble.size.width() - 24.0
answer.content := message().text          // may grow token by token while the answer streams
```

- `content` can change at any time. As it grows, only the last block is parsed again (`MarkdownStream`), the blocks
  before it keep their components, and a paragraph or a code block that grows is drawn again in place: a 10 KB answer
  appended 16 characters at a time costs about 0.7 ms an append on the desktop, and 14 us of that is parsing. A fence
  that has not closed yet shows as a code block so far.
- Code blocks are coloured for the fence's language (`everyui.kit.Highlight`, which `CodeView(text, points, language)`
  uses too), scroll sideways rather than wrap, and have a copy button where the platform has a clipboard (an action,
  below). Each takes the focus only when there is somewhere to scroll.
- Blocks have actions: buttons in a block's top corner, at the end its words run to. They are the way to customise
  what a Markdown block offers. `MarkdownView.blockActions` (a `Var` of providers, for every view) and a view's own
  `blockActions` (made the first time it is asked for; set, the view is drawn again) hold providers in order, each a
  `MarkdownBlock => List[BlockAction]`, handed every block as it is drawn. A `MarkdownBlock` gives:
  - its `kind` (`BlockKind`: Paragraph, Heading, Code, Quote, List, Table, Html);
  - what it is inside, nearest first (`within`);
  - read as the action runs, so a block still streaming copies what it has come to: its parsed Markdown (`block`, an
    `MdBlock`) and its words as plain prose (`plain`, as Copy message's text is).

  A `BlockAction` is a glyph, a label (its tooltip and screen-reader name, unless `spoken` says otherwise) and
  `run(finished)`, which calls `finished(true)` or `finished(false)`, at once or later. Where it worked and the action
  has `done` words, the glyph is a tick for 1.5 s with them as its tooltip, read out. Its words are read as they
  show, so words given as `Words` follow a change of language. `BlockAction.now` makes one that runs at once.

  How the buttons show is the same for every block and action:
  - with a fine pointer, they show while it is over the block or the focus is on one of them, see-through otherwise
    in room kept for them, so nothing moves and Tab reaches them as any button;
  - without one (a phone, a remote), they always show, each 44 points square;
  - they never cover the words: a block with actions is kept clear of them, and is at least as tall as they are;
  - a code block's always show, in its header, as its Copy always has.

  The defaults are `BlockAction.defaults`:
  - `BlockAction.copyCode`: a code block's Copy, its code as it is, a terminal's without escapes;
  - `BlockAction.copyQuote`: an outermost quote's Copy quote, which copies the quote as plain prose: no `>`, no bold or
    code marks, its paragraphs a blank line apart, a quote inside it as its words, a list in it as "- " items and code
    in it as its lines (as Copy message gives them), a link as "words (href)".

  Both say "Copied" once `Clipboard.copyThen` says the words are there, and neither shows where the platform has no
  clipboard (a Roku, an Apple TV). Both are on in a chat's `Transcript` and `MessageMarkdown`. A block no provider
  gives an action keeps nothing for them. Take a default away, or add your own for any kind of block:

  ```scala
  import everyui.markdown.{BlockAction, BlockKind, MarkdownBlock, MarkdownView, MdBlock}

  // no Copy quote in this view
  view.blockActions @= view.blockActions.get.filterNot(_ == BlockAction.copyQuote)

  // in every view: Run on a Scala block (after its Copy), and Copy as CSV on a table
  MarkdownView.blockActions @= MarkdownView.blockActions.get ++ List(
    (b: MarkdownBlock) => b.block match {
      case MdBlock.CodeBlock("scala", code, true) =>
        List(BlockAction.now(MaterialIcon.PlayArrow, "Run", done = "Started")(() => repl.run(code)))
      case _ => Nil
    },
    (b: MarkdownBlock) =>
      if (b.kind != BlockKind.Table) Nil
      else List(BlockAction(MaterialIcon.TableChart, "Copy as CSV",
        finished => Clipboard.copyThen(csvOf(b.block)).map(finished).start(), done = "Copied"))
  )
  ```

  The providers are `Markdown.blockActions`, an `Actions[MarkdownBlock]` (`everyui.seam`, under "Customising
  components"), and `MarkdownView.blockActions` is the same list as functions, as it was first given, each following
  the other. EveryUI's are `"copy.code"` and `"copy.quote"`; an app's provider gives `Action`s, its words read again
  as they show, so `Words` follow a change of language. A view's own is `view.actions`, which follows the app's until
  it is changed (`view.blockActions` is it as functions):

  ```scala
  Markdown.blockActions.add(ActionProvider("run", b => b.block match {
    case MdBlock.CodeBlock("scala", code, true) => List(Action.now("run", "Run", MaterialIcon.PlayArrow)(() => repl.run(code)))
    case _ => Nil
  }), before = "copy.code")
  view.actions.remove("copy.quote")     // this view alone
  ```
- A fenced block in a language the app draws itself is the app's: `Markdown.blocks` (`FenceBlocks`) maps a fence's
  first word, as it is written, to a function of the `Fence` (its `language`, its `code` as a `Val` that follows the
  block while an answer streams in, its `width`) giving the component. It keeps its actions (a code block's Copy) in
  its corner, as a paragraph does. The function `register` returns takes it away again. From 0.1.88 `register` also
  takes what the block is as plain text (`spoken`, a function of its code): `MarkdownPlain` gives that in place of
  the code wherever a document's plain text is read (what a screen reader and speech are given, `MarkdownPlain.spoken`
  and `Transcript`'s messages; Copy message's words and HTML, a paragraph of it there; a notification's
  words, `PushText`), so a chart reads "Bar chart: Revenue by region, 3 months" rather than its JSON. Without it a
  block is its code, as before. A block's own Copy (`"copy.code"`) still copies its code, words selected across it
  copy what its component shows, and a web push's service worker, which runs none of the app's code, shows its code:

  ```scala
  val undo = Markdown.blocks.register("mermaid")(f => new Diagram(f.code, f.width))
  Markdown.blocks.register("chart", spoken = code => Charts.summary(code))(f => new ChartView(f.code, f.width))
  ```
- How a language is coloured is `Highlight.languages` (a `Registry`, by the language's name in lower case), which
  `Highlight.runs` asks before its own lexer: EveryUI's own are `diff` and `patch` (below) and `ansi` and `terminal`
  (a terminal's output, below; a block holding escapes is coloured as `ansi` is, whatever its language). An app
  registers its own language, or its own colouring of one of these:
  `Highlight.languages.register("prql")(code => PrqlLexer.runs(code))`. Code is set in `Theme.monoFamily` (Roboto
  Mono by default): code blocks, code spans, a code `TextArea` (`TextArea.codeFace`), `CodeView` and `LogView`.
  A `diff` (or `patch`) block is coloured by its lines: what was added in the theme's success, what was taken out
  in its danger, a hunk's `@@` header muted, and the lines naming the files (`diff --git`, `---`, `+++`, `index`) bold.
  The palette's extras "code.added", "code.removed" and "code.hunk" change those colours.
- A terminal's output, such as a coding agent's, is drawn as a terminal draws it: a block whose code holds escapes
  (ESC `[` or ESC `]`), whatever its language, and one whose language is `ansi` or `terminal`
  (`CodeBlockView.terminal`). Its SGR colours (the sixteen, xterm's 256 and `38;2;r;g;b`) are the theme's terminal
  palette, a log view's (`LogTheme.of(Theme.palette())` on the code wash), each made to read on the ground and
  changing with the theme; bold, dim, italic, underline and strike are kept, an OSC 8 link is a link where it is safe
  to follow, drawn as the view's other links, and every other escape (the cursor's moves, erasing, the other OSC
  sequences) is dropped, as is a sequence cut off at the end of the code while an answer streams in. Escapes win over
  highlighting: a `bash` block with escapes is drawn by its escapes. The label is the language the block was given,
  none where it was given none, never "ansi" for escapes found in it; a `console` block is coloured as a shell's
  unless it holds escapes. The copy button, `MarkdownPlain` and `MarkdownHtml` give its words without the escapes
  (`CodeBlockView.plain`); the HTML is plain text in `<pre><code>`, uncoloured, as the rest of `MarkdownHtml` is. Where
  the platform draws no ground behind a run (the desktop, a Roku, an Apple TV), a reversed run is drawn unreversed and
  grounds are left out; the desktop draws no bold in code, as only Roboto Mono's regular is bundled.
  Outside Markdown, `everyui.log.AnsiText` does the same for any text:
  `AnsiText.runs(text, LogTheme.of(Theme.palette()))` gives a `RichText`'s runs (its grounds where the platform draws
  them, `AnsiText.grounds`), and `AnsiText.strip(text)` its words.
- A table's columns share the width given as a browser's automatic table layout shares it (`TableWidths`): where every
  cell fits on one line each column is as wide as its widest cell (a wide screen's table, as before); where not, the
  cells' words wrap, each column between its widest word and its widest cell, a column of long phrases giving up more
  than one of short words, and no word is cut. Only where the widest words alone are wider than the room (long code,
  a path, a URL) does the table scroll sideways, each column then at least its even share of the room so its words
  are not left a word a line, with a shade over each edge it goes on past, gone at that end. A table is always as
  tall as its rows (a `DataTable` made of one has no `maxHeight`): the wheel turned down over it scrolls the page or the
  chat it is in, and only a sideways turn (or Shift with the wheel) scrolls it, as a code block does.
- Every table sorts, filters, copies and exports as a `DataTable` does (below) where the platform has one (the web, the
  desktop, Android), with no change in the app: it rests as the plain table, laid out alike, and becomes a `DataTable`
  as the pointer comes over it (not while a drag is selecting words across it) or the focus reaches it, so a chat of
  answers with tables opens as fast as it did. A table of more than 8 rows, whose filter shows at rest, and every table
  on a touch screen, whose tools always show, is one from the start. As an answer streams in, its rows are taken in
  place: those that did not change keep what draws them, and its sort and filter stay. `richTables` (a `Var[Boolean]`,
  true unless `MarkdownView.richTables` says otherwise) draws a view's tables plain; a Roku and an Apple TV always do.
- A click on a link, or Enter (a remote's OK) on a paragraph that holds links, goes to `onLink`: by default a path of
  this app is shown in place and anything else opened (`Link.follow`). A paragraph with several links offers them in a
  menu. A picture's relative URL is found against `base`, `Platform.origin()` by default (`MarkdownView.resolve`).
- Links of a scheme of the app's own (`file:src/Main.scala`, opened in a tab) are its to answer:
  `Link.handle("file")(href => ...)` is handed every such link followed anywhere (a `Link`, Markdown, a chat message, a
  table, a `RichText`), and nothing else opens it where it answers true. Such a link is drawn as a link and followed by
  a click, a tap or Enter on every platform, but has no address to show, so `Link.describe("file")(href =>
  Option[String])` says what it does: the words the pointer resting on it shows and a screen reader hears after its
  words (None for nothing). A run's own `TextRun.title` comes first, and a Markdown link's title
  (`[the site](https://everyui.com "The site")`) is its run's. On the web the run is drawn with them as its `title`
  and its `aria-description` (a description, not its name, which stays its words); on the desktop and Android they are
  the platform's tooltip over the run's letters (Android's for a mouse's or a stylus's hover); a TV shows none. A
  paragraph holding such links shows them in a `Tooltip` as the keys bring the focus to it, where the focus shows tips
  (`Tooltip.onFocus`: not on a remote, unless the app says), each link's words after its own where it has several, and
  its menu of links (Enter) has them under each. A `Link` of such a scheme has them as its `tooltip` and
  `accessibleDescription` (a tooltip of the app's own is kept). A link of a scheme the platforms open (`https`) is drawn
  as it was unless a describer is given for its scheme. Give the describer before the words are shown: it is asked as
  the runs are drawn. Each returns a function that takes it away.

  ```scala
  Link.handle("file") { href => tabs.open(href.stripPrefix("file:")); true }
  Link.describe("file")(href => Some("Open " + href.stripPrefix("file:") + " in a tab"))
  ```
- `MarkdownStyle` sets the sizes: the body's points, code's, the headings' scale, the gap between blocks, the list
  indent and the tallest picture. How its tables are drawn is `tableLook` (a `Var[TableLook]`, below under `DataTable`),
  which starts as `MarkdownView.tableLook` says: a header band, every second row striped, rounded corners, no rules, its
  alignment row honoured (start, centred, end, mirrored where the table reads right to left). The colours are the
  theme's; a palette's `extras` can name
  "markdown.link", "markdown.code" and "markdown.quote", and "code.keyword", "code.string", "code.comment",
  "code.number" and "code.type" for the code.
- `MarkdownStyle(textColor = Some(c), codeSpanColor = Some(k))` (both `Option[Color]`, `None` by default, the theme's)
  gives the words colours of the app's: `textColor` is every word's but a link's and a mention's (paragraphs, headings,
  lists and their marks, a quote's words, which are otherwise `Theme.muted`, and a table's cells), and `codeSpanColor` a
  code span's, on its wash (none: the words' around it, `textColor` where given). A code block keeps its highlighting's
  colours. Given neither, every word is drawn as it always was. Dim words this way rather than with the view's `opacity`,
  which Android draws soft in a box whose drawing overlaps itself ("A box seen through", with the notes on motion). On
  a Roku and an Apple TV, which draw no styled runs, a code span takes the words' colour.

  ```scala
  val quiet = new MarkdownView(text, MarkdownStyle(points = 13, codePoints = 12, textColor = Some(Theme.muted()),
    codeSpanColor = Some(Theme.muted())))
  ```
- The code wash (behind a code block, a terminal's block and a code span) follows the theme's translucency,
  `Theme.surfaceOpacity` (1 by default, a `Var[Double]`): while it is 1 the wash is "markdown.code", else the raised
  colour, drawn whole, exactly as before. Below 1, for an app that shows a picture or a video behind its screens, a
  code block lets through half as much of the picture as the bubble or card it is in (the first filled thing it is in;
  `MarkdownView.codeOver(ground)`), a little less than the ground around it, and never more than every colour its words
  are drawn in (the text, muted for comments, the accent's and the states' words' tones, the palette's "code.*" and
  link colours) still reads on at 4.5 to 1 over a white picture and over a black one: `MarkdownView.codeLetThrough`,
  worked out for the palette (0.09 for `Palette.dark`, 0.1 for `Palette.light`). In a bubble at 0.8, which lets 0.2
  through, a block lets about 0.09 through, its wash about 0.57 to 0.59 whole; in one's own bubble (a wash of the
  accent) the wash is drawn a little more whole, as the accent behind it would lower the contrast; on an opaque card,
  or in nothing filled, it is drawn whole. A code span, which cannot see what it is on, is drawn as over the picture
  itself (`MarkdownView.codeBackground`, about 0.9 whole), as `#rrggbbaa`. A terminal's colours are made to read on
  the wash with the most of a white picture through it (black behind a light wash: `MarkdownView.codeReadOn`), so
  they read however much shows. A log view (`LogView`) has its own ground, `LogTheme.of(...)`'s (the surface), and
  does not follow it; nor does the composer's code, which is drawn on its own card.
- The app has the last word on the code wash, through two `Var`s read as it is drawn (a change redraws every code
  wash shown), both leaving it exactly as above unless set:
  - `MarkdownView.codeContrast` (a `Var[Double]`, 4.5 by default, held to 1 to 21) is the contrast the code's words
    keep where the wash is worked out. Lower lets more of the picture through: at 3.0 a code span lets about 0.2 through
    (`Palette.dark`) and 0.26 (`Palette.light`), and a block in a bubble at 0.8 is drawn 0.5 whole, still letting
    through no more than half what the bubble does. Higher keeps more of the wash. A terminal's colours are drawn as
    at 4.5 whatever it is (lower, they would all be taken to white). It changes nothing while `Theme.surfaceOpacity`
    is 1.
  - `MarkdownView.codeOpacity` (a `Var[Option[Double]]`, `None` by default) says outright how whole the wash is:
    `Some(a)` draws it `a` whole (held to 0 to 1) behind every code block, terminal's block and code span, whatever it
    is on and whatever the surfaces are, even where its words then read below `codeContrast`, as the app's choice;
    `Some(1.0)` keeps it whole under a translucent theme. A terminal's colours are still made to read on it, on the
    wash with as much of a white picture (black, for a light wash) as shows through it but no more than
    `codeLetThrough` at 4.5 to 1 (the contrast `LogTheme.legible` keeps), past which no colour reads at 4.5 over a white
    picture and a black one alike; the highlighted code's colours are the theme's, as always.

  ```scala
  Theme.surfaceOpacity @= 0.8                    // a picture behind the app's screens
  MarkdownView.codeContrast @= 3.0               // more of it through the code, its words at 3 to 1
  MarkdownView.codeOpacity @= Some(0.5)          // or: the code wash half whole, whatever it is on
  ```
- Headings, lists and their items, tables, rows and cells, and pictures carry their `Semantics`; a picture's alt text
  is its label. On the web the text can be selected.
- `direction` is which way its words run: `TextDirection.Auto` for words the app did not write turns each paragraph,
  list, quote and table by its own letters, and puts a list's markers and a quote's bar on the side its words start
  from. Code reads left to right and scrolls from the left in every language.
- With `measures = true`, `natural` (a `Val[Option[Double]]`) is how wide it would be drawn on its own: its widest line,
  or `None` where a block takes all the width it is given (code, a table, a rule, a picture). Each paragraph measures
  its lines again on one line, out of sight, for it. With `breaks = true`, a line break in the text is a line break
  where Markdown would join the lines, as a chat's messages have it.
- `Markdown.parse(text)` gives the blocks (`MdBlock`, `MdInline`) for an app that draws them its own way.

A Roku and an Apple TV draw a run's words in the paragraph's own style (no bold, no colours in a line), and pictures,
tables, lists and code blocks as everywhere else. The desktop draws a paragraph's runs in a `TextFlow` of their own
styles (`Nodes.richText`); JavaFX paints no background behind a run, so code in a line is told by its face.

#### Migrating: a paragraph's pieces (`MdBlock.Paragraph.pieces`, 0.1.80) — for ShopMagic and any app that matches blocks

A paragraph holds its pieces as an `MdPieces`, not a `List`: as an answer streams in, a paragraph shares the pieces up
to its last settled line with the one a token before, in a store each settled line goes on the end of in place, so a
token at the end of a 40-line paragraph parses in about the bytes of a token at its 3rd line (on the JVM 2.1 KB against
1.3, where the list cost 5.9 KB against 1.6; on Scala Native a token of such a paragraph streaming into a chat 10.2 KB
where it was 15.9). What still works, deprecated:

```scala
block match {
  case MdBlock.Paragraph(content) => content.map(...)   // the pieces as a List, made once: deprecated
  case _ => ...
}
paragraph.content                                       // the same List: deprecated
MdBlock.Paragraph(List(MdInline.Text("words")))           // made from a List, as before: not deprecated
```

What to write instead, where a paragraph may be long or streaming:

```scala
block match {
  case p: MdBlock.Paragraph =>
    val w = p.pieces.walk(0)                // in order, each at once
    while (w.more) draw(w.next())
    // or p.pieces(i), p.pieces.size, p.pieces.toList (made once), p.pieces.slice(from, until)
  case _ => ...
}
```

Equality, `hashCode` and `toString` are as they were (a paragraph equals another of the same pieces however each holds
them, and prints as `Paragraph(List(...))`). `ParagraphView` takes an `MdPieces` (`MdPieces(list)` makes one of a list)
and shows `pieces: Var[MdPieces]`; its `inlines` is a deprecated `List` of them. ShopMagic's `ShopMagicProse` matches
headings, lists, code and tables, not paragraphs, so it builds as it is; an app that matches `Paragraph(content)`
builds with a deprecation warning and works as before, at a list's cost for its own reads.

### Rich text (`everyui.rich`)

A rich document is a `RichDoc`: blocks in order, each a `RichBlock` holding a `kind` and its words as runs. The same
model runs on every platform, and it is what the rich-text editor edits.

- **Kinds** (`BlockKind`): `Paragraph`, `Heading(1 to 3)`, `Bullet(depth)` and `Numbered(depth)` (nested from 0 to
  `RichDoc.deepest`), `Quote`, `Code(language)`, `Rule`, and `Picture(image)`, a picture standing as a block of its
  own.
- **Runs** (`RichInline`): `Text(words, marks)`, where a line break is a "\n", and `Image(image, marks)`, a picture
  among the words that counts as one character.
- **Marks** (`Mark`): `Bold`, `Italic`, `Underline`, `Strike`, `Code` and `Link(href)`.
- **Pictures**: a `RichImage(source, alt, width, height)`. The source is an address, or one made for bytes the app
  holds (`Files.source`).

A place in the document is a `RichPos(block, offset)`, with a picture counting as one character. A stretch is a
`RichRange(anchor, focus)`: `start` and `end` put it in order, and it is `collapsed` at a caret.

**Markdown and HTML.**
- `doc.markdown` writes CommonMark with GitHub's `~~strike~~`, `<u>…</u>` for an underline, and `<img src alt width
  height>` for a picture with a size. `RichDoc.fromMarkdown(source)` reads it back to the same document.
- Words are escaped wherever they would read as Markdown.
- The spaces at the edges of a bold, italic or struck stretch are written outside its delimiters, because CommonMark
  takes them nowhere else. The words survive unchanged; only those spaces lose the mark.
- Markdown from anywhere else reads as near as the model comes. A table's rows and raw HTML become words, and a
  heading of level 4 to 6 becomes level 3.
- `doc.markdownOffset(pos)` says where a place falls in `doc.markdown`.
- `doc.html` writes the same blocks and marks as HTML: lists nested inside their items, every word escaped, and any
  address that is not a page, mail or a picture left out. `doc.plain` is the words alone.

**Edits.** Each edit makes a new document. Those that move the caret answer `(RichDoc, RichPos)`.
- **Typing and pasting**: `typed(range, words, marks)`, `replace(range, runs)` and `insert(range, other)`, which puts
  in a pasted document of several blocks.
- **Deleting and Enter**: `delete(range)`, `backspace(at)`, and `split(range)` for Enter. Backspace at a block's
  start outdents a list item and joins a block to the one above. Enter in a list item makes another, and in an empty
  one ends the list.
- **Marks and links**: `toggleMark(range, mark)`, `setLink(range, Option[href])` and `marksIn(range)`, which gives the
  marks at the caret or common to a selection, for a toolbar.
- **Blocks and pictures**: `setKind(range, kind)`, `indent(range, ±1)` and `insertImage(range, image, block)`.

```scala
val doc = RichDoc.fromMarkdown(draft)
val bolded = doc.toggleMark(RichRange(RichPos(0, 0), RichPos(0, 5)), Mark.Bold)
val (typed, caret) = bolded.typed(RichRange.at(bolded.end), " — sent from my desk", Set.empty)
send(markdown = typed.markdown, html = typed.html)
```

**The editor** (`RichTextEditor`) edits a `RichDoc` in place on the platform's own editing surface, so the caret,
selection, input methods (IME), spell check and dictation are the platform's. Every change the surface reports
(`RichInput`) is made to the document by the editor, the same way on every platform, and the document is drawn again.
The surface never edits the document itself.

The app draws its own toolbar and works the editor through it:
- **State**: `document` (a `Var[RichDoc]`, both ways) and `selection` (a `Var[RichRange]`).
- **Commands**: `toggleMark(mark)`, which at a caret applies to the next words typed; `setLink(Option[href])`;
  `setKind(kind)`; `indent(±1)`; `insertImage(image, block)`; `undo()` and `redo()`, with `canUndo` and `canRedo`;
  `select(range)`; and `setMarkdown(source)`.
- **What is on**: `marks` and `blockKind`, a `Val` each, for the toolbar's on/off states.
- **Its own settings**: `readOnly`, `placeholder` and `look` (a `RichLook`, the theme's until the app sets its own).
- **Size**: as tall as what it holds, between `minHeight` and `maxHeight` with `grow`, scrolling beyond; `minHeight`
  without.

```scala
val editor = new RichTextEditor(RichDoc.fromMarkdown(draft), width = 560.0, minHeight = 120.0, maxHeight = 420.0)
editor.placeholder @= "Write a message"
bold.selected := editor.marks().contains(Mark.Bold)
bold.event.click.attach(_ => editor.toggleMark(Mark.Bold))
editor.linkAsked.attach(range => askForAddress().foreach(href => editor.setLink(Some(href), range)))
send(markdown = editor.markdown, html = editor.html)
```

- **Keys**:
  - Primary+B, I and U toggle a mark. Primary+K asks the app for a link (`linkAsked`).
  - Primary+Z undoes, and Primary+Shift+Z or Primary+Y redoes. Undo goes back a word of typing at a time.
  - Tab and Shift+Tab nest a list item further in or out; elsewhere they move the focus on.
  - Enter splits a block, and on an empty list item ends the list. Shift+Enter breaks a line within the block.
  - Typed at a paragraph's start, "- " makes a bulleted item, "1. " a numbered one, "> " a quote and "# " to "### " a
    heading.
- **Links**: a link pressed with Primary held, or any press while read-only, is heard on `linkPressed`.
- **Paste**: HTML is read as blocks and marks (`RichDoc.fromHtml`, including the inline styles document editors
  paste), else as plain lines. It goes through `pasting` first where the app sets one.
- **Pictures**: one pasted or dropped is handed to `pictures` (its type and bytes) for the address to show it from.
  By default that is its bytes as a source of their own (`Files.source`); an app that stores pictures uploads them
  there and answers with its own address.
- **Emoji** (0.1.91): `emojiShortcodes` and `emoticons` (`Var[Boolean]`, both off by default) make emoji as the
  document is typed, by the rules a `TextArea`'s follow (below, under Emoji in a field): `:tada:` 🎉 as its closing
  colon is typed, with the `:smi` list of emoji under the editor (its keys taken before the editor's while it shows),
  and `:)` 🙂 as a space, a line break or Enter is typed after it, where it stands alone as a word. The emoji keeps the
  marks at that spot (bold, italic). Never in a code span or block, a link's words or address, an address, or beside an
  inline picture; never while an input method is still composing; and only what the person types: never the document
  the app sets, a suggestion taken, a picture put in or a paste (what a paste put in never converts, by typing after it
  or as it is sent). A Backspace straight after puts back exactly what was typed, and that spot is not converted again.
  `convertForSend()` makes a face the document ends with its emoji (one change undo takes back; not one pasted or
  taken back), as a field's submit does: call it as the app sends, before reading `markdown` or `html`. Where the
  document is edited as its Markdown (`Platform.richEditing` off), its text area does the same.
- **Suggestions**: `editor.suggestion @= Some(markdown)` offers what might come next (a reply drafted for an empty
  message, the end of a sentence). It is drawn dimmed after the caret, never the document's, and the caret and the
  focus stay where they are. A screen reader hears "Suggestion: …. Tab to accept." Tab, `acceptSuggestion()`, or the
  Accept chip on a phone (where there is no Tab) puts it in as one change that undo takes back, and `suggestionAccepted`
  hears its Markdown. Anything else typed, deleted or pasted, the caret moved, Escape, or `suggestion @= None` puts it
  away. It goes in exactly as given, so give it the space it needs before it. Where the editor edits Markdown (the
  desktop, Android), the chip says what it would put in and puts it at the end. A `TextArea` has no suggestions: a
  platform's own field has no place to draw words after its caret that are not its own.
- **A draft**: `setMarkdown(source, atEnd = true)` puts it in with the caret after its last word, as one change.

**Where it edits in place.** On the web, the editor is an editable element (`contenteditable`). Each change is
cancelled before it lands (`beforeinput`) and reported instead. An input method's composition is the one exception:
the browser can't be stopped there, so it is reported whole as it ends. `Platform.richEditing` says whether a platform
has a surface. The desktop and Android have none yet; there the editor edits the document's Markdown in a `TextArea`,
read back as it changes, with the same commands. Read-only ranges and annotations come next.

### Drawing (`everyui.draw`)

`Drawing` is a plain component that draws paths in its own pixels: lines, cubic curves, arcs and circles, rectangles
and filled shapes, each a `Figure(path, fill, stroke, width)`. Bind `figures` to what they depend on (the item of a
list row or table cell, the theme's colours, the drawing's size) and it draws again only when that changes, so it is
cheap in rows that are recycled as they scroll.

```scala
import everyui.draw.{Drawing, Figure, Path, Sparkline}

// a commit graph's lanes, per row, from the row's commit
val lanes = new Drawing
lanes.size.width @= 72.0
lanes.size.height := row.size.height()
lanes.figures := row.item().toList.flatMap { c =>
  c.lanes.map(l => Figure(Path.line(l.x, 0, l.x, lanes.size.height()), stroke = Some(l.color), width = 2)) :+
    Figure(Path.circle(c.x, lanes.size.height() / 2, 4), fill = Some(Theme.accent()))
}

Path.empty.moveTo(0, 20).cubicTo(10, 20, 10, 4, 20, 4).arc(24, 4, 4, math.Pi, 2 * math.Pi)
val trend = Sparkline(stats().map(_.count.toDouble), area = true)   // a line of values across its box
```

The web draws it as inline SVG (the elements kept and only their attributes changed), the desktop as JavaFX shapes
and Android on a canvas of its own. A Roku and an Apple TV draw no paths: they show what rectangles can
(`Block.of`): straight strokes across or down, like a commit graph's lanes, and filled rectangles. Diagonals, curves
and circles are left out there.

### Charts (`everyui.chart`)

Charts take data, not figures: categories and `Series(name, values, tone)`, each bound reactively (`:=` to what the app
reads), themed from the palette, drawn through `Drawing` and the same on every platform. They fill the size they are
given (`size.width`, `size.height`), and their values ease to new ones as the data changes (jumping where motion is
reduced, `ReduceMotion`).

```scala
import everyui.chart.*

val spend = BarChart(days(), Vector(Series("Spend", amounts())), ChartFormat.money("$"))
spend.size.width @= 480.0
spend.size.height @= 220.0

val meetings = BarChart(weekdays, Vector(Series("Meetings", m), Series("1:1s", o), Series("Focus", f)),
  ChartFormat.hours)                                                // grouped; `stacked = true`, `horizontal = true`
val usage = LineChart(days, series, points = true)                  // `area = true`, `fromZero @= false`
val trend = AreaChart.time(dayStarts(), Vector(Series("Spend", amounts())), ChartFormat.money("$"))   // a time axis
val week = DonutChart(Vector("Meetings", "Focus", "Mail"), Vector(14.0, 18.5, 6.0), ChartFormat.hours)
week.caption @= "This week"                                         // `centre`, `most` (the rest folded into Other)
val split = PieChart(accounts, counts)
val busy = Heatmap(weekdayNames, hourNames, valuesByDayThenHour)    // a week by hours
val budget = Meter("Monthly budget", spent(), 1000.0, ChartFormat.money("$", 0))   // `warnAt`, `dangerAt`
val context = Gauge("Context used", used(), 200000.0)
val tile = StatTile("Spend this week", ChartFormat.money("$")(week()), Some(0.12), "vs last week")
tile.upIsGood @= false                                              // a rise in spend is bad news: the danger tone
tile.trend := days().map(_.spend)                                   // a small line, its latest point in the accent
```

What every chart (`BarChart`, `LineChart`, `ScatterChart`, `DonutChart`, `Heatmap`) has:

- **Axes.** A value axis with round ticks (`LinearScale.nice`: steps of 1, 2 or 5 times a power of ten) written by the
  chart's `format` (`Double => String`: `ChartFormat.number`, `compact` (12.9K), `money`, `percent`, `hours`, or the
  app's own), whole ticks without a fraction of nothing ("$100", not "$100.00"); hairline gridlines and a baseline. The
  categories' labels are thinned (every second, third…) or turned 45 degrees where they would run into each other
  (`LabelPlan`); down the side a long one is cut short. A time axis (`LineChart.time`, `TimeScale`) puts its ticks on
  whole seconds, minutes, hours, days, weeks, months or years of the reader's clock.
- **A legend** over the chart for two series or more (`Legend`, usable alone); none for one, whose title names it.
- **Pointing.** The pointer over a mark, a press on it, or the arrow keys (where there is a pointer and keys; Escape
  lets go) tell the app which: `pointed: Channel[Pointed]` (`category`, `series`, `value`, their indexes, `pressed`)
  and `hovered: Var[Option[Pointed]]`. A mark is heard 24 pixels round at least; a line chart finds the nearest
  category and the nearest line there. The chart's own tip shows by it, the value first, every series at that
  category; `tips @= false` for the app's own. `pointAt(x, y, pressed)` and `markAt(x, y)` do the same from the app.
  The axes' words and the tip let the pointer through to the marks under them.
- **Choosing.** `chosen: Channel[Pointed]` is the one to act on: a click or a tap let go on the mark it went down on
  (not a drag, nor a finger scrolling the page across the chart), Enter or Space on the mark the keys are on (Tab
  reaches the chart; the arrows move along its marks, each said to a screen reader), or a row's button in the table.
  `pointed` tells a press as it goes down, a finger's that only scrolls too, and stays for the pointer's marks.
  `actionable: Var[Pointed => Boolean]` (none by default) says which marks lead somewhere: the pointer's hand shows
  over those only, the figure says they can be pressed ("Press a bar to open it.", in Words' languages), a mark the
  keys reach is said with "press to open" or the app's `actionWords: Var[Pointed => String]` ("Open the calendar on
  Thursday"), which is also a line under its tip, and the table's rows that lead somewhere have their names as buttons.

```scala
chart.actionable @= (p => target(p).nonEmpty)
chart.actionWords @= (p => "Open the calendar on " + p.category)
chart.chosen.attach(p => target(p).foreach(open))
```

- **For a screen reader**, the chart is a figure named by `summary`, or, where the app gives none, by a sentence made
  from its data ("Bar chart: Spend. 7 values, from $4 to $48; highest Wed, $48."). A button at its top end (`tableToggle`)
  shows the data as a table in its place, and back (`table`), which a screen reader reads as a table and a selection
  copies as one; the chart's colours are never the only way to read it.
- **Colours** are the palette's `series` (`Theme.series(i)`): eight hues in an order that keeps neighbours apart under
  red-green colour blindness, light and dark steps of their own, validated for a categorical palette on the light
  palette's white and the dark one's `#1e1e1e` (an app's palette may give its own `series`; with none it takes the
  light or dark ones). A series keeps its colour by its tone (`ChartTone.Slot(n)`), not its place, where series come
  and go; `ChartTone.Muted` is the grey for context and "Other"; `Success`, `Danger` and the rest only where the
  colour means that. Past eight, a ninth series is the muted grey, never a new hue: fold the smallest into "Other".
  Words are always in the text's colours, never a series'.
- **Marks** follow one style: bars at most 24 pixels thick with their end rounded and their foot square, a 2 pixel gap
  between bars that touch, between stacked segments and between slices; 2 pixel lines; dots ringed in the surface.

A Roku and the Apple backend (an Apple TV, an iPhone, an iPad) draw no curves and no slanting lines (`Block.of`): there
bars and cells are plain rectangles, a line chart is its dots (squares), with no area, a donut or a pie is a segmented
bar of its parts over the same legend, a gauge a bar, and a stat tile's trend small bars; every chart's words, legend,
tips, keys and table are the same. A remote's arrows move on from a chart rather than along it (it takes no focus where
the platform navigates by remote), so offer its table, or the values beside it, there.

**Scatter charts and gaps (0.1.88).** `ScatterChart(series, xFormat, yFormat)` takes `PointSeries(name, points, tone)`,
each point an `(x, y)`, and draws a dot for each in its series' colour over two linear axes with round ticks
(`LinearScale.nice`, as the other charts' value axes). Its tip names both values through the formats, and its table
lists x and y for each series' points, under `xName` and `yName` ("x" and "y" by default). A point is a mark as a bar
is: `pointed`, `hovered`, `actionable`, `actionWords` and `chosen` work as on the other charts, its `Pointed` carrying
the point's x written as its `category`, its y as its `value`, its series as `seriesIndex` and its place in that series
as `categoryIndex`.

A NaN in `Series.values` is a gap: a line chart's line breaks there with no dot, an area chart's fill too, and a bar
chart draws no bar; the gap is left out of the value axis's range (not counted as 0), and the tip, the table and a
screen reader write it "—". Data without a NaN draws as before. `Series.gaps(name, values, tone)` makes a series from
`Vector[Option[Double]]`, each None a gap.

```scala
val fit = ScatterChart(Vector(PointSeries("Runs", runs.map(r => (r.km, r.minutes)))), ChartFormat.number(_),
  ChartFormat.number(_))
fit.xName @= "km"
fit.chosen.attach(p => openRun(p.seriesIndex, p.categoryIndex))
val temps = LineChart(days, Vector(Series.gaps("Temperature", Vector(Some(12.0), None, Some(14.5)))))
```

### ZoomCanvas (`everyui.zoom`)

`ZoomCanvas` is a surface that pans and zooms over a world of items: a map, a diagram, a project seen from its sections
down to its symbols. Each `ZoomItem` is a box and a `make` for its component. Only what is in view, and wide enough on
the screen, is made and drawn; the rest costs a box in a list, so a world of thousands moves as a screenful does. What
leaves the view waits (`keep`, 200) and is taken apart after that.

```scala
import everyui.zoom.{ZoomCanvas, ZoomItem}

val map = new ZoomCanvas
map.size.width := panel.size.width()
map.size.height := panel.size.height()
map.items @= sections.map { s =>
  ZoomItem(s.key, s.x, s.y, s.width, s.height, () => SectionBox(s), childrenFrom = 360.0,
    children = () => s.modules.map(m => ZoomItem(m.key, m.x, m.y, m.w, m.h, () => ModuleCard(m), scales = false)))
}
map.clicked.attach(p => p.hit.foreach(h => map.zoomToItem(h.path*)))
map.zoomToItem("core", "network")   // glides there; fit() fits everything, zoomTo(rect) any box
```

- **Semantic zoom.** A child's box is in its parent's, 0 to 1 across and down, however deep. `childrenFrom` makes the
  children once the parent is that many pixels wide on the screen, and `from` and `until` show an item only between
  two widths, so a summary can give way to its detail.
- **Scaled or laid out.** By default (`scales`) a component is part of the picture, laid out in world units (or at
  `design`, scaled to fit its box) and drawn larger and smaller with the view. With `scales = false` it is laid out
  again at its box's size on the screen as the view moves, so its words stay their own size at any depth. Those are
  drawn over the scaled ones.
- **The view.** `view` is the world's point at the top left and the scale, within `minScale` and `maxScale`.
  `toWorld` and `toScreen` convert. `moveTo`, `zoomTo`, `zoomToItem` and `fit` glide there (`glide` seconds) on the
  app's frame loop, a screen manager's. `autoFit` fits everything the first time there is a size and something to show.
- **Hits.** `hit(x, y)` (or `hitAt(event)`) is the topmost item there that `hits`, with its path of keys, its component
  and the point in the component's own units. `ZoomHit.figure(figures)` picks a drawing's figure under it, within a few
  pixels of the screen however far the view is zoomed, so a drawing's shapes can be clicked. `everyui.draw.Hit` does the
  same for any drawing: `figureAt`, `inside`, `distance`, `bounds`.
- **Input.** A drag or one finger pans, and so does the wheel. The wheel with Ctrl (Command on a Mac), a trackpad's
  pinch, or two fingers zoom about where they are (`ZoomCanvas.pinches` says whether a pinch can come here). With the
  focus, the arrows pan while there is more of the world that way (then the arrow leaves, as the focus layer says),
  `+` and `-` zoom, and `0` fits. A click that did not move is `clicked`; `hovered` follows the pointer. The
  canvas takes the pointer itself: an item's component hears its own clicks on the web and the desktop but not on
  Android, so what must work everywhere goes by `clicked` and `hit`.
- **Grabbing.** `grab` says what a press takes hold of in place of a pan: given the world's point, it answers a
  `ZoomGrab(move, drop)`, whose `move` hears the pointer's world point as it drags and `drop` when it lets go. A press
  that does not move is still a click. A graph's nodes are dragged this way.
- **Built on.** `layer` is what a canvas built on this one draws itself, over the items and placed in the canvas's
  pixels as the view moves (a map's tiles, shapes and markers); `extent` is the world the arrows pan across and `fit`
  shows where that is not the items' box; `pressing` says whether a drag or a pinch is under way.
- **Roku and Apple TV.** The remote pans with the arrows, zooms with Fast Forward and Rewind and fits with Replay. OK
  clicks what is in the middle of the view, which a small cross marks while the canvas has the focus. Drawings there
  show what rectangles can (`Block.of`).

`Path.dashed(on, off)` cuts a path into dashes, which every backend draws the same way, and `Path.roundRect` is a
rectangle with rounded corners.

### GraphView (`everyui.graph`)

`GraphView[N, E]` draws a directed graph on a `ZoomCanvas`, laid out in layers in shared code (`GraphLayout`, no JS
library): cycles broken, layers by the longest path, crossings taken out by barycentre sweeps and swaps, and places
fitted to the neighbours' medians, with long edges kept straight. Its nodes and edges are the app's `Var[Vector]`s,
and it is laid out again when they change (once for everything changed in a turn), the nodes gliding to their new
places where there are up to 300.

```scala
import everyui.graph.{EdgeLook, GraphFlow, GraphView, NodeLook}

val graph = new GraphView[Module, Dependency](modules, dependencies, _.name, _.name, _.from, _.to)
graph.detailOf @= (m => Some(m.files.toString + " files"))
graph.nodeLook @= (m => NodeLook(accent = Some(groupColour(m)), dashed = m.planned))
graph.edgeLook @= (d => if (d.violation) EdgeLook(color = Some(Theme.danger()), width = 2.5) else EdgeLook(dashed = d.planned))
graph.flow @= GraphFlow.TopToBottom            // LeftToRight by default
graph.activated.attach(m => open(m))           // clicked twice, or Enter
graph.selected.attach(k => showDetails(k))     // the chosen node's key
```

- **Nodes.** A key, a label and an optional `detailOf` line, in a box of the graph's own sized to its words
  (`GraphNode`), or the app's `renderer` at the size `sizeOf` gives. `NodeLook` gives an accent colour (a bar and an
  edge) or a dashed outline. Far out, a layer's nodes are outlines in one drawing until the narrowest is `detailFrom`
  (40) pixels wide, so a graph of thousands fits in quickly.
- **Edges.** Curves between the layers with arrowheads, drawn with `Drawing`s, a drawing for the edges leaving each
  layer. `EdgeLook` gives a colour, a dash and a width. An edge the layout turned round to break a cycle is still drawn
  from its source; one from a node to itself is a loop. A Roku and an Apple TV draw them as lines across and down
  (`curved`), which rectangles can show.
- **Events.** `nodeClicked`, `edgeClicked` (`edgeAt` finds one near a point), `activated`, `selected` and
  `selectedEdge`. The node under the pointer, else the chosen one, is `lit` with its neighbours in and out and the
  edges between them, and the rest fades. `neighbours(key)` answers them, `reveal(key)` brings a node into view, and
  `plan` is the layout (every box and route) with `layoutMillis`.
- **Keys.** With the focus, the arrows move among the nodes: along the flow an arrow follows an edge to the neighbour
  most in line, or goes to the nearest node in the next layer that way; across it, to the next node in the layer.
  This is the graph's own navigation, as a list moves its cursor; the app's focus is never handed on by position, and
  an arrow with no node its way leaves the graph as the focus layer says. Enter activates, Escape lets go, the view
  follows the chosen node, and a screen reader hears its name. The canvas's keys (+, -, 0; Fast Forward, Rewind and
  Replay on a remote) still zoom.
- **Semantics.** The graph is an `application` named by `description`, each node a button named by its label and
  detail.

Layout time on the JVM (random graphs of 1.5 edges a node): 50 nodes about 5 ms, 500 about 40 ms, 2,000 about 0.5 s.
In Chromium the demo's 2,000 modules lay out in about 0.3 s and show in under a second, and a pan step costs about
1 ms.

`mode @= GraphMode.Force` lays the graph out by forces instead (`ForceLayout`, below): linked nodes pulled together,
the rest pushed apart, none overlapping. It moves a step a frame and stops, frames and all, when it settles; the view
follows it as it first spreads out, until the app or the user moves the view. A change to the lists keeps each node
where it was and starts a new one beside its neighbours. A node can be dragged (pinned while it is), `force` is the
layout itself (`pin`, `reheat`, `settle`), `forceSettings` how it moves (`GraphView.forces` by default, for boxes with
words), `weightOf` how hard a node pushes, and `strengthOf` and `lengthOf` how hard and how far an edge pulls.
`forceStepped` fires after each step is drawn. Edges are straight, and `directed @= false` draws them without
arrowheads, for ties both ways; the arrows move to the neighbour, else the nearest node, most the arrow's way.

```scala
val graph = new GraphView[Word, Pair](words, pairs, _.text, _.text, _.a, _.b)
graph.mode @= GraphMode.Force
graph.directed @= false
graph.weightOf @= (w => 0.6 + w.count / 20.0)
graph.strengthOf @= (p => p.together / most)
```

### ForceLayout (`everyui.graph`)

A force-directed layout in plain shared code, positions only, for an app that draws its own nodes (on a `ZoomCanvas`,
say) or for `GraphView`'s force mode. Every node pushes the others away, each edge is a spring, a little gravity
holds it together and no two nodes overlap. It settles and stops by itself: each `tick` is hot at first and cooler
after (`alpha`), and once it is cool enough it is `settled` (about 300 ticks). As d3-force does it; the pushes of a
few thousand nodes are worked out over a quadtree (Barnes and Hut).

```scala
import everyui.graph.{ForceEdge, ForceLayout, ForceNode, ForceSettings}
import everyui.zoom.{ZoomGrab, ZoomItem}

val layout = new ForceLayout(ForceSettings(linkLength = 40.0))
layout.update(people.map(p => ForceNode.circle(p.id, radius = 6.0 + p.links, weight = 1.0 + p.links / 10.0)),
  ties.map(t => ForceEdge(t.a, t.b, strength = t.weight)))
layout.animate(() => canvas.items @= draw(layout))   // a tick a frame while it is warm; frames stop when it settles
canvas.grab = (x, y) => layout.nodeAt(x, y).map(k => ZoomGrab((mx, my) => layout.drag(k, mx, my), () => layout.drop(k)))
canvas.clicked.attach(p => layout.nodeAt(p.x, p.y).foreach(open))
```

- **Nodes and edges.** `ForceNode(key, width, height, weight, round)`: `ForceNode.circle(key, radius, weight)` or
  `ForceNode.box(key, width, height, weight)` (a label, kept clear of as a box). A greater `weight` pushes harder.
  `ForceEdge(from, to, strength, length)`: `strength` 1 by default, `length` edge to edge (the settings'
  `linkLength` where it is None). An edge to a key the layout does not have is left out.
- **Changes.** `update` again with the new lists: every node keeps its place by its key, a new one starts beside its
  neighbours already placed (the first layout too, breadth first, so each part of the graph starts together), and it
  warms only to `reheat` (0.1), so an added node settles in and the rest barely move.
- **The app's hand.** `reheat(alpha)` warms it again; `pin(key, x, y)` holds a node, `unpin` lets it go; `place`
  puts one somewhere and lets the forces move it on; `drag(key, x, y)` pins it where the pointer is and keeps the rest
  warm to follow, and `drop(key)` lets it go (still pinned if it was before).
- **Running it.** `tick(n)` steps it, `settle()` runs it to the end at once (a test, a first look), and
  `animate(onTick)` runs it a tick a frame on the app's frames, telling `onTick` after each, for as long as it is warm:
  the frame loop idles when it settles (When frames run) and wakes when it is warmed again. `stop` ends that.
- **Out.** `x(i)`, `y(i)`, `positionOf(key)` and `positions` (each node's centre), `boxOf(i)`, `bounds`, and
  `nodeAt(x, y)` for a pick.
- **Settings.** `ForceSettings`: `charge` (30 for a weight of 1), `theta` and `distanceMax` for the far pushes,
  `linkLength` and `linkStrength`, `gravity`, `centred`, `collide` and `collideIterations` with `padding`, `flow`
  (a directed graph's edges lean that way; None for an undirected one) and `flowStrength`, `alphaDecay`, `alphaMin`,
  `reheat`, `velocityDecay`, and `seed`: the same nodes, edges and seed lay out the same way every time, and the web
  and the desktop lay the demo out alike.

Settling from the start (300 ticks), co-occurrence graphs of about two edges a node: 100 nodes 20 ms (0.07 ms a tick),
1,000 nodes 0.3 to 0.5 s (1 to 1.7 ms a tick), 3,000 nodes 1.2 to 1.6 s (4 to 5 ms a tick) on the JVM; in Chromium
0.2, 3.6 and 13 ms a tick. `demo=forcegraph` shows 240 words, a frame a tick at about 57 frames a second in headless
Chromium, and asks for no frames once it settles.

### MapView (`everyui.map`)

`MapView` is a slippy map, as OpenStreetMap's is, in shared code over a `ZoomCanvas` (no JS map library): tiles from a
tile server, polygons and lines in latitude and longitude over them, markers that keep their own size at every zoom,
gathered into clusters where they crowd, all in Web Mercator at zooms 0 (the whole Earth in one 256-pixel tile) to 19.

```scala
import everyui.map.*
import everyui.map.MapFeature.{ClusterFeature, MarkerFeature, ShapeFeature}

val map = new MapView
map.size.width := panel.size.width()
map.size.height @= 420.0
map.tiles @= Some(TileSource.openStreetMap)            // or TileSource.template(url, attribution, subdomains)
map.shapes @= parcels.map(p => MapShape.polygon(p.id, p.ring,
  MapStyle(fill = Some(teal.withAlpha(0.35)), stroke = Some(teal), width = 1.5), label = p.name))
map.markers @= wells.map(w => MapMarker.pin(w.id, w.at, label = w.name))
map.cluster @= Some(MapCluster())
map.legend @= Some(new OwnersKey)
map.clicked.attach(c => c.feature match {
  case Some(ShapeFeature(s)) => open(s.key)
  case Some(MarkerFeature(m)) => show(m.key)
  case _ => ()                                           // a cluster glides in by itself
})
LatLngBounds.around(parcels.flatMap(_.ring)).foreach(b => map.fitBounds(b, padding = 32.0))
```

- **Where it looks.** `setView(center, zoom, animate)`, `fitBounds(bounds, padding, animate)` (as close as `maxZoom`
  allows; asked before the map has a size, it is done once it has one) and `zoomBy(levels)`, within `minZoom` and
  `maxZoom` (0 and 19). `center`, `zoom` and `bounds` are `Val`s that follow the view. `toScreen(latLng)` and
  `toLatLng(x, y)` convert with the map's own pixels; `WebMercator` has the projection itself (`toWorld`, `toLatLng`,
  `tileAt`, `tileBounds`, `tilesIn`, `metersPerPixel`, `zoomToFit`). `LatLng(lat, lng)`; GeoJSON writes `[lng, lat]`.
- **Moving it.** A drag or a finger pans, and so does the wheel; Ctrl (Command) and the wheel, a trackpad's pinch, two
  fingers and the + and - buttons (`zoomButtons`) zoom about where they are. A press gives it the keys: the arrows
  pan, + and - zoom; on a remote Fast Forward and Rewind zoom and OK clicks the middle of the view. `map.canvas` is
  the `ZoomCanvas` underneath: the thing to focus.
- **Tiles.** `TileSource(address, attribution, minZoom, maxZoom, retina, link)`: `address(tile, sharp)` is where a
  tile's picture is, so a test (or an app that makes its pictures) gives a function; `TileSource.template` fills
  `{z}`, `{x}`, `{y}`, `{-y}` (TMS), `{s}` (a subdomain, the same for a tile every time) and `{r}` (`@2x` on a screen
  sharper than a pixel a point, and the source is then `retina`). Only the tiles of the nearest whole zoom that cover
  the view and `tileMargin` (128 px) round it are asked for, nearest the middle first, `tileLoads` (6) at a time; one
  that leaves the view before it was asked for is never asked for; one not yet come shows the nearest tile above it
  drawn larger (or those below it), so a zoom never blanks; `tileCache` (256) that came are kept, the longest unused
  let go first. Past the source's `maxZoom` its closest tiles are drawn larger.
- **Credit and scale.** The source's `attribution` is always shown in the bottom right (a link where it has one);
  OpenStreetMap's licence requires it. The scale bar (`scaleBar`) shows a round distance at the middle of the view, in
  metres or, with `imperial`, feet and miles.
- **Shapes.** `MapShape(key, rings, closed, style, label, hits, from, until)`, or `MapShape.polygon(key, ring, style)`
  and `MapShape.line(key, points, style)`. A polygon's rings fill by the nonzero rule, so a ring wound the other way (a
  GeoJSON hole) is a hole. `MapStyle(fill, stroke, width, opacity, dash)`: the width in pixels of the screen at every
  zoom, `dash = Some(MapDash(on, off))`. They are drawn as one `Drawing` in screen pixels for the view and half a view
  round it, each ring thinned to points a pixel apart and cut to that frame, so a county outline at a state's zoom is a
  handful of points. `from` and `until` show a shape only between two zooms (a section grid close in).
- **Markers.** `MapMarker(key, at, make, anchor, label, hits, from, until, clusters)`: `make` is any component, sized by
  itself, made only as it comes into view and let go a while after it leaves (`keep`, 300); `anchor` is the point of it
  at the place (`MapAnchor.Bottom` for a pin). `MapMarker.pin`, `.dot` (a rounded box, drawn everywhere) and `.text`
  (words with a dark edge) are ready-made. `MapCluster(cell, until, least, make, zoomsIn)` gathers the markers of each
  square of `cell` pixels (fixed to the world, so a pan does not reshuffle them) below zoom `until`; a click on one
  glides in to its markers.
- **Hits.** `clicked` hears a `MapClick(at, feature, modifiers)`, and `hovered` is the feature under the pointer:
  `MarkerFeature`, `ShapeFeature` or `ClusterFeature`, each with the app's `key`. Markers are found by their box,
  polygons anywhere inside, lines within `slop` (4) pixels. A feature's `label` shows in a tip as the pointer rests on
  it (`tips`). `featureAt(x, y)` asks directly. `hits = false` leaves a feature to the eye alone.
- **Legend.** `legend` is any component, shown over the map in `legendCorner` (`MapCorner.TopLeft` by default), clear
  of the buttons, the credit and the scale bar.

Panning moves the layers, laid out for a frame of the view and half a view round it, without laying out anything
again until the view leaves that frame; a zoom lays them out for the new scale. `demo=map` (259 polygons, 5 pins, 1,000
clustered dots and 257 labels) in headless Chromium without a GPU: a drag at 60 frames a second without a dropped
frame (under 2 ms of script a move), with or without clustering and with 600 sections; a wheel zoom 5 to 15 ms of
script a step, 60 frames a second with the odd frame at 33 ms (1,000 unclustered markers zooming out: some 83 ms at
worst).

The web, the desktop and Android draw everything. A Roku and an Apple TV draw the tiles and the markers that are
components (`dot`, `text`, the app's own); of the shapes and the pin only what rectangles can (`everyui.draw.Block`);
they move by the remote. A Roku computes in single precision, so past zoom 16 what it draws may be a pixel or more
out. Tests and demos never use OpenStreetMap's own server, whose tile usage policy forbids heavy use: `demo=map` draws
its tiles in the page, and takes `tiles=<template>` for a local server's.

### Tray (`everyui.tray`, the desktop)

An app that goes on in the background puts an icon in the desktop's tray. `Tray.supported` says whether there is a
tray to show one in. `Tray.show(icon, tooltip)` puts it there and answers a `TrayIcon` (None where there is no tray),
and the app then goes on with its windows closed. Each of its parts is a Var, and the panel is told as it changes:

- `icon` (a `TrayImage`: `TrayImage.png(bytes)`, `TrayImage.disc(colour)`, or pixels) and `badge`, a dot of a colour
  at its corner for a status (connected, away, stopped);
- `title` over `tooltip`, what a pointer resting on it says;
- `attention`, asking to be looked at;
- `menu`, the panel's menu on a right click: `MenuItem`s, with separators, ticks (an `on` followed as it changes),
  submenus and entries out of use. A change of words or ticks alone (a line of live numbers) shows in the menu while it
  is open;
- `popover`, what a left click opens beside the icon: a component the app makes afresh each time, in a window of its
  own with no frame, which takes the focus and shuts as it loses it, with Escape, or with another click. `activated`
  hears each left click. `openPopover()` opens it from code, beside the icon (where macOS and Windows say the icon
  is; on Linux, whose panel says so only with a click, where the last click was, or before one at the main screen's
  corner where trays are as a rule), and `closePopover()` shuts it.

`Tray.notify(title, body, actions, clicked)` shows a notification through the desktop's notification server, with a
button for each action. It works where there is no tray too, so an app with none says there what it would have shown.
Launched with `--headless=1`, the app opens no window, and the tray is all of it.
An app with several windows on the desktop shows one icon: the primary window's. In the other windows `Tray.show` answers
an icon that stays out of the tray until that window takes over, and `Tray.notify` does nothing (Windows on the
desktop, `everyui.window`).

```scala
import everyui.tray.{Tray, TrayImage}

if (Tray.supported) Tray.show(TrayImage.png(logo), "Client").foreach { t =>
  t.badge := Some(if (connected()) Color.Green else Color.Grey)
  t.menu := List(MenuItem("CPU " + cpu() + "% · Mem " + mem() + "%", enabled = false), MenuItem.separator,
    MenuItem(if (running()) "Stop" else "Start", () => toggle()))
  t.popover @= Some(() => new MachineCard(machine))
}
else Tray.notify("Client", "Running in the background")
```

On Linux the icon is a StatusNotifierItem and its menu a DBusMenu, spoken over the session bus by EveryUI itself
(`DBusConnection`, with no library and nothing AWT, for a native image). KDE, COSMIC, XFCE and others draw them, and
GNOME does only with its AppIndicator extension; on GNOME without it `supported` is false. The icon registers again as
a panel restarts. On macOS it is an NSStatusItem in the menu bar with an NSMenu, and on Windows an icon in the
notification area, both reached through the FFM API. The example app shows it all with `--demo=tray`
(`sbt "desktop/run --demo=tray --headless=1"`).

#### In a native image

The `everyui-desktop` jar carries GraalVM metadata under `META-INF/native-image/com.outr/`, which `native-image` reads
from the classpath with nothing to pass:

- `everyui-desktop-tray-macos` and `everyui-desktop-tray-windows`: the tray's native calls (the FFM downcalls and
  upcalls, and what they are found by);
- `everyui-desktop-fonts`: EveryUI's faces (`everyui/fonts/*.ttf`), which `Host.font` reads from the classpath where the
  app has no `assets/fonts/` beside it;
- `everyui-desktop-javafx-macos` and `everyui-desktop-javafx-windows`: what JavaFX needs there to start, open a window
  and draw: glass's window, view and menu bar classes and the JNI they speak, the fonts' (Core Text, DirectWrite),
  every stock shader and effect of Prism (ES2 on macOS, Direct3D on Windows, and the software pipeline on both), and
  JavaFX's native libraries. An entry for a type every platform has applies only once glass's application for that
  platform is reached (but for the few the toolkit reaches as it starts, which every platform needs alike), so neither
  set changes what an image for another platform does. VoiceOver and Windows' accessibility are not in them (GraalVM
  25 cannot build glass's accessibility classes for macOS). The macOS set is proved by a native image on macOS; the
  Windows set was traced under Wine and has not yet been built natively.

An app's own classes (its components' lazy values, what it reaches by reflection, its resources) are still its own to
trace, with GraalVM's agent: `java -agentlib:native-image-agent=config-output-dir=<dir> ...` on a run that goes through
what the app does, its own windows and popovers included, then `-H:ConfigurationFileDirectories=<dir>` for the build.
A run that opens no window records nothing of JavaFX's windows. On macOS and Windows an app can leave JavaFX's own
entries out of what it traced, and rely on EveryUI's.

`everyui.tray.TrayProbe` shows a tray icon with a menu and a popover, and says each callback: a platform's tray, and the
metadata, checked with no app. With `--popover` it opens its popover from code and shuts it, then opens a plain window
(a framed Stage with a few components) and shuts that, and says so (`[probe] popover opened`, `[probe] popover closed`,
`[probe] window opened`, `[probe] window closed`):

```
java --enable-native-access=ALL-UNNAMED -cp <everyui-desktop, its dependencies and JavaFX> everyui.tray.TrayProbe \
  --popover --seconds=12
```

Built as a native image and run so, it is the check that an image opens a window; run under the agent, it records what
a window reaches on that platform.

The Qt backend (`everyui-qt`) has the same `everyui.tray`: the same Linux code, over a socket of its own.

### SplitButton (`everyui.menu`)

A main action with an arrow beside it that drops a `Menu` of alternatives. The menu also opens on the menu key, on
Down with a keyboard, and on OK held (a remote's long press).

```scala
val commit = new SplitButton("Commit", () => commit(),
  List(MenuItem("Commit and Push…", () => commitAndPush()), MenuItem("Amend", () => amend())),
  moreLabel = "More commit actions")
```

### An iPhone's and an iPad's own fields (`Platform.nativeInput`)

On an iPhone and an iPad (everyui-tvos's iOS build: one emitted app, `#if os(iOS)` in its runtime) a field is the
platform's own, typed in where it is, as on Android and the web: `Platform.nativeInput()` is true there (`!tv()`), and
an `InputView`, a `TextInput`, a `TextArea`, a `SearchField`, a `Composer` and a `RichTextEditor`'s Markdown are a
`UITextField`, or a `UITextView` for a box of lines, placed, sized and styled by EveryUI (its face, size, colour,
italic, letter spacing on a line, its alignment and direction), with no edge, ground or inset of its own. Nothing in
the app changes: NaboTV's `DeviceField` (`new InputView(secure)`, `node.focusInput(true)`) is the iPhone's own field
with the keyboard on the screen, not its TV keyboard and not a dialog. An Apple TV keeps its remote's way: no field of
its own (`nativeInput` false), its fields asking the platform's keyboard for their words (`Platform.editField`).

- **Its words** both ways (`text`): each edit the person makes (typing, a paste, dictation, an input method's words
  as it composes them) reaches `text`; the app's own does not come back as one. Words the app sets that are the ones
  an input method is composing (marked text, a Japanese or Chinese keyboard's before they are chosen) leave them
  composing, so a value bound both ways never ends a composition; Return while composing finishes the words, as the
  keyboard does, and is not the field's Return.
- **The keyboard**: `focusInput(true)` gives the field the keyboard and brings the one on the screen up, `false` takes
  it away; a `TextInput` and a `TextArea` do it as `editing` changes. The field's touches are its own only while it
  has the keyboard, as Android's field's are: before that a tap on it is the app's (the component round it starts
  editing it) and a drag on it scrolls the page it is in. A tap on it while it has the keyboard places the caret.
- **Heard**: `onInputFocus` as it takes the keyboard (the app's `focusInput`, or a tap), `onInputDone` as it gives it
  up (put away, another field taking it, the focus moved off), and `selected` as the caret moves or words are chosen.
- **Return** in a field of one line, where the app hears its action (`onInputAction`, as `DeviceField` does), is
  `onInputDone` and then the action, as Android's action key is. Where it does not, Return is Enter, pressed and let go
  as a keyboard's is, so a `TextInput` submits (`submitted`) and, with the keyboard on the screen, ends its typing,
  as on the web; then the keyboard is put away where the field still has it, unless its key says Send. "Return in a
  field of one line" below is the rule on every platform. In a box of lines Return is a line break.
- **What it asks for** (`autofill`, `numeric`, `literal`, `secure`, `action`) is said as UIKit has it: `secure` hides
  what is typed (`isSecureTextEntry`), as a password's token does; the token is its `textContentType`, so a sign-in
  offers the Keychain's passwords (`Username`, `CurrentPassword`), a new one suggests one (`NewPassword`) and a code
  sent by text is offered (`OneTimeCode`); its keyboard follows (an email address's for `Email` and `Username`, a web
  address's for `Url`, a phone's for `Tel`, the number pad for `OneTimeCode`, a card's number and `numeric` whatever
  the token); `action` is its return key (Done, Search, Next, Go, Send). Words to be read are capitalised at each
  sentence and corrections offered, names and addresses capitalised by word, and a sign-in, an address, a code, digits
  and a `literal` field neither, with no smart quotes or dashes (Android's `prose` and its exceptions).
- **The caret** (`caret`, `selection`, `select`, `replace`, `selectAll`, `selectOnFocus`) is UIKit's, in a string's
  UTF-16 units as everywhere; `replace` goes through UIKit's undo.
- **Pasting** (`pasted`, `pastedFiles`): the edit menu's Paste and a keyboard's Cmd+V are asked about before they land;
  a pasteboard of pictures offers Paste where the field takes them, and each is handed over as a PNG with no name of
  its own.
- **The keyboard over the app**: while the keyboard on the screen is up, `Platform.screenHeight` is the root less what
  it covers, told as it comes, goes and changes height (`Platform.onResize`), so the app is laid out above it, and a
  `ScrollContainer` holding the field typed in brings it back into sight (a field at the foot of a form, a composer).
  After each edit the caret is brought into view in the box's own words and in every scroll it is in
  (`InputView.showCaret`), as on Android and Qt. An iPad's keyboard that floats covers nothing the app moves for.
- **VoiceOver** reads the field itself, as UIKit's text field it is: its label (a `TextInput`'s), its hint, its words
  as its value.

A box of lines' words scroll in it while it is edited, and a growing `TextArea` is as tall as its `UITextView` lays its
lines out (`onWordsHeight`). Code (`TextArea.code`) wraps its long lines there: a `UITextView` does not scroll
sideways. `tvos/iosInputCheck` types into all of this on an iPhone simulator (demo=fields), and `tools/apple-drive.sh
type` types into the field the keyboard is in.

### Return in a field of one line (`action`, `ReturnKey`)

Return in a field of one line does the same on every platform: Return on a keyboard (the web, the desktop, Qt, an
iPad's), Enter on a remote, the action key of a keyboard on the screen (Android's, an iPhone's, a phone browser's) and
the OK of the platform's keyboard where there is no field of its own (a Roku, an Apple TV). What it does is the field's
`action` (`TextInput.action`, `InputView.action`), which is also what the key says on a keyboard that labels it:

| `action` | Return | where the keyboard is on the screen |
|---|---|---|
| `"done"` (the default), `"go"`, `"search"` | submits (`submitted`) | the typing ends, the keyboard put away |
| `"send"` | submits | the typing goes on, the keyboard kept up for the next message |
| `"next"` | submits nothing; the focus moves on to the next field, as Tab moves it | the next field is typed in, the keyboard kept up |

```scala
val email = new TextInput("Email")
email.action @= "next"          // on to the password
val password = new TextInput("Password", secure = true)
password.submitted.attach(_ => signIn())   // "done": submits, the keyboard put away
```

A field with a keyboard at hand keeps its typing after it submits, as a browser's does; its focus is its caret. A
`SearchField`'s key says Search. A `TextArea`'s Return is a line break (Primary+Enter submits it). The rule is
`everyui.text.ReturnKey`, and each backend brings the key to the app the same way:

- **A field the app hears the action of** (`InputView.node.onInputAction`, as NaboTV's `DeviceField` does): the key is
  `onInputDone` and then the action on Android and an iPhone, the keyboard on the screen put away first; the web hears
  the action as Enter goes down, and a phone's browser puts its keyboard away after. A `"send"` key leaves the keyboard
  up and is heard as the action alone.
- **Every other field** (a `TextInput`, a `SearchField`, a bare `InputView`): the key is Enter, pressed and let go
  through the app's key hook, as a keyboard's Return is on the web and the desktop, which a `TextInput` takes as its
  return key (`TextInput.keys`' `input.submit`). Where the keyboard is on the screen and the field still has it once
  the app has heard Enter and left it to the field, the keyboard is put away and `onInputDone` told, unless the key
  says Send; an Enter the app's key hook took (a completion chosen, a row editor's commit, a press) is the app's to
  finish, the keyboard left as it is. Android's action
  key had only ended the typing, `submitted` never heard, before 0.1.81; it is Enter now, as an iPhone's Return is.
- **A Roku and an Apple TV**: the platform keyboard's OK sets the value and is the return key, and so is Enter typed
  in from a phone's remote app (`Container.typeInto`); "next" moves the focus on, lighting the next field without
  opening its keyboard.

A phone's browser is told apart by its touch screen with no fine pointer (`Nodes.touchKeyboard`); a TV's browser keeps
its keyboard's own ways (`SystemKeyboard`). JavaFX and Qt have a keyboard of keys, and nothing is put away there.
`FieldReturnSpec` checks the rule with a keyboard at hand and with the keyboard on the screen, and
`tvos/iosInputCheck` presses an iPhone's Return, Next and Search keys (demo=fields).

### TextArea (`everyui.text`)

A box of lines to type in: a commit message, a note. It wraps, scrolls when its lines outgrow it, and shows its
`placeholder` while empty. `value` is what it holds, both ways. Enter starts a new line, and Primary+Enter (Ctrl, or
Cmd on a Mac) is heard on `submitted`. With `grow = true` it is as tall as its lines, from `minHeight` to `maxHeight`,
and scrolls past that.

```scala
import everyui.text.TextArea

val message = new TextArea(placeholder = "Commit message", width = 360.0, grow = true, maxHeight = 200.0)
message.value @= draft()
message.submitted.attach(text => commit(text))
```

While it is being edited, the keys it types with (Enter, the arrows, the page keys, Backspace) go on to the
platform's own field and the focus layer makes no other use of them. Tab and Escape still move the focus and go back,
and the app's commands still run first. On a television it works as `TextInput` does: the focus only lights it, and
OK brings up the platform's keyboard. A component that wraps a platform field says which keys are its typing with
`Component.typesEvent`; those keys reach its `event.key.down` and then the platform, untouched. `TextInput` now does
this too. Before, it kept Backspace, Space and the arrows from its own field while it was being edited.

### Wheel and touchpad speed (`wheelSpeed`, `touchpadSpeed`)

How far the wheel scrolls is two Policies of `Double`, the app's in `ScrollContainer.defaults` and each scroll's own:
`wheelSpeed` multiplies the platform's distance for a mouse wheel's notch, `touchpadSpeed` the pixels a touchpad
gives. Both are 1 by default. A scroll's own value, once set, takes the app's place; it does not multiply it. So a
scroll goes at its own speed if it has one, else at the app's, times the platform's distance. Each turn reads the
speed as it comes, so a change applies from the next notch.

```scala
ScrollContainer.defaults.wheelSpeed @= 1.5      // every scroll: a notch half as far again
ScrollContainer.defaults.touchpadSpeed @= 0.8   // every scroll: a touchpad's pixels a little slower
sidebar.wheelSpeed @= 0.5                       // this one: half the platform's notch, whatever the app's
sidebar.wheelSpeed.reset()                      // the app's again
```

The scrolls that have them are `ScrollContainer` and `VirtualList`, with the tables and logs built on a list going
sideways at their list's speed. A `PdfView`'s pages follow the app's. The platform's distance for a notch:

| Platform | A notch | A touchpad |
| --- | --- | --- |
| Qt (Linux) | 120 px (Chrome's three lines of 40) × the system's lines a notch / 3, by the angle in proportion | its pixels, 1:1 |
| Qt (Windows) | 100 px × the system's lines / 3 | Windows gives no pixels: its fraction of a notch, at `wheelSpeed` |
| Qt (macOS) | the system's accelerated lines × 40 px (`macNotch`) | its pixels |
| JavaFX | JavaFX's delta (40 px a notch) | its delta, where JavaFX says fingers turned it (macOS); on Linux and Windows a touchpad's turn is taken for a wheel's |
| Android | 40 px | not told apart: every turn at `wheelSpeed` |
| web | the browser's | the browser's |

How Qt tells a wheel from a touchpad (off macOS): a turn is a touchpad's, and goes by its own pixels one for one, where
it comes in a scroll phase (Qt gives one to a finger's scroll alone), from the system (`MouseEventSynthesizedBySystem`,
Wayland's finger or continuous source), with pixels and no angle, or from a device X11 names a `TouchPad`. Anything else
is a mouse wheel's and goes by its angle in proportion, whatever pixels come with it: (angle / 120) × the notch above ×
`wheelSpeed`, never rounded per turn and never held until a whole notch has built up. On Wayland the device says nothing:
Qt hands every turn from the seat's one pointing device, which it names a `TouchPad` wherever the compositor offers
pointer gestures (KWin and Mutter do), so before 0.1.87 a wheel's turn on KDE Plasma went the compositor's 15 pixels a
notch in place of 120. A high-resolution wheel (Logitech's, which Linux gives in eighths of a notch, 15 each) goes a
notch for eight eighths. KDE's ScrollFactor scales the angle before Qt sees it and is honoured as Chrome honours it: at
1.5 a click sums to 180 (eighths of 22 and 23) and scrolls 180 px. Fractions of a pixel are kept from one turn to the
next, through to the scroll's offset.

On the web a `ScrollContainer` is scrolled by the browser, at its own pace, and its speeds have no effect there. A
`VirtualList` scrolls its rows itself on the web too, so its speeds apply. The browser gives a touchpad's turn and a
wheel's both in pixels and does not say which, so every turn there goes at `wheelSpeed`. A Roku and an Apple TV have no
wheel. A box of lines (`TextArea`) scrolls its words at the platform's own pace before the page.

### A scroll bar for a component that scrolls itself (`ScrollBar`)

`everyui.component.ScrollBar` is the thin bar a rail (`ScrollContainer(horizontal = true)`) draws along its foot on Qt
and JavaFX, for a component that moves what it holds itself rather than in a ScrollContainer (a `PdfView`'s pages): a
rounded handle 6 thick in the theme's muted colour, 2 in from the edge (along the foot, or down the right side, the left
in a right-to-left language), as long against the edge as what shows is against the whole (at least 24). It shows
while there is more than shows, as long as the pointer is over the component it is put in, a moment after the scroll
moves, and while it is dragged. Dragging it calls back with the offset to scroll to; with a paging callback, a press on
the track either side of the handle pages that way (-1 back, 1 on). The component tells it where the scroll is as that
changes:

```scala
val bar = new ScrollBar(viewport, vertical = true, to => scrollTo(to), Some(way => scrollBy(way * viewHeight)))
bar.place(offset, contentHeight, viewHeight, shown = barOn)   // reversed = true runs it back from the far end
bar.inset = 8.0                                                // stop short of the corner another bar runs into
```

`ScrollBar.drawn` says whether a scroll shows a bar here: where a ScrollContainer shows one, which is the desktop and
the web but for a touch screen alone; not Android, an Apple device or a television. A ScrollContainer's own rail bar is
this one, looking and behaving as before.

### A TextArea in a page that scrolls (`scrollChain`, `ScrollChain`)

Matt's ruling (2026-11-30): a scroll over a `TextArea` whose words overflow scrolls its words first, and only once they
are at their end does it go on to the page it is in, as a browser's `overscroll-behavior: auto` has it. That is the
wheel, a touchpad, a finger's drag, and the page keys while it is edited (once a page key moves neither the caret nor
the words, the next moves the page a page). A box whose words all show passes every scroll straight to the page.
Read-only boxes and `code` do the same (code's long lines scroll sideways first under a sideways turn). The choice is
a Policy, `scrollChain`, following the app's `TextArea.defaults.scrollChain` (`ScrollChain.Chain`); `ScrollChain.Contain`
keeps a scroll the way its words overflow in the box, even at their end, as `overscroll-behavior: contain` does.

```scala
import everyui.component.types.ScrollChain

TextArea.defaults.scrollChain @= ScrollChain.Contain   // every box
log.scrollChain @= ScrollChain.Contain                 // this one
log.scrollChain.reset()                                // the app's again
```

The web is the browser's own (`overscroll-behavior`; its page keys too, which also bring the box's top into view as
they reveal the caret). The desktop decides each turn before JavaFX's scroll hears it, so a touch screen's drags chain
too (JavaFX's own scroll keeps every one there). Qt hands a turn the words can take to the editor, Shift's sideways
turn included, and a finger's drag scrolls the words as a phone's does (a tap puts the caret, a drag never chooses
words), its first move deciding whether the words or the page have the drag; a mouse's drag in an editor chooses words
and never drags the page under it. On Android a box whose words overflow takes a finger at once (a tap starts editing
it, as a tap on the box did), and the page takes the drag that starts with the words at their end; the wheel is
Android's own. A Roku's and an Apple TV's box does not scroll its words, and every scroll is the page's.
`InputView.scrolled(across)` says how far a box's words are scrolled (0 where they all show, and on a Roku or an
Apple TV). `demo=textscroll` shows it, `contain=1` contained; webcheck's `TextScrollCheck` and `tools/check.sh
--android` drive it in a real Chrome and on an emulator.

### Code in a TextArea (`code`)

`code @= true` on a `TextArea` shows code as a Markdown code block does, to read (with `readOnly`) or to edit: in
EveryUI's monospaced face (`TextArea.codeFace`, Roboto Mono), each line kept whole and scrolled sideways rather than
wrapped, a tab's stops `TextArea.codeTabs` (4) columns apart, `literal`, on the code wash (`MarkdownView.codeColour`).

```scala
val source = new TextArea(width = 360.0, grow = true)
source.code @= true
source.readOnly @= true
source.value @= script
```

The web's `textarea` is `white-space: pre` with `tab-size`, the desktop's `TextArea` does not wrap and its words take
the tab size, and Android's `EditText` scrolls sideways with tab stops set on its words. A Roku's and an Apple TV's
box shows its tabs as spaces to the next stop, a long line wrapped. Any component's words take
`tabSize` (`Prop[Int]`, the platform's own until set; a Markdown code block's and a `CodeView`'s are 4).

### Read-only fields (`readOnly`)

`readOnly @= true` on an `InputView`, a `TextInput` or a `TextArea` shows the value as the field does, where it can be
focused, chosen and copied, but typing, deleting and pasting change nothing: a share link, a key, a message to copy.
It is not `disabled` (out of use, which a screen reader hears as such): it looks as it did, and a screen reader hears
it is read-only.

```scala
val link = new TextInput("Share link")
link.value @= shareUrl
link.readOnly @= true
```

The web sets the field's `readonly` attribute and `aria-readonly`; the desktop makes the JavaFX field not editable,
which leaves its look; Android takes the `EditText`'s key listener away and makes its words selectable, so it offers
no paste and brings up no keyboard, and TalkBack reads it as not editable. An iPhone's and an iPad's field
takes no typing and brings up no keyboard (a box of lines is not editable), its words still chosen and copied. A
Roku's and an Apple TV's fields are only their words, and a read-only one asks the platform's keyboard for nothing
when it is clicked.

### Literal fields (`literal`)

`literal @= true` on an `InputView`, a `TextInput`, a `TextArea` or a `SearchField` says the field holds text meant
exactly as it is typed (a path, a shell command, an identifier or slug, a pattern, a branch name, a host, a key, code),
so the platform does not check its spelling, correct it or capitalize it. It says nothing to autofill: a field can be
literal and filled (a username is both), and `autofill` stays as it was.

```scala
val folder = new TextInput("Folder")
folder.literal @= true          // /home/matt/projects/nabotv, with no red underlines
```

The web sets `spellcheck="false"`, `autocapitalize="none"` and `autocorrect="off"`, as it already did for the
username, email, url, password and one-time-code autofill tokens. Android's field is plain text with no suggestions
(`TYPE_TEXT_FLAG_NO_SUGGESTIONS`) and no capitals, rather than the visible-password variation keyboards also honour,
which would tell autofill it is a password. An iPhone's and an iPad's field has no capitals, corrections, spell
checking, smart quotes or smart dashes. The desktop (JavaFX) checks no spelling to begin with, and a Roku's and an
Apple TV's text comes from the platform's own keyboard, which is left as it is.

### Fields of digits (`numeric`)

`numeric @= true` on an `InputView`, a `TextInput` or a `SearchField` says the field holds digits (a PIN, a code, a
count), so a phone shows its number pad rather than its letters. Like `literal` it says nothing to autofill: a code
sent by text is `autofill @= Some(Autofill.OneTimeCode)`, which brings up the number pad already and offers the
code; a PIN is `numeric` alone, so it is not offered one. A `secure` field stays hidden.

```scala
val pin = new TextInput("PIN", secure = true)
pin.numeric @= true             // the number pad, the digits hidden, no code offered
```

The web sets `inputmode="numeric"` (and no spelling, corrections or capitals); a hidden field stays a password field.
Android makes it a number field (`TYPE_CLASS_NUMBER`), a hidden one a number password
(`TYPE_NUMBER_VARIATION_PASSWORD`), which takes digits alone. An iPhone's and an iPad's field shows the number pad
(`numberPad`), a hidden one still hidden. Elsewhere, and on the web, a keyboard or a paste can
still type letters, so a field that must hold digits alone checks them (`pasted`, the form's rules). Its words run
left to right, as a literal field's do. The desktop has no keyboard of its own, and a Roku's and an Apple TV's is
the platform's.

### Choosing all a field holds (`selectAll`, `selectOnFocus`)

`selectAll()` on an `InputView`, a `TextInput` or a `SearchField` chooses all it holds, so what is typed next replaces
it. `selectOnFocus @= true` does it each time the caret arrives in the field, as a browser's address bar does: a
click or a tap on the field chooses it all as the press lets go, Tab or the app's `focus()` chooses it at once, a
second click once the field has the caret places the caret as ever, and a press that drags out a range keeps that
range. Focus given back to a field rather than newly taken (the window or the tab come back to, a field put back after
it moved, still being typed in) chooses nothing. It is off by default.

```scala
val address = new SearchField(width = 600.0)
address.value @= tab.url
address.selectOnFocus @= true    // a click in it, then typing, replaces the address
```

On the web the choice waits for the press's click, since the browser places the caret as the press goes down and moves
it again as it lets go; the desktop does the same over JavaFX's field, and Android uses its `EditText`'s own
`setSelectAllOnFocus`. An iPhone's and an iPad's field chooses it all as it takes the keyboard. Left off, each keeps
its field's own ways: a browser puts back the field's last choice on Tab, and JavaFX chooses all of a field the keys or
the app focus anyway (never one a press focuses). A Roku's and an Apple TV's fields are only their words, edited in
the platform's keyboard: there both change nothing, and focus arriving by the remote never chooses anything.

### Completing what is typed (`completions`, `CompletionSource`)

`completions` on a `TextInput` or a `TextArea` (`Var[Option[CompletionSource]]`, None by default) lists choices for
what is being typed, as the composer lists people after '@': a recipient, a search, a tag, a city. The source is
handed the piece being typed and answers with a `Task[Vector[Completion]]` (`everyui.chat.Completion`: its `label`,
a line of `detail`, `insert`, what goes in, and a `picture`), as late as it likes: an answer for a piece since typed
on, or one coming after the list was closed, is dropped, and an answer of nothing closes the list.

```scala
import everyui.chat.Completion
import everyui.text.CompletionSource

val to = new TextInput("To")
to.completions @= Some(CompletionSource(typed => people.find(typed).map(_.map(p =>
  Completion(p.name + " <" + p.email + ">", p.email))), separators = ",;", after = ", "))
to.completed.attach(c => Platform.log("added " + c.insert))

val city = new TextInput("City")
city.completions @= Some(CompletionSource(typed => cities.search(typed), rows = 5))
```

A place field whose past entries can be forgotten while typing:

```scala
place.completions @= Some(CompletionSource(typed => recent.find(typed).map(_.map(p => Completion(p, p,
  actions = Vector(CompletionAction(MaterialIcon.Close, "Remove", () => recent.forget(p), removes = true)))))))
```

- **The piece.** With no `separators` it is the whole field, its spaces left out. With some (",;" for addresses, ","
  for tags, " \n" for words in a box of lines) it is what the caret is in between them, its leading spaces left out:
  "ann@example.com, os" asks for "os", and with the caret inside "ossi" what comes before the caret is asked about and
  the whole piece replaced. A piece shorter than `minimum` (1) asks nothing. Moving the caret (Home, End, a click)
  into another piece while the list shows asks about that one.
- **The list** shows under the field, as wide as it, or over it where there is no room under it (a phone with its
  keyboard up), and where neither side has room for all its `rows` (6), as many as fit; past them it scrolls, the lit
  one kept in view. It takes no focus: the keys stay in the field.
- **Keys** while it shows, with no modifier: Down and Up move the lit row, going round; Enter and Tab put the lit one
  in; Escape closes the list, and only the list, so a field in a dialog keeps its dialog, and Back is not heard.
  Home, End and the rest are the field's. With no list, Enter submits (a box of lines types a new line) and Tab moves
  the focus, as ever.
- **The pointer**: resting on a row lights it, a click or a tap chooses it. A press on the list leaves the field its
  caret, and a phone its keyboard.
- **Choosing** puts `insert` in the piece's place, `after` following it unless a separator follows already, the caret
  after it and the field still being typed in; `completed` hears the `Completion` chosen. What went in asks for
  nothing more until it is typed on.
- **Closing**: as the field loses the focus or stops being typed in, on Escape, when the source answers nothing, when
  `completions` changes, and as the field is taken apart (`dispose`), which lets go of all it followed. `completing`
  says whether the list shows.
- **A row's own actions** (`Completion.actions`, `Vector[CompletionAction(icon, label, run, removes = false)]`) are
  small buttons at its end (its start, right to left), each `label` its tooltip: a past entry's × that forgets it, say.
  Pressing one runs `run` and does not choose the row: the field keeps the focus, the caret and a phone's keyboard,
  the list stays open, a `removes` action's row is gone from it at once (the list closing with its last row), and the
  source is asked again for the same piece, its answer shown with the same row lit, so what `run` changed shows.
  Shift+Delete in the field runs the lit row's `removes` action, as a browser removes its own suggestions
  (Shift+Fn+Delete on a Mac's keyboard); where the lit row has none, the key is the field's. To a screen reader each
  is a button named for what it does and the row ("Remove, Parma"), and the option describes them
  ("Remove (Shift+Delete)", `aria-description` on the web).

To a screen reader a `TextInput` with completions is a combo box (`role="combobox"`, `aria-expanded`), and either
field says `aria-autocomplete="list"`, controls the list (`aria-controls`, a `listbox` of `option`s, the lit one
`aria-selected`) and names the lit row as its active one (`aria-activedescendant`), the page's focus staying in the
field, so the reader reads the lit choice as Down and Up move it. The web also turns the browser's own list of what
was typed before off (`autocomplete="off"`) where the app has said nothing of `autofill`. Android has no active
descendant for a field: TalkBack, where it is on, reads the lit row out as it is lit, and the field's state says
"expanded" or "collapsed". JavaFX has none either: the desktop names the field by its lit row while the list shows,
as a list is named by the row under its cursor, and gives it its own name back as the list closes. A Roku and an
Apple TV have no typing to complete, so a source there is never asked.

The composer shares the list (`CompletionPopup`) and its keys (`CompletionKey`, which `ComposerKeys` follows) with
these fields; its '@' and '/' completions are unchanged and draw no actions. The example's `demo=completion` has To
and Cc address fields, a city searched by the whole field, each city with a × that forgets it, a box of lines
completing `#tags`, and the city in a dialog (`dialog=1`).

**Emoji in a field (`emojiShortcodes`, `emoticons`, 0.1.90).** A `TextInput` and a `TextArea` have the composer's
two flags, both off by default: `emojiShortcodes` makes `:tada:` 🎉 as its closing colon is typed and lists the emoji
whose names start with what follows a colon after two letters (`:smi`), in the field's own list of completions, ahead
of its `completions` source (the one chosen in its name's place with a space after it, and not told on `completed`);
`emoticons` makes `:)` 🙂 and the composer's other faces as a space or a new line is typed after them, or as the field
is submitted. Backspace straight after either puts back what was typed. They work as the composer's do (see Composer:
the same converter, `Emoji.convertTyped`), only on what the person types, never in a secret field or a read-only one,
and only where the platform has a field of its own. The rich text editor has them too (`RichTextEditor`, 0.1.91).

**A paste never converts (0.1.91).** In every field (a `TextInput`, a `TextArea`, a `Composer` and the rich text
editor) only what the person types makes emoji: a paste never does, and neither does what it put in, by a space or a
colon typed after it or as the words are sent or submitted, so a pasted log ending in `:)` stays exactly as written; a
face typed after it still converts, and is sent as its emoji. A field knows a paste from its platform's own (the web's
`paste` event, JavaFX's `paste`, Android's Paste and its keyboard's, Qt's and UIKit's, all heard before the words
land, as `pasted` is asked), so words put in several at a time that are not a paste (an input method's commit,
autocorrect) are typing, and a face they close converts. A phone keyboard's own clipboard chip types its words rather
than pasting them, and a word dragged into a field is not a paste, so those are taken for typing. The converter
remembers what was pasted in `EmojiTyped.pasted` (each a `PastedSpan(at, length)`, following the words as they
change); `Emoji.convertTyped(…, pasted = true)` is a paste. A face typed at the end of a line above another now
converts too (a space typed before a new line was taken for one beside a space).

```scala
val note = new TextArea(placeholder = "Note")
note.emojiShortcodes @= true
note.emoticons @= true
```

### Italic (`font.italic`)

`font.italic @= true` slants the words of anything with a `font`: a `TextView`, a `RichText` (every run, as the
paragraph's own style; a run marked `italic` is slanted either way), an `InputView` and a `Select`. A `Button` has
`italic` for its words. The measured width is the width as drawn, so what is laid out after the words follows them.

```scala
val empty = TextView("-- No Results --", 14.0)
empty.font.italic @= true
new Button("Retry").italic @= true
```

Each platform draws the family's own italic where there is one: a face registered with `italic = true`
(`Faces.register(new Face(..., italic = true))`, its file named in `everyuiAppFonts`), or the system's italic for the
system family. Where the family has none (Open Sans, as EveryUI bundles it) the upright letters are slanted: by the
browser (CSS `font-style`), by Android (`Typeface.ITALIC`, which a TextView fakes by skewing), by UIKit (the italic
trait, else a sheared face), and on the desktop by a shear about the baseline, as JavaFX has no slant of its own; a
desktop field in such a family stays upright. A Roku cannot slant a font, so it draws the registered italic face where
there is one and the upright letters where not.

### Words cut short to fit (`maxWidth`, `maxLines`)

`maxWidth @= 104.0` draws a line no wider than that, cut short with an ellipsis where the words run past it, and
`maxLines @= 2` cuts wrapped words (`WhiteSpace.Normal` and a width) to that many lines at a word. The cut is made by
measuring the words, so it is the one they really take in their face and size, and `size.width` is the cut width:
whatever sits after them lays out against what is drawn. A text view made before it is on the screen, as a row's are,
is cut once it joins it, and again when its face or size changes after its words were set.

```scala
val name = new TextView {
  content := s"${person.name} · ${person.episodes} eps"
  font.size @= 11.0
  maxWidth @= 104.0
}
```

On the web the words are measured once they are on the page and drawn in their own face: one still loading is waited
for, and until then the page holds them to their room itself (CSS `max-width` with `text-overflow: ellipsis`, and a
`max-height` of their lines). `demo=textcut` shows rows of them made off the screen. Words not cut are measured again
once a face they are drawn in has loaded, a `TextView`'s and a `RichText`'s runs' alike (code in a line is in a face
the page loads only once it is drawn), so a paragraph, a `MarkdownView` and a chat's bubble take the lines their words
take in their own faces; `demo=bubbles` shows messages wrapping with code, bold, italic and links, and one streamed.

`elide` says where a line too wide for `maxWidth` is cut: `Elide.End` (the default, "AppConnect…"), `Elide.Start`
for a path or anything whose end says the most ("…/backend/app +39 −7"), or `Elide.Middle` ("backend/sr…/app"). The
cut is measured the same way on every backend, halving the letters kept until they fit; wrapped words cut to
`maxLines` are cut at the end. `elided` says whether the words are drawn cut short. On the web, until the words can
be measured, the page holds them to their room with an ellipsis at the end whatever `elide` says.

### Words kept to their box (`textOverflow`)

A `TextView`'s words never run past their box by default: the room what they are in gives them. That is the width of
the nearest container with a width of its own, from where the words start (their left, or their right in a
right-to-left language) to its far edge, less its padding where it lays its children out, and, in a row, less what
comes after them; a row or a column given no width, and a container whose width is bound to what it holds (a
`Button`, a `Chip`, `size.width := label.size.width() + 20.0`), is sized to the words and leaves it to the one it is
in, up to the screen. Words wider than that room are cut short with an ellipsis where they are one line (the cut
`maxWidth` makes, where `elide` says), and wrapped within it where they wrap (`WhiteSpace.Normal`, `PreWrap`,
`PreLine`; the web, the desktop, Android, an Apple TV, an iPhone and an iPad wrap them there, and the Roku, whose
labels wrap only at a width of their own, cuts them on one line).
`maxLines` and `maxWidth` still hold within the box. Words that fit are drawn exactly as before, and nothing is
measured again for them: the box is looked at once a turn is over, after what they are in has followed them.

```scala
// a panel's rows: no rowWidth to thread through, the names cut and the descriptions wrapped at the panel's edge
val panel = new Container { size.width := sidebar.size.width() }
panel.children += Column(4.0, padding = 16.0)(
  TextView("A rather long tool name that will not fit on a phone", 14.0),
  new TextView { whiteSpace @= WhiteSpace.Normal; maxLines @= 3; content @= tool.description })
```

Words cut short are read whole: a text view with no `semantics` of its own is named by its words
(`Semantics(label = content())`) while they are cut, and plain again once they fit. Words given a width of their own
(`size.width`, a grid's cell) are kept to that width rather than to their box: one line wider than it wraps within it,
or is cut short to it where the app asked for `Ellipsis` (a heading in a card that has narrowed to its smallest). Some
words are left whole: a glyph (`MaterialIconView`); words in something hidden; words placed outside the box
altogether, past its edge or before its start (made out of sight to be measured, a page waiting to slide in); words
along a horizontal `ScrollContainer`, or in a `ZoomCanvas`'s world, which run on past the viewport on purpose; and
words in a box that turns out to shrink with them (bound to their width through a value of its own, which the box
cannot see), until their words change. In a row too wide for its box, the words that come first take the cut,
measured against what follows them at its own whole width, so a title gives way to the badge after it. A word too
long for its line is broken only where the room holds a few letters (`TextView.breakingRoom`, four of the words' size:
a URL in a narrow column); in less, as the first links in a row too wide for its box are left a pixel by what follows
them, the words wrap between words alone, each word whole on its line and running past the room, never one letter to a
line. A `RichText` paragraph wraps to the width it is given, as before.
A run's picture (`TextRun.image`) whose address has a scheme (`https:`, `file:`, `data:`) is read as it is; a relative
path is one of the app's own assets on the desktop, Qt and Android, as an `ImageView`'s source is (`Platform.resolvePath`;
a site-absolute one its asset where it has the file, else its server's), and the web's `<img>` finds it against the
page. One that cannot be had leaves its square empty, a picture that failed (the desktop threw as the runs were set, for
any address without a scheme, until 2026-12-01).

A picture's source (`everyui.image.Image(source)`, `ImageView(source, height)`, a `CustomEmoji`'s `url`, a map's
tiles, a vector icon's file) is read the same way, by `Image.address`: one that begins with any URI scheme
(`Image.scheme`: `https:`, `file:`, `data:`, `blob:`, `content:`, a Roku's `pkg:` and `tmp:`) as it is, anything else
as a path (`Platform.resolvePath`). Until 0.1.80 only an address with `://` (or `data:` in `Image`) was taken as it is,
so a `file:` URI as Java writes one (`new File(p).toURI.toString`, `file:/home/...`, one slash) was found as a path
under the assets and loaded at 0 by 0, as was a custom emoji's `data:` address. Qt also reads every form of a `file:`
URI as the file it names (`file:/x`, `file:///x`, `file://localhost/x`, `%20` and other escapes undone), where it read
only `file://`, escapes and all.

A `Button`'s words are one line by default, cut short at its room. `labelLines` lets them wrap within it, the button
growing as tall as they are and its pill becoming a box with rounded corners, its lines starting where a paragraph's
do (`labelAlign`, `Start` by default, by the reading direction): a choice someone must read whole before picking
it (a chat's choices, a form's, a dialog's). 0 is as many lines as the words need, more than 1 at most that many with
the last cut short; words that fit on one line are drawn on one. Where the platform cuts wrapped words on one line
(the Roku, the Apple TV), so does the button. `demo=widgets` ends with a card of such choices, 360 wide.

```scala
val choice = new Button("Proceed with the cleanup (the Firebase key is already moved to `.env.firebase`)", () => pick(1))
choice.labelLines @= 0
```

`textOverflow @= TextOverflow.Visible` draws a text view's words whole past their box, as before; `Fit` (the default)
keeps them in it. For an app laid out on words running past their box, `TextOverflow.default @= TextOverflow.Visible`
before the UI is built does the same for every text view made after it.

```scala
import everyui.component.types.TextOverflow

TextOverflow.default @= TextOverflow.Visible   // at start: the old behaviour, everywhere
title.textOverflow @= TextOverflow.Visible     // or for one text view
```

### What spills out of a box (`clipsToBox`)

A `Container` that draws a box (a background colour, a gradient, or an edge) cuts what it holds to that box by
default, so words or a picture too big for a card stay inside it; once it has drawn one it goes on cutting, as a hover
highlight comes and goes. A container that draws nothing leaves what it holds alone. `clipsToBox @= Some(false)` lets
what it holds hang out of it on purpose (a badge on a corner, a value tip over a slider's thumb, a ring around an
avatar: EveryUI's own do this), and `Some(true)` cuts one that draws no box. A clip a component makes of its own (a
scroll's, a list's) is never undone by it.

The web cuts with `overflow: clip`, which makes no scroll box (nothing in the card is scrolled into sight within it as
it takes the focus) and leaves the box's own shadow whole, its rounded corners included. A browser without `clip`
(before Chromium 90: webOS 3 to 5, Tizen before 6) cuts with `overflow: hidden`, pinned: that makes a scroll box the
browser may shift on its own (a focus put in it), so a passive listener on that box alone puts it back unscrolled as it
does (none where `clip` is had), and makes it a stacking context of its own (`z-index: 0`, no layer), without which
Chromium 53 cut nothing positioned in it to its rounded corners; a poster's corners are cut to its rounded card there
too, as they are in a box cut by a component of its own (a `Backdrop`). The desktop, the Roku and the Apple TV cut to
the box's rectangle, its corners square; on the desktop a box that casts a shadow is not cut, as JavaFX would cut the
shadow with it. Android cuts to its outline. Each cuts at the box's own edge, never at the edges of what is inside it:
a badge hanging out of a button in a plain column, inside a rail that draws a box, shows as far as the rail's edge.

```scala
val card = new Container { backgroundColor @= Theme.raised(); radius @= 12.0 }   // cuts what spills out of it
val avatar = new Container { backgroundColor @= colour; clipsToBox @= Some(false) } // its badge hangs off the corner
```

### Text direction and long words (`TextView`, `RichText`)

Words the app did not write (a message, a name, a title, code) should run the way their own letters do, not the
app's: an English message in an Arabic app keeps its question mark at the end, and an Arabic one in an English app
reads right to left. `direction @= TextDirection.Auto` does that: the first letter with a direction decides, as a web
page's `dir="auto"` does. `Inherit` (the default) is the app's direction (`Direction`), and `LeftToRight` and
`RightToLeft` fix it. It turns the words and the side `align`'s start is on, never where the box sits: layouts still
mirror with the app. `wrapAnywhere @= true` breaks a word too long for its line (a URL, a path, a hash) where it must,
rather than letting it run past the box.

```scala
import everyui.component.types.TextDirection

val words = new TextView {
  whiteSpace @= WhiteSpace.PreWrap
  direction @= TextDirection.Auto
  wrapAnywhere @= true
  content := message().text
}
everyui.text.Bidi.firstStrong("صباح الخير")   // Some(true): right to left
```

The web sets `dir="auto"` and `overflow-wrap: anywhere`; Android the TextView's first-strong text direction (it breaks
long words already). JavaFX has no automatic direction, so the desktop finds the first letter itself; it also draws
words with right-to-left letters in a face that has them (Segoe UI, DejaVu Sans or Arial, the first installed), since
JavaFX puts a line in the wrong order when a fallback face draws part of it, and wraps them itself, since JavaFX 22 and
later throw when a wrap falls inside right-to-left words. An Apple TV, an iPhone and an iPad find the first letter as
`Bidi` does and set the paragraph's direction and its side by it, and by the app's (`Direction.set`) otherwise. The Roku
keeps the app's direction.

A chat transcript (`everyui.chat`) shows every message's words, names, times, tool calls and notes this way. When
earlier history arrives above an entry that led its group, that entry keeps its avatar and name, though an older
message by the same author now sits straight above it, so nothing on the screen changes or moves.

A transcript shows each message as Markdown by default (`MessageMarkdown`): as wide as its widest line up to the widest
a bubble's words may be, so a short reply makes a narrow bubble, with code, a table, a rule or a picture taking all of
that; the line breaks it was typed with kept; and a streaming message parsed again from its last block alone, a paragraph
from its last line. While a message streams, its words are drawn at most once a frame however many tokens come in
it, not at all while it is out of sight (a tab behind another, the window away: `isActive`), all of them at once as it
shows again, and its row's name to a screen reader takes them up at most every `Transcript.nameEvery` seconds (1),
all of them once it is done. `MarkdownView.measuredTo` bounds how wide a line is measured (a bubble's widest, in a
`MessageMarkdown`): a line read at least that wide that only grows is not measured again. A paragraph coming into a
streaming answer measures its lines in the probes one before it let go, where they are: they stay in that paragraph's
children, hidden and taking no room, until the answer has rested a second. Entries added at the end of
`entries` (a reply, a message sent) are taken onto what the transcript shows in place, the rows before them, their
heights and their places kept, so adding one to a transcript of 300 costs what adding it to one of 10 does; entries
replaced, removed or put in before others show it all again, as before.
`render = MessageText.plain` shows plain text instead. A screen reader hears a message as it reads, not its Markdown
(`Transcript.said`, its row's name and what is announced as a message arrives; `MarkdownPlain.spoken`): no fences, no
`**` or backticks, a link's words without where it goes, a terminal's block (```` ```ansi ````) its words without the
escapes, which are taken out of the prose too, and a tool call's body the same; words with no Markdown in them are
heard as they are, and a long message whole. A transcript of `MessageText.plain` sets `plainText @= true`, and its
messages are heard as they are written, less a terminal's escapes.

A transcript narrower than a phone's (`Transcript.narrow`, 600 px) draws as a phone's, by itself as the width crosses
it: everybody else's avatar goes small (`smallAvatar`, 20 px) at the start of the line with their name, and every bubble,
tool call, reasoning and the app's component starts just inside the 12-pixel side margin (`Transcript.indent`), as wide as
all the width less the margins (`widest`: 366 at 390). An app's card sized by `transcript.widest()` follows. Wider, it
is as it always was. "Jump to latest" is a small round button with a down arrow in the bottom end corner (`JumpButton`;
the bottom left right to left), with how many have arrived on a badge on its corner and in its name ("Jump to latest,
3 new"); it goes once the transcript is at the bottom, so it never covers the newest entry's own buttons there.

A message's words (its Markdown's code blocks and tables too) can be selected and copied where the platform selects text
(the web): a drag selects them, across lines and on across messages, Ctrl or Cmd+C copies them, and a plain click still
puts the transcript's cursor on the message it lands on, without scrolling. With nothing selected, Ctrl or Cmd+C copies
the message under the cursor, as it was written, and Ctrl or Cmd+A selects every message's words. The context menu over
a message (the secondary button, the menu key, a long press, OK held) is the transcript's own: Copy (the selection,
while there is one), Copy message and Select all (the words of the entries drawn: those in view and a few either side),
or Copy message alone where nothing is selected with a pointer (Android, a television). It is the app's rather than the
browser's so that every platform can copy a message whole, Android included, which selects no text; the browser's
own still shows over a link, over an entry the menu offers nothing for (a day's separator, a tool call, the app's
component), and with Shift held. `menu` changes what it offers:

```scala
transcript.menu @= (e => transcript.menuFor(e) ++ (e match {
  case m: ChatEntry.Message => List(MenuItem.separator, MenuItem("Reply", () => replyTo(m)))
  case _ => Nil
}))
```

Every message also has a small row of buttons beside its bubble (`MessageActions`), by default Copy message (its text as
it was written, the same as the menu's) wherever there is a clipboard (`actionsFor`). They show beside the message the
pointer rests on, and go a moment after it leaves both the message and them; with the focus on the transcript, beside
the message under its cursor, which a tap puts there on a touch screen, so a phone shows them on the message tapped
until the focus goes elsewhere. They sit after everybody else's bubbles and before one's own (mirrored right to left),
level with the bubble's top, or on its top corner, over its padding, where there is no room beside it (a phone's long
messages); they stay in view while any of the bubble does. There is one row for the whole transcript, drawn over the
rows and moved to the message, so nothing moves, no row changes height, and a history of thousands costs nothing more
per row. The forward arrow (Right, Left right to left) on a message goes onto them (Tab reaches them too, in the
page's order, after any controls the rows drawn hold); an arrow out of either end, up or down, Escape or Back, back to
the message. Each is a button to a screen reader, named by its `label`, which is its tooltip as well. An action with
`done` says it once run: Copy message turns to a tick for 1.5 s, its tooltip "Copied", and a screen reader reads
"Copied" out. A Roku and an Apple TV have no clipboard, so nothing shows there and nothing is made unless the app adds
an action of its own. `messageActions` changes what they offer, per message (Nil, none):

```scala
transcript.messageActions @= {
  case m: ChatEntry.Message if !m.self => transcript.actionsFor(m) :+
    MessageAction(MaterialIcon.FormatQuote, "Quote", () => quote(m))
  case m: ChatEntry.Message => transcript.actionsFor(m) :+
    MessageAction(MaterialIcon.Refresh, "Retry", () => resend(m), done = "Sent again")
  case _ => Nil
}
```

What a message is copied as whole is `copyText`'s (a `Var[ChatEntry.Message => String]`, its text as it was written by
default), asked as each copy is made, so a streaming message copies as far as it has come: Copy message beside it and in
its menu read it as Markdown (clean HTML and prose), Ctrl or Cmd+C with nothing selected the same, and Copy as Markdown
(`MessageAction.copyMarkdownSource`, not offered by default) puts it on the clipboard as it is when given
`transcript.copiedText`. One set of words serves both, so a copy as prose and a copy as Markdown never disagree. An app
that draws marks of its own into the words (a link to a file, say) gives the words it wants copied in their place,
rather than replacing the actions; words selected are copied as they are drawn, not through it:

```scala
transcript.copyText @= (m => m.text().replaceAll("""\[([^\]]+)\]\(file:[^)]+\)""", "$1"))
transcript.messageActions @= {
  case m: ChatEntry.Message => transcript.actionsFor(m) :+ MessageAction.copyMarkdownSource(m, transcript.copiedText)
  case _ => Nil
}
```

A click on a message's avatar or its author's name, and on a worker's avatar in the status bar, is an `AuthorPressed`
(the participant, and the message's id where it was a message). `onAuthor` (on the `ChatView` or its `Transcript`) is
the app's: None by default, which shows the author's picture whole over the screen (`AuthorPressed.showPicture`: the
`ImageViewer` at the avatar's own address, closed by Escape, Back or a click outside the picture) where they have one,
and does nothing where they are only a letter. Where a press does something the avatar and the name show the hand; the
click is theirs alone, so it neither moves the transcript's cursor nor starts a selection. The avatar is not a stop for
the focus of its own (the transcript is one, its cursor on the entries); the keyboard and a remote reach the author
through the message's menu, whose About entry does the same.

Everybody else's bubble is the theme's control colour, drawn whole; `MessageView.othersOpacity` (1 by default) draws
less of it, for an app that shows a picture behind its conversations and wants it through those bubbles as through
one's own (a wash of the accent): about 0.8 keeps the words easy to read. It is the app's, every conversation following
it, the bubbles shown too. It is the theme's `Theme.surfaceOpacity`, the same `Var`, so the code blocks in a message
let the picture through too, a little less than the bubble (above, under `MarkdownView`); the words and the tables in
a message are drawn as they are. A tool call's card follows it too (Tool calls, below).

```scala
chat.onAuthor @= Some(p => showProfile(p.participant.id))
```

### Letter spacing (`font.letterSpacing`)

`font.letterSpacing` is the space added after each letter, in pixels (negative draws them closer; 0, the default, is
the face's own), on anything with a `font`: a `TextView`, a `RichText`, an `InputView` and a `Select`. A `Button` has
`letterSpacing` for its words, and a `TextRun` its own `letterSpacing`, where the paragraph's would be. The spaced width
is the measured one, so a label and whatever is laid out after it move over by the spacing times its letters: 13
letters at 0.5 are 6.5 wider.

EveryUI has no type scale of its own, so an app porting a Material design sets Material's spacing where it uses each
style: displayLarge -0.25, displayMedium/Small and the headlines and titleLarge 0, titleMedium 0.15, titleSmall 0.1,
bodyLarge 0.5, bodyMedium 0.25, bodySmall 0.4, labelLarge 0.1, labelMedium and labelSmall 0.5.

```scala
val title = TextView("Settings", 16.0)
title.font.weight @= FontWeight.Medium
title.font.letterSpacing @= 0.15                    // titleMedium
new Button("Continue").letterSpacing @= 0.1           // labelLarge
TextRun("NEW", letterSpacing = Some(1.5))             // one run spaced apart from its paragraph
```

The web sets CSS `letter-spacing`; Android `TextView.setLetterSpacing`, in ems, so the pixels over the size (kept as the
size changes; a run with its own size and no spacing of its own is spaced in proportion to it there); the Apple TV
UIKit's kern. JavaFX has no letter spacing at all, so the desktop draws the letters as the face sets them and takes the
spaced width for their box: everything around them sits as it does elsewhere, the letters themselves a little closer
together. A field on the desktop is not spaced. A Roku's Label spaces none, and measures unspaced.

### Words scrambled in (`everyui.motion.Reveal`, `scrambleIn`, `RevealCue`, 0.1.91)

Words can arrive scrambled: each letter first a random one of its own script, settling into the real words one letter
at a time from the first to the last, over half a second by default. `Reveal.scramble(component, duration)` does it to
every `TextView` and `RichText` shown in a component, in reading order; `TextView.scrambleIn(duration)` and
`MarkdownView.scrambleIn(duration)` are the same for one view. It is the app's to say when, once: nothing plays it
again as the words are drawn again or scrolled back to. Where it is once for the data, the data holds whether it has
played: a `RevealCue` kept with it, played as the data arrives (`cue.play()`) and taken by what draws it
(`Reveal.scrambleOnce(view, cue)`), spent once taken, so a row a lazy list made again shows the words as they are. A
cue not taken within `RevealCue.patience` (2 s) lapses. A transcript's message has one, `ChatEntry.Message.reveal`,
which its bubble takes.

```scala
reply.reveal.play()                        // a message as it arrives: its bubble scrambles its words in, once
title.scrambleIn()                         // a TextView, now, over 0.5 s
Reveal.scrambleOnce(row.words, item.cue)   // an app's own row, once for its item
```

The words are laid out as they are from the start: what is drawn scrambled is measured as the real words (the real
words are put back for each read of their size), so nothing moves as it plays. A letter goes to one of its own case and
about its width (Latin), digits to digits, Greek, Cyrillic, Hebrew, Arabic, kana, Hangul and Han to letters of their
own block; spaces, line breaks, punctuation and emoji stay, so lines wrap where they will. In Markdown only the words
scramble: links, headings, lists and tables keep their look; code blocks, code spans and a list's marks stay as they
are. Screen readers have the real words throughout (`Access` names words by their content, and the node is named with
them while it is scrambled), and a selection made into words still scrambling settles them at once. With less motion
asked for (`ReduceMotion`) the words show at once. It runs on the platform's frames only while it plays, and words
taken apart as it plays are let go. The web, Android and the desktop (Qt and JavaFX) play it; a Roku and an Apple
device show the words at once.

### Busy ring (`Avatar.busy`, `everyui.kit.BusyRing`)

Somebody at work (an agent running a tool, thinking) has a ring around their avatar in the accent: `avatar.busy @= true`,
and `avatar.busyDetail @= "Running bash"` for what a pointer resting on it says and a screen reader hears ("Ada, busy,
Running bash"). Half the ring is lit and turns once a second over the rest, faint; the platform runs the turn (the
browser's `animate`, a JavaFX timeline, an Android animator), so it asks the app for no frames and a screen of rings
stays idle, and it stops the moment `busy` is false or the ring is out of sight (a list's row put away). Where people
ask for less motion (`everyui.motion.ReduceMotion`: the web's `prefers-reduced-motion`, Android's animations removed,
an Apple TV's Reduce Motion; never on the desktop or a Roku, unless the app sets `ReduceMotion.on`), and on a Roku or
an Apple TV, the whole ring is lit and stands still. The ring is made the first time an avatar is busy, and sits
outside its box by `BusyRing.outset(diameter)`, so leave that room around it. `RichLook.busy` and `TabItem.busy` draw
it on a list's rows and a tab's lead; `demo=tabs` shows both kinds of lead and the ring turning and stopped.

### Status on an avatar (`Avatar.statuses`, `AvatarStatus`)

What somebody is up to (in a meeting from their calendar, out of office, online, away, not to be disturbed) is a dot
on their avatar's bottom corner, as a chat app shows a calendar's status. Set it once per person, by `Participant.id`,
and every avatar of theirs shows it, those EveryUI draws (a message's, a list's row, a tab's lead, a tool call's, the
working line and status bar, a call's tile) and the app's own, already drawn or drawn after; take it from the map and
it goes from every one:

```scala
import everyui.chat.{Avatar, AvatarStatus}
import everyui.font.MaterialIcon
Avatar.statuses @= Map(
  "u-17" -> AvatarStatus(Color.fromHex("#e53935"), "In a meeting · until 3:00 PM", Some(MaterialIcon.Event)),
  "u-23" -> AvatarStatus(Color.fromHex("#7e57c2"), "Out of office · back Monday", Some(MaterialIcon.Flight)),
  "u-42" -> AvatarStatus(Color.fromHex("#43a047"), "Online"))
Avatar.statuses @= Avatar.statuses() - "u-17"
```

`AvatarStatus(colour, words)`: the dot is `colour`, and `words` are what a pointer resting on the face shows (under
the busy detail, where it is busy too) and what a screen reader hears after the name and anything busy says ("Ada,
busy, Running bash, In a meeting · until 3:00 PM"). The dot is about 30% of the face, 8 px at the least (an 18 px
face's is 8), ringed in `avatar.statusGround` (the theme's background by default; a list's row rings it in the row's
ground, lit or not) so it reads over a picture or their colour, its middle on the face's edge at the bottom-right
(bottom-left right to left), past the face's box and over the busy ring. `avatar.status` is one face's own: it follows
the map by default, `@= Some(…)` puts that face's own over it, `@= None` shows none there whatever the map holds, and
`status := Avatar.statusOf(id)` follows the map again; a face with no id (a `Participant("", "")`) has only its own.
`avatar.statusDot @= false` keeps the words and draws no dot, for a view that marks that corner itself (a tool call's
line does while its own mark shows there). A `RichList` row whose `who` has a status shows it on its avatar and says
it with the row. A face takes its watch on the map apart when it is disposed of. `demo=avatars` shows them at 18 to
96 px, by initial and picture, busy, a face's own, and on a list's rows (`theme=light`, `rtl=1`, `cycle=<seconds>`).

`AvatarStatus(colour, words, icon)` with an `icon` (a `MaterialIcon`: `Event` for a meeting, `Flight` or
`BeachAccess` for out of office, `EventBusy` for busy all day) draws a badge in place of the dot: a disc of `colour`
with the glyph in its middle, white wherever white stands out from the colour by 3 to 1 (WCAG's for a graphic), and
black on a light one (amber, yellow, a light grey: `Avatar.glyphOn`), ringed and placed as the dot is (its middle on
the bottom corner's edge, mirrored right to left). The badge is the dot's width where the face is wide (30%), and 14 px
inside its ring at the least, so the glyph (three quarters of that: 10.5 px up to a 46 px face, 21.6 px on a 96 px
one) reads on a small face. Below `Avatar.badgeFrom` (24 px) the face shows the plain dot: a Material glyph much under
10 px is a blot, and a badge holding one would cover most of an 18 px face. The icon is only drawn: what the face
says and what a screen reader hears are the words, as without one. A status without an icon is drawn exactly as
before and makes nothing more; the glyph is made the first time one shows, and a face going from one to none goes
back to the dot.

### Tool calls (`ChatEntry.Activity`: `lead`, `body`, `aside`)

A tool call is one line in the transcript: its `summary` after a status mark (a spinner, a tick, a cross). It can say
what it is rather than show its raw input: `lead` (an `ActivityLead`) puts somebody's avatar first, in place of the
mark (a message sent to them: a ring turns around the face while the call runs, and a tick or a cross sits on the
face's corner once it has), or an icon (a search, a command: a small spinner on its corner while it runs, then the
tick or the cross). The corner is read as the status, and the line as its summary, body and status ("Message to The
Oracle: Hello…, done"). `body` is a short text under the summary, shown without opening the line (the message sent, the
command run): Markdown drawn as the transcript draws a message's words (its `render`), selectable, and cut to
`transcript.bodyLines` lines (3); one cut short opens (a click, Enter) to be read whole, details or not. Both are
reactive, like `summary` and `status`, so a body can arrive as the call settles; with neither, the line is as it was.
Where the platform selects text (the web and the desktop), what an opened call shows is selectable too, whoever made it
(`ChatEntry.textDetails` or the app's own): a drag across its words selects them, on into the messages around it, and
a copy keeps their structure (`textDetails` copies its headings as paragraphs and its text as code; a Markdown view's
blocks as they are tagged). A drag that selects some, or a click among them, opens or closes nothing; a click on the
summary still does.

```scala
val call = ChatEntry.activity("c-9", "Message to The Oracle", lead = ActivityLead.Person(oracle),
  body = "Hello Oracle. Luma here. Can you help me create a new Persona?")
ChatEntry.activity("c-10", "Ran a command", ActivityStatus.Succeeded, lead = ActivityLead.Icon(MaterialIcon.Terminal),
  body = "`ls -la backend/src`")
call.status @= ActivityStatus.Failed       // the ring stops, a cross on the face's corner
```

The summary is inline Markdown, as an agent writes it ("Read `src/A.scala`", "Ran `sed -i …` and 2 more"): code spans in
the code face on the theme's code wash, bold and slanted words as a message draws them; a link is drawn as its words (the
line is pressed as a whole), and what would start a block (`#`, `-`, a fence) is the words it is. Too long for its line,
it wraps within the card, the card as wide as the transcript lets it be, as words wrap by default. An app that wants one
line sets `transcript.oneLineSummaries @= true`: a summary too long is then cut with an ellipsis, inside a code span's
wash where the cut falls in one, and its words are shown whole in a tip as the pointer rests on it or as the keys bring
the cursor to the call (where the aside has no hint to show). A screen reader hears the words without the marks. The
aside is inline Markdown too. `everyui.markdown.MarkdownLine` does the same for an app's own line of words: `runs`,
`cut` and `fit`.

`aside` is a quiet note after the summary, on its line: when the call ran, how long it took, what it cost ("9:42:13 AM ·
1.2 s"). It is drawn in `Theme.muted()`, a little smaller than the summary (11.5 to its 13), its feet level with the
summary's, and follows it in reading order (to its left, right to left). Where the line has no room for both (a phone,
a long summary) it goes on a line of its own under the summary, at its start edge, and where even it alone is too long
it wraps at its words within the line's room; it is never cut. `asideHint` is the aside said in words ("Started at
9:42:13 AM, took 1.2 seconds"): a tip as the pointer rests on the aside, or as the keys bring the transcript's cursor to
the call (not a click's, as the pointer-focus ruling has it), and read out after the summary and the aside ("Ran the
tests, 9:42:13 AM · 1.2 s, Started at 9:42:13 AM, took 1.2 seconds, done"). Both are empty by default, and an empty
aside takes no room: the line is as it was. Both are reactive and change the line in place, so nothing else in the
transcript is made again; EveryUI ticks nothing for them, and an app showing a running call's time binds the aside to
`Clock.now` itself (moved on each second by `ScreenManager`'s frame loop; an app without one uses a `Ticker`'s
`now`), and sets what it took once the call settles.

```scala
val began = Clock.real()
val run = ChatEntry.activity("c-11", "Ran the test suite")
run.aside := clock(began) + " · " + ChatTime.span(Clock.now() - began)   // ticks each second while it runs
run.status.attach { s =>
  if (s != ActivityStatus.Running) run.aside @= clock(began) + " · " + seconds(Clock.real() - began)
}
ChatEntry.activity("c-12", "Read 3 files", ActivityStatus.Succeeded, aside = "9:42:13 AM · 0.4 s",
  asideHint = "Started at 9:42:13 AM, took 0.4 seconds")
```

A tool call's card, open or closed, is the theme's surface drawn as see-through as the theme's surfaces are
(`ActivityView.fill()`: `Theme.surfaceOpacity`, the `Var` everybody else's bubble follows as
`MessageView.othersOpacity`), so a picture behind the conversation shows through a tool call as through a message,
and the badge on a lead's corner with it; while the surfaces are whole (1, the default) it is the surface exactly, as
it always was. The code blocks and the terminal's output in its body find the card as the ground they are on, as a
message's find their bubble, and let a little less of the picture through (`MarkdownView.codeOver`), or as much as the
app says (`MarkdownView.codeOpacity`). The summary and the body are drawn in the text colour, which reads on the card
at 0.8 over a white picture and a black one (6.6 to 1 and more). The aside and the headings of `textDetails`, muted on
a whole card, are drawn on a see-through one in `ActivityView.quiet()`: the muted colour taken towards the text colour
until it reads at 4.5 to 1 there too (at 0.8, #bbbbbb in the dark palette and #545455 in the light, where muted would
read at 3.5 and 4.0). The status marks, the spinner and the chevron are glyphs and keep 3 to 1 or more. The rail is
the app's colour, outside the card, and is not a surface.

```scala
Theme.surfaceOpacity @= 0.8                 // bubbles and tool calls let the picture behind through
MarkdownView.codeOpacity @= Some(0.7)       // and the code in either, 0.7 whole
```

### A message that asks, and its own actions (`ChatEntry.Message.attention`, `actions`)

A message can ask something of the person using the app: an open question to them, from an agent or another person.
`attention` (a `Var[Option[Attention]]`, None by default) says so, and is set, changed and cleared at any time:

- `Attention.Asking(label)`: the bubble gets an edge in the theme's warning tone and a light wash of it, and `label`,
  where it has one, goes under the bubble in small words of that tone with a question mark before them.
  `Attention.asking` is the usual one, labelled "Question for you" in the language in use (`chat.questionForYou`);
  `Asking(Some("Waiting on you"))` gives the app's words, `Asking(None)` the edge and wash alone.
- `Attention.SetAside`: a question the person has put off, the edge alone, dimmed, with no wash and no words.

The edge is drawn inside the bubble, so the bubble neither moves nor changes size as it comes and goes; only the words
under it, where there are any, make the row taller. A screen reader hears it after the message's words ("Helper:
Shall I cut the release now?, Question for you", or ", Set aside"), and hears "Helper, Question for you" said as a
message on the screen comes to ask. It is drawn the same on every platform.

`actions` (a `Var[List[MessageAction]]`, none by default) are the app's own actions on one message, shown under it
always as small buttons with their icon and their words, rather than beside one message at a time as `messageActions`
are: an "Ignore" on a question, say. A press runs the action, and an action with `done` has its words said. The
forward arrow on the message goes onto them first, the arrows along them, and on past the last onto the buttons
beside the message; back from the first, Up, Down, Escape or Back go back to the message. One that takes itself away
(Ignore, which sets the question aside) leaves the focus on the message.

```scala
reply.attention @= Some(Attention.asking)
reply.actions @= List(MessageAction(MaterialIcon.VisibilityOff, "Ignore", () => {
  reply.attention @= Some(Attention.SetAside)
  reply.actions @= Nil
}))
```

Neither costs a message anything until the app asks for it: both are made the first time they are read or set, and
until then nothing drawing the message listens for them, binds an edge or makes a component. `demo=chat` shows a
question with Ignore under it and one set aside.

### Where a message goes or came from (`ChatEntry.Message.direction`)

In an agent's conversation, not every message is between the agent and the reader: the agent may reply to another
session or conversation, or a message may arrive from one. `direction` (a `Var[Option[MessageDirection]]`, None by
default) says so, and is set, changed and cleared at any time:

- `MessageDirection.To(label, face)`: sent elsewhere. A small line at the top of the bubble says "↪ To everyui"
  (`chat.to`), with `face` (a `Participant`, the other party) small between the arrow and the words; the bubble is edged
  in the theme's accent, muted, with a little of it in its wash.
- `MessageDirection.From(label, face)`: come from elsewhere: "↩ From NaboTV" (`chat.from`), edged in the theme's info
  tone.

Both tones are the theme's, so they read in a light theme and a dark one. A message that also asks
(`Attention.Asking`) is edged and washed as it asks, its line still over its words. A directed message is never
grouped with its author's other messages: it leads a group of its own, with the avatar and the name, and the author's
next message leads again; set or cleared later, the transcript groups the rows again. A screen reader hears it after
the author and before the words: "Helper, Reply to everyui: …" (`chat.replyTo`) or "Helper, From NaboTV: …".

```scala
reply.direction @= Some(MessageDirection.To("everyui", Participant("s-everyui", "everyui")))
val came = ChatEntry.message("m-9", helper, self = false, text, direction = Some(MessageDirection.From("NaboTV", nabo)))
reply.direction @= None                     // cleared: the line goes, the bubble as it was
```

It is made the first time it is read or set, so a message never given one costs nothing more, and setting, changing
or clearing it draws that bubble again in place (only a row whose grouping changes is made again). `demo=chat` ends
with a reply to another session, a message from one, and one of Helper's own after them.

### Answers in one press (`ChatEntry.Message.replies`, `QuickReply`)

A message that asks a closed question can carry its answers as chips under the bubble, easy to hit with a thumb:
`replies` (a `Var[List[QuickReply]]`, none by default) is set, changed and cleared at any time. A `QuickReply` is
its `label`, the `action` a press runs, and an optional `group`: a message asking several questions gives each its
group, and each group shows under a small caption of its words (cut short to one line), in the order the groups first
appear.

The chips go under the bubble and under the words saying it asks ("Question for you"), over the message's `actions`.
They are pills in the theme's accent, edged and lightly washed, their words a message's size, at least 40 px tall on a
touch screen or a remote (32 with a mouse), and they wrap onto more lines rather than scroll on a phone. A press runs
the action once (the same chip pressed again at once, a double tap, is the same press), fills that chip with the
accent and dims the rest of its group, which can still be pressed; that shows until the replies change, so the app
clears them (or sets others) once the question is closed. An empty list shows nothing.

The forward arrow on the message comes to them after the words that bring its highlights into view and before its
actions; Left and Right go along them, group after group, Up and Down from group to group and on to the message above
and the actions below, and Escape or Back return to the message. Enter or Space presses one. A screen reader hears
"Reply: Yes", or "Reply to Shall I start with group 1?: Yes" (`chat.quickReply`, `chat.quickReplyTo`), and whether it
is pressed.

```scala
ask.replies @= List(QuickReply("Yes", () => answer("yes")), QuickReply("No", () => answer("no")))
two.replies @= List(
  QuickReply("Yes", () => start(1), Some("Shall I start with group 1?")),
  QuickReply("No", () => wait(1), Some("Shall I start with group 1?")),
  QuickReply("Yes", () => email(), Some("Should I email the team first?")),
  QuickReply("No", () => (), Some("Should I email the team first?")))
ask.replies @= Nil                          // the question closed: the chips go
```

Like `actions`, it is made the first time it is read or set (`ChatEntry.message(..., replies = ...)` sets it only for
a list with some), so a message without answers makes and listens for nothing more; changing them makes that message's
chips again, and nothing else. `demo=chat` ends with a yes-or-no question and one asking two (`answer=1` presses the
first of each group).

### Passages highlighted where they are (`ChatEntry.Message.highlights`)

An agent's long reply may hold several questions for the person, or one that is not at its end. `highlights` (a
`Var[Vector[MessageHighlight]]`, empty by default) marks each where it is: on a soft wash of its tone with a line of
it under, in a paragraph, a heading, a list item, a quote or a table cell, across bold, slanted and linked words and
code spans, and across lines and blocks (a passage running from one list item into the next marks each part). Code
blocks are never marked.

`MessageHighlight(text, tone = Tone.Warning, label = "")` names a passage by its words as they are written in the
message's Markdown, and its first occurrence is marked. It is found whatever the spaces and line breaks between its
words, and with or without the Markdown marks around them (`**`, `*`, `_`, `~~`, `` ` ``, `|`, a link's brackets and
`(address)`, a backslash's escape, a list's, quote's or heading's mark at the start of a line), so
`"**Should the changelog list internal fixes?**"` finds the bold words in a table cell and `"Shall I start with group
1?"` finds them in a paragraph, though a code block before it holds the same words. A passage that is not there is
passed over; one set while the message streams is marked once its words arrive. Set, changed or cleared at any time,
the marks follow in place: nothing is made again, and the bubble keeps its size. `tone` is one of the theme's roles
(`everyui.theme.Tone`: Accent, Info, Success, Warning, Danger), so the wash reads in a light theme and a dark one, and
over bubbles that let a backdrop through.

Where the message also asks (`Attention.Asking`), the words under the bubble count the highlights found ("2 questions
for you", `chat.questionsForYou`, where they are the default's; an app's own words are kept), and are pressed (a click,
Enter, a remote's OK) to bring the next into view, from the first again after the last, each said as it comes. The
forward arrow on the message comes to them before its actions; back, Up, Down, Escape or Back go back to the message.

A screen reader hears each passage found after the message, with its label: "Helper: …, 2 questions for you, Question
for you: Shall I start with group 1?, Question for you: Do you want the old flag kept?", or "Highlighted" where it has
no label (`chat.highlighted`). Its name changes only as the words or the highlights do.

```scala
reply.attention @= Some(Attention.asking)
reply.highlights @= Vector("Shall I start with group 1?", "**Should the changelog list internal fixes?**")
  .map(MessageHighlight(_, label = ChatWords.questionForYou))
reply.highlights @= Vector.empty            // cleared
```

It is made the first time it is read or set, so a message never given any costs nothing more. Only words drawn as
Markdown (`MessageMarkdown`, the default `render`) are marked. The web, the desktop and Android draw the wash and the
line (the wash alone before Android 10); a Roku and an Apple TV, which draw no styled runs, show neither, though the
words under the bubble still count them and bring each into view. A Markdown table turned into a `DataTable` (the
pointer over it) keeps the marks in its rows, not its header. A `MarkdownView` of its own marks passages the same way
(`MarkdownView.passages`, `Passage`). `demo=chat` has a long reply with three questions highlighted, and
`demo=bubbles&highlight=1` two over a backdrop.

### Threads (`ChatEntry.rail`, `Transcript.rails`)

Any entry (a message, a tool call, reasoning, a note, the app's component) can have a rail: a thin line in a colour of
the app's down its start edge (the left, the right right to left), saying which thread or topic it is in. `rail` is a
`Var[Option[Color]]`, None by default, which draws nothing; set at any time, a message's thread known only after it
arrives, and changed or taken away. The line is 3 pixels wide, 4 in from the edge, and as tall as the entry's whole row,
the space above it too, so entries one after another of the same colour draw one unbroken line, and the colour changes
where the thread does (put the app's marker there, in the new thread's colour, to say so). A day's separator between two
entries of one thread carries its line on. `railLabel` (None by default) is what a screen reader says of it, after the
entry ("Ada: Morning!, Release planning"), since a colour alone tells it nothing. Every factory takes `rail`.

`rails` (on the `Transcript`, or the `ChatView`) keeps 6 pixels of room at the start edge for the lines, every row drawn
after it, so the entries with a rail and those without line up. Set it before the conversation shows, for one with
threads; set later, the rows draw a little narrower, and the entry at the top of the view stays where it is. Off, the
default, every row is drawn exactly as it was before rails, and a rail is drawn in the 12-pixel margin the rows keep at
either side anyway, 5 pixels from an avatar. Narrower than a phone's no room is kept either way: the rails draw in that
margin, and the rows keep the width. A row makes its line the first time it shows an entry with a rail, so a
transcript without them makes nothing more, and the rail of an entry never drawn is never made.

```scala
val topicColors = Vector("#e5484d", "#f76b15", "#ffb224", "#99d52a", "#30a46c", "#12a594", "#05a2c2", "#0090ff",
  "#3e63dd", "#8e4ec6", "#d6409f", "#a18072").map(Color.fromHex)
chat.rails @= true
ChatEntry.marker("t-3", "Topic: Release 2.0", rail = Some(topicColors(3 % 12)))
reply.rail @= Some(topicColors(topic.index % 12))     // once its thread is known
reply.railLabel @= Some(topic.name)
```

### Who is working, in the transcript (`ChatView.workingInline`)

By default each `Working` is one line in the status bar over the composer, cut short where what they are doing is
long. `chat.workingInline @= true` shows them in the transcript instead, a row each after the newest entry
(`Transcript.working`, which the `ChatView` fills from its `working`), laid out as everybody else's messages are: their
avatar, a ring turning around it, and their name with how long they have been at it (live, paused while the transcript
is off the screen); under them what they are doing, wrapped in a quiet box and cut to `transcript.workingLines` lines
(3), with Show more to open it whole and Show less to close it again ("chat.showMore", "chat.showLess", in Words'
eleven languages); and after the box, where the work has a `cancel`, the same X as the status bar's, named "Cancel".
On a phone (`Transcript.narrow`) the avatar goes small beside the name and the box starts at the side margin; right to
left it all mirrors. The status bar then says only how the connection stands, and takes no room while connected.

The rows are not entries: they are not in `entries`, never counted as new by "Jump to latest", never read out as they
arrive, offered no menu or message buttons, and their words are not selected or copied with the messages'. A transcript
at the bottom stays there as they come, grow, open and go; one scrolled up stays where it is. The transcript's cursor
reaches them like any row, and a screen reader hears "Helix, busy, consult …". Enter goes in, onto Show more and the X,
an arrow up or down comes back out, and the forward and back arrows open and close the words. A `Working` changed under
the same `id` (what they are doing moved on) updates its row in place. Off, the default, the chat is exactly as it
was. `demo=chat&working=inline` shows it.

```scala
val chat = new ChatView(shown, loadOlder, working, connection, Some(composer))
chat.workingInline @= true
chat.transcript.workingLines @= 4      // optional: more lines before Show more
```

A field in an entry (a sign-in card's, made with `ChatEntry.custom`) stays where it is while it is typed into: entries
that arrive under it leave it in place and are counted by "Jump to latest", and as the view grows shorter (the keyboard
coming up, a rotation, a fold) it is scrolled back into sight with a little room about it. Once the field is left, the
conversation follows its newest again, if it was doing so when typing began. `transcript.typing` says whether it is.
A `ScrollContainer` keeps a field typed into in sight as it grows shorter, the same way, on every platform.

`chat.stripSlot @= Some(bar)` puts a slim strip of the app's just above the composer (and the status bar on it), the
full width: what runs in the background, say, unfolding upward into its list as it grows. The transcript gives up the
room it takes, and it takes none while the slot is empty or what it holds is hidden. It stays on the composer at a
phone's width and with the keyboard up, and the keys and a screen reader reach it after the transcript.

### The turn header (`Transcript.turnHeader`, `TurnHeader`)

A conversation of turns (your message, then everything an agent does about it) can name the turn being read over the
transcript's top edge, as a list names the section it is in. `turnHeader` says which entries start a turn and what the
header shows for each: Some(`TurnHeader`) for a start (your message, say), None for the rest. The header names the turn
the topmost entry in view belongs to, the last start at or above it, while that start is itself scrolled out of sight
above: at the bottom of a long answer it is the newest turn's. It hides while the start shows (even a sliver of it), and
above the first turn. A `TurnHeader` is the turn's words (`text`, a `Val`: give the message's own `text` and an edit
follows), an optional author's name for a room of several people (`author`), an optional file's name drawn after a
paperclip (`attachment`), and `busy`, a `Val[Boolean]` the app turns on while the turn runs and off once it is done,
which draws a small turning glyph at the end (standing still at half strength where less motion is asked for).
`TurnHeader.of(message, named, attachment, busy, plain)` makes one from a message. Its words are Markdown, as a
message's are: shown, in its tip and to a screen reader as they read (`MarkdownPlain.spoken`), unless `plain`.

The header is one line, 30 points tall, 6 in from the top and 12 from each side, over the rows rather than above them:
nothing in the transcript moves as it comes and goes, and the spinner for earlier entries sits under it while it shows.
Its words are muted and cut short with an ellipsis (the file's name takes at most 40% of the width); the pointer resting
on it, or a finger held on it, shows them whole. A click, a tap, or Enter or OK with the focus on it (Tab reaches it
after the rows) takes the transcript to the start (`toTurn`): its top at the top, the cursor on it, the focus moved to
the rows if it was on the header. It glides there over a quarter of a second where the start is within two views,
frames are running (a `ScreenManager` runs them) and neither `ReduceMotion` nor `Quality` says otherwise, and is there
at once otherwise. A screen reader hears a link, "Jump to message: Fix the login bug, notes.txt" ("chat.jumpToMessage",
in Words' eleven languages), with ", running" after it while the turn is busy.

`turnHeader` is asked once of each entry, again where an entry is replaced (another object, or another id: a message
sent as `local-1` and kept by the server as `m-42` is asked again, and the header follows it) or `turnHeader` itself
changes; a day's separator and a row for somebody at work are never asked. Earlier entries paged in above
(`loadOlder`) keep the header on the turn it named, as they keep what shows where it was. `transcript.turn` is the entry
whose turn is named, while the header shows; `transcript.header` is the `TurnHeaderView`. None, the default: no
header, and the transcript is as it was. `demo=turns` shows it (`room=1` names authors, `busy=0` leaves it done).

```scala
val replying: Var[Option[String]] = Var(None)      // the id of the message whose turn is running
chat.transcript.turnHeader @= Some {
  case m: ChatEntry.Message if m.self =>
    Some(TurnHeader.of(m, named = isRoom, attachment = filesOf(m.id).headOption.map(_.name),
      busy = Val(replying().contains(m.id))))
  case _ => None
}
```

### Customising a transcript (`Transcript.parts`, `MessageView.under`, `bubbleTone`, `messageActions`)

What a transcript draws and offers is on its seams (`everyui.seam`, under "Customising components"), each the app's on
the companion for every transcript and a transcript's own following it, so a look, a place under a bubble or an action
of the app's needs no new field on `ChatEntry` and no release. Every one is handed the entry as a `MessageCtx` (`entry`,
`message`, `leads`, `transcript`, `width`, and EveryUI's own `view` of a message), so the app reads its own data from
the entry, or from a map by its id. Changed, the rows shown are drawn again.

- `Transcript.parts` (`TranscriptParts`): `message`, `activity` and `turnHeader`, each a `Part[MessageCtx]`. Decorated,
  EveryUI's view keeps all it does (its buttons beside the bubble, its keys, its answers); replaced, the app's drawing
  is the entry's whole view. A message's part has EveryUI's own decorators `"rail"` (its rail down the row's start
  edge) and `"highlights"` (its passages marked): take one away and a message has none of it, or give one of the same
  id to draw it your way. The turn header's is handed the entry that starts the turn; a drawing of the app's takes the
  header's place over the top edge (`transcript.toTurn(ctx.entry)` is what a press on it does).
- `MessageView.over` and `MessageView.under`, `Stack[MessageCtx]`s (a transcript's own: `over`, `under`): the places in
  the bubble over its words (`"direction"`) and under the bubble (`"attention"`, `"replies"`, `"reactions"`, `"meta"`,
  `"actions"`), in order. A place of the app's (`StackItem`) shows what it gives for the message at the bubble's edge
  (the end edge under one's own), 4 under what is before it, and the forward arrow on the message goes through the
  places in that order, its own after the ones before it. EveryUI's are drawn by the view itself; take one away and
  messages show none of it.
- `Transcript.bubbleTone`, a `Policy[ChatEntry.Message => BubbleTone]` (a transcript's own: `bubbleTone`): a bubble's
  fill and edge as it stands. EveryUI's own is `MessageView.toneOf` (what it asks, then where it goes or came from).
- `Transcript.messageActions`, an `Actions[MessageCtx]`: what the buttons beside a message offer, EveryUI's Copy message
  as `"copy"`. A transcript's `messageActions` function, where the app sets one, is still its own (above), and
  `actionsFor` is what the providers give.
- `Transcript.entryLifecycle`, a `Policy[EntryLifecycle]` (a transcript's own: `entryLifecycle`): `evictable`, whether
  what is kept for an entry may be let go after `evictAfter` (a card the person typed in, kept until it leaves), and
  `version`, what it was made for (made once per id by default; `e => e` makes a card put in again under its id again).
  `transcript.remake(id)` makes one again at once.

```scala
// Voidcraft's actions under the person's waiting message, at the bubble's end edge, reached by the forward arrow
MessageView.under.add(StackItem("waiting", ctx => waiting.get(ctx.entry.id).map(w => actionsRow(w))), before = "meta")
// a pin on the messages the app pins, and their bubbles washed in the accent
Transcript.parts.message.decorate("pin") { (ctx, drawn) => if (pinned(ctx.entry.id)) Pinned(drawn) else drawn }
Transcript.bubbleTone @= (m => if (pinned(m.id)) BubbleTone(Theme.accent().withAlpha(0.3)) else MessageView.toneOf(m))
// Quote beside Copy message
Transcript.messageActions.add(ActionProvider("quote", ctx => ctx.message.toList.map(m =>
  Action.now("quote", "Quote", MaterialIcon.FormatQuote)(() => composer.insert("> " + m.text())))))
// a card put in again under its id with new content is made again; one the person typed in is never let go
chat.transcript.entryLifecycle @= EntryLifecycle(evictable = e => !typed(e.id), version = e => e)
```

Phase 2 (0.1.80) adds, each costing nothing until an app uses it:

- **Parts for every row**: `parts.thinking`, `parts.marker`, `parts.working` and `parts.custom` draw reasoning, a note,
  somebody at work and the app's component (EveryUI's view by default; a part replaced or decorated is drawn through
  `MessageCtx`, the app's component still the transcript's to keep), and `parts.gutter` draws in the room before every row,
  `gutterWidth` wide (nothing, and no room, by default).
- **Widths, read only**: `rowWidth` (what its rows lay out in) and `cardWidth` (an app's component's room, from where the
  bubbles start to the margin), so an app copies none of the layout's numbers.
- **One list of a message's actions**: `Transcript.messageActions` (a transcript's own, `entryActions`) feeds the buttons
  beside it, and (those placed in the menu: `Placement.Menu`, and by default its providers whose ids start "menu.") its
  context menu and, where `messageMore` is on, a ⋮. EveryUI's own
  are providers: "copy", "react" (Add reaction, last beside it), "menu.copy" and "menu.author". `messageActions` and
  `menu`, the function Vars, still work and read it by default.
- **Words that follow the language**: `Action.worded(id, Words("app.x"))` reads its words again as they show (`said`),
  in a menu, beside a message, on a Markdown block; `Action.now` keeps its words as given.
- **Markdown's blocks by kind**: `Markdown.parts.paragraph`, `heading`, `code`, `quote`, `list`, `table`, `rule`, `html`
  (`MarkdownPart`: the block, its width, its depth and EveryUI's own view); a view's `styled` is its style as a `Var`.
- **The composer's geometry** (`Composer.defaults.geometry`, `ComposerGeometry`), read as each is made, and a completion
  row's part (`CompletionPopup.row`, `CompletionRowCtx`), every list's, a field's too; one field's own rows are its
  `completionRow` (a `TextInput`'s or a `TextArea`'s, derived from it), as its own keys are `completionKeys`.

### What a transcript keeps, and its memory (`Transcript.evictAfter`)

A transcript makes only the rows that show, but keeps what it made for an entry that is the app's (a
`ChatEntry.Custom`'s component, a tool call's details once opened) until the entry leaves, so what was typed or chosen in
it stays as it is scrolled away. `evictAfter` (a `Var[Option[FiniteDuration]]`, two minutes by default; None keeps each as it always
was) lets such a component go once it has been out of sight that long, its row scrolled away: it is made again
through `make` or `details` as it next shows, the tool call still open or closed as its `expanded` says, and each
`ScrollContainer` in it scrolled where it was (in the order they are in it). Never one holding the focus. An app whose
component holds what was typed in it only in the component sets it to None, or makes it again from its own state.

```scala
chat.transcript.evictAfter @= Some(2.minutes)
```

The transcript's rows go the same way: a transcript off the screen that long (its `ChatView` set aside, in a tab not
shown, or made ahead and never shown) lets every row go, the heights they were drawn at kept, and makes them again as
it comes back, at the bottom where it was (a slice at a time on Android). Put back sooner, it shows at once, nothing
made again. The focus inside it keeps them.

### Opening a conversation fast (`ChatView.prepare`, `VirtualList.slice`)

A transcript's rows are made once it is on the screen (in `ui`), at the size it is shown at, not for each size its view
passes through as it is made and bound (or at the end of the turn, if it is not put there in it). On Android the first
screen is then made a slice at a time (`VirtualList.slice`, 8 ms a frame): the newest entries first, the screen drawn
as soon as they fill it, and the rest of the view and the rows beyond it in the frames after, the bottom held where it
is as each comes. At least one row is made a frame. `VirtualList.slice @= None` makes every screen whole at once, as
the other platforms do (the web makes the rows beyond the view after its first frame on its own); any list as tall as
its rows draw (`measuredRows`) is sliced alike, and only a whole screen at once is (its first, or one jumped to), not a
scroll.

A conversation a person is likely to open next (a phone's favourite workspaces) can be made ahead, at idle, off the
screen: `prepare(width, height)` makes its first screen at that size, a slice a frame on Android, so showing it later
costs nothing then. Not shown within `evictAfter`, its rows go as a set-aside one's do; the view is the app's to
dispose of either way.

```scala
val next = new ChatView(entries)
next.prepare(ui.size.width(), ui.size.height())   // at idle
// later, on the tap
next.size.width := ui.size.width()
next.size.height := ui.size.height()
ui.children += next
```

Opening a conversation of a hundred long answers on an API 35 emulator (the example's `demo=chatperf n=100`), the main
thread's first frame came after about 100 ms before this, the whole screen made in one task; now after about 15 ms,
the screen at the bottom full, the rows beyond it in the next frames, no frame held more than about 23 ms; one made
ahead shows in its first frame.

Without anything set, a message costs less than it did: its spinner is made only while it streams; a paragraph that
measures its width (a bubble as narrow as a short reply) and a table's columns read their words once, out of sight,
and keep only the number, where each line and each cell had one or two twins kept beside it; on the web a highlighted
token's colour is a class of the page's, one for each colour, and code between the tokens is words alone, with no span
of its own; and code that grows as it streams is drawn again from the first run that changed, not whole. A list, a quote
and a code block whose language arrives a letter at a time take their new words in place too, never made again; a line
that grows is measured in the probe already measuring it; and a transcript places its rows again only where one came
out at another height, writing only what changed. Runs drawn alike one after another are one run (`TextRun.merged`),
and a highlighted block joins tokens of one colour with only spaces between them (`Highlight`). Nothing looks
different.

### Composer (`everyui.chat`)

Where a chat's next message is written. It knows nothing of where messages go: `onSend` hears each `Draft` (its
words and its `Attachment`s), and the field is empty again. The app can set or clear `text` and `attachments` itself.

```scala
import everyui.chat.{Completion, CompletionTrigger, Composer}

val composer = new Composer(draft => chat.send(draft.text, draft.attachments), onStop = () => chat.stop(),
  onAcceptSuggestion = s => chat.took(s),
  complete = Some((trigger, prefix) => people.find(prefix).map(_.map(p => Completion(p.name, "@" + p.handle, Some(p.handle))))),
  triggers = List(CompletionTrigger('@'), CompletionTrigger('/', atStart = true)),
  accept = List("image/*", ".txt"), maxSize = Some(10L * 1024L * 1024L))
composer.size.width := ui.size.width() - 32.0
composer.busy := chat.replying()            // Send becomes Stop; Enter sends nothing until the reply is done
composer.enabled := chat.connected()        // out of use: dimmed, read-only, and a screen reader hears it
composer.placeholder := (if (chat.connected()) "Message" else "Reconnecting…")
composer.suggestion := chat.nextGuess()     // Option[String]: the app's guess at the next message
composer.leading.children += modelPicker
composer.trailing.children += micButton
composer.commands(Keymap.global)            // Primary+Enter sends, Primary+. stops, from anywhere
```

- Enter sends, Shift+Enter starts a new line, Primary+Enter sends too. An input method's Enter chooses its words
  (`Platform.keyComposing`) and never sends. On a touch screen (`touch`) Enter starts a new line and the Send button
  sends. While `busy` or out of use, Enter is kept and does nothing.
- The suggestion shows in the accent colour in the empty field, in the placeholder's place. Tab or Right takes it (the
  caret after it), Escape or typing puts it away until the next one. On a touch screen or a remote it is a chip above
  the field. A screen reader is told it has come and how to take it.
- Files come from the attach button (`Files.pick`) and from a drop on the composer; each is a chip with a remove
  button. `accept`, `allow` and `maxSize` decide which are taken; the rest are refused with a toast. A picture's preview
  is let go (`Files.release`) once it leaves the draft, removed or sent: to show a sent picture, read its `bytes`.
- A file's chip pressed (a click, a tap, Enter or Space, a remote's OK) opens it: `onAttachmentOpen`
  (`Var[Option[Attachment => Unit]]`, None by default) is handed it where the app sets one, for every file; else a
  picture with a preview is shown whole over the screen (`preview`, the `ImageViewer` an author's picture opens:
  pinched, Ctrl or Command and the wheel, a double click or tap, + and - zoom it, a drag moves it about zoomed, and
  Escape, Back or a click outside it close it, the focus and the draft as they were), and any other file's chip is no
  button at all. A screen reader hears one that opens as a button named "Preview" and the file's name
  (`composer.preview`), and its × as "Remove" and the name; Right and Left go between them.
- `canOpen` (`Var[Attachment => Boolean]`, every file by default) decides which chips open at all: one it says no to
  (a zip the app has nothing to show of) is no button, whatever `onAttachmentOpen` is; one it says yes to opens by the
  hook where it is set, else in the viewer where it is a picture.
  `composer.canOpen @= (a => a.image || a.mime == "text/plain")`
- `pasted` decides what a paste becomes: words in the field, or a file's chip, as a long log or stack trace should be
  (`ComposerPaste.longAsFile`; see Pasting below).
- A picture pasted (a screenshot tool's or an image viewer's copy, a keyboard's sticker) or a file copied in a file
  manager goes with the message as a dropped file does, a chip taken where `accept`, `allow` and `maxSize` agree. A
  picture with no name of its own is "Pasted image 2026-11-30 at 13.05.12.png" on the device's clock, " (2)" for another
  within the second (`InputView.defaults.pasteName`, or this composer's `composer.field.pasteName`); words on the
  clipboard beside it still paste as words. `pastedFiles` (`Var[Option[Attachment => Option[Attachment]]]`, None by
  default: each taken as it is) can take another in its place or refuse one, and `Some(_ => None)` turns it off; none
  is taken where `attachable` is off.
- The app's own chips (`extraChips`, a `Var[List[ComposerChip]]`, none by default) go in the same row, after the files
  and drawn as they are: what is set on the draft rather than sent with it, such as where the message goes or is sent
  from. `ComposerChip(key, icon, label, tooltip = None, onPress, onRemove = None)`: a press on its icon and label (a
  click, Enter, a remote's OK) is `onPress`, handed the chip so that a menu can open at it, and `onRemove`, where it is
  given, puts a × after it. The row shows while there are files or chips (`chipsShown`). A chip is never sent as an
  attachment and never cleared by sending: the app keeps it or clears it as messages go. Set again, chips are matched by
  `key` and changed in place, the others left as they were. A screen reader hears a button named by its label, and the
  × as "Remove" and the label (`composer.remove`). Up at the very start of the field (or Up on a remote) goes to the
  row, Left and Right go along it, and Down comes back to the field; nothing out of use (`enabled` off) is pressed.

  ```scala
  composer.extraChips := place().toList.map(p => ComposerChip("place", MaterialIcon.Place, p,
    Some("Where this message is sent from"), onPress = chip => Menu.below(chip, places),
    onRemove = Some(() => place @= None)))
  ```
- Completions list over the composer for the word at the caret after a trigger: Up and Down, Enter or Tab to put the
  lit one in place of the word, Escape to close.
- Under `compactWidth` (480) the controls are a phone's, and `leading` folds behind a "+" with the attach button, in
  a row that opens above the field. `trailing` stays beside Send.
- On a Roku or an Apple TV it is one line written on the platform's keyboard, with Send, the suggestion as a chip, and
  no files or completions.

`ComposerKeys.action` is the key rule on its own, `TriggerWord` the word a completion replaces, and `ComposerWords`
what the composer says, for a translation.

**Queued messages.** With `queueWhileBusy` on (off by default, and off the composer is exactly as it was), a message
sent while a reply is coming waits its turn instead of Enter doing nothing:

```scala
composer.queueWhileBusy @= true
composer.busy := chat.replying()
composer.queue @= saved.load()                      // List[Draft]: read it, seed it, clear it; a reload can keep it
composer.queue.attach(q => saved.store(q))
composer.queueAfterStop @= QueueAfterStop.Drain     // Pause, the default for now, or Drain
```

- While `busy`, Enter (or the Send beside Stop, which stays) puts the draft, words and files, at the end of `queue`,
  and the field is empty for the next. An empty draft queues nothing.
- The queue shows over the field (`DraftQueue`), a chip for each in the order they go: the first line of its words,
  cut short to fit, and how many files go with it. Its handle drags it into another place; Edit takes it back into the
  field; × takes it off. Past `queueMaxHeight` (136) the chips scroll. A screen reader hears "2 messages queued" as the
  count changes (in EveryUI's eleven languages, under `chat.*` keys in `Words`).
- **Edit with words in the field**: what the field held is not lost, nor sent: it takes the edited message's place in
  the queue, and the edited message, queued again, goes back where it was (before the message that followed it). Sent
  while the composer is at rest, it is sent as any message is. Emptied and written again, it goes to the end.
- **Keys**: Up at the very start of the field goes to the last chip; Up and Down go from chip to chip, and Down from
  the last (or Escape from any) back to the field. On a chip, Enter or E edits it, Delete or Backspace takes it off
  (the focus to the chip that took its place), and Alt+Up and Alt+Down move it (said: "Moved to 1 of 3").
- **Draining**, one message per reply: once `busy` falls and stays down for `queueSettle` (0.3 s; a fall that rises
  again sooner is a flicker inside one reply), the composer sends the queue's next message through `onSend`. From
  every `onSend` it counts itself busy until it has seen `busy` rise and then fall again, so it never sends two before
  the app has started the first one's reply; if `busy` does not rise within `queueStartWait` (3 s: a message to a
  person, which starts no reply), it takes the message as done. A message sent at rest counts the same, so what is
  written while its reply is starting is queued behind it, and while messages wait (`holding`) a new one goes to the
  end rather than past them.
- **Stop** with a queue pauses it by default (`queueAfterStop = QueueAfterStop.Pause`): the queue stays, its line says
  "Paused · 2 messages queued" with Resume (`resume()`), and nothing goes until Resume, or until the person sends
  another message, which goes first, the queue following it. `QueueAfterStop.Drain` lets the queue go on after Stop as
  after any reply. `queuePaused` says which, and the app may set it.
- **The paused line's actions**: after Resume come **Send next**, which sends the queue's next message only, through
  the same path a drain takes (so it is out of use while a reply, or a message the composer sent that has not yet been
  seen to start and end, is under way: never two at once), the rest staying paused; and **Clear queue**, which takes
  every message off at once and asks nothing, as the chips show what goes (EveryUI has no undo for a toast to offer;
  an app that wants one can keep `queue()` before and set it back). Then the app's own, `queueActions`:

  ```scala
  composer.queueActions @= List(
    QueueAction("Stop running commands", () => tools.stopAll(), Some(MaterialIcon.StopCircle)))
  ```

  Where they do not all fit beside the line's words (a phone), Resume stays and the rest go, in their order, into a ⋮
  menu at its end, never wrapped or cut. Up from the first chip goes to Resume, Left and Right along the actions (the
  other way round in a right-to-left language), Down back to the first chip; each is a named button to a screen
  reader, the ⋮ "More queue actions", and the count is said again as Send next or Clear queue changes it. An action
  that ends the line (Resume, the last message sent, Clear queue) puts the focus back in the field. None show while
  the queue is not paused.
- **Each message's own actions**: `queuedActions` (a `Var[Draft => List[QueuedAction]]`, none by default) puts the
  app's buttons on a queued message's chip, before Edit and Remove, in order, each a glyph with its `label` as its
  tooltip and its name to a screen reader. A press runs `action`, which answers whether the message leaves the queue
  (true: it was sent or dropped by the app) or stays where it is (false); the chip is taken off for it, never sent by
  the composer. They are stops for the focus of their own after the chip: the forward arrow (Right, Left right to
  left) goes from the chip onto them and along them, back from the first, Up, Down or Escape back to the chip, and
  once one takes its message off, the focus goes to the chip that took its place. The function is asked again as it
  changes, and may give each message its own, or none.

  ```scala
  composer.queuedActions @= (d => List(
    QueuedAction(MaterialIcon.Send, "Send now", () => { chat.sendNow(d); true }),
    QueuedAction(MaterialIcon.StopCircle, "Stop and send", () => { chat.stop(); chat.sendNow(d); true })))
  ```
- `edit(draft)`, `unqueue(draft)`, `resume()`, `sendNext()` and `clearQueue()` do from the app what the queue's own
  controls do. No callback says which was pressed: a message Send next sends reaches `onSend`, as every drained one
  does, so a send and a removal are already told apart, and `queue` shows every change.
- On a Roku or an Apple TV, where a message is written on the platform's keyboard, it is off unless the app turns it
  on. `demo=chat&queue=1` shows it, each reply streaming for some seconds (`afterstop=drain` to go on after Stop,
  `seed=1` for a paused queue), with an app action, "Stop tools", on the paused line, and Send now and Stop and send
  on each queued message.

**Emoji as they are typed (`emojiShortcodes`, `emoticons`, 0.1.90).** `emojiShortcodes` (on by default) makes an
emoji's name its emoji as its closing colon is typed (`:tada:` 🎉) and lists the emoji whose names start with what
follows a colon, after two letters (`:smi`). `emoticons` (`Var[Boolean]`, on by default, beside it) makes a face typed
in letters its emoji as a space or a new line is typed after it, or as the message is sent: `:)` and `:-)` 🙂, `;)`
😉, `:(` 🙁, `:D` 😃, `:P` and `:p` 😛, `:O` 😮, `:'(` 😢, `<3` ❤️, `</3` 💔, `:|` 😐 and `XD` 😆, and nothing else
(not `B)`). Either converts only where it stands alone as a word (at the start, or after a space: never `http://`,
`a:b` or `std::`), and never in code (a span between backticks, a fenced block, either still open), in a link or in an
address. A Backspace straight after a conversion puts back exactly what was typed, and that spot is not converted
again, by more typing or by sending. Only what the person types is converted: what the app sets (`text`, `insert`, a
queued message taken back to edit) never is, nor is a paste or what it put in (0.1.91: see A paste never converts,
under Emoji in a field), and a remote never converts. While a phone's keyboard is still composing
a word (Android, and the web between `compositionstart` and `compositionend`) nothing is converted until it commits it.
The converter is one pure function every field shares, `Emoji.convertTyped(was, now, caret, last)`, which answers an
`EmojiTyped` (the words, the caret, the `EmojiConversion` a Backspace takes back, the spots taken back) to hand to the
next call; `Emoji.convertSent(text, last)` is the send, `Emoji.faces` the table.

```scala
composer.emoticons @= false             // names still convert; faces stay as typed
```

**Customising a composer** (`everyui.seam`, under "Customising components"). Each seam is the app's on the companion
for every composer, and a composer's own follows it; the older members above are its providers, so they work as before.

- `chips`, a `Stack[Composer]`: the places in the row of chips, `"files"` and `"app"` (`extraChips`). A place of the
  app's shows what it gives as one chip more (a model's name before the files).
- `addActions`, an `Actions[Composer]`: the "+" menu, EveryUI's `"composer"` (Upload files, Mention, Emoji) and the
  app's `plusItems` (`"app"`), a rule between providers.
- `pausedActions`, an `Actions[Composer]`: the paused queue's line after Resume, EveryUI's `"queue"` (Send next as
  `"queue.sendNext"`, Clear queue as `"queue.clear"`) and the app's `queueActions` (`"app"`).
- `draftActions`, an `Actions[QueuedCtx]`: what is done to a queued message (`QueuedCtx`: its `draft`, `held` where the
  app holds it, the composer), the app's `queuedActions` (`"app"`) as stops on its chip and EveryUI's Edit and Remove
  (`"queue"`, as `"queue.edit"` and `"queue.remove"`: a press on the chip, Enter and E run the first, Delete the
  second). An action whose `run` has not yet said it finished dims the chip, which takes no other meanwhile.
- `queueChip`, a `Part[QueuedCtx]`: what is drawn for a queued message, EveryUI's `QueueChip` (`ctx.chip`).
- `held`, a `Var[List[HeldDraft]]`: messages the app holds rather than the composer (sent already, waiting on a server),
  shown first in the queue's strip as queued, never sent by the composer and never moved, with the author before their
  words where given and a muted line under them (`line`, a `Val`); the strip shows while there are any, whether or not
  the composer queues its own. Their Edit and Remove are the app's, under the same ids, waiting on its answer:

```scala
composer.held := server.pending().map(p => HeldDraft(p.id, Draft(p.text, Nil), p.status, p.author))
Composer.draftActions.add(ActionProvider("held", q => q.held.toList.flatMap(h => List(
  Action("queue.edit", "Edit", done => server.withdraw(h.id).map(ok => done(ok)).start(), MaterialIcon.Edit),
  Action("queue.remove", "Cancel", done => server.cancel(h.id).map(ok => done(ok)).start(), MaterialIcon.Close)))))
```

### Files (`everyui.file`)

Files from the person, on the web, the desktop and Android: the platform's own picker, and files dragged onto a
component from outside the app. A Roku and an Apple TV have neither (`Files.pickable`, `Files.droppable` are false).

```scala
import everyui.file.Files

Files.pick(List("image/*", ".txt"), multiple = true).map(_.foreach { f =>
  f.bytes.map(b => upload(f.name, f.mime, b)).start()   // read off the drawing thread, answered on it
}).start()
Files.dropTarget(panel)(over => panel.borderWidth @= (if (over) 2.0 else 0.0))(files => add(files))
Files.dropTargetAt(board)(at => marker.moveTo(at))(drop => pin(drop.files, drop.at.x, drop.at.y))   // and where
```

`Files.dropTargetAt` gives where the files are, in the target's own coordinates (its top left corner 0, 0): `Some` point
as they come and at each move while held, `None` once they go or land, and a `FileDrop` (the files and the point) as
they land, on the web, the desktop, Android and Qt. `dropTarget` is the same heard as it was: true as the files come,
false as they go or land, once each.

A `PickedFile` has its name, size, type (the platform's, or by extension: `FileTypes.of`), a `Task` reading its bytes,
and a `preview` address an `ImageView` can show a picture from. `Files.release(preview)` lets it go (the web's object URL) once
nothing shows it. `FileTypes.accepts(types, name, mime)` says whether a
file is among the web's `accept` words ("image/*", "text/plain", ".md").

**Saving.** `Files.save(bytes, name, mime)` hands the person a file to keep, and `Files.saveUrl(url, name, mime)` what a
URL answers with; `mime` is an `Option` (by the name's extension when None). Each answers a `Task[SaveResult]`:
`Saved(name)`, `Cancelled` (the picker closed), or `SaveFailed(message)`.
`Files.saveLater(name, mime)(bytes)` opens the picker first and writes bytes made afterwards (a `Task[Either[String,
Array[Byte]]]`); a server's answer is saved with `everyui.network.HttpFiles.save` (below).
`Files.download(bytes, name, mime)` hands a file over at once: on the web straight into the browser's downloads (a Blob,
no picker), elsewhere as `save`.

```scala
import everyui.file.{Files, SaveResult}

if (Files.savable) Files.save(csv.getBytes("UTF-8"), "report.csv", Some("text/csv")).map {
  case SaveResult.Saved(name) => Toast.show("Saved " + name.getOrElse("report.csv"))
  case SaveResult.Cancelled => ()
  case SaveResult.SaveFailed(why) => Toast.show("Not saved: " + why)
}.start()
```

- **Web**: the File System Access API's save picker where the browser has one (Chromium's), the file written or the URL
  streamed into it; `Saved` has the name the person gave. Elsewhere (Firefox, Safari), or where the picker may not open
  (it needs a click to open from), a download: `Saved(None)`, since the browser says no more. Start a save from a click.
  A URL of another origin must allow the page to read it (CORS) for the picker; a download of one may open it instead.
- **Desktop**: JavaFX's save dialog; `Saved` has the whole path. A URL is fetched straight into the file.
- **Android**: the system's document creator (ACTION_CREATE_DOCUMENT), answered through the activity's result as a pick
  is; `Saved` has the document's name. A document that could not be written is deleted again. Not on an Android TV.
- **Roku, Apple TV**: `Files.savable` is false and a save answers `SaveFailed`.

A relative URL is found against `Platform.origin()`.

**Bytes shown as a source.** `Files.source(bytes, mime)` is an address that an `ImageView`, a `VideoView`, an
`AudioPlayer` or a `WebView` (HTML, a PDF where the engine shows one) can show `bytes` from. It works however large
the bytes are, where a `data:` address would be too long: a file read from another machine, an email's sanitized HTML,
or a rendered preview. `Files.release(source)` lets it go once nothing shows it.

- **Web**: an object URL (`blob:`).
- **Desktop** (JavaFX and Qt): a file of the app's own (`file://`, named with the type's extension: `.pdf`), deleted on
  release or as the app exits. On Qt a `WebView` shows it as Chromium does: a PDF in Qt WebEngine's PDF viewer, a video
  or a sound in its player (open codecs: WebM, Ogg, WAV; not H.264 or AAC, which the Qt bundle's WebEngine is built
  without). A `data:` address is no way to hand one a PDF: Chromium shows none at the top of a page.
- **Android**: a file in the app's cache, deleted on release (and the last run's as the app starts). A `WebView` is
  handed what the file holds (`loadDataWithBaseURL`), because a sandboxed page reads no file.
- **Roku, Apple TV**: "", which shows nothing.

```scala
val source = Files.source(html.getBytes("UTF-8"), "text/html")
preview.source @= source
preview.onDispose(() => Files.release(source))
```

**HTML read as text.** `everyui.text.HtmlText.read(html)` turns HTML into plain text, with no DOM, on every platform.
It suits HTML from elsewhere, such as a calendar event's description, shown as words with buttons for its links.

- **`text`**: a line ends at each `br`, and each block (`p`, `div`, `li`, `tr`, a heading) gets lines of its own.
  A list's items are marked "• " and a row's cells share a line. Runs of white space become one space, except in
  `pre`. Character references become the characters they stand for. Script, style, the head and comments are dropped.
- **`links`**: each link's words with its `href`, in order. A link with no words is named by its `href`.

```scala
val read = HtmlText.read(event.description)
body.content @= read.text
read.links.foreach { case (words, href) => buttons += Button(words, () => Platform.openUrl(href)) }
```

### Snapshots (`everyui.capture`)

`Snapshot` takes a picture of what the app draws, as a PNG: the whole window, or one component and everything in it,
`scale` times its size (2 for a sharper copy). Each answers a `Task[Option[SnapshotImage]]`, None where there is nothing
to take (a component of no size) or it cannot be taken here. A `SnapshotImage` has the PNG's bytes (`png`), its `width`
and `height` in pixels and its `mime`; `save(name)` hands it to the person as `Files.save` does, and `preview` is an
address an `ImageView` shows it from (the web's object URL goes with `Files.release(preview)`).

```scala
import everyui.capture.Snapshot

// a feedback form's screenshot, sent as a part
if (Snapshot.supported) Snapshot.window().map(_.foreach { shot =>
  Network.http(HttpCall.multipart("/feedback", List(FormPart.text("note", note()),
    FormPart.file("screenshot", "screenshot.png", shot.png, shot.mime)))).start()
}).start()

// a chart exported crisp at three times its size, straight from its figures
Snapshot.drawing(chart, scale = 3.0, background = Some(Theme.surface())).map(_.foreach(_.save("chart.png").start())).start()
```

A component is drawn as it is laid out, over the colour behind it (the nearest solid background round it, else the
window's), whatever lies over it on the screen; a scroll inside it shows what it has scrolled to. `Snapshot.drawing(d)`
and `Snapshot.figures(figures, width, height)` draw a `Drawing`'s figures into a PNG without the screen at all, over a
`background` or clear, at any scale: a graph's export (`Snapshot.drawable`).

`Snapshot.fitted(bytes, mime, width, height)` draws a picture's bytes into a PNG exactly `width` by `height`. The
picture keeps its proportions, is centred, and the space round it is clear; this suits an uploaded icon stored at one
size. What each platform draws:

- **Web**: whatever the browser shows as a picture, SVG included. An SVG with no size of its own fills the box.
- **Desktop and Android**: the formats they decode (PNG, JPEG, GIF, BMP; WebP and HEIF on Android), but not SVG.
- **Roku and Apple TV**: nothing.

It answers None where nothing was drawn.

- **Web**: a browser cannot draw its own elements into a picture, so they are drawn again. The component's elements are
  copied as they stand, each with the style the browser worked out for it, its pictures and the faces its words are in
  carried in as data, into an SVG `foreignObject`, which a canvas draws and writes as a PNG. It matches the page to the
  pixel in Chromium (text in the page's faces, pictures, drawings, lists, rounded corners), in about a tenth of a
  second. What the browser will not let the page read is left out, drawn as nothing: a picture of another origin that
  does not allow the page to read it (CORS: `Access-Control-Allow-Origin`), a video whose frame cannot be read (another
  origin's without CORS, or protected), and an embed or web view (another page). Scroll bars of the page's own scrolls
  are left out. Faces are carried from the page's `@font-face` rules and the faces the app registered (of a face in
  slices by script, the Latin ones, and the rest where the words go beyond Latin); a style sheet of another origin is
  read again where it allows that, and a face that cannot be read falls back to the system's.
- **Desktop**: JavaFX draws the node, or the scene's root, into an image (`Node.snapshot`) at the scale, over the colour
  behind it; the PNG is written on a thread of its own. A JavaFX popup window (a system tooltip) is not in the window's.
- **Android**: the window is copied from what the display shows (PixelCopy), video and hardware layers with it; a
  component's views are drawn into a bitmap of their own, a TextureView's frame drawn in where it is. A SurfaceView's
  picture (a video on its own plane) never passes through the app's drawing, so it is not in a component's picture,
  only the window's.
- **Roku, Apple TV**: nothing is taken (`supported` and `drawable` are false), and each answers None.

### Clipboard (`everyui.clipboard`)

`Clipboard.copy(text)` puts text on the system's clipboard where there is one (`Clipboard.copies`), and
`Clipboard.read()` reads it back as a `Task[Option[String]]` where the platform lets an app (`Clipboard.readable`):
None when it holds no text, or when reading it was refused.

```scala
import everyui.clipboard.Clipboard

if (Clipboard.readable) paste.event.click.attach(_ => Clipboard.read().map(_.foreach(t => field.value @= t)).start())
```

- **Web**: `navigator.clipboard.readText`. The browser reads it only for a page in front, from a click or a key, and
  asks the person first (Chromium's "clipboard-read" permission, remembered for the site; Firefox and Safari show a
  small Paste button of their own at each read). A refusal answers None (and logs why). Read it from a Paste button.
- **Desktop**: JavaFX's system clipboard, answered at once.
- **Android**: the ClipboardManager's first item as text. Android 10 on lets only the app in front read it, and
  Android 12 on tells the person it was read.
- **iPhone, iPad**: UIPasteboard's text, at once; iOS asks the person first where another app put it there.
- **Roku, Apple TV**: no clipboard; `readable` and `copies` are false, and a read answers None.

`Clipboard.copyThen(text)` copies as `copy` does and answers, as a `Task[Boolean]`, whether the text landed, so an app
that copies on its own (an agent's answer put on the clipboard of the device the person is on) can offer a Copy button
exactly where it did not. A Copy button's press is a click, which a browser lets write.

```scala
Clipboard.copyThen(answer).map(copied => copyButton.visible @= !copied).start()
```

- **Web**: `navigator.clipboard.writeText`'s promise. Where there is no such API, or it rejects (most often the window
  does not have the focus, `Platform.windowFocused`, or the write came from no click or key), the older
  `execCommand("copy")` is tried and its answer given.
- **Desktop**: whether JavaFX's clipboard took it (false with `--clipboard=false`).
- **Android**: true unless the ClipboardManager threw.
- **iPhone, iPad**: true. **Roku, Apple TV**: false.

`Clipboard.copyRich(html, text)` puts both flavours on it at once: an email or a document pastes the HTML, a terminal
or a plain field the text (the web's `navigator.clipboard.write` with a `ClipboardItem`, falling back to `writeText`;
JavaFX's `putHtml` and `putString`; Android's `ClipData.newHtmlText`;
on an iPhone or an iPad one pasteboard item, public.html beside the text).
`Clipboard.copyMarkdown(markdown)` is built on
it: the Markdown as clean semantic HTML (`MarkdownHtml`: `p`, `strong`, `em`, `h1`–`h6`, lists, `a href`, `code`,
`pre`, `blockquote`, `hr`, tables, and no style, class, colour or font) and as readable prose (`MarkdownPlain`: a blank
line between paragraphs, "- " and "1. " items, the marks gone, a link as "words (url)", a table's cells apart by
tabs). A chat's Copy message (`MessageAction.copyText`) copies a message so; `MessageAction.copyMarkdownSource` is
Copy as Markdown, the text as it was written, for an app to add to `Transcript.messageActions`.

On the web, words selected across components that say what they are when copied (`Component.copyAs`: "p", "h2",
"ul", "li", "pre", "table", "td", … or "none" to be left out) copy the same way, with Ctrl or Cmd+C or the browser's
Copy, rather than as the page's styled HTML: a Markdown view's blocks and a `DataTable`'s rows and cells say so, so a
selection in a chat's messages pastes as its paragraphs, lists and tables, cut to the words selected.
`Clipboard.selection()` answers the same two flavours for a context menu's Copy.

### What is chosen in a field (`InputView.selection`)

A field's selection can be read, set, followed and replaced, which is enough for a formatting toolbar that wraps the
chosen words in Markdown (`**`, `_`, `[](…)`) or for keys such as Primary+B. `TextInput.field` and `TextArea.field`
are the platform's `InputView`, where the platform has one. All positions are in characters of `text`.

- `selection` is a `TextRange(start, end)`, with `start` before `end`. Where nothing is chosen it is the caret alone
  (`collapsed`).
- `selected` is a `Val[TextRange]` that follows the selection as the pointer, the keys, typing or the app change it.
- `select(start, end)` chooses a range, kept within the words.
- `replace(start, end, words)` puts `words` in place of the range as if they were typed, with the caret after them,
  and `text` follows as it does for typing. The platform's undo takes it back: on the web through the browser's own
  `insertText`, and on the desktop through JavaFX's undo. Android keeps no undo for a field.

On an iPhone and an iPad the caret and the choice are UIKit's, and `replace` goes on UIKit's undo. On a Roku and an
Apple TV there is no field (`field` is None), so nothing can be chosen.

```scala
area.field.foreach { input =>
  val r = input.selection
  val words = area.value().substring(r.start, r.end)
  input.replace(r.start, r.end, "**" + words + "**")
}
```

### Pasting (`pasted`)

The app decides what a paste becomes before it lands. `pasted` on an `InputView`, a `TextInput` and a `TextArea` is
asked with the clipboard's words and answers a `PasteAction`: `Insert` (they land, as with no hook: the default),
`InsertText(other)` (these words land instead, at the caret or over the selection, and one undo takes them back as it
would the paste) or `Ignore` (nothing lands). A paste with no words (a picture, files) is never asked about (its
pictures and files go to `pastedFiles`, below), nor is one into a read-only (`readOnly`) or disabled field, which takes
no paste at all.

```scala
import everyui.component.types.PasteAction

phone.pasted @= Some(text => PasteAction.InsertText(text.filter(_.isDigit)))
```

A `Composer`'s `pasted` answers a `ComposerPaste`, which can also be `Attach(attachment)`: the paste goes with the
message as a chip, exactly as a dropped file does, taken where `accept`, `allow` and `maxSize` agree (refused, it is
refused with the same toast, and nothing lands). `Attachment.pasted(text)` is the words as a text/plain file, its bytes
their UTF-8, named after their first line (`Attachment.textName`: "stack trace.txt"); `ComposerPaste.longAsFile(n)`
makes a paste longer than `n` characters one, so a log or a stack trace does not flood the message. `demo=composer`
does this over 1500.

```scala
import everyui.chat.ComposerPaste

composer.pasted @= Some(ComposerPaste.longAsFile(1500))
```

It is asked wherever the platform has a field of its own (`Platform.nativeInput()`), for every way a paste comes:

- **Web**: the field's `paste` event, which Ctrl+V (Cmd+V), Shift+Insert, the context menu and a phone's Paste all fire;
  the words are its `clipboardData`. The default is prevented when the app changes the paste, and other words go in
  with `insertText`, on the browser's undo stack (else `setRangeText`, heard as an edit).
- **Desktop**: the fields are JavaFX fields whose `paste` is asked first, which Ctrl+V (Cmd+V), Shift+Insert and the
  context menu's Paste all call. Other words replace the selection as one undoable edit.
- **Android**: the field's `onTextContextMenuItem` for Paste and Paste as plain text, which its menu, Ctrl+V on a
  keyboard and a soft keyboard's own Paste key all come through. A soft keyboard's clipboard suggestion (Gboard's chip)
  is typed rather than pasted (`commitText`), so it is asked about only where the words typed are the clipboard's and
  run past a line (a newline, or over 80 characters): a short suggestion lands as typed, unasked. Reading the clipboard
  for that is what Android 12 on tells the person of, which is why a word typed is never read against it.
- **iPhone, iPad**: the field's `paste(_:)`, which the edit menu's Paste and a hardware keyboard's Cmd+V call; the
  words are the pasteboard's (read as the person pastes, so iOS asks nothing). Other words replace the selection as
  typed, on UIKit's undo.
- **Roku, Apple TV**: no pasting (a field is written on the platform's keyboard), so it is never asked.

On the web a phone keyboard's clipboard suggestion is typed too, and is not asked about; nor is text dragged into a
field.

### Pasted pictures and files (`pastedFiles`)

`pastedFiles` on an `InputView`, a `TextInput` and a `TextArea` (`Var[Option[PickedFile => Unit]]`, None by default)
hears each picture and file in a paste, as a `PickedFile`, the type a picker or a drop hands over: its name, size, type
and bytes, and a picture's preview. A picture with no name of its own (a screenshot, a bitmap an image viewer copied, a
keyboard's sticker, the picture Qt keeps of a pasted bitmap) is named "Pasted image 2026-11-30 at 13.05.12.png", in the
device's local time to the second, with " (2)", " (3)" before the extension for another within the same second, and the
extension its type's; a file copied keeps its own name. The clipboard's words, where it holds some beside them, still
land as words (`pasted` asked about them as ever). Without a hook a paste of pictures does what the platform's field
does with one, which is nothing; a read-only field takes none.

The name is a seam, `pasteName: Policy[(String, Long) => String]`, asked with the type and when it was pasted
(milliseconds since the epoch): app-wide on `InputView.defaults.pasteName` (`PickedFile.pastedName` by default), and per
field on an `InputView`, a `TextInput` and a `TextArea`. A name the paste before it was given too gets the " (2)" either
way (`PickedFile.unique`).

```scala
avatarField.pastedFiles @= Some(file => if (file.mime.startsWith("image/")) upload(file.name, file.bytes))
InputView.defaults.pasteName @= ((mime, at) => "Clip " + LocalClock.dateTime(at) + "." + FileTypes.extensionOf(mime))
notes.pasteName @= ((_, _) => "sketch.png")
```

A `Composer` takes them itself, as chips (`Composer.pastedFiles` above decides what each becomes).

- **Web**: the `paste` event's `clipboardData.files` (else its items that are files). Chrome and Firefox on Linux offer
  a screenshot tool's or an image viewer's copy (Spectacle, Dolphin on KDE, Wayland or X) as image/png, named
  "image.png", which is taken as a picture with no name. The default is prevented only where files were taken and the
  clipboard has no words.
- **Desktop**: JavaFX's clipboard: its files (`getFiles`, a file manager's copy) by their own names, the paths a file
  manager puts beside them as words not landing; else its picture (`getImage`), encoded as a PNG off the FX thread.
- **Android**: a paste of a `content:` address of a type other than words (a picture shared to the clipboard), read
  whole, its words still landing; and a keyboard's GIFs and stickers, the field telling the keyboard it takes
  `image/*` (`EditorInfo.contentMimeTypes`) and taking what the keyboard commits (`commitContent`, Android 7.1 on),
  with no name of its own whatever its provider calls it.
- **Qt**: its clipboard's files by their own names, else its picture, kept as a PNG in the temporary directory
  ("everyui-paste-<pid>-<n>.png", `FileAccess.pasteFile`) and handed over with no name of its own.
- **iPhone, iPad**: the pasteboard's pictures (`UIPasteboard.images`), each encoded as a PNG and handed over with no
  name of its own, its words still landing; the edit menu offers Paste for a pasteboard of pictures alone where the
  field takes them.
- **Roku, Apple TV**: no pasting, so it is never heard.

### ColorPicker (`everyui.color`)

A colour chooser in plain shared EveryUI, so it runs on every backend: a saturation and brightness area with a hue
slider, an alpha slider where `alpha` allows see-through colours, the colour beside its hex and its red, green and
blue fields, optional `presets`, and a row of the colours chosen lately. `value` is a `Var[Color]` the app gives and
reads, in step both ways with the area, the sliders and the fields; a field changes it only once it holds a colour.
`ColorDialog.pick` asks for one in a dialog (everyui.dialog) and remembers the one chosen.

```scala
import everyui.color.{ColorDialog, ColorPicker}

val colour = Var(Color.fromHex("1e88e5"))
val picker = new ColorPicker(colour, alpha = true, presets = ColorPicker.material)
ColorDialog.pick("Label colour", label.colour(), presets = ColorPicker.material)
  .map(_.foreach(c => label.colour @= c)).start()
```

A mouse or a finger presses or drags the area and the sliders (on the web, a finger's drag is theirs rather than the
page's: `Component.touchDrags`). From the keyboard, Tab goes through them; the arrows move the area's thumb and a
slider's, Shift ten times as far, and Home and End take a slider to its ends. Each is a `slider` to a screen reader,
named with its value ("Hue 208°"). `ColorPicker.recent` holds the recent colours for every picker (give one its own
`recent` to keep them apart); save and restore it as the app likes. `Hsv` and `ColorText` are the conversions: hue,
saturation and value that keep a grey's hue, and strict hex and channel parsing.

A Roku and an Apple TV draw no gradients, so there the picker has no area: saturation and brightness are sliders like
the hue, drawn in bands of solid colour, and all of it works from the d-pad (Up and Down between controls, Left and
Right along a slider or the swatches, OK on a swatch; a field takes its value from the platform's keyboard). Android
TV keeps the area: OK starts moving its thumb with the arrows, and OK or Back stops.

### Sliders and switches (`everyui.slider`, `everyui.component.Switch`)

Material's slider, range slider and switch, in plain shared EveryUI, so they run on every backend. A `Slider` sets a
`Var[Double]` from `min` to `max`, in steps of `step` (0 runs smoothly) or in `divisions` equal steps with a tick at
each; a `RangeSlider` sets two, `start` and `end`, which never cross and stay `minGap` apart, the track lit between
them. `value` (or `start` and `end`) changes as the thumb moves; `onChangeEnd` hears where it came to once a drag lets
go, and after each key, for work to do only then (a filter, a query). `showValue` puts the value over the thumb in
`format`'s words: `ValueLabel.Never`, `Moving` (while dragged, or set from the keys) or `Always`. `vertical = true`
runs one up; `length` is its long side (bind `size.width`, or `size.height`, to change it), and it is 40 across.
`disabled @= true` fades it and the focus passes it by.

```scala
import everyui.slider.{RangeSlider, Slider, SliderScale, ValueLabel}
import everyui.component.Switch

val volume = Var(40.0)
val slider = new Slider(volume, 0.0, 100.0, step = 1.0, label = "Volume", showValue = ValueLabel.Moving,
  format = v => SliderScale.text(v) + "%")
slider.onChangeEnd.attach(v => save(v))

val (low, high) = (Var(20.0), Var(80.0))
val price = new RangeSlider(low, high, 0.0, 100.0, step = 5.0, minGap = 10.0, label = "Price")
price.onChangeEnd.attach { case (from, to) => filter(from, to) }

val wifi = new Switch("Wi-Fi", Var(true))                              // the switch after its label
val line = new Switch("Apply as the slider moves", width = Some(360.0))  // label at one end, switch at the other
wifi.on.attach(on => network.enable(on))
```

A press on the track puts the (nearer) thumb there and a drag takes it along, held until the pointer or the finger lets
go wherever it goes; on the web a finger's drag is the slider's, not the page's. With the focus, the arrows along a
slider move it a step (a hundredth of the way where it runs smoothly), Page Up and Page Down a tenth, Home and End to
its ends; the arrows across it are the focus layer's, so on a remote Left and Right set it and Up and Down go on past
it, and nothing else is taken. Each of a range's thumbs takes the focus: Tab goes from the start to the end, and OK
from either to the other, which is how a remote reaches the second. A horizontal slider runs from the right in a
right-to-left language, and its arrows with it; a switch mirrors too, on at the left. A switch flips with a click, a
tap, OK, Enter or Space, and its thumb can be dragged across; it lands on the side it is let go nearer, sliding there.
The colours are the theme's (`Theme.accent` and the palette's text, control and muted colours), in light and dark.

A screen reader hears a slider's thumb as a slider with its value, its range and `format`'s words (on the web
`aria-valuenow`, `aria-valuemin`, `aria-valuemax`, `aria-valuetext`; TalkBack reads the words, Android 11 on), and a
switch as a switch that is checked or not (`aria-checked`): `Semantics.slider` and `Semantics.switch`, which any
component can say. `SliderScale` is the arithmetic on its own (snapping, clamping, a range's gap, where each key goes),
and `everyui.event.PointerDrag` the drag, held from the press until it lets go, for a control of an app's own.

### Dates (`everyui.date`)

A date picker and a date-range picker in plain shared EveryUI, on every backend, with the date type they work in.

`CalendarDate(year, month, day)` is a day with no time or zone, worked out in plain arithmetic (no `java.time`, which a
Roku has none of): `plusDays`, `plusWeeks`, `plusMonths` and `plusYears` (January 31 and a month is February 28 or 29),
`weekday` (1 Monday to 7 Sunday), `daysInMonth`, `isLeapYear`, `daysUntil`, `compare`, `isBefore`/`isAfter`, `within`
and `clamp` to optional bounds, `startOfWeek(firstDay)`, and ISO 8601 both ways (`iso`, `CalendarDate.parse`). To and
from the epoch: `toEpochMillis`/`fromEpochMillis` at UTC midnight, and `toLocalEpochMillis`/`fromLocalEpochMillis` where
the device is (`LocalClock`, so the platform's own zone), with `localOffsetMillis` and `CalendarDate.today()`.
`DateRange(start, end)` is both ends included (`DateRange.of` puts them in order), `DateRange.parse("2026-09-01/2026-09-29")`.

```scala
import everyui.date.*

val due = Var(Option(CalendarDate.today().plusDays(7)))
val field = new DateField("Due date", due, min = Some(CalendarDate.today()))   // typed, or its calendar button
val picker = new DatePicker(due)                                               // a calendar on the page, in step
DatePicker.pick(DateWords.selectDate, due()).map(_.foreach(d => due @= Some(d))).start()   // OK and Cancel

val period = Var(Option.empty[DateRange])
val presets = List(DatePreset.lastDays("Last 7 days", 7), DatePreset.lastDays("Last 30 days", 30),
  DatePreset.thisMonth("This month"), DatePreset.lastMonth("Last month"), DatePreset("Next week", t => ...))
new DateRangeField(period, max = Some(CalendarDate.today()), presets = presets)    // start and end fields
new DateRangePicker(period, presets = presets)
DateRangePicker.pick(DateWords.selectRange, period(), presets = presets).map(_.foreach(r => period @= Some(r))).start()
```

A time of day is a `ClockTime(hour, minute)`, with no date and no zone. `text()` writes it on the language's own
clock ("3:30 PM", "15:30"), and `ClockTime.read` reads it back however people type it: "14:30", "2:30 pm", "2.30",
"1430", "2 pm", or the language's own morning and afternoon words. A `TimeField` holds one, both ways with its `value`.
Typing works where there is a keyboard, and the time is written again on the language's clock when the field is left.
Anything else is said under it (`error`), and a field emptied is None. Its clock button, Alt+Down, or OK on a remote
opens a `TimePicker` in a dialog. The picker has wheels for the hour, the minute in `step`s, and, where the clock
runs to 12 hours, the morning or the afternoon. The arrows turn a wheel, Page Up and Down a sixth of the way, Home and
End to its ends, and digits typed go to the value they begin. A pointer's wheel turns one, and a click on the value
above or below goes to it. A screen reader hears each as a spin button. `TimePicker.pick(title, initial, step)` asks
in a dialog, starting at `initial`, or else at the time now to the nearest step.

```scala
import everyui.date.{ClockTime, TimeField, TimePicker}

val arrived = Var(Option.empty[ClockTime])
new TimeField("Arrived", arrived, step = 15)
TimePicker.pick(initial = arrived(), step = 15).map(_.foreach(t => arrived @= Some(t))).start()
```

A press on a `DateField` opens its calendar as well as its button does, as most date inputs do. Where there is room it
drops under the field and the caret stays in the field, so typing still works: a date typed moves the calendar to it.
Escape, a press anywhere else, or the focus moving on puts it away, and a day chosen fills the field. Where there is no
room (a phone), the press opens the dialog. From the keys, Tab into the field opens nothing, and Alt+Down opens the
calendar with the focus in it, as the button does. `isDropped` says whether a press's calendar is down, and `close()`
puts it away.

`Calendar` is the month both pickers are made of: the month's name (press it for a grid of twenty years a page), the
buttons to the month before and after, the days of the week, and the days, today ringed, the chosen filled, and those
outside `min` and `max` muted and out of reach. The keyboard moves among the days as a grid does: the arrows a day and a
week, Page Up and Down a month (Shift, a year), Home and End the week's ends, Enter chooses, and the month turns
as the focus leaves it; the grid is one stop for Tab, the header's buttons others. On a remote, Up from the first week
goes to the header and Down from the last out of the calendar (Left and Right still turn the month). A pointer or a
finger chooses by tapping. In a range picker the first day starts the range and the next one (not before it) ends it, the
days between drawn as a band, previewed to the day under the pointer or with the focus until the end is chosen
(`RangeChoice`); `presets` are buttons above it. To a screen reader it is a `grid` of `row`s of `gridcell`s, each named
with its whole date ("Tuesday, September 29, 2026, selected").

A field shows the date in numbers as the language writes them (`DateFormat.numeric`: "9/29/2026", "29/09/2026",
"2026/9/29"), or as `format` says: `DateFormat.medium` ("Sep 29, 2026"), `.full`, `.iso`, `.pattern("dd.MM.yyyy")`, or
the app's own `DateFormat(write, read)`. What is typed is read leniently (`DateParse`): numbers in the language's order
or with a four-digit year first, `20260929`, month names in the language or English, two-digit years near today, a year
left out as this one's. It changes the value only once it is a date in range; left holding anything else, it says so
under itself (`error`), and left holding a date it is written again in the format. Its calendar drops from it on a
screen 600 wide or more, and is a dialog otherwise; on a remote (`Platform.remoteNavigation`) there is nothing to type,
and OK on the field opens the dialog.

Month and weekday names, a date in full and a month with its year come from `everyui.i18n.DateText` (CLDR's
`yMMMMEEEEd`, `yMMMM`, `yMd` and the narrow weekdays now in `DateSymbols`) in the language in use; the week starts on
`everyui.i18n.WeekStart.current()`: CLDR's first day for the device's region where it speaks the app's language, else
the language's likeliest region (Sunday for `en` and `pt`, Saturday for `ar`, Monday for most), or `WeekStart.chosen`.
The pickers' own words are `DateWords` (Select date, Previous month, Not a date, …), in English unless the app gives them
with `Words.add` under `date.*` keys. In a right-to-left language the grid, the header and the band mirror, and Left and
Right with them. `Calendar.textSize` is set once, larger, on a television.

A clock to the second is `DateText.timeWithSeconds(hour, minute, second)`: CLDR's `jms` ("8:44:28 PM", "20:44:28"),
the language's own clock with the seconds after the minutes. For a format of the app's own, `DateText.timePattern(form,
hour, minute, second)` fills a clock's fields (`h`, `hh`, `H`, `HH`, `mm`, `ss`, `a`), and `DateText.dateTimePattern`
fills a date's and a clock's together (`EEE d MMM, h:mm a`). `DateText.pattern` stays a date's alone.

The device's time zone is `Platform.timeZone()`, as IANA names it ("America/Chicago"; a Roku uses its own names, such
as "US/Central"). `Platform.onTimeZone(f)` is told when the zone changes. It is checked again whenever the app comes
back to the front or its window gets the focus back (`everyui.date.TimeZones`), and on Android as soon as the system
says so. On the desktop the JVM reads the zone once, at start.

A moment's local date and time come from `everyui.date.LocalClock`: `dateTime(millis)` ("2026-11-22 15:07:42", what
`Platform.localDateTime` says), `date(millis)` (a `CalendarDate`), `secondOfDay(millis)` and `offset(millis)`.
It asks the platform for its offset from UTC once for each six hours (`Platform.zoneOffset`, with the zone's next
change where the platform knows its rules) and works out each moment in arithmetic, so a transcript, a log or a week
of days costs no formatter or zone lookup each time. Its answers are the platform's, across every change of the clocks;
it forgets what it kept as the zone changes. `CalendarDate`'s local conversions, `ClockTime.now` and `ChatTime` use
it; call it rather than `Platform.localDateTime` for times drawn many to a frame.

### Smaller pieces

- `new SplitPane(..., collapsible = Some(SplitSide.First), startCollapsed = true)` is folded from the first frame, so
  a sidebar restored folded never shows open first.
- `new Checkbox("Wrap lines", compact = true)` is 24 pixels tall with a smaller box and words, as wide as its label
  unless given a `width`, for dense tool windows. Its focus ring stays clear of the box and the words.

## Remembering small things (`everyui.store`)

`Stored(space, key, default)` is a `Var` kept on the device between visits: read once as the app starts, written on
every change after. It is for what a person picks for themselves, such as how a list is sorted or which tab is open.
It works the same on every backend (the browser's storage, files on the desktop, Android, a Roku and an Apple TV),
so an app never reaches for `localStorage` itself.

```scala
import everyui.store.{Codec, Stored}

given Codec[Sort] = Codec.named(Sort.values.toList)(_.toString)   // an enum, kept by name
val sort: Var[Sort] = Stored("dw.dashboard", "overview.sort", Sort.Name)
```

That second line replaces DataWrangler's `Remembered.load` / `Remembered.save` pair. (It is kept under a key of its
own, so a sort chosen before the change is not carried over.)

- The read is asynchronous. If the Var changes before it answers, because the app set it or the person chose, the
  change stands and the kept value is not applied over it. The value read is not written back.
- Nothing kept, or text the codec cannot read (an enum case since renamed), leaves the default. So does a browser
  that refuses storage (a private window, or blocked site data). A read may always come back empty, and the app must
  draw the same screen when it does.
- Writes are coalesced within a turn: a Var set several times in one pass is written once, with the value it ended
  on. Nothing waits past that, so a reload straight after a change keeps it. A value that changes every frame, such
  as a slider mid-drag, is written every frame, so keep the value it settles on.
- `Stored.connect(space, key, v)` does the same for a Var the app already has, and answers a `Task` with the value
  it applied. `Stored.get[T]` and `Stored.put[T]` read and write once. `Store.delete(space, key)` and
  `Store.clear(space)` forget (the next start is from the default).
- `Store.put` writes on the calling thread where files are written synchronously (Android, the desktop), so a large
  document written from the drawing thread holds up the frames. `Store.putOff` writes it on a thread that does not
  draw and completes back on the one that does; until it completes a read may find the old document, so keep a key to
  one or the other.
- Codecs are given for `String`, `Int`, `Long`, `Double`, `Boolean` and `Option` of any of them. `Codec.named` covers
  one of a fixed set (`Codec.named(Sort.values.toList)(_.toString)`), and `Codec.from(encode, decode)` covers
  anything else. An app with fabric keeps a case class as JSON through its `RW`:
  `given Codec[Layout] = FabricCodec[Layout]` (in `everyui-network`, whose Scala.js build now depends on
  `everyui-web` for it).
- An empty String is kept by forgetting the key, because no backend tells an empty document from none, so it comes
  back as the default.

### Secure keys (`everyui.secure.SecureKeys`, 0.1.92)

Keys that seal bytes on the device, kept where the platform keeps keys. In the network module, the same on every
platform:

```scala
import everyui.secure.{SecureKeys, SecureKeyKind}

SecureKeys.app = "voidcraft"                     // on a desktop: keeps this app's keys apart from another's ("everyui" while "")
SecureKeys.seal("group-state", bytes)            // Task[Array[Byte]]: 12-byte nonce ++ ciphertext ++ 16-byte tag (AES-256-GCM)
SecureKeys.open("group-state", box)              // Task[Array[Byte]]: fails on another key, a changed byte, a cut
SecureKeys.forget("group-state")                 // Task[Unit]: the key deleted; nothing sealed under it opens again
SecureKeys.kind                                  // SecureKeyKind: Hardware, Os, Browser, Plain or Unavailable
SecureKeys.kindNow                               // Task[SecureKeyKind]: the same, worked out off the drawing thread (0.1.93)
SecureKeys.kindProblem                           // Option[String]: why kind is no better, where something stopped it (0.1.93)
```

A key is made the first time its name is sealed with. Names are 1 to 128 letters, digits, `.`, `-`, `_`, not
starting with `.`. A failure is a `SecureKeyException` saying why. Each call may wait on the system (the keystore after
the device wakes, a keyring's unlock prompt), so run it off the thread that draws (start the task; never `sync()` it
there).

| Platform | Where the key is | `kind` |
| --- | --- | --- |
| Web | a non-extractable `CryptoKey` in IndexedDB (`everyui-secure-keys`), never localStorage; `navigator.storage.persist()` asked once | Browser |
| Android | the Android keystore (`everyui-sk-<name>`), StrongBox where the device has one | Hardware where a real key is in secure hardware, else Os (below) |
| Linux desktop (JavaFX, Qt) | the Secret Service on the session bus (GNOME Keyring, KWallet, KeePassXC): a random key an item, sealed in the process | Os where it can keep a key, else Unavailable (below) |
| macOS desktop (JavaFX, Qt) | the Keychain: a random key a generic password item (**unverified**) | Os |
| Windows desktop (JavaFX, Qt) | a random key protected by DPAPI in the person's scope, kept in the app's files (**unverified**) | Os |
| Roku, Apple TV, iOS | none: every call fails | Unavailable |

- **Never plain by default.** Where no store is reachable (a Linux session with no Secret Service, as a bare i3 one,
  or `everyui-network` on a JVM with no UI layer), every call fails and `kind` is Unavailable. Only where the app sets
  `SecureKeys.allowPlain = true` does a desktop keep the key in a file of the app's own instead
  (`SecureKeys.directory`, by default `$XDG_DATA_HOME/<app>/secure-keys` and the like), protected by nothing but its
  permissions, and then `kind` is Plain. Decide it once for a device: a key kept plainly is not moved into a store that
  answers later.
- A locked keyring is unlocked through its own prompt; a prompt the person dismisses fails the call, saying so ("The
  person dismissed the keyring's prompt to …"), and only that call.
- **Linux: a Secret Service with nowhere to keep a key is no store (0.1.93).** `kind` is Os only where the service can
  keep a key: its default keyring is there and unlocked, or a prompt to unlock or make it can be shown. GNOME Keyring
  (the service whose owner also owns `org.gnome.keyring`) shows its prompts through gcr's prompter, so without
  `org.gnome.keyring.SystemPrompter` or `org.gnome.keyring.PrivatePrompter` owned or activatable on the bus (a headless
  or ssh session, a private `dbus-run-session`) a locked or missing keyring makes `kind` Unavailable, without a prompt
  being tried. Any other service (KWallet, KeePassXC) shows its own prompts, so `kind` takes it that one can be shown.
  Where `kind` could not know and a call then finds the prompt could not be shown (the Prompt call failed, GNOME
  Keyring closed it as dismissed within half a second, which is its prompter failing rather than a person, or it went
  five minutes unanswered) or the keyring could not be made, the call fails with "The keyring couldn't be unlocked or
  created in this session: …" and from then on, for the rest of the process, `kind` is Unavailable, `kindProblem` says
  the same, and every call is refused ("No key store is reachable here (the keyring couldn't be unlocked or created in
  this session: …)"), or with `SecureKeys.allowPlain` kept plainly (Plain), the call that found it out included.
- **macOS messages (0.1.93):** a Keychain failure keeps its OSStatus and says what the common ones mean: "The Keychain
  could not keep the key k (OSStatus -25308): the Keychain can't be used from this session (no signed-in desktop
  session)", which a process started over ssh gets; -25300 no such item, -25293 a refused password or access, -128 the
  person canceled, -25291 no keychain available, -25294, -25307, -25299, -34018 and -4 likewise.
- **Windows messages (0.1.93):** a DPAPI failure carries GetLastError's number (an HRESULT in hex) and the system's own
  text for it, and says which way it failed. A protect that fails for want of the account's master key (errors 2, 3, 5,
  1312, 0x8009000B, 0x8009000D, 0x80090345) says "DPAPI could not protect a key: the account's DPAPI keys aren't
  available in this session (no signed-in profile) (error …)": an OpenSSH logon by key has none, a signed-in session
  (console or ssh) does. Only an unprotect that fails as bytes of another account or machine do (13, and 0x8009000B,
  which may also be a session without the keys) says "protected by another account's, or another machine's, DPAPI keys".
- **Android `kind` (0.1.93)** is one answer for the process, from a real key, never from the device's declared
  features: KeyInfo's security level (from API 31: StrongBox, the trusted environment and unknown-but-secure are
  Hardware, software Os; `isInsideSecureHardware` before). The first time it is asked, the level of a key the app
  already keeps answers it, or where it keeps none, a probe key made exactly as a real key is (StrongBox first) under
  `everyui-sk-.probe`, which no name can collide with (a name never starts with `.`), and deleted again. A key made
  later that StrongBox refused, kept lower than the answer so far, lowers it from then on (logged); nothing raises it.
  A level that cannot be read is Os, a keystore that can make no key at all Unavailable, the reason logged and in
  `kindProblem`. `kindNow` waits for the probe off the main thread; `kind` waits for it too, but on the main thread at
  most two seconds, then answers Os for that call with `kindProblem` "not known yet" (just after the device wakes).
- `kindProblem` is None where nothing stopped `kind` being better; elsewhere it says why: the Linux keyring above, no
  store reachable on a desktop, the Android keystore's level unreadable or no key made, a page with no `crypto.subtle`
  or IndexedDB, and "this platform keeps none" on a Roku and an Apple TV.
- Inside Flatpak the Secret Service is reached only with `--talk-name=org.freedesktop.secrets`.

### Sealed store (`everyui.secure.SealedStore`, 0.1.92)

For what must never lie on the disk plain: an encrypted conversation's decrypted copy, each device's group state (a
megabyte or two for a large group). In the network module, every record sealed under a `SecureKeys` key before it is
written and opened as it is read.

```scala
import everyui.secure.SealedStore

val store = SealedStore("conversations", "conversations-key")   // the store's name, and the SecureKeys key it seals with
store.put(conversationId, bytes)       // Task[Unit]: complete once the record is durable
store.get(conversationId)              // Task[Option[Array[Byte]]]: None where there is none; fails where it does not open
store.delete(conversationId)           // Task[Unit]
store.ids                              // Task[List[String]]
store.clear()                          // Task[Unit]: the key is SecureKeys.forget's
```

- **Where:** a file a record under `<the app's data>/sealed/<store>/` on Android (the files kept out of backups), the
  JavaFX desktop (`~/.<app>/sealed`) and Qt (`$XDG_DATA_HOME/<app>/sealed`); IndexedDB in a browser (one database,
  "everyui-sealed", binary values, never localStorage). `SealedStore.directory` names another directory for the files.
  A Roku and an Apple television keep none: every call fails there.
- **Atomic:** a record is written to a temporary file beside it, synced, and renamed over the old one (the directory
  synced after); in a browser one transaction a call. A write cut short leaves the old record or the new one.
- **Ordered:** every call on a store takes its turn as it is called (not as its task is run) and runs after the one
  called before it, so a commit's new state is on the disk before the next message's, and a `get` reads what the
  `put`s called before it wrote. The write is made whether or not the task `put` returns is run. One process keeps a
  store.
- **Ids are opaque and kept plain** (as the files' names and the database's keys): a conversation's server id, never
  its title or who is in it. 1 to 128 of letters, digits, `.`, `-`, `_`, not starting with `.` (`SealedStore.valid`);
  anything else fails the call. Keep to one case: a Mac's or Windows' disk takes `Ab` and `ab` for one file. The id
  and store name are sealed with the record and checked as it opens, so a record moved to another id does not open.
- This is the seam a sealed collection in a future LightDB module would use (`sealedWith = Some(keyName)`); there is
  no such module yet.

## The size the app is drawn at (`everyui.theme.UiScale`)

`UiScale.factor` (a `Var[Double]`, 1 by default) draws the whole app larger or smaller, as a browser's zoom draws a
page: every component, not only its words. At 1.5 a 30 px row is 45 px on the screen with its 14 px words at 21, a
field still fits its line, and `ui.size` is the screen over 1.5, so whatever follows `ui.size` lays itself out again in
the room left, as it would for a smaller window. A change takes effect at once. It is a whole-UI scale because
EveryUI's components have fixed heights (rows, fields, buttons): larger words alone would be cut short in them.

```scala
import everyui.theme.UiScale
import everyui.kit.ScaleControl

UiScale.remembered()             // as the app starts: the size chosen last time on this device, kept from now on
UiScale.commands(Keymap.global)  // Primary with = or + (Shift or not), - and 0
settings.children += new ScaleControl(label = "Size")   // − / 100% / +
```

- It is kept between 0.5 and 3.0 (`UiScale.least`, `UiScale.most`): set outside, it is taken to the nearer end.
  `UiScale.chosen()` is the size chosen, and `UiScale()` the size drawn at: the size chosen times the device's text
  size, below.
- The device's text size draws the app larger too (`UiScale.system`, followed as it changes): Android's font size
  (with `fontScale` among the activity's `configChanges`, so a change does not make the activity again) and a
  browser's default text size over 16 px. The desktop, a Roku and an Apple TV say 1. It is the whole app that grows,
  so nothing laid out to its words is cut short, but never so far that the app has under 320 across to lay out in
  (`UiScale.narrowest`, WCAG's reflow width): a phone 390 across asked for text twice as large is drawn 390/320 as
  large. `UiScale.followsSystem` turns it off; it is off by default where a remote moves the focus, whose screens are
  made for a television's, and an app there turns it on itself.
- `larger()`, `smaller()` and `reset()` step the size chosen through `UiScale.steps` (a `SliderScale`, 0.8 to 2.0 by
  0.1 unless the app sets it) and back to 1. `percent()` says it as "130%".
- `remembered(space = "everyui", key = "scale")` is off until the app calls it (once, at start): it is
  `Stored.connect` over `factor`, so a size set before the read answers stands.
- `commands(keymap)` adds `ui.larger`, `ui.smaller` and `ui.defaultSize`, labelled in the current language
  (`Words.larger`, `smaller`, `defaultSize`), on Primary+= (and with Shift, and Primary++ either way), Primary+- and
  Primary+0. A browser's own zoom keys are then the app's.
- `ScaleControl` is one stop for the focus: Left and Right (mirrored right to left), - and + step it, Enter or OK goes
  back to 100%, and Up and Down move on. A click on − or + steps it and one on the percentage resets it; each end fades
  where the steps end. A screen reader hears it as a slider.
- It multiplies what the platform does already, never replaces it: the browser's zoom and device pixel ratio, the
  desktop's display scale, Android's density. `Platform.pixelRatio()` includes it.
- How each backend draws it: on the web the root's CSS `scale` (from its top left, laid out in the window over the
  factor), with a box on the screen and a pointer's place read back over it; on the desktop a `Scale` on the root
  pane; on Android the root's scale is the density times it; on a Roku the root group's scale, and on an Apple TV the
  root view's sublayer transform. A Roku and an Apple TV enlarge what they have drawn, so words above 1 are a little
  soft there; the others draw them afresh at the size.
- An app that lays itself out once from `ui.size()` (outside `:=`) keeps that layout until it is built again; bind to
  `ui.size` to follow the size as it changes. `demo=scale` shows words, rows, a field, buttons and menus at each size.

## The app at work (`everyui.app.AppBusy`)

`AppBusy.state` is a `Var[Option[Busy]]` the app sets while it works, so the person sees it from elsewhere: None
when idle, `Some(Busy())` when busy with no end in sight, `Some(Busy(Some(0.42), Some("deliver")))` when 42%
through something named. `progress` is 0 to 1 (held to it) and `label` any short name. DataWrangler's, from its
running workflows:

```scala
AppBusy.state := running().headOption.map(w => Busy(Some(running().map(_.progress).sum / running().size), Some(w.name)))
```

Each platform shows it its own way, and restores everything exactly once it is None again:

- **Web**: the tab's icon. A ring around the app's own icon (the page's `<link rel="icon">`, drawn smaller inside
  it) fills with the progress, or an arc turns round it. Browsers do not animate GIF, APNG or SVG icons in a tab, so
  the pictures are drawn on a canvas and put in the link as data URLs; each icon link gets its own address back when
  idle, and a page with none gets a link for the time it is busy. The spinner runs on a clock of its own at 8
  pictures a second, not the frame loop, in a worker so that a tab in the background keeps turning (a page's own
  timers are slowed there to once a second, then once a minute). A picture is drawn only when it changes: a
  progress, only when it moves by 1/60. The ring is the theme's accent, deepened to read on a light or dark tab
  strip. An icon from another origin without CORS cannot be drawn on, so there the ring is drawn alone. An SVG icon
  needs `width` and `height` on its `<svg>`, not only a `viewBox`: Chrome shows no icon at all for one without them
  (`<svg xmlns="http://www.w3.org/2000/svg" width="32" height="32" viewBox="0 0 32 32">`). The console says once
  (`[everyui] AppBusy …`) when the page's icon did not load, is from another origin that does not allow it, or is
  such an SVG, so a ring around nothing points at the markup.
- **Desktop**: the dock or taskbar entry, through `java.awt.Taskbar`, where the system has one for the whole app:
  macOS fills the dock icon and badges it "…" when there is no progress; Linux fills the launcher entry where
  libunity is installed and a Unity launcher reads it (Ubuntu's dock, KDE's task manager). Windows only has a
  window's taskbar button, which a JavaFX stage is not, so nothing shows. KDE on Wayland without libunity (this
  build's machine) reports no taskbar.
- **Android**: an ongoing, silent notification with a progress bar (a moving one where there is none), titled with
  the label or else the app's name, which opens the app when tapped and goes when idle. It has a channel of its own
  (`everyui.busy`, "In progress", low importance). The app's manifest must declare
  `<uses-permission android:name="android.permission.POST_NOTIFICATIONS" />`, and on Android 13 and later the person
  must allow it: `AppBusy.permit()` asks (a `Task[Boolean]`), best when they start something long;
  `AppBusy.permitted` says whether it may. An Android TV shows nothing (there, `supported` is false).
- **Roku, Apple TV**: nothing; `AppBusy.supported` is false.

`AppBusy.inTitle @= true` (off by default) also puts it before the title, "(42% deliver) Dashboard", "(…) Dashboard",
on the web's tab and the desktop's window, and takes it off again when idle; a title the app sets while busy takes it
at the next change. Where a platform shows nothing else (the desktop on Windows or most of Linux) this is the only
sign.

`AppBusy.stillAfter @= Some(3.0)` (None by default) keeps a long stage from looking stalled on the web: once a
progress has not moved for that many seconds, a small arc goes round its ring (pale over the fill, a faint accent
over the rest) until it moves again. Elsewhere the platform's own bar shows the progress, and nothing changes.

`demo=busy` in the example app goes round idle, busy, and "deliver" from 0 to 100% (`title=1` for the title,
`spin=<seconds>` to hold the spinner, `still=<seconds>` for `stillAfter`, with the progress held at 60% to show it).

## Asking before the app is left (`Platform.leaveGuard`)

An app asks before its page or window goes while any of its guards answers true. `Platform.leaveGuard(() => Boolean)`
adds a guard, asked each time the app is about to be left, and `Platform.leaveGuardWhile(flag)` one that is a
`Val[Boolean]`; each returns what removes it. Voidcraft's, guarded while signed in, and later only while there is
something to lose:

```scala
private var unguard: () => Unit = () => ()
session.attach {
  case Some(_) => unguard = Platform.leaveGuard(() => true)
  case None => unguard(); unguard = () => ()
}
// or narrower:
Platform.leaveGuard(() => editors.exists(_.dirty()) || agent.working())
Platform.leaveGuardWhile(unsaved)   // a Var[Boolean]
```

- **Web**: the browser's own "Leave site?" as the tab is closed, the page reloaded, or another address typed or
  followed (`Platform.navigate` included). Browsers show their own words, never the app's, and ask only once the
  person has clicked or typed on the page; before that the page goes without asking. A move within the app
  (`Platform.pushPath`, the history's back and forward) unloads nothing and is never asked. The `beforeunload`
  listener stands only while a guard might answer true (any `leaveGuard`, or a `leaveGuardWhile` flag that is set),
  since a page with one may be kept out of the browser's back and forward cache: prefer `leaveGuardWhile` for a guard
  that is usually false.
- **Desktop**: closing the window (its ×, the system's keys, the taskbar) asks with EveryUI's own dialog, "Leave the
  app?", Stay or Leave, opening on Stay. Stay keeps the window. Leave closes it as the close would have: the request
  is made again for the window's own handlers, so an app's `setOnCloseRequest` (asking its tabs with
  `TabGroups.closeAllTabs`, say) hears it once, after Leave, and may still keep the window. `Desktop.launch` guards its
  window; another the app opens is guarded with `WindowLeave.watch(stage)`. `Platform.quit()`, and a window the app
  closes itself, are not asked.
- **Android**: Back from the first screen (one nothing in the app takes) asks the same question; Leave sends the app
  to the background, as Back there does from Android 12 (before 12, unguarded, Back finishes the activity). Home and
  the recent apps leave without asking, as Android gives an app no say there. With no guard answering true, Back is
  as it was.
- **Roku, Apple TV**: nothing is asked; the guards are kept nowhere.

The dialog's words are EveryUI's (`Words.leaveTitle`, `leaveMessage`, `leave`, `stay`, in its eleven languages);
`Words.add` rewords them. A guard that throws answers false, so the app can always be left. `demo=leave` in the
example app tries it: `guard=on` or `guard=off`, F and C to set and clear a flag's guard, G to add a guard, R to remove
them, P to move within the app.

## Quality on a slow device (`everyui.perf`)

`Quality.level` (a `Val[QualityLevel]`: `Full`, `Reduced`, `Minimal`) is how much the app draws and moves. The app
gives it the level kept for the device at launch, and from then on the session is measured and steps itself down a
level where it stays slow; it never steps back up within the session, and EveryUI keeps nothing of it. Where the level
is kept, and when it changes from one launch to the next, is the app's (NaboTV's server, from the summaries it is
sent, with the person's own choice folded in).

```scala
import everyui.perf.{Perf, Quality, QualityLevel}

Quality.start(stored)                                  // the device's level (None: its own); measuring starts here
Perf.summaries.attach(s => Api.perfSession(s))         // how this run is going, now and then and as it goes away
follow(Quality.level, (l: QualityLevel) => particles.visible @= l == QualityLevel.Full)   // the app's own parts
```

- `start(None)`, where nothing is kept for the device yet, runs at the device's own level (`Quality.suggested`): Reduced
  on a slow one, Full on any other. A device is slow (`Quality.slow`) where it says so of itself at launch
  (`DeviceHint.lowPower`: a TV's browser engine of 2018 or before, Chromium 67 or older, `TvEngine`: webOS 3.5 and 4,
  Tizen 3 and 4), where Android calls it a low-memory device (`isLowRamDevice`), or where it has 1.5 GB of memory or
  less (Android's `totalMem`, the web's `navigator.deviceMemory`). A Roku says nothing that is taken to: it runs at Full
  unless the app gives another. An app with its own level for the device (its server's) gives it, and that wins.
- `start` may be called again (the server's answer come in after launch): the level given changes, but never back above
  what the session has stepped down to, and the session goes on, with the same `sessionId` and what it has measured
  (`perf: session … goes on, given Reduced, at Reduced` in the log). One run is one session. Nothing is measured, at
  no cost, until it is first called.
- An app's own costly parts read `Quality.level` as it changes, or `Quality.reduced` and `Quality.minimal` where they
  are built once. `Full` changes nothing in EveryUI's parts and costs nothing per frame; what they read is a plain field,
  set as the level changes.

What EveryUI's own parts do:

| | Reduced | Minimal |
|---|---|---|
| animations (`to … in`, fades, slides, a screen's treatment blending; not `sleep`) | half as long | a quarter |
| a ScrollContainer's glides (`glideTo`, `reveal`), a fling | half as long | at once |
| a box's `shadow` and `blur` | none; a blurred box drawn darker in its place (`blurDarkens`) | as Reduced |
| a pane of frosted glass (`backdropBlur`) | nothing behind blurred; its fill made at least `frostedFill` opaque (0.9) | as Reduced |
| a text's `textShadow`, `motion` run by the platform | as at Full | none |
| pictures | Android's downloads in 16 bits a pixel where they have no transparency, its picture cache and the pictures kept out of sight (`ImageBudget`) at half; never decoded smaller than drawn | the cache and those kept at a quarter |
| built beyond what shows | a ScrollContainer's slack a quarter of a viewport each way (half at Full); a VirtualList's `overscan` halved; a LazyColumn's `ahead` a quarter of a view (half at Full), a LazyRail's one card (two) | a tenth; one row; a tenth; one card |

What was drawn before a change is drawn again: what is on the screen at once, and what was made before and put on the
screen later as it goes on. A level that lowers mid-session takes effect where the app's own parts follow `level`.
The web decodes its pictures as the browser does, at every level.

Where a blur is not drawn, a picture behind words is drawn `Quality.blurDarkens` (0.35) darker in its place: the look
of a blurred backdrop, quiet under the words over it, kept for one pass of its colours (the web's `brightness` filter,
`-webkit-filter` before Chromium 53; Android's colour filter on a picture; JavaFX's ColorAdjust) rather than a blur's
many. Nothing is asked of a server: a picture's effects are drawn on the device. `Platform.blurs()` says whether blur
is drawn now, so an app that fakes a blur where there is none (a tiny copy of the picture, stretched) does it below
Full too. What each platform drops:

| | web | Android | desktop | Roku | Apple TV |
|---|---|---|---|---|---|
| `blur` | darkened in its place | darkened (a picture), else none | darkened | never drawn | none |
| `backdropBlur` | a fill nearly solid | never drawn; the fill as on the web | the same | the same | the same |
| `shadow`, `shadows` | none | none (no elevation) | none | never drawn | none |
| animations, glides | shorter, or at once | shorter, or at once | the same | the same | the same |
| `motion` (spinners, breathing) at Minimal | still | still | still | still | still |
| pictures kept out of sight | half the budget | the cache at half | none kept | none kept | none kept |

A spinner at Minimal is drawn standing (its glyph, unmoved): what it says is unchanged, and a TV's GPU draws nothing
each frame for it.

What is measured (`Perf`), counted into buckets as it comes, never logged per event:

- **key to response**: from a key pressed to the start of the frame after the one that drew its handling, which is when
  that one was on the screen (`keyLatency`);
- **the app's update** in each frame (`ScreenManager`'s update and layout; on a Roku this is the BrightScript work), and
  the time from **frame to frame**, with the share **dropped**: a frame that missed at least one vsync of the display's
  own refresh, come one and a half refresh periods or more after the one before by the loop's own signal (Android's
  Choreographer, the web's animation frames, a Roku's render Timer), the refresh being the platform's where it says
  (`Platform.refreshRate`: Android's display, the web's animation frames, a Roku's video mode where it names a rate),
  else 40 ms, clear of a 30 Hz display's 33 (`QualityPolicy.dropMs`); a Roku TV drawing at 30 is not dropping its
  every frame. The same line counts the drops of the step down;
- **what went wrong**: errors nothing caught (a frame that failed; a thread's uncaught exception on the desktop and
  Android, the window's `error` and `unhandledrejection` on the web; on a Roku what RtGuard reports, its execution
  timeouts and stack overflows among them), and stalls: a change of screen not done in `ScreenManager.stallSeconds`, or
  a turn a Roku cut off. A run with either is judged no longer from then on (`quality: no longer judged in this run,
  which had 1 error`): its frames are of whatever was left on the screen, not of how the device copes;
- **the platform's frames** where it times them: Android's FrameMetrics (`Platform.frameTimings`, which now takes more
  than one listener). The web's frames are its `requestAnimationFrame`s;
- **memory**: a Roku's general memory level (`roDeviceInfo.GetGeneralMemoryLevel`: normal, low, critical) and the share
  of its limit in use (`roAppMemoryMonitor.GetMemoryLimitPercent`); Android's low-memory state and heap; Chrome's
  script heap. Read once a window, not per frame;
- **the device** at launch (`Perf.device`, a `DeviceHint`): a Roku's model number, kind (TV or STB) and name, its
  graphics platform and the memory the channel may use; Android's model, OpenGL ES version, RAM, memory class, cores and
  `isLowRamDevice`; the web's `navigator.deviceMemory` and `hardwareConcurrency`; the desktop's system, heap and
  cores. A call the box does not have is passed over.

They are read out a window at a time (`QualityPolicy.windowSeconds`, a minute): each to `Perf.windows`, a `PerfWindow`
whose `line` is the diagnostic one (`60s keys 12 p50/p95 140/420ms update p95 38ms frame p95 66ms drop 12% of 840 mem
normal 41% at Full`), and `Perf.current()` is the window under way, for an overlay. `perf=1` at launch logs each window.

The session so far goes to `Perf.summaries` every `summarySeconds` (five minutes) and as the app goes away, so a run
ended without warning has still said how it went; `Perf.session()` asks for it at any time. A `PerfSession` has plain
fields only, for `given RW[PerfSession] = RW.gen`, on the Roku too; whatever was not measured is None, never 0, and
nothing is sent before anything is measured:

```scala
case class PerfSession(sessionId: String,                 // the same from launch to exit: each summary an update
                       at: Long,                          // ms since 1970
                       sessionSeconds: Option[Int],
                       keyLatencyMsP50: Option[Int], keyLatencyMsP95: Option[Int],
                       frameDropPct: Option[Int],
                       memoryLevel: Option[String],       // "normal", "low", "critical"
                       evidence: Option[String],          // a line for people: windows, slow ones, the step, the device
                       keys: Option[Int], frames: Option[Int],
                       updateMsP95: Option[Int], frameMsP95: Option[Int], memoryUsedPct: Option[Int],
                       platform: Option[String], model: Option[String], graphicsPlatform: Option[String],
                       ramMb: Option[Int],
                       levelGiven: Option[String], levelRun: Option[String], steppedDown: Option[Boolean],
                       errors: Option[Int],               // errors nothing caught in the run
                       stalled: Option[Boolean])          // a change of screen that never finished, a turn cut off
```

The step down (`QualityPolicy`, every threshold in one place, `Quality.policy` to change them; placeholders that agree
with NaboTV's server until a slow device's numbers set them): a window calls for Reduced at a 95th percentile key time
of 300 ms (over at least 3 keys), 8% of its frames dropped (over at least 30), or memory low, and for Minimal at 600 ms,
20%, or memory critical. Three windows in a row each calling for less than the session runs at step it down one level,
logged in one line with the window and the device (`quality: stepped down Full -> Reduced at 184s: key p95 420ms >= 300
(3 windows) | …`); one bad minute does not. `steps = false` measures without stepping.

`demo=quality` shows the level, the window under way and the device, a button for each level, and shadowed cards, a
glide, a turning square and a blurred one that each level draws differently (`window=5`, `slow=2` to step down soon,
`level=Reduced` to start there, `tiles=<n>` for work to feel on a slow or throttled device).

### Frames and memory in the log (`FrameLog`)

Launched with `perf=1` (`?perf=1`, `--perf=1`, `--es perf 1`, a Roku's launch parameter; on webOS, `webosLaunch
perf=1`), or with `FrameLog.start()` from the app (a hidden switch), every platform says two lines every ten seconds of
frames, the first as NaboTV's FrameWatch writes it:

```
[ui] frames: 4/212 slow (2%) worst 84.3ms = build 40.1ms + raster 44.2ms screen 1920x1080.0, 9 dropped (4%) at 25ms
[ui] memory: heap 41.2 of 1432 MB (3%), 1830 nodes, 412 components, pictures 18.4 MB in 23, 4 kept out of sight 6.3 MB
```

- **frames**: the screen manager's own loop (the web's `requestAnimationFrame`s, Android's Choreographer, a Roku's
  render Timer), each timed from the start of the one before: slow at `FrameLog.slowMs` (32) or more, the worst with
  the app's own update in it ("build", the screen manager's update and layout) and the rest ("raster": the platform
  drawing it, and whatever else held the thread), the screen in pixels at its ratio, and the frames dropped, a vsync
  or more late by the display's refresh (`QualityPolicy.dropMs`, as `Perf` counts them). A gap of five seconds or more
  is the app away, not a frame. A window in which nothing moved (no frames: they run on demand) says nothing.
- **memory**: the platform's (`Platform.memoryNote`): the web's script heap and its limit from `performance.memory`
  where the engine has it (Chrome's, from long before Chromium 38; rounded to coarse steps unless Chrome is started
  with `--enable-precise-memory-info`) and the page's elements; the desktop's and Android's heap; a Roku's share of
  its limit; then the components made and not yet disposed of (`Component.liveNow`) and the pictures drawn and kept
  out of sight (`ImageBudget`), counted at 4 bytes a pixel.

Off, it costs a test of a flag a frame. `FrameLog.framesLine()` and `memoryLine()` are the lines at any moment, for an
overlay or a report of the app's own. While it is on, a picture with more than twice the pixels it is drawn at is said
(`ImageBudget`). `demo=railperf rails=8 n=30 posters=1 perf=1` is a TV's Home of 240 poster cards to read it over
(`blur=30` a blurred picture behind it, `level=Reduced` at that level, `posters=drawn` posters at the size they are
drawn on a 1080p TV, 240 by 360, as an app asks its own, where `posters=1` stretches a logo to each card).

### Debug logging (`everyui.debug.Debug`)

What an app costs, logged on every platform when asked: its frames, its memory, its threads, what wakes it and its
network, each a category on or off of its own. Off, as it is by default, it adds nothing anywhere: no listener, no
timer, no allocation (`DebugSpec` measures the hooks EveryUI calls on every frame, change and post at 0 bytes over
200,000 calls each, and a run of changes and posts allocating the same off as it did before it was ever on).

**Turning it on.** Any of:

- the environment, `EVERYUI_DEBUG=perf,memory,threads,events,network,summary` (or `all`), or the system property
  `everyui.debug` (the desktop, Qt);
- a launch argument: `--debug=perf,memory` (the desktop, Qt), `?debug=perf` (the web), `--es debug perf,memory`
  (Android), a Roku's or an Apple TV's launch parameter `debug` (brs-engine: `-k debug=all`);
- on the web, `localStorage["everyui.debug"] = "perf,memory"`, read at launch;
- at runtime, `Debug.enable(DebugCategory.Perf)`, `Debug.enable("perf,memory")` (or `Debug.enableNamed`, the same),
  `Debug.disable(...)` (none named: every one), or `Debug.enabled @= Set(...)`.

`--idleAudit=1`, `--es idleAudit 1` and `EVERYUI_IDLE_AUDIT=1` (the idle audit's) are `idle`: events, memory, threads
and summary. Options go in the same list (`EVERYUI_DEBUG=perf,every=10,slowMs=30`) or as launch arguments of their own:
`every` (`--debugEvery`, `--idleEvery`: the reports' period, 5 seconds), `slowMs` (`--debugSlowMs`: a slow frame, 50
ms; 0 says every frame) and `largeKb` (`--debugLargeKb`: a large allocation, 512 KB). `Debug.every`, `slowMs` and
`largeBytes` are the same at runtime.

**What it says.** Each line goes to the platform's log (stderr, logcat, the browser's console) as `[debug <category>]
<reason> | <owner> | <fields>`, and to `Debug.lines`. The owner is what the line is about: a component's path from the
showing screen (`HomeScreen > Transcript#1 > Column#0 > Spinner`: each by its class, with its label where its kind has
one, `Button(Save)`, else its place among its parent's children; `ui > …` for what is in no screen, `(detached) > …`
for what is in no container), an address for the network, nothing for a line about the whole app.

| Category | Lines | What they say |
|---|---|---|
| `perf` | `slow frame`, `frames` | A frame `slowMs` or longer: its time, the app's update, the layout passes in it, the words fitted and sizes read (`measure`, which may be inside the layout), the rest the platform's (`draw`), the containers placed and the slowest, and what asked for it: the component whose children changed, the place on the stack a property was set from, a hold, a task, the screen that needs frames. A collection that ran while it did is said with it (`gc=1 in 2836.4ms`: it stopped the thread that draws, so that much of the frame was the collector's). Each window: frames, fps, slow frames, the worst, the averages, the frames a collection held and for how long (`gc=2 frames, 61.0ms`) and the causes counted. |
| `memory` | `heap`, `components`, `handlers`, `undisposed`, `large …` | The heap (`heap` line: `used`, `committed`, `afterGc`, `cap`, then `gc`, `longest`, `gcTotal`; the figures under **The heap's figures** below), the collections in the window, their time and the longest one (`gc=3 in 41.2ms longest=25.6ms`: the JVM's collections that stopped it, ART's, Scala Native's Immix and Commix; the web's `performance.memory` where Chrome has it, no collections; a Roku's share of its limit) and those since the start (`gcTotal=17 in 812.3ms`, so a window with none, `gc=0`, still says the collector has run), and on Qt the collector (`commix on 4 threads`), the RSS, what the system has swapped out and the page faults so far that read from disk (a long collection with the faults climbing was the swap's: the collector reading back pages the system put out); the components alive, made and disposed of in the window, the kinds alive the most (counted from when memory was turned on), the pictures held; on Qt the nodes with handlers. As they come: each component taken out of its container and neither disposed of nor put back by the end of its turn (a leak suspect), with the path it was taken from; each picture decoded at `largeKb` or more, with the view that holds it; each request or response body and socket frame that large; each file's bytes handed to `Files.source`, `save` or `download`; and an app's own through `Debug.large(kind, bytes, owner, reason)`. |
| `threads` | `threads` | How many, each pool by its name with how many and what it is for (`rapid-* x8 (rapid's task pool)`, `spice-curl`, `everyui-work`, `Thread (pooled) x8 (Qt's raster painting pool)`, `RenderThread`), those started and ended since the window before, and the busiest by CPU and switches. The JVM's by their whole names, the native ones from /proc; the web, a Roku and an Apple TV say once that they have none to tell. |
| `events` | `wakeups`, `frame loop`, `frame loop woken`, `timers asked`, `calls posted`, `platform loop`, `motion …`, `at rest`, `resting`, `rest`, `woke` | Wakeups a second (the frame loop woken from idle, timers asked, calls posted) and where each came from; the loop's state (running or idle, holds, frames owed, whether it wants the next); the platform's own loop where it can say (Qt's events by what each was for, a paint by its node with its pixels; Android's main-thread messages by who sent them, and each motion's view in sight or not); each motion started and stopped, and each running that cannot be seen (hidden, outside a box that clips it, outside the window, or in no container), with why. Each subtree at rest (`at rest`, `resting`: a tab not in front, the window away) with the writes, reads and layouts asked of it in the window, and each going to rest (`rest`) and waking (`woke`), with what it caught up ([Out of sight](#out-of-sight-what-rests-componentisactive-everyuicomponentactivity)). |
| `network` | `request`, `socket open`, `socket closed`, `socket frames` | Through EveryUI's network module (`Network.http`, `Network.webSocket` and the durable sockets over it): each request with its method, address (its query left off), status, ms and bytes sent and heard; each socket opening (with how long it took) and closing; each window, a socket's frames sent and heard, their bytes and the largest. A log's own endpoint (`Network.unobserved`, `RemoteLog`'s) is passed over. |
| `summary` | `summary` | Every `every` seconds: fps, frames, wakeups a second (with events on), the heap, the components alive, the threads. |

A sample, the example app on the Qt backend (Scala Native, offscreen) with `--debug=all`:

```
[ui] [debug memory] large picture | ui > Header#2 > ImageView#1 | bytes=956.7 KB why=decoded 942x260 from file:///…/logo.png
[ui] [debug perf] slow frame | AnimationExample | ms=63.6 update=0.9 layout=0.0 measure=0.0 draw=62.7 placed=0 cause=wake from everyui.component.feature.DerivedPosition.set < …
[ui] [debug memory] heap | used=? committed=17.1 MB afterGc=6.3 MB cap=512.0 MB gc=0 in 0.0ms longest=0.0ms gcTotal=2 in 9.8ms platform=commix on 4 threads, rss …
[ui] [debug summary] summary | fps=40.7 frames=163 wakeups=2.5/s heap=17.1/512.0 MB committed components=44 threads=9
[ui] [debug events] platform loop | events=36.6/s paint box #1 1920x1080 (48.51 Mpx/s)
[ui] [debug memory] handlers | nodes=pointers 1, events 0, numbered 0, selections 0, timers waiting 1, frame callbacks 1
[ui] [debug threads] threads | count=9 pools=Thread (pooled) x8 (Qt's raster painting pool), main (everyui-qt) x1 (the program's main thread) busiest=…
```

**The heap's figures.** The `heap` line says, in MB, and `everyui.render.DebugProbe.heap()` returns as a
`DebugHeap` (bytes, -1 where the platform says nothing of one; `DebugProbe.collections()` and `collectedMs()` are the
collections and their ms since the start):

| Figure | What it is | Where it is known |
|---|---|---|
| `used` | In use now: alive, and garbage not yet collected. | The JVM (`totalMemory - freeMemory`), ART, the web's `performance.memory`. Scala Native's Immix, Commix and Boehm keep no such figure: `?` (-1); with no collector (`GC.none`) every byte allocated. |
| `committed` | The heap taken from the system so far. Not what is alive: Scala Native's heap grows as collections take long or leave it more than half full, and never gives back. | Everywhere but a Roku and an Apple TV (the web's `totalJSHeapSize`). |
| `afterGc` | What the last collection left in use: the figure that says what an app holds. A leak climbs in it from collection to collection while `committed` sits at the cap. | The JVM (its heap's pools after the collector that ran last, `GcInfo.getMemoryUsageAfterGc`; a young collection counts the old generation as it was); Scala Native's Commix (the blocks its sweep did not free less the free lines of those it recycled: to the collector's 256-byte line, so a little over the bytes alive; read during a collection, the figure read last). Not under Immix (its counts are taken from as the program allocates), Boehm or none, on ART, the web, a Roku or an Apple TV, and not before the first collection: the line leaves it out. |
| `cap` | The most the heap may grow to (`-Xmx`, `GC_MAXIMUM_HEAP_SIZE`, the web's limit). | Where the platform says it. |
| `gc`, `longest` | The window's collections, their time and the longest. | Where the platform counts its collections (above). |
| `gcTotal` | The collections since the start and their time. | The same. |

Commix's `afterGc` comes from the collector's own structures, which Scala Native's API does not show: sbt-everyui's
`EveryUIQtPlugin` compiles everyui-qt's `everyui-qt-gc/everyui_gc.c` against the headers and with the collector's
defines of the very nativelib the app links (`everyuiQtGcProbe`, a class path directory a link reads), so an app that
links the Qt backend without the plugin does not link. Before 0.1.79 a Qt app's `used` was the heap committed.

Where a stack can be read (the JVM, Scala Native, Scala.js) a cause is the first frames that are the app's or
EveryUI's components'; a shrunk Android build's are R8's (`cq0.a(:12)`), retraced with that build's mapping, and a
web release's the optimiser's. A Roku and an Apple TV have no stack to read, and name what asked by kind alone.

**Forwarding it, and a Settings switch.** `Debug.lines` is a `Channel[DebugLine]`, heard on the thread that draws, each
with its `category`, `reason`, `owner`, `fields` and `at`. Send it on with the app's own log forwarding, and turn
the platform's log off where the app's own log is enough (`Debug.toLog = false`):

```scala
import everyui.debug.{Debug, DebugCategory, DebugLine}

// to the app's server through its own log forwarding (RemoteLog keeps to `perMinute` lines; an app's ClientLog the same way)
val log = new RemoteLog("/api/client/log").install()
Debug.lines.attach { (l: DebugLine) =>
  log.info("debug " + Debug.nameOf(l.category) + " " + l.text)
}

// a Settings switch, kept across launches
val debugging = Var(Platform.setting("debug") == "1")
debugging.attach { on =>
  Platform.saveSetting("debug", if (on) "1" else "")
  if (on) Debug.enable(DebugCategory.Perf, DebugCategory.Memory, DebugCategory.Summary) else Debug.disable()
}
if (debugging()) Debug.enable(DebugCategory.Perf, DebugCategory.Memory, DebugCategory.Summary)
val toggle = new Switch("Debug logging", debugging)
```

`Debug.report()` says every category's window at once (a "send a report" button), and `Debug.owner(c)` is a
component's path as the lines name it. Every line is said while its category is on; keep `every` at a few seconds
and `slowMs` above the display's frame on a slow device, where every frame of an animation may be slow. Turning
memory on counts components by kind from then on (`Component.countKinds`), and off again it stops where it did not
count them already.

## Relative URLs and the origin

`Network.http` and `Network.webSocket` take relative URLs and resolve them against `Network.origin`:

- a URL with a scheme (`https://…`) is used as it is;
- `//host/path` takes the origin's scheme;
- `/path` goes on the origin;
- any other path (`api/x`) goes under the origin's root, never under the current page's path;
- for a socket, `http` becomes `ws` and `https` becomes `wss`.

`Network.origin` is `""` by default, which means the platform's own. On the web that is the page's origin. Elsewhere
there is none, and a relative URL throws. An app off the web sets it once at start:

```scala
Network.origin = Platform.origin()     // "https://example.com"
```

`Platform.origin()` is the page's origin on the web. On every other platform it is the setting `"everyui.origin"`,
which the app saves with `Platform.saveSetting("everyui.origin", url)` or its build ships, and `""` without one.

On the web, a request to the page's own origin carries its cookies; one to another origin carries none unless the
call asks, `HttpCall(..., credentials = true)`, and that server must then answer with the page's origin in
`Access-Control-Allow-Origin` (not `*`) and `Access-Control-Allow-Credentials: true`. Elsewhere there is no browser
and `credentials` means nothing.

**Who the app says it is (`everyui.network.UserAgent`, 0.1.80).** Every request and socket of `Network` (and
`NetworkBackend`) goes with EveryUI's User-Agent, `<App>/<version> EveryUI/<version> (<system>)`, in place of the
client's own: `Voidcraft/1.4.0 EveryUI/0.1.80 (Linux; Qt 6.12.0)`, where before the JVM's said `Java-http-client/25`,
Qt's libcurl nothing and Android's OkHttp `okhttp/<version>`, which is all a server listing its sessions could show. A
request with a User-Agent of its own keeps it.

```scala
UserAgent.name("Voidcraft", "1.4.0")   // once, as the app starts (before its first request)
UserAgent.set("Voidcraft-Desktop/1.4.0 (+https://voidcraft.ai)")   // or a whole agent of the app's own; "" for EveryUI's again
```

- **The app**: where it names none, the launch's title and build (`--build=`) on the desktops, and on Android its
  label and its version's name.
- **EveryUI's release**: `EveryUIRelease.version` (EveryUIReleaseSpec holds it to the build's version).
- **The system**: `Linux; Qt 6.12.0` on Qt, `Linux; JavaFX 25.0.1` on the JavaFX desktop, `Android 14; Pixel 8` on
  Android.
- **Where**: Qt's libcurl (both ways), the JVM's client (the JavaFX desktop and Qt's JVM edition) and Android's
  OkHttp, each for its requests and its sockets (spice from 1.10.22 opens a socket with the headers it is given, on the
  JDK and on OkHttp alike; checks' AgentAndroidCheck reads Android's off a server of its own). A browser always sends
  its own (the page cannot set it), and a Roku's and an Apple TV's are theirs.

## Uploads: multipart forms (`everyui.network`)

`HttpCall.multipart(url, parts)` is a multipart/form-data POST, as a browser sends a form: fields of text and files.
A `FormPart` is `FormPart.text(name, value)`, `FormPart.json(name, value)` (a field of compact JSON, through fabric's
`RW`), or `FormPart.file(name, fileName, bytes, contentType)` (`application/octet-stream` when not given). A file the
person picked (`Files.pick`) is a part through `HttpFiles.part(name, picked)`, with its name and type as picked and
its bytes read; a message's attachment through `HttpFiles.attached(name, attachment)`. Both answer rapid Tasks, as
`Network.http` does:

```scala
import everyui.network.{FormPart, HttpCall, HttpFiles, Network}
import fabric.rw.*

Files.pick(List("image/*"), multiple = false).map(_.headOption.foreach { picked =>
  HttpFiles.part("image", picked).flatMap { image =>
    Network.http(HttpCall.multipart("/user/profile/picture/upload", List(FormPart.json("auth", auth), image)))
  }.map(r => if (r.ok) shown(r.body) else failed(r.status)).start()
}).start()

Network.http(HttpCall.multipart("/feedback", List(
  FormPart.json("auth", auth), FormPart.json("text", words),
  FormPart.file("screenshot", "screenshot.png", png, "image/png"))))
```

Fields go with no type of their own, as a form's inputs do (a server reads a JSON field from its text). A name or a
file name keeps its UTF-8, with `"`, CR and LF escaped as `%22`, `%0D` and `%0A`, as browsers write them. The call's
own headers go with it (an `Authorization`, say), but not a Content-Type: the body's names its boundary.

- **Web**: the browser writes the form: a `FormData` of the parts, each file a `Blob` of its bytes and type, sent
  with `fetch`. Another origin must allow the page (CORS: `Access-Control-Allow-Origin`); a multipart POST needs no
  preflight unless the call adds headers of its own. `credentials` and `timeout` are honoured as on any call.
- **Desktop, Android**: EveryUI writes the body (`Multipart.encode`, under a boundary of its own) and sends it through
  Spice's client.
- **Roku, Apple TV**: the same body, sent as bytes: the Roku's worker posts it from a file in `tmp:`, since a string
  would stop at the first NUL; the Apple TV's `URLSession` takes the bytes as they are.

## Downloads: a response's bytes, saved (`everyui.network`)

`HttpCall(..., binary = true)` reads the response's bytes as they came: `HttpResult.bytes` is `Some(bytes)` (None on a
call that did not ask), and `body` is the same read as UTF-8, for an error's text. `result.mime` is the Content-Type's
type ("image/png"), `result.contentType` the header whole, `result.fileName` the name its Content-Disposition gives
(`filename*=UTF-8''…` first, then `filename`, any path dropped), and `result.header(name)` any header, whatever its
case. `bodyBytes = Some(bytes)` sends a body of bytes, of `contentType`, in place of `body`.

`HttpFiles.save(call, name = None, mime = None)` makes the call for its bytes and saves them as `Files.save` does,
answering a `Task[SaveResult]`:

```scala
import everyui.network.{HttpCall, HttpFiles}

val export = HttpCall("POST", "/entity/download-export", body = Some(JsonFormatter.Compact(request.json)))
HttpFiles.save(export).map {                          // named as the server names it
  case SaveResult.Saved(name) => Toast.show("Saved " + name.getOrElse(entry.fileName))
  case SaveResult.Cancelled => ()
  case SaveResult.SaveFailed(why) => Toast.show("Not saved: " + why)   // "HTTP 403: …" for a refusal
}.start()
HttpFiles.save(export, Some(entry.fileName))          // the picker first, then the request
```

With a `name`, the save picker opens first, from the click (a browser opens it only for one), and the request is made
once the person has chosen where (`Files.saveLater(name, mime)(bytes)`, which any bytes made later can use); closing
the picker makes no request. Without one, the request is made first and the file named by the server (else by the
URL's last segment); a browser then opens its picker only while the click is recent (about five seconds in Chromium)
and downloads the file otherwise. A status that is not a success saves nothing and answers `SaveFailed("HTTP <status>:
<what it said>")`. `HttpFiles.fetched(call)` is the call alone: the bytes and the result, or why there are none.

- **Web**: the response read as an ArrayBuffer (Spice 1.10.9's client, which reads every response as
  bytes and a text one as its charset says). Another origin must allow the page (CORS) and expose the name,
  `Access-Control-Expose-Headers: Content-Disposition`, or `fileName` is None there.
- **Desktop, Android**: Spice's client; the file is written off the drawing thread.
- **Roku**: the worker takes the answer into a file in `tmp:` (a string would stop at the first NUL) and hands it back
  whole, as hex, so `bytes` are exact, but an `Array[Byte]` on a Roku is an array of numbers: keep it to small files.
  There is nowhere to save, so `HttpFiles.save` answers `SaveFailed` without a request.
- **Apple TV**: `URLSession`'s data, whole; nowhere to save either.

## An installable web app

An EveryUI web app can be installed from the browser, to run in a window of its own like any other app. It is opt-in,
and done by the app's build: `everyui.sbt.WebApp` (plain Scala and fabric's JSON, in this repository's
`sbt-support/`) writes a web app manifest and a small service worker next to the bundle and links them from its
`index.html`.

It comes with the `sbt-everyui` plugin ([Web builds](#web-builds-javascript-webassembly-or-both)). Call it once the
bundle is written, with the version `writeTo` answers:

```scala
import everyui.sbt.{WebApp, WebAppIcon, WebAppManifest}

webBundle := Def.uncached {
  val out = baseDirectory.value / "out"
  IO.delete(out)
  val version = everyuiWebScripts.value.writeTo(out, baseDirectory.value / "index.html")
  // ... fonts
  IO.copyDirectory(baseDirectory.value / "icons", out / "icons")
  WebApp.write(out, WebAppManifest("Voidcraft", shortName = "Voidcraft", description = "Code browser",
    themeColor = "#121212", backgroundColor = "#121212",
    icons = Seq(
      WebAppIcon("icons/icon-192.png", "192x192"),
      WebAppIcon("icons/icon-512.png", "512x512"),
      WebAppIcon("icons/maskable-512.png", "512x512", "maskable"))), version)
  out
}
```

It writes `manifest.webmanifest` (`display: standalone`, so the app opens in its own window), `sw.js` and `webapp.js`
(which registers the worker from a file, so a Content-Security-Policy of `script-src 'self'` allows it), and adds to
the page's head the manifest link, the theme colour and an Apple touch icon (the largest `any` icon). `version` names
the worker's cache, so a new bundle starts a new cache (the script's content hash does). The worker answers from the
network and keeps what it fetched, so the app still opens when the network is gone, and it shows and opens push
notifications ([Push notifications](#push-notifications-everyuipush)).

**Icons.** PNG, square: **192×192** and **512×512** with purpose `any` are what browsers require to offer an install;
add a **512×512 `maskable`** one (the picture within the middle 80%, the rest background) for Android's shaped icons.
Apple devices use the touch icon (180×180 is their size; the 512 one is scaled).

The page must be served over HTTPS (or from `localhost`). Chromium browsers then offer to install it from the address
bar; Safari adds it with Add to Dock or Add to Home Screen. In its own window the browser keeps no tabs, so more of the
chords a browser keeps for itself in a tab (Ctrl+T, Ctrl+N, Ctrl+Tab and others) reach the app's keymap; which ones is
the browser's own choice and changes between browsers, so try the chords the app relies on in the installed window.

**More of the manifest.** `WebAppManifest` types what EveryUI writes (id, name, short_name, description, start_url,
scope, display, theme_color, background_color, icons, and share_target where `shareTarget` is given). Anything else
the manifest can say is the app's, as fabric JSON, without waiting for EveryUI to type it:

- `extra` adds members EveryUI does not write, after its own (by name). One EveryUI writes fails the build, so a
  member EveryUI comes to write later is never written twice or silently lost.
- `overrides` replaces members EveryUI writes, in their place, deliberately; `Null` leaves one out. A key EveryUI
  does not write fails the build (it belongs in `extra`), as does a key in both.

```scala
import fabric.*

WebAppManifest("Voidcraft", icons = icons,
  extra = Map("launch_handler" -> obj("client_mode" -> str("navigate-existing")),
    "categories" -> arr(str("developer"), str("productivity"))),
  overrides = Map("display" -> str("minimal-ui"), "description" -> Null))
```

The manifest is checked as `WebApp.write` writes it: anything wrong fails the build with every problem listed.

### A share target (`everyui.share.ShareTarget`)

An installed web app can be a target of the system's share sheet: Android's (Chrome, Edge), ChromeOS's and Windows'.
`shareTarget` writes the manifest's `share_target` (the Web Share Target spec), and the page reads what was shared with
`ShareTarget.received`, the same way however it came.

```scala
import everyui.sbt.{WebShareFiles, WebShareTarget}

// words and links: the browser opens share?title=…&text=…&url=…
WebAppManifest("MiO", icons = icons, shareTarget = Some(WebShareTarget("share")))

// files as well: POST, multipart/form-data, the files under "files"
WebAppManifest("MiO", icons = icons,
  shareTarget = Some(WebShareTarget.files("share", WebShareFiles("files", Seq("image/*", "video/*", ".pdf")))))
```

`WebShareTarget(action, method, enctype, params)` is the spec's member, typed: `method` is `WebShareMethod.Get` or
`Post`, `enctype` `WebShareEnctype.FormUrlEncoded` or `Multipart`, and `params` (`WebShareParams`) the names the
title, text and URL come under (each "title", "text" and "url" unless renamed; "" leaves one out) and the files
(`WebShareFiles(name, accept)`, each accept a MIME type, `image/*`, `*/*` or an extension). The build fails where a
browser would ignore the target or the page could not read it: an empty action, another site's, one outside `scope` or
with a fragment; files other than by POST as multipart (or multipart for GET); a files entry with no name, accepting
nothing or something that is neither a type nor an extension; two things under one name; a name of `everyui-share`
(EveryUI's own, below); a target that takes nothing.

`action` is a page of the app (relative to the manifest, "share"), which the app's server answers with the app's page
as it does every path of the app; the app sees its path as a link, as it sees any.

- **GET** opens `action` with the words in its address. No service worker is involved.
- **POST** sends a form, which the browser hands the app's service worker (`WebApp.write`'s sw.js). It keeps the
  title, text, URL and every file of the target's files fields in a cache of its own (`everyui-shared`, which a new
  version of the app keeps), and answers `303 See Other` to `action?everyui-share=<token>`. A share no page read in
  an hour is let go with the next one. Without the worker (a browser that refused it) the POST reaches the server.

On the page, `ShareTarget.received` answers what the app was opened to be shared, from either: the address under the
names the manifest gives (it reads the manifest the page links, so a target written through `extra` or `overrides`
is read the same way), or what the worker kept for the token. The files are `PickedFile`s, as `Files.pick` hands them.
It answers once: the names are taken out of the address and the worker's copy is let go, so a reload or a second call
answers None. Every other platform answers None (no share sheet offers the app).

```scala
import everyui.share.ShareTarget

ShareTarget.received.map(_.foreach { shared =>
  shared.url.orElse(shared.text).foreach(composer.insert)     // a browser often sends a link as the text
  shared.files.foreach(f => f.bytes.map(b => upload(f.name, f.mime, b)).start())
}).start()
```

## Push notifications (`everyui.push`)

`Push` subscribes the app to push notifications and hears them. A notification that arrives while the app is open is
the app's (`Push.received`, to show its own way; the system shows nothing); one that arrives while it is not is shown
by the system, and a tap on it opens the app at the message's path. `Push.opened` hears a tap while the app runs, and
the app then goes to the path (`ScreenManager.go`); a tap that opens the app starts it at the path, which its screens
answer as a link.

```scala
import everyui.push.{Push, PushAnswer}

Push.received.attach(m => Toast.show(m.title + ": " + m.body))
Push.tokens.attach(server.registerPush)                    // a token the platform replaced
if (Push.supported) Push.subscribe(vapidPublicKey).map {   // from a click the first time: it asks for the permission
  case PushAnswer.Subscribed(token) => server.registerPush(token)
  case PushAnswer.PushDenied => ()                         // the person said no
  case other => scribe.warn(other.toString)
}.start()
```

`Push.permission` (a `Task[everyui.Permission]`: `Granted`, `Refused`, `NotAsked`) and `Push.permit()` ask on their own;
`subscribe` asks first where it has to. A `PushToken` is what the server needs, sent as it is: `service` `"webpush"`
with `value` the browser's subscription as JSON (`endpoint` and `keys`, for a Web Push library with the app's VAPID
key pair), or `"fcm"` with the device's registration token. Subscribe on every start (it answers the same subscription
while it lasts) and send it, so the server always has the current one. `Push.unsubscribe()` lets it go.

**The payload** is JSON with three keys, all optional:

```json
{"title": "Build done", "body": "voidcraft#42 passed", "path": "/runs/42"}
```

`path` is the app's own path, where a tap takes the person; one off the app's origin opens the app at its start. A body
written in Markdown says so with `"format": "markdown"`: [Markdown in a push](#markdown-in-a-push-format-markdown-pushtext).
A push with neither a title nor a body is shown never, and handed to the app's code instead:
[Data pushes](#data-pushes-dataonly-backgroundapponpush-pushdata). A push names its small icon, its colour and a
picture on Android: [A push's icon, colour and picture](#a-pushs-icon-colour-and-picture-noticeicon-noticecolor-noticepicture).

**Grouping and closing.** Two more keys group a conversation's notifications: `"tag": "c42"` shows one in place of
the one with that tag already showing, rather than beside it, and `"renotify": true` has the replacement sound again
(without it, it changes quietly). An open app closes its own as they are read: `Push.close("c42")`. For the devices
where the app is not open, the server sends a close push, the tag alone:

```json
{"close": "c42"}
```

The app's service worker (web) and `PushService` (Android) close what shows with that tag and show nothing. On Android
that costs nothing. A browser holds a push that shows nothing against the site:

- **Chrome** (and Edge) lets one pass now and then, and past that shows a notice of its own ("This site has been
  updated in the background"). A close that leaves another of the app's notifications showing is not counted.
- **Firefox** allows a few, more as the person visits the site, and then ends the subscription.
- **Safari** ends the subscription after a few, however rarely they come.

So a server sends a browser a close push only where it pays, and keeps them about one for each notification shown:

- only to a subscription it sent a notification with that tag to, not yet closed (forget it once the close is sent,
  or once the tag's newest notification is older than the TTL);
- never to Safari's (an endpoint on `push.apple.com`): there the notification stays until the person sees it, or
  until an open page closes it;
- with a short `TTL` (60 to 600 s: a close that cannot be delivered soon is not worth delivering) and
  `Urgency: high`, so it is delivered to a sleeping device at once;
- optionally with a `Topic` header naming the conversation (at most 32 URL-safe base64 characters, so a hash of
  the tag), on the notification pushes and the close alike: the push service then keeps only the newest of a topic
  still waiting for a browser that is away, so a conversation read before it was delivered is not shown at all.

Every Web Push library takes `TTL`, `Urgency` and `Topic` as options. A subscription a browser ends is answered by
the push service with 404 or 410 at the next send; delete it then, and the app sends a new one as it starts.

- **Web**: the Push API through the service worker `WebApp.write` installs ([An installable web app](#an-installable-web-app)),
  which shows a push as a notification when no window of the app is in sight, hands it to the page otherwise, focuses
  a window of the app (or opens one at the path) when a notification is tapped, and subscribes again when the browser
  renews a subscription (heard on `Push.tokens`). The server sends the payload above, encrypted with the VAPID key
  pair, as any Web Push library does. A page without the worker answers `PushFailed`. Chromium, Firefox and Safari (on
  iOS only for an app added to the home screen) have it; the page must be served over HTTPS (or `localhost`). Touch
  `Push` as the app starts (attach to `received` and `opened`), so it hears what the worker hands the page.
- **Android**: Firebase Cloud Messaging. The backend compiles against it but does not bring it: an app with push adds
  `EveryUILibraries.firebase` and the rest of Firebase messaging's runtime (`firebase-messaging` and what it pulls in),
  its Firebase configuration as the resources the Google services plugin writes from `google-services.json`
  (`res/values/google-services.xml`: `google_app_id`, `gcm_defaultSenderId`, `google_api_key`, `project_id`), and in
  its manifest `POST_NOTIFICATIONS` and the service:

  ```xml
  <service android:name="everyui.render.PushService" android:exported="false">
    <intent-filter><action android:name="com.google.firebase.MESSAGING_EVENT" /></intent-filter>
  </service>
  ```

  with `-keep class everyui.render.PushService` in its shrinker rules. Firebase's own manifest entries (its component
  registrars, the Play services version) must be in the app's manifest too, since the Android packaging here does not
  merge archives' manifests or resources. The server sends a data message with the payload's three keys as `data`; it
  reaches the app whether or not it is in front, and the app shows it as a notification (on the channel it names,
  else "everyui.push": [Groups, summaries and channels](#groups-summaries-and-channels-group-groupsummary-channel))
  when it is not. A notification message the system shows itself; its `data.path` still reaches the app on a tap. Android
  13 and later ask the person first. Not on an Android TV. Without Firebase in the app, `Push.supported` is false.
  The small icon is the app's drawable `everyui_notice`, which an app supplies: a monochrome white shape on
  transparent, at each density (`res/drawable-mdpi` to `-xxxhdpi`, or one vector drawable), since Android draws a small
  icon as a silhouette and a full-colour launcher icon shows as a blank square; the app's icon where it has none. The
  app's own notices and its ongoing ones use it too, unless a push or notice names a Material icon of its own
  (`noticeIcon`).
- **Desktop, Roku, Apple TV**: none; `supported` is false and `subscribe` answers `PushUnsupported`. A desktop app
  hears its server over its own connection while it runs, and tells the person with its own notices
  (`Platform.showNotice`, below), which the desktop shows while the app runs; with the app closed nothing is pushed to
  it, as a desktop browser has no push for a closed site either. `Push.close(tag)` takes the app's own notice away.

### Buttons on a push (`PushButton`, `Push.acted`)

A push can carry up to three buttons, so a reminder ("Take pills, 8:00") is ticked off with Done without opening the
app, and an agent's request is answered with Approve or Deny. They go under `actions`, as JSON text (FCM's data
values are all text; Web Push may send the array itself):

```json
{"title": "Take pills", "body": "8:00", "path": "/tasks/42", "tag": "task-42", "task": "42",
 "actions": "[{\"id\":\"done\",\"label\":\"Done\",\"background\":true},{\"id\":\"snooze\",\"label\":\"Later\",\"path\":\"/tasks/42/snooze\"}]"}
```

Each button has an `id` (what the app is told), a `label` (the id where it has none), `background` (true or "true":
it runs with the app left closed; false, the default, opens the app) and a `path` where an opening one goes (the
push's otherwise); `input` and `hint` make it a reply
([Replies typed into a push](#replies-typed-into-a-push-pushbuttoninput-onpushreply)), and `requiresUnlock` keeps it
from running from a locked screen
([Buttons that ask for the unlock](#buttons-that-ask-for-the-unlock-pushbuttonrequiresunlock)); `copy` puts text on
the clipboard ([Copy buttons](#copy-buttons-pushbuttoncopytext)). Any other key (`task` above) is the push's `data`,
handed back with it (`PushMessage.data`).

```scala
Push.acted.attach { a =>                       // PushAction(id, message): the button and the push
  if (a.id == "done") Tasks.tick(a.message.data("task"))
}

object AppBackground extends BackgroundApp {       // the same button with the app closed (Android)
  override def onPushAction(a: PushAction): Task[Unit] =
    if (a.id == "done") Tasks.tickOnServer(a.message.data("task")) else Task.unit
}
```

Attach to `Push.acted` as the app starts (in its `main`): a choice that started the app is heard on the next turn.
A choice is heard once: by `Push.acted` while the app's screens run (an opening button before the app goes to its
path, or as the app starts at it), and by `BackgroundApp.onPushAction` for a background button while they do not.

- **Android**: the buttons are the notification's actions. A background one is a broadcast to EveryUI's
  `BackgroundReceiver`, which runs `onPushAction` with the app closed, within its ten seconds, where the build names a
  `BackgroundApp` ([With the app closed](#with-the-app-closed-everyuibackground)); without one it opens the app with the
  choice. The notification is taken away once a button is chosen. A push that arrives with the app in front goes to
  `Push.received` with its buttons, to show its own way.
- **Web**: the service worker shows them as the notification's actions (a browser may show fewer than three: Chrome
  shows two). A choice is told to an open window of the app, brought forward unless the button runs in the
  background; with none open the app opens at the button's path with the choice in its address (`everyui-action`,
  `everyui-push`), which `Push` reads as it starts and takes out of the address. A page runs nothing with no window
  open, so a background button opens the app there.
- **Desktop, Roku, Apple TV**: no push, so no buttons.

`demo=platform` allows notifications, subscribes (`vapid=<public key>`), and shows what arrives or is tapped.
`demo=background` delivers a reminder and an approval with buttons on Android, as the push service would.

### Groups, summaries and channels (`group`, `groupSummary`, `channel`)

A mail app with several accounts stacks each account's messages under a line of its own, and lets the person give
each account its own sound. Each message names its group, and after it the server sends the group's summary, the
same group with `groupSummary` and its `lines` (JSON text of an array, the newest first):

```json
{"title": "Bea", "body": "Lunch on Friday?", "tag": "a-17", "group": "ann@example.com",
 "channel": "mail.ann", "channelName": "Mail: ann@example.com", "channelGroup": "mail", "channelGroupName": "Mail"}
{"title": "3 new", "body": "ann@example.com", "group": "ann@example.com", "groupSummary": "true", "silent": "true",
 "lines": "[\"Bea: Lunch on Friday?\",\"Cal: The draft\",\"Dee: Re: tickets\"]",
 "channel": "mail.ann", "channelName": "Mail: ann@example.com"}
```

- `group` stacks a push with the others of its group. A summary (`"groupSummary": "true"`) is shown under the group's
  tag where it has no tag of its own, so each takes the place of the last, and `{"close": "ann@example.com"}` takes
  the summary away (a group's messages are closed by their own tags). Its `lines` are its expanded view, under its
  title, with its body beside the app's name.
- `"silent": "true"` posts a push with no sound or buzz. A summary never sounds: each message does as it comes, so
  only the newest alerts (and Android spaces an app's alerts out, so not every message sounds when they come close
  together).
- `channel` is the Android channel it is posted into, made the first time a push names it, `channelName` what the
  settings call it (the id where it has none), at the importance `channelImportance` names (default where it names
  none: [Channel importance](#channel-importance-channelimportance-pushchannels-pushopenchannelsettings)); a later
  push with another name renames it, and the sound, buzz and importance stay the person's. `channelGroup` and
  `channelGroupName` list it under a heading in the settings. A push that names none is posted into EveryUI's own, "everyui.push", "Notifications", as before.
- They are the push's own keys, not its `data`: `PushMessage.group`, `summary`, `lines`, `silent` and `channel`. One
  that arrives with the app in front goes to `Push.received` as any does, summaries too, for the app to leave be.

- **Android**: a message's group is its `setGroup`; a summary is `setGroupSummary` with an `InboxStyle` of its lines
  and alerts only through its children (`GROUP_ALERT_CHILDREN`, Android 8 and later); silence is NotificationCompat's,
  a child alerting only through a summary it never has (Android 8 and later; before it EveryUI's pushes make no
  sound). From Android 7 the shade shows a group as one stack under the app's name, a stack of one as the message
  alone, and the summary only as the stack's header; on Android 6 the summary is what shows, its children going only
  to a watch. A summary is what keeps a group together: with none, Android 7 and later stack four or more of an app's
  notifications as one group of their own. Channels are Android 8's; before it there are none, and the channel keys
  do nothing.
- **Web**: a browser stacks nothing, so a group is the tag of a push that has none, and a group shows as one
  notification, the newest in place of the last; a summary shows its lines under its body; silent is the
  notification's `silent`. Channels are Android's alone.
- **Apple**: EveryUI has no push on an Apple device (an Apple TV shows none). For an app of its own the server's
  `group` is APNs' `thread-id`.

### Channel importance (`channelImportance`, `Push.channels`, `Push.openChannelSettings`)

Android fixes a channel's importance when the channel is made: from then on only the person changes it, never the
app. So an app whose kinds of push interrupt differently (a call, a message, a daily digest) says how much each does
the first time, with `channelImportance` beside `channel`: `min`, `low`, `default`, `high` or `urgent` (in any case;
any other word, or none, is `default`):

```json
{"title": "Ann is calling", "body": "Voice call", "path": "/calls/9",
 "channel": "calls", "channelName": "Calls", "channelGroup": "talk", "channelGroupName": "Talk",
 "channelImportance": "high"}
```

It is `PushChannel.importance` (a `NoticeImportance`, the push's own key and not its `data`). `min` folds the
notification away with no icon in the status bar, `low` shows it silently, `default` sounds, `high` sounds and shows
it over what is on the screen. `urgent` is `high` on the channel (Android makes none above it: `IMPORTANCE_MAX` is
unused) and the highest priority before Android 8; EveryUI adds no full-screen intent or call style for it. A push
asking a channel already made for another importance is posted at the one the channel has, and Android's log says so
once a channel (at debug: `push: channel calls asked low ...`).

So that the settings list every kind before its first push, for the person to tune in advance, the app declares its
channels as it starts (in its `main`, or its `BackgroundApp`), with the ids its server posts into:

```scala
import everyui.push.{NoticeImportance, Push, PushChannel}

Push.channels(List(
  PushChannel("calls", "Calls", "talk", "Talk", NoticeImportance.High, "Voice and video calls"),
  PushChannel("messages", "Messages", "talk", "Talk"),                       // default importance
  PushChannel("digest", "Daily digest", importance = NoticeImportance.Low)))

// a "Notification sound..." link: the channel's own page, answered as the person comes back
Push.openChannelSettings("messages").map(opened => scribe.info(s"opened: $opened")).start()
```

A channel not yet made is made at its importance; one already made has its name, description and group brought up
to date where they differ (as a push's names are), and keeps its importance. Declaring on every start costs a lookup
a channel.

- **Android**: channels are Android 8's (`NotificationManager.IMPORTANCE_MIN` to `IMPORTANCE_HIGH`). Before it there
  are none: a push's importance is its notification's priority (`PRIORITY_MIN` to `PRIORITY_MAX`), `Push.channels`
  does nothing, and `openChannelSettings` opens the app's notification settings (or, where the device lacks that page,
  the app's details). From 8 on it opens the channel's own page (`ACTION_CHANNEL_NOTIFICATION_SETTINGS`), or the
  app's notification settings where the channel is not made yet. It answers `true` once the person comes back, false
  with no window to open it from (a `BackgroundApp`'s handler).
- **Web**: a browser has no channels; the service worker ignores `channelImportance` (as it does the other channel
  keys), `Push.channels` does nothing and `openChannelSettings` answers false.
- **Desktop, Roku, Apple TV**: no push; `Push.channels` does nothing and `openChannelSettings` answers false.

`demo=background`'s "Channels and their importance" declares three channels (low, default and high) under "Example",
pushes into three more under "Pushed" asking each, then one more into the high one asking low (logged, kept high),
and opens the high one's page.

### Replies typed into a push (`PushButton.input`, `onPushReply`)

A button with `"input": true` is a reply: the person types into the notification itself, `hint` in the empty field
(the label where it has none), and the words reach the app's `BackgroundApp` with the app left closed:

```json
{"title": "Bea", "body": "Lunch on Friday?", "tag": "a-17", "group": "ann@example.com", "uid": "17",
 "actions": "[{\"id\":\"reply\",\"label\":\"Reply\",\"input\":true,\"hint\":\"Reply to Bea\"},{\"id\":\"archive\",\"label\":\"Archive\",\"background\":true}]"}
```

```scala
object AppBackground extends BackgroundApp {
  override def onPushReply(a: PushAction): Task[ReplyOutcome] =
    Mail.reply(a.message.data("uid"), a.text.getOrElse("")).map {
      case true => ReplyOutcome.ReplyClosed                            // sent: the conversation answered
      case false => ReplyOutcome.ReplyUpdated(a.message.copy(body = "Not sent: " + a.text.getOrElse("")))
    }
}
```

Android spins on a notification replied to until it is posted again or taken away, so the answer says which:
`ReplyShown` posts it again as it was with the reply under it (the conventional answer, and the default),
`ReplyClosed` takes it away, and `ReplyUpdated(message)` posts `message` in its place ("Sent", or the conversation
with the reply in it). Each is posted quietly. By default `onPushReply` hands the reply to `onPushAction`, the words in
`PushAction.text`, and answers `ReplyShown`; one that has not answered within the ten seconds a receiver has is shown
with the reply too. A reply goes on to the server whatever the app shows, so it is `onPushReply`'s with the app open as
well as closed, never `Push.acted`'s.

- **Android**: a `RemoteInput` on the action, its broadcast's PendingIntent mutable (`FLAG_MUTABLE` from Android 12,
  as a reply must be), to EveryUI's `BackgroundReceiver`, from Android 7 (which first lets the shade take text) and
  where the build names a `BackgroundApp`. Elsewhere the button opens the app at its path, as a plain one does, and
  `Push.acted` hears it with no text. `ReplyShown` is Android's reply history (`setRemoteInputHistory`).
- **Web**: Chrome's action `type: "text"` where a browser takes it, the words heard by `Push.acted` in
  `PushAction.text` (a page has no background); where it does not, a plain button with no text. The browser takes the
  notification away as a button is chosen, so the answer has nothing to do there.
- **Apple**: none here; an app of its own would make it a `UNTextInputNotificationAction`.

`demo=background`'s "Mail for three accounts" pushes three accounts' mail as a server would, on Android: each account
a channel under "Mail" and a stack under its summary, a stack of one among them, and Reply on each message, which
ExampleBackground notes with its words and answers with each kind of `ReplyOutcome`.

### Buttons that ask for the unlock (`PushButton.requiresUnlock`)

A background button runs from the lock screen as it is: anyone holding the phone can press it. Where that matters
(an Approve that lets an agent run a command on the person's computer), `"requiresUnlock": true` has the device
unlocked first:

```json
{"title": "Run a command?", "body": "ls -la ~/projects", "path": "/approvals/7", "tag": "approval-7", "request": "7",
 "actions": "[{\"id\":\"approve\",\"label\":\"Approve\",\"background\":true,\"requiresUnlock\":true},{\"id\":\"deny\",\"label\":\"Deny\",\"background\":true}]"}
```

```scala
PushButton("approve", "Approve", background = true, requiresUnlock = true)
```

It is false by default, and written into a push's `actions` only where it is true. The button is heard as any other,
by `onPushAction` or `Push.acted`.

- **Android 12 and later**: the action's `setAuthenticationRequired(true)`. Pressed on a locked device, the system asks
  for the PIN, pattern or fingerprint, and only then runs the button as it would have (in the background, by
  `onPushAction`); dismissed, it runs nothing. On an unlocked device it runs at once. A reply (`input`) asks for the
  unlock before its field opens, and its words then reach `onPushReply` as before.
- **Android before 12**: a button cannot ask for the unlock itself, so a background button or a reply that requires
  it opens the app instead, at its path (the push's otherwise), as a plain button does; opening an app from the lock
  screen asks for the unlock. `Push.acted` hears it as the app opens (the reply with no text), and the app then does
  what it would have done in the background, or asks first. A button that opens the app already asks, so
  `requiresUnlock` changes nothing for it on any Android. (`PushButton.opensToUnlock(sdk)` says which.)
- **Web**: nothing to do: a browser's notification is not on a lock screen. The service worker carries the key with
  the button to the app, where `PushAction.button` has it.
- **Apple**: none here; an app of its own would give the action `UNNotificationActionOptions.authenticationRequired`.

`demo=background`'s "An approval" has Approve require the unlock, and Deny not.

### Copy buttons (`PushButton.copyText`)

New mail holding a one-time code can offer "Copy 430151" on its notification, as Google Messages does: pressed, the
code is on the clipboard, with the app left closed. `"copy"` is the text a button copies, and `"copyDismisses": true`
takes the notification away once it has (it stays by default):

```json
{"title": "Sign-in code", "body": "Your code is 430151", "path": "/mail/9", "tag": "mail-9",
 "actions": "[{\"id\":\"copy\",\"label\":\"Copy 430151\",\"copy\":\"430151\",\"copyDismisses\":true},{\"id\":\"open\",\"label\":\"Open\"}]"}
```

```scala
PushButton("copy", "Copy 430151", copyText = Some("430151"), copyDismisses = true)
```

(The field is `copyText`, not `copy`, which would hide the case class's own `copy`.) A copy button copies and nothing
more: it opens no app, and neither `onPushAction` nor `Push.acted` hears it, unless it is a `background` button as
well, when they hear it as any background button. `requiresUnlock` asks for the unlock before it copies.

- **Android**: EveryUI's `BackgroundReceiver` copies it (`ClipboardManager.setPrimaryClip`) without starting the
  app's `BackgroundApp`, marked sensitive (`ClipDescription.EXTRA_IS_SENSITIVE`, so the clipboard preview of
  Android 13 and later shows dots); the text never goes to the log. Android 13 and later confirm the
  copy themselves; before 13 a Toast says "Copied". Android lets an app write the clipboard from the background (only
  reading it is kept to the app in front, from Android 10). The receiver is there where the app has a `BackgroundApp`
  (`everyuiBackground`); without one, or where the button requires an unlock before Android 12, the button opens the
  app, which copies as it starts. A locked screen that hides what notifications say (the person's choice, or a work
  profile's) shows the notification as the app's name alone, with no buttons, and asks for the unlock before it
  opens, so the code shows nowhere; one that shows everything shows the button as it is labelled, as it does the
  body. (The Toast's "Copied" is `Words("push.copied")`, in the device's language.)
- **Web**: a browser writes the clipboard only from a page, as the person acts in it, so the service worker leaves a
  copy button off the notification. A window of the app in sight is handed the push with it, for the app to offer
  the copy its own way (`PushAction.button`, `copyText`).
- **Apple**: none here (for later); an app of its own would handle the action in its notification delegate (an
  action without `.foreground` runs with the app in the background) and set `UIPasteboard.general.string`, untried.

`demo=background`'s "A one-time code" pushes the code with Copy (it stays, or "Copy closes it") and Open, and "Read
the clipboard" shows what the clipboard holds.

### Markdown in a push (`"format": "markdown"`, `PushText`)

An agent's reply or question is written in Markdown. `"format": "markdown"` says a push's body is, and each platform
shows it as well as it can: styled where it styles a notification's words, plain words where it does not, never the
raw `**` and backticks:

```json
{"title": "**Agent** finished `deploy`", "path": "/runs/42", "tag": "run-42", "format": "markdown",
 "body": "I ran **3 checks**:\n\n1. `compile` passed\n2. `test` had *2 failures*\n3. lint: see [the report](https://ci.x.io/r/9)"}
```

It is `PushMessage.format` (`PushFormat.Plain`, the default, or `PushFormat.Markdown`; any other word, or none, is
plain), the push's own key and not its `data`, written back only where it is Markdown. The body is read by the
parser a chat's messages are read by, a line break a line break as a chat has it. The title is always made plain
words, never styled, and so are a summary's `lines`.

`PushText.plain(markdown)` is the plain words, for a platform that shows no styles and for an app's server, which may
send them where it would rather not depend on the format (`PushText.runs` gives the styled runs):

| Markdown | Plain words |
|---|---|
| `**bold**`, `*slant*` | `bold`, `slant` |
| `had ~~2~~ 0 failures`, `Done ~~soon~~.` | `had 0 failures`, `Done.`: struck words left out, the spaces either side made one |
| `- ~~dropped~~`, a paragraph struck whole | nothing: the item or line goes (a numbered list numbered on) |
| `` `code` `` | `code` |
| `[the report](https://x.io)` | `the report` (where it goes only where it has no words: `<https://x.io>` is `https://x.io`) |
| `![a chart](c.png)` | `a chart` |
| `# Heading` | `Heading` |
| `- item`, `* item` | `• item` |
| `3. item` | `3. item` (numbered on from the first) |
| `- [ ] to do`, `- [x] done` | `• ☐ to do`, `• ☑ done` |
| a list inside an item | stood in under the item's words: `• outer\n  • inner` |
| `> quoted` | `quoted` |
| a fenced code block | its lines |
| a table | a line to a row, its cells apart by tabs |
| `---` | the blank line it stands for |
| paragraphs | a blank line between them |
| `**unclosed` | `**unclosed`: a mark with no partner stays as it was written |

So `PushText.plain("**Done.** See [the log](https://x.io/7).\n\n- `build` passed\n- 2 warnings")` is
`"Done. See the log.\n\n• build passed\n• 2 warnings"`. A push that arrives with the app in front goes to
`Push.received` as it was sent, its format with it, for the app to show its own way (a `MarkdownView`, or
`m.shownBody` for its words alone; `shownTitle` and `shownLines` likewise).

- **Android**: the body is styled (`PushSpans`): strong words and a heading bold (`StyleSpan`), emphasis italic,
  code in the monospaced face (`TypefaceSpan("monospace")`) on a light grey wash that shows on the light shade and
  the dark. Struck words are left out, here as everywhere: Android 15's shade draws no `StrikethroughSpan`, and
  words the writer took back, shown plain, would say what they did not mean ("had 2 0 failures"). A link is its
  words in the text's own colour, with no `URLSpan`: a notification opens no link in its words, and a tap opens the
  app at the push's path. The expanded view (`BigTextStyle`) is the whole body; the collapsed one its first line,
  styled. A summary's lines (`InboxStyle`) and its body beside them are plain words.
- **Web**: a browser's notification shows plain text only, so the service worker shows the plain words, title, body
  and lines (`WebPushText`, a small reader of its own in JavaScript that gives `PushText.plain`'s words on the
  constructs above, which a spec checks; indented code and CommonMark's finer corners it reads more simply). The
  window is handed the push as it was sent.
- **Apple**: EveryUI has no push on an Apple device. For an app of its own, the body as an `AttributedString(markdown:)`
  where the notification's text takes one (a Notification Content extension), else `PushText.plain`'s words in the
  `alert`'s `body`, which is all a standard notification shows.
- **Desktop, Roku, Apple TV**: no push.

`demo=background`'s "An answer in Markdown" pushes an agent's answer with bold, slanted and code words
(struck ones left out), a link, a numbered list, a task list and a quote, styled on Android.

### A push's icon, colour and picture (`noticeIcon`, `noticeColor`, `noticePicture`)

So the person tells mail from a conversation from an error at a glance, a push names how Android shows it:

```json
{"title": "Build failed", "body": "voidcraft#42: 2 tests", "path": "/runs/42",
 "noticeIcon": "error", "noticeColor": "#D32F2F", "noticePicture": "https://x.io/avatars/ci.png"}
```

- `noticeIcon` is a Material icon by the font's name (`mail`, `forum`, `error`, `terminal`, `event`: the names
  `MaterialIcon.named` takes, as in `MaterialIcon.all`). Android draws it from the bundled Material Icons face, white
  on transparent at the status bar's 24 dp for the screen's density, as the notification's small icon. A name the
  face does not have, or none, keeps the app's `everyui_notice` (else its icon), as before. `PushMessage.noticeIcon`
  is the name as sent; `shownIcon` is the icon, None for a name the face does not have.
- `noticeColor` is `#RRGGBB`, or `#AARRGGBB` (alpha first, as Android writes it), in any case: the colour Android
  tints the small icon and the app's name with (`Notification.Builder.setColor`). Anything else is ignored:
  `PushMessage.noticeColor` is None (`PushMessage.colorOf` reads one).
- `noticePicture` is a picture's URL, shown large beside the words (`setLargeIcon`): an avatar, a thumbnail. Android
  fetches it over http or https only (`PushMessage.fetchable`; `fetchedPicture`), within 5 seconds of the push's ten,
  up to 2 MB, decoded at the sampling nearest the large icon's size (64 dp) and cut to it from the middle. Late, too
  large, not a picture or not there, the notification is shown without it, never held back or dropped.
- Where it has no picture, `noticeIcon` is its large icon too: the same glyph, white, centred on a circle of
  `noticeColor` (grey where it names none; `LargeIcon`), drawn at the large icon's 64 dp for the screen's density and
  kept by name, colour and size. A picture still wins (a person's face); with no `noticeIcon` there is no large icon,
  as before. This is where the kind shows in the shade on Android 16: its notification redesign heads every
  notification of an app with the app's own icon (whatever the small icon; only system apps without a launcher keep
  theirs), the small icon showing only in the status bar, and the large icon at the end of a lone notification and
  at the head of each in an open stack. Android 12 to 15 head a notification with its small icon on a circle of its
  colour, and in an open stack show a child's large icon in place of its small icon where both its small icon and
  its colour are its summary's; so the small icon is a PNG's bytes, which Android tells the same as another's. A
  closed stack on Android 16 shows the app's icon over its newest lines, which nothing an app sets changes short of
  a conversation (MessagingStyle with a sharing shortcut and a person, whose face heads it): a push that names a
  `noticeConversation` is posted as one (below).
- A group's summary (`groupSummary`) that names no `noticeIcon` takes the icon of the latest of its group, and its
  colour where it names none (`PushMessage.lookingAs`): the last posted in the app's process, else the newest Android
  still shows. So a server that groups by kind (`"group": "app:mail"`) need not name the icon on the summary.

They are the push's own keys, not its `data`, and written back as sent (`PushMessage.fields`); a push made in code
names none. A plain `icon`, `color` or `largeIcon` is the app's own data, unread. The app's own notices and ongoing
ones name an icon and a colour in code:
`Notice(..., noticeIcon = Some(MaterialIcon.Mail), noticeColor = Some(Color.fromHex("#1E88E5")))`,
`OngoingNotice(..., noticeIcon = Some(MaterialIcon.Sync), noticeColor = ...)`, drawn as a push's are.

- **Android**: as above, for a push the app posts (a data message). A notification message the system shows itself
  has the icon and colour of its own `notification` keys (`icon`, a drawable's name, and `color`), not these.
- **Web**: a browser's notification has no small icon or tint of the app's choosing, so `noticeIcon` and
  `noticeColor` change nothing there; `noticePicture` is the notification's `icon` where the push names no `icon` of
  its own (the service worker sets no other). All three reach the window as `PushMessage`'s fields. The worker draws
  no glyph circle: it has no Material Icons face of its own to draw with, and a browser shows the site's icon where
  there is none.
- **Apple, desktop, Roku, Apple TV**: no push; the fields are read as anywhere.

### Conversations (`noticeConversation`, `PushConversation`)

A message from a person is posted as a conversation's, which Android 11 and later file under Conversations at the top
of the shade, headed by the sender's face rather than the app's icon (on Android 16 the only notification an app's
icon does not head), with the conversation's recent messages stacked in it:

```json
{"title": "Ann", "body": "Lunch on Friday?", "path": "/chats/team", "tag": "chat:team",
 "noticeConversation": "team", "noticeConversationTitle": "Team chat",
 "noticeConversationPicture": "https://x.io/team.png",
 "noticeSenderName": "Ann", "noticeSenderPicture": "https://x.io/ann.png", "noticeIsGroup": "true",
 "noticeIcon": "forum", "noticeColor": "#43A047"}
```

- `noticeConversation` is the app's own stable id for the conversation, and makes the push a conversation's
  message; without it the other keys are read as nothing. `noticeConversationTitle` is its name (a group's; a
  one-to-one conversation's is the person's), `noticeConversationPicture` its picture (an http(s) URL),
  `noticeSenderName` and `noticeSenderPicture` who sent this message and their face (an http(s) URL), and
  `noticeIsGroup` (`"true"`) says it has several people. They take the `notice` prefix of `noticeIcon` and its
  kin so an app's own data is never read as one: a plain `conversationId`, `senderName` or `isGroup` (Voidcraft
  sends `conversationId` with approvals and quick replies, to open them on a tap) is the push's `data`, as before,
  and makes nothing a conversation. `PushMessage.conversation` is a `PushConversation` of them, written back with the
  push's other keys (`fields`), and `Notice(..., conversation = Some(PushConversation(...)))` shows one from the
  app itself.
- **Android**: posted in `Notification.MessagingStyle`, the person using the device its "me" (`Words.you`) and each
  message's sender a person, their picture fetched as `noticePicture` is (5 seconds, 2 MB, the last few kept), else
  the push's `noticeIcon` on a circle of its `noticeColor`, else their initial on one (`LargeIcon.person`).
  `noticeConversationTitle` titles a group (`setConversationTitle`, `setGroupConversation`). From Android 11 a
  long-lived dynamic sharing shortcut (`ShortcutManager.pushDynamicShortcut`, `everyui.conversation:<id>`, category
  `android.shortcut.conversation`) names it, with its title, its picture (a one-to-one conversation's, the sender's),
  the sender as its person, and the push's path to open the app at; the notification names it (`setShortcutId`,
  `setLocusId`). Where the app has as many shortcuts as Android allows (`getMaxShortcutCountPerActivity`), the
  conversations' least recently pushed make room; the app's other shortcuts are left alone. The framework's classes,
  as the rest of the app's notifications are built: androidx.core is among `EveryUILibraries.android`, but its
  `NotificationCompat.MessagingStyle` wants its own builder, and conversations are Android 11's, where the framework
  has them all. Android 7 to 8.1 show the style with names but no faces, Android 9 and 10 with faces but outside a
  Conversations section; before Android 7 a conversation's push is shown as any other.
- **Stacking**: a conversation's next message is posted in its place with the messages before it, the newest last,
  ten at most (`ConversationStore`), under its `tag` (one tag per conversation is best; a message under another tag
  takes the conversation over from the first), else under `everyui.conversation:<id>`. Each sounds as it comes:
  `renotify` is not needed. The messages are kept in the app's process and on the notification itself, so a process
  started for the next push rebuilds them; one the person no longer sees (read, swiped away) starts again from the
  next message. A summary (`groupSummary`) is never a conversation's. Where the push names no `group`, the conversation
  is in a group of its own (`everyui.conversation:<id>`, with no summary): Android 7 to 15 bundle an app's fourth
  notification with no group under the app with the others, conversations among them and out of their section.
- **Closing**: `{"close": tag}` or `Push.close(tag)` takes it away and forgets its messages, by the tag it is shown
  under or by its `noticeConversation`. The shortcut stays, as a messaging app's does (the person's settings for the
  conversation are kept by it).
- **Replies**: a reply typed into it (`PushButton.input`, `onPushReply`) is added as the person's own message
  (sender "me"), as Android expects of a conversation, rather than as reply history: `ReplyShown` posts it so,
  `ReplyUpdated(message)` posts the reply and then `message` as the newest, and `ReplyClosed` takes it away.
- **Bubbles**: allowed, never asked for: EveryUI sets no `BubbleMetadata`, so a conversation bubbles only where the
  person bubbles it from the shade. An app that wants bubbles needs an activity that can be embedded (resizeable,
  `allowEmbedded`) for the bubble to show, which EveryUI's single activity is not yet; it is left for an app that
  asks.
- **Web**: a browser has no conversations. The notification is titled with the sender and the conversation,
  "Ann · Team chat" (the sender alone in a one-to-one conversation; `PushConversation.heading`), its icon the
  sender's face, else the conversation's, where the push names neither `icon` nor `noticePicture`; the keys reach
  the window with the rest (`PushMessage.conversation`).
- **Apple, desktop, Roku, Apple TV**: no push; the fields are read as anywhere.

### Data pushes (`dataOnly`, `BackgroundApp.onPush`, `Push.data`)

A server tells the app something changed with a push that shows nothing: "sync now", after mail or a calendar
changed, so the copy on the device is fresh before the person opens the app. A push with neither a title nor a body
is a data push; `"dataOnly": "true"` makes one of a push that carries text too. Its keys, as sent, are the app's:

```json
{"sync": "mail", "account": "a1"}
```

```json
{"dataOnly": "true", "title": "3 new", "sync": "mail"}
```

It is never shown. While the app is in front `Push.data` hears it; while it is not, the app's `BackgroundApp.onPush`
does, on Android with the app closed:

```scala
object AppBackground extends BackgroundApp {
  override def onPush(data: Map[String, String]): Task[Unit] = data.get("sync") match {
    case Some("mail") => Mail.syncChanges()                                 // a few seconds: done here
    case Some(_) => Task(Work.once("sync", WorkConstraints(network = WorkNetwork.Connected), expedited = true))
    case None => Task.unit
  }
}

Push.data.attach(d => if (d.contains("sync")) Mail.syncChanges().start())  // the app in front
```

Each push is heard once, by one or the other. The map holds every key the server sent but `dataOnly`, `close` and
the push service's own (`google.`, `gcm.`): a data push that carries text has its `title` and `body` there too.
`PushMessage.isData(keys)` says whether a push is one, `PushMessage.dataOf(keys)` what the app is handed. A close
alone (`{"close": "c42"}`) stays a close; one with keys of its own closes, then is a data push. `silent` is no part of
it: `"silent": "true"` still means a notification shown with no sound.

- **Android**: an FCM data message (only `data`, no `notification`, or the system shows it itself). `PushService`
  hears it, app open or closed, starting the app's process where it was not running; with the app out of front,
  `onPush` runs there, its `BackgroundApp` made ready first (`prepare`). Firebase holds the process for about ten
  seconds while a message is handled, so `PushService` waits for `onPush` to answer, ten seconds at most (then logs
  "background: push data had no answer in 10 s" and lets go; what is still running may be stopped with the process).
  A sync that may take longer is handed to expedited work, `Work.once(key, expedited = true)`, which WorkManager
  runs at once on Android 12 and later (as ordinary work before), for up to ten minutes, and `onPush` answers: a
  quota the system sets limits how much expedited work an app runs, past which it runs as ordinary work. Send it with
  `"android": {"priority": "high"}` so it reaches a sleeping device at once (a normal one waits for the device to
  wake); FCM may lower to normal the high messages of an app whose high messages show nothing, so keep them few (a
  sync at most every few minutes).
- **Web**: the service worker hands it, keys as sent, to a window of the app: the one in sight, else any open one,
  hidden or minimised, and `Push.data` hears it there. With no window open, nothing runs: a browser runs no app code
  without a page, and its push subscription is `userVisibleOnly`, a promise that every push shows a notification.
  The worker shows none (no stand-in notice), so a browser holds each one against the site as it holds a close:
  Chrome lets a few pass and then shows its own "This site has been updated in the background", Firefox ends the
  subscription after a few, Safari sooner. So a server sends a browser a data push only while it knows a window is
  open (the page says so over its own connection), or accepts Chrome's notice; better, an open page hears its server
  over that connection and needs no push.
- **Apple**: EveryUI has no push on an Apple device. An app of its own sends a background notification,
  `{"aps": {"content-available": 1}, "sync": "mail"}` with `apns-push-type: background` and `apns-priority: 5`, heard
  by `application(_:didReceiveRemoteNotification:fetchCompletionHandler:)` with about 30 seconds; iOS delivers two or
  three an hour at most, and none to an app the person force-quit. That handler would call `onPush`.
- **Desktop, Roku, Apple TV**: no push.

`demo=background`'s "Data pushes (sync now)" delivers them in three seconds (`Push.deliver`): one heard by `Push.data`
with the app in front and by `onPush` with it sent home, one that takes 15 s (past its ten), one that hands a 20 s
sync to expedited work, a `dataOnly` one with text, never shown, and one delivered in ten seconds by work, in a
process WorkManager starts with the app killed.


## The app's own notifications and the unread badge (`Platform.showNotice`, `Platform.setBadge`)

A mail or chat app tells of what is new while the person is elsewhere: a notification it shows itself, from what it
heard over its own connection (no push service, unlike [Push notifications](#push-notifications-everyuipush)), and a
count of the unread on its icon. The app keeps the count and decides what to say; EveryUI shows it.

```scala
import everyui.Permission
import everyui.push.Notice
import everyui.render.Platform

Platform.setBadge(unread)                                   // 0 clears it
val allow = new Button("Allow notifications", () => Platform.askNotificationPermission())  // from a click only
Platform.notificationPermission.attachAndFire(p => allow.visible @= p == Permission.NotAsked)
Platform.showNotice(Notice(sender, preview, tag = "conversation:" + id), () => open(id))
```

- `setBadge(count)`: on the web the tab's icon is drawn again with a red circle and the count over its top-right
  corner ("9+" over 9), from the page's own icon (`<link rel="icon">`, an SVG one where the page has one, PNG or any
  other the browser draws); an icon on another origin that does not allow it to be read, or none, gives the circle
  alone. At 0 the page's own icon links are put back, the same elements where they stood. An installed app's badge
  (`navigator.setAppBadge`, `clearAppBadge`) is set too where the browser has one. On a Mac's desktop app, the Dock
  icon's badge; elsewhere (Windows, Linux, Android, a Roku, an Apple TV) nothing: an Android launcher shows a dot or
  count for the app's notifications on its own. The title's "(3)" stays the app's (`setTitle`).
- `notificationPermission`: a `Val[everyui.Permission]`, `Granted`, `Refused` or `NotAsked`, followed as the person
  changes it in the browser's settings (the Permissions API's change, and read again whenever the page comes back into
  sight), or on Android as the app comes back to the front. On the Linux desktop (Qt, both editions, and
  JavaFX) `Granted` while a notification server answers on the session bus (or, inside Flatpak, the desktop portal),
  `Refused` while none does, followed as one comes and goes. `Refused` where there are none: macOS and Windows on the
  JavaFX desktop, a Roku, an Apple TV, an Android TV, a browser without the Notifications API.
- `askNotificationPermission()`: the browser's prompt, and the Val changes with the answer. Call it only from a click
  or a key the person made, ideally once they know what the notifications are for; a browser refuses a prompt the page
  asks for on its own, and some stop asking. Android 13 and later show the system's prompt (`POST_NOTIFICATIONS` in the
  manifest); before, notifications are on unless the person turned them off. The Linux desktop has no prompt: it looks
  for the notification server again.
- `showNotice(notice, onClick)`: a `Notice(title, body = "", tag = "", icon = "", onlyWhenHidden = true,
  importance = NoticeImportance.Default, actions = Vector.empty)`. Nothing is
  shown without the permission. `tag` replaces an earlier notification with the same tag (one per conversation), and
  the click of the latest is the one kept; "" stands each on its own. `icon` is a picture's URL ("" for the
  browser's or app's own). `onlyWhenHidden` (the default) shows it only while the person is not looking: on the web
  while the page is hidden or another window has the focus, on Android while the app is not in front. A click brings
  the app's window to the front and runs `onClick`.

  On the web it is shown through the page's service worker where there is one (`WebApp.write`'s, [An installable web
  app](#an-installable-web-app)), so it shows and answers while the tab is in the background; otherwise as the page's
  own `Notification`. The worker hands a click back to the window that showed it (the page asks the worker which it
  is), or, for a page of an older worker or one it cannot find, tells every window of the app and focuses the one most
  recently in front; with none open it opens the app, and that click runs nothing, the page that asked being gone. A
  page served with an older `sw.js` still shows notices, but its clicks only focus a window: rebuild with this
  `WebApp.write`. On Android it is posted on the channel push uses ("everyui.push", "Notifications"), and a tap on one
  after the app was closed only opens it. A Roku and an Apple TV show nothing.

  On the Linux desktop (the Qt backend, both editions, and the JavaFX desktop on Linux; `everyui.tray.DesktopNotices`)
  it goes through the desktop's notification server, `org.freedesktop.Notifications` (KDE's, GNOME's, dunst, mako),
  over the session bus with EveryUI's own D-Bus client, or inside Flatpak through the desktop portal's
  `org.freedesktop.portal.Notification`. A tag replaces the notification with that tag (two shown at once as well), and
  `Push.close(tag)` takes it away. `icon` is a file (a path or a `file:` address), an http(s) address (fetched first),
  a `data:` address, or the name of an icon in the desktop's theme; the server shows the app's own icon and name too
  (its desktop entry, `Windows.id`). `importance` is its urgency: `Min` and `Low` low, `Default` normal, `High` and
  `Urgent` critical, which a server keeps until it is dismissed (the portal's priority, `urgent` for `Urgent`).
  `onlyWhenHidden` shows it only while the window that asked is minimised or another window has the focus. A click
  brings the window that asked to the front (with the server's activation token, so Wayland lets it take the focus)
  and runs `onClick` there; where that window has closed since, another of the app's comes to the front and nothing
  runs. `actions` are buttons on it (the first three, `NoticeAction`, as an ongoing notice's): `NoticeTap.OpenApp(path)`
  brings the window that asked to the front and goes to `path` in its screens, `NoticeTap.RunAction(name, args)` runs
  the app's `BackgroundApp.onNoticeAction(tag, name, args)` (register it with `Background.register`). macOS and
  Windows on the JavaFX desktop show nothing (`Tray.notify` speaks to their notification centres from a tray).

  `importance` and `actions` on the web and Android (0.1.80):
  - **The web.** `High` and `Urgent` stay until the person answers them (`requireInteraction`); `Min` and `Low` make
    no sound and no vibration (`silent`, and a tag's replacement does not alert again); `Default` is as before. The
    buttons are shown where the page's service worker shows the notice (a browser refuses buttons on a page's own
    `Notification`, which shows none; Safari and Firefox show none either way, and Chrome at most two). A button is
    handed back by the worker to the window that showed the notice (else the app's window most recently in front):
    `OpenApp(path)` brings it forward and goes to `path` in its screens (`ScreenManager.go`), `RunAction(name, args)`
    runs the app's `BackgroundApp.onNoticeAction(tag, name, args)` without bringing it forward. With no window of the
    app open, `OpenApp` opens the app at its path, and `RunAction` opens it with `everyui-notice-action` in its address,
    which the page runs, and takes out of its address, as the app registers its BackgroundApp (`Background.register`,
    as it starts). Rebuild with this `WebApp.write` for the buttons: an older `sw.js` shows them and answers a tap as a
    click.
  - **Android.** Each importance is a channel the person can quieten or turn off apart: `Default` on the notifications'
    own ("everyui.push", "Notifications"), `Low` on "everyui.push.low" ("Quiet notifications"), `Min` on
    "everyui.push.min" ("Silent notifications") and `High` and `Urgent` on "everyui.push.high" ("Urgent
    notifications", `IMPORTANCE_HIGH`, the highest a channel is made at: shown over what is on the screen); each name
    in the device's language (`system.notifications*`); before Android 8 the notification's priority (`Urgent` the
    highest). Android keeps a channel's importance as it was first made, and the person's own choice over it. The
    buttons are the notification's actions: `OpenApp(path)` is the app's launch with the path, as an ongoing
    notice's is, and `RunAction(name, args)` a broadcast to the app's `BackgroundReceiver` (declared where the build
    names a `BackgroundApp`, `everyuiBackground`), which runs `onNoticeAction(tag, name, args)` with the app open or
    closed. Either takes the notice away.
  The example's `demo=notices` shows one of each importance, the urgent one with Open (`/notices/opened`) and Pause
  (ExampleBackground's action).
  Its small icon is the app's `everyui_notice` drawable, as a push's is (monochrome white on transparent, at each
  density), the app's icon where it has none.

No flashing title: a changing tab title is the app's to do, if it wants one. `demo=platform` allows notices, shows one
now or while away (tagged, so each replaces the last), and counts unread on the badge.

## Home-screen widgets (`everyui.widget`)

An app can put widgets on Android's home screen: a count, the next event, a list of the latest. A widget is a small
tree each kind describes (`WidgetNode`: words, a picture, rows and columns, a button, a scrolling list), which Android
draws in the launcher's own process; it is not a `Component` tree. A tap opens the app at a path (`WidgetTap.Open`,
answered as a link) or runs an action in the background (`WidgetTap.Action`), after which the widget is drawn again.
The other platforms have none yet: there `Widgets.placed` is empty and the rest does nothing.

```scala
import everyui.widget.*

object MailWidgets extends WidgetApp {
  val inbox: WidgetKind = WidgetKind("inbox", "Inbox", "Unread mail from the accounts you choose", "",
    Set(WidgetSize.Compact, WidgetSize.Medium, WidgetSize.Large),
    choices = () => mail.accounts.map(_.map(a => WidgetChoice(a.id, a.address, "Mail accounts"))),
    defaults = offered => offered.map(_.key).toSet,
    content = request => mail.unread(request.choices).map(messages => draw(request, messages)),
    action = (request, name, args) => if (name == "refresh") mail.sync() else Task.unit)

  def kinds: List[WidgetKind] = List(inbox)
  override def prepare(): Unit = Network.origin = "https://mail.example.com"
}
```

A launcher asks for a widget with the app closed, so the kinds come from an object rather than the app's `main`, and
`choices`, `content` and `action` fetch and describe without touching the screen. They can read what the app keeps
(`Platform.secret`, `Platform.setting`, `Store`) and reach its server (`Network`) as the app does. `content` answers
within a few seconds: the widget shows what it drew last until it does. `WidgetRequest` says the size class, the
room in points (`width`, `height`: leave out what would not fit), the choices the person made for this widget in its
configure screen, whether they asked for counts only (no subjects or names), and dark mode. The app registers the
same kinds as it starts (`MailWidgets.kinds.foreach(Widgets.register)`), and redraws them as its data changes
(`Widgets.refresh("inbox")`) or the person signs out (`Widgets.refreshAll()`).

A widget can be translucent, the wallpaper showing through it as through the Pixel's own weather widget.
`WidgetKind.groundOpacity` is how opaque its ground is, from 0 (none) to 1 (the theme's surface, the default), in light
and dark alike, its corners still rounded. Its words then usually sit on cards: a `Row` or a `Column` with a `ground`,
`WidgetGround(colour, opacity, radius, padding, exact)`, is drawn on a rounded ground of a theme role
(`WidgetColour.Surface` by default, or `Raised`, `Accent` and the rest) or of an exact colour (its alpha multiplied into
`opacity`), with `padding` points of room around its parts and its tap covering the whole card. Android draws the
corners from a fixed few shapes, square, 8, 12 and 16 points (`WidgetGround.radii`), the nearest to `radius`.

```scala
val card = Some(WidgetGround(WidgetColour.Surface, opacity = 0.8, radius = 12.0))
WidgetKind("inbox", ..., groundOpacity = 0.35)                // in the kind
WidgetNode.Row(Vector(from, WidgetNode.Spacer, when), tap = Some(WidgetTap.Open("/inbox/" + id)), ground = card)
```

A tap works the same on any part of a list's row (`WidgetNode.Items`) as outside a list: a row can open the app at
its path while a tick within it runs an action with its args, with the app closed or in the background and without
bringing it forward, after which the widget is drawn again. Android gives a list's rows one tap between them, so each
part's tap is handed with it as words (`WidgetTap.extras`, read back by `WidgetTap.of`) and goes through EveryUI's
widget tap activity (`everyui.activity.WidgetTapActivity`), which shows nothing and is gone at once: it opens the app
at the path, or sends the action to the widget's receiver, which runs the kind's `action` and draws the widget again.
An activity rather than a broadcast, since the launcher starts it in the foreground and it may open the app from
there, where a receiver may not start an activity from the background (Android 10 on) unless the launcher lends it
its allowance (Android 14's `setPendingIntentBackgroundActivityStartMode`), which a launcher need not do. A tapped
part within another's tap takes the tap for itself, and the rest of the row is the row's own. Before Android 12 a list
is its first rows, unscrolled, each part's tap its own as outside a list.

```scala
val tick = WidgetNode.Row(Vector(WidgetNode.Picture(WidgetPicture.Icon(MaterialIcon.Done), 22.0, "Done")),
  tap = Some(WidgetTap.Action("tick", Map("id" -> task.id))))
WidgetNode.Row(Vector(WidgetNode.Text(task.title), WidgetNode.Spacer, tick),
  tap = Some(WidgetTap.Open("/tasks/" + task.id)))                          // one of an Items' rows
```

Taps beside each other each work too, in a list or not: a check box's row with its action beside a row of the task's
words that opens it, both on one card. A row within a row that has room to fill, a `Spacer`, a column or a row that has
either (`WidgetNode.stretches`), shares the outer row's width as a column does, so the words beside the box take the
room it leaves rather than being cut short; a row of words, pictures and buttons alone is as wide as its parts.

```scala
WidgetNode.Row(Vector(tick, WidgetNode.Row(Vector(bar, words, WidgetNode.Spacer),
  tap = Some(WidgetTap.Open("/tasks/" + task.id)))), ground = card)
```

A launcher draws a widget again over the views it has where their layouts are the same (a redraw, a resize, the app
updated), and a view keeps a tap it was given until a draw gives it another, so Android draws each tap on a frame of its
own around the part tapped, a layout used only for taps that every draw sets afresh: a part that had a tap in one draw
and none in the next has none, rather than the last one's (an open tap left on a row heard from the check box beside it,
or a compact size's tap left on the whole widget once it was drawn larger).

A kind can offer settings, each a choice of one option kept for each placed widget: its text size, how far ahead a
calendar looks. `WidgetKind.settings` is a `Vector[WidgetSetting]`, each
`WidgetSetting(key, label, options, default, note)` with its `WidgetSettingOption(key, label)`s; the configure screen
shows each as a row of chips, one lit, after the choices and before "Counts only", with `note` under it. What was
chosen is kept with the widget's setup (`WidgetSetup.settings`, by the setting's key), and `content` and `action` are
handed every one of the kind's settings in `WidgetRequest.settings`: the option chosen where it is still offered, the
setting's default where none was (a widget placed with its configure screen passed by, or kept before the kind offered
the setting) or the option chosen has since been taken away (`WidgetSetup.settled`).

`WidgetNode.Scaled(scale, node)` multiplies the size of every `Text` within it, a list's rows (which grow with their
words) and its empty words included, by `scale`, held to 0.5..2 (`WidgetNode.leastScale`, `mostScale`); a `Scaled`
within another multiplies again. Pictures, gaps and a button's words keep their size. Android's sizes at 1 are a
title's 16, the body's 14, a caption's 12 and a count's 30. A widget's text size is usually a setting applied to its
whole tree:

```scala
val textSize = WidgetSetting("textSize", "Text size", Vector(WidgetSettingOption("small", "Small"),
  WidgetSettingOption("normal", "Normal"), WidgetSettingOption("large", "Large")), default = "normal")
val ahead = WidgetSetting("ahead", "Show", Vector(WidgetSettingOption("1", "Today"),
  WidgetSettingOption("7", "Next 7 days")), default = "7", note = "How far ahead the widget looks")
WidgetKind("agenda", ..., settings = Vector(textSize, ahead))              // in the kind

def draw(request: WidgetRequest): Task[WidgetNode] = {
  val scale = request.settings("textSize") match {
    case "small" => 0.9
    case "large" => 1.25
    case _ => 1.0
  }
  events(days = request.settings("ahead").toInt).map(list => WidgetNode.Scaled(scale, tree(list)))
}
```

A kind that leaves out what would not fit (`WidgetRequest.width`, `height`) allows for its words' scale too.

The build declares them: the object, and each kind as the launcher knows it. sbt-everyui then writes a receiver for
each kind, the manifest's entries (the receivers, the meta-data naming the object, the lists' tap activity, and the
configure screen in a process of its own), each kind's `appwidget-provider`, and the shrinker's rules, and adds
EveryUI's widget layouts to the app's resources, through `everyuiAndroidManifest`, `everyuiAndroidResources` and
`everyuiAndroidRules` (the Android example above). Nothing of it is written by hand.

```scala
everyuiWidgets := Some("myapp.MailWidgets"),
everyuiWidgetKinds := Seq(AndroidWidget("inbox", "Inbox", Seq("compact", "medium", "large"),
  description = "Unread mail from the accounts you choose", preview = "@drawable/inbox_preview"))
```

`AndroidWidget(key, label, sizes, description = "", preview = "", updateMinutes = 30, configurable = true)`:

- `key`, `label`, `description` and `sizes` are the kind's own (`WidgetKind.key`, `name`, `description` and `sizes`).
  The build reads the object's kinds once it is compiled and fails where they differ, or where a kind is in one and
  not the other; an empty `description` is not compared. A key is a resource name: lower case, digits and `_`.
- `sizes` ("compact", "medium", "large") give the launcher's least size (110 by 110 points at two cells square for
  compact, 250 by 110 at four by two for medium, 250 by 250 at four by four for large) and its most.
- `preview` is a resource the widget picker shows (the app's icon where there is none).
- `updateMinutes` is how often the launcher has it drawn again unasked: 30 at least (Android's floor), or 0 for never.
- `configurable` shows the configure screen as the widget is placed (it may be passed by, with the kind's
  `defaults` and each setting's `default`) and from a long press on it (Android 12 on): the kind's `choices` by group
  with a box each, its `settings` as rows of chips, "Counts only" where `privacy`, Cancel and Done.

## With the app closed (`everyui.background`)

Some work must happen with the app closed: a message sent once there is a network, a sync every hour, a notice that
stays while something goes on with a button that pauses it, all of it put back after the device restarts. The app
names an object the platform loads by name where the app is not running, as widgets do, whose handlers hear what
the platform delivers:

```scala
import everyui.async.Task
import everyui.background.*
import everyui.push.*

object AppBackground extends BackgroundApp {
  val channel: NoticeChannel = NoticeChannel("sync", "Sync", "While syncing is paused or running")

  override def prepare(): Unit = Network.origin @= "https://example.com"   // once a process, before any handler

  override def onWork(key: String, data: Map[String, String]): Task[WorkResult] =
    Sync.run().map(ok => if (ok) WorkResult.Done else WorkResult.Retry)

  override def onNoticeAction(notice: String, action: String, args: Map[String, String]): Task[Unit] = Task {
    if (action == "pause") Ongoing.show(OngoingNotice("sync", "Sync paused", "", channel,
      Vector(NoticeAction("Resume", NoticeTap.RunAction("resume")))))
  }

  override def onRestart(reason: RestartReason): Task[Unit] = Task(showStatus())   // booted, or updated
}
```

```scala
// sbt-everyui: the meta-data naming it, EveryUI's receiver and provider, WorkManager's components, the permissions
// they need (RECEIVE_BOOT_COMPLETED, WAKE_LOCK, ACCESS_NETWORK_STATE) and the rules
everyuiBackground := Some("com.example.AppBackground")
// WorkManager and what it runs with (in EveryUILibraries.android too; the build fails without it)
libraryDependencies ++= EveryUILibraries.work
// and where the app passes them to AndroidApk.build itself: the background's rules with the app's own, and the
// archives (WorkManager's among them), whose resources are linked with their R classes written where their classes
// read them
(baseDirectory.value / "proguard-rules.pro" +: everyuiWidgetRules.value) ++ everyuiBackgroundRules.value
AndroidApk.build(..., libraries = everyuiAndroidLibraries.value)
```

A handler runs where there may be no window: it reads the settings, the secrets, the store and the network, and
never touches a component. It starts on the thread that draws (heavy work goes `Task.off`), and the platform holds its
process until it answers: about ten seconds for an action, a data push (`onPush`:
[Data pushes](#data-pushes-dataonly-backgroundapponpush-pushdata)) or a restart (longer work schedules `Work.once` and
answers), nine and a half minutes for work, which is then tried again.

- **Work** (`Work.once(key, constraints, expedited, backoff, delay, data)`, `Work.every(key, minutes, ...)`,
  `Work.cancel(key)`, `Work.pending(key)`): unique by key, kept through a restart, waiting for a network (any or
  unmetered), charging, a battery not low or the device idle. Every 15 minutes at the most often (fewer are raised to
  15). Expedited work runs as soon as it can (Android 12 on) and waits for nothing but a network. On Android it is
  WorkManager's unique work (REPLACE or KEEP as `replace` says; periodic work UPDATEd in place), made ready as the
  process starts by EveryUI's provider; WorkManager schedules it through JobScheduler, so
  `adb shell cmd jobscheduler run -f <package> <id>` runs one now (the id of its SystemJobService job in
  `adb shell dumpsys jobscheduler <package>`), and `adb shell am broadcast -a
  androidx.work.diagnostics.REQUEST_DIAGNOSTICS -p <package>` logs what WorkManager has.
- **Ongoing notices** (`Ongoing.show(OngoingNotice(key, title, body, channel, actions, tap))`, `Ongoing.clear(key)`):
  quiet, not swiped away, on a channel of the app's own, updated in place by key, from the app or a handler. An
  action runs `onNoticeAction` with the app closed (`NoticeTap.RunAction`) or opens the app at a path
  (`NoticeTap.OpenApp`); three are shown at most. From Android 14 the person may swipe one away all the same:
  `onNoticeDismissed` hears it. Android 13 and later need the person's leave first
  (`Platform.askNotificationPermission`); the small icon is the drawable `everyui_notice` where the app has one.
- **Restarts** (`onRestart(RestartReason.Booted | Updated)`): what the platform forgot, an ongoing notice above all,
  is put back here. Scheduled work needs nothing.
- **Visits** (`onVisit(VisitEvent.Arrived | Departed)`): the places the device stays at, once the app has started
  `everyui.location.Visits` with the person's leave ([With the app closed](#with-the-app-closed-locationpermitbackground-visits)).
- **Settings pages** (`everyui.SystemSettings.open(SettingsPage.App | AppNotifications | AppLocation |
  UnusedAppRestrictions | DeviceLocation)`), answered as the person comes back, and
  `SystemSettings.unusedAppRestrictions`: whether Android may take the app's permissions away and stop its work after
  months unused, which an app that depends on the background asks the person to turn off.

The web, the desktop, an Apple TV and a Roku run nothing with the app closed: `Background.supported`,
`Work.inBackground` and `Ongoing.supported` are false, nothing is shown, and `SystemSettings` answers false. Scheduled
work runs there while the app is open instead (and on Android where the build names no `BackgroundApp`), once the app
registers its `BackgroundApp` as it starts, which it does on every platform:

```scala
Background.register(AppBackground)   // in main: on Android it changes nothing; elsewhere its work runs while open
```

What is scheduled, when each is next due and when it last ran are kept in the app's settings (`Platform.setting`), so
they outlast the app: `Work.once` runs after its delay, `Work.every` at once and then every period, each in `onWork`
with the same retry and backoff as Android (and Retry after nine and a half minutes without an answer); what came
due while the app was closed runs once as it starts again, periodic work missed several times among it once, its
next a period later. Of the constraints, the network is waited for where `Platform.online` says there is none (looked
at again every 30 seconds), and an unmetered network is any network, since whether one is metered cannot be read;
charging, the battery and the device idle cannot be read there, and are taken as met. Expedited work runs as any
other. On an Apple TV it runs as far as its runtime keeps settings and timers.

## Location (`everyui.location`)

`Location.current()` answers where the device is, once, and `Location.watch(distance)` follows it as it moves until
the watch is stopped, each as a `LocationAnswer`: `Located(position)`, `LocationDenied`, `LocationUnavailable` (no
fix just now: no signal, location off, none in time; a watch goes on), `LocationUnsupported` or
`LocationFailed(message)`. A `Position` has `latitude`, `longitude` and `accuracy` (metres), and `altitude`, `heading`
and `speed` as Options, with the `time` it was fixed; `distanceTo` measures between two in metres.

```scala
import everyui.location.{Location, LocationAnswer}

Location.current().map {
  case LocationAnswer.Located(p) => map.centre(p.latitude, p.longitude)
  case other => Toast.show("No location: " + other)
}.start()

val watch = Location.watch(distance = 25.0) {      // metres from the last position heard; 0 for every one
  case LocationAnswer.Located(p) => track += p
  case _ => ()
}
// ...
watch.stop()
```

Both ask for the permission where it has not been given; `Location.permission` (a `Task[everyui.Permission]`) and
`Location.permit()` ask on their own, before a screen that needs it. `precise = false` settles for a rough, quicker fix
(the network's rather than the satellites'), and `current` gives up after `timeout` seconds (30 by default).

- **Web**: `navigator.geolocation`, over HTTPS or on `localhost`. The browser asks the person at the first request.
  A watch is `watchPosition`, whose positions `LocationWatch` filters by distance.
- **Android**: the framework's LocationManager (not Google Play services, which EveryUI does not bring): the fused
  provider where the device has one (Android 12 on), else satellites for a precise fix and the network for a rough one.
  The manifest declares both permissions, which are asked for together, so the person chooses precise or approximate.
  sbt-everyui writes them, with the location hardware not required (so Google Play still offers the app to a device
  without GPS), from `everyuiLocation`; an app may also write them by hand:

  ```scala
  everyuiLocation := Some(LocationUse())   // ACCESS_COARSE_LOCATION, ACCESS_FINE_LOCATION
  ```

  A watch gives the platform its distance too. Location turned off in the settings answers `LocationUnavailable`.
- **iPhone, iPad**: Core Location. `everyuiLocation := Some(LocationUse(purpose = "To show places near you"))` writes
  the Info.plist's `NSLocationWhenInUseUsageDescription` (and, with `background`,
  `NSLocationAlwaysAndWhenInUseUsageDescription`) in the words iOS shows in its prompt; without them iOS refuses
  without asking. (Written for iOS, not yet built on a Mac.) An app whose program never asks where it is gets no Core
  Location at all: `AppleApp.assemble` leaves the runtime's location code and its import out (its `// @needs` blocks),
  so the App Store has no reason to ask for the purpose strings (ITMS-90683).
- **Desktop, Roku, Apple TV**: none; `supported` is false and every request answers `LocationUnsupported`.

`demo=platform` finds where the device is and follows it 25 m at a time.

### With the app closed (`Location.permitBackground`, `Visits`)

An app may also learn where the device is while it is closed: in its `BackgroundApp`'s work (`onWork`), and as visits
to places (`Visits`, told to `onVisit`). It is always the person's choice, and never needed for anything else:

- **Nothing asks by itself.** Declaring the permission asks the person nothing, at install or at launch. It is asked
  only when the app calls `Location.permitBackground()`, after the person has turned the feature on.
- **`Location.backgroundPermission`** says where it stands; **`Location.permitBackground()`** asks, the location itself
  first where it has not been given. Android 10 asks in its prompt ("Allow all the time"); Android 11 and later open
  the app's location page in the settings, where the person chooses "Allow all the time", and answer as they come
  back, the grant read again (where Android no longer opens that page, after two refusals, the app's details open
  instead). An iPhone asks for "Always". The web answers as for the location itself; the desktop, a Roku and an Apple
  TV refuse.
- **With no window**, `Location.lastKnown()` (the last fix the device kept, no new one) and `Location.current()` (a fresh
  one, `timeout` seconds at most) answer once it is given, from the application's context, nothing needing the
  activity; where it is not, `lastKnown` answers None and `current` LocationDenied, and nothing is asked. The location
  while the app is open goes on working whatever the person chose.
- **Visits** are off until the app starts them (`Visits.start(VisitOptions(minMinutes, radius))`, false where the
  location with the app closed is not given), go on through the app closing, a restart and an update, and end with
  `Visits.stop()`, which stops everything: the platform's listening, the work, and anything a restart or an update
  would start again. Where the person takes the permission back, they stop by themselves, quietly, at their next
  work or as the app or the device starts again.

```scala
import everyui.location.*

// the person turns "Record the places I visit" on in the app's settings
def turnOn(): Unit = Disclosure.show(               // the app's own screen first (Google Play requires it): what it
  "Places records where you stay, even when the app is closed, so ...",   // collects, that it does so with the app
  onAgree = () => Location.permitBackground().map { allowed =>            // closed, and what for
    if (allowed && Visits.start(VisitOptions(minMinutes = 5, radius = 75.0))) placesOn @= true
    else Toast.show("Places needs the location all the time")
  }.start())

// ... and off again
def turnOff(): Unit = {
  Visits.stop()
  placesOn @= false
}

// in the app's BackgroundApp
override def onVisit(event: VisitEvent): Task[Unit] = event match {
  case VisitEvent.Arrived(v) => Places.arrived(v.latitude, v.longitude, v.arrived)
  case VisitEvent.Departed(v) => Places.departed(v.latitude, v.longitude, v.arrived, v.departed)
}
// or a position of its own from its work, every 15 minutes or more
override def onWork(key: String, data: Map[String, String]): Task[WorkResult] =
  Location.current(precise = false).map {
    case LocationAnswer.Located(p) => Places.record(p)
    case _ => ()
  }.map(_ => WorkResult.Done)
```

```scala
// sbt-everyui: ACCESS_BACKGROUND_LOCATION beside the others (declared, not asked for), which needs a BackgroundApp
everyuiBackground := Some("com.example.AppBackground")
everyuiLocation := Some(LocationUse(background = true, purpose = "To record the places you visit"))
```

- **Android's visits** are judged inside EveryUI, since Android has none of its own without Google Play services: the
  positions the device fixes for any app (the passive provider, which costs no power of its own, heard at EveryUI's
  receiver) and one fixed every 15 minutes in work (`Work.every`, which Doze may stretch) go through a dwell detector
  (`Dwell`): an arrival once fixes have stayed within `radius` metres for `minMinutes` (looked at again once a stay
  begun would be long enough), a departure at the first fix beyond it, as last seen there. So a stay is told some
  minutes late and its ends to within a quarter of an hour, where Play services' geofences and activity recognition
  would wake the app sooner; a fix rougher than twice the radius (an approximate location) cannot start a stay. The
  passive request is put back as the device starts again or the app is updated (EveryUI's BOOT_COMPLETED and
  MY_PACKAGE_REPLACED receiver, which `everyuiBackground` declares), and as the app registers its `BackgroundApp`.
- **An iPhone's visits** are the system's own (CLVisit), which wake the app as they happen; `VisitOptions` are not
  used there. (Written for iOS, not yet built on a Mac.)
- **Testing on an emulator**: `adb shell pm grant <package> android.permission.ACCESS_BACKGROUND_LOCATION` gives it
  (with the fine location granted first), `adb emu geo fix <longitude> <latitude>` moves the device, and
  `adb shell cmd jobscheduler run -f <package> <id>` runs the visits' work (key `everyui.visits`) now.

**Google Play's policy.** An app that declares ACCESS_BACKGROUND_LOCATION is reviewed for it: the Play Console's
location permissions declaration (what the feature is, why it needs the location with the app closed, and a short
video of it), a feature the person sees and benefits from, and a prominent disclosure in the app itself, shown before
the permission is asked for, separate from the privacy policy, that says what is collected, that it is collected with
the app closed (or not in use), and what for, ending in the person's consent; the system's own prompt does not count.
Apps that cannot justify it are rejected, so declare it only in the build that ships the feature. Apple asks for the
same in App Review: a purpose string that says why, and the location used only for the feature it names.

## Calls (`everyui.call`)

A `Call` puts this person in a room of a media server with others: their sound plays by itself, their cameras and
screens are drawn by `VideoTile` and `ScreenShareView`, and this person sends their microphone, camera and screen as
they choose. The app's server mints the token that lets them in and keeps whatever it knows of the room; EveryUI needs
nothing on the server. The engine is pluggable (`CallEngine`): the platform's is LiveKit's in a browser, and an app can
give a `Call` one of its own for another server.

```scala
import everyui.call.*

val call = new Call
call.state.attach {
  case CallState.Ended(CallEnd.Refused(why)) => Toast.show("Could not join: " + why)
  case CallState.Ended(_) => bar.visible @= false
  case _ =>
}
call.connect("wss://calls.example.com", tokenFromServer, microphone = true)

mute.event.click.attach(_ => call.setMicrophone(!call.microphone(), why => why.foreach(r => Toast.show(r.toString))))
camera.event.click.attach(_ => call.setCamera(!call.camera()))
share.event.click.attach(_ => call.setScreen(!call.screen()))
leave.event.click.attach(_ => call.leave())
// a click lets the sound play where the browser held it back
unblock.visible := call.audioBlocked()
unblock.event.click.attach(_ => call.startAudio())

// a tile kept for each identity while they are in the room, and taken apart once they leave
grid.children.bindMaking(call.everyone().map(_.identity))(id => new VideoTile(call, id,
  face = p => Participant(p.identity, p.shownName, avatars.get(p.identity))))
val stage = new ScreenShareView(call)
stage.visible := stage.sharing()
```

- **Who is there.** `participants` (everyone else) and `local` (this person, once in), as the room last told of them:
  `speaking` and its `level`, `microphone`, their `camera` and `screen` tracks while they send them (one turned off is
  not given, so its tile shows the face), and `quality` (excellent, good, poor, lost). `everyone` is this person,
  then the others.
- **Where it stands.** `state`: `Idle`, `Connecting`, `Connected`, `Reconnecting` (the network went; it carries on once
  the room is reached again), and `Ended(why)`: `Left`, `Removed`, `Replaced` (the same person joined elsewhere),
  `Closed`, `Lost`, `Refused(message)` (the token was not taken), `Unavailable`, `Failed(message)`. A call is joined
  once; a new `Call` joins again.
- **Sending.** `setMicrophone`, `setCamera` and `setScreen` answer why not (`MediaRefusal`: `ByPerson`, `ByPolicy`,
  `NoDevice`, `InUse`, `Unavailable`, `Failed`), and asked before the room is reached they are done once it is. Each
  source is sent once the last ask of it is answered, so a second press before the first is answered is answered on
  its own (LiveKit's second ask waited for the first's track and, where there was none, said it was sent).
  `microphone`, `camera` and `screen` say what is sent, including the browser's own "Stop sharing". A screen's sound
  is shared with it where the browser offers it (a tab's).
- **Hearing.** Every remote sound plays in a hidden `<audio>` of its own, through `MediaDevices.speaker`;
  `audible @= false` keeps them all silent, still in the call. A browser may hold sound back until the page has been
  used (`audioBlocked`): `startAudio()` from a click lets it.
- **Tiles.** `VideoTile(call, identity)` draws their camera (this person's own as in a mirror), or their face
  (`face`: an `everyui.chat.Participant`, so their picture or their letter on their colour), their name in the corner
  with a crossed-out microphone while theirs is off, and a ring (`ringColor`, `ringWidth`) while they speak; a screen
  reader hears their name and whether they are muted or speaking. `ScreenShareView(call)` shows whoever shares a
  screen first, whole inside its box, or a named sharer's. The app sizes both. `CallVideo` is the picture alone.

### Devices and permission (`MediaDevices`)

`microphones`, `cameras` and `speakers` list what the device has; `microphone`, `camera` and `speaker` choose one by
id (None is the system's own), kept on the device, and a call in progress follows a new choice at once.
`microphoneAccess` and `cameraAccess` say whether the app may use them (`Permission`, and once refused, the
`MediaRefusal`), following what calls find and what the person changes in the site's settings. A browser gives the
labels only once the person has let the page use a device, so `ask` puts its prompt up (from a click, once the person
knows what for), and the lists fill in. They are read again each time a device opens, and a device a `CallPreview`
has live is listed by the id and label its track gives, whatever the platform's own list said: a pre-join step that
names "the one chosen, else the first listed" names the camera it is showing. A "check your microphone" step is a
meter:

```scala
MediaDevices.ask(microphone = true, camera = true)(why => why.foreach(r => explain(r)))
val meter = MediaDevices.meter()              // the chosen microphone
level.size.width := 200.0 * meter.level()     // 0 to 1, -60 dB to 0 dB
...
meter.stop()
```

Safari and Firefox on Android choose no speaker (`speakersChosen` false, `speakers` empty): the sound goes where the
system sends it.

### Before joining: a preview (`CallPreview`)

A meeting's "ready to join?" page shows the person their own camera and how loud their microphone is, lets them turn
either off and choose another, and then joins with what they chose. `CallPreview` opens both as it is made, together,
under one prompt; `Call.join` takes its open tracks over and sends those very tracks, so the browser neither asks again
nor opens the device again (no light blinking off and on), and the call starts with each on or off as it was.

```scala
val preview = new CallPreview                        // startCamera = false, startMic = false to begin with one off
val picture = new CameraPreview(preview)             // mirrored, filling, rounded as the tiles; sized by the app
picture.face @= Some(Participant("guest", name))     // shown while the camera is turned off
val meter = MicLevel(preview)                        // a bar, `new MicLevel(meter.level())` for a MicMeter
val toggles = Row(12.0)(new MediaToggle(preview.micOn, DeviceKind.Microphone),
  new MediaToggle(preview.cameraOn, DeviceKind.Camera))
blocked.visible := preview.cameraState().isInstanceOf[PreviewState.Denied]
join.event.click.attach(_ => call.join(url, token, preview))
...
preview.dispose()                                    // left without joining: both closed, lights off
```

- **Where each stands.** `cameraState` and `micState`: `Starting` (the prompt may be up), `Live`, `Off` (turned off
  by the person: closed, its light off, opened again when turned on), `Denied(why)` (`ByPerson`, or `ByPolicy`),
  `NoDevice` (none plugged in, or unplugged while open: a capture the browser ends is opened again on its device first,
  as a call's sent tracks are, as Chromium ends one that gave nothing for 12 s, a program that did not run for a while
  among them), `Unavailable` (no calls on this platform), and `Failed(why)`
  (`InUse`: another app holds it). `refused` is true of the last four, and a call joined from the preview starts with
  such a device off. `level` is the microphone's, 0 to 1, and 0 while it is not live.
- **Devices.** `camera` and `microphone` are `MediaDevices.camera` and `.microphone`, kept on the device: another
  chosen while previewing is opened in place of the one open (the old one stopped first), which a browser does
  without a new prompt once the page has been let.
- **Views.** `CameraPreview` draws the picture (`cover` to fill or fit, `mirror` on by default, a radius of 12) or,
  without one, the face while the camera is turned off, else an icon with words saying why (`CallWords`:
  "call.cameraOff", "call.cameraDenied", "call.noCamera", "call.cameraFailed", worded by an app with `Words.add`, or
  `message.visible @= false` for its own); a screen reader hears it as "Your camera" and why there is no picture.
  `MicLevel` is a meter (role `meter`, "Microphone level"). `MediaToggle` is a round button, on the danger colour
  while off, heard as a switch named "Microphone", "Camera" or "Sound".
- **The hand-over.** `join` hands the preview's tracks to the room before connecting; once in the room, the first time
  the camera or the microphone is sent it is the preview's track that is published (LiveKit's
  `localParticipant.publishTrack` of the `LocalVideoTrack` and `LocalAudioTrack` the preview made with
  `createLocalTracks`), waiting for it if it is still opening. After that it is the call's: `setCamera(false)` mutes it
  (LiveKit stops the camera, its light off) and `setCamera(true)` unmutes it; leaving stops it. The preview, handed
  over, opens and closes nothing more, and its `dispose` stops nothing. The preview and the call must use the same
  engine (both the platform's by default); another engine's room closes the preview's tracks and opens its own.
- **The microphone's level** comes from an analyser on the preview's own track, not a second capture. A browser starts
  a page's sound suspended until the page is used, so the level may stay at 0 until the first click or key.

### Settings (`CallSettings`)

How this person's calls sound and look on this device, kept on it as the devices are (`everyui.call.*` in the
platform's settings: `localStorage` on the web): the microphone's processing, `noiseSuppression`, `echoCancellation`
and `autoGain` (all on to begin with), and the camera's `quality`, a `VideoQuality`. `CallSettings.current` is all of
it with the devices (`CallChoices`). A `Call` joins with it and follows a change at once; so does a `CallPreview`, so
what is set before joining is what the call sends. `CallSettings.open` puts up the dialog that sets it:

```scala
// the call bar's gear, during the call: the call's own camera and microphone, nothing opened again
bar.children += new CallSettingsButton(() => CallSettings.open(Some(call)))
// the "ready to join?" page's: the preview's own camera and microphone
page.children += new CallSettingsButton(() => CallSettings.open(preview))
// anywhere else: a camera and microphone of its own, opened as it opens and closed as it closes
CallSettings.open()
CallSettings.current.attach(c => log("sending at " + c.quality.name))
```

- **The dialog** (`CallSettingsView`, which a settings page of the app's own can hold too): the camera's picture
  (mirrored, 16:9 up to 180 high), the microphone with its level under it, the camera, the speaker with "Play test
  sound" (a short chime through the chosen speaker, as the call's sound is played: an `<audio>` on its `setSinkId`;
  `MediaDevices.testSound()` plays it for an app's own button), the three processing switches, and the quality as
  Auto, 720p, 360p and Audio only. Each change is kept as it is made; Done or Back closes it. The meter and the test
  sound stop, and a preview of its own closes (its light off), as it closes; nothing is made before it opens. The keys
  reach every part (the selects too), a screen reader hears the level in fifths rather than each flicker, and each
  select by its heading. Where a speaker cannot be chosen (Safari) the test is there alone; on a narrow screen it goes
  under the speakers. `CallSettingsButton` is a round gear drawn as a `MediaToggle`, named "Settings".
- **The processing** is the browser's getUserMedia constraints of those names (`autoGainControl` for `autoGain`). On a
  microphone already open, a preview's or a call's, it is changed with `applyConstraints` where the browser changes it
  so, which `getSettings` then says; Chrome (157) does not, so there the microphone is opened again with it
  (LiveKit's `restartTrack`): a call's sender takes the new track in place of the old, nothing published again, and a
  moment of the sound is lost. The meter follows the new track.
- **The quality** is what the camera is captured at and published with (`VideoQuality.send`, a `VideoSend`):

  | Quality | Captured and published | Beside it (simulcast) | Under strain |
  | --- | --- | --- | --- |
  | Auto | 1280x720, 1.7 Mb/s, 30 fps | 320x180, 640x360 | smaller, frames kept |
  | 720p | 1280x720, 1.7 Mb/s, 30 fps | 640x360 | frames dropped, size kept (`maintain-resolution`) |
  | 360p | 640x360, 500 kb/s, 30 fps | 320x180 | smaller, frames kept |
  | Audio only | no camera | | |

  On the web these are LiveKit's capture `resolution` and publish options (`videoEncoding`, `simulcast`,
  `videoSimulcastLayers`, `degradationPreference`). Changed in a preview, the camera is opened again at the new size;
  in a call, it is taken off, opened again at the new size and published again with its layers, so those watching
  see this person's face for a moment. A camera turned off when the quality changes is taken off and published afresh
  as it is next turned on.
- **Audio only** sends no camera. Chosen, it turns a preview's camera off (closed, its light off) and a call's off
  (taken off the room, not just muted), a call joined (`connect` with `camera = true`, or `join`) starts without one,
  and a `CallPreview` made while it is chosen starts with `cameraOn` false. Turning the camera on again (a preview's
  `cameraOn`, `Call.setCamera(true)`) goes back to Auto; choosing another quality alone leaves the camera off.
- **An engine of the app's own** hears the settings through `CallRoom.choose` (before `connect` and on each change)
  and `PreviewMedia.choose` (before the first `open`), and meters the call's own microphone for the dialog through
  `CallRoom.meter`; all three do nothing by default. A `Select` now takes `label`, what a screen reader calls it.

**Where it runs.** In a browser on a secure context (https, or localhost), and on the Linux desktop with everyui-qt-web
(below). JavaFX's desktop, Android, the Roku and the Apple TV have no engine yet: `Call.supported` is false, a call ends as it connects with `CallEnd.Unavailable`,
`MediaDevices` lists nothing, and a `CallPreview`'s camera and microphone are both `PreviewState.Unavailable`. There
`CallSettings` keeps its choices all the same (for a call should one come), and its dialog opens with "System default"
alone in each list, the camera's words saying it cannot start, the meter at 0, and no test sound.

**Shipping it.** LiveKit's browser client (livekit-client 2.23.0, the whole client in one script) comes in the
everyui-web jar under `everyui-livekit/<version>/`, copied out beside the page by `everyuiWebGuests` as hls.js is,
and loaded by a `<script src>` the first time a call connects or a preview opens, never from a CDN. A
Content-Security-Policy needs:

```
script-src 'self'; connect-src <the LiveKit server's wss: and https: origins>; media-src 'self' blob: mediastream:
```

Served somewhere other than next to the page, the web's `everyui.render.LiveKitScript.root` says where.

**On the Linux desktop (Qt).** With everyui-qt-web (either edition, either renderer) a call runs as on the web:
LiveKit's same browser client, in a page of Qt WebEngine's that is never shown, behind the same `Call`, `CallPreview`,
`MediaDevices` and `CallSettings`; `Call.supported` and `MediaDevices.supported` are true. Without the module nothing
changes from before (`CallEnd.Unavailable`). What a browser would ask the person, EveryUI asks (`CallPrompts`):

- **The microphone and the camera.** The first time a call or a preview wants them, EveryUI puts up a dialog of its
  own ("Use your camera and microphone?", Allow / Don't allow: Allow the default, with the focus and pressed by Return,
  Don't allow pressed by Escape). A let is kept on the device
  and not asked again; a refusal holds until the app runs again, and is told as `MediaRefusal.ByPerson`, as a
  browser's is. An app that asks in its own way (its onboarding, or its own policy) answers instead:

  ```scala
  CallPrompts.permission @= Some(ask => onboarding.devices(ask.microphone, ask.camera)(ok =>
    if (ok) ask.allow() else ask.refuse()))
  ```
- **A screen to share.** `Call.setScreen(true)` puts up EveryUI's picker of the screens and windows Qt WebEngine
  offers (Qt 6.7 on; before, the screen alone), Cancel with the focus; cancelled, the share is refused `ByPerson`. On
  Wayland Chromium shares through the desktop portal's ScreenCast and PipeWire, so the list holds one entry and the
  portal's own dialog chooses what is shared after it. `CallPrompts.screen @= Some(ask => ...)` chooses instead.
- **Pictures** (`VideoTile`, `ScreenShareView`, `CameraPreview`, `CallVideo`) are drawn in their boxes as an embed's
  page is: under every overlay EveryUI draws over them, taking no pointer and no focus (a click on a tile is the
  app's).
- **Sound** plays from the call's page, through `MediaDevices.speaker` (Chromium's own outputs: PulseAudio or
  PipeWire), and `audible`, mute, device choice, the meters and the speaking ring work as on the web. Nothing is held
  back until a click (`audioBlocked` stays false).
- **Shipping it.** LiveKit's client comes inside everyui-qt-web (`everyui-qt-web/call/`, served to the page from the
  app's own resources), nothing from a CDN; a Scala Native app that narrows its embedded resources keeps
  `everyui-qt-web/**`, which is always embedded. The server's `wss:` address needs no more than the network.

## Video on the web: HLS through hls.js

A `VideoView` (or an `AudioPlayer`) whose `source` is an HLS stream plays in every major browser. Where the browser
plays HLS itself AND lists its tracks (Safari, on a Mac, an iPhone or an iPad), it plays it itself. Everywhere else
with Media Source Extensions (Chrome, Edge, Firefox) hls.js plays it, loaded the first time a source needs it and
never before. It is decided by what the browser can do, not by its name:

- a source is HLS by its address (a path ending `.m3u8`, before any query), or, where the browser refuses a source
  whose address says nothing, by the type its server answers for it (`application/vnd.apple.mpegurl`,
  `application/x-mpegURL`): the server is asked once, with `headers`, and a playlist goes to hls.js;
- Chrome and Chromium (153 and 154 here) now play HLS themselves (`canPlayType` answers "maybe") but list no audio or
  subtitle tracks, so an `.m3u8` still goes through hls.js there, and `tracks` and the track choice work;
- with `headers` set, hls.js plays an HLS stream even where the browser has HLS of its own, since the browser's player
  sends no headers. hls.js sends them with every playlist, segment and key (its `xhrSetup` and `fetchSetup`). A plain
  file (an `.mp4`) is still played by the browser, which sends none: its token must be in its address.

Everything a `VideoView` does works through hls.js: `playing`, `seek`, `playhead`, `duration` (0 for a live stream),
`loop`, `muted`, `volume`, `rate`, the `ready`, `ended` and `error` events, `waiting` (on the web now for any source:
playing asked for and the element short of data), `bandwidth` (hls.js's estimate, once a segment has come),
`retrying` (a load hls.js is retrying), `diagnostics` (the level's codecs and size, the audio tracks, and the error
with no address), and `buffering` (`responsive` holds 10 s ahead, `balanced` hls.js's own 30 s, `slow` 60 s). hls.js
adapts the bitrate itself. `tracks` lists the stream's audio renditions (`audioTrack`), its subtitle renditions and
its closed captions (ids `cc<n>`, format "CC") as text tracks (`textTrack`, drawn by the browser); `languages(audio,
text)` chooses by language as the stream opens. Each source's hls.js is destroyed when the source changes, the view
is released, or it goes out of sight.

**Shipping it.** hls.js (1.7.3) comes in the everyui-web jar, under `everyui-hls/<version>/` (the script, the worker it
transmuxes in, its licence), and sbt-everyui's `everyuiWebGuests` copies it out beside the page with the other guests,
so an app's bundle that already does `IO.copyDirectory(everyuiWebGuests.value, out)` serves it with nothing more. It is
loaded by a `<script src>`, never from a CDN, so a Content-Security-Policy needs only:

```
script-src 'self'; worker-src 'self'; media-src 'self' blob: data: <the streams' origins>; connect-src <the streams' origins>
```

(`blob:` for the stream Media Source Extensions hands the element, `data:` for the empty subtitle tracks hls.js makes,
and `connect-src`, since hls.js fetches the playlists and segments itself). Served somewhere other than next to the
page, the web's `everyui.render.HlsScript.root` says where. A stream on another origin must answer CORS for the page,
and with `headers` for its preflight too (`Access-Control-Allow-Headers: Authorization`).

`demo=video` plays an HLS stream, one with alternate audio and subtitles, and an `.mp4`, with `header=` and `lang=`.

## A TV's player on the web: decodes, tracks, resume and teardown

What a TV app built on the web (LG webOS first, Samsung Tizen and Vega after it) needs of a `VideoView` to play films
and series in the app itself: the same calls as Android and the Roku, answered by the TV's own engine.

**Direct play or transcode (`Platform.decodes`).** `Platform.decodes(codec, container)` (and with `profile`, `level`,
`bitDepth`) answers a Boolean, as it always has, and now also takes a codec string as an HLS playlist or a DASH manifest
writes it (RFC 6381, read by `everyui.component.CodecString`): `avc1.640028`, `hvc1.2.4.L153.B0`, `hev1...`,
`vp09.02.51.10.01.09.16.09.00`, `av01.0.13M.10...`, `dvh1.08.06` (Dolby Vision), `mp4a.40.2`, `ac-3`, `ec-3`, `ec+3`
(Atmos), `opus`, `fLaC`, `dtsc`, `dtsh`, `dtsx`, `mlpa`. The string is read into the same fields as a server's names
(`MediaFormat`: codec, profile, level, bit depth, and now `hdr` and the string itself, `tag`), so every platform reads
it: Android asks its decoders for the profile and level, a Roku its `CanDecodeVideo`. On the web the browser is asked
exactly the string, inside the MIME type its container calls for (`everyui.render.CodecMime`):

| container | picture | sound |
|---|---|---|
| `mp4`, `mov`, `m4v`, `ts`, `hls`, none | `video/mp4` | `audio/mp4` (Opus and Vorbis in `audio/webm` unless the container is MP4; MP3 alone `audio/mpeg`; FLAC alone `audio/flac`; PCM `audio/wav`) |
| `webm` | `video/webm` | `audio/webm` |
| `mkv` | `video/x-matroska` (few engines say yes) | as `mp4`, Opus and Vorbis as `webm` |
| any other | `video/<it>` | |

Each is asked of Media Source (`isTypeSupported`, what a stream plays through) and of the element (`canPlayType`, which
on a TV is the TV's own pipeline), either one's yes a yes; VC-1, MPEG-2, WMV and WMA are a no in a browser, and a codec
not known at all is a yes (a wrong no costs a transcode nobody needed). Where the engine refuses the string written,
its family's other forms are asked before it is a no (`CodecMime.forms`): VP9 profile 0 at 8 bits as `vp9` (and `vp9`
as `vp09.00.10.08`), and Dolby Vision's sample entries swapped, `dvh1` as `dvhe` and `dva1` as `dvav` (and back), each
the same stream carried another way. webOS 3.5's Chromium 38 (an OLED55E7P, 2017) answered, as `isTypeSupported` then
`canPlayType`:

| asked | answer |
|---|---|
| `video/webm; codecs="vp9"` | true, "probably" |
| `video/webm; codecs="vp09.00.10.08"` | false, "" (so `vp9` is asked) |
| `video/mp4; codecs="dvhe.05.06"`, `"dvhe.08.06"` | true, "probably" |
| `video/mp4; codecs="dvh1.05.06"`, `"dvh1.08.06"` | false, "" (so `dvhe` is asked) |
| `hvc1`/`hev1` at level 153 in MP4 | true, "maybe" |
| `video/mp2t` with `avc1` | false, "probably" |
| `application/vnd.apple.mpegurl` | false, "maybe" (its own player plays HLS) |
| `video/x-matroska`, any codec | false, "" |
| `audio/webm; codecs="opus"` | false, "probably" |
| Opus or FLAC in MP4, `audio/flac`, `dtsc` | false, "" |

HDR is asked by name, alone: `decodes("hdr10")`, `"hlg"`, `"hdr10plus"`, `"dolbyvision"` (or `"dovi"`), and Atmos as
`"atmos"`; or as part of a codec string (a VP9 or AV1 string's transfer characteristics, 16 for PQ and 18 for HLG; a
Dolby Vision sample entry). On the web a name asked alone is what the host says it shows (`AppHost.display`), else, for
HDR10 and HLG, the screen's `(dynamic-range: high)` where the engine knows that query (it vouches for no HDR10+), else
a no (webOS 3's Chromium 38 knows no such query: unknown was a yes, and an LG said yes to HDR10+); Dolby Vision with no
word from the host is the engine's answer for its codec string; inside a codec string, HDR not said either way leaves
the answer to the codec's. Atmos is E-AC-3's (its bed plays wherever E-AC-3 does). Android asks
the display (`Display.HdrCapabilities`, Android 7 on: on a box, the television over HDMI) and needs a
`video/dolby-vision` decoder for Dolby Vision. A Roku, the Apple TV and the desktop do not say: yes.

On an LG TV the host is the TV itself (`WebOSDisplay`): webOSTV.js's `webOS.deviceInfo` where the app bundles it (its
`hdr10`, `dolbyVision`, `uhd`, `dolbyAtmos`), else the configuration service over the Luna bus as webOSTV.js 1.2 asks
it (`luna://com.webos.service.config/getConfigs`: `tv.model.supportHDR`, `tv.config.supportDolbyHDRContents`,
`tv.hw.panelResolution` "UD" or "8K", `tv.config.supportDolbyTVATMOS` or a `tv.model.soundModeType` of "Dolby Atmos"),
asked once as the app starts; HLG is read as HDR10 (LG names no flag of its own for it, and its HDR10 sets have taken
HLG since 2017's), and HDR10+ is a no wherever the TV says anything of HDR (LG has made no set that shows it). A 2017
OLED on webOS 3.5 answers `getConfigs` with `returnValue` true beside `errorCode` -2 ("Partial configs found",
`tv.model.soundModeType` missing): the configs it holds are taken. Until that answer is in (a moment after launch), HDR is the engine's.

```scala
val direct = Platform.decodes(info.videoCodec, info.container) && Platform.decodes(info.audioCodec, info.container) &&
  (!info.hdr10 || Platform.decodes("hdr10")) && (!info.dolbyVision || Platform.decodes("dvh1.08.06"))
```

What LG publishes and is widely reported, by model rather than by release (not checked on a TV here, and the same
release differs by model, so ask rather than assume):

| webOS (year, Chromium) | what plays in the TV's player |
|---|---|
| 3.x (2016–17, 38) | H.264; HEVC Main and Main 10 and VP9 on UHD sets; AAC, AC-3, E-AC-3; DTS on most; HDR10 and HLG on HDR sets, Dolby Vision on OLED and some LCDs |
| 4 (2018, 53) | as 3.x; HEVC on most FHD sets too; Atmos on OLED (E-AC-3 JOC, passed through or decoded) |
| 5 (2020, 68) | AV1 on most UHD sets added; no DTS on 2020 models |
| 6 (2021, 79) | as 5; no DTS on 2021 models |
| 22 and later (87 on) | DTS back on most; AV1 throughout; HDR10, HLG and Dolby Vision on HDR sets; HDR10+ on few if any |

`demo=decodes` logs every answer (`[ui] decodes: hvc1.2.4.L153.B0 mp4 = false`).

**Tracks.** `tracks`, `audioTracks`, `textTracks`, `audioTrack` and `captions` work on the web as on Android and the
Roku, with labels and languages, whichever player plays:

- hls.js (a browser without HLS of its own, or a stream with headers): the stream's sound renditions, its subtitle
  renditions and its closed captions (`cc<n>`, format "CC"), as before.
- The element itself (a file; an HLS stream a TV or Safari plays): its own `audioTracks` where the engine has them (a
  TV's runtime, Safari; Chromium keeps them behind a flag), and its `textTracks` of kind `subtitles` and `captions` (an
  HLS stream's WebVTT renditions, its CEA-608 captions, format "CC"; metadata left out), each id its place among them.
  A sound track of its own chosen lands where it was, playing or paused as it was: webOS 3's player starts its
  pipeline again from 0 about half a second after one is chosen in an HLS stream (and stalls and comes back a few
  seconds before in an MP4), so the place is set again as a resume's is (`ResumeSeek`, below).
  Where it plays an HLS stream without listing its sound tracks or subtitles (webOS 3 lists the sound renditions but
  no subtitle renditions), the master playlist is read once (`HlsRenditions`: the `#EXT-X-MEDIA` of the group the
  first variant names) and its renditions listed, ids their place, which is hls.js's index for them too. A subtitle
  rendition chosen is read by EveryUI, its media playlist and then its segments, each a plain WebVTT file
  (`HlsVtt`: the cues joined, as written against the stream's first timestamp), and given to the element as a
  `<track>`, as a sidecar is, the TV's player playing on as it was (its pipeline, its HDR, its place). A sound
  rendition other than the default, or live subtitles, open the stream again through hls.js where it is, with that one
  (`media: audio track 1 of the playlist chosen: opening it again through hls.js at 20 s`), and the id chosen stays the
  id: a TV's own player cannot be told a rendition. The element's own source is kept until hls.js has loaded, and kept
  for good where it cannot be: where there is no Media Source, or hls.js cannot run (`WebFeatures.hlsJs`, below),
  nothing changes and it is said; live subtitles are then shown as they stand.
- hls.js needs Chromium 47's built-ins (`Array.from`, `find` and `includes`, `Object.assign`, `startsWith`,
  `Uint8Array.from` and `slice`, `Map`, `Set`, `Promise`), and throws as it loads without them (webOS 3's Chromium 38).
  `WebFeatures.hlsJs` asks for exactly those, and where it is false hls.js is never loaded: the TV's own player plays
  HLS (LG's advice anyway), choices are made as above, and a stream given `headers` is played without them, said as it
  opens, its error saying why (`MediaError 4 (the stream's request headers were not sent: this engine's own player
  sends none, and hls.js, which does, cannot run here)`). No polyfills are shipped for it: a dozen built-ins patched in
  front of a third party's script on a 1 GB TV, a set that moves with each hls.js, for a player the TV has no need of.
- Sidecars (`sidecars`, `MediaSidecar`): now on the web too. Each file is fetched (with `headers`; from another origin
  its server must allow CORS), SubRip made WebVTT (`SubRipVtt`), and given to the element as a `<track>` of a `blob:`
  of the page's own, so neither the file's origin nor the element's `crossorigin` matters. They are listed after the
  file's own tracks, in the order given, ids `side<n>`, labelled as Android labels them (the label, else the language,
  else "Subtitles"). SubStation and picture subtitles cannot be shown by a browser and are left out (logged).
- What shows is EveryUI's choice, whatever the engine chooses of itself: webOS 3 showed a sidecar nobody chose at
  every open (its caption setting), and once two at once. The modes of EveryUI's `<track>`s (and of the element's
  own text tracks, once one is chosen) are set again as a track is added or loaded, as the list says a mode changed
  (`addtrack`, `change`), at a cue, and as the element loads.

**Subtitles drawn by EveryUI on a TV.** A TV's player draws the picture on a plane of its own under the page, through
a hole the `<video>` punches in it, and the browser's own subtitles (`::cue`) are drawn in that element, so not at
all: NaboTV on an LG E7P (webOS 3.5) had a sidecar track `showing`, its 1081 cues loaded and the right one active, and
nothing on the screen. So on a TV's host (`AppHosts`: webOS now, Tizen's and Vega's as they come) and on an engine
before Chromium 62 (`TvEngine.squashesOverVideo`), EveryUI draws them itself (`everyui.render.CueDrawing`):

- the chosen text track is `hidden` instead of `showing` (its cues still loaded and still active, drawn by neither the
  browser nor the TV), every place the choice is made: a sidecar, a playlist's subtitles read from their WebVTT, the
  element's own, a stream's captions, and hls.js's subtitles (`subtitleDisplay` off, so the one it reads is hidden);
- its active cues are drawn (`WebCues`) in a box laid right after the `<video>`, as large as it and where it is, so
  over the picture and under what follows the video (a player's controls), and before Chromium 62 a layer of its own
  as they are (`video ~ *`); drawn again at each `cuechange` and as the element plays, seeks and is moved, and
  following the video's size and place as they are set (a mini player's box, full screen), the box put back beside it
  as it moves to another box;
- each cue's words as WebVTT writes them (`CueText`): line breaks, `<i>`, `<b>` and `<u>`, a class of colour
  (`<c.yellow>`) and SubRip's `<font color>`; voices, languages and ruby as their words; timestamps and other tags
  dropped; entities read; SubRip's `{\an8}` taken out, and the cue put at the top as it says;
- placed as its settings say (`CuePlace`), where the engine has them (an older engine's cue may lack any, or say
  `middle`): `line` in lines from the top or up from the foot, or in percent with its `lineAlign`; `position`,
  `positionAlign` and `size` across; `align`; and kept 5% in from each edge. A cue that says nothing is at the foot,
  centred; several there are stacked in the order they started;
- the look, where the app gives none, is white words edged in black on a dark box, 4.5% of the video's height.

```scala
everyui.render.WebMedia.drawCues @= Some(true)    // EveryUI draws them in every browser; Some(false): the browser's own
everyui.render.WebMedia.cueStyle @= Some(CaptionStyle(Color.White, Color.Black.withAlpha(0.5), Color.Clear,
  "outline", Color.Black, 1.2))                   // the look: colours, edge and size, as Android's caption settings give
```

Both are web-only settings, heard at once by every player playing; `drawCues` is None by default (as above), and on a
desktop's or a phone's browser the browser's own rendering stays. `MediaSupport.cues` and `spoken` stay empty on the
web, as before: the cues are drawn here, not handed to the app as Android hands them.

**Resume.** `open(url, from)` starts there: hls.js is given it as its start, and the element is given it before it has
loaded (its default start). A TV's player may drop that, or a seek made before it could take one, so the time is set
again as it says more (`loadedmetadata`, `canplay`, `playing`, `timeupdate`) while it stands more than 2 s
short of it (a segment's start, a keyframe before it, is there), until it has played 2 s on from where it landed, up
to 6 times (`ResumeSeek`; `media: landing at 1260 s again, the player at 0 s (canplay)`). A seek lands the same way,
in place of any other (webOS 3 sprang back from a seek in an MP4, 30 s to about 25.6, in 2 of 3 tries; in HLS it
lands at the segment's start, 28 s of 4 s segments for 30), and so does a sound track chosen on the element's own
player. Until it has landed `playhead()` says the place asked for, so a checkpoint saved as it opens saves where the
viewer is, not the beginning, and a seek reads where it was asked to.

**Teardown.** A source changed or emptied, a view released (`release`, `dispose`) or put away out of sight: hls.js is
destroyed (and its MediaSource with it), the sidecars' `<track>`s are taken off and their `blob:`s revoked, and the
element is paused, its `src` and any `<source>` taken away, and loaded empty, which is what lets a TV's player give its
hardware decoder back; the element itself goes with its component. It is the same however often it is asked. What is
held can be counted:

- `MediaSupport.held` (every platform): the views and players with a source set and not let go;
- `everyui.render.WebMedia.held` (the web): the page's elements with a source open, and hls.js's live players.

Both are 0 once every screen that played something has been left. The memory check's VideoView case plays a clip and
fails where anything is held after a case is taken apart (`everyuiMemory.media()`), and `MediaHeldSpec` holds a screen
left and come back to twenty times to one player at most and none at the end.

**Checked** by webcheck's `PlayerCheck <page dir> <media dir> [--webos [--tv]] [--lg] [--chrome <binary>] [--rounds <n>]`, over test
media of its own served by a server of its own (an HLS stream of H.264 with two AAC renditions and two WebVTT
subtitle renditions, a VP8 and Opus WebM, a WebVTT and a SubRip sidecar, made with ffmpeg), headless and muted: the
example's `demo=decodes`, then `demo=player rounds=20` (`PlayerRounds`), a player screen entered at 20 s, its second
sound track chosen, each text track shown and then none, a seek, and left, twenty times, with nothing held after each
(no source, `<track>` or open MediaSource; every MediaSource the page makes is counted) and nothing at the end. In Chrome
157 through hls.js and, as webOS, through the browser's own HLS and the playlist's renditions; in Chromium 53 (webOS
4's engine, on the ES2015 build) and Chromium 38 (webOS 3's, on the ES 5.1 build), which have no H.264 in a snapshot
build, the WebM with its sidecars. Each round also checks that no text track shows before one is chosen, that the place
is kept through the sound track's change, and that the seek landed on the element too. `--tv` makes the element a TV's
own player as webOS 3's was seen to be: it plays the playlist itself (the WebM standing in where the engine has no
H.264), lists its two sound renditions as its own `audioTracks` and starts again from 0 half a second after one is
chosen, lists none of its subtitles (so they are read from their WebVTT), shows each `<track>` as it is added, and
springs back 4.4 s from a seek once. `--attach http://<tv>:9998 --host <this machine's address>` drives a browser
already running, a TV's inspector (`DevTools.attached`), with no stubs, the media served where the TV reaches it.
Then `demo=player cues=1` (`PlayerCues`): a sidecar of cues every other second (italics, a line break, some at the
top) read, the video moved into a mini player, the source's own subtitles read, then none, and the screen left. Where
EveryUI draws the cues (`--webos`, and any engine before 62) the chosen track must be `hidden`, each cue in the box laid
after the video at its time with its words, break, italics and place, nothing between cues, the box over the video to
the pixel after the move (before 62 a layer of its own), the playlist's subtitles drawn alike (through hls.js where
the second sound track took the stream there), nothing once none is read, and no box left after; elsewhere the track
`showing` and nothing drawn by EveryUI. `--lg` runs the browser under an LG E7P's user agent, reading `#rrggbbaa`.

```sh
env -u WAYLAND_DISPLAY xvfb-run -a java -cp "$(cat webcheck/out/classpath.txt)" everyui.webcheck.PlayerCheck \
  <example's web build, with everyui-hls/ beside it> <media dir> --webos --chrome /path/to/chrome53.sh
```

## A film's dialogue: the centre mix (`centerMix`)

A film keeps its dialogue in the centre channel of its 5.1 or 7.1, and on a television's own speakers the usual fold
to stereo sets it under the music and effects. `centerMix: Prop[Double]` on a `VideoView` (or an `AudioPlayer`) is
the centre's level in that fold, in dB over the usual, as Kodi's "Downmix: Center Mix Level" is: 0 is the usual fold,
+3 and +6 bring the voices up over the rest, and it goes from -12 to +12. It is heard at once, as it plays.

```scala
video.centerMix @= 6.0
settings.visible := video.centerMixSupported()   // hide the setting where it can do nothing
video.centerMixing.attach(on => ...)             // whether it is being heard now
```

The fold is ITU-R BS.775's (`everyui.audio.Downmix`): each side takes its own front channel whole, the centre at
-3 dB times 10^(dB/20), its own surrounds at -3 dB (7.1's side and back pairs alike), a 6.1's back centre at -6 dB to
both; the LFE is left out, as BS.775 and a Dolby decoder's Lo/Ro leave it. Nothing is normalised, so at 0 dB it is as
loud as the usual fold (a browser's own, exactly); what comes out is kept under full scale instead of clipping. It
applies only to a source with a centre among more than two channels: a stereo or mono source is untouched.

Where the output plays every channel itself (an AV receiver taking 5.1 or 7.1 as PCM) nothing is folded: the centre
is lifted in place by the same decibels (`Downmix.lift`, 10^(dB/20), a negative level lowering it), gliding over the
same 20 ms, and every other channel goes to the receiver exactly as it came, so its own bass management and room
correction work as ever. The limiter is the centre's alone, so a raised centre never ducks the music and effects
around it: it keeps the centre under -0.2 dBFS (or under what it came in at, where that was louder still) and gives
back over 0.2 s, and it only ever takes back what the centre was raised by. At 0 dB every sample passes bit for bit.
Which it is, fold or lift, is decided from what the output says it takes as PCM (`everyui.audio.CenterRoute`): two
channels folds, more (or an output that does not say) lifts.

- **Android**: the fold and the lift are done in Media3's audio path (`CenterMixer`, an AudioProcessor in the player's
  `DefaultAudioSink`, ahead of the spectrum tap, the player's volume and the loudness enhancer), on the decoded PCM in
  all its channels (16-bit or float) before Android would fold it. For the fold, a limiter the two sides share takes
  its gain down at once to what a peak needs to stay under -0.2 dBFS and gives it back over 0.2 s; a change of level
  glides over 20 ms. It folds where the sound goes out as two channels: speakers, headphones, Bluetooth, or an HDMI
  sink whose PCM profiles say two (a television; Android 13's route for media, else what is connected), and lifts for
  an HDMI sink that takes 5.1 or 7.1 as PCM (an AV receiver). A level change is heard after what the AudioTrack already
  holds.

  **Sound the output would take still encoded** (AC-3, E-AC-3, E-AC-3 with Atmos, DTS, TrueHD, passed through to a
  receiver or a television to decode) never reaches the player's audio path, so while `centerMix` is not 0 it is
  decoded here instead (`CenterGate`, the sink saying it cannot take the format while the level is not 0, so Media3
  picks the device's decoder), wherever the device has a decoder for it: AC-3 and E-AC-3 on most Android TV devices
  (E-AC-3 with Atmos as its 5.1 or 7.1 bed), AAC always, TrueHD and DTS only where a decoder is listed. The receiver
  then gets the decoded channels as multichannel PCM, the centre lifted (or, over a link that takes only two channels
  as PCM, such as ARC or optical, the fold). What is lost meanwhile is what only the receiver's own decoder makes of a
  bitstream: Atmos's height channels and objects and DTS:X's, which go as their bed, and the receiver's own Dolby or
  DTS processing; the receiver shows PCM. At 0 (the default) nothing is refused, and a receiver gets its bitstream
  exactly as before, Atmos and DTS:X untouched. A format with no decoder here stays passed through, and
  `centerMixSupported` is false for it (and for sound that can be neither decoded nor passed through).

  The switch happens where it is playing, both ways, the position kept: on the change from 0 the audio renderer
  (`CenterAudioRenderer`) takes the format it is playing as though it had just come, Media3's own way through a change
  of format mid-stream, so the next sample is decoded (or passed); the sink plays out what it holds and makes a new
  AudioTrack. Going to PCM leaves a gap of a fraction of a second; going back to the bitstream, when the level is set to
  0 again, about a second on the Google TV Streamer, as the output reopens for it (and the receiver or television
  locks onto the bitstream again). An app whose viewers step through 0 often may rather keep a small level than 0.

  It logs which: `media: centre mix: 5.1 (LRCElr) at 48000 Hz folded to stereo for HDMI` or `... lifted in 5.1 for
  HDMI of 8 channels`, `media: centre mix: decoding E-AC-3 in 6 channels here from now` and `... passing E-AC-3 in 6
  channels through as it is from now` at a switch, `media: centre mix: decoding E-AC-3 in 6 channels here for HDMI,
  rather than passing it through` or `... passed through to HDMI as it is, while the centre is at 0` (or `with no
  decoder for it here`) as each AudioTrack is made, and a second after each change `media: centre mix at +6.0 dB:
  centre in -15.0 dBFS, out left -12.1 right -12.1 dBFS, limited 0.0 dB` (lifted: `media: centre mix at +6.0 dB,
  lifted: centre in -15.0 dBFS, out -9.0 dBFS, limited 0.0 dB`).
- **Web**: a Web Audio graph (`CenterFold`): the element's `MediaElementSource`, made up to 5.1 (mono to the centre,
  stereo to the front pair), split, each channel into a side at its share, and through a soft limiter (a
  WaveShaperNode: as it is up to 0.8, then bent towards -0.2 dBFS, never reaching it) to the destination. Taking an
  element's sound into Web Audio cannot be undone, and Web Audio hears nothing of a cross-origin file that has not
  allowed the page (CORS): it plays on, silent. So nothing is taken until a level other than 0 is first asked for, and
  then only while the page may make sound, its output plays two channels, and the source is one Web Audio may hear: an
  HLS stream through hls.js (its `blob:` is the page's own) or a file from the page's origin. A file from another
  origin is not supported (`centerMixSupported` is false for it) and plays as ever. A centre heard alone for two
  seconds is taken to be mono made up and played whole on both sides; `centerMixing` turns on once a centre has been
  heard with another channel. One limit: a file from another origin that does not allow the page, played later on an
  element already taken, plays silent, and says so (`scribe.error`); an element that will play such files after a
  same-origin one is best left at 0.
- **Apple TV, iPhone, iPad** (VLCKit): not supported; `centerMixSupported` is false. VLC decodes every format it
  plays itself (AC-3 and E-AC-3 included: nothing is passed through encoded) and folds surround to stereo with its own
  fixed mixer, which has no level for the centre and no way in for one from the app.
- **Roku, desktop**: not supported; `centerMixSupported` is false and the device or JavaFX folds as it does.

`demo=centermix` plays a 5.1 file (`src=`, `centre51.mp4` beside the page by default) with buttons for -6, 0, +3, +6
and +12 dB; `db=` starts it there, `steps=1` walks 0, +3, +6 and 0 every four seconds, `then=` plays another
file twelve seconds in, and `muted=1` plays it muted (still measured where it is decoded here; a bitstream passed
through is not the player's to mute).

## Listening aids: voice clarity and night mode (`voiceClarity`, `nightMode`)

Two more aids for hearing what is said, beside the centre mix, and unlike it they work on any source, stereo and mono
as much as surround. Each is a level from 0 (off, as it starts) to 1 on a `VideoView` (or an `AudioPlayer`), heard at
once as it plays, gliding to a new level over 20 ms rather than clicking.

```scala
video.voiceClarity @= 0.5                           // the voices' band lifted, the rumble cut
video.nightMode @= 1.0                              // the loud brought down, the quiet up
settings.visible := video.voiceClaritySupported()   // and nightModeSupported: hide them where they do nothing
video.voiceClarityOn.attach(on => ...)              // and nightModeOn: whether each is being heard now
```

- **Voice clarity** (`everyui.audio.VoiceClarity`) is an equaliser of three of RBJ's filters on every channel but the
  LFE: a high-pass at 90 Hz (Butterworth, 12 dB an octave), a dip of 3 dB about 300 Hz (Q 1) and a lift of 6 dB
  about 2.8 kHz (Q 1, about an octave and a third wide), each in proportion to the level (at 0.5 the lift is 3 dB, the
  dip 1.5 and the high-pass at 45 Hz). A level rather than a number of dB, because the three go together.
- **Night mode** (`everyui.audio.NightMode`) is a compressor that hears every channel as one (the loudest of them, as
  a root mean square over 5 ms), so a burst on one side brings every channel down together and the picture of the
  sound does not move. The level sets its threshold (-20 to -30 dBFS) and ratio (1:1 to 4:1) together, with a 6 dB
  soft knee, an attack of 5 ms and a release of 200 ms, and a makeup gain that leaves what is at -20 dBFS as it was:
  at 1, dialogue at about -27 comes up 5 dB, a quiet passage at -45 up 7.5, and a full-scale burst down 15.

The order is fixed: the centre mix (folded or lifted) first, then voice clarity, then night mode, then a limiter that
keeps every sample under -0.2 dBFS (the centre mix's, for any number of channels: its gain falls at once to what a
peak needs and comes back over 0.2 s), since both can make a peak louder (`everyui.audio.ListeningAids`). With both at
0 nothing is touched: every sample passes as it came.

- **Android**: `ListeningProcessor`, an AudioProcessor in the player's `DefaultAudioSink` right after the centre mix's
  `CenterMixer` (and before the spectrum tap, the player's volume and the loudness enhancer), on the decoded PCM,
  16-bit or float, in all its channels: two where the centre mix folded, all of them where it did not. It is in the path
  whenever the sound is PCM, so either aid is heard as soon as it is asked for; at 0 it copies every byte through.
  Sound the output would take still encoded (AC-3, E-AC-3 to a receiver or a television) is decoded here instead while
  either aid is above 0, where there is a decoder for it, exactly as for a centre mix other than 0, and passed through
  again once all three are back at 0; where there is no decoder for it, `voiceClaritySupported` and
  `nightModeSupported` are false. A level change is heard after what the AudioTrack already holds. A second after each
  change it logs `media: listening aids at voice clarity 1.00, night mode 0.00: in -24.4 dBFS, out -18.5 dBFS, night
  mode +0.0 to +0.0 dB, limited 0.0 dB`, and again two seconds later, settled.
- **Web**: in the centre mix's Web Audio graph (`CenterFold`, one graph and one `MediaElementSource` for an element,
  whichever of the three asked first), between its fold and its limiter (`ListeningNodes`): voice clarity as three
  BiquadFilterNodes (the same RBJ filters) and night mode as a DynamicsCompressorNode set as close to the shared one as
  it goes, with a gain after it that makes up as the shared one does. The browser's compressor hears peaks rather than
  a root mean square, starts its knee at its threshold, looks 6 ms ahead (the sound comes 6 ms later while the graph is
  in) and quickens its release as it reduces, so its threshold is set 3 dB higher and half a knee lower: a steady tone
  settles within about 0.3 dB of the shared curve, and the timing differs a little. The rules for taking the element are
  the centre mix's: nothing is taken until a level other than 0 is first asked for, and then only while the page may
  make sound, its output plays two channels, and the source is one Web Audio may hear (an HLS stream through hls.js or
  a file from the page's origin); a file from another origin is not supported and plays as ever. A second after each
  change it logs `media: listening aids at voice clarity 1.00, night mode 0.00: in left -24.4 right -24.4 dBFS, out left
  -18.5 right -18.5 dBFS, night mode -0.4 dB and +0.0 made up, peak out -15.4 dBFS` (the browser's reduction, then the
  shared makeup).
- **Apple TV, iPhone, iPad** (VLCKit): both supported, on VLC's own filters rather than the shared ones. Voice
  clarity is VLC's ten-band equaliser (60 Hz to 16 kHz) set as near the shared curve as its bands allow (-6 dB at
  60 Hz for the high-pass, -3 at 310, +6 at 3 kHz and +2 at 6 kHz, in proportion to the level, the whole 3 dB lower),
  heard at once but not glided. Night mode is VLC's compressor set to the shared curve (threshold, ratio, a 6 dB knee,
  5 ms and 200 ms, the same makeup), which VLC puts in its chain as a source opens: a new level opens the source again
  where it had reached, a moment's break. There is no shared limiter after them.
- **Roku, desktop**: not supported; `voiceClaritySupported` and `nightModeSupported` are false.

`demo=listening` plays a stereo file (`src=`, `listening.mp4` beside the page by default) with buttons for each aid
off, at half and at full; `clarity=` and `night=` start it there, `db=` sets a centre mix ahead of them, `steps=1`
walks clarity on and off, then night mode, both, and neither, every four seconds, and `muted=1` plays it muted (still
measured where it is decoded here).

## Trick-play thumbnails (`VideoView.thumbnails`, `TrickPlayThumb`)

A scrubber of the app's own shows where it is with a thumbnail of the picture there, as the stores ask of anything
long enough to seek through (Roku's certification, 4.7: VOD over fifteen minutes). The app says where the thumbnails
are, per title, on the `VideoView`, after `headers` (they go with each request), and places a `TrickPlayThumb` that
follows the scrubber's place:

```scala
video.thumbnails @= ThumbnailSource.BifFile(item.bifUrl)          // Plex, Emby: a BIF
video.thumbnails @= ThumbnailSource.TileSheets(template, intervalMs, // Jellyfin: tile sheets, `{index}` in the template
  width, height, columns, rows, count)
val thumb = new TrickPlayThumb(video, scrubbedTo, 320.0, 180.0)    // scrubbedTo: a Val[Double] of seconds
thumb.visible := thumb.showing() && scrubbing()
```

The thumb fills its box with the frame for the place (the thumbnails' proportions are the app's to keep), keeps the
one before until the next arrives, and `showing` is false while it has none. `video.thumbnail(seconds, show)` hands
over the frame itself (`ThumbFrame`: a picture's address and which cell of it), for an app that draws it its own way.
Only the latest ask is answered, so a scrubber moved quickly shows where it stopped.

- **Tile sheets**: the n-th thumbnail is on sheet n / (columns × rows), left to right and then down; every sheet is the
  whole grid, as Jellyfin writes them. A sheet is a picture like any other, drawn at the grid's size and moved so the
  cell is in the thumb's box, which cuts it. Every platform, the Roku and the Apple TV included.
- **BIF**: its header and index are read once (one `Range` request of the first 28 KB, the index of two hours at a
  frame every two seconds, and a second for a longer one), and each frame by its own range when it is first asked for,
  then the ones either side of it; the last 24 are kept. The server must answer a range with 206 (Plex and Emby do):
  one that sends the whole file shows no thumbnails. Each platform fetches off the thread that draws: a Roku through
  the runtime's HTTP workers, each frame a file in `tmp:` shown by a Poster and deleted once let go; Android and the
  desktop on a thread of their own, the frame a `data:` picture (Android's decoded by BitmapFactory); a browser by
  `fetch` (a single range is a CORS-safelisted header, so another origin need only allow the page to read it), the
  frame a `blob:` picture. Not on the Apple TV yet: a BIF shows none there.

The parsing (`everyui.trickplay.BifIndex`) and the tile arithmetic (`everyui.trickplay.TileGrid`) are shared code, the
same on every platform. The Roku's own trick-play bar is not used: its Video has `enableUI` off, as the app's controls
are its own, and a Video's BIF fields (`SDBifUrl`, `HDBifUrl`, `FHDBifUrl`) feed only that bar and its `bifDisplay`,
which follow the Video's own fast-forward and rewind, not a place the app seeks to, and read no tile sheets.

`demo=trickplay` shows both side by side, following one place (`-10 s`, `+10 s`, `at=<seconds>`, `auto=1` walks it
and logs each frame as it is shown with the one it should be: `[ui] trickplay bif at 125s: frame 12 (wanted 12)
tmp:/everyui-range-4.jpg`); `origin=` names where `/trick/film.bif` and `/trick/tiles/{index}.jpg` are, or `bif=` and
`tiles=` the files themselves (a 20-minute film, a thumbnail every 10 seconds, 320 by 180, 5 by 4 to a sheet).

## Sound: players that take turns, and effects (`AudioPlayer`)

Every platform but one mixes as many `AudioPlayer`s as play at once. A Roku plays one Audio node at a time: a second
asked to play fails ("player: only one playing instance supported"). There they take turns
(`everyui.audio.PlayerStack`): the newest to play takes the player, and the one it took it from stops where it was and
waits; when the newcomer stops, ends or fails, the one under it plays on from where it stopped. One whose `playing` is
turned off while it waits only leaves the stack. Each hand-off is logged:

```
[ui] audio: uiMedia5 clip.mp3 takes the player from uiMedia1 questions2.mp3
[video] uiMedia1 stopped at 41 s, its place kept
[ui] audio: uiMedia1 questions2.mp3 back from uiMedia5 clip.mp3
```

On a Roku an Audio node's `playing @= false` stops it with its place kept, rather than pausing it (a paused one may
still hold the player), and plays on from there, to the second, when turned on again. A player that fails is reported
as an error nothing caught (`[error] audio: uiMedia5 failed: -5 player: … (https://…)`), so it counts in
`PerfSession.errors`; one refused the player it was just handed, the one before not yet having let it go, asks once
more a quarter of a second later before it is. Video nodes do not take turns.

**Effects** are the short sounds over everything else (a cheer, a groan, a click): `effect` set before the source.

```scala
val cheer = new AudioPlayer
cheer.effect @= true
cheer.volume @= 0.85
cheer.source @= Platform.resolvePath("/sounds/cheer.wav")   // plays now, once
cheer.source @= ""                                          // and again: through "" ...
cheer.source @= Platform.resolvePath("/sounds/cheer.wav")   // ... or `playing` off and on
```

An effect plays once each time its source is set (or `playing` is turned on), from its start, and says nothing of
its end; it never takes the player. On a Roku it is SceneGraph's SoundEffect node, which mixes with whatever an Audio
or Video node plays, and which plays **only a WAV on the device**: a file in the channel's package (`pkg:/`), or under
`tmp:/` or `cachefs:/`. Each source's node is kept loaded for the next play, the eight used last at most. Its volume is a
share of the TV's own menu volume (Settings, Audio), and where that is off an effect is silent. A Roku plays only a
few at once; one past them is logged and not played (`[video] effect … not played: too many sounding at once`).

An effect a Roku cannot mix (an MP3, an address) is reported once (`[error] audio: uiMedia3 effect https://…/fx.mp3
is not a WAV, which a SoundEffect cannot play: played through the player instead`) and played through the player in
its turn, stopping what plays there until it is done. Elsewhere it plays as any sound does, and the log says once that
a Roku could not mix it (`[ui] audio: effect … is not a WAV: a Roku plays it through its one player …`), so it is seen
while building on the desktop.

So an app ships its effects as WAVs in the Roku's package (16-bit PCM; mono at 22,050 Hz keeps a second of sound to
about 43 KB) and points its effects there on the Roku, where the other platforms may go on using the MP3s they had.
EveryUI converts nothing: the sources are only known as the app runs (often a server's files), and no decoder in the
build would see them; and the one pure-JVM MP3 decoder (JLayer, last repackaged in April 2024) is LGPL.

`demo=audio` plays a looping track, a clip that takes the player from it and gives it back, and two effects over both,
logging each step with who has the player; `unfit=1` adds an effect from an address.

## Captions: the device's setting (`everyui.text.Captions`)

`Captions.device` is the viewer's own caption setting, `Option[CaptionPreference(mode, language)]`: the mode
(`CaptionMode.CaptionsOn`, `CaptionsOff`, `CaptionsOnReplay`, `CaptionsWhenMuted`, `CaptionsAutomatic`) and the
language they are wanted in, two letters, where the device keeps one. `Captions.listen(p => ...)` hears it change
(it answers the function that stops it); `Captions.supported` says whether the platform tells at all.

| Platform | Where it comes from | Change heard | Writable |
| --- | --- | --- | --- |
| Roku | roDeviceInfo: `GetCaptionsMode()` (On, Off, Instant replay, When mute) and `GetPreferredCaptionLanguage()` | yes: Main's roDeviceInfoEvent `isCaptionModeChanged` | yes |
| Android | CaptioningManager: `isEnabled` (On or Off) and `getLocale` | yes: its CaptioningChangeListener | no |
| Apple TV | MediaAccessibility: `MACaptionAppearanceGetDisplayType` (Always On, Automatic, or off) and the first selected language | yes: its settings-changed notification (the Swift runtime is not compiled yet) | no |
| Web, desktop | none: a browser and JavaFX say nothing of it (`device` None) | never | no |

**Writing it.** `Captions.setDevice(mode): Boolean` writes the device's mode where the platform lets an app
(`Captions.writable`): only a Roku, whose certification (4.8) asks an app with captions for On, Off, On instant replay
and On mute (a Roku TV's) in its options menu. It answers false where it was not written (every other platform, and
`CaptionsAutomatic` on a Roku). What it writes is heard by `listen` as the viewer's change, and a video goes back to
the device's captions.

```scala
// the four rows of an options menu's Captions item, offered where Captions.writable
Captions.setDevice(CaptionMode.CaptionsOn)          // On
Captions.setDevice(CaptionMode.CaptionsOff)         // Off
Captions.setDevice(CaptionMode.CaptionsOnReplay)    // On instant replay
Captions.setDevice(CaptionMode.CaptionsWhenMuted)   // On mute (a Roku TV)
```

**How they look.** `Platform.captionStyle()` is the viewer's caption appearance, `Option[CaptionStyle(text,
background, window, edge, edgeColor, scale)]`, for an app that draws its own subtitles. Android reads its
CaptioningManager's user style. A Roku reads roDeviceInfo's `GetCaptionsOption` (Text/Color and Opacity,
Background/Color and Opacity, Window/Color and Opacity, Text/Effect, Text/Size), in the colours and sizes the device
draws them: its White a light grey (#B0B0B0) and Bright white white; Uniform an outline, either Drop shadow a shadow;
Extra small to Extra large as 0.69 to 1.40 of Medium. The edge colour is black. A setting left at Default is the
device's own: White words, opaque, on Black, opaque, with no window. It is None where every one is at Default, the
video's own look. A Roku says nothing when the style changes, only the mode, so each call reads it again: read it as a
video starts, on `listen` and as the app comes back. The Apple TV, the web and the desktop answer None.

**A video's captions** are `captions: Prop[TextChoice]` on a `VideoView` (or an `AudioPlayer`):

- `TextChoice.TextFromDevice` (what it starts as): the device's setting decides, by `Captions.choose`: captions on,
  the track in its caption language, else the first; off, none. A text language asked for through `languages` that
  the stream has is the app's choice over it. Where the device says nothing (a browser, the desktop), none.
- `TextChoice.TextOff`: none, whatever the device says.
- `TextChoice.TextTrack(id)`: that track, whatever the device says.

A choice holds for every source the view plays after, until another is made; a change the viewer makes to the device's
setting while it plays is theirs, and puts it back to `TextFromDevice`.

```scala
video.captions @= TextChoice.TextTrack(track.id)
video.captions @= TextChoice.TextOff
video.captions @= TextChoice.TextFromDevice
```

`textTrack: Prop[Option[String]]` is the same choice as an id, kept for code written before `captions`, and mapped both
ways: **None is `TextFromDevice`** (the device decides, which may well show captions), `Some("")` is `TextOff`, and
`Some(id)` is `TextTrack(id)`. So `textTrack @= None` does not turn captions off: say `TextOff`.

**A file played whole over the network, on Android.** Choosing a sound track (`audioTrack`) or one of the file's own
text tracks while a file is played whole over http(s) (an MKV direct-played from Plex; not HLS or DASH) reopens it
rather than switching in place: the player stops, every connection it held is closed, and half a second later
(`TrackReopen.settleSeconds`) the file is asked for again with the track chosen, from where it stood, still playing or
paused, the other choices kept (`media: <address> reopened at <ms> for the audio track chosen`). Switched in place,
Media3 may load the file again from where it is (a passthrough device's audio output that cannot follow the switch is
recovered that way), and a server still holding the first response can leave the new request unanswered until the
stall watch gives up; a fresh open plays. Turning text off, and a sidecar subtitle, switch in place as before, and so
does a file on the device. Expect a second or so of buffering at the switch.

- **Roku.** Captions are drawn by the device's caption mode, which a channel's `globalCaptionMode` writes and which
  outlives the channel. As Roku's closed-caption guidance and its certification (4.8) have it, the app's choice is
  that setting: `TextTrack` writes it On (and picks the track), `TextOff` writes it Off, and neither is put back
  afterwards; `TextFromDevice` leaves it as the viewer set it, On replay and When mute to the Video node. The choice is
  put to each source as it opens and again once it plays. Each is said on the console: `[captions] <video> the
  device's, mode On, language 'en', track 't2'` or `[captions] <video> chosen '<id>', device mode Off, ...`,
  `[captions] device mode Off written On`, `[captions] device mode set <mode> by the app: true`, and `[captions]
  device mode now <mode>` as the viewer changes it.
- **Android.** The choice is the app's alone (CaptioningManager cannot be written). With `TextFromDevice`, the device's
  caption language is told to the track selector (a track in it reads from the start) and, once the tracks are known,
  the first text track stands in where none is in it; with the device's captions off, a track the file flags as its
  default is not read for that alone (forced subtitles still are).
- **Web, desktop.** No device setting: `TextFromDevice` reads none.

`demo=captions` shows the device's setting as it changes, over a video whose first button steps `captions` through the
device's, none and each track, and whose second writes the device's mode where it may (`src=<stream>`); it logs
`captions device <mode> <language>`, the rule's choice once the video is ready, and `captions setDevice <mode>
<written>`.

**A source changed as it opens, on Android.** A player let go (a new `source`, `""`, the view released) is silent
before it is stopped: its volume 0, paused, and its AudioTracks silenced and paused from the main thread, so a release
that Media3 cannot finish in its half second (its thread busy making a decoder, as a SHIELD's can be for seconds) is
never heard. It is kept until its own thread has released it (`media: <address> not released in 500 ms … kept,
silent`, then `… released <s> s after it was let go`), and its timeout is not an `error` on the source that follows.

## Web builds: JavaScript, WebAssembly, or both

The `sbt-everyui` plugin builds a web app as JavaScript, as WebAssembly, or as both, with a loader in the page that
runs the WebAssembly build where the browser can and the JavaScript one elsewhere. The WebAssembly build runs heavy
layout and data work 2.5 to 3.7 times faster (the DataWrangler dashboard, measured). It downloads about as many
bytes, so it does not open any sooner.

`project/plugins.sbt`, beside Scala.js:

```scala
addSbtPlugin("com.outr" % "sbt-everyui" % "0.1.0")
```

(EveryUI's own build compiles the plugin's sources into its meta-build, `project/plugins.sbt`; an app takes the
published plugin.)

It is on every Scala.js project. The app chooses with `everyuiWebTarget`, and its bundle task writes what
`everyuiWebScripts` links for it, with the page, which loads the app with `<script src="main.js"></script>` (`/main.js`
too):

```scala
lazy val app = project.in(file("app"))
  .enablePlugins(ScalaJSPlugin)
  .settings(
    // ... as in sbt, above
    everyuiWebTarget := WebTarget.Both,
    webBundle := Def.uncached {
      val out = baseDirectory.value / "out"
      IO.delete(out)
      everyuiWebScripts.value.writeTo(out, baseDirectory.value / "index.html")
      // ... fonts, icons
      out
    }
  )
```

| `everyuiWebTarget` | What `writeTo` writes | Where it runs |
|---|---|---|
| `WebTarget.Js` (the default) | `main.js`, loaded as it always was | every browser |
| `WebTarget.Wasm` | `wasm-<hash>/` and `everyui-loader.js` | a browser with WasmGC, exnref and the JS string builtins; elsewhere the console says what it lacks, and nothing runs |
| `WebTarget.Both` | `main.js`, `wasm-<hash>/` and `everyui-loader.js` | WebAssembly where the browser can, JavaScript elsewhere |

`sbt 'set app/everyuiWebTarget := WebTarget.Js' app/webBundle` builds one another way, without editing the build.

`everyuiWebStage` says how far both builds are linked: `WebStage.Full` (the default) is `fullLinkJS`, a release;
`WebStage.Fast` is `fastLinkJS` for main.js, and the WebAssembly build linked with `fastLinkJS`'s configuration, for
development: `sbt 'set app/everyuiWebStage := WebStage.Fast' app/webBundle`. A fast build is not minified (over the
wire, main.js a third larger and main.wasm twice the size, and both run slower), so the bundle task's log says which
it is: `[sbt-everyui] web bundle: fast link (development)` or `full link (release)`. On the example app the link
itself is 1.0 s fast against 1.4 s full for main.js, and 0.9 s against 1.3 s for main.wasm, out of about 6 s for a
bundle after a one-line change, so most of a web build's time is elsewhere.

`everyuiWebGuests` is the web guests' files out of their modules (`everyui-monaco/<version>/`,
`everyui-terminal/<version>/`, and everyui-web's own `everyui-hls/<version>/`), a directory to copy next to the page:
`IO.copyDirectory(everyuiWebGuests.value, out)`. `everyuiWebFonts` is EveryUI's fonts out of the everyui-web jar, with
the app's own (`everyuiAppFonts`), a directory the faces are taken from (below), or, for a page that writes its own
`@font-face` rules, to copy as `fonts/`. Both are `everyui.sbt.ModuleFiles`, which a build without the plugin can call
itself.

An app with a face of its own (`Faces.register`) names its font files in `everyuiAppFonts`, and `everyuiWebFonts` (and
`everyuiFonts`, for the other platforms) copies them in beside EveryUI's. A file with the name of one of EveryUI's
(`OpenSans-Regular.ttf`), or two of the app's with one name, fails the build, naming each, rather than one font quietly
taking another's place.

The JavaScript build is the project's own `fullLinkJS`, as its `scalaJSLinkerConfig` sets it (a script, or an ES
module). The WebAssembly build (`everyuiWasmLinkJS`) links the same code with that configuration made an ES2022
module with `useWebAssembly`, into `target/everyui-wasm`; `Both` links twice, so a bundle takes longer. Every script's
URL carries a hash of its contents, so a new bundle is a new URL no browser serves from its cache. `writeTo` answers a
hash naming the build, which `WebApp.write` takes as its `version`.

The loader (`everyui.sbt.WasmLoader`):

- runs the WebAssembly build where the browser has WasmGC, exception handling with exnref, and the JS string
  builtins (it tests the browser for each, not its name), and the JS build everywhere else;
- falls down to the JS build if the WebAssembly one fails to start, clearing what it put in `#app`;
- takes `?wasm=false` (or `?wasm=true`) in the page's URL to choose, whatever the browser has, after a hash route
  (`#/runs?wasm=false`) too;
- says in the console which build it loaded and why (`[everyui] loading the WebAssembly build v…: …`, then
  `[everyui] running the …`).

`Platform.build` (`"wasm"` or `"js"`) says which build runs, and so does `window.everyuiBuild` where the loader is in
the page.

The server must send `main.wasm` as `application/wasm` (spice does), and a Content-Security-Policy must allow
`'wasm-unsafe-eval'`. Source maps are not copied; a browser asks for them only with its developer tools open.

### The faces (`everyuiWebFaces`)

An app declares the faces it draws with in its build, EveryUI's and its own, and the build ships each the way a
browser fetches least and writes the page's `@font-face` rules and preloads for them. `everyuiWebFaceFiles` writes
them, once the scripts are written (it reads the icons out of them):

```scala
everyuiAppFonts := Seq("Light", "Regular", "Medium", "Bold").map(w => baseDirectory.value / "fonts" / s"Roboto-$w.ttf"),
everyuiWebFaces := Seq(
  WebFace("Roboto", 300, "Roboto-Light.ttf"), WebFace("Roboto", 400, "Roboto-Regular.ttf"),
  WebFace("Roboto", 500, "Roboto-Medium.ttf"), WebFace("Roboto", 700, "Roboto-Bold.ttf").later,
  WebFace.MaterialIcons, WebFace.RobotoMono),
webBundle := Def.uncached {
  val out = baseDirectory.value / "out"
  IO.delete(out)
  everyuiWebScripts.value.writeTo(out, baseDirectory.value / "index.html")
  everyuiWebFaceFiles.value.writeTo(out)   // fonts/*.woff2, and their rules and preloads in index.html
  // …
}
```

A `WebFace` is the family, weight and slant the app's `Face` names (`italic = true` for an italic one), and its file
among `everyuiWebFonts` (EveryUI's and `everyuiAppFonts`). EveryUI's are `WebFace.OpenSans`, `OpenSansSemiBold`,
`MaterialIcons` and `RobotoMono`; `everyuiWebFaces` is `WebFace.bundled` (all four) unless the app says otherwise.
Each is shipped as WOFF2, cut to what the app draws (`glyphs`, a `WebGlyphs`):

| `glyphs` | What is shipped | For |
|---|---|---|
| `WebGlyphs.Scripts` (the default) | every glyph, in slices by script (`<file>.latin.woff2`, `.latin-ext`, `.vietnamese`, `.cyrillic`, `.greek`, `.other`), each rule naming the characters its slice holds (`unicode-range`); the browser fetches only the slices the words on the page need | words |
| `WebGlyphs.Reached` | only the icons main.js or main.wasm names (the characters in Unicode's private use areas there; a `MaterialIcon` the app reaches is its codepoint), in one file; none at all, and no rule, where it names none; where they also list every icon (`MaterialIcon.all` or `named` reached), the others in a second file, `<file>.rest.woff2`, never preloaded, its rule naming exactly the characters it holds (`unicode-range`), so the browser fetches it only when it first draws one of them, and draws them blank till then (`font-display: block`) | an icon face drawn by codepoint (`WebFace.MaterialIcons`) |
| `WebGlyphs.All` | every glyph, in one file (a CFF face, `.otf`, is always shipped so) | anything else |

With `everyuiWebFaceTrueType := true` each file is also written as TrueType (OpenType for a CFF face) beside it,
named in its rule after the WOFF2 (`src: url(x.woff2) format('woff2'), url(x.ttf) format('truetype')`), for an
engine that reads no WOFF2 of today's: webOS 3's Chromium 38 fails the WOFF2 and fetches the TrueType, any other
browser only the WOFF2. A TV's package carries both.

A slice keeps every glyph's number and the face's layout tables, so kerning, ligatures and accents are the whole
face's within it; the combining accents are in every slice, so a letter and its accent are drawn from one file. A
pair of letters from two slices (Ł and ó in "Łódź") is not kerned, as with any face served in slices. On Linux, where
the browser hints faces itself (FreeType's autohinter), a slice or icon file is hinted from what it holds, so its
edges can differ by a shade from the whole face's; the outlines and advances are the face's own.

A face at the `start` (the default) is preloaded with the page (its Latin slice, or its one file) and waited for before
the first frame; one declared `.later` is fetched only when words on the page are drawn in it, and never waited for,
so a face the app declares but does not draw costs nothing. The runtime reads which is which from
`<meta name="everyui-fonts">`, which the build writes beside the rules. A face the app registers (`Faces.register`)
that the build declared is the page's already; one it did not is loaded from `fonts/<file>` as before, and the console
says so. A page that still writes an `@font-face` rule for a family the build declares fails the build, since that face
would be fetched twice: take the page's rules out.

Measured on NaboTV (six Roboto faces of its own, four at the start, with Material Icons; Open Sans, Roboto Black and
italic, and Roboto Mono later): the faces fetched at the start went from 643 KB (whole TrueType, brotli) to 139 KB
(Material Icons 16 KB for its 270 icons, a Roboto Latin slice 29 to 30 KB), and the first words on a cold load over
"Slow 4G" with the CPU four times slower from 22.5 s to 13.5 s (the median of five runs each).

Measured on the example app with `MaterialIcon.all` reached (`demo=icons`, a release build, in headless Chrome): the
faces fetched at launch went from 172 KB to 46 KB, Material Icons from 133 KB (every icon) to 6.7 KB (the 108 its code
names), and the page's whole launch from 1,012 KB to 887 KB; the rest of the icons (130 KB) came in one request once
"Show all icons" drew the first of them, the icons keeping their 24-pixel boxes while it loaded.

To move a page that writes its own rules: take its `@font-face` lines out, name the app's faces in `everyuiWebFaces`
(and their files in `everyuiAppFonts`), and in the bundle task write `everyuiWebFaceFiles.value.writeTo(out)` after the
scripts in place of copying `everyuiWebFonts` to `out / "fonts"`. `everyui.sbt.WebFaces` is the same for a build
without the plugin: `WebFaces(fontsDirectory, faces).writeTo(out)`.

### Behind a CDN: `WebBundle.seal`

A bundle served through a CDN is sealed, so that everything but `index.html` can be cached for good and a new
release is never served stale. `WebBundle.seal(out)` is the bundle task's last step, once everything is in `out`:

```scala
webBundle := Def.uncached {
  val out = baseDirectory.value / "out"
  IO.delete(out)
  everyuiWebScripts.value.writeTo(out, baseDirectory.value / "index.html")
  everyuiWebFaceFiles.value.writeTo(out)
  IO.copyDirectory(everyuiWebGuests.value, out)
  // l10n, images, WebApp.write, …
  WebBundle.seal(out)
  out
}
```

- Every directory at the top of `out` (`fonts/`, `l10n/`, `images/`, `everyui-hls/…`, the WebAssembly build's
  `wasm-…/`) moves under `a/<hash>/`, the hash being of all the files in them. Dot directories (`.well-known`) stay,
  and so do those named in `seal(out, keep = Seq("docs"))`.
- The scripts the staging wrote are named by a hash of their bytes: `main.<hash>.js`, `everyui-loader.<hash>.js`,
  `webapp.<hash>.js`.
- What names them is rewritten: `index.html` (its script tag, `url(fonts/…)`, an icon's `href`), the loader, and
  `manifest.webmanifest`'s icons: a path straight after a quote or `url(`, with `./` or `/` before it or nothing.
- The page names the one base for the runtime, `<meta name="everyui-assets" content="a/<hash>/" data-dirs="…">`, and
  everything everyui-web loads by path goes through it (`everyui.render.WebAssets`): fonts, translations
  (`Strings.source`), pictures (`Platform.resolvePath`), hls.js, and the web guests' scripts (Monaco, the terminal).
  The main script's own bytes are not touched.
- `index.html` and the other files at the top (`sw.js`, `manifest.webmanifest`, a favicon, `robots.txt`) stay where
  they are, to be revalidated. The service worker's cache (`WebApp.write`) is named by the bundle's hash.
- Last, every text file is compressed beside itself, Brotli and gzip ([below](#compressed-once-at-the-build-webbundleprecompress)).
- `web-assets.json`, beside `index.html`, lists what may be cached for good, for the host's
  `Cache-Control: public, max-age=31536000, immutable`, and what is to be revalidated (`no-cache`):

```json
{
  "version": "5d0c3e8a41f2",
  "immutable": ["a/3f2a9c01be47/", "main.9b1e0d6c22a4.js", "everyui-loader.71c4a5e0f3d8.js"],
  "revalidate": ["index.html", "manifest.webmanifest", "sw.js", "web-assets.json"]
}
```

A path ending in `/` is a prefix. `seal` answers the bundle's hash. Paths are relative to the page's base, so a
single-page host that answers a deep route (`/some/deep/path`) with `index.html` needs `<base href="/">` in it. A
bundle that is not sealed is staged exactly as before, and the runtime finds its files where it always did.

### Compressed once, at the build: `WebBundle.precompress`

`seal` ends by compressing the bundle: beside every text file (`js`, `mjs`, `wasm`, `css`, `html`, `arb`, `json`,
`svg`, `ttf`, `otf`, `txt`, `xml`, `webmanifest`) it writes `<file>.br` (Brotli at quality 11, its best) and
`<file>.gz` (gzip at level 9), each only where it is smaller. A bundle that is not sealed calls
`WebBundle.precompress(out)` itself as its last step; `seal(out, compress = false)` leaves it out, for a development
build, where Brotli's best over an unminified main.js takes seconds (NaboTV's 20 MB one, about 20). WOFF2 and pictures
are compressed already. Brotli is brotli4j (Google's encoder, natively; the plugin brings it).

A server compressing as it answers can afford only a fast setting: NaboTV's main.js is 1,305 KB at Brotli 11 against
1,892 KB at about 4 and 2,196 KB at gzip 9. So the host sends the precompressed file in the original's place to a
browser that takes it (browsers ask for `br` over HTTPS and from localhost), with `Content-Encoding: br` (or `gzip`),
the original's `Content-Type`, and `Vary: Accept-Encoding`; `web-assets.json`'s paths are the requests', and a file's
`.br` and `.gz` are cached as it is. Most hosts do this by configuration:

- nginx: `brotli_static on;` (the ngx_brotli module) and `gzip_static on;`.
- Caddy: `file_server { precompressed br gzip }`.
- Apache: rewrite to the `.br` where `Accept-Encoding` has `br`, with `Content-Encoding` set on `.br` files.
- A CDN in front of an origin: the origin serves the variants as above and the CDN keeps them by `Vary`; one that
  stores the files itself (S3 with CloudFront, say) is given each `.br` under the original's name with
  `Content-Encoding: br` in its metadata, or compresses on its own.
- Spice: EveryUI's own server (`server/`, `DirectoryPath`) sends a file's `.br`, else its `.gz`, where the browser takes
  it; an app's Spice server does the same with `Content.file(new File(file.getPath + ".br"), type)` and
  `setHeader("Content-Encoding", "br")`. Spice's Undertow leaves a response that says its encoding as it is, and
  gzips the rest as it answers.

### Web workers and wasm (0.1.92)

A web app can run a WebAssembly library (wasm-bindgen's `--target no-modules` output, say) in a dedicated worker of
its own, with Scala.js of its own in it, shipped in the bundle and fingerprinted with it. The worker is named in the
build:

```scala
everyuiWebWorkers += WebWorker("crypto",
  entry = Some("voidcraft.mls.CryptoWorker"),   // an object with main(args: Array[String])
  scripts = Seq(WebAsset(mls / "voidcraft_mls.js", "voidcraft_mls.js")),   // importScripts, in order
  wasm = Some(WebAsset(mls / "voidcraft_mls_bg.wasm", "voidcraft_mls_bg.wasm")),
  init = WasmInit.Bindgen())   // await wasm_bindgen({ module_or_path }); WasmInit.Instantiate for a module of no imports
```

and written in the bundle task once the scripts have written the page:

```scala
everyuiWebScripts.value.writeTo(out, baseDirectory.value / "index.html")
everyuiWebWorkerFiles.value.writeTo(out)   // everyui-workers/crypto/: worker.js, the glue, the .wasm, main.js
WebAsset.writeTo(everyuiWebAssets.value, out)   // any other file that is not Scala.js
WebBundle.seal(out)
```

- The worker's Scala.js is the same project's: `entry` is linked on its own from the project's IR
  (`everyuiWebWorkerLinkJS`, at `everyuiWebStage`), as a script (`NoModule`, one module, Closure where the page's full
  link has it), so it carries only what its code reaches, and none of the page.
- Its script, `everyui-workers/<name>/worker.js`, loads in order: the glue (`importScripts`), the .wasm (awaited:
  `wasm_bindgen({ module_or_path: <its URL> })`, or instantiated itself), then the Scala.js. Messages the page sends
  meanwhile are held for it; where any step fails, every ask fails with why.
- **The glue's global by its name (0.1.93).** wasm-bindgen's no-modules glue declares its global with a top-level `let`
  (0.2.130's begins `let wasm_bindgen = (function(exports) {`), which in a worker's classic script is a global binding
  reached by its name alone, never a property of `self`. 0.1.92's worker looked for `self["wasm_bindgen"]` and so
  never started real glue ("its scripts define no wasm_bindgen"); the worker's script now names it bare
  (`typeof wasm_bindgen === "function" ? wasm_bindgen : self["wasm_bindgen"]`, never `eval`, which its policy
  refuses). So `WasmInit.Bindgen(global)` must be a JavaScript identifier (`WasmInit.isGlobalName`: letters, digits,
  `_` and `$`, not a reserved word), checked as the build reads `everyuiWebWorkers`. The Scala.js side reads it as
  before (`js.Dynamic.global.wasm_bindgen`), which Scala.js also writes as the bare name.
- Each file is named in it with `?v=<hash>` of its bytes, and the worker's script so in the page (`<meta
  name="everyui-worker" data-name="crypto" content="everyui-workers/crypto/worker.js?v=…">`), so a reload never pairs a
  new glue with an old .wasm; sealed, they are all under `a/<hash>/` too, cached for good. `precompress` writes their
  Brotli and gzip copies (OpenMLS's 3.36 MB .wasm is 0.63 MB in Brotli).
- `everyuiWebAssets` are files at paths under a directory (`mls/table.bin`), sealed with the rest; the page finds one
  with `everyui.render.WebAssets.url(path)`.

The page asks the worker by bytes, from everyui-web (the web alone has workers; this is no cross-platform API):

```scala
import everyui.worker.Worker
val crypto = Worker("crypto")   // the bundle's, by its meta; Worker.at(url) for any other script
crypto.ask("encrypt", plaintext).map(ciphertext => …)   // rapid's Task[Uint8Array]
crypto.close()
```

and the worker answers with `WorkerSide.serve`:

```scala
object CryptoWorker {
  def main(args: Array[String]): Unit = WorkerSide.serve { (op, bytes) =>
    op match {
      case "encrypt" => Task(js.Dynamic.global.wasm_bindgen.call(1, bytes).asInstanceOf[Uint8Array])
      case other => Task.error(new IllegalArgumentException(s"no $other"))
    }
  }
}
```

- The bytes are moved, not copied (their buffer is transferred, and the sender's array left empty); a view of part of
  its buffer is copied first, so the rest of the buffer stays.
- Each ask has an id its reply carries back, so asks may overlap. Its Task fails (`WorkerFailure`) with the handler's
  failure or throw, where the worker cannot load or start (every ask then and after fails), where an error escapes it
  (the asks waiting fail), and on `close`.
- `WorkerSide.wasm` is what the .wasm's start answered (its exports), `WorkerSide.wasmUrl` its URL, `WorkerSide.name`
  the worker's.

#### The manifest and the policy

`seal` writes `bundle-manifest.json` beside the page (`WebBundleManifest.write(out)` for a bundle not sealed): every
file a host serves, with its size, SHA-256 (hex, and `sha256-<base64>` as SRI and CSP write it), `Content-Type`
(`application/wasm` for a .wasm), role (`page`, `service-worker`, `worker`, `worker-script`, `wasm`, `script`,
`frame` (0.1.93, below), `asset`), worker and whether it is immutable; the page's inline scripts by their hashes;
the workers; and the build's `fingerprint`, the SHA-256 of the listing (each file's path, a space and its hex SHA-256,
a line each), which anyone with the files can work out again. Only the manifest and the `.br`/`.gz` copies (which
decode to a listed file) are not in it.

A server reads it with everyui-seo (plain Scala, JVM) and answers each file with what it says:

```scala
import everyui.seo.{BundleManifest, BundlePolicy, BundlePolicyOptions}
val manifest = BundleManifest.read(bundleDir)   // and manifest.check(bundleDir): what differs on disk
BundlePolicy.headers(manifest, request.path)    // a bundle file's: type, nosniff, Cache-Control, its policy
BundlePolicy.pageHeaders(manifest)              // the page, wherever it is answered (an app route too)
```

For a typical bundle (main.js, a worker `crypto` with a .wasm, no inline script) the policies are:

```
page:   script-src 'self'; worker-src 'self'; style-src 'self' 'unsafe-inline'; object-src 'none'; base-uri 'self'
crypto: default-src 'none'; script-src 'self' 'wasm-unsafe-eval'; connect-src 'self'
```

- Nothing may evaluate text as code: `'unsafe-eval'` is in no policy, and `BundlePolicyOptions` refuses it.
  `'wasm-unsafe-eval'` (compiling WebAssembly) is only in a worker that starts a .wasm, and in the page only where the
  app itself is built as WebAssembly (`WebTarget.Wasm` or `Both`). An inline script of the page is allowed by its hash
  alone.
- **pdf.js is a worker of its own (0.1.93).** A PdfView's pdf.js (everyui-pdfjs/<version>/) carries three image
  decoders as .wasm (`jbig2.wasm`, `openjpeg.wasm`, `qcms_bg.wasm`). pdf.js 6 fetches and compiles them inside its own
  worker, `pdf.worker.min.mjs`, which the page starts (`new Worker(…, { type: "module" })`); its page module,
  `pdf.min.mjs`, compiles no WebAssembly. 0.1.92's manifest listed them as nobody's, so `pageWasm` was true and the
  page took `'wasm-unsafe-eval'`. The manifest now lists `pdf.worker.min.mjs` as the worker `pdfjs`'s script and
  `wasm/` as its files (the decoders, their JavaScript fallbacks), so `headers` serves its script with
  `BundlePolicy.worker(manifest, "pdfjs")` (`default-src 'none'; script-src 'self' 'wasm-unsafe-eval'; connect-src
  'self'`, which its fetches of CMaps, fonts and decoders need) and the page has none. Where the worker cannot start,
  pdf.js runs its code in the page instead, where the decoders are refused and their JavaScript fallbacks used
  (slower, nothing broken); there is no flag to give the page WebAssembly for it. `pageWasm` counts only a .wasm of no
  worker. A server that answers `pdf.worker.min.mjs` itself, not through `headers`, gives it that policy. An app
  cannot name a worker of its own `pdfjs`.
- **A worker's policy is its own**: a worker started from a script of the page's origin is held to the
  `Content-Security-Policy` of that script's response, not the page's. So `everyui-workers/<name>/worker.js` must be
  served with `BundlePolicy.worker(manifest, name)` (which `headers` gives it). Its glue and Scala.js need
  `Content-Type: text/javascript`, its .wasm `Content-Type: application/wasm` (`WebAssembly.instantiateStreaming`
  refuses any other; the worker falls back to compiling from the bytes, slower, with a warning) and all
  `X-Content-Type-Options: nosniff`.
- `BundlePolicyOptions` adds the server's own: `scriptSources`, `workerSources` (`blob:` for Monaco's workers, which an
  encrypted view should rather do without; EveryUI's busy timer falls back to the page's own where blob workers are
  refused), `styleSources` (`'self' 'unsafe-inline'` by default: the faces' rules are inline and the runtime makes
  style elements as it runs), `workerConnectSources` (`'self'`), and `extra` directives (`img-src`,
  `connect-src`, `frame-ancestors`, …), which the bundle does not govern.
- `isolated = true` (off by default) adds `Cross-Origin-Opener-Policy: same-origin` and
  `Cross-Origin-Embedder-Policy: require-corp` to the page, `Cross-Origin-Embedder-Policy: require-corp` to each
  worker's script (a worker of an isolated page must say so itself) and `Cross-Origin-Resource-Policy: same-origin`
  to every other file, for `SharedArrayBuffer` and `Atomics.wait` between the page and its workers. It cuts the page
  off from a window it opens and from any other origin's picture or script that does not say it may be embedded.
- The host still says how it encodes a file (`Content-Encoding`, `Vary: Accept-Encoding`), as above.

#### A WebView's own HTML under the page's policy (0.1.93)

A document the page makes from its own text, a `blob:` or `data:` address in a frame or a `srcdoc`, is held to the
page's Content-Security-Policy as well as its own: the browser has it inherit the policy of the document that made it.
So under `script-src 'self'` a WebView showing HTML the app made (sandboxed with `allow-scripts`, its own `<meta
http-equiv="Content-Security-Policy">` and a `<script nonce=…>` to say its height) has that script refused, whatever its
own policy allows. Adding `'unsafe-inline'` to the page's `scriptSources` lets it through only while the page has no
inline script: with a hash in `script-src` a browser ignores `'unsafe-inline'`. A policy that is a static file of the
server's cannot know a frame's nonce either.

The way out is a frame the page did not make, the frame host: everyui-web carries a small page of its own,
`everyui-frame/frame.html`, which `everyuiWebGuests` copies beside the page with pdf.js and the rest and the manifest
lists with the role `frame`; `BundlePolicy.headers` answers it with the frame's own policy, never the page's. The app
opts in, on the web, before any such view shows:

```scala
WebView.frameHost = Some(WebView.frameShell)   // or the address of a route the app's server answers with the page
```

From then on a WebView sandboxed with `allow-scripts` and without `allow-same-origin` (`WebView.framed` says which)
whose `source` is HTML the app made (a `blob:` address, or `data:text/html`) is shown through it:

1. the page reads the HTML from its own address (its `Content-Type` HTML or none; anything else, or one it cannot read,
   loads as it is);
2. the frame loads the frame host with a token of 128 random bits in its fragment (`frame.html#<token>`), which is
   never sent to the server, so the frame host's response holds nothing of the app's and may be cached;
3. the frame host posts `{ everyuiFrame: "ready", token }` to its parent; the page, hearing its own token from its own
   frame, posts back `{ everyuiFrame: "show", token, html }`; the frame host takes it only from its parent with its
   token, writes it over itself (`document.open`, `write`, `close`) and says `shown`, which is the WebView's `loaded`
   and `painted`. A frame that loads again (moved, its sandbox changed) says `ready` again and is handed the HTML again;
   a page the frame was taken to (a link) knows no token and is handed nothing.

The HTML never leaves the device (an encrypted conversation's stays end-to-end), and nothing is kept for it on the
server: there is no store and no upload, the frame host is a static file. It runs in the frame's own window under the
frame host's policy and its own `<meta>` one, both, so its nonce'd script runs and nothing else of it does. It is
heard (`hearSandboxed`) and asked (`ask`) as any sandboxed page is, from the same window.

The frame host's policy (`BundlePolicy.frame`, its headers `BundlePolicy.frameHeaders`, for a server that answers it at
a route of its own) by default:

```
default-src 'none'; script-src 'unsafe-inline'; style-src 'unsafe-inline' https:; img-src data: blob: https:;
media-src data: blob: https:; font-src data: https:; base-uri 'none'; form-action 'none'; frame-ancestors 'self';
sandbox allow-scripts allow-popups allow-popups-to-escape-sandbox allow-downloads
```

with `Content-Type: text/html`, `nosniff`, `Cache-Control: no-cache` (sealed or not: its policy is in its headers),
`Referrer-Policy: no-referrer`, and where `isolated` `Cross-Origin-Embedder-Policy: require-corp` and
`Cross-Origin-Resource-Policy: same-origin`, which a frame of an isolated page must say itself.

- It is the outer bound of every such HTML's own policy, which narrows it. Its scripts are `'unsafe-inline'` alone and
  fixed: the frame host's own script is inline, and the HTML's own policy says which of its inline scripts run (by
  nonce or hash), as a hash here would make the browser ignore `'unsafe-inline'`. `'unsafe-eval'` is refused.
- Its `sandbox` directive keeps it in an origin of its own (opaque) wherever it is loaded, even outside a sandboxed
  iframe; the WebView's own `sandbox` narrows the flags again. `FramePolicyOptions` (`BundlePolicyOptions.frame`)
  changes the flags (never `allow-same-origin` or a top navigation; always `allow-scripts`), `imgSources`,
  `mediaSources`, `fontSources`, `styleSources`, `connectSources` (none by default), `ancestors` (`'self'`; the page's
  origin where the frame host is another's) and `extra` directives, which take the place of the frame host's own of
  the same name (`"form-action" -> "https://example.com"`), but not its `script-src`, `sandbox` or `default-src`.
- The page's own policy needs nothing for it: `frame-src` falls back to `default-src`, which the page's policy does not
  set. A server that sets `default-src` in `extra` adds `frame-src 'self'` (or the frame host's origin), and one that
  sets `connect-src` adds `blob:` and `data:`, which the page reads the HTML from.
- Without `frameHost` nothing changes: the HTML loads as it is, under both policies, as in 0.1.92.

`sbt workerPage/workerCheck` (webcheck/worker-page) runs two workers, one through a stand-in for wasm-bindgen's glue
(declaring its global with a top-level `let`, as the real glue does) and one instantiating its module itself, in a
headless Chrome under these headers, isolated; holds pdf.js's .wasm, copied in with the frame host, to be its worker's;
and shows a WebView's own HTML (a blob with a nonce'd script, sandboxed with scripts alone) through the frame host under
the page's `script-src 'self'`.

### Size

The full link runs Scala.js's minifier on both builds: `everyuiWebMinify`, true by default (sbt-scalajs already
turns it on for `fullLinkJS`, so `withMinify(true)` in a build changes nothing, and `show` reports it on because it
is). `everyuiWebMinify := false` turns it off, for a readable release build.

**Closure is on by default since 0.1.45** (`everyuiWebClosure`, true): the JavaScript build's `fullLinkJS` runs Closure
Compiler after the minifier, which takes about a third more off main.js over the wire, and so changes every app's
release main.js. Turn it off with

```scala
everyuiWebClosure := false
```

It never reaches `fastLinkJS` (`WebStage.Fast`) or the WebAssembly build, which Closure cannot read, and is left off
where Scala.js refuses it: an ES module (`ModuleKind.ESModule`, and so any split into modules) and Longs as BigInts
(`allowBigIntsForLongs`). It works with the ES 5.1 link for webOS 3, whose `language_out` it follows; EveryUI's
OldChromeCheck and WebOSCheck run the example so linked in Chromium 38. Scala.js has deprecated Closure since 1.21 (the
plugin turns it on without the warning). A build that sets `withClosureCompilerIfAvailable` itself on
`Compile / fullLinkJS / scalaJSLinkerConfig` keeps what it sets. Closure takes 16 to 18 seconds to link where the
minified link takes one or two. Measured with Scala.js 1.22.0, NoModule, ES2021 (brotli -q 11, gzip -9):

| Build | DataWrangler dashboard: raw / gzip / brotli | EveryUI example app: raw / gzip / brotli |
|---|---|---|
| main.js, not minified | 5.32 MB / 634 KB / 412 KB | 7.03 MB / 805 KB / 514 KB |
| main.js, minified (`everyuiWebClosure := false`) | 3.33 MB / 487 KB / 335 KB | 4.13 MB / 606 KB / 416 KB |
| main.js, Closure (the default) | 1.07 MB / 287 KB / 224 KB | 1.40 MB / 363 KB / 284 KB |
| main.wasm, not minified | 4.39 MB / 902 KB / 663 KB | 5.85 MB / 1.11 MB / 816 KB |
| main.wasm, minified (the default) | 1.58 MB / 473 KB / 353 KB | 1.99 MB / 597 KB / 447 KB |

Linked through the plugin in 0.1.45, the example app with everything it carries (the network module, every demo) went
from 14.24 MB / 1,920 KB / 1,206 KB to 5.32 MB / 1,164 KB / 866 KB, the memory page from 5.71 MB / 811 KB / 537 KB to
2.13 MB / 491 KB / 380 KB, and thestreams.tv's app from 4.37 MB / 444 KB Brotli to 1.52 MB / 310 KB. The WebAssembly
build's own main.js adds 48 KB (7 KB brotli) to 65 KB (10 KB).

**Start-up under DevTools.** Lighthouse, PageSpeed Insights and a script driving Chrome over the DevTools protocol
(one that enables `Runtime`, as most do) make the browser keep a stack trace with source positions for every `Error`
made. The first made while main.js is still running (in `main`, before `DOMContentLoaded`) has the browser work out
positions for the whole script: on a phone (4x CPU) about 0.3 s for a 1.8 MB main.js, before anything shows. A person's
browser without DevTools pays nothing for it. Every Scala `Throwable` is an `Error` on the web, so keep them out of an
app's start (a `Try` that fails, a parse caught). reactify 4.2.4, which EveryUI carries, makes one as the first value
is made (its `Val.Unset`): that alone moved thestreams.tv's main.js-to-`DOMContentLoaded` from 0.27 s to 0.55 to 0.86 s
under its DevTools probe. The reactify after it makes none.

Serve the bundle compressed, Brotli where the browser takes it, from the files `seal` (or `WebBundle.precompress`)
wrote: that matters more than any of these. An app on `WebTarget.Both` sends most browsers the WebAssembly build, which
Closure never touches.

A minifier run over the linked main.js would take more off: esbuild took NaboTV's from 1,350 KB to 976 KB. None
runs inside sbt without a Node toolchain: esbuild and terser are Node's, and Closure Compiler (Java), given the
linked file, stops at the Unicode escapes Scala.js writes in identifiers (`_\uff3fself`), so it runs only as the
linker's own (`everyuiWebClosure`, above), which takes NaboTV's main.js from 1,350 KB to 924 KB.

## The desktop, Android, the Roku, the Apple TV and LG's TVs

Each platform is a project in the app's build that compiles the app's sources with that platform's backend artifact.
The `sbt-everyui` plugin (`project/plugins.sbt`, as for the web) does the rest: its tasks take what a build needs out
of the published artifacts, and its helpers package the app. Nothing comes from an EveryUI checkout.

```scala
addSbtPlugin("com.outr" % "sbt-everyui" % "0.1.0")
```

`everyuiVersion` is the release the plugin belongs to, so the backends are named at it. Each backend carries the
network module with that platform's side of it (Spice over `java.net.http` on the desktop, over OkHttp on Android, the
device's own transfers on a Roku and an Apple TV), so none of them wants `everyui-network`. reactify comes as its
published jar: an app does not exclude `reactify_3`.

EveryUI 0.1.80 carries reactify 4.3.0, binary compatible with 4.2.5 (every public and protected member as it was): an
evaluation, a fire and a reaction added make far less bookkeeping (an evaluation of the same two dependencies
allocates 64 bytes on the JVM, where it made 112; a value's second to 32nd reactions are added in place, where each
copied a list), and a channel's `@=` fires the event as it is, with no function made for it (an
app's own `Channel` subclass that takes events in `set` should take them in `static` too, as `ChannelGroup` does).
An app that names reactify itself should name 4.3.0, as every platform of an app takes one reactify; 4.2.6 and 4.2.7
cost every component 100 to 500 bytes more on the web, which 4.2.8 gives back. 4.3.0 adds `ReactionContext` (what is
current where a reaction was attached, made current again as it runs), which the desktop installs so that a reaction
runs in the window that attached it (`Windows on the desktop`); it costs nothing where none is installed.

EveryUI 0.1.85 carries reactify 4.3.1, which adds `Val.untracked { ... }`: what the block reads is no dependency of a
value being worked out around it. EveryUI places what a binding makes (`children := { ... new Container ... }`), sets
its motions and changes its lists (`+=`, `++=`, `-=`) that way, so a binding that makes components runs once for each
change to what it reads itself. Before, placing what it made read where each one sat: a box made with something moving
in it (a loader) had the binding depend on its own parent, and putting the box in its place ran the binding again,
without end, on every platform. An app that names reactify itself should name 4.3.1.

### A phone's screen: its bars and its safe area (`Platform.safeArea`)

On an Android phone or tablet the app keeps the status and navigation bars, and is drawn edge to edge behind them.
It is laid out inside the safe area they leave, with a camera's cutout and the screen's rounded corners, so nothing
of it, words or a button, lies under a bar, the camera, a curve or the gesture handle. The window's ground round it is
the theme's background, and the bars' icons are dark on a light theme and light on a dark one. While a dialog is up
the ground is what its sheet makes of the screen (`Platform.setEdges`, from `Modal`): dimmed under a dimming sheet,
black under the `ImageViewer`, the icons drawn to be read on it. It follows a rotation, a fold and the keyboard.
`Platform.safeArea()` says what was taken from each edge, in the app's units, for an app that wants to know. An
Android television keeps the whole screen with no bars, as before. A browser keeps a page inside its own safe area,
and a desktop window, a Roku and an Apple TV have none, so the safe area is nothing there.
An iPhone or an iPad is laid out inside its safe area as an Android phone is (see The Apple TV).

| Platform | The app depends on | and adds itself |
|---|---|---|
| desktop | `"com.outr" %% "everyui-desktop" % everyuiVersion.value` | `EveryUILibraries.javafx()` |
| Android | `"com.outr" %% "everyui-android" % everyuiVersion.value` | `EveryUILibraries.android`, from `EveryUILibraries.google`, and android.jar |
| Roku | `"com.outr" %% "everyui-roku" % everyuiVersion.value` | nothing |
| Apple TV | `"com.outr" %% "everyui-tvos" % everyuiVersion.value` | nothing |

JavaFX and the Android archives are `provided` in the backends, because only the app's build knows the form it needs:
JavaFX's jars are one per operating system (`javafx()` names base, graphics, controls and media for the machine the
build runs on; name others to add them, `javafx("base", "graphics", "controls", "media", "web")`), and an Android
archive is opened rather than put on a classpath (the plugin opens them: [Android](#android)).

The plugin's tasks, on every project:

| Key | What it is |
|---|---|
| `everyuiVersion` | the EveryUI release the plugin belongs to |
| `everyuiFonts` | EveryUI's fonts (and Material Icons' codepoints), out of the backend on the classpath, with the app's own (`everyuiAppFonts`): a directory to copy into the app's `fonts/` |
| `everyuiAppFonts` | the app's own font files (a face it registers with `Faces.register`), a setting, empty by default: copied in by `everyuiFonts` and `everyuiWebFonts`, and a name one of EveryUI's has fails the build |
| `everyuiAndroidRules` | the Android backend's shrinker rules, out of everyui-android, for `AndroidApk.build`, with the widgets' where there are any |
| `everyuiToolJavaOptions` | JVM options for the tools run in a `java` of their own: R8, L8 and bundletool (pass `javaOptions = everyuiToolJavaOptions.value` to `AndroidApk.build`) and EveryUI's compiler for Roku and Swift. `-Xmx8g -XX:+UseParallelGC -XX:ParallelGCThreads=4` by default; `-Deveryui.toolJavaOptions="-Xmx4g"` or `EVERYUI_TOOL_JAVA_OPTIONS` sets it for a whole build. R8 shrinks with four threads (`-Deveryui.r8Threads=n` or `EVERYUI_R8_THREADS` for more), which on a 32-core machine took EveryUI's APK from 830 CPU-seconds to 600. Unbounded, a JVM takes a quarter of the machine's memory: R8 reached 21.5 GB on a 124 GB machine |
| `everyuiAndroidManifest` | the manifest for `AndroidApk.build`: the app's own (`everyuiAndroidManifestSource`, `AndroidManifest.xml` under the project) as it is, or with its home-screen widgets' entries |
| `everyuiAndroidResources` | the resources for `AndroidApk.build`: the app's own (`everyuiAndroidRes`, `res` under the project) as they are, or with EveryUI's widget layouts (`everyuiWidgetLayouts`, out of everyui-android) and each widget's `appwidget-provider` |
| `everyuiWidgets`, `everyuiWidgetKinds` | the app's home-screen widgets on Android, settings: none by default ([Home-screen widgets](#home-screen-widgets-everyuiwidget)) |
| `everyuiBackground`, `everyuiBackgroundRules` | what runs with the app closed on Android: the `BackgroundApp` object, none by default, and the shrinker's rules for it ([With the app closed](#with-the-app-closed-everyuibackground)) |
| `everyuiAndroidLibraries` | every Android archive among the project's dependencies, each once, opened: its classes (which the plugin puts on the compile classpath), its shrinker rules, and its resources where its classes read their own R class, for `AndroidApk.build`'s `libraries`, which dexes, applies and links them ([Android](#android)) |
| `everyuiEmbedAssets` | the files of the embeds on the classpath (everyui-monaco-android's Monaco, everyui-terminal-android's xterm.js), out of their jars: a directory whose contents go into an APK's assets as they are |
| `everyuiCompiler` | the Roku and Swift compiler (everyui-compiler at `everyuiVersion`, fetched with the build's resolvers) and what it runs with |
| `everyuiEmitLibraries` | what the compiler compiles through with the app: everyui-roku or everyui-tvos, reactify, and Spice's durable client |
| `everyuiRokuRuntime` | the Roku runtime (BrightScript and SceneGraph), out of everyui-roku, for `RokuChannel.assemble` |
| `everyuiSwiftRuntime` | the Swift runtime and launcher, out of everyui-tvos, for `AppleApp.assemble` |
| `everyuiAppleInfoPlist` | the Info.plist an Apple app is packaged with: EveryUI's template unless the app sets its own |

And its helpers, plain objects an app's tasks call: `AndroidApk` (R8, aapt2, zipalign and apksigner, or bundletool for
an app bundle), `AndroidRuntime` (the classpath an APK is dexed from, with Scala 3's VarHandle lazy vals rewritten for
Android before 13, and the build failing if one is left), `Aars` (Android archives opened into jars, shrinker
rules and, where their classes read them, resources, which the plugin does for every archive itself), `RokuChannel`
(emit, assemble, version, fallback fonts, the store package), `AppleApp` (emit and assemble) and `EveryUILibraries`.

`Aars` opens each archive once for the machine, under `~/.cache/everyui/aar` (the environment's `EVERYUI_AAR_CACHE`
names another), into an entry of its own named for the archive and its content, which appears whole by a rename and is
never written again, so builds running at once (two apps, or an app and EveryUI) share it without one losing a jar the
other has on its classpath.

### Desktop

The desktop reads its fonts and images from `assets/` under the working directory (`--assets=dir` elsewhere). A face
not in `assets/fonts/` is read from the classpath instead (`everyui/fonts/`, which the `everyui-desktop` jar carries
EveryUI's faces in), so a tray or a single native executable with no assets beside it still draws EveryUI's; an app's
own faces (`everyuiAppFonts`) are found only in `assets/fonts/` unless it puts them on its classpath there too:

```scala
lazy val desktop = project.in(file("desktop"))
  .settings(
    libraryDependencies += "com.outr" %% "everyui-desktop" % everyuiVersion.value,
    libraryDependencies ++= EveryUILibraries.javafx(),
    Compile / mainClass := Some("myapp.desktop.Main"),   // calls everyui.desktop.Desktop.launch
    Compile / run / fork := true,
    Compile / run / baseDirectory := baseDirectory.value / "out",
    Compile / run := (Compile / run).dependsOn(Def.task {
      IO.copyDirectory(everyuiFonts.value, baseDirectory.value / "out" / "assets" / "fonts")
    }).evaluated
  )
```

### The Linux desktop on Qt (`everyui-qt`)

A second desktop backend runs the app as a **Scala Native** binary drawn by **Qt 6 Widgets**: a thin C++ layer behind a
small C ABI (`qt/src/main/resources/scala-native/everyui.h`), which Scala Native compiles and links with the app. It
starts in a fraction of JavaFX's time, in about half its memory, and gives Linux what JavaFX does not: a screen
reader's tree (AT-SPI), Qt's own fields (IME, selection, the context menu), line heights and text shadows as asked,
the screen kept awake, and the desktop portal's file chooser. It is published as `everyui-qt` (its Scala as NIR,
its C++ as resources an app's Scala Native link compiles), with `everyui-qt-media` for players and voice audio and
`everyui-qt-web` for embeds; `qt` here is the example app over it. It builds and runs on **Qt 6.4 and later**: Ubuntu
24.04 LTS's Qt 6.4.2 is the oldest supported (Ubuntu 25.04 has 6.8.3, Debian 13 6.8.2, Fedora 6.11).
Its launcher is `everyui.qt.QtDesktop.launch(args, title, icon, id, relaunch)(run)`, as the JavaFX
desktop's is `Desktop.launch` (`id` and `relaunch`: Windows on the desktop, below).

An app builds it with sbt-everyui's `EveryUIQtPlugin`, which a Scala Native project enables (it is never on by
itself, so the app's other projects are as they were). The plugin brings Scala Native's own sbt plugin with it (at the
release EveryUI builds with, 0.5.13; an app that names `sbt-scala-native` itself gets the newer of the two):

```scala
// project/plugins.sbt
addSbtPlugin("com.outr" % "sbt-everyui" % "0.1.63")

// build.sbt
lazy val linux = project.in(file("linux"))
  .enablePlugins(ScalaNativePlugin, EveryUIQtPlugin)
  .settings(
    scalaVersion := "3.10.0",
    libraryDependencies += "com.outr" %% "everyui-qt" % everyuiVersion.value,
    // as well, for players and voice audio (VideoView, AudioPlayer, Microphone, PcmPlayer):
    //   "com.outr" %% "everyui-qt-media" % everyuiVersion.value
    // and for embeds (Monaco, the terminal, web pages):
    //   "com.outr" %% "everyui-qt-web" % everyuiVersion.value
    Compile / mainClass := Some("myapp.Main"),   // calls everyui.qt.QtDesktop.launch
    // EveryUI's fonts where the launch reads them: assets/fonts under the working directory (or --assets=dir)
    Compile / nativeLink := (Compile / nativeLink).dependsOn(Def.task {
      IO.copyDirectory(everyuiFonts.value, baseDirectory.value / "assets" / "fonts")
    }).value
  )
```

```scala
object Main {
  def main(args: Array[String]): Unit = everyui.qt.QtDesktop.launch(args, "My App", "images/icon.png")(() => App.run(Home))
}
```

`sbt linux/nativeLink` writes the binary (`target/out/native0.5/scala-3.10.0/linux/linux`; `nativeConfig ~=
(_.withBaseName("myapp"))` names it). The plugin sets what the link needs: pkg-config's flags for Qt 6 (Widgets,
Svg and Quick; Multimedia with everyui-qt-media, WebEngine with everyui-qt-web) and libcurl, the quick renderer's
shaders baked by that Qt's own `qsb` and `rcc` (`everyuiQtShaders`, into a C++ file of Qt resources linked with the app), the C++ layer's options
(`-std=c++20 -fPIC`) and `-lstdc++`. The backend's C++ comes in everyui-qt's jar and needs no moc (the desktop portal,
GeoClue and the dock's progress are spoken over EveryUI's own D-Bus client), so the same jar builds against any Qt
from 6.4 on. Before a link, `everyuiQtCheck` asks
pkg-config for each package and fails naming those it does not find ("The Qt backend links Qt6Widgets, … through
pkg-config, which finds no Qt6Svg, libcurl: install their development packages …"), rather than a compiler error
naming a header; compiling and publishing need none of them. `everyuiQtMedia`, true where everyui-qt-media is among
`libraryDependencies`, adds Qt Multimedia to the link; `everyuiQtWeb`, true where everyui-qt-web (or everyui-monaco-qt
or everyui-terminal-qt, which bring it) is, builds the embeds' library against Qt WebEngine and embeds it in the binary
with the classpath's resources (the embeds' pages and scripts: `everyuiQtEmbedded`, all of them unless the app narrows
it). The binary itself links no Qt WebEngine (Embeds on Qt, below).

**A tray app, or any app without video or sound,** depends on `everyui-qt` alone, as above: its binary links Qt's
Widgets, Gui, Core and Svg and libcurl, and nothing of Qt Multimedia (or the FFmpeg and GStreamer under it), so a user
needs no more than those installed. Without everyui-qt-media a `VideoView` or an `AudioPlayer` is a box whose source
fails at once (its `error`, with `diagnostics.failure` "no player in this build: Qt Multimedia comes with
everyui-qt-media"), `rates` is false, a `Microphone` ends unavailable and `PcmPlayer.supported` is false, its chunks
over at once, unheard: as on a platform without them.

| Key | What it is |
|---|---|
| `everyuiQtMedia` | link Qt Multimedia for players and voice audio: true where everyui-qt-media is a dependency |
| `everyuiQtWeb` | embeds: their library built against Qt WebEngine and embedded with the classpath's resources: true where everyui-qt-web, everyui-monaco-qt or everyui-terminal-qt is a dependency |
| `everyuiQtEmbedded` | the resources embedded with `everyuiQtWeb`, as Scala Native's glob patterns (`Seq("**")`, all, by default); the embeds' library is always |
| `everyuiQtWebLibrary` | the embeds' library, libeveryui_qt_web.so, built from everyui-qt-web's C++ as a link asks for the class path (rebuilt only when it or Qt changes) |
| `everyuiQtCheck` | that pkg-config finds every package the link needs, and Qt's `qsb` and `rcc` (Qt6Core's `bindir` and `libexecdir`), run before each link; it names those it does not |
| `everyuiQtShaders` | the quick renderer's shaders (everyui-qt's `everyui-qt-quick/`), baked by `qsb` for OpenGL, GLES, SPIR-V, HLSL and MSL and packed by `rcc`, as a link asks for the class path (again only when they or Qt change) |
| `everyuiQtPkgConfig` | how pkg-config is run for the flags, the check and the embeds' library (`Seq("pkg-config")` by default). Where `nativeConfig`'s clang++ runs in a container of another distribution (an older Qt to build against), run the same container's: `everyuiQtPkgConfig := Seq("docker", "exec", "qt-build", "pkg-config")`, so its include paths reach its compiler |
| `QtPackages` | the packages by their pkg-config names, and their flags (`QtPackages.flags("--libs", web, media)`), for a build's own tasks |

The machine that builds needs clang (Scala Native's), pkg-config, and the development packages:

| | Qt 6 base (Widgets, and `rcc`) | Svg | Quick | `qsb` (Shader Tools) | Multimedia (with everyui-qt-media) | WebEngine (with everyui-qt-web) | libcurl |
|---|---|---|---|---|---|---|---|
| Arch | `qt6-base` | `qt6-svg` | `qt6-declarative` | `qt6-shadertools` | `qt6-multimedia` | `qt6-webengine` | `curl` |
| Debian, Ubuntu | `qt6-base-dev`, `qt6-base-dev-tools` | `qt6-svg-dev` | `qt6-declarative-dev` | `qt6-shader-baker` | `qt6-multimedia-dev` | `qt6-webengine-dev` | `libcurl4-openssl-dev` |
| Fedora | `qt6-qtbase-devel` | `qt6-qtsvg-devel` | `qt6-qtdeclarative-devel` | `qt6-qtshadertools-devel` | `qt6-qtmultimedia-devel` | `qt6-qtwebengine-devel` | `libcurl-devel` |

**Shipping.** The binary is the whole app: no JVM, the Scala of the app, EveryUI and its libraries compiled in, with
Qt and libcurl linked dynamically from the system. A user's machine needs their runtime libraries (Arch the same
packages; Debian and Ubuntu `libqt6widgets6`, `libqt6svg6`, `libqt6quick6` and `libcurl4`, with `libqt6multimedia6` for
players and `libqt6webenginewidgets6` for embeds; Fedora `qt6-qtbase`, `qt6-qtsvg`, `qt6-qtdeclarative` and `libcurl`, with `qt6-qtmultimedia` and
`qt6-qtwebengine`), which a distribution's package names as its dependencies, and the app's `assets/` (its fonts and
pictures) beside it. Qt is used under the LGPL (v3): linked dynamically, the person can put another build of Qt
under the app, as the LGPL asks, and the app's own code stays the app's. An AppImage or a Flatpak that carries Qt's
shared libraries with the app keeps them as separate `.so` files (never linked statically) and carries Qt's licence
and where its source is.

**Two renderers.** The layer draws with Qt Quick's scene graph on the GPU, the default from 0.1.80, or with Qt
Widgets' raster painting, the fallback, chosen as it starts by `EVERYUI_QT_RENDERER`: unset or `quick` for quick,
`raster` for raster (any other value is the default, said once on stderr) (DESIGN.md: "The Qt layer's two
renderers"). The app's code is the same under both, on Scala Native and the JVM, bundled Qt or the system's. Quick needs
a GPU API (OpenGL or Vulkan; Mesa's software llvmpipe will do): where Qt Quick comes up as its software adaptation
(`QT_QUICK_BACKEND=software`, or a machine with no GL at all) or its scene graph cannot start (no GL driver;
Qt's `offscreen`, `minimal`, `linuxfb` or `vnc` platform), every window is raster's, with the same tree, and the app
says so once on stderr: `[everyui] the quick renderer cannot draw here (<why>): raster, the fallback, draws every window. ...`.
`Platform.info` names the renderer drawing (`Quick (OpenGL)`, `Widgets (raster)`). What it draws is raster's, pixel
for pixel where its own pictures are raster's (words, a blur, a small thing turned) and within anti-aliasing elsewhere
(DESIGN.md: "The quick renderer at raster's parity"); the pointer, the wheel, touch, the keyboard, input methods and
editing work under it as under raster (DESIGN.md: "Input and editing on Quick"), and a screen reader reads the same
tree as under raster, each part where it is drawn (DESIGN.md: "Accessibility on Quick"). Every window of the app is
drawn by it, each its own Qt Quick window, and a tray's popover too. An embed's web guest is Qt WebEngine Quick's
WebEngineView in the scene graph, so overlays are drawn over it and a clear page shows what lies under it
(`MonacoEditor(transparent = true)` over a picture shows the picture, where raster shows its box's colour); a
player's frames are drawn as textures (DESIGN.md: "Embeds on Quick").

On the system's Qt (the plain path) quick needs, beyond the runtime above (which has Qt Quick's library: the layer
links it), Qt's GL glue for the platform and a GL driver: on Debian and Ubuntu `libqt6opengl6`, `qt6-qpa-plugins` (the
xcb platform and its GL integrations) and Mesa's `libgl1`, `libegl1` and `libgl1-mesa-dri` (with `qt6-wayland` on
Wayland); on Arch `qt6-declarative`, `qt6-wayland` and `mesa`; on Fedora `qt6-qtdeclarative`, `qt6-qtwayland` and
`mesa-dri-drivers` (with `mesa-libEGL` and `mesa-libGL`). A desktop install has the GL driver; a minimal container or
server often does not, and there the app falls back to raster as above. A bundled Qt (`everyuiQtBundle`) carries Qt Quick, its GL glue
(`xcbglintegrations`) and the QML modules; the GL driver is always the system's. For an embed under quick a user's
machine needs Qt WebEngine's QML modules beside its runtime, and the Qt Quick Controls its delegates are made of (a
page's tooltips, `alert`, `confirm` and `prompt`, its colour and file pickers; a `<select>` is Chromium's own list in a
popup window and needs none): on Debian and Ubuntu `qml6-module-qtwebengine`,
`qml6-module-qtwebengine-controlsdelegates`, `qml6-module-qtquick-controls`, `-templates`, `-layouts`, `-dialogs`,
`-window` and `-shapes`, `qml6-module-qtqml-models`, `-workerscript` and `qml6-module-qt-labs-folderlistmodel`
(`qt6-declarative` and `qt6-webengine` on Arch, Fedora's the same, have them). A bundled Qt carries them, and a link
against the system's Qt with embeds checks it has them (`everyuiQtCheck`, and `everyuiQtJvmCheck` with
`everyuiQtNatives := "host"`), naming those it does not (`QtPackages.webQml`).

#### Moving to the quick renderer (0.1.80)

- **What apps see by default.** An app built on 0.1.80 draws with quick with nothing changed: no code, no setting. Its
  windows look as they did under raster (the parity specs hold them to raster's pixels), its process holds more memory (Qt
  Quick's scene graph and the GL driver: 33 MB more under Mesa's llvmpipe, about 160 MB more with a GPU driver, about
  what raster composed through the RHI already held in an app with an embed), and what moves is drawn on Qt Quick's
  render thread rather than painted on the drawing thread: Voidcraft's window while an agent works took about 4 % of
  a core, where raster through the RHI took about 7 % and raster's plain pixels about 2.5 % (DESIGN.md: "The quick
  renderer, the default"). Where quick cannot draw it says so once on stderr, as above; nothing else is said.
- **Choosing raster.** `EVERYUI_QT_RENDERER=raster` in the app's environment: a `.desktop` file's
  `Exec=env EVERYUI_QT_RENDERER=raster myapp`, a launcher script's `export`, or the person's shell. A bundle's launcher
  passes the environment through. An app that wants raster always can set it in its own launcher; the layer reads it
  once, in `eui_init`, so it cannot be changed while the app runs.
- **Headless and CI.** Qt's `offscreen` platform has no GL of its own: an app run with `QT_QPA_PLATFORM=offscreen`
  falls back to raster (said once), or set `EVERYUI_QT_RENDERER=raster` to say nothing. To check what quick draws,
  run on a display of the check's own (Xvfb through Qt's xcb, GL by Mesa's llvmpipe), as EveryUI's own specs do.
- **Packages.** On the plain path add the GL packages above to the app's dependencies (Qt Quick's library it already
  links); without a GL driver the app still runs, drawn by raster.

**Older Qt.** On Qt before 6.11 a switch is a check box to a screen reader (the same checked state); before 6.8 an
announcement is an alert shown afresh, polite or not, and timers keep whole milliseconds; before 6.6 the embeds'
pages fetch their own files with XMLHttpRequest only (WebEngine's FetchApiAllowed), and a new window is started by a
fork of the layer's own, which closes every descriptor as Qt's does from 6.6; before 6.5 the colour scheme is read
from the palette. Ubuntu 24.04's Qt 6.4 plays through GStreamer: a player needs `gstreamer1.0-plugins-base` and
`gstreamer1.0-plugins-good` (and `gstreamer1.0-libav` for more codecs), which a desktop install has; without them Qt
6.4's player fails as it is made (a crash in Qt's own GStreamer backend), so an app with players names them among its
dependencies there. Qt 6.5 and later play through FFmpeg.

**Memory and the collector.** An app built with `EveryUIQtPlugin` links Scala Native's Commix, which marks on several
threads and sweeps beside the program, where Immix (Scala Native's default) does both alone with the program stopped,
and its binary caps the heap at 512 MB and Commix at 4 threads (at most the processors less one): it puts
`GC_MAXIMUM_HEAP_SIZE=512m` and `GC_NPROCS=4` in its own environment as it starts, before the collector reads them,
unless the environment it was started in has them, so a `.desktop` file's `Exec`, a wrapper script or a person's own
`GC_MAXIMUM_HEAP_SIZE=1g myapp` wins. The build changes them with `everyuiQtHeapCap := "768m"` and
`everyuiQtGcThreads := 2` (`""` and `0` leave each to the collector: the machine's memory, and the processors less one
up to 8), and Immix with `nativeConfig ~= (_.withGC(scala.scalanative.build.GC.immix))` after the plugin's settings.
Programs the app starts inherit the two variables. An app that holds more than about a third of its cap alive collects
more often near it, and one that holds more than the cap runs out of memory: set the cap to fit (debug logging's
`memory` line says what the last collection left, `afterGc`, which is what the app holds, beside the heap committed,
its cap, the collections and the longest, and those since the start).

Why a cap: a collection marks every object alive and sweeps the whole heap, and a heap that has grown large is mostly
garbage nobody touches between collections, which a machine short of memory swaps out; the next collection reads it
back from disk with every thread stopped. A chat soak (`--demo=chatsoak`, a reply streamed a token per socket event,
the conversation switched every 15 s, about 200 MB alive) on a machine with 80 GB in swap had one collection of 1.0 to
4.6 seconds once the heap grew past 512 MB, under Immix and Commix alike, 49,000 page faults from disk in the longest;
capped at 256 or 512 MB the longest was 26 to 400 ms with Commix and 118 to 785 ms with Immix, and with the machine
quiet Commix's collections took 10 to 14 ms where Immix's took 35 to 40. DESIGN.md has the table. A chat app's own heap
is tens of MB, and what it allocates at rest is what its sockets bring: about 420 KB a second for fifty small events
a second on Scala Native, 540 before spice 1.10.19 (an ack sent ten times a second whatever came in, every frame
encoded through Scala Native's costly `getBytes`) and fabric 1.30.7 (every number parsed through a BigDecimal); debug
logging's `perf,memory,summary` adds 5 KB a second. The rich list demo's 5000 rows add about 108 MB with no cap, and 6 MB under
32 MB, running as well (DESIGN.md).

**Idle, and threads.** A window left alone does nothing: no frames, no timers, no paints (a relative time on screen,
"2m", ticks once a second). A motion rests while its node is out of sight (scrolled out of the box that clips it,
hidden, or in a window hidden or minimised), where its clock ran sixty times a second with nothing drawn. The network
module runs over spice-client-curl and rapid, from spice 1.10.16 and rapid 2.9.12: before rapid 2.9.12 every started
task that waited (a request on its way, an answer asked of a socket) kept a thread of its own, so an app with a few
thousand in hand had a few thousand threads, each a stack the collector scans at every collection (at 3,500 a
collection took six times as long, and the stacks held 760 MB). Scala Native gives a thread's name to Java alone, so
EveryUI, rapid and spice name theirs for the system (`everyui-work`, `rapid-<n>`, `spice-curl`); an app names its own
with `rapid.NativeThreads.name` from the thread itself, or makes a pool of named ones with `NativeThreads.pool`. To
find what keeps a Qt app busy, launch it with `--idleAudit=1` (or `EVERYUI_IDLE_AUDIT=1` in its environment;
`--idleEvery=<seconds>` for the period, 5 unless said), which is debug logging's `idle` categories ([Debug
logging](#debug-logging-everyuidebugdebug)): every period it logs, under `[debug events]` and the rest, the
layer's own count of the loop (frames, timers, renders through an effect with the pixels they drew again and their
time, the motions' steps and their clock's ticks, calls posted from other threads, the pixels the window repainted,
the time painting and stepping took, the motions running and what each is for, then every event by what it was for:
a paint by its node with the pixels it covered, a timer by what it fired for), the app's frames and what wants them,
where each `Platform.after` was asked from, how many nodes have handlers, the heap and its collections, and each
thread by its name with its CPU and switches. Off, it costs nothing.
Qt's own `Thread (pooled)` threads are its raster painting spread over its pool: they wake as the window paints a
large part (the layer cuts small rounded boxes with a kept mask, which keeps them asleep for a busy mark).

**Big files.** A file as base64 in a String costs on Scala Native about 2.7 bytes of heap per byte of the file (a
String's characters are two bytes each), beside the file's own bytes, and more again where it goes into a JSON message
(its text, the frame's UTF-8). `java.util.Base64.getEncoder.encodeToString` is already the cheapest way to a String
there (its letters as bytes, decoded once into the String's own characters); the cost is the String. Send a file as
its bytes where the server takes them (`HttpCall` with `bodyBytes`, or `HttpCall.multipart` with `FormPart.file`), and
do whatever is done to its bytes off the drawing thread (`everyui.async.Task.off`): `PickedFile.bytes` completes on the
thread that draws.

In EveryUI's own build, whose `qt` projects enable the same plugin:

```
sbt qt/nativeLink                    the example app as a native binary
sbt "qt/run --demo=widgets"          run it (under xvfb-run, or QT_QPA_PLATFORM=offscreen, to keep it off the display)
sbt qt/test                          the backend's specs, on Scala Native
sbt qt/qtSmoke                       the demos walked headless, a screenshot of each in qt/out-smoke
sbt qt/scaledTest                    the specs that read pixels, on a screen of 1, 1.25, 1.75 and 2 pixels to the window's
sbt qtMediaPublished/publishLocal    everyui-qt-media (qtPublished and qtWebPublished: everyui-qt and everyui-qt-web)
```

The launch takes the desktop's options (`--size=`, `--position=`, `--freeze=`, `--screenshot=`, `--assets=`, `--path=`,
`--headless=1`, `--new-window`), and `--walk=` drives the app through the layer's own hooks for a check: `wait:1.5;key:Tab;type:hi;
shot:out.png;quit`. Settings are a file under `XDG_CONFIG_HOME/<app>`, and the store and downloads under
`XDG_DATA_HOME/<app>`.

**Embeds on Qt.** Monaco and the terminal are `everyui-monaco-qt` and `everyui-terminal-qt`, Scala Native artifacts
over everyui-qt-web. An app adds the one it uses beside everyui-qt, and nothing else:

```scala
libraryDependencies ++= Seq(
  "com.outr" %% "everyui-qt" % everyuiVersion.value,
  "com.outr" %% "everyui-monaco-qt" % everyuiVersion.value,      // MonacoEditor, MonacoDiffEditor
  "com.outr" %% "everyui-terminal-qt" % everyuiVersion.value)    // Terminal
```

Each brings everyui-qt-web, and EveryUIQtPlugin sees it (`everyuiQtWeb`): the link embeds Monaco's files
(`everyui-monaco/0.57.0/`) and xterm.js's (`everyui-terminal/6.0.0/`) in the binary, served to the guest as
`everyui-embed://<site>/<path>`, so nothing is copied beside it and the binary is still the whole app. The code is the
same as on the web (Monaco and Terminal, below). The build machine needs Qt WebEngine's development package (the table
above); a user's, its runtime (`libqt6webenginewidgets6` on Debian and Ubuntu, `qt6-webengine` on Arch,
`qt6-qtwebengine` on Fedora).

Qt WebEngine is Chromium, and costs a window a few hundred megabytes once it runs, so it starts as late as it can. The
binary links none of it: its web guests' layer is a library of its own, libeveryui_qt_web.so, which sbt-everyui builds
against the machine's Qt WebEngine as the app links (`everyuiQtWebLibrary`, with Scala Native's clang++; again only when
it or Qt changes) and embeds in the binary. The program opens it as its first embed is made. Each embed's web view is
made only as the embed is first shown, so an editor made for a tab not yet open starts nothing, and what the app says
to it before then waits for it. Without WebEngine's runtime on the machine the app runs, its embeds empty, and says
why on its log (a binary that linked WebEngine would not have started).

The engine itself is started ahead of the first guest, half a second after the first window's first paint, on a turn
of its own (`WebGuest.warm`, 0.1.80): its guests' profile, which makes the engine's context (Chromium and its GPU: 0.5
to 0.6 s of that turn here, which the first editor or Terminal paid for inside its embed's turn, 0.6 to 0.9 s in
Voidcraft's launch), then what it plays asked on another turn. The first guest's turn is then some 10 to 15 ms. It is
never started before the window is drawn (it was: the plays' question, asked half a second after the window was made,
ran late inside the turn that drew it), and only where the build has everyui-qt-web; an app that wants no engine until
its first guest sets `WebGuest.warmUp = false` before its first window is drawn.

An app whose first content waits for something (a chat's transcript for its server) says so, and the engine's start
waits for it (`everyui.app.FirstContent`, 0.1.81): `FirstContent.expect()` before the first window is drawn, then
`FirstContent.drawn()` once that content is on the screen (a `Platform.later` after building it). The engine is then
started a moment after it, on a turn of its own, and Qt Multimedia's backend after that; never later than
`QtDesktop.contentWait` (4 s) after the first paint, so a launch that shows something else first (a sign-in screen)
still has them. Otherwise the engine's start (0.5 s and more of the drawing thread) can land between the first paint and
the content: Voidcraft's "chat drawn" under raster was 3,312 ms after the process began on 0.1.80, 2,883 before the
engine was started ahead. An app that never says is not waited for.

The first guest's files are read as its embed is made, off the drawing thread, before Qt WebEngine starts with its
view: its page, what the page names, its site's `warm` (`EmbedSite.warm`: Monaco's loader and first module, whose own
chunks it names as it defines itself, are read with it). The page asks for each from the drawing thread, which then
answers from what was read (`QtWebGuests.readAhead`, on; what was never asked for is let go after
`QtWebGuests.warmFor`, 60 s). Nothing is read on the drawing thread (0.1.80): a file not read ahead is read by one of
three threads of the guests' own and its reply posted back, so serving a guest holds the app's frames a millisecond or
so a file, where reads there took 30 to 270 ms each. From the program's start the first text shows in about 0.9 s in a
terminal and 1.2 s in Monaco on the native edition, 1.5 s and 1.7 s on the JVM's (QtFirstTextSpec bounds it): mostly Qt
WebEngine's own start (its renderer process, the page committed) and Monaco's script. Qt WebEngine asks for each file on
the drawing thread, so each still waits for a turn of it: an app that keeps it busy as it launches (seconds of work on
it) holds its guests back as long, though no longer any more than that.

**Overlays over embeds, and input in them (0.1.79).** On both editions:

- Everything EveryUI puts over an embed is drawn over it: a dialog and the sheet that dims the screen under it, a menu,
  a toast, a tip, a picker.
- A click on an overlay is the overlay's. Once the overlay closes, the same place is the guest's again.
- Before 0.1.79 a web guest's page was clear, and Qt WebEngine then put the view's picture over the whole window, so
  every overlay was drawn under the guest wherever the guest painted.

  Now the page is never clear. Its background is the colour the embed sits on: the colours of the embed's own box and
  of the boxes it is in, laid over the window's white, kept up to date as they change (a theme switch). Where a guest
  leaves itself clear (a terminal's background), that colour shows. A picture behind an embed does not show, and a
  gradient shows as the average of its stops, so `MonacoEditor(transparent = true)` over a photo shows its box's colour
  on Qt's raster renderer. Under the quick renderer (0.1.80) the guest is an item in the scene graph and its page is
  clear: what lies under it shows, the photo included.
- An embed's picture does not take the effects of the boxes it is in (opacity, blur, turning) on Qt, as before.
- The pointer and the wheel over an embed belong to its guest. The layer used to take them, so Monaco placed no caret
  on a click, never scrolled, and, never focused by a click, took no typing. The app still hears a press on the embed.
  From 0.1.86 a drag that starts in a guest (an embed's or a `WebView`'s page) is the guest's alone, as a drag in a
  browser's iframe: the app hears its press and release but not its moves, so a `ScrollContainer` round it no longer
  scrolls as words are selected in the page (Voidcraft's email thread moved some 180 px). And a press anywhere in the
  window outside the guest that has the focus takes the focus from it, as a browser blurs an iframe, under either
  renderer: its page hears `blur` (`document.hasFocus()` false) and the keys are the app's again. Before, the focus left
  a guest only as it went to something else, and a press on words or a plain box moves none, so the guest kept the keys
  and its selection drawn active. In 0.1.86 the selection still stayed drawn in the active colour in an active window
  under a window manager (Chromium kept the frame that had the focus focused while the page as a whole was; with no
  window manager no window is active, and it was drawn grey). From 0.1.87 the press also takes the focus inside the
  page, as a browser does: a sandboxed page's iframe is blurred in its host document, so the host's body has the focus
  and the page's selection is drawn inactive; an unsandboxed page's focused element is blurred. A press back in the page
  draws its selection active again. What is selected stays selected either way.
- The first embed no longer remakes the window. A window first drawn with plain pixels was destroyed and made again as
  Qt WebEngine's first view came, so it closed and opened again on the screen; whatever watches the app's window (a
  launcher that starts the app when its window goes) could then launch it again, and the running app opened a second
  window (`--new-window`).

  Now an app with everyui-qt-web (or everyui-qt-jvm-web) composes its window through Qt's RHI from the start
  (`QT_WIDGETS_RHI=1`, set as the window is prepared unless it is set already; never on the offscreen platform). Qt
  WebEngine itself still loads with the first embed. From 0.1.81 it is set only where raster draws: under the quick
  renderer (the default since 0.1.80) the window is the scene graph's, and the variable made a GL context for raster's
  widgets kept beside it, never shown, before the app's first component.
- `Ids.FirstPaint` (and so a `--walk=`) comes with the window's first paint of anything. It waited for the root's own
  paint, which a window filled by an embed never gave.
- `Platform.log` on Qt writes each line out at once: Scala Native held lines going to a file or a pipe in its buffer,
  and the last a run logged were lost as it ended.

**The wheel on Qt (0.1.80).** On both editions a mouse wheel's notch scrolls as far as Chrome's does on the same
platform: 120 of the window's pixels on Linux (three lines of 40), 100 on Windows, times the desktop's lines a notch
over three (`QApplication::wheelScrollLines`, KDE's and GNOME's setting), and on macOS the system's own accelerated
distance, as Chrome there (0.1.80 first had 100, Chrome's Windows value, on every platform). It glides over a few
frames, as before. A touchpad's scroll still moves by its own pixels as they come. Before 0.1.80 a notch scrolled 40
pixels on X11, and 15 on Wayland: Qt 6.10 and later give a wheel's notch a distance of the compositor's beside its
angle, and the layer took any such distance for a touchpad's. The two editions did the same on the same platform, so
the slow edition was the one on Wayland. The layer now tells a wheel from a touchpad by where the turn came from (a
wheel's own device, in no phase, or the system's, in a phase), not by whether it has pixels. A box of lines still scrolls
its own words first (`TextArea.scrollChain`), by Qt's lines a notch.

**Scrolls inside scrolls, and a rail's thin bar, on the desktop (0.1.80).** A turn of the wheel goes to the nearest scroll
under the pointer that can go its way, as a browser chains it: a table that scrolls sideways (a DataTable wider than its
box, a rail) in a page that scrolls down takes a sideways turn (a wheel's buttons 6 and 7, a touchpad across, or Shift
with the wheel, which turns it sideways on Linux and Windows) and leaves a turn down to the page, and a scroll at its
end leaves the turn to the one it is in. On Qt the nearest component that heard the wheel kept all of it before, so a
DataTable's rows, a scroll down inside its scroll sideways, took every turn over the table: it could not be scrolled
sideways at all, and a turn down over it did not move the page. A handler of the app's own says what it leaves with
`Pointer.leaveWheel(across, down)`; one that says nothing keeps the whole turn, as before. A Shift turn of the wheel
no longer scrolls a page down on JavaFX. And a rail (`ScrollContainer(horizontal = true)`) on Qt and JavaFX, which draw
no scrollbar of their own, shows a thin bar along its foot while its content is wider than it and the pointer is over
it, a moment after it scrolls, and while the bar is dragged, which scrolls it: a rounded handle 6 high over the
content, styled as a VirtualList's thumb. `bar @= false` turns it off, as it turns the web's off.

**A background video on Qt (0.1.80).** A `Backdrop`'s `videoSource` plays on Qt where the app has everyui-qt-media
(`Platform.backdropVideo` is true there; it was false, so only the picture showed), as in a browser: muted, looping
without a reload, covering the backdrop's box at its own proportions under whatever is over it, the picture showing
until the video plays. It pauses while the window is away (`Platform.onAway`, below) and after `idleSeconds` with
nobody using the app, and plays on as either ends. A muted player on Qt opens no stream on the sound server at all.
Under either renderer.

**The wheel over a web guest on Qt (0.1.80).** A notch over an embed's page or a WebView's (a terminal, Monaco, a web
tab) reaches the page as Chrome's does on the same machine: a tick (`wheelDeltaY` 120) and 120 pixels of `deltaY`
(three of Chrome's 40-pixel lines), times the desktop's lines a notch over three, at any scale, on X11 and Wayland and
under both renderers. Before 0.1.80 a page Chromium scrolls itself (a web tab, a reading view, a terminal program's
mouse reports) went 60 pixels a notch, half Chrome's pace: Qt WebEngine reads a turn by its angle alone and makes a
notch 20 pixels a line. A touchpad's turn moves a page by its own pixels exactly. xterm.js's scrollback and Monaco count
ticks, and went as far as in Chrome before as they do now (three lines of the terminal, Monaco's 50 pixels). What a
page does not scroll goes on to what the embed is in by its pixels.

**A box of lines' scrollbar on Qt (0.1.80).** On both editions a `TextArea` (and a composer's box) whose words fit
shows no scrollbar and has nothing to scroll, so a wheel turned over it goes to the page. Where its words overflow, a
thin bar is drawn over their right edge, as the web's, only while they scroll or the pointer is over the box; Qt's
own bar, which took room beside the words, is never shown. Before 0.1.80 an empty one-line composer showed a small grey
bar, and a turn of the wheel over it scrolled its one line out of sight instead of scrolling the page. Qt counts whole
lines against the box less a pixel, so a last line as tall as the room for it, or a pixel or two taller (EveryUI
measures a line at 20.5 where Qt rounds it to 21), counted as a line that does not show. Words now fit where their
height is within a pixel a line of the box (at most half a line).

A `--walk=` has `until:words[:seconds]` (wait for a logged line), `click:x:y`, `wheelat:x:y:dy` and
`typein:words` (input handed to the window as the system hands it, so an overlay or an embed's web view takes it as
it would a person's, and a popup of the app's over the point, a page's dropdown, takes a click), `window` (the window's
native id and how many times its surface was let go), and `audit` (the layer's count since the last: under the quick
renderer the frames it drew, the nodes it synced, the textures and layers it made and drew, and those it holds).

In EveryUI's own build, `sbt monacoQt/nativeLink` and `terminalQt/nativeLink` build the gallery and the demo, and
`monacoQtPublished/publishLocal` and `terminalQtPublished/publishLocal` the artifacts. Players and voice audio are in
the optional `qt/media` (everyui-qt-media), which the example has and the gallery and the demo do not.

**Regular expressions on Qt.** Scala Native's `java.util.regex` is RE2's kind: it has no look-ahead `(?=` `(?!`, no
look-behind `(?<=` `(?<!`, no backreferences `\1` `\k<name>`, no atomic groups or possessive quantifiers, no `\G \R \X`,
and no flags but `i m s d U`; such a pattern throws as it is compiled. EveryUI's own code uses none of them (a spec
keeps it so: DESIGN.md), but a pattern an app writes, or lets its user write, runs on the same regex: the log panel's
regular-expression search (`LogPanel`, `LogMatcher`) shows such a pattern as not compiling and finds nothing, and an
app's own patterns on Qt are best written without them (a scan of the string in their place).

**Ending the program on Qt.** However a Scala Native app ends (it quits, System.exit on any thread, an exception out
of `main`, `main` returning, SIGINT or SIGTERM), Qt is let go before C's own teardown, which would otherwise let go of
Qt's statics with its application still up and crash as the process ends. EveryUIQtPlugin links the program so that
its exit and `main`'s return come to the layer first: on Linux with `exit` and `main` wrapped (`-Wl,--wrap=exit
-Wl,--wrap=main`), on macOS with the layer's own `exit` and its entry `eui_entry` (`-Wl,-e,_eui_entry`); an app adds
nothing. Shutdown hooks run after that, inside C's exit, so a hook must not reach Qt or the UI. System.exit in a handler
on the drawing thread cannot let Qt go (its loop never comes back): the process ends with its status and its output
flushed, without Qt's teardown, and says so on stderr. The Qt backend on Scala Native is built and checked on Linux;
its exit is also checked on macOS (`qt/macExitCheck`, DESIGN.md: "Ending with Qt up on Scala Native").

**The window system going away.** Where the X server goes away under the app (the X session ends, Xwayland stops),
the layer ends the process at once on both editions, saying so on stderr (`[everyui] the window system went away ...`),
with status 255 and nothing of Qt's let go (its teardown would ask the server that is gone): no crash, no core, no
hs_err. Qt's Wayland platform ends the same way by itself where the compositor goes away (255, its line in Qt's log).
Where Qt is asked to reconnect (`QT_WAYLAND_RECONNECT=1`, which Plasma sets for every app), an EveryUI app outlives
KWin restarting or crashing, as other Qt apps do: its windows come back on the new KWin and draw. Qt's reconnect
trusts whatever answers on the socket and crashes where that compositor is itself going away, so the layer first
waits (up to 10 s) for a compositor that offers what Qt needs; where none comes, the app ends as on X, saying so, 255.
Shutdown hooks do not run where the app ends so, so an app must not count on one to save what matters.

The floor is checked in containers of the distributions themselves (podman, no Qt on the host but its own): the
example's link exported from the host (Scala Native's LLVM IR and every C and C++ source it compiled) is compiled and
linked again inside `ubuntu:24.04` (Qt 6.4.2, clang 18) and `debian:13` (Qt 6.8.2, clang 19) against their own Qt,
then the twenty demos are walked under the offscreen platform, a local video played, and a window opened by a second
launch and taken over; a consumer's tray app, built from the published jars with everyui-qt alone, links there
without libQt6Multimedia.

### The Linux desktop on Qt, on the JVM (`everyui-qt-jvm`)

The Qt backend runs on the JVM as well: the same Scala over the same C++ layer, which here is a shared library the app
calls through the JDK's Foreign Function and Memory API (FFM) rather than code linked into a native binary. Everything
above the layer is the Scala Native backend's own code, compiled unchanged: the same `everyui.qt.QtDesktop.launch`,
the tray and notifications, windows and relaunching, the desktop portal (file chooser, Inhibit, the dock, location)
and GeoClue, settings, the clipboard, snapshots, sign-in, and, with their modules, players and voice audio and embeds.
It is published as `everyui-qt-jvm`, with `everyui-qt-jvm-media` and `everyui-qt-jvm-web` beside it as on Scala Native
(found by name, so an app without them never loads Qt Multimedia or WebEngine), and the layer's libraries as
`everyui-qt-jvm-natives-linux-x86_64`.

```scala
// project/plugins.sbt
addSbtPlugin("com.outr" % "sbt-everyui" % "0.1.68")

// build.sbt
lazy val linux = project.in(file("linux"))
  .enablePlugins(EveryUIQtJvmPlugin)
  .settings(
    scalaVersion := "3.10.0",
    libraryDependencies += "com.outr" %% "everyui-qt-jvm" % everyuiVersion.value,
    // as well, for players and voice audio, and for embeds (Monaco, the terminal, web pages):
    //   "com.outr" %% "everyui-qt-jvm-media" % everyuiVersion.value
    //   "com.outr" %% "everyui-qt-jvm-web" % everyuiVersion.value
    Compile / mainClass := Some("myapp.Main"),   // calls everyui.qt.QtDesktop.launch, as on Scala Native
    run / javaOptions += "-XX:+UseSerialGC"
  )
```

**The libraries.** The layer is four shared libraries: `libeveryui_qt.so` (Qt's Widgets, Gui, Core and Svg), and
apart from it `libeveryui_qt_media.so` (Qt Multimedia), `libeveryui_qt_pdf.so` (Qt PDF) and `libeveryui_qt_web.so` (Qt
WebEngine), which need it and are loaded only by an app that uses them: the web one only as a window makes its first
embed, the PDF one only as the first PdfView is given a source (where it does not load, the PdfView says `NoRenderer`
and the players are untouched).
`everyuiQtNatives` says where they come from:

| `everyuiQtNatives` | the libraries |
|---|---|
| `"prebuilt"` (the default) | EveryUI's own, in `everyui-qt-jvm-natives-<os>-<arch>` (this machine's, which the plugin adds): built against Qt 6.4.2 in a container of Ubuntu 24.04 LTS, so they run on every Qt from 6.4 on (Qt keeps its ABI within Qt 6; the same files run on 6.4.2 and 6.12) |
| `"host"` | built by the plugin against this machine's Qt (g++ and pkg-config, from the C++ the everyui-qt-jvm jars carry), into the app's own resources: for a Qt of the distribution's own patches, or an architecture EveryUI does not publish |

Either way they are resources at `/native/<os>-<arch>/` (`linux-x86_64`; `linux-aarch64` is laid out for), copied
out once into `$XDG_CACHE_HOME/everyui-qt/<hash>/` (`~/.cache` by default) as the app starts; `-Deveryui.qt.lib=<dir>`
loads them from a directory instead (a distribution's package puts them under `/usr/lib/<app>/`). Without the plugin,
an app adds `"com.outr" % "everyui-qt-jvm-natives-linux-x86_64" % everyuiVersion` itself and runs with
`--enable-native-access=ALL-UNNAMED`. A user's machine needs Qt's runtime libraries as for Scala Native (the table
above), but not libcurl: the network module is Spice over the JDK's own HTTP client, as on the JavaFX desktop.

| Key | What it is |
|---|---|
| `everyuiQtNatives` | `"prebuilt"` or `"host"`, above |
| `everyuiQtJvmMedia`, `everyuiQtJvmWeb` | with `"host"`, build the players' and the web guests' libraries: true where everyui-qt-jvm-media, everyui-qt-jvm-web is a dependency |
| `everyuiQtJvmCheck` | that the JVM is 22 or later and, with `"host"`, that g++ and pkg-config's Qt packages are here, naming what is not: run before a compile |
| `everyuiQtNativeImage` | a native image of the app (below) |

**The JDK.** FFM is final from JDK 22, so the app runs on 22 or later (EveryUI builds and tests on 27). The window and
its loop run on a thread of their own, `everyui-qt`, with a 64 MB stack, which becomes Qt's GUI thread; `main`
waits on it, and every event comes back on it.

**The collector.** A desktop app's heap is small and its work comes in short bursts, so the **Serial collector**
(`-XX:+UseSerialGC`) suits it best: the least memory and no collector threads, at pauses of a millisecond or so on a
heap this size. Measured (DESIGN.md), Serial scrolled with no frame over 25 ms and 180 MB resident idle; G1, the JVM's
default, took pauses of up to 173 ms, dropped frames and held 230 MB, and grows its heap toward a quarter of the
machine's memory, so with G1 cap it (`-XX:MaxHeapSize=256m`, or `-XX:MaxRAMPercentage=5`) and let it return what it does
not use (`-XX:G1PeriodicGCInterval=10000`).

**A native image.** With GraalVM 25.3 or later at `GRAALVM_HOME`, `sbt linux/everyuiQtNativeImage` makes a native
image of the app (`target/native-image/<name>`): the app, the JDK and the Qt layer's libraries (carried in it,
copied out as it starts) in one binary, which starts and runs in about the Scala Native binary's time and memory.
What native-image needs to know of the layer (each downcall's shape, the callback's upcall, the optional modules found
by name, the bindings' handles made as it builds) comes in the everyui-qt-jvm jars' `META-INF/native-image`, so an app
adds only what its own code asks by reflection (`everyuiQtNativeImageOptions`). The task fails at once, saying why, on
a GraalVM before 25.3: 25.0's downcalls run some hundreds of times slower, or its build fails.

**Which to choose.** All three draw a desktop app with the same Scala.

- **JavaFX** (`everyui-desktop`): Windows, macOS and Linux from one jar. On Linux the Qt backends start faster, take
  less memory and give what JavaFX does not: a screen reader's tree (AT-SPI), Qt's own fields (IME, selection, the
  context menu), the portal's file chooser.
- **Qt on Scala Native** (`everyui-qt`): Linux, the smallest and quickest: one binary, no JVM, about a fifth of a
  second to its first frame and about 100 MB resident.
- **Qt on the JVM** (`everyui-qt-jvm`): Linux, for an app that wants the JVM: any Java library (a JDBC driver, a JVM
  SDK), the JIT's throughput on heavy work, the JDK's debuggers and profilers, and no native link in its build. It
  costs the JVM's start (about 0.7 s to the first frame, against JavaFX's 1 s) and memory (about 180 MB resident
  with Serial, half JavaFX's), which a native image of it gives back (0.26 s and about 110 MB; DESIGN.md has the
  measurements).

In EveryUI's own build:

```
sbt qtJvmNatives/qtJvmLibraries      the libraries, built against Qt 6.4 in a podman container (target/qt-jvm-natives)
sbt qtJvm/run                        the example on the JVM (under xvfb-run, or QT_QPA_PLATFORM=offscreen)
sbt qtJvm/test                       the backend's specs on the JVM, offscreen, on D-Bus buses of their own
sbt qtJvm/qtSmoke                    the twenty demos walked headless on the JVM, screenshots in qt/jvm/out-smoke
sbt qtJvm/scaledTest                 the specs that read pixels on the JVM, at QT_SCALE_FACTOR 1, 1.25, 1.75 and 2
sbt qtJvm/qtNativeImageSmoke         a native image of the example (GRAALVM_HOME), and the demos walked on it
sbt monacoQtJvm/run terminalQtJvm/run    the Monaco gallery and the terminal demo, their guests in Qt WebEngine
```

The libraries are built in a container of Ubuntu 24.04 (`qt/jvm/floor.Containerfile`, made the first time), so
building EveryUI needs podman; each is built again only when its C++ has changed, and every function each defines is
checked against everyui.h. The bindings over them are generated from everyui.h as the build compiles (the JVM's FFM
calls in Java, Scala Native's externs, native-image's metadata), so the two editions call the same ABI.

### Carrying Qt: the bundle (`everyuiQtBundle`)

An app on either Qt edition can ship **with its own Qt**, so it runs the same on a desktop with no Qt, or with an
older or a patched one. EveryUI bundles the **current Qt release** and moves to each new one as it comes (minor
releases and patch releases), so Qt WebEngine's Chromium keeps getting its security fixes. There is no long-term-support
pin, and there is no Flatpak for now. This release bundles **Qt 6.12.1**, with Qt WebEngine 6.140.0.

```scala
// Scala Native: the binary is linked against the bundled Qt rather than the system's
lazy val linux = project.in(file("linux"))
  .enablePlugins(ScalaNativePlugin, EveryUIQtPlugin)
  .settings(
    // ... as above ...
    everyuiQtBundled := true,
    everyuiQtBundleContact := "sources@example.com"   // who answers a request for the LGPL sources (SOURCE.md)
  )

// the JVM: nothing to turn on; the bundle builds the Qt layer's libraries against the bundled Qt itself
lazy val linuxJvm = project.in(file("linux-jvm"))
  .enablePlugins(EveryUIQtJvmPlugin)
  .settings(
    // ... as above ...
    everyuiQtBundleJavaOptions := Seq("-XX:+UseSerialGC"),
    everyuiQtBundleContact := "sources@example.com"
  )
```

`sbt linux/everyuiQtBundle` (or `linuxJvm/everyuiQtBundle`) writes `target/everyui-qt-bundle/<name>/` and a
`<name>.tar.gz` beside it. `<name>` is `everyuiQtBundleName`, which is the project's name by default. The person runs
`<name>/<name>`. The bundle holds:

| Path | What it is |
|---|---|
| `<name>` | the launcher. It sets `QT_QPA_PLATFORMTHEME=xdgdesktopportal` (the desktop portal's colour scheme and fonts) unless the person has set their own, then runs the program. On the JVM it runs `java` with the app's jars and `-Deveryui.qt.lib=<bundle>/lib`, from `<bundle>/jre` if the app puts a runtime there, else from `$JAVA_HOME`, else from `java` on the path (JDK 22 or later). |
| `bin/<name>`, `bin/qt.conf` | the Scala Native binary. Its run path is `$ORIGIN/../lib`, and `qt.conf` says Qt's prefix is the directory above it. |
| `app/` | the JVM edition's jars, with the app's own classes as a jar. The prebuilt `everyui-qt-jvm-natives` is left out. |
| `lib/` | the Qt libraries the app needs, unmodified and linked dynamically, each under its soname: Core, Gui, Widgets, Svg, DBus, the xcb and Wayland platforms' libraries, ICU, and, with their modules, Quick, Qml, WebEngine, WebChannel, Positioning and Multimedia with its FFmpeg. On the JVM, `libeveryui_qt*.so` sit here too, built against this Qt, with run path `$ORIGIN`. The bundle takes only what the program, the plugins and Qt WebEngine's process need, by following each file's `DT_NEEDED`. |
| `plugins/` | the platforms (`wayland`, `xcb`, `offscreen`) and Wayland's shell, decoration and graphics plugins, xcb's GL integrations, the image formats, the SVG icon engine, the input contexts (IBus and compose, which are Qt's own, and fcitx5's, below), the portal's theme, and with players Qt Multimedia's FFmpeg backend. |
| `libexec/QtWebEngineProcess`, `libexec/qt.conf`, `resources/`, `translations/qtwebengine_locales/` | Qt WebEngine's process, its data and its locales, for an app with embeds |
| `LICENSES/`, `SOURCE.md` | the licences and the sources, below |

Qt finds its plugins and Qt WebEngine's files from its prefix, which is the directory above `lib/`. Qt's official
libraries are relocatable, so this holds in a JVM too, where the program is `java`. A person can put another build of
any library in `lib/` in place of the one there.

**Where Qt comes from.** The Qt Project's official open-source binaries for Linux (x86-64, built on RHEL 9), as the
online installer fetches them from download.qt.io, used unmodified. `everyuiQtVersion` names the release; it
defaults to the one this EveryUI was released with, and `everyuiQtLatest` says whether a newer one is out. The binaries
are fetched once per version into `everyuiQtCache`, which is `$EVERYUI_QT_CACHE` or `~/.cache/everyui/qt`. Only the
modules the app needs are fetched: base, Svg, Declarative, Wayland, the image formats, Shader Tools and ICU, plus
WebChannel, Positioning and WebEngine for embeds, and Multimedia for players. Each archive is checked against the
SHA-1 Qt publishes beside it, and its SHA-256 and URL are recorded in `<cache>/<version>/CHECKSUMS`. The archives are
unpacked in a podman container (Ubuntu 24.04 with a compiler and CMake, and no Qt), so **building a bundle needs
podman**. The binary is compiled and linked against that Qt's own headers and libraries (its pkg-config files, with
each library named by its path), never the system's. Without `everyuiQtBundled` nothing changes: the build is against
the system's Qt, as before, from 6.4 up.

**fcitx5.** Qt does not ship fcitx5's input context, so the bundle builds it: fcitx5-qt 5.1.17's Qt 6 plugin is built
from its release sources (SHA-256 pinned) against exactly the bundled Qt, in the same container as the JVM edition's
libraries. It is built again whenever the Qt version changes, and its run path is that of Qt's own plugins.
`everyuiQtFcitx5 := false` leaves it out. IBus's input context is Qt's own.

**Licences.** Qt is used under the GNU LGPL v3.
- `LICENSES/INDEX.txt` lists every file taken from Qt with its licence, as Qt's SPDX documents state it.
- `LICENSES/sbom/` holds those documents for the modules the bundle carries, including Qt WebEngine's Chromium document with every third party in it.
- `LICENSES/` also holds the text of every licence they name: SPDX's texts, the documents' own texts for the rest (Chromium's third parties), ICU's licence and fcitx5-qt's licences.
- `SOURCE.md` names the exact Qt, each module's source archive and the git commit it was built from, the binary archives with their checksums, ICU's, FFmpeg's (with its configuration) and fcitx5-qt's sources, and how to put another Qt in place. It also carries the written offer of the sources, made by `everyuiQtBundleContact`, which defaults to the project's homepage.

**The licence gate.** The gate fails the build if anything the bundle would carry or link is under the GPL or a
commercial licence alone. That covers Charts, Data Visualization, Graphs, Virtual Keyboard, Quick 3D, Lottie, Quick
Timeline, the Wayland compositor, and anything else whose SPDX licence offers no LGPL. A file of Qt's that no SPDX
document lists, and that the gate does not know, fails it too. (The QML modules' own files, their qmldir, QML and
pictures, which no document lists, it knows: they are their modules', under Qt's LGPL.) The gate also fails if Qt
WebEngine was built with proprietary codecs (Qt's own build says "Proprietary Codecs ... no"), or if FFmpeg was
built under the GPL or as nonfree; Qt's FFmpeg says "LGPL version 2.1 or later". Qt Shader Tools' `qsb` is GPL with
Qt's exception for its output. It is a build tool, and the bundle never carries it.

**What a desktop needs besides.** The bundle needs what any desktop has: glibc and libstdc++, X11's and xcb's
libraries with xkbcommon, Wayland's client libraries, fontconfig and freetype, EGL and GL, D-Bus, GLib, NSS and NSPR,
ALSA, zlib and zstd. With players it also needs PulseAudio's client library (or PipeWire's stand-in for it) and VA-API.
The Scala Native edition also needs libcurl. The build logs the exact list. The tray needs nothing more: it is
EveryUI's own StatusNotifierItem over D-Bus, in the app's process, with no Qt of its own.

**Size.** The example (Widgets, embeds and players) comes to 452 MB unpacked and 174 MB as `.tar.gz` on Scala Native,
and 417 MB and 189 MB on the JVM (the jars, without a JVM). The Monaco gallery (embeds, no players) comes to 411 MB
and 160 MB, and 398 MB and 183 MB. Qt WebEngine's Chromium is 196 MB of each. An app without embeds carries no Qt
WebEngine, Quick or Qml.

**Shaders.** `everyuiQtQsb` is Qt Shader Tools' `qsb` for the Qt the app builds against. With a bundle that is the
bundled Qt's `bin/qsb` (6.12.1); otherwise it is the system's (pkg-config's `Qt6Core` bindir), if that Qt has Shader
Tools. Shaders are compiled with it as the app builds.

In EveryUI's own build, `sbt qtBundleCheck` bundles the example and the Monaco gallery on both editions, the native
ones linked against the bundled Qt. It then checks them in a podman container of Arch Linux with no Qt at all
(`qt/bundle/check.Containerfile`, `qt/bundle/check.sh`), on displays, buses and runtime directories of their own:
- each starts from what it carries on X11, with Qt WebEngine's process and every library and plugin of Qt's from the bundle, and on Wayland (a headless Weston);
- it starts on X11 drawn by the quick renderer too, its web guest's QML modules the bundle's;
- its file chooser goes through xdg-desktop-portal to the portal's GTK backend, and the portal theme reads the portal's settings;
- words typed on the keyboard in Xvfb reach Monaco's editor through IBus, and then through fcitx5, each input method seen handling the keys;
- the licence gate passes on the four bundles and fails on Qt Charts.

### Windows on the desktop (`everyui.Window`, `everyui.window`)

The JavaFX desktop and the Qt backend (both editions) open as many windows as the app asks for, **every one in the
one process** (since 0.1.80; before it, each window was a process of its own). Each window has its own content, focus,
screens, dialogs, paths and rest, as each of a browser's windows has its own page; the app's services, its settings and
its singletons are once for all of them.

```scala
QtDesktop.launch(args, "Voidcraft", "images/icon.png", id = "voidcraft", relaunch = Relaunch.NewWindow,
  setup = () => app.start())(() => app.window())            // Desktop.launch takes the same

tray.menu := List(MenuItem("New window", () => Platform.openWindow("/")), …)
```

- **`setup` and `run`.** `setup` runs once, as the app starts, before its first window's content: its server and
  sockets, its tray, its settings, anything the app has one of. `run` runs for every window: the first, and each one
  opened after it, with that window acting (`Window.current`), so the `ui` it fills, the `Platform.path` it reads and the
  screen manager it runs are that window's. Both run on the thread that draws.
- **`Platform.openWindow(path)`** opens a window at an in-app path (`/w/3`) in this process, the size of the window
  acting and 32 pixels below and to the right of it, its content made by `run`. It returns true once the window is up.
  As on the web, it takes in-app paths only: a path must start with `/` and never with `//`.
- **`everyui.Window`.** `Window.current` is the window acting: the one an event came to (a key, a press, its resizing),
  the one a timer or a `Platform.later` was asked in (on the thread that draws), or the one being opened while `run`
  makes its content. `Component.window` is the window a component is in (one in none yet is the window acting's).
  `Window.all` lists the windows open. Each has its `root` (what `ui` is while it acts), `focused` and `away` (Vals),
  `pixelRatio`, `onClose`, `close()` (asking its leave guards first, as its close button does) and `raise()`.
- **What each window has of its own**: its root and what is in it; the focus (`Focus.focused`, `scope`, `home`, `page`,
  `visible`, the regions it is confined to, Back's and the keys' handlers: `Focus.onBack`, `onKey`); its screen manager
  (`ScreenManager.running`, and a manager's `host` is its `window`'s root); the shortcuts of its screen and dialogs
  (`Keymap.shown`, `Keymap.layers`); its dialogs (`Modal`), menus, toasts (`Toast`, `keepClear`) and tips (`Tooltip`);
  its paths (`Platform.path`, `pushPath`, `replacePath`, `onPath`, `canGoBack`, `canGoForward`, `back()`, `forward()`,
  and Alt+Left, Alt+Right and the mouse's side buttons in it); its values (`Platform.windowSetting`,
  `saveWindowSetting`, kept as long as it is open, as a browser window's session storage); its size and screen
  (`Platform.screenWidth`, `screenHeight`, `pixelRatio`, `refreshRate`, `onResize`); its focus among the system's
  windows (`windowFocused`, `onFocus`, `onBlur`); its being away (`onAway`, `onResume`: what is in it rests,
  `Component.isActive` false, as in a browser's hidden tab); its closing (`Platform.onClose`, `leaveGuard`,
  `leaveGuardWhile`); and its title (`Platform.setTitle`).
- **What the app has once**: `setting` and `saveSetting`, `UiScale` (the size the app is drawn at), the theme, the
  language and direction, `Focus.activity`, `Focus.settled`, the seams and their defaults, `Keymap.global`, the tray,
  notifications, the clipboard, the network and everything the app keeps in its own objects.
- **Reactions run in the window that attached them** (0.1.80). A reaction attached while a window acts (`attach`,
  `changes`, `on`, `once` on any `Var`, `Val`, `Channel` or `Stored`) runs, whenever it fires, with that window as
  `Window.current`, whoever fired it: another window, a socket's thread, a timer. A value worked out from others (a
  `Val`, a property bound with `:=`) is worked out again in the window it was first worked out in. So a value the app
  has once (its account, its conversations, the server's events) can be shared by every window as it is: each window's
  screens hear it as that window, and what they read of `ui`, `Platform.path`, the focus or the screen manager is their
  own. After the reaction, the window acting is the one before it. On another thread the window is that thread's
  alone while the reaction runs (`Window.current` there), so nothing of the drawing thread's is moved. A reaction
  attached with no window acting (before the first is made) is as it always was. The desktop's launchers turn this on;
  every other platform has the one window, and nothing is captured there. It is reactify's `ReactionContext` (4.3.0),
  which costs nothing where none is installed or nothing is current: a reaction attached with a window keeps it in a
  small wrapper (`reactify.reaction.ContextReaction`, what `attach` gives back, and what `reactions -= r` takes).
- **`Platform` calls are the window acting's.** Called from an event, a timer or `run`, that is the window the code is
  about. A binding read again later (`width := ui.size.width()`) reads `ui` again then, so bind to a root kept as the
  component was made (`val root = ui`) or to the component's own window (`window.root`), as EveryUI's own overlays do.
  Work done on another thread and handed back with `Platform.later` is told in the window acting as it runs: carry the
  window (`val w = Window.current`, then `w.within { … }`) where it matters.
- **The last window closed ends the app**, unless something keeps it going: a tray icon (`Tray.show`), or
  `Windows.keepRunning(true)` for an app with work of its own to go on with. Closed, a window's `onClose` (and
  `Platform.onClose` registered in it) is told, its screen manager stops, and what is in it is taken apart.
- **The primary.** The first process launched is the app's primary (`Windows.primary`). It shows the tray icon and
  notifications, and hears a launch of the app again, which ends as soon as it has handed itself over.
  - On Linux the primary is chosen on the session bus. It holds the well-known name `<id>.EveryUI`.
  - With no session bus (macOS, Windows, a Linux without one) it holds a lock on `primary.lock` in
    `$XDG_RUNTIME_DIR/<id>/` (else `<id>-<user>/` in the temporary directory), and answers on the Unix socket
    `primary.socket` beside it.
- **A second launch** does what `relaunch` says:
  - `NewWindow` (the default): the primary opens a window of its own at the app's start, and the launch ends before it
    shows anything.
  - `Raise`: the primary brings the window acting forward where one is shown, and the launch ends. Use it for an app
    with one window. A window never shown (a tray app's, or one launched with `--headless=1`) stays hidden.
  - `Separate`: this launch goes on as a process of its own beside the primary, its own windows in it. Where the
    primary ends, it takes over (the bus hands it the name, or it gets the lock), and its tray icon appears; until
    then its `Tray.show` is kept out of the tray, and `Tray.notify` does nothing.
  - `Independent`: no primary is chosen. Every launch is an app by itself with its own tray icon. A launch with
    `--freeze=`, `--screenshot=` or `--walk=` (a check's run) is always independent, and remembers nothing.
  A launch with `--new-window` (the desktop file's New Window) or `--path=` asks the primary for a window at its path
  whatever `relaunch` says (but `Separate` and `Independent`), and ends.
- **The hand-off has two steps.** The primary answers a launch as soon as it hears it, on a thread of its own (the
  bus's reader, the socket's), whatever its drawing thread is doing, and the launch ends on that answer; the window is
  opened after, on the drawing thread, however long its `run` takes (a heavy window holds the drawing thread for
  seconds: the launch has long ended). A launch waits two seconds for the answer (`Windows.HandOverWait`). Where none
  comes (a primary stopped or hung, or gone without letting go of its name or its lock), the launch says so ("[windows]
  the running app did not answer in 2003 ms: this launch goes its own way") and runs as a process of its own beside
  it, as `Separate` does. A primary going on after that answers the launch's request no and opens nothing: on the bus
  the launch said when it stopped waiting (`OpenBy`, `RaiseBy`), and on the socket the answer can no longer be
  written. A primary of an EveryUI before 0.1.80's second step is asked as before (`Open`, `Raise`).
- **A window whose `run` throws** (one `Platform.openWindow`, the desktop file's New Window or a launch handed over
  opened) is shown all the same, and the error reported (`everyui.error.Errors`, the log): by default with what its
  `run` made taken away, then "This window couldn't open.", the error's message and Close (`Window.showRunFailed`).
  `Window.onRunFailed((window, error) => …)` puts the app's own in its place, run with that window acting: close it
  (`window.close()`), show content of its own, or call `Window.showRunFailed`. Where the app's own throws as well,
  EveryUI's is shown. The launch that asked for it ended as the primary heard it, so the window is the running app's to
  decide on. The first window's `run` is the launch's own, and a throw there ends the launch as before.
- **Size and place.** As a window closes, its content's size and its place are kept (the setting `everyui.window`).
  The next launch opens at that size, and at that place. `--size=` and `--position=` override both.
- **Where each window is** (`Window.geometry`, a `Val[Option[WindowGeometry]]`): its frame's corner on the desktop and
  its content's size in logical pixels, whether it is maximised (the size and place are then the ones it goes back to),
  and its screen by a name that stays while the screen is there (Qt's connector, `DP-1`, else its size and place;
  JavaFX's bounds, `1920x1080+0+0`). It follows the window as it moves, resizes, is maximised or changes screen. It is
  None on every other platform. `--maximized` shows the first window maximised.
- **A session kept and brought back.** `Windows.session` is every window open, the first first, with its path and its
  geometry: keep it (a setting, a file) as the app goes, and as it starts again open the first with `--path=`, `--size=`,
  `--position=` and `--maximized`, and each other with `Platform.openWindow(path, Some(geometry))`, which opens it at
  that size and place, maximised as it was. A window whose screen is gone opens on the primary screen; either way it is
  held on the screen, as much of it as fits. **The place is honoured on X11, Windows and macOS only**: under Wayland a
  window cannot know or choose its place (its `x` and `y` read 0), and only its size and being maximised come back.
- **Window identity.** `id` (default: the title, lowercased with dashes: "Voidcraft Client" becomes
  `voidcraft-client`) is the app's desktop file's name, `<id>.desktop`. A desktop groups the windows under it:
  - Qt: `QGuiApplication::setDesktopFileName(id)` is Wayland's app_id, and the program's name, `id`, is X11's
    WM_CLASS.
  - JavaFX: the id is Glass's application name, which its windows' WM_CLASS is made of. JavaFX draws through X11, under
    Wayland through XWayland, so this works there too. It is set through JavaFX's internal `com.sun.glass.ui` API by
    reflection. Where JavaFX is on the module path and that package is not exported, the class stays `java`; add
    `StartupWMClass=java` to the desktop file there, or run with `--add-exports
    javafx.graphics/com.sun.glass.ui=ALL-UNNAMED`.
- **Workspaces.** Each window is the window manager's like any other. KWin puts a new window on the current
  workspace. Under Wayland the window manager places every window itself: Qt's windows ignore `--position=` there.
- **Memory.** A window costs what its own content costs, its process and libraries shared with the others. With the
  example's `--demo=windows` on Qt (Scala Native, offscreen): one window 90 MB resident, 56 MB its own (PSS); four
  windows in the one process 117 MB resident, 82 MB its own, about 9 MB a window more. As a process each (before
  0.1.80) every window took the first's 56 MB of its own again. `GC_MAXIMUM_HEAP_SIZE` caps a Qt app's heap, and `-Xmx`
  a JavaFX app's, now for all its windows together.
- **Memory with embeds** (Qt, Scala Native). An app with Monaco and a terminal (everyui-monaco-qt, everyui-terminal-qt),
  under Xvfb: a window that shows no embed takes 86 MB resident, 40 MB its own (110 and 62 while the binary linked Qt
  WebEngine, up to 0.1.68); one whose embeds are made but not yet shown, 114 and 59, with no WebEngine process; one
  showing both, about 520 MB resident with three WebEngine processes beside it, 435 to 455 MB its own in all. So an app
  pays for Chromium only once it shows an embed, and its windows share it. Of the plain window's own 40 MB: the binary
  about 14 (3.3 of it written as it starts), Qt's and the desktop theme's libraries about 10, the C heap 5, Scala
  Native's heap 2.4 (its reserve is address space, resident only as it is used), the X server's buffer for the window
  2, fonts 2, libcurl and OpenSSL 1, the stack 1. An app's own screens and data add to it. On the JVM
  (everyui-qt-jvm-web, the terminal demo's classes with the serial collector) a window with no embed takes about 155 MB
  resident and 84 MB its own; with a terminal shown, about 510 and 430 in all.

sbt-everyui writes no Linux desktop entries, so an app writes its own. To get a New Window action in the menu, the
taskbar and the dock, add these lines (`StartupWMClass` for X11, where the class is matched rather than the file's
name):

```ini
# ~/.local/share/applications/voidcraft.desktop (or /usr/share/applications), named for the launcher's id
[Desktop Entry]
Type=Application
Name=Voidcraft
Exec=/opt/voidcraft/voidcraft
Icon=voidcraft
StartupWMClass=voidcraft
Actions=new-window;

[Desktop Action new-window]
Name=New Window
Exec=/opt/voidcraft/voidcraft --new-window
```

`--new-window` hands itself to the running app, which opens the window in its own process, and ends; where the app
does not run yet, it starts it. The example's `--demo=windows` shows each window's path, its number and its process,
with New window in the window and in the tray's menu.

#### Moving to windows in one runtime (0.1.80)

An app that worked in several desktop windows did so because each was a process of its own, so anything it kept in a
global was one window's. With every window in one process, what is a window's must be kept per window. What to change:

1. **Split the launch.** What the app does once (its server's address, its sockets, its tray, a database, settings
   read at start) goes in `setup`; what makes a window's content stays in `run`, which now runs for each window.
   An app that leaves everything in `run` opens a second tray icon and a second connection for its second window.
2. **No screen manager or screen as an `object`.** `object App extends ScreenManager`, and screens as objects, can be in
   one window only. Make them classes and make a manager (and its screens) in `run`, for each window; reach the
   window's own with `ScreenManager.running` (the window acting's) or keep it on what the window's content holds.
3. **No component kept in a global.** A component is in one window. A panel, a drawer or a cache of views kept in an
   `object` and put up in each window would be taken from the first as the second shows it. Keep one per window: in
   what `run` makes, or in a map by `Window` (dropped in `window.onClose`).
4. **Window state that was a global.** What an app kept for "this window" (Voidcraft's `WindowState`: its id, its
   layout's keys) was one value a process, so one a window. Now it is a value per `Window`: keep it in what `run` makes,
   or key it by `Window.current` as `run` starts. `Platform.windowSetting` is per window as before, and so is a new
   window's: it starts empty.
5. **Bindings to `ui`.** `ui` is the window acting's root. A binding that reads it again later (`size.width :=
   ui.size.width()`) may read another window's if something else moves it on while another window acts; bind to a root
   kept as it was made (`val root = ui`) or to `window.root`.
6. **Work from other threads.** A socket's reply handed back with `Platform.later` runs in the window acting at that
   moment. Where the reply is for one window, carry it: `val w = Window.current` as the request goes, then
   `Platform.later(() => w.within(show(reply)))`. A value the reply is set on needs none of this: its reactions run in
   their own windows (`Reactions run in the window that attached them`).
7. **Services stay global.** The server's connection, the settings, the theme, the language, `UiScale`, a cache of
   data: one for the app, read by every window, as before. Push from the server reaches every window's screens through
   whatever they listen to.
8. **The last window closes the app.** An app that went on with its window closed (it had a tray icon) still does; one
   that wants to without a tray says `Windows.keepRunning(true)`. Closing a window takes what is in it apart; what an
   app did in `Platform.onClose` for "the app ending" is now told as each window closes, the last too.
9. **Relaunch.** `Relaunch.NewWindow` and `--new-window` open the window in the running app; nothing else is started.
   `Relaunch.Separate` still starts a process of its own for an app that wants it.
10. **Shared values and their reactions** (reactify 4.3.0). A reaction attached in a window runs in it, and a value is
   worked out again in the window it was first worked out in, whoever changes what it reads. What an app built for this
   can go: wrappers that put each reaction back in its window (Voidcraft's `WindowedVar` and `WindowedChannel`, its
   `WindowContext.inWindow`), and a peek into reactify's evaluation to tell which window a value belongs to (its
   `reactify.EvaluatingPeek` and `WindowContext.valWindows`): make the shared values plain `Var`s and `Channel`s again,
   and read `Window.current` where `WindowContext.acting` was read. `PerWindow` (a value made for each window) stays the
   app's.

Everything else is unchanged on every platform but the desktop's: the web, Android, a Roku and an Apple TV have the
one window, `Window.current` is always it, and `ui` is its root as ever.

### Android

The backend is plain JVM bytecode compiled against android.jar, published as a jar rather than an Android archive (it
has no manifest of its own, and its only resources, the layouts a home-screen widget is drawn with, are added by
`everyuiAndroidResources` where the app has widgets), and the app's build dexes it with everything else. An app's activity extends
`everyui.activity.EveryUIActivity`.

```scala
lazy val androidSdk = file(sys.env.getOrElse("ANDROID_HOME", sys.props("user.home") + "/opt/android-sdk"))
lazy val androidJar = androidSdk / "platforms" / "android-37.0" / "android.jar"
@transient lazy val apk = taskKey[File]("The app as a signed APK")

lazy val android = project.in(file("android"))
  .settings(
    libraryDependencies += "com.outr" %% "everyui-android" % everyuiVersion.value,
    resolvers += EveryUILibraries.google,
    libraryDependencies ++= EveryUILibraries.android,
    Compile / unmanagedJars += androidJar
      .map(j => Attributed.blank[xsbti.HashedVirtualFileRef](fileConverter.value.toVirtualFile(j.toPath))),
    Compile / scalacOptions ++= Seq("-release", "17", "-Ylegacy-lazy-vals"),
    apk := {
      val conv = fileConverter.value
      val assets = target.value / "apk-assets"
      IO.copyDirectory(everyuiFonts.value, assets / "fonts")
      AndroidApk.build(streams.value.log.info(_), androidSdk, "android-37.0", "37.0.0", "23", "37",
        AndroidRuntime.classpath((Compile / fullClasspath).value.map(e => conv.toPath(e.data).toFile)
          .filterNot(_.getName.endsWith(".aar")), "23", target.value / "android-runtime", streams.value.log.info(_)),
        everyuiAndroidManifest.value, everyuiAndroidResources.value, assets,
        Seq(everyuiAndroidRules.value, baseDirectory.value / "proguard-rules.pro"), target.value / "apk",
        baseDirectory.value / "out-apk" / "myapp.apk", version.value, 1, AndroidApk.debug,
        libraries = everyuiAndroidLibraries.value, profileRules = everyuiProfileRules.value)
    }
  )
```

**Android archives.** An app opens no `.aar` itself. The plugin opens every Android archive among the project's
resolved dependencies, EveryUI's (`EveryUILibraries.android`) and the app's own alike (Firebase, Play services, any
other `.aar` in `libraryDependencies`), and each once: one a module (`group:name`), however many ways it is reached, at
the version the resolution kept. Each archive's classes jar goes on the compile classpath (`Compile / unmanagedJars`),
so the app compiles against it and its program holds it, and `everyuiAndroidLibraries` hands each one to
`AndroidApk.build` (`libraries`), which dexes its classes where the program does not hold them already, applies the
shrinker rules it ships (`proguard.txt`) with the app's, and, where its classes read their own R class (WorkManager's
do), links its resources and writes that R class. Gradle links every archive's resources; here only those read are,
so a library's strings in eighty languages stay out of the APK. An archive's manifest is not merged into the app's:
the entries one needs (Firebase's services and meta-data, say) go in the app's own `AndroidManifest.xml`, as before.

`AndroidApk.build` counts every jar once: one of the same bytes as another is left out, and an archive's classes the
program already holds byte for byte (a copy the app's build opened itself) are taken once. A jar holding some of an
archive's classes, or other bytes for them (another version, opened by hand), stops the build with the archive and the
jar named, where R8 would stop on the first class "defined multiple times" naming neither. So a build that opened
archives itself (an `Aars.open` task, its jars in `unmanagedJars`, its rules passed to `AndroidApk.build`) drops all of
that and passes `libraries = everyuiAndroidLibraries.value`; an archive the app wants is a dependency like any other,
with its version named, `.intransitive()` and with `.artifacts(Artifact(name, "aar", "aar"))` as
`EveryUILibraries.android` names its own (an archive's dependencies are archives too, and only those named are taken).

Without widgets, `everyuiAndroidManifest` and `everyuiAndroidResources` are the app's own manifest and `res`, so the APK
is what it was; with them, they add what the widgets need (below).

The app's own `proguard-rules.pro` keeps its activity (`-keep class myapp.MainActivity { *; }`) and anything else the
manifest names; `everyuiAndroidRules` has the rest. A shipping build passes its release key as an
`AndroidApk.Signing`, a `Desugar` for the Java library on Android before 8, and `bundletool` for an app bundle.

**Baseline profile.** Every APK `AndroidApk.build` makes carries a baseline profile, so a new install starts in code
compiled ahead of time rather than in the interpreter. Its rules (ART's human-readable form, `baseline-prof.txt`) are
EveryUI's own, which everyui-android carries (`everyui/android/baseline-prof.txt`: its start, layout, text, lists, the
transcript, reactify, fabric and the Scala library, collected from the example app), those any Android archive ships
(androidx's `baseline-prof.txt`), and the app's: `profileRules = everyuiProfileRules.value` (`baseline-prof.txt`
under the project, passed over where it is not there). R8 renames them as it renames the program (`--art-profile`,
as the Gradle plugin has it do), Google's profgen (out of the Android Gradle plugin's jar, fetched once for the machine
into `~/.cache/everyui/profgen` and checked by its SHA-256) compiles them against the dex, and the APK stores them,
uncompressed and aligned, before it is signed: `assets/dexopt/baseline.prof` and `baseline.profm`, which
androidx.profileinstaller (`EveryUILibraries.profileInstaller`, in `android`) hands to ART on the first launch
(`everyui.activity.ProfileInstall`, five seconds after the first frame; compiled at the device's next idle
compilation), and `assets/art-profile/baseline.prof`, which ART reads itself as it installs the APK on Android 14 and
later where its ART module is recent enough (the API 35 emulator's 35.08 is, a Google TV Streamer's 34.09 is not):
there `adb install` and a sideload come out `speed-profile` at once. An app bundle carries it where Play reads it
(`BUNDLE-METADATA/com.android.tools.build.profiles`). A rule with a wildcard is passed over (R8 takes exact rules
only). `baselineProfile = false` builds without one.

The app's own rules are better collected than written: `everyuiCollectProfile` installs the app's APK
(`everyuiProfileApk := androidApk.value`) without its profile on an emulator of Android 14 or later
(`everyuiProfileDevice`, else `ANDROID_SERIAL`; a Google APIs image, where adb can be root and ART is told to save what
it ran, else a minute is waited for each launch), starts it cold once for each of `everyuiProfileLaunches` (each its
`am start` extras) for `everyuiProfileSeconds` (20), dumps what ART saw (`pm dump-profiles --dump-classes-and-methods`),
names it as in the source through the APK's own R8 mapping (the one `AndroidApk.build` keeps beside it, by the map id
in its dex) and writes it, sorted, as the first of `everyuiProfileRules`, those classes `everyuiProfileKeep` keeps
(`Seq("myapp/", "-myapp/debug/")`; every class by default). Commit the file and build again.

```scala
everyuiProfileApk := apk.value,
everyuiProfileLaunches := Seq(Nil, Seq("--es", "screen", "inbox")),
everyuiProfileKeep := Seq("myapp/"),
everyuiAndroidSdk := androidSdk
```


**Site-absolute paths off the web.** On the desktop and Android, an `ImageView`'s, a video's or a `WebView`'s
site-absolute source (`/images/logo.png`, `/api/portrait/3`) is read from the app's own files where it has one there:
`assets/` on the desktop, the APK's assets on Android. Otherwise it is read from the app's server, `Platform.origin()`
(the "everyui.origin" setting, which `Network.origin` is set from), where the app has one. The same goes for
`Platform.resolvePath`, which `Image(url)`, `Avatar`, `Backdrop`, `VectorIcon` and the others go through, and a query
(`?v=3`) is left out of the look for a packaged file. A picture that cannot be
had, missing from both, is a picture that failed to load, never an exception out of whatever asked for it.

**A picture's size.** An `ImageView` takes each picture's own size as its `image` is set (`sizedByPicture`, on by
default). A view the app sizes itself, such as an avatar or a picture fitted to a box, turns that off
(`sizedByPicture @= false`) and keeps its size whatever picture comes. `Avatar`, `ImageViewer`, `AttachmentChip` and
`ImageView(source, height)` do so.

**A picture out of sight.** An `ImageView` out of sight lets its decoded picture go and draws it again as it comes
back, its `image` remembered either way: one in a tab not shown, in a group hidden by another maximized or set aside
(`TabGroups`), or in a card scrolled out of a `ScrollContainer`'s view off the web, which draws them again as the
card comes back into it, not before. An app hiding a view of its own the same way says so with
`ImageView.showing(view, on)`. What letting go frees is each platform's: the web takes the `<img>`'s `src` away (set
again from the page's own store of pictures, with no fetch), the desktop's and Android's views drop their bitmap (held
on only by the platform's cache of pictures, which lets the longest unwanted go), and a Roku's Poster and tvOS's view
their texture. A screen left behind (on the back stack, or kept to be shown again) lets its pictures go as the next is
shown, and takes them up as it is shown again; what is hidden under it (a tab kept but not shown) is left as it was.
`showBytes(bytes, mime)` shows a picture from bytes through a source made for the view alone (`Files.source`), which
it lets go (`Files.release`) as another picture takes its place or the view is disposed of.

**A picture not yet near.** On the web every `ImageView`'s `<img>` is `loading="lazy"` and `decoding="async"`, its
box's width and height stated on it as well: one built ahead of the view, or culled out of it, asks for nothing until
the browser sees it near the view, and decodes off the page's thread. An engine without them (Chromium 38, webOS 3)
fetches at once; the box is EveryUI's either way, sized before the picture comes, so nothing moves as it does. Other
platforms ask for a picture as its view is given it, so on every platform a picture is asked for once its card is
made: in a `LazyColumn`, `LazyRail` or `VirtualGrid` (under Collections) that is as the card comes near the view, and
what is made there is within what is drawn, so its picture is asked for once and then let go and kept as above.

**Pictures kept out of sight (`ImageBudget`).** A picture going out of sight is kept, its source still set, while the
pictures so kept fit in `ImageBudget.megabytes` (each counted as decoded: 4 bytes a pixel at its own size); past it,
the one longest out of sight is let go as above, and drawn again from its source as it comes back. A kept one comes
back at once, as it was: a rail scrolled back, a screen gone back to. One in sight for less than `ImageBudget.seenMs`
(100: built out of sight and culled the turn it was made, or passed in a fling) is never kept, nor one disposed of.

| | budget |
|---|---|
| a browser on a TV (`Platform.remoteNavigation`: webOS, Tizen) | 16 MB |
| any other browser | 32 MB |
| the desktop, Android, a Roku, Apple's | none, each let go at once: the platform keeps a cache of its own, or has no memory to spare |

Below Full it is halved, and quartered at Minimal (`Quality`). An app sets its own, and may let every kept one go
when it is short of memory:

```scala
ImageBudget.megabytes @= 8.0          // 0 lets each go as it leaves the screen
ImageBudget.trim()                    // every one kept out of sight let go now
```

`ImageBudget.heldBytes` and `held` are what every picture drawn or kept holds, and `keptBytes` and `keptCount` those
kept, on every platform: `FrameLog`'s memory line says them. A picture is decoded at its own size wherever it is
drawn (the web's, the desktop's and Android's; Apple's decode to the size drawn), so ask a picture's source for the
size it is drawn at, its box in the app's units times `Platform.pixelRatio()` (on a TV's browser the TV's units are in
the ratio already: `TvUnits`), never larger: a 3840 by 2160 backdrop in a 1280 by 720 page holds nine times what it
shows. While frames are logged (`perf=1`) the first twenty pictures with more than twice the pixels they are drawn at
are said (`images: 942x260 drawn at 120x180, 11x the pixels: <address>`).

**Which pictures each platform draws.** `Image(url)`, `ImageView` and `Avatar` take an http(s) URL, a site-absolute or
relative path of the app's own files, or a `data:` address (base64 or percent-encoded).

- **Web**: whatever the browser's `<img>` reads: PNG, JPEG, GIF, WebP, AVIF and SVG (as an `<img>` draws one: its own
  shapes, text and effects, no scripts and nothing it would fetch).
- **Desktop**: PNG, JPEG, GIF and BMP through JavaFX, and SVG through EveryUI's own reader (below).
- **Android**: whatever `BitmapFactory` reads (PNG, JPEG, GIF, WebP, HEIF), and SVG through EveryUI's own reader.
- **Qt (Linux desktop)**: whatever Qt's image readers decode (PNG, JPEG, GIF, BMP, and WebP where its plugin is), and
  SVG through QtSvg, drawn from its vectors at the view's size. A length in percent is a share of the viewport it is
  in, as in a browser (0.1.80: QtSvg alone reads it as pixels, so a `<rect width="100%">` filled 100 pixels of the box
  and no more); an SVG whose width and height are in percent takes its natural size from its viewBox.
- **Apple TV, iPhone, iPad**: whatever ImageIO reads (PNG, JPEG, GIF's first frame, WebP, HEIF), and SVG through
  EveryUI's own reader, drawn with Core Graphics (below). A picture is fetched with URLSession (one download however
  many views ask; kept on disk by its URLCache, 256 MB, as the server's headers allow, and in memory, decoded, as long
  as memory allows), read off the main thread and decoded only as large as the view draws it on the screen
  (ImageIO's thumbnail, at most 4096 on its longer side), so a 4K backdrop in a 1080p box takes the memory of a 1080p
  one; it is decoded again larger where the view grows. A view asked for another picture, or for none, drops what it
  showed at once and never shows one that comes for an address asked for before; a download nobody waits on any
  longer is cancelled. `Platform.identify(app)` names the app in the User-Agent pictures are fetched with. A view's
  `blur` blurs its picture on the device (Core Image) and `tint` draws it in one colour.
- **Roku**: PNG and JPEG (and what else the device's own image view reads), and no SVG. One named as an SVG (by its
  .svg, or a `data:image/svg+xml` address) comes as 0 by 0, so an `Avatar` keeps its initial, and the console says
  `Image: <url> is an SVG, which a Roku cannot draw` once for it.

A picture that cannot be had (no connection, no such host, a status other than 2xx, no such file) comes as 0 by 0 on
Android and Apple, and the console says `Image: <url> could not be loaded (<why>)` once for it, the address as
`LoggedAddress` shows it (no query).

An SVG is known by its type (`image/svg+xml`), its .svg, or its first bytes, as when a server sends one with no type
and no extension: its first element is `<svg>` (or `<svg:svg>`), after any byte-order mark, white space, `<?xml …?>`,
comments and DOCTYPE (`SvgImage.sniffed`), so other XML (`<rss>`, an Android `<vector>`) is not read as one. It is
drawn with the platform's own vector drawing (Android's Canvas and Path into a Bitmap; JavaFX's GraphicsContext,
snapshotted; Core Graphics' paths into a bitmap context on Apple, `AppleArtPen`), at the size the view shows it
times the screen's density, and drawn again larger where a view shows it
larger, so it stays sharp. Its size as `Image` reports it is its own: its `<svg>`'s width and height, one of them with
the other in the viewBox's proportion, else the viewBox's.

What the reader draws (`everyui.draw.VectorArt.parse`, which `VectorIcon` uses too):

- `<path>` (every command, arcs included), `<rect>` (corners rounded by rx and ry), `<circle>`, `<ellipse>`, `<line>`,
  `<polyline>` and `<polygon>`, in `<g>`, `<a>` and `<svg>`.
- `fill`, `stroke`, `stroke-width`, `stroke-linecap`, `stroke-linejoin`, `fill-rule`, `fill-opacity`,
  `stroke-opacity`, `opacity` and `color`, as attributes or in `style`, each handed down from the groups round a shape.
  A group's `opacity` is each of its shapes' own: where two overlap, the one under shows through.
- `transform`: matrix, translate, scale, rotate (about a point too), skewX and skewY, through every group.
- The viewBox, and `preserveAspectRatio`'s alignment (xMinYMin to xMaxYMax, or none), always as meet.
- Colours by name, #rgb, #rgba, #rrggbb, #rrggbbaa, rgb() and rgba() (numbers or percentages), none and
  `currentColor` (its `color`, else black).

A gradient is drawn in its first colour. Text, `<use>`, an embedded image, a filter, a mask, a clip, a marker, a pattern
and a CSS `<style>` are not drawn: the rest is, and the console says what was left out, once for each picture
(`Image: <url> is drawn without its gradients (drawn in their first colour), text`). A picture that came but is neither
an image the platform reads nor an SVG says `Image: <url> could not be decoded (not a raster image or SVG?)`, once,
and comes as 0 by 0. The reader never throws, whatever a file holds: a malformed or cut-short SVG is drawn as far as
it reads, or not at all. Each of these lines (and a picture that failed to load) gives the address as
`everyui.log.LoggedAddress` does: `scheme://host/path` alone, `?…` where it had a query (a signed address's signature
is never logged), and a `data:` address as its media type and length.

### The Roku

The Roku runs no JVM: the app is compiled against everyui-roku (keeping its trees with `-Yretain-trees`), then
everyui-compiler translates its TASTy, with everyui-roku, reactify and Spice's durable client compiled through, into a
SceneGraph channel. Anything it cannot translate fails the build, each listed at its Scala source
(`-Deveryui.allowGaps=true` lets such a channel through to look at).

```scala
@transient lazy val emitRoku = taskKey[File]("The app as a Roku channel in out-roku/")

lazy val roku = project.in(file("roku"))
  .settings(
    libraryDependencies += "com.outr" %% "everyui-roku" % everyuiVersion.value,
    Compile / scalacOptions += "-Yretain-trees",
    emitRoku := {
      (Compile / compile).value
      val conv = fileConverter.value
      val out = RokuChannel.emit(streams.value.log.info(_), everyuiCompiler.value, (Compile / classDirectory).value,
        (Compile / fullClasspath).value.map(e => conv.toPath(e.data).toFile), everyuiEmitLibraries.value,
        baseDirectory.value / "out-roku", baseDirectory.value, "MyApp")
      RokuChannel.assemble(out, everyuiRokuRuntime.value, Seq(baseDirectory.value / "images"),
        Seq(everyuiFonts.value), Nil, Some(baseDirectory.value / "channel-art"))
      RokuChannel.version(out, "1.0.0")
      out
    }
  )
```

`channel-art` holds the channel's icons and splash screens (`icon-fhd.png`, `icon-hd.png`, `icon-sd.png`,
`splash-fhd.png`, `splash-hd.png`, `splash-sd.png`). Lint the channel with brighterscript before sideloading it:
a channel the Roku refuses to compile wipes the dev channel and what it kept. `RokuChannel.packageChannel` makes the
store package on a keyed Roku.

#### A package of 4 MB: remote assets (`RokuChannel.remote`, `RokuRemote`)

Certification (3.7) holds a channel's package to 4 MB. `RokuChannel.remote`, after `assemble`, keeps in the package
only what the channel needs to start, moves the rest to a remote bundle for the app's server to host, and fails the
build if the package is still over its budget, naming its biggest parts and files:

```scala
      RokuChannel.assemble(out, everyuiRokuRuntime.value, Seq(images), Seq(everyuiFonts.value), files, Some(art))
      RokuChannel.remote(streams.value.log.info(_), streams.value.log.warn(_), out,
        RokuRemote("https://cdn.example.com/roku",
          coreFonts = Seq("Roboto-Regular.ttf", "Roboto-Medium.ttf", "MaterialIcons-Regular.ttf"),
          languages = Seq("en")),
        baseDirectory.value / "out-roku-assets")
```

`RokuRemote` decides, by globs over the files' paths in the package (`*` within a directory, `**` across them):

| Setting | Default | |
| --- | --- | --- |
| `base` | (required) | where the bundle is served, https; `""` sends nothing and only checks the budget (`RokuRemote.none`, or `RokuChannel.budget(log, out)`) |
| `remote` | `images/**`, `fonts/**`, `sounds/**`, `l10n/**` | what goes to the bundle |
| `local` | `images/rr/**` | what stays whatever `remote` says: the corners every rounded box is drawn with |
| `coreFonts` | Roboto Regular and Medium, Open Sans Regular and SemiBold, Material Icons | the faces that ship (file names under `fonts/`) |
| `languages` | `en` | the translations that ship (`l10n/app_en.arb`: a name that is the code or ends `_<code>`) |
| `prefetch` | `fonts/**` | fetched in the background, one at a time, five seconds after the start; a script's face (`fonts/fallback-*`) never |
| `transcode` | `Some("mp3")` | a remote WAV's compressed form for an Audio node (`"mp3"` or `"m4a"`, by ffmpeg); the WAV goes too |
| `needTranscoder` | `false` | fail the build without ffmpeg, rather than send the WAVs alone with a warning |
| `budget` | 4,000,000 bytes | the most the package may come to, zipped as a sideload is |
| `allowHttp` | `false` | an http `base`, for a test against a local server only |

The manifest, the code, the icons and splash screens, and `<name>.txt` flags at the root always ship.

**The bundle** is a directory of the remote files, each named by the SHA-256 of its bytes and its extension
(`<hash>.png`, `<hash>.9.png` for a 9-patch, `<hash>.ttf`, a sound's `<hash>.wav` and `<hash>.mp3`), with
`everyui-assets.json`, the table the channel also carries at `pkg:/everyui-assets.json`: each remote path's hash
(`h`), extension (`e`) and size (`s`), a font's stand-in (`f`, the core face of its family nearest its weight, else
the plainest), a sound's compressed form (`mh`, `me`, `ms`), the `base` and what is prefetched. Serve the files at
`<base>/<hash>.<ext>` over https; named by their contents, every release's can sit side by side in one place, so copy
each release's bundle in beside the last without deleting, and the channels already installed go on finding theirs.
The table in the bundle is for reference; nothing fetches it.

**On the device**, a path the build sent away (`pkg:/images/x.png`, as `Platform.resolvePath` gives it) resolves to
its copy in `cachefs:` once fetched (kept across launches while the device has room, and listed again as the channel
comes back from behind another; `tmp:` where `cachefs:` cannot be written), and otherwise:

- a picture to its address, which the Poster reads itself, a copy fetched in the background for the next launch;
- a sound to its address, always: Roku documents a SoundEffect as playing the package's WAVs or a server's, not a
  file in `cachefs:`, and keeps what it downloads; an Audio node is given the compressed form;
- a font to its stand-in, the face fetched at once and the words in it drawn and measured again as it arrives (a face
  for Chinese, Japanese, Korean or Arabic is fetched as the app's language is set to one, or as words in it are
  first drawn);
- a translation fetched before `Platform.readText` hands it over.

Every fetch goes through the runtime's HTTP workers, one file at a time, never on the render thread; a file is kept
only once its size and SHA-256 are the table's, and a cached copy no longer in the table (an earlier release's) is
taken out a few seconds after the start. A file that cannot be had is said once (`[assets] images/x.png could not be
fetched (404 ) from https://…: left out`) and left out: no picture, the stand-in face, an empty translation (the app's
own words). The base is the build's unless the registry's `assets_base` (`Platform.saveSetting("assets_base", url)`,
read at the next start) or a launch's `everyui_assets=<url>` says otherwise; one that is not https is said once and
nothing is fetched.

A Font node's `uri` is documented for the package's files only. As each fetched face is first drawn the console says
how wide a line is in it and in its stand-in (`[assets] fonts/Roboto-Bold.ttf drawn from cachefs:/…: 480 wide where
its stand-in is 426`); the same width on a device means it drew the stand-in, and the face has to ship.

The example's `roku/emitRoku` with `-Deveryui.rokuAssets=<base>` is split so, with Arabic and CJK faces cut to
`demo=remote`'s words, into `roku/out-roku-assets`; `demo=remote` draws a picture, Roboto Mono, Chinese, the French
translation and a cheer from it.

#### Fields and the Roku's keyboard

A Roku has no text field of its own (`Platform.nativeInput()` is false), so a `TextInput`, a `TextArea` or a
`SearchField` shows its words, and OK on it opens Roku's own keyboard, a `StandardKeyboardDialog` over the app with
voice entry where the remote has a microphone (`Platform.editField`), headed by the field's label (a search box's
placeholder) and holding its value. Its keyboard follows what the field says it is, as certification asks for an email
address, a password and a PIN (criterion 4.12):

| The field | `keyboardDomain` | Hidden |
| --- | --- | --- |
| `numeric` (a PIN), or `autofill` a one-time code, a phone number, a card's number or code | `numeric` | if `secure` |
| `secure`, or `autofill` `CurrentPassword` or `NewPassword` | `password` | yes |
| `autofill` `Email` or `Username` | `email` | no |
| `autofill` `OneTimeCodeText` | `alphanumeric` | no |
| anything else | `generic` | no |

Done hands the words to the field (its `value`, and a `TextInput`'s or a `SearchField`'s `submitted`); Cancel and
Back leave it as it was. The app's focus stays on the field throughout, and the app hears no key while the dialog is
up. The console says what was opened and how it closed (`[keyboard] open: domain email, secure false, 0 characters,
'Email'`, `[keyboard] done: 15 characters`, `[keyboard] cancelled`), never the words. `demo=keyboard` in the example
app has a field of each kind.

#### Certification beacons (`Platform.launchComplete`, `Platform.beacon`)

Roku's certification times a channel's launch by beacons it sends. EveryUI sends none of the launch's by itself (only
`AppResumeComplete`, as Instant Resume brings the channel back): the app says when it is ready, since only it knows
which screen is its first real one. `Platform.launchComplete()` sends `AppLaunchComplete`, once however often it is
called: as the home screen can be used, or on a deep link to something to play, as its first frame plays. A screen
shown before home (a sign-in, a profile picker) is bracketed by `Platform.beacon("AppDialogInitiate")` as it comes up
and `Platform.beacon("AppDialogComplete")` as it goes, so its time is not counted as the launch's.
`Platform.beacon("AppLaunchComplete")` is `launchComplete`. Each is said on the console (`[beacon] AppDialogInitiate`).
Both are there on every platform, and do nothing but on a Roku, so shared code calls them as it is.

```scala
Platform.beacon("AppDialogInitiate")      // the sign-in is up
// … signed in
Platform.beacon("AppDialogComplete")
Platform.launchComplete()                 // home can be used
```

#### Signed in (`Platform.signedIn`)

An app that needs a sign-in (a subscription's) must tell Roku whether the viewer is signed in (certification's 4.3,
"must use the Roku Event Dispatcher"). `Platform.signedIn(true)`, said as the app starts with an account it kept and as
the viewer signs in, sends RED's `Roku_Authenticated` event, as Roku's "Prioritizing authenticated apps" shows: an
`AnalyticsNode` of the `roku_analytics` component library (every channel's manifest names it,
`sg_component_libs_required=roku_analytics`), RED made its provider (`init = {RED: {}}`), and the event set on its
`trackEvent`. It is sent once a launch, and again as Instant Resume brings the channel back while signed in;
`Platform.signedIn(false)` sends nothing (RED has no event for it), and a later `true` sends it again. Each is said on
the console (`[signin] Roku_Authenticated sent through the Roku Event Dispatcher`), and `reddebug=1` at launch turns on
the node's own debug lines. It does nothing elsewhere, so shared code calls it as it is. The example's
`demo=device` says it as it starts with `signedin=1`.

```scala
if (session.isDefined) Platform.signedIn(true)   // as the app starts
// … signed in, or out
Platform.signedIn(account.isDefined)
```

#### Where a frame's time goes (`rokuperf=1`, `httplog=1`)

Launched with `rokuperf=1` (an ECP launch parameter), the runtime says on the console what each frame did that did
anything, or took 50 ms or more, as the next begins: its length, the app's update in it (`tick`), the keys handled and
how long they took, the later and after turns, what is left (`sg`: SceneGraph drawing, and any handler not timed),
the nodes made and taken out, the runtime's writes to nodes and the texts measured:

```
[perf] 312ms: tick 4, keys 1 in 280, later 20, after 0, sg 8; nodes +14 -3, writes 220, measures 6
```

With it, or with `httplog=1`, each HTTP request says where its time went: waiting for one of the eight workers, on the
wire (each worker keeps its connection from one request to the next), and back to the render thread, which waits for
whatever the render thread is doing first:

```
[http] uiHttp12 200 POST https://api.example.com/x: 540 ms = queued 3, wire 520, back 17
```

A video says how long it took from being asked to play to playing (`[video] uiMedia3 playing 2400 ms after it was
asked (the device: 2.1 s)`), and the cycle collector how long each run took (`[gc] freed 120 of 9000 in 640 ms`); it
runs two seconds after the last screen was let go, and waits while the remote is in use. The example app's
`demo=railperf`, `demo=pageopen` and `demo=httpperf` are the cases to run it over.

A channel already running (as a sideload leaves it) is not started again by an ECP launch: Roku resumes it, or hands
the launch to it as an input event. The flags are read again whenever a launch reaches it, so `rokuperf` and `httplog`
are turned on (`=1`) or off (`=0`) there and then, without a cold start, by a launch, a resume or ECP's `/input`:

```
curl -d '' "http://<roku>:8060/input?rokuperf=1"
curl -d '' "http://<roku>:8060/launch/dev?rokuperf=1&httplog=1"
```

To keep them on for every start, `everyui_perf=1` the same way writes `everyui_perf` = `1` into the channel's settings
(the registry's `everyui` section), and turns both on now; `everyui_perf=0` takes it out and turns them off. An app may
set it itself, from a hidden switch of its own: `Platform.saveSetting("everyui_perf", "1")`, read at the next start.
A flag given with a launch wins over the key for that run. The console says each change (`[perf] counting each frame
(rokuperf=1)`, `[perf] off`, `[perf] kept on for every start (everyui_perf=1)`, `[http] timing each request
(httplog=1)`).

### The Apple TV

The same compiler writes the app as Swift (`App.swift`, `App2.swift` and on, a megabyte or so each), and
`AppleApp.assemble` puts the runtime, the launcher, the Info.plist, the icons and the assets beside it. The build itself
is Xcode's (swiftc and actool, on a Mac); EveryUI's `tools/tvos-run.sh` shows the commands. Give swiftc every
`App*.swift` and `-j` with the Mac's cores (`-j$(sysctl -n hw.ncpu)`): the parts are type-checked in parallel, which
takes a large app from many minutes on one core to a minute or two. `AppleApp.emit` fails, listing each, on anything the
compiler cannot translate, as `RokuChannel.emit` does, a function the Swift calls that the Swift runtime lacks among
them; `-Deveryui.allowGaps=true` emits such an app anyway.

The same Swift builds for an iPhone and an iPad (`tools/tvos-run.sh --ios`): the runtime chooses what differs between
them as it is compiled, with `#if os(iOS)`, so one emitted app serves both. A WebView is a WKWebView on iOS, and WebKit
is imported, and linked, only there (`otool -L` on a tvOS build shows no WebKit); on tvOS `Platform.webViews()` is false
and the view an empty box (see WebView).

An Apple TV and an iPhone or an iPad are told apart as the app runs, by UIKit's idiom (`UIDevice.userInterfaceIdiom`,
and `#if os(tvOS)` where the build itself differs). On an Apple TV `Platform.kind` is `TvOS`, `remoteNavigation()` is
true and the focus is always shown, as before. On an iPhone or an iPad (and an iPad app on a Mac) it is `IOS`:
`remoteNavigation()` is false, `touchSupport()` true, `pointerSupport()` true while a trackpad or a mouse is attached
and `keyboardSupport()` while a keyboard is, so the focus is shown only once keys move it, as on an Android phone (the
pointer-focus ruling), and nothing is lit at launch; `Tooltip.onFocus`, `UiScale.followsSystem` and the rest that ask
`remoteNavigation()` follow. A finger's touch is heard as Android's is: what it goes down on hears it to its lift, a
finger held on what has a menu asks for it, a drag along a scroll further than a tap may is the scroll's, and a lift
where it went down is a click; an iPad's trackpad or mouse also hovers (enter, leave, moves), scrolls with two fingers or
a wheel, and its secondary click is button 2 (`Platform.pointerFinger()` is false for it). A keyboard's keys come by
the web's names (Escape, Return as Enter, the arrows, the characters typed), with their modifiers. `deviceName()` is
UIDevice's name ("iPhone", "iPad", "Apple TV"), `deviceModel()` the hardware's ("iPhone18,1"), `language()` the first
language the person prefers ("en-US"), `systemColorScheme()` the system's light or dark on an iPhone or an iPad (an Apple
TV's stays "dark"), and `pixelRatio()` the screen's scale (2 or 3) on them.

`Platform.appVersionName()` and `appVersion()` read the bundle's CFBundleShortVersionString and CFBundleVersion, as
Android's read its versionName and versionCode. `AppleApp.version(out, release, code)`, after `assemble`, writes them:
the release's numbers (`2.0.0` of `2.0.0-SNAPSHOT`) and the build's number, which a store upload has to raise.

On an iPhone or an iPad the app is laid out inside the safe area (see "A phone's screen" above): the root is placed
inside what the status bar, the Dynamic Island or the camera, the home indicator and the rounded corners leave, at each
rotation and each split-view or Slide Over size (`Platform.onResize` tells the app), `Platform.screenWidth()` and
`screenHeight()` are its size and `safeArea()` says what was taken. Round it is the root's own ground, and the status
bar's words are dark or light against it. The Info.plist template lets an iPhone turn to either landscape and an iPad
to all four. An Apple TV keeps its whole screen, as a Roku does: its overscan margins are the app's to keep.

`Platform.onError(f)` (and `onUncaught`, which `everyui.error.Errors` listens through) hears every error nothing caught,
as a Roku's does: one thrown out of a handler the platform calls (a key, a touch, a frame, a timer, a request, a socket,
a web page, a player, the lifecycle), a started task's failure, and an Objective-C exception, with its message
("RuntimeException: what went wrong") and where it was thrown out of (an Objective-C exception's stack); the app goes on.
A crash the app cannot go on from (a Swift trap, a bad access, an abort) is noted as it happens and told to the hook at
the next launch, once, as "the app ended on signal N". `Platform.errorsSeen()` counts them.

The app's own files are in its bundle, as an APK's are in its assets and a channel's in its package: `AppleApp.assemble`
puts each of its `files` at its path there (`"l10n/app_en.arb" -> file`), and a build copies everything `assemble`
wrote but the Swift, the Info.plist and the icons into the bundle as it lies (tools/tvos-run.sh does).
`Platform.readText` reads one by its path, a leading `/` being the bundle's root (`Strings` reads
`/l10n/app_en.arb`), as well as a `file:` URL or an http(s) one, off the main thread, and answers on it; a file the
bundle lacks is answered with "", as on Android and a Roku, and the console says which (`[ui] readText: no such file
…`). A query or a fragment on a path (`?v=3`) is left off, as Android leaves it.

HTTP and WebSockets are URLSession's (the network module's `network/native`, which the Roku shares). A request sends
its headers, and a text body with its `contentType` unless a header names one, as Spice's client does elsewhere; it
follows redirects, answers with the status, the headers and the body whatever the status, and fails its task (a
`RuntimeException` saying why: no connection, no such host, a refused certificate, App Transport Security) where no
answer came, as Spice's client does, rather than answering with a status of -1. A call's `timeout` fails the task with
a TimeoutException once it passes; URLSession's own minute without a byte holds otherwise. A WebSocket is a
`URLSessionWebSocketTask`: text frames each way (a binary one read as UTF-8), messages up to 64 MB, a close from the
app reported as 1000 and a lost line (a failed read or send) as 1006, so `Network.durable` reconnects and resumes as it
does on Android. EveryUI's Info.plist template allows plain `http://` and any certificate authority's HTTPS
(`NSAppTransportSecurity`'s `NSAllowsArbitraryLoads`), as the example's Android manifest allows cleartext; an app with
a plist of its own sets it there if it talks to a server over plain HTTP, or URLSession refuses the request and the
task fails with App Transport Security's reason. demo=net checks the files and the network with EveryUI's `server/`.

The system's services, as Android's are: `Platform.openUrl` (and `navigate`) asks the system to open the address (the
browser, or the app that owns its scheme); an Apple TV has no browser, so a web address opens nothing there, and what
nothing opens is logged (`[ui] openUrl: nothing opens …`) and otherwise ignored (`openUrl(url, done)` tells `done`
the system's answer, as on every platform: true where something took it; a Roku, which has no browser, says false). On
an iPhone or an iPad the clipboard
is the general pasteboard (`Clipboard.copy`, `copyRich` and `copyMarkdown` with their HTML beside the text, `read`);
an Apple TV has none. `Platform.systemTextScale()` is the text size the person chose (Larger Text, Dynamic Type) as a
scale of the default, body text's size at it over its size at Large (1.1 at Extra Large, 2.8 at the largest
accessibility size), followed as it changes, so `UiScale.system` draws the app larger as Android's font scale does (held
to what leaves it 320 across); an Apple TV says 1. `keepAwake` turns the system's idle timer off and on, `announce`
and `alert` speak through VoiceOver where it is on, `setting`/`saveSetting` are kept in the app's UserDefaults (under
`everyui.<name>`) and `secret`/`saveSecret` in the Keychain, a generic password of the bundle id's, kept on this
device only; an app the Keychain refuses (signed with no entitlements) keeps its secrets with its settings and says so
once in the log. `tools/tvos-run.sh` gives its simulator build the entitlements Xcode would, so the Keychain is used
there too.


```scala
@transient lazy val emitSwift = taskKey[File]("The app as Swift, with what an Apple TV build takes, in out-swift/")

lazy val tvos = project.in(file("tvos"))
  .settings(
    libraryDependencies += "com.outr" %% "everyui-tvos" % everyuiVersion.value,
    Compile / scalacOptions += "-Yretain-trees",
    everyuiAppleInfoPlist := baseDirectory.value / "Info.plist",   // or EveryUI's template, left unset
    emitSwift := {
      (Compile / compile).value
      val conv = fileConverter.value
      val out = AppleApp.emit(streams.value.log.info(_), everyuiCompiler.value, (Compile / classDirectory).value,
        (Compile / fullClasspath).value.map(e => conv.toPath(e.data).toFile), everyuiEmitLibraries.value,
        baseDirectory.value / "out-swift", baseDirectory.value)
      AppleApp.assemble(out, everyuiSwiftRuntime.value, everyuiAppleInfoPlist.value,
        Some(baseDirectory.value / "Assets.xcassets"), Seq(baseDirectory.value / "images"), Seq(everyuiFonts.value),
        (baseDirectory.value / "l10n" * "*.arb").get().map(f => ("l10n/" + f.getName, f)))   // read by their paths
      AppleApp.version(out, version.value, 42)   // the release, and the build's number (Android's versionCode)
      out
    }
  )
```

#### Driving an app on the simulators (`tools/apple-drive.sh`)

A build made to be driven takes a test's input, as a Roku takes ECP's: compiled with `-D EVERYUI_DRIVE` and launched
with `--drive=<port>` (or `SIMCTL_CHILD_EVERYUI_DRIVE=<port>` in `xcrun simctl launch`'s environment), it listens on
`127.0.0.1:<port>`, which the simulator shares with the Mac, and does what each line says through its own input: a tap
is a touch the app hears as any other, a key a key. Nothing touches the Mac's own mouse or keyboard. A release build is
compiled without the flag and has none of it; one with it listens only when launched to. `tools/tvos-run.sh --drive
[--ios]` builds EveryUI's example so and leaves it running; `tools/apple-drive.sh` (MAC, DRIVE_PORT, DEVICE) sends:

Two simulators driven at once each need a port of their own, as they share the Mac's loopback: an app that finds its
port taken says so in its console (`[ui] drive: ERROR could not listen on 127.0.0.1:<port> (Address already in use):
another app holds the port…`), and a drive sent there reaches the other app. So `tools/tvos-run.sh --drive` launches
each simulator's app on a port of its own, 47100 to 47899 from its UDID, unless DRIVE_PORT names one, and
`tools/apple-drive.sh` with DEVICE set (its UDID or its name) finds the same port; it asks the app first which
simulator it is on (`ping` answers with `udid=` and `port=`) and stops, saying which, where it is another's. With
DEVICE unset it goes to 47001, the booted simulator's, unchecked.

A build made to be driven and launched with `--voiceover=heard` takes VoiceOver to be on, and says on its console what
VoiceOver is given as the focus lands and a live part speaks (`[voiceover] focus Save | Saves your changes`,
`[voiceover] announce Saved`), so a test reads what VoiceOver would say with no VoiceOver speaking on the Mac (a
simulator's VoiceOver speaks through the Mac's speakers). EveryUI's `tvos/macCheck` reads demo=speech so.


| Command | What it does |
|---|---|
| `ping` | the platform, the device, whether a remote drives it, the version |
| `tap x y`, `hold x y [ms]`, `swipe x1 y1 x2 y2 [ms]` | a finger, at the screen's points (a screenshot's pixels over its scale) |
| `key name` | `up`, `down`, `left`, `right`, `select` (`ok`, `enter`), `back` (`menu`), `escape`, `tab`, `space`, `backspace`, `play`, or any web key name |
| `type words` | into the text dialog that is up (`key enter` is its Done, `key escape` its Cancel), else a key a character |
| `press label` | a tap on the middle of what is showing named so: its label or its words, exactly, then in any case, then a part; what takes the focus first |
| `find label`, `labels`, `focused` | where something is; each focusable thing showing, by name and place, each once, the topmost layer's first; what has the focus |
| `screenshot [file]` | the simulator's screen (`xcrun simctl io … screenshot`), on its own line of the shell (not in a script of lines) |

Showing, for `press`, `find` and `labels`, is what a tap at its middle would reach now, as the app finds what a touch
is on: nothing round it hidden, its middle on the screen and inside whatever cuts it to a box (a list's row scrolled
away is not), and nothing that hears the pointer over it there (a drawer's scrim covers the screen behind it, so its
buttons are left out until the drawer closes).

Each answer is a line starting `ok` or `error`, and the tool exits 1 on an error, so a session can sign in and walk its
screens with a script of lines on its standard input:

```
tools/apple-drive.sh press "English"
printf 'press Sign in\ntype me@example.com\nkey enter\nlabels\n' | tools/apple-drive.sh
tools/apple-drive.sh screenshot target/signed-in.png
```

### Video and sound on Apple: VLCKit

A `VideoView` and an `AudioPlayer` play through VideoLAN's VLCKit on the Apple TV (TVVLCKit 3.7.4) and on an iPhone
and an iPad (MobileVLCKit 3.7.5): MKV, MP4, HLS and the rest of what VLC plays, its sound tracks and subtitles (SRT,
SubStation styled through libass, the file's own and sidecars), each decoded on the device. VideoToolbox decodes the
picture in hardware where the device has a decoder for it (VLC's default; a simulator has none, so it decodes in
software there).

VLCKit is LGPL 2.1, so it is **dynamically linked**: the app's binary refers to `@rpath/<name>.framework`, and the
framework is embedded unchanged in the bundle's `Frameworks/` folder, signed with the app, where anybody can replace it
with another build of the same interface, as the LGPL asks. It is not on Maven and no EveryUI artifact carries it.
`VLCKit.stage` (sbt-everyui) downloads VideoLAN's release once, checks it against its pinned SHA-256, keeps it in
`~/.cache/everyui/vlckit/`, and puts both xcframeworks beside an emitted app that plays anything (its App.swift makes a
player), with their licence; an app that plays nothing gets nothing. Neither has bitcode (App Store builds take none);
strip it with `xcrun bitcode_strip -r` should a later release have some.

```scala
      AppleApp.assemble(out, everyuiSwiftRuntime.value, ...)
      VLCKit.stage(streams.value.log.info(_), out)   // out/Frameworks/TVVLCKit.xcframework, MobileVLCKit.xcframework
```

On the Mac, compile `MediaRuntime.swift` with the other runtime files, and for the slice being built
(`tvos-arm64`, `tvos-arm64_x86_64-simulator`, `ios-arm64_armv7_armv7s`, `ios-arm64_x86_64-simulator`):

```sh
swiftc ... -F Frameworks/TVVLCKit.xcframework/tvos-arm64 -framework TVVLCKit \
  -Xlinker -rpath -Xlinker @executable_path/Frameworks \
  ScalaRuntime.swift UniversalRuntime.swift MediaRuntime.swift App.swift main.swift -o App.app/App
mkdir -p App.app/Frameworks && cp -R Frameworks/TVVLCKit.xcframework/tvos-arm64/TVVLCKit.framework App.app/Frameworks/
rm -rf App.app/Frameworks/TVVLCKit.framework/{Headers,PrivateHeaders,Modules}
lipo App.app/Frameworks/TVVLCKit.framework/TVVLCKit -thin arm64 -output ...   # MobileVLCKit's device slice has armv7
codesign --force --sign "$IDENTITY" App.app/Frameworks/TVVLCKit.framework && codesign ... App.app
```

`MediaRuntime.swift` imports VLCKit only where it can (`canImport`): built without `-F` to it, the app compiles as
before and its players are empty views (`Platform` says nothing plays: `rates` and `voiceClaritySupported` are false).
EveryUI's `tools/tvos-run.sh` does all of this on the Mac for its example (fetching with `tools/vlckit.sh`). Ship the
framework's licence (`Frameworks/<name>-COPYING.txt`) with the app and name VLCKit in its notices.

What maps, against the Android player:

- **Play, pause, seek, playhead, duration, buffering** (`waiting`: opening, or buffering with the playhead still),
  `loop`, `rate` (0.1 to 4, pitch kept), `volume` (VLC's software mixer, made linear; past 1 louder, up to 4, unlimited
  so it can clip), `muted`, `cover` (the picture covering its box, cut at the edges; subtitles are drawn on the
  picture, so a covered picture's may be cut too), `open(url, from)` (the start said with the opening), `buffering`
  (VLC's network caching: 600, 1500 or 5000 ms), `videoSize`, `bandwidth` (what VLC's input has read), `diagnostics`.
- **Events**: `ready` (its first picture or sound), `ended`, `error` (`diagnostics.failure` is VLC's last error), and
  with `nowPlaying` set, `paused` and `resumed` where another app takes the sound and gives it back.
- **Tracks**: `audioTracks` and `textTracks` with the file's language (two letters where Apple knows the three), name
  and a subtitle's format; `audioTrack`, `captions` (the device's caption setting as on the other platforms),
  `languages` (the sound's language said with each opening, the text's chosen once it is ready) and `sidecars` (VLC's
  subtitle slaves, with the label and language given). A subtitle chosen as it plays shows from the line being spoken:
  the file is read again from where it is.
- **headers**: VLC sends only a `User-Agent`, a `Referer` and a `Cookie`; any other (an `Authorization` token) is not
  sent, and is said once in the log. A server that needs one must take it in the address.
- **nowPlaying**: the system's now-playing (MPNowPlayingInfoCenter: the Apple TV's, Control Center, a phone's lock
  screen) with its title, artist, album, picture, place and rate, and its transport (MPRemoteCommandCenter) arriving
  as the keys of the same names as Android's (`MediaPlay`, `MediaPause`, `MediaPlayPause`, `MediaStop`,
  `MediaTrackNext`, `MediaTrackPrevious`), a seek to a place going straight to the player. The audio session is
  `playback` (heard with the ring switch on silent and the screen locked), mixed with other apps' sound until
  `nowPlaying` is set, when it takes the sound over. To go on playing in the background (music, a book), the app's
  Info.plist lists `audio` in `UIBackgroundModes`; EveryUI's template does not, since an app that plays nothing in the
  background must not.
- **Listening aids**: voice clarity and night mode on VLC's equaliser and compressor; no centre mix (above).
- **Not here**: `cues`/`spoken` (VLC draws its own subtitles), `spectrum`/`bands` (VLCKit lends no tap on the sound),
  `keepClip`, `direct`, `retrying`.

`demo=player` (PlayerDemo) plays an MKV with two sound tracks and two subtitles, an MP4 and a sound alone (`src=`),
with a bar for each control; `script=1` walks them all itself and logs each step and event.

### LG webOS TVs

An LG TV runs the web build: the app's web bundle, packaged with an appinfo.json as a webOS app (an `.ipk`) and
installed on the TV, runs in the TV's own Chromium from its own files, served by no one. The web backend knows it is
there (the runtime's `webOSSystem`, or `PalmSystem` before webOS 5, then the user agent's `Web0S`) and does what the TV
asks of an app:

- **What it is**: `Platform.kind` is `PlatformKind.WebOS`; everything the web does it does (`PlatformKinds.browser`
  is true for both). `Platform.osVersion()` is the webOS TV version as LG names it, read from the Chromium in the user
  agent by LG's table: "3", "4", "5", "6", then "22", "23", "24", "25"; a newer release from the runtime's
  `deviceInfo` (`platformVersionMajor` 7 is "22", and on by a year), else "25+". `Platform.deviceName()` is "LG webOS
  TV" and the model. `remoteNavigation()` is true: the focus is a remote's, always on something and always drawn.
  (`Platform.osVersion()` is the system's version everywhere: Android's, the Roku OS's, the Apple TV's, the
  desktop's; "" in a browser.)
- **The remote**: Back (461) is `Key.Back`; the transport keys of LG's standard remote are the player's (Play 415
  `MediaPlay`, Pause 19 `MediaPause`, Stop 413 `MediaStop`, Rewind 412 `MediaRewind`, Fast-forward 417
  `MediaFastForward`); the coloured keys (403 to 406) come as `Key.Other` named "ColorF0Red", "ColorF1Green",
  "ColorF2Yellow" and "ColorF3Blue" (a keymap binds them by name); channel up and down are Page Up and Down. They are
  named by their key code, which every webOS sends alike.
- **Back at the root**: Back that nothing in the app answers (the screen manager has no screen to go back to) leaves
  the app the TV's way: webOSTV.js's `webOS.platformBack()` where the app bundles it, else the runtime's own
  `platformBack()` (webOS 6 and later ask first, in their own exit prompt; before, the launcher comes up). The
  package's appinfo.json has `disableBackHistoryAPI`, so Back is the app's. There is no address bar: `pushPath` and
  the screen manager's history are the app's own (`Platform.path()` starts at "/"), and Back never reaches
  `history.back()`.
- **The Magic Remote's pointer**: while it shows (`cursorStateChange`, or key codes 1536 and 1537 on webOS 1), what it
  comes onto takes the focus, as LG's own apps do, and a click presses it; when it hides (an arrow pressed hides it),
  the focus stays where the pointer left it, drawn, and the arrows go on from there, so something is always focused.
  `Focus.remotePointer` says whether it shows.
- **Launches**: `Platform.launchArg(name)` reads the runtime's `launchParams` (a JSON object: strings as they are, other
  values as their JSON), then the page's URL. The TV launching the app again while it runs (`webOSRelaunch`) is a
  launch (`Platform.onLaunch`), with its parameters, which `launchArg` reads from then on; one with no parameters (the
  app chosen again in the launcher) is not. A launch with a `contentId` also goes to `Platform.onDeepLink(contentId,
  mediaType)`, as a Roku's deep link does, the one the app started with a turn after it is asked.
- **Away and back**: a hidden app is suspended, and says so with `visibilitychange` (another app over it):
  `onAway` and `onResume`, as in a browser. Before webOS 6, Back at the root (`platformBack`) and Home bring up the
  launcher over the app and the page stays shown with no `visibilitychange` (webOS 3: `document.hasFocus()` false, and
  nothing said either way); LG says a system overlay (the launcher, the settings) takes the window's focus
  (`blur`). So on webOS the window's own `blur`, with the page's focus gone, is away too, and its `focus` or a
  `webOSRelaunch` is back (`AppHost.hearPresence`), each said once. The TV's keyboard takes no focus from the page.
- **Its server**: the page comes from no server, so, as on a Roku, `Platform.origin()` is the setting
  "everyui.origin" the app saves (else "") and `webSocketOrigin()` is "": the app names its server.
- **Addresses and links**: the app's window never goes to another site, which on a TV has no way back to the app.
  `Platform.openUrl(url, done)` launches the TV's own browser through the Application Manager, as LG's webOSTV.js does
  for `webOSDev.APP.BROWSER` (`luna://com.webos.applicationManager/launch` with `{"id": "com.webos.app.browser",
  "params": {"target": url, "fullMode": true}}`, by webOSTV.js's `webOS.service` or the runtime's PalmServiceBridge;
  `application.launcher` in `requiredACG` from webOS TV 26, `WebOSApp.appsACG`), and `done` is told whether the TV
  took it: false for an address other than http(s) (a `mailto:`, a path), where the page has no way onto the Luna bus,
  or where the launch is refused, each logged. `Platform.navigate` does the same, and so does a link: a `Link`, a link
  in Markdown or a `RichText`, an `<a>` of the page's own, whatever its target and the keys held. `openWindow` opens
  none, `openUrlLater`'s target holds none (`go` is `openUrl`) and `SignIn.supported` is false. Any host (`AppHost`:
  Tizen's and Vega's next) opens an address through its own `openUrl`, which opens nothing (false) until it has one.
- **Its screen**: 540 units tall, as on Android TV and a Roku, so a screen designed for one TV is the same size on
  all of them: at 1080p (1920 by 1080 CSS pixels) `Platform.screenWidth()` and `screenHeight()` are 960 and 540, and a
  unit is two CSS pixels (`TvUnits`: CSS pixels over `innerHeight / 540`). The app's root is drawn at that scale, as a
  size chosen (`UiScale`) is, so words, pictures, borders and the pointer's place all follow it, and a size chosen
  multiplies it. `Platform.pixelRatio()` is the CSS pixels to a unit times the surface's own pixels to a CSS pixel: 2 on an
  LG at 1080p, as on Android TV, so a picture asked for by its width in pixels stays sharp and no larger (about 2.33
  in LG's Simulator, whose page has a pixel ratio of 1.1667). The surface's ratio is `devicePixelRatio` where the
  resolution query agrees, else what the query matches (`SurfaceRatio`): webOS 3's Chromium 38 says 2 on a web plane
  drawn 1:1 (its `screen` 1920 by 1080, its screenshots too; `deviceInfo`'s 3840 by 2160 is the panel the plane is
  scaled up to), which made pictures twice as wide and four times the memory. The scale is measured again each time the window changes size, before the
  app hears of it (`Platform.onResize`): the Simulator starts the page in a window of no size and gives it the screen
  after. No scrollbar is drawn, on the page or on anything that scrolls in it; a remote scrolls by the focus. Any host
  (`AppHosts`: Tizen's and Vega's next) is laid out so; a browser, a phone's or a desktop's, is not.
- **Text fields**: as on Android TV. The arrows move the focus onto a field and off it, lighting it and no more: its
  `<input>` is not given the page's focus, so the TV's keyboard does not come up and the arrows go on. OK gives the
  input the page's focus, which brings the TV's keyboard up (webOS shows it for any focused text input), and submits
  nothing; a click of the Magic Remote's pointer on it does the same at once. While the keyboard is up the TV keeps the
  remote's keys from the page but Enter, Left and Right (Left and Right move the caret), and its Back, or an arrow off
  its edge, puts it away; the keyboard's Enter ends the typing and submits (`submitted`, a `TextInput.bound`'s action),
  the focus staying on the field. The keyboard going down by itself (`keyboardStateChange`, heard through
  `AppHost.hearKeyboard`) leaves the input focused, as webOS does, and is not answered at once (LG warns that taking the
  focus from the field then breaks its voice input, whose button takes the keyboard down and up again): the next key
  the remote sends lets the field go first (`SystemKeyboard`), so an arrow moves the focus on from it, OK starts the
  typing again, and Back goes back. A USB keyboard typing on keeps it. The keys are heard on the window as they come
  down to the page (on a host only), so where Back, Up or Down do reach the page while a field is typed in, with no
  word from the keyboard (one sent to the page, which the Simulator stops at the window while its keyboard is up),
  Back ends the typing and goes no further, and Up and Down end it and move the focus on, as they do in `TextInput`
  and `SearchField` wherever the keyboard is on the screen.

#### Packaging (`everyuiWebOS`, `webosPackage`)

The plugin builds the package itself, with no Node tool: `webosPackage` stages the app's web bundle with its
appinfo.json, its icon (80 by 80), large icon (130 by 130) and splash picture (at the resolution), each scaled from the
picture given, and writes `target/webos/<id>_<version>_all.ipk` as LG's `ares-package` lays one out (an `ar` of
`debian-binary`, `control.tar.gz` and `data.tar.gz`, the app under `usr/palm/applications/<id>/` and its
`usr/palm/packages/<id>/packageinfo.json`, every entry owned by 0). A CDN's precompressed copies (`main.js.br`) are
left out. The page is made to run from its files (`PackagedPage.local`, for any TV's package): a `<base href>` becomes
`./` and an address from the site's root (`src="/main.js"`) is made relative, since from `file://` either names the
disk's root and the page stays blank; and the font preloads go, since from `file://` a preload's credentials mode never
matches the face's own fetch. The faces still load from their `@font-face` rules, and the runtime still waits for the
start faces before the first frame (`document.fonts.load`).

```scala
lazy val webos = project.in(file("web"))   // the app's Scala.js project, with its web bundle task
  .settings(
    everyuiWebOS := Some(WebOSApp(id = "com.example.app", version = "1.2.0", vendor = "Example",
      title = "Example", icon = baseDirectory.value / "webos" / "icon.png",
      splash = Some(baseDirectory.value / "webos" / "splash.png"))),
    webosBundle := webBundle.value,   // a directory with the app's index.html and what it loads
    webosDevice := "tv"               // the TV, as ares-setup-device named it
  )
```

`WebOSApp` writes `type` "web", `main` "index.html", `disableBackHistoryAPI` true and `requiredACG` (empty, unless
the app names the Luna groups it calls: LG's newer store checks want it declared; `WebOSApp.appsACG` for
`everyui.apps.Apps`, Other apps below); `resolution` is "1920x1080" (the
default) or "1280x720", what the page is laid out at (a web app has no 4K); `iconColor`, `requiredMemory`,
`description` (`appDescription`) and `extra` fields as LG's appinfo.json reference has them. The id and the version are
held to LG's rules (lowercase reverse DNS, not under com.lge, com.webos, com.palm; three numbers, no leading zeros) and
the build fails on either.

Link the JavaScript for the oldest TV the app supports: webOS 3 has Chromium 38, 4 has 53, 5 has 68, 6 has 79, 22 has
87, 24 has 108, 25 has 120. Scala.js's ES 5.1 output runs from webOS 3 on, its default output (ES2015) from webOS 4
(with `withESVersion(ES2018)` from webOS 5, `ES2021` from webOS 22); the WebAssembly build needs Chromium 119, so
webOS 25. A bundle sealed for a CDN (`WebBundle.seal`) works there as it is.

#### The oldest engine: Chromium 38

The web runtime's floor is Chromium 38, the browser of LG's 2016 and 2017 TVs (webOS 3.x: 3.0, and 3.5, whose
`webos_api_version` says 4.1); webOS 4 has 53, Samsung's Tizen 4 has 56. For webOS 3, link with Scala.js's ES 5.1
output:

```scala
scalaJSLinkerConfig ~= (_.withModuleKind(ModuleKind.NoModule)
  .withESFeatures(_.withESVersion(org.scalajs.linker.interface.ESVersion.ES5_1)))
```

Scala.js 1.22 has it, deprecated since 1.19 ("will eventually be removed"), so the build warns; Closure's
`fullLinkJS` then reads and writes ECMAScript 5 strict (its `language_out` follows). An app's own `index.html` must be
ES 5.1 too: no arrow functions, `let` or `const`, classes, template literals, spread, destructuring, `for … of` or
default parameters in its inline scripts. EveryUI's own (the example's pages, the service worker's registration) are,
and `ShippedScriptsSpec` holds them to it. The WebAssembly build's loader (`everyui-loader.js`) is not (it loads an
ES module, which no engine before Chromium 61 can): link a webOS 3 app as `WebTarget.Js`, which loads main.js
directly. Against the ES2015 build, the ES 5.1 one is about 4% larger (Closure's: 5.26 MB against 5.08, 850 KB
against 836 with Brotli) and as fast. Its faces need TrueType beside WOFF2 (`everyuiWebFaceTrueType := true`): Chromium
38 fails today's WOFF2, and takes the TrueType file named after it in the same rule.

What an older engine lacks is asked of the browser itself (`WebFeatures`), never of its name, and a plainer way is
taken there while every newer browser keeps its own:

- **A media element's older ways**: `play()` answers no promise before Chromium 50, and a time set before the element
  has loaded anything throws before about 39 (as a TV's player may drop it): a start or a seek made then is set again
  once it has (`ResumeSeek`), and nothing waits on a promise that is not there.
- **No `fetch`** (before 42): EveryUI's own requests (a translation, an SVG icon, a form, HLS's probes, byte ranges)
  go through an XMLHttpRequest that answers as `fetch` does (`WebFetch`), a file's answer read as 200; Spice's client
  uses XMLHttpRequest already.
- **No `KeyboardEvent.key`** (before 51): a key is named by its code (`KeyCodes`: the arrows, OK, Backspace and the
  rest as the web names them, a character by the US layout, Shift taken); the remote's own keys by webOS's codes, as
  before (Back 461).
- **No CSS custom properties** (before 49): what they carry is written in: the direction of what a left-to-right
  scroll holds, a drop-down's list colours on each option. An autofilled field's colour, and a scroll's gutter in a
  right-to-left page (a TV draws no scrollbar), are not kept there.
- **No `URLSearchParams`** (before 49): `?name=` (`Platform.launchArg`) read from the address by hand.
- **No `Element.closest`** (before 41): asked of each holder by `matches`.
- **No `MediaQueryList` events** (before 45): its `addListener`.
- **No options object for a listener** (before 49, where one is taken for `true`): a capture flag alone
  (`WebFeatures.listening`).
- **No unprefixed `filter`** (before 53): `-webkit-filter`.
- **No `String.fromCodePoint`** (before 41): Scala's own.
- **A Web Animations player with no `playState` or `pause`** (before 39): a motion runs on while its node is hidden.
- **No IntersectionObserver** (before 51): every motion runs on, as above.
- **No pointer events** (before 55): the mouse's events stand in, so the Magic Remote's pointer still focuses and
  clicks; a finger's tap on a touch screen comes as the mouse's press, release and click.
- **No `scale`, `translate` or `rotate` properties** (before 104): the app's root is drawn at its size (`UiScale`, a
  TV's units) by its `transform`, and a motion's position, turn or scale moves the `transform`, before the node's own;
  one such track at a time on a node.
- **No ResizeObserver** (before 64): a scroll's gutter and a rich editor's height are measured again as the window
  changes size and as the scroll or the typing goes on.
- **No AbortController** (before 66): a request whose headers are all that is wanted has its body cancelled; a form
  sent past its time fails then, and its late answer is let go.
- **No `queueMicrotask`** (before 71): a promise's reaction, which runs at the same point.
- **No `overflow: clip`** (before 90, asked of `CSS.supports`, else read back from a style): `hidden`, for what is laid
  out while hidden and for a boxed container's clip (`clipsToBox`), pinned unscrolled by a passive scroll listener on
  that box (`BoxClip`), so nothing in it is shifted as it takes the focus; a box cut with `hidden` is a stacking
  context of its own (`z-index: 0`), so its rounded corners cut what is positioned in it (Chromium 53 cut nothing).
- **No `Element.scrollTo`** (before 61): a smooth scroll goes there at once.
- **Unprefixed `user-select`** (from 54): `-webkit-user-select` before it (and in Safari).
- **No BroadcastChannel** (before 54): a sign-in opens no popup, the page itself going to the provider.
- **No `system-ui`** (before 56): text with no family of the app's names the systems' sans after it (Apple's, Windows',
  Roboto, then LG's as its Enact apps name it, `LG Smart UI`, `LG Display`, Museo Sans; Noto Sans, Arial), then
  `sans-serif` (`RenderNode.systemFamily`).
- **Not hls.js** (before 47: `Array.from`, `Object.assign`, typed arrays' `slice` and the rest it calls on): it is
  never loaded there (`WebFeatures.hlsJs`), the TV's own player plays HLS, and a playlist's subtitles are read from
  their WebVTT ("A TV's player on the web").
- **`devicePixelRatio` saying 2 on a 1:1 web plane** (webOS 3): the resolution query's answer is taken
  (`SurfaceRatio`).
- **A layer of its own under the app's scaled root** (before 53, asked by the unprefixed `filter`): what was hidden
  over one and shown again (a first screen built under a loading overlay, over the backdrop's washes, which are
  `Component.cached`) was drawn again only where it met the top left quarter of the screen, so webOS 3 showed 4 of a
  language screen's 11 buttons, every one of them laid out and pointed at where it should be. No node is made a layer
  of its own there (`WebFeatures.ownLayers`): the washes are drawn with the rest.
- **No `#rrggbbaa`** (before 62, but for LG's own 38 on webOS 3.5, which reads it): a style given one keeps what
  it had, so every colour seen through (a scrim, a wash, an edge, a shadow, a gradient with one such stop) was not
  drawn at all on webOS 4 and Tizen 4. It is written `rgba(...)` there (`WebFeatures.alphaHex`, `CssColour`). The
  washes and shadows a TV that old never drew before now cost their raster: an app that finds them too slow there
  lowers its `Quality`.
- **A box over a video put in a layer shared with others** (before 62; 38, 53 and 56 all do it, told by the
  engine's version, `TvEngine.squashesOverVideo`, as no feature test sees a compositor: asked by `#rrggbbaa` in
  0.1.41, the rule was left off on webOS 3.5, whose Chromium 38 reads it):
  under the app's scaled root, what lay over a playing video was squashed into one layer that was drawn under the
  picture or, on Chromium 38, only where it met the screen's top left quarter. On webOS 3 (an LG E7P) a player's title
  showed over the picture and its control bar and clock did not, but for the ends of the bar past the picture's edges;
  taking every `z-index` and `overflow: hidden` off the page changes nothing (Chromium 38 and 53). A box put over the
  picture later (a menu, a toast, a player's own card) was not drawn at all, or on the E7P drawn under the picture,
  even with a 2D transform, which still leaves it squashed. So there each box after a `<video>`, or after a box holding
  one (marked `everyui-video-path` while the video has a source), is given `transform: translateZ(0px)` by the page's
  rule (`WebFeatures.videoSquashes`): a layer of its own, which every engine draws over the picture. What EveryUI puts
  on the app's root (`Modal` and the menus and dialogs on it, `Toast`, `Tooltip`) comes after the box holding the
  screen, so is reached too. OldChromeCheck's `playerbar` holds a rounded bar over a playing video, nested as
  NaboTV's player is and under webOS 3.5's user agent, and a menu dropped from it, a card on the player's screen
  and a toast, to being drawn, and to the rule being on before 62 in an engine that says it reads `#rrggbbaa`.
- **No unprefixed `max-content`** (before 46): `-webkit-max-content` for words measured on one line
  (`TextView`'s whole words).
- **No `overflow-wrap: anywhere`** (before 80): `break-word`, which breaks a word too long for its line alike in a box
  of a set width (`wrapAnywhere`).
- `isIntersecting` (58) is read as any of the node in view, and the font set (which Chromium 53 iterates as pairs) by
  its `forEach`; `isConnected` (54) as whether the page holds the node.

Chromium 38 has what else the runtime uses: flexbox and `transform` unprefixed, `classList`, `matches` (34),
`requestAnimationFrame`, `performance.now`, Promise, Map, Set and `Symbol.iterator`, `Math.fround`, `imul`, `clz32`
and `trunc`, `TextDecoder`, `atob`, WebSocket, `localStorage`, `document.fonts` with `FontFace` and its `load`, and
`unicode-range`. Scala.js's ES 5.1 output brings its own for the rest of the language (`Object.is`, its classes, its
strings' `startsWith` and `includes`), so neither `Object.assign` nor `Array.prototype.includes` is needed.

Nor has it BigInt (67): nothing EveryUI links names it but behind a `typeof`. fabric's JSON parser named it for each
value it read until 1.30.5 (`instanceof BigInt`), so every answer holding an object failed on webOS 3 with
`ReferenceError: BigInt is not defined`: an app for webOS 3 takes fabric 1.30.5 or later, as EveryUI does.

The layout is EveryUI's own: every box is placed and sized by its layouts, absolutely, so the page's CSS asks for
none of what an older engine lacks there: no flexbox `gap` (84) or grid, no `min()`, `max()` or `clamp()` (79), no
`aspect-ratio` (88), `inset` (87), `place-*` or logical properties (`padding-inline` and the rest, 87; only a
customizable drop-down's picker, Chromium 135's, has one), and no `position: sticky` (56). `calc()` (26),
`object-fit` (31), `touch-action` (36; a touch screen's `pinch-zoom` in it is 56's) and a `-webkit-mask-image` gradient
are Chromium 38's.

An older engine also draws no `backdrop-filter` blur (76), no `caret-color` (57), no `text-underline-offset` (87) and
no `scrollbar-width` (its `::-webkit-scrollbar` rule hides a bar there), and `font-display` (60) is its own default;
Chromium 38 also scrolls a field into view as it takes the focus (`preventScroll`, 64). A rich editor (`RichEditor`)
needs `beforeinput` (60), and a call LiveKit's client: neither is for a TV. Below 38 (webOS 1 and 2, WebKit 537 and
538) is not supported.

On webOS 3 the runtime's object is `PalmSystem` alone (`webOSSystem` comes with webOS 5): its `launchParams`,
`deviceInfo` and `platformBack()` (the launcher, as on every webOS before 6), `webOSRelaunch` on the document with its
parameters, the Magic Remote's `cursorStateChange` (webOS 2 on) and the keyboard's `keyboardStateChange` (webOS 3 on),
the same key codes. `Platform.osVersion` reads "3" from its user agent (`QtWebEngine/5.2.1 Chrome/38.0.2125.122`, as
LG gives it). Another app is launched through the Application Manager as on later TVs, but whether one is installed is
not to be had there (`getAppLoadStatus` comes with webOS 4, and `listApps` is not the app's): `Apps.installed` says
None.

Webcheck runs the example in Chromium 38 itself, and in 53 and 56: snapshots of Chromium's builds (revision 290069 is
38.0.2125.0; 403380 is 53.0.2785.0; 433042 is 56.0.2924.0, from the `chromium-browser-snapshots` bucket's
`Linux_x64`), unzipped, with a GTK 2, its pango 1.40 and harfbuzz 1.4 (Debian stretch's; a newer pango crashes them at
start) and a gconf on their library path (and for 38 today's `libudev.so.1` as its `libudev.so.0`), run under
`xvfb-run` (none has a headless mode). `WebOSCheck <page dir <binary>` is the webOS check in it as webOS 3
(below 53: its user agent and version "3", `PalmSystem` with `--palm`) or 4, a first launch's language screen among
its checks (eleven buttons laid out, centred and each drawn, read off a screenshot), and `OldChromeCheck <page dir>
--chrome <binary> [--shots <dir>]` loads the demos (tv, chat, rows, widgets, icons) from their files, gives each the
remote's keys and the pointer's clicks, and fails on a screen not drawn or an error left uncaught; then the net demo
makes a request through Spice (`Network.http`) to a server of the check's own, which must be answered with a JSON
object, read with fabric and said back (a regex needing ES 2018, as Spice's URL parsing had before 1.10.13, fails
every request in an ES 5.1 link; BigInt named outside a `typeof`, as fabric's parser did before 1.30.5, fails every
object in Chromium 38). Both drive the browser over its own DevTools endpoint (`DevTools`), which an engine from 38
to today's speaks, so either runs in today's Chrome, headless, as well:

```sh
scala-cli --power package web --js-es-version es5_1 -o web/out-js/main.js -f
env -u WAYLAND_DISPLAY xvfb-run -a java -cp "$(cat webcheck/out/classpath.txt)" everyui.webcheck.OldChromeCheck \
  web/out-js --chrome /path/to/chrome38.sh --shots target/old-chrome
```

#### On a TV: Developer Mode and LG's CLI (`webosInstall`, `webosLaunch`, `webosClose`, `webosInspect`)

Installing on a TV takes LG's CLI (`npm install -g @webos-tools/cli`, or `webosCli := Some(dir)` naming where its
`ares-*` are) and the TV in Developer Mode, once:

1. On the TV, sign in to an LG account, install **Developer Mode** from the LG Content Store, open it, turn Dev Mode
   Status on (the TV restarts) and Key Server on. It shows the TV's IP address and a passphrase. A Developer Mode
   session lasts 50 hours; the app's Extend button renews it.
2. On the computer, on the same network: `ares-setup-device -a tv -i "{'host':'<TV IP>','port':'9922','username':
   'prisoner'}"`, then `ares-novacom --device tv --getkey` with the passphrase, and `ares-device --device tv
   --system-info` to see it answer.

Then:

    sbt webosPackage                   target/webos/<id>_<version>_all.ipk
    sbt webosInstall                   the package on the TV (ares-install)
    sbt "webosLaunch open=/title/12"   the app started, with launch parameters (ares-launch --params)
    sbt webosClose                     the app closed (ares-launch --close)
    sbt webosInspect                   Chrome DevTools on the running app (ares-inspect --open)

`webosInspect` is the TV's console: the app's `Platform.log` lines, its errors, its DOM and its network, in Chrome's
DevTools, as an app installed in Developer Mode can be inspected. LG's CLI has no log stream for a TV (`ares-log` is not
for its profile), so there is no tail like the Roku's port 8085; DevTools' console keeps what was said from when it is
opened. `ares-install --remove <id>` removes the app.

A webOS 3.x TV is not reached by LG's CLI: its OpenSSH 6.1 signs in only with `ssh-rsa`, which the CLI's client
refuses ("All configured authentication methods failed"). There the tasks go over the system's `ssh` instead, as the
CLI would:

```scala
webosDevice := "lgtv",   // as ares-setup-device named it, its key fetched with ares-novacom --getkey
webosSsh := true         // or webosSshDevice := Some(WebOSDevice(host = "192.168.1.118", key = file("..."), ...))
```

`webosInstall` sends the package through `ssh` into `/media/developer/temp` (the TV has no `scp`), installs it with
`luna-send-pub -i luna://com.webos.appInstallService/dev/install '{"id":…,"ipkUrl":…,"subscribe":true}'`, follows its
states ("installing : start" … "installed") to the end or a failure, and removes the file; `webosLaunch` is
`luna://com.webos.applicationManager/launch` with the parameters, and `webosClose` is `…/dev/closeByAppId` (webOS 3
has no `closeByAppId` of its own). `luna-send-pub` (`luna-send` is not the developer's) ends at the end of its input,
answering nothing, so its input is held open until its answer has come; no terminal is asked for, which the TV
refuses. `ssh` is given `-o HostKeyAlgorithms=+ssh-rsa -o PubkeyAcceptedAlgorithms=+ssh-rsa`, the device's port and
user, and its key: the device is read from the CLI's list (`~/.webos/tv/novacom-devices.json`, else `ose`'s), its key
`~/.ssh/<name>_webos`, which is an encrypted PEM; it is decrypted with the passphrase the list keeps into a copy of
mode 600 under `target/webos/ssh`, removed after, and the passphrase is never logged (`WebOSSsh`, `WebOSDevice`).
`webosInspect` still takes the CLI. Not yet seen: the tasks on a TV (NaboTV's script, which they follow, was).

#### Video on webOS

A `VideoView` is the TV's own `<video>`. An HLS stream plays in the TV's own player (it says it plays
`application/vnd.apple.mpegurl`), which LG recommends over Media Source Extensions: the TV's decoders, HDR and sound
formats, and none of hls.js's memory; hls.js is used only where a stream needs request headers sent (the TV's player
sends none). `Platform.decodes` asks the TV's engine (`MediaSource.isTypeSupported`, then `canPlayType`) by codec
string and container, and the TV itself for HDR10, HLG, Dolby Vision and Atmos (`webOS.deviceInfo`, else the
configuration service's `getConfigs`); LG's limits by year are in "A TV's player on the web" above. Ask rather than
assume: the same release differs by model.

Sound tracks are listed and chosen where the TV's engine lists `audioTracks` on the video; where it does not, the master
playlist's renditions are listed, and choosing one opens the stream again through hls.js where it is. Subtitles: the
WebVTT and CEA-608 tracks of an HLS stream are the element's own text tracks, else the playlist's, and sidecar files
(`MediaSidecar`) are `<track>`s of WebVTT (SubRip made so). A resume is set again where the TV's player drops it, and
a player let go gives its decoder back (`src` taken away and loaded empty): all in "A TV's player on the web" above.

LG's webOS TV Simulator (`ares-launch -s <version> <app dir>`, on the staged `target/webos/app`) runs the app as a TV
does, from its files, with `webOSSystem` (the 26 Simulator's `PalmSystem` is the same object; no `webOS`), a keyboard on
the screen as described above, and a page 1920 by 1080 at a `devicePixelRatio` of about 1.17: the backend reads its launch parameters
and leaves by its `platformBack()` there, and Chrome DevTools reaches it as it does a TV.

Not yet seen on a TV (no TV has run these yet): the key codes and `cursorStateChange` as sent, `platformBack` and the
exit prompt, `launchParams` and `webOSRelaunch` from a real launch, `deviceInfo`'s `platformVersionMajor`, the native
HLS player with its sound tracks and subtitles, `Platform.decodes`' answers and its `getConfigs` flags (and
whether webOS 26's `requiredACG` lets the configuration service be asked), a resume on the TV's own player, a decoder
given back as a player is left, and an ipk from `webosPackage` installed
with `ares-install`. In a headless Chrome made to look like webOS 24 (its user agent, a stubbed `webOSSystem`, or
`PalmSystem` alone as in the Simulator, the TV's events dispatched), the example's package, staged and loaded from its
files, starts with its faces loaded, and its `demo=tv` goes Back from its second screen, leaves by `platformBack` at its first,
hears a relaunch's parameters and the pointer's focus, lays its screen out 960 by 540 at a scale of 2 (2.33 as in the
Simulator, whose window is sized after the page starts), draws no scrollbar on a Home that scrolls, and on a sign-in
form moves over the fields, types in one only after OK, and ends the typing with the remote's Back, a Back sent to the
page, an arrow or the keyboard's Enter, with the TV's keyboard stubbed as the Simulator has it (webcheck's
`WebOSCheck`, with `--simulator` for the Simulator's page).

## App native libraries (0.1.92)

An app can carry a native library of its own (a Rust crate's `cdylib`, a C library) on the desktop's JVM and on
Android, and load it by name at run time. The build names its files (sbt-everyui; the types come with the plugin's
autoImport) and the backends find them (`everyui.nativelib.NativeLibrary`).

```scala
// the desktop: each platform's file; a bundle carries the one for the platform it is made on
everyuiNativeLibraries += NativeLib("voidcraft_mls", Map(
  NativePlatform.LinuxX64 -> file("native/linux-x86_64/libvoidcraft_mls.so"),
  NativePlatform.MacArm64 -> file("native/macos-aarch64/libvoidcraft_mls.dylib"),
  NativePlatform.WindowsX64 -> file("native/windows-x86_64/voidcraft_mls.dll"))),
// Android: one file for each ABI, named lib<name>.so
everyuiAndroidJniLibs ++= Seq(
  AbiLib("arm64-v8a", file("native/android/arm64-v8a/libvoidcraft_mls.so")),
  AbiLib("x86_64", file("native/android/x86_64/libvoidcraft_mls.so"))),
// what the library calls back into by name (FindClass, GetMethodID), which R8 cannot see
everyuiAndroidKeep += "e2ee.JniMlsCallbacks"
```

`NativePlatform` is `LinuxX64`, `LinuxArm64`, `MacArm64`, `MacX64`, `WindowsX64` or `WindowsArm64`; a library goes
in under the name the JVM gives it there (`lib<name>.so`, `lib<name>.dylib`, `<name>.dll`), whatever its file is
called. An `AbiLib`'s ABI is `arm64-v8a`, `x86_64`, `armeabi-v7a` or `x86`.

**On the desktop.** The Qt bundle (`everyuiQtBundle`, either edition) puts the file for the machine it is made on in
its `lib/`, beside the Qt layer's libraries; what the library needs of Qt is carried too. On the JVM the launcher puts
`lib/` first on `java.library.path` (then `LD_LIBRARY_PATH`'s and the JVM's own, so a system library loaded by name is
found as before), and runs with `--enable-native-access=ALL-UNNAMED`, as it always has for the Qt layer's FFM. The JVM
edition's `run` (EveryUIQtJvmPlugin) copies the files to `target/everyui-native-libraries` and puts that on
`java.library.path` the same way. A Scala Native binary finds `lib/` by its run path (`$ORIGIN/../lib`) where it links
the library or opens it by that path. The build fails where a library has no file for the platform, its file is not
there, or on Linux it is built for another processor. A JavaFX app has no bundle of the plugin's: give the JVM
`-Djava.library.path` (and `--enable-native-access=ALL-UNNAMED` for FFM) where it lays the library out. The bundle's
check (`qtBundleCheck`, `qt/bundle/check.sh`) finds that every library of the bundle's that is not Qt's (the layer's
and the app's own) gets all it needs from the bundle or the base system, nothing of Qt's from outside, and that the
JVM's launcher has `lib/` on `java.library.path`; the JVM example carries the system's zlib as an app's library for it.

```scala
import everyui.nativelib.NativeLibrary

// JNI: System.load, tied to the class path's loader, so the app's native methods find their functions
NativeLibrary.load("voidcraft_mls"): Either[String, java.nio.file.Path]
// FFM (Java 22+): the library's symbols, opened once for the program's life (the global arena)
NativeLibrary.lookup("voidcraft_mls") match {
  case Right(symbols) =>
    val linker = java.lang.foreign.Linker.nativeLinker()
    val call = linker.downcallHandle(symbols.find("vcmls_call").get, descriptor)   // vcmls_call's FunctionDescriptor
  case Left(why) => scribe.warn(why)
}
```

Both look in `java.library.path`'s directories and then the Qt layer's (`-Deveryui.qt.lib`), answer the file (or its
symbols) or why not (which directories were looked in, or what `System.load` or `dlopen` said), never throw, and load a
library once. `find(name, dirs)`, `load(name, dirs)` and `lookup(name, dirs)` look in directories of the app's own.
They are in `everyui-desktop` and `everyui-qt-jvm`.

**On Android.** The APK carries each library at `lib/<abi>/`, **stored** (not compressed) with its data starting on a
**16 KB page** of the file, which Android 15 and later on devices of 16 KB pages need and Google Play asks of every app
that targets Android 15: AndroidApk writes each one's header padded to the page, zipalign runs with `-P 16` (so
build-tools 35 or later, which the build checks), apksigner keeps that alignment (`--alignment-preserved`), and the
signed APK is read back: a library compressed or off its page fails the build. The manifest gets
`android:extractNativeLibs="false"` on its application (unless it says either already), so the system maps the
library from the APK as it is rather than copying it out at install. An app bundle (`.aab`) carries them at its
module's `lib/<abi>/`, and bundletool is configured to make its APKs (Play's) the same way, uncompressed and aligned to
16 KB (`uncompressNativeLibraries` with `PAGE_ALIGNMENT_16K`). Before anything is built each file is checked: it is
an ELF library named `lib<name>.so`, built for its ABI's processor (the desktop's x86-64 build in `arm64-v8a/` fails),
and a 64-bit one's segments are aligned to 16 KB (the NDK does this from r28; with an older one link with
`-Wl,-z,max-page-size=16384`). Pass the setting to the build: `AndroidApk.build(..., jniLibs =
everyuiAndroidJniLibs.value)`.

The shrinker: with `everyuiAndroidJniLibs`, `everyuiAndroidRules` keeps every class with a native method under its
name and those methods' (`-keepclasseswithmembernames class * { native <methods>; }`), since JNI finds them by name
(`Java_e2ee_JniMls_call` for `e2ee.JniMls.call`). EveryUI cannot know what the library calls back into by name, so
name those classes in `everyuiAndroidKeep` (each kept whole), or keep them with a rule of the app's own. A Scala
`object`'s native method is on its module class: `object JniMls { @native def call(...) }` is
`Java_e2ee_JniMls_00024_call`; a `class` (or a Java class) is `Java_e2ee_JniMls_call`.

```scala
import everyui.nativelib.NativeLibrary

NativeLibrary.load("voidcraft_mls"): Either[String, java.nio.file.Path]   // Android 8 (API 26) and later
NativeLibrary.loadPlace("voidcraft_mls"): Either[String, String]           // any level, the place as a string
```

`load` calls `System.loadLibrary` (the app's class loader, the APK's `lib/<abi>/` for the device's ABI) and answers
where the library is: with `extractNativeLibs` false, a place inside the installed APK
(`.../base.apk!/lib/arm64-v8a/libvoidcraft_mls.so`), no file of its own; where the installer copied the libraries out,
the file under `applicationInfo.nativeLibraryDir`. Without a file for the device's ABI it says which ABIs the device
has. It is in `everyui-android`.

**Not yet checked.** The macOS and Windows files are named and carried by the same rules (`.dylib`, `.dll`), but no
bundle of the plugin's runs there yet and neither has been tried on a Mac or on Windows; a Mach-O or PE file is taken
as it is, unread. The Linux bundle, the APK's layout and alignment, and the loaders' JVM side are covered by specs
(`NativeLibsSpec`, `NativeLibrarySpec`).

## Launches (`Platform.launchArg`, `Platform.onLaunch`)

`Platform.launchArg(name)` is what the app was launched with, or "": `?name=value` in a page's URL, `--name=value` on
the desktop, `--es name value` on Android's intent, a Roku's launch parameter (`/launch/dev?name=value` over ECP, a
deep link's `contentId` and `mediaType`, or `pkg:/<name>.txt` in a test sideload), webOS's `launchParams`.

A launch can also reach the app once it is running. `Platform.onLaunch` hears each, with what it was launched with,
and `launchArg` reads its values from then on (on a Roku, those it names replace those of the same name; on Android,
the new intent's extras are read). It returns what stops it being told. The launch the app started with is not one:
read it with `launchArg` as the app starts.

```scala
Platform.onLaunch(params => params.get("open").foreach(path => App.openLink(path)))
```

- **Roku**: ECP's `/launch/dev?…` (or `/input?…`, or a deep link from Roku Search) to the running channel, which comes
  as an `roInputEvent`, and the launch a suspended channel is brought back with (Instant Resume: `exit-app` and then a
  launch with parameters). What the device adds of its own (`source`, `splashTime`, `lastExitOrTerminationReason`,
  `source_ip_addr` and the like) is left out, and a plain return from the home screen, which says nothing else, is not
  a launch. The same launch heard both ways at once is told once. A deep link (`contentId`) also goes to
  `Platform.onDeepLink`, as before. The console says `[launch] arrived: open=/settings`.
- **Android**: an intent to the running activity (`onNewIntent`) with string extras (`am start --es open /settings`),
  a tap on a push notification's included. One with none (the launcher's icon again) is not one.
- **webOS**: the TV launching the running app again (`webOSRelaunch`), with parameters (`ares-launch --params`, a
  deep link from the TV's home); the app chosen again in the launcher, with none, is not a launch. One with a
  `contentId` also goes to `Platform.onDeepLink`, as on a Roku (LG webOS TVs, above).
- **Web, desktop, Apple TV**: nothing launches a running app again, so it is never called.

`demo=launch` logs the launch it started with and each later one (`[ui] launch: later open=/settings | launchArg
open=/settings`).

## Other apps (`everyui.apps.Apps`)

`Apps.launch(link)` opens another app on the device, to its start or to a title in it ("watch on Netflix"), and
answers whether the platform took the launch; `Apps.installed(id)` answers whether an app is there, None where the
platform cannot tell. Both are Tasks, heard on the thread that draws; `Apps.launches` says whether the platform opens
other apps at all. The app opened comes in front, and this one goes on behind it (`Platform.onAway`).

An `AppLink` carries each platform's way at once, and each platform reads the fields it has:

| field    | webOS                    | Android                                   | Roku                    | Tizen, Vega (to come)      |
|----------|--------------------------|-------------------------------------------|-------------------------|----------------------------|
| `id`     | the app id (`netflix`)   | the package (`com.netflix.ninja`)         | the channel id (`12`)   | the app id, the package    |
| `params` | `params`, as strings     | string extras                             | (no launch)             | AppControl data            |
| `json`   | `params` as a JSON object, in place of `params` | —                  | —                       | —                          |
| `uri`    | —                        | the data URI, opened in `id`'s package    | —                       | AppControl uri, deep link  |
| `intent` | —                        | a whole intent URI (`Intent.parseUri`), in place of `id` and `uri` | — | —                    |
| `action` | —                        | the intent's action (VIEW with a `uri`)   | —                       | AppControl operation       |
| `mime`   | —                        | the intent's type                         | —                       | AppControl mime            |

```scala
val netflix = AppLink(if (Platform.kind == PlatformKind.WebOS) "netflix" else "com.netflix.ninja",
  params = Map("contentTarget" -> "https://www.netflix.com/watch/80100172"),   // webOS
  uri = "https://www.netflix.com/watch/80100172")                              // Android
Apps.installed(netflix.id).flatMap {
  case Some(false) => Task.pure(false)
  case _ => Apps.launch(netflix)
}.map(opened => if (!opened) Toast.show("Netflix could not be opened")).start()
```

Each streaming app takes its own parameters (Netflix's `contentTarget` on webOS, YouTube's `contentTarget` of
`v=<id>`, an Android app's own URL or scheme): they are the app's to know, and EveryUI passes them as they are.

- **LG webOS**: the Application Manager (`luna://com.webos.applicationManager`): `launch` with `{id, params}`, and
  `getAppLoadStatus` with `{appId}` for `installed` (its `exist`; webOS 4 and later, None before). The call goes by
  webOSTV.js's `webOS.service.request` where the app bundles it, else by the runtime's own `PalmServiceBridge` (webOS
  3 and later, and LG's Simulator); nothing needs webOSTV.js. From webOS TV 26 an app that declares `requiredACG` is
  held to it, and from 27 every app must: `launch` is in the `application.launcher` group and `getAppLoadStatus` in
  `application.query`, so an app that opens others declares both (`requiredACG = WebOSApp.appsACG`). A call outside
  the declared groups is refused ("Denied method call"), which reads as not launched and as None. webOS 4 to 25 have
  no ACG. `listApps` is not one a store app may call, so there is no list of the apps installed. A launch refused says
  why on the console (`[ui] webOS: netflix was not launched: {...}`).
- **Android** (and Android TV, Fire TV): an activity started for the link. With only an `id`, the package's own
  launcher (a TV's LEANBACK_LAUNCHER on a television, the phone's otherwise); with a `uri`, the `action` (VIEW) on it
  in that package (in whichever app takes it where `id` is empty); with an `intent`, that intent. `params` go as
  string extras. False where no activity takes it. `installed` asks the PackageManager. From Android 11 an app sees
  only the packages its manifest names, so name each app it launches or asks of in the app's own
  `AndroidManifest.xml` (a package not named reads as not installed, and its launcher is not found; a `uri` or an
  `intent` starts without it):

  ```xml
  <queries>
    <package android:name="com.netflix.ninja" />
    <package android:name="com.google.android.youtube.tv" />
  </queries>
  ```

  (`QUERY_ALL_PACKAGES` would see every app, and Google Play allows it only to apps whose core purpose needs it.)
- **Roku**: `installed` asks roAppManager's `IsAppInstalled`. A channel opens no other: roAppManager's `LaunchApp`
  would, and Roku's static analysis fails any channel that names it (certification 2.4, 4.6 and 5.3), so the runtime
  does not; `launch` is false. Another channel is opened from outside, by ECP's `/launch/<channel id>?contentId=…`.
- **Web, desktop, Apple TV**: `launch` is false and `installed` None. An Apple TV app opens another only by an address
  that app answers (`Platform.openUrl` with its scheme or universal link).

`Platform.installedApps(ids)` (Android's packages and a Roku's channels, at once, Nil elsewhere) is still there.

The example's `demo=tv` opens another app on a launch with `other=<id>` (and `target=` as its `contentTarget`, `uri=`,
`intent=`), logging
`[ui] tv: installed netflix true` and `[ui] tv: launched netflix true`; webcheck's WebOSCheck checks it through a
stubbed `PalmServiceBridge` and `webOS.service`. With `url=<address>` it opens the address (`Platform.openUrl`), logging
`[ui] tv: opened <address> true`; WebOSCheck checks that the TV's browser is launched for it, and for an `<a>` of the
page's clicked, and that the page stays where it is.

## Away and back (`Platform.onAway`, `Platform.onResume`)

`Platform.onAway(f)` is told when nobody can see the app any more, and `Platform.onResume(f)` when somebody can again
after it was away; each returns what stops it being told. An app that hands the viewer to another app or site and asks
"did you watch it?" on the way back asks in `onResume`, and stops asking in `onAway`. Everywhere, away is told once on
leaving and resumed once on coming back, however many of the platform's signals say so (`everyui.app.Presence`), a
return is never told without a leaving before it, and the launch is not a return: the first time the app is seen
says nothing.

```scala
Platform.onAway(() => handedOver.foreach(_ => asking @= false))
Platform.onResume(() => handedOver.foreach(show => askWatched(show)))
```

- **Web**: away when the page is hidden (`visibilitychange`: another tab in front, the window minimised, a television's
  own home screen over the app on webOS and Tizen) or left (`pagehide`); resumed when it is shown again, or brought
  back from the back/forward cache (`pageshow` with `persisted`). A page left and loaded afresh on the way back is a
  launch, not a return: keep what the app needs to ask (the show handed over) in `everyui.store`, and ask from there as
  it starts. Focus is never used: devtools or another window in front of a page still in sight is not away.
- **Android**: away when the activity stops (another app has the screen, the device sleeps), not when it pauses (a
  dialog or picture-in-picture over it); resumed when it resumes after that. An activity Android makes again (for a
  change it does not take itself, while the screen is off) is the same app: the return is told as the new one resumes.
- **Apple TV**: away when the application resigns active (another app opened over it with a URL, the TV's home screen
  or app switcher, the device sleeping) or goes into the background; resumed when it is active again.
- **Desktop**: away means the window is not shown, and only that: never its close, which is `Platform.onClose`
  (`Window.onClose` for one window of several). Flush what must be kept in `onClose` (it is told on every platform
  with windows), and pause what nobody sees in `onAway`. Another window in front, or the focus lost, is neither.
  - **Qt** (0.1.80): away while the window is minimised, or while the system shows none of it once it has been on the
    screen (its window not exposed for 250 ms): on X11 a window on another workspace, which the window manager unmaps;
    on Wayland one the compositor says is suspended (Qt 6.7 and later, where the compositor suspends a window it shows
    nowhere: KWIN_NOTE); and a window the app hides. Resumed as it is shown again. Before 0.1.80 only a
    minimise was away, and on Wayland, where a client is never told it is minimised, nothing was.
  - **JavaFX**: away while the stage is minimised (iconified), resumed as it is restored. JavaFX says nothing of
    workspaces, so a window on another one is not away there.
  - **Web on a desktop**: the page hidden, as above (the browser's own idea of a window minimised, on another
    workspace, or wholly covered).
- **Roku**: Instant Resume's resume handler is resumed, and the channel suspended away; a channel otherwise starts
  afresh each time.

`demo=lifecycle` logs each (`[ui] lifecycle: away 1`, `[ui] lifecycle: resumed 1`) and writes the counts on the screen.

## The window, the network and the build (`Platform.onFocus`, `Platform.online`, `Platform.reload`)

These cover what a web app would otherwise reach the browser for directly, so the same code runs on every platform.

- **Somebody using the app.** `Focus.activity` (a `Val[Long]`) counts every key pressed and every pointer put down,
  moved or scrolled. Watch it for presence, such as pinging the server as "active" at most once a minute.
- **The window's focus.** `Platform.onFocus(f)` is told when the window gets the focus back, and `Platform.onBlur(f)`
  when it loses it. Each returns what stops it being told. This is not `onResume`: on the desktop web a window can stay
  in sight while another window, such as a popup the app opened, has the focus.
  - **Web**: the window's `focus` and `blur`. Focus moving into one of the page's own frames, such as a `WebView`,
    does not count as leaving.
  - **Desktop**: the stage's focus.
  - **Android**: the activity's window focus.
  - **Roku and Apple TV**: the same as `onResume` and `onAway`.

  `Platform.windowFocused()` asks the same now: the web's `document.hasFocus()`, the desktop stage's focused state, the
  Android activity's window focus as it was last told, and on Roku and Apple TV whether the app is in front, not sent
  away since. A browser writes to the clipboard only for a focused page (`Clipboard.copyThen`).
- **Closing.** `Platform.onClose(f)` is told as the window closes for good: the web's `pagehide`, the desktop window
  closed (JavaFX's stage hidden for good, Qt's window closed), or an Android activity finishing. A close is not
  `onAway` on any desktop backend. Do only what can be done at once there, such as clearing a liveness mark.
  A page the browser keeps in its back/forward cache may come back (`onResume`). Roku and Apple TV never tell it.
- **The network.** `Platform.online` (a `Val[Boolean]`) follows the network. False is certain: there is none. True only
  means a network exists, not that the server answers. Use it to reconnect a socket the moment the network returns
  instead of waiting for its backoff.
  - **Web**: `online` and `offline`.
  - **Android**: the default network, followed only where the app's manifest asks for `ACCESS_NETWORK_STATE`.
  - **Qt** (0.1.80): the system's reachability as Qt's network information says it (QNetworkInformation, through
    NetworkManager, GLib's network monitor or ConnMan, whichever the system has; the bundle carries all three): false
    only where the system is disconnected, true where it has a network (the local one is enough), and true where nothing
    says. It was always true before 0.1.80.
  - **JavaFX desktop, Roku and Apple TV**: always true.
- **A window's own settings.** `Platform.windowSetting(name)` and `saveWindowSetting(name, value)` are like `setting`,
  but for this window alone, and they survive a reload of it. On the web this is `sessionStorage`, so two windows of
  the app each keep their own layout. On the desktop each window of the one process keeps its own (`everyui.Window`),
  for as long as it is open. Android, the Roku and the Apple TV have one window, so they last for this
  run of the app. Saving "" forgets the value.
- **The address.** `Platform.replacePath(path)` shows `path` in place of the current history entry, without adding
  one, so a used `/join/<token>` can become `/join` with the token gone from the history. `Platform.historyForward()`
  goes forward, as `historyBack` goes back. On the web it is the browser's own history. Android and the desktop keep
  one of their own, like a browser's (`everyui.app.PathHistory`):
  - It starts with the launch path as its one entry. `pushPath` adds an entry after the current one and drops any
    forward entries. `replacePath` replaces the current entry, the first one included, so a landing path written with
    it is where Back returns to.
  - `historyBack()` and `historyForward()` step to the entry before or after, set `Platform.path`, and tell the
    `onPath` listeners. They return false where there is none.
  - It keeps the last 100 entries. On Android it survives the activity being made again (its saved state).
  - A Back that nothing in the app took (no dialog, menu, focused component or keymap) goes back one entry before it
    leaves the app, but only for an app that listens to its path (`Platform.onPath`) and has an entry to go back to.
    Otherwise Back leaves the app as before, asking first while it is guarded. On Android this applies to the Back
    key and to predictive back alike. On the desktop (JavaFX and Qt, both editions) it applies to an untaken
    BrowserBack or BrowserForward (below).
  - `ScreenManager` uses the platform's history only where it is the browser's (`PlatformKinds.browser`). Elsewhere
    it neither listens to the path nor steps it: Back goes through its own screens, and at the first it leaves the app.
  - Roku and Apple TV keep no history: `historyBack` and `historyForward` are false there.
- **Back and Forward buttons of the app's own (0.1.80).** `Platform.canGoBack` and `Platform.canGoForward` are
  reactive (`Val[Boolean]`): whether there is an entry to go back to, or one gone back past to go forward to.
  `Platform.back()` and `Platform.forward()` step there, the app hearing the path it arrives at (`onPath`), and return
  whether there was one. On the web they are the browser's history: the Navigation API's `canGoBack` and
  `canGoForward` where the browser has it, else a count of the app's own entries (each pushed entry holds its place in
  its state). On Android and the desktop they are the window's `PathHistory`. On a Roku, an Apple TV and a TV's
  browser app they are false, and `back()` and `forward()` do nothing.

  ```scala
  val back = new Button(Words.back, () => Platform.back())
  back.enabled := Platform.canGoBack()
  ```
- **Back and Forward keys on the desktop (`everyui.app.History`, 0.1.80).** On the JavaFX desktop and on Qt (both
  editions) these step through the window's paths as a browser's do, for an app that listens to its path:
  - a keyboard's own Back and Forward keys, and a mouse's back and forward buttons (BrowserBack, BrowserForward);
  - Alt+Left and Alt+Right (Cmd+[ and Cmd+] on a Mac), which are BrowserBack and BrowserForward from the key hook on.

  A step happens only where nothing in the app took the key: a dialog closes on Back first, a keymap's chord on
  BrowserBack runs instead, and a `ScreenManager` goes back through its own screens. A keymap's own chord on Alt+Left
  or Alt+Right (an app's Previous tab) keeps that key from the history altogether. While something that takes typing
  has the focus (a field, a `TextArea`, a Monaco editor, a terminal), Alt+Left and Alt+Right are its own (word moves on
  a Mac, the shell's in a terminal) and step nothing; the keys made for it still step. On Qt a key a web guest leaves
  unhandled comes back to the app (Qt WebEngine hands it to the embed's box), as in a browser, so an Alt+Left that
  Monaco has no command for steps back; one it runs a command on, or a terminal sends to its shell, does not. Before
  0.1.80 Alt+Left was always BrowserBack, a field's and an embed's included, and Alt+Right was nothing.

  The chords are a seam (`everyui.seam.Keys`): rebind them, unbind them, or turn every step by a key off.

  ```scala
  History.keys.rebind("history.back", Chord("ArrowLeft", ctrl = true, alt = true))
  History.keys.unbind("history.forward")      // Alt+Right is ArrowRight with Alt again
  History.steps @= false                       // no key steps; Platform.back() still does
  ```

  The keys made for it (a keyboard's, a mouse's) are always these, as a browser's are; `steps` turns them off too. On
  the web the browser has all of these keys itself. Each window keeps its own history (`PathHistory`), as each browser
  window does.
- **A second window.** `Platform.openWindow(path)` opens the app at an in-app path (`/w/3`) in a new window, the size of
  this one and offset below and to the right. It returns false where nothing opened: the browser refused (open it from
  a click or a key), the path is not the app's, or the platform has one window (Android, Roku, Apple TV). On the
  JavaFX desktop and Qt it opens the window in the running app, its content made by the launch's `run` (Windows on the
  desktop, `everyui.Window`).
- **An address that comes later.** `Platform.openUrlLater(waiting = "")` reserves a window during the person's press
  and returns a `UrlTarget`. `go(url)` sends it there once the server answers, and `cancel()` closes it. Each takes
  effect once. Browsers block a window opened after the click, which an OAuth address from the server would otherwise
  be. The reserved window shows `waiting` as its title and words, and is cut off from the app (no `opener`) before it
  goes anywhere. `held` says whether a window really was reserved. Where the browser refused even the blank one,
  `held` is false and `go` would be refused too, so offer a link the person can press instead. Elsewhere nothing
  blocks a late open: `held` is true and `go` is `openUrl`. For signing in with another site, use `SignIn` (below).
- **The colour scheme.** `Theme.colorScheme` (a `Val[String]`) is "dark" or "light", by the palette's background,
  and follows the palette as it changes. On the web the page declares it: `color-scheme` on its root, and a
  `<meta name="color-scheme">`. The browser's own scrollbars, controls and selection follow it, and it draws a frame
  of the same scheme clear over the page instead of on an opaque canvas of its own. Tell the frames you show the same
  scheme, so they come out clear over the app. `Platform.declareColorScheme(false)` stops the page declaring it, for
  an app that declares its own. There is no page anywhere else, so it does nothing there.
- **The device's light or dark setting.** `SystemScheme()` (`everyui.theme`; `SystemScheme.scheme` is a `Val[String]`)
  is "dark" or "light" as the person has asked their device, followed live as they change it: the web's
  `prefers-color-scheme`, Android's dark theme (the activity takes the change itself, with `uiMode` among its
  `configChanges`), the desktop's own setting as JavaFX reads it. A Roku and an Apple TV say "dark".
  `Theme.follow(Palette.light, Palette.dark)` sets the palette from it and switches it as it changes. Give it the
  app's own setting as `choice` (`Theme.follow(light, dark, settings.appearance())`): "light" or "dark" holds the
  palette there whatever the device says, anything else ("system") follows the device, and a bound choice is followed
  as it changes. Set the palette with `Theme.follow` or `Theme.palette @=`, not both.
- **Contrast.** `Palette.dark` and `Palette.light` meet WCAG 2.2 AA: every colour words are drawn in is 4.5:1 or more
  against every ground (background, surface, raised, control, controlLit), and onAccent against accent and
  accentLit. `Palette.audit(p)` lists where a palette of the app's own falls short ("muted on controlLit 4.25"), for
  its tests. `Theme.edge()` is the edge of a control that its edge says is there (a field, a select, an outlined
  button): the border taken toward the text as little as gives 3:1 against what a control sits on (WCAG 1.4.11),
  which EveryUI's fields use; a card's edge keeps the lighter `border`. What the screen shows is checked whatever
  palette made it: `Access.check`'s contrast rule.
- **Two tones a role.** The accent and the states each have their own tone, for a glyph, a fill, a ring or a mark
  (3:1 against what it is on, as deep as a theme likes), and a tone for words in them (4.5:1 on every ground):
  `Theme.accentText()`, `accentLitText`, `successText`, `warningText`, `dangerText` and `infoText`. The words' tone is
  the role's own where that reads already, the palette's `accentText` (and the rest) where it gives one, and else the
  least lighter (on dark grounds) or darker tone of the same hue that reads (`Tones.readable`). EveryUI's words take it:
  a text button's label, a link, a selected tab's name, a field's caption, an error under a field, code's colours, a
  notice in a form; its glyphs, check marks, fills, rings and spinners keep the role's own. Colour words of the app's in
  a role with the words' accessor, and any colour with `Theme.readable(c)` (a tag's on its wash). `Palette.audit`
  judges the words' tones at 4.5:1 and the roles' own at 3:1.
- **The build, and reloading into a new one.** `Platform.buildId()` names the running build.
  - **Web**: the version the page loaded its script by, which `everyuiWebScripts` writes as `main.js?v=…` or
    `everyui-loader.js?v=…`.
  - **Android and Roku**: the installed version.
  - **Desktop**: `--build=…`.

  `Platform.reload()` loads the page again into whatever the server now serves. Its address is named afresh
  (`?_b=…`) so no cache can answer with the old build, and the parameter is taken off the address again as the page
  loads. Elsewhere it is false: an update is installed (`installApp`), not reloaded.

  ```scala
  if (serverBuild != Platform.buildId() && !Platform.reload()) offerUpdate()
  ```
- **Codecs.** `Platform.decodes(codec)` answers on the web too. It takes a media server's name ("vp9", "hevc", "aac")
  a codec string (`hvc1.2.4.L153.B0`, `mp4a.40.2`, `ec-3`), an HDR name ("hdr10", "hlg", "dolbyvision") or "atmos",
  or a whole MIME type with its codecs (`video/webm; codecs="vp9"`). The browser is asked through Media Source's
  `isTypeSupported` and the element's `canPlayType`; a name not known here is yes ("A TV's player on the web").
  `Platform.decodes(codec, container, profile, level, bitDepth)` asks after a file as it is, for an app deciding
  whether to play it directly: `container` "mkv", "mp4", "ts", "hls" (a server's "matroska" or "mpegts" too),
  `profile` "main", "main 10", "high", `level` "5.1" (or a server's "51", and HEVC's "153", the level times 30) and
  `bitDepth` 10 for ten bits, each "" or 0 for any (`everyui.component.MediaFormat` reads them). A Roku asks
  roDeviceInfo's `CanDecodeVideo` or `CanDecodeAudio` with the codec in its own names ("mpeg4 avc", "hevc"), the
  profile ("main 10" where only ten bits is said), the level and the container, and says each question and the
  device's whole answer on its console once (`[decodes] video {…}: {…}`, the closest format where it says no); many a
  Roku decodes HEVC in MP4 or TS and not in Matroska, or at 8 bits and not 10, so ask with the container before a
  direct play. Android asks for a decoder listing the profile at the level or above (the container rules nothing
  out: Media3 opens them all); the web asks with the MIME type that says them all (`video/x-matroska` for
  Matroska, which few browsers say they play); Apple (VLCKit) and the desktop answer as `decodes(codec)` does. The
  plain `decodes(codec)` asks after the codec alone: on a Roku the device in any container, profile and level (it
  answered yes to everything before), so a yes there is that it has a decoder, not that it plays every file in it.
- **Timing marks.** `everyui.perf.Marks.mark(name)` marks a moment at `Platform.ticks()`, keeping the last 200
  (`Marks.recent`, `Marks.last(name)`), for a check outside the app to time the gaps between. The web also keeps them on
  `window.everyuiMarks` (`{name, at}` each). Other platforms log them, as `[mark] name at`, when launched with
  `marks=1`.
- **Work counters.** `everyui.perf.PerfCounters` counts the work behind a frame, off by default (`on = true`, or
  `perfCounters=1` at launch) and costing a test of `on` while off: `LayoutPass` flushes and the most in one frame,
  containers placed by their kind and those placed again in the same frame, `TextView` fits and those whose words,
  limits and room were as at their last, size reads and those after a write in the same frame (on the web, where they
  make the browser lay the page out there and then), a list's children made against kept (`bindMaking`, `bind`) and
  `replaceMaking`'s parts new against kept, and, on the web, style and text writes and those that wrote what was there
  already. `report` gives them as lines and `json` as an object; `reset()` starts again. On the web
  `PerfCounters.expose()` gives `window.everyuiCountersOn()`, `everyuiCounters()`, `everyuiCountersJson()` and
  `everyuiCountersReset()` to a trace or a test driving the page.
- **Dictation.** `Platform.dictation()` says whether the device can turn what is said into words, and
  `Platform.dictate(heard, ended)` listens for one utterance in the app's language: `heard(words, settled)` each time
  with the whole of what is heard so far, settled once it is final, and `ended()` once it is over, stopped, gone wrong
  or the microphone refused. What it gives back stops it. On Android it is the system's recognizer; on the web the
  browser's (the Web Speech API: Chrome, Edge and Safari have one, Firefox none), and the browser asks for the
  microphone the first time, so call `dictate` from the press that starts it. Chrome's recognizer sends what is said
  to Google's servers to be turned into words, while Safari's may do it on the device: say so where the app tells people
  what happens to what they say. Elsewhere `dictation()` is false.
- **A colour emoji face.** `Faces.colorEmoji(face)` adds a colour emoji font (its file in `fonts/`) as the very last
  fallback, after the system's own, for a machine whose system has none (Linux without Noto Color Emoji draws boxes).
  It is added only where the platform can draw it in colour: on the web where the browser takes
  `font-tech(color-COLRv1)`, and on Qt (0.1.80) where that Qt draws the face in colour. It answers whether it was added.
  Android, iOS and macOS have system emoji, so elsewhere it answers false.
  - **Qt and its colour faces** (0.1.80): every face in the app's `fonts/` is loaded at launch, but a face whose colour
    is COLRv1's alone is left out where the Qt it runs on draws it as nothing, so the system's own colour emoji (Noto
    Color Emoji's CBDT build, the one Linux distributions ship) draw in its place; the console says `... is a COLRv1
    face, which Qt <version> draws as nothing: left out`. Measured with Noto Color Emoji: its COLRv1 build draws on
    Arch's Qt 6.12.0, whose FreeType has COLRv1's paints, and as nothing on the bundle's Qt 6.12.1 and on Ubuntu
    24.04's 6.4.2 (the backend's floor); its CBDT build draws on all three. An app that ships its own colour emoji
    for Qt ships the CBDT build (larger, about 10 MB): it draws on every Qt. Before 0.1.80 a COLRv1 face of the same
    family as the system's hid it, and every emoji drew blank on those Qts.

## Signing in with another site (`everyui.auth.SignIn`)

`SignIn.signInWith(callback, minutes = 10)(authorize)` signs in with an OAuth provider (Google, Microsoft, Slack and
others) the same way on every platform. It shows the provider's page wherever the platform shows one for signing in,
and answers with the address the provider ended at: the redirect, with its `code` and `state`, or its `error`.

The redirect differs by platform, so the app is given it and answers with the address to sign in at, usually built by
its server. This is a change from passing an authorize URL directly: the desktop's port is only known as each sign-in
starts. `authorize` is a `Task[String]`, so the server's round trip fits inside it. Start the sign-in from a press,
because the web opens its window there, before the address has come.

```scala
val callback = SignInCallback(web = "/signin/done", scheme = "com.example.app", path = "/signin", loopback = "/signin")

SignIn.signInWith(callback)(redirect => server.authorizeUrl("google", redirect)).map {
  case Some(ended) => server.finishSignIn(ended)  // the redirect, ?code=…&state=…
  case None => ()                                 // closed, cancelled, refused, or no answer in time
}.start()
```

`authorize` answering "" is None. So is no answer within `minutes`. Each sign-in is answered once. `SignIn.supported`
says whether the platform can sign in at all.

### The web

- **Redirect**: the page's origin plus `callback.web` (`https://app.example.com/signin/done`).
- **Window**: a popup of its own, opened in the press. It is blank and cut off from the app (no `opener`) until the
  address comes.
- **Callback page**: the provider ends at the callback, a page of the app's own origin. It says the address on a
  BroadcastChannel that only pages of that origin hear, and closes. The answer is taken only if it starts with the
  redirect.
- **Closing**: a window the person closes is None. That is judged once it is closed and the app's window has the focus
  again, because a provider whose page sets Cross-Origin-Opener-Policy makes the popup look closed while it is still
  open.

The callback page is either the app itself, which calls `SignIn.finish(callback)` as it starts (true when it handed
the address back and closed), or a static page of its own:

```html
<!doctype html><script>
new BroadcastChannel('everyui-signin').postMessage({ everyui: 'signin', url: location.href }); close()
</script>
```

Where the browser opens no window, the whole page goes to the provider instead, with the path it left kept for the
tab. It comes back to the callback, where the app, starting again, calls `SignIn.resumed(callback)`. That answers the
address once and puts the address bar back where the sign-in began. The task the sign-in was started with is never
answered, since its page is gone. The app should call `resumed` at every start, before `finish`.

### Android

- **Redirect**: `callback.scheme + ":" + callback.path` (`com.example.app:/signin`), a reverse-domain scheme as Google
  asks.
- **Window**: the provider in a Custom Tab. That is the browser's own window over the app, asked for with the Custom
  Tabs extras, without the androidx library.
- **Return**: the redirect comes back to the app's activity (`onNewIntent`). The person back in the app without it
  (the tab closed, or Back) is None. Where nothing can show the page, as on a television without a browser, it is
  None at once.

The app's manifest takes the scheme on its main activity, which must be `singleTask`, as EveryUI's is:

```xml
<intent-filter>
  <action android:name="android.intent.action.VIEW" />
  <category android:name="android.intent.category.DEFAULT" />
  <category android:name="android.intent.category.BROWSABLE" />
  <data android:scheme="com.example.app" />
</intent-filter>
```

### The desktop

This follows RFC 8252.

- **Window**: the system's browser is sent to the provider.
- **Redirect**: `http://127.0.0.1:<port>` plus `callback.loopback`, at a port taken for this sign-in alone. Register
  it with the provider as a loopback redirect; Google and Microsoft take any port at 127.0.0.1.
- **Listening**: the app listens until the redirect comes, then answers the browser with a page saying it may be
  closed.
- **Closing**: a browser the person closes tells the app nothing, so only the time running out is None.

### Roku and Apple TV, and iOS

A television has no browser to sign in in, so `signInWith` answers None at once there. Sign in with a code shown on
the screen instead. EveryUI has no iOS target yet. Where it does, signing in will be an ASWebAuthenticationSession
with `callback.scheme`, registered as one of the app's URL types; tvOS has no such session.

### The account's own details (`everyui.auth.AccountDetails`)

Roku's certification asks every channel that signs people in to offer the email address the person's Roku account
holds, through Roku's Request for Information (the ChannelStore's getUserData), in its sign-up and sign-in flows; its
static analysis fails a channel that never asks. `AccountDetails` asks: Roku shows its own dialog naming the fields,
and the answer is what the person agreed to share, or None where they declined.

```scala
import everyui.auth.AccountDetails

// on the sign-in screen, from a "Use my Roku account's email" button, or as the form shows
AccountDetails.email(signIn = true).map {
  case Some(address) => emailField.text @= address
  case None => ()                                   // declined, nothing shared, or not a Roku
}.start()

// signing up: the name too
AccountDetails.ask(List("email", "firstname", "lastname")).map { shared => … }.start()
```

The fields are Roku's names: `email`, `firstname`, `lastname`, `phone`, `street`, `city`, `state`, `zip`, `country`,
`birth` and `gender`; each shared is a non-empty value. `signIn = true` asks as for signing in, where Roku offers the
email address (and phone) alone. One request at a time: another asked for while one waits answers the first None.
Everywhere but a Roku `AccountDetails.supported` is false and every request answers None on a later turn. A sideloaded
channel launched with `fakestore=1` asks the store's fake server, which answers at once with made-up details and no
dialog, to try the flow; `demo=userdata` asks both ways (`auto=1`, `auto=email`).

## Sign-in, autofill and password managers

Every text field (`TextInput`, `TextArea`, and `InputView` beneath them) says what it asks for with `autofill`, an
`Autofill` from `everyui.component.types`. The browser's autofill, the platform's, and the password managers
(1Password, LastPass, Bitwarden, Google's, Apple's) fill a field by it and offer to save what was typed into it:

| `Autofill` | For |
|---|---|
| `Username`, `CurrentPassword`, `NewPassword`, `OneTimeCode`, `OneTimeCodeText` | signing in, signing up, changing a password, a code sent by text: `OneTimeCode` of digits on a phone's number pad, `OneTimeCodeText` of letters and digits on the whole keyboard, nothing suggested or corrected |
| `Email`, `Tel`, `Url` | contact details |
| `Name`, `GivenName`, `AdditionalName`, `FamilyName`, `Nickname`, `Organization` | a person |
| `StreetAddress`, `AddressLine1`, `AddressLine2`, `Locality`, `Region`, `PostalCode`, `Country` | an address |
| `CardName`, `CardNumber`, `CardExpiry`, `CardExpiryMonth`, `CardExpiryYear`, `CardCsc` | a payment card |
| `Birthday` | a date of birth |
| `Off` | none of these: a search box, notes, a message, a guest's name; the managers keep out of it |

A password hint hides what is typed, as `secure` does. Three more settings are rarely needed: `passkey` (a username
field that offers passkeys too), `section` (`"shipping"`, `"billing"`, or a name of the app's, when one form asks
for two addresses) and `fieldName` (the field's name to the managers when its hint alone does not keep it apart).

Put fields that belong together in an `everyui.form.Form`, with its `FormKind`, and tell it how it went:

```scala
import everyui.component.{Button, Column, Container, TextInput, TextView}
import everyui.component.types.Autofill
import everyui.form.{Form, FormKind}
import reactify.*

/** A sign-in: `signIn(email, password)(accepted)` asks the server, and `signedIn` shows what comes next. */
class SignIn(signIn: (String, String) => (Boolean => Unit) => Unit, signedIn: () => Unit) extends Container {
  private val error = Var("")
  private val form = new Form(FormKind.SignIn)
  private val email = new TextInput("Email") {
    autofill @= Some(Autofill.Username)   // the account: a username field, though it holds an email address
  }
  private val password = new TextInput("Password") {
    autofill @= Some(Autofill.CurrentPassword)
  }
  password.submitted.attach(_ => form.submit())
  form.submitted.attach { _ =>
    signIn(email.value(), password.value()) { accepted =>
      if (accepted) {
        form.succeeded()                  // the managers' cue to offer to save it
        signedIn()
      } else error @= "That email and password do not match"
    }
  }
  form.children += Column(12.0)(email, password, TextView.bound(error(), 14.0),
    new Button("Sign in", () => form.submit()))
  children += form
}
```

- **A sign-up** is `FormKind.SignUp` with `Autofill.Username` on the new account's email and `Autofill.NewPassword`
  on its password, so the managers offer a strong password and save it.
- **Changing a password** is `FormKind.ChangePassword`: `CurrentPassword`, then `NewPassword` (twice, for the
  repeat). Set the form's `hiddenUsername` to the account, so the new password is saved against it.
- **A password on a step of its own**, after the username on the step before: set `hiddenUsername` there too.
- **A contact or booking form** is `FormKind.Contact`: `Name`, `Email` and `Tel` on the booker's fields, `Off` on the
  message and on anyone else's details (a guest's name is not the user's).
- `submit()` sends the form once however the press arrives (the button, a field's Enter, the page's own sending).
  `abandoned()` says the user gave up; a form taken off the screen unsaid is abandoned.

On each platform:

- **Web.** The field's `autocomplete`, a `name` and an `id` to match, and the keyboard a phone shows (`inputmode`);
  `Off` also sets the markers 1Password, LastPass, Bitwarden and Dashlane keep out by. A `TextInput`'s field is
  named by its label (`aria-label`). A `Form` is a real `<form>`: Enter in a field, or a manager clicking its submit
  button, sends it (`submitted`; the page itself never goes anywhere), and `succeeded()` takes its fields out of the
  page, which the browser and the managers read as a sign-in done. A value a manager fills reaches the field's
  `value` (on `input` and `change`, on the field being left, and on Chrome's silent fill), and the field keeps its
  own colours under the autofill look. The keys a field types with are never kept from it, whatever the app makes of
  them; with a keyboard at hand a field being edited keeps the up and down arrows too, which work the autofill menus
  under it. Something the app did not make (a manager's menu, a frame) keeps its keys and its focus.
- **Android.** The field's `autofillHints`, its keyboard (`inputType`) and whether it is filled at all (Android 8 and
  later); `succeeded()` commits the autofill session, the save prompt, and `abandoned()` cancels it.
- **iPhone and iPad.** The field's `textContentType`, its keyboard and a password's hidden words, so AutoFill offers
  the Keychain's passwords on a sign-in, suggests a strong one for `NewPassword` and offers a code sent by text for
  `OneTimeCode` (`An iPhone's and an iPad's own fields`, above). A `Form` is a container there: the app sends it.
- **Apple TV.** Where the platform has no text field of its own a `TextInput` asks the platform's keyboard: a dialog
  whose field says what it asks for (`textContentType`), so a sign-in offers AutoFill from the Keychain and a nearby
  iPhone can fill it.
- **Desktop and Roku.** Nothing fills fields there. Sign in on another device (a code or a QR code), or hand the
  sign-in to the system browser.

### The site's side: web domains

A password saved on the site is offered in the app, and one saved in the app on the site, once each says it is the
other: Android's Digital Asset Links and Apple's associated domains. `everyui.sbt.AppDomains` (in `sbt-support/`)
writes both sides from the app's build, and `everyui.seo.WellKnown` answers the site's side from its server:

```scala
// the app's build
import everyui.sbt.AppDomains
val domains = AppDomains(Seq("example.com"),
  androidPackage = "com.example.app", androidFingerprints = Seq("AB:CD:..."),   // the store's signing key's SHA-256
  appleAppIds = Seq("TEAMID.com.example.app"),
  changePassword = "https://example.com/account/password")
AppDomains.write(webOut, domains)   // webOut/.well-known/: assetlinks.json, apple-app-site-association, change-password
IO.write(appleDir / "App.entitlements", domains.entitlements)   // webcredentials:example.com
IO.write(androidRes / "values" / "asset_statements.xml", domains.assetStatementsXml)  // with androidManifestMeta
```

```scala
// the app's server, before its other handlers
WellKnown.answer(webRoot, path) match {
  case Some(a) if a.location.nonEmpty => redirect(a.location)   // /.well-known/change-password
  case Some(a) => respond(a.status, a.contentType, a.body)       // JSON, never a redirect
  case None => ()                                               // on to the rest
}
```

NaboTV would name `nabo.tv` with the Play signing key's fingerprint and the Apple app's id; a site with no app
(matthicks.com) needs only `changePassword`, if it has such a page. The same association lets the Android app use the
site's passkeys (below).

### Passkeys (`everyui.passkey`)

A passkey is made and signed in with by the platform's own passkey manager; the server makes the options with its
WebAuthn library and verifies what comes back, and the app carries one to the other. Options are the JSON a server
library writes for the browser (`PublicKeyCredentialCreationOptionsJSON`, `PublicKeyCredentialRequestOptionsJSON`:
binary fields as base64url), bare or under `"publicKey"`. The answer is a `Task[PasskeyResult]`:
`Credential(json)`, the credential as the web's `PublicKeyCredential.toJSON()` writes it (what the server's library
verifies), `PasskeyCancelled`, `PasskeyUnsupported`, or `PasskeyFailed(message)`.

```scala
import everyui.passkey.{PasskeyResult, Passkeys}

if (Passkeys.supported) signInButton.event.click.attach { _ =>
  server.passkeyOptions().flatMap(options => Passkeys.get(options)).map {
    case PasskeyResult.Credential(json) => server.verifyPasskey(json)
    case PasskeyResult.PasskeyCancelled => ()
    case other => error @= other.toString
  }.start()
}
// registering one: Passkeys.create(server.registrationOptions()) the same way
```

`PasskeyCancelled` is the person closing the request or letting it time out; the web does not tell that apart from
having no passkey for the site, on purpose, and Android's "no credential" answers the same. `PasskeyFailed` carries the
platform's words, such as "InvalidStateError" for a passkey this authenticator already holds for the account (the
options' `excludeCredentials`). Start `create` and `get` from a click.

**Autofill.** On the web the site's passkeys can be offered in the username field's own autofill menu, beside saved
passwords: give the field `passkey @= true` (with `Autofill.Username`), and as the sign-in shows start
`Passkeys.autofill(options)`, which answers once the person picks a passkey there. `Passkeys.autofillable` says whether
the browser can (Chromium, Safari, Firefox). A page has one request at a time, so a `create` or `get` (a click on a
"Sign in with a passkey" button) ends the one waiting, which answers `PasskeyCancelled`; start `autofill` again if the
sign-in is still showing.

- **Web**: `navigator.credentials.create` and `get` (conditional mediation for `autofill`), over HTTPS or on
  `localhost`. The `rp.id` is the site's domain or one it is under.
- **Android**: Credential Manager (androidx.credentials, part of `EveryUILibraries.android`). Android 14 and later
  answer from the system's own, with nothing more to add. Before 14 an app that wants passkeys there adds Google Play
  services' provider itself, `"androidx.credentials" % "credentials-play-services-auth"` and what it pulls in; without
  it, `supported` is false there. The options' `rp.id` is the site's domain, and the site must say the app is its own:
  `AppDomains` (above) with the signing key's fingerprint, whose `assetlinks.json` also grants
  `delegate_permission/common.get_login_creds`. There is no autofill (`autofill` answers `PasskeyUnsupported`).
- **Desktop** (Qt, both editions, and JavaFX): handed to the person's own browser, below; `supported` once the app
  names its passkey page (`Passkeys.browserPage`), `PasskeyUnsupported` until then. No autofill.
- **Roku, Apple TV**: none; `supported` is false and every request answers `PasskeyUnsupported`. Sign in on another
  device.

**On the desktop: the browser on the app's own origin.** Linux has no WebAuthn of its own for an app to ask, so the
desktop (both Qt editions, and the JavaFX desktop on every system; `everyui.passkey.BrowserPasskeys`) hands each
`create` and `get` to the person's default browser (`Platform.openUrl`: xdg-open, or the OpenURI portal inside
Flatpak), at a page on the app's own https origin. The browser runs the ceremony with whatever it has: its platform's
passkeys, a phone (hybrid), a USB or NFC security key. The credential carries the app's real origin
(`clientDataJSON.origin` is `https://example.com`, `rp.id` the site's domain), so the server verifies it exactly as it
verifies the web app's, unchanged.

```scala
Passkeys.browserPage @= "https://example.com/everyui-passkey"   // as the app starts; "" (the default) for none
```

The request goes in the address's fragment, which never reaches a server: the mode, the server's options, the words
the page says (in the app's language), a state of 128 random bits, and where to answer,
`http://127.0.0.1:<port>/everyui-passkey`, a port taken for this request alone, which the app listens on (RFC 8252's
loopback, as `SignIn` does). The page answers there by a navigation: the credential's JSON (as `toJSON()` writes
it), a cancel, or the browser's error (NotAllowedError as `PasskeyCancelled`, any other as `PasskeyFailed`). An answer
with another state is refused (400) and the request goes on waiting; the first with its own ends it and the port is
let go, so the same answer again finds no one. Nothing heard in the options' `timeout` and a minute (five minutes
without one, ten at most) is `PasskeyCancelled`, as is a request another replaces. With its answer the window that
asked comes to the front; the browser's tab says the person may close it.

The server's side is one page, which `everyui-seo` writes (`everyui.seo.PasskeyPage`): serve `PasskeyPage.html` at
`PasskeyPage.path` (`/everyui-passkey`, or a path of the app's own, named in `browserPage`), with
`PasskeyPage.headers` (a Content-Security-Policy that runs only its own script, by its hash, keeps it out of frames and
lets it reach nothing; no caching; no referrer). It has no other file and asks nothing of the server; it answers only a
loopback address. The server goes on making the options and verifying the credential as it does for the web: the
origin to allow is the site's own.

```scala
PasskeyPage.answer(request.path) match {
  case Some(a) => respond(a.status, a.contentType, a.body, PasskeyPage.headers)
  case None => next
}
```

#### Passkey PRF (0.1.92)

A passkey can also give the app a secret: WebAuthn's PRF extension (`prf`, Level 3; CTAP2's `hmac-secret` beneath it).
Ask for it with a `PrfRequest` on `create`, `get` or `autofill`, and read `PasskeyResult.prf`: a `PrfOutput` with
32 bytes for each salt (`first`, and `second` where a second salt was asked), the same every time for the same
passkey and the same salt, and different for any other passkey or salt. A salt is any bytes of the app's (the
platform hashes it with WebAuthn's own label before the authenticator sees it). Voidcraft derives the key to its
encrypted conversations' backup from it.

```scala
import everyui.passkey.{PasskeyResult, Passkeys, PrfRequest}

val salt = "voidcraft backup v1".getBytes("UTF-8")
Passkeys.get(options, Some(PrfRequest.salts(salt))).map { result =>
  result match {
    case PasskeyResult.Credential(json) => server.verifyPasskey(json)   // the JSON has no PRF results in it
    case other => error @= other.toString
  }
  result.prf.foreach(out => unlockBackup(hkdf(out.first, info = "voidcraft backup key v1")))
}.start()
```

- **Never use the output as a key as it is**: derive one from it with HKDF-SHA-256 and a label (`info`) naming what
  it is for, one label a use, so one passkey's secret makes independent keys. Keep it in memory only.
- **It never reaches the server.** The results are taken out of the credential's `clientExtensionResults` before the
  app sees its JSON (`enabled`, which says nothing secret, is kept); `prf` has them. Send `json` as ever.
- **Absent is not an error.** A platform, browser or authenticator without a PRF signs in as ever, with `prf` None;
  a passkey that has one may still give none at registration. Fall back (a recovery code, say) where it is None.
- **Registration**: `Passkeys.create(options, Some(PrfRequest.enabledOnly))` asks whether the new passkey has a PRF:
  `prfEnabled` is `Some(true)` or `Some(false)` where the platform says, None where it says nothing. Salts given
  there are evaluated where the platform does so at registration (some browsers do, many only at a sign-in): sign in
  once after making a passkey to read its output.
- **Two salts** (`PrfRequest.salts(current, Some(next))`) give two outputs in one ceremony, for rotating a key.
  `PrfRequest(byCredential = Map(id -> PrfSalts(salt)))` gives each passkey (by its base64url id, as named in the
  options' `allowCredentials`, which must then list them) its own salts on a sign-in; `eval` is used for the others.
  A registration takes no `byCredential`.
- The request goes into the server's options as `extensions.prf` (`eval.first` and `.second` as base64url, in place
  of any `prf` the server put there; `PasskeyPrf.request`), and the results are read from the answer
  (`PasskeyPrf.answer`); both are the same JSON on every platform, so a server that asks for `prf` itself is read the
  same way.

Where it works:

- **Web**: `navigator.credentials` with the extension, its salts decoded apart from the browser's own JSON parser.
  Chromium (Chrome, Edge), Safari 18 and later and recent Firefox have the extension; whether a passkey evaluates it
  is its authenticator's to say (Google Password Manager, iCloud Keychain and security keys with `hmac-secret` do).
- **Android**: Credential Manager, the extension in the request's JSON and the results read from the response's.
  Google Password Manager evaluates it; another provider may not, and gives None. Not yet checked on a device.
- **Desktop** (Qt, both editions, and JavaFX; Linux, macOS and Windows alike): the person's browser at the app's
  passkey page, which evaluates it as the web does. A credential with PRF results is posted back to the loopback in a
  form's body, never in an address (the browser keeps those in its history): serve the page with the 0.1.92
  `PasskeyPage.headers`, whose Content-Security-Policy lets a form go to `http://127.0.0.1` alone. A page from an
  older EveryUI gives `prf` None, or puts the results in the address; update the server with the app. There is no
  native macOS (AuthenticationServices) or Windows (webauthn.dll) passkey path in EveryUI; the browser is the path
  there too.
- **Roku, Apple TV**: no passkeys, so no PRF.

**Pages in a WebView.** A page shown in a `WebView` on Qt that asks for a passkey (`navigator.credentials`) reaches
security keys through Qt WebEngine (Qt 6.7 and later, the bundle's 6.12 among them; found by Qt's meta-objects as the
app runs, so a layer built against an older Qt still has it): EveryUI puts the key's questions to the person in its
own dialog (`QtWebAuth`): the account to sign in with where the key holds several for the site, its PIN (asked for,
with the attempts left after a wrong one, or chosen and confirmed), the key to touch, and why it failed, with Try
again where that can help; Cancel, or Escape, answers the page NotAllowedError. Qt WebEngine has no platform passkeys
or phones of its own; for those, sign in through `Passkeys` (the browser, above).

`demo=platform` makes a passkey and signs in with it, with options made on the page (`rp=<domain>` names the site),
logging the credential's JSON.

## Embeds

`everyui.component.Embed` is something the app does not draw itself, in a box the app lays out: a raw element the
platform lends (on the web the element is `embed.node.el`), or, given an `EmbedSite`, a web guest (a code editor, a
terminal) run from its files. On the web the guest runs in the app's own page; on Android and the desktop each embed is
a web view of its own, served from a private origin; where nothing can run it (Roku, tvOS, a desktop built without
javafx-web) the embed shows its `fallback` instead.

```scala
val site = EmbedSite("terminal", root = "xterm/5.5.0", page = "host.html", scripts = List("bridge.js"))
val term = new Embed("terminal", site, fallback = new CodeView(log()))
term.hear(text => handle(text))                  // what the guest says
term.send("""{"write": "hello"}""")              // said to it; waits for it to load
term.onSize((w, h) => term.send(s"""{"cols": ${(w / 9).toInt}}"""))
term.guestFocus = on => if (on) term.send("""{"focus": true}""")
term.exit @= Some(fileTree)                      // where Escape or a remote's Back hands the focus
```

The guest talks through `everyuiEmbed.channel(name)` (`send`, `onMessage`) and draws into
`everyuiEmbed.container(id)`, the embed's `id`. While the page's focus is in the guest every key is its own but the
chords the app keeps (`Keymap.embed(name, chords*)`); a key it does not want it gives back with `embed.handBack(key)`.

## WebView (`everyui.component.WebView`)

A page of the web drawn in place by the platform's own engine, for what is only ever published as a page (a YouTube
embed): Android's WebView, a WKWebView on iOS (an iPhone or an iPad), and on the web an `<iframe>` filling the box
(`allow="autoplay; encrypted-media; fullscreen"`, no border, out of the tab order). `Platform.webViews()` says whether
there is an engine; where there is none (the JavaFX desktop, a Qt build without everyui-qt-web, the Roku, the Apple TV)
it is an empty box. On Qt it is Qt WebEngine (with everyui-qt-web, as an `Embed` is): a QWebEngineView under the raster
renderer, a WebEngineView item under the quick renderer, with its PDF viewer and plugins on, so a PDF
(`Files.source(bytes, "application/pdf")`, or an address) shows as Chrome shows one.

**On Qt (0.1.80)** a page loads in a profile of the app's own (`QtWebEngine/pages` under the app's data directory):
its cookies and storage, a sign-in among them, last from one run to the next as a browser's do, and none of it is
shared with the embeds (Monaco, the terminal). A page with an `agent` of its own has a profile of that agent's beside
it. Any address shows (`https:`, `http:`, `file:`, `data:`, a `Files.source`); a site-absolute path is the app's own
file under its assets where it has one, else its server's (`Platform.origin()`), and a bare path (`help.html`) the
app's own file. Unsandboxed, a page goes where a browser's tab goes and a new window (`target="_blank"`, a
`window.open` the person asked for) replaces it, as on Android; a sandboxed page goes only to a page (`http:`,
`https:`, `data:`, `blob:`, `about:`) or back to its source, and opens a new window only with "allow-popups" (in its
place). The page is read by a screen reader as an embed's is.

**What plays where (0.1.80).** `Platform.canPlay(contentType, PlayIn.WebView | PlayIn.VideoView)`
(`everyui.media.PlayIn`) says whether a sound or a video of a type (`video/mp4`, `audio/ogg; codecs=opus`) plays in a
WebView's page or in the app's own player, so an app can choose a `VideoView` for what a page cannot play. False for
anything that is not a sound or a video.

| | `PlayIn.WebView` | `PlayIn.VideoView` |
|---|---|---|
| Web | the browser's `canPlayType` | the same, and HLS through hls.js |
| Android | the device's decoders (MediaCodecList) | the same |
| iOS | MP4, MOV, HLS, MP3, AAC, M4A, WAV, FLAC | VLCKit: all of them |
| Qt | Qt WebEngine's own `canPlayType`, asked of the build once and kept (the bundle's has no H.264 or AAC); never waited for: until its answers are in (about a second after the first window shows), what every Chromium plays (WebM, Ogg, MP3, FLAC, WAV) | Qt Multimedia's FFmpeg, what it decodes |
| JavaFX desktop | nothing (no page engine) | MP4, M4A, MP3, WAV, AIFF, HLS |
| Roku | nothing | MP4, MOV, MKV, HLS, DASH, MP3, AAC, M4A, WAV, FLAC |
| Apple TV | nothing | VLCKit: all of them |

A WebView given a sound or a video its engine cannot play does not load it (Qt WebEngine would download it, Safari
would show nothing): `problem` (a `Val[Option[WebProblem]]`) is `WebProblem.CannotPlay(contentType)` and the view
shows "This can't be played here." in the theme's colours, the same on every platform. Its type is told by
`Files.typeOf`: a `Files.source`'s as given, a `data:` address's own, else by its extension; an address that says
nothing of its type (`/watch?v=1`) loads as before. A meeting recording (MP4, H.264 and AAC) in Qt's bundle:

```scala
val kind = "video/mp4"
if (Platform.canPlay(kind, PlayIn.WebView)) page.source @= Files.source(bytes, kind)
else if (Platform.canPlay(kind, PlayIn.VideoView)) video.source @= Files.source(bytes, kind)
```

**What the page has shown (0.1.91).** `painted` and `loaded` (`Val[Boolean]`) say how far the document `source` last
gave has come, the same on every platform: both false from each `source` until the engine tells them, `painted` once
it first draws something of the page and `loaded` once it has finished loading it, loaded or failed (either way the
engine has done all it will; `problem` says what is known before a load). `painted` is never behind `loaded`. Where no
engine shows a page (the JavaFX desktop, a Qt build without everyui-qt-web, the Roku, the Apple TV) both are true
throughout, so nothing waits on them. What tells each:

| | `painted` | `loaded` |
|---|---|---|
| Android | `onPageCommitVisible` (the first frame committed to be drawn); a sandboxed page as it has loaded, its first frame being its framing document's | `onPageFinished` |
| Web | as it has loaded (a frame says no first paint) | the iframe's `load` |
| Qt (either renderer) | as it has loaded (Qt WebEngine says no first paint) | `loadFinished` (quick: `loadingChanged`'s end) |
| iOS | as it has loaded (WebKit says no first paint) | `didFinish`, or a load that failed |

Only the load asked for last is told: the end of one it replaced is not taken for it. A sandbox changed, which loads
the page again, does not set them back, nor does a page going elsewhere by itself (a link it follows). An app that
shows its own cover over a page that may be slow to come (a spinner, "Loading…") takes it off on `painted`:

```scala
cover.visible := !page.painted()
```

Before its page has painted, a view that is not `clear` is drawn on the theme's background (`Theme.background`),
followed as the theme changes, where before 0.1.91 it was black until the page came (seconds of a black box for a
page far away); once it has painted, black, as before, for a page that draws no ground of its own (a video's
letterbox). A page that draws its own ground covers either. On Qt's raster renderer the view itself is filled with the
ground too, as its page's picture is made only once the page begins to load.

```scala
val page = new WebView("naboBridge")   // the page calls naboBridge.postMessage("...")
page.hear(message => handle(message))
page.source @= "/yt-embed?v=..."
page.run("player.playVideo()")         // waits on the web for the page to load
```

On the web how the two talk depends on the page's origin:

- **The app's own origin.** As on Android: `run` runs its script in the page (its window's `eval`), and the page's
  window is lent `<bridge>` with a `postMessage(string)` that the app hears. The bridge is put on the page's window as
  soon as it has one while it loads, and again as it finishes (each load is a new window), so a script run as the page
  is first read may be too early for it; say things from `load` on, or post to the parent (below). What `run` is given
  before the page has loaded is run once it has.
- **Another origin.** Nothing can be run in it, and nothing is lent. `run(script)` posts
  `{everyui: "run", script}` to the page, addressed to the origin of `source` alone, and the page decides what to do.
  What the page posts to its parent (`window.parent.postMessage(s, appOrigin)`) is heard, a string as it is and an
  object as its JSON; a message is heard only from this view's frame and the origin of its `source`.

A page of another origin must never run what it is sent: anything that can post to it could run script in it. It
should check `event.source === window.parent` and `event.origin` against the app's origin, and then act only on the
few commands it knows, matched exactly, refusing the rest:

```js
window.addEventListener('message', e => {
  if (e.source !== window.parent || e.origin !== 'https://app.example.com') return
  const m = e.data
  if (!m || m.everyui !== 'run' || typeof m.script !== 'string') return
  const seek = /^seekTo\((\d+(?:\.\d+)?),true\)$/.exec(m.script)
  if (m.script === 'player.playVideo()') player.playVideo()
  else if (seek) player.seekTo(Number(seek[1]), true)
})
```

`agent` does nothing on the web: the browser says who is asking. A WebView taken apart (`dispose`) lets its page go
(the frame is left on `about:blank`, so what it played stops) and stops listening to the app's window. On Android it
is destroyed as it is taken apart: its page stopped, left on `about:blank` and the view let go of, rather than kept
running (its script, its timers, its bridge) until the collector found it. Take a page you are done with apart; one
only taken off the screen goes on running.

The first web view of an Android process loads the engine (Chromium) on the main thread as it is made, holding every
frame up: 350 ms on a Google TV Streamer, over two seconds on a SHIELD. `WebView.prewarm()` does that work at a moment
the app chooses, where a pause would not be seen (a game's lobby, before its first trailer): the engine's classes and
library loaded off the main thread, its start, and one web view made, with its page process, which the next WebView
takes; that first page is then made in about 30 ms. It does nothing where one is ready, and nothing on the platforms
with no engine to warm (the web's iframes start with their page).

A page's video costs the app frames where it is drawn into the app's window. From Android 13 a web view puts a
playing video on a plane of its own and the app draws nothing for it; before Android 13 (a SHIELD's Android 11) every
frame of the video is a whole frame of the app's, its window drawn again, so keep the page's box small and what is
around it still while it plays. Anything that draws the web view into a layer of its own takes its video off that
plane on Android 13 and later and draws the page twice: a cached ancestor (`cached`), an ancestor fading
(`opacity` below 1). `Platform.tint` draws no layer; while the screen is tinted a web view is drawn into the window on
Android 13 and later so its video is tinted with the rest, at a frame of the app's for each of the video's.

**Sizes on Android.** A page's CSS pixel is a unit of the app's, as on the web: a box 336 wide shows a page whose
`innerWidth` is 336, and a page's 16 px words are as large as a 16-unit TextView's. The web view is laid out at the
display's density (`devicePixelRatio`, 2.625 on a Pixel 7) times the box, and drawn shrunk back by as much, as an
embed's is. So a height the page says in CSS pixels sizes its box exactly, and taps land on what they are drawn over.
Before 0.1.23 a plain WebView was laid out at one pixel to a unit: the page saw a viewport `devicePixelRatio` times too
narrow (92 CSS px in a 240-unit box), drew everything that much too large, and a box sized to the height it said
showed only part of it.

**Dragging over a page in a scroll on Android.** A ScrollContainer scrolls its whole length whatever it holds. A drag
on a page's web view goes to the page while the page can still scroll its own document the way the drag goes, and to
the scroll it is in otherwise: a page sized to its box, or one with `overflow: hidden`, never keeps a drag, and a flick
glides the scroll on. Which one has a drag is settled as it starts, as every scroll's is (DragAxis): a drag that brings
the page to its end stays the page's, and the next drag past its end is the scroll's. A box inside the page that
scrolls on its own is not seen from outside, so a drag on it is the scroll's; size such a page to its box and let the
ScrollContainer scroll it instead. `demo=webfit` (`fit=scroll`, `own=1` for a page that scrolls itself) shows both.
`demo=webboard` (app/full) shows a page over a busy board, with `page=<url>`, `tint=1` and `prewarm=1`.
`demo=webview` shows `web/webview.html` (copied beside the build), or `src=<url>` for the same page served from another
origin.

**iOS.** The same build serves an iPhone, an iPad and an Apple TV, and the Swift runtime tells them apart as it is
compiled (`#if os(iOS)`): WebKit is imported, and so linked, on iOS alone, and an Apple TV build neither references
nor links it (tvOS has no WebKit), its `webViews()` false and its WebView an empty box as before. On iOS a WebView is a
WKWebView placed in the app's view tree as any other node is, configured as Android's is: script and storage on,
video inline (`allowsInlineMediaPlayback`) and playing without a touch (`mediaTypesRequiringUserActionForPlayback`
empty), picture in picture allowed. The bridge is put on the page's window as it starts to load
(`window.<bridge>.postMessage(string)`, a string as Android's is; what the page posts reaches WebKit's message handler
of that name), from the page's own frame alone; `run` is WebKit's `evaluateJavaScript`, and as on Android a script run
before the page has loaded is not kept for it. `ask` posts as on Android, and its reply comes back over the bridge.
`clear` draws the view clear rather than on its ground, `agent` is WebKit's `customUserAgent`. A source that is a path
(`webview.html`, `/pages/help.html`) is the app bundle's file where the bundle holds one, a site-absolute one it does
not is the app's server's (`Platform.origin()`), and anything else is loaded as it is (`https:`, `data:`). Taken apart,
the page is stopped, left on `about:blank`, its bridge taken off and the view taken out of the tree. `WebView.prewarm()`
makes one WKWebView ahead, its page process started on `about:blank`, for the next WebView to take. A page whose
process iOS ends to have its memory back is shown again rather than left blank, and a page that fails to load is
logged (`[ui] web: …`). The view is not in the app's focus: touches reach it as UIKit gives them, and a field in the
page takes the keyboard as it would in Safari. `Platform.tint` draws nothing on Apple devices, so there is no tint to
reach the page. There is no title or navigation event to hear, on iOS as on every platform, beyond `painted` and
`loaded`.

A YouTube embed (`https://www.youtube.com/embed/<id>`) loaded as the view's own address is refused by YouTube
("Error 153") on iOS, as it is wherever the request carries no referrer: show it from a page of the app's own server
that holds the embed (`/yt-embed?v=...`, as above), and add `playsinline=1` to the embed's address, which an iPhone
needs to play it in its box rather than full screen.

`sandbox` (`Prop[Option[Set[String]]]`, `None` by default: no sandbox, as before) keeps a page apart from the app, as
an iframe's `sandbox` attribute does: `Some(flags)` allows only the iframe flags it names, `Some(Set())` nothing. Set
it before `source`; a change loads the page again, since an engine honours it only as a page loads. A sandboxed page
is neither told nor heard on any platform, whatever its flags: `run` does nothing, no bridge is lent, and what it posts
is not heard. For a file a user opened (HTML from a workspace), sandbox it with nothing, or with scripts alone, and
never with "allow-same-origin" beside "allow-scripts", which together let the page take its sandbox off:

```scala
val preview = new WebView("previewBridge")
preview.sandbox @= Some(if (scriptsOn) Set("allow-scripts") else Set.empty)
preview.source @= fileUrl
```

What each platform honours:

- **The web.** The iframe's `sandbox` attribute, exactly (the flags sorted, joined by spaces), set before the frame
  navigates and the frame sent to its `source` again as it changes. Without "allow-same-origin" the page has an origin
  of its own (`null`): it cannot reach its parent's document or origin, `document.cookie` and `localStorage` throw, and
  its requests are cross-origin to the app; without "allow-scripts" none of its script runs; forms, popups, top
  navigation, modals and the rest only as their flags allow, by the browser's rules. HTML the app made (a `blob:` or
  `data:` address) is held to the page's Content-Security-Policy as well as its own, which refuses its inline scripts
  under `script-src 'self'`; `WebView.frameHost` shows it through a frame host of its own policy instead (0.1.93: "A
  WebView's own HTML under the page's policy", under Web builds).
- **Android.** Its WebView has no sandbox, so `WebSandbox` sets what comes nearest, again before the page loads and
  loading it again as it changes. Sandboxed at all: the bridge taken off the page's window; file and content access,
  geolocation and third-party cookies off; links that would leave for something other than a page (`intent:`,
  `market:`, `file:`, `content:`…) go nowhere, the rest staying in the view. By flag: JavaScript only with
  "allow-scripts"; DOM storage only with "allow-same-origin"; a form posted in place of the page refused (answered
  403, empty) without "allow-forms"; a new window (`window.open`, `target="_blank"`) opening nowhere without
  "allow-popups". Framed (0.1.80), as on the web and Qt: the view shows a document of EveryUI's own
  (`https://everyui-sandbox.invalid/`, answered by the app, never fetched; `http:` for an `http:` page) holding the
  page in an iframe whose `sandbox` is the flags, so without "allow-same-origin" the page has an origin of its own
  (`null`), its address's cookies and storage out of its reach; an asset of the app's or a `Files.source`'s is served to
  the frame under that document's address, so it reads no other file. A new window or a top navigation it may make is
  shown in its frame. Heard, what it posts to its parent reaches `<bridge>` through the framing document, which hands an
  ask on to it. Before 0.1.80 the page kept its address's origin and that origin's cookies.
- **iOS** (0.1.80). Framed, as on the web, Android and Qt, again loading the page as it changes: the view shows a
  document of EveryUI's own (`everyui-page://frame/`, answered by the app through a WKURLSchemeHandler, never fetched)
  holding the page in an iframe whose `sandbox` is the flags, so WebKit keeps it apart as Safari does: without
  "allow-same-origin" an origin of its own (`null`), the store's cookies and storage out of its reach; without
  "allow-scripts" no script; forms, popups and the rest only as their flags allow. A page of the app's own bundle is
  served to the frame under `everyui-page://asset/`, so it comes with its own files and reads no other. A new window or
  a top navigation it may make is shown in its frame, and it goes only to a page (`http:`, `https:`, `about:`, `data:`,
  `blob:`). Heard, what it posts to its parent reaches `<bridge>` through the framing document, which hands an ask on
  to it. Before 0.1.80 it kept its address's origin, the app's cookies and storage with it. Run on the iPhone simulator
  by `tvos/iosWebCheck` (the example built for iOS on the Mac): with "allow-scripts" alone the page's origin is `null`
  and its parent, cookies (a web page's throw), local and session storage are out of reach; with "allow-same-origin"
  beside it, its address's origin and its parent still out of reach. A page of the app's own reads `document.cookie` as
  "" either way: WebKit keeps no cookies for `everyui-page:`.
- **Qt** (0.1.80). Framed, as the web frames it: the view shows a document of EveryUI's own (`everyui-page:`, or
  `everyui-page-open:` for an `http:` page, which a secure document may not frame) holding the page in an iframe whose
  `sandbox` is the flags, exactly, so Chromium keeps it apart as a browser does. Without "allow-same-origin" the page
  has an origin of its own (`null`): `document.cookie` and `localStorage` throw, its requests are cross-origin, and it
  reads no file but its own (a `file:` page or a `Files.source`'s, whatever its flags: `LocalContentCanAccessFileUrls`
  off as well); without "allow-scripts" none of its script runs; forms, modals, popups, top navigation and the rest
  only as their flags allow. A new window it may open ("allow-popups") and a top navigation it may make are shown in its
  frame, sandboxed still, and it goes only to a page (`http:`, `https:`, `data:`, `blob:`, `about:`) or back to its
  source. Heard (`hearSandboxed`), what it posts to its parent is heard, and an `ask` is posted to it, by the frame's
  document; it is lent nothing. Downloads only with "allow-downloads". Before 0.1.80 a sandboxed page kept its address's
  origin, its cookies and storage with it.
  From 0.1.86 the framing document's iframe is in the theme's colour scheme (`Theme.colorScheme`), followed as it
  changes, as the web's app document is (the iframe element's scheme, not the framing document's root's: Chromium
  paints a top-level document saying `dark` on its dark base whatever the view's background), so a clear page
  (`clear`) of the theme's scheme shows what is behind it; a page of the other scheme is drawn on its own opaque
  canvas, as a browser draws a frame whose scheme is not its embedder's. From
  0.1.80 to 0.1.85 the framing document said no scheme, so a page saying `color-scheme: dark` was drawn on #121212.
  Android's and iOS's framing documents follow the theme's scheme the same way.
  On Qt, a page that loaded in the theme's scheme stays clear if the theme then changes to the other one; a browser
  would put it on its own canvas. Chromium in Qt WebEngine chooses a frame's canvas as the page loads. A page that
  loaded in the other scheme follows the theme both ways.
- **The JavaFX desktop, the Roku and the Apple TV.** No engine lends a page there (`Platform.webViews()` is false), so
  the view is an empty box and `sandbox` is ignored with it.

`demo=webview&sandbox=none` (or `scripts`, or flags by commas) shows `web/sandbox.html` sandboxed, a page that tries to
read its parent, the cookies and the storage and says what it found, on itself and posted to its parent; its Scripts
on and off button toggles "allow-scripts".

**Hearing a sandboxed page.** `hearSandboxed(f)` in place of `hear(f)` hears a sandboxed page, which is otherwise not
heard. It is opted into per view, for a preview whose only script is the app's own bridge, posting
`{v: bridgeId, open: href}` when a link is pressed so that the app can ask before opening it. Only what the page posts
from this view's own frame is heard, as a string (an object as its JSON). The page is lent nothing but that: `run`
still does nothing. Set it before `source`.

- **Web**: the iframe's messages, from its opaque origin. The page posts with `parent.postMessage(m, '*')`.
- **Android**: the page is lent `<bridge>` and nothing more.
- **iOS**: as on Android, `<bridge>` on the page's window and nothing more.

**Posting to the parent everywhere.** A page heard on Android or iOS is the top of its window, its own parent, so
`parent.postMessage(m, '*')` reached only the page itself. Now each document the view shows is given a script before
its own (`WebViewParent`): what the page posts to its own window goes to `<bridge>` too, a string as it is and an object
as its JSON, as the web hears a framed page, so one page written for the web is heard on every platform.
`window[<bridge>].postMessage(string)` works as before. What it does not change:

- the message still reaches the page as well, so a page that posts to itself (a script that waits a turn on its own
  message) works as before, and the app hears that too;
- the app's own asks (`ask`, posted to the page's window) are not handed back;
- a page that is not heard (sandboxed, without `hearSandboxed`) has no bridge, and its posts go nowhere more;
- a frame inside the page posts to the page as it always did.

On Android the script runs through androidx.webkit, which `EveryUILibraries.android` brings (`EveryUILibraries.webkit`);
an app that leaves it out, or a device whose web view is older than Chromium 87, hears the page through `<bridge>` only,
and logs `[web] a page's parent.postMessage is not heard, only its bridge: …` once. On Qt the same script runs at the start of each
of the page's top documents (`QtWebPage`), and the bridge speaks through the console with a mark only that script
knows, so a frame in the page cannot speak for it; what a frame posts to the page is heard by `hearFrames` with its
origin. The JavaFX desktop has no WebView engine (an empty box), so there is nothing to hear there.

```js
parent.postMessage({ height: document.documentElement.scrollHeight }, '*')   // heard on the web, Android and iOS
```

**Asking a page and hearing its answer.** `ask(request, seconds = 10)(answered)` posts
`{everyui: "ask", session, id, request}` to the page, whatever its origin, and hears the page's
`{everyui: "reply", session, id, reply}` back with the same session and id. `reply` is a string, or an object heard as
its JSON. The session is new each time `source` is set, so an answer from a page no longer showing is never taken for
one from this. `answered` hears None where the page did not answer in time, or could not be asked: no engine, no page
yet, or a sandboxed page that is not heard.

- **Web**: posted to the frame. A sandboxed page, if heard, is posted to any origin, as it has none of its own.
- **Android**: the page posts its reply as JSON through `<bridge>`.

```js
window.addEventListener('message', e => {
  const m = e.data
  if (!m || m.everyui !== 'ask' || e.source !== window.parent) return
  const reply = { everyui: 'reply', session: m.session, id: m.id, reply: answer(m.request) }
  window.bridge ? bridge.postMessage(JSON.stringify(reply)) : parent.postMessage(reply, '*')
})
```

`hearFrames((origin, message) => …)` hears what the frames inside the page post, at any depth, with each frame's
origin. Anything at all may be in those frames, so check the origin before acting on what they say. This is the web
only, since Android's view is the page.

**Downloads.** What a page downloads (a link answered `Content-Disposition: attachment`, a file the engine cannot show
such as a zip, an installer or a PDF on Android, `<a download>`, a Blob or a `data:` address saved by its script) is
saved where the page's sandbox allows it: unsandboxed (`sandbox` None), or sandboxed with "allow-downloads".
`onDownload` (`Prop[Option[WebDownload => Unit]]`, None by default) says what is done with one: None saves it;
`Some(f)` hands it to `f` instead, as a `WebDownload` (`url`, the `name` it is to be saved as, its `mime` type and its
`size` where it is known), and `f` may say something, route it elsewhere, or save it the usual way with `save()`:

```scala
page.onDownload @= Some(d => Dialogs.confirm("Download", s"Save ${d.name}?", Words.save)
  .map(yes => if (yes) d.save()).start())
```

The name is chosen as a browser chooses it (`WebDownload.name`): the answer's Content-Disposition (`filename*`, then
`filename`), then the `download` name of the link clicked, then the address's last part, then "download"; an
extension is added from the type where the name has none and never changed (Android's own `URLUtil.guessFileName`
changes one, and reads no `filename*`), and a path, `..` or a character a file system refuses is taken out.

- **The web.** The browser saves a frame's downloads itself, as its sandbox allows ("allow-downloads"); `onDownload`
  is not called, as a page's download is never seen by the app.
- **Android.** Each WebView has a DownloadListener (PageDownloads); a sandbox without "allow-downloads" refuses a
  download (logged `[web] a download refused: …`). An `http:` or `https:` address is fetched by DownloadManager with
  the page's cookies for it, the view's User-Agent and the page as its Referer, into the public Downloads, with the
  system's notification while it runs and when it is done (`VISIBILITY_VISIBLE_NOTIFY_COMPLETED`). A `data:` address
  is read in the app, and a `blob:` one out of the page: the page fetches it into its own memory and its bytes are
  handed over 512 KB at a time as base64 through the view's own script calls, so nothing is lent the page for it and
  a sandboxed page with no bridge downloads too. Both are written into MediaStore's Downloads from Android 10, with a
  notification that opens the file when it is done (a toast where the app may not notify, or on a television).
  Before Android 10 writing into the public Downloads takes WRITE_EXTERNAL_STORAGE: declare it in the app's manifest
  as `<uses-permission android:name="android.permission.WRITE_EXTERNAL_STORAGE" android:maxSdkVersion="28" />` and it
  is asked for once, as the first download is saved; without it, or refused, a download goes into the app's own Downloads
  on the shared storage (`Android/data/<package>/files/Download`), still listed by the Downloads app with the system's
  notification. From Android 10 nothing needs asking.
- **iOS.** Not yet: WebKit's downloads are not handed over, so a download does nothing there.
- **Qt.** Qt WebEngine saves the download into a folder of the program's own (under the temporary directory) as it
  comes, and hands it to `onDownload`; `save()` opens the save dialog and puts the file where the person chose once it
  is all in. The PDF viewer's own download button is one of them. A sandbox without "allow-downloads" refuses it.
- **The JavaFX desktop, the Roku and the Apple TV.** No engine shows a page (`Platform.webViews()` is false), so there is
  nothing to download. JavaFX's web view runs only an embed's guest (`Embed`), not a WebView's page; it has no
  download event, so a desktop page engine would have to find a download from the answer itself.

Limits on Android:

- A Blob is at most 256 MB (`PageBlob.limit`), as the whole of it is held in the page while it is read; a larger one
  is refused and logged. Only the page's own frame: a Blob made by a frame inside the page is saved by name only if
  the page can fetch it.
- A Blob's `download` name, and its address kept for a minute after the page revokes it (a page often revokes at once
  after its click), come from a script each document is given at its start (with the one for `parent.postMessage`,
  through androidx.webkit). Where that cannot run (no androidx.webkit, a web view before Chromium 87) a Blob is named
  from its type (`download.txt`) and one revoked at once is not saved.
- A form POSTed and answered with an attachment is fetched again by DownloadManager with a GET, as Android's web view
  never hands over the request's method or body; the server answers that GET as it does, which may not be the file.
- DownloadManager fetches the address again, outside the page: a download that needs more than the cookies, the
  User-Agent and the Referer (a header the page's script sets, a one-time address already spent) fails there.

`demo=webview&src=<url>` shows a page; add `download=hook` to log each download (`webview download WebDownload(…)`)
and save it, or `download=keep` to log it and save nothing.

## PdfView (`everyui.media.PdfView`)

A PDF drawn by the platform's own renderer and laid out by EveryUI, the same on every platform: its pages one under
another on a grey ground, scrolled by the wheel, a finger or the keys (the arrows, Page Up and Down, Space, Home, End),
zoomed by Ctrl or Command and the wheel, a pinch, or Ctrl + and -, and a bar along its top (`toolbar`, on by default)
with the page before and after, "2 of 5", the zoom and the two fits. Only the pages near the view are drawn, each at
the screen's pixels for its zoom, drawn again once a zoom or a scroll rests (`PdfView.settle`, 0.12 s), and let go
once they are two views away.

```scala
val pdf = new PdfView
pdf.source @= Some(PdfSource.Bytes(bytes))       // or PdfSource.File(path), PdfSource.Url("/docs/guide.pdf")
pdf.name @= "guide.pdf"                          // what a save suggests
pdf.fit @= PdfFit.Page                           // a whole page in the view (PdfFit.Width by default)
pdf.pageCount.attach(n => total.content @= n.toString)
pdf.page @= 3                                    // go to the fourth page; it says the page at the top as it scrolls
pdf.zoom @= 1.5                                  // 150%, as a browser's; fit becomes PdfFit.Zoom
pdf.problem.attach(_.foreach(p => log(p.words)))
```

- `pageCount` (0 until it is open), `page` (from 0: the page at the top of the view; set it to go there), `zoom` (1 is a
  page's own size, a point a 72nd of an inch drawn as a 96th of a unit's inch, as a browser's 100%; it follows a fit
  while one is chosen), `fit` (`Width`, `Page`, `Zoom`), `selection` (the words selected, as a copy puts them).
- `next()`, `previous()`, `zoomIn()`, `zoomOut()` (a quarter at a time, from a quarter to eight times), `selectAll()`,
  `copy()` (Ctrl or Command C too), `save()` (the platform's save, `Files.save`), `openElsewhere()` (the PDF in the app
  the platform opens PDFs in, from `Files.source`: a browser's tab on the web, the desktop's PDF reader).
- **Scrolling.** The wheel scrolls the pages wherever the view is, with nothing round it: on the web too, where the
  pages' pinch handling had kept the wheel from reaching the view (before 0.1.87 a bare PdfView in a browser did not
  scroll at all). A click or a press on the pages gives it the focus, as a list's does, so its keys work without the
  app focusing it. Where a scroll shows a bar (`ScrollBar.drawn`: the desktop, and the web but for a touch screen
  alone) it draws a rail's thin bar (`ScrollBar`, above) down its right side, sized to the view against the pages, and
  along its foot while a zoom makes the pages wider than the view. Dragging a bar scrolls there, the page said ("3 of
  5") following; a press on the track either side pages by the view's height (or width). `scrollbars @= false` turns
  them off, as a ScrollContainer's `bar` does.
- **Selecting.** A drag across the words selects them, in the reading order the renderer gives (across pages), drawn as
  a blue wash over them; a finger's drag scrolls instead. Where the renderer reads no words, nothing is selected.
- **Where it does not show.** `problem` says why: `PdfProblem.Damaged` (no renderer opens it), `Encrypted` (locked by a
  password, which the view does not ask for), `Unreadable` (the file or the address could not be read) or `NoRenderer`
  (nothing here draws PDFs). The view says it in the person's language (`pdf.*` in `Words`, every shipped language) and
  offers to open the PDF in another app and to save it, where the platform can and the bytes were read.

Per platform:

| | Renders with | Words (selection) | Open elsewhere | Save |
|---|---|---|---|---|
| Web | pdf.js 6.5.438, bundled in everyui-web (`everyui-pdfjs/<version>/`, copied out beside the page by `everyuiWebGuests`) and loaded as an ES module the first time a PDF is opened (`PdfJs`, `<script type="module">`), so a page that shows none loads none of it; its worker, CMaps, standard fonts' data and image decoders read from beside it as a document needs them | pdf.js's text content (its text layer's), each run split at its spaces | a tab of its own | the browser's |
| Qt | Qt PDF (`QPdfDocument`, PDFium), with everyui-qt-media; a page drawn on Qt PDF's own threads into the layer's pictures, shown by a picture node (raster) or as the item's texture (quick) | `QPdfDocument`'s text and each word's bounds | the desktop's app (`openUrl`) | the save dialog |
| JavaFX desktop | Apache PDFBox 3.0.8 (pure Java, Apache-2.0: no native library in an app's distribution), on a thread of the document's own | PDFBox's text stripper, each letter's place | the desktop's app | the save dialog |
| Android | the system's `PdfRenderer`, a page a bitmap | none: PdfRenderer reads no words before Android 15 (API 35), and since then only as runs of text with their lines' boxes (`PdfPageTextContent`), not each word's, so a PdfView offers no selection there | none (no content provider of the app's own) | the document creator |
| Apple TV | PDFKit, which the tvOS SDK has, weakly linked (`swift/runtime/PdfRuntime.swift`): a tvOS without it shows `NoRenderer` | PDFKit's text and each word's selection bounds | none | none |
| Roku | none: `NoRenderer`, "PDFs can't be shown here." | none | none | none |

On Qt the PDFs come with **everyui-qt-media** (with the players; `QtPdfDocs`, found by name as the players are),
over Qt PDF (`Qt6Pdf`, its development package `qt6-pdf-dev` on Ubuntu, part of `qt6-webengine` on Arch), which a build
needs and a machine may lack: the PDFs are a library of their own, `libeveryui_qt_pdf.so`, loaded by name the first
time a PdfView is given a source (on Scala Native built as the app links, `everyuiQtPdfLibrary`, and embedded in the
binary as the web guests' library is; on the JVM beside `libeveryui_qt_media.so`). Neither the binary nor the media
library links Qt PDF (the build reads their ELF `NEEDED` entries and fails where one does: `QtNeeded`), so on a machine
without Qt PDF the players load and play, and a PdfView says `NoRenderer` (the log says the library did not load). A
build without everyui-qt-media says `NoRenderer` too. A bundle carries Qt PDF (`qtpdf`, an extension module of its own, fetched with the
media modules) and its licences; the JVM edition's libraries are built against it in the floor's container.

`demo=pdf` shows the sample PDF (`everyui.app.SamplePdf`: three pages of a coloured square and two lines of words, made
for the checks; `SamplePdf.pages(n)` as many pages as asked), with `file=damaged`, `fit=page`, `zoom=`, `page=`,
`select=1`, `pages=<n>`, `unfocused=1` and `src=`, logging what it does. The checks: QtPdfSpec (both Qt editions, both
renderers), the desktop's PdfViewSpec, webcheck's PdfCheck (a headless Chrome, on `sbt pdfPage/pdfBundle`'s page: the
demo linked by sbt with pdf.js beside it) and checks' PdfAndroidCheck (an emulator); each finds the page count, a
page's pixels, a zoom, a page gone to, a damaged file's words and, where the renderer reads them, the selection.
PdfCheck also scrolls five pages by the wheel, the keys (after a click) and a finger, and the desktop's
PdfScrollBarSpec checks the scroll bars.

## Monaco (everyui-monaco)

`"com.outr" %% "everyui-monaco" % "0.1.0"` (Scala.js) is Monaco, VS Code's editor, as components: a port of
flutter_monaco_editor with the same API in Scala. It brings Monaco 0.57.0's files as resources under
`everyui-monaco/0.57.0/`: fetched from npm with their integrity checked by the build, never committed.

```scala
import everyui.monaco.*
import everyui.monaco.Monaco.uiThread    // runs what follows a call where it completed, on the UI thread

val code = MonacoController(initialValue = source, language = "scala",
  options = MonacoEditorOptions(fontSize = Some(14.0), minimap = Some(MonacoMinimapOptions(enabled = Some(false)))))
val editor = new MonacoEditor(code)
editor.exit @= Some(fileTree)
code.onDidChangeContent.attach(text => changed(text))           // the user's edits; the text is kept here edit by edit
code.ready.foreach(_ => code.revealAndHighlight(MonacoRange(40, 1, 44, 1), lines = true))
code.setModelMarkers(List(MonacoMarker(MonacoRange(3, 5, 3, 9), MonacoMarkerSeverity.Error, "not found: value x")))
MonacoEditor.saveCommand(keymap) { write(code.value()); code.markSaved() }   // Primary+S, even inside the editor
MonacoThemes.followPalette()                                    // the app's palette, and follows Theme.palette
MonacoLanguages.registerDefinitionProvider("scala", MonacoDefinitionProvider(p => lookUp(p.value, p.position)))
```

A provider's request the app does not answer in 8 seconds, or answers with an error, is answered as nothing (no
hover, no suggestions, no signature help, no definition, no references, no symbols) with a warning in the page's
console (`[monacoBridge] language.hover.request timed out after 8000ms; answered with nothing`), never an error
thrown into the page. `node tools/monaco-bridge-check.js` checks every provider's timeout and error without a browser.

**Completion as an IDE's (0.1.86).** A `MonacoCompletionItem` carries what a language server gives:

```scala
MonacoCompletionItem("Future", MonacoCompletionKind.Class, "Future",
  additionalTextEdits = List(MonacoTextEdit.insert(MonacoPosition(3, 1), "import scala.concurrent.Future\n")),
  labelDetail = Some("[T]"), labelDescription = Some("scala.concurrent"),   // right after the name; at the right edge
  tags = List(MonacoCompletionItemTag.Deprecated),                         // struck through
  insertRange = Some(MonacoRange(5, 3, 5, 6)),                              // Enter inserts over this
  replaceRange = Some(MonacoRange(5, 3, 5, 12)),                            // Tab replaces this
  command = Some(MonacoCommand.triggerParameterHints),                      // run once it is accepted
  data = Some(lspItemJson))                                                 // the app's own, given back to resolve
```

- `additionalTextEdits` are made as the item is accepted, in the same undo step as the item (an auto-import).
- `range` gives one range; `insertRange` and `replaceRange` give both (LSP's `InsertReplaceEdit`), and one given alone
  takes the other from the default. **Changed in 0.1.86:** an item with none no longer replaces only the word up to
  the caret: Enter inserts over the word up to the caret and Tab replaces the whole word at it (Monaco's
  `{insert, replace}`), as VS Code's does. An item that relied on the old default for Tab gives `range` now.
- `labelDetail` and `labelDescription` make Monaco's label object; the label alone is as before.
- `command` is a `MonacoCommand(id, title, arguments)`: one of Monaco's own (`MonacoCommand.triggerParameterHints`,
  `triggerSuggest`, any `editor.action.*`) or one of the app's, registered with
  `MonacoLanguages.registerCommand(id)(args => ...)` (global, in every editor now and later, its arguments as JSON).
- `MonacoCompletionProvider.resolving(triggers*)(provide)((item, token) => ...)` (or overriding
  `resolveCompletionItem`) fills an item in as the selection lands on it, as Metals gives documentation only on
  `completionItem/resolve`: it is handed the item as it was given, `data` untouched, and answers it filled in
  (`documentation`, `detail`, `additionalTextEdits`, `command`, `tags`; the label, range and text stay as first
  shown). A provider without it is never asked.
- Every request carries Monaco's cancellation: `params.token` (`MonacoCancellationToken`, on completion, hover,
  signature help, definition, references and symbols, and the resolve's second argument) is cancelled as Monaco stops
  waiting (the user typed on, the list closed), on every platform: `token.onCancel { lsp.cancel(id) }`,
  `token.isCancellationRequested`. Monaco is answered with nothing at once; what the app answers later is let go of.
- A parameter's label can be where it is in its signature's label: `MonacoParameterInformation.at(start, end, docs)`,
  so an overload whose parameter's text is in the label twice lights the right one.
- `MonacoEditorOptions.wordBasedSuggestions` is a `MonacoWordBasedSuggestions` (`Off`, `CurrentDocument`,
  `MatchingDocuments`, `AllDocuments`), as Monaco 0.57 takes it (**changed in 0.1.86** from a `Boolean`, which Monaco
  no longer read). `wordBasedSuggestionsByLanguage = Some(Map("scala" -> MonacoWordBasedSuggestions.Off))` sets it per
  language over that editor-wide default, set again as the editor shows another model or its model changes language.

**An IDE's edits (0.1.86).** Code actions, rename, formatting and the other jumps are providers as the rest are, and
their edits across files are made by EveryUI, file by file, wherever each file is:

```scala
MonacoLanguages.registerCodeActionProvider("scala", MonacoCodeActionProvider.resolving(MonacoCodeActionKind.QuickFix) { p =>
  // p.range, p.markers (the diagnostics there, as MonacoMarker), p.trigger (Invoke or Auto), p.only, p.token
  lsp.codeActions(p).map(_.map(a => MonacoCodeAction(a.title, Some(MonacoCodeActionKind.QuickFix), isPreferred = a.preferred,
    edit = None, command = None, diagnostics = p.markers, disabled = None, data = Some(a.json))))
} { (action, token) => lsp.resolve(action.data).map(edit => action.copy(edit = Some(edit))) })

MonacoLanguages.registerRenameProvider("scala", MonacoRenameProvider.preparing { p =>
  lsp.prepareRename(p).map(_.toRight("Cannot rename this").map(r => MonacoRenameLocation(r.range, r.placeholder)))
} { p => lsp.rename(p.uri, p.position, p.newName) })        // Future[Option[MonacoWorkspaceEdit]]

MonacoLanguages.registerDocumentFormattingEditProvider("scala", MonacoFormattingProvider(p =>
  lsp.format(p.uri, p.tabSize, p.insertSpaces)))           // List[MonacoTextEdit]; p.range on the range one
MonacoLanguages.registerDocumentRangeFormattingEditProvider("scala", MonacoFormattingProvider(p => lsp.format(p)))
MonacoLanguages.registerImplementationProvider("scala", MonacoLocationProvider(p => lsp.implementation(p)))
MonacoLanguages.registerTypeDefinitionProvider("scala", MonacoLocationProvider(p => lsp.typeDefinition(p)))
MonacoLanguages.registerDeclarationProvider("scala", MonacoLocationProvider(p => lsp.declaration(p)))

MonacoWorkspace.registerFileEditor((uri, edits) => files.write(uri, edits))   // Future[Boolean]: a file no editor holds
MonacoWorkspace.applyWorkspaceEdit(edit).foreach(r => if (!r.applied) warn(r.failed))   // MonacoWorkspaceEditResult
```

- A `MonacoCodeAction` is `title`, `kind` (`MonacoCodeActionKind.QuickFix`, `Refactor`, `RefactorExtract`,
  `RefactorInline`, `RefactorRewrite`, `Source`, `SourceOrganizeImports`, `SourceFixAll`, or any LSP kind string),
  `isPreferred` (the one `editor.action.autoFix` applies), `edit` (a `MonacoWorkspaceEdit`), `command` (a
  `MonacoCommand`), `diagnostics`, `disabled` (shown greyed with the reason) and `data` (the app's own, given back).
  The provider's kinds (`MonacoCodeActionProvider(kinds*)`) are Monaco's `providedCodeActionKinds`.
- An action chosen without its edit is resolved first (`resolveCodeAction`, given the action as it was given); one
  that has it is not. Its edit is then made, and then its command: one the app registered
  (`MonacoLanguages.registerCommand`) runs in the app, one of Monaco's in the editor. A file that could not take the
  edit is left as it was and the command is not run.
- Alt+Enter opens the quick fixes at the caret (Monaco's Ctrl+. still does); on a touch screen a tap on the lightbulb
  opens its menu.
- Rename: `preparing` answers `Right(MonacoRenameLocation(range, text))` (the symbol, its text the box's placeholder)
  or `Left(reason)`, which Monaco shows instead of the box; `MonacoRenameProvider(f)` alone never refuses. The edit the
  provider answers is made (Monaco itself is given nothing to make); a file that could not take it is named in
  Monaco's message, the others made. Once Monaco stops waiting (the box closed), what the app answers is not made.
- Formatting answers `MonacoTextEdit`s against the text as given: `p.tabSize`, `p.insertSpaces`, and on the range
  provider `p.range`. Shift+Alt+F, Format Selection, `controller.formatDocument()`.
- Implementation, type definition and declaration answer `MonacoLocation`s; one in a file the editor does not show
  goes through `onOpenLocation` / the opener and the model resolver as go to definition does.
- A `MonacoWorkspaceEdit(changes: Map[uri, List[MonacoTextEdit]])` (or `MonacoWorkspaceEdit.of(uri -> edits, ...)`)
  is made file by file: a `MonacoModels` model's edits as one undo step in every editor showing it (or on its text
  when none does yet), a model of the app's in a Monaco (`createModel`, an editor's own) there, as one undo step,
  anything else through the file editor (one at a time; registering another replaces it). Each file's edits are made
  all or none: a range outside its text, or two that overlap, leaves it as it was and in `failed`. The edits are heard
  as the user's (`onDidChangeContent`, `dirty`). `MonacoWorkspaceEditResult(changed, failed)`, `applied` when none
  failed. The same file-by-file rule makes a code action's and a rename's edits.

`MonacoDiffEditor` / `MonacoDiffController` are the diff editor. `changes` (and `onDidUpdateDiff`) are its changed regions as
`MonacoLineChange`s, with their character changes; `checks` puts checkboxes in the modified gutter, a change's or a
line's, ticked as the app says, and `onGutterClick` hears a click on one with the change it belongs to;
`revertChange` and `acceptChange` put one side's lines of a change over the other's as one edit that can be undone:

```scala
val diff = MonacoDiffController(head, working, "scala")
diff.changes.attach(cs => diff.checks @= MonacoDiffCheck.forChanges(cs, c => !skipped(c), lines = true))
diff.onGutterClick.attach(click => click.change.foreach(toggle))
diff.revertChange(diff.changes().head)                          // roll one change back
```

What a tick means (a partial commit, say) is the app's.

Go to definition and a peek into another file need the app: `MonacoLanguages.registerModelResolver(uri => ...)` gives
Monaco a file's text and language when it needs its model (the peek's lines), and
`MonacoLanguages.registerEditorOpener((uri, range) => ...)` or the editor's `controller.onOpenLocation` opens the file
the app's way (its tab, `switchToModel`, the range revealed); with neither, Monaco stays where it is. A jump within
the file the editor shows is made by the bridge itself, and neither is asked (unless that jump fails). Every call answers as a `Future`; themes and
providers are global and reach every editor, including ones made later.

**Over a picture.** `MonacoThemes.followPalette(clear = true)` (or `MonacoTheme.transparent()`, with
`new MonacoEditor(controller, transparent = true)`) clears the editor's own ground: its background, the gutter, the
minimap and the overview ruler, in the editor and in both sides of the diff editor, so the picture shows behind the
code. What floats over the code stays solid, so no text ever shows through it: the hover, suggest, parameter hints,
find, the context menu and action list, the quick input, the sticky scroll (`followPalette` in the palette's
`surface`, the rest in its `raised`; `transparent()` in its base's own colours), a problem's peek and the peek view.
The diff editor's "hidden lines" bands stay clear, as nothing lies under them.

**Why the cursor moved.** `onDidChangeCursor` and `onDidChangeSelection` say what moved the cursor and why, beside
`onDidChangeCursorPosition` and `onDidChangeCursorSelection` (which still say only where): a `MonacoCursorChange` is
the position, the other cursors' (`secondaryPositions`), Monaco's `source` and its `reason` (`MonacoCursorReason`,
Monaco's `CursorChangeReason`); a `MonacoSelectionChange` the same of the selections. What Monaco says of each move:

| Move | `source` | `reason` |
|---|---|---|
| A click | `"mouse"` | `Explicit` |
| An arrow, Home, End, select all | `"keyboard"` | `Explicit` |
| Typing | `"keyboard"` | `NotSet` |
| A command's edit (Backspace) | its id (`"deleteLeft"`) | `NotSet` |
| Go to definition, Ctrl+Click, F12, a usage opened from a peek, within the file | `"code.jump"` | `NotSet` |
| The app's `setPosition`, `setSelection` | `"api"` | `NotSet` |
| Undo, redo | `"modelChange"` | `Undo`, `Redo` |
| The app's `setValue`, `executeEdits`; another editor's edit on a shared model, or one relayed into this copy | `"modelChange"` | `RecoverFromMarkers` |

`byUser` is true for the person's own moves (not `"api"`, nor a recovery or a flush), and `isJump` for a jump. A
jump within the file the editor shows (the model Monaco itself finds for the location's uri, however the uri is
written: an `@`, a space, a `%`, a `#`, a drive letter) is made by the bridge at once, the place selected and in the
middle as Monaco's code editor service would, under VS Code's name for it, `"code.jump"`; the editor opener
(`registerEditorOpener`, `onOpenLocation`) is asked only of another file, or should that jump fail, so a jump is
never dropped. On the
desktop and Android an edit made in another editor on a shared model is copied into this editor's own Monaco, and
moves its cursor as a recovery, never as the user's. A Ctrl+Click puts the cursor where it was clicked (`"mouse"`)
before it jumps, so the place to come back to is where the cursor was before the jump:

```scala
var here: Option[MonacoPosition] = None
code.onDidChangeCursor.attach { c =>
  if (c.isJump) here.foreach(p => history.push(file -> p))   // Navigate Back (the mouse's back button) comes back here
  here = Some(c.position)
}
```

**Shared models (an editor per tab, split views).** `MonacoModels` holds the documents by uri, as VS Code does: open a
file once and any number of editors show it, editing one text with one undo history and one dirty state, each editor
with its own cursor, selection, scroll and folding:

```scala
val main = MonacoModels.open("file:///src/Main.scala", source, "scala")   // open again: the same model, as it is
val left = MonacoEditor.of(main)                                          // or new MonacoEditor(MonacoController.forModel(main))
val right = MonacoEditor.of(main)                                         // a second view of the same document
main.dirty.attach(d => tab.marker @= (if (d) Some(dot) else None))       // also main.value, saved, onDidChangeContent
MonacoEditor.saveCommand(keymap) { write(main.value()); main.markSaved() }
main.setMarkers(compilerErrors, owner = "scalac")                         // on every editor showing it, now or later
left.controller.switchToModel(other.uri)                                  // and back: its cursor and scroll as they were
MonacoModels.close(main.uri)                                              // once its tabs have closed
```

`MonacoModels.get(uri)`, `dirty(uri)`, `all` (a `Val` of the open models by uri) and `onDidDispose` are there too, and a
model has `value`, `language`, `saved`, `dirty`, `onDidChangeContent` (the user's edits, from any editor),
`onDidChangeModelContent` (every edit), `setValue`, `setLanguage`, `markSaved`, `setMarkers` and `clearMarkers`. A
controller showing one says so (`shownModel`), and its `dirty`, `saved` and `markSaved` are the model's. A model lives
while the app holds it (from `open` to `close`) or any editor shows it: closed while one still does, it goes once the
last editor on it switches away or goes. Each editor keeps its own view of every model it has shown, whether shared or
made by `createModel`, and has it back as it shows that model again. `controller.disposeMonacoModel(uri)` on a shared
model is `MonacoModels.close(uri)`.

On the web every editor is one more editor in the page's one Monaco, on the one model: Monaco's code loads once
however many editors there are. On the desktop and Android each editor is a web view with a Monaco of its own (web
views share no objects), so each holds a copy of the model and an edit made in one is made in the others through the
app: the text, `dirty` and the markers are shared there too, but each copy keeps its own undo history, which holds
every edit whoever made it. Undo in one editor undoes the last edit in it, the other editor's included, and the others
follow; a redo after an undo made in another editor is not there, and Monaco's typing steps can differ from copy to copy.

**Serving it (web).** Copy the jar's `everyui-monaco/` directory next to the page (the gallery's `galleryBundle` task
in this build does it; `Monaco.site` points elsewhere, a CDN say). The bridge loads its own scripts with `<script src>`
and its styles with `<link>`: nothing inline. Monaco starts its workers from blobs, so a Content-Security-Policy needs:

```
script-src 'self'; worker-src 'self' blob:; style-src 'self' 'unsafe-inline'; font-src 'self' data:
```

(`'unsafe-inline'` for styles because Monaco sets style attributes itself.) Monaco runs under require.js, an AMD loader,
which defines the page's global `define` and `require`: a UMD library loaded after it registers itself as an AMD module
instead of a global. Link the bundle as `ModuleKind.NoModule` (as above), and load such libraries before the first
editor is made.

**On the Qt backend** (Linux, Scala Native) the artifact is `everyui-monaco-qt`, which brings everyui-qt-web: see
"Embeds on Qt" in the Qt section.

**Android and the desktop.** Depend on the platform's own artifact beside its backend:
`"com.outr" %% "everyui-monaco-desktop" % everyuiVersion.value` or `"com.outr" %% "everyui-monaco-android" %
everyuiVersion.value`. Each is compiled against its backend and carries Monaco's files.
- **Desktop**: the files are read from the classpath, so nothing is copied. The app adds JavaFX's web view to its
  JavaFX, as `EveryUILibraries.javafx("base", "graphics", "controls", "media", "web")`. Without it the editor shows
  its text read-only.
- **Android**: the files go into the APK's assets. sbt-everyui's `everyuiEmbedAssets` takes them out of the jar into a
  directory whose contents are copied into the assets as they are, beside the fonts:
  `IO.copyDirectory(everyuiEmbedAssets.value, assets)`. The page loads from those assets inside the app, so the
  manifest needs nothing beyond `INTERNET`, which any app with a server has. Turn on cleartext only for a dev server
  over plain http.

## Terminal (everyui-terminal)

`"com.outr" %% "everyui-terminal" % "0.1.0"` (Scala.js) is a terminal as a component: xterm.js 6.0.0 with its
fit and web-links addons, over an `Embed` as Monaco is. It knows nothing of where the bytes come from: the app writes a
program's output in and sends what it gives out on, over whatever carries them (a socket to a pty on another machine,
say). xterm.js's files come as resources under `everyui-terminal/6.0.0/`, fetched from npm with their integrity checked
by the build, never committed. It needs nothing beyond everyui-web.

```scala
import everyui.terminal.*

val term = new Terminal(TerminalOptions(fontSize = 14.0, scrollback = 10000))
term.size.width := panel.size.width()
term.size.height := panel.size.height()
term.onInput.attach(data => socket.send(data))              // keys and pastes as a terminal sends them: Ctrl+C is \u0003
term.onResize.attach(s => socket.resize(s.cols, s.rows))   // the pty's window size, each time the grid changes
socket.onBytes(bytes => term.writeBytes(bytes))            // UTF-8, split anywhere; term.write(text) for text
term.title.attach(t => tab.label @= t)                     // what the program set
term.fontSize @= 15.0                                      // and term.theme, which follows Theme.palette until set
Terminal.keep(Chord("T", primary = true, shift = true))    // an app chord that still runs inside the terminal
```

It lays its grid out to its box (`dimensions`, `onResize`), keeps `scrollback` lines for the wheel or a finger, and
takes its colours from the palette (`TerminalTheme.of`: the text on the surface, the cursor in the accent, ANSI colours
for a dark or light ground). `selection` is the selected text; `copy()`, `paste(text)`, `selectAll()`, `clear()`,
`reset()`, `scrollToBottom()` and `scrollLines(n)` are there for a menu; `onBell`, `onLink` (a clicked address, opened
in the browser too while `openLinks`) and `onBinary` (old mouse reports) are heard. `scrolledBack` (a `Var[Int]`, the
terminal's to set) is how many lines the view is scrolled back from the newest: 0 while it follows the output, so a
"back to the bottom" button can show only while it is not 0. It is said once a frame where it changed, and output
streaming in at the bottom says nothing. A clicked address is read from the engine's buffer at the cell clicked as it
is then, not from what was painted there. `read(f)` gives the text the engine holds (the scrollback's lines, then the
screen's), once what was written before it is parsed.

Write a program's output in the order the pty gave it. A shell that redraws its line as it is typed (fish with its
autosuggestions) moves the cursor relatively, a few columns back from where it is, in reads a millisecond apart; two of
them swapped on their way (a relay that hands each read to a task of its own) leave the line wrong on the screen and in
the buffer alike (`eecho https://txample.com` for `echo https://example.com`).

`scrollback` is 1000 lines unless `TerminalOptions` says otherwise (each line kept costs the engine its cells: about 7
MB for 5000), and `term.scrollback` (a `Var[Int]`) changes it as it runs. A terminal is made the first time it is on
the screen; until then what is written to it waits, only its last `Terminal.waitingMost` characters (512 KB) kept, cut
at the start of a line, and it says how much it let go in a dim line of its own as it is first drawn
(`Terminal.dropped`, words an app may change). It waits for the screen without looking again and again, as a Monaco
editor waits for it too.

**A history replayed.** Where the terminal joins a shell that was already running (what it printed meanwhile, kept for
a view attaching late, or the screen drawn afresh after a reconnect), write that history with `term.replay(text)`, not
`write`. It draws the same, but the terminal answers none of the queries in it: a program's device attributes
(`ESC [ c`), its colour queries (`ESC ] 11 ; ?`), the cursor's place (`ESC [ 6 n`) and the rest were asked long ago,
and a reply now reaches the program as typed input (fish at its prompt shows them as typed text). What is typed or
pasted while it is drawn still goes, and a query written after it (`write`) is answered at once. It works the same on
the web, the desktop, Android and Qt, and before the terminal is made too.

```scala
case TerminalIs(id, history) => term.reset(); term.replay(history)   // then term.write(...) as the shell's output comes
```

**Keys.** While it has the focus every key is the program's, Tab, Escape and the arrows included, so no key of its own
takes the focus out. The app's shortcuts still run inside it exactly where they do inside a Monaco editor: a command
with `inEmbeds`, a chord left to terminals (`Terminal.keep`, which is `Keymap.embed("terminal", ...)`), a double-tap
of a modifier, and a remote's Back (to `exit`); those keys never reach the program. Copy is Ctrl+Shift+C (Cmd+C on a
Mac), through the platform's clipboard; paste is Ctrl+Shift+V (Cmd+V), the engine's own paste, bracketed where the
program asked for it.

**Its menu.** A right-click in it (a finger held, where the web engine takes that for one) opens EveryUI's own `Menu`
at the pointer, the same on the web, the desktop, Android and Qt (the engine's own never shows): Copy (the selection,
out of use without one), Paste (the clipboard's words, where they can be read), Select all and Clear. Its entries are
an `Actions` seam: `Terminal.menuActions` for every terminal, `term.menuActions` for one (following the app's until
set). `term.onSecondary` hears each such click first, with its point (the terminal's own coordinates) and the
selection then, for an app that opens a menu of its own; with no entries left no menu opens. `term.pasted` is a
field's paste hook (`PasteAction`): set, it hears the menu's Paste and the keys' alike before anything is sent.
A selection stays as the terminal's rows change and its columns do not (xterm.js lets it go): on Android the soft
keyboard goes as the menu takes the focus and comes back with it, which took a Select all away (0.1.80; `tools/check.sh
--android` holds a finger on the demo's terminal and goes through all four entries).

```scala
Terminal.menuActions.add(ActionProvider("open", s => List(Action.now("open.here", "Open a shell here")(() => openHere(s)))))
term.menuActions.remove("terminal")                                // this terminal: the app's entries alone
term.onSecondary.attach(s => myMenu(s.x, s.y, s.selection))       // or a menu of the app's own (with no entries left)
term.pasted @= Some(text => if (text.contains("\n")) PasteAction.Ignore else PasteAction.Insert)
```

Any `Embed` hears a secondary click in its guest the same way (`embed.secondary`: where in the embed, and whether a
finger held it), so a Monaco editor (whose own context menu still shows unless its options turn it off) or another
guest can raise the app's menu.

**Serving it (web).** Copy the jar's `everyui-terminal/` next to the page: the sbt-everyui plugin's `everyuiWebGuests`
does it for every web guest on the classpath (Monaco too). The scripts load with `<script src>` and the styles with
`<link>`: nothing inline and nothing evaluated, so the policy needs only `script-src 'self'; style-src 'self'
'unsafe-inline'` (xterm.js sets style attributes). The scripts define their globals even where Monaco's require.js is
already in the page. The terminal is set in Roboto Mono, the page's own on the web (`fonts/`), and in the platform's
monospace face in a web view of its own.

**Android and the desktop.** As Monaco: depend on `everyui-terminal-desktop` or `everyui-terminal-android` at
`everyuiVersion.value` beside the backend. On the Qt backend, `everyui-terminal-qt` ("Embeds on Qt" in the Qt section).
- **Desktop**: the app adds javafx-web.
- **Android**: the files go into the APK's assets from `everyuiEmbedAssets`, the same task and directory as Monaco's.
Where no web engine runs (Roku, tvOS, a desktop without javafx-web) a line saying so shows in its place.
`terminal/demo` is its demo (`sbt terminalDemo/demoBundle`, `terminalDesktop/run`, `terminalAndroid/packageApk`).

## Logs (`everyui.log`)

A log as a terminal shows it, natively on every backend: `LogView` draws lines in their ANSI colours and styles, in
Roboto Mono, the newest at the bottom, from a few to tens of thousands of them (a `VirtualList` over the lines, which
makes only the rows in view). `LogPanel` is the same view with a toolbar: search, filter, level chips, wrap, follow
and clear. It is not a terminal (that is everyui-terminal): nothing is typed into it, and it runs where no web engine
does.

```scala
import everyui.log.*

val log = new LogView(LogOptions(maxLines = 50000, wrap = false, lineNumbers = true))
log.append(chunk)                          // a stream's pieces: a line shows once its newline comes
log.appendLine("done", at = System.currentTimeMillis(), level = Some(LogLevel.Info), source = "loader")
log.append(event)                          // a server's LogEvent: in seq order, each seq shown once
log.filter @= LogFilter(text = "timeout", levels = Set(LogLevel.Warn, LogLevel.Error))
log.search @= "socket"                     // log.searchCase, log.searchRegex; log.nextMatch(), log.previousMatch()
log.level @= (line => if (line.startsWith("!!")) Some(LogLevel.Error) else LogClassifier.classify(line))
log.matches(); log.matchIndex()            // "3 of 41": the count, and the match it is on
log.hidden()                               // lines the filter hides
log.clear()

val panel = new LogPanel(log)              // or the bare view
panel.size.width := screen.size.width()
panel.size.height := screen.size.height()
```

**What it reads** (`AnsiParser`, plain Scala, the Roku's too): SGR reset, bold, dim, italic, underline, strikethrough,
reverse and conceal and their undoing; the sixteen colours and their bright forms; xterm's 256 (`38;5;n`, `48;5;n`)
and colours of their own (`38;2;r;g;b`, and the `:` forms); the default colours (39, 49). The style carries on from
line to line as a terminal's does. Everything else is dropped: cursor moves and the other CSI sequences (private
markers among them), OSC ended by BEL or ST (an OSC 8 hyperlink becomes a link where the platform draws links), DCS,
charset designations, the control characters. A `\r` with more after it starts the line again, so a progress bar
drawn over itself shows its last state; tabs are set out to every eighth column. A line is read once its newline has
come, so an escape cut between two pieces of a stream is whole by then, and a line that never ends is cut at 65,536
characters. `AnsiParser.strip(text)` is a line's words alone.

**Colours.** `theme` follows `Theme.palette` (`LogTheme.of`): the words in the palette's text on its surface, the
sixteen tuned for a dark or a light ground, and any colour a program names (the 256 and its own too) taken towards the
text until it reads (4.5:1) — black on a dark ground, yellow on a light one. `LogTheme.of(palette, raw = true)` draws
xterm's colours as they are. Reverse, dim and conceal are drawn as a terminal draws them; a run's ground is a box
behind its columns.

**Lines.** `maxLines` (50,000; 5,000 on a Roku) is a ring: the oldest goes as a line comes. `lineNumbers`, `timestamps`
(where the app or the event gives a time) and `sources` fill a gutter; `wrap` wraps at the columns that fit (each line
as tall as the rows it takes), and without it long lines scroll sideways with the arrows, a sideways wheel or a finger.
What comes in is read a stretch a turn (8 ms; 25 on a Roku), so a backlog of thousands never holds the screen up;
`settle()` reads it all at once. Lines are chosen as a list's rows are, and Ctrl or Command+C copies their words,
without escapes (`selectedText`, `copySelected()`); the context menu copies the line under it, the lines chosen, or
chooses them all (`menuFor`).

**Following.** While the newest line is in view it stays there as lines arrive (`following`); scrolled up, a reader
keeps their place (the oldest going from above does not move it) and "Jump to latest" (with how many have come) takes
them back down, as reaching the bottom does.

**Search.** Matches are marked in the lines in view, the one it is on the strongest, and counted through every line
shown (`matches`, `matchIndex`, `searching` while it counts), a stretch a turn, so typing never waits on a long log.
Words in any case by default (`searchCase`), or a regular expression (`searchRegex`; one that does not compile is
`broken`). The words searched are the lines' own, escapes taken out. The first match from the top of the view on is
the one it is on; next and previous go round, scrolling the match into view (across too). In `LogPanel`, Enter and
Shift+Enter, F3 and Shift+F3 and the arrows beside the count.

**Filter and levels.** `filter` shows the lines holding some words (or a regular expression, in any case unless
`caseSensitive`) and of some `levels`; markers always show. A line's level is read by `level`, `LogClassifier.classify`
unless the app gives its own: the first word near the start of a line that names one, in capitals anywhere (scribe's
`2026.10.07 12:00:00 [main] INFO dw.Loader:87 - …` and its two-line layout, logback's, java.util.logging's `SEVERE:`)
or marked in any case (`[error]`, `error:`, `level=warn`, `"level":"warn"`), and logcat's letters (`E/Tag(…)`, and
the threadtime layout). With `continuations` (on by default) a line naming none takes the level of the one before it,
so a stack trace follows its error through a level filter. An event's level is its own.

**A server's log.** `LogEvent(seq, at, level, text, source)` is a line as a server sends it: plain fields (the level by
name, "" for none), so every backend reads it the same; its codecs are `LogWire`'s (`import everyui.log.LogWire.given`).
`LogFeed.connect(view, url, channel)` streams one into a view over a durable socket and returns the client to close:

```scala
val client = LogFeed.connect(panel.view, "wss://example.com/logs", "pipeline")
```

The socket's own sequencing does the work: an event comes with its seq, and a connection that drops and resumes has
what it missed replayed from the server's log. A session the server no longer holds (the first, or after a restart)
asks for what it lacks (`LogSince` its last seq, the socket's RPC), and shows it before what arrived meanwhile. Lines
the server no longer keeps show as a marker, "… 12 lines missed"; a server that started again (a new `epoch`) is
marked, and its log shown from its first line.

The server's side is `LogBacklog` in everyui-network (JVM): the newest `capacity` events of each channel, numbered as
they are sent, and the `EventLog` of the Spice `DurableSocketServer` that carries them, so replays come from it:

```scala
import everyui.log.{LogBacklog, LogEvent, LogLevel, LogSubscriber}
import everyui.log.LogWire.given

val logs = new LogBacklog(10000)
val sockets = new DurableSocketServer[String, LogEvent, LogSubscriber](eventLog = logs,
  resolveChannel = (_, who) => Task.pure(who.channel), onRequest = (who, json) => logs.answer(who.channel, json))
sockets.broadcast("pipeline", LogEvent.of(line, Some(LogLevel.Info), source = "loader"))
```

On the wire: the client connects with `LogSubscriber(channel)` as its info; events are `LogEvent`s whose seq is the
socket's; a new session asks `LogSince(after, channel)` and is answered `LogBatch(events, first, last, epoch)`, the
events after `after` still kept, the first and last seq kept, and the log's run.

**On a Roku and an Apple TV**, which draw no styled runs in a paragraph, a line is a piece per colour, set at its
columns (the face is monospaced), so the colours show there too; links do not. The example's `demo=logs` streams a
pipeline's log into a panel (`socket=ws://host:8731/logs` streams the example server's instead), and `probe=1` times
reading, searching and filtering a few thousand lines.

## Errors, to the server (`everyui.error.Errors`, `everyui.network.RemoteLog`)

`Errors.onProblem(f)` hears every error in the app as a `Problem(where, message, stack)`:

- what nothing caught, as the platform hears it (`Platform.onUncaught`): the window's `error` and
  `unhandledrejection` on the web, a thread's uncaught exception on the desktop and Android (the handler there was
  still runs after it, so Android's crash reporting is unchanged), and a Roku's own report of a handler's throw, with
  its backtrace. `where` is `"uncaught"`. tvOS hears none yet.
- what EveryUI catches where it calls the app's code, with where it was: a pointer event's handlers
  (`"pointer Click on Button Save"`), a key's (`"key Enter down on Card Inbox"`, the click it makes included), and a
  frame's (`"a frame"`: a task, an animation). A value set by a click whose listeners or bindings throw is that
  click's.
- a rapid Task of the app's own, by `handleError(Reported(where, fallback))`. A Task that fails with nothing to hear it
  is not reported by itself: rapid has no hook for it.

Until something listens nothing is caught that was not before: an event's throw goes where it went. Once something
listens, an event that throws is told and the app goes on, as a web page does. `Errors.report(where, t)` tells one
of the app's own.

`RemoteLog` sends them to the app's server, fire and forget: a JSON POST to its endpoint with `level`, `message`, and,
where it has them, `where`, `stack`, `platform`, `route` (`Platform.path()`) and `build`, plus the app's own `fields`.
Its `headers` and `fields` are asked afresh for each line, so a token that changes is current. A send's failure is
dropped, never logged, and nothing it does while sending is sent. Its endpoint is never handed to `Network.observe`
(`Network.unobserved`). It sends no more than `perMinute` lines a minute (20). A line is sent once in `repeatMs`
(a minute) with its ids and numbers taken out (`LogThrottle.normal`: "card 812 failed" and "card 813 failed" are one
line). A message is cut to 2000 characters, a stack to 8000.

What browsers raise on the window when nothing is wrong with the app is not sent: `RemoteLog.benign`, "ResizeObserver
loop completed with undelivered notifications" (Chrome and Firefox) and "ResizeObserver loop limit exceeded" (older
Chrome), each matched against the whole message or its start, after any "Uncaught " before it, and only for what
nothing caught. Add an app's own with `new RemoteLog(..., benign = RemoteLog.benign :+ "...")`.

```scala
import everyui.network.{RemoteLog, Reported}

val log = new RemoteLog("/api/client/log",
  headers = () => session.token().map(t => "Authorization" -> ("Bearer " + t)).toList,
  fields = () => List("deviceId" -> str(deviceId)),
  build = buildSha)                                 // to read a minified stack against the source maps kept for it
  .install(warnings = true, requests = true, toasts = true) // problems; scribe warn/error; bad requests; toasts
log.info("signed in")
load(id).handleError(Reported("load " + id, Nil)).map(show).startUnit()
```

`install(warnings = true)` chains onto `everyui.scribe.forward`. `install(requests = true)` chains onto
`Network.observe`: a failed request is sent as a warning, and one that took `slowMs` (3000) or more as info. What was
there before still runs first. Keep each web build's source maps by its `build`, to decode a minified stack later.

## Collections

Long lists and trees, in packages of their own (`everyui.list`, `everyui.tree`). Each takes the focus as one component
with a cursor among its rows, so the arrows, a remote's d-pad and the pointer all move the same cursor. At either end an
arrow leaves it as the focus layer says (`exitFocus` on a container around it). A content home's rows, rails and grids
(`LazyColumn`, `LazyRail`, `VirtualGrid`, below) are the other kind: their cards take the focus themselves.

### VirtualList (`everyui.list`)

Only the rows that show exist; as it scrolls, a row leaving one end is handed the item arriving at the other. The items
are a `Var[Vector[T]]` the app keeps, each with a key: the cursor (`current`), the selection and the scroll are kept by
key as items come and go. Rows are `rowHeight` tall, or `measuredRows = true` for rows as tall as each draws itself;
then `estimate` (an item to a height) guesses those not drawn yet, `rowHeight` unless set, so the rows made first are about
the ones that show and the scroll is about as long as it will be (a chat's transcript guesses its entries by their
length: `Transcript.estimate`). On the web such rows beyond the view are made after the next frame is drawn.

```scala
import everyui.list.{Decoration, VirtualList}

val files: Var[Vector[File]] = Var(Vector.empty)
val list = VirtualList.text(files, (f: File) => f.path, (f: File) => f.name,
  decorate = f => Decoration(icon = Some(MaterialIcon.Description), badge = f.status))
list.size.width @= 320.0
list.size.height := panel.size.height()
list.activated.attach(f => open(f))               // Enter, a double click (a tap on a touch screen)
list.menu.attach(p => showMenu(p.item, p.x, p.y))  // the menu key, Shift+F10, OK held
list.scrollTo(list.indexOf(path), align = 0.5)
list.selection.keys()                              // a Var[Set[String]] of keys, the app's to read and set
```

A row of its own extends `ListRow[T]` and binds what it shows to `item` (it is handed item after item):

```scala
val list = new VirtualList[Hit](hits, _.id, _.title, rowHeight = 44.0)(() => new ListRow[Hit] {
  children += TextView.bound(item().map(_.title).getOrElse(""))
})
```

Keys: Up, Down, Page Up, Page Down, Home and End move the cursor; with Shift they extend the selection, with the primary
modifier (Ctrl, Cmd on a Mac) only the cursor moves and Primary+Space toggles its row; Primary+A picks every row; a
letter jumps to the next row whose label starts with it. Clicks pick a row, Shift+click a range, Primary+click one more.
Where a remote drives the app (`Platform.remoteNavigation`), `selection.multiple` is off: one row is chosen and it follows
the cursor.

A row whose words are there to be read (a log line, a message) marks them `selectable`: on the web and the desktop
(JavaFX and Qt) a drag across them selects them, across rows, and Ctrl or Cmd+C copies them, while a plain click still
picks the row, and a press on them starts no drag of the row (`Pointer.onText`). The rows are put in the order they read
as such a press goes down, so a selection across rows takes in only those between; `list.selectText()` selects the words
of every row drawn. What answers a click inside (a button, a chip) stays unselectable. Android and the televisions
select no text and ignore it. The secondary button chooses the row under it and fires `menu`; the browser's own menu
(Copy, Look Up) is kept away only when a handler puts a `Menu` (or any dialog) up for it, or consumes the event, so a
list with no menu for a row leaves the browser's. Shift with the secondary button always gives the browser's, and a
link's is always the browser's.

```scala
val line = new TextView { selectable @= true }     // or on a container: everything in it
```

Over a `source` (any `ListSource`, a server's pages or a log's lines) rows are `rowHeight` tall, unless the source
knows its rows' heights itself without drawing them (`sized`, with `top(index)` and `indexAt(y)`: a log's wrapped
lines). `dragAcross` reports a finger dragged across the rows, for a list whose rows scroll sideways themselves.

#### A list of cards (an inbox)

A list of cards set apart, each as tall as it draws, is a `VirtualList` with `measuredRows`: only the cards that show
are made, however many have been loaded. `gap` is the room between one row and the next, and `padding` (a container's)
the room round them all, the rows that much narrower than the list; a click in a gap picks nothing. A card that grows
or shrinks where it is (a thread unfolded into its messages, folded again) keeps its top where it is and moves
the cards after it, whether or not the cursor is on it; one scrolled past above the view moves nothing that shows, and
one below it nothing at all. `nearEnd` is told, with the count, as the rows shown come within a
screen of the end (`nearEndScreens`), once for each count: read the next page there and append it to `items`, and
what shows stays put. `replace(item)` puts a changed item in place of the one with its key and draws only its row
again (a message marked read), with `items` changed to match. A part of a row made its checkbox (`ListRow.checks`:
the sender's avatar) adds its row to the selection or takes it away with no modifier held, Shift with it the rows from
the last one chosen (`toggleRow`), and the click goes no further; a click elsewhere on a card still picks it alone, and
Shift and Primary with a click, the keys and Primary+A work as in any list.

```scala
val list = new VirtualList[Mail](mails, _.id, _.subject, rowHeight = 108.0, measuredRows = true)(() => new MailCard)
list.gap @= 8.0
list.padding @= 8.0
list.nearEnd.attach(_ => if (!loading) server.page(next).foreach(more => mails @= mails() ++ more))
server.changed.attach(m => list.replace(m))

class MailCard extends ListRow[Mail] {
  private val avatar = new Avatar(...)
  children += avatar
  checks(avatar)                                    // the avatar adds or takes away this card
  WhileHovered(this, focusShown())(() => tools())   // the hover tools, made only while wanted
  size.height := item().map(m => if (m.unfolded) 108.0 + m.thread.size * 64.0 else 108.0).getOrElse(108.0)
}
```

`WhileHovered(host)(make)` (`everyui.component`) is a part made only while it is wanted: the pointer over `host`, the
focus in the part, or what `also` says (a card's focus drawn), and always on a screen with no pointer to hover with. It
is put in `host` as it is first wanted and taken out and disposed of as it stops being wanted, so a list's hover tools
cost nothing on the rows the pointer is not over. It works in any container, a list's row or a card in a column, and
goes with `host`; `made` is the part while it is there.

A list keeps a row's height for each item it has drawn only while the item is in `items`: a transcript switched from
one conversation to another lets the first's go. A plain text row (`VirtualList.text`) is three components; its icon,
badge and badge tail are made only once a row's decoration has them.

### A content home: rows, rails and grids made as they near the view (`LazyColumn`, `LazyRail`, `VirtualGrid`)

A Home of rails, a page of sections or a catalogue's grid is built a part at a time, as it comes near the view, rather
than all at once: twenty rails of ten cards is a thousand and more nodes and two hundred pictures before anything
settles, where a phone or a TV shows three rails. Each of the three makes only what is near the view and places what it
has not made at an estimate, so the scroll is as long as it will be; what is made is placed at the size it draws, and
the focus moves into what is not made yet by the order of the items, never by what sits nearest.

- **`LazyColumn`** is a column of rows of any kind, each a `LazyItem(key, estimate, build)`. A row is made as the view
  comes within `ahead` views of it (a half at Full, as far as a `ScrollContainer` draws beside its view; a quarter at
  Reduced, a tenth at Minimal), and placed as tall as it draws, the rows after it moving with it; one above the view
  that comes out taller or shorter than its estimate moves the view with it, so what shows stays still. A made row
  out of sight is not drawn and lets its pictures go, as a `ScrollContainer`'s children do (on the web it is hidden
  from the page and still found by its find in page). The view is the nearest `ScrollContainer` scrolling up and down
  that it is in, anywhere in its content (a header above it, a footer below), or the screen. Up and Down go from row
  to row, making the next first; Left and Right are the rows' own. A row whose key stays among `items` stays as it was
  made; one whose key goes is taken apart. `releaseBeyond` (views; 0, by default, keeps every made row) takes apart a
  row that far away, to be made again from its item as it comes back, never the one the focus is in. Its width,
  unless given one, is its widest made row's; off the web it sets its rows' `visible`.
- **`LazyRail`** is a `ScrollContainer` along its length whose cards, all `cardWidth` wide and `gap` apart, are made
  only in its view and `ahead` cards beyond each end (2 at Full, 1 below), more as it scrolls; it is as long as every
  card would make it, and as tall as its tallest made card with the content's padding, unless given a height. Left and
  Right make the next card before the focus moves onto it, so the cards run on under the focus, and the focus landing
  on a card any other way scrolls it into view, which makes those beside it. Right to left it runs from the right, as
  any rail does. `releaseBeyond` (cards) and `nearEnd` as for the column; `make(i)` is card `i`, made now (to focus it).
- **`VirtualGrid`** is a `LazyColumn` of rows of cells: `GridColumns.fixed(n)` across, or `GridColumns.adaptive(min)`
  as many as fit at `min` wide, the cells sharing the width the gaps leave and made by `cell(item, width)`. A row is
  taken to be `estimate(width)` tall (a poster's 1.5) until one is made, and as tall as the last made one after. Give
  it a width. Up and Down go to the same place in the next row (its last where that row is shorter), making it first;
  `makeCell(i)` is cell `i`, its row made now. Appending to `cells` keeps every full row as it was made.

Each has `nearEnd`, told with the count as what is made reaches the last item, once for each count: read the next page
there and append it. What each makes is the app's own components, made by its function.

#### Building a content home

```scala
import everyui.list.{GridColumns, LazyColumn, LazyItem, LazyRail, VirtualGrid}

// the page scrolls; a header, the rails, a footer
val page = new ScrollContainer
page.size.width := ui.size.width()
page.size.height := ui.size.height()
page.content.layout @= Some(VerticalLayout(24.0))

val rails = new LazyColumn(gap = 24.0)
rails.size.width := page.size.width()
rails.items @= home.rails.map(r => LazyItem(r.id, 240.0, () => Column(10.0)(heading(r.title), rail(r))))
page.content.children @= Vector(hero, rails, footer)

def rail(r: Rail): LazyRail[Title] = {
  val strip = new LazyRail(Var(r.titles), (t: Title) => t.id, cardWidth = 110.0, gap = 12.0)(t => new PosterCard(t))
  strip.size.width := page.size.width()
  strip.nearEnd.attach(_ => more(r).foreach(next => strip.items @= strip.items() ++ next))   // a rail that pages
  strip
}

// a catalogue: as many across as fit at 110, the page paging on as its end comes near
val grid = new VirtualGrid(titles, (t: Title) => t.id, GridColumns.adaptive(110.0), 12.0)((t, w) => new PosterCard(t, w))
grid.size.width := page.size.width()
grid.estimate = w => w * 1.5 + 40.0            // the poster and its two lines of words
grid.nearEnd.attach(_ => nextPage())
```

- Give each item a key that stays the same for the same thing: a rail read again with the same titles keeps its cards.
  And give each its own. A key given to more than one item (a person billed twice in a cast, a title listed twice) is
  told apart by its place among those of that key (the second is `key#2`, the third `key#3`), so each is made where it
  belongs and none leaves a gap, and the first time is logged (`scribe.warn`); a grid's rows, keyed by their cells,
  are told apart the same way.
- Estimate a row near what it draws (a rail's heading, its cards, the gaps): the closer, the fewer moves as rows are
  measured, and the truer the scrollbar.
- Give a card its size before its picture comes (an `ImageView` with `sizedByPicture @= false`, its width and height
  set), and a picture its own colour or gradient underneath: nothing moves as pictures arrive, and a card reads before
  its picture does. Ask for the picture at the size it is drawn (`ImageBudget`).
- A screen's `defaultFocus` names a card that is made: `rail.make(0).get`, or a part of a row made with
  `column.make(i)`. The always-focused guard holds as before: the row or card holding the focus is never let go.
- On a TV set `releaseBeyond` (a column's 2 views, a rail's 10 cards) where a Home is long and memory short (a Roku):
  what is far away is taken apart and made again as it comes back, a rail's scroll starting again at its start.
- `demo=home` in the example is a phone's Home of 22 rails of 10 cards, lazily or with `lazy=0` all at once;
  `demo=railperf lazy=1` a TV's.

### Tree (`everyui.tree`)

A `TreeModel` holds the nodes by key and changes a node at a time; a `Tree` shows its open nodes as a `VirtualList`
and follows each change, keeping what is open (`expanded`), chosen (`selection`) and scrolled to. Changes made in
`model.batch { ... }` are heard once.

```scala
import everyui.tree.{Tree, TreeModel}

val model = new TreeModel[File](_.path)
val tree = new Tree(model, (f: File) => f.name)
tree.expandable @= (f => f.directory)
tree.loader @= Some(dir => Task.async(done => server.list(dir.path)(done)))   // children fetched as a node first opens
tree.decorate @= (f => Decoration(icon = Some(if (f.directory) MaterialIcon.Folder else MaterialIcon.Description),
  color = f.status.map(statusColour), badge = f.status.getOrElse("")))
tree.activated.attach(f => if (!f.directory) open(f))
tree.menu.attach(p => showMenu(p.item, p.x, p.y))

model.setChildren(None, roots)
model.insert(Some("/src"), 0, File("/src/Main.scala"))
model.update(file.copy(status = Some("M")))
model.move("/src/Main.scala", Some("/app"), 0)
model.remove("/tmp")
tree.reveal("/src/deep/File.scala")   // opens what is above it and scrolls to it
```

A row's label keeps its width, cut with an ellipsis only where it is wider than the row, and its badge has the room
left between the label (and a gap) and the end, in a list's rows as in a tree's: a badge too wide for it is cut where
`Decoration.badgeElide` says, from its start by default, so a file's folder keeps its end ("…/voidcraft/backend/app
+39 −7"), and one with no room for more than its ellipsis is not drawn. It never runs over the label.
`Decoration.badgeTail` is a part after the badge that is never cut, drawn at the end with a small gap before it: a
file's counts after its folder (`badge = "backend/app", badgeTail = "+1 −1"`), so a narrow row reads "…/backend/app
+1 −1" where one badge would have been cut to "…1 −1". The badge has the room between the label and the tail; with
too little, the badge goes first, and the tail too where even it does not fit beside the label. `demo=badge` shows a
commit window's changed files at 280 and 400 wide and wider.

A row can have a tip, `Decoration.tooltip` (None by default): words for more than it shows, a file's whole path
beside its name. It is a `Tooltip`, with its delay, look and place (under the row, centred on it, over it at the
foot of the screen), a long path wrapped within `Tooltip.widest` and broken where it must be. It shows as the pointer
rests on the row; as the cursor rests on it in a list with the focus, moved there by the keys, where the focus shows
tips (`Tooltip.onFocus`: not where a remote drives the app); and on a touch screen at once as a finger is held on the
row, for 2.5 s, unless that puts a menu up (`menu` answered with a `Menu`), when the menu is the hold's answer and no
tip shows: a tip flashed before it would only be covered by it (`list.holdTips` turns holding off or on). It goes as
the pointer leaves or presses, the cursor moves on, the list loses the focus, the rows scroll, the row is handed
another item and with the list; the words are read as it shows, so a row a long list hands item after item shows its
own item's, never one it showed before. They are also the row's description to a screen reader
(`Component.accessibleDescription`: the web's `aria-describedby`, TalkBack's hint). Rows are only watched for it once
they have had one, so a list without tips is as it was. `ListRow.tip` is what a row of its own sets for the same.

A row with a view of its own for its tip (`Component.tipView`) shows that instead, for the pointer, the cursor and a
finger held alike: the view wins, and the words (`ListRow.tip`, `Decoration.tooltip`) are then only the row's
description to a screen reader, so a row may set both. (Before, the two answered the same pointer, and whichever asked
last showed.) Where views are not drawn (a Roku, an Apple TV) the words show. A `RichList` item's is `RichLook.tip`.

```scala
tree.decorate @= (f => Decoration(icon = Some(MaterialIcon.Description), badge = f.folder, tooltip = Some(f.path)))
```

`demo=rowtips` (app/full) shows a project's files in a tree, each with its path as its tip (`n=`, `menu=1`).

A row's icon can say the row is at work: `Decoration.iconBusy` (false by default, the last field, so a decoration
made before is unchanged) sets the icon's `MaterialIconView.busy`, its `busyMotion` left on `Auto`, so Sync, Refresh
or an hourglass turns and any other glyph breathes, standing still at half strength where less motion is asked for
(`ReduceMotion`). It follows the decoration: a node updated, or `redecorate`d, to a still one stops. Without an icon
it does nothing. The same on every platform, a Roku and an Apple TV included.

```scala
tree.decorate @= (f => Decoration(icon = Some(MaterialIcon.Sync), iconBusy = f.importing))
```

A node changed in the model (`model.update(entry.copy(status = "M"))`) is dressed again at once, on the row already
showing. Where the look comes from outside the node (a status map the app keeps), `tree.redecorate(key)` or
`tree.redecorateAll()` asks `decorate` again; lists and tables have the same.

Keys: Up and Down move the cursor, Right opens a node or goes to its first child, Left closes it or goes to its parent
(mirrored in a right-to-left language), * opens every folder beside the one under the cursor, Enter activates and
opens or closes a folder. A click on the chevron opens or
closes it. Multi-select is the list's (Shift and Primary with clicks and arrows, Primary+A).

`tree.filter @= Some(t => matches(t))` shows only the nodes it is true of and the way down to them, opening that way,
and `None` gives back the tree as it was (what was open then, and nothing else). Only what is loaded is filtered: no
node is loaded to be filtered, children loaded while it is set (a node that shows opened, the app's own
`setChildren`) are filtered as they come and the way down to a match among them opened, and a node not yet loaded that
shows can still be opened, its children then filtered. A node the person closed stays closed as more is loaded.

### Selection (lists and trees)

`list.selection` (and `tree.selection`) is a `Selection`: `keys` is a `Var[Set[String]]` the app reads and sets,
`anchor` is where a range starts, and `multiple` says whether more than one row may be chosen (off where a remote drives
the app, so one row is chosen and follows the cursor).

```scala
tree.selection.keys.attach(keys => status @= keys.size.toString + " selected")
tree.selection.keys @= Set("/src/A.scala", "/src/B.scala")   // chosen by the app
tree.selectedItems                                           // the chosen nodes, in the order they show
list.selectAll(); list.selectRange(10, 20); list.selection.clear()
list.selection.multiple @= false                             // one at a time, wherever it runs
```

Click picks a row, Shift+click the range from the anchor, Primary+click adds or removes one; Shift+arrows extend,
Primary+arrows move the cursor alone and Primary+Space toggles its row; Primary+A picks every row.

### Naming in place (lists and trees)

`edit(key)` puts a field over a row's label holding its name; `insertEditing` adds a row for a new item and puts the
field in it. Enter commits, Escape cancels, and leaving the field (the focus going elsewhere, a click away) commits.
The app's `commit` takes the name, changing its items or model to match, or refuses it with a message shown under the
field, which stays open; it is a `Task`, so the answer can come from a server. Afterwards the focus is back on the list,
on the renamed row or the new one. With `renames @= true`, F2 renames the row under the cursor. Where the platform has
no field of its own (a Roku, an Apple TV) its keyboard asks for the name, and a refusal is toasted.

```scala
tree.commit @= { e =>
  e.node match {
    case Some(file) => server.rename(file.path, e.text).map {   // a rename
      case Right(renamed) => model.remove(file.path); model.insert(e.parent, e.position, renamed); None
      case Left(error) => Some(error)                           // shown under the field
    }
    case None => server.create(e.parent, e.text).map {          // a new node, named at e.position under e.parent
      case Right(made) => model.insert(e.parent, e.position, made); None
      case Left(error) => Some(error)
    }
  }
}
keymap.add("file.rename", "Rename", Chord("F2")) { tree.current().foreach(tree.edit) }
keymap.add("file.new", "New file", Chord.parse("Primary+Alt+N")) { tree.insertEditing(tree.current().map(folderOf)) }

list.commit @= (e => Task.pure { if (taken(e.text)) Some("Already there") else { rename(e.item, e.text); None } })
list.insertEditing(3, File.blank)   // a stand-in for the new row until its name is typed; e.created is true
```

### Drag and drop (lists and trees)

With `draggable @= true`, rows are dragged out with the pointer (a chosen row takes all the chosen rows with it) and a
label follows the pointer. Over any list or tree, its `accepts` decides for each place whether they may land: `Before`
or `After` a row, or `Into` one that holds rows (a tree's folders). A line or a lit row shows where; the rows scroll near
an end; a closed folder held under the drag opens. Let go there, that list's `dropped` hears a `Drop` with where they came
from (`from`: the list or tree), their keys, the target's key and the position. Escape lets go, dropping nothing. Never
on a remote.

```scala
tree.draggable @= true
tree.accepts @= (d => d.target.forall(t => !tree.inside(t, d.keys)))   // nothing into itself or under itself
tree.dropped.attach { d =>
  val (parent, index) = d.position match {
    case DropPosition.Into => (d.target, Int.MaxValue)
    case p => (d.target.flatMap(model.parentOf), placeOf(d.target) + (if (p == DropPosition.After) 1 else 0))
  }
  if (d.from eq tree) model.batch(d.keys.foreach(k => model.move(k, parent, index)))
  else upload(d.keys, parent)
}
```

From the keyboard, `cut()` holds the chosen rows and `paste()` puts them into the row under the cursor (where it holds
rows) or after it, through the same `accepts` and `dropped`:

```scala
keymap.add("tree.cut", "Cut", Chord("X", primary = true)) { tree.cut() }
keymap.add("tree.paste", "Paste", Chord("V", primary = true)) { tree.paste() }
```

**Files from outside the app.** `takeFiles()` lets a list or a tree take files dragged in from a file manager or another
app the same way: while they are held the row under them is lit as its `accepts` lets them land, and let go there,
`dropped` hears where with the files. Such a `Drop` is `outside`, `from` the list itself, with no keys; its `files` are
there once they land (a browser says what is dragged only then). Nothing where files cannot be dropped.

```scala
tree.takeFiles()
tree.accepts @= (d => if (d.outside) d.position == DropPosition.Into else d.target.forall(t => !tree.inside(t, d.keys)))
tree.dropped.attach(d => if (d.outside) upload(d.files, d.target) else move(d))
```

### GroupedList (`everyui.list`)

Results under collapsible headers, as a search finds them in files: each header shows its group's title and how many it
holds, each result a line with what matched lit (spans are `(start, end)` pairs, end excluded) and a quieter lead before
it (a line number). A long line starts a little before its first match. It is a `VirtualList` underneath (`list`), so
tens of thousands of results scroll as easily as ten.

```scala
import everyui.list.{GroupedList, ResultGroup}

case class Hit(file: String, row: Int, text: String, matches: Seq[(Int, Int)])

val groups: Var[Vector[ResultGroup[Hit]]] = Var(Vector.empty)
val results = new GroupedList[Hit](groups, h => h.file + ":" + h.row, _.text, _.matches, h => (h.row + 1).toString)
groups @= hits.groupBy(_.file).toVector.map((file, found) =>
  ResultGroup(file, file, found.toVector, icon = Some(MaterialIcon.Description)))
results.activated.attach(hit => openAt(hit.file, hit.row))
Keymap.global.add("search.next", "Next result", Chord("F4")) { results.nextResult().foreach(show) }
Keymap.global.add("search.previous", "Previous result", Chord("F4", shift = true)) { results.previousResult().foreach(show) }
```

The arrows go through headers and results alike, across groups; Left on a result goes to its header and on an open
header closes it; Right opens a header or goes to its first result; Enter or a click on a header opens or closes it;
Enter or a double click on a result activates it. `collapsed` holds the closed groups' keys; `expandAll`,
`collapseAll`.

### RichList (`everyui.list`)

The list down the side of a chat, mail or contacts app, virtualised (thousands scroll as ten do). Each item is drawn as
its `RichLook` says: an avatar (a `chat.Participant`: their picture, or their initial on their colour) or an icon, a
title and an optional second line, and at the end how long ago (`time`, epoch millis: "now", "5m", "3h", "2d", "9/16",
kept current while the list is on the screen, and said again the moment it is back: `Ticker`), a `count` badge ("99+") and a small `mark` (a pin, a lock); `unread` is bold with its time lit. `busy`
turns the busy ring around the avatar (an agent at work in it, unread or not), with `busyDetail` ("Running bash") said
by the avatar to a pointer and with the row to a screen reader; rows reused as the list scrolls start and stop it. A
person with a status (`Avatar.statuses`) has its dot on their avatar, its words said with the row. Items
sit in `RichSection`s under headers (title and count) that open and close, the closed ones' keys in `collapsed`, which
the app may hold; a section with no title has no header.

`selected` is the app's current item, drawn chosen; Enter, a click or a tap activates an item, which chooses it and
fires `activated`. The arrows move through headers and items; Enter, a click, Right or Left on a header opens or closes
it; Left and Right on an item leave the list, as the focus layer says. `menu` gives each item's `MenuItem`s, opened by
the secondary button, a long press, the menu key (a Roku's options key), OK held, or the ⋮ that shows at the row's end
with the pointer over it or the cursor on it. `search = true` puts a field over it that narrows it by `query` (the app
can set it; `matches` says what a word finds), or the app filters its own `sections`. `reorders @= true` drags items
into another place: `accepts` (within their own section, by default) and `moved` (a `RichMove`: the keys, the section,
the item they go before). Alt with Up or Down moves the item under the cursor past the line above or below, the
same way, for the keys. `rename(key)` types a title in place, for `commit`.

`RichLook.tip` (`Option[TipContext => Component]`, None by default) is an item's own tip, a `RichTip` say: made as it
opens (the pointer resting on the row, the keys' cursor on it, a finger held where that opens no menu) and taken apart
as it closes. A row handed another item as the list scrolls or changes closes the one showing, and shows the new
item's where the pointer is still on it; an item with none shows none. The row's words stay what a screen reader hears.

```scala
c => RichLook(c.title, Some(c.snippet), who = Some(c.persona),
  tip = Some(_ => RichTip(c.title, lines = List(RichTipLine(MaterialIcon.Chat, c.snippet)))))
```

```scala
val chats = new RichList[Chat](sections, _.id, c => RichLook(c.title, Some(c.snippet), who = Some(c.persona),
  time = Some(c.updated), count = c.unread, unread = c.unread > 0, mark = if (c.locked) Some(MaterialIcon.Lock) else None),
  collapsed = app.collapsedSections, search = true)
sections @= Vector(RichSection("unread", "Unread", unread), RichSection("recent", "Recent", recent))
chats.menu @= (c => List(MenuItem("Rename…", () => chats.rename(c.id)),
  MenuItem.check("Lock title", c.locked, lock(c, _)), MenuItem("Delete", () => delete(c), danger = true)))
chats.commit @= ((c, title) => Task.pure { retitle(c, title); None })
chats.activated.attach(c => open(c))
chats.selected @= Some(current.id)
```

A long press opens the menu where the platform turns it into a context-menu request (Android, JavaFX, and browsers that
fire `contextmenu` on one). `demo=richlist` has 5000 in three sections.

A section can have actions of its own (a workspace, a folder, a label): `sectionMenu` (`RichSection[T] =>
List[MenuItem]`, empty by default) gives them, on its header. The secondary button opens them at the pointer (and only
then keeps the browser's own menu away, so a header without any leaves it); the menu key, Shift+F10 and OK held drop
them from the header; a ⋮ at the header's end, shown with the pointer over it or the cursor on it and always where there
is no pointer (a touch screen, a television), drops them from itself. A click or Enter on the header still opens and
closes it; a click on the ⋮ does not. The ⋮ is not a stop for the focus: the list is one stop, its cursor on the
header, and the keys reach the menu as they do an item's. Where any header has a menu (`headersHaveMenus`), every
header's count sits short of the ⋮, in one line down the list, whether it shows or not; in a list with none each
header is as it was. `RichSection.icon` puts an icon before the title, for a kind of group of its own. Right to left,
the ⋮ is at the left.

```scala
val sidebar = new RichList[Chat](Var(workspaces.map(w => RichSection(w.id, w.name, w.chats, icon = Some(MaterialIcon.Folder)))),
  _.id, look)
sidebar.sectionMenu @= (s => List(MenuItem("New chat here", () => create(s.key)), MenuItem("Rename…", () => rename(s.key)),
  MenuItem("Delete workspace", () => delete(s.key), danger = true)))
```

Sections can go under a level above them: `RichSection.group` (`Option[RichGroup]`, `None` by default) puts the sections
next to each other with the same `RichGroup(key, title, icon = None)` under one header ("Workspaces", "Personal"). The
group travels on its sections, so the list follows `sections` alone and needs no second Var kept in step with it. Its
header is bold in the text's colour, where a section's is muted, and the sections' headers under it are set in by
`RichRow.nest` (from the right, right to left); its count is the sum of what its sections' headers say. A click, Enter,
Right and Left open and close it as a section; the closed groups' keys are in `collapsedGroups` (a constructor
argument after `search`, a `Var` the app may hold, as `collapsed` is), apart from the sections', so a group and a
section of the same key never clash. A closed group hides its sections and their headers, and each keeps its own state
inside it. The words (`query`) open a group to what they find in it, with only the sections they find something in;
one they find nothing in is not shown. `groupMenu` (`RichGroup => List[MenuItem]`, empty by default) is its menu, asked
for and shown as a section's is, the ⋮ included. Sections in no group are drawn as they always were. A drag never goes
into a closed group; onto an open group's header is its first section's start, and before it the end of the section
above. `RichMove` still names sections, which the app maps to its groups.

```scala
val workspaces = RichGroup("workspaces", "Workspaces", Some(MaterialIcon.Workspaces))
sections @= app.workspaces.map(w => RichSection(w.id, w.name, w.chats, group = Some(workspaces))) ++
  app.personas.map(p => RichSection(p.id, p.name, p.chats, group = Some(RichGroup("personal", "Personal"))))
val sidebar = new RichList[Chat](sections, _.id, look, collapsedGroups = app.closedGroups)
sidebar.groupMenu @= (g => if (g.key == "workspaces") List(MenuItem("New workspace…", () => create())) else Nil)
```

RichList styles: `style` (`Var[RichStyle]`) says how the sections are drawn. `RichStyle.Tree`, the default, is all of the
above, unchanged. `RichStyle.Blocks` draws them as a sidebar's panels:

- a group's header is a plain caption over its sections ("WORKSPACES"): small, muted, in capitals, a little spaced, with
  no chevron, icon or count; a click or Enter (and Right and Left) still closes and opens the group, and a closed one
  shows a small ▸ at its end;
- each section is a block, a softly tinted panel with rounded corners (`RichRow.blockRadius`, 10) set in
  `RichRow.blockMargin` (8) from the list's sides, with `RichRow.blockPad` (6) inside it and `RichRow.blockGap` (8)
  between blocks. Its header is a bar across the block's top (`RichRow.blockHeader`, 36 tall): its icon and title, its
  count (always shown: a long title is cut short of it), its ⋮ where it has a menu, and a small ▾ or ▸ at its end (the
  left, right to left). The whole bar opens and closes the block: a click or a tap anywhere on it, Enter, Right and Left.
  Nothing is set in: the items run across the block inside its padding, at the width a tree gives them, and a section's
  header in a group starts where one in none does. A closed block is its header bar alone, still with its count;
- the item chosen, the cursor and the pointer are lit inside the block, rounded, rather than across the row.

Everything else is as in a tree: the cursor, the keys and a remote (headers and items are rows, Up and Down move through
them across blocks), `selected`, the search (what it finds shows in its blocks, opened), the menus and their ⋮, dragging
(within a block, and into another where `accepts` allows it), `collapsed` and `collapsedGroups`, right to left. The rows
stay virtual: each draws its own part of its block (the first with the block's top corners, the last with its bottom
ones and the gap after it, those between square), a few nodes a row, made the first time the list is drawn as blocks, so
the cost of scrolling is a tree's. The tint is the palette's `list.block` (`Theme.extra`: white at 5% in
`Palette.dark`, black at 4% in `Palette.light`), else the text's colour at 5%, so it shows on any ground.

```scala
sidebar.style @= RichStyle.Blocks
Theme.palette @= Theme.palette().copy(extras = Theme.palette().extras + ("list.block" -> Color.fromHex("7c4dff").withAlpha(0.06)))
```

A block is one panel for its header and its items: the header is the top of the block, not a card of its own, and the
items run on under it with no gap and no edge between them, so the header reads as the heading of the items under it.
Where an app draws a group of its own rows that are not a `RichList`'s items (a tick box and words, a form's fields),
`SectionCard` (`everyui.component`) draws the same for them, rather than a card for the header and another for each
row, which reads as one more sibling and not as their heading. It is one card: one ground, one edge and one set of
rounded corners (`SectionCard.radius`, 10) round its header and every row, a hairline across it under the header in
the edge's colour and a fainter one between rows set in `SectionCard.pad` (10) from its sides, and no gap. Its `title`
heads it with a chevron (▾ open, ▸ closed, ◂ right to left); the header's `toggle` is a disclosure button,
focusable on every platform, so a remote reaches it, opened and closed by a click, a tap, Enter or Space; closed, or
open with no rows, the header alone is the card, its corners all round. An empty `title` gives it no header, and
`collapsible` off makes the toggle a heading only, its rows always shown. `open` (`Var[Boolean]`) is the app's, to
share between cards. The `rows` (`Var[Vector[Component]]`) are any components, drawn as wide as the card's inside and
as tall as they are, shown and hidden as it opens and closes, and taken apart as they are dropped from `rows` or with
the card. A row draws no ground or edge of its own, so a translucent theme's picture shows through one ground (the
theme's surface, as see-through as `Theme.surfaceOpacity` says, unless the app gives the card a `backgroundColor`):
the card lights a row itself, as a list's row is lit (a hovering pointer over it, the focus drawn on anything in it),
and its toggle, each in a rounded light set in `SectionCard.lightInset` (3) from the card's edge, so the light keeps
inside its corners on every platform (the desktop cuts a box square). A light that follows the pointer follows a
pointer that hovers, a mouse or a pen, and not a finger: a tap leaves no light behind on any platform, decided per
input, not per device (`PointerEvents.hover`, `over` but not while the last pointer to come onto it or press it was a
finger, for any component of an app's that lights under the pointer). The card's `borderColor` is the app's too, and
its hairlines follow it.

```scala
val tasks = new SectionCard(tasksOpen)                   // one choice for every day's group
tasks.title @= "Tasks · 3 due"
tasks.size.width @= width
tasks.borderColor @= tint.withAlpha(0.5)
tasks.backgroundColor @= tint.withAlpha(0.12)             // or the theme's surface, by default
tasks.rows @= due.map(taskRow)                            // a tick and words each, no ground or edge of their own
```

The header holds more than the title where the app gives it. `leading` (`Var[Option[Component]]`, None by default)
stands between the chevron and the title, part of the toggle: something to see (a `Spinner` while work runs), not a
control. `trailing` (`Var[Vector[Component]]`, empty by default) are controls at the header's end in reading order
(an `IconButton` that clears what is finished), `SectionCard.trailingGap` (4) apart and `trailingInset` (6) from the
end, and the toggle runs from the header's start to them. They are the header's parts beside the toggle, not in it:
a screen reader hears the disclosure (its title, open or closed) and each control as a control of its own, never a
button holding buttons; a click, a tap or Enter on one does what it does and neither opens nor closes the card, and
Space is its own; Tab goes from the toggle to each of them in turn and on to the rows, and Right (Left, right to left)
from the toggle along them, Down from any of them to the first row. Right to left the toggle is at the right, its
chevron, leading and title from the right, and the trailing at the left. The app sets and clears either at any time;
one dropped is taken apart, as a row is. The header is as tall as its words and chevron with `SectionCard.pad` above
and below, or as its tallest control with `trailingPad` (4), whichever is taller.

`compact` (false by default) makes a closed card only as wide as its header needs (the chevron, the leading, the
title, the trailing), no wider than `openWidth`, and an open one `openWidth` wide: with it on, give `openWidth` in
place of `size.width`, which the card then sets (a block of background work over a composer, folded to its header).
It changes width at once as it opens and closes, as its rows show and hide at once and as a list's section opens.

A card can hold sub-sections, each a row of it: `SectionCard.sub(open)` (`new SectionCard(open, sub = true)`) is a
card drawn as a part of the one it is in, with no edge, corners or ground of its own, its title smaller (13) in the
muted colour on a dim rounded ground (`Theme.control` at `SectionCard.subGround`, 0.5), the line under its header and
those between its rows the card's fainter, inset ones in the card's `borderColor`. It has its own `open`, `leading`,
`trailing` and `rows`, folds on its own (the card stays open), may hold sub-sections of its own, and lights its own
toggle and rows: the card does not light it as one row.

```scala
val work = new SectionCard(workOpen)
work.title @= "Background work · 2 running"
work.compact @= true
work.openWidth := composer.size.width()
work.leading @= (if (running) Some(new Spinner(18.0, () => Theme.accent())) else None)
val finished = SectionCard.sub()
finished.title @= "Finished · 3"
finished.trailing @= Vector(new IconButton(MaterialIcon.FolderOpen, "Open the folder", () => openFolder()))
finished.rows @= done.map(workRow)
work.rows @= running.map(workRow) :+ finished
work.trailing @= Vector(new IconButton(MaterialIcon.ClearAll, "Clear finished", () => clearFinished()))
```

A section can have one thing it does straight from its header ("New conversation"): `RichSection.action`
(`Option[RichAction]`, `None` by default), a `RichAction(icon, label, run)`. It is a small icon button in the header,
always shown, the ⋮'s size, lit as the ⋮ is under the pointer and following the theme: in a block just before the
count (the title cut short of it), in a tree at the header's end, short of the ⋮ where any header has a menu; where
any section has an action (`headersHaveActions`), every tree header's count sits short of it, in one line down the
list. Right to left, it is mirrored. `label` is its tooltip and what a screen reader calls it. A click or a tap on it
runs it and neither opens nor closes the section, whether open or closed (a click on the bar beside it still does).
The keys and a remote reach it from the header, the list still one stop for the focus: Right (Left, right to left) on
an open section's header puts the cursor on its action, ringed in the accent where the header was; Enter (OK) runs
it; Left (Right) takes the cursor back to the header, and Up or Down on as before. On a closed header Right opens it
first, as it always did; on a header with no action Right does what it did.

An open section that holds nothing can say so: `RichSection.empty` (`Option[String]`, `None` by default) is a line of
its own where its items would be ("No conversations yet"), muted, `RichRow.emptyHeight` (36) tall, inside the block in
`RichStyle.Blocks`. It is not an item: it is never chosen or lit, a click on it does nothing, the cursor passes over
it (sent onto it, it goes on the way it was going), and a drop onto it is into its section. Search shows only what
it finds, so a section the words find nothing in is hidden as before, and the words never find the line. Without
`empty`, an empty section is its header alone, as it was. Both are defaulted last parameters, so existing sections
are unchanged.

```scala
RichSection(w.id, w.name, w.chats, icon = Some(MaterialIcon.Workspaces), group = Some(workspaces),
  action = Some(RichAction(MaterialIcon.Add, "New conversation", () => create(w.id))),
  empty = Some("No conversations yet"))
```

An item can have one too: `RichLook.action` (`Option[RichAction]`, `None` by default) is a small icon button at its
row's end on the title's line, before the time, the mark and (in a short row) the badge, or before the ⋮ while that
shows in their place. It shows while the pointer or the cursor is on the row (on a touch screen, while it is the item
chosen), or always where `RichLook.actionShown` or the action's own `shown` (both false by default). A row with an action keeps its room whether it shows
or not, the wider of the ⋮'s and the time's, so its title is cut once, short of it, and neither the title nor the
button moves as the pointer comes and goes; a row without one is laid out as it was. A click or a tap on it runs it
without choosing, activating or moving the cursor to the item; the keys and a remote reach it as a header's: Right
(Left, right to left) from the row puts the cursor on it, ringed, Enter runs it, Left goes back, Up or Down move on.
Its label is its tooltip and its accessible name. It is the same in a tree and in blocks, and mirrored right to left.

```scala
look = c => RichLook(c.title, Some(c.snippet), action = Some(RichAction(
  if (c.starred) MaterialIcon.Star else MaterialIcon.StarBorder, if (c.starred) "Unstar" else "Star", () => star(c))),
  actionShown = c.starred)
```

An item can expand in place, to show all of itself and offer what can be done to it (a memory's whole text, with Pin
and Delete). `expansion` (`Var[T => Option[RichExpansion]]`, every item `None` by default) says what an item shows
expanded: `RichExpansion(text, actions, markdown = true)`, its whole text under its title's line, from where the
title starts to the row's end, wrapped and never cut short (as Markdown, through a `MarkdownView` set a little smaller
than a chat's, unless `markdown` is off: then as plain words, broken anywhere a word is wider than the row), and its
`actions` (`RichAction`s, in order) as buttons under it, each its glyph and its label in the accent, a `danger` one
(`RichAction.danger`, false by default) in the danger colour, the first's words in line with the text and as many in
a line as fit. Activating an item that has one (a click or a tap on its title's line, Enter, OK) opens it rather
than choosing it or firing `activated`, and again folds it; Escape folds it too, and does nothing on a folded row. A
click or a tap on its text or its buttons never folds it; a button runs its action at once. `expanded`
(`Var[Set[String]]`, by `keyOf`) holds the items open, the app's to keep and set, and `expandsOne` (true by default)
says whether opening one folds any other or several stay open; `expandItem`, `foldItem` and `toggleItem` do it from
the app. The row is as tall as all of it (the list measures each row), lit and ringed whole, and once it is drawn at
its new height it is kept in view: scrolled the least that shows it whole, or so its top is at the list's top where it
is taller than the list; folded, it is shown again where the fold left it above the view. Its text fades in as it
opens (160 ms) where the app runs a frame loop and Quality lets things glide, and is there at once otherwise. The keys
and a remote reach the buttons as a row's action: Right (Left, right to left) from the row puts the cursor on its
action where it has one, then on each button in turn, ringed; Enter runs the one it is on, without folding; Left goes
back the same way, and Up or Down move on. A screen reader hears whether the row is expanded (`Semantics.expanded`,
`aria-expanded` on the web). Search finds what it always did, by `matches` (the title and the detail, by default): an
expanded item that is found stays expanded, and words only in an item's text find it where the app's `matches` looks
there too. Grouping, sections, the menus and dragging are unchanged, and a list without an `expansion` is exactly as
it was. The same in a tree and in blocks, and mirrored right to left. `Button.danger` (`Var[Boolean]`) is the same
colour on any button: its words, an outlined one's edge and a filled one's plate in the danger colour.

```scala
memories.expansion @= (m => Some(RichExpansion(m.text, List(
  RichAction(MaterialIcon.PushPin, if (m.pinned) "Unpin" else "Pin", () => pin(m)),
  RichAction(MaterialIcon.Delete, "Delete", () => delete(m), danger = true)))))
memories.expandsOne @= true                               // the default: one open at a time
memories.matches @= ((m, words) => RichList.holds(look(m), words) || m.text.toLowerCase.contains(words.toLowerCase))
```

An item can be marked live, held somewhere else in the app apart from the list's own choice: a conversation open in a
tab, a track playing, a device connected, a document pinned to a pane. `RichLook.live` (false by default) draws it with
a faint tint of the accent behind it (in a block, inside the inset light the item chosen has) and a thin accent bar
(3 wide, 2 in from the row's start edge, the right right to left, stopping 9 short of its line's top and bottom): clear
of the cursor's ring in a tree, and in a block in the margin beside it, clear of an avatar's busy ring. `selected`
stays the stronger: the item chosen keeps its own tint, several times the live one's, and has no bar unless it is live
too, when it shows both, the chosen tint and the bar. The pointer over a live row and the cursor on it light it as any
row (the bar stays), and its busy ring, its action (★), its ⋮, its count and its expansion are as they were.
`RichLook.liveLabel` (`Option[String]`, `None` by default: nothing said) is said to a screen reader with the row while
it is live ("open in a tab"); say one where a live item should be heard apart. The tint is the palette's `list.live`
(`Theme.extra`), else the accent at 8%, and the bar its `list.liveBar`, else the accent. The bar is made the first time
a row shows a live item, so a list with none has the rows it had, and an item that is not live is drawn exactly as
before.

```scala
look = c => RichLook(c.title, Some(c.snippet), who = Some(c.persona), live = tabs().contains(c.id),
  liveLabel = Some("open in a tab"))
chats.selected @= Some(current.id)                         // stronger than live; one both shows both
Theme.palette @= Theme.palette().copy(extras = Theme.palette().extras + ("list.live" -> Color.fromHex("7c4dff").withAlpha(0.1)))
```

The field is a `SearchField` (`everyui.kit`, `list.field: Option[SearchField]`): a search box on one line, 34 px tall,
with a magnifier, "Search" (`Words.search`) faint inside it while it is empty, and a × once it holds something. The ×
and Escape empty it; an empty one leaves Escape to the screen (Back). Enter goes to the list, and so does Down (Up from
the list's top comes back). It is one stop for the focus, its edge lit; the × is the pointer's, Escape the keys'. Where
the platform has a field of its own (the web, the desktop, Android) the words are typed there; on a Roku and an Apple TV
OK on it asks the platform's keyboard (`Platform.editField`). It stands on its own anywhere a search box is wanted:

```scala
val search = new SearchField()                          // placeholder: Words.search
search.value.attach(words => results @= find(words))
search.exitFocus(Key.ArrowDown, results)
list.field.foreach(_.focus())                           // Ctrl+K
```

### Pointer buttons and modifiers

A `PointerEvent` carries its `button` (`PointerEvent.PrimaryButton`, `MiddleButton`, `SecondaryButton`; a finger is the
primary) and the modifiers held with it (`ctrl`, `meta`, `alt`, `shift`, and `primary` for the platform's shortcut
modifier). `click` is the primary button's everywhere; `event.pointer.menu` is the secondary's; `event.pointer.middle` is
a middle click, which closes a closable `TabItem`. A mouse's back and forward buttons are keys, not pointer
events ("BrowserBack", "BrowserForward": Keys, The mouse's back and forward buttons).

```scala
row.event.click.attach(e => if (e.shift) extend() else if (e.primary) toggle() else pick())
tab.event.pointer.middle.attach(_ => close())
```

A press that scrolls is a scroll, not a click: a finger or a mouse dragged across a list's rows or a scroll's content
further than a tap may (`ScrollPress.slop`, 8 pixels) that moved it clicks nothing as it lifts, so a picker's row, a
button or a chip under the finger is not pressed, as on a phone's own lists. A finger that went further than a tap may
clicks nothing even where nothing scrolled (Android, the web, a touch screen on the desktop); a mouse dragged over a
button where nothing scrolls still clicks it, as a desktop's does. A tap that wobbled within the slop still clicks.

A control smaller than a fingertip (a glyph button, a check box, a chip) answers a finger's tap a little outside it
(`Component.tapSlop`, `everyui.event.TapSlop`): anywhere in the 48-pixel square around its centre (Material's 48 dp,
which holds Apple's 44 pt), while it is drawn and laid out at its own size, so its neighbours stay where they are. Where
two reaches overlap the nearer centre takes the tap, and a tap on something else that answers a click (a field, a
button, a row) stays its own unless that holds the control, as a row holds its menu's glyph. A mouse's and a pen's
clicks land exactly where they did. `IconButton`, `SendButton`, `Button`, `DialogButton`, `Link`, `Checkbox`, `Switch`,
`Choice`, `SegmentChip`, `ColorSwatch`, a `TabItem`'s close, a `SearchField`'s clear, `ScaleControl`'s parts, a
`MenuCell` and the composer's suggestion chip have it; an app's own small control sets it. It is the web's, where a
click a finger made is taken to the control; Android finds the view a touch lands on itself, the desktop hears a touch
screen's taps as the mouse, and a Roku and an Apple TV have no fingers on the app.

```scala
val star = new Container { size.width @= 24.0; size.height @= 24.0; tapSlop @= true }
```

Lists, trees and grouped lists mirror in a right-to-left language (`Direction.set(true)`): indentation, chevrons,
icons and badges from the right, the scrollbar on the left, and a match line still reading left to right.

### Tick boxes on a tree

`checkable` says which nodes have a box (none by default; a change list's root headers, say, have none). `checked` is
a `Var[Set[String]]` of ticked keys the app reads and sets: ticking a folder ticks what is loaded under it, a folder is
ticked when all its boxes below are and shows mixed when only some are, and a folder whose children are not loaded yet
stands for them (they arrive ticked as it is). `checkToggled` hears what the person turned. Space turns the ticks of the
chosen nodes (all on, unless all are on); a click on a box turns that one. On a remote `checkOnEnter` is on, so OK on a
node with a box ticks it and Right still opens a folder.

```scala
tree.checkable @= (node => !node.isRoot)            // "Changes" and "Unversioned Files" have no box
tree.checked @= initiallyIncluded
tree.checkToggled.attach(t => println(t.keys.toString + " " + t.checked))
tree.checked.attach(keys => commitButton.enabled @= keys.exists(isFile))
tree.checkState("Changes/src")                        // Checked, Unchecked or Mixed
```

### DataTable (`everyui.table`)

A table of an app's rows of words that the person can sort, filter, choose from, copy and export; every Markdown table
is one too (above). It is laid out as a Markdown table is (`TableWidths`: columns as wide as their widest cell where
all fit, else sharing the width so cells wrap, no word ever cut, scrolling sideways only where the widest words alone
are too wide, a shade at the edge with more beyond). Cells wrap rather than being cut, so nothing is hidden behind a
tip. Taller than `maxHeight` (420 by default; 0 for none), the rows scroll under a header that stays, with room kept
for the page's scrollbar on the web. A table whose words read right to left has its first column at the right.

Past `DataTable.windowAfter` rows (15), where they are more than show at once, a table makes only the rows that show
(`windowed`): those its `maxHeight` shows as they scroll within it, or, as tall as its rows (`maxHeight` 0), those the
scroll it is in shows of it (a page's `ScrollContainer`, a `VirtualList`'s row: a chat's message), the page scrolling
and never the table. A table of a hundred rows costs about what one of twenty does; sort, filter, copies and exports
are over every row as before. A short table, all of which shows, is made whole.

```scala
import everyui.table.{ColumnKind, DataColumn, DataTable}

val table = DataTable(Vector(DataColumn("Persona"), DataColumn("Conversations"),
  DataColumn("Last active", kind = Some(ColumnKind.Date))), personas.map(p => Vector(p.name, p.count, p.last)))
table.size.width := panel.size.width()
table.name @= "personas"                  // personas.csv, personas.md
// or from typed items:
DataTable.of(personas)(DataColumn("Persona") -> (_.name), DataColumn("Conversations") -> (_.count.toString))
```

- **Columns**: `DataColumn(title, kind, align, runs)`. `kind` (`ColumnKind.Text`, `Number`, `Date`) is how it sorts;
  None finds it from the cells (`CellValues.infer`: dates where every cell that says something is a date, numbers where
  every one is a number). `align` None puts numbers at the end and anything else at the start. `cells` (a
  `Var[Vector[Vector[DataCell]]]`; `DataCell(text, runs)`, the runs drawn where given) and `columns` can change: rows
  whose cells did not change keep what draws them. `DataTableStyle` sets the points, the look, quiet words and the
  direction.
- **Look**: `TableLook` is how a table is drawn, a Markdown table's as well (`MarkdownView.tableLook`). By default its
  header is on a band of its own, a faint wash of the accent, in semibold words with 10 pixels above and below them;
  every second row under it (by where it shows, sorted and filtered) is striped with a fainter wash of the text; there
  are no rules between the cells; its edge is a thin line in the border colour with 8-pixel corners, the header and
  rows cut to them; and a cell's words stand 12 pixels in from its sides and 8 from its top and bottom. The band and
  stripes are tints rather than solid colours, so a picture or a translucent bubble shows through them, and a palette's
  `extras` can name them ("table.header", "table.stripe"). `TableLook(zebra, radius, header, stripe, rules, across,
  down, headerDown, headerWeight)` changes any of it; `TableLook.ruled` is the look tables had before: square, every
  cell ruled, the header on the raised colour in bold, 8 pixels round the words. On the desktop (JavaFX), whose clip is
  a rectangle, the header band's corners are square inside the rounded edge.
- **Sort**: a click or a tap on a header, or Enter (Space) on it, sorts up, then down, then back as the rows came, an
  arrow by the header and `aria-sort` on it. Numbers sort by value through thousands separators (either convention),
  currencies, signs, brackets for a loss, percentages, units and k, M, B, KB, MB, GB; dates as ISO's, with or without a
  time and zone, the slashed (month first unless it cannot be) and dotted (day first) orders, and English month names;
  words as the language orders them (the browser's collation, numbers in words by their value on the web; the
  platform's `Collator` on the desktop and Android). Cells with nothing (blank, a dash, "n/a") go last both ways; ties
  keep their order. `sort` (`Option[ColumnSort]`) is the app's to read and set; `sortBy(c)` cycles.
- **Filter**: past `filterAfter` rows (8) a search field over the table hides the rows without every word typed in it,
  in any cell, whatever the case, "12 of 60" beside it ("60 rows" while empty). `filter` is the app's to set; `shown` is
  the rows showing, in their order.
- **Choose and copy**: a click on a row chooses it (again, lets it go), Shift+click the rows from the last chosen, Ctrl
  or Command+click adds or takes away one; a tap on a touch screen adds or takes away. `selection` holds them by index
  in `cells`. Ctrl or Command+C copies the chosen rows (or, with none, the cell the keys are on) as tab-separated lines
  under the header, which paste into a spreadsheet (a cell with a tab, a line break or a leading quote is quoted, its
  quotes doubled). Where words are selected with the pointer (a drag across cells on the web) those are copied, as the
  browser copies them, and a click that ends such a drag chooses nothing.
- **Tools**: a ⋮ button, shown while the pointer is over the table or the focus is in it, and always on a touch screen,
  offers Copy table (the rows showing, sorted and filtered, as TSV), Copy as Markdown, Download CSV (RFC 4180, CR LF,
  with a UTF-8 byte-order mark for spreadsheets) and Download Markdown, and Copy N rows while rows are chosen. Downloads
  go through `Files.download`: the browser's downloads on the web, the save dialog on the desktop, Android's document
  creator. Where there is no clipboard the copies are not offered, and where nothing can be saved, the downloads.
  `tools @= false` hides it. `tsv()`, `csv()`, `markdown()` (of the rows showing, or of the rows given), `copy()`,
  `copyMarkdown()`, `copySelection()`, `exportCsv()` and `exportMarkdown()` are the app's too.
- **Keys**: the table is one stop for the focus (Tab goes on past it). The arrows move between its cells, Up from the
  first row to the header (Left and Right swap where the columns run from the right), Home and End to the first and last
  column (with Ctrl, row), Page Up and Down ten rows; Space or Enter chooses the row, or sorts on the header; Shift with
  Up or Down chooses as it goes; Ctrl or Command+A chooses every row showing; Escape lets them go; Alt with Left or
  Right makes the column the keys are in narrower or wider by 16, as dragging its handle does. A ring marks the cell
  the keys are on while they move it. A screen reader hears a table of rows of cells and column headers, which rows are
  chosen (`aria-selected`) and the sort.
- **Long tables**: past 60 rows, the first 12 are made at once and the rest 16 a turn after the first page is drawn,
  and only the widest cells of each column (by their characters and their longest words) are measured for the
  columns' widths; a cell wider than those wraps. In headless Chromium a 500-row table took 80 to 110 ms to make, and
  narrowing its filter a key at a time no long task (all 500 back at once, about 65 ms).
- **NULL**: a cell holding no value (`DataCell.Null`, `DataCell.of(None)`: a database's NULL) is drawn as NULL in grey
  italics, read to a screen reader as "null", and blank in every copy and export (TSV, CSV, Markdown, a cell copied);
  a cell of words, even "null" or a dash, is as it is.
- **Edits pending**: an app that edits rows before applying them marks what is pending, by row (its index in `cells`,
  of a server's rows its place) and column: `cellStates: Var[Map[(Int, Int), EditState]]` and `rowStates:
  Var[Map[Int, EditState]]`. A `Changed` cell is washed in the theme's warning colour; a `New` row in its success
  colour; a `Deleted` row in its danger colour, dimmed and its words struck through; a row with a state of its own has
  a bar of its colour at its start, which shows on a chosen row too. A screen reader hears "changed", "new" or
  "deleted" (Words' "table.changed", "table.new", "table.deleted"). The app keeps both maps, as it keeps `selection`.
- **Revert**: `onRevert: Var[Option[Revert => Unit]]`, set, offers Revert cell in the menu of a cell with a state and
  Revert row in the menu of a row with one (its own or a cell's), handing the app `Revert(row, column)` (no column: the
  whole row), which puts the row back and clears its states. On rows chosen together it is Revert N rows, one
  `Revert` for each with an edit.
- **A row's menu**: `rowMenu: Var[Option[RowRef => List[MenuItem]]]` gives a row's entries (Delete row, say); Revert
  follows them, after a rule. It opens with the secondary button or a finger held on a row (at the pointer), the menu
  key or Shift+F10 on the cell the keys are on (under it), and the ⋮ at the end of the row the pointer is over (beside
  the table where there is room, else over the end of its last column). The ⋮ is only where a pointer hovers: on a
  touch screen a finger held on the row is its way, so nothing is drawn over the rows. `RowRef(row, rows, column)` is
  the row it was opened on, the cell's column (None from the ⋮) and the rows to act on: the rows chosen, in the order
  they show, where the row is one of them, else the row alone. Opening it chooses nothing and lets nothing go (the
  keys move to the cell), and a row with no entries opens nothing, leaving the page's own menu (the browser's Copy).
  A table with neither `rowMenu` nor `onRevert` listens for none of this. On Android, where the rows' own scroll holds a
  touch whole, that scroll hands a tap on a row and a held finger to the table (a tap on a row chose nothing there
  before): a tap chooses, a drag scrolls and chooses nothing, a hold opens the menu and is no tap. `menuFor(ref)` and
  `openMenu(row, column)` are the app's too.
- **Record**: `record(row)` is the row as a two-column table (the column's name, the row's value there), read-only,
  with the row's edits drawn on it: a form's view of one record, made for the row as it is.
- A Roku and an Apple TV have no `DataTable`: their Markdown tables are drawn plain, and the channel carries none of it.

### VirtualTable (`everyui.table`)

A table of any length on a `VirtualList`: headings over a row per item and a cell per column. Each row's cells are
made once (`GridColumn.cell`, a `GridCell` bound to its `item`) and reused as the rows scroll. `widths` (by column key)
changes as a pointer drags a heading's edge and can be kept and given back; `hidden` hides columns. A column with a
`sort` ordering is sorted by a click on its heading (up, down, then not at all) with an arrow on it; `sort` says which,
and with `sortsItself @= false` the app sorts `items` itself. Wider than the table, the columns scroll sideways (a
sideways wheel, the bar at the foot, Left and Right). Rows are chosen as a list's are (`selection`, multi optional), and
the whole table mirrors right to left. The keys reach each heading before the rows, except where a remote moves the
focus: Left and Right go between them, Down into the rows, Enter or Space sorts (or, over a column of tick
boxes, chooses every row or none), and Alt with Left or Right makes the column narrower or wider by
`TableHeader.step` (16). A screen reader hears each as a column header, with the sort. A click on a heading leaves the
focus where it was.

```scala
import everyui.table.{GridCell, GridColumn, VirtualTable}

class SubjectCell extends GridCell[Commit] {
  private val refs = new Container {
    layout @= Some(HorizontalLayout(4.0, middle = true))
    children.bindMaking(item().toList.flatMap(_.refs))(r => new Tag(r.name, Tag.tone(r.kind), soft = true))
  }
  private val subject = TextView.bound(item().map(_.subject).getOrElse(""), 13.0)
  subject.position.left := refs.size.width() + 8.0
  children ++= List(refs, subject)
}

val log = new VirtualTable[Commit](commits, _.hash, _.subject, Vector(
  GridColumn[Commit]("graph", "", 80.0, () => new GraphCell),
  GridColumn[Commit]("subject", "Subject", 420.0, () => new SubjectCell),
  GridColumn.text[Commit]("author", "Author", 160.0, sorts = true)(_.author),
  GridColumn.text[Commit]("date", "Date", 140.0, sortBy = Some(Ordering.by(_.time)))(c => dateText(c.time))))
log.widths @= saved
log.widths.attach(save)
log.activated.attach(showCommit)
```

More a table can do, over items or paged rows alike:

```scala
table.columns @= viewColumns(view)            // a Var: change the set at runtime; rows keep the cells of columns kept
table.fills @= true                           // the columns fill the width, sharing it by their widths (weights)
table.checks @= true                          // a leading column of tick boxes; the heading's box chooses all or none
table.rowColor @= (e => if (e.managed) Some(Theme.success().withAlpha(0.12)) else None)   // under the selection's
table.hoverColor @= Theme.accent().withAlpha(0.08)    // the row under the pointer (the theme's text, faintly, unless set)
table.footer @= Some(statusLine)              // a line of the app's under the rows
table.chosenCount                             // how many are chosen, rows not loaded among them (reactive)
table.edit()                                  // F2: the current row's first cell that edits (a MenuCell's menu)
```

With `fills`, a column that `stretches` (the default) takes a share of the room the others leave, in proportion to its
width; dragging an edge moves room between that column and the next stretching one, and where the table is narrower than
the columns they keep their widths and scroll sideways. `GridColumn.align` puts a heading at the end over numbers.

A cell that edits: `GridCell.edits` and `edit()`. `MenuCell` is one, a small box with an arrow that drops a menu of the
app's entries; a click on it opens it without choosing the row, and F2 on the row does too. The entries do the edit —
confirm, post, and put the changed row back:

```scala
GridColumn[Entity]("status", "Status", 130.0, () => new MenuCell[Entity](_.status.label, e =>
  Status.all.map(s => MenuItem(s.label, () =>
    Dialogs.confirm("Change the status", s"Make ${e.name} ${s.label}?", "Change").map { yes =>
      if (yes) api.setStatus(e, s).map(saved => source.replace(saved)).start()
    }.start(), checked = Some(s == e.status)))), stretches = false)
```

### Paged rows (`everyui.paging`)

A server's rows a page at a time, for a `VirtualTable` (or a `VirtualList`, which takes any `ListSource`). Only the pages
near the view are asked for, and at most `maxPages` are kept, so 1.9 million rows cost what a few thousand do. A row not
come yet is a placeholder (a grey bar per cell) until its page comes.

```scala
import everyui.paging.{Page, PagedSource, Paging}

val source = new PagedSource[Entity](_.id, pageSize = 100)(request => Task.async { done =>
  // request: offset, limit, sort (Option[Sorting]: the heading clicked), cursor (the one the page before gave)
  api.list(filters(), request.offset, request.limit, request.sort)(
    r => done(Right(Page(r.entities, total = Some(r.total)))),
    e => done(Left(e.getMessage)))                     // the fetch must always complete
})
filters.attach(_ => source.invalidate())                 // a new query: from the first page, late answers dropped
val table = VirtualTable.paged(source, _.name, Vector(
  GridColumn.served[Entity]("name", "Name", 260.0)(_.name),                   // sorted on the server by its heading
  GridColumn.served[Entity]("records", "Records", 100.0, align = TextAlign.End)(_.records.toString),
  GridColumn.served[Entity]("id", "Id", 90.0, sortable = false)(_.id)))
status := (if (source.searching()) "Searching…" else source.total().map(n => s"$n results").getOrElse(""))
source.error()                                           // why a page failed; source.retry() asks again
```

- `Paging.Anywhere` (the default): any page by its offset; the list is as long as `total` from the first answer on
  (which may change with each answer). `Paging.InOrder`: load more, a page after another, each asked with the cursor
  the one before gave (`Page.next`; none on the last), or by offset where the server gives none (its rows end at a
  short page or at `total`); the list is what has come and a page of placeholders while there is more.
- `ahead` (half a page each way) is how near the view a page is fetched; `concurrent` (2) how many are asked at once,
  nearest first; a page the view left before its turn is never asked for.
- `sort` (the table's, from its headings) and `invalidate()` start again at the first page and scroll to the top;
  whatever still comes for the query before is dropped.
- `replace(row)` puts a row changed on the server back; `kept` and `here` say what is held.
- Selection over a paged table: clicks, Shift and Primary choose loaded rows by key as a list does; Primary+A or the
  heading's box chooses every row of the query, those never loaded among them: `selection.all` is on and
  `selection.keys` holds the rows taken out since (a toggle takes one out). The table cannot list those rows —
  `chosenCount` counts them, `selectedItems` gives only the chosen rows that are here, and the app acts on its query
  less those keys on the server. `all` stays on across a new sort or filter (it is every row of the query as it now
  is); an app whose filter change should not carry it over calls `table.selection.clear()`. A Shift range chooses the
  rows it spans that are loaded, and its two ends; a row between that was never loaded has no key and is not in it.
- Rows not come yet: a `VirtualList` over a source draws `placeholder` in their place (a `PlaceholderRow`, sized to
  the row, the cursor and the selection shown on it), never the app's row with no item, and swaps the two as pages come
  and the rows scroll. The default is a faint bar (`VirtualList.blank()`); `placeholder @= Some(() => mine)` gives
  another, and `None` hands the app's row `item` None as before (`ListRow.present` says whether it has one). A
  table's rows draw a grey bar per cell themselves (its `placeholder` is None) unless the app gives one. The cursor may
  stand on a placeholder: the arrows move on, Enter and the menu do nothing there, and it moves onto the row as it comes.
- `loadingView` and `emptyView` (both None by default, on the list and on the table) show in the middle of the list's
  box, under a table's headings: the first while the source looks for a query's first page (`searching`), in place of
  the rows, whose pages are still asked for; the second when there are no rows once it has answered. The list keeps the
  focus meanwhile, and the arrows go on past it as they do past an empty list.

```scala
table.loadingView @= Some(VirtualList.loading())     // a spinner in the accent
table.emptyView @= Some(VirtualList.empty())         // "No results" in the language in use: Words("noResults")
list.placeholder @= Some(() => new MyGhostRow)       // or None: the app's row, with no item
```

### TabGroups (`everyui.kit`)

Tabs in groups, as IntelliJ splits its editors: each group a `TabBar` over what its tab being shown shows, the groups in
`SplitPane`s whose handles drag, across and down. `new TabGroups[K](label, content, id, lead, allowsTwice)`: `content`
makes what a tab shows the first time it is shown, and it is kept while the tab is open, in whichever group it moves to,
then disposed of as it closes; `id` names a tab for the bars and the saved layout.

```scala
val editor = new TabGroups[File](_.name, f => new FileView(f), _.path, f => TabLead.Icon(iconOf(f)), allowsTwice = _.isFile)
editor.open(readme)                                  // in the focused group, or shown where it is open already
editor.tabMenu @= (f => List(MenuItem("Reveal in tree", () => tree.reveal(f))))
editor.addMenu @= Some(g => List(                   // each group's "+", its menu made for that group
  MenuItem("New file", () => editor.openIn(g, File.untitled())),
  MenuItem("Open…", () => pickFile(f => editor.openIn(g, f)))))
editor.commands(Keymap.global)                       // tabs.openRight, openDown, nextGroup, previousGroup, close, maximize
val saved: Var[TabLayout] = Stored("editor", "layout", TabLayout())(using TabLayout.codec)
editor.restore(saved(), path => files.get(path))
editor.layoutChanged.attach(l => saved @= l)
```

A tab's menu has Close, Close Others and Close All, then Close Tabs to the Left and Close Tabs to the Right, as
IntelliJ has them (`closeBefore(g, k)` and `closeAfter(g, k)`: the tabs of its group before it in the reading order, or
after it, first to last, the tab itself staying). Their words say the side as seen (`TabGroups.closeLeftWord`,
`closeRightWord`, in EveryUI's eleven languages) and the menu picks by `Direction` which closes which: left to right
Left closes those before it, right to left those after it, which lie to its left, so the word is true of the screen
whatever the language and direction (unlike Move Right, whose key is the reading direction's after, its translation
saying the side); each is shown but not enabled with no tab that side (the first tab has none to its left, left to
right). Open Right and Open Down, which open it in a new group after its group (by the reading direction: on the
left, right to left) or below it; Move Right, Left, Down and Up, always on the menu, to the group that way, or, where
there is none, into a new group split off that way (`moveBeside(g, k, vertical, after)`, Right being after by the reading direction as Open Right is); a group's only tab with no group that
way shows Move there but not enabled, as it would only make its own group again (`canMoveBeside`). A move never asks
`canClose` and takes the tab's content along (or is shown by the new group's view, for a key `sharesGroupContent`
picks), the focus following it. Unsplit puts the group's tabs into the group beside it; then come the app's
`tabMenu`. A tab dragged onto another group goes in among its tabs, and onto a group's edge (lit while it is over it)
splits the group there; Escape lets it go. A key shows in one group at a time, moved rather than opened again, unless
`allowsTwice` says it may show in two (a file in both halves of a split), each with its own content; a group's only
tab that may not show twice does not open right or down. A group left empty closes, the focus going to the one in its
place; the last stays, saying so. `focusedGroup` is the group the focus is in or was last; `open(k)` opens there, and
`openIn(g, k)` in `g`. `addMenu` (`Option[TabGroup[K] => List[MenuItem]]`, None by default) gives every group a "+"
after its last tab (`TabBar.addMenu`, above), groups made later by a split, a move or a drag too, its menu made for the
group whose "+" was pressed so the app opens its new tabs there with `openIn`; each "+" goes with its group, and
`addLabel` names them all. `contentBackground` (`Option[Color]`, None for the theme's background) fills the area under
every group's tabs, groups made later too: `Some(Color.Clear)` lets a picture behind the screen (a `Backdrop`) show
through what the tabs show, the strip of tabs keeping the theme's background; `barBackground` (the same, for every group's strip of
tabs) gives the strip one too, a colour with some alpha letting the picture through it, the tab shown keeping its mark.
`barShown` (`Var[Boolean]`, true by default) set false hides every group's strip, groups made later too, and what each
shows fills its whole group, as a phone shows one view at a time with the app listing the open ones its own way (a
drawer): the tabs, their order, the one shown, the groups and their splits stay as they are and `open`, `close` and the
rest work as ever, nothing is dragged and no "+" drops its menu, and a tab focused as it goes gives the focus to what
it shows. Set true again, the strips are back as they were.
`commands` puts the actions on a keymap, as Primary+\ (open right), Primary+Shift+\ (down), Primary+Alt+Right and Left
(the next and the previous group), Primary+W or Primary+F4 (close) and Primary+Shift+Enter (maximize, below), which
the app can `rebind`. Arrows keep to the focus layer's rules: Down from a bar goes into what it shows, Up comes back,
and a split's arrows cross it. `tabLayout` is how it all lies, a `TabLayout` tree (the groups' tabs by id and the one
shown; the splits' direction and share), plain enough for fabric (`given RW[TabLayout] = RW.gen`) and kept as JSON
without it (`TabLayout.codec`);
`layoutChanged` tells each change and `restore` lays a kept one out again, leaving out what it no longer finds.
`setAside()` takes every group off the screen whole, its tabs, their contents and the splits between them as drawn,
and leaves one empty group; `putBack(aside)` puts them back as they were, the one maximized and the focused group
too, closing what shows meanwhile as `restore` does: an app showing one workspace's tabs at a time puts a workspace's
tabs back with nothing made or measured again, where `restore` makes every tab and its slot again. A `TabsAside` never
put back is the app's to `dispose()`, its contents with it. Tabs opened meanwhile (a pinned file kept through the
switch) close as the set-aside ones come back; open them again after `putBack`.

```scala
val asides = mutable.Map.empty[String, TabsAside[File]]
def switchTo(next: String): Unit = {
  asides(current) = editor.setAside()
  asides.remove(next).foreach(editor.putBack)   // a first visit opens its tabs in the empty group instead
  current = next
}
```

What is out of sight can be let go after a while (`evictAfter: Var[Option[FiniteDuration]]`, five minutes by default, as
EveryUI saves memory for every app; None lets nothing go and sets no timer): a tab's content out of sight that long is disposed of and made again through
`content` as its tab is next shown, so the app makes it from its own state (the file, the scroll position, the draft
it keeps). Out of sight is a tab not shown in its group, a group hidden by another maximized, or a whole set aside: a
`TabsAside` keeps its groups, tabs and splits however long it is aside, and its contents only as long as `evictAfter`
says, `putBack` making each again as it shows. Never let go: the tab shown, one that keeps its place (`keepsMounted`:
a page of the web, a video), one marked `dirty`, and any `evictable` (`Var[K => Boolean]`, every one by default) says
to keep. A group's shared view (`groupContent`) goes once every tab sharing it may go and none has shown for that
long, and the one made again is told the tab it shows (`GroupContent.show`). Letting go is no change of layout:
`layoutChanged` hears nothing of it, nor of the content made again. `TabsAside.asideSince` is when it was set aside,
for an app keeping a few workspaces to dispose of the oldest. One timer serves every group and every set aside, set
for the next to fall due.

```scala
editor.evictAfter @= Some(10.minutes)
editor.evictable @= (d => !d.isBuilding)   // the app keeps what it would rather not make again
asides.filter(_._2.asideSince < now - 1.hour.toMillis).foreach { case (k, a) => a.dispose(); asides.remove(k) }
```
A tab closes only once `canClose` (`K => Task[Boolean]`, always true by default) lets it, by the ×, the menu, the keys
and `closeAllTabs()`: the app asks as it likes (`Dialogs.saveChanges`) and a tab it answers false for stays. It is asked
for a key's last tab only, a second view of it closing at once. Close Others, Close All and the closes to a side ask
one tab at a time, in order, and stop at the first that stays, those before it closed. A close asked again while its
answer is awaited does nothing. Disposing of the groups asks nothing (it cannot wait): an app closing its window asks
`closeAllTabs()` first.
`tab(k)` finds a key's tabs in every group, and `dirty(k, on)` puts a dot after their label (`isDirty`, `dirtyKeys`), on
tabs opened later too.

One group can be shown alone over the whole area, as VS Code maximizes a group and IntelliJ hides the other splits:
`maximize(g)` hides every other group and the handles between them, closing nothing (their tabs, the tab each shows,
each content alive off the screen as a tab not shown is, and every split's ratio, nested ones too, kept as they were),
and `unmaximize()` lays them out again exactly as they were; `toggleMaximized()` does one or the other for the focused
group. `maximized` (`Val[Option[TabGroup[K]]]`) says which, for an app's own menu ("Restore") or a mark; nothing is
maximized while there is one group. The tab's menu has Hide Other Groups after Unsplit while there are two groups or
more, and Show All Groups while one is maximized (`TabGroups.maximizeWord`, `unmaximizeWord`, in EveryUI's eleven
languages); `commands` adds `tabs.maximize` on Primary+Shift+Enter, which toggles it. Whatever would land where the
person cannot see it lays every group out again first: `open` or `openIn` into a hidden group (or of a key open in
one already that may not show twice), a split (Open Right and Down, a drag onto the group's edge), a move to another
group (`move`, Move Right and the rest), Unsplit, `restore`, and the maximized group's last tab closing (it closes, and
the rest show); so does the hidden groups closing until it is the only one. A tab opened into the maximized group
itself, and one reordered among its tabs (by a drag, which lands only in the group that shows), leave it maximized.
While it is, the focus stays in it (it moves in as it is maximized), and the next and previous group go nowhere else.
Maximizing is not a change of layout: `tabLayout` stays the whole layout, as a saved one should, and `layoutChanged`
is not told either way; hear `maximized` instead.

```scala
editor.tabMenu @= (f => List(if (editor.maximized().nonEmpty) MenuItem("Restore", () => editor.unmaximize())
  else MenuItem("Focused", () => editor.groups().find(_.has(f)).foreach(editor.maximize))))   // after the groups' own
```

The keys `sharesGroupContent` picks show one view per group rather than a content each: `groupContent` makes a
`GroupContent[K]` for a group the first time it shows such a key, `show(k)` tells it which it shows now and `hide()`
when the group shows another kind of tab or none; it lives as long as the group and is disposed of with it. A key moved
in, or opened in a second group, is shown by that group's view. One editor per group, while terminals and
conversations keep a content each:

```scala
val editor = new TabGroups[Doc](_.name, d => new Terminal(d), _.id, sharesGroupContent = _.isFile,
  groupContent = _ => new GroupContent[Doc] { override def show(d: Doc): Unit = code.model @= modelOf(d) })
editor.canClose @= (d => if (!editor.isDirty(d)) Task.pure(true)
  else Dialogs.saveChanges("Save changes to " + d.name + "?", "").flatMap {
    case SaveChoice.Save => save(d).map(_ => true)
    case SaveChoice.Discard => Task.pure(true)
    case SaveChoice.Cancel => Task.pure(false)
  })
```

`demo=tabgroups` has four files, a terminal and a conversation in three groups: the files in one view per group, the
others a view each, each counting since it was made; two files hold unsaved work and ask before they close; each
group's "+" opens a new file, terminal or conversation in it; its layout kept; M or Primary+Shift+Enter shows the
focused group alone, or every group again (`maximized=<i>` starts with that group alone). Tabs are not dragged on a
television, which has no pointer; the menu and the keys do it all there.

### Tag (`everyui.kit`)

A word in a small coloured pill, for a cell or a row: solid (`new Tag("main", Theme.accent())`, the word white or near
black to read on it) or `soft` (a wash of the colour with an edge and the word in it). `Tag.tone("success")` names a
colour of the theme (accent, success, warning, danger, info, muted, text, or a palette extra). It takes no room while
its word is empty. `everyui.component.Chip` is the older fixed pill, which stays as it is.

## Voice audio (`everyui.audio`)

For a voice mode that sends what is said to a server's speech to text and plays back its text to speech: the
microphone as a stream of PCM chunks, and a player that plays PCM chunks as they arrive. Both are raw 16-bit mono
PCM, as `Array[Short]` (`chunk.bytes` and `Pcm.toBytes` give the little-endian bytes most services take, and
`Pcm.fromBytes` reads them back). Everything is heard on the thread that draws.

```scala
import everyui.audio.{CaptureEnd, Microphone, Pcm, PcmPlayer}

val player = new PcmPlayer(24000)                       // the rate the text to speech sends
player.drained.attach(_ => listening @= true)           // it has said everything queued
speech.onAudio(bytes => player.play(Pcm.fromBytes(bytes)))   // the app's own connection

val capture = Microphone.capture(sampleRate = 16000, frames = 2048)(
  chunk => {
    meter @= chunk.level                                // RMS, 0 to 1
    if (chunk.level > 0.05 && player.playing()) player.stop()   // barge-in: flushes at once, no drained
    transcriber.send(chunk.bytes)
  },
  why => if (why == CaptureEnd.Denied) Toast.show("The microphone is off"))
...
capture.stop()                                          // the rest comes as a shorter last chunk, then Stopped
```

- `Microphone.supported` and `PcmPlayer.supported` say whether this platform can at all: the web, the desktop and
  Android can; a Roku and an Apple TV cannot (a capture ends at once with `Unavailable`, and a chunk played is over
  at once, unheard).
  On Qt neither waits on Qt Multimedia, whose backend (FFmpeg's, asking every hardware decoder as it is made) held
  the drawing thread 0.6 to 1.8 s on the first question: it is made on a thread of its own once the first window has
  been drawn, and until its answers are in (about a second later) both answer `true` where the build has
  everyui-qt-media (a capture then finds out whether a microphone is there, ending `Unavailable` where none is). Asked
  again after, they are Qt Multimedia's own: whether there is a default microphone and default speakers.
- The platform records at its own rate (48 kHz, usually) and the chunks are resampled to `sampleRate`, averaged
  going down so little folds back as noise. Chunks are exactly `frames` long except the last.
- `ended` hears one of `Stopped`, `Denied`, `Unavailable` (no microphone), `Lost` (unplugged, or taken by the
  system) or `Failed(message)`, once, after the last chunk.
- Permission: the first capture asks. On the web that is the browser's prompt (the page must be served over HTTPS
  or from localhost). On Android the app's manifest must declare
  `<uses-permission android:name="android.permission.RECORD_AUDIO" />`, and for a television
  `<uses-feature android:name="android.hardware.microphone" android:required="false" />`; the runtime prompt is
  asked for then. A Mac asks the first time the desktop opens a line.
- Echo: `echoCancellation` (on by default) asks the platform to take the player's sound out of the microphone, so
  the person can talk over it. The web passes it to `getUserMedia` (with noise suppression and gain control);
  Android records from VOICE_COMMUNICATION and turns on an `AcousticEchoCanceler` where the device has one (off, it
  records from VOICE_RECOGNITION). Java Sound has none, so on the desktop use a headset or the sound server's echo
  cancelling (PipeWire's echo-cancel module).
- Autoplay: a browser makes no sound until the person has touched the page. EveryUI resumes the page's audio on the
  first pointer or key, so start voice from a tap; sound queued before one waits for it.
- Playback is gapless while chunks arrive faster than they play. `drained` fires once when the queue runs dry
  after the last chunk, including when the next chunk is merely late, so the app knows whether more is coming.
  `stop()` silences it at once and fires nothing; `volume` is 0 to 1; `close()` lets the platform's output go.
- The web records through an AudioWorklet whose code ships inside `everyui-web` (a Blob URL), falling back to a
  ScriptProcessor where there is no AudioWorklet; the desktop through `TargetDataLine` and `SourceDataLine`;
  Android through `AudioRecord` and a streaming `AudioTrack` used as an assistant's speech.
- `demo=voice` in the example app records with a level meter, plays back what it recorded (or, with Loopback,
  as it is heard), and streams a tone that Stop cuts off.

package everyui.app

import everyui.example.ExampleApp
import everyui.render.Platform

/** The single entry point every backend runs.
  *
  * `demo=<name>` on the launch (`?demo=` in the page URL, `--demo=` on the desktop and tvOS, `--es demo` on
  * Android, `demo.txt` in a Roku sideload — `Platform.launchArg`) picks what runs; the Roku compiler collects
  * `@main` and calls it from the generated scene, and Scala.js links it as the module initializer, so there can
  * only be one.
  *
  * `overlaps=1` turns the overlap check on (`Overlaps.warn`) whatever runs, and `undisposed=1` the warning for a
  * component taken out of its container and left (`Component.warnUndisposed`); `shotafter=2` saves the frame two
  * seconds in, with `--screenshot=` on the desktop.
  *
  *   animation  youi's AnimationExample, in youi's example app (the default)
  *   durable    the network module's example: a durable socket to `socket=<url>` (tools/check.sh)
  *   net        the app's own files (its translations, a file by its path, one it lacks) and HTTP and a WebSocket to
  *              EveryUI's `server/` (`server=http://host:8731`), each check logged (NetDemo)
  *   input      the input model: focus, the arrows, Enter and the pointer (`probe=1` drives it itself)
  *   hello      the original seam proof plus the frame-rate probe
  *   remote     what a split Roku channel fetches (RokuChannel.remote): a picture, a face, Chinese words, a
  *              translation and an effect
  *   bench      reactify's per-operation cost
  *   easings    every easing curve as numbers
  *   blur       blur as the screensaver draws it: a photo over its blurred copy, and a blur coming clear
  *   hidden     what is made or changed in a hidden panel has its size when the panel shows
  *   autofill   a sign-in and a contact form as autofill and password managers see them
  *   fields     the platform's own text fields as a person types in them: a name, an email address, a PIN, a search box
  *              and a box of lines under the keyboard (tvos/iosInputCheck)
  *   rtlscroll  a rail in a right-to-left language, as the web's own scroll holds it
  *   rows       a table of `n=` rows built and then grown a row at a time, timed
  *   swipe      a page of cards a tap is heard on, with a rail across it: a finger swipe scrolls either, however it
  *              starts, and a tap lands; where each comes to rest and each tap logged
  *   menu       a context menu with a submenu, and another in that, an entry lit while its submenu is open (MenuDemo)
  *   composer   a chat's composer: suggestions, attachments, @-mentions and /commands, a reply faked as busy
  *   filedrop   files dragged in from outside the app: a tree taking them into the folder under them, a box hearing where
  *              they are held and land (FileDropDemo; not on a Roku or an Apple TV: app/full)
  *   chat       a group room in a ChatView: streaming replies, tool calls, reasoning, 2000 earlier entries (`theme=light`,
  *              `rtl=1`, `offline=1`, `probe=1`, `author=log`, `queue=1` for a composer that queues while a reply comes)
  *   chatperf   how fast a long conversation opens: `n=` entries of a coding agent's transcript, built `at=` seconds in, timed
  *   leave      asking before the app is left (Platform.leaveGuard): `guard=on|off`, F and C set and clear a flag's guard,
  *              G adds a guard, R removes them, P moves within the app
  *   reparent   a focused field moved between containers, and a chat's composer between two conversations' views: Alt+M,
  *              Alt+T, Alt+F, Alt+C, Alt+K and Alt+L (ReparentDemo)
  *   fill       a filter that wraps over a list that fills the rest (Panel, `Component.flex`), the overlap check on; `bad=1`
  *              places the list by hand under a guessed height instead, which the check reports (FillDemo)
  *   kept       kept views put back: panels of tabs, paragraphs and a conversation switched between, each switch timed
  *              (`kept=<panels>`, `switches=`, `every=<ms>`, `narrow=1`, `perfCounters=1` for the counts; KeptDemo)
  *   busy       the app at work (AppBusy): idle, busy, a named progress, round and round (`title=1`: in the title too)
  *   motionstop motions taken away mid-cycle, each node left as it has itself: a busy Sync glyph turned into a done
  *              tick, a turn, a scale, a fade, a slide and a turn replaced by a fade (`stop=`, `again=`; MotionStopDemo)
  *   spinner    a button swapped for a spinner while its work runs (AsyncPress), the work just past spinAfter
  *              (`work=<seconds>`, `probe=1`)
  *   rings      Ring at four diameters, lit to four fractions, as a pie and thin (RingsDemo), to compare across backends
  *   pills      counts in small round pills, centred in them, at font sizes 9 to 12 and heights 14 to 20 (PillsDemo), to compare across backends
  *   ambient    endless motions over a still screen, to measure their cost (`motions=5`, `scrolled=1`, `back=<s>`)
  *   spinners   a desktop app's window while its agents work: busy marks on a rail, in rows and in a bar, to measure their cost
  *              (`busy=`, `rows=`, `ring=1`; SpinnersDemo)
  *   agentwork  Voidcraft's window while an agent works: a picture under translucent panels, a spinner, rings and a
  *              ticking time, to measure what it draws (`ring=0`, `tick=0`, `busy=0`; AgentWorkDemo)
  *   leaves     28 leaves falling over the screen and round again past its edge, as NaboTV's seasonal effects (`short=1`
  *              for 4 to 6 s cycles, `still=1` or `ticks=<s>` for a clock that stops; LeavesDemo)
  *   icons      a few icons the app names, and every icon (MaterialIcon.all) on "Show all icons": on the web the rest of
  *              the face is fetched only then (`all=1` shows them at once; IconsDemo)
  *   markdown   Markdown drawn by EveryUI: every kind of block, and the same document streamed in (`stream=1`, `at=`)
  *   logs       a pipeline's log in a LogPanel: ANSI colours, a stack trace, a progress bar drawn over itself, search,
  *              filters and level chips (`lines=`, `rate=`, `stream=0`, `wrap=1`, `theme=light`, `probe=1`), or the example
  *              server's log over a durable socket (`socket=ws://host:8731/logs`)
  *   richlist   a conversation list (RichList): 5000 in three sections, with unread counts, pins, a search and menus
  *              (`theme=light`, `collapsed=archive`), a few with an agent at work (`stop=<seconds>`)
  *   avatars    people's statuses on their avatars (Avatar.statuses) at 18 to 96 px, by an initial and a picture, busy,
  *              a face's own, and on a conversation list's rows (`theme=light`, `rtl=1`, `cycle=<seconds>`)
  *   blocks     a sidebar's conversations as blocks (RichStyle.Blocks): groups, workspaces open and closed, unread
  *              counts, long names, drags between blocks, a button to draw it as a tree (`style=tree`, `theme=light`,
  *              `rtl=1`, `collapsed=<keys>`, `groups=<keys>`, `find=<words>`)
  *   sections   a day's groups of tasks as section cards (SectionCard), each header the heading of its tasks, two
  *              open and one closed, one with no header, under a compact card of background work with a spinner, Clear
  *              and a sub-section (`backdrop=<picture>`, `see=`, `cards=1` for separate cards, `work=0` closed,
  *              `theme=light`, `rtl=1`)
  *   memory     an assistant's memories as blocks that expand in place to their whole Markdown with Pin and Delete,
  *              one at a time or several (`several=1`, `style=tree`, `theme=light`, `rtl=1`, `open=<keys>`, `find=<words>`)
  *   scale      the size the app is drawn at (UiScale), turned up and down over words, rows, a field, buttons and menus,
  *              kept on the device (`scale=<factor>`, `theme=light`, `rtl=1`)
  *   menus      a menu whose entries lead with letter tiles, pictures large and small, one that will not load, icons,
  *              a tick and nothing, with details under them, their words lined up (`theme=light`, `rtl=1`)
  *   svg        SVG pictures in avatars and image views, from the app's files, a server (by .svg and by its bytes) and a
  *              data: address, and one that is no picture (`svghost=`, `theme=light`)
  *   pictures   pictures from a server, over HTTPS, a 4K one decoded at the size drawn, SVGs, avatars, a blur, a tint, a
  *              404, no host, and a box asked for six in a moment showing the last (`picturehost=`, `public=`)
  *   wrap       a paragraph wrapped at three widths and in a box, cut to two lines, centred, at its end, Arabic, code
  *              as written, and emoji, a flag, CJK and Arabic in one line
  *   completion fields completing what is typed: To and Cc addresses between separators, a city by the whole field, a
  *              box of lines' #tags, and the city in a dialog (`dialog=1`, `theme=light`, `rtl=1`)
  *   letterspacing Material's type scale drawn plain and letter-spaced, each over a bar as wide as it measures
  *   italic     an empty list's and a search's labels upright and slanted, a paragraph, buttons and a field slanted
  *   weights    weights 300 to 800 in the bundled Open Sans and in faces of it registered as an app's (`six=1`)
  *   later      Platform.later on a later turn, in order, and 10,000 steps asking for the next one, one deep at most
  *   drawer     a side drawer over a screen, opened from a bar's Menu, its rows made a turn later (`rebuild=1`)
  *   readonly   read-only fields beside an editable one: a share link, a note and a key to choose and copy but not change
  *   textscroll boxes of lines in a page that scrolls: their words scrolled first, then the page (`contain=1` keeps it)
  *   typing     a field, a search box and a keyboard of the app's own typed into without the platform's keyboard (a Roku's
  *              phone app: ECP's Lit_ keys), each value logged (`probe=1` types itself)
  *   keyboard   the platform's keyboard where a field has none of its own (a Roku, an Apple TV): an email address, a
  *              password, a hidden PIN of digits and a search box, each value logged (KeyboardDemo)
  *   rtlwrap    paragraphs 560 wide that wrap in a right-to-left direction: an Arabic overview, the same cut to two lines,
  *              and one in English, each logging its laid-out size
  *   dispose    home, then a theatre guide shown once, then a calendar over home, which disposes of the guide: nothing
  *              that made it up is left reachable afterwards (DisposeSpec; `sgnodes all` on a Roku)
  *   browse     a kept Browse whose grid is read again on each visit, the focused card gone: words for loading, then new
  *              cards a second later; OK opens another screen, Back comes back; each focus move logged (BrowseDemo)
  *   textcut    words cut short to fit (maxWidth, maxLines) that were made before they were on the screen, and in a face
  *              still loading
  *   textmeasure wrapped words over a box as tall as their measured height: a question at 26 bold in 560 and sizes 18
  *              to 40 in 300 to 900, with blank lines, a long word and spaced lines (`page=1` to `page=3`)
  *   badge      list rows with long badges (a file's folder and counts), cut from the start to fit after the names at
  *              400 wide, whole where there is room, and cut in the middle and at the end (`rtl=1`)
  *   pdf        a PDF in a PdfView: the sample (SamplePdf), paged, zoomed and selected by the launch's words
  *              (`file=damaged`, `fit=page`, `zoom=`, `page=`, `select=1`, `src=`), what it does logged (PdfDemo)
  *   webview    a page of the web (WebView) that is pinged and answers: web/webview.html beside the web build, or
  *              `src=<url>` (the same page on another origin); an empty box where there is no engine to lend;
  *              `sandbox=none|scripts|<flags>` shows web/sandbox.html sandboxed, trying to reach the app
  *   webfit     a page fitted to its box: a 16 px "Hello" beside a 16-unit one with the page's innerWidth and DPR;
  *              `fit=height` a page sized to the height it says; `fit=scroll` one 9,000 CSS px tall in a scroll
  *   colors     the colour picker: on the page with alpha and presets, and in a dialog (`dialog=1`)
  *   charts     every chart (everyui.chart) on a daily briefing's data in a grid of cards: spend, meetings, mail per
  *              account, model use, a donut, a pie, a week by hour heatmap, meters, a gauge and stat tiles; New data
  *              eases them to the next (`live=1`, `theme=light`, `rtl=1`)
  *   dates      the date pickers: a date field and calendar, a range field and range calendar with presets, and
  *              their dialogs (`dialog=date|range`, `theme=light`, `lang=ar`, `today=`, `min=`, `max=`)
  *   sliders    sliders, range sliders and switches: steps, divisions, value labels, vertical, out of use (`theme=light`,
  *              `rtl=1`)
  *   captions   the device's caption setting as it changes, over a video that follows it until a subtitle track is
  *              chosen (`src=<stream>`)
  *   trickplay  trick-play thumbnails from a BIF and from tile sheets beside each other, following one place moved by
  *              -10 s and +10 s (`origin=`, `bif=`, `tiles=`, `at=<seconds>`, `auto=1` walks it) (TrickPlayDemo)
  *   tabs       tabs led by an avatar or an icon, and the ring around somebody at work, turning and stopped (`busy=0`,
  *              `add=1` for a "+" after the last tab, `theme=light`, `rtl=1`)
  *   tabgroups  tabs in groups split across and down, as an editor splits its files: menus, drags, each group's
  *              "+", a layout kept (`fresh=1`, `layout=<json>`, `probe=1`, `add=0`, `theme=light`, `rtl=1`)
  *   sidebar    a workspace laid out by hand: a tool rail, a sidebar whose edge drags its width (ResizeHandle), a header,
  *              and an editor beside an inspector kept at a width in pixels (SplitPane's `length`), both keeping their
  *              widths as the window changes (`width=`, `inspector=`, `folded=1`, `theme=light`, `rtl=1`)
  *   panes      a sidebar as stacked panes (StackedPanes): Folders, Conversations and Log, folding to their headers,
  *              sharing the height by handles, with actions and what the app keeps shown live (`sidebar=1` for 280 wide,
  *              `theme=light`, `rtl=1`, `collapsed=<folders,chats,log>`, `weights=<w,w,w>`, `probe=1`)
  *   offmain    a rail that glides with the focus, and a card changed off the thread that draws while the app is away:
  *              the rail glides as before once it is back (OffMainDemo)
  *   coach      a coach-mark tour: the screen dimmed but for each stop (Spotlight), the focus held there (Focus.confine),
  *              along a rail, OK held for a menu, OK to open, Play where only Back works, and Ask (`probe=1` walks it)
  *   quality    the quality level and the live measures behind it, a button for each level, and shadows, glides, motion
  *              and blur that each level draws differently (QualityDemo; `window=5`, `slow=2` and `level=Reduced`)
  *   launch     what the app was launched with, and each launch that reaches it once it runs (Platform.onLaunch): on a
  *              Roku, ECP's `/launch/dev?open=…` to a running or suspended channel, or `/input?open=…` (LaunchDemo)
  *   tv         the app as a TV runs it: two screens, Back between them and, on webOS, out of the app at the first
  *              (the system's own way), and its launches while it runs and its coming and going, logged (TvDemo)
  *   device     what the platform says of the device (its kind, name, version, safe area, input), a button that counts
  *              its presses, and errors thrown on purpose from a press and from a timer, each logged as Errors hears
  *              it (DeviceDemo)
  *   decodes    what the device says it decodes (Platform.decodes): HEVC Main and Main 10 in MP4, Matroska and TS, H.264,
  *              VP9, AV1 and the sounds, each logged and shown; on a Roku with roDeviceInfo's answers in full (DecodesDemo)
  *   userdata   the person's account details asked for as a sign-up or sign-in would (AccountDetails): on a Roku its
  *              own dialog (ChannelStore getUserData), elsewhere nothing shared (`auto=1`, `auto=email`, `fakestore=1`)
  *              (UserDataDemo)
  *   unwind     a form whose content is set once it is built, as NaboTV's last setup step: shown, or with `throw=deep` a
  *              throw at depth in the children change, told with its backtrace (UnwindDemo)
  *   audio      a looping track, a clip that takes the player from it and gives it back, and effects over both, the
  *              hand-offs logged ("[ui] audio: uiMedia2 demo-clip.wav takes the player from uiMedia1 demo-music.wav");
  *              `unfit=1` adds an effect a Roku cannot mix, reported as an error and played through the player (AudioDemo)
  *   player     a video over local test media (an MKV with two sound tracks and two subtitles, an MP4, a sound alone):
  *              play, pause, seeks, tracks, rate, volume and each end; `script=1` drives it, `src=` plays others,
  *              `cycle=<seconds>` lets one go mid-playback and opens another, again and again (PlayerDemo)
  *   corner     what an Apple device plays with AVPlayer: a video in a corner of the screen, and with `part=` a sound's
  *              spectrum, a silent backdrop, a clip kept, the media servers nearby (`src=`, `auto=1`: CornerDemo)
  *   railperf   a Home cut down to a move of the focus along a rail: a hero of words over `rails=<k>` rails of `n=<cards>`
  *              ringed cards that glide with the focus; OK takes the rail apart and builds it again, or starts `video=`;
  *              each move and each frame of 50 ms or more logged, `rokuperf=1` for a Roku's own counts, `lazy=1` the
  *              rails and their cards made as they come near the view (RailPerfDemo)
  *   home       a content site's Home on a phone: words over `rails=` rails (22) of `n=` poster cards (10), made lazily
  *              (LazyColumn, LazyRail) or with `lazy=0` all at once, to compare nodes, pictures and time (HomeDemo)
  *   moving     pictures that move: a grid of `n=` GIFs (30) with a button that stops and starts them, one that is still, and
  *              a picture of your own (`gif=`) (MovingDemo)
  *   masonry    a picker of pictures of every shape in masonry columns (VirtualMasonry): `n=` cards (600), more as the end
  *              comes near up to `most=` (3000), at least `min=` (160) wide; the cards made logged (MasonryDemo)
  *   pageopen   a title's page of about 200 components (a hero, tabs, `rails=` rails of `n=` cards) opened on OK and
  *              timed, taken apart after Back; `auto=<opens>` opens and closes it by itself (PageOpenDemo)
  *   dialogclose a menu of about 25 components over a title closed as a player opens in its place, the close and its
  *              frames timed; `open=0` closes it alone, `auto=<closes>` runs it by itself (DialogCloseDemo)
  *   buttoncost `n=` controls of a `kind=` (button, glyph, icon, toggle, highlight, text; all in turn by default) made
  *              and shown `reps=` times, each round timed (ButtonCostDemo)
  *   httpperf   `n=` requests to `url=` one after another and then all at once, each timed (`method=POST`, `body=`;
  *              `httplog=1` or `rokuperf=1` for where a Roku's time went) (HttpPerfDemo)
  *   hops       words and a column of chips changed every 150 ms from rapid's threads (`Task.sleep`), taken to the thread
  *              that draws (`Hop`) and logged; `n=<steps>`, `onscreen=1` to make them there (`onScreen`); not on a Roku or
  *              an Apple TV (app/full: FullDemos)
  *   treebadge  the same in trees; not on a Roku or an Apple TV (app/full: FullDemos)
  *   rowtips    a project's files in a tree, each with its whole path as its tip, shown as the pointer, the cursor or
  *              a finger rests on it (`n=<files>`, `menu=1`, `theme=light`, `rtl=1`); not on a Roku or an Apple TV
  *              (app/full: FullDemos)
  *   richtips   workspace tiles each with a rich tip (a RichTip: logo, icon lines, CPU and memory meters, a chart and an
  *              Open button in Sigil's, which is interactive), shown as the pointer, the focus or a finger rests on one
  *              (`open=<n>` opens one at once, `theme=light`), over a RichList of conversations and an Alerts menu whose items
  *              have tips (`row=<n>` opens line n's, `menu=<n>` the menu with entry n's); not on a Roku or an Apple TV
  *              (app/full: FullDemos)
  *   picker     a filtering picker narrowed by segment chips (a model picker by provider); not on a Roku or an Apple TV
  *              (app/full: FullDemos)
  *   voice      a microphone with a level meter, played back, and a tone that Stop cuts off (`probe=1` runs it itself); not
  *              on a Roku or an Apple TV (app/full: FullDemos)
  *   prejoin    a meeting's "ready to join?" page (the camera's picture, the microphone's level, their switches) that
  *              joins `livekit=` with `token=`, handing its tracks to the call; a browser only (app/full: PreJoinDemo)
  *   bell       a phone's chat: a bell whose long inbox goes up as a sheet to a finger, toasts kept clear of the header
  *              and the composer (`place=top`, `open=inbox`, `toast=undo`); not on a Roku or an Apple TV (app/full: BellDemo)
  *   agent      what the network client says it is (UserAgent), logged, and said to `http=` and as a socket opens to
  *              `ws=` (checks' AgentAndroidCheck); not on a Roku or an Apple TV (app/full: AgentDemo)
  *   platform   the platform's services: saving a file, the clipboard, passkeys (`rp=`), push notifications (`vapid=`),
  *              the location; not on a Roku or an Apple TV (app/full: FullDemos)
  *   zoom       a project map on a canvas that pans and zooms (ZoomCanvas): semantic zoom over 2,578 boxes, and a
  *              drawing whose routers are picked by a click; not on a Roku or an Apple TV (app/full: FullDemos)
  *   map        a slippy map (MapView): survey sections as polygons, a road, pins and a thousand clustered wells over
  *              tiles drawn in the page (`tiles=<template>`, `cluster=0`); not on a Roku or an Apple TV
  *              (app/full: FullDemos)
  *   graph      a project's module dependencies on a GraphView: layered, a broken rule in red, planned modules dashed,
  *              laid out again as a module is added (`flow=down`, `big=<n>`); not on a Roku or an Apple TV
  *              (app/full: FullDemos)
  *   forcegraph words seen together on a GraphView laid out by forces: a few hundred, draggable, with words added and
  *              removed (`n=<words>`, `measure=1`); not on a Roku or an Apple TV (app/full: FullDemos)
  *   transfer   files and a server: a POST answered with a file, saved (`HttpFiles.save`) and read as bytes, and a
  *              multipart upload of a JSON field and a file, made or picked (`api=<origin>`); not on a Roku or an Apple TV
  *              (app/full: FullDemos)
  *   capture    pictures the app takes of itself (Snapshot): a panel of words, a picture, a chart and a list as a PNG,
  *              the window, and the chart at three times its size from its figures, shown and saved (`probe=1`,
  *              `scale=2`, `photo=<url>`, `theme=light`); not on a Roku or an Apple TV (app/full: FullDemos)
  *   screenshot the app's own window taken as a picture and shown (Snapshot.window, Platform.screenshot), a password in it,
  *              and a picture chosen by the person (Files.pick), where the platform has a picker
  *   datatable  a DataTable of an app's rows: `n=` personas (500) sorted, filtered, chosen, copied and downloaded, and a
  *              small one (`theme=light`, `rtl=1`, `max=<pixels>`); not on a Roku or an Apple TV (app/full: FullDemos)
  *   rail       a rail of tiles 44 wide, no scrollbar and its ends faded, beside a list that fades too, over stripes
  *              (`theme=light`, `at=<pixels>`); not on a Roku or an Apple TV (app/full: FullDemos)
  *   quota      an admin console's usage in a RichList: meters whose colour turns as they fill, a subtitle beside
  *              its section's title or under it, sections with no count (`width=<pixels>`, `theme=light`,
  *              `style=blocks`); not on a Roku or an Apple TV (app/full: FullDemos)
  *   turns      a coding agent's conversation whose turn header names the turn at the top while its message is out of
  *              sight, with a file and a spinner, going back to it on a press (`theme=light`, `room=1`, `busy=0`,
  *              `at=<pixels>`); not on a Roku or an Apple TV (app/full: FullDemos)
  *   press      a drag over a scroll of buttons or a list that activates on a click presses nothing as it lifts, a
  *              tap does; badges hang past a plain column in a rail (`theme=light`); not on a Roku or an Apple TV
  *              (app/full: FullDemos)
  *   webboard   a web view in a rounded panel over a busy board, shown 3 s in and taken apart 30 s later, to measure
  *              what a page playing costs the app's frames and what is left after it goes (`page=<url>`, `at=`,
  *              `for=`, `web=0`, `tint=1`, `prewarm=1`); not on a Roku or an Apple TV (app/full: FullDemos)
  *   background what runs with the app closed (ExampleBackground): work scheduled once, at once and every 15 minutes,
  *              an ongoing notice whose Pause, Resume and Open run with the app closed (Open lands on
  *              /background/opened), the settings pages, the restarts heard, and pushes with buttons delivered in 3 s
  *              (Done, Approve and Deny run with the app closed) (`theme=light`); also at a launch to /background; not
  *              on a Roku or an Apple TV (app/full: FullDemos)
  *   looks      how a box and its words can look, a tile each, to compare a platform with the web (`theme=light`,
  *              `from=<n>`, `zoom=`: LooksDemo)
  *   system     what the platform gives under the app, each checked and logged: frames, children in their order, work put
  *              off, the network, memory, the device (SystemDemo)
  *   work       work of some seconds while a box moves, on the thread that draws and off it, with the longest time between
  *              two frames of each (`n=`, `stress=<seconds>`: WorkDemo)
  *   hands      what hands and ears meet: a page, a rail in it and a list dragged past their ends, by a finger that may
  *              start on a button, tips and the pointer's shape, a held key, a shortcut, a picture's words (HandsDemo)
  *   selfupdate the example updating itself on Android (`update=` a file or an address, `size=`, `sha=`, `when=`,
  *              `wifi=1`, `offer=1`, `busy=1`: SelfUpdateDemo); also at a launch to /selfupdate; not on a Roku or an
  *              Apple TV (app/full: FullDemos)
  *   launcher   shortcuts on Android's launcher, set, renamed, pinned and cleared, and its quick settings tile, changed
  *              and asked for (LauncherDemo); also at a launch to /launcher; not on a Roku or an Apple TV (app/full:
  *              FullDemos)
  *   notices    notices with an importance and buttons, and one drawn by the app (NoticesDemo); on an iPhone or an iPad
  *              its notifications: a message to reply to, an approval that asks for the unlock, the count on the icon
  *              (PhoneNoticesDemo); also at a launch to /notices; not on a Roku (app/full and app/apple: FullDemos)
  *   pinned     a server held to a key (`origin=`, `key=`, `auth=`; `call=`, `picture=`, `video=`, `strict=true`): a call,
  *              a picture and a video from it (PinnedDemo); not on a Roku (app/full and app/apple: FullDemos)
  *   pages      pages and files on an iPhone or an iPad, each step logged as `pages <step> ok` or what is wrong: a page,
  *              a picture and sounds from bytes (`save=bytes`, `later`, `url`, `stream` or `all` opens the system's sheet
  *              to save one) (PagesDemo; app/apple: FullDemos)
  *   sealed     records kept sealed under a key in the Keychain, one of them from the launch before (SealedDemo); an Apple
  *              TV, an iPhone and an iPad only (app/apple: FullDemos)
  *   passkeys   passkeys made and signed in with (`rp=<domain>`), and another site's page to sign in at (`page=<address>`,
  *              `close=<seconds>`) (PasskeyDemo); an Apple TV, an iPhone and an iPad only (app/apple: FullDemos)
  *   richedit   a rich editor on an iPhone's or an iPad's own text view, worked as a keyboard works it where the build is
  *              made to be driven, and dictation (`theme=light`, `dictate=1`, `check=0`: RichEditDemo) (app/apple: FullDemos)
  *   windows    several windows on an iPad, each a scene of the one process (`auto=1` opens a second, looks at both and
  *              closes it: ScenesDemo) (app/apple: FullDemos); the desktop's are WindowsDemo (app/desktop, app/qt)
  */
@main def main(): Unit = {
  val demo = Platform.launchArg("demo")
  // any demo, with the overlap check on (`overlaps=1`)
  if (Platform.launchArg("overlaps") == "1") everyui.layout.Overlaps.warn @= true
  // and the warning for a component taken out of its container and left (`undisposed=1`)
  if (Platform.launchArg("undisposed") == "1") everyui.component.Component.warnUndisposed @= true
  // and the frame as it is after so many seconds, for a screenshot (`shotafter=2`, with `--screenshot=` on the desktop)
  Platform.launchArg("shotafter").toDoubleOption.foreach(s => Platform.after(s, () => Platform.frozen()))
  if (demo == "hello") HelloWorld.run()
  else if (demo == "remote") RemoteDemo.run()
  else if (demo == "bench") ReactifyBench.run()
  else if (demo == "easings") EasingTable.run()
  else if (demo == "youibench") YouiBench.run()
  else if (demo == "durable") DurableDemo.run()
  else if (demo == "net") NetDemo.run()
  else if (demo == "input") InputDemo.run()
  else if (demo == "widgets") WidgetsDemo.run()
  else if (demo == "blur") BlurDemo.run()
  else if (demo == "backdrop") BackdropDemo.run()
  else if (demo == "edges") EdgesDemo.run()
  else if (demo == "hidden") HiddenDemo.run()
  else if (demo == "autofill") AutofillDemo.run()
  else if (demo == "fields") FieldsDemo.run()
  else if (demo == "rtlscroll") RtlScrollDemo.run()
  else if (demo == "rows") RowsDemo.run()
  else if (demo == "swipe") SwipeDemo.run()
  else if (demo == "menu") MenuDemo.run()
  else if (demo == "composer") ComposerDemo.run()
  else if (demo == "chat") ChatDemo.run()
  else if (demo == "chatperf") ChatPerfDemo.run()
  else if (demo == "longchat") LongChatDemo.run()
  else if (demo == "chatsoak") ChatSoakDemo.run()
  else if (demo == "bubbles") BubbleDemo.run()
  else if (demo == "marks") MarksDemo.run()
  else if (demo == "parked") ParkedDemo.run()
  else if (demo == "busy") BusyDemo.run()
  else if (demo == "motionstop") MotionStopDemo.run()
  else if (demo == "colors") ColorsDemo.run()
  else if (demo == "charts") ChartsDemo.run()
  else if (demo == "dates") DatesDemo.run()
  else if (demo == "sliders") SlidersDemo.run()
  else if (demo == "markdown") MarkdownDemo.run()
  else if (demo == "logs") LogsDemo.run()
  else if (demo == "richlist") RichListDemo.run()
  else if (demo == "avatars") AvatarsDemo.run()
  else if (demo == "blocks") BlocksDemo.run()
  else if (demo == "sections") SectionsDemo.run()
  else if (demo == "memory") MemoryDemo.run()
  else if (demo == "scale") ScaleDemo.run()
  else if (demo == "menus") MenusDemo.run()
  else if (demo == "holdmenu") HoldMenuDemo.run()
  else if (demo == "svg") SvgDemo.run()
  else if (demo == "looks") LooksDemo.run()
  else if (demo == "system") SystemDemo.run()
  else if (demo == "work") WorkDemo.run()
  else if (demo == "words") WordsDemo.run()
  else if (demo == "hands") HandsDemo.run()
  else if (demo == "taps") TapsDemo.run()
  else if (demo == "pictures") PicturesDemo.run()
  else if (demo == "wrap") TextWrapDemo.run()
  else if (demo == "completion") CompletionDemo.run()
  else if (demo == "narrow") NarrowDemo.run()
  else if (demo == "letterspacing") LetterSpacingDemo.run()
  else if (demo == "italic") ItalicDemo.run()
  else if (demo == "weights") FontWeightsDemo.run()
  else if (demo == "later") LaterDemo.run()
  else if (demo == "drawer") DrawerDemo.run()
  else if (demo == "readonly") ReadOnlyDemo.run()
  else if (demo == "speech") SpeechDemo.run()
  else if (demo == "textscroll") TextScrollDemo.run()
  else if (demo == "typing") TypingDemo.run()
  else if (demo == "keyboard") KeyboardDemo.run()
  else if (demo == "railperf") RailPerfDemo.run()
  else if (demo == "home") HomeDemo.run()
  else if (demo == "masonry") MasonryDemo.run()
  else if (demo == "playerbar") PlayerBarDemo.run()
  else if (demo == "httpperf") HttpPerfDemo.run()
  else if (demo == "pageopen") PageOpenDemo.run()
  else if (demo == "dialogclose") DialogCloseDemo.run()
  else if (demo == "buttoncost") ButtonCostDemo.run()
  else if (demo == "rtlwrap") RtlWrapDemo.run()
  else if (demo == "captions") CaptionsDemo.run()
  else if (demo == "share") ShareDemo.run()
  else if (demo == "screenshot") ScreenshotDemo.run()
  else if (demo == "photoplace") PhotoPlaceDemo.run()
  else if (demo == "trickplay") TrickPlayDemo.run()
  else if (demo == "dispose") DisposeDemo.run()
  else if (demo == "browse") BrowseDemo.run()
  else if (demo == "textcut") TextCutDemo.run()
  else if (demo == "spinner") SpinnerDemo.run()
  else if (demo == "rings") RingsDemo.run()
  else if (demo == "pills") PillsDemo.run()
  else if (demo == "ambient") AmbientDemo.run()
  else if (demo == "spinners") SpinnersDemo.run()
  else if (demo == "agentwork") AgentWorkDemo.run()
  else if (demo == "leaves") LeavesDemo.run()
  else if (demo == "icons") IconsDemo.run()
  else if (demo == "textmeasure") TextMeasureDemo.run()
  else if (demo == "webview") WebViewDemo.run()
  else if (demo == "pdf") PdfDemo.run()
  else if (demo == "webfit") WebFitDemo.run()
  else if (demo == "badge") BadgeDemo.run()
  else if (demo == "tabs") TabsDemo.run()
  else if (demo == "tabgroups") TabGroupsDemo.run()
  else if (demo == "panes") PanesDemo.run()
  else if (demo == "sidebar") SidebarDemo.run()
  else if (demo == "offmain") OffMainDemo.run()
  else if (demo == "coach") CoachDemo.run()
  else if (demo == "quality") QualityDemo.run()
  else if (demo == "launch") LaunchDemo.run()
  else if (demo == "tv") TvDemo.run()
  else if (demo == "device") DeviceDemo.run()
  else if (demo == "decodes") DecodesDemo.run()
  else if (demo == "userdata") UserDataDemo.run()
  else if (demo == "lifecycle") LifecycleDemo.run()
  else if (demo == "unwind") UnwindDemo.run()
  else if (demo == "confirm") ConfirmDemo.run()
  else if (demo == "audio") AudioDemo.run()
  else if (demo == "audioflip") AudioFlipDemo.run()
  else if (demo == "player") PlayerDemo.run()
  else if (demo == "corner") CornerDemo.run()
  else if (demo == "leave") LeaveDemo.run()
  else if (demo == "reparent") ReparentDemo.run()
  else if (demo == "fill") FillDemo.run()
  else if (demo == "kept") KeptDemo.run()
  else if (demo == "seam") SeamDemo.run()
  else if (!FullDemos.run(demo)) ExampleApp.main()
}

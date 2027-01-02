// EveryUI's render library ABI: what the program (on Scala Native, linked with it; or on the JVM, through FFM, the
// layer a shared library) asks of the layer that draws it. Nothing here names a toolkit: Qt 6 Widgets carries it on
// Linux (everyui_qt.cpp), and a Win32 or AppKit layer can carry the same calls. The program's bindings are generated
// from these declarations (project/QtAbi.scala), so each is written as that reads it: one a statement, of the types
// used here.
//
// A node is a number; 0 is none, or the window. Strings are NUL-terminated UTF-8, borrowed for the call; a string the
// library returns is the caller's, given back with eui_free_str. Every call is made on the thread that called eui_init,
// but for eui_after, which any thread may call. Events come back through the one callback eui_init is given, on that
// thread too.
#ifndef EVERYUI_H
#define EVERYUI_H

#include <stddef.h>
#include <stdint.h>

#ifdef __cplusplus
extern "C" {
#endif

// (node, event, a, b, text) -> handled. Pointer events: a and b are the point in the root's coordinates and text is
// "button serial". Keys: text is the web's name for the key and a the modifier bits (1 Control, 2 Meta, 4 Alt, 8
// Shift); the answer says whether the key was taken. A field's value and a dialog's files come as text.
typedef int32_t (*eui_event_fn)(uint64_t node, int32_t event, double a, double b, const char *text);

enum eui_kind { EUI_BOX = 0, EUI_TEXT = 1, EUI_IMAGE = 2, EUI_FIELD = 3, EUI_SECRET = 4, EUI_AREA = 5, EUI_VIDEO = 6, EUI_AUDIO = 7 };

enum eui_prop {
  // numbers (eui_set_f64, eui_get_f64)
  EUI_X = 1, EUI_Y, EUI_WIDTH, EUI_HEIGHT, EUI_ROTATION, EUI_SCALE, EUI_OPACITY, EUI_RADIUS, EUI_FONT_SIZE,
  EUI_LINE_HEIGHT, EUI_LETTER_SPACING, EUI_BLUR, EUI_BORDER_WIDTH, EUI_WRAP_LIMIT, EUI_DARKEN, EUI_BASELINE,
  // read only: how far a box of lines has scrolled its words, down and across (pixels)
  EUI_SCROLLED_Y, EUI_SCROLLED_X,
  // whole numbers and flags (eui_set_i32, eui_get_i32)
  EUI_VISIBLE = 20, EUI_CLIP, EUI_WRAP, EUI_FONT_WEIGHT, EUI_ITALIC, EUI_SELECTABLE = 26, EUI_READ_ONLY,
  EUI_DISABLED, EUI_HEADING_LEVEL, EUI_CARET, EUI_SELECTION_START, EUI_SELECTION_END, EUI_FOCUSED, EUI_TAB_SIZE, EUI_PASS,
  // words selected with the pointer: set, every word under the node selected; read, whether the selection reaches into it
  EUI_WORDS,
  // a box of lines keeping a turn of the wheel its words cannot take while they overflow (ScrollChain.Contain)
  EUI_CONTAINED,
  // passed over by a screen reader, with all it holds (Component.readerHidden: what a dialog covers)
  EUI_READER_HIDDEN,
  // an embed whose guest paints its ground itself: seen through as though its own box had a translucent one (Embed.groundByGuest)
  EUI_GUEST_GROUND,
  // words (eui_set_str, eui_get_str)
  EUI_TEXT_P = 40, EUI_COLOR, EUI_BACKGROUND, EUI_FONT_FAMILY, EUI_IMAGE_P, EUI_PLACEHOLDER, EUI_TEXT_ALIGN,
  EUI_TOOLTIP, EUI_CURSOR, EUI_A11Y_LABEL, EUI_A11Y_ROLE, EUI_VALUE, EUI_BORDER_COLOR, EUI_SHADOW, EUI_TEXT_SHADOW,
  // (EUI_INFO read of 0 is the layer's; of a window's root or a popup's node, the renderer drawing that window)
  EUI_TITLE, EUI_INFO, EUI_TOOLKIT, EUI_LANGUAGE, EUI_COLOR_SCHEME,
  // the window's, read only; the last two the words selected with the pointer, as text and as their outline for a copy
  EUI_LIVE = 60, EUI_ZONE, EUI_REFRESH, EUI_SELECTED, EUI_WORDS_TEXT, EUI_WORDS_COPY,
  // words: a paint ("linear <angle> <stops>", "radial <x> <y> <radius> <stops>"), "width #hex", "#hex radius", "#hex",
  // "<across 1|2> <start> <end>", an SVG document, "ltr" "rtl" "auto" or "", words, "name=value ...", a picture
  EUI_GRADIENT = 70, EUI_TEXT_GRADIENT, EUI_TEXT_OUTLINE, EUI_FOCUS_RING, EUI_TINT, EUI_FADE, EUI_FIGURES, EUI_DIRECTION,
  EUI_DESCRIPTION, EUI_SEMANTIC_STATE, EUI_ICON, EUI_MULTIPLY,
  // what a node is when words selected across it are copied (Component.copyAs): an HTML block's tag, or "none"
  EUI_COPY_AS,
  // what shows its name and its description on the screen (Component.labelledBy, describedBy): another node, by its id in
  // decimal, or "" for none
  EUI_LABELLED_BY, EUI_DESCRIBED_BY,
  // a player's: its source (words), languages ("audio text") and a track chosen ("audio 1", "text off"); playing,
  // looping, muted and covering its box (flags); volume, rate, position (seconds: set to seek), where it starts; and,
  // read only, its length, whether it waits for data and its picture's size
  EUI_MEDIA_SOURCE = 100, EUI_MEDIA_LANGUAGES, EUI_MEDIA_TRACK, EUI_MEDIA_PLAYING, EUI_MEDIA_LOOP, EUI_MEDIA_MUTED,
  EUI_MEDIA_COVER, EUI_MEDIA_VOLUME, EUI_MEDIA_RATE, EUI_MEDIA_POSITION, EUI_MEDIA_START, EUI_MEDIA_DURATION,
  EUI_MEDIA_WAITING, EUI_MEDIA_VIDEO_WIDTH, EUI_MEDIA_VIDEO_HEIGHT,
  // words the layer cuts itself as they are drawn (TextView, through RenderNode.setTextCut): "<width> <lines> <side>",
  // a line cut at `width` with an ellipsis at its side (end, start or middle), or the lines the words wrap to cut at
  // `lines` with one at the end; "" for no cut; read, the words as drawn (words). Read only: whether they are cut short
  // (a flag), and the box they are drawn in, the program's pixels (numbers)
  EUI_CUT = 120, EUI_ELIDED, EUI_DRAWN_WIDTH, EUI_DRAWN_HEIGHT,
  // a picture of more than one frame (an animated GIF, a WebP): whether it plays them while it is seen (a flag; off, it
  // keeps the one it shows), and, read only, whether it has them (a flag). Of words: whether the pictures in their runs do
  EUI_IMAGE_PLAYING = 130, EUI_IMAGE_MOVES,
  // whether a picture is smoothed as it is drawn larger than it is (a flag; off, each of its pixels is a square)
  EUI_IMAGE_SMOOTH = 132
};

enum eui_event {
  EUI_DOWN = 1, EUI_UP, EUI_CLICK, EUI_MOVE, EUI_ENTER, EUI_LEAVE, EUI_WHEEL, EUI_MENU,
  EUI_VALUE_E = 10, EUI_ACTION, EUI_FOCUS_IN, EUI_FOCUS_OUT, EUI_SELECTION,
  // a key: `a` the modifiers held, `b` what a Mac's Option makes of it (optionKey in everyui_qt.cpp)
  EUI_KEY_DOWN = 20, EUI_KEY_UP,
  EUI_TIMER = 30, EUI_FRAME, EUI_RESIZE, EUI_WINDOW_FOCUS, EUI_CLOSE, EUI_FIRST_PAINT, EUI_PLACED, EUI_DIALOG,
  EUI_PRESENCE, EUI_SCHEME,
  EUI_LINK = 40, EUI_MEDIA, EUI_PASTE, EUI_PASTE_FILES, EUI_PINCH, EUI_DROP, EUI_SOUND, EUI_POPUP, EUI_PDF_DRAWN,
  EUI_WEB_MESSAGE, EUI_WEB_FOCUS, EUI_WEB_REQUEST, EUI_WEB_DOWNLOAD,
  // the window's: a press went down on words that can be selected (EUI_SELECTABLE), a selection begun
  EUI_WORDS_PRESSED,
  // a security key's request on a WebView's page (eui_web_auth), as it changes
  EUI_WEB_AUTH,
  // the call's page (everyui_qt_web.cpp: eui_web_call): what it says, what it asks of the person, its loading
  EUI_WEB_CALL,
  // the system's network, as it changes (eui_online): a 1 where it has one, 0 none
  EUI_ONLINE,
  // a picture decoded off the drawing thread (eui_image_decode): a the request, b 1 decoded or 0
  EUI_PICTURE,
  // a box of lines' words: how tall they are as it lays them out and draws them (a, in the app's units: each line's
  // height as its document places it, its document's margins and its frame), told once it is listened for and as it
  // changes (its words, its width, its face): what a growing TextArea is as tall as
  EUI_WORDS_HEIGHT,
  // where a WebView's page has gone, as each navigation of its top document commits: a 1 the source the program gave it,
  // else 0, text the address
  EUI_WEB_ADDRESS,
  // a navigation a WebView's page is about to make (eui_web_asks), text the address, nothing sent there yet: the
  // program's answer 1 takes it, and it is not made
  EUI_WEB_ASK,
  // whether a node's picture has more than one frame to play (EUI_IMAGE_MOVES), as that changes: a 1 or 0
  EUI_PICTURE_MOVES
};

// the window and its loop
int32_t eui_init(const char *app, int32_t width, int32_t height, eui_event_fn callback);
// a font file's faces registered with Qt: 0 taken, 1 none read, 2 left out, a face of colour glyphs this Qt would draw as
// nothing (COLRv1's alone, where its FreeType has not COLRv1's paints), so what it would have hidden draws in its place
int32_t eui_load_font(const char *path);
// the loop, until the window closes or eui_quit; then the window, its nodes and the application let go, so nothing of the
// layer is called after it (but eui_after from another thread, which is dropped). What Qt's loop ended with: 0 as the app
// quits, otherwise what ended it (the X server gone: xcb's error, as Qt exits its loop with it)
int32_t eui_run(void);
void eui_quit(void);
// the window, its nodes and the application let go as eui_run lets them go once its loop is over, for a program that ends
// without it (the specs, which drive the layer without its loop): on the thread that called eui_init, the loop not
// running; nothing of the layer is called after it
void eui_end(void);
// once the program is ending (its shutdown hooks), after everything of Qt's it uses is loaded: where Qt is still up as the
// process exits (C's `exit`; its thread never came back to end it), the process ends there, with its status and its
// output flushed, rather than run C++'s teardown of Qt's statics with the application still there (Qt Multimedia's
// reached for one already gone). Nothing where Qt was ended. Linux (glibc's on_exit); nothing elsewhere. The JVM's: its
// hooks run before C's exit. Scala Native runs its hooks inside C's exit, after Qt's statics have gone, and a program
// whose exit (and main's return) is the layer's (EVERYUI_EXIT_WRAPPED, everyui_exit.cpp) has Qt let go, or its exit
// guarded, before C's handlers instead
void eui_exit_guard(void);
// A window is named by its content's node, its root (0: the first still open). The first is made by eui_init and given
// its root by eui_set_root; another is made by eui_window_open, its root a node in no window, and is shown by
// eui_window. Its events (EUI_RESIZE, EUI_WINDOW_FOCUS, EUI_CLOSE, EUI_FIRST_PAINT, EUI_PRESENCE) and a key that came to
// it are told with its root as the node. Closed for good (EUI_CLOSE, a 1), it is let go once the loop comes round; the
// last closed ends the loop, unless eui_keep_running.
// Whether the system has a network, as Qt's network information says (QNetworkInformation's reachability, its backend
// loaded the first time this is asked: NetworkManager's, GLib's or ConnMan's): 1 it has one (on the local network or
// further), 0 none, -1 where nothing says (no backend, or it does not know). Told as it changes from then on (EUI_ONLINE,
// to the window: a 1 or 0)
int32_t eui_online(void);
// a window: its size where above 0, and shown (1), hidden (0), brought to the front (2), closed (3: as a close the program
// held and let go; 4: as its close button closes it, the program asked first), minimised (5) or left (-1)
void eui_window(uint64_t win, int32_t width, int32_t height, int32_t shown);
// the app's id, before eui_init: its desktop file's name, the windows' Wayland app_id and X11 WM_CLASS
void eui_app_id(const char *id);
// before eui_init, where the app has embeds (everyui-qt-web): OpenGL contexts shared, as Qt WebEngine asks of the application
// it may start in later (its library is loaded only with the first embed), and the window composed through
// Qt's RHI from the first where raster draws it, so the first embed's view does not make it again (a quick window is
// the scene graph's, and its embeds items in it)
void eui_share_gl(void);
// the window put at x, y on the screen (its frame's corner), where the platform lets an app place it (X11, not Wayland)
void eui_window_place(uint64_t win, int32_t x, int32_t y);
// where a window is and its content's size, and whether it is shown: x, y, width, height, shown in out[0..4]
void eui_window_geometry(uint64_t win, int32_t *out);
// another window of the app's, `width` by `height`, its content `root` (a node in no window), made and not yet shown;
// 0 where it was made
int32_t eui_window_open(uint64_t root, int32_t width, int32_t height);
// the root of the window a node is in, 0 for none
uint64_t eui_window_of(uint64_t node);
// what the system says of a window: its screen's pixels to each of its own, whether it has the focus (1), its screen's
// refresh rate, whether it is minimised (1) and whether it is shown (1), in out[0..4]
void eui_window_facts(uint64_t win, double *out);
// where a window is (its frame's corner on the desktop, logical pixels; 0, 0 under Wayland, which says no place), its
// content's size, and whether it is maximised (1), in out[0..4]; and the name of the screen it is on (QScreen::name), given
// back with eui_free_str. EUI_PLACED (its root the node) says either may have changed: moved, resized, maximised or
// restored, or on another screen
void eui_window_frame(uint64_t win, double *out);
char *eui_window_screen(uint64_t win);
char *eui_window_handle(uint64_t win);
// a window put where a session kept it: its content `width` by `height` where above 0; with `placed`, its frame's corner
// at x, y on the screen named `screen`, or, where that screen is gone, on the primary screen, and either way held on
// the screen (never under Wayland, which places every window itself); and maximised, or not, as `maximized` says (as it
// is shown, where it is not yet)
void eui_window_restore(uint64_t win, int32_t x, int32_t y, int32_t width, int32_t height, int32_t maximized,
                        int32_t placed, const char *screen);
// Windows the compositor brings back under names of the app's (Wayland's xdg session management, where the compositor
// and the Qt it runs on have it; nothing anywhere else). Before eui_init, the session to resume: the id
// eui_window_session_id gave in an earlier run ("" none: a new one). After it, the session's id (given back with
// eui_free_str), "" where there is none. A window's name before it is first shown, its toplevel then restored under it
// (place, size, state, output) where the session knows it, and kept in it from then on: 1 where the compositor is asked
// to, 0 where nothing is (no session, or "" given). And a name forgotten: the compositor's of it removed from the session
void eui_window_session(const char *id);
char *eui_window_session_id(void);
int32_t eui_window_name(uint64_t win, const char *name);
void eui_window_forget(const char *name);

// the tree
uint64_t eui_node_new(int32_t kind);
void eui_node_free(uint64_t node);
void eui_set_root(uint64_t node);
void eui_insert(uint64_t parent, uint64_t child, int32_t index);
void eui_append(uint64_t parent, uint64_t child);
void eui_remove(uint64_t child);

// properties
void eui_set_f64(uint64_t node, int32_t prop, double v);
void eui_set_i32(uint64_t node, int32_t prop, int32_t v);
void eui_set_str(uint64_t node, int32_t prop, const char *s);
// a node's face at once (family, weight, size where above 0, slant, its line's height and baseline): laid out again once,
// where set one by one each laid its words out again
void eui_set_font(uint64_t node, const char *family, int32_t weight, double size, int32_t italic, double line_height,
                  double baseline);
double eui_get_f64(uint64_t node, int32_t prop);
int32_t eui_get_i32(uint64_t node, int32_t prop);
char *eui_get_str(uint64_t node, int32_t prop);
void eui_free_str(char *s);
// Qt's own plain tips (a node's EUI_TOOLTIP) held back (1) while the app draws a tip of its own, the one showing
// hidden; or let be again (0)
void eui_plain_tips(int32_t held);
void eui_select(uint64_t node, int32_t start, int32_t end);
void eui_measure_text(uint64_t node, double wrap, double *width, double *height);
// which of a text node's styled runs has its letters under x, y in its box (the app's units), -1 for none
int32_t eui_run_at(uint64_t node, double x, double y);
// where the words of its runs from character `from` up to `to` are drawn, in its box: x, y, width and height of a box for
// each stretch of a line, up to `room` boxes, and how many there are
int32_t eui_run_boxes(uint64_t node, int32_t from, int32_t to, double *out, int32_t room);
// styled runs of words, in place of a text node's words (flags: 1 italic, 2 underline, 4 strike, 8 its own letter
// spacing); a run with a picture is the picture, in an em and a quarter square; a link is heard as EUI_LINK
// the tracks a node runs on its own, a line each: "property seconds delay at:a:b ...", position, rotation, opacity or
// scale ("" stops them, and what they moved is the node's own again)
void eui_motion(uint64_t node, const char *tracks);
void eui_runs_clear(uint64_t node);
void eui_run_add(uint64_t node, const char *text, const char *family, int32_t weight, double size, int32_t flags,
                 const char *color, const char *background, double letter_spacing, const char *href, const char *image);

// pictures, by a file's path or by a name given their bytes (`length` 0: the picture of that name let go)
int32_t eui_image_add(const char *name, const uint8_t *bytes, size_t length);
// a file's picture (`length` 0: `name` its path) or a picture's bytes, under `name`, decoded by the layer's threads, then
// handed to the drawing thread in the order asked and told as EUI_PICTURE with the request's number, which this returns
// (0: nothing to wait for, a file that is an SVG); and what has been decoded where, `off <n> there <n> shown <n> order
// <names>` (the nodes given a file's picture decoded off the drawing thread among them)
uint64_t eui_image_decode(const char *name, const uint8_t *bytes, size_t length);
char *eui_image_report(void);
// the moving pictures: `playing <n> resting <n> drew <n> frames, holding <n> KB`, then a line each, `<node> frame <n> turn
// <n> for <n> ms at <w>x<h> <playing|resting|ended>`
char *eui_image_moving(void);
// how many times words have been laid out, and how many nodes of words there are: `laid <n> words <n>`
char *eui_text_report(void);
// how the layer came up, in ms: `init <n> app <n> renderer <quick|raster> rhi <0|1>` (eui_init, its QApplication, and
// whether raster's widgets are composed through the RHI: QT_WIDGETS_RHI), and where quick was asked for, `check <n>
// <how> window <n>` (whether Qt Quick can draw here, answered by `platform`, `api`, `qt`, `probe` or `asked`; the first
// quick window made)
char *eui_start_report(void);
int32_t eui_image_size(const char *name, double *width, double *height);
// a picture as `across` by `down` cells of its average colour (0xRRGGBB), row by row
int32_t eui_image_cells(const char *name, int32_t across, int32_t down, int32_t *out);
double eui_image_cache(int32_t *entries, double budget);
// pictures made as PNGs (given back with eui_free_bytes): a node (0 the window) at a scale over the background round it;
// a picture's bytes, or an SVG document, drawn `width` by `height`, fitted and centred where `fit`, over `fill`
uint8_t *eui_snapshot(uint64_t node, double scale, int32_t *width, int32_t *height, size_t *length);
uint8_t *eui_picture(const uint8_t *bytes, size_t length, int32_t width, int32_t height, int32_t fit, const char *fill, size_t *out);
void eui_free_bytes(uint8_t *bytes);

// input, time and frames
void eui_listen(uint64_t node, int32_t event);
// a box of lines' caret: where its line is in the node's box, its top (out[0]) and height (out[1]) in the app's
// units, its words' scroll taken; with `show`, its words scrolled first (the least) so it shows in the box, as typing
// scrolls them. 1 for a box of lines, 0 for anything else (nothing written)
int32_t eui_caret_line(uint64_t node, int32_t show, double *out);
void eui_focus(uint64_t node, int32_t on);
void eui_after(double ms, uint64_t token);
void eui_next_frame(void);

// the platform's services
int32_t eui_clipboard_set(const char *text, const char *html);
char *eui_clipboard_get(void);
int32_t eui_open_url(const char *url);
// the token the window system gave for the app's window to take the focus (a notification server's, as its action is
// chosen: Wayland's xdg-activation), which the next window brought to the front (eui_window, 2) hands it
void eui_activation_token(const char *token);
// Qt's own file dialog, where there is no desktop portal (the program speaks to the portal itself, over D-Bus): mode
// 0 a file, 1 files, 2 where to save, 3 a folder; filters "label\tpattern ..." a line each; EUI_DIALOG (a: token)
int32_t eui_file_dialog(uint64_t token, int32_t mode, const char *title, const char *name, const char *filters);
void eui_file_dialog_close(uint64_t token);
// what the tray (spoken over D-Bus by the program: a StatusNotifierItem) needs of the layer: the app going on with its
// window closed, the free area of a screen, a popup (a node in a window of its own, EUI_POPUP as it loses the focus)
void eui_keep_running(int32_t on);
void eui_screen_area(int32_t x, int32_t y, int32_t *out);
void eui_popup(uint64_t node, int32_t x, int32_t y, int32_t width, int32_t height, int32_t on);
int32_t *eui_decode(const uint8_t *bytes, size_t length, int32_t *width, int32_t *height);
void eui_announce(const char *words, int32_t assertive);
double eui_zone_offset(double ms);
double eui_zone_next(double ms);
// words in a language's order
int32_t eui_collate(const char *a, const char *b, const char *language);

// a player's tracks ("kind\tid\tlanguage\tlabel\tformat\tactive" a line each) and what it says of itself (0 the
// subtitles now, 1 its last failure, 2 the audio codec, 3 the video codec)
char *eui_media_tracks(uint64_t node);
char *eui_media_info(uint64_t node, int32_t field);

// the optional everyui-qt-media (everyui_qt_media.cpp, Qt Multimedia): its players installed in the tree, before any
// is made (without it a player is a box, and a source set on it fails at once, EUI_MEDIA "error"); and voice audio,
// 16-bit mono PCM: a capture from the default microphone (EUI_SOUND with a its number and b the frames
// waiting, read with eui_audio_read, or -1 where what it is has changed, eui_audio_in_now), and an output to the
// default speakers (EUI_SOUND every 20 ms while it plays, a its number and b the frames played since it opened or was
// flushed)
void eui_media_install(void);
// whether a player (everyui-qt-media) plays a sound or a video of a content type, by what its FFmpeg decodes: 1 or 0
int32_t eui_media_plays(const char *kind);
// PDFs (everyui-qt-media's everyui_qt_pdf.cpp, Qt PDF): a document opened from its bytes (0 where it is not, `status` 1
// damaged, 2 locked by a password), its pages and their sizes in points, a page drawn on Qt PDF's threads into the
// pictures under `name` (its request's number; told as EUI_PDF_DRAWN to the window, a the request, b 1 drawn or 0, the
// name), a picture let go, a page's words ("word\tleft\ttop\twidth\theight" a line each, in points), the document let go
uint64_t eui_pdf_open(const uint8_t *bytes, size_t length, int32_t *status);
int32_t eui_pdf_pages(uint64_t doc);
int32_t eui_pdf_page_size(uint64_t doc, int32_t page, double *out);
uint64_t eui_pdf_render(uint64_t doc, int32_t page, double scale, const char *name);
void eui_pdf_release(const char *name);
char *eui_pdf_words(uint64_t doc, int32_t page);
void eui_pdf_close(uint64_t doc);
// whether the system records and plays (its default microphone and speakers), never waiting on Qt Multimedia, whose
// backend is made on a thread of its own once either has been asked and eui_audio_prepare has said it may be (the first
// window drawn and the web engine started): 1 until its answers are in (eui_audio_known)
int32_t eui_audio_capturable(void);
int32_t eui_audio_playable(void);
int32_t eui_audio_known(void);
void eui_audio_prepare(void);
// whether what the speakers play can be taken out of a capture here (Linux, PipeWire with its echo-cancel module and that
// module's WebRTC plugin): 1 or 0
int32_t eui_audio_cancels(void);
// a capture at `rate`, its echo cancelled where `echo` and it can be: its number, 0 where none opens. now[0] the rate it
// runs at, now[1] whether its echo is cancelled: 1, 0, or -1 (nothing heard yet to say so: EUI_SOUND's -1 tells)
uint64_t eui_audio_in(int32_t rate, int32_t echo, int32_t *now);
void eui_audio_in_now(uint64_t capture, int32_t *now);
int32_t eui_audio_read(uint64_t capture, int16_t *out, int32_t capacity);
void eui_audio_in_stop(uint64_t capture);
uint64_t eui_audio_out(int32_t rate);
void eui_audio_write(uint64_t output, const int16_t *samples, int32_t frames, double volume);
void eui_audio_flush(uint64_t output);
void eui_audio_close(uint64_t output);

// web guests in embeds (the optional qtWeb module: everyui_qt_web.cpp, Qt WebEngine): a guest in a node (its view made
// as the node is first shown, the scheme registered before the first), words to it, its focus, let go; its files
// answered as EUI_WEB_REQUEST asks (a the job)
void eui_web_embed(uint64_t node, const char *url, const char *name);
void eui_web_run(uint64_t node, const char *script);
void eui_web_focus(uint64_t node, int32_t on);
void eui_web_release(uint64_t node);
void eui_web_reply(uint64_t job, const uint8_t *bytes, size_t length, const char *mime);
// a WebView's page (everyui.component.WebView) in a node, by the same guests: made showing nothing, its console's words
// for the app marked with `mark` (EUI_WEB_MESSAGE: a 0 its bridge, 1 its own, 2 a reply, 3 a frame's, 4 loaded "1" or
// "0", of the load asked for last alone); an address loaded, who it says is asking, its sandbox (flags) and the script at
// the start of its documents, drawn clear or on its ground (0xrrggbb: the theme's until it has loaded, then black); its
// downloads told as EUI_WEB_DOWNLOAD (a the download, b 0 begun, 1 done, 2 failed)
void eui_web_page(uint64_t node, const char *mark);
void eui_web_go(uint64_t node, const char *url);
void eui_web_agent(uint64_t node, const char *agent);
void eui_web_sandbox(uint64_t node, int32_t flags, const char *script);
void eui_web_clear(uint64_t node, int32_t on);
void eui_web_ground(uint64_t node, int32_t rgb);
// whether the program is asked of each navigation of the page's top document (EUI_WEB_ASK), but its own loads; and the
// page in a profile of its own, in memory, shared with no other and gone after it (1), or the shared one (0)
void eui_web_asks(uint64_t node, int32_t on);
void eui_web_fresh(uint64_t node, int32_t on);
// the colour scheme ("light" or "dark") a sandboxed page's frame is in, as the app's document declares the theme's on
// the web (everyui.theme.Theme.colorScheme): its host document's, followed as it changes, so a page of the same scheme
// is drawn clear over it rather than on an opaque canvas of its own
void eui_web_scheme(const char *scheme);
// a security key's request on a WebView's page (Qt WebEngine's WebAuthn, from Qt 6.7), told as EUI_WEB_AUTH as it changes:
// a its state (1 an account to choose, 2 a PIN, 3 the key to touch, 4 failed, 5 cancelled, 6 done), text the site then,
// a line each, the accounts' names; the PIN's reason (0 set, 1 change, 2 asked), error, least length and attempts left;
// or why it failed. Answered: 0 cancelled, 1 tried again, 2 the account `value` chosen, 3 the PIN `value` given
void eui_web_auth(uint64_t node, int32_t action, const char *value);
// whether the web engine plays a sound or a video of a content type, by its own answers (canPlayType), asked once of a
// page of the module's own and kept: 1 or 0, never waited for (before the answers come, what every Chromium plays);
// the engine asked now, for the answers to be in by the first question; and whether they are in (1) yet
int32_t eui_web_plays(const char *kind);
// calls (everyui.render.QtCalls): LiveKit's client in a page of its own, never shown, loading `url` once; scripts run
// in it; what it says told as EUI_WEB_CALL (a 0 its words, 1 its own log, 2 the microphone or the camera asked for: b
// the ask, the kinds; 3 a screen to share asked for: b the ask, the sources a line each; 4 loaded "1" or "0"); its asks
// answered; and a node made a box it draws a picture in, by a page it opens ("tile.html#<node>") once the node is
// shown (EUI_WEB_CALL 5: b the node)
void eui_web_call(const char *url);
void eui_web_call_run(const char *script);
void eui_web_call_answer(int32_t ask, int32_t allow);
void eui_web_call_screen(int32_t ask, int32_t kind, int32_t index);
void eui_web_tile(uint64_t node);
void eui_web_prepare_plays(void);
int32_t eui_web_plays_known(void);
// the web engine started ahead of the first guest: its guests' profile, then what it plays asked, on a turn of its own
void eui_web_warm(void);
// a spec's: the guest's picture lost as Qt WebEngine loses one, and its page asked for no frame (1) until told to be (0);
// 1 where it has a picture to lose
int32_t eui_web_lose(uint64_t node, int32_t on);

// test and measure hooks: input to this window's own nodes, never to the system
// the window the hooks below address, by its root (0, as they start: the first still open)
void eui_test_target(uint64_t win);
int32_t eui_screenshot(const char *path);
// the window as it was last put on the screen, its paints come first: what each repaint left, part by part, where
// eui_screenshot draws it all again
int32_t eui_test_screen(const char *path);
// the colour the screen shows at the window's point (eui_test_screen's picture): red, green and blue in `out`
int32_t eui_test_screen_pixel(double x, double y, double *out);
// the window as raster draws it, whatever renderer shows it: the quick renderer keeps raster's widgets beside its items
// (QtQuickParitySpec draws the same tree both ways), and under raster it is eui_screenshot
int32_t eui_test_raster(const char *path);
// the weight of the face `family` (the system's where empty) is drawn in at `weight`, slanted or not (its style's); and the
// weight a browser chooses of `weights` ("400,700") for `weight`, as the layer chooses a family's (cssMatch)
int32_t eui_test_font_weight(const char *family, int32_t weight, int32_t italic);
int32_t eui_test_css_weight(const char *weights, int32_t weight);
void eui_frames_record(int32_t on);
size_t eui_frames_read(double *out, size_t capacity);
// the drawing thread's turns recorded from now (each from the first event it delivers to its asking for more), and read:
// two numbers each, its start on eui_now's clock and its length in ms, the recording emptied; how many there were
void eui_turns_record(int32_t on);
size_t eui_turns_read(double *out, size_t capacity);
uint64_t eui_calls(void);
double eui_now(void);
// how many instructions (user space) the calling thread and every thread started from it since the first call have run,
// 0 at that first call; -1 where the kernel does not count them for the process (not Linux, a virtual machine without
// the processor's counters, perf_event_paranoid above 2)
double eui_instructions(void);
int32_t eui_test_key(const char *name, int32_t pressed);
// a key pressed and released with modifiers held (1 Control, 2 Meta, 4 Alt, 8 Shift), as eui_test_key tells it
int32_t eui_test_chord(const char *name, int32_t modifiers);
int32_t eui_test_click(uint64_t node);
int32_t eui_test_type(uint64_t node, const char *text);
// a key that moves a caret (PageUp, PageDown, ArrowUp, ArrowDown, Home, End) pressed and released on an editor, as the
// keyboard sends it: heard by the layer, then the editor
int32_t eui_test_press(uint64_t node, const char *name);
// what a box of lines shows of its scroll, after the pointer comes over it (`pointer` 1) or leaves it (2), or neither
// (0), in `out`: Qt's own bar shown beside its words (1), how many lines they scroll, the layer's thin bar over them
// shown (1), the height of what shows of them and the height they take; 0 for a node that is no box of lines
int32_t eui_test_area_bar(uint64_t node, int32_t pointer, double *out);
// the key `name` (ArrowLeft, ArrowRight, BrowserBack, BrowserForward, a character) pressed and released with modifiers
// (as eui_test_chord), as the keyboard sends it to what has the focus: heard by the layer, then, where it took none, by
// the widget (a field moving its caret); and a mouse's back (0) or forward (1) button pressed and released at the root's
// point; each whether the layer took the press
int32_t eui_test_keyin(const char *name, int32_t modifiers);
int32_t eui_test_side(int32_t forward, double x, double y);
int32_t eui_test_point(double x, double y);
// the primary button at the root's point x, y: 1 pressed, 2 moved there held, 3 released, 4 pressed again as a double
// click; with modifiers held (as eui_test_chord; 16 the press a finger's, from a touch screen), in this window only
int32_t eui_test_mouse(int32_t kind, double x, double y, int32_t modifiers);
int32_t eui_test_wheel(double x, double y, double dx, double dy);
// a mouse wheel's turn of `notches` (down for more than 0) at the root's point, as X11 gives it (`pixels` 0) or as Wayland
// does (the compositor's `pixels` for it beside its angle, no phase, no touchpad); whether the layer took it
int32_t eui_test_notch(double x, double y, double notches, double pixels);
// a turn down at the root's point as any platform may give one: `angle` in eighths of a degree (120 a notch), `pixels`
// beside it, down for more than 0 (0 none); `how` 1 in a phase, 2 from the system, 4 from a touchpad, 8 as Wayland
// hands every turn (the seat's one device, named a touchpad); whether the layer took it
int32_t eui_test_turn(double x, double y, double angle, double pixels, int32_t how);
// the system's lines a wheel's notch scrolls (QStyleHints' wheelScrollLines, a desktop's own setting), `lines` 0 the platform's
// own again; the lines in effect after
int32_t eui_test_wheel_lines(int32_t lines);
// the system's network as QNetworkInformation's reachability `reachability` would say it (0 unknown, 1 disconnected, 2 local,
// 3 site, 4 online), in place of the system's from then on: a fake backend (no backend of the system's is loaded)
void eui_test_reachability(int32_t reachability);
// the primary button pressed (1) or released (3) at the window's point `x`, `y`, handed to the window as the system hands
// it a mouse's (in this window only): Qt finds what is under the point itself, an overlay or an embed's web view
int32_t eui_test_window_mouse(int32_t kind, double x, double y);
// a wheel's turn of `dy` pixels at the window's point, and words typed, handed to the window as the system hands them
int32_t eui_test_window_wheel(double x, double y, double dy);
int32_t eui_test_window_type(const char *text);
// What a person does, handed to the window on the screen as the system hands it (raster's, or the quick renderer's, which
// hands it on to raster's widgets): each drives either renderer as a person's input would (DESIGN.md: "Input and
// editing on Quick"). The pointer at the window's point: pressed (1), moved (2), released (3), pressed as a double
// click's second (4), come into the window (5), gone (6); `button` 1 primary, 2 secondary, 3 middle, 4 back, 5 forward;
// `modifiers` as eui_test_chord's, 16 the mouse Qt makes of a finger; a popup of the app's over the point (a web
// page's dropdown, a window of its own) has it, as the system gives it the window on top (2 where it took it). A
// mouse wheel's notches (as eui_test_notch). A key by its web name pressed (`kind` 1), released (0) or both (2), the
// focus asked first of a shortcut. An input method's preedit (not null) and commit for the focus, then in `out` whether
// it takes an input method and the caret's box in the window where the input method puts its candidates (x, y, width,
// height). A finger put down (1), moved (2),
// lifted (3), and the mouse Qt makes of it where nothing took the touch. The cursor the window shows (a Qt::CursorShape),
// the node with the keyboard's focus (`active` 1 where the window has the system's focus), and a popup open over the
// window (a context menu: its corner in the window and its entries, in `out`).
int32_t eui_test_window_pointer(int32_t kind, double x, double y, int32_t button, int32_t modifiers);
int32_t eui_test_window_notch(double x, double y, double notches, double pixels, int32_t modifiers);
// A sideways wheel's notches (buttons 6 and 7, right for more than 0: its angle across, and the compositor's `pixels` beside
// it on Wayland), and a touchpad's turn of `dx`, `dy` pixels (right and down for more than 0), at the window's point.
int32_t eui_test_window_notch_across(double x, double y, double notches, double pixels, int32_t modifiers);
int32_t eui_test_window_pan(double x, double y, double dx, double dy);
// a turn down at the window's point as any platform may hand one, as eui_test_turn gives the layer one: `angle` in
// eighths of a degree (120 a notch, 15 a high-resolution wheel's eighth), `pixels` beside it; `how` as eui_test_turn's
int32_t eui_test_window_turn(double x, double y, double angle, double pixels, int32_t how);
int32_t eui_test_window_key(const char *name, int32_t modifiers, int32_t kind);
int32_t eui_test_window_ime(const char *preedit, const char *commit, double *out);
int32_t eui_test_window_touch(int32_t kind, double x, double y);
int32_t eui_test_window_cursor(void);
uint64_t eui_test_window_focus(int32_t *active);
int32_t eui_test_window_popup(double *out);
// the platform's own plain tip showing (QToolTip, a widget's toolTip shown as the pointer rests on it): its words, ""
// where none shows
char *eui_test_tooltip(void);
// files (`paths`, a line each) dragged over the window's point: come over it (1), moved (2), gone (3), dropped (4)
int32_t eui_test_window_drop(int32_t kind, double x, double y, const char *paths);
// the system's focus taken from the app's windows by another (1), as Alt+Tab to another app does, or given back (0)
int32_t eui_test_window_away(int32_t away);
// the window's native id while it is shown (0 where it is not), and how many times its native surface has been let go
// since it was first made (in `lost`): the same id and none lost across a change, the window was never made again
uint64_t eui_test_window(int32_t *lost);
// the swap interval the window's surface asks for: 0 where it is composed through the RHI (eui_share_gl), so its swaps never
// wait for the screen; -1 before the window is made
int32_t eui_test_swap_interval(void);
// whether Qt's pixmap cache keeps a pixmap put in it: 0, so its housekeeping timer never wakes an idle window
int32_t eui_test_pixmap_cache(void);
// Qt's loop ended with `code`, as Qt ends it where its platform fails (QApplication::exit): what eui_run returns
void eui_test_exit(int32_t code);
// Qt's X connection lost under a call of Xlib's own, on a thread of its own as Qt Quick's render thread meets it as it
// swaps (Qt's thread waiting for it): the connection's socket shut, then a round trip. The process ends as where its X server
// goes away (QtDisplaySpec); nothing on any other platform
void eui_test_display_lost(void);
void eui_test_pump(double ms);
// the idle audit (the program's IdleAudit): on (1) every event the loop delivers is counted by what it was for, until
// off (0); a report is what it counted since the last (frames, timers, effects and posted calls a second, motions
// running and paused, then the events the most first, a line each), given back with eui_free_str
void eui_audit(int32_t on);
char *eui_audit_report(void);

// secure keys (everyui_secure.cpp; SecureKeys on Qt): where the system keeps an app's wrapping keys: 1 the macOS
// Keychain, 2 Windows' DPAPI, 0 nothing of the layer's (Linux: the program asks the Secret Service over D-Bus).
int32_t eui_secure_store_kind(void);
// the Keychain's generic password item (service, account): its bytes (given back with eui_free_bytes), its length in
// `length`, or null with the OSStatus in `status` (errSecItemNotFound -25300 where there is none); kept, in place of
// what was kept, labelled; deleted. Each answers its OSStatus (0 done); -4 off macOS
uint8_t *eui_secure_keychain_read(const char *service, const char *account, size_t *length, int32_t *status);
int32_t eui_secure_keychain_write(const char *service, const char *account, const char *label, const uint8_t *bytes,
                                  size_t length);
int32_t eui_secure_keychain_delete(const char *service, const char *account);
// `bytes` protected (`protect` 1) or unprotected (0) by DPAPI in the person's scope with `entropy`: the result (given
// back with eui_free_bytes), its length in `out`; null where DPAPI refuses, with GetLastError's code in `error`, and
// always off Windows (ERROR_NOT_SUPPORTED, 50)
uint8_t *eui_secure_dpapi(const uint8_t *bytes, size_t length, const uint8_t *entropy, size_t entropy_length,
                          int32_t protect, size_t *out, int32_t *error);
// the system's text for a Windows error code (FormatMessage, UTF-8), given back with eui_free_str; "" off Windows
char *eui_secure_error_text(int32_t error);

#ifdef __cplusplus
}
#endif

#endif

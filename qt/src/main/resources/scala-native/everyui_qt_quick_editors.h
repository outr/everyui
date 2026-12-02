// The editors under the quick renderer (DESIGN.md: "Input and editing on Quick"): a field or a box of lines is raster's
// own QLineEdit or QPlainTextEdit, undisplayed, doing all the editing (typing, the caret, selection by the pointer, keys
// and a finger, the context menu, the clipboard and the program's paste offer, undo, the input method, scrolling and
// the thin bar), and its item draws that widget's own paint. This keeps the picture as the widget would repaint
// itself: told by its editing engine's own request to be drawn again (the caret's blink, words typed, a selection, an
// input method's preedit), by its words scrolling, and by what changes its look (the focus, the pointer over it, the
// thin bar shown or hidden, its size, its state).
#ifndef EVERYUI_QT_QUICK_EDITORS_H
#define EVERYUI_QT_QUICK_EDITORS_H

#include <QHash>
#include <QObject>
#include <QPointer>
#include <QWidget>
#include <functional>

namespace eui {

class QuickEditors : public QObject {
public:
  // `changed` is told the node whose picture is out of date
  explicit QuickEditors(std::function<void(uint64_t)> changed) : changed(std::move(changed)) {}
  // the editor `w` of node `id` watched (once)
  void watch(uint64_t id, QWidget *w);
  // its node let go
  void forget(uint64_t id);
  // whether its look follows its editing engine's own requests to be drawn (a Qt whose editors are made otherwise
  // would leave its caret and words as they were: QuickInputSpec holds it)
  bool follows(uint64_t id) const { return engines.value(id, 0) > 0; }

protected:
  bool eventFilter(QObject *o, QEvent *e) override;

private:
  std::function<void(uint64_t)> changed;
  QHash<uint64_t, QPointer<QWidget>> watched;
  QHash<uint64_t, int> engines;
};

}  // namespace eui

#endif

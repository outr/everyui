// The quick renderer (DESIGN.md: "The Qt layer's two renderers"): an item per node in its QQuickWindow, mirroring the
// model. Told of every change that may change what a node draws (View), it keeps the nodes touched and brings their
// items up to date in one pass, in its stage's polish, before the scene graph's next frame.
#ifndef EVERYUI_QT_QUICK_VIEW_H
#define EVERYUI_QT_QUICK_VIEW_H

#include "everyui_qt_quick_editors.h"
#include "everyui_qt_quick_effect.h"
#include "everyui_qt_quick_input.h"
#include "everyui_qt_quick_item.h"
#include "everyui_qt_quick_surface.h"
#include "everyui_qt_quick_window.h"
#include "everyui_qt_view.h"

#include <QHash>
#include <QPointer>
#include <QSet>

namespace eui {

class QuickView : public View {
public:
  explicit QuickView(QWidget *model);
  ~QuickView() override;
  EuiQuickWindow *const quick;
  QuickSurface *const surface;

  void touched(uint64_t id) override;
  void moved(uint64_t id) override;
  void inserted(uint64_t id, bool back) override;
  void freed(uint64_t id) override;
  void rooted(uint64_t id) override;
  void all() override;
  bool seen(const Node &n) override;
  void embed(uint64_t id, QQuickItem *guest) override;
  bool deliver(QEvent *e) override { return quick->deliver(e); }
  QWindow *onScreen() override { return quick; }
  QRectF extent(uint64_t id) override;
  int64_t pictureBytes() override;
  QQuickItem *guest(uint64_t id) override { return guests.value(id); }
  // every node touched brought up to date now (the stage's polish, and before a picture of the window)
  void sync();
  // every item whose pictures went with its paint node touched, so the next sync makes them again (EuiItem::remade tells
  // of each only a turn of the loop later); whether there was any
  bool remaking();
  // how the layer of a node's item is drawn now (EuiEffectItem::treatment)
  EuiEffectItem::Treatment treatment(uint64_t id);

  // what keeps raster's widgets, beside the items, from being painted into their window's store: its update
  // requests, which only a picture asked of them (QWidget::render) does without
  class Unpainted : public QObject {
  public:
    bool eventFilter(QObject *, QEvent *e) override {
      return e->type() == QEvent::UpdateRequest || e->type() == QEvent::UpdateLater;
    }
  } unpainted;

  // the stage the root's item stands on: its polish is the view's sync
  class Stage : public QQuickItem {
  public:
    explicit Stage(QuickView *view) : view(view) {}
    QuickView *const view;

  protected:
    void updatePolish() override { view->sync(); }
  };

private:
  Stage *stage;
  QuickInput *input;     // raster's tree the window's for input: its activation, focus object and cursor
  QuickEditors editors;  // the editors' pictures kept as they repaint themselves
  EuiEffectComponent effect, blurDown{2};   // (a layer's effect, and a blur's second pass)
  QHash<uint64_t, EuiItem *> items;
  QHash<uint64_t, QPointer<QQuickItem>> guests;   // the embeds' guests, by their node
  QSet<uint64_t> dirty, stacked, stepped, layers;   // (layers: the items drawn through their layers)
  QSet<uint64_t> returned;   // put in the window from out of it since the last sync: each brought up to date whole
  uint64_t root = 0;
  bool everything = false;
  quint64 pictures = 0;   // the pictures made for items, numbered

  void ask();
  bool attached(uint64_t id) const;
  bool shows(uint64_t id) const;
  EuiItem *itemOf(uint64_t id);
  // a node's item brought up to date: put in its parent's, placed, shown, turned, seen through, drawn; and with `deep`
  // (just put in the window) everything under it
  void syncNode(uint64_t id, bool deep, QSet<uint64_t> &done);
  // the items in a node's item of nodes no longer its children, put aside
  void putAside(uint64_t id, EuiItem &it);
  void place(Node &n, EuiItem &it);
  // a node's children's items put in its children's order, each with the items Qt made for its layer
  void restackChildren(uint64_t id);
  // the items Qt made for an item's layer in its parent, in the order they stand after it
  void layerItems(QQuickItem &it, QList<QQuickItem *> &into);
  // an embed's guest in its node's item, under all it holds, filling it
  void hold(EuiItem &it);
  void layer(Node &n, EuiItem &it);
  void lookOf(Node &n, EuiItem &it);
  void decorations(Node &n, EuiItem &it);
  // a picture of the node's own widget painted (`words`: by raster's words' paint, at full opacity), on the screen's
  // pixels where the node stands now
  // (`inverted`, where given: what of its paint inverts what is under it, apart: an editor's caret)
  EuiItem::Picture painted(uint64_t id, Node &n, bool words, EuiItem::Picture *inverted = nullptr);
  EuiItem::Picture shadowOf(Node &child, EuiItem &it);
  void refreshEffect(EuiItem &it);
  // an item's layer drawn again from the item in the next frame, both of a blur's passes (EuiEffectItem::renew)
  void renew(EuiItem &it);
  // whether a web guest is in the item, or is it
  bool holdsGuest(QQuickItem &it) const;
  // a web guest put in the window, shown, or restacked in this sync (`guestsMoved`), or the window come back into
  // sight: every layer drawn again from its item, and each guest's items drawn again from its page's latest frame, at the
  // sync's end
  bool guestsMoved = false;
  void renewAll();
  QQuickItem *effectOf(QQuickItem &source);
  void blurred(EuiItem &it, bool blurs);
};

}  // namespace eui

#endif

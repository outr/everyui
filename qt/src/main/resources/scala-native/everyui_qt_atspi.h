// What a screen reader hears through AT-SPI that Qt's own adaptor does not say, on Linux (DESIGN.md: "Accessibility on
// Quick", "Beyond Qt's adaptor"). Qt's adaptor (a virtual object on its connection to the AT-SPI bus) is wrapped once
// accessibility is on: the wrapper answers what the layer says beyond it, the same on every Qt from the 6.4 floor, and
// hands everything else to Qt's adaptor as it came.
#pragma once

#include <QAccessible>
#include <QHash>
#include <QList>
#include <QObject>
#include <QPair>
#include <QRectF>
#include <QString>

// what a node's interface (EuiAccessible) says beyond Qt's interfaces, found by its interface_cast of `spiNodeType`
class EuiSpiNode {
public:
  virtual ~EuiSpiNode() = default;
  // where it is, unrounded (Qt's device-independent pixels on the screen)
  virtual QRectF exactRect() const = 0;
  // its AT-SPI attributes ("level")
  virtual QHash<QString, QString> spiAttributes() const = 0;
  // whether it is a table of the layer's
  virtual bool ownTable() const = 0;
};
// (past what Qt has, its last ViewportInterface, 10 in 6.12; within the enumeration's range, which ends at 15)
constexpr QAccessible::InterfaceType spiNodeType = QAccessible::InterfaceType(15);

// the relations the program gave a node's widget `o` (everyui_qt.cpp: EUI_LABELLED_BY, EUI_DESCRIBED_BY) and their
// reverses, each AT-SPI's relation type and the widget it is to; and whether `o` is a node's widget at all
QList<QPair<uint32_t, QObject *>> spiRelations(QObject *o);
bool spiOwns(QObject *o);

// the wrapping started: done as accessibility comes on, once Qt's adaptor is there
void spiStart();

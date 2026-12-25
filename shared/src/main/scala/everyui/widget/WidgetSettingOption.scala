package everyui.widget

/** One of a `WidgetSetting`'s options: its key, which the kind is handed (`WidgetRequest.settings`) and which is kept
  * for the widget, its label in the configure screen ("Large", "Next 7 days"), and its `picture` beside its label where
  * it has one, as a choice's is (`WidgetChoice.picture`, 0.1.119). */
case class WidgetSettingOption(key: String, label: String, picture: Option[WidgetPicture] = None)

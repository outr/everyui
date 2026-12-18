package everyui.render

import org.scalajs.dom
import org.scalajs.dom.html

import scala.scalajs.js

/** A style sheet of the runtime's own rules in the page (the links' hover, the rich editor's look, a scroll's
  * gutter). Made as it always was, a `<style>` element at the end of the head; but where the page is strict
  * (`StrictPage`), whose policy's `style-src` refuses a `<style>` element, a constructed sheet the document adopts
  * (`new CSSStyleSheet()`, `document.adoptedStyleSheets`), which no `style-src` governs, after the page's own sheets as
  * the element was. A browser without constructed sheets (Chromium before 73, Firefox before 101, Safari before 16.4)
  * makes the element under strict too, which its policy refuses. (0.1.97) */
final class PageSheet private (element: html.Style, constructed: js.Dynamic) {
  /** The sheet's rules replaced by `css`. */
  def replace(css: String): Unit =
    if (element != null) element.textContent = css else constructed.replaceSync(css)

  /** The sheet, for rules put in it one at a time (`insertRule`). */
  def sheet: dom.CSSStyleSheet =
    if (element != null) element.sheet.asInstanceOf[dom.CSSStyleSheet] else constructed.asInstanceOf[dom.CSSStyleSheet]
}

object PageSheet {
  /** A sheet of `css` in the page: a `<style>` element (`id` its id, where there is one) appended to the head, or where
    * the page is strict one the document adopts. */
  def apply(css: String, id: String = ""): PageSheet =
    if (StrictPage.on && constructs) {
      val made = js.Dynamic.newInstance(dom.window.asInstanceOf[js.Dynamic].CSSStyleSheet)()
      if (css.nonEmpty) made.replaceSync(css)
      val document = dom.document.asInstanceOf[js.Dynamic]
      // a new list, as before Chromium 99 it is a frozen array
      document.adoptedStyleSheets = document.adoptedStyleSheets.concat(js.Array(made))
      new PageSheet(null, made)
    }
    else {
      val style = dom.document.createElement("style").asInstanceOf[html.Style]
      if (id.nonEmpty) style.id = id
      if (css.nonEmpty) style.textContent = css
      dom.document.head.appendChild(style)
      new PageSheet(style, null)
    }

  /** Whether the browser makes constructed style sheets. */
  def constructs: Boolean = {
    val sheet = dom.window.asInstanceOf[js.Dynamic].CSSStyleSheet
    js.typeOf(sheet) == "function" && js.typeOf(sheet.prototype.replaceSync) == "function" &&
      !js.isUndefined(dom.document.asInstanceOf[js.Dynamic].adoptedStyleSheets)
  }

  /** `css` as `el`'s own style: its `style` attribute, as it always was, or where the page is strict written through
    * the CSSOM (`style.cssText`), which no `style-src` governs, as a `style` attribute set as text is refused. The
    * CSSOM writes the declarations it understands, in its own words, where the attribute keeps the text. */
  def attribute(el: dom.Element, css: String): Unit =
    if (StrictPage.on) el.asInstanceOf[js.Dynamic].style.cssText = css else el.setAttribute("style", css)
}

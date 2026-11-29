package com.axiom.scores

import typings.vscode.mod as vscode
import scala.scalajs.js
import scala.scalajs.js.JSConverters.*
import concurrent.ExecutionContext.Implicits.global
import org.aurora.sjsast.PCM
import org.aurora.sjsast.scoring.summary.ScoreExplanation

/** Hovering a score input (e.g. `gcs_eye`, `age`, the `hypertension` issue) or a score output
  * (`gcs_total`, `score_gcs_severe`) shows how that score was calculated, input by input.
  *
  * Read-only, in both layouts. Uses the editor's current text, like the score line above `Clinical:`.
  */
object ScoreHover:
  // The name a line starts with: a clinical item, an issue or a score output
  private val LeadingName = """^(\s*)([A-Za-z_][A-Za-z0-9_]*)""".r.unanchored

  /** Returns whether the hover was registered; a failure here never stops the rest of activation. */
  def register(context: vscode.ExtensionContext): Boolean =
    try
      val provider = js.Dynamic.literal(
        provideHover = (document: vscode.TextDocument, position: vscode.Position, _: js.Any) =>
          provide(document, position)
      )
      val registration = vscode.languages.registerHoverProvider(
        js.Dynamic.literal(language = "aurora").asInstanceOf[vscode.DocumentSelector],
        provider.asInstanceOf[vscode.HoverProvider]
      )
      context.subscriptions.push(registration.asInstanceOf[typings.vscode.anon.Dispose])
      true
    catch
      case e: Throwable =>
        println(s"Clinical score hover not available: ${e.getMessage}")
        false

  /** The score key and the column span of the name under the cursor, if that name feeds a score. */
  def scoreNameAt(lineText: String, character: Int): Option[(String, Int, Int)] =
    lineText match
      case LeadingName(indent, name) =>
        val start = indent.length
        val end = start + name.length
        if character >= start && character <= end then ScoreExplanation.scoreKeyFor(name).map((_, start, end))
        else None
      case _ => None

  private def provide(document: vscode.TextDocument, position: vscode.Position): js.Promise[vscode.Hover | Null] =
    val line = position.line.toInt
    scoreNameAt(document.lineAt(line).text, position.character.toInt) match
      case None => js.Promise.resolve[vscode.Hover | Null](null)
      case Some((key, start, end)) =>
        AuroraTextParser
          .parse(document.getText(), document.uri.toString())
          .map { ast =>
            ScoreExplanation.explain(PCM(ast)).find(_.key == key) match
              case Some(explanation) =>
                new vscode.Hover(
                  new vscode.MarkdownString(ScoreExplanation.markdown(explanation)),
                  new vscode.Range(line, start, line, end)
                ): vscode.Hover | Null
              case None => null
          }
          .recover { case _ => null }
          .toJSPromise

package com.axiom.scores

import typings.vscode.mod as vscode
import scala.scalajs.js
import scala.scalajs.js.annotation.JSImport
import scala.scalajs.js.JSConverters.*
import scala.concurrent.Future
import concurrent.ExecutionContext.Implicits.global
import org.aurora.sjsast.{GenAst, PCM}
import org.aurora.sjsast.scoring.summary.{ScoreBadge, ScoreDisplay}

/** Parses an editor's current text, saved or not, without reading the file from disk. */
object AuroraTextParser:
  @js.native
  @JSImport("aurora-langium/cli", JSImport.Namespace)
  private object AuroraCli extends js.Object:
    def getEmptyAuroraServices(): js.Promise[js.Dynamic] = js.native

  @js.native
  @JSImport("vscode-uri", "URI")
  private object LangiumUri extends js.Object:
    def parse(value: String): js.Any = js.native

  // One parser for the whole session, created the first time it is needed
  private lazy val services: Future[js.Dynamic] = AuroraCli.getEmptyAuroraServices().toFuture

  def parse(text: String, uri: String): Future[GenAst.PCM] =
    services.flatMap { s =>
      val workspace = s.shared.workspace
      val document = workspace.LangiumDocumentFactory.fromString(text, LangiumUri.parse(uri))
      workspace.DocumentBuilder
        .build(js.Array(document))
        .asInstanceOf[js.Promise[Any]]
        .toFuture
        .map(_ => document.parseResult.value.asInstanceOf[GenAst.PCM])
    }

/** Shows the calculated clinical scores (GCS, CHA2DS2-VASc) as a read-only line above `Clinical:`.
  *
  * Display only: nothing is written to the file. VS Code asks again after each edit, so the
  * line follows what is typed.
  */
object ScoreCodeLens:
  // Last scores per document, kept while a half-typed line does not parse
  private val lastBadges = scala.collection.mutable.Map.empty[String, List[ScoreBadge]]

  /** Returns whether the line was registered; a failure here never stops the rest of activation. */
  def register(context: vscode.ExtensionContext): Boolean =
    try
      val provider = js.Dynamic.literal(
        provideCodeLenses = (document: vscode.TextDocument, _: js.Any) => provide(document)
      )
      val registration = vscode.languages.registerCodeLensProvider(
        js.Dynamic.literal(language = "aurora").asInstanceOf[vscode.DocumentSelector],
        provider.asInstanceOf[vscode.CodeLensProvider[vscode.CodeLens]]
      )
      context.subscriptions.push(registration.asInstanceOf[typings.vscode.anon.Dispose])
      true
    catch
      case e: Throwable =>
        println(s"Clinical score line not available: ${e.getMessage}")
        false

  /** The badges as plain objects for a webview message: `{ label, level }`. */
  def toMessage(badges: List[ScoreBadge]): js.Array[js.Any] =
    badges.map { badge =>
      js.Dynamic.literal(label = badge.label, level = badge.level.toString.toLowerCase): js.Any
    }.toJSArray

  private def provide(document: vscode.TextDocument): js.Promise[js.Array[vscode.CodeLens]] =
    val key = document.uri.toString()
    val text = document.getText()

    AuroraTextParser
      .parse(text, key)
      .map(ast => ScoreDisplay.badges(PCM(ast)))
      .map { badges =>
        lastBadges.update(key, badges)
        badges
      }
      .recover { case _ => lastBadges.getOrElse(key, Nil) }
      .map(badges => lenses(badges, anchorLine(text)))
      .toJSPromise

  private def lenses(badges: List[ScoreBadge], line: Int): js.Array[vscode.CodeLens] =
    val range = new vscode.Range(line, 0, line, 0)
    // An empty command id makes VS Code show the title as plain, unclickable text
    badges.map { badge =>
      new vscode.CodeLens(range, vscode.Command("", badge.label).setTooltip(ScoreDisplay.CalculatedNote))
    }.toJSArray

  // The `Clinical:` heading, or the top of the file when there is none
  private def anchorLine(text: String): Int =
    text.linesIterator.indexWhere(_.trim.startsWith("Clinical:")) max 0

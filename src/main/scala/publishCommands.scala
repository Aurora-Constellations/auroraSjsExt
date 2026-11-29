import typings.vscode.mod as vscode
import vscode.{ExtensionContext}
import scala.scalajs.js
import typings.vscode.anon.Dispose
import scala.util.*
import scala.scalajs.js
import concurrent.ExecutionContext.Implicits.global
import com.axiom.patienttracker.showPatients
import com.axiom.billing.showBilling
import org.aurora.sjsast.*
import org.aurora.sjsast.scoring.ScoreModuleResolver
import org.aurora.sjsast.scoring.summary.ScoreDisplay
import com.axiom.scores.ScoreCodeLens
import com.axiom.MergePCM.MergePCM.*
import typings.vscode.mod.TextDocument
import typings.auroraLangium.distTypesSrcExtensionLangclientconfigMod.LanguageClientConfigSingleton
import typings.vscode.mod.OutputChannel
import com.axiom.Narratives.ManageNarratives.changeNarrativesType
import typings.vscode.mod.TextEditor
import typings.auroraLangium.cliMod.parse
import com.axiom.mcp.ClaudeClient
import com.axiom.mcp.McpHandler
import com.axiom.audio.AudioToTextCommands
import scala.concurrent.Future
import scala.scalajs.js.annotation.JSImport
import scala.compiletime.uninitialized
import scala.scalajs.js.timers.{SetIntervalHandle, setInterval, clearInterval}
import org.aurora.sjsast.GenAst
import com.axiom.visual.D3DiagramManager
import org.aurora.visual.elk.AuroraElk
import org.aurora.visual.d3.{AstTransformer, SourceRanges}
import typings.vscode.mod.QuickPickItem
import PublishCommands.refreshDiagram
import com.axiom.Configurations.Layout
import scala.scalajs.js.JSConverters.*
import AuroraStates.{globalLayoutOptions, hideNarratives, hiddenNamedGroups, resetFiltersOnPatientChange}
import org.aurora.visual.elk.AuroraElkUtils

object PublishCommands:
  private var recordingItem: vscode.StatusBarItem = uninitialized
  private var isRecording: Boolean = false
  private var startTime: Double = 0.0
  private var timerHandle: SetIntervalHandle | Null = null
  // End-user layout only: recording state is shown on the diagram view, since that layout hides the status bar
  private var recordingView: Option[D3DiagramManager] = None

  // to do: work out state management so that the diagram does not go back to original alyout every time it saves
  def refreshDiagram(
    document: TextDocument,
    d3Manager: D3DiagramManager
): Unit = {

  if (
    document.languageId == "aurora" ||
    document.fileName.endsWith(".aurora")
  ) {

    val currentFilePath = document.fileName

    // Another patient starts with the whole diagram; the same patient keeps what was hidden (e.g. across saves)
    resetFiltersOnPatientChange(document.uri.toString())

    println("Parsing Aurora file for D3...")

    parse(currentFilePath).toFuture.onComplete {

      case Success(parsed) =>

        try {

          val currentPCM =
            parsed.asInstanceOf[GenAst.PCM]

          println("Aurora parsing successful.")



          AuroraElk
            .Graph(
              PCM(currentPCM),
              globalLayoutOptions,
              hideNarratives,
              hiddenNamedGroups
            )
            .graph
            .onComplete {

              case Success(elkNode) =>

                try {

                  println("ELK layout successful.")

                  val d3Tree =
                    AstTransformer.fromElkToD3Node(
                      elkNode,
                      PCM(currentPCM),
                      SourceRanges.fromGenAst(currentPCM)
                    )

                  println("D3 transform successful.")

                  // Calculated scores for the end-user header, from the same saved file as the diagram
                  val scores =
                    Try(ScoreCodeLens.toMessage(ScoreDisplay.badges(PCM(currentPCM)))).getOrElse(js.Array())

                  d3Manager.updateDiagram(d3Tree.toJS, document.uri, scores)
                  showFilters(d3Manager)

                } catch {

                  case e: Exception =>
                    println(
                      s"D3 transformation failed: ${e.getMessage}"
                    )
                    e.printStackTrace()
                }

              case Failure(e) =>

                println(
                  s"ELK layout failed: ${e.getMessage}"
                )
                e.printStackTrace()
            }

        } catch {

          case e: Exception =>

            println(
              s"Error converting parsed result to PCM: ${e.getMessage}"
            )
            e.printStackTrace()
        }

      case Failure(e) =>

        println(
          s"Aurora parsing failed: ${e.getMessage}"
        )
        e.printStackTrace()
    }
  }
}
  def initRecordingStatusBar(context: vscode.ExtensionContext, recordingView: Option[D3DiagramManager] = None): Unit = {
    this.recordingView = recordingView
    recordingItem = vscode.window.createStatusBarItem(vscode.StatusBarAlignment.Left, 100)
    context.subscriptions.push(recordingItem.asInstanceOf[Dispose])
    updateRecordingStatusBar()
  }

  def publishCommands(context: ExtensionContext, langConfig: LanguageClientConfigSingleton, d3Manager: D3DiagramManager): Unit = {
      val commands = List(
          ("AuroraSjsExt.aurora", showHello()),
          ("AuroraSjsExt.patients", showPatients(context)),
          ("AuroraSjsExt.billing", showBilling(context)),
          ("AuroraSjsExt.processDSL", processDSL(context)),
          ("AuroraSjsExt.toggleDiagramLayout", toggleDiagramLayout(d3Manager)),
          ("AuroraSjsExt.changeNarrativeType", changeNarrativesType(context)),
          ("AuroraSjsExt.hideNarratives", setNarrativesHidden(d3Manager, hidden = true)),
          ("AuroraSjsExt.showNarratives", setNarrativesHidden(d3Manager, hidden = false)),
          ("AuroraSjsExt.hideNamedGroups", hideNamedGroups(d3Manager)),
          // Not in package.json: run by the diagram's filter banner
          ("AuroraSjsExt.showWholeDiagram", showWholeDiagram(d3Manager)),
          ("AuroraSjsExt.mcp", takeMcpPrompt(context)),
          ("AuroraSjsExt.startRecording", startRecording(context)),
          ("AuroraSjsExt.stopRecording", stopRecording(context)),
          ("AuroraSjsExt.transcribeRecording", transcribeAudio(context)),
          ("AuroraSjsExt.transcribeAndRunMcp", transcribeAndRunMCP(context))
      )

      commands.foreach { case (name, fun) =>
          context.subscriptions.push(
              vscode.commands
                  .registerCommand(name, fun)
                  .asInstanceOf[Dispose]
          )
      }
  }

  def startRecording(context: ExtensionContext): js.Function1[Any, Future[Unit]] = { _ =>
    val outPath = s"${context.extensionPath}/recordings/latest.wav"
    AudioToTextCommands.runBackendCommand(context, "record", outPath).flatMap{_ => 
      isRecording = true
      startTime = js.Date.now()
      startTimer()
      updateRecordingStatusBar()
      vscode.window.showInformationMessage("Recording started. Click 'Stop Recording' to end.")
        .toFuture.map(_ => ())
    }
  }

  def stopRecording(context: ExtensionContext): js.Function1[Any, Future[Unit]] = { _ =>
    AudioToTextCommands.runBackendCommand(context, "stop").flatMap { _ =>
      isRecording = false
      stopTimer()
      updateRecordingStatusBar()
      vscode.window.showInformationMessage("Recording stopped. Transcribing...")
        .toFuture
        .flatMap { _ =>
          transcribeAndRunMCP(context)(())
        }
    }
  }

  private def startTimer(): Unit = {
    stopTimer() // Ensure any existing timer is cleared
    timerHandle = setInterval(1000) {
      if (isRecording) {
        val elapsedSeconds = ((js.Date.now() - startTime) / 1000).toInt
        val minutes = elapsedSeconds / 60
        val seconds = elapsedSeconds % 60
        recordingItem.text = f"$$(stop-circle) Stop Recording (${minutes}%02d:${seconds}%02d)"
        recordingView.foreach(_.setStatus(Some(f"● Recording ${minutes}%02d:${seconds}%02d")))
      }
    }
  }

  private def stopTimer(): Unit = {
    if (timerHandle != null) {
      clearInterval(timerHandle)
      timerHandle = null
    }
  }

  def updateRecordingStatusBar(): Unit = {
    // Switches the end-user diagram toolbar between its start and stop recording buttons
    vscode.commands.executeCommand("setContext", "aurora.recording", isRecording)
    recordingView.foreach(_.setStatus(if (isRecording) Some("● Recording") else None))
    if (isRecording) {
      recordingItem.text = "$(stop-circle) Stop Recording"
      recordingItem.command = "AuroraSjsExt.stopRecording"
      recordingItem.color = "#FF5555" //red color to indicate recording
    } else {
      recordingItem.text = "$(play) Start Recording"
      recordingItem.command = "AuroraSjsExt.startRecording"
      recordingItem.color = "#55FF55" //green color to indicate not recording
    }
    recordingItem.show()
  }

  def transcribeAudio(context: ExtensionContext): js.Function1[Any, Future[Unit]] = { _ =>
    AudioToTextCommands.runBackendCommand(context, "transcribe", s"${context.extensionPath}/recordings/latest.wav")
  }

  def transcribeAndRunMCP(context: ExtensionContext): js.Function1[Any, Future[Unit]] = { _ =>
    val transcriptionFuture: Future[String] =
      transcribeAudio(context)(()).flatMap { _ =>
        fsPromises
          .readFile(s"${context.extensionPath}/recordings/latest_transcription.txt", "utf8")
          .toFuture
      }

    transcriptionFuture
      .flatMap(transcription => ClaudeClient.getMcpFromPrompt(transcription))
      .map { mcpJson =>
        vscode.window.showInformationMessage(s"Performing the task....")
        val mcpString = js.JSON.stringify(mcpJson)
        McpHandler.action(mcpString)
      }
      .map(_ => ())
      .recover {
        case e: Throwable =>
          val errMsg = s"Error in transcription or Claude API: ${e.getMessage}"
          vscode.window.showErrorMessage(errMsg)
        ()
      }
  }

  def takeMcpPrompt(context: ExtensionContext): js.Function1[Any, Any] = { _ =>
    vscode.window.showInputBox().toFuture.onComplete {
      case Success(prompt) if prompt.toString().trim.nonEmpty =>
        ClaudeClient.getMcpFromPrompt(prompt.toString()).map { mcpJson =>
          val mcpString = js.JSON.stringify(mcpJson)
          McpHandler.action(mcpString)
        }.recover {
          case e: Throwable =>
            val errMsg = s"Error calling Claude API: ${e.getMessage}"
            vscode.window.showErrorMessage(errMsg)
        }
      case _ =>
        val msg = "No prompt provided."
        vscode.window.showWarningMessage(msg)
    }
  }

  def processDSL(context: ExtensionContext): js.Function1[Any, Any] = { _ =>
    vscode.window.activeTextEditor.foreach { ed =>
      val currentContent = ed.document.getText()
      val currentFilePath = ed.document.fileName
      
      parse(currentFilePath).toFuture.onComplete {
        case Success(parsed) =>
          try {
            val currentPCM = parsed.asInstanceOf[GenAst.PCM]
            
            val scoreModuleOptions =
              ScoreModuleResolver.Options.forExtensionRoot(context.extensionPath)

            generateOrdersDSL(currentPCM, scoreModuleOptions).onComplete {
              case Success(fullContent) if fullContent.nonEmpty =>
                // Replace the entire editor content with the modeled/merged result
                replaceFileContent(fullContent)
              case Success(_) =>
                vscode.window.showWarningMessage("No orders generated.")
              case Failure(e) =>
                vscode.window.showErrorMessage(s"Error generating DSL: ${e.getMessage}")
            }
          } catch {
            case e: Exception =>
              vscode.window.showErrorMessage(s"Error parsing current file: ${e.getMessage}")
          }
            
        case Failure(e) =>
          vscode.window.showErrorMessage(s"Error loading current file: ${e.getMessage}")
      }
    }
  }
  
  def showHello(): js.Function1[Any, Any] = {
      (arg) => {
          vscode.window.showInputBox().toFuture.onComplete {
              case Success(input) => vscode.window.showInformationMessage(s"Hello $input!")
              case Failure(e)     => println(e.getMessage)
          }
      }
  }


  // Reflects the current filters: the view menu offers Hide or Show Narratives accordingly, and a banner over the
  // diagram says what is hidden, so a filtered diagram is never mistaken for the whole picture
  private def showFilters(d3Manager: D3DiagramManager): Unit = {
    vscode.commands.executeCommand("setContext", "aurora.narrativesHidden", hideNarratives)
    val reminder =
      (if (hideNarratives) List("Narratives hidden") else Nil) ++
      (hiddenNamedGroups.size match {
        case 0 => Nil
        case 1 => List("1 group hidden")
        case n => List(s"$n groups hidden")
      })
    d3Manager.setFilterStatus(if (reminder.isEmpty) None else Some(reminder.mkString(" · ")))
  }

  // Clears both hide filters for the patient on screen ("Show all" on the diagram's banner)
  def showWholeDiagram(d3Manager: D3DiagramManager): js.Function1[Any, Any] = { _ =>
    hideNarratives = false
    hiddenNamedGroups = Set.empty
    d3Manager.drawnDocument.foreach { uri =>
      vscode.workspace.openTextDocument(uri).toFuture.foreach(doc => refreshDiagram(doc, d3Manager))
    }
  }

  // Hides or shows narrative nodes in the diagram, keeping the chosen layout
  def setNarrativesHidden(d3Manager: D3DiagramManager, hidden: Boolean): js.Function1[Any, Any] = { _ =>
    vscode.window.activeTextEditor.toOption match {
      case Some(editor) =>
        resetFiltersOnPatientChange(editor.document.uri.toString())
        hideNarratives = hidden
        refreshDiagram(editor.document, d3Manager)
      case None => ()
    }
  }

  // Lets the user pick which named groups of orders to hide; deselecting a group shows it again.
  // Like Hide Narratives, the choice holds across saves of this patient and resets for another patient.
  def hideNamedGroups(d3Manager: D3DiagramManager): js.Function1[Any, Any] = { _ =>
    vscode.window.activeTextEditor.toOption match {
      case None =>
        vscode.window.showErrorMessage("There is no active editor.")

      case Some(editor) =>
        // Pre-selects only this patient's hidden groups
        resetFiltersOnPatientChange(editor.document.uri.toString())
        parse(editor.document.fileName).toFuture.onComplete {
          case Failure(e) =>
            vscode.window.showErrorMessage(s"Could not read the named groups: ${e.getMessage}")

          case Success(parsed) =>
            val groupNames = AuroraElkUtils.namedGroupNames(PCM(parsed.asInstanceOf[GenAst.PCM]))

            if (groupNames.isEmpty)
              vscode.window.showInformationMessage("This patient has no named groups of orders.")
            else {
              val quickPick = vscode.window.createQuickPick[QuickPickItem]()
              quickPick.title = "Hide Named Groups"
              quickPick.placeholder = "Choose the named groups to hide; deselect one to show it again"
              quickPick.canSelectMany = true
              val items = groupNames.map(name => QuickPickItem(label = name)).toJSArray
              quickPick.items = items
              quickPick.asInstanceOf[js.Dynamic].selectedItems =
                items.filter(item => hiddenNamedGroups.contains(item.label))

              quickPick.onDidAccept { (_: Unit) =>
                hiddenNamedGroups = quickPick.selectedItems.map(_.label).toSet
                refreshDiagram(editor.document, d3Manager)
                quickPick.dispose()
              }
              quickPick.onDidHide((_: Unit) => quickPick.dispose())
              quickPick.show()
            }
        }
    }
  }

  def performActionOnActivePCM(langConfig: LanguageClientConfigSingleton, f: (typings.auroraLangium.distTypesSrcLanguageGeneratedAstMod.PCM, LanguageClientConfigSingleton) => Unit): Unit = {
    val activeEditor = vscode.window.activeTextEditor
    if (activeEditor != null && activeEditor != js.undefined) {
      val t = activeEditor.asInstanceOf[TextEditor]
      parse(t.document.uri.fsPath).toFuture.onComplete {
        case Success(value) => f(value, langConfig)
        case Failure(e) => println(e)
      }
    } else { 
      println("No active text editor found.")
    }  
    
  }

def toggleDiagramLayout(d3Manager: D3DiagramManager): js.Function1[Any, Any] = {
  (_: Any) => {
    val quickPick =
      vscode.window.createQuickPick[QuickPickItem]()

    quickPick.placeholder = "Choose a layout for your diagram..."

    val layoutOptions = Layout.values.map(layout => layout.toString()).toJSArray
    quickPick.items = layoutOptions.map(x => QuickPickItem(label = x))

    var layout = ""

    quickPick.onDidChangeSelection { selection =>
      if (selection.nonEmpty) {
        layout = selection.head.label
      }
    }

    quickPick.onDidAccept { (_: Unit) =>
      val textDocument =
        vscode.window.activeTextEditor.toOption.map(_.document)
      // to do: check if applying enums here would be better than just having strings
      val options = Layout.valueOf(layout) match {
        case Layout.Stress =>
          LHMap(
            "elk.algorithm" -> "stress",
            "elk.spacing.nodeNode" -> "10",
            "elk.layered.spacing.nodeNodeBetweenLayers" -> "30"
          )

        case Layout.Layered =>
          LHMap(
            "elk.algorithm" -> "layered",
            "elk.direction" -> "TOP",
            "elk.spacing.nodeNode" -> "10",
            "elk.layered.spacing.nodeNodeBetweenLayers" -> "30"
          )
        case Layout.MrTree => 
          LHMap(
            "elk.algorithm" -> "mrtree",
            "elk.spacing.nodeNode" -> "10",
            "elk.layered.spacing.nodeNodeBetweenLayers" -> "30"
          )
        case Layout.Force =>
          LHMap(
            "elk.algorithm" -> "force",
            "elk.spacing.nodeNode" -> "10",
            "elk.layered.spacing.nodeNodeBetweenLayers" -> "30"
          )
        case Layout.Radial =>
          LHMap(
            "elk.algorithm" -> "radial",
            "elk.spacing.nodeNode" -> "10",
            "elk.layered.spacing.nodeNodeBetweenLayers" -> "30"
          )
      }

      textDocument match {
        case None =>
          vscode.window.showErrorMessage("There is no active editor.")

        case Some(doc) =>
          globalLayoutOptions = options
          refreshDiagram(doc, d3Manager)
      }

      quickPick.dispose()
    }

    quickPick.show()
  }
}



  // Node.js filesystem module
  @js.native
  @JSImport("fs", "promises")
  object fsPromises extends js.Object {
    def readFile(path: String, encoding: String = "utf8"): js.Promise[String] = js.native
  }

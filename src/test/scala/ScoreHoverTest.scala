package com.axiom.scores

import com.axiom.testutils.FileUtils.*
import org.aurora.sjsast.PCM
import org.aurora.sjsast.scoring.summary.ScoreExplanation
import org.scalatest.matchers.should.Matchers
import org.scalatest.wordspec.AsyncWordSpec
import typings.vscode.mod as vscode

import scala.concurrent.ExecutionContext
import scala.scalajs.concurrent.JSExecutionContext.Implicits.queue
import scala.scalajs.js

class ScoreHoverTest extends AsyncWordSpec with Matchers:
  override implicit def executionContext: ExecutionContext = queue

  private val fixtureRoot = cwd / "src" / "test" / "resources" / "clinical_scoring"

  "ScoreHover.register" should {
    "register through the vscode module and keep the disposable" in {
      val subscriptions = js.Array[js.Any]()
      val context = js.Dynamic.literal(subscriptions = subscriptions).asInstanceOf[vscode.ExtensionContext]

      ScoreHover.register(context) shouldBe true
      subscriptions.length shouldBe 1
    }
  }

  "ScoreHover.scoreNameAt" should {
    "find a score input under the cursor, with its column span" in {
      ScoreHover.scoreNameAt("  gcs_eye [2 _]", 4) shouldBe Some(("gcs", 2, 9))
      ScoreHover.scoreNameAt("hypertension", 0) shouldBe Some(("cha2ds2_vasc", 0, 12))
      ScoreHover.scoreNameAt("score_gcs_severe from gcs_severe", 3) shouldBe Some(("gcs", 0, 16))
    }

    "ignore the value part of the line and names no score reads" in {
      ScoreHover.scoreNameAt("  gcs_eye [2 _]", 12) shouldBe None
      ScoreHover.scoreNameAt("  hr [80 bpm]", 3) shouldBe None
      ScoreHover.scoreNameAt("", 0) shouldBe None
    }
  }

  "Hover content for a patient file" should {
    "explain the GCS of the fixture input by input" in {
      val text = readFile(fixtureRoot / "bundled_fallback" / "gcs_severe_patient.aurora")

      AuroraTextParser.parse(text, "file:///patients/hover.aurora").map { ast =>
        val markdown = ScoreExplanation.explain(PCM(ast)).map(ScoreExplanation.markdown).mkString

        markdown should include("**GCS 7 · severe (calculated)**")
        markdown should include("| Eye | 2 / 4 | eyes open to pain or pressure |")
        markdown should include("| Motor | 3 / 6 | abnormal flexion |")
      }
    }
  }

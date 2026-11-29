package com.axiom.scores

import com.axiom.testutils.FileUtils.*
import org.aurora.sjsast.PCM
import org.aurora.sjsast.scoring.summary.ScoreDisplay
import org.scalatest.matchers.should.Matchers
import org.scalatest.wordspec.AsyncWordSpec

import scala.concurrent.ExecutionContext
import scala.scalajs.concurrent.JSExecutionContext.Implicits.queue

class AuroraTextParserTest extends AsyncWordSpec with Matchers:
  override implicit def executionContext: ExecutionContext = queue

  private val fixtureRoot = cwd / "src" / "test" / "resources" / "clinical_scoring"
  private val gcsText = readFile(fixtureRoot / "bundled_fallback" / "gcs_severe_patient.aurora")
  private val afText = readFile(fixtureRoot / "af_scores" / "af_high_risk_patient.aurora")
  private val uri = "file:///patients/editor.aurora"

  private def labels(text: String) =
    AuroraTextParser.parse(text, uri).map(ast => ScoreDisplay.badges(PCM(ast)).map(_.label))

  "AuroraTextParser with ScoreDisplay" should {
    "label the GCS of a patient file as calculated" in {
      labels(gcsText).map(_ shouldBe List("GCS 7 · severe (calculated)"))
    }

    "follow unsaved edits by reparsing the same document" in {
      for
        before <- labels(gcsText)
        after <- labels(gcsText.replace("gcs_eye [2 _]", "gcs_eye [4 _]"))
      yield
        before shouldBe List("GCS 7 · severe (calculated)")
        after shouldBe List("GCS 9 · moderate (calculated)")
    }

    "label CHA2DS2-VASc of a patient file as calculated" in {
      labels(afText).map(_ shouldBe List("CHA₂DS₂-VASc 5 · high risk (calculated)"))
    }

    "show nothing for a file without scoring data" in {
      labels("Clinical:\nVitals:\nhr [80 bpm]\n\nOrders:\nGeneral:\nbaseline_note ?? none;\n")
        .map(_ shouldBe Nil)
    }
  }

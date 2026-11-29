package org.aurora.sjsast.scoring.summary

import org.aurora.sjsast.*
import org.scalatest.matchers.should.Matchers
import org.scalatest.wordspec.AnyWordSpec

class ScoreExplanationTest extends AnyWordSpec with Matchers:

  "ScoreExplanation.explain for GCS" should {
    "list each component with its points and meaning" in {
      val List(gcs) = ScoreExplanation.explain(pcm(gcsGroup(intItem("gcs_eye", 2), intItem("gcs_verbal", 2), intItem("gcs_motor", 3))))

      gcs.badge.label shouldBe "GCS 7 · severe (calculated)"
      gcs.rows shouldBe List(
        ExplanationRow("Eye", "2 / 4", "eyes open to pain or pressure"),
        ExplanationRow("Verbal", "2 / 5", "incomprehensible sounds"),
        ExplanationRow("Motor", "3 / 6", "abnormal flexion")
      )
      gcs.notes shouldBe List("Severity: 3–8 severe, 9–12 moderate, 13–15 mild.")
    }

    "show which component is missing or not testable" in {
      val List(gcs) = ScoreExplanation.explain(pcm(gcsGroup(intItem("gcs_eye", 4), textItem("gcs_verbal", "nt"))))

      gcs.badge.level shouldBe ScoreLevel.Unavailable
      gcs.rows.map(r => (r.item, r.points, r.finding)) shouldBe List(
        ("Eye", "4 / 4", "eyes open spontaneously"),
        ("Verbal", "NT", "not testable"),
        ("Motor", "—", "not documented")
      )
    }

    "say when a documented total is overridden by the components" in {
      val List(gcs) = ScoreExplanation.explain(
        pcm(gcsGroup(intItem("gcs_eye", 4), intItem("gcs_verbal", 5), intItem("gcs_motor", 6), intItem("gcs_total", 9)))
      )

      gcs.rows.last shouldBe ExplanationRow("Documented total", "9", "written in the file")
      gcs.notes should contain("The documented total is not used: eye, verbal and motor are all documented.")
    }
  }

  "ScoreExplanation.explain for CHA2DS2-VASc" should {
    "list every risk factor, marking ones taken from active issues" in {
      val List(af) = ScoreExplanation.explain(
        pcm(
          List("atrial_fibrillation", "heart_failure", "hypertension"),
          NGC(
            name = "Demographics:",
            coordinates = LHSet(
              intItem("age", 76, "yr"),
              textItem("sex", "female"),
              textItem("cha2ds2_vasc_diabetes", "absent"),
              textItem("prior_stroke_tia_te", "absent"),
              textItem("vascular_disease", "absent")
            )
          )
        )
      )

      af.badge.label shouldBe "CHA₂DS₂-VASc 5 · high risk (calculated)"
      af.rows shouldBe List(
        ExplanationRow("Congestive heart failure", "+1", "present (active issue)"),
        ExplanationRow("Hypertension", "+1", "present (active issue)"),
        ExplanationRow("Age", "+2", "76 years (75 or older)"),
        ExplanationRow("Diabetes mellitus", "0", "absent"),
        ExplanationRow("Prior stroke, TIA or thromboembolism", "0", "absent"),
        ExplanationRow("Vascular disease", "0", "absent"),
        ExplanationRow("Sex category", "+1", "female")
      )
      af.notes shouldBe List("Scored because atrial fibrillation or flutter is an active issue.")
    }

    "name the inputs still needed when it cannot be calculated" in {
      val List(af) = ScoreExplanation.explain(
        pcm(List("atrial_fibrillation"), NGC(name = "Demographics:", coordinates = LHSet(intItem("age", 70, "yr"))))
      )

      af.badge.level shouldBe ScoreLevel.Unavailable
      af.rows.find(_.item == "Age") shouldBe Some(ExplanationRow("Age", "+1", "70 years (65 to 74)"))
      af.notes.last shouldBe
        "Not documented: Congestive heart failure, Hypertension, Diabetes mellitus, " +
        "Prior stroke, TIA or thromboembolism, Vascular disease, Sex category. Document these to calculate the score."
    }

    "explain nothing for a patient without scoring data" in {
      ScoreExplanation.explain(pcm(NGC(name = "Vitals:", coordinates = LHSet(intItem("hr", 80))))) shouldBe Nil
    }
  }

  "ScoreExplanation.scoreKeyFor" should {
    "map inputs, issues and score outputs to their score" in {
      List("gcs_eye", "glasgow_motor", "gcs_total", "score_gcs_severe").map(ScoreExplanation.scoreKeyFor) shouldBe
        List.fill(4)(Some("gcs"))
      List("age", "sex", "hypertension", "atrial_fibrillation", "cha2ds2_vasc_total", "score_af_stroke_risk_high")
        .map(ScoreExplanation.scoreKeyFor) shouldBe List.fill(6)(Some("cha2ds2_vasc"))
    }

    "ignore names no score reads" in {
      List("hr", "baseline_note", "document_score_basis").map(ScoreExplanation.scoreKeyFor) shouldBe List.fill(3)(None)
    }
  }

  "ScoreExplanation.markdown" should {
    "render the badge, an input table, the notes and the calculated note" in {
      val explanation = ScoreExplanation(
        ScoreBadge("gcs", "GCS 7", ScoreLevel.Alert),
        List(ExplanationRow("Eye", "2 / 4", "a | b")),
        List("A note.")
      )

      ScoreExplanation.markdown(explanation) shouldBe
        "**GCS 7**\n\n" +
          "| Input | Points | Finding |\n|:--|--:|:--|\n| Eye | 2 / 4 | a \\| b |\n\n" +
          "A note.\n\n" +
          s"*${ScoreDisplay.CalculatedNote}*"
    }
  }

  private def gcsGroup(items: ClinicalItem*): NGC =
    NGC(name = "Neurologic:", coordinates = LHSet.from(items))

  private def pcm(groups: NGC*): PCM = pcm(Nil, groups*)

  private def pcm(issues: List[String], groups: NGC*): PCM =
    PCM(
      cio = LHMap(
        "Clinical" -> Clinical(ngc = LHSet.from(groups)),
        "Issues" -> Issues(ic = LHSet.from(issues.map(IssueCoordinate(_))))
      )
    )

  private def intItem(name: String, value: Int, unit: String = "_"): ClinicalItem =
    ClinicalItem(name = name, values = List(SingleValueUnit(IntValue(value), unit)))

  private def textItem(name: String, value: String): ClinicalItem =
    ClinicalItem(name = name, values = List(SingleValueUnit(StringValue(value), "_")))

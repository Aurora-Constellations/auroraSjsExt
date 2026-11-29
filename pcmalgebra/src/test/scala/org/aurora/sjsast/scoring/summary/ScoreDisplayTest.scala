package org.aurora.sjsast.scoring.summary

import org.aurora.sjsast.*
import org.scalatest.matchers.should.Matchers
import org.scalatest.wordspec.AnyWordSpec

class ScoreDisplayTest extends AnyWordSpec with Matchers:

  "ScoreDisplay.badges" should {
    "show nothing when the document has no scoring data" in {
      ScoreDisplay.badges(pcm(NGC(name = "Vitals:", coordinates = LHSet(intItem("hr", 80))))) shouldBe Nil
    }

    "label a GCS summed from its components as calculated" in {
      val badges = ScoreDisplay.badges(pcm(gcsGroup(2, 2, 3)))

      badges shouldBe List(
        ScoreBadge("gcs", "GCS 7 · severe (calculated)", ScoreLevel.Alert)
      )
    }

    "label a GCS taken from a documented total as documented" in {
      val badges = ScoreDisplay.badges(
        pcm(NGC(name = "Neurologic:", coordinates = LHSet(intItem("gcs_total", 10))))
      )

      badges shouldBe List(
        ScoreBadge("gcs", "GCS 10 · moderate (from documented total)", ScoreLevel.Caution)
      )
    }

    "explain an incomplete GCS instead of guessing a total" in {
      val badges = ScoreDisplay.badges(
        pcm(NGC(name = "Neurologic:", coordinates = LHSet(intItem("gcs_eye", 4), intItem("gcs_motor", 6))))
      )

      badges shouldBe List(
        ScoreBadge("gcs", "GCS not calculated: eye, verbal and motor are all needed", ScoreLevel.Unavailable)
      )
    }

    "explain a GCS with a component that is not testable" in {
      val badges = ScoreDisplay.badges(
        pcm(
          NGC(
            name = "Neurologic:",
            coordinates = LHSet(intItem("gcs_eye", 4), textItem("gcs_verbal", "nt"), intItem("gcs_motor", 6))
          )
        )
      )

      badges.map(b => (b.label, b.level)) shouldBe List(
        "GCS not calculated: a component is not testable" -> ScoreLevel.Unavailable
      )
    }

    "recalculate instead of trusting a stale Scores group in the document" in {
      val stale = NGC(
        name = "Scores:",
        coordinates = LHSet(intItem("gcs_total", 15), textItem("gcs_severity", "mild"))
      )

      ScoreDisplay.badges(pcm(gcsGroup(2, 2, 3), stale)).map(_.label) shouldBe
        List("GCS 7 · severe (calculated)")
    }

    "label CHA2DS2-VASc as calculated, after GCS" in {
      val badges = ScoreDisplay.badges(
        pcmWithIssues(
          List("atrial_fibrillation", "heart_failure", "hypertension"),
          gcsGroup(4, 5, 6),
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

      badges shouldBe List(
        ScoreBadge("gcs", "GCS 15 · mild (calculated)", ScoreLevel.Routine),
        ScoreBadge(
          "cha2ds2_vasc",
          "CHA₂DS₂-VASc 5 · high risk (calculated)",
          ScoreLevel.Alert
        )
      )
    }

    "explain a CHA2DS2-VASc that lacks risk-factor data" in {
      ScoreDisplay.badges(pcmWithIssues(List("atrial_fibrillation"))) shouldBe List(
        ScoreBadge(
          "cha2ds2_vasc",
          "CHA₂DS₂-VASc not calculated: insufficient data",
          ScoreLevel.Unavailable
        )
      )
    }
  }

  "ScoreDisplay.headline" should {
    "join the badge labels on one line" in {
      ScoreDisplay.headline(
        List(
          ScoreBadge("gcs", "GCS 7", ScoreLevel.Alert),
          ScoreBadge("cha2ds2_vasc", "CHA2DS2-VASc 1", ScoreLevel.Caution)
        )
      ) shouldBe "GCS 7   |   CHA2DS2-VASc 1"
    }
  }

  private def gcsGroup(eye: Int, verbal: Int, motor: Int): NGC =
    NGC(
      name = "Neurologic:",
      coordinates = LHSet(intItem("gcs_eye", eye), intItem("gcs_verbal", verbal), intItem("gcs_motor", motor))
    )

  private def pcm(groups: NGC*): PCM =
    pcmWithIssues(Nil, groups*)

  private def pcmWithIssues(issues: List[String], groups: NGC*): PCM =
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

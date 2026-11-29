package org.aurora

import org.aurora.visual.d3.ScoreChips
import org.aurora.visual.d3.ScoreChips.Chip
import org.scalatest.matchers.should.Matchers
import org.scalatest.wordspec.AnyWordSpec

import scala.scalajs.js

class ScoreChipsTest extends AnyWordSpec with Matchers:

  "ScoreChips.fromMessage" should {
    "read label and level from each score" in {
      val scores = js.Array(
        js.Dynamic.literal(label = "GCS 7 · severe (calculated)", level = "alert"),
        js.Dynamic.literal(label = "CHA2DS2-VASc not calculated: insufficient data", level = "unavailable")
      )

      ScoreChips.fromMessage(scores) shouldBe List(
        Chip("GCS 7 · severe (calculated)", "alert"),
        Chip("CHA2DS2-VASc not calculated: insufficient data", "unavailable")
      )
    }

    "give no chips when an older extension sends no scores" in {
      ScoreChips.fromMessage(js.undefined) shouldBe Nil
      ScoreChips.fromMessage(null) shouldBe Nil
      ScoreChips.fromMessage("GCS 7") shouldBe Nil
    }

    "skip scores without a label and treat an unknown level as unavailable" in {
      val scores = js.Array(
        js.Dynamic.literal(level = "alert"),
        js.Dynamic.literal(label = "GCS 15", level = "purple")
      )

      ScoreChips.fromMessage(scores) shouldBe List(Chip("GCS 15", "unavailable"))
    }
  }

  "ScoreChips.html" should {
    "draw one chip per score with its level class and the calculated note" in {
      val html = ScoreChips.html(List(Chip("GCS 7", "alert"), Chip("CHA2DS2-VASc 1", "caution")))

      html should include("""class="ap-score is-alert"""")
      html should include("""class="ap-score is-caution"""")
      html should include("Calculated by Aurora from the findings in this file.")
      html should include(">GCS 7</span>")
    }

    "escape label text" in {
      ScoreChips.html(List(Chip("<b>GCS</b> & \"7\"", "alert"))) should include(
        "&lt;b&gt;GCS&lt;/b&gt; &amp; &quot;7&quot;"
      )
    }

    "draw nothing for no scores" in {
      ScoreChips.html(Nil) shouldBe ""
    }
  }

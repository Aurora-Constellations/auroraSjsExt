package org.aurora.sjsast.scoring.summary

import org.aurora.sjsast.PCM

/** How urgent a score looks, so each surface (editor, diagram) can colour it the same way. */
enum ScoreLevel:
  case Routine     // mild GCS, low stroke risk
  case Caution     // moderate GCS, intermediate stroke risk
  case Alert       // severe GCS, high stroke risk
  case Unavailable // the score could not be calculated from what is documented

/** One clinical score, worded for people reading the editor or the diagram.
  *
  * Every label says how the value was obtained ("calculated", "documented"),
  * so a computed score is never mistaken for one a clinician wrote down.
  */
final case class ScoreBadge(key: String, label: String, level: ScoreLevel)

object ScoreDisplay:
  val GcsName = "GCS"
  val Cha2ds2VascName = "CHA₂DS₂-VASc"

  /** Hover text wherever a badge is shown. */
  val CalculatedNote =
    "Calculated by Aurora from the findings in this file. Not part of the record and not saved."

  private val Dot = " · "

  /** Scores the PCM afresh and words the result; scores with no data at all are left out. */
  def badges(pcm: PCM): List[ScoreBadge] =
    badges(ScoreSummary.fromPcm(pcm))

  def badges(summary: ScoreSummary): List[ScoreBadge] =
    gcsBadge(summary.GCS_Adult).toList ++ cha2ds2VascBadge(summary.CHA2DS2_VASc).toList

  /** All badges on one line, e.g. for a CodeLens title. */
  def headline(badges: List[ScoreBadge]): String =
    badges.map(_.label).mkString("   |   ")

  private def gcsBadge(gcs: GcsAdultSummary): Option[ScoreBadge] =
    gcs.status match
      case "not_present" => None
      case "not_testable" =>
        Some(unavailable("gcs", GcsName, "a component is not testable"))
      case "incomplete" =>
        Some(unavailable("gcs", GcsName, "eye, verbal and motor are all needed"))
      case _ =>
        gcs.gcs_total.map { total =>
          val severity = gcs.gcs_severity.getOrElse("unknown severity")
          val basis =
            if gcs.gcs_total_source.contains("manual") then "from documented total"
            else "calculated"
          ScoreBadge("gcs", s"$GcsName $total$Dot$severity ($basis)", gcsLevel(gcs.gcs_severity))
        }

  private def cha2ds2VascBadge(af: Cha2Ds2VascSummary): Option[ScoreBadge] =
    af.status match
      case "not_present" => None
      case "insufficient_data" =>
        Some(unavailable("cha2ds2_vasc", Cha2ds2VascName, "insufficient data"))
      case _ =>
        af.cha2ds2_vasc_total.map { total =>
          val band = af.cha2ds2_vasc_risk_band.map(b => s"$b risk").getOrElse("unknown risk")
          ScoreBadge(
            "cha2ds2_vasc",
            s"$Cha2ds2VascName $total$Dot$band (calculated)",
            afLevel(af.cha2ds2_vasc_risk_band)
          )
        }

  private def unavailable(key: String, name: String, reason: String): ScoreBadge =
    ScoreBadge(key, s"$name not calculated: $reason", ScoreLevel.Unavailable)

  private def gcsLevel(severity: Option[String]): ScoreLevel =
    severity match
      case Some("severe")   => ScoreLevel.Alert
      case Some("moderate") => ScoreLevel.Caution
      case Some("mild")     => ScoreLevel.Routine
      case _                => ScoreLevel.Unavailable

  private def afLevel(riskBand: Option[String]): ScoreLevel =
    riskBand match
      case Some("high")         => ScoreLevel.Alert
      case Some("intermediate") => ScoreLevel.Caution
      case Some("low")          => ScoreLevel.Routine
      case _                    => ScoreLevel.Unavailable

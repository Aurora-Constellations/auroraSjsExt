package org.aurora.sjsast.scoring.summary

import org.aurora.sjsast.{PCM, ParametricModeling}
import org.aurora.sjsast.scoring.{ClinicalFacts, Parsing}
import org.aurora.sjsast.scoring.af.{AfScorer, Cha2ds2VascRiskFactor, SexCategory}
import org.aurora.sjsast.scoring.gcs.{ComponentResolution, GcsComponent, GcsScorer}

/** One input of a score: what it is, the points it adds, and what the document says. */
final case class ExplanationRow(item: String, points: String, finding: String)

/** How a score was reached, input by input, for a hover or a detail panel. */
final case class ScoreExplanation(badge: ScoreBadge, rows: List[ExplanationRow], notes: List[String]):
  def key: String = badge.key

object ScoreExplanation:
  private val GcsNames: Set[String] =
    (GcsScorer.EyeKeys ++ GcsScorer.VerbalKeys ++ GcsScorer.MotorKeys ++ GcsScorer.TotalKeys).toSet

  /** Explains each score the document has data for, in the same order as the badges. */
  def explain(pcm: PCM): List[ScoreExplanation] =
    val facts = ClinicalFacts.from(ParametricModeling.applyAgeConstraint(pcm))
    ScoreDisplay.badges(pcm).flatMap { badge =>
      badge.key match
        case "gcs"          => Some(gcs(badge, facts))
        case "cha2ds2_vasc" => Some(cha2ds2Vasc(badge, facts))
        case _              => None
    }

  /** The score a clinical item, issue or score output feeds, e.g. `gcs_eye` -> `gcs`, `hypertension` -> `cha2ds2_vasc`. */
  def scoreKeyFor(name: String): Option[String] =
    val n = Parsing.normalizeName(name)
    if GcsNames.contains(n) || n.startsWith("gcs_") || n.startsWith("score_gcs_") then Some("gcs")
    else if AfScorer.InputNames.contains(n) || n.startsWith("cha2ds2_vasc") || n.startsWith("score_af_") then
      Some("cha2ds2_vasc")
    else None

  /** Markdown for a VS Code hover: the badge, a table of inputs, then notes. */
  def markdown(explanation: ScoreExplanation): String =
    val table =
      ("| Input | Points | Finding |" :: "|:--|--:|:--|" ::
        explanation.rows.map(r => s"| ${cell(r.item)} | ${cell(r.points)} | ${cell(r.finding)} |"))
        .mkString("\n")
    (List(s"**${explanation.badge.label}**", table) ++ explanation.notes ++ List(s"*${ScoreDisplay.CalculatedNote}*"))
      .mkString("\n\n")

  // --- GCS ---------------------------------------------------------------------------

  private def gcs(badge: ScoreBadge, facts: ClinicalFacts): ScoreExplanation =
    val c = GcsScorer.components(facts)
    val componentsComplete =
      List(c.eye, c.verbal, c.motor).forall(_.isInstanceOf[ComponentResolution.Resolved[?]])

    val rows =
      List(component("Eye", c.eye, 4), component("Verbal", c.verbal, 5), component("Motor", c.motor, 6)) ++
        c.manualTotal.map(total => ExplanationRow("Documented total", total.toString, "written in the file"))

    val notes =
      List("Severity: 3–8 severe, 9–12 moderate, 13–15 mild.") ++
        Option.when(componentsComplete && c.manualTotal.nonEmpty)(
          "The documented total is not used: eye, verbal and motor are all documented."
        )

    ScoreExplanation(badge, rows, notes)

  private def component(name: String, resolution: ComponentResolution[GcsComponent], max: Int): ExplanationRow =
    resolution match
      case ComponentResolution.Resolved(value) => ExplanationRow(name, s"${value.score} / $max", value.description)
      case ComponentResolution.NotTestable     => ExplanationRow(name, "NT", "not testable")
      case ComponentResolution.Missing         => ExplanationRow(name, "—", "not documented")

  // --- CHA2DS2-VASc ------------------------------------------------------------------

  private def cha2ds2Vasc(badge: ScoreBadge, facts: ClinicalFacts): ScoreExplanation =
    val i = AfScorer.inputs(facts)
    val rows = List(
      yesNo("Congestive heart failure", i.heartFailure, Cha2ds2VascRiskFactor.CongestiveHeartFailure),
      yesNo("Hypertension", i.hypertension, Cha2ds2VascRiskFactor.Hypertension),
      age(i.age),
      yesNo("Diabetes mellitus", i.diabetes, Cha2ds2VascRiskFactor.DiabetesMellitus),
      yesNo("Prior stroke, TIA or thromboembolism", i.priorStroke, Cha2ds2VascRiskFactor.PriorStrokeTiaThromboembolism),
      yesNo("Vascular disease", i.vascularDisease, Cha2ds2VascRiskFactor.VascularDisease),
      sex(i.sex)
    )

    val diagnosis =
      if i.diagnosis.fromIssues then "Scored because atrial fibrillation or flutter is an active issue."
      else "Scored because atrial fibrillation or flutter is documented."
    val unknown = rows.filter(_.points == "?").map(_.item)
    val notes =
      diagnosis :: Option.when(unknown.nonEmpty)(
        s"Not documented: ${unknown.mkString(", ")}. Document these to calculate the score."
      ).toList

    ScoreExplanation(badge, rows, notes)

  private def yesNo(item: String, finding: AfScorer.Finding, factor: Cha2ds2VascRiskFactor): ExplanationRow =
    finding.present match
      case Some(true) =>
        ExplanationRow(item, s"+${factor.points}", if finding.fromIssues then "present (active issue)" else "present")
      case Some(false) => ExplanationRow(item, "0", "absent")
      case None        => ExplanationRow(item, "?", "not documented")

  private def age(years: Option[Int]): ExplanationRow =
    years match
      case Some(a) if a >= 75 => ExplanationRow("Age", s"+${Cha2ds2VascRiskFactor.Age75OrOlder.points}", s"$a years (75 or older)")
      case Some(a) if a >= 65 => ExplanationRow("Age", s"+${Cha2ds2VascRiskFactor.Age65To74.points}", s"$a years (65 to 74)")
      case Some(a)            => ExplanationRow("Age", "0", s"$a years (under 65)")
      case None               => ExplanationRow("Age", "?", "not documented")

  private def sex(category: Option[SexCategory]): ExplanationRow =
    category match
      case Some(SexCategory.Female)    => ExplanationRow("Sex category", s"+${SexCategory.Female.points}", "female")
      case Some(SexCategory.NotFemale) => ExplanationRow("Sex category", "0", "not female")
      case None                        => ExplanationRow("Sex category", "?", "not documented")

  private def cell(text: String): String = text.replace("|", "\\|")

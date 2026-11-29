package org.aurora.sjsast.scoring.af

import org.aurora.sjsast.scoring.{ClinicalFacts, Parsing}

object AfScorer:
  final case class Result(
      total: Option[Int],
      riskBand: Option[Cha2ds2VascRiskBand],
      status: Option[Cha2ds2VascStatus]
  )

  private val AgeKeys = List("age", "age_years", "ageyears")
  private val SexKeys = List("sex", "gender", "sex_for_score")
  private val DiagnosisKeys = List("atrial_fibrillation", "atrial_flutter", "af")
  private val HeartFailureKeys = List("heart_failure", "cha2ds2_vasc_heart_failure")
  private val HypertensionKeys = List("hypertension", "cha2ds2_vasc_hypertension")
  private val DiabetesKeys = List("diabetes", "cha2ds2_vasc_diabetes")
  private val PriorStrokeKeys = List("prior_stroke_tia_te", "prior_stroke_tia_thromboembolism", "prior_stroke", "prior_tia")
  private val VascularDiseaseKeys = List("vascular_disease", "cha2ds2_vasc_vascular_disease")

  private val DiagnosisIssueNames = Set("atrial_fibrillation", "atrial_flutter", "af", "afib", "a_fib", "a_flutter")
  private val HeartFailureIssueNames = Set("heart_failure", "congestive_heart_failure", "chf", "hf")
  private val HypertensionIssueNames = Set("hypertension", "htn")
  private val DiabetesIssueNames = Set("diabetes", "diabetes_mellitus", "dm")
  private val PriorStrokeIssueNames = Set("stroke", "tia", "thromboembolism", "prior_stroke", "prior_tia")
  private val VascularDiseaseIssueNames = Set(
    "vascular_disease",
    "mi",
    "myocardial_infarction",
    "cad",
    "coronary_artery_disease",
    "angina",
    "pci",
    "cabg",
    "peripheral_vascular_disease",
    "pvd"
  )

  /** Every clinical item and issue name this score reads. */
  val InputNames: Set[String] =
    (AgeKeys ++ SexKeys ++ DiagnosisKeys ++ HeartFailureKeys ++ HypertensionKeys ++ DiabetesKeys ++
      PriorStrokeKeys ++ VascularDiseaseKeys).toSet ++
      DiagnosisIssueNames ++ HeartFailureIssueNames ++ HypertensionIssueNames ++ DiabetesIssueNames ++
      PriorStrokeIssueNames ++ VascularDiseaseIssueNames

  /** A yes/no input: documented as a clinical item, inferred from an active issue, or unknown. */
  final case class Finding(present: Option[Boolean], fromIssues: Boolean)

  /** What the document says for each input, before any total is worked out. */
  final case class Inputs(
      diagnosis: Finding,
      age: Option[Int],
      sex: Option[SexCategory],
      heartFailure: Finding,
      hypertension: Finding,
      diabetes: Finding,
      priorStroke: Finding,
      vascularDisease: Finding
  )

  def inputs(facts: ClinicalFacts): Inputs =
    Inputs(
      diagnosis = finding(facts, DiagnosisKeys, DiagnosisIssueNames),
      age = resolveAge(facts),
      sex = resolveSex(facts),
      heartFailure = finding(facts, HeartFailureKeys, HeartFailureIssueNames),
      hypertension = finding(facts, HypertensionKeys, HypertensionIssueNames),
      diabetes = finding(facts, DiabetesKeys, DiabetesIssueNames),
      priorStroke = finding(facts, PriorStrokeKeys, PriorStrokeIssueNames),
      vascularDisease = finding(facts, VascularDiseaseKeys, VascularDiseaseIssueNames)
    )

  def compute(facts: ClinicalFacts): Option[Result] =
    resolveBoolean(facts, DiagnosisKeys, DiagnosisIssueNames) match
      case Some(true) =>
        computeForConfirmedDiagnosis(facts)
      case Some(false) | None =>
        None

  private def computeForConfirmedDiagnosis(facts: ClinicalFacts): Option[Result] =
    (
      resolveAge(facts),
      resolveSex(facts),
      resolveBoolean(facts, HeartFailureKeys, HeartFailureIssueNames),
      resolveBoolean(facts, HypertensionKeys, HypertensionIssueNames),
      resolveBoolean(facts, DiabetesKeys, DiabetesIssueNames),
      resolveBoolean(facts, PriorStrokeKeys, PriorStrokeIssueNames),
      resolveBoolean(facts, VascularDiseaseKeys, VascularDiseaseIssueNames)
    ) match
      case (
            Some(age),
            Some(sexCategory),
            Some(heartFailure),
            Some(hypertension),
            Some(diabetes),
            Some(priorStroke),
            Some(vascularDisease)
          ) =>
        val riskFactors =
          Cha2ds2VascRiskFactor.fromAge(age).toList ++
            boolRiskFactor(heartFailure, Cha2ds2VascRiskFactor.CongestiveHeartFailure) ++
            boolRiskFactor(hypertension, Cha2ds2VascRiskFactor.Hypertension) ++
            boolRiskFactor(diabetes, Cha2ds2VascRiskFactor.DiabetesMellitus) ++
            boolRiskFactor(priorStroke, Cha2ds2VascRiskFactor.PriorStrokeTiaThromboembolism) ++
            boolRiskFactor(vascularDisease, Cha2ds2VascRiskFactor.VascularDisease) ++
            sexCategory.riskFactor.toList

        val total = Cha2ds2VascRiskFactor.totalPoints(riskFactors)
        val riskBand = Cha2ds2VascRiskBand.fromTotal(total, sexCategory)

        Some(Result(total = Some(total), riskBand = Some(riskBand), status = None))

      case _ =>
        Some(Result(total = None, riskBand = None, status = Some(Cha2ds2VascStatus.InsufficientData)))

  private def resolveAge(facts: ClinicalFacts): Option[Int] =
    facts.firstValue(AgeKeys).flatMap(Parsing.parseInt).filter(_ >= 0)

  private def resolveSex(facts: ClinicalFacts): Option[SexCategory] =
    facts.firstValue(SexKeys)
      .flatMap(Parsing.asText)
      .flatMap(SexCategory.parse)

  private def resolveBoolean(
      facts: ClinicalFacts,
      keys: List[String],
      issueNames: Set[String]
  ): Option[Boolean] =
    finding(facts, keys, issueNames).present

  // A documented value wins over an issue, so an explicit "absent" overrides an active issue
  private def finding(facts: ClinicalFacts, keys: List[String], issueNames: Set[String]): Finding =
    facts.firstValue(keys).flatMap(Parsing.parseBoolean) match
      case Some(documented) => Finding(Some(documented), fromIssues = false)
      case None if facts.hasIssue(issueNames) => Finding(Some(true), fromIssues = true)
      case None => Finding(None, fromIssues = false)

  private def boolRiskFactor(
      present: Boolean,
      riskFactor: Cha2ds2VascRiskFactor
  ): List[Cha2ds2VascRiskFactor] =
    if present then List(riskFactor) else Nil

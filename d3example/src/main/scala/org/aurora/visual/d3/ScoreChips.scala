package org.aurora.visual.d3

import org.aurora.sjsast.scoring.summary.ScoreDisplay

import scala.scalajs.js

/** Calculated clinical scores shown as chips under the patient's name (end-user layout). */
object ScoreChips:
  final case class Chip(label: String, level: String)

  private val Levels = Set("routine", "caution", "alert", "unavailable")

  /** Reads the `scores` of an `updateDiagram` message; a missing or malformed list gives no chips. */
  def fromMessage(scores: js.Any): List[Chip] =
    if js.isUndefined(scores) || scores == null || !js.Array.isArray(scores) then Nil
    else
      scores.asInstanceOf[js.Array[js.Dynamic]].toList.flatMap { score =>
        val label = score.label.asInstanceOf[js.UndefOr[String]].toOption.filter(_.nonEmpty)
        val level = score.level.asInstanceOf[js.UndefOr[String]].toOption.filter(Levels.contains)
        label.map(Chip(_, level.getOrElse("unavailable")))
      }

  def html(chips: List[Chip]): String =
    chips.map { chip =>
      s"""<span class="ap-score is-${chip.level}" role="listitem" title="${escape(ScoreDisplay.CalculatedNote)}">""" +
        s"""<span class="ap-score-dot" aria-hidden="true"></span>${escape(chip.label)}</span>"""
    }.mkString

  private def escape(s: String): String =
    s.replace("&", "&amp;").replace("<", "&lt;").replace(">", "&gt;").replace("\"", "&quot;")

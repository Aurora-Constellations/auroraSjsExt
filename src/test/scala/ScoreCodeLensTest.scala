package com.axiom.scores

import org.scalatest.matchers.should.Matchers
import org.scalatest.wordspec.AnyWordSpec
import typings.vscode.mod as vscode

import scala.scalajs.js

class ScoreCodeLensTest extends AnyWordSpec with Matchers:

  "ScoreCodeLens.register" should {
    "register through the vscode module and keep the disposable" in {
      val subscriptions = js.Array[js.Any]()
      val context = js.Dynamic.literal(subscriptions = subscriptions).asInstanceOf[vscode.ExtensionContext]

      ScoreCodeLens.register(context) shouldBe true
      subscriptions.length shouldBe 1
    }
  }

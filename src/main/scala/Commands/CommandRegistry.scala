package com.axiom.Commands

import scala.scalajs.js
import scala.scalajs.js.annotation.*
import typings.vscode.mod as vscode
import typings.vscode.anon.Dispose

object CommandRegistry {

  def register(context: vscode.ExtensionContext, commandId: String, execute: () => Unit): Unit = {

    val callback: js.Function1[Any, Any] = _ => { execute() }
    val disposable = vscode.commands.registerCommand(commandId, callback)
    
    context.subscriptions.push(disposable.asInstanceOf[Dispose])
    println(s"Registered: $commandId")
  }
}


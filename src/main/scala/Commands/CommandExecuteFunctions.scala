package com.axiom.Commands

import scala.scalajs.js
import typings.vscode.mod as vscode
import com.axiom.visual.D3DiagramManager
import typings.vscode.mod.QuickPickItem
import com.axiom.Configurations.Layout
import scala.scalajs.js.JSConverters.iterableOnceConvertible2JSRichIterableOnce
import org.aurora.sjsast.LHMap

object CommandExecuteFunctions {

    /* Here we will define our execute functions in such a way that 
       they are discoverable by our macro in CommandMacros.scala 
       i.e., 
       1. take one parameter
       2. return nothing
       3. are public  */

    /* trying out a simple proof f concept to see if things are registering properly */

     def tryMacroRegistration(t: String): Unit =
        println(t)

    // /* testing to make sure that the macro follows the outlined criteria for discovering functions -- will flesh these out into more comprehensive, concrete tests later */
    // private def shouldNotRegister1(s:String): Unit = // should not be registered since it is private
    //     println(s)
    
    // def shouldNotRegister2(s:String, i: Int): Unit = // should not be registered since it takes two parameters
    //     println(s.charAt(i))
    
    // def shouldNotRegister3(s: String): Boolean =
    //     s.contains("x")


}
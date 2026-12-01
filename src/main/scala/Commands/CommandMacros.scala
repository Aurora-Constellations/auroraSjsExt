package com.axiom.Commands

import scala.quoted.*
import scala.scalajs.js
import typings.vscode.mod as vscode
import com.axiom.Commands.CommandExecuteFunctions

object CommandMacros {

  inline def registerAll[T](context: vscode.ExtensionContext, argument: T): Unit =
  ${ registerAllImpl[T]('context, 'argument) }

  // Compile-time expansion
  private def registerAllImpl[T: Type](context: Expr[vscode.ExtensionContext], argument: Expr[T])(using Quotes): Expr[Unit] = {
    
    import quotes.reflect.*

    // val module = Symbol.requiredModule("com.axiom.Commands.CommandExecuteFunctions")

    val moduleType = TypeRepr.of[CommandExecuteFunctions.type]

    val module = moduleType.termSymbol

    val moduleClass = moduleType.widen.typeSymbol

    // Function discovery
    val methods = moduleClass.declaredMethods.filter(method =>
      val isPublic =
        !method.flags.is(Flags.Private) &&
        !method.flags.is(Flags.Protected) &&
        !method.flags.is(Flags.Synthetic)

      val returnsUnit = method.tree match {
        case defDef: DefDef => defDef.returnTpt.tpe =:= TypeRepr.of[Unit]
        case _ => false
      }

      val hasSingleParameterList =
        method.tree match {
            case defDef: DefDef =>
            defDef.termParamss match {
                case List(TermParamClause(List(param))) =>
                param.tpt.tpe =:= TypeRepr.of[T]

                case _ =>
                false
            }

            case _ =>
            false
        }

      isPublic &&
      hasSingleParameterList &&
      returnsUnit
    )

    report.warning(
      s"Discovered methods: ${methods.map(_.name).mkString(", ")}"
    )


    // Generate one registration per discovered method
    val registrations: List[Expr[Unit]] =
      methods.map(method =>        
        val commandId = Expr(s"aurora.${method.name}")
        val call = Apply(
                    Select(Ref(module), method),
                    List(argument.asTerm)
                  ).asExprOf[Unit]
        val callback: Expr[() => Unit] = '{ () => $call }

        '{
          CommandRegistry.register(
            $context,
            $commandId,
            $callback
          )
        }
      )

    '{
      ${ Expr.ofList(registrations)}.foreach(_ => ())
    }
  }
}


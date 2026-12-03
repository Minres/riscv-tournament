package riscv.tournament

import spinal.core._

// Hardware definition
case class MyTopLevel(imemWords: Int, imemFile: String, dmemWords: Int, dmemFile: String) extends Component {

  val core = RV32I_PLH(
    dataWidth = 32,
    regCount = 32,
    imemWords = imemWords,
    imemFile = imemFile,
    dmemWords = dmemWords,
    dmemFile = dmemFile,
    gpioRegs = 64,
    leds = 8
  )

  val io = cloneOf(core.io)
  io.btn.asInput()
  io.led.asOutput()
  io <> core.io
}

object MyTopLevelVerilog extends App {
  assert(args.length == 4, "incorrect number of arguments, 4 required")
  Config.spinal.generateVerilog(MyTopLevel(
    args(0).toInt,
    args(1),
    args(2).toInt,
    args(3)
  ))
}

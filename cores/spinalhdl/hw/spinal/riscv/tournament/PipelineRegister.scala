package riscv.tournament

import spinal.core._
case class PipelineRegister[T <: Data](hardType: HardType[T], withEnable: Boolean = false, withClear: Boolean = false) extends Area {
  val io = new Bundle {
    val enable = withEnable generate Bool()
    val clear = withClear generate Bool()
    val dIn = cloneOf(hardType)
    val dOut = cloneOf(hardType)
  }

  val enable = if (withEnable) io.enable else True
  val clear = if (withClear) io.clear else False

  val reg = Reg(hardType).initZero()

  io.dOut := reg

  when(clear) {
    reg := reg.getZero
  } otherwise {
    when (enable) {
      reg := io.dIn
    }
  }
}
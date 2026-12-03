package riscv.tournament

import spinal.core._

object Opcode extends SpinalEnum {
  val Load, Store, RType, BType, IType, JType, JALR, LUI, AUIPC, ECALL, NOP = newElement()
}

object Forward extends SpinalEnum {
  val None, Writeback, Memory = newElement()
}

object PCSrc extends SpinalEnum {
  val None, BranchLess, BranchZero, Jump, BranchNonZero, BranchGreaterEqual = newElement()
}

object DMemAccess extends SpinalEnum {
  val Byte, Halfword, Word = newElement()
  defaultEncoding = SpinalEnumEncoding("staticEncoding")(
    Byte -> 0,
    Halfword -> 1,
    Word -> 2
  )
}

object PCTargetSel extends SpinalEnum {
  val Default, Jalr, Lui = newElement()
}

object ResultSrc extends SpinalEnum {
  val ALU, Mem, PCPlus4, PCTarget = newElement()
}

object AluOP extends SpinalEnum {
  val add, sub, lShift, lt, ltu, xor, rShift, rShiftA, or, and = newElement()
  defaultEncoding = SpinalEnumEncoding("staticEncoding")(
    add -> 0,
    sub -> 1,
    lShift -> 2,
    lt -> 5,
    ltu -> 7,
    xor -> 8,
    rShift -> 10,
    rShiftA -> 11,
    or -> 12,
    and -> 14
  )
}

object ImmSrc extends SpinalEnum {
  val I,S,B,J,U,IShift = newElement()
}

trait ExecuteCtrl extends MemoryCtrl {
  val aluControl = AluOP()
  val pcTargetSel = PCTargetSel()
  val aluSrc = Bool()
  val pcSrc = PCSrc()
}

trait MemoryCtrl extends WritebackCtrl {
  val memWrite = Bool()
}

trait WritebackCtrl extends Bundle {
  val regWrite = Bool()
  val resultSrc = ResultSrc()
  val signExt = Bool()
  val memSel = DMemAccess()
}

case class DecodeInfo(dataWidth: Int) extends Bundle {
  val instr = Bits(dataWidth bits)
  val pc = UInt(dataWidth bits)
  val pcPlus4 = UInt(dataWidth bits)
}

case class ExecuteInfo(dataWidth: Int, regCount: Int) extends Bundle with ExecuteCtrl {
  val pc = UInt(dataWidth bits)
  val rd = UInt(log2Up(regCount) bits)
  val rs1 = UInt(log2Up(regCount) bits)
  val rs1Val = Bits(dataWidth bits)
  val rs2 = UInt(log2Up(regCount) bits)
  val rs2Val = Bits(dataWidth bits)
  val immExt = Bits(dataWidth bits)
  val pcPlus4 = UInt(dataWidth bits)
}

case class MemoryInfo(dataWidth: Int, regCount: Int) extends Bundle with MemoryCtrl {
  val aluResult = Bits(dataWidth bits)
  val writeData = Bits(dataWidth bits)
  val rd = UInt(log2Up(regCount) bits)
  val pcTarget = UInt(dataWidth bits)
  val pcPlus4 = UInt(dataWidth bits)
}

case class WritebackInfo(dataWidth: Int, regCount: Int) extends Bundle with WritebackCtrl {
  val aluResult = Bits(dataWidth bits)
  val readData = Bits(dataWidth bits)
  val rd = UInt(log2Up(regCount) bits)
  val pcTarget = UInt(dataWidth bits)
  val pcPlus4 = UInt(dataWidth bits)
}

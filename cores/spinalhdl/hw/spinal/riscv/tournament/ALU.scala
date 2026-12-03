package riscv.tournament

import spinal.core._

case class ALUResult(value: Bits, zero: Bool, less: Bool)

object ALU {
  def calc(op: AluOP.C, a: UInt, b: UInt): ALUResult = {
    val sum = op.asBits(0).mux(a - b , a + b)
    val lt = op.asBits(1).mux(a < b, (a.msb && !b.msb) || (a.msb && sum.msb) || (!b.msb && sum.msb))

    val result = op.mux(
      AluOP.add -> sum,
      AluOP.sub -> sum,
      AluOP.lShift -> (a << b(4 downto 0)).resize(32),
      AluOP.lt -> lt.asUInt.resize(32),
      AluOP.ltu -> lt.asUInt.resize(32),
      AluOP.xor -> (a ^ b),
      AluOP.rShift -> (a >> b(4 downto 0)).resize(32),
      AluOP.rShiftA -> (a.asSInt >> b(4 downto 0)).asUInt.resize(32),
      AluOP.or -> (a | b),
      AluOP.and -> (a & b)
    ).asBits

    ALUResult(result, result === 0, lt)
  }
}

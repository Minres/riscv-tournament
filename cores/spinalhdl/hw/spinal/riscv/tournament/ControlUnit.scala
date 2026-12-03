package riscv.tournament

import spinal.core._

object ControlUnit {
  import Opcode._

  def decodeAluOpIRType(func3: Bits, func75: Bool, rType: Bool): AluOP.C = {
    import AluOP._
    func3.mux(
      B"000" -> (rType && func75).mux(sub , add),
      B"001" -> lShift,
      B"010" -> lt,
      B"011" -> ltu,
      B"100" -> xor,
      B"101" -> func75.mux(rShiftA, rShift),
      B"110" -> or,
      B"111" -> and,
    )
  }

  def decodeAluOpBType(func3: Bits): AluOP.C = {
    import AluOP._
    func3.mux(
      B"000" -> sub,
      B"001" -> sub,
      B"100" -> lt,
      B"101" -> lt,
      B"110" -> ltu,
      B"111" -> ltu,
      default -> add
    )
  }

  def assignControlInfo(target: ExecuteCtrl)(op: Opcode.C, func3: Bits, func75: Bool): Unit = {
    target.aluSrc := op === IType || op === Load || op === Store
    target.pcSrc := op.mux[PCSrc.C](
      JType -> PCSrc.Jump,
      JALR -> PCSrc.Jump,
      BType -> func3.mux[PCSrc.C](
        B"000" -> PCSrc.BranchZero,
        B"001" -> PCSrc.BranchNonZero,
        B"100" -> PCSrc.BranchLess,
        B"101" -> PCSrc.BranchGreaterEqual,
        B"110" -> PCSrc.BranchLess,
        B"111" -> PCSrc.BranchGreaterEqual,
        default -> PCSrc.None
      ),
      default -> PCSrc.None
    )
    target.pcTargetSel := op.mux[PCTargetSel.C](
      JALR -> PCTargetSel.Jalr,
      LUI -> PCTargetSel.Lui,
      default -> PCTargetSel.Default
    )
    target.aluControl := op.mux[AluOP.C](
      RType -> decodeAluOpIRType(func3, func75, True),
      IType -> decodeAluOpIRType(func3, func75, False),
      BType -> decodeAluOpBType(func3),
      default -> AluOP.add
    )
    target.memWrite := op === Store
    target.regWrite := op =/= BType && op =/= Store
    target.resultSrc := op.mux[ResultSrc.C](
      LUI -> ResultSrc.PCTarget,
      AUIPC -> ResultSrc.PCTarget,
      JType -> ResultSrc.PCPlus4,
      JALR -> ResultSrc.PCPlus4,
      Load -> ResultSrc.Mem,
      default -> ResultSrc.ALU
    )
    target.signExt := op === Load && (func3 === B"000" || func3 === B"001")
    target.memSel.assignFromBits(op.mux(
      Store -> func3(1 downto 0),
      Load -> func3(1 downto 0),
      default -> DMemAccess.Byte.asBits
    ))
  }

  def decodeOpcode(op: Bits): Opcode.C = {
    assert(op.getWidth == 7)
    op.mux(
      B"0000011" -> Load,
      B"0100011" -> Store,
      B"0110011" -> RType,
      B"1100011" -> BType,
      B"0010011" -> IType,
      B"1101111" -> JType,
      B"1100111" -> JALR,
      B"0110111" -> LUI,
      B"0010111" -> AUIPC,
      B"1110011" -> ECALL,
      default -> NOP
    )
  }

  def decodeImmSrc(op: Opcode.C, func3: Bits): ImmSrc.C = {
    val immSrc = ImmSrc()
    immSrc := op.mux[ImmSrc.C](
      Load -> ImmSrc.I,
      Store -> ImmSrc.S,
      RType -> ImmSrc.I,
      BType -> ImmSrc.B,
      IType -> func3.mux[ImmSrc.C](B"001" -> ImmSrc.IShift, B"101" -> ImmSrc.IShift, default -> ImmSrc.I),
      JType -> ImmSrc.J,
      JALR -> ImmSrc.I,
      LUI -> ImmSrc.U,
      AUIPC -> ImmSrc.U,
      default -> ImmSrc.I
    )
    immSrc
  }
}
package riscv.tournament

import spinal.core._

case class RV32I_PLH(
  dataWidth: Int, regCount: Int, imemWords: Int, imemFile: String, dmemWords: Int, dmemFile: String,
  gpioRegs: Int, leds: Int
) extends Component {
  val io = new Bundle {
    val btn = in Bool()
    val led = out Bits(leds bits)
  }

  val pcReg = PipelineRegister(UInt(32 bits), withEnable = true)
  pcReg.io.dIn := pcReg.io.dOut + 4

  val imem = Memory(dataWidth, imemWords, MemoryInit.HexFile(imemFile))
  val wfd = PipelineRegister(DecodeInfo(dataWidth), withEnable = true, withClear = true)

  val rf = RegFile(dataWidth, regCount)
  val wde = PipelineRegister(ExecuteInfo(dataWidth, regCount), withClear = true)

  val wem = PipelineRegister(MemoryInfo(dataWidth, regCount))

  val mmio = MemoryRouter(dataWidth, dmemWords, dmemFile, gpioRegs, leds)
  val wmw = PipelineRegister(WritebackInfo(dataWidth, regCount))

  val fetch = new Area {
    val instr = imem.read(pcReg.io.dOut(pcReg.io.dOut.high downto 2).resized)
    wfd.io.dIn.instr := instr
    wfd.io.dIn.pc := pcReg.io.dOut
    wfd.io.dIn.pcPlus4 := pcReg.io.dOut + 4
  }

  val decode = new Area {
    val info = wfd.io.dOut
    val instr = info.instr
    val rs1 = instr(19 downto 15).asUInt
    val rs2 = instr(24 downto 20).asUInt

    val func3 = instr(14 downto 12)
    val op = ControlUnit.decodeOpcode(instr(6 downto 0))

    val immSrc = ControlUnit.decodeImmSrc(op, func3)

    ControlUnit.assignControlInfo(wde.io.dIn)(op, func3, instr(30))

    wde.io.dIn.pc := info.pc
    wde.io.dIn.pcPlus4 := info.pcPlus4
    wde.io.dIn.rd := instr(11 downto 7).asUInt
    wde.io.dIn.rs1 := rs1
    wde.io.dIn.rs2 := rs2
    wde.io.dIn.rs1Val := rf.read(rs1)
    wde.io.dIn.rs2Val := rf.read(rs2)

    wde.io.dIn.immExt := immSrc.mux(
      ImmSrc.I -> signExtend(instr(31 downto 20), dataWidth),
      ImmSrc.S -> signExtend(instr(31 downto 25) ## instr(11 downto 7), dataWidth),
      ImmSrc.B -> signExtend(instr(31) ## instr(7) ## instr(30 downto 25) ## instr(11 downto 8) ## B"0", dataWidth),
      ImmSrc.J -> signExtend(instr(31) ## instr(19 downto 12) ## instr(20) ## instr(30 downto 21) ## B"0", dataWidth),
      ImmSrc.U -> instr(31 downto 12) ## B"0000_0000_0000",
      ImmSrc.IShift -> instr(24 downto 20).resize(dataWidth)
    )
  }

  val hazard = new Area {
    val exec = wde.io.dOut
    val mem = wem.io.dOut
    val wb = wmw.io.dOut
    val jumpOrBranch = False

    val resultSrcE0 = (exec.resultSrc === ResultSrc.Mem || exec.resultSrc === ResultSrc.PCTarget)
    val stall = resultSrcE0 && (decode.rs1 === exec.rd || decode.rs2 === exec.rd)
    val flushD = jumpOrBranch
    val flushE = jumpOrBranch || stall

    pcReg.io.enable := !stall
    wfd.io.enable := !stall
    wfd.io.clear := flushD
    wde.io.clear := flushE

    def forward(rs: UInt): Forward.C = {
      Mux(rs === mem.rd && mem.regWrite && rs =/= 0,
        Forward.Memory,
        Mux( rs === wb.rd && wb.regWrite && rs =/= 0,
          Forward.Writeback,
          Forward.None
        )
      )
    }

    val forwardA = forward(exec.rs1)
    val forwardB = forward(exec.rs2)
  }

  val writeback = new Area {
    val info = wmw.io.dOut

    val dataSgnExt = info.memSel.mux(
      DMemAccess.Byte -> signExtend(info.readData(7 downto 0), dataWidth),
      DMemAccess.Halfword -> signExtend(info.readData(15 downto 0), dataWidth),
      DMemAccess.Word -> info.readData
    )

    val result = info.resultSrc.mux(
      ResultSrc.ALU -> info.aluResult,
      ResultSrc.Mem -> info.signExt.mux(dataSgnExt, info.readData),
      ResultSrc.PCPlus4 -> info.pcPlus4.asBits,
      ResultSrc.PCTarget -> info.pcTarget.asBits
    )

    rf.write(info.rd, result, info.regWrite && info.rd =/= 0)
  }

  val memory = new Area {
    val info = wem.io.dOut

    mmio.io.addr := info.aluResult.asUInt
    mmio.io.we := info.memWrite
    mmio.io.wd := info.writeData
    mmio.io.mask := info.memSel

    val rData = mmio.io.rd

    wmw.io.dIn.assignSomeByName(info)
    wmw.io.dIn.readData := rData
  }

  val execute = new Area {
    val info = wde.io.dOut

    val opA = hazard.forwardA.mux(
      Forward.None -> info.rs1Val,
      Forward.Writeback -> writeback.result,
      Forward.Memory -> memory.info.aluResult
    ).asUInt
    val opB = hazard.forwardB.mux(
      Forward.None -> info.rs2Val,
      Forward.Writeback -> writeback.result,
      Forward.Memory -> memory.info.aluResult
    )
    val srcB = info.aluSrc ? info.immExt | opB

    val result = ALU.calc(info.aluControl, opA, srcB.asUInt)

    val pcTargetBase = info.pcTargetSel.mux(
      PCTargetSel.Default -> info.pc,
      PCTargetSel.Jalr -> opA,
      PCTargetSel.Lui -> U"32'0"
    )
    val pcTarget = pcTargetBase + info.immExt.asUInt

    when(info.pcSrc === PCSrc.Jump ||
      (info.pcSrc === PCSrc.BranchLess && result.less) ||
      (info.pcSrc === PCSrc.BranchZero && result.zero) ||
      (info.pcSrc === PCSrc.BranchNonZero && !result.zero) ||
      (info.pcSrc === PCSrc.BranchGreaterEqual && !result.less)
    ) {
      pcReg.io.dIn := pcTarget
      hazard.jumpOrBranch := True
    }

    wem.io.dIn.assignSomeByName(info)
    wem.io.dIn.aluResult := result.value
    wem.io.dIn.writeData := opB
    wem.io.dIn.pcTarget := pcTarget
  }


  def signExtend(b: Bits, w: Int): Bits = {
    b.asSInt.resize(w).asBits
  }

  mmio.io.btn := io.btn
  io.led := mmio.io.led
}

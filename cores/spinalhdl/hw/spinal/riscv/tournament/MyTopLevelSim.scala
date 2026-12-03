package riscv.tournament

import riscv.tournament.MyTopLevelVerilog.args
import spinal.core._
import spinal.core.sim._

import java.io.{File, FileWriter}



object MyTopLevelSim extends App {
  val a0Reg = 10
  val a1Reg = 11

  assert(args.length == 5, "incorrect number of arguments, 5 required")

  Config.sim.withWave.workspacePath(args(4)).compile {
    val top = MyTopLevel(
      args(0).toInt,
      args(1),
      args(2).toInt,
      args(3)
    )
    top.core.decode.op.simPublic()
    top.core.rf.mem.mem.simPublic()
    top.core.mmio.dmem.mem.simPublic()
    top
  }.doSimUntilVoid { dut =>
    // Fork a process to generate the reset and the clock on the dut
    dut.clockDomain.forkStimulus(period = 10)

    SimTimeout(1000000)

    def rf(addr: Int): Long = dut.core.rf.mem.mem.getBigInt(addr).toLong

    waitUntil(dut.core.decode.op.toEnum == Opcode.ECALL)
    sleep(50)
    val a0Val = rf(a0Reg)

    def printRegisters(): Unit = {
      println("REGISTERS")
      println("=========")
      for (i <- 0 until dut.core.regCount) {
        println(s"$i = 0x${rf(i).toHexString}")
      }
    }

    a0Val match {
      case 18 =>
        val file = new FileWriter(new File(args(4) + "/DUT-spinalhdl.signature"))
        var exportSig = false
        var count = 0
        val formatString = s"%08x"
        for (addr <- 0 until dut.core.dmemWords) {
          val data = dut.core.mmio.dmem.mem.getBigInt(addr).toLong
          val ref = 0x6f5ca309
          if (!exportSig && data == ref) {
            exportSig = true
          } else if (exportSig && data == ref) {
            file.append(formatString.format(data) + "\n")
            var remain = count % 4
            remain = 4 - remain - 1
            for (i <- 0 until remain) {
              file.append("00000000\n")
            }
            exportSig = false
          }
          if (exportSig) {
            file.append(formatString.format(data) + "\n")
            count = count + 1
          }
        }
        file.close()
        simSuccess()
      case 0 =>
      case 1 => println(dut.core.rf.read(a1Reg))
      case 4 => ???
      case 10 =>
        println("Program ended")
        printRegisters()
        simSuccess()
      case 11 =>
        ???
      case 17 =>
        println(s"Program ended with return code ${rf(a1Reg).toInt}")
        printRegisters()
        simSuccess()
      case _ =>
        println(s"Program ended with invalid ecall: A0=$a0Val A1=${rf(a1Reg).toInt}")
        printRegisters()
        simFailure()
    }
  }
}

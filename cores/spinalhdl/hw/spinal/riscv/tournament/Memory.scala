package riscv.tournament

import spinal.core._
import spinal.lib._
import spinal.lib.misc.HexTools

import scala.io.Source

sealed trait MemoryInit {
  def apply(mem: Mem[Bits]): Unit
}
object MemoryInit {
  case object Zero extends MemoryInit {
    def apply(mem: Mem[Bits]): Unit = mem.init((0 until mem.wordCount).map(_ => 0))
  }
  case class HexFile(name: String) extends MemoryInit {
    def apply(mem: Mem[Bits]): Unit = {
      val initContent = Array.fill[BigInt](mem.wordCount)(0)
      var currentIndex = 0
      val source = Source.fromFile(name)
      for (line <- source.getLines) {
        val elements = line.split(' ')
        if (elements.length == 1) {
          initContent(currentIndex) = BigInt.apply(elements(0), radix = 16)
          currentIndex += 1
        } else if (elements.length == 2) {

        } else {
          ???
        }
      }
      source.close()
      mem.initBigInt(initContent)
    }
  }
}

case class RegFile(dataWidth: Int, words: Int) extends Area {
  val mem = Memory(dataWidth, words, MemoryInit.Zero)
  val bypass = Flow(new Bundle {
    val addr = UInt(log2Up(words) bits)
    val data = Bits(dataWidth bits)
  })

  bypass.valid := False
  bypass.payload.assignDontCare()

  def read(addr: UInt): Bits = {
    Mux(bypass.valid && bypass.addr === addr,
      bypass.data,
      mem.read(addr)
    )
  }
  def write(addr: UInt, data: Bits, enable: Bool): Unit = {
    when (enable) {
      bypass.valid := True
      bypass.addr := addr
      bypass.data := data
    }
    mem.write(addr, data, enable)
  }
}

case class Memory(dataWidth: Int, words: Int, init: MemoryInit) extends Area {
  val mem = Mem(Bits(dataWidth bits), words)
  mem.addAttribute("ram_style", "")
  init(mem)

  def read(addr: UInt): Bits = mem(addr)
  def write(addr: UInt, data: Bits, enable: Bool): Unit = mem.write(addr, data, enable)
  def readWrite(addr: UInt, data: Bits, enable: Bool, mask: DMemAccess.C): Bits = {
    assert(dataWidth == 32)
    val dataV = Vec(Bits(8 bits), 4)
    dataV.assignFromBits(data)
    val value = Vec(Bits(8 bits), 4)
    value.assignFromBits(mem(addr(addr.high downto 2).resized))
    val returnData = Vec(Bits(8 bits), 4)
    val start = addr(1 downto 0)

    val numBytes = mask.mux(
      DMemAccess.Byte -> U"3'd1",
      DMemAccess.Halfword -> U"3'd2",
      DMemAccess.Word -> U"3'd4"
    )

    val returnData2 = Vec.tabulate(4)(i => (numBytes < i).mux(value((start + i)(1 downto 0)), B"8'0"))
    def handleIndex(idx: Int): Unit = {
      returnData(idx) := value((start + idx)(1 downto 0))
      value((start + idx)(1 downto 0)) := dataV(idx)
    }

    handleIndex(0)

    when (mask === DMemAccess.Halfword || mask === DMemAccess.Word) {
      assert(addr(0) === False, "memory address alignment missmatch for half word access")
      handleIndex(1)
    } otherwise {
      returnData(1) := 0
    }

    when (mask === DMemAccess.Word) {
      assert(addr(1 downto 0) === U"00", "memory address alignment missmatch for word access")
      handleIndex(2)
      handleIndex(3)
    } otherwise {
      returnData(2) := 0
      returnData(3) := 0
    }

    mem.write(addr(addr.high downto 2).resized, value.asBits, enable)

    returnData2.asBits
  }
}


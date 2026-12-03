package riscv.tournament

import spinal.core._

case class MemoryRouter(dataWidth: Int, dmemWords: Int, dmemFile: String, gpioRegs: Int, leds: Int) extends Component {
  val io = new Bundle {
    val addr = in UInt(dataWidth bits)
    val wd = in Bits(dataWidth bits)
    val we = in Bool()
    val rd = out Bits(dataWidth bits)
    val mask = in(DMemAccess())

    val btn = in Bool()
    val led = out Bits(leds bits)
  }

  val dmem = Memory(dataWidth, dmemWords, MemoryInit.HexFile(dmemFile))
  val gpio = Gpio(dataWidth, gpioRegs, leds)

  val addrSelect = io.addr(dataWidth-1 downto dataWidth-4)
  val selDMem = addrSelect === 1
  val selGpio = addrSelect === 2

  val dMemRead = dmem.readWrite(io.addr.resized, io.wd, io.we & selDMem, io.mask)
  //val dMemRead = dmem.read(io.addr.resized)
  //dmem.write(io.addr.resized, io.wd, io.we & selDMem)

  gpio.io.addr := io.addr
  gpio.io.wd := io.wd
  gpio.io.we := io.we & selGpio
  gpio.io.mask := io.mask

  io.rd := selDMem.mux(dMemRead, selGpio.mux(gpio.io.rd, B"32'0"))

  gpio.io.btn := io.btn
  io.led := gpio.io.led
}

case class Gpio(dataWidth: Int, registers: Int, leds: Int) extends Component {
  val io = new Bundle {
    val addr = in UInt(dataWidth bits)
    val wd = in Bits(dataWidth bits)
    val we = in Bool()
    val rd = out Bits(dataWidth bits)
    val mask = in(DMemAccess())

    val btn = in Bool()
    val led = out Bits(leds bits)
  }

  val regs = Memory(dataWidth, registers, MemoryInit.Zero)

  io.rd := regs.readWrite(io.addr.resized, io.wd, io.we, io.mask)

  io.led := regs.read(U"0".resized)(15+leds-1 downto 15)

  // Todo: btn
}

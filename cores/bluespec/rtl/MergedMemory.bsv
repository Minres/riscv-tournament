package MergedMemory;
`ifdef MERGED_BLUESIM
import RegFile::*;
import Types::*;
`endif

interface MergedMemory#(numeric type aw);
    method Action upd(Bit#(aw) address, Bit#(32) value);
    method Bit#(32) sub(Bit#(aw) address);
    method Bit#(32) debugRead(Bit#(aw) address);
endinterface

`ifndef MERGED_BLUESIM
import "BVI" RegFileLoad =
module mkMergedMemory#(String image, Integer dataWords)(MergedMemory#(aw));
    parameter file = image;
    parameter addr_width = valueOf(aw);
    parameter data_words = dataWords;
    parameter data_width = 32;
    parameter lo = 0;
    parameter hi = 2**valueOf(aw)-1;
    parameter binary = 0;
    parameter gpio_base = 2**(valueOf(aw)-1);
    default_clock clk(CLK);
    no_reset;
    method upd(ADDR_IN, D_IN) enable(WE);
    method D_OUT_1 sub(ADDR_1);
    method D_OUT_2 debugRead(ADDR_2);
    `ifdef SIMULATION
    schedule sub CF (sub, debugRead);
    schedule debugRead C debugRead;
    `else
    schedule (sub, debugRead) CF (sub, debugRead);
    `endif
    schedule (sub, debugRead) SB upd;
    schedule upd SBR upd;
endmodule

`else
module mkMergedMemory#(String image, Integer dataWords)(MergedMemory#(aw))
    provisos (Add#(1, lowWidth, aw), Add#(6, extraWidth, lowWidth));
    // Bluesim cannot execute a Verilog BVI. This model uses the original
    // independent image loaders and the same logical GPIO word mapping.
    RegFile#(Bit#(lowWidth), Bit#(32)) lower <- mkRegFileLoad(image, 0, fromInteger(dataWords - 1));
    RegFile#(Bit#(6), Bit#(32)) gpio <- mkRegFileFullLoad(zeroFile);
    method Action upd(Bit#(aw) address, Bit#(32) value);
        Bit#(lowWidth) lowAddress = truncate(address);
        if (address[valueOf(aw)-1] == 1) gpio.upd(truncate(lowAddress), value);
        else lower.upd(lowAddress, value);
    endmethod
    method Bit#(32) sub(Bit#(aw) address);
        Bit#(lowWidth) lowAddress = truncate(address);
        return address[valueOf(aw)-1] == 1 ? gpio.sub(truncate(lowAddress)) : lower.sub(lowAddress);
    endmethod
    method Bit#(32) debugRead(Bit#(aw) address);
        return lower.sub(truncate(address));
    endmethod
endmodule
`endif
endpackage

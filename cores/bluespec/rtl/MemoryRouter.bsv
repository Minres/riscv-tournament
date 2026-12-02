package MemoryRouter;
import Types :: *;
import Vector :: *;
import RegFile :: *;
import MergedMemory :: *;
import Assert :: *;
interface MemoryRouter#(numeric type dmem_size);
    method ActionValue#(Bit#(32)) access(Bit#(32) addr, Bit#(TAdd#(TLog#(dmem_size), 1)) address, Bool dmemSelect, Bool gpioSelect, DMemAccess sel, Maybe#(Bit#(32)) data);
    method Vector#(8, Bool) led();
    (*always_ready*)
    method Action btn();
    `ifdef SIMULATION
    method Bit#(32) data(Bit#(TLog#(dmem_size)) address);
    `endif
endinterface
module mkMemoryRouter#(String dmem_file)(MemoryRouter#(dmem_size)) provisos (Add#(__a, TLog#(dmem_size), 30), Add#(6, extraWidth, TLog#(dmem_size)));
    MergedMemory#(TAdd#(TLog#(dmem_size), 1)) mem <- mkMergedMemory(dmem_file, valueOf(dmem_size));
    RegFile#(Bit#(1), Bit#(8)) ledShadow <- mkRegFileLoad(zeroFile, 0, 0);
    method ActionValue#(Bit#(32)) access(Bit#(32) addr, Bit#(TAdd#(TLog#(dmem_size), 1)) address, Bool dmemSelect, Bool gpioSelect, DMemAccess sel, Maybe#(Bit#(32)) data);
        Bit#(3) bytes = 0;
        case (sel)
            Byte: bytes = 1;
            Halfword: begin
                `ifdef SIMULATION
                dynamicAssert(!(dmemSelect || gpioSelect) || addr[0] == 0, "memory address alignment missmatch for half word access");
                `else
                dynamicAssert(addr[0] == 0, "memory address alignment missmatch for half word access");
                `endif
                bytes = 2;
            end
            Word: begin
                `ifdef SIMULATION
                dynamicAssert(!(dmemSelect || gpioSelect) || addr[1:0] == 0, "memory address alignment missmatch for word access");
                `else
                dynamicAssert(addr[1:0] == 0, "memory address alignment missmatch for word access");
                `endif
                bytes = 4;
            end
        endcase

        Vector#(4, Bit#(8)) value = unpack(mem.sub(address));
        //Vector#(4, Bit#(8)) value = unpack(mem[address]);
        Vector#(4, Bit#(8)) ret = unpack(0);

        Bit#(2) start = addr[1:0];

        for (Bit#(3) i = 0; i < 4; i = i + 1) begin
            if (i < bytes) ret[i] = value[start + truncate(i)];
        end

        if (data matches tagged Valid .d) begin
            Vector#(4, Bit#(8)) inputBytes = unpack(d);
            Bit#(2) offset0 = fromInteger(0) - start;
            if ((bytes == 4 || (bytes == 2 && offset0 < 2) || (bytes == 1 && offset0 == 0))) value[0] = inputBytes[offset0];
            Bit#(2) offset1 = fromInteger(1) - start;
            if ((bytes == 4 || (bytes == 2 && offset1 < 2) || (bytes == 1 && offset1 == 0))) value[1] = inputBytes[offset1];
            Bit#(2) offset2 = fromInteger(2) - start;
            if ((bytes == 4 || (bytes == 2 && offset2 < 2) || (bytes == 1 && offset2 == 0))) value[2] = inputBytes[offset2];
            Bit#(2) offset3 = fromInteger(3) - start;
            if ((bytes == 4 || (bytes == 2 && offset3 < 2) || (bytes == 1 && offset3 == 0))) value[3] = inputBytes[offset3];
        end
        if ((dmemSelect || gpioSelect) && isValid(data)) begin
            mem.upd(address, pack(value));
            if (gpioSelect && addr[7:2] == 0) ledShadow.upd(0, pack(value)[27:20]);
        end

        return (dmemSelect || gpioSelect) ? pack(ret) : 0;
    endmethod
    method Vector#(8, Bool) led = unpack(ledShadow.sub(0));
    method Action btn();
    endmethod
    `ifdef SIMULATION
    method Bit#(32) data(Bit#(TLog#(dmem_size)) address);
        return mem.debugRead({1'b0, address});
    endmethod
    `endif
endmodule
endpackage

package ALU;

import Types :: *;

typedef struct {
    Bit#(width) result;
    Bool zero;
    Bool less;
} ALUResult#(numeric type width) deriving (Bits, Eq, FShow);

interface ALU#(numeric type datawidth);
    method ALUResult#(datawidth) exec(AluOP op, Bit#(datawidth) a, Bit#(datawidth) b);
endinterface

module mkALU(ALU#(datawidth)) provisos (Add#(a__, 1, datawidth));

    function Bool ltu(Int#(datawidth) a, Int#(datawidth) b);
        return a < b;
    endfunction

    function Bit#(datawidth) ashift(Int#(datawidth) a, Bit#(datawidth) b);
        return pack(a >> b[4:0]);
    endfunction
    
    method ALUResult#(datawidth) exec(AluOP op, Bit#(datawidth) a, Bit#(datawidth) b);
        Bool subtract = pack(op)[0] == 1;
        let addB = subtract ? ~b : b;
        let sum = a + addB + zeroExtend(pack(subtract));
        Bool lt = (pack(op)[1] == 1) ? a < b : (a[31] == 1 && b[31] == 0) || (a[31] == 1 && sum[31] == 1) || (b[31] == 0 && sum[31] == 1);
        Bit#(datawidth) shiftIn = (op == LShift) ? reverseBits(a) : a;
        Bit#(1) signBit = pack(op == RShiftA) & a[valueOf(datawidth)-1];
        Int#(TAdd#(datawidth, 1)) signedIn = unpack({signBit, shiftIn});
        Bit#(datawidth) shifted = truncate(pack(signedIn >> b[4:0]));
        Bit#(datawidth) shiftResult = (op == LShift) ? reverseBits(shifted) : shifted;
        Bit#(datawidth) result = 0;
        case (op)
            Add: result = sum;
            Sub: result = sum;
            LShift: result = shiftResult;
            LT: result = extend(pack(lt));
            LTU: result = extend(pack(lt));
            XOR: result = a ^ b;
            RShift: result = shiftResult;
            RShiftA: result = shiftResult;
            OR: result = a | b;
            AND: result = a & b;
        endcase

        return ALUResult {
            result: result,
            zero: result == 0,
            less: lt
        };
    endmethod
endmodule

endpackage
package RV32I_PLH;

import IMem :: *;
import RegisterFile :: *;
import MemoryRouter :: *;
import ALU :: *;
import ControlUnit :: *;
import Types :: *;
import HazardUnit  :: *;
import PipelineReg :: *;

import Logging :: *;

import Vector :: *;

interface Top;
    (*always_ready*)
    method Vector#(8, Bool) led();
    (*always_ready, enable="btn"*)
    method Action btn();
endinterface

interface RV32I_PLH;
    (*always_ready*)
    method Vector#(8, Bool) led();
    (*always_ready*)
    method Action btn();
    `ifdef SIMULATION
    (*always_ready*)
    method Bit#(WIDTH) registers(Bit#(TLog#(32)) index);
    method Bool g_ecall();
    (*always_ready*)
    method Bit#(32) data(Bit#(TLog#(DMEM_SIZE)) address);
    method Action setActive(Bool active);
    `endif
endinterface

(*no_default_reset*)
module mkTop#(parameter String imem_file, parameter String dmem_file)(Top);
    Reset usr_rst <- mkGateMateUserReset();

    (*hide*) let _core <- mkRV32I_PLH(imem_file, dmem_file, reset_by usr_rst);
    
    method Vector#(8, Bool) led();
        return map(\not , _core.led());
    endmethod
    method Action btn = _core.btn;
endmodule

module mkRV32I_PLH#(parameter String imem_file, parameter String dmem_file)(RV32I_PLH);
    Logger logF <- mkLogger("fetch");
    Logger logD <- mkLogger("decode");
    Logger logE <- mkLogger("execute");
    Logger logM <- mkLogger("memory");
    Logger logW <- mkLogger("writeback");

    Wire#(Bool) stallF <- mkBypassWire;
    Wire#(Bool) stallD <- mkBypassWire;
    Wire#(Bool) flushD <- mkBypassWire;
    Wire#(Bool) flushE <- mkBypassWire;
    Reg#(Bit#(WIDTH)) reg_PC <- mkPipelineReg(stallF, False);
    Reg#(DecodeInfo) reg_decode <- mkPipelineReg(stallD, flushD);
    Reg#(ExecuteInfo) reg_execute <- mkPipelineReg(False, flushE);
    Reg#(MemoryInfo) reg_memory <- mkPipelineReg(False, False);
    Reg#(WritebackInfo) reg_writeback <- mkPipelineReg(False, False);

    IMem#(WIDTH, WIDTH) imem <- mkIMem(valueOf(IMEM_SIZE), imem_file);
    RegisterFile#(32, WIDTH) regfile <- mkRegisterFile();

    ControlUnit ctrlUnit <- mkControlUnit;

    HazardUnit hazard <- mkHazardUnit(regToReadOnly(reg_decode), regToReadOnly(reg_execute), regToReadOnly(reg_memory), regToReadOnly(reg_writeback));

    (*fire_when_enabled, no_implicit_conditions*)
    rule setWires;
        stallF <= hazard.stallF;
        stallD <= hazard.stallD;
        flushD <= hazard.flushD;
        flushE <= hazard.flushE;
    endrule

    `ifdef SIMULATION
    Reg#(Bool) activeReg[2] <- mkCReg(2, False);
    Bool active = activeReg[1];
    `else
    Bool active = True;
    `endif

    Wire#(Bit#(WIDTH)) updatePC <- mkWire;
    Wire#(Bit#(WIDTH)) newPC <- mkWire;

    rule jumpOrBranch if (active);
        reg_PC <= updatePC;
        hazard.jumpOrBranch();
    endrule
    
    (*preempts="jumpOrBranch,nextPC"*)
    rule nextPC if (active);
        reg_PC <= reg_PC + 4;
    endrule

    rule fetch if (active);
        let instr = imem.read(reg_PC);
        reg_decode <= DecodeInfo {
            instr: instr,
            pc: reg_PC,
            pcPlus4Valid: True
        };

        logF.log(INFO, $format("Fetching instruction from address 0x%x: 0x%x", reg_PC, instr));
    endrule

    function Bit#(width) duplicate(Bit#(1) i);
        return pack(replicate(i));
    endfunction

    rule decode if (active);
        let info = reg_decode;
        Bit#(WIDTH) i = info.instr;
        Instr instr = unpack(info.instr);
        let rs1 = regfile.readA1(instr.rs1);
        let rs2 = regfile.readA1(instr.rs2);
        Bit#(WIDTH) imm = 0;
        match {.ctrl,.immSrc} = ctrlUnit.handle(instr.op, instr.func3, instr.func75);

        logD.log(INFO, $format("Decoding instruction 0x%x", info.instr));
        logD.log(INFO, fshow(instr));
        logD.log(DEBUG, $format("Control Info: ", fshow(ctrl), fshow(immSrc)));
        logD.log(TRACE, $format("Register values rs1 0x%x rs2 0x%x", fshow(rs1), fshow(rs2)));

        case (immSrc)
            I: imm = signExtend(i[31:20]);
            S: imm = signExtend({i[31:25],i[11:7]});
            B: imm = {duplicate(i[31]),i[7],i[30:25],i[11:8],1'b0};
            J: imm = {duplicate(i[31]),i[19:12],i[20],i[30:21],1'b0};
            U: imm = {i[31:12],12'b0};
            IShift: imm = zeroExtend(i[24:20]);
        endcase
        logD.log(TRACE, $format("Immediate: 0x%x", imm));

        reg_execute <= ExecuteInfo {
            ctrl: ctrl,
            rs1Val: rs1,
            rs2Val: rs2,
            rd: instr.rd,
            rs1: instr.rs1,
            rs2: instr.rs2,
            pc: info.pc,
            pcPlus4Valid: info.pcPlus4Valid,
            immExt: imm
        };
    endrule

    ALU#(WIDTH) alu <- mkALU;

    Wire#(Bit#(WIDTH)) resultW <- mkDWire(0);
    Wire#(Bit#(WIDTH)) aluResultM <- mkDWire(0);

    rule execute if (active);
        let info = reg_execute;

        let opA = case (hazard.forwardA)
            None: info.rs1Val;
            Writeback: resultW;
            Memory: aluResultM;
        endcase;
        let opB = case (hazard.forwardB)
            None: info.rs2Val;
            Writeback: resultW;
            Memory: aluResultM;
        endcase;
        logE.log(INFO, fshow(info));
        logE.log(DEBUG, $format("forwardA %d forwardB %d", hazard.forwardA, hazard.forwardB));

        let srcB = (info.ctrl.aluSrc) ? info.immExt : opB;
        logE.log(TRACE, $format("opA 0x%x opB 0x%x srcB 0x%x", opA, opB, srcB));

        let result = alu.exec(info.ctrl.aluControl, opA, srcB);

        logE.log(DEBUG, $format("aluResult ", fshow(result)));


        let pcTarget = case(info.ctrl.pcTargetSel)
            Default: info.pc;
            Jalr: opA;
            Lui: 0;
        endcase;

        logE.log(TRACE, $format("pcTargetBase 0x%x", pcTarget));

        pcTarget = pcTarget + info.immExt;
        if (info.ctrl.pcTargetSel == Jalr) pcTarget = pcTarget & 32'hfffffffe;

        logE.log(TRACE, $format("pcTarget 0x%x", pcTarget));

        if (info.ctrl.pcSrc == Jump ||
            (info.ctrl.pcSrc == BranchLess && result.less) ||
            (info.ctrl.pcSrc == BranchZero && result.zero) ||
            (info.ctrl.pcSrc == BranchNonZero && !result.zero) ||
            (info.ctrl.pcSrc == BranchGreaterEqual && !result.less)
        ) begin
            logE.logS(DEBUG, "Jump/Branch Condition fulfilled");
            updatePC <= pcTarget;
        end

        Bit#(TLog#(DMEM_SIZE)) dataAddress = truncate(result.result[31:2]);
        Bit#(TLog#(DMEM_SIZE)) gpioAddress = zeroExtend({result.result[3:2], result.result[7:2]});
        Bool isGPIO = result.result[31:28] == 4'h2;
        Bit#(TAdd#(TLog#(DMEM_SIZE), 1)) memAddress = isGPIO ? {1'b1, gpioAddress} : {1'b0, dataAddress};
        reg_memory <= MemoryInfo {
            ctrl: info.ctrl.m,
            memAddress: memAddress,
            dmemSelect: result.result[31:28] == 4'h1,
            gpioSelect: isGPIO,
            aluResult: result.result,
            writeData: opB,
            rd: info.rd,
            pcTarget: pcTarget,
            pcPlus4: info.pc + (info.pcPlus4Valid ? 4 : 0)
        };
    endrule

    MemoryRouter#(DMEM_SIZE) memory_router <- mkMemoryRouter(dmem_file);

    rule memory if (active);
        let info = reg_memory;
        logM.log(INFO, fshow(info));
        let wData = (info.ctrl.memWrite) ? tagged Valid info.writeData : tagged Invalid;
        logM.log(DEBUG, $format("WriteData ", fshow(wData)));
        let rData <- memory_router.access(info.aluResult, info.memAddress, info.dmemSelect, info.gpioSelect, info.ctrl.wb.memSel, wData);
        logM.log(DEBUG, $format("ReadData 0x%x", rData));

        let dataSgnExt = case(info.ctrl.wb.memSel)
            Byte: signExtend(rData[7:0]);
            Halfword: signExtend(rData[15:0]);
            Word: rData;
        endcase;

        logM.log(TRACE, $format("DataSgnExt 0x%x", dataSgnExt));

        let result = case(info.ctrl.wb.resultSrc)
            ALU: info.aluResult;
            Mem: ((info.ctrl.wb.signExtEn) ? dataSgnExt : rData);
            PCPlus4: info.pcPlus4;
            PCTarget: info.pcTarget;
        endcase;

        reg_writeback <= WritebackInfo {
            ctrl: info.ctrl.wb,
            result: result,
            rd: info.rd
        };

        aluResultM <= info.aluResult;
    endrule

    Wire#(Tuple2#(Bit#(REGW), Bit#(WIDTH))) writeRegfile <- mkWire;

    rule updateRegfile;
        match {.addr, .data} = writeRegfile;
        regfile.writeA3(addr, data);
    endrule

    rule writeback if (active);
        let info = reg_writeback;
        logW.log(INFO, fshow(info));
        let result = info.result;

        logW.log(DEBUG, $format("Result 0x%x", result));
        

        resultW <= result;

        if (info.ctrl.regWrite && info.rd != 0) writeRegfile <= tuple2(info.rd, result);

    endrule

    method led = memory_router.led;
    method btn = memory_router.btn;

    `ifdef SIMULATION
    method data = memory_router.data;
    method Bool g_ecall();
        Instr instr = unpack(reg_decode.instr);
        return instr.op == ECALL;
    endmethod
    method registers = regfile.registers;

    method Action setActive(Bool a);
        activeReg[0] <= a;
    endmethod
    `endif

endmodule

interface UserReset;
    interface Reset reset_out;
endinterface

import "BVI" CC_USR_RSTN =
module vGateMateUserReset(UserReset);
    no_reset;

    default_clock no_clock;

    output_reset reset_out(USR_RSTN);
endmodule

module mkGateMateUserReset(Reset);
   (* hide *)
   UserReset _r <- vGateMateUserReset();
   return _r.reset_out;
endmodule

endpackage

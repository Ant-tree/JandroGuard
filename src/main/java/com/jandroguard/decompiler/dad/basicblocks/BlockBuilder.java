package com.jandroguard.decompiler.dad.basicblocks;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import com.jandroguard.core.dex.Instruction;
import com.jandroguard.decompiler.dad.DexIns;
import com.jandroguard.decompiler.dad.GenInvokeRetName;
import com.jandroguard.decompiler.dad.OpcodeIns;
import com.jandroguard.decompiler.dad.instruction.IRForm;

/**
 * 1:1 port of {@code basic_blocks.py.build_node_from_block}.
 *
 * <p>Walks one Dalvik {@link BlockSource basic block}'s instructions,
 * dispatches each through {@link OpcodeIns#INSTRUCTION_SET} with the
 * right extra argument (gen_ret / fillarray payload / exception type /
 * etc.), and finally chooses a {@link BasicBlock} subtype based on
 * the terminating opcode (return / switch / if / throw / goto-or-stmt).</p>
 */
public final class BlockBuilder {

    private static final Logger logger = LoggerFactory.getLogger(BlockBuilder.class);

    private BlockBuilder() {}

    public static BasicBlock buildNodeFromBlock(BlockSource block,
                                                Map<Object, IRForm> vmap,
                                                GenInvokeRetName gen_ret) {
        return buildNodeFromBlock(block, vmap, gen_ret, null);
    }

    public static BasicBlock buildNodeFromBlock(BlockSource block,
                                                Map<Object, IRForm> vmap,
                                                GenInvokeRetName gen_ret,
                                                String exception_type) {
        Instruction lastIns = null;
        List<IRForm> lins = new ArrayList<>();
        int idx = block.getStart();

        for (Instruction ins : block.getInstructions()) {
            lastIns = ins;
            int opcode = ins.getOpValue();
            // Python: opcode == -1 marks "no opcode" (skip).
            // In Java the only way getOpValue() returns -1 is if upstream
            // supplied a synthetic instruction; treat the same way.
            if (opcode == -1) {
                idx += ins.getLength();
                continue;
            }

            OpcodeIns.OpcodeHandler _ins;
            if (opcode < 0 || opcode >= OpcodeIns.INSTRUCTION_SET.length) {
                logger.error("Unknown instruction : {}.", ins.getName().toLowerCase());
                _ins = OpcodeIns.INSTRUCTION_SET[0];
            } else {
                _ins = OpcodeIns.INSTRUCTION_SET[opcode];
            }

            DexIns dexIns = new DexIns(ins);
            // fill-array-data
            if (opcode == 0x26) {
                Object fillarray = block.getSpecialIns(idx);
                lins.add(_ins.apply(dexIns, vmap, gen_ret, fillarray));
            }
            // invoke-kind[/range]: 0x6E-0x72 + 0x74-0x78
            else if ((0x6E <= opcode && opcode <= 0x72) || (0x74 <= opcode && opcode <= 0x78)) {
                lins.add(_ins.apply(dexIns, vmap, gen_ret, null));
            }
            // filled-new-array[/range]: 0x24-0x25 — Python calls
            // gen_ret.new() at the call site to allocate a fresh IR;
            // our dispatch lambda performs the same call when it
            // receives the GenInvokeRetName via {@code r.new_()}.
            else if (0x24 <= opcode && opcode <= 0x25) {
                lins.add(_ins.apply(dexIns, vmap, gen_ret, null));
            }
            // move-result*: 0x0A-0x0C — pass gen_ret directly; the
            // dispatch lambda extracts the IR via gen_ret.last().
            else if (0xA <= opcode && opcode <= 0xC) {
                lins.add(_ins.apply(dexIns, vmap, gen_ret, null));
            }
            // move-exception
            else if (opcode == 0xD) {
                lins.add(_ins.apply(dexIns, vmap, gen_ret, exception_type));
            }
            // monitor-{enter,exit}: 0x1D-0x1E – Python skips entirely
            else if (0x1D <= opcode && opcode <= 0x1E) {
                idx += ins.getLength();
                continue;
            }
            else {
                lins.add(_ins.apply(dexIns, vmap, gen_ret, null));
            }
            idx += ins.getLength();
        }

        String name = block.getName();
        BasicBlock node;
        int opcode = lastIns != null ? lastIns.getOpValue() : -1;

        // return*
        if (0xE <= opcode && opcode <= 0x11) {
            node = new ReturnBlock(name, lins);
        }
        // {packed,sparse}-switch: 0x2B-0x2C
        else if (0x2B <= opcode && opcode <= 0x2C) {
            idx -= lastIns.getLength();
            Object values = block.getSpecialIns(idx);
            node = new SwitchBlock(name, values, lins);
        }
        // if-test[z]: 0x32-0x3D
        else if (0x32 <= opcode && opcode <= 0x3D) {
            CondBlock cb = new CondBlock(name, lins);
            cb.off_last_ins = lastIns.getRefOffset();
            node = cb;
        }
        // throw
        else if (opcode == 0x27) {
            node = new ThrowBlock(name, lins);
        }
        else {
            // goto*: 0x28-0x2A – Python pops the trailing IR (the goto
            // mapped to a NopExpression) before constructing the block.
            if (0x28 <= opcode && opcode <= 0x2A && !lins.isEmpty()) {
                lins.remove(lins.size() - 1);
            }
            node = new StatementBlock(name, lins);
        }
        return node;
    }
}

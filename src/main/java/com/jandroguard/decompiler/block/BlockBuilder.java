package com.jandroguard.decompiler.block;

import com.jandroguard.decompiler.graph.GenInvokeRetName;
import com.jandroguard.decompiler.node.Node;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.util.*;

/**
 * Builds decompiler nodes from analysis basic blocks.
 * Converts DEXBasicBlock (from analysis) into the appropriate block type
 * (StatementBlock, CondBlock, SwitchBlock, etc.).
 * Converted from androguard.decompiler.dad.basic_blocks.build_node_from_block.
 *
 * Note: INSTRUCTION_SET dependency will be connected in Phase 6-3 (opcode_ins).
 */
public class BlockBuilder {

    private static final Logger logger = LoggerFactory.getLogger(BlockBuilder.class);

    /**
     * Build a decompiler node from an analysis basic block.
     *
     * @param block   the DEXBasicBlock from analysis
     * @param vmap    variable mapping (register -> Variable)
     * @param genRet  return name generator for invoke results
     * @param exceptionType exception type for catch blocks (null if not catch)
     * @return the constructed node
     */
    public static Node buildNodeFromBlock(Object block, Map<Integer, Object> vmap,
                                          GenInvokeRetName genRet, String exceptionType) {
        // This method processes each instruction in the block through INSTRUCTION_SET
        // and creates the appropriate block type based on the last opcode.
        //
        // The full implementation will be connected when instruction.py and opcode_ins.py
        // are converted (Phase 6-3). For now, we provide the structural framework.

        List<Object> lins = new ArrayList<>();
        int opcode = 0;
        // Object lastIns = null;

        // TODO: Iterate block.getInstructions(), map through INSTRUCTION_SET,
        // handle special opcodes (fill-array-data, invoke, move-result, etc.)

        String name = "block";  // block.getName()

        // Determine block type from last opcode
        if (opcode >= 0x0E && opcode <= 0x11) {
            // return*
            return new ReturnBlock(name, lins);
        } else if (opcode >= 0x2B && opcode <= 0x2C) {
            // packed-switch / sparse-switch
            return new SwitchBlock(name, null, lins);
        } else if (opcode >= 0x32 && opcode <= 0x3D) {
            // if-test / if-testz
            CondBlock condBlock = new CondBlock(name, lins);
            // condBlock.setOffLastIns(lastIns.getRefOff());
            return condBlock;
        } else if (opcode == 0x27) {
            // throw
            return new ThrowBlock(name, lins);
        } else {
            // goto* or statement
            if (opcode >= 0x28 && opcode <= 0x2A && !lins.isEmpty()) {
                lins.remove(lins.size() - 1);
            }
            return new StatementBlock(name, lins);
        }
    }

    /**
     * Convenience overload without exception type.
     */
    public static Node buildNodeFromBlock(Object block, Map<Integer, Object> vmap,
                                          GenInvokeRetName genRet) {
        return buildNodeFromBlock(block, vmap, genRet, null);
    }
}

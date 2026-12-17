package dev.zeith.lzvm.program;

import dev.zeith.lzvm.exception.*;
import dev.zeith.lzvm.op.LzOpcodes;

import java.util.*;

/**
 * Flow sensitive operand stack analysis for {@link LzProgramBody}.
 * <p>
 * Simulating the operand stack in a single linear pass breaks as soon as the program contains jumps:
 * a backward jump (a loop) revisits instructions with a different stack state than the one the linear
 * walk happened to have when it first visited them, and values crossing a forward jump are tracked
 * against the wrong path. This analyzer decodes the program into basic blocks and runs a data flow
 * fixpoint over the operand stack, so every instruction is analyzed with the merged state of <i>all</i>
 * paths that can reach it.
 * <p>
 * The result is a per instruction snapshot of the operand stack ({@link #stateBefore(int)}), which lets
 * an emitter walk the code linearly while still knowing the correct types at join points and loop heads.
 */
public class LzStackAnalyzer
{
	/** A single operand stack entry: its type, plus the instruction that produced it (used for error messages). */
	public static final class Slot
	{
		public final ArgType type;
		public final int from;
		
		public Slot(ArgType type, int from)
		{
			this.type = type;
			this.from = from;
		}
		
		@Override
		public String toString()
		{
			return type.desc + "@I" + from;
		}
	}
	
	private final LzProgramBody body;
	private final int[] code;
	
	/** code offset -> instruction index, or -1 when the offset holds an operand word. */
	private final int[] insnIndexAt;
	/** instruction index -> code offset of the instruction. */
	private final int[] offsets;
	/** instruction index -> code offset directly after the instruction (operands included). */
	private final int[] nexts;
	/** label index -> code offset of its LABEL instruction. */
	private final int[] labelOffsets;
	
	/** operand stack state <i>before</i> each instruction, indexed by instruction index; null when unreachable. */
	private final List<Slot>[] states;
	/** merged operand stack state at the start of each basic block, indexed by instruction index. */
	private final List<Slot>[] entries;
	/** true for instructions that start a basic block. */
	private final boolean[] blockStart;
	
	private final int insnCount;
	
	public static LzStackAnalyzer of(LzProgramBody body)
	{
		return new LzStackAnalyzer(body);
	}
	
	public LzStackAnalyzer(LzProgramBody body)
	{
		this.body = body;
		this.code = body.insnList;
		
		int count = 0, labels = 0;
		for(int i = 0, len = code.length; i < len; )
		{
			int op = code[i];
			i += 1 + LzOpcodes.EXTRA_SHIFTS[op];
			++count;
			if(op == LzOpcodes.LABEL) ++labels;
		}
		
		this.insnCount = count;
		this.insnIndexAt = new int[code.length];
		Arrays.fill(this.insnIndexAt, -1);
		this.offsets = new int[count];
		this.nexts = new int[count];
		this.labelOffsets = new int[labels];
		
		int idx = 0, labelIdx = 0;
		for(int i = 0, len = code.length; i < len; )
		{
			int op = code[i];
			
			insnIndexAt[i] = idx;
			offsets[idx] = i;
			nexts[idx] = i + 1 + LzOpcodes.EXTRA_SHIFTS[op];
			if(op == LzOpcodes.LABEL) labelOffsets[labelIdx++] = i;
			
			i = nexts[idx++];
		}
		
		this.states = newList(insnCount);
		this.entries = newList(insnCount);
		this.blockStart = new boolean[insnCount];
		
		run();
	}
	
	// --- Public API ---------------------------------------------------------------------------------
	
	/** True when the given code offset is the start of an instruction (and not one of its operand words). */
	public boolean isInstructionStart(int offset)
	{
		return offset >= 0 && offset < code.length && insnIndexAt[offset] >= 0;
	}
	
	/** Code offset directly after the instruction starting at the given offset. */
	public int nextOffset(int offset)
	{
		int k = isInstructionStart(offset) ? insnIndexAt[offset] : -1;
		return k >= 0 ? nexts[k] : offset + 1;
	}
	
	/** True when the instruction at the given offset can be reached from the start of the program. */
	public boolean isReachable(int offset)
	{
		int k = isInstructionStart(offset) ? insnIndexAt[offset] : -1;
		return k >= 0 && states[k] != null;
	}
	
	/** Operand stack state before the instruction at the given offset, bottom to top. Null when unreachable. */
	public List<ArgType> stateBefore(int offset)
	{
		int k = isInstructionStart(offset) ? insnIndexAt[offset] : -1;
		if(k < 0 || states[k] == null) return null;
		
		List<Slot> slots = states[k];
		List<ArgType> types = new ArrayList<>(slots.size());
		for(Slot s : slots)
			types.add(s.type);
		return types;
	}
	
	/** Code offset of the LABEL instruction with the given label index. */
	public int labelOffset(int labelIndex)
	{
		if(labelIndex < 0 || labelIndex >= labelOffsets.length)
			throw new LzVMException("Jump references unknown label #" + labelIndex + " (only " + labelOffsets.length + " labels exist).");
		return labelOffsets[labelIndex];
	}
	
	// --- Analysis ---------------------------------------------------------------------------------
	
	private void run()
	{
		if(insnCount == 0) return;
		
		blockStart[0] = true;
		
		for(int k = 0; k < insnCount; k++)
		{
			int off = offsets[k];
			switch(code[off])
			{
				case LzOpcodes.JUMP:
					blockStart[labelToInsn(k, code[off + 1])] = true;
					break;
				case LzOpcodes.JUMP_IF_FALSE:
				case LzOpcodes.JUMP_IF_TRUE:
					blockStart[labelToInsn(k, code[off + 1])] = true;
					if(nexts[k] < code.length) blockStart[insnIndexAt[nexts[k]]] = true; // conditional fall through
					break;
			}
		}
		
		ArrayDeque<Integer> work = new ArrayDeque<>();
		entries[0] = new ArrayList<>(); // empty operand stack on entry
		work.addLast(0);
		
		while(!work.isEmpty())
		{
			int start = work.pollFirst();
			walkBlock(start, entries[start], work);
		}
	}
	
	private void walkBlock(int start, List<Slot> entryState, Deque<Integer> work)
	{
		List<Slot> st = entryState;
		int k = start;
		
		for(; k < insnCount; k++)
		{
			if(k != start && blockStart[k]) break; // start of the next basic block
			
			int off = offsets[k];
			int op = code[off];
			
			states[k] = st;
			
			switch(op)
			{
				case LzOpcodes.RETURN:
					return; // terminates this path
				
				case LzOpcodes.JUMP:
					merge(labelToInsn(k, code[off + 1]), st, work);
					return; // unconditional jump has no fall through
				
				case LzOpcodes.JUMP_IF_FALSE:
				case LzOpcodes.JUMP_IF_TRUE:
				{
					List<Slot> after = pop(st, op, k, ArgType.DOUBLE);
					if(nexts[k] < code.length) merge(insnIndexAt[nexts[k]], after, work);
					merge(labelToInsn(k, code[off + 1]), after, work);
					return;
				}
				
				default:
					st = step(op, off, k, st);
			}
		}
		
		if(k < insnCount) merge(k, st, work); // plain fall through into the next block
	}
	
	private void merge(int target, List<Slot> incoming, Deque<Integer> work)
	{
		if(target < 0 || target >= insnCount) return;
		
		List<Slot> existing = entries[target];
		if(existing == null)
		{
			entries[target] = incoming;
			work.addLast(target);
		} else if(!sameTypes(existing, incoming))
			throw new LzVMException("Incompatible operand stack states at " + describe(target) + ": " + existing + " cannot be merged with " + incoming + ".");
	}
	
	private List<Slot> step(int op, int off, int idx, List<Slot> st)
	{
		switch(op)
		{
			case LzOpcodes.CONST:
				return push(st, ArgType.DOUBLE, idx);
			case LzOpcodes.SCONST:
				return push(st, ArgType.STRING, idx);
			case LzOpcodes.LOAD:
				return push(st, ArgType.DOUBLE, idx);
			case LzOpcodes.STORE:
				return pop(st, op, idx, ArgType.DOUBLE);
			
			case LzOpcodes.JCALL:
			case LzOpcodes.CALL:
			{
				LzCallInsn call = body.callTable[code[off + 1 + (op == LzOpcodes.JCALL ? 1 : 0)]];
				List<Slot> s = st;
				for(int j = call.argCount - 1; j >= 0; --j)
					s = pop(s, op, idx, call.argTypes[j]);
				return push(s, call.returnType, idx);
			}
			
			case LzOpcodes.ADD:
			{
				if(st.size() < 2)
					throw new LzVMStackUnderflowException(LzOpcodes.opNameIndexed(off, op) + " expected two values on the stack, but only " + st.size() + " available.");
				
				Slot right = st.get(st.size() - 1);
				Slot left = st.get(st.size() - 2);
				
				List<Slot> s = popAny(popAny(st, op, idx), op, idx);
				return push(s, (left.type == ArgType.STRING || right.type == ArgType.STRING) ? ArgType.STRING : ArgType.DOUBLE, idx);
			}
			
			case LzOpcodes.SUB:
			case LzOpcodes.MUL:
			case LzOpcodes.DIV:
			case LzOpcodes.MOD:
			case LzOpcodes.EQUALS:
			case LzOpcodes.NOT_EQUALS:
			case LzOpcodes.GREATER_THAN:
			case LzOpcodes.GREATER_EQ_THAN:
			case LzOpcodes.LESS_THAN:
			case LzOpcodes.LESS_EQ_THAN:
			case LzOpcodes.COALESCE:
			case LzOpcodes.AND:
			case LzOpcodes.OR:
			case LzOpcodes.MIN:
			case LzOpcodes.MAX:
				return push(pop(pop(st, op, idx, ArgType.DOUBLE), op, idx, ArgType.DOUBLE), ArgType.DOUBLE, idx);
			
			case LzOpcodes.NOT:
			case LzOpcodes.FSIN:
			case LzOpcodes.FCOS:
				return push(pop(st, op, idx, ArgType.DOUBLE), ArgType.DOUBLE, idx);
			
			case LzOpcodes.READ:
				return push(st, ArgType.DOUBLE, idx);
			case LzOpcodes.WRITE:
				return pop(st, op, idx, ArgType.DOUBLE);
			
			case LzOpcodes.TO_STRING:
				return push(popAny(st, op, idx), ArgType.STRING, idx);
			case LzOpcodes.POP:
				return popAny(st, op, idx);
			
			case LzOpcodes.READ_INDEXED:
				return push(pop(st, op, idx, ArgType.DOUBLE), ArgType.DOUBLE, idx);
			case LzOpcodes.WRITE_INDEXED:
				return pop(pop(st, op, idx, ArgType.DOUBLE), op, idx, ArgType.DOUBLE);
			
			case LzOpcodes.LABEL:
				return st;
		}
		
		throw new IllegalStateException("Unknown opcode: " + LzOpcodes.opNameIndexed(off, op));
	}
	
	private static boolean sameTypes(List<Slot> a, List<Slot> b)
	{
		if(a.size() != b.size()) return false;
		for(int i = 0; i < a.size(); i++)
			if(a.get(i).type != b.get(i).type) return false;
		return true;
	}
	
	private List<Slot> push(List<Slot> st, ArgType type, int idx)
	{
		List<Slot> out = new ArrayList<>(st.size() + 1);
		out.addAll(st);
		out.add(new Slot(type, idx));
		return out;
	}
	
	private List<Slot> popAny(List<Slot> st, int op, int idx)
	{
		if(st.isEmpty())
			throw new LzVMStackUnderflowException(LzOpcodes.opNameIndexed(offsets[idx], op) + " expected a value on the stack, but stack is empty.");
		
		List<Slot> out = new ArrayList<>(st.size() - 1);
		out.addAll(st.subList(0, st.size() - 1));
		return out;
	}
	
	private List<Slot> pop(List<Slot> st, int op, int idx, ArgType expect)
	{
		if(st.isEmpty())
			throw new LzVMStackUnderflowException(LzOpcodes.opNameIndexed(offsets[idx], op) + " expected " + expect.desc + " on the stack, but stack is empty.");
		
		Slot top = st.get(st.size() - 1);
		if(top.type != expect)
			throw new LzVMException(LzOpcodes.opNameIndexed(offsets[idx], op) + " expected " + expect.desc + " on the stack, but got " + top.type.desc + " (from I#" + top.from + ").");
		
		return popAny(st, op, idx);
	}
	
	private int labelToInsn(int jumpIdx, int labelIndex)
	{
		int offset = labelOffset(labelIndex);
		int k = insnIndexAt[offset];
		if(k < 0) throw new LzVMException("Label #" + labelIndex + " referenced by I#" + jumpIdx + " does not point at an instruction.");
		return k;
	}
	
	private String describe(int insnIdx)
	{
		int off = offsets[insnIdx];
		if(code[off] == LzOpcodes.LABEL) return "label #" + labelIndexOf(off);
		return "I#" + insnIdx;
	}
	
	private int labelIndexOf(int offset)
	{
		for(int i = 0; i < labelOffsets.length; i++)
			if(labelOffsets[i] == offset) return i;
		return -1;
	}
	
	@SuppressWarnings({"unchecked", "rawtypes"})
	private static <T> List<T>[] newList(int size)
	{
		return (List[]) new List[size];
	}
}
package dev.halcyon.render;

import com.mojang.blaze3d.pipeline.DepthStencilState;
import com.mojang.blaze3d.platform.CompareOp;

/** Depth settings shared by every pipeline. */
public final class Pipe {
	/** Behind the world like everything else, without hiding what comes later. */
	static final DepthStencilState TESTED = new DepthStencilState(CompareOp.LESS_THAN_OR_EQUAL, false), SOLID = new DepthStencilState(CompareOp.LESS_THAN_OR_EQUAL, true), ALWAYS = new DepthStencilState(CompareOp.ALWAYS_PASS, false);

	private Pipe() {
	}
}

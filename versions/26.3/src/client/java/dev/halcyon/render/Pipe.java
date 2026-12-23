package dev.halcyon.render;

import com.mojang.renderpearl.api.pipeline.BindGroupLayout;
import com.mojang.renderpearl.api.pipeline.CompareOp;
import com.mojang.renderpearl.api.pipeline.DepthStencilState;
import com.mojang.renderpearl.api.pipeline.RenderPipeline;
import com.mojang.renderpearl.api.pipeline.UniformType;
import net.minecraft.client.renderer.BindGroupLayouts;
import net.minecraft.client.renderer.RenderPipelines;

/** Small pieces every pipeline is put together from. */
public final class Pipe {
	/** Behind the world like everything else, without hiding what comes later. */
	static final DepthStencilState TESTED = new DepthStencilState(CompareOp.GREATER_THAN_OR_EQUAL, false), SOLID = new DepthStencilState(CompareOp.GREATER_THAN_OR_EQUAL, true), ALWAYS = new DepthStencilState(CompareOp.ALWAYS_PASS, false);

	private Pipe() {
	}

	public static BindGroupLayout samplers(String... names) {
		BindGroupLayout.Builder b = BindGroupLayout.builder();
		for (String n : names) b.withUniform(n, UniformType.COMBINED_IMAGE_SAMPLER);
		return b.build();
	}

	static BindGroupLayout uniform(String name) {
		return BindGroupLayout.builder().withUniform(name, UniformType.UNIFORM_BUFFER).build();
	}

	static RenderPipeline.Builder matrices() {
		return RenderPipeline.builder(RenderPipelines.GLOBALS_SNIPPET).withBindGroupLayout(BindGroupLayouts.PROJECTION).withBindGroupLayout(BindGroupLayouts.DYNAMIC_TRANSFORMS);
	}
}

package dev.halcyon.visual;

import com.mojang.blaze3d.platform.NativeImage;
import com.mojang.renderpearl.api.pipeline.BlendFunction;
import com.mojang.renderpearl.api.pipeline.ColorTargetState;
import com.mojang.renderpearl.api.pipeline.DepthStencilState;
import com.mojang.renderpearl.api.pipeline.PrimitiveTopology;
import dev.halcyon.render.Pipe;
import com.mojang.renderpearl.api.pipeline.RenderPipeline;
import com.mojang.renderpearl.api.pipeline.BlendFunction;
import com.mojang.renderpearl.api.pipeline.ColorTargetState;
import com.mojang.renderpearl.api.pipeline.DepthStencilState;
import com.mojang.renderpearl.api.pipeline.PrimitiveTopology;
import dev.halcyon.render.Pipe;
import com.mojang.renderpearl.api.pipeline.RenderPipeline;
import com.mojang.renderpearl.api.pipeline.BlendFunction;
import com.mojang.renderpearl.api.pipeline.ColorTargetState;
import com.mojang.renderpearl.api.pipeline.DepthStencilState;
import com.mojang.renderpearl.api.pipeline.PrimitiveTopology;
import dev.halcyon.render.Pipe;
import com.mojang.renderpearl.api.pipeline.RenderPipeline;
import com.mojang.renderpearl.api.pipeline.BlendFunction;
import com.mojang.renderpearl.api.pipeline.ColorTargetState;
import com.mojang.renderpearl.api.pipeline.DepthStencilState;
import com.mojang.renderpearl.api.pipeline.PrimitiveTopology;
import dev.halcyon.render.Pipe;
import com.mojang.renderpearl.api.pipeline.RenderPipeline;
import com.mojang.blaze3d.vertex.DefaultVertexFormat;
import dev.halcyon.core.Category;
import dev.halcyon.core.Module;
import dev.halcyon.core.Modules;
import dev.halcyon.core.Setting;
import java.util.HashMap;
import java.util.Map;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.RenderPipelines;
import net.minecraft.client.renderer.entity.state.AvatarRenderState;
import net.minecraft.client.renderer.rendertype.LayeringTransform;
import net.minecraft.client.renderer.rendertype.RenderSetup;
import net.minecraft.client.renderer.rendertype.RenderType;
import net.minecraft.client.renderer.texture.DynamicTexture;
import net.minecraft.resources.Identifier;

/** Worn armour made of something else entirely. */
public final class ArmorShader extends Module {
	private static final Minecraft mc = Minecraft.getInstance();
	private static final String[] LOOKS = {"CHROME", "PLASMA", "VOID", "PRISM", "INFERNO", "NEBULA", "SHIELD"};
	private static final RenderPipeline[] PIPELINES = new RenderPipeline[LOOKS.length];
	private static final Identifier COLOURS = Identifier.fromNamespaceAndPath("halcyon", "armor_colours");
	private static final Map<String, RenderType> TYPES = new HashMap<>();
	private static ArmorShader self;
	private static DynamicTexture colours;
	private static int first, second;
	private final Setting.Choice look = choice("Material", "", 1, "Liquid chrome", "Plasma", "Void", "Prism glass", "Inferno", "Nebula", "Energy shield");
	private final Setting.Tint tint = tint("Colours", "", 2);
	private final Setting.Choice who = choice("On", "", 0, "Everyone", "Only me", "Only others");

	static {
		for (int i = 0; i < LOOKS.length; i++) {
			PIPELINES[i] = RenderPipelines.register(RenderPipeline.builder(RenderPipelines.MATRICES_FOG_LIGHT_DIR_SNIPPET, RenderPipelines.GLOBALS_SNIPPET)
				.withLocation(Identifier.fromNamespaceAndPath("halcyon", "pipeline/armor_" + LOOKS[i].toLowerCase()))
				.withVertexShader(Identifier.fromNamespaceAndPath("halcyon", "core/wear"))
				.withFragmentShader(Identifier.fromNamespaceAndPath("halcyon", "core/armor"))
				.withShaderDefine(LOOKS[i])
				.withBindGroupLayout(Pipe.samplers("Sampler0", "Sampler1", "Sampler2"))
				.withVertexBinding(0, DefaultVertexFormat.ENTITY)
				.withPrimitiveTopology(PrimitiveTopology.QUADS)
				.withDepthStencilState(DepthStencilState.DEFAULT)
				.withColorTargetState(new ColorTargetState(BlendFunction.TRANSLUCENT))
				.withCull(false)
				.build());
		}
	}

	private ArmorShader() {
		super("Armour Shader", "Liquid chrome, plasma, void, prism glass, fire, nebula or an energy shield on worn armour", Category.VISUALS, false);
	}

	static void register() {
		self = Modules.add(new ArmorShader());
	}

	/** Two pixels of colour, rewritten when they change. */
	private static void paint(int a, int b) {
		if (colours != null && a == first && b == second) return;
		if (colours == null) {
			colours = new DynamicTexture(() -> "Veyra armour colours", new NativeImage(2, 1, false));
			mc.getTextureManager().register(COLOURS, colours);
		}
		first = a;
		second = b;
		colours.getPixels().setPixel(0, 0, 0xFF000000 | a);
		colours.getPixels().setPixel(1, 0, 0xFF000000 | b);
		colours.upload();
	}

	/** What a piece of armour is drawn with; the game's own way when this is off. */
	public static RenderType swap(RenderType vanilla, Identifier texture, Object wearer) {
		if (self == null || !self.enabled()) return vanilla;
		boolean me = wearer instanceof AvatarRenderState s && mc.player != null && s.id == mc.player.getId();
		if (self.who.index == 1 && !me || self.who.index == 2 && me) return vanilla;
		paint(self.tint.a(), self.tint.b());
		int i = self.look.index;
		return TYPES.computeIfAbsent(i + texture.toString(), k -> RenderType.create("halcyon_armor_" + LOOKS[i].toLowerCase(), RenderSetup.builder(PIPELINES[i])
			.withTexture("Sampler0", texture).withTexture("Sampler1", COLOURS).useLightmap().setLayeringTransform(LayeringTransform.VIEW_OFFSET_Z_LAYERING).setOutline(RenderSetup.OutlineProperty.AFFECTS_OUTLINE).createRenderSetup()));
	}
}

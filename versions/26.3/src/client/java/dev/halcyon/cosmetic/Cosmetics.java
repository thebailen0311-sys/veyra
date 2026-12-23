package dev.halcyon.cosmetic;

import com.mojang.renderpearl.api.pipeline.BlendFunction;
import com.mojang.renderpearl.api.pipeline.ColorTargetState;
import com.mojang.renderpearl.api.pipeline.DepthStencilState;
import com.mojang.renderpearl.api.pipeline.PrimitiveTopology;
import dev.halcyon.render.Pipe;
import com.mojang.renderpearl.api.pipeline.RenderPipeline;
import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.renderpearl.api.textures.FilterMode;
import com.mojang.blaze3d.vertex.DefaultVertexFormat;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.renderpearl.api.vertex.VertexFormat;
import dev.halcyon.core.Category;
import dev.halcyon.core.Module;
import dev.halcyon.core.Modules;
import dev.halcyon.core.Setting;
import java.util.function.Consumer;
import net.fabricmc.fabric.api.client.rendering.v1.LivingEntityRenderLayerRegistrationCallback;
import net.minecraft.client.Minecraft;
import net.minecraft.client.model.player.PlayerModel;
import net.minecraft.client.renderer.RenderPipelines;
import net.minecraft.client.renderer.SubmitNodeCollector;
import net.minecraft.client.renderer.entity.RenderLayerParent;
import net.minecraft.client.renderer.entity.layers.RenderLayer;
import net.minecraft.client.renderer.entity.player.AvatarRenderer;
import net.minecraft.client.renderer.entity.state.AvatarRenderState;
import net.minecraft.client.renderer.rendertype.RenderSetup;
import net.minecraft.client.renderer.rendertype.RenderType;
import net.minecraft.resources.Identifier;
import net.minecraft.util.Mth;

/** Things you wear, sculpted from curves and lit by their own shader. Only you see them. */
public final class Cosmetics {
	private static final Minecraft mc = Minecraft.getInstance();
	static Wings wings;
	private static Headwear head;
	private static Tail tail;
	private static Walk walk;

	private Cosmetics() {
	}

	public static void register() {
		wings = Modules.add(new Wings());
		head = Modules.add(new Headwear());
		tail = Modules.add(new Tail());
		walk = Modules.add(new Walk());
		Person.register();
		Emotes.register();
		Glows.register();
	}

	static final class Wings extends Module {
		final Setting.Choice style = choice("Style", "", 0, "Demon", "Membrane", "Feathered");
		final Setting.Range size = range("Size", "", 1, 0.6, 1.5, 0.05, "×");
		final Setting.Range pace = range("Flap speed", "", 1, 0.3, 2, 0.1, "×");
		final Setting.Range spread = range("Spread at rest", "", 45, 0, 100, 5, "%");

		Wings() {
			super("Wings", "Demon, membrane or feathered wings that fold and beat", Category.COSMETICS, false);
		}
	}

	static final class Headwear extends Module {
		final Setting.Choice style = choice("Style", "", 0, "Demon horns", "Ram horns", "Royal crown");
		final Setting.Range size = range("Size", "", 1, 0.7, 1.4, 0.05, "×");

		Headwear() {
			super("Headwear", "Horns or a crown", Category.COSMETICS, false);
		}
	}

	static final class Tail extends Module {
		final Setting.Range sway = range("Sway", "", 1, 0, 2, 0.1, "×");

		Tail() {
			super("Demon Tail", "A tail that swings with your steps", Category.COSMETICS, false);
		}
	}

	static final class Walk extends Module {
		final Setting.Choice style = choice("Style", "", 0, "Zombie", "Ninja run", "Robot", "Cartoon", "Hover", "Natural");

		Walk() {
			super("Walk Style", "Zombie arms, ninja run, robot and more", Category.COSMETICS, false);
		}
	}

	private static boolean mine(AvatarRenderState s) {
		return mc.player != null && s.id == mc.player.getId();
	}

	/** Runs before the first player renderer is made. */
	public static void layers() {
		LivingEntityRenderLayerRegistrationCallback.EVENT.register((type, renderer, helper, context) -> {
			if (renderer instanceof AvatarRenderer<?> avatar) helper.register(new Layer(avatar));
		});
	}

	/** One lit surface: our own shader, with bumps, highlights and light shining through thin skin. */
	private static RenderType material(String look, String texture) {
		return type(pipeline(look, texture), "halcyon_wear_" + texture, Identifier.fromNamespaceAndPath("halcyon", "textures/cosmetic/" + texture + ".png"));
	}

	private static RenderPipeline pipeline(String look, String texture) {
		return RenderPipelines.register(RenderPipeline.builder(RenderPipelines.MATRICES_FOG_LIGHT_DIR_SNIPPET)
			.withBindGroupLayout(Pipe.samplers("Sampler0", "Sampler2"))
			.withVertexBinding(0, DefaultVertexFormat.ENTITY)
			.withPrimitiveTopology(PrimitiveTopology.QUADS)
			.withDepthStencilState(DepthStencilState.DEFAULT)
			.withColorTargetState(new ColorTargetState(BlendFunction.TRANSLUCENT))
			.withLocation(Identifier.fromNamespaceAndPath("halcyon", "pipeline/wear_" + texture))
			.withVertexShader(Identifier.fromNamespaceAndPath("halcyon", "core/wear"))
			.withFragmentShader(Identifier.fromNamespaceAndPath("halcyon", "core/wear"))
			.withShaderDefine(look)
			.withCull(false)
			.build());
	}

	private static final RenderPipeline PERSON = pipeline("PERSON", "person");

	static RenderType person(Identifier picture) {
		return type(PERSON, "halcyon_" + picture.getPath(), picture);
	}

	private static RenderType type(RenderPipeline pipeline, String name, Identifier id) {
		return RenderType.create(name, RenderSetup.builder(pipeline)
			.withTexture("Sampler0", id, () -> RenderSystem.getSamplerCache().getRepeat(FilterMode.LINEAR)).useLightmap().createRenderSetup());
	}

	private static final RenderType DEMON = material("SKIN", "demon_skin"), LEATHER = material("SKIN", "leather_skin"), FEATHER = material("FEATHER", "feather"),
		HORN = material("HORN", "horn"), GOLD = material("GOLD", "gold"), GEM = material("GEM", "gem");

	private static final class Layer extends RenderLayer<AvatarRenderState, PlayerModel> {
		private float open = 0.5F, last, beat, power, flapAt = 60, tailBeat;

		Layer(RenderLayerParent<AvatarRenderState, PlayerModel> parent) {
			super(parent);
		}

		private static void put(PoseStack pose, SubmitNodeCollector out, RenderType type, int light, Consumer<Sculpt> shape) {
			out.submitCustomGeometry(pose, type, (at, vertices) -> shape.accept(new Sculpt(at, vertices, light)));
		}

		@Override
		public void submit(PoseStack pose, SubmitNodeCollector out, int light, AvatarRenderState s, float yaw, float pitch) {
			if (!mine(s) || s.isInvisible) return;
			boolean person = Person.on();
			if (person) Person.submit(getParentModel(), pose, out, light, s);
			float time = s.ageInTicks, move = Math.min(1, s.walkAnimationSpeed);
			if (wings.enabled() && !s.isFallFlying) {
				float dt = Mth.clamp(time - last, 0, 3);
				last = time;
				boolean air = !mc.player.onGround() && !mc.player.isInWater(), run = mc.player.isSprinting();
				// Standing still they rest, breathe, and every few seconds stretch and beat once or twice.
				if (time > flapAt + 34 || time < flapAt - 200) flapAt = time + 70 + (float) Math.random() * 110;
				boolean stretch = time > flapAt;
				float want = air ? 0.68F : stretch ? 0.52F : run ? 0.30F : 0.13F + move * 0.08F;
				power += (want - power) * (1 - (float) Math.exp(-0.25F * dt));
				beat += dt * wings.pace.f() * (air ? 0.46F : stretch ? 0.38F : run ? 0.30F : 0.10F);
				open += ((air || stretch ? 1 : Math.max(0.05F, wings.spread.f() / 100 - move * 0.2F)) - open) * (1 - (float) Math.exp(-0.2F * dt));
				Parts.WingPose at = new Parts.WingPose(open, beat, power, time);
				pose.pushPose();
				getParentModel().root().translateAndRotate(pose);
				if (person) Person.back(getParentModel(), s, pose);
				else getParentModel().body.translateAndRotate(pose);
				pose.translate(0, 0.17F, s.chestEquipment.isEmpty() ? 0.12F : 0.17F);
				float k = wings.size.f() * 0.86F;
				pose.scale(k, k, k);
				int style = wings.style.index;
				if (style == 2) {
					put(pose, out, FEATHER, light, b -> {
						Parts.feathers(b, at, 1);
						Parts.feathers(b, at, -1);
					});
				} else {
					put(pose, out, style == 0 ? DEMON : LEATHER, light, b -> {
						for (int side = -1; side <= 1; side += 2) {
							b.color = -1;
							Parts.wingSkin(b, at, side);
							b.color = style == 0 ? 0xFF8C7C7A : 0xFFB4A89C;
							Parts.wingBones(b, at, side);
						}
					});
					put(pose, out, HORN, light, b -> {
						Parts.wingClaws(b, at, 1);
						Parts.wingClaws(b, at, -1);
					});
				}
				pose.popPose();
			}
			if (head.enabled()) {
				pose.pushPose();
				getParentModel().root().translateAndRotate(pose);
				if (person) Person.head(getParentModel(), s, pose);
				else getParentModel().head.translateAndRotate(pose);
				float k = head.size.f();
				pose.translate(0, -0.5F, 0);
				pose.scale(k, k, k);
				if (head.style.index == 2) {
					put(pose, out, GOLD, light, b -> b.keep("crown", Parts::crown));
					put(pose, out, GEM, light, b -> b.keep("gems", Parts::gems));
				} else {
					boolean ram = head.style.index == 1;
					put(pose, out, HORN, light, b -> b.keep(ram ? "ram" : "horns", g -> Parts.horns(g, ram)));
				}
				pose.popPose();
			}
			if (tail.enabled()) {
				float step = s.walkAnimationPos * 0.6662F, sway = tail.sway.f();
				pose.pushPose();
				getParentModel().root().translateAndRotate(pose);
				if (person) Person.back(getParentModel(), s, pose);
				else getParentModel().body.translateAndRotate(pose);
				pose.translate(0, 0.66F, 0.10F);
				put(pose, out, DEMON, light, b -> Parts.tail(b, time, step, move, sway));
				pose.popPose();
			}
		}
	}

	/** The chosen walk, or -1. */
	static int walkStyle() {
		return walk != null && walk.enabled() ? walk.style.index : -1;
	}
}

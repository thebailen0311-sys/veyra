package dev.halcyon.cosmetic;

import dev.halcyon.Halcyon;
import java.io.ByteArrayInputStream;
import java.io.IOException;
import java.nio.ByteBuffer;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Locale;
import java.util.concurrent.CompletableFuture;
import javax.sound.sampled.AudioFormat;
import javax.sound.sampled.AudioSystem;
import javax.sound.sampled.UnsupportedAudioFileException;
import net.fabricmc.loader.api.FabricLoader;
import net.minecraft.client.Minecraft;
import net.minecraft.client.resources.sounds.AbstractTickableSoundInstance;
import net.minecraft.client.resources.sounds.SoundInstance;
import net.minecraft.client.sounds.AudioStream;
import net.minecraft.client.sounds.JOrbisAudioStream;
import net.minecraft.client.sounds.LoopingAudioStream;
import net.minecraft.client.sounds.SoundBufferLibrary;
import net.minecraft.resources.Identifier;
import net.minecraft.sounds.SoundEvent;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.entity.Entity;
import org.lwjgl.BufferUtils;

/** The music of one emote. It follows whoever dances and ends with the dance. */
final class EmoteMusic extends AbstractTickableSoundInstance {
	private final int dancer;
	private final Emotes.Playing playing;
	private final Path own;
	private int fading;
	private static EmoteMusic last;

	/** 0 nothing, 1 ours, 2 the user's file. For the tests. */
	static int heard() {
		return last == null || !Minecraft.getInstance().getSoundManager().isActive(last) ? 0 : last.own == null ? 1 : 2;
	}

	private EmoteMusic(int dancer, Emotes.Playing playing, Path own) {
		super(SoundEvent.createVariableRangeEvent(Identifier.fromNamespaceAndPath("halcyon", own == null ? "emote." + playing.emote().file() : "emote.own")), SoundSource.PLAYERS, SoundInstance.createUnseededRandom());
		this.dancer = dancer;
		this.playing = playing;
		this.own = own;
		looping = true;
		delay = 0;
		volume = Emotes.volume(dancer);
		follow();
	}

	static Path folder() {
		return FabricLoader.getInstance().getConfigDir().resolve("glasune-emotes");
	}

	/** A file of the user's with the name of the emote, from the second on with its number; or null. */
	static Path own(Emotes.Emote e, int take) {
		for (String end : new String[] {".ogg", ".wav"}) {
			Path p = folder().resolve(e.file() + (take == 0 ? "" : "_" + (take + 1)) + end);
			if (Files.isRegularFile(p)) return p;
		}
		return null;
	}

	static void start(int dancer, Emotes.Playing playing) {
		if (Emotes.volume(dancer) > 0) Minecraft.getInstance().getSoundManager().play(last = new EmoteMusic(dancer, playing, file(dancer, playing)));
	}

	/** Your own file for yourself; for others the one they dance to, if it is here. */
	private static Path file(int dancer, Emotes.Playing p) {
		Minecraft mc = Minecraft.getInstance();
		if (mc.player == null || dancer == mc.player.getId()) return own(p.emote(), p.take());
		Entity who = mc.level.getEntity(dancer);
		return who == null ? null : dev.halcyon.misc.Social.sound(who.getUUID(), p.emote().ordinal() + Emotes.TAKE * p.take());
	}

	private void follow() {
		Minecraft mc = Minecraft.getInstance();
		Entity e = mc.level == null ? null : mc.level.getEntity(dancer);
		if (e == null) return;
		// Your own is always equally loud, wherever the camera is.
		relative = e == mc.player;
		attenuation = relative ? Attenuation.NONE : Attenuation.LINEAR;
		x = relative ? 0 : e.getX();
		y = relative ? 0 : e.getY() + 1;
		z = relative ? 0 : e.getZ();
	}

	@Override
	public void tick() {
		follow();
		if (own == null && Emotes.of(dancer) == playing && file(dancer, playing) != null) {
			// Their sound has just arrived.
			stop();
			start(dancer, playing);
			return;
		}
		float want = Emotes.of(dancer) == playing ? Emotes.volume(dancer) : 0;
		if (want > 0) {
			volume = want;
			fading = 0;
		} else if (++fading > 4) stop();
		else volume *= 0.5F;
	}

	// Fabric's hook: the user's file instead of the one in the jar.
	@Override
	public CompletableFuture<AudioStream> getAudioStream(SoundBufferLibrary library, Identifier id, boolean repeat) {
		if (own == null) return library.getStream(id, repeat);
		return CompletableFuture.supplyAsync(() -> {
			try {
				byte[] all = Files.readAllBytes(own);
				return own.toString().toLowerCase(Locale.ROOT).endsWith(".wav") ? new Wave(all) : new LoopingAudioStream(JOrbisAudioStream::new, new ByteArrayInputStream(all));
			} catch (IOException | UnsupportedAudioFileException | IllegalArgumentException e) {
				Halcyon.LOG.warn("Could not play {}: {}", own, e.toString());
				return library.getStream(Identifier.fromNamespaceAndPath("halcyon", "sounds/emote/" + playing.emote().file() + ".ogg"), repeat).join();
			}
		});
	}

	/** A wav file, over and over. */
	private static final class Wave implements AudioStream {
		private final AudioFormat format;
		private final byte[] data;
		private int at;

		Wave(byte[] file) throws IOException, UnsupportedAudioFileException {
			try (var in = AudioSystem.getAudioInputStream(new ByteArrayInputStream(file))) {
				AudioFormat f = in.getFormat();
				format = new AudioFormat(f.getSampleRate(), 16, Math.min(2, f.getChannels()), true, false);
				try (var pcm = AudioSystem.getAudioInputStream(format, in)) {
					data = pcm.readAllBytes();
				}
			}
			if (data.length < format.getFrameSize()) throw new IOException("empty");
		}

		@Override
		public AudioFormat getFormat() {
			return format;
		}

		@Override
		public ByteBuffer read(int size) {
			size -= size % format.getFrameSize();
			int whole = data.length - data.length % format.getFrameSize();
			ByteBuffer out = BufferUtils.createByteBuffer(size);
			while (out.hasRemaining()) {
				int n = Math.min(out.remaining(), whole - at);
				out.put(data, at, n);
				at = (at + n) % whole;
			}
			return out.flip();
		}

		@Override
		public void close() {
		}
	}
}

package dev.halcyon.misc;

import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.Identifier;

/** What the client and the GlasuneFriends plugin tell each other. The channel keeps its first name, so older clients and servers still understand it. */
public record Packet(byte[] data) implements CustomPacketPayload {
	public static final Type<Packet> TYPE = new Type<>(Identifier.fromNamespaceAndPath("veyra", "link"));
	static final StreamCodec<RegistryFriendlyByteBuf, Packet> CODEC = StreamCodec.of((buf, p) -> buf.writeBytes(p.data), buf -> {
		byte[] all = new byte[buf.readableBytes()];
		buf.readBytes(all);
		return new Packet(all);
	});

	@Override
	public Type<Packet> type() {
		return TYPE;
	}
}

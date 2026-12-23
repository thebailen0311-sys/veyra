package dev.halcyon.bot;

import io.netty.channel.ChannelFutureListener;
import java.net.InetSocketAddress;
import java.net.SocketAddress;
import net.minecraft.network.Connection;
import net.minecraft.network.DisconnectionDetails;
import net.minecraft.network.PacketListener;
import net.minecraft.network.ProtocolInfo;
import net.minecraft.network.protocol.Packet;
import net.minecraft.network.protocol.PacketFlow;
import net.minecraft.network.protocol.game.ClientboundSetEntityMotionPacket;

/** The bot's end of the line. Nobody listens, except for knockback, which a real client would apply to itself. */
final class FakeConnection extends Connection {
	private BotPlayer bot;

	FakeConnection() {
		super(PacketFlow.SERVERBOUND);
	}

	void attach(BotPlayer bot) {
		this.bot = bot;
	}

	@Override
	public void send(Packet<?> packet, ChannelFutureListener listener, boolean flush) {
		if (bot != null && packet instanceof ClientboundSetEntityMotionPacket motion && motion.getId() == bot.getId()) {
			bot.receiveMotion(motion.getMovement());
		}
	}

	@Override
	public <T extends PacketListener> void setupInboundProtocol(ProtocolInfo<T> protocol, T listener) {
	}

	@Override
	public void setupOutboundProtocol(ProtocolInfo<?> protocol) {
	}

	@Override
	public boolean isConnected() {
		return true;
	}

	@Override
	public boolean isMemoryConnection() {
		return true;
	}

	@Override
	public SocketAddress getRemoteAddress() {
		return InetSocketAddress.createUnresolved("sparring-bot", 0);
	}

	@Override
	public String getLoggableAddress(boolean logIps) {
		return "sparring bot";
	}

	@Override
	public void tick() {
	}

	@Override
	public void flushChannel() {
	}

	@Override
	public void setReadOnly() {
	}

	@Override
	public void disconnect(DisconnectionDetails details) {
		SparManager.requestStop();
	}

	@Override
	public void handleDisconnection() {
	}
}

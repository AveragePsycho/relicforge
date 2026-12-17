package com.jams.relicforge.gametest;

import com.mojang.authlib.GameProfile;
import io.netty.channel.ChannelHandlerContext;
import io.netty.channel.ChannelOutboundHandlerAdapter;
import io.netty.channel.ChannelPromise;
import io.netty.channel.embedded.EmbeddedChannel;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.network.Connection;
import net.minecraft.network.ConnectionProtocol;
import net.minecraft.network.protocol.PacketFlow;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;

import java.util.UUID;

/**
 * A creative mock player in the test level, as {@link GameTestHelper#makeMockServerPlayerInLevel} means it. In 1.20.1
 * that one gives its Connection no channel, and Forge's placeNewPlayer reads the channel's pipeline, so it throws
 * (later vanilla puts the Connection on an EmbeddedChannel; this does the same). Packets sent to it are dropped,
 * keep-alives answered.
 * Take it away with {@code level.getServer().getPlayerList().remove(p)}.
 */
public final class MockPlayers {
    private MockPlayers() {}

    public static ServerPlayer inLevel(GameTestHelper t) {
        ServerLevel level = t.getLevel();
        ServerPlayer p = new ServerPlayer(level.getServer(), level, new GameProfile(UUID.randomUUID(), "test-mock-player")) {
            @Override
            public boolean isSpectator() {
                return false;
            }

            @Override
            public boolean isCreative() {
                return true;
            }
        };
        Connection c = new Connection(PacketFlow.SERVERBOUND);
        EmbeddedChannel ch = new EmbeddedChannel(c);
        ch.pipeline().addFirst(new ChannelOutboundHandlerAdapter() {
            @Override
            public void write(ChannelHandlerContext ctx, Object msg, ChannelPromise promise) {
                // Keep-alives are answered (the server drops a player that leaves one 15 s); the rest nobody reads,
                // so it is dropped rather than every chunk packet kept.
                if (msg instanceof net.minecraft.network.protocol.game.ClientboundKeepAlivePacket k && p.connection != null)
                    p.connection.handleKeepAlive(new net.minecraft.network.protocol.game.ServerboundKeepAlivePacket(k.getId()));
                promise.setSuccess();
            }
        });
        ch.attr(Connection.ATTRIBUTE_PROTOCOL).set(ConnectionProtocol.PLAY);
        level.getServer().getPlayerList().placeNewPlayer(c, p);
        return p;
    }
}

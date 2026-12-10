package dev.phonecall.client;

import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.Identifier;

/** Сырые байты на канале phonecall:video (формат описан в плагине PhoneCallVideo). */
record VideoPacket(byte[] data) implements CustomPacketPayload {
    static final CustomPacketPayload.Type<VideoPacket> TYPE =
            new CustomPacketPayload.Type<>(Identifier.fromNamespaceAndPath("phonecall", "video"));

    static final StreamCodec<FriendlyByteBuf, VideoPacket> CODEC = StreamCodec.of(
            (buf, p) -> buf.writeBytes(p.data()),
            buf -> {
                byte[] d = new byte[buf.readableBytes()];
                buf.readBytes(d);
                return new VideoPacket(d);
            });

    @Override
    public CustomPacketPayload.Type<? extends CustomPacketPayload> type() {
        return TYPE;
    }
}

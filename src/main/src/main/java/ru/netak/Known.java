package ru.netak;

import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.ResourceLocation;

/** Предметы, которые игроки уже держали в руках (по строке на предмет). */
public record Known(String items) implements CustomPacketPayload {
    public static final Type<Known> TYPE = new Type<>(ResourceLocation.fromNamespaceAndPath("netak", "known"));
    public static final StreamCodec<RegistryFriendlyByteBuf, Known> CODEC = StreamCodec.of(
        (buf, k) -> buf.writeUtf(k.items, 1 << 20),
        buf -> new Known(buf.readUtf(1 << 20)));

    @Override
    public Type<? extends CustomPacketPayload> type() { return TYPE; }
}

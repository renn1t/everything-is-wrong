package ru.netak;

import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.ResourceLocation;

/** Книга открытий. Строки вида: ключ \t номер эффекта \t кто нашёл. fresh = есть новое открытие. */
public record Book(String lines, boolean fresh) implements CustomPacketPayload {
    public static final Type<Book> TYPE = new Type<>(ResourceLocation.fromNamespaceAndPath("netak", "book"));
    public static final StreamCodec<RegistryFriendlyByteBuf, Book> CODEC = StreamCodec.of(
        (buf, b) -> { buf.writeUtf(b.lines, 1 << 20); buf.writeBoolean(b.fresh); },
        buf -> new Book(buf.readUtf(1 << 20), buf.readBoolean()));

    @Override
    public Type<? extends CustomPacketPayload> type() { return TYPE; }
}

package com.framebound.network;

import com.framebound.FrameboundMod;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.ResourceLocation;

public record ReturnStatusPayload(boolean hasReturnAnchor, String originSummary) implements CustomPacketPayload {
    public static final Type<ReturnStatusPayload> TYPE =
            new Type<>(ResourceLocation.fromNamespaceAndPath(FrameboundMod.MOD_ID, "return_status"));

    public static final StreamCodec<RegistryFriendlyByteBuf, ReturnStatusPayload> STREAM_CODEC = StreamCodec.composite(
            ByteBufCodecs.BOOL, ReturnStatusPayload::hasReturnAnchor,
            ByteBufCodecs.STRING_UTF8, ReturnStatusPayload::originSummary,
            ReturnStatusPayload::new
    );

    @Override
    public Type<? extends CustomPacketPayload> type() {
        return TYPE;
    }
}

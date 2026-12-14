package com.framebound;

import net.minecraft.core.BlockPos;
import net.minecraft.world.InteractionHand;

public final class ClientBridge {
    public interface Handler {
        default void wall(com.framebound.entity.PhotoFrameEntity frame) {}
        default void raise(InteractionHand hand, PhotoMetadata photo) {}
        default void lower() {}
        default void home() {}
        void openAlbum(InteractionHand hand);

        void openSinglePhoto(InteractionHand hand);

        void openStandAlbum(BlockPos pos);

        void onCameraRightClick(InteractionHand hand);
    }

    private static volatile Handler handler = new Handler() {
        @Override
        public void openAlbum(InteractionHand hand) {
        }

        @Override
        public void openSinglePhoto(InteractionHand hand) {
        }

        @Override
        public void openStandAlbum(BlockPos pos) {
        }

        @Override
        public void onCameraRightClick(InteractionHand hand) {
        }
    };

    private ClientBridge() {
    }

    public static void setHandler(Handler clientHandler) {
        handler = clientHandler;
    }

    public static Handler get() {
        return handler;
    }
}

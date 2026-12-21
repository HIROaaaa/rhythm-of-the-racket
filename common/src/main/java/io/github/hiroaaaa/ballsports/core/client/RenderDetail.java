package io.github.hiroaaaa.ballsports.core.client;

import net.minecraft.client.MinecraftClient;
import net.minecraft.util.math.BlockPos;

public final class RenderDetail {
    private RenderDetail() {}

    public static boolean distant(BlockPos pos) {
        return MinecraftClient.getInstance().gameRenderer.getCamera().getPos().squaredDistanceTo(
                pos.getX() + 0.5, pos.getY() + 0.5, pos.getZ() + 0.5) > 28 * 28;
    }
}

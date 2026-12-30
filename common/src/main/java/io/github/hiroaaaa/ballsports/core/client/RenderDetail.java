package io.github.hiroaaaa.ballsports.core.client;

import net.minecraft.client.MinecraftClient;
import net.minecraft.util.math.BlockPos;

public final class RenderDetail {
    private RenderDetail() {}

    public static boolean distant(BlockPos pos) {
        return !TableRenderCulling.shouldRenderDetail(pos, TableRenderCulling.TableKind.BILLIARDS, false);
    }
}

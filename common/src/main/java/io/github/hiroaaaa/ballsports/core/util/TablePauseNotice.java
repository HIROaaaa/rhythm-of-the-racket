package io.github.hiroaaaa.ballsports.core.util;

import net.minecraft.server.network.ServerPlayerEntity;
import net.minecraft.text.Text;

public final class TablePauseNotice {
    private TablePauseNotice() {}

    public static void show(ServerPlayerEntity player, TablePause pause) {
        if (player != null && !player.isDisconnected()) {
            player.sendMessage(pause.paused()
                    ? Text.translatable("table.ballsports.paused", pause.waiting()).append("  ")
                            .append(Text.translatable("table.ballsports.pause_hint"))
                    : Text.empty(), true);
        }
    }
}

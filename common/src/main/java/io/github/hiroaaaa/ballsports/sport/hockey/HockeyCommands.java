package io.github.hiroaaaa.ballsports.sport.hockey;

import com.mojang.brigadier.CommandDispatcher;
import io.github.hiroaaaa.ballsports.core.platform.BallSportsServices;
import io.github.hiroaaaa.ballsports.core.util.LoadedArea;
import io.github.hiroaaaa.ballsports.sport.hockey.core.HockeyRinkSpec;
import io.github.hiroaaaa.ballsports.sport.hockey.entity.HockeyPuckEntity;
import net.minecraft.server.command.CommandManager;
import net.minecraft.server.command.ServerCommandSource;
import net.minecraft.server.world.ServerWorld;
import net.minecraft.text.Text;
import net.minecraft.util.Formatting;
import net.minecraft.util.math.Box;
import net.minecraft.util.math.Vec3d;

import java.util.List;
import java.util.Locale;

/** Lightweight /hockey diagnostic & testing command (spawn / reset / clear / status). */
final class HockeyCommands {
    private HockeyCommands() {
    }

    static void register() {
        BallSportsServices.PLATFORM.registerServerCommand(HockeyCommands::registerToDispatcher);
    }

    private static void registerToDispatcher(CommandDispatcher<ServerCommandSource> dispatcher) {
        dispatcher.register(CommandManager.literal("hockey")
                .then(CommandManager.literal("spawn")
                        .requires(src -> src.hasPermissionLevel(2))
                        .executes(ctx -> spawnPuck(ctx.getSource())))
                .then(CommandManager.literal("reset")
                        .requires(src -> src.hasPermissionLevel(2))
                        .executes(ctx -> resetPucks(ctx.getSource())))
                .then(CommandManager.literal("clear")
                        .requires(src -> src.hasPermissionLevel(2))
                        .executes(ctx -> clearPucks(ctx.getSource())))
                .then(CommandManager.literal("stamina")
                        .requires(src -> src.hasPermissionLevel(2))
                        .then(CommandManager.literal("on")
                                .executes(ctx -> setStamina(ctx.getSource(), true)))
                        .then(CommandManager.literal("off")
                                .executes(ctx -> setStamina(ctx.getSource(), false))))
                .then(CommandManager.literal("status")
                        .executes(ctx -> status(ctx.getSource()))));
    }

    private static int setStamina(ServerCommandSource src, boolean on) {
        Hockey.setStaminaLimited(src.getServer(), on);
        src.sendFeedback(() -> Text.translatable(on
                ? "message.ballsports.hockey.stamina_on"
                : "message.ballsports.hockey.stamina_off").formatted(on ? Formatting.AQUA : Formatting.GRAY), true);
        return 1;
    }

    private static int spawnPuck(ServerCommandSource src) {
        ServerWorld sw = src.getWorld();
        Vec3d pos = src.getPosition();
        HockeyRinkSpec rink = Hockey.findNearestRink(sw, pos);
        HockeyPuckEntity puck = new HockeyPuckEntity(Hockey.PUCK_ENTITY, sw);
        puck.setItemBacked(false);
        if (rink != null) {
            puck.bindRink(rink);
            puck.placeAtLocal(0.0, rink.puckCenterY, 0.0);
        } else {
            puck.setPosition(pos.x, pos.y + 0.05, pos.z);
            puck.syncSimFromEntityPos();
            src.sendFeedback(() -> Text.translatable("message.ballsports.hockey.no_rink_nearby")
                    .formatted(Formatting.YELLOW), false);
        }
        sw.spawnEntity(puck);
        src.sendFeedback(() -> Text.translatable("message.ballsports.hockey.puck_spawned")
                .formatted(Formatting.GREEN), false);
        return 1;
    }

    private static int resetPucks(ServerCommandSource src) {
        ServerWorld sw = src.getWorld();
        List<HockeyPuckEntity> pucks = LoadedArea.entities(sw, HockeyPuckEntity.class,
                Box.of(src.getPosition(), 128.0, 32.0, 128.0), p -> p != null && p.isAlive());
        if (pucks.isEmpty()) {
            src.sendFeedback(() -> Text.translatable("message.ballsports.hockey.no_puck_nearby")
                    .formatted(Formatting.GRAY), false);
            return 0;
        }
        for (int i = 0; i < pucks.size(); i++) {
            pucks.get(i).resetToCenter();
        }
        src.sendFeedback(() -> Text.translatable("message.ballsports.hockey.puck_reset")
                .formatted(Formatting.GREEN), false);
        return 1;
    }

    private static int clearPucks(ServerCommandSource src) {
        ServerWorld sw = src.getWorld();
        List<HockeyPuckEntity> pucks = LoadedArea.entities(sw, HockeyPuckEntity.class,
                Box.of(src.getPosition(), 128.0, 32.0, 128.0), p -> p != null && p.isAlive());
        for (int i = 0; i < pucks.size(); i++) {
            pucks.get(i).discard();
        }
        final int count = pucks.size();
        src.sendFeedback(() -> Text.translatable("message.ballsports.hockey.puck_cleared", count)
                .formatted(Formatting.AQUA), false);
        return 1;
    }

    private static int status(ServerCommandSource src) {
        ServerWorld sw = src.getWorld();
        List<HockeyPuckEntity> pucks = LoadedArea.entities(sw, HockeyPuckEntity.class,
                Box.of(src.getPosition(), 128.0, 32.0, 128.0), p -> p != null && p.isAlive());
        int goals = Hockey.trackedGoals(sw).size();
        if (pucks.isEmpty()) {
            String msg = "hockey goals=" + goals + " pucks=0 stamina=" + (Hockey.isStaminaLimited() ? "on" : "off");
            src.sendFeedback(() -> Text.literal(msg).formatted(Formatting.AQUA), false);
            return 1;
        }
        HockeyPuckEntity first = pucks.get(0);
        String msg = String.format(Locale.ROOT,
                "hockey goals=%d pucks=%d bound=%s locked=%s stamina=%s speed=%.1fkm/h pos=(%.2f,%.2f,%.2f)",
                goals, pucks.size(), first.isRinkBound(), first.isGoalLocked(),
                Hockey.isStaminaLimited() ? "on" : "off",
                first.worldVelocityMs().length() * 3.6,
                first.getX(), first.getY(), first.getZ());
        src.sendFeedback(() -> Text.literal(msg).formatted(Formatting.AQUA), false);
        return 1;
    }
}

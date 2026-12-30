package io.github.hiroaaaa.ballsports.sport.hockey;

import com.mojang.brigadier.CommandDispatcher;
import io.github.hiroaaaa.ballsports.core.match.ScoreboardBlockEntity;
import net.minecraft.util.math.BlockPos;
import io.github.hiroaaaa.ballsports.core.platform.BallSportsServices;
import io.github.hiroaaaa.ballsports.core.util.LoadedArea;
import io.github.hiroaaaa.ballsports.sport.hockey.core.HockeyRinkSpec;
import io.github.hiroaaaa.ballsports.sport.hockey.core.HockeyGoalkeeperController;
import io.github.hiroaaaa.ballsports.sport.hockey.entity.HockeyPuckEntity;
import io.github.hiroaaaa.ballsports.sport.hockey.item.HockeyStickItem;
import net.minecraft.entity.Entity;
import net.minecraft.entity.LivingEntity;
import net.minecraft.server.command.CommandManager;
import net.minecraft.server.command.ServerCommandSource;
import net.minecraft.server.world.ServerWorld;
import net.minecraft.text.Text;
import net.minecraft.util.Formatting;
import net.minecraft.util.math.Box;
import net.minecraft.util.math.Vec3d;

import java.util.ArrayList;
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
                .then(CommandManager.literal("match").requires(src -> src.hasPermissionLevel(2))
                        .then(CommandManager.literal("bind").executes(ctx -> match(ctx.getSource(), "bind")))
                        .then(CommandManager.literal("start").executes(ctx -> match(ctx.getSource(), "start")))
                        .then(CommandManager.literal("stop").executes(ctx -> match(ctx.getSource(), "stop"))))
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
                .then(CommandManager.literal("anim")
                        .requires(src -> src.hasPermissionLevel(2))
                        .then(CommandManager.literal("butterfly").executes(ctx -> broadcastDemoAnim(ctx.getSource(), "butterfly", (byte) HockeyGoalkeeperController.BUTTERFLY, 1, false)))
                        .then(CommandManager.literal("glove").executes(ctx -> broadcastDemoAnim(ctx.getSource(), "glove", (byte) HockeyGoalkeeperController.GLOVE, 1, false)))
                        .then(CommandManager.literal("wrist").executes(ctx -> broadcastDemoAnim(ctx.getSource(), "wrist", Hockey.ANIM_WRIST_SHOT, 1.0F, false)))
                        .then(CommandManager.literal("slap").executes(ctx -> broadcastDemoAnim(ctx.getSource(), "slap", Hockey.ANIM_SLAP_DEMO, 1.0F, false)))
                        .then(CommandManager.literal("pass").executes(ctx -> broadcastDemoAnim(ctx.getSource(), "pass", Hockey.ANIM_PASS, 1.0F, false)))
                        .then(CommandManager.literal("saucer").executes(ctx -> broadcastDemoAnim(ctx.getSource(), "saucer", Hockey.ANIM_SAUCER_PASS, 1.0F, false)))
                        .then(CommandManager.literal("deke_left").executes(ctx -> broadcastDemoAnim(ctx.getSource(), "deke_left", Hockey.ANIM_DEKE_LEFT, 1.0F, false)))
                        .then(CommandManager.literal("deke_right").executes(ctx -> broadcastDemoAnim(ctx.getSource(), "deke_right", Hockey.ANIM_DEKE_RIGHT, 1.0F, false)))
                        .then(CommandManager.literal("poke").executes(ctx -> broadcastDemoAnim(ctx.getSource(), "poke", Hockey.ANIM_POKE_CHECK, 1.0F, false)))
                        .then(CommandManager.literal("stop").executes(ctx -> broadcastDemoAnim(ctx.getSource(), "stop", Hockey.ANIM_HOCKEY_STOP, 1.0F, true)))
                        .then(CommandManager.literal("celeb_hot").executes(ctx -> broadcastDemoAnim(ctx.getSource(), "celeb_hot", Hockey.ANIM_CELEB_HOT_STICK, 1.0F, false)))
                        .then(CommandManager.literal("celeb_slide").executes(ctx -> broadcastDemoAnim(ctx.getSource(), "celeb_slide", Hockey.ANIM_CELEB_KNEE_SLIDE, 1.0F, false)))
                        .then(CommandManager.literal("celeb_salute").executes(ctx -> broadcastDemoAnim(ctx.getSource(), "celeb_salute", Hockey.ANIM_CELEB_SALUTE, 1.0F, false)))
                        .then(CommandManager.literal("celeb_pump").executes(ctx -> broadcastDemoAnim(ctx.getSource(), "celeb_pump", Hockey.ANIM_CELEB_WINDMILL_PUMP, 1.0F, false)))
                        .then(CommandManager.literal("clear").executes(ctx -> broadcastDemoAnim(ctx.getSource(), "clear", Hockey.ANIM_NONE, 0.0F, true))))
                .then(CommandManager.literal("status")
                        .executes(ctx -> status(ctx.getSource()))));
    }

    private static int match(ServerCommandSource src, String op) {
        BlockPos pos = BlockPos.ofFloored(src.getPosition());
        if (!src.getWorld().isChunkLoaded(pos) || !(src.getWorld().getBlockEntity(pos) instanceof ScoreboardBlockEntity)) {
            src.sendError(Text.translatable("message.ballsports.arena.no_scoreboard"));
            return 0;
        }
        ScoreboardBlockEntity board = (ScoreboardBlockEntity) src.getWorld().getBlockEntity(pos);
        boolean ok;
        if ("bind".equals(op)) ok = board.configureHockey();
        else if ("stop".equals(op)) {
            ok = board.isHockey();
            if (ok) board.resetMatch();
        } else ok = HockeyMatchController.INSTANCE.start(board, false);
        if (!ok) src.sendError(Text.translatable("message.ballsports.hockey.incomplete"));
        else src.sendFeedback(() -> Text.literal("Hockey " + op + " OK"), true);
        return ok ? 1 : 0;
    }

    private static int broadcastDemoAnim(ServerCommandSource src, String name, byte animId,
                                         float intensity, boolean continuous) {
        ServerWorld sw = src.getWorld();
        Vec3d origin = src.getPosition();
        Entity executor = src.getEntity();
        List<LivingEntity> targets = new ArrayList<LivingEntity>();
        if (executor instanceof LivingEntity) {
            targets.add((LivingEntity) executor);
        }
        List<LivingEntity> nearbyHolders = LoadedArea.entities(sw, LivingEntity.class,
                Box.of(origin, 32.0, 12.0, 32.0),
                e -> e != null && e.isAlive() && e != executor
                        && e.squaredDistanceTo(origin) <= 16.0 * 16.0
                        && e.getMainHandStack().getItem() instanceof HockeyStickItem);
        targets.addAll(nearbyHolders);
        for (int i = 0; i < targets.size(); i++) {
            Hockey.broadcastAnim(targets.get(i), animId, intensity, continuous);
        }
        final int count = targets.size();
        if (animId == Hockey.ANIM_NONE) {
            src.sendFeedback(() -> Text.translatable("message.ballsports.hockey.anim_cleared", count)
                    .formatted(Formatting.GRAY), false);
        } else {
            src.sendFeedback(() -> Text.translatable("message.ballsports.hockey.anim_triggered", name, count)
                    .formatted(Formatting.AQUA), false);
        }
        return count;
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
            if (HockeyMatchController.INSTANCE.busy(sw, rink)) return 0;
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
                Box.of(src.getPosition(), 128.0, 32.0, 128.0), p -> p != null && p.isAlive() && p.match == null);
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
                Box.of(src.getPosition(), 128.0, 32.0, 128.0), p -> p != null && p.isAlive() && p.match == null);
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
        for (HockeyPuckEntity p : pucks) if (p.match != null)
            src.sendFeedback(() -> Text.literal(p.match.status()), false);
        String msg = String.format(Locale.ROOT,
                "hockey goals=%d pucks=%d bound=%s locked=%s stamina=%s speed=%.1fkm/h pos=(%.2f,%.2f,%.2f)",
                goals, pucks.size(), first.isRinkBound(), first.isGoalLocked(),
                first.match != null ? "forced" : Hockey.isStaminaLimited() ? "on" : "off",
                first.worldVelocityMs().length() * 3.6,
                first.getX(), first.getY(), first.getZ());
        src.sendFeedback(() -> Text.literal(msg).formatted(Formatting.AQUA), false);
        return 1;
    }
}

package io.github.hiroaaaa.ballsports.xiangqi.client;

import io.github.hiroaaaa.ballsports.core.util.LoadedBlocks;
import io.github.hiroaaaa.ballsports.xiangqi.core.XiangqiVfx;
import io.github.hiroaaaa.ballsports.xiangqi.world.XiangqiTableBlock;
import io.github.hiroaaaa.ballsports.xiangqi.world.XiangqiTableBlockEntity;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.Iterator;
import java.util.List;
import java.util.Map;
import java.util.Random;
import net.minecraft.block.BlockState;
import net.minecraft.client.MinecraftClient;
import net.minecraft.client.world.ClientWorld;
import net.minecraft.particle.DustParticleEffect;
import net.minecraft.particle.ParticleEffect;
import net.minecraft.particle.ParticleTypes;
import net.minecraft.state.property.Properties;
import net.minecraft.util.math.BlockPos;
import net.minecraft.util.math.Direction;
import org.joml.Vector3f;

/**
 * Client-side 3D particle choreographer for Xiangqi captures, cannon leaps, checks,
 * checkmates/stalemates, and match victories anchored cleanly to 9x10 board coordinates.
 */
public final class XiangqiVfxPlayer {

    private static final double MAX_DISTANCE_SQ = 48.0D * 48.0D;
    private static final DustParticleEffect DUST_GOLD = dust(0xFFD86B, 0.72F);
    private static final DustParticleEffect DUST_WOOD = dust(0xD9A25B, 0.65F);
    private static final DustParticleEffect DUST_AMBER = dust(0xFF832E, 0.78F);
    private static final DustParticleEffect DUST_CRIMSON = dust(0xE0362E, 0.76F);
    private static final DustParticleEffect DUST_VIOLET = dust(0xC86BFF, 0.78F);

    private static final class Timeline {
        final XiangqiVfx.Event event;
        int elapsed;
        int emitted;

        Timeline(XiangqiVfx.Event event) {
            this.event = event;
        }
    }

    private static final Map<BlockPos, List<Timeline>> ACTIVE = new HashMap<BlockPos, List<Timeline>>();
    private static final Random RANDOM = new Random();

    private XiangqiVfxPlayer() {
    }

    private static DustParticleEffect dust(int rgb, float scale) {
        return new DustParticleEffect(new Vector3f(
                ((rgb >> 16) & 0xFF) / 255.0F,
                ((rgb >> 8) & 0xFF) / 255.0F,
                (rgb & 0xFF) / 255.0F), scale);
    }

    public static void reset() {
        ACTIVE.clear();
    }

    public static void enqueue(BlockPos pos, XiangqiVfx.Event event) {
        if (pos == null || event == null || event.preset == null) {
            return;
        }
        MinecraftClient mc = MinecraftClient.getInstance();
        if (mc == null || mc.world == null || mc.player == null) {
            return;
        }
        if (mc.player.squaredDistanceTo(pos.getX() + 0.5D, pos.getY() + 0.5D, pos.getZ() + 0.5D) > MAX_DISTANCE_SQ) {
            return;
        }
        List<Timeline> list = ACTIVE.get(pos);
        if (list == null) {
            list = new ArrayList<Timeline>(4);
            ACTIVE.put(pos, list);
        }
        if (list.size() >= 6) {
            list.remove(0);
        }
        list.add(new Timeline(event));
    }

    public static void onClientTick(MinecraftClient mc) {
        if (mc == null || mc.world == null || mc.player == null || mc.isPaused() || ACTIVE.isEmpty()) {
            return;
        }
        ClientWorld world = mc.world;
        Iterator<Map.Entry<BlockPos, List<Timeline>>> it = ACTIVE.entrySet().iterator();
        while (it.hasNext()) {
            Map.Entry<BlockPos, List<Timeline>> entry = it.next();
            BlockPos pos = entry.getKey();
            if (mc.player.squaredDistanceTo(pos.getX() + 0.5D, pos.getY() + 0.5D, pos.getZ() + 0.5D) > MAX_DISTANCE_SQ
                    || !world.isChunkLoaded(pos)
                    || !(LoadedBlocks.stateOrAir(world, pos).getBlock() instanceof XiangqiTableBlock)) {
                it.remove();
                continue;
            }
            if (!(LoadedBlocks.entity(world, pos) instanceof XiangqiTableBlockEntity)) {
                it.remove();
                continue;
            }
            List<Timeline> list = entry.getValue();
            Iterator<Timeline> tlIt = list.iterator();
            while (tlIt.hasNext()) {
                Timeline tl = tlIt.next();
                tickTimeline(world, pos, tl);
                tl.elapsed++;
                if (tl.elapsed >= tl.event.preset.durationTicks) {
                    tlIt.remove();
                }
            }
            if (list.isEmpty()) {
                it.remove();
            }
        }
    }

    private static void tickTimeline(ClientWorld world, BlockPos pos, Timeline tl) {
        XiangqiVfx.Event ev = tl.event;
        int t = tl.elapsed;
        BlockState state = LoadedBlocks.stateOrAir(world, pos);
        Direction facing = state.contains(Properties.HORIZONTAL_FACING) ? state.get(Properties.HORIZONTAL_FACING) : Direction.SOUTH;

        double[] dst = XiangqiVfx.boardCellWorldPos(pos.getX(), pos.getY(), pos.getZ(), facing,
                Math.max(0, Math.min(8, ev.toCol)), Math.max(0, Math.min(9, ev.toRow)));
        double[] src = ev.fromCol >= 0 && ev.fromRow >= 0
                ? XiangqiVfx.boardCellWorldPos(pos.getX(), pos.getY(), pos.getZ(), facing, ev.fromCol, ev.fromRow)
                : dst;
        double[] chk = XiangqiVfx.boardCellWorldPos(pos.getX(), pos.getY(), pos.getZ(), facing,
                Math.max(0, Math.min(8, ev.checkCol)), Math.max(0, Math.min(9, ev.checkRow)));

        switch (ev.preset) {
            case CAPTURE:
                if (t == 0) {
                    ring(world, tl, dst[0], dst[1] + 0.03D, dst[2], 0.14D, 10, DUST_WOOD, 0.025D);
                    burst(world, tl, dst[0], dst[1] + 0.04D, dst[2], 6, ParticleTypes.CRIT, 0.05D);
                }
                break;
            case CANNON_CAPTURE:
                if (t <= 7) {
                    double frac = t / 7.0D;
                    double px = src[0] + (dst[0] - src[0]) * frac;
                    double pz = src[2] + (dst[2] - src[2]) * frac;
                    double py = src[1] + 0.04D + Math.sin(frac * Math.PI) * 0.24D;
                    spawn(world, tl, ParticleTypes.FLAME, px, py, pz, 0.0D, 0.01D, 0.0D);
                    spawn(world, tl, DUST_AMBER, px, py, pz, 0.0D, 0.005D, 0.0D);
                }
                if (t == 7) {
                    ring(world, tl, dst[0], dst[1] + 0.04D, dst[2], 0.16D, 10, DUST_GOLD, 0.04D);
                }
                break;
            case CHECK:
                if (t == 0 || t == 6) {
                    ring(world, tl, chk[0], chk[1] + 0.04D, chk[2], 0.15D + t * 0.012D, 12, DUST_CRIMSON, 0.02D);
                }
                break;
            case CHECKMATE_STALEMATE:
                if (t == 0) {
                    ring(world, tl, chk[0], chk[1] + 0.05D, chk[2], 0.18D, 14, DUST_VIOLET, 0.035D);
                    burst(world, tl, chk[0], chk[1] + 0.06D, chk[2], 8, ParticleTypes.WITCH, 0.06D);
                } else if (t % 3 == 0) {
                    double a = t * 0.9D + RANDOM.nextDouble();
                    double r = 0.25D + RANDOM.nextDouble() * 0.35D;
                    spawn(world, tl, DUST_GOLD, pos.getX() + 0.5D + Math.cos(a) * r,
                            pos.getY() + 1.08D + t * 0.02D, pos.getZ() + 0.5D + Math.sin(a) * r,
                            0.0D, 0.045D, 0.0D);
                }
                break;
            case WIN:
                if (t % 2 == 0) {
                    double x = pos.getX() + 0.5D + (RANDOM.nextDouble() - 0.5D) * 1.1D;
                    double z = pos.getZ() + 0.5D + (RANDOM.nextDouble() - 0.5D) * 1.2D;
                    spawn(world, tl, (t & 2) == 0 ? ParticleTypes.HAPPY_VILLAGER : DUST_GOLD,
                            x, pos.getY() + 1.05D, z, 0.0D, 0.05D, 0.0D);
                }
                break;
            default:
                break;
        }
    }

    private static void ring(ClientWorld world, Timeline tl, double cx, double cy, double cz,
                             double r, int points, ParticleEffect effect, double upSpeed) {
        for (int i = 0; i < points; i++) {
            double ang = (Math.PI * 2.0D * i) / points;
            if (!spawn(world, tl, effect, cx + Math.cos(ang) * r, cy, cz + Math.sin(ang) * r,
                    Math.cos(ang) * 0.015D, upSpeed, Math.sin(ang) * 0.015D)) {
                return;
            }
        }
    }

    private static void burst(ClientWorld world, Timeline tl, double cx, double cy, double cz,
                              int count, ParticleEffect effect, double speed) {
        for (int i = 0; i < count; i++) {
            double vx = (RANDOM.nextDouble() - 0.5D) * speed;
            double vy = 0.02D + RANDOM.nextDouble() * speed;
            double vz = (RANDOM.nextDouble() - 0.5D) * speed;
            if (!spawn(world, tl, effect, cx, cy, cz, vx, vy, vz)) {
                return;
            }
        }
    }

    private static boolean spawn(ClientWorld world, Timeline tl, ParticleEffect effect,
                                 double x, double y, double z, double vx, double vy, double vz) {
        if (tl.emitted >= tl.event.preset.particleBudget) {
            return false;
        }
        tl.emitted++;
        world.addParticle(effect, x, y, z, vx, vy, vz);
        return true;
    }
}

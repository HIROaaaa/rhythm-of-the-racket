package io.github.hiroaaaa.ballsports.card.client;

import io.github.hiroaaaa.ballsports.core.util.LoadedBlocks;
import io.github.hiroaaaa.ballsports.card.CardLayout;
import io.github.hiroaaaa.ballsports.card.CardTableBlock;
import io.github.hiroaaaa.ballsports.card.CardTableBlockEntity;
import io.github.hiroaaaa.ballsports.card.CardVfx;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.Iterator;
import java.util.List;
import java.util.Map;
import java.util.Random;
import net.minecraft.block.entity.BlockEntity;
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
 * Client-side 3D particle choreographer for card table events across all 6 games
 * and 4 table layouts (Sodium + Iris friendly, distance-culled, budget-capped).
 */
public final class CardVfxPlayer {

    private static final double MAX_DISTANCE_SQ = 48.0D * 48.0D;
    private static final double FELT_SURFACE_OFFSET = 0.99D;

    private static final DustParticleEffect DUST_GOLD = dust(0xFFD86B, 0.76F);
    private static final DustParticleEffect DUST_AMBER = dust(0xFF9A2E, 0.78F);
    private static final DustParticleEffect DUST_CRIMSON = dust(0xD93832, 0.76F);
    private static final DustParticleEffect DUST_CYAN = dust(0x3CE5D0, 0.74F);
    private static final DustParticleEffect DUST_EMERALD = dust(0x4EE8A8, 0.74F);
    private static final DustParticleEffect DUST_VIOLET = dust(0xB86BFF, 0.80F);
    private static final DustParticleEffect DUST_SAKURA = dust(0xFF9EC4, 0.72F);
    private static final DustParticleEffect[] DUST_UNO = {
            dust(CardVfx.UNO_RGB[0], 0.80F),
            dust(CardVfx.UNO_RGB[1], 0.80F),
            dust(CardVfx.UNO_RGB[2], 0.80F),
            dust(CardVfx.UNO_RGB[3], 0.80F)
    };

    private static final class Timeline {
        final CardVfx.Event event;
        int elapsed;
        int emitted;

        Timeline(CardVfx.Event event) {
            this.event = event;
        }
    }

    private static final Map<BlockPos, List<Timeline>> ACTIVE = new HashMap<BlockPos, List<Timeline>>();
    private static final Random RANDOM = new Random();

    private CardVfxPlayer() {
    }

    private static DustParticleEffect dust(int rgb, float scale) {
        float r = ((rgb >> 16) & 0xFF) / 255.0F;
        float g = ((rgb >> 8) & 0xFF) / 255.0F;
        float b = (rgb & 0xFF) / 255.0F;
        return new DustParticleEffect(new Vector3f(r, g, b), scale);
    }

    public static void reset() {
        ACTIVE.clear();
    }

    public static void enqueue(BlockPos pos, CardVfx.Event event) {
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
        if (list.size() >= 8) {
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
                    || !(LoadedBlocks.stateOrAir(world, pos).getBlock() instanceof CardTableBlock)) {
                it.remove();
                continue;
            }
            BlockEntity be = LoadedBlocks.entity(world, pos);
            if (!(be instanceof CardTableBlockEntity)) {
                it.remove();
                continue;
            }
            CardTableBlockEntity table = (CardTableBlockEntity) be;
            List<Timeline> list = entry.getValue();
            Iterator<Timeline> tlIt = list.iterator();
            while (tlIt.hasNext()) {
                Timeline tl = tlIt.next();
                tickTimeline(world, pos, table, tl);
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

    private static void tickTimeline(ClientWorld world, BlockPos pos, CardTableBlockEntity table, Timeline tl) {
        CardVfx.Event ev = tl.event;
        int t = tl.elapsed;
        double cx = pos.getX() + 0.5D;
        double cy = pos.getY() + FELT_SURFACE_OFFSET;
        double cz = pos.getZ() + 0.5D;

        switch (ev.preset) {
            case DDZ_BID: {
                if (t % 3 == 0) {
                    double[] s = seatPos(table, ev.actorSeat, 0.78D);
                    emitRing(world, tl, cx + s[0], cy + 0.08D + t * 0.01D, cz + s[1], 0.14D + t * 0.014D, 5, DUST_GOLD, 0.01D);
                }
                break;
            }
            case DDZ_STRAIGHT: {
                if (t % 2 == 0) {
                    double[] s = seatPos(table, ev.actorSeat, 0.78D);
                    double frac = Math.min(1.0D, t / 10.0D);
                    double px = cx + s[0] * (1.0D - frac);
                    double pz = cz + s[1] * (1.0D - frac);
                    double py = cy + 0.08D + Math.sin(frac * Math.PI) * 0.16D;
                    spawn(world, tl, DUST_CYAN, px, py, pz, 0.0D, 0.012D, 0.0D);
                    spawn(world, tl, DUST_GOLD, px + 0.05D, py + 0.02D, pz - 0.05D, 0.0D, 0.014D, 0.0D);
                    if (t >= 8) {
                        spawn(world, tl, ParticleTypes.END_ROD, cx, cy + 0.14D, cz, 0.0D, 0.016D, 0.0D);
                    }
                }
                break;
            }
            case DDZ_PLANE: {
                if (t % 2 == 0) {
                    double[] s = seatPos(table, ev.actorSeat, 0.78D);
                    double frac = Math.min(1.0D, t / 14.0D);
                    double dirX = -s[0];
                    double dirZ = -s[1];
                    double len = Math.max(0.01D, Math.hypot(dirX, dirZ));
                    double nx = -dirZ / len;
                    double nz = dirX / len;
                    double mx = cx + s[0] + dirX * frac * 1.35D;
                    double mz = cz + s[1] + dirZ * frac * 1.35D;
                    double py = cy + 0.14D + Math.sin(frac * Math.PI) * 0.18D;
                    for (int side = -1; side <= 1; side += 2) {
                        double wx = mx + nx * side * 0.24D;
                        double wz = mz + nz * side * 0.24D;
                        spawn(world, tl, DUST_AMBER, wx, py, wz, 0.0D, 0.012D, 0.0D);
                        if (t % 4 == 0) {
                            spawn(world, tl, ParticleTypes.FLAME, wx, py + 0.02D, wz, 0.0D, 0.01D, 0.0D);
                        }
                    }
                }
                break;
            }
            case DDZ_BOMB: {
                if (t == 0) {
                    emitBurst(world, tl, ParticleTypes.FLAME, cx, cy + 0.12D, cz, 0.06D, 12);
                    emitRing(world, tl, cx, cy + 0.12D, cz, 0.20D, 10, DUST_GOLD, 0.02D);
                } else if (t == 4 || t == 8) {
                    emitRing(world, tl, cx, cy + 0.14D + t * 0.012D, cz, 0.22D + t * 0.03D, 7, DUST_AMBER, 0.018D);
                }
                break;
            }
            case DDZ_ROCKET: {
                if (t == 0) {
                    emitRing(world, tl, cx, cy + 0.14D, cz, 0.22D, 10, DUST_VIOLET, 0.024D);
                    emitBurst(world, tl, ParticleTypes.ELECTRIC_SPARK, cx, cy + 0.16D, cz, 0.08D, 10);
                } else if (t == 4 || t == 8 || t == 12) {
                    double r = 0.24D + t * 0.028D;
                    emitRing(world, tl, cx, cy + 0.16D + t * 0.015D, cz, r, 6, t == 8 ? DUST_GOLD : DUST_VIOLET, 0.02D);
                    spawn(world, tl, ParticleTypes.END_ROD, cx, cy + 0.20D + t * 0.02D, cz, 0.0D, 0.028D, 0.0D);
                }
                break;
            }
            case DDZ_SPRING: {
                if (t % 3 == 0) {
                    emitRing(world, tl, cx, cy + 0.22D + t * 0.012D, cz, 0.34D, 5, DUST_SAKURA, 0.012D);
                    spawn(world, tl, ParticleTypes.CHERRY_LEAVES,
                            cx + (RANDOM.nextDouble() - 0.5D) * 0.65D,
                            cy + 0.42D,
                            cz + (RANDOM.nextDouble() - 0.5D) * 0.65D,
                            0.0D, -0.01D, 0.0D);
                    emitWinnerSpark(world, table, tl, ev.seatMask, cx, cy, cz, DUST_GOLD);
                }
                break;
            }
            case EP_FIVE_DRAGON: {
                if (t % 2 == 0) {
                    double[] s = seatPos(table, ev.actorSeat, 0.78D);
                    double ang = t * 0.75D;
                    double r = 0.22D - t * 0.004D;
                    double py = cy + 0.08D + t * 0.022D;
                    spawn(world, tl, DUST_CYAN, cx + s[0] + Math.cos(ang) * r, py, cz + s[1] + Math.sin(ang) * r, 0.0D, 0.014D, 0.0D);
                    spawn(world, tl, DUST_GOLD, cx + s[0] - Math.cos(ang) * r, py + 0.03D, cz + s[1] - Math.sin(ang) * r, 0.0D, 0.016D, 0.0D);
                    if (t % 6 == 0) {
                        spawn(world, tl, ParticleTypes.END_ROD, cx + s[0], py + 0.05D, cz + s[1], 0.0D, 0.022D, 0.0D);
                    }
                }
                break;
            }
            case EP_BUST:
            case BJ_BUST: {
                if (t == 0 || t == 3) {
                    double[] s = seatPos(table, ev.actorSeat, 0.78D);
                    emitBurst(world, tl, ParticleTypes.SMOKE, cx + s[0], cy + 0.10D, cz + s[1], 0.02D, 5);
                    emitRing(world, tl, cx + s[0], cy + 0.08D, cz + s[1], 0.14D, 4, DUST_CRIMSON, 0.012D);
                }
                break;
            }
            case EP_WIN:
            case ROUND_WIN: {
                if (t % 3 == 0) {
                    emitWinnerSpark(world, table, tl, ev.seatMask, cx, cy, cz, DUST_GOLD);
                    if (t == 0 || t == 9) {
                        emitRing(world, tl, cx, cy + 0.16D, cz, 0.24D, 6, DUST_GOLD, 0.02D);
                    }
                }
                break;
            }
            case BJ_BLACKJACK: {
                if (t == 0) {
                    emitWinnerSpark(world, table, tl, ev.seatMask, cx, cy, cz, DUST_GOLD);
                    for (int i = 0; i < table.rules.seats(); i++) {
                        if ((ev.seatMask & (1 << i)) != 0) {
                            double[] s = seatPos(table, i, 0.78D);
                            emitRing(world, tl, cx + s[0], cy + 0.12D, cz + s[1], 0.20D, 8, DUST_GOLD, 0.022D);
                            spawn(world, tl, ParticleTypes.FIREWORK, cx + s[0], cy + 0.18D, cz + s[1], 0.0D, 0.04D, 0.0D);
                        }
                    }
                } else if (t % 4 == 0) {
                    emitWinnerSpark(world, table, tl, ev.seatMask, cx, cy, cz, DUST_GOLD);
                }
                break;
            }
            case BJ_DOUBLE_SPLIT: {
                if (t == 0 || t == 4) {
                    double[] s = seatPos(table, ev.actorSeat, 0.78D);
                    emitRing(world, tl, cx + s[0], cy + 0.10D, cz + s[1], 0.16D + t * 0.02D, 6, DUST_EMERALD, 0.016D);
                    spawn(world, tl, ParticleTypes.HAPPY_VILLAGER, cx + s[0], cy + 0.14D, cz + s[1], 0.0D, 0.02D, 0.0D);
                }
                break;
            }
            case UNO_DRAW2: {
                DustParticleEffect uno = unoDust(ev.colorIndex);
                if (t == 0) {
                    emitRing(world, tl, cx, cy + 0.10D, cz, 0.18D, 8, uno, 0.02D);
                } else if (t % 3 == 0 && ev.targetSeat >= 0) {
                    double[] dst = seatPos(table, ev.targetSeat, 0.78D);
                    double frac = Math.min(1.0D, t / 12.0D);
                    spawn(world, tl, uno, cx + dst[0] * frac, cy + 0.12D + Math.sin(frac * Math.PI) * 0.16D, cz + dst[1] * frac, 0.0D, 0.015D, 0.0D);
                }
                break;
            }
            case UNO_DRAW4: {
                if (t == 0) {
                    for (int c = 0; c < 4; c++) {
                        double ang = Math.PI * 0.5D * c;
                        spawn(world, tl, DUST_UNO[c], cx + Math.cos(ang) * 0.18D, cy + 0.14D, cz + Math.sin(ang) * 0.18D,
                                Math.cos(ang) * 0.02D, 0.03D, Math.sin(ang) * 0.02D);
                    }
                    emitRing(world, tl, cx, cy + 0.12D, cz, 0.24D, 8, unoDust(ev.colorIndex), 0.022D);
                } else if (t % 3 == 0 && ev.targetSeat >= 0) {
                    double[] dst = seatPos(table, ev.targetSeat, 0.78D);
                    double frac = Math.min(1.0D, t / 15.0D);
                    spawn(world, tl, unoDust(ev.colorIndex), cx + dst[0] * frac, cy + 0.14D + Math.sin(frac * Math.PI) * 0.20D, cz + dst[1] * frac, 0.0D, 0.018D, 0.0D);
                    spawn(world, tl, ParticleTypes.END_ROD, cx + dst[0] * frac, cy + 0.16D, cz + dst[1] * frac, 0.0D, 0.015D, 0.0D);
                }
                break;
            }
            case UNO_WILD: {
                if (t == 0 || t == 4 || t == 8) {
                    emitRing(world, tl, cx, cy + 0.12D + t * 0.01D, cz, 0.16D + t * 0.025D, 7, unoDust(ev.colorIndex), 0.018D);
                }
                break;
            }
            case UNO_SKIP_REVERSE: {
                if (t % 2 == 0) {
                    double ang = ev.direction * t * 0.52D;
                    double r = 0.26D;
                    DustParticleEffect uno = unoDust(ev.colorIndex);
                    spawn(world, tl, uno, cx + Math.cos(ang) * r, cy + 0.14D, cz + Math.sin(ang) * r, 0.0D, 0.012D, 0.0D);
                    spawn(world, tl, uno, cx - Math.cos(ang) * r, cy + 0.14D, cz - Math.sin(ang) * r, 0.0D, 0.012D, 0.0D);
                    if (t == 6) {
                        spawn(world, tl, ParticleTypes.ELECTRIC_SPARK, cx, cy + 0.16D, cz, 0.0D, 0.02D, 0.0D);
                    }
                }
                break;
            }
            case UNO_CALL: {
                if (t == 0 || t == 5 || t == 10) {
                    double[] s = seatPos(table, ev.actorSeat, 0.78D);
                    emitRing(world, tl, cx + s[0], cy + 0.12D + t * 0.012D, cz + s[1], 0.18D + t * 0.012D, 6, t == 5 ? DUST_GOLD : DUST_CRIMSON, 0.02D);
                }
                break;
            }
            case UNO_CATCH: {
                if (t % 2 == 0) {
                    double[] src = seatPos(table, ev.actorSeat, 0.78D);
                    double[] dst = ev.targetSeat >= 0 ? seatPos(table, ev.targetSeat, 0.78D) : new double[]{0.0D, 0.0D};
                    double frac = Math.min(1.0D, t / 12.0D);
                    double px = cx + src[0] + (dst[0] - src[0]) * frac;
                    double pz = cz + src[1] + (dst[1] - src[1]) * frac;
                    double py = cy + 0.14D + Math.sin(frac * Math.PI) * 0.18D;
                    spawn(world, tl, DUST_AMBER, px, py, pz, 0.0D, 0.012D, 0.0D);
                    if (t >= 10) {
                        spawn(world, tl, ParticleTypes.CRIT, cx + dst[0], cy + 0.14D, cz + dst[1], 0.0D, 0.02D, 0.0D);
                    }
                }
                break;
            }
            case POKER_ALL_IN: {
                if (t == 0 || t == 4 || t == 8) {
                    double[] s = seatPos(table, ev.actorSeat, 0.78D);
                    emitRing(world, tl, cx + s[0], cy + 0.10D + t * 0.01D, cz + s[1], 0.20D + t * 0.015D, 6, DUST_AMBER, 0.018D);
                    spawn(world, tl, ParticleTypes.FLAME, cx + s[0], cy + 0.14D, cz + s[1], 0.0D, 0.02D, 0.0D);
                }
                break;
            }
            case ZJH_COMPARE: {
                if (t % 2 == 0 && ev.targetSeat >= 0) {
                    double[] a = seatPos(table, ev.actorSeat, 0.78D);
                    double[] b = seatPos(table, ev.targetSeat, 0.78D);
                    double frac = Math.min(1.0D, t / 10.0D);
                    double mx = cx + (a[0] + b[0]) * 0.5D;
                    double mz = cz + (a[1] + b[1]) * 0.5D;
                    double py = cy + 0.16D + Math.sin(frac * Math.PI) * 0.12D;
                    spawn(world, tl, DUST_GOLD, cx + a[0] + (mx - (cx + a[0])) * frac, py, cz + a[1] + (mz - (cz + a[1])) * frac, 0.0D, 0.01D, 0.0D);
                    spawn(world, tl, DUST_AMBER, cx + b[0] + (mx - (cx + b[0])) * frac, py, cz + b[1] + (mz - (cz + b[1])) * frac, 0.0D, 0.01D, 0.0D);
                    if (t >= 8) {
                        spawn(world, tl, ParticleTypes.ELECTRIC_SPARK, mx, py + 0.04D, mz, 0.0D, 0.025D, 0.0D);
                    }
                }
                break;
            }
            case BIG_HAND_SHOWDOWN: {
                if (t == 0) {
                    emitRing(world, tl, cx, cy + 0.16D, cz, 0.28D, 10, DUST_VIOLET, 0.024D);
                    spawn(world, tl, ParticleTypes.FIREWORK, cx, cy + 0.22D, cz, 0.0D, 0.05D, 0.0D);
                    emitWinnerSpark(world, table, tl, ev.seatMask, cx, cy, cz, DUST_GOLD);
                } else if (t % 4 == 0) {
                    emitWinnerSpark(world, table, tl, ev.seatMask, cx, cy, cz, DUST_VIOLET);
                }
                break;
            }
            default:
                break;
        }
    }

    private static double[] seatPos(CardTableBlockEntity table, int seatIndex, double radialScale) {
        Direction front = table.getCachedState().get(Properties.HORIZONTAL_FACING);
        double facingRad = Math.atan2(front.getOffsetX(), -front.getOffsetZ());
        CardLayout layout = table.rules.layout();
        int seats = table.rules.seats();
        return CardVfx.seatAnchorOffsetXZ(layout, seats, seatIndex, facingRad, radialScale);
    }

    private static DustParticleEffect unoDust(int colorIndex) {
        if (colorIndex >= 0 && colorIndex < DUST_UNO.length) {
            return DUST_UNO[colorIndex];
        }
        return DUST_GOLD;
    }

    private static void emitWinnerSpark(ClientWorld world,
                                        CardTableBlockEntity table,
                                        Timeline tl,
                                        int seatMask,
                                        double cx,
                                        double cy,
                                        double cz,
                                        DustParticleEffect dust) {
        int seats = table.rules.seats();
        for (int i = 0; i < seats; i++) {
            if ((seatMask & (1 << i)) == 0) {
                continue;
            }
            double[] s = seatPos(table, i, 0.78D);
            double px = cx + s[0] + (RANDOM.nextDouble() - 0.5D) * 0.14D;
            double pz = cz + s[1] + (RANDOM.nextDouble() - 0.5D) * 0.14D;
            spawn(world, tl, dust, px, cy + 0.12D, pz, 0.0D, 0.024D, 0.0D);
            spawn(world, tl, ParticleTypes.END_ROD, cx + s[0], cy + 0.18D, cz + s[1], 0.0D, 0.028D, 0.0D);
        }
    }

    private static void emitRing(ClientWorld world,
                                 Timeline tl,
                                 double cx,
                                 double cy,
                                 double cz,
                                 double radius,
                                 int points,
                                 ParticleEffect effect,
                                 double vy) {
        for (int i = 0; i < points; i++) {
            double ang = (2.0D * Math.PI * i) / points;
            spawn(world, tl, effect, cx + Math.cos(ang) * radius, cy, cz + Math.sin(ang) * radius, 0.0D, vy, 0.0D);
        }
    }

    private static void emitBurst(ClientWorld world,
                                  Timeline tl,
                                  ParticleEffect effect,
                                  double cx,
                                  double cy,
                                  double cz,
                                  double speed,
                                  int count) {
        for (int i = 0; i < count; i++) {
            double ang = (2.0D * Math.PI * i) / count;
            spawn(world, tl, effect, cx, cy, cz,
                    Math.cos(ang) * speed, 0.025D + RANDOM.nextDouble() * 0.02D, Math.sin(ang) * speed);
        }
    }

    private static void spawn(ClientWorld world,
                              Timeline tl,
                              ParticleEffect effect,
                              double x,
                              double y,
                              double z,
                              double vx,
                              double vy,
                              double vz) {
        if (tl.emitted >= tl.event.preset.particleBudget) {
            return;
        }
        tl.emitted++;
        world.addParticle(effect, x, y, z, vx, vy, vz);
    }
}

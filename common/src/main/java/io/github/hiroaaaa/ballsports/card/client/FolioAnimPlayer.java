package io.github.hiroaaaa.ballsports.card.client;

import io.github.hiroaaaa.ballsports.card.CardDisplay;
import io.github.hiroaaaa.ballsports.card.CardLayout;
import io.github.hiroaaaa.ballsports.card.CardTableBlock;
import io.github.hiroaaaa.ballsports.card.CardTableBlockEntity;
import io.github.hiroaaaa.ballsports.card.FolioPlayAnim;
import io.github.hiroaaaa.ballsports.card.FolioSyncSnapshot;
import io.github.hiroaaaa.ballsports.core.util.LoadedBlocks;
import io.github.hiroaaaa.ballsports.folios.Action;
import io.github.hiroaaaa.ballsports.folios.Card;
import io.github.hiroaaaa.ballsports.folios.api.FolioId;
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
import net.minecraft.util.Identifier;
import net.minecraft.util.math.BlockPos;
import net.minecraft.util.math.Direction;
import net.minecraft.util.math.RotationAxis;
import org.joml.Vector3f;

/**
 * Client-side 3D card presentation animator and particle choreographer for Spirit Folios.
 *
 * <p>Renders enlarged two-sided 3D cards directly inside {@link FolioTableRenderer} and spawns
 * distance-culled, budget-capped particles matched to each {@link FolioPlayAnim.Style}:
 * self showcase &amp; soft buff fade, gear glide into slot, aggressive attack lunge + hit-stop
 * shatter, AOE center detonation, smooth ally support arc, delayed status lock-in, and utility tether.</p>
 */
final class FolioAnimPlayer {
    private static final double MAX_DISTANCE_SQ = 48.0D * 48.0D;
    private static final double CARD_W = CardDisplay.WIDTH;
    private static final double CARD_H = CardDisplay.DEPTH;
    private static final int MAX_PARTICLES_PER_CUE = 42;

    private static final DustParticleEffect DUST_GOLD = dust(0xFFD86B, 0.80F);
    private static final DustParticleEffect DUST_EMERALD = dust(0x4EE8A8, 0.78F);
    private static final DustParticleEffect DUST_CYAN = dust(0x45E6E0, 0.78F);
    private static final DustParticleEffect DUST_CRIMSON = dust(0xE8463A, 0.82F);
    private static final DustParticleEffect DUST_AMBER = dust(0xFF9C30, 0.82F);
    private static final DustParticleEffect DUST_VIOLET = dust(0xBA72FF, 0.82F);

    private static final class ActiveCue {
        final FolioPlayAnim.Cue cue;
        int elapsed;
        int emitted;

        ActiveCue(FolioPlayAnim.Cue cue) {
            this.cue = cue;
        }
    }

    private static final Map<BlockPos, List<ActiveCue>> ACTIVE = new HashMap<BlockPos, List<ActiveCue>>();
    private static final Random RANDOM = new Random();

    private FolioAnimPlayer() {
    }

    private static DustParticleEffect dust(int rgb, float scale) {
        return new DustParticleEffect(new Vector3f(
                ((rgb >> 16) & 0xFF) / 255.0F,
                ((rgb >> 8) & 0xFF) / 255.0F,
                (rgb & 0xFF) / 255.0F), scale);
    }

    static void reset() {
        ACTIVE.clear();
    }

    static void enqueue(BlockPos pos, FolioPlayAnim.Cue cue) {
        if (pos == null || cue == null) return;
        MinecraftClient mc = MinecraftClient.getInstance();
        if (mc == null || mc.world == null || mc.player == null) return;
        if (mc.player.squaredDistanceTo(pos.getX() + 0.5D, pos.getY() + 0.5D, pos.getZ() + 0.5D) > MAX_DISTANCE_SQ) {
            return;
        }
        List<ActiveCue> list = ACTIVE.get(pos);
        if (list == null) {
            list = new ArrayList<ActiveCue>(4);
            ACTIVE.put(pos, list);
        }
        for (int i = 0; i < list.size(); i++) {
            if (list.get(i).cue.seq == cue.seq) return;
        }
        if (list.size() >= 6) {
            list.remove(0);
        }
        list.add(new ActiveCue(cue));
    }

    static void onClientTick(MinecraftClient mc) {
        if (mc == null || mc.world == null || mc.player == null || mc.isPaused() || ACTIVE.isEmpty()) {
            return;
        }
        ClientWorld world = mc.world;
        Iterator<Map.Entry<BlockPos, List<ActiveCue>>> it = ACTIVE.entrySet().iterator();
        while (it.hasNext()) {
            Map.Entry<BlockPos, List<ActiveCue>> entry = it.next();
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
            double facingYaw = tableFacingYaw(table);
            List<ActiveCue> list = entry.getValue();
            Iterator<ActiveCue> cueIt = list.iterator();
            while (cueIt.hasNext()) {
                ActiveCue ac = cueIt.next();
                tickParticles(world, pos, facingYaw, ac);
                ac.elapsed++;
                if (ac.elapsed >= ac.cue.style.durationTicks) {
                    cueIt.remove();
                }
            }
            if (list.isEmpty()) {
                it.remove();
            }
        }
    }

    /** Renders all active 3D card presentation animations in {@link FolioTableRenderer} board space. */
    static void render(CardTableBlockEntity table, CardTableRenderer.Mesh m, float delta) {
        if (table == null) return;
        List<ActiveCue> list = ACTIVE.get(table.getPos());
        if (list == null || list.isEmpty()) return;
        for (int i = 0; i < list.size(); i++) {
            ActiveCue ac = list.get(i);
            double duration = Math.max(1, ac.cue.style.durationTicks);
            double p = Math.max(0.0D, Math.min(1.0D, (ac.elapsed + delta) / duration));
            renderCue(m, ac.cue, p);
        }
    }

    private static void renderCue(CardTableRenderer.Mesh m, FolioPlayAnim.Cue cue, double p) {
        Identifier tex = cue.cardKindIndex >= 0
                ? FolioCardTextures.face(cue.cardKindIndex, cue.cardOreIndex)
                : FolioCardTextures.back();
        double actorAngle = seatAngle(cue.actorSeat);
        double targetAngle = seatAngle(cue.targetSeat >= 0 ? cue.targetSeat : cue.actorSeat);

        switch (cue.style) {
            case SELF_BUFF: {
                double sx = seatX(cue.actorSeat, 1.02D);
                double sz = seatZ(cue.actorSeat, 1.02D);
                double hx = seatX(cue.actorSeat, 0.52D);
                double hz = seatZ(cue.actorSeat, 0.52D);
                if (p < 0.52D) {
                    double u = CardLayout.smooth(p / 0.52D);
                    double x = CardLayout.mix(sx, hx, u);
                    double z = CardLayout.mix(sz, hz, u);
                    double y = CardLayout.mix(1.18D, 1.44D, u) + 0.08D * Math.sin(Math.PI * u);
                    float scale = (float) CardLayout.mix(0.82D, 1.22D, u);
                    drawCard3D(m, tex, x, y, z, (float) -actorAngle, 1.12F, 0.0F, scale, 0xFFE699);
                } else {
                    double u = CardLayout.smooth((p - 0.52D) / 0.48D);
                    double y = 1.44D + 0.30D * u;
                    float scale = (float) (u < 0.25D
                            ? CardLayout.mix(1.22D, 1.32D, u / 0.25D)
                            : CardLayout.mix(1.32D, 0.04D, (u - 0.25D) / 0.75D));
                    float spin = (float) (u * 1.15D);
                    drawCard3D(m, tex, hx, y, hz, (float) (-actorAngle + spin), 1.05F, 0.0F, scale, 0x7CF5C4);
                }
                break;
            }
            case SELF_GEAR: {
                double sx = seatX(cue.actorSeat, 1.02D);
                double sz = seatZ(cue.actorSeat, 1.02D);
                double hx = seatX(cue.actorSeat, 0.52D);
                double hz = seatZ(cue.actorSeat, 0.52D);
                double gx = seatX(cue.actorSeat, 0.74D);
                double gz = seatZ(cue.actorSeat, 0.74D);
                if (p < 0.48D) {
                    double u = CardLayout.smooth(p / 0.48D);
                    double x = CardLayout.mix(sx, hx, u);
                    double z = CardLayout.mix(sz, hz, u);
                    double y = CardLayout.mix(1.16D, 1.45D, u) + 0.08D * Math.sin(Math.PI * u);
                    float scale = (float) CardLayout.mix(0.84D, 1.20D, u);
                    drawCard3D(m, tex, x, y, z, (float) -actorAngle, 1.12F, 0.0F, scale, 0xFFD86B);
                } else {
                    double u = CardLayout.smooth((p - 0.48D) / 0.52D);
                    double x = CardLayout.mix(hx, gx, u);
                    double z = CardLayout.mix(hz, gz, u);
                    double y = CardLayout.mix(1.45D, 1.01D, u) + 0.14D * Math.sin(Math.PI * u);
                    float pitch = (float) CardLayout.mix(1.12D, 0.0D, u);
                    float spin = (float) (Math.PI * 2.0D * u);
                    float scale = (float) CardLayout.mix(1.20D, 0.62D, u);
                    drawCard3D(m, tex, x, y, z, (float) (-actorAngle + spin), pitch, 0.0F, scale, 0xFFE58A);
                }
                break;
            }
            case ATTACK_SINGLE: {
                double sx = seatX(cue.actorSeat, 0.96D);
                double sz = seatZ(cue.actorSeat, 0.96D);
                double hx = seatX(cue.actorSeat, 0.54D);
                double hz = seatZ(cue.actorSeat, 0.54D);
                double tx = seatX(cue.targetSeat, 0.54D);
                double tz = seatZ(cue.targetSeat, 0.54D);
                double flightYaw = Math.atan2(tx - hx, tz - hz);
                if (p < 0.44D) {
                    double u = CardLayout.smooth(p / 0.44D);
                    double x = CardLayout.mix(sx, hx, u);
                    double z = CardLayout.mix(sz, hz, u);
                    double y = CardLayout.mix(1.18D, 1.44D, u);
                    float scale = (float) CardLayout.mix(0.86D, 1.24D, u);
                    drawCard3D(m, tex, x, y, z, (float) -actorAngle, 1.18F, 0.0F, scale, 0xFF7B54);
                } else if (p < 0.72D) {
                    // High-speed aggressive lunge toward target
                    double u = (p - 0.44D) / 0.28D;
                    double accel = u * u * (0.45D + 0.55D * u);
                    double x = CardLayout.mix(hx, tx, accel);
                    double z = CardLayout.mix(hz, tz, accel);
                    double y = CardLayout.mix(1.44D, 1.24D, accel) + 0.10D * Math.sin(Math.PI * u);
                    float scale = (float) CardLayout.mix(1.24D, 1.12D, accel);
                    drawCard3D(m, tex, x, y, z, (float) flightYaw, 0.42F, (float) (u * 0.35D), scale, 0xFF4D3D);
                } else if (p < 0.80D) {
                    // Impact hit-stop shock pulse
                    double u = (p - 0.72D) / 0.08D;
                    double jitter = 0.035D * Math.sin(u * Math.PI * 5.0D);
                    float scale = (float) (1.36D - 0.12D * u);
                    drawCard3D(m, tex, tx + jitter, 1.26D, tz - jitter, (float) -targetAngle, 1.22F, 0.12F, scale, 0xFFFFB0);
                } else {
                    // Shatter into 4 spinning flying shards
                    double u = (p - 0.80D) / 0.20D;
                    drawShatterShards(m, tex, tx, 1.26D, tz, 4, u, 0.46D, 0xFF6B42);
                }
                break;
            }
            case ATTACK_AOE: {
                double sx = cue.actorSeat >= 0 ? seatX(cue.actorSeat, 0.62D) : 0.0D;
                double sz = cue.actorSeat >= 0 ? seatZ(cue.actorSeat, 0.62D) : 0.0D;
                double cx = cue.actorSeat < 0 && cue.targetSeat >= 0 ? seatX(cue.targetSeat, 0.56D) : 0.0D;
                double cz = cue.actorSeat < 0 && cue.targetSeat >= 0 ? seatZ(cue.targetSeat, 0.56D) : 0.0D;
                if (p < 0.42D) {
                    double u = CardLayout.smooth(p / 0.42D);
                    double x = CardLayout.mix(sx, cx, u);
                    double z = CardLayout.mix(sz, cz, u);
                    double y = CardLayout.mix(1.22D, 1.56D, u) + 0.12D * Math.sin(Math.PI * u);
                    float scale = (float) CardLayout.mix(0.95D, 1.32D, u);
                    drawCard3D(m, tex, x, y, z, (float) (u * 1.4D), 1.05F, 0.0F, scale, 0xFF8C3A);
                } else if (p < 0.68D) {
                    double u = (p - 0.42D) / 0.26D;
                    double shake = 0.032D * Math.sin(u * Math.PI * 10.0D);
                    float scale = (float) CardLayout.mix(1.32D, 1.50D, u);
                    drawCard3D(m, tex, cx + shake, 1.56D, cz - shake, (float) (1.4D + u * 2.2D), 0.92F, 0.0F, scale, 0xFFE378);
                } else {
                    double u = (p - 0.68D) / 0.32D;
                    drawShatterShards(m, tex, cx, 1.50D, cz, 6, u, 0.72D, 0xFF7B3B);
                }
                break;
            }
            case OTHER_SUPPORT: {
                double sx = seatX(cue.actorSeat, 0.94D);
                double sz = seatZ(cue.actorSeat, 0.94D);
                double hx = seatX(cue.actorSeat, 0.54D);
                double hz = seatZ(cue.actorSeat, 0.54D);
                double tx = seatX(cue.targetSeat, 0.54D);
                double tz = seatZ(cue.targetSeat, 0.54D);
                if (p < 0.38D) {
                    double u = CardLayout.smooth(p / 0.38D);
                    double x = CardLayout.mix(sx, hx, u);
                    double z = CardLayout.mix(sz, hz, u);
                    double y = CardLayout.mix(1.16D, 1.40D, u);
                    float scale = (float) CardLayout.mix(0.84D, 1.18D, u);
                    drawCard3D(m, tex, x, y, z, (float) -actorAngle, 1.10F, 0.0F, scale, 0x6CF2B8);
                } else if (p < 0.76D) {
                    double u = CardLayout.smooth((p - 0.38D) / 0.38D);
                    double x = CardLayout.mix(hx, tx, u);
                    double z = CardLayout.mix(hz, tz, u);
                    double y = 1.40D + 0.26D * Math.sin(Math.PI * u);
                    float yaw = (float) mixAngle(-actorAngle, -targetAngle, u);
                    drawCard3D(m, tex, x, y, z, yaw, 1.05F, 0.0F, 1.16F, 0x8EF7CC);
                } else {
                    double u = CardLayout.smooth((p - 0.76D) / 0.24D);
                    double y = 1.40D + 0.24D * u;
                    float scale = (float) CardLayout.mix(1.16D, 0.04D, u);
                    drawCard3D(m, tex, tx, y, tz, (float) (-targetAngle + u * 0.8D), 1.0F, 0.0F, scale, 0xFFE696);
                }
                break;
            }
            case OTHER_STATUS: {
                double sx = seatX(cue.actorSeat, 0.94D);
                double sz = seatZ(cue.actorSeat, 0.94D);
                double hx = seatX(cue.actorSeat, 0.54D);
                double hz = seatZ(cue.actorSeat, 0.54D);
                double tx = seatX(cue.targetSeat, 0.74D);
                double tz = seatZ(cue.targetSeat, 0.74D);
                if (p < 0.42D) {
                    double u = CardLayout.smooth(p / 0.42D);
                    double x = CardLayout.mix(sx, hx, u);
                    double z = CardLayout.mix(sz, hz, u);
                    double y = CardLayout.mix(1.16D, 1.40D, u);
                    float scale = (float) CardLayout.mix(0.84D, 1.16D, u);
                    drawCard3D(m, tex, x, y, z, (float) -actorAngle, 1.12F, 0.0F, scale, 0xBA72FF);
                } else {
                    double u = CardLayout.smooth((p - 0.42D) / 0.58D);
                    double x = CardLayout.mix(hx, tx, u);
                    double z = CardLayout.mix(hz, tz, u);
                    double y = CardLayout.mix(1.40D, 1.01D, u) + 0.22D * Math.sin(Math.PI * u);
                    float pitch = (float) CardLayout.mix(1.12D, 0.0D, u);
                    float yaw = (float) (mixAngle(-actorAngle, -targetAngle, u) + Math.PI * 2.0D * u);
                    float scale = (float) CardLayout.mix(1.16D, 0.58D, u);
                    drawCard3D(m, tex, x, y, z, yaw, pitch, 0.0F, scale, 0xC880FF);
                }
                break;
            }
            case OTHER_UTILITY: {
                double hx = seatX(cue.actorSeat, 0.54D);
                double hz = seatZ(cue.actorSeat, 0.54D);
                double tx = seatX(cue.targetSeat >= 0 ? cue.targetSeat : cue.actorSeat, 0.54D);
                double tz = seatZ(cue.targetSeat >= 0 ? cue.targetSeat : cue.actorSeat, 0.54D);
                if (p < 0.34D) {
                    double u = CardLayout.smooth(p / 0.34D);
                    double y = CardLayout.mix(1.16D, 1.38D, u);
                    drawCard3D(m, tex, hx, y, hz, (float) -actorAngle, 1.10F, 0.0F, (float) CardLayout.mix(0.84D, 1.14D, u), 0x45E6E0);
                } else if (p < 0.68D) {
                    double u = CardLayout.smooth((p - 0.34D) / 0.34D);
                    double x = CardLayout.mix(hx, tx, u);
                    double z = CardLayout.mix(hz, tz, u);
                    double y = 1.38D + 0.20D * Math.sin(Math.PI * u);
                    float yaw = (float) mixAngle(-actorAngle, -targetAngle, u);
                    drawCard3D(m, tex, x, y, z, yaw, 0.95F, 0.0F, 1.12F, 0x45E6E0);
                } else {
                    // Pull tether back toward actor and fade
                    double u = CardLayout.smooth((p - 0.68D) / 0.32D);
                    double x = CardLayout.mix(tx, hx, u);
                    double z = CardLayout.mix(tz, hz, u);
                    double y = 1.36D + 0.12D * Math.sin(Math.PI * u);
                    float scale = (float) CardLayout.mix(1.10D, 0.06D, u);
                    drawCard3D(m, tex, x, y, z, (float) (-actorAngle + u * 1.6D), 0.80F, 0.0F, scale, 0x8AF7F2);
                }
                break;
            }
            default:
                break;
        }
    }

    private static void drawCard3D(CardTableRenderer.Mesh m, Identifier tex,
                                   double x, double y, double z,
                                   float yawRad, float pitchRad, float rollRad,
                                   float scale, int rimColor) {
        if (scale <= 0.02F) return;
        m.matrices.push();
        m.matrices.translate(x, y, z);
        m.matrices.multiply(RotationAxis.POSITIVE_Y.rotation(yawRad));
        m.matrices.multiply(RotationAxis.POSITIVE_X.rotation(pitchRad));
        if (rollRad != 0.0F) {
            m.matrices.multiply(RotationAxis.POSITIVE_Z.rotation(rollRad));
        }
        m.matrices.scale(scale, scale, scale);
        // Thin glowing backplate frame for high contrast in both first-person and top-down views
        m.texture("grain");
        m.top(0.0D, -0.002D, 0.0D, CARD_W * 1.07D, CARD_H * 1.05D, rimColor);
        m.textureIdNoCull(tex);
        m.top(0.0D, 0.001D, 0.0D, CARD_W, CARD_H, 0xFFFFFF);
        m.matrices.pop();
    }

    private static void drawShatterShards(CardTableRenderer.Mesh m, Identifier tex,
                                          double cx, double cy, double cz,
                                          int count, double u, double spread, int rimColor) {
        float scale = (float) (0.46D * (1.0D - u));
        if (scale <= 0.02F) return;
        for (int i = 0; i < count; i++) {
            double ang = (Math.PI * 2.0D * i) / count + 0.45D;
            double dist = spread * CardLayout.smooth(u);
            double x = cx + Math.cos(ang) * dist;
            double z = cz + Math.sin(ang) * dist;
            double y = cy + 0.16D * Math.sin(Math.PI * u) - 0.18D * u * u;
            drawCard3D(m, tex, x, y, z, (float) (ang + u * 4.5D), (float) (0.8D + u * 2.6D),
                    (float) (u * 3.2D), scale, rimColor);
        }
    }

    private static void tickParticles(ClientWorld world, BlockPos pos, double facingYaw, ActiveCue ac) {
        FolioPlayAnim.Cue cue = ac.cue;
        int t = ac.elapsed;
        int dur = cue.style.durationTicks;
        FolioId kind = FolioSyncSnapshot.kindByIndex(cue.cardKindIndex);
        boolean isHeal = kind != null && (kind.equals(Card.APPLE) || kind.equals(Card.HEALING));
        boolean isSonic = cue.skillKindOrdinal == Action.Kind.SONIC.ordinal();
        boolean isPoison = (kind != null && kind.equals(Card.HARM))
                || cue.skillKindOrdinal == Action.Kind.POISON.ordinal();
        boolean isLightning = kind != null && kind.equals(Card.STORM);

        switch (cue.style) {
            case SELF_BUFF: {
                if (t == 5 || t == 11 || t == 15) {
                    double lx = seatX(cue.actorSeat, 0.52D);
                    double lz = seatZ(cue.actorSeat, 0.52D);
                    emitRing(world, pos, facingYaw, ac, lx, 1.44D + t * 0.01D, lz, 0.18D + t * 0.008D, 6,
                            isHeal ? DUST_EMERALD : DUST_GOLD, 0.018D);
                    if (isHeal) {
                        spawnLocal(world, pos, facingYaw, ac, ParticleTypes.HEART, lx, 1.54D, lz, 0.0D, 0.025D, 0.0D);
                    } else {
                        spawnLocal(world, pos, facingYaw, ac, ParticleTypes.ENCHANT, lx, 1.50D, lz, 0.0D, 0.03D, 0.0D);
                        spawnLocal(world, pos, facingYaw, ac, ParticleTypes.END_ROD, lx, 1.48D, lz, 0.0D, 0.022D, 0.0D);
                    }
                }
                break;
            }
            case SELF_GEAR: {
                if (t == 6 || t == 14 || t == 20) {
                    double lx = seatX(cue.actorSeat, t < 12 ? 0.54D : 0.74D);
                    double lz = seatZ(cue.actorSeat, t < 12 ? 0.54D : 0.74D);
                    double ly = t < 12 ? 1.44D : 1.05D;
                    emitRing(world, pos, facingYaw, ac, lx, ly, lz, 0.20D, 6, DUST_GOLD, 0.016D);
                    emitBurst(world, pos, facingYaw, ac, ParticleTypes.ELECTRIC_SPARK, lx, ly + 0.04D, lz, 0.045D, 4);
                }
                break;
            }
            case ATTACK_SINGLE: {
                if (t >= 9 && t <= 14) {
                    double u = (t - 9) / 5.0D;
                    double lx = CardLayout.mix(seatX(cue.actorSeat, 0.54D), seatX(cue.targetSeat, 0.54D), u);
                    double lz = CardLayout.mix(seatZ(cue.actorSeat, 0.54D), seatZ(cue.targetSeat, 0.54D), u);
                    spawnLocal(world, pos, facingYaw, ac, isSonic ? DUST_CYAN : isPoison ? DUST_VIOLET : DUST_AMBER,
                            lx, 1.32D, lz, 0.0D, 0.012D, 0.0D);
                }
                if (t == 14 || t == 16) {
                    double tx = seatX(cue.targetSeat, 0.54D);
                    double tz = seatZ(cue.targetSeat, 0.54D);
                    if (isSonic) {
                        emitBurst(world, pos, facingYaw, ac, ParticleTypes.SONIC_BOOM, tx, 1.28D, tz, 0.01D, 1);
                        emitRing(world, pos, facingYaw, ac, tx, 1.28D, tz, 0.24D, 8, DUST_CYAN, 0.022D);
                    } else if (isPoison) {
                        emitBurst(world, pos, facingYaw, ac, ParticleTypes.WITCH, tx, 1.28D, tz, 0.055D, 7);
                        emitRing(world, pos, facingYaw, ac, tx, 1.26D, tz, 0.22D, 7, DUST_VIOLET, 0.020D);
                    } else {
                        emitBurst(world, pos, facingYaw, ac, ParticleTypes.CRIT, tx, 1.28D, tz, 0.065D, 8);
                        emitBurst(world, pos, facingYaw, ac, ParticleTypes.FLAME, tx, 1.26D, tz, 0.050D, 6);
                        emitRing(world, pos, facingYaw, ac, tx, 1.24D, tz, 0.22D, 7, DUST_CRIMSON, 0.020D);
                    }
                }
                break;
            }
            case ATTACK_AOE: {
                double cx = cue.actorSeat < 0 && cue.targetSeat >= 0 ? seatX(cue.targetSeat, 0.56D) : 0.0D;
                double cz = cue.actorSeat < 0 && cue.targetSeat >= 0 ? seatZ(cue.targetSeat, 0.56D) : 0.0D;
                if (t == 12 || t == 16) {
                    emitBurst(world, pos, facingYaw, ac, ParticleTypes.ELECTRIC_SPARK, cx, 1.54D, cz, 0.055D, 5);
                }
                if (t == 18) {
                    spawnLocal(world, pos, facingYaw, ac, ParticleTypes.EXPLOSION, cx, 1.48D, cz, 0.0D, 0.0D, 0.0D);
                    emitBurst(world, pos, facingYaw, ac, isLightning ? ParticleTypes.ELECTRIC_SPARK : ParticleTypes.FLAME,
                            cx, 1.44D, cz, 0.085D, 12);
                    emitRing(world, pos, facingYaw, ac, cx, 1.38D, cz, 0.34D, 10,
                            isLightning ? DUST_CYAN : DUST_AMBER, 0.024D);
                }
                if (t == 21) {
                    for (int s = 0; s < 4; s++) {
                        if ((cue.targetMask & (1 << s)) == 0) continue;
                        emitBurst(world, pos, facingYaw, ac, isLightning ? ParticleTypes.ELECTRIC_SPARK : ParticleTypes.FLAME,
                                seatX(s, 0.56D), 1.26D, seatZ(s, 0.56D), 0.045D, 3);
                    }
                }
                break;
            }
            case OTHER_SUPPORT: {
                if (t >= 10 && t <= 18 && t % 2 == 0) {
                    double u = (t - 10) / 8.0D;
                    double lx = CardLayout.mix(seatX(cue.actorSeat, 0.54D), seatX(cue.targetSeat, 0.54D), u);
                    double lz = CardLayout.mix(seatZ(cue.actorSeat, 0.54D), seatZ(cue.targetSeat, 0.54D), u);
                    spawnLocal(world, pos, facingYaw, ac, DUST_EMERALD, lx, 1.46D + 0.14D * Math.sin(Math.PI * u), lz, 0.0D, 0.014D, 0.0D);
                }
                if (t == 18 || t == 21) {
                    double tx = seatX(cue.targetSeat, 0.54D);
                    double tz = seatZ(cue.targetSeat, 0.54D);
                    emitRing(world, pos, facingYaw, ac, tx, 1.36D, tz, 0.22D, 7, DUST_GOLD, 0.020D);
                    spawnLocal(world, pos, facingYaw, ac, isHeal ? ParticleTypes.HEART : ParticleTypes.HAPPY_VILLAGER,
                            tx, 1.46D, tz, 0.0D, 0.028D, 0.0D);
                }
                break;
            }
            case OTHER_STATUS: {
                if (t == 14 || t == 20) {
                    double tx = seatX(cue.targetSeat, 0.74D);
                    double tz = seatZ(cue.targetSeat, 0.74D);
                    emitRing(world, pos, facingYaw, ac, tx, 1.08D, tz, 0.22D, 7,
                            isLightning ? DUST_AMBER : DUST_VIOLET, 0.016D);
                    emitBurst(world, pos, facingYaw, ac, isLightning ? ParticleTypes.ELECTRIC_SPARK : ParticleTypes.WITCH,
                            tx, 1.12D, tz, 0.04D, 4);
                }
                break;
            }
            case OTHER_UTILITY: {
                if (t >= 8 && t < dur - 2 && t % 2 == 0) {
                    double ax = seatX(cue.actorSeat, 0.54D);
                    double az = seatZ(cue.actorSeat, 0.54D);
                    double tx = seatX(cue.targetSeat >= 0 ? cue.targetSeat : cue.actorSeat, 0.54D);
                    double tz = seatZ(cue.targetSeat >= 0 ? cue.targetSeat : cue.actorSeat, 0.54D);
                    double frac = ((t - 8) % 8) / 7.0D;
                    double lx = CardLayout.mix(ax, tx, frac);
                    double lz = CardLayout.mix(az, tz, frac);
                    spawnLocal(world, pos, facingYaw, ac, DUST_CYAN, lx, 1.38D + 0.10D * Math.sin(Math.PI * frac), lz, 0.0D, 0.012D, 0.0D);
                    if (t == 16) {
                        spawnLocal(world, pos, facingYaw, ac, ParticleTypes.END_ROD, tx, 1.38D, tz, 0.0D, 0.025D, 0.0D);
                    }
                }
                break;
            }
            default:
                break;
        }
    }

    private static double seatAngle(int seat) {
        int safe = (seat >= 0 && seat < 4) ? seat : 0;
        return safe * Math.PI * 0.5D;
    }

    private static double seatX(int seat, double radius) {
        double a = seatAngle(seat);
        return Math.sin(a) * radius;
    }

    private static double seatZ(int seat, double radius) {
        double a = seatAngle(seat);
        return -Math.cos(a) * radius;
    }

    private static double tableFacingYaw(CardTableBlockEntity table) {
        Direction front = table.getCachedState().get(Properties.HORIZONTAL_FACING);
        return -Math.atan2(front.getOffsetX(), -front.getOffsetZ());
    }

    private static void spawnLocal(ClientWorld world, BlockPos pos, double facingYaw, ActiveCue ac,
                                   ParticleEffect fx, double lx, double ly, double lz,
                                   double vx, double vy, double vz) {
        if (ac.emitted >= MAX_PARTICLES_PER_CUE) return;
        double cos = Math.cos(facingYaw);
        double sin = Math.sin(facingYaw);
        double wx = pos.getX() + 0.5D + lx * cos + lz * sin;
        double wy = pos.getY() + ly;
        double wz = pos.getZ() + 0.5D - lx * sin + lz * cos;
        world.addParticle(fx, wx, wy, wz, vx, vy, vz);
        ac.emitted++;
    }

    private static void emitRing(ClientWorld world, BlockPos pos, double facingYaw, ActiveCue ac,
                                 double lx, double ly, double lz, double radius, int count,
                                 ParticleEffect fx, double vy) {
        for (int i = 0; i < count; i++) {
            double ang = (Math.PI * 2.0D * i) / count;
            spawnLocal(world, pos, facingYaw, ac, fx,
                    lx + Math.cos(ang) * radius, ly, lz + Math.sin(ang) * radius,
                    0.0D, vy, 0.0D);
        }
    }

    private static void emitBurst(ClientWorld world, BlockPos pos, double facingYaw, ActiveCue ac,
                                  ParticleEffect fx, double lx, double ly, double lz,
                                  double speed, int count) {
        for (int i = 0; i < count; i++) {
            double vx = (RANDOM.nextDouble() - 0.5D) * 2.0D * speed;
            double vy = RANDOM.nextDouble() * speed * 1.1D;
            double vz = (RANDOM.nextDouble() - 0.5D) * 2.0D * speed;
            spawnLocal(world, pos, facingYaw, ac, fx, lx, ly, lz, vx, vy, vz);
        }
    }

    private static double mixAngle(double a, double b, double t) {
        double diff = (b - a) % (2.0D * Math.PI);
        if (diff > Math.PI) diff -= 2.0D * Math.PI;
        if (diff < -Math.PI) diff += 2.0D * Math.PI;
        return a + diff * t;
    }
}

package io.github.hiroaaaa.ballsports.moleroulette;

import io.github.hiroaaaa.ballsports.moleroulette.client.MoleRouletteClientAnimator;
import io.github.hiroaaaa.ballsports.moleroulette.client.MoleRouletteSfx;
import io.github.hiroaaaa.ballsports.moleroulette.core.AnimationVariant;
import io.github.hiroaaaa.ballsports.moleroulette.core.MoleAnimationTimeline;
import io.github.hiroaaaa.ballsports.moleroulette.core.MoleFlight;
import io.github.hiroaaaa.ballsports.moleroulette.core.MoleGameMode;
import io.github.hiroaaaa.ballsports.moleroulette.core.MoleItemType;
import io.github.hiroaaaa.ballsports.moleroulette.core.MoleMaidAnimHook;
import io.github.hiroaaaa.ballsports.moleroulette.core.MolePhase;
import io.github.hiroaaaa.ballsports.moleroulette.core.MolePose;
import io.github.hiroaaaa.ballsports.moleroulette.core.MoleMaidEmotion;
import io.github.hiroaaaa.ballsports.moleroulette.core.MoleRouletteEngine;
import io.github.hiroaaaa.ballsports.moleroulette.core.MoleRouletteGeometry;
import org.junit.jupiter.api.Test;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import io.github.hiroaaaa.ballsports.moleroulette.core.MoleRouletteGeometry.FoxRig;
import java.util.zip.ZipFile;
import java.util.Map;
import java.util.HashMap;

import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashSet;
import java.util.List;
import java.util.Random;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.*;
import static io.github.hiroaaaa.ballsports.moleroulette.core.MoleAnimationTimeline.*;
import static io.github.hiroaaaa.ballsports.moleroulette.client.MoleRouletteRenderer.FINALE_MALLET_SCALE;
import static io.github.hiroaaaa.ballsports.moleroulette.client.MoleRouletteRenderer.PALM;

public class MoleRouletteAnimationTest {

    @Test
    void unifiedTimelineMatchesEngineConstants() {
        assertEquals(82, MoleAnimationTimeline.HIT_END);
        assertTrue(MoleAnimationTimeline.HIT_END <= 90, "HIT_END must be shortened to <= 90 ticks");
        assertEquals(68, MoleAnimationTimeline.SINK);
        assertEquals(32, MoleAnimationTimeline.HIT_CELEBRATE_START);
        assertEquals(74, MoleAnimationTimeline.HIT_CELEBRATE_END);
        assertEquals(328, MoleAnimationTimeline.PULL_END);
        assertEquals(16, MoleAnimationTimeline.GRAB);
        assertEquals(30, MoleAnimationTimeline.TUG_ONE);
        assertEquals(62, MoleAnimationTimeline.TUG_TWO);
        assertEquals(78, MoleAnimationTimeline.POP);
        assertEquals(94, MoleAnimationTimeline.SPIN);
        assertEquals(190, MoleAnimationTimeline.FLING);
        assertEquals(208, MoleAnimationTimeline.FOX_LAND);
        assertEquals(140, MoleAnimationTimeline.MISS_END);
        assertEquals(180, MoleAnimationTimeline.WHIP_END);
        assertEquals(140, MoleAnimationTimeline.KICK_END);
        assertEquals(126, MoleAnimationTimeline.FINALE);
        assertEquals(MoleAnimationTimeline.FINALE, MoleRouletteEngine.MATCH_END_TICKS);
        for (AnimationVariant v : AnimationVariant.values()) {
            for (boolean hit : new boolean[]{false, true}) {
                assertEquals(MoleAnimationTimeline.duration(hit, v),
                        MoleRouletteEngine.duration(hit, v, false));
                assertEquals(MoleAnimationTimeline.duration(hit, v),
                        MoleRouletteEngine.duration(hit, v, true));
            }
        }
        assertEquals(82, MoleAnimationTimeline.duration(true, AnimationVariant.STANDARD));
        assertEquals(328, MoleAnimationTimeline.duration(true, AnimationVariant.WINE_FOX_TAIL_PULL));
        assertEquals(140, MoleAnimationTimeline.duration(false, AnimationVariant.DODGE_TAUNT));
        assertEquals(140, MoleAnimationTimeline.duration(false, AnimationVariant.MAID_BONK));
        assertEquals(180, MoleAnimationTimeline.duration(false, AnimationVariant.WINE_FOX_TAIL_WHIP));
    }

    @Test
    void fakeProceduralTailRemovedAndRealTailFilterExcludesHair() throws Exception {
        Path renderer = Paths.get("src/main/java/io/github/hiroaaaa/ballsports/moleroulette/client/MoleRouletteRenderer.java");
        if (!Files.exists(renderer)) renderer = Paths.get("common").resolve(renderer);
        String src = new String(Files.readAllBytes(renderer), StandardCharsets.UTF_8);
        assertFalse(src.contains("0xFF7919"), "Procedural fake fox tail cube must be removed");
        assertFalse(src.contains("FOX_HOLD_Y"), "Old vertical lift constant must be gone");

        assertTrue(MoleMaidAnimHook.hasTailBone(Arrays.asList("Head", "UpBody", "MTail", "Tail", "Tail2")));
        assertTrue(MoleMaidAnimHook.hasTailBone(Arrays.asList("Tail", "FoxTailA", "Body_Tail2")));
        assertTrue(MoleMaidAnimHook.hasTailBone(Arrays.asList("WeiBa", "MTail1", "Tail")));
        assertFalse(MoleMaidAnimHook.hasTailBone(Arrays.asList("Head", "UpBody", "Ponytail", "Pigtail", "Twintail", "Sidetail", "HairTail")));
        assertFalse(MoleMaidAnimHook.hasTailBone(Arrays.asList("Head", "UpBody", "RightArm", "LeftArm")));
    }

    @Test
    void allVariantsRespectAnatomicalJointLimitsAndFinalePosture() {
        MoleFlight wall = new MoleFlight(0, 2.0, -3.0, 0, 1, 0.8, 110, 1.0);
        MoleFlight ground = new MoleFlight(0, 0.01, -5.0, 0, 0, 0.0, 110, 8.0);
        MoleFlight foxWall = new MoleFlight(0, 2.0, -3.5, 0, 1, 0.9, 126, 1.0,
                MoleAnimationTimeline.FLING, MoleAnimationTimeline.FOX_LAND, 1.32, MoleRouletteGeometry.FOX_SPIN_ENTITY_Y, 0.0);
        MoleFlight foxGround = new MoleFlight(0, 0.01, -5.0, 0, 0, 0.0, 126, 8.0,
                MoleAnimationTimeline.FLING, MoleAnimationTimeline.FOX_LAND, 1.32, MoleRouletteGeometry.FOX_SPIN_ENTITY_Y, 0.0);
        for (AnimationVariant variant : AnimationVariant.values()) {
            for (boolean hit : new boolean[]{false, true}) {
                int end = MoleAnimationTimeline.duration(hit, variant);
                boolean pull = hit && variant.isWineFoxSpecial();
                for (boolean victim : new boolean[]{false, true}) {
                    for (int t = 0; t <= end; t++) {
                        MoleFlight f = pull ? foxGround : (hit ? null : ground);
                        MolePose p = MolePose.sample(variant, hit, victim, false, f, t);
                        assertJointBounds(p, variant + " hit=" + hit + " victim=" + victim + " t=" + t);
                        if (!hit || pull) {
                            MolePose pw = MolePose.sample(variant, hit, victim, false, pull ? foxWall : wall, t);
                            assertJointBounds(pw, variant + " wall victim=" + victim + " t=" + t);
                        }
                    }
                }
            }
        }
        // Finale: winner hops with raised cheering arms and forward bent legs; loser sits holding head.
        for (int t = 0; t <= MoleAnimationTimeline.FINALE; t++) {
            MolePose winner = MolePose.sample(AnimationVariant.STANDARD, true, false, true, null, t);
            MolePose loser = MolePose.sample(AnimationVariant.STANDARD, true, true, true, null, t);
            assertJointBounds(winner, "finale winner t=" + t, true);
            assertJointBounds(loser, "finale loser t=" + t, false);
            assertTrue(winner.hop >= 0.0F && winner.hop <= 0.16F);
            assertTrue(winner.right >= -3.18F && winner.right <= -3.08F, "winner right=" + winner.right);
            assertTrue(winner.left >= -3.18F && winner.left <= -3.08F, "winner left=" + winner.left);
            assertTrue(Math.abs(winner.roll) >= 0.26F && Math.abs(winner.roll) <= 0.38F, "winner roll=" + winner.roll);
            assertEquals(0.0F, winner.elbow, 1e-5F);
            assertEquals(0.0F, winner.torso, 1e-5F);
            assertTrue(loser.rightLeg <= -1.4F && loser.leftLeg <= -1.4F);
            assertTrue(loser.right <= -2.2F && loser.left <= -2.2F);
        }
    }

    private static void assertJointBounds(MolePose p, String label) {
        assertJointBounds(p, label, p.hitCelebrating);
    }

    private static void assertJointBounds(MolePose p, String label, boolean overheadCheer) {
        float minArm = overheadCheer ? -3.20F : -2.94F;
        assertTrue(p.right >= minArm && p.right <= 0.0F, label + " right=" + p.right);
        assertTrue(p.left >= minArm && p.left <= 0.0F, label + " left=" + p.left);
        assertTrue(p.rightLeg >= -1.58F && p.rightLeg <= 0.0F, label + " rightLeg=" + p.rightLeg);
        assertTrue(p.leftLeg >= -1.58F && p.leftLeg <= 0.0F, label + " leftLeg=" + p.leftLeg);
    }

    @Test
    void tailPullPeekTugsWindmillSpinAndFlingStayClearAndConnected() {
        // Peek phase: fox body stays submerged below deck, tail stands straight up and wags.
        for (int yaw : new int[]{0, 90, 180, 270}) {
            for (int hole = 0; hole < 3; hole++) {
                double[] h = MoleRouletteGeometry.holeOffset(hole, yaw);
                double[] p0 = MoleRouletteGeometry.foxPullPos(hole, yaw, 0);
                assertEquals(h[0], p0[0], 1e-6);
                assertEquals(h[1], p0[2], 1e-6);
                // Skirt (~y+1.03) and head (~y+0.47) stay strictly below DECK_Y (2.875).
                assertTrue(p0[1] + 1.03 < MoleRouletteGeometry.DECK_Y, "skirt clipped deck at t=0: " + (p0[1] + 1.03));
                assertTrue(p0[1] + 0.47 < MoleRouletteGeometry.DECK_Y, "head clipped deck at t=0");
                assertEquals(116.0F, MoleAnimationTimeline.foxPitch(0), 1e-4F);

                // Keep clearance for the skirt and vertical jitter at TUG_ONE and TUG_TWO.
                double lift1 = MoleAnimationTimeline.tugLift(MoleAnimationTimeline.TUG_ONE);
                double lift2 = MoleAnimationTimeline.tugLift(MoleAnimationTimeline.TUG_TWO);
                assertTrue(lift1 >= .079 && lift1 <= .081, "tug1 lift=" + lift1);
                assertTrue(lift2 >= .079 && lift2 <= .081, "tug2 lift=" + lift2);

                // Windmill spin: accelerated 2250 deg (6.25 turns), attacker stays on center podium, fox orbits at radius 1.32.
                assertEquals(0.0F, MoleAnimationTimeline.spinAngle(MoleAnimationTimeline.SPIN), 1e-4F);
                assertEquals(2250.0F, MoleAnimationTimeline.spinAngle(MoleAnimationTimeline.FLING), 1e-4F);
                float mid = MoleAnimationTimeline.spinAngle((MoleAnimationTimeline.SPIN + MoleAnimationTimeline.FLING) * 0.5);
                assertTrue(mid < 1125.0F, "spin must accelerate steeply, mid=" + mid);

                for (int t = MoleAnimationTimeline.SPIN; t <= MoleAnimationTimeline.FLING; t++) {
                    double[] aStep = MoleRouletteGeometry.step(hole, yaw, true, t);
                    assertEquals(0.0, Math.hypot(aStep[0], aStep[2]), 1e-6);
                    double[] fp = MoleRouletteGeometry.foxPullPos(hole, yaw, t);
                    double r = Math.hypot(fp[0], fp[2]);
                    assertEquals(MoleRouletteGeometry.FOX_SPIN_RADIUS, r, 1e-5);
                    assertTrue(r >= 1.15 && r <= 1.35, "orbit radius out of bounds: " + r);
                    double hipsY = fp[1] + MoleRouletteGeometry.FOX_MODEL_HIPS_Y;
                    assertTrue(hipsY >= MoleRouletteGeometry.DECK_Y + 1.05 && hipsY <= MoleRouletteGeometry.DECK_Y + 1.25,
                            "hipsY=" + hipsY);
                    assertEquals(82.0F, MoleAnimationTimeline.foxPitch(t), 1e-4F);
                }

                // Tangent fling launches away from the hole into wall or ground cleanly.
                double[] tan = MoleRouletteGeometry.spinTangent(hole, yaw);
                double[] launch = MoleRouletteGeometry.foxPullPos(hole, yaw, MoleAnimationTimeline.FLING);
                assertEquals(1.0, Math.hypot(tan[0], tan[1]), 1e-6);
                MoleFlight wall = MoleFlight.planFromDirection(tan[0], tan[1], 0.33, 126,
                        MoleAnimationTimeline.FLING, MoleAnimationTimeline.FOX_LAND,
                        launch[0], launch[1], launch[2], new MoleFlight.Terrain() {
                            public MoleFlight.Cell cell(int x, int y, int z) {
                                return y >= 2 && Math.max(Math.abs(x), Math.abs(z)) == 4
                                        ? MoleFlight.Cell.SOLID : MoleFlight.Cell.PASSABLE;
                            }
                            public boolean clear(double x, double y, double z) { return true; }
                        });
                assertTrue(wall.wall());
                assertEquals(MoleAnimationTimeline.FLING, wall.launchTick);
                assertArrayEquals(launch, wall.at(MoleAnimationTimeline.FLING), 1e-6);
                double[] wallEye = wall.closeUp();
                assertTrue(wallEye[0] * wall.nx + wallEye[2] * wall.nz > 0, "wall close-up must be on clear side");

                MoleFlight unsafe = MoleFlight.planFromDirection(tan[0], tan[1], 0.33, 126,
                        MoleAnimationTimeline.FLING, MoleAnimationTimeline.FOX_LAND,
                        launch[0], launch[1], launch[2], new MoleFlight.Terrain() {
                            public MoleFlight.Cell cell(int x, int y, int z) {
                                return y == -1 ? MoleFlight.Cell.UNSAFE : MoleFlight.Cell.PASSABLE;
                            }
                            public boolean clear(double x, double y, double z) { return true; }
                        });
                assertFalse(unsafe.wall());
                assertTrue(unsafe.y >= 3.01, "unsafe void must fall back safely above deck");
            }
        }

        // Real tail pose checks: wagging wave during peek, taut tremble during tugs, straight back during spin.
        MolePose peekPose = MolePose.sample(AnimationVariant.WINE_FOX_TAIL_PULL, true, true, false, null, 8);
        assertEquals(1.0F, peekPose.tailFlatten, 1e-4F);
        assertTrue(peekPose.tailWag > 0.3F);
        MolePose tugPose = MolePose.sample(AnimationVariant.WINE_FOX_TAIL_PULL, true, true, false, null, MoleAnimationTimeline.TUG_ONE);
        assertEquals(1.0F, tugPose.tailTension, 1e-4F);
        MolePose spinPose = MolePose.sample(AnimationVariant.WINE_FOX_TAIL_PULL, true, true, false, null, MoleAnimationTimeline.SPIN + 24);
        assertEquals(1.0F, spinPose.tailFlatten, 1e-4F);
        assertTrue(spinPose.tailRootPitch < -0.5F);
        // Open-air light sample returns null when no animation is active.
        assertNull(MoleRouletteClientAnimator.openAirLightSample(null, 0));
    }

    @Test
    void tailPullHitKeepsAttackerOnPodiumAndReturnsFoxStraightToBasement() {
        MoleRouletteEngine e = new MoleRouletteEngine(new Random(31L));
        e.startMatch(MoleGameMode.PVM, 0);
        e.setWineFoxSide(1);
        while (e.getPhase() == MolePhase.SUPPLY) e.tick();
        e.confirmHide(1, 1);
        e.attackHole(0, 1);
        assertEquals(MolePhase.RESOLVE_HIT, e.getPhase());
        assertEquals(AnimationVariant.WINE_FOX_TAIL_PULL, e.getResolveVariant());
        assertEquals(328, e.getRemainingTicks());
        while (e.getPhase() == MolePhase.RESOLVE_HIT) e.tick();
        assertEquals(MolePhase.HIDE_PHASE, e.getPhase());
        assertEquals(0, e.getAttackerSide());
        assertEquals(MoleRouletteGeometry.PODIUM_Y, MoleRouletteGeometry.roleHeight(e.getPhase(), e.getAttackerSide(), 0), 1e-6);
        assertEquals(MoleRouletteGeometry.FLOOR_Y, MoleRouletteGeometry.roleHeight(e.getPhase(), e.getAttackerSide(), 1), 1e-6);
    }

    @Test
    void hitPeekAndCounterContactsAlignForAllHolesAndFacings() {
        for (int yaw : new int[]{0, 90, 180, 270}) {
            for (int hole = 0; hole < 3; hole++) {
                double[] h = MoleRouletteGeometry.holeOffset(hole, yaw);
                // RESOLVE_HIT: hammer face lands squarely on hider's crown while body stays in shaft.
                double[] hitFace = MoleRouletteGeometry.hammer(hole, yaw, true, false, MoleAnimationTimeline.IMPACT);
                assertEquals(h[0], hitFace[0], 1e-6);
                assertEquals(MoleRouletteGeometry.HEAD, hitFace[1], 1e-6);
                assertEquals(h[1], hitFace[2], 1e-6);
                for (double height : new double[]{1.5, 1.8}) {
                    double[] peek = MoleRouletteGeometry.peek(hole, yaw, height, false, false, MoleAnimationTimeline.IMPACT);
                    assertEquals(h[0], peek[0], 1e-6);
                    assertEquals(MoleRouletteGeometry.HEAD, peek[1] + height, 1e-6);
                    assertTrue(peek[1] < MoleRouletteGeometry.DECK_Y, "lower body must stay in shaft");
                }
                // RESOLVE_MISS empty strike lands on near wooden rim.
                double[] missFace = MoleRouletteGeometry.hammer(hole, yaw, false, false, MoleAnimationTimeline.IMPACT);
                double rimDist = Math.hypot(missFace[0] - h[0], missFace[2] - h[1]);
                assertEquals(0.38, rimDist, 1e-6);
                assertEquals(MoleRouletteGeometry.DECK_Y + 0.05, missFace[1], 1e-6);

                // Flying kick (DODGE_TAUNT) reaches attacker chest within 0.35 blocks with forward leg & >65 deg scissor gap.
                double[] kick = MoleRouletteGeometry.counterContact(hole, (hole + 1) % 3, yaw,
                        AnimationVariant.DODGE_TAUNT, MoleAnimationTimeline.KICK_CONTACT);
                assertTrue(Math.hypot(kick[0], kick[2]) <= 0.35);
                assertEquals(MoleRouletteGeometry.CHEST, kick[1], 1e-6);
                MolePose kickPose = MolePose.sample(AnimationVariant.DODGE_TAUNT, false, false, false, null,
                        MoleAnimationTimeline.KICK_CONTACT);
                assertTrue(kickPose.rightLeg < -1.5F, "kicking leg must extend forward");
                assertTrue(Math.abs(kickPose.rightLeg - kickPose.leftLeg) > Math.toRadians(65.0),
                        "flying kick scissor split must exceed 65 deg");

                // Behind bonk (MAID_BONK) stands ~0.65 behind attacker opposite strike direction.
                int strike = (hole + 1) % 3;
                double[] sv = MoleRouletteGeometry.holeOffset(strike, yaw);
                double slen = Math.hypot(sv[0], sv[1]);
                double[] bonkPos = MoleRouletteGeometry.counterPosition(hole, strike, yaw,
                        AnimationVariant.MAID_BONK, MoleAnimationTimeline.COUNTER);
                assertEquals(-0.65 * sv[0] / slen, bonkPos[0], 1e-6);
                assertEquals(-0.65 * sv[1] / slen, bonkPos[2], 1e-6);

                // Wine fox tail whip sweeps across attacker torso height at WHIP_CONTACT.
                double[] whip = MoleRouletteGeometry.counterContact(hole, strike, yaw,
                        AnimationVariant.WINE_FOX_TAIL_WHIP, MoleAnimationTimeline.WHIP_CONTACT);
                assertTrue(Math.hypot(whip[0], whip[2]) <= 0.35);
                assertEquals(MoleRouletteGeometry.CHEST, whip[1], 1e-6);
                MolePose whipPose = MolePose.sample(AnimationVariant.WINE_FOX_TAIL_WHIP, false, false, false, null,
                        MoleAnimationTimeline.WHIP_CONTACT);
                assertEquals(0.0F, whipPose.tail, 1e-5F);
            }
        }
    }

    @Test
    void resolveHitShockThenHoldHeadReaction() {
        MolePose shock = MolePose.sample(AnimationVariant.STANDARD, true, true, false, null,
                MoleAnimationTimeline.RELEASE);
        MolePose dizzy = MolePose.sample(AnimationVariant.STANDARD, true, true, false, null,
                MoleAnimationTimeline.RELEASE + 20);
        assertTrue(shock.right < dizzy.right, "shock should throw hands higher before holding head");
        assertTrue(shock.roll < dizzy.roll, "shock should open arms wider before cradling head");
    }

    @Test
    void maidDialogueMatchesRoleAndNeverMixesMissWithCounter() {
        assertEquals("hit_landed", MoleAnimationTimeline.reaction(true, 1, 1));
        assertEquals("hit_taken", MoleAnimationTimeline.reaction(true, 0, 1));
        assertEquals("miss", MoleAnimationTimeline.reaction(false, 1, 1));
        assertEquals("counter", MoleAnimationTimeline.reaction(false, 0, 1));
    }

    @Test
    void matchEndClearsTransientRoundBuffs() {
        MoleRouletteEngine e = new MoleRouletteEngine(new Random(5L));
        e.startMatch(MoleGameMode.PVP, 0);
        while (e.getPhase() == MolePhase.SUPPLY) e.tick();
        e.setHpForTest(1, 2);
        e.grantItemForTest(0, MoleItemType.HEAVY_MALLET);
        int slot = e.getItems(0).size() - 1;
        e.confirmHide(1, 0);
        assertEquals(MoleRouletteEngine.ActionResult.OK, e.useItem(0, slot, -1));
        assertTrue(e.isHeavyMalletActive());
        e.attackHole(0, 0);
        while (e.getPhase() == MolePhase.RESOLVE_HIT) e.tick();
        assertEquals(MolePhase.MATCH_END, e.getPhase());
        assertFalse(e.createView(0).heavyMalletActive);
        assertFalse(e.createView(1).substituteVisibleToViewer);
    }

    @Test
    void sfxBitmaskDeduplicatesCapsVolumeBansForbiddenAndCoversAllItemsAndFling() {
        MoleFlight wall = new MoleFlight(0, 2.0, -3.0, 0, 1, 0.8, 110, 1.0);
        MoleFlight ground = new MoleFlight(0, 0.01, -5.0, 0, 0, 0.0, 110, 8.0);
        MoleFlight foxWall = new MoleFlight(0, 2.0, -3.5, 0, 1, 0.9, 126, 1.0,
                MoleAnimationTimeline.FLING, MoleAnimationTimeline.FOX_LAND, 1.32, MoleRouletteGeometry.FOX_SPIN_ENTITY_Y, 0.0);
        MoleFlight foxGround = new MoleFlight(0, 0.01, -5.0, 0, 0, 0.0, 126, 8.0,
                MoleAnimationTimeline.FLING, MoleAnimationTimeline.FOX_LAND, 1.32, MoleRouletteGeometry.FOX_SPIN_ENTITY_Y, 0.0);
        List<MoleRouletteSfx> sequences = new ArrayList<>();
        sequences.add(new MoleRouletteSfx(true, AnimationVariant.STANDARD, false, false, false, null));
        sequences.add(new MoleRouletteSfx(true, AnimationVariant.STANDARD, true, true, false, null));
        sequences.add(new MoleRouletteSfx(true, AnimationVariant.DOLL_SWAP, false, false, false, null));
        sequences.add(new MoleRouletteSfx(true, AnimationVariant.WINE_FOX_TAIL_PULL, false, false, false, foxWall));
        sequences.add(new MoleRouletteSfx(true, AnimationVariant.WINE_FOX_TAIL_PULL, false, false, false, foxGround));
        sequences.add(new MoleRouletteSfx(false, AnimationVariant.DODGE_TAUNT, false, false, false, ground));
        sequences.add(new MoleRouletteSfx(false, AnimationVariant.MAID_BONK, false, true, false, wall));
        sequences.add(new MoleRouletteSfx(false, AnimationVariant.WINE_FOX_TAIL_WHIP, false, false, false, ground));
        sequences.add(new MoleRouletteSfx(true, AnimationVariant.STANDARD, false, false, true, null));

        MoleRouletteEngine.EventKind[] itemKinds = {
                MoleRouletteEngine.EventKind.ITEM_MAGNIFY,
                MoleRouletteEngine.EventKind.ITEM_BOARD,
                MoleRouletteEngine.EventKind.ITEM_MALLET,
                MoleRouletteEngine.EventKind.ITEM_DECOY_BELL,
                MoleRouletteEngine.EventKind.ITEM_SUBSTITUTE,
                MoleRouletteEngine.EventKind.ITEM_HELMET,
                MoleRouletteEngine.EventKind.ITEM_CARROT
        };
        for (MoleRouletteEngine.EventKind kind : itemKinds) {
            MoleRouletteSfx item = new MoleRouletteSfx(kind);
            assertFalse(item.getCues().isEmpty(), "Missing SFX for " + kind);
            sequences.add(item);
        }

        // Verify Wine Fox tail pull includes 12 accelerating sweeps, FLING whoosh, landing SFX, and ZERO vanilla TLM cries.
        MoleRouletteSfx pullGround = new MoleRouletteSfx(true, AnimationVariant.WINE_FOX_TAIL_PULL, false, false, false, foxGround);
        Set<String> pullIds = new HashSet<>();
        List<Integer> sweepTicks = new ArrayList<>();
        float lastSweepPitch = 0.0F;
        for (MoleRouletteSfx.Cue c : pullGround.getCues()) {
            pullIds.add(c.sound);
            assertFalse(c.sound.startsWith("touhou_little_maid:"), "vanilla TLM cry must not leak into MoleRouletteSfx: " + c.sound);
            if ("entity.player.attack.sweep".equals(c.sound)) {
                sweepTicks.add(c.tick);
                assertTrue(c.volume <= 0.50F, "spin sweep volume must stay <= 0.50F: " + c.volume);
                assertTrue(c.pitch > lastSweepPitch, "spin sweep pitch must ascend");
                lastSweepPitch = c.pitch;
            }
        }
        assertEquals(12, sweepTicks.size(), "expected 12 accelerating half-turn sweeps for 6.25-turn spin");
        int firstGap = sweepTicks.get(1) - sweepTicks.get(0);
        int lastGap = sweepTicks.get(sweepTicks.size() - 1) - sweepTicks.get(sweepTicks.size() - 2);
        assertTrue(lastGap < firstGap, "sweep SFX spacing must tighten as spin accelerates: firstGap=" + firstGap + " lastGap=" + lastGap);
        assertTrue(pullIds.contains("entity.firework_rocket.launch"));
        assertTrue(pullIds.contains("block.mud.fall"));

        MoleRouletteSfx pullWall = new MoleRouletteSfx(true, AnimationVariant.WINE_FOX_TAIL_PULL, false, false, false, foxWall);
        Set<String> wallIds = new HashSet<>();
        for (MoleRouletteSfx.Cue c : pullWall.getCues()) wallIds.add(c.sound);
        assertTrue(wallIds.contains("block.stone.break"));
        assertTrue(wallIds.contains("block.sand.step"));

        for (MoleRouletteSfx sfx : sequences) {
            int total = sfx.getCues().size();
            for (MoleRouletteSfx.Cue cue : sfx.getCues()) {
                assertTrue(cue.volume > 0.0F && cue.volume <= 0.65F, "volume out of range: " + cue.sound + "=" + cue.volume);
                assertFalse(cue.sound.contains("challenge_complete"), "forbidden sound: " + cue.sound);
                assertFalse(cue.sound.isEmpty());
            }
            List<MoleRouletteSfx.Cue> fired = new ArrayList<>();
            for (int t = 0; t <= MoleAnimationTimeline.PULL_END + 10; t++) {
                sfx.advance(t, fired::add);
                sfx.advance(t, fired::add);
            }
            assertEquals(total, fired.size());
        }

        MoleRouletteSfx late = new MoleRouletteSfx(true, AnimationVariant.STANDARD, false, false, false, null);
        List<MoleRouletteSfx.Cue> lateFired = new ArrayList<>();
        assertTrue(late.advance(100, lateFired::add));
        assertTrue(lateFired.isEmpty());
    }

    @Test
    void powerCurvesAnticipationSnapHitstopAndHeavyMalletDiff() {
        // Normal vs heavy mallet anticipation hold, 3-tick snap, and +2 tick heavy hitstop.
        assertEquals(0.0F, MoleRouletteGeometry.hammerReach(MoleAnimationTimeline.HIT_SNAP, false), 1e-5F);
        assertEquals(0.0F, MoleRouletteGeometry.hammerReach(MoleAnimationTimeline.HIT_SNAP, true), 1e-5F);
        assertTrue(MoleRouletteGeometry.hammerReach(MoleAnimationTimeline.HIT_SNAP + 1.5F, false) > 0.0F);
        assertEquals(1.0F, MoleRouletteGeometry.hammerReach(MoleAnimationTimeline.IMPACT, false), 1e-5F);
        assertEquals(1.0F, MoleRouletteGeometry.hammerReach(MoleAnimationTimeline.RELEASE, false), 1e-5F);
        assertEquals(1.0F, MoleRouletteGeometry.hammerReach(MoleAnimationTimeline.RELEASE_HEAVY, true), 1e-5F);
        assertEquals(MoleAnimationTimeline.RELEASE + 2, MoleAnimationTimeline.RELEASE_HEAVY);
        assertTrue(MoleRouletteGeometry.hammerReach(MoleAnimationTimeline.RELEASE_HEAVY, false) < 1.0F);

        MolePose normalWind = MolePose.sample(AnimationVariant.STANDARD, true, false, false, null, MoleAnimationTimeline.HIT_HOLD, false);
        MolePose heavyWind = MolePose.sample(AnimationVariant.STANDARD, true, false, false, null, MoleAnimationTimeline.HIT_HOLD, true);
        assertTrue(heavyWind.torso < normalWind.torso, "heavy mallet should wind torso further back");
        MolePose normalHit = MolePose.sample(AnimationVariant.STANDARD, true, false, false, null, MoleAnimationTimeline.IMPACT, false);
        MolePose heavyHit = MolePose.sample(AnimationVariant.STANDARD, true, false, false, null, MoleAnimationTimeline.IMPACT, true);
        assertTrue(heavyHit.torso > normalHit.torso, "heavy mallet should drive torso deeper into slam");

        // Hitstop micro-vibration stays bounded <= 0.06 blocks and vanishes outside hold window.
        float[] zeroJit = MoleAnimationTimeline.hitstopJitter(5, MoleAnimationTimeline.IMPACT, 6, true);
        assertEquals(0.0F, zeroJit[0]);
        assertEquals(0.0F, zeroJit[1]);
        assertEquals(0.0F, zeroJit[2]);
        float maxNorm = 0.0F, maxHeavy = 0.0F;
        for (double t = MoleAnimationTimeline.IMPACT; t < MoleAnimationTimeline.RELEASE_HEAVY; t += 0.25) {
            float[] jn = MoleAnimationTimeline.hitstopJitter(t, MoleAnimationTimeline.IMPACT, 6, false);
            float[] jh = MoleAnimationTimeline.hitstopJitter(t, MoleAnimationTimeline.IMPACT, 8, true);
            for (int k = 0; k < 3; k++) {
                maxNorm = Math.max(maxNorm, Math.abs(jn[k]));
                maxHeavy = Math.max(maxHeavy, Math.abs(jh[k]));
            }
        }
        assertTrue(maxNorm > 0.02F && maxNorm <= 0.06F);
        assertTrue(maxHeavy > maxNorm && maxHeavy <= 0.06F);

        // WINE_FOX_TAIL_WHIP: 13t full-tail showcase -> 9t readable >155 deg sweep -> 8t hitstop -> subtle trailing arc.
        assertTrue(MoleAnimationTimeline.WHIP_HOLD - MoleAnimationTimeline.WHIP_WINDUP >= 12);
        assertTrue(MoleAnimationTimeline.WHIP_CONTACT - MoleAnimationTimeline.WHIP_SNAP >= 8);
        assertTrue(MoleAnimationTimeline.WHIP_LAUNCH - MoleAnimationTimeline.WHIP_CONTACT >= 7);
        MolePose whipHold = MolePose.sample(AnimationVariant.WINE_FOX_TAIL_WHIP, false, false, false, null, MoleAnimationTimeline.WHIP_HOLD - 1);
        MolePose whipSnapEnd = MolePose.sample(AnimationVariant.WINE_FOX_TAIL_WHIP, false, false, false, null, MoleAnimationTimeline.WHIP_CONTACT);
        assertTrue(whipHold.torsoYaw <= -1.15F && whipHold.torsoYaw >= -1.42F, "whip coil yaw=" + whipHold.torsoYaw);
        assertTrue(whipSnapEnd.torsoYaw - whipHold.torsoYaw > Math.PI, "whip torso snap must exceed 180 deg");
        assertEquals(1.0F, whipSnapEnd.tailWhipActive, 1e-4F);
        assertEquals(1.0F, whipHold.tailFlatten, 1e-4F, "tail must be straightened horizontally during showcase");
        assertEquals(0.0F, whipSnapEnd.tail, 1e-5F, "real tail chain must be used, never fake tail bone");
        float seg0Early = Math.abs(MoleAnimationTimeline.tailWhipSegmentAngle(0, MoleAnimationTimeline.WHIP_SNAP + 3.0)
                - MoleAnimationTimeline.tailWhipSegmentAngle(0, MoleAnimationTimeline.WHIP_SNAP));
        float seg3Early = Math.abs(MoleAnimationTimeline.tailWhipSegmentAngle(3, MoleAnimationTimeline.WHIP_SNAP + 3.0)
                - MoleAnimationTimeline.tailWhipSegmentAngle(3, MoleAnimationTimeline.WHIP_SNAP));
        assertTrue(seg0Early > seg3Early, "root tail segment must whip ahead of distal segment");
        float seg0Sweep = MoleAnimationTimeline.tailWhipSegmentAngle(0, MoleAnimationTimeline.WHIP_CONTACT)
                - MoleAnimationTimeline.tailWhipSegmentAngle(0, MoleAnimationTimeline.WHIP_SNAP);
        assertTrue(Math.toDegrees(seg0Sweep) > 155.0, "tail whip sweep must exceed 155 deg, got " + Math.toDegrees(seg0Sweep));
        assertEquals(0.0F, MoleAnimationTimeline.tailWhipArcAlpha(MoleAnimationTimeline.WHIP_SNAP - 2), 1e-5F);
        assertTrue(MoleAnimationTimeline.tailWhipArcAlpha(MoleAnimationTimeline.WHIP_CONTACT) > 0.25F
                && MoleAnimationTimeline.tailWhipArcAlpha(MoleAnimationTimeline.WHIP_CONTACT) <= 0.45F,
                "trailing arc must stay subtle & translucent so real tail remains protagonist");
        assertEquals(0.0F, MoleAnimationTimeline.tailWhipArcAlpha(MoleAnimationTimeline.WHIP_ARC_END + 1), 1e-5F);

        // DODGE_TAUNT Rider Kick: 7t crouch/leap -> 10t flying kick dash -> 8t chest hitstop -> -58..-66 deg lean-back.
        assertTrue(MoleAnimationTimeline.KICK_CROUCH_END - MoleAnimationTimeline.EMERGE >= 6);
        assertTrue(MoleAnimationTimeline.KICK_CONTACT - MoleAnimationTimeline.KICK_SNAP >= 9);
        assertTrue(MoleAnimationTimeline.KICK_LAUNCH - MoleAnimationTimeline.KICK_CONTACT >= 7);
        MolePose crouch = MolePose.sample(AnimationVariant.DODGE_TAUNT, false, false, false, null, MoleAnimationTimeline.KICK_CROUCH_END - 1);
        assertTrue(crouch.rightLeg <= -0.55F && crouch.leftLeg <= -0.55F);
        MolePose kick = MolePose.sample(AnimationVariant.DODGE_TAUNT, false, false, false, null, MoleAnimationTimeline.KICK_CONTACT);
        double leanDeg = Math.toDegrees(kick.torso);
        assertTrue(leanDeg <= -58.0 && leanDeg >= -66.0, "kick torso lean deg=" + leanDeg);
        assertTrue(Math.abs(kick.rightLeg - (-1.55F)) <= 0.05F, "kick rightLeg=" + kick.rightLeg);
        assertTrue(Math.toDegrees(Math.abs(kick.rightLeg - kick.leftLeg)) > 65.0,
                "scissor gap must exceed 65 deg, got " + Math.toDegrees(Math.abs(kick.rightLeg - kick.leftLeg)));
        MolePose kickVictim = MolePose.sample(AnimationVariant.DODGE_TAUNT, false, true, false, null, MoleAnimationTimeline.KICK_CONTACT + 2);
        assertTrue(kickVictim.torso < -0.4F, "victim torso must fold back during chest-kick hitstop");

        // MAID_BONK victim knee-buckle stagger across [COUNTER, BONK_STAGGER_END).
        MolePose stagger = MolePose.sample(AnimationVariant.MAID_BONK, false, true, false, null, MoleAnimationTimeline.COUNTER + 1.5F);
        assertTrue(stagger.rightLeg < -0.5F && stagger.leftLeg < -0.5F);

        // Ease-Out high initial flight velocity and secondary impact bounce.
        MoleFlight flight = new MoleFlight(0, 0.01, -6.0, 0, 0, 0.0, 110, 8.0);
        double midZ = Math.abs(flight.at((flight.launchTick + flight.impact) * 0.5)[2]);
        assertTrue(midZ > 3.5, "ease-out flight must cover >50% distance in first half, midZ=" + midZ);
        assertEquals(0.0, flight.impactBounce(flight.impact - 1), 1e-6);
        assertTrue(Math.abs(flight.impactBounce(flight.impact + 1.5)) > 0.1);
        assertEquals(0.0, flight.impactBounce(flight.impact + 8), 1e-6);

        // Directional camera punch lasts 4..6 ticks and decays cleanly.
        assertEquals(0.0F, MoleAnimationTimeline.cameraPunch(MoleAnimationTimeline.IMPACT - 1, MoleAnimationTimeline.IMPACT, false));
        assertTrue(MoleAnimationTimeline.cameraPunch(MoleAnimationTimeline.IMPACT + 1, MoleAnimationTimeline.IMPACT, true) > 0.4F);
        assertEquals(0.0F, MoleAnimationTimeline.cameraPunch(MoleAnimationTimeline.IMPACT + 6, MoleAnimationTimeline.IMPACT, true));
    }

    private static double[] rotateZYX(double x, double y, double z, double rx, double ry, double rz) {
        double cx = Math.cos(rx), sx = Math.sin(rx);
        double cy = Math.cos(ry), sy = Math.sin(ry);
        double cz = Math.cos(rz), sz = Math.sin(rz);
        double x1 = x, y1 = cx * y - sx * z, z1 = sx * y + cx * z;
        double x2 = cy * x1 + sy * z1, y2 = y1, z2 = -sy * x1 + cy * z1;
        return new double[]{cz * x2 - sz * y2, sz * x2 + cz * y2, z2};
    }

    @Test
    void victoryPoseThreeModelRigMatrixSignsMalletScaleAndFinisherDialogueGuard() throws Exception {
        // Verify Vanilla / Bedrock (+Y down, right arm -X) and Gecko (+Y up, right arm +X) V-cheer & straight legs.
        for (int t = 0; t <= MoleAnimationTimeline.FINALE; t += 2) {
            MolePose w = MolePose.sample(AnimationVariant.STANDARD, true, false, true, null, t);
            assertTrue(w.hop >= 0.0F && w.hop <= 0.16F);
            assertTrue(w.rightLeg >= -0.15F && w.rightLeg <= 0.0F, "winner rightLeg must stay straight, got " + w.rightLeg);
            assertTrue(w.leftLeg >= -0.15F && w.leftLeg <= 0.0F, "winner leftLeg must stay straight, got " + w.leftLeg);

            // Bedrock/Vanilla (+Y down, right arm pivot on -X, left on +X).
            double[] brRightArm = rotateZYX(0, 1, 0, w.right, w.yaw, w.roll);
            double[] brLeftArm = rotateZYX(0, 1, 0, w.left, -w.yaw, -w.roll);
            assertTrue(brRightArm[1] < -0.90 && brRightArm[0] < -0.25 && Math.abs(brRightArm[2]) < 0.08,
                    "Bedrock right arm must point straight UP and slightly OUTWARD (-X): " + Arrays.toString(brRightArm));
            assertTrue(brLeftArm[1] < -0.90 && brLeftArm[0] > 0.25 && Math.abs(brLeftArm[2]) < 0.08,
                    "Bedrock left arm must point straight UP and slightly OUTWARD (+X): " + Arrays.toString(brLeftArm));
            double[] brRightLeg = rotateZYX(0, 1, 0, MolePose.axis(0, w.rightLeg, false, false), 0, 0);
            assertTrue(brRightLeg[1] > 0.98, "Bedrock winner leg must stay nearly vertical down (no kneel)");

            // GeckoLib (+Y up, GeoBuilder negates pivot.x -> right arm pivot on +X, left on -X).
            double[] geoRightArm = rotateZYX(0, -1, 0, -w.right, -w.yaw, w.roll);
            double[] geoLeftArm = rotateZYX(0, -1, 0, -w.left, w.yaw, -w.roll);
            assertTrue(geoRightArm[1] > 0.90 && geoRightArm[0] > 0.25 && Math.abs(geoRightArm[2]) < 0.08,
                    "Gecko right arm must point straight UP and slightly OUTWARD (+X): " + Arrays.toString(geoRightArm));
            assertTrue(geoLeftArm[1] > 0.90 && geoLeftArm[0] < -0.25 && Math.abs(geoLeftArm[2]) < 0.08,
                    "Gecko left arm must point straight UP and slightly OUTWARD (-X): " + Arrays.toString(geoLeftArm));
            double[] geoRightLeg = rotateZYX(0, -1, 0, MolePose.axis(0, w.rightLeg, true, false), 0, 0);
            assertTrue(geoRightLeg[1] < -0.98, "Gecko winner leg must stay nearly vertical down (no kneel)");
        }
        // Proportional handheld mallet scale.
        assertTrue(io.github.hiroaaaa.ballsports.moleroulette.client.MoleRouletteRenderer.FINALE_MALLET_SCALE >= 0.38F
                && io.github.hiroaaaa.ballsports.moleroulette.client.MoleRouletteRenderer.FINALE_MALLET_SCALE <= 0.46F);

        // Verify KO blows no longer suppress resolve voices while VICTORY/DEFEAT stay CRITICAL.
        Path be = Paths.get("src/main/java/io/github/hiroaaaa/ballsports/moleroulette/MoleRouletteBlockEntity.java");
        if (!Files.exists(be)) be = Paths.get("common").resolve(be);
        String beSrc = new String(Files.readAllBytes(be), StandardCharsets.UTF_8);
        assertFalse(beSrc.contains("if (!isKo)"), "KO blow must allow resolve hit/tail voices");
        assertFalse(beSrc.contains("if (!(isKo && \"hit_landed\".equals(line)))"), "old partial KO guard must be gone");
    }

    @Test
    void flyingKickSideCameraPerpendicularWallFlipAndOuterSkinSync() throws Exception {
        double maxAbsDot = 0.0;
        for (int yaw : new int[]{0, 90, 180, 270}) {
            for (int hole = 0; hole < 3; hole++) {
                double[] h = MoleRouletteGeometry.holeOffset(hole, yaw);
                double hLen = Math.hypot(h[0], h[1]);
                double sdx = -h[0] / hLen, sdz = -h[1] / hLen;
                double[] kickerPos = MoleRouletteGeometry.counterPosition(hole, (hole + 1) % 3, yaw,
                        AnimationVariant.DODGE_TAUNT, MoleAnimationTimeline.KICK_CONTACT);
                double[][] cands = MoleRouletteGeometry.kickSideCamera(hole, yaw, kickerPos, 4.0);
                double[] focus = cands[0], eyeA = cands[1], eyeB = cands[2];
                // Primary sideA strictly perpendicular to strike line.
                double dxA = eyeA[0] - focus[0], dzA = eyeA[2] - focus[2];
                double lenA = Math.hypot(dxA, dzA);
                double dotA = Math.abs((dxA / lenA) * sdx + (dzA / lenA) * sdz);
                maxAbsDot = Math.max(maxAbsDot, dotA);
                assertTrue(dotA < 0.25, "sideA not perpendicular: dot=" + dotA);
                assertTrue(lenA >= 3.6 && lenA <= 4.4, "sideA dist out of 3.6..4.4: " + lenA);
                assertTrue(eyeA[1] >= MoleRouletteGeometry.DECK_Y + 1.25 && eyeA[1] <= MoleRouletteGeometry.DECK_Y + 1.50);

                // When sideA is blocked by a wall, chooseSideCamera MUST flip directly to opposite 90-deg sideB!
                double[] flipped = MoleRouletteGeometry.chooseSideCamera(cands, pt ->
                        Math.hypot(pt[0] - eyeA[0], pt[2] - eyeA[2]) > 0.5);
                assertArrayEquals(eyeB, flipped, 1e-6);
                double dxB = flipped[0] - focus[0], dzB = flipped[2] - focus[2];
                double lenB = Math.hypot(dxB, dzB);
                double dotB = Math.abs((dxB / lenB) * sdx + (dzB / lenB) * sdz);
                maxAbsDot = Math.max(maxAbsDot, dotB);
                assertTrue(dotB < 0.25, "flipped sideB not perpendicular: dot=" + dotB);
                assertTrue((dxA * dxB + dzA * dzB) < 0.0, "sideB must be on opposite side of strike axis");

                // When ALL side candidates are obstructed, chooseSideCamera must stay low (never overhead God view).
                double[][] extKick = MoleRouletteGeometry.kickCameraCandidates(hole, yaw, kickerPos);
                double[] fallback = MoleRouletteGeometry.chooseSideCamera(extKick, pt -> false);
                assertTrue(fallback[1] <= MoleRouletteGeometry.DECK_Y + 1.50,
                        "kick fallback must never escalate overhead: " + (fallback[1] - MoleRouletteGeometry.DECK_Y));

                // Wine Fox tail whip sweep camera must stay low (DECK_Y + 1.55..1.85, pitch 12..18 deg).
                double[][] wc = MoleRouletteGeometry.whipCameraCandidates(hole, yaw);
                double wLift = wc[1][1] - MoleRouletteGeometry.DECK_Y;
                assertTrue(wLift >= 1.55 && wLift <= 1.85, "whip camera height above deck=" + wLift);
                double wDist = Math.hypot(wc[1][0] - wc[0][0], wc[1][2] - wc[0][2]);
                assertTrue(wDist >= 3.8 && wDist <= 4.3, "whip camera dist=" + wDist);
                double wPitch = Math.toDegrees(Math.atan2(wc[1][1] - wc[0][1], wDist));
                assertTrue(wPitch >= 12.0 && wPitch <= 18.0, "whip sweep pitch deg=" + wPitch);
            }
        }
        System.out.println("KICK_SIDE_CAM maxAbsDot=" + maxAbsDot);

        // Verify PlayerEntityModelMixin syncs ALL 6 outer skin layers immediately after modifying inner bones.
        Path mixin = Paths.get("src/main/java/io/github/hiroaaaa/ballsports/mixin/PlayerEntityModelMixin.java");
        if (!Files.exists(mixin)) mixin = Paths.get("common").resolve(mixin);
        String src = new String(Files.readAllBytes(mixin), StandardCharsets.UTF_8);
        for (String call : new String[]{
                "model.hat.copyTransform(model.head);",
                "model.jacket.copyTransform(model.body);",
                "model.rightSleeve.copyTransform(model.rightArm);",
                "model.leftSleeve.copyTransform(model.leftArm);",
                "model.rightPants.copyTransform(model.rightLeg);",
                "model.leftPants.copyTransform(model.leftLeg);"}) {
            assertTrue(src.contains(call), "Missing outer-layer sync: " + call);
        }
        assertTrue(src.contains("model.body.setAngles(pose.bodyRotX, pose.bodyRotY, pose.bodyRotZ);"));
    }

    @Test
    void counterTargetsOriginalHiderAndDrivesActualChain() {
        for (int mask : new int[]{2, 3}) {
            for (int attacker = 0; attacker < (mask == 2 ? 1 : 2); attacker++) {
                MoleRouletteEngine engine = new MoleRouletteEngine(new Random(51));
                engine.startMatch(mask == 2 ? MoleGameMode.PVM : MoleGameMode.MVM, attacker);
                engine.setWineFoxMask(mask);
                while (engine.getPhase() == MolePhase.SUPPLY) engine.tick();
                engine.confirmHide(1-attacker, 0);
                engine.attackHole(attacker, 1);
                assertEquals(MolePhase.RESOLVE_MISS, engine.getPhase());
                AnimationVariant variant = engine.getResolveVariant();
                assertEquals(AnimationVariant.WINE_FOX_TAIL_WHIP, variant);
                int victim = 80 + attacker, fox = 81 - attacker;
                assertTrue(MoleRouletteClientAnimator.needsTailPose(fox, variant, false, victim, fox));
                assertFalse(MoleRouletteClientAnimator.needsTailPose(victim, variant, false, victim, fox));
                assertFalse(MoleRouletteClientAnimator.needsTailPose(82, variant, false, victim, fox));
            }
        }
        java.util.Map<String, String> parents = new java.util.LinkedHashMap<>();
        String parent = "AllBody";
        for (String name : Arrays.asList("MTail","Tail","Tail2","Tail3","Tail4","Tail5","Tail6","Tail7")) {
            parents.put(name, parent);
            parent = name;
        }
        for (boolean gecko : new boolean[]{false,true}) {
            double[] prev = new double[8];
            for (int tick : new int[]{WHIP_HOLD, WHIP_SNAP, WHIP_SNAP+4, WHIP_CONTACT}) {
                MolePose pose = MolePose.sample(AnimationVariant.WINE_FOX_TAIL_WHIP,false,false,false,null,tick);
                assertTrue(Math.abs(pose.right) < .6 && Math.abs(pose.left) < .6 && pose.elbow < -.3);
                double angle = 0;
                int index = 0;
                for (String name : parents.keySet()) {
                    assertTrue(MoleMaidAnimHook.isTailBoneName(name));
                    int depth = MoleMaidAnimHook.tailDepth(name, parents.keySet(), parents::get);
                    assertEquals(index++, depth);
                    float local = MolePose.axis(0,tailWhipLocalYaw(depth,pose.tailWhipTime),gecko,false);
                    assertNotEquals(0F, local);
                    angle += local;
                    if (tick == WHIP_HOLD) prev[depth] = angle;
                    if (tick == WHIP_SNAP+4 && depth > 0) assertTrue(Math.abs(local) > .05);
                    if (tick == WHIP_CONTACT) assertTrue(Math.abs(angle-prev[depth]) > Math.toRadians(160));
                }
            }
        }
        assertEquals(-75, whipBodyYaw(WHIP_HOLD), .001);
        assertTrue(whipBodyYaw(WHIP_CONTACT)-whipBodyYaw(WHIP_SNAP) > 180);
    }

    @Test
    void winnerGripAndHeadStayOutsideSkullAcrossEntireCheer() {
        for (float tick = 0; tick <= FINALE; tick += .25F) {
            MolePose pose = MolePose.sample(AnimationVariant.STANDARD,false,false,true,null,tick);
            for (double distance : new double[]{PALM, PALM + FINALE_MALLET_SCALE * 10.125 / 16}) {
                double[] offset = rotateZYX(0,distance,0,pose.right,pose.yaw,pose.roll);
                double worldX = -5.0/16 + offset[0];
                double worldY = 2.0/16 + offset[1];
                assertTrue(worldX < -0.40, "grip/mallet must clear skull half-width 0.25: x=" + worldX);
                assertTrue(worldY < -0.20, "arm must point sharply upward: y=" + worldY);
                assertTrue(Math.abs(offset[2]) < 0.06, "arm must stay pure vertical with no forward lean: z=" + offset[2]);
            }
        }
    }

    @Test
    void winefoxTailSevenPivotMeetsChestDuringHitstop() {
        // Local Y/Z deltas from MTail to Tail7 at the winefox model's 0.65 scale.
        double[][] offsets = {{0,0},{-2.02479,4.75917},{-3.575,.175},{-11.225,5.775},
                {-.5,1.5},{0,3},{.49998,2.75004}};
        for (float tick = WHIP_CONTACT; tick < WHIP_LAUNCH; tick += .25F) {
            double[] tip = {0,0,0};
            for (int i = offsets.length-1; i >= 0; i--) {
                tip = rotateZYX(tip[0],tip[1]+offsets[i][0],tip[2]+offsets[i][1],
                        -MoleMaidAnimHook.whipPitch(i,tick), -tailWhipLocalYaw(i,tick), 0);
            }
            double toCenter = Math.hypot(1.04,.42);
            double angle = Math.toRadians(180 - whipBodyYaw(tick));
            double dx = tip[0]*.65/16 + toCenter*Math.sin(angle);
            double dz = (tip[2]+1.63069)*.65/16 - toCenter*Math.cos(angle);
            assertTrue(Math.hypot(dx,dz) < .16);
            assertEquals(1.04,MoleRouletteGeometry.FOX_MODEL_HIPS_Y+tip[1]*.65/16,.08);
        }
    }

    private static double[] worldTip(int hole, int facing, float tick, boolean gecko) {
        // Start at the distal face of Tail7's rotated cube, then apply each pivot in reverse order.
        double[] tip = rotateZYX(0,.11851,-.81952,Math.toRadians(-14.5),0,0);
        tip[1] += .50002;
        tip[2] += 2.24996;
        double[][] pivots = {{21.93221,1.63069},{21.93221,1.63069},{19.90742,6.38986},
                {16.33242,6.56486},{5.10742,12.33986},{4.60742,13.83986},
                {4.60742,16.83986},{5.1074,19.5899}};
        if (!gecko) tip[1] *= -1;
        for (int i=7; i>=0; i--) {
            double pitch = MolePose.axis(0,MoleMaidAnimHook.whipPitch(i,tick),gecko,false);
            double yaw = MolePose.axis(0,tailWhipLocalYaw(i,tick),gecko,false);
            tip = rotateZYX(tip[0],tip[1],tip[2],pitch,yaw,0);
            tip[1] += (gecko ? 1 : -1)*(pivots[i][0] - (i == 0 ? 0 : pivots[i-1][0]));
            tip[2] += pivots[i][1] - (i == 0 ? 0 : pivots[i-1][1]);
        }
        // Vanilla Bedrock applies scale(-1,-1,1) before the entity yaw rotation.
        double scale = .65/16;
        double[] rotated = rotateZYX(tip[0]*scale*(gecko ? 1 : -1), tip[1]*scale*(gecko ? 1 : -1),
                tip[2]*scale,0,Math.toRadians(180-MoleRouletteGeometry.whipYaw(hole,facing,tick)),0);
        double[] feet = MoleRouletteGeometry.counterPosition(hole,(hole+1)%3,facing,AnimationVariant.WINE_FOX_TAIL_WHIP,tick);
        for (int i=0; i<3; i++) rotated[i] += feet[i];
        return rotated;
    }

    private static double dotXZ(double x, double z, double dx, double dz) {
        return (x*dx + z*dz)/(Math.hypot(x,z)*Math.hypot(dx,dz));
    }

    @Test
    void plantedPridePrecedesCoilAndKeepsHandsOutsideWaist() {
        assertEquals(50, WHIP_COIL - WHIP_PLANT);
        assertEquals(IMPACT,WHIP_EMERGE);
        assertTrue(MoleRouletteGeometry.counterPosition(0,1,0,AnimationVariant.WINE_FOX_TAIL_WHIP,
                WHIP_PLANT-3)[1] > MoleRouletteGeometry.PODIUM+.25);
        assertTrue(new MoleRouletteSfx(false, AnimationVariant.WINE_FOX_TAIL_WHIP,false,false,false,null)
                .getCues().stream().anyMatch(c -> c.tick == WHIP_PROUD && c.volume <= .65F));
        for (float t=WHIP_PROUD;t<=WHIP_COIL;t+=.25F) {
            MolePose p = MolePose.sample(AnimationVariant.WINE_FOX_TAIL_WHIP,false,false,false,null,t);
            assertTrue(Math.toDegrees(p.head) < -14 && Math.toDegrees(p.head) > -20);
            assertTrue(Math.toDegrees(p.torso) < -10 && Math.toDegrees(p.torso) > -16);
            assertTrue(p.roll > .6 && p.foreRoll < -p.roll && p.elbow < -.4 && p.shoulderBack > 0);
            for (boolean geo : new boolean[]{true,false}) {
                int down = geo ? -1 : 1;
                double[] fore = rotateZYX(0,down*7.31,0,down*p.elbow,0,p.foreRoll);
                double[] palm = rotateZYX(fore[0],fore[1]+down*5.51,fore[2],down*p.shoulderBack,0,p.roll);
                double wrist = 3.25-down*palm[0];
                assertTrue(wrist > 4.5 && wrist < 5.5);
                assertTrue(down*palm[1] > 9 && down*palm[1] < 11);
                assertTrue(Math.abs(palm[2]) < 2.2);
            }
            assertEquals(0,p.torsoYaw,.001);
            assertTrue(p.earDrop < 0);
            assertEquals(MoleRouletteGeometry.PODIUM,MoleRouletteGeometry.counterPosition(0,1,0,
                    AnimationVariant.WINE_FOX_TAIL_WHIP,t)[1],.001);
        }
        assertEquals(0,pride(WHIP_WINDUP));
    }

    @Test
    void painPersistsThroughPullImpactAndFinaleWithoutHiddenGate() {
        for (AnimationVariant v : new AnimationVariant[]{AnimationVariant.STANDARD,AnimationVariant.WINE_FOX_TAIL_PULL}) {
            int start = v.isWineFoxSpecial() ? GRAB : IMPACT;
            assertFalse(MolePose.hurting(v,true,true,false,start-1));
            for (int t=start;t<duration(true,v);t++) {
                MolePose p = MolePose.sample(v,true,true,false,null,t,true);
                assertTrue(p.earDrop > .9 && p.browTilt > .25 && p.pain == 1);
                assertFalse(MolePose.hurting(v,true,false,false,t));
            }
        }
        assertFalse(MolePose.hurting(AnimationVariant.DOLL_SWAP,true,true,false,IMPACT));
        MolePose loser = MolePose.sample(AnimationVariant.STANDARD,false,true,true,null,30);
        assertTrue(loser.head > .5 && loser.pain > .8 && loser.earDrop > .75);
        for (MoleMaidEmotion e : MoleMaidEmotion.values()) {
            assertEquals(e == MoleMaidEmotion.HIT_TAKEN || e == MoleMaidEmotion.TAIL_PULLED
                    || e == MoleMaidEmotion.DEFEAT, e.visibleWhileHidden());
        }
    }

    @Test
    void whipWorldTipBodyTrailAndActualFlightAgree() {
        for (boolean gecko : new boolean[]{true,false}) {
            double min = 1, oldMax = -1, minBody = 1, minArc = 1;
            for (int facing=0; facing<360; facing+=90) for (int hole=0; hole<3; hole++) {
                double[] a = worldTip(hole,facing,WHIP_CONTACT-1,gecko);
                double[] b = worldTip(hole,facing,WHIP_CONTACT,gecko);
                double vx = b[0]-a[0], vz = b[2]-a[2];
                double[] dir = MoleRouletteGeometry.whipTangent(hole,facing);
                double[] h = MoleRouletteGeometry.holeOffset(hole,facing);
                oldMax = Math.max(oldMax,dotXZ(vx,vz,-h[1],h[0]));
                assertTrue(dotXZ(vx,vz,dir[0],dir[1]) > .75);
                MoleFlight flight = MoleFlight.planFromDirection(dir[0],dir[1],.325,WHIP_END,
                        WHIP_LAUNCH,WHIP_LAND,0,3.01,0,new MoleFlight.Terrain() {
                    public MoleFlight.Cell cell(int x,int y,int z) {
                        return y < 0 ? MoleFlight.Cell.SOLID : MoleFlight.Cell.PASSABLE;
                    }
                    public boolean clear(double x,double y,double z) { return true; }
                });
                double[] step = flight.at(WHIP_LAUNCH+1);
                min = Math.min(min,dotXZ(vx,vz,step[0],step[2]));
                double[] feet = MoleRouletteGeometry.counterPosition(hole,(hole+1)%3,facing,
                        AnimationVariant.WINE_FOX_TAIL_WHIP,WHIP_CONTACT);
                minBody = Math.min(minBody,dotXZ(vx,vz,feet[2]-b[2],b[0]-feet[0]));
                double[] head = MoleRouletteGeometry.whipTrail(hole,facing,WHIP_CONTACT,0);
                double[] prev = MoleRouletteGeometry.whipTrail(hole,facing,WHIP_CONTACT-1,0);
                minArc = Math.min(minArc,dotXZ(vx,vz,head[0]-prev[0],head[2]-prev[2]));
                for (int i=0; i<=12; i++) {
                    double[] trail = MoleRouletteGeometry.whipTrail(hole,facing,WHIP_CONTACT,i/12F);
                    assertTrue((trail[0]+feet[0]-b[0])*vx+(trail[2]+feet[2]-b[2])*vz < 0);
                }
                double[][] cam = MoleRouletteGeometry.whipCameraCandidates(hole,facing);
                for (int i=1;i<=2;i++) assertTrue(Math.abs(dotXZ(vx,vz,
                        cam[i][0]-cam[0][0],cam[i][2]-cam[0][2])) < .3);
            }
            System.out.println("WHIP gecko="+gecko+" minFlight="+min+" oldMax="+oldMax+" body="+minBody+" arc="+minArc);
            assertTrue(min > .75 && minBody > .75 && minArc > .75 && oldMax < 0);
        }
    }

    @Test
    void whipPanoramaCoversBothActorsAndSweptTipEvenAfterFlipping() {
        double maxAngle = 0;
        for (int hole=0; hole<3; hole++) for (int yaw=0; yaw<360; yaw+=90) {
            double[][] shots = MoleRouletteGeometry.whipCameraCandidates(hole,yaw);
            assertTrue(shots.length >= 5);
            // A three-sided enclosure may leave only a single quadrant open.
            for (int quadrant=0; quadrant<4; quadrant++) {
                final double axis = Math.PI*quadrant/2;
                assertTrue(MoleRouletteGeometry.clearWhipCamera(shots, i ->
                        (shots[i][0]-shots[0][0])*Math.cos(axis)
                        + (shots[i][2]-shots[0][2])*Math.sin(axis) > 3.8*Math.cos(Math.PI/3)) > 0);
            }
            assertEquals(2, MoleRouletteGeometry.clearWhipCamera(shots, i -> i != 1));
            assertEquals(-1, MoleRouletteGeometry.clearWhipCamera(shots, i -> false));
            double[] focus = shots[0];
            assertEquals(MoleRouletteGeometry.DECK_Y + 0.85, focus[1], 1e-6);
            for (int i=1; i<shots.length; i++) {
                double[] eye = shots[i];
                double dx=focus[0]-eye[0], dy=focus[1]-eye[1], dz=focus[2]-eye[2];
                double horiz = Math.hypot(dx,dz);
                assertTrue(horiz>=3.8 && horiz<=4.3, "horiz=" + horiz);
                double height = eye[1] - MoleRouletteGeometry.DECK_Y;
                assertTrue(height >= 1.55 && height <= 1.85, "height=" + height);
                double pitch = Math.toDegrees(Math.atan2(eye[1] - focus[1], horiz));
                assertTrue(pitch >= 10.5 && pitch <= 18.0, "pitch=" + pitch);
                for (float tick=WHIP_EMERGE; tick<=WHIP_LAUNCH; tick+=.5F) {
                    double[] fox = MoleRouletteGeometry.counterPosition(hole,hole,yaw,AnimationVariant.WINE_FOX_TAIL_WHIP,tick);
                    double[] tip = MoleRouletteGeometry.whipTip(hole,yaw,tick);
                    for (double[] point : new double[][]{{0,4,0}, {fox[0],fox[1]+1,fox[2]},
                            {fox[0]+tip[0],fox[1]+tip[1],fox[2]+tip[2]}}) {
                        // While the actor is still hidden, frame the aperture at the deck surface.
                        double visibleY = tick < EMERGE ? Math.max(point[1],MoleRouletteGeometry.DECK_Y) : point[1];
                        double x=point[0]-eye[0], y=visibleY-eye[1], z=point[2]-eye[2];
                        double dot=(x*dx+y*dy+z*dz)/Math.sqrt((x*x+y*y+z*z)*(dx*dx+dy*dy+dz*dz));
                        maxAngle=Math.max(maxAngle,Math.toDegrees(Math.acos(Math.min(1,dot))));
                        assertTrue(dot > Math.cos(Math.toRadians(36)), "tick="+tick+" angle="+maxAngle);
                    }
                }
            }
        }
        System.out.println("WHIP_PANORAMA maxAngle="+maxAngle);
    }

    @Test
    void hitCelebrationPoseSkullClearanceWineFoxDetailsAndKoGuard() throws Exception {
        assertTrue(HIT_END <= 90, "HIT_END must be <= 90 ticks, got " + HIT_END);
        assertTrue(HIT_CELEBRATE_END - HIT_CELEBRATE_START >= 40 && HIT_CELEBRATE_END - HIT_CELEBRATE_START <= 44,
                "Celebration window should be ~40..44 ticks, got " + (HIT_CELEBRATE_END - HIT_CELEBRATE_START));

        for (boolean heavy : new boolean[]{false, true}) {
            int start = hitCelebrateStart(heavy);
            int end = HIT_CELEBRATE_END;
            float maxHop = 0.0F;
            float maxTailWag = 0.0F;
            float minEarDrop = 0.0F;
            float minPitch = 99.0F, maxPitch = -99.0F;
            float minRollAbs = 99.0F, maxRollAbs = -99.0F;
            float minElbow = 99.0F, maxElbow = -99.0F;
            for (float t = start + 4; t <= end - 5; t += 0.5F) {
                MolePose atk = MolePose.sample(AnimationVariant.STANDARD, true, false, false, null, t, heavy, false);
                MolePose vic = MolePose.sample(AnimationVariant.STANDARD, true, true, false, null, t, heavy, false);
                assertTrue(atk.hitCelebrating, "attacker must celebrate at t=" + t + " heavy=" + heavy);
                assertTrue(atk.happy > 0.9F, "happy flag must be active at t=" + t);
                assertJointBounds(atk, "hitCel atk t=" + t, true);
                // Pure vertical overhead V-cheer (-3.18..-3.08 rad) with gentle outward splay (0.26..0.38 rad) and straight elbows.
                assertTrue(atk.right >= -3.18F && atk.right <= -3.08F, "right arm overhead pitch out of range: " + atk.right);
                assertTrue(atk.left >= -3.18F && atk.left <= -3.08F, "left arm overhead pitch out of range: " + atk.left);
                assertTrue(Math.abs(atk.roll) >= 0.26F && Math.abs(atk.roll) <= 0.38F,
                        "celebration roll out of [0.26, 0.38]: " + atk.roll);
                assertEquals(0.0F, atk.elbow, 1e-4F, "forearm must remain completely straight: " + atk.elbow);
                assertEquals(0.0F, atk.torso, 1e-4F, "torso must remain upright: " + atk.torso);
                assertTrue(atk.rightLeg >= -0.12F && atk.leftLeg >= -0.12F, "legs must remain straight (no midair kneel)");
                minPitch = Math.min(minPitch, Math.min(atk.right, atk.left));
                maxPitch = Math.max(maxPitch, Math.max(atk.right, atk.left));
                minRollAbs = Math.min(minRollAbs, Math.abs(atk.roll));
                maxRollAbs = Math.max(maxRollAbs, Math.abs(atk.roll));
                minElbow = Math.min(minElbow, atk.elbow);
                maxElbow = Math.max(maxElbow, atk.elbow);
                maxHop = Math.max(maxHop, atk.hop);
                maxTailWag = Math.max(maxTailWag, atk.tailWag);
                minEarDrop = Math.min(minEarDrop, atk.earDrop);

                // Mallet grip & head must remain strictly outside skull AABB (neck-origin: X in [-0.25, 0.25], top Y = -0.50).
                double[] grip = rotateZYX(0, PALM, 0, atk.right, atk.yaw, atk.roll);
                assertTrue(-5.0 / 16 + grip[0] < -0.40,
                        "mallet grip must stay clear outside skull X at t=" + t + " x=" + (-5.0 / 16 + grip[0]));
                double[] malletHead = rotateZYX(0, PALM + FINALE_MALLET_SCALE * 10.125 / 16, 0, atk.right, atk.yaw, atk.roll);
                assertTrue(2.0 / 16 + malletHead[1] < -0.50,
                        "mallet head must be above skull top (-0.50) at t=" + t + " y=" + (2.0 / 16 + malletHead[1]));
                assertTrue(Math.abs(malletHead[2]) <= 0.06,
                        "mallet must point straight up with zero forward reach at t=" + t + " z=" + malletHead[2]);

                // Victim still holds head in pain with drooping ears for comic contrast.
                assertEquals(1.0F, vic.pain, 1e-4F);
                assertTrue(vic.earDrop > 0.95F);
                assertFalse(vic.hitCelebrating);

                // KO blow (terminal=true) must NOT trigger hit celebration so it transitions directly to MATCH_END.
                MolePose koAtk = MolePose.sample(AnimationVariant.STANDARD, true, false, false, null, t, heavy, true);
                assertFalse(koAtk.hitCelebrating);
                assertEquals(0.0F, koAtk.happy, 1e-5F);
                assertEquals(0.0F, koAtk.hop, 1e-5F);
                assertEquals(0.0F, koAtk.tailWag, 1e-5F);
            }
            assertTrue(maxHop >= 0.10F, "attacker must visibly hop during celebration, maxHop=" + maxHop);
            assertTrue(maxTailWag >= 0.65F, "Wine Fox tail must wag cheerfully, maxTailWag=" + maxTailWag);
            assertTrue(minEarDrop <= -0.25F, "Wine Fox ears must perk upright, minEarDrop=" + minEarDrop);
            System.out.printf("HIT_CEL heavy=%s window=[%d..%d] pitch=[%.3f..%.3f] |roll|=[%.3f..%.3f] elbow=[%.3f..%.3f] maxHop=%.3f%n",
                    heavy, start, end, minPitch, maxPitch, minRollAbs, maxRollAbs, minElbow, maxElbow, maxHop);
        }

        // Verify BOTH MATCH_END and RESOLVE_HIT on all 3 real TLM rigs (winefox, foxmaid, wine_fox_maid):
        // pure vertical (|wristZ - shoulderZ| <= 1.2 px), gentle V-splay (|wristX| > |shoulderX| + 1.5 px),
        // wristY > headTop (or straight-up limit on foxmaid), and mallet far outside/above skull.
        Path helperPath = Paths.get("compat-maid/src/main/java/io/github/hiroaaaa/ballsports/compat/maid/client/MaidBoneAnimHelper.java");
        if (!Files.exists(helperPath)) helperPath = Paths.get("..").resolve(helperPath);
        String helperSrc = new String(Files.readAllBytes(helperPath), StandardCharsets.UTF_8);
        assertTrue(helperSrc.contains("float geoArmInitWeight = rouletteCheer ? 0.0F : 1.0F;"),
                "GeckoLib cheer must zero arm initial X/Y rotations");
        assertTrue(helperSrc.contains("float bedrockArmInitWeight = rouletteCheer ? 0.0F : 1.0F;"),
                "Bedrock cheer must zero arm initial X/Y rotations");
        assertTrue(helperSrc.contains("\"AllBody\", \"MAllbody\", \"UpBody\", \"MUpBody\", \"UpperBody\", \"MUpperBody\", \"Arm\", \"Arms\""),
                "GeckoLib cheer must reset ancestor body/arm keyframes");

        try (ZipFile jar = new ZipFile("../build/libs-external/touhoulittlemaid-1.5.4-neoforge+mc1.21.1.jar")) {
            Object[][] poses = new Object[][]{
                    {"MATCH_END", Boolean.TRUE, 0.0F, (float) FINALE, 2.0F},
                    {"RESOLVE_HIT", Boolean.FALSE, (float) (HIT_CELEBRATE_START + 4), (float) (HIT_CELEBRATE_END - 5), 1.0F}
            };
            for (Object[] cfg : new Object[][]{
                    {"winefox.json", Boolean.TRUE, 0.65},
                    {"foxmaid.json", Boolean.TRUE, 0.70},
                    {"wine_fox_maid.json", Boolean.FALSE, 1.0}
            }) {
                String modelFile = (String) cfg[0];
                boolean geo = (Boolean) cfg[1];
                double scale = (Double) cfg[2];
                String suffix = "/models/entity/" + modelFile;
                JsonObject json = JsonParser.parseReader(new java.io.InputStreamReader(jar.getInputStream(
                        jar.stream().filter(e -> e.getName().endsWith(suffix)).findFirst().get()), StandardCharsets.UTF_8)).getAsJsonObject();
                JsonObject geometry = geo ? json.getAsJsonArray("minecraft:geometry").get(0).getAsJsonObject()
                        : json.getAsJsonObject("geometry.model");
                Map<String, JsonObject> bones = new HashMap<>();
                geometry.getAsJsonArray("bones").forEach(e -> bones.put(e.getAsJsonObject().get("name").getAsString(), e.getAsJsonObject()));
                JsonObject head = bones.get(geo ? "Head" : "head");
                JsonObject rArm = bones.get(geo ? "RightArm" : "armRight");
                JsonObject rFore = bones.get("RightForeArm");
                JsonObject rHand = bones.get("RightHand");
                double headTop = -1e9, headHalfW = 0.0;
                for (com.google.gson.JsonElement ce : head.getAsJsonArray("cubes")) {
                    JsonObject c = ce.getAsJsonObject();
                    double[] o = xyz(c, "origin"), s = xyz(c, "size");
                    headTop = Math.max(headTop, o[1] + s[1]);
                    headHalfW = Math.max(headHalfW, Math.max(Math.abs(o[0]), Math.abs(o[0] + s[0])));
                }
                double[] sp = xyz(rArm, "pivot");
                for (Object[] pc : poses) {
                    String poseLabel = (String) pc[0];
                    boolean isFinale = (Boolean) pc[1];
                    float tStart = (Float) pc[2], tEnd = (Float) pc[3], tStep = (Float) pc[4];
                    double maxAbsDZ = 0.0, minDX = 1e9, maxDX = 0.0, minWrY = 1e9, maxWrY = -1e9, minMalY = 1e9, minElY = 1e9;
                    for (float t = tStart; t <= tEnd; t += tStep) {
                        MolePose mp = isFinale
                                ? MolePose.sample(AnimationVariant.STANDARD, true, false, true, null, t)
                                : MolePose.sample(AnimationVariant.STANDARD, true, false, false, null, t, false, false);
                        double[] shPos;
                        double[] elbowPos;
                        double[] wristPos;
                        double handTipY;
                        double straightMaxY;
                        if (geo) {
                            // GeckoLib (+Y up, GeoBuilder negates pivot.x and rot.x/rot.y, keeps rot.z).
                            shPos = new double[]{-sp[0], sp[1], sp[2]};
                            double rx = -mp.right, ry = -mp.yaw, rz = mp.roll;
                            double[] fp = xyz(rFore, "pivot");
                            double[] gFore = {-fp[0], fp[1], fp[2]};
                            double[] hp = rHand != null ? xyz(rHand, "pivot") : new double[]{fp[0], sp[1], fp[2]};
                            double[] gHand = {-hp[0], hp[1], hp[2]};
                            double ymin = 1e9;
                            for (com.google.gson.JsonElement ce : rFore.getAsJsonArray("cubes")) {
                                ymin = Math.min(ymin, xyz(ce.getAsJsonObject(), "origin")[1]);
                            }
                            if (rHand != null) {
                                for (com.google.gson.JsonElement ce : rHand.getAsJsonArray("cubes")) {
                                    ymin = Math.min(ymin, xyz(ce.getAsJsonObject(), "origin")[1]);
                                }
                            }
                            double[] eLoc = {gFore[0] - shPos[0], gFore[1] - shPos[1], gFore[2] - shPos[2]};
                            double[] wRelFore = {gHand[0] - gFore[0], gHand[1] - gFore[1], gHand[2] - gFore[2]};
                            double[] wRotFore = rotateZYX(wRelFore[0], wRelFore[1], wRelFore[2], -mp.elbow, 0, 0);
                            double[] eOff = rotateZYX(eLoc[0], eLoc[1], eLoc[2], rx, ry, rz);
                            double[] wOff = rotateZYX(eLoc[0] + wRotFore[0], eLoc[1] + wRotFore[1], eLoc[2] + wRotFore[2], rx, ry, rz);
                            double[] tipOff = rotateZYX(0, ymin - sp[1], 0, rx, ry, rz);
                            elbowPos = new double[]{shPos[0] + eOff[0], shPos[1] + eOff[1], shPos[2] + eOff[2]};
                            wristPos = new double[]{shPos[0] + wOff[0], shPos[1] + wOff[1], shPos[2] + wOff[2]};
                            handTipY = shPos[1] + tipOff[1];
                            straightMaxY = shPos[1] + (sp[1] - hp[1]) * Math.cos(Math.abs(mp.roll));
                        } else {
                            // Bedrock (+Y down in MC entity model space; JSON is +Y up -> y_down = 24 - y_up).
                            shPos = sp;
                            double bPivY = 24.0 - sp[1];
                            double ymin = 1e9;
                            for (com.google.gson.JsonElement ce : rArm.getAsJsonArray("cubes")) {
                                ymin = Math.min(ymin, xyz(ce.getAsJsonObject(), "origin")[1]);
                            }
                            double armLen = sp[1] - ymin;
                            double[] eOff = rotateZYX(0, armLen * 0.5, 0, mp.right, mp.yaw, mp.roll);
                            double[] wOff = rotateZYX(0, armLen, 0, mp.right, mp.yaw, mp.roll);
                            elbowPos = new double[]{shPos[0] + eOff[0], 24.0 - (bPivY + eOff[1]), shPos[2] + eOff[2]};
                            wristPos = new double[]{shPos[0] + wOff[0], 24.0 - (bPivY + wOff[1]), shPos[2] + wOff[2]};
                            handTipY = wristPos[1];
                            straightMaxY = shPos[1] + armLen * Math.cos(Math.abs(mp.roll));
                        }
                        double dX = Math.abs(wristPos[0]) - Math.abs(shPos[0]);
                        double dZ = wristPos[2] - shPos[2];
                        double eDZ = elbowPos[2] - shPos[2];
                        double dirX = wristPos[0] - elbowPos[0], dirY = wristPos[1] - elbowPos[1], dirZ = wristPos[2] - elbowPos[2];
                        double dl = Math.sqrt(dirX * dirX + dirY * dirY + dirZ * dirZ);
                        double malletExtPx = 10.125 * FINALE_MALLET_SCALE / scale;
                        double malletY = wristPos[1] + dirY / dl * malletExtPx;
                        double malletX = Math.abs(wristPos[0] + dirX / dl * malletExtPx);

                        String tag = modelFile + " " + poseLabel + " t=" + t;
                        assertTrue(Math.abs(dZ) <= 1.2, tag + " wrist forward/back Z drift > 1.2 px: dZ=" + dZ);
                        assertTrue(Math.abs(eDZ) <= 1.2, tag + " elbow forward/back Z drift > 1.2 px: eDZ=" + eDZ);
                        assertTrue(dX > 1.5, tag + " wrist must splay outward > +1.5 px from shoulder: dX=" + dX);
                        assertTrue(Math.abs(wristPos[0]) > headHalfW, tag + " wrist must clear skull width: |wX|=" + Math.abs(wristPos[0]) + " headHalfW=" + headHalfW);
                        assertTrue(elbowPos[1] > shPos[1] + 3.0, tag + " elbow must rise sharply above shoulder: elY=" + elbowPos[1]);
                        if ("foxmaid.json".equals(modelFile)) {
                            assertTrue(Math.abs(wristPos[1] - straightMaxY) <= 0.25 && handTipY > headTop,
                                    tag + " foxmaid must reach straight-up limit with handTip above headTop: wrY=" + wristPos[1]
                                            + " limit=" + straightMaxY + " tipY=" + handTipY + " headTop=" + headTop);
                        } else {
                            assertTrue(wristPos[1] > headTop, tag + " wristY must exceed headTop: wrY=" + wristPos[1] + " headTop=" + headTop);
                        }
                        assertTrue(malletY > headTop + 2.0 && malletX > headHalfW,
                                tag + " mallet must stay far above/outside skull: malY=" + malletY + " malX=" + malletX + " headTop=" + headTop);
                        maxAbsDZ = Math.max(maxAbsDZ, Math.abs(dZ));
                        minDX = Math.min(minDX, dX);
                        maxDX = Math.max(maxDX, dX);
                        minWrY = Math.min(minWrY, wristPos[1]);
                        maxWrY = Math.max(maxWrY, wristPos[1]);
                        minMalY = Math.min(minMalY, malletY);
                        minElY = Math.min(minElY, elbowPos[1]);
                    }
                    System.out.printf("RIG_CHEER %s %s shY=%.2f headTop=%.2f headHalfW=%.2f elY>=%.2f wrY=[%.2f..%.2f] dX=[+%.2f..+%.2f] max|dZ|=%.3f malY>=%.2f%n",
                            modelFile, poseLabel, sp[1], headTop, headHalfW, minElY, minWrY, maxWrY, minDX, maxDX, maxAbsDZ, minMalY);
                }
            }
        }
    }

    @Test
    void allTwelveCounterOrientationsHaveDistinctLowPitchCameras() {
        Set<String> kickAz = new HashSet<>(), bonkAz = new HashSet<>(),
                whipFrontAz = new HashSet<>(), whipSweepAz = new HashSet<>(),
                hitCelAz = new HashSet<>();
        double kickMinP = 99, kickMaxP = -99, bonkMinP = 99, bonkMaxP = -99,
                wfMinP = 99, wfMaxP = -99, wsMinP = 99, wsMaxP = -99, hcMinP = 99, hcMaxP = -99;
        for (int yaw : new int[]{0, 90, 180, 270}) {
            for (int hole = 0; hole < 3; hole++) {
                int strike = (hole + 1) % 3;
                // DODGE_TAUNT
                double[] kp = MoleRouletteGeometry.counterPosition(hole, strike, yaw,
                        AnimationVariant.DODGE_TAUNT, KICK_CONTACT);
                double[][] kc = MoleRouletteGeometry.kickCameraCandidates(hole, yaw, kp);
                double kDist = Math.hypot(kc[1][0] - kc[0][0], kc[1][2] - kc[0][2]);
                double kPitch = Math.toDegrees(Math.atan2(kc[1][1] - kc[0][1], kDist));
                double kHeight = kc[1][1] - MoleRouletteGeometry.DECK_Y;
                assertTrue(kDist >= 3.4 && kDist <= 3.9, "kick dist=" + kDist);
                assertTrue(kHeight >= 1.15 && kHeight <= 1.38, "kick h=" + kHeight);
                assertTrue(kPitch >= 6.0 && kPitch <= 18.0, "kick pitch=" + kPitch);
                kickMinP = Math.min(kickMinP, kPitch); kickMaxP = Math.max(kickMaxP, kPitch);
                kickAz.add(Math.round(Math.toDegrees(Math.atan2(kc[1][0] - kc[0][0], kc[1][2] - kc[0][2]))) + "");

                // MAID_BONK
                double[][] bc = MoleRouletteGeometry.bonkCameraCandidates(hole, strike, yaw);
                double bDist = Math.hypot(bc[1][0] - bc[0][0], bc[1][2] - bc[0][2]);
                double bPitch = Math.toDegrees(Math.atan2(bc[1][1] - bc[0][1], bDist));
                double bHeight = bc[1][1] - MoleRouletteGeometry.DECK_Y;
                assertTrue(bDist >= 3.2 && bDist <= 3.8, "bonk dist=" + bDist);
                assertTrue(bHeight >= 1.30 && bHeight <= 1.58, "bonk h=" + bHeight);
                assertTrue(bPitch >= 6.0 && bPitch <= 18.0, "bonk pitch=" + bPitch);
                // Confirm anti-wall flips to opposite side of attacker rear axis without lifting overhead.
                double[] bFlip = MoleRouletteGeometry.chooseSideCamera(bc, pt ->
                        Math.hypot(pt[0] - bc[1][0], pt[2] - bc[1][2]) > 0.5);
                assertArrayEquals(bc[2], bFlip, 1e-6);
                bonkMinP = Math.min(bonkMinP, bPitch); bonkMaxP = Math.max(bonkMaxP, bPitch);
                bonkAz.add(Math.round(Math.toDegrees(Math.atan2(bc[1][0] - bc[0][0], bc[1][2] - bc[0][2]))) + "");

                // WINE_FOX_TAIL_WHIP Stage 1 (front 3/4 smug portrait)
                double[][] wfc = MoleRouletteGeometry.whipFrontCameraCandidates(hole, yaw);
                double wfDist = Math.hypot(wfc[1][0] - wfc[0][0], wfc[1][2] - wfc[0][2]);
                double wfPitch = Math.toDegrees(Math.atan2(wfc[1][1] - wfc[0][1], wfDist));
                double wfHeight = wfc[1][1] - MoleRouletteGeometry.DECK_Y;
                assertTrue(wfDist >= 2.8 && wfDist <= 3.4, "whipFront dist=" + wfDist);
                assertTrue(wfHeight >= 1.15 && wfHeight <= 1.45, "whipFront h=" + wfHeight);
                assertTrue(wfPitch >= 6.0 && wfPitch <= 18.0, "whipFront pitch=" + wfPitch);
                wfMinP = Math.min(wfMinP, wfPitch); wfMaxP = Math.max(wfMaxP, wfPitch);
                whipFrontAz.add(Math.round(Math.toDegrees(Math.atan2(wfc[1][0] - wfc[0][0], wfc[1][2] - wfc[0][2]))) + "");

                // WINE_FOX_TAIL_WHIP Stage 2 (sweep side)
                double[][] wsc = MoleRouletteGeometry.whipCameraCandidates(hole, yaw);
                double wsDist = Math.hypot(wsc[1][0] - wsc[0][0], wsc[1][2] - wsc[0][2]);
                double wsPitch = Math.toDegrees(Math.atan2(wsc[1][1] - wsc[0][1], wsDist));
                double wsHeight = wsc[1][1] - MoleRouletteGeometry.DECK_Y;
                assertTrue(wsDist >= 3.8 && wsDist <= 4.3, "whipSweep dist=" + wsDist);
                assertTrue(wsHeight >= 1.55 && wsHeight <= 1.85, "whipSweep h=" + wsHeight);
                assertTrue(wsPitch >= 12.0 && wsPitch <= 18.0, "whipSweep pitch=" + wsPitch);
                wsMinP = Math.min(wsMinP, wsPitch); wsMaxP = Math.max(wsMaxP, wsPitch);
                whipSweepAz.add(Math.round(Math.toDegrees(Math.atan2(wsc[1][0] - wsc[0][0], wsc[1][2] - wsc[0][2]))) + "");

                // RESOLVE_HIT celebrate camera
                double[][] hc = MoleRouletteGeometry.hitCelebrateCamera(hole, yaw);
                double hcDist = Math.hypot(hc[1][0] - hc[0][0], hc[1][2] - hc[0][2]);
                double hcPitch = Math.toDegrees(Math.atan2(hc[1][1] - hc[0][1], hcDist));
                hcMinP = Math.min(hcMinP, hcPitch); hcMaxP = Math.max(hcMaxP, hcPitch);
                hitCelAz.add(Math.round(Math.toDegrees(Math.atan2(hc[1][0] - hc[0][0], hc[1][2] - hc[0][2]))) + "");
            }
        }
        // Every move must rotate across distinct world azimuths across 3 holes x 4 facings.
        assertEquals(12, kickAz.size(), "DODGE_TAUNT must have 12 distinct world azimuths");
        assertEquals(12, bonkAz.size(), "MAID_BONK must have 12 distinct world azimuths");
        assertEquals(12, whipFrontAz.size(), "WHIP front must have 12 distinct world azimuths");
        assertEquals(12, whipSweepAz.size(), "WHIP sweep must have 12 distinct world azimuths");
        assertEquals(12, hitCelAz.size(), "HIT celebrate must have 12 distinct world azimuths");
        System.out.printf("CAM_PITCH kick=[%.2f..%.2f] bonk=[%.2f..%.2f] whipFront=[%.2f..%.2f] whipSweep=[%.2f..%.2f] hitCel=[%.2f..%.2f] az=%d/%d/%d/%d/%d%n",
                kickMinP, kickMaxP, bonkMinP, bonkMaxP, wfMinP, wfMaxP, wsMinP, wsMaxP, hcMinP, hcMaxP,
                kickAz.size(), bonkAz.size(), whipFrontAz.size(), whipSweepAz.size(), hitCelAz.size());
    }

    @Test
    void pullOnlyPinsFaceDuringHoldAndSlide() {
        MoleFlight f = new MoleFlight(5.12,3.5,0,-1,0,3.5,PULL_END,1,FLING,FOX_LAND,0,3,0)
                .oriented(AnimationVariant.WINE_FOX_TAIL_PULL,0);
        assertTrue(f.faceIntoWall);
        assertEquals(f.impact, f.landTick);
        assertEquals(82, f.wallPitch(FLING), .001);
        for (float t=FLING; t<f.impact; t+=.25F) assertTrue(f.wallPitch(t)<=f.wallPitch(t+.25F));
        assertEquals(90.0F, f.wallPitch(f.impact), .001F);
        double[] eye = f.closeUp();
        double angle = Math.toDegrees(Math.atan2(Math.abs(eye[2]),-eye[0]));
        assertTrue(angle>=48 && angle<=58);
        double[] other = {eye[0],eye[1],-eye[2]};
        assertArrayEquals(other,f.pullCamera(eye[0],eye[1],eye[2],v -> v[2]>0),1e-6);
        for (FoxRig rig : FoxRig.values()) {
            double pixel = (rig==FoxRig.WINE ? .65 : rig==FoxRig.FOX ? .7 : 1)/16;
            for (float t=f.impact; t<=f.duration; t+=.25F) {
                MolePose pose=MolePose.sample(AnimationVariant.WINE_FOX_TAIL_PULL,true,true,false,f,t);
                double pitch = f.wallPitch(t), r = Math.toRadians(pitch);
                assertTrue(Math.abs(pitch - 90.0) <= 0.001, "wallPitch must stay strictly 90 deg perpendicular to wall, got " + pitch);
                assertEquals(0,pose.torso,.001);
                assertEquals(0,pose.head+r,.001);
                double hip = 5.5-f.x+f.faceOffset(t,rig,pixel);
                double face = hip - ((rig.neck-rig.hip)*Math.sin(r)+rig.face)*pixel*f.compression(t);
                double toe = hip + (rig.hip*Math.sin(r)-rig.toe*Math.cos(r))*pixel*f.compression(t);
                assertTrue(face>=.04 && face<=.14 && hip-face>=.25 && toe-face>=.45);
                double feet = f.at(t)[1]+rig.hip*pixel+f.slideLift(t,rig,pixel)-rig.footDrop(pitch,pixel);
                assertTrue(feet>=-1e-6, "feet sank below ground: " + feet);
                if (t==PULL_END) assertEquals(0,feet,1e-6);
                if (t==f.impact || t==f.impact+FOX_SPLAT_HOLD || t==PULL_END) {
                    System.out.printf("%s t=%.0f pitch=%.2f face=%.5f hip=%.5f toe=%.5f feet=%.5f%n",
                            rig,t,pitch,face,hip,toe,feet);
                }
            }
        }
    }

    @Test
    void spinFlailsAndKicksInOppositionOnBothRigs() {
        for (boolean geo : new boolean[]{true,false}) {
            double min=0,max=-3,prev=0,direction=0;
            int turns=0;
            for (int t=SPIN;t<=FLING;t++) {
                MolePose p=MolePose.sample(AnimationVariant.WINE_FOX_TAIL_PULL,true,true,false,null,t);
                double sign=geo ? -1 : 1;
                double arm=sign*MolePose.axis(0,p.right,geo,false);
                double leg=sign*MolePose.axis(0,p.rightLeg,geo,false);
                assertEquals(-3.4,arm+sign*MolePose.axis(0,p.left,geo,false),1e-5);
                assertEquals(-1.3,leg+sign*MolePose.axis(0,p.leftLeg,geo,false),1e-5);
                assertTrue(arm>=-2.85 && arm<=-.55 && leg>=-1.25 && leg<=-.05);
                assertTrue(p.elbow<0 && p.roll>.25 && Math.abs(p.headYaw)<=.321);
                if (t>SPIN) {
                    if ((arm-prev)*direction<0) turns++;
                    direction=arm-prev;
                }
                prev=arm;
                min=Math.min(min,arm);
                max=Math.max(max,arm);
            }
            assertTrue(max-min>=1.8 && turns>=7);
            System.out.printf("geo=%s arms %.5f %.5f turns %d%n",geo,min,max,turns);
        }
    }

    private static double[] xyz(JsonObject obj,String field) {
        double[] v=new double[3];
        if (obj.has(field)) for (int i=0;i<3;i++) v[i]=obj.getAsJsonArray(field).get(i).getAsDouble();
        return v;
    }

    private static double[] around(double[] v, JsonObject part, double pitch, double yaw, double scale) {
        double[] pivot=xyz(part,"pivot"), rot=xyz(part,"rotation");
        double[] out=rotateZYX(v[0]-pivot[0],v[1]-pivot[1],v[2]-pivot[2],
                -Math.toRadians(rot[0])-pitch,-Math.toRadians(rot[1])-yaw,-Math.toRadians(rot[2]));
        for (int i=0;i<3;i++) out[i]=pivot[i]+scale*out[i];
        return out;
    }

    @Test
    void concealedCubesStayInsideCabinetAndRealTailWags() throws Exception {
        try (ZipFile jar=new ZipFile("../build/libs-external/touhoulittlemaid-1.5.4-neoforge+mc1.21.1.jar")) {
            checkCubes(jar,"winefox",FoxRig.WINE,.65);
            checkCubes(jar,"foxmaid",FoxRig.FOX,.7);
            checkCubes(jar,"foxmaid",FoxRig.FOX,1);
            checkCubes(jar,"wine_fox_maid",FoxRig.BEDROCK,1);
        }
    }

    private void checkCubes(ZipFile jar,String model,FoxRig rig,double scale) throws Exception {
        String suffix="/models/entity/"+model+".json";
        JsonObject json=JsonParser.parseReader(new java.io.InputStreamReader(jar.getInputStream(
                jar.stream().filter(e->e.getName().endsWith(suffix)).findFirst().get()),StandardCharsets.UTF_8)).getAsJsonObject();
        JsonObject geometry=rig==FoxRig.BEDROCK ? json.getAsJsonObject("geometry.model")
                : json.getAsJsonArray("minecraft:geometry").get(0).getAsJsonObject();
        Map<String,JsonObject> bones=new HashMap<>();
        geometry.getAsJsonArray("bones").forEach(e->bones.put(e.getAsJsonObject().get("name").getAsString(),e.getAsJsonObject()));
        if (rig == FoxRig.WINE) {
            assertTrue(bones.keySet().containsAll(Arrays.asList("Left_ear","Right_ear","LeftEyelid","RightEyelid",
                    "LeftEyebrow","RightEyebrow","kongju","weixiao","LeftForeArm","RightForeArm")));
        } else if (rig == FoxRig.BEDROCK) {
            assertTrue(bones.keySet().containsAll(Arrays.asList("ear","ear2","blink")));
        } else {
            assertTrue(bones.keySet().containsAll(Arrays.asList("Left_ear","Right_ear","LeftEyeball","RightEyeball")));
        }
        double pixel=scale/16*rig.concealScale(scale/16,1);
        double[] maxima=new double[5];
        double minTip=10,left=0,right=0,edge=0;
        for (int t=0;t<POP;t++) {
            MolePose pose=MolePose.sample(AnimationVariant.WINE_FOX_TAIL_PULL,true,true,false,null,t);
            double r=Math.toRadians(foxPitch(t)),tip=0,tipX=0;
            float[] jitter=hitstopJitter(t,t<TUG_TWO-1 ? TUG_ONE-1 : TUG_TWO-1,4,false);
            double hipY=MoleRouletteGeometry.foxPullPos(0,0,t)[1]+MoleRouletteGeometry.FOX_MODEL_HIPS_Y+jitter[1];
            for (JsonObject bone:bones.values()) {
                if (!bone.has("cubes")) continue;
                List<JsonObject> chain=new ArrayList<>();
                int group=0,depth=-1;
                for (JsonObject b=bone;b!=null;b=b.has("parent") ? bones.get(b.get("parent").getAsString()) : null) {
                    String key=b.get("name").getAsString();
                    if (key.equals("FOX")) { group=-1; break; } // alternate quadruped mesh
                    if (MoleMaidAnimHook.isTailBoneName(key)) { group=4; depth++; }
                    if (key.equalsIgnoreCase("head")) group=1;
                    if (key.equals("clothe") || key.startsWith("skirt") || key.startsWith("Trousers")) group=2;
                    if (key.matches("RightLeg|LeftLeg|legRight|legLeft") && group==0) group=3;
                    chain.add(b);
                }
                if (group<0) continue;
                for (com.google.gson.JsonElement element:bone.getAsJsonArray("cubes")) {
                    JsonObject cube=element.getAsJsonObject();
                    double[] size=xyz(cube,"size");
                    double inflate=cube.has("inflate") ? cube.get("inflate").getAsDouble() : 0;
                    for (int corner=0;corner<8;corner++) {
                        double[] v=xyz(cube,"origin");
                        for (int i=0;i<3;i++) v[i]+=((corner>>i)&1)==0 ? -inflate : size[i]+inflate;
                        if (cube.has("rotation")) v=around(v,cube,0,0,1);
                        int d=depth;
                        for (JsonObject part:chain) {
                            String key=part.get("name").getAsString();
                            if (MoleMaidAnimHook.isTailBoneName(key)) {
                                JsonObject pivot=new JsonObject();
                                pivot.add("pivot",part.get("pivot"));
                                v=around(v,pivot,rig.tailPitch(d),pose.peekYaw(d),d==0 ? rig.tailScale : 1);
                                d--;
                            } else {
                                double x=0;
                                if (key.equals("RightLeg") || key.equals("legRight")) x=pose.rightLeg;
                                if (key.equals("LeftLeg") || key.equals("legLeft")) x=pose.leftLeg;
                                if (key.equals("RightArm") || key.equals("armRight")) x=pose.right;
                                if (key.equals("LeftArm") || key.equals("armLeft")) x=pose.left;
                                if (key.equalsIgnoreCase("head")) x=pose.head;
                                if (x!=0 || part.has("rotation")) v=around(v,part,x,0,1);
                            }
                        }
                        double y=hipY+pixel*((v[1]-rig.hip)*Math.cos(r)+v[2]*Math.sin(r));
                        maxima[group]=Math.max(y,maxima[group]);
                        if (group==4) {
                            if (rig==FoxRig.WINE && !bone.get("name").getAsString().equals("Tail7")) continue;
                            if (rig==FoxRig.FOX && !bone.get("name").getAsString().equals("Body_Tail6")) continue;
                            if (y>tip) { tip=y; tipX=v[0]*pixel; }
                        } else {
                            double forward=pixel*((v[1]-rig.hip)*Math.sin(r)-v[2]*Math.cos(r));
                            double radial=Math.max(Math.abs(1-forward),Math.abs(Math.hypot(.88,.56)-forward));
                            edge=Math.max(edge,Math.hypot(radial,v[0]*pixel)+.04);
                        }
                    }
                }
            }
            minTip=Math.min(minTip,tip);
            if (t<GRAB) { left=Math.min(left,tipX); right=Math.max(right,tipX); }
        }
        System.out.println(model+" "+scale+" body/head/skirt/legs/tail "+Arrays.toString(maxima)+" edge "+edge+" tipMin "+minTip+" wag "+left+" "+right);
        for (int i=0;i<4;i++) assertTrue(maxima[i]>0 && maxima[i]<MoleRouletteGeometry.DECK_Y-.05);
        assertTrue(edge<1.5 && maxima[4]<3.725 && minTip>MoleRouletteGeometry.DECK_Y+.45 && left<-.08 && right>.08);
    }

    @Test
    void tailPullWallSplatZeroTeleportGroundedAndFloatingWall() {
        // Real terrain probe for a grounded wall (by=0..4 at x=4) and a floating wall (by=3..5 at x=4, air at by=0..2, ground at by=-1).
        MoleFlight groundedRaw = MoleFlight.planFromDirection(1, 0, 0.33, PULL_END,
                FLING, FOX_LAND, 1.32, MoleRouletteGeometry.FOX_SPIN_ENTITY_Y, 0.0, new MoleFlight.Terrain() {
                    public MoleFlight.Cell cell(int x, int y, int z) {
                        if (x == 4 && y >= 0 && y <= 4 && Math.abs(z) <= 2) return MoleFlight.Cell.SOLID;
                        return y < 0 ? MoleFlight.Cell.SOLID : MoleFlight.Cell.PASSABLE;
                    }
                    public boolean clear(double x, double y, double z) {
                        if (y < 0.0) return false;
                        return !(x >= 3.17 && x <= 4.83 && y < 5.0 && Math.abs(z) <= 2.33);
                    }
                }).oriented(AnimationVariant.WINE_FOX_TAIL_PULL, 0);
        MoleFlight floatingRaw = MoleFlight.planFromDirection(1, 0, 0.33, PULL_END,
                FLING, FOX_LAND, 1.32, MoleRouletteGeometry.FOX_SPIN_ENTITY_Y, 0.0, new MoleFlight.Terrain() {
                    public MoleFlight.Cell cell(int x, int y, int z) {
                        if (x == 4 && y >= 3 && y <= 5 && Math.abs(z) <= 2) return MoleFlight.Cell.SOLID;
                        return y < 0 ? MoleFlight.Cell.SOLID : MoleFlight.Cell.PASSABLE;
                    }
                    public boolean clear(double x, double y, double z) {
                        if (y < 0.0) return false;
                        return !(x >= 3.17 && x <= 4.83 && y >= 3.0 && y < 6.0 && Math.abs(z) <= 2.33);
                    }
                }).oriented(AnimationVariant.WINE_FOX_TAIL_PULL, 0);
        // Also test a wall whose impact lands right at FOX_LAND=208.
        MoleFlight standardLandRaw = new MoleFlight(5.12, 3.55, 0, -1, 0, 3.55, PULL_END, 1.0,
                FLING, FOX_LAND, -6.5, MoleRouletteGeometry.FOX_SPIN_ENTITY_Y, 0.0)
                .oriented(AnimationVariant.WINE_FOX_TAIL_PULL, 0);
        assertEquals(FOX_LAND, standardLandRaw.impact);

        FoxRig wine = FoxRig.WINE;
        double pixel = 0.65 / 16.0;
        Object[][] cases = {
                {"grounded", groundedRaw},
                {"floating", floatingRaw},
                {"fox_land_208", standardLandRaw}
        };
        for (Object[] c : cases) {
            String label = (String)c[0];
            MoleFlight raw = (MoleFlight)c[1];
            assertTrue(raw.wall(), label + " must detect wall");
            // Verify MoleRouletteNet round-trip preserves duration=328 (previously overflowed unsigned byte to 72!).
            net.minecraft.network.PacketByteBuf buf = new net.minecraft.network.PacketByteBuf(io.netty.buffer.Unpooled.buffer());
            MoleRouletteNet.writeFlight(buf, raw);
            MoleFlight f = MoleRouletteNet.readFlight(buf, raw.faceIntoWall);
            assertNotNull(f);
            assertEquals(PULL_END, f.duration, label + " duration must survive round-trip without byte overflow");
            assertEquals(FLING, f.launchTick);
            assertEquals(raw.impact, f.impact);
            assertEquals(raw.impact, f.landTick);

            double maxFlightStep = 0.0;
            double maxSlideStep = 0.0;
            double[] prev = f.at(FLING);
            double prevHipY = prev[1] + wine.hip * pixel + f.slideLift(FLING, wine, pixel);
            for (int t = FLING + 1; t <= PULL_END; t++) {
                double[] cur = f.at(t);
                double curHipY = cur[1] + wine.hip * pixel + f.slideLift(t, wine, pixel);
                double dx = cur[0] - prev[0], dy = cur[1] - prev[1], dz = cur[2] - prev[2];
                double stepDist = Math.sqrt(dx * dx + dy * dy + dz * dz);
                double hipDy = Math.abs(curHipY - prevHipY);
                if (t <= f.impact) {
                    maxFlightStep = Math.max(maxFlightStep, stepDist);
                } else {
                    maxSlideStep = Math.max(maxSlideStep, Math.max(stepDist, hipDy));
                    assertTrue(stepDist <= 0.14 && hipDy <= 0.14,
                            label + " teleport detected at t=" + t + " stepDist=" + stepDist + " hipDy=" + hipDy);
                }
                if (t >= f.impact) {
                    double pitch = f.wallPitch(t);
                    assertTrue(Math.abs(pitch - 90.0) <= 3.0,
                            label + " pitch not perpendicular at t=" + t + ": " + pitch);
                    double wallPlane = f.x - f.nx * f.planeGap();
                    double hipFromWall = (wallPlane - f.x) * (-f.nx) + f.faceOffset(t, wine, pixel);
                    double r = Math.toRadians(pitch);
                    double faceFromWall = hipFromWall - ((wine.neck - wine.hip) * Math.sin(r) + wine.face) * pixel * f.compression(t);
                    assertTrue(faceFromWall >= 0.04 && faceFromWall <= 0.14,
                            label + " face gap out of [0.04, 0.14] at t=" + t + ": " + faceFromWall);
                    double footY = curHipY - wine.footDrop(pitch, pixel);
                    assertTrue(footY >= -1e-6, label + " sank below ground at t=" + t + ": " + footY);
                    if (t <= f.impact + FOX_SPLAT_HOLD) {
                        assertEquals(f.y, cur[1], 1e-6, label + " dropped early during splat hold at t=" + t);
                    }
                    if (t >= f.slideEnd()) {
                        assertTrue(footY >= -1e-6 && footY <= 0.003,
                                label + " not resting flush at ground t=" + t + ": " + footY);
                    }
                    if (t == f.impact || t == f.impact + FOX_SPLAT_HOLD || t == f.impact + FOX_SPLAT_HOLD + 30
                            || t == f.slideEnd() || t == PULL_END) {
                        System.out.printf("WALL_CHECK %s t=%d y=%.4f hipY=%.4f footY=%.4f pitch=%.2f face=%.4f step=%.4f%n",
                                label, t, cur[1], curHipY, footY, pitch, faceFromWall, stepDist);
                    }
                }
                prev = cur;
                prevHipY = curHipY;
            }
            assertTrue(maxSlideStep <= 0.14, label + " maxSlideStep=" + maxSlideStep);
            System.out.printf("WALL_SUMMARY %s duration=%d impact=%d hold=%d slideEnd=%d slide=%.3f maxFlightStep=%.4f maxSlideStep=%.4f%n",
                    label, f.duration, f.impact, f.splatHold(), f.slideEnd(), f.slide, maxFlightStep, maxSlideStep);
        }
    }

    @Test
    void acceleratedSixQuarterTurnSpinCurveAndTangentInvariant() {
        assertEquals(2250.0F, SPIN_TOTAL_DEGREES, 1e-4F);
        assertEquals(90.0F, SPIN_TOTAL_DEGREES % 360.0F, 1e-4F);
        assertEquals(0.0F, spinAngle(SPIN), 1e-4F);
        assertEquals(2250.0F, spinAngle(FLING), 1e-4F);
        double prevSpeed = -1.0;
        for (int t = SPIN; t <= FLING; t++) {
            double speed = spinAngularSpeedTurnsPerSec(t);
            assertTrue(speed > prevSpeed, "angular speed must strictly increase at t=" + t + ": " + speed + " <= " + prevSpeed);
            prevSpeed = speed;
        }
        double earlyDegPer10t = spinAngle(SPIN + 10) - spinAngle(SPIN);
        double midTurnsPerSec = spinAngularSpeedTurnsPerSec((SPIN + FLING) * 0.5);
        double lateDegPer10t = spinAngle(FLING) - spinAngle(FLING - 10);
        double earlyTurnsPerSec = (earlyDegPer10t / 360.0) / 0.5;
        double lateTurnsPerSec = (lateDegPer10t / 360.0) / 0.5;
        double peakTurnsPerSec = spinAngularSpeedTurnsPerSec(FLING);
        assertTrue(lateDegPer10t >= 4.0 * earlyDegPer10t,
                "last 10t speed must be >= 4x first 10t speed: late=" + lateDegPer10t + " early=" + earlyDegPer10t);
        assertTrue(peakTurnsPerSec >= 2.55 && peakTurnsPerSec <= 3.05,
                "peak rev/s out of 2.6..3.0 range: " + peakTurnsPerSec);
        for (int yaw : new int[]{0, 90, 180, 270}) {
            for (int hole = 0; hole < 3; hole++) {
                double oldTheta = Math.toRadians(MoleRouletteGeometry.yawToFaceHole(hole, yaw) + 810.0F);
                double[] oldTan = {-Math.cos(oldTheta), -Math.sin(oldTheta)};
                double[] newTan = MoleRouletteGeometry.spinTangent(hole, yaw);
                assertEquals(oldTan[0], newTan[0], 1e-5);
                assertEquals(oldTan[1], newTan[1], 1e-5);
            }
        }
        System.out.printf("SPIN_CURVE early10t=%.3f rev/s mid=%.3f rev/s late10t=%.3f rev/s peak=%.3f rev/s ratio=%.2fx%n",
                earlyTurnsPerSec, midTurnsPerSec, lateTurnsPerSec, peakTurnsPerSec, lateDegPer10t / earlyDegPer10t);
    }

    @Test
    void tailPullFacesTailTowardPlayerAndHeadOutwardAllTwelveCombos() {
        double worstDot = 1.0;
        double worstMargin = Double.MAX_VALUE;
        double maxYawJump = 0.0;
        FoxRig rig = FoxRig.WINE;
        for (int facing : new int[]{0, 90, 180, 270}) {
            for (int hole = 0; hole < 3; hole++) {
                float prevYaw = Float.NaN;
                for (int t = POP; t <= FLING; t++) {
                    double[] hipPos = MoleRouletteGeometry.foxPullPos(hole, facing, t);
                    float yaw = t < SPIN
                            ? MoleRouletteGeometry.yawToFaceHole(hole, facing)
                            : MoleRouletteGeometry.spinYaw(hole, facing, t);
                    if (!Float.isNaN(prevYaw)) {
                        double diff = Math.abs(net.minecraft.util.math.MathHelper.wrapDegrees(yaw - prevYaw));
                        if (t <= SPIN + 1) {
                            maxYawJump = Math.max(maxYawJump, diff);
                            assertTrue(diff < 5.0, "abrupt yaw flip at t=" + t + " diff=" + diff);
                        }
                    }
                    prevYaw = yaw;
                    double radYaw = Math.toRadians(yaw);
                    double frontX = -Math.sin(radYaw);
                    double frontZ = Math.cos(radYaw);
                    double rLen = Math.hypot(hipPos[0], hipPos[2]);
                    double outX = hipPos[0] / rLen;
                    double outZ = hipPos[2] / rLen;
                    double dot = frontX * outX + frontZ * outZ;
                    worstDot = Math.min(worstDot, dot);
                    assertTrue(dot > 0.70, "fox head must face outward away from player, hole=" + hole
                            + " facing=" + facing + " t=" + t + " dot=" + dot);

                    // Real winefox bone offsets: MTail back offset z=+1.63069px (entity local -Z), Head y=+(neck-hip)px (+Y).
                    double u = progress(t, POP, SPIN);
                    double conceal = 1.0 - u * u * (3.0 - 2.0 * u);
                    double basePixel = 0.65 / 16.0;
                    double pixel = basePixel * rig.concealScale(basePixel, conceal);
                    double pRad = Math.toRadians(foxPitch(t));
                    // Local POSITIVE_X(+pitch): (0, y, z) -> (0, y*cos - z*sin, y*sin + z*cos).
                    double headFwd = (rig.neck - rig.hip) * Math.sin(pRad) * pixel;
                    double tailFwd = (-1.63069) * Math.cos(pRad) * pixel;
                    double headY = hipPos[1] + rig.hip * pixel + (rig.neck - rig.hip) * Math.cos(pRad) * pixel;
                    double tailY = hipPos[1] + rig.hip * pixel + 1.63069 * Math.sin(pRad) * pixel;
                    double headX = hipPos[0] + frontX * headFwd;
                    double headZ = hipPos[2] + frontZ * headFwd;
                    double tailX = hipPos[0] + frontX * tailFwd;
                    double tailZ = hipPos[2] + frontZ * tailFwd;
                    // Attacker hands sit at center podium (0, DECK_Y + 1.14, 0).
                    double handsY = MoleRouletteGeometry.FOX_SPIN_HIPS_Y;
                    double dHead = Math.sqrt(headX * headX + (headY - handsY) * (headY - handsY) + headZ * headZ);
                    double dTail = Math.sqrt(tailX * tailX + (tailY - handsY) * (tailY - handsY) + tailZ * tailZ);
                    double margin = dHead - dTail;
                    worstMargin = Math.min(worstMargin, margin);
                    assertTrue(dTail < dHead, "tailBase must be closer to player than head! hole=" + hole
                            + " facing=" + facing + " t=" + t + " dTail=" + dTail + " dHead=" + dHead);
                }
            }
        }
        System.out.printf("PULL_FACING combos=12 worstDot=%.4f worstMargin(dHead-dTail)=%.4f maxTransitionYawJump=%.4f%n",
                worstDot, worstMargin, maxYawJump);
    }

    @Test
    void idleRenderHooksAndClosedUnitCircle() {
        assertFalse(MoleRouletteClientAnimator.hasActiveMatch());
        assertFalse(MoleRouletteClientAnimator.tracked(8000));
        assertEquals(123,MoleRouletteClientAnimator.overrideLight(null,123));
        assertEquals(32,MoleRouletteGeometry.SEGMENTS);
        for (int i=0; i<=32; i++) {
            assertEquals(Math.cos(i*Math.PI/16),MoleRouletteGeometry.circleX(i),1e-6);
            assertEquals(Math.sin(i*Math.PI/16),MoleRouletteGeometry.circleZ(i),1e-6);
        }
    }
}

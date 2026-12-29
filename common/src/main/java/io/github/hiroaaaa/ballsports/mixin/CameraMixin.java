package io.github.hiroaaaa.ballsports.mixin;

import io.github.hiroaaaa.ballsports.core.client.TableTopDownCamera;
import io.github.hiroaaaa.ballsports.sport.volleyball.client.VolleyClient;
import io.github.hiroaaaa.ballsports.sport.billiards.client.BilliardsAimController;
import io.github.hiroaaaa.ballsports.moleroulette.client.MoleRouletteClient;
import io.github.hiroaaaa.ballsports.moleroulette.MoleRouletteBlockEntity;
import net.minecraft.client.render.Camera;
import io.github.hiroaaaa.ballsports.moleroulette.client.MoleRouletteClientAnimator;
import net.minecraft.entity.Entity;
import net.minecraft.util.math.Vec3d;
import net.minecraft.world.BlockView;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * Smoothly lowers the first-person camera to cue-ball height during billiards bridge stance
 * and returns smoothly to standing eye level upon exit.
 */
@Mixin(Camera.class)
public abstract class CameraMixin {

	@Shadow
	private BlockView area;

	@Shadow
	private Entity focusedEntity;

	@Shadow
	private boolean thirdPerson;

	@Shadow
	public abstract Vec3d getPos();

	@Shadow
	public abstract float getYaw();

	@Shadow
	public abstract float getPitch();

	@Shadow
	protected abstract void setPos(double x, double y, double z);

	@Shadow
	protected abstract void setRotation(float yaw, float pitch);

	@org.spongepowered.asm.mixin.Unique
	private static boolean ballsports$sightlineClear(net.minecraft.client.MinecraftClient mc,
													 Entity focusedEntity, Vec3d focus, Vec3d eye) {
		net.minecraft.util.math.Box lens = new net.minecraft.util.math.Box(eye, eye).expand(.16);
		if (!io.github.hiroaaaa.ballsports.core.util.LoadedArea.loaded(mc.world,
				new net.minecraft.util.math.Box(focus, eye).expand(.16))
				|| mc.world.getBlockCollisions(focusedEntity, lens).iterator().hasNext()) return false;
		return mc.world.raycast(new net.minecraft.world.RaycastContext(focus, eye,
				net.minecraft.world.RaycastContext.ShapeType.COLLIDER,
				net.minecraft.world.RaycastContext.FluidHandling.NONE, focusedEntity)).getType()
				== net.minecraft.util.hit.HitResult.Type.MISS;
	}

	@Inject(method = "update", at = @At("TAIL"))
	private void ballsports$onCameraUpdate(BlockView area, Entity focusedEntity, boolean thirdPerson,
										   boolean inverseView, float tickDelta, CallbackInfo ci) {
		net.minecraft.client.MinecraftClient mc = net.minecraft.client.MinecraftClient.getInstance();
		MoleRouletteBlockEntity machine = MoleRouletteClient.getCameraMachine(mc);
		if (machine != null && focusedEntity == mc.player) {
			if (machine.getClientView() != null && machine.getClientView().phase.usesCinematicCamera()) {
				MoleRouletteClientAnimator.ResolveAnim anim = MoleRouletteClientAnimator.getMachineAnim(machine.getPos());
				if (anim == null) return;
				Vec3d[] whip = MoleRouletteClientAnimator.whipCamera(anim,
						(from, to) -> ballsports$sightlineClear(mc, focusedEntity, from, to));
				Vec3d[] bonk = whip == null ? MoleRouletteClientAnimator.bonkCamera(anim,
						(from, to) -> ballsports$sightlineClear(mc, focusedEntity, from, to)) : null;
				Vec3d[] sideCands = (whip == null && bonk == null) ? MoleRouletteClientAnimator.sideCameraCandidates(anim) : null;
				Vec3d focus;
				Vec3d eye;
				if (sideCands != null) {
					// Smart wall flip: try preferred low-pitch side/front, flip to opposite side/angled low shots, never overhead.
					focus = sideCands[0];
					final Vec3d fRef = focus;
					double[][] rel = new double[sideCands.length][3];
					for (int i = 0; i < sideCands.length; i++) {
						rel[i][0] = sideCands[i].x;
						rel[i][1] = sideCands[i].y;
						rel[i][2] = sideCands[i].z;
					}
					double[] picked = io.github.hiroaaaa.ballsports.moleroulette.core.MoleRouletteGeometry.chooseSideCamera(
							rel, pt -> ballsports$sightlineClear(mc, focusedEntity, fRef, new Vec3d(pt[0], pt[1], pt[2])));
					eye = new Vec3d(picked[0], picked[1], picked[2]);
				} else if (bonk != null) {
					focus = bonk[0];
					eye = bonk[1];
				} else {
					if (whip != null && whip.length == 0) return;
					Vec3d[] shot = whip != null ? whip : MoleRouletteClientAnimator.camera(anim);
					focus = shot[0];
					eye = shot[1];
					if (whip == null || anim.tick() > io.github.hiroaaaa.ballsports.moleroulette.core.MoleAnimationTimeline.WHIP_LAUNCH) {
						boolean wall = anim.flight != null && anim.flight.wall() && anim.tick() >= anim.flight.impact;
						Vec3d ray = eye.subtract(focus);
						eye = null;
                        if (wall && anim.isTailPull()) {
                            final Vec3d target = focus;
                            double[] shotOffset = anim.flight.pullCamera(ray.x, ray.y, ray.z, d -> {
                                Vec3d to = target.add(d[0],d[1],d[2]);
                                return ballsports$sightlineClear(mc,focusedEntity,target,to)
                                        && ballsports$sightlineClear(mc,focusedEntity,target.add(0,-.78,0),to)
                                        && ballsports$sightlineClear(mc,focusedEntity,target.add(0,.5,0),to);
                            });
                            if (shotOffset != null) eye = target.add(shotOffset[0],shotOffset[1],shotOffset[2]);
                        }
						for (int i = 0; i < 8 && eye == null; i++) {
							Vec3d offset = ray;
							double lift = 0.0;
							if (wall) {
								if (i%2 != 0) {
									offset = new Vec3d(anim.flight.nx == 0 ? -ray.x : ray.x, ray.y,
											anim.flight.nz == 0 ? -ray.z : ray.z);
								}
								lift = (i / 2) * 0.45;
							} else {
								// Prefer horizontal flips & azimuth turns at the same low elevation before any slight lift.
								if (i == 1) offset = ray.rotateY((float)Math.PI);
								else if (i >= 2 && i < 6) offset = ray.rotateY((i%2 == 0 ? 1 : -1) * (i < 4 ? 0.70F : 1.40F));
								else if (i >= 6) lift = (i - 5) * 0.25;
							}
							Vec3d candidate = focus.add(offset).add(0, lift, 0);
							if (ballsports$sightlineClear(mc, focusedEntity, focus, candidate)) eye = candidate;
						}
						if (eye == null) return;
					}
				}
				this.thirdPerson = true;
				Vec3d viewRay = eye.subtract(focus);
				setPos(eye.x, eye.y, eye.z);
				setRotation((float)Math.toDegrees(Math.atan2(viewRay.x, -viewRay.z)),
						(float)Math.toDegrees(Math.atan2(viewRay.y, viewRay.horizontalLength())));
				return;
			}
			// Spectator god-view during HIDE_PHASE / ATTACK_PHASE / SUPPLY / DISCARD_OVERFLOW.
			if (MoleRouletteClient.isSpectatingMachine(machine.getPos())
					&& machine.getClientView() != null && machine.getClientView().phase.isRunning()) {
				Vec3d center = Vec3d.ofBottomCenter(machine.getPos());
				double[][] raw = io.github.hiroaaaa.ballsports.moleroulette.core.MoleRouletteGeometry
						.spectatorGodCameraCandidates(MoleRouletteClient.getSpectatorOrbitYaw(),
								io.github.hiroaaaa.ballsports.moleroulette.MoleRouletteBlock.facingToYawDegrees(machine.facing()));
				Vec3d focus = center.add(raw[0][0], raw[0][1], raw[0][2]);
				Vec3d eye = null;
				for (int i = 1; i < raw.length; i++) {
					Vec3d cand = center.add(raw[i][0], raw[i][1], raw[i][2]);
					if (ballsports$sightlineClear(mc, focusedEntity, focus, cand)) {
						eye = cand;
						break;
					}
				}
				if (eye == null) {
					eye = center.add(raw[1][0], raw[1][1], raw[1][2]);
				}
				this.thirdPerson = true;
				Vec3d viewRay = eye.subtract(focus);
				setPos(eye.x, eye.y, eye.z);
				setRotation((float) Math.toDegrees(Math.atan2(viewRay.x, -viewRay.z)),
						(float) Math.toDegrees(Math.atan2(viewRay.y, viewRay.horizontalLength())));
				return;
			}
			// Vanilla already interpolated the eye and view for this frame. Keep both untouched.
			if (machine.getClientView() != null && machine.getClientView().phase.isHiderConcealed()) return;
		}
		if (!thirdPerson && focusedEntity == net.minecraft.client.MinecraftClient.getInstance().player) {
			float dip = VolleyClient.dip(tickDelta);
			if (dip > 0) {
				Vec3d eye = getPos();
				setPos(eye.x,eye.y-.26*dip,eye.z);
				setRotation(getYaw()+VolleyClient.cameraYaw()*dip,getPitch()+3*dip);
				return;
			}
		}
		io.github.hiroaaaa.ballsports.sport.soccer.client.SoccerCloseupCamera.CameraOverride soccerCloseup =
				io.github.hiroaaaa.ballsports.sport.soccer.client.SoccerCloseupCamera.computeCameraOverride(
						this.area, this.focusedEntity, getPos(), getYaw(), getPitch(), tickDelta);
		if (soccerCloseup != null) {
			if (soccerCloseup.forceThirdPerson) {
				this.thirdPerson = true;
			}
			setPos(soccerCloseup.x, soccerCloseup.y, soccerCloseup.z);
			setRotation(soccerCloseup.yaw, soccerCloseup.pitch);
			return;
		}
		io.github.hiroaaaa.ballsports.sport.hockey.client.HockeyCloseupCamera.CameraOverride hockeyCloseup =
				io.github.hiroaaaa.ballsports.sport.hockey.client.HockeyCloseupCamera.computeCameraOverride(
						this.area, this.focusedEntity, getPos(), getYaw(), getPitch(), tickDelta);
		if (hockeyCloseup != null) {
			if (hockeyCloseup.forceThirdPerson) {
				this.thirdPerson = true;
			}
			setPos(hockeyCloseup.x, hockeyCloseup.y, hockeyCloseup.z);
			setRotation(hockeyCloseup.yaw, hockeyCloseup.pitch);
			return;
		}
		BilliardsAimController.CameraTarget target = BilliardsAimController.computeCameraOverride(
				this.area, this.focusedEntity, this.thirdPerson, getPos(), getYaw(), getPitch());
		if (target != null) {
			setRotation(target.yaw, target.pitch);
			setPos(target.pos.x, target.pos.y, target.pos.z);
			return;
		}
		TableTopDownCamera.CameraOverride tabletop = TableTopDownCamera.computeCameraOverride(
				this.area, this.focusedEntity, this.thirdPerson, getPos(), getYaw(), getPitch());
		if (tabletop != null) {
			if (TableTopDownCamera.airExternal()) this.thirdPerson=true;
			setRotation(tabletop.yaw, tabletop.pitch);
			setPos(tabletop.x, tabletop.y, tabletop.z);
		}
	}
}

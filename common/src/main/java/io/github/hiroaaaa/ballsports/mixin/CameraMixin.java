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

	@Inject(method = "update", at = @At("TAIL"))
	private void ballsports$onCameraUpdate(BlockView area, Entity focusedEntity, boolean thirdPerson,
										   boolean inverseView, float tickDelta, CallbackInfo ci) {
		net.minecraft.client.MinecraftClient mc = net.minecraft.client.MinecraftClient.getInstance();
		MoleRouletteBlockEntity machine = MoleRouletteClient.getActiveMachine(mc);
		if (machine != null && focusedEntity == mc.player) {
			if (MoleRouletteClient.externalCamera()) {
				MoleRouletteClientAnimator.ResolveAnim anim = MoleRouletteClientAnimator.getMachineAnim(machine.getPos());
				if (anim == null) return;
				this.thirdPerson = true;
				Vec3d[] shot = MoleRouletteClientAnimator.camera(anim);
				Vec3d focus = shot[0];
				Vec3d ray = shot[1].subtract(focus);
				// Multi-point sightline avoidance: if low walls block the primary ray, probe higher sightlines.
				Vec3d chosenRay = ray;
				Vec3d eye = focus;
				double bestClear = -1.0;
				for (double lift : new double[]{0.0, 0.75, 1.5, 2.25}) {
					Vec3d candidate = ray.add(0.0, lift, 0.0);
					double clearFrac = 1.0;
					Vec3d lastClear = focus;
					int steps = Math.max(1, (int)Math.ceil(candidate.length() / 0.1));
					for (int i = 1; i <= steps; i++) {
						double frac = i / (double)steps;
						Vec3d point = focus.add(candidate.multiply(frac));
						net.minecraft.util.math.Box lens = new net.minecraft.util.math.Box(point, point).expand(0.16);
						if (!io.github.hiroaaaa.ballsports.core.util.LoadedArea.loaded(mc.world, lens)
								|| mc.world.getBlockCollisions(focusedEntity, lens).iterator().hasNext()) {
							clearFrac = (i - 1) / (double)steps;
							break;
						}
						lastClear = point;
					}
					if (clearFrac > bestClear) {
						bestClear = clearFrac;
						chosenRay = candidate;
						eye = lastClear;
					}
					if (clearFrac >= 0.99) break;
				}
				setPos(eye.x, eye.y, eye.z);
				setRotation((float)Math.toDegrees(Math.atan2(chosenRay.x, -chosenRay.z)),
						(float)Math.toDegrees(Math.atan2(chosenRay.y, chosenRay.horizontalLength())));
				return;
			}
			if (machine.getClientHiderEntityId() == focusedEntity.getId()) {
				this.thirdPerson = false;
				Vec3d center = Vec3d.ofCenter(machine.getPos());
				Vec3d head = focusedEntity.getEyePos();
				setPos(head.x, Math.min(center.y+1.45, Math.max(center.y+.45, head.y)), head.z);
				setRotation(focusedEntity.getYaw(tickDelta), focusedEntity.getPitch(tickDelta));
				return;
			}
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

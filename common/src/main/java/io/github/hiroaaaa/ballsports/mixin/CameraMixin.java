package io.github.hiroaaaa.ballsports.mixin;

import io.github.hiroaaaa.ballsports.core.client.TableTopDownCamera;
import io.github.hiroaaaa.ballsports.sport.volleyball.client.VolleyClient;
import io.github.hiroaaaa.ballsports.sport.billiards.client.BilliardsAimController;
import io.github.hiroaaaa.ballsports.moleroulette.client.MoleRouletteClient;
import io.github.hiroaaaa.ballsports.moleroulette.MoleRouletteBlockEntity;
import net.minecraft.client.render.Camera;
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
			boolean show = machine.getClientView().phase.isResolve();
			if (show || machine.getClientHiderEntityId() == focusedEntity.getId()) {
				this.thirdPerson = show;
				Vec3d center = Vec3d.ofCenter(machine.getPos());
				float yaw = machine.facing().asRotation();
				Vec3d eye = center.add(0, 5.7, 0).subtract(Vec3d.fromPolar(0, yaw).multiply(5));
				Vec3d overhead = center.add(0, 7, 0);
				if (show && mc.world.isSpaceEmpty(new net.minecraft.util.math.Box(eye, eye).expand(.2))
						&& mc.world.raycast(new net.minecraft.world.RaycastContext(center.add(0, 3.4, 0), eye,
								net.minecraft.world.RaycastContext.ShapeType.COLLIDER, net.minecraft.world.RaycastContext.FluidHandling.NONE,
								focusedEntity)).getType() == net.minecraft.util.hit.HitResult.Type.MISS) {
					setPos(eye.x, eye.y, eye.z);
					setRotation(yaw, 31);
				} else if (show && mc.world.isSpaceEmpty(new net.minecraft.util.math.Box(overhead, overhead).expand(.2))) {
					setPos(center.x, center.y+7, center.z);
					setRotation(yaw, 90);
				} else {
					this.thirdPerson = false;
					Vec3d head = focusedEntity.getEyePos();
					setPos(head.x, show ? head.y : Math.min(center.y+1.45, Math.max(center.y+.45, head.y)), head.z);
					setRotation(focusedEntity.getYaw(tickDelta), focusedEntity.getPitch(tickDelta));
				}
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

package io.github.hiroaaaa.ballsports.sport.baseball.core;

import io.github.hiroaaaa.ballsports.sport.baseball.core.BaseballPhysics.V;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.*;

class MaidBatPoseTest {
	@Test
	void completeBatClearsRotatingHeadOnBothRigs() {
		double minimum = Double.POSITIVE_INFINITY;
		int samples = 0;
		for (int rig=0;rig<2;rig++) {
			for (int x=-1;x<=1;x++) for (int y=-1;y<=1;y++) {
				for (int frame=-2;frame<=Batting.END*20;frame++) {
					MaidBatPose pose = frame == -2 ? MaidBatPose.carry() : MaidBatPose.swing(x,y,frame/20.0);
					V wrist = pose.wrist(rig == 0 ? 0.44 : 0.40,rig == 0 ? 0.25 : 0.20);
					for (int yaw=-90;yaw<=90;yaw+=30) for (int pitch=-45;pitch<=45;pitch+=15) {
						double angle = Math.toRadians(yaw), tilt = Math.toRadians(pitch);
						V head = new V(0.25*Math.sin(tilt)*Math.sin(angle),
								1.125+0.25*Math.cos(tilt),0.25*Math.sin(tilt)*Math.cos(angle));
						V grip = pose.safeGrip(wrist,head);
						V base = grip.add(pose.axis.scale(-6*MaidBatPose.SCALE/16));
						V tip = grip.add(pose.axis.scale(24*MaidBatPose.SCALE/16));
						V segment = tip.add(base.scale(-1));
						V relative = head.add(base.scale(-1));
						double t = Math.max(0,Math.min(1,relative.dot(segment)/segment.dot(segment)));
						double clearance = relative.add(segment.scale(-t)).length()-0.46-0.091;
						assertTrue(clearance>0);
						minimum = Math.min(minimum,clearance);
						samples++;
					}
				}
			}
		}
		System.out.printf("Maid bat: %d poses, minimum clearance %.5f blocks%n",samples,minimum);
	}

	@Test
	void batPointsOutwardAndReturnsContinuously() {
		assertTrue(MaidBatPose.carry().axis.y<0);
		assertTrue(MaidBatPose.carry().axis.x>0);
		for (int x=-1;x<=1;x++) for (int y=-1;y<=1;y++) {
			MaidBatPose ready = MaidBatPose.swing(x,y,0);
			assertTrue(ready.axis.x>0 && ready.axis.y>0);
			assertTrue(MaidBatPose.swing(x,y,3).axis.z>0.9);
			assertTrue(MaidBatPose.swing(x,y,7).axis.x<0 && MaidBatPose.swing(x,y,7).axis.y>0);
			V last = ready.axis;
			for (int i=1;i<=300;i++) {
				V next = MaidBatPose.swing(x,y,i/20.0).axis;
				assertTrue(next.dot(last)>0.99);
				last = next;
			}
			assertEquals(1,ready.axis.dot(last),1e-7);
		}
	}
}

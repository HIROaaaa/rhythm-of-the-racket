package io.github.hiroaaaa.ballsports.sport.baseball.core;

import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import io.github.hiroaaaa.ballsports.sport.baseball.core.BaseballPhysics.Flight;
import io.github.hiroaaaa.ballsports.sport.baseball.core.BaseballPhysics.V;
import org.junit.jupiter.api.Test;

import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.util.List;

import static org.junit.jupiter.api.Assertions.*;

class BaseballPolishTest {
	@Test
	void escapeOnlyExitsAnActiveStanceOnGameplayPress() {
		Batting b = new Batting();
		assertFalse(b.leaveForMenu(true,false));
		b.enter(30,1);
		assertFalse(b.leaveForMenu(false,false));
		assertFalse(b.leaveForMenu(true,true));
		assertTrue(b.active);
		assertTrue(b.leaveForMenu(true,false));
		assertFalse(b.active);
		assertFalse(b.leaveForMenu(false,true));
		assertFalse(b.leaveForMenu(true,true));
		assertFalse(b.leaveForMenu(true,false));
	}

	@Test
	void menuChangesInvalidateDelayedMachineReplies() {
		Batting.MachineRequest request = new Batting.MachineRequest();
		request.begin(38, 10);
		request.cancel();
		assertFalse(request.accept(38, 11, false));
		request.begin(38, 12);
		assertFalse(request.accept(38, 13, true));
		assertFalse(request.accept(38, 14, false));
		request.begin(38, 15);
		assertFalse(request.accept(39, 16, false));
		assertTrue(request.accept(38, 17, false));
		assertFalse(request.accept(38, 18, false));
		request.begin(38, 19);
		assertFalse(request.accept(38, 60, false));
	}

	@Test
	void swingClockSurvivesSnapshotsWithoutRestartingOrSkippingFollowThrough() {
		Practice.SwingClock clock = new Practice.SwingClock();
		clock.sync(123.25,0.75,42);
		for (int i=0; i<15; i++) {
			if (i%3==2) clock.sync(123.25,i+1.75,42+i);
			assertEquals(i+0.75,clock.elapsed(42+i),1e-6);
		}
		clock.sync(123.25,0.5,60);
		assertTrue(clock.elapsed(60) >= Batting.END);
		clock.sync(200,-0.25,80);
		assertEquals(0.25,clock.elapsed(80.5),1e-6);
	}

	@Test
	void windupRequiresSameReadyTargetAndRealStock() {
		Practice.Motion motion = new Practice.Motion();
		assertFalse(Practice.ready(true,false,true));
		assertTrue(Practice.ready(true,true,false));
		assertFalse(Practice.ready(false,true,false));
		assertTrue(Practice.ready(false,false,true));
		for (int i=0;i<26;i++) motion.advance(true,true,true,2);
		assertEquals(Practice.Motion.Phase.READY,motion.advance(true,true,false,2));
		assertEquals(0,motion.tick);
		int[] counts = {2,1,0,3};
		int spawned = 0;
		for (int i=0; i<10; i++) {
			int slot = Practice.stock(counts.length, s -> counts[s] > 0);
			if (slot < 0) continue;
			assertEquals(i<2 ? 0 : i==2 ? 1 : 3,slot);
			if (Practice.release(slot, () -> false, s -> counts[s]--)) fail();
			if (Practice.release(slot, () -> true, s -> counts[s]--)) spawned++;
		}
		assertEquals(6,spawned);
		assertArrayEquals(new int[4],counts);
		assertFalse(Practice.release(-1, () -> { fail(); return true; }, s -> fail()));
	}

	@Test
	void projectedArcUsesRealSubstepsAndClipsAtPlate() {
		V axis = new V(0,0,1);
		double depth = Practice.MACHINE-0.68-0.54;
		for (int tier=0;tier<4;tier++) {
			assertEquals(new double[]{70,90,110,125}[tier],Practice.speed(tier)*3.6,0.5);
			for (BaseballPitchType type : BaseballPitchType.values()) {
				V target = new V(-0.18,0.57,depth);
				Flight f = Practice.aim(target,type,Practice.speed(tier),tier==3);
				List<V> arc = Practice.trace(f,axis,depth);
				assertTrue(arc.size()>=10);
				V last = arc.get(arc.size()-1);
				assertEquals(0,last.add(target.scale(-1)).length(),0.012);
				assertEquals(0,last.add(Practice.predict(f,axis,depth).point.scale(-1)).length(),1e-9);
				assertTrue(Practice.trace(f,axis.scale(-1),depth).isEmpty());
				assertTrue(arc.get(arc.size()/2).y>target.y/2);
			}
		}
		assertTrue(Practice.pitchSpeed(4)<=36);
		Flight drive = BaseballPhysics.hit(0,0.31,0,14,-160,0).flight(axis);
		V pos = new V(0,1.1,0);
		for (int i=0; i<1200 && pos.y>0 && pos.z<110; i++) {
			drive = drive.step();
			pos = pos.add(drive.velocity.scale(BaseballPhysics.DT));
		}
		assertTrue(pos.z >= 110 && pos.y > 0);
		assertEquals(BaseballHitResult.Kind.HOME_RUN,BaseballPhysics.hit(0,0.31,0,14,-160,0).kind);
	}

	@Test
	void continuousHighBayAndClearEntrance() {
		assertTrue(Practice.BACK<=-8);
		assertTrue(Practice.HALF>=6);
		for (int x=-4;x<=4;x++) assertTrue(Practice.roof(x)>=17);
		assertTrue(Practice.roof(0)>Practice.roof(Practice.HALF));
		for (int z=Practice.BACK;z<=2;z++) for (int y=1;y<=3;y++) assertTrue(Practice.clearLane(0,y,z));
		assertEquals(18,Practice.MACHINE);
		assertEquals(22,Practice.WALL);
	}

	@Test
	void glovePartsDoNotIntersect() throws Exception {
		String resource = "/assets/ballsports/models/item/baseball_glove.json";
		try (InputStreamReader in = new InputStreamReader(getClass().getResourceAsStream(resource),StandardCharsets.UTF_8)) {
			JsonObject model = JsonParser.parseReader(in).getAsJsonObject();
			JsonArray parts = model.getAsJsonArray("elements");
			int web = 0;
			for (int i=0;i<parts.size();i++) {
				JsonObject part = parts.get(i).getAsJsonObject();
				if (part.has("name") && part.get("name").getAsString().startsWith("web")) {
					web++;
					assertTrue(edge(part,"from",0)>=edge(parts.get(20),"to",0));
					assertTrue(edge(part,"to",0)<=edge(parts.get(4),"from",0));
					assertTrue(edge(part,"to",1)<edge(parts.get(22),"to",1));
				}
				for (int j=0;j<i;j++) {
					boolean overlap = true;
					for (int axis=0;axis<3;axis++) {
						overlap &= edge(part,"to",axis)>edge(parts.get(j),"from",axis)
								&& edge(part,"from",axis)<edge(parts.get(j),"to",axis);
					}
					assertFalse(overlap, "intersecting pieces "+i+" and "+j);
				}
			}
			assertEquals(6,web);
			for (String view : new String[]{"firstperson_","thirdperson_"}) for (String hand : new String[]{"lefthand","righthand"}) {
				JsonObject transform = model.getAsJsonObject("display").getAsJsonObject(view+hand);
				assertTrue(edge(transform,"scale",0)<=0.60);
			}
		}
	}

	private static double edge(JsonElement part, String which, int axis) {
		return part.getAsJsonObject().getAsJsonArray(which).get(axis).getAsDouble();
	}
}

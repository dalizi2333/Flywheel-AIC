package dev.engine_room.flywheel.scene;

import java.nio.ByteBuffer;
import java.util.Map;

import dev.engine_room.flywheel.api.render.ModelData;

/** Neutral head angles from YesSteveModel builtin/default/animations/tac.animation.json (CC0).
 * The desktop player does not run Molang or require game state. */
public enum Preset {
	IDLE("idle"), WAVE("wave"), NOD("nod"),
	HOLD_PISTOL("tac:hold:pistol",
			r("UpBody",8.6439,29.7174,4.30963), r("AllHead",0,-27.5,0), r("Head",-7.5,0,-5),
			r("Arm",0,-10,0), p("LeftArm",-59.10457,50.49724,-29.96831,0,.3,.1),
			r("LeftForeArm",-70.5,0,0), p("RightArm",-20.97987,-11.09662,19.63282,0,.5,0),
			r("RightForeArm",-102,-14,0), p("RightHandLocator",10,0,15,-.23578,-.93878,.68718)),
	AIM_PISTOL("tac:aim:pistol",
			r("UpBody",8.6439,29.7174,4.30963), r("AllHead",0,-27.5,0), r("Head",-7.5,0,-10),
			r("Arm",0,-10,0), p("LeftArm",-84.60457,13.99724,-8.96831,0,.3,.1),
			r("LeftForeArm",-25,0,0), p("RightArm",-83.97987,-21.09662,-12.36718,0,.5,0),
			r("RightForeArm",-25,0,0), p("RightHandLocator",9.52875,4.23738,3.7343,-.03246,-.98552,.6024),
			r("long_h1",0,0,10)),
	HOLD_RIFLE("tac:hold:rifle",
			r("UpBody",11.2282,35.1606,.49284), r("Head",-31.9447,4.6076,3.6452), r("AllHead",35.11203,-33.45895,-6.50482),
			p("Arm",-7.8865,.8611,-2.2145,.5,-.4,0), p("LeftArm",-17.39639,28.23198,7.90292,0,0,-2),
			r("LeftForeArm",-81.29699,9.02325,9.84176), p("RightArm",-16.09817,-40.02551,33.00563,-1,0,0),
			r("RightForeArm",-91.18732,-19.26684,-8.85264), p("RightHandLocator",-16.00003,24.55682,20.97172,-.5087,-.82565,-.24399)),
	AIM_RIFLE("tac:aim:rifle",
			r("UpBody",11.2282,35.1606,0), r("Head",0,0,0), r("AllHead",10.38932,-33.09108,-19.35265),
			p("Arm",-7.8865,.8611,-2.2145,0,.6,0), p("LeftArm",-41.19035,5.07764,-18.29958,0,0,-2),
			r("LeftForeArm",-71.80856,-13.47157,35.3335), p("RightArm",-55.81445,-36.8971,45.6541,-1,0,0),
			r("RightForeArm",-96.1209,.72919,-9.25873), p("RightHandLocator",21.34874,17.6752,21.12687,.6682,-.85985,.38802),
			r("long_h1",0,0,10));

	public final String id;
	private final Joint[] joints;

	Preset(String id, Joint... joints) {
		this.id = id;
		this.joints = joints;
	}

	public boolean armed() { return joints.length != 0; }

	public static Preset parse(String name) {
		for (var preset : values()) if (preset.id.equals(name)) return preset;
		throw new IllegalArgumentException("Unknown pose " + name);
	}

	private record Joint(String name, double x, double y, double z, double dx, double dy, double dz) {
		void add(Integer index, ByteBuffer pose) {
			if (index == null) return;
			int i = index * ModelData.LOCAL_BYTES;
			pose.putFloat(i, pose.getFloat(i) - (float)Math.toRadians(x));
			pose.putFloat(i+4, pose.getFloat(i+4) - (float)Math.toRadians(y));
			pose.putFloat(i+8, pose.getFloat(i+8) + (float)Math.toRadians(z));
			pose.putFloat(i+16, pose.getFloat(i+16) - (float)dx / 16);
			pose.putFloat(i+20, pose.getFloat(i+20) + (float)dy / 16);
			pose.putFloat(i+24, pose.getFloat(i+24) + (float)dz / 16);
		}
	}

	private static Joint r(String name, double x, double y, double z) {
		return p(name,x,y,z,0,0,0);
	}

	private static Joint p(String name, double x, double y, double z, double dx, double dy, double dz) {
		return new Joint(name,x,y,z,dx,dy,dz);
	}

	void bind(Map<String,Integer> slots, ByteBuffer pose) {
		for (var j : joints) {
			if (slots.containsKey(j.name)) j.add(slots.get(j.name), pose);
			else if (j.name.equals("Arm")) {
				j.add(slots.get("LeftArm"), pose);
				j.add(slots.get("RightArm"), pose);
			} else if (j.name.equals("AllHead")) j.add(slots.get("Head"), pose);
		}
	}
}

package net.createmod.catnip.animation;

/** Compile-only stand-in (src/ponderapi/README.md). */
public class LerpedFloat {
	public LerpedFloat chase(double value, double speed, Chaser chaseFunction) {
		throw new UnsupportedOperationException("stand-in");
	}

	public float getChaseTarget() {
		throw new UnsupportedOperationException("stand-in");
	}

	public interface Chaser {
		Chaser EXP = (c, s, t) -> (float) c;

		float chase(double current, double speed, double target);
	}
}

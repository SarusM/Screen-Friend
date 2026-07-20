package dev.screenfriend.render;

import net.minecraft.client.model.HumanoidModel;
import net.minecraft.client.model.geom.ModelPart;

/**
 * The seated pose for a biped friend, applied in fractions.
 *
 * <p>Minecraft gives a biped no sitting animation. The nearest thing is the
 * riding pose, which vanilla applies as a boolean: legs at their folded angle
 * or not at all. A friend also has to be lowered onto its ground line to meet
 * that pose, whose seat is otherwise mid-air.
 *
 * <p>Done as two independent switches those read as teleporting — the legs shut
 * in a single frame while the body slid down after them, so the mob hung fully
 * seated in the air and sank. Taking a fraction of the same blend that drives
 * the drop makes it one movement: the knees bend as the body comes down and the
 * feet stay near the ground line, which is what sitting down looks like.
 */
public final class SeatedPose {

	/** Leg pitch at a full fold — the angle vanilla's riding pose snaps to. */
	private static final float LEG_X_ROT = -1.4137167F;
	/** Knees splayed outward, as that pose also does. */
	private static final float LEG_Y_ROT = (float) (Math.PI / 10);
	private static final float LEG_Z_ROT = 0.07853982F;
	/** Arms lifted, matching the riding pose's own raise. */
	private static final float ARM_X_ROT = (float) (-Math.PI / 5);

	private SeatedPose() {
	}

	/**
	 * @param blend 0 leaves the model exactly as posed, 1 is fully seated
	 */
	public static void fold(HumanoidModel<?> model, float blend) {
		model.rightArm.xRot += ARM_X_ROT * blend;
		model.leftArm.xRot += ARM_X_ROT * blend;
		// Lerped from wherever the walk cycle left each leg, so a friend that
		// sits down mid-stride folds out of its actual stance instead of
		// snapping to a neutral one first.
		toward(model.rightLeg, LEG_X_ROT, LEG_Y_ROT, LEG_Z_ROT, blend);
		toward(model.leftLeg, LEG_X_ROT, -LEG_Y_ROT, -LEG_Z_ROT, blend);
	}

	private static void toward(ModelPart leg, float xRot, float yRot, float zRot, float blend) {
		leg.xRot += (xRot - leg.xRot) * blend;
		leg.yRot += (yRot - leg.yRot) * blend;
		leg.zRot += (zRot - leg.zRot) * blend;
	}
}

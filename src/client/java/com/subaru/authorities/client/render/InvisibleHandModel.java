package com.subaru.authorities.client.render;

import net.minecraft.client.model.geom.ModelPart;
import net.minecraft.client.model.geom.PartPose;
import net.minecraft.client.model.geom.builders.CubeListBuilder;
import net.minecraft.client.model.geom.builders.LayerDefinition;
import net.minecraft.client.model.geom.builders.MeshDefinition;
import net.minecraft.client.model.geom.builders.PartDefinition;

import java.util.NoSuchElementException;

/**
 * 3D model of the Invisible Providence hand: a tapered shadow forearm, a
 * wrist, a palm, and two-part fingers and thumb. The model points along +Z
 * with +Y up and +X right. One pixel is 1/16 of a block.
 */
public final class InvisibleHandModel {
	private static final float[] FINGER_X = {-3.45F, -1.15F, 1.15F, 3.45F};

	public final ModelPart root;
	public final ModelPart[] fingers;
	public final ModelPart[] tips;
	public final ModelPart thumb;
	public final ModelPart thumbTip;

	public InvisibleHandModel() {
		MeshDefinition mesh = new MeshDefinition();
		PartDefinition rootDef = mesh.getRoot();

		// Forearm: comes out of the user's chest.
		rootDef.addOrReplaceChild("arm", CubeListBuilder.create().texOffs(0, 0)
				.addBox(-3.0F, -3.0F, -13.0F, 6.0F, 6.0F, 13.0F), PartPose.ZERO);
		// Wrist: a little thinner than the forearm and the palm.
		rootDef.addOrReplaceChild("wrist", CubeListBuilder.create().texOffs(0, 20)
				.addBox(-2.5F, -2.5F, -1.0F, 5.0F, 5.0F, 3.0F), PartPose.ZERO);

		// Palm.
		PartDefinition palm = rootDef.addOrReplaceChild("palm", CubeListBuilder.create().texOffs(20, 20)
				.addBox(-4.5F, -1.5F, 1.0F, 9.0F, 3.0F, 8.0F), PartPose.ZERO);

		// Four fingers, each with a base and a tip, pivoted at the knuckles.
		this.fingers = new ModelPart[FINGER_X.length];
		this.tips = new ModelPart[FINGER_X.length];
		for (int i = 0; i < FINGER_X.length; i++) {
			PartDefinition finger = palm.addOrReplaceChild("finger" + i, CubeListBuilder.create().texOffs(0, 32)
							.addBox(-0.85F, -0.8F, 0.0F, 1.7F, 1.6F, 6.0F),
					PartPose.offsetAndRotation(FINGER_X[i], 0.0F, 9.0F, 0.12F, 0.0F, 0.0F));
			finger.addOrReplaceChild("tip" + i, CubeListBuilder.create().texOffs(20, 32)
							.addBox(-0.75F, -0.7F, 0.0F, 1.5F, 1.4F, 5.5F),
					PartPose.offsetAndRotation(0.0F, 0.0F, 6.0F, 0.10F, 0.0F, 0.0F));
		}

		// Thumb on the left side of the palm, with a base and a tip.
		PartDefinition thumbDef = palm.addOrReplaceChild("thumb", CubeListBuilder.create().texOffs(40, 0)
						.addBox(0.0F, -0.9F, 0.0F, 1.8F, 1.8F, 4.0F),
					PartPose.offsetAndRotation(-4.2F, 0.2F, 2.2F, 0.30F, -0.65F, 0.35F));
		thumbDef.addOrReplaceChild("thumb_tip", CubeListBuilder.create().texOffs(40, 10)
						.addBox(0.0F, -0.85F, 0.0F, 1.6F, 1.7F, 3.5F),
					PartPose.offsetAndRotation(0.0F, 0.0F, 4.0F, 0.15F, 0.0F, 0.0F));

		this.root = LayerDefinition.create(mesh, 64, 64).bakeRoot();
		ModelPart palmPart = childOrNull(this.root, "palm");
		this.thumb = childOrNull(palmPart, "thumb");
		this.thumbTip = childOrNull(this.thumb, "thumb_tip");
		for (int i = 0; i < FINGER_X.length; i++) {
			this.fingers[i] = childOrNull(palmPart, "finger" + i);
			this.tips[i] = childOrNull(this.fingers[i], "tip" + i);
		}
	}

	/** Finds a child part, or returns null if it is missing. */
	private static ModelPart childOrNull(ModelPart parent, String name) {
		if (parent == null) {
			return null;
		}
		try {
			return parent.getChild(name);
		} catch (NoSuchElementException e) {
			return null;
		}
	}

	/**
	 * Sets the finger pose for this frame. Positive X rotation curls the
	 * fingers down toward the palm.
	 *
	 * @param curl  0 = relaxed open hand, about 1.3 = tight fist
	 * @param time  animation time in ticks
	 * @param spread finger spread (0 = fingers together)
	 */
	public void pose(float curl, float time, float spread) {
		for (int i = 0; i < fingers.length; i++) {
			float wobble = (float) Math.sin(time * 0.13F + i * 1.3F) * 0.05F;
			ModelPart base = fingers[i];
			if (base != null) {
				base.xRot = 0.10F + curl * 0.85F + wobble - 0.03F * i;
				base.yRot = (i - 1.5F) * spread;
				base.zRot = 0.0F;
			}
			ModelPart tip = tips[i];
			if (tip != null) {
				tip.xRot = 0.08F + curl * 1.05F + wobble * 0.5F - 0.02F * i;
			}
		}
		if (thumb != null) {
			thumb.xRot = 0.30F + curl * 0.50F;
			thumb.yRot = -0.65F - spread * 1.1F;
			thumb.zRot = 0.35F;
		}
		if (thumbTip != null) {
			thumbTip.xRot = 0.15F + curl * 0.55F;
		}
	}
}

package com.subaru.authorities.client;

import com.subaru.authorities.network.ProvidenceStatePayload;

/**
 * Client-side copy of the hand state that the server sends to the hand owner.
 * The 3D hand model uses it to know where to draw the hand and how to animate it.
 */
public final class ClientProvidenceState {
	public static volatile boolean out;
	public static volatile int grabbedEntityId = -1;
	public static volatile int anim;
	public static int outTicks;
	private static int prevOutTicks;
	public static int grabTicks;
	private static int prevGrabTicks;

	private ClientProvidenceState() {
	}

	public static void accept(ProvidenceStatePayload payload) {
		if (payload.out() != out || payload.grabbedEntityId() != grabbedEntityId) {
			grabTicks = 0;
			prevGrabTicks = 0;
		}
		out = payload.out();
		grabbedEntityId = payload.grabbedEntityId();
		anim = payload.anim();
		if (!out) {
			outTicks = 0;
			prevOutTicks = 0;
		}
	}

	public static void reset() {
		out = false;
		grabbedEntityId = -1;
		anim = 0;
		outTicks = 0;
		prevOutTicks = 0;
		grabTicks = 0;
		prevGrabTicks = 0;
	}

	public static void tick() {
		prevOutTicks = outTicks;
		if (out && outTicks < 1000) {
			outTicks++;
		} else if (!out) {
			outTicks = 0;
		}
		prevGrabTicks = grabTicks;
		if (grabTicks < 1000) {
			grabTicks++;
		}
	}

	/** Interpolated ticks since the hand came out. */
	public static float outTicks(float partialTick) {
		return prevOutTicks + (outTicks - prevOutTicks) * partialTick;
	}

	/** Interpolated ticks since the last grab change. */
	public static float grabTicks(float partialTick) {
		return prevGrabTicks + (grabTicks - prevGrabTicks) * partialTick;
	}
}

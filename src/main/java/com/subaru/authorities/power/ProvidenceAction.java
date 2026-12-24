package com.subaru.authorities.power;

/**
 * The actions the player can send to the Invisible Providence hand.
 */
public enum ProvidenceAction {
	/** Pull out the hand, or put it back. */
	TOGGLE,
	/** Latch onto the mob in front of the user, or let go of it. */
	GRAB,
	/** Lift the latched mob and smash it into the ground. */
	SMASH,
	/** Throw the latched mob far away. */
	THROW;

	public static ProvidenceAction fromOrdinal(int ordinal) {
		ProvidenceAction[] values = values();
		if (ordinal < 0 || ordinal >= values.length) {
			return TOGGLE;
		}
		return values[ordinal];
	}
}

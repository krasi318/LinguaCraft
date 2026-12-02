package com.linguacraft.learning;

import com.google.gson.annotations.SerializedName;

/** How exactly an answer must match. Written in config.json as "lenient" or "strict". */
public enum AnswerStrictness {
	/** Accents and special letters (ß, ı, ø, æ, œ, ...) are optional; spaces, hyphens and apostrophes are ignored. */
	@SerializedName("lenient") LENIENT,
	/** Every letter, accent, hyphen and apostrophe must be right. Only letter case and extra spaces are forgiven. */
	@SerializedName("strict") STRICT
}

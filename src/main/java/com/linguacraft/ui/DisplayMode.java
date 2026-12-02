package com.linguacraft.ui;

import com.google.gson.annotations.SerializedName;

/** Which names the HUD and tooltips show. Written in config.json as "both", "hide" or "reverse". */
public enum DisplayMode {
	/** Both names. */
	@SerializedName("both") BOTH,
	/** Only the learning-language name; hold the reveal key (H) to see the reference name. */
	@SerializedName("hide") HIDE,
	/** Only the reference name, so you recall the learning word yourself; hold H to see it. */
	@SerializedName("reverse") REVERSE
}

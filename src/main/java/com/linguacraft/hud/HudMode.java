package com.linguacraft.hud;

import com.google.gson.annotations.SerializedName;

/** How the look-at panel is shown. Written in config.json as "own", "jade" or "off". */
public enum HudMode {
	/** LinguaCraft draws its own panel. */
	@SerializedName("own") OWN,
	/** Add a line to Jade's panel instead. Falls back to OWN when Jade isn't installed. */
	@SerializedName("jade") JADE,
	@SerializedName("off") OFF
}

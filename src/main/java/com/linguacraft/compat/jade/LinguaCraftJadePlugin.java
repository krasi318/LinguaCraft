package com.linguacraft.compat.jade;

import com.linguacraft.LinguaCraftClient;
import com.linguacraft.compat.JadeCompat;
import com.linguacraft.hud.LookTarget;
import net.minecraft.resources.Identifier;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.level.block.Block;
import snownee.jade.api.BlockAccessor;
import snownee.jade.api.EntityAccessor;
import snownee.jade.api.IBlockComponentProvider;
import snownee.jade.api.IEntityComponentProvider;
import snownee.jade.api.ITooltip;
import snownee.jade.api.IWailaClientRegistration;
import snownee.jade.api.IWailaPlugin;
import snownee.jade.api.JadeIds;
import snownee.jade.api.config.IPluginConfig;

/**
 * Adds the learning-language name under the object name in Jade's panel (config "hudMode": "jade").
 *
 * <p>Registered through the "jade" entrypoint in fabric.mod.json. Only Jade asks for that entrypoint,
 * so without Jade installed this class, and every Jade class it uses, is never loaded.
 */
public final class LinguaCraftJadePlugin implements IWailaPlugin {
	static final Identifier UID = Identifier.fromNamespaceAndPath(LinguaCraftClient.MOD_ID, "learning_name");
	/** Jade's object name uses -10100; this puts our line straight after it. */
	static final int PRIORITY = -10000;

	@Override
	public void registerClient(IWailaClientRegistration registration) {
		registration.registerBlockComponent(BlockLine.INSTANCE, Block.class);
		registration.registerEntityComponent(EntityLine.INSTANCE, Entity.class);
		LinguaCraftClient.LOGGER.info("Jade found: the learning-language line can go into Jade's panel (\"hudMode\": \"jade\")");
	}

	/** Adds the learning-name line, or in hide mode puts the learning name in place of Jade's own name. */
	static void show(ITooltip tooltip, String key) {
		JadeCompat.hiddenNameReplacement(key).ifPresent(name -> tooltip.replace(JadeIds.CORE_OBJECT_NAME, name));
		JadeCompat.learningLine(key).ifPresent(tooltip::add);
	}

	enum BlockLine implements IBlockComponentProvider {
		INSTANCE;

		@Override
		public void appendTooltip(ITooltip tooltip, BlockAccessor accessor, IPluginConfig config) {
			show(tooltip, LookTarget.blockKey(accessor.getBlockState()));
		}

		@Override
		public Identifier getUid() {
			return UID;
		}

		@Override
		public int getDefaultPriority() {
			return PRIORITY;
		}
	}

	enum EntityLine implements IEntityComponentProvider {
		INSTANCE;

		@Override
		public void appendTooltip(ITooltip tooltip, EntityAccessor accessor, IPluginConfig config) {
			show(tooltip, LookTarget.entityKey(accessor.getEntity()));
		}

		@Override
		public Identifier getUid() {
			return UID;
		}

		@Override
		public int getDefaultPriority() {
			return PRIORITY;
		}
	}
}

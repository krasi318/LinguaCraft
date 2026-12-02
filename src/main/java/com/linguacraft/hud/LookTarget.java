package com.linguacraft.hud;

import com.linguacraft.lang.TranslationKeys;
import net.minecraft.client.Minecraft;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Holder;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.entity.projectile.ProjectileUtil;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.SpawnEggItem;
import net.minecraft.world.level.LevelReader;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.EntityHitResult;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;

import java.util.Optional;

/**
 * What the player is looking at, reduced to what the panel needs.
 *
 * @param key  the translation key of the object's own name: a block's or entity type's name,
 *             never a custom name, so a pig with a name tag is still "Pig"
 * @param icon the item to draw next to the name; may be empty
 */
public record LookTarget(String key, ItemStack icon) {
	public static LookTarget forBlock(BlockState state, LevelReader level, BlockPos pos) {
		ItemStack icon = ItemStack.EMPTY;
		try {
			// Pick-block item, so e.g. a wall torch shows a torch.
			icon = state.getCloneItemStack(level, pos, false);
		} catch (RuntimeException ignored) {
			// Some modded blocks fail here; the icon is optional.
		}
		if (icon.isEmpty()) {
			icon = new ItemStack(state.getBlock().asItem());
		}
		return new LookTarget(blockKey(state), icon);
	}

	/** The translation key of a block's own name. */
	public static String blockKey(BlockState state) {
		return state.getBlock().getDescriptionId();
	}

	/** The translation key of an entity's species name (or, for a dropped item, the item's name). */
	public static String entityKey(Entity entity) {
		if (entity instanceof ItemEntity item) {
			return TranslationKeys.of(item.getItem());
		}
		return entity.getType().getDescriptionId();
	}

	public static LookTarget forEntity(Entity entity) {
		if (entity instanceof ItemEntity item) {
			ItemStack stack = item.getItem();
			return new LookTarget(entityKey(entity), stack.copyWithCount(1));
		}

		// Mobs get their spawn egg; other entities (minecarts, boats, item frames, ...) their pick-block item.
		Optional<Holder<Item>> spawnEgg = SpawnEggItem.byId(entity.getType());
		ItemStack icon = spawnEgg.map(ItemStack::new).orElseGet(() -> safePickResult(entity));
		return new LookTarget(entityKey(entity), icon);
	}

	/**
	 * Finds the target under the crosshair: the block or mob vanilla already picked, or a dropped item,
	 * which vanilla's crosshair ignores. Returns empty when nothing is targeted.
	 */
	public static Optional<LookTarget> find(Minecraft minecraft) {
		Entity camera = minecraft.getCameraEntity();
		Player player = minecraft.player;
		if (minecraft.level == null || player == null || camera == null) {
			return Optional.empty();
		}

		HitResult hit = minecraft.hitResult;
		Vec3 eye = camera.getEyePosition(1.0F);
		double reach = Math.max(player.blockInteractionRange(), player.entityInteractionRange());
		double distance = hit != null && hit.getType() != HitResult.Type.MISS ? eye.distanceTo(hit.getLocation()) : reach;

		// A dropped item in front of whatever vanilla hit wins.
		Vec3 look = camera.getViewVector(1.0F).scale(distance);
		AABB searchArea = camera.getBoundingBox().expandTowards(look).inflate(1.0);
		EntityHitResult itemHit = ProjectileUtil.getEntityHitResult(camera, eye, eye.add(look), searchArea,
				entity -> entity instanceof ItemEntity && !entity.isSpectator(), distance * distance);
		if (itemHit != null) {
			return Optional.of(forEntity(itemHit.getEntity()));
		}

		if (hit instanceof EntityHitResult entityHit) {
			return Optional.of(forEntity(entityHit.getEntity()));
		}
		if (hit instanceof BlockHitResult blockHit && hit.getType() == HitResult.Type.BLOCK) {
			BlockState state = minecraft.level.getBlockState(blockHit.getBlockPos());
			if (!state.isAir()) {
				return Optional.of(forBlock(state, minecraft.level, blockHit.getBlockPos()));
			}
		}
		return Optional.empty();
	}

	private static ItemStack safePickResult(Entity entity) {
		try {
			ItemStack pick = entity.getPickResult();
			return pick == null ? ItemStack.EMPTY : pick;
		} catch (RuntimeException e) {
			return ItemStack.EMPTY;
		}
	}
}

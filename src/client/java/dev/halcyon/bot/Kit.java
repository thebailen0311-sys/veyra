package dev.halcyon.bot;

import net.minecraft.core.registries.Registries;
import net.minecraft.resources.ResourceKey;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.enchantment.Enchantment;
import net.minecraft.world.item.enchantment.Enchantments;

/** The same gear for both sides. */
final class Kit {
	static final int SWORD = 0, AXE = 1, MACE = 2, SPEAR = 3, PEARL = 4, WIND = 5, APPLE = 6, FOOD = 7, SHIELD = 8, BREACH = 9, ROCKET = 10, ELYTRA = 11, CHEST = 12, ROLES = 13;
	/** Which setup: spear mace, mace, or rocket mace. */
	static final int SPEAR_MACE = 0, MACE_KIT = 1, ROCKET_MACE = 2;

	private final ServerPlayer player;

	private Kit(ServerPlayer player) {
		this.player = player;
	}

	static void give(ServerPlayer player, int totems, int kit) {
		new Kit(player).fill(totems, kit);
	}

	private void fill(int totems, int kit) {
		boolean mace = kit != SPEAR_MACE;
		Inventory inv = player.getInventory();
		inv.clearContent();
		inv.setItem(SWORD, item(Items.NETHERITE_SWORD, Enchantments.SHARPNESS, 5, Enchantments.UNBREAKING, 3));
		inv.setItem(AXE, item(Items.NETHERITE_AXE, Enchantments.SHARPNESS, 5, Enchantments.UNBREAKING, 3));
		inv.setItem(MACE, item(Items.MACE, Enchantments.DENSITY, 5, Enchantments.WIND_BURST, dev.halcyon.core.Modules.spar.burst.index + 1, Enchantments.UNBREAKING, 3));
		inv.setItem(SPEAR, item(Items.NETHERITE_SPEAR, Enchantments.SHARPNESS, 5, Enchantments.LUNGE, 3, Enchantments.UNBREAKING, 3));
		if (mace) {
			// The mace kit: a breach mace for the ground instead of the spear, bottles instead of steak.
			inv.setItem(SWORD, item(Items.NETHERITE_SWORD, Enchantments.SHARPNESS, 5, Enchantments.SWEEPING_EDGE, 3, Enchantments.KNOCKBACK, 1, Enchantments.UNBREAKING, 3));
			inv.setItem(SPEAR, item(Items.MACE, Enchantments.BREACH, 4, Enchantments.UNBREAKING, 3));
		}
		inv.setItem(PEARL, new ItemStack(Items.ENDER_PEARL, 16));
		inv.setItem(WIND, new ItemStack(Items.WIND_CHARGE, 64));
		inv.setItem(APPLE, new ItemStack(Items.GOLDEN_APPLE, 24));
		inv.setItem(FOOD, new ItemStack(mace ? Items.EXPERIENCE_BOTTLE : Items.COOKED_BEEF, 64));
		for (int i = 1; i < totems; i++) inv.setItem(9 + i, new ItemStack(Items.TOTEM_OF_UNDYING));
		inv.setItem(18, new ItemStack(Items.ENDER_PEARL, 16));

		if (kit == ROCKET_MACE) {
			// Rockets where the wind charges were, the elytra where the bottles were.
			inv.setItem(WIND, new ItemStack(Items.FIREWORK_ROCKET, 64));
			inv.setItem(FOOD, item(Items.ELYTRA, Enchantments.UNBREAKING, 3));
			inv.setItem(20, new ItemStack(Items.WIND_CHARGE, 64));
		}
		player.setItemSlot(EquipmentSlot.HEAD, armor(Items.NETHERITE_HELMET));
		player.setItemSlot(EquipmentSlot.CHEST, armor(Items.NETHERITE_CHESTPLATE));
		player.setItemSlot(EquipmentSlot.LEGS, armor(Items.NETHERITE_LEGGINGS));
		ItemStack boots = armor(Items.NETHERITE_BOOTS);
		enchant(boots, Enchantments.FEATHER_FALLING, 4);
		player.setItemSlot(EquipmentSlot.FEET, boots);
		// Totem in the off hand and shield in the hotbar, the usual spear mace setup.
		ItemStack shield = item(Items.SHIELD, Enchantments.UNBREAKING, 3);
		if (totems > 0) {
			inv.setItem(SHIELD, shield);
			player.setItemSlot(EquipmentSlot.OFFHAND, new ItemStack(Items.TOTEM_OF_UNDYING));
		} else {
			player.setItemSlot(EquipmentSlot.OFFHAND, shield);
		}
		player.getFoodData().setFoodLevel(20);
		player.getFoodData().setSaturation(5);
		player.setHealth(player.getMaxHealth());
		player.removeAllEffects();
		player.clearFire();
	}

	private ItemStack armor(Item item) {
		return item(item, Enchantments.PROTECTION, 4, Enchantments.UNBREAKING, 3);
	}

	@SuppressWarnings("unchecked")
	private ItemStack item(Item item, Object... enchantments) {
		ItemStack stack = new ItemStack(item);
		for (int i = 0; i < enchantments.length; i += 2) {
			enchant(stack, (ResourceKey<Enchantment>) enchantments[i], (Integer) enchantments[i + 1]);
		}
		return stack;
	}

	private void enchant(ItemStack stack, ResourceKey<Enchantment> key, int level) {
		stack.enchant(player.registryAccess().lookupOrThrow(Registries.ENCHANTMENT).getOrThrow(key), level);
	}
}

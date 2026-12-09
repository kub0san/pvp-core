package org.pvpcore.features.kits;

import org.bukkit.Material;
import org.bukkit.NamespacedKey;
import org.bukkit.enchantments.Enchantment;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.meta.ItemMeta;
import org.bukkit.inventory.meta.PotionMeta;
import org.bukkit.potion.PotionEffect;
import org.bukkit.potion.PotionEffectType;

import java.util.Collection;

/**
 * Bundled contents for the public kits declared in {@code kits/config.yml}.
 * Seeding only fills ids whose contents are missing; it never overwrites
 * kits an admin saved. Auto-seeding on enable happens only when no public
 * kit contents exist at all (fresh-install shape).
 */
final class StarterKits {

    private StarterKits() {
    }

    /** Seeds every declared id that has no stored contents. Returns how many were seeded. */
    static int seedMissing(KitManager km, Collection<String> declaredIds) {
        int seeded = 0;
        for (String id : declaredIds) {
            if (km.peekPublicKit(id) != null) {
                continue;
            }
            ItemStack[] contents = starterKit(id);
            if (contents == null) {
                continue;
            }
            if (km.savePublicKit(id, contents)) {
                km.savePublicKitToDB(id);
                seeded++;
            }
        }
        return seeded;
    }

    /** Seeds only when no declared public kit has contents (fresh install). */
    static int seedIfNoPublicContents(KitManager km, Collection<String> declaredIds) {
        for (String id : declaredIds) {
            if (km.peekPublicKit(id) != null) {
                return 0;
            }
        }
        return seedMissing(km, declaredIds);
    }

    /** Bundled contents for a known starter id (case-insensitive), or null for unknown ids. */
    static ItemStack[] starterKit(String id) {
        if (id == null) return null;
        return switch (id.toLowerCase(java.util.Locale.ROOT)) {
            case "crystal" -> crystal();
            case "mace" -> mace();
            case "netherite" -> netherite();
            case "pot" -> pot();
            case "uhc" -> uhc();
            case "sword" -> sword();
            case "axe" -> axe();
            case "ffa" -> ffa();
            case "cart" -> cart();
            default -> null;
        };
    }

    private static ItemStack[] crystal() {
        B b = new B();
        b.add(en(Material.NETHERITE_SWORD, "sharpness=5"));
        b.add(en(Material.NETHERITE_PICKAXE, "efficiency=5", "fortune=3"));
        b.add(st(Material.END_CRYSTAL, 64));
        b.add(st(Material.END_CRYSTAL, 64));
        b.add(st(Material.OBSIDIAN, 64));
        b.add(st(Material.RESPAWN_ANCHOR, 4));
        b.add(st(Material.GLOWSTONE, 64));
        b.add(st(Material.TOTEM_OF_UNDYING));
        b.add(st(Material.TOTEM_OF_UNDYING));
        b.add(st(Material.GOLDEN_APPLE, 16));
        b.add(st(Material.EXPERIENCE_BOTTLE, 32));
        b.add(st(Material.ENDER_PEARL, 16));
        b.add(st(Material.SHIELD));
        b.add(en(Material.BOW, "power=5", "infinity=1"));
        b.add(st(Material.ARROW));
        b.armorSet(Material.NETHERITE_BOOTS, Material.NETHERITE_LEGGINGS,
                Material.NETHERITE_CHESTPLATE, Material.NETHERITE_HELMET, "blast_protection=4");
        b.offhand(st(Material.TOTEM_OF_UNDYING));
        return b.build();
    }

    private static ItemStack[] mace() {
        B b = new B();
        b.add(en(Material.MACE, "density=5"));
        b.add(en(Material.DIAMOND_SWORD, "sharpness=5"));
        b.add(st(Material.WIND_CHARGE, 32));
        b.add(st(Material.TOTEM_OF_UNDYING));
        b.add(st(Material.TOTEM_OF_UNDYING));
        b.add(st(Material.GOLDEN_APPLE, 16));
        b.add(st(Material.ELYTRA));
        b.add(st(Material.FIREWORK_ROCKET, 32));
        b.add(st(Material.SHIELD));
        b.add(st(Material.ENDER_PEARL, 16));
        b.add(st(Material.EXPERIENCE_BOTTLE, 32));
        b.armorSet(Material.DIAMOND_BOOTS, Material.DIAMOND_LEGGINGS,
                Material.DIAMOND_CHESTPLATE, Material.DIAMOND_HELMET, "protection=4");
        return b.build();
    }

    private static ItemStack[] netherite() {
        B b = new B();
        b.add(en(Material.NETHERITE_SWORD, "sharpness=5", "fire_aspect=2"));
        b.add(en(Material.BOW, "power=5", "flame=1", "infinity=1"));
        b.add(st(Material.ARROW));
        for (int i = 0; i < 4; i++) b.add(healingPotion());
        b.add(st(Material.TOTEM_OF_UNDYING));
        b.add(st(Material.TOTEM_OF_UNDYING));
        b.add(st(Material.GOLDEN_APPLE, 16));
        b.add(st(Material.ENDER_PEARL, 16));
        b.add(st(Material.SHIELD));
        b.add(st(Material.EXPERIENCE_BOTTLE, 32));
        b.armorSet(Material.NETHERITE_BOOTS, Material.NETHERITE_LEGGINGS,
                Material.NETHERITE_CHESTPLATE, Material.NETHERITE_HELMET, "protection=4");
        b.offhand(st(Material.TOTEM_OF_UNDYING));
        return b.build();
    }

    private static ItemStack[] pot() {
        B b = new B();
        b.add(en(Material.DIAMOND_SWORD, "sharpness=3"));
        for (int i = 0; i < 6; i++) b.add(healingPotion());
        b.add(st(Material.MILK_BUCKET, 2));
        b.add(st(Material.TOTEM_OF_UNDYING));
        b.add(st(Material.GOLDEN_APPLE, 8));
        b.add(st(Material.SHIELD));
        b.add(st(Material.SNOWBALL, 16));
        b.armorSet(Material.LEATHER_BOOTS, Material.LEATHER_LEGGINGS,
                Material.LEATHER_CHESTPLATE, Material.LEATHER_HELMET, "protection=2");
        return b.build();
    }

    private static ItemStack[] uhc() {
        B b = new B();
        b.add(en(Material.DIAMOND_SWORD, "sharpness=4"));
        b.add(en(Material.BOW, "power=4", "infinity=1"));
        b.add(st(Material.ARROW));
        b.add(st(Material.GOLDEN_APPLE, 32));
        b.add(st(Material.GOLDEN_CARROT, 32));
        b.add(st(Material.TOTEM_OF_UNDYING));
        b.add(st(Material.TOTEM_OF_UNDYING));
        b.add(st(Material.SHIELD));
        b.add(st(Material.COBWEB, 16));
        b.add(st(Material.EXPERIENCE_BOTTLE, 16));
        b.armorSet(Material.DIAMOND_BOOTS, Material.DIAMOND_LEGGINGS,
                Material.DIAMOND_CHESTPLATE, Material.DIAMOND_HELMET, "projectile_protection=4");
        return b.build();
    }

    private static ItemStack[] sword() {
        B b = new B();
        b.add(en(Material.DIAMOND_SWORD, "sharpness=5"));
        b.add(en(Material.BOW, "power=5", "infinity=1"));
        b.add(st(Material.ARROW));
        b.add(st(Material.TOTEM_OF_UNDYING));
        b.add(st(Material.TOTEM_OF_UNDYING));
        b.add(st(Material.GOLDEN_APPLE, 16));
        b.add(st(Material.ENDER_PEARL, 16));
        b.add(st(Material.SHIELD));
        b.add(st(Material.EXPERIENCE_BOTTLE, 32));
        b.armorSet(Material.DIAMOND_BOOTS, Material.DIAMOND_LEGGINGS,
                Material.DIAMOND_CHESTPLATE, Material.DIAMOND_HELMET, "protection=4");
        b.offhand(st(Material.TOTEM_OF_UNDYING));
        return b.build();
    }

    private static ItemStack[] axe() {
        B b = new B();
        b.add(en(Material.DIAMOND_AXE, "sharpness=5"));
        b.add(en(Material.BOW, "power=5", "infinity=1"));
        b.add(st(Material.ARROW));
        b.add(st(Material.TOTEM_OF_UNDYING));
        b.add(st(Material.TOTEM_OF_UNDYING));
        b.add(st(Material.GOLDEN_APPLE, 16));
        b.add(st(Material.ENDER_PEARL, 8));
        b.add(st(Material.SHIELD));
        b.add(st(Material.EXPERIENCE_BOTTLE, 32));
        b.armorSet(Material.DIAMOND_BOOTS, Material.DIAMOND_LEGGINGS,
                Material.DIAMOND_CHESTPLATE, Material.DIAMOND_HELMET, "protection=4");
        b.offhand(st(Material.TOTEM_OF_UNDYING));
        return b.build();
    }

    private static ItemStack[] ffa() {
        B b = new B();
        b.add(en(Material.NETHERITE_SWORD, "sharpness=5"));
        b.add(en(Material.MACE, "density=5"));
        b.add(en(Material.BOW, "power=5", "flame=1", "infinity=1"));
        b.add(st(Material.ARROW));
        b.add(st(Material.ENCHANTED_GOLDEN_APPLE, 8));
        b.add(st(Material.TOTEM_OF_UNDYING));
        b.add(st(Material.TOTEM_OF_UNDYING));
        b.add(st(Material.TOTEM_OF_UNDYING));
        b.add(st(Material.GOLDEN_APPLE, 32));
        b.add(st(Material.ENDER_PEARL, 32));
        b.add(st(Material.EXPERIENCE_BOTTLE, 64));
        b.add(st(Material.SHIELD));
        b.armorSet(Material.NETHERITE_BOOTS, Material.NETHERITE_LEGGINGS,
                Material.NETHERITE_CHESTPLATE, Material.NETHERITE_HELMET, "protection=4");
        return b.build();
    }

    private static ItemStack[] cart() {
        B b = new B();
        b.add(en(Material.DIAMOND_SWORD, "sharpness=5"));
        b.add(st(Material.TNT_MINECART));
        b.add(st(Material.TNT_MINECART));
        b.add(st(Material.TNT_MINECART));
        b.add(st(Material.TNT_MINECART));
        b.add(st(Material.ACTIVATOR_RAIL, 16));
        b.add(st(Material.POWERED_RAIL, 16));
        b.add(st(Material.RAIL, 32));
        b.add(st(Material.TOTEM_OF_UNDYING));
        b.add(st(Material.GOLDEN_APPLE, 16));
        b.add(st(Material.SHIELD));
        b.add(st(Material.FLINT_AND_STEEL));
        b.armorSet(Material.DIAMOND_BOOTS, Material.DIAMOND_LEGGINGS,
                Material.DIAMOND_CHESTPLATE, Material.DIAMOND_HELMET, "protection=4");
        b.offhand(st(Material.TOTEM_OF_UNDYING));
        return b.build();
    }

    private static ItemStack healingPotion() {
        ItemStack item = new ItemStack(Material.SPLASH_POTION);
        ItemMeta meta = item.getItemMeta();
        if (meta instanceof PotionMeta potionMeta) {
            potionMeta.addCustomEffect(new PotionEffect(PotionEffectType.INSTANT_HEALTH, 1, 1), true);
            item.setItemMeta(potionMeta);
        }
        return item;
    }

    private static ItemStack st(Material material) {
        return new ItemStack(material);
    }

    private static ItemStack st(Material material, int amount) {
        return new ItemStack(material, amount);
    }

    /** Item with {@code key=level} enchantments resolved by registry key; unknown keys are skipped. */
    private static ItemStack en(Material material, String... enchantments) {
        return en(material, 1, enchantments);
    }

    private static ItemStack en(Material material, int amount, String... enchantments) {
        ItemStack item = new ItemStack(material, amount);
        ItemMeta meta = item.getItemMeta();
        if (meta != null) {
            for (String spec : enchantments) {
                int split = spec.indexOf('=');
                if (split <= 0) continue;
                Enchantment enchantment = Enchantment.getByKey(
                        NamespacedKey.minecraft(spec.substring(0, split)));
                if (enchantment != null) {
                    meta.addEnchant(enchantment, Integer.parseInt(spec.substring(split + 1)), true);
                }
            }
            item.setItemMeta(meta);
        }
        return item;
    }

    /** Sequential kit builder: hotbar/main slots fill in order, armour and offhand set directly. */
    private static final class B {
        private final ItemStack[] slots = new ItemStack[41];
        private int next;

        B add(ItemStack item) {
            slots[next++] = item;
            return this;
        }

        B armorSet(Material boots, Material leggings, Material chestplate, Material helmet, String... enchantments) {
            slots[36] = en(boots, enchantments);
            slots[37] = en(leggings, enchantments);
            slots[38] = en(chestplate, enchantments);
            slots[39] = en(helmet, enchantments);
            return this;
        }

        B offhand(ItemStack item) {
            slots[40] = item;
            return this;
        }

        ItemStack[] build() {
            return slots;
        }
    }
}

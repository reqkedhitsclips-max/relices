package me.relics;

import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.format.NamedTextColor;
import net.kyori.adventure.text.format.TextDecoration;
import org.bukkit.*;
import org.bukkit.block.Block;
import org.bukkit.command.Command;
import org.bukkit.command.CommandSender;
import org.bukkit.entity.*;
import org.bukkit.event.EventHandler;
import org.bukkit.event.Listener;
import org.bukkit.event.block.Action;
import org.bukkit.event.block.BlockBreakEvent;
import org.bukkit.event.entity.EntityDamageByEntityEvent;
import org.bukkit.event.entity.EntityDamageEvent;
import org.bukkit.event.player.PlayerInteractEntityEvent;
import org.bukkit.event.player.PlayerInteractEvent;
import org.bukkit.event.player.PlayerSwapHandItemsEvent;
import org.bukkit.inventory.EquipmentSlot;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.meta.ItemMeta;
import org.bukkit.persistence.PersistentDataType;
import org.bukkit.plugin.java.JavaPlugin;
import org.bukkit.potion.PotionEffect;
import org.bukkit.potion.PotionEffectType;
import org.bukkit.scheduler.BukkitRunnable;
import org.bukkit.util.Vector;

import java.util.*;
import java.util.function.Consumer;

public class Relics extends JavaPlugin implements Listener {

    /** Abilities in order: right-click, sneak + right-click, swap-hands key (F). */
    enum Relic {
        EMBERBRAND("Emberbrand", Material.NETHERITE_SWORD, NamedTextColor.GOLD,
                new String[]{"Flame Wave", "Meteor Leap", "Inferno Ring"}, new int[]{10, 20, 45},
                Map.of(Material.BLAZE_ROD, 16, Material.MAGMA_BLOCK, 32, Material.NETHERITE_INGOT, 2)),
        RIMEREAPER("Rimereaper", Material.NETHERITE_HOE, NamedTextColor.AQUA,
                new String[]{"Ice Lance", "Frost Step", "Absolute Zero"}, new int[]{8, 12, 60},
                Map.of(Material.BLUE_ICE, 32, Material.DIAMOND_BLOCK, 4, Material.NETHERITE_INGOT, 2)),
        STORMPIERCER("Stormpiercer", Material.NETHERITE_SWORD, NamedTextColor.YELLOW,
                new String[]{"Lightning Call", "Thunder Dash", "Tempest"}, new int[]{12, 14, 50},
                Map.of(Material.LIGHTNING_ROD, 16, Material.COPPER_BLOCK, 64, Material.NETHERITE_INGOT, 2)),
        BLOODTHIRST("Bloodthirst", Material.NETHERITE_SWORD, NamedTextColor.RED,
                new String[]{"Grapple", "Blood Frenzy", "Crimson Harvest"}, new int[]{7, 30, 45},
                Map.of(Material.REDSTONE_BLOCK, 32, Material.GHAST_TEAR, 8, Material.NETHERITE_INGOT, 2)),
        VOIDCLEAVER("Voidcleaver", Material.NETHERITE_AXE, NamedTextColor.LIGHT_PURPLE,
                new String[]{"Blink", "Vanish", "Singularity"}, new int[]{8, 35, 50},
                Map.of(Material.ENDER_EYE, 16, Material.CRYING_OBSIDIAN, 32, Material.NETHERITE_INGOT, 2)),
        EARTHSPLITTER("Earthsplitter", Material.MACE, NamedTextColor.GREEN,
                new String[]{"Ground Slam", "Stone Skin", "Earthquake"}, new int[]{12, 30, 55},
                Map.of(Material.EMERALD_BLOCK, 16, Material.OBSIDIAN, 32, Material.HEAVY_CORE, 1));

        final String title;
        final Material base;
        final NamedTextColor color;
        final String[] abilities;
        final int[] cooldowns;
        final Map<Material, Integer> cost;

        Relic(String title, Material base, NamedTextColor color, String[] abilities, int[] cooldowns,
              Map<Material, Integer> cost) {
            this.title = title;
            this.base = base;
            this.color = color;
            this.abilities = abilities;
            this.cooldowns = cooldowns;
            this.cost = cost;
        }

        String id() { return name().toLowerCase(Locale.ROOT); }

        static Relic parse(String s) {
            for (Relic r : values()) if (r.id().equalsIgnoreCase(s)) return r;
            return null;
        }
    }

    /** Weapon summary, then one line for each ability. */
    private static String[] describe(Relic r) {
        return switch (r) {
            case EMBERBRAND -> new String[]{"A blazing blade that sets enemies alight.", "Fire shoots 12 blocks: 3.5 hearts, burns 5s.", "Leap and crash: 5 hearts within 5 blocks, burns 4s.", "6s fire ring that burns nearby foes. Grants fire resistance."};
            case RIMEREAPER -> new String[]{"A frozen scythe. Charged hits deal 5 hearts.", "20 block ice beam: 4 hearts, freezes and slows.", "Dash with speed, slowing enemies where you stood.", "8 block blast: 4 hearts and near-total freeze for 4s."};
            case STORMPIERCER -> new String[]{"A spear that commands lightning.", "Strike a target up to 30 blocks away: 5 hearts.", "Dash forward, dealing 4 hearts to enemies you pass.", "6 strikes on enemies within 10 blocks, 2.5 hearts each."};
            case BLOODTHIRST -> new String[]{"A hungry dagger that steals life.", "Pull yourself to a block or enemy within 30 blocks.", "8s speed and strength. Your hits heal you.", "3.5 hearts and wither within 7 blocks. Heals you per enemy."};
            case VOIDCLEAVER -> new String[]{"An axe that bends space.", "Teleport up to 10 blocks the way you face.", "8s invisibility and speed. Armour still shows.", "Black hole pulls foes in, then blasts them for 6 hearts."};
            case EARTHSPLITTER -> new String[]{"A mace with the weight of a mountain.", "3.5 hearts within 5 blocks and launches enemies.", "8s heavy damage resistance and 4 extra hearts.", "5s quake within 9 blocks: damage, slowness, nausea."};
        };
    }

    private NamespacedKey key;
    private final Map<String, Long> cooldowns = new HashMap<>();
    private final Set<UUID> noFall = new HashSet<>();
    private final Map<UUID, Long> frenzy = new HashMap<>();
    private final Set<String> summoning = new HashSet<>();
    private boolean abilityDamage;

    @Override
    public void onEnable() {
        key = new NamespacedKey(this, "relic");
        saveDefaultConfig();
        getServer().getPluginManager().registerEvents(this, this);
    }

    // ---------------- items ----------------

    ItemStack create(Relic r) {
        ItemStack item = new ItemStack(r.base);
        ItemMeta meta = item.getItemMeta();
        meta.displayName(text(r.title, r.color).decorate(TextDecoration.BOLD));
        String[] keys = {"Right-click", "Sneak + Right-click", "Swap hands (F)"};
        List<Component> lore = new ArrayList<>();
        String[] about = describe(r);
        lore.add(text(about[0], NamedTextColor.WHITE));
        for (int i = 0; i < 3; i++) {
            lore.add(Component.empty());
            lore.add(text(r.abilities[i] + " (" + r.cooldowns[i] + "s)", r.color));
            lore.add(text("  " + keys[i], NamedTextColor.DARK_GRAY));
            lore.add(text("  " + about[i + 1], NamedTextColor.GRAY));
        }
        meta.lore(lore);
        meta.setUnbreakable(true);
        meta.setItemModel(new NamespacedKey("relics", r.id()));
        meta.getPersistentDataContainer().set(key, PersistentDataType.STRING, r.id());
        item.setItemMeta(meta);
        return item;
    }

    private Relic held(Player p) {
        ItemStack item = p.getInventory().getItemInMainHand();
        if (!item.hasItemMeta()) return null;
        String id = item.getItemMeta().getPersistentDataContainer().get(key, PersistentDataType.STRING);
        return id == null ? null : Relic.parse(id);
    }

    private static Component text(String s, NamedTextColor c) {
        return Component.text(s, c).decoration(TextDecoration.ITALIC, false);
    }

    // ---------------- triggers ----------------

    @EventHandler
    public void onInteract(PlayerInteractEvent e) {
        if (e.getHand() != EquipmentSlot.HAND) return;
        if (e.getAction() != Action.RIGHT_CLICK_AIR && e.getAction() != Action.RIGHT_CLICK_BLOCK) return;
        Player p = e.getPlayer();
        Block block = e.getClickedBlock();
        if (block != null && altarAt(block) != null) {
            e.setCancelled(true);
            useAltar(p, block, altarAt(block));
            return;
        }
        Relic r = held(p);
        if (r == null) return;
        // let players open chests, doors, etc. normally
        if (block != null && block.getType().isInteractable() && !p.isSneaking()) return;
        e.setCancelled(true);
        cast(p, r, p.isSneaking() ? 1 : 0);
    }

    @EventHandler
    public void onInteractEntity(PlayerInteractEntityEvent e) {
        if (e.getHand() != EquipmentSlot.HAND) return;
        Relic r = held(e.getPlayer());
        if (r != null) cast(e.getPlayer(), r, e.getPlayer().isSneaking() ? 1 : 0);
    }

    @EventHandler
    public void onSwap(PlayerSwapHandItemsEvent e) {
        Relic r = held(e.getPlayer());
        if (r == null) return;
        e.setCancelled(true);
        cast(e.getPlayer(), r, 2);
    }

    private void cast(Player p, Relic r, int slot) {
        if (p.getGameMode() == GameMode.SPECTATOR) return;
        String id = p.getUniqueId() + ":" + r.id() + ":" + slot;
        long now = System.currentTimeMillis();
        long left = cooldowns.getOrDefault(id, 0L) - now;
        if (left > 0) {
            p.sendActionBar(text(r.abilities[slot] + ": " + (left / 1000 + 1) + "s", NamedTextColor.GRAY));
            return;
        }
        boolean used = switch (r) {
            case EMBERBRAND -> ember(p, slot);
            case RIMEREAPER -> rime(p, slot);
            case STORMPIERCER -> storm(p, slot);
            case BLOODTHIRST -> blood(p, slot);
            case VOIDCLEAVER -> voidAxe(p, slot);
            case EARTHSPLITTER -> earth(p, slot);
        };
        if (!used) return;
        cooldowns.put(id, now + r.cooldowns[slot] * 1000L);
        p.sendActionBar(text(r.abilities[slot] + "!", r.color));
    }

    // ---------------- abilities ----------------

    private boolean ember(Player p, int slot) {
        if (slot == 0) { // Flame Wave
            sound(p, Sound.ENTITY_BLAZE_SHOOT);
            beam(p, 12, Particle.FLAME, 1.5, t -> { hurt(p, t, 7); t.setFireTicks(100); });
        } else if (slot == 1) { // Meteor Leap
            leap(p, p.getLocation().getDirection().multiply(1.4).setY(0.9));
            sound(p, Sound.ITEM_FIRECHARGE_USE);
            onLand(p, () -> {
                burst(p.getLocation(), Particle.LAVA, 60, 2);
                sound(p, Sound.ENTITY_GENERIC_EXPLODE);
                for (LivingEntity t : near(p, p.getLocation(), 5)) { hurt(p, t, 10); t.setFireTicks(80); }
            });
        } else { // Inferno Ring
            repeat(p, 12, 10, i -> {
                ring(p.getLocation(), Particle.FLAME, 5);
                sound(p, Sound.BLOCK_FIRE_AMBIENT);
                for (LivingEntity t : near(p, p.getLocation(), 5)) { hurt(p, t, 3); t.setFireTicks(60); }
            });
            effect(p, PotionEffectType.FIRE_RESISTANCE, 8, 0);
        }
        return true;
    }

    private boolean rime(Player p, int slot) {
        if (slot == 0) { // Ice Lance
            sound(p, Sound.BLOCK_GLASS_BREAK);
            beam(p, 20, Particle.SNOWFLAKE, 1.0, t -> {
                hurt(p, t, 8);
                t.setFreezeTicks(200);
                effect(t, PotionEffectType.SLOWNESS, 4, 2);
            });
        } else if (slot == 1) { // Frost Step
            burst(p.getLocation(), Particle.SNOWFLAKE, 60, 1);
            for (LivingEntity t : near(p, p.getLocation(), 4)) effect(t, PotionEffectType.SLOWNESS, 3, 3);
            leap(p, p.getLocation().getDirection().multiply(1.8).setY(0.35));
            effect(p, PotionEffectType.SPEED, 5, 2);
            sound(p, Sound.ENTITY_PLAYER_HURT_FREEZE);
        } else { // Absolute Zero
            ring(p.getLocation(), Particle.SNOWFLAKE, 8);
            burst(p.getLocation(), Particle.SNOWFLAKE, 300, 4);
            sound(p, Sound.ENTITY_ELDER_GUARDIAN_CURSE);
            for (LivingEntity t : near(p, p.getLocation(), 8)) {
                hurt(p, t, 8);
                t.setFreezeTicks(300);
                effect(t, PotionEffectType.SLOWNESS, 4, 6);
                effect(t, PotionEffectType.MINING_FATIGUE, 4, 2);
            }
        }
        return true;
    }

    private boolean storm(Player p, int slot) {
        if (slot == 0) { // Lightning Call
            LivingEntity t = aimed(p, 30);
            if (t == null) return fail(p, "No target in sight");
            p.getWorld().strikeLightningEffect(t.getLocation());
            hurt(p, t, 10);
        } else if (slot == 1) { // Thunder Dash
            Set<UUID> hit = new HashSet<>();
            leap(p, p.getLocation().getDirection().multiply(2.2).setY(0.3));
            sound(p, Sound.ITEM_TRIDENT_RIPTIDE_3);
            repeat(p, 8, 2, i -> {
                burst(p.getLocation().add(0, 1, 0), Particle.ELECTRIC_SPARK, 20, 0.5);
                for (LivingEntity t : near(p, p.getLocation(), 2.5)) if (hit.add(t.getUniqueId())) hurt(p, t, 8);
            });
        } else { // Tempest
            repeat(p, 6, 15, i -> {
                List<LivingEntity> targets = near(p, p.getLocation(), 10);
                if (targets.isEmpty()) return;
                LivingEntity t = targets.get(i % targets.size());
                p.getWorld().strikeLightningEffect(t.getLocation());
                hurt(p, t, 5);
            });
            sound(p, Sound.ITEM_TRIDENT_THUNDER);
        }
        return true;
    }

    private boolean blood(Player p, int slot) {
        if (slot == 0) { // Grapple
            var hit = p.rayTraceBlocks(30);
            LivingEntity t = aimed(p, 30);
            Location goal = t != null ? t.getLocation() : hit != null ? hit.getHitPosition().toLocation(p.getWorld()) : null;
            if (goal == null) return fail(p, "Nothing to grab");
            Vector v = goal.toVector().subtract(p.getLocation().toVector());
            leap(p, v.multiply(0.16).setY(Math.min(1.2, v.getY() * 0.1 + 0.5)));
            sound(p, Sound.ENTITY_FISHING_BOBBER_THROW);
        } else if (slot == 1) { // Blood Frenzy
            frenzy.put(p.getUniqueId(), System.currentTimeMillis() + 8000);
            effect(p, PotionEffectType.SPEED, 8, 1);
            effect(p, PotionEffectType.STRENGTH, 8, 0);
            burst(p.getLocation().add(0, 1, 0), Particle.DAMAGE_INDICATOR, 30, 0.6);
            sound(p, Sound.ENTITY_WARDEN_HEARTBEAT);
        } else { // Crimson Harvest
            List<LivingEntity> targets = near(p, p.getLocation(), 7);
            if (targets.isEmpty()) return fail(p, "No enemies nearby");
            for (LivingEntity t : targets) {
                hurt(p, t, 7);
                effect(t, PotionEffectType.WITHER, 4, 1);
                burst(t.getLocation().add(0, 1, 0), Particle.DAMAGE_INDICATOR, 15, 0.4);
            }
            heal(p, Math.min(12, targets.size() * 4));
            sound(p, Sound.ENTITY_WITHER_SHOOT);
        }
        return true;
    }

    private boolean voidAxe(Player p, int slot) {
        if (slot == 0) { // Blink
            Location from = p.getLocation();
            Vector step = from.getDirection().normalize().multiply(0.5);
            Location best = from.clone();
            for (int i = 0; i < 20; i++) {
                Location next = best.clone().add(step);
                if (!next.getBlock().isPassable() || !next.clone().add(0, 1, 0).getBlock().isPassable()) break;
                best = next;
            }
            burst(from, Particle.PORTAL, 50, 0.5);
            p.teleport(best);
            p.setFallDistance(0);
            sound(p, Sound.ENTITY_ENDERMAN_TELEPORT);
        } else if (slot == 1) { // Vanish (armour and held item stay visible)
            effect(p, PotionEffectType.INVISIBILITY, 8, 0);
            effect(p, PotionEffectType.SPEED, 8, 1);
            burst(p.getLocation(), Particle.LARGE_SMOKE, 40, 0.6);
            sound(p, Sound.ENTITY_ILLUSIONER_MIRROR_MOVE);
        } else { // Singularity
            var hit = p.rayTraceBlocks(20);
            Location center = hit != null ? hit.getHitPosition().toLocation(p.getWorld())
                    : p.getEyeLocation().add(p.getLocation().getDirection().multiply(12));
            repeat(p, 20, 3, i -> {
                burst(center, Particle.REVERSE_PORTAL, 60, 1);
                for (LivingEntity t : near(p, center, 8)) {
                    Vector pull = center.toVector().subtract(t.getLocation().toVector());
                    if (pull.lengthSquared() > 1) t.setVelocity(pull.normalize().multiply(0.45));
                }
                if (i == 19) {
                    burst(center, Particle.SONIC_BOOM, 3, 0.5);
                    for (LivingEntity t : near(p, center, 5)) hurt(p, t, 12);
                }
            });
            sound(p, Sound.BLOCK_END_PORTAL_SPAWN);
        }
        return true;
    }

    private boolean earth(Player p, int slot) {
        if (slot == 0) { // Ground Slam
            ring(p.getLocation(), Particle.EXPLOSION, 4);
            sound(p, Sound.ENTITY_GENERIC_EXPLODE);
            for (LivingEntity t : near(p, p.getLocation(), 5)) {
                hurt(p, t, 7);
                t.setVelocity(new Vector(0, 0.9, 0));
            }
        } else if (slot == 1) { // Stone Skin
            effect(p, PotionEffectType.RESISTANCE, 8, 2);
            effect(p, PotionEffectType.ABSORPTION, 8, 1);
            ring(p.getLocation(), Particle.CRIT, 1.5);
            sound(p, Sound.BLOCK_ANVIL_LAND);
        } else { // Earthquake
            repeat(p, 10, 10, i -> {
                ring(p.getLocation(), Particle.CLOUD, 2 + i % 5 * 1.5);
                sound(p, Sound.BLOCK_STONE_BREAK);
                for (LivingEntity t : near(p, p.getLocation(), 9)) {
                    hurt(p, t, 2);
                    effect(t, PotionEffectType.SLOWNESS, 2, 2);
                    effect(t, PotionEffectType.NAUSEA, 5, 0);
                }
            });
        }
        return true;
    }

    // ---------------- helpers ----------------

    private boolean fail(Player p, String why) {
        p.sendActionBar(text(why, NamedTextColor.GRAY));
        return false;
    }

    private boolean valid(Player p, Entity e) {
        if (!(e instanceof LivingEntity) || e.equals(p) || e instanceof ArmorStand || e.isDead()) return false;
        if (e instanceof Tameable pet && p.equals(pet.getOwner())) return false;
        if (e instanceof Player o) {
            return e.getWorld().getPVP() && o.getGameMode() != GameMode.CREATIVE && o.getGameMode() != GameMode.SPECTATOR;
        }
        return true;
    }

    private List<LivingEntity> near(Player p, Location at, double radius) {
        List<LivingEntity> out = new ArrayList<>();
        for (Entity e : at.getWorld().getNearbyEntities(at, radius, radius, radius))
            if (valid(p, e)) out.add((LivingEntity) e);
        return out;
    }

    private LivingEntity aimed(Player p, double range) {
        var hit = p.getWorld().rayTrace(p.getEyeLocation(), p.getEyeLocation().getDirection(), range,
                FluidCollisionMode.NEVER, true, 0.6, e -> valid(p, e));
        return hit != null && hit.getHitEntity() instanceof LivingEntity t ? t : null;
    }

    private void beam(Player p, int length, Particle particle, double width, Consumer<LivingEntity> onHit) {
        Location at = p.getEyeLocation();
        Vector dir = at.getDirection().normalize();
        Set<UUID> hit = new HashSet<>();
        for (int i = 0; i < length; i++) {
            at.add(dir);
            if (!at.getBlock().isPassable()) break;
            burst(at, particle, 8, width / 4);
            for (LivingEntity t : near(p, at, width)) if (hit.add(t.getUniqueId())) onHit.accept(t);
        }
    }

    private void hurt(Player p, LivingEntity t, double amount) {
        abilityDamage = true;
        try { t.damage(amount, p); } finally { abilityDamage = false; }
    }

    private void heal(Player p, double amount) {
        var max = p.getAttribute(org.bukkit.attribute.Attribute.MAX_HEALTH);
        if (max != null && !p.isDead()) p.setHealth(Math.min(max.getValue(), p.getHealth() + amount));
    }

    private void effect(LivingEntity t, PotionEffectType type, int seconds, int level) {
        t.addPotionEffect(new PotionEffect(type, seconds * 20, level));
    }

    private void sound(Player p, Sound s) { p.getWorld().playSound(p.getLocation(), s, 1f, 1f); }

    private void burst(Location at, Particle particle, int count, double spread) {
        at.getWorld().spawnParticle(particle, at, count, spread, spread, spread, 0.02);
    }

    private void ring(Location center, Particle particle, double radius) {
        for (int i = 0; i < 36; i++) {
            double a = Math.PI * 2 * i / 36;
            burst(center.clone().add(Math.cos(a) * radius, 0.3, Math.sin(a) * radius), particle, 1, 0);
        }
    }

    private void leap(Player p, Vector velocity) {
        p.setVelocity(velocity);
        noFall.add(p.getUniqueId());
        getServer().getScheduler().runTaskLater(this, () -> noFall.remove(p.getUniqueId()), 100L);
    }

    private void repeat(Player p, int times, long period, Consumer<Integer> step) {
        new BukkitRunnable() {
            int i = 0;
            @Override public void run() {
                if (i >= times || !p.isOnline() || p.isDead()) { cancel(); return; }
                step.accept(i++);
            }
        }.runTaskTimer(this, 0L, period);
    }

    private void onLand(Player p, Runnable action) {
        new BukkitRunnable() {
            int ticks = 0;
            @Override public void run() {
                if (!p.isOnline() || p.isDead() || ++ticks > 80) { cancel(); return; }
                if (ticks > 5 && !p.getLocation().subtract(0, 0.2, 0).getBlock().isPassable()) {
                    action.run();
                    cancel();
                }
            }
        }.runTaskTimer(this, 1L, 1L);
    }

    // ---------------- passive combat ----------------

    @EventHandler(ignoreCancelled = true)
    public void onFall(EntityDamageEvent e) {
        if (e.getCause() == EntityDamageEvent.DamageCause.FALL && noFall.contains(e.getEntity().getUniqueId()))
            e.setCancelled(true);
    }

    @EventHandler(ignoreCancelled = true)
    public void onHit(EntityDamageByEntityEvent e) {
        if (abilityDamage || !(e.getDamager() instanceof Player p)) return;
        Relic r = held(p);
        if (r == Relic.RIMEREAPER) e.setDamage(p.getAttackCooldown() * 10); // hoes are weak by default
        if (r == Relic.BLOODTHIRST && frenzy.getOrDefault(p.getUniqueId(), 0L) > System.currentTimeMillis())
            heal(p, e.getFinalDamage() * 0.35);
    }

    // ---------------- altars ----------------

    private String spot(Block b) {
        return b.getWorld().getName() + "," + b.getX() + "," + b.getY() + "," + b.getZ();
    }

    private Relic altarAt(Block b) {
        String id = getConfig().getString("altars." + spot(b));
        return id == null ? null : Relic.parse(id);
    }

    private void useAltar(Player p, Block block, Relic r) {
        if (getConfig().getBoolean("one-per-server") && getConfig().getBoolean("claimed." + r.id())) {
            p.sendMessage(text(r.title + " has already been claimed.", NamedTextColor.RED));
            return;
        }
        if (summoning.contains(r.id())) return;
        boolean ready = r.cost.entrySet().stream()
                .allMatch(c -> p.getInventory().containsAtLeast(new ItemStack(c.getKey()), c.getValue()));
        if (!ready || !p.isSneaking()) {
            p.sendMessage(text("Altar of " + r.title, r.color));
            r.cost.forEach((m, n) -> p.sendMessage(text(" - " + n + "x "
                    + m.name().toLowerCase(Locale.ROOT).replace('_', ' '), NamedTextColor.GRAY)));
            p.sendMessage(text(ready ? "Sneak + right-click to summon." : "You don't have everything yet.",
                    NamedTextColor.YELLOW));
            return;
        }
        r.cost.forEach((m, n) -> p.getInventory().removeItem(new ItemStack(m, n)));
        summoning.add(r.id());
        getConfig().set("claimed." + r.id(), true);
        saveConfig();
        Location top = block.getLocation().add(0.5, 1.2, 0.5);
        Bukkit.broadcast(text(p.getName() + " is summoning " + r.title + " at "
                + block.getX() + " " + block.getY() + " " + block.getZ() + "!", r.color));
        new BukkitRunnable() {
            int t = 0;
            @Override public void run() {
                burst(top.clone().add(0, t * 0.02, 0), Particle.END_ROD, 5, 0.2);
                ring(top, Particle.ENCHANT, 2);
                if (t % 20 == 0) top.getWorld().playSound(top, Sound.BLOCK_BEACON_AMBIENT, 2f, 1f);
                if (++t < 100) return;
                Item drop = top.getWorld().dropItem(top, create(r));
                drop.setGlowing(true);
                drop.setUnlimitedLifetime(true);
                drop.setInvulnerable(true);
                drop.setVelocity(new Vector());
                top.getWorld().strikeLightningEffect(top);
                summoning.remove(r.id());
                cancel();
            }
        }.runTaskTimer(this, 0L, 1L);
    }

    @EventHandler(ignoreCancelled = true)
    public void onBreak(BlockBreakEvent e) {
        if (altarAt(e.getBlock()) == null) return;
        e.setCancelled(true);
        e.getPlayer().sendMessage(text("Altars are removed with /relic removealtar", NamedTextColor.RED));
    }

    // ---------------- command ----------------

    @Override
    public boolean onCommand(CommandSender s, Command cmd, String label, String[] a) {
        if (a.length >= 2 && a[0].equalsIgnoreCase("give")) {
            Relic r = Relic.parse(a[1]);
            Player to = a.length > 2 ? Bukkit.getPlayerExact(a[2]) : s instanceof Player me ? me : null;
            if (r == null || to == null) return false;
            to.getInventory().addItem(create(r)).values()
                    .forEach(left -> to.getWorld().dropItem(to.getLocation(), left));
            return true;
        }
        if (a.length == 2 && a[0].equalsIgnoreCase("reset")) {
            Relic r = Relic.parse(a[1]);
            if (r == null) return false;
            getConfig().set("claimed." + r.id(), false);
            saveConfig();
            s.sendMessage(r.title + " can be summoned again.");
            return true;
        }
        if (!(s instanceof Player p) || a.length == 0) return false;
        Block b = p.getTargetBlockExact(6);
        if (b == null) {
            p.sendMessage("Look at a block first.");
            return true;
        }
        if (a.length == 2 && a[0].equalsIgnoreCase("altar")) {
            Relic r = Relic.parse(a[1]);
            if (r == null) return false;
            b.setType(Material.LODESTONE);
            getConfig().set("altars." + spot(b), r.id());
        } else if (a[0].equalsIgnoreCase("removealtar")) {
            getConfig().set("altars." + spot(b), null);
        } else {
            return false;
        }
        saveConfig();
        p.sendMessage("Altar updated.");
        return true;
    }

    @Override
    public List<String> onTabComplete(CommandSender s, Command cmd, String label, String[] a) {
        if (a.length == 1) return List.of("give", "altar", "removealtar", "reset");
        if (a.length == 2) return Arrays.stream(Relic.values()).map(Relic::id).filter(i -> i.startsWith(a[1])).toList();
        return null;
    }
}

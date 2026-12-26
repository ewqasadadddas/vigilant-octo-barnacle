package one.lunarix.cases;

import java.util.List;
import java.util.Map;
import one.lunarix.core.Cue;
import one.lunarix.core.Items;
import one.lunarix.core.Puff;
import org.bukkit.Bukkit;
import org.bukkit.Color;
import org.bukkit.DyeColor;
import org.bukkit.Location;
import org.bukkit.Material;
import org.bukkit.Particle;
import org.bukkit.block.BlockFace;
import org.bukkit.block.DecoratedPot;
import org.bukkit.block.data.BlockData;
import org.bukkit.block.data.Directional;
import org.bukkit.configuration.ConfigurationSection;
import org.bukkit.entity.BlockDisplay;
import org.bukkit.entity.Creeper;
import org.bukkit.entity.Display;
import org.bukkit.entity.Entity;
import org.bukkit.entity.EntityType;
import org.bukkit.entity.ItemDisplay;
import org.bukkit.entity.LivingEntity;
import org.bukkit.entity.Player;
import org.bukkit.entity.Spellcaster;
import org.bukkit.entity.TNTPrimed;
import org.bukkit.entity.TropicalFish;
import org.bukkit.inventory.ItemStack;
import org.bukkit.util.Transformation;
import org.joml.AxisAngle4f;
import org.joml.Vector3f;

/** The thirteen looks of an opening. Keys are the names of the files in animations/, which hold their sounds, particles and texts. */
final class Shows {
    interface Maker {
        Show make(LunarixCases plugin, Player player, Crate crate, ConfigurationSection settings, Location corner, Runnable done);
    }

    static final Map<String, Maker> ALL = Map.ofEntries(Map.entry("swords", Swords::new), Map.entry("chests", Chests::new), Map.entry("tnt", Tnt::new), Map.entry("cauldrons", Cauldrons::new), Map.entry("vases", Vases::new),
        Map.entry("creepers", Creepers::new), Map.entry("randmobs", RandomMobs::new), Map.entry("skeletons", Skeletons::new), Map.entry("snowgolems", SnowGolems::new), Map.entry("endermen", Endermen::new),
        Map.entry("bees", Bees::new), Map.entry("illusioners", Illusioners::new), Map.entry("silverfish", Silverfish::new));

    private static final BlockFace[] INWARD = {BlockFace.NORTH, BlockFace.NORTH, BlockFace.EAST, BlockFace.EAST, BlockFace.SOUTH, BlockFace.SOUTH, BlockFace.WEST, BlockFace.WEST};

    private Shows() {}

    private static BlockData facing(Material block, int spot) {
        Directional data = (Directional) block.createBlockData();
        data.setFacing(INWARD[spot]);
        return data;
    }

    private static void dust(Location at, String hex, float size, int count, double spread) {
        at.getWorld().spawnParticle(Particle.DUST, at, count, spread, spread, spread, 0, new Particle.DustOptions(Puff.colour(hex), size));
    }

    /** Moves something along an arc of the given height, a step per tick. */
    private static void arc(Show show, Entity what, Location to, int ticks, double height, Runnable then) {
        Location from = what.getLocation();
        show.steps(ticks, 1, n -> {
            double t = (n + 1.0) / ticks;
            Location l = from.clone().add(to.clone().subtract(from).toVector().multiply(t)).add(0, Math.sin(Math.PI * t) * height, 0);
            l.setDirection(what.getLocation().getDirection());
            what.teleport(l);
        }, then);
    }

    private static ItemDisplay item(Show show, Location at, ItemStack stack, float scale, float turn) {
        return show.thing(at, ItemDisplay.class, d -> {
            d.setItemStack(stack);
            d.setTeleportDuration(1);
            d.setTransformation(new Transformation(new Vector3f(), new AxisAngle4f((float) Math.toRadians(turn), 0, 0, 1), new Vector3f(scale), new AxisAngle4f()));
        });
    }

    // ------------------------------------------------------------ blocks

    /** Stones with swords flying into them. */
    private static final class Swords extends Show {
        private final ItemDisplay[] swords = new ItemDisplay[SPOTS];

        Swords(LunarixCases p, Player who, Crate c, ConfigurationSection s, Location at, Runnable done) { super(p, who, c, s, at, done); }

        @Override void appear() {
            steps(SPOTS, 3, i -> {
                block(spot(i), Material.ANDESITE.createBlockData());
                sound("place.sound", spot(i));
            }, () -> steps(SPOTS, 4, this::fly, () -> after(1200, this::choose)));
        }

        private void fly(int i) {
            ItemStack sword = ItemStack.of(Material.NETHERITE_SWORD);
            sword.editMeta(m -> m.setEnchantmentGlintOverride(true));
            swords[i] = item(this, centre.clone().add(0, 1.4, 0), sword, 1.1f, -135);
            sound("sword.launch.sound", centre);
            s.getStringList("sword.launch.particles").forEach(l -> Puff.of(l).show(centre));
            arc(this, swords[i], spot(i).add(0, 1.3, 0), 16, 4, () -> {
                block(spot(i), Material.COBBLESTONE.createBlockData());
                s.getStringList("sword.land.sounds").forEach(l -> Cue.of(l).play(spot(i)));
            });
        }

        @Override void picked(int i) {
            sound("select.sound", spot(i));
            steps(2, 10, n -> {
                swords[i].teleport(swords[i].getLocation().subtract(0, 0.12, 0));
                crumble(spot(i).add(0, 0.6, 0), Material.COBBLESTONE);
            }, () -> {
                crumble(spot(i), Material.CRACKED_STONE_BRICKS);
                swords[i].remove();
                clear(i);
                win(i, 0.3);
            });
        }

        @Override void folded(int i) {
            crumble(spot(i), Material.COBBLESTONE);
            Cue.of("BLOCK_STONE_BREAK BLOCKS 1 1").play(spot(i));
            swords[i].remove();
            clear(i);
        }
    }

    private static final class Chests extends Show {
        Chests(LunarixCases p, Player who, Crate c, ConfigurationSection s, Location at, Runnable done) { super(p, who, c, s, at, done); }

        @Override void appear() {
            steps(120, 1, n -> {
                for (int side = 0; side < 2; side++) {
                    double turn = n * 0.105 + side * Math.PI;
                    centre.getWorld().spawnParticle(Particle.FLAME, centre.clone().add(Math.cos(turn) * 4, 3 - n * 0.02, Math.sin(turn) * 4), 1, 0, 0, 0, 0);
                }
            }, null);
            oneByOne(s.getLong("spawn.delay"), i -> {
                block(spot(i), facing(Material.CHEST, i));
                sound("spawn.sound", spot(i));
            });
        }

        private void lid(int i) {
            if (spot(i).getBlock().getState() instanceof org.bukkit.block.Chest chest) chest.open();
            Cue.of("BLOCK_CHEST_OPEN BLOCKS 0.7 0.9-1.0").play(spot(i));
        }

        @Override void picked(int i) {
            lid(i);
            after(500, () -> win(i, 1));
        }

        @Override void folded(int i) { lid(i); }

        @Override double loserHeight() { return 1; }
    }

    private static final class Tnt extends Show {
        Tnt(LunarixCases p, Player who, Crate c, ConfigurationSection s, Location at, Runnable done) { super(p, who, c, s, at, done); }

        @Override void appear() {
            steps(SPOTS, 4, i -> {
                BlockDisplay flying = thing(centre, BlockDisplay.class, d -> {
                    d.setBlock(Material.TNT.createBlockData());
                    d.setTeleportDuration(1);
                    d.setTransformation(new Transformation(new Vector3f(-0.4f, 0, -0.4f), new AxisAngle4f(), new Vector3f(0.8f), new AxisAngle4f()));
                });
                s.getStringList("launch.sounds").forEach(l -> Cue.of(l).play(centre));
                puff("launch.particle", centre);
                arc(this, flying, spot(i), 30, 4, () -> {
                    flying.remove();
                    block(spot(i), Material.TNT.createBlockData());
                    sound("land.sound", spot(i));
                });
            }, () -> after(1700, this::choose));
        }

        @Override void picked(int i) {
            clear(i);
            TNTPrimed tnt = thing(spot(i), TNTPrimed.class, t -> {
                t.setFuseTicks(80);
                t.setYield(0);
                t.setGravity(false);
            });
            Cue.of("ENTITY_TNT_PRIMED BLOCKS 1 1").play(spot(i));
            steps(20, 2, n -> spot(i).getWorld().spawnParticle(Particle.SMOKE, spot(i).add(0, 1.1, 0), 3, 0.1, 0.1, 0.1, 0.02), () -> {
                tnt.remove();
                sound("detonate.sound", spot(i));
                s.getStringList("detonate.reveal-particles").forEach(l -> Puff.of(l).show(spot(i).add(0, 0.5, 0)));
                win(i, 0.1);
            });
        }

        @Override void folded(int i) {
            crumble(spot(i), Material.TNT);
            clear(i);
        }
    }

    /** Fish in boiling cauldrons. */
    private static final class Cauldrons extends Show {
        private final Entity[] fish = new Entity[SPOTS];

        Cauldrons(LunarixCases p, Player who, Crate c, ConfigurationSection s, Location at, Runnable done) { super(p, who, c, s, at, done); }

        @Override void appear() {
            oneByOne(s.getLong("spawn.delay"), i -> {
                block(spot(i), Bukkit.createBlockData(s.getString("block")));
                sound("spawn.sound", spot(i));
                puff("spawn.steam.particle", spot(i));
                fish[i] = thing(spot(i).add(0, 0.55, 0), TropicalFish.class, f -> {
                    f.setAI(false);
                    f.setInvulnerable(true);
                    f.setPattern(TropicalFish.Pattern.values()[random.nextInt(TropicalFish.Pattern.values().length)]);
                    f.setBodyColor(DyeColor.values()[random.nextInt(16)]);
                    f.setPatternColor(DyeColor.values()[random.nextInt(16)]);
                });
            });
            every(14, () -> {
                int i = random.nextInt(SPOTS);
                if (fish[i] == null || !fish[i].isValid() || random.nextDouble() > 0.5) return;
                puff("idle-splash.particle", spot(i));
                sound("idle-splash.sound", spot(i));
                arc(this, fish[i], fish[i].getLocation(), 12, 0.7, null);
            });
        }

        @Override void picked(int i) {
            steps(50, 2, n -> {
                double heat = n / 50.0;
                if (random.nextDouble() < 0.1 + heat * 0.5) {
                    puff("boil.bubble.particle", spot(i));
                    sound("boil.bubble.sound", spot(i));
                }
                dust(spot(i).add(0, 1 + heat * 0.5, 0), "DCDCDC", (float) (0.6 + heat), 4, 0.25);
            }, () -> {
                s.getStringList("burst.particles").forEach(l -> Puff.of(l).show(spot(i)));
                sound("burst.sound", spot(i));
                puff("prize.color-burst", spot(i).add(0, 0.5, 0));
                fish[i].remove();
                clear(i);
                win(i, 0.7);
            });
        }

        @Override void folded(int i) {
            puff("finish.reveal-particle", spot(i));
            fish[i].remove();
            clear(i);
        }
    }

    private static final class Vases extends Show {
        Vases(LunarixCases p, Player who, Crate c, ConfigurationSection s, Location at, Runnable done) { super(p, who, c, s, at, done); }

        @Override void appear() {
            List<String> sherds = s.getStringList("sherds.pool");
            oneByOne(s.getLong("spawn.delay"), i -> {
                block(spot(i), facing(Material.DECORATED_POT, i));
                if (spot(i).getBlock().getState() instanceof DecoratedPot pot) {
                    for (DecoratedPot.Side side : DecoratedPot.Side.values()) pot.setSherd(side, Material.valueOf(sherds.get(random.nextInt(sherds.size()))));
                    pot.update(true, false);
                }
                sound("spawn.sound", spot(i));
                wobble(i);
            });
            every(12, () -> { // a vase teases with something grey now and then
                int i = random.nextInt(SPOTS);
                if (chosen >= 0 || random.nextDouble() > 0.4 || spot(i).getBlock().getType() != Material.DECORATED_POT) return;
                ItemDisplay tease = item(this, spot(i).add(0, 1.3, 0), ItemStack.of(Material.GRAY_DYE), 0.5f, 0);
                tease.setBillboard(Display.Billboard.VERTICAL);
                Cue.of("ENTITY_ITEM_PICKUP BLOCKS 0.7 0.5").play(spot(i));
                wobble(i);
                after(500, tease::remove);
            });
        }

        private void wobble(int i) {
            if (spot(i).getBlock().getState() instanceof DecoratedPot pot) pot.startWobble(random.nextBoolean() ? DecoratedPot.WobbleStyle.POSITIVE : DecoratedPot.WobbleStyle.NEGATIVE);
        }

        @Override void picked(int i) {
            steps(9, 7, n -> {
                wobble(i);
                s.getStringList("crack.sounds").forEach(l -> Cue.of(l).play(spot(i)));
                dust(spot(i).add(0, 1.3, 0), "7F2B1B", 1.2f, 10, 0.24);
            }, () -> {
                folded(i);
                win(i, 0.5);
            });
        }

        @Override void folded(int i) {
            crumble(spot(i), Material.DECORATED_POT);
            Cue.of("BLOCK_DECORATED_POT_BREAK BLOCKS 1 1").play(spot(i));
            clear(i);
        }
    }

    /** Silverfish crawl out of stones and gnaw the picked one. */
    private static final class Silverfish extends Show {
        private final LivingEntity[] fish = new LivingEntity[SPOTS];

        Silverfish(LunarixCases p, Player who, Crate c, ConfigurationSection s, Location at, Runnable done) { super(p, who, c, s, at, done); }

        @Override void appear() {
            List<String> stones = s.getStringList("blocks");
            oneByOne(s.getLong("spawn.delay"), i -> {
                block(spot(i), Material.valueOf(stones.get(random.nextInt(stones.size()))).createBlockData());
                sound("spawn.sound", spot(i));
                fish[i] = mob(EntityType.SILVERFISH, i, spot(i).add(0, 0.5, 0), m -> m.setGravity(false));
                arc(this, fish[i], spot(i).add(0, 1, 0), 10, 0, null);
                sound("emerge.sound", spot(i));
                puff("emerge.particle", spot(i));
            });
        }

        @Override void picked(int i) {
            for (int other = 0; other < SPOTS; other++) {
                LivingEntity f = fish[other];
                if (other != i) after(random.nextInt(900), () -> arc(this, f, spot(i).add(random.nextDouble(-0.4, 0.4), 1, random.nextDouble(-0.4, 0.4)), 35, 1.2, null));
            }
            after(2700, () -> steps(9, 7, n -> {
                centre.getWorld().getNearbyPlayers(centre, 24).forEach(p -> p.sendBlockDamage(spot(i), (n + 1) / 10f));
                sound("bite.sound", spot(i));
                crumble(spot(i), spot(i).getBlock().getType());
            }, () -> {
                centre.getWorld().getNearbyPlayers(centre, 24).forEach(p -> p.sendBlockDamage(spot(i), 0));
                sound("break.sound", spot(i));
                for (LivingEntity f : fish) f.remove();
                folded(i);
                win(i, 0.6);
            }));
        }

        @Override void folded(int i) {
            crumble(spot(i), spot(i).getBlock().getType().isAir() ? Material.STONE : spot(i).getBlock().getType());
            clear(i);
        }
    }

    // ------------------------------------------------------------ mobs

    private static void wear(LivingEntity m, Material head, Material hand) {
        if (head != null) m.getEquipment().setHelmet(ItemStack.of(head));
        if (hand != null) m.getEquipment().setItemInMainHand(ItemStack.of(hand));
    }

    /** An archer appears on the case, takes aim and shoots; then the target dies. */
    private static void archer(Show show, LivingEntity target, double targetHeight, Runnable hit) {
        LivingEntity archer = show.mob(EntityType.SKELETON, -1, show.centre.clone().add(0, 0.82, 0), m -> wear(m, Material.GOLDEN_HELMET, Material.BOW));
        dust(archer.getLocation().add(0, 1, 0), "8E5FBF", 2.5f, 20, 0.4);
        Location eye = archer.getEyeLocation(), aim = target.getLocation().add(0, targetHeight, 0), turned = archer.getLocation();
        turned.setDirection(aim.toVector().subtract(eye.toVector()));
        show.after(300, () -> archer.teleport(turned));
        show.after(500, () -> archer.startUsingItem(org.bukkit.inventory.EquipmentSlot.HAND));
        show.after(1500, () -> {
            archer.clearActiveItem();
            show.shoot(eye, aim);
        });
        show.after(1700, hit);
        show.after(2600, archer::remove);
    }

    private static final class Creepers extends Show {
        private final Creeper[] mobs = new Creeper[SPOTS];

        Creepers(LunarixCases p, Player who, Crate c, ConfigurationSection s, Location at, Runnable done) { super(p, who, c, s, at, done); }

        @Override void appear() {
            LivingEntity guardian = mob(EntityType.GUARDIAN, -1, centre.clone().add(0, 3, 0), m -> m.setGravity(false));
            every(2, () -> guardian.setRotation(guardian.getLocation().getYaw() + 6, 0));
            every(2, () -> puff("guardian.smoke.particle", centre.clone().add(0, 2.8, 0)));
            oneByOne(s.getLong("spawn.delay"), i -> {
                mobs[i] = (Creeper) mob(EntityType.CREEPER, i, spot(i), m -> {});
                sound("spawn.sound", spot(i));
            });
        }

        @Override void picked(int i) {
            puff("select.particle", spot(i));
            mobs[i].setPowered(true);
            mobs[i].setMaxFuseTicks(60);
            mobs[i].setIgnited(true);
            after(1600, () -> {
                mobs[i].remove();
                sound("detonate.sound", spot(i));
                s.getStringList("detonate.particles").forEach(l -> Puff.of(l).show(spot(i).add(0, 0.5, 0)));
                win(i, 0.3);
            });
        }

        @Override void folded(int i) { kill(mobs[i]); }
    }

    private static final class RandomMobs extends Show {
        private final LivingEntity[] mobs = new LivingEntity[SPOTS];

        RandomMobs(LunarixCases p, Player who, Crate c, ConfigurationSection s, Location at, Runnable done) { super(p, who, c, s, at, done); }

        @Override void appear() {
            List<String> kinds = s.getStringList("mobs");
            oneByOne(s.getLong("spawn.delay"), i -> {
                EntityType kind = EntityType.valueOf(kinds.get(random.nextInt(kinds.size())));
                mobs[i] = mob(kind, i, spot(i), m -> wear(m, kind == EntityType.PILLAGER ? null : Material.GOLDEN_HELMET, null));
                Cue.of("BLOCK_GILDED_BLACKSTONE_FALL BLOCKS 1 0.5").play(spot(i));
                sound("native-sounds." + kind + ".ambient", spot(i));
            });
        }

        @Override void picked(int i) {
            puff("select.particle", spot(i));
            sound("native-sounds." + mobs[i].getType() + ".death", spot(i));
            kill(mobs[i]);
            after(1000, () -> win(i, 0.5));
        }

        @Override void folded(int i) {
            sound("native-sounds." + mobs[i].getType() + ".death", spot(i));
            kill(mobs[i]);
        }
    }

    /** The picked skeleton turns into a boss that walks around and cuts the others down. */
    private static final class Skeletons extends Show {
        private final LivingEntity[] mobs = new LivingEntity[SPOTS];

        Skeletons(LunarixCases p, Player who, Crate c, ConfigurationSection s, Location at, Runnable done) { super(p, who, c, s, at, done); }

        @Override void appear() {
            oneByOne(s.getLong("spawn.delay"), i -> {
                mobs[i] = mob(EntityType.SKELETON, i, spot(i), m -> wear(m, Material.GOLDEN_HELMET, Material.GOLDEN_SWORD));
                sound("mob.ambient", spot(i));
            });
        }

        @Override void picked(int i) {
            sound("select.sound", spot(i));
            ItemDisplay skull = item(this, spot(i).add(0, 1.6, 0), ItemStack.of(Material.WITHER_SKELETON_SKULL), 0.8f, 0);
            steps(40, 1, n -> {
                skull.teleport(skull.getLocation().add(0, 0.02, 0));
                spot(i).getWorld().spawnParticle(Particle.SOUL, skull.getLocation(), 2, 0.1, 0.1, 0.1, 0.05);
            }, () -> {
                skull.remove();
                mobs[i].remove();
                sound("boss.sound", spot(i));
                LivingEntity boss = mob(EntityType.WITHER_SKELETON, -1, spot(i), m -> wear(m, null, Material.STONE_SWORD));
                walk(boss, i, 1);
            });
        }

        private void walk(LivingEntity boss, int from, int step) {
            if (step == SPOTS) {
                after(700, () -> {
                    Location at = boss.getLocation();
                    boss.remove();
                    sound("boss-death.sound", at);
                    s.getStringList("boss-death.particles").forEach(l -> Puff.of(l).show(at.clone().add(0, 1, 0)));
                    win(from, 0.3);
                });
                return;
            }
            int next = (from + step) % SPOTS;
            Location to = spot(next).add(centre.toVector().subtract(spot(next).toVector()).normalize().multiply(0.8));
            Location start = boss.getLocation();
            steps(9, 1, n -> {
                Location l = start.clone().add(to.clone().subtract(start).toVector().multiply((n + 1) / 9.0));
                l.setDirection(spot(next).toVector().subtract(start.toVector()).setY(0));
                boss.teleport(l);
                l.getWorld().spawnParticle(Particle.SOUL, l.add(0, 1, 0), 2, 0.1, 0.3, 0.1, 0.05);
            }, () -> {
                boss.swingMainHand();
                lose(next);
                walk(boss, from, step + 1);
            });
        }

        @Override void folded(int i) {
            sound("boss.attack.kill-sound", spot(i));
            kill(mobs[i]);
        }
    }

    /** Strays summoned by an altar shoot the picked one. */
    private static final class SnowGolems extends Show {
        private final LivingEntity[] mobs = new LivingEntity[SPOTS];

        SnowGolems(LunarixCases p, Player who, Crate c, ConfigurationSection s, Location at, Runnable done) { super(p, who, c, s, at, done); }

        @Override void appear() {
            sound("start-sound", centre);
            Location altar = centre.clone().add(0, 2.5, 0);
            steps(20, 1, n -> dust(centre.clone().add(0, 0.6 + n * 0.1, 0), "800080", 0.05f + n * 0.05f, 12, 0.13), () -> {
                block(centre.clone().add(0, 2, 0), Material.SPAWNER.createBlockData());
                steps(40, 1, n -> dust(altar, "FFA500", 0.5f + n * 0.02f, 8, 0.3 + n * 0.02), () -> oneByOne(300, i -> {
                    Location to = spot(i).add(0, 0.5, 0);
                    for (int k = 0; k <= 30; k++) dust(altar.clone().add(to.clone().subtract(altar).toVector().multiply(k / 30.0)), "FFA500", 1, 1, 0);
                    Cue.of("ENTITY_WITHER_SPAWN BLOCKS 0.05 2").play(spot(i));
                    mobs[i] = mob(EntityType.STRAY, i, spot(i), m -> wear(m, Material.CHAINMAIL_HELMET, Material.BOW));
                }));
            });
        }

        @Override void picked(int i) {
            sound("select.sound", spot(i));
            Location aim = spot(i).add(0, 1.2, 0);
            for (int other = 0; other < SPOTS; other++) {
                if (other == i) continue;
                LivingEntity m = mobs[other];
                Location turned = m.getLocation();
                turned.setDirection(aim.toVector().subtract(m.getEyeLocation().toVector()));
                m.teleport(turned);
                after(900 + 40L * other, () -> shoot(m.getEyeLocation().add(turned.getDirection().multiply(0.6)), aim));
            }
            after(1300, () -> {
                sound("death.vanilla-sound", spot(i));
                puff("death.particle", spot(i));
                kill(mobs[i]);
                centre.clone().add(0, 2, 0).getBlock().setType(Material.AIR, false);
                after(900, () -> win(i, 0.6));
            });
        }

        @Override void folded(int i) {
            Cue.of("ENTITY_STRAY_DEATH HOSTILE 0.7 1").play(spot(i));
            kill(mobs[i]);
        }
    }

    /** Eyes of ender hover over the spots. */
    private static final class Endermen extends Show {
        private final ItemDisplay[] eyes = new ItemDisplay[SPOTS];

        Endermen(LunarixCases p, Player who, Crate c, ConfigurationSection s, Location at, Runnable done) { super(p, who, c, s, at, done); }

        @Override void appear() {
            LivingEntity caller = mob(EntityType.ENDERMAN, -1, centre.clone().add(0, 0.82, 0), m -> m.setGravity(false));
            sound("summoner.sound", centre);
            every(1, () -> {
                if (caller.isValid()) caller.setRotation(caller.getLocation().getYaw() + 18, 30);
            });
            after(1000, () -> steps(SPOTS, 6, i -> {
                eyes[i] = item(this, spot(i).add(0, 0.95, 0), ItemStack.of(Material.ENDER_EYE), 0.7f, 0);
                eyes[i].setBillboard(Display.Billboard.CENTER);
                target(i, spot(i).add(0, 1.4, 0), 0.9f);
                sound("eye.sound", spot(i));
                arc(this, eyes[i], spot(i).add(0, 1.85, 0), 20, 0, null);
            }, () -> {
                sound("summoner.leave-sound", centre);
                caller.getWorld().spawnParticle(Particle.PORTAL, caller.getLocation().add(0, 1.4, 0), 80, 0.3, 0.8, 0.3, 0.3);
                caller.remove();
                after(700, this::choose);
            }));
            every(2, () -> {
                for (ItemDisplay eye : eyes) if (eye != null && eye.isValid()) dust(eye.getLocation().subtract(0, 0.15, 0), "0B5748", 0.5f, 2, 0.1);
            });
        }

        @Override void picked(int i) {
            untarget(i);
            Location rest = spot(i).add(0, 1.5, 0);
            arc(this, eyes[i], rest, 15, 0, () -> steps(30, 1, n -> {
                double shake = n * 0.004;
                eyes[i].teleport(rest.clone().add(random.nextDouble(-1, 1) * shake, 0, random.nextDouble(-1, 1) * shake));
                if (n % 5 == 0) sound("select.charge-sound", spot(i));
                dust(rest, "C400FF", 0.8f, 3, 0.25);
            }, () -> {
                burst(i);
                win(i, 1.2);
            }));
        }

        private void burst(int i) {
            Location l = eyes[i].getLocation();
            sound("reveal.sound", spot(i));
            l.getWorld().spawnParticle(Particle.PORTAL, l, 60, 0.15, 0.15, 0.15, 0.6);
            l.getWorld().spawnParticle(Particle.ITEM, l, 20, 0.1, 0.1, 0.1, 0.1, ItemStack.of(Material.ENDER_EYE));
            eyes[i].remove();
        }

        @Override void folded(int i) {
            untarget(i);
            burst(i);
        }

        @Override double loserHeight() { return 1.2; }
    }

    private static final class Bees extends Show {
        private final LivingEntity[] bees = new LivingEntity[SPOTS];

        Bees(LunarixCases p, Player who, Crate c, ConfigurationSection s, Location at, Runnable done) { super(p, who, c, s, at, done); }

        @Override void appear() {
            steps(SPOTS, 8, i -> {
                bees[i] = mob(EntityType.BEE, i, centre.clone().add(0, 1, 0), m -> m.setGravity(false));
                sound("spawn.sound", centre);
                puff("spawn.particle", centre);
                Location to = spot(i);
                double turn = Math.atan2(to.getZ() - centre.getZ(), to.getX() - centre.getX()), radius = centre.distance(to);
                steps(60, 1, n -> { // a spiral that opens towards the spot
                    double t = (n + 1) / 60.0, a = turn - (1 - t) * 3 * Math.PI;
                    Location l = centre.clone().add(Math.cos(a) * radius * t, 1 + 1.2 * t + Math.sin(n * 0.3) * 0.05, Math.sin(a) * radius * t);
                    l.setDirection(l.toVector().subtract(bees[i].getLocation().toVector()));
                    bees[i].teleport(l);
                }, null);
            }, () -> after(3000, this::choose));
        }

        @Override void picked(int i) {
            puff("select.particle", bees[i].getLocation());
            sound("select.sound", bees[i].getLocation());
            archer(this, bees[i], 0.3, () -> {
                s.getStringList("winner-death.sounds").forEach(l -> Cue.of(l).play(bees[i].getLocation()));
                bees[i].getWorld().spawnParticle(Particle.EXPLOSION, bees[i].getLocation(), 6, 0.5, 0.5, 0.5, 0);
                bees[i].remove();
                win(i, 1.4);
            });
        }

        @Override void folded(int i) {
            Cue.of("ENTITY_BEE_DEATH NEUTRAL 0.8 1").play(bees[i].getLocation());
            bees[i].getWorld().spawnParticle(Particle.POOF, bees[i].getLocation(), 8, 0.2, 0.2, 0.2, 0.02);
            bees[i].remove();
        }

        @Override double loserHeight() { return 1.4; }
    }

    private static final class Illusioners extends Show {
        private final LivingEntity[] mobs = new LivingEntity[SPOTS];

        Illusioners(LunarixCases p, Player who, Crate c, ConfigurationSection s, Location at, Runnable done) { super(p, who, c, s, at, done); }

        @Override void appear() {
            LivingEntity caster = mob(EntityType.ILLUSIONER, -1, centre.clone().add(0, 0.82, 0), m -> ((Spellcaster) m).setSpell(Spellcaster.Spell.DISAPPEAR));
            after(700, () -> steps(SPOTS, 6, i -> {
                Location look = caster.getLocation().setDirection(spot(i).toVector().subtract(centre.toVector()));
                caster.teleport(look);
                puff("summoner.particle", centre);
                sound("summoner.sound", centre);
                mobs[i] = mob(EntityType.ILLUSIONER, i, spot(i), m -> wear(m, null, Material.BOW));
                spot(i).getWorld().spawnParticle(Particle.WITCH, spot(i).add(0, 1, 0), 30, 0.2, 0.5, 0.2, 0.05);
                sound("mirror.sound", spot(i));
            }, () -> {
                dust(caster.getLocation().add(0, 1, 0), "8E5FBF", 2.5f, 30, 0.4);
                caster.remove();
                choose();
            }));
        }

        @Override void picked(int i) {
            archer(this, mobs[i], 1, () -> {
                sound("winner.death-sound", spot(i));
                puff("winner.particle", spot(i));
                kill(mobs[i]);
                after(900, () -> win(i, 0.6));
            });
        }

        @Override void folded(int i) {
            dust(spot(i).add(0, 1, 0), "8E5FBF", 2.5f, 25, 0.4);
            Cue.of("BLOCK_LAVA_EXTINGUISH BLOCKS 0.7 0.5").play(spot(i));
            mobs[i].remove();
        }
    }
}

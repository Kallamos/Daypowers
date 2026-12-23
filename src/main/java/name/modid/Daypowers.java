package name.modid;

import com.mojang.brigadier.CommandDispatcher;
import com.mojang.brigadier.arguments.IntegerArgumentType;
import com.mojang.brigadier.arguments.StringArgumentType;
import com.mojang.brigadier.builder.LiteralArgumentBuilder;
import com.mojang.brigadier.exceptions.CommandSyntaxException;
import com.mojang.serialization.Codec;
import net.fabricmc.api.ModInitializer;
import net.fabricmc.fabric.api.attachment.v1.AttachmentRegistry;
import net.fabricmc.fabric.api.attachment.v1.AttachmentType;
import net.fabricmc.fabric.api.command.v2.CommandRegistrationCallback;
import net.fabricmc.fabric.api.entity.event.v1.ServerLivingEntityEvents;
import net.fabricmc.fabric.api.entity.event.v1.ServerPlayerEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerEntityEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerLifecycleEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import net.fabricmc.fabric.api.event.player.PlayerBlockBreakEvents;
import net.fabricmc.fabric.api.event.player.UseBlockCallback;
import net.minecraft.registry.tag.BlockTags;
import net.minecraft.registry.tag.BiomeTags;
import net.minecraft.world.biome.Biome;
import net.minecraft.world.biome.BiomeKeys;
import net.fabricmc.fabric.api.event.player.UseEntityCallback;
import net.fabricmc.fabric.api.event.player.UseItemCallback;
import net.fabricmc.fabric.api.networking.v1.ServerPlayConnectionEvents;
import net.minecraft.command.CommandSource;
import net.minecraft.command.argument.EntityArgumentType;
import net.minecraft.entity.Entity;
import net.minecraft.entity.EntityType;
import net.minecraft.entity.EquipmentSlot;
import net.minecraft.entity.FallingBlockEntity;
import net.minecraft.entity.ItemEntity;
import net.minecraft.entity.LivingEntity;
import net.minecraft.entity.SpawnReason;
import net.minecraft.entity.TntEntity;
import net.minecraft.entity.attribute.EntityAttributeInstance;
import net.minecraft.entity.attribute.EntityAttributes;
import net.minecraft.entity.damage.DamageSource;
import net.minecraft.entity.effect.StatusEffect;
import net.minecraft.entity.effect.StatusEffectInstance;
import net.minecraft.entity.effect.StatusEffects;
import net.minecraft.entity.mob.CreeperEntity;
import net.minecraft.entity.mob.MobEntity;
import net.minecraft.entity.mob.Monster;
import net.minecraft.entity.mob.VexEntity;
import net.minecraft.entity.player.PlayerEntity;
import net.minecraft.entity.projectile.FireballEntity;
import net.minecraft.entity.projectile.ProjectileEntity;
import net.minecraft.item.Item;
import net.minecraft.item.ItemStack;
import net.minecraft.item.Items;
import net.minecraft.network.packet.s2c.play.EntityVelocityUpdateS2CPacket;
import net.minecraft.particle.ParticleEffect;
import net.minecraft.particle.ParticleTypes;
import net.minecraft.registry.RegistryKey;
import net.minecraft.registry.RegistryKeys;
import net.minecraft.registry.entry.RegistryEntry;
import net.minecraft.registry.tag.DamageTypeTags;
import net.minecraft.scoreboard.Scoreboard;
import net.minecraft.scoreboard.Team;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.command.CommandManager;
import net.minecraft.server.command.ServerCommandSource;
import net.minecraft.server.network.ServerPlayerEntity;
import net.minecraft.server.world.ServerWorld;
import net.minecraft.sound.SoundCategory;
import net.minecraft.sound.SoundEvent;
import net.minecraft.sound.SoundEvents;
import net.minecraft.structure.StructureStart;
import net.minecraft.text.MutableText;
import net.minecraft.text.Text;
import net.minecraft.util.ActionResult;
import net.minecraft.util.Formatting;
import net.minecraft.util.Hand;
import net.minecraft.util.Identifier;
import net.minecraft.util.hit.BlockHitResult;
import net.minecraft.util.hit.HitResult;
import net.minecraft.util.math.BlockPos;
import net.minecraft.util.math.Box;
import net.minecraft.util.math.Vec3d;
import net.minecraft.world.RaycastContext;
import net.minecraft.world.World;
import net.minecraft.world.gen.structure.Structure;
import net.minecraft.world.gen.structure.StructureKeys;
import it.unimi.dsi.fastutil.longs.LongArrayList;
import net.minecraft.block.Block;
import net.minecraft.block.BlockState;
import net.minecraft.block.Blocks;
import net.minecraft.block.ChestBlock;
import net.minecraft.block.entity.ChestBlockEntity;
import net.minecraft.component.DataComponentTypes;
import net.minecraft.component.type.LoreComponent;
import net.minecraft.inventory.SimpleInventory;
import net.minecraft.screen.GenericContainerScreenHandler;
import net.minecraft.screen.ScreenHandlerType;
import net.minecraft.screen.SimpleNamedScreenHandlerFactory;
import net.minecraft.screen.slot.SlotActionType;
import net.minecraft.entity.ExperienceOrbEntity;
import net.minecraft.entity.boss.BossBar;
import net.minecraft.entity.boss.ServerBossBar;
import net.minecraft.text.ClickEvent;
import net.minecraft.util.math.Direction;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Comparator;
import java.util.Deque;
import java.util.EnumMap;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ThreadLocalRandom;
import java.util.function.Predicate;

public class Daypowers implements ModInitializer {

    public static final String MOD_ID = "daypowers";
    public static final Logger LOGGER = LoggerFactory.getLogger(MOD_ID);
    private static final String ALLY_TAG = "daypowers_ally";
    private static final String BOSS_TAG = "dp_boss";

    public static final AttachmentType<String> POWER_ATTACHMENT = AttachmentRegistry.create(
            Identifier.of(MOD_ID, "power"), b -> b.persistent(Codec.STRING).copyOnDeath());
    public static final AttachmentType<String> TARGET_ATTACHMENT = AttachmentRegistry.create(
            Identifier.of(MOD_ID, "target"), b -> b.persistent(Codec.STRING).copyOnDeath());
    public static final AttachmentType<Boolean> ALT_ATTACHMENT = AttachmentRegistry.create(
            Identifier.of(MOD_ID, "alt"), b -> b.persistent(Codec.BOOL).copyOnDeath());
    public static final AttachmentType<Integer> TOKEN_ATTACHMENT = AttachmentRegistry.create(
            Identifier.of(MOD_ID, "tokens"), b -> b.persistent(Codec.INT).copyOnDeath());
    public static final AttachmentType<String> SKILLS_ATTACHMENT = AttachmentRegistry.create(
            Identifier.of(MOD_ID, "skills"), b -> b.persistent(Codec.STRING).copyOnDeath());
    public static final AttachmentType<Integer> MASTERY_ATTACHMENT = AttachmentRegistry.create(
            Identifier.of(MOD_ID, "mastery"), b -> b.persistent(Codec.INT).copyOnDeath());
    public static final AttachmentType<Integer> DAYBONUS_ATTACHMENT = AttachmentRegistry.create(
            Identifier.of(MOD_ID, "day_bonus"), b -> b.persistent(Codec.INT).copyOnDeath());
    public static final AttachmentType<Integer> TRIALDAY_ATTACHMENT = AttachmentRegistry.create(
            Identifier.of(MOD_ID, "trial_day"), b -> b.persistent(Codec.INT).copyOnDeath());
    public static final AttachmentType<Integer> RIPE_ATTACHMENT = AttachmentRegistry.create(
            Identifier.of(MOD_ID, "ripeness"), b -> b.persistent(Codec.INT).copyOnDeath());
    public static final AttachmentType<String> QUICK_ATTACHMENT = AttachmentRegistry.create(
            Identifier.of(MOD_ID, "quickbar"), b -> b.persistent(Codec.STRING).copyOnDeath());
    public static final AttachmentType<Boolean> ROT_ATTACHMENT = AttachmentRegistry.create(
            Identifier.of(MOD_ID, "combo"), b -> b.persistent(Codec.BOOL).copyOnDeath());
    public static final AttachmentType<Boolean> GEST_OFF_ATTACHMENT = AttachmentRegistry.create(
            Identifier.of(MOD_ID, "gestures_off"), b -> b.persistent(Codec.BOOL).copyOnDeath());
    public static final AttachmentType<Integer> STREAK_ATTACHMENT = AttachmentRegistry.create(
            Identifier.of(MOD_ID, "streak"), b -> b.persistent(Codec.INT).copyOnDeath());
    public static final AttachmentType<Integer> STREAKDAY_ATTACHMENT = AttachmentRegistry.create(
            Identifier.of(MOD_ID, "streak_day"), b -> b.persistent(Codec.INT).copyOnDeath());
    public static final AttachmentType<Long> DAYFLAGS_ATTACHMENT = AttachmentRegistry.create(
            Identifier.of(MOD_ID, "day_flags"), b -> b.persistent(Codec.LONG).copyOnDeath());
    public static final AttachmentType<Integer> BPOINTS_ATTACHMENT = AttachmentRegistry.create(
            Identifier.of(MOD_ID, "boss_points"), b -> b.persistent(Codec.INT).copyOnDeath());

    // ------------------------------------------------------------------ powers

    public enum Power {
        FIREBALL("fireball", "Fireball", Items.GUNPOWDER),
        JOHNNY("johnny", "Summoner", Items.STICK),
        TIMESTOP("timestop", "Time Stop", Items.CLOCK),
        DOMAIN("domain", "Domain", Items.INK_SAC),
        REWIND("rewind", "Rewind", Items.AMETHYST_SHARD),
        BLINK("blink", "Blink", Items.PRISMARINE_SHARD),
        GRAVITY("gravity", "Gravity", Items.FEATHER),
        LEECH("leech", "Leech", Items.SLIME_BALL),
        MARK("mark", "Mark", Items.RABBIT_FOOT),
        SURGE("surge", "Surge", Items.SUGAR);

        public final String id;
        public final String display;
        public final Item item;

        Power(String id, String display, Item item) {
            this.id = id;
            this.display = display;
            this.item = item;
        }

        public static Power byId(String id) {
            for (Power pw : values()) {
                if (pw.id.equalsIgnoreCase(id)) return pw;
            }
            return null;
        }
    }

    private static List<String> powerIds() {
        List<String> ids = new ArrayList<>();
        for (Power pw : Power.values()) ids.add(pw.id);
        return ids;
    }

    // ----------------------------------------------------------------- records

    private record Scale(long day, double p) {}
    private record Frozen(boolean noAi, boolean noGravity, Vec3d pos, float yaw, float pitch, Vec3d vel) {}
    private record Fb(FireballEntity entity, UUID owner, double radius) {}
    private record Snap(Vec3d pos, float health, ServerWorld world) {}
    private record Anchor(Vec3d pos, ServerWorld world) {}
    private record BossInfo(Power pw, int day, boolean structure) {}

    @FunctionalInterface
    private interface TickFn {
        void tick(LivingEntity owner, ServerWorld world, long elapsed);
    }

    @FunctionalInterface
    private interface Cast {
        boolean run(LivingEntity o, ServerWorld w, Scale s);
    }

    private record Ability(String name, int day, double cd0, double cd1, String desc, Cast cast) {}

    private static final class Active {
        final UUID owner;
        final ServerWorld world;
        final String label;
        final long startTick;
        final long endTick;
        final TickFn fn;
        final Runnable end;

        Active(UUID owner, ServerWorld world, String label, long startTick, long endTick, TickFn fn, Runnable end) {
            this.owner = owner;
            this.world = world;
            this.label = label;
            this.startTick = startTick;
            this.endTick = endTick;
            this.fn = fn;
            this.end = end;
        }
    }

    // -------------------------------------------------------------------- kits

    private static final Map<Power, List<Ability>> KITS = new EnumMap<>(Power.class);
    private static final Map<Power, String[]> PASSIVES = new EnumMap<>(Power.class);
    private static final Map<Power, Formatting> POWER_COLOR = new EnumMap<>(Power.class);
    /** Abilities bosses never use (utility / toggles / self-only). */
    private static final Set<String> BOSS_SKIP = Set.of("Pocket Dimension", "Dismiss Johnny", "Neutron Form", "Replay", "Anchor", "Overclock", "Infinity", "Pull Step", "Push Step", "Phoenix", "Rewind", "Temporal Haven", "Gravity Anchor", "Gravity Repel", "Gravity Grip", "Bat Form", "Phoenix Wings", "Hunter's Pounce", "Slipstream", "Paradox", "Frenzy", "Phase Walk", "Reversal", "Chrono Skip", "Hunter's Veil", "Encore", "Foresight", "Rift Gate", "Banish", "Long Shot", "Cinder Brand", "Ravager Charge", "Black Flash", "Focus Fire", "Rally", "Out of Time", "Capacitor", "Thunder Leap", "Bear Trap", "Bounty", "Binding Vow", "Blood Mist", "Dominion", "Reverse Technique", "Scramble");

    private static Ability ab(String name, int day, double cd0, double cd1, String desc, Cast c) {
        return new Ability(name, day, cd0, cd1, desc, c);
    }

    static {
        POWER_COLOR.put(Power.FIREBALL, Formatting.RED);
        POWER_COLOR.put(Power.JOHNNY, Formatting.DARK_GREEN);
        POWER_COLOR.put(Power.TIMESTOP, Formatting.YELLOW);
        POWER_COLOR.put(Power.DOMAIN, Formatting.DARK_PURPLE);
        POWER_COLOR.put(Power.REWIND, Formatting.LIGHT_PURPLE);
        POWER_COLOR.put(Power.BLINK, Formatting.DARK_AQUA);
        POWER_COLOR.put(Power.GRAVITY, Formatting.BLUE);
        POWER_COLOR.put(Power.LEECH, Formatting.DARK_RED);
        POWER_COLOR.put(Power.MARK, Formatting.GOLD);
        POWER_COLOR.put(Power.SURGE, Formatting.AQUA);

        PASSIVES.put(Power.FIREBALL, new String[]{"Ember Skin",
                "You are immune to fire, and every blow you land sets its target ablaze."});
        PASSIVES.put(Power.JOHNNY, new String[]{"Mending Bond",
                "Johnny returns on his own a short while after he falls, and while he is out he mends the armor you wear and the tools you hold."});
        PASSIVES.put(Power.TIMESTOP, new String[]{"Temporal Sense",
                "Projectiles that fly near you slow to a crawl, and your hands move faster."});
        PASSIVES.put(Power.DOMAIN, new String[]{"Shadowcloak",
                "You see in the dark, and in dim places you grow swifter and stronger."});
        PASSIVES.put(Power.REWIND, new String[]{"Second Chance",
                "Every so often a fatal blow rewinds you to safety instead of killing you."});
        PASSIVES.put(Power.BLINK, new String[]{"Phase Shift",
                "Attacks sometimes pass straight through you, and you are light on your feet."});
        PASSIVES.put(Power.GRAVITY, new String[]{"Infinity",
                "You never take fall damage. Use the Infinity ability to toggle a field that wraps you in a field that stops projectiles and holds enemies away, at the cost of energy. Sure-hit area powers and teleports still get through."});
        PASSIVES.put(Power.LEECH, new String[]{"Vampiric Touch",
                "Your melee hits heal you."});
        PASSIVES.put(Power.MARK, new String[]{"Hunter's Instinct",
                "Your hits automatically mark the enemy for 5 seconds. You see in the dark, and enemies near death around you are revealed."});
        PASSIVES.put(Power.SURGE, new String[]{"Static Charge",
                "You are always a little faster, and your blows arc lightning to nearby enemies."});

        KITS.put(Power.FIREBALL, List.of(
                ab("Fireball", 1, 8, 38, "Hurl a fireball. A direct hit slays the one it strikes; the blast around it scorches everything nearby without harming the terrain. Later you hurl a volley. Use it again while a fireball is still flying to detonate it where it is.", Daypowers::fbPrimary),
                ab("Magma Lance", 10, 9, 18, "Drive a lance of molten fire through everything in a long straight line. It hits bosses and giants far harder than a fireball ever could.", Daypowers::fbLance),
                ab("Flame Burst", 10, 8, 30, "Erupt in a ring of fire that scorches and hurls back everything around you.", Daypowers::fbBurst),
                ab("Ember Mines", 25, 20, 45, "Scatter hidden mines of fire around the spot you look at. Enemies that step near one set it off, and a blast sets off every mine near it. A trap for the smart: lure, kite, and watch the chain reaction.", Daypowers::fbMines),
                ab("Fire Tornado", 25, 20, 45, "Conjure a roaring tornado of fire that follows where you look, lifting, scorching and flinging everything it touches. Steer it into a crowd.", Daypowers::fbTornado),
                ab("Cinder Brand", 40, 18, 32, "REQUIRES the Brand skill. Burn a brand into the enemy you look at: it smoulders and takes much more damage from everything you throw at it. Made for bosses.", Daypowers::fbBrand),
                ab("Phoenix Wings", 50, 30, 50, "REQUIRES the Wings skill. Burst into flaming wings and FLY. Longer and fiercer by day, shorter and weaker at night. You scorch everything beneath and around you, and crash down in a fiery shockwave when it ends.", Daypowers::fbWings),
                ab("Fire Dash", 50, 12, 30, "Rocket forward as a living flame, burning everything you pass through.", Daypowers::fbDash),
                ab("Phoenix", 75, 60, 120, "Become a phoenix: if you would die, you rise again in a burst of flame.", Daypowers::fbPhoenix),
                ab("Supernova", 100, 110, 170, "Gather the power of a star, then release it. Weak creatures caught in the blast are obliterated, the rest are badly burned.", Daypowers::fbSupernova)));

        KITS.put(Power.JOHNNY, List.of(
                ab("Summon Johnny", 1, 20, 90, "Summon Johnny, a loyal Vindicator bruiser. Use it again while he lives to call him to your side for free.", Daypowers::jPrimary),
                ab("Dismiss Johnny", 1, 0, 0, "Send Johnny and all your other allies away.", Daypowers::jDismiss),
                ab("Focus Fire", 10, 14, 28, "Order all your allies onto the enemy you look at: they turn on it together, faster and stronger, and it glows for everyone to see.", Daypowers::jFocus),
                ab("Sharpshooter", 10, 20, 50, "Call a pillager sniper. He snipes your target with sure-hit shots from far away, harder on marked enemies, and shoots faster the stronger you are.", Daypowers::jArcher),
                ab("Bulwark", 25, 35, 80, "Call an iron guardian that holds the front line and draws enemies to it.", Daypowers::jBulwark),
                ab("Rally", 40, 30, 60, "A war cry: every ally is healed to full, hardened and regenerating, and you are mended and cleansed too.", Daypowers::jRally),
                ab("Charm", 50, 35, 80, "Bend the hostile creatures around you to your will; they fight for you for a time.", Daypowers::jCharm),
                ab("Ravager Charge", 60, 40, 85, "REQUIRES the Ram skill. Unleash a rampaging Ravager that tramples whatever it meets.", Daypowers::jRam),
                ab("Warlock", 75, 45, 100, "Call a warlock who rains fangs on your enemies from behind your lines.", Daypowers::jWarlock),
                ab("Legion", 100, 100, 160, "Summon a full war band at peak strength.", Daypowers::jLegion)));

        KITS.put(Power.TIMESTOP, List.of(
                ab("Time Stop", 1, 22, 60, "Freeze the world around you and gain huge strength. One empowered strike ends the stop, and the damage dealt to frozen enemies returns as an echo; use it defensively and you keep the whole duration.", Daypowers::tsPrimary),
                ab("Stasis", 1, 14, 35, "Lock the enemy you look at (more at higher power) in stasis. Every hit you land on them is stored and comes back as an echo when time resumes.", Daypowers::tsStasis),
                ab("Temporal Rift", 10, 18, 45, "Tear a rift in time where you look: enemies inside crawl, weaken and age, taking damage, while projectiles crawl and you move at full speed.", Daypowers::tsSlowField),
                ab("Time Blades", 25, 22, 55, "Unleash a barrage of unseen blades on every enemy around you.", Daypowers::tsBarrage),
                ab("Out of Time", 40, 40, 70, "Step outside the flow of time: for a moment nothing can touch you and enemies forget you. You return in a burst that hurts and slows what is near, and mends you.", Daypowers::tsOutOfTime),
                ab("Reversal", 50, 20, 45, "Turn every projectile around you back on whoever fired it, and slow the enemies that remain.", Daypowers::tsReversal),
                ab("Snapback", 50, 20, 45, "Mark where every enemy around you stands. A few seconds later they are yanked back to those spots and hurt, and the further they ran, the harder it hits. Make them run.", Daypowers::tsSnapback),
                ab("Encore", 60, 30, 60, "REQUIRES the Encore skill. Repeat the last ability you used, instantly and for free.", Daypowers::tsEncore),
                ab("Chrono Skip", 75, 60, 90, "Skip ahead in time: most of your other cooldowns are cut down at once and you move in fast-forward for a few seconds.", Daypowers::tsSkip),
                ab("World Stop", 100, 120, 180, "Stop the world for a long time. Every strike you land is stored and released as one ruinous echo.", Daypowers::tsWorldStop)));

        KITS.put(Power.DOMAIN, List.of(
                ab("Domain Expansion", 1, 35, 95, "Expand a domain around you. Enemies inside cannot escape, and every one of them is cut by unavoidable slashes. At high power the slashes destroy ordinary creatures outright.", Daypowers::dmPrimary),
                ab("Dismantle", 10, 6, 15, "Fire a fan of invisible slashes down the line you are looking.", Daypowers::dmDismantle),
                ab("Hemorrhage", 25, 30, 55, "Open a wound on every enemy around you. They bleed for a long while, through armor, and bosses bleed too.", Daypowers::dmHemorrhage),
                ab("Cleave", 25, 14, 34, "A single devastating cut at the enemy you look at. It slays what it strikes.", Daypowers::dmCleave),
                ab("Black Flash", 25, 22, 40, "REQUIRES the Flash skill. For a while your melee blows can land as a Black Flash, a crushing, distorted strike. Landing them in a row builds a streak and a bigger one.", Daypowers::dmFlash),
                ab("Bladeward", 40, 30, 55, "Wrap yourself in a ring of whirling blades. Everything that comes close is cut and shoved back, enemy projectiles are sliced out of the air, and you are hardened against what gets through. A defence that bites.", Daypowers::dmBladeward),
                ab("Binding Vow", 50, 60, 100, "Swear a vow in blood: lose a quarter of your health and for a while gain huge strength and speed, and your cooldowns tick twice as fast. You pay for it in weakness after.", Daypowers::dmVow),
                ab("Reverse Technique", 60, 40, 75, "Turn the curse inward: heal a great share of your health over a few seconds and cleanse every ailment.", Daypowers::dmReverse),
                ab("Dominion", 75, 45, 80, "Your presence alone brings everything around you to its knees: enemies are crushed, slowed and weakened and lose track of you. Bosses resist.", Daypowers::dmDominion),
                ab("Executioner's Cage", 100, 70, 120, "Seal the enemy you look at, and everything near it, in a sphere of whirling blades. Nothing can leave. It is cut again and again, and finished by one enormous cut when the cage closes. Made for killing one big thing.", Daypowers::dmCage)));

        KITS.put(Power.REWIND, List.of(
                ab("Rewind", 1, 14, 32, "Snap back to where you were about 5 seconds ago with your health from then, healed further. A shockwave hits where you leave AND where you arrive, so rewinding through enemies punishes them twice.", Daypowers::rwRewind2),
                ab("Anchor", 10, 5, 10, "Plant a temporal anchor. Use it again to return, shockwaving where you leave, healing as you go. With the Checkpoint skill a planted Anchor will also save you once from a killing blow.", Daypowers::rwAnchor2),
                ab("Replay", 10, 22, 40, "Start recording. Every point of damage you deal for several seconds, with powers, weapons or arrows, is stored. When the recording ends (or you cast it again) it is replayed in full on everything you hurt. Build a huge burst first, then replay it: the boss-killer for people who plan.", Daypowers::rwReplay),
                ab("Temporal Haven", 25, 25, 55, "Plant a bubble of slowed time where you stand. Enemy projectiles are erased inside it, you and your allies are healed and hardened, and enemies crawl. A safe place to fight from, or to recover in.", Daypowers::rwHaven),
                ab("Time Loop", 25, 30, 70, "Record every blow you take while shielded, then throw it all back at your enemies, multiplied, and heal from it.", Daypowers::rwLoop2),
                ab("Undo", 40, 12, 28, "Erase the enemy you look at from its last moment. A foe that is charging a big attack has that attack undone (and takes double damage); otherwise it is struck, slowed and thrown back.", Daypowers::rwUndo),
                ab("Pocket Dimension", 50, 20, 40, "Open a pocket dimension. Use it on the enemy you look at, and the creatures beside it, to pull them inside. The tougher what you hold, the more crippled you are: slower, weaker, and your cooldowns drag. Use it again to let everything out, angry. Works on bosses, never on final bosses.", Daypowers::rwPocket),
                ab("Foresight", 50, 35, 65, "REQUIRES the Foresight skill. You see the next few blows before they land: the next several hits against you simply never happen.", Daypowers::rwForesight),
                ab("Overclock", 75, 60, 120, "Refresh your other abilities and race ahead of time.", Daypowers::rwOverclock2),
                ab("Paradox", 100, 120, 180, "Erase your enemies' recent history: they are torn apart while you return renewed and every other cooldown resets.", Daypowers::rwParadox2)));

        KITS.put(Power.BLINK, List.of(
                ab("Blink", 1, 6, 3, "Teleport far in the direction you look. Everything on the path is slashed, and your landing strikes back. Chain several blinks before the cooldown starts.", Daypowers::blPrimary),
                ab("Phantom Flurry", 10, 15, 35, "Lock onto the enemy you look at and flash around it, striking from every side in a rapid single-target burst, then return.", Daypowers::blFlurry),
                ab("Rift Gate", 10, 22, 45, "REQUIRES the Portals skill. Open a gate under your feet and a second one where you look. Anything that steps into one comes out of the other.", Daypowers::blGate),
                ab("Swap", 25, 10, 25, "Trade places with the enemy you are looking at, blinding them.", Daypowers::blSwap),
                ab("Slipstream", 40, 28, 50, "For a short while every time you are hit you slip away: a free blink away from your attacker, a burst of speed and a slash where you stood. It triggers only a few times.", Daypowers::blSlip),
                ab("Phase Walk", 50, 30, 60, "Turn ghostly; enemies you pass through are cut.", Daypowers::blPhase),
                ab("Scramble", 60, 30, 55, "Shuffle space around you: every enemy is flung to a random spot, blinded and robbed of its target. Bosses are only slowed.", Daypowers::blScramble),
                ab("Banish", 65, 40, 75, "REQUIRES the Banish skill. Exile the enemy you look at to the void high above for a few seconds. It returns and crashes back down, hurt and slowed. Not bosses.", Daypowers::blBanish),
                ab("Rift Wall", 75, 20, 45, "Tear open a wall of spatial blades across your path. Enemies crossing it are cut and slowed again and again, and it erases enemy projectiles. Block a corridor, split a crowd, or cover your retreat.", Daypowers::blRiftWall),
                ab("Infinite Cuts", 100, 90, 150, "Become a blur of cuts, teleporting between the enemies around you.", Daypowers::blCuts)));

        KITS.put(Power.GRAVITY, List.of(
                ab("Gravity Wave", 1, 8, 25, "Send a wave of crushing gravity in a wide cone ahead of you. Every enemy in it is hurled forward and up, bowls into the others for extra damage, cracks against walls, and slams down hard. Aim it at a crowd and watch them fly.", Daypowers::gvWave),
                ab("Repulse", 1, 8, 25, "Hurl everything around the point you look at AWAY from it, creatures, items and projectiles alike. It deals no damage, but enemies it moves become Weighed.", Daypowers::gvRepulse),
                ab("Infinity", 1, 0, 0, "Toggle your Infinity field: it stops projectiles and holds enemies away, draining energy while it is up.", Daypowers::gvInfinity),
                ab("Gravity Slam", 1, 8, 22, "Mark a spot; a heartbeat later gravity slams down there, crushing and pinning everything in it. Weighed enemies take extra. You can see it coming, and so can they.", Daypowers::gvSlam),
                ab("Gravity Anchor", 10, 10, 14, "Tether yourself to whatever you look at: a block, a ceiling, a mob. You are reeled in and then HOVER beside it. Sprint to glide and swing on the tether like a grapple, sneak to draw closer. A mob you anchor to is dragged towards you and crushed. Cast again to let go.", Daypowers::gvAnchor),
                ab("Gravity Repel", 10, 10, 14, "Plant a repulsion field on whatever you look at. You are held at a distance from it, floating on the force. Aim at the floor to rise and hover, at a wall to brace off it, at an enemy to hold it at arm's length and shove it away. Sprint to glide, sneak to sink closer. Cast again to let go.", Daypowers::gvRepel),
                ab("Gravity Grip", 35, 14, 30, "Seize the enemy you look at in a fist of gravity and hold it in front of you. Move your aim to carry it anywhere, sneak to bring it close. Cast again to hurl it; it smashes into whatever it hits, and whatever is in the way.", Daypowers::gvGrip),
                ab("Orbit", 50, 25, 60, "Wrap yourself in orbiting gravity orbs. They smash and fling away anything they touch and swat enemy projectiles out of the air: a moving fortress that rewards fighting up close.", Daypowers::gvOrbit),
                ab("Anti-Gravity Zone", 75, 35, 80, "Make an area weightless: enemies float helplessly and are chipped, then slam down hard.", Daypowers::gvZone),
                ab("Neutron Form", 100, 120, 180, "Become impossibly dense for a long time: you leap enormous heights, SNEAK in mid-air to dive like a meteor, and every landing sends out a shockwave that grows with the height you fell from. Weak creatures caught in a big landing are destroyed.", Daypowers::gvNeutron)));

        KITS.put(Power.LEECH, List.of(
                ab("Leech", 1, 12, 40, "Drain life from every enemy near you. The more enemies you drain at once, the stronger it gets.", Daypowers::lcPrimary),
                ab("Blood Tether", 10, 10, 30, "Bind the enemy you look at: it bleeds life to you and cannot flee far.", Daypowers::lcTether),
                ab("Sanguine Shell", 10, 22, 45, "Turn your own blood into a shell of absorption that hardens you. Enemies that press close feed it.", Daypowers::lcShell),
                ab("Bat Form", 25, 25, 45, "REQUIRES the Nightform skill. Dissolve into a swarm of bats and FLY. Enemies you pass through are bitten and you drink their life. Lasts far longer at night.", Daypowers::lcBat),
                ab("Frenzy", 25, 35, 80, "For a time, every blow you land heals you in full.", Daypowers::lcFrenzy),
                ab("Blood Mist", 40, 30, 60, "Exhale a crimson mist that follows you: enemies in it are blinded, slowed and forget you, while you heal, speed and fade from sight.", Daypowers::lcMist),
                ab("Parasite", 50, 30, 70, "Infect your enemies; they bleed life to you over time.", Daypowers::lcParasite),
                ab("Rupture", 60, 30, 60, "Every enemy you have recently wounded bursts: a share of their max health in damage, and you drink part of it.", Daypowers::lcRupture),
                ab("Blood Nova", 75, 30, 80, "Convert your protection into a burst of blood.", Daypowers::lcNova),
                ab("Feast of Souls", 100, 100, 170, "A channelled feast: it drags enemies in while draining them, and devours weak creatures at the end.", Daypowers::lcFeast)));

        KITS.put(Power.MARK, List.of(
                ab("Mark", 1, 8, 20, "Lock onto an enemy almost automatically: the one you look at, or the best one in front of you. A tracking shot hits it at once and it is marked, so every hit on it (yours and your allies') hurts far more.", Daypowers::mkPrimary),
                ab("Seeking Volley", 10, 10, 30, "Loose a volley of strikes that seek out your target, every marked enemy and the nearest foes, marking whatever they hit.", Daypowers::mkVolley),
                ab("Bear Trap", 10, 14, 26, "Lay an unseen trap where you look. The first enemy near it is rooted, weakened, marked and hurt.", Daypowers::mkTrap),
                ab("Hunter's Pounce", 25, 10, 22, "REQUIRES the Pounce skill. Leap across the map onto the enemy you look at and strike it. A marked prey takes 60% more, and a kill resets the Pounce.", Daypowers::mkPounce),
                ab("Hunter's Veil", 25, 18, 40, "Vanish: you turn invisible, hardy and quick, hunting mobs lose track of you, and every enemy around you is revealed.", Daypowers::mkVeil),
                ab("Long Shot", 40, 18, 34, "REQUIRES the Long Shot skill. A single shot of extreme range: the farther the target, the harder it hits. Marked prey takes more, and a kill refunds most of the cooldown.", Daypowers::mkLongShot),
                ab("Execution", 50, 25, 45, "Finish a marked or wounded target on the spot. Use it on an unmarked healthy enemy and it marks them instead, for free.", Daypowers::mkExecution),
                ab("Bounty", 60, 35, 65, "Put a bounty on the toughest enemy near you: everything you do to it hurts far more for a while, and collecting it heals you and speeds your cooldowns.", Daypowers::mkBounty),
                ab("Dragnet", 75, 30, 60, "Cast a net over many enemies at once: they are marked, struck and slowed.", Daypowers::mkMass),
                ab("Judgement", 100, 100, 160, "Every marked enemy is judged, and sentenced.", Daypowers::mkJudgement)));

        KITS.put(Power.SURGE, List.of(
                ab("Surge", 1, 28, 40, "Overdrive: a shockwave, big buffs, and lightning that smites the nearest foe. Kills extend it and strengthen you. Cast it AGAIN while it runs to stack it: stronger buffs, shockwave and lightning, a new glow colour. Stacking adds NO time and gets much harder with every stack: you need a growing number of kills since the last stack (a boss kill counts for a whole crowd) and a pause between stacks. Stacks fade fast if you stop killing.", Daypowers::sgPrimary),
                ab("Thunder Dash", 10, 8, 25, "Dash forward in a streak of lightning, stunning what you pass. During Surge it hits harder and extends the Surge.", Daypowers::sgDash),
                ab("Arc Flash", 10, 10, 22, "A blinding cone of lightning: everything in front is shocked, blinded and slowed.", Daypowers::sgArc),
                ab("Chain Lightning", 25, 12, 35, "A bolt that leaps from enemy to enemy. During Surge it leaps further and hits harder.", Daypowers::sgChain),
                ab("Capacitor", 25, 25, 55, "Become a capacitor: damage you take is halved and stored, then released as a thunderous burst around you.", Daypowers::sgCapacitor),
                ab("Ball Lightning", 40, 18, 40, "Release a slow orb of lightning along your aim. When it stops it hangs in the air, snapping at the nearest enemies, then bursts.", Daypowers::sgBall),
                ab("Storm Call", 50, 35, 80, "Call a lightning storm down on an area. It hits harder during Surge.", Daypowers::sgStorm),
                ab("Thunder Leap", 60, 18, 40, "REQUIRES the Leap skill. Vault high into the sky on a bolt of lightning and come down in a shockwave. Sneak in mid-air to dive.", Daypowers::sgLeap),
                ab("Static Overload", 75, 40, 90, "Charge up, then discharge a wave of lightning. During Surge it charges twice as fast, hits harder and extends the Surge.", Daypowers::sgOverload),
                ab("Thunder God", 100, 120, 180, "Become a storm: you strike down enemies constantly, then discharge.", Daypowers::sgGod)));
    }

    // ------------------------------------------------------------- skill tree

    private static final String[] NODES = {"potency", "haste", "pierce", "ward", "vitality", "recovery", "reach", "duration", "culling", "vampirism", "command", "echo", "exposure", "overcharge", "weight", "volatile", "blastpower", "blastrange", "nuke", "barrage", "cinder", "pack", "sniper", "unbroken", "hold", "sharpen", "warden", "fan", "shockwave", "sanctuary", "impact", "charges", "blue", "red", "slam", "plague", "spread", "tempest", "conductor", "step", "momentum", "tornado", "snap", "shrine", "replay", "checkpoint", "tempo", "haven", "interrupt", "loopback", "nightform", "wings", "pounce", "adapt", "brand", "ram", "encore", "flash", "foresight", "portals", "banish", "longshot", "leap"};
    private static final int[] NODE_MAX = {5, 5, 3, 5, 5, 3, 5, 5, 3, 5, 5, 5, 5, 5, 5, 1, 5, 5, 5, 5, 5, 5, 5, 3, 3, 5, 5, 5, 5, 5, 5, 3, 5, 5, 5, 5, 3, 5, 5, 5, 5, 5, 5, 5, 5, 5, 5, 5, 5, 5, 5, 5, 5, 5, 5, 5, 5, 5, 5, 5, 5, 5, 5};
    private static final String[] NODE_DESC = {
            "OFFENSE - Potency: +5% power damage per level.",
            "OFFENSE - Haste: -5% ability cooldowns per level.",
            "OFFENSE - Piercing: your power damage ignores 10% of armor per level.",
            "DEFENSE - Ward: -6% damage taken from other powers per level.",
            "DEFENSE - Vitality: +4 max health per level.",
            "DEFENSE - Recovery: regeneration that grows with level.",
            "AREA - Reach: your area abilities reach 8% further per level.",
            "UTILITY - Endurance: your timed abilities last 10% longer per level.",
            "AREA KILL - Culling: area-kill abilities destroy tougher creatures (+20% health limit per level).",
            "SUSTAIN - Bloodthirst: heal 3% of the power damage you deal per level.",
            "SUMMONER - Command: your summons are stronger and tougher.",
            "TIME - Echo: Stasis damage and stored echo damage +15% per level.",
            "MARK - Exposure: marked enemies take +15% more bonus damage per level.",
            "SURGE - Overcharge: kills extend Surge 6% longer per level.",
            "GRAVITY - Weight: Weighed enemies take +6% more damage per level.",
            "BUILD - Volatile: enemies you (or your allies) kill EXPLODE. A blast that kills more enemies sets off more explosions, each stronger than the last. (Mark: only marked enemies explode, but bigger.)",
            "BUILD - Blast Power: your explosions deal +25% damage per level.",
            "BUILD - Blast Range: your explosions are 20% wider per level.",
            "FIREBALL BUILD - Nuke: Fireball blast +30% radius and +25% damage per level, cooldown +12% per level. From level 3 the blast destroys every ordinary creature in it.",
            "FIREBALL BUILD - Barrage: +2 extra small fireballs per level and -15% Fireball cooldown per level. Spam them.",
            "FIREBALL BUILD - Cinder: burning enemies take +6% more damage from you per level and burn longer.",
            "SUMMONER BUILD - Pack: Summon Johnny also calls +1 fast vindicator per level.",
            "BUILD - Sniper: your sure-hit shots (Mark's tracking shot and volleys, Sharpshooter) hit 25% harder per level; Mark reaches 15% further.",
            "TIME BUILD - Unbroken: Time Stop survives +2 extra strikes per level before it ends.",
            "TIME BUILD - Hold: Stasis grips +1 extra enemy per level.",
            "DOMAIN BUILD - Sharpen: domain slashes deal +15% damage per level.",
            "DOMAIN BUILD - Warden: a little extra Strength and regeneration inside your domain every few levels.",
            "DOMAIN BUILD - Fan: Dismantle fires +1 slash and +12% damage per level.",
            "REWIND BUILD - Shockwave: Rewind's shockwave is 10% wider and 20% stronger per level.",
            "REWIND BUILD - Sanctuary: Rewind and Anchor heal you an extra 8% max health per level.",
            "BLINK BUILD - Impact: running into enemies hurts them (speed matters, and blinks hit hard). Contact damage grows per level.",
            "BLINK BUILD - Charges: +1 blink charge per level.",
            "GRAVITY BUILD - Wave: Gravity Wave hits 20% harder per level.",
            "GRAVITY BUILD - Blast: Repulse detonates for damage and flings enemies away harder (+25%/level).",
            "GRAVITY BUILD - Slam: Gravity Slam is 10% wider and 15% stronger per level.",
            "LEECH BUILD - Plague: Leech's drain leaves a lingering bleed on every drained enemy that keeps healing you.",
            "MARK BUILD - Spread: marking an enemy also marks up to 2 more nearby enemies per level.",
            "SURGE BUILD - Tempest: automatic lightning hits 20% harder and strikes 8% more often per level.",
            "SURGE BUILD - Conductor: while Surging, your melee hits chain lightning through nearby enemies (+1 jump per level).",
            "GRAVITY BUILD - Step: Gravity Anchor and Gravity Repel pull and push 8% harder, last 10% longer and hit 15% harder per level.",
            "SURGE BUILD - Momentum: Surge stacks fade 12% slower and kills refund 10% more cooldown per level, which is what makes big stacks possible.",
            "FIREBALL BUILD - Tornado: Fire Tornado is 15% wider and hits 12% harder per level.",
            "TIME BUILD - Snap: Snapback hits 15% harder per level.",
            "DOMAIN BUILD - Shrine: Domain Expansion hits 15% harder per level. At level 3 it becomes the MALEVOLENT DOMAIN: wider, longer, slashes faster, and it ends with a finishing cut. A single domain can only ever take a limited share of a boss's health.",
            "REWIND BUILD - Replay: Replay returns 15% more of the recorded damage per level. At level 3 it echoes a second time.",
            "REWIND BUILD - Checkpoint: a planted Anchor saves you once from a killing blow (within 45s): you return to it with 30% health +10% per level. At level 3 it also shockwaves.",
            "REWIND BUILD - Tempo: Rewind and Anchor refund 6% of your other cooldowns per level.",
            "REWIND BUILD - Haven: Temporal Haven is 10% wider and heals 8% more per level. At level 3 it also cleanses you and your allies every second.",
            "REWIND BUILD - Interrupt: Undo hits 15% harder per level. At level 3 an undone attack leaves the foe staggered for longer.",
            "REWIND BUILD - Loopback: Time Loop returns 15% more damage and heals 8% more per level.",
            "LEECH SKILL - Nightform: UNLOCKS Bat Form (fly, bite, drink life). Each level: +12% flight time and 15% harder bites. At night the form lasts 80% longer.",
            "FIREBALL SKILL - Wings: UNLOCKS Phoenix Wings (flaming flight). Each level: +12% flight time and 15% harder scorching.",
            "MARK SKILL - Pounce: UNLOCKS Hunter's Pounce (a leap onto your prey). Each level: +15% damage. A kill resets it.",
            "UTILITY - Adaptation: your power shrugs off bad ground. Each level removes 20% of any environment penalty (level 5 removes it entirely). Bonuses are unaffected.",
            "FIREBALL SKILL - Brand: UNLOCKS Cinder Brand. Each level: the brand lasts 10% longer and amplifies your damage 5% more.",
            "JOHNNY SKILL - Ram: UNLOCKS Ravager Charge. Each 2 levels: the Ravager hits harder.",
            "TIME STOP SKILL - Encore: UNLOCKS Encore, which repeats your last ability for free.",
            "DOMAIN SKILL - Flash: UNLOCKS Black Flash. Each level: +5% flash chance and bigger flashes.",
            "REWIND SKILL - Foresight: UNLOCKS Foresight. Each 2 levels: one more blow is foreseen.",
            "BLINK SKILL - Portals: UNLOCKS Rift Gate (and longer gates each level).",
            "BLINK SKILL - Banish: UNLOCKS Banish. Each level: the exile lasts 10% longer and the crash lands 12% harder.",
            "MARK SKILL - Long Shot: UNLOCKS Long Shot. Each level: +15% damage.",
            "SURGE SKILL - Leap: UNLOCKS Thunder Leap. Each level: +15% shockwave damage."};

    /** Each power has its own skill tree: the building blocks that matter to it. */
    private static final EnumMap<Power, List<String>> TREES = new EnumMap<>(Power.class);

    static {
        TREES.put(Power.FIREBALL, List.of("potency", "haste", "pierce", "ward", "vitality", "reach", "culling", "nuke", "barrage", "cinder", "tornado", "wings", "brand", "adapt"));
        TREES.put(Power.JOHNNY, List.of("potency", "haste", "ward", "vitality", "recovery", "duration", "command", "pack", "sniper", "ram", "adapt"));
        TREES.put(Power.TIMESTOP, List.of("potency", "haste", "pierce", "ward", "vitality", "reach", "duration", "echo", "unbroken", "hold", "snap", "encore", "adapt"));
        TREES.put(Power.DOMAIN, List.of("potency", "haste", "pierce", "ward", "vitality", "reach", "duration", "culling", "sharpen", "warden", "fan", "shrine", "flash", "adapt"));
        TREES.put(Power.REWIND, List.of("potency", "haste", "pierce", "ward", "vitality", "recovery", "reach", "duration", "culling", "shockwave", "sanctuary", "replay", "checkpoint", "tempo", "haven", "interrupt", "loopback", "foresight", "adapt"));
        TREES.put(Power.BLINK, List.of("potency", "haste", "pierce", "ward", "vitality", "recovery", "vampirism", "impact", "charges", "portals", "banish", "adapt"));
        TREES.put(Power.GRAVITY, List.of("potency", "haste", "ward", "vitality", "reach", "duration", "culling", "weight", "blue", "red", "slam", "step", "adapt"));
        TREES.put(Power.LEECH, List.of("potency", "haste", "pierce", "ward", "vitality", "vampirism", "reach", "culling", "plague", "nightform", "adapt"));
        TREES.put(Power.MARK, List.of("potency", "haste", "pierce", "ward", "vitality", "reach", "duration", "exposure", "sniper", "spread", "volatile", "blastpower", "blastrange", "pounce", "longshot", "adapt"));
        TREES.put(Power.SURGE, List.of("potency", "haste", "ward", "vitality", "reach", "culling", "vampirism", "overcharge", "tempest", "conductor", "momentum", "leap", "adapt"));
    }

    private static List<String> treeOf(Power pw) {
        List<String> l = pw == null ? null : TREES.get(pw);
        return l != null ? l : List.of("potency", "haste", "pierce", "ward", "vitality", "recovery");
    }

    // ------------------------------------------------------------------- state

    private static long TICK = 0;
    /** 0 = automatic (world time). 1..100 = forced by /power day. */
    private static int DAY_OVERRIDE = 0;
    /** True while a power is dealing damage so hit-triggered passives do not recurse. */
    private static boolean POWER_DMG = false;

    private static final Map<UUID, long[]> READY = new HashMap<>();
    private static final Map<UUID, Integer> SELECTED = new HashMap<>();
    private static final Map<UUID, Integer> UNLOCK_SEEN = new HashMap<>();
    private static final Map<UUID, Long> ALERT_AT = new HashMap<>();
    private static final List<Active> ACTIVES = new ArrayList<>();

    private static final Map<UUID, UUID> OWNER_TO_JOHNNY = new HashMap<>();
    private static final Map<UUID, UUID> ALLY_TO_OWNER = new HashMap<>();
    private static final Map<UUID, String> ALLY_ROLE = new HashMap<>();
    private static final Set<UUID> ALLY_CHARMED = new HashSet<>();
    private static final Map<UUID, Long> ALLY_EXPIRE = new HashMap<>();
    private static final Map<UUID, Long> ALLY_DASH = new HashMap<>();
    private static final Set<UUID> JOHNNY_WANTED = new HashSet<>();
    private static final Map<UUID, Long> JOHNNY_RESPAWN = new HashMap<>();

    private static final Map<UUID, Map<UUID, Long>> MARKS = new HashMap<>();
    private static final Set<UUID> FROZEN_GLOBAL = new HashSet<>();
    private static final Set<UUID> TS_OWNERS = new HashSet<>();
    private static final Set<UUID> TS_ONEHIT = new HashSet<>();
    private static final Map<UUID, Float> STORED = new HashMap<>();
    private static final List<Fb> FIREBALLS = new ArrayList<>();

    private static final Map<UUID, Long> LIFESTEAL_UNTIL = new HashMap<>();
    private static final Map<UUID, Long> PHOENIX_UNTIL = new HashMap<>();
    private static final Map<UUID, Float> LOOP_STORED = new HashMap<>();
    private static final Map<UUID, Long> SECOND_CHANCE = new HashMap<>();
    private static final Map<UUID, Anchor> ANCHORS = new HashMap<>();
    private static final Map<UUID, Deque<Snap>> HISTORY = new HashMap<>();
    private static final Map<UUID, Float> REVIVE_HEALTH = new HashMap<>();

    private static final Set<UUID> INF_ON = new HashSet<>();
    private static final Map<UUID, Double> INF_ENERGY = new HashMap<>();
    private static final Map<UUID, Long> INF_LOCK = new HashMap<>();
    private static final Map<UUID, Long> AEGIS_UNTIL = new HashMap<>();
    private static final Map<UUID, Long> AEGIS_READY = new HashMap<>();

    private static final Map<UUID, BossInfo> BOSSES = new HashMap<>();
    private static final Map<UUID, Long> BOSS_GAP = new HashMap<>();
    private static final List<MobEntity> PENDING = new ArrayList<>();

    private static final List<RegistryEntry<StatusEffect>> NEGATIVES = List.of(
            StatusEffects.POISON, StatusEffects.WITHER, StatusEffects.SLOWNESS, StatusEffects.WEAKNESS,
            StatusEffects.BLINDNESS, StatusEffects.DARKNESS, StatusEffects.NAUSEA);

    // -------------------------------------------------------------------- init

    @Override
    public void onInitialize() {
        CommandRegistrationCallback.EVENT.register((dispatcher, registryAccess, environment) ->
                registerCommands(dispatcher));

        ServerPlayConnectionEvents.JOIN.register((handler, sender, server) -> {
            ServerPlayerEntity p = handler.getPlayer();
            Power existing = getPower(p);
            if (existing == null) {
                Power pw = Power.values()[ThreadLocalRandom.current().nextInt(Power.values().length)];
                changePower(server, p, pw, false);
            } else {
                UNLOCK_SEEN.put(p.getUuid(), unlockedCount(existing, scaleFor(p)));
                p.sendMessage(Text.literal("Your power: ").formatted(Formatting.YELLOW)
                        .append(Text.literal(existing.display).formatted(Formatting.GOLD, Formatting.BOLD))
                        .append(Text.literal("  (/power guide, /power skills)").formatted(Formatting.GRAY)), false);
            }
        });
        ServerPlayConnectionEvents.DISCONNECT.register((handler, server) -> {
            UUID id = handler.getPlayer().getUuid();
            dismissAll(server, id);
            cancelActives(id, null);
            INF_ON.remove(id);
            ServerPlayerEntity leaving = handler.getPlayer();
            if (leaving.getEntityWorld() instanceof ServerWorld lw) pocketRelease(leaving, lw);
        });

        UseItemCallback.EVENT.register((player, world, hand) -> tryTrigger(player, world, hand));
        UseBlockCallback.EVENT.register((player, world, hand, hit) -> tryTrigger(player, world, hand));
        UseEntityCallback.EVENT.register((player, world, hand, entity, hit) -> axoPet(player, world, hand, entity));
        UseEntityCallback.EVENT.register((player, world, hand, entity, hit) -> tryTrigger(player, world, hand));
        ServerPlayerEvents.AFTER_RESPAWN.register((oldP, newP, alive) -> {
            if (!alive) sendTip(newP);
        });

        ServerLivingEntityEvents.ALLOW_DAMAGE.register((victim, source, amount) -> {
            if (!(victim.getEntityWorld() instanceof ServerWorld sw)) return true;
            if (victim instanceof ServerPlayerEntity fp && amount > 0 && !source.isIn(DamageTypeTags.BYPASSES_INVULNERABILITY)) {
                int[] fc = FORESIGHT.get(fp.getUuid());
                if (fc != null && fc[0] > 0) {
                    fc[0]--;
                    particles(sw, ParticleTypes.ENCHANT, mid(fp), 25, 0.6, 0.3);
                    sound(sw, pos(fp), SoundEvents.BLOCK_AMETHYST_BLOCK_CHIME, 1.2f, 1.5f);
                    bar(fp, "Foreseen! " + fc[0] + " left.", Formatting.LIGHT_PURPLE);
                    return false;
                }
            }
            if (BOSSES.containsKey(victim.getUuid()) && ("inWall".equals(source.getName()) || "drown".equals(source.getName()))) return false;
            if (victim.getCommandTags().contains(FINAL_TAG) && !finalDamageAllowed(sw, victim, source, amount)) return false;
            if (!POWER_DMG && victim instanceof ServerPlayerEntity && source.getAttacker() instanceof LivingEntity bossAtk
                    && BOSSES.containsKey(bossAtk.getUuid())) {
                double capped = bossCap(bossAtk, victim, amount);
                if (capped < amount - 0.01) {
                    if (capped > 0) rawHurt(sw, bossAtk, victim, capped);
                    return false;
                }
            }
            Entity atk0 = source.getAttacker();
            if (atk0 != null && ALLY_TO_OWNER.containsKey(victim.getUuid())) {
                // summons never hurt each other (or their owner's summons); only boss minions vs player summons fight
                if (allyFriendly(atk0.getUuid(), victim.getUuid())) return false;
                if (atk0.getUuid().equals(ALLY_TO_OWNER.get(victim.getUuid()))) return false;
            }
            Entity attacker = source.getAttacker();
            if (attacker != null) {
                UUID ownerId = ALLY_TO_OWNER.get(attacker.getUuid());
                if (ownerId != null) {
                    Entity oe = findEntity(sw.getServer(), ownerId);
                    if (!(oe instanceof LivingEntity owner) || !validAllyTarget(owner, victim)) return false;
                }
            }
            if (victim instanceof ServerPlayerEntity vp) {
                Power pw = getPower(vp);
                if (pw == Power.GRAVITY) {
                    if (source.isIn(DamageTypeTags.IS_FALL)) return false;
                    if (INF_ON.contains(vp.getUuid()) && source.isIn(DamageTypeTags.IS_PROJECTILE)) {
                        infDrain(vp.getUuid(), 6.0);
                        particles(sw, ParticleTypes.END_ROD, pos(vp).add(0, 1, 0), 8, 0.5, 0.05);
                        return false;
                    }
                }
                if (pw == Power.BLINK && !source.isIn(DamageTypeTags.BYPASSES_INVULNERABILITY)) {
                    double chance = lerp(0.12, 0.40, scale(sw.getServer()).p);
                    if (ThreadLocalRandom.current().nextDouble() < chance) {
                        particles(sw, ParticleTypes.PORTAL, pos(vp).add(0, 1, 0), 20, 0.4, 0.2);
                        sound(sw, pos(vp), SoundEvents.ENTITY_ENDERMAN_TELEPORT, 0.6f, 1.6f);
                        return false;
                    }
                }
            }
            return true;
        });

        ServerLivingEntityEvents.AFTER_DAMAGE.register((victim, source, base, taken, blocked) ->
                onHit(victim, source, base, taken, blocked));

        ServerLivingEntityEvents.ALLOW_DEATH.register((entity, source, amount) -> {
            if (!(entity instanceof ServerPlayerEntity sp)) return true;
            if (!(sp.getEntityWorld() instanceof ServerWorld w)) return true;
            if (source.isIn(DamageTypeTags.BYPASSES_INVULNERABILITY)) return true;
            UUID id = sp.getUuid();
            Power pw = getPower(sp);
            if (pw == Power.FIREBALL && PHOENIX_UNTIL.getOrDefault(id, 0L) > TICK) {
                phoenixRevive(sp, w);
                return false;
            }
            if (pw == Power.REWIND && checkpointSave(sp, w)) {
                return false;
            }
            if (pw == Power.REWIND && SECOND_CHANCE.getOrDefault(id, 0L) <= TICK) {
                secondChance(sp, w);
                return false;
            }
            return true;
        });

        ServerLivingEntityEvents.AFTER_DEATH.register((entity, source) -> {
            if (entity instanceof ServerPlayerEntity sp) {
                ServerWorld sw = (ServerWorld) sp.getEntityWorld();
                dismissAll(sw.getServer(), sp.getUuid());
                cancelActives(sp.getUuid(), null);
                INF_ON.remove(sp.getUuid());
                pocketRelease(sp, sw);
                sweepBossBars(sw.getServer());
            }
            if (BOSSES.containsKey(entity.getUuid()) && entity.getEntityWorld() instanceof ServerWorld bw) {
                onBossDeath(bw, entity, source);
            }
            if (entity.getEntityWorld() instanceof ServerWorld vw) {
                onVolatileDeath(vw, entity, source);
                trialKill(entity, source, vw.getServer());
            }
        });

        ServerEntityEvents.ENTITY_LOAD.register((entity, world) -> {
            if (!(entity instanceof MobEntity m)) return;
            if (m instanceof VexEntity vx) adoptVex(vx);
            Set<String> tags = entity.getCommandTags();
            if (tags.contains(BOSS_TAG) || tags.contains(FINAL_TAG)) m.setPersistent(); // bosses never despawn, however far away
            if (tags.contains(ALLY_TAG) && !ALLY_TO_OWNER.containsKey(entity.getUuid())) {
                entity.discard();
                return;
            }
            if (tags.contains(BOSS_TAG)) {
                restoreBoss(m, world);
                return;
            }
            if (entity.age < 2 && PENDING.size() < 64) PENDING.add(m);
        });

        PlayerBlockBreakEvents.AFTER.register((world, player, pos, state, be) -> {
            if (player instanceof ServerPlayerEntity sp && isOreState(state)) trialProgress(sp, 3, 1);
        });

        ServerTickEvents.END_SERVER_TICK.register(server -> {
            TICK++;
            guard("revive", () -> applyRevives(server));
            guard("actives", () -> tickActives(server));
            guard("gestures", () -> tickGestures(server));
            if (TICK % 10 == 0) guard("pocket", () -> tickPocket(server));
            if (TICK % 10 == 5) guard("barsweep", () -> sweepBossBars(server));
            guard("fireballs", () -> tickFireballs(server));
            guard("booms", () -> tickBooms());
            guard("bossgrace", () -> tickBossGrace(server));
            if (TICK % 2 == 0) guard("projectiles", () -> tickProjectiles(server));
            if (TICK % 2 == 0) guard("infinity", () -> tickInfinity(server));
            guard("allysan", () -> sanitizeAllies(server));
            if (TICK % 5 == 0) guard("allies", () -> tickAllies(server));
            if (TICK % 5 == 0) guard("hud", () -> tickHud(server));
            if (TICK % 5 == 0) guard("qol", () -> tickQol(server));
            if (TICK % 5 == 0) guard("pending", () -> processPending(server));
            if (TICK % 10 == 0) guard("history", () -> tickHistory(server));
            if (TICK % 10 == 0) guard("bosses", () -> tickBosses(server));
            if (TICK % 10 == 0) guard("final", () -> tickFinal(server));
            guard("castle", () -> tickCastle(server));
            if (TICK % 100 == 0) guard("scancastles", () -> scanCastles(server));
            if (TICK % 20 == 0) guard("grace", () -> tickGrace(server));
            if (TICK % 20 == 0) guard("passives", () -> tickPassives(server));
            if (TICK % 40 == 0) guard("unlocks", () -> tickUnlocks(server));
            if (TICK % 20 == 0) guard("trials", () -> tickTrials(server));
            if (TICK % 2 == 0) guard("deathfx", () -> tickDeathFx(server));
        });

        ServerLifecycleEvents.SERVER_STARTED.register(server -> DAY_OVERRIDE = 0);

        ServerLifecycleEvents.SERVER_STOPPING.register(server -> {
            DAY_OVERRIDE = 0;
            for (Active a : new ArrayList<>(ACTIVES)) {
                try {
                    a.end.run();
                } catch (Exception ex) {
                    LOGGER.error("Cleanup error", ex);
                }
            }
            ACTIVES.clear();
            for (UUID id : new ArrayList<>(ALLY_TO_OWNER.keySet())) removeAlly(server, id);
            FROZEN_GLOBAL.clear();
            BOOMS.clear();
            finalStop();
            TS_OWNERS.clear();
            TS_ONEHIT.clear();
            STORED.clear();
            FIREBALLS.clear();
            MARKS.clear();
            READY.clear();
            INF_ON.clear();
            PENDING.clear();
        });

        LOGGER.info("Day100Powers loaded.");
    }

    private static void guard(String name, Runnable r) {
        try {
            r.run();
        } catch (Exception ex) {
            LOGGER.error("Day100Powers error in {}", name, ex);
        }
    }

    // ---------------------------------------------------------------- commands

    private static void registerCommands(CommandDispatcher<ServerCommandSource> dispatcher) {
        Predicate<ServerCommandSource> isOp =
                CommandManager.requirePermissionLevel(CommandManager.GAMEMASTERS_CHECK);

        LiteralArgumentBuilder<ServerCommandSource> root = CommandManager.literal("power");

        root.executes(ctx -> menuCommand(ctx.getSource()));
        root.then(CommandManager.literal("menu").executes(ctx -> menuCommand(ctx.getSource())));
        root.then(CommandManager.literal("trial").executes(ctx -> trialCommand(ctx.getSource())));
        root.then(CommandManager.literal("env").executes(ctx -> envCommand(ctx.getSource())));
        root.then(CommandManager.literal("info").executes(ctx -> info(ctx.getSource())));
        root.then(CommandManager.literal("guide").executes(ctx -> guide(ctx.getSource())));
        root.then(CommandManager.literal("skills").executes(ctx -> skillsMenu(ctx.getSource())));
        root.then(CommandManager.literal("abilities").executes(ctx -> abilitiesCommand(ctx.getSource())));
        root.then(CommandManager.literal("stats").executes(ctx -> statsCommand(ctx.getSource())));

        var skillArg = CommandManager.argument("node", StringArgumentType.word())
                .suggests((ctx, builder) -> CommandSource.suggestMatching(Arrays.asList(NODES), builder))
                .executes(ctx -> skillCommand(ctx.getSource(), StringArgumentType.getString(ctx, "node")))
                .then(CommandManager.argument("levels", IntegerArgumentType.integer(1, 50))
                        .executes(ctx -> skillBuy(ctx.getSource(), StringArgumentType.getString(ctx, "node"), IntegerArgumentType.getInteger(ctx, "levels"))));
        root.then(CommandManager.literal("skill").then(skillArg));

        var targetArg = CommandManager.argument("mode", StringArgumentType.word())
                .suggests((ctx, builder) -> CommandSource.suggestMatching(List.of("all", "mobs", "players"), builder))
                .executes(ctx -> targetCommand(ctx.getSource(), StringArgumentType.getString(ctx, "mode")));
        root.then(CommandManager.literal("target").then(targetArg));

        List<String> chooseOptions = new ArrayList<>(powerIds());
        chooseOptions.add("random");
        var chooseArg = CommandManager.argument("power", StringArgumentType.word())
                .suggests((ctx, builder) -> CommandSource.suggestMatching(chooseOptions, builder))
                .executes(ctx -> chooseCommand(ctx.getSource(), StringArgumentType.getString(ctx, "power")));
        root.then(CommandManager.literal("choose").then(chooseArg));

        var powerArg = CommandManager.argument("power", StringArgumentType.word())
                .suggests((ctx, builder) -> CommandSource.suggestMatching(powerIds(), builder))
                .executes(ctx -> set(ctx.getSource(),
                        EntityArgumentType.getPlayer(ctx, "player"),
                        StringArgumentType.getString(ctx, "power")));
        var playerArg = CommandManager.argument("player", EntityArgumentType.player()).then(powerArg);
        root.then(CommandManager.literal("set").requires(isOp).then(playerArg));

        var dayNumber = CommandManager.argument("day", IntegerArgumentType.integer(1, 100))
                .executes(ctx -> daySet(ctx.getSource(), IntegerArgumentType.getInteger(ctx, "day")));
        var dayAuto = CommandManager.literal("auto").executes(ctx -> dayAuto(ctx.getSource()));
        root.then(CommandManager.literal("day").requires(isOp).then(dayNumber).then(dayAuto));

        root.then(CommandManager.literal("testkit").requires(isOp).executes(ctx -> testKit(ctx.getSource())));
        root.then(CommandManager.literal("recolor").requires(isOp).executes(ctx -> {
            int n = 0;
            for (UUID fid : new ArrayList<>(FINALS.keySet())) {
                Entity fe = findEntity(ctx.getSource().getServer(), fid);
                if (fe != null && blueify(ctx.getSource().getServer(), fe)) n++;
            }
            final int done = n;
            ctx.getSource().sendFeedback(() -> Text.literal("Recolored the final boss (" + done + " command(s) succeeded). If it is still not blue, paste the 'Command failed' log line."), false);
            return 1;
        }));

        var bossDay = CommandManager.argument("bossday", IntegerArgumentType.integer(1, 100))
                .executes(ctx -> bossSpawn(ctx.getSource(), StringArgumentType.getString(ctx, "bosspower"),
                        IntegerArgumentType.getInteger(ctx, "bossday")));
        var bossPower = CommandManager.argument("bosspower", StringArgumentType.word())
                .suggests((ctx, builder) -> CommandSource.suggestMatching(powerIds(), builder))
                .executes(ctx -> bossSpawn(ctx.getSource(), StringArgumentType.getString(ctx, "bosspower"), 0))
                .then(bossDay);
        var bossSpawnNode = CommandManager.literal("spawn").then(bossPower);
        var bossClear = CommandManager.literal("clear").executes(ctx -> bossClear(ctx.getSource()));
        root.then(CommandManager.literal("boss").requires(isOp).then(bossSpawnNode).then(bossClear));

        root.then(CommandManager.literal("build").then(CommandManager.argument("name", StringArgumentType.word())
                .suggests((ctx, builder) -> CommandSource.suggestMatching(buildIds(ctx.getSource()), builder))
                .executes(ctx -> buildCommand(ctx.getSource(), StringArgumentType.getString(ctx, "name")))));
        root.then(CommandManager.literal("points").requires(isOp).then(CommandManager.literal("add")
                .then(CommandManager.argument("n", IntegerArgumentType.integer(-1000, 1000))
                        .executes(ctx -> pointsAdd(ctx.getSource(), IntegerArgumentType.getInteger(ctx, "n"))))));
        root.then(CommandManager.literal("castlespawn").executes(ctx -> castleSpawn(ctx.getSource())));
        root.then(CommandManager.literal("select").then(CommandManager.argument("ability", StringArgumentType.greedyString())
                .suggests((ctx, builder) -> CommandSource.suggestMatching(abilityNames(ctx.getSource()), builder))
                .executes(ctx -> selectCommand(ctx.getSource(), StringArgumentType.getString(ctx, "ability")))));
        root.then(CommandManager.literal("quick")
                .executes(ctx -> quickCommand(ctx.getSource(), "", ""))
                .then(CommandManager.literal("reset").executes(ctx -> quickCommand(ctx.getSource(), "reset", "")))
                .then(CommandManager.literal("toggle").then(CommandManager.argument("ability", StringArgumentType.greedyString())
                        .suggests((ctx, builder) -> CommandSource.suggestMatching(abilityNames(ctx.getSource()), builder))
                        .executes(ctx -> quickCommand(ctx.getSource(), "toggle", StringArgumentType.getString(ctx, "ability"))))));
        root.then(CommandManager.literal("numbers").executes(ctx -> {
            ServerPlayerEntity np = ctx.getSource().getPlayerOrThrow();
            Power npw = getPower(np);
            if (npw == null) return 0;
            sendAbilityNumbers(np, npw);
            return 1;
        }));
        root.then(CommandManager.literal("maxskills").requires(isOp).executes(ctx -> maxSkillsCommand(ctx.getSource())));
        root.then(CommandManager.literal("mode").executes(ctx -> gesturesCommand(ctx.getSource())));
        root.then(CommandManager.literal("gestures").executes(ctx -> gesturesCommand(ctx.getSource())));
        root.then(CommandManager.literal("combo").executes(ctx -> {
            toggleCombo(ctx.getSource().getPlayerOrThrow());
            return 1;
        }));
        root.then(CommandManager.literal("cooldowns").executes(ctx -> cooldownsCommand(ctx.getSource())));
        root.then(CommandManager.literal("item").executes(ctx -> itemCommand(ctx.getSource())));
        root.then(CommandManager.literal("tip").executes(ctx -> {
            sendTip(ctx.getSource().getPlayerOrThrow());
            return 1;
        }));
        root.then(CommandManager.literal("respec").requires(isOp).executes(ctx -> respec(ctx.getSource())));
        root.then(CommandManager.literal("final").requires(isOp).executes(ctx -> finalSpawnCmd(ctx.getSource())));
        root.then(CommandManager.literal("castle")
                .then(CommandManager.literal("spawn").executes(ctx -> castleSpawn(ctx.getSource())))
                .then(CommandManager.literal("locate").requires(isOp).executes(ctx -> castleLocate(ctx.getSource())))
                .then(CommandManager.literal("where").requires(isOp).executes(ctx -> castleWhere(ctx.getSource())))
                .then(CommandManager.literal("here").requires(isOp).executes(ctx -> castleHere(ctx.getSource()))));

        dispatcher.register(root);
    }

    private static int info(ServerCommandSource src) throws CommandSyntaxException {
        ServerPlayerEntity p = src.getPlayerOrThrow();
        Power pw = getPower(p);
        if (pw == null) {
            src.sendFeedback(() -> Text.literal("You have no power yet."), false);
            return 0;
        }
        Scale s = scaleSrc(src);
        List<Ability> list = unlocked(pw, s);
        int sel = Math.min(SELECTED.getOrDefault(p.getUuid(), 0), list.size() - 1);
        String abilityName = list.get(sel).name();
        String dayText = s.day + " / 100" + (DAY_OVERRIDE > 0 ? " (debug override)" : "") + (src.getEntity() instanceof ServerPlayerEntity ip ? bonusNote(ip) : "");
        String scaleText = String.format(Locale.ROOT, "%.1f%%", s.p * 100.0);
        String targetText = targetMode(p);
        boolean alt = altMode(p);
        String pts = skillPointsLeft(p, s) + " skill point(s) free";
        String nextText = nextUnlock(pw, s);
        src.sendFeedback(() -> Text.literal("Power: ").formatted(Formatting.YELLOW)
                .append(Text.literal(pw.display).formatted(Formatting.GOLD, Formatting.BOLD)), false);
        String flavor = FLAVOR.get(pw);
        if (flavor != null) src.sendFeedback(() -> Text.literal(flavor).formatted(Formatting.ITALIC, Formatting.DARK_GRAY), false);
        src.sendFeedback(() -> Text.literal("Trigger item: ").formatted(Formatting.YELLOW)
                .append(pw.item.getName().copy().formatted(Formatting.AQUA)), false);
        src.sendFeedback(() -> Text.literal("Selected ability: ").formatted(Formatting.YELLOW)
                .append(Text.literal(abilityName).formatted(Formatting.WHITE)), false);
        src.sendFeedback(() -> Text.literal("World day: ").formatted(Formatting.YELLOW)
                .append(Text.literal(dayText).formatted(Formatting.WHITE)), false);
        src.sendFeedback(() -> Text.literal("Scaling: ").formatted(Formatting.YELLOW)
                .append(Text.literal(scaleText).formatted(Formatting.GREEN)), false);
        src.sendFeedback(() -> Text.literal("Targets: ").formatted(Formatting.YELLOW)
                .append(Text.literal(targetText + (alt ? "  | alt mode ON" : "")).formatted(Formatting.WHITE)), false);
        src.sendFeedback(() -> Text.literal("Skills: ").formatted(Formatting.YELLOW)
                .append(Text.literal(pts + " (/power skills)").formatted(Formatting.WHITE)), false);
        src.sendFeedback(() -> Text.literal("Next unlock: ").formatted(Formatting.YELLOW)
                .append(Text.literal(nextText + "  (/power abilities for live numbers)").formatted(Formatting.WHITE)), false);
        return 1;
    }

    private static int guide(ServerCommandSource src) throws CommandSyntaxException {
        ServerPlayerEntity p = src.getPlayerOrThrow();
        Power pw = getPower(p);
        if (pw == null) {
            src.sendError(Text.literal("You have no power yet."));
            return 0;
        }
        sendGuide(p, pw);
        return 1;
    }

    private static int set(ServerCommandSource src, ServerPlayerEntity target, String id) {
        Power pw = Power.byId(id);
        if (pw == null) {
            src.sendError(Text.literal("Unknown power '" + id + "'. Valid: " + String.join(", ", powerIds())));
            return 0;
        }
        changePower(src.getServer(), target, pw, false);
        String targetName = target.getName().getString();
        src.sendFeedback(() -> Text.literal("Set " + targetName + "'s power to " + pw.id
                + " (cooldowns reset, skills kept)."), true);
        return 1;
    }

    private static int daySet(ServerCommandSource src, int day) {
        DAY_OVERRIDE = day;
        double p = Math.min(1.0, (day - 1) / 99.0);
        src.sendFeedback(() -> Text.literal(String.format(Locale.ROOT,
                "Day forced to %d (scaling %.1f%%). Use /power day auto to go back to world time.",
                day, p * 100.0)), true);
        return 1;
    }

    private static int dayAuto(ServerCommandSource src) {
        DAY_OVERRIDE = 0;
        src.sendFeedback(() -> Text.literal("Day override cleared. Using world time again."), true);
        return 1;
    }

    private static int targetCommand(ServerCommandSource src, String mode) throws CommandSyntaxException {
        ServerPlayerEntity p = src.getPlayerOrThrow();
        String m = mode.toLowerCase(Locale.ROOT);
        if (!m.equals("all") && !m.equals("mobs") && !m.equals("players")) {
            src.sendError(Text.literal("Valid targets: all, mobs, players"));
            return 0;
        }
        p.setAttached(TARGET_ATTACHMENT, m);
        bar(p, "Your offensive powers now target: " + m, Formatting.AQUA);
        return 1;
    }

    private static int chooseCommand(ServerCommandSource src, String id) throws CommandSyntaxException {
        ServerPlayerEntity p = src.getPlayerOrThrow();
        int tokens = tokens(p);
        if (tokens <= 0) {
            src.sendError(Text.literal("You need a Nether Star: right-click one to earn a power change."));
            return 0;
        }
        Power cur = getPower(p);
        Power pw;
        if (id.equalsIgnoreCase("random")) {
            List<Power> options = new ArrayList<>();
            for (Power x : Power.values()) {
                if (x != cur) options.add(x);
            }
            pw = options.get(ThreadLocalRandom.current().nextInt(options.size()));
        } else {
            pw = Power.byId(id);
            if (pw == null) {
                src.sendError(Text.literal("Unknown power '" + id + "'. Valid: " + String.join(", ", powerIds()) + ", random"));
                return 0;
            }
            if (pw == cur) {
                src.sendError(Text.literal("You already have that power."));
                return 0;
            }
        }
        p.setAttached(TOKEN_ATTACHMENT, tokens - 1);
        changePower(src.getServer(), p, pw, true);
        return 1;
    }

    private static int testKit(ServerCommandSource src) throws CommandSyntaxException {
        ServerPlayerEntity p = src.getPlayerOrThrow();
        Power pw = getPower(p);
        if (pw != null) p.giveItemStack(new ItemStack(pw.item, 1));
        p.giveItemStack(new ItemStack(Items.NETHER_STAR, 1));
        src.sendFeedback(() -> Text.literal("Test kit given: your trigger item and a Nether Star."), false);
        return 1;
    }

    private static int bossSpawn(ServerCommandSource src, String id, int day) throws CommandSyntaxException {
        ServerPlayerEntity p = src.getPlayerOrThrow();
        Power pw = Power.byId(id);
        if (pw == null) {
            src.sendError(Text.literal("Unknown power '" + id + "'. Valid: " + String.join(", ", powerIds())));
            return 0;
        }
        ServerWorld w = (ServerWorld) p.getEntityWorld();
        int d = day > 0 ? day : (int) scale(src.getServer()).day;
        Vec3d at = lookPoint(p, w, 12);
        MobEntity boss = spawnBoss(w, pw, at, d, true);
        if (boss == null) {
            src.sendError(Text.literal("Could not spawn the boss."));
            return 0;
        }
        src.sendFeedback(() -> Text.literal("Spawned a " + pw.display + " boss at day " + d + "."), true);
        return 1;
    }

    private static int bossClear(ServerCommandSource src) {
        int n = 0;
        for (UUID id : new ArrayList<>(BOSSES.keySet())) {
            Entity e = findEntity(src.getServer(), id);
            if (e != null) {
                e.discard();
                n++;
            }
            BOSSES.remove(id);
        }
        int count = n;
        src.sendFeedback(() -> Text.literal("Removed " + count + " boss(es)."), true);
        return 1;
    }

    // ---------------------------------------------------------- power management

    private static Power getPower(ServerPlayerEntity p) {
        String id = p.getAttached(POWER_ATTACHMENT);
        return id == null ? null : Power.byId(id);
    }

    private static Power powerOf(LivingEntity e) {
        if (e instanceof ServerPlayerEntity sp) return getPower(sp);
        BossInfo bi = BOSSES.get(e.getUuid());
        return bi == null ? null : bi.pw();
    }

    private static int tokens(ServerPlayerEntity p) {
        Integer t = p.getAttached(TOKEN_ATTACHMENT);
        return t == null ? 0 : t;
    }

    private static String targetMode(LivingEntity o) {
        if (o instanceof ServerPlayerEntity p) {
            String m = p.getAttached(TARGET_ATTACHMENT);
            return m == null ? "all" : m;
        }
        return "players";
    }

    private static boolean altMode(LivingEntity o) {
        return o instanceof ServerPlayerEntity p && Boolean.TRUE.equals(p.getAttached(ALT_ATTACHMENT));
    }

    private static void changePower(MinecraftServer server, ServerPlayerEntity p, Power pw, boolean resetSkills) {
        UUID id = p.getUuid();
        cancelActives(id, null);
        dismissAll(server, id);
        MARKS.remove(id);
        ANCHORS.remove(id);
        HISTORY.remove(id);
        PHOENIX_UNTIL.remove(id);
        LIFESTEAL_UNTIL.remove(id);
        LOOP_STORED.remove(id);
        SECOND_CHANCE.remove(id);
        READY.remove(id);
        SELECTED.remove(id);
        INF_ON.remove(id);
        INF_ENERGY.remove(id);
        Power oldPower = getPower(p);
        p.setAttached(POWER_ATTACHMENT, pw.id);
        if (resetSkills || (oldPower != null && oldPower != pw)) {
            boolean had = !skillsMap(p).isEmpty();
            p.setAttached(SKILLS_ATTACHMENT, "");
            if (had || resetSkills) p.sendMessage(Text.literal("All your skill points were refunded. Spend them again with /power skills.")
                    .formatted(Formatting.LIGHT_PURPLE), false);
        }
        UNLOCK_SEEN.put(id, unlockedCount(pw, scaleFor(p)));
        sendGuide(p, pw);
        sendAbilityNumbers(p, pw);
    }

    private static void useNetherStar(ServerPlayerEntity sp, ItemStack stack) {
        stack.decrement(1);
        int t = tokens(sp) + 1;
        sp.setAttached(TOKEN_ATTACHMENT, t);
        sp.sendMessage(Text.literal("The Nether Star dissolves into your soul.").formatted(Formatting.LIGHT_PURPLE), false);
        sp.sendMessage(Text.literal("Type /power choose <power> (or /power choose random) to reshape your power. Your skill points will be refunded so you can respec. You hold "
                + t + " change(s).").formatted(Formatting.GRAY), false);
        sp.sendMessage(Text.literal("Powers: " + String.join(", ", powerIds())).formatted(Formatting.DARK_GRAY), false);
        ServerWorld w = (ServerWorld) sp.getEntityWorld();
        particles(w, ParticleTypes.END_ROD, pos(sp).add(0, 1, 0), 40, 0.5, 0.1);
        sound(w, pos(sp), SoundEvents.BLOCK_BEACON_ACTIVATE, 1.0f, 1.5f);
    }

    // -------------------------------------------------------------- skill tree

    private static Map<String, Integer> skillsMap(ServerPlayerEntity p) {
        Map<String, Integer> m = new HashMap<>();
        String s = p.getAttached(SKILLS_ATTACHMENT);
        if (s == null || s.isEmpty()) return m;
        Power own = getPower(p);
        List<String> tree = own == null ? null : treeOf(own);
        for (String part : s.split(";")) {
            String[] kv = part.split("=");
            if (kv.length != 2) continue;
            if (tree != null && !tree.contains(kv[0])) continue; // nodes from another power or removed nodes are refunded
            try {
                m.put(kv[0], Integer.parseInt(kv[1]));
            } catch (NumberFormatException ignored) {
                // skip a corrupt entry
            }
        }
        return m;
    }

    private static void saveSkills(ServerPlayerEntity p, Map<String, Integer> m) {
        StringBuilder sb = new StringBuilder();
        for (Map.Entry<String, Integer> en : m.entrySet()) {
            if (en.getValue() <= 0) continue;
            if (sb.length() > 0) sb.append(';');
            sb.append(en.getKey()).append('=').append(en.getValue());
        }
        p.setAttached(SKILLS_ATTACHMENT, sb.toString());
    }

    private static int skill(LivingEntity e, String node) {
        if (e instanceof ServerPlayerEntity sp) {
            Integer v = skillsMap(sp).get(node);
            return v == null ? 0 : v;
        }
        BossInfo bi = BOSSES.get(e.getUuid());
        if (bi == null) return 0;
        double p = Math.min(1.0, (bi.day() - 1) / 99.0);
        return switch (node) {
            case "potency", "haste", "ward" -> (int) Math.round(p * 5);
            case "pierce" -> (int) Math.round(p * 3);
            default -> 0;
        };
    }

    private static int skillsSpent(ServerPlayerEntity p) {
        int n = 0;
        for (int v : skillsMap(p).values()) n += v * (v + 1) / 2;
        return n;
    }

    private static int skillPointsEarned(ServerPlayerEntity p, Scale s) {
        Integer b = p.getAttached(BPOINTS_ATTACHMENT);
        return 2 + (int) (s.day / 8) + (b == null ? 0 : b);
    }

    private static int skillPointsLeft(ServerPlayerEntity p, Scale s) {
        return skillPointsEarned(p, s) - skillsSpent(p);
    }

    private static int skillsCommand(ServerCommandSource src) throws CommandSyntaxException {
        ServerPlayerEntity p = src.getPlayerOrThrow();
        Scale s = scaleSrc(src);
        Map<String, Integer> m = skillsMap(p);
        int left = skillPointsLeft(p, s);
        p.sendMessage(Text.literal("=== Skill Tree ===  free points: " + left
                + "  (2 + 1 per 8 days + 1 per boss slain, no limit). Each level of a node costs more than the last (1, 2, 3...), so you specialise by choosing where to go deep").formatted(Formatting.GOLD, Formatting.BOLD), false);
        Power tp = getPower(p);
        if (tp != null) {
            p.sendMessage(Text.literal("Your " + tp.display + " skill tree:").formatted(Formatting.YELLOW), false);
        }
        for (String nd : treeOf(tp)) {
            int i = Arrays.asList(NODES).indexOf(nd);
            if (i < 0) continue;
            int lvl = m.getOrDefault(nd, 0);
            p.sendMessage(Text.literal(nd + " [" + lvl + "/" + NODE_MAX[i] + "]" + (lvl < NODE_MAX[i] ? " next:" + (lvl + 1) + "pt " : " MAX ")).formatted(Formatting.AQUA)
                    .append(Text.literal(NODE_DESC[i]).formatted(Formatting.GRAY)), false);
        }
        p.sendMessage(Text.literal("Invest with /power skill <node> (out of combat). Using a Nether Star to change power refunds everything.")
                .formatted(Formatting.DARK_AQUA), false);
        p.sendMessage(Text.literal("Defense: armor, the Ward skill and raising a shield all reduce power damage (domain slashes ignore shields).")
                .formatted(Formatting.DARK_AQUA), false);
        return 1;
    }

    private static String f(String fmt, Object... a) {
        return String.format(Locale.ROOT, fmt, a);
    }

    private static String nextUnlock(Power pw, Scale s) {
        for (Ability a : KITS.get(pw)) {
            if (s.day < a.day()) return "something new awakens on day " + a.day();
        }
        return "everything unlocked";
    }

    private static final Map<String, java.util.function.DoubleFunction<String>> SCALING = new HashMap<>();

    static {
        SCALING.put("Fireball", p -> f("blast radius %.1f blocks, %.0f + %.0f%% max HP at the edge%s",
                lerp(3, 12, p), lerp(5, 50, p), lerp(3, 15, p) , p >= 0.4 ? ", fires a volley of 3" : ""));
        SCALING.put("Flame Burst", p -> f("radius %.0f, %.0f + %.0f%% max HP", lerp(6, 14, p), lerp(4, 40, p), lerp(2, 10, p)));
        SCALING.put("Meteor Rain", p -> f("area %.0f, each meteor %.0f + %.0f%% max HP", lerp(8, 20, p), lerp(6, 40, p), lerp(1, 5, p)));
        SCALING.put("Fire Dash", p -> f("%.0f + %.0f%% max HP to everything you pass", lerp(10, 90, p), lerp(3, 12, p)));
        SCALING.put("Summon Johnny", p -> f("Johnny has Strength %d, Speed %d, Resistance %d", lerpI(0, 16, p) + 0, lerpI(0, 6, p), lerpI(0, 3, p)));
        SCALING.put("Time Stop", p -> f("radius %.0f blocks, lasts %.1fs, you get Strength %d, echo x%.1f", lerp(6, 40, p), lerp(3, 10, p), lerpI(3, 20, p), lerp(0.4, 1.0, p)));
        SCALING.put("Temporal Rift", p -> f("radius %.0f, lasts %.0fs, %.0f + %.1f%% max HP per second", lerp(7, 20, p), lerp(5, 10, p), lerp(3, 26, p), lerp(0.6, 2, p)));
        SCALING.put("Time Blades", p -> f("radius %.0f, lasts %.1fs, %.0f + %.1f%% max HP per pulse", lerp(14, 30, p), lerp(2.5, 4.5, p), lerp(4, 30, p), lerp(0.8, 3, p)));
        SCALING.put("Pull Step", p -> f("range %.0f, tow radius %.0f, landing burst %.0f + %.0f%% max HP", lerp(30, 70, p), lerp(6, 12, p), lerp(8, 60, p), lerp(2, 7, p)));
        SCALING.put("Push Step", p -> f("blast radius %.0f, %.0f + %.0f%% max HP, launches you %.1f", lerp(5, 10, p), lerp(10, 70, p), lerp(2, 8, p), lerp(1.8, 3.0, p)));
        SCALING.put("Fire Tornado", p -> f("lasts %.0fs, radius %.1f, %.0f + %.1f%% max HP per hit", lerp(4, 8, p), lerp(3, 6, p), lerp(4, 30, p), lerp(0.8, 2.5, p)));
        SCALING.put("Snapback", p -> f("radius %.0f, %.0f + %.0f%% max HP, up to x3 for enemies that ran far", lerp(10, 25, p), lerp(10, 70, p), lerp(3, 10, p)));
        SCALING.put("Chrono Skip", p -> f("cuts remaining cooldowns by %.0f%%", (1.0 - lerp(0.4, 0.15, p)) * 100));
        SCALING.put("Stasis", p -> f("%d target(s), frozen %.1fs, then %.0f + %.0f%% max HP plus echo x%.1f of your hits", lerpI(1, 4, p), lerp(4, 9, p), lerp(14, 80, p), lerp(10, 30, p), lerp(0.5, 1.0, p)));
        SCALING.put("Domain Expansion", p -> f("radius %.0f, lasts %.0fs, each slash %.1f + %.1f%% max HP%s",
                lerp(6, 28, p), lerp(4, 12, p), lerp(1, 3, p), lerp(0.3, 1.2, p), p >= 0.7 ? ", destroys ordinary creatures" : ""));
        SCALING.put("Dismantle", p -> f("%d slashes, %.0f blocks long, %.0f + %.1f%% max HP each", lerpI(3, 7, p), lerp(14, 40, p), lerp(3, 14, p), lerp(0.8, 2, p)));
        SCALING.put("Temporal Haven", p -> f("radius %.0f, heals %.1f%% max HP/s, lasts %.0fs", lerp(6, 11, p), lerp(3, 6, p), lerp(5, 8, p)));
        SCALING.put("Undo", p -> f("%.0f + %.0f%% max HP (double if it cancels an attack)", lerp(20, 140, p), lerp(4, 10, p)));
        SCALING.put("Pocket Dimension", p -> f("holds up to %d creatures; you are half-crippled at about %.0f total health held", lerpI(1, 4, p), lerp(180, 450, p)));
        SCALING.put("Gravity Anchor", p -> f("range %.0f, lasts %.0fs, %.0f + %.0f%% max HP on a mob", lerp(35, 60, p), lerp(7, 12, p), lerp(10, 70, p), lerp(2, 6, p)));
        SCALING.put("Gravity Repel", p -> f("range %.0f, hover %.0f blocks away, lasts %.0fs", lerp(35, 60, p), lerp(5, 8, p), lerp(7, 12, p)));
        SCALING.put("Gravity Grip", p -> f("hold %.0fs, hurl hits %.0f + %.0f%% max HP", lerp(4, 7, p), lerp(16, 110, p) * 1.4, lerp(3, 9, p) * 1.4));
        SCALING.put("Bat Form", p -> f("flies %.0fs (%.0fs at night), bites %.0f", lerp(6, 10, p), lerp(6, 10, p) * 1.8, lerp(8, 60, p)));
        SCALING.put("Phoenix Wings", p -> f("flies %.0fs, scorches %.0f, landing %.0f (x1.25 by day, x0.7 at night)", lerp(5, 8, p), lerp(10, 75, p), lerp(10, 75, p) * 1.2));
        SCALING.put("Hunter's Pounce", p -> f("range %.0f, %.0f + %.0f%% max HP (x1.6 on marked prey)", lerp(30, 50, p), lerp(20, 150, p), lerp(3, 9, p)));
        SCALING.put("Bladeward", p -> f("blades %.0f + %.0f%% max HP per hit, Resistance %d, lasts %.0fs", lerp(6, 40, p), lerp(0.5, 2, p), lerpI(1, 3, p), lerp(7, 11, p)));
        SCALING.put("Slipstream", p -> f("%d slips in %.0fs, slash %.0f + %.0f%% max HP", lerpI(2, 4, p), lerp(8, 12, p), lerp(8, 50, p), lerp(2, 6, p)));
        SCALING.put("Ball Lightning", p -> f("zaps %.0f every 0.4s, bursts %.0f, lasts %.0fs", lerp(10, 85, p), lerp(10, 85, p) * 1.5, lerp(6, 10, p)));
        SCALING.put("Magma Lance", p -> f("%.0f + %.0f%% max HP down a %.0f block line (x1.35 on bosses)", lerp(30, 220, p), lerp(3, 10, p), lerp(30, 50, p)));
        SCALING.put("Cinder Brand", p -> f("branded foe takes x%.2f from you for %.0fs, burns %.0f/s", 1.25 + 0.35 * p, lerp(8, 14, p), lerp(5, 40, p)));
        SCALING.put("Focus Fire", p -> f("allies +Strength for %.0fs", lerp(8, 14, p)));
        SCALING.put("Out of Time", p -> f("untouchable %.1fs, return burst %.0f", lerp(2, 3.5, p), lerp(15, 110, p)));
        SCALING.put("Hemorrhage", p -> f("%.0f + %.1f%% max HP twice a second for 8s, radius %.0f", lerp(2, 16, p), lerp(0.2, 0.5, p), lerp(10, 16, p)));
        SCALING.put("Binding Vow", p -> f("-25%% HP, Strength %d for %.0fs, cooldowns x2 speed", lerpI(2, 3, p), lerp(10, 16, p)));
        SCALING.put("Reverse Technique", p -> f("heals %.0f%% max HP over 5s", lerp(25, 45, p)));
        SCALING.put("Dominion", p -> f("radius %.0f, %.0fs", lerp(12, 20, p), lerp(3, 5, p)));
        SCALING.put("Scramble", p -> f("radius %.0f", lerp(10, 14, p)));
        SCALING.put("Sanguine Shell", p -> f("shell %.0f (max 60%% HP)", lerp(8, 70, p)));
        SCALING.put("Rupture", p -> f("%.0f + %.0f%% max HP to everything you hit lately", lerp(20, 150, p), lerp(6, 14, p)));
        SCALING.put("Bear Trap", p -> f("%.0f + %.0f%% max HP, rooted %.1fs", lerp(20, 150, p), lerp(3, 8, p), lerp(2.5, 4.5, p)));
        SCALING.put("Long Shot", p -> f("%.0f + %.0f%% max HP, up to x1.8 at long range", lerp(40, 300, p), lerp(4, 12, p)));
        SCALING.put("Bounty", p -> f("x%.2f damage from you for %.0fs", 1.3 + 0.3 * p, lerp(10, 16, p)));
        SCALING.put("Arc Flash", p -> f("%.0f + 2%% max HP in a cone of %.0f", lerp(8, 70, p), lerp(9, 14, p)));
        SCALING.put("Capacitor", p -> f("stores for %.0fs, releases up to %.0f", lerp(7, 10, p), lerp(150, 700, p)));
        SCALING.put("Thunder Leap", p -> f("shockwave %.0f, radius %.0f", lerp(20, 150, p), lerp(5, 8, p)));
        SCALING.put("Rewind", p -> f("shockwave radius %.0f, %.0f + %.0f%% max HP", lerp(5, 12, p), lerp(8, 60, p), lerp(3, 13, p)));
        SCALING.put("Blink", p -> f("range %.0f blocks, %d charges, slash %.0f + %.0f%% max HP", lerp(16, 120, p), lerpI(2, 4, p), lerp(10, 60, p), lerp(2, 7, p)));
        SCALING.put("Gravity Wave", p -> f("cone %.0f blocks long, %.0f + %.0f%% max HP per hit, again on every collision and landing", lerp(14, 28, p), lerp(12, 80, p), lerp(3, 9, p)));
        SCALING.put("Executioner's Cage", p -> f("cage radius %.1f for %.1fs, %.0f + %.1f%% max HP per slash, finishing cut %.0f + 14%% max HP", lerp(5, 7.5, p), lerp(3.5, 5.5, p), lerp(10, 60, p), lerp(0.8, 2, p), lerp(40, 200, p)));
        SCALING.put("Replay", p -> f("records %.0fs, replays all damage you dealt (capped at 45%% of a target's max HP + %.0f)", lerp(6, 9, p), lerp(60, 320, p)));
        SCALING.put("Repulse", p -> f("radius %.0f, lasts %.1fs, no damage", lerp(9, 20, p), lerp(2.5, 5, p)));
        SCALING.put("Gravity Slam", p -> f("radius %.1f, %.0f + %.0f%% max HP (x1.35 if Weighed)", lerp(4.5, 9, p), lerp(10, 80, p), lerp(4, 14, p)));
        SCALING.put("Orbit", p -> f("%d orbs at radius %.1f, last %.0fs, %.0f + %.1f%% max HP per touch", lerpI(3, 6, p), lerp(3.5, 5.5, p), lerp(7, 12, p), lerp(8, 55, p), lerp(1.5, 5, p)));
        SCALING.put("Neutron Form", p -> f("lasts 12s, landing shockwave up to %.0f + %.0f%% max HP, bigger the further you fall", lerp(40, 160, p) * 2, lerp(8, 20, p) * 2));
        SCALING.put("Ember Mines", p -> f("%d mines over a radius of %.0f, blast radius %.1f, %.0f + %.0f%% max HP", lerpI(5, 9, p), lerp(8, 18, p), lerp(3, 5.5, p), lerp(14, 95, p), lerp(2, 7, p)));
        SCALING.put("Rift Wall", p -> f("wall %.0f blocks long, lasts %.0fs, %.0f + %.1f%% max HP per cut", lerp(16, 34, p), lerp(5, 8, p), lerp(8, 60, p), lerp(1.5, 4.5, p)));
        SCALING.put("Leech", p -> f("radius %.0f, drains %.0f%% of current HP (cap %.0f), up to x4 for crowds", lerp(6, 24, p), lerp(12, 34, p), lerp(8, 110, p)));
        SCALING.put("Blood Tether", p -> f("lasts %.0fs, %.0f + %.1f%% max HP per half second, you heal 60%%", lerp(5, 9, p), lerp(4, 40, p), lerp(1.5, 5, p)));
        SCALING.put("Mark", p -> f("auto-aim range %.0f, lasts %.0fs, tracking shot %.0f + %.1f%% max HP, marked enemies take +%.0f%% of each hit plus %.0f",
                lerp(20, 60, p), lerp(10, 20, p), lerp(6, 40, p), lerp(1, 3, p), lerp(20, 60, p), lerp(2, 30, p)));
        SCALING.put("Seeking Volley", p -> f("%d strikes at up to %d targets, %.0f + %.1f%% max HP each", lerpI(6, 18, p), lerpI(1, 5, p), lerp(8, 55, p), lerp(1.5, 3.5, p)));
        SCALING.put("Hunter's Veil", p -> f("invisible %.0fs, Resistance %d, reveals enemies within %.0f", lerp(6, 12, p), lerpI(1, 3, p), lerp(20, 45, p)));
        SCALING.put("Dragnet", p -> f("up to %d enemies within %.0f, %.0f + %.1f%% max HP each, slowed", lerpI(5, 20, p), lerp(25, 55, p), lerp(10, 60, p), lerp(2, 6, p)));
        SCALING.put("Surge", p -> f("lasts %.0fs (+%.1fs per solid kill, max 40s total), base Strength %d, lightning every 2s", lerp(5, 12, p), lerp(1.0, 2.2, p), lerpI(2, 8, p)));
        SCALING.put("Chain Lightning", p -> f("%d jumps, %.0f damage each (grows per jump)", lerpI(5, 14, p), lerp(8, 70, p)));
        SCALING.put("Storm Call", p -> f("area %.0f, strikes %.0f + %.0f%% max HP", lerp(10, 22, p), lerp(10, 70, p), lerp(2, 8, p)));
    }

    private static int abilitiesCommand(ServerCommandSource src) throws CommandSyntaxException {
        ServerPlayerEntity p = src.getPlayerOrThrow();
        Power pw = getPower(p);
        if (pw == null) {
            src.sendError(Text.literal("You have no power yet."));
            return 0;
        }
        Scale s = scaleSrc(src);
        p.sendMessage(Text.literal(f("=== %s abilities - day %d, power %.0f%% ===", pw.display, s.day, s.p * 100.0))
                .formatted(Formatting.GOLD, Formatting.BOLD), false);
        double haste = 1.0 - 0.05 * skill(p, "haste");
        for (Ability a : KITS.get(pw)) {
            if (s.day < a.day()) {
                p.sendMessage(Text.literal("- ??? : unlocks on day " + a.day()).formatted(Formatting.DARK_GRAY), false);
                continue;
            }
            String cd = (a.cd0() <= 0 && a.cd1() <= 0) ? "no cooldown"
                    : f("cooldown %.0fs (day 1: %.0fs, day 100: %.0fs)", lerp(a.cd0(), a.cd1(), s.p) * haste, a.cd0(), a.cd1());
            MutableText line = click(Text.literal("[select] ").formatted(Formatting.YELLOW), "/power select " + a.name()).append(Text.literal(dispName(p, a) + ": ").formatted(Formatting.AQUA))
                    .append(Text.literal(cd).formatted(Formatting.GRAY));
            String needN = SKILL_GATED.get(a.name());
            if (needN != null && skill(p, needN) < 1) line.append(Text.literal(" [LOCKED: buy the " + needN + " skill]").formatted(Formatting.RED));
            java.util.function.DoubleFunction<String> sc = SCALING.get(a.name());
            if (sc != null) line.append(Text.literal(" | " + sc.apply(s.p)).formatted(Formatting.GREEN));
            p.sendMessage(line, false);
        }
        p.sendMessage(Text.literal("Numbers shown are for today. Day 100 is the ceiling. Skills and armor change real damage and cooldowns (see /power stats).")
                .formatted(Formatting.DARK_AQUA), false);
        return 1;
    }

    private static int statsCommand(ServerCommandSource src) throws CommandSyntaxException {
        ServerPlayerEntity p = src.getPlayerOrThrow();
        Map<String, Integer> m = skillsMap(p);
        int armor = p.getArmor();
        int pierce = m.getOrDefault("pierce", 0);
        p.sendMessage(Text.literal("=== Your combat stats ===").formatted(Formatting.GOLD, Formatting.BOLD), false);
        p.sendMessage(Text.literal(f("Power damage bonus: +%d%%   Cooldowns: -%d%%   Armor piercing: %d%%",
                5 * m.getOrDefault("potency", 0), 5 * m.getOrDefault("haste", 0), 10 * pierce)).formatted(Formatting.GRAY), false);
        p.sendMessage(Text.literal(f("Damage taken from powers: -%d%% from Ward, -%.0f%% from your armor (%d), -60%% while blocking with a shield",
                6 * m.getOrDefault("ward", 0), Math.min(20, armor) * 3.5, armor)).formatted(Formatting.GRAY), false);
        p.sendMessage(Text.literal(f("Extra max health: +%d   Recovery level: %d   Free skill points: %d",
                4 * m.getOrDefault("vitality", 0), m.getOrDefault("recovery", 0), skillPointsLeft(p, scaleSrc(src)))).formatted(Formatting.GRAY), false);
        return 1;
    }

    private static int skillCommand(ServerCommandSource src, String node) throws CommandSyntaxException {
        ServerPlayerEntity p = src.getPlayerOrThrow();
        String n = node.toLowerCase(Locale.ROOT);
        int idx = Arrays.asList(NODES).indexOf(n);
        if (idx < 0 || !treeOf(getPower(p)).contains(n)) {
            src.sendError(Text.literal("That skill is not in your tree. Valid: " + String.join(", ", treeOf(getPower(p)))));
            return 0;
        }
        Scale s = scaleSrc(src);
        Map<String, Integer> m = skillsMap(p);
        int cur = m.getOrDefault(n, 0);
        int cost = cur + 1;
        int gateNeed = GATES.getOrDefault(n, 0);
        if (cur == 0 && gateNeed > skillPointsEarned(p, s)) {
            src.sendError(Text.literal(n + " is a major skill: it unlocks once you have earned " + gateNeed + " skill points in total (you have earned " + skillPointsEarned(p, s) + ")."));
            return 0;
        }
        if (cur < NODE_MAX[idx] && skillPointsLeft(p, s) < cost) {
            src.sendError(Text.literal("The next level of " + n + " costs " + cost + " skill point(s); you have " + skillPointsLeft(p, s) + "."));
            return 0;
        }
        if (cur >= NODE_MAX[idx]) {
            src.sendError(Text.literal(n + " is already maxed."));
            return 0;
        }
        m.put(n, cur + 1);
        saveSkills(p, m);
        bar(p, n + " -> level " + (cur + 1) + "  (" + skillPointsLeft(p, s) + " points left)", Formatting.GREEN);
        return 1;
    }

    // -------------------------------------------------------------- scaling/util

    private static Scale scaleDay(int day) {
        int d = Math.max(1, Math.min(100, day));
        return new Scale(d, Math.min(1.0, (d - 1) / 99.0));
    }

    private static Scale scale(MinecraftServer server) {
        long day;
        if (DAY_OVERRIDE > 0) {
            day = DAY_OVERRIDE;
        } else {
            day = Math.min(100L, Math.max(1L, server.getOverworld().getTime() / 24000L + 1L));
        }
        double p = Math.min(1.0, (day - 1) / 99.0);
        return new Scale(day, p);
    }

    private static Scale scaleFor(ServerPlayerEntity p) {
        Scale base = scale(((ServerWorld) p.getEntityWorld()).getServer());
        Integer b = p.getAttached(DAYBONUS_ATTACHMENT);
        if (b == null || b <= 0 || DAY_OVERRIDE > 0) return base;
        return scaleDay((int) base.day + (int) Math.min(b, base.day)); // you can never be more than twice the world day
    }

    private static Scale scaleSrc(ServerCommandSource src) {
        if (src.getEntity() instanceof ServerPlayerEntity p) return scaleFor(p);
        return scale(src.getServer());
    }

    private static String bonusNote(ServerPlayerEntity p) {
        Integer b = p.getAttached(DAYBONUS_ATTACHMENT);
        if (b == null || b <= 0) return "";
        long wd = scale(((ServerWorld) p.getEntityWorld()).getServer()).day;
        return " (world day " + wd + " + " + Math.min(b, wd) + " bonus days" + (b > wd ? ", " + (b - wd) + " banked until the world catches up" : "") + ")";
    }

    private static Scale scaleOf(LivingEntity o, ServerWorld w) {
        if (o instanceof ServerPlayerEntity sp) return scaleFor(sp);
        BossInfo bi = BOSSES.get(o.getUuid());
        if (bi != null) return scaleDay(bi.day());
        return scale(w.getServer());
    }

    private static double pOf(LivingEntity o, ServerWorld w) {
        return scaleOf(o, w).p;
    }

    private static double lerp(double a, double b, double p) {
        return a + (b - a) * p;
    }

    private static int lerpI(double a, double b, double p) {
        return (int) Math.round(lerp(a, b, p));
    }

    private static int ticks(double seconds) {
        return Math.max(1, (int) Math.round(seconds * 20.0));
    }

    private static String fmt(long ticks) {
        return String.format(Locale.ROOT, "%.1fs", Math.max(0, ticks) / 20.0);
    }

    private static Vec3d pos(Entity e) {
        return new Vec3d(e.getX(), e.getY(), e.getZ());
    }

    private static Vec3d mid(Entity e) {
        return new Vec3d(e.getX(), e.getY() + e.getHeight() * 0.5, e.getZ());
    }

    private static void bar(LivingEntity p, String text, Formatting f) {
        if (p instanceof ServerPlayerEntity sp) sp.sendMessage(Text.literal(text).formatted(f), true);
    }

    /** level 0 = no effect. Level N = amplifier N-1. */
    private static void fx(LivingEntity e, RegistryEntry<StatusEffect> effect, int level, int durationTicks) {
        if (level <= 0) return;
        e.addStatusEffect(new StatusEffectInstance(effect, durationTicks, Math.min(level - 1, 126),
                false, false, true));
    }

    /** Applies an effect to an enemy and tells them (if they are a player). */
    private static void foeFx(LivingEntity src, LivingEntity e, RegistryEntry<StatusEffect> effect,
                              int level, int durationTicks, String what) {
        fx(e, effect, level, durationTicks);
        alert(e, src, what);
    }

    private static void alert(LivingEntity e, LivingEntity src, String what) {
        if (!(e instanceof ServerPlayerEntity sp) || sp == src) return;
        long last = ALERT_AT.getOrDefault(sp.getUuid(), -100L);
        if (TICK - last < 40) return;
        ALERT_AT.put(sp.getUuid(), TICK);
        String who = src.getName().getString();
        sp.sendMessage(Text.literal("! " + what + " - " + who + "'s power!").formatted(Formatting.RED), true);
        sp.sendMessage(Text.literal("You were hit by " + what + " from " + who + ".").formatted(Formatting.DARK_RED), false);
    }

    private static void clearNegatives(LivingEntity e) {
        for (RegistryEntry<StatusEffect> neg : NEGATIVES) e.removeStatusEffect(neg);
    }

    private static void sound(ServerWorld w, Vec3d p, SoundEvent s, float vol, float pitch) {
        w.playSound(null, p.x, p.y, p.z, s, SoundCategory.PLAYERS, vol, pitch);
    }

    private static void particles(ServerWorld w, ParticleEffect type, Vec3d p, int count, double spread, double speed) {
        w.spawnParticles(type, p.x, p.y, p.z, count, spread, spread, spread, speed);
    }

    private static void ring(ServerWorld w, ParticleEffect type, Vec3d c, double r, int n) {
        for (int i = 0; i < n; i++) {
            double a = (Math.PI * 2 * i) / n;
            w.spawnParticles(type, c.x + Math.cos(a) * r, c.y, c.z + Math.sin(a) * r, 1, 0, 0, 0, 0);
        }
    }

    private static void line(ServerWorld w, ParticleEffect type, Vec3d a, Vec3d b, double step) {
        Vec3d d = b.subtract(a);
        double len = d.length();
        if (len < 0.01) return;
        Vec3d dir = d.multiply(1.0 / len);
        for (double t = 0; t <= len; t += step) {
            Vec3d at = a.add(dir.multiply(t));
            w.spawnParticles(type, at.x, at.y, at.z, 1, 0, 0, 0, 0);
        }
    }

    private static void strike(ServerWorld w, Vec3d at) {
        for (double y = 0; y <= 14; y += 1.0) {
            w.spawnParticles(ParticleTypes.ELECTRIC_SPARK, at.x, at.y + y, at.z, 2, 0.1, 0.1, 0.1, 0.0);
        }
        w.spawnParticles(ParticleTypes.END_ROD, at.x, at.y + 0.5, at.z, 10, 0.4, 0.4, 0.4, 0.05);
        sound(w, at, SoundEvents.ENTITY_LIGHTNING_BOLT_THUNDER, 0.8f, 1.4f);
    }

    private static void zap(ServerWorld w, Vec3d a, Vec3d b) {
        line(w, ParticleTypes.ELECTRIC_SPARK, a, b, 0.5);
    }

    private static void push(Entity e, Vec3d v) {
        e.addVelocity(v.x, v.y, v.z);
        if (e instanceof ServerPlayerEntity sp) {
            sp.networkHandler.sendPacket(new EntityVelocityUpdateS2CPacket(sp));
        }
    }

    private static void launch(Entity e, Vec3d v) {
        e.setVelocity(v);
        if (e instanceof ServerPlayerEntity sp) {
            sp.networkHandler.sendPacket(new EntityVelocityUpdateS2CPacket(sp));
        }
    }

    private static void pushAway(Entity e, Vec3d from, double k) {
        Vec3d d = new Vec3d(e.getX() - from.x, 0, e.getZ() - from.z);
        d = d.lengthSquared() < 1.0E-4 ? new Vec3d(0, 0, 1) : d.normalize();
        push(e, d.multiply(k).add(0, 0.3 + k * 0.1, 0));
    }

    private static void tp(Entity e, Vec3d p) {
        if (e instanceof ServerPlayerEntity sp) {
            sp.networkHandler.requestTeleport(p.x, p.y, p.z, sp.getYaw(), sp.getPitch());
        } else {
            e.refreshPositionAfterTeleport(p.x, p.y, p.z);
        }
    }

    private static boolean hasRoom(ServerWorld w, Entity e, Vec3d at) {
        Box box = e.getBoundingBox().offset(at.x - e.getX(), at.y - e.getY(), at.z - e.getZ());
        return !w.getBlockCollisions(e, box).iterator().hasNext();
    }

    private static Vec3d landNear(ServerWorld w, Entity mover, Entity target) {
        Vec3d base = pos(target);
        for (int i = 0; i < 8; i++) {
            double a = Math.PI * 2 * i / 8.0;
            Vec3d c = base.add(Math.cos(a) * 1.7, 0, Math.sin(a) * 1.7);
            if (hasRoom(w, mover, c)) return c;
        }
        return base;
    }

    private static double distToSegment(Vec3d p, Vec3d a, Vec3d b) {
        Vec3d ab = b.subtract(a);
        double len2 = ab.lengthSquared();
        if (len2 < 1.0E-6) return p.distanceTo(a);
        double t = Math.max(0.0, Math.min(1.0, p.subtract(a).dotProduct(ab) / len2));
        return p.distanceTo(a.add(ab.multiply(t)));
    }

    // ------------------------------------------------------------ damage / foes

    /** Armor, Ward skill and Aegis all reduce power damage. */
    private static double mitig(LivingEntity att, LivingEntity v, String what) {
        double f = 1.0;
        int armor = v.getArmor();
        if (armor > 0) {
            double red = Math.min(20, armor) * 0.035;
            red *= 1.0 - 0.1 * skill(att, "pierce");
            f *= 1.0 - red;
        }
        f *= 1.0 - 0.06 * skill(v, "ward");
        // raising a shield blunts power damage, except sure-hit domain slashes
        if (v.isBlocking() && !what.contains("Domain")) f *= 0.4;
        return f;
    }

    private static void rawHurt(ServerWorld w, LivingEntity o, LivingEntity e, double amt) {
        POWER_DMG = true;
        try {
            e.damage(w, w.getDamageSources().indirectMagic(o, o), (float) amt);
        } finally {
            POWER_DMG = false;
        }
    }

    private static double nodeMul(LivingEntity o, LivingEntity e) {
        int cin = skill(o, "cinder");
        return cin > 0 && e.isOnFire() ? 1.0 + 0.06 * cin : 1.0;
    }

    private static double cdNodeMul(LivingEntity o, Ability a) {
        if (a.name().equals("Fireball")) {
            return Math.max(0.2, 1.0 + 0.12 * skill(o, "nuke") - 0.15 * skill(o, "barrage"));
        }
        return 1.0;
    }

    private static void vamp(LivingEntity o, double dealt) {
        int v = skill(o, "vampirism");
        if (v > 0 && o.isAlive()) o.heal((float) Math.min(dealt * 0.03 * v, 20.0));
    }

    /** Standard power damage (respects invulnerability frames). */
    private static void hurt(ServerWorld w, LivingEntity o, LivingEntity e, double amt, String what) {
        if (amt <= 0 || !e.isAlive()) return;
        double a = amt * (1.0 + 0.05 * skill(o, "potency")) * mitig(o, e, what) * nodeMul(o, e) * envMul(o) * extraMul(w, o, e);
        a = bossCap(o, e, a);
        noteDealt(o, e, a);
        alert(e, o, what);
        rawHurt(w, o, e, a);
        vamp(o, a);
    }

    /** Area damage: a small flat amount plus a slice of the target's max health. */
    private static void hurtP(ServerWorld w, LivingEntity o, LivingEntity e, double flat, double frac, String what) {
        hurt(w, o, e, flat + frac * effMax(e), what);
    }

    /** Guaranteed damage that ignores invulnerability frames (rapid multi-hit abilities). */
    private static void chip(ServerWorld w, LivingEntity o, LivingEntity e, double amt, String what) {
        if (amt <= 0 || !e.isAlive()) return;
        double a = amt * (1.0 + 0.05 * skill(o, "potency")) * mitig(o, e, what) * nodeMul(o, e) * envMul(o) * extraMul(w, o, e);
        a = bossCap(o, e, a);
        noteDealt(o, e, a);
        alert(e, o, what);
        HIT_OWNER.put(e.getUuid(), o.getUuid());
        HIT_TICK.put(e.getUuid(), TICK);
        trueDamage(w, e, (float) a);
        vamp(o, a);
        w.spawnParticles(ParticleTypes.DAMAGE_INDICATOR, e.getX(), e.getY() + e.getHeight() * 0.5, e.getZ(),
                3, 0.3, 0.3, 0.3, 0.1);
    }

    private static void chipP(ServerWorld w, LivingEntity o, LivingEntity e, double flat, double frac, String what) {
        chip(w, o, e, flat + frac * effMax(e), what);
    }

    private static void trueDamage(ServerWorld w, LivingEntity t, float amount) {
        if (!t.isAlive() || amount <= 0f) return;
        if (t.getCommandTags().contains(FINAL_TAG)) {
            applyFinalDamage(w, t, amount / (float) finalDiv(t));
            return;
        }
        float nh = t.getHealth() - amount;
        if (nh <= 0f) {
            POWER_DMG = true;
            try {
                if (t instanceof PlayerEntity) t.damage(w, w.getDamageSources().magic(), 1.0E6f); // lets totems pop
                else t.kill(w);
            } finally {
                POWER_DMG = false;
            }
        } else {
            t.setHealth(nh);
        }
    }

    /** Raw instant kill that ignores everything. Only used on weak mobs by execute(). */
    private static void slay(ServerWorld w, LivingEntity o, LivingEntity e, String what) {
        if (!e.isAlive()) return;
        alert(e, o, what);
        rawHurt(w, o, e, 1.0E6);
        if (e.isAlive() && !(e instanceof PlayerEntity)) {
            POWER_DMG = true;
            try {
                e.kill(w);
            } finally {
                POWER_DMG = false;
            }
        }
    }

    /**
     * Single-target finisher. Weak mobs die outright. Players and tough creatures (bosses,
     * wardens, anything over 100 max health) take massive damage that armor, Ward and Aegis reduce.
     */
    private static void execute(ServerWorld w, LivingEntity o, LivingEntity e, String what) {
        if (!e.isAlive()) return;
        double p = pOf(o, w);
        boolean tough = BOSSES.containsKey(e.getUuid()) || e.getMaxHealth() > 100f;
        if (e instanceof PlayerEntity) {
            chip(w, o, e, lerp(26, 150, p), what);
        } else if (tough) {
            chip(w, o, e, Math.max(lerp(30, 150, p), effMax(e) * 0.28), what);
        } else {
            slay(w, o, e, what);
        }
    }

    /** Rare area-kill: ordinary creatures (not players, not bosses, up to hpLimit max health) are destroyed. */
    private static boolean purge(ServerWorld w, LivingEntity o, LivingEntity e, double hpLimit, String what) {
        double lim = hpLimit * (1.0 + 0.2 * skill(o, "culling"));
        if (!e.isAlive() || e instanceof PlayerEntity || BOSSES.containsKey(e.getUuid())
                || e.getMaxHealth() > lim) return false;
        slay(w, o, e, what);
        return true;
    }

    /** Enemies moved by Attract/Repulse are Weighed for a few seconds and take extra gravity damage. */
    private static final Map<UUID, Long> WEIGHED = new HashMap<>();

    private static final Map<UUID, Double> WEIGHT_BONUS = new HashMap<>();


    private static double wmul(LivingEntity e) {
        return WEIGHED.getOrDefault(e.getUuid(), 0L) > TICK ? 1.35 + WEIGHT_BONUS.getOrDefault(e.getUuid(), 0.0) : 1.0;
    }

    private static boolean isAlly(LivingEntity o, Entity e) {
        return o.getUuid().equals(ALLY_TO_OWNER.get(e.getUuid()));
    }

    /** Is this a legal target for the caster's offensive powers? */
    private static boolean validFoe(LivingEntity o, Entity x) {
        if (!(x instanceof LivingEntity le) || x == o || !le.isAlive() || le.isSpectator()) return false;
        if (isAlly(o, x)) return false;
        if (o instanceof ServerPlayerEntity) {
            UUID xo = ALLY_TO_OWNER.get(x.getUuid());
            if (xo != null && !BOSSES.containsKey(xo)) return false; // other players' summons are not targets either
        }
        if (x instanceof ServerPlayerEntity sp && sp.isCreative()) return false;
        if (!(o instanceof ServerPlayerEntity)) {
            // boss casters only fight players and player-owned allies
            if (x instanceof PlayerEntity) return true;
            UUID ow = ALLY_TO_OWNER.get(x.getUuid());
            return ow != null && !BOSSES.containsKey(ow);
        }
        String m = targetMode(o);
        if (m.equals("mobs") && x instanceof PlayerEntity) return false;
        if (m.equals("players") && !(x instanceof PlayerEntity)) return false;
        return true;
    }

    private static List<LivingEntity> foesAt(LivingEntity o, ServerWorld w, Vec3d c, double r) {
        double rr = r * (1.0 + 0.08 * skill(o, "reach"));
        double r2 = rr * rr;
        return w.getEntitiesByClass(LivingEntity.class, Box.of(c, rr * 2, rr * 2, rr * 2),
                x -> validFoe(o, x) && x.squaredDistanceTo(c) <= r2);
    }

    private static List<LivingEntity> foes(LivingEntity o, ServerWorld w, double r) {
        return foesAt(o, w, pos(o), r);
    }

    private static LivingEntity nearestFoe(LivingEntity o, ServerWorld w, Vec3d c, double r, Set<UUID> exclude) {
        LivingEntity best = null;
        double bd = Double.MAX_VALUE;
        for (LivingEntity e : foesAt(o, w, c, r)) {
            if (exclude.contains(e.getUuid())) continue;
            double d = e.squaredDistanceTo(c);
            if (d < bd) {
                bd = d;
                best = e;
            }
        }
        return best;
    }

    private static Vec3d lookPoint(LivingEntity o, ServerWorld w, double range) {
        Vec3d start = o.getEyePos();
        Vec3d end = start.add(o.getRotationVec(1.0F).multiply(range));
        BlockHitResult bh = w.raycast(new RaycastContext(start, end, RaycastContext.ShapeType.COLLIDER,
                RaycastContext.FluidHandling.NONE, o));
        return bh.getType() == HitResult.Type.MISS ? end : bh.getPos();
    }

    private static LivingEntity lookTarget(LivingEntity o, ServerWorld w, double range) {
        Vec3d start = o.getEyePos();
        Vec3d end = lookPoint(o, w, range);
        LivingEntity best = null;
        double bd = Double.MAX_VALUE;
        for (LivingEntity e : w.getEntitiesByClass(LivingEntity.class, new Box(start, end).expand(2.0),
                x -> validFoe(o, x))) {
            Optional<Vec3d> h = e.getBoundingBox().expand(0.35).raycast(start, end);
            if (h.isPresent()) {
                double d = start.squaredDistanceTo(h.get());
                if (d < bd) {
                    bd = d;
                    best = e;
                }
            }
        }
        return best;
    }

    private static Entity findEntity(MinecraftServer server, UUID id) {
        for (ServerWorld w : server.getWorlds()) {
            Entity e = w.getEntity(id);
            if (e != null) return e;
        }
        return null;
    }

    // ------------------------------------------------------------ hit handling

    private static void onHit(LivingEntity victim, DamageSource source, float base, float taken, boolean blocked) {
        if (!(victim.getEntityWorld() instanceof ServerWorld w)) return;

        // Time Loop records everything the caster takes
        if (victim instanceof ServerPlayerEntity vp && LOOP_STORED.containsKey(vp.getUuid())) {
            LOOP_STORED.merge(vp.getUuid(), Math.min(base, 100f), Float::sum);
        }
        if (POWER_DMG || blocked || taken <= 0f) return;

        Entity attacker = source.getAttacker();
        if (attacker == null) return;
        UUID ownerId;
        if (attacker instanceof ServerPlayerEntity || BOSSES.containsKey(attacker.getUuid())) {
            ownerId = attacker.getUuid();
        } else {
            ownerId = ALLY_TO_OWNER.get(attacker.getUuid());
        }
        if (ownerId == null) return;
        Entity oe = findEntity(w.getServer(), ownerId);
        if (!(oe instanceof LivingEntity owner)) return;

        Scale s = scaleOf(owner, w);
        if (owner instanceof ServerPlayerEntity) noteDealt(owner, victim, taken);
        boolean melee = attacker == owner && source.getSource() == owner;
        Power pw = powerOf(owner);

        // Black Flash: melee blows that crit in streaks
        long[] bf = melee ? BFLASH.get(ownerId) : null;
        if (bf != null) {
            if (TICK >= bf[0]) {
                BFLASH.remove(ownerId);
            } else if (victim.isAlive()) {
                int fl = skill(owner, "flash");
                if (ThreadLocalRandom.current().nextDouble() < 0.30 + 0.05 * fl + 0.04 * bf[1]) {
                    bf[1] = Math.min(6L, bf[1] + 1L);
                    chip(w, owner, victim, taken * (1.0 + 0.6 * bf[1] + 0.1 * fl) + lerp(10, 120, s.p), "Black Flash");
                    particles(w, ParticleTypes.SQUID_INK, mid(victim), 40, 0.4, 0.3);
                    ring(w, ParticleTypes.CRIT, pos(victim).add(0, 0.8, 0), 2.0, 20);
                    sound(w, pos(victim), SoundEvents.ENTITY_LIGHTNING_BOLT_IMPACT, 1.0f, 1.8f);
                    bar(owner, "BLACK FLASH x" + bf[1] + "!", Formatting.DARK_PURPLE);
                } else {
                    bf[1] = Math.max(0L, bf[1] - 1L);
                }
            }
        }

        // Time Stop bookkeeping
        if (TS_OWNERS.contains(ownerId) && FROZEN_GLOBAL.contains(victim.getUuid())) {
            STORED.merge(victim.getUuid(), taken, Float::sum);
        }
        if (melee && TS_ONEHIT.contains(ownerId)) {
            int left = TS_STRIKES.merge(ownerId, -1, Integer::sum);
            if (left <= 0) {
                cancelActives(ownerId, "Time Stop");
                bar(owner, "Time resumes!", Formatting.AQUA);
            }
        }

        // Mark bonus damage (owner and owner's allies)
        if (victim.isAlive() && isMarked(ownerId, victim.getUuid())) {
            double exposure = 1.0 + 0.15 * skill(owner, "exposure");
            chip(w, owner, victim, (taken * lerp(0.2, 0.6, s.p) + lerp(2, 30, s.p)
                    + victim.getMaxHealth() * lerp(0.002, 0.01, s.p)) * exposure, "Mark");
            if (victim.isAlive()) {
                double threshold = lerp(0.10, 0.35, s.p);
                if (s.p > 0 && victim.getHealth() / victim.getMaxHealth() < threshold) {
                    chip(w, owner, victim, lerp(0, 120, s.p), "Mark Finisher");
                    w.spawnParticles(ParticleTypes.CRIT, victim.getX(), victim.getBodyY(0.5), victim.getZ(),
                            25, 0.4, 0.5, 0.4, 0.3);
                }
            }
        }

        int cond = skill(owner, "conductor");
        if (melee && pw == Power.SURGE && cond > 0 && surgeOf(owner) != null) {
            Set<UUID> seen = new HashSet<>();
            seen.add(victim.getUuid());
            LivingEntity cur = victim;
            double arc = taken * 0.5 + lerp(4, 40, s.p);
            for (int j = 0; j < 1 + cond; j++) {
                LivingEntity nx = nearestFoe(owner, w, mid(cur), 9, seen);
                if (nx == null) break;
                zap(w, mid(cur), mid(nx));
                chip(w, owner, nx, arc, "Conductor");
                seen.add(nx.getUuid());
                cur = nx;
                arc *= 1.1;
            }
        }

        if (melee && pw == Power.MARK && victim.isAlive() && !isMarked(ownerId, victim.getUuid())) {
            MARKS.computeIfAbsent(ownerId, k -> new HashMap<>()).put(victim.getUuid(), TICK + 100);
            fx(victim, StatusEffects.GLOWING, 1, 100);
        }

        if (!melee || pw == null) return;
        switch (pw) {
            case FIREBALL -> victim.setOnFireFor(4 + (int) (6 * s.p));
            case LEECH -> {
                double frac = LIFESTEAL_UNTIL.getOrDefault(ownerId, 0L) > TICK ? 1.0 : lerp(0.10, 0.35, s.p);
                owner.heal((float) (taken * frac));
            }
            case SURGE -> {
                int arcs = 0;
                Vec3d vc = mid(victim);
                for (LivingEntity e : foesAt(owner, w, vc, 7.0)) {
                    if (e == victim) continue;
                    zap(w, vc, mid(e));
                    chip(w, owner, e, lerp(2, 30, s.p) + taken * 0.3, "Static Arc");
                    if (++arcs >= 2) break;
                }
            }
            default -> { }
        }
    }

    private static boolean isMarked(UUID ownerId, UUID victim) {
        Map<UUID, Long> m = MARKS.get(ownerId);
        if (m == null) return false;
        Long end = m.get(victim);
        return end != null && TICK < end;
    }

    // ----------------------------------------------------------------- triggers

    private static ActionResult tryTrigger(PlayerEntity player, World world, Hand hand) {
        if (world.isClient() || !(player instanceof ServerPlayerEntity sp)) return ActionResult.PASS;
        ItemStack star0 = sp.getStackInHand(hand);
        if (star0.isOf(Items.NETHER_STAR) && world instanceof ServerWorld sw0) {
            // a Nether Star used near the sleeping axolotl is for the axolotl, never a power change
            MobEntity ax = nearbyFinal(sw0, sp, 16.0);
            if (ax != null) return axoAscend(sp, sw0, ax, star0);
        }
        Power pw = getPower(sp);
        if (pw == null) return ActionResult.PASS;
        ItemStack stack = sp.getStackInHand(hand);
        if (stack.isOf(Items.NETHER_STAR)) {
            useNetherStar(sp, stack);
            return ActionResult.SUCCESS;
        }
        if (!stack.isOf(pw.item)) return ActionResult.PASS;
        if (sp.isSneaking()) {
            if (GLOCK.contains(sp.getUuid())) activate(sp, pw);
            else if (!sp.isOnGround()) cycleReady(sp, pw);
            else cycleSmart(sp, pw);
        } else if (isCombo(sp)) {
            comboCast(sp, pw);
        } else {
            activate(sp, pw);
        }
        return ActionResult.SUCCESS; // cancels vanilla interaction; the item is NOT consumed
    }

    private static List<Ability> unlocked(Power pw, Scale s) {
        List<Ability> out = new ArrayList<>();
        for (Ability a : KITS.get(pw)) {
            if (s.day >= a.day()) out.add(a);
        }
        return out;
    }

    private static int unlockedCount(Power pw, Scale s) {
        return unlocked(pw, s).size();
    }

    private static long[] readyArr(UUID id) {
        return READY.computeIfAbsent(id, k -> new long[16]);
    }

    private static void announceSelection(ServerPlayerEntity p, List<Ability> list, int idx) {
        p.sendMessage(Text.literal("Ability: ").formatted(Formatting.YELLOW)
                .append(Text.literal(dispName(p, list.get(idx))).formatted(Formatting.GOLD, Formatting.BOLD))
                .append(Text.literal("  (#" + (getPower(p) == null ? idx + 1 : abNum(getPower(p), list.get(idx))) + ")").formatted(Formatting.GRAY))
                .append(readyTag(p, list.get(idx))), true);
    }

    private static void cycle(ServerPlayerEntity pl, Power power) {
        Scale s = scaleFor(pl);
        List<Ability> list = unlocked(power, s);
        int next = (SELECTED.getOrDefault(pl.getUuid(), 0) + 1) % list.size();
        SELECTED.put(pl.getUuid(), next);
        announceSelection(pl, list, next);
    }

    private static int cdTicks(LivingEntity o, Ability a, double p) {
        if (a.cd0() <= 0 && a.cd1() <= 0) return 0;
        if (a.name().equals("Pocket Dimension") && POCKET_REL.remove(o.getUuid())) return ticks(3);
        double burdenCd = POCKET.isEmpty() ? 0.0 : pocketBurden(o.getUuid(), p);
        double sec = lerp(a.cd0(), a.cd1(), p) * (1.0 - 0.05 * skill(o, "haste")) * cdNodeMul(o, a) * (1.0 + 1.5 * burdenCd);
        return Math.max(1, ticks(sec));
    }

    private static boolean activate(ServerPlayerEntity pl, Power power) {
        if (FROZEN_GLOBAL.contains(pl.getUuid())) {
            bar(pl, "You are frozen in time and cannot use your power!", Formatting.AQUA);
            return false;
        }
        ServerWorld w = (ServerWorld) pl.getEntityWorld();
        Scale s = scaleFor(pl);
        List<Ability> list = unlocked(power, s);
        int sel = Math.min(SELECTED.getOrDefault(pl.getUuid(), 0), list.size() - 1);
        Ability a = list.get(sel);
        int slot = KITS.get(power).indexOf(a);
        long[] ready = readyArr(pl.getUuid());
        long remaining = ready[slot] - TICK;
        if (remaining > 0) {
            bar(pl, dispName(pl, a) + " cooldown: " + fmt(remaining), Formatting.RED);
            return false;
        }
        String needNode = SKILL_GATED.get(a.name());
        if (needNode != null && skill(pl, needNode) < 1) {
            bar(pl, a.name() + " is locked. Buy the " + needNode + " skill (/power skills) to unlock it.", Formatting.RED);
            return false;
        }
        boolean ok = a.cast().run(pl, w, s);
        if (ok) {
            maybeQuip(pl, power);
            if (!a.name().equals("Encore")) LAST_CAST.put(pl.getUuid(), a);
            ready[slot] = TICK + cdTicks(pl, a, s.p);
            if (skill(pl, "haste") >= 3 && ThreadLocalRandom.current().nextDouble() < 0.12) {
                ready[slot] = TICK + 20;
                bar(pl, "Haste surge! " + a.name() + " is ready again.", Formatting.AQUA);
            }
        }
        return ok;
    }

    private static void recall(ServerPlayerEntity pl) {
        Power pw = getPower(pl);
        if (pw == null) return;
        ServerWorld w = (ServerWorld) pl.getEntityWorld();
        MinecraftServer server = w.getServer();
        UUID id = pl.getUuid();
        if (pw == Power.JOHNNY) {
            recallJohnny(pl, w, scaleFor(pl));
            return;
        }
        if (pw == Power.FIREBALL) {
            int n = detonateAll(server, id);
            if (n > 0) {
                bar(pl, "Detonated " + n + " fireball(s).", Formatting.GOLD);
                return;
            }
        }
        int n = cancelActives(id, null);
        bar(pl, n > 0 ? "Power recalled." : "Nothing active to recall.", n > 0 ? Formatting.AQUA : Formatting.GRAY);
    }

    // ------------------------------------------------------------------ active

    private static void startActive(LivingEntity owner, ServerWorld w, String label, int durationTicks,
                                    TickFn fn, Runnable end) {
        int dl = durationTicks + (int) (durationTicks * 0.1 * skill(owner, "duration"));
        ACTIVES.add(new Active(owner.getUuid(), w, label, TICK, TICK + dl, fn, end));
    }

    private static int cancelActives(UUID owner, String label) {
        int n = 0;
        for (Active a : new ArrayList<>(ACTIVES)) {
            if (!a.owner.equals(owner)) continue;
            if (label != null && !a.label.equals(label)) continue;
            try {
                a.end.run();
            } catch (Exception ex) {
                LOGGER.error("Power cleanup failed ({})", a.label, ex);
            }
            ACTIVES.remove(a);
            n++;
        }
        return n;
    }

    private static void tickActives(MinecraftServer server) {
        if (ACTIVES.isEmpty()) return;
        for (Active a : new ArrayList<>(ACTIVES)) {
            if (!ACTIVES.contains(a)) continue;
            Entity oe = findEntity(server, a.owner);
            boolean done = !(oe instanceof LivingEntity) || !oe.isAlive() || oe.getEntityWorld() != a.world
                    || TICK >= a.endTick;
            if (!done) {
                try {
                    a.fn.tick((LivingEntity) oe, a.world, TICK - a.startTick);
                } catch (Exception ex) {
                    LOGGER.error("Power tick failed ({})", a.label, ex);
                    done = true;
                }
            }
            if (done) {
                try {
                    a.end.run();
                } catch (Exception ex) {
                    LOGGER.error("Power cleanup failed ({})", a.label, ex);
                }
                ACTIVES.remove(a);
            }
        }
    }

    private static void applyRevives(MinecraftServer server) {
        if (REVIVE_HEALTH.isEmpty()) return;
        for (Map.Entry<UUID, Float> en : new ArrayList<>(REVIVE_HEALTH.entrySet())) {
            ServerPlayerEntity sp = server.getPlayerManager().getPlayer(en.getKey());
            if (sp != null && sp.isAlive()) sp.setHealth(Math.min(sp.getMaxHealth(), en.getValue()));
        }
        REVIVE_HEALTH.clear();
    }

    private static void tickHud(MinecraftServer server) {
        for (ServerPlayerEntity sp : server.getPlayerManager().getPlayerList()) {
            Scale s = scaleFor(sp);
            Power pw = getPower(sp);
            if (pw == null) continue;
            boolean holding = sp.getMainHandStack().isOf(pw.item) || sp.getOffHandStack().isOf(pw.item);
            List<Active> mine = new ArrayList<>();
            for (Active a : ACTIVES) {
                if (a.owner.equals(sp.getUuid())) mine.add(a);
            }
            if (!holding && mine.isEmpty()) continue;

            if (holding && sp.isSneaking() && !Boolean.TRUE.equals(sp.getAttached(GEST_OFF_ATTACHMENT))) {
                List<Ability> gl = unlocked(pw, s);
                Ability ga = gl.get(Math.min(SELECTED.getOrDefault(sp.getUuid(), 0), gl.size() - 1));
                long gcd = readyArr(sp.getUuid())[KITS.get(pw).indexOf(ga)] - TICK;
                MutableText gt = Text.literal("");
                if (GLOCK.contains(sp.getUuid())) {
                    gt.append(Text.literal("[" + dispName(sp, ga) + "] ").formatted(Formatting.GOLD, Formatting.BOLD));
                    gt.append(gcd > 0 ? Text.literal(fmt(gcd)).formatted(Formatting.RED) : Text.literal("READY - right-click to cast").formatted(Formatting.GREEN));
                } else {
                    gt.append(Text.literal("FLICK: U1 UR2 R3 DR4 D5 DL6 L7 UL8 | BIG flick U9 D10 ").formatted(Formatting.AQUA));
                    gt.append(Text.literal("| " + shortName(dispName(sp, ga))).formatted(Formatting.GOLD));
                }
                sp.sendMessage(gt, true);
                continue;
            }

            List<Ability> list = unlocked(pw, s);
            int sel = Math.min(SELECTED.getOrDefault(sp.getUuid(), 0), list.size() - 1);
            Ability a = list.get(sel);
            int slot = KITS.get(pw).indexOf(a);
            long cd = readyArr(sp.getUuid())[slot] - TICK;

            MutableText t = Text.literal("");
            int nl = list.size();
            if (nl > 1) {
                t.append(hudAb(sp, pw, list.get((sel - 1 + nl) % nl), false));
                t.append(Text.literal(" < ").formatted(Formatting.DARK_GRAY));
            }
            t.append(hudAb(sp, pw, a, true));
            if (nl > 1) {
                t.append(Text.literal(" > ").formatted(Formatting.DARK_GRAY));
                t.append(hudAb(sp, pw, list.get((sel + 1) % nl), false));
            }
            if (cd <= 0) t.append(Text.literal(" READY").formatted(Formatting.GREEN));
            if (isCombo(sp)) t.append(Text.literal(" COMBO").formatted(Formatting.LIGHT_PURPLE, Formatting.BOLD));
            if (pw == Power.GRAVITY) {
                int en = (int) Math.round(INF_ENERGY.getOrDefault(sp.getUuid(), 100.0));
                t.append(Text.literal(" | ").formatted(Formatting.DARK_GRAY));
                t.append(Text.literal((INF_ON.contains(sp.getUuid()) ? "Infinity ON " : "Infinity ") + en + "%")
                        .formatted(INF_ON.contains(sp.getUuid()) ? Formatting.AQUA : Formatting.GRAY));
            }
            if (pw == Power.GRAVITY && altMode(sp)) {
                t.append(Text.literal(" | PUSH").formatted(Formatting.LIGHT_PURPLE));
            }
            for (Active act : mine) {
                t.append(Text.literal(" | ").formatted(Formatting.DARK_GRAY));
                t.append(Text.literal(act.label + " " + fmt(act.endTick - TICK)).formatted(Formatting.AQUA));
            }
            List<Pocketed> pk = POCKET.get(sp.getUuid());
            if (pk != null && !pk.isEmpty()) {
                t.append(Text.literal(" | ").formatted(Formatting.DARK_GRAY));
                t.append(Text.literal("Pocket " + pk.size() + " (" + Math.round(pocketBurden(sp.getUuid(), s.p) * 100) + "% burden)").formatted(Formatting.LIGHT_PURPLE));
            }
            sp.sendMessage(t, true);
        }
    }

    // ------------------------------------------------------------ passives/ticks

    private static void applyPassive(LivingEntity e, ServerWorld w, Power pw, double p) {
        switch (pw) {
            case FIREBALL -> fx(e, StatusEffects.FIRE_RESISTANCE, 1, 60);
            case JOHNNY -> {
                if (e instanceof ServerPlayerEntity sp) {
                    MobEntity j = findJohnny(w.getServer(), sp.getUuid());
                    if (j != null && j.isAlive()) {
                        int amt = lerpI(2, 8, p);
                        for (EquipmentSlot sl : new EquipmentSlot[]{EquipmentSlot.HEAD, EquipmentSlot.CHEST, EquipmentSlot.LEGS,
                                EquipmentSlot.FEET, EquipmentSlot.MAINHAND, EquipmentSlot.OFFHAND}) {
                            ItemStack st = sp.getEquippedStack(sl);
                            if (!st.isEmpty() && st.isDamageable() && st.getDamage() > 0) st.setDamage(Math.max(0, st.getDamage() - amt));
                        }
                    }
                }
            }
            case TIMESTOP -> fx(e, StatusEffects.HASTE, lerpI(1, 3, p), 60);
            case DOMAIN -> {
                fx(e, StatusEffects.NIGHT_VISION, 1, 260);
                if (w.getLightLevel(e.getBlockPos()) <= 6) {
                    fx(e, StatusEffects.SPEED, lerpI(1, 3, p), 60);
                    fx(e, StatusEffects.STRENGTH, lerpI(1, 3, p), 60);
                }
            }
            case BLINK -> fx(e, StatusEffects.SPEED, lerpI(1, 2, p), 60);
            case MARK -> {
                fx(e, StatusEffects.NIGHT_VISION, 1, 260);
                for (LivingEntity x : foes(e, w, 30)) {
                    if (x.getHealth() < x.getMaxHealth() * 0.3f) fx(x, StatusEffects.GLOWING, 1, 100);
                }
            }
            case SURGE -> fx(e, StatusEffects.SPEED, lerpI(1, 3, p), 60);
            default -> { }
        }
    }

    private static void tickPassives(MinecraftServer server) {
        Scale s = scale(server);
        double p = s.p;
        for (Map<UUID, Long> m : MARKS.values()) m.values().removeIf(end -> TICK >= end);
        MARKS.values().removeIf(Map::isEmpty);
        if (TICK % 400 == 0) {
            CONTACT_CD.values().removeIf(end -> end < TICK);
            HIT_TICK.values().removeIf(ht -> TICK - ht > 100);
            HIT_OWNER.keySet().removeIf(k -> !HIT_TICK.containsKey(k));
        }
        if (TICK % 200 == 0) {
            WEIGHED.values().removeIf(end -> end < TICK);
            WEIGHT_BONUS.keySet().removeIf(k -> !WEIGHED.containsKey(k));
        }

        for (ServerPlayerEntity sp : server.getPlayerManager().getPlayerList()) {
            Power pw = getPower(sp);
            if (pw == null || !sp.isAlive() || sp.isSpectator()) continue;
            ServerWorld w = (ServerWorld) sp.getEntityWorld();
            applyPassive(sp, w, pw, p);
            Map<String, Integer> sk = skillsMap(sp);
            int vit = sk.getOrDefault("vitality", 0);
            int rec = sk.getOrDefault("recovery", 0);
            if (vit > 0) fx(sp, StatusEffects.HEALTH_BOOST, vit, 120);
            if (rec > 0) fx(sp, StatusEffects.REGENERATION, (rec + 1) / 2, 60);
            milestonePassives(sp, sk);
            if (pw == Power.BLINK && sk.getOrDefault("impact", 0) > 0) contactDamage(sp, w, p, sk.get("impact"));
        }
    }

    private static void tickProjectiles(MinecraftServer server) {
        for (ServerPlayerEntity sp : server.getPlayerManager().getPlayerList()) {
            if (getPower(sp) != Power.TIMESTOP || !sp.isAlive()) continue;
            ServerWorld w = (ServerWorld) sp.getEntityWorld();
            for (ProjectileEntity pr : w.getEntitiesByClass(ProjectileEntity.class,
                    Box.of(pos(sp), 14, 14, 14),
                    x -> x.getOwner() != sp && !FROZEN_GLOBAL.contains(x.getUuid())
                            && x.squaredDistanceTo(sp) < 49)) {
                Vec3d v = pr.getVelocity();
                if (v.lengthSquared() > 0.09) pr.setVelocity(v.multiply(0.55));
            }
        }
    }

    private static void tickHistory(MinecraftServer server) {
        for (ServerPlayerEntity sp : server.getPlayerManager().getPlayerList()) {
            if (getPower(sp) != Power.REWIND || !sp.isAlive()) continue;
            Deque<Snap> d = HISTORY.computeIfAbsent(sp.getUuid(), k -> new ArrayDeque<>());
            d.addLast(new Snap(pos(sp), sp.getHealth(), (ServerWorld) sp.getEntityWorld()));
            while (d.size() > 14) d.pollFirst();
        }
    }

    private static void tickUnlocks(MinecraftServer server) {
        for (ServerPlayerEntity sp : server.getPlayerManager().getPlayerList()) {
            Scale s = scaleFor(sp);
            Power pw = getPower(sp);
            if (pw == null) continue;
            UUID id = sp.getUuid();
            List<Ability> list = unlocked(pw, s);
            Integer seen = UNLOCK_SEEN.get(id);
            if (seen == null || list.size() < seen) {
                UNLOCK_SEEN.put(id, list.size());
                continue;
            }
            if (list.size() > seen) {
                for (int i = seen; i < list.size(); i++) {
                    Ability a = list.get(i);
                    sp.sendMessage(Text.literal("NEW ABILITY UNLOCKED: ").formatted(Formatting.GOLD, Formatting.BOLD)
                            .append(Text.literal(a.name()).formatted(Formatting.AQUA, Formatting.BOLD))
                            .append(Text.literal(" - " + a.desc()).formatted(Formatting.GRAY)), false);
                    sp.sendMessage(Text.literal("Sneak + right-click your item to select it. You may also have a new skill point (/power skills).")
                            .formatted(Formatting.DARK_GRAY), false);
                    ServerWorld w = (ServerWorld) sp.getEntityWorld();
                    sound(w, pos(sp), SoundEvents.ENTITY_PLAYER_LEVELUP, 1.0f, 0.8f);
                    particles(w, ParticleTypes.TOTEM_OF_UNDYING, pos(sp).add(0, 1, 0), 40, 0.5, 0.3);
                }
                UNLOCK_SEEN.put(id, list.size());
            }
        }
    }

    // ---------------------------------------------------------------- infinity

    private static void toggleInfinity(ServerPlayerEntity p) {
        UUID id = p.getUuid();
        if (INF_ON.contains(id)) {
            INF_ON.remove(id);
            bar(p, "Infinity: OFF", Formatting.GRAY);
            return;
        }
        if (INF_LOCK.getOrDefault(id, 0L) > TICK) {
            bar(p, "Infinity is recharging...", Formatting.RED);
            return;
        }
        if (INF_ENERGY.getOrDefault(id, 100.0) < 15.0) {
            bar(p, "Not enough Infinity energy.", Formatting.RED);
            return;
        }
        INF_ON.add(id);
        bar(p, "Infinity: ON", Formatting.AQUA);
    }

    private static void infDrain(UUID id, double amt) {
        INF_ENERGY.put(id, Math.max(0.0, INF_ENERGY.getOrDefault(id, 100.0) - amt));
    }

    private static void tickInfinity(MinecraftServer server) {
        Scale s = scale(server);
        for (ServerPlayerEntity sp : server.getPlayerManager().getPlayerList()) {
            if (getPower(sp) != Power.GRAVITY) continue;
            UUID id = sp.getUuid();
            double en = INF_ENERGY.getOrDefault(id, 100.0);
            if (!INF_ON.contains(id)) {
                if (en < 100.0) INF_ENERGY.put(id, Math.min(100.0, en + 0.8));
                continue;
            }
            if (!sp.isAlive()) {
                INF_ON.remove(id);
                continue;
            }
            ServerWorld w = (ServerWorld) sp.getEntityWorld();
            double r = lerp(3.5, 6.0, s.p);
            Vec3d c = pos(sp).add(0, 1, 0);
            infDrain(id, 0.2);

            for (ProjectileEntity pr : w.getEntitiesByClass(ProjectileEntity.class, Box.of(c, r * 2 + 4, r * 2 + 4, r * 2 + 4),
                    x -> x.getOwner() != sp && !FROZEN_GLOBAL.contains(x.getUuid()))) {
                Vec3d away = pos(pr).subtract(c);
                if (away.length() > r) continue;
                away = away.lengthSquared() < 1.0E-4 ? new Vec3d(0, 0.3, 0) : away.normalize();
                pr.setVelocity(away.multiply(0.4));
                infDrain(id, 1.5);
                particles(w, ParticleTypes.END_ROD, pos(pr), 4, 0.1, 0.02);
            }
            for (LivingEntity e : w.getEntitiesByClass(LivingEntity.class, Box.of(c, r * 2, r * 2, r * 2),
                    x -> x != sp && x.isAlive() && !x.isSpectator() && !isAlly(sp, x)
                            && !FROZEN_GLOBAL.contains(x.getUuid()) && x.squaredDistanceTo(c) <= r * r)) {
                Vec3d away = mid(e).subtract(c);
                away = away.lengthSquared() < 1.0E-4 ? new Vec3d(0, 0, 1) : away.normalize();
                push(e, new Vec3d(away.x * 0.35, 0.05, away.z * 0.35));
                infDrain(id, 0.35);
            }
            if (TICK % 10 == 0) ring(w, ParticleTypes.END_ROD, c, r, 24);

            if (INF_ENERGY.getOrDefault(id, 100.0) <= 0.0) {
                INF_ON.remove(id);
                INF_LOCK.put(id, TICK + ticks(4));
                bar(sp, "Infinity broke! Recharging...", Formatting.RED);
                sound(w, pos(sp), SoundEvents.BLOCK_GLASS_BREAK, 1.0f, 0.8f);
            }
        }
    }

    // ------------------------------------------------------------------- guide

    private static void sendGuide(ServerPlayerEntity p, Power pw) {
        Scale s = scaleFor(p);
        p.sendMessage(Text.literal("=== " + pw.display + " ===").formatted(Formatting.GOLD, Formatting.BOLD), false);
        p.sendMessage(Text.literal("Use: ").formatted(Formatting.YELLOW)
                .append(Text.literal("hold ").formatted(Formatting.GRAY))
                .append(pw.item.getName().copy().formatted(Formatting.AQUA))
                .append(Text.literal(" and right-click to cast. Sneak + right-click cycles abilities.")
                        .formatted(Formatting.GRAY)), false);
        String[] passive = PASSIVES.get(pw);
        p.sendMessage(Text.literal("Passive - " + passive[0] + ": ").formatted(Formatting.GREEN)
                .append(Text.literal(passive[1]).formatted(Formatting.GRAY)), false);
        for (Ability a : KITS.get(pw)) {
            if (s.day >= a.day()) {
                p.sendMessage(Text.literal("- " + a.name() + ": ").formatted(Formatting.AQUA)
                        .append(Text.literal(a.desc()).formatted(Formatting.GRAY)), false);
            } else {
                p.sendMessage(Text.literal("- ??? : unlocks on day " + a.day()).formatted(Formatting.DARK_GRAY), false);
            }
        }
        p.sendMessage(Text.literal("Everything in combat is done with your item. Out of combat: /power abilities (live numbers for each ability), /power stats, /power skills (skill tree), /power target <all|mobs|players> (who your powers hit; set it to mobs for solo play), /power info.")
                .formatted(Formatting.DARK_AQUA), false);
        p.sendMessage(Text.literal("Everything grows stronger as the world's days pass. Use a Nether Star to change your power (refunds skill points). Glowing boss creatures carry powers of their own.")
                .formatted(Formatting.DARK_AQUA), false);
    }

    // ======================================================================
    // 1. FIREBALL
    // ======================================================================

    private static boolean fbPrimary(LivingEntity o, ServerWorld w, Scale s) {
        double p = s.p;
        // using it again while fireballs are still flying detonates them for free
        for (Fb f : FIREBALLS) {
            if (f.owner().equals(o.getUuid()) && !f.entity().isRemoved()) {
                int n = detonateAll(w.getServer(), o.getUuid());
                bar(o, "Detonated " + n + " fireball(s).", Formatting.GOLD);
                return false;
            }
        }
        double radius = lerp(4.0, 12.0, p) * (1.0 + 0.3 * skill(o, "nuke"));
        Vec3d look = o.getRotationVec(1.0F);
        launchFireball(o, w, look, radius);
        if (p >= 0.15) {
            launchFireball(o, w, look.rotateY((float) Math.toRadians(14)), radius * 0.75);
            launchFireball(o, w, look.rotateY((float) Math.toRadians(-14)), radius * 0.75);
        }
        int bn = skill(o, "barrage");
        int extra = bn * 2 + (bn >= 5 ? 4 : (bn >= 3 ? 2 : 0));
        for (int i = 0; i < extra; i++) {
            double ang = (i % 2 == 0 ? 1 : -1) * Math.toRadians(5 + 4 * (i / 2 + 1));
            launchFireball(o, w, look.rotateY((float) ang), radius * 0.5);
        }
        int d = ticks(3);
        fx(o, StatusEffects.RESISTANCE, 5, d);
        fx(o, StatusEffects.FIRE_RESISTANCE, 1, d);
        sound(w, pos(o), SoundEvents.ENTITY_BLAZE_SHOOT, 1.0f, 0.8f);
        return true;
    }

    private static void launchFireball(LivingEntity o, ServerWorld w, Vec3d dir, double radius) {
        // Vanilla explosion power 0: no block damage and no fires. detonate() does the real (entity-only) blast.
        FireballEntity fb = new FireballEntity(w, o, dir, 0);
        fb.setVelocity(dir.normalize().multiply(2.6)); // vanilla fireballs start very slowly
        fb.setPosition(o.getEyePos().add(dir.multiply(1.5)));
        w.spawnEntity(fb);
        FIREBALLS.add(new Fb(fb, o.getUuid(), radius));
    }

    private static void tickFireballs(MinecraftServer server) {
        if (FIREBALLS.isEmpty()) return;
        for (Fb fb : new ArrayList<>(FIREBALLS)) {
            FireballEntity e = fb.entity();
            if (e.isRemoved()) {
                Entity.RemovalReason r = e.getRemovalReason();
                if (r == Entity.RemovalReason.DISCARDED || r == Entity.RemovalReason.KILLED) {
                    if (e.getEntityWorld() instanceof ServerWorld w) detonate(server, w, fb, pos(e));
                }
                FIREBALLS.remove(fb);
            } else if (e.age > 400) {
                e.discard();
            } else if (e.age % 2 == 0 && e.getEntityWorld() instanceof ServerWorld tw) {
                tw.spawnParticles(ParticleTypes.FLAME, e.getX(), e.getY(), e.getZ(), 3, 0.15, 0.15, 0.15, 0.01);
            }
        }
    }

    private static int detonateAll(MinecraftServer server, UUID ownerId) {
        int n = 0;
        for (Fb fb : new ArrayList<>(FIREBALLS)) {
            if (!fb.owner().equals(ownerId)) continue;
            FIREBALLS.remove(fb);
            FireballEntity e = fb.entity();
            if (e.isRemoved()) continue;
            if (e.getEntityWorld() instanceof ServerWorld w) detonate(server, w, fb, pos(e));
            e.discard();
            n++;
        }
        return n;
    }

    private static void detonate(MinecraftServer server, ServerWorld w, Fb fb, Vec3d c) {
        Entity oe = findEntity(server, fb.owner());
        double radius = fb.radius();
        if (oe instanceof LivingEntity owner) {
            double p = pOf(owner, w);
            int nuke = skill(owner, "nuke");
            double nm = 1.0 + 0.25 * nuke;
            {
                final Vec3d cc = c;
                final double rad = radius * (nuke >= 4 ? 0.6 : 0.4);
                startActive(owner, w, "Firestorm", nuke >= 4 ? 60 : 40, (ow, wd, el) -> {
                    if (el % 10 != 0) return;
                    for (LivingEntity t2 : foesAt(ow, wd, cc, rad)) {
                        if (isTough(t2)) {
                            hurt(wd, ow, t2, lerp(5, 30, pOf(ow, wd)) + 0.004 * effMax(t2), "Firestorm");
                        } else {
                            hurtP(wd, ow, t2, lerp(5, 30, pOf(ow, wd)), 0.015, "Firestorm");
                        }
                        t2.setOnFireFor(3);
                    }
                    wd.spawnParticles(ParticleTypes.FLAME, cc.x, cc.y + 0.5, cc.z, 40, rad * 0.4, 0.3, rad * 0.4, 0.02);
                }, () -> {});
            }
            for (LivingEntity t : foesAt(owner, w, c, radius)) {
                if (nuke >= 3 && purge(w, owner, t, 30.0 * nuke, "Nuke")) continue;
                double d = mid(t).distanceTo(c);
                if (isTough(t)) {
                    // bosses and giants: no cap. Only a dead-on, close-range hit with a maxed Nuke can one-shot; edge blasts are modest.
                    double f2 = Math.max(0.15, 1.0 - d / radius);
                    double burn2 = t.isOnFire() ? 1.25 : 1.0;
                    double want = d <= 2.2
                            ? lerp(30, 150, p) + lerp(0.12, 0.40, p) * (1.0 + 0.3 * nuke) * effMax(t)
                            : lerp(14, 90, p) * f2 * nm * burn2 + lerp(0.02, 0.08, p) * f2 * nm * burn2 * effMax(t);
                    hurt(w, owner, t, want, "Fireball Blast");
                    if (t.isAlive()) t.setOnFireFor(5 + skill(owner, "cinder"));
                    continue;
                }
                if (d <= 2.2) {
                    execute(w, owner, t, "Fireball");
                } else {
                    double f = Math.max(0.15, 1.0 - d / radius);
                    double burn = t.isOnFire() ? 1.25 : 1.0;
                    hurtP(w, owner, t, lerp(14, 90, p) * f * nm * burn, lerp(0.05, 0.2, p) * f * nm * burn, "Fireball Blast");
                    if (t.isAlive()) t.setOnFireFor(5 + skill(owner, "cinder"));
                }
            }
        }
        w.spawnParticles(ParticleTypes.EXPLOSION_EMITTER, c.x, c.y, c.z,
                Math.min(10, 1 + (int) (radius / 2)), radius * 0.25, radius * 0.1, radius * 0.25, 0.0);
        w.spawnParticles(ParticleTypes.FLAME, c.x, c.y, c.z, 60, radius * 0.2, radius * 0.1, radius * 0.2, 0.1);
        sound(w, c, SoundEvents.ENTITY_GENERIC_EXPLODE.value(), 1.5f, 0.9f);
    }

    private static boolean fbBurst(LivingEntity o, ServerWorld w, Scale s) {
        double p = s.p;
        double r = lerp(7, 15, p);
        Vec3d c = pos(o);
        for (LivingEntity e : foesAt(o, w, c, r)) {
            hurtP(w, o, e, lerp(12, 85, p), lerp(0.03, 0.12, p), "Flame Burst");
            if (e.isAlive()) {
                e.setOnFireFor(8);
                pushAway(e, c, 1.2);
            }
        }
        ring(w, ParticleTypes.FLAME, c.add(0, 0.5, 0), r, 60);
        ring(w, ParticleTypes.FLAME, c.add(0, 1.5, 0), r * 0.6, 40);
        particles(w, ParticleTypes.EXPLOSION, c.add(0, 1, 0), 4, 1.5, 0.0);
        sound(w, c, SoundEvents.ENTITY_GENERIC_EXPLODE.value(), 1.2f, 1.1f);
        return true;
    }

    private static void meteorImpact(ServerWorld w, LivingEntity o, Vec3d at, double br, double flat, double frac) {
        for (double y = 0; y <= 25; y += 2.5) {
            w.spawnParticles(ParticleTypes.FLAME, at.x, at.y + y, at.z, 3, 0.2, 0.2, 0.2, 0.02);
        }
        for (LivingEntity e : foesAt(o, w, at, br)) {
            hurtP(w, o, e, flat, frac, "Meteor");
            if (e.isAlive()) e.setOnFireFor(6);
        }
        w.spawnParticles(ParticleTypes.EXPLOSION, at.x, at.y + 0.5, at.z, 3, br * 0.3, 0.3, br * 0.3, 0.0);
        sound(w, at, SoundEvents.ENTITY_GENERIC_EXPLODE.value(), 1.0f, 0.8f);
    }

    private static boolean fbMeteors(LivingEntity o, ServerWorld w, Scale s) {
        double p = s.p;
        Vec3d target = lookPoint(o, w, 60);
        double area = lerp(8, 20, p);
        double br = lerp(2.5, 5, p);
        double flat = lerp(6, 40, p);
        double frac = lerp(0.01, 0.05, p);
        int dur = ticks(lerp(4, 7, p));
        sound(w, pos(o), SoundEvents.ENTITY_BLAZE_SHOOT, 1.2f, 0.5f);
        startActive(o, w, "Meteors", dur, (owner, world, el) -> {
            if (el % 4 != 0) return;
            ThreadLocalRandom rnd = ThreadLocalRandom.current();
            Vec3d at = new Vec3d(target.x + (rnd.nextDouble() * 2 - 1) * area, target.y,
                    target.z + (rnd.nextDouble() * 2 - 1) * area);
            meteorImpact(world, owner, at, br, flat, frac);
        }, () -> { });
        return true;
    }

    private static boolean fbDash(LivingEntity o, ServerWorld w, Scale s) {
        double p = s.p;
        Vec3d look = o.getRotationVec(1.0F);
        launch(o, look.multiply(lerp(2.2, 3.6, p)));
        fx(o, StatusEffects.RESISTANCE, 5, ticks(2.5));
        fx(o, StatusEffects.FIRE_RESISTANCE, 1, ticks(3));
        Set<UUID> hit = new HashSet<>();
        sound(w, pos(o), SoundEvents.ENTITY_BLAZE_SHOOT, 1.2f, 1.4f);
        startActive(o, w, "Fire Dash", 14, (owner, world, el) -> {
            Vec3d c = pos(owner).add(0, 1, 0);
            particles(world, ParticleTypes.FLAME, c, 14, 0.5, 0.05);
            for (LivingEntity e : foesAt(owner, world, c, 3.5)) {
                if (hit.add(e.getUuid())) {
                    hurtP(world, owner, e, lerp(20, 130, p), lerp(0.05, 0.15, p), "Fire Dash");
                    if (e.isAlive()) e.setOnFireFor(8);
                }
            }
        }, () -> { });
        return true;
    }

    private static boolean fbPhoenix(LivingEntity o, ServerWorld w, Scale s) {
        double p = s.p;
        UUID id = o.getUuid();
        int dur = ticks(lerp(8, 14, p));
        PHOENIX_UNTIL.put(id, TICK + dur);
        fx(o, StatusEffects.REGENERATION, 3, dur);
        fx(o, StatusEffects.STRENGTH, lerpI(3, 8, p), dur);
        fx(o, StatusEffects.SPEED, 2, dur);
        fx(o, StatusEffects.RESISTANCE, 2, dur);
        fx(o, StatusEffects.FIRE_RESISTANCE, 1, dur);
        sound(w, pos(o), SoundEvents.ENTITY_BLAZE_SHOOT, 1.0f, 0.5f);
        startActive(o, w, "Phoenix", dur, (owner, world, el) -> {
            particles(world, ParticleTypes.FLAME, pos(owner).add(0, 1, 0), 10, 0.5, 0.05);
            if (el % 10 == 0) {
                for (LivingEntity e : foes(owner, world, 7)) {
                    hurtP(world, owner, e, lerp(6, 40, p), lerp(0.02, 0.06, p), "Phoenix Flames");
                    if (e.isAlive()) e.setOnFireFor(5);
                }
            }
        }, () -> PHOENIX_UNTIL.remove(id));
        return true;
    }

    private static void phoenixRevive(ServerPlayerEntity sp, ServerWorld w) {
        UUID id = sp.getUuid();
        double p = scaleFor(sp).p;
        double radius = lerp(8, 20, p);
        PHOENIX_UNTIL.remove(id);
        sp.setHealth(sp.getMaxHealth());
        REVIVE_HEALTH.put(id, sp.getMaxHealth());
        sp.extinguish();
        clearNegatives(sp);
        fx(sp, StatusEffects.RESISTANCE, 5, ticks(3));
        for (LivingEntity e : foes(sp, w, radius)) {
            hurtP(w, sp, e, lerp(15, 100, p), lerp(0.08, 0.3, p), "Phoenix Rebirth");
            if (e.isAlive()) pushAway(e, pos(sp), 1.4);
        }
        particles(w, ParticleTypes.TOTEM_OF_UNDYING, pos(sp).add(0, 1, 0), 80, 1.0, 0.5);
        particles(w, ParticleTypes.FLAME, pos(sp).add(0, 1, 0), 80, radius * 0.2, 0.2);
        sound(w, pos(sp), SoundEvents.ITEM_TOTEM_USE, 1.2f, 1.0f);
        bar(sp, "You rise from the ashes!", Formatting.GOLD);
        cancelActives(id, "Phoenix");
    }

    private static boolean fbSupernova(LivingEntity o, ServerWorld w, Scale s) {
        double radius = 40;
        int dur = ticks(3);
        fx(o, StatusEffects.RESISTANCE, 5, dur + ticks(2));
        fx(o, StatusEffects.FIRE_RESISTANCE, 1, dur + ticks(2));
        sound(w, pos(o), SoundEvents.ENTITY_WITHER_SPAWN, 1.5f, 0.6f);
        startActive(o, w, "Supernova", dur, (owner, world, el) -> {
            Vec3d c = pos(owner).add(0, 1.5, 0);
            double shrink = Math.max(1.0, radius * 0.4 * (1.0 - (double) el / dur));
            ring(world, ParticleTypes.FLAME, c, shrink, 48);
            particles(world, ParticleTypes.END_ROD, c, 8, 1.0, 0.05);
            if (el == dur - 1) {
                for (LivingEntity e : foes(owner, world, radius)) {
                    double f = Math.max(0.4, 1.0 - e.distanceTo(owner) / radius);
                    if (f > 0.5 && purge(world, owner, e, 60, "Supernova")) continue;
                    if (isTough(e)) {
                        hurt(world, owner, e, 120 * f + 0.35 * f * effMax(e), "Supernova");
                    } else {
                        hurtP(world, owner, e, 120 * f, 0.5 * f, "Supernova");
                    }
                    if (e.isAlive()) {
                        e.setOnFireFor(10);
                        pushAway(e, pos(owner), 1.5);
                    }
                }
                world.spawnParticles(ParticleTypes.EXPLOSION_EMITTER, c.x, c.y, c.z, 20, 8.0, 2.0, 8.0, 0.0);
                ring(world, ParticleTypes.FLAME, c, radius * 0.5, 120);
                sound(world, c, SoundEvents.ENTITY_GENERIC_EXPLODE.value(), 2.0f, 0.5f);
            }
        }, () -> { });
        return true;
    }

    // ======================================================================
    // 2. SUMMONER (Johnny and friends)
    // ======================================================================

    private static MobEntity spawnAlly(LivingEntity o, ServerWorld w, EntityType<? extends MobEntity> type,
                                       Vec3d at, int lifeTicks, String role, String name) {
        MobEntity m = type.create(w, SpawnReason.MOB_SUMMONED);
        if (m == null) return null;
        m.setPosition(at.x, at.y, at.z);
        m.setYaw(o.getYaw());
        if (type == EntityType.VEX) {
            m.equipStack(EquipmentSlot.MAINHAND, new ItemStack(Items.IRON_SWORD));
        } else if (type == EntityType.PILLAGER) {
            m.equipStack(EquipmentSlot.MAINHAND, new ItemStack(Items.CROSSBOW));
        } else if (type == EntityType.VINDICATOR) {
            m.equipStack(EquipmentSlot.MAINHAND, new ItemStack(Items.IRON_AXE));
        }
        m.setCustomName(Text.literal(name));
        m.setCustomNameVisible(true);
        m.setPersistent();
        m.addCommandTag(ALLY_TAG);
        ALLY_TO_OWNER.put(m.getUuid(), o.getUuid());
        ALLY_ROLE.put(m.getUuid(), role);
        if (lifeTicks > 0) ALLY_EXPIRE.put(m.getUuid(), TICK + lifeTicks);
        w.spawnEntity(m);
        return m;
    }

    private static void statAlly(MobEntity m, double p, boolean heavy) {
        fx(m, StatusEffects.SPEED, lerpI(0, heavy ? 6 : 3, p), StatusEffectInstance.INFINITE);
        fx(m, StatusEffects.STRENGTH, lerpI(0, heavy ? 40 : 16, Math.pow(p, 1.15)), StatusEffectInstance.INFINITE);
        mulAttr(m, EntityAttributes.ATTACK_DAMAGE, lerp(0.9, 1.0, Math.min(1.0, p / 0.09)));
        fx(m, StatusEffects.RESISTANCE, lerpI(0, heavy ? 2 : 1, p), StatusEffectInstance.INFINITE);
        fx(m, StatusEffects.REGENERATION, lerpI(0, 2, p), StatusEffectInstance.INFINITE);
        fx(m, StatusEffects.HEALTH_BOOST, lerpI(0, heavy ? 12 : 7, p), StatusEffectInstance.INFINITE);
        if (p > 0.3) fx(m, StatusEffects.FIRE_RESISTANCE, 1, StatusEffectInstance.INFINITE);
        m.setHealth(m.getMaxHealth());
    }

    private static MobEntity summonRole(LivingEntity o, ServerWorld w, Scale s, EntityType<? extends MobEntity> type,
                                        String role, String name, int life, Vec3d at, boolean heavy) {
        if (!role.equals("legion")) {
            for (Map.Entry<UUID, UUID> en : new ArrayList<>(ALLY_TO_OWNER.entrySet())) {
                if (en.getValue().equals(o.getUuid()) && role.equals(ALLY_ROLE.get(en.getKey()))) {
                    removeAlly(w.getServer(), en.getKey());
                }
            }
        }
        int lifeX = life > 0 ? (int) (life * (1.0 + 0.15 * skill(o, "duration"))) : life;
        MobEntity m = spawnAlly(o, w, type, at, lifeX, role, name);
        if (m == null) return null;
        statAlly(m, s.p, heavy);
        int cmd = skill(o, "command");
        if (cmd > 0) {
            fx(m, StatusEffects.STRENGTH, lerpI(0, heavy ? 40 : 16, Math.pow(s.p, 1.15)) + (int) Math.round(2 * cmd * (0.7 + 0.3 * s.p)), StatusEffectInstance.INFINITE);
            fx(m, StatusEffects.RESISTANCE, Math.min(3, lerpI(0, heavy ? 2 : 1, s.p) + cmd / 2), StatusEffectInstance.INFINITE);
            fx(m, StatusEffects.HEALTH_BOOST, lerpI(0, heavy ? 12 : 7, s.p) + 2 * cmd, StatusEffectInstance.INFINITE);
            if (cmd >= 3) fx(m, StatusEffects.REGENERATION, 2, StatusEffectInstance.INFINITE);
            if (cmd >= 5) fx(m, StatusEffects.SPEED, 2, StatusEffectInstance.INFINITE);
            m.setHealth(m.getMaxHealth());
        }
        particles(w, ParticleTypes.CLOUD, pos(m).add(0, 1, 0), 25, 0.5, 0.05);
        return m;
    }

    private static int allyLife(LivingEntity o, double sec) {
        return o instanceof ServerPlayerEntity ? 0 : ticks(sec);
    }

    private static MobEntity summonJohnny(LivingEntity o, ServerWorld w, Scale s) {
        MobEntity j = summonRole(o, w, s, EntityType.VINDICATOR, "johnny", "Johnny",
                allyLife(o, 45), pos(o).add(1.0, 0, 0), true);
        if (j == null) return null;
        if (o instanceof ServerPlayerEntity) {
            OWNER_TO_JOHNNY.put(o.getUuid(), j.getUuid());
            JOHNNY_WANTED.add(o.getUuid());
            JOHNNY_RESPAWN.remove(o.getUuid());
        }
        sound(w, pos(o), SoundEvents.ENTITY_EVOKER_PREPARE_SUMMON, 1.0f, 1.0f);
        return j;
    }

    private static boolean jPrimary(LivingEntity o, ServerWorld w, Scale s) {
        if (o instanceof ServerPlayerEntity sp && findJohnny(w.getServer(), o.getUuid()) != null) {
            recallJohnny(sp, w, s);
            return false; // recall is free
        }
        MobEntity jj = summonJohnny(o, w, s);
        if (jj == null) return false;
        int pk0 = skill(o, "pack");
        int pk = pk0 + (pk0 >= 5 ? 2 : (pk0 >= 3 ? 1 : 0));
        for (int i = 0; i < pk; i++) {
            double ang = Math.PI * 2 * i / Math.max(1, pk);
            summonRole(o, w, s, EntityType.VINDICATOR, "legion", "Pack", ticks(30),
                    pos(o).add(Math.cos(ang) * 2.5, 0, Math.sin(ang) * 2.5), false);
        }
        return true;
    }

    private static boolean jDismiss(LivingEntity o, ServerWorld w, Scale s) {
        boolean had = OWNER_TO_JOHNNY.containsKey(o.getUuid()) || ALLY_TO_OWNER.containsValue(o.getUuid());
        dismissAll(w.getServer(), o.getUuid());
        bar(o, had ? "Johnny and your allies were dismissed." : "You have no allies to dismiss.", Formatting.GRAY);
        return false;
    }

    private static void recallJohnny(ServerPlayerEntity pl, ServerWorld w, Scale s) {
        MinecraftServer server = w.getServer();
        MobEntity j = findJohnny(server, pl.getUuid());
        if (j == null) {
            bar(pl, "Johnny is not summoned.", Formatting.GRAY);
            return;
        }
        if (j.getEntityWorld() == w) {
            j.getNavigation().stop();
            j.refreshPositionAfterTeleport(pl.getX(), pl.getY(), pl.getZ());
            particles(w, ParticleTypes.PORTAL, pos(pl).add(0, 1, 0), 25, 0.5, 0.2);
            sound(w, pos(pl), SoundEvents.ENTITY_ENDERMAN_TELEPORT, 0.7f, 1.2f);
            bar(pl, "Johnny comes to your side.", Formatting.GRAY);
        } else {
            removeAlly(server, j.getUuid());
            summonJohnny(pl, w, s);
        }
    }

    private static MobEntity findJohnny(MinecraftServer server, UUID ownerId) {
        UUID ju = OWNER_TO_JOHNNY.get(ownerId);
        if (ju == null) return null;
        Entity e = findEntity(server, ju);
        if (e instanceof MobEntity m && m.isAlive()) return m;
        if (e == null || !e.isAlive()) forgetAlly(ju);
        return null;
    }

    private static void forgetAlly(UUID id) {
        UUID owner = ALLY_TO_OWNER.remove(id);
        ALLY_EXPIRE.remove(id);
        ALLY_DASH.remove(id);
        ALLY_ROLE.remove(id);
        ALLY_CHARMED.remove(id);
        if (owner != null && id.equals(OWNER_TO_JOHNNY.get(owner))) OWNER_TO_JOHNNY.remove(owner);
    }

    private static void removeAlly(MinecraftServer server, UUID id) {
        Entity e = findEntity(server, id);
        if (ALLY_CHARMED.contains(id)) {
            if (e instanceof MobEntity m) m.setTarget(null); // charmed creatures are released, not removed
        } else if (e != null) {
            e.discard();
        }
        forgetAlly(id);
    }

    private static void dismissAll(MinecraftServer server, UUID ownerId) {
        for (Map.Entry<UUID, UUID> en : new ArrayList<>(ALLY_TO_OWNER.entrySet())) {
            if (en.getValue().equals(ownerId)) removeAlly(server, en.getKey());
        }
        OWNER_TO_JOHNNY.remove(ownerId);
        JOHNNY_WANTED.remove(ownerId);
        JOHNNY_RESPAWN.remove(ownerId);
    }

    private static List<MobEntity> alliesOf(MinecraftServer server, UUID ownerId) {
        List<MobEntity> out = new ArrayList<>();
        for (Map.Entry<UUID, UUID> en : new ArrayList<>(ALLY_TO_OWNER.entrySet())) {
            if (!en.getValue().equals(ownerId)) continue;
            Entity e = findEntity(server, en.getKey());
            if (e instanceof MobEntity m && m.isAlive()) out.add(m);
        }
        return out;
    }

    private static boolean validAllyTarget(LivingEntity owner, LivingEntity t) {
        if (t == null || !t.isAlive() || t == owner || t.isSpectator()) return false;
        if (!(owner instanceof ServerPlayerEntity)) return validFoe(owner, t);
        UUID to = ALLY_TO_OWNER.get(t.getUuid());
        if (to != null) return BOSSES.containsKey(to); // only a boss's minions are fair game
        if (t instanceof ServerPlayerEntity sp && sp.isCreative()) return false;
        if (isMarked(owner.getUuid(), t.getUuid())) return true;
        if (t == owner.getAttacker() || t == owner.getAttacking()) return true;
        return t instanceof Monster;
    }

    private static LivingEntity markedFor(ServerWorld w, UUID ownerId, Entity near) {
        Map<UUID, Long> m = MARKS.get(ownerId);
        if (m == null) return null;
        LivingEntity best = null;
        double bd = Double.MAX_VALUE;
        for (Map.Entry<UUID, Long> en : m.entrySet()) {
            if (TICK >= en.getValue()) continue;
            Entity x = w.getEntity(en.getKey());
            if (x instanceof LivingEntity le && le.isAlive()) {
                double d = le.squaredDistanceTo(near);
                if (d < bd) {
                    bd = d;
                    best = le;
                }
            }
        }
        return best;
    }

    private static void tickAllies(MinecraftServer server) {
        for (UUID id : new ArrayList<>(ALLY_EXPIRE.keySet())) {
            Long end = ALLY_EXPIRE.get(id);
            if (end != null && TICK >= end) removeAlly(server, id);
        }
        for (UUID ownerId : new ArrayList<>(JOHNNY_WANTED)) {
            ServerPlayerEntity owner = server.getPlayerManager().getPlayer(ownerId);
            if (owner == null || !owner.isAlive() || getPower(owner) != Power.JOHNNY) {
                JOHNNY_WANTED.remove(ownerId);
                JOHNNY_RESPAWN.remove(ownerId);
                continue;
            }
            if (findJohnny(server, ownerId) == null) {
                // Johnny never comes back on his own: summon him again when you want him
                JOHNNY_WANTED.remove(ownerId);
                JOHNNY_RESPAWN.remove(ownerId);
                bar(owner, "Johnny has fallen. Summon him again when you are ready.", Formatting.GRAY);
            }
        }
        for (Map.Entry<UUID, UUID> en : new ArrayList<>(ALLY_TO_OWNER.entrySet())) {
            steerAlly(server, en.getKey(), en.getValue());
        }
    }

    private static void steerAlly(MinecraftServer server, UUID allyId, UUID ownerId) {
        Entity oe = findEntity(server, ownerId);
        Entity ent = findEntity(server, allyId);
        if (ent == null || !ent.isAlive()) {
            forgetAlly(allyId);
            return;
        }
        if (!(oe instanceof LivingEntity owner) || !owner.isAlive() || !(ent instanceof MobEntity m)) {
            removeAlly(server, allyId);
            return;
        }
        ServerWorld mw = (ServerWorld) m.getEntityWorld();
        ServerWorld ow = (ServerWorld) owner.getEntityWorld();
        boolean isJohnny = allyId.equals(OWNER_TO_JOHNNY.get(ownerId));
        if (mw != ow) {
            removeAlly(server, allyId);
            return;
        }

        // Bulwark draws fire: mobs that were hunting the owner turn on the guardian instead
        if ("bulwark".equals(ALLY_ROLE.get(allyId))) {
            for (MobEntity mm : mw.getEntitiesByClass(MobEntity.class, m.getBoundingBox().expand(14),
                    x -> x.getTarget() == owner && !ALLY_TO_OWNER.containsKey(x.getUuid()))) {
                mm.setTarget(m);
            }
        }

        LivingEntity t = markedFor(mw, ownerId, m);
        if (t == null) {
            t = m.getTarget();
            if (!validAllyTarget(owner, t)) {
                LivingEntity pick = null;
                if (validAllyTarget(owner, owner.getAttacker())) {
                    pick = owner.getAttacker();
                } else if (validAllyTarget(owner, owner.getAttacking())) {
                    pick = owner.getAttacking();
                } else {
                    double best = Double.MAX_VALUE;
                    for (LivingEntity cand : mw.getEntitiesByClass(LivingEntity.class, m.getBoundingBox().expand(20),
                            x -> validAllyTarget(owner, x))) {
                        double d = cand.squaredDistanceTo(m);
                        if (d < best) {
                            best = d;
                            pick = cand;
                        }
                    }
                }
                t = pick;
            }
        }
        if (m.getTarget() != t) m.setTarget(t);

        // Sharpshooter: sure-hit sniper shots, harder on marked prey
        if ("sharpshooter".equals(ALLY_ROLE.get(allyId)) && t != null && m.canSee(t)
                && m.squaredDistanceTo(t) < 48 * 48 && TICK >= ALLY_DASH.getOrDefault(allyId, 0L)) {
            Scale ss = scaleOf(owner, mw);
            double mk = (isMarked(ownerId, t.getUuid()) ? 1.5 : 1.0) * sniperMul(owner);
            hurtP(mw, owner, t, lerp(20, 130, ss.p) * mk, lerp(0.02, 0.06, ss.p) * mk, "Sharpshot");
            line(mw, ParticleTypes.CRIT, m.getEyePos(), mid(t), 0.6);
            sound(mw, pos(m), SoundEvents.ITEM_CROSSBOW_SHOOT, 1.0f, 1.2f);
            ALLY_DASH.put(allyId, TICK + ticks(lerp(2.0, 0.8, ss.p)));
        }

        // Rush dash: Johnny (and the wraiths) blink next to a far target
        String role = ALLY_ROLE.get(allyId);
        boolean dasher = "johnny".equals(role) || "legion".equals(role);
        if (dasher && t != null && TICK >= ALLY_DASH.getOrDefault(allyId, 0L)) {
            double d2 = m.squaredDistanceTo(t);
            if (d2 > 6 * 6 && d2 < 30 * 30) {
                Vec3d tp0 = pos(t);
                Vec3d away = pos(m).subtract(tp0);
                Vec3d dir = new Vec3d(away.x, 0, away.z);
                dir = dir.lengthSquared() < 1.0E-4 ? new Vec3d(1, 0, 0) : dir.normalize();
                Vec3d dest = tp0.add(dir.multiply(1.8));
                if (hasRoom(mw, m, dest) && !inInfinity(mw, dest, ownerId)) {
                    particles(mw, ParticleTypes.PORTAL, pos(m).add(0, 1, 0), 20, 0.4, 0.2);
                    m.getNavigation().stop();
                    m.refreshPositionAfterTeleport(dest.x, dest.y, dest.z);
                    particles(mw, ParticleTypes.PORTAL, dest.add(0, 1, 0), 20, 0.4, 0.2);
                    sound(mw, dest, SoundEvents.ENTITY_ENDERMAN_TELEPORT, 0.8f, 1.4f);
                    ALLY_DASH.put(allyId, TICK + 60);
                }
            }
        }

        double dist = m.squaredDistanceTo(owner);
        if (dist > 40 * 40) {
            m.getNavigation().stop();
            m.refreshPositionAfterTeleport(owner.getX(), owner.getY(), owner.getZ());
        } else if (t == null && dist > 8 * 8) {
            m.getNavigation().startMovingTo(owner, 1.3);
        }
    }

    private static boolean jArcher(LivingEntity o, ServerWorld w, Scale s) {
        MobEntity m = summonRole(o, w, s, EntityType.PILLAGER, "sharpshooter", "Sharpshooter",
                allyLife(o, 40), pos(o).add(-1.5, 0, 0), false);
        sound(w, pos(o), SoundEvents.ENTITY_EVOKER_PREPARE_SUMMON, 1.0f, 1.2f);
        return m != null;
    }

    private static boolean jBulwark(LivingEntity o, ServerWorld w, Scale s) {
        MobEntity m = summonRole(o, w, s, EntityType.IRON_GOLEM, "bulwark", "Bulwark",
                allyLife(o, 40), pos(o).add(0, 0, 2.5), true);
        if (m != null) fx(m, StatusEffects.RESISTANCE, lerpI(2, 4, s.p), StatusEffectInstance.INFINITE);
        sound(w, pos(o), SoundEvents.ENTITY_EVOKER_PREPARE_SUMMON, 1.0f, 0.7f);
        return m != null;
    }

    private static boolean jWarlock(LivingEntity o, ServerWorld w, Scale s) {
        MobEntity m = summonRole(o, w, s, EntityType.EVOKER, "warlock", "Warlock",
                allyLife(o, 40), pos(o).add(0, 0, -2.0), false);
        sound(w, pos(o), SoundEvents.ENTITY_EVOKER_PREPARE_SUMMON, 1.0f, 0.9f);
        return m != null;
    }

    private static boolean jCharm(LivingEntity o, ServerWorld w, Scale s) {
        double p = s.p;
        double r = lerp(8, 18, p);
        int max = lerpI(3, 10, p);
        int dur = ticks(lerp(10, 25, p));
        List<LivingEntity> list = new ArrayList<>(w.getEntitiesByClass(LivingEntity.class, Box.of(pos(o), r * 2, r * 2, r * 2),
                x -> x instanceof MobEntity && x instanceof Monster && x.isAlive()
                        && !(x instanceof CreeperEntity)
                        && x.getType() != EntityType.GHAST && x.getType() != EntityType.WITHER
                        && x.getType() != EntityType.ENDER_DRAGON && x.getType() != EntityType.WARDEN
                        && !BOSSES.containsKey(x.getUuid()) && !ALLY_TO_OWNER.containsKey(x.getUuid())
                        && x.squaredDistanceTo(o) <= r * r));
        if (list.isEmpty()) {
            bar(o, "No hostile creatures to charm.", Formatting.RED);
            return false;
        }
        list.sort(Comparator.comparingDouble((LivingEntity x) -> x.squaredDistanceTo(o)));
        int n = 0;
        for (LivingEntity e : list) {
            if (n >= max) break;
            MobEntity m = (MobEntity) e;
            ALLY_TO_OWNER.put(m.getUuid(), o.getUuid());
            ALLY_CHARMED.add(m.getUuid());
            ALLY_ROLE.put(m.getUuid(), "charmed");
            ALLY_EXPIRE.put(m.getUuid(), TICK + dur);
            m.setTarget(null);
            fx(m, StatusEffects.STRENGTH, lerpI(1, 4, p), dur);
            fx(m, StatusEffects.RESISTANCE, 1, dur);
            particles(w, ParticleTypes.HEART, pos(m).add(0, m.getHeight() + 0.3, 0), 6, 0.3, 0.0);
            n++;
        }
        sound(w, pos(o), SoundEvents.ENTITY_EVOKER_CAST_SPELL, 1.2f, 1.4f);
        bar(o, "Charmed " + n + " creature(s).", Formatting.GREEN);
        return true;
    }

    private static boolean jLegion(LivingEntity o, ServerWorld w, Scale s) {
        int life = ticks(30);
        List<EntityType<? extends MobEntity>> roster = List.of(EntityType.VINDICATOR, EntityType.VINDICATOR,
                EntityType.VINDICATOR, EntityType.PILLAGER, EntityType.PILLAGER, EntityType.EVOKER, EntityType.IRON_GOLEM);
        int made = 0;
        for (int i = 0; i < roster.size(); i++) {
            double a = Math.PI * 2 * i / roster.size();
            Vec3d at = pos(o).add(Math.cos(a) * 3.5, 0, Math.sin(a) * 3.5);
            EntityType<? extends MobEntity> type = roster.get(i);
            MobEntity m = summonRole(o, w, s, type, "legion", "Legion", life, at, type == EntityType.VINDICATOR);
            if (m != null) made++;
        }
        ring(w, ParticleTypes.SOUL, pos(o).add(0, 0.3, 0), 3.5, 40);
        sound(w, pos(o), SoundEvents.ENTITY_EVOKER_PREPARE_SUMMON, 1.5f, 0.6f);
        return made > 0;
    }

    // ======================================================================
    // 3. TIME STOP
    // ======================================================================

    private static boolean isFreezable(LivingEntity owner, Entity x) {
        if (x == owner || x.isSpectator() || FROZEN_GLOBAL.contains(x.getUuid())) return false;
        if (isAlly(owner, x)) return false;
        if (x instanceof ProjectileEntity pr && pr.getOwner() == owner) return false;
        if (x instanceof LivingEntity) return validFoe(owner, x);
        return x instanceof ProjectileEntity || x instanceof TntEntity
                || x instanceof ItemEntity || x instanceof FallingBlockEntity;
    }

    private static void addFrozen(Map<UUID, Frozen> frozen, Entity e) {
        boolean wasNoAi = (e instanceof MobEntity mob) && mob.isAiDisabled();
        frozen.put(e.getUuid(), new Frozen(wasNoAi, e.hasNoGravity(), pos(e), e.getYaw(), e.getPitch(), e.getVelocity()));
        FROZEN_GLOBAL.add(e.getUuid());
        if (e instanceof MobEntity mob2) mob2.setAiDisabled(true);
        e.setNoGravity(true);
    }

    private static void freezeScan(LivingEntity owner, ServerWorld world, double radius, Map<UUID, Frozen> frozen) {
        double r2 = radius * radius;
        List<Entity> found = world.getOtherEntities(owner, owner.getBoundingBox().expand(radius),
                x -> isFreezable(owner, x) && x.squaredDistanceTo(owner) <= r2);
        for (Entity e : found) {
            addFrozen(frozen, e);
            if (e instanceof LivingEntity le) alert(le, owner, "Time Stop");
        }
    }

    private static void holdFrozen(ServerWorld world, Map<UUID, Frozen> frozen) {
        var it = frozen.entrySet().iterator();
        while (it.hasNext()) {
            var en = it.next();
            Entity e = world.getEntity(en.getKey());
            if (e == null || e.isRemoved()) {
                FROZEN_GLOBAL.remove(en.getKey());
                STORED.remove(en.getKey());
                it.remove();
                continue;
            }
            Frozen f = en.getValue();
            e.setVelocity(Vec3d.ZERO);
            if (e instanceof TntEntity tnt) tnt.setFuse(tnt.getFuse() + 1);
            if (e instanceof CreeperEntity cr) cr.setFuseSpeed(-1);
            if (e instanceof ServerPlayerEntity sp) {
                if (sp.squaredDistanceTo(f.pos()) > 0.0004) {
                    sp.networkHandler.requestTeleport(f.pos().x, f.pos().y, f.pos().z, f.yaw(), f.pitch());
                }
            } else if (!e.hasVehicle() && e.squaredDistanceTo(f.pos()) > 0.0025) {
                e.refreshPositionAfterTeleport(f.pos().x, f.pos().y, f.pos().z);
            }
        }
    }

    private static void releaseFrozen(ServerWorld w, Map<UUID, Frozen> frozen, double echo, LivingEntity owner) {
        for (Map.Entry<UUID, Frozen> en : frozen.entrySet()) {
            UUID id = en.getKey();
            FROZEN_GLOBAL.remove(id);
            Float stored = STORED.remove(id);
            Entity e = w.getEntity(id);
            if (e == null) continue;
            Frozen f = en.getValue();
            if (e instanceof MobEntity mob && !f.noAi()) mob.setAiDisabled(false);
            e.setNoGravity(f.noGravity());
            if (!(e instanceof LivingEntity)) e.setVelocity(f.vel());
            if (echo > 0 && stored != null && e instanceof LivingEntity le && le.isAlive()) {
                // the stored hits come back as one heavy echo (armor and Ward still apply)
                chip(w, owner, le, stored * echo * echoMul(owner), "Time Echo");
                particles(w, ParticleTypes.CRIT, mid(le), 25, 0.4, 0.4);
            }
        }
        frozen.clear();
    }

    private static boolean startTimeStop(LivingEntity o, ServerWorld w, Scale s, double radius, int dur,
                                         boolean oneHit, double echo, String label) {
        double p = s.p;
        UUID id = o.getUuid();
        int bd = dur + 10;
        fx(o, StatusEffects.RESISTANCE, 5, bd);
        fx(o, StatusEffects.SPEED, lerpI(1, 5, p), bd);
        fx(o, StatusEffects.STRENGTH, lerpI(3, 20, p), bd);
        fx(o, StatusEffects.HASTE, lerpI(2, 10, p), bd);

        Map<UUID, Frozen> frozen = new HashMap<>();
        TS_OWNERS.add(id);
        if (oneHit) {
            TS_ONEHIT.add(id);
            TS_STRIKES.put(id, 1 + 2 * skill(o, "unbroken"));
        }
        sound(w, pos(o), SoundEvents.BLOCK_BEACON_ACTIVATE, 1.5f, 0.5f);
        particles(w, ParticleTypes.END_ROD, pos(o).add(0, 1, 0), 60, Math.min(radius * 0.2, 8), 0.05);

        startActive(o, w, label, dur, (owner, world, el) -> {
            if (el % 2 == 0) freezeScan(owner, world, radius, frozen);
            holdFrozen(world, frozen);
            if (el % 10 == 0) {
                particles(world, ParticleTypes.ENCHANT, pos(owner).add(0, 1.2, 0), 25, Math.min(radius * 0.3, 6), 0.3);
            }
        }, () -> {
            TS_OWNERS.remove(id);
            TS_ONEHIT.remove(id);
            TS_STRIKES.remove(id);
            releaseFrozen(w, frozen, echo, o);
            if (oneHit) {
                o.removeStatusEffect(StatusEffects.STRENGTH);
                o.removeStatusEffect(StatusEffects.HASTE);
                o.removeStatusEffect(StatusEffects.SPEED);
                o.removeStatusEffect(StatusEffects.RESISTANCE);
            }
            sound(w, pos(o), SoundEvents.BLOCK_BEACON_DEACTIVATE, 1.5f, 0.8f);
        });
        return true;
    }

    private static boolean tsPrimary(LivingEntity o, ServerWorld w, Scale s) {
        double p = s.p;
        return startTimeStop(o, w, s, lerp(6, 40, p), ticks(lerp(3, 10, p)), true, lerp(0.4, 1.0, p), "Time Stop");
    }

    private static boolean tsWorldStop(LivingEntity o, ServerWorld w, Scale s) {
        return startTimeStop(o, w, s, 50.0, ticks(10), false, 2.0, "World Stop");
    }

    private static boolean tsSlowField(LivingEntity o, ServerWorld w, Scale s) {
        double p = s.p;
        Vec3d c = lookPoint(o, w, lerp(14, 30, p));
        double r = lerp(7, 20, p);
        int dur = ticks(lerp(5, 10, p));
        int slow = lerpI(3, 7, p);
        double flat = lerp(3, 26, p);
        double frac = lerp(0.006, 0.02, p);
        sound(w, c, SoundEvents.BLOCK_BEACON_ACTIVATE, 1.0f, 0.7f);
        startActive(o, w, "Temporal Rift", dur, (owner, world, el) -> {
            if (el % 10 == 0) {
                for (LivingEntity e : foesAt(owner, world, c, r)) {
                    foeFx(owner, e, StatusEffects.SLOWNESS, slow, 30, "Temporal Rift");
                    fx(e, StatusEffects.WEAKNESS, 2, 30);
                    if (el % 20 == 0) chipP(world, owner, e, flat, frac, "Temporal Rift");
                }
                ring(world, ParticleTypes.ENCHANT, c.add(0, 0.3, 0), r, 40);
                particles(world, ParticleTypes.REVERSE_PORTAL, c.add(0, 1, 0), 12, Math.min(r * 0.3, 4), 0.1);
                if (owner.squaredDistanceTo(c) <= r * r) fx(owner, StatusEffects.SPEED, 3, 30);
            }
            for (ProjectileEntity pr : world.getEntitiesByClass(ProjectileEntity.class, Box.of(c, r * 2, r * 2, r * 2),
                    x -> x.getOwner() != owner && !FROZEN_GLOBAL.contains(x.getUuid())
                            && x.squaredDistanceTo(c) <= r * r)) {
                Vec3d v = pr.getVelocity();
                if (v.lengthSquared() > 0.04) pr.setVelocity(v.multiply(0.4));
            }
        }, () -> { });
        return true;
    }

    private static boolean tsStasis(LivingEntity o, ServerWorld w, Scale s) {
        double p = s.p;
        LivingEntity t = lookTarget(o, w, lerp(20, 50, p));
        if (t == null) t = nearestFoe(o, w, pos(o), lerp(14, 30, p), Set.of());
        if (t == null || FROZEN_GLOBAL.contains(t.getUuid())) {
            bar(o, "No target in range.", Formatting.RED);
            return false;
        }
        List<LivingEntity> targets = new ArrayList<>();
        targets.add(t);
        int count = lerpI(1, 4, p) + skill(o, "hold");
        if (count > 1) {
            final LivingEntity first = t;
            List<LivingEntity> near = new ArrayList<>(foesAt(o, w, pos(t), lerp(6, 12, p)));
            near.sort(Comparator.comparingDouble((LivingEntity x) -> x.squaredDistanceTo(first)));
            for (LivingEntity e : near) {
                if (targets.size() >= count) break;
                if (e != first && !FROZEN_GLOBAL.contains(e.getUuid())) targets.add(e);
            }
        }
        int dur = ticks(lerp(4, 9, p));
        double mul = echoMul(o);
        double flat = lerp(14, 80, p) * mul;
        double frac = lerp(0.1, 0.3, p) * mul;
        double echo = lerp(0.5, 1.0, p);
        UUID id = o.getUuid();
        boolean added = TS_OWNERS.add(id);
        Map<UUID, Frozen> frozen = new HashMap<>();
        for (LivingEntity e : targets) {
            addFrozen(frozen, e);
            alert(e, o, "Stasis");
        }
        fx(o, StatusEffects.SPEED, 2, dur);
        sound(w, pos(o), SoundEvents.BLOCK_BEACON_ACTIVATE, 1.0f, 1.2f);
        startActive(o, w, "Stasis", dur, (owner, world, el) -> {
            holdFrozen(world, frozen);
            if (el % 10 == 0) {
                for (LivingEntity e : targets) {
                    if (e.isAlive()) particles(world, ParticleTypes.ENCHANT, mid(e), 20, 0.6, 0.2);
                }
            }
        }, () -> {
            if (added) TS_OWNERS.remove(id);
            releaseFrozen(w, frozen, echo, o);
            for (LivingEntity e : targets) {
                if (e.isAlive()) {
                    chipP(w, o, e, flat, frac, "Stasis");
                    particles(w, ParticleTypes.CRIT, mid(e), 30, 0.5, 0.4);
                }
            }
        });
        return true;
    }

    private static boolean tsReversal(LivingEntity o, ServerWorld w, Scale s) {
        double p = s.p;
        double r = lerp(10, 24, p);
        Vec3d c = pos(o);
        int n = 0;
        for (ProjectileEntity pr : w.getEntitiesByClass(ProjectileEntity.class, Box.of(c, r * 2, r * 2, r * 2),
                x -> x.getOwner() != o && x.squaredDistanceTo(c) <= r * r && !FROZEN_GLOBAL.contains(x.getUuid()))) {
            Vec3d v = pr.getVelocity();
            pr.setOwner(o);
            pr.setVelocity(v.multiply(-1.3));
            for (Fb fb : new ArrayList<>(FIREBALLS)) {
                if (fb.entity() == pr) {
                    FIREBALLS.remove(fb);
                    FIREBALLS.add(new Fb(fb.entity(), o.getUuid(), fb.radius()));
                }
            }
            particles(w, ParticleTypes.REVERSE_PORTAL, pos(pr), 6, 0.2, 0.05);
            n++;
        }
        List<LivingEntity> list = foesAt(o, w, c, r);
        if (n == 0 && list.isEmpty()) {
            bar(o, "Nothing to reverse.", Formatting.RED);
            return false;
        }
        for (LivingEntity e : list) {
            foeFx(o, e, StatusEffects.SLOWNESS, lerpI(2, 4, p), ticks(lerp(3, 6, p)), "Reversal");
        }
        fx(o, StatusEffects.SPEED, 2, ticks(3));
        ring(w, ParticleTypes.REVERSE_PORTAL, c.add(0, 1, 0), Math.min(r, 12), 50);
        sound(w, c, SoundEvents.BLOCK_BEACON_DEACTIVATE, 1.2f, 1.6f);
        if (n > 0) bar(o, "Reversed " + n + " projectile(s)!", Formatting.YELLOW);
        return true;
    }

    private static boolean tsBarrage(LivingEntity o, ServerWorld w, Scale s) {
        double p = s.p;
        double r = lerp(14, 30, p);
        double flat = lerp(4, 30, p);
        double frac = lerp(0.008, 0.03, p);
        int dur = ticks(lerp(2.5, 4.5, p));
        sound(w, pos(o), SoundEvents.ENTITY_EVOKER_CAST_SPELL, 1.2f, 1.5f);
        startActive(o, w, "Time Blades", dur, (owner, world, el) -> {
            if (el % 4 != 0) return;
            for (LivingEntity e : foes(owner, world, r)) {
                line(world, ParticleTypes.CRIT, owner.getEyePos(), mid(e), 1.0);
                chipP(world, owner, e, flat, frac, "Time Blades");
                fx(e, StatusEffects.SLOWNESS, 3, 30);
                world.spawnParticles(ParticleTypes.SWEEP_ATTACK, e.getX(), e.getY() + 1, e.getZ(), 1, 0, 0, 0, 0);
            }
        }, () -> { });
        return true;
    }

    /** Skip ahead in time: cut your other cooldowns and move in fast-forward. */
    private static boolean tsSkip(LivingEntity o, ServerWorld w, Scale s) {
        double p = s.p;
        long[] ready = readyArr(o.getUuid());
        List<Ability> kit = KITS.get(Power.TIMESTOP);
        double keep = lerp(0.4, 0.15, p);
        for (int i = 0; i < kit.size() && i < ready.length; i++) {
            String nm = kit.get(i).name();
            if (nm.equals("World Stop") || nm.equals("Chrono Skip")) continue;
            long rem = ready[i] - TICK;
            if (rem > 0) ready[i] = TICK + (long) (rem * keep);
        }
        int dur = ticks(lerp(4, 8, p));
        fx(o, StatusEffects.SPEED, lerpI(2, 5, p), dur);
        fx(o, StatusEffects.HASTE, lerpI(2, 6, p), dur);
        fx(o, StatusEffects.RESISTANCE, 2, dur);
        ring(w, ParticleTypes.REVERSE_PORTAL, pos(o).add(0, 1, 0), 4, 40);
        sound(w, pos(o), SoundEvents.BLOCK_BEACON_POWER_SELECT, 1.2f, 1.6f);
        bar(o, "Time skips ahead: cooldowns cut by " + Math.round((1.0 - keep) * 100) + "%.", Formatting.AQUA);
        return true;
    }

    // ======================================================================
    // 4. DOMAIN
    // ======================================================================

    private static final Map<UUID, Vec3d> DOM_CENTER = new HashMap<>();
    private static final Map<UUID, Double> DOM_R = new HashMap<>();
    private static final Map<UUID, String> DOM_LABEL = new HashMap<>();

    private static boolean startDomain(LivingEntity o, ServerWorld w, Scale s, double r, int dur,
                                       double flat, double frac, boolean cleaveEnd, String label) {
        double p = s.p;
        UUID id = o.getUuid();
        Vec3d center = pos(o);
        // at high power ordinary creatures inside are destroyed by the slashes
        final double purgeHp = p >= 0.7 ? (cleaveEnd ? 60.0 : 30.0) : 0.0;

        // Domain clash: the bigger domain survives, equal domains both collapse
        for (UUID other : new ArrayList<>(DOM_CENTER.keySet())) {
            if (other.equals(id)) continue;
            double orad = DOM_R.getOrDefault(other, 0.0);
            if (DOM_CENTER.get(other).distanceTo(center) >= r + orad) continue;
            Entity oe = findEntity(w.getServer(), other);
            if (r > orad + 0.01) {
                cancelActives(other, DOM_LABEL.get(other));
                if (oe instanceof LivingEntity ol) bar(ol, "Your domain was overwhelmed!", Formatting.RED);
                bar(o, "Domain clash - yours prevails!", Formatting.GOLD);
            } else if (r < orad - 0.01) {
                bar(o, "Domain clash - your domain was overwhelmed!", Formatting.RED);
                return true;
            } else {
                cancelActives(other, DOM_LABEL.get(other));
                bar(o, "Domain clash - both domains collapse!", Formatting.RED);
                if (oe instanceof LivingEntity ol) bar(ol, "Domain clash - both domains collapse!", Formatting.RED);
                return true;
            }
        }

        int regen = lerpI(1, 2, p) + skill(o, "warden") / 3;
        int speed = lerpI(1, 2, p);
        int str = lerpI(1, 2, p) + skill(o, "warden") / 2;
        final double sharp = 1.0 + 0.15 * skill(o, "sharpen");
        Set<UUID> locked = new HashSet<>();
        for (LivingEntity e : foes(o, w, r)) {
            locked.add(e.getUuid());
            alert(e, o, label);
        }
        DOM_CENTER.put(id, center);
        DOM_R.put(id, r);
        DOM_LABEL.put(id, label);
        sound(w, center, SoundEvents.ENTITY_WARDEN_EMERGE, 1.5f, 0.8f);

        final int interval = label.startsWith("Malevolent") ? 10 : 15;
        startActive(o, w, label, dur, (owner, world, el) -> {
            Vec3d c = center;
            if (el % 4 == 0) domainParticles(world, c, r);

            // Barrier: shove locked enemies back inside
            if (el % 2 == 0) {
                for (UUID lockedId : locked) {
                    Entity x = world.getEntity(lockedId);
                    if (x == null || !x.isAlive()) continue;
                    if (x.squaredDistanceTo(c) > r * r) {
                        Vec3d back = c.subtract(pos(x));
                        if (back.lengthSquared() > 1.0E-4) push(x, back.normalize().multiply(0.9));
                    }
                }
            }

            // Sure-hit slashes: nothing but Aegis, Ward and armor can soften them
            if (el % interval == 0) {
                for (LivingEntity e : foesAt(owner, world, c, r)) {
                    if (purgeHp > 0 && purge(world, owner, e, purgeHp, label)) {
                        world.spawnParticles(ParticleTypes.SWEEP_ATTACK, e.getX(), e.getY() + 1, e.getZ(), 2, 0.3, 0.3, 0.3, 0.0);
                        continue;
                    }
                    // bosses and giants feel the slashes at a fifth of the percent-health rate; everything else takes full damage
                    double want = flat * sharp + frac * sharp * effMax(e) * (isTough(e) ? 0.2 : 1.0);
                    if (want > 0.5) chip(world, owner, e, want, label);
                    foeFx(owner, e, StatusEffects.DARKNESS, 1, 40, label);
                    fx(e, StatusEffects.SLOWNESS, 2, 25);
                    world.spawnParticles(ParticleTypes.SWEEP_ATTACK, e.getX(), e.getY() + 1, e.getZ(), 1, 0.3, 0.3, 0.3, 0.0);
                }
                sound(world, c, SoundEvents.ENTITY_PLAYER_ATTACK_SWEEP, 0.7f, 0.6f);
            }
            if (el % 20 == 0) {
                fx(owner, StatusEffects.REGENERATION, regen, 40);
                fx(owner, StatusEffects.SPEED, speed, 40);
                fx(owner, StatusEffects.STRENGTH, str, 40);
            }

            if (el == dur - 1 && cleaveEnd) {
                for (LivingEntity e : foesAt(owner, world, c, r)) {
                    if (isTough(e)) {
                        chip(world, owner, e, lerp(30, 150, p) + 0.10 * effMax(e), label);
                    } else {
                        execute(world, owner, e, label);
                    }
                }
                world.spawnParticles(ParticleTypes.SONIC_BOOM, c.x, c.y + 1.0, c.z, 1, 0, 0, 0, 0);
                sound(world, c, SoundEvents.ENTITY_WARDEN_SONIC_BOOM, 1.5f, 0.8f);
            }
        }, () -> {
            DOM_CENTER.remove(id);
            DOM_R.remove(id);
            DOM_LABEL.remove(id);
        });
        return true;
    }

    private static void domainParticles(ServerWorld w, Vec3d c, double r) {
        int n = (int) Math.min(48, 12 + r * 2);
        for (int i = 0; i < n; i++) {
            double a = (Math.PI * 2 * i) / n + TICK * 0.05;
            double x = c.x + Math.cos(a) * r;
            double z = c.z + Math.sin(a) * r;
            w.spawnParticles(ParticleTypes.SCULK_SOUL, x, c.y + 0.2, z, 1, 0, 0.3, 0, 0.0);
            w.spawnParticles(ParticleTypes.SQUID_INK, x, c.y + 1.5, z, 1, 0, 0.3, 0, 0.0);
        }
        w.spawnParticles(ParticleTypes.SQUID_INK, c.x, c.y + 1.0, c.z, 12, r * 0.4, 0.8, r * 0.4, 0.02);
        w.spawnParticles(ParticleTypes.SCULK_SOUL, c.x, c.y + 0.5, c.z, 8, r * 0.4, 0.5, r * 0.4, 0.01);
    }

    private static boolean dmPrimary(LivingEntity o, ServerWorld w, Scale s) {
        double p = s.p;
        int sh = skill(o, "shrine");
        double mul = 1.0 + 0.15 * sh;
        if (sh >= 3) {
            return startDomain(o, w, s, lerp(8, 26, p) * 1.2, ticks(lerp(5, 12, p) * 1.15),
                    lerp(4, 14, p) * mul * 1.4, lerp(0.008, 0.02, p) * mul * 1.4, true, "Malevolent Domain");
        }
        return startDomain(o, w, s, lerp(8, 26, p), ticks(lerp(5, 12, p)),
                lerp(4, 14, p) * mul, lerp(0.008, 0.02, p) * mul, false, "Domain Expansion");
    }

    private static boolean dmMalevolent(LivingEntity o, ServerWorld w, Scale s) {
        return startDomain(o, w, s, 40.0, ticks(10), 3.0, 0.012, true, "Malevolent Domain");
    }

    private static boolean dmDismantle(LivingEntity o, ServerWorld w, Scale s) {
        double p = s.p;
        int n = lerpI(3, 7, p) + skill(o, "fan");
        double len = lerp(14, 40, p);
        double flat = lerp(3, 14, p) * (1.0 + 0.12 * skill(o, "fan"));
        double frac = lerp(0.008, 0.02, p);
        Vec3d a = o.getEyePos().add(0, -0.2, 0);
        Vec3d look = o.getRotationVec(1.0F);
        for (int i = 0; i < n; i++) {
            double ang = n == 1 ? 0 : Math.toRadians(-18 + 36.0 * i / (n - 1));
            Vec3d dir = look.rotateY((float) ang);
            Vec3d b = a.add(dir.multiply(len));
            line(w, ParticleTypes.SWEEP_ATTACK, a, b, 3.0);
            line(w, ParticleTypes.CRIT, a, b, 1.0);
            for (LivingEntity e : w.getEntitiesByClass(LivingEntity.class, new Box(a, b).expand(2.0),
                    x -> validFoe(o, x))) {
                if (distToSegment(mid(e), a, b) <= 1.4) chipP(w, o, e, flat, frac, "Dismantle");
            }
        }
        sound(w, pos(o), SoundEvents.ENTITY_PLAYER_ATTACK_SWEEP, 1.3f, 0.6f);
        return true;
    }

    private static boolean dmCleave(LivingEntity o, ServerWorld w, Scale s) {
        double p = s.p;
        LivingEntity t = lookTarget(o, w, lerp(10, 24, p));
        if (t == null) {
            bar(o, "No target in range.", Formatting.RED);
            return false;
        }
        line(w, ParticleTypes.SWEEP_ATTACK, o.getEyePos(), mid(t), 1.5);
        particles(w, ParticleTypes.CRIT, mid(t), 35, 0.4, 0.5);
        sound(w, pos(t), SoundEvents.ENTITY_PLAYER_ATTACK_CRIT, 1.3f, 0.5f);
        execute(w, o, t, "Cleave");
        return true;
    }

    private static boolean dmStep(LivingEntity o, ServerWorld w, Scale s) {
        double p = s.p;
        LivingEntity t = nearestFoe(o, w, pos(o), 40, Set.of());
        if (t == null) {
            bar(o, "No enemy in range.", Formatting.RED);
            return false;
        }
        Vec3d behind = pos(t).subtract(t.getRotationVec(1.0F).multiply(1.6));
        Vec3d dest = new Vec3d(behind.x, t.getY(), behind.z);
        if (!hasRoom(w, o, dest)) dest = landNear(w, o, t);
        particles(w, ParticleTypes.SQUID_INK, pos(o).add(0, 1, 0), 30, 0.4, 0.1);
        tp(o, dest);
        o.setVelocity(Vec3d.ZERO);
        chipP(w, o, t, lerp(20, 110, p), lerp(0.04, 0.12, p), "Shadow Step");
        if (t.isAlive()) {
            foeFx(o, t, StatusEffects.BLINDNESS, 1, ticks(4), "Shadow Step");
            fx(t, StatusEffects.SLOWNESS, 3, ticks(3));
        }
        particles(w, ParticleTypes.SQUID_INK, dest.add(0, 1, 0), 30, 0.4, 0.1);
        particles(w, ParticleTypes.SWEEP_ATTACK, pos(t).add(0, 1, 0), 3, 0.3, 0.0);
        sound(w, dest, SoundEvents.ENTITY_ENDERMAN_TELEPORT, 1.0f, 0.6f);
        return true;
    }

    private static boolean dmStorm(LivingEntity o, ServerWorld w, Scale s) {
        double p = s.p;
        int dur = ticks(lerp(4, 7, p));
        double r = lerp(5, 8, p);
        double flat = lerp(3, 18, p);
        double frac = lerp(0.01, 0.03, p);
        fx(o, StatusEffects.SPEED, lerpI(2, 4, p), dur);
        fx(o, StatusEffects.RESISTANCE, 2, dur);
        sound(w, pos(o), SoundEvents.ENTITY_PLAYER_ATTACK_SWEEP, 1.5f, 0.5f);
        startActive(o, w, "Rending Storm", dur, (owner, world, el) -> {
            Vec3d c = pos(owner);
            if (el % 2 == 0) ring(world, ParticleTypes.SWEEP_ATTACK, c.add(0, 1, 0), r * 0.7, 10);
            if (el % 5 == 0) {
                for (LivingEntity e : foesAt(owner, world, c, r)) {
                    chipP(world, owner, e, flat, frac, "Rending Storm");
                    fx(e, StatusEffects.SLOWNESS, 2, 20);
                }
            }
        }, () -> { });
        return true;
    }

    // ======================================================================
    // 5. REWIND
    // ======================================================================

    private static Snap rewindSnap(UUID id, ServerWorld w) {
        Deque<Snap> d = HISTORY.get(id);
        if (d == null) return null;
        for (Snap sn : d) {
            if (sn.world() == w) return sn;
        }
        return null;
    }

    private static void secondChance(ServerPlayerEntity sp, ServerWorld w) {
        UUID id = sp.getUuid();
        double p = scaleFor(sp).p;
        Snap sn = rewindSnap(id, w);
        if (sn != null) tp(sp, sn.pos());
        float hp = sp.getMaxHealth() * 0.6f;
        sp.setHealth(hp);
        REVIVE_HEALTH.put(id, hp);
        sp.extinguish();
        clearNegatives(sp);
        fx(sp, StatusEffects.RESISTANCE, 5, ticks(3));
        fx(sp, StatusEffects.SLOW_FALLING, 1, ticks(5));
        SECOND_CHANCE.put(id, TICK + ticks(lerp(150, 90, p)));
        particles(w, ParticleTypes.TOTEM_OF_UNDYING, pos(sp).add(0, 1, 0), 60, 0.8, 0.4);
        sound(w, pos(sp), SoundEvents.ITEM_TOTEM_USE, 1.0f, 1.3f);
        bar(sp, "Second Chance - time rewinds!", Formatting.LIGHT_PURPLE);
    }

    private static boolean rwPrimary(LivingEntity o, ServerWorld w, Scale s) {
        double p = s.p;
        Snap sn = rewindSnap(o.getUuid(), w);
        if (sn == null) {
            bar(o, "Not enough history yet.", Formatting.RED);
            return false;
        }
        Vec3d from = pos(o);
        double r = lerp(5, 12, p) * (1.0 + 0.1 * skill(o, "shockwave"));
        for (LivingEntity e : foesAt(o, w, from, r)) {
            hurtP(w, o, e, lerp(8, 60, p) * (1.0 + 0.2 * skill(o, "shockwave")), lerp(0.03, 0.13, p) * (1.0 + 0.2 * skill(o, "shockwave")), "Rewind Shockwave");
            foeFx(o, e, StatusEffects.SLOWNESS, 3, 60, "Rewind Shockwave");
            if (e.isAlive()) pushAway(e, from, 0.8);
        }
        ring(w, ParticleTypes.REVERSE_PORTAL, from.add(0, 1, 0), r, 50);
        particles(w, ParticleTypes.REVERSE_PORTAL, from.add(0, 1, 0), 40, 0.5, 0.3);
        tp(o, sn.pos());
        o.setVelocity(Vec3d.ZERO);
        o.setHealth(Math.min(o.getMaxHealth(), Math.max(o.getHealth(), sn.health())));
        o.heal((float) (o.getMaxHealth() * 0.08 * skill(o, "sanctuary")));
        o.extinguish();
        clearNegatives(o);
        fx(o, StatusEffects.SLOW_FALLING, 1, ticks(4));
        particles(w, ParticleTypes.REVERSE_PORTAL, sn.pos().add(0, 1, 0), 40, 0.5, 0.3);
        sound(w, sn.pos(), SoundEvents.ENTITY_ENDERMAN_TELEPORT, 1.0f, 0.5f);
        return true;
    }

    private static boolean rwAnchor(LivingEntity o, ServerWorld w, Scale s) {
        UUID id = o.getUuid();
        Anchor a = ANCHORS.get(id);
        if (a == null || a.world() != w) {
            ANCHORS.put(id, new Anchor(pos(o), w));
            bar(o, "Anchor planted. Use it again to return.", Formatting.LIGHT_PURPLE);
            particles(w, ParticleTypes.REVERSE_PORTAL, pos(o).add(0, 1, 0), 30, 0.4, 0.2);
            sound(w, pos(o), SoundEvents.BLOCK_AMETHYST_BLOCK_CHIME, 1.5f, 0.8f);
            return false;
        }
        ANCHORS.remove(id);
        particles(w, ParticleTypes.REVERSE_PORTAL, pos(o).add(0, 1, 0), 40, 0.4, 0.2);
        tp(o, a.pos());
        o.setVelocity(Vec3d.ZERO);
        o.heal((float) (lerp(8, 60, s.p) + o.getMaxHealth() * 0.08 * skill(o, "sanctuary")));
        clearNegatives(o);
        fx(o, StatusEffects.SLOW_FALLING, 1, ticks(4));
        particles(w, ParticleTypes.REVERSE_PORTAL, a.pos().add(0, 1, 0), 40, 0.4, 0.2);
        sound(w, a.pos(), SoundEvents.ENTITY_ENDERMAN_TELEPORT, 1.0f, 0.8f);
        return true;
    }

    private static boolean rwLoop(LivingEntity o, ServerWorld w, Scale s) {
        double p = s.p;
        UUID id = o.getUuid();
        int dur = ticks(lerp(5, 9, p));
        double r = lerp(10, 20, p);
        double mult = lerp(1.4, 2.6, p);
        double minDmg = lerp(8, 60, p);
        LOOP_STORED.put(id, 0f);
        fx(o, StatusEffects.RESISTANCE, 3, dur);
        sound(w, pos(o), SoundEvents.BLOCK_BEACON_ACTIVATE, 1.0f, 0.4f);
        startActive(o, w, "Time Loop", dur, (owner, world, el) -> {
            if (el % 6 == 0) {
                particles(world, ParticleTypes.REVERSE_PORTAL, pos(owner).add(0, 1, 0), 15, 0.6, 0.2);
            }
        }, () -> {
            Float stored = LOOP_STORED.remove(id);
            double total = Math.max(minDmg, (stored == null ? 0f : stored) * mult);
            for (LivingEntity e : foesAt(o, w, pos(o), r)) {
                hurt(w, o, e, total, "Time Loop");
                if (e.isAlive()) pushAway(e, pos(o), 1.0);
            }
            ring(w, ParticleTypes.REVERSE_PORTAL, pos(o).add(0, 1, 0), Math.min(r, 12), 60);
            sound(w, pos(o), SoundEvents.ENTITY_GENERIC_EXPLODE.value(), 1.0f, 1.4f);
        });
        return true;
    }

    private static boolean rwOverclock(LivingEntity o, ServerWorld w, Scale s) {
        long[] r = readyArr(o.getUuid());
        for (int i = 0; i < r.length; i++) {
            if (i != 4) r[i] = 0;
        }
        int dur = ticks(8);
        fx(o, StatusEffects.HASTE, 5, dur);
        fx(o, StatusEffects.SPEED, 3, dur);
        fx(o, StatusEffects.STRENGTH, 3, dur);
        o.heal((float) lerp(10, 60, s.p));
        particles(w, ParticleTypes.END_ROD, pos(o).add(0, 1, 0), 50, 0.6, 0.1);
        sound(w, pos(o), SoundEvents.BLOCK_BEACON_POWER_SELECT, 1.2f, 1.5f);
        bar(o, "Cooldowns refreshed!", Formatting.LIGHT_PURPLE);
        return true;
    }

    private static boolean rwParadox(LivingEntity o, ServerWorld w, Scale s) {
        double radius = 40;
        int dur = ticks(2);
        fx(o, StatusEffects.RESISTANCE, 5, dur + ticks(2));
        sound(w, pos(o), SoundEvents.ENTITY_WARDEN_EMERGE, 1.5f, 0.5f);
        startActive(o, w, "Paradox", dur, (owner, world, el) -> {
            double rr = radius * ((double) el / dur);
            ring(world, ParticleTypes.REVERSE_PORTAL, pos(owner).add(0, 1, 0), Math.max(1.0, rr * 0.5), 60);
            if (el == dur - 1) {
                for (LivingEntity e : foes(owner, world, radius)) {
                    if (purge(world, owner, e, 60, "Paradox")) continue;
                    hurtP(world, owner, e, 60, 0.45, "Paradox");
                    if (e.isAlive()) foeFx(owner, e, StatusEffects.SLOWNESS, 4, 60, "Paradox");
                }
                owner.heal(owner.getMaxHealth());
                clearNegatives(owner);
                long[] cds = readyArr(owner.getUuid());
                for (int i = 0; i < cds.length; i++) {
                    if (i != 5) cds[i] = 0;
                }
                particles(world, ParticleTypes.TOTEM_OF_UNDYING, pos(owner).add(0, 1, 0), 80, 1.0, 0.5);
                sound(world, pos(owner), SoundEvents.ITEM_TOTEM_USE, 1.5f, 0.6f);
            }
        }, () -> { });
        return true;
    }

    // ======================================================================
    // 6. BLINK
    // ======================================================================

    private static final Map<UUID, Integer> BLINK_CHARGES = new HashMap<>();
    private static final Map<UUID, Long> BLINK_WINDOW = new HashMap<>();

    /** Returns the number of enemies killed, or -1 if there was no safe place to land. */
    private static int doBlink(LivingEntity o, ServerWorld w, Scale s) {
        double p = s.p;
        double range = lerp(16, 120, p);
        double wall = lerp(2, 10, p);
        Vec3d start = o.getEyePos();
        Vec3d look = o.getRotationVec(1.0F);
        Vec3d end = start.add(look.multiply(range));
        BlockHitResult hit = w.raycast(new RaycastContext(start, end, RaycastContext.ShapeType.COLLIDER,
                RaycastContext.FluidHandling.NONE, o));
        double maxDist = hit.getType() == HitResult.Type.MISS ? range
                : Math.min(range, start.distanceTo(hit.getPos()) + wall);
        double eyeOff = o.getEyeY() - o.getY();

        Vec3d dest = null;
        for (double d = maxDist; d >= 1.0; d -= 0.25) {
            Vec3d eye = start.add(look.multiply(d));
            Vec3d feet = new Vec3d(eye.x, eye.y - eyeOff, eye.z);
            if (feet.y < w.getBottomY()) continue;
            if (!w.getWorldBorder().contains(BlockPos.ofFloored(feet.x, feet.y, feet.z))) continue;
            if (!hasRoom(w, o, feet)) continue;
            BlockHitResult below = w.raycast(new RaycastContext(feet, feet.add(0, -48, 0),
                    RaycastContext.ShapeType.COLLIDER, RaycastContext.FluidHandling.NONE, o));
            if (below.getType() == HitResult.Type.MISS) continue;
            dest = feet;
            break;
        }
        if (dest == null) return -1;

        final Vec3d from = pos(o);
        final Vec3d landing = dest;
        int kills = 0;

        Vec3d a = from.add(0, 1, 0);
        Vec3d b = landing.add(0, 1, 0);
        double width = lerp(2.2, 3.5, p);
        for (LivingEntity e : w.getEntitiesByClass(LivingEntity.class, new Box(from, landing).expand(width + 1.0),
                x -> validFoe(o, x))) {
            if (distToSegment(mid(e), a, b) <= width) {
                chipP(w, o, e, lerp(10, 60, p), lerp(0.02, 0.07, p), "Blink Slash");
                if (!e.isAlive()) kills++;
            }
        }
        line(w, ParticleTypes.PORTAL, a, b, 1.2);
        line(w, ParticleTypes.SWEEP_ATTACK, a, b, 4.0);

        particles(w, ParticleTypes.PORTAL, a, 40, 0.4, 0.3);
        sound(w, from, SoundEvents.ENTITY_ENDERMAN_TELEPORT, 1.0f, 1.0f);
        o.setVelocity(Vec3d.ZERO);
        tp(o, landing);
        particles(w, ParticleTypes.REVERSE_PORTAL, landing.add(0, 1, 0), 40, 0.4, 0.3);
        sound(w, landing, SoundEvents.ENTITY_ENDERMAN_TELEPORT, 1.0f, 1.3f);

        fx(o, StatusEffects.RESISTANCE, 5, ticks(2.5));
        fx(o, StatusEffects.SPEED, lerpI(2, 6, p), ticks(4));
        fx(o, StatusEffects.SLOW_FALLING, 1, ticks(5));

        double br = lerp(4, 10, p);
        for (LivingEntity e : foesAt(o, w, landing, br)) {
            hurtP(w, o, e, lerp(8, 50, p), lerp(0.02, 0.08, p), "Blink Blast");
            if (e.isAlive()) {
                foeFx(o, e, StatusEffects.SLOWNESS, 5, 40, "Blink Blast");
                if (p >= 0.5) fx(e, StatusEffects.BLINDNESS, 1, 60);
                pushAway(e, landing, 0.9);
            } else {
                kills++;
            }
        }
        ring(w, ParticleTypes.CRIT, landing.add(0, 0.4, 0), Math.min(br, 10), 40);
        particles(w, ParticleTypes.EXPLOSION, landing.add(0, 0.8, 0), 2, 0.5, 0.0);

        double ar = lerp(3, 7, p);
        startActive(o, w, "Afterimage", 14, (owner, world, el) -> {
            if (el % 3 == 0) particles(world, ParticleTypes.END_ROD, from.add(0, 1, 0), 6, 0.3, 0.02);
        }, () -> {
            for (LivingEntity e : foesAt(o, w, from, ar)) {
                hurtP(w, o, e, lerp(6, 35, p), lerp(0.01, 0.05, p), "Afterimage");
            }
            ring(w, ParticleTypes.CRIT, from.add(0, 0.4, 0), ar, 30);
            sound(w, from, SoundEvents.ENTITY_PLAYER_ATTACK_SWEEP, 1.0f, 0.8f);
        });
        return kills;
    }

    private static boolean blPrimary(LivingEntity o, ServerWorld w, Scale s) {
        double p = s.p;
        UUID id = o.getUuid();
        int max = lerpI(2, 4, p) + skill(o, "charges");
        int left = BLINK_CHARGES.getOrDefault(id, max);
        int kills = doBlink(o, w, s);
        if (kills < 0) {
            bar(o, "No room to blink.", Formatting.RED);
            return false;
        }
        left--;
        if (kills > 0) left = Math.min(max, left + 1); // a kill refunds a charge
        if (left <= 0) {
            BLINK_CHARGES.remove(id);
            BLINK_WINDOW.remove(id);
            cancelActives(id, "Blink Chain");
            return true; // out of charges: the cooldown starts now
        }
        BLINK_CHARGES.put(id, left);
        final long newEnd = TICK + ticks(4);
        BLINK_WINDOW.put(id, newEnd);
        cancelActives(id, "Blink Chain");
        final int cd = ticks(lerp(6, 3, p));
        startActive(o, w, "Blink Chain", (int) (newEnd - TICK), (owner, world, el) -> { }, () -> {
            if (BLINK_WINDOW.getOrDefault(id, 0L) == newEnd) {
                BLINK_WINDOW.remove(id);
                BLINK_CHARGES.remove(id);
                readyArr(id)[0] = TICK + cd;
            }
        });
        bar(o, "Blink charges left: " + left, Formatting.AQUA);
        return false; // no cooldown yet; the next charge is free
    }

    private static boolean blFlurry(LivingEntity o, ServerWorld w, Scale s) {
        double p = s.p;
        LivingEntity found = lookTarget(o, w, lerp(25, 60, p));
        if (found == null) found = nearestFoe(o, w, pos(o), lerp(14, 35, p), Set.of());
        if (found == null) {
            bar(o, "No target in range.", Formatting.RED);
            return false;
        }
        final LivingEntity target = found;
        int strikes = lerpI(6, 14, p);
        double flat = lerp(8, 34, p);
        double frac = lerp(0.02, 0.05, p);
        final Vec3d origin = pos(o);
        int dur = strikes * 3 + 4;
        fx(o, StatusEffects.RESISTANCE, 5, dur + 20);
        fx(o, StatusEffects.SPEED, 4, dur + 20);
        int[] n = {0};
        sound(w, origin, SoundEvents.ENTITY_ENDERMAN_TELEPORT, 1.0f, 1.5f);
        startActive(o, w, "Phantom Flurry", dur, (owner, world, el) -> {
            owner.setVelocity(Vec3d.ZERO);
            if (el % 3 != 0 || n[0] >= strikes || !target.isAlive()) return;
            double ang = Math.PI * 2 * n[0] / 5.0 + 0.6;
            Vec3d dest = pos(target).add(Math.cos(ang) * 1.8, 0, Math.sin(ang) * 1.8);
            if (!hasRoom(world, owner, dest)) dest = landNear(world, owner, target);
            line(world, ParticleTypes.CRIT, pos(owner).add(0, 1, 0), dest.add(0, 1, 0), 0.8);
            tp(owner, dest);
            chipP(world, owner, target, flat, frac, "Phantom Flurry");
            world.spawnParticles(ParticleTypes.SWEEP_ATTACK, target.getX(), target.getY() + 1, target.getZ(), 2, 0.3, 0.3, 0.3, 0.0);
            sound(world, dest, SoundEvents.ENTITY_PLAYER_ATTACK_SWEEP, 0.8f, 1.3f);
            n[0]++;
        }, () -> {
            if (o.isAlive() && o.getEntityWorld() == w) {
                tp(o, origin);
                particles(w, ParticleTypes.PORTAL, origin.add(0, 1, 0), 30, 0.4, 0.2);
            }
        });
        return true;
    }

    private static boolean blSwap(LivingEntity o, ServerWorld w, Scale s) {
        double p = s.p;
        LivingEntity t = lookTarget(o, w, lerp(25, 60, p));
        if (t == null) {
            bar(o, "No target in range.", Formatting.RED);
            return false;
        }
        Vec3d mine = pos(o);
        Vec3d theirs = pos(t);
        tp(o, theirs);
        o.setVelocity(Vec3d.ZERO);
        tp(t, mine);
        t.setVelocity(Vec3d.ZERO);
        foeFx(o, t, StatusEffects.BLINDNESS, 1, ticks(lerp(3, 6, p)), "Swap");
        fx(t, StatusEffects.SLOWNESS, 4, ticks(3));
        fx(t, StatusEffects.WEAKNESS, 3, ticks(4));
        hurtP(w, o, t, lerp(10, 60, p), lerp(0.03, 0.1, p), "Swap");
        fx(o, StatusEffects.RESISTANCE, 5, ticks(2));
        fx(o, StatusEffects.SPEED, 3, ticks(3));
        particles(w, ParticleTypes.PORTAL, mine.add(0, 1, 0), 30, 0.4, 0.2);
        particles(w, ParticleTypes.PORTAL, theirs.add(0, 1, 0), 30, 0.4, 0.2);
        sound(w, theirs, SoundEvents.ENTITY_ENDERMAN_TELEPORT, 1.0f, 0.9f);
        return true;
    }

    private static boolean blPhase(LivingEntity o, ServerWorld w, Scale s) {
        double p = s.p;
        int dur = ticks(lerp(5, 9, p));
        double flat = lerp(5, 28, p);
        double frac = lerp(0.01, 0.03, p);
        fx(o, StatusEffects.INVISIBILITY, 1, dur);
        fx(o, StatusEffects.SPEED, lerpI(3, 6, p), dur);
        fx(o, StatusEffects.RESISTANCE, 4, dur);
        fx(o, StatusEffects.JUMP_BOOST, 2, dur);
        fx(o, StatusEffects.SLOW_FALLING, 1, dur + 40);
        sound(w, pos(o), SoundEvents.ENTITY_ENDERMAN_TELEPORT, 1.0f, 0.5f);
        startActive(o, w, "Phase Walk", dur, (owner, world, el) -> {
            particles(world, ParticleTypes.PORTAL, pos(owner).add(0, 1, 0), 8, 0.4, 0.2);
            if (el % 5 == 0) {
                for (LivingEntity e : foesAt(owner, world, pos(owner), 3.5)) {
                    chipP(world, owner, e, flat, frac, "Phase Walk");
                    fx(e, StatusEffects.SLOWNESS, 3, 20);
                    world.spawnParticles(ParticleTypes.SWEEP_ATTACK, e.getX(), e.getY() + 1, e.getZ(), 1, 0, 0, 0, 0);
                }
            }
        }, () -> { });
        return true;
    }

    private static boolean blSlash(LivingEntity o, ServerWorld w, Scale s) {
        double p = s.p;
        double range = lerp(28, 90, p);
        double width = lerp(2.5, 4.5, p);
        double flat = lerp(15, 110, p);
        double frac = lerp(0.04, 0.12, p);
        Vec3d a = o.getEyePos().add(0, -0.3, 0);
        Vec3d b = a.add(o.getRotationVec(1.0F).multiply(range));
        sound(w, pos(o), SoundEvents.ENTITY_PLAYER_ATTACK_SWEEP, 1.5f, 0.5f);
        startActive(o, w, "Dimensional Slash", 8, (owner, world, el) -> {
            if (el == 0 || el == 6) {
                line(world, ParticleTypes.END_ROD, a, b, 1.0);
                line(world, ParticleTypes.SWEEP_ATTACK, a, b, 5.0);
                for (LivingEntity e : world.getEntitiesByClass(LivingEntity.class, new Box(a, b).expand(width + 1.0),
                        x -> validFoe(owner, x))) {
                    if (distToSegment(mid(e), a, b) <= width) {
                        chipP(world, owner, e, flat, frac, "Dimensional Slash");
                    }
                }
                sound(world, a, SoundEvents.ENTITY_WARDEN_SONIC_BOOM, 0.8f, 1.6f);
            }
        }, () -> { });
        return true;
    }

    private static boolean blCuts(LivingEntity o, ServerWorld w, Scale s) {
        double r = 35;
        int dur = ticks(5);
        if (foes(o, w, r).isEmpty()) {
            bar(o, "No enemies nearby.", Formatting.RED);
            return false;
        }
        fx(o, StatusEffects.RESISTANCE, 5, dur + 40);
        fx(o, StatusEffects.SPEED, 6, dur + 40);
        fx(o, StatusEffects.SLOW_FALLING, 1, dur + 60);
        sound(w, pos(o), SoundEvents.ENTITY_WITHER_SPAWN, 1.0f, 1.8f);
        startActive(o, w, "Infinite Cuts", dur, (owner, world, el) -> {
            owner.setVelocity(Vec3d.ZERO);
            if (el % 2 == 0) {
                List<LivingEntity> list = foesAt(owner, world, pos(owner), r);
                if (!list.isEmpty()) {
                    LivingEntity t = list.get(ThreadLocalRandom.current().nextInt(list.size()));
                    Vec3d dest = landNear(world, owner, t);
                    line(world, ParticleTypes.SWEEP_ATTACK, pos(owner).add(0, 1, 0), dest.add(0, 1, 0), 2.0);
                    tp(owner, dest);
                    for (LivingEntity e : foesAt(owner, world, dest, 4.0)) {
                        chipP(world, owner, e, 25, 0.025, "Infinite Cuts");
                        world.spawnParticles(ParticleTypes.SWEEP_ATTACK, e.getX(), e.getY() + 1, e.getZ(),
                                2, 0.4, 0.4, 0.4, 0.0);
                    }
                    sound(world, dest, SoundEvents.ENTITY_PLAYER_ATTACK_SWEEP, 0.8f, 1.5f);
                }
            }
        }, () -> { });
        return true;
    }

    // ======================================================================
    // 7. GRAVITY
    // ======================================================================

    private static final Map<UUID, Vec3d> GV_BODY_TARGET = new HashMap<>();

    /** Moves anything free-floating (mobs, players, items, projectiles) toward or away from a point. */
    private static void gravityMove(ServerWorld w, LivingEntity o, Vec3d c, double r, double force, boolean pushMode) {
        for (Entity e : w.getOtherEntities(o, Box.of(c, r * 2, r * 2, r * 2), x -> {
            if (x == o || x.isSpectator() || FROZEN_GLOBAL.contains(x.getUuid()) || isAlly(o, x)) return false;
            if (x instanceof ProjectileEntity || x instanceof ItemEntity || x instanceof FallingBlockEntity
                    || x instanceof TntEntity) return true;
            return x instanceof LivingEntity && validFoe(o, x);
        })) {
            Vec3d to = c.subtract(mid(e));
            double d = to.length();
            if (d > r) continue;
            if (e instanceof LivingEntity) {
                WEIGHED.put(e.getUuid(), TICK + 80);
                WEIGHT_BONUS.put(e.getUuid(), 0.06 * skill(o, "weight"));
            }
            Vec3d dir;
            if (pushMode) {
                dir = d < 0.01 ? new Vec3d(0, 1, 0) : to.normalize().multiply(-1);
            } else {
                if (d < 1.2) continue;
                dir = to.normalize();
            }
            double f = force * (e instanceof LivingEntity ? 1.0 : 1.6);
            if (e instanceof ProjectileEntity) {
                e.setVelocity(dir.multiply(Math.max(0.6, f)));
            } else {
                launch(e, e.getVelocity().multiply(0.5).add(dir.multiply(Math.min(f, pushMode ? f : Math.max(0.2, d * 0.4)))));
            }
        }
    }

    private static boolean gvAttract(LivingEntity o, ServerWorld w, Scale s) {
        return gvPull(o, w, s, false);
    }

    private static boolean gvRepulse(LivingEntity o, ServerWorld w, Scale s) {
        return gvPull(o, w, s, true);
    }

    /** Pure control: moves creatures, items and projectiles, deals no damage. */
    private static boolean gvPull(LivingEntity o, ServerWorld w, Scale s, boolean push) {
        double p = s.p;
        Vec3d c = lookPoint(o, w, lerp(18, 40, p));
        if (!push) c = c.add(0, 0.5, 0);
        final Vec3d center = c;
        double r = lerp(9, 20, p);
        int dur = ticks(lerp(2.5, 5, p));
        double force = lerp(0.8, 1.6, p) * (1.0 + (push ? 0.25 * skill(o, "red") : 0.2 * skill(o, "blue")));
        String label = push ? "Repulse" : "Attract";
        final int red = push ? skill(o, "red") : 0;
        final int blue = push ? 0 : skill(o, "blue");
        if (red > 0) {
            for (LivingEntity e : foesAt(o, w, center, r * 0.7)) {
                double m = wmul(e);
                hurtP(w, o, e, lerp(10, 70, p) * (0.5 + 0.3 * red) * m, lerp(0.02, 0.08, p) * red / 3.0 * m, "Repulse Blast");
                if (e.isAlive()) pushAway(e, center, 1.0 + 0.3 * red);
            }
            ring(w, ParticleTypes.EXPLOSION, center.add(0, 0.5, 0), Math.min(r * 0.7, 10), 24);
            sound(w, center, SoundEvents.ENTITY_GENERIC_EXPLODE.value(), 1.2f, 0.8f);
        }
        sound(w, center, SoundEvents.ENTITY_EVOKER_CAST_SPELL, 1.2f, 0.6f);
        startActive(o, w, label, dur, (owner, world, el) -> {
            gravityMove(world, owner, center, r, force, push);
            if (el % 10 == 0) {
                for (LivingEntity e : foesAt(owner, world, center, r)) {
                    foeFx(owner, e, StatusEffects.SLOWNESS, 1, 30, label);
                }
            }
            if (el % 3 == 0) {
                particles(world, push ? ParticleTypes.END_ROD : ParticleTypes.REVERSE_PORTAL,
                        center, 25, Math.min(r * 0.25, 4), 0.2);
                ring(world, push ? ParticleTypes.END_ROD : ParticleTypes.PORTAL, center, Math.max(1.0, r * 0.6), 20);
            }
        }, () -> {
            if (blue > 0 && o.isAlive()) {
                for (LivingEntity e : foesAt(o, w, center, Math.max(3.0, r * 0.5))) {
                    double m = wmul(e);
                    hurtP(w, o, e, lerp(8, 60, p) * (0.5 + 0.3 * blue) * m, lerp(0.02, 0.08, p) * blue / 3.0 * m, "Attract Crush");
                }
                ring(w, ParticleTypes.REVERSE_PORTAL, center.add(0, 0.5, 0), Math.max(2.0, r * 0.5), 30);
                sound(w, center, SoundEvents.ENTITY_GENERIC_EXPLODE.value(), 1.0f, 0.6f);
            }
            sound(w, center, SoundEvents.BLOCK_BEACON_DEACTIVATE, 0.9f, 0.8f);
        });
        return true;
    }

    private static boolean gvInfinity(LivingEntity o, ServerWorld w, Scale s) {
        if (o instanceof ServerPlayerEntity sp) {
            toggleInfinity(sp);
        }
        return false; // a toggle never uses a cooldown
    }

    /** Telegraphed heavy hit: dodgeable, but brutal when it lands, and better on Weighed enemies. */
    private static boolean gvSlam(LivingEntity o, ServerWorld w, Scale s) {
        double p = s.p;
        Vec3d c = lookPoint(o, w, lerp(20, 36, p));
        double r = lerp(4.5, 9, p) * (1.0 + 0.1 * skill(o, "slam"));
        double flat = lerp(10, 80, p) * (1.0 + 0.15 * skill(o, "slam"));
        double frac = lerp(0.04, 0.14, p);
        int delay = 14;
        sound(w, c, SoundEvents.ENTITY_EVOKER_CAST_SPELL, 1.2f, 0.5f);
        startActive(o, w, "Gravity Slam", delay, (owner, world, el) -> {
            double shrink = r * (1.0 - (double) el / delay) + 0.5;
            ring(world, ParticleTypes.REVERSE_PORTAL, c.add(0, 0.2, 0), shrink, 30);
            if (el % 3 == 0) particles(world, ParticleTypes.PORTAL, c.add(0, 4, 0), 10, 0.5, 0.2);
        }, () -> {
            if (!o.isAlive()) return;
            for (LivingEntity e : foesAt(o, w, c, r)) {
                double m = wmul(e);
                hurtP(w, o, e, flat * m, frac * m, "Gravity Slam");
                if (e.isAlive()) {
                    foeFx(o, e, StatusEffects.SLOWNESS, 5, 50, "Gravity Slam");
                    launch(e, new Vec3d(0, -1.6, 0));
                }
            }
            ring(w, ParticleTypes.EXPLOSION, c.add(0, 0.3, 0), Math.min(r, 10), 20);
            particles(w, ParticleTypes.EXPLOSION, c.add(0, 0.5, 0), 3, r * 0.2, 0.0);
            sound(w, c, SoundEvents.ENTITY_GENERIC_EXPLODE.value(), 1.3f, 0.6f);
        });
        return true;
    }

    /** Mobility that fights: fly toward a point, land with a shockwave that drags enemies in and slams them. */
    /** Reel yourself to the point you look at (a pull on yourself), towing enemies and landing with a burst. */
    private static boolean gvPullStep(LivingEntity o, ServerWorld w, Scale s) {
        double p = s.p;
        int step = skill(o, "step");
        Vec3d c = lookPoint(o, w, lerp(30, 70, p));
        Vec3d to = c.subtract(mid(o));
        double dist = to.length();
        if (dist < 3.0) {
            bar(o, "Look at somewhere farther away.", Formatting.RED);
            return false;
        }
        Vec3d dir = to.normalize();
        double speed = Math.min(lerp(2.2, 3.4, p) * (1.0 + 0.1 * step), 0.8 + dist * 0.12);
        launch(o, dir.multiply(speed));
        fx(o, StatusEffects.SLOW_FALLING, 1, ticks(6));
        fx(o, StatusEffects.RESISTANCE, 3, ticks(2));
        double r = lerp(6, 12, p) * (1.0 + 0.1 * step);
        double flat = lerp(8, 60, p) * (1.0 + 0.15 * step + 0.1 * skill(o, "blue"));
        double frac = lerp(0.02, 0.07, p) * (1.0 + 0.15 * step);
        boolean[] landed = {false};
        sound(w, pos(o), SoundEvents.ENTITY_FIREWORK_ROCKET_LAUNCH, 1.0f, 0.8f);
        startActive(o, w, "Pull Step", ticks(4), (owner, world, el) -> {
            gravityMove(world, owner, pos(owner).add(0, 1, 0), r, 0.6, false);
            particles(world, ParticleTypes.REVERSE_PORTAL, pos(owner).add(0, 1, 0), 8, 0.3, 0.1);
            if (landed[0] || el < 4) return;
            if (owner.isOnGround() || owner.squaredDistanceTo(c) < 4.0) {
                landed[0] = true;
                Vec3d at = pos(owner);
                for (LivingEntity e : foesAt(owner, world, at, r * 0.8)) {
                    double m = wmul(e);
                    hurtP(world, owner, e, flat * m, frac * m, "Pull Step");
                    if (e.isAlive()) foeFx(owner, e, StatusEffects.SLOWNESS, 3, 40, "Pull Step");
                }
                ring(world, ParticleTypes.REVERSE_PORTAL, at.add(0, 0.3, 0), r * 0.8, 36);
                sound(world, at, SoundEvents.ENTITY_GENERIC_EXPLODE.value(), 1.0f, 0.8f);
            }
        }, () -> { });
        return true;
    }

    /** Blast yourself away from where you look: a repulsion shockwave at your feet and a launch out of danger. */
    private static boolean gvPushStep(LivingEntity o, ServerWorld w, Scale s) {
        double p = s.p;
        int step = skill(o, "step");
        Vec3d look = o.getRotationVec(1.0F);
        Vec3d horiz = new Vec3d(-look.x, 0, -look.z);
        Vec3d dir = horiz.lengthSquared() < 1.0E-4 ? new Vec3d(0, 0, 1) : horiz.normalize();
        Vec3d at = pos(o);
        double r = lerp(5, 10, p) * (1.0 + 0.1 * step);
        double flat = lerp(10, 70, p) * (1.0 + 0.15 * step + 0.1 * skill(o, "red"));
        double frac = lerp(0.02, 0.08, p) * (1.0 + 0.15 * step);
        for (LivingEntity e : foesAt(o, w, at, r)) {
            double m = wmul(e);
            hurtP(w, o, e, flat * m, frac * m, "Push Step");
            if (e.isAlive()) {
                pushAway(e, at, 1.2 + 0.1 * step);
                foeFx(o, e, StatusEffects.SLOWNESS, 2, 30, "Push Step");
            }
        }
        ring(w, ParticleTypes.EXPLOSION, at.add(0, 0.4, 0), Math.min(r, 10), 24);
        sound(w, at, SoundEvents.ENTITY_GENERIC_EXPLODE.value(), 1.2f, 0.9f);
        launch(o, dir.multiply(lerp(1.8, 3.0, p) * (1.0 + 0.1 * step)).add(0, 0.7, 0));
        fx(o, StatusEffects.SLOW_FALLING, 1, ticks(5));
        fx(o, StatusEffects.RESISTANCE, 3, ticks(2));
        return true;
    }

    private static boolean gvCrush(LivingEntity o, ServerWorld w, Scale s) {
        double p = s.p;
        LivingEntity t = lookTarget(o, w, lerp(25, 50, p));
        if (t == null) {
            bar(o, "No target in range.", Formatting.RED);
            return false;
        }
        int dur = ticks(lerp(2, 3.5, p));
        alert(t, o, "Crush");
        sound(w, pos(t), SoundEvents.ENTITY_EVOKER_CAST_SPELL, 1.0f, 0.5f);
        startActive(o, w, "Crush", dur, (owner, world, el) -> {
            if (!t.isAlive()) return;
            push(t, new Vec3d(0, -0.6, 0));
            if (el % 5 == 0) {
                fx(t, StatusEffects.SLOWNESS, 7, 12);
                particles(world, ParticleTypes.REVERSE_PORTAL, pos(t).add(0, 1, 0), 15, 0.4, 0.2);
            }
        }, () -> {
            if (t.isAlive()) {
                execute(w, o, t, "Crush");
                particles(w, ParticleTypes.EXPLOSION, pos(t).add(0, 1, 0), 2, 0.3, 0.0);
            }
        });
        return true;
    }

    private static boolean gvBlackHole(LivingEntity o, ServerWorld w, Scale s) {
        double p = s.p;
        Vec3d c = lookPoint(o, w, 40).add(0, 1.0, 0);
        double r = lerp(10, 20, p);
        int dur = ticks(lerp(4, 7, p));
        double flat = lerp(5, 28, p);
        double frac = lerp(0.015, 0.05, p);
        sound(w, c, SoundEvents.ENTITY_WARDEN_EMERGE, 1.5f, 0.5f);
        startActive(o, w, "Black Hole", dur, (owner, world, el) -> {
            particles(world, ParticleTypes.PORTAL, c, 30, Math.min(r * 0.3, 5), 0.5);
            particles(world, ParticleTypes.SQUID_INK, c, 6, 1.0, 0.02);
            gravityMove(world, owner, c, r, 0.55, false);
            if (el % 10 == 0) {
                for (LivingEntity e : foesAt(owner, world, c, r)) {
                    foeFx(owner, e, StatusEffects.SLOWNESS, 3, 25, "Black Hole");
                    hurtP(world, owner, e, flat * wmul(e), frac * wmul(e), "Black Hole");
                }
            }
        }, () -> {
            for (LivingEntity e : foesAt(o, w, c, 4.0)) {
                hurtP(w, o, e, flat * 3, frac * 3, "Black Hole");
            }
            w.spawnParticles(ParticleTypes.EXPLOSION_EMITTER, c.x, c.y, c.z, 3, 1.0, 1.0, 1.0, 0.0);
            sound(w, c, SoundEvents.ENTITY_GENERIC_EXPLODE.value(), 1.5f, 0.5f);
        });
        return true;
    }

    private static boolean gvZone(LivingEntity o, ServerWorld w, Scale s) {
        double p = s.p;
        double r = lerp(10, 20, p);
        int dur = ticks(lerp(3, 5, p));
        double flat = lerp(16, 90, p);
        double frac = lerp(0.06, 0.18, p);
        Vec3d c = lookPoint(o, w, 35);
        List<LivingEntity> list = foesAt(o, w, c, r);
        if (list.isEmpty()) {
            bar(o, "Nothing in the zone.", Formatting.RED);
            return false;
        }
        Set<UUID> floated = new HashSet<>();
        for (LivingEntity e : list) {
            floated.add(e.getUuid());
            foeFx(o, e, StatusEffects.LEVITATION, 2, dur, "Anti-Gravity Zone");
            fx(e, StatusEffects.SLOWNESS, 3, dur);
        }
        sound(w, c, SoundEvents.ENTITY_EVOKER_CAST_SPELL, 1.2f, 1.4f);
        startActive(o, w, "Anti-Gravity Zone", dur, (owner, world, el) -> {
            if (el % 4 == 0) ring(world, ParticleTypes.END_ROD, c.add(0, 0.5, 0), r, 40);
            if (el % 20 == 10) {
                for (UUID fid : floated) {
                    Entity x = world.getEntity(fid);
                    if (x instanceof LivingEntity fe && fe.isAlive()) chipP(world, owner, fe, flat * 0.2, frac * 0.2, "Anti-Gravity Zone");
                }
            }
        }, () -> {
            for (UUID fid : floated) {
                Entity x = w.getEntity(fid);
                if (x instanceof LivingEntity le && le.isAlive()) {
                    le.removeStatusEffect(StatusEffects.LEVITATION);
                    launch(le, new Vec3d(0, -2.5, 0));
                    hurtP(w, o, le, flat * wmul(le), frac * wmul(le), "Zone Drop");
                }
            }
            sound(w, c, SoundEvents.ENTITY_GENERIC_EXPLODE.value(), 1.0f, 0.7f);
        });
        return true;
    }

    private static boolean gvCollapse(LivingEntity o, ServerWorld w, Scale s) {
        Vec3d c = lookPoint(o, w, 45).add(0, 1.0, 0);
        double r = 28;
        int dur = ticks(5);
        fx(o, StatusEffects.RESISTANCE, 5, ticks(6));
        sound(w, c, SoundEvents.ENTITY_WARDEN_EMERGE, 1.5f, 0.5f);
        startActive(o, w, "Collapse", dur, (owner, world, el) -> {
            particles(world, ParticleTypes.PORTAL, c, 40, Math.min(r * 0.3, 7), 0.5);
            particles(world, ParticleTypes.SQUID_INK, c, 8, 1.2, 0.02);
            if (el % 4 == 0) {
                double shrink = Math.max(1.0, 12.0 * (1.0 - (double) el / dur));
                ring(world, ParticleTypes.REVERSE_PORTAL, c.add(0, 0.5, 0), shrink, 40);
            }
            gravityMove(world, owner, c, r, 0.8, false);
            if (el % 10 == 0) {
                for (LivingEntity e : foesAt(owner, world, c, r)) {
                    foeFx(owner, e, StatusEffects.SLOWNESS, 4, 25, "Collapse");
                    hurtP(world, owner, e, 28 * wmul(e), 0.08 * wmul(e), "Collapse");
                }
            }
        }, () -> {
            for (LivingEntity e : foesAt(o, w, c, 6.0)) {
                if (!purge(w, o, e, 70, "Collapse")) hurtP(w, o, e, 110, 0.40, "Collapse");
            }
            w.spawnParticles(ParticleTypes.EXPLOSION_EMITTER, c.x, c.y, c.z, 6, 2.0, 1.0, 2.0, 0.0);
            sound(w, c, SoundEvents.ENTITY_GENERIC_EXPLODE.value(), 2.0f, 0.5f);
        });
        return true;
    }

    // ======================================================================
    // 8. LEECH
    // ======================================================================

    private static boolean lcPrimary(LivingEntity o, ServerWorld w, Scale s) {
        double p = s.p;
        double r = lerp(6, 24, p);
        List<LivingEntity> list = foes(o, w, r);
        if (list.isEmpty()) {
            bar(o, "No enemies nearby.", Formatting.RED);
            return false;
        }
        int n = list.size();
        double mult = Math.min(4.0, 1.0 + 0.3 * (n - 1));
        double pct = lerp(0.12, 0.34, p);
        double cap = lerp(8, 110, p);
        double total = 0;
        for (LivingEntity e : list) {
            double drain = Math.min(e.getHealth() * pct, cap) * mult;
            hurt(w, o, e, drain, "Leech");
            total += drain;
            if (e.isAlive()) fx(e, StatusEffects.WEAKNESS, 2, ticks(5));
            line(w, ParticleTypes.SOUL, mid(e), o.getEyePos(), 1.5);
            particles(w, ParticleTypes.DAMAGE_INDICATOR, mid(e), 5, 0.3, 0.1);
        }
        o.heal((float) (total * Math.min(1.2, 0.3 + 0.1 * n)));
        int lvl = (int) Math.min(40, Math.ceil(lerp(1, 20, p) * (1.0 + 0.2 * (n - 1))));
        fx(o, StatusEffects.ABSORPTION, lvl, ticks(30));
        int pl = skill(o, "plague");
        if (pl > 0) {
            List<LivingEntity> infected = new ArrayList<>(list);
            double bleed = lerp(2, 18, p) * (0.5 + 0.25 * pl);
            startActive(o, w, "Plague", ticks(2 + pl), (owner, world, el) -> {
                if (el % 10 != 0) return;
                double got = 0;
                for (LivingEntity e : infected) {
                    if (!e.isAlive()) continue;
                    double d = bleed + e.getMaxHealth() * 0.004;
                    chip(world, owner, e, d, "Plague");
                    got += d;
                }
                owner.heal((float) Math.min(got * 0.5, 30.0));
            }, () -> { });
        }
        sound(w, pos(o), SoundEvents.ENTITY_VEX_CHARGE, 1.0f, 0.7f);
        bar(o, String.format(Locale.ROOT, "Drained %d enem%s (x%.1f power)", n, n == 1 ? "y" : "ies", mult),
                Formatting.DARK_RED);
        return true;
    }

    private static boolean lcTether(LivingEntity o, ServerWorld w, Scale s) {
        double p = s.p;
        LivingEntity t = lookTarget(o, w, lerp(15, 36, p));
        if (t == null) {
            bar(o, "No target in range.", Formatting.RED);
            return false;
        }
        int dur = ticks(lerp(5, 9, p));
        double flat = lerp(4, 40, p);
        double frac = lerp(0.015, 0.05, p);
        double leash = lerp(8, 12, p);
        alert(t, o, "Blood Tether");
        fx(t, StatusEffects.GLOWING, 1, dur);
        sound(w, pos(o), SoundEvents.ENTITY_VEX_CHARGE, 1.0f, 0.9f);
        startActive(o, w, "Blood Tether", dur, (owner, world, el) -> {
            if (!t.isAlive()) return;
            line(world, ParticleTypes.SOUL, mid(t), owner.getEyePos(), 1.2);
            if (el % 10 == 0) {
                double d = flat + t.getMaxHealth() * frac;
                chip(world, owner, t, d, "Blood Tether");
                owner.heal((float) (d * 0.6));
            }
            double dist = t.distanceTo(owner);
            if (dist > leash) {
                Vec3d back = pos(owner).subtract(pos(t)).normalize();
                push(t, back.multiply(Math.min(1.2, (dist - leash) * 0.15 + 0.2)));
            }
        }, () -> { });
        return true;
    }

    private static boolean lcFrenzy(LivingEntity o, ServerWorld w, Scale s) {
        double p = s.p;
        UUID id = o.getUuid();
        int dur = ticks(lerp(8, 14, p));
        LIFESTEAL_UNTIL.put(id, TICK + dur);
        fx(o, StatusEffects.STRENGTH, lerpI(2, 8, p), dur);
        fx(o, StatusEffects.SPEED, 2, dur);
        fx(o, StatusEffects.REGENERATION, 2, dur);
        fx(o, StatusEffects.HASTE, 3, dur);
        sound(w, pos(o), SoundEvents.ENTITY_RAVAGER_ROAR, 1.0f, 1.4f);
        startActive(o, w, "Frenzy", dur, (owner, world, el) -> {
            if (el % 4 == 0) particles(world, ParticleTypes.DAMAGE_INDICATOR, pos(owner).add(0, 1, 0), 6, 0.5, 0.1);
        }, () -> LIFESTEAL_UNTIL.remove(id));
        return true;
    }

    private static boolean lcParasite(LivingEntity o, ServerWorld w, Scale s) {
        double p = s.p;
        double r = lerp(12, 24, p);
        int dur = ticks(lerp(8, 14, p));
        double flat = lerp(3, 28, p);
        double frac = lerp(0.01, 0.04, p);
        List<LivingEntity> list = foes(o, w, r);
        if (list.isEmpty()) {
            bar(o, "No enemies nearby.", Formatting.RED);
            return false;
        }
        Set<UUID> infected = new HashSet<>();
        for (LivingEntity e : list) {
            infected.add(e.getUuid());
            alert(e, o, "Parasite");
            fx(e, StatusEffects.GLOWING, 1, dur);
        }
        sound(w, pos(o), SoundEvents.ENTITY_VEX_CHARGE, 1.0f, 0.5f);
        startActive(o, w, "Parasite", dur, (owner, world, el) -> {
            if (el % 10 != 0) return;
            double total = 0;
            int n = 0;
            for (UUID eid : infected) {
                Entity x = world.getEntity(eid);
                if (!(x instanceof LivingEntity le) || !le.isAlive()) continue;
                double d = flat + le.getMaxHealth() * frac;
                chip(world, owner, le, d, "Parasite");
                total += d;
                n++;
                line(world, ParticleTypes.SOUL, mid(le), owner.getEyePos(), 1.5);
            }
            if (total > 0) owner.heal((float) (total * (0.35 + 0.08 * Math.min(n, 10))));
        }, () -> { });
        return true;
    }

    private static boolean lcNova(LivingEntity o, ServerWorld w, Scale s) {
        double p = s.p;
        double r = lerp(10, 22, p);
        float absorb = o.getAbsorptionAmount();
        double dmg = lerp(25, 170, p) + absorb * 2.5;
        o.setAbsorptionAmount(0f);
        o.removeStatusEffect(StatusEffects.ABSORPTION);
        double dealt = 0;
        Vec3d c = pos(o);
        for (LivingEntity e : foesAt(o, w, c, r)) {
            hurtP(w, o, e, dmg, 0.05, "Blood Nova");
            dealt += dmg;
            if (e.isAlive()) pushAway(e, c, 1.3);
        }
        o.heal((float) Math.min(dealt * 0.25, 120));
        fx(o, StatusEffects.RESISTANCE, 3, ticks(4));
        ring(w, ParticleTypes.DAMAGE_INDICATOR, c.add(0, 1, 0), Math.min(r, 12), 40);
        particles(w, ParticleTypes.EXPLOSION, c.add(0, 1, 0), 4, 1.5, 0.0);
        sound(w, c, SoundEvents.ENTITY_GENERIC_EXPLODE.value(), 1.2f, 0.8f);
        return true;
    }

    private static boolean lcFeast(LivingEntity o, ServerWorld w, Scale s) {
        double r = 32;
        int dur = ticks(6);
        if (foes(o, w, r).isEmpty()) {
            bar(o, "No enemies nearby.", Formatting.RED);
            return false;
        }
        fx(o, StatusEffects.RESISTANCE, 4, dur + 20);
        fx(o, StatusEffects.STRENGTH, 8, dur);
        fx(o, StatusEffects.ABSORPTION, 40, ticks(30));
        sound(w, pos(o), SoundEvents.ENTITY_WITHER_SPAWN, 1.2f, 0.7f);
        startActive(o, w, "Feast of Souls", dur, (owner, world, el) -> {
            if (el % 2 == 0) {
                for (LivingEntity pe : foes(owner, world, r)) {
                    Vec3d in = pos(owner).subtract(pos(pe));
                    if (in.length() > 3.0) push(pe, in.normalize().multiply(0.12));
                }
            }
            if (el % 10 != 0) return;
            double total = 0;
            List<LivingEntity> list = foes(owner, world, r);
            double mult = Math.min(3.0, 1.0 + 0.2 * (list.size() - 1));
            for (LivingEntity e : list) {
                double d = (20 + e.getMaxHealth() * 0.08) * mult;
                hurt(world, owner, e, d, "Feast of Souls");
                total += d;
                line(world, ParticleTypes.SOUL, mid(e), owner.getEyePos(), 2.0);
            }
            owner.heal((float) Math.min(total * 0.4, 100));
            particles(world, ParticleTypes.SOUL, pos(owner).add(0, 1, 0), 25, 1.0, 0.1);
        }, () -> {
            if (o.isAlive()) {
                for (LivingEntity de : foes(o, w, 7)) purge(w, o, de, 40, "Feast of Souls");
                sound(w, pos(o), SoundEvents.ENTITY_WARDEN_SONIC_BOOM, 1.2f, 0.7f);
            }
        });
        return true;
    }

    // ======================================================================
    // 9. MARK
    // ======================================================================

    private static void markEntity(LivingEntity o, ServerWorld w, LivingEntity t, int dur, double p) {
        MARKS.computeIfAbsent(o.getUuid(), k -> new HashMap<>()).put(t.getUuid(), TICK + dur);
        foeFx(o, t, StatusEffects.GLOWING, 1, dur, "Mark");
        int spr = skill(o, "spread");
        if (spr > 0) {
            int made = 0;
            for (LivingEntity e : foesAt(o, w, pos(t), 8)) {
                if (e == t) continue;
                if (made >= spr * 2) break;
                MARKS.computeIfAbsent(o.getUuid(), k -> new HashMap<>()).put(e.getUuid(), TICK + dur);
                fx(e, StatusEffects.GLOWING, 1, dur);
                made++;
            }
        }
        fx(t, StatusEffects.SLOWNESS, lerpI(0, 2, p), Math.min(dur, ticks(4)));
        particles(w, ParticleTypes.ENCHANTED_HIT, pos(t).add(0, t.getHeight() + 0.3, 0), 15, 0.3, 0.2);
    }

    /** Aim assist: the enemy you look at, otherwise the best visible enemy in front of you. */
    private static LivingEntity huntTarget(LivingEntity o, ServerWorld w, double range) {
        LivingEntity t = lookTarget(o, w, range);
        if (t != null) return t;
        Vec3d look = o.getRotationVec(1.0F);
        LivingEntity best = null;
        double bs = -100.0;
        for (LivingEntity e : foes(o, w, range)) {
            Vec3d to = mid(e).subtract(o.getEyePos());
            double d = to.length();
            if (d < 0.5 || !o.canSee(e)) continue;
            double dot = to.normalize().dotProduct(look);
            if (dot < 0.5) continue;
            double score = dot * 2.0 - d / range;
            if (score > bs) {
                bs = score;
                best = e;
            }
        }
        return best;
    }

    private static boolean mkPrimary(LivingEntity o, ServerWorld w, Scale s) {
        double p = s.p;
        LivingEntity target = huntTarget(o, w, lerp(20, 60, p) * (1.0 + 0.15 * skill(o, "sniper")));
        if (target == null) {
            bar(o, "No target in range.", Formatting.RED);
            return false;
        }
        int dur = ticks(lerp(10, 20, p));
        markEntity(o, w, target, dur, p);
        line(w, ParticleTypes.END_ROD, o.getEyePos(), mid(target), 0.7);
        chipP(w, o, target, lerp(6, 40, p) * sniperMul(o), lerp(0.01, 0.03, p) * sniperMul(o), "Mark");
        fx(o, StatusEffects.SPEED, lerpI(1, 3, p), ticks(4));
        sound(w, pos(o), SoundEvents.BLOCK_AMETHYST_BLOCK_CHIME, 1.5f, 1.5f);
        return true;
    }

    private static boolean mkVolley(LivingEntity o, ServerWorld w, Scale s) {
        double p = s.p;
        UUID id = o.getUuid();
        double range = lerp(30, 70, p);
        LivingEntity first = huntTarget(o, w, range);
        List<LivingEntity> targets = new ArrayList<>();
        int maxT = lerpI(1, 5, p);
        if (first != null) targets.add(first);
        Map<UUID, Long> mm = MARKS.get(id);
        List<LivingEntity> all = new ArrayList<>(foes(o, w, range));
        all.sort(Comparator.comparingDouble((LivingEntity x) -> x.squaredDistanceTo(o)));
        if (mm != null) {
            for (LivingEntity e : all) {
                if (targets.size() >= maxT) break;
                if (!targets.contains(e) && mm.containsKey(e.getUuid())) targets.add(e);
            }
        }
        for (LivingEntity e : all) {
            if (targets.size() >= maxT) break;
            if (!targets.contains(e) && e.distanceTo(o) <= lerp(20, 40, p)) targets.add(e);
        }
        if (targets.isEmpty()) {
            bar(o, "No target in range.", Formatting.RED);
            return false;
        }
        int strikes = lerpI(6, 18, p);
        double flat = lerp(8, 55, p) * sniperMul(o);
        double frac = lerp(0.015, 0.035, p);
        int dur = strikes * 2 + 4;
        for (LivingEntity e : targets) markEntity(o, w, e, dur + ticks(6), p);
        sound(w, pos(o), SoundEvents.ENTITY_ARROW_SHOOT, 1.2f, 1.4f);
        startActive(o, w, "Volley", dur, (owner, world, el) -> {
            if (el % 2 != 0 || el / 2 >= strikes) return;
            int k = (int) (el / 2);
            LivingEntity t = null;
            for (int j = 0; j < targets.size(); j++) {
                LivingEntity c = targets.get((k + j) % targets.size());
                if (c.isAlive()) {
                    t = c;
                    break;
                }
            }
            if (t == null) return;
            line(world, ParticleTypes.CRIT, owner.getEyePos(), mid(t), 0.8);
            chipP(world, owner, t, flat, frac, "Seeking Volley");
            sound(world, pos(t), SoundEvents.ENTITY_ARROW_SHOOT, 0.6f, 1.2f);
        }, () -> { });
        return true;
    }

    /** Defensive: vanish, shake off hunters, reveal everything around you. */
    private static boolean mkVeil(LivingEntity o, ServerWorld w, Scale s) {
        double p = s.p;
        double r = lerp(20, 45, p);
        int dur = ticks(lerp(6, 12, p));
        fx(o, StatusEffects.INVISIBILITY, 1, dur);
        fx(o, StatusEffects.RESISTANCE, lerpI(1, 3, p), dur);
        fx(o, StatusEffects.SPEED, lerpI(2, 4, p), dur);
        fx(o, StatusEffects.NIGHT_VISION, 1, Math.max(dur, 260));
        for (LivingEntity e : foes(o, w, r)) {
            foeFx(o, e, StatusEffects.GLOWING, 1, dur, "Hunter's Veil");
        }
        particles(w, ParticleTypes.SMOKE, pos(o).add(0, 1, 0), 40, 0.6, 0.05);
        sound(w, pos(o), SoundEvents.ENTITY_ENDERMAN_TELEPORT, 1.0f, 0.6f);
        startActive(o, w, "Hunter's Veil", dur, (owner, world, el) -> {
            if (el % 10 != 0) return;
            for (MobEntity m : world.getEntitiesByClass(MobEntity.class, Box.of(pos(owner), r * 2, r * 2, r * 2),
                    x -> x.getTarget() == owner && !BOSSES.containsKey(x.getUuid()))) {
                m.setTarget(null);
            }
            particles(world, ParticleTypes.SMOKE, pos(owner).add(0, 1, 0), 8, 0.4, 0.02);
        }, () -> { });
        return true;
    }

    private static boolean mkExecution(LivingEntity o, ServerWorld w, Scale s) {
        double p = s.p;
        UUID id = o.getUuid();
        LivingEntity t = huntTarget(o, w, lerp(30, 80, p));
        if (t == null) t = markedFor(w, id, o);
        if (t == null) {
            bar(o, "No target in range.", Formatting.RED);
            return false;
        }
        double thresh = lerp(0.3, 0.5, p);
        boolean ok = isMarked(id, t.getUuid()) || t.getHealth() < t.getMaxHealth() * thresh;
        if (!ok) {
            markEntity(o, w, t, ticks(lerp(10, 20, p)), p);
            bar(o, "Target marked - use Execution again to finish it.", Formatting.GOLD);
            return false;
        }
        line(w, ParticleTypes.END_ROD, o.getEyePos(), mid(t), 0.7);
        particles(w, ParticleTypes.CRIT, mid(t), 30, 0.4, 0.4);
        execute(w, o, t, "Execution");
        fx(o, StatusEffects.SPEED, 3, ticks(4));
        sound(w, pos(t), SoundEvents.ENTITY_PLAYER_ATTACK_CRIT, 1.2f, 0.7f);
        return true;
    }

    private static boolean mkMass(LivingEntity o, ServerWorld w, Scale s) {
        double p = s.p;
        double r = lerp(25, 55, p);
        int dur = ticks(lerp(10, 22, p));
        int max = lerpI(5, 20, p);
        double flat = lerp(10, 60, p);
        double frac = lerp(0.02, 0.06, p);
        List<LivingEntity> list = new ArrayList<>(foes(o, w, r));
        if (list.isEmpty()) {
            bar(o, "No enemies nearby.", Formatting.RED);
            return false;
        }
        list.sort(Comparator.comparingDouble((LivingEntity x) -> x.squaredDistanceTo(o)));
        int n = 0;
        for (LivingEntity e : list) {
            if (n >= max) break;
            markEntity(o, w, e, dur, p);
            line(w, ParticleTypes.END_ROD, o.getEyePos(), mid(e), 1.2);
            chipP(w, o, e, flat, frac, "Dragnet");
            if (e.isAlive()) foeFx(o, e, StatusEffects.SLOWNESS, 3, ticks(3), "Dragnet");
            n++;
        }
        fx(o, StatusEffects.SPEED, lerpI(2, 4, p), dur);
        sound(w, pos(o), SoundEvents.BLOCK_AMETHYST_BLOCK_CHIME, 1.5f, 1.0f);
        bar(o, "Netted " + n + " enem" + (n == 1 ? "y" : "ies") + ".", Formatting.GOLD);
        return true;
    }

    private static boolean mkJudgement(LivingEntity o, ServerWorld w, Scale s) {
        double r = 50;
        int dur = ticks(3);
        List<LivingEntity> list = foes(o, w, r);
        Map<UUID, Long> existing = MARKS.get(o.getUuid());
        if (list.isEmpty() && (existing == null || existing.isEmpty())) {
            bar(o, "No enemies to judge.", Formatting.RED);
            return false;
        }
        Set<UUID> doomed = new HashSet<>();
        for (LivingEntity e : list) {
            doomed.add(e.getUuid());
            markEntity(o, w, e, dur + ticks(2), 1.0);
        }
        if (existing != null) doomed.addAll(existing.keySet());
        fx(o, StatusEffects.RESISTANCE, 4, dur + 20);
        fx(o, StatusEffects.STRENGTH, 8, dur);
        sound(w, pos(o), SoundEvents.ENTITY_WITHER_SPAWN, 1.2f, 1.5f);
        startActive(o, w, "Judgement", dur, (owner, world, el) -> {
            if (el % 5 != 0) return;
            for (UUID did : doomed) {
                Entity x = world.getEntity(did);
                if (x instanceof LivingEntity le && le.isAlive()) {
                    line(world, ParticleTypes.END_ROD, pos(le).add(0, 25, 0), mid(le), 1.0);
                }
            }
        }, () -> {
            if (!o.isAlive()) return;
            for (UUID did : doomed) {
                Entity x = w.getEntity(did);
                if (x instanceof LivingEntity le && le.isAlive()) {
                    strike(w, pos(le));
                    if (!purge(w, o, le, 80, "Judgement")) chipP(w, o, le, 100, 0.40, "Judgement");
                }
            }
            sound(w, pos(o), SoundEvents.ENTITY_LIGHTNING_BOLT_THUNDER, 1.5f, 0.8f);
        });
        return true;
    }

    // ======================================================================
    // 10. SURGE
    // ======================================================================

    private static final Map<UUID, SurgeState> SURGE_ST = new HashMap<>();

    private static SurgeState surgeOf(LivingEntity o) {
        SurgeState st = SURGE_ST.get(o.getUuid());
        return st != null && TICK < st.endAt ? st : null;
    }

    private static double sgBoost(LivingEntity o) {
        return surgeOf(o) != null ? 1.2 : 1.0;
    }

    private static void surgeExtend(LivingEntity o, ServerWorld w, double seconds) {
        SurgeState st = surgeOf(o);
        if (st == null) return;
        st.endAt = Math.min(st.capAt, st.endAt + ticks(seconds * Math.pow(0.6, st.stacks - 1)));
        surgeRestart(o, w, st);
    }

    private static final class SurgeState {
        int kills = 0;
        double stackKills = 0;
        long stackedAt;
        long endAt;
        long capAt;
        long extend;
        int stacks = 1;
        double baseP;
        long lastKill;
        double p;
        boolean late;
        double radius;
        int weak;
        double smite;
        final Map<UUID, LivingEntity> tracked = new HashMap<>();
    }

    private static void applySurgeBuffs(LivingEntity o, SurgeState st) {
        double p = st.p;
        int dur = 50;
        fx(o, StatusEffects.SPEED, lerpI(1, 4, p) + Math.min(3, st.kills / 4) + Math.min(3, st.stacks - 1), dur);
        fx(o, StatusEffects.JUMP_BOOST, lerpI(1, 2, p), dur);
        fx(o, StatusEffects.STRENGTH, lerpI(2, 8, p) + Math.min(st.kills, 5) + Math.min(5, st.stacks - 1), dur);
        if (st.stacks >= 2) fx(o, StatusEffects.GLOWING, 1, dur);
        fx(o, StatusEffects.HASTE, lerpI(1, 8, p), dur);
        fx(o, StatusEffects.RESISTANCE, lerpI(1, 3, p), dur);
        fx(o, StatusEffects.REGENERATION, lerpI(1, 3, p), dur);
        if (st.late) {
            fx(o, StatusEffects.FIRE_RESISTANCE, 1, dur);
            fx(o, StatusEffects.WATER_BREATHING, 1, dur);
            fx(o, StatusEffects.NIGHT_VISION, 1, 260);
        }
    }

    private static void surgeRun(LivingEntity o, ServerWorld w, SurgeState st) {
        int remaining = (int) Math.max(1L, st.endAt - TICK);
        startActive(o, w, "Surge", remaining,
                (owner, world, el) -> surgeTick(owner, world, st),
                () -> surgeEnd(o, st));
    }

    /** Replaces the running Surge timer with a longer one without running its end effects. */
    private static void surgeRestart(LivingEntity o, ServerWorld w, SurgeState st) {
        UUID id = o.getUuid();
        ACTIVES.removeIf(a -> a.owner.equals(id) && a.label.equals("Surge"));
        surgeRun(o, w, st);
    }

    private static void surgeEnd(LivingEntity o, SurgeState st) {
        SURGE_ST.remove(o.getUuid());
        surgeUnglow(o);
        st.tracked.clear();
        o.removeStatusEffect(StatusEffects.SPEED);
        o.removeStatusEffect(StatusEffects.JUMP_BOOST);
        o.removeStatusEffect(StatusEffects.STRENGTH);
        o.removeStatusEffect(StatusEffects.HASTE);
        o.removeStatusEffect(StatusEffects.RESISTANCE);
        o.removeStatusEffect(StatusEffects.REGENERATION);
        if (st.late) {
            o.removeStatusEffect(StatusEffects.FIRE_RESISTANCE);
            o.removeStatusEffect(StatusEffects.WATER_BREATHING);
            o.removeStatusEffect(StatusEffects.NIGHT_VISION);
        }
    }

    private static void surgeTick(LivingEntity o, ServerWorld w, SurgeState st) {
        if (TICK % 10 == 0) applySurgeBuffs(o, st);

        // momentum: stacks fade if you stop killing
        if (st.stacks > 1) {
            long decayAfter = Math.max((long) ticks(2.5), (long) (ticks(lerp(5, 7, st.baseP)) * Math.pow(0.72, st.stacks - 1) * (1.0 + 0.1 * skill(o, "momentum"))));
            if (TICK - st.lastKill > decayAfter) {
                st.stacks--;
                st.lastKill = TICK;
                st.p = Math.min(1.0, st.baseP + 0.03 * Math.min(st.stacks - 1, 8));
                bar(o, "Surge momentum fades: x" + st.stacks, Formatting.GRAY);
                if (st.stacks >= 2) surgeGlow(w, o, st.stacks);
                else surgeUnglow(o);
            }
        }

        if (TICK % 5 == 0) {
            for (LivingEntity e : foes(o, w, 18)) st.tracked.put(e.getUuid(), e);
        }

        int newKills = 0;
        double wsum = 0;
        var it = st.tracked.entrySet().iterator();
        while (it.hasNext()) {
            LivingEntity e = it.next().getValue();
            if (e.isAlive()) {
                if (e.getEntityWorld() != w || e.squaredDistanceTo(o) > 45 * 45) it.remove();
                continue;
            }
            Entity att = e.getAttacker();
            boolean mine = e.isDead() && att != null
                    && (att == o || o.getUuid().equals(ALLY_TO_OWNER.get(att.getUuid())));
            it.remove();
            if (mine) {
                newKills++;
                // weak mobs barely count; higher stacks need tougher kills
                // every mob counts fully; a boss counts for a whole crowd
                if (e.getCommandTags().contains(FINAL_TAG)) wsum += 15;
                else if (e.getCommandTags().contains("dp_bs_1")) wsum += 10;
                else if (e.getCommandTags().contains(BOSS_TAG)) wsum += 7;
                else wsum += 1;
            }
        }

        if (newKills > 0) {
            st.kills += newKills;
            st.stackKills += wsum;
            long[] rd = readyArr(o.getUuid());
            long refund = (long) (ticks(lerp(1.5, 2.5, Math.min(1.0, st.baseP))) * Math.pow(0.45, st.stacks - 1)
                    * (1.0 + 0.1 * skill(o, "momentum")));
            if (rd[0] > TICK) rd[0] = Math.max(TICK, rd[0] - (long) (refund * wsum));
            st.lastKill = TICK;
            st.endAt = Math.min(st.capAt, st.endAt + (long) (st.extend * Math.pow(0.6, st.stacks - 1) * wsum / (1.0 + 0.04 * st.kills)));
            applySurgeBuffs(o, st);
            particles(w, ParticleTypes.ELECTRIC_SPARK, pos(o).add(0, 1, 0), 40, 0.6, 0.3);
            sound(w, pos(o), SoundEvents.ENTITY_PLAYER_LEVELUP, 0.8f, 1.6f);
            bar(o, "Surge kill streak x" + st.kills + "!", Formatting.GOLD);
            surgeRestart(o, w, st);
            return;
        }

        double gapD = (st.kills >= 5 ? 25 : 40) * Math.pow(0.9, st.stacks - 1) * (1.0 - 0.08 * skill(o, "tempest"));
        long gap = Math.max(12L, (long) gapD);
        if (TICK % gap == 0) {
            int bolts = Math.min(4, 1 + (st.stacks - 1) / 3);
            Set<UUID> struck = new HashSet<>();
            for (int b = 0; b < bolts; b++) {
                LivingEntity t = nearestFoe(o, w, pos(o), 16, struck);
                if (t == null) break;
                struck.add(t.getUuid());
                strike(w, pos(t));
                zap(w, o.getEyePos(), mid(t));
                hurt(w, o, t, lerp(12, 110, st.p) * (1.0 + 0.2 * Math.min(st.stacks - 1, 6)) * (1.0 + 0.2 * skill(o, "tempest")) * (1.0 + 0.05 * Math.min(st.kills, 10)), "Lightning");
            }
        }

        if (TICK % 20 == 0) {
            for (LivingEntity e : foes(o, w, st.radius)) {
                foeFx(o, e, StatusEffects.NAUSEA, 1, 60, "Surge Aura");
                fx(e, StatusEffects.WEAKNESS, st.weak, 60);
            }
            particles(w, ParticleTypes.ELECTRIC_SPARK, pos(o).add(0, 1, 0), 25 + 10 * Math.min(st.stacks, 10), Math.min(st.radius * 0.3, 4), 0.2);
        }
    }

    private static boolean sgPrimary(LivingEntity o, ServerWorld w, Scale s) {
        UUID id = o.getUuid();
        SurgeState prev = surgeOf(o);
        int stacks = 1;
        if (prev != null) {
            // casting again while Surge is still running STACKS it
            stacks = prev.stacks + 1;
            double need = Math.ceil(3.0 * Math.pow(1.6, stacks - 2)); // x2: 3, x3: 5, x4: 8, x5: 13, x6: 20, x7: 33, x8: 52...
            if (TICK - prev.stackedAt < ticks(4 + 2 * prev.stacks)) {
                bar(o, "Surge is still settling. You cannot stack it again yet.", Formatting.RED);
                return false;
            }
            if (prev.stackKills < need) {
                bar(o, f("To stack Surge to x%d you need %.0f worth of kills since your last stack (%.1f so far). A boss counts for a crowd.", stacks, need, prev.stackKills), Formatting.RED);
                return false;
            }
            ACTIVES.removeIf(a -> a.owner.equals(id) && a.label.equals("Surge"));
        } else {
            cancelActives(id, "Surge");
        }
        double p = Math.min(1.0, s.p + 0.03 * Math.min(stacks - 1, 8));
        double mult = 1.0 + 0.2 * Math.min(stacks - 1, 6);

        SurgeState st = new SurgeState();
        st.stacks = stacks;
        st.baseP = s.p;
        st.lastKill = TICK;
        st.stackedAt = TICK;
        if (prev != null) st.kills = prev.kills * 2 / 3;
        st.p = p;
        st.late = s.day >= 50;
        st.radius = lerp(6, 16, p);
        st.weak = lerpI(0, 4, p);
        st.smite = lerp(12, 110, p) * (1.0 + 0.2 * skill(o, "tempest"));
        st.extend = (long) (ticks(lerp(1.0, 2.2, p)) * (1.0 + 0.06 * skill(o, "overcharge")));
        st.endAt = TICK + ticks(lerp(5, 12, p));
        st.capAt = TICK + ticks(40);
        if (prev != null) {
            st.capAt = prev.capAt;
            st.endAt = prev.endAt; // stacking never adds time
            bar(o, "SURGE x" + stacks + "!  (stronger buffs, shockwave and lightning)", Formatting.GOLD);
            surgeGlow(w, o, stacks);
        }
        applySurgeBuffs(o, st);

        double kb = lerp(0.6, 2.0, p);
        Vec3d c = pos(o);
        for (LivingEntity e : foes(o, w, st.radius)) {
            hurtP(w, o, e, lerp(4, 40, p) * mult, lerp(0.01, 0.06, p) * mult, "Surge Shockwave");
            if (e.isAlive()) {
                pushAway(e, c, kb);
                foeFx(o, e, StatusEffects.NAUSEA, 1, ticks(4), "Surge Shockwave");
            }
        }
        ring(w, ParticleTypes.ELECTRIC_SPARK, c.add(0, 0.5, 0), Math.min(st.radius, 12), 50);
        particles(w, ParticleTypes.EXPLOSION, c.add(0, 1, 0), 3, 1.5, 0.0);
        sound(w, c, SoundEvents.ENTITY_LIGHTNING_BOLT_THUNDER, 1.0f, 1.2f);

        SURGE_ST.put(id, st);
        surgeRun(o, w, st);
        return true;
    }

    private static boolean sgDash(LivingEntity o, ServerWorld w, Scale s) {
        double p = s.p;
        Vec3d look = o.getRotationVec(1.0F);
        launch(o, new Vec3d(look.x, look.y * 0.4 + 0.1, look.z).multiply(lerp(2.4, 4.0, p)));
        fx(o, StatusEffects.RESISTANCE, 5, ticks(2.5));
        fx(o, StatusEffects.SPEED, 4, ticks(4));
        Set<UUID> hit = new HashSet<>();
        sound(w, pos(o), SoundEvents.ENTITY_LIGHTNING_BOLT_THUNDER, 0.8f, 1.8f);
        surgeExtend(o, w, 0.5);
        startActive(o, w, "Thunder Dash", 16, (owner, world, el) -> {
            Vec3d c = pos(owner).add(0, 1, 0);
            world.spawnParticles(ParticleTypes.ELECTRIC_SPARK, c.x, c.y, c.z, 12, 0.4, 0.5, 0.4, 0.1);
            for (LivingEntity e : foesAt(owner, world, c, 3.5)) {
                if (hit.add(e.getUuid())) {
                    hurtP(world, owner, e, lerp(8, 60, p) * sgBoost(owner), lerp(0.02, 0.08, p) * sgBoost(owner), "Thunder Dash");
                    if (e.isAlive()) {
                        foeFx(owner, e, StatusEffects.SLOWNESS, 7, ticks(2.5), "Thunder Dash");
                        fx(e, StatusEffects.WEAKNESS, 3, ticks(2.5));
                    }
                    zap(world, c, mid(e));
                }
            }
        }, () -> { });
        return true;
    }

    private static boolean sgChain(LivingEntity o, ServerWorld w, Scale s) {
        double p = s.p;
        LivingEntity cur = lookTarget(o, w, lerp(20, 45, p));
        if (cur == null) cur = nearestFoe(o, w, pos(o), lerp(14, 30, p), Set.of());
        if (cur == null) {
            bar(o, "No enemies nearby.", Formatting.RED);
            return false;
        }
        int jumps = lerpI(5, 14, p) + (surgeOf(o) != null ? 4 : 0);
        double base = lerp(8, 70, p);
        double hop = lerp(9, 14, p);
        Set<UUID> hit = new HashSet<>();
        Vec3d from = o.getEyePos();
        int n = 0;
        while (cur != null && n < jumps) {
            strike(w, pos(cur));
            zap(w, from, mid(cur));
            hurt(w, o, cur, base * sgBoost(o) * (1.0 + 0.1 * n), "Chain Lightning");
            hit.add(cur.getUuid());
            from = mid(cur);
            cur = nearestFoe(o, w, from, hop, hit);
            n++;
        }
        bar(o, "Chain hit " + n + " target(s).", Formatting.YELLOW);
        return true;
    }

    private static boolean sgStorm(LivingEntity o, ServerWorld w, Scale s) {
        double p = s.p;
        Vec3d target = lookPoint(o, w, 55);
        double area = lerp(10, 22, p);
        double br = lerp(3, 5, p);
        double flat = lerp(10, 70, p);
        double frac = lerp(0.02, 0.08, p);
        int dur = ticks(lerp(5, 9, p));
        sound(w, pos(o), SoundEvents.ENTITY_LIGHTNING_BOLT_THUNDER, 1.5f, 0.7f);
        startActive(o, w, "Storm Call", dur, (owner, world, el) -> {
            if (el % 4 != 0) return;
            ThreadLocalRandom rnd = ThreadLocalRandom.current();
            Vec3d at = new Vec3d(target.x + (rnd.nextDouble() * 2 - 1) * area, target.y,
                    target.z + (rnd.nextDouble() * 2 - 1) * area);
            strike(world, at);
            for (LivingEntity e : foesAt(owner, world, at, br)) {
                hurtP(world, owner, e, flat * sgBoost(owner), frac * sgBoost(owner), "Storm Call");
                if (e.isAlive()) foeFx(owner, e, StatusEffects.SLOWNESS, 4, 40, "Storm Call");
            }
            world.spawnParticles(ParticleTypes.EXPLOSION, at.x, at.y + 0.5, at.z, 2, br * 0.3, 0.3, br * 0.3, 0.0);
        }, () -> { });
        return true;
    }

    private static boolean sgOverload(LivingEntity o, ServerWorld w, Scale s) {
        double p = s.p;
        double r = lerp(14, 30, p);
        int charge = ticks(lerp(2, 3, p) * (surgeOf(o) != null ? 0.5 : 1.0));
        double flat = lerp(20, 140, p);
        fx(o, StatusEffects.RESISTANCE, 5, charge + ticks(2));
        sound(w, pos(o), SoundEvents.BLOCK_BEACON_ACTIVATE, 1.2f, 1.8f);
        startActive(o, w, "Static Overload", charge, (owner, world, el) -> {
            double shrink = Math.max(1.0, r * 0.5 * (1.0 - (double) el / charge));
            ring(world, ParticleTypes.ELECTRIC_SPARK, pos(owner).add(0, 1, 0), shrink, 40);
            if (el % 10 == 0) sound(world, pos(owner), SoundEvents.ENTITY_LIGHTNING_BOLT_THUNDER, 0.5f, 1.6f);
        }, () -> {
            if (!o.isAlive()) return;
            Vec3d c = pos(o);
            for (LivingEntity e : foes(o, w, r)) {
                zap(w, o.getEyePos(), mid(e));
                strike(w, pos(e));
                hurtP(w, o, e, flat * sgBoost(o), 0.12, "Static Overload");
                if (e.isAlive()) {
                    foeFx(o, e, StatusEffects.SLOWNESS, 7, ticks(2), "Static Overload");
                    pushAway(e, c, 1.5);
                }
            }
            ring(w, ParticleTypes.EXPLOSION, c.add(0, 0.5, 0), Math.min(r, 12), 24);
            sound(w, c, SoundEvents.ENTITY_LIGHTNING_BOLT_THUNDER, 2.0f, 0.7f);
            surgeExtend(o, w, 1.0);
        });
        return true;
    }

    private static boolean sgGod(LivingEntity o, ServerWorld w, Scale s) {
        double r = 40;
        int dur = ticks(14);
        fx(o, StatusEffects.RESISTANCE, 4, dur + 20);
        fx(o, StatusEffects.STRENGTH, 10, dur);
        fx(o, StatusEffects.SPEED, 5, dur);
        fx(o, StatusEffects.HASTE, 8, dur);
        fx(o, StatusEffects.JUMP_BOOST, 3, dur);
        sound(w, pos(o), SoundEvents.ENTITY_WITHER_SPAWN, 1.2f, 1.6f);
        startActive(o, w, "Thunder God", dur, (owner, world, el) -> {
            Vec3d c = pos(owner).add(0, 1, 0);
            world.spawnParticles(ParticleTypes.ELECTRIC_SPARK, c.x, c.y, c.z, 14, 0.6, 0.8, 0.6, 0.2);
            if (el % 4 == 0) {
                List<LivingEntity> list = new ArrayList<>(foes(owner, world, r));
                list.sort(Comparator.comparingDouble((LivingEntity x) -> x.squaredDistanceTo(owner)));
                int n = 0;
                for (LivingEntity e : list) {
                    if (n >= 3) break;
                    strike(world, pos(e));
                    zap(world, owner.getEyePos(), mid(e));
                    hurtP(world, owner, e, 40, 0.05, "Thunder God");
                    n++;
                }
            }
            if (el % 20 == 0) {
                for (LivingEntity e : foes(owner, world, 10)) {
                    foeFx(owner, e, StatusEffects.SLOWNESS, 5, 40, "Thunder God");
                    fx(e, StatusEffects.NAUSEA, 1, 60);
                }
            }
        }, () -> {
            if (!o.isAlive()) return;
            for (LivingEntity e : foes(o, w, r)) {
                strike(w, pos(e));
                if (!purge(w, o, e, 50, "Thunder God")) hurtP(w, o, e, 80 * sgBoost(o), 0.25, "Thunder God");
            }
            ring(w, ParticleTypes.ELECTRIC_SPARK, pos(o).add(0, 1, 0), 12, 80);
            sound(w, pos(o), SoundEvents.ENTITY_LIGHTNING_BOLT_THUNDER, 2.0f, 0.6f);
        });
        return true;
    }

    // ======================================================================
    // BOSSES
    // ======================================================================

    private record StructBoss(RegistryKey<Structure> key, Power pw, EntityType<? extends MobEntity> type) {}

    private static final List<StructBoss> STRUCT_BOSSES = List.of(
            new StructBoss(StructureKeys.FORTRESS, Power.FIREBALL, EntityType.BLAZE),
            new StructBoss(StructureKeys.MANSION, Power.JOHNNY, EntityType.EVOKER),
            new StructBoss(StructureKeys.BASTION_REMNANT, Power.TIMESTOP, EntityType.PIGLIN_BRUTE),
            new StructBoss(StructureKeys.ANCIENT_CITY, Power.DOMAIN, EntityType.VINDICATOR),
            new StructBoss(StructureKeys.DESERT_PYRAMID, Power.REWIND, EntityType.HUSK),
            new StructBoss(StructureKeys.END_CITY, Power.BLINK, EntityType.ENDERMAN),
            new StructBoss(StructureKeys.VILLAGE_PLAINS, Power.GRAVITY, EntityType.IRON_GOLEM),
            new StructBoss(StructureKeys.VILLAGE_DESERT, Power.GRAVITY, EntityType.IRON_GOLEM),
            new StructBoss(StructureKeys.VILLAGE_SAVANNA, Power.GRAVITY, EntityType.IRON_GOLEM),
            new StructBoss(StructureKeys.VILLAGE_SNOWY, Power.GRAVITY, EntityType.IRON_GOLEM),
            new StructBoss(StructureKeys.VILLAGE_TAIGA, Power.GRAVITY, EntityType.IRON_GOLEM),
            new StructBoss(StructureKeys.MINESHAFT, Power.LEECH, EntityType.SPIDER),
            new StructBoss(StructureKeys.PILLAGER_OUTPOST, Power.MARK, EntityType.PILLAGER),
            new StructBoss(StructureKeys.SWAMP_HUT, Power.SURGE, EntityType.WITCH));

    private static final Set<Long> STRUCT_DONE = new HashSet<>();

    private static EntityType<? extends MobEntity> bossType(Power pw) {
        for (StructBoss sb : STRUCT_BOSSES) {
            if (sb.pw() == pw) return sb.type();
        }
        return EntityType.ZOMBIE;
    }

    private static void makeBoss(MobEntity m, ServerWorld w, Power pw, int day, boolean structure) {
        m.addCommandTag(BOSS_TAG);
        m.addCommandTag("dp_bp_" + pw.id);
        m.addCommandTag("dp_bd_" + day);
        m.addCommandTag("dp_bs_" + (structure ? 1 : 0));
        BOSSES.put(m.getUuid(), new BossInfo(pw, day, structure));
        m.setPersistent();
        double bp = Math.min(1.0, (day - 1) / 99.0);
        EntityAttributeInstance mh = m.getAttributeInstance(EntityAttributes.MAX_HEALTH);
        if (mh != null) mh.setBaseValue(lerp(80, 400, bp) + 90 * Math.pow(1 - bp, 2) + 100 * bp * bp);
        EntityAttributeInstance ar = m.getAttributeInstance(EntityAttributes.ARMOR);
        if (ar != null) ar.setBaseValue(lerp(3, 15, bp) + 4 * Math.pow(1 - bp, 2) + 2 * bp * bp);
        m.setHealth(m.getMaxHealth());
        String titleSuf = applyTitle(m) + (structure ? "" : envBossTitle(m, w, pw));
        m.setHealth(m.getMaxHealth());
        m.setCustomName(Text.literal(pw.display + " Boss" + titleSuf + "  [day " + day + "]").formatted(POWER_COLOR.get(pw), Formatting.BOLD));
        m.setCustomNameVisible(true);
        fx(m, StatusEffects.GLOWING, 1, StatusEffectInstance.INFINITE);
        applyGlow(w, m, pw);
    }

    private static void applyGlow(ServerWorld w, MobEntity m, Power pw) {
        try {
            Scoreboard sb = w.getServer().getScoreboard();
            String name = "dp_" + pw.id;
            Team t = sb.getTeam(name);
            if (t == null) t = sb.addTeam(name);
            t.setColor(POWER_COLOR.get(pw));
            sb.addScoreHolderToTeam(m.getUuidAsString(), t);
        } catch (Exception ex) {
            LOGGER.warn("Could not set boss glow colour", ex);
        }
    }

    private static void restoreBoss(MobEntity m, ServerWorld world) {
        if (m.getCommandTags().contains(FINAL_TAG)) {
            restoreFinal(m, world);
            return;
        }
        if (BOSSES.containsKey(m.getUuid())) return;
        Power pw = null;
        int day = 1;
        boolean structure = false;
        for (String tag : m.getCommandTags()) {
            if (tag.startsWith("dp_bp_")) pw = Power.byId(tag.substring(6));
            else if (tag.startsWith("dp_bd_")) {
                try {
                    day = Integer.parseInt(tag.substring(6));
                } catch (NumberFormatException ignored) {
                    day = 1;
                }
            } else if (tag.startsWith("dp_bs_")) structure = tag.endsWith("1");
        }
        if (pw == null) {
            m.discard();
            return;
        }
        BOSSES.put(m.getUuid(), new BossInfo(pw, day, structure));
        applyGlow(world, m, pw);
    }

    private static MobEntity spawnBoss(ServerWorld w, Power pw, Vec3d at, int day, boolean structure) {
        MobEntity m = bossType(pw).create(w, SpawnReason.MOB_SUMMONED);
        if (m == null) return null;
        Vec3d spot = at;
        m.setPosition(at.x, at.y, at.z);
        if (!hasRoom(w, m, at)) {
            for (int i = 0; i < 12; i++) {
                double a = Math.PI * 2 * i / 12.0;
                Vec3d c = at.add(Math.cos(a) * 2.5, 0, Math.sin(a) * 2.5);
                if (hasRoom(w, m, c)) {
                    spot = c;
                    break;
                }
            }
        }
        m.setPosition(spot.x, spot.y, spot.z);
        makeBoss(m, w, pw, day, structure);
        w.spawnEntity(m);
        particles(w, ParticleTypes.SOUL_FIRE_FLAME, spot.add(0, 1, 0), 40, 0.6, 0.1);
        sound(w, spot, SoundEvents.ENTITY_WITHER_SPAWN, 0.8f, 1.4f);
        return m;
    }

    private static void processPending(MinecraftServer server) {
        if (PENDING.isEmpty()) return;
        List<MobEntity> list = new ArrayList<>(PENDING);
        PENDING.clear();
        for (MobEntity m : list) {
            if (m.isRemoved() || !m.isAlive() || BOSSES.containsKey(m.getUuid())) continue;
            if (!(m.getEntityWorld() instanceof ServerWorld w)) continue;
            if (!(m instanceof Monster) || m instanceof CreeperEntity) continue;
            if (m.getCommandTags().contains(ALLY_TAG)) continue;
            if (m.getType() == EntityType.WARDEN || m.getType() == EntityType.WITHER
                    || m.getType() == EntityType.ENDER_DRAGON) continue;
            long tod = w.getTimeOfDay() % 24000L;
            if ((tod < 13000L || tod > 23000L) && m.getY() >= 40) continue; // caves are dangerous at any hour
            double depth = Math.max(0.0, (62.0 - m.getY()) / 40.0);
            double chance = (1.0 / 700.0) * (1.0 + depth * 2.0) * lerp(0.15, 1.0, scale(server).p);
            if (ThreadLocalRandom.current().nextDouble() >= chance) continue;
            Power pw = Power.values()[ThreadLocalRandom.current().nextInt(Power.values().length)];
            int day = Math.max(1, (int) scale(server).day / 2);
            makeBoss(m, w, pw, day, false);
            for (ServerPlayerEntity sp : w.getPlayers()) {
                if (sp.squaredDistanceTo(m) < 64 * 64) {
                    sp.sendMessage(Text.literal("A glowing " + pw.display + " creature stalks the night...")
                            .formatted(POWER_COLOR.get(pw)), false);
                }
            }
        }
    }

    private static void tickStructureBosses(MinecraftServer server) {
        for (ServerPlayerEntity sp : server.getPlayerManager().getPlayerList()) {
            if (sp.isSpectator() || !sp.isAlive()) continue;
            ServerWorld w = (ServerWorld) sp.getEntityWorld();
            BlockPos bp = sp.getBlockPos();
            for (StructBoss sb : STRUCT_BOSSES) {
                try {
                    StructureStart st = w.getStructureAccessor().getStructureContaining(bp, entry -> entry.matchesKey(sb.key()));
                    if (st == null || !st.hasChildren()) continue;
                    long key = st.getPos().toLong() * 31L + sb.key().getValue().hashCode();
                    if (!STRUCT_DONE.add(key)) continue;
                    // remembered on disk (scoreboard team), so a restart never gives a location a second roll
                    String doneName = "dps" + Long.toUnsignedString(key, 36);
                    if (server.getScoreboard().getTeam(doneName) != null) continue;
                    try {
                        server.getScoreboard().addTeam(doneName);
                    } catch (Exception ex2) {
                        LOGGER.warn("Could not record a structure boss roll", ex2);
                    }
                    if (ThreadLocalRandom.current().nextDouble() >= 0.5) continue;
                    double a = ThreadLocalRandom.current().nextDouble() * Math.PI * 2;
                    double dist = 8 + ThreadLocalRandom.current().nextDouble() * 6;
                    Vec3d at = pos(sp).add(Math.cos(a) * dist, 0, Math.sin(a) * dist);
                    MobEntity boss = spawnBoss(w, sb.pw(), at, (int) scale(server).day, true);
                    if (boss != null) {
                        sp.sendMessage(Text.literal("A powerful " + sb.pw().display + " guardian awakens!")
                                .formatted(POWER_COLOR.get(sb.pw()), Formatting.BOLD), false);
                    }
                } catch (Exception ex) {
                    // structure lookup unavailable here; skip quietly
                }
            }
        }
    }

    private static void tickBosses(MinecraftServer server) {
        if (TICK % 100 == 0) tickStructureBosses(server);
        if (BOSSES.isEmpty()) return;
        for (UUID id : new ArrayList<>(BOSSES.keySet())) {
            Entity e = findEntity(server, id);
            if (e == null) continue;
            if (!e.isAlive()) {
                BOSSES.remove(id);
                WINDUPS.remove(id);
                clearBossBar(id);
                continue;
            }
            if (!(e instanceof MobEntity boss)) continue;
            if (boss.getCommandTags().contains(FINAL_TAG)) continue;
            ServerWorld w = (ServerWorld) boss.getEntityWorld();
            BossInfo bi = BOSSES.get(id);
            Scale s = scaleDay(bi.day());

            if (TICK % 20 == 0) applyPassive(boss, w, bi.pw(), s.p);
            if (TICK % 20 == 0 && boss.isInsideWall()) unstick(boss, w);
            bossBar(boss, w, bi);

            LivingEntity target = nearestFoe(boss, w, pos(boss), 40, Set.of());
            if (target == null) {
                WINDUPS.remove(id);
                continue;
            }
            if (boss.getTarget() != target) boss.setTarget(target);

            if (FROZEN_GLOBAL.contains(id)) {
                WINDUPS.remove(id);
                continue;
            }
            Windup wu = WINDUPS.get(id);
            if (wu != null) {
                if (TICK < wu.at()) {
                    faceTarget(boss, target);
                    windupFx(boss, w, wu);
                    continue;
                }
                WINDUPS.remove(id);
                boolean ok = false;
                try {
                    ok = wu.a().cast().run(boss, w, s);
                } catch (Exception ex) {
                    LOGGER.error("Boss ability failed ({})", wu.a().name(), ex);
                }
                if (ok) {
                    readyArr(id)[KITS.get(bi.pw()).indexOf(wu.a())] = TICK + (long) (cdTicks(boss, wu.a(), s.p) * 1.6);
                    int gap = 70 + ThreadLocalRandom.current().nextInt(50) - (int) (30 * s.p);
                    BOSS_GAP.put(id, TICK + Math.max(50, gap));
                } else {
                    BOSS_GAP.put(id, TICK + 20);
                }
                continue;
            }

            if (TICK < BOSS_GAP.getOrDefault(id, 0L)) continue;
            if (boss.squaredDistanceTo(target) > 36 * 36 || !boss.canSee(target)) continue;

            List<Ability> pool = new ArrayList<>();
            for (Ability a : unlocked(bi.pw(), s)) {
                if (!BOSS_SKIP.contains(a.name())) pool.add(a);
            }
            if (pool.isEmpty()) continue;
            Ability pick = pool.get(ThreadLocalRandom.current().nextInt(pool.size()));
            int slot = KITS.get(bi.pw()).indexOf(pick);
            if (readyArr(id)[slot] > TICK) continue;
            faceTarget(boss, target);
            startWindup(id, boss, w, bi.pw(), pick, 30);
        }
    }

    private static void onBossDeath(ServerWorld w, LivingEntity boss, DamageSource source) {
        if (boss.getCommandTags().contains(FINAL_TAG)) {
            BOSSES.remove(boss.getUuid());
            finalDeath(w, boss);
            return;
        }
        WINDUPS.remove(boss.getUuid());
        clearBossBar(boss.getUuid());
        BossInfo bi = BOSSES.remove(boss.getUuid());
        BOSS_GAP.remove(boss.getUuid());
        if (bi == null) return;
        cancelActives(boss.getUuid(), null);
        dismissAll(w.getServer(), boss.getUuid());
        READY.remove(boss.getUuid());
        bossLastWords(w, boss);

        ServerPlayerEntity killer = null;
        if (source.getAttacker() instanceof ServerPlayerEntity sp) {
            killer = sp;
        } else {
            double best = Double.MAX_VALUE;
            for (ServerPlayerEntity sp : w.getPlayers()) {
                double d = sp.squaredDistanceTo(boss);
                if (d < 40 * 40 && d < best) {
                    best = d;
                    killer = sp;
                }
            }
        }
        int diamonds = 1 + bi.day() / 12 + (bi.structure() ? 2 : 0);
        w.spawnEntity(new ItemEntity(w, boss.getX(), boss.getY() + 0.5, boss.getZ(),
                new ItemStack(Items.DIAMOND, diamonds)));
        if (ThreadLocalRandom.current().nextDouble() < (bi.structure() ? 0.25 : 0.08)) {
            w.spawnEntity(new ItemEntity(w, boss.getX(), boss.getY() + 0.5, boss.getZ(),
                    new ItemStack(Items.ENCHANTED_GOLDEN_APPLE, 1)));
        }
        dropTrophy(w, boss, bi);
        if (killer != null) {
            Integer cur = killer.getAttached(BPOINTS_ATTACHMENT);
            int gain = bi.structure() ? 2 : 1;
            killer.setAttached(BPOINTS_ATTACHMENT, (cur == null ? 0 : cur) + gain);
            if (bi.structure()) {
                ExperienceOrbEntity.spawn(w, pos(boss), 80 + bi.day() * 5);
                w.spawnEntity(new ItemEntity(w, boss.getX(), boss.getY() + 0.5, boss.getZ(), new ItemStack(Items.GOLDEN_APPLE, 2)));
                w.spawnEntity(new ItemEntity(w, boss.getX(), boss.getY() + 0.5, boss.getZ(), new ItemStack(Items.EMERALD, 4 + bi.day() / 10)));
            }
            killer.sendMessage(Text.literal("You slew the " + bi.pw().display + " boss! +" + gain + " skill point(s) (/power skills).")
                    .formatted(Formatting.GOLD, Formatting.BOLD), false);
            if (bi.structure()) addPersonalDay(killer, 1, "slaying a guardian");
        }
        particles(w, ParticleTypes.TOTEM_OF_UNDYING, pos(boss).add(0, 1, 0), 60, 0.8, 0.4);
    }


    // ======================================================================
    // 11. BUILD BLOCKS (explosions, contact damage, surge glow)
    // ======================================================================

    private record Boom(UUID owner, ServerWorld world, Vec3d at, int gen, double hp, boolean marked) {}

    private record BoomTag(UUID owner, int gen) {}

    private static final List<Boom> BOOMS = new ArrayList<>();
    private static final Map<UUID, BoomTag> BOOM_TAG = new HashMap<>();
    private static final Map<UUID, UUID> HIT_OWNER = new HashMap<>();
    private static final Map<UUID, Long> HIT_TICK = new HashMap<>();
    private static final Map<UUID, Integer> TS_STRIKES = new HashMap<>();
    private static final Map<UUID, Vec3d> LAST_POS = new HashMap<>();
    private static final Map<UUID, Long> CONTACT_CD = new HashMap<>();

    /** Volatile: a slain enemy explodes; the blast can kill more enemies, which explode too, each stronger. */
    private static void onVolatileDeath(ServerWorld w, LivingEntity victim, DamageSource source) {
        UUID ownerId = null;
        int gen = 0;
        BoomTag tag = BOOM_TAG.remove(victim.getUuid());
        if (tag != null) {
            ownerId = tag.owner();
            gen = tag.gen();
        } else {
            Entity att = source.getAttacker();
            if (att != null) {
                UUID ow = ALLY_TO_OWNER.get(att.getUuid());
                ownerId = ow != null ? ow : att.getUuid();
            }
            if (ownerId == null) {
                UUID ho = HIT_OWNER.get(victim.getUuid());
                Long ht = HIT_TICK.get(victim.getUuid());
                if (ho != null && ht != null && TICK - ht <= 40) ownerId = ho;
            }
        }
        HIT_OWNER.remove(victim.getUuid());
        HIT_TICK.remove(victim.getUuid());
        if (ownerId == null || gen > 30 || victim instanceof PlayerEntity || BOOMS.size() > 300) return;
        Entity oe = findEntity(w.getServer(), ownerId);
        if (!(oe instanceof LivingEntity owner) || owner == victim) return;
        boolean cinderBoom = skill(owner, "cinder") >= 3 && victim.isOnFire();
        if (skill(owner, "volatile") <= 0 && !cinderBoom) return;
        boolean marked = isMarked(ownerId, victim.getUuid());
        if (powerOf(owner) == Power.MARK && gen == 0 && !marked) return;
        BOOMS.add(new Boom(ownerId, w, pos(victim).add(0, victim.getHeight() * 0.5, 0), gen, victim.getMaxHealth(), marked));
    }

    private static void tickBooms() {
        if (TICK % 400 == 0) BOOM_TAG.keySet().removeIf(k -> BOOMS.isEmpty());
        if (BOOMS.isEmpty()) return;
        List<Boom> batch = new ArrayList<>(BOOMS);
        BOOMS.clear();
        int n = 0;
        for (Boom b : batch) {
            if (n++ >= 40) {
                BOOMS.add(b);
                continue;
            }
            ServerWorld w = b.world();
            Entity oe = findEntity(w.getServer(), b.owner());
            if (!(oe instanceof LivingEntity o) || !o.isAlive()) continue;
            double p = scaleOf(o, w).p;
            int bp = skill(o, "blastpower");
            int br = skill(o, "blastrange");
            double radius = lerp(3.5, 7, p) * (1.0 + 0.2 * br) * (b.marked() ? 1.25 : 1.0);
            double dmg = (lerp(10, 90, p) + b.hp() * 0.25) * (1.0 + 0.25 * bp) * (1.0 + 0.3 * b.gen())
                    * (b.marked() ? 1.3 : 1.0);
            List<LivingEntity> hit = new ArrayList<>(foesAt(o, w, b.at(), radius));
            for (LivingEntity e : hit) {
                BOOM_TAG.put(e.getUuid(), new BoomTag(b.owner(), b.gen() + 1));
                chip(w, o, e, dmg, "Explosion");
            }
            for (LivingEntity e : hit) {
                if (e.isAlive()) BOOM_TAG.remove(e.getUuid());
            }
            w.spawnParticles(ParticleTypes.EXPLOSION, b.at().x, b.at().y, b.at().z,
                    1 + (int) Math.min(6, radius / 2), radius * 0.2, radius * 0.1, radius * 0.2, 0.0);
            w.spawnParticles(ParticleTypes.FLAME, b.at().x, b.at().y, b.at().z, 12, radius * 0.15, 0.2, radius * 0.15, 0.05);
            if (b.gen() % 2 == 0) sound(w, b.at(), SoundEvents.ENTITY_GENERIC_EXPLODE.value(), 0.9f, 1.0f + 0.05f * Math.min(b.gen(), 10));
        }
    }

    /** Blink Impact: running into enemies hurts them. */
    private static void contactDamage(ServerPlayerEntity sp, ServerWorld w, double p, int lvl) {
        Vec3d now = pos(sp);
        Vec3d last = LAST_POS.put(sp.getUuid(), now);
        if (last == null) return;
        double v = Math.min(1.5, now.distanceTo(last));
        if (v < 0.2) return;
        for (LivingEntity e : foesAt(sp, w, now.add(0, 0.9, 0), 1.5)) {
            if (CONTACT_CD.getOrDefault(e.getUuid(), 0L) > TICK) continue;
            CONTACT_CD.put(e.getUuid(), TICK + 10);
            double d = lerp(3, 24, p) * (0.4 + 0.25 * lvl) * (0.6 + v);
            chip(w, sp, e, d, "Blink Impact");
            if (e.isAlive()) pushAway(e, now, 0.5);
        }
    }

    /** A steerable tornado of fire that follows your aim. */
    private static boolean fbTornado(LivingEntity o, ServerWorld w, Scale s) {
        double p = s.p;
        int tn = skill(o, "tornado");
        int dur = ticks(lerp(4, 8, p));
        double r = lerp(3, 6, p) * (1.0 + 0.15 * tn);
        double mul = 1.0 + 0.12 * tn;
        double flat = lerp(4, 30, p) * mul;
        double frac = lerp(0.008, 0.025, p) * mul;
        Vec3d[] c = {lookPoint(o, w, 14)};
        sound(w, pos(o), SoundEvents.ENTITY_BLAZE_SHOOT, 1.0f, 0.5f);
        startActive(o, w, "Fire Tornado", dur, (owner, world, el) -> {
            Vec3d target = lookPoint(owner, world, 40);
            Vec3d to = target.subtract(c[0]);
            double len = to.length();
            if (len > 0.5) c[0] = c[0].add(to.normalize().multiply(Math.min(len, 0.35)));
            for (int k = 0; k < 6; k++) {
                double ang = el * 0.6 + k * 1.05;
                double rad = r * (0.35 + 0.1 * k);
                world.spawnParticles(ParticleTypes.FLAME, c[0].x + Math.cos(ang) * rad, c[0].y + k * 0.8,
                        c[0].z + Math.sin(ang) * rad, 2, 0.1, 0.1, 0.1, 0.01);
            }
            if (el % 3 != 0) return;
            for (LivingEntity e : foesAt(owner, world, c[0], r)) {
                chipP(world, owner, e, flat, frac, "Fire Tornado");
                if (e.isAlive()) {
                    e.setOnFireFor(4);
                    Vec3d in = c[0].subtract(pos(e));
                    push(e, new Vec3d(in.x * 0.05, 0.45, in.z * 0.05));
                }
            }
            if (el % 12 == 0) sound(world, c[0], SoundEvents.ENTITY_BLAZE_SHOOT, 0.5f, 0.6f);
        }, () -> { });
        return true;
    }

    /** Record where every enemy stands, then yank them back there; the further they ran, the harder it hits. */
    private static boolean tsSnapback(LivingEntity o, ServerWorld w, Scale s) {
        double p = s.p;
        double r = lerp(10, 25, p);
        List<LivingEntity> list = foes(o, w, r);
        if (list.isEmpty()) {
            bar(o, "No enemies nearby.", Formatting.RED);
            return false;
        }
        int snap = skill(o, "snap");
        double mul = 1.0 + 0.15 * snap;
        double flat = lerp(10, 70, p) * mul;
        double frac = lerp(0.03, 0.10, p) * mul;
        Map<UUID, Vec3d> rec = new HashMap<>();
        for (LivingEntity e : list) {
            rec.put(e.getUuid(), pos(e));
            alert(e, o, "Snapback");
            ring(w, ParticleTypes.REVERSE_PORTAL, pos(e).add(0, 0.2, 0), 1.0, 12);
        }
        sound(w, pos(o), SoundEvents.BLOCK_BEACON_ACTIVATE, 1.0f, 1.8f);
        startActive(o, w, "Snapback", ticks(3), (owner, world, el) -> {
            if (el % 10 != 0) return;
            for (Vec3d at : rec.values()) {
                particles(world, ParticleTypes.REVERSE_PORTAL, at.add(0, 0.5, 0), 6, 0.3, 0.05);
            }
        }, () -> {
            for (Map.Entry<UUID, Vec3d> en : rec.entrySet()) {
                Entity x = w.getEntity(en.getKey());
                if (!(x instanceof LivingEntity le) || !le.isAlive()) continue;
                double dist = pos(le).distanceTo(en.getValue());
                if (dist > 1.5 && hasRoom(w, le, en.getValue())) {
                    particles(w, ParticleTypes.PORTAL, mid(le), 20, 0.3, 0.2);
                    tp(le, en.getValue());
                }
                double m = 1.0 + Math.min(2.0, dist * 0.1);
                hurtP(w, o, le, flat * m, frac * m, "Snapback");
                if (le.isAlive()) foeFx(o, le, StatusEffects.SLOWNESS, 3, 40, "Snapback");
            }
            sound(w, pos(o), SoundEvents.ENTITY_GENERIC_EXPLODE.value(), 0.8f, 1.6f);
        });
        return true;
    }

    // Surge stacks change your glow colour
    private static final Formatting[] SURGE_COLORS = {Formatting.YELLOW, Formatting.GOLD, Formatting.RED,
            Formatting.LIGHT_PURPLE, Formatting.DARK_PURPLE, Formatting.BLUE, Formatting.AQUA, Formatting.WHITE};

    private static void surgeGlow(ServerWorld w, LivingEntity o, int stacks) {
        if (!(o instanceof ServerPlayerEntity)) return;
        try {
            int idx = Math.min(stacks, SURGE_COLORS.length) - 1;
            Scoreboard sb = w.getServer().getScoreboard();
            String name = "dp_surge_" + (idx + 1);
            Team t = sb.getTeam(name);
            if (t == null) t = sb.addTeam(name);
            t.setColor(SURGE_COLORS[idx]);
            sb.addScoreHolderToTeam(o.getName().getString(), t);
        } catch (Exception ex) {
            LOGGER.warn("Could not set surge glow colour", ex);
        }
    }

    private static void surgeUnglow(LivingEntity o) {
        if (!(o instanceof ServerPlayerEntity sp)) return;
        try {
            Scoreboard sb = ((ServerWorld) sp.getEntityWorld()).getServer().getScoreboard();
            String holder = sp.getName().getString();
            Team cur = sb.getScoreHolderTeam(holder);
            if (cur != null && cur.getName().startsWith("dp_surge_")) sb.removeScoreHolderFromTeam(holder, cur);
            sp.removeStatusEffect(StatusEffects.GLOWING);
        } catch (Exception ex) {
            LOGGER.warn("Could not clear surge glow", ex);
        }
    }

    // ======================================================================
    // SKILL UX, MILESTONES, TELEGRAPHS, FINAL BOSS, END CASTLE
    // ======================================================================

    // ---------------------------------------------------------- milestones
    private static final Map<String, String> MILESTONES = new HashMap<>();

    static {
        MILESTONES.put("shrine", "lvl 3: Domain Expansion becomes the Malevolent Domain");
        MILESTONES.put("replay", "lvl 3: Replay echoes a second time");
        MILESTONES.put("checkpoint", "lvl 3: the Checkpoint also shockwaves");
        MILESTONES.put("haste", "lvl 3: 12% chance a cast refunds nearly its whole cooldown");
        MILESTONES.put("ward", "lvl 3: permanent Absorption; lvl 5: permanent Resistance");
        MILESTONES.put("vitality", "lvl 3: permanent Resistance I");
        MILESTONES.put("barrage", "lvl 3: +2 extra fireballs; lvl 5: +4 extra fireballs");
        MILESTONES.put("nuke", "lvl 4: detonations leave a burning Firestorm for 3 seconds");
        MILESTONES.put("cinder", "lvl 3: enemies that die while burning explode (like Volatile)");
        MILESTONES.put("command", "lvl 3: allies Regenerate; lvl 5: allies also gain Speed");
        MILESTONES.put("pack", "lvl 3: +1 Pack member; lvl 5: +2 Pack members");
        MILESTONES.put("sniper", "lvl 3: +30% sniper damage on top of the normal bonus");
        MILESTONES.put("echo", "lvl 3: +30% echo damage on top of the normal bonus");
    }

    private static double sniperMul(LivingEntity o) {
        int n = skill(o, "sniper");
        return 1.0 + 0.25 * n + (n >= 3 ? 0.3 : 0.0);
    }

    private static double echoMul(LivingEntity o) {
        int n = skill(o, "echo");
        return 1.0 + 0.15 * n + (n >= 3 ? 0.3 : 0.0);
    }

    private static void milestonePassives(ServerPlayerEntity sp, Map<String, Integer> sk) {
        int ward = sk.getOrDefault("ward", 0);
        if (ward >= 3) fx(sp, StatusEffects.ABSORPTION, 2, 120);
        if (ward >= 5 || sk.getOrDefault("vitality", 0) >= 3) fx(sp, StatusEffects.RESISTANCE, 1, 120);
    }

    // ---------------------------------------------------------- skill UX
    private static MutableText click(MutableText t, String cmd) {
        return t.styled(s -> s.withClickEvent(new ClickEvent.RunCommand(cmd)));
    }

    private static int nodeIdx(String n) {
        return Arrays.asList(NODES).indexOf(n);
    }

    /** Major skills unlock once this many skill points have been earned in total. */
    private static final Map<String, Integer> GATES = Map.ofEntries(
            Map.entry("volatile", 10), Map.entry("pack", 10), Map.entry("nuke", 8), Map.entry("tornado", 8),
            Map.entry("conductor", 8), Map.entry("momentum", 8), Map.entry("unbroken", 8), Map.entry("spread", 6),
            Map.entry("plague", 6), Map.entry("snap", 6), Map.entry("charges", 6), Map.entry("shrine", 8), Map.entry("replay", 6),
            Map.entry("nightform", 6), Map.entry("wings", 6), Map.entry("pounce", 6),
            Map.entry("brand", 6), Map.entry("ram", 6), Map.entry("encore", 6), Map.entry("flash", 6), Map.entry("foresight", 6),
            Map.entry("portals", 6), Map.entry("banish", 6), Map.entry("longshot", 6), Map.entry("leap", 6));

    private static boolean tryBuy(ServerPlayerEntity p, Scale s, String n) {
        int idx = nodeIdx(n);
        if (idx < 0 || !treeOf(getPower(p)).contains(n)) return false;
        Map<String, Integer> m = skillsMap(p);
        int cur = m.getOrDefault(n, 0);
        int gate = GATES.getOrDefault(n, 0);
        if (cur == 0 && gate > skillPointsEarned(p, s)) {
            bar(p, n + " unlocks at " + gate + " total skill points earned.", Formatting.RED);
            return false;
        }
        if (cur >= NODE_MAX[idx] || skillPointsLeft(p, s) < cur + 1) return false;
        m.put(n, cur + 1);
        saveSkills(p, m);
        return true;
    }

    private static int skillsMenu(ServerCommandSource src) throws CommandSyntaxException {
        ServerPlayerEntity p = src.getPlayerOrThrow();
        Scale s = scaleSrc(src);
        Power tp = getPower(p);
        Map<String, Integer> m = skillsMap(p);
        p.sendMessage(Text.literal("=== Skill Tree ===  free points: " + skillPointsLeft(p, s)
                + "   (click a [+] to buy a level; level N costs N points)").formatted(Formatting.GOLD, Formatting.BOLD), false);
        if (tp == null) return 1;
        for (String nd : treeOf(tp)) {
            int i = nodeIdx(nd);
            if (i < 0) continue;
            int lvl = m.getOrDefault(nd, 0);
            boolean max = lvl >= NODE_MAX[i];
            int gate = GATES.getOrDefault(nd, 0);
            boolean locked = lvl == 0 && gate > skillPointsEarned(p, s);
            MutableText line = click(Text.literal(max ? "[MAX] " : (locked ? "[LOCKED: earn " + gate + " pts] " : "[+" + (lvl + 1) + "pt] ")).formatted(max ? Formatting.GREEN : Formatting.YELLOW), "/power skill " + nd);
            line.append(Text.literal(nd + " " + lvl + "/" + NODE_MAX[i] + " ").formatted(Formatting.AQUA));
            line.append(Text.literal(NODE_DESC[i]).formatted(Formatting.GRAY));
            String ms = MILESTONES.get(nd);
            if (ms != null) line.append(Text.literal("  * " + ms).formatted(Formatting.LIGHT_PURPLE));
            p.sendMessage(line, false);
        }
        p.sendMessage(Text.literal("Presets (click one, it buys in order until points run out):").formatted(Formatting.YELLOW), false);
        for (String[] b : BUILDS.getOrDefault(tp, List.of())) {
            p.sendMessage(click(Text.literal("[" + b[1] + "] ").formatted(Formatting.GREEN, Formatting.BOLD), "/power build " + b[0])
                    .append(Text.literal(b[2]).formatted(Formatting.GRAY)), false);
        }
        p.sendMessage(Text.literal("* = milestone bonus. Going deep in one node beats spreading points. Nether Star refunds everything.").formatted(Formatting.DARK_AQUA), false);
        return 1;
    }

    private static int skillBuy(ServerCommandSource src, String node, int levels) throws CommandSyntaxException {
        int n = 0;
        for (int i = 0; i < levels; i++) {
            if (skillCommand(src, node) == 0) break;
            n++;
        }
        return n;
    }

    /** id | title | description | node:levels list */
    private static final Map<Power, List<String[]>> BUILDS = new EnumMap<>(Power.class);

    private static void bd(Power pw, String id, String title, String desc, String nodes) {
        BUILDS.computeIfAbsent(pw, k -> new ArrayList<>()).add(new String[]{id, title, desc, nodes});
    }

    static {
        bd(Power.FIREBALL, "nuker", "Nuker", "huge single detonations", "nuke:4,reach:2,potency:3,blastpower:0");
        bd(Power.FIREBALL, "spammer", "Spammer", "walls of fireballs, fast cooldowns", "barrage:4,haste:3,cinder:3");
        bd(Power.JOHNNY, "horde", "Horde", "a big, tough pack", "pack:4,command:4,duration:2");
        bd(Power.JOHNNY, "marksman", "Marksman", "deadly Sharpshooter", "sniper:4,command:2,potency:3");
        bd(Power.TIMESTOP, "executioner", "Executioner", "many frozen strikes, strong echo", "unbroken:4,echo:4,duration:2");
        bd(Power.TIMESTOP, "controller", "Controller", "freeze lots of enemies for ages", "hold:4,duration:4,haste:3");
        bd(Power.TIMESTOP, "trickster", "Trickster", "Snapback specialist", "snap:4,echo:3,haste:3");
        bd(Power.DOMAIN, "reaper", "Reaper", "sharper slashes, culls the weak", "sharpen:4,culling:4,potency:3");
        bd(Power.DOMAIN, "fortress", "Fortress", "long domain, tough inside", "warden:4,duration:4,ward:3");
        bd(Power.DOMAIN, "fan", "Fan Blades", "wide Dismantle fans", "fan:4,reach:3,sharpen:3");
        bd(Power.REWIND, "bruiser", "Bruiser", "violent shockwaves", "shockwave:4,potency:3,reach:3");
        bd(Power.REWIND, "survivor", "Survivor", "heals and shrugs off hits", "sanctuary:4,recovery:4,ward:3");
        bd(Power.BLINK, "duelist", "Duelist", "contact damage and many charges", "impact:4,charges:4,potency:3");
        bd(Power.BLINK, "vampire", "Vampire", "steal health while darting", "vampirism:4,recovery:3,impact:3");
        bd(Power.GRAVITY, "blue", "Blue", "pull everything in, crush it", "blue:4,weight:3,reach:3");
        bd(Power.GRAVITY, "red", "Red", "repulse and slam", "red:4,slam:3,potency:3");
        bd(Power.GRAVITY, "stepper", "Stepper", "mobility first", "step:4,haste:4,slam:2");
        bd(Power.LEECH, "plague", "Plague", "spreading drain", "plague:4,vampirism:3,reach:3");
        bd(Power.MARK, "marksman", "Marksman", "single-target killer", "sniper:4,exposure:4,pierce:2");
        bd(Power.MARK, "chain", "Chain Bomber", "marked kills explode and spread", "volatile:3,blastpower:3,blastrange:2,spread:3");
        bd(Power.SURGE, "storm", "Storm", "frequent heavy lightning", "tempest:4,conductor:4,momentum:3");
        bd(Power.DOMAIN, "shrine", "Shrine", "become the Malevolent Domain", "shrine:4,duration:3,sharpen:3");
        bd(Power.REWIND, "replayer", "Replayer", "record a huge burst, replay it", "replay:5,tempo:3,potency:3");
        bd(Power.REWIND, "checkpointer", "Checkpointer", "hard to kill, always one step ahead", "checkpoint:4,sanctuary:3,tempo:3");
        bd(Power.SURGE, "streak", "Streaker", "big stacks from long kill streaks", "momentum:5,haste:4,potency:3");
    }

    private static int buildCommand(ServerCommandSource src, String id) throws CommandSyntaxException {
        ServerPlayerEntity p = src.getPlayerOrThrow();
        Power pw = getPower(p);
        if (pw == null) return 0;
        Scale s = scaleSrc(src);
        for (String[] b : BUILDS.getOrDefault(pw, List.of())) {
            if (!b[0].equals(id)) continue;
            int bought = 0;
            for (String part : b[3].split(",")) {
                String[] kv = part.split(":");
                int want = Integer.parseInt(kv[1]);
                for (int i = 0; i < want; i++) {
                    if (skillsMap(p).getOrDefault(kv[0], 0) >= want) break;
                    if (!tryBuy(p, s, kv[0])) break;
                    bought++;
                }
            }
            p.sendMessage(Text.literal("Build '" + b[1] + "': bought " + bought + " level(s). " + skillPointsLeft(p, s) + " points left. See /power skills.").formatted(Formatting.GREEN), false);
            return 1;
        }
        List<String> ids = new ArrayList<>();
        for (String[] b : BUILDS.getOrDefault(pw, List.of())) ids.add(b[0]);
        src.sendError(Text.literal("Unknown build. Options: " + String.join(", ", ids)));
        return 0;
    }

    private static List<String> buildIds(ServerCommandSource src) {
        List<String> ids = new ArrayList<>();
        try {
            Power pw = getPower(src.getPlayerOrThrow());
            for (String[] b : BUILDS.getOrDefault(pw, List.of())) ids.add(b[0]);
        } catch (Exception ignored) {
            // not a player
        }
        return ids;
    }

    private static int pointsAdd(ServerCommandSource src, int n) throws CommandSyntaxException {
        ServerPlayerEntity p = src.getPlayerOrThrow();
        Integer cur = p.getAttached(BPOINTS_ATTACHMENT);
        p.setAttached(BPOINTS_ATTACHMENT, Math.max(0, (cur == null ? 0 : cur) + n));
        src.sendFeedback(() -> Text.literal("Skill points changed by " + n + ". Free now: " + skillPointsLeft(p, scaleSrc(src))), false);
        return 1;
    }

    private static int respec(ServerCommandSource src) throws CommandSyntaxException {
        ServerPlayerEntity p = src.getPlayerOrThrow();
        p.setAttached(SKILLS_ATTACHMENT, "");
        src.sendFeedback(() -> Text.literal("All skills refunded."), false);
        return 1;
    }

    /** Per-player boss damage limiter: {window start, damage taken in window x10, grace-until tick, last health x10}. */
    private static final Map<UUID, long[]> BOSS_WIN = new HashMap<>();

    /** Bosses hit hard, but never more than 35% of max health in one hit or 60% per 2 seconds, and a totem pop gives 3 seconds of safety. */
    private static double bossCap(LivingEntity o, LivingEntity e, double a) {
        if (!(e instanceof PlayerEntity) || !BOSSES.containsKey(o.getUuid())) return a;
        long[] w = BOSS_WIN.computeIfAbsent(e.getUuid(), k -> new long[]{0, 0, 0, 0});
        if (TICK < w[2]) return 0;
        // good armor blunts boss magic: up to 60% off (full netherite is about 52%)
        a *= 1.0 - Math.min(0.6, e.getArmor() * 0.02 + e.getAttributeValue(EntityAttributes.ARMOR_TOUGHNESS) * 0.01);
        if (TICK - w[0] > 40) {
            w[0] = TICK;
            w[1] = 0;
        }
        double max = e.getMaxHealth() + e.getAbsorptionAmount();
        double budget = max * 0.6 - w[1] / 10.0;
        double r = Math.min(Math.min(a, max * 0.35), Math.max(0.0, budget));
        w[1] += (long) (r * 10);
        return r;
    }

    private static void tickBossGrace(MinecraftServer server) {
        if (BOSS_WIN.isEmpty()) return;
        for (Map.Entry<UUID, long[]> en : BOSS_WIN.entrySet()) {
            ServerPlayerEntity sp = server.getPlayerManager().getPlayer(en.getKey());
            if (sp == null) continue;
            long[] w = en.getValue();
            long hp10 = (long) (sp.getHealth() * 10);
            if (sp.isAlive() && hp10 <= 10 && w[3] > 15 && TICK >= w[2]) {
                w[2] = TICK + 60;
                sp.sendMessage(Text.literal("Totem pop! Boss powers cannot touch you for 3 seconds.").formatted(Formatting.GOLD), true);
            }
            w[3] = hp10;
        }
        if (TICK % 200 == 0) BOSS_WIN.values().removeIf(w -> TICK - w[0] > 600 && TICK >= w[2]);
    }

    // ---------------------------------------------------------- telegraphs
    private record Windup(Ability a, Power pw, long at) {}

    private static final Map<UUID, Windup> WINDUPS = new HashMap<>();

    private static void startWindup(UUID id, LivingEntity boss, ServerWorld w, Power pw, Ability a, int ticks) {
        WINDUPS.put(id, new Windup(a, pw, TICK + ticks));
        sound(w, pos(boss), SoundEvents.ENTITY_EVOKER_PREPARE_ATTACK, 2.0f, 1.0f);
        Formatting col = POWER_COLOR.get(pw);
        for (ServerPlayerEntity sp : w.getPlayers()) {
            if (sp.squaredDistanceTo(boss) < 56 * 56) {
                sp.sendMessage(Text.literal("!! " + a.name().toUpperCase(Locale.ROOT) + " incoming !!").formatted(col == null ? Formatting.RED : col, Formatting.BOLD), true);
            }
        }
    }

    private static void windupFx(LivingEntity boss, ServerWorld w, Windup wu) {
        double left = Math.max(0, wu.at() - TICK);
        double r = boss.getWidth() * 0.6 + 1.0 + left * 0.12;
        ring(w, ParticleTypes.END_ROD, pos(boss).add(0, 0.2, 0), r, 28);
        ring(w, ParticleTypes.END_ROD, pos(boss).add(0, boss.getHeight() * 0.5, 0), r * 0.7, 18);
    }

    private static void faceTarget(LivingEntity boss, LivingEntity target) {
        Vec3d d = mid(target).subtract(boss.getEyePos());
        double flat = Math.sqrt(d.x * d.x + d.z * d.z);
        boss.setYaw((float) (Math.toDegrees(Math.atan2(d.z, d.x)) - 90.0));
        boss.setPitch((float) -Math.toDegrees(Math.atan2(d.y, flat)));
        boss.setHeadYaw(boss.getYaw());
    }

    // ---------------------------------------------------------- final boss
    private static final String FINAL_TAG = "dp_final";
    private static double FINAL_DIV = 6.0;

    private record Phase(Power pw, String title, String theme, int len) {}

    /** Swap the theme ids for your own resource-pack sounds (for example "mypack:boss.faded") to get real songs. */
    private static final Phase[] PHASES = {
            new Phase(Power.LEECH, "Draining Tide", "minecraft:music_disc.mellohi", 96),
            new Phase(Power.BLINK, "Void Hop", "minecraft:music_disc.otherside", 195),
            new Phase(Power.GRAVITY, "Heavy Waters", "minecraft:music_disc.ward", 251),
            new Phase(Power.FIREBALL, "Ember Bloom", "minecraft:music_disc.pigstep", 149),
            new Phase(Power.REWIND, "Backwash", "minecraft:music_disc.relic", 218),
            new Phase(Power.JOHNNY, "Tide Legion", "minecraft:music_disc.mall", 197),
            new Phase(Power.SURGE, "Thunder Pool", "minecraft:music_disc.stal", 150),
            new Phase(Power.DOMAIN, "Deep Domain", "minecraft:music_disc.strad", 188),
            new Phase(Power.TIMESTOP, "Frozen Ripple", "minecraft:music_disc.cat", 185),
            new Phase(null, "Chaos Splash", "minecraft:music_disc.creator", 176),
            new Phase(null, "Last Bubble", "minecraft:music_disc.precipice", 299)};

    private static final class FinalState {
        int phase = -1;
        boolean awake;
        long gapAt;
        long musicAt;
        long seen;
        float lastHp;
        String last = "";
        Vec3d home;
        boolean varSet;
        boolean inv;
        boolean wind;
        long waveAt;
    }

    private static final Map<UUID, Long> AXO_WHISPER = new HashMap<>();
    private static final String[] AXO_WHISPERS = {
            "Its gills ripple softly. It is dreaming of a very large pond.",
            "A single bubble drifts from its mouth. Everything is very quiet.",
            "You are close enough to count its freckles. It looks peaceful.",
            "Something about it hums, as if it were waiting for something shining.",
            "It smells faintly of salt water and old coins.",
            "A sleeping giant. Strike it to wake it, or tiptoe away."};

    private static final Map<UUID, FinalState> FINALS = new HashMap<>();
    private static final Map<UUID, ServerBossBar> FINAL_BARS = new HashMap<>();

    private static UUID fid(UUID id, Power pw) {
        return new UUID(id.getMostSignificantBits(), id.getLeastSignificantBits() + pw.ordinal() + 1);
    }

    private static boolean runCmd(MinecraftServer server, String cmd) {
        try {
            return server.getCommandManager().getDispatcher().execute(cmd, server.getCommandSource().withSilent()) > 0;
        } catch (Exception ex) {
            LOGGER.warn("Command failed: {} ({})", cmd, ex.getMessage());
            return false;
        }
    }

    /** Different Minecraft versions store the axolotl colour as a name or as a number, so try both. */
    private static boolean blueify(MinecraftServer server, Entity e) {
        boolean a = runCmd(server, "data merge entity " + e.getUuidAsString() + " {Variant:\"blue\"}");
        boolean b = runCmd(server, "data merge entity " + e.getUuidAsString() + " {Variant:4}");
        return a || b;
    }

    private static void music(MinecraftServer server, List<ServerPlayerEntity> ps, String stop, String play) {
        for (ServerPlayerEntity sp : ps) {
            String n = sp.getName().getString();
            if (stop != null) runCmd(server, "stopsound " + n + " record " + stop);
            if (play != null) {
                runCmd(server, String.format(Locale.ROOT, "playsound %s record %s %.1f %.1f %.1f 4 1 1", play, n, sp.getX(), sp.getY(), sp.getZ()));
            }
        }
    }

    private static MobEntity spawnFinal(ServerWorld w, Vec3d at, int day) {
        MobEntity m = EntityType.AXOLOTL.create(w, SpawnReason.MOB_SUMMONED);
        if (m == null) return null;
        m.setPosition(at.x, at.y, at.z);
        m.addCommandTag(BOSS_TAG);
        m.addCommandTag(FINAL_TAG);
        m.addCommandTag("dp_bp_fireball");
        m.addCommandTag("dp_bd_" + day);
        m.addCommandTag("dp_bs_1");
        m.addCommandTag(String.format(Locale.ROOT, "dp_fh_%d_%d_%d", (int) at.x, (int) at.y, (int) at.z));
        m.setPersistent();
        m.setAiDisabled(true);
        setAttr(m, EntityAttributes.MAX_HEALTH, 1024);
        setAttr(m, EntityAttributes.ARMOR, 10);
        setAttr(m, EntityAttributes.SCALE, 8);
        setAttr(m, EntityAttributes.KNOCKBACK_RESISTANCE, 1);
        m.setHealth(m.getMaxHealth());
        m.setCustomName(Text.literal("Ancient Blue Axolotl").formatted(Formatting.AQUA, Formatting.BOLD));
        m.setCustomNameVisible(true);
        fx(m, StatusEffects.GLOWING, 1, StatusEffectInstance.INFINITE);
        w.spawnEntity(m);
        blueify(w.getServer(), m);
        registerFinal(m, w, at, day);
        return m;
    }

    private static void setAttr(MobEntity m, RegistryEntry<net.minecraft.entity.attribute.EntityAttribute> a, double v) {
        EntityAttributeInstance i = m.getAttributeInstance(a);
        if (i != null) i.setBaseValue(v);
    }

    private static void registerFinal(MobEntity m, ServerWorld w, Vec3d home, int day) {
        FinalState st = new FinalState();
        st.home = home;
        st.lastHp = m.getHealth();
        st.inv = m.getCommandTags().contains("dp_inv");
        st.wind = m.getCommandTags().contains("dp_wind");
        FINALS.put(m.getUuid(), st);
        BOSSES.put(m.getUuid(), new BossInfo(Power.FIREBALL, day, true));
        try {
            Scoreboard sb = w.getServer().getScoreboard();
            String tn = st.inv ? "dp_final_inv" : "dp_final";
            Team t = sb.getTeam(tn);
            if (t == null) t = sb.addTeam(tn);
            t.setColor(st.inv ? Formatting.GOLD : Formatting.BLUE);
            sb.addScoreHolderToTeam(m.getUuidAsString(), t);
        } catch (Exception ex) {
            LOGGER.warn("Could not set final boss glow", ex);
        }
    }

    private static void restoreFinal(MobEntity m, ServerWorld w) {
        if (FINALS.containsKey(m.getUuid())) return;
        Vec3d home = pos(m);
        int day = 1;
        for (String tag : m.getCommandTags()) {
            try {
                if (tag.startsWith("dp_fh_")) {
                    String[] p = tag.substring(6).split("_");
                    home = new Vec3d(Integer.parseInt(p[0]), Integer.parseInt(p[1]), Integer.parseInt(p[2]));
                } else if (tag.startsWith("dp_bd_")) day = Integer.parseInt(tag.substring(6));
            } catch (Exception ignored) {
                // keep defaults
            }
        }
        m.setAiDisabled(true);
        registerFinal(m, w, home, day);
    }

    /** Called from ALLOW_DAMAGE: scales damage down (bulk) and applies it ourselves. Returns true only for real kills. */
    private static boolean finalDamageAllowed(ServerWorld w, LivingEntity v, DamageSource src, float amount) {
        if (src.isIn(DamageTypeTags.BYPASSES_INVULNERABILITY)) return true;
        applyFinalDamage(w, v, (float) (amount / finalDiv(v)));
        return false;
    }

    private static final Map<UUID, long[]> FINAL_WIN = new HashMap<>();

    private static float effMax(LivingEntity e) {
        return e.getCommandTags().contains(FINAL_TAG) ? 300f : e.getMaxHealth();
    }

    private static void applyFinalDamage(ServerWorld w, LivingEntity v, float real) {
        if (!v.isAlive() || real <= 0f) return;
        float nh = v.getHealth() - real;
        if (nh <= 0f) {
            if (v.getCommandTags().contains("dp_inv") && !v.getCommandTags().contains("dp_wind")) {
                secondWind(w, v);
                return;
            }
            v.kill(w);
        } else {
            v.setHealth(nh);
            w.spawnParticles(ParticleTypes.DAMAGE_INDICATOR, v.getX(), v.getY() + v.getHeight() * 0.5, v.getZ(), 4, 0.8, 0.8, 0.8, 0.1);
            sound(w, pos(v), SoundEvents.ENTITY_AXOLOTL_HURT, 2.0f, 0.5f);
        }
    }

    private static void tickFinal(MinecraftServer server) {
        if (FINALS.isEmpty()) return;
        Scale sc = finalScale(server);
        FINAL_DIV = lerp(6.0, 12.0, sc.p);
        for (UUID id : new ArrayList<>(FINALS.keySet())) {
            Entity e = findEntity(server, id);
            FinalState st = FINALS.get(id);
            if (e == null) continue;
            if (!e.isAlive() || !(e instanceof MobEntity ax)) {
                FINALS.remove(id);
                clearBar(id);
                continue;
            }
            ServerWorld w = (ServerWorld) ax.getEntityWorld();
            BOSSES.put(id, new BossInfo(Power.FIREBALL, (int) sc.day, true));
            ax.setAir(ax.getMaxAir());
            ax.extinguish();
            List<ServerPlayerEntity> near = new ArrayList<>();
            boolean inside = false;
            for (ServerPlayerEntity sp : w.getPlayers()) {
                if (sp.isSpectator() || !sp.isAlive()) continue;
                double dx = sp.getX() - st.home.x, dz = sp.getZ() - st.home.z;
                double h2 = dx * dx + dz * dz;
                if (h2 < 80 * 80) near.add(sp);
            }
            if (!st.varSet) {
                st.varSet = true;
                if (st.inv) goldify(server, ax);
                else blueify(server, ax);
            }
            ServerBossBar bar = FINAL_BARS.computeIfAbsent(id, k -> new ServerBossBar(Text.literal("Ancient Blue Axolotl"), BossBar.Color.BLUE, BossBar.Style.NOTCHED_12));
            bar.setPercent(Math.max(0f, Math.min(1f, ax.getHealth() / ax.getMaxHealth())));
            for (ServerPlayerEntity sp : new ArrayList<>(bar.getPlayers())) if (!near.contains(sp)) bar.removePlayer(sp);
            for (ServerPlayerEntity sp : near) if (!bar.getPlayers().contains(sp)) bar.addPlayer(sp);
            if (!near.isEmpty()) st.seen = TICK;

            if (ax.getHealth() < st.lastHp - 0.01f && !near.isEmpty()) inside = true; // shot from outside wakes it
            st.lastHp = ax.getHealth();

            if (!st.awake) {
                bar.setVisible(false);
                if (ax.getHealth() < ax.getMaxHealth()) ax.heal(ax.getMaxHealth() * 0.01f);
                st.lastHp = ax.getHealth();
                if (!inside) {
                    for (ServerPlayerEntity sp : near) {
                        if (sp.distanceTo(ax) > 10.0f || TICK - AXO_WHISPER.getOrDefault(sp.getUuid(), -2000L) < 1200L) continue;
                        AXO_WHISPER.put(sp.getUuid(), TICK);
                        String line = sp.getMainHandStack().isOf(Items.NETHER_STAR)
                                ? "The Nether Star in your hand hums softly against the sleeping giant... as if it knew something."
                                : AXO_WHISPERS[ThreadLocalRandom.current().nextInt(AXO_WHISPERS.length)];
                        sp.sendMessage(Text.literal(line).formatted(Formatting.AQUA, Formatting.ITALIC), false);
                        ((ServerWorld) sp.getEntityWorld()).spawnParticles(ParticleTypes.BUBBLE, ax.getX(), ax.getY() + 4.0, ax.getZ(), 12, 1.5, 1.0, 1.5, 0.02);
                        sound((ServerWorld) sp.getEntityWorld(), pos(ax), SoundEvents.ENTITY_AXOLOTL_IDLE_WATER, 2.0f, 0.5f);
                    }
                    continue;
                }
                st.awake = true;
                st.phase = -1;
                st.gapAt = TICK + 80;
                st.waveAt = TICK + 300;
                for (ServerPlayerEntity sp : near) {
                    sp.sendMessage(Text.literal("The Ancient Blue Axolotl opens its eyes...").formatted(Formatting.AQUA, Formatting.BOLD), false);
                }
                sound(w, pos(ax), SoundEvents.ENTITY_ENDER_DRAGON_GROWL, 4.0f, 0.6f);
            }
            bar.setVisible(true);
            if (near.isEmpty() && TICK - st.seen > 200) {
                st.awake = false;
                WINDUPS.remove(id);
                if (st.phase >= 0) music(server, new ArrayList<>(w.getPlayers()), PHASES[st.phase].theme(), null);
                st.phase = -1;
                continue;
            }

            int idx = Math.min(PHASES.length - 1, (int) ((1.0 - ax.getHealth() / ax.getMaxHealth()) * PHASES.length));
            if (idx != st.phase) {
                String stop = st.phase >= 0 ? PHASES[st.phase].theme() : null;
                st.phase = idx;
                st.gapAt = TICK + 60;
                WINDUPS.remove(id);
                st.musicAt = TICK;
                music(server, near, stop, PHASES[idx].theme());
                for (ServerPlayerEntity sp : near) {
                    sp.sendMessage(Text.literal("Phase " + (idx + 1) + "/" + PHASES.length + ": " + PHASES[idx].title()).formatted(Formatting.AQUA, Formatting.BOLD), false);
                    sp.sendMessage(Text.literal(st.inv ? "<Axolotl the Invincible> " + INV_TAUNTS[idx] : "<Ancient Blue Axolotl> " + TAUNTS[idx]).formatted(st.inv ? Formatting.GOLD : Formatting.DARK_AQUA, Formatting.ITALIC), false);
                }
                sound(w, pos(ax), SoundEvents.ENTITY_AXOLOTL_SPLASH, 4.0f, 0.5f);
                particles(w, ParticleTypes.BUBBLE_POP, pos(ax).add(0, 3, 0), 80, 3.0, 0.2);
            } else if (TICK - st.musicAt > PHASES[idx].len() * 20L) {
                st.musicAt = TICK;
                music(server, near, null, PHASES[idx].theme());
            }
            bar.setName(Text.literal((st.inv ? "Axolotl the Invincible" : "Ancient Blue Axolotl") + "  -  " + (idx + 1) + "/" + PHASES.length + "  " + PHASES[idx].title()).formatted(st.inv ? Formatting.GOLD : Formatting.AQUA, Formatting.BOLD));
            bar.setColor(st.inv ? BossBar.Color.YELLOW : BossBar.Color.BLUE);
            if (st.inv && st.waveAt > 0 && TICK >= st.waveAt) {
                st.waveAt = TICK + 360 + ThreadLocalRandom.current().nextInt(120);
                tidalWave(ax, w, sc);
            }

            LivingEntity target = nearestFoe(ax, w, pos(ax), 55, Set.of());
            if (target == null) continue;
            if (FROZEN_GLOBAL.contains(id)) {
                WINDUPS.remove(id);
                continue;
            }
            faceTarget(ax, target);

            // drift: keep a comfortable distance, stay near home
            double dx = target.getX() - ax.getX(), dz = target.getZ() - ax.getZ();
            double dist = Math.sqrt(dx * dx + dz * dz);
            if (dist > 1.0) {
                double step = dist > 16 ? 2.0 : (dist < 7 ? -1.5 : 0.0);
                double nx = ax.getX() + dx / dist * step, nz = ax.getZ() + dz / dist * step;
                double hx = nx - st.home.x, hz = nz - st.home.z;
                if (hx * hx + hz * hz < 30 * 30 && step != 0.0) ax.requestTeleport(nx, ax.getY(), nz);
            }

            Windup wu = WINDUPS.get(id);
            if (wu != null) {
                if (TICK < wu.at()) {
                    windupFx(ax, w, wu);
                    continue;
                }
                WINDUPS.remove(id);
                BOSSES.put(id, new BossInfo(wu.pw(), (int) sc.day, true));
                boolean ok = false;
                try {
                    ok = wu.a().cast().run(ax, w, scaleDay((int) Math.max(st.inv ? 100 : 40, sc.day)));
                } catch (Exception ex) {
                    LOGGER.error("Final boss ability failed", ex);
                }
                BOSSES.put(id, new BossInfo(Power.FIREBALL, (int) sc.day, true));
                if (ok) {
                    st.last = wu.a().name();
                    readyArr(fid(id, wu.pw()))[KITS.get(wu.pw()).indexOf(wu.a())] = TICK + (long) (cdTicks(ax, wu.a(), sc.p) * 1.4);
                }
                st.gapAt = TICK + (st.inv ? (ThreadLocalRandom.current().nextDouble() < 0.4 ? 6 : Math.max(15, 55 - idx * 4)) : Math.max(25, 80 - idx * 5));
                continue;
            }
            if (TICK < st.gapAt) continue;

            Power pw = PHASES[idx].pw() != null ? PHASES[idx].pw() : Power.values()[ThreadLocalRandom.current().nextInt(Power.values().length)];
            if (st.inv && ThreadLocalRandom.current().nextDouble() < 0.4) pw = Power.values()[ThreadLocalRandom.current().nextInt(Power.values().length)];
            long[] ready = readyArr(fid(id, pw));
            int crowd = foes(ax, w, 12).size();
            double hp = ax.getHealth() / ax.getMaxHealth();
            Ability best = null;
            double bs = -9;
            for (Ability a : KITS.get(pw)) {
                if (BOSS_SKIP.contains(a.name()) || ready[KITS.get(pw).indexOf(a)] > TICK) continue;
                String d = a.desc().toLowerCase(Locale.ROOT);
                double score = ThreadLocalRandom.current().nextDouble();
                if (a.name().equals(st.last)) score -= 0.6;
                if (crowd >= 2 && (d.contains("area") || d.contains("radius") || d.contains("everything") || d.contains("all ") || d.contains("nearby"))) score += 0.5;
                if (dist > 18 && (d.contains("aim") || d.contains("look") || d.contains("target") || d.contains("fire"))) score += 0.4;
                if (hp < 0.3 && (d.contains("heal") || d.contains("drain") || d.contains("life"))) score += 0.6;
                if (score > bs) {
                    bs = score;
                    best = a;
                }
            }
            if (best == null) {
                st.gapAt = TICK + 20;
                continue;
            }
            startWindup(id, ax, w, pw, best, st.inv ? 28 : 40);
        }
    }

    private static void clearBar(UUID id) {
        ServerBossBar b = FINAL_BARS.remove(id);
        if (b != null) b.clearPlayers();
    }

    private static void finalDeath(ServerWorld w, LivingEntity boss) {
        UUID id = boss.getUuid();
        FinalState fs = FINALS.get(id);
        boolean inv = boss.getCommandTags().contains("dp_inv");
        FINALS.remove(id);
        WINDUPS.remove(id);
        clearBar(id);
        MinecraftServer server = w.getServer();
        List<ServerPlayerEntity> near = new ArrayList<>();
        for (ServerPlayerEntity sp : w.getPlayers()) if (sp.squaredDistanceTo(boss) < 90 * 90 && !sp.isSpectator()) near.add(sp);
        music(server, near, null, null);
        for (Phase ph : PHASES) for (ServerPlayerEntity sp : near) runCmd(server, "stopsound " + sp.getName().getString() + " record " + ph.theme());
        for (ServerPlayerEntity sp : near) {
            Integer cur = sp.getAttached(BPOINTS_ATTACHMENT);
            sp.setAttached(BPOINTS_ATTACHMENT, (cur == null ? 0 : cur) + (inv ? 40 : 10));
            sp.sendMessage(Text.literal((inv ? "Axolotl the Invincible is defeated! +40 skill points." : "The Ancient Blue Axolotl is defeated! +10 skill points.")).formatted(Formatting.GOLD, Formatting.BOLD), false);
        }
        Vec3d at = pos(boss).add(0, 1, 0);
        ItemStack heart = new ItemStack(Items.HEART_OF_THE_SEA, 1);
        heart.set(DataComponentTypes.CUSTOM_NAME, Text.literal("Heart of the Axolotl").formatted(Formatting.AQUA, Formatting.BOLD));
        ItemStack[] loot = {heart, new ItemStack(Items.NETHERITE_INGOT, 8), new ItemStack(Items.DIAMOND_BLOCK, 6),
                new ItemStack(Items.ENCHANTED_GOLDEN_APPLE, 8), new ItemStack(Items.TOTEM_OF_UNDYING, 3),
                new ItemStack(Items.NETHER_STAR, 2), new ItemStack(Items.ELYTRA, 1), new ItemStack(Items.MACE, 1),
                new ItemStack(Items.TRIDENT, 1), new ItemStack(Items.BEACON, 1), new ItemStack(Items.EMERALD_BLOCK, 4),
                new ItemStack(Items.EXPERIENCE_BOTTLE, 64)};
        for (ItemStack it : loot) w.spawnEntity(new ItemEntity(w, at.x, at.y, at.z, it));
        ExperienceOrbEntity.spawn(w, at, inv ? 40000 : 6000);
        if (inv) invincibleFinale(w, boss, near, at, server);
        if (fs != null && isCastleCenter(server, BlockPos.ofFloored(fs.home))) axoTeasers(w, BlockPos.ofFloored(fs.home), true);
        particles(w, ParticleTypes.TOTEM_OF_UNDYING, at, 200, 3.0, 0.5);
        try {
            Scoreboard sb = server.getScoreboard();
            if (sb.getTeam("dp_axolotl_slain") == null) sb.addTeam("dp_axolotl_slain");
        } catch (Exception ignored) {
            // flag could not be stored
        }
        for (ServerPlayerEntity sp : server.getPlayerManager().getPlayerList()) {
            sp.sendMessage(Text.literal((inv ? "Axolotl the Invincible has fallen, and the pond is finally quiet. " : "The Ancient Blue Axolotl has fallen. ") + "Its Grace now flows to everyone: Water Breathing, Dolphin's Grace and a trail of bubbles.")
                    .formatted(Formatting.AQUA, Formatting.BOLD), false);
        }
    }

    private static void tickGrace(MinecraftServer server) {
        try {
            if (server.getScoreboard().getTeam("dp_axolotl_slain") == null) return;
        } catch (Exception ex) {
            return;
        }
        for (ServerPlayerEntity sp : server.getPlayerManager().getPlayerList()) {
            if (!sp.isAlive() || sp.isSpectator()) continue;
            if (sp.getCommandTags().contains("dp_invslayer")) {
                ((ServerWorld) sp.getEntityWorld()).spawnParticles(ParticleTypes.END_ROD, sp.getX(), sp.getY() + 2.3, sp.getZ(), 3, 0.3, 0.05, 0.3, 0.0);
            }
            fx(sp, StatusEffects.WATER_BREATHING, 1, 400);
            fx(sp, StatusEffects.DOLPHINS_GRACE, 1, 400);
            Power gp = getPower(sp);
            if (gp != null && COSMETIC.get(gp) != null) {
                ((ServerWorld) sp.getEntityWorld()).spawnParticles(COSMETIC.get(gp), sp.getX(), sp.getY() + 0.2, sp.getZ(), 2, 0.3, 0.1, 0.3, 0.01);
            }
            ((ServerWorld) sp.getEntityWorld()).spawnParticles(ParticleTypes.BUBBLE, sp.getX(), sp.getY() + 1.0, sp.getZ(), 6, 0.4, 0.6, 0.4, 0.02);
        }
    }

    private static final Map<Power, ParticleEffect> COSMETIC = new EnumMap<>(Power.class);

    static {
        COSMETIC.put(Power.FIREBALL, ParticleTypes.SMALL_FLAME);
        COSMETIC.put(Power.JOHNNY, ParticleTypes.HAPPY_VILLAGER);
        COSMETIC.put(Power.TIMESTOP, ParticleTypes.END_ROD);
        COSMETIC.put(Power.DOMAIN, ParticleTypes.SQUID_INK);
        COSMETIC.put(Power.REWIND, ParticleTypes.ENCHANT);
        COSMETIC.put(Power.BLINK, ParticleTypes.PORTAL);
        COSMETIC.put(Power.GRAVITY, ParticleTypes.REVERSE_PORTAL);
        COSMETIC.put(Power.LEECH, ParticleTypes.COMPOSTER);
        COSMETIC.put(Power.MARK, ParticleTypes.CRIT);
        COSMETIC.put(Power.SURGE, ParticleTypes.ELECTRIC_SPARK);
    }

    private static boolean isSlain(MinecraftServer server) {
        try {
            return server.getScoreboard().getTeam("dp_axolotl_slain") != null;
        } catch (Exception ex) {
            return false;
        }
    }

    private static boolean isCastleCenter(MinecraftServer server, BlockPos p) {
        for (Team t : server.getScoreboard().getTeams()) {
            if (!t.getName().startsWith("dpc")) continue;
            try {
                long k = Long.parseLong(t.getName().substring(3), 36);
                if (castleKeyX(k) == p.getX() && castleKeyZ(k) == p.getZ()) return true;
            } catch (NumberFormatException ignored) {
                // not ours
            }
        }
        return false;
    }

    private static final String[] AXO = {"p.p.....p.p", ".pp.....pp.", "..#######..", ".#########.", ".#########.", "..#######..", "..........."};

    /** Pixel-art axolotl portraits along the great hall: it wakes as you walk in, and sleeps happily with a crown once slain. */
    private static void axoTeasers(ServerWorld w, BlockPos o, boolean slain) {
        int[] zs = {62, 78, 94};
        for (int s = 0; s < 3; s++) {
            Block[][] g = new Block[7][11];
            for (int r = 0; r < 7; r++) {
                for (int c = 0; c < 11; c++) {
                    char ch = AXO[r].charAt(c);
                    g[r][c] = ch == '#' ? Blocks.LIGHT_BLUE_CONCRETE : (ch == 'p' ? Blocks.PINK_CONCRETE : Blocks.DEEPSLATE_TILES);
                }
            }
            for (int side = 0; side < 2; side++) {
                int ec = side == 0 ? 2 : 8;
                boolean open = !slain && (s == 2 || (s == 1 && side == 0));
                if (open) {
                    g[3][ec] = Blocks.WHITE_CONCRETE;
                    g[4][ec] = Blocks.BLACK_CONCRETE;
                } else {
                    for (int d = -1; d <= 1; d++) g[4][ec + d] = Blocks.BLACK_CONCRETE;
                }
            }
            if (slain) {
                for (int c = 3; c <= 7; c++) {
                    g[1][c] = Blocks.GOLD_BLOCK;
                    if (c % 2 == 1) g[0][c] = Blocks.GOLD_BLOCK;
                }
                g[5][3] = Blocks.BLACK_CONCRETE;
                g[5][7] = Blocks.BLACK_CONCRETE;
                for (int c = 4; c <= 6; c++) g[6][c] = Blocks.BLACK_CONCRETE;
            } else {
                for (int c = 4; c <= 6; c++) g[5][c] = Blocks.BLACK_CONCRETE;
            }
            for (int r = 0; r < 7; r++) {
                for (int c = 0; c < 11; c++) {
                    w.setBlockState(new BlockPos(o.getX() - 7, o.getY() + 10 - r, o.getZ() + zs[s] + c - 5), g[r][c].getDefaultState(), Block.NOTIFY_LISTENERS);
                }
            }
        }
    }

    // ---------------------------------------------------------- easier ability switching
    /** True if a spot is inside some other player's Infinity bubble (summons may not teleport into it). */
    private static boolean inInfinity(ServerWorld w, Vec3d dest, UUID exceptOwner) {
        for (UUID id : INF_ON) {
            if (id.equals(exceptOwner)) continue;
            PlayerEntity pl = w.getPlayerByUuid(id);
            if (pl == null) continue;
            double r = lerp(3.5, 6.0, pOf(pl, w)) + 1.5;
            if (pos(pl).add(0, 1, 0).squaredDistanceTo(dest.add(0, 1, 0)) <= r * r) return true;
        }
        return false;
    }

    /** Evoker vexes summoned by a player's ally become that player's allies too. */
    private static void adoptVex(VexEntity vx) {
        MobEntity own = vx.getOwner();
        if (own == null) return;
        UUID ownerPlayer = ALLY_TO_OWNER.get(own.getUuid());
        if (ownerPlayer == null) return;
        vx.addCommandTag(ALLY_TAG);
        ALLY_TO_OWNER.put(vx.getUuid(), ownerPlayer);
        ALLY_ROLE.put(vx.getUuid(), "vex");
        vx.setTarget(null);
    }

    /** Move a boss that has ended up inside blocks to the nearest free spot. */
    private static void unstick(MobEntity m, ServerWorld w) {
        Vec3d base = pos(m);
        for (int r = 0; r <= 8; r += 2) {
            for (int i = 0; i < 8; i++) {
                double a = Math.PI * 2 * i / 8.0;
                for (int dy = 0; dy <= 6; dy += 2) {
                    Vec3d c = base.add(Math.cos(a) * r, dy, Math.sin(a) * r);
                    if (hasRoom(w, m, c)) {
                        m.getNavigation().stop();
                        m.requestTeleport(c.x, c.y, c.z);
                        return;
                    }
                }
            }
        }
    }

    private static final Map<UUID, Integer> LAST_SEL = new HashMap<>();

    /** Sneak + use: next ability; look down: previous; look up: swap back to the last one you used. */
    private static final Set<UUID> MENU_HINTED = new HashSet<>();

    private static void cycleSmart(ServerPlayerEntity pl, Power power) {
        if (MENU_HINTED.add(pl.getUuid())) {
            pl.sendMessage(click(Text.literal("Tip: sneak + right-click cycles your QUICK BAR. Look down = COMBO mode (right-click fires whatever is ready), look up = whole ability list. [Edit quick bar]").formatted(Formatting.DARK_AQUA, Formatting.ITALIC), "/power menu"), false);
        }
        Scale s = scaleFor(pl);
        float pitch = pl.getPitch();
        if (Boolean.TRUE.equals(pl.getAttached(GEST_OFF_ATTACHMENT))) {
            // CLASSIC mode: the original sneak + right-click: next, look down = previous, look up = last used
            List<Ability> cl = unlocked(power, s);
            int cc = Math.min(SELECTED.getOrDefault(pl.getUuid(), 0), cl.size() - 1);
            Integer lastC = LAST_SEL.get(pl.getUuid());
            int nx;
            if (pitch < -60f && lastC != null && lastC < cl.size()) nx = lastC;
            else if (pitch > 60f) nx = (cc - 1 + cl.size()) % cl.size();
            else nx = (cc + 1) % cl.size();
            LAST_SEL.put(pl.getUuid(), cc);
            SELECTED.put(pl.getUuid(), nx);
            announceSelection(pl, cl, nx);
            return;
        }
        if (pitch > 60f) {
            toggleCombo(pl);
            return;
        }
        List<Ability> list = unlocked(power, s);
        int cur = Math.min(SELECTED.getOrDefault(pl.getUuid(), 0), list.size() - 1);
        int next;
        if (pitch < -60f) {
            next = (cur + 1) % list.size();
        } else {
            List<Ability> qb = quickAbilities(pl, power, s);
            if (qb.isEmpty()) {
                next = (cur + 1) % list.size();
            } else {
                int qi = qb.indexOf(list.get(cur));
                next = list.indexOf(qb.get((qi + 1) % qb.size()));
            }
        }
        LAST_SEL.put(pl.getUuid(), cur);
        SELECTED.put(pl.getUuid(), next);
        announceSelection(pl, list, next);
    }

    // ---------------------------------------------------------- quick bar and combo mode
    private static final int QUICK_MAX = 5;
    private static final Map<UUID, List<String>> QUICK = new HashMap<>();
    private static final Set<UUID> COMBO_MODE = new HashSet<>();
    private static final Map<UUID, Integer> COMBO_POS = new HashMap<>();

    private static List<String> quickOf(ServerPlayerEntity pl) {
        List<String> q = QUICK.get(pl.getUuid());
        if (q != null) return q;
        q = new ArrayList<>();
        String raw = pl.getAttached(QUICK_ATTACHMENT);
        if (raw != null && !raw.isEmpty()) {
            for (String n : raw.split("\\|")) if (!n.isBlank()) q.add(n);
        }
        if (Boolean.TRUE.equals(pl.getAttached(ROT_ATTACHMENT))) COMBO_MODE.add(pl.getUuid());
        QUICK.put(pl.getUuid(), q);
        return q;
    }

    private static void saveQuick(ServerPlayerEntity pl) {
        pl.setAttached(QUICK_ATTACHMENT, String.join("|", quickOf(pl)));
    }

    private static boolean isCombo(ServerPlayerEntity pl) {
        quickOf(pl);
        return COMBO_MODE.contains(pl.getUuid());
    }

    private static boolean usable(ServerPlayerEntity pl, Ability a) {
        String g = SKILL_GATED.get(a.name());
        return g == null || skill(pl, g) >= 1;
    }

    /** Your loadout. Until you edit it, it is simply the first five abilities you can use. */
    private static List<Ability> quickAbilities(ServerPlayerEntity pl, Power pw, Scale s) {
        List<Ability> un = unlocked(pw, s);
        List<Ability> out = new ArrayList<>();
        for (String n : quickOf(pl)) {
            for (Ability a : un) {
                if (a.name().equals(n)) {
                    out.add(a);
                    break;
                }
            }
        }
        if (out.isEmpty()) {
            for (Ability a : un) {
                if (out.size() >= QUICK_MAX) break;
                if (a.name().equals("Dismiss") || !usable(pl, a)) continue;
                out.add(a);
            }
        }
        return out;
    }

    private static int quickIndex(ServerPlayerEntity pl, Power pw, Ability a) {
        return quickAbilities(pl, pw, scaleFor(pl)).indexOf(a);
    }

    private static String shortName(String n) {
        return n.length() <= 10 ? n : n.substring(0, 10);
    }

    private static void toggleCombo(ServerPlayerEntity pl) {
        quickOf(pl);
        boolean on = !COMBO_MODE.contains(pl.getUuid());
        if (on) COMBO_MODE.add(pl.getUuid());
        else COMBO_MODE.remove(pl.getUuid());
        pl.setAttached(ROT_ATTACHMENT, on);
        bar(pl, on ? "COMBO mode ON: right-click fires the next READY ability from your quick bar."
                : "COMBO mode OFF: right-click fires the selected ability.", on ? Formatting.LIGHT_PURPLE : Formatting.GRAY);
        sound((ServerWorld) pl.getEntityWorld(), pos(pl), SoundEvents.BLOCK_NOTE_BLOCK_CHIME.value(), 0.6f, on ? 1.6f : 0.8f);
    }

    private static void comboCast(ServerPlayerEntity pl, Power pw) {
        UUID id = pl.getUuid();
        Scale s = scaleFor(pl);
        List<Ability> qb = quickAbilities(pl, pw, s);
        if (qb.isEmpty() || FROZEN_GLOBAL.contains(id)) {
            activate(pl, pw);
            return;
        }
        List<Ability> un = unlocked(pw, s);
        long[] rd = readyArr(id);
        int start = COMBO_POS.getOrDefault(id, -1);
        if (start < -1) start = -1;
        boolean tried = false;
        for (int step = 1; step <= qb.size(); step++) {
            int qi = (start + step) % qb.size();
            Ability a = qb.get(qi);
            if (rd[KITS.get(pw).indexOf(a)] > TICK || !usable(pl, a)) continue;
            tried = true;
            SELECTED.put(id, un.indexOf(a));
            if (activate(pl, pw)) {
                COMBO_POS.put(id, qi);
                return;
            }
        }
        if (!tried) bar(pl, "Combo: nothing is ready yet.", Formatting.GRAY);
    }

    private static void toggleQuick(ServerPlayerEntity pl, String name) {
        Power pw = getPower(pl);
        if (pw == null) return;
        List<String> q = quickOf(pl);
        q.removeIf(n -> KITS.get(pw).stream().noneMatch(a -> a.name().equals(n)));
        if (q.isEmpty()) for (Ability a : quickAbilities(pl, pw, scaleFor(pl))) q.add(a.name());
        if (!q.remove(name)) {
            if (q.size() >= QUICK_MAX) {
                pl.sendMessage(Text.literal("Your quick bar is full (" + QUICK_MAX + "). Remove one first.").formatted(Formatting.RED), false);
                return;
            }
            q.add(name);
        }
        saveQuick(pl);
    }

    private static int quickCommand(ServerCommandSource src, String mode, String arg) throws CommandSyntaxException {
        ServerPlayerEntity p = src.getPlayerOrThrow();
        Power pw = getPower(p);
        if (pw == null) return 0;
        Scale s = scaleFor(p);
        if (mode.equals("reset")) {
            quickOf(p).clear();
            saveQuick(p);
        } else if (mode.equals("toggle")) {
            String lq = arg.trim().toLowerCase(Locale.ROOT);
            String found = null;
            for (Ability a : unlocked(pw, s)) {
                if (a.name().toLowerCase(Locale.ROOT).equals(lq) || dispName(p, a).toLowerCase(Locale.ROOT).equals(lq)) found = a.name();
            }
            if (found == null) {
                for (Ability a : unlocked(pw, s)) if (found == null && a.name().toLowerCase(Locale.ROOT).startsWith(lq)) found = a.name();
            }
            if (found == null) {
                src.sendError(Text.literal("No such ability. Options: " + String.join(", ", abilityNames(src))));
                return 0;
            }
            toggleQuick(p, found);
        }
        List<Ability> qb = quickAbilities(p, pw, s);
        p.sendMessage(Text.literal("=== Quick bar ===").formatted(Formatting.GOLD, Formatting.BOLD), false);
        long[] rd = readyArr(p.getUuid());
        for (int i = 0; i < qb.size(); i++) {
            long cd = rd[KITS.get(pw).indexOf(qb.get(i))] - TICK;
            p.sendMessage(click(Text.literal((i + 1) + ". " + dispName(p, qb.get(i)) + "  ").formatted(Formatting.AQUA), "/power select " + qb.get(i).name())
                    .append(cd > 0 ? Text.literal(fmt(cd)).formatted(Formatting.RED) : Text.literal("READY").formatted(Formatting.GREEN)), false);
        }
        p.sendMessage(click(Text.literal("[Edit in menu: right-click an ability to add or remove it]").formatted(Formatting.YELLOW), "/power menu"), false);
        p.sendMessage(click(Text.literal("[Combo mode: " + (isCombo(p) ? "ON" : "OFF") + " - click to toggle]").formatted(Formatting.LIGHT_PURPLE), "/power combo"), false);
        p.sendMessage(Text.literal("Sneak + right-click: next quick slot. Look down + sneak + right-click: combo mode. Look up: whole list.").formatted(Formatting.GRAY), false);
        return 1;
    }

    /** Summons are never enemies of each other. Only a boss's minions and a player's summons are hostile to one another. */
    private static boolean allyFriendly(UUID a, UUID b) {
        UUID oa = ALLY_TO_OWNER.get(a);
        UUID ob = ALLY_TO_OWNER.get(b);
        if (oa == null || ob == null) return false;
        return BOSSES.containsKey(oa) == BOSSES.containsKey(ob);
    }

    private static void sanitizeAllies(MinecraftServer server) {
        if (ALLY_TO_OWNER.isEmpty()) return;
        for (UUID id : new ArrayList<>(ALLY_TO_OWNER.keySet())) {
            Entity e = findEntity(server, id);
            if (!(e instanceof MobEntity m) || !m.isAlive()) continue;
            LivingEntity tg = m.getTarget();
            if (tg == null) continue;
            if (tg.getUuid().equals(ALLY_TO_OWNER.get(id)) || allyFriendly(id, tg.getUuid())) {
                m.setTarget(null);
                m.setAttacker(null);
            }
        }
    }

    private static List<String> abilityNames(ServerCommandSource src) {
        List<String> names = new ArrayList<>();
        try {
            ServerPlayerEntity p = src.getPlayerOrThrow();
            Power pw = getPower(p);
            if (pw != null) for (Ability a : unlocked(pw, scaleSrc(src))) names.add(a.name());
        } catch (Exception ignored) {
            // not a player
        }
        return names;
    }

    private static int selectCommand(ServerCommandSource src, String q) throws CommandSyntaxException {
        ServerPlayerEntity p = src.getPlayerOrThrow();
        Power pw = getPower(p);
        if (pw == null) return 0;
        List<Ability> list = unlocked(pw, scaleSrc(src));
        if (q.trim().equalsIgnoreCase("ready")) {
            cycleReady(p, pw);
            return 1;
        }
        int idx = -1;
        try {
            int wantNum = Integer.parseInt(q.trim());
            for (int i = 0; i < list.size(); i++) if (abNum(pw, list.get(i)) == wantNum) idx = i;
        } catch (NumberFormatException ex) {
            String lq = q.trim().toLowerCase(Locale.ROOT);
            for (int i = 0; i < list.size() && idx < 0; i++) if (list.get(i).name().toLowerCase(Locale.ROOT).equals(lq)) idx = i;
            for (int i = 0; i < list.size() && idx < 0; i++) if (dispName(p, list.get(i)).toLowerCase(Locale.ROOT).equals(lq)) idx = i;
            for (int i = 0; i < list.size() && idx < 0; i++) if (list.get(i).name().toLowerCase(Locale.ROOT).startsWith(lq)) idx = i;
        }
        if (idx < 0 || idx >= list.size()) {
            src.sendError(Text.literal("No such ability. Options: " + String.join(", ", abilityNames(src))));
            return 0;
        }
        LAST_SEL.put(p.getUuid(), Math.min(SELECTED.getOrDefault(p.getUuid(), 0), list.size() - 1));
        SELECTED.put(p.getUuid(), idx);
        announceSelection(p, list, idx);
        return 1;
    }

    // ---------------------------------------------------------- quality of life and easter eggs
    private static final Map<UUID, Long> READY_MASK = new HashMap<>();
    private static final Map<UUID, Integer> POINTS_SEEN = new HashMap<>();
    private static final Map<UUID, Long> PET_AT = new HashMap<>();
    private static final Map<UUID, ServerBossBar> BOSS_BARS = new HashMap<>();
    private static final Map<Power, String[]> QUIPS = new EnumMap<>(Power.class);
    private static final Map<Power, String> FLAVOR = new EnumMap<>(Power.class);

    static {
        QUIPS.put(Power.FIREBALL, new String[]{"Hot take.", "Fire in the hole!"});
        QUIPS.put(Power.JOHNNY, new String[]{"Reinforcements!", "Never fight alone."});
        QUIPS.put(Power.TIMESTOP, new String[]{"Time out!", "Hold that thought."});
        QUIPS.put(Power.DOMAIN, new String[]{"Welcome to my place.", "Mind the walls."});
        QUIPS.put(Power.REWIND, new String[]{"Let's try that again.", "Undo!"});
        QUIPS.put(Power.BLINK, new String[]{"Now you see me.", "Brb."});
        QUIPS.put(Power.GRAVITY, new String[]{"What goes up...", "Heavy topic."});
        QUIPS.put(Power.LEECH, new String[]{"Don't mind if I do.", "Thanks for the donation."});
        QUIPS.put(Power.MARK, new String[]{"Target acquired.", "You're on my list."});
        QUIPS.put(Power.SURGE, new String[]{"Feeling electric!", "Shocking, really."});
        FLAVOR.put(Power.FIREBALL, "Subtlety is for people who can't set things on fire.");
        FLAVOR.put(Power.JOHNNY, "Why fight alone when you can be rude in a group?");
        FLAVOR.put(Power.TIMESTOP, "Patience is a virtue. Stopping everyone else's is better.");
        FLAVOR.put(Power.DOMAIN, "Your house, my rules.");
        FLAVOR.put(Power.REWIND, "Mistakes are just first drafts.");
        FLAVOR.put(Power.BLINK, "Walking is for people with time.");
        FLAVOR.put(Power.GRAVITY, "The floor is a suggestion.");
        FLAVOR.put(Power.LEECH, "Everything you own is also mine, eventually.");
        FLAVOR.put(Power.MARK, "Once seen, never missed.");
        FLAVOR.put(Power.SURGE, "Nobody ever asked for a calm storm.");
    }

    private static final String[] TIPS = {
            "The Ancient Axolotl sleeps until it is struck. You can walk right up to it, read the room, and wake it only when you are ready.",
            "/power trial shows today's Daily Trial. Finish the day trial and the night hunt (monsters slain in the dark) for ripeness: every 100 points advances your personal day. Elite versions and daily streaks give more. Every 3rd completion gives a skill point.",
            "Major skills like Volatile and Pack unlock once you have earned 10 skill points in total; the skill menu shows each lock.",
            "Caves are never safe: boss mobs can appear underground in the daytime too.",
            "/power (or /power menu) opens a clickable ability menu. Click an ability to select it. Out of combat, that is the easiest way to switch.",
            "Your action bar shows your QUICK BAR: green is ready, red is cooling down, gold [brackets] is selected. Edit it with right-click in /power menu.",
            "A boss with a silly title gets a bonus to match it. The Third has more health, Esq. more armour, the Snackable drops goodies.",
            "Rumour says the castle's courtyard hides small rooms behind walls that look a little... cracked.",
            "Sneak + use cycles your quick bar. Look down while sneak-using to toggle COMBO mode (right-click fires the next ready ability, anime style), look up for the whole list, or sneak + use in the air for the next READY ability.",
            "Hold sneak with your trigger item, pause, then flick the camera: up is ability 1, then clockwise up-right 2, right 3 and so on. Right-click casts. /power gestures shows the full map. /power select <name or number> picks an ability directly, and /power select ready jumps to the next ready one.",
            "Boss abilities show a warning and a particle ring about 1.5 seconds before they land. Move!",
            "A totem pop gives you 3 seconds of safety from boss powers: use them to heal and re-totem.",
            "Armor and the Ward skill both reduce power damage. Netherite blunts boss magic a lot.",
            "Skill levels cost 1, 2, 3... points. Milestones at levels 3 and 5 reward going deep in one node.",
            "/power build lists ready-made skill presets for your power.",
            "Natural bosses scale to half the world day, structure bosses to the full day.",
            "A Nether Star lets you change power and refunds every skill point.",
            "Castles float in the outer End, and a tall beam of light marks each one once it appears.",
            "Time Stop also stops powers: frozen enemies can't cast anything.",
            "Infinity blocks projectiles and pushes enemies away. Summons can't teleport into it.",
            "Surge stacks fade if you stop killing. Recast it while it is running to stack it.",
            "/power cooldowns shows every cooldown at once, and /power item replaces a lost trigger item.",
            "Giant axolotls are suckers for tropical fish. Just saying."};

    private static void sendTip(ServerPlayerEntity p) {
        p.sendMessage(Text.literal("Tip: " + TIPS[ThreadLocalRandom.current().nextInt(TIPS.length)]).formatted(Formatting.DARK_AQUA, Formatting.ITALIC), false);
    }

    private static void maybeQuip(ServerPlayerEntity pl, Power pw) {
        trialProgress(pl, 1, 1);
        String[] q = QUIPS.get(pw);
        if (q != null && ThreadLocalRandom.current().nextInt(100) == 0) {
            pl.sendMessage(Text.literal("\"" + q[ThreadLocalRandom.current().nextInt(q.length)] + "\"").formatted(Formatting.GRAY, Formatting.ITALIC), false);
        }
    }

    private static MutableText readyTag(ServerPlayerEntity p, Ability a) {
        Power pw = getPower(p);
        if (pw == null) return Text.literal("");
        long cd = readyArr(p.getUuid())[KITS.get(pw).indexOf(a)] - TICK;
        return cd > 0 ? Text.literal("  cooldown " + fmt(cd)).formatted(Formatting.RED) : Text.literal("  READY").formatted(Formatting.GREEN);
    }

    private static void cycleReady(ServerPlayerEntity pl, Power power) {
        List<Ability> list = unlocked(power, scaleFor(pl));
        int cur = Math.min(SELECTED.getOrDefault(pl.getUuid(), 0), list.size() - 1);
        long[] rd = readyArr(pl.getUuid());
        for (int step = 1; step < list.size(); step++) {
            int idx = (cur + step) % list.size();
            if (rd[KITS.get(power).indexOf(list.get(idx))] <= TICK) {
                LAST_SEL.put(pl.getUuid(), cur);
                SELECTED.put(pl.getUuid(), idx);
                announceSelection(pl, list, idx);
                return;
            }
        }
        bar(pl, "No other ability is ready.", Formatting.GRAY);
    }

    private static int cooldownsCommand(ServerCommandSource src) throws CommandSyntaxException {
        ServerPlayerEntity p = src.getPlayerOrThrow();
        Power pw = getPower(p);
        if (pw == null) return 0;
        long[] rd = readyArr(p.getUuid());
        p.sendMessage(Text.literal("=== Cooldowns ===").formatted(Formatting.GOLD, Formatting.BOLD), false);
        for (Ability a : unlocked(pw, scaleSrc(src))) {
            long cd = rd[KITS.get(pw).indexOf(a)] - TICK;
            p.sendMessage(click(Text.literal("- " + dispName(p, a) + ": ").formatted(Formatting.AQUA), "/power select " + a.name())
                    .append(cd > 0 ? Text.literal(fmt(cd)).formatted(Formatting.RED) : Text.literal("READY").formatted(Formatting.GREEN)), false);
        }
        return 1;
    }

    private static int itemCommand(ServerCommandSource src) throws CommandSyntaxException {
        ServerPlayerEntity p = src.getPlayerOrThrow();
        Power pw = getPower(p);
        if (pw == null) return 0;
        for (int i = 0; i < p.getInventory().size(); i++) {
            if (p.getInventory().getStack(i).isOf(pw.item)) {
                src.sendError(Text.literal("You already carry your trigger item."));
                return 0;
            }
        }
        ItemStack st = new ItemStack(pw.item, 1);
        st.set(DataComponentTypes.CUSTOM_NAME, Text.literal(pw.display + " Focus").formatted(POWER_COLOR.get(pw)));
        p.giveItemStack(st);
        src.sendFeedback(() -> Text.literal("Here is a fresh trigger item."), false);
        return 1;
    }

    private static void tickQol(MinecraftServer server) {
        for (ServerPlayerEntity sp : server.getPlayerManager().getPlayerList()) {
            Scale s = scaleFor(sp);
            Power pw = getPower(sp);
            if (pw == null || !sp.isAlive()) continue;
            UUID id = sp.getUuid();
            long[] rd = readyArr(id);
            long mask = READY_MASK.getOrDefault(id, -1L);
            long nm = 0;
            boolean ping = false;
            List<Ability> list = unlocked(pw, s);
            int sel = Math.min(SELECTED.getOrDefault(id, 0), list.size() - 1);
            for (int i = 0; i < list.size(); i++) {
                int slot = KITS.get(pw).indexOf(list.get(i));
                boolean ready = rd[slot] <= TICK;
                if (ready) nm |= 1L << slot;
                if (ready && (mask & (1L << slot)) == 0 && list.get(i).cd1() >= 8) {
                    ping = true;
                    if (i == sel) bar(sp, list.get(i).name() + " is ready!", Formatting.GREEN);
                }
            }
            READY_MASK.put(id, nm);
            if (ping) sound((ServerWorld) sp.getEntityWorld(), pos(sp), SoundEvents.ENTITY_EXPERIENCE_ORB_PICKUP, 0.25f, 1.7f);
            if (TICK % 40 == 0) {
                int left = skillPointsLeft(sp, s);
                Integer seen = POINTS_SEEN.get(id);
                if (left > 0 && (seen == null || left > seen)) {
                    sp.sendMessage(click(Text.literal("[Spend] ").formatted(Formatting.GREEN, Formatting.BOLD), "/power skills")
                            .append(Text.literal("You have " + left + " unspent skill point(s).").formatted(Formatting.GRAY)), false);
                }
                POINTS_SEEN.put(id, left);
            }
        }
    }

    private static void bossBar(MobEntity boss, ServerWorld w, BossInfo bi) {
        ServerBossBar bar = BOSS_BARS.computeIfAbsent(boss.getUuid(), k -> new ServerBossBar(
                Text.literal(bi.pw().display + " Boss  [day " + bi.day() + "]").formatted(POWER_COLOR.get(bi.pw())),
                BossBar.Color.PURPLE, BossBar.Style.PROGRESS));
        bar.setPercent(Math.max(0f, Math.min(1f, boss.getHealth() / boss.getMaxHealth())));
        for (ServerPlayerEntity sp : w.getPlayers()) {
            boolean near = sp.isAlive() && sp.squaredDistanceTo(boss) < 50 * 50;
            boolean has = bar.getPlayers().contains(sp);
            if (near && !has) bar.addPlayer(sp);
            else if (!near && has) bar.removePlayer(sp);
        }
    }

    private static void clearBossBar(UUID id) {
        ServerBossBar b = BOSS_BARS.remove(id);
        if (b != null) b.clearPlayers();
    }

    private static void dropTrophy(ServerWorld w, LivingEntity boss, BossInfo bi) {
        if (ThreadLocalRandom.current().nextDouble() >= (bi.structure() ? 0.3 : 0.15)) return;
        ItemStack t = new ItemStack(Items.PAPER, 1);
        t.set(DataComponentTypes.CUSTOM_NAME, Text.literal(bi.pw().display + " Boss Trophy (day " + bi.day() + ")").formatted(POWER_COLOR.get(bi.pw()), Formatting.BOLD));
        w.spawnEntity(new ItemEntity(w, boss.getX(), boss.getY() + 0.5, boss.getZ(), t));
    }

    private static ActionResult axoPet(PlayerEntity player, World world, Hand hand, Entity entity) {
        if (world.isClient() || !entity.getCommandTags().contains(FINAL_TAG) || !(player instanceof ServerPlayerEntity sp)) return ActionResult.PASS;
        ItemStack st = sp.getStackInHand(hand);
        if (st.isOf(Items.NETHER_STAR)) return axoAscend(sp, (ServerWorld) world, entity, st);
        if (!(st.isOf(Items.TROPICAL_FISH_BUCKET) || st.isOf(Items.TROPICAL_FISH))) return ActionResult.PASS;
        if (TICK - PET_AT.getOrDefault(sp.getUuid(), -1000L) < 200) return ActionResult.SUCCESS;
        PET_AT.put(sp.getUuid(), TICK);
        FinalState fs = FINALS.get(entity.getUuid());
        boolean awake = fs != null && fs.awake;
        sp.sendMessage(Text.literal(awake ? "The Ancient Axolotl glances at the fish, then at you. \"Not now.\""
                : "The Ancient Axolotl smiles in its sleep and blows a single bubble.").formatted(Formatting.AQUA, Formatting.ITALIC), false);
        ServerWorld sw = (ServerWorld) world;
        sw.spawnParticles(ParticleTypes.HEART, entity.getX(), entity.getY() + entity.getHeight() * 0.6, entity.getZ(), 8, 1.5, 0.8, 1.5, 0.02);
        sound(sw, pos(entity), SoundEvents.ENTITY_AXOLOTL_IDLE_WATER, 2.0f, 0.6f);
        return ActionResult.SUCCESS;
    }

    private static void finalStop() {
        for (ServerBossBar b : BOSS_BARS.values()) b.clearPlayers();
        BOSS_BARS.clear();
        READY_MASK.clear();
        POINTS_SEEN.clear();
        WINDUPS.clear();
        DEATH_FX.clear();
        BOSS_WIN.clear();
        FINAL_WIN.clear();
        FINALS.clear();
        for (ServerBossBar b : FINAL_BARS.values()) b.clearPlayers();
        FINAL_BARS.clear();
        CASTLE_JOBS.clear();
    }

    private static int finalSpawnCmd(ServerCommandSource src) throws CommandSyntaxException {
        ServerPlayerEntity p = src.getPlayerOrThrow();
        ServerWorld w = (ServerWorld) p.getEntityWorld();
        Vec3d at = lookPoint(p, w, 12);
        MobEntity m = spawnFinal(w, at, (int) scale(src.getServer()).day);
        src.sendFeedback(() -> Text.literal(m == null ? "Could not spawn." : "Spawned the final boss. It sleeps until a player is within 25 blocks."), true);
        return 1;
    }

    // ---------------------------------------------------------- castle
    private static final int C_R = 118;
    private static final Deque<CastleJob> CASTLE_JOBS = new ArrayDeque<>();
    private static final int CASTLE_RATE = 1500;

    private static final class CastleJob {
        final ServerWorld w;
        final BlockPos o;
        final int day;
        final LongArrayList pos = new LongArrayList();
        final List<BlockState> st = new ArrayList<>();
        final List<long[]> chests = new ArrayList<>(); // x,y,z,roomIndex
        final ArrayDeque<Runnable> stages = new ArrayDeque<>();
        int idx = 0;
        boolean spawned = false;

        CastleJob(ServerWorld w, BlockPos o, int day) {
            this.w = w;
            this.o = o;
            this.day = day;
        }

        void set(int x, int y, int z, Block b) {
            set(x, y, z, b.getDefaultState());
        }

        void set(int x, int y, int z, BlockState s) {
            pos.add(BlockPos.asLong(o.getX() + x, o.getY() + y, o.getZ() + z));
            st.add(s);
        }

        void box(int x1, int y1, int z1, int x2, int y2, int z2, Block b) {
            for (int x = Math.min(x1, x2); x <= Math.max(x1, x2); x++)
                for (int y = Math.min(y1, y2); y <= Math.max(y1, y2); y++)
                    for (int z = Math.min(z1, z2); z <= Math.max(z1, z2); z++) set(x, y, z, b);
        }
    }

    private record Theme(Power pw, Block wall, Block fa, Block fb, Block pillar, Block main, Block accent) {}

    private static final Theme[] THEMES = {
            new Theme(Power.FIREBALL, Blocks.RED_NETHER_BRICKS, Blocks.POLISHED_BLACKSTONE, Blocks.RED_TERRACOTTA, Blocks.CHISELED_POLISHED_BLACKSTONE, Blocks.ORANGE_CONCRETE, Blocks.YELLOW_CONCRETE),
            new Theme(Power.JOHNNY, Blocks.MOSSY_STONE_BRICKS, Blocks.DEEPSLATE_TILES, Blocks.MOSS_BLOCK, Blocks.CHISELED_STONE_BRICKS, Blocks.GREEN_CONCRETE, Blocks.LIME_CONCRETE),
            new Theme(Power.TIMESTOP, Blocks.CUT_SANDSTONE, Blocks.POLISHED_ANDESITE, Blocks.YELLOW_TERRACOTTA, Blocks.CHISELED_SANDSTONE, Blocks.YELLOW_CONCRETE, Blocks.WHITE_CONCRETE),
            new Theme(Power.DOMAIN, Blocks.POLISHED_BLACKSTONE_BRICKS, Blocks.OBSIDIAN, Blocks.PURPLE_TERRACOTTA, Blocks.CRYING_OBSIDIAN, Blocks.PURPLE_CONCRETE, Blocks.MAGENTA_CONCRETE),
            new Theme(Power.REWIND, Blocks.QUARTZ_BRICKS, Blocks.SMOOTH_QUARTZ, Blocks.LIGHT_BLUE_TERRACOTTA, Blocks.QUARTZ_PILLAR, Blocks.LIGHT_BLUE_CONCRETE, Blocks.WHITE_CONCRETE),
            new Theme(Power.BLINK, Blocks.END_STONE_BRICKS, Blocks.PURPUR_BLOCK, Blocks.BLACK_CONCRETE, Blocks.PURPUR_PILLAR, Blocks.MAGENTA_CONCRETE, Blocks.LIME_CONCRETE),
            new Theme(Power.GRAVITY, Blocks.DEEPSLATE_BRICKS, Blocks.POLISHED_DEEPSLATE, Blocks.BLUE_TERRACOTTA, Blocks.CHISELED_DEEPSLATE, Blocks.BLUE_CONCRETE, Blocks.RED_CONCRETE),
            new Theme(Power.LEECH, Blocks.BRICKS, Blocks.POLISHED_GRANITE, Blocks.RED_TERRACOTTA, Blocks.CHISELED_STONE_BRICKS, Blocks.RED_CONCRETE, Blocks.PINK_CONCRETE),
            new Theme(Power.MARK, Blocks.SPRUCE_PLANKS, Blocks.DARK_OAK_PLANKS, Blocks.SPRUCE_PLANKS, Blocks.STRIPPED_DARK_OAK_LOG, Blocks.WHITE_CONCRETE, Blocks.RED_CONCRETE),
            new Theme(Power.SURGE, Blocks.WAXED_CUT_COPPER, Blocks.WAXED_CUT_COPPER, Blocks.WAXED_OXIDIZED_CUT_COPPER, Blocks.WAXED_CHISELED_COPPER, Blocks.YELLOW_CONCRETE, Blocks.WHITE_CONCRETE)};

    private static final String[][] ART = {
            {"..#####..", ".#+++++#.", "#+++++++#", "#+++++++#", "#+++++++#", "#+++++++#", "#+++++++#", ".#+++++#.", "..#####.."}, // fireball
            {"...###...", "...###...", "#...#...#", ".#..#..#.", "..#####..", "....#....", "...#.#...", "..#...#..", ".#.....#."}, // summoner
            {"..#####..", ".#.....#.", "#...+...#", "#...+...#", "#...++++#", "#.......#", "#.......#", ".#.....#.", "..#####.."}, // clock
            {"#########", "#.......#", "#.#####.#", "#.#...#.#", "#.#.+.#.#", "#.#...#.#", "#.#####.#", "#.......#", "#########"}, // domain
            {".........", "...#...#.", "..##..##.", ".###.###.", "####.####", ".###.###.", "..##..##.", "...#...#.", "........."}, // rewind
            {"....#....", "...#.#...", "..#...#..", ".#..+..#.", "#...+...#", ".#..+..#.", "..#...#..", "...#.#...", "....#...."}, // blink
            {"..#####..", ".#######.", "#########", "#########", "+++++++++", "#########", "#########", ".#######.", "..#####.."}, // gravity
            {"....#....", "....#....", "...###...", "...###...", "..#####..", ".#######.", ".#######.", ".#######.", "..#####.."}, // leech
            {"....#....", "....#....", "..#####..", ".#.....#.", "##..+..##", ".#.....#.", "..#####..", "....#....", "....#...."}, // mark
            {"....###..", "...###...", "..###....", ".#######.", "....###..", "...###...", "..##.....", ".##......", "#........"}}; // surge

    private static int castleKeyX(long k) {
        return (int) (k >> 26) - 33554432;
    }

    private static int castleKeyZ(long k) {
        return (int) (k & ((1L << 26) - 1)) - 33554432;
    }

    private static long castleKey(int x, int z) {
        return ((long) (x + 33554432) << 26) | (long) (z + 33554432);
    }

    private static boolean castleBuilt(MinecraftServer server, long key) {
        return server.getScoreboard().getTeam("dpc" + Long.toString(key, 36)) != null;
    }

    private static void markCastle(MinecraftServer server, long key) {
        try {
            server.getScoreboard().addTeam("dpc" + Long.toString(key, 36));
        } catch (Exception ex) {
            LOGGER.warn("Could not record castle", ex);
        }
    }

    private static long mix(long z) {
        z = (z ^ (z >>> 30)) * 0xBF58476D1CE4E5B9L;
        z = (z ^ (z >>> 27)) * 0x94D049BB133111EBL;
        return z ^ (z >>> 31);
    }

    private static int[] castleSite(long seed, int cx, int cz) {
        long h = mix(seed ^ (cx * 341873128712L) ^ (cz * 132897987541L) ^ 0x51EDL);
        if (Math.floorMod(h, 1000L) >= 350) return null;
        int x = (int) (cx * 768L + 150 + Math.floorMod(h >>> 10, 468L));
        int z = (int) (cz * 768L + 150 + Math.floorMod(h >>> 30, 468L));
        if ((long) x * x + (long) z * z < 1100L * 1100L) return null;
        return new int[]{x, z};
    }

    private static final Set<UUID> CASTLE_HINTED = new HashSet<>();

    private static boolean nearCastle(MinecraftServer server, ServerPlayerEntity sp, double r) {
        if (((ServerWorld) sp.getEntityWorld()).getRegistryKey() != World.END) return false;
        for (Team t : server.getScoreboard().getTeams()) {
            if (!t.getName().startsWith("dpc")) continue;
            try {
                long k = Long.parseLong(t.getName().substring(3), 36);
                if (Math.hypot(sp.getX() - castleKeyX(k), sp.getZ() - castleKeyZ(k)) < r) return true;
            } catch (NumberFormatException ignored) {
                // not ours
            }
        }
        return false;
    }

    private static void castleHints(MinecraftServer server) {
        for (ServerPlayerEntity sp : server.getPlayerManager().getPlayerList()) {
            if (CASTLE_HINTED.contains(sp.getUuid()) || !nearCastle(server, sp, 110)) continue;
            CASTLE_HINTED.add(sp.getUuid());
            sp.sendMessage(click(Text.literal("[Set respawn here] ").formatted(Formatting.GREEN, Formatting.BOLD), "/power castlespawn")
                    .append(Text.literal("You are inside a castle: click to make it your respawn point (or use /power castlespawn any time inside).").formatted(Formatting.GRAY)), false);
        }
    }

    private static int castleSpawn(ServerCommandSource src) throws CommandSyntaxException {
        ServerPlayerEntity p = src.getPlayerOrThrow();
        if (!nearCastle(src.getServer(), p, 115)) {
            src.sendError(Text.literal("You can only set this respawn point inside a castle."));
            return 0;
        }
        runCmd(src.getServer(), "execute in " + ((ServerWorld) p.getEntityWorld()).getRegistryKey().getValue() + " run spawnpoint " + p.getName().getString() + " " + p.getBlockX() + " " + p.getBlockY() + " " + p.getBlockZ());
        p.sendMessage(Text.literal("Respawn point set inside the castle.").formatted(Formatting.GREEN), false);
        return 1;
    }

    private static void scanCastles(MinecraftServer server) {
        castleHints(server);
        for (ServerPlayerEntity sp : server.getPlayerManager().getPlayerList()) {
            ServerWorld w = (ServerWorld) sp.getEntityWorld();
            if (w.getRegistryKey() != World.END) continue;
            int pcx = Math.floorDiv((int) sp.getX(), 768), pcz = Math.floorDiv((int) sp.getZ(), 768);
            for (int dx = -1; dx <= 1; dx++) {
                for (int dz = -1; dz <= 1; dz++) {
                    int[] site = castleSite(w.getSeed(), pcx + dx, pcz + dz);
                    if (site == null) continue;
                    double ddx = sp.getX() - site[0], ddz = sp.getZ() - site[1];
                    if (ddx * ddx + ddz * ddz > 300 * 300) continue;
                    long key = castleKey(site[0], site[1]);
                    if (castleBuilt(server, key)) continue;
                    markCastle(server, key);
                    queueCastle(w, new BlockPos(site[0], 92, site[1]), (int) scale(server).day);
                }
            }
        }
    }

    private static void queueCastle(ServerWorld w, BlockPos o, int day) {
        CastleJob j = new CastleJob(w, o, day);
        planCastle(j);
        CASTLE_JOBS.add(j);
    }

    private static int castleHere(ServerCommandSource src) throws CommandSyntaxException {
        ServerPlayerEntity p = src.getPlayerOrThrow();
        BlockPos o = p.getBlockPos().down();
        markCastle(src.getServer(), castleKey(o.getX(), o.getZ()));
        queueCastle((ServerWorld) p.getEntityWorld(), o, (int) scale(src.getServer()).day);
        src.sendFeedback(() -> Text.literal("Building a castle around you (about 10 seconds). Stand still near its centre."), true);
        return 1;
    }

    private static int castleWhere(ServerCommandSource src) throws CommandSyntaxException {
        ServerPlayerEntity p = src.getPlayerOrThrow();
        int n = 0;
        for (Team t : src.getServer().getScoreboard().getTeams()) {
            if (!t.getName().startsWith("dpc")) continue;
            try {
                long k = Long.parseLong(t.getName().substring(3), 36);
                int x = castleKeyX(k), z = castleKeyZ(k);
                p.sendMessage(click(Text.literal("Castle at x=" + x + " z=" + z + " in the End  [click to teleport, OP]").formatted(Formatting.AQUA),
                        "/execute in minecraft:the_end run tp @s " + x + " 130 " + z), false);
                n++;
            } catch (NumberFormatException ignored) {
                // not ours
            }
        }
        if (n == 0) p.sendMessage(Text.literal("No castle has been found or built yet. They are very rare, in the outer End islands (over 1000 blocks out).").formatted(Formatting.GRAY), false);
        return 1;
    }

    private static int castleLocate(ServerCommandSource src) throws CommandSyntaxException {
        ServerPlayerEntity p = src.getPlayerOrThrow();
        ServerWorld end = src.getServer().getWorld(World.END);
        if (end == null) return 0;
        int pcx = Math.floorDiv((int) p.getX(), 768), pcz = Math.floorDiv((int) p.getZ(), 768);
        int[] best = null;
        double bd = Double.MAX_VALUE;
        for (int dx = -12; dx <= 12; dx++) {
            for (int dz = -12; dz <= 12; dz++) {
                int[] s = castleSite(end.getSeed(), pcx + dx, pcz + dz);
                if (s == null) continue;
                double d = Math.hypot(s[0] - p.getX(), s[1] - p.getZ());
                if (d < bd) {
                    bd = d;
                    best = s;
                }
            }
        }
        if (best == null) {
            p.sendMessage(Text.literal("No castle site within about 9000 blocks of you.").formatted(Formatting.GRAY), false);
            return 0;
        }
        p.sendMessage(Text.literal("Nearest castle site (End): x=" + best[0] + " z=" + best[1] + ", about " + (int) bd + " blocks away. It builds itself when you get within 300 blocks.").formatted(Formatting.AQUA), false);
        return 1;
    }

    private static void tickCastle(MinecraftServer server) {
        CastleJob j = CASTLE_JOBS.peek();
        if (j == null) return;
        if (j.idx < j.pos.size()) {
            int end = Math.min(j.pos.size(), j.idx + CASTLE_RATE);
            for (; j.idx < end; j.idx++) {
                j.w.setBlockState(BlockPos.fromLong(j.pos.getLong(j.idx)), j.st.get(j.idx), Block.NOTIFY_LISTENERS | Block.FORCE_STATE);
            }
            if (j.idx >= j.pos.size()) {
                j.pos.clear();
                j.st.clear();
                j.idx = 0;
            }
            return;
        }
        Runnable r = j.stages.poll();
        if (r != null) {
            r.run();
            return;
        }
        if (!j.spawned) {
            j.spawned = true;
            finishCastle(j);
            return;
        }
        CASTLE_JOBS.poll();
    }

    private static Direction dirOf(int dx, int dz) {
        if (dx > 0) return Direction.EAST;
        if (dx < 0) return Direction.WEST;
        return dz > 0 ? Direction.SOUTH : Direction.NORTH;
    }

    private static final int RROOM = 74;

    private static void underside(CastleJob j, int from, int to) {
        final int R = C_R;
        for (int x = -R; x <= R; x++) {
            for (int z = -R; z <= R; z++) {
                double d = Math.sqrt(x * x + z * z);
                if (d > R) continue;
                for (int dy = from; dy <= to; dy++) {
                    double rr = R * Math.sqrt(1.0 - (dy / 36.0) * (dy / 36.0));
                    if (d <= rr && d >= rr - 2.2) {
                        j.set(x, -dy, z, ((x * 7 + z * 13 + dy * 3) % 11 == 0) ? Blocks.CRYING_OBSIDIAN : (dy % 6 == 0 ? Blocks.OBSIDIAN : Blocks.END_STONE));
                    }
                }
            }
        }
    }

    private static void dome(CastleJob j, int y0, int y1) {
        for (int y = y0; y <= y1; y++) {
            for (int x = -44; x <= 44; x++) {
                for (int z = -44; z <= 44; z++) {
                    double d = Math.sqrt(x * x + y * y + z * z);
                    if (d < 41.5 || d >= 43.5) continue;
                    Block b;
                    if (Math.floorMod((x >> 2) + (y >> 2) + (z >> 2), 5) == 0) b = Blocks.LIGHT_BLUE_STAINED_GLASS;
                    else if (((x + y + z) & 7) == 0) b = Blocks.SEA_LANTERN;
                    else b = y % 12 < 6 ? Blocks.PURPUR_BLOCK : (y % 12 < 9 ? Blocks.AMETHYST_BLOCK : Blocks.OBSIDIAN);
                    j.set(x, 36 + y, z, b);
                }
            }
        }
    }

    private static void chandelier(CastleJob j, int x, int z, int topY) {
        for (int y = topY - 1; y >= topY - 8; y--) j.set(x, y, z, Blocks.IRON_BARS);
        j.set(x, topY - 9, z, Blocks.GOLD_BLOCK);
        j.set(x + 1, topY - 9, z, Blocks.SEA_LANTERN);
        j.set(x - 1, topY - 9, z, Blocks.SEA_LANTERN);
        j.set(x, topY - 9, z + 1, Blocks.SEA_LANTERN);
        j.set(x, topY - 9, z - 1, Blocks.SEA_LANTERN);
        j.set(x, topY - 10, z, Blocks.SEA_LANTERN);
    }

    private static void planCastle(CastleJob j) {
        final int R = C_R;
        // island top: checkered courtyard with golden rings
        j.stages.add(() -> {
            for (int x = -R; x <= R; x++) {
                for (int z = -R; z <= R; z++) {
                    double d = Math.sqrt(x * x + z * z);
                    if (d > R) continue;
                    Block top;
                    if (d >= 108) top = Blocks.END_STONE;
                    else if (((int) d) % 12 == 0) top = Blocks.GOLD_BLOCK;
                    else top = (((x >> 2) + (z >> 2)) & 1) == 0 ? Blocks.END_STONE_BRICKS : Blocks.PURPUR_BLOCK;
                    j.set(x, 0, z, top);
                    j.set(x, -1, z, d < 108 ? Blocks.OBSIDIAN : Blocks.END_STONE);
                }
            }
        });
        j.stages.add(() -> underside(j, 2, 17));
        j.stages.add(() -> underside(j, 18, 34));
        // curtain wall, gate, lamp posts
        j.stages.add(() -> {
            for (int x = -105; x <= 105; x++) {
                for (int z = -105; z <= 105; z++) {
                    double d = Math.sqrt(x * x + z * z);
                    if (d < 100 || d >= 103.5) continue;
                    for (int y = 1; y <= 16; y++) j.set(x, y, z, y % 8 == 0 ? Blocks.GOLD_BLOCK : (y % 4 == 0 ? Blocks.POLISHED_BLACKSTONE_BRICKS : Blocks.DEEPSLATE_BRICKS));
                    if (Math.floorMod((int) Math.floor(Math.atan2(z, x) * 90 / Math.PI), 2) == 0) j.set(x, 17, z, Blocks.DEEPSLATE_BRICKS);
                }
            }
            j.box(-6, 1, 98, 6, 12, 106, Blocks.AIR);
            j.box(-7, 13, 99, 7, 14, 104, Blocks.GOLD_BLOCK);
            for (int x = -6; x <= 6; x += 2) j.box(x, 9, 102, x, 12, 102, Blocks.IRON_BARS);
            for (int i = 0; i < 40; i++) {
                double a = Math.toRadians(i * 9.0 + 4.5);
                if (Math.abs(Math.toDegrees(a) - 90.0) < 12) continue;
                int x = (int) Math.round(Math.cos(a) * 92), z = (int) Math.round(Math.sin(a) * 92);
                j.box(x, 1, z, x, 5, z, Blocks.QUARTZ_PILLAR);
                j.set(x, 6, z, Blocks.GOLD_BLOCK);
                j.set(x, 7, z, Blocks.SEA_LANTERN);
            }
        });
        j.stages.add(() -> {
            for (int k = 0; k < 12; k++) {
                if (k == 2 || k == 3) continue;
                double a = Math.toRadians(15 + 30 * k);
                tower(j, (int) Math.round(101 * Math.cos(a)), (int) Math.round(101 * Math.sin(a)), 7, 32);
            }
            tower(j, -16, 101, 9, 40);
            tower(j, 16, 101, 9, 40);
        });
        // keep: ring wall with ribs, floor mosaic and pool
        j.stages.add(() -> {
            for (int x = -44; x <= 44; x++) {
                for (int z = -44; z <= 44; z++) {
                    double d = Math.sqrt(x * x + z * z);
                    double ang = Math.atan2(z, x);
                    if (d >= 40 && d < 43) {
                        boolean rib = Math.floorMod((int) Math.floor(ang * 60 / Math.PI), 4) == 0;
                        for (int y = 1; y <= 36; y++) j.set(x, y, z, rib ? Blocks.PURPUR_PILLAR : (y % 12 == 0 ? Blocks.GOLD_BLOCK : Blocks.END_STONE_BRICKS));
                    }
                    if (d < 40) {
                        Block fl;
                        if (d < 12) fl = Blocks.WATER;
                        else if (d < 14) fl = Blocks.GOLD_BLOCK;
                        else {
                            int m = ((int) (d / 3)) % 3;
                            fl = m == 0 ? Blocks.PURPUR_BLOCK : (m == 1 ? Blocks.END_STONE_BRICKS : Blocks.AMETHYST_BLOCK);
                            double deg = Math.toDegrees(ang) + 360.0;
                            double rel = Math.abs(((deg % 36.0) + 36.0) % 36.0 - 0.0);
                            if (d > 16 && (rel < 4 || rel > 32)) fl = THEMES[Math.floorMod((int) Math.round(deg / 36.0), 10)].main();
                        }
                        j.set(x, 0, z, fl);
                        if (d < 12) j.set(x, -1, z, Blocks.PRISMARINE_BRICKS);
                    }
                }
            }
        });
        j.stages.add(() -> dome(j, 0, 22));
        j.stages.add(() -> {
            dome(j, 23, 43);
            j.box(-2, 78, -2, 2, 92, 2, Blocks.PURPUR_PILLAR);
            j.box(-1, 93, -1, 1, 93, 1, Blocks.GOLD_BLOCK);
            j.set(0, 94, 0, Blocks.BEACON);
        });
        // ten great symbols around the chamber
        j.stages.add(() -> {
            for (int k = 0; k < 10; k++) {
                double centre = Math.toRadians(k * 36.0);
                Theme th = THEMES[k];
                for (int row = 0; row < 9; row++) {
                    for (int col = 0; col < 9; col++) {
                        char c = ART[k][row].charAt(col);
                        Block b = c == '#' ? th.main() : (c == '+' ? th.accent() : Blocks.BLACK_CONCRETE);
                        for (int s = 0; s < 3; s++) {
                            double a = centre + ((col - 4) * 2.6 + (s - 1) * 0.87) / 40.0;
                            if (Math.abs(Math.floorMod((int) Math.round(Math.toDegrees(a)), 360) - 90) < 9) continue;
                            int x = (int) Math.round(Math.cos(a) * 40.4), z = (int) Math.round(Math.sin(a) * 40.4);
                            for (int dy = 0; dy < 3; dy++) j.set(x, 32 - row * 3 - dy, z, b);
                        }
                    }
                }
            }
        });
        // keep door, pillars, chandeliers
        j.stages.add(() -> {
            j.box(-4, 1, 38, 4, 14, 44, Blocks.AIR);
            j.box(-6, 15, 40, 6, 16, 43, Blocks.GOLD_BLOCK);
            j.box(-5, 1, 40, -5, 14, 43, Blocks.PURPUR_PILLAR);
            j.box(5, 1, 40, 5, 14, 43, Blocks.PURPUR_PILLAR);
            for (int i = 0; i < 24; i++) {
                double a = Math.toRadians(i * 15.0);
                if (Math.abs(Math.toDegrees(a) - 90.0) < 24) continue;
                int x = (int) Math.round(Math.cos(a) * 33), z = (int) Math.round(Math.sin(a) * 33);
                j.box(x, 1, z, x, 28, z, Blocks.PURPUR_PILLAR);
                j.set(x, 1, z, Blocks.GOLD_BLOCK);
                j.set(x, 29, z, Blocks.GOLD_BLOCK);
                j.set(x, 30, z, Blocks.SEA_LANTERN);
            }
            int[][] cs = {{0, 0}, {22, 0}, {-22, 0}, {0, -22}, {0, 22}, {16, 16}, {-16, 16}, {16, -16}, {-16, -16}};
            for (int[] c : cs) chandelier(j, c[0], c[1], 36 + (int) Math.floor(Math.sqrt(Math.max(0.0, 41.0 * 41.0 - c[0] * c[0] - c[1] * c[1]))));
        });
        // cloister ring around the keep
        j.stages.add(() -> {
            for (int x = -57; x <= 57; x++) {
                for (int z = -57; z <= 57; z++) {
                    double d = Math.sqrt(x * x + z * z);
                    if (d < 49 || d >= 56) continue;
                    int ai = Math.floorMod((int) Math.floor(Math.atan2(z, x) * 60 / Math.PI), 3);
                    j.set(x, 0, z, ((x + z) & 1) == 0 ? Blocks.POLISHED_BLACKSTONE : Blocks.POLISHED_DEEPSLATE);
                    j.set(x, 9, z, ((x & 3) == 0 && (z & 3) == 0) ? Blocks.SEA_LANTERN : Blocks.POLISHED_BLACKSTONE_BRICKS);
                    boolean in = d >= 50.5 && d < 54.5;
                    for (int y = 1; y <= 8; y++) {
                        if (in) j.set(x, y, z, Blocks.AIR);
                        else if (d >= 54.5 && ai == 0 && y >= 3 && y <= 6) j.set(x, y, z, Blocks.LIGHT_BLUE_STAINED_GLASS);
                        else if (d < 50.5 && y == 6 && ai == 1) j.set(x, y, z, Blocks.SEA_LANTERN);
                        else j.set(x, y, z, y % 4 == 0 ? Blocks.GOLD_BLOCK : Blocks.POLISHED_BLACKSTONE_BRICKS);
                    }
                }
            }
        });
        // the great hall from the gate to the keep
        j.stages.add(() -> {
            for (int z = 44; z <= 99; z++) {
                for (int x = -8; x <= 8; x++) {
                    boolean edge = Math.abs(x) == 8;
                    j.set(x, 0, z, Math.abs(x) <= 2 ? Blocks.PURPUR_BLOCK : (Math.abs(x) == 3 ? Blocks.GOLD_BLOCK : (((x + z) & 1) == 0 ? Blocks.SMOOTH_QUARTZ : Blocks.POLISHED_ANDESITE)));
                    for (int y = 1; y <= 18; y++) {
                        if (!edge) j.set(x, y, z, Blocks.AIR);
                        else if (z % 8 == 0) j.set(x, y, z, Blocks.QUARTZ_PILLAR);
                        else if (y >= 5 && y <= 14 && z % 8 >= 3 && z % 8 <= 5) j.set(x, y, z, Blocks.LIGHT_BLUE_STAINED_GLASS);
                        else j.set(x, y, z, y % 9 == 0 ? Blocks.GOLD_BLOCK : Blocks.END_STONE_BRICKS);
                    }
                    j.set(x, 19, z, edge ? Blocks.PURPUR_PILLAR : (((x & 3) == 0 && (z & 3) == 0) ? Blocks.SEA_LANTERN : (Math.abs(x) % 4 == 2 ? Blocks.AMETHYST_BLOCK : Blocks.PURPUR_BLOCK)));
                    if (Math.abs(x) <= 2) j.set(x, 1, z, Blocks.PURPLE_CARPET);
                    else if (Math.abs(x) == 3) j.set(x, 1, z, Blocks.YELLOW_CARPET);
                }
                if (z % 8 == 0) for (int sx = -6; sx <= 6; sx += 12) {
                    j.box(sx, 1, z, sx, 17, z, Blocks.QUARTZ_PILLAR);
                    j.set(sx, 1, z, Blocks.GOLD_BLOCK);
                    j.set(sx, 17, z, Blocks.GOLD_BLOCK);
                }
                if (z >= 52 && z <= 92 && (z - 52) % 10 == 0) chandelier(j, 0, z, 18);
            }
            for (int sx = -8; sx <= 8; sx += 16) {
                j.box(sx, 1, 49, sx, 8, 54, Blocks.AIR);
                j.box(sx, 9, 49, sx, 9, 54, Blocks.GOLD_BLOCK);
            }
        });
        for (int k = 0; k < 10; k++) {
            final int kk = k;
            j.stages.add(() -> room(j, kk));
        }
        j.stages.add(() -> axoTeasers(j.w, j.o, isSlain(j.w.getServer())));
        j.stages.add(() -> secrets(j));
    }

    private static void tower(CastleJob j, int cx, int cz, int r, int h) {
        for (int x = -r - 1; x <= r + 1; x++) {
            for (int z = -r - 1; z <= r + 1; z++) {
                double d = Math.sqrt(x * x + z * z);
                if (d > r + 0.5) continue;
                boolean shell = d >= r - 1.0;
                if (shell) {
                    for (int y = 1; y <= h; y++) {
                        Block b = y % 10 == 0 ? Blocks.GOLD_BLOCK : (((x == 0 || z == 0) && y % 7 == 3) ? Blocks.SEA_LANTERN : Blocks.POLISHED_BLACKSTONE_BRICKS);
                        j.set(cx + x, y, cz + z, b);
                    }
                    if (((x + z) & 1) == 0) j.set(cx + x, h + 2, cz + z, Blocks.POLISHED_BLACKSTONE_BRICKS);
                }
                j.set(cx + x, h + 1, cz + z, Blocks.OBSIDIAN);
            }
        }
        int ch = 2 * r;
        for (int k = 0; k < ch; k++) {
            double rr = (r + 1) * (1.0 - k / (double) ch);
            for (int x = -r - 1; x <= r + 1; x++) {
                for (int z = -r - 1; z <= r + 1; z++) {
                    double d = Math.sqrt(x * x + z * z);
                    if (d <= rr && d > rr - 1.3) j.set(cx + x, h + 3 + k, cz + z, k % 2 == 0 ? Blocks.PURPUR_BLOCK : Blocks.AMETHYST_BLOCK);
                }
            }
        }
        j.set(cx, h + 3 + ch, cz, Blocks.END_ROD);
        j.set(cx, h + 4 + ch, cz, Blocks.END_ROD);
    }

    private static void room(CastleJob j, int k) {
        Theme th = THEMES[k];
        double ang = Math.toRadians(k * 36.0);
        int cx = (int) Math.round(RROOM * Math.cos(ang)), cz = (int) Math.round(RROOM * Math.sin(ang));
        int fx = 0, fz = 0;
        if (Math.abs(cx) >= Math.abs(cz)) fx = cx > 0 ? 1 : -1;
        else fz = cz > 0 ? 1 : -1;
        int rx = -fz, rz = fx;
        int bx = cx - fx * 12, bz = cz - fz * 12;
        for (int v = 0; v <= 24; v++) {
            for (int u = -12; u <= 12; u++) {
                int x = bx + fx * v + rx * u, z = bz + fz * v + rz * u;
                boolean edge = v == 0 || v == 24 || u == -12 || u == 12;
                boolean corner = (v == 0 || v == 24) && (u == -12 || u == 12);
                j.set(x, 0, z, ((u + v) & 1) == 0 ? th.fa() : th.fb());
                if (edge) {
                    boolean rib = (u == -12 || u == 12) ? v % 6 == 0 : Math.floorMod(u + 12, 6) == 0;
                    for (int y = 1; y <= 22; y++) {
                        Block b;
                        if (corner || rib) b = th.pillar();
                        else if ((u == -12 || u == 12) && y >= 8 && y <= 16 && v % 6 >= 2 && v % 6 <= 4) b = Blocks.SEA_LANTERN;
                        else b = y % 7 == 0 ? th.accent() : th.wall();
                        j.set(x, y, z, b);
                    }
                    if (((u + v) & 1) == 0) j.set(x, 24, z, th.wall());
                } else {
                    for (int y = 1; y <= 22; y++) j.set(x, y, z, Blocks.AIR);
                }
                j.set(x, 23, z, edge ? th.pillar() : ((Math.floorMod(u, 4) == 0 && v % 4 == 0) ? Blocks.SEA_LANTERN : th.wall()));
            }
        }
        // door with arch
        for (int u = -2; u <= 2; u++) for (int y = 1; y <= 9; y++) j.set(bx + rx * u, y, bz + rz * u, Blocks.AIR);
        for (int u = -3; u <= 3; u++) j.set(bx + rx * u, 10, bz + rz * u, Blocks.GOLD_BLOCK);
        for (int y = 1; y <= 9; y++) {
            j.set(bx + rx * 3, y, bz + rz * 3, th.pillar());
            j.set(bx - rx * 3, y, bz - rz * 3, th.pillar());
        }
        // floor symbol in the middle of the room
        for (int row = 0; row < 9; row++) {
            for (int col = 0; col < 9; col++) {
                char c = ART[k][row].charAt(col);
                if (c == '.') continue;
                for (int a = 0; a < 2; a++) {
                    for (int b = 0; b < 2; b++) {
                        int u = (col - 4) * 2 + a, v = 12 + (4 - row) * 2 + b;
                        j.set(bx + fx * v + rx * u, 0, bz + fz * v + rz * u, c == '#' ? th.main() : th.accent());
                    }
                }
            }
        }
        // mural on the far wall inside a gold frame
        for (int u = -10; u <= 9; u++) {
            for (int y = 2; y <= 21; y++) {
                int x = bx + fx * 24 + rx * u, z = bz + fz * 24 + rz * u;
                Block b = Blocks.GOLD_BLOCK;
                if (u >= -9 && u <= 8 && y >= 3 && y <= 20) {
                    char c = ART[k][(20 - y) / 2].charAt((u + 9) / 2);
                    b = c == '#' ? th.main() : (c == '+' ? th.accent() : Blocks.BLACK_CONCRETE);
                }
                j.set(x, y, z, b);
            }
        }
        // pillars
        for (int s = -1; s <= 1; s += 2) {
            for (int v = 6; v <= 18; v += 6) {
                int x = bx + fx * v + rx * 7 * s, z = bz + fz * v + rz * 7 * s;
                j.box(x, 1, z, x, 21, z, th.pillar());
                j.set(x, 1, z, Blocks.GOLD_BLOCK);
                j.set(x, 21, z, Blocks.GOLD_BLOCK);
            }
        }
        // hovering orb centrepiece
        for (int a = -3; a <= 3; a++) {
            for (int y = -3; y <= 3; y++) {
                for (int b = -3; b <= 3; b++) {
                    double d = Math.sqrt(a * a + y * y + b * b);
                    int x = bx + fx * (12 + b) + rx * a, z = bz + fz * (12 + b) + rz * a;
                    if (d == 0) j.set(x, 11, z, Blocks.SEA_LANTERN);
                    else if (d >= 2.2 && d <= 3.3) j.set(x, 11 + y, z, (Math.abs(y) & 1) == 0 ? th.main() : th.accent());
                }
            }
        }
        // a little blue axolotl peeking from a corner
        int pu = k % 2 == 0 ? -11 : 11;
        int px = bx + fx * 22 + rx * pu, pz = bz + fz * 22 + rz * pu;
        j.set(px, 1, pz, Blocks.LIGHT_BLUE_CONCRETE);
        j.set(px, 2, pz, Blocks.LIGHT_BLUE_CONCRETE);
        j.set(px, 3, pz, Blocks.PINK_CONCRETE);
        j.set(px - fx, 2, pz - fz, Blocks.BLACK_CONCRETE);
        // three chests against the mural wall
        Direction face = dirOf(-fx, -fz);
        for (int s = -1; s <= 1; s++) {
            int x = bx + fx * 23 + rx * 8 * s, z = bz + fz * 23 + rz * 8 * s;
            j.set(x, 1, z, Blocks.CHEST.getDefaultState().with(ChestBlock.FACING, face));
            j.chests.add(new long[]{j.o.getX() + x, j.o.getY() + 1, j.o.getZ() + z, k, s + 1});
        }
        // covered hallway from the door to the cloister ring
        int dir = -(fx + fz);
        int a0 = fx != 0 ? bx : bz;
        int fixed = fx != 0 ? bz : bx;
        int a1 = (fx != 0 ? fx : fz) * (int) Math.sqrt(Math.max(0.0, 54.3 * 54.3 - (double) fixed * fixed));
        for (int a = a0; dir < 0 ? a >= a1 : a <= a1; a += dir) {
            for (int p = -3; p <= 3; p++) {
                int x = fx != 0 ? a : fixed + p, z = fx != 0 ? fixed + p : a;
                for (int y = 0; y <= 8; y++) {
                    Block b;
                    if (y == 0) b = th.fa();
                    else if (y == 8) b = th.pillar();
                    else if (Math.abs(p) == 3) b = y % 4 == 0 ? th.accent() : th.wall();
                    else b = (y == 7 && p == 0 && a % 6 == 0) ? Blocks.SEA_LANTERN : Blocks.AIR;
                    j.set(x, y, z, b);
                }
            }
        }
        // make sure the doorway is completely clear
        for (int u = -2; u <= 2; u++) for (int v = -2; v <= 2; v++) for (int y = 1; y <= 8; y++)
            j.set(bx + fx * v + rx * u, y, bz + fz * v + rz * u, Blocks.AIR);
    }

    private static void finishCastle(CastleJob j) {
        ServerWorld w = j.w;
        for (long[] c : j.chests) {
            if (!(w.getBlockEntity(new BlockPos((int) c[0], (int) c[1], (int) c[2])) instanceof ChestBlockEntity ch)) continue;
            List<ItemStack> items = new ArrayList<>();
            Theme th = c[3] >= 100 ? null : THEMES[(int) c[3]];
            if (c[3] >= 100) {
                items.addAll(secretLoot((int) c[3] - 100));
            } else if (c[4] == 1) {
                items.addAll(themedLoot(th.pw()));
            } else {
                items.addAll(List.of(new ItemStack(Items.DIAMOND, 12), new ItemStack(Items.EMERALD, 16), new ItemStack(Items.GOLD_INGOT, 24),
                        new ItemStack(Items.GOLDEN_APPLE, 5), new ItemStack(Items.EXPERIENCE_BOTTLE, 32), new ItemStack(Items.NETHERITE_INGOT, c[4] == 2 ? 3 : 1),
                        new ItemStack(Items.TOTEM_OF_UNDYING, 1), new ItemStack(th.pw().item, 3)));
                if (c[4] == 2 && c[3] % 2 == 0) items.add(new ItemStack(Items.ENCHANTED_GOLDEN_APPLE, 1));
            }
            List<Integer> slots = new ArrayList<>();
            for (int i = 0; i < 27; i++) slots.add(i);
            java.util.Collections.shuffle(slots);
            for (int i = 0; i < items.size() && i < 27; i++) ch.setStack(slots.get(i), items.get(i));
        }
        int gd = Math.min(100, (int) Math.ceil(j.day * 1.1) + 3);
        for (int k = 0; k < 10; k++) {
            double a = Math.toRadians(k * 36.0);
            Vec3d at = new Vec3d(j.o.getX() + Math.round(RROOM * Math.cos(a)) + 0.5, j.o.getY() + 1, j.o.getZ() + Math.round(RROOM * Math.sin(a)) + 0.5);
            MobEntity g = spawnBoss(w, THEMES[k].pw(), at, gd, true);
            if (g != null) {
                g.addCommandTag("dp_castle");
                setAttr(g, EntityAttributes.MAX_HEALTH, Math.min(1024.0, g.getMaxHealth() * 1.6));
                g.setHealth(g.getMaxHealth());
            }
        }
        spawnFinal(w, new Vec3d(j.o.getX() + 0.5, j.o.getY() + 0.1, j.o.getZ() + 0.5), j.day);
        for (ServerPlayerEntity sp : w.getPlayers()) {
            if (sp.squaredDistanceTo(j.o.getX(), j.o.getY(), j.o.getZ()) < 300 * 300) {
                sp.sendMessage(Text.literal("A colossal castle rises from the void... ten guardians and something huge sleep within.").formatted(Formatting.AQUA, Formatting.BOLD), false);
            }
        }
    }

    private static void castleCompass(MinecraftServer server) {
        String[] names = {"east", "south-east", "south", "south-west", "west", "north-west", "north", "north-east"};
        for (ServerPlayerEntity sp : server.getPlayerManager().getPlayerList()) {
            ServerWorld w = (ServerWorld) sp.getEntityWorld();
            if (w.getRegistryKey() != World.END) continue;
            int pcx = Math.floorDiv((int) sp.getX(), 768), pcz = Math.floorDiv((int) sp.getZ(), 768);
            int[] best = null;
            double bd = Double.MAX_VALUE;
            for (int dx = -3; dx <= 3; dx++) {
                for (int dz = -3; dz <= 3; dz++) {
                    int[] s = castleSite(w.getSeed(), pcx + dx, pcz + dz);
                    if (s == null || castleBuilt(server, castleKey(s[0], s[1]))) continue;
                    double d = Math.hypot(s[0] - sp.getX(), s[1] - sp.getZ());
                    if (d < bd) {
                        bd = d;
                        best = s;
                    }
                }
            }
            if (best == null || bd > 2400 || bd < 175) continue;
            int idx = Math.floorMod((int) Math.round(Math.atan2(best[1] - sp.getZ(), best[0] - sp.getX()) / (Math.PI / 4)), 8);
            sp.sendMessage(Text.literal("An ancient castle stirs to the " + names[idx] + ", about " + (int) bd + " blocks away. Look for a beam of light.").formatted(Formatting.AQUA), true);
        }
    }




    // ---------------------------------------------------------- daily trials, mastery and bonus days
    private static final class Trial {
        int day;
        int kind;
        int target;
        int prog;
        double frac;
        boolean done;
        boolean elite;
        int nTarget;
        int nProg;
        boolean nDone;
        boolean nElite;
        boolean nAnnounced;
    }

    private static final Map<UUID, Trial> TRIALS = new HashMap<>();
    private static final Map<UUID, Vec3d> TRIAL_POS = new HashMap<>();
    private static final int MAX_BONUS_DAYS = 50;
    private static final int F_TDONE = 1, F_TELITE = 2, F_NDONE = 4, F_NELITE = 8, F_FULL = 16;

    private static int calDay(MinecraftServer server) {
        return (int) (server.getOverworld().getTime() / 24000L);
    }

    private static boolean isNightNow(MinecraftServer server) {
        long tod = server.getOverworld().getTimeOfDay() % 24000L;
        return tod >= 13000L && tod < 23000L;
    }

    private static int flagsOf(ServerPlayerEntity sp, int cd) {
        Long v = sp.getAttached(DAYFLAGS_ATTACHMENT);
        if (v == null || v / 32L != (long) cd) return 0;
        return (int) (v % 32L);
    }

    private static void addFlag(ServerPlayerEntity sp, int cd, int flag) {
        sp.setAttached(DAYFLAGS_ATTACHMENT, (long) cd * 32L + (long) (flagsOf(sp, cd) | flag));
    }

    private static int trialTarget(int kind, int day) {
        return switch (kind) {
            case 0 -> 10 + day / 4;
            case 1 -> 12 + day / 5;
            case 2 -> 600 + day * 20;
            default -> 14 + day / 3;
        };
    }

    private static String trialText(Trial t) {
        return switch (t.kind) {
            case 0 -> "Slay " + t.target + " hostile monsters";
            case 1 -> "Use your abilities " + t.target + " times";
            case 2 -> "Travel " + t.target + " blocks on foot";
            default -> "Mine " + t.target + " ore blocks";
        };
    }

    private static boolean isOreState(net.minecraft.block.BlockState s) {
        return s.isIn(BlockTags.COAL_ORES) || s.isIn(BlockTags.IRON_ORES) || s.isIn(BlockTags.COPPER_ORES) || s.isIn(BlockTags.GOLD_ORES)
                || s.isIn(BlockTags.REDSTONE_ORES) || s.isIn(BlockTags.LAPIS_ORES) || s.isIn(BlockTags.DIAMOND_ORES) || s.isIn(BlockTags.EMERALD_ORES);
    }

    private static Trial trialOf(ServerPlayerEntity sp) {
        MinecraftServer server = ((ServerWorld) sp.getEntityWorld()).getServer();
        int cd = calDay(server);
        Trial t = TRIALS.get(sp.getUuid());
        if (t == null || t.day != cd) {
            t = new Trial();
            t.day = cd;
            t.kind = Math.floorMod(sp.getUuid().hashCode() + cd * 7, 4);
            int pd = (int) scaleFor(sp).day;
            t.target = trialTarget(t.kind, pd);
            t.nTarget = 18 + pd / 3;
            int fl = flagsOf(sp, cd);
            t.done = (fl & F_TDONE) != 0;
            t.elite = (fl & F_TELITE) != 0;
            t.nDone = (fl & F_NDONE) != 0;
            t.nElite = (fl & F_NELITE) != 0;
            if (t.done) t.prog = t.target;
            if (t.nDone) t.nProg = t.nTarget;
            TRIALS.put(sp.getUuid(), t);
            if (getPower(sp) != null && !(t.done && t.nDone)) {
                sp.sendMessage(Text.literal("Daily Trial: " + trialText(t) + ".  Night Hunt at dusk: slay " + t.nTarget + " monsters in the dark.  (/power trial)")
                        .formatted(Formatting.AQUA, Formatting.BOLD), false);
            }
        }
        return t;
    }

    private static void trialProgress(ServerPlayerEntity sp, int kind, int amount) {
        if (amount <= 0 || getPower(sp) == null) return;
        Trial t = trialOf(sp);
        if (t.kind != kind) return;
        int before = t.prog;
        t.prog += amount;
        if (!t.done && t.prog >= t.target) {
            t.done = true;
            addFlag(sp, t.day, F_TDONE);
            masteryUp(sp);
            sp.sendMessage(Text.literal("Daily Trial complete! Keep going: " + (t.target * 5 / 2) + " total makes it ELITE (big bonus).").formatted(Formatting.GOLD, Formatting.BOLD), false);
            award(sp, 20, "Daily Trial");
            checkFull(sp, t);
        } else if (t.done && !t.elite && t.prog >= t.target * 5 / 2) {
            t.elite = true;
            addFlag(sp, t.day, F_TELITE);
            sp.sendMessage(Text.literal("ELITE Daily Trial!").formatted(Formatting.LIGHT_PURPLE, Formatting.BOLD), false);
            award(sp, 25, "Elite Trial");
        } else if (kind != 2) {
            int goal = t.done ? t.target * 5 / 2 : t.target;
            if (!t.elite && t.prog * 4 / goal != before * 4 / goal) bar(sp, (t.done ? "Elite trial: " : "Trial: ") + t.prog + "/" + goal, Formatting.AQUA);
        }
    }

    private static void nightProgress(ServerPlayerEntity sp, int amount) {
        if (amount <= 0 || getPower(sp) == null) return;
        Trial t = trialOf(sp);
        int before = t.nProg;
        t.nProg += amount;
        if (!t.nDone && t.nProg >= t.nTarget) {
            t.nDone = true;
            addFlag(sp, t.day, F_NDONE);
            masteryUp(sp);
            sp.sendMessage(Text.literal("Night Hunt complete! Slay " + (t.nTarget * 11 / 5) + " in all before dawn for ELITE.").formatted(Formatting.GOLD, Formatting.BOLD), false);
            award(sp, 20, "Night Hunt");
            checkFull(sp, t);
        } else if (t.nDone && !t.nElite && t.nProg >= t.nTarget * 11 / 5) {
            t.nElite = true;
            addFlag(sp, t.day, F_NELITE);
            sp.sendMessage(Text.literal("ELITE Night Hunt!").formatted(Formatting.LIGHT_PURPLE, Formatting.BOLD), false);
            award(sp, 25, "Elite Night Hunt");
        } else if (!t.nElite) {
            int goal = t.nDone ? t.nTarget * 11 / 5 : t.nTarget;
            if (t.nProg * 4 / goal != before * 4 / goal) bar(sp, (t.nDone ? "Elite night hunt: " : "Night hunt: ") + t.nProg + "/" + goal, Formatting.DARK_AQUA);
        }
    }

    private static int masteryUp(ServerPlayerEntity sp) {
        Integer mc = sp.getAttached(MASTERY_ATTACHMENT);
        int m = (mc == null ? 0 : mc) + 1;
        sp.setAttached(MASTERY_ATTACHMENT, m);
        ServerWorld w = (ServerWorld) sp.getEntityWorld();
        if (m % 3 == 0) {
            Integer cur = sp.getAttached(BPOINTS_ATTACHMENT);
            sp.setAttached(BPOINTS_ATTACHMENT, (cur == null ? 0 : cur) + 1);
            sp.sendMessage(Text.literal("Mastery " + m + ": +1 skill point (/power skills).").formatted(Formatting.GREEN), false);
        }
        particles(w, ParticleTypes.TOTEM_OF_UNDYING, pos(sp).add(0, 1, 0), 40, 0.6, 0.3);
        sound(w, pos(sp), SoundEvents.ENTITY_PLAYER_LEVELUP, 1.0f, 1.2f);
        return m;
    }

    /** Doing the day trial AND the night hunt on the same day is a Full Day: it builds a streak. */
    private static void checkFull(ServerPlayerEntity sp, Trial t) {
        if (!t.done || !t.nDone) return;
        if ((flagsOf(sp, t.day) & F_FULL) != 0) return;
        addFlag(sp, t.day, F_FULL);
        Integer last = sp.getAttached(STREAKDAY_ATTACHMENT);
        Integer st = sp.getAttached(STREAK_ATTACHMENT);
        int streak = st == null ? 0 : st;
        if (last != null && last == t.day - 1) streak++;
        else streak = 1;
        sp.setAttached(STREAK_ATTACHMENT, streak);
        sp.setAttached(STREAKDAY_ATTACHMENT, t.day);
        sp.sendMessage(Text.literal("FULL DAY! Streak: " + streak + " day(s) (+" + Math.min(25, streak) + "% ripeness).").formatted(Formatting.GOLD, Formatting.BOLD), false);
        award(sp, 10, "Full Day");
    }

    /** Ripeness fills towards bonus days: every 100 points is one. The streak multiplies it (up to +25%). */
    private static void award(ServerPlayerEntity sp, int base, String why) {
        Integer bd = sp.getAttached(DAYBONUS_ATTACHMENT);
        if (bd != null && bd >= MAX_BONUS_DAYS) return;
        Integer st = sp.getAttached(STREAK_ATTACHMENT);
        Integer last = sp.getAttached(STREAKDAY_ATTACHMENT);
        int cd = calDay(((ServerWorld) sp.getEntityWorld()).getServer());
        int streak = (st == null || last == null || last < cd - 1) ? 0 : st;
        double mult = 1.0 + 0.01 * Math.min(25, streak);
        int pts = (int) Math.round(base * mult);
        Integer rp = sp.getAttached(RIPE_ATTACHMENT);
        int ripe = (rp == null ? 0 : rp) + pts;
        while (ripe >= 100) {
            ripe -= 100;
            addPersonalDay(sp, 1, "ripening");
        }
        sp.setAttached(RIPE_ATTACHMENT, ripe);
        sp.sendMessage(Text.literal(why + ": +" + pts + " ripeness (" + ripe + "/100)").formatted(Formatting.LIGHT_PURPLE), false);
    }

    private static void addPersonalDay(ServerPlayerEntity sp, int n, String why) {
        Integer cur = sp.getAttached(DAYBONUS_ATTACHMENT);
        int c = cur == null ? 0 : cur;
        if (c >= MAX_BONUS_DAYS) {
            sp.sendMessage(Text.literal("Your power has matured as far as time-skips can take it (" + MAX_BONUS_DAYS + " bonus days).").formatted(Formatting.GRAY), false);
            return;
        }
        sp.setAttached(DAYBONUS_ATTACHMENT, Math.min(MAX_BONUS_DAYS, c + n));
        long wd = scale(((ServerWorld) sp.getEntityWorld()).getServer()).day;
        sp.sendMessage(Text.literal("Your power ripens from " + why + ": +" + n + " bonus day. Your personal day is now " + scaleFor(sp).day + ".")
                .formatted(Formatting.LIGHT_PURPLE, Formatting.BOLD), false);
        if (c + n > wd) {
            sp.sendMessage(Text.literal("(You can never be further ahead than twice the world day, so " + (c + n - wd) + " bonus day(s) are banked until the world catches up.)")
                    .formatted(Formatting.GRAY), false);
        }
    }

    private static void trialKill(LivingEntity e, DamageSource src, MinecraftServer server) {
        if (!(e instanceof Monster) || BOSSES.containsKey(e.getUuid()) || e.getCommandTags().contains(ALLY_TAG)) return;
        ServerPlayerEntity k = null;
        if (src.getAttacker() instanceof ServerPlayerEntity sp) {
            k = sp;
        } else {
            UUID ow = HIT_OWNER.get(e.getUuid());
            if (ow != null) k = server.getPlayerManager().getPlayer(ow);
        }
        if (k == null) return;
        trialProgress(k, 0, 1);
        if (k.getEntityWorld() == server.getOverworld() && isNightNow(server)) nightProgress(k, 1);
    }

    private static void tickTrials(MinecraftServer server) {
        boolean night = isNightNow(server);
        tickBats(server);
        for (ServerPlayerEntity sp : server.getPlayerManager().getPlayerList()) {
            if (getPower(sp) == null || !sp.isAlive() || sp.isSpectator()) continue;
            Trial t = trialOf(sp);
            if (night && !t.nAnnounced) {
                t.nAnnounced = true;
                if (!t.nDone) {
                    sp.sendMessage(Text.literal("Night falls. NIGHT HUNT: slay " + t.nTarget + " monsters in the dark (overworld) before dawn.").formatted(Formatting.DARK_AQUA, Formatting.BOLD), false);
                }
            }
            Vec3d now = pos(sp);
            Vec3d last = TRIAL_POS.put(sp.getUuid(), now);
            if (t.kind != 2 || last == null) continue;
            if (sp.getVehicle() != null || sp.isGliding()) continue; // on foot only
            double d = Math.hypot(now.x - last.x, now.z - last.z);
            if (d > 25) continue; // teleports do not count
            t.frac += d;
            int whole = (int) t.frac;
            t.frac -= whole;
            trialProgress(sp, 2, whole);
        }
    }

    private static int trialCommand(ServerCommandSource src) throws CommandSyntaxException {
        ServerPlayerEntity p = src.getPlayerOrThrow();
        if (getPower(p) == null) return 0;
        Trial t = trialOf(p);
        Integer mc = p.getAttached(MASTERY_ATTACHMENT);
        int m = mc == null ? 0 : mc;
        Integer bd = p.getAttached(DAYBONUS_ATTACHMENT);
        Integer rp = p.getAttached(RIPE_ATTACHMENT);
        Integer st = p.getAttached(STREAK_ATTACHMENT);
        Integer last = p.getAttached(STREAKDAY_ATTACHMENT);
        int cd = calDay(src.getServer());
        int streak = (st == null || last == null || last < cd - 1) ? 0 : st;
        long wd = scale(src.getServer()).day;
        p.sendMessage(Text.literal("=== Daily Trial & Night Hunt ===").formatted(Formatting.GOLD, Formatting.BOLD), false);
        String d1 = t.done ? (t.elite ? "ELITE done" : "done, elite at " + (t.target * 5 / 2) + ": " + t.prog) : t.prog + "/" + t.target;
        p.sendMessage(Text.literal("Day: " + trialText(t) + "  (" + d1 + ")").formatted(t.done ? Formatting.GREEN : Formatting.AQUA), false);
        String d2 = t.nDone ? (t.nElite ? "ELITE done" : "done, elite at " + (t.nTarget * 11 / 5) + ": " + t.nProg) : t.nProg + "/" + t.nTarget;
        p.sendMessage(Text.literal("Night: slay " + t.nTarget + " monsters between dusk and dawn  (" + d2 + ")").formatted(t.nDone ? Formatting.GREEN : Formatting.DARK_AQUA), false);
        p.sendMessage(Text.literal("Ripeness " + (rp == null ? 0 : rp) + "/100 -> +1 bonus day.  Streak: " + streak + " full day(s) (+" + Math.min(25, streak) + "%).  Bonus days: "
                + (bd == null ? 0 : bd) + "/" + MAX_BONUS_DAYS + " (world day " + wd + ", you can be at most twice that).").formatted(Formatting.LIGHT_PURPLE), false);
        p.sendMessage(Text.literal("Points: trial 20, elite trial 25, night hunt 20, elite night 25, full day 10 = 100 = one bonus day. A guardian kill is +1 day. Mastery " + m
                + ": a skill point every 3 completions. Perfect play, every single day, is the only way to reach day 100 by world day 50.").formatted(Formatting.GRAY), false);
        return 1;
    }


    // ---------------------------------------------------------- Axolotl the Invincible
    private static Scale finalScale(MinecraftServer server) {
        Scale best = scale(server);
        for (ServerPlayerEntity sp : server.getPlayerManager().getPlayerList()) {
            if (sp.isSpectator()) continue;
            Scale ps = scaleFor(sp);
            if (ps.day > best.day) best = ps;
        }
        return best;
    }

    private static double finalDiv(LivingEntity v) {
        return FINAL_DIV * (v.getCommandTags().contains("dp_inv") ? 2.5 : 1.0);
    }

    private static boolean goldify(MinecraftServer server, Entity e) {
        boolean a = runCmd(server, "data merge entity " + e.getUuidAsString() + " {Variant:\"gold\"}");
        boolean b = runCmd(server, "data merge entity " + e.getUuidAsString() + " {Variant:2}");
        return a || b;
    }

    private static final String[] INV_TAUNTS = {
            "You woke the pond's oldest secret. Bold.",
            "Nine guardians down? I was just warming up.",
            "Gold suits me, doesn't it?",
            "Every power you have, I have too. All of them.",
            "Do you hear that? That's the sound of a very patient fish.",
            "You came all this way for a pet. How sweet.",
            "I've watched a hundred days go by. You are the first to reach the bottom.",
            "My bubbles have seen empires. Yours is next.",
            "Every phase, a different power. Every power, mine.",
            "Still standing? Impressive. Annoying, but impressive.",
            "The pond remembers every one of your mistakes.",
            "Invincible is not a title. It is a promise."};

    private static void secondWind(ServerWorld w, LivingEntity v) {
        v.addCommandTag("dp_wind");
        v.setHealth(v.getMaxHealth() * 0.35f);
        FinalState fs = FINALS.get(v.getUuid());
        if (fs != null) {
            fs.wind = true;
            fs.gapAt = TICK + 100;
            fs.waveAt = TICK + 120;
        }
        WINDUPS.remove(v.getUuid());
        for (ServerPlayerEntity sp : w.getPlayers()) {
            if (sp.squaredDistanceTo(v) < 90 * 90) {
                sp.sendMessage(Text.literal("<Axolotl the Invincible> Invincible means invincible. Did you think a bubble only pops once?")
                        .formatted(Formatting.GOLD, Formatting.BOLD, Formatting.ITALIC), false);
            }
        }
        sound(w, pos(v), SoundEvents.ENTITY_ENDER_DRAGON_GROWL, 5.0f, 0.5f);
        particles(w, ParticleTypes.TOTEM_OF_UNDYING, pos(v).add(0, 3, 0), 200, 4.0, 0.6);
        particles(w, ParticleTypes.END_ROD, pos(v).add(0, 3, 0), 120, 5.0, 0.3);
    }

    private static void tidalWave(MobEntity ax, ServerWorld w, Scale sc) {
        double p = sc.p;
        double flat = lerp(60, 160, p), frac = 0.18;
        Vec3d c = pos(ax);
        Set<UUID> hit = new HashSet<>();
        for (ServerPlayerEntity sp : w.getPlayers()) {
            if (sp.squaredDistanceTo(ax) < 70 * 70) bar(sp, "TIDAL WAVE! Jump when it reaches you!", Formatting.AQUA);
        }
        sound(w, c, SoundEvents.ENTITY_AXOLOTL_SPLASH, 4.0f, 0.4f);
        startActive(ax, w, "Tidal Wave", 90, (owner, world, el) -> {
            if (el < 30) {
                ring(world, ParticleTypes.BUBBLE_POP, c.add(0, 0.3, 0), 3 + el * 0.2, 24);
                return;
            }
            double r = (el - 30) * 0.9;
            ring(world, ParticleTypes.SPLASH, c.add(0, 0.4, 0), r, Math.max(24, (int) (r * 5)));
            ring(world, ParticleTypes.BUBBLE, c.add(0, 1.2, 0), r, Math.max(24, (int) (r * 3)));
            for (ServerPlayerEntity sp : world.getPlayers()) {
                if (sp.isSpectator() || !sp.isAlive() || hit.contains(sp.getUuid())) continue;
                double d = Math.hypot(sp.getX() - c.x, sp.getZ() - c.z);
                if (Math.abs(d - r) < 1.6 && sp.isOnGround() && Math.abs(sp.getY() - c.y) < 8) {
                    hit.add(sp.getUuid());
                    hurtP(world, owner, sp, flat, frac, "Tidal Wave");
                    push(sp, new Vec3d(0, 0.6, 0));
                }
            }
        }, () -> { });
    }

    private static MobEntity nearbyFinal(ServerWorld w, ServerPlayerEntity sp, double r) {
        MobEntity best = null;
        double bd = Double.MAX_VALUE;
        for (MobEntity m : w.getEntitiesByClass(MobEntity.class, sp.getBoundingBox().expand(r), e -> e.isAlive() && e.getCommandTags().contains(FINAL_TAG))) {
            double d = m.squaredDistanceTo(sp);
            if (d < bd) {
                bd = d;
                best = m;
            }
        }
        return best;
    }

    private static ActionResult axoAscend(ServerPlayerEntity sp, ServerWorld w, Entity entity, ItemStack star) {
        if (!(entity instanceof MobEntity ax)) return ActionResult.PASS;
        FinalState fs0 = FINALS.get(ax.getUuid());
        if (fs0 == null) {
            restoreFinal(ax, w);
            fs0 = FINALS.get(ax.getUuid());
        }
        if (fs0 == null) return ActionResult.SUCCESS;
        final FinalState fs = fs0;
        MinecraftServer server = w.getServer();
        if (ax.getCommandTags().contains("dp_inv")) {
            sp.sendMessage(Text.literal("It is already Invincible.").formatted(Formatting.GOLD), false);
            return ActionResult.SUCCESS;
        }
        if (fs.awake) {
            sp.sendMessage(Text.literal("It is awake. The star needs the sleeper.").formatted(Formatting.GRAY), false);
            return ActionResult.SUCCESS;
        }
        if (scale(server).day < 100) {
            sp.sendMessage(Text.literal("The star flickers. The stars are not aligned yet (it must be day 100).").formatted(Formatting.GRAY), false);
            return ActionResult.SUCCESS;
        }
        int alive = 0;
        for (UUID bid : new ArrayList<>(BOSSES.keySet())) {
            if (FINALS.containsKey(bid)) continue;
            Entity be = findEntity(server, bid);
            if (be != null && be.isAlive() && be.squaredDistanceTo(ax) < 140 * 140) alive++;
        }
        if (alive > 0) {
            sp.sendMessage(Text.literal("The star trembles. " + alive + " guardian(s) still stand in the castle.").formatted(Formatting.GRAY), false);
            return ActionResult.SUCCESS;
        }
        if (!sp.isCreative()) star.decrement(1);
        ax.addCommandTag("dp_inv");
        ax.removeCommandTag("dp_wind");
        fs.inv = true;
        fs.wind = false;
        fs.varSet = false;
        fs.phase = -1;
        setAttr(ax, EntityAttributes.SCALE, 10);
        setAttr(ax, EntityAttributes.ARMOR, 20);
        ax.setHealth(ax.getMaxHealth());
        ax.setCustomName(Text.literal("Axolotl the Invincible").formatted(Formatting.GOLD, Formatting.BOLD));
        try {
            Scoreboard sb = server.getScoreboard();
            Team t = sb.getTeam("dp_final_inv");
            if (t == null) t = sb.addTeam("dp_final_inv");
            t.setColor(Formatting.GOLD);
            sb.addScoreHolderToTeam(ax.getUuidAsString(), t);
        } catch (Exception ex) {
            LOGGER.warn("Could not recolour the final boss glow", ex);
        }
        goldify(server, ax);
        sound(w, pos(ax), SoundEvents.ENTITY_ENDER_DRAGON_GROWL, 6.0f, 0.4f);
        sound(w, pos(ax), SoundEvents.BLOCK_BEACON_ACTIVATE, 6.0f, 0.5f);
        particles(w, ParticleTypes.TOTEM_OF_UNDYING, pos(ax).add(0, 4, 0), 300, 6.0, 0.8);
        particles(w, ParticleTypes.END_ROD, pos(ax).add(0, 4, 0), 200, 8.0, 0.4);
        DEATH_FX.add(new DeathFx(w, pos(ax), TICK));
        for (ServerPlayerEntity p : server.getPlayerManager().getPlayerList()) {
            p.sendMessage(Text.literal(sp.getName().getString() + " fed a Nether Star to the sleeping Axolotl... it is turning gold. AXOLOTL THE INVINCIBLE has risen.")
                    .formatted(Formatting.GOLD, Formatting.BOLD), false);
        }
        return ActionResult.SUCCESS;
    }

    private record DeathFx(ServerWorld w, Vec3d at, long start) {}

    private static final List<DeathFx> DEATH_FX = new ArrayList<>();

    private static void tickDeathFx(MinecraftServer server) {
        for (DeathFx d : new ArrayList<>(DEATH_FX)) {
            long el = TICK - d.start();
            if (el > 200) {
                DEATH_FX.remove(d);
                continue;
            }
            double rad = Math.max(1.0, 6.0 - el * 0.025);
            for (int i = 0; i < 3; i++) {
                double a = el * 0.35 + i * 2.094;
                Vec3d p = d.at().add(Math.cos(a) * rad, el * 0.25, Math.sin(a) * rad);
                d.w().spawnParticles(ParticleTypes.END_ROD, p.x, p.y, p.z, 2, 0.05, 0.05, 0.05, 0.0);
                d.w().spawnParticles(ParticleTypes.TOTEM_OF_UNDYING, p.x, p.y, p.z, 1, 0.1, 0.1, 0.1, 0.0);
            }
            if (el % 40 == 0) sound(d.w(), d.at(), SoundEvents.UI_TOAST_CHALLENGE_COMPLETE, 4.0f, 1.0f);
            if (el == 120) {
                sound(d.w(), d.at(), SoundEvents.ENTITY_ENDER_DRAGON_DEATH, 3.0f, 1.2f);
                d.w().spawnParticles(ParticleTypes.EXPLOSION_EMITTER, d.at().x, d.at().y + 30, d.at().z, 3, 2.0, 2.0, 2.0, 0.0);
                for (int r = 0; r < 24; r++) {
                    double a = r * Math.PI / 12.0;
                    for (int k = 1; k <= 14; k++) {
                        d.w().spawnParticles(ParticleTypes.END_ROD, d.at().x + Math.cos(a) * k, d.at().y + 30, d.at().z + Math.sin(a) * k, 1, 0, 0, 0, 0.0);
                    }
                }
            }
        }
    }

    private static void invincibleFinale(ServerWorld w, LivingEntity boss, List<ServerPlayerEntity> near, Vec3d at, MinecraftServer server) {
        List<ItemStack> extra = new ArrayList<>();
        ItemStack crown = new ItemStack(Items.GOLDEN_HELMET);
        crown.set(DataComponentTypes.CUSTOM_NAME, plain("Crown of the Invincible", Formatting.GOLD));
        crown.set(DataComponentTypes.ENCHANTMENT_GLINT_OVERRIDE, true);
        extra.add(crown);
        extra.add(new ItemStack(Items.DRAGON_EGG));
        extra.add(new ItemStack(Items.NETHERITE_BLOCK, 4));
        extra.add(new ItemStack(Items.NETHERITE_INGOT, 16));
        extra.add(new ItemStack(Items.DIAMOND_BLOCK, 16));
        extra.add(new ItemStack(Items.EMERALD_BLOCK, 8));
        extra.add(new ItemStack(Items.ENCHANTED_GOLDEN_APPLE, 24));
        extra.add(new ItemStack(Items.TOTEM_OF_UNDYING, 8));
        extra.add(new ItemStack(Items.NETHER_STAR, 6));
        extra.add(new ItemStack(Items.ELYTRA, 2));
        extra.add(new ItemStack(Items.MACE, 2));
        extra.add(new ItemStack(Items.TRIDENT, 2));
        extra.add(new ItemStack(Items.BEACON, 2));
        extra.add(new ItemStack(Items.HEAVY_CORE, 2));
        extra.add(new ItemStack(Items.EXPERIENCE_BOTTLE, 64));
        extra.add(new ItemStack(Items.EXPERIENCE_BOTTLE, 64));
        extra.add(new ItemStack(Items.AXOLOTL_BUCKET, 4));
        extra.add(new ItemStack(Items.TROPICAL_FISH_BUCKET, 16));
        for (Power pw : Power.values()) extra.add(new ItemStack(pw.item, 8));
        ThreadLocalRandom rnd = ThreadLocalRandom.current();
        for (ItemStack it : extra) {
            ItemEntity ie = new ItemEntity(w, at.x, at.y, at.z, it);
            ie.setVelocity(rnd.nextDouble() * 0.5 - 0.25, 0.4 + rnd.nextDouble() * 0.4, rnd.nextDouble() * 0.5 - 0.25);
            w.spawnEntity(ie);
        }
        StringBuilder names = new StringBuilder();
        for (ServerPlayerEntity sp : near) {
            if (names.length() > 0) names.append(", ");
            names.append(sp.getName().getString());
            Power pw = getPower(sp);
            Integer mc = sp.getAttached(MASTERY_ATTACHMENT);
            Integer bd = sp.getAttached(DAYBONUS_ATTACHMENT);
            ItemStack j = new ItemStack(Items.PAPER);
            j.set(DataComponentTypes.CUSTOM_NAME, plain("Journal of " + sp.getName().getString(), Formatting.GOLD));
            j.set(DataComponentTypes.ENCHANTMENT_GLINT_OVERRIDE, true);
            List<Text> lore = new ArrayList<>();
            lore.add(plain((pw == null ? "Powerless" : pw.display + " bearer") + ", day " + scaleFor(sp).day, Formatting.YELLOW));
            lore.add(plain("Mastery " + (mc == null ? 0 : mc) + "   Bonus days " + (bd == null ? 0 : bd) + "   Skill levels bought " + skillsSpent(sp), Formatting.GRAY));
            lore.add(plain("You began with one trigger item and no idea.", Formatting.GRAY));
            lore.add(plain("Every cooldown, every close call, every totem led here.", Formatting.GRAY));
            lore.add(plain("The pond remembers. Thank you for playing.", Formatting.AQUA));
            j.set(DataComponentTypes.LORE, new LoreComponent(lore));
            sp.giveItemStack(j);
            sp.addCommandTag("dp_invslayer");
            addPersonalDay(sp, 5, "slaying the Invincible");
        }
        for (int i = 0; i < 3; i++) {
            MobEntity b = EntityType.AXOLOTL.create(w, SpawnReason.EVENT);
            if (b == null) continue;
            b.setPosition(at.x + i - 1, at.y, at.z);
            b.setBaby(true);
            b.setPersistent();
            b.setCustomName(Text.literal("Little Invincible").formatted(Formatting.GOLD));
            w.spawnEntity(b);
            goldify(server, b);
        }
        DEATH_FX.add(new DeathFx(w, at, TICK));
        for (ServerPlayerEntity sp : server.getPlayerManager().getPlayerList()) {
            sp.sendMessage(Text.literal("AXOLOTL THE INVINCIBLE was slain by " + (names.length() == 0 ? "someone brave" : names) + ". Three tiny golden axolotls remain in the pond, and the sky glitters.")
                    .formatted(Formatting.GOLD, Formatting.BOLD), false);
        }
    }


    // ---------------------------------------------------------- Rewind rework: record, replay, checkpoint
    private static final Map<UUID, Map<UUID, Double>> REC = new HashMap<>();
    private static final Map<UUID, Long> REC_UNTIL = new HashMap<>();
    private static boolean REPLAYING = false;
    private static final Map<UUID, Float> ANCHOR_HP = new HashMap<>();
    private static final Map<UUID, Long> ANCHOR_AT = new HashMap<>();

    private static void noteDealt(LivingEntity o, LivingEntity v, double amt) {
        if (REPLAYING || amt <= 0 || v == o || REC_UNTIL.getOrDefault(o.getUuid(), 0L) <= TICK) return;
        REC.computeIfAbsent(o.getUuid(), k -> new HashMap<>()).merge(v.getUuid(), amt, Double::sum);
    }

    private static int rwSlot(String name) {
        List<Ability> k = KITS.get(Power.REWIND);
        for (int i = 0; i < k.size(); i++) if (k.get(i).name().equals(name)) return i;
        return -1;
    }

    private static void rewindTempo(LivingEntity o, int skipSlot) {
        double ref = Math.min(0.6, 0.06 * skill(o, "tempo"));
        if (ref <= 0) return;
        long[] r = readyArr(o.getUuid());
        for (int i = 0; i < r.length; i++) {
            if (i != skipSlot && r[i] > TICK) r[i] -= (long) ((r[i] - TICK) * ref);
        }
    }

    private static void rwBurst(LivingEntity o, ServerWorld w, Vec3d c, double r, double flat, double frac) {
        for (LivingEntity e : foesAt(o, w, c, r)) {
            hurtP(w, o, e, flat, frac, "Rewind Shockwave");
            if (e.isAlive()) {
                foeFx(o, e, StatusEffects.SLOWNESS, 3, 60, "Rewind Shockwave");
                pushAway(e, c, 0.8);
            }
        }
        ring(w, ParticleTypes.REVERSE_PORTAL, c.add(0, 1, 0), Math.min(r, 14), 50);
        particles(w, ParticleTypes.REVERSE_PORTAL, c.add(0, 1, 0), 40, 0.5, 0.3);
    }

    private static boolean rwRewind2(LivingEntity o, ServerWorld w, Scale s) {
        double p = s.p;
        Snap sn = rewindSnap(o.getUuid(), w);
        if (sn == null) {
            bar(o, "Not enough history yet.", Formatting.RED);
            return false;
        }
        int sw = skill(o, "shockwave");
        double mulSw = 1.0 + 0.2 * sw;
        double r = lerp(6, 14, p) * (1.0 + 0.1 * sw);
        double flat = lerp(16, 120, p) * mulSw, frac = lerp(0.05, 0.16, p) * mulSw;
        rwBurst(o, w, pos(o), r, flat, frac);
        tp(o, sn.pos());
        o.setVelocity(Vec3d.ZERO);
        o.setHealth(Math.min(o.getMaxHealth(), Math.max(o.getHealth(), sn.health())));
        o.heal((float) (o.getMaxHealth() * (0.12 + 0.08 * skill(o, "sanctuary"))));
        o.extinguish();
        clearNegatives(o);
        fx(o, StatusEffects.SLOW_FALLING, 1, ticks(4));
        rwBurst(o, w, sn.pos(), r * 0.8, flat * 0.6, frac * 0.6);
        sound(w, sn.pos(), SoundEvents.ENTITY_ENDERMAN_TELEPORT, 1.0f, 0.5f);
        rewindTempo(o, rwSlot("Rewind"));
        return true;
    }

    private static boolean rwAnchor2(LivingEntity o, ServerWorld w, Scale s) {
        UUID id = o.getUuid();
        Anchor a = ANCHORS.get(id);
        if (a == null || a.world() != w) {
            ANCHORS.put(id, new Anchor(pos(o), w));
            ANCHOR_HP.put(id, o.getHealth());
            ANCHOR_AT.put(id, TICK);
            bar(o, skill(o, "checkpoint") > 0 ? "Anchor planted. It will save you once from a killing blow (45s), or use it again to return." : "Anchor planted. Use it again to return.", Formatting.LIGHT_PURPLE);
            particles(w, ParticleTypes.REVERSE_PORTAL, pos(o).add(0, 1, 0), 30, 0.4, 0.2);
            sound(w, pos(o), SoundEvents.BLOCK_AMETHYST_BLOCK_CHIME, 1.5f, 0.8f);
            return false;
        }
        ANCHORS.remove(id);
        ANCHOR_HP.remove(id);
        ANCHOR_AT.remove(id);
        double p = s.p;
        rwBurst(o, w, pos(o), lerp(5, 10, p), lerp(8, 70, p), lerp(0.02, 0.08, p));
        tp(o, a.pos());
        o.setVelocity(Vec3d.ZERO);
        o.heal((float) (lerp(10, 80, p) + o.getMaxHealth() * (0.1 + 0.08 * skill(o, "sanctuary"))));
        clearNegatives(o);
        fx(o, StatusEffects.SLOW_FALLING, 1, ticks(4));
        particles(w, ParticleTypes.REVERSE_PORTAL, a.pos().add(0, 1, 0), 40, 0.4, 0.2);
        sound(w, a.pos(), SoundEvents.ENTITY_ENDERMAN_TELEPORT, 1.0f, 0.8f);
        rewindTempo(o, rwSlot("Anchor"));
        return true;
    }

    private static boolean checkpointSave(ServerPlayerEntity sp, ServerWorld w) {
        int cp = skill(sp, "checkpoint");
        UUID id = sp.getUuid();
        Anchor a = ANCHORS.get(id);
        if (cp <= 0 || a == null || a.world() != w) return false;
        if (TICK - ANCHOR_AT.getOrDefault(id, 0L) > ticks(45)) return false;
        ANCHORS.remove(id);
        ANCHOR_HP.remove(id);
        ANCHOR_AT.remove(id);
        double p = scaleFor(sp).p;
        Vec3d from = pos(sp);
        tp(sp, a.pos());
        sp.setVelocity(Vec3d.ZERO);
        float hp = (float) Math.min(sp.getMaxHealth(), sp.getMaxHealth() * (0.3 + 0.1 * cp));
        sp.setHealth(hp);
        REVIVE_HEALTH.put(id, hp);
        sp.extinguish();
        clearNegatives(sp);
        fx(sp, StatusEffects.RESISTANCE, 4, ticks(2));
        if (cp >= 3) rwBurst(sp, w, from, lerp(6, 12, p), lerp(20, 100, p), lerp(0.05, 0.12, p));
        particles(w, ParticleTypes.TOTEM_OF_UNDYING, pos(sp).add(0, 1, 0), 60, 0.8, 0.4);
        sound(w, pos(sp), SoundEvents.ITEM_TOTEM_USE, 1.0f, 1.5f);
        bar(sp, "Checkpoint! You are pulled back to your Anchor.", Formatting.LIGHT_PURPLE);
        return true;
    }

    private static boolean rwReplay(LivingEntity o, ServerWorld w, Scale s) {
        UUID id = o.getUuid();
        double p = s.p;
        if (REC_UNTIL.getOrDefault(id, 0L) > TICK) {
            cancelActives(id, "Replay"); // runs the end handler: replays right now
            return false;
        }
        int dur = ticks(lerp(6, 9, p));
        int dl = dur + (int) (dur * 0.1 * skill(o, "duration"));
        REC.put(id, new HashMap<>());
        REC_UNTIL.put(id, TICK + dl + 2);
        sound(w, pos(o), SoundEvents.BLOCK_BEACON_ACTIVATE, 1.0f, 0.5f);
        bar(o, "Recording! Deal as much damage as you can. Cast again to replay early.", Formatting.LIGHT_PURPLE);
        startActive(o, w, "Replay", dur, (owner, world, el) -> {
            if (el % 6 == 0) particles(world, ParticleTypes.REVERSE_PORTAL, pos(owner).add(0, 1, 0), 10, 0.5, 0.1);
        }, () -> {
            REC_UNTIL.remove(id);
            Map<UUID, Double> rec = REC.remove(id);
            if (rec == null || rec.isEmpty()) {
                bar(o, "Nothing was recorded.", Formatting.GRAY);
                return;
            }
            int rp = skill(o, "replay");
            double mult = 1.0 + 0.15 * rp;
            Map<UUID, Double> second = new HashMap<>();
            double total = 0;
            REPLAYING = true;
            try {
                for (Map.Entry<UUID, Double> en : rec.entrySet()) {
                    Entity x = findEntity(w.getServer(), en.getKey());
                    if (!(x instanceof LivingEntity e) || !e.isAlive()) continue;
                    double cap = 0.45 * effMax(e) + lerp(60, 320, p);
                    double dmg = Math.min(en.getValue() * mult, cap);
                    HIT_OWNER.put(e.getUuid(), id);
                    HIT_TICK.put(e.getUuid(), TICK);
                    alert(e, o, "Replay");
                    trueDamage(w, e, (float) dmg);
                    total += dmg;
                    second.put(e.getUuid(), dmg * 0.5);
                    ring(w, ParticleTypes.REVERSE_PORTAL, mid(e), 2.5, 20);
                    particles(w, ParticleTypes.ENCHANT, mid(e), 25, 0.5, 0.3);
                }
            } finally {
                REPLAYING = false;
            }
            sound(w, pos(o), SoundEvents.ENTITY_WARDEN_SONIC_BOOM, 1.0f, 1.6f);
            bar(o, "Replayed " + Math.round(total) + " damage!", Formatting.GOLD);
            if (rp >= 3) {
                startActive(o, w, "Replay Echo", 16, (ow, wd, el) -> { }, () -> {
                    REPLAYING = true;
                    try {
                        for (Map.Entry<UUID, Double> en : second.entrySet()) {
                            Entity x = findEntity(w.getServer(), en.getKey());
                            if (!(x instanceof LivingEntity e) || !e.isAlive()) continue;
                            HIT_OWNER.put(e.getUuid(), id);
                            HIT_TICK.put(e.getUuid(), TICK);
                            trueDamage(w, e, en.getValue().floatValue());
                            particles(w, ParticleTypes.REVERSE_PORTAL, mid(e), 15, 0.4, 0.2);
                        }
                    } finally {
                        REPLAYING = false;
                    }
                });
            }
        });
        return true;
    }

    private static boolean rwLoop2(LivingEntity o, ServerWorld w, Scale s) {
        double p = s.p;
        UUID id = o.getUuid();
        int dur = ticks(lerp(5, 9, p));
        double r = lerp(10, 20, p);
        double mult = lerp(2.0, 4.0, p) * (1 + 0.15 * skill(o, "loopback"));
        double minDmg = lerp(14, 100, p);
        LOOP_STORED.put(id, 0f);
        fx(o, StatusEffects.RESISTANCE, 3, dur);
        sound(w, pos(o), SoundEvents.BLOCK_BEACON_ACTIVATE, 1.0f, 0.4f);
        startActive(o, w, "Time Loop", dur, (owner, world, el) -> {
            if (el % 6 == 0) particles(world, ParticleTypes.REVERSE_PORTAL, pos(owner).add(0, 1, 0), 15, 0.6, 0.2);
        }, () -> {
            Float stored = LOOP_STORED.remove(id);
            float st = stored == null ? 0f : stored;
            double total = Math.max(minDmg, st * mult);
            for (LivingEntity e : foesAt(o, w, pos(o), r)) {
                hurt(w, o, e, total, "Time Loop");
                if (e.isAlive()) pushAway(e, pos(o), 1.0);
            }
            o.heal((float) Math.min(o.getMaxHealth() * (0.35 + 0.04 * skill(o, "loopback")), st * 0.5 * (1 + 0.08 * skill(o, "loopback"))));
            ring(w, ParticleTypes.REVERSE_PORTAL, pos(o).add(0, 1, 0), Math.min(r, 12), 60);
            sound(w, pos(o), SoundEvents.ENTITY_GENERIC_EXPLODE.value(), 1.0f, 1.4f);
        });
        return true;
    }

    private static boolean rwOverclock2(LivingEntity o, ServerWorld w, Scale s) {
        long[] r = readyArr(o.getUuid());
        int me = rwSlot("Overclock");
        for (int i = 0; i < r.length; i++) if (i != me) r[i] = 0;
        int dur = ticks(8);
        fx(o, StatusEffects.HASTE, 5, dur);
        fx(o, StatusEffects.SPEED, 3, dur);
        fx(o, StatusEffects.STRENGTH, 3, dur);
        o.heal((float) lerp(20, 100, s.p));
        particles(w, ParticleTypes.END_ROD, pos(o).add(0, 1, 0), 50, 0.6, 0.1);
        sound(w, pos(o), SoundEvents.BLOCK_BEACON_POWER_SELECT, 1.2f, 1.5f);
        bar(o, "Cooldowns refreshed!", Formatting.LIGHT_PURPLE);
        return true;
    }

    private static boolean rwParadox2(LivingEntity o, ServerWorld w, Scale s) {
        double radius = 45;
        int dur = ticks(2);
        fx(o, StatusEffects.RESISTANCE, 5, dur + ticks(2));
        sound(w, pos(o), SoundEvents.ENTITY_WARDEN_EMERGE, 1.5f, 0.5f);
        startActive(o, w, "Paradox", dur, (owner, world, el) -> {
            double rr = radius * ((double) el / dur);
            ring(world, ParticleTypes.REVERSE_PORTAL, pos(owner).add(0, 1, 0), Math.max(1.0, rr * 0.5), 60);
            if (el == dur - 1) {
                for (LivingEntity e : foes(owner, world, radius)) {
                    if (purge(world, owner, e, 60, "Paradox")) continue;
                    hurtP(world, owner, e, 90, 0.55, "Paradox");
                    if (e.isAlive()) foeFx(owner, e, StatusEffects.SLOWNESS, 4, 60, "Paradox");
                }
                owner.heal(owner.getMaxHealth());
                clearNegatives(owner);
                long[] cds = readyArr(owner.getUuid());
                int me = rwSlot("Paradox");
                for (int i = 0; i < cds.length; i++) if (i != me) cds[i] = 0;
                particles(world, ParticleTypes.TOTEM_OF_UNDYING, pos(owner).add(0, 1, 0), 80, 1.0, 0.5);
                sound(world, pos(owner), SoundEvents.ITEM_TOTEM_USE, 1.5f, 0.6f);
            }
        }, () -> { });
        return true;
    }

    // ---------------------------------------------------------- Domain: Executioner's Cage
    private static boolean dmCage(LivingEntity o, ServerWorld w, Scale s) {
        double p = s.p;
        LivingEntity t = lookTarget(o, w, lerp(25, 45, p));
        if (t == null) {
            bar(o, "No target in range.", Formatting.RED);
            return false;
        }
        double r = lerp(5, 7.5, p);
        int dur = ticks(lerp(3.5, 5.5, p));
        double sharp = 1.0 + 0.15 * skill(o, "sharpen");
        double flat = lerp(10, 60, p) * sharp, frac = lerp(0.008, 0.02, p) * sharp;
        Vec3d c = pos(t);
        Set<UUID> locked = new HashSet<>();
        for (LivingEntity e : foesAt(o, w, c, r)) {
            locked.add(e.getUuid());
            alert(e, o, "Executioner's Cage");
        }
        sound(w, c, SoundEvents.ENTITY_WARDEN_EMERGE, 1.5f, 0.7f);
        startActive(o, w, "Executioner's Cage", dur, (owner, world, el) -> {
            if (el % 3 == 0) {
                for (int k = -1; k <= 1; k++) {
                    double h = k * r * 0.5;
                    double rr = Math.sqrt(Math.max(0.1, r * r - h * h));
                    ring(world, ParticleTypes.CRIT, c.add(0, 1.5 + h * 0.6, 0), rr, 24);
                }
            }
            if (el % 2 == 0) {
                for (UUID lid : locked) {
                    Entity x = world.getEntity(lid);
                    if (x == null || !x.isAlive()) continue;
                    if (x.squaredDistanceTo(c) > r * r) {
                        Vec3d back = c.subtract(pos(x));
                        if (back.lengthSquared() > 1.0E-4) push(x, back.normalize().multiply(1.1));
                    }
                }
            }
            if (el % 4 == 0) {
                for (LivingEntity e : foesAt(owner, world, c, r)) {
                    double wantC = flat + frac * effMax(e) * (isTough(e) ? 0.3 : 1.0);
                    if (wantC > 0.5) chip(world, owner, e, wantC, "Executioner's Cage");
                    fx(e, StatusEffects.SLOWNESS, 3, 25);
                    world.spawnParticles(ParticleTypes.SWEEP_ATTACK, e.getX(), e.getY() + 1, e.getZ(), 1, 0.3, 0.3, 0.3, 0.0);
                }
                sound(world, c, SoundEvents.ENTITY_PLAYER_ATTACK_SWEEP, 0.8f, 0.6f);
            }
        }, () -> {
            if (!o.isAlive()) return;
            for (LivingEntity e : foesAt(o, w, c, r + 1.0)) {
                if (purge(w, o, e, 60, "Executioner's Cage")) continue;
                if (isTough(e)) {
                    hurt(w, o, e, lerp(40, 200, p) * sharp + 0.07 * effMax(e), "Executioner's Cage");
                } else {
                    hurtP(w, o, e, lerp(40, 200, p) * sharp, 0.14, "Executioner's Cage");
                }
            }
            w.spawnParticles(ParticleTypes.SONIC_BOOM, c.x, c.y + 1.2, c.z, 1, 0, 0, 0, 0);
            ring(w, ParticleTypes.SWEEP_ATTACK, c.add(0, 1.2, 0), r, 30);
            sound(w, c, SoundEvents.ENTITY_WARDEN_SONIC_BOOM, 1.5f, 0.8f);
        });
        return true;
    }

    // ---------------------------------------------------------- Gravity: Gravity Wave
    private static boolean gvWave(LivingEntity o, ServerWorld w, Scale s) {
        double p = s.p;
        int blue = skill(o, "blue");
        double range = lerp(14, 28, p) * (1.0 + 0.08 * skill(o, "reach"));
        double cone = Math.cos(Math.toRadians(55));
        double flat = lerp(12, 80, p) * (1.0 + 0.2 * blue), frac = lerp(0.03, 0.09, p) * (1.0 + 0.2 * blue);
        Vec3d look = o.getRotationVec(1.0F);
        Vec3d fl = new Vec3d(look.x, 0, look.z);
        fl = fl.lengthSquared() < 1.0E-4 ? new Vec3d(0, 0, 1) : fl.normalize();
        final Vec3d flatLook = fl;
        Vec3d from = pos(o);
        List<LivingEntity> hit = new ArrayList<>();
        for (LivingEntity e : foesAt(o, w, from, range)) {
            Vec3d d = pos(e).subtract(from);
            Vec3d dh = new Vec3d(d.x, 0, d.z);
            if (dh.lengthSquared() < 1.0E-4 || dh.normalize().dotProduct(flatLook) < cone) continue;
            hit.add(e);
            WEIGHED.put(e.getUuid(), TICK + 80);
            alert(e, o, "Gravity Wave");
            launch(e, flatLook.multiply(1.9).add(0, 0.75, 0));
        }
        if (hit.isEmpty()) {
            bar(o, "No enemies in front of you.", Formatting.RED);
            return false;
        }
        for (int i = -2; i <= 2; i++) {
            Vec3d dir = flatLook.rotateY((float) Math.toRadians(i * 25));
            line(w, ParticleTypes.REVERSE_PORTAL, from.add(0, 1, 0), from.add(0, 1, 0).add(dir.multiply(Math.min(range, 16))), 1.0);
        }
        sound(w, from, SoundEvents.ENTITY_GENERIC_EXPLODE.value(), 1.0f, 0.6f);
        sound(w, from, SoundEvents.ENTITY_EVOKER_CAST_SPELL, 1.2f, 0.5f);
        Set<Long> pairs = new HashSet<>();
        Set<UUID> wall = new HashSet<>();
        Set<UUID> landed = new HashSet<>();
        startActive(o, w, "Gravity Wave", 36, (owner, world, el) -> {
            for (LivingEntity e : hit) {
                if (!e.isAlive()) continue;
                particles(world, ParticleTypes.REVERSE_PORTAL, mid(e), 4, 0.3, 0.05);
                if (e.getVelocity().lengthSquared() > 0.25) {
                    for (LivingEntity x : foesAt(owner, world, mid(e), 2.2)) {
                        if (x == e) continue;
                        long key = e.getUuid().getLeastSignificantBits() * 31L + x.getUuid().getLeastSignificantBits();
                        long rev = x.getUuid().getLeastSignificantBits() * 31L + e.getUuid().getLeastSignificantBits();
                        if (pairs.contains(rev) || !pairs.add(key)) continue;
                        hurtP(world, owner, e, flat * 0.7, frac * 0.7, "Gravity Wave");
                        hurtP(world, owner, x, flat * 0.7, frac * 0.7, "Gravity Wave");
                        push(x, e.getVelocity().multiply(0.8).add(0, 0.3, 0));
                        world.spawnParticles(ParticleTypes.EXPLOSION, mid(e).x, mid(e).y, mid(e).z, 1, 0.2, 0.2, 0.2, 0.0);
                        sound(world, mid(e), SoundEvents.ENTITY_PLAYER_ATTACK_KNOCKBACK, 1.0f, 0.6f);
                    }
                }
                if (el >= 3 && e.horizontalCollision && wall.add(e.getUuid())) {
                    hurtP(world, owner, e, flat * 0.8, frac * 0.8, "Gravity Wave");
                    world.spawnParticles(ParticleTypes.EXPLOSION, mid(e).x, mid(e).y, mid(e).z, 1, 0.2, 0.2, 0.2, 0.0);
                }
                if (el >= 6 && e.isOnGround() && landed.add(e.getUuid())) {
                    hurtP(world, owner, e, flat, frac, "Gravity Wave");
                    ring(world, ParticleTypes.EXPLOSION, pos(e).add(0, 0.3, 0), 2.5, 12);
                    sound(world, pos(e), SoundEvents.ENTITY_GENERIC_EXPLODE.value(), 0.8f, 0.9f);
                }
            }
        }, () -> { });
        return true;
    }

    // ---------------------------------------------------------- reworked abilities
    private static boolean gvHurl(LivingEntity o, ServerWorld w, Scale s) {
        double p = s.p;
        LivingEntity t = lookTarget(o, w, lerp(20, 45, p));
        if (t == null) {
            bar(o, "No target in range.", Formatting.RED);
            return false;
        }
        int blue = skill(o, "blue");
        double flat = lerp(14, 90, p) * (1.0 + 0.2 * blue);
        double frac = lerp(0.03, 0.10, p) * (1.0 + 0.2 * blue);
        double hitR = lerp(2.5, 4.0, p);
        alert(t, o, "Gravity Hurl");
        sound(w, pos(t), SoundEvents.ENTITY_EVOKER_CAST_SPELL, 1.2f, 0.5f);
        if (t.getCommandTags().contains(FINAL_TAG)) {
            hurtP(w, o, t, flat * 1.5, frac * 1.5, "Gravity Hurl");
            ring(w, ParticleTypes.EXPLOSION, pos(t).add(0, 1, 0), 4, 20);
            return true;
        }
        Set<UUID> struck = new HashSet<>();
        struck.add(t.getUuid());
        boolean[] done = {false};
        Runnable impact = () -> {
            if (done[0]) return;
            done[0] = true;
            if (!t.isAlive()) return;
            Vec3d c = pos(t);
            WEIGHED.put(t.getUuid(), TICK + 80);
            hurtP(w, o, t, flat * 1.3 * wmul(t), frac * 1.3 * wmul(t), "Gravity Hurl");
            for (LivingEntity e : foesAt(o, w, c, hitR + 1.0)) {
                if (e == t) continue;
                hurtP(w, o, e, flat * 0.5, frac * 0.5, "Gravity Hurl");
                pushAway(e, c, 1.2);
            }
            ring(w, ParticleTypes.EXPLOSION, c.add(0, 0.3, 0), hitR, 24);
            sound(w, c, SoundEvents.ENTITY_GENERIC_EXPLODE.value(), 1.2f, 0.7f);
        };
        startActive(o, w, "Gravity Hurl", 40, (owner, world, el) -> {
            if (done[0] || !t.isAlive()) return;
            if (el < 8) {
                Vec3d hold = owner.getEyePos().add(owner.getRotationVec(1.0F).multiply(3.0)).subtract(0, 0.8, 0);
                launch(t, hold.subtract(mid(t)).multiply(0.5));
                particles(world, ParticleTypes.REVERSE_PORTAL, mid(t), 8, 0.4, 0.1);
            } else if (el == 8) {
                launch(t, owner.getRotationVec(1.0F).multiply(2.4).add(0, 0.15, 0));
                sound(world, pos(t), SoundEvents.ENTITY_PLAYER_ATTACK_KNOCKBACK, 1.4f, 0.5f);
            } else {
                particles(world, ParticleTypes.PORTAL, mid(t), 6, 0.3, 0.1);
                for (LivingEntity e : foesAt(owner, world, mid(t), hitR)) {
                    if (e == t || !struck.add(e.getUuid())) continue;
                    WEIGHED.put(e.getUuid(), TICK + 80);
                    hurtP(world, owner, e, flat * wmul(e), frac * wmul(e), "Gravity Hurl");
                    push(e, t.getVelocity().multiply(0.7).add(0, 0.3, 0));
                    particles(world, ParticleTypes.EXPLOSION, mid(e), 1, 0.2, 0.0);
                }
                if (el > 12 && (t.isOnGround() || t.horizontalCollision)) impact.run();
            }
        }, impact);
        return true;
    }

    private static boolean gvOrbit(LivingEntity o, ServerWorld w, Scale s) {
        double p = s.p;
        int n = lerpI(3, 6, p);
        double radius = lerp(3.5, 5.5, p);
        double flat = lerp(8, 55, p), frac = lerp(0.015, 0.05, p);
        int dur = ticks(lerp(7, 12, p));
        Map<UUID, Long> lastHit = new HashMap<>();
        sound(w, pos(o), SoundEvents.BLOCK_BEACON_ACTIVATE, 1.2f, 1.6f);
        startActive(o, w, "Orbit", dur, (owner, world, el) -> {
            double base = el * 0.28;
            for (int i = 0; i < n; i++) {
                double a = base + i * 2.0 * Math.PI / n;
                Vec3d c = pos(owner).add(Math.cos(a) * radius, 1.0 + 0.4 * Math.sin(a * 2 + i), Math.sin(a) * radius);
                particles(world, ParticleTypes.PORTAL, c, 6, 0.15, 0.05);
                particles(world, ParticleTypes.SQUID_INK, c, 2, 0.1, 0.0);
                for (Entity x : world.getOtherEntities(owner, Box.of(c, 3.4, 3.4, 3.4),
                        pr -> pr instanceof ProjectileEntity pe && pe.getOwner() != owner && !(pe.getOwner() != null && isAlly(owner, pe.getOwner())))) {
                    x.discard();
                    particles(world, ParticleTypes.CRIT, c, 6, 0.3, 0.2);
                }
                for (LivingEntity e : foesAt(owner, world, c, 1.8)) {
                    Long last = lastHit.get(e.getUuid());
                    if (last != null && TICK - last < 12) continue;
                    lastHit.put(e.getUuid(), TICK);
                    WEIGHED.put(e.getUuid(), TICK + 80);
                    hurtP(world, owner, e, flat * wmul(e), frac * wmul(e), "Orbit");
                    if (e.isAlive()) pushAway(e, pos(owner), 1.3);
                    particles(world, ParticleTypes.EXPLOSION, mid(e), 1, 0.2, 0.0);
                }
            }
        }, () -> sound(w, pos(o), SoundEvents.BLOCK_BEACON_DEACTIVATE, 1.0f, 1.2f));
        return true;
    }

    private static boolean gvNeutron(LivingEntity o, ServerWorld w, Scale s) {
        double p = s.p;
        int dur = ticks(12);
        double flat = lerp(40, 160, p), frac = lerp(0.08, 0.2, p);
        double[] st = {o.getY(), 0};
        fx(o, StatusEffects.RESISTANCE, 3, dur);
        fx(o, StatusEffects.JUMP_BOOST, 5, dur);
        sound(w, pos(o), SoundEvents.ENTITY_WARDEN_EMERGE, 1.5f, 0.5f);
        startActive(o, w, "Neutron Form", dur, (owner, world, el) -> {
            particles(world, ParticleTypes.SQUID_INK, pos(owner).add(0, 1, 0), 3, 0.5, 0.02);
            if (!owner.isOnGround()) {
                st[0] = Math.max(st[0], owner.getY());
                st[1] = 1;
                if (owner.isSneaking()) {
                    Vec3d v = owner.getVelocity();
                    launch(owner, new Vec3d(v.x * 0.9, Math.max(-3.0, Math.min(v.y, -0.4) - 0.5), v.z * 0.9));
                    particles(world, ParticleTypes.REVERSE_PORTAL, pos(owner).add(0, 1, 0), 6, 0.3, 0.1);
                }
            } else {
                if (st[1] == 1) {
                    double drop = st[0] - owner.getY();
                    if (drop > 2.5) {
                        double k = Math.min(2.0, drop / 6.0);
                        double r = lerp(5, 9, p) * (0.7 + 0.3 * k);
                        Vec3d c = pos(owner);
                        for (LivingEntity e : foesAt(owner, world, c, r)) {
                            if (drop >= 8.0 && purge(world, owner, e, 70, "Neutron Slam")) continue;
                            hurtP(world, owner, e, flat * k * wmul(e), frac * k * wmul(e), "Neutron Slam");
                            if (e.isAlive()) pushAway(e, c, 1.0 + k * 0.5);
                        }
                        ring(world, ParticleTypes.EXPLOSION, c.add(0, 0.3, 0), Math.min(r, 10), 28);
                        ring(world, ParticleTypes.REVERSE_PORTAL, c.add(0, 0.5, 0), Math.min(r, 10) * 0.6, 24);
                        sound(world, c, SoundEvents.ENTITY_GENERIC_EXPLODE.value(), 1.6f, 0.5f);
                    }
                    st[1] = 0;
                }
                st[0] = owner.getY();
            }
        }, () -> { });
        return true;
    }

    private static boolean fbMines(LivingEntity o, ServerWorld w, Scale s) {
        double p = s.p;
        int n = lerpI(5, 9, p);
        double spread = lerp(8, 18, p);
        double br = lerp(3.0, 5.5, p);
        double flat = lerp(24, 130, p), frac = lerp(0.03, 0.09, p);
        int dur = ticks(lerp(14, 22, p));
        Vec3d c = lookPoint(o, w, 40);
        List<Vec3d> mines = new ArrayList<>();
        ThreadLocalRandom rnd = ThreadLocalRandom.current();
        for (int i = 0; i < n; i++) {
            double a = rnd.nextDouble() * Math.PI * 2;
            double d = Math.sqrt(rnd.nextDouble()) * spread;
            mines.add(new Vec3d(c.x + Math.cos(a) * d, c.y + 0.2, c.z + Math.sin(a) * d));
        }
        sound(w, pos(o), SoundEvents.ENTITY_BLAZE_SHOOT, 1.2f, 0.7f);
        startActive(o, w, "Ember Mines", dur, (owner, world, el) -> {
            if (el % 10 == 0) {
                for (Vec3d m : mines) particles(world, ParticleTypes.SMALL_FLAME, m.add(0, 0.2, 0), 3, 0.15, 0.01);
            }
            List<Vec3d> blow = new ArrayList<>();
            for (Vec3d m : new ArrayList<>(mines)) {
                if (!foesAt(owner, world, m, 2.4).isEmpty()) {
                    blow.add(m);
                    mines.remove(m);
                }
            }
            for (int i = 0; i < blow.size(); i++) {
                Vec3d m = blow.get(i);
                for (LivingEntity e : foesAt(owner, world, m, br)) {
                    hurtP(world, owner, e, flat, frac, "Ember Mine");
                    if (e.isAlive()) e.setOnFireFor(5);
                }
                ring(world, ParticleTypes.EXPLOSION, m.add(0, 0.3, 0), br * 0.8, 16);
                particles(world, ParticleTypes.FLAME, m.add(0, 0.5, 0), 30, br * 0.4, 0.1);
                sound(world, m, SoundEvents.ENTITY_GENERIC_EXPLODE.value(), 1.0f, 1.0f);
                for (Vec3d m2 : new ArrayList<>(mines)) {
                    if (m2.distanceTo(m) < br * 1.1) {
                        blow.add(m2);
                        mines.remove(m2);
                    }
                }
            }
        }, () -> {
            for (Vec3d m : mines) particles(w, ParticleTypes.SMOKE, m.add(0, 0.3, 0), 6, 0.2, 0.02);
        });
        return true;
    }

    private static boolean blRiftWall(LivingEntity o, ServerWorld w, Scale s) {
        double p = s.p;
        double len = lerp(16, 34, p);
        double flat = lerp(8, 60, p), frac = lerp(0.015, 0.045, p);
        int dur = ticks(lerp(5, 8, p));
        Vec3d fwd = o.getRotationVec(1.0F);
        Vec3d dirH = new Vec3d(fwd.x, 0, fwd.z);
        dirH = dirH.lengthSquared() < 1.0E-4 ? new Vec3d(0, 0, 1) : dirH.normalize();
        Vec3d base = pos(o).add(dirH.multiply(4.0));
        Vec3d side = new Vec3d(-dirH.z, 0, dirH.x);
        final Vec3d a = base.add(side.multiply(-len / 2.0));
        final Vec3d b = base.add(side.multiply(len / 2.0));
        sound(w, base, SoundEvents.ENTITY_PLAYER_ATTACK_SWEEP, 1.5f, 0.5f);
        startActive(o, w, "Rift Wall", dur, (owner, world, el) -> {
            if (el % 2 == 0) {
                line(world, ParticleTypes.END_ROD, a.add(0, 1.0, 0), b.add(0, 1.0, 0), 1.0);
                line(world, ParticleTypes.REVERSE_PORTAL, a.add(0, 2.5, 0), b.add(0, 2.5, 0), 1.5);
            }
            for (Entity x : world.getOtherEntities(owner, new Box(a, b).expand(2.0, 4.0, 2.0), pr -> pr instanceof ProjectileEntity pe && pe.getOwner() != owner && !(pe.getOwner() != null && isAlly(owner, pe.getOwner())))) {
                if (distToSegment(new Vec3d(x.getX(), a.y, x.getZ()), a, b) < 1.5) {
                    particles(world, ParticleTypes.CRIT, pos(x), 6, 0.2, 0.2);
                    x.discard();
                }
            }
            if (el % 6 == 0) {
                for (LivingEntity e : world.getEntitiesByClass(LivingEntity.class, new Box(a, b).expand(2.0, 4.0, 2.0), x -> validFoe(owner, x))) {
                    Vec3d m = mid(e);
                    if (distToSegment(new Vec3d(m.x, a.y, m.z), a, b) <= 1.6) {
                        chipP(world, owner, e, flat, frac, "Rift Wall");
                        foeFx(owner, e, StatusEffects.SLOWNESS, 2, 20, "Rift Wall");
                        world.spawnParticles(ParticleTypes.SWEEP_ATTACK, e.getX(), e.getY() + 1, e.getZ(), 1, 0, 0, 0, 0);
                    }
                }
            }
        }, () -> { });
        return true;
    }

    // ---------------------------------------------------------- rank names
    private record Rename(String base, String node, int lvl, String name) {}

    private static final List<Rename> RENAMES = List.of(
            new Rename("Fireball", "nuke", 3, "Cataclysm Fireball"),
            new Rename("Flame Burst", "barrage", 3, "Inferno Burst"),
            new Rename("Fire Tornado", "tornado", 3, "Firestorm Cyclone"),
            new Rename("Ember Mines", "cinder", 3, "Cinder Minefield"),
            new Rename("Summon Johnny", "pack", 3, "Summon the Pack"),
            new Rename("Sharpshooter", "sniper", 3, "Deadeye"),
            new Rename("Legion", "command", 4, "Grand Legion"),
            new Rename("Time Stop", "unbroken", 3, "Absolute Stop"),
            new Rename("Stasis", "hold", 3, "Deep Stasis"),
            new Rename("Snapback", "snap", 3, "Temporal Snap"),
            new Rename("Domain Expansion", "shrine", 3, "Malevolent Domain"),
            new Rename("Dismantle", "fan", 4, "Thousand Cuts"),
            new Rename("Rewind", "tempo", 4, "Chrono Rewind"),
            new Rename("Anchor", "checkpoint", 3, "Checkpoint"),
            new Rename("Replay", "replay", 4, "Perfect Replay"),
            new Rename("Temporal Haven", "haven", 3, "Eternal Haven"),
            new Rename("Undo", "interrupt", 3, "Unmake"),
            new Rename("Time Loop", "loopback", 3, "Paradox Loop"),
            new Rename("Blink", "charges", 3, "Chain Blink"),
            new Rename("Gravity Wave", "blue", 3, "Graviton Wave"),
            new Rename("Repulse", "red", 3, "Repulsor Blast"),
            new Rename("Gravity Slam", "slam", 3, "Planet Slam"),
            new Rename("Leech", "plague", 3, "Plague Drain"),
            new Rename("Mark", "spread", 3, "Hunter's Brand"),
            new Rename("Seeking Volley", "sniper", 3, "Deadeye Volley"),
            new Rename("Execution", "exposure", 4, "Reaper's Execution"),
            new Rename("Surge", "tempest", 3, "Storm Surge"),
            new Rename("Chain Lightning", "conductor", 3, "Conductor Chain"),
            new Rename("Thunder Dash", "momentum", 4, "Lightning Rush"),
            new Rename("Gravity Anchor", "step", 4, "Singularity Tether"),
            new Rename("Gravity Repel", "step", 4, "Levitation Field"),
            new Rename("Gravity Grip", "red", 4, "Singularity Grip"),
            new Rename("Bat Form", "nightform", 4, "Vampire Lord"),
            new Rename("Phoenix Wings", "wings", 4, "Phoenix Ascendant"),
            new Rename("Hunter's Pounce", "pounce", 4, "Apex Pounce"));

    /** The name an ability shows once its skills are high enough (display only). */
    private static String dispName(LivingEntity o, Ability a) {
        String n = a.name();
        for (Rename r : RENAMES) {
            if (r.base().equals(a.name()) && skill(o, r.node()) >= r.lvl()) n = r.name();
        }
        return n;
    }

    // ---------------------------------------------------------- rewind: haven and undo
    private static boolean rwHaven(LivingEntity o, ServerWorld w, Scale s) {
        double p = s.p;
        int hv = skill(o, "haven");
        double r = lerp(6, 11, p) * (1 + 0.1 * hv);
        int dur = ticks(lerp(5, 8, p));
        double heal = lerp(0.03, 0.06, p) * (1 + 0.08 * hv);
        Vec3d c = pos(o);
        UUID id = o.getUuid();
        sound(w, c, SoundEvents.BLOCK_BEACON_ACTIVATE, 1.0f, 1.7f);
        startActive(o, w, "Temporal Haven", dur, (owner, world, el) -> {
            if (el % 4 == 0) {
                ring(world, ParticleTypes.REVERSE_PORTAL, c.add(0, 0.2, 0), r, 36);
                ring(world, ParticleTypes.END_ROD, c.add(0, 1.6, 0), r, 14);
            }
            for (Entity x : world.getOtherEntities(owner, new Box(c.add(-r, -3, -r), c.add(r, r, r)),
                    pr -> pr instanceof ProjectileEntity pe && pe.getOwner() != owner
                            && !(pe.getOwner() != null && isAlly(owner, pe.getOwner())))) {
                if (mid(x).squaredDistanceTo(c) <= r * r) {
                    particles(world, ParticleTypes.END_ROD, mid(x), 6, 0.2, 0.05);
                    x.discard();
                }
            }
            if (el % 10 == 0) {
                for (LivingEntity e : foesAt(owner, world, c, r)) {
                    fx(e, StatusEffects.SLOWNESS, lerpI(1, 3, p), 30);
                }
                if (owner.squaredDistanceTo(c.x, c.y, c.z) <= r * r) fx(owner, StatusEffects.RESISTANCE, 2, 30);
            }
            if (el % 20 == 0) {
                List<LivingEntity> friends = new ArrayList<>();
                friends.add(owner);
                friends.addAll(alliesOf(world.getServer(), id));
                for (LivingEntity f : friends) {
                    if (!f.isAlive() || f.squaredDistanceTo(c.x, c.y, c.z) > r * r) continue;
                    f.heal((float) (f.getMaxHealth() * heal));
                    if (hv >= 3) clearNegatives(f);
                    particles(world, ParticleTypes.HEART, mid(f), 3, 0.4, 0.02);
                }
            }
        }, () -> sound(w, c, SoundEvents.BLOCK_BEACON_DEACTIVATE, 1.0f, 1.7f));
        return true;
    }

    private static boolean rwUndo(LivingEntity o, ServerWorld w, Scale s) {
        double p = s.p;
        LivingEntity t = lookTarget(o, w, lerp(24, 40, p));
        if (t == null) {
            bar(o, "Look at an enemy to undo.", Formatting.RED);
            return false;
        }
        int it = skill(o, "interrupt");
        double dmg = lerp(20, 140, p) * (1 + 0.15 * it);
        double frac = lerp(0.04, 0.10, p);
        UUID tid = t.getUuid();
        boolean undone = WINDUPS.containsKey(tid);
        if (undone) {
            WINDUPS.remove(tid);
            BOSS_GAP.put(tid, TICK + 50 + (it >= 3 ? 30 : 0));
            FinalState fs = FINALS.get(tid);
            if (fs != null) fs.gapAt = TICK + 50 + (it >= 3 ? 30 : 0);
            dmg *= 2;
            frac *= 2;
            bar(o, "UNDONE! The attack never happened.", Formatting.GOLD);
            sound(w, pos(t), SoundEvents.BLOCK_GLASS_BREAK, 1.5f, 0.6f);
        }
        hurt(w, o, t, dmg + t.getMaxHealth() * frac, "Undo");
        if (t.isAlive()) {
            fx(t, StatusEffects.SLOWNESS, undone ? 4 : 2, undone ? 80 + 20 * it : 50);
            if (!undone) pushAway(t, pos(o), 1.1);
        }
        line(w, ParticleTypes.REVERSE_PORTAL, pos(o).add(0, 1.2, 0), mid(t), 0.6);
        particles(w, ParticleTypes.END_ROD, mid(t), 25, 0.5, 0.15);
        sound(w, pos(o), SoundEvents.BLOCK_AMETHYST_BLOCK_RESONATE, 1.5f, 0.5f);
        return true;
    }

    // ---------------------------------------------------------- mobility: skill-gated abilities
    private static final Map<String, String> SKILL_GATED = Map.ofEntries(Map.entry("Bat Form", "nightform"), Map.entry("Phoenix Wings", "wings"),
            Map.entry("Hunter's Pounce", "pounce"), Map.entry("Cinder Brand", "brand"), Map.entry("Ravager Charge", "ram"),
            Map.entry("Encore", "encore"), Map.entry("Black Flash", "flash"), Map.entry("Foresight", "foresight"),
            Map.entry("Rift Gate", "portals"), Map.entry("Banish", "banish"), Map.entry("Long Shot", "longshot"),
            Map.entry("Thunder Leap", "leap"));

    private static int slotOf(Power pw, String name) {
        List<Ability> l = KITS.get(pw);
        for (int i = 0; i < l.size(); i++) if (l.get(i).name().equals(name)) return i;
        return 0;
    }

    // ---- flight shared by Bat Form and Phoenix Wings
    private static final Set<UUID> FLY_GRANTED = new HashSet<>();
    private static final Map<UUID, Boolean> FLY_HAD = new HashMap<>();

    private static boolean startFlight(LivingEntity o, ServerWorld w, String label, int dur, float speed, TickFn fn, Runnable extraEnd) {
        if (!(o instanceof ServerPlayerEntity sp)) return false;
        UUID id = sp.getUuid();
        if (FLY_GRANTED.contains(id)) {
            bar(o, "You are already in flight.", Formatting.RED);
            return false;
        }
        var pa = sp.getAbilities();
        FLY_HAD.put(id, pa.allowFlying);
        FLY_GRANTED.add(id);
        pa.allowFlying = true;
        pa.flying = true;
        pa.setFlySpeed(speed);
        sp.sendAbilitiesUpdate();
        launch(sp, new Vec3d(0, 0.6, 0));
        startActive(o, w, label, dur, fn, () -> {
            endFlight(sp);
            extraEnd.run();
        });
        return true;
    }

    private static void endFlight(ServerPlayerEntity sp) {
        UUID id = sp.getUuid();
        if (!FLY_GRANTED.remove(id)) return;
        boolean had = Boolean.TRUE.equals(FLY_HAD.remove(id));
        var pa = sp.getAbilities();
        if (!had) {
            pa.allowFlying = false;
            pa.flying = false;
        }
        pa.setFlySpeed(0.05f);
        sp.sendAbilitiesUpdate();
        fx(sp, StatusEffects.SLOW_FALLING, 1, ticks(6));
    }

    /** Safety net: if a flight effect vanished without cleaning up, take the wings away. */
    private static void tickBats(MinecraftServer server) {
        if (TICK % 1200 == 0) ENV_CACHE.entrySet().removeIf(en -> TICK - (Long) en.getValue()[0] > 400L);
        tickEnv(server);
        if (FLY_GRANTED.isEmpty()) return;
        for (UUID id : new ArrayList<>(FLY_GRANTED)) {
            ServerPlayerEntity sp = server.getPlayerManager().getPlayer(id);
            if (sp == null) {
                FLY_GRANTED.remove(id);
                FLY_HAD.remove(id);
                continue;
            }
            boolean running = false;
            for (Active a : ACTIVES) {
                if (a.owner.equals(id) && (a.label.equals("Bat Form") || a.label.equals("Phoenix Wings"))) running = true;
            }
            if (!running) endFlight(sp);
        }
    }

    private static boolean lcBat(LivingEntity o, ServerWorld w, Scale s) {
        double p = s.p;
        int nf = skill(o, "nightform");
        long tod = w.getTimeOfDay() % 24000L;
        boolean night = tod >= 12500L && tod < 23500L;
        int dur = ticks(lerp(6, 10, p) * (1.0 + 0.12 * nf) * (night ? 1.8 : 1.0));
        double flat = lerp(8, 60, p) * (1.0 + 0.15 * nf) * (night ? 1.3 : 1.0);
        double frac = lerp(0.01, 0.04, p);
        float spd = (float) lerp(0.08, 0.13, p);
        boolean ok = startFlight(o, w, "Bat Form", dur, spd, (owner, world, el) -> {
            Vec3d c = mid(owner);
            if (el % 2 == 0) {
                particles(world, ParticleTypes.SMOKE, c, 8, 0.6, 0.02);
                particles(world, ParticleTypes.SQUID_INK, c, 3, 0.5, 0.02);
            }
            if (el % 12 == 0) sound(world, pos(owner), SoundEvents.ENTITY_BAT_LOOP, 0.8f, 1.2f);
            if (el % 10 == 5) {
                int fed = 0;
                for (LivingEntity e : foesAt(owner, world, c, 3.2)) {
                    hurtP(world, owner, e, flat, frac, "Bat Bite");
                    particles(world, ParticleTypes.DAMAGE_INDICATOR, mid(e), 4, 0.3, 0.1);
                    if (fed++ < 3) owner.heal((float) (flat * (night ? 0.5 : 0.35)));
                }
            }
        }, () -> {
            particles(w, ParticleTypes.SMOKE, mid(o), 40, 0.8, 0.1);
            sound(w, pos(o), SoundEvents.ENTITY_BAT_TAKEOFF, 1.5f, 0.6f);
        });
        if (ok) {
            fx(o, StatusEffects.INVISIBILITY, 1, dur + 10);
            fx(o, StatusEffects.NIGHT_VISION, 1, dur + 40);
            fx(o, StatusEffects.RESISTANCE, lerpI(1, 2, p), dur);
            particles(w, ParticleTypes.SMOKE, mid(o), 60, 0.8, 0.2);
            sound(w, pos(o), SoundEvents.ENTITY_BAT_TAKEOFF, 1.8f, 0.5f);
            bar(o, night ? "The night swells your wings." : "You dissolve into bats.", Formatting.DARK_PURPLE);
        }
        return ok;
    }

    private static boolean fbWings(LivingEntity o, ServerWorld w, Scale s) {
        double p = s.p;
        int wg = skill(o, "wings");
        long todW = w.getTimeOfDay() % 24000L;
        double dn = todW < 12000L ? 1.25 : (todW >= 13000L && todW < 23000L ? 0.7 : 1.0);
        int dur = ticks(lerp(5, 8, p) * (1.0 + 0.12 * wg) * dn);
        double flat = lerp(10, 75, p) * (1.0 + 0.15 * wg) * dn;
        double frac = lerp(0.01, 0.04, p);
        float spd = (float) lerp(0.075, 0.12, p);
        boolean ok = startFlight(o, w, "Phoenix Wings", dur, spd, (owner, world, el) -> {
            Vec3d at = pos(owner);
            particles(world, ParticleTypes.FLAME, at.add(0, 0.8, 0), 6, 0.7, 0.05);
            if (el % 2 == 0) particles(world, ParticleTypes.LAVA, at.add(0, 0.5, 0), 2, 0.6, 0.0);
            if (el % 8 == 4) {
                for (LivingEntity e : foesAt(owner, world, at.add(0, -1.5, 0), 5.0)) {
                    hurtP(world, owner, e, flat, frac, "Phoenix Wings");
                    e.setOnFireFor(5);
                }
                ring(world, ParticleTypes.FLAME, at.add(0, -1.0, 0), 4.0, 20);
            }
        }, () -> {
            Vec3d at = pos(o);
            for (LivingEntity e : foesAt(o, w, at, 7.0)) {
                hurtP(w, o, e, flat * 1.2, frac * 1.5, "Phoenix Wings");
                e.setOnFireFor(6);
                pushAway(e, at, 1.0);
            }
            ring(w, ParticleTypes.FLAME, at.add(0, 0.4, 0), 7.0, 40);
            sound(w, at, SoundEvents.ENTITY_GENERIC_EXPLODE.value(), 1.0f, 1.0f);
        });
        if (ok) {
            fx(o, StatusEffects.FIRE_RESISTANCE, 1, dur + 80);
            sound(w, pos(o), SoundEvents.ENTITY_ENDER_DRAGON_FLAP, 1.5f, 1.3f);
            particles(w, ParticleTypes.FLAME, mid(o), 60, 0.8, 0.2);
            bar(o, dn > 1.0 ? "Wings of flame, fed by the sun!" : (dn < 1.0 ? "Wings of flame, guttering in the dark." : "Wings of flame!"), Formatting.GOLD);
        }
        return ok;
    }

    private static boolean mkPounce(LivingEntity o, ServerWorld w, Scale s) {
        double p = s.p;
        int pn = skill(o, "pounce");
        LivingEntity t = lookTarget(o, w, lerp(30, 50, p));
        if (t == null) {
            bar(o, "No prey in sight.", Formatting.RED);
            return false;
        }
        double flat = lerp(20, 150, p) * (1.0 + 0.15 * pn);
        double frac = lerp(0.03, 0.09, p);
        boolean marked = isMarked(o.getUuid(), t.getUuid());
        Vec3d to = mid(t).subtract(mid(o));
        double d = to.length();
        launch(o, to.normalize().multiply(Math.min(3.0, 0.8 + d * 0.14)).add(0, 0.3, 0));
        fx(o, StatusEffects.SLOW_FALLING, 1, ticks(4));
        fx(o, StatusEffects.RESISTANCE, 3, ticks(1.5));
        sound(w, pos(o), SoundEvents.ENTITY_PLAYER_ATTACK_SWEEP, 1.4f, 0.7f);
        boolean[] hit = {false};
        startActive(o, w, "Hunter's Pounce", ticks(1.6), (owner, world, el) -> {
            particles(world, ParticleTypes.CRIT, mid(owner), 6, 0.3, 0.1);
            if (hit[0] || !t.isAlive()) return;
            if (owner.squaredDistanceTo(t) < 6.5) {
                hit[0] = true;
                double mult = marked ? 1.6 : 1.0;
                hurtP(world, owner, t, flat * mult, frac * mult, "Hunter's Pounce");
                launch(owner, new Vec3d(0, 0.25, 0));
                ring(world, ParticleTypes.CRIT, pos(t).add(0, 0.6, 0), 2.5, 20);
                sound(world, pos(t), SoundEvents.ENTITY_PLAYER_ATTACK_CRIT, 1.5f, 0.8f);
                if (!t.isAlive()) {
                    readyArr(owner.getUuid())[slotOf(Power.MARK, "Hunter's Pounce")] = TICK;
                    bar(owner, "Clean kill: Pounce ready again!", Formatting.GOLD);
                }
            }
        }, () -> { });
        return true;
    }

    // ---- gravity: tethers and grip
    private static final Map<UUID, String> TETHERS = new HashMap<>();

    private static boolean gvAnchor(LivingEntity o, ServerWorld w, Scale s) {
        return gvTether(o, w, s, true);
    }

    private static boolean gvRepel(LivingEntity o, ServerWorld w, Scale s) {
        return gvTether(o, w, s, false);
    }

    private static boolean gvTether(LivingEntity o, ServerWorld w, Scale s, boolean attract) {
        UUID id = o.getUuid();
        String label = attract ? "Gravity Anchor" : "Gravity Repel";
        String cur = TETHERS.get(id);
        cancelActives(id, "Gravity Anchor");
        cancelActives(id, "Gravity Repel");
        if (cur != null && cur.equals(label)) {
            bar(o, "Tether released.", Formatting.GRAY);
            return false;
        }
        double p = s.p;
        int step = skill(o, "step");
        double range = lerp(35, 60, p);
        LivingEntity t = lookTarget(o, w, range);
        Vec3d fixedTmp = null;
        if (t == null) {
            Vec3d c = lookPoint(o, w, range);
            if (c.distanceTo(o.getEyePos()) > range - 0.7) {
                bar(o, "Nothing to anchor to.", Formatting.RED);
                return false;
            }
            fixedTmp = c;
        }
        final Vec3d anchorPt = fixedTmp;
        boolean heavy = t != null && (t.getCommandTags().contains(BOSS_TAG) || t.getCommandTags().contains(FINAL_TAG));
        double[] rest = {attract ? (t != null ? 3.0 : 2.2) : lerp(5, 8, p)};
        double k = lerp(1.0, 1.7, p) * (1.0 + 0.08 * step);
        int dur = ticks(lerp(7, 12, p) * (1.0 + 0.1 * step));
        double flat = lerp(10, 70, p) * (1.0 + 0.15 * step + 0.1 * skill(o, attract ? "blue" : "red"));
        double frac = lerp(0.02, 0.06, p);
        Vec3d first = t != null ? mid(t) : anchorPt;
        double maxLen = o.getEyePos().distanceTo(first) + 14.0;
        if (t != null) {
            alert(t, o, label);
            hurtP(w, o, t, flat * wmul(t), frac, label);
        }
        TETHERS.put(id, label);
        fx(o, StatusEffects.SLOW_FALLING, 1, dur + 60);
        sound(w, pos(o), SoundEvents.BLOCK_RESPAWN_ANCHOR_CHARGE, 1.2f, attract ? 0.8f : 1.5f);
        boolean[] dead = {false};
        startActive(o, w, label, dur, (owner, world, el) -> {
            if (dead[0]) return;
            Vec3d a;
            if (t != null) {
                if (!t.isAlive() || t.getEntityWorld() != world) {
                    dead[0] = true;
                    bar(owner, "The anchor is gone.", Formatting.GRAY);
                    return;
                }
                a = mid(t);
            } else {
                a = anchorPt;
            }
            Vec3d me = mid(owner);
            Vec3d to = a.subtract(me);
            double d = to.length();
            if (d < 0.05) return;
            if (d > maxLen) {
                dead[0] = true;
                bar(owner, "The tether snaps.", Formatting.GRAY);
                return;
            }
            Vec3d dir = to.multiply(1.0 / d);
            if (owner.isSneaking()) rest[0] = Math.max(1.6, rest[0] - 0.1);
            double err = d - rest[0];
            Vec3d vel = null;
            if (attract) {
                vel = dir.multiply(Math.max(-0.4, Math.min(k, err * 0.28)));
            } else if (err < 1.2) {
                vel = dir.multiply(Math.max(-k, Math.min(0.0, err * 0.35)));
            }
            if (owner.isSprinting()) {
                Vec3d lk = owner.getRotationVec(1.0F).multiply(0.5 + 0.3 * p);
                vel = (vel == null ? Vec3d.ZERO : vel).add(lk);
            }
            if (vel != null) {
                if (vel.length() > 2.4) vel = vel.normalize().multiply(2.4);
                launch(owner, vel);
            }
            if (t != null && !heavy && el % 2 == 0) {
                if (attract && d > 3.5) push(t, dir.multiply(-0.22));
                else if (!attract && d < rest[0] + 2) push(t, dir.multiply(0.2));
            }
            if (t != null && el % 20 == 10) hurtP(world, owner, t, flat * 0.25 * wmul(t), frac * 0.3, label);
            if (el % 3 == 0) line(world, attract ? ParticleTypes.REVERSE_PORTAL : ParticleTypes.END_ROD, me, a, 0.7);
            if (el % 6 == 0) ring(world, attract ? ParticleTypes.REVERSE_PORTAL : ParticleTypes.END_ROD, a, 1.2, 10);
            if (el % 20 == 0) fx(owner, StatusEffects.SLOW_FALLING, 1, 60);
        }, () -> {
            TETHERS.remove(id);
            fx(o, StatusEffects.SLOW_FALLING, 1, ticks(4));
        });
        return true;
    }

    private static final Set<UUID> GRIP_LIVE = new HashSet<>();
    private static final Set<UUID> GRIP_FLING = new HashSet<>();

    private static boolean gvGrip(LivingEntity o, ServerWorld w, Scale s) {
        UUID id = o.getUuid();
        if (GRIP_LIVE.contains(id)) {
            GRIP_FLING.add(id);
            bar(o, "Throw!", Formatting.GOLD);
            return false;
        }
        double p = s.p;
        LivingEntity t = lookTarget(o, w, lerp(20, 40, p));
        if (t == null) {
            bar(o, "No target in range.", Formatting.RED);
            return false;
        }
        if (t.getCommandTags().contains(BOSS_TAG) || t.getCommandTags().contains(FINAL_TAG)) {
            bar(o, "It is too massive to grip.", Formatting.RED);
            return false;
        }
        int sk = skill(o, "red") + skill(o, "blue");
        double flat = lerp(16, 110, p) * (1.0 + 0.12 * sk);
        double frac = lerp(0.03, 0.09, p) * (1.0 + 0.1 * sk);
        double hitR = lerp(2.5, 4.0, p);
        int hold = ticks(lerp(4, 7, p));
        GRIP_LIVE.add(id);
        GRIP_FLING.remove(id);
        boolean[] flung = {false};
        boolean[] done = {false};
        int[] at = {0};
        Set<UUID> struck = new HashSet<>();
        struck.add(t.getUuid());
        alert(t, o, "Gravity Grip");
        sound(w, pos(t), SoundEvents.ENTITY_EVOKER_CAST_SPELL, 1.2f, 0.5f);
        Runnable impact = () -> {
            if (done[0]) return;
            done[0] = true;
            if (!t.isAlive()) return;
            Vec3d c = pos(t);
            WEIGHED.put(t.getUuid(), TICK + 80);
            hurtP(w, o, t, flat * 1.4 * wmul(t), frac * 1.4 * wmul(t), "Gravity Grip");
            for (LivingEntity e : foesAt(o, w, c, hitR + 1.0)) {
                if (e == t) continue;
                hurtP(w, o, e, flat * 0.5, frac * 0.5, "Gravity Grip");
                pushAway(e, c, 1.2);
            }
            ring(w, ParticleTypes.EXPLOSION, c.add(0, 0.3, 0), hitR, 24);
            sound(w, c, SoundEvents.ENTITY_GENERIC_EXPLODE.value(), 1.2f, 0.7f);
        };
        startActive(o, w, "Gravity Grip", hold + 45, (owner, world, el) -> {
            if (done[0] || !t.isAlive()) return;
            if (!flung[0]) {
                if (el >= hold || GRIP_FLING.contains(id)) {
                    flung[0] = true;
                    at[0] = (int) el;
                    launch(t, owner.getRotationVec(1.0F).multiply(2.6).add(0, 0.12, 0));
                    sound(world, pos(t), SoundEvents.ENTITY_PLAYER_ATTACK_KNOCKBACK, 1.4f, 0.5f);
                    return;
                }
                double dist = owner.isSneaking() ? 3.0 : 5.5;
                Vec3d hp = owner.getEyePos().add(owner.getRotationVec(1.0F).multiply(dist)).subtract(0, 0.8, 0);
                Vec3d mv = hp.subtract(mid(t)).multiply(0.45);
                if (mv.length() > 1.8) mv = mv.normalize().multiply(1.8);
                launch(t, mv);
                particles(world, ParticleTypes.REVERSE_PORTAL, mid(t), 6, 0.4, 0.1);
                if (el % 20 == 10) hurtP(world, owner, t, flat * 0.1 * wmul(t), frac * 0.08, "Gravity Grip");
            } else {
                particles(world, ParticleTypes.PORTAL, mid(t), 6, 0.3, 0.1);
                for (LivingEntity e : foesAt(owner, world, mid(t), hitR)) {
                    if (e == t || !struck.add(e.getUuid())) continue;
                    WEIGHED.put(e.getUuid(), TICK + 80);
                    hurtP(world, owner, e, flat * 0.6 * wmul(e), frac * 0.6 * wmul(e), "Gravity Grip");
                    push(e, t.getVelocity().multiply(0.7).add(0, 0.3, 0));
                }
                if (el - at[0] > 3 && (t.isOnGround() || t.horizontalCollision)) impact.run();
            }
        }, () -> {
            GRIP_LIVE.remove(id);
            GRIP_FLING.remove(id);
            if (flung[0]) impact.run();
        });
        return true;
    }

    // ---------------------------------------------------------- environment
    private record Env(double mul, String label, String title) {}

    private static final class EnvAcc {
        double mul = 1.0;
        double bestAbs = 0.0;
        String label = "";
        String title = "";

        double keep = 1.0;

        void add(double f, String why, String boost) {
            if (f < 1.0) f = 1.0 - (1.0 - f) * keep;
            if (Math.abs(f - 1.0) < 1.0E-9) return;
            mul *= f;
            if (Math.abs(f - 1.0) > bestAbs) {
                bestAbs = Math.abs(f - 1.0);
                label = why + " (" + (f >= 1.0 ? "+" : "-") + Math.round(Math.abs(f - 1.0) * 100) + "%)";
                title = f >= 1.0 ? boost : "Out of Its Element";
            }
        }

        Env done() {
            return new Env(Math.max(0.75, Math.min(1.3, mul)), label, title);
        }
    }

    private static final Map<UUID, Object[]> ENV_CACHE = new HashMap<>();
    private static final Map<UUID, String> ENV_SEEN = new HashMap<>();

    private static final Map<Power, String> ENV_HINT = Map.ofEntries(
            Map.entry(Power.FIREBALL, "Stronger in the Nether and in scorched deserts and badlands. Weaker in oceans and rivers, in the rain and underwater."),
            Map.entry(Power.JOHNNY, "Stronger in villages, pillager outposts and woodland mansions. Weaker in the Deep Dark, where the silence unnerves him."),
            Map.entry(Power.TIMESTOP, "Stronger in the End, in Ancient Cities, the Deep Dark and strongholds, where time is thin. Weaker in the churning Nether."),
            Map.entry(Power.DOMAIN, "Stronger in the Deep Dark, Ancient Cities, dark forests, mansions and mineshafts. Weaker over open water and on high peaks."),
            Map.entry(Power.REWIND, "Stronger in Ancient Cities, Trial Chambers, strongholds and old desert and jungle ruins, where the past lingers."),
            Map.entry(Power.BLINK, "Stronger in the End and on mountains. Weaker in water and in swamps."),
            Map.entry(Power.GRAVITY, "Stronger high in the sky, on mountains and in the End. Weaker in oceans and rivers."),
            Map.entry(Power.LEECH, "Stronger in swamps, jungles and lush caves, where life is thick. Weaker in the Nether, the End and deserts."),
            Map.entry(Power.MARK, "Stronger in forests, taiga, savannas and pillager outposts. Weaker in the Nether and over water."),
            Map.entry(Power.SURGE, "Stronger in thunderstorms, in the rain and on mountains. Weaker in the Nether, the End and deep underground."));

    private static boolean inStruct(ServerWorld w, BlockPos bp, RegistryKey<Structure>... keys) {
        try {
            for (RegistryKey<Structure> k : keys) {
                StructureStart st = w.getStructureAccessor().getStructureContaining(bp, entry -> entry.matchesKey(k));
                if (st != null && st.hasChildren()) return true;
            }
        } catch (Exception ex) {
            // structure lookups can fail in unloaded chunks; treat as "not inside"
        }
        return false;
    }

    private static Env computeEnv(LivingEntity o, ServerWorld w, Power pw) {
        BlockPos bp = o.getBlockPos();
        RegistryEntry<Biome> b = w.getBiome(bp);
        boolean nether = w.getRegistryKey() == World.NETHER;
        boolean end = w.getRegistryKey() == World.END;
        boolean ocean = b.isIn(BiomeTags.IS_OCEAN) || b.isIn(BiomeTags.IS_RIVER);
        boolean mountain = b.isIn(BiomeTags.IS_MOUNTAIN);
        boolean swamp = b.matchesKey(BiomeKeys.SWAMP) || b.matchesKey(BiomeKeys.MANGROVE_SWAMP);
        boolean deepDark = b.matchesKey(BiomeKeys.DEEP_DARK);
        boolean desert = b.matchesKey(BiomeKeys.DESERT) || b.isIn(BiomeTags.IS_BADLANDS);
        boolean thunder = !nether && !end && w.isThundering();
        boolean sky = w.isSkyVisible(bp);
        boolean rain = !nether && !end && w.isRaining() && sky;
        EnvAcc e = new EnvAcc();
        e.keep = Math.max(0.0, 1.0 - 0.2 * skill(o, "adapt"));
        switch (pw) {
            case FIREBALL -> {
                if (nether) e.add(1.25, "The Nether's heat", "Nether-Forged");
                if (desert) e.add(1.12, "Scorched land", "Sun-Scorched");
                if (ocean) e.add(0.85, "Water douses flame", "");
                if (rain) e.add(0.9, "Rain", "");
                if (o.isSubmergedInWater()) e.add(0.75, "Underwater", "");
            }
            case JOHNNY -> {
                if (inStruct(w, bp, StructureKeys.VILLAGE_PLAINS, StructureKeys.VILLAGE_DESERT, StructureKeys.VILLAGE_SAVANNA, StructureKeys.VILLAGE_SNOWY, StructureKeys.VILLAGE_TAIGA)) e.add(1.15, "Home turf: a village", "Village Champion");
                if (inStruct(w, bp, StructureKeys.PILLAGER_OUTPOST, StructureKeys.MANSION)) e.add(1.12, "Among his kin", "Raider-Lord");
                if (deepDark) e.add(0.88, "The silence unnerves him", "");
            }
            case TIMESTOP -> {
                if (end) e.add(1.2, "Time is thin in the End", "Void-Touched");
                if (deepDark || inStruct(w, bp, StructureKeys.ANCIENT_CITY)) e.add(1.12, "Time stands still here", "Stillborn");
                if (inStruct(w, bp, StructureKeys.STRONGHOLD)) e.add(1.1, "An old, quiet place", "Vault-Keeper");
                if (nether) e.add(0.9, "Time churns in the Nether", "");
            }
            case DOMAIN -> {
                if (deepDark || inStruct(w, bp, StructureKeys.ANCIENT_CITY)) e.add(1.2, "A domain loves the deep dark", "Deep-Domain");
                if (b.matchesKey(BiomeKeys.DARK_FOREST)) e.add(1.12, "The gloomy canopy", "Gloom-Bound");
                if (inStruct(w, bp, StructureKeys.MANSION)) e.add(1.12, "Walls to close around", "Hall-Haunter");
                if (inStruct(w, bp, StructureKeys.MINESHAFT)) e.add(1.08, "Tight tunnels", "Tunnel-Tyrant");
                if (ocean) e.add(0.88, "Open water cannot be enclosed", "");
                if (mountain) e.add(0.92, "Too much open sky", "");
            }
            case REWIND -> {
                if (inStruct(w, bp, StructureKeys.ANCIENT_CITY)) e.add(1.15, "Ancient echoes", "Echo-Keeper");
                if (inStruct(w, bp, StructureKeys.TRIAL_CHAMBERS)) e.add(1.12, "Trial chambers remember", "Trial-Worn");
                if (inStruct(w, bp, StructureKeys.STRONGHOLD)) e.add(1.1, "A stronghold's long memory", "Vault-Keeper");
                if (inStruct(w, bp, StructureKeys.DESERT_PYRAMID, StructureKeys.JUNGLE_PYRAMID)) e.add(1.1, "Old ruins remember", "Ruin-Reader");
            }
            case BLINK -> {
                if (end) e.add(1.2, "The End bends space", "Void-Walker");
                if (mountain) e.add(1.08, "Thin air, long sightlines", "Peak-Skipper");
                if (ocean || o.isSubmergedInWater()) e.add(0.85, "Water drags at the rift", "");
                if (swamp) e.add(0.9, "Mud and mire", "");
            }
            case GRAVITY -> {
                if (bp.getY() >= 140 && !nether) e.add(1.12, "High air, loose gravity", "Sky-Bound");
                if (mountain) e.add(1.08, "Mountain heights", "Peak-Bound");
                if (end) e.add(1.1, "The void pulls", "Void-Bound");
                if (ocean) e.add(0.88, "Water buoys everything", "");
            }
            case LEECH -> {
                if (swamp) e.add(1.15, "The bog teems with life", "Bog-Fattened");
                if (b.isIn(BiomeTags.IS_JUNGLE) || b.matchesKey(BiomeKeys.LUSH_CAVES)) e.add(1.12, "Thick, living green", "Jungle-Gorged");
                if (nether) e.add(0.88, "Little life to drink", "");
                if (end) e.add(0.9, "A barren void", "");
                if (desert) e.add(0.92, "Sparse life", "");
            }
            case MARK -> {
                if (b.isIn(BiomeTags.IS_FOREST) || b.isIn(BiomeTags.IS_TAIGA)) e.add(1.1, "Hunting grounds", "Woodland Stalker");
                if (b.isIn(BiomeTags.IS_SAVANNA)) e.add(1.1, "Long sightlines", "Plains-Stalker");
                if (inStruct(w, bp, StructureKeys.PILLAGER_OUTPOST)) e.add(1.1, "A watchtower's view", "Lookout-Lord");
                if (nether) e.add(0.9, "Low ceilings, no sightlines", "");
                if (ocean) e.add(0.9, "Nothing to stalk on the water", "");
            }
            case SURGE -> {
                if (thunder) e.add(1.28, "A thunderstorm rages", "Storm-Crowned");
                else if (rain) e.add(1.1, "Rain in the air", "Rain-Caller");
                if (mountain) e.add(1.1, "Peaks draw the lightning", "Peak-Caller");
                if (nether || end) e.add(0.88, "No sky to call from", "");
                else if (!sky && bp.getY() < 20) e.add(0.92, "Deep underground", "");
            }
            default -> { }
        }
        return e.done();
    }

    private static Env envOf(LivingEntity o, Power pw) {
        Object[] c = ENV_CACHE.get(o.getUuid());
        if (c != null && TICK - (Long) c[0] < 40L) return (Env) c[1];
        if (!(o.getEntityWorld() instanceof ServerWorld w)) return new Env(1.0, "", "");
        Env e = computeEnv(o, w, pw);
        ENV_CACHE.put(o.getUuid(), new Object[]{TICK, e});
        return e;
    }

    /** Power damage multiplier from where the attacker stands. The castle guardians and the final bosses are always at full strength. */
    private static double envMul(LivingEntity o) {
        if (o.getCommandTags().contains(FINAL_TAG) || o.getCommandTags().contains("dp_castle")) return 1.0;
        BossInfo bi = BOSSES.get(o.getUuid());
        Power pw = null;
        if (bi != null) pw = bi.pw();
        else if (o instanceof ServerPlayerEntity sp) pw = getPower(sp);
        if (pw == null) return 1.0;
        return envOf(o, pw).mul();
    }

    private static String envBossTitle(MobEntity m, ServerWorld w, Power pw) {
        try {
            Env e = computeEnv(m, w, pw);
            if (e.mul() >= 1.1 && !e.title().isEmpty()) return ", " + e.title();
            if (e.mul() <= 0.9) return ", Out of Its Element";
        } catch (Exception ex) {
            LOGGER.warn("Could not work out a boss environment title", ex);
        }
        return "";
    }

    private static void tickEnv(MinecraftServer server) {
        for (ServerPlayerEntity sp : server.getPlayerManager().getPlayerList()) {
            Power pw = getPower(sp);
            if (pw == null || !sp.isAlive() || sp.isSpectator()) continue;
            Env e = envOf(sp, pw);
            String prev = ENV_SEEN.put(sp.getUuid(), e.label());
            if (prev == null && e.label().isEmpty()) continue;
            if (e.label().equals(prev)) continue;
            if (e.label().isEmpty()) bar(sp, "Your power feels ordinary here.", Formatting.GRAY);
            else bar(sp, "Environment: " + e.label() + " to power damage", e.mul() >= 1.0 ? Formatting.GREEN : Formatting.RED);
        }
    }

    private static int envCommand(ServerCommandSource src) throws CommandSyntaxException {
        ServerPlayerEntity p = src.getPlayerOrThrow();
        Power pw = getPower(p);
        if (pw == null) return 0;
        Env e = computeEnv(p, (ServerWorld) p.getEntityWorld(), pw);
        p.sendMessage(Text.literal("=== Environment: " + pw.display + " ===").formatted(Formatting.GOLD, Formatting.BOLD), false);
        p.sendMessage(Text.literal(ENV_HINT.getOrDefault(pw, "")).formatted(Formatting.GRAY), false);
        p.sendMessage(Text.literal(e.label().isEmpty() ? "Right here your power is at its ordinary strength."
                : "Right now: " + e.label() + ". Power damage x" + String.format(Locale.ROOT, "%.2f", e.mul()) + ".")
                .formatted(e.mul() >= 1.0 ? Formatting.GREEN : Formatting.RED), false);
        p.sendMessage(Text.literal("Natural bosses feel it too (a boss at home earns a title). The castle guardians and the final bosses are always at full strength. Phoenix Wings also likes the day. The Adaptation skill softens or removes the penalties.")
                .formatted(Formatting.DARK_GRAY), false);
        return 1;
    }

    // ---------------------------------------------------------- balance additions
    private static boolean dmBladeward(LivingEntity o, ServerWorld w, Scale s) {
        double p = s.p;
        int dur = ticks(lerp(7, 11, p));
        double flat = lerp(6, 40, p);
        double frac = lerp(0.005, 0.02, p);
        fx(o, StatusEffects.RESISTANCE, lerpI(1, 2, p), dur);
        sound(w, pos(o), SoundEvents.ENTITY_PLAYER_ATTACK_SWEEP, 1.2f, 1.3f);
        startActive(o, w, "Bladeward", dur, (owner, world, el) -> {
            Vec3d c = pos(owner).add(0, 1.0, 0);
            double ang = el * 0.5;
            for (int i = 0; i < 4; i++) {
                double a = ang + i * Math.PI / 2.0;
                Vec3d bp2 = c.add(Math.cos(a) * 2.6, Math.sin(el * 0.3 + i) * 0.5, Math.sin(a) * 2.6);
                particles(world, ParticleTypes.SWEEP_ATTACK, bp2, 1, 0.0, 0.0);
                particles(world, ParticleTypes.CRIT, bp2, 3, 0.2, 0.1);
            }
            for (Entity x : world.getOtherEntities(owner, Box.of(c, 9.0, 6.0, 9.0),
                    pr -> pr instanceof ProjectileEntity pe && pe.getOwner() != owner && !(pe.getOwner() != null && isAlly(owner, pe.getOwner())))) {
                particles(world, ParticleTypes.CRIT, mid(x), 6, 0.2, 0.2);
                x.discard();
            }
            if (el % 5 == 0) {
                for (LivingEntity e : foesAt(owner, world, c, 4.2)) {
                    chipP(world, owner, e, flat, frac, "Bladeward");
                    pushAway(e, pos(owner), 0.45);
                }
            }
        }, () -> { });
        return true;
    }

    private static boolean blSlip(LivingEntity o, ServerWorld w, Scale s) {
        double p = s.p;
        int dur = ticks(lerp(8, 12, p));
        int max = lerpI(2, 4, p);
        double flat = lerp(8, 50, p);
        double frac = lerp(0.02, 0.06, p);
        float[] last = {o.getHealth()};
        int[] used = {0};
        long[] lastAt = {0L};
        fx(o, StatusEffects.SPEED, 2, dur);
        sound(w, pos(o), SoundEvents.ENTITY_ENDERMAN_TELEPORT, 1.0f, 1.6f);
        bar(o, "Slipstream: " + max + " slips ready.", Formatting.LIGHT_PURPLE);
        startActive(o, w, "Slipstream", dur, (owner, world, el) -> {
            float hp = owner.getHealth();
            boolean hit = hp < last[0] - 0.01f;
            last[0] = hp;
            if (!hit || used[0] >= max || TICK - lastAt[0] < 15) return;
            Vec3d from = pos(owner);
            LivingEntity foe = nearestFoe(owner, world, from, 12, new HashSet<>());
            Vec3d away = foe == null ? new Vec3d(1, 0, 0) : from.subtract(pos(foe));
            away = new Vec3d(away.x, 0, away.z);
            away = away.lengthSquared() < 1.0E-4 ? new Vec3d(1, 0, 0) : away.normalize();
            Vec3d dest = null;
            for (double ang : new double[]{0, 0.6, -0.6, 1.2, -1.2, 2.4}) {
                double ca = Math.cos(ang), sa = Math.sin(ang);
                Vec3d dir = new Vec3d(away.x * ca - away.z * sa, 0, away.x * sa + away.z * ca);
                for (double dist : new double[]{9, 7, 5}) {
                    Vec3d c = from.add(dir.multiply(dist));
                    if (hasRoom(world, owner, c)) {
                        dest = c;
                        break;
                    }
                }
                if (dest != null) break;
            }
            if (dest == null) return;
            used[0]++;
            lastAt[0] = TICK;
            for (LivingEntity e : foesAt(owner, world, from, 4.5)) {
                hurtP(world, owner, e, flat, frac, "Slipstream");
            }
            ring(world, ParticleTypes.PORTAL, from.add(0, 0.5, 0), 3.0, 20);
            tp(owner, dest);
            fx(owner, StatusEffects.RESISTANCE, 4, 20);
            fx(owner, StatusEffects.SPEED, 4, 40);
            ring(world, ParticleTypes.REVERSE_PORTAL, dest.add(0, 0.5, 0), 2.0, 20);
            sound(world, dest, SoundEvents.ENTITY_ENDERMAN_TELEPORT, 1.0f, 1.8f);
            last[0] = owner.getHealth();
            bar(owner, "Slipped away (" + used[0] + "/" + max + ")", Formatting.LIGHT_PURPLE);
        }, () -> { });
        return true;
    }

    private static boolean sgBall(LivingEntity o, ServerWorld w, Scale s) {
        double p = s.p;
        int ts = skill(o, "tempest");
        Vec3d look = o.getRotationVec(1.0F);
        Vec3d[] orb = {o.getEyePos().add(look.multiply(1.5))};
        Vec3d vel = look.multiply(0.6);
        boolean[] moving = {true};
        int total = ticks(lerp(6, 10, p));
        double flat = lerp(10, 85, p) * (1.0 + 0.2 * ts) * sgBoost(o);
        sound(w, pos(o), SoundEvents.ENTITY_LIGHTNING_BOLT_IMPACT, 0.8f, 1.8f);
        startActive(o, w, "Ball Lightning", total, (owner, world, el) -> {
            if (moving[0]) {
                Vec3d nx = orb[0].add(vel);
                BlockPos nb = new BlockPos((int) Math.floor(nx.x), (int) Math.floor(nx.y), (int) Math.floor(nx.z));
                if (el >= 24 || !world.getBlockState(nb).getCollisionShape(world, nb).isEmpty()) moving[0] = false;
                else orb[0] = nx;
            }
            Vec3d c = orb[0];
            particles(world, ParticleTypes.ELECTRIC_SPARK, c, 8, 0.25, 0.1);
            if (el % 3 == 0) particles(world, ParticleTypes.END_ROD, c, 2, 0.15, 0.02);
            if (!moving[0] && el % 8 == 0) {
                Set<UUID> struck = new HashSet<>();
                for (int k = 0; k < 2; k++) {
                    LivingEntity e = nearestFoe(owner, world, c, 9, struck);
                    if (e == null) break;
                    struck.add(e.getUuid());
                    zap(world, c, mid(e));
                    hurt(world, owner, e, flat, "Ball Lightning");
                }
                if (!struck.isEmpty()) sound(world, c, SoundEvents.ENTITY_LIGHTNING_BOLT_IMPACT, 0.5f, 2.0f);
            }
        }, () -> {
            Vec3d c = orb[0];
            for (LivingEntity e : foesAt(o, w, c, 5.0)) {
                hurt(w, o, e, flat * 1.5, "Ball Lightning");
                pushAway(e, c, 0.8);
            }
            ring(w, ParticleTypes.ELECTRIC_SPARK, c, 5.0, 36);
            sound(w, c, SoundEvents.ENTITY_GENERIC_EXPLODE.value(), 0.9f, 1.6f);
        });
        return true;
    }

    // ---------------------------------------------------------- ten abilities each: new kit members
    private static final Map<UUID, Object[]> BRANDS = new HashMap<>();
    private static final Map<UUID, Ability> LAST_CAST = new HashMap<>();
    private static final Map<UUID, long[]> BFLASH = new HashMap<>();
    private static final Map<UUID, int[]> FORESIGHT = new HashMap<>();

    private static boolean isBig(LivingEntity e) {
        return BOSSES.containsKey(e.getUuid()) || e.getCommandTags().contains(FINAL_TAG);
    }

    /** Brands and the Fireball boss-melter: extra damage multipliers on top of everything else. */
    private static double extraMul(ServerWorld w, LivingEntity o, LivingEntity e) {
        double m = 1.0;
        Object[] b = BRANDS.get(e.getUuid());
        if (b != null) {
            if (TICK > (Long) b[1]) BRANDS.remove(e.getUuid());
            else if (b[0].equals(o.getUuid())) m *= (Double) b[2];
        }
        if (isBig(e) && powerOf(o) == Power.FIREBALL) m *= 1.0 + 0.45 * scaleOf(o, w).p;
        if (!POCKET.isEmpty() && o instanceof ServerPlayerEntity) m *= 1.0 - 0.85 * pocketBurden(o.getUuid(), scaleOf(o, w).p);
        return m;
    }

    private static void brandTarget(LivingEntity o, LivingEntity e, double mul, int ticks) {
        BRANDS.put(e.getUuid(), new Object[]{o.getUuid(), TICK + ticks, mul});
        fx(e, StatusEffects.GLOWING, 1, ticks);
    }

    // ---- FIREBALL
    private static boolean fbLance(LivingEntity o, ServerWorld w, Scale s) {
        double p = s.p;
        Vec3d from = o.getEyePos();
        Vec3d end = lookPoint(o, w, lerp(30, 50, p));
        double range = from.distanceTo(end);
        Vec3d dir = range < 0.5 ? o.getRotationVec(1.0F) : end.subtract(from).normalize();
        double flat = lerp(30, 220, p) * (1.0 + 0.05 * skill(o, "pierce"));
        double frac = lerp(0.03, 0.10, p);
        for (LivingEntity e : foes(o, w, range + 2)) {
            Vec3d rel = mid(e).subtract(from);
            double proj = rel.dotProduct(dir);
            if (proj < 0 || proj > range + 1) continue;
            if (rel.subtract(dir.multiply(proj)).length() > 1.7 + e.getWidth() * 0.5) continue;
            double big = isBig(e) ? 1.35 : 1.0;
            hurtP(w, o, e, flat * big, frac * big, "Magma Lance");
            e.setOnFireFor(6);
            particles(w, ParticleTypes.FLAME, mid(e), 25, 0.4, 0.1);
        }
        line(w, ParticleTypes.FLAME, from.add(0, -0.25, 0), end, 0.4);
        line(w, ParticleTypes.LAVA, from.add(0, -0.25, 0), end, 1.2);
        sound(w, pos(o), SoundEvents.ENTITY_BLAZE_SHOOT, 1.5f, 0.6f);
        sound(w, end, SoundEvents.ENTITY_GENERIC_EXPLODE.value(), 0.6f, 1.5f);
        return true;
    }

    private static boolean fbBrand(LivingEntity o, ServerWorld w, Scale s) {
        double p = s.p;
        int br = skill(o, "brand");
        LivingEntity t = lookTarget(o, w, lerp(30, 45, p));
        if (t == null) {
            bar(o, "Look at an enemy to brand.", Formatting.RED);
            return false;
        }
        int dur = ticks(lerp(8, 14, p) * (1.0 + 0.1 * br));
        double flat = lerp(5, 40, p);
        double frac = lerp(0.01, 0.03, p);
        brandTarget(o, t, 1.25 + 0.35 * p + 0.05 * br, dur);
        alert(t, o, "Cinder Brand");
        sound(w, pos(t), SoundEvents.ENTITY_BLAZE_SHOOT, 1.2f, 0.5f);
        bar(o, "Branded: it takes much more from you.", Formatting.GOLD);
        startActive(o, w, "Cinder Brand", dur, (owner, world, el) -> {
            if (!t.isAlive()) return;
            if (el % 4 == 0) particles(world, ParticleTypes.FLAME, mid(t), 6, 0.5, 0.05);
            if (el % 20 == 10) {
                hurtP(world, owner, t, flat, frac, "Cinder Brand");
                t.setOnFireFor(3);
            }
        }, () -> { });
        return true;
    }

    // ---- JOHNNY
    private static boolean jFocus(LivingEntity o, ServerWorld w, Scale s) {
        List<MobEntity> al = alliesOf(w.getServer(), o.getUuid());
        if (al.isEmpty()) {
            bar(o, "You have no allies to command.", Formatting.RED);
            return false;
        }
        LivingEntity t0 = lookTarget(o, w, 40);
        if (t0 == null) t0 = nearestFoe(o, w, pos(o), 30, new HashSet<>());
        if (t0 == null) {
            bar(o, "No target to focus on.", Formatting.RED);
            return false;
        }
        final LivingEntity tgt = t0;
        double p = s.p;
        int dur = ticks(lerp(8, 14, p));
        fx(tgt, StatusEffects.GLOWING, 1, dur);
        for (MobEntity m : al) {
            m.setTarget(tgt);
            fx(m, StatusEffects.STRENGTH, lerpI(1, 3, p), dur);
            fx(m, StatusEffects.SPEED, 2, dur);
        }
        startActive(o, w, "Focus Fire", dur, (owner, world, el) -> {
            if (el % 20 != 0 || !tgt.isAlive()) return;
            for (MobEntity m : alliesOf(world.getServer(), owner.getUuid())) if (m.getTarget() != tgt) m.setTarget(tgt);
        }, () -> { });
        sound(w, pos(o), SoundEvents.ENTITY_EVOKER_PREPARE_SUMMON, 1.0f, 1.4f);
        bar(o, "Focus fire!", Formatting.GOLD);
        return true;
    }

    private static boolean jRally(LivingEntity o, ServerWorld w, Scale s) {
        double p = s.p;
        for (MobEntity m : alliesOf(w.getServer(), o.getUuid())) {
            m.setHealth(m.getMaxHealth());
            clearNegatives(m);
            fx(m, StatusEffects.RESISTANCE, lerpI(2, 3, p), ticks(10));
            fx(m, StatusEffects.REGENERATION, 2, ticks(10));
            particles(w, ParticleTypes.HEART, mid(m), 8, 0.5, 0.05);
        }
        o.heal((float) (o.getMaxHealth() * 0.15));
        clearNegatives(o);
        fx(o, StatusEffects.RESISTANCE, 2, ticks(6));
        ring(w, ParticleTypes.HAPPY_VILLAGER, pos(o).add(0, 0.5, 0), 6.0, 36);
        sound(w, pos(o), SoundEvents.ENTITY_EVOKER_PREPARE_SUMMON, 1.2f, 1.6f);
        return true;
    }

    private static boolean jRam(LivingEntity o, ServerWorld w, Scale s) {
        Vec3d look = o.getRotationVec(1.0F);
        MobEntity m = summonRole(o, w, s, EntityType.RAVAGER, "ram", "Ravager", allyLife(o, 35),
                pos(o).add(look.x * 2.5, 0, look.z * 2.5), true);
        if (m != null) {
            fx(m, StatusEffects.STRENGTH, lerpI(1, 3, s.p) + skill(o, "ram") / 2, StatusEffectInstance.INFINITE);
            fx(m, StatusEffects.SPEED, 2, StatusEffectInstance.INFINITE);
            fx(m, StatusEffects.RESISTANCE, lerpI(1, 2, s.p), StatusEffectInstance.INFINITE);
        }
        sound(w, pos(o), SoundEvents.ENTITY_RAVAGER_ROAR, 1.2f, 0.8f);
        return m != null;
    }

    // ---- TIME STOP
    private static boolean tsOutOfTime(LivingEntity o, ServerWorld w, Scale s) {
        double p = s.p;
        int dur = ticks(lerp(2.0, 3.5, p));
        boolean wasInv = o.isInvulnerable();
        o.setInvulnerable(true);
        fx(o, StatusEffects.INVISIBILITY, 1, dur);
        sound(w, pos(o), SoundEvents.ENTITY_ENDERMAN_TELEPORT, 1.2f, 0.5f);
        bar(o, "You step outside of time.", Formatting.AQUA);
        startActive(o, w, "Out of Time", dur, (owner, world, el) -> {
            particles(world, ParticleTypes.REVERSE_PORTAL, mid(owner), 10, 0.5, 0.1);
            if (el % 5 == 0) {
                for (MobEntity m : world.getEntitiesByClass(MobEntity.class, Box.of(pos(owner), 48, 24, 48), mm -> mm.getTarget() == owner)) m.setTarget(null);
            }
        }, () -> {
            boolean creative = o instanceof ServerPlayerEntity sp && (sp.isCreative() || sp.isSpectator());
            if (!wasInv && !creative) o.setInvulnerable(false);
            double r = lerp(6, 9, p);
            for (LivingEntity e : foesAt(o, w, pos(o), r)) {
                hurtP(w, o, e, lerp(15, 110, p), 0.03, "Out of Time");
                fx(e, StatusEffects.SLOWNESS, 4, ticks(2));
                pushAway(e, pos(o), 0.7);
            }
            o.heal((float) (o.getMaxHealth() * 0.2));
            ring(w, ParticleTypes.REVERSE_PORTAL, pos(o).add(0, 0.5, 0), r, 30);
        });
        return true;
    }

    private static boolean tsEncore(LivingEntity o, ServerWorld w, Scale s) {
        Ability last = LAST_CAST.get(o.getUuid());
        if (last == null || last.name().equals("Encore")) {
            bar(o, "Nothing to repeat yet.", Formatting.RED);
            return false;
        }
        boolean ok = last.cast().run(o, w, s);
        if (ok) {
            bar(o, "Encore: " + dispName(o, last), Formatting.AQUA);
            particles(w, ParticleTypes.END_ROD, mid(o), 30, 0.6, 0.2);
        }
        return ok;
    }

    // ---- DOMAIN
    private static boolean dmHemorrhage(LivingEntity o, ServerWorld w, Scale s) {
        double p = s.p;
        List<LivingEntity> list = foesAt(o, w, pos(o), lerp(10, 16, p));
        if (list.isEmpty()) {
            bar(o, "No enemies close enough to cut.", Formatting.RED);
            return false;
        }
        double flat = lerp(2, 16, p);
        double frac = lerp(0.002, 0.005, p);
        for (LivingEntity e : list) alert(e, o, "Hemorrhage");
        sound(w, pos(o), SoundEvents.ENTITY_PLAYER_ATTACK_SWEEP, 1.4f, 0.6f);
        ring(w, ParticleTypes.DAMAGE_INDICATOR, pos(o).add(0, 1, 0), lerp(10, 16, p), 40);
        startActive(o, w, "Hemorrhage", ticks(8), (owner, world, el) -> {
            if (el % 10 != 0) return;
            for (LivingEntity e : list) {
                if (!e.isAlive()) continue;
                chipP(world, owner, e, flat, frac, "Hemorrhage");
                particles(world, ParticleTypes.DAMAGE_INDICATOR, mid(e), 3, 0.3, 0.1);
            }
        }, () -> { });
        return true;
    }

    private static boolean dmFlash(LivingEntity o, ServerWorld w, Scale s) {
        int dur = ticks(lerp(10, 18, s.p));
        UUID id = o.getUuid();
        BFLASH.put(id, new long[]{TICK + dur, 0L});
        sound(w, pos(o), SoundEvents.ENTITY_LIGHTNING_BOLT_THUNDER, 0.8f, 2.0f);
        bar(o, "Black Flash ready: land blows to build a streak.", Formatting.DARK_PURPLE);
        startActive(o, w, "Black Flash", dur, (owner, world, el) -> {
            if (el % 6 == 0) particles(world, ParticleTypes.SQUID_INK, mid(owner), 4, 0.5, 0.02);
        }, () -> BFLASH.remove(id));
        return true;
    }

    private static boolean dmVow(LivingEntity o, ServerWorld w, Scale s) {
        double p = s.p;
        int dur = ticks(lerp(10, 16, p));
        float cost = (float) (o.getMaxHealth() * 0.25);
        if (o.getHealth() <= cost + 4f) {
            bar(o, "You are too wounded to swear a vow.", Formatting.RED);
            return false;
        }
        o.setHealth(o.getHealth() - cost);
        fx(o, StatusEffects.STRENGTH, lerpI(2, 3, p), dur);
        fx(o, StatusEffects.SPEED, 2, dur);
        fx(o, StatusEffects.HASTE, 2, dur);
        sound(w, pos(o), SoundEvents.ENTITY_WITHER_SPAWN, 0.8f, 1.6f);
        bar(o, "Binding Vow sworn: your cooldowns race.", Formatting.DARK_RED);
        startActive(o, w, "Binding Vow", dur, (owner, world, el) -> {
            long[] r = readyArr(owner.getUuid());
            for (int i = 0; i < r.length; i++) if (r[i] > TICK) r[i]--;
            if (el % 4 == 0) particles(world, ParticleTypes.SOUL_FIRE_FLAME, mid(owner), 4, 0.4, 0.02);
        }, () -> fx(o, StatusEffects.WEAKNESS, 2, ticks(4)));
        return true;
    }

    private static boolean dmReverse(LivingEntity o, ServerWorld w, Scale s) {
        double total = lerp(0.25, 0.45, s.p);
        clearNegatives(o);
        fx(o, StatusEffects.REGENERATION, 2, ticks(5));
        sound(w, pos(o), SoundEvents.BLOCK_BEACON_POWER_SELECT, 1.2f, 1.4f);
        startActive(o, w, "Reverse Technique", ticks(5), (owner, world, el) -> {
            if (el % 10 != 0) return;
            owner.heal((float) (owner.getMaxHealth() * total / 10.0));
            particles(world, ParticleTypes.HEART, mid(owner), 3, 0.4, 0.02);
            particles(world, ParticleTypes.SOUL, mid(owner), 6, 0.4, 0.05);
        }, () -> { });
        return true;
    }

    private static boolean dmDominion(LivingEntity o, ServerWorld w, Scale s) {
        double p = s.p;
        double r = lerp(12, 20, p);
        int dur = ticks(lerp(3, 5, p));
        List<LivingEntity> list = foesAt(o, w, pos(o), r);
        if (list.isEmpty()) {
            bar(o, "Nobody to dominate.", Formatting.RED);
            return false;
        }
        for (LivingEntity e : list) {
            boolean big = isBig(e);
            int d = big ? dur / 2 : dur;
            fx(e, StatusEffects.SLOWNESS, 6, d);
            fx(e, StatusEffects.WEAKNESS, 3, d);
            fx(e, StatusEffects.MINING_FATIGUE, 3, d);
            fx(e, StatusEffects.GLOWING, 1, d);
            if (!big) {
                push(e, new Vec3d(0, -1.2, 0));
                if (e instanceof MobEntity m) m.setTarget(null);
            }
            hurtP(w, o, e, lerp(5, 40, p), 0.01, "Dominion");
        }
        ring(w, ParticleTypes.SQUID_INK, pos(o).add(0, 0.3, 0), r, 50);
        sound(w, pos(o), SoundEvents.ENTITY_ENDER_DRAGON_GROWL, 1.2f, 0.6f);
        return true;
    }

    // ---- REWIND
    private static boolean rwForesight(LivingEntity o, ServerWorld w, Scale s) {
        double p = s.p;
        UUID id = o.getUuid();
        int charges = lerpI(2, 5, p) + skill(o, "foresight") / 2;
        FORESIGHT.put(id, new int[]{charges});
        bar(o, "Foresight: the next " + charges + " blows will never land.", Formatting.LIGHT_PURPLE);
        sound(w, pos(o), SoundEvents.BLOCK_AMETHYST_BLOCK_RESONATE, 1.2f, 1.2f);
        startActive(o, w, "Foresight", ticks(lerp(10, 16, p)), (owner, world, el) -> {
            if (el % 8 == 0) particles(world, ParticleTypes.ENCHANT, mid(owner), 8, 0.6, 0.2);
        }, () -> FORESIGHT.remove(id));
        return true;
    }

    // ---- BLINK
    private static boolean blGate(LivingEntity o, ServerWorld w, Scale s) {
        double p = s.p;
        Vec3d a0 = pos(o);
        Vec3d b0 = lookPoint(o, w, lerp(25, 45, p));
        if (o.getEyePos().distanceTo(b0) < 6) {
            bar(o, "Aim further away to open the other gate.", Formatting.RED);
            return false;
        }
        Vec3d b1 = b0.add(0, 0.1, 0);
        if (!hasRoom(w, o, b1)) {
            b1 = b0.add(0, 1.0, 0);
            if (!hasRoom(w, o, b1)) {
                bar(o, "No room to open a gate there.", Formatting.RED);
                return false;
            }
        }
        final Vec3d gA = a0;
        final Vec3d gB = b1;
        int dur = ticks(lerp(12, 20, p) * (1.0 + 0.1 * skill(o, "portals")));
        Map<UUID, Long> cool = new HashMap<>();
        sound(w, gA, SoundEvents.BLOCK_END_PORTAL_SPAWN, 0.6f, 1.6f);
        startActive(o, w, "Rift Gate", dur, (owner, world, el) -> {
            if (el % 3 == 0) {
                ring(world, ParticleTypes.PORTAL, gA.add(0, 1, 0), 1.0, 16);
                ring(world, ParticleTypes.REVERSE_PORTAL, gB.add(0, 1, 0), 1.0, 16);
            }
            for (int k = 0; k < 2; k++) {
                Vec3d from = k == 0 ? gA : gB;
                Vec3d to = k == 0 ? gB : gA;
                for (LivingEntity e : world.getEntitiesByClass(LivingEntity.class, Box.of(from.add(0, 1, 0), 2.4, 2.4, 2.4), x -> x.isAlive() && !isBig(x))) {
                    if (TICK - cool.getOrDefault(e.getUuid(), -100L) < 40) continue;
                    cool.put(e.getUuid(), TICK);
                    tp(e, to);
                    sound(world, to, SoundEvents.ENTITY_ENDERMAN_TELEPORT, 0.7f, 1.4f);
                }
            }
        }, () -> { });
        return true;
    }

    private static boolean blScramble(LivingEntity o, ServerWorld w, Scale s) {
        double p = s.p;
        List<LivingEntity> list = foesAt(o, w, pos(o), lerp(10, 14, p));
        if (list.isEmpty()) {
            bar(o, "No enemies to scramble.", Formatting.RED);
            return false;
        }
        for (LivingEntity e : list) {
            if (isBig(e)) {
                fx(e, StatusEffects.SLOWNESS, 3, ticks(2));
                continue;
            }
            particles(w, ParticleTypes.PORTAL, mid(e), 20, 0.4, 0.2);
            for (int k = 0; k < 8; k++) {
                double ang = ThreadLocalRandom.current().nextDouble() * Math.PI * 2;
                double d = 4 + ThreadLocalRandom.current().nextDouble() * 8;
                Vec3d c = pos(e).add(Math.cos(ang) * d, 0, Math.sin(ang) * d);
                if (hasRoom(w, e, c)) {
                    tp(e, c);
                    break;
                }
            }
            fx(e, StatusEffects.BLINDNESS, 1, ticks(1.5));
            fx(e, StatusEffects.SLOWNESS, 3, ticks(2));
            if (e instanceof MobEntity m) m.setTarget(null);
            hurtP(w, o, e, lerp(5, 40, p), 0.01, "Scramble");
        }
        sound(w, pos(o), SoundEvents.ENTITY_ENDERMAN_TELEPORT, 1.4f, 0.5f);
        ring(w, ParticleTypes.PORTAL, pos(o).add(0, 1, 0), lerp(10, 14, p), 40);
        return true;
    }

    private static boolean blBanish(LivingEntity o, ServerWorld w, Scale s) {
        double p = s.p;
        int bn = skill(o, "banish");
        if (w.getRegistryKey() == World.NETHER) {
            bar(o, "The Nether's roof leaves nowhere to banish them.", Formatting.RED);
            return false;
        }
        LivingEntity t = lookTarget(o, w, lerp(25, 40, p));
        if (t == null) {
            bar(o, "Look at an enemy to banish.", Formatting.RED);
            return false;
        }
        if (isBig(t)) {
            bar(o, "It is too mighty to banish.", Formatting.RED);
            return false;
        }
        Vec3d origin = pos(t);
        double top = w.getBottomY() + w.getHeight() - 6;
        double y = Math.min(origin.y + 120, top);
        int dur = ticks(lerp(3, 5, p) * (1.0 + 0.1 * bn));
        boolean[] hadAi = {t instanceof MobEntity m0 && m0.isAiDisabled()};
        t.setNoGravity(true);
        if (t instanceof MobEntity m1) m1.setAiDisabled(true);
        particles(w, ParticleTypes.PORTAL, mid(t), 40, 0.5, 0.3);
        tp(t, new Vec3d(origin.x, y, origin.z));
        t.setVelocity(Vec3d.ZERO);
        alert(t, o, "Banish");
        sound(w, origin, SoundEvents.ENTITY_ENDERMAN_TELEPORT, 1.4f, 0.4f);
        startActive(o, w, "Banish", dur, (owner, world, el) -> {
            t.setVelocity(Vec3d.ZERO);
            if (el % 5 == 0) particles(world, ParticleTypes.PORTAL, mid(t), 6, 0.4, 0.1);
        }, () -> {
            t.setNoGravity(false);
            if (t instanceof MobEntity m2 && !hadAi[0]) m2.setAiDisabled(false);
            if (!t.isAlive()) return;
            tp(t, origin);
            t.setVelocity(Vec3d.ZERO);
            hurtP(w, o, t, lerp(30, 200, p) * (1.0 + 0.12 * bn), 0.05, "Banish");
            fx(t, StatusEffects.SLOWNESS, 3, ticks(2));
            ring(w, ParticleTypes.EXPLOSION, origin.add(0, 0.3, 0), 3.0, 20);
        });
        return true;
    }

    // ---- LEECH
    private static boolean lcShell(LivingEntity o, ServerWorld w, Scale s) {
        double p = s.p;
        float amt = (float) Math.min(o.getMaxHealth() * 0.6, lerp(8, 70, p));
        o.setAbsorptionAmount(Math.max(o.getAbsorptionAmount(), amt));
        fx(o, StatusEffects.RESISTANCE, lerpI(1, 2, p), ticks(8));
        sound(w, pos(o), SoundEvents.ENTITY_WITCH_DRINK, 1.2f, 0.6f);
        startActive(o, w, "Sanguine Shell", ticks(8), (owner, world, el) -> {
            if (el % 6 == 0) particles(world, ParticleTypes.DAMAGE_INDICATOR, mid(owner), 3, 0.5, 0.0);
            if (el % 20 != 10) return;
            for (LivingEntity e : foesAt(owner, world, pos(owner), 5.0)) {
                chipP(world, owner, e, lerp(3, 20, p), 0.005, "Sanguine Shell");
                owner.setAbsorptionAmount(Math.min(owner.getAbsorptionAmount() + (float) lerp(1, 8, p), amt));
            }
        }, () -> { });
        return true;
    }

    private static boolean lcMist(LivingEntity o, ServerWorld w, Scale s) {
        double p = s.p;
        double r = lerp(5, 7, p);
        sound(w, pos(o), SoundEvents.ENTITY_BAT_TAKEOFF, 1.2f, 0.5f);
        startActive(o, w, "Blood Mist", ticks(lerp(7, 10, p)), (owner, world, el) -> {
            Vec3d c = pos(owner);
            if (el % 2 == 0) {
                particles(world, ParticleTypes.SMOKE, c.add(0, 1, 0), 10, r * 0.4, 0.01);
                particles(world, ParticleTypes.CRIMSON_SPORE, c.add(0, 1, 0), 8, r * 0.4, 0.01);
            }
            if (el % 10 != 0) return;
            for (LivingEntity e : foesAt(owner, world, c, r)) {
                fx(e, StatusEffects.BLINDNESS, 1, 30);
                fx(e, StatusEffects.SLOWNESS, 2, 30);
                if (e instanceof MobEntity m && !isBig(e)) m.setTarget(null);
            }
            fx(owner, StatusEffects.SPEED, 3, 30);
            fx(owner, StatusEffects.REGENERATION, lerpI(1, 3, p), 30);
            fx(owner, StatusEffects.INVISIBILITY, 1, 30);
        }, () -> { });
        return true;
    }

    private static boolean lcRupture(LivingEntity o, ServerWorld w, Scale s) {
        double p = s.p;
        int n = 0;
        double drunk = 0;
        for (LivingEntity e : foes(o, w, lerp(14, 22, p))) {
            UUID who = HIT_OWNER.get(e.getUuid());
            Long at = HIT_TICK.get(e.getUuid());
            if (who == null || !who.equals(o.getUuid()) || at == null || TICK - at > 240) continue;
            double before = e.getHealth();
            hurt(w, o, e, lerp(20, 150, p) + effMax(e) * lerp(0.06, 0.14, p), "Rupture");
            drunk += Math.max(0, before - e.getHealth());
            n++;
            particles(w, ParticleTypes.DAMAGE_INDICATOR, mid(e), 20, 0.4, 0.3);
            ring(w, ParticleTypes.CRIMSON_SPORE, pos(e).add(0, 0.8, 0), 1.5, 14);
        }
        if (n == 0) {
            bar(o, "Nothing is bleeding. Hit enemies first, then rupture them.", Formatting.RED);
            return false;
        }
        o.heal((float) Math.min(o.getMaxHealth() * 0.5, drunk * 0.5));
        sound(w, pos(o), SoundEvents.ENTITY_GENERIC_EXPLODE.value(), 0.8f, 1.6f);
        return true;
    }

    // ---- MARK
    private static boolean mkTrap(LivingEntity o, ServerWorld w, Scale s) {
        double p = s.p;
        Vec3d at = lookPoint(o, w, lerp(15, 30, p));
        double flat = lerp(20, 150, p);
        double frac = lerp(0.03, 0.08, p);
        int rootT = ticks(lerp(2.5, 4.5, p));
        boolean[] sprung = {false};
        bar(o, "Trap set. Enemies cannot see it.", Formatting.GREEN);
        startActive(o, w, "Bear Trap", ticks(30), (owner, world, el) -> {
            if (sprung[0]) return;
            if (el % 10 == 0) particles(world, ParticleTypes.CRIT, at.add(0, 0.1, 0), 1, 0.3, 0.0);
            LivingEntity e = nearestFoe(owner, world, at, 1.8, new HashSet<>());
            if (e == null) return;
            sprung[0] = true;
            int d = isBig(e) ? rootT / 3 : rootT;
            fx(e, StatusEffects.SLOWNESS, 7, d);
            fx(e, StatusEffects.WEAKNESS, 2, d);
            MARKS.computeIfAbsent(owner.getUuid(), k -> new HashMap<>()).put(e.getUuid(), TICK + ticks(10));
            hurtP(world, owner, e, flat, frac, "Bear Trap");
            ring(world, ParticleTypes.CRIT, at.add(0, 0.3, 0), 2.0, 20);
            sound(world, at, SoundEvents.BLOCK_CHAIN_BREAK, 1.5f, 0.6f);
        }, () -> { });
        return true;
    }

    private static boolean mkLongShot(LivingEntity o, ServerWorld w, Scale s) {
        double p = s.p;
        int ls = skill(o, "longshot");
        LivingEntity t = lookTarget(o, w, 110);
        if (t == null) {
            bar(o, "No target in sight.", Formatting.RED);
            return false;
        }
        double dist = o.getEyePos().distanceTo(mid(t));
        boolean marked = isMarked(o.getUuid(), t.getUuid());
        double mult = (1.0 + Math.min(1.0, dist / 60.0) * 0.8) * (marked ? 1.3 : 1.0);
        line(w, ParticleTypes.END_ROD, o.getEyePos().add(0, -0.2, 0), mid(t), 0.8);
        hurtP(w, o, t, lerp(40, 300, p) * (1.0 + 0.15 * ls) * mult, lerp(0.04, 0.12, p) * mult, "Long Shot");
        MARKS.computeIfAbsent(o.getUuid(), k -> new HashMap<>()).put(t.getUuid(), TICK + 100);
        sound(w, pos(o), SoundEvents.ENTITY_FIREWORK_ROCKET_BLAST, 1.5f, 0.8f);
        sound(w, pos(t), SoundEvents.ENTITY_ARROW_HIT_PLAYER, 1.0f, 0.6f);
        if (!t.isAlive()) {
            readyArr(o.getUuid())[slotOf(Power.MARK, "Long Shot")] = TICK + 40;
            bar(o, "Clean kill: Long Shot nearly ready.", Formatting.GOLD);
        }
        return true;
    }

    private static boolean mkBounty(LivingEntity o, ServerWorld w, Scale s) {
        double p = s.p;
        LivingEntity best = null;
        for (LivingEntity e : foes(o, w, lerp(30, 45, p))) if (best == null || e.getMaxHealth() > best.getMaxHealth()) best = e;
        if (best == null) {
            bar(o, "No bounty worth placing.", Formatting.RED);
            return false;
        }
        final LivingEntity t = best;
        int dur = ticks(lerp(10, 16, p));
        brandTarget(o, t, 1.3 + 0.3 * p, dur);
        MARKS.computeIfAbsent(o.getUuid(), k -> new HashMap<>()).put(t.getUuid(), TICK + dur);
        alert(t, o, "Bounty");
        bar(o, "A bounty is placed on " + t.getName().getString() + ".", Formatting.GOLD);
        boolean[] paid = {false};
        startActive(o, w, "Bounty", dur, (owner, world, el) -> {
            if (t.isAlive()) {
                if (el % 10 == 0) particles(world, ParticleTypes.CRIT, mid(t).add(0, t.getHeight() * 0.5 + 0.3, 0), 4, 0.2, 0.05);
                return;
            }
            if (paid[0]) return;
            paid[0] = true;
            owner.heal((float) (owner.getMaxHealth() * 0.25));
            long[] r = readyArr(owner.getUuid());
            for (int i = 0; i < r.length; i++) if (r[i] > TICK) r[i] = TICK + (r[i] - TICK) / 2;
            bar(owner, "Bounty collected!", Formatting.GOLD);
            sound(world, pos(owner), SoundEvents.ENTITY_PLAYER_LEVELUP, 1.2f, 1.4f);
        }, () -> { });
        return true;
    }

    // ---- SURGE
    private static boolean sgArc(LivingEntity o, ServerWorld w, Scale s) {
        double p = s.p;
        Vec3d look = o.getRotationVec(1.0F);
        int n = 0;
        for (LivingEntity e : foes(o, w, lerp(9, 14, p))) {
            Vec3d rel = mid(e).subtract(o.getEyePos());
            if (rel.normalize().dotProduct(look) < 0.4) continue;
            n++;
            zap(w, o.getEyePos().add(0, -0.3, 0), mid(e));
            hurtP(w, o, e, lerp(8, 70, p) * sgBoost(o), 0.02, "Arc Flash");
            fx(e, StatusEffects.BLINDNESS, 1, ticks(2));
            fx(e, StatusEffects.SLOWNESS, 5, ticks(lerp(1.5, 2.5, p)));
            pushAway(e, pos(o), 0.5);
        }
        if (n == 0) {
            bar(o, "No enemies in front of you.", Formatting.RED);
            return false;
        }
        particles(w, ParticleTypes.END_ROD, o.getEyePos().add(look.multiply(3)), 40, 1.5, 0.2);
        sound(w, pos(o), SoundEvents.ENTITY_LIGHTNING_BOLT_IMPACT, 0.9f, 2.0f);
        return true;
    }

    private static boolean sgCapacitor(LivingEntity o, ServerWorld w, Scale s) {
        double p = s.p;
        float[] last = {o.getHealth()};
        double[] stored = {0};
        bar(o, "Capacitor charging: damage you take is halved and stored.", Formatting.YELLOW);
        startActive(o, w, "Capacitor", ticks(lerp(7, 10, p)), (owner, world, el) -> {
            float drop = last[0] - owner.getHealth();
            if (drop > 0.01f) {
                stored[0] += drop;
                owner.heal(drop * 0.5f);
            }
            last[0] = owner.getHealth();
            if (el % 4 == 0) particles(world, ParticleTypes.ELECTRIC_SPARK, mid(owner), 6, 0.5, 0.1);
        }, () -> {
            double dmg = Math.min(stored[0] * 1.5 + lerp(10, 80, p) * 0.5, lerp(150, 700, p)) * sgBoost(o);
            double r = lerp(6, 10, p);
            for (LivingEntity e : foesAt(o, w, pos(o), r)) {
                zap(w, mid(o), mid(e));
                hurt(w, o, e, dmg, "Capacitor");
                pushAway(e, pos(o), 0.9);
            }
            ring(w, ParticleTypes.ELECTRIC_SPARK, pos(o).add(0, 0.5, 0), r, 40);
            sound(w, pos(o), SoundEvents.ENTITY_LIGHTNING_BOLT_THUNDER, 1.0f, 1.4f);
        });
        return true;
    }

    private static boolean sgLeap(LivingEntity o, ServerWorld w, Scale s) {
        double p = s.p;
        int lp = skill(o, "leap");
        Vec3d look = o.getRotationVec(1.0F);
        launch(o, new Vec3d(look.x * 1.4, 1.5, look.z * 1.4));
        fx(o, StatusEffects.RESISTANCE, 5, ticks(3));
        double flat = lerp(20, 150, p) * (1.0 + 0.15 * lp) * sgBoost(o);
        double r = lerp(5, 8, p);
        boolean[] landed = {false};
        Runnable shock = () -> {
            if (landed[0]) return;
            landed[0] = true;
            for (LivingEntity e : foesAt(o, w, pos(o), r)) {
                zap(w, pos(o).add(0, 1, 0), mid(e));
                hurt(w, o, e, flat, "Thunder Leap");
                fx(e, StatusEffects.SLOWNESS, 4, ticks(2));
                pushAway(e, pos(o), 1.0);
            }
            ring(w, ParticleTypes.ELECTRIC_SPARK, pos(o).add(0, 0.4, 0), r, 40);
            sound(w, pos(o), SoundEvents.ENTITY_LIGHTNING_BOLT_THUNDER, 1.2f, 1.2f);
        };
        sound(w, pos(o), SoundEvents.ENTITY_LIGHTNING_BOLT_IMPACT, 1.2f, 1.6f);
        startActive(o, w, "Thunder Leap", ticks(3), (owner, world, el) -> {
            particles(world, ParticleTypes.ELECTRIC_SPARK, mid(owner), 8, 0.4, 0.1);
            if (landed[0]) return;
            if (el >= 4 && owner.isSneaking()) launch(owner, new Vec3d(0, -2.4, 0));
            if (el >= 6 && owner.isOnGround()) shock.run();
        }, shock);
        return true;
    }

    private static boolean isTough(LivingEntity e) {
        return !(e instanceof PlayerEntity) && (isBig(e) || e.getMaxHealth() > 100f);
    }

    // ---------------------------------------------------------- gesture selection
    private static final class GState {
        float prevYaw, prevPitch;
        boolean moving;
        float startYaw, startPitch, peak;
        long startTick;
        int calm, stillTicks;
        long sneakSince = -1;
        long lockUntil;
        int lastDir = -1;
        long recoverUntil;
    }

    private static final Map<UUID, GState> GEST = new HashMap<>();
    /** After a flick-selection, shift + right-click casts the chosen ability until shift is released. */
    private static final Set<UUID> GLOCK = new HashSet<>();
    private static final Set<UUID> GEST_HINTED = new HashSet<>();
    // 8 directions, 0 = right, counter-clockwise: right, up-right, up, up-left, left, down-left, down, down-right
    private static final int[] DIR_SLOT = {3, 2, 1, 8, 7, 6, 5, 4};
    private static final String[] DIR_NAME = {"right", "up-right", "up", "up-left", "left", "down-left", "down", "down-right"};

    /**
     * A flick is a complete gesture: the camera rests, makes one quick straight move, then rests again.
     * The choice is made when the camera settles, from how far and which way it went.
     * Small flick (about 20 to 45 degrees): one of 8 directions = abilities 1 to 8.
     * Big flick straight up or down (over about 55 degrees): ability 9 or 10.
     * Anything in between, anything slow, anything curved or any pan after the camera was already moving is ignored.
     */
    private static void tickGestures(MinecraftServer server) {
        for (ServerPlayerEntity sp : server.getPlayerManager().getPlayerList()) {
            Power pw = getPower(sp);
            UUID id = sp.getUuid();
            if (pw == null || !sp.isAlive() || Boolean.TRUE.equals(sp.getAttached(GEST_OFF_ATTACHMENT))
                    || (!sp.getMainHandStack().isOf(pw.item) && !sp.getOffHandStack().isOf(pw.item))) {
                GEST.remove(id);
                GLOCK.remove(id);
                continue;
            }
            GState g = GEST.get(id);
            float yaw = sp.getYaw();
            float pitch = sp.getPitch();
            if (g == null) {
                g = new GState();
                g.prevYaw = yaw;
                g.prevPitch = pitch;
                GEST.put(id, g);
                continue;
            }
            float oldYaw = g.prevYaw;
            float oldPitch = g.prevPitch;
            float ty = net.minecraft.util.math.MathHelper.wrapDegrees(yaw - oldYaw);
            float tp = pitch - oldPitch;
            float speed = (float) Math.hypot(ty, tp);
            g.prevYaw = yaw;
            g.prevPitch = pitch;
            if (!sp.isSneaking()) {
                g.sneakSince = -1;
                g.moving = false;
                g.stillTicks = 0;
                GLOCK.remove(id);
                continue;
            }
            if (g.sneakSince < 0) {
                g.sneakSince = TICK;
                if (GEST_HINTED.add(id)) {
                    sp.sendMessage(Text.literal("Tip: hold SNEAK, rest the camera a moment, then give it ONE quick straight flick to pick an ability (small flick = abilities 1-8 by direction, big flick up/down = 9/10). Right-click casts. /power gestures shows the map, /power mode switches to the classic way.").formatted(Formatting.DARK_AQUA, Formatting.ITALIC), false);
                }
            }
            boolean armed = TICK - g.sneakSince >= 6 && TICK >= g.lockUntil;
            if (!g.moving) {
                if (speed < 1.5f) {
                    g.stillTicks++;
                } else {
                    if (speed >= 3f && armed && g.stillTicks >= 4) {
                        g.moving = true;
                        g.startYaw = oldYaw;
                        g.startPitch = oldPitch;
                        g.startTick = TICK;
                        g.peak = speed;
                        g.calm = 0;
                    }
                    g.stillTicks = 0;
                }
                continue;
            }
            g.peak = Math.max(g.peak, speed);
            g.calm = speed < 1.5f ? g.calm + 1 : 0;
            if (g.calm < 2) {
                if (TICK - g.startTick > 10) {   // too slow to be a flick: it is a pan
                    g.moving = false;
                    g.stillTicks = 0;
                }
                continue;
            }
            // the flick is over: classify it
            g.moving = false;
            g.stillTicks = 2;
            if (g.peak < 6f || TICK - g.startTick > 9) continue;
            float dy = net.minecraft.util.math.MathHelper.wrapDegrees(yaw - g.startYaw);
            float dp = pitch - g.startPitch;
            double mag = Math.hypot(dy, dp);
            if (mag < 20.0 || (mag >= 46.0 && mag < 56.0)) continue;
            double ang = Math.toDegrees(Math.atan2(-dp, dy));
            double rem = ((ang + 22.5) % 45.0 + 45.0) % 45.0;
            if (Math.min(rem, 45.0 - rem) < 4.0) continue;   // too close to the line between two directions
            int k = (int) Math.floor((ang + 22.5) / 45.0);
            k = ((k % 8) + 8) % 8;
            boolean big = mag >= 56.0;
            if (big && k != 2 && k != 6) continue;
            // turning back toward your enemy is a flick the other way: it never picks anything
            if (TICK < g.recoverUntil && g.lastDir >= 0) {
                int diff = ((k - g.lastDir) % 8 + 8) % 8;
                if (diff >= 2 && diff <= 6) {
                    g.recoverUntil = TICK + 20;
                    continue;
                }
            }
            int num = big ? (k == 2 ? 9 : 10) : DIR_SLOT[k];
            g.lastDir = k;
            g.recoverUntil = TICK + 20;
            g.lockUntil = TICK + 6;
            selectByNumber(sp, pw, num, (big ? "big " : "") + DIR_NAME[k]);
        }
    }

    private static void selectByNumber(ServerPlayerEntity sp, Power pw, int n, String label) {
        List<Ability> kit = KITS.get(pw);
        if (n > kit.size()) {
            bar(sp, "(" + label + ") There is no ability " + n + ".", Formatting.GRAY);
            return;
        }
        Ability a = kit.get(n - 1);
        List<Ability> list = unlocked(pw, scaleFor(sp));
        int idx = list.indexOf(a);
        if (idx < 0) {
            bar(sp, "(" + label + ") " + a.name() + " (ability " + n + ") unlocks on day " + a.day() + ".", Formatting.GRAY);
            return;
        }
        int cur = Math.min(SELECTED.getOrDefault(sp.getUuid(), 0), list.size() - 1);
        if (cur != idx) LAST_SEL.put(sp.getUuid(), cur);
        SELECTED.put(sp.getUuid(), idx);
        GLOCK.add(sp.getUuid());
        sound((ServerWorld) sp.getEntityWorld(), pos(sp), SoundEvents.BLOCK_NOTE_BLOCK_HAT.value(), 0.5f, 1.0f + 0.08f * n);
        announceSelection(sp, list, idx);
    }

    private static int abNum(Power pw, Ability a) {
        return KITS.get(pw).indexOf(a) + 1;
    }

    private static MutableText hudAb(ServerPlayerEntity sp, Power pw, Ability a, boolean sel) {
        long cd = readyArr(sp.getUuid())[KITS.get(pw).indexOf(a)] - TICK;
        String lab = abNum(pw, a) + " " + shortName(dispName(sp, a)) + (cd > 0 ? " " + fmt(cd) : "");
        if (sel) return Text.literal("[" + lab + "]").formatted(Formatting.GOLD, Formatting.BOLD);
        return Text.literal(lab).formatted(cd > 0 ? Formatting.RED : Formatting.GREEN);
    }

    private static final String[] GESTURE_NAMES = {"flick up", "flick up-right", "flick right", "flick down-right", "flick down",
            "flick down-left", "flick left", "flick up-left", "BIG flick up", "BIG flick down"};

    private static void sendAbilityNumbers(ServerPlayerEntity p, Power pw) {
        Scale s = scaleFor(p);
        p.sendMessage(Text.literal("=== Your abilities: the number is the same in the HUD, the menu and the flick gestures ===").formatted(Formatting.GOLD, Formatting.BOLD), false);
        List<Ability> kit = KITS.get(pw);
        for (int i = 0; i < kit.size(); i++) {
            Ability a = kit.get(i);
            boolean open = s.day >= a.day();
            String need = SKILL_GATED.get(a.name());
            String line = "  " + (i + 1) + ". " + a.name() + "   (" + (i < GESTURE_NAMES.length ? GESTURE_NAMES[i] : "menu only") + ")"
                    + (open ? "" : "   unlocks day " + a.day()) + (need == null ? "" : "   needs the " + need + " skill");
            p.sendMessage(Text.literal(line).formatted(open ? Formatting.AQUA : Formatting.DARK_GRAY), false);
        }
        p.sendMessage(Text.literal("Hold sneak and flick the camera to pick one (see /power gestures). /power numbers shows this list again.").formatted(Formatting.GRAY), false);
    }

    private static int maxSkillsCommand(ServerCommandSource src) throws CommandSyntaxException {
        ServerPlayerEntity p = src.getPlayerOrThrow();
        Power pw = getPower(p);
        if (pw == null) return 0;
        Map<String, Integer> m = new HashMap<>();
        List<String> nodes = Arrays.asList(NODES);
        for (String node : treeOf(pw)) {
            int idx = nodes.indexOf(node);
            if (idx >= 0) m.put(node, NODE_MAX[idx]);
        }
        saveSkills(p, m);
        src.sendFeedback(() -> Text.literal("TEST MODE: every skill for your power is now at max level (" + m.size() + " skills). A Nether Star refunds them.").formatted(Formatting.LIGHT_PURPLE), false);
        return 1;
    }

    private static int gesturesCommand(ServerCommandSource src) throws CommandSyntaxException {
        ServerPlayerEntity p = src.getPlayerOrThrow();
        boolean off = Boolean.TRUE.equals(p.getAttached(GEST_OFF_ATTACHMENT));
        p.setAttached(GEST_OFF_ATTACHMENT, !off);
        p.sendMessage(Text.literal(off ? "FLICK mode: hold sneak and flick the camera to pick, sneak + right-click cycles your quick bar."
                : "CLASSIC mode: sneak + right-click = next ability, look down = previous, look up = last used. Flicks are off.")
                .formatted(off ? Formatting.GREEN : Formatting.GOLD), false);
        p.sendMessage(Text.literal("(Run /power mode again to switch back.)").formatted(Formatting.GRAY), false);
        if (off) {
            p.sendMessage(Text.literal("With your trigger item in hand: HOLD sneak for a moment, keep the camera still, then give it ONE quick straight flick in a direction (about 20 to 45 degrees). Then right-click to cast (still holding sneak), or let go and carry on.").formatted(Formatting.GRAY), false);
            String[] rows = {"up", "up-right", "right", "down-right", "down", "down-left", "left", "up-left"};
            for (int i = 0; i < 8; i++) p.sendMessage(Text.literal("  Flick " + rows[i] + " = ability " + (i + 1)).formatted(Formatting.AQUA), false);
            p.sendMessage(Text.literal("  BIG flick (more than about 55 degrees) straight up = ability 9, straight down = ability 10").formatted(Formatting.AQUA), false);
            p.sendMessage(Text.literal("  A flick is one quick straight move between two rests. Slow pans and in-between sizes do nothing.").formatted(Formatting.GRAY), false);
            p.sendMessage(Text.literal("  Turning back toward your enemy afterwards never picks anything: the return flick is ignored.").formatted(Formatting.GRAY), false);
            p.sendMessage(Text.literal("Numbers match the ability menu. It never triggers unless you are holding sneak.").formatted(Formatting.GRAY), false);
        }
        return 1;
    }

    // ---------------------------------------------------------- Rewind: Pocket Dimension
    private static final class Pocketed {
        final EntityType<?> type;
        final Text name;
        final double hpFrac;
        final double weight;
        final BossInfo boss;

        Pocketed(EntityType<?> type, Text name, double hpFrac, double weight, BossInfo boss) {
            this.type = type;
            this.name = name;
            this.hpFrac = hpFrac;
            this.weight = weight;
            this.boss = boss;
        }
    }

    private static final Map<UUID, List<Pocketed>> POCKET = new HashMap<>();
    private static final Set<UUID> POCKET_REL = new HashSet<>();

    /** 0 = unburdened, near 1 = almost entirely crippled. Depends on the total health you are holding. */
    private static double pocketBurden(UUID id, double p) {
        List<Pocketed> l = POCKET.get(id);
        if (l == null || l.isEmpty()) return 0.0;
        double sum = 0.0;
        for (Pocketed pk : l) sum += pk.weight;
        return 1.0 - Math.exp(-sum / lerp(260, 650, p));
    }

    private static boolean pocketable(LivingEntity e) {
        if (!(e instanceof MobEntity) || !e.isAlive() || e instanceof PlayerEntity) return false;
        if (e.getCommandTags().contains(FINAL_TAG) || e.getCommandTags().contains("dp_castle")) return false;
        if (e.getType() == EntityType.ENDER_DRAGON) return false;
        if (ALLY_TO_OWNER.containsKey(e.getUuid())) return false;
        return !e.hasPassengers() && e.getVehicle() == null;
    }

    private static boolean rwPocket(LivingEntity o, ServerWorld w, Scale s) {
        UUID id = o.getUuid();
        List<Pocketed> held = POCKET.get(id);
        if (held != null && !held.isEmpty()) {
            pocketRelease(o, w);
            POCKET_REL.add(id);
            return true;
        }
        double p = s.p;
        LivingEntity t = lookTarget(o, w, lerp(18, 32, p));
        if (t == null) {
            bar(o, "Look at an enemy to pull it into the pocket.", Formatting.RED);
            return false;
        }
        if (!pocketable(t)) {
            bar(o, "That cannot be held in a pocket dimension.", Formatting.RED);
            return false;
        }
        int max = lerpI(1, 4, p);
        List<LivingEntity> picks = new ArrayList<>();
        picks.add(t);
        for (LivingEntity e : foesAt(o, w, pos(t), lerp(3, 6, p))) {
            if (picks.size() >= max) break;
            if (e != t && pocketable(e)) picks.add(e);
        }
        List<Pocketed> store = new ArrayList<>();
        for (LivingEntity e : picks) {
            store.add(new Pocketed(e.getType(), e.getCustomName(), Math.max(0.05, e.getHealth() / e.getMaxHealth()), effMax(e), BOSSES.get(e.getUuid())));
            particles(w, ParticleTypes.REVERSE_PORTAL, mid(e), 40, 0.5, 0.2);
            line(w, ParticleTypes.PORTAL, mid(e), mid(o), 0.6);
            e.discard();
        }
        POCKET.put(id, store);
        sound(w, pos(o), SoundEvents.BLOCK_END_PORTAL_SPAWN, 0.8f, 1.8f);
        bar(o, "Pocketed " + store.size() + ". Burden " + Math.round(pocketBurden(id, p) * 100) + "%. Use it again to release.", Formatting.LIGHT_PURPLE);
        return true;
    }

    private static void pocketRelease(LivingEntity o, ServerWorld w) {
        List<Pocketed> list = POCKET.remove(o.getUuid());
        if (list == null || list.isEmpty()) return;
        Vec3d base = pos(o).add(o.getRotationVec(1.0F).multiply(3.0));
        int i = 0;
        for (Pocketed pk : list) {
            Vec3d at = base.add(Math.cos(i * 2.4) * 1.8, 0, Math.sin(i * 2.4) * 1.8);
            i++;
            MobEntity m = null;
            if (pk.boss != null) {
                m = spawnBoss(w, pk.boss.pw(), at, pk.boss.day(), pk.boss.structure());
                if (m != null && pk.name != null) m.setCustomName(pk.name);
            } else {
                Entity ne = pk.type.create(w, SpawnReason.MOB_SUMMONED);
                if (ne instanceof MobEntity mm) {
                    mm.setPosition(at.x, at.y, at.z);
                    if (pk.name != null) mm.setCustomName(pk.name);
                    w.spawnEntity(mm);
                    m = mm;
                }
            }
            if (m == null) continue;
            m.setHealth((float) Math.max(1.0, m.getMaxHealth() * pk.hpFrac));
            if (o.isAlive()) m.setTarget(o);
            particles(w, ParticleTypes.REVERSE_PORTAL, mid(m), 40, 0.5, 0.2);
        }
        sound(w, pos(o), SoundEvents.ENTITY_ENDERMAN_TELEPORT, 1.2f, 0.6f);
        if (o instanceof ServerPlayerEntity sp) bar(sp, "The pocket opens. Everything pours out.", Formatting.LIGHT_PURPLE);
    }

    private static void tickPocket(MinecraftServer server) {
        if (POCKET.isEmpty()) return;
        for (UUID id : new ArrayList<>(POCKET.keySet())) {
            ServerPlayerEntity sp = server.getPlayerManager().getPlayer(id);
            if (sp == null) {
                POCKET.remove(id);
                continue;
            }
            if (!sp.isAlive() || getPower(sp) != Power.REWIND) {
                pocketRelease(sp, (ServerWorld) sp.getEntityWorld());
                continue;
            }
            double b = pocketBurden(id, scaleFor(sp).p);
            if (b < 0.04) continue;
            fx(sp, StatusEffects.SLOWNESS, (int) Math.ceil(b * 6.0), 60);
            fx(sp, StatusEffects.WEAKNESS, (int) Math.ceil(b * 4.0), 60);
            if (b > 0.3) fx(sp, StatusEffects.MINING_FATIGUE, (int) Math.ceil(b * 3.0), 60);
        }
    }

    // ---------------------------------------------------------- boss bar sweep
    private static void sweepBossBars(MinecraftServer server) {
        sweepBars(server, BOSS_BARS, 60.0);
        sweepBars(server, FINAL_BARS, 100.0);
    }

    private static void sweepBars(MinecraftServer server, Map<UUID, ServerBossBar> bars, double range) {
        for (UUID id : new ArrayList<>(bars.keySet())) {
            ServerBossBar b = bars.get(id);
            Entity e = findEntity(server, id);
            if (b == null) continue;
            if (e == null || !e.isAlive()) {
                b.clearPlayers();
                bars.remove(id);
                continue;
            }
            for (ServerPlayerEntity sp : new ArrayList<>(b.getPlayers())) {
                if (!sp.isAlive() || sp.isRemoved() || sp.getEntityWorld() != e.getEntityWorld() || sp.squaredDistanceTo(e) > range * range) {
                    b.removePlayer(sp);
                }
            }
        }
    }

    // ---------------------------------------------------------- menu for switching abilities
    private static List<String> wrapText(String s, int width) {
        List<String> out = new ArrayList<>();
        StringBuilder cur = new StringBuilder();
        for (String word : s.split(" ")) {
            if (cur.length() + word.length() + 1 > width && cur.length() > 0) {
                out.add(cur.toString());
                cur.setLength(0);
            }
            if (cur.length() > 0) cur.append(' ');
            cur.append(word);
        }
        if (cur.length() > 0) out.add(cur.toString());
        return out;
    }

    private static boolean isReady(ServerPlayerEntity p, Power pw, Ability a) {
        String need = SKILL_GATED.get(a.name());
        if (need != null && skill(p, need) < 1) return false;
        return readyArr(p.getUuid())[KITS.get(pw).indexOf(a)] - TICK <= 0;
    }

    private static Text plain(String s, Formatting f) {
        return Text.literal(s).formatted(f).styled(st -> st.withItalic(false));
    }

    private static int menuCommand(ServerCommandSource src) throws CommandSyntaxException {
        ServerPlayerEntity p = src.getPlayerOrThrow();
        Power pw = getPower(p);
        if (pw == null) {
            src.sendError(Text.literal("You do not have a power yet."));
            return 0;
        }
        List<Ability> list = unlocked(pw, scaleSrc(src));
        int cur = Math.min(SELECTED.getOrDefault(p.getUuid(), 0), list.size() - 1);
        SimpleInventory inv = new SimpleInventory(27);
        for (int i = 0; i < 27; i++) {
            ItemStack g = new ItemStack(Items.GRAY_STAINED_GLASS_PANE);
            g.set(DataComponentTypes.CUSTOM_NAME, Text.literal(" "));
            inv.setStack(i, g);
        }
        ItemStack help = new ItemStack(Items.PAPER);
        help.set(DataComponentTypes.CUSTOM_NAME, plain("Pick an ability", Formatting.AQUA));
        help.set(DataComponentTypes.LORE, new LoreComponent(List.of(
                plain("Click one to select it.", Formatting.GRAY),
                plain("Gold star = selected, red = cooling down.", Formatting.GRAY),
                plain("RIGHT-click: add/remove from your quick bar (max 5).", Formatting.AQUA),
                plain("In combat: sneak + right-click = next quick slot,", Formatting.DARK_GRAY),
                plain("look down = COMBO mode (fires what is ready),", Formatting.DARK_GRAY),
                plain("look up = whole list, mid-air = next ready one.", Formatting.DARK_GRAY),
                plain("FLICK: hold sneak, small camera flick = ability 1-10 (/power gestures).", Formatting.LIGHT_PURPLE))));
        inv.setStack(4, help);
        for (int i = 0; i < list.size() && i < 18; i++) {
            Ability a = list.get(i);
            long cd = readyArr(p.getUuid())[KITS.get(pw).indexOf(a)] - TICK;
            ItemStack it;
            if (i == cur) it = new ItemStack(Items.NETHER_STAR);
            else if (cd > 0) it = new ItemStack(Items.RED_STAINED_GLASS_PANE);
            else it = new ItemStack(pw.item);
            it.set(DataComponentTypes.CUSTOM_NAME, plain(abNum(pw, a) + ". " + (quickIndex(p, pw, a) >= 0 ? "[Q" + (quickIndex(p, pw, a) + 1) + "] " : "") + dispName(p, a), i == cur ? Formatting.GOLD : (cd > 0 ? Formatting.RED : Formatting.GREEN)));
            List<Text> lore = new ArrayList<>();
            lore.add(plain(i == cur ? "SELECTED" : (cd > 0 ? "Cooldown " + fmt(cd) : "READY"), i == cur ? Formatting.YELLOW : (cd > 0 ? Formatting.RED : Formatting.GREEN)));
            for (String line : wrapText(a.desc(), 34)) lore.add(plain(line, Formatting.GRAY));
            lore.add(plain("Right-click: quick bar on/off", Formatting.DARK_AQUA));
            it.set(DataComponentTypes.LORE, new LoreComponent(lore));
            inv.setStack(9 + i, it);
        }
        final int count = Math.min(list.size(), 18);
        p.openHandledScreen(new SimpleNamedScreenHandlerFactory((syncId, pinv, pl) ->
                new GenericContainerScreenHandler(ScreenHandlerType.GENERIC_9X3, syncId, pinv, inv, 3) {
                    @Override
                    public void onSlotClick(int slotIndex, int button, SlotActionType actionType, PlayerEntity player) {
                        int idx = slotIndex - 9;
                        if (idx < 0 || idx >= count) return;
                        if (player instanceof ServerPlayerEntity sp) {
                            Power pp = getPower(sp);
                            if (pp == null) return;
                            List<Ability> l2 = unlocked(pp, scaleFor(sp));
                            if (idx >= l2.size()) return;
                            if (button == 1) {
                                toggleQuick(sp, l2.get(idx).name());
                                sp.closeHandledScreen();
                                sp.sendMessage(click(Text.literal("Quick bar updated. [Show it]").formatted(Formatting.GOLD), "/power quick"), false);
                                return;
                            }
                            LAST_SEL.put(sp.getUuid(), Math.min(SELECTED.getOrDefault(sp.getUuid(), 0), l2.size() - 1));
                            SELECTED.put(sp.getUuid(), idx);
                            sp.closeHandledScreen();
                            announceSelection(sp, l2, idx);
                            sp.sendMessage(Text.literal("Selected " + l2.get(idx).name() + ".").formatted(Formatting.GOLD), false);
                        }
                    }

                    @Override
                    public ItemStack quickMove(PlayerEntity player, int slot) {
                        return ItemStack.EMPTY;
                    }
                }, Text.literal(pw.display + " - choose an ability")));
        return 1;
    }

    // ---------------------------------------------------------- more easter eggs
    private static final String[] TAUNTS = {
            "Oh, a visitor. Mind the bubbles.",
            "I was napping. Rude.",
            "Is that all? I've seen tadpoles hit harder.",
            "My coral garden took centuries. Don't step on it.",
            "Fun fact: I'm the cutest thing here. This is not up for debate.",
            "You smell like zombie. Did you bring snacks?",
            "Blink all you like. I'm already here.",
            "Heavy, am I? I prefer 'dense with charm'.",
            "Drain me? I'm mostly water, friend.",
            "Careful. I borrowed this one from your neighbours.",
            "Okay. Okay! You're actually good. Don't tell the others.",
            "Last bubble. Make it count."};

    private static final String[] SUFFIXES = {" the Unbothered", " the Mildly Annoyed", " Esq.", " the Third", " of Questionable Intent",
            " the Well-Rested", " (Allegedly)", " the Magnificent", " who Forgot Their Lunch", " the Snackable"};

    private static void mulAttr(MobEntity m, RegistryEntry<net.minecraft.entity.attribute.EntityAttribute> a, double k) {
        EntityAttributeInstance i = m.getAttributeInstance(a);
        if (i != null) i.setBaseValue(i.getBaseValue() * k);
    }

    private static void addAttr(MobEntity m, RegistryEntry<net.minecraft.entity.attribute.EntityAttribute> a, double v) {
        EntityAttributeInstance i = m.getAttributeInstance(a);
        if (i != null) i.setBaseValue(i.getBaseValue() + v);
    }

    /** Rarely gives a boss a silly title and a bonus that matches it. Returns the title text (or ""). */
    private static String applyTitle(MobEntity m) {
        if (ThreadLocalRandom.current().nextInt(33) != 0) return "";
        int i = ThreadLocalRandom.current().nextInt(SUFFIXES.length);
        switch (i) {
            case 0 -> { // the Unbothered: cannot be pushed around
                setAttr(m, EntityAttributes.KNOCKBACK_RESISTANCE, 1.0);
                fx(m, StatusEffects.RESISTANCE, 0, StatusEffectInstance.INFINITE);
            }
            case 1 -> { // the Mildly Annoyed: hits harder and moves faster
                mulAttr(m, EntityAttributes.ATTACK_DAMAGE, 1.5);
                mulAttr(m, EntityAttributes.MOVEMENT_SPEED, 1.15);
            }
            case 2 -> addAttr(m, EntityAttributes.ARMOR, 8); // Esq.: well armoured
            case 3 -> mulAttr(m, EntityAttributes.MAX_HEALTH, 1.5); // the Third: three times the stubborn
            case 4 -> mulAttr(m, EntityAttributes.MOVEMENT_SPEED, 1.3); // Questionable Intent: shifty and fast
            case 5 -> fx(m, StatusEffects.REGENERATION, 1, StatusEffectInstance.INFINITE); // the Well-Rested
            case 6 -> fx(m, StatusEffects.ABSORPTION, 4, StatusEffectInstance.INFINITE); // (Allegedly): allegedly hard to hurt
            case 7 -> { // the Magnificent
                mulAttr(m, EntityAttributes.MAX_HEALTH, 1.3);
                addAttr(m, EntityAttributes.ARMOR, 4);
            }
            case 8 -> { // who Forgot Their Lunch: hungry and cranky
                mulAttr(m, EntityAttributes.ATTACK_DAMAGE, 1.5);
                mulAttr(m, EntityAttributes.MOVEMENT_SPEED, 1.1);
            }
            default -> { // the Snackable: frail, but drops extra goodies
                mulAttr(m, EntityAttributes.MAX_HEALTH, 0.75);
                m.addCommandTag("dp_snack");
            }
        }
        return SUFFIXES[i];
    }

    private static final String[] LAST_WORDS = {"Tell my minions... nothing, they never listen.", "Worth it.", "I regret nothing. Except that.",
            "Good fight.", "Was it the cooldowns? It was the cooldowns.", "Archive that clip.", "Not like this... well, a little like this.",
            "Dibs on the trophy.", "Rematch? ...Maybe not.", "Remember me as taller."};

    private static void bossLastWords(ServerWorld w, LivingEntity boss) {
        if (boss.getCommandTags().contains("dp_snack")) {
            w.spawnEntity(new ItemEntity(w, boss.getX(), boss.getY() + 0.5, boss.getZ(), new ItemStack(Items.GOLDEN_APPLE, 3)));
            w.spawnEntity(new ItemEntity(w, boss.getX(), boss.getY() + 0.5, boss.getZ(), new ItemStack(Items.COOKED_BEEF, 16)));
        }
        if (ThreadLocalRandom.current().nextInt(4) != 0) return;
        String line = LAST_WORDS[ThreadLocalRandom.current().nextInt(LAST_WORDS.length)];
        for (ServerPlayerEntity sp : w.getPlayers()) {
            if (sp.squaredDistanceTo(boss) < 50 * 50) {
                sp.sendMessage(Text.literal("<" + boss.getName().getString() + "> " + line).formatted(Formatting.GRAY, Formatting.ITALIC), false);
            }
        }
    }

    // ---------------------------------------------------------- secret chambers
    private static final String[] SECRET_NAMES = {"Fisherman's Stash", "Music Room", "Armory", "Wizard's Study", "Mace Vault",
            "Dragon's Gift", "Treasure Hoard", "Pet Shop", "Gardener's Closet"};

    private static final String[][] SECRET_NOTES = {
            {"The fisherman's note", "Caught a blue one once. It looked at me.", "It was not impressed.", "Hint: the big one ignores fire. Don't bother lighting it."},
            {"Sheet music, slightly damp", "Twelve verses, one for each twelfth of its health.", "Hint: each phase borrows a different power."},
            {"A dented shield tag", "Armor shrinks boss hits by up to 60%.", "Hint: wear your best, and keep a totem in the offhand."},
            {"A wizard's scribble", "Percent attacks count its health as 300 only.", "Hint: raw damage is how you win. Stack it."},
            {"A heavy, dusty ticket", "Nothing falls faster than a bad plan.", "Hint: it can't be everywhere at once. Be somewhere else."},
            {"A scorched postcard", "Wish you were here. (The dragon is fine.)", "Hint: Time Stop works on it too."},
            {"A greedy receipt", "Paid in full. By someone else.", "Hint: there is more loot in the great rooms than you think."},
            {"A tiny adoption form", "Tropical fish make friends. Try it on a big blue friend.", "Hint: be gentle. It likes belly... bubbles."},
            {"A damp garden journal", "Moss grows best near the secret doors.", "Hint: cracked bricks never lie."}};

    private static ItemStack secretNote(int n) {
        String[] d = SECRET_NOTES[n];
        ItemStack paper = new ItemStack(Items.PAPER);
        paper.set(DataComponentTypes.CUSTOM_NAME, plain(d[0], Formatting.AQUA));
        List<Text> lore = new ArrayList<>();
        for (int i = 1; i < d.length; i++) lore.add(plain(d[i], i == d.length - 1 ? Formatting.YELLOW : Formatting.GRAY));
        paper.set(DataComponentTypes.LORE, new LoreComponent(lore));
        return paper;
    }

    private static List<ItemStack> secretLoot(int n) {
        List<ItemStack> l = new ArrayList<>(switch (n) {
            case 0 -> List.of(new ItemStack(Items.AXOLOTL_BUCKET, 2), new ItemStack(Items.TROPICAL_FISH, 24), new ItemStack(Items.TROPICAL_FISH_BUCKET, 2), new ItemStack(Items.NAUTILUS_SHELL, 2), new ItemStack(Items.PRISMARINE_CRYSTALS, 16));
            case 1 -> List.of(new ItemStack(Items.MUSIC_DISC_CAT), new ItemStack(Items.MUSIC_DISC_CREATOR), new ItemStack(Items.MUSIC_DISC_PRECIPICE), new ItemStack(Items.MUSIC_DISC_OTHERSIDE), new ItemStack(Items.JUKEBOX), new ItemStack(Items.NOTE_BLOCK, 8));
            case 2 -> List.of(new ItemStack(Items.NETHERITE_CHESTPLATE), new ItemStack(Items.NETHERITE_SWORD), new ItemStack(Items.NETHERITE_UPGRADE_SMITHING_TEMPLATE, 2), new ItemStack(Items.SHIELD), new ItemStack(Items.TOTEM_OF_UNDYING));
            case 3 -> List.of(new ItemStack(Items.EXPERIENCE_BOTTLE, 48), new ItemStack(Items.ENCHANTING_TABLE), new ItemStack(Items.LAPIS_LAZULI, 48), new ItemStack(Items.BOOKSHELF, 8), new ItemStack(Items.BOOK, 16));
            case 4 -> List.of(new ItemStack(Items.MACE), new ItemStack(Items.WIND_CHARGE, 32), new ItemStack(Items.HEAVY_CORE), new ItemStack(Items.BREEZE_ROD, 8));
            case 5 -> List.of(new ItemStack(Items.DRAGON_HEAD), new ItemStack(Items.END_CRYSTAL, 4), new ItemStack(Items.DRAGON_BREATH, 4), new ItemStack(Items.ELYTRA), new ItemStack(Items.SHULKER_BOX));
            case 6 -> List.of(new ItemStack(Items.GOLD_BLOCK, 8), new ItemStack(Items.DIAMOND_BLOCK, 2), new ItemStack(Items.EMERALD_BLOCK, 2), new ItemStack(Items.ENCHANTED_GOLDEN_APPLE, 2), new ItemStack(Items.TOTEM_OF_UNDYING, 2), new ItemStack(Items.NETHERITE_INGOT, 4));
            case 7 -> List.of(new ItemStack(Items.NAME_TAG, 6), new ItemStack(Items.LEAD, 6), new ItemStack(Items.AXOLOTL_BUCKET), new ItemStack(Items.SADDLE), new ItemStack(Items.TROPICAL_FISH_BUCKET, 3));
            default -> List.of(new ItemStack(Items.FLOWERING_AZALEA, 4), new ItemStack(Items.SPORE_BLOSSOM, 4), new ItemStack(Items.MOSS_BLOCK, 32), new ItemStack(Items.BIG_DRIPLEAF, 8), new ItemStack(Items.GLOW_BERRIES, 16), new ItemStack(Items.BONE_MEAL, 64));
        });
        l.add(secretNote(n));
        return l;
    }

    private static void secrets(CastleJob j) {
        Block[] floors = {Blocks.PRISMARINE_BRICKS, Blocks.JUKEBOX, Blocks.POLISHED_DEEPSLATE, Blocks.LAPIS_BLOCK, Blocks.POLISHED_TUFF,
                Blocks.OBSIDIAN, Blocks.GOLD_BLOCK, Blocks.MOSS_BLOCK, Blocks.MOSS_BLOCK};
        for (int n = 0; n < 9; n++) {
            int k = n < 2 ? n : n + 1; // skip the slot at 90 degrees (great hall)
            double ang = Math.toRadians(18.0 + 36.0 * k);
            int cx = (int) Math.round(86 * Math.cos(ang)), cz = (int) Math.round(86 * Math.sin(ang));
            int fx = 0, fz = 0;
            if (Math.abs(cx) >= Math.abs(cz)) fx = cx > 0 ? 1 : -1;
            else fz = cz > 0 ? 1 : -1;
            for (int x = cx - 4; x <= cx + 4; x++) {
                for (int z = cz - 4; z <= cz + 4; z++) {
                    boolean edge = Math.abs(x - cx) == 4 || Math.abs(z - cz) == 4;
                    j.set(x, 0, z, edge ? Blocks.POLISHED_BLACKSTONE_BRICKS : floors[n]);
                    for (int y = 1; y <= 5; y++) j.set(x, y, z, edge ? Blocks.POLISHED_BLACKSTONE_BRICKS : Blocks.AIR);
                    j.set(x, 6, z, Blocks.POLISHED_BLACKSTONE_BRICKS);
                }
            }
            j.set(cx, 5, cz, Blocks.SEA_LANTERN);
            // the "cracked" plug that gives the door away to a careful eye
            j.set(cx - fx * 4, 1, cz - fz * 4, Blocks.CRACKED_POLISHED_BLACKSTONE_BRICKS);
            j.set(cx - fx * 4, 2, cz - fz * 4, Blocks.CRACKED_POLISHED_BLACKSTONE_BRICKS);
            int chx = cx + fx * 3, chz = cz + fz * 3;
            j.set(chx, 1, chz, Blocks.CHEST.getDefaultState().with(ChestBlock.FACING, dirOf(-fx, -fz)));
            j.chests.add(new long[]{j.o.getX() + chx, j.o.getY() + 1, j.o.getZ() + chz, 100 + n, 1});
        }
    }

    private static List<ItemStack> themedLoot(Power pw) {
        return switch (pw) {
            case FIREBALL -> List.of(new ItemStack(Items.FIRE_CHARGE, 16), new ItemStack(Items.GUNPOWDER, 32), new ItemStack(Items.FLINT_AND_STEEL), new ItemStack(Items.COAL_BLOCK, 4), new ItemStack(pw.item, 4));
            case JOHNNY -> List.of(new ItemStack(Items.TOTEM_OF_UNDYING), new ItemStack(Items.EMERALD, 16), new ItemStack(Items.NAME_TAG, 3), new ItemStack(Items.LEAD, 4), new ItemStack(pw.item, 4));
            case TIMESTOP -> List.of(new ItemStack(Items.CLOCK, 4), new ItemStack(Items.ENDER_PEARL, 8), new ItemStack(Items.COMPASS, 2), new ItemStack(Items.GLOWSTONE, 16), new ItemStack(pw.item, 4));
            case DOMAIN -> List.of(new ItemStack(Items.OBSIDIAN, 16), new ItemStack(Items.INK_SAC, 24), new ItemStack(Items.ECHO_SHARD, 3), new ItemStack(Items.SCULK, 16), new ItemStack(pw.item, 4));
            case REWIND -> List.of(new ItemStack(Items.AMETHYST_SHARD, 32), new ItemStack(Items.ECHO_SHARD, 3), new ItemStack(Items.RECOVERY_COMPASS), new ItemStack(Items.ENDER_PEARL, 4), new ItemStack(pw.item, 4));
            case BLINK -> List.of(new ItemStack(Items.ENDER_PEARL, 16), new ItemStack(Items.CHORUS_FRUIT, 16), new ItemStack(Items.ELYTRA), new ItemStack(Items.SHULKER_SHELL, 2), new ItemStack(pw.item, 4));
            case GRAVITY -> List.of(new ItemStack(Items.MACE), new ItemStack(Items.WIND_CHARGE, 24), new ItemStack(Items.FEATHER, 16), new ItemStack(Items.ANVIL, 2), new ItemStack(pw.item, 4));
            case LEECH -> List.of(new ItemStack(Items.GOLDEN_APPLE, 4), new ItemStack(Items.SLIME_BALL, 24), new ItemStack(Items.FERMENTED_SPIDER_EYE, 8), new ItemStack(Items.HONEY_BOTTLE, 6), new ItemStack(pw.item, 4));
            case MARK -> List.of(new ItemStack(Items.CROSSBOW), new ItemStack(Items.SPECTRAL_ARROW, 32), new ItemStack(Items.ARROW, 64), new ItemStack(Items.SPYGLASS), new ItemStack(pw.item, 4));
            case SURGE -> List.of(new ItemStack(Items.TRIDENT), new ItemStack(Items.LIGHTNING_ROD, 8), new ItemStack(Items.COPPER_INGOT, 32), new ItemStack(Items.SUGAR, 16), new ItemStack(pw.item, 4));
        };
    }
}

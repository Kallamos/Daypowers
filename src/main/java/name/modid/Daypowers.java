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
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerEntityEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerLifecycleEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import net.fabricmc.fabric.api.event.player.UseBlockCallback;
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
import net.minecraft.entity.player.PlayerEntity;
import net.minecraft.entity.projectile.FireballEntity;
import net.minecraft.entity.projectile.ProjectileEntity;
import net.minecraft.item.Item;
import net.minecraft.item.ItemStack;
import net.minecraft.item.Items;
import net.minecraft.network.packet.s2c.play.EntityVelocityUpdateS2CPacket;
import net.minecraft.particle.ParticleEffect;
import net.minecraft.particle.ParticleTypes;
import net.minecraft.registry.entry.RegistryEntry;
import net.minecraft.registry.tag.DamageTypeTags;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.command.CommandManager;
import net.minecraft.server.command.ServerCommandSource;
import net.minecraft.server.network.ServerPlayerEntity;
import net.minecraft.server.world.ServerWorld;
import net.minecraft.sound.SoundCategory;
import net.minecraft.sound.SoundEvent;
import net.minecraft.sound.SoundEvents;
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

    public static final AttachmentType<String> POWER_ATTACHMENT = AttachmentRegistry.create(
            Identifier.of(MOD_ID, "power"), b -> b.persistent(Codec.STRING).copyOnDeath());
    public static final AttachmentType<String> TARGET_ATTACHMENT = AttachmentRegistry.create(
            Identifier.of(MOD_ID, "target"), b -> b.persistent(Codec.STRING).copyOnDeath());
    public static final AttachmentType<Boolean> ALT_ATTACHMENT = AttachmentRegistry.create(
            Identifier.of(MOD_ID, "alt"), b -> b.persistent(Codec.BOOL).copyOnDeath());
    public static final AttachmentType<Integer> TOKEN_ATTACHMENT = AttachmentRegistry.create(
            Identifier.of(MOD_ID, "tokens"), b -> b.persistent(Codec.INT).copyOnDeath());

    // ------------------------------------------------------------------ powers

    public enum Power {
        FIREBALL("fireball", "Fireball", Items.GUNPOWDER),
        JOHNNY("johnny", "Johnny", Items.STICK),
        TIMESTOP("timestop", "Time Stop", Items.CLOCK),
        DOMAIN("domain", "Dark Domain", Items.INK_SAC),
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

    @FunctionalInterface
    private interface TickFn {
        void tick(ServerPlayerEntity owner, ServerWorld world, long elapsed);
    }

    @FunctionalInterface
    private interface Cast {
        boolean run(ServerPlayerEntity o, ServerWorld w, Scale s);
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

    // ------------------------------------------------------------------- kits

    private static final Map<Power, List<Ability>> KITS = new EnumMap<>(Power.class);
    private static final Map<Power, String[]> PASSIVES = new EnumMap<>(Power.class);

    private static Ability ab(String name, int day, double cd0, double cd1, String desc, Cast c) {
        return new Ability(name, day, cd0, cd1, desc, c);
    }

    static {
        PASSIVES.put(Power.FIREBALL, new String[]{"Ember Skin",
                "You are immune to fire, and every blow you land sets its target ablaze."});
        PASSIVES.put(Power.JOHNNY, new String[]{"Undying Bond",
                "Johnny returns on his own a short while after he falls, and his presence mends your wounds."});
        PASSIVES.put(Power.TIMESTOP, new String[]{"Temporal Sense",
                "Projectiles that fly near you slow to a crawl, and your hands move faster."});
        PASSIVES.put(Power.DOMAIN, new String[]{"Shadowcloak",
                "You see in the dark, and in dim places you grow swifter and stronger."});
        PASSIVES.put(Power.REWIND, new String[]{"Second Chance",
                "Every so often a fatal blow rewinds you to safety instead of killing you."});
        PASSIVES.put(Power.BLINK, new String[]{"Phase Shift",
                "Attacks sometimes pass straight through you, and you are light on your feet."});
        PASSIVES.put(Power.GRAVITY, new String[]{"Weightless",
                "You never take fall damage and leap far higher than others."});
        PASSIVES.put(Power.LEECH, new String[]{"Vampiric Touch",
                "Your melee hits heal you."});
        PASSIVES.put(Power.MARK, new String[]{"Hunter's Instinct",
                "You see in the dark, and enemies near death around you are revealed."});
        PASSIVES.put(Power.SURGE, new String[]{"Static Charge",
                "You are always a little faster, and your blows arc lightning to nearby enemies."});

        KITS.put(Power.FIREBALL, List.of(
                ab("Fireball", 1, 5, 60, "Hurl a fireball that bursts on impact and instantly slays everything caught in it. It never harms the terrain. Later you hurl a volley.", Daypowers::fbPrimary),
                ab("Flame Burst", 10, 8, 30, "Erupt in a ring of fire that scorches and hurls back everything around you.", Daypowers::fbBurst),
                ab("Meteor Rain", 25, 25, 70, "Call a storm of meteors down on the spot you are looking at.", Daypowers::fbMeteors),
                ab("Fire Dash", 50, 12, 35, "Rocket forward as a living flame, burning everything you pass through.", Daypowers::fbDash),
                ab("Phoenix", 75, 60, 120, "Become a phoenix: if you would die, you rise again in a deadly burst of flame.", Daypowers::fbPhoenix),
                ab("Supernova", 100, 90, 150, "Gather the power of a star, then release it. Nothing nearby survives.", Daypowers::fbSupernova)));

        KITS.put(Power.JOHNNY, List.of(
                ab("Summon Johnny", 1, 20, 120, "Summon Johnny, a loyal Vindicator. Use it again while he lives to call him to your side for free.", Daypowers::jPrimary),
                ab("Dismiss Johnny", 1, 0, 0, "Send Johnny and all your other allies away.", Daypowers::jDismiss),
                ab("War Cry", 10, 20, 60, "A roar that empowers you and your allies and staggers your enemies.", Daypowers::jWarCry),
                ab("Reinforcements", 25, 40, 90, "Call a few temporary Johnnies to fight beside you.", Daypowers::jReinforce),
                ab("Berserk Rush", 50, 15, 45, "Johnny leaps to the nearest enemy in a devastating whirlwind.", Daypowers::jRush),
                ab("Titan Johnny", 75, 60, 120, "Johnny grows to monstrous size, stomping everything near him.", Daypowers::jTitan),
                ab("Johnny's Legion", 100, 100, 200, "Summon a whole legion of peak-power Johnnies.", Daypowers::jLegion)));

        KITS.put(Power.TIMESTOP, List.of(
                ab("Time Stop", 1, 25, 75, "Freeze the world around you. You get one empowered strike, and landing it ends the stop; use it defensively and you keep the whole duration.", Daypowers::tsPrimary),
                ab("Slow Field", 10, 15, 45, "Create a field where enemies and projectiles crawl.", Daypowers::tsSlowField),
                ab("Stasis", 25, 20, 50, "Lock a single enemy in stasis; when time resumes they take a heavy toll.", Daypowers::tsStasis),
                ab("Accelerate", 50, 25, 60, "Move at blinding speed, leaving slowed enemies in your wake.", Daypowers::tsAccelerate),
                ab("Time Blades", 75, 30, 70, "Unleash a barrage of unseen blades on every enemy around you.", Daypowers::tsBarrage),
                ab("World Stop", 100, 120, 180, "Stop the world for a long time. Every strike you land is stored and released as one ruinous echo.", Daypowers::tsWorldStop)));

        KITS.put(Power.DOMAIN, List.of(
                ab("Dark Domain", 1, 20, 65, "Open a domain of darkness: enemies inside cannot escape and suffer, while you thrive.", Daypowers::dmPrimary),
                ab("Shadow Grasp", 10, 12, 35, "Shadowy hands root every enemy near you in place.", Daypowers::dmGrasp),
                ab("Umbral Step", 25, 10, 30, "Slip through shadow and strike the nearest enemy from behind.", Daypowers::dmStep),
                ab("Eclipse", 50, 40, 90, "Plunge a huge area into eclipse: enemies are blinded, weakened and wither, while you turn unseen.", Daypowers::dmEclipse),
                ab("Shadow Wraiths", 75, 45, 100, "Call wraiths of shadow to hunt for you.", Daypowers::dmWraiths),
                ab("Abyss Domain", 100, 120, 180, "An enormous domain with no escape and no survivors.", Daypowers::dmAbyss)));

        KITS.put(Power.REWIND, List.of(
                ab("Rewind", 1, 20, 45, "Snap back to where you were moments ago, healed, leaving a shockwave where you stood.", Daypowers::rwPrimary),
                ab("Anchor", 10, 5, 10, "Plant a temporal anchor. Use it again to return to it, healing as you go.", Daypowers::rwAnchor),
                ab("Time Loop", 25, 30, 70, "Record every blow you take, then throw it all back at your enemies.", Daypowers::rwLoop),
                ab("Entropy", 50, 25, 60, "Age your enemies, stripping a share of their life and withering them.", Daypowers::rwEntropy),
                ab("Overclock", 75, 60, 120, "Refresh your other abilities and race ahead of time.", Daypowers::rwOverclock),
                ab("Paradox", 100, 120, 180, "Erase your enemies from the timeline. You return renewed.", Daypowers::rwParadox)));

        KITS.put(Power.BLINK, List.of(
                ab("Blink", 1, 6, 3, "Teleport far in the direction you look. Everything on the path is slashed, and your landing strikes back.", Daypowers::blPrimary),
                ab("Phantom Flurry", 10, 15, 35, "Flash from enemy to enemy, striking each, then return.", Daypowers::blFlurry),
                ab("Swap", 25, 10, 25, "Trade places with the enemy you are looking at, blinding them.", Daypowers::blSwap),
                ab("Phase Walk", 50, 30, 60, "Turn ghostly and untouchable; enemies you pass through are cut.", Daypowers::blPhase),
                ab("Dimensional Slash", 75, 15, 40, "Cut a line through space itself, damaging everything along it.", Daypowers::blSlash),
                ab("Infinite Cuts", 100, 90, 150, "Become a blur of cuts, teleporting between every enemy nearby.", Daypowers::blCuts)));

        KITS.put(Power.GRAVITY, List.of(
                ab("Gravity Well", 1, 15, 50, "Warp gravity around you. By default it pulls enemies in and crushes them; switch the mode (/power mode) to hurl them away and float them into the air.", Daypowers::gvPrimary),
                ab("Crush", 10, 10, 30, "Press a single enemy under crushing weight.", Daypowers::gvCrush),
                ab("Meteor Drop", 25, 15, 40, "Leap skyward, then slam down with a shockwave.", Daypowers::gvDrop),
                ab("Singularity", 50, 30, 75, "Create a black hole where you look. It devours everything.", Daypowers::gvSingularity),
                ab("Zero-G", 75, 40, 90, "Release everything nearby into weightlessness, then drop it all at once.", Daypowers::gvZeroG),
                ab("Collapse", 100, 120, 180, "A colossal singularity that tears apart anything near it.", Daypowers::gvCollapse)));

        KITS.put(Power.LEECH, List.of(
                ab("Leech", 1, 12, 50, "Drain life from every enemy near you. The more enemies you drain at once, the stronger it gets.", Daypowers::lcPrimary),
                ab("Siphon Chain", 10, 10, 30, "Drain jumps from enemy to enemy, growing stronger each jump.", Daypowers::lcChain),
                ab("Frenzy", 25, 35, 80, "For a time, every blow you land heals you in full.", Daypowers::lcFrenzy),
                ab("Parasite", 50, 30, 70, "Infect your enemies; they bleed life to you over time.", Daypowers::lcParasite),
                ab("Blood Nova", 75, 30, 80, "Convert your protection into a ruinous burst of blood.", Daypowers::lcNova),
                ab("Feast of Souls", 100, 100, 170, "A great feast that drains everything nearby to death.", Daypowers::lcFeast)));

        KITS.put(Power.MARK, List.of(
                ab("Mark", 1, 15, 40, "Mark what you see. It glows, slows, and your hits (and your allies') hurt it far more.", Daypowers::mkPrimary),
                ab("Hunter's Volley", 10, 10, 30, "Unleash a rapid volley of strikes on a target.", Daypowers::mkVolley),
                ab("Hunt Call", 25, 20, 50, "Reveal every enemy in a wide area and quicken your step.", Daypowers::mkHuntCall),
                ab("Execution", 50, 25, 45, "Finish a wounded or marked target on the spot.", Daypowers::mkExecution),
                ab("Mass Mark", 75, 35, 70, "Mark many enemies at once.", Daypowers::mkMass),
                ab("Judgement", 100, 100, 160, "Every marked enemy is judged, and sentenced.", Daypowers::mkJudgement)));

        KITS.put(Power.SURGE, List.of(
                ab("Surge", 1, 12, 55, "Overdrive: a shockwave, huge buffs, and lightning that smites the nearest foe as you fight.", Daypowers::sgPrimary),
                ab("Thunder Dash", 10, 8, 25, "Dash forward in a streak of lightning, stunning what you pass.", Daypowers::sgDash),
                ab("Chain Lightning", 25, 12, 35, "A bolt that leaps from enemy to enemy.", Daypowers::sgChain),
                ab("Storm Call", 50, 35, 80, "Call a lightning storm down on an area.", Daypowers::sgStorm),
                ab("Static Overload", 75, 40, 90, "Charge up, then discharge a devastating wave of lightning.", Daypowers::sgOverload),
                ab("Thunder God", 100, 120, 180, "Become a storm: you strike down enemies constantly, then discharge.", Daypowers::sgGod)));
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
                changePower(server, p, pw);
            } else {
                UNLOCK_SEEN.put(p.getUuid(), unlockedCount(existing, scale(server)));
                p.sendMessage(Text.literal("Your power: ").formatted(Formatting.YELLOW)
                        .append(Text.literal(existing.display).formatted(Formatting.GOLD, Formatting.BOLD))
                        .append(Text.literal("  (/power guide for details)").formatted(Formatting.GRAY)), false);
            }
        });
        ServerPlayConnectionEvents.DISCONNECT.register((handler, server) -> {
            UUID id = handler.getPlayer().getUuid();
            dismissAll(server, id);
            cancelActives(id, null);
        });

        UseItemCallback.EVENT.register((player, world, hand) -> tryTrigger(player, world, hand));
        UseBlockCallback.EVENT.register((player, world, hand, hit) -> tryTrigger(player, world, hand));
        UseEntityCallback.EVENT.register((player, world, hand, entity, hit) -> tryTrigger(player, world, hand));

        ServerLivingEntityEvents.ALLOW_DAMAGE.register((victim, source, amount) -> {
            if (!(victim.getEntityWorld() instanceof ServerWorld sw)) return true;
            Entity attacker = source.getAttacker();
            if (attacker != null) {
                UUID ownerId = ALLY_TO_OWNER.get(attacker.getUuid());
                if (ownerId != null) {
                    ServerPlayerEntity owner = sw.getServer().getPlayerManager().getPlayer(ownerId);
                    if (owner == null || !validAllyTarget(owner, victim)) return false;
                }
            }
            if (victim instanceof ServerPlayerEntity vp) {
                Power pw = getPower(vp);
                if (pw == Power.GRAVITY && source.isIn(DamageTypeTags.IS_FALL)) return false;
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
            }
        });

        ServerEntityEvents.ENTITY_LOAD.register((entity, world) -> {
            if (entity.getCommandTags().contains(ALLY_TAG) && !ALLY_TO_OWNER.containsKey(entity.getUuid())) {
                entity.discard();
            }
        });

        ServerTickEvents.END_SERVER_TICK.register(server -> {
            TICK++;
            guard("revive", () -> applyRevives(server));
            guard("actives", () -> tickActives(server));
            guard("fireballs", () -> tickFireballs(server));
            if (TICK % 2 == 0) guard("projectiles", () -> tickProjectiles(server));
            if (TICK % 5 == 0) guard("allies", () -> tickAllies(server));
            if (TICK % 5 == 0) guard("hud", () -> tickHud(server));
            if (TICK % 10 == 0) guard("history", () -> tickHistory(server));
            if (TICK % 20 == 0) guard("passives", () -> tickPassives(server));
            if (TICK % 40 == 0) guard("unlocks", () -> tickUnlocks(server));
        });

        ServerLifecycleEvents.SERVER_STOPPING.register(server -> {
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
            TS_OWNERS.clear();
            TS_ONEHIT.clear();
            STORED.clear();
            FIREBALLS.clear();
            MARKS.clear();
            READY.clear();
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

        root.then(CommandManager.literal("info").executes(ctx -> info(ctx.getSource())));
        root.then(CommandManager.literal("guide").executes(ctx -> guide(ctx.getSource())));
        root.then(CommandManager.literal("recall").executes(ctx -> recallCommand(ctx.getSource())));
        root.then(CommandManager.literal("dismiss").executes(ctx -> dismissCommand(ctx.getSource())));
        root.then(CommandManager.literal("mode").executes(ctx -> modeCommand(ctx.getSource())));

        var selectArg = CommandManager.argument("number", IntegerArgumentType.integer(1, 10))
                .executes(ctx -> selectCommand(ctx.getSource(), IntegerArgumentType.getInteger(ctx, "number")));
        root.then(CommandManager.literal("select").then(selectArg));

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

        dispatcher.register(root);
    }

    private static int info(ServerCommandSource src) throws CommandSyntaxException {
        ServerPlayerEntity p = src.getPlayerOrThrow();
        Power pw = getPower(p);
        if (pw == null) {
            src.sendFeedback(() -> Text.literal("You have no power yet."), false);
            return 0;
        }
        Scale s = scale(src.getServer());
        List<Ability> list = unlocked(pw, s);
        int sel = Math.min(SELECTED.getOrDefault(p.getUuid(), 0), list.size() - 1);
        String abilityName = list.get(sel).name();
        String dayText = s.day + " / 100" + (DAY_OVERRIDE > 0 ? " (debug override)" : "");
        String scaleText = String.format(Locale.ROOT, "%.1f%%", s.p * 100.0);
        String targetText = targetMode(p);
        boolean alt = Boolean.TRUE.equals(p.getAttached(ALT_ATTACHMENT));
        src.sendFeedback(() -> Text.literal("Power: ").formatted(Formatting.YELLOW)
                .append(Text.literal(pw.display).formatted(Formatting.GOLD, Formatting.BOLD)), false);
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
        changePower(src.getServer(), target, pw);
        String targetName = target.getName().getString();
        src.sendFeedback(() -> Text.literal("Set " + targetName + "'s power to " + pw.id
                + " (cooldowns reset)."), true);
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

    private static int recallCommand(ServerCommandSource src) throws CommandSyntaxException {
        ServerPlayerEntity p = src.getPlayerOrThrow();
        if (getPower(p) == null) {
            src.sendError(Text.literal("You have no power yet."));
            return 0;
        }
        recall(p);
        return 1;
    }

    private static int dismissCommand(ServerCommandSource src) throws CommandSyntaxException {
        ServerPlayerEntity p = src.getPlayerOrThrow();
        boolean had = OWNER_TO_JOHNNY.containsKey(p.getUuid()) || ALLY_TO_OWNER.containsValue(p.getUuid());
        dismissAll(src.getServer(), p.getUuid());
        bar(p, had ? "Your allies were dismissed." : "You have no allies to dismiss.", Formatting.GRAY);
        return 1;
    }

    private static int modeCommand(ServerCommandSource src) throws CommandSyntaxException {
        ServerPlayerEntity p = src.getPlayerOrThrow();
        boolean now = !Boolean.TRUE.equals(p.getAttached(ALT_ATTACHMENT));
        p.setAttached(ALT_ATTACHMENT, now);
        Power pw = getPower(p);
        String text = now ? "Alt mode ON" : "Alt mode OFF";
        if (pw == Power.GRAVITY) {
            text = now ? "Gravity: PUSH and FLOAT enemies" : "Gravity: PULL and CRUSH enemies";
        } else {
            text += " (only Gravity uses alt mode)";
        }
        bar(p, text, Formatting.AQUA);
        return 1;
    }

    private static int selectCommand(ServerCommandSource src, int number) throws CommandSyntaxException {
        ServerPlayerEntity p = src.getPlayerOrThrow();
        Power pw = getPower(p);
        if (pw == null) {
            src.sendError(Text.literal("You have no power yet."));
            return 0;
        }
        List<Ability> list = unlocked(pw, scale(src.getServer()));
        if (number > list.size()) {
            src.sendError(Text.literal("You only have " + list.size() + " unlocked abilities."));
            return 0;
        }
        SELECTED.put(p.getUuid(), number - 1);
        announceSelection(p, list, number - 1);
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
        changePower(src.getServer(), p, pw);
        return 1;
    }

    // ---------------------------------------------------------- power management

    private static Power getPower(ServerPlayerEntity p) {
        String id = p.getAttached(POWER_ATTACHMENT);
        return id == null ? null : Power.byId(id);
    }

    private static int tokens(ServerPlayerEntity p) {
        Integer t = p.getAttached(TOKEN_ATTACHMENT);
        return t == null ? 0 : t;
    }

    private static String targetMode(ServerPlayerEntity p) {
        String m = p.getAttached(TARGET_ATTACHMENT);
        return m == null ? "all" : m;
    }

    private static void changePower(MinecraftServer server, ServerPlayerEntity p, Power pw) {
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
        p.setAttached(POWER_ATTACHMENT, pw.id);
        UNLOCK_SEEN.put(id, unlockedCount(pw, scale(server)));
        sendGuide(p, pw);
    }

    private static void useNetherStar(ServerPlayerEntity sp, ItemStack stack) {
        stack.decrement(1);
        int t = tokens(sp) + 1;
        sp.setAttached(TOKEN_ATTACHMENT, t);
        sp.sendMessage(Text.literal("The Nether Star dissolves into your soul.").formatted(Formatting.LIGHT_PURPLE), false);
        sp.sendMessage(Text.literal("Type /power choose <power> (or /power choose random) to reshape your power. You hold "
                + t + " change(s).").formatted(Formatting.GRAY), false);
        sp.sendMessage(Text.literal("Powers: " + String.join(", ", powerIds())).formatted(Formatting.DARK_GRAY), false);
        ServerWorld w = (ServerWorld) sp.getEntityWorld();
        particles(w, ParticleTypes.END_ROD, pos(sp).add(0, 1, 0), 40, 0.5, 0.1);
        sound(w, pos(sp), SoundEvents.BLOCK_BEACON_ACTIVATE, 1.0f, 1.5f);
    }

    // -------------------------------------------------------------- scaling/util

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

    private static void bar(ServerPlayerEntity p, String text, Formatting f) {
        p.sendMessage(Text.literal(text).formatted(f), true);
    }

    /** level 0 = no effect. Level N = amplifier N-1. */
    private static void fx(LivingEntity e, RegistryEntry<StatusEffect> effect, int level, int durationTicks) {
        if (level <= 0) return;
        e.addStatusEffect(new StatusEffectInstance(effect, durationTicks, Math.min(level - 1, 126),
                false, false, true));
    }

    /** Applies an effect to an enemy and tells them (if they are a player). */
    private static void foeFx(ServerPlayerEntity src, LivingEntity e, RegistryEntry<StatusEffect> effect,
                              int level, int durationTicks, String what) {
        fx(e, effect, level, durationTicks);
        alert(e, src, what);
    }

    private static void alert(LivingEntity e, ServerPlayerEntity src, String what) {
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

    private static void rawHurt(ServerWorld w, ServerPlayerEntity o, LivingEntity e, double amt) {
        POWER_DMG = true;
        try {
            e.damage(w, w.getDamageSources().indirectMagic(o, o), (float) amt);
        } finally {
            POWER_DMG = false;
        }
    }

    /** Magic damage credited to the caster. */
    private static void hurt(ServerWorld w, ServerPlayerEntity o, LivingEntity e, double amt, String what) {
        if (amt <= 0 || !e.isAlive()) return;
        alert(e, o, what);
        rawHurt(w, o, e, amt);
    }

    /** Guaranteed damage that ignores invulnerability frames (for rapid multi-hit abilities). */
    private static void chip(ServerWorld w, ServerPlayerEntity o, LivingEntity e, double amt, String what) {
        if (amt <= 0 || !e.isAlive()) return;
        alert(e, o, what);
        trueDamage(w, e, (float) amt);
        w.spawnParticles(ParticleTypes.DAMAGE_INDICATOR, e.getX(), e.getY() + e.getHeight() * 0.5, e.getZ(),
                3, 0.3, 0.3, 0.3, 0.1);
    }

    private static void trueDamage(ServerWorld w, LivingEntity t, float amount) {
        if (!t.isAlive() || amount <= 0f) return;
        float nh = t.getHealth() - amount;
        if (nh <= 0f) {
            POWER_DMG = true;
            try {
                t.kill(w);
            } finally {
                POWER_DMG = false;
            }
        } else {
            t.setHealth(nh);
        }
    }

    /** Instant kill (goes through totems). */
    private static void slay(ServerWorld w, ServerPlayerEntity o, LivingEntity e, String what) {
        if (!e.isAlive()) return;
        alert(e, o, what);
        rawHurt(w, o, e, 1.0E6);
        if (e.isAlive()) {
            POWER_DMG = true;
            try {
                e.kill(w);
            } finally {
                POWER_DMG = false;
            }
        }
    }

    private static boolean isAlly(ServerPlayerEntity owner, Entity e) {
        return owner.getUuid().equals(ALLY_TO_OWNER.get(e.getUuid()));
    }

    /** Is this a legal target for the owner's offensive powers (respects /power target)? */
    private static boolean validFoe(ServerPlayerEntity o, Entity x) {
        if (!(x instanceof LivingEntity le) || x == o || !le.isAlive() || le.isSpectator()) return false;
        if (isAlly(o, x)) return false;
        if (x instanceof ServerPlayerEntity sp && sp.isCreative()) return false;
        String m = targetMode(o);
        if (m.equals("mobs") && x instanceof PlayerEntity) return false;
        if (m.equals("players") && !(x instanceof PlayerEntity)) return false;
        return true;
    }

    private static List<LivingEntity> foesAt(ServerPlayerEntity o, ServerWorld w, Vec3d c, double r) {
        double r2 = r * r;
        return w.getEntitiesByClass(LivingEntity.class, Box.of(c, r * 2, r * 2, r * 2),
                x -> validFoe(o, x) && x.squaredDistanceTo(c) <= r2);
    }

    private static List<LivingEntity> foes(ServerPlayerEntity o, ServerWorld w, double r) {
        return foesAt(o, w, pos(o), r);
    }

    private static LivingEntity nearestFoe(ServerPlayerEntity o, ServerWorld w, Vec3d c, double r, Set<UUID> exclude) {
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

    private static Vec3d lookPoint(ServerPlayerEntity o, ServerWorld w, double range) {
        Vec3d start = o.getEyePos();
        Vec3d end = start.add(o.getRotationVec(1.0F).multiply(range));
        BlockHitResult bh = w.raycast(new RaycastContext(start, end, RaycastContext.ShapeType.COLLIDER,
                RaycastContext.FluidHandling.NONE, o));
        return bh.getType() == HitResult.Type.MISS ? end : bh.getPos();
    }

    private static LivingEntity lookTarget(ServerPlayerEntity o, ServerWorld w, double range) {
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
        UUID ownerId = (attacker instanceof ServerPlayerEntity) ? attacker.getUuid()
                : ALLY_TO_OWNER.get(attacker.getUuid());
        if (ownerId == null) return;
        ServerPlayerEntity owner = w.getServer().getPlayerManager().getPlayer(ownerId);
        if (owner == null) return;

        Scale s = scale(w.getServer());
        boolean melee = attacker == owner && source.getSource() == owner;
        Power pw = getPower(owner);

        // Time Stop bookkeeping
        if (TS_OWNERS.contains(ownerId) && FROZEN_GLOBAL.contains(victim.getUuid())) {
            STORED.merge(victim.getUuid(), taken, Float::sum);
        }
        if (melee && TS_ONEHIT.contains(ownerId)) {
            cancelActives(ownerId, "Time Stop");
            bar(owner, "Time resumes!", Formatting.AQUA);
        }

        // Mark bonus damage (owner and owner's allies)
        if (victim.isAlive() && isMarked(ownerId, victim.getUuid())) {
            trueDamage(w, victim, (float) lerp(2, 35, s.p));
            if (victim.isAlive()) {
                double threshold = lerp(0.10, 0.35, s.p);
                float finisher = (float) lerp(0, 100, s.p);
                if (finisher > 0 && victim.getHealth() / victim.getMaxHealth() < threshold) {
                    trueDamage(w, victim, finisher);
                    w.spawnParticles(ParticleTypes.CRIT, victim.getX(), victim.getBodyY(0.5), victim.getZ(),
                            25, 0.4, 0.5, 0.4, 0.3);
                }
            }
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
                    chip(w, owner, e, lerp(2, 50, s.p) + taken * 0.3, "Static Arc");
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
        Power pw = getPower(sp);
        if (pw == null) return ActionResult.PASS;
        ItemStack stack = sp.getStackInHand(hand);
        if (stack.isOf(Items.NETHER_STAR)) {
            useNetherStar(sp, stack);
            return ActionResult.SUCCESS;
        }
        if (!stack.isOf(pw.item)) return ActionResult.PASS;
        if (sp.isSneaking()) {
            cycle(sp, pw);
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
                .append(Text.literal(list.get(idx).name()).formatted(Formatting.GOLD, Formatting.BOLD))
                .append(Text.literal("  (" + (idx + 1) + "/" + list.size() + ")").formatted(Formatting.GRAY)), true);
    }

    private static void cycle(ServerPlayerEntity pl, Power power) {
        Scale s = scale(((ServerWorld) pl.getEntityWorld()).getServer());
        List<Ability> list = unlocked(power, s);
        int next = (SELECTED.getOrDefault(pl.getUuid(), 0) + 1) % list.size();
        SELECTED.put(pl.getUuid(), next);
        announceSelection(pl, list, next);
    }

    private static void activate(ServerPlayerEntity pl, Power power) {
        ServerWorld w = (ServerWorld) pl.getEntityWorld();
        Scale s = scale(w.getServer());
        List<Ability> list = unlocked(power, s);
        int sel = Math.min(SELECTED.getOrDefault(pl.getUuid(), 0), list.size() - 1);
        Ability a = list.get(sel);
        int slot = KITS.get(power).indexOf(a);
        long[] ready = readyArr(pl.getUuid());
        long remaining = ready[slot] - TICK;
        if (remaining > 0) {
            bar(pl, a.name() + " cooldown: " + fmt(remaining), Formatting.RED);
            return;
        }
        boolean ok = a.cast().run(pl, w, s);
        if (ok) ready[slot] = TICK + (a.cd1() <= 0 && a.cd0() <= 0 ? 0 : ticks(lerp(a.cd0(), a.cd1(), s.p)));
    }

    private static void recall(ServerPlayerEntity pl) {
        Power pw = getPower(pl);
        if (pw == null) return;
        ServerWorld w = (ServerWorld) pl.getEntityWorld();
        MinecraftServer server = w.getServer();
        UUID id = pl.getUuid();
        if (pw == Power.JOHNNY) {
            recallJohnny(pl, w, scale(server));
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

    private static void startActive(ServerPlayerEntity owner, ServerWorld w, String label, int durationTicks,
                                    TickFn fn, Runnable end) {
        ACTIVES.add(new Active(owner.getUuid(), w, label, TICK, TICK + durationTicks, fn, end));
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
            ServerPlayerEntity owner = server.getPlayerManager().getPlayer(a.owner);
            boolean done = owner == null || !owner.isAlive() || owner.getEntityWorld() != a.world
                    || TICK >= a.endTick;
            if (!done) {
                try {
                    a.fn.tick(owner, a.world, TICK - a.startTick);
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
        Scale s = scale(server);
        for (ServerPlayerEntity sp : server.getPlayerManager().getPlayerList()) {
            Power pw = getPower(sp);
            if (pw == null) continue;
            boolean holding = sp.getMainHandStack().isOf(pw.item) || sp.getOffHandStack().isOf(pw.item);
            List<Active> mine = new ArrayList<>();
            for (Active a : ACTIVES) {
                if (a.owner.equals(sp.getUuid())) mine.add(a);
            }
            if (!holding && mine.isEmpty()) continue;

            List<Ability> list = unlocked(pw, s);
            int sel = Math.min(SELECTED.getOrDefault(sp.getUuid(), 0), list.size() - 1);
            Ability a = list.get(sel);
            int slot = KITS.get(pw).indexOf(a);
            long cd = readyArr(sp.getUuid())[slot] - TICK;

            MutableText t = Text.literal(a.name()).formatted(Formatting.GOLD, Formatting.BOLD);
            t.append(Text.literal(" [" + (sel + 1) + "/" + list.size() + "]").formatted(Formatting.GRAY));
            t.append(Text.literal(" | ").formatted(Formatting.DARK_GRAY));
            if (cd > 0) {
                t.append(Text.literal("Cooldown " + fmt(cd)).formatted(Formatting.RED));
            } else {
                t.append(Text.literal("READY").formatted(Formatting.GREEN));
            }
            for (Active act : mine) {
                t.append(Text.literal(" | ").formatted(Formatting.DARK_GRAY));
                t.append(Text.literal(act.label + " " + fmt(act.endTick - TICK)).formatted(Formatting.AQUA));
            }
            sp.sendMessage(t, true);
        }
    }

    // ------------------------------------------------------------ passives/ticks

    private static void tickPassives(MinecraftServer server) {
        Scale s = scale(server);
        double p = s.p;
        for (Map<UUID, Long> m : MARKS.values()) m.values().removeIf(end -> TICK >= end);
        MARKS.values().removeIf(Map::isEmpty);

        for (ServerPlayerEntity sp : server.getPlayerManager().getPlayerList()) {
            Power pw = getPower(sp);
            if (pw == null || !sp.isAlive() || sp.isSpectator()) continue;
            ServerWorld w = (ServerWorld) sp.getEntityWorld();
            switch (pw) {
                case FIREBALL -> fx(sp, StatusEffects.FIRE_RESISTANCE, 1, 60);
                case JOHNNY -> {
                    MobEntity j = findJohnny(server, sp.getUuid());
                    if (j != null && j.getEntityWorld() == w && j.squaredDistanceTo(sp) < 900) {
                        fx(sp, StatusEffects.REGENERATION, lerpI(1, 3, p), 60);
                        fx(sp, StatusEffects.RESISTANCE, lerpI(0, 2, p), 60);
                    }
                }
                case TIMESTOP -> fx(sp, StatusEffects.HASTE, lerpI(1, 3, p), 60);
                case DOMAIN -> {
                    fx(sp, StatusEffects.NIGHT_VISION, 1, 260);
                    if (w.getLightLevel(sp.getBlockPos()) <= 6) {
                        fx(sp, StatusEffects.SPEED, lerpI(1, 3, p), 60);
                        fx(sp, StatusEffects.STRENGTH, lerpI(1, 3, p), 60);
                    }
                }
                case BLINK -> fx(sp, StatusEffects.SPEED, lerpI(1, 2, p), 60);
                case GRAVITY -> fx(sp, StatusEffects.JUMP_BOOST, lerpI(2, 5, p), 60);
                case MARK -> {
                    fx(sp, StatusEffects.NIGHT_VISION, 1, 260);
                    for (LivingEntity e : foes(sp, w, 30)) {
                        if (e.getHealth() < e.getMaxHealth() * 0.3f) fx(e, StatusEffects.GLOWING, 1, 100);
                    }
                }
                case SURGE -> fx(sp, StatusEffects.SPEED, lerpI(1, 3, p), 60);
                default -> { }
            }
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
        Scale s = scale(server);
        for (ServerPlayerEntity sp : server.getPlayerManager().getPlayerList()) {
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
                    sp.sendMessage(Text.literal("Sneak + right-click your item to select it.").formatted(Formatting.DARK_GRAY), false);
                    ServerWorld w = (ServerWorld) sp.getEntityWorld();
                    sound(w, pos(sp), SoundEvents.ENTITY_PLAYER_LEVELUP, 1.0f, 0.8f);
                    particles(w, ParticleTypes.TOTEM_OF_UNDYING, pos(sp).add(0, 1, 0), 40, 0.5, 0.3);
                }
                UNLOCK_SEEN.put(id, list.size());
            }
        }
    }

    // ------------------------------------------------------------------- guide

    private static void sendGuide(ServerPlayerEntity p, Power pw) {
        Scale s = scale(((ServerWorld) p.getEntityWorld()).getServer());
        p.sendMessage(Text.literal("=== " + pw.display + " ===").formatted(Formatting.GOLD, Formatting.BOLD), false);
        p.sendMessage(Text.literal("Use: ").formatted(Formatting.YELLOW)
                .append(Text.literal("hold ").formatted(Formatting.GRAY))
                .append(pw.item.getName().copy().formatted(Formatting.AQUA))
                .append(Text.literal(" and right-click to cast. Sneak + right-click cycles abilities (or /power select <n>).")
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
        p.sendMessage(Text.literal("/power target <all|mobs|players> picks who your offensive abilities hit. /power mode toggles alt modes. /power recall cancels or recalls. /power dismiss sends allies away.")
                .formatted(Formatting.DARK_AQUA), false);
        p.sendMessage(Text.literal("Everything grows stronger as the world's days pass. Use a Nether Star to change your power.")
                .formatted(Formatting.DARK_AQUA), false);
    }

    // ======================================================================
    // 1. FIREBALL
    // ======================================================================

    private static boolean fbPrimary(ServerPlayerEntity o, ServerWorld w, Scale s) {
        double p = s.p;
        double radius = lerp(3.0, 14.0, p);
        Vec3d look = o.getRotationVec(1.0F);
        launchFireball(o, w, look, radius);
        if (p >= 0.4) {
            launchFireball(o, w, look.rotateY((float) Math.toRadians(14)), radius * 0.75);
            launchFireball(o, w, look.rotateY((float) Math.toRadians(-14)), radius * 0.75);
        }
        int d = ticks(3);
        fx(o, StatusEffects.RESISTANCE, 5, d);
        fx(o, StatusEffects.FIRE_RESISTANCE, 1, d);
        sound(w, pos(o), SoundEvents.ENTITY_BLAZE_SHOOT, 1.0f, 0.8f);
        return true;
    }

    private static void launchFireball(ServerPlayerEntity o, ServerWorld w, Vec3d dir, double radius) {
        // Vanilla explosion power 0: no block damage and no fires. detonate() does the real (entity-only) blast.
        FireballEntity fb = new FireballEntity(w, o, dir, 0);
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
        ServerPlayerEntity owner = server.getPlayerManager().getPlayer(fb.owner());
        double radius = fb.radius();
        if (owner != null) {
            for (LivingEntity t : foesAt(owner, w, c, radius)) slay(w, owner, t, "Fireball");
        }
        w.spawnParticles(ParticleTypes.EXPLOSION_EMITTER, c.x, c.y, c.z,
                Math.min(12, 1 + (int) (radius / 2)), radius * 0.25, radius * 0.1, radius * 0.25, 0.0);
        w.spawnParticles(ParticleTypes.FLAME, c.x, c.y, c.z, 60, radius * 0.2, radius * 0.1, radius * 0.2, 0.1);
        sound(w, c, SoundEvents.ENTITY_GENERIC_EXPLODE.value(), 1.5f, 0.9f);
    }

    private static boolean fbBurst(ServerPlayerEntity o, ServerWorld w, Scale s) {
        double p = s.p;
        double r = lerp(6, 18, p);
        double d = lerp(6, 140, p);
        Vec3d c = pos(o);
        for (LivingEntity e : foesAt(o, w, c, r)) {
            hurt(w, o, e, d, "Flame Burst");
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

    private static void meteorImpact(ServerWorld w, ServerPlayerEntity o, Vec3d at, double br, double dmg) {
        for (double y = 0; y <= 25; y += 2.5) {
            w.spawnParticles(ParticleTypes.FLAME, at.x, at.y + y, at.z, 3, 0.2, 0.2, 0.2, 0.02);
        }
        for (LivingEntity e : foesAt(o, w, at, br)) {
            hurt(w, o, e, dmg, "Meteor");
            if (e.isAlive()) e.setOnFireFor(8);
        }
        w.spawnParticles(ParticleTypes.EXPLOSION, at.x, at.y + 0.5, at.z, 3, br * 0.3, 0.3, br * 0.3, 0.0);
        sound(w, at, SoundEvents.ENTITY_GENERIC_EXPLODE.value(), 1.0f, 0.8f);
    }

    private static boolean fbMeteors(ServerPlayerEntity o, ServerWorld w, Scale s) {
        double p = s.p;
        Vec3d target = lookPoint(o, w, 60);
        double area = lerp(8, 22, p);
        double br = lerp(2.5, 6, p);
        double dmg = lerp(15, 500, p);
        int dur = ticks(lerp(4, 8, p));
        sound(w, pos(o), SoundEvents.ENTITY_BLAZE_SHOOT, 1.2f, 0.5f);
        startActive(o, w, "Meteors", dur, (owner, world, el) -> {
            if (el % 4 != 0) return;
            ThreadLocalRandom rnd = ThreadLocalRandom.current();
            Vec3d at = new Vec3d(target.x + (rnd.nextDouble() * 2 - 1) * area, target.y,
                    target.z + (rnd.nextDouble() * 2 - 1) * area);
            meteorImpact(world, owner, at, br, dmg);
        }, () -> { });
        return true;
    }

    private static boolean fbDash(ServerPlayerEntity o, ServerWorld w, Scale s) {
        double p = s.p;
        Vec3d look = o.getRotationVec(1.0F);
        launch(o, look.multiply(lerp(2.2, 3.6, p)));
        fx(o, StatusEffects.RESISTANCE, 5, ticks(2.5));
        fx(o, StatusEffects.FIRE_RESISTANCE, 1, ticks(3));
        Set<UUID> hit = new HashSet<>();
        double dmg = lerp(20, 320, p);
        sound(w, pos(o), SoundEvents.ENTITY_BLAZE_SHOOT, 1.2f, 1.4f);
        startActive(o, w, "Fire Dash", 14, (owner, world, el) -> {
            Vec3d c = pos(owner).add(0, 1, 0);
            particles(world, ParticleTypes.FLAME, c, 14, 0.5, 0.05);
            for (LivingEntity e : foesAt(owner, world, c, 3.5)) {
                if (hit.add(e.getUuid())) {
                    hurt(world, owner, e, dmg, "Fire Dash");
                    if (e.isAlive()) e.setOnFireFor(10);
                }
            }
        }, () -> { });
        return true;
    }

    private static boolean fbPhoenix(ServerPlayerEntity o, ServerWorld w, Scale s) {
        double p = s.p;
        UUID id = o.getUuid();
        int dur = ticks(lerp(8, 14, p));
        PHOENIX_UNTIL.put(id, TICK + dur);
        fx(o, StatusEffects.REGENERATION, 3, dur);
        fx(o, StatusEffects.STRENGTH, lerpI(3, 10, p), dur);
        fx(o, StatusEffects.SPEED, 2, dur);
        fx(o, StatusEffects.RESISTANCE, 2, dur);
        fx(o, StatusEffects.FIRE_RESISTANCE, 1, dur);
        double dmg = lerp(4, 70, p);
        sound(w, pos(o), SoundEvents.ENTITY_BLAZE_SHOOT, 1.0f, 0.5f);
        startActive(o, w, "Phoenix", dur, (owner, world, el) -> {
            particles(world, ParticleTypes.FLAME, pos(owner).add(0, 1, 0), 10, 0.5, 0.05);
            if (el % 10 == 0) {
                for (LivingEntity e : foes(owner, world, 8)) {
                    hurt(world, owner, e, dmg, "Phoenix Flames");
                    if (e.isAlive()) e.setOnFireFor(6);
                }
            }
        }, () -> PHOENIX_UNTIL.remove(id));
        return true;
    }

    private static void phoenixRevive(ServerPlayerEntity sp, ServerWorld w) {
        UUID id = sp.getUuid();
        double radius = lerp(8, 25, scale(w.getServer()).p);
        PHOENIX_UNTIL.remove(id);
        sp.setHealth(sp.getMaxHealth());
        REVIVE_HEALTH.put(id, sp.getMaxHealth());
        sp.extinguish();
        clearNegatives(sp);
        fx(sp, StatusEffects.RESISTANCE, 5, ticks(3));
        for (LivingEntity e : foes(sp, w, radius)) slay(w, sp, e, "Phoenix Rebirth");
        particles(w, ParticleTypes.TOTEM_OF_UNDYING, pos(sp).add(0, 1, 0), 80, 1.0, 0.5);
        particles(w, ParticleTypes.FLAME, pos(sp).add(0, 1, 0), 80, radius * 0.2, 0.2);
        sound(w, pos(sp), SoundEvents.ITEM_TOTEM_USE, 1.2f, 1.0f);
        bar(sp, "You rise from the ashes!", Formatting.GOLD);
        cancelActives(id, "Phoenix");
    }

    private static boolean fbSupernova(ServerPlayerEntity o, ServerWorld w, Scale s) {
        double radius = 55;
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
                for (LivingEntity e : foes(owner, world, radius)) slay(world, owner, e, "Supernova");
                world.spawnParticles(ParticleTypes.EXPLOSION_EMITTER, c.x, c.y, c.z, 20, 8.0, 2.0, 8.0, 0.0);
                ring(world, ParticleTypes.FLAME, c, radius * 0.5, 120);
                sound(world, c, SoundEvents.ENTITY_GENERIC_EXPLODE.value(), 2.0f, 0.5f);
            }
        }, () -> { });
        return true;
    }

    // ======================================================================
    // 2. JOHNNY
    // ======================================================================

    private static MobEntity spawnAlly(ServerPlayerEntity o, ServerWorld w, EntityType<? extends MobEntity> type,
                                       Vec3d at, int lifeTicks) {
        MobEntity m = type.create(w, SpawnReason.MOB_SUMMONED);
        if (m == null) return null;
        m.setPosition(at.x, at.y, at.z);
        m.setYaw(o.getYaw());
        m.equipStack(EquipmentSlot.MAINHAND, new ItemStack(type == EntityType.VEX ? Items.IRON_SWORD : Items.IRON_AXE));
        m.setCustomName(Text.literal(type == EntityType.VEX ? "Wraith" : "Johnny"));
        m.setCustomNameVisible(true);
        m.setPersistent();
        m.addCommandTag(ALLY_TAG);
        ALLY_TO_OWNER.put(m.getUuid(), o.getUuid());
        if (lifeTicks > 0) ALLY_EXPIRE.put(m.getUuid(), TICK + lifeTicks);
        w.spawnEntity(m);
        return m;
    }

    private static void statAlly(MobEntity m, double p) {
        fx(m, StatusEffects.SPEED, lerpI(0, 10, p), StatusEffectInstance.INFINITE);
        fx(m, StatusEffects.STRENGTH, lerpI(0, 50, p), StatusEffectInstance.INFINITE);
        fx(m, StatusEffects.RESISTANCE, lerpI(0, 4, p), StatusEffectInstance.INFINITE);
        fx(m, StatusEffects.REGENERATION, lerpI(0, 3, p), StatusEffectInstance.INFINITE);
        fx(m, StatusEffects.HEALTH_BOOST, lerpI(0, 25, p), StatusEffectInstance.INFINITE);
        if (p > 0.3) fx(m, StatusEffects.FIRE_RESISTANCE, 1, StatusEffectInstance.INFINITE);
        m.setHealth(m.getMaxHealth());
    }

    private static MobEntity summonJohnny(ServerPlayerEntity o, ServerWorld w, Scale s) {
        MobEntity j = spawnAlly(o, w, EntityType.VINDICATOR, pos(o).add(1.0, 0, 0), 0);
        if (j == null) return null;
        statAlly(j, s.p);
        OWNER_TO_JOHNNY.put(o.getUuid(), j.getUuid());
        JOHNNY_WANTED.add(o.getUuid());
        JOHNNY_RESPAWN.remove(o.getUuid());
        particles(w, ParticleTypes.CLOUD, pos(j).add(0, 1, 0), 30, 0.5, 0.05);
        sound(w, pos(o), SoundEvents.ENTITY_EVOKER_PREPARE_SUMMON, 1.0f, 1.0f);
        return j;
    }

    private static boolean jPrimary(ServerPlayerEntity o, ServerWorld w, Scale s) {
        if (findJohnny(w.getServer(), o.getUuid()) != null) {
            recallJohnny(o, w, s);
            return false; // recall is free
        }
        return summonJohnny(o, w, s) != null;
    }

    private static boolean jDismiss(ServerPlayerEntity o, ServerWorld w, Scale s) {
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

    private static Entity findEntity(MinecraftServer server, UUID id) {
        for (ServerWorld w : server.getWorlds()) {
            Entity e = w.getEntity(id);
            if (e != null) return e;
        }
        return null;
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
        if (owner != null && id.equals(OWNER_TO_JOHNNY.get(owner))) OWNER_TO_JOHNNY.remove(owner);
    }

    private static void removeAlly(MinecraftServer server, UUID id) {
        Entity e = findEntity(server, id);
        if (e != null) e.discard();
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

    private static boolean validAllyTarget(ServerPlayerEntity owner, LivingEntity t) {
        if (t == null || !t.isAlive() || t == owner || t.isSpectator()) return false;
        if (ALLY_TO_OWNER.containsKey(t.getUuid())) return false;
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
                Long at = JOHNNY_RESPAWN.get(ownerId);
                if (at == null) {
                    JOHNNY_RESPAWN.put(ownerId, TICK + 200);
                    bar(owner, "Johnny has fallen... he will return.", Formatting.GRAY);
                } else if (TICK >= at) {
                    JOHNNY_RESPAWN.remove(ownerId);
                    summonJohnny(owner, (ServerWorld) owner.getEntityWorld(), scale(server));
                }
            } else {
                JOHNNY_RESPAWN.remove(ownerId);
            }
        }
        for (Map.Entry<UUID, UUID> en : new ArrayList<>(ALLY_TO_OWNER.entrySet())) {
            steerAlly(server, en.getKey(), en.getValue());
        }
    }

    private static void steerAlly(MinecraftServer server, UUID allyId, UUID ownerId) {
        ServerPlayerEntity owner = server.getPlayerManager().getPlayer(ownerId);
        Entity ent = findEntity(server, allyId);
        if (ent == null || !ent.isAlive()) {
            forgetAlly(allyId);
            return;
        }
        if (owner == null || !(ent instanceof MobEntity m)) {
            removeAlly(server, allyId);
            return;
        }
        ServerWorld mw = (ServerWorld) m.getEntityWorld();
        ServerWorld ow = (ServerWorld) owner.getEntityWorld();
        boolean isJohnny = allyId.equals(OWNER_TO_JOHNNY.get(ownerId));
        if (mw != ow) {
            removeAlly(server, allyId);
            if (isJohnny) summonJohnny(owner, ow, scale(server));
            return;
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

        // Rush dash: blink next to a far target
        if (t != null && TICK >= ALLY_DASH.getOrDefault(allyId, 0L)) {
            double d2 = m.squaredDistanceTo(t);
            if (d2 > 6 * 6 && d2 < 30 * 30) {
                Vec3d tp0 = pos(t);
                Vec3d away = pos(m).subtract(tp0);
                Vec3d dir = new Vec3d(away.x, 0, away.z);
                dir = dir.lengthSquared() < 1.0E-4 ? new Vec3d(1, 0, 0) : dir.normalize();
                Vec3d dest = tp0.add(dir.multiply(1.8));
                if (hasRoom(mw, m, dest)) {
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

    private static boolean jWarCry(ServerPlayerEntity o, ServerWorld w, Scale s) {
        double p = s.p;
        int dur = ticks(lerp(8, 20, p));
        fx(o, StatusEffects.STRENGTH, lerpI(1, 8, p), dur);
        fx(o, StatusEffects.SPEED, lerpI(1, 3, p), dur);
        for (MobEntity m : alliesOf(w.getServer(), o.getUuid())) {
            fx(m, StatusEffects.STRENGTH, lerpI(2, 20, p), dur);
            fx(m, StatusEffects.SPEED, 3, dur);
            particles(w, ParticleTypes.ANGRY_VILLAGER, pos(m).add(0, 1.5, 0), 10, 0.4, 0.0);
        }
        double r = lerp(8, 20, p);
        Vec3d c = pos(o);
        for (LivingEntity e : foesAt(o, w, c, r)) {
            foeFx(o, e, StatusEffects.WEAKNESS, 2, dur, "War Cry");
            hurt(w, o, e, lerp(2, 40, p), "War Cry");
            if (e.isAlive()) pushAway(e, c, 0.9);
        }
        ring(w, ParticleTypes.ANGRY_VILLAGER, c.add(0, 1, 0), Math.min(r, 8), 30);
        sound(w, c, SoundEvents.ENTITY_RAVAGER_ROAR, 1.5f, 0.9f);
        return true;
    }

    private static boolean jReinforce(ServerPlayerEntity o, ServerWorld w, Scale s) {
        double p = s.p;
        int count = lerpI(2, 4, p);
        int life = ticks(lerp(15, 30, p));
        int made = 0;
        for (int i = 0; i < count; i++) {
            double a = Math.PI * 2 * i / count;
            Vec3d at = pos(o).add(Math.cos(a) * 2.5, 0, Math.sin(a) * 2.5);
            MobEntity m = spawnAlly(o, w, EntityType.VINDICATOR, at, life);
            if (m != null) {
                statAlly(m, p);
                particles(w, ParticleTypes.CLOUD, pos(m).add(0, 1, 0), 15, 0.4, 0.05);
                made++;
            }
        }
        sound(w, pos(o), SoundEvents.ENTITY_EVOKER_PREPARE_SUMMON, 1.0f, 0.8f);
        return made > 0;
    }

    private static boolean jRush(ServerPlayerEntity o, ServerWorld w, Scale s) {
        double p = s.p;
        MobEntity j = findJohnny(w.getServer(), o.getUuid());
        if (j == null || j.getEntityWorld() != w) {
            bar(o, "Summon Johnny first.", Formatting.RED);
            return false;
        }
        LivingEntity t = nearestFoe(o, w, pos(j), 45, Set.of());
        if (t == null) {
            bar(o, "No target for Johnny.", Formatting.RED);
            return false;
        }
        j.getNavigation().stop();
        j.refreshPositionAfterTeleport(t.getX(), t.getY(), t.getZ());
        Vec3d jc = pos(j);
        for (LivingEntity e : foesAt(o, w, jc, 9)) {
            hurt(w, o, e, lerp(20, 320, p), "Johnny's Rush");
            if (e.isAlive()) pushAway(e, jc, 1.4);
        }
        ring(w, ParticleTypes.SWEEP_ATTACK, jc.add(0, 1, 0), 6, 16);
        particles(w, ParticleTypes.CLOUD, jc.add(0, 1, 0), 40, 1.0, 0.1);
        sound(w, jc, SoundEvents.ENTITY_RAVAGER_ROAR, 1.2f, 1.2f);
        return true;
    }

    private static boolean jTitan(ServerPlayerEntity o, ServerWorld w, Scale s) {
        double p = s.p;
        MinecraftServer server = w.getServer();
        UUID id = o.getUuid();
        MobEntity j = findJohnny(server, id);
        if (j == null) {
            bar(o, "Summon Johnny first.", Formatting.RED);
            return false;
        }
        int dur = ticks(lerp(12, 25, p));
        EntityAttributeInstance sc = j.getAttributeInstance(EntityAttributes.SCALE);
        if (sc != null) sc.setBaseValue(3.0);
        fx(j, StatusEffects.HEALTH_BOOST, 40, dur);
        fx(j, StatusEffects.STRENGTH, 60, dur);
        fx(j, StatusEffects.RESISTANCE, 4, dur);
        j.setHealth(j.getMaxHealth());
        double stomp = lerp(5, 100, p);
        sound(w, pos(j), SoundEvents.ENTITY_RAVAGER_ROAR, 1.5f, 0.5f);
        startActive(o, w, "Titan Johnny", dur, (owner, world, el) -> {
            if (el % 10 != 0) return;
            MobEntity jj = findJohnny(server, id);
            if (jj == null || jj.getEntityWorld() != world) return;
            Vec3d jc = pos(jj);
            for (LivingEntity e : foesAt(owner, world, jc, 6)) {
                hurt(world, owner, e, stomp, "Titan Stomp");
                if (e.isAlive()) pushAway(e, jc, 0.9);
            }
            ring(world, ParticleTypes.CLOUD, jc.add(0, 0.2, 0), 5, 24);
        }, () -> {
            MobEntity jj = findJohnny(server, id);
            if (jj != null) {
                EntityAttributeInstance sc2 = jj.getAttributeInstance(EntityAttributes.SCALE);
                if (sc2 != null) sc2.setBaseValue(1.0);
            }
        });
        return true;
    }

    private static boolean jLegion(ServerPlayerEntity o, ServerWorld w, Scale s) {
        int count = 6;
        int life = ticks(30);
        int made = 0;
        for (int i = 0; i < count; i++) {
            double a = Math.PI * 2 * i / count;
            Vec3d at = pos(o).add(Math.cos(a) * 3.5, 0, Math.sin(a) * 3.5);
            MobEntity m = spawnAlly(o, w, EntityType.VINDICATOR, at, life);
            if (m != null) {
                statAlly(m, 1.0);
                particles(w, ParticleTypes.SOUL, pos(m).add(0, 1, 0), 20, 0.4, 0.05);
                made++;
            }
        }
        ring(w, ParticleTypes.SOUL, pos(o).add(0, 0.3, 0), 3.5, 40);
        sound(w, pos(o), SoundEvents.ENTITY_EVOKER_PREPARE_SUMMON, 1.5f, 0.6f);
        return made > 0;
    }

    // ======================================================================
    // 3. TIME STOP
    // ======================================================================

    private static boolean isFreezable(ServerPlayerEntity owner, Entity x) {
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

        private static void freezeScan(ServerPlayerEntity owner, ServerWorld world, double radius, Map<UUID, Frozen> frozen) {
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

    private static void releaseFrozen(ServerWorld w, Map<UUID, Frozen> frozen, double echo) {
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
                trueDamage(w, le, (float) (stored * echo));
                particles(w, ParticleTypes.CRIT, mid(le), 25, 0.4, 0.4);
            }
        }
        frozen.clear();
    }

    private static boolean startTimeStop(ServerPlayerEntity o, ServerWorld w, Scale s, double radius, int dur,
                                         boolean oneHit, double echo, String label) {
        double p = s.p;
        UUID id = o.getUuid();
        int bd = dur + 10;
        fx(o, StatusEffects.RESISTANCE, 5, bd);
        fx(o, StatusEffects.SPEED, lerpI(1, 5, p), bd);
        fx(o, StatusEffects.STRENGTH, lerpI(1, 20, p), bd);
        fx(o, StatusEffects.HASTE, lerpI(1, 10, p), bd);

        Map<UUID, Frozen> frozen = new HashMap<>();
        TS_OWNERS.add(id);
        if (oneHit) TS_ONEHIT.add(id);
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
            releaseFrozen(w, frozen, echo);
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

    private static boolean tsPrimary(ServerPlayerEntity o, ServerWorld w, Scale s) {
        double p = s.p;
        return startTimeStop(o, w, s, lerp(5, 40, p), ticks(lerp(2, 10, p)), true, 0.0, "Time Stop");
    }

    private static boolean tsWorldStop(ServerPlayerEntity o, ServerWorld w, Scale s) {
        return startTimeStop(o, w, s, 60.0, ticks(15), false, 3.0, "World Stop");
    }

    private static boolean tsSlowField(ServerPlayerEntity o, ServerWorld w, Scale s) {
        double p = s.p;
        double r = lerp(8, 28, p);
        int dur = ticks(lerp(5, 12, p));
        int slow = lerpI(3, 7, p);
        fx(o, StatusEffects.SPEED, 3, dur);
        sound(w, pos(o), SoundEvents.BLOCK_BEACON_ACTIVATE, 1.0f, 0.7f);
        startActive(o, w, "Slow Field", dur, (owner, world, el) -> {
            Vec3d c = pos(owner);
            if (el % 5 == 0) {
                for (LivingEntity e : foesAt(owner, world, c, r)) {
                    foeFx(owner, e, StatusEffects.SLOWNESS, slow, 30, "Time Slow");
                    fx(e, StatusEffects.WEAKNESS, 2, 30);
                }
                ring(world, ParticleTypes.ENCHANT, c.add(0, 0.3, 0), r, 40);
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

    private static boolean tsStasis(ServerPlayerEntity o, ServerWorld w, Scale s) {
        double p = s.p;
        LivingEntity t = lookTarget(o, w, lerp(20, 50, p));
        if (t == null || FROZEN_GLOBAL.contains(t.getUuid())) {
            bar(o, "No target in range.", Formatting.RED);
            return false;
        }
        int dur = ticks(lerp(4, 10, p));
        float pct = (float) lerp(0.2, 0.6, p);
        Map<UUID, Frozen> frozen = new HashMap<>();
        addFrozen(frozen, t);
        alert(t, o, "Stasis");
        sound(w, pos(o), SoundEvents.BLOCK_BEACON_ACTIVATE, 1.0f, 1.2f);
        startActive(o, w, "Stasis", dur, (owner, world, el) -> {
            holdFrozen(world, frozen);
            if (el % 10 == 0 && t.isAlive()) {
                particles(world, ParticleTypes.ENCHANT, mid(t), 20, 0.6, 0.2);
            }
        }, () -> {
            releaseFrozen(w, frozen, 0.0);
            if (t.isAlive()) {
                trueDamage(w, t, t.getMaxHealth() * pct);
                particles(w, ParticleTypes.CRIT, mid(t), 30, 0.5, 0.4);
            }
        });
        return true;
    }

    private static boolean tsAccelerate(ServerPlayerEntity o, ServerWorld w, Scale s) {
        double p = s.p;
        int dur = ticks(lerp(6, 10, p));
        fx(o, StatusEffects.SPEED, lerpI(4, 8, p), dur);
        fx(o, StatusEffects.HASTE, 10, dur);
        fx(o, StatusEffects.STRENGTH, lerpI(3, 9, p), dur);
        fx(o, StatusEffects.RESISTANCE, 3, dur);
        sound(w, pos(o), SoundEvents.ENTITY_FIREWORK_ROCKET_LAUNCH, 1.0f, 0.6f);
        startActive(o, w, "Accelerate", dur, (owner, world, el) -> {
            Vec3d c = pos(owner).add(0, 1, 0);
            world.spawnParticles(ParticleTypes.END_ROD, c.x, c.y, c.z, 6, 0.3, 0.5, 0.3, 0.02);
            if (el % 10 == 0) {
                for (LivingEntity e : foesAt(owner, world, pos(owner), 6.0)) {
                    foeFx(owner, e, StatusEffects.SLOWNESS, 4, 25, "Time Drag");
                }
            }
        }, () -> { });
        return true;
    }

    private static boolean tsBarrage(ServerPlayerEntity o, ServerWorld w, Scale s) {
        double p = s.p;
        double r = lerp(15, 35, p);
        double dmg = lerp(4, 60, p);
        int dur = ticks(lerp(2, 4, p));
        sound(w, pos(o), SoundEvents.ENTITY_EVOKER_CAST_SPELL, 1.2f, 1.5f);
        startActive(o, w, "Time Blades", dur, (owner, world, el) -> {
            if (el % 4 != 0) return;
            for (LivingEntity e : foes(owner, world, r)) {
                line(world, ParticleTypes.CRIT, owner.getEyePos(), mid(e), 1.0);
                chip(world, owner, e, dmg, "Time Blades");
                fx(e, StatusEffects.SLOWNESS, 3, 30);
                world.spawnParticles(ParticleTypes.SWEEP_ATTACK, e.getX(), e.getY() + 1, e.getZ(), 1, 0, 0, 0, 0);
            }
        }, () -> { });
        return true;
    }

    // ======================================================================
    // 4. DARK DOMAIN
    // ======================================================================

    private static boolean startDomain(ServerPlayerEntity o, ServerWorld w, Scale s, double r, int dur, int slow,
                                       double dmg, double pct, boolean lethalEnd, String label) {
        double p = s.p;
        int regen = lerpI(0, 3, p);
        int speed = lerpI(0, 3, p);
        int str = lerpI(0, 3, p);
        Set<UUID> locked = new HashSet<>();
        for (LivingEntity e : foes(o, w, r)) {
            locked.add(e.getUuid());
            alert(e, o, label);
        }
        sound(w, pos(o), SoundEvents.ENTITY_WARDEN_EMERGE, 1.5f, 0.8f);

        startActive(o, w, label, dur, (owner, world, el) -> {
            Vec3d c = pos(owner);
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

            // Sure-hit pulse every second
            if (el % 20 == 0) {
                for (LivingEntity e : foes(owner, world, r)) {
                    foeFx(owner, e, StatusEffects.DARKNESS, 1, 60, label);
                    fx(e, StatusEffects.SLOWNESS, slow, 40);
                    hurt(world, owner, e, dmg + e.getMaxHealth() * pct, label);
                }
                fx(owner, StatusEffects.REGENERATION, regen, 40);
                fx(owner, StatusEffects.SPEED, speed, 40);
                fx(owner, StatusEffects.STRENGTH, str, 40);
            }

            // Collapse on the final tick
            if (el == dur - 1) {
                for (LivingEntity e : foes(owner, world, r)) {
                    if (lethalEnd) {
                        slay(world, owner, e, label);
                    } else {
                        hurt(world, owner, e, dmg * 2.0, label);
                    }
                }
                world.spawnParticles(ParticleTypes.SONIC_BOOM, c.x, c.y + 1.0, c.z, 1, 0, 0, 0, 0);
                sound(world, c, SoundEvents.ENTITY_WARDEN_SONIC_BOOM, 1.5f, 0.8f);
            }
        }, () -> { });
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

    private static boolean dmPrimary(ServerPlayerEntity o, ServerWorld w, Scale s) {
        double p = s.p;
        return startDomain(o, w, s, lerp(6, 35, p), ticks(lerp(4, 12, p)), lerpI(0, 4, p),
                lerp(2, 20, p), 0.0, false, "Dark Domain");
    }

    private static boolean dmAbyss(ServerPlayerEntity o, ServerWorld w, Scale s) {
        return startDomain(o, w, s, 50.0, ticks(10), 7, 30.0, 0.15, true, "Abyss Domain");
    }

    private static boolean dmGrasp(ServerPlayerEntity o, ServerWorld w, Scale s) {
        double p = s.p;
        double r = lerp(10, 25, p);
        int dur = ticks(lerp(2.5, 6, p));
        double dmg = lerp(5, 80, p);
        List<LivingEntity> list = foes(o, w, r);
        if (list.isEmpty()) {
            bar(o, "No enemies nearby.", Formatting.RED);
            return false;
        }
        for (LivingEntity e : list) {
            foeFx(o, e, StatusEffects.SLOWNESS, 7, dur, "Shadow Grasp");
            fx(e, StatusEffects.DARKNESS, 1, dur);
            fx(e, StatusEffects.WEAKNESS, 2, dur);
            hurt(w, o, e, dmg, "Shadow Grasp");
            particles(w, ParticleTypes.SQUID_INK, pos(e).add(0, 0.5, 0), 25, 0.4, 0.05);
        }
        sound(w, pos(o), SoundEvents.ENTITY_WARDEN_EMERGE, 1.0f, 1.2f);
        return true;
    }

    private static boolean dmStep(ServerPlayerEntity o, ServerWorld w, Scale s) {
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
        hurt(w, o, t, lerp(30, 350, p), "Umbral Step");
        if (t.isAlive()) {
            foeFx(o, t, StatusEffects.BLINDNESS, 1, ticks(5), "Umbral Step");
            fx(t, StatusEffects.SLOWNESS, 3, ticks(3));
        }
        particles(w, ParticleTypes.SQUID_INK, dest.add(0, 1, 0), 30, 0.4, 0.1);
        particles(w, ParticleTypes.SWEEP_ATTACK, pos(t).add(0, 1, 0), 3, 0.3, 0.0);
        sound(w, dest, SoundEvents.ENTITY_ENDERMAN_TELEPORT, 1.0f, 0.6f);
        return true;
    }

    private static boolean dmEclipse(ServerPlayerEntity o, ServerWorld w, Scale s) {
        double p = s.p;
        double r = lerp(20, 35, p);
        int dur = ticks(lerp(6, 12, p));
        double dmg = lerp(3, 60, p);
        fx(o, StatusEffects.INVISIBILITY, 1, dur);
        fx(o, StatusEffects.REGENERATION, 3, dur);
        fx(o, StatusEffects.SPEED, 3, dur);
        fx(o, StatusEffects.STRENGTH, 3, dur);
        sound(w, pos(o), SoundEvents.ENTITY_WARDEN_EMERGE, 1.5f, 0.6f);
        startActive(o, w, "Eclipse", dur, (owner, world, el) -> {
            Vec3d c = pos(owner);
            if (el % 4 == 0) domainParticles(world, c, r);
            if (el % 10 == 0) {
                for (LivingEntity e : foes(owner, world, r)) {
                    foeFx(owner, e, StatusEffects.DARKNESS, 1, 40, "Eclipse");
                    fx(e, StatusEffects.WEAKNESS, 3, 40);
                    fx(e, StatusEffects.SLOWNESS, 3, 40);
                    hurt(world, owner, e, dmg, "Eclipse");
                }
            }
        }, () -> { });
        return true;
    }

    private static boolean dmWraiths(ServerPlayerEntity o, ServerWorld w, Scale s) {
        double p = s.p;
        int count = lerpI(3, 6, p);
        int life = ticks(20);
        int made = 0;
        for (int i = 0; i < count; i++) {
            double a = Math.PI * 2 * i / count;
            Vec3d at = pos(o).add(Math.cos(a) * 2.0, 1.5, Math.sin(a) * 2.0);
            MobEntity m = spawnAlly(o, w, EntityType.VEX, at, life);
            if (m != null) {
                statAlly(m, p);
                particles(w, ParticleTypes.SCULK_SOUL, pos(m).add(0, 0.5, 0), 15, 0.3, 0.05);
                made++;
            }
        }
        sound(w, pos(o), SoundEvents.ENTITY_EVOKER_PREPARE_SUMMON, 1.2f, 0.5f);
        return made > 0;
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
        double p = scale(w.getServer()).p;
        Snap sn = rewindSnap(id, w);
        if (sn != null) tp(sp, sn.pos());
        float hp = sp.getMaxHealth() * 0.6f;
        sp.setHealth(hp);
        REVIVE_HEALTH.put(id, hp);
        sp.extinguish();
        clearNegatives(sp);
        fx(sp, StatusEffects.RESISTANCE, 5, ticks(3));
        fx(sp, StatusEffects.SLOW_FALLING, 1, ticks(5));
        SECOND_CHANCE.put(id, TICK + ticks(lerp(150, 75, p)));
        particles(w, ParticleTypes.TOTEM_OF_UNDYING, pos(sp).add(0, 1, 0), 60, 0.8, 0.4);
        sound(w, pos(sp), SoundEvents.ITEM_TOTEM_USE, 1.0f, 1.3f);
        bar(sp, "Second Chance - time rewinds!", Formatting.LIGHT_PURPLE);
    }

    private static boolean rwPrimary(ServerPlayerEntity o, ServerWorld w, Scale s) {
        double p = s.p;
        Snap sn = rewindSnap(o.getUuid(), w);
        if (sn == null) {
            bar(o, "Not enough history yet.", Formatting.RED);
            return false;
        }
        Vec3d from = pos(o);
        double r = lerp(5, 16, p);
        double dmg = lerp(10, 260, p);
        for (LivingEntity e : foesAt(o, w, from, r)) {
            hurt(w, o, e, dmg, "Rewind Shockwave");
            foeFx(o, e, StatusEffects.SLOWNESS, 3, 60, "Rewind Shockwave");
            if (e.isAlive()) pushAway(e, from, 0.8);
        }
        ring(w, ParticleTypes.REVERSE_PORTAL, from.add(0, 1, 0), r, 50);
        particles(w, ParticleTypes.REVERSE_PORTAL, from.add(0, 1, 0), 40, 0.5, 0.3);
        tp(o, sn.pos());
        o.setVelocity(Vec3d.ZERO);
        o.setHealth(Math.min(o.getMaxHealth(), Math.max(o.getHealth(), sn.health())));
        o.extinguish();
        clearNegatives(o);
        fx(o, StatusEffects.SLOW_FALLING, 1, ticks(4));
        particles(w, ParticleTypes.REVERSE_PORTAL, sn.pos().add(0, 1, 0), 40, 0.5, 0.3);
        sound(w, sn.pos(), SoundEvents.ENTITY_ENDERMAN_TELEPORT, 1.0f, 0.5f);
        return true;
    }

    private static boolean rwAnchor(ServerPlayerEntity o, ServerWorld w, Scale s) {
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
        o.heal((float) lerp(8, 100, s.p));
        clearNegatives(o);
        fx(o, StatusEffects.SLOW_FALLING, 1, ticks(4));
        particles(w, ParticleTypes.REVERSE_PORTAL, a.pos().add(0, 1, 0), 40, 0.4, 0.2);
        sound(w, a.pos(), SoundEvents.ENTITY_ENDERMAN_TELEPORT, 1.0f, 0.8f);
        return true;
    }

    private static boolean rwLoop(ServerPlayerEntity o, ServerWorld w, Scale s) {
        double p = s.p;
        UUID id = o.getUuid();
        int dur = ticks(lerp(5, 10, p));
        double r = lerp(10, 25, p);
        double mult = lerp(1.5, 3.0, p);
        double minDmg = lerp(10, 100, p);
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

    private static boolean rwEntropy(ServerPlayerEntity o, ServerWorld w, Scale s) {
        double p = s.p;
        double r = lerp(10, 25, p);
        double pct = lerp(0.25, 0.7, p);
        List<LivingEntity> list = foes(o, w, r);
        if (list.isEmpty()) {
            bar(o, "No enemies nearby.", Formatting.RED);
            return false;
        }
        for (LivingEntity e : list) {
            hurt(w, o, e, e.getMaxHealth() * pct, "Entropy");
            if (e.isAlive()) {
                foeFx(o, e, StatusEffects.WITHER, 3, 100, "Entropy");
                fx(e, StatusEffects.SLOWNESS, 2, 100);
            }
            particles(w, ParticleTypes.SOUL, mid(e), 20, 0.4, 0.05);
        }
        sound(w, pos(o), SoundEvents.ENTITY_WARDEN_SONIC_BOOM, 0.8f, 1.5f);
        return true;
    }

    private static boolean rwOverclock(ServerPlayerEntity o, ServerWorld w, Scale s) {
        long[] r = readyArr(o.getUuid());
        for (int i = 0; i < r.length; i++) {
            if (i != 4) r[i] = 0;
        }
        int dur = ticks(8);
        fx(o, StatusEffects.HASTE, 5, dur);
        fx(o, StatusEffects.SPEED, 3, dur);
        fx(o, StatusEffects.STRENGTH, 3, dur);
        o.heal((float) lerp(10, 100, s.p));
        particles(w, ParticleTypes.END_ROD, pos(o).add(0, 1, 0), 50, 0.6, 0.1);
        sound(w, pos(o), SoundEvents.BLOCK_BEACON_POWER_SELECT, 1.2f, 1.5f);
        bar(o, "Cooldowns refreshed!", Formatting.LIGHT_PURPLE);
        return true;
    }

    private static boolean rwParadox(ServerPlayerEntity o, ServerWorld w, Scale s) {
        double radius = 45;
        int dur = ticks(2);
        fx(o, StatusEffects.RESISTANCE, 5, dur + ticks(2));
        sound(w, pos(o), SoundEvents.ENTITY_WARDEN_EMERGE, 1.5f, 0.5f);
        startActive(o, w, "Paradox", dur, (owner, world, el) -> {
            double rr = radius * ((double) el / dur);
            ring(world, ParticleTypes.REVERSE_PORTAL, pos(owner).add(0, 1, 0), Math.max(1.0, rr * 0.5), 60);
            if (el == dur - 1) {
                for (LivingEntity e : foes(owner, world, radius)) slay(world, owner, e, "Paradox");
                owner.setHealth(owner.getMaxHealth());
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
    private static int doBlink(ServerPlayerEntity o, ServerWorld w, Scale s) {
        double p = s.p;
        double range = lerp(16, 150, p);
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

        // Path slash: guaranteed damage to everything the flash passes through
        Vec3d a = from.add(0, 1, 0);
        Vec3d b = landing.add(0, 1, 0);
        double pathDmg = lerp(15, 450, p);
        double width = lerp(2.2, 4.0, p);
        for (LivingEntity e : w.getEntitiesByClass(LivingEntity.class, new Box(from, landing).expand(width + 1.0),
                x -> validFoe(o, x))) {
            if (distToSegment(mid(e), a, b) <= width) {
                chip(w, o, e, pathDmg, "Blink Slash");
                if (!e.isAlive()) kills++;
            }
        }
        line(w, ParticleTypes.PORTAL, a, b, 1.2);
        line(w, ParticleTypes.SWEEP_ATTACK, a, b, 4.0);

        // Depart
        particles(w, ParticleTypes.PORTAL, a, 40, 0.4, 0.3);
        sound(w, from, SoundEvents.ENTITY_ENDERMAN_TELEPORT, 1.0f, 1.0f);
        o.setVelocity(Vec3d.ZERO);
        tp(o, landing);
        particles(w, ParticleTypes.REVERSE_PORTAL, landing.add(0, 1, 0), 40, 0.4, 0.3);
        sound(w, landing, SoundEvents.ENTITY_ENDERMAN_TELEPORT, 1.0f, 1.3f);

        fx(o, StatusEffects.RESISTANCE, 5, ticks(3));
        fx(o, StatusEffects.SPEED, lerpI(2, 6, p), ticks(4));
        fx(o, StatusEffects.SLOW_FALLING, 1, ticks(5));

        // Landing blast
        double br = lerp(4, 12, p);
        double bd = lerp(10, 500, p);
        for (LivingEntity e : foesAt(o, w, landing, br)) {
            hurt(w, o, e, bd, "Blink Blast");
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

        // Afterimage: a phantom of you left behind detonates a moment later
        double ar = lerp(3, 8, p);
        double ad = lerp(10, 250, p);
        startActive(o, w, "Afterimage", 14, (owner, world, el) -> {
            if (el % 3 == 0) particles(world, ParticleTypes.END_ROD, from.add(0, 1, 0), 6, 0.3, 0.02);
        }, () -> {
            for (LivingEntity e : foesAt(o, w, from, ar)) {
                hurt(w, o, e, ad, "Afterimage");
            }
            ring(w, ParticleTypes.CRIT, from.add(0, 0.4, 0), ar, 30);
            sound(w, from, SoundEvents.ENTITY_PLAYER_ATTACK_SWEEP, 1.0f, 0.8f);
        });
        return kills;
    }

    private static boolean blPrimary(ServerPlayerEntity o, ServerWorld w, Scale s) {
        double p = s.p;
        UUID id = o.getUuid();
        int max = lerpI(2, 4, p);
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

    private static boolean blFlurry(ServerPlayerEntity o, ServerWorld w, Scale s) {
        double p = s.p;
        double r = lerp(16, 45, p);
        int strikes = lerpI(5, 14, p);
        double dmg = lerp(15, 350, p);
        if (foes(o, w, r).isEmpty()) {
            bar(o, "No enemies nearby.", Formatting.RED);
            return false;
        }
        final Vec3d origin = pos(o);
        int dur = strikes * 3 + 4;
        fx(o, StatusEffects.RESISTANCE, 5, dur + 20);
        fx(o, StatusEffects.SPEED, 4, dur + 20);
        Set<UUID> hit = new HashSet<>();
        int[] n = {0};
        sound(w, origin, SoundEvents.ENTITY_ENDERMAN_TELEPORT, 1.0f, 1.5f);
        startActive(o, w, "Phantom Flurry", dur, (owner, world, el) -> {
            owner.setVelocity(Vec3d.ZERO);
            if (el % 3 != 0 || n[0] >= strikes) return;
            LivingEntity t = nearestFoe(owner, world, pos(owner), r, hit);
            if (t == null) {
                hit.clear();
                t = nearestFoe(owner, world, pos(owner), r, hit);
            }
            if (t == null) {
                n[0] = strikes;
                return;
            }
            hit.add(t.getUuid());
            Vec3d dest = landNear(world, owner, t);
            line(world, ParticleTypes.CRIT, pos(owner).add(0, 1, 0), dest.add(0, 1, 0), 0.8);
            tp(owner, dest);
            chip(world, owner, t, dmg, "Phantom Flurry");
            world.spawnParticles(ParticleTypes.SWEEP_ATTACK, t.getX(), t.getY() + 1, t.getZ(), 2, 0.3, 0.3, 0.3, 0.0);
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

    private static boolean blSwap(ServerPlayerEntity o, ServerWorld w, Scale s) {
        double p = s.p;
        LivingEntity t = lookTarget(o, w, lerp(25, 70, p));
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
        hurt(w, o, t, lerp(20, 300, p), "Swap");
        fx(o, StatusEffects.RESISTANCE, 5, ticks(2));
        fx(o, StatusEffects.SPEED, 3, ticks(3));
        particles(w, ParticleTypes.PORTAL, mine.add(0, 1, 0), 30, 0.4, 0.2);
        particles(w, ParticleTypes.PORTAL, theirs.add(0, 1, 0), 30, 0.4, 0.2);
        sound(w, theirs, SoundEvents.ENTITY_ENDERMAN_TELEPORT, 1.0f, 0.9f);
        return true;
    }

    private static boolean blPhase(ServerPlayerEntity o, ServerWorld w, Scale s) {
        double p = s.p;
        int dur = ticks(lerp(5, 10, p));
        double dmg = lerp(10, 200, p);
        fx(o, StatusEffects.INVISIBILITY, 1, dur);
        fx(o, StatusEffects.SPEED, lerpI(3, 7, p), dur);
        fx(o, StatusEffects.RESISTANCE, 5, dur);
        fx(o, StatusEffects.JUMP_BOOST, 2, dur);
        fx(o, StatusEffects.SLOW_FALLING, 1, dur + 40);
        sound(w, pos(o), SoundEvents.ENTITY_ENDERMAN_TELEPORT, 1.0f, 0.5f);
        startActive(o, w, "Phase Walk", dur, (owner, world, el) -> {
            particles(world, ParticleTypes.PORTAL, pos(owner).add(0, 1, 0), 8, 0.4, 0.2);
            if (el % 5 == 0) {
                for (LivingEntity e : foesAt(owner, world, pos(owner), 3.5)) {
                    chip(world, owner, e, dmg, "Phase Walk");
                    fx(e, StatusEffects.SLOWNESS, 3, 20);
                    world.spawnParticles(ParticleTypes.SWEEP_ATTACK, e.getX(), e.getY() + 1, e.getZ(), 1, 0, 0, 0, 0);
                }
            }
        }, () -> { });
        return true;
    }

    private static boolean blSlash(ServerPlayerEntity o, ServerWorld w, Scale s) {
        double p = s.p;
        double range = lerp(30, 110, p);
        double width = lerp(2.5, 5.0, p);
        double dmg = lerp(40, 700, p);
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
                        chip(world, owner, e, dmg, "Dimensional Slash");
                    }
                }
                sound(world, a, SoundEvents.ENTITY_WARDEN_SONIC_BOOM, 0.8f, 1.6f);
            }
        }, () -> { });
        return true;
    }

    private static boolean blCuts(ServerPlayerEntity o, ServerWorld w, Scale s) {
        double r = 40;
        int dur = ticks(5);
        if (foes(o, w, r).isEmpty()) {
            bar(o, "No enemies nearby.", Formatting.RED);
            return false;
        }
        fx(o, StatusEffects.RESISTANCE, 5, dur + 40);
        fx(o, StatusEffects.SPEED, 6, dur + 40);
        fx(o, StatusEffects.SLOW_FALLING, 1, dur + 60);
        Set<UUID> hit = new HashSet<>();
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
                    for (LivingEntity e : foesAt(owner, world, dest, 5.0)) {
                        chip(world, owner, e, 120, "Infinite Cuts");
                        hit.add(e.getUuid());
                        world.spawnParticles(ParticleTypes.SWEEP_ATTACK, e.getX(), e.getY() + 1, e.getZ(),
                                2, 0.4, 0.4, 0.4, 0.0);
                    }
                    sound(world, dest, SoundEvents.ENTITY_PLAYER_ATTACK_SWEEP, 0.8f, 1.5f);
                }
            }
            if (el == dur - 1) {
                for (UUID hid : hit) {
                    Entity x = world.getEntity(hid);
                    if (x instanceof LivingEntity le && le.isAlive()) slay(world, owner, le, "Infinite Cuts");
                }
                particles(world, ParticleTypes.SWEEP_ATTACK, pos(owner).add(0, 1, 0), 20, 2.0, 0.0);
            }
        }, () -> { });
        return true;
    }

    // ======================================================================
    // 7. GRAVITY
    // ======================================================================

    private static boolean gvPrimary(ServerPlayerEntity o, ServerWorld w, Scale s) {
        double p = s.p;
        boolean push = Boolean.TRUE.equals(o.getAttached(ALT_ATTACHMENT));
        double r = lerp(10, 40, p);
        int dur = ticks(lerp(3.5, 9, p));
        double perSec = lerp(3, 90, p);
        double pct = lerp(0.03, 0.2, p);
        double pull = lerp(0.12, 0.3, p);
        int slow = lerpI(2, 6, p);
        int weak = lerpI(1, 5, p);
        double slam = lerp(15, 300, p);
        double slamPct = lerp(0.1, 0.7, p);
        int lev = lerpI(1, 3, p);
        if (foes(o, w, r).isEmpty()) {
            bar(o, "No enemies nearby.", Formatting.RED);
            return false;
        }
        Set<UUID> floated = new HashSet<>();
        sound(w, pos(o), SoundEvents.ENTITY_EVOKER_CAST_SPELL, 1.2f, 0.6f);
        startActive(o, w, push ? "Anti-Gravity" : "Gravity Well", dur, (owner, world, el) -> {
            Vec3d c = pos(owner).add(0, owner.getHeight() * 0.5, 0);
            for (LivingEntity e : foesAt(owner, world, pos(owner), r)) {
                if (FROZEN_GLOBAL.contains(e.getUuid())) continue;
                if (push) {
                    if (el == 0) pushAway(e, pos(owner), lerp(1.4, 3.2, p));
                    if (el % 10 == 0) {
                        foeFx(owner, e, StatusEffects.LEVITATION, lev, 20, "Anti-Gravity");
                        floated.add(e.getUuid());
                    }
                } else {
                    Vec3d to = c.subtract(mid(e));
                    if (to.length() > 1.5) {
                        Vec3d v = to.normalize().multiply(pull);
                        if (!e.isOnGround()) v = v.add(0, -0.1, 0);
                        push(e, v);
                    }
                }
                if (el % 20 == 0) {
                    foeFx(owner, e, StatusEffects.SLOWNESS, slow, 40, push ? "Anti-Gravity" : "Gravity Well");
                    fx(e, StatusEffects.WEAKNESS, weak, 40);
                    hurt(world, owner, e, perSec + e.getMaxHealth() * pct * 0.5, push ? "Anti-Gravity" : "Gravity Well");
                }
            }
            if (el % 4 == 0) {
                particles(world, push ? ParticleTypes.END_ROD : ParticleTypes.REVERSE_PORTAL,
                        pos(owner).add(0, 1, 0), 30, Math.min(r * 0.3, 6), 0.3);
            }
        }, () -> {
            if (push) {
                for (UUID fid : floated) {
                    Entity x = w.getEntity(fid);
                    if (x instanceof LivingEntity le && le.isAlive()) {
                        le.removeStatusEffect(StatusEffects.LEVITATION);
                        launch(le, new Vec3d(0, -2.5, 0));
                        hurt(w, o, le, slam + le.getMaxHealth() * slamPct * 0.5, "Gravity Slam");
                    }
                }
            } else {
                for (LivingEntity e : foesAt(o, w, pos(o), r)) {
                    hurt(w, o, e, slam + e.getMaxHealth() * slamPct, "Gravity Crush");
                    launch(e, new Vec3d(0, -1.5, 0));
                }
            }
            particles(w, ParticleTypes.EXPLOSION, pos(o).add(0, 1, 0), 5, Math.min(r * 0.2, 4), 0.0);
            sound(w, pos(o), SoundEvents.ENTITY_GENERIC_EXPLODE.value(), 1.0f, 0.6f);
        });
        return true;
    }

    private static boolean gvCrush(ServerPlayerEntity o, ServerWorld w, Scale s) {
        double p = s.p;
        LivingEntity t = lookTarget(o, w, lerp(25, 60, p));
        if (t == null) {
            bar(o, "No target in range.", Formatting.RED);
            return false;
        }
        int dur = ticks(lerp(3, 7, p));
        double dmg = lerp(8, 150, p);
        double pct = lerp(0.04, 0.2, p);
        alert(t, o, "Crush");
        sound(w, pos(t), SoundEvents.ENTITY_EVOKER_CAST_SPELL, 1.0f, 0.5f);
        startActive(o, w, "Crush", dur, (owner, world, el) -> {
            if (!t.isAlive()) return;
            push(t, new Vec3d(0, -0.6, 0));
            if (el % 5 == 0) {
                fx(t, StatusEffects.SLOWNESS, 7, 12);
                chip(world, owner, t, dmg * 0.25 + t.getMaxHealth() * pct * 0.25, "Crush");
                particles(world, ParticleTypes.REVERSE_PORTAL, pos(t).add(0, 1, 0), 15, 0.4, 0.2);
            }
        }, () -> {
            if (t.isAlive()) {
                hurt(w, o, t, dmg * 3 + t.getMaxHealth() * 0.3, "Crush");
                particles(w, ParticleTypes.EXPLOSION, pos(t).add(0, 1, 0), 2, 0.3, 0.0);
            }
        });
        return true;
    }

    private static boolean gvDrop(ServerPlayerEntity o, ServerWorld w, Scale s) {
        double p = s.p;
        double r = lerp(8, 25, p);
        double dmg = lerp(40, 600, p);
        Vec3d look = o.getRotationVec(1.0F);
        launch(o, new Vec3d(look.x * 0.3, lerp(1.6, 2.4, p), look.z * 0.3));
        fx(o, StatusEffects.RESISTANCE, 5, ticks(8));
        fx(o, StatusEffects.SLOW_FALLING, 0, 0);
        boolean[] slammed = {false};
        sound(w, pos(o), SoundEvents.ENTITY_FIREWORK_ROCKET_LAUNCH, 1.2f, 0.6f);
        startActive(o, w, "Meteor Drop", ticks(6), (owner, world, el) -> {
            if (slammed[0]) return;
            if (el >= 14 && !owner.isOnGround()) {
                Vec3d v = owner.getVelocity();
                launch(owner, new Vec3d(v.x * 0.5, -1.6, v.z * 0.5));
            }
            if (el >= 16 && owner.isOnGround()) {
                slammed[0] = true;
                Vec3d c = pos(owner);
                for (LivingEntity e : foesAt(owner, world, c, r)) {
                    hurt(world, owner, e, dmg, "Meteor Drop");
                    if (e.isAlive()) pushAway(e, c, 1.6);
                }
                ring(world, ParticleTypes.EXPLOSION, c.add(0, 0.3, 0), Math.min(r, 12), 24);
                ring(world, ParticleTypes.CLOUD, c.add(0, 0.3, 0), r, 50);
                sound(world, c, SoundEvents.ENTITY_GENERIC_EXPLODE.value(), 1.5f, 0.7f);
            }
        }, () -> { });
        return true;
    }

    /** Shared black-hole effect used by Singularity and Collapse. */
    private static void blackHole(ServerPlayerEntity o, ServerWorld w, Vec3d c, double r, int dur, double pull,
                                  double pct, double dmg, boolean finalSlay, double finalDmg, String label) {
        sound(w, c, SoundEvents.ENTITY_WARDEN_EMERGE, 1.5f, 0.5f);
        startActive(o, w, label, dur, (owner, world, el) -> {
            particles(world, ParticleTypes.PORTAL, c.add(0, 1, 0), 30, Math.min(r * 0.3, 6), 0.5);
            particles(world, ParticleTypes.SQUID_INK, c.add(0, 1, 0), 6, 1.0, 0.02);
            if (el % 4 == 0) {
                double shrink = Math.max(1.0, Math.min(r, 12) * (1.0 - (double) el / dur));
                ring(world, ParticleTypes.REVERSE_PORTAL, c.add(0, 0.5, 0), shrink, 40);
            }
            for (LivingEntity e : foesAt(owner, world, c, r)) {
                if (FROZEN_GLOBAL.contains(e.getUuid())) continue;
                Vec3d to = c.subtract(mid(e));
                double d = to.length();
                if (d > 1.0) launch(e, to.normalize().multiply(Math.min(pull, d * 0.4)));
                if (el % 10 == 0) {
                    foeFx(owner, e, StatusEffects.SLOWNESS, 4, 25, label);
                    hurt(world, owner, e, dmg + e.getMaxHealth() * pct, label);
                }
            }
        }, () -> {
            for (LivingEntity e : foesAt(o, w, c, r)) {
                if (finalSlay) {
                    slay(w, o, e, label);
                } else {
                    hurt(w, o, e, finalDmg + e.getMaxHealth() * 0.3, label);
                }
            }
            w.spawnParticles(ParticleTypes.EXPLOSION_EMITTER, c.x, c.y + 1, c.z, 6, Math.min(r * 0.2, 6), 1.0,
                    Math.min(r * 0.2, 6), 0.0);
            sound(w, c, SoundEvents.ENTITY_GENERIC_EXPLODE.value(), 2.0f, 0.5f);
        });
    }

    private static boolean gvSingularity(ServerPlayerEntity o, ServerWorld w, Scale s) {
        double p = s.p;
        Vec3d c = lookPoint(o, w, 45).add(0, 1.0, 0);
        blackHole(o, w, c, lerp(12, 30, p), ticks(lerp(5, 9, p)), lerp(0.5, 0.9, p),
                lerp(0.03, 0.12, p), lerp(8, 120, p), false, lerp(60, 500, p), "Singularity");
        return true;
    }

    private static boolean gvZeroG(ServerPlayerEntity o, ServerWorld w, Scale s) {
        double p = s.p;
        double r = lerp(12, 32, p);
        int dur = ticks(lerp(3, 6, p));
        double dmg = lerp(30, 500, p);
        List<LivingEntity> list = foes(o, w, r);
        if (list.isEmpty()) {
            bar(o, "No enemies nearby.", Formatting.RED);
            return false;
        }
        Set<UUID> floated = new HashSet<>();
        for (LivingEntity e : list) {
            floated.add(e.getUuid());
            foeFx(o, e, StatusEffects.LEVITATION, lerpI(2, 4, p), dur, "Zero-G");
            fx(e, StatusEffects.SLOWNESS, 3, dur);
            fx(e, StatusEffects.WEAKNESS, 3, dur);
        }
        sound(w, pos(o), SoundEvents.ENTITY_EVOKER_CAST_SPELL, 1.2f, 1.4f);
        startActive(o, w, "Zero-G", dur, (owner, world, el) -> {
            if (el % 4 == 0) particles(world, ParticleTypes.END_ROD, pos(owner).add(0, 1, 0), 25, Math.min(r * 0.3, 6), 0.1);
        }, () -> {
            for (UUID fid : floated) {
                Entity x = w.getEntity(fid);
                if (x instanceof LivingEntity le && le.isAlive()) {
                    le.removeStatusEffect(StatusEffects.LEVITATION);
                    launch(le, new Vec3d(0, -3.0, 0));
                    hurt(w, o, le, dmg + le.getMaxHealth() * 0.25, "Zero-G Drop");
                }
            }
            sound(w, pos(o), SoundEvents.ENTITY_GENERIC_EXPLODE.value(), 1.2f, 0.7f);
        });
        return true;
    }

    private static boolean gvCollapse(ServerPlayerEntity o, ServerWorld w, Scale s) {
        Vec3d c = lookPoint(o, w, 50).add(0, 1.0, 0);
        fx(o, StatusEffects.RESISTANCE, 5, ticks(6));
        blackHole(o, w, c, 55.0, ticks(5), 1.0, 0.2, 40.0, true, 0.0, "Collapse");
        return true;
    }

    // ======================================================================
    // 8. LEECH
    // ======================================================================

    private static boolean lcPrimary(ServerPlayerEntity o, ServerWorld w, Scale s) {
        double p = s.p;
        double r = lerp(6, 28, p);
        List<LivingEntity> list = foes(o, w, r);
        if (list.isEmpty()) {
            bar(o, "No enemies nearby.", Formatting.RED);
            return false;
        }
        int n = list.size();
        double mult = Math.min(6.0, 1.0 + 0.4 * (n - 1));
        double pct = lerp(0.12, 0.6, p);
        double cap = lerp(8, 160, p);
        double total = 0;
        for (LivingEntity e : list) {
            double drain = Math.min(e.getHealth() * pct, cap) * mult;
            hurt(w, o, e, drain, "Leech");
            total += drain;
            if (e.isAlive()) fx(e, StatusEffects.WEAKNESS, 2, ticks(5));
            line(w, ParticleTypes.SOUL, mid(e), o.getEyePos(), 1.5);
            particles(w, ParticleTypes.DAMAGE_INDICATOR, mid(e), 5, 0.3, 0.1);
        }
        o.heal((float) (total * Math.min(1.5, 0.35 + 0.12 * n)));
        int lvl = (int) Math.min(120, Math.ceil(lerp(1, 50, p) * (1.0 + 0.25 * (n - 1))));
        fx(o, StatusEffects.ABSORPTION, lvl, ticks(60));
        sound(w, pos(o), SoundEvents.ENTITY_VEX_CHARGE, 1.0f, 0.7f);
        bar(o, String.format(Locale.ROOT, "Drained %d enem%s (x%.1f power)", n, n == 1 ? "y" : "ies", mult),
                Formatting.DARK_RED);
        return true;
    }

    private static boolean lcChain(ServerPlayerEntity o, ServerWorld w, Scale s) {
        double p = s.p;
        LivingEntity cur = lookTarget(o, w, lerp(15, 40, p));
        if (cur == null) cur = nearestFoe(o, w, pos(o), lerp(12, 30, p), Set.of());
        if (cur == null) {
            bar(o, "No enemies nearby.", Formatting.RED);
            return false;
        }
        int jumps = lerpI(5, 16, p);
        double base = lerp(12, 220, p);
        double hop = lerp(10, 16, p);
        Set<UUID> hit = new HashSet<>();
        Vec3d from = o.getEyePos();
        double total = 0;
        int n = 0;
        while (cur != null && n < jumps) {
            double d = base * (1.0 + 0.3 * n);
            zap(w, from, mid(cur));
            line(w, ParticleTypes.SOUL, mid(cur), from, 1.5);
            hurt(w, o, cur, d, "Siphon Chain");
            total += d;
            hit.add(cur.getUuid());
            from = mid(cur);
            cur = nearestFoe(o, w, from, hop, hit);
            n++;
        }
        o.heal((float) (total * 0.5));
        sound(w, pos(o), SoundEvents.ENTITY_VEX_CHARGE, 1.0f, 1.1f);
        bar(o, "Chain hit " + n + " target(s).", Formatting.DARK_RED);
        return true;
    }

    private static boolean lcFrenzy(ServerPlayerEntity o, ServerWorld w, Scale s) {
        double p = s.p;
        UUID id = o.getUuid();
        int dur = ticks(lerp(8, 15, p));
        LIFESTEAL_UNTIL.put(id, TICK + dur);
        fx(o, StatusEffects.STRENGTH, lerpI(2, 10, p), dur);
        fx(o, StatusEffects.SPEED, 2, dur);
        fx(o, StatusEffects.REGENERATION, 2, dur);
        fx(o, StatusEffects.HASTE, 3, dur);
        sound(w, pos(o), SoundEvents.ENTITY_RAVAGER_ROAR, 1.0f, 1.4f);
        startActive(o, w, "Frenzy", dur, (owner, world, el) -> {
            if (el % 4 == 0) particles(world, ParticleTypes.DAMAGE_INDICATOR, pos(owner).add(0, 1, 0), 6, 0.5, 0.1);
        }, () -> LIFESTEAL_UNTIL.remove(id));
        return true;
    }

    private static boolean lcParasite(ServerPlayerEntity o, ServerWorld w, Scale s) {
        double p = s.p;
        double r = lerp(12, 28, p);
        int dur = ticks(lerp(8, 16, p));
        double dmg = lerp(5, 80, p);
        double pct = lerp(0.03, 0.12, p);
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
                if (!(x instanceof LivingEntity)) continue;
                LivingEntity le = (LivingEntity) x;
                if (!le.isAlive()) continue;
                double d = dmg + le.getMaxHealth() * pct;
                chip(world, owner, le, d, "Parasite");
                total += d;
                n++;
                line(world, ParticleTypes.SOUL, mid(le), owner.getEyePos(), 1.5);
            }
            if (total > 0) owner.heal((float) (total * (0.4 + 0.1 * Math.min(n, 10))));
        }, () -> { });
        return true;
    }

    private static boolean lcNova(ServerPlayerEntity o, ServerWorld w, Scale s) {
        double p = s.p;
        double r = lerp(10, 25, p);
        float absorb = o.getAbsorptionAmount();
        double dmg = lerp(50, 600, p) + absorb * 4.0;
        o.setAbsorptionAmount(0f);
        o.removeStatusEffect(StatusEffects.ABSORPTION);
        double dealt = 0;
        Vec3d c = pos(o);
        for (LivingEntity e : foesAt(o, w, c, r)) {
            hurt(w, o, e, dmg, "Blood Nova");
            dealt += dmg;
            if (e.isAlive()) pushAway(e, c, 1.3);
        }
        o.heal((float) Math.min(dealt * 0.3, 200));
        fx(o, StatusEffects.RESISTANCE, 3, ticks(4));
        ring(w, ParticleTypes.DAMAGE_INDICATOR, c.add(0, 1, 0), Math.min(r, 12), 40);
        particles(w, ParticleTypes.EXPLOSION, c.add(0, 1, 0), 4, 1.5, 0.0);
        sound(w, c, SoundEvents.ENTITY_GENERIC_EXPLODE.value(), 1.2f, 0.8f);
        return true;
    }

    private static boolean lcFeast(ServerPlayerEntity o, ServerWorld w, Scale s) {
        double r = 40;
        int dur = ticks(6);
        if (foes(o, w, r).isEmpty()) {
            bar(o, "No enemies nearby.", Formatting.RED);
            return false;
        }
        fx(o, StatusEffects.RESISTANCE, 5, dur + 20);
        fx(o, StatusEffects.STRENGTH, 10, dur);
        fx(o, StatusEffects.ABSORPTION, 100, ticks(60));
        sound(w, pos(o), SoundEvents.ENTITY_WITHER_SPAWN, 1.2f, 0.7f);
        startActive(o, w, "Feast of Souls", dur, (owner, world, el) -> {
            if (el % 10 != 0) return;
            double total = 0;
            for (LivingEntity e : foes(owner, world, r)) {
                double d = 40 + e.getMaxHealth() * 0.25;
                hurt(world, owner, e, d, "Feast of Souls");
                total += d;
                line(world, ParticleTypes.SOUL, mid(e), owner.getEyePos(), 2.0);
            }
            owner.heal((float) Math.min(total * 0.5, 200));
            particles(world, ParticleTypes.SOUL, pos(owner).add(0, 1, 0), 25, 1.0, 0.1);
        }, () -> {
            if (o.isAlive()) {
                for (LivingEntity e : foes(o, w, r)) slay(w, o, e, "Feast of Souls");
                sound(w, pos(o), SoundEvents.ENTITY_WARDEN_SONIC_BOOM, 1.2f, 0.7f);
            }
        });
        return true;
    }
        // ======================================================================
    // 9. MARK
    // ======================================================================

    private static void markEntity(ServerPlayerEntity o, ServerWorld w, LivingEntity t, int dur, double p) {
        MARKS.computeIfAbsent(o.getUuid(), k -> new HashMap<>()).put(t.getUuid(), TICK + dur);
        foeFx(o, t, StatusEffects.GLOWING, 1, dur, "Mark");
        fx(t, StatusEffects.SLOWNESS, lerpI(0, 3, p), dur);
        particles(w, ParticleTypes.ENCHANTED_HIT, pos(t).add(0, t.getHeight() + 0.3, 0), 15, 0.3, 0.2);
    }

    private static boolean mkPrimary(ServerPlayerEntity o, ServerWorld w, Scale s) {
        double p = s.p;
        LivingEntity target = lookTarget(o, w, lerp(15, 80, p));
        if (target == null) {
            bar(o, "No target in range.", Formatting.RED);
            return false;
        }
        int dur = ticks(lerp(8, 20, p));
        UUID id = o.getUuid();
        UUID tid = target.getUuid();
        markEntity(o, w, target, dur, p);
        fx(o, StatusEffects.SPEED, lerpI(1, 4, p), dur);
        sound(w, pos(o), SoundEvents.BLOCK_AMETHYST_BLOCK_CHIME, 1.5f, 1.5f);
        startActive(o, w, "Mark", dur, (owner, world, el) -> { }, () -> {
            Map<UUID, Long> m = MARKS.get(id);
            if (m != null) {
                Long end = m.get(tid);
                if (end != null && end <= TICK + 2) m.remove(tid);
            }
        });
        return true;
    }

    private static boolean mkVolley(ServerPlayerEntity o, ServerWorld w, Scale s) {
        double p = s.p;
        LivingEntity found = lookTarget(o, w, lerp(25, 70, p));
        if (found == null) found = nearestFoe(o, w, pos(o), lerp(20, 45, p), Set.of());
        if (found == null) {
            bar(o, "No target in range.", Formatting.RED);
            return false;
        }
        final LivingEntity target = found;
        int strikes = lerpI(6, 20, p);
        double dmg = lerp(10, 200, p);
        int dur = strikes * 2 + 4;
        markEntity(o, w, target, dur + ticks(4), p);
        sound(w, pos(o), SoundEvents.ENTITY_ARROW_SHOOT, 1.2f, 1.4f);
        startActive(o, w, "Volley", dur, (owner, world, el) -> {
            if (el % 2 != 0 || el / 2 >= strikes || !target.isAlive()) return;
            line(world, ParticleTypes.CRIT, owner.getEyePos(), mid(target), 0.8);
            chip(world, owner, target, dmg, "Hunter's Volley");
            sound(world, pos(target), SoundEvents.ENTITY_ARROW_SHOOT, 0.6f, 1.2f);
        }, () -> { });
        return true;
    }

    private static boolean mkHuntCall(ServerPlayerEntity o, ServerWorld w, Scale s) {
        double p = s.p;
        double r = lerp(30, 70, p);
        int dur = ticks(lerp(8, 20, p));
        List<LivingEntity> list = foes(o, w, r);
        if (list.isEmpty()) {
            bar(o, "No enemies nearby.", Formatting.RED);
            return false;
        }
        for (LivingEntity e : list) {
            foeFx(o, e, StatusEffects.GLOWING, 1, dur, "Hunt Call");
        }
        fx(o, StatusEffects.SPEED, lerpI(2, 5, p), dur);
        fx(o, StatusEffects.JUMP_BOOST, 2, dur);
        fx(o, StatusEffects.NIGHT_VISION, 1, Math.max(dur, 260));
        ring(w, ParticleTypes.ENCHANTED_HIT, pos(o).add(0, 1, 0), 6, 30);
        sound(w, pos(o), SoundEvents.ENTITY_WARDEN_ROAR, 1.5f, 0.9f);
        bar(o, "Revealed " + list.size() + " enem" + (list.size() == 1 ? "y" : "ies") + ".", Formatting.GOLD);
        return true;
    }

    private static boolean mkExecution(ServerPlayerEntity o, ServerWorld w, Scale s) {
        double p = s.p;
        UUID id = o.getUuid();
        LivingEntity t = lookTarget(o, w, lerp(30, 90, p));
        if (t == null) t = markedFor(w, id, o);
        if (t == null) {
            bar(o, "No target in range.", Formatting.RED);
            return false;
        }
        double thresh = lerp(0.3, 0.5, p);
        boolean ok = isMarked(id, t.getUuid()) || t.getHealth() < t.getMaxHealth() * thresh;
        if (!ok) {
            bar(o, "Target is too healthy. Mark it or wound it first.", Formatting.RED);
            return false;
        }
        line(w, ParticleTypes.END_ROD, o.getEyePos(), mid(t), 0.7);
        particles(w, ParticleTypes.CRIT, mid(t), 30, 0.4, 0.4);
        slay(w, o, t, "Execution");
        fx(o, StatusEffects.SPEED, 3, ticks(4));
        sound(w, pos(t), SoundEvents.ENTITY_PLAYER_ATTACK_CRIT, 1.2f, 0.7f);
        return true;
    }

    private static boolean mkMass(ServerPlayerEntity o, ServerWorld w, Scale s) {
        double p = s.p;
        double r = lerp(25, 60, p);
        int dur = ticks(lerp(10, 25, p));
        int max = lerpI(5, 25, p);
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
            n++;
        }
        fx(o, StatusEffects.SPEED, lerpI(2, 4, p), dur);
        sound(w, pos(o), SoundEvents.BLOCK_AMETHYST_BLOCK_CHIME, 1.5f, 1.0f);
        bar(o, "Marked " + n + " enem" + (n == 1 ? "y" : "ies") + ".", Formatting.GOLD);
        return true;
    }

    private static boolean mkJudgement(ServerPlayerEntity o, ServerWorld w, Scale s) {
        double r = 60;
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
        fx(o, StatusEffects.RESISTANCE, 5, dur + 20);
        fx(o, StatusEffects.STRENGTH, 10, dur);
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
                    slay(w, o, le, "Judgement");
                }
            }
            sound(w, pos(o), SoundEvents.ENTITY_LIGHTNING_BOLT_THUNDER, 1.5f, 0.8f);
        });
        return true;
    }

    // ======================================================================
    // 10. SURGE
    // ======================================================================

    private static final class SurgeState {
        int kills = 0;
        long endAt;
        long capAt;
        long extend;
        double p;
        boolean late;
        double radius;
        int weak;
        double smite;
        final Map<UUID, LivingEntity> tracked = new HashMap<>();
    }

    private static void applySurgeBuffs(ServerPlayerEntity o, SurgeState st) {
        double p = st.p;
        int dur = 50;
        fx(o, StatusEffects.SPEED, lerpI(1, 4, p) + Math.min(3, st.kills / 3), dur);
        fx(o, StatusEffects.JUMP_BOOST, lerpI(1, 2, p), dur);
        fx(o, StatusEffects.STRENGTH, lerpI(2, 10, p) + Math.min(st.kills, 10), dur);
        fx(o, StatusEffects.HASTE, lerpI(1, 8, p), dur);
        fx(o, StatusEffects.RESISTANCE, lerpI(1, 3, p), dur);
        fx(o, StatusEffects.REGENERATION, lerpI(1, 3, p), dur);
        if (st.late) {
            fx(o, StatusEffects.FIRE_RESISTANCE, 1, dur);
            fx(o, StatusEffects.WATER_BREATHING, 1, dur);
            fx(o, StatusEffects.NIGHT_VISION, 1, 260);
        }
    }

    private static void surgeRun(ServerPlayerEntity o, ServerWorld w, SurgeState st) {
        int remaining = (int) Math.max(1L, st.endAt - TICK);
        startActive(o, w, "Surge", remaining,
                (owner, world, el) -> surgeTick(owner, world, st),
                () -> surgeEnd(o, st));
    }

    /** Replaces the running Surge timer with a longer one without running its end effects. */
    private static void surgeRestart(ServerPlayerEntity o, ServerWorld w, SurgeState st) {
        UUID id = o.getUuid();
        ACTIVES.removeIf(a -> a.owner.equals(id) && a.label.equals("Surge"));
        surgeRun(o, w, st);
    }

    private static void surgeEnd(ServerPlayerEntity o, SurgeState st) {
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

    private static void surgeTick(ServerPlayerEntity o, ServerWorld w, SurgeState st) {
        if (TICK % 10 == 0) applySurgeBuffs(o, st);

        // Remember nearby enemies so we can notice when they die
        if (TICK % 5 == 0) {
            for (LivingEntity e : foes(o, w, 18)) st.tracked.put(e.getUuid(), e);
        }

        // Count kills
        int newKills = 0;
        var it = st.tracked.entrySet().iterator();
        while (it.hasNext()) {
            LivingEntity e = it.next().getValue();
            if (e.isAlive()) {
                if (e.getEntityWorld() != w || e.squaredDistanceTo(o) > 45 * 45) it.remove();
                continue;
            }
            Entity att = e.getAttacker();
            boolean mine = att != null
                    && (att == o || o.getUuid().equals(ALLY_TO_OWNER.get(att.getUuid())));
            it.remove();
            if (mine) newKills++;
        }

        if (newKills > 0) {
            st.kills += newKills;
            st.endAt = Math.min(st.capAt, st.endAt + st.extend * newKills);
            applySurgeBuffs(o, st);
            particles(w, ParticleTypes.ELECTRIC_SPARK, pos(o).add(0, 1, 0), 40, 0.6, 0.3);
            sound(w, pos(o), SoundEvents.ENTITY_PLAYER_LEVELUP, 0.8f, 1.6f);
            bar(o, "Surge kill streak x" + st.kills + "!", Formatting.GOLD);
            surgeRestart(o, w, st);
            return;
        }

        // Lightning smites the nearest foe
        long gap = st.kills >= 5 ? 10 : 20;
        if (TICK % gap == 0) {
            LivingEntity t = nearestFoe(o, w, pos(o), 16, Set.of());
            if (t != null) {
                strike(w, pos(t));
                zap(w, o.getEyePos(), mid(t));
                hurt(w, o, t, st.smite * (1.0 + 0.1 * Math.min(st.kills, 10)), "Lightning");
            }
        }

        // Debuff aura
        if (TICK % 20 == 0) {
            for (LivingEntity e : foes(o, w, st.radius)) {
                foeFx(o, e, StatusEffects.NAUSEA, 1, 60, "Surge Aura");
                fx(e, StatusEffects.WEAKNESS, st.weak, 60);
            }
            particles(w, ParticleTypes.ELECTRIC_SPARK, pos(o).add(0, 1, 0), 25, Math.min(st.radius * 0.3, 4), 0.2);
        }
    }

    private static boolean sgPrimary(ServerPlayerEntity o, ServerWorld w, Scale s) {
        double p = s.p;
        UUID id = o.getUuid();
        cancelActives(id, "Surge");

        SurgeState st = new SurgeState();
        st.p = p;
        st.late = s.day >= 50;
        st.radius = lerp(6, 18, p);
        st.weak = lerpI(0, 4, p);
        st.smite = lerp(15, 300, p);
        st.extend = ticks(lerp(1.5, 3.5, p));
        st.endAt = TICK + ticks(lerp(6, 18, p));
        st.capAt = TICK + ticks(75);
        applySurgeBuffs(o, st);

        // Opening shockwave
        double kb = lerp(0.6, 2.2, p);
        double dmg = lerp(5, 120, p);
        Vec3d c = pos(o);
        for (LivingEntity e : foes(o, w, st.radius)) {
            hurt(w, o, e, dmg, "Surge Shockwave");
            if (e.isAlive()) {
                pushAway(e, c, kb);
                foeFx(o, e, StatusEffects.NAUSEA, 1, ticks(4), "Surge Shockwave");
            }
        }
        ring(w, ParticleTypes.ELECTRIC_SPARK, c.add(0, 0.5, 0), Math.min(st.radius, 12), 50);
        particles(w, ParticleTypes.EXPLOSION, c.add(0, 1, 0), 3, 1.5, 0.0);
        sound(w, c, SoundEvents.ENTITY_LIGHTNING_BOLT_THUNDER, 1.0f, 1.2f);

        surgeRun(o, w, st);
        return true;
    }

    private static boolean sgDash(ServerPlayerEntity o, ServerWorld w, Scale s) {
        double p = s.p;
        Vec3d look = o.getRotationVec(1.0F);
        launch(o, new Vec3d(look.x, look.y * 0.4 + 0.1, look.z).multiply(lerp(2.4, 4.0, p)));
        fx(o, StatusEffects.RESISTANCE, 5, ticks(2.5));
        fx(o, StatusEffects.SPEED, 4, ticks(4));
        Set<UUID> hit = new HashSet<>();
        double dmg = lerp(20, 350, p);
        sound(w, pos(o), SoundEvents.ENTITY_LIGHTNING_BOLT_THUNDER, 0.8f, 1.8f);
        startActive(o, w, "Thunder Dash", 16, (owner, world, el) -> {
            Vec3d c = pos(owner).add(0, 1, 0);
            world.spawnParticles(ParticleTypes.ELECTRIC_SPARK, c.x, c.y, c.z, 12, 0.4, 0.5, 0.4, 0.1);
            for (LivingEntity e : foesAt(owner, world, c, 3.5)) {
                if (hit.add(e.getUuid())) {
                    hurt(world, owner, e, dmg, "Thunder Dash");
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

    private static boolean sgChain(ServerPlayerEntity o, ServerWorld w, Scale s) {
        double p = s.p;
        LivingEntity cur = lookTarget(o, w, lerp(20, 50, p));
        if (cur == null) cur = nearestFoe(o, w, pos(o), lerp(14, 32, p), Set.of());
        if (cur == null) {
            bar(o, "No enemies nearby.", Formatting.RED);
            return false;
        }
        int jumps = lerpI(6, 20, p);
        double base = lerp(15, 300, p);
        double hop = lerp(10, 16, p);
        Set<UUID> hit = new HashSet<>();
        Vec3d from = o.getEyePos();
        int n = 0;
        while (cur != null && n < jumps) {
            strike(w, pos(cur));
            zap(w, from, mid(cur));
            hurt(w, o, cur, base * (1.0 + 0.1 * n), "Chain Lightning");
            hit.add(cur.getUuid());
            from = mid(cur);
            cur = nearestFoe(o, w, from, hop, hit);
            n++;
        }
        bar(o, "Chain hit " + n + " target(s).", Formatting.YELLOW);
        return true;
    }

    private static boolean sgStorm(ServerPlayerEntity o, ServerWorld w, Scale s) {
        double p = s.p;
        Vec3d target = lookPoint(o, w, 60);
        double area = lerp(10, 25, p);
        double br = lerp(3, 5.5, p);
        double dmg = lerp(30, 500, p);
        int dur = ticks(lerp(5, 10, p));
        sound(w, pos(o), SoundEvents.ENTITY_LIGHTNING_BOLT_THUNDER, 1.5f, 0.7f);
        startActive(o, w, "Storm Call", dur, (owner, world, el) -> {
            if (el % 4 != 0) return;
            ThreadLocalRandom rnd = ThreadLocalRandom.current();
            Vec3d at = new Vec3d(target.x + (rnd.nextDouble() * 2 - 1) * area, target.y,
                    target.z + (rnd.nextDouble() * 2 - 1) * area);
            strike(world, at);
            for (LivingEntity e : foesAt(owner, world, at, br)) {
                hurt(world, owner, e, dmg, "Storm Call");
                if (e.isAlive()) foeFx(owner, e, StatusEffects.SLOWNESS, 4, 40, "Storm Call");
            }
            world.spawnParticles(ParticleTypes.EXPLOSION, at.x, at.y + 0.5, at.z, 2, br * 0.3, 0.3, br * 0.3, 0.0);
        }, () -> { });
        return true;
    }

    private static boolean sgOverload(ServerPlayerEntity o, ServerWorld w, Scale s) {
        double p = s.p;
        double r = lerp(15, 35, p);
        int charge = ticks(lerp(2, 3, p));
        double dmg = lerp(60, 900, p);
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
                hurt(w, o, e, dmg + e.getMaxHealth() * 0.2, "Static Overload");
                if (e.isAlive()) {
                    foeFx(o, e, StatusEffects.SLOWNESS, 7, ticks(2), "Static Overload");
                    pushAway(e, c, 1.5);
                }
            }
            ring(w, ParticleTypes.EXPLOSION, c.add(0, 0.5, 0), Math.min(r, 12), 24);
            sound(w, c, SoundEvents.ENTITY_LIGHTNING_BOLT_THUNDER, 2.0f, 0.7f);
        });
        return true;
    }

    private static boolean sgGod(ServerPlayerEntity o, ServerWorld w, Scale s) {
        double r = 45;
        int dur = ticks(14);
        fx(o, StatusEffects.RESISTANCE, 5, dur + 20);
        fx(o, StatusEffects.STRENGTH, 15, dur);
        fx(o, StatusEffects.SPEED, 6, dur);
        fx(o, StatusEffects.HASTE, 10, dur);
        fx(o, StatusEffects.JUMP_BOOST, 3, dur);
        sound(w, pos(o), SoundEvents.ENTITY_WITHER_SPAWN, 1.2f, 1.6f);
        startActive(o, w, "Thunder God", dur, (owner, world, el) -> {
            Vec3d c = pos(owner).add(0, 1, 0);
            world.spawnParticles(ParticleTypes.ELECTRIC_SPARK, c.x, c.y, c.z, 14, 0.6, 0.8, 0.6, 0.2);
            if (el % 3 == 0) {
                List<LivingEntity> list = new ArrayList<>(foes(owner, world, r));
                list.sort(Comparator.comparingDouble((LivingEntity x) -> x.squaredDistanceTo(owner)));
                int n = 0;
                for (LivingEntity e : list) {
                    if (n >= 3) break;
                    strike(world, pos(e));
                    zap(world, owner.getEyePos(), mid(e));
                    hurt(world, owner, e, 150 + e.getMaxHealth() * 0.15, "Thunder God");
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
                slay(w, o, e, "Thunder God");
            }
            ring(w, ParticleTypes.ELECTRIC_SPARK, pos(o).add(0, 1, 0), 12, 80);
            sound(w, pos(o), SoundEvents.ENTITY_LIGHTNING_BOLT_THUNDER, 2.0f, 0.6f);
        });
        return true;
    }
}
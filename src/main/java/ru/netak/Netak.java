package ru.netak;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.*;
import net.fabricmc.api.ModInitializer;
import net.fabricmc.fabric.api.entity.event.v1.ServerLivingEntityEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerLifecycleEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import net.fabricmc.fabric.api.event.player.PlayerBlockBreakEvents;
import net.fabricmc.fabric.api.networking.v1.PayloadTypeRegistry;
import net.fabricmc.fabric.api.networking.v1.ServerPlayConnectionEvents;
import net.fabricmc.fabric.api.networking.v1.ServerPlayNetworking;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.stats.Stats;
import net.minecraft.tags.DamageTypeTags;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.item.Item;
import net.minecraft.world.level.storage.LevelResource;

public class Netak implements ModInitializer {
    private static final Map<String, String> FOUND = new LinkedHashMap<>();  // ключ -> кто нашёл
    private static final Map<UUID, Integer> PROTECT = new HashMap<>();
    private static final Map<UUID, Integer> COOLDOWN = new HashMap<>();
    private static final Map<String, Integer> CRAFTED = new HashMap<>();
    private static final Map<Entity, Integer> MOBS = new HashMap<>();
    private static final Random R = new Random();
    private static int now;
    private static long seed;
    private static Path file, itemsFile;
    private static final Set<String> KNOWN = new TreeSet<>();

    private static final String[] CRAFTS = ("oak_planks spruce_planks birch_planks stick crafting_table furnace chest torch bread bowl bucket shield bow arrow "
        + "wooden_pickaxe stone_pickaxe iron_pickaxe diamond_pickaxe wooden_axe stone_axe iron_axe wooden_sword stone_sword iron_sword diamond_sword "
        + "wooden_shovel stone_shovel ladder oak_door white_bed oak_boat paper book sugar flint_and_steel iron_ingot gold_ingot iron_helmet iron_chestplate "
        + "iron_leggings iron_boots blaze_powder ender_eye").split(" ");

    static void protect(ServerPlayer p) { PROTECT.put(p.getUUID(), now + 20); }
    static void expire(Entity e) { MOBS.put(e, now + 600); }

    /** Что скрывает этот блок или моб: зависит от мира, внутри мира не меняется. */
    private static int effectOf(String key) {
        Random random = new Random(seed ^ (key.hashCode() * 0x9E3779B97F4A7C15L));
        random.nextInt();
        return random.nextInt(Effects.ALL.size());
    }

    @Override
    public void onInitialize() {
        PayloadTypeRegistry.playS2C().register(Book.TYPE, Book.CODEC);

        PayloadTypeRegistry.playS2C().register(Known.TYPE, Known.CODEC);
        ServerLifecycleEvents.SERVER_STARTED.register(this::load);
        ServerLifecycleEvents.SERVER_STARTED.register(Shuffle::apply);
        ServerLifecycleEvents.END_DATA_PACK_RELOAD.register((server, resources, success) -> { if (success) Shuffle.apply(server); });
        ServerLifecycleEvents.SERVER_STOPPING.register(server -> {
            Temp.tick(true);
            MOBS.keySet().forEach(Entity::discard);
            MOBS.clear();
        });
        ServerPlayConnectionEvents.JOIN.register((handler, sender, server) -> { send(handler.player, false); sendKnown(handler.player); });
        ServerTickEvents.END_SERVER_TICK.register(this::tick);

        PlayerBlockBreakEvents.BEFORE.register((world, player, pos, state, entity) -> !Temp.is(world, pos));
        PlayerBlockBreakEvents.BEFORE.register((world, player, pos, state, entity) -> {
            if (!(player instanceof ServerPlayer p) || Temp.is(world, pos) || !Shuffle.breakBlock(p, p.serverLevel(), pos, state)) return true;
            secret(p, "b:" + BuiltInRegistries.BLOCK.getKey(state.getBlock()));
            return false;
        });
        PlayerBlockBreakEvents.AFTER.register((world, player, pos, state, entity) -> {
            if (player instanceof ServerPlayer p && !p.isCreative())
                secret(p, "b:" + BuiltInRegistries.BLOCK.getKey(state.getBlock()));
        });
        ServerLivingEntityEvents.AFTER_DEATH.register((victim, source) -> {
            if (source.getEntity() instanceof ServerPlayer p && !(victim instanceof ServerPlayer))
                secret(p, "m:" + BuiltInRegistries.ENTITY_TYPE.getKey(victim.getType()));
        });
        ServerLivingEntityEvents.ALLOW_DAMAGE.register((entity, source, amount) ->
            !(entity instanceof ServerPlayer p && PROTECT.getOrDefault(p.getUUID(), 0) >= now
                && (source.is(DamageTypeTags.IS_FALL))));
    }

    private void load(MinecraftServer server) {
        FOUND.clear(); PROTECT.clear(); COOLDOWN.clear(); CRAFTED.clear(); MOBS.clear(); KNOWN.clear();
        itemsFile = server.getWorldPath(LevelResource.ROOT).resolve("netak_items.txt");
        try {
            if (Files.exists(itemsFile)) KNOWN.addAll(Files.readAllLines(itemsFile, StandardCharsets.UTF_8));
        } catch (IOException e) {
            System.err.println("[netak] не удалось прочитать предметы: " + e);
        }
        seed = server.overworld().getSeed();
        file = server.getWorldPath(LevelResource.ROOT).resolve("netak.txt");
        try {
            if (Files.exists(file))
                for (String line : Files.readAllLines(file, StandardCharsets.UTF_8)) {
                    String[] parts = line.split("\t");
                    if (parts.length == 2) FOUND.put(parts[0], parts[1]);
                }
        } catch (IOException e) {
            System.err.println("[netak] не удалось прочитать книгу: " + e);
        }
    }

    private static void save() {
        List<String> lines = new ArrayList<>();
        FOUND.forEach((key, who) -> lines.add(key + "\t" + who));
        try {
            Files.write(file, lines, StandardCharsets.UTF_8);
        } catch (IOException e) {
            System.err.println("[netak] не удалось сохранить книгу: " + e);
        }
    }

    private static void send(ServerPlayer p, boolean fresh) {
        StringBuilder text = new StringBuilder();
        FOUND.forEach((key, who) -> text.append(key).append('\t').append(effectOf(key)).append('\t').append(who).append('\n'));
        if (ServerPlayNetworking.canSend(p, Book.TYPE)) ServerPlayNetworking.send(p, new Book(text.toString(), fresh));
    }

    /** Новый секрет срабатывает всегда, уже открытый: иногда. */
    private static void secret(ServerPlayer me, String key) {
        boolean fresh = !FOUND.containsKey(key);
        if (!fresh && (COOLDOWN.getOrDefault(me.getUUID(), 0) > now || R.nextInt(8) != 0)) return;
        COOLDOWN.put(me.getUUID(), now + 100);

        ServerPlayer friend = me;
        for (ServerPlayer other : me.server.getPlayerList().getPlayers())
            if (other != me && other.isAlive() && !other.isSpectator()) { friend = other; break; }
        Effects.ALL.get(effectOf(key)).run().accept(me, friend);

        if (fresh) {
            FOUND.put(key, me.getScoreboardName());
            save();
        }
        for (ServerPlayer p : me.server.getPlayerList().getPlayers()) send(p, fresh);
    }

    private static void sendKnown(ServerPlayer p) {
        if (ServerPlayNetworking.canSend(p, Known.TYPE)) ServerPlayNetworking.send(p, new Known(String.join("\n", KNOWN)));
    }

    /** Новые предметы в инвентарях открывают части рецептов обоим игрокам. */
    private static void discover(MinecraftServer server) {
        boolean changed = false;
        for (ServerPlayer p : server.getPlayerList().getPlayers()) {
            var inventory = p.getInventory();
            for (int i = 0; i < inventory.getContainerSize(); i++) {
                var stack = inventory.getItem(i);
                if (!stack.isEmpty()) changed |= KNOWN.add(BuiltInRegistries.ITEM.getKey(stack.getItem()).toString());
            }
        }
        if (!changed) return;
        try {
            Files.write(itemsFile, KNOWN, StandardCharsets.UTF_8);
        } catch (IOException e) {
            System.err.println("[netak] не удалось сохранить предметы: " + e);
        }
        server.getPlayerList().getPlayers().forEach(Netak::sendKnown);
    }

    private void tick(MinecraftServer server) {
        now++;
        Temp.tick(false);
        if (now % 20 == 0) discover(server);
        // обычная зелёная книга рецептов не должна подсказывать ответы
        if (now % 100 == 0)
            for (ServerPlayer p : server.getPlayerList().getPlayers()) p.resetRecipes(server.getRecipeManager().getRecipes());
        for (var it = MOBS.entrySet().iterator(); it.hasNext(); ) {
            var e = it.next();
            if (e.getValue() <= now) { e.getKey().discard(); it.remove(); }
        }
        for (ServerPlayer p : server.getPlayerList().getPlayers()) {
            UUID id = p.getUUID();
            if (!p.onGround() && PROTECT.getOrDefault(id, 0) >= now) PROTECT.put(id, Math.max(PROTECT.get(id), now + 10));
            if (now % 10 != 0) continue;
            for (String name : CRAFTS) {  // скрафтил: тоже секрет
                Item item = BuiltInRegistries.ITEM.get(ResourceLocation.withDefaultNamespace(name));
                int value = p.getStats().getValue(Stats.ITEM_CRAFTED.get(item));
                Integer old = CRAFTED.put(id + name, value);
                if (old != null && value > old) secret(p, "c:minecraft:" + name);
            }
        }
    }
}

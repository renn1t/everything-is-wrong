package ru.netak;

import java.util.*;
import net.minecraft.core.BlockPos;
import net.minecraft.core.NonNullList;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.network.protocol.game.ClientboundUpdateRecipesPacket;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.crafting.*;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.state.BlockState;

/**
 * Перемешивание крафтов и дропов так, чтобы игру всегда можно было пройти.
 * Крафты меняются результатами только внутри одной ступени прогресса:
 * раз все ингредиенты ступени доступны, доступны и все её результаты.
 */
public final class Shuffle {
    private static final Map<String, Item> DROPS = new HashMap<>();  // блок -> что из него падает

    private static Item item(String name) { return BuiltInRegistries.ITEM.get(ResourceLocation.withDefaultNamespace(name)); }

    // ---------- дропы ----------

    /** Каждая строка группы: "что выпадало раньше=какие блоки это давали". Меняемся только внутри группы. */
    private static final String[][] GROUPS = {
        // голыми руками
        {"oak_log=oak_log,birch_log,spruce_log,jungle_log,acacia_log,dark_oak_log,cherry_log,mangrove_log",
         "dirt=dirt,grass_block", "sand=sand,red_sand", "gravel=gravel"},
        // деревянной киркой
        {"cobblestone=stone,cobblestone", "andesite=andesite", "diorite=diorite", "granite=granite"},
        // каменной киркой
        {"raw_iron=iron_ore,deepslate_iron_ore", "raw_copper=copper_ore,deepslate_copper_ore", "lapis_lazuli=lapis_ore,deepslate_lapis_ore"},
        // железной киркой
        {"raw_gold=gold_ore,deepslate_gold_ore", "redstone=redstone_ore,deepslate_redstone_ore", "emerald=emerald_ore,deepslate_emerald_ore"}};

    private static void shuffleDrops(long seed) {
        DROPS.clear();
        Random random = new Random(seed ^ 0x5EEDL);
        for (String[] group : GROUPS) {
            List<String> results = new ArrayList<>();
            for (String line : group) results.add(line.split("=")[0]);
            List<String> mixed = new ArrayList<>(results);
            Collections.shuffle(mixed, random);
            // сдвиг по кругу: ничего не остаётся на своём месте
            for (int i = 0; i < mixed.size(); i++) {
                String was = mixed.get(i), now = mixed.get((i + 1) % mixed.size());
                String blocks = group[results.indexOf(was)].split("=")[1];
                for (String block : blocks.split(",")) DROPS.put("minecraft:" + block, item(now));
            }
        }
    }

    /** true: блок обработан здесь, обычный дроп не нужен. */
    static boolean breakBlock(ServerPlayer player, ServerLevel level, BlockPos pos, BlockState state) {
        String key = BuiltInRegistries.BLOCK.getKey(state.getBlock()).toString();
        Item drop = DROPS.get(key);
        if (drop == null || player.isCreative()) return false;
        boolean correct = !state.requiresCorrectToolForDrops() || player.hasCorrectToolForDrops(state);
        if (!level.destroyBlock(pos, false, player)) return false;
        player.getMainHandItem().mineBlock(level, state, pos, player);
        if (correct) {
            int count = key.endsWith("_ore") && (drop == item("lapis_lazuli") || drop == item("redstone")) ? 5 : 1;
            Block.popResource(level, pos, new ItemStack(drop, count));
            // кремень нужен для портала, поэтому он по-прежнему из гравия
            if (key.equals("minecraft:gravel") && level.random.nextInt(8) == 0) Block.popResource(level, pos, new ItemStack(item("flint")));
        }
        return true;
    }

    // ---------- крафты ----------

    /** Что добывается без крафта. Слева от двоеточия: что для этого нужно. */
    private static final String[] RAW = {
        ":oak_log birch_log spruce_log jungle_log acacia_log dark_oak_log cherry_log mangrove_log dirt sand red_sand gravel flint clay_ball wheat wheat_seeds sugar_cane bamboo cactus pumpkin melon_slice apple kelp vine brown_mushroom red_mushroom dandelion poppy leather feather string bone gunpowder spider_eye rotten_flesh slime_ball egg white_wool porkchop beef chicken mutton ink_sac snowball",
        "wooden_pickaxe:cobblestone andesite diorite granite coal cobbled_deepslate",
        "stone_pickaxe:raw_iron raw_copper lapis_lazuli",
        "iron_pickaxe:raw_gold redstone diamond emerald",
        "bucket:water_bucket lava_bucket milk_bucket obsidian",
        "flint_and_steel:netherrack quartz glowstone_dust soul_sand blackstone blaze_rod ghast_tear magma_cream nether_wart ender_pearl"};

    static void apply(MinecraftServer server) {
        long seed = server.overworld().getSeed();
        shuffleDrops(seed);

        RecipeManager manager = server.getRecipeManager();
        List<RecipeHolder<?>> all = new ArrayList<>(manager.getRecipes());
        all.sort(Comparator.comparing(h -> h.id().toString()));

        Set<Item> have = new HashSet<>();
        Map<String, List<RecipeHolder<?>>> groups = new LinkedHashMap<>();
        Set<ResourceLocation> done = new HashSet<>();

        // по ступеням: что можно сделать из того, что уже доступно
        for (int round = 0; round < 60; round++) {
            for (String line : RAW) {
                String[] parts = line.split(":", 2);
                if (parts[0].isEmpty() || have.contains(item(parts[0])))
                    for (String name : parts[1].split(" ")) have.add(item(name));
            }
            List<Item> made = new ArrayList<>();
            for (RecipeHolder<?> h : all) {
                Recipe<?> r = h.value();
                if (done.contains(h.id()) || r.getIngredients().isEmpty() || !craftable(r, have)) continue;
                // камнерез не считаем; печке нужна печка, большому крафту нужен верстак
                if (r instanceof StonecutterRecipe) continue;
                if (r instanceof AbstractCookingRecipe ? !have.contains(item("furnace"))
                    : !r.canCraftInDimensions(2, 2) && !have.contains(item("crafting_table"))) continue;
                ItemStack out = r.getResultItem(server.registryAccess());
                if (out.isEmpty()) continue;
                done.add(h.id());
                made.add(out.getItem());
                if (r.getClass() == ShapedRecipe.class || r.getClass() == ShapelessRecipe.class) {
                    String group = round + (r.canCraftInDimensions(2, 2) ? "small" : "big");
                    groups.computeIfAbsent(group, g -> new ArrayList<>()).add(h);
                }
            }
            have.addAll(made);
        }

        Map<ResourceLocation, RecipeHolder<?>> changed = new HashMap<>();
        Random random = new Random(seed);
        for (List<RecipeHolder<?>> group : groups.values()) {
            List<ItemStack> results = new ArrayList<>();
            for (RecipeHolder<?> h : group) results.add(h.value().getResultItem(server.registryAccess()).copy());
            Collections.shuffle(results, random);
            for (int i = 0; i < group.size(); i++)
                changed.put(group.get(i).id(), withResult(group.get(i), results.get(i)));
        }

        List<RecipeHolder<?>> output = new ArrayList<>();
        for (RecipeHolder<?> h : all) output.add(changed.containsKey(h.id()) ? changed.get(h.id()) : h);
        manager.replaceRecipes(output);
        for (ServerPlayer p : server.getPlayerList().getPlayers())
            p.connection.send(new ClientboundUpdateRecipesPacket(manager.getRecipes()));
        System.out.println("[netak] перемешано крафтов: " + changed.size());
    }

    private static boolean craftable(Recipe<?> r, Set<Item> have) {
        for (Ingredient ingredient : r.getIngredients()) {
            if (ingredient.isEmpty()) continue;
            boolean found = false;
            for (ItemStack option : ingredient.getItems()) if (have.contains(option.getItem())) { found = true; break; }
            if (!found) return false;
        }
        return true;
    }

    private static RecipeHolder<?> withResult(RecipeHolder<?> holder, ItemStack result) {
        if (holder.value() instanceof ShapedRecipe s) {
            NonNullList<Ingredient> grid = s.getIngredients();
            ShapedRecipePattern pattern = new ShapedRecipePattern(s.getWidth(), s.getHeight(), grid, Optional.empty());
            return new RecipeHolder<>(holder.id(), new ShapedRecipe(s.getGroup(), s.category(), pattern, result, s.showNotification()));
        }
        ShapelessRecipe s = (ShapelessRecipe) holder.value();
        return new RecipeHolder<>(holder.id(), new ShapelessRecipe(s.getGroup(), s.category(), result, s.getIngredients()));
    }
}

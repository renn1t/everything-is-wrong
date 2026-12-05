package ru.netak;

import java.util.*;
import java.util.function.BiConsumer;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Holder;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvent;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.effect.MobEffect;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.Blocks;

/** Все эффекты. me нашёл секрет, friend: второй игрок (или он сам, если играет один). */
public final class Effects {
    public record Fx(String text, int color, BiConsumer<ServerPlayer, ServerPlayer> run) {}
    public static final List<Fx> ALL = new ArrayList<>();

    private static ResourceLocation id(String s) { return ResourceLocation.withDefaultNamespace(s); }

    private static void add(String text, int color, BiConsumer<ServerPlayer, ServerPlayer> run) {
        ALL.add(new Fx(text, color, run));
    }
    /** Два варианта: на себя и на друга. */
    private static void both(String text, int color, java.util.function.Consumer<ServerPlayer> run) {
        add("Тебе: " + text, color, (me, friend) -> run.accept(me));
        add("Другу: " + text, color, (me, friend) -> run.accept(friend));
    }

    private static void toss(ServerPlayer p, double x, double y, double z) {
        Netak.protect(p);
        p.setDeltaMovement(x, y, z);
        p.hurtMarked = true;
    }
    private static void effect(ServerPlayer p, Holder<MobEffect> e, int amp, int ticks) {
        p.addEffect(new MobEffectInstance(e, ticks, amp, false, false));
    }
    private static void turn(ServerPlayer p, float yaw, float pitch) {
        p.teleportTo(p.serverLevel(), p.getX(), p.getY(), p.getZ(), yaw, pitch);
    }
    private static void shuffle(ServerPlayer p) {
        List<ItemStack> bar = new ArrayList<>();
        for (int i = 0; i < 9; i++) bar.add(p.getInventory().getItem(i));
        Collections.shuffle(bar);
        for (int i = 0; i < 9; i++) p.getInventory().setItem(i, bar.get(i));
    }

    static {
        // ===== ПОДАРКИ: обычный дроп остаётся, это сверху =====
        String items = "cod salmon tropical_fish pufferfish cookie bread apple melon_slice sweet_berries glow_berries carrot potato poisonous_potato beetroot pumpkin_pie cake dried_kelp rotten_flesh spider_eye honey_bottle milk_bucket mushroom_stew beetroot_soup rabbit_stew chorus_fruit "
            + "stick bowl bone bone_meal feather egg string flint clay_ball brick snowball paper book sugar sugar_cane bamboo kelp cactus vine lily_pad dead_bush fern dandelion poppy blue_orchid allium azure_bluet red_tulip orange_tulip white_tulip pink_tulip oxeye_daisy cornflower lily_of_the_valley sunflower lilac rose_bush peony "
            + "white_dye orange_dye magenta_dye light_blue_dye yellow_dye lime_dye pink_dye gray_dye light_gray_dye cyan_dye purple_dye blue_dye brown_dye green_dye red_dye black_dye "
            + "white_wool orange_wool magenta_wool yellow_wool lime_wool pink_wool cyan_wool purple_wool blue_wool red_wool black_wool slime_ball ink_sac glow_ink_sac glowstone_dust redstone leather rabbit_hide rabbit_foot honeycomb "
            + "flower_pot painting item_frame armor_stand bucket compass clock map lead name_tag saddle carrot_on_a_stick fishing_rod wooden_sword wooden_hoe wooden_shovel leather_helmet leather_boots turtle_scute nautilus_shell "
            + "oak_sapling spruce_sapling birch_sapling cherry_sapling brown_mushroom red_mushroom pumpkin carved_pumpkin jack_o_lantern hay_block sponge cobweb ladder torch lantern campfire note_block jukebox bell goat_horn spyglass brush firework_rocket";
        for (String s : items.split(" ")) {
            ResourceLocation key = id(s);
            if (!BuiltInRegistries.ITEM.containsKey(key)) continue;
            Item item = BuiltInRegistries.ITEM.get(key);
            add("Подарок: @item:" + s, 0xFFFFD76A, (me, friend) -> {
                ItemEntity drop = new ItemEntity(me.serverLevel(), me.getX(), me.getY() + 1, me.getZ(), new ItemStack(item));
                me.serverLevel().addFreshEntity(drop);
            });
        }

        // ===== ЖИВНОСТЬ (исчезает через 30 секунд) =====
        String mobs = "chicken pig cow sheep rabbit cat wolf fox parrot bat frog axolotl turtle panda polar_bear llama goat horse donkey mule camel sniffer armadillo ocelot mooshroom bee allay snow_golem squid glow_squid cod salmon pufferfish tropical_fish tadpole strider wandering_trader skeleton_horse zombie_horse trader_llama";
        for (String s : mobs.split(" ")) {
            ResourceLocation key = id(s);
            if (!BuiltInRegistries.ENTITY_TYPE.containsKey(key)) continue;
            both("откуда ни возьмись @mob:" + s, 0xFF8BE78B, p -> {
                Entity e = BuiltInRegistries.ENTITY_TYPE.get(key).create(p.serverLevel());
                if (e == null) return;
                e.moveTo(p.getX() + 1, p.getY() + 1, p.getZ(), p.getYRot(), 0);
                p.serverLevel().addFreshEntity(e);
                Netak.expire(e);
            });
        }

        // ===== ПОЛ НЕ ТОТ (на 8 секунд) =====
        String floors = "slime_block blue_ice honey_block soul_sand glass white_wool pink_wool lime_wool hay_block sponge melon pumpkin bookshelf note_block bone_block mushroom_stem moss_block snow_block packed_mud sculk tinted_glass red_stained_glass blue_stained_glass dried_kelp_block honeycomb_block";
        for (String s : floors.split(" ")) {
            ResourceLocation key = id(s);
            both("пол превращается в @block:" + s, 0xFF72CFFF, p -> {
                for (int x = -2; x <= 2; x++) for (int z = -2; z <= 2; z++)
                    Temp.set(p.serverLevel(), p.blockPosition().offset(x, -1, z), BuiltInRegistries.BLOCK.get(key), true);
            });
        }

        // ===== СОСТОЯНИЯ =====
        both("скорость", 0xFFB57BFF, p -> effect(p, MobEffects.MOVEMENT_SPEED, 3, 200));
        both("черепаший шаг", 0xFFB57BFF, p -> effect(p, MobEffects.MOVEMENT_SLOWDOWN, 2, 140));
        both("кузнечиковые ноги", 0xFFB57BFF, p -> effect(p, MobEffects.JUMP, 3, 200));
        both("быстрые руки", 0xFFB57BFF, p -> effect(p, MobEffects.DIG_SPEED, 3, 300));
        both("ватные руки", 0xFFB57BFF, p -> effect(p, MobEffects.DIG_SLOWDOWN, 0, 140));
        both("слепота", 0xFFB57BFF, p -> effect(p, MobEffects.BLINDNESS, 0, 80));
        both("темнота", 0xFFB57BFF, p -> effect(p, MobEffects.DARKNESS, 0, 120));
        both("головокружение", 0xFFB57BFF, p -> effect(p, MobEffects.CONFUSION, 0, 160));
        both("свечение", 0xFFB57BFF, p -> effect(p, MobEffects.GLOWING, 0, 300));
        both("невидимость", 0xFFB57BFF, p -> effect(p, MobEffects.INVISIBILITY, 0, 300));

        // ===== ФОКУСЫ =====
        both("подброс", 0xFFFF8A5C, p -> toss(p, 0, 1.2, 0));
        both("запуск в космос", 0xFFFF8A5C, p -> toss(p, 0, 2.0, 0));
        both("рывок вперёд", 0xFFFF8A5C, p -> { var v = p.getLookAngle(); toss(p, v.x * 1.5, 0.5, v.z * 1.5); });
        both("пинок назад", 0xFFFF8A5C, p -> { var v = p.getLookAngle(); toss(p, -v.x * 1.3, 0.5, -v.z * 1.3); });
        both("разворот", 0xFFFF8A5C, p -> turn(p, p.getYRot() + 180, p.getXRot()));
        both("взгляд в небо", 0xFFFF8A5C, p -> turn(p, p.getYRot(), -90));
        both("взгляд под ноги", 0xFFFF8A5C, p -> turn(p, p.getYRot(), 90));
        both("хотбар перемешан", 0xFFFF8A5C, Effects::shuffle);
        both("предметы поменялись в руках", 0xFFFF8A5C, p -> {
            ItemStack main = p.getMainHandItem(), off = p.getOffhandItem();
            p.setItemInHand(InteractionHand.MAIN_HAND, off);
            p.setItemInHand(InteractionHand.OFF_HAND, main);
        });
        both("паутина в ногах", 0xFFFF8A5C, p -> Temp.set(p.serverLevel(), p.blockPosition(), Blocks.COBWEB, false));
        both("стеклянный колпак", 0xFFFF8A5C, p -> {
            BlockPos f = p.blockPosition();
            for (var d : net.minecraft.core.Direction.Plane.HORIZONTAL)
                for (int y = 0; y < 2; y++) Temp.set(p.serverLevel(), f.relative(d).above(y), Blocks.GLASS, false);
        });
        both("салют", 0xFFFF8A5C, p -> p.serverLevel().sendParticles(ParticleTypes.TOTEM_OF_UNDYING, p.getX(), p.getY() + 1, p.getZ(), 120, 0.6, 0.6, 0.6, 0.4));
        both("облако сердечек", 0xFFFF8A5C, p -> p.serverLevel().sendParticles(ParticleTypes.HEART, p.getX(), p.getY() + 1.5, p.getZ(), 25, 0.8, 0.5, 0.8, 0));
        add("Вы меняетесь местами", 0xFFFF8A5C, (me, friend) -> {
            if (me == friend) return;
            var la = me.serverLevel();
            double x = me.getX(), y = me.getY(), z = me.getZ();
            float yaw = me.getYRot(), pitch = me.getXRot();
            Netak.protect(me); Netak.protect(friend);
            me.teleportTo(friend.serverLevel(), friend.getX(), friend.getY(), friend.getZ(), friend.getYRot(), friend.getXRot());
            friend.teleportTo(la, x, y, z, yaw, pitch);
        });

        // ===== СТРАННЫЕ ЗВУКИ =====
        String[][] sounds = {
            {"entity.creeper.primed", "шипение крипера"}, {"entity.goat.screaming.ambient", "вопль козы"}, {"entity.player.burp", "отрыжка"},
            {"entity.ghast.scream", "визг гаста"}, {"entity.enderman.stare", "взгляд эндермена"}, {"entity.villager.no", "житель против"},
            {"entity.villager.yes", "житель одобряет"}, {"entity.pig.ambient", "хрюканье"}, {"entity.cow.ambient", "мычание"},
            {"entity.donkey.angry", "возмущённый осёл"}, {"entity.panda.sneeze", "чих панды"}, {"entity.wither.spawn", "рождение иссушителя"},
            {"entity.ender_dragon.growl", "рык дракона"}, {"entity.zombie.attack_wooden_door", "стук в дверь"}, {"entity.tnt.primed", "фитиль динамита"},
            {"block.anvil.land", "наковальня"}, {"block.bell.use", "колокол"}, {"entity.lightning_bolt.thunder", "гром"},
            {"entity.elder_guardian.curse", "проклятие стража"}, {"entity.warden.heartbeat", "сердце вардена"}};
        for (String[] s : sounds) {
            ResourceLocation key = id(s[0]);
            both("слышится " + s[1], 0xFF5EEAD4, p -> {
                SoundEvent sound = BuiltInRegistries.SOUND_EVENT.get(key);
                if (sound != null) p.serverLevel().playSound(null, p.getX(), p.getY(), p.getZ(), sound, SoundSource.PLAYERS, 1f, 1f);
            });
        }
    }
}

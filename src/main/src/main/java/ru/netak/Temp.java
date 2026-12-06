package ru.netak;

import java.util.*;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;

/** Временные блоки: всегда возвращаются назад, добыть их нельзя. */
public final class Temp {
    private static final int FLAGS = Block.UPDATE_CLIENTS | Block.UPDATE_KNOWN_SHAPE;
    private record Spot(ServerLevel level, BlockPos pos) {}
    private record Old(BlockState state, int until) {}
    private static final Map<Spot, Old> SPOTS = new HashMap<>();
    private static int now;

    static boolean is(Level level, BlockPos pos) {
        return level instanceof ServerLevel s && SPOTS.containsKey(new Spot(s, pos.immutable()));
    }

    /** floor = true: подменить твёрдый пол; false: поставить только в пустоту. */
    static void set(ServerLevel level, BlockPos pos, Block block, boolean floor) {
        BlockPos p = pos.immutable();
        Spot spot = new Spot(level, p);
        BlockState old = level.getBlockState(p);
        if (SPOTS.containsKey(spot) || level.getBlockEntity(p) != null || floor == old.isAir()) return;
        if (old.is(Blocks.BEDROCK) || old.is(Blocks.END_PORTAL) || old.is(Blocks.END_PORTAL_FRAME) || old.is(Blocks.NETHER_PORTAL)) return;
        SPOTS.put(spot, new Old(old, now + 160));
        level.setBlock(p, block.defaultBlockState(), FLAGS);
    }

    static void tick(boolean all) {
        now++;
        for (var it = SPOTS.entrySet().iterator(); it.hasNext(); ) {
            var e = it.next();
            if (!all && e.getValue().until() > now) continue;
            e.getKey().level().setBlock(e.getKey().pos(), e.getValue().state(), FLAGS);
            for (var player : e.getKey().level().players())
                if (player.blockPosition().below().equals(e.getKey().pos())) Netak.protect(player);
            it.remove();
        }
    }
}

package com.brandon3055.draconicevolution.lib;

import com.mojang.authlib.GameProfile;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.Explosion;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.state.BlockState;
import net.neoforged.neoforge.common.CommonHooks;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.common.util.BlockSnapshot;
import net.neoforged.neoforge.common.util.FakePlayerFactory;
import net.neoforged.neoforge.event.entity.player.AttackEntityEvent;
import net.neoforged.neoforge.event.level.BlockEvent;
import net.neoforged.neoforge.event.level.ExplosionEvent;

import java.util.ArrayList;
import java.util.List;

/**
 * Asks protection mods, through the standard NeoForge events, whether something may be changed.
 * Everything is allowed on the client side, the server has the final say.
 */
public class ClaimHelper {

    private static final int BATCH_SIZE = 4096;

    private static boolean breakingAOE = false;

    /**
     * True while the break event for an additional (AOE) block is being fired.
     * Tools that start an AOE from the break event must ignore that one or they would recurse.
     */
    public static boolean isBreakingAOE() {
        return breakingAOE;
    }

    /**
     * Call right before the player actually breaks the block. Not for speculative checks.
     */
    public static boolean canBreak(Level level, BlockPos pos, Player player) {
        if (!(player instanceof ServerPlayer serverPlayer)) return true;
        boolean wasBreaking = breakingAOE;
        breakingAOE = true;
        try {
            return !CommonHooks.fireBlockBreak(level, serverPlayer.gameMode.getGameModeForPlayer(), serverPlayer, pos, level.getBlockState(pos)).isCanceled();
        } finally {
            breakingAOE = wasBreaking;
        }
    }

    /**
     * Call right before the player places a block at this position.
     */
    public static boolean canPlace(Level level, BlockPos pos, Player player) {
        if (level.isClientSide) return true;
        BlockState state = level.getBlockState(pos);
        return !NeoForge.EVENT_BUS.post(new BlockEvent.EntityPlaceEvent(BlockSnapshot.create(level.dimension(), level, pos), state, player)).isCanceled();
    }

    /**
     * Silent check: asks for a fake player with the same profile, so that a tool that checks many positions
     * or runs every tick does not spam the player with messages.
     */
    public static boolean canModify(Level level, BlockPos pos, GameProfile profile) {
        return !(level instanceof ServerLevel serverLevel) || canPlace(level, pos, FakePlayerFactory.get(serverLevel, profile));
    }

    public static boolean canAttack(Entity target, Player player) {
        return target.level().isClientSide || !NeoForge.EVENT_BUS.post(new AttackEntityEvent(player, target)).isCanceled();
    }

    /**
     * Returns the positions that protection mods allow an explosion to affect.
     */
    public static List<BlockPos> filterExplosionBlocks(ServerLevel level, BlockPos origin, List<BlockPos> blocks) {
        List<BlockPos> allowed = new ArrayList<>(blocks.size());
        for (int i = 0; i < blocks.size(); i += BATCH_SIZE) {
            Explosion explosion = createExplosion(level, origin);
            explosion.getToBlow().addAll(blocks.subList(i, Math.min(blocks.size(), i + BATCH_SIZE)));
            NeoForge.EVENT_BUS.post(new ExplosionEvent.Detonate(level, explosion, new ArrayList<>()));
            allowed.addAll(explosion.getToBlow());
        }
        return allowed;
    }

    /**
     * Returns the entities that protection mods allow an explosion to affect.
     */
    public static List<Entity> filterExplosionEntities(ServerLevel level, BlockPos origin, List<Entity> entities) {
        List<Entity> allowed = new ArrayList<>(entities);
        NeoForge.EVENT_BUS.post(new ExplosionEvent.Detonate(level, createExplosion(level, origin), allowed));
        return allowed;
    }

    private static Explosion createExplosion(ServerLevel level, BlockPos origin) {
        return new Explosion(level, null, origin.getX() + 0.5, origin.getY() + 0.5, origin.getZ() + 0.5, 8, false, Explosion.BlockInteraction.DESTROY);
    }
}

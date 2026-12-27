package com.example.airdrop;

import net.minecraft.ChatFormatting;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.tags.BlockTags;
import net.minecraft.world.Clearable;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.decoration.ArmorStand;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.entity.RandomizableContainerBlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraftforge.fml.ModList;

import java.util.List;
import net.minecraft.world.level.block.BarrelBlock;
import net.minecraft.world.BossEvent;
import net.minecraft.util.Mth;
import net.minecraft.server.level.ServerBossEvent;
import java.util.Map;
import java.util.HashMap;

public class Airdrops {
    private static final int PERIOD = 30 * 60 * 20;
    private static final int WARNING = 3 * 60 * 20;
    private static final int LIFETIME = 10 * 60 * 20;
    private static final int FALL = 10 * 20;
    private static final int RADIUS = 1000;
    private static final String MARK = "airdrop";

    private static ArmorStand falling; // только анимация падения
    private static ServerBossEvent pendingBar;
    private static final Map<BlockPos, ServerBossEvent> LANDED_BARS = new HashMap<>();

    public static AirdropData data(MinecraftServer server) {
        return server.overworld().getDataStorage()
                .computeIfAbsent(AirdropData::load, AirdropData::new, "airdrop");
    }

    public static void tick(MinecraftServer server) {
        ServerLevel level = server.overworld();
        AirdropData data = data(server);
        tickLanded(server, level, data);
        updatePendingBar(server, data);

        List<ServerPlayer> players = level.players();
        if (players.isEmpty()) return; // без игроков таймер стоит
        data.setDirty();
        data.timer++;

        if (data.pending == null) {
            // Ищем место по одной попытке в секунду, чтобы не было лагов
            if (data.timer < PERIOD - WARNING || data.timer % 20 != 0) return;
            var random = level.getRandom();
            ServerPlayer p = players.get(random.nextInt(players.size()));
            int x = p.getBlockX() + random.nextInt(RADIUS * 2 + 1) - RADIUS;
            int z = p.getBlockZ() + random.nextInt(RADIUS * 2 + 1) - RADIUS;
            BlockPos pos = findGround(level, x, z);
            if (pos != null) announce(server, data, pos, Tier.roll(data.count + 1, random), WARNING);
            return;
        }

        data.countdown--;
        animate(level, data);
        if (data.countdown <= 0) land(server, data);
    }

    public static void announce(MinecraftServer server, AirdropData data, BlockPos pos, Tier tier, int ticks) {
        data.count++;
        data.pending = pos;
        data.pendingTier = tier;
        data.countdown = ticks;
        data.total = ticks;
        data.setDirty();
        say(server, tier, "аирдроп будет сброшен через "
                + (ticks == WARNING ? "3 минуты" : ticks / 20 + " секунд") + ". Координаты: X=" + pos.getX() + ", Z=" + pos.getZ());
    }

    /** Возвращает клетку НА поверхности или null, если место не подходит. */
    private static BlockPos findGround(ServerLevel level, int x, int z) {
        if (!level.getWorldBorder().isWithinBounds(new BlockPos(x, 64, z))) return null;
        level.getChunk(x >> 4, z >> 4); // генерируем чанк, иначе высота неизвестна
        int y = level.getHeight(Heightmap.Types.MOTION_BLOCKING, x, z);
        BlockPos pos = new BlockPos(x, y, z);
        if (y <= level.getMinBuildHeight() || y >= level.getMaxBuildHeight()) return null;
        BlockState below = level.getBlockState(pos.below());
        boolean solid = below.isFaceSturdy(level, pos.below(), Direction.UP)
                && below.getFluidState().isEmpty()
                && !below.is(BlockTags.LEAVES) && !below.is(BlockTags.LOGS);
        return solid && level.getFluidState(pos).isEmpty() ? pos : null;
    }

    private static void animate(ServerLevel level, AirdropData data) {
        if (data.countdown > FALL) return;
        BlockPos pos = data.pending;
        // Если рядом никого нет, анимацию всё равно никто не увидит
        if (!level.isLoaded(pos)) return;
        double y = pos.getY() - 1.4 + data.countdown * 0.25; // стойка ниже ящика на 1.4 блока
        if (falling == null || falling.isRemoved()) {
            falling = new ArmorStand(level, pos.getX() + 0.5, y, pos.getZ() + 0.5);
            CompoundTag tag = new CompoundTag();
            tag.putBoolean("Marker", true);
            tag.putBoolean("Invisible", true);
            falling.readAdditionalSaveData(tag);
            falling.setNoGravity(true);
            falling.addTag(MARK);
            falling.setItemSlot(EquipmentSlot.HEAD, new ItemStack(data.pendingTier.block()));
            level.addFreshEntity(falling);
        }
        falling.setPos(pos.getX() + 0.5, y, pos.getZ() + 0.5);
        smoke(level, pos.getX() + 0.5, y + 2.5, pos.getZ() + 0.5);
    }

    private static void land(MinecraftServer server, AirdropData data) {
        ServerLevel level = server.overworld();
        Tier tier = data.pendingTier;
        removeFalling();
        level.getChunkAt(data.pending);
        // За 3 минуты местность могла измениться, поэтому высоту считаем заново
        int y = level.getHeight(Heightmap.Types.MOTION_BLOCKING, data.pending.getX(), data.pending.getZ());
        BlockPos pos = new BlockPos(data.pending.getX(),
                Math.min(y, level.getMaxBuildHeight() - 1), data.pending.getZ());

        level.destroyBlock(pos, true); // трава, снег и т.п.
        BlockState crate = tier.block().defaultBlockState();
        if (crate.is(Blocks.BARREL)) crate = crate.setValue(BarrelBlock.FACING, Direction.UP);
        level.setBlockAndUpdate(pos, crate);
        RandomizableContainerBlockEntity.setLootTable(level, level.getRandom(), pos,
                new ResourceLocation(AirdropMod.ID, (ModList.get().isLoaded("tacz") ? "chests/tacz/" : "chests/")
                        + tier.name().toLowerCase(java.util.Locale.ROOT)));
        BlockEntity be = level.getBlockEntity(pos);
        if (be != null) {
            be.getPersistentData().putBoolean(MARK, true);
            be.setChanged();
        }
        level.playSound(null, pos, SoundEvents.GENERIC_EXPLODE, SoundSource.BLOCKS, 2.0F, 1.5F);

        data.landed.add(new AirdropData.Landed(pos, tier, LIFETIME));
        data.pending = null;
        hidePendingBar();
        data.timer = 0;
        data.setDirty();
        say(server, tier, "аирдроп приземлился! X=" + pos.getX() + ", Y=" + pos.getY()
                + ", Z=" + pos.getZ() + ". Исчезнет через 10 минут.");
    }

    private static void tickLanded(MinecraftServer server, ServerLevel level, AirdropData data) {
        var it = data.landed.iterator();
        while (it.hasNext()) {
            AirdropData.Landed drop = it.next();
            BlockPos pos = drop.pos;
            data.setDirty();
            drop.ticksLeft--;
            boolean expired = drop.ticksLeft <= 0;
            if (expired) level.getChunkAt(pos);
            BlockEntity be = level.isLoaded(pos) ? level.getBlockEntity(pos) : null;
            boolean ours = be != null && be.getPersistentData().getBoolean(MARK);
            boolean broken = level.isLoaded(pos) && !ours; // ящик сломали

            if (expired || broken) {
                // Удаляем только свой ящик, чужие постройки не трогаем
                if (expired && ours) {
                    Clearable.tryClear(be);
                    level.setBlockAndUpdate(pos, Blocks.AIR.defaultBlockState());
                    server.getPlayerList().broadcastSystemMessage(Component.literal(
                            "Аирдроп на X=" + pos.getX() + ", Z=" + pos.getZ() + " исчез.")
                            .withStyle(ChatFormatting.GRAY), false);
                }
                ServerBossEvent old = LANDED_BARS.remove(pos);
                if (old != null) old.removeAllPlayers();
                it.remove();
                continue;
            }

            // Столб дыма от ящика примерно на 75 блоков вверх
            if (drop.ticksLeft % 10 == 0) {
                for (int h = 1; h <= 57; h += 8) {
                    smoke(level, pos.getX() + 0.5, pos.getY() + h, pos.getZ() + 0.5);
                }
            }

            ServerBossEvent bar = LANDED_BARS.get(pos);
            if (bar == null || drop.ticksLeft % 20 == 0) {
                if (bar == null) {
                    bar = newBar(drop.tier);
                    LANDED_BARS.put(pos, bar);
                }
                show(server, bar, drop.tier, drop.tier.title + " аирдроп: X=" + pos.getX()
                        + " Y=" + pos.getY() + " Z=" + pos.getZ() + " | исчезнет через "
                        + time(drop.ticksLeft), drop.ticksLeft / (float) LIFETIME);
            }
        }
    }

    private static void updatePendingBar(MinecraftServer server, AirdropData data) {
        if (data.pending == null) {
            hidePendingBar();
            return;
        }
        if (pendingBar != null && data.countdown % 20 != 0) return;
        if (pendingBar == null) pendingBar = newBar(data.pendingTier);
        show(server, pendingBar, data.pendingTier, data.pendingTier.title + " аирдроп: X="
                + data.pending.getX() + " Z=" + data.pending.getZ() + " | сброс через "
                + time(data.countdown), data.countdown / (float) data.total);
    }

    private static ServerBossEvent newBar(Tier tier) {
        return new ServerBossEvent(Component.empty(), tier.bar, BossEvent.BossBarOverlay.PROGRESS);
    }

    private static void show(MinecraftServer server, ServerBossEvent bar, Tier tier, String text, float progress) {
        bar.setName(Component.literal(text).withStyle(tier.color));
        bar.setProgress(Mth.clamp(progress, 0.0F, 1.0F));
        server.getPlayerList().getPlayers().forEach(bar::addPlayer);
    }

    private static String time(int ticks) {
        int s = (ticks + 19) / 20;
        return String.format("%d:%02d", s / 60, s % 60);
    }

    /** Дым виден издалека (force = true: до 512 блоков, а не 32). */
    private static void smoke(ServerLevel level, double x, double y, double z) {
        for (ServerPlayer p : level.players()) {
            level.sendParticles(p, ParticleTypes.CAMPFIRE_SIGNAL_SMOKE, true, x, y, z, 0, 0.0, 1.0, 0.0, 0.07);
        }
    }

    private static void hidePendingBar() {
        if (pendingBar != null) pendingBar.removeAllPlayers();
        pendingBar = null;
    }

    public static void forget(ServerPlayer player) {
        if (pendingBar != null) pendingBar.removePlayer(player);
        LANDED_BARS.values().forEach(bar -> bar.removePlayer(player));
    }

    public static void reset() {
        removeFalling();
        hidePendingBar();
        LANDED_BARS.values().forEach(ServerBossEvent::removeAllPlayers);
        LANDED_BARS.clear();
    }

    private static void say(MinecraftServer server, Tier tier, String text) {
        server.getPlayerList().broadcastSystemMessage(
                Component.literal(tier.title + " " + text).withStyle(tier.color), false);
    }

    public static void removeFalling() {
        if (falling != null) falling.discard();
        falling = null;
    }
}
